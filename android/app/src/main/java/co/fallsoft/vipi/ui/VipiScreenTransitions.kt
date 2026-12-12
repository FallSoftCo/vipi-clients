package co.fallsoft.vipi.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

internal const val PREDICTIVE_BACK_MIN_SCALE = 0.97f
internal const val PREDICTIVE_BACK_MAX_SHIFT_DP = 44f
internal const val SCREEN_PARALLAX_DIM_ALPHA = 0.86f
private const val SCREEN_PARALLAX_FRACTION = 0.25f

internal enum class NavigationDirection {
    FORWARD,
    BACKWARD,
    LATERAL,
}

internal data class PredictiveBackTransform(val scale: Float, val translationX: Float)

internal fun resolveNavigationDirection(fromDepth: Int, toDepth: Int): NavigationDirection =
    when {
        toDepth > fromDepth -> NavigationDirection.FORWARD
        toDepth < fromDepth -> NavigationDirection.BACKWARD
        else -> NavigationDirection.LATERAL
    }

internal fun parallaxLeadOffsetPx(widthPx: Int, rtl: Boolean): Int {
    val magnitude = (widthPx * SCREEN_PARALLAX_FRACTION).roundToInt()
    return if (rtl) magnitude else -magnitude
}

internal fun trailingEdgeOffsetPx(widthPx: Int, rtl: Boolean): Int = if (rtl) -widthPx else widthPx

internal fun computePredictiveBackTransform(
    progress: Float,
    swipeEdge: Int,
    density: Float,
    rtl: Boolean,
    motionEnabled: Boolean,
): PredictiveBackTransform {
    val clamped = progress.coerceIn(0f, 1f)
    if (!motionEnabled || clamped <= 0f) {
        return PredictiveBackTransform(scale = 1f, translationX = 0f)
    }
    val scale = 1f - (1f - PREDICTIVE_BACK_MIN_SCALE) * clamped
    val maxShiftPx = PREDICTIVE_BACK_MAX_SHIFT_DP * density
    val directionSign =
        when (swipeEdge) {
            BackEventCompat.EDGE_LEFT -> 1f
            BackEventCompat.EDGE_RIGHT -> -1f
            else -> if (rtl) -1f else 1f
        }
    return PredictiveBackTransform(
        scale = scale,
        translationX = clamped * maxShiftPx * directionSign,
    )
}

/**
 * Push/pop horizontal screen transition with -25% underlying parallax + subtle dim on push and
 * exact reverse on pop, degrading cleanly to [VipiMotion.ReducedFade] under reduced motion.
 */
internal fun vipiScreenTransition(
    fromDepth: Int,
    toDepth: Int,
    rtl: Boolean,
    motionEnabled: Boolean,
    clipSize: Boolean = false,
): ContentTransform {
    val direction = resolveNavigationDirection(fromDepth, toDepth)
    val sizeTransform = SizeTransform(clip = clipSize)
    if (!motionEnabled || direction == NavigationDirection.LATERAL) {
        val fadeSpec =
            if (motionEnabled) VipiMotion.fadeSpec<Float>(true) else VipiMotion.ReducedFade
        return ContentTransform(
            targetContentEnter = fadeIn(fadeSpec),
            initialContentExit = fadeOut(fadeSpec),
            targetContentZIndex = toDepth.toFloat(),
            sizeTransform = sizeTransform,
        )
    }
    val offsetSpec = VipiMotion.smoothIntOffset(true)
    val dimFadeSpec = VipiMotion.fadeSpec<Float>(true)
    return when (direction) {
        NavigationDirection.FORWARD ->
            ContentTransform(
                targetContentEnter =
                    slideInHorizontally(offsetSpec) { width -> trailingEdgeOffsetPx(width, rtl) },
                initialContentExit =
                    slideOutHorizontally(offsetSpec) { width -> parallaxLeadOffsetPx(width, rtl) } +
                        fadeOut(dimFadeSpec, targetAlpha = SCREEN_PARALLAX_DIM_ALPHA),
                targetContentZIndex = toDepth.toFloat(),
                sizeTransform = sizeTransform,
            )
        NavigationDirection.BACKWARD ->
            ContentTransform(
                targetContentEnter =
                    slideInHorizontally(offsetSpec) { width -> parallaxLeadOffsetPx(width, rtl) } +
                        fadeIn(dimFadeSpec, initialAlpha = SCREEN_PARALLAX_DIM_ALPHA),
                initialContentExit =
                    slideOutHorizontally(offsetSpec) { width -> trailingEdgeOffsetPx(width, rtl) },
                targetContentZIndex = toDepth.toFloat(),
                sizeTransform = sizeTransform,
            )
        NavigationDirection.LATERAL ->
            ContentTransform(
                targetContentEnter = fadeIn(dimFadeSpec),
                initialContentExit = fadeOut(dimFadeSpec),
                targetContentZIndex = toDepth.toFloat(),
                sizeTransform = sizeTransform,
            )
    }
}

/**
 * Directional horizontal slide transition for multi-step onboarding and auth sheets, matching
 * [VipiMotion.Gentle] / [VipiMotion.Smooth] with clean [VipiMotion.ReducedFade] fallback.
 */
internal fun vipiStepTransition(
    fromStep: Int,
    toStep: Int,
    rtl: Boolean,
    motionEnabled: Boolean,
    gentle: Boolean = true,
    clipSize: Boolean = false,
): ContentTransform {
    val direction = resolveNavigationDirection(fromStep, toStep)
    val sizeTransform =
        SizeTransform(clip = clipSize) { _, _ ->
            if (gentle) VipiMotion.gentleSpec(motionEnabled, IntSize.VisibilityThreshold)
            else VipiMotion.smoothIntSize(motionEnabled)
        }
    if (!motionEnabled || direction == NavigationDirection.LATERAL) {
        val fadeSpec =
            if (motionEnabled) VipiMotion.fadeSpec<Float>(true) else VipiMotion.ReducedFade
        return ContentTransform(
            targetContentEnter = fadeIn(fadeSpec),
            initialContentExit = fadeOut(fadeSpec),
            sizeTransform = sizeTransform,
        )
    }
    val offsetSpec =
        if (gentle)
            VipiMotion.gentleSpec(true, androidx.compose.ui.unit.IntOffset.VisibilityThreshold)
        else VipiMotion.smoothIntOffset(true)
    val fadeSpec = VipiMotion.fadeSpec<Float>(true)
    val forward = direction == NavigationDirection.FORWARD
    val enter =
        slideInHorizontally(offsetSpec) { width ->
            if (forward) trailingEdgeOffsetPx(width, rtl) else -trailingEdgeOffsetPx(width, rtl)
        } + fadeIn(fadeSpec)
    val exit =
        slideOutHorizontally(offsetSpec) { width ->
            if (forward) -trailingEdgeOffsetPx(width, rtl) else trailingEdgeOffsetPx(width, rtl)
        } + fadeOut(fadeSpec)
    return ContentTransform(
        targetContentEnter = enter,
        initialContentExit = exit,
        sizeTransform = sizeTransform,
    )
}

/**
 * Wraps a child screen in [androidx.activity.compose.PredictiveBackHandler], translating and
 * scaling to 0.97x live with [BackEventCompat.progress] and snapping back with [VipiMotion.Snappy]
 * on cancel.
 */
@Composable
internal fun PredictiveBackHost(
    enabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_NONE) }
    val scope = rememberCoroutineScope()
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnBack by rememberUpdatedState(onBack)
    val currentMotionEnabled by rememberUpdatedState(motionEnabled)

    LaunchedEffect(enabled, motionEnabled) {
        if ((!enabled || !motionEnabled) && progress.value != 0f) {
            progress.snapTo(0f)
        }
    }

    PredictiveBackHandler(enabled = enabled) { events: Flow<BackEventCompat> ->
        try {
            events.collect { event ->
                swipeEdge = event.swipeEdge
                if (currentMotionEnabled) {
                    progress.snapTo(event.progress.coerceIn(0f, 1f))
                }
            }
            currentOnBack()
            scope.launch {
                withFrameNanos {}
                if (currentEnabled && progress.value != 0f) {
                    progress.animateTo(0f, VipiMotion.snappySpec(currentMotionEnabled))
                }
            }
        } catch (cancelled: CancellationException) {
            scope.launch {
                progress.animateTo(0f, VipiMotion.snappySpec(currentMotionEnabled))
            }
            throw cancelled
        }
    }

    val density = LocalDensity.current.density
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier =
            modifier.graphicsLayer {
                val transform =
                    computePredictiveBackTransform(
                        progress = progress.value,
                        swipeEdge = swipeEdge,
                        density = density,
                        rtl = rtl,
                        motionEnabled = motionEnabled,
                    )
                scaleX = transform.scale
                scaleY = transform.scale
                translationX = transform.translationX
            }
    ) {
        content()
    }
}
