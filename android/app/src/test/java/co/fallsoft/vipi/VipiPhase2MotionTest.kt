package co.fallsoft.vipi

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import co.fallsoft.vipi.immersion.PHOTO_PIN_STAGGER_MAX_MS
import co.fallsoft.vipi.immersion.PHOTO_PIN_STAGGER_STEP_MS
import co.fallsoft.vipi.immersion.photoVisionPinStaggerDelayMs
import co.fallsoft.vipi.immersion.photoVisionSpeakingPulse
import co.fallsoft.vipi.media.PHOTO_DISMISS_THRESHOLD_DP
import co.fallsoft.vipi.media.PHOTO_DRAG_MIN_SCALE
import co.fallsoft.vipi.media.PHOTO_DRAG_MIN_SCRIM_ALPHA
import co.fallsoft.vipi.media.VOICE_CANCEL_THRESHOLD_DP
import co.fallsoft.vipi.media.VOICE_LOCK_THRESHOLD_DP
import co.fallsoft.vipi.media.computePhotoHeroStart
import co.fallsoft.vipi.media.computeVoiceGestureProgress
import co.fallsoft.vipi.media.dismissDragFraction
import co.fallsoft.vipi.media.interpolatePhotoHero
import co.fallsoft.vipi.media.photoDragScale
import co.fallsoft.vipi.media.photoDragScrimAlpha
import co.fallsoft.vipi.media.shouldDismissPhotoDrag
import co.fallsoft.vipi.media.smoothVoiceLevel
import co.fallsoft.vipi.media.voiceBreathHaloSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VipiPhase2MotionTest {
    @Test
    fun photoViewerDismissThresholdScrimAlphaAndScaleFollowUnified110DpContract() {
        assertEquals(110f, PHOTO_DISMISS_THRESHOLD_DP, 0.001f)
        val density = 3f
        val thresholdPx = PHOTO_DISMISS_THRESHOLD_DP * density // 330px

        assertEquals(0f, dismissDragFraction(0f, thresholdPx), 0.0001f)
        assertEquals(1f, photoDragScale(0f, thresholdPx), 0.0001f)
        assertEquals(1f, photoDragScrimAlpha(0f, thresholdPx), 0.0001f)
        assertFalse(shouldDismissPhotoDrag(thresholdPx - 1f, thresholdPx))
        assertFalse(shouldDismissPhotoDrag(-(thresholdPx - 1f), thresholdPx))

        // Halfway through 110dp drag.
        val half = thresholdPx / 2f
        assertEquals(0.5f, dismissDragFraction(half, thresholdPx), 0.0001f)
        assertEquals(0.94f, photoDragScale(half, thresholdPx), 0.001f)
        assertEquals(0.64f, photoDragScrimAlpha(-half, thresholdPx), 0.001f)

        // Crossing 110dp in either vertical direction arms dismiss and clamps visual curves.
        assertTrue(shouldDismissPhotoDrag(thresholdPx, thresholdPx))
        assertTrue(shouldDismissPhotoDrag(-thresholdPx - 20f, thresholdPx))
        assertEquals(PHOTO_DRAG_MIN_SCALE, photoDragScale(thresholdPx * 2f, thresholdPx), 0.0001f)
        assertEquals(
            PHOTO_DRAG_MIN_SCRIM_ALPHA,
            photoDragScrimAlpha(-thresholdPx * 2f, thresholdPx),
            0.0001f,
        )
    }

    @Test
    fun photoViewerHeroZoomComputesSourceBoundsAndGracefulFallbacks() {
        val container = IntSize(1080, 2400)
        val thumbBounds = Rect(120f, 800f, 720f, 1250f) // 600x450 centered at (420, 1025)

        val fromBounds =
            computePhotoHeroStart(
                sourceBounds = thumbBounds,
                containerSize = container,
                imageWidth = 1600,
                imageHeight = 1200,
                motionEnabled = true,
            )
        assertTrue(fromBounds.scale in 0.5f..0.6f)
        assertEquals(-120f, fromBounds.translationX, 0.01f)
        assertEquals(-175f, fromBounds.translationY, 0.01f)
        assertEquals(0f, fromBounds.alpha, 0.001f)

        val mid = interpolatePhotoHero(fromBounds, progress = 0.5f)
        assertEquals(-60f, mid.translationX, 0.01f)
        assertEquals(-87.5f, mid.translationY, 0.01f)
        assertEquals(0.5f, mid.alpha, 0.001f)

        val settled = interpolatePhotoHero(fromBounds, progress = 1f)
        assertEquals(1f, settled.scale, 0.0001f)
        assertEquals(0f, settled.translationX, 0.0001f)
        assertEquals(0f, settled.translationY, 0.0001f)
        assertEquals(1f, settled.alpha, 0.0001f)

        // Null source bounds: gentle in-place scale + fade fallback.
        val nullFallback =
            computePhotoHeroStart(
                sourceBounds = null,
                containerSize = container,
                imageWidth = 1600,
                imageHeight = 1200,
                motionEnabled = true,
            )
        assertEquals(0.92f, nullFallback.scale, 0.001f)
        assertEquals(0f, nullFallback.translationX, 0.001f)
        assertEquals(0f, nullFallback.translationY, 0.001f)

        // Reduced motion: no zoom/pan displacement, opacity fade only.
        val reduced =
            computePhotoHeroStart(
                sourceBounds = thumbBounds,
                containerSize = container,
                imageWidth = 1600,
                imageHeight = 1200,
                motionEnabled = false,
            )
        assertEquals(1f, reduced.scale, 0.001f)
        assertEquals(0f, reduced.translationX, 0.001f)
        assertEquals(0f, reduced.translationY, 0.001f)
    }

    @Test
    fun voiceDragCancelAndLockProgressTrackFingerAndPrecedence() {
        val density = 3f
        val cancelPx = VOICE_CANCEL_THRESHOLD_DP * density // 192px
        val lockPx = VOICE_LOCK_THRESHOLD_DP * density // 168px

        val resting = computeVoiceGestureProgress(0f, 0f, cancelPx, lockPx)
        assertEquals(0f, resting.cancelProgress, 0.0001f)
        assertEquals(0f, resting.lockProgress, 0.0001f)
        assertFalse(resting.shouldCancel)
        assertFalse(resting.shouldLock)

        // Halfway slide left toward cancel.
        val halfCancel = computeVoiceGestureProgress(-cancelPx / 2f, 10f, cancelPx, lockPx)
        assertEquals(0.5f, halfCancel.cancelProgress, 0.001f)
        assertEquals(0f, halfCancel.lockProgress, 0.001f)
        assertFalse(halfCancel.shouldCancel)

        // Crossing cancel threshold with dominant horizontal drag cancels.
        val fullCancel = computeVoiceGestureProgress(-cancelPx, cancelPx * 0.5f, cancelPx, lockPx)
        assertEquals(1f, fullCancel.cancelProgress, 0.001f)
        assertTrue(fullCancel.shouldCancel)
        assertFalse(fullCancel.shouldLock)

        // Halfway slide upward toward lock.
        val halfLock = computeVoiceGestureProgress(-8f, lockPx / 2f, cancelPx, lockPx)
        assertEquals(0f, halfLock.cancelProgress, 0.001f)
        assertEquals(0.5f, halfLock.lockProgress, 0.001f)
        assertFalse(halfLock.shouldLock)

        // Crossing lock threshold engages lock.
        val fullLock = computeVoiceGestureProgress(-12f, lockPx, cancelPx, lockPx)
        assertEquals(1f, fullLock.lockProgress, 0.001f)
        assertTrue(fullLock.shouldLock)
        assertFalse(fullLock.shouldCancel)

        // Equal diagonal magnitude past cancel threshold prioritizes cancel (matches gesture loop).
        val tie = computeVoiceGestureProgress(-cancelPx, cancelPx, cancelPx, lockPx)
        assertTrue(tie.shouldCancel)
        assertFalse(tie.shouldLock)
    }

    @Test
    fun voiceHaloAndWaveformSmoothingRespectReducedMotion() {
        val idle = voiceBreathHaloSample(elapsedMs = 300f, active = false, motionEnabled = true)
        assertEquals(0f, idle.alpha, 0.0001f)

        val reduced = voiceBreathHaloSample(elapsedMs = 300f, active = true, motionEnabled = false)
        assertEquals(1.18f, reduced.scale, 0.001f)
        assertEquals(0.22f, reduced.alpha, 0.001f)

        val peak = voiceBreathHaloSample(elapsedMs = 300f, active = true, motionEnabled = true)
        assertEquals(1.42f, peak.scale, 0.01f)

        // Waveform smoothing snaps directly when motion is disabled and interpolates when enabled.
        assertEquals(0.8f, smoothVoiceLevel(0.2f, 0.8f, motionEnabled = false), 0.0001f)
        val smoothed = smoothVoiceLevel(0.2f, 0.8f, motionEnabled = true, smoothing = 0.35f)
        assertEquals(0.41f, smoothed, 0.001f)
    }

    @Test
    fun photoVisionPinStaggerCapsAt180MsAndRespectsReducedMotion() {
        assertEquals(15, PHOTO_PIN_STAGGER_STEP_MS)
        assertEquals(180, PHOTO_PIN_STAGGER_MAX_MS)

        assertEquals(0, photoVisionPinStaggerDelayMs(0, motionEnabled = true))
        assertEquals(15, photoVisionPinStaggerDelayMs(1, motionEnabled = true))
        assertEquals(75, photoVisionPinStaggerDelayMs(5, motionEnabled = true))
        assertEquals(180, photoVisionPinStaggerDelayMs(12, motionEnabled = true))
        assertEquals(180, photoVisionPinStaggerDelayMs(25, motionEnabled = true))
        assertEquals(0, photoVisionPinStaggerDelayMs(-1, motionEnabled = true))

        // Reduced motion disables stagger delay completely.
        assertEquals(0, photoVisionPinStaggerDelayMs(4, motionEnabled = false))
        assertEquals(0, photoVisionPinStaggerDelayMs(15, motionEnabled = false))

        // Speaking pulse stays static when idle or under reduced motion, and pulses when active.
        val silent = photoVisionSpeakingPulse(225f, speaking = false, motionEnabled = true)
        assertEquals(1f, silent.scale, 0.0001f)
        assertEquals(1f, silent.alpha, 0.0001f)

        val reducedSpeak = photoVisionSpeakingPulse(225f, speaking = true, motionEnabled = false)
        assertEquals(1f, reducedSpeak.scale, 0.0001f)
        assertEquals(1f, reducedSpeak.alpha, 0.0001f)

        val activeSpeakPeak = photoVisionSpeakingPulse(225f, speaking = true, motionEnabled = true)
        assertEquals(1.18f, activeSpeakPeak.scale, 0.01f)
        assertEquals(1f, activeSpeakPeak.alpha, 0.01f)
    }
}
