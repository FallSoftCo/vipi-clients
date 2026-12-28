package co.fallsoft.vipi.immersion

/**
 * Zoom tier for inline-in-bubble (`1×`) and full-screen (`2×`) Grammar Lab inspection.
 *
 * Mirrors iOS `GrammarZoomLevel` raw integer values (`0`, `1`, `2`).
 */
enum class GrammarZoomLevel(val value: Int) {
    RESTING(0),
    INLINE(1),
    FULL(2);

    companion object {
        fun fromValue(value: Int): GrammarZoomLevel =
            entries.firstOrNull { it.value == value } ?: RESTING
    }
}

/**
 * Pure, deterministic state machine for the `0× ↔ 1× ↔ 2×` Grammar Lab 2-finger pinch gesture.
 *
 * Thresholds match iOS `GrammarPinchZoomPolicy` exactly, providing deliberate deadzones and
 * same-gesture hysteresis so resting chat scroll, light touch jitter, and continuous deep pinches
 * never flicker between zoom tiers.
 */
object GrammarPinchZoomPolicy {
    const val MIN_SCALE_DELTA: Float = 0.04f

    // Expansion thresholds
    const val RESTING_TO_INLINE_SCALE: Float = 1.15f
    const val RESTING_TO_FULL_SCALE: Float = 1.55f
    const val INLINE_TO_FULL_SCALE: Float = 1.25f

    // Collapse thresholds
    const val INLINE_TO_RESTING_SCALE: Float = 0.85f
    const val FULL_TO_INLINE_SCALE: Float = 0.82f

    // Live GPU preview scale bounds & damping gains
    const val RESTING_MAX_PREVIEW_SCALE: Float = 1.06f
    const val INLINE_MAX_PREVIEW_SCALE: Float = 1.05f
    const val INLINE_MIN_PREVIEW_SCALE: Float = 0.95f
    const val FULL_MIN_PREVIEW_SCALE: Float = 0.92f
    const val RESTING_PREVIEW_GAIN: Float = 0.11f
    const val INLINE_PREVIEW_GAIN: Float = 0.14f
    const val FULL_PREVIEW_GAIN: Float = 0.18f

    /**
     * Returns whether the pinch loop must keep consuming remaining pointer events after a staggered
     * finger lift so Finger 1 never leaks into scroll, pager, or long-press handlers.
     */
    fun shouldDrainRemainingPointers(multiTouchSeen: Boolean, pressedCount: Int): Boolean =
        multiTouchSeen && pressedCount > 0

    /**
     * Returns whether zoom tier evaluation should run for the current frame. Once fewer than two
     * fingers remain pressed, transition evaluation stops while remaining pointers drain cleanly.
     */
    fun shouldEvaluatePinch(pressedCount: Int): Boolean = pressedCount >= 2

    /**
     * Computes a clamped, damped live scale preview for an active 2-finger pinch gesture.
     *
     * Always returns `1.0f` when [motionEnabled] is `false` or when [scale] is invalid.
     */
    fun previewScale(scale: Float, currentLevel: Int, motionEnabled: Boolean): Float {
        if (!motionEnabled || !scale.isFinite() || scale <= 0f) return 1.0f
        val delta = scale - 1.0f
        return when (currentLevel) {
            GrammarZoomLevel.RESTING.value ->
                (1.0f + delta * RESTING_PREVIEW_GAIN).coerceIn(1.0f, RESTING_MAX_PREVIEW_SCALE)
            GrammarZoomLevel.INLINE.value ->
                (1.0f + delta * INLINE_PREVIEW_GAIN).coerceIn(
                    INLINE_MIN_PREVIEW_SCALE,
                    INLINE_MAX_PREVIEW_SCALE,
                )
            GrammarZoomLevel.FULL.value ->
                (1.0f + delta * FULL_PREVIEW_GAIN).coerceIn(FULL_MIN_PREVIEW_SCALE, 1.0f)
            else -> 1.0f
        }
    }

    fun previewScale(scale: Float, currentLevel: GrammarZoomLevel, motionEnabled: Boolean): Float =
        previewScale(scale, currentLevel.value, motionEnabled)

    /**
     * Evaluates whether a pinch update crosses a zoom tier boundary relative to [startLevel] and
     * the gesture's [currentLevel]. Returns `null` when staying inside the current deadzone.
     */
    fun evaluateTransition(
        startLevel: Int,
        currentLevel: Int,
        scale: Float,
        isAvailable: Boolean = true,
    ): Int? {
        if (!scale.isFinite() || scale <= 0f) return null
        return when (startLevel) {
            GrammarZoomLevel.RESTING.value -> evaluateFromResting(currentLevel, scale, isAvailable)
            GrammarZoomLevel.INLINE.value -> evaluateFromInline(currentLevel, scale, isAvailable)
            GrammarZoomLevel.FULL.value ->
                if (currentLevel == GrammarZoomLevel.FULL.value && scale <= FULL_TO_INLINE_SCALE) {
                    GrammarZoomLevel.INLINE.value
                } else {
                    null
                }
            else -> null
        }
    }

    fun evaluateTransition(
        startLevel: GrammarZoomLevel,
        currentLevel: GrammarZoomLevel,
        scale: Float,
        isAvailable: Boolean = true,
    ): GrammarZoomLevel? =
        evaluateTransition(startLevel.value, currentLevel.value, scale, isAvailable)?.let {
            GrammarZoomLevel.fromValue(it)
        }

    /** Resolves the resulting zoom tier for a single stateless magnification sample. */
    fun resolveTarget(currentLevel: Int, scale: Float, isAvailable: Boolean = true): Int =
        evaluateTransition(currentLevel, currentLevel, scale, isAvailable) ?: currentLevel

    fun resolveTarget(
        currentLevel: GrammarZoomLevel,
        scale: Float,
        isAvailable: Boolean = true,
    ): GrammarZoomLevel =
        GrammarZoomLevel.fromValue(resolveTarget(currentLevel.value, scale, isAvailable))

    private fun evaluateFromResting(currentLevel: Int, scale: Float, isAvailable: Boolean): Int? {
        if (!isAvailable) return null
        return when {
            currentLevel != GrammarZoomLevel.FULL.value && scale >= RESTING_TO_FULL_SCALE ->
                GrammarZoomLevel.FULL.value
            currentLevel == GrammarZoomLevel.RESTING.value && scale >= RESTING_TO_INLINE_SCALE ->
                GrammarZoomLevel.INLINE.value
            currentLevel == GrammarZoomLevel.INLINE.value && scale <= INLINE_TO_RESTING_SCALE ->
                GrammarZoomLevel.RESTING.value
            else -> null
        }
    }

    private fun evaluateFromInline(currentLevel: Int, scale: Float, isAvailable: Boolean): Int? {
        if (currentLevel != GrammarZoomLevel.INLINE.value) return null
        return when {
            isAvailable && scale >= INLINE_TO_FULL_SCALE -> GrammarZoomLevel.FULL.value
            scale <= INLINE_TO_RESTING_SCALE -> GrammarZoomLevel.RESTING.value
            else -> null
        }
    }
}
