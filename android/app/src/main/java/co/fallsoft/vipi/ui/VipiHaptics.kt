package co.fallsoft.vipi.ui

import android.view.HapticFeedbackConstants
import android.view.View

/** Semantic haptic vocabulary matching iOS impact cues using minSdk-29-safe platform constants. */
internal object VipiHaptics {
    fun swipeThresholdArm(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun reactionMenuOpen(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun reactionPick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    fun sendCommit(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}
