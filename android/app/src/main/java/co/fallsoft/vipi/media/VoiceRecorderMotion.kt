package co.fallsoft.vipi.media

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal const val VOICE_CANCEL_THRESHOLD_DP = 64f
internal const val VOICE_LOCK_THRESHOLD_DP = 56f
internal const val VOICE_HOLD_ORB_SCALE = 1.32f
internal const val VOICE_BREATH_CYCLE_MS = 1200f

internal data class VoiceGestureProgress(
    val cancelProgress: Float,
    val lockProgress: Float,
    val shouldCancel: Boolean,
    val shouldLock: Boolean,
)

internal fun computeVoiceGestureProgress(
    horizontalPx: Float,
    upwardPx: Float,
    cancelThresholdPx: Float,
    lockThresholdPx: Float,
): VoiceGestureProgress {
    val cancelDist = (-horizontalPx).coerceAtLeast(0f)
    val lockDist = upwardPx.coerceAtLeast(0f)
    val shouldCancel =
        cancelThresholdPx > 0f && horizontalPx <= -cancelThresholdPx && -horizontalPx >= upwardPx
    val shouldLock = !shouldCancel && lockThresholdPx > 0f && upwardPx >= lockThresholdPx
    val cancelProgress =
        if (cancelThresholdPx > 0f && cancelDist > 0f && cancelDist >= lockDist) {
            (cancelDist / cancelThresholdPx).coerceIn(0f, 1f)
        } else 0f
    val lockProgress =
        if (lockThresholdPx > 0f && lockDist > 0f && lockDist > cancelDist) {
            (lockDist / lockThresholdPx).coerceIn(0f, 1f)
        } else 0f
    return VoiceGestureProgress(
        cancelProgress = cancelProgress,
        lockProgress = lockProgress,
        shouldCancel = shouldCancel,
        shouldLock = shouldLock,
    )
}

internal data class VoiceHaloSample(val scale: Float, val alpha: Float)

internal fun voiceBreathHaloSample(
    elapsedMs: Float,
    active: Boolean,
    motionEnabled: Boolean,
): VoiceHaloSample {
    if (!active) return VoiceHaloSample(scale = 1f, alpha = 0f)
    if (!motionEnabled) return VoiceHaloSample(scale = 1.18f, alpha = 0.22f)
    val phase = ((elapsedMs / VOICE_BREATH_CYCLE_MS) * 2.0 * Math.PI).toFloat()
    val wave = (0.5f * (1f + sin(phase))).coerceIn(0f, 1f)
    return VoiceHaloSample(
        scale = 1.06f + (1.42f - 1.06f) * wave,
        alpha = 0.14f + (0.36f - 0.14f) * (1f - wave * 0.45f),
    )
}

internal class VoiceRecorderHaptics(
    val onRecordStart: (View) -> Unit = { view ->
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    },
    val onLockSnap: (View) -> Unit = { view ->
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.CLOCK_TICK
        )
    },
    val onDiscard: (View) -> Unit = { view ->
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT
            else HapticFeedbackConstants.LONG_PRESS
        )
    },
)

@Composable
internal fun rememberVoiceHaloSample(active: Boolean, motionEnabled: Boolean): VoiceHaloSample {
    var elapsedMs by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, motionEnabled) {
        if (!active || !motionEnabled) {
            elapsedMs = 0f
            return@LaunchedEffect
        }
        var startNanos = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (startNanos == 0L) startNanos = now
                elapsedMs = ((now - startNanos) / 1_000_000f) % VOICE_BREATH_CYCLE_MS
            }
            delay(32)
        }
    }
    return voiceBreathHaloSample(elapsedMs, active, motionEnabled)
}

@Composable
internal fun VoiceRisingLockBadge(
    visible: Boolean,
    lockProgress: Float,
    motionEnabled: Boolean,
    motionSpecs: MediaMotionSpecs,
) {
    if (!visible) return
    val density = LocalDensity.current
    val baseRisePx = with(density) { 82.dp.toPx() }
    val pullPx = with(density) { (18f * lockProgress).dp.toPx() }
    val pillScale = 0.94f + 0.14f * lockProgress
    val pillContainer by
        animateColorAsState(
            targetValue =
                if (lockProgress >= 0.78f) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh,
            animationSpec = motionSpecs.resolveFadeColor(motionEnabled),
            label = "VoiceLockPillBg",
        )
    val pillTint by
        animateColorAsState(
            targetValue =
                if (lockProgress >= 0.78f) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
            animationSpec = motionSpecs.resolveFadeColor(motionEnabled),
            label = "VoiceLockPillFg",
        )
    Popup(
        alignment = Alignment.TopCenter,
        offset = IntOffset(0, -(baseRisePx + pullPx).roundToInt()),
        properties = PopupProperties(focusable = false, clippingEnabled = false),
    ) {
        Surface(
            shape = CircleShape,
            color = pillContainer,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier =
                Modifier.graphicsLayer {
                    scaleX = pillScale
                    scaleY = pillScale
                    alpha = (0.85f + 0.15f * lockProgress).coerceIn(0f, 1f)
                },
        ) {
            Column(
                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = pillTint,
                    modifier = Modifier.size(16.dp),
                )
                Icon(
                    Icons.Outlined.KeyboardArrowUp,
                    contentDescription = null,
                    tint = pillTint.copy(alpha = (1f - lockProgress * 0.65f).coerceIn(0.2f, 1f)),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
