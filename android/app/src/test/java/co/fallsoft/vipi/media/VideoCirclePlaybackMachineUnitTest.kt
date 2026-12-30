package co.fallsoft.vipi.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure lifecycle & geometry regression tests for [VideoCirclePlaybackMachine] and
 * [VideoCirclePlaybackMath], guaranteeing reliable playback whether `TextureView`'s surface arrives
 * before OR after `MediaPlayer.onPrepared()`.
 */
class VideoCirclePlaybackMachineUnitTest {

    @Test
    fun surfaceFirstOrderStartsPlaybackImmediatelyOnPrepared() {
        var s = VideoCircleMachineState(durationMs = 8_000L)
        assertFalse(s.isLoading)
        assertEquals(1f, VideoCirclePlaybackMath.centerPlayOverlayAlpha(s.playing, s.isLoading), 0f)

        val tap =
            VideoCirclePlaybackMachine.onTapToggle(s, isResumed = true, voiceCallActive = false)
        assertEquals(VideoCircleCommand.LOAD_AND_PREPARE, tap.command)
        s = tap.state
        assertTrue(s.loadRequested)
        assertTrue(s.pendingStart)
        assertTrue(s.isLoading)

        val surf =
            VideoCirclePlaybackMachine.onSurfaceAvailable(
                s,
                isResumed = true,
                voiceCallActive = false,
            )
        assertEquals(VideoCircleCommand.NONE, surf.command)
        s = surf.state
        assertTrue(s.surfaceAvailable)
        assertTrue(s.isLoading)

        val prep =
            VideoCirclePlaybackMachine.onPrepared(
                s,
                durationMs = 8_400L,
                isResumed = true,
                voiceCallActive = false,
            )
        assertEquals(VideoCircleCommand.START_MEDIA, prep.command)
        s = prep.state
        assertTrue(s.playing)
        assertFalse(s.pendingStart)
        assertFalse(s.isLoading)
        assertEquals(8_400L, s.durationMs)
    }

    @Test
    fun preparedFirstOrderKeepsLoadingUntilSurfaceArrivesThenStartsPlayback() {
        var s = VideoCircleMachineState()

        val tap =
            VideoCirclePlaybackMachine.onTapToggle(s, isResumed = true, voiceCallActive = false)
        assertEquals(VideoCircleCommand.LOAD_AND_PREPARE, tap.command)
        s = tap.state
        assertTrue(s.isLoading)

        // onPrepared fires BEFORE TextureView's SurfaceTexture is ready!
        val prep =
            VideoCirclePlaybackMachine.onPrepared(
                s,
                durationMs = 12_000L,
                isResumed = true,
                voiceCallActive = false,
            )
        assertEquals(VideoCircleCommand.NONE, prep.command)
        s = prep.state
        assertTrue(s.prepared)
        assertFalse(s.playing)
        assertTrue(s.pendingStart)
        assertTrue("Must remain loading until surface attaches", s.isLoading)

        // Surface arrives afterwards -> must immediately emit START_MEDIA without a second tap!
        val surf =
            VideoCirclePlaybackMachine.onSurfaceAvailable(
                s,
                isResumed = true,
                voiceCallActive = false,
            )
        assertEquals(VideoCircleCommand.START_MEDIA, surf.command)
        s = surf.state
        assertTrue(s.playing)
        assertFalse(s.pendingStart)
        assertFalse(s.isLoading)
    }

    @Test
    fun pauseReplaySurfaceLossFocusDenialErrorAndProgressRingMathAreConsistent() {
        var s =
            VideoCircleMachineState(
                loadRequested = true,
                prepared = true,
                surfaceAvailable = true,
                playing = true,
                positionMs = 4_000L,
                durationMs = 10_000L,
            )
        assertEquals(
            144f,
            VideoCirclePlaybackMath.sweepAngleDegrees(s.positionMs, s.durationMs),
            0.1f,
        )

        // Losing the surface while playing pauses cleanly and remembers pendingStart to resume.
        val lost = VideoCirclePlaybackMachine.onSurfaceDestroyed(s)
        assertEquals(VideoCircleCommand.PAUSE_MEDIA, lost.command)
        assertFalse(lost.state.playing)
        assertTrue(lost.state.pendingStart)
        assertTrue(lost.state.isLoading)

        val reattached =
            VideoCirclePlaybackMachine.onSurfaceAvailable(
                lost.state,
                isResumed = true,
                voiceCallActive = false,
            )
        assertEquals(VideoCircleCommand.START_MEDIA, reattached.command)
        s = reattached.state
        assertTrue(s.playing)

        // Audio focus denial clears pendingStart so the center play icon returns (never stuck).
        val denied = VideoCirclePlaybackMachine.onStartRejectedOrFocusDenied(s)
        assertFalse(denied.playing)
        assertFalse(denied.pendingStart)
        assertFalse(denied.isLoading)

        // Completing & tapping again seeks back to zero and replays cleanly.
        val done = VideoCirclePlaybackMachine.onCompleted(s.copy(positionMs = 10_000L))
        assertEquals(0L, done.positionMs)
        assertFalse(done.playing)
        val replay =
            VideoCirclePlaybackMachine.onTapToggle(
                done.copy(positionMs = 10_000L),
                isResumed = true,
                voiceCallActive = false,
            )
        assertEquals(VideoCircleCommand.SEEK_ZERO_AND_START, replay.command)
        assertEquals(0L, replay.state.positionMs)

        // Error followed by tap retries loading from scratch.
        val errored = VideoCirclePlaybackMachine.onError(s)
        assertTrue(errored.failed)
        assertFalse(errored.isLoading)
        val retry =
            VideoCirclePlaybackMachine.onTapToggle(
                errored,
                isResumed = true,
                voiceCallActive = false,
            )
        assertEquals(VideoCircleCommand.LOAD_AND_PREPARE, retry.command)
        assertFalse(retry.state.failed)
        assertTrue(retry.state.isLoading)
    }
}
