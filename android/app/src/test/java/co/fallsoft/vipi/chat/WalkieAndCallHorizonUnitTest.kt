package co.fallsoft.vipi.chat

import co.fallsoft.vipi.alonetime.AloneTimeLocalStore
import co.fallsoft.vipi.alonetime.AloneTimeSanctuaryGate
import co.fallsoft.vipi.alonetime.AloneTimeVipCandidate
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.media.CallAudioLevelSmoother
import java.nio.file.Files
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkieAndCallHorizonUnitTest {

    @After
    fun tearDown() {
        AloneTimeSanctuaryGate.clearInMemory()
    }

    @Test
    fun `audio level smoother uses fast attack gentle release and snaps to zero when muted`() {
        val smoother = CallAudioLevelSmoother(attackAlpha = 0.55f, releaseAlpha = 0.22f)
        val rise = smoother.update(rawLevel = 1.0f, mutedOrInactive = false)
        assertEquals(0.55f, rise, 0.001f)

        val fall = smoother.update(rawLevel = 0.0f, mutedOrInactive = false)
        assertEquals(0.55f * (1f - 0.22f), fall, 0.001f)

        // Clamping out-of-range inputs
        val clampedHigh = smoother.update(rawLevel = 4.0f, mutedOrInactive = false)
        assertTrue(clampedHigh in 0f..1f)

        // Mute immediately snaps to 0f
        assertEquals(0f, smoother.update(rawLevel = 0.9f, mutedOrInactive = true), 0.0f)
    }

    @Test
    fun `horizon stage fraction clamps cleanly inside draggable smartphone range`() {
        assertEquals(0.24f, CallHorizonMath.clampStageFraction(0.05f), 0.001f)
        assertEquals(0.72f, CallHorizonMath.clampStageFraction(0.95f), 0.001f)
        assertEquals(0.38f, CallHorizonMath.clampStageFraction(0.38f), 0.001f)
    }

    @Test
    fun `horizon sky blending produces valid opaque colors across all 24 hours`() {
        for (hour in 0..23) {
            val (top, mid, horizon) = CallHorizonMath.blendSkyColors(hour, peerSeed = hour * 31)
            for (c in listOf(top, mid, horizon)) {
                assertTrue(c.red in 0f..1f && c.green in 0f..1f && c.blue in 0f..1f)
                assertEquals(1f, c.alpha, 0.001f)
            }
        }
    }

    @Test
    fun `walkie math validates minimum duration and formats seconds`() {
        assertFalse(WalkieAudioMath.isDurationCommittable(0L))
        assertFalse(WalkieAudioMath.isDurationCommittable(349L))
        assertTrue(WalkieAudioMath.isDurationCommittable(350L))
        assertTrue(WalkieAudioMath.isDurationCommittable(5_000L))
        assertEquals("1s", WalkieAudioMath.formatDurationSeconds(400L))
        assertEquals("4s", WalkieAudioMath.formatDurationSeconds(4_100L))

        val amp = WalkieAudioMath.smoothAmplitude(previous = 0f, raw = 0.8f)
        assertTrue(amp > 0.4f && amp <= 1f)
        assertEquals(0f, WalkieAudioMath.smoothAmplitude(previous = 0f, raw = -2f), 0.001f)
    }

    @Test
    fun `voice call sanctuary gate silences non-vip uuid while allowing vip uuid`() {
        val dir = Files.createTempDirectory("vipi-call-gate").toFile()
        try {
            val vip = UUID.randomUUID()
            val other = UUID.randomUUID()
            val now = 2_000_000L
            val store =
                AloneTimeLocalStore(noBackupFilesDir = dir, selfPeerId = "self", clockMs = { now })
            store.configureVipPeers(
                listOf(
                    AloneTimeVipCandidate(
                        peerId = vip.toString(),
                        trust = EtiquetteTrustContext(isTrusted = true),
                    )
                )
            )
            store.startSessionWithDuration(30L * 60_000L, nowMs = now)

            assertFalse(VoiceCallSanctuaryGate.isIncomingCallSilenced(null, vip, now + 100L))
            assertTrue(VoiceCallSanctuaryGate.isIncomingCallSilenced(null, other, now + 100L))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `walkie pipeline sessionGeneration prevents stale completion from clobbering active session`() {
        val tempFile = Files.createTempFile("walkie-gen-1-", ".m4a").toFile()
        assertTrue(tempFile.exists())
        val pipeline =
            WalkieAudioPipeline(
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
            )

        pipeline.markGenerationStartedForTest(gen = 1L)
        assertEquals(1L, pipeline.currentGeneration())
        assertEquals("target-1", pipeline.activeTargetKey)

        // Walkie #2 starts before Walkie #1 finishes
        pipeline.markGenerationStartedForTest(gen = 2L)
        assertEquals(2L, pipeline.currentGeneration())
        assertEquals("target-2", pipeline.activeTargetKey)
        assertEquals(WalkieSendState.ENCRYPTING, pipeline.state)

        // Walkie #1 finishes late: MUST delete tempFile, MUST NOT clobber Walkie #2 state
        pipeline.completeGenerationForTest(gen = 1L, targetFile = tempFile)
        assertFalse("stale walkie temp file must always be deleted", tempFile.exists())
        assertEquals(2L, pipeline.currentGeneration())
        assertEquals("target-2", pipeline.activeTargetKey)
        assertEquals(WalkieSendState.ENCRYPTING, pipeline.state)

        // Walkie #2 finishes normally: updates state cleanly
        pipeline.completeGenerationForTest(gen = 2L, targetFile = null)
        assertEquals(WalkieSendState.SENT, pipeline.state)
        assertEquals(null, pipeline.activeTargetKey)
    }

    @Test
    fun `walkie placeholder text is non-blank and recognized as voice-only across platforms`() {
        val placeholder = WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER
        assertEquals("Voice walkie", placeholder)
        assertTrue("MessageJournal/GroupsCrypto require non-blank text", placeholder.isNotBlank())
        assertTrue(placeholder.toByteArray(Charsets.UTF_8).size <= 32_768)
        assertTrue(placeholder in generatedVoiceTitles)

        val voiceManifest =
            co.fallsoft.vipi.media.AttachmentManifest(
                id = UUID.randomUUID(),
                kind = co.fallsoft.vipi.media.AttachmentKind.VOICE,
                key = ByteArray(32) { 3 },
                original =
                    co.fallsoft.vipi.media.MediaPart(
                        blobId = UUID.randomUUID(),
                        role = "original",
                        plaintextBytes = 512L,
                        ciphertextBytes = 528L,
                        ciphertextSHA256 = "c".repeat(64),
                    ),
                thumbnail = null,
                filename = "walkie.m4a",
                contentType = "audio/mp4",
                durationMillis = 1_500L,
            )
        assertTrue(isVoiceOnlyPlaceholder(placeholder, listOf(voiceManifest)))
        assertTrue(isVoiceOnlyPlaceholder("", listOf(voiceManifest)))
        assertFalse(isVoiceOnlyPlaceholder(placeholder, emptyList()))
    }
}
