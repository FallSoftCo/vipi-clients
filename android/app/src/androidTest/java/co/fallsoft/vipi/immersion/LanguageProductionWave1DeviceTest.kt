package co.fallsoft.vipi.immersion

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.chat.GentleRecastStore
import co.fallsoft.vipi.chat.PeerLearningContextStore
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import co.fallsoft.vipi.pronunciation.ProsodyMirrorCore
import co.fallsoft.vipi.speech.DualHeadPackFiles
import co.fallsoft.vipi.speech.HeadCPackFiles
import co.fallsoft.vipi.speech.PronunciationDualHeadOnnx
import co.fallsoft.vipi.speech.PronunciationHeadCOnnx
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import java.util.UUID
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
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
 * 2. Real SQLCipher + AndroidKeyStore-backed [PeerLearningStore] default-OFF `allow_gentle_recasts`
 *    opt-in, E2EE wire encoding, and atomic conversation wipe.
 * 3. Real hardware [android.media.MediaExtractor] + [android.media.MediaCodec] PCM16 decoding via
 *    [ProsodyReferenceAudioDecoder] and real [ProsodyMirrorCore] contour comparison on arm64.
 * 4. Real on-device `onnxruntime-android` Dual-Head Conformer-CTC inference via
 *    [PronunciationDualHeadOnnx] + 85-dim frontend + 60s idle eviction when a verified ONNX pack is
 *    provisioned on device.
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
    fun encryptedSqlCipherVault_peerGentleRecastsDefaultOffToggleAndAtomicWipe() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val ref = ConversationRef.Direct(peer)
        val vault = MessageVault(context, account)
        try {
            assertFalse(PeerLearningContextStore.isGentleRecastsAllowed(vault, ref))
            val msgId = UUID.randomUUID().toString()
            val wire =
                GentleRecastStore.encodeAuxiliaryJson(
                    GentleRecastCore.Payload.create(
                        targetMessageId = msgId,
                        suggestedText = "Fui al mercado",
                        note = "Past tense of ir",
                        language = "es",
                    )!!
                )
            val droppedOff = vault.transaction {
                GentleRecastStore.receiveDirectInTransaction(
                    vault = vault,
                    sender = peer,
                    rawField = wire,
                    isTrusted = true,
                    isBlocked = false,
                    hasUnreviewedIdentityChange = false,
                    nowMs = 1_700_000_200_000L,
                )
            }
            assertFalse(droppedOff)
            assertEquals(null, GentleRecastStore.readForMessage(vault, peer, msgId))

            PeerLearningContextStore.setGentleRecastsAllowed(
                vault,
                ref,
                true,
                now = 1_700_000_200_000L,
            )
            assertTrue(PeerLearningContextStore.isGentleRecastsAllowed(vault, ref))
            val storedOn = vault.transaction {
                GentleRecastStore.receiveDirectInTransaction(
                    vault = vault,
                    sender = peer,
                    rawField = wire,
                    isTrusted = true,
                    isBlocked = false,
                    hasUnreviewedIdentityChange = false,
                    nowMs = 1_700_000_200_500L,
                )
            }
            assertTrue(storedOn)
            assertEquals(
                "Fui al mercado",
                GentleRecastStore.readForMessage(vault, peer, msgId)?.suggestedText,
            )

            vault.transaction { GentleRecastStore.clearPeerInTransaction(vault, peer) }
            assertEquals(null, GentleRecastStore.readForMessage(vault, peer, msgId))

            PeerLearningContextStore.setGentleRecastsAllowed(
                vault,
                ref,
                false,
                now = 1_700_000_201_000L,
            )
            assertFalse(PeerLearningContextStore.isGentleRecastsAllowed(vault, ref))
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

    @Test
    fun hardwareArm64OnnxRuntime_runsCleanRoomDualHeadAndEvictsAfter60sIdle() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val requirePack =
            InstrumentationRegistry.getArguments().getString("requireDualHeadPack") == "true"
        val candidateDirs =
            listOfNotNull(
                File(context.filesDir, "dualhead-test-pack"),
                context.getExternalFilesDir(null)?.let { File(it, "dualhead-test-pack") },
                PronunciationDualHeadOnnx.packDirectory(context),
            )
        val packDir = candidateDirs.firstOrNull { dir ->
            File(dir, "model.onnx").isFile && File(dir, "tokens.txt").isFile
        }
        if (packDir == null) {
            if (requirePack) {
                throw AssertionError(
                    "requireDualHeadPack=true but no pack found in ${candidateDirs.map { it.path }}"
                )
            }
            return
        }

        val modelFile = File(packDir, "model.onnx")
        val tokensFile = File(packDir, "tokens.txt")
        val sha = PronunciationDualHeadOnnx.computeSha256Hex(modelFile)!!
        val pack =
            DualHeadPackFiles(
                id = "hw-dualhead-test",
                modelFile = modelFile,
                tokensFile = tokensFile,
                expectedSha256 = sha,
                expectedBytes = modelFile.length(),
            )

        // Generate 0.5s rising harmonic tone (115 -> 160 Hz, clean single-octave fundamental)
        val sr = 16_000.0
        val n = 8_000
        val dur = n / sr
        val wav =
            FloatArray(n) { i ->
                val t = i / sr
                val phase = 2.0 * PI * (115.0 * t + 0.5 * 45.0 / dur * t * t)
                val sig = 0.35 * sin(phase) + 0.20 * sin(2.0 * phase) + 0.12 * sin(3.0 * phase)
                val env = min(1.0, min(i / 320.0, (n - 1 - i) / 320.0))
                (sig * env).toFloat()
            }

        try {
            val result = runBlocking {
                PronunciationDualHeadOnnx.analyze(
                    context = context,
                    samples = wav,
                    sampleRate = 16_000,
                    targetTokens = listOf("a"),
                    toneSensitive = true,
                    packOverride = pack,
                    nowMsProvider = { 100_000L },
                )
            }
            assertTrue(
                "Expected >15 output frames, got ${result.frameCount}",
                result.frameCount > 15,
            )
            assertTrue(
                "Expected >50 IPA vocab tokens, got ${result.vocabSize}",
                result.vocabSize > 50,
            )
            assertTrue(
                "Expected voiced speech probability >0.5, got ${result.meanVoicedProb}",
                result.meanVoicedProb > 0.5,
            )
            assertTrue(
                "Rising tone should produce positive Head-B pitch slope, got ${result.pitchSlopeSemitones}",
                result.pitchSlopeSemitones > 1.5,
            )
            assertFalse(result.consumesImmersionQuota)

            assertFalse(PronunciationDualHeadOnnx.evictIfIdle(nowMs = 130_000L))
            assertTrue(PronunciationDualHeadOnnx.evictIfIdle(nowMs = 160_000L))

            // Also exercise single-pass encodeRaw (Head-D 64-dim clip_embed) + real Head-C ONNX on
            // arm64
            val rawPass = runBlocking {
                PronunciationDualHeadOnnx.encodeRaw(
                    context = context,
                    samples = wav,
                    sampleRate = 16_000,
                    packOverride = pack,
                    nowMsProvider = { 200_000L },
                )
            }
            assertTrue("Expected non-empty logProbs", rawPass.logProbs.size > 15)
            assertEquals(rawPass.logProbs.size, rawPass.rawProsody.size)
            assertTrue(
                "Expected Head-D 64-dim clip_embed on v3 pack",
                rawPass.clipEmbed.isNotEmpty(),
            )
            assertEquals(PronunciationV3Core.HEAD_D_EMBED_DIM, rawPass.clipEmbed[0].size)

            val headCFile = File(packDir, "headc.onnx")
            if (headCFile.isFile) {
                val hcSha = PronunciationDualHeadOnnx.computeSha256Hex(headCFile)!!
                val hcPack =
                    HeadCPackFiles(
                        id = "hw-headc-v3-test",
                        modelFile = headCFile,
                        expectedSha256 = hcSha,
                        expectedBytes = headCFile.length(),
                    )
                val targetId = rawPass.tokenToId["a"] ?: 1
                val batch =
                    PronunciationV3Core.buildHeadCFeatures(
                        logProbs = rawPass.logProbs.toTypedArray(),
                        prosody = rawPass.rawProsody.toTypedArray(),
                        clipEmbed = rawPass.clipEmbed.toTypedArray(),
                        xRms = rawPass.xRms,
                        targetGroups = listOf(intArrayOf(targetId)),
                        wordInitialFlags = booleanArrayOf(true),
                    )
                val scores = runBlocking {
                    PronunciationHeadCOnnx.score(
                        context = context,
                        batch = batch,
                        packOverride = hcPack,
                        nowMsProvider = { 200_000L },
                    )
                }
                assertNotNull("Expected real Head-C ONNX scores on arm64", scores)
                assertEquals(1, scores!!.phoneAccuracy.size)
                assertTrue(scores.phoneAccuracy[0] in 0.0..2.0)
                assertTrue(scores.sentenceAccuracy in 0.0..10.0)
                assertTrue(scores.sentenceFluency in 0.0..10.0)
                assertTrue(scores.sentenceTotal in 0.0..10.0)
                // Fail-closed NSE & tampered SHA-256 guards
                val blockedNse = runBlocking {
                    PronunciationHeadCOnnx.score(
                        context = context,
                        batch = batch,
                        isNotificationServiceExtension = true,
                        packOverride = hcPack,
                    )
                }
                assertEquals(null, blockedNse)
                val blockedTamper = runBlocking {
                    PronunciationHeadCOnnx.score(
                        context = context,
                        batch = batch,
                        packOverride = hcPack.copy(expectedSha256 = "0".repeat(64)),
                    )
                }
                assertEquals(null, blockedTamper)
                assertTrue(PronunciationHeadCOnnx.evictIfIdle(nowMs = 260_000L))
            }
        } finally {
            PronunciationHeadCOnnx.clear()
            PronunciationDualHeadOnnx.clear()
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
