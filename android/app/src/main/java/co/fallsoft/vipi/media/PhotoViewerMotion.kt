package co.fallsoft.vipi.media

import android.animation.ValueAnimator
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs

internal const val PHOTO_DISMISS_THRESHOLD_DP = 110f
internal const val PHOTO_DRAG_MIN_SCALE = 0.88f
internal const val PHOTO_DRAG_MIN_SCRIM_ALPHA = 0.28f

/**
 * Parameterized animation specs shared across `media/` composables so `chat/` callers can supply
 * `VipiMotion` tokens while preserving acyclic `media` subsystem dependencies.
 */
@Immutable
internal data class MediaMotionSpecs(
    val snappyFloat: FiniteAnimationSpec<Float> = spring(0.86f, 685.4f),
    val smoothFloat: FiniteAnimationSpec<Float> = spring(0.90f, 341.5f),
    val smoothOffset: FiniteAnimationSpec<Offset> =
        spring(0.90f, 341.5f, Offset.VisibilityThreshold),
    val gentleFloat: FiniteAnimationSpec<Float> = spring(0.92f, 203.9f),
    val exitFastFloat: FiniteAnimationSpec<Float> = spring(1.00f, 1218.5f),
    val inkCrossfadeFloat: FiniteAnimationSpec<Float> = tween(200, easing = FastOutSlowInEasing),
    val reducedFadeFloat: FiniteAnimationSpec<Float> = tween(120, easing = LinearEasing),
    val inkCrossfadeColor: FiniteAnimationSpec<Color> = tween(200, easing = FastOutSlowInEasing),
    val reducedFadeColor: FiniteAnimationSpec<Color> = tween(120, easing = LinearEasing),
) {
    fun resolveSnappy(motionEnabled: Boolean): FiniteAnimationSpec<Float> =
        if (motionEnabled) snappyFloat else snap()

    fun resolveSmoothFloat(motionEnabled: Boolean): FiniteAnimationSpec<Float> =
        if (motionEnabled) smoothFloat else snap()

    fun resolveSmoothOffset(motionEnabled: Boolean): FiniteAnimationSpec<Offset> =
        if (motionEnabled) smoothOffset else snap()

    fun resolveGentle(motionEnabled: Boolean): FiniteAnimationSpec<Float> =
        if (motionEnabled) gentleFloat else snap()

    fun resolveExitFast(motionEnabled: Boolean): FiniteAnimationSpec<Float> =
        if (motionEnabled) exitFastFloat else snap()

    fun resolveFade(motionEnabled: Boolean): FiniteAnimationSpec<Float> =
        if (motionEnabled) inkCrossfadeFloat else reducedFadeFloat

    fun resolveFadeColor(motionEnabled: Boolean): FiniteAnimationSpec<Color> =
        if (motionEnabled) inkCrossfadeColor else reducedFadeColor
}

internal fun defaultMediaMotionEnabled(): Boolean = ValueAnimator.areAnimatorsEnabled()

internal data class PhotoHeroTransform(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val alpha: Float,
)

internal fun dismissDragFraction(dragYPx: Float, thresholdPx: Float): Float {
    if (thresholdPx <= 0f) return 0f
    return (abs(dragYPx) / thresholdPx).coerceIn(0f, 1f)
}

internal fun shouldDismissPhotoDrag(dragYPx: Float, thresholdPx: Float): Boolean =
    thresholdPx > 0f && abs(dragYPx) >= thresholdPx

internal fun photoDragScale(dragYPx: Float, thresholdPx: Float): Float {
    val fraction = dismissDragFraction(dragYPx, thresholdPx)
    return 1f + (PHOTO_DRAG_MIN_SCALE - 1f) * fraction
}

internal fun photoDragScrimAlpha(dragYPx: Float, thresholdPx: Float): Float {
    val fraction = dismissDragFraction(dragYPx, thresholdPx)
    return (1f - (1f - PHOTO_DRAG_MIN_SCRIM_ALPHA) * fraction).coerceIn(
        PHOTO_DRAG_MIN_SCRIM_ALPHA,
        1f,
    )
}

internal fun computePhotoHeroStart(
    sourceBounds: Rect?,
    containerSize: IntSize,
    imageWidth: Int,
    imageHeight: Int,
    motionEnabled: Boolean,
): PhotoHeroTransform {
    if (!motionEnabled) {
        return PhotoHeroTransform(scale = 1f, translationX = 0f, translationY = 0f, alpha = 0f)
    }
    if (
        containerSize.width <= 0 ||
            containerSize.height <= 0 ||
            sourceBounds == null ||
            sourceBounds.width <= 0f ||
            sourceBounds.height <= 0f
    ) {
        return PhotoHeroTransform(scale = 0.92f, translationX = 0f, translationY = 0f, alpha = 0f)
    }
    val cw = containerSize.width.toFloat()
    val ch = containerSize.height.toFloat()
    val w = if (imageWidth > 0) imageWidth.toFloat() else sourceBounds.width
    val h = if (imageHeight > 0) imageHeight.toFloat() else sourceBounds.height
    val containerRatio = cw / ch
    val imageRatio = (w / h).coerceAtLeast(0.01f)
    val fitW = if (imageRatio > containerRatio) cw else ch * imageRatio
    val fitH = if (imageRatio > containerRatio) cw / imageRatio else ch
    val initialScale =
        maxOf(
                sourceBounds.width / fitW.coerceAtLeast(1f),
                sourceBounds.height / fitH.coerceAtLeast(1f),
            )
            .coerceIn(0.18f, 1f)
    return PhotoHeroTransform(
        scale = initialScale,
        translationX = sourceBounds.center.x - cw / 2f,
        translationY = sourceBounds.center.y - ch / 2f,
        alpha = 0f,
    )
}

internal fun interpolatePhotoHero(
    start: PhotoHeroTransform,
    progress: Float,
    alphaProgress: Float = progress,
): PhotoHeroTransform =
    PhotoHeroTransform(
        scale = (start.scale + (1f - start.scale) * progress).coerceAtLeast(0.1f),
        translationX = start.translationX * (1f - progress),
        translationY = start.translationY * (1f - progress),
        alpha = (start.alpha + (1f - start.alpha) * alphaProgress).coerceIn(0f, 1f),
    )

internal val DefaultSnappyFloatSpec: SpringSpec<Float> = spring(0.86f, 685.4f)
