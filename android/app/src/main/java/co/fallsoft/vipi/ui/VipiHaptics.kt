package co.fallsoft.vipi.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.core.content.ContextCompat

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

    fun voiceRecordStart(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun voiceLockSnap(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else if (!tryPredefinedVibration(view, VibrationEffect.EFFECT_DOUBLE_CLICK)) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    fun voiceDiscard(view: View) {
        performReject(view)
    }

    fun selectionTick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun actionReject(view: View) {
        performReject(view)
    }

    fun immersionRevealHold(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun scriptSwitchDoubleTap(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun performReject(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
        } else if (!tryPredefinedVibration(view, VibrationEffect.EFFECT_HEAVY_CLICK)) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    private fun tryPredefinedVibration(view: View, effectId: Int): Boolean {
        val context = view.context
        if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.VIBRATE) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val vibrator = context.getSystemService(Vibrator::class.java) ?: return false
        if (!vibrator.hasVibrator()) return false
        return runCatching {
            @Suppress("DEPRECATION") vibrator.vibrate(VibrationEffect.createPredefined(effectId))
        }
            .isSuccess
    }
}
