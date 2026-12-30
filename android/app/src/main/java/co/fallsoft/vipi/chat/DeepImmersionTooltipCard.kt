package co.fallsoft.vipi.chat

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import kotlinx.coroutines.delay

/**
 * Persisted dismissal flag for the contextual header `"Switch to shallow"` tooltip. Stored in the
 * `"preferences"` file and cleared during local account erasure.
 */
internal object DeepImmersionTooltipStore {
    const val PREFS_NAME = "preferences"
    const val KEY_DISMISSED = "deep-immersion-tooltip-v1-dismissed"

    var dismissRevision by mutableIntStateOf(0)
        private set

    fun isDismissed(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DISMISSED, false)

    fun markDismissed(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DISMISSED, true)
            .apply()
        dismissRevision++
    }

    fun clear(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_DISMISSED)
            .apply()
        dismissRevision++
    }
}

/**
 * Behavioral stuck-detection state machine for the header `"Switch to shallow"` tooltip.
 *
 * Never triggers eagerly on chat open. Surfaces strictly when the user appears stuck in Deep
 * Immersion:
 * - An incoming foreign message has been visible for at least [STUCK_LINGER_MS] with zero
 *   interaction (no reveal, no tap-to-hear, no reply), OR
 * - The user makes [HESITANT_TAPS_THRESHOLD]+ taps on foreign text without revealing translation.
 *
 * Immediately suppresses on long-press reveal, reply, mode switch, or dismissal.
 */
@Stable
internal class DeepImmersionStuckTracker(
    private val lingerMs: Long = STUCK_LINGER_MS,
    private val hesitantTapThreshold: Int = HESITANT_TAPS_THRESHOLD,
) {
    private var foreignVisibleSinceMs: Long? = null
    private var foreignTapCount: Int = 0
    private var revealed: Boolean = false
    private var replied: Boolean = false
    private var dismissedThisSession: Boolean = false
    var revision by mutableIntStateOf(0)
        private set

    fun syncObservation(eligible: Boolean, nowMs: Long) {
        if (!eligible) {
            if (foreignVisibleSinceMs != null) {
                foreignVisibleSinceMs = null
                revision++
            }
            return
        }
        if (foreignVisibleSinceMs == null) {
            foreignVisibleSinceMs = nowMs
            revision++
        }
    }

    fun recordForeignTap() {
        foreignTapCount++
        revision++
    }

    fun recordLongPressReveal() {
        if (!revealed) {
            revealed = true
            revision++
        }
    }

    fun recordReplySent() {
        if (!replied) {
            replied = true
            revision++
        }
    }

    fun recordDismissed() {
        if (!dismissedThisSession) {
            dismissedThisSession = true
            revision++
        }
    }

    fun remainingLingerMs(eligible: Boolean, nowMs: Long): Long? {
        if (!eligible || revealed || replied || dismissedThisSession || foreignTapCount != 0) {
            return null
        }
        val started = foreignVisibleSinceMs ?: return lingerMs
        return (lingerMs - (nowMs - started)).coerceAtLeast(0L)
    }

    fun shouldShow(
        deepModeActive: Boolean,
        dismissed: Boolean,
        blocked: Boolean,
        isMessageRequest: Boolean,
        compact: Boolean,
        hasImmersionModeAction: Boolean,
        hasVisibleForeignMessage: Boolean,
        nowMs: Long,
    ): Boolean {
        if (
            !deepModeActive ||
                dismissed ||
                dismissedThisSession ||
                revealed ||
                replied ||
                blocked ||
                isMessageRequest ||
                compact ||
                !hasImmersionModeAction ||
                !hasVisibleForeignMessage
        ) {
            return false
        }
        val hesitantTaps = foreignTapCount >= hesitantTapThreshold
        val started = foreignVisibleSinceMs
        val lingeredWithoutInteraction =
            started != null && foreignTapCount == 0 && (nowMs - started) >= lingerMs
        return hesitantTaps || lingeredWithoutInteraction
    }

    companion object {
        const val STUCK_LINGER_MS: Long = 10_000L
        const val HESITANT_TAPS_THRESHOLD: Int = 2
    }
}

@Composable
internal fun rememberDeepImmersionTooltipDismissed(): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    val revision = DeepImmersionTooltipStore.dismissRevision
    var dismissed by
        remember(context, revision) {
            mutableStateOf(DeepImmersionTooltipStore.isDismissed(context))
        }
    val dismiss =
        remember(context) {
            {
                DeepImmersionTooltipStore.markDismissed(context)
                dismissed = true
            }
        }
    return dismissed to dismiss
}

internal data class DeepImmersionHeaderTooltipState(
    val visible: Boolean = false,
    val onSwitchToShallow: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

@Composable
internal fun rememberDeepImmersionHeaderTooltipState(
    tracker: DeepImmersionStuckTracker,
    gestures: FullMessageGestures,
    deepModeActive: Boolean,
    blocked: Boolean,
    isMessageRequest: Boolean,
    compact: Boolean,
    hasImmersionModeAction: Boolean,
    hasVisibleForeignMessage: Boolean,
    onSwitchToShallow: () -> Unit,
): DeepImmersionHeaderTooltipState {
    val context = LocalContext.current
    val (persistedDismissed, persistDismiss) = rememberDeepImmersionTooltipDismissed()
    val eligible =
        deepModeActive &&
            !persistedDismissed &&
            !blocked &&
            !isMessageRequest &&
            !compact &&
            hasImmersionModeAction &&
            hasVisibleForeignMessage
    var nowMs by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    val initialReveals = remember(gestures) { gestures.reveals }

    DisposableEffect(gestures, tracker, context) {
        val onTap: () -> Unit = { tracker.recordForeignTap() }
        gestures.onForeignTap = onTap
        onDispose {
            if (gestures.onForeignTap === onTap) gestures.onForeignTap = null
        }
    }
    LaunchedEffect(gestures.reveals, gestures.meaning) {
        if (gestures.reveals > initialReveals || gestures.meaning) {
            tracker.recordLongPressReveal()
            DeepImmersionTooltipStore.markDismissed(context)
        }
    }
    LaunchedEffect(eligible, tracker.revision) {
        val current = SystemClock.elapsedRealtime()
        nowMs = current
        tracker.syncObservation(eligible, current)
        val remaining = tracker.remainingLingerMs(eligible, current)
        if (remaining != null && remaining > 0L) {
            delay(remaining)
            nowMs = SystemClock.elapsedRealtime()
        }
    }
    // Observe tracker.revision so tap/reveal/reply immediately recompute visibility.
    val visible =
        remember(
            tracker.revision,
            nowMs,
            deepModeActive,
            persistedDismissed,
            blocked,
            isMessageRequest,
            compact,
            hasImmersionModeAction,
            hasVisibleForeignMessage,
        ) {
            tracker.shouldShow(
                deepModeActive = deepModeActive,
                dismissed = persistedDismissed,
                blocked = blocked,
                isMessageRequest = isMessageRequest,
                compact = compact,
                hasImmersionModeAction = hasImmersionModeAction,
                hasVisibleForeignMessage = hasVisibleForeignMessage,
                nowMs = nowMs,
            )
        }
    val dismiss =
        remember(tracker, persistDismiss) {
            {
                tracker.recordDismissed()
                persistDismiss()
            }
        }
    val switchAction =
        remember(dismiss, onSwitchToShallow) {
            {
                dismiss()
                onSwitchToShallow()
            }
        }
    return DeepImmersionHeaderTooltipState(
        visible = visible,
        onSwitchToShallow = switchAction,
        onDismiss = dismiss,
    )
}

/**
 * Compact tap-reactive tooltip anchored directly beneath the header Immersion toggle button. Zero
 * multi-button card chrome: tapping switches directly to Shallow mode and dismisses.
 */
@Composable
internal fun DeepImmersionHeaderTooltip(state: DeepImmersionHeaderTooltipState) {
    if (!state.visible) return
    val palette = vipiPalette()
    val view = LocalView.current
    val density = LocalDensity.current
    val marginPx = with(density) { 8.dp.toPx().toInt() }
    val gapPx = with(density) { 6.dp.toPx().toInt() }
    var caretOffsetPx by remember { mutableStateOf(with(density) { 88.dp.toPx() }) }
    val positionProvider =
        remember(marginPx, gapPx) {
            object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect,
                    windowSize: IntSize,
                    layoutDirection: LayoutDirection,
                    popupContentSize: IntSize,
                ): IntOffset {
                    val anchorCenterX = anchorBounds.left + anchorBounds.width / 2
                    val centeredX = anchorCenterX - popupContentSize.width / 2
                    val maxX =
                        (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(
                            marginPx
                        )
                    val x = centeredX.coerceIn(marginPx, maxX)
                    caretOffsetPx = (anchorCenterX - x).toFloat()
                    val y = anchorBounds.bottom + gapPx
                    return IntOffset(x, y)
                }
            }
        }
    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = state.onDismiss,
        properties = PopupProperties(focusable = false, dismissOnBackPress = false),
    ) {
        val shape =
            remember(caretOffsetPx) {
                AnchoredPointerTooltipShape(
                    caretEdge = TooltipCaretEdge.TOP,
                    caretOffsetPx = caretOffsetPx,
                    cornerRadius = 12.dp,
                    caretWidth = 14.dp,
                    caretHeight = 8.dp,
                )
            }
        Box(
            modifier =
                Modifier.widthIn(min = 120.dp, max = 216.dp)
                    .shadow(elevation = 8.dp, shape = shape, clip = false)
                    .clip(shape)
                    .background(palette.ink, shape)
                    .border(1.dp, palette.action.copy(alpha = 0.72f), shape)
                    .clickable(role = Role.Button) {
                        VipiHaptics.selectionTick(view)
                        state.onSwitchToShallow()
                    }
                    .heightIn(min = 48.dp)
                    .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 10.dp)
                    .testTag("deep-immersion-header-tooltip")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Waves,
                    contentDescription = null,
                    tint = palette.canvas,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.deep_immersion_tooltip_switch_shallow),
                    style =
                        MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    color = palette.canvas,
                )
            }
        }
    }
}
