package co.fallsoft.vipi.immersion

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.TranscriptActions
import co.fallsoft.vipi.chat.transcriptSwipes
import co.fallsoft.vipi.quota.ImmersionInteractionEvent
import co.fallsoft.vipi.ui.VipiHaptics

/**
 * One state for the whole conversation content. Native inputs/navigation sit outside this gesture
 * surface; moving/scrolling cancels the held reveal.
 */
internal class FullMessageGestures {
    val actions = TranscriptActions()
    var mode by mutableStateOf(ImmersionMode.NEW_WORD)
    var onExemptGesture: ((ImmersionInteractionEvent) -> Unit)? = null
    var reveals by mutableIntStateOf(0)
        private set

    fun showOriginal(byTouch: Boolean) {
        if (!meaning && hasVisibleTranslation) {
            reveals++
            onExemptGesture?.invoke(ImmersionInteractionEvent.HOLD_TO_REVEAL_NATIVE)
        }
        if (byTouch) held = true else accessibilityMeaning = true
    }

    var held by mutableStateOf(false)
    var accessibilityMeaning by mutableStateOf(false)
    var nativeScript by mutableStateOf(false)
    var pressedMessageId by mutableStateOf<String?>(null)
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
        if (pressedMessageId == id) pressedMessageId = null
    }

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
        if (position == null) {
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
        val quote = quotes.values.lastOrNull { it.bounds.contains(position) }
        if (quote != null) {
            quote.jump?.invoke()
            return
        }
        messages.entries
            .lastOrNull { (id, hit) -> (bubbleBounds[id] ?: hit.bounds).contains(position) }
            ?.value
            ?.play
            ?.invoke(position)
    }

    fun performDoubleTap(position: Offset): Boolean {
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
    val view = LocalView.current
    val reveal = stringResource(R.string.full_translation_meaning)
    val practice =
        stringResource(
            if (state.mode == ImmersionMode.FULL_MESSAGES) R.string.full_message_show_translation
            else R.string.full_translation_practice
        )
    val script = stringResource(R.string.full_translation_script)
    val reading = stringResource(R.string.full_translation_reading)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    DisposableEffect(state) {
        onDispose {
            state.actions.cornerArmingId = null
            state.endPress()
            state.held = false
        }
    }
    return transcriptSwipes(state.actions)
        .onGloballyPositioned { coordinates = it }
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
                        state.held = false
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
        .pointerInput(state, rtl, state.canSwitchScript, state.canToggleLanguage) {
            val doubleTapEnabled = state.canSwitchScript || state.canToggleLanguage
            detectTapGestures(
                onPress = { point ->
                    val windowPoint = coordinates?.takeIf { it.isAttached }?.localToWindow(point)
                    val cornerHit =
                        if (state.actions.overlay == null) {
                            windowPoint?.let { state.actions.hitReactionCornerAt(it, rtl, density) }
                        } else null
                    state.actions.cornerArmingId = cornerHit?.id
                    state.beginPress(windowPoint)
                    try {
                        tryAwaitRelease()
                    } finally {
                        state.actions.cornerArmingId = null
                        state.endPress()
                        state.held = false
                    }
                },
                onLongPress = { point ->
                    val windowPoint = coordinates?.takeIf { it.isAttached }?.localToWindow(point)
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
                        if (!wasMeaning && state.meaning) {
                            VipiHaptics.immersionRevealHold(view)
                        }
                        if (state.actions.overlay != null) {
                            state.actions.overlay = null
                        }
                    }
                },
                onDoubleTap =
                    if (doubleTapEnabled) {
                        { point ->
                            val windowPoint =
                                coordinates?.takeIf { it.isAttached }?.localToWindow(point)
                            val switched =
                                if (windowPoint != null) state.performDoubleTap(windowPoint)
                                else if (state.canSwitchScript) {
                                    state.toggleScript()
                                    true
                                } else false
                            if (switched) VipiHaptics.scriptSwitchDoubleTap(view)
                        }
                    } else null,
                // detectTapGestures delays this until the double-tap window only
                // when double-tap script or language switching is active.
                onTap = { point ->
                    if (state.actions.overlay != null) {
                        state.actions.overlay = null
                    }
                    coordinates
                        ?.takeIf { it.isAttached }
                        ?.let { state.tap(it.localToWindow(point)) }
                },
            )
        }
}
