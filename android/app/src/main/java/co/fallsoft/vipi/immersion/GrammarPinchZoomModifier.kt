package co.fallsoft.vipi.immersion

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Non-hijacking 2-finger pinch-to-zoom modifier for Grammar Lab (`0× ↔ 1× ↔ 2×`).
 *
 * Strictly checks `pressedCount >= 2` before consuming any pointer events so single-finger scroll,
 * swipe-to-reply, tap-to-speak, tap-to-react chip, and general long-press reveal remain 100%
 * untouched. Once two fingers are down, consumes all changes immediately (preventing 400ms
 * long-press leakage) and drains remaining pointers cleanly after staggered finger lift. Uses
 * synchronous `mutableFloatStateOf` for 120Hz GPU preview updates with a single tracked settle job.
 */
internal fun Modifier.grammarPinchZoom(
    currentLevel: Int,
    enabled: Boolean,
    accessibilityLabel: String,
    onZoomLevelChange: (Int) -> Unit,
    onMultiTouchActiveChanged: ((Boolean) -> Unit)? = null,
): Modifier = composed {
    if (!enabled) return@composed this
    val motionEnabled = rememberVipiMotionEnabled()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var previewScale by remember { mutableFloatStateOf(1.0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val latestLevel by rememberUpdatedState(currentLevel)
    val latestOnChange by rememberUpdatedState(onZoomLevelChange)
    val latestMotion by rememberUpdatedState(motionEnabled)
    val latestOnMultiTouch by rememberUpdatedState(onMultiTouchActiveChanged)

    DisposableEffect(Unit) {
        onDispose {
            settleJob?.cancel()
            settleJob = null
            previewScale = 1.0f
            latestOnMultiTouch?.invoke(false)
        }
    }

    this.graphicsLayer {
            scaleX = previewScale
            scaleY = previewScale
        }
        .semantics {
            customActions =
                listOf(
                    CustomAccessibilityAction(accessibilityLabel) {
                        val next =
                            when (latestLevel) {
                                GrammarZoomLevel.RESTING.value -> GrammarZoomLevel.INLINE.value
                                GrammarZoomLevel.INLINE.value -> GrammarZoomLevel.FULL.value
                                else -> GrammarZoomLevel.INLINE.value
                            }
                        latestOnChange(next)
                        true
                    }
                )
        }
        .pointerInput(enabled) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val startLevel = latestLevel
                var multiTouchReported = false
                try {
                    trackTwoFingerPinch(
                        startLevel = startLevel,
                        motionEnabled = { latestMotion },
                        onMultiTouchStarted = {
                            if (!multiTouchReported) {
                                multiTouchReported = true
                                latestOnMultiTouch?.invoke(true)
                            }
                        },
                        onPreviewScale = { target ->
                            settleJob?.cancel()
                            settleJob = null
                            previewScale = target
                        },
                        onTransition = { nextLevel ->
                            VipiHaptics.selectionTick(view)
                            latestOnChange(nextLevel)
                        },
                    )
                } finally {
                    if (multiTouchReported) {
                        latestOnMultiTouch?.invoke(false)
                    }
                    settleJob?.cancel()
                    settleJob =
                        launchSettlePinchPreview(
                            scope = scope,
                            currentScale = previewScale,
                            motionEnabled = latestMotion,
                            onScaleUpdate = { previewScale = it },
                        )
                }
            }
        }
}

internal suspend fun AwaitPointerEventScope.trackTwoFingerPinch(
    startLevel: Int,
    motionEnabled: () -> Boolean,
    onMultiTouchStarted: () -> Unit = {},
    onPreviewScale: (Float) -> Unit,
    onTransition: (Int) -> Unit,
) {
    var activeLevel = startLevel
    var cumulativeScale = 1.0f
    var multiTouchSeen = false
    var pinchActive = false
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val pressedCount = event.changes.count { it.pressed }
        if (pressedCount == 0) {
            if (multiTouchSeen) {
                event.changes.forEach { it.consume() }
            }
            break
        }
        if (!GrammarPinchZoomPolicy.shouldEvaluatePinch(pressedCount)) {
            if (GrammarPinchZoomPolicy.shouldDrainRemainingPointers(multiTouchSeen, pressedCount)) {
                event.changes.forEach { it.consume() }
            }
            continue
        }
        if (!multiTouchSeen) {
            multiTouchSeen = true
            onMultiTouchStarted()
        }
        // Consume immediately once >= 2 fingers touch down so resting 2 fingers can never leak
        // into detectTapGestures.onLongPress even before crossing MIN_SCALE_DELTA.
        event.changes.forEach { if (it.pressed) it.consume() }
        val zoomFactor = event.calculateZoom()
        if (!zoomFactor.isFinite() || zoomFactor <= 0f) continue
        cumulativeScale *= zoomFactor
        if (!pinchActive && abs(cumulativeScale - 1.0f) >= GrammarPinchZoomPolicy.MIN_SCALE_DELTA) {
            pinchActive = true
        }
        if (!pinchActive) continue
        onPreviewScale(
            GrammarPinchZoomPolicy.previewScale(
                scale = cumulativeScale,
                currentLevel = activeLevel,
                motionEnabled = motionEnabled(),
            )
        )
        val nextLevel =
            GrammarPinchZoomPolicy.evaluateTransition(
                startLevel = startLevel,
                currentLevel = activeLevel,
                scale = cumulativeScale,
                isAvailable = true,
            )
        if (nextLevel != null) {
            activeLevel = nextLevel
            onTransition(nextLevel)
        }
    }
}

internal fun launchSettlePinchPreview(
    scope: CoroutineScope,
    currentScale: Float,
    motionEnabled: Boolean,
    onScaleUpdate: (Float) -> Unit,
): Job? {
    if (currentScale == 1.0f) return null
    if (!motionEnabled) {
        onScaleUpdate(1.0f)
        return null
    }
    return scope.launch {
        try {
            animate(
                initialValue = currentScale,
                targetValue = 1.0f,
                animationSpec = VipiMotion.snappySpec(true),
            ) { value, _ ->
                onScaleUpdate(value)
            }
            onScaleUpdate(1.0f)
        } catch (cancelled: CancellationException) {
            throw cancelled
        }
    }
}
