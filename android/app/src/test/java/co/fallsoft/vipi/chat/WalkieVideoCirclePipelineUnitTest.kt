package co.fallsoft.vipi.chat

import androidx.camera.video.VideoRecordEvent
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.walkieflow.ExpressCaptureMode
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkieVideoCirclePipelineUnitTest {

    @Test
    fun `VIDEO_CIRCLE commit always routes to video circle dispatch and never audio fallback`() {
        var audioDispatched = 0
        var videoDispatched = 0

        val result =
            dispatchExpressCaptureCommit(
                mode = ExpressCaptureMode.VIDEO_CIRCLE,
                onAudioPtt = { audioDispatched++ },
                onVideoCircle = { videoDispatched++ },
            )

        assertEquals(ExpressCommitDispatch.VIDEO_CIRCLE, result)
        assertEquals(1, videoDispatched)
        assertEquals(0, audioDispatched)
    }

    @Test
    fun `WALKIE_PTT commit routes to audio dispatch`() {
        var audioDispatched = 0
        var videoDispatched = 0

        val result =
            dispatchExpressCaptureCommit(
                mode = ExpressCaptureMode.WALKIE_PTT,
                onAudioPtt = { audioDispatched++ },
                onVideoCircle = { videoDispatched++ },
            )

        assertEquals(ExpressCommitDispatch.AUDIO_PTT, result)
        assertEquals(1, audioDispatched)
        assertEquals(0, videoDispatched)
    }

    @Test
    fun `video circle duration cap enforces 15000 ms ceiling and 1000 ms floor`() {
        assertEquals(15_000L, WalkieVideoCircleMath.MAX_DURATION_MS)
        assertEquals(1_000L, WalkieVideoCircleMath.MIN_COMMIT_DURATION_MS)

        assertFalse(WalkieVideoCircleMath.isDurationCommittable(0L))
        assertFalse(WalkieVideoCircleMath.isDurationCommittable(999L))
        assertTrue(WalkieVideoCircleMath.isDurationCommittable(1_000L))
        assertTrue(WalkieVideoCircleMath.isDurationCommittable(15_000L))

        assertEquals(0L, WalkieVideoCircleMath.clampDurationMs(-250L))
        assertEquals(6_500L, WalkieVideoCircleMath.clampDurationMs(6_500L))
        assertEquals(15_000L, WalkieVideoCircleMath.clampDurationMs(22_000L))
        assertEquals("15s", WalkieVideoCircleMath.formatDurationSeconds(22_000L))
        assertEquals("4s", WalkieVideoCircleMath.formatDurationSeconds(4_100L))
    }

    @Test
    fun `finalize error check accepts clean finish and 15s duration limit reached only`() {
        assertTrue(
            WalkieVideoCircleMath.isAcceptableFinalizeError(VideoRecordEvent.Finalize.ERROR_NONE)
        )
        assertTrue(
            WalkieVideoCircleMath.isAcceptableFinalizeError(
                VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED
            )
        )
        assertFalse(
            WalkieVideoCircleMath.isAcceptableFinalizeError(
                VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE
            )
        )
        assertFalse(
            WalkieVideoCircleMath.isAcceptableFinalizeError(
                VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA
            )
        )
        assertFalse(
            WalkieVideoCircleMath.isAcceptableFinalizeError(VideoRecordEvent.Finalize.ERROR_UNKNOWN)
        )
    }

    @Test
    fun `temp mp4 cleanup deletes only video circle temp files honoring maxAgeMs`() {
        val dir = Files.createTempDirectory("vipi-vc-cleanup-").toFile()
        try {
            val now = 10_000_000L
            val freshVc = WalkieVideoCircleMath.newTempFile(dir)
            val staleVc = WalkieVideoCircleMath.newTempFile(dir)
            val unrelated = File(dir, "other-recording.mp4")
            freshVc.writeBytes(byteArrayOf(1, 2, 3))
            staleVc.writeBytes(byteArrayOf(4, 5, 6))
            unrelated.writeBytes(byteArrayOf(7, 8, 9))
            assertTrue(freshVc.setLastModified(now - 60_000L))
            assertTrue(staleVc.setLastModified(now - 7_200_000L))
            assertTrue(unrelated.setLastModified(now - 7_200_000L))

            // Stale-only sweep removes only stale video-circle temp file
            val staleRemoved =
                WalkieVideoCircleMath.cleanupTempFiles(
                    cacheDir = dir,
                    maxAgeMs = WalkieVideoCircleMath.STALE_TEMP_FILE_MAX_AGE_MS,
                    nowMs = now,
                )
            assertEquals(1, staleRemoved)
            assertFalse(staleVc.exists())
            assertTrue(freshVc.exists())
            assertTrue(unrelated.exists())

            // Erasure sweep (maxAgeMs = 0) deletes all video-circle temp files immediately
            val erasureRemoved =
                WalkieVideoCircleMath.cleanupTempFiles(cacheDir = dir, maxAgeMs = 0L, nowMs = now)
            assertEquals(1, erasureRemoved)
            assertFalse(freshVc.exists())
            assertTrue("unrelated cache files must remain intact", unrelated.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `missing camera permission or active call fails cleanly without audio fallback`() {
        assertEquals(
            WalkieVideoCircleMath.CAMERA_PERMISSION_ERROR,
            validateVideoCircleStart(hasCameraPermission = false, isVoiceCallActive = false),
        )
        assertEquals(
            WalkieVideoCircleMath.CALL_ACTIVE_ERROR,
            validateVideoCircleStart(hasCameraPermission = true, isVoiceCallActive = true),
        )
        assertNull(validateVideoCircleStart(hasCameraPermission = true, isVoiceCallActive = false))

        // Confirm committing VIDEO_CIRCLE without a started camera session never routes to audio.
        var audioFallbackTriggered = false
        var videoCommitTriggered = false
        val dispatch =
            dispatchExpressCaptureCommit(
                mode = ExpressCaptureMode.VIDEO_CIRCLE,
                onAudioPtt = { audioFallbackTriggered = true },
                onVideoCircle = { videoCommitTriggered = true },
            )
        assertEquals(ExpressCommitDispatch.VIDEO_CIRCLE, dispatch)
        assertTrue(videoCommitTriggered)
        assertFalse(audioFallbackTriggered)
    }

    @Test
    fun `video circle pipeline generation guard deletes stale temp mp4 without clobbering active session`() {
        val dir = Files.createTempDirectory("vipi-vc-gen-").toFile()
        try {
            val staleTemp =
                WalkieVideoCircleMath.newTempFile(dir).apply { writeBytes(byteArrayOf(1)) }
            val activeTemp =
                WalkieVideoCircleMath.newTempFile(dir).apply { writeBytes(byteArrayOf(2)) }
            val pipeline = WalkieVideoCirclePipeline(CoroutineScope(Dispatchers.Unconfined))

            pipeline.markGenerationStartedForTest(
                gen = 1L,
                targetKey = "peer-1",
                tempFile = staleTemp,
            )
            pipeline.markGenerationStartedForTest(
                gen = 2L,
                targetKey = "peer-2",
                tempFile = activeTemp,
            )

            // Late completion of generation #1 deletes staleTemp and preserves generation #2 state
            pipeline.completeGenerationForTest(gen = 1L, targetFile = staleTemp)
            assertFalse(staleTemp.exists())
            assertEquals(2L, pipeline.currentGeneration())
            assertEquals("peer-2", pipeline.activeTargetKey)
            assertEquals(WalkieVideoCircleState.ENCRYPTING, pipeline.state)

            // Cancel cleans up activeTemp and bumps generation
            pipeline.cancel()
            assertFalse(activeTemp.exists())
            assertNull(pipeline.activeTargetKey)
            assertTrue(pipeline.currentGeneration() > 2L)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `video circle placeholder text is recognized as video-only across platforms`() {
        val placeholder = WalkieVideoCircleMath.VIDEO_CIRCLE_PLACEHOLDER
        assertEquals("Video", placeholder)
        assertTrue(placeholder in generatedVideoTitles)

        val videoManifest =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.VIDEO,
                key = ByteArray(32) { 7 },
                original =
                    MediaPart(
                        blobId = UUID.randomUUID(),
                        role = "original",
                        plaintextBytes = 2_048L,
                        ciphertextBytes = 2_064L,
                        ciphertextSHA256 = "d".repeat(64),
                    ),
                thumbnail = null,
                filename = "walkie-video-circle.mp4",
                contentType = "video/mp4",
                durationMillis = 5_200L,
            )
        assertTrue(isVideoOnlyPlaceholder(placeholder, listOf(videoManifest)))
        assertFalse(isVoiceOnlyPlaceholder(placeholder, listOf(videoManifest)))
        assertFalse(isVideoOnlyPlaceholder(placeholder, emptyList()))
    }
}
