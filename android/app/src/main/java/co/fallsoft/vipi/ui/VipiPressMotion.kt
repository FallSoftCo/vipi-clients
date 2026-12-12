package co.fallsoft.vipi.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput

internal const val VIPI_PRESS_SCALE = 0.97f
internal const val VIPI_REDUCED_PRESS_ALPHA = 0.85f

internal data class PressMotionTransform(val scale: Float, val alpha: Float)

internal fun computePressMotionTransform(
    pressed: Boolean,
    enabled: Boolean = true,
    pressedScale: Float = VIPI_PRESS_SCALE,
    reducedMotionAlpha: Float = VIPI_REDUCED_PRESS_ALPHA,
    motionEnabled: Boolean = true,
): PressMotionTransform {
    if (!pressed || !enabled) return PressMotionTransform(scale = 1f, alpha = 1f)
    return if (motionEnabled) {
        PressMotionTransform(scale = pressedScale, alpha = 1f)
    } else {
        PressMotionTransform(scale = 1f, alpha = reducedMotionAlpha)
    }
}

internal fun Modifier.vipiPressScale(
    interactionSource: InteractionSource,
    scale: Float = VIPI_PRESS_SCALE,
    enabled: Boolean = true,
    motionEnabled: Boolean? = null,
): Modifier = composed {
    val resolvedMotion = motionEnabled ?: rememberVipiMotionEnabled()
    val pressed by interactionSource.collectIsPressedAsState()
    applyPressMotion(
        pressed = pressed,
        pressedScale = scale,
        enabled = enabled,
        motionEnabled = resolvedMotion,
    )
}

internal fun Modifier.vipiPressScale(
    scale: Float = VIPI_PRESS_SCALE,
    enabled: Boolean = true,
    motionEnabled: Boolean? = null,
): Modifier = composed {
    val resolvedMotion = motionEnabled ?: rememberVipiMotionEnabled()
    var pressed by remember { mutableStateOf(false) }
    val trackingModifier =
        if (!enabled) Modifier
        else {
            Modifier.pointerInput(enabled) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                    }
                }
            }
        }
    trackingModifier.applyPressMotion(
        pressed = pressed,
        pressedScale = scale,
        enabled = enabled,
        motionEnabled = resolvedMotion,
    )
}

@Composable
private fun Modifier.applyPressMotion(
    pressed: Boolean,
    pressedScale: Float,
    enabled: Boolean,
    motionEnabled: Boolean,
): Modifier {
    val target =
        computePressMotionTransform(
            pressed = pressed,
            enabled = enabled,
            pressedScale = pressedScale,
            motionEnabled = motionEnabled,
        )
    val animatedScale by
        animateFloatAsState(
            targetValue = target.scale,
            animationSpec = VipiMotion.snappySpec(motionEnabled),
            label = "vipi-press-scale",
        )
    val animatedAlpha by
        animateFloatAsState(
            targetValue = target.alpha,
            animationSpec = VipiMotion.fadeSpec(motionEnabled),
            label = "vipi-press-alpha",
        )
    return this.graphicsLayer {
        scaleX = animatedScale
        scaleY = animatedScale
        alpha = animatedAlpha
    }
}
