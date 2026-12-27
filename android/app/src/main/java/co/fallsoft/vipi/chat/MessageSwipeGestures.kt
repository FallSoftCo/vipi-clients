package co.fallsoft.vipi.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.GrammarSheetTarget
import co.fallsoft.vipi.media.LocalSwipeExclusionRegistry
import co.fallsoft.vipi.media.SwipeExclusionRegistry
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.UUID
import kotlin.math.abs

internal data class MessageOverlayRequest(
    val id: String,
    val bounds: Rect,
    val outgoing: Boolean,
    val reactions: Map<UUID, String>,
    val me: UUID,
    val copyText: String?,
    val reply: () -> Unit,
    val react: (String?) -> Unit,
    val openEmojiPicker: () -> Unit,
    val saved: Boolean = false,
    val onToggleSave: (() -> Unit)? = null,
    val onRemindMe: (() -> Unit)? = null,
    val onPinDecision: (() -> Unit)? = null,
    val report: (() -> Unit)? = null,
    val dismiss: () -> Unit,
)

internal class TranscriptActions {
    data class Hit(
        val id: String,
        val bounds: Rect,
        val outgoing: Boolean,
        val reply: () -> Unit,
        val actions: () -> Unit,
    )

    val hits = mutableMapOf<String, Hit>()
    private val actionCallbacks = mutableStateMapOf<String, () -> Unit>()
    private val grammarCallbacks = mutableStateMapOf<String, () -> Unit>()
    private val moderationMenus = mutableStateMapOf<String, @Composable () -> Unit>()
    var active by mutableStateOf<String?>(null)
    var travel by mutableFloatStateOf(0f)
    var armed by mutableStateOf(false)
    var cornerArmingId by mutableStateOf<String?>(null)
    var reactionCornerOpens by mutableIntStateOf(0)
    internal var onOverlayOpened: (() -> Unit)? = null
    var overlay by mutableStateOf<MessageOverlayRequest?>(null)
    var grammarTarget by mutableStateOf<GrammarSheetTarget?>(null)

    fun registerAction(id: String, callback: () -> Unit) {
        actionCallbacks[id] = callback
    }

    fun registerGrammarAction(id: String, callback: (() -> Unit)?) {
        if (callback == null) grammarCallbacks.remove(id) else grammarCallbacks[id] = callback
    }

    fun registerModerationMenu(id: String, menu: (@Composable () -> Unit)?) {
        if (menu == null) moderationMenus.remove(id) else moderationMenus[id] = menu
    }

    fun unregisterAction(id: String) {
        hits.remove(id)
        actionCallbacks.remove(id)
        grammarCallbacks.remove(id)
        moderationMenus.remove(id)
    }

    fun moderationMenuFor(messageId: String): (@Composable () -> Unit)? = moderationMenus[messageId]

    fun grammarActionFor(messageId: String): (() -> Unit)? {
        grammarCallbacks[messageId]?.let {
            return it
        }
        if (messageId.startsWith("group:")) {
            return grammarCallbacks[messageId.substringAfterLast(':')]
        }
        return null
    }

    @androidx.compose.runtime.Composable
    fun RegisterGrammarTarget(
        messageId: String,
        enabled: Boolean,
        text: String,
        translationState: co.fallsoft.vipi.immersion.ConversationTranslation?,
        renderId: String = messageId,
    ): (() -> Unit)? {
        val open: (() -> Unit)? =
            if (enabled && text.isNotBlank()) {
                {
                    val tr = translationState?.state(renderId, text)?.value
                    val chosenText = tr?.practiceText?.takeIf { it.isNotBlank() } ?: text
                    val chosenLang =
                        co.fallsoft.vipi.immersion.GrammarLanguageDetection.detectForMessage(
                            text = chosenText,
                            preferredLanguage = tr?.practiceLanguage ?: tr?.inputLanguage,
                            fallbackLanguage = translationState?.target,
                        )
                    grammarTarget =
                        co.fallsoft.vipi.immersion.GrammarSheetTarget(
                            messageId = messageId,
                            text = chosenText,
                            language = chosenLang,
                        )
                }
            } else null
        androidx.compose.runtime.DisposableEffect(
            this,
            messageId,
            open != null,
            text,
            translationState?.target,
        ) {
            registerGrammarAction(messageId, open)
            onDispose { registerGrammarAction(messageId, null) }
        }
        return open
    }

    fun actionFor(messageId: String): (() -> Unit)? {
        actionCallbacks[messageId]?.let {
            return it
        }
        if (messageId.startsWith("group:")) {
            return actionCallbacks[messageId.substringAfterLast(':')]
        }
        return null
    }

    fun notifyOverlayOpened() {
        onOverlayOpened?.invoke()
    }

    fun hitReactionCornerAt(windowPoint: Offset, rtl: Boolean, density: Density): Hit? {
        val maxW = with(density) { 76.dp.toPx() }
        val minW = with(density) { 28.dp.toPx() }
        val maxH = with(density) { 56.dp.toPx() }
        val minH = with(density) { 28.dp.toPx() }
        return hits.values.lastOrNull { hit ->
            val b = hit.bounds
            if (!b.contains(windowPoint)) return@lastOrNull false
            val cornerWidth =
                minOf(maxW, maxOf(minW, b.width * 0.32f)).coerceAtMost(b.width * 0.35f)
            val cornerHeight =
                minOf(maxH, maxOf(minH, b.height * 0.38f)).coerceAtMost(b.height * 0.42f)
            val outerOnRight = if (rtl) hit.outgoing else !hit.outgoing
            val minX = if (outerOnRight) b.right - cornerWidth else b.left
            val maxX = if (outerOnRight) b.right else b.left + cornerWidth
            windowPoint.x in minX..maxX && windowPoint.y in b.top..(b.top + cornerHeight)
        }
    }
}

internal const val SWIPE_RESISTANCE_START_DP = 44f
internal const val SWIPE_ARM_THRESHOLD_DP = 56f
internal const val SWIPE_DISARM_THRESHOLD_DP = 52f
internal const val SWIPE_MAX_TRAVEL_DP = 76f

internal fun dampedReplyTravelPx(
    rawLogicalDx: Float,
    @Suppress("UNUSED_PARAMETER") outgoing: Boolean,
    resistanceStartPx: Float,
    maxTravelPx: Float,
): Float {
    // Unidirectional swipe-to-reply (swipe right in LTR) for both incoming and outgoing bubbles,
    // freeing swipe-left across the entire chat viewport for the Chat <-> Plans <-> Media pager.
    val valid = maxOf(0f, rawLogicalDx)
    if (valid <= 0f) return 0f
    val damped =
        if (valid <= resistanceStartPx) {
            valid
        } else {
            val headroom = (maxTravelPx - resistanceStartPx).coerceAtLeast(1f)
            val excess = (valid - resistanceStartPx) * 0.55f
            resistanceStartPx + (headroom * excess) / (headroom + excess)
        }
    return minOf(maxTravelPx, damped)
}

internal data class SwipeReplyGeometry(
    val physicalTranslationX: Float,
    val indicatorCenterX: Float,
    val arrowTipX: Float,
    val arrowTailX: Float,
    val arrowWingX: Float,
)

internal fun logicalSwipeDeltaX(currentX: Float, downX: Float, rtl: Boolean): Float =
    (currentX - downX) * if (rtl) -1f else 1f

internal fun computeSwipeReplyGeometry(
    visualTravelPx: Float,
    widthPx: Float,
    indicatorInsetPx: Float,
    arrowRadiusPx: Float,
    rtl: Boolean,
): SwipeReplyGeometry {
    val physicalOffset = if (rtl) -visualTravelPx else visualTravelPx
    val cx = if (physicalOffset > 0f) indicatorInsetPx else widthPx - indicatorInsetPx
    val dir = if (rtl) -1f else 1f
    return SwipeReplyGeometry(
        physicalTranslationX = physicalOffset,
        indicatorCenterX = cx,
        arrowTipX = cx - dir * arrowRadiusPx,
        arrowTailX = cx + dir * arrowRadiusPx,
        arrowWingX = cx - dir * arrowRadiusPx * 0.1f,
    )
}

internal fun nextSwipeArmedState(
    rawLogicalDx: Float,
    @Suppress("UNUSED_PARAMETER") outgoing: Boolean,
    currentlyArmed: Boolean,
    armThresholdPx: Float,
    disarmThresholdPx: Float,
): Boolean {
    val valid = maxOf(0f, rawLogicalDx)
    return if (currentlyArmed) valid >= disarmThresholdPx else valid >= armThresholdPx
}

@Composable
private fun BindTranscriptAction(targets: TranscriptActions, id: String, onActions: () -> Unit) {
    DisposableEffect(targets, id) {
        targets.registerAction(id, onActions)
        onDispose { targets.unregisterAction(id) }
    }
}

internal fun Modifier.messageSwipes(
    state: FullMessageGestures,
    id: String,
    outgoing: Boolean,
    reply: () -> Unit,
    actions: () -> Unit,
): Modifier = composed {
    val onReply by rememberUpdatedState(reply)
    val onActions by rememberUpdatedState(actions)
    val targets = state.actions
    BindTranscriptAction(targets, id) { onActions() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val replyLabel = stringResource(R.string.message_reply_action)
    val reactLabel = stringResource(R.string.message_react_action)
    val density = LocalDensity.current
    val motionEnabled = rememberVipiMotionEnabled()
    val resistanceStartPx = with(density) { SWIPE_RESISTANCE_START_DP.dp.toPx() }
    val activeHere = targets.active == id
    val armedHere = activeHere && targets.armed
    val visualTravelPx by
        animateFloatAsState(
            targetValue = if (activeHere) targets.travel else 0f,
            animationSpec = if (activeHere) snap() else VipiMotion.snappySpec(motionEnabled),
            label = "message-swipe-offset",
        )
    val armedScale by
        animateFloatAsState(
            targetValue = if (armedHere) 1.14f else 1f,
            animationSpec = VipiMotion.bouncyMicroSpec(motionEnabled),
            label = "message-swipe-arm-scale",
        )
    val armedBackground = MaterialTheme.colorScheme.primary
    val armedInk = MaterialTheme.colorScheme.onPrimary
    val idleBackground = MaterialTheme.colorScheme.surfaceVariant
    val idleInk = MaterialTheme.colorScheme.onSurfaceVariant
    val bgColor by
        animateColorAsState(
            targetValue = if (armedHere) armedBackground else idleBackground,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "message-swipe-arm-bg",
        )
    val fgColor by
        animateColorAsState(
            targetValue = if (armedHere) armedInk else idleInk,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "message-swipe-arm-fg",
        )
    this.onGloballyPositioned {
            targets.hits[id] =
                TranscriptActions.Hit(
                    id = id,
                    bounds = it.boundsInWindow(),
                    outgoing = outgoing,
                    reply = { onReply() },
                    actions = { onActions() },
                )
        }
        .drawBehind {
            val magnitude = abs(visualTravelPx)
            if (magnitude > 4f) {
                val progress = (magnitude / resistanceStartPx).coerceIn(0f, 1f)
                val scale = maxOf(0.55f, progress) * armedScale
                val baseRadius = 17.dp.toPx()
                val r = baseRadius * scale
                val arrowRadius = r * 0.45f
                val geometry =
                    computeSwipeReplyGeometry(
                        visualTravelPx = visualTravelPx,
                        widthPx = size.width,
                        indicatorInsetPx = 18.dp.toPx(),
                        arrowRadiusPx = arrowRadius,
                        rtl = rtl,
                    )
                val cx = geometry.indicatorCenterX
                val cy = size.height / 2f
                val alpha = (progress * 1.35f).coerceIn(0f, 1f)
                val bg = bgColor.copy(alpha = alpha)
                val fg = fgColor.copy(alpha = alpha)
                drawCircle(color = bg, radius = r, center = Offset(cx, cy))
                val stroke = 2.dp.toPx()
                drawLine(
                    color = fg,
                    start = Offset(geometry.arrowTailX, cy),
                    end = Offset(geometry.arrowTipX, cy),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = fg,
                    start = Offset(geometry.arrowTipX, cy),
                    end = Offset(geometry.arrowWingX, cy - arrowRadius * 0.75f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = fg,
                    start = Offset(geometry.arrowTipX, cy),
                    end = Offset(geometry.arrowWingX, cy + arrowRadius * 0.75f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
        .graphicsLayer { translationX = if (rtl) -visualTravelPx else visualTravelPx }
        .semantics {
            customActions =
                listOf(
                    CustomAccessibilityAction(replyLabel) {
                        onReply()
                        true
                    },
                    CustomAccessibilityAction(reactLabel) {
                        onActions()
                        true
                    },
                )
        }
}

internal fun isSwipeStartExcluded(
    position: Offset,
    edgeMarginPx: Float,
    windowWidth: Float,
    exclusions: SwipeExclusionRegistry?,
): Boolean =
    position.x <= edgeMarginPx ||
        (windowWidth > 0f && position.x >= windowWidth - edgeMarginPx) ||
        exclusions?.contains(position) == true

/**
 * Observe unidirectional horizontal swipe-to-reply (swipe right in LTR) on the transcript for both
 * incoming and outgoing messages, freeing swipe-left for Chat <-> Plans <-> Media navigation while
 * leaving edge back swipes, voice-note scrubbers, and vertical scrolling uncontested.
 */
internal fun Modifier.transcriptSwipes(targets: TranscriptActions): Modifier = composed {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current
    val rootView = view.rootView
    val exclusions = LocalSwipeExclusionRegistry.current
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    this.onGloballyPositioned { coordinates = it }
        .pointerInput(targets, rtl, exclusions) {
            val edgeMarginPx = 28.dp.toPx()
            val resistanceStartPx = SWIPE_RESISTANCE_START_DP.dp.toPx()
            val maxTravelPx = SWIPE_MAX_TRAVEL_DP.dp.toPx()
            val thresholdPx = SWIPE_ARM_THRESHOLD_DP.dp.toPx()
            val disarmPx = SWIPE_DISARM_THRESHOLD_DP.dp.toPx()
            awaitEachGesture {
                val down =
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val position =
                    coordinates?.takeIf { it.isAttached }?.localToWindow(down.position)
                        ?: return@awaitEachGesture
                val windowWidth = rootView.width.toFloat()
                if (isSwipeStartExcluded(position, edgeMarginPx, windowWidth, exclusions))
                    return@awaitEachGesture
                val hit =
                    targets.hits.values.firstOrNull { it.bounds.contains(position) }
                        ?: return@awaitEachGesture
                var armed = false
                var horizontal = false
                try {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val p = e.changes.singleOrNull() ?: break
                        val dx = logicalSwipeDeltaX(p.position.x, down.position.x, rtl)
                        val dy = abs(p.position.y - down.position.y)
                        val validDirection = dx > 0f
                        if (
                            !horizontal &&
                                ((dy > viewConfiguration.touchSlop && dy >= abs(dx)) ||
                                    (abs(dx) > viewConfiguration.touchSlop && !validDirection) ||
                                    p.uptimeMillis - down.uptimeMillis >=
                                        viewConfiguration.longPressTimeoutMillis)
                        )
                            break
                        if (
                            !horizontal &&
                                validDirection &&
                                abs(dx) >= viewConfiguration.touchSlop * 2 &&
                                abs(dx) > dy * 1.6f
                        )
                            horizontal = true
                        if (horizontal && p.pressed) {
                            val clampedDx =
                                dampedReplyTravelPx(
                                    rawLogicalDx = dx,
                                    outgoing = hit.outgoing,
                                    resistanceStartPx = resistanceStartPx,
                                    maxTravelPx = maxTravelPx,
                                )
                            val nextArmed =
                                nextSwipeArmedState(
                                    rawLogicalDx = dx,
                                    outgoing = hit.outgoing,
                                    currentlyArmed = armed,
                                    armThresholdPx = thresholdPx,
                                    disarmThresholdPx = disarmPx,
                                )
                            if (nextArmed && !armed) {
                                VipiHaptics.swipeThresholdArm(view)
                            }
                            armed = nextArmed
                            targets.cornerArmingId = null
                            targets.active = hit.id
                            targets.travel = clampedDx
                            targets.armed = armed
                            p.consume()
                        }
                        if (!p.pressed) {
                            if (horizontal) p.consume()
                            val validRelease = dx > 0f
                            if (armed && validRelease && dx >= disarmPx) {
                                if (targets.hits.containsKey(hit.id)) hit.reply()
                            }
                            break
                        }
                    }
                } finally {
                    targets.active = null
                    targets.travel = 0f
                    targets.armed = false
                }
            }
        }
}
