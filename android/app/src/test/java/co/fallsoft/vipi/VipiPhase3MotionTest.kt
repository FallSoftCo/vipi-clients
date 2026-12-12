package co.fallsoft.vipi

import androidx.activity.BackEventCompat
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.vipiScreenDepth
import co.fallsoft.vipi.groups.groupRouteDepth
import co.fallsoft.vipi.ui.NavigationDirection
import co.fallsoft.vipi.ui.PREDICTIVE_BACK_MAX_SHIFT_DP
import co.fallsoft.vipi.ui.PREDICTIVE_BACK_MIN_SCALE
import co.fallsoft.vipi.ui.VIPI_PRESS_SCALE
import co.fallsoft.vipi.ui.VIPI_REDUCED_PRESS_ALPHA
import co.fallsoft.vipi.ui.computePredictiveBackTransform
import co.fallsoft.vipi.ui.computePressMotionTransform
import co.fallsoft.vipi.ui.parallaxLeadOffsetPx
import co.fallsoft.vipi.ui.resolveNavigationDirection
import co.fallsoft.vipi.ui.trailingEdgeOffsetPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VipiPhase3MotionTest {
    @Test
    fun navigationDirectionResolvesForwardBackwardAndLateralFromDepths() {
        assertEquals(NavigationDirection.FORWARD, resolveNavigationDirection(0, 1))
        assertEquals(NavigationDirection.FORWARD, resolveNavigationDirection(5, 7))
        assertEquals(NavigationDirection.BACKWARD, resolveNavigationDirection(7, 5))
        assertEquals(NavigationDirection.BACKWARD, resolveNavigationDirection(2, 0))
        assertEquals(NavigationDirection.LATERAL, resolveNavigationDirection(7, 7))

        // App-wide Screen depth hierarchy preserves push/pop across onboarding and main app flows.
        assertTrue(vipiScreenDepth(Screen.WELCOME) < vipiScreenDepth(Screen.LANGUAGE))
        assertTrue(vipiScreenDepth(Screen.LANGUAGE) < vipiScreenDepth(Screen.TUTORIAL))
        assertTrue(vipiScreenDepth(Screen.TUTORIAL) < vipiScreenDepth(Screen.ACCOUNT))
        assertTrue(vipiScreenDepth(Screen.ACCOUNT) < vipiScreenDepth(Screen.PROFILE))
        assertTrue(vipiScreenDepth(Screen.PROFILE) < vipiScreenDepth(Screen.HOME))
        assertTrue(vipiScreenDepth(Screen.HOME) < vipiScreenDepth(Screen.NEW_CHAT))
        assertTrue(vipiScreenDepth(Screen.HOME) < vipiScreenDepth(Screen.SETTINGS))
        assertTrue(vipiScreenDepth(Screen.HOME) < vipiScreenDepth(Screen.CONVERSATION))
        assertTrue(vipiScreenDepth(Screen.NEW_CHAT) < vipiScreenDepth(Screen.CONVERSATION))
        assertTrue(vipiScreenDepth(Screen.NEW_CHAT) < vipiScreenDepth(Screen.GROUPS))
        assertTrue(vipiScreenDepth(Screen.SETTINGS) < vipiScreenDepth(Screen.BACKUP))
        assertTrue(vipiScreenDepth(Screen.SETTINGS) < vipiScreenDepth(Screen.LICENSES))
        assertTrue(vipiScreenDepth(Screen.SETTINGS) < vipiScreenDepth(Screen.HELP))
        assertTrue(vipiScreenDepth(Screen.SETTINGS) < vipiScreenDepth(Screen.LANGUAGE_DOWNLOAD))
        assertTrue(vipiScreenDepth(Screen.CONVERSATION) < vipiScreenDepth(Screen.LANGUAGE_DOWNLOAD))

        // Replaying the tour or opening tutorial from Help/Settings pushes forward cleanly.
        assertTrue(
            vipiScreenDepth(Screen.SETTINGS) <
                vipiScreenDepth(Screen.WELCOME, replayingGuide = true)
        )
        assertTrue(
            vipiScreenDepth(Screen.HELP) < vipiScreenDepth(Screen.TUTORIAL, tutorialFromApp = true)
        )

        // Groups navigator depth hierarchy pushes home -> create -> conversation -> info -> invite.
        assertTrue(groupRouteDepth("home") < groupRouteDepth("create"))
        assertTrue(groupRouteDepth("create") < groupRouteDepth("conversation"))
        assertTrue(groupRouteDepth("home") < groupRouteDepth("conversation"))
        assertTrue(groupRouteDepth("conversation") < groupRouteDepth("info"))
        assertTrue(groupRouteDepth("info") < groupRouteDepth("invite"))
    }

    @Test
    fun parallaxAndTrailingEdgeOffsetsRespectLtrAndRtlDirections() {
        val width = 1080
        // LTR: trailing is +100%, underlying parallax glides -25%.
        assertEquals(1080, trailingEdgeOffsetPx(width, rtl = false))
        assertEquals(-270, parallaxLeadOffsetPx(width, rtl = false))

        // RTL: trailing mirrors to -100%, underlying parallax glides +25%.
        assertEquals(-1080, trailingEdgeOffsetPx(width, rtl = true))
        assertEquals(270, parallaxLeadOffsetPx(width, rtl = true))

        // Zero-width safety.
        assertEquals(0, trailingEdgeOffsetPx(0, rtl = false))
        assertEquals(0, parallaxLeadOffsetPx(0, rtl = true))
    }

    @Test
    fun predictiveBackTransformBoundsScaleAndHorizontalShiftAcrossEdgesAndReducedMotion() {
        val density = 3f
        val maxShiftPx = PREDICTIVE_BACK_MAX_SHIFT_DP * density // 132px

        val resting =
            computePredictiveBackTransform(
                progress = 0f,
                swipeEdge = BackEventCompat.EDGE_LEFT,
                density = density,
                rtl = false,
                motionEnabled = true,
            )
        assertEquals(1f, resting.scale, 0.0001f)
        assertEquals(0f, resting.translationX, 0.0001f)

        val midLeft =
            computePredictiveBackTransform(
                progress = 0.5f,
                swipeEdge = BackEventCompat.EDGE_LEFT,
                density = density,
                rtl = false,
                motionEnabled = true,
            )
        assertEquals(0.985f, midLeft.scale, 0.0001f)
        assertEquals(maxShiftPx * 0.5f, midLeft.translationX, 0.01f)

        val fullRight =
            computePredictiveBackTransform(
                progress = 1f,
                swipeEdge = BackEventCompat.EDGE_RIGHT,
                density = density,
                rtl = false,
                motionEnabled = true,
            )
        assertEquals(PREDICTIVE_BACK_MIN_SCALE, fullRight.scale, 0.0001f)
        assertEquals(-maxShiftPx, fullRight.translationX, 0.01f)

        // Clamps out-of-range progress cleanly.
        val clampedHigh =
            computePredictiveBackTransform(
                progress = 1.75f,
                swipeEdge = BackEventCompat.EDGE_NONE,
                density = density,
                rtl = false,
                motionEnabled = true,
            )
        assertEquals(PREDICTIVE_BACK_MIN_SCALE, clampedHigh.scale, 0.0001f)
        assertEquals(maxShiftPx, clampedHigh.translationX, 0.01f)

        val clampedHighRtl =
            computePredictiveBackTransform(
                progress = 1.5f,
                swipeEdge = BackEventCompat.EDGE_NONE,
                density = density,
                rtl = true,
                motionEnabled = true,
            )
        assertEquals(PREDICTIVE_BACK_MIN_SCALE, clampedHighRtl.scale, 0.0001f)
        assertEquals(-maxShiftPx, clampedHighRtl.translationX, 0.01f)

        val clampedLow =
            computePredictiveBackTransform(
                progress = -0.3f,
                swipeEdge = BackEventCompat.EDGE_LEFT,
                density = density,
                rtl = false,
                motionEnabled = true,
            )
        assertEquals(1f, clampedLow.scale, 0.0001f)
        assertEquals(0f, clampedLow.translationX, 0.0001f)

        // Reduced motion disables scale/translation displacement completely.
        val reduced =
            computePredictiveBackTransform(
                progress = 0.8f,
                swipeEdge = BackEventCompat.EDGE_LEFT,
                density = density,
                rtl = false,
                motionEnabled = false,
            )
        assertEquals(1f, reduced.scale, 0.0001f)
        assertEquals(0f, reduced.translationX, 0.0001f)
    }

    @Test
    fun pressMotionTransformUsesSnappyScaleWithMotionAndOpacityUnderReducedMotion() {
        val unpressed = computePressMotionTransform(pressed = false, motionEnabled = true)
        assertEquals(1f, unpressed.scale, 0.0001f)
        assertEquals(1f, unpressed.alpha, 0.0001f)

        val pressedMotion = computePressMotionTransform(pressed = true, motionEnabled = true)
        assertEquals(VIPI_PRESS_SCALE, pressedMotion.scale, 0.0001f)
        assertEquals(1f, pressedMotion.alpha, 0.0001f)

        val pressedReduced = computePressMotionTransform(pressed = true, motionEnabled = false)
        assertEquals(1f, pressedReduced.scale, 0.0001f)
        assertEquals(VIPI_REDUCED_PRESS_ALPHA, pressedReduced.alpha, 0.0001f)

        val disabled =
            computePressMotionTransform(pressed = true, enabled = false, motionEnabled = true)
        assertEquals(1f, disabled.scale, 0.0001f)
        assertEquals(1f, disabled.alpha, 0.0001f)
    }

    @Test
    fun onboardingAndAccountSheetStepDirectionsMatchIndices() {
        // MamboOnboarding: NAME(0) -> LANGUAGES(1) -> PREVIEW(2) -> NOTIFICATIONS(3)
        assertEquals(NavigationDirection.FORWARD, resolveNavigationDirection(0, 1))
        assertEquals(NavigationDirection.FORWARD, resolveNavigationDirection(1, 2))
        assertEquals(NavigationDirection.FORWARD, resolveNavigationDirection(2, 3))
        assertEquals(NavigationDirection.BACKWARD, resolveNavigationDirection(3, 2))
        assertEquals(NavigationDirection.BACKWARD, resolveNavigationDirection(1, 0))
        assertEquals(NavigationDirection.LATERAL, resolveNavigationDirection(2, 2))

        // MamboAccountSheet: CHOOSER(0) -> EMAIL(1) -> CODE(2)
        assertEquals(NavigationDirection.FORWARD, resolveNavigationDirection(0, 1))
        assertEquals(NavigationDirection.FORWARD, resolveNavigationDirection(1, 2))
        assertEquals(NavigationDirection.BACKWARD, resolveNavigationDirection(2, 1))
        assertEquals(NavigationDirection.BACKWARD, resolveNavigationDirection(1, 0))
    }
}
