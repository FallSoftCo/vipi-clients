package co.fallsoft.vipi.speech

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.installedPracticeCode
import co.fallsoft.vipi.immersion.translationCode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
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

class OfflineVoiceUnavailable(val language: String) : Exception("Offline voice unavailable")

data class SpeechMark(val start: Int, val end: Int, val frame: Int)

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

/**
 * Stateless warm TTS engine & verified-voice registry keyed by cache root so test contexts stay
 * isolated.
 */
internal object WarmTtsPool {
    private data class Entry(
        val tts: TextToSpeech,
        val ready: CompletableDeferred<Unit>,
        val selectedVoiceName: String?,
    )

    private val lock = Any()
    private val idle = mutableMapOf<Pair<String, String>, Entry>()
    private val warmedVoices = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    private fun rootKey(context: Context): String = context.applicationContext.cacheDir.path

    fun isVoiceWarmed(voiceId: String): Boolean = warmedVoices.contains(voiceId)

    fun markVoiceWarmed(voiceId: String) {
        warmedVoices.add(voiceId)
    }

    fun acquire(
        context: Context,
        language: String,
    ): Triple<TextToSpeech, CompletableDeferred<Unit>, String?> {
        val key = rootKey(context) to language
        synchronized(lock) {
            idle.remove(key)?.let { entry ->
                return Triple(entry.tts, entry.ready, entry.selectedVoiceName)
            }
        }
        val ready = CompletableDeferred<Unit>()
        val tts =
            TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) ready.complete(Unit)
                else ready.completeExceptionally(OfflineVoiceUnavailable(language))
            }
        return Triple(tts, ready, null)
    }

    fun release(
        context: Context,
        language: String,
        tts: TextToSpeech,
        ready: CompletableDeferred<Unit>,
        selectedVoiceName: String?,
    ) {
        val key = rootKey(context) to language
        tts.setOnUtteranceProgressListener(null)
        tts.stop()
        val replaced: Entry?
        synchronized(lock) {
            if (idle.size >= 4 && key !in idle) {
                val oldest = idle.keys.first()
                replaced = idle.remove(oldest)
            } else {
                replaced = idle[key]
            }
            idle[key] = Entry(tts, ready, selectedVoiceName)
        }
        replaced?.tts?.shutdown()
    }

    fun clearForRoot(context: Context) {
        val prefix = rootKey(context)
        val removed = mutableListOf<Entry>()
        synchronized(lock) {
            val it = idle.entries.iterator()
            while (it.hasNext()) {
                val next = it.next()
                if (next.key.first == prefix) {
                    removed += next.value
                    it.remove()
                }
            }
        }
        removed.forEach { entry ->
            entry.tts.stop()
            entry.tts.shutdown()
            entry.ready.cancel()
        }
    }

    suspend fun prewarm(context: Context, language: String) {
        val app = context.applicationContext
        val key = rootKey(app) to language
        val alreadyPooled = synchronized(lock) { key in idle }
        if (alreadyPooled) return
        var voice: LocalVoice? = null
        var temp: File? = null
        try {
            voice = withContext(Dispatchers.Main.immediate) { LocalVoice(app, language) }
            val voiceId = voice.select()
            if (!isVoiceWarmed(voiceId)) {
                temp =
                    withContext(Dispatchers.IO) {
                        File.createTempFile("warm-", ".wav", app.cacheDir)
                    }
                voice.render("1", temp)
                markVoiceWarmed(voiceId)
            }
        } catch (_: Exception) {} finally {
            temp?.delete()
            voice?.let {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) {
                    it.close()
                }
            }
        }
    }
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
    private val ready = acquired.second
    private val completions = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val markers = ConcurrentHashMap<String, MutableList<SpeechMark>>()
    private val mutex = Mutex()
    private val tts = acquired.first
    private var selectedName: String? = acquired.third
    private var bundledFallback = false
    private var hadError = false
    @Volatile private var fallbackJob: SwahiliSpeech.Job? = null
    @Volatile private var closed = false

    init {
        tts.setOnUtteranceProgressListener(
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
        )
    }

    suspend fun select(): String =
        withContext(Dispatchers.Main.immediate) {
            if (closed) throw kotlinx.coroutines.CancellationException("Voice closed")
            if (bundledFallback) return@withContext SwahiliSpeech.identifier(language)
            try {
                withTimeout(15_000) { ready.await() }
            } catch (error: Exception) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (language in BundledVoiceData.voices(application))
                    return@withContext selectBundledFallback()
                throw error
            }
            selectedName?.let {
                return@withContext it
            }
            val desired = Locale.forLanguageTag(language)
            val voice =
                tts.voices
                    .orEmpty()
                    .filter {
                        it.installedPracticeCode() == language
                    }
                    .sortedWith(
                        compareByDescending<Voice> {
                                it.locale.toLanguageTag() == desired.toLanguageTag()
                            }
                            .thenByDescending { it.quality }
                            .thenBy { it.name }
                    )
                    .firstOrNull() ?: return@withContext selectBundledFallback()
            if (tts.setVoice(voice) == TextToSpeech.ERROR)
                return@withContext selectBundledFallback()
            tts.setSpeechRate(1.0f)
            selectedName = voice.name
            voice.name
        }

    private suspend fun selectBundledFallback(): String {
        if (language !in BundledVoiceData.voices(application))
            throw OfflineVoiceUnavailable(language)
        val identifier = SwahiliSpeech.prepare(application, language)
        if (closed) throw kotlinx.coroutines.CancellationException("Voice closed")
        bundledFallback = true
        return identifier
    }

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

    internal suspend fun renderWave(text: String, destination: File): RenderedWave =
        mutex.withLock {
            require(text.isNotBlank() && text.length < TextToSpeech.getMaxSpeechInputLength())
            select()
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
        if (closed) return
        closed = true
        fallbackJob?.cancel()
        completions.values.forEach { it.cancel() }
        completions.clear()
        markers.clear()
        if (!hadError && !bundledFallback && ready.isCompleted && selectedName != null) {
            WarmTtsPool.release(application, language, tts, ready, selectedName)
        } else {
            tts.stop()
            tts.shutdown()
            ready.cancel()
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
            voices.values.forEach { it.close() }
        }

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

    private fun cacheKey(spans: List<SpeechSpan>): Pair<List<SpeechSpan>, String>? {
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
        val identity =
            "pcm24-mono-prosody-v3\u0000" +
                normalized.joinToString("\u0000") {
                    it.language + "\u0000" + voiceIDs[it.language] + "\u0000" + it.text
                }
        val hash =
            MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString("") {
                "%02x".format(it)
            }
        return normalized to hash
    }

    fun isCached(spans: List<SpeechSpan>): Boolean {
        val (_, hash) = cacheKey(spans) ?: return false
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
        } catch (_: Exception) {}
    }

    /** Render native voices, normalize their PCM formats, then play one joined file. */
    suspend fun render(spans: List<SpeechSpan>): RenderedSpeech = renderWave(spans).speech

    internal suspend fun renderWave(spans: List<SpeechSpan>): RenderedWave = cache.track {
        mutex.withLock {
            check(prepared)
            require(spans.isNotEmpty() && spans.sumOf { it.text.length } <= 16_384)
            for (span in spans) {
                require(span.language in voices)
            }
            val (normalized, hash) = requireNotNull(cacheKey(spans))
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
                    rendered += voices.getValue(span.language).renderWave(span.text, temp)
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

internal data class PcmWave(
    val sampleRate: Int,
    val channels: Int,
    val samples: ByteArray,
    val marks: List<SpeechMark> = emptyList(),
) {
    val durationMs
        get() = samples.size * 1000.0 / (sampleRate * channels * 2)

    fun write(file: File) {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        // An optional private RIFF chunk stores offsets only, atomically with its PCM.
        val cues =
            ByteBuffer.allocate(if (marks.isEmpty()) 0 else 8 + marks.size * 12)
                .order(ByteOrder.LITTLE_ENDIAN)
        if (marks.isNotEmpty()) {
            cues.put("vwr1".toByteArray()).putInt(marks.size * 12)
            marks.forEach { cues.putInt(it.start).putInt(it.end).putInt(it.frame) }
        }
        header
            .put("RIFF".toByteArray())
            .putInt(36 + samples.size + cues.capacity())
            .put("WAVEfmt ".toByteArray())
            .putInt(16)
            .putShort(1)
            .putShort(channels.toShort())
            .putInt(sampleRate)
            .putInt(sampleRate * channels * 2)
            .putShort((channels * 2).toShort())
            .putShort(16)
            .put("data".toByteArray())
            .putInt(samples.size)
        file.outputStream().use {
            it.write(header.array())
            it.write(samples)
            it.write(cues.array())
        }
    }

    companion object {
        fun read(file: File): PcmWave {
            require(file.length() in 44..33_554_432)
            val bytes = file.readBytes()
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE")
            val marks = mutableListOf<SpeechMark>()
            var offset = 12
            var rate = 0
            var channels = 0
            var data: ByteArray? = null
            while (offset + 8 <= bytes.size) {
                val kind = String(bytes, offset, 4)
                val size = b.getInt(offset + 4)
                require(size >= 0 && size <= bytes.size - offset - 8)
                if (kind == "fmt ") {
                    require(
                        size >= 16 &&
                            b.getShort(offset + 8).toInt() == 1 &&
                            b.getShort(offset + 22).toInt() == 16
                    )
                    channels = b.getShort(offset + 10).toInt()
                    rate = b.getInt(offset + 12)
                    require(channels in 1..2 && rate in 8_000..96_000)
                } else if (kind == "data") data = bytes.copyOfRange(offset + 8, offset + 8 + size)
                else if (kind == "vwr1" && size % 12 == 0 && size <= 12 * 65_536) {
                    for (at in offset + 8 until offset + 8 + size step 12) marks +=
                        SpeechMark(b.getInt(at), b.getInt(at + 4), b.getInt(at + 8))
                }
                offset += 8 + size + size % 2
            }
            require(
                rate > 0 &&
                    channels > 0 &&
                    data != null &&
                    data.isNotEmpty() &&
                    data.size % (channels * 2) == 0
            )
            return PcmWave(rate, channels, data, marks)
        }
    }
}
