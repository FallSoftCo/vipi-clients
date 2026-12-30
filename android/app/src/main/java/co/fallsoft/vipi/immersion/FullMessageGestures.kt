package co.fallsoft.vipi.immersion

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.TranscriptActions
import co.fallsoft.vipi.chat.transcriptSwipes
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.quota.ImmersionInteractionEvent
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One state for the whole conversation content. Native inputs/navigation sit outside this gesture
 * surface; moving/scrolling cancels the held reveal.
 */
internal class FullMessageGestures {
    val actions = TranscriptActions()
    var mode by mutableStateOf(ImmersionMode.NEW_WORD)
    var onExemptGesture: ((ImmersionInteractionEvent) -> Unit)? = null
    var onTapToHearLearned: (() -> Unit)? = null
    var onForeignTap: (() -> Unit)? = null
    var onHoldToRevealStarted: (() -> Unit)? = null
    var onHoldToRevealEnded: (() -> Unit)? = null
    var onPinchForGrammarLearned: (() -> Unit)? = null
    private var revealingHoldActive = false
    var reveals by mutableIntStateOf(0)
        private set

    fun showOriginal(byTouch: Boolean) {
        if (!meaning && hasVisibleTranslation) {
            reveals++
            onExemptGesture?.invoke(ImmersionInteractionEvent.HOLD_TO_REVEAL_NATIVE)
            if (byTouch && !revealingHoldActive) {
                revealingHoldActive = true
                onHoldToRevealStarted?.invoke()
            }
        }
        if (byTouch) held = true else accessibilityMeaning = true
    }

    internal fun endTouchHold() {
        held = false
        if (revealingHoldActive) {
            revealingHoldActive = false
            onHoldToRevealEnded?.invoke()
        }
    }

    var held by mutableStateOf(false)
    var accessibilityMeaning by mutableStateOf(false)
    var nativeScript by mutableStateOf(false)
    var pressedMessageId by mutableStateOf<String?>(null)
    var multiTouchActive by mutableStateOf(false)
    val meaning: Boolean
        get() = held || accessibilityMeaning

    private val translated = mutableStateMapOf<String, Boolean>()
    private val onscreen = mutableStateMapOf<String, Boolean>()
    val hasVisibleTranslation
        get() = translated.keys.any { onscreen[it] == true }

    fun translated(id: String, available: Boolean) {
        if (available) translated[id] = true else translated.remove(id)
    }

    fun visible(id: String, available: Boolean) {
        if (available) onscreen[id] = true else onscreen.remove(id)
    }

    private data class Hit(val bounds: Rect, val play: (Offset) -> Unit)

    private data class QuoteHit(val bounds: Rect, val jump: (() -> Unit)?)

    private val messages = mutableMapOf<String, Hit>()
    private val bubbleBounds = mutableMapOf<String, Rect>()
    private val quotes = mutableMapOf<String, QuoteHit>()
    private val inlineGrammarBounds = mutableMapOf<String, Rect>()
    private val alternateReadings = mutableStateMapOf<String, Boolean>()
    private val languageToggles = mutableStateMapOf<String, () -> Unit>()
    val canSwitchScript: Boolean
        get() = alternateReadings.values.any { it }

    val canToggleLanguage: Boolean
        get() = languageToggles.isNotEmpty()

    fun register(id: String, bounds: Rect, play: () -> Unit) {
        messages[id] = Hit(bounds) { _ -> play() }
    }

    fun registerAt(id: String, bounds: Rect, playAt: (Offset) -> Unit) {
        messages[id] = Hit(bounds, playAt)
    }

    fun registerBubble(id: String, bounds: Rect) {
        bubbleBounds[id] = bounds
    }

    fun removeBubble(id: String) {
        bubbleBounds.remove(id)
        quotes.remove(id)
        inlineGrammarBounds.remove(id)
        if (pressedMessageId == id) pressedMessageId = null
    }

    fun registerInlineGrammarBounds(id: String, bounds: Rect?) {
        if (bounds == null || bounds.width <= 0f || bounds.height <= 0f) {
            inlineGrammarBounds.remove(id)
        } else {
            inlineGrammarBounds[id] = bounds
        }
    }

    fun isInsideInlineGrammar(windowPoint: Offset): Boolean =
        inlineGrammarBounds.values.any { it.contains(windowPoint) }

    fun isInteractiveChildAt(windowPoint: Offset): Boolean =
        isInsideInlineGrammar(windowPoint) || actions.isInsideInteractiveCornerBadge(windowPoint)

    fun registerQuote(id: String, bounds: Rect, jump: (() -> Unit)? = null) {
        quotes[id] = QuoteHit(bounds, jump)
    }

    fun readingAvailable(id: String, available: Boolean) {
        if (alternateReadings[id] != available) alternateReadings[id] = available
    }

    fun languageToggle(id: String, toggle: (() -> Unit)?) {
        if (toggle == null) {
            languageToggles.remove(id)
        } else {
            languageToggles[id] = toggle
        }
    }

    fun remove(id: String) {
        messages.remove(id)
        alternateReadings.remove(id)
        languageToggles.remove(id)
        translated.remove(id)
        onscreen.remove(id)
        if (pressedMessageId == id) pressedMessageId = null
    }

    fun beginPress(position: Offset?) {
        if (position == null || multiTouchActive || isInteractiveChildAt(position)) {
            pressedMessageId = null
            return
        }
        if (quotes.values.any { it.bounds.contains(position) }) {
            pressedMessageId = null
            return
        }
        pressedMessageId =
            messages.entries
                .lastOrNull { (id, hit) -> (bubbleBounds[id] ?: hit.bounds).contains(position) }
                ?.key
    }

    fun endPress() {
        pressedMessageId = null
    }

    fun tap(position: Offset) {
        if (multiTouchActive || isInteractiveChildAt(position)) return
        val quote = quotes.values.lastOrNull { it.bounds.contains(position) }
        if (quote != null) {
            quote.jump?.invoke()
            return
        }
        val entry =
            messages.entries.lastOrNull { (id, hit) ->
                (bubbleBounds[id] ?: hit.bounds).contains(position)
            } ?: return
        if (translated[entry.key] == true) onForeignTap?.invoke()
        entry.value.play.invoke(position)
    }

    fun performDoubleTap(position: Offset): Boolean {
        if (multiTouchActive || isInteractiveChildAt(position)) return false
        val id =
            messages.entries
                .lastOrNull { (entryID, hit) ->
                    (bubbleBounds[entryID] ?: hit.bounds).contains(position)
                }
                ?.key ?: bubbleBounds.entries.lastOrNull { it.value.contains(position) }?.key
        if (id != null) {
            if (alternateReadings[id] == true) {
                toggleScript()
                return true
            }
            languageToggles[id]?.let {
                it()
                return true
            }
        }
        if (canSwitchScript) {
            toggleScript()
            return true
        }
        return false
    }

    fun doubleTap(position: Offset) {
        performDoubleTap(position)
    }

    fun toggleScript() {
        if (canSwitchScript) {
            nativeScript = !nativeScript
            onExemptGesture?.invoke(ImmersionInteractionEvent.SCRIPT_ROMANIZATION_TOGGLE)
        }
    }
}

@Composable
internal fun Modifier.registerBubblePlayback(gestures: FullMessageGestures, id: String): Modifier {
    DisposableEffect(gestures, id) { onDispose { gestures.removeBubble(id) } }
    return onGloballyPositioned { gestures.registerBubble(id, it.boundsInWindow()) }
}

@Composable
internal fun Modifier.fullMessageGestures(state: FullMessageGestures): Modifier {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val reveal = stringResource(R.string.full_translation_meaning)
    val practice =
        stringResource(
            if (state.mode == ImmersionMode.FULL_MESSAGES) R.string.full_message_show_translation
            else R.string.full_translation_practice
        )
    val script = stringResource(R.string.full_translation_script)
    val reading = stringResource(R.string.full_translation_reading)
    DisposableEffect(state) {
        onDispose {
            state.multiTouchActive = false
            state.actions.cornerArmingId = null
            state.endPress()
            state.endTouchHold()
        }
    }
    return transcriptSwipes(state.actions)
        .onGloballyPositioned { coordinates = it }
        .containerGrammarPinch(state = state, coordinatesProvider = { coordinates })
        .semantics {
            customActions = buildList {
                add(
                    CustomAccessibilityAction(reveal) {
                        state.showOriginal(byTouch = false)
                        true
                    }
                )
                add(
                    CustomAccessibilityAction(practice) {
                        state.accessibilityMeaning = false
                        state.endTouchHold()
                        true
                    }
                )
                if (state.canSwitchScript)
                    add(
                        CustomAccessibilityAction(if (state.nativeScript) reading else script) {
                            state.toggleScript()
                            true
                        }
                    )
            }
        }
        .transcriptTapGestures(state = state, coordinatesProvider = { coordinates })
}

@Composable
private fun Modifier.containerGrammarPinch(
    state: FullMessageGestures,
    coordinatesProvider: () -> LayoutCoordinates?,
): Modifier {
    val view = LocalView.current
    val density = LocalDensity.current
    val motionEnabled = rememberVipiMotionEnabled()
    val scope = rememberCoroutineScope()
    var pinchSettleJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(state) {
        onDispose {
            pinchSettleJob?.cancel()
            pinchSettleJob = null
            state.actions.pinchPreviewMessageId = null
            state.actions.pinchPreviewScale = 1.0f
        }
    }
    return this.pointerInput(state, density, motionEnabled) {
        val rowSlopPx = with(density) { 28.dp.toPx() }
        awaitEachGesture {
            val firstDown =
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val firstDownWindow =
                coordinatesProvider()?.takeIf { it.isAttached }?.localToWindow(firstDown.position)
            trackContainerPinchGesture(
                state = state,
                coordinatesProvider = coordinatesProvider,
                firstDownWindow = firstDownWindow,
                rowSlopPx = rowSlopPx,
                motionEnabled = motionEnabled,
                onCancelSettle = {
                    pinchSettleJob?.cancel()
                    pinchSettleJob = null
                },
                onTransitionHaptic = { VipiHaptics.selectionTick(view) },
                onSettle = { currentScale ->
                    pinchSettleJob?.cancel()
                    pinchSettleJob =
                        launchSettlePinchPreview(
                            scope = scope,
                            currentScale = currentScale,
                            motionEnabled = motionEnabled,
                            onScaleUpdate = { value ->
                                state.actions.pinchPreviewScale = value
                                if (value == 1.0f) state.actions.pinchPreviewMessageId = null
                            },
                        )
                },
            )
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope
    .trackContainerPinchGesture(
    state: FullMessageGestures,
    coordinatesProvider: () -> LayoutCoordinates?,
    firstDownWindow: Offset?,
    rowSlopPx: Float,
    motionEnabled: Boolean,
    onCancelSettle: () -> Unit,
    onTransitionHaptic: () -> Unit,
    onSettle: (Float) -> Unit,
) {
    var targetId: String? = null
    var startLevel = 0
    var activeLevel = 0
    var cumulativeScale = 1.0f
    var multiTouchSeen = false
    var pinchActive = false
    try {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            val pressedCount = pressed.size
            if (pressedCount == 0) {
                if (multiTouchSeen) event.changes.forEach { it.consume() }
                break
            }
            if (!GrammarPinchZoomPolicy.shouldEvaluatePinch(pressedCount)) {
                if (
                    GrammarPinchZoomPolicy.shouldDrainRemainingPointers(
                        multiTouchSeen,
                        pressedCount,
                    )
                ) {
                    event.changes.forEach { it.consume() }
                }
                continue
            }
            if (!multiTouchSeen) {
                multiTouchSeen = true
                state.multiTouchActive = true
                state.actions.cornerArmingId = null
                state.endPress()
                state.endTouchHold()
                val avgLocal =
                    pressed.fold(Offset.Zero) { acc, c -> acc + c.position } /
                        pressedCount.toFloat()
                val windowCentroid =
                    coordinatesProvider()?.takeIf { it.isAttached }?.localToWindow(avgLocal)
                targetId = windowCentroid?.let {
                    state.actions.resolveGrammarPinchTargetId(it, firstDownWindow, rowSlopPx)
                }
                if (targetId != null) {
                    startLevel =
                        if (state.actions.inlineGrammarMessageId == targetId) {
                            GrammarZoomLevel.INLINE.value
                        } else GrammarZoomLevel.RESTING.value
                    activeLevel = startLevel
                }
            }
            event.changes.forEach { if (it.pressed) it.consume() }
            val resolvedId = targetId ?: continue
            val zoomFactor = event.calculateZoom()
            if (!zoomFactor.isFinite() || zoomFactor <= 0f) continue
            cumulativeScale *= zoomFactor
            if (
                !pinchActive &&
                    abs(cumulativeScale - 1.0f) >= GrammarPinchZoomPolicy.MIN_SCALE_DELTA
            ) {
                pinchActive = true
            }
            if (!pinchActive) continue
            onCancelSettle()
            state.actions.pinchPreviewMessageId = resolvedId
            state.actions.pinchPreviewScale =
                GrammarPinchZoomPolicy.previewScale(cumulativeScale, activeLevel, motionEnabled)
            val nextLevel =
                GrammarPinchZoomPolicy.evaluateTransition(
                    startLevel = startLevel,
                    currentLevel = activeLevel,
                    scale = cumulativeScale,
                    isAvailable = true,
                )
            if (nextLevel != null) {
                activeLevel = nextLevel
                onTransitionHaptic()
                applyGrammarZoomLevel(state, resolvedId, nextLevel)
            }
        }
    } finally {
        if (multiTouchSeen) state.multiTouchActive = false
        val currentScale = state.actions.pinchPreviewScale
        if (currentScale != 1.0f) onSettle(currentScale)
    }
}

private fun applyGrammarZoomLevel(state: FullMessageGestures, messageId: String, level: Int) {
    val actions = state.actions
    when (level) {
        GrammarZoomLevel.RESTING.value -> actions.collapseInlineGrammar(messageId)
        GrammarZoomLevel.INLINE.value -> {
            actions.openInlineGrammar(messageId)
            state.onPinchForGrammarLearned?.invoke()
        }
        GrammarZoomLevel.FULL.value -> {
            actions.promoteToFullGrammar(messageId)
            state.onPinchForGrammarLearned?.invoke()
        }
    }
}

@Composable
private fun Modifier.transcriptTapGestures(
    state: FullMessageGestures,
    coordinatesProvider: () -> LayoutCoordinates?,
): Modifier {
    val view = LocalView.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var pendingDoubleTap by remember(state) { mutableStateOf<Job?>(null) }
    return this.pointerInput(state, rtl, state.canSwitchScript, state.canToggleLanguage) {
        val doubleTapEnabled = state.canSwitchScript || state.canToggleLanguage
        detectTapGestures(
            onPress = { point ->
                val windowPoint =
                    coordinatesProvider()?.takeIf { it.isAttached }?.localToWindow(point)
                val blocked =
                    state.multiTouchActive ||
                        (windowPoint != null && state.isInteractiveChildAt(windowPoint))
                val cornerHit =
                    if (!blocked && state.actions.overlay == null) {
                        windowPoint?.let { state.actions.hitReactionCornerAt(it, rtl, density) }
                    } else null
                state.actions.cornerArmingId = cornerHit?.id
                if (!blocked) state.beginPress(windowPoint) else state.endPress()
                try {
                    tryAwaitRelease()
                } finally {
                    state.actions.cornerArmingId = null
                    state.endPress()
                    state.endTouchHold()
                }
            },
            onLongPress = { point ->
                if (state.multiTouchActive) return@detectTapGestures
                val windowPoint =
                    coordinatesProvider()?.takeIf { it.isAttached }?.localToWindow(point)
                if (windowPoint != null && state.isInteractiveChildAt(windowPoint)) {
                    return@detectTapGestures
                }
                val hit = windowPoint?.let {
                    state.actions.hitReactionCornerAt(it, rtl, density)
                }
                if (hit != null) {
                    state.actions.cornerArmingId = null
                    VipiHaptics.reactionMenuOpen(view)
                    hit.actions()
                } else {
                    val wasMeaning = state.meaning
                    state.showOriginal(byTouch = true)
                    if (!wasMeaning && state.meaning) VipiHaptics.immersionRevealHold(view)
                    if (state.actions.overlay != null) state.actions.overlay = null
                }
            },
            onDoubleTap =
                if (doubleTapEnabled) {
                    { point ->
                        val windowPoint =
                            coordinatesProvider()?.takeIf { it.isAttached }?.localToWindow(point)
                        if (
                            state.multiTouchActive ||
                                (windowPoint != null && state.isInteractiveChildAt(windowPoint))
                        ) {
                            return@detectTapGestures
                        }
                        // Wait the marginal triple-tap window so triple-tapping never flickers
                        // script.
                        pendingDoubleTap?.cancel()
                        pendingDoubleTap = scope.launch {
                            delay(ViewportSpeechMatcherCore.TRIPLE_TAP_WINDOW_MS)
                            if (ViewportVoiceMirrorController.isActive()) return@launch
                            val switched =
                                if (windowPoint != null) state.performDoubleTap(windowPoint)
                                else if (state.canSwitchScript) {
                                    state.toggleScript()
                                    true
                                } else false
                            if (switched) VipiHaptics.scriptSwitchDoubleTap(view)
                        }
                    }
                } else null,
            onTap = { point ->
                pendingDoubleTap?.cancel()
                pendingDoubleTap = null
                if (state.multiTouchActive) return@detectTapGestures
                val windowPoint =
                    coordinatesProvider()?.takeIf { it.isAttached }?.localToWindow(point)
                if (windowPoint != null && state.isInteractiveChildAt(windowPoint)) {
                    return@detectTapGestures
                }
                if (state.actions.overlay != null) state.actions.overlay = null
                windowPoint?.let { state.tap(it) }
            },
        )
    }
}
