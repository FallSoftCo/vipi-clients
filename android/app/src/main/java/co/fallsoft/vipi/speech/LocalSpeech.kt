package co.fallsoft.vipi.speech

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.installedPracticeCode
import co.fallsoft.vipi.immersion.translationCode
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/*
 * LocalSpeech — offline Android TextToSpeech synthesis engine and WAV/PCM rendering pipeline.
 *
 * Ownership: Manages TTS engine initialization, offline voice selection, utterance synthesis to
 * private temporary audio files, and chunked speech timing marks.
 * Threading/persistence: Serializes TTS synthesis behind a coroutine Mutex on IO/background
 * threads; deletes transient rendered audio files on error/close.
 * Security/failure invariants: Rejects network-only TTS voices (OfflineVoiceUnavailable) so
 * decrypted message text never leaves the device for cloud speech synthesis.
 */
class OfflineVoiceUnavailable(val language: String) : Exception("Offline voice unavailable")

data class RenderedSpeech(
    val file: File,
    val milliseconds: Double,
    val sampleRate: Int,
    val channels: Int,
    val marks: List<SpeechMark> = emptyList(),
    val boundaryFrames: List<Int> = emptyList(),
    val rejectedMarks: Int = 0,
)

internal data class RenderedWave(val speech: RenderedSpeech, val wave: PcmWave)

internal enum class VoiceQualityTier {
    GOOGLE_OFFLINE,
    VIPI_NEURAL,
    SYSTEM_OTHER,
}

/**
 * The Chinese reading uses Mandarin pinyin. Only explicit Mandarin voices or platform Chinese
 * locales for mainland China, Singapore and Taiwan qualify.
 */
internal fun practiceVoiceLanguage(locale: Locale): String? {
    // Locale.forLanguageTag normalizes zh-cmn / zh-yue to cmn / yue.
    if (locale.language == "cmn") return "zh"
    if (locale.language != "zh") return translationCode(locale.toLanguageTag())
    val knownRegion = locale.country in setOf("CN", "SG", "TW")
    val knownScript = locale.script in setOf("", "Hans", "Hant")
    return if (
        knownRegion && knownScript && locale.variant.isEmpty() && locale.extensionKeys.isEmpty()
    )
        "zh"
    else null
}

/** One prepared native generator for one language. No network voice fallback. */
class LocalVoice(context: Context, val language: String) : AutoCloseable {
    private val application = context.applicationContext
    private val acquired = WarmTtsPool.acquire(application, language)
    private val engineLock = Any()
    private val fallbackEngines = ArrayDeque(acquired.fallbackEngines)
    private val completions = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val markers = ConcurrentHashMap<String, MutableList<SpeechMark>>()
    private val mutex = Mutex()
    private var tts: TextToSpeech = acquired.tts
    private var ready: CompletableDeferred<Unit> = acquired.ready
    private var currentEngine: String? = acquired.enginePackage
    private var reportedDefaultEngine: String? = null
    private var selectedName: String? = acquired.selectedVoiceName
    private var neuralVoiceId: String? = null
    private var hadError = false
    @Volatile private var closed = false

    internal val qualityTier: VoiceQualityTier
        get() =
            when {
                neuralVoiceId != null -> VoiceQualityTier.VIPI_NEURAL
                currentEngine == GOOGLE_TTS_ENGINE || reportedDefaultEngine == GOOGLE_TTS_ENGINE ->
                    VoiceQualityTier.GOOGLE_OFFLINE
                else -> VoiceQualityTier.SYSTEM_OTHER
            }

    internal fun activeVoiceId(): String? = neuralVoiceId ?: selectedName

    private val progressListener =
        object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit

            override fun onDone(id: String) {
                completions.remove(id)?.complete(Unit)
            }

            @Deprecated("Legacy callback")
            override fun onError(id: String) {
                onError(id, TextToSpeech.ERROR)
            }

            override fun onError(id: String, code: Int) {
                completions.remove(id)?.completeExceptionally(OfflineVoiceUnavailable(language))
            }

            override fun onStop(id: String, interrupted: Boolean) {
                completions.remove(id)?.cancel()
            }

            override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) {
                markers[id]?.add(SpeechMark(start, end, frame))
            }
        }

    init {
        tts.setOnUtteranceProgressListener(progressListener)
    }

    private fun bestOfflineVoice(engine: TextToSpeech): Voice? {
        val desired = Locale.forLanguageTag(language)
        return engine.voices
            .orEmpty()
            .filter { it.installedPracticeCode() == language }
            .sortedWith(
                compareByDescending<Voice> {
                        it.locale.toLanguageTag() == desired.toLanguageTag()
                    }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            )
            .firstOrNull()
    }

    private fun switchToEngine(enginePackage: String?) {
        val nextReady = CompletableDeferred<Unit>()
        val nextTts =
            createTextToSpeech(application, enginePackage) { status ->
                if (status == TextToSpeech.SUCCESS) nextReady.complete(Unit)
                else nextReady.completeExceptionally(OfflineVoiceUnavailable(language))
            }
        nextTts.setOnUtteranceProgressListener(progressListener)
        val previous: Pair<TextToSpeech, CompletableDeferred<Unit>>? =
            synchronized(engineLock) {
                if (closed) null
                else {
                    val old = tts to ready
                    tts = nextTts
                    ready = nextReady
                    currentEngine = enginePackage
                    old
                }
            }
        if (previous == null) {
            nextTts.setOnUtteranceProgressListener(null)
            nextTts.stop()
            nextTts.shutdown()
            nextReady.cancel()
            throw kotlinx.coroutines.CancellationException("Voice closed")
        }
        previous.first.setOnUtteranceProgressListener(null)
        previous.first.stop()
        previous.first.shutdown()
        previous.second.cancel()
    }

    suspend fun select(): String =
        withContext(Dispatchers.Main.immediate) {
            if (closed) throw kotlinx.coroutines.CancellationException("Voice closed")
            neuralVoiceId?.let {
                return@withContext it
            }
            selectedName?.let { name ->
                withTimeout(15_000) { ready.await() }
                return@withContext name
            }
            var triedNeural = false
            while (true) {
                if (closed) throw kotlinx.coroutines.CancellationException("Voice closed")
                val activeTts = tts
                val activeReady = ready
                val activeEngine = currentEngine
                val timeoutMs = if (fallbackEngines.isNotEmpty()) 6_000L else 15_000L
                val initOk =
                    try {
                        withTimeout(timeoutMs) { activeReady.await() }
                        true
                    } catch (error: Exception) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        false
                    }
                if (closed) throw kotlinx.coroutines.CancellationException("Voice closed")
                val reportedDefault =
                    if (initOk) suspendRunCatching { activeTts.defaultEngine }.getOrNull() else null
                if (reportedDefault != null) reportedDefaultEngine = reportedDefault
                val isGoogleEngine =
                    activeEngine == GOOGLE_TTS_ENGINE ||
                        (activeEngine == null && reportedDefault == GOOGLE_TTS_ENGINE)

                // Priority 1: Google Speech Services offline voice (Pixel-grade, zero download).
                if (initOk && isGoogleEngine) {
                    val voice = bestOfflineVoice(activeTts)
                    if (voice != null && activeTts.setVoice(voice) != TextToSpeech.ERROR) {
                        activeTts.setSpeechRate(1.0f)
                        selectedName = voice.name
                        return@withContext voice.name
                    }
                }

                // Priority 2: Vipi downloaded neural VITS ONNX voice (overrides non-Google
                // engines).
                if (!triedNeural && NeuralVoiceStore.isInstalled(application, language)) {
                    triedNeural = true
                    trySelectNeuralVoice()?.let {
                        return@withContext it
                    }
                }

                // Priority 3: Non-Google system default engine (e.g. Samsung TTS or custom engine).
                if (initOk && !isGoogleEngine) {
                    val voice = bestOfflineVoice(activeTts)
                    if (voice != null && activeTts.setVoice(voice) != TextToSpeech.ERROR) {
                        activeTts.setSpeechRate(1.0f)
                        selectedName = voice.name
                        return@withContext voice.name
                    }
                }

                var switched = false
                while (fallbackEngines.isNotEmpty()) {
                    val nextEngine = fallbackEngines.removeFirst()
                    if (!shouldTryNextTtsEngine(activeEngine, nextEngine, reportedDefault)) continue
                    switchToEngine(nextEngine)
                    switched = true
                    break
                }
                if (!switched) throw OfflineVoiceUnavailable(language)
            }
            @Suppress("UNREACHABLE_CODE") throw OfflineVoiceUnavailable(language)
        }

    private suspend fun trySelectNeuralVoice(): String? {
        return try {
            val id = withTimeout(30_000) { NeuralSpeech.prepare(application, language) }
            if (closed) throw kotlinx.coroutines.CancellationException("Voice closed")
            neuralVoiceId = id
            id
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun recreateEngineAfterError() {
        val preferred = preferredTtsEngines(installedTtsEnginePackages(application))
        val targetEngine = currentEngine ?: preferred.first()
        withContext(Dispatchers.Main.immediate) {
            if (closed) throw kotlinx.coroutines.CancellationException("Voice closed")
            selectedName = null
            fallbackEngines.clear()
            fallbackEngines.addAll(preferred.filter { it != targetEngine })
            switchToEngine(targetEngine)
            hadError = false
        }
    }

    private suspend fun ensureSelectedVoiceIdLocked(): String {
        if (hadError && neuralVoiceId == null) {
            recreateEngineAfterError()
        }
        return select()
    }

    internal suspend fun ensureSelectedVoiceId(): String = mutex.withLock {
        ensureSelectedVoiceIdLocked()
    }

    private suspend fun renderNeural(
        text: String,
        destination: File,
        speechRate: Float = 1.0f,
    ): RenderedSpeech =
        withTimeout(45_000) {
            NeuralSpeech.render(application, text, destination, language, speechRate)
        }

    suspend fun render(text: String, destination: File): RenderedSpeech =
        renderWave(text, destination).speech

    internal suspend fun renderWave(
        text: String,
        destination: File,
        speechRate: Float = 1.0f,
    ): RenderedWave = mutex.withLock {
        require(text.isNotBlank() && text.length < TextToSpeech.getMaxSpeechInputLength())
        ensureSelectedVoiceIdLocked()
        if (neuralVoiceId != null) {
            try {
                val speech = renderNeural(text, destination, speechRate)
                val wave = withContext(Dispatchers.IO) { PcmWave.read(destination) }
                return@withLock RenderedWave(speech, wave)
            } catch (error: Exception) {
                destination.delete()
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                neuralVoiceId = null
                throw error
            }
        }
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Unit>()
        completions[id] = done
        markers[id] = Collections.synchronizedList(mutableListOf())
        try {
            withContext(Dispatchers.Main.immediate) {
                tts.setSpeechRate(speechRate)
                if (tts.synthesizeToFile(text, Bundle(), destination, id) == TextToSpeech.ERROR)
                    throw OfflineVoiceUnavailable(language)
            }
            withTimeout(30_000) { done.await() }
            withContext(Dispatchers.IO) {
                val wav = PcmWave.read(destination)
                val reported = markers[id].orEmpty().toList()
                // Reject the entire mark list on out-of-bounds byte-offset or compressed
                // UTF-16/millisecond unit corruption so DeepSpeechTiming aligns cleanly onto
                // real audible runs.
                val validated = DeepSpeechTiming.validateReportedMarks(text, reported, wav)
                val speech =
                    RenderedSpeech(
                        destination,
                        wav.durationMs,
                        wav.sampleRate,
                        wav.channels,
                        validated.marks,
                        rejectedMarks = validated.rejectedCount,
                    )
                RenderedWave(speech, wav)
            }
        } catch (error: Exception) {
            hadError = true
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) {
                tts.stop()
            }
            destination.delete()
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            throw error
        } finally {
            completions.remove(id)
            markers.remove(id)
        }
    }

    override fun close() = close(returnToPool = true)

    internal fun close(returnToPool: Boolean) {
        val snapshot =
            synchronized(engineLock) {
                if (closed) return
                closed = true
                Triple(tts, ready, currentEngine)
            }
        val (activeTts, activeReady, activeEngine) = snapshot
        completions.values.forEach { it.cancel() }
        completions.clear()
        markers.clear()
        if (
            returnToPool &&
                !hadError &&
                neuralVoiceId == null &&
                activeReady.isCompleted &&
                selectedName != null
        ) {
            WarmTtsPool.release(
                application,
                language,
                activeTts,
                activeReady,
                selectedName,
                activeEngine,
            )
        } else {
            activeTts.setOnUtteranceProgressListener(null)
            activeTts.stop()
            activeTts.shutdown()
            activeReady.cancel()
        }
    }
}

internal fun isCorruptPcmWaveFailure(error: Throwable): Boolean =
    error is IllegalArgumentException ||
        error is java.nio.BufferUnderflowException ||
        error is IndexOutOfBoundsException ||
        error is NegativeArraySizeException

internal suspend fun readCachedPcmWaveOrPurgeCorrupt(
    file: File,
    readWave: (File) -> PcmWave = PcmWave::read,
    deleteCorrupt: (File) -> Unit = { target ->
        target.delete()
        target.parentFile?.let { dir ->
            File(dir, "${target.name}.json").delete()
            File(dir, "${target.nameWithoutExtension}.json").delete()
        }
    },
): PcmWave? =
    try {
        withContext(Dispatchers.IO) { readWave(file) }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        if (isCorruptPcmWaveFailure(error)) {
            deleteCorrupt(file)
            null
        } else {
            throw error
        }
    }

internal fun buildSpeechPairCacheKey(
    spans: List<SpeechSpan>,
    voiceIdForLanguage: (String) -> String?,
    speechRate: Float = 1.0f,
): Pair<List<SpeechSpan>, String>? {
    if (spans.isEmpty()) return null
    val normalized = mutableListOf<SpeechSpan>()
    for (span in spans) {
        if (voiceIdForLanguage(span.language) == null) return null
        if (span.text.all { it.isWhitespace() || it in ".,!?;:。！？、؛،" }) {
            if (normalized.isNotEmpty())
                normalized[normalized.lastIndex] =
                    normalized.last().copy(text = normalized.last().text + span.text)
        } else if (normalized.lastOrNull()?.language == span.language) {
            normalized[normalized.lastIndex] =
                normalized.last().copy(text = normalized.last().text + span.text)
        } else normalized += span
    }
    val rateSuffix = if (speechRate == 1.0f) "" else "\u0000rate=%.2f".format(Locale.US, speechRate)
    val identity =
        "pcm24-mono-prosody-v3\u0000" +
            normalized.joinToString("\u0000") {
                it.language + "\u0000" + voiceIdForLanguage(it.language) + "\u0000" + it.text
            } +
            rateSuffix
    val hash =
        MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString("") {
            "%02x".format(it)
        }
    return normalized to hash
}

/**
 * Owns the distinct requested voices; warm-up renders are silent, never played. A practice-only
 * session passes the same language in both positions.
 */
class LocalSpeechPair(context: Context, val source: String, val target: String) : AutoCloseable {
    private val appContext = context.applicationContext
    private val voices = setOf(source, target).associateWith { LocalVoice(context, it) }
    private val mutex = Mutex()
    private var prepared = false
    private val memoryCache =
        object : android.util.LruCache<String, RenderedWave>(8 * 1024 * 1024) {
            override fun sizeOf(key: String, value: RenderedWave) =
                maxOf(1, value.wave.samples.size)
        }
    private val closingForReuse = java.util.concurrent.atomic.AtomicBoolean(false)
    private val cache =
        PrivateSpeechCache.register(context, files = true) {
            memoryCache.evictAll()
            NeuralSpeech.clear()
            val returnToPool = closingForReuse.get()
            voices.values.forEach { it.close(returnToPool = returnToPool) }
            if (!returnToPool) WarmTtsPool.clearForRoot(appContext)
        }

    internal val needsBetterVoice: Boolean
        get() = voices.values.any { it.qualityTier == VoiceQualityTier.SYSTEM_OTHER }

    suspend fun prepare(warmups: Map<String, String>) = cache.track {
        mutex.withLock {
            if (prepared) return@withLock
            val selected = voices.mapValues { it.value.ensureSelectedVoiceId() }
            for ((language, voice) in voices) {
                val warmupText = requireNotNull(warmups[language])
                val voiceId = selected.getValue(language)
                if (WarmTtsPool.isVoiceWarmed(voiceId)) continue
                val temp = cache.access { File.createTempFile("warm-", ".wav", it) }
                try {
                    voice.render(warmupText, temp)
                    WarmTtsPool.markVoiceWarmed(voiceId)
                } finally {
                    temp.delete()
                }
            }
            // An advertised offline system voice can fail its first actual synthesis.
            voices.values.forEach { WarmTtsPool.markVoiceWarmed(it.ensureSelectedVoiceId()) }
            prepared = true
        }
    }

    private fun cacheKey(
        spans: List<SpeechSpan>,
        speechRate: Float = 1.0f,
    ): Pair<List<SpeechSpan>, String>? {
        if (!prepared) return null
        return buildSpeechPairCacheKey(
            spans = spans,
            voiceIdForLanguage = { lang -> voices[lang]?.activeVoiceId() },
            speechRate = speechRate,
        )
    }

    fun isCached(spans: List<SpeechSpan>, speechRate: Float = 1.0f): Boolean {
        val (_, hash) = cacheKey(spans, speechRate) ?: return false
        if (memoryCache.get(hash) != null) return true
        return try {
            cache.access { File(it, "$hash.wav").exists() }
        } catch (_: kotlinx.coroutines.CancellationException) {
            false
        }
    }

    suspend fun prewarm(spans: List<SpeechSpan>) {
        if (!prepared || mutex.isLocked || isCached(spans)) return
        try {
            renderWave(spans)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // Best-effort prewarm; on-demand render retries cleanly if needed.
        }
    }

    /** Render native voices, normalize their PCM formats, then play one joined file. */
    suspend fun render(spans: List<SpeechSpan>): RenderedSpeech = renderWave(spans).speech

    private suspend fun ensureVoicesSelected(spans: List<SpeechSpan>) {
        val neededLanguages = spans.mapTo(linkedSetOf()) { it.language }
        for (lang in neededLanguages) {
            voices.getValue(lang).ensureSelectedVoiceId()
        }
    }

    private suspend fun writeSilentPause(result: File, hash: String): RenderedWave {
        val pause = PcmWave(24_000, 1, ByteArray(4_800))
        val temporary = cache.access { File.createTempFile("pause-", ".wav", it) }
        try {
            withContext(Dispatchers.IO) { pause.write(temporary) }
            cache.access { PcmWave.replaceAtomically(temporary, result) }
        } finally {
            temporary.delete()
        }
        val speech = RenderedSpeech(result, 100.0, 24_000, 1)
        return RenderedWave(speech, pause).also { memoryCache.put(hash, it) }
    }

    private suspend fun joinAndPersistWaves(
        normalized: List<SpeechSpan>,
        rendered: List<RenderedWave>,
        finalFile: File,
        finalHash: String,
    ): RenderedWave =
        withContext(Dispatchers.IO) {
            val waves = rendered.map { PcmNormalization.normalize(it.wave) { ensureActive() } }
            require(waves.isNotEmpty())
            val bytes: ByteArray
            val boundaries = mutableListOf<Int>()
            if (waves.size == 1) {
                bytes = waves[0].samples
            } else {
                val total = waves.sumOf { it.samples.size }
                require(total <= 32 * 1024 * 1024)
                bytes = ByteArray(total)
                var offset = 0
                for (wave in waves) {
                    if (offset > 0) boundaries += offset / (wave.channels * 2)
                    wave.samples.copyInto(bytes, offset)
                    offset += wave.samples.size
                }
            }
            val marks = mutableListOf<SpeechMark>()
            var textOffset = 0
            var frameOffset = 0
            for ((index, item) in rendered.withIndex()) {
                val part = item.speech
                val wave = waves[index]
                for (mark in part.marks) marks +=
                    SpeechMark(
                        textOffset + mark.start,
                        textOffset + mark.end,
                        frameOffset +
                            (mark.frame.toLong() * wave.sampleRate / part.sampleRate).toInt(),
                        synthetic = mark.synthetic,
                    )
                textOffset += normalized[index].text.length
                frameOffset += wave.samples.size / (wave.channels * 2)
            }
            val joined = PcmWave(waves.first().sampleRate, waves.first().channels, bytes, marks)
            val temporary = cache.access { File.createTempFile("joined-", ".wav", it) }
            try {
                joined.write(temporary)
                cache.access { PcmWave.replaceAtomically(temporary, finalFile) }
            } finally {
                temporary.delete()
            }
            // Only disposable synthesized audio, never original messages.
            cache.access { root ->
                var size = root.listFiles().orEmpty().sumOf { it.length() }
                for (old in
                    root
                        .listFiles()
                        .orEmpty()
                        .filter {
                            it != finalFile && it.name.matches(Regex("[a-f0-9]{64}\\.wav"))
                        }
                        .sortedBy { it.lastModified() }) {
                    if (size <= 64 * 1024 * 1024) break
                    val length = old.length()
                    if (old.delete()) size -= length
                }
            }
            val speech =
                RenderedSpeech(
                    finalFile,
                    joined.durationMs,
                    joined.sampleRate,
                    joined.channels,
                    marks,
                    boundaryFrames = boundaries,
                )
            RenderedWave(speech, joined).also { memoryCache.put(finalHash, it) }
        }

    internal suspend fun renderWave(
        spans: List<SpeechSpan>,
        speechRate: Float = 1.0f,
    ): RenderedWave = cache.track {
        mutex.withLock {
            check(prepared)
            require(spans.isNotEmpty() && spans.sumOf { it.text.length } <= 16_384)
            for (span in spans) {
                require(span.language in voices)
            }
            ensureVoicesSelected(spans)
            val (normalized, hash) = requireNotNull(cacheKey(spans, speechRate))
            memoryCache.get(hash)?.let { cached ->
                if (cached.speech.file.exists()) return@withLock cached
                memoryCache.remove(hash)
            }
            val result = cache.access { File(it, "$hash.wav") }
            if (result.exists()) {
                val wave =
                    readCachedPcmWaveOrPurgeCorrupt(
                        file = result,
                        deleteCorrupt = { target ->
                            cache.access { dir ->
                                target.delete()
                                File(dir, "$hash.wav.json").delete()
                                File(dir, "$hash.json").delete()
                            }
                        },
                    )
                if (wave != null) {
                    val speech =
                        RenderedSpeech(
                            result,
                            wave.durationMs,
                            wave.sampleRate,
                            wave.channels,
                            wave.marks,
                        )
                    return@withLock RenderedWave(speech, wave).also { memoryCache.put(hash, it) }
                }
            }
            // Chunk boundaries can isolate punctuation between spoken text. It is
            // a separator, not a missing voice/render failure: retain a short PCM
            // pause so streaming continues to the genuine following utterance.
            if (normalized.isEmpty()) return@withLock writeSilentPause(result, hash)
            val pieces = mutableListOf<File>()
            val rendered = mutableListOf<RenderedWave>()
            try {
                for (span in normalized) {
                    val temp = cache.access { File.createTempFile("span-", ".wav", it) }
                    pieces += temp
                    rendered +=
                        voices.getValue(span.language).renderWave(span.text, temp, speechRate)
                }
                val finalHash = cacheKey(spans, speechRate)?.second ?: hash
                val finalFile = cache.access { File(it, "$finalHash.wav") }
                joinAndPersistWaves(normalized, rendered, finalFile, finalHash)
            } finally {
                pieces.forEach { it.delete() }
            }
        }
    }

    override fun close() {
        closingForReuse.set(true)
        memoryCache.evictAll()
        cache.close()
    }
}
