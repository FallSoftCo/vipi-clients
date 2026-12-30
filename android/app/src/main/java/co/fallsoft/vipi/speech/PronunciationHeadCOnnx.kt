package co.fallsoft.vipi.speech

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import co.fallsoft.vipi.pronunciation.NativeClipSignatureCore
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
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

internal data class HeadCPackFiles(
    val id: String,
    val modelFile: File,
    val expectedSha256: String?,
    val expectedBytes: Long?,
)

/**
 * Lazy-loaded `2.01 MB` `Head-C` Pre-LN Transformer scorer (`vipi-pron-scorer-headc-v3.int8.onnx`),
 * computing calibrated human phone accuracy, mispronunciation logits, and 5 sentence scores in
 * `~1.5 ms` on CPU (`$0` server cost, strictly offline, zero `100/24h` quota consumption).
 */
internal object PronunciationHeadCOnnx {
    private const val MODEL_FILE_NAME = "headc.onnx"
    private const val MANIFEST_FILE_NAME = "manifest.json"

    private data class LoadedHeadC(
        val id: String,
        val session: OrtSession,
    ) : AutoCloseable {
        override fun close() {
            runCatching { session.close() }
        }
    }

    private val mutex = Mutex()
    private val slot = RefCountedSlot<LoadedHeadC>()
    private val idleScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var lastUsedAtMs: Long = 0L
    @Volatile private var idleEvictJob: Job? = null

    fun installedPack(context: Context): HeadCPackFiles? {
        val dir = PronunciationDualHeadOnnx.packDirectory(context)
        val modelFile = File(dir, MODEL_FILE_NAME)
        if (!modelFile.isFile) return null
        val manifestFile = File(dir, MANIFEST_FILE_NAME)
        var id = "vipi-pron-headc-v3"
        var sha256: String? = null
        var bytes: Long? = null
        if (manifestFile.isFile) {
            runCatching {
                val obj = JSONObject(manifestFile.readText(Charsets.UTF_8))
                id = obj.optString("headc_id", id).ifBlank { id }
                sha256 = obj.optString("headc_sha256", "").trim().lowercase().ifBlank { null }
                val rawBytes = obj.optLong("headc_bytes", -1L)
                if (rawBytes > 0L) bytes = rawBytes
            }
        }
        return HeadCPackFiles(id, modelFile, sha256, bytes)
    }

    internal fun verifyPackFile(pack: HeadCPackFiles): Boolean {
        if (!pack.modelFile.isFile) return false
        val expectedBytes = pack.expectedBytes
        if (expectedBytes != null && pack.modelFile.length() != expectedBytes) return false
        val expectedSha = pack.expectedSha256 ?: return false
        val actualSha = PronunciationDualHeadOnnx.computeSha256Hex(pack.modelFile) ?: return false
        return actualSha.equals(expectedSha, ignoreCase = true)
    }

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

    internal suspend fun score(
        context: Context,
        batch: PronunciationV3Core.HeadCFeatureBatch,
        isNotificationServiceExtension: Boolean = false,
        packOverride: HeadCPackFiles? = null,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ): PronunciationV3Core.HeadCScores? {
        if (isNotificationServiceExtension || batch.phoneIds.isEmpty()) return null
        val pack = packOverride ?: installedPack(context) ?: return null
        val verified = withContext(Dispatchers.IO) { verifyPackFile(pack) }
        val allowed =
            NativeClipSignatureCore.shouldAllowModelLoad(
                isNotificationServiceExtension = isNotificationServiceExtension,
                packInstalled = true,
                sha256Verified = verified,
            )
        if (!allowed) return null

        val lease = mutex.withLock { acquireModelLocked(pack) }
        return try {
            val scores = withContext(Dispatchers.Default) { runInference(lease.value, batch) }
            recordUsageAndScheduleIdleEviction(nowMsProvider())
            scores
        } finally {
            lease.close()
        }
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
        pack: HeadCPackFiles
    ): RefCountedSlot<LoadedHeadC>.Lease {
        slot.acquireIfMatching(pack.id)?.let {
            return it
        }
        val epoch = slot.epoch()
        return withContext(Dispatchers.IO) {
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
                        "Head-C ONNX session creation failed",
                        e,
                    )
                } finally {
                    options.close()
                }
            slot.installAndAcquire(pack.id, LoadedHeadC(pack.id, session), epoch)
        }
    }

    private fun runInference(
        loaded: LoadedHeadC,
        batch: PronunciationV3Core.HeadCFeatureBatch,
    ): PronunciationV3Core.HeadCScores {
        val lCount = batch.phoneIds.size
        val dim = PronunciationV3Core.HEAD_C_FEATURE_DIM
        val flatFeats = FloatArray(lCount * dim)
        for (i in 0 until lCount) {
            System.arraycopy(batch.features[i], 0, flatFeats, i * dim, dim)
        }
        val env = OrtEnvironment.getEnvironment()
        val featsTensor =
            OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(flatFeats),
                longArrayOf(1L, lCount.toLong(), dim.toLong()),
            )
        val idsTensor =
            OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(batch.phoneIds),
                longArrayOf(1L, lCount.toLong()),
            )
        val lensTensor =
            OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(longArrayOf(lCount.toLong())),
                longArrayOf(1L),
            )
        try {
            val inputs =
                mapOf("feats" to featsTensor, "phone_ids" to idsTensor, "lengths" to lensTensor)
            loaded.session.run(inputs).use { results ->
                @Suppress("UNCHECKED_CAST") val pa2d = results[0].value as Array<FloatArray>
                @Suppress("UNCHECKED_CAST") val pm2d = results[1].value as Array<FloatArray>
                @Suppress("UNCHECKED_CAST") val ss2d = results[2].value as Array<FloatArray>
                val pa = DoubleArray(lCount) { idx -> pa2d[0][idx].toDouble() }
                val pm = DoubleArray(lCount) { idx -> pm2d[0][idx].toDouble() }
                val ss = ss2d[0]
                return PronunciationV3Core.HeadCScores(
                    phoneAccuracy = pa,
                    phoneMispLogit = pm,
                    sentenceAccuracy = ss.getOrElse(0) { 0f }.toDouble(),
                    sentenceCompleteness = ss.getOrElse(1) { 0f }.toDouble(),
                    sentenceFluency = ss.getOrElse(2) { 0f }.toDouble(),
                    sentenceProsodic = ss.getOrElse(3) { 0f }.toDouble(),
                    sentenceTotal = ss.getOrElse(4) { 0f }.toDouble(),
                )
            }
        } catch (e: Exception) {
            throw DualHeadPronunciationException(
                DualHeadPronunciationFailure.INFERENCE_FAILED,
                "Head-C ONNX inference failed",
                e,
            )
        } finally {
            runCatching { featsTensor.close() }
            runCatching { idsTensor.close() }
            runCatching { lensTensor.close() }
        }
    }
}
