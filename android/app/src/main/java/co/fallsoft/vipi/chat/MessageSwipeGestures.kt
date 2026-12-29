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
    private val interactiveCornerBounds = mutableMapOf<String, Rect>()
    private val actionCallbacks = mutableStateMapOf<String, () -> Unit>()
    private val grammarCallbacks = mutableStateMapOf<String, () -> Unit>()
    private val grammarTargetFactories = mutableStateMapOf<String, () -> GrammarSheetTarget>()
    private val moderationMenus = mutableStateMapOf<String, @Composable () -> Unit>()
    var active by mutableStateOf<String?>(null)
    var travel by mutableFloatStateOf(0f)
    var armed by mutableStateOf(false)
    var cornerArmingId by mutableStateOf<String?>(null)
    var reactionCornerOpens by mutableIntStateOf(0)
    internal var onOverlayOpened: (() -> Unit)? = null
    var overlay by mutableStateOf<MessageOverlayRequest?>(null)
    var inlineGrammarMessageId by mutableStateOf<String?>(null)
    var grammarTarget by mutableStateOf<GrammarSheetTarget?>(null)
    var pinchPreviewMessageId by mutableStateOf<String?>(null)
    var pinchPreviewScale by mutableFloatStateOf(1.0f)
    var viewportTopWindowY by mutableFloatStateOf(0f)

    fun registerInteractiveCornerBounds(key: String, bounds: Rect?) {
        if (bounds == null || bounds.width <= 0f || bounds.height <= 0f) {
            interactiveCornerBounds.remove(key)
        } else {
            interactiveCornerBounds[key] = bounds
        }
    }

    fun isInsideInteractiveCornerBadge(windowPoint: Offset): Boolean =
        interactiveCornerBounds.values.any { it.contains(windowPoint) }

    fun hasGrammarTarget(messageId: String): Boolean =
        grammarTargetFactories.containsKey(messageId) ||
            (messageId.startsWith("group:") &&
                grammarTargetFactories.containsKey(messageId.substringAfterLast(':')))

    fun resolveGrammarPinchTargetId(
        windowCentroid: Offset,
        firstDownWindowPos: Offset?,
        rowSlopPx: Float,
    ): String? {
        val eligible =
            hits.values.filter {
                it.bounds.width > 0f && it.bounds.height > 0f && hasGrammarTarget(it.id)
            }
        if (eligible.isEmpty()) return null
        eligible
            .filter { it.bounds.contains(windowCentroid) }
            .minByOrNull { it.bounds.width * it.bounds.height }
            ?.let {
                return it.id
            }
        if (firstDownWindowPos != null) {
            eligible
                .filter { it.bounds.contains(firstDownWindowPos) }
                .minByOrNull { it.bounds.width * it.bounds.height }
                ?.let {
                    return it.id
                }
        }
        val inVerticalBand = eligible.filter {
            windowCentroid.y >= it.bounds.top - rowSlopPx &&
                windowCentroid.y <= it.bounds.bottom + rowSlopPx
        }
        if (inVerticalBand.isEmpty()) return null
        val inlineId = inlineGrammarMessageId
        if (inlineId != null && inVerticalBand.any { it.id == inlineId }) {
            return inlineId
        }
        return inVerticalBand
            .minWithOrNull(
                compareBy<Hit>(
                    { hit ->
                        val cy = (hit.bounds.top + hit.bounds.bottom) * 0.5f
                        abs(windowCentroid.y - cy)
                    },
                    { it.id },
                )
            )
            ?.id
    }

    fun registerAction(id: String, callback: () -> Unit) {
        actionCallbacks[id] = callback
    }

    fun registerGrammarAction(id: String, callback: (() -> Unit)?) {
        if (callback == null) grammarCallbacks.remove(id) else grammarCallbacks[id] = callback
    }

    fun registerGrammarTargetFactory(id: String, factory: (() -> GrammarSheetTarget)?) {
        if (factory == null) grammarTargetFactories.remove(id)
        else grammarTargetFactories[id] = factory
    }

    fun registerModerationMenu(id: String, menu: (@Composable () -> Unit)?) {
        if (menu == null) moderationMenus.remove(id) else moderationMenus[id] = menu
    }

    fun unregisterAction(id: String) {
        hits.remove(id)
        interactiveCornerBounds.remove("hint:$id")
        interactiveCornerBounds.remove("badge:$id")
        actionCallbacks.remove(id)
        grammarCallbacks.remove(id)
        grammarTargetFactories.remove(id)
        moderationMenus.remove(id)
    }

    fun moderationMenuFor(messageId: String): (@Composable () -> Unit)? = moderationMenus[messageId]

    fun grammarTargetFor(
        messageId: String,
        initialZoomLevel: Int = 1,
        initialTokIdx: Int = -1,
    ): GrammarSheetTarget? {
        val factory =
            grammarTargetFactories[messageId]
                ?: if (messageId.startsWith("group:")) {
                    grammarTargetFactories[messageId.substringAfterLast(':')]
                } else null
        return factory
            ?.invoke()
            ?.copy(
                initialZoomLevel = initialZoomLevel,
                initialTokIdx = initialTokIdx,
            )
    }

    fun openInlineGrammar(messageId: String) {
        if (hasGrammarTarget(messageId)) {
            inlineGrammarMessageId = messageId
        }
    }

    fun collapseInlineGrammar(messageId: String) {
        if (inlineGrammarMessageId == messageId) {
            inlineGrammarMessageId = null
        }
    }

    fun promoteToFullGrammar(
        messageId: String,
        initialTokIdx: Int = -1,
        explicitTarget: GrammarSheetTarget? = null,
    ) {
        val target =
            explicitTarget?.copy(initialZoomLevel = 2, initialTokIdx = initialTokIdx)
                ?: grammarTargetFor(messageId, initialZoomLevel = 2, initialTokIdx = initialTokIdx)
                ?: return
        inlineGrammarMessageId = messageId
        grammarTarget = target
    }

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
        fallbackLanguage: String? = null,
    ): (() -> Unit)? {
        val factory: (() -> GrammarSheetTarget)? =
            if (enabled && text.isNotBlank()) {
                {
                    buildGrammarSheetTarget(
                        messageId,
                        text,
                        translationState,
                        renderId,
                        fallbackLanguage,
                    )
                }
            } else null
        val open: (() -> Unit)? =
            if (factory != null) {
                { inlineGrammarMessageId = messageId }
            } else null
        androidx.compose.runtime.DisposableEffect(
            this,
            messageId,
            factory != null,
            text,
            translationState,
            renderId,
            fallbackLanguage,
        ) {
            registerGrammarTargetFactory(messageId, factory)
            registerGrammarAction(messageId, open)
            onDispose {
                registerGrammarTargetFactory(messageId, null)
                registerGrammarAction(messageId, null)
            }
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
        if (isInsideInteractiveCornerBadge(windowPoint)) return null
        val valid = hits.values.filter { it.bounds.width > 0f && it.bounds.height > 0f }
        if (valid.isEmpty()) return null
        // Containing-bubble priority: never let an adjacent bubble's upward slop steal a touch
        // that landed strictly inside another bubble's bounds.
        val containing =
            valid
                .filter { it.bounds.contains(windowPoint) }
                .minWithOrNull(compareBy<Hit>({ it.bounds.width * it.bounds.height }, { it.id }))
        if (containing != null) {
            val rect = reactionCornerHitRect(containing.bounds, containing.outgoing, rtl, density)
            return if (rect.contains(windowPoint)) containing else null
        }
        // Outside all bubble bodies: choose deterministically by minimum squared distance to the
        // bubble's top-outer corner anchor (independent of LinkedHashMap iteration order).
        return valid
            .filter {
                reactionCornerHitRect(it.bounds, it.outgoing, rtl, density).contains(windowPoint)
            }
            .minWithOrNull(
                compareBy<Hit>(
                    { hit ->
                        val outerOnRight = if (rtl) hit.outgoing else !hit.outgoing
                        val ax = if (outerOnRight) hit.bounds.right else hit.bounds.left
                        val ay = hit.bounds.top
                        val dx = windowPoint.x - ax
                        val dy = windowPoint.y - ay
                        dx * dx + dy * dy
                    },
                    { it.id },
                )
            )
    }
}

internal fun buildGrammarSheetTarget(
    messageId: String,
    text: String,
    translationState: co.fallsoft.vipi.immersion.ConversationTranslation?,
    renderId: String = messageId,
    fallbackLanguage: String? = null,
): GrammarSheetTarget {
    val tr = translationState?.state(renderId, text)?.value
    val chosenText = tr?.practiceText?.takeIf { it.isNotBlank() } ?: text
    val chosenLang =
        co.fallsoft.vipi.immersion.GrammarLanguageDetection.detectForMessage(
            text = chosenText,
            preferredLanguage = tr?.practiceLanguage ?: tr?.inputLanguage,
            fallbackLanguage = translationState?.target ?: fallbackLanguage,
        )
    return GrammarSheetTarget(
        messageId = messageId,
        text = chosenText,
        language = chosenLang,
    )
}

internal fun Modifier.recordTimelineViewportTop(actions: TranscriptActions): Modifier =
    this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            val top = coords.boundsInWindow().top
            if (top > 0f) actions.viewportTopWindowY = top
        }
    }

internal fun Modifier.registerInteractiveCornerBadge(
    actions: TranscriptActions,
    key: String,
): Modifier = composed {
    DisposableEffect(actions, key) {
        onDispose { actions.registerInteractiveCornerBounds(key, null) }
    }
    this.onGloballyPositioned { coords ->
        actions.registerInteractiveCornerBounds(
            key,
            if (coords.isAttached) coords.boundsInWindow() else null,
        )
    }
}

internal const val REACTION_CORNER_OUTWARD_DP = 36f
internal const val REACTION_CORNER_UPWARD_DP = 14f
internal const val REACTION_CORNER_MIN_INWARD_DP = 16f
internal const val REACTION_CORNER_MAX_INWARD_DP = 48f
internal const val REACTION_CORNER_MAX_DOWNWARD_DP = 56f
internal const val REACTION_CORNER_DOWNWARD_HEIGHT_RATIO = 0.45f

internal fun reactionCornerHitRect(
    bounds: Rect,
    outgoing: Boolean,
    rtl: Boolean,
    density: Density,
): Rect {
    val outwardPx = with(density) { REACTION_CORNER_OUTWARD_DP.dp.toPx() }
    val upwardPx = with(density) { REACTION_CORNER_UPWARD_DP.dp.toPx() }
    val minInwardPx = with(density) { REACTION_CORNER_MIN_INWARD_DP.dp.toPx() }
    val maxInwardPx = with(density) { REACTION_CORNER_MAX_INWARD_DP.dp.toPx() }
    val maxDownwardPx = with(density) { REACTION_CORNER_MAX_DOWNWARD_DP.dp.toPx() }
    val inwardWidth = minOf(maxInwardPx, maxOf(minInwardPx, bounds.width * 0.35f))
    val downwardHeight = minOf(maxDownwardPx, bounds.height * REACTION_CORNER_DOWNWARD_HEIGHT_RATIO)
    val outerOnRight = if (rtl) outgoing else !outgoing
    val minX = if (outerOnRight) bounds.right - inwardWidth else bounds.left - outwardPx
    val maxX = if (outerOnRight) bounds.right + outwardPx else bounds.left + inwardWidth
    return Rect(
        left = minX,
        top = bounds.top - upwardPx,
        right = maxX,
        bottom = bounds.top + downwardHeight,
    )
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
    grammarLabel: String? = null,
    grammarAction: (() -> Unit)? = null,
    actions: () -> Unit,
): Modifier = composed {
    val onReply by rememberUpdatedState(reply)
    val onActions by rememberUpdatedState(actions)
    val onGrammar by rememberUpdatedState(grammarAction)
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
                val alpha = (progress * 1.35f).coerceIn(0f, 1f)
                drawSwipeReplyIndicator(
                    visualTravelPx = visualTravelPx,
                    progress = progress,
                    armedScale = armedScale,
                    bg = bgColor.copy(alpha = alpha),
                    fg = fgColor.copy(alpha = alpha),
                    rtl = rtl,
                )
            }
        }
        .graphicsLayer {
            translationX = if (rtl) -visualTravelPx else visualTravelPx
            val pinchScale =
                if (targets.pinchPreviewMessageId == id) targets.pinchPreviewScale else 1f
            scaleX = pinchScale
            scaleY = pinchScale
        }
        .semantics {
            customActions =
                buildMessageBubbleCustomActions(
                    replyLabel = replyLabel,
                    reactLabel = reactLabel,
                    grammarLabel = grammarLabel,
                    onReply = onReply,
                    onActions = onActions,
                    onGrammar = onGrammar,
                )
        }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSwipeReplyIndicator(
    visualTravelPx: Float,
    progress: Float,
    armedScale: Float,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    rtl: Boolean,
) {
    val r = 17.dp.toPx() * maxOf(0.55f, progress) * armedScale
    val arrowRadius = r * 0.45f
    val geometry =
        computeSwipeReplyGeometry(
            visualTravelPx = visualTravelPx,
            widthPx = size.width,
            indicatorInsetPx = 18.dp.toPx(),
            arrowRadiusPx = arrowRadius,
            rtl = rtl,
        )
    val cy = size.height / 2f
    val stroke = 2.dp.toPx()
    drawCircle(color = bg, radius = r, center = Offset(geometry.indicatorCenterX, cy))
    drawLine(
        fg,
        Offset(geometry.arrowTailX, cy),
        Offset(geometry.arrowTipX, cy),
        stroke,
        StrokeCap.Round,
    )
    drawLine(
        fg,
        Offset(geometry.arrowTipX, cy),
        Offset(geometry.arrowWingX, cy - arrowRadius * 0.75f),
        stroke,
        StrokeCap.Round,
    )
    drawLine(
        fg,
        Offset(geometry.arrowTipX, cy),
        Offset(geometry.arrowWingX, cy + arrowRadius * 0.75f),
        stroke,
        StrokeCap.Round,
    )
}

private fun buildMessageBubbleCustomActions(
    replyLabel: String,
    reactLabel: String,
    grammarLabel: String?,
    onReply: () -> Unit,
    onActions: () -> Unit,
    onGrammar: (() -> Unit)?,
): List<CustomAccessibilityAction> = buildList {
    add(
        CustomAccessibilityAction(replyLabel) {
            onReply()
            true
        }
    )
    add(
        CustomAccessibilityAction(reactLabel) {
            onActions()
            true
        }
    )
    if (grammarLabel != null && onGrammar != null) {
        add(
            CustomAccessibilityAction(grammarLabel) {
                onGrammar()
                true
            }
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
