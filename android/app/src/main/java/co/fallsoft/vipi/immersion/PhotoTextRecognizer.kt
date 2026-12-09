package co.fallsoft.vipi.immersion

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 0 MB on-device photo text recognition backed by Google Play Services ML Kit Text Recognition v2.
 *
 * Selects the script recognizer matching the conversation's target or known language (Chinese,
 * Japanese, Korean, Devanagari, or Latin). Every non-Latin ML Kit v2 recognizer also reads Latin
 * text in the same pass. Fails gracefully (returning an empty list) whenever a Play Services module
 * is not yet available so object labels are never blocked.
 */
internal object PhotoTextRecognizer {
    private enum class OcrScript(val code: String) {
        LATIN("Latn"),
        CHINESE("Hans"),
        JAPANESE("Jpan"),
        KOREAN("Kore"),
        DEVANAGARI("Deva"),
    }

    private fun scriptForLanguage(language: String): OcrScript =
        when (canonicalLanguageTag(language)) {
            "zh" -> OcrScript.CHINESE
            "ja" -> OcrScript.JAPANESE
            "ko" -> OcrScript.KOREAN
            "hi",
            "mr",
            "ne" -> OcrScript.DEVANAGARI
            else -> OcrScript.LATIN
        }

    private fun createRecognizer(script: OcrScript): TextRecognizer =
        when (script) {
            OcrScript.CHINESE ->
                TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
            OcrScript.JAPANESE ->
                TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            OcrScript.KOREAN ->
                TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
            OcrScript.DEVANAGARI ->
                TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            OcrScript.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }

    suspend fun recognize(
        bitmap: Bitmap,
        targetLanguage: String,
        knownLanguage: String,
    ): List<PhotoVisionTag> {
        if (bitmap.width <= 0 || bitmap.height <= 0 || bitmap.isRecycled) return emptyList()
        return withContext(Dispatchers.Default) {
            val primary = scriptForLanguage(targetLanguage)
            val secondary = scriptForLanguage(knownLanguage)
            val scriptsToTry = buildList {
                add(if (primary != OcrScript.LATIN) primary else secondary)
                if (first() != OcrScript.LATIN) add(OcrScript.LATIN)
            }
            val safeBitmap =
                if (bitmap.config == Bitmap.Config.HARDWARE) {
                    bitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    bitmap
                }
            try {
                val input = InputImage.fromBitmap(safeBitmap, 0)
                for (script in scriptsToTry) {
                    val result = runSingleScript(input, script)
                    if (result != null) {
                        val candidates =
                            extractCandidates(
                                result,
                                safeBitmap.width,
                                safeBitmap.height,
                                script.code,
                            )
                        val filtered = PhotoVisionPipelineCore.filterOcrCandidates(candidates)
                        if (filtered.isNotEmpty() || script == scriptsToTry.last()) {
                            return@withContext filtered
                        }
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

    private suspend fun runSingleScript(input: InputImage, script: OcrScript): Text? {
        val recognizer =
            try {
                createRecognizer(script)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                return null
            }
        return try {
            withTimeoutOrNull(8_000L) { recognizer.process(input).await() }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { recognizer.close() }
        }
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
                        .mapNotNull { it.confidence }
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
