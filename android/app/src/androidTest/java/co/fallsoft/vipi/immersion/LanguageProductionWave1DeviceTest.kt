package co.fallsoft.vipi.immersion

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.pronunciation.ProsodyMirrorCore
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import java.util.UUID
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical hardware device test exercising:
 * 1. Real SQLCipher + AndroidKeyStore-backed [MessageVault] persistence & erasure for
 *    [EncounteredVocabStore] active production graduation.
 * 2. Real hardware [android.media.MediaExtractor] + [android.media.MediaCodec] PCM16 decoding via
 *    [ProsodyReferenceAudioDecoder] and real [ProsodyMirrorCore] contour comparison on arm64.
 */
@RunWith(AndroidJUnit4::class)
class LanguageProductionWave1DeviceTest {
    @Test
    fun encryptedSqlCipherVault_graduatesProducedVocabAndWipesZeroResidue() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val account = UUID.randomUUID()
        val vault = MessageVault(context, account)
        try {
            for (i in 1..5) {
                vault.transaction {
                    EncounteredVocabStore.recordEncountersInTransaction(
                        vault = vault,
                        sourceId = "hw-msg-$i",
                        entries = listOf("vi" to "cảm", "vi" to "ơn"),
                        nowMs = 1_700_000_000_000L + i * 1_000L,
                    )
                }
            }
            val ready = EncounteredVocabStore.readReadyToProduce(vault, "vi")
            assertEquals(setOf("cảm", "ơn"), ready.map { it.lemma }.toSet())

            assertTrue(
                EncounteredVocabStore.recordProducedText(
                    vault = vault,
                    sourceId = "hw-voice-1",
                    targetLanguage = "vi",
                    text = "Cảm ơn bạn",
                    nowMs = 1_700_000_100_000L,
                )
            )
            // Idempotent repeat does not double-count.
            assertFalse(
                EncounteredVocabStore.recordProducedText(
                    vault = vault,
                    sourceId = "hw-voice-1",
                    targetLanguage = "vi",
                    text = "Cảm ơn bạn",
                    nowMs = 1_700_000_101_000L,
                )
            )
            val enc = EncounteredVocabStore.readEncounters(vault, "vi", listOf("cảm"))["cảm"]
            assertNotNull(enc)
            assertEquals(5, enc!!.count)
            assertEquals(1, enc.producedCount)
            assertTrue(EncounteredVocabStore.readReadyToProduce(vault, "vi").isEmpty())

            EncounteredVocabStore.wipeAll(vault)
            assertTrue(
                vault
                    .readTransaction { vault.ids(EncounteredVocabStore.KIND_ENCOUNTERED_VOCAB) }
                    .isEmpty()
            )
        } finally {
            vault.close()
            vault.file.parentFile?.deleteRecursively()
            runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply {
                    load(null)
                    deleteEntry("co.fallsoft.vipi.messages.$account")
                }
            }
        }
    }

    @Test
    fun hardwareMediaCodecDecoder_decodesRealWavAndMatchesProsodyContour() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wavFile = File(context.cacheDir, "prosody-hw-test-${UUID.randomUUID()}.wav")
        try {
            val rising = synthesizeToneWavPcm(startHz = 135.0, endHz = 245.0, durationSec = 0.55)
            writeWav16kMono(wavFile, rising)

            val decoded =
                ParcelFileDescriptor.open(wavFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    ProsodyReferenceAudioDecoder.decodePfdToNormalized16k(pfd)
                }
            assertTrue(
                "Decoded PCM should have >= 7000 samples, got ${decoded.size}",
                decoded.size >= 7_000,
            )

            val refAnalysis = ProsodyMirrorCore.analyzePitchAndPhonation(decoded, 16_000)
            assertTrue(
                "Voiced ratio should be > 0.6, got ${refAnalysis.voicedRatio}",
                refAnalysis.voicedRatio > 0.6,
            )

            val risingNorm = DoubleArray(rising.size) { rising[it].toDouble() / 32_768.0 }
            val fallingPcm =
                synthesizeToneWavPcm(startHz = 245.0, endHz = 135.0, durationSec = 0.55)
            val fallingNorm = DoubleArray(fallingPcm.size) { fallingPcm[it].toDouble() / 32_768.0 }
            val sameAnalysis = ProsodyMirrorCore.analyzePitchAndPhonation(risingNorm, 16_000)
            val oppositeAnalysis = ProsodyMirrorCore.analyzePitchAndPhonation(fallingNorm, 16_000)

            val sameResult = ProsodyComparisonResult.compare(refAnalysis, sameAnalysis)
            val oppositeResult = ProsodyComparisonResult.compare(refAnalysis, oppositeAnalysis)
            assertTrue(
                "Decoded WAV vs same contour should match > 0.85, got ${sameResult.pitchMatch}",
                sameResult.pitchMatch > 0.85,
            )
            assertTrue(
                "Same contour should clearly beat opposite contour (${sameResult.pitchMatch} vs ${oppositeResult.pitchMatch})",
                sameResult.pitchMatch - oppositeResult.pitchMatch > 0.30,
            )
        } finally {
            wavFile.delete()
        }
    }

    private fun synthesizeToneWavPcm(
        startHz: Double,
        endHz: Double,
        durationSec: Double,
    ): ShortArray {
        val sr = 16_000
        val n = (durationSec * sr).roundToInt()
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / (n - 1).coerceAtLeast(1)
            val f = startHz + (endHz - startHz) * t
            phase += 2.0 * PI * f / sr.toDouble()
            ((0.55 * sin(phase) + 0.25 * sin(2.0 * phase)) * 18_000.0)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }

    private fun writeWav16kMono(file: File, pcm: ShortArray) {
        val dataBytes = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataBytes)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(1) // mono
        header.putInt(16_000)
        header.putInt(16_000 * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataBytes)

        val pcmBuf = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) pcmBuf.putShort(s)

        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(pcmBuf.array())
        }
    }
}
