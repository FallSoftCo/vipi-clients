package co.fallsoft.vipi.immersion

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import co.fallsoft.vipi.core.suspendRunCatching
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface PhotoTextOcrProgress {
    data object Scanning : PhotoTextOcrProgress

    data class DownloadingModel(val script: MlKitOcrScript, val progress: Float?) :
        PhotoTextOcrProgress
}

internal sealed interface PhotoTextRecognitionOutcome {
    data class Ready(
        val rawLines: List<OcrLineInput>,
        val mergedBlocks: List<MergedOcrBlock>,
        val backgroundStatsByBlockId: Map<String, BackgroundSampleStats>,
        val scriptSupport: OcrLanguagePairSupport,
    ) : PhotoTextRecognitionOutcome

    data class UnsupportedScript(val unsupportedLanguages: List<String>) :
        PhotoTextRecognitionOutcome

    data class DownloadingInBackground(val script: MlKitOcrScript) : PhotoTextRecognitionOutcome

    data object ModuleUnavailable : PhotoTextRecognitionOutcome

    data object NoTextFound : PhotoTextRecognitionOutcome
}

/**
 * 0 MB on-device photo text recognition backed by Google Play Services ML Kit Text Recognition v2.
 *
 * Explicitly checks and urgently installs optional Play Services script modules via
 * [ModuleInstall.getClient] so first-run requests report clean model-download progress instead of
 * silently returning empty. Extracts oriented 4-corner [OcrQuad] geometry from ML Kit `Text.Line`
 * `cornerPoints` (falling back to `boundingBox` corners) and samples local border-pixel luminance
 * statistics for WCAG AA contrast & busy-meme scene routing.
 */
internal object PhotoTextRecognizer {
    internal var progressMainDispatcher: (() -> Unit) -> Unit = ::dispatchProgressOnMain

    private fun dispatchProgressOnMain(action: () -> Unit) {
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            action()
        } else {
            Handler(mainLooper).post(action)
        }
    }

    internal fun emitProgressOnMain(
        onProgress: (PhotoTextOcrProgress) -> Unit,
        progress: PhotoTextOcrProgress,
        finished: AtomicBoolean = AtomicBoolean(false),
    ) {
        progressMainDispatcher { if (!finished.get()) onProgress(progress) }
    }

    private suspend fun emitSuspendProgressOnMain(
        onProgress: (PhotoTextOcrProgress) -> Unit,
        progress: PhotoTextOcrProgress,
        finished: AtomicBoolean,
    ) {
        withContext(Dispatchers.Main.immediate) {
            if (!finished.get()) onProgress(progress)
        }
    }

    private enum class ModuleInstallOutcome {
        READY,
        PENDING_BACKGROUND,
        INSTALL_FAILED,
        CHECK_FALLBACK,
    }

    private fun createRecognizer(script: MlKitOcrScript): TextRecognizer =
        when (script) {
            MlKitOcrScript.CHINESE ->
                TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
            MlKitOcrScript.JAPANESE ->
                TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            MlKitOcrScript.KOREAN ->
                TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
            MlKitOcrScript.DEVANAGARI ->
                TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            MlKitOcrScript.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }

    /**
     * Returns whether ML Kit `ModuleInstall` is allowed to trigger a download under the current
     * network state. Background prefetches and unconsented requests require unmetered Wi-Fi;
     * explicit cellular consent permits downloads on any connected network.
     */
    internal fun isModuleInstallPermitted(context: Context, allowCellular: Boolean): Boolean {
        val net = currentPackNetwork(context)
        return net.wifi || (allowCellular && net.connected)
    }

    /** Non-blocking deferred prefetch of Play Services ML Kit OCR modules for a language pair. */
    suspend fun prefetchModules(
        context: Context,
        targetLanguage: String,
        knownLanguage: String,
        allowCellular: Boolean = false,
    ) {
        if (!isModuleInstallPermitted(context, allowCellular)) return
        val support = PhotoTextSceneRouter.evaluateLanguagePair(targetLanguage, knownLanguage)
        if (support.scriptsToTry.isEmpty()) return
        withContext(Dispatchers.Default) {
            val client =
                suspendRunCatching { ModuleInstall.getClient(context.applicationContext) }
                    .getOrNull() ?: return@withContext
            val recognizers =
                support.scriptsToTry.mapNotNull {
                    suspendRunCatching { createRecognizer(it) }.getOrNull()
                }
            try {
                for (recognizer in recognizers) {
                    if (!isModuleInstallPermitted(context, allowCellular)) break
                    val available = suspendRunCatching {
                        withTimeoutOrNull(4_000L) {
                            client.areModulesAvailable(recognizer).await().areModulesAvailable()
                        }
                    }
                        .getOrNull()
                    if (available == false) {
                        suspendRunCatching { client.deferredInstall(recognizer).await() }
                    }
                }
            } finally {
                recognizers.forEach { suspendRunCatching { it.close() } }
            }
        }
    }

    /**
     * Full on-demand OCR pipeline for Wave 5B-2 Photo Text Immersion: checks script support,
     * ensures Play Services ML Kit module availability (with urgent install progress), extracts
     * oriented [OcrQuad] lines, merges paragraphs, and samples local backdrop luminance/stdev.
     */
    suspend fun recognizeBlocks(
        context: Context,
        bitmap: Bitmap,
        targetLanguage: String,
        knownLanguage: String,
        allowCellular: Boolean = false,
        onProgress: (PhotoTextOcrProgress) -> Unit = {},
    ): PhotoTextRecognitionOutcome {
        val support = PhotoTextSceneRouter.evaluateLanguagePair(targetLanguage, knownLanguage)
        if (support.level == OcrScriptSupportLevel.UNSUPPORTED || support.scriptsToTry.isEmpty()) {
            return PhotoTextRecognitionOutcome.UnsupportedScript(support.unsupportedLanguages)
        }
        if (bitmap.width <= 0 || bitmap.height <= 0 || bitmap.isRecycled) {
            return PhotoTextRecognitionOutcome.NoTextFound
        }
        return withContext(Dispatchers.Default) {
            val finished = AtomicBoolean(false)
            val safeBitmap =
                if (bitmap.config == Bitmap.Config.HARDWARE) {
                    bitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    bitmap
                }
            try {
                val input = InputImage.fromBitmap(safeBitmap, 0)
                var anyProcessed = false
                var pendingDownloadScript: MlKitOcrScript? = null
                for (script in support.scriptsToTry) {
                    val recognizer =
                        try {
                            createRecognizer(script)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Throwable) {
                            continue
                        }
                    try {
                        val installOutcome =
                            ensureModuleAvailable(
                                context = context.applicationContext,
                                recognizer = recognizer,
                                script = script,
                                urgentInstall = true,
                                allowCellular = allowCellular,
                                onProgress = onProgress,
                                finished = finished,
                            )
                        if (installOutcome == ModuleInstallOutcome.PENDING_BACKGROUND) {
                            pendingDownloadScript = script
                            continue
                        }
                        if (installOutcome == ModuleInstallOutcome.INSTALL_FAILED) {
                            continue
                        }
                        emitSuspendProgressOnMain(
                            onProgress,
                            PhotoTextOcrProgress.Scanning,
                            finished,
                        )
                        val result = runSingleScript(input, recognizer)
                        if (result == null) {
                            continue
                        }
                        anyProcessed = true
                        val lines =
                            extractOrientedLines(
                                result = result,
                                imageWidth = safeBitmap.width,
                                imageHeight = safeBitmap.height,
                                fallbackScriptCode = script.code,
                            )
                        val merged = PhotoTextOverlayLayout.mergeLines(lines)
                        val contentBlocks = merged.filter { it.role == OcrTextRole.CONTENT }
                        if (contentBlocks.isNotEmpty()) {
                            val bgStats = sampleBlockBackgrounds(safeBitmap, contentBlocks)
                            return@withContext PhotoTextRecognitionOutcome.Ready(
                                rawLines = lines,
                                mergedBlocks = merged,
                                backgroundStatsByBlockId = bgStats,
                                scriptSupport = support,
                            )
                        }
                    } finally {
                        suspendRunCatching { recognizer.close() }
                    }
                }
                when {
                    pendingDownloadScript != null ->
                        PhotoTextRecognitionOutcome.DownloadingInBackground(pendingDownloadScript)
                    !anyProcessed -> PhotoTextRecognitionOutcome.ModuleUnavailable
                    support.level == OcrScriptSupportLevel.PARTIAL ->
                        PhotoTextRecognitionOutcome.UnsupportedScript(support.unsupportedLanguages)
                    else -> PhotoTextRecognitionOutcome.NoTextFound
                }
            } finally {
                finished.set(true)
                if (safeBitmap !== bitmap && !safeBitmap.isRecycled) {
                    safeBitmap.recycle()
                }
            }
        }
    }

    /**
     * Compact OCR pass for `PhotoVisionOverlay` floating tag pins. Uses `deferredInstall` when
     * [context] is supplied so missing Play Services script modules never block object labels.
     */
    suspend fun recognize(
        bitmap: Bitmap,
        targetLanguage: String,
        knownLanguage: String,
        context: Context? = null,
        allowCellular: Boolean = false,
    ): List<PhotoVisionTag> {
        if (bitmap.width <= 0 || bitmap.height <= 0 || bitmap.isRecycled) return emptyList()
        val support = PhotoTextSceneRouter.evaluateLanguagePair(targetLanguage, knownLanguage)
        if (support.scriptsToTry.isEmpty()) return emptyList()
        return withContext(Dispatchers.Default) {
            val safeBitmap =
                if (bitmap.config == Bitmap.Config.HARDWARE) {
                    bitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    bitmap
                }
            try {
                val input = InputImage.fromBitmap(safeBitmap, 0)
                for (script in support.scriptsToTry) {
                    val recognizer =
                        try {
                            createRecognizer(script)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Throwable) {
                            continue
                        }
                    try {
                        if (context != null) {
                            val installOutcome =
                                ensureModuleAvailable(
                                    context = context.applicationContext,
                                    recognizer = recognizer,
                                    script = script,
                                    urgentInstall = false,
                                    allowCellular = allowCellular,
                                    onProgress = {},
                                )
                            if (
                                installOutcome == ModuleInstallOutcome.PENDING_BACKGROUND ||
                                    installOutcome == ModuleInstallOutcome.INSTALL_FAILED
                            ) {
                                continue
                            }
                        }
                        val result = runSingleScript(input, recognizer)
                        if (result != null) {
                            val candidates =
                                extractCandidates(
                                    result,
                                    safeBitmap.width,
                                    safeBitmap.height,
                                    script.code,
                                )
                            val filtered = PhotoVisionPipelineCore.filterOcrCandidates(candidates)
                            if (filtered.isNotEmpty() || script == support.scriptsToTry.last()) {
                                return@withContext filtered
                            }
                        }
                    } finally {
                        suspendRunCatching { recognizer.close() }
                    }
                }
                emptyList()
            } finally {
                if (safeBitmap !== bitmap && !safeBitmap.isRecycled) {
                    safeBitmap.recycle()
                }
            }
        }
    }

    private suspend fun ensureModuleAvailable(
        context: Context,
        recognizer: TextRecognizer,
        script: MlKitOcrScript,
        urgentInstall: Boolean,
        allowCellular: Boolean,
        onProgress: (PhotoTextOcrProgress) -> Unit,
        finished: AtomicBoolean = AtomicBoolean(false),
    ): ModuleInstallOutcome {
        val client =
            try {
                ModuleInstall.getClient(context)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                return ModuleInstallOutcome.CHECK_FALLBACK
            }
        val available =
            try {
                withTimeoutOrNull(5_000L) {
                    client.areModulesAvailable(recognizer).await().areModulesAvailable()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                // Fall through and let recognizer.process decide on older/unusual GMS builds.
                return ModuleInstallOutcome.CHECK_FALLBACK
            }
        if (available == true) return ModuleInstallOutcome.READY
        if (!isModuleInstallPermitted(context, allowCellular)) {
            return ModuleInstallOutcome.INSTALL_FAILED
        }
        if (!urgentInstall) {
            suspendRunCatching { client.deferredInstall(recognizer).await() }
            return ModuleInstallOutcome.PENDING_BACKGROUND
        }

        emitSuspendProgressOnMain(
            onProgress,
            PhotoTextOcrProgress.DownloadingModel(script, progress = null),
            finished,
        )
        val completion = CompletableDeferred<ModuleInstallOutcome>()
        val listener = InstallStatusListener { update ->
            when (update.installState) {
                ModuleInstallStatusUpdate.InstallState.STATE_PENDING -> {
                    emitProgressOnMain(
                        onProgress,
                        PhotoTextOcrProgress.DownloadingModel(script, null),
                        finished,
                    )
                }
                ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOADING -> {
                    val info = update.progressInfo
                    val fraction =
                        if (info != null && info.totalBytesToDownload > 0L) {
                            (info.bytesDownloaded.toFloat() / info.totalBytesToDownload.toFloat())
                                .coerceIn(0f, 1f)
                        } else {
                            null
                        }
                    emitProgressOnMain(
                        onProgress,
                        PhotoTextOcrProgress.DownloadingModel(script, fraction),
                        finished,
                    )
                }
                ModuleInstallStatusUpdate.InstallState.STATE_INSTALLING -> {
                    emitProgressOnMain(
                        onProgress,
                        PhotoTextOcrProgress.DownloadingModel(script, 1f),
                        finished,
                    )
                }
                ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> {
                    completion.complete(ModuleInstallOutcome.READY)
                }
                ModuleInstallStatusUpdate.InstallState.STATE_FAILED,
                ModuleInstallStatusUpdate.InstallState.STATE_CANCELED -> {
                    completion.complete(ModuleInstallOutcome.INSTALL_FAILED)
                }
            }
        }
        return try {
            val request =
                ModuleInstallRequest.newBuilder().addApi(recognizer).setListener(listener).build()
            val response =
                withTimeoutOrNull(8_000L) { client.installModules(request).await() }
                    ?: return ModuleInstallOutcome.INSTALL_FAILED
            if (response.areModulesAlreadyInstalled()) {
                ModuleInstallOutcome.READY
            } else {
                withTimeoutOrNull(25_000L) { completion.await() }
                    ?: ModuleInstallOutcome.PENDING_BACKGROUND
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            ModuleInstallOutcome.INSTALL_FAILED
        } finally {
            suspendRunCatching { client.unregisterListener(listener) }
        }
    }

    private suspend fun runSingleScript(input: InputImage, recognizer: TextRecognizer): Text? =
        try {
            withTimeoutOrNull(8_000L) { recognizer.process(input).await() }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            null
        }

    /**
     * Extracts oriented 4-point [OcrQuad] lines from ML Kit `Text.Line.cornerPoints`, falling back
     * to `boundingBox` corners if `cornerPoints` is null or malformed.
     */
    internal fun extractOrientedLines(
        result: Text,
        imageWidth: Int,
        imageHeight: Int,
        fallbackScriptCode: String,
    ): List<OcrLineInput> {
        if (imageWidth <= 0 || imageHeight <= 0) return emptyList()
        val out = ArrayList<OcrLineInput>()
        var idx = 0
        for (block in result.textBlocks) {
            for (line in block.lines) {
                val text = line.text.trim()
                if (text.isEmpty()) continue
                val corners =
                    line.cornerPoints
                        ?.takeIf { it.size == 4 }
                        ?.map { pt -> pt.x.toFloat() to pt.y.toFloat() }
                val fallbackBox =
                    line.boundingBox?.let { rect ->
                        floatArrayOf(
                            rect.left.toFloat(),
                            rect.top.toFloat(),
                            rect.right.toFloat(),
                            rect.bottom.toFloat(),
                        )
                    }
                val quad =
                    OcrQuad.fromPixelGeometry(
                        cornerPoints = corners,
                        fallbackBounds = fallbackBox,
                        imageWidth = imageWidth,
                        imageHeight = imageHeight,
                    ) ?: continue
                val conf = line.confidence.takeIf { it.isFinite() && it > 0f } ?: 0.85f
                val script =
                    line.recognizedLanguage
                        .takeIf { it.isNotBlank() && it != "und" }
                        ?.let { PhotoTextSceneRouter.scriptForLanguage(it)?.code }
                        ?: fallbackScriptCode
                out.add(
                    OcrLineInput(
                        id = "ocr-line-${idx++}",
                        text = text,
                        confidence = conf.coerceIn(0f, 1f),
                        quad = quad,
                        script = script,
                    )
                )
            }
        }
        return out
    }

    /**
     * Samples border pixels around [bounds] inside [bitmap] without allocating full-image copies,
     * feeding [PhotoTextOverlayLayout.analyzeBackgroundSamples] for contrast & busy-meme routing.
     */
    internal fun sampleBorderPixels(
        bitmap: Bitmap,
        bounds: PhotoVisionBox,
        padPx: Int = 4,
    ): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0 || bitmap.isRecycled || bitmap.config == Bitmap.Config.HARDWARE) {
            return IntArray(0)
        }
        val x1 = ((bounds.x1 / 1000f) * w - padPx).roundToInt().coerceIn(0, w - 1)
        val y1 = ((bounds.y1 / 1000f) * h - padPx).roundToInt().coerceIn(0, h - 1)
        val x2 = ((bounds.x2 / 1000f) * w + padPx).roundToInt().coerceIn(x1, w - 1)
        val y2 = ((bounds.y2 / 1000f) * h + padPx).roundToInt().coerceIn(y1, h - 1)
        val stepX = max(1, (x2 - x1) / 24)
        val stepY = max(1, (y2 - y1) / 12)
        val out = ArrayList<Int>(72)
        var x = x1
        while (x <= x2) {
            out.add(bitmap.getPixel(x, y1))
            out.add(bitmap.getPixel(x, y2))
            x += stepX
        }
        var y = y1
        while (y <= y2) {
            out.add(bitmap.getPixel(x1, y))
            out.add(bitmap.getPixel(x2, y))
            y += stepY
        }
        return out.toIntArray()
    }

    internal fun sampleBlockBackgrounds(
        bitmap: Bitmap,
        blocks: List<MergedOcrBlock>,
    ): Map<String, BackgroundSampleStats> = blocks.associate { blk ->
        val samples = sampleBorderPixels(bitmap, blk.bounds)
        blk.id to PhotoTextOverlayLayout.analyzeBackgroundSamples(samples)
    }

    private fun extractCandidates(
        result: Text,
        imageWidth: Int,
        imageHeight: Int,
        scriptCode: String,
    ): List<OcrCandidate> {
        if (imageWidth <= 0 || imageHeight <= 0) return emptyList()
        val invW = 1f / imageWidth.toFloat()
        val invH = 1f / imageHeight.toFloat()
        val out = ArrayList<OcrCandidate>()
        for (block in result.textBlocks) {
            val blockText = block.text.trim()
            if (blockText.isEmpty()) continue
            val blockBox = block.boundingBox
            if (blockText.length <= 42 && block.lines.size <= 2 && blockBox != null) {
                val avgConf =
                    block.lines
                        .map { it.confidence }
                        .takeIf { it.isNotEmpty() }
                        ?.average()
                        ?.toFloat()
                out.add(
                    OcrCandidate(
                        text = blockText,
                        x1 = blockBox.left * invW,
                        y1 = blockBox.top * invH,
                        x2 = blockBox.right * invW,
                        y2 = blockBox.bottom * invH,
                        confidence = avgConf,
                        script = scriptCode,
                    )
                )
            } else {
                for (line in block.lines) {
                    val box = line.boundingBox ?: continue
                    val lineText = line.text.trim()
                    if (lineText.isEmpty()) continue
                    out.add(
                        OcrCandidate(
                            text = lineText,
                            x1 = box.left * invW,
                            y1 = box.top * invH,
                            x2 = box.right * invW,
                            y2 = box.bottom * invH,
                            confidence = line.confidence,
                            script = scriptCode,
                        )
                    )
                }
            }
        }
        return out
    }
}
