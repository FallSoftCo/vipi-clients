package co.fallsoft.vipi.speech

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import co.fallsoft.vipi.pronunciation.NativeClipSignatureCore
import co.fallsoft.vipi.pronunciation.PronunciationAcousticFeatureCore
import co.fallsoft.vipi.pronunciation.PronunciationGopCore
import java.io.File
import java.io.FileInputStream
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class DualHeadPronunciationFailure(val reason: String) {
    BLOCKED_IN_EXTENSION("blocked_in_extension"),
    PACK_NOT_INSTALLED("pack_not_installed"),
    CORRUPT_PACK("corrupt_pack"),
    EMPTY_AUDIO("empty_audio"),
    INFERENCE_FAILED("inference_failed"),
}

internal class DualHeadPronunciationException(
    val failure: DualHeadPronunciationFailure,
    message: String = failure.reason,
    cause: Throwable? = null,
) : Exception(message, cause)

internal data class DualHeadPackFiles(
    val id: String,
    val modelFile: File,
    val tokensFile: File,
    val expectedSha256: String?,
    val expectedBytes: Long?,
)

internal data class DualHeadProsodyFrame(
    val pitchSemitones: Double,
    val pitchSlopeSemitones: Double,
    val modalProb: Double,
    val creakyProb: Double,
    val breathyProb: Double,
    val voicedProb: Double,
)

internal data class DualHeadEvaluatedPhone(
    val targetToken: String,
    val heardToken: String,
    val gopLogProb: Double,
    val calibratedDelta: Double,
    val durationMs: Double,
    val meanPitchSemitones: Double,
    val peakCreakyProb: Double,
    val peakBreathyProb: Double,
    val verdict: PronunciationGopCore.PhoneVerdict,
)

internal data class DualHeadRawPass(
    val modelId: String,
    val tokens: List<String>,
    val tokenToId: Map<String, Int>,
    val logProbs: List<DoubleArray>,
    val rawProsody: List<DoubleArray>,
    val prosodyFrames: List<DualHeadProsodyFrame>,
    val clipEmbed: List<DoubleArray>,
    val xRms: DoubleArray,
    val greedyIpaTokens: List<String>,
    val inferenceMs: Double,
)

internal data class DualHeadAnalysisResult(
    val modelId: String,
    val frameCount: Int,
    val vocabSize: Int,
    val inferenceMs: Double,
    val greedyIpaTokens: List<String>,
    val meanVoicedProb: Double,
    val peakCreakyProb: Double,
    val peakBreathyProb: Double,
    val pitchRangeSemitones: Double,
    val pitchSlopeSemitones: Double,
    val alignedPhones: List<DualHeadEvaluatedPhone>,
    val clipEmbedFrames: Int = 0,
    val consumesImmersionQuota: Boolean = PronunciationGopCore.CONSUMES_IMMERSION_QUOTA,
)

/**
 * Clean-room on-device Dual-Head Conformer-CTC pronunciation runner (`$0` server cost, strictly
 * offline, zero `100/24h` immersion quota cost).
 *
 * Reuses Vipi's bundled `onnxruntime-android` runtime and pure-Kotlin
 * [PronunciationAcousticFeatureCore] (85-dim Kaldi Fbank + YIN/CPP/RMS), enforces SHA-256
 * verification and zero-extension load guards via [NativeClipSignatureCore], and automatically
 * evicts the ONNX session after 60 seconds of idle time, on `onTrimMemory`, and on account
 * deletion.
 */
internal object PronunciationDualHeadOnnx {
    private const val PACK_DIR_NAME = "pronunciation-dualhead"
    private const val MODEL_FILE_NAME = "model.onnx"
    private const val TOKENS_FILE_NAME = "tokens.txt"
    private const val MANIFEST_FILE_NAME = "manifest.json"
    private const val BLANK_ID = 0

    private data class LoadedDualHead(
        val id: String,
        val tokens: List<String>,
        val tokenToId: Map<String, Int>,
        val session: OrtSession,
    ) : AutoCloseable {
        override fun close() {
            runCatching { session.close() }
        }
    }

    private val mutex = Mutex()
    private val slot = RefCountedSlot<LoadedDualHead>()
    private val idleScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var lastUsedAtMs: Long = 0L
    @Volatile private var idleEvictJob: Job? = null

    fun packDirectory(context: Context): File = File(context.noBackupFilesDir, PACK_DIR_NAME)

    fun installedPack(context: Context): DualHeadPackFiles? {
        val dir = packDirectory(context)
        val modelFile = File(dir, MODEL_FILE_NAME)
        val tokensFile = File(dir, TOKENS_FILE_NAME)
        if (!modelFile.isFile || !tokensFile.isFile) return null
        val manifestFile = File(dir, MANIFEST_FILE_NAME)
        var id = "vipi-pron-dualhead"
        var sha256: String? = null
        var bytes: Long? = null
        if (manifestFile.isFile) {
            runCatching {
                val obj = JSONObject(manifestFile.readText(Charsets.UTF_8))
                id = obj.optString("id", id).ifBlank { id }
                sha256 = obj.optString("sha256", "").trim().lowercase().ifBlank { null }
                val rawBytes = obj.optLong("bytes", -1L)
                if (rawBytes > 0L) bytes = rawBytes
            }
        }
        return DualHeadPackFiles(
            id = id,
            modelFile = modelFile,
            tokensFile = tokensFile,
            expectedSha256 = sha256,
            expectedBytes = bytes,
        )
    }

    fun isInstalled(context: Context): Boolean = installedPack(context) != null

    internal fun verifyPackFile(pack: DualHeadPackFiles): Boolean {
        if (!pack.modelFile.isFile || !pack.tokensFile.isFile) return false
        val expectedBytes = pack.expectedBytes
        if (expectedBytes != null && pack.modelFile.length() != expectedBytes) return false
        val expectedSha = pack.expectedSha256 ?: return false
        val actualSha = computeSha256Hex(pack.modelFile) ?: return false
        return actualSha.equals(expectedSha, ignoreCase = true)
    }

    internal fun computeSha256Hex(file: File): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }
        .getOrNull()

    fun evictIfIdle(
        nowMs: Long = System.currentTimeMillis(),
        idleTimeoutMs: Long = NativeClipSignatureCore.DEFAULT_IDLE_EVICTION_MS,
    ): Boolean {
        val last = lastUsedAtMs
        if (last <= 0L) return false
        if (NativeClipSignatureCore.shouldEvictIdleSession(last, nowMs, idleTimeoutMs)) {
            clear()
            return true
        }
        return false
    }

    fun clear() {
        idleEvictJob?.cancel()
        idleEvictJob = null
        lastUsedAtMs = 0L
        slot.clear()
    }

    fun clearForAccountDeletion(context: Context) {
        clear()
        val cacheTmp = File(context.cacheDir, PACK_DIR_NAME)
        if (cacheTmp.exists()) runCatching { cacheTmp.deleteRecursively() }
    }

    fun wipeInstalledPack(context: Context) {
        clear()
        val dir = packDirectory(context)
        if (dir.exists()) runCatching { dir.deleteRecursively() }
    }

    internal suspend fun encodeRaw(
        context: Context,
        samples: FloatArray,
        sampleRate: Int = PronunciationAcousticFeatureCore.SAMPLE_RATE,
        isNotificationServiceExtension: Boolean = false,
        packOverride: DualHeadPackFiles? = null,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): DualHeadRawPass {
        if (isNotificationServiceExtension) {
            throw DualHeadPronunciationException(DualHeadPronunciationFailure.BLOCKED_IN_EXTENSION)
        }
        if (samples.isEmpty()) {
            throw DualHeadPronunciationException(DualHeadPronunciationFailure.EMPTY_AUDIO)
        }
        val pack = packOverride ?: installedPack(context)
        val verified =
            if (pack != null) {
                withContext(Dispatchers.IO) { verifyPackFile(pack) }
            } else {
                false
            }
        val allowed =
            NativeClipSignatureCore.shouldAllowModelLoad(
                isNotificationServiceExtension = isNotificationServiceExtension,
                packInstalled = pack != null,
                sha256Verified = verified,
            )
        if (!allowed || pack == null) {
            val failure =
                when {
                    isNotificationServiceExtension ->
                        DualHeadPronunciationFailure.BLOCKED_IN_EXTENSION
                    pack == null -> DualHeadPronunciationFailure.PACK_NOT_INSTALLED
                    else -> DualHeadPronunciationFailure.CORRUPT_PACK
                }
            throw DualHeadPronunciationException(failure)
        }

        val samples16k = PronunciationAcousticFeatureCore.resampleTo16k(samples, sampleRate)
        val features = PronunciationAcousticFeatureCore.extract85Dim(samples16k)
        if (features.frames <= 0) {
            throw DualHeadPronunciationException(DualHeadPronunciationFailure.EMPTY_AUDIO)
        }
        val xRms =
            DoubleArray(features.frames) { f ->
                features.data[f * PronunciationAcousticFeatureCore.FEATURE_DIM + 84].toDouble()
            }

        val lease = mutex.withLock { acquireModelLocked(pack) }
        return try {
            val t0 = System.nanoTime()
            val rawOut = withContext(Dispatchers.Default) { runInference(lease.value, features) }
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
            recordUsageAndScheduleIdleEviction(nowMsProvider())
            DualHeadRawPass(
                modelId = lease.id,
                tokens = lease.value.tokens,
                tokenToId = lease.value.tokenToId,
                logProbs = rawOut.logProbs,
                rawProsody = rawOut.rawProsody,
                prosodyFrames = rawOut.prosodyFrames,
                clipEmbed = rawOut.clipEmbed,
                xRms = xRms,
                greedyIpaTokens = decodeGreedyCtc(rawOut.logProbs, lease.value.tokens),
                inferenceMs = elapsedMs,
            )
        } finally {
            lease.close()
        }
    }

    internal suspend fun analyze(
        context: Context,
        samples: FloatArray,
        sampleRate: Int = PronunciationAcousticFeatureCore.SAMPLE_RATE,
        targetTokens: List<String> = emptyList(),
        nativeSignature: NativeClipSignatureCore.Signature? = null,
        toneSensitive: Boolean = false,
        lengthSensitive: Boolean = false,
        isNotificationServiceExtension: Boolean = false,
        packOverride: DualHeadPackFiles? = null,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): DualHeadAnalysisResult {
        val raw =
            encodeRaw(
                context = context,
                samples = samples,
                sampleRate = sampleRate,
                isNotificationServiceExtension = isNotificationServiceExtension,
                packOverride = packOverride,
                nowMsProvider = nowMsProvider,
            )
        return buildAnalysisResult(
            modelId = raw.modelId,
            tokens = raw.tokens,
            tokenToId = raw.tokenToId,
            logProbs = raw.logProbs,
            prosodyFrames = raw.prosodyFrames,
            inferenceMs = raw.inferenceMs,
            targetTokens = targetTokens,
            nativeSignature = nativeSignature,
            toneSensitive = toneSensitive,
            lengthSensitive = lengthSensitive,
            clipEmbedFrames = raw.clipEmbed.size,
        )
    }

    private fun recordUsageAndScheduleIdleEviction(nowMs: Long) {
        lastUsedAtMs = nowMs
        idleEvictJob?.cancel()
        idleEvictJob = idleScope.launch {
            delay(NativeClipSignatureCore.DEFAULT_IDLE_EVICTION_MS)
            evictIfIdle()
        }
    }

    private suspend fun acquireModelLocked(
        pack: DualHeadPackFiles
    ): RefCountedSlot<LoadedDualHead>.Lease {
        slot.acquireIfMatching(pack.id)?.let {
            return it
        }
        val epoch = slot.epoch()
        return withContext(Dispatchers.IO) {
            val tokens = parseTokens(pack.tokensFile.readText(Charsets.UTF_8))
            val tokenToId = HashMap<String, Int>(tokens.size * 2)
            tokens.forEachIndexed { idx, tok -> tokenToId[tok] = idx }
            val env = OrtEnvironment.getEnvironment()
            val options =
                OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(2)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
            val session =
                try {
                    env.createSession(pack.modelFile.path, options)
                } catch (e: Exception) {
                    throw DualHeadPronunciationException(
                        DualHeadPronunciationFailure.INFERENCE_FAILED,
                        "Dual-head ONNX session creation failed",
                        e,
                    )
                } finally {
                    options.close()
                }
            val loaded = LoadedDualHead(pack.id, tokens, tokenToId, session)
            slot.installAndAcquire(pack.id, loaded, epoch)
        }
    }

    private data class RawInferenceOutput(
        val logProbs: List<DoubleArray>,
        val rawProsody: List<DoubleArray>,
        val prosodyFrames: List<DualHeadProsodyFrame>,
        val clipEmbed: List<DoubleArray>,
    )

    private fun runInference(
        loaded: LoadedDualHead,
        features: PronunciationAcousticFeatureCore.FeatureMatrix,
    ): RawInferenceOutput {
        val env = OrtEnvironment.getEnvironment()
        val xShape = longArrayOf(1L, features.frames.toLong(), features.featureDim.toLong())
        val lenShape = longArrayOf(1L)
        val xTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(features.data), xShape)
        val lenTensor =
            OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(longArrayOf(features.frames.toLong())),
                lenShape,
            )
        try {
            loaded.session.run(mapOf("x" to xTensor, "x_lens" to lenTensor)).use { results ->
                @Suppress("UNCHECKED_CAST") val ipa3d = results[0].value as Array<Array<FloatArray>>
                @Suppress("UNCHECKED_CAST")
                val pros3d = results[1].value as Array<Array<FloatArray>>
                val outLens = (results[2].value as LongArray)
                val tOut =
                    min(
                            outLens.firstOrNull()?.toInt() ?: ipa3d[0].size,
                            min(ipa3d[0].size, pros3d[0].size),
                        )
                        .coerceAtLeast(0)
                val logProbs =
                    List(tOut) { t ->
                        val row = ipa3d[0][t]
                        DoubleArray(row.size) { v -> row[v].toDouble() }
                    }
                val rawPros =
                    List(tOut) { t ->
                        val row = pros3d[0][t]
                        DoubleArray(row.size) { d -> row[d].toDouble() }
                    }
                val prosody = List(tOut) { t -> decodeProsodyFrame(pros3d[0][t]) }
                val clipEmbed =
                    if (results.size() >= 4) {
                        @Suppress("UNCHECKED_CAST")
                        val emb3d = results[3].value as Array<Array<FloatArray>>
                        val embT = min(tOut, emb3d[0].size)
                        List(embT) { t ->
                            val row = emb3d[0][t]
                            DoubleArray(row.size) { d -> row[d].toDouble() }
                        }
                    } else {
                        emptyList()
                    }
                return RawInferenceOutput(logProbs, rawPros, prosody, clipEmbed)
            }
        } catch (e: Exception) {
            throw DualHeadPronunciationException(
                DualHeadPronunciationFailure.INFERENCE_FAILED,
                "Dual-head ONNX inference failed",
                e,
            )
        } finally {
            runCatching { xTensor.close() }
            runCatching { lenTensor.close() }
        }
    }

    internal fun parseTokens(text: String): List<String> =
        text
            .lineSequence()
            .map { line ->
                val trimmed = line.trim()
                val ws = trimmed.indexOfFirst { it.isWhitespace() }
                if (ws > 0) trimmed.substring(0, ws) else trimmed
            }
            .filter { it.isNotEmpty() }
            .toList()

    internal fun decodeProsodyFrame(raw: FloatArray): DualHeadProsodyFrame {
        if (raw.size < 6) {
            return DualHeadProsodyFrame(0.0, 0.0, 1.0, 0.0, 0.0, 0.0)
        }
        val pitchSemi = raw[0].toDouble() * 12.0
        val pitchSlope = raw[1].toDouble() * 6.0
        val l0 = raw[2].toDouble()
        val l1 = raw[3].toDouble()
        val l2 = raw[4].toDouble()
        val m = max(l0, max(l1, l2))
        val e0 = exp(l0 - m)
        val e1 = exp(l1 - m)
        val e2 = exp(l2 - m)
        val sumE = e0 + e1 + e2
        val voiced = 1.0 / (1.0 + exp(-raw[5].toDouble().coerceIn(-30.0, 30.0)))
        return DualHeadProsodyFrame(
            pitchSemitones = pitchSemi,
            pitchSlopeSemitones = pitchSlope,
            modalProb = e0 / sumE,
            creakyProb = e1 / sumE,
            breathyProb = e2 / sumE,
            voicedProb = voiced,
        )
    }

    internal fun buildAnalysisResult(
        modelId: String,
        tokens: List<String>,
        tokenToId: Map<String, Int>,
        logProbs: List<DoubleArray>,
        prosodyFrames: List<DualHeadProsodyFrame>,
        inferenceMs: Double,
        targetTokens: List<String>,
        nativeSignature: NativeClipSignatureCore.Signature?,
        toneSensitive: Boolean,
        lengthSensitive: Boolean,
        clipEmbedFrames: Int = 0,
    ): DualHeadAnalysisResult {
        val greedy = decodeGreedyCtc(logProbs, tokens)
        val effectiveTargets = targetTokens.ifEmpty { nativeSignature?.ipaTokens.orEmpty() }
        val targetIds = effectiveTargets.mapNotNull { tokenToId[it] }
        val aligned =
            if (targetIds.isNotEmpty() && logProbs.isNotEmpty()) {
                PronunciationGopCore.alignAndScoreGop(
                    logProbs = logProbs.toTypedArray(),
                    targetIds = targetIds.toIntArray(),
                    blankId = BLANK_ID,
                )
            } else {
                emptyList()
            }

        val totalAlignedFrames = max(1, aligned.sumOf { max(1, it.endFrame - it.startFrame + 1) })
        val evaluated = aligned.mapIndexed { idx, score ->
            val targetTok = tokens.getOrElse(score.targetId) { "?" }
            val heardTok = tokens.getOrElse(score.heardId) { "?" }
            val refBaseline = nativeSignature?.phoneBaselineLogProbs?.getOrNull(idx) ?: 0.0
            val delta = PronunciationGopCore.calibratedGopDelta(score.gopLogProb, refBaseline)
            val frameLo = score.startFrame.coerceIn(0, max(0, prosodyFrames.size - 1))
            val frameHi = score.endFrame.coerceIn(frameLo, max(0, prosodyFrames.size - 1))
            var pitchSum = 0.0
            var pitchCount = 0
            var peakCreaky = 0.0
            var peakBreathy = 0.0
            if (prosodyFrames.isNotEmpty()) {
                for (t in frameLo..frameHi) {
                    val pf = prosodyFrames[t]
                    if (pf.voicedProb >= 0.45) {
                        pitchSum += pf.pitchSemitones
                        pitchCount++
                    }
                    if (pf.creakyProb > peakCreaky) peakCreaky = pf.creakyProb
                    if (pf.breathyProb > peakBreathy) peakBreathy = pf.breathyProb
                }
            }
            val meanPitch = if (pitchCount > 0) pitchSum / pitchCount else 0.0
            val expectedPhonation = nativeSignature?.phonationFlags?.getOrNull(idx)
            val expectedDurRatio = nativeSignature?.relativeDurationRatios?.getOrNull(idx) ?: 1.0
            val actualShare =
                max(1, score.endFrame - score.startFrame + 1).toDouble() / totalAlignedFrames
            val relDurRatio =
                if (expectedDurRatio > 0.0 && nativeSignature != null) {
                    (actualShare * aligned.size) / expectedDurRatio
                } else {
                    1.0
                }
            val verdict =
                PronunciationGopCore.fuseDualHeadPhoneFeedback(
                    PronunciationGopCore.DualHeadFusionInput(
                        rawGop = score.gopLogProb,
                        nativeRefGop = refBaseline,
                        pitchMaeSemi = 0.0,
                        expectedCreaky =
                            expectedPhonation == NativeClipSignatureCore.PhonationClass.CREAKY,
                        learnerCreakyProb = peakCreaky,
                        expectedBreathy =
                            expectedPhonation == NativeClipSignatureCore.PhonationClass.BREATHY,
                        learnerBreathyProb = peakBreathy,
                        relativeDurationRatio = relDurRatio,
                        toneSensitive = toneSensitive,
                        lengthSensitive = lengthSensitive,
                    )
                )
            DualHeadEvaluatedPhone(
                targetToken = targetTok,
                heardToken = heardTok,
                gopLogProb = score.gopLogProb,
                calibratedDelta = delta,
                durationMs = score.durationMs,
                meanPitchSemitones = meanPitch,
                peakCreakyProb = peakCreaky,
                peakBreathyProb = peakBreathy,
                verdict = verdict,
            )
        }

        val summary = summarizeProsody(prosodyFrames)
        return DualHeadAnalysisResult(
            modelId = modelId,
            frameCount = logProbs.size,
            vocabSize = tokens.size,
            inferenceMs = inferenceMs,
            greedyIpaTokens = greedy,
            meanVoicedProb = summary.meanVoiced,
            peakCreakyProb = summary.peakCreaky,
            peakBreathyProb = summary.peakBreathy,
            pitchRangeSemitones = summary.pitchRange,
            pitchSlopeSemitones = summary.pitchSlope,
            alignedPhones = evaluated,
            clipEmbedFrames = clipEmbedFrames,
        )
    }

    private fun decodeGreedyCtc(
        logProbs: List<DoubleArray>,
        tokens: List<String>,
    ): List<String> {
        val out = ArrayList<String>()
        var prev = -1
        for (row in logProbs) {
            if (row.isEmpty()) continue
            var bestIdx = 0
            var bestVal = row[0]
            for (v in 1 until row.size) {
                if (row[v] > bestVal) {
                    bestVal = row[v]
                    bestIdx = v
                }
            }
            if (bestIdx != prev && bestIdx != BLANK_ID) {
                tokens.getOrNull(bestIdx)?.let { out.add(it) }
            }
            prev = bestIdx
        }
        return out
    }

    private data class ProsodySummary(
        val meanVoiced: Double,
        val peakCreaky: Double,
        val peakBreathy: Double,
        val pitchRange: Double,
        val pitchSlope: Double,
    )

    private fun summarizeProsody(frames: List<DualHeadProsodyFrame>): ProsodySummary {
        if (frames.isEmpty()) return ProsodySummary(0.0, 0.0, 0.0, 0.0, 0.0)
        var voicedSum = 0.0
        var peakCreaky = 0.0
        var peakBreathy = 0.0
        val voicedPitches = ArrayList<Double>()
        for (f in frames) {
            voicedSum += f.voicedProb
            if (f.creakyProb > peakCreaky) peakCreaky = f.creakyProb
            if (f.breathyProb > peakBreathy) peakBreathy = f.breathyProb
            if (f.voicedProb >= 0.5) voicedPitches.add(f.pitchSemitones)
        }
        val range =
            if (voicedPitches.size >= 2) {
                (voicedPitches.maxOrNull() ?: 0.0) - (voicedPitches.minOrNull() ?: 0.0)
            } else {
                0.0
            }
        val slope =
            if (voicedPitches.size >= 4) {
                val quarter = max(1, voicedPitches.size / 4)
                val headMed = medianOf(voicedPitches.take(quarter))
                val tailMed = medianOf(voicedPitches.takeLast(quarter))
                tailMed - headMed
            } else {
                0.0
            }
        return ProsodySummary(
            meanVoiced = voicedSum / frames.size,
            peakCreaky = peakCreaky,
            peakBreathy = peakBreathy,
            pitchRange = range,
            pitchSlope = slope,
        )
    }

    private fun medianOf(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else 0.5 * (sorted[mid - 1] + sorted[mid])
    }
}
