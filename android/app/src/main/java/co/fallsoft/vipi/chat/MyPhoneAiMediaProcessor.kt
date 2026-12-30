package co.fallsoft.vipi.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import co.fallsoft.vipi.immersion.PhotoTextRecognitionOutcome
import co.fallsoft.vipi.immersion.PhotoTextRecognizer
import co.fallsoft.vipi.mebot.MyPhoneAiMediaPreprocessor
import co.fallsoft.vipi.mebot.MyPhoneAiStore
import co.fallsoft.vipi.mebot.MyPhoneAiVideoMetadata
import co.fallsoft.vipi.media.AndroidOfflineVoiceTranscriber
import co.fallsoft.vipi.media.VoiceTranscriptCapability
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.logging.Logger
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 100% on-device multimodal preprocessor for `"My Phone"` media messages.
 *
 * Lives in `co.fallsoft.vipi.chat` to satisfy the 14-subsystem DAG while reusing Vipi's real:
 * - [PhotoTextRecognizer] (ML Kit Text Recognition v2 on-device OCR)
 * - [AndroidOfflineVoiceTranscriber] (`SpeechRecognizer.createOnDeviceSpeechRecognizer` +
 *   `EXTRA_PREFER_OFFLINE = true` over unlinked `ParcelFileDescriptor`)
 * - [MediaMetadataRetriever] keyframe & duration extraction for videos and video circles
 */
internal class MyPhoneAiMediaProcessor(context: Context) : MyPhoneAiMediaPreprocessor {
    private val appContext = context.applicationContext
    private val transcriber = AndroidOfflineVoiceTranscriber(appContext)
    private val logger = Logger.getLogger("MyPhoneAiMediaProcessor")

    override suspend fun decodeAndScalePhoto(bytes: ByteArray, maxDimension: Int): Bitmap? =
        withContext(Dispatchers.Default) {
            if (bytes.isEmpty() || maxDimension <= 0) return@withContext null
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                var sample = 1
                while (
                    bounds.outWidth / sample > maxDimension * 2 ||
                        bounds.outHeight / sample > maxDimension * 2
                ) {
                    sample *= 2
                }
                val opts =
                    BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                val decoded =
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        ?: return@withContext null
                val oriented = applyExifOrientation(bytes, decoded)
                scaleBitmapIfNeeded(oriented, maxDimension)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                logger.warning("Photo decode failed: ${error.javaClass.simpleName}")
                null
            }
        }

    override suspend fun extractPhotoContext(
        bitmap: Bitmap,
        knownLanguage: String,
        targetLanguage: String,
    ): String? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        return try {
            val outcome =
                PhotoTextRecognizer.recognizeBlocks(
                    context = appContext,
                    bitmap = bitmap,
                    targetLanguage = targetLanguage,
                    knownLanguage = knownLanguage,
                    allowCellular = false,
                )
            when (outcome) {
                is PhotoTextRecognitionOutcome.Ready -> {
                    val text =
                        outcome.mergedBlocks
                            .joinToString("\n") { it.text.trim() }
                            .trim()
                            .take(MAX_OCR_CHARS)
                    text.ifEmpty { null }
                }
                else -> {
                    val tags =
                        PhotoTextRecognizer.recognize(
                            bitmap = bitmap,
                            targetLanguage = targetLanguage,
                            knownLanguage = knownLanguage,
                            context = appContext,
                            allowCellular = false,
                        )
                    tags
                        .map { it.label.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString(", ")
                        .take(MAX_OCR_CHARS)
                        .ifEmpty { null }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            logger.fine("On-device OCR fallback unavailable: ${error.javaClass.simpleName}")
            null
        }
    }

    override suspend fun transcribeMedia(
        bytes: ByteArray,
        mimeType: String,
        durationMs: Long,
        knownLanguage: String,
        targetLanguage: String,
    ): String? =
        withContext(Dispatchers.IO) {
            if (bytes.isEmpty() || !transcriber.isDeviceSupported()) return@withContext null
            val candidates =
                listOf(targetLanguage, knownLanguage)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
            if (candidates.isEmpty()) return@withContext null
            val probe =
                try {
                    transcriber.probeCandidateLanguages(candidates)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    logger.fine("Offline STT probe failed: ${error.javaClass.simpleName}")
                    return@withContext null
                }
            val selected = probe.installedMatches.firstOrNull()
            val offlineCap = probe.capability as? VoiceTranscriptCapability.AvailableOffline
            val languageCode =
                selected?.languageCode ?: offlineCap?.languageCode ?: return@withContext null
            val localeId =
                selected?.localeIdentifier
                    ?: offlineCap?.localeIdentifier
                    ?: return@withContext null
            val tmpDir = File(appContext.cacheDir, STT_TEMP_DIR_NAME).apply { mkdirs() }
            val ext = MyPhoneAiStore.extensionForMime(mimeType, "m4a")
            val tmpFile = File(tmpDir, "stt_${UUID.randomUUID()}.$ext")
            try {
                FileOutputStream(tmpFile).use { stream ->
                    stream.write(bytes)
                    stream.fd.sync()
                }
                val meta =
                    transcriber.transcribeResolved(
                        openAudio = {
                            val pfd =
                                ParcelFileDescriptor.open(
                                    tmpFile,
                                    ParcelFileDescriptor.MODE_READ_ONLY,
                                )
                            tmpFile.delete()
                            pfd
                        },
                        languageCode = languageCode,
                        localeIdentifier = localeId,
                        audioDurationMs = durationMs.coerceAtLeast(0L),
                    )
                meta.fullText.trim().take(MAX_TRANSCRIPT_CHARS).ifEmpty { null }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                logger.fine("Offline transcription skipped: ${error.javaClass.simpleName}")
                null
            } finally {
                tmpFile.delete()
            }
        }

    override suspend fun extractVideoMetadata(
        bytes: ByteArray,
        mimeType: String,
    ): MyPhoneAiVideoMetadata =
        withContext(Dispatchers.IO) {
            if (bytes.isEmpty()) return@withContext MyPhoneAiVideoMetadata()
            val tmpDir = File(appContext.cacheDir, STT_TEMP_DIR_NAME).apply { mkdirs() }
            val ext = MyPhoneAiStore.extensionForMime(mimeType, "mp4")
            val tmpFile = File(tmpDir, "vid_${UUID.randomUUID()}.$ext")
            val retriever = MediaMetadataRetriever()
            try {
                FileOutputStream(tmpFile).use { stream ->
                    stream.write(bytes)
                    stream.fd.sync()
                }
                FileInputStream(tmpFile).use { input -> retriever.setDataSource(input.fd) }
                val durationMs =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                        ?.coerceAtLeast(0L)
                val rawFrame =
                    retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                val scaledFrame = rawFrame?.let { frame ->
                    val argb =
                        if (frame.config == Bitmap.Config.HARDWARE) {
                            frame.copy(Bitmap.Config.ARGB_8888, false).also { frame.recycle() }
                        } else {
                            frame
                        }
                    scaleBitmapIfNeeded(argb, maxDimension = 1024)
                }
                MyPhoneAiVideoMetadata(keyframe = scaledFrame, durationMs = durationMs)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                logger.fine("Video metadata extraction failed: ${error.javaClass.simpleName}")
                MyPhoneAiVideoMetadata()
            } finally {
                try {
                    retriever.release()
                } catch (error: Throwable) {
                    logger.fine("Retriever release ignored: ${error.javaClass.simpleName}")
                }
                tmpFile.delete()
            }
        }

    private fun applyExifOrientation(bytes: ByteArray, bitmap: Bitmap): Bitmap {
        val orientation =
            try {
                ExifInterface(ByteArrayInputStream(bytes))
                    .getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
            } catch (_: Throwable) {
                ExifInterface.ORIENTATION_NORMAL
            }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                if (it !== bitmap) bitmap.recycle()
            }
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDimension || largest <= 0) return bitmap
        val ratio = maxDimension.toFloat() / largest.toFloat()
        val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true).also {
            if (it !== bitmap) bitmap.recycle()
        }
    }

    private companion object {
        const val STT_TEMP_DIR_NAME = "my_phone_stt"
        const val MAX_OCR_CHARS = 1_200
        const val MAX_TRANSCRIPT_CHARS = 1_500
    }
}
