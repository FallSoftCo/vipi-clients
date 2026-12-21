package co.fallsoft.vipi.speech

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import co.fallsoft.vipi.readings.FullMessageReadings
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class PiperVoiceConfig(
    val sampleRate: Int,
    val noiseScale: Float,
    val lengthScale: Float,
    val noiseW: Float,
    val phonemeIdMap: Map<String, List<Int>>,
    val phonemeType: String = "rule_ipa",
    val numSpeakers: Int = 1,
    val defaultSpeakerId: Int? = null,
) {
    companion object {
        fun parse(jsonText: String): PiperVoiceConfig {
            val root = JSONObject(jsonText)
            val audio = root.getJSONObject("audio")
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
                    root.optString("phoneme_type", "").trim().lowercase().ifBlank { "rule_ipa" }
                } else "rule_ipa"
            val numSpeakers = root.optInt("num_speakers", 1).coerceAtLeast(1)
            val defaultSpeakerId =
                if (root.has("default_speaker_id") && !root.isNull("default_speaker_id")) {
                    root.getInt("default_speaker_id")
                } else null
            return PiperVoiceConfig(
                sampleRate = audio.getInt("sample_rate"),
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
 * Pure Piper VITS phoneme-to-ID encoder matching `piper-phonemize`: delegates to
 * [PermissiveIpaPhonemizer.encodePiperIds] with optional longest-match multi-character diphthong
 * lookup (`matchMultiChar`) for Lithuanian voices.
 */
internal fun piperPhonemeIds(
    ipaSentence: String,
    phonemeIdMap: Map<String, List<Int>>,
    normalizeForm: Normalizer.Form = Normalizer.Form.NFD,
    matchMultiChar: Boolean = false,
): LongArray =
    PermissiveIpaPhonemizer.encodePiperIds(
        sentence = ipaSentence,
        phonemeIdMap = phonemeIdMap,
        useNfc = normalizeForm == Normalizer.Form.NFC,
        matchMultiChar = matchMultiChar,
    )

internal fun piperEmptyEncodedCount(phonemeIdMap: Map<String, List<Int>>): Int =
    (phonemeIdMap["^"] ?: listOf(1)).size +
        (phonemeIdMap["_"] ?: listOf(0)).size +
        (phonemeIdMap["$"] ?: listOf(2)).size

private val wordTokenPattern =
    Regex(
        "[\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uF900-\\uFAFF]|[^\\s.,!?;:。！？、؛،।॥\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uF900-\\uFAFF]+"
    )

internal const val NEURAL_MIN_SPEECH_RATE = 0.5f
internal const val NEURAL_MAX_SPEECH_RATE = 2.0f
internal const val NEURAL_RETRY_NOISE_SCALE = 0.333f
internal const val NEURAL_RETRY_NOISE_W = 0.0f

internal data class NeuralInferenceParams(
    val noiseScale: Float,
    val lengthScale: Float,
    val noiseW: Float,
)

internal data class SynthesizedSentenceSpan(
    val charRange: IntRange,
    val startFrame: Int,
    val frameCount: Int,
)

internal fun effectiveNeuralLengthScale(baseLengthScale: Float, speechRate: Float): Float =
    baseLengthScale / speechRate.coerceIn(NEURAL_MIN_SPEECH_RATE, NEURAL_MAX_SPEECH_RATE)

internal fun estimatePiperPhonemeCount(
    encodedIdCount: Int,
    emptyIdsCount: Int,
    phonemeIdMap: Map<String, List<Int>>,
): Int {
    val padSize = (phonemeIdMap["_"] ?: listOf(0)).size
    val perSymbol = maxOf(1, 1 + padSize)
    return maxOf(1, (encodedIdCount - emptyIdsCount + perSymbol - 1) / perSymbol)
}

internal fun maxNeuralSentenceFrames(
    sampleRate: Int,
    phonemeCount: Int,
    effectiveLengthScale: Float = 1.0f,
): Int {
    val baseSeconds = maxOf(3.5, phonemeCount.coerceAtLeast(1) * 0.28)
    val scaledSeconds = (baseSeconds * effectiveLengthScale.coerceIn(0.5f, 2.5f)).coerceAtMost(30.0)
    return (sampleRate * scaledSeconds).toInt()
}

internal fun hasAbnormalTrailingRepetition(
    samples: FloatArray,
    sampleRate: Int,
    phonemeCount: Int,
    effectiveLengthScale: Float = 1.0f,
): Boolean {
    if (samples.isEmpty() || sampleRate <= 0) return false
    val expectedSeconds =
        maxOf(1.6, phonemeCount.coerceAtLeast(1) * 0.14) * effectiveLengthScale.coerceIn(0.5f, 2.5f)
    val expectedFrames = (sampleRate * expectedSeconds).toInt()
    val minTailFrames = (sampleRate * 0.8).toInt()
    if (samples.size <= expectedFrames + minTailFrames) return false

    val hop = maxOf(1, sampleRate / 50) // 20 ms blocks
    val totalBlocks = samples.size / hop
    if (totalBlocks < 10) return false
    var overallPeakRms = 0f
    for (block in 0 until totalBlocks) {
        val base = block * hop
        var sumSq = 0.0
        for (i in 0 until hop) {
            val v = samples[base + i].toDouble()
            sumSq += v * v
        }
        val rms = sqrt(sumSq / hop).toFloat()
        if (rms > overallPeakRms) overallPeakRms = rms
    }
    if (overallPeakRms < 0.02f) return false

    val tailStartBlock = (expectedFrames / hop).coerceAtMost(totalBlocks - 1)
    val tailCount = totalBlocks - tailStartBlock
    if (tailCount < 40) return false
    val tailRms = FloatArray(tailCount)
    val activeThreshold = maxOf(0.02f, overallPeakRms * 0.15f)
    var activeBlocks = 0
    var mean = 0.0
    for (t in 0 until tailCount) {
        val base = (tailStartBlock + t) * hop
        var sumSq = 0.0
        for (i in 0 until hop) {
            val v = samples[base + i].toDouble()
            sumSq += v * v
        }
        val rms = sqrt(sumSq / hop).toFloat()
        tailRms[t] = rms
        if (rms >= activeThreshold) activeBlocks++
        mean += rms
    }
    val activeFraction = activeBlocks.toDouble() / tailCount
    if (activeFraction < 0.60) return false
    mean /= tailCount
    if (mean <= 1e-6) return false

    var varianceSum = 0.0
    for (v in tailRms) {
        val d = v - mean
        varianceSum += d * d
    }
    val stdDev = sqrt(varianceSum / tailCount)
    // Sustained flat monotone vowel/hum drone past expected duration.
    if (activeFraction >= 0.75 && stdDev / mean < 0.22) return true
    if (varianceSum <= 1e-9) return false

    // Periodic stuttering repetition (80 ms .. 400 ms lag on 20 ms envelope).
    val maxLag = minOf(20, tailCount / 2)
    for (lag in 4..maxLag) {
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        val limit = tailCount - lag
        for (i in 0 until limit) {
            val a = tailRms[i] - mean
            val b = tailRms[i + lag] - mean
            dot += a * b
            normA += a * a
            normB += b * b
        }
        val denom = sqrt(normA * normB)
        if (denom > 1e-9 && dot / denom >= 0.75) return true
    }
    return false
}

internal fun synthesizeSentenceWithGuard(
    sampleRate: Int,
    phonemeCount: Int,
    baseParams: NeuralInferenceParams,
    runInference: (NeuralInferenceParams) -> FloatArray,
): FloatArray {
    val limit = maxNeuralSentenceFrames(sampleRate, phonemeCount, baseParams.lengthScale)
    val first = runInference(baseParams)
    val firstInvalid =
        first.size > limit ||
            hasAbnormalTrailingRepetition(first, sampleRate, phonemeCount, baseParams.lengthScale)
    if (!firstInvalid) return first
    val retryParams =
        baseParams.copy(noiseScale = NEURAL_RETRY_NOISE_SCALE, noiseW = NEURAL_RETRY_NOISE_W)
    val retry = runInference(retryParams)
    val retryInvalid =
        retry.size > limit ||
            hasAbnormalTrailingRepetition(retry, sampleRate, phonemeCount, retryParams.lengthScale)
    if (retryInvalid) {
        throw IOException("Neural synthesis exceeded duration bound")
    }
    return retry
}

internal fun splitRuleIpaSentenceSpans(text: String): List<Pair<IntRange, String>> {
    val out = mutableListOf<Pair<IntRange, String>>()
    var start = 0
    fun emit(endExclusive: Int) {
        var lo = start
        var hi = endExclusive
        while (lo < hi && text[lo].isWhitespace()) lo++
        while (hi > lo && text[hi - 1].isWhitespace()) hi--
        if (lo < hi) out.add((lo until hi) to text.substring(lo, hi))
    }
    var i = 0
    while (i < text.length) {
        when (text[i]) {
            '\n',
            '\r' -> {
                emit(i)
                start = i + 1
            }
            '.',
            '!',
            '?',
            '।',
            '॥' -> {
                while (i + 1 < text.length && text[i + 1] in setOf('.', '!', '?', '।', '॥')) {
                    i++
                }
                emit(i + 1)
                start = i + 1
            }
        }
        i++
    }
    emit(text.length)
    return out
}

/**
 * Computes proportional word-level speech timing marks for neural audio. Marked `synthetic = true`
 * so naive linear timing never bypasses voiced-run alignment in [DeepSpeechTiming].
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
        SpeechMark(match.range.first, match.range.last + 1, frame, synthetic = true)
    }
}

/**
 * Aligns word timing marks independently per synthesized sentence onto each sentence's actual
 * voiced runs via [DeepSpeechTiming], preserving exact sentence durations and inter-sentence
 * silences instead of linearly stretching words across `[0 .. totalFrames]`.
 */
internal fun alignSentenceWordMarks(
    text: String,
    sampleRate: Int,
    pcmBytes: ByteArray,
    sentences: List<SynthesizedSentenceSpan>,
): List<SpeechMark> {
    val totalFrames = pcmBytes.size / 2
    if (totalFrames <= 0 || text.isBlank() || sentences.isEmpty()) return emptyList()
    val result = mutableListOf<SpeechMark>()
    for (sentence in sentences) {
        val lo = sentence.charRange.first.coerceIn(0, text.length)
        val hi = (sentence.charRange.last + 1).coerceIn(lo, text.length)
        if (hi <= lo || sentence.frameCount <= 0) continue
        val startFrame = sentence.startFrame.coerceIn(0, totalFrames - 1)
        val endFrame = (startFrame + sentence.frameCount).coerceAtMost(totalFrames)
        val frameCount = endFrame - startFrame
        if (frameCount <= 0) continue
        val slice = text.substring(lo, hi)
        val matches = wordTokenPattern.findAll(slice).toList()
        if (matches.isEmpty()) continue
        val sentencePcm = pcmBytes.copyOfRange(startFrame * 2, endFrame * 2)
        val wordCues =
            DeepSpeechTiming.cues(
                    slice,
                    matches.map { it.range },
                    PcmWave(sampleRate, 1, sentencePcm),
                )
                .filter { it.range != null }
        if (wordCues.size == matches.size) {
            for (cue in wordCues) {
                val range = cue.range!!
                val absFrame = (startFrame + cue.frame).coerceIn(startFrame, endFrame - 1)
                result += SpeechMark(lo + range.first, lo + range.last + 1, absFrame)
            }
        } else {
            for (fallback in estimateWordMarks(slice, frameCount)) {
                val absFrame = (startFrame + fallback.frame).coerceIn(startFrame, endFrame - 1)
                result +=
                    SpeechMark(
                        lo + fallback.start,
                        lo + fallback.end,
                        absFrame,
                        synthetic = true,
                    )
            }
        }
    }
    return result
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
 * `onnxruntime-android` runtime and clean-room [PermissiveIpaPhonemizer] / pinyin / grapheme
 * phonemizers. Keeps at most one active ONNX session loaded in RAM to stay lightweight on mobile
 * devices.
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

    private class ModelAcquireException(override val cause: Exception) : Exception(cause)

    internal suspend fun handleModelLoadFailure(
        error: Exception,
        verifyIntegrity: suspend () -> Boolean?,
        resetCorruptPack: suspend () -> Unit,
    ): Nothing {
        if (error is CancellationException) throw error
        val intact = verifyIntegrity()
        // Only delete and reset Installed -> Idle on explicit SHA-256/size/member mismatch (false).
        // Never destroy valid packs on intact bytes (true) or transient I/O/permission errors
        // (null).
        if (intact == false) {
            withContext(NonCancellable) { resetCorruptPack() }
        }
        throw error
    }

    private suspend fun selfHealAfterAcquireFailure(
        context: Context,
        language: String,
        error: Exception,
    ): Nothing =
        handleModelLoadFailure(
            error = error,
            verifyIntegrity = {
                withContext(Dispatchers.IO) {
                    NeuralVoiceStore.verifyPackIntegrity(context, language)
                }
            },
            resetCorruptPack = { NeuralVoiceStore.removeCorruptIfIdle(context, language) },
        )

    suspend fun prepare(context: Context, language: String): String {
        val spec =
            NeuralVoiceCatalog.forLanguage(language) ?: throw OfflineVoiceUnavailable(language)
        val installed =
            withContext(Dispatchers.IO) { NeuralVoiceStore.isInstalled(context, language) }
        if (!installed) {
            throw OfflineVoiceUnavailable(language)
        }
        try {
            mutex.withLock { acquireModelLocked(context, spec).use {} }
        } catch (error: Exception) {
            selfHealAfterAcquireFailure(context, language, error)
        }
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
        val charRange: IntRange

        data class Symbols(
            override val charRange: IntRange,
            val text: String,
            val normalizeForm: Normalizer.Form = Normalizer.Form.NFD,
            val matchMultiChar: Boolean = false,
        ) : PhonemizedSentence

        data class Tokens(override val charRange: IntRange, val tokens: List<String>) :
            PhonemizedSentence
    }

    private suspend fun phonemizeSentences(
        context: Context,
        spec: NeuralVoiceSpec,
        config: PiperVoiceConfig,
        text: String,
    ): List<PhonemizedSentence> {
        val effectiveType =
            when {
                spec.phonemeType == "pinyin" || config.phonemeType == "pinyin" -> "pinyin"
                spec.phonemeType == "text" || config.phonemeType == "text" -> "text"
                else -> "rule_ipa"
            }
        return when (effectiveType) {
            "pinyin" -> {
                val readings =
                    withContext(Dispatchers.IO) { FullMessageReadings.chineseReadings(context) }
                        ?: throw IOException("Chinese pinyin dictionary unavailable")
                PiperPhonemizer.pinyinSentenceSpans(readings, text, config.phonemeIdMap).map {
                    (range, tokens) ->
                    PhonemizedSentence.Tokens(range, tokens)
                }
            }
            "text" ->
                PiperPhonemizer.splitSentenceSpans(text).map { (range, sentence) ->
                    PhonemizedSentence.Symbols(range, sentence, Normalizer.Form.NFC)
                }
            else -> {
                val matchMultiChar = config.phonemeType == "lithuanian"
                buildList {
                    for ((range, slice) in splitRuleIpaSentenceSpans(text)) {
                        for (ipa in PermissiveIpaPhonemizer.phonemize(slice, spec.language)) {
                            add(
                                PhonemizedSentence.Symbols(
                                    range,
                                    ipa,
                                    Normalizer.Form.NFD,
                                    matchMultiChar,
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun runSentenceInference(
        env: OrtEnvironment,
        model: LoadedModel,
        ids: LongArray,
        params: NeuralInferenceParams,
    ): FloatArray {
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
                        floatArrayOf(params.noiseScale, params.lengthScale, params.noiseW)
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
            return model.session.run(inputs).use { result ->
                val audioTensor = result[0] as OnnxTensor
                val buf = audioTensor.floatBuffer
                FloatArray(buf.remaining()).also { buf.get(it) }
            }
        } finally {
            sidTensor?.let { runCatching { it.close() } }
            scalesTensor?.let { runCatching { it.close() } }
            lengthsTensor?.let { runCatching { it.close() } }
            inputTensor?.let { runCatching { it.close() } }
        }
    }

    private fun writeFloatPcmChunk(samples: FloatArray, out: ByteArrayOutputStream) {
        val chunk = ByteArray(samples.size * 2)
        var outPos = 0
        for (raw in samples) {
            val sample = (raw.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            chunk[outPos++] = (sample.toInt() and 0xFF).toByte()
            chunk[outPos++] = ((sample.toInt() shr 8) and 0xFF).toByte()
        }
        out.write(chunk)
    }

    suspend fun render(
        context: Context,
        text: String,
        destination: File,
        language: String,
        speechRate: Float = 1.0f,
    ): RenderedSpeech {
        val spec =
            NeuralVoiceCatalog.forLanguage(language) ?: throw OfflineVoiceUnavailable(language)
        val configSnapshot =
            try {
                mutex.withLock { acquireModelLocked(context, spec).use { it.value.config } }
            } catch (error: Exception) {
                selfHealAfterAcquireFailure(context, language, error)
            }
        val sentences = phonemizeSentences(context, spec, configSnapshot, text)
        if (sentences.isEmpty()) throw IOException("No phonemes produced for $language")

        return try {
            mutex.withLock {
                withContext(Dispatchers.IO) {
                    val lease =
                        try {
                            acquireModelLocked(context, spec)
                        } catch (error: Exception) {
                            throw ModelAcquireException(error)
                        }
                    lease.use { lease ->
                        val model = lease.value
                        val env = OrtEnvironment.getEnvironment()
                        val sampleRate = model.config.sampleRate
                        val pauseSamples = (sampleRate * 160L / 1000L).toInt()
                        val pcmOut = ByteArrayOutputStream(sampleRate * 2)
                        var totalFrames = 0
                        val maxFrames = sampleRate * 180
                        val emptyIdsCount = piperEmptyEncodedCount(model.config.phonemeIdMap)
                        val baseParams =
                            NeuralInferenceParams(
                                noiseScale = model.config.noiseScale,
                                lengthScale =
                                    effectiveNeuralLengthScale(
                                        model.config.lengthScale,
                                        speechRate,
                                    ),
                                noiseW = model.config.noiseW,
                            )
                        val sentenceSpans = mutableListOf<SynthesizedSentenceSpan>()

                        for ((index, sentence) in sentences.withIndex()) {
                            ensureActive()
                            val ids =
                                when (sentence) {
                                    is PhonemizedSentence.Symbols ->
                                        piperPhonemeIds(
                                            sentence.text,
                                            model.config.phonemeIdMap,
                                            sentence.normalizeForm,
                                            sentence.matchMultiChar,
                                        )
                                    is PhonemizedSentence.Tokens ->
                                        piperTokenIds(sentence.tokens, model.config.phonemeIdMap)
                                }
                            if (ids.size <= emptyIdsCount) continue
                            val phonemeCount =
                                estimatePiperPhonemeCount(
                                    ids.size,
                                    emptyIdsCount,
                                    model.config.phonemeIdMap,
                                )
                            val audio =
                                synthesizeSentenceWithGuard(sampleRate, phonemeCount, baseParams) {
                                    params ->
                                    runSentenceInference(env, model, ids, params)
                                }
                            if (totalFrames + audio.size > maxFrames) {
                                throw IOException("Neural synthesis exceeded duration limit")
                            }
                            val sentenceStartFrame = totalFrames
                            writeFloatPcmChunk(audio, pcmOut)
                            totalFrames += audio.size
                            sentenceSpans +=
                                SynthesizedSentenceSpan(
                                    charRange = sentence.charRange,
                                    startFrame = sentenceStartFrame,
                                    frameCount = audio.size,
                                )
                            if (
                                index < sentences.lastIndex &&
                                    totalFrames + pauseSamples <= maxFrames
                            ) {
                                pcmOut.write(ByteArray(pauseSamples * 2))
                                totalFrames += pauseSamples
                            }
                        }
                        if (totalFrames <= 0)
                            throw IOException("Neural synthesis produced empty audio")
                        val pcmBytes = pcmOut.toByteArray()
                        val alignedMarks =
                            alignSentenceWordMarks(text, sampleRate, pcmBytes, sentenceSpans)
                        val wave = PcmWave(sampleRate, 1, pcmBytes, alignedMarks)
                        wave.write(destination)
                        RenderedSpeech(
                            file = destination,
                            milliseconds = wave.durationMs,
                            sampleRate = sampleRate,
                            channels = 1,
                            marks = alignedMarks,
                        )
                    }
                }
            }
        } catch (wrapped: ModelAcquireException) {
            selfHealAfterAcquireFailure(context, language, wrapped.cause)
        }
    }
}
