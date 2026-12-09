package co.fallsoft.vipi.speech

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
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
            return PiperVoiceConfig(
                sampleRate = audio.getInt("sample_rate"),
                espeakVoice = espeak?.optString("voice", "")?.ifBlank { "en" } ?: "en",
                noiseScale = inference?.optDouble("noise_scale", 0.667)?.toFloat() ?: 0.667f,
                lengthScale = inference?.optDouble("length_scale", 1.0)?.toFloat() ?: 1.0f,
                noiseW = inference?.optDouble("noise_w", 0.8)?.toFloat() ?: 0.8f,
                phonemeIdMap = map,
            )
        }
    }
}

/**
 * Pure Piper VITS phoneme-to-ID encoder matching `piper-phonemize`: NFD-normalizes the IPA clause,
 * prepends BOS (`^`) + PAD (`_`), interleaves every mapped symbol with PAD (`_`), and ends with
 * EOS (`$`).
 */
internal fun piperPhonemeIds(
    ipaSentence: String,
    phonemeIdMap: Map<String, List<Int>>,
): LongArray {
    val bos = phonemeIdMap["^"] ?: listOf(1)
    val eos = phonemeIdMap["$"] ?: listOf(2)
    val pad = phonemeIdMap["_"] ?: listOf(0)
    val normalized = Normalizer.normalize(ipaSentence, Normalizer.Form.NFD)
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

private val wordTokenPattern = Regex("[^\\s.,!?;:。！？、؛،]+")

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
        val frame =
            ((cumulative / totalWeight) * totalFrames).toInt().coerceIn(0, totalFrames - 1)
        cumulative += weights[idx]
        SpeechMark(match.range.first, match.range.last + 1, frame)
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
    private var loaded: LoadedModel? = null

    fun identifier(spec: NeuralVoiceSpec): String = "neural-vits-${spec.id}"

    fun evict(voiceId: String) {
        val toClose =
            synchronized(this) {
                if (loaded?.id == voiceId) {
                    val old = loaded
                    loaded = null
                    old
                } else null
            }
        toClose?.close()
    }

    fun clear() {
        val toClose =
            synchronized(this) {
                val old = loaded
                loaded = null
                old
            }
        toClose?.close()
    }

    suspend fun prepare(context: Context, language: String): String {
        val spec =
            NeuralVoiceCatalog.forLanguage(language)
                ?: throw OfflineVoiceUnavailable(language)
        if (!NeuralVoiceStore.isInstalled(context, language)) {
            throw OfflineVoiceUnavailable(language)
        }
        ensureLoaded(context, spec)
        return identifier(spec)
    }

    private suspend fun ensureLoaded(context: Context, spec: NeuralVoiceSpec): LoadedModel =
        mutex.withLock {
            synchronized(this) { loaded }
                ?.takeIf { it.id == spec.id }
                ?.let {
                    return@withLock it
                }
            withContext(Dispatchers.IO) {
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
                val previous =
                    synchronized(this@NeuralSpeech) {
                        val old = loaded
                        loaded = fresh
                        old
                    }
                previous?.close()
                fresh
            }
        }

    suspend fun render(
        context: Context,
        text: String,
        destination: File,
        language: String,
    ): RenderedSpeech {
        val spec =
            NeuralVoiceCatalog.forLanguage(language)
                ?: throw OfflineVoiceUnavailable(language)
        val model = ensureLoaded(context, spec)
        val sentences =
            try {
                SwahiliSpeech.phonemize(context, text, model.config.espeakVoice)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                SwahiliSpeech.phonemize(context, text, spec.espeakVoice)
            }
        if (sentences.isEmpty()) throw IOException("No phonemes produced for $language")

        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val env = OrtEnvironment.getEnvironment()
                val sampleRate = model.config.sampleRate
                val pauseSamples = (sampleRate * 160L / 1000L).toInt()
                val pcmOut = ByteArrayOutputStream(sampleRate * 2)
                var totalFrames = 0
                val maxFrames = sampleRate * 180

                for ((index, ipaSentence) in sentences.withIndex()) {
                    ensureActive()
                    val ids = piperPhonemeIds(ipaSentence, model.config.phonemeIdMap)
                    if (ids.size <= 3) continue
                    val inputTensor =
                        OnnxTensor.createTensor(
                            env,
                            LongBuffer.wrap(ids),
                            longArrayOf(1L, ids.size.toLong()),
                        )
                    val lengthsTensor =
                        OnnxTensor.createTensor(
                            env,
                            LongBuffer.wrap(longArrayOf(ids.size.toLong())),
                            longArrayOf(1L),
                        )
                    val scalesTensor =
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
                    val sidTensor =
                        if ("sid" in model.session.inputNames) {
                            OnnxTensor.createTensor(
                                env,
                                LongBuffer.wrap(longArrayOf(0L)),
                                longArrayOf(1L),
                            )
                        } else null
                    try {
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
                        inputTensor.close()
                        lengthsTensor.close()
                        scalesTensor.close()
                        sidTensor?.close()
                    }
                    if (index < sentences.lastIndex && totalFrames + pauseSamples <= maxFrames) {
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
