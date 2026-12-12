package co.fallsoft.vipi.ui

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Unified Vipi motion tokens matching iOS physics and duration budgets, with deterministic
 * reduced-motion and power-saver fallbacks.
 */
internal object VipiMotion {
    const val SNAPPY_DAMPING = 0.86f
    const val SNAPPY_STIFFNESS = 685.4f
    const val SMOOTH_DAMPING = 0.90f
    const val SMOOTH_STIFFNESS = 341.5f
    const val GENTLE_DAMPING = 0.92f
    const val GENTLE_STIFFNESS = 203.9f
    const val BOUNCY_MICRO_DAMPING = 0.68f
    const val BOUNCY_MICRO_STIFFNESS = 503.6f
    const val EXIT_FAST_DAMPING = 1.00f
    const val EXIT_FAST_STIFFNESS = 1218.5f
    const val INK_CROSSFADE_MS = 200
    const val REDUCED_FADE_MS = 120

    val Snappy: SpringSpec<Float> =
        spring(dampingRatio = SNAPPY_DAMPING, stiffness = SNAPPY_STIFFNESS)
    val Smooth: SpringSpec<Float> =
        spring(dampingRatio = SMOOTH_DAMPING, stiffness = SMOOTH_STIFFNESS)
    val Gentle: SpringSpec<Float> =
        spring(dampingRatio = GENTLE_DAMPING, stiffness = GENTLE_STIFFNESS)
    val BouncyMicro: SpringSpec<Float> =
        spring(dampingRatio = BOUNCY_MICRO_DAMPING, stiffness = BOUNCY_MICRO_STIFFNESS)
    val ExitFast: SpringSpec<Float> =
        spring(dampingRatio = EXIT_FAST_DAMPING, stiffness = EXIT_FAST_STIFFNESS)
    val InkCrossfade: TweenSpec<Float> = tween(INK_CROSSFADE_MS, easing = FastOutSlowInEasing)
    val ReducedFade: TweenSpec<Float> = tween(REDUCED_FADE_MS, easing = LinearEasing)

    fun <T> snappySpec(
        motionEnabled: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> =
        if (motionEnabled) spring(SNAPPY_DAMPING, SNAPPY_STIFFNESS, visibilityThreshold) else snap()

    fun <T> smoothSpec(
        motionEnabled: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> =
        if (motionEnabled) spring(SMOOTH_DAMPING, SMOOTH_STIFFNESS, visibilityThreshold) else snap()

    fun <T> gentleSpec(
        motionEnabled: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> =
        if (motionEnabled) spring(GENTLE_DAMPING, GENTLE_STIFFNESS, visibilityThreshold) else snap()

    fun <T> bouncyMicroSpec(
        motionEnabled: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> =
        if (motionEnabled) spring(BOUNCY_MICRO_DAMPING, BOUNCY_MICRO_STIFFNESS, visibilityThreshold)
        else snap()

    fun <T> exitFastSpec(
        motionEnabled: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> =
        if (motionEnabled) spring(EXIT_FAST_DAMPING, EXIT_FAST_STIFFNESS, visibilityThreshold)
        else snap()

    fun <T> fadeSpec(motionEnabled: Boolean): FiniteAnimationSpec<T> =
        if (motionEnabled) tween(INK_CROSSFADE_MS, easing = FastOutSlowInEasing)
        else tween(REDUCED_FADE_MS, easing = LinearEasing)

    fun <T> inkCrossfadeSpec(motionEnabled: Boolean): FiniteAnimationSpec<T> =
        fadeSpec(motionEnabled)

    fun smoothIntOffset(motionEnabled: Boolean): FiniteAnimationSpec<IntOffset> =
        smoothSpec(motionEnabled, IntOffset.VisibilityThreshold)

    fun snappyIntOffset(motionEnabled: Boolean): FiniteAnimationSpec<IntOffset> =
        snappySpec(motionEnabled, IntOffset.VisibilityThreshold)

    fun exitFastIntOffset(motionEnabled: Boolean): FiniteAnimationSpec<IntOffset> =
        exitFastSpec(motionEnabled, IntOffset.VisibilityThreshold)

    fun bouncyMicroIntOffset(motionEnabled: Boolean): FiniteAnimationSpec<IntOffset> =
        bouncyMicroSpec(motionEnabled, IntOffset.VisibilityThreshold)

    fun smoothIntSize(motionEnabled: Boolean): FiniteAnimationSpec<IntSize> =
        smoothSpec(motionEnabled, IntSize.VisibilityThreshold)

    fun snappyIntSize(motionEnabled: Boolean): FiniteAnimationSpec<IntSize> =
        snappySpec(motionEnabled, IntSize.VisibilityThreshold)

    fun exitFastIntSize(motionEnabled: Boolean): FiniteAnimationSpec<IntSize> =
        exitFastSpec(motionEnabled, IntSize.VisibilityThreshold)

    fun snappyDp(motionEnabled: Boolean): FiniteAnimationSpec<Dp> =
        snappySpec(motionEnabled, Dp.VisibilityThreshold)

    fun gentleDp(motionEnabled: Boolean): FiniteAnimationSpec<Dp> =
        gentleSpec(motionEnabled, Dp.VisibilityThreshold)

    fun bannerEnter(motionEnabled: Boolean): EnterTransition =
        expandVertically(snappyIntSize(motionEnabled)) + fadeIn(fadeSpec(motionEnabled))

    fun bannerExit(motionEnabled: Boolean): ExitTransition =
        shrinkVertically(exitFastIntSize(motionEnabled)) + fadeOut(fadeSpec(motionEnabled))

    fun shouldAnimate(systemMotion: Boolean, powerSaveMode: Boolean): Boolean =
        systemMotion && !powerSaveMode
}

internal fun LazyItemScope.vipiAnimateItem(
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
): Modifier =
    with(this) {
        modifier.animateItem(
            fadeInSpec = VipiMotion.fadeSpec(motionEnabled),
            placementSpec = VipiMotion.smoothIntOffset(motionEnabled),
            fadeOutSpec = VipiMotion.fadeSpec(motionEnabled),
        )
    }

internal fun allowsSystemMotion(context: Context): Boolean {
    val scale = runCatching {
        Settings.Global.getString(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
            )
            ?.toFloatOrNull()
    }
        .getOrNull()
    return scale?.let { it > 0f } ?: ValueAnimator.areAnimatorsEnabled()
}

/**
 * Observes Android's animator duration scale and Power Saver state so every Vipi animation degrades
 * cleanly when system motion is disabled or battery saver is active.
 */
@Composable
internal fun rememberVipiMotionEnabled(): Boolean {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var powerSaver by remember(power) { mutableStateOf(power?.isPowerSaveMode == true) }
    var systemMotion by remember(context) { mutableStateOf(allowsSystemMotion(context)) }
    DisposableEffect(lifecycle, context, power) {
        val observer = LifecycleEventObserver { _, _ ->
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                powerSaver = power?.isPowerSaveMode == true
                systemMotion = allowsSystemMotion(context)
            }
        }
        val settingsObserver =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    systemMotion = allowsSystemMotion(context)
                }
            }
        val batteryObserver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    powerSaver = power?.isPowerSaveMode == true
                }
            }
        ContextCompat.registerReceiver(
            context,
            batteryObserver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        lifecycle.addObserver(observer)
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            settingsObserver,
        )
        onDispose {
            lifecycle.removeObserver(observer)
            runCatching { context.contentResolver.unregisterContentObserver(settingsObserver) }
            runCatching { context.unregisterReceiver(batteryObserver) }
        }
    }
    return VipiMotion.shouldAnimate(systemMotion, powerSaver)
}
