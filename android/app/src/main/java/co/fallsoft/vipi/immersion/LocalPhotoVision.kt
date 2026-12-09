package co.fallsoft.vipi.immersion

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * On-device ONNX Runtime photo object detector & hierarchical SigLIP2 classifier.
 *
 * Runs strictly locally on CPU (`intraOpNumThreads = 4`, `interOpNumThreads = 1`, `allow_spinning =
 * "0"`) using the pinned Apache-2.0 D-FINE-S Objects365 FP16 + SigLIP2 Q4F16 models verified by
 * [PhotoVisionStore] and bundled `assets/vision/` FP16 word packs.
 */
internal object LocalPhotoVision {
    private const val DFINE_INPUT_SIZE = 640
    private const val SIGLIP2_INPUT_SIZE = 256

    private data class SubPackSpec(val name: String, val file: String, val labels: List<String>)

    private data class VocabPackBundle(
        val dim: Int,
        val dfineLabels: List<String>,
        val coreLabels: List<String>,
        val coreEmbeddings: FloatArray,
        val coreIndexByLabel: Map<String, Int>,
        val coreToSub: Map<String, String>,
        val subPackSpecs: Map<String, SubPackSpec>,
    )

    private val inferenceMutex = Mutex()
    private val sessionLock = Any()

    private var ortEnv: OrtEnvironment? = null
    private var dfineSession: OrtSession? = null
    private var siglip2Session: OrtSession? = null
    private var loadedModelPaths: Pair<String, String>? = null

    private var vocabBundle: VocabPackBundle? = null
    private val loadedSubPacks = HashMap<String, VisionSubPack>()

    suspend fun detectObjects(context: Context, bitmap: Bitmap): List<PhotoVisionTag> {
        val app = context.applicationContext
        val modelFiles = PhotoVisionStore.installedFiles(app) ?: return emptyList()
        return withContext(Dispatchers.Default) {
            inferenceMutex.withLock {
                try {
                    val bundle = loadVocabBundle(app.assets)
                    val (env, dfine, siglip2) = ensureSessions(modelFiles)
                    val safeBitmap =
                        if (bitmap.config == Bitmap.Config.HARDWARE) {
                            bitmap.copy(Bitmap.Config.ARGB_8888, false)
                        } else {
                            bitmap
                        }
                    try {
                        val proposals = runDfine(env, dfine, safeBitmap, bundle.dfineLabels)
                        if (proposals.isEmpty()) return@withLock emptyList()

                        val classified = ArrayList<ClassifiedProposal>(proposals.size)
                        for (index in proposals.indices) {
                            val cropRect =
                                PhotoVisionPipelineCore.neighborAwareCropRect(proposals, index)
                            val embedding =
                                runSiglip2Crop(env, siglip2, safeBitmap, cropRect, bundle.dim)
                                    ?: continue
                            val result =
                                PhotoVisionPipelineCore.classifyProposal(
                                    proposal = proposals[index],
                                    embedding = embedding,
                                    coreLabels = bundle.coreLabels,
                                    coreEmbeddings = bundle.coreEmbeddings,
                                    coreIndexByLabel = bundle.coreIndexByLabel,
                                    coreToSub = bundle.coreToSub,
                                    subPackProvider = { packName ->
                                        loadSubPack(app.assets, bundle, packName)
                                    },
                                    dim = bundle.dim,
                                )
                            if (result != null) classified.add(result)
                        }
                        PhotoVisionPipelineCore.selectObjectTags(classified)
                    } finally {
                        if (safeBitmap !== bitmap && !safeBitmap.isRecycled) {
                            safeBitmap.recycle()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
    }

    /** Releases native ORT sessions when models are removed or memory is reclaimed. */
    fun evict() {
        synchronized(sessionLock) {
            runCatching { dfineSession?.close() }
            runCatching { siglip2Session?.close() }
            dfineSession = null
            siglip2Session = null
            loadedModelPaths = null
        }
    }

    private fun ensureSessions(
        files: PhotoVisionModelFiles
    ): Triple<OrtEnvironment, OrtSession, OrtSession> =
        synchronized(sessionLock) {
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
            runCatching { dfineSession?.close() }
            runCatching { siglip2Session?.close() }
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
                Triple(env, dfine, siglip)
            } finally {
                opts.close()
            }
        }

    private fun loadVocabBundle(assets: AssetManager): VocabPackBundle =
        synchronized(sessionLock) {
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
                        val trigger = triggers.getString(i)
                        coreToSub.putIfAbsent(trigger, packName)
                    }
                }
            }
            VocabPackBundle(
                    dim = dim,
                    dfineLabels = dfineLabels,
                    coreLabels = coreLabels,
                    coreEmbeddings = coreEmbeddings,
                    coreIndexByLabel = coreIndexByLabel,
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
        synchronized(sessionLock) {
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
        val floats =
            try {
                bitmapToChwFloat(scaled, DFINE_INPUT_SIZE, normalizeCentered = false)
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
                        java.nio.LongBuffer.wrap(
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

    private fun runSiglip2Crop(
        env: OrtEnvironment,
        session: OrtSession,
        source: Bitmap,
        cropRect: NormalizedCropRect,
        dim: Int,
    ): FloatArray? {
        val imgW = source.width
        val imgH = source.height
        if (imgW <= 0 || imgH <= 0) return null
        val left = (cropRect.x1 * imgW).roundToInt().coerceIn(0, imgW - 1)
        val top = (cropRect.y1 * imgH).roundToInt().coerceIn(0, imgH - 1)
        val right = (cropRect.x2 * imgW).roundToInt().coerceIn(left + 1, imgW)
        val bottom = (cropRect.y2 * imgH).roundToInt().coerceIn(top + 1, imgH)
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
        val floats =
            try {
                bitmapToChwFloat(scaled, SIGLIP2_INPUT_SIZE, normalizeCentered = true)
            } finally {
                if (scaled !== crop && scaled !== source && !scaled.isRecycled) scaled.recycle()
                if (crop !== source && !crop.isRecycled) crop.recycle()
            }

        val inputName =
            session.inputNames.firstOrNull { it == "pixel_values" } ?: session.inputNames.first()
        val shape = longArrayOf(1L, 3L, SIGLIP2_INPUT_SIZE.toLong(), SIGLIP2_INPUT_SIZE.toLong())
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
                val vec = extractFloatArray(tensor)
                if (vec.size < dim) return null
                val out = if (vec.size == dim) vec else vec.copyOf(dim)
                return PhotoVisionPipelineCore.l2NormalizeInPlace(out)
            }
        }
    }

    private fun bitmapToChwFloat(
        bitmap: Bitmap,
        size: Int,
        normalizeCentered: Boolean,
    ): FloatArray {
        val count = size * size
        val pixels = IntArray(count)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        val out = FloatArray(3 * count)
        val gOffset = count
        val bOffset = 2 * count
        if (normalizeCentered) {
            // (px / 255f - 0.5f) / 0.5f == px / 127.5f - 1f
            val inv = 1f / 127.5f
            for (i in 0 until count) {
                val px = pixels[i]
                out[i] = ((px ushr 16) and 0xFF) * inv - 1f
                out[gOffset + i] = ((px ushr 8) and 0xFF) * inv - 1f
                out[bOffset + i] = (px and 0xFF) * inv - 1f
            }
        } else {
            val inv = 1f / 255f
            for (i in 0 until count) {
                val px = pixels[i]
                out[i] = ((px ushr 16) and 0xFF) * inv
                out[gOffset + i] = ((px ushr 8) and 0xFF) * inv
                out[bOffset + i] = (px and 0xFF) * inv
            }
        }
        return out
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
