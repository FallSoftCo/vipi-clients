package co.fallsoft.vipi.speech

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.readings.FullMessageReadings
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class PiperVoiceConfig(
    val sampleRate: Int,
    val espeakVoice: String,
    val noiseScale: Float,
    val lengthScale: Float,
    val noiseW: Float,
    val phonemeIdMap: Map<String, List<Int>>,
    val phonemeType: String = "espeak",
    val numSpeakers: Int = 1,
    val defaultSpeakerId: Int? = null,
) {
    companion object {
        fun parse(jsonText: String): PiperVoiceConfig {
            val root = JSONObject(jsonText)
            val audio = root.getJSONObject("audio")
            val espeak = root.optJSONObject("espeak")
            val inference = root.optJSONObject("inference")
            val rawMap = root.getJSONObject("phoneme_id_map")
            val map = HashMap<String, List<Int>>(rawMap.length() * 2)
            val keys = rawMap.keys()
            while (keys.hasNext()) {
                val symbol = keys.next()
                val arr = rawMap.getJSONArray(symbol)
                val ids = List(arr.length()) { idx -> arr.getInt(idx) }
                map[symbol] = ids
            }
            val phonemeType =
                if (root.has("phoneme_type") && !root.isNull("phoneme_type")) {
                    root.optString("phoneme_type", "").trim().lowercase().ifBlank { "espeak" }
                } else "espeak"
            val numSpeakers = root.optInt("num_speakers", 1).coerceAtLeast(1)
            val defaultSpeakerId =
                if (root.has("default_speaker_id") && !root.isNull("default_speaker_id")) {
                    root.getInt("default_speaker_id")
                } else null
            return PiperVoiceConfig(
                sampleRate = audio.getInt("sample_rate"),
                espeakVoice = espeak?.optString("voice", "")?.ifBlank { "en" } ?: "en",
                noiseScale = inference?.optDouble("noise_scale", 0.667)?.toFloat() ?: 0.667f,
                lengthScale = inference?.optDouble("length_scale", 1.0)?.toFloat() ?: 1.0f,
                noiseW = inference?.optDouble("noise_w", 0.8)?.toFloat() ?: 0.8f,
                phonemeIdMap = map,
                phonemeType = phonemeType,
                numSpeakers = numSpeakers,
                defaultSpeakerId = defaultSpeakerId,
            )
        }
    }
}

internal fun resolveSpeakerId(spec: NeuralVoiceSpec, config: PiperVoiceConfig): Long {
    val raw = spec.speakerId ?: config.defaultSpeakerId ?: 0
    val maxSpeakerId = (config.numSpeakers - 1).coerceAtLeast(0)
    return raw.coerceIn(0, maxSpeakerId).toLong()
}

/**
 * Pure Piper VITS phoneme-to-ID encoder matching `piper-phonemize`: normalizes the clause (NFD for
 * eSpeak IPA, NFC for grapheme `"text"` models), prepends BOS (`^`) + PAD (`_`), interleaves every
 * mapped symbol with PAD (`_`), and ends with EOS (`$`).
 */
internal fun piperPhonemeIds(
    ipaSentence: String,
    phonemeIdMap: Map<String, List<Int>>,
    normalizeForm: Normalizer.Form = Normalizer.Form.NFD,
): LongArray {
    val bos = phonemeIdMap["^"] ?: listOf(1)
    val eos = phonemeIdMap["$"] ?: listOf(2)
    val pad = phonemeIdMap["_"] ?: listOf(0)
    val normalized = Normalizer.normalize(ipaSentence, normalizeForm)
    val ids = ArrayList<Long>(normalized.length * 2 + 4)
    bos.forEach { ids.add(it.toLong()) }
    pad.forEach { ids.add(it.toLong()) }
    var i = 0
    while (i < normalized.length) {
        val cp = normalized.codePointAt(i)
        val charCount = Character.charCount(cp)
        val symbol = normalized.substring(i, i + charCount)
        val mapped = phonemeIdMap[symbol]
        if (mapped != null) {
            mapped.forEach { ids.add(it.toLong()) }
            pad.forEach { ids.add(it.toLong()) }
        }
        i += charCount
    }
    eos.forEach { ids.add(it.toLong()) }
    return LongArray(ids.size) { ids[it] }
}

internal fun piperEmptyEncodedCount(phonemeIdMap: Map<String, List<Int>>): Int =
    (phonemeIdMap["^"] ?: listOf(1)).size +
        (phonemeIdMap["_"] ?: listOf(0)).size +
        (phonemeIdMap["$"] ?: listOf(2)).size

private val wordTokenPattern = Regex("[^\\s.,!?;:。！？、؛،।॥]+")

/**
 * Computes proportional word-level speech timing marks for neural audio so highlight tracking
 * remains smooth even without per-word engine callbacks.
 */
internal fun estimateWordMarks(text: String, totalFrames: Int): List<SpeechMark> {
    if (totalFrames <= 0 || text.isBlank()) return emptyList()
    val matches = wordTokenPattern.findAll(text).toList()
    if (matches.isEmpty()) return emptyList()
    val weights = matches.map { maxOf(1, it.value.length) + 1 }
    val totalWeight = weights.sum().toDouble()
    var cumulative = 0.0
    return matches.mapIndexed { idx, match ->
        val frame = ((cumulative / totalWeight) * totalFrames).toInt().coerceIn(0, totalFrames - 1)
        cumulative += weights[idx]
        SpeechMark(match.range.first, match.range.last + 1, frame)
    }
}

/**
 * Thread-safe, non-blocking reference-counted lease holder for an active native resource (such as
 * an ONNX Runtime `OrtSession`). Eviction or replacement detaches the slot immediately and defers
 * calling `close()` until all in-flight leases have been released, guaranteeing zero use-after-free
 * even when `evict()` or `clear()` is called synchronously from `onTrimMemory`.
 */
internal class RefCountedSlot<T : AutoCloseable> {
    internal class Entry<T : AutoCloseable>(val id: String, val value: T) {
        var refs: Int = 0
        var retired: Boolean = false
        var closed: Boolean = false
    }

    internal inner class Lease internal constructor(private val entry: Entry<T>) : AutoCloseable {
        val id: String
            get() = entry.id

        val value: T
            get() = entry.value

        private var released = false

        override fun close() {
            val shouldClose =
                synchronized(lock) {
                    if (released) return
                    released = true
                    entry.refs--
                    if (entry.refs == 0 && entry.retired && !entry.closed) {
                        entry.closed = true
                        true
                    } else false
                }
            if (shouldClose) runCatching { entry.value.close() }
        }
    }

    private val lock = Any()
    private var current: Entry<T>? = null
    private var generation: Long = 0L

    fun epoch(): Long = synchronized(lock) { generation }

    fun acquireIfMatching(id: String): Lease? =
        synchronized(lock) {
            val entry = current?.takeIf { it.id == id && !it.retired } ?: return null
            entry.refs++
            Lease(entry)
        }

    fun installAndAcquire(id: String, value: T, expectedEpoch: Long): Lease {
        val toClose: T?
        val lease: Lease
        synchronized(lock) {
            if (generation != expectedEpoch) {
                // Evicted or cleared while loading: hand the caller a one-shot lease that closes
                // immediately on release without repopulating the evicted cache slot.
                val transient =
                    Entry(id, value).apply {
                        refs = 1
                        retired = true
                    }
                return Lease(transient)
            }
            val old = current
            toClose = retireLocked(old)
            val fresh = Entry(id, value).apply { refs = 1 }
            current = fresh
            lease = Lease(fresh)
        }
        toClose?.let { runCatching { it.close() } }
        return lease
    }

    fun evict(id: String) {
        val toClose =
            synchronized(lock) {
                generation++
                val entry = current
                if (entry != null && entry.id == id) {
                    current = null
                    retireLocked(entry)
                } else null
            }
        toClose?.let { runCatching { it.close() } }
    }

    fun clear() {
        val toClose =
            synchronized(lock) {
                generation++
                val entry = current
                current = null
                retireLocked(entry)
            }
        toClose?.let { runCatching { it.close() } }
    }

    private fun retireLocked(entry: Entry<T>?): T? {
        if (entry == null) return null
        entry.retired = true
        return if (entry.refs == 0 && !entry.closed) {
            entry.closed = true
            entry.value
        } else null
    }
}

/**
 * Offline ONNX Runtime neural VITS speech synthesizer (Piper voice format) reusing Vipi's bundled
 * `onnxruntime-android` runtime and `espeak-ng` IPA phonemizer. Keeps at most one active ONNX
 * session loaded in RAM to stay lightweight on mobile devices.
 */
internal object NeuralSpeech {
    private data class LoadedModel(
        val id: String,
        val spec: NeuralVoiceSpec,
        val config: PiperVoiceConfig,
        val session: OrtSession,
    ) : AutoCloseable {
        override fun close() {
            runCatching { session.close() }
        }
    }

    private val mutex = Mutex()
    private val slot = RefCountedSlot<LoadedModel>()

    fun identifier(spec: NeuralVoiceSpec): String = "neural-vits-${spec.id}"

    fun evict(voiceId: String) {
        slot.evict(voiceId)
    }

    fun clear() {
        slot.clear()
    }

    suspend fun prepare(context: Context, language: String): String {
        val spec =
            NeuralVoiceCatalog.forLanguage(language) ?: throw OfflineVoiceUnavailable(language)
        val installed =
            withContext(Dispatchers.IO) { NeuralVoiceStore.isInstalled(context, language) }
        if (!installed) {
            throw OfflineVoiceUnavailable(language)
        }
        mutex.withLock { acquireModelLocked(context, spec).use {} }
        return identifier(spec)
    }

    private suspend fun acquireModelLocked(
        context: Context,
        spec: NeuralVoiceSpec,
    ): RefCountedSlot<LoadedModel>.Lease {
        slot.acquireIfMatching(spec.id)?.let {
            return it
        }
        val loadEpoch = slot.epoch()
        return withContext(Dispatchers.IO) {
            val (modelFile, configFile) =
                NeuralVoiceStore.installedFiles(context, spec.language)
                    ?: throw OfflineVoiceUnavailable(spec.language)
            val config = PiperVoiceConfig.parse(configFile.readText(Charsets.UTF_8))
            val env = OrtEnvironment.getEnvironment()
            val options =
                OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(2)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
                }
            val session =
                try {
                    env.createSession(modelFile.path, options)
                } finally {
                    options.close()
                }
            val fresh = LoadedModel(spec.id, spec, config, session)
            slot.installAndAcquire(spec.id, fresh, loadEpoch)
        }
    }

    private sealed interface PhonemizedSentence {
        data class Symbols(
            val text: String,
            val normalizeForm: Normalizer.Form = Normalizer.Form.NFD,
        ) : PhonemizedSentence

        data class Tokens(val tokens: List<String>) : PhonemizedSentence
    }

    suspend fun render(
        context: Context,
        text: String,
        destination: File,
        language: String,
    ): RenderedSpeech {
        val spec =
            NeuralVoiceCatalog.forLanguage(language) ?: throw OfflineVoiceUnavailable(language)
        val configSnapshot = mutex.withLock {
            acquireModelLocked(context, spec).use { it.value.config }
        }
        val sentences: List<PhonemizedSentence> =
            when (configSnapshot.phonemeType) {
                "pinyin" -> {
                    val readings =
                        withContext(Dispatchers.IO) {
                            FullMessageReadings.chineseReadings(context)
                        } ?: throw IOException("Chinese pinyin dictionary unavailable")
                    PiperPhonemizer.pinyinSentences(readings, text, configSnapshot.phonemeIdMap)
                        .map { PhonemizedSentence.Tokens(it) }
                }
                "text" ->
                    PiperPhonemizer.splitSentences(text).map {
                        PhonemizedSentence.Symbols(it, Normalizer.Form.NFC)
                    }
                else ->
                    try {
                            SwahiliSpeech.phonemize(context, text, configSnapshot.espeakVoice)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            SwahiliSpeech.phonemize(context, text, spec.espeakVoice)
                        }
                        .map { PhonemizedSentence.Symbols(it) }
            }
        if (sentences.isEmpty()) throw IOException("No phonemes produced for $language")

        return mutex.withLock {
            withContext(Dispatchers.IO) {
                acquireModelLocked(context, spec).use { lease ->
                    val model = lease.value
                    val env = OrtEnvironment.getEnvironment()
                    val sampleRate = model.config.sampleRate
                    val pauseSamples = (sampleRate * 160L / 1000L).toInt()
                    val pcmOut = ByteArrayOutputStream(sampleRate * 2)
                    var totalFrames = 0
                    val maxFrames = sampleRate * 180
                    val emptyIdsCount = piperEmptyEncodedCount(model.config.phonemeIdMap)

                    for ((index, sentence) in sentences.withIndex()) {
                        ensureActive()
                        val ids =
                            when (sentence) {
                                is PhonemizedSentence.Symbols ->
                                    piperPhonemeIds(
                                        sentence.text,
                                        model.config.phonemeIdMap,
                                        sentence.normalizeForm,
                                    )
                                is PhonemizedSentence.Tokens ->
                                    piperTokenIds(sentence.tokens, model.config.phonemeIdMap)
                            }
                        if (ids.size <= emptyIdsCount) continue
                        var inputTensor: OnnxTensor? = null
                        var lengthsTensor: OnnxTensor? = null
                        var scalesTensor: OnnxTensor? = null
                        var sidTensor: OnnxTensor? = null
                        try {
                            inputTensor =
                                OnnxTensor.createTensor(
                                    env,
                                    LongBuffer.wrap(ids),
                                    longArrayOf(1L, ids.size.toLong()),
                                )
                            lengthsTensor =
                                OnnxTensor.createTensor(
                                    env,
                                    LongBuffer.wrap(longArrayOf(ids.size.toLong())),
                                    longArrayOf(1L),
                                )
                            scalesTensor =
                                OnnxTensor.createTensor(
                                    env,
                                    FloatBuffer.wrap(
                                        floatArrayOf(
                                            model.config.noiseScale,
                                            model.config.lengthScale,
                                            model.config.noiseW,
                                        )
                                    ),
                                    longArrayOf(3L),
                                )
                            sidTensor =
                                if ("sid" in model.session.inputNames) {
                                    val speakerId = resolveSpeakerId(model.spec, model.config)
                                    OnnxTensor.createTensor(
                                        env,
                                        LongBuffer.wrap(longArrayOf(speakerId)),
                                        longArrayOf(1L),
                                    )
                                } else null
                            val inputs =
                                buildMap<String, OnnxTensor> {
                                    put("input", inputTensor)
                                    put("input_lengths", lengthsTensor)
                                    put("scales", scalesTensor)
                                    if (sidTensor != null) put("sid", sidTensor)
                                }
                            model.session.run(inputs).use { result ->
                                val audioTensor = result[0] as OnnxTensor
                                val buf = audioTensor.floatBuffer
                                val count = buf.remaining()
                                if (totalFrames + count > maxFrames) {
                                    throw IOException("Neural synthesis exceeded duration limit")
                                }
                                val chunk = ByteArray(count * 2)
                                var outPos = 0
                                for (i in 0 until count) {
                                    val sample =
                                        (buf.get().coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                                    chunk[outPos++] = (sample.toInt() and 0xFF).toByte()
                                    chunk[outPos++] = ((sample.toInt() shr 8) and 0xFF).toByte()
                                }
                                pcmOut.write(chunk)
                                totalFrames += count
                            }
                        } finally {
                            sidTensor?.let { suspendRunCatching { it.close() } }
                            scalesTensor?.let { suspendRunCatching { it.close() } }
                            lengthsTensor?.let { suspendRunCatching { it.close() } }
                            inputTensor?.let { suspendRunCatching { it.close() } }
                        }
                        if (
                            index < sentences.lastIndex && totalFrames + pauseSamples <= maxFrames
                        ) {
                            pcmOut.write(ByteArray(pauseSamples * 2))
                            totalFrames += pauseSamples
                        }
                    }
                    if (totalFrames <= 0) throw IOException("Neural synthesis produced empty audio")
                    val wave = PcmWave(sampleRate, 1, pcmOut.toByteArray())
                    wave.write(destination)
                    RenderedSpeech(
                        file = destination,
                        milliseconds = wave.durationMs,
                        sampleRate = sampleRate,
                        channels = 1,
                        marks = estimateWordMarks(text, totalFrames),
                    )
                }
            }
        }
    }
}
