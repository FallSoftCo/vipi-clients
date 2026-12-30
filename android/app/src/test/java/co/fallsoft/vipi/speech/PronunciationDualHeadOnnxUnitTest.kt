package co.fallsoft.vipi.speech

import android.content.Context
import android.content.ContextWrapper
import co.fallsoft.vipi.pronunciation.NativeClipSignatureCore
import co.fallsoft.vipi.pronunciation.PronunciationGopCore
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PronunciationDualHeadOnnxUnitTest {
    private fun fakeContext(noBackupDir: File, cacheDir: File): Context =
        object : ContextWrapper(null) {
            override fun getNoBackupFilesDir(): File = noBackupDir

            override fun getCacheDir(): File = cacheDir
        }

    @Test
    fun blocksLoadInsideNotificationServiceExtensionAndDetectsCorruptPack() {
        val root = createTempDirectory("dualhead-unit").toFile()
        try {
            val ctx = fakeContext(File(root, "nobackup"), File(root, "cache"))
            val wav = FloatArray(1600) { 0.1f }

            // 1. Hard block in NSE regardless of pack state
            runBlocking {
                try {
                    PronunciationDualHeadOnnx.analyze(
                        context = ctx,
                        samples = wav,
                        isNotificationServiceExtension = true,
                    )
                    fail("Expected NSE load block")
                } catch (e: DualHeadPronunciationException) {
                    assertEquals(DualHeadPronunciationFailure.BLOCKED_IN_EXTENSION, e.failure)
                }
            }

            // 2. Missing pack fails cleanly
            runBlocking {
                try {
                    PronunciationDualHeadOnnx.analyze(context = ctx, samples = wav)
                    fail("Expected pack not installed")
                } catch (e: DualHeadPronunciationException) {
                    assertEquals(DualHeadPronunciationFailure.PACK_NOT_INSTALLED, e.failure)
                }
            }

            // 3. Corrupt SHA-256 pack is rejected before touching ONNX Runtime
            val dir = File(root, "pack").apply { mkdirs() }
            val model = File(dir, "model.onnx").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val tokens = File(dir, "tokens.txt").apply { writeText("<blk>\na\nb\n") }
            val goodSha = PronunciationDualHeadOnnx.computeSha256Hex(model)!!
            assertTrue(
                PronunciationDualHeadOnnx.verifyPackFile(
                    DualHeadPackFiles("v1", model, tokens, goodSha, 4L)
                )
            )
            assertFalse(
                PronunciationDualHeadOnnx.verifyPackFile(
                    DualHeadPackFiles("v1", model, tokens, "0".repeat(64), 4L)
                )
            )
            assertFalse(
                PronunciationDualHeadOnnx.verifyPackFile(
                    DualHeadPackFiles("v1", model, tokens, null, 4L)
                )
            )
            assertFalse(
                PronunciationDualHeadOnnx.verifyPackFile(
                    DualHeadPackFiles("v1", model, tokens, goodSha, 999L)
                )
            )
            runBlocking {
                try {
                    PronunciationDualHeadOnnx.analyze(
                        context = ctx,
                        samples = wav,
                        packOverride = DualHeadPackFiles("v1", model, tokens, "f".repeat(64), 4L),
                    )
                    fail("Expected corrupt pack rejection")
                } catch (e: DualHeadPronunciationException) {
                    assertEquals(DualHeadPronunciationFailure.CORRUPT_PACK, e.failure)
                }
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun parsesBothSingleColumnAndKaldiTokenIdFormats() {
        assertEquals(
            listOf("<blk>", "a", "tʃ", "dʱ"),
            PronunciationDualHeadOnnx.parseTokens("<blk> 0\na 1\ntʃ 40\ndʱ 9\n"),
        )
        assertEquals(
            listOf("<blk>", "a", "b"),
            PronunciationDualHeadOnnx.parseTokens("<blk>\na\nb\n"),
        )
    }

    @Test
    fun decodesProsodyHeadAndFusesVietnameseCreakyNgaContrast() {
        val creakyFrame =
            PronunciationDualHeadOnnx.decodeProsodyFrame(
                floatArrayOf(0.25f, 0.5f, -1.0f, 3.0f, -1.0f, 4.0f)
            )
        assertEquals(3.0, creakyFrame.pitchSemitones, 1e-4)
        assertEquals(3.0, creakyFrame.pitchSlopeSemitones, 1e-4)
        assertTrue("Expected dominant creaky probability", creakyFrame.creakyProb > 0.95)
        assertTrue("Expected strong voiced probability", creakyFrame.voicedProb > 0.95)

        val modalFrame =
            PronunciationDualHeadOnnx.decodeProsodyFrame(
                floatArrayOf(0.25f, 0.5f, 3.0f, -2.0f, -2.0f, 4.0f)
            )
        assertTrue(modalFrame.modalProb > 0.95)
        assertTrue(modalFrame.creakyProb < 0.05)

        val tokens = listOf("<blk>", "m", "a")
        val tokenToId = mapOf("<blk>" to 0, "m" to 1, "a" to 2)
        val logProbs =
            listOf(
                doubleArrayOf(-3.0, -0.05, -4.0),
                doubleArrayOf(-3.0, -0.05, -4.0),
                doubleArrayOf(-3.0, -4.0, -0.05),
                doubleArrayOf(-3.0, -4.0, -0.05),
            )
        val nativeNgaSig =
            NativeClipSignatureCore.Signature(
                language = "vi",
                dialect = "vi-VN",
                phraseKey = "mã",
                ipaTokens = listOf("m", "a"),
                phoneBaselineLogProbs = listOf(-0.2, -0.2),
                relativeDurationRatios = listOf(1.0, 1.0),
                syllablePitchChao = listOf(3.0, 5.0),
                phonationFlags =
                    listOf(
                        NativeClipSignatureCore.PhonationClass.MODAL,
                        NativeClipSignatureCore.PhonationClass.CREAKY,
                    ),
            )

        val creakyResult =
            PronunciationDualHeadOnnx.buildAnalysisResult(
                modelId = "vipi-pron-dualhead-v2",
                tokens = tokens,
                tokenToId = tokenToId,
                logProbs = logProbs,
                prosodyFrames = listOf(modalFrame, modalFrame, creakyFrame, creakyFrame),
                inferenceMs = 11.4,
                targetTokens = listOf("m", "a"),
                nativeSignature = nativeNgaSig,
                toneSensitive = true,
                lengthSensitive = false,
            )
        assertEquals(listOf("m", "a"), creakyResult.greedyIpaTokens)
        assertEquals(2, creakyResult.alignedPhones.size)
        assertEquals(PronunciationGopCore.PhoneVerdict.CLEAR, creakyResult.alignedPhones[0].verdict)
        assertEquals(PronunciationGopCore.PhoneVerdict.CLEAR, creakyResult.alignedPhones[1].verdict)
        assertFalse(creakyResult.consumesImmersionQuota)

        // Learner says modal 'má' instead of creaky 'mã' -> Head-B flags CHECK_PHONATION!
        val modalResult =
            PronunciationDualHeadOnnx.buildAnalysisResult(
                modelId = "vipi-pron-dualhead-v2",
                tokens = tokens,
                tokenToId = tokenToId,
                logProbs = logProbs,
                prosodyFrames = listOf(modalFrame, modalFrame, modalFrame, modalFrame),
                inferenceMs = 11.4,
                targetTokens = listOf("m", "a"),
                nativeSignature = nativeNgaSig,
                toneSensitive = true,
                lengthSensitive = false,
            )
        assertEquals(
            PronunciationGopCore.PhoneVerdict.CHECK_PHONATION,
            modalResult.alignedPhones[1].verdict,
        )
    }
}
