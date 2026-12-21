package co.fallsoft.vipi

import ai.onnxruntime.OrtEnvironment
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioFormat
import android.os.Build
import android.os.ParcelFileDescriptor
import android.speech.RecognizerIntent
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.immersion.LocalPhotoVision
import co.fallsoft.vipi.immersion.PhotoTextRecognitionOutcome
import co.fallsoft.vipi.immersion.PhotoTextRecognizer
import co.fallsoft.vipi.immersion.PhotoVisionDetectResult
import co.fallsoft.vipi.media.AndroidOfflineVoiceTranscriber
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Real Pixel 6 (Android 16 / API 36, arm64-v8a) on-device ML & voice decode verification:
 * - Real ML Kit Latin OCR (`PhotoTextRecognizer`) on a crisp synthetic `"OPEN 9:00 AM"` Bitmap.
 * - Real ONNX Runtime native initialization + `LocalPhotoVision` boundary checks.
 * - Real `MediaCodec`/`MediaMuxer` `.m4a` decode + 16 kHz mono PCM16 downsampling + 120s cap.
 * - Real `ParcelFileDescriptor` + real Android `Intent` construction across API 32, 33, 34/36.
 */
class OnDeviceMlAndVoiceDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun realMlKitOcrRecognizesCrispPrintedTextOnPixel6() = runBlocking {
        val bitmap = Bitmap.createBitmap(960, 320, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 96f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
            canvas.drawText("OPEN 9:00 AM", 80f, 195f, paint)

            val outcome =
                PhotoTextRecognizer.recognizeBlocks(
                    context = context,
                    bitmap = bitmap,
                    targetLanguage = "en",
                    knownLanguage = "es",
                )
            assertTrue(
                "Expected Ready OCR outcome on Pixel 6 Play Services ML Kit, got: $outcome",
                outcome is PhotoTextRecognitionOutcome.Ready,
            )
            val ready = outcome as PhotoTextRecognitionOutcome.Ready
            val combinedText =
                ready.mergedBlocks.joinToString(" ") { it.text }.uppercase() +
                    " " +
                    ready.rawLines.joinToString(" ") { it.text }.uppercase()
            assertTrue(
                "Expected OCR output to include OPEN, got: $combinedText",
                "OPEN" in combinedText,
            )
            assertTrue(
                "Expected OCR output to include 9:00, got: $combinedText",
                "9:00" in combinedText,
            )
            assertTrue(ready.mergedBlocks.isNotEmpty())
            assertTrue(ready.backgroundStatsByBlockId.isNotEmpty())
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun realOnnxRuntimeInitializesAndLocalPhotoVisionHandlesBoundaries() = runBlocking {
        // Confirm real arm64-v8a libonnxruntime.so loads cleanly on Pixel 6.
        val ortEnv = OrtEnvironment.getEnvironment()
        assertNotNull(ortEnv)

        // Confirm bundled vision vocab pack assets are packaged in APK.
        val visionAssets = context.assets.list("vision").orEmpty().toList()
        assertTrue(
            "Expected bundled vision assets in APK, got: $visionAssets",
            visionAssets.isNotEmpty(),
        )

        // Uninstalled heavy ONNX models fail closed to Unavailable (never crash), and recycled
        // bitmaps fail closed to Failed.
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        try {
            val result = LocalPhotoVision.detectObjects(context, bmp)
            assertTrue(
                "Expected Unavailable or Success, got: $result",
                result is PhotoVisionDetectResult.Unavailable ||
                    result is PhotoVisionDetectResult.Success,
            )
        } finally {
            bmp.recycle()
        }
        assertEquals(PhotoVisionDetectResult.Failed, LocalPhotoVision.detectObjects(context, bmp))
    }

    @Test
    fun realMediaExtractorCodecDecodesM4aToMono16kPcm16AndEnforces120sCap() = runBlocking {
        val m4aBytes =
            WebRtcAndAudioHardwareDeviceTest.synthesizeValidAacM4aBytes(
                durationMs = 1_500,
                sampleRate = 24_000,
            )
        val tmpFile = File.createTempFile("vipi-voice-decode-", ".m4a", context.cacheDir)
        try {
            tmpFile.writeBytes(m4aBytes)
            val transcriber = AndroidOfflineVoiceTranscriber(context)
            val decodedResult =
                ParcelFileDescriptor.open(tmpFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    transcriber.decodeToMono16kPcm16(pfd.fileDescriptor)
                }
            assertFalse("1.5s clip must not be truncated", decodedResult.truncated)
            val decoded = decodedResult.pcmBytes

            // 1.5s @ 16 kHz mono 16-bit PCM = 48,000 bytes (allow AAC priming/trailing tolerance).
            assertTrue(
                "Expected ~48,000 bytes of 16kHz mono PCM16, got ${decoded.size}",
                decoded.size in 36_000..56_000,
            )
            assertEquals("PCM16 output must be 2-byte aligned", 0, decoded.size % 2)

            // Verify real decoded audio energy (non-zero 440 Hz sine wave).
            val shorts = ByteBuffer.wrap(decoded).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            var sumSq = 0.0
            val n = shorts.remaining()
            for (i in 0 until n) {
                val s = shorts.get(i).toDouble()
                sumSq += s * s
            }
            val rms = sqrt(sumSq / n)
            assertTrue("Decoded 440 Hz waveform RMS must be > 1000, got $rms", rms > 1_000.0)

            // Verify 120s MAX_DECODED_PCM_BYTES cap directly on appendDownsampledMono16k.
            val cappedOut = ByteArrayOutputStream()
            val oneSecStereo24k = ByteBuffer.allocate(24_000 * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
            repeat(24_000 * 2) { oneSecStereo24k.putShort(2_000) }
            oneSecStereo24k.flip()
            val capBytes = 32_000 // 1 second cap
            val firstClipped =
                AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
                    buffer = oneSecStereo24k.duplicate(),
                    byteCount = oneSecStereo24k.remaining(),
                    srcSampleRate = 24_000,
                    channels = 2,
                    output = cappedOut,
                    maxOutputBytes = capBytes,
                )
            val secondClipped =
                AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
                    buffer = oneSecStereo24k.duplicate(),
                    byteCount = oneSecStereo24k.remaining(),
                    srcSampleRate = 24_000,
                    channels = 2,
                    output = cappedOut,
                    maxOutputBytes = capBytes,
                )
            assertFalse(firstClipped)
            assertTrue(secondClipped)
            assertEquals(capBytes, cappedOut.size())
            assertEquals(
                120 * 16_000 * 2,
                AndroidOfflineVoiceTranscriber.MAX_DECODED_PCM_BYTES,
            )
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun realBuildOnDeviceFileRecognitionIntentPopulatesAndroidIntentAcrossApiLevels() {
        val pipe = ParcelFileDescriptor.createPipe()
        try {
            val readEnd = pipe[0]
            // API 32 must reject EXTRA_AUDIO_SOURCE.
            try {
                AndroidOfflineVoiceTranscriber.buildOnDeviceFileRecognitionIntent(
                    localeIdentifier = "es-MX",
                    audioSource = readEnd,
                    apiLevel = 32,
                )
                fail("API 32 must throw IllegalArgumentException")
            } catch (_: IllegalArgumentException) {
                // expected
            }

            // API 33 populates real Android Intent with PFD & PCM metadata, no API 34 word timing.
            val intent33 =
                AndroidOfflineVoiceTranscriber.buildOnDeviceFileRecognitionIntent(
                    localeIdentifier = "es-MX",
                    audioSource = readEnd,
                    apiLevel = 33,
                )
            assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, intent33.action)
            assertEquals("es-MX", intent33.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            assertTrue(intent33.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
            assertFalse(intent33.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
            assertEquals(
                AudioFormat.ENCODING_PCM_16BIT,
                intent33.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, -1),
            )
            assertEquals(
                16_000,
                intent33.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, -1),
            )
            assertEquals(
                1,
                intent33.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, -1),
            )
            assertFalse(intent33.hasExtra(RecognizerIntent.EXTRA_REQUEST_WORD_TIMING))
            assertFalse(intent33.hasExtra(RecognizerIntent.EXTRA_REQUEST_WORD_CONFIDENCE))
            val pfd33 =
                intent33.getParcelableExtra(
                    RecognizerIntent.EXTRA_AUDIO_SOURCE,
                    ParcelFileDescriptor::class.java,
                )
            assertEquals(readEnd, pfd33)

            // API 34+ (including Pixel 6 API 36!) adds word timing + confidence extras.
            val intentCurrent =
                AndroidOfflineVoiceTranscriber.buildOnDeviceFileRecognitionIntent(
                    localeIdentifier = "en-US",
                    audioSource = readEnd,
                    apiLevel = Build.VERSION.SDK_INT.coerceAtLeast(34),
                )
            assertTrue(
                intentCurrent.getBooleanExtra(RecognizerIntent.EXTRA_REQUEST_WORD_TIMING, false)
            )
            assertTrue(
                intentCurrent.getBooleanExtra(RecognizerIntent.EXTRA_REQUEST_WORD_CONFIDENCE, false)
            )
            val pfdCurrent =
                intentCurrent.getParcelableExtra(
                    RecognizerIntent.EXTRA_AUDIO_SOURCE,
                    ParcelFileDescriptor::class.java,
                )
            assertEquals(readEnd, pfdCurrent)
        } finally {
            runCatching { pipe[0].close() }
            runCatching { pipe[1].close() }
        }
    }
}
