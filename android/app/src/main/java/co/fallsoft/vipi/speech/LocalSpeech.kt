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
    ESPEAK_FALLBACK,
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
    private var bundledFallback = false
    private var hadError = false
    @Volatile private var fallbackJob: SwahiliSpeech.Job? = null
    @Volatile private var closed = false

    internal val qualityTier: VoiceQualityTier
        get() =
            when {
                neuralVoiceId != null -> VoiceQualityTier.VIPI_NEURAL
                bundledFallback -> VoiceQualityTier.ESPEAK_FALLBACK
                currentEngine == GOOGLE_TTS_ENGINE || reportedDefaultEngine == GOOGLE_TTS_ENGINE ->
                    VoiceQualityTier.GOOGLE_OFFLINE
                else -> VoiceQualityTier.SYSTEM_OTHER
            }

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
            if (bundledFallback) return@withContext SwahiliSpeech.identifier(language)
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

                // Priority 2: Vipi downloaded neural VITS ONNX voice (overrides Samsung/eSpeak).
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
                if (!switched) return@withContext selectBundledFallback()
            }
            @Suppress("UNREACHABLE_CODE") selectBundledFallback()
        }

    private suspend fun trySelectNeuralVoice(): String? {
        return try {
            val id = withTimeout(30_000) { NeuralSpeech.prepare(application, language) }
            if (closed) throw kotlinx.coroutines.CancellationException("Voice closed")
            neuralVoiceId = id
            bundledFallback = false
            id
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun selectBundledFallback(): String {
        if (language !in BundledVoiceData.voices(application))
            throw OfflineVoiceUnavailable(language)
        val identifier = SwahiliSpeech.prepare(application, language)
        if (closed) throw kotlinx.coroutines.CancellationException("Voice closed")
        neuralVoiceId = null
        bundledFallback = true
        return identifier
    }

    private suspend fun renderNeural(text: String, destination: File): RenderedSpeech =
        withTimeout(45_000) { NeuralSpeech.render(application, text, destination, language) }

    private suspend fun renderBundled(text: String, destination: File): RenderedSpeech {
        val job = SwahiliSpeech.Job()
        fallbackJob = job
        try {
            return withTimeout(30_000) {
                SwahiliSpeech.render(application, text, destination, job, language)
            }
        } finally {
            if (fallbackJob === job) fallbackJob = null
        }
    }

    suspend fun render(text: String, destination: File): RenderedSpeech =
        renderWave(text, destination).speech

    internal suspend fun renderWave(
        text: String,
        destination: File,
        speechRate: Float = 1.0f,
    ): RenderedWave = mutex.withLock {
        require(text.isNotBlank() && text.length < TextToSpeech.getMaxSpeechInputLength())
        select()
        if (neuralVoiceId != null) {
            try {
                val speech = renderNeural(text, destination)
                val wave = withContext(Dispatchers.IO) { PcmWave.read(destination) }
                return@withLock RenderedWave(speech, wave)
            } catch (error: Exception) {
                destination.delete()
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                neuralVoiceId = null
                if (language in BundledVoiceData.voices(application)) {
                    withContext(Dispatchers.Main.immediate) { selectBundledFallback() }
                    val speech = renderBundled(text, destination)
                    val wave = withContext(Dispatchers.IO) { PcmWave.read(destination) }
                    return@withLock RenderedWave(speech, wave)
                }
                throw error
            }
        }
        if (bundledFallback) {
            val speech = renderBundled(text, destination)
            val wave = withContext(Dispatchers.IO) { PcmWave.read(destination) }
            return@withLock RenderedWave(speech, wave)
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
                // A tested file-synthesis engine/platform returned frame values
                // as text offsets. Never guess a permutation or use invalid marks.
                val valid = reported.filter {
                    it.start >= 0 &&
                        it.end > it.start &&
                        it.end <= text.length &&
                        it.frame >= 0 &&
                        it.frame < wav.samples.size / (wav.channels * 2)
                }
                val speech =
                    RenderedSpeech(
                        destination,
                        wav.durationMs,
                        wav.sampleRate,
                        wav.channels,
                        valid,
                        rejectedMarks = reported.size - valid.size,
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
            if (
                language in BundledVoiceData.voices(application) &&
                    (error is OfflineVoiceUnavailable ||
                        error is kotlinx.coroutines.TimeoutCancellationException ||
                        error is IllegalArgumentException)
            ) {
                withContext(Dispatchers.Main.immediate) { selectBundledFallback() }
                val speech = renderBundled(text, destination)
                val wave = withContext(Dispatchers.IO) { PcmWave.read(destination) }
                return@withLock RenderedWave(speech, wave)
            }
            throw error
        } finally {
            completions.remove(id)
            markers.remove(id)
        }
    }

    override fun close() {
        val snapshot =
            synchronized(engineLock) {
                if (closed) return
                closed = true
                Triple(tts, ready, currentEngine)
            }
        val (activeTts, activeReady, activeEngine) = snapshot
        fallbackJob?.cancel()
        completions.values.forEach { it.cancel() }
        completions.clear()
        markers.clear()
        if (
            !hadError &&
                !bundledFallback &&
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

/**
 * Owns the distinct requested voices; warm-up renders are silent, never played. A practice-only
 * session passes the same language in both positions.
 */
class LocalSpeechPair(context: Context, val source: String, val target: String) : AutoCloseable {
    private val appContext = context.applicationContext
    private val voices = setOf(source, target).associateWith { LocalVoice(context, it) }
    private val mutex = Mutex()
    private var prepared = false
    private var voiceIDs = emptyMap<String, String>()
    private val memoryCache =
        object : android.util.LruCache<String, RenderedWave>(8 * 1024 * 1024) {
            override fun sizeOf(key: String, value: RenderedWave) =
                maxOf(1, value.wave.samples.size)
        }
    private val cache =
        PrivateSpeechCache.register(context, files = true) {
            memoryCache.evictAll()
            WarmTtsPool.clearForRoot(appContext)
            NeuralSpeech.clear()
            voices.values.forEach { it.close() }
        }

    internal val needsBetterVoice: Boolean
        get() =
            voices.values.any {
                it.qualityTier == VoiceQualityTier.ESPEAK_FALLBACK ||
                    it.qualityTier == VoiceQualityTier.SYSTEM_OTHER
            }

    internal val usingEspeakFallback: Boolean
        get() = voices.values.any { it.qualityTier == VoiceQualityTier.ESPEAK_FALLBACK }

    suspend fun prepare(warmups: Map<String, String>) = cache.track {
        mutex.withLock {
            if (prepared) return@withLock
            voiceIDs = voices.mapValues { it.value.select() }
            for ((language, voice) in voices) {
                val warmupText = requireNotNull(warmups[language])
                val voiceId = voiceIDs.getValue(language)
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
            voiceIDs = voices.mapValues { it.value.select() }
            voiceIDs.values.forEach { WarmTtsPool.markVoiceWarmed(it) }
            prepared = true
        }
    }

    private fun cacheKey(
        spans: List<SpeechSpan>,
        speechRate: Float = 1.0f,
    ): Pair<List<SpeechSpan>, String>? {
        if (!prepared || spans.isEmpty()) return null
        val normalized = mutableListOf<SpeechSpan>()
        for (span in spans) {
            if (span.language !in voices) return null
            if (span.text.all { it.isWhitespace() || it in ".,!?;:。！？、؛،" }) {
                if (normalized.isNotEmpty())
                    normalized[normalized.lastIndex] =
                        normalized.last().copy(text = normalized.last().text + span.text)
            } else if (normalized.lastOrNull()?.language == span.language) {
                normalized[normalized.lastIndex] =
                    normalized.last().copy(text = normalized.last().text + span.text)
            } else normalized += span
        }
        val rateSuffix =
            if (speechRate == 1.0f) "" else "\u0000rate=%.2f".format(Locale.US, speechRate)
        val identity =
            "pcm24-mono-prosody-v3\u0000" +
                normalized.joinToString("\u0000") {
                    it.language + "\u0000" + voiceIDs[it.language] + "\u0000" + it.text
                } +
                rateSuffix
        val hash =
            MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString("") {
                "%02x".format(it)
            }
        return normalized to hash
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
            val (normalized, hash) = requireNotNull(cacheKey(spans, speechRate))
            memoryCache.get(hash)?.let { cached ->
                if (cached.speech.file.exists()) return@withLock cached
                memoryCache.remove(hash)
            }
            val result = cache.access { File(it, "$hash.wav") }
            if (result.exists()) {
                val wave = withContext(Dispatchers.IO) { PcmWave.read(result) }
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
            // Chunk boundaries can isolate punctuation between spoken text. It is
            // a separator, not a missing voice/render failure: retain a short PCM
            // pause so streaming continues to the genuine following utterance.
            if (normalized.isEmpty()) {
                val pause = PcmWave(24_000, 1, ByteArray(4_800))
                val temporary = cache.access { File.createTempFile("pause-", ".wav", it) }
                try {
                    withContext(Dispatchers.IO) { pause.write(temporary) }
                    cache.access { check(temporary.renameTo(result)) }
                } finally {
                    temporary.delete()
                }
                val speech = RenderedSpeech(result, 100.0, 24_000, 1)
                return@withLock RenderedWave(speech, pause).also { memoryCache.put(hash, it) }
            }
            val pieces = mutableListOf<File>()
            val rendered = mutableListOf<RenderedWave>()
            try {
                for (span in normalized) {
                    val temp = cache.access { File.createTempFile("span-", ".wav", it) }
                    pieces += temp
                    rendered +=
                        voices.getValue(span.language).renderWave(span.text, temp, speechRate)
                }
                withContext(Dispatchers.IO) {
                    val waves = rendered.map {
                        PcmNormalization.normalize(it.wave) { ensureActive() }
                    }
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
                                    (mark.frame.toLong() * wave.sampleRate / part.sampleRate)
                                        .toInt(),
                            )
                        textOffset += normalized[index].text.length
                        frameOffset += wave.samples.size / (wave.channels * 2)
                    }
                    val joined =
                        PcmWave(waves.first().sampleRate, waves.first().channels, bytes, marks)
                    val temporary = cache.access { File.createTempFile("joined-", ".wav", it) }
                    try {
                        joined.write(temporary)
                        cache.access { check(temporary.renameTo(result)) }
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
                                    it != result && it.name.matches(Regex("[a-f0-9]{64}\\.wav"))
                                }
                                .sortedBy { it.lastModified() }) {
                            if (size <= 64 * 1024 * 1024) break
                            val length = old.length()
                            if (old.delete()) size -= length
                        }
                    }
                    val speech =
                        RenderedSpeech(
                            result,
                            joined.durationMs,
                            joined.sampleRate,
                            joined.channels,
                            marks,
                            boundaryFrames = boundaries,
                        )
                    RenderedWave(speech, joined).also { memoryCache.put(hash, it) }
                }
            } finally {
                pieces.forEach { it.delete() }
            }
        }
    }

    override fun close() {
        memoryCache.evictAll()
        cache.close()
    }
}
