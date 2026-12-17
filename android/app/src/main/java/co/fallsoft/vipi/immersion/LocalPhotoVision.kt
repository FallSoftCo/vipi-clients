package co.fallsoft.vipi.immersion

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.ShortBuffer
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Outcome of an on-device D-FINE-S + SigLIP2 object detection pass. */
internal sealed interface PhotoVisionDetectResult {
    data class Success(val tags: List<PhotoVisionTag>) : PhotoVisionDetectResult

    data object Unavailable : PhotoVisionDetectResult

    data object Failed : PhotoVisionDetectResult
}

/**
 * On-device ONNX Runtime photo object detector & hierarchical SigLIP2 classifier.
 *
 * Runs strictly locally on CPU (`intraOpNumThreads = 4`, `interOpNumThreads = 1`, `allow_spinning =
 * "0"`) using the pinned Apache-2.0 D-FINE-S Objects365 FP16 + SigLIP2 Q4F16 models verified by
 * [PhotoVisionStore] and bundled `assets/vision/` FP16 word packs.
 *
 * All ORT session lifecycle mutations (`ensureSessions`, `run`, and `evict`) serialize under
 * [inferenceMutex] so an active native `OrtSession.run()` can never race `OrtSession.close()`.
 */
internal object LocalPhotoVision {
    private const val DFINE_INPUT_SIZE = 640
    private const val SIGLIP2_INPUT_SIZE = 256
    private const val SIGLIP2_CROP_FLOATS = 3 * SIGLIP2_INPUT_SIZE * SIGLIP2_INPUT_SIZE

    private data class SubPackSpec(val name: String, val file: String, val labels: List<String>)

    private data class VocabPackBundle(
        val dim: Int,
        val dfineLabels: List<String>,
        val coreLabels: List<String>,
        val coreEmbeddings: FloatArray,
        val coreIndexByLabel: Map<String, Int>,
        val personAllowedCoreIndices: IntArray,
        val coreToSub: Map<String, String>,
        val subPackSpecs: Map<String, SubPackSpec>,
    )

    private val inferenceMutex = Mutex()
    private val vocabLock = Any()
    private val evictScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var ortEnv: OrtEnvironment? = null
    private var dfineSession: OrtSession? = null
    private var siglip2Session: OrtSession? = null
    private var loadedModelPaths: Pair<String, String>? = null

    private var vocabBundle: VocabPackBundle? = null
    private val loadedSubPacks = HashMap<String, VisionSubPack>()

    suspend fun detectObjects(context: Context, bitmap: Bitmap): PhotoVisionDetectResult {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return PhotoVisionDetectResult.Failed
        }
        val app = context.applicationContext
        if (withContext(Dispatchers.IO) { PhotoVisionStore.installedFiles(app) } == null) {
            return PhotoVisionDetectResult.Unavailable
        }
        return withContext(Dispatchers.Default) {
            inferenceMutex.withLock {
                if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                    return@withLock PhotoVisionDetectResult.Failed
                }
                val verifiedFiles =
                    withContext(Dispatchers.IO) { PhotoVisionStore.installedFiles(app) }
                        ?: return@withLock PhotoVisionDetectResult.Unavailable
                try {
                    val bundle = loadVocabBundle(app.assets)
                    val (env, dfine, siglip2) = ensureSessionsLocked(verifiedFiles)
                    val safeBitmap =
                        if (bitmap.config == Bitmap.Config.HARDWARE) {
                            bitmap.copy(Bitmap.Config.ARGB_8888, false)
                        } else {
                            bitmap
                        }
                    try {
                        ensureActive()
                        val proposals = runDfine(env, dfine, safeBitmap, bundle.dfineLabels)
                        if (proposals.isEmpty()) {
                            return@withLock PhotoVisionDetectResult.Success(emptyList())
                        }
                        ensureActive()
                        val cropRects =
                            List(proposals.size) { index ->
                                PhotoVisionPipelineCore.neighborAwareCropRect(proposals, index)
                            }
                        val embeddings =
                            runSiglip2Batch(env, siglip2, safeBitmap, cropRects, bundle.dim)
                                ?: return@withLock PhotoVisionDetectResult.Failed

                        val classified = ArrayList<ClassifiedProposal>(proposals.size)
                        for (index in proposals.indices) {
                            val emb = embeddings.getOrNull(index) ?: continue
                            val result =
                                PhotoVisionPipelineCore.classifyProposal(
                                    proposal = proposals[index],
                                    embedding = emb,
                                    coreLabels = bundle.coreLabels,
                                    coreEmbeddings = bundle.coreEmbeddings,
                                    coreIndexByLabel = bundle.coreIndexByLabel,
                                    coreToSub = bundle.coreToSub,
                                    subPackProvider = { packName ->
                                        loadSubPack(app.assets, bundle, packName)
                                    },
                                    dim = bundle.dim,
                                    personAllowedCoreIndices = bundle.personAllowedCoreIndices,
                                )
                            if (result != null) classified.add(result)
                        }
                        PhotoVisionDetectResult.Success(
                            PhotoVisionPipelineCore.selectObjectTags(classified)
                        )
                    } finally {
                        if (safeBitmap !== bitmap && !safeBitmap.isRecycled) {
                            safeBitmap.recycle()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: OrtException) {
                    closeSessionsLocked()
                    val purged =
                        withContext(Dispatchers.IO) { PhotoVisionStore.purgeIfCorrupted(app) }
                    if (purged) PhotoVisionDetectResult.Unavailable
                    else PhotoVisionDetectResult.Failed
                } catch (_: OutOfMemoryError) {
                    closeSessionsLocked()
                    PhotoVisionDetectResult.Failed
                } catch (_: Exception) {
                    PhotoVisionDetectResult.Failed
                }
            }
        }
    }

    /**
     * Safely awaits any active inference run under [inferenceMutex] before closing native ORT
     * sessions. Must be awaited before deleting on-disk model files.
     */
    suspend fun evict() {
        withContext(Dispatchers.Default) { inferenceMutex.withLock { closeSessionsLocked() } }
    }

    /** Non-suspending trigger for memory-trim callbacks (e.g., `Application.onTrimMemory`). */
    fun evictAsync() {
        evictScope.launch { evict() }
    }

    private fun closeOrtSessionsLocked() {
        runCatching { dfineSession?.close() }
        runCatching { siglip2Session?.close() }
        dfineSession = null
        siglip2Session = null
        loadedModelPaths = null
    }

    private fun closeSessionsLocked() {
        closeOrtSessionsLocked()
        synchronized(vocabLock) {
            vocabBundle = null
            loadedSubPacks.clear()
        }
    }

    private fun ensureSessionsLocked(
        files: PhotoVisionModelFiles
    ): Triple<OrtEnvironment, OrtSession, OrtSession> {
        val targetPaths = files.dfineModel.absolutePath to files.siglip2Model.absolutePath
        val existingEnv = ortEnv
        val existingDfine = dfineSession
        val existingSiglip = siglip2Session
        if (
            existingEnv != null &&
                existingDfine != null &&
                existingSiglip != null &&
                loadedModelPaths == targetPaths
        ) {
            return Triple(existingEnv, existingDfine, existingSiglip)
        }
        closeOrtSessionsLocked()
        val env = existingEnv ?: OrtEnvironment.getEnvironment()
        val opts =
            OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(4)
                setInterOpNumThreads(1)
                addConfigEntry("session.intra_op.allow_spinning", "0")
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
        try {
            val dfine = env.createSession(files.dfineModel.absolutePath, opts)
            val siglip =
                try {
                    env.createSession(files.siglip2Model.absolutePath, opts)
                } catch (error: Throwable) {
                    runCatching { dfine.close() }
                    throw error
                }
            ortEnv = env
            dfineSession = dfine
            siglip2Session = siglip
            loadedModelPaths = targetPaths
            return Triple(env, dfine, siglip)
        } finally {
            opts.close()
        }
    }

    private fun loadVocabBundle(assets: AssetManager): VocabPackBundle =
        synchronized(vocabLock) {
            vocabBundle?.let {
                return it
            }
            val json =
                JSONObject(
                    assets.open("vision/vocab-packs.json").bufferedReader().use { it.readText() }
                )
            val dim = json.optInt("embedding_dim", PhotoVisionPipelineCore.EMBEDDING_DIM)
            val dfineArr = json.getJSONArray("dfine_labels")
            val dfineLabels = List(dfineArr.length()) { dfineArr.getString(it) }

            val coreObj = json.getJSONObject("core")
            val coreFile = coreObj.getString("file")
            val coreArr = coreObj.getJSONArray("labels")
            val coreLabels = List(coreArr.length()) { coreArr.getString(it) }
            val coreBytes = assets.open("vision/$coreFile").use { it.readBytes() }
            val coreEmbeddings =
                PhotoVisionPipelineCore.decodeFp16Matrix(coreBytes, coreLabels.size, dim)
            val coreIndexByLabel = coreLabels.withIndex().associate { it.value to it.index }
            val personAllowedCoreIndices =
                coreLabels.indices
                    .filter { coreLabels[it] in PhotoVisionPipelineCore.HUMAN_ROLE_NOUNS }
                    .toIntArray()

            val subObj = json.getJSONObject("sub_packs")
            val coreToSub = LinkedHashMap<String, String>()
            val subSpecs = LinkedHashMap<String, SubPackSpec>()
            val keys = subObj.keys()
            while (keys.hasNext()) {
                val packName = keys.next()
                val packJson = subObj.getJSONObject(packName)
                val file = packJson.getString("file")
                val labelsArr = packJson.getJSONArray("labels")
                val labels = List(labelsArr.length()) { labelsArr.getString(it) }
                subSpecs[packName] = SubPackSpec(packName, file, labels)
                val triggers = packJson.optJSONArray("trigger_core")
                if (triggers != null) {
                    for (i in 0 until triggers.length()) {
                        coreToSub.putIfAbsent(triggers.getString(i), packName)
                    }
                }
            }
            VocabPackBundle(
                    dim = dim,
                    dfineLabels = dfineLabels,
                    coreLabels = coreLabels,
                    coreEmbeddings = coreEmbeddings,
                    coreIndexByLabel = coreIndexByLabel,
                    personAllowedCoreIndices = personAllowedCoreIndices,
                    coreToSub = coreToSub,
                    subPackSpecs = subSpecs,
                )
                .also { vocabBundle = it }
        }

    private fun loadSubPack(
        assets: AssetManager,
        bundle: VocabPackBundle,
        packName: String,
    ): VisionSubPack? =
        synchronized(vocabLock) {
            loadedSubPacks[packName]?.let {
                return it
            }
            val spec = bundle.subPackSpecs[packName] ?: return null
            val bytes = assets.open("vision/${spec.file}").use { it.readBytes() }
            val embeddings =
                PhotoVisionPipelineCore.decodeFp16Matrix(bytes, spec.labels.size, bundle.dim)
            VisionSubPack(packName, spec.labels, embeddings).also { loadedSubPacks[packName] = it }
        }

    private fun runDfine(
        env: OrtEnvironment,
        session: OrtSession,
        source: Bitmap,
        dfineLabels: List<String>,
    ): List<DfineProposal> {
        val scaled = Bitmap.createScaledBitmap(source, DFINE_INPUT_SIZE, DFINE_INPUT_SIZE, true)
        val floats = FloatArray(3 * DFINE_INPUT_SIZE * DFINE_INPUT_SIZE)
        try {
            writeBitmapToChwFloat(
                scaled,
                DFINE_INPUT_SIZE,
                normalizeCentered = false,
                out = floats,
                outOffset = 0,
            )
        } finally {
            if (scaled !== source && !scaled.isRecycled) scaled.recycle()
        }
        val inputName =
            session.inputNames.firstOrNull { it == "pixel_values" } ?: session.inputNames.first()
        val shape = longArrayOf(1L, 3L, DFINE_INPUT_SIZE.toLong(), DFINE_INPUT_SIZE.toLong())
        val pixelTensor = createImageTensor(env, session, inputName, floats, shape)
        val inputs = LinkedHashMap<String, OnnxTensor>(2)
        inputs[inputName] = pixelTensor
        var extraTensor: OnnxTensor? = null
        try {
            if ("orig_target_sizes" in session.inputNames) {
                extraTensor =
                    OnnxTensor.createTensor(
                        env,
                        LongBuffer.wrap(
                            longArrayOf(DFINE_INPUT_SIZE.toLong(), DFINE_INPUT_SIZE.toLong())
                        ),
                        longArrayOf(1L, 2L),
                    )
                inputs["orig_target_sizes"] = extraTensor
            }
            session.run(inputs).use { result ->
                var logitsTensor: OnnxTensor? = null
                var boxesTensor: OnnxTensor? = null
                for (entry in result) {
                    val tensor = entry.value as? OnnxTensor ?: continue
                    val dims = tensor.info.shape
                    when {
                        entry.key == "logits" -> logitsTensor = tensor
                        entry.key == "pred_boxes" || entry.key == "boxes" -> boxesTensor = tensor
                        logitsTensor == null && dims.isNotEmpty() && dims.last() >= 300L ->
                            logitsTensor = tensor
                        boxesTensor == null && dims.isNotEmpty() && dims.last() == 4L ->
                            boxesTensor = tensor
                    }
                }
                val logits = logitsTensor?.let(::extractFloatArray) ?: return emptyList()
                val boxes = boxesTensor?.let(::extractFloatArray) ?: return emptyList()
                val shapeLogits = logitsTensor.info.shape
                val numQueries =
                    if (shapeLogits.size >= 3) shapeLogits[1].toInt()
                    else PhotoVisionPipelineCore.DFINE_NUM_QUERIES
                val numClasses =
                    if (shapeLogits.size >= 3) shapeLogits[2].toInt() else dfineLabels.size
                if (numClasses > dfineLabels.size) return emptyList()
                return PhotoVisionPipelineCore.decodeDfineProposals(
                    logits = logits,
                    boxes = boxes,
                    dfineLabels = dfineLabels,
                    numQueries = numQueries,
                    numClasses = numClasses,
                )
            }
        } finally {
            pixelTensor.close()
            extraTensor?.close()
        }
    }

    /**
     * Runs all [cropRects] in a single batched `[K, 3, 256, 256]` SigLIP2 forward pass for 3-5x
     * faster ARM inference, with safe fallback to single-crop execution if batch > 1 is rejected.
     */
    private fun runSiglip2Batch(
        env: OrtEnvironment,
        session: OrtSession,
        source: Bitmap,
        cropRects: List<NormalizedCropRect>,
        dim: Int,
    ): List<FloatArray?>? {
        val imgW = source.width
        val imgH = source.height
        val count = cropRects.size
        if (imgW <= 0 || imgH <= 0 || count == 0) return emptyList()

        val batchFloats = FloatArray(count * SIGLIP2_CROP_FLOATS)
        for (i in 0 until count) {
            fillCropSlice(source, imgW, imgH, cropRects[i], batchFloats, i * SIGLIP2_CROP_FLOATS)
        }
        val inputName =
            session.inputNames.firstOrNull { it == "pixel_values" } ?: session.inputNames.first()

        val batched =
            try {
                runSiglip2Tensor(env, session, inputName, batchFloats, count, dim)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Only fall back to single-crop execution on runtime Exceptions; let
                // OutOfMemoryError propagate directly to the outer OOM recovery handler.
                null
            }
        if (batched != null && batched.size == count) return batched
        if (count == 1) return batched

        return List(count) { i ->
            val slice =
                batchFloats.copyOfRange(i * SIGLIP2_CROP_FLOATS, (i + 1) * SIGLIP2_CROP_FLOATS)
            runSiglip2Tensor(env, session, inputName, slice, batchSize = 1, dim = dim)
                ?.firstOrNull()
        }
    }

    private fun runSiglip2Tensor(
        env: OrtEnvironment,
        session: OrtSession,
        inputName: String,
        floats: FloatArray,
        batchSize: Int,
        dim: Int,
    ): List<FloatArray>? {
        val shape =
            longArrayOf(
                batchSize.toLong(),
                3L,
                SIGLIP2_INPUT_SIZE.toLong(),
                SIGLIP2_INPUT_SIZE.toLong(),
            )
        createImageTensor(env, session, inputName, floats, shape).use { inputTensor ->
            session.run(mapOf(inputName to inputTensor)).use { result ->
                var chosen: OnnxTensor? = null
                for (entry in result) {
                    val tensor = entry.value as? OnnxTensor ?: continue
                    if (entry.key == "pooler_output" || entry.key == "image_embeds") {
                        chosen = tensor
                        break
                    }
                    val dims = tensor.info.shape
                    if (chosen == null && dims.size == 2 && dims[1].toInt() == dim) {
                        chosen = tensor
                    }
                }
                val tensor = chosen ?: return null
                val raw = extractFloatArray(tensor)
                if (raw.size < batchSize * dim) return null
                return List(batchSize) { i ->
                    val start = i * dim
                    PhotoVisionPipelineCore.l2NormalizeInPlace(raw.copyOfRange(start, start + dim))
                }
            }
        }
    }

    private fun fillCropSlice(
        source: Bitmap,
        imgW: Int,
        imgH: Int,
        cropRect: NormalizedCropRect,
        out: FloatArray,
        outOffset: Int,
    ) {
        val sx1 = if (cropRect.x1.isFinite()) cropRect.x1.coerceIn(0f, 1f) else 0f
        val sy1 = if (cropRect.y1.isFinite()) cropRect.y1.coerceIn(0f, 1f) else 0f
        val sx2 = if (cropRect.x2.isFinite()) cropRect.x2.coerceIn(0f, 1f) else 1f
        val sy2 = if (cropRect.y2.isFinite()) cropRect.y2.coerceIn(0f, 1f) else 1f
        val left = (sx1 * imgW).roundToInt().coerceIn(0, imgW - 1)
        val top = (sy1 * imgH).roundToInt().coerceIn(0, imgH - 1)
        val right = (sx2 * imgW).roundToInt().coerceIn(left + 1, imgW)
        val bottom = (sy2 * imgH).roundToInt().coerceIn(top + 1, imgH)
        val cropW = max(1, right - left)
        val cropH = max(1, bottom - top)

        val crop = Bitmap.createBitmap(source, left, top, cropW, cropH)
        val scaled =
            try {
                Bitmap.createScaledBitmap(crop, SIGLIP2_INPUT_SIZE, SIGLIP2_INPUT_SIZE, true)
            } catch (error: Throwable) {
                if (crop !== source && !crop.isRecycled) crop.recycle()
                throw error
            }
        try {
            writeBitmapToChwFloat(
                scaled,
                SIGLIP2_INPUT_SIZE,
                normalizeCentered = true,
                out = out,
                outOffset = outOffset,
            )
        } finally {
            if (scaled !== crop && scaled !== source && !scaled.isRecycled) scaled.recycle()
            if (crop !== source && !crop.isRecycled) crop.recycle()
        }
    }

    private fun writeBitmapToChwFloat(
        bitmap: Bitmap,
        size: Int,
        normalizeCentered: Boolean,
        out: FloatArray,
        outOffset: Int,
    ) {
        val count = size * size
        val pixels = IntArray(count)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        val gOffset = outOffset + count
        val bOffset = outOffset + 2 * count
        if (normalizeCentered) {
            val inv = 1f / 127.5f
            for (i in 0 until count) {
                val px = pixels[i]
                out[outOffset + i] = ((px ushr 16) and 0xFF) * inv - 1f
                out[gOffset + i] = ((px ushr 8) and 0xFF) * inv - 1f
                out[bOffset + i] = (px and 0xFF) * inv - 1f
            }
        } else {
            val inv = 1f / 255f
            for (i in 0 until count) {
                val px = pixels[i]
                out[outOffset + i] = ((px ushr 16) and 0xFF) * inv
                out[gOffset + i] = ((px ushr 8) and 0xFF) * inv
                out[bOffset + i] = (px and 0xFF) * inv
            }
        }
    }

    private fun createImageTensor(
        env: OrtEnvironment,
        session: OrtSession,
        inputName: String,
        floats: FloatArray,
        shape: LongArray,
    ): OnnxTensor {
        val type = (session.inputInfo[inputName]?.info as? TensorInfo)?.type
        return if (type == OnnxJavaType.FLOAT16) {
            val shorts =
                ShortArray(floats.size) { PhotoVisionPipelineCore.floatToFp16Bits(floats[it]) }
            OnnxTensor.createTensor(env, ShortBuffer.wrap(shorts), shape, OnnxJavaType.FLOAT16)
        } else {
            OnnxTensor.createTensor(env, FloatBuffer.wrap(floats), shape)
        }
    }

    private fun extractFloatArray(tensor: OnnxTensor): FloatArray {
        return when (tensor.info.type) {
            OnnxJavaType.FLOAT16 -> {
                val buf = tensor.shortBuffer
                val rem = buf.remaining()
                val out = FloatArray(rem)
                for (i in 0 until rem) {
                    out[i] = PhotoVisionPipelineCore.fp16ToFloat(buf.get().toInt() and 0xFFFF)
                }
                out
            }
            else -> {
                val buf = tensor.floatBuffer
                val out = FloatArray(buf.remaining())
                buf.get(out)
                out
            }
        }
    }
}
