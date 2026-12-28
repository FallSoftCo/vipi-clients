package co.fallsoft.vipi.immersion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GrammarPinchZoomPolicyTest {

    @Test
    fun restingTransitionsRespectThresholdsAndDeadzones() {
        // Inside deadzone (pinch in or gentle pinch out)
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(0, 0, 0.50f))
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(0, 0, 1.00f))
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(0, 0, 1.149f))

        // 0× → 1×
        assertEquals(1, GrammarPinchZoomPolicy.evaluateTransition(0, 0, 1.15f))
        assertEquals(1, GrammarPinchZoomPolicy.evaluateTransition(0, 0, 1.549f))

        // 0× → 2× deep pinch
        assertEquals(2, GrammarPinchZoomPolicy.evaluateTransition(0, 0, 1.55f))
        assertEquals(2, GrammarPinchZoomPolicy.evaluateTransition(0, 1, 1.55f))

        // Hysteresis inside same gesture: once at 1× from 0×, stays at 1× until <= 0.85
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(0, 1, 1.10f))
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(0, 1, 0.86f))
        assertEquals(0, GrammarPinchZoomPolicy.evaluateTransition(0, 1, 0.85f))

        // Once promoted to 2× from 0×, stays at 2× until gesture ends
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(0, 2, 1.60f))
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(0, 2, 0.70f))
    }

    @Test
    fun inlineTransitionsRespectExpandCollapseAndAvailability() {
        // Deadzone around 1.0
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(1, 1, 0.851f))
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(1, 1, 1.00f))
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(1, 1, 1.249f))

        // 1× → 2×
        assertEquals(2, GrammarPinchZoomPolicy.evaluateTransition(1, 1, 1.25f))
        assertEquals(2, GrammarPinchZoomPolicy.evaluateTransition(1, 1, 1.80f))

        // 1× → 0×
        assertEquals(0, GrammarPinchZoomPolicy.evaluateTransition(1, 1, 0.85f))
        assertEquals(0, GrammarPinchZoomPolicy.evaluateTransition(1, 1, 0.50f))

        // Unavailable blocks expansion but still allows collapsing 1× → 0×
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(0, 0, 1.80f, isAvailable = false))
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(1, 1, 1.50f, isAvailable = false))
        assertEquals(0, GrammarPinchZoomPolicy.evaluateTransition(1, 1, 0.80f, isAvailable = false))
    }

    @Test
    fun fullTransitionsCollapseOnlyToInline() {
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(2, 2, 1.40f))
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(2, 2, 0.821f))
        assertEquals(1, GrammarPinchZoomPolicy.evaluateTransition(2, 2, 0.82f))
        assertEquals(1, GrammarPinchZoomPolicy.evaluateTransition(2, 2, 0.50f))
        // Does not skip directly past 1× inside the same gesture
        assertNull(GrammarPinchZoomPolicy.evaluateTransition(2, 1, 0.40f))
    }

    @Test
    fun previewScaleClampsAndHonorsReduceMotion() {
        // Reduce motion always locks scale at 1.0f
        assertEquals(1.0f, GrammarPinchZoomPolicy.previewScale(1.8f, 0, motionEnabled = false))
        assertEquals(1.0f, GrammarPinchZoomPolicy.previewScale(0.6f, 1, motionEnabled = false))
        assertEquals(1.0f, GrammarPinchZoomPolicy.previewScale(0.5f, 2, motionEnabled = false))

        // Resting clamps to [1.0, 1.06]
        assertEquals(1.0f, GrammarPinchZoomPolicy.previewScale(0.7f, 0, motionEnabled = true))
        assertEquals(1.06f, GrammarPinchZoomPolicy.previewScale(3.0f, 0, motionEnabled = true))
        val restingMid = GrammarPinchZoomPolicy.previewScale(1.2f, 0, motionEnabled = true)
        assertEquals(1.022f, restingMid, 0.001f)

        // Inline clamps to [0.95, 1.05]
        assertEquals(0.95f, GrammarPinchZoomPolicy.previewScale(0.2f, 1, motionEnabled = true))
        assertEquals(1.05f, GrammarPinchZoomPolicy.previewScale(2.5f, 1, motionEnabled = true))

        // Full clamps to [0.92, 1.0]
        assertEquals(1.0f, GrammarPinchZoomPolicy.previewScale(1.5f, 2, motionEnabled = true))
        assertEquals(0.92f, GrammarPinchZoomPolicy.previewScale(0.2f, 2, motionEnabled = true))
    }

    @Test
    fun invalidScalesNeverTransitionOrDistortPreview() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0f, -1.5f).forEach { bad
            ->
            assertNull(GrammarPinchZoomPolicy.evaluateTransition(0, 0, bad))
            assertNull(GrammarPinchZoomPolicy.evaluateTransition(1, 1, bad))
            assertNull(GrammarPinchZoomPolicy.evaluateTransition(2, 2, bad))
            assertEquals(1.0f, GrammarPinchZoomPolicy.previewScale(bad, 0, motionEnabled = true))
            assertEquals(1.0f, GrammarPinchZoomPolicy.previewScale(bad, 1, motionEnabled = true))
            assertEquals(1.0f, GrammarPinchZoomPolicy.previewScale(bad, 2, motionEnabled = true))
        }
    }

    @Test
    fun enumOverloadsAndResolveTargetMatchIntApi() {
        assertEquals(
            GrammarZoomLevel.INLINE,
            GrammarPinchZoomPolicy.resolveTarget(GrammarZoomLevel.RESTING, 1.2f),
        )
        assertEquals(
            GrammarZoomLevel.FULL,
            GrammarPinchZoomPolicy.resolveTarget(GrammarZoomLevel.RESTING, 1.6f),
        )
        assertEquals(
            GrammarZoomLevel.FULL,
            GrammarPinchZoomPolicy.resolveTarget(GrammarZoomLevel.INLINE, 1.3f),
        )
        assertEquals(
            GrammarZoomLevel.RESTING,
            GrammarPinchZoomPolicy.resolveTarget(GrammarZoomLevel.INLINE, 0.8f),
        )
        assertEquals(
            GrammarZoomLevel.INLINE,
            GrammarPinchZoomPolicy.resolveTarget(GrammarZoomLevel.FULL, 0.8f),
        )
    }

    @Test
    fun staggeredFingerLiftDrainsRemainingPointersWithoutEvaluatingTransitions() {
        // Multi-touch seen + 1 finger still down -> keep draining, stop evaluating zoom.
        assertEquals(true, GrammarPinchZoomPolicy.shouldDrainRemainingPointers(true, 1))
        assertEquals(true, GrammarPinchZoomPolicy.shouldDrainRemainingPointers(true, 2))
        assertEquals(false, GrammarPinchZoomPolicy.shouldDrainRemainingPointers(true, 0))
        assertEquals(false, GrammarPinchZoomPolicy.shouldDrainRemainingPointers(false, 1))

        assertEquals(false, GrammarPinchZoomPolicy.shouldEvaluatePinch(0))
        assertEquals(false, GrammarPinchZoomPolicy.shouldEvaluatePinch(1))
        assertEquals(true, GrammarPinchZoomPolicy.shouldEvaluatePinch(2))
        assertEquals(true, GrammarPinchZoomPolicy.shouldEvaluatePinch(3))
    }
}
