package co.fallsoft.vipi

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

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
    var active by mutableStateOf<String?>(null)
    var travel by mutableFloatStateOf(0f)
    var armed by mutableStateOf(false)
    var overlay by mutableStateOf<MessageOverlayRequest?>(null)

    fun hitAt(windowPoint: Offset): Hit? =
        hits.values.lastOrNull { it.bounds.contains(windowPoint) }

    fun hitReactionCornerAt(
        windowPoint: Offset,
        rtl: Boolean,
        density: androidx.compose.ui.unit.Density,
    ): Hit? {
        val maxW = with(density) { 76.dp.toPx() }
        val minW = with(density) { 40.dp.toPx() }
        val maxH = with(density) { 56.dp.toPx() }
        val minH = with(density) { 44.dp.toPx() }
        return hits.values.lastOrNull { hit ->
            val b = hit.bounds
            if (!b.contains(windowPoint)) return@lastOrNull false
            val cornerWidth = minOf(maxW, maxOf(minW, b.width * 0.42f))
            val cornerHeight = minOf(maxH, maxOf(minH, b.height * 0.55f)).coerceAtMost(b.height)
            val outerOnRight = if (rtl) hit.outgoing else !hit.outgoing
            val minX = if (outerOnRight) b.right - cornerWidth else b.left
            val maxX = if (outerOnRight) b.right else b.left + cornerWidth
            windowPoint.x in minX..maxX && windowPoint.y in b.top..(b.top + cornerHeight)
        }
    }
}

private fun dampedReplyTravelPx(
    rawLogicalDx: Float,
    outgoing: Boolean,
    resistanceStartPx: Float,
    maxTravelPx: Float,
): Float {
    val valid = if (outgoing) minOf(0f, rawLogicalDx) else maxOf(0f, rawLogicalDx)
    val mag = abs(valid)
    if (mag <= 0f) return 0f
    val damped =
        if (mag <= resistanceStartPx) mag else resistanceStartPx + (mag - resistanceStartPx) * 0.35f
    val clamped = minOf(maxTravelPx, damped)
    return if (outgoing) -clamped else clamped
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
    DisposableEffect(targets, id) { onDispose { targets.hits.remove(id) } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val replyLabel = stringResource(R.string.message_reply_action)
    val reactLabel = stringResource(R.string.message_react_action)
    val density = LocalDensity.current
    val thresholdPx = with(density) { 56.dp.toPx() }
    val activeHere = targets.active == id
    val armedHere = activeHere && targets.armed
    val visualTravelPx by
        animateFloatAsState(
            targetValue = if (activeHere) targets.travel else 0f,
            animationSpec =
                if (activeHere) snap()
                else spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
            label = "message-swipe-offset",
        )
    val armedBackground = MaterialTheme.colorScheme.primary
    val armedInk = MaterialTheme.colorScheme.onPrimary
    val idleBackground = MaterialTheme.colorScheme.surfaceVariant
    val idleInk = MaterialTheme.colorScheme.onSurfaceVariant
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
            val physicalOffset = if (rtl) -visualTravelPx else visualTravelPx
            val magnitude = abs(visualTravelPx)
            if (magnitude > 4f) {
                val progress = (magnitude / thresholdPx).coerceIn(0f, 1f)
                val scale = maxOf(0.55f, progress) * (if (armedHere) 1.12f else 1f)
                val baseRadius = 17.dp.toPx()
                val r = baseRadius * scale
                val cx = if (physicalOffset > 0f) 18.dp.toPx() else size.width - 18.dp.toPx()
                val cy = size.height / 2f
                val bg =
                    (if (armedHere) armedBackground else idleBackground).copy(
                        alpha = (progress * 1.35f).coerceIn(0f, 1f)
                    )
                val fg =
                    (if (armedHere) armedInk else idleInk).copy(
                        alpha = (progress * 1.35f).coerceIn(0f, 1f)
                    )
                drawCircle(color = bg, radius = r, center = Offset(cx, cy))
                val arrowRadius = r * 0.45f
                val stroke = 2.dp.toPx()
                drawLine(
                    color = fg,
                    start = Offset(cx + arrowRadius, cy),
                    end = Offset(cx - arrowRadius, cy),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = fg,
                    start = Offset(cx - arrowRadius, cy),
                    end = Offset(cx - arrowRadius * 0.1f, cy - arrowRadius * 0.75f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = fg,
                    start = Offset(cx - arrowRadius, cy),
                    end = Offset(cx - arrowRadius * 0.1f, cy + arrowRadius * 0.75f),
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

/**
 * Observe inward horizontal swipe-to-reply on the transcript (right for other user's messages, left
 * for outgoing messages) while leaving edge back swipes and vertical scrolling uncontested.
 */
internal fun Modifier.transcriptSwipes(targets: TranscriptActions): Modifier = composed {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current
    val rootView = LocalView.current.rootView
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    this.onGloballyPositioned { coordinates = it }
        .pointerInput(targets, rtl) {
            val edgeMarginPx = 28.dp.toPx()
            val resistanceStartPx = 44.dp.toPx()
            val maxTravelPx = 76.dp.toPx()
            val thresholdPx = 56.dp.toPx()
            val releaseMinPx = 44.dp.toPx()
            awaitEachGesture {
                val down =
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val position =
                    coordinates?.takeIf { it.isAttached }?.localToWindow(down.position)
                        ?: return@awaitEachGesture
                val windowWidth = rootView.width.toFloat()
                if (
                    position.x <= edgeMarginPx ||
                        (windowWidth > 0f && position.x >= windowWidth - edgeMarginPx)
                )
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
                        val dx = (p.position.x - down.position.x) * if (rtl) -1f else 1f
                        val dy = abs(p.position.y - down.position.y)
                        val validDirection = if (hit.outgoing) dx < 0f else dx > 0f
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
                            val nowCrossed = abs(clampedDx) >= thresholdPx
                            if (nowCrossed && !armed) {
                                armed = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            } else if (!nowCrossed && armed && abs(dx) < releaseMinPx) {
                                armed = false
                            }
                            targets.active = hit.id
                            targets.travel = clampedDx
                            targets.armed = armed
                            p.consume()
                        }
                        if (!p.pressed) {
                            if (horizontal) p.consume()
                            val validRelease = if (hit.outgoing) dx < 0f else dx > 0f
                            if (armed && validRelease && abs(dx) >= releaseMinPx) {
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

@Composable
internal fun QuoteStrip(
    author: String,
    snippet: String,
    jump: (() -> Unit)? = null,
    remove: (() -> Unit)? = null,
    onBounds: ((Rect) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(
                start = 6.dp,
                end = 6.dp,
                top = if (onBounds != null) 8.dp else 6.dp,
                bottom = 2.dp,
            )
            .then(
                if (onBounds == null) Modifier
                else Modifier.onGloballyPositioned { onBounds(it.boundsInWindow()) }
            )
            .background(colors.onSurface.copy(alpha = .08f), RoundedCornerShape(9.dp))
            .then(
                when {
                    jump == null -> Modifier
                    onBounds != null ->
                        Modifier.semantics(mergeDescendants = true) {
                            role = Role.Button
                            onClick {
                                jump()
                                true
                            }
                        }
                    else -> Modifier.clickable(onClick = jump)
                }
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(3.dp)
                .height(32.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                author,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                snippet,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (remove != null)
            IconButton(remove) {
                Icon(Icons.Outlined.Close, stringResource(R.string.message_remove_quote))
            }
    }
}

@Composable
internal fun SnapshotCard(value: LinkSnapshot, remove: (() -> Unit)? = null) {
    val launcher = LocalUriHandler.current
    Row(
        Modifier.padding(8.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .then(
                if (remove == null)
                    Modifier.clickable { runCatching { launcher.openUri(value.url) } }
                else Modifier
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val image =
            remember(value.thumbnail) {
                value.thumbnail
                    ?.let { Base64.decode(it, Base64.NO_WRAP) }
                    ?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
        if (image != null) Image(image.asImageBitmap(), null, Modifier.size(42.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                value.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                value.host,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (remove != null)
            IconButton(remove) {
                Icon(Icons.Outlined.Close, stringResource(R.string.message_remove_preview))
            }
    }
}

@Composable
internal fun ActionComposer(
    draft: MessageActionDraft,
    text: String,
    auto: Boolean,
    author: (UUID) -> String,
    quoteText: String? = null,
    fetch: suspend (String) -> LinkSnapshot? = SenderLinkPreview::load,
) {
    draft.features.reply?.let {
        QuoteStrip(author(it.sender), quoteText ?: it.excerpt, remove = { draft.quote(null) })
    }
    val url = remember(text) { ChatFeatures.links(text).firstOrNull() }
    var requested by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    val actual = draft.features.preview
    LaunchedEffect(url, requested, auto) {
        if (actual != null && actual.url != url) draft.preview(null)
        if (url == null || actual?.url == url || (!requested && (!auto || draft.suppressed == url)))
            return@LaunchedEffect
        val result =
            try {
                fetch(url)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
        if (result != null) draft.preview(result) else failed = true
    }
    if (url != null) {
        if (actual?.url == url)
            SnapshotCard(actual) {
                draft.preview(null, url)
                requested = false
            }
        else if (failed)
            Text(
                stringResource(R.string.message_preview_unavailable),
                Modifier.padding(horizontal = 12.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        else
            TextButton({ requested = true }, enabled = !requested) {
                Text(
                    stringResource(
                        if (requested) R.string.message_preview_loading
                        else R.string.message_add_preview
                    )
                )
            }
    }
}

@Composable
internal fun AppliedReactionsBadge(
    reactions: Map<UUID, String>,
    author: (UUID) -> String,
    onOpenBar: () -> Unit,
) {
    if (reactions.isEmpty()) return
    var detail by remember { mutableStateOf(false) }
    val label = stringResource(R.string.message_reactions)
    val glyphs = reactions.values.distinct().take(3).joinToString("")
    val count = java.text.NumberFormat.getIntegerInstance().format(reactions.size)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        shadowElevation = 2.dp,
        border =
            androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = .35f),
            ),
        modifier =
            Modifier.semantics {
                    contentDescription = "$label: $count"
                    role = Role.Button
                }
                .clickable { detail = true },
    ) {
        Text(
            if (reactions.size == 1) glyphs else "$glyphs $count",
            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
        )
    }
    if (detail) {
        AlertDialog(
            onDismissRequest = { detail = false },
            title = { Text(stringResource(R.string.message_reactions)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    reactions.entries.forEach { (id, e) -> Text("$e  " + author(id)) }
                }
            },
            confirmButton = {
                TextButton({
                    detail = false
                    onOpenBar()
                }) {
                    Text(stringResource(R.string.message_react_action))
                }
            },
        )
    }
}

@Composable
internal fun ActionFooter(
    id: String,
    outgoing: Boolean,
    open: Boolean,
    openChange: (Boolean) -> Unit,
    actions: TranscriptActions,
    reactions: Map<UUID, String>,
    me: UUID,
    author: (UUID) -> String,
    copyText: String? = null,
    report: (() -> Unit)? = null,
    reply: () -> Unit,
    react: (String?) -> Unit,
    meta: @Composable () -> Unit,
) {
    var picker by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf("") }
    val actionsLabel = stringResource(R.string.message_actions)
    fun pick(emoji: String?) {
        openChange(false)
        actions.overlay = null
        picker = false
        react(emoji?.takeUnless { reactions[me] == it })
    }
    LaunchedEffect(open, id, reactions) {
        if (open) {
            val bounds = actions.hits[id]?.bounds ?: Rect.Zero
            actions.overlay =
                MessageOverlayRequest(
                    id = id,
                    bounds = bounds,
                    outgoing = outgoing,
                    reactions = reactions,
                    me = me,
                    copyText = copyText,
                    reply = {
                        openChange(false)
                        actions.overlay = null
                        reply()
                    },
                    react = ::pick,
                    openEmojiPicker = {
                        openChange(false)
                        actions.overlay = null
                        picker = true
                    },
                    report =
                        report?.let { onReport ->
                            {
                                openChange(false)
                                actions.overlay = null
                                onReport()
                            }
                        },
                    dismiss = {
                        openChange(false)
                        actions.overlay = null
                    },
                )
        } else if (actions.overlay?.id == id) {
            actions.overlay = null
        }
    }
    DisposableEffect(id) {
        onDispose {
            if (actions.overlay?.id == id) actions.overlay = null
        }
    }
    val pickerPrompt = picker
    Row(
        Modifier.heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        meta()
    }
    if (pickerPrompt)
        AlertDialog(
            onDismissRequest = { picker = false },
            title = { Text(stringResource(R.string.message_react_action)) },
            text = {
                Column {
                    listOf(listOf("🔥", "😍", "😮", "👏"), listOf("😢", "🙏", "✨", "💯")).forEach {
                        row ->
                        Row {
                            row.forEach { e ->
                                TextButton(
                                    { pick(e) },
                                    Modifier.weight(1f),
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text(e)
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        custom,
                        { custom = it.take(64) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.message_any_emoji)) },
                    )
                }
            },
            confirmButton = {
                TextButton({ pick(custom) }, enabled = ChatFeatures.validEmoji(custom)) {
                    Text(stringResource(R.string.message_react_action))
                }
            },
        )
}

@Composable
internal fun MessageReactionOverlayHost(gestures: FullMessageGestures) {
    val active = gestures.actions.overlay ?: return
    val context = LocalContext.current
    val density = LocalDensity.current
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    var pillWidthPx by remember { mutableIntStateOf(0) }
    var pillHeightPx by remember { mutableIntStateOf(0) }

    Box(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).onGloballyPositioned {
            rootBounds = it.boundsInWindow()
        }
    ) {
        if (rootBounds != Rect.Zero) {
            val bubbleLeft = (active.bounds.left - rootBounds.left).roundToInt()
            val bubbleRight = (active.bounds.right - rootBounds.left).roundToInt()
            val bubbleTop = (active.bounds.top - rootBounds.top).roundToInt()
            val bubbleBottom = (active.bounds.bottom - rootBounds.top).roundToInt()
            val rootW = rootBounds.width.roundToInt().coerceAtLeast(1)
            val rootH = rootBounds.height.roundToInt().coerceAtLeast(1)
            val marginPx = with(density) { 12.dp.roundToPx() }
            val gapPx = with(density) { 8.dp.roundToPx() }

            val pillX =
                if (active.outgoing)
                    (bubbleRight - pillWidthPx).coerceIn(
                        marginPx,
                        (rootW - pillWidthPx - marginPx).coerceAtLeast(marginPx),
                    )
                else
                    bubbleLeft.coerceIn(
                        marginPx,
                        (rootW - pillWidthPx - marginPx).coerceAtLeast(marginPx),
                    )

            val minY = marginPx
            val maxBottom = (rootH - pillHeightPx - marginPx).coerceAtLeast(minY)
            val desiredAboveY = bubbleTop - pillHeightPx - gapPx
            val fallbackBelowY = (bubbleBottom + gapPx).coerceIn(minY, maxBottom)
            val pillY = if (desiredAboveY >= minY) desiredAboveY else fallbackBelowY

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                border =
                    androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                    ),
                modifier =
                    Modifier.onGloballyPositioned {
                            pillWidthPx = it.size.width
                            pillHeightPx = it.size.height
                        }
                        .offset { IntOffset(pillX, pillY) },
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf("👍", "❤️", "😂", "😮", "😢", "🙏").forEach { emoji ->
                        val selected = active.reactions[active.me] == emoji
                        Box(
                            Modifier.size(44.dp)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent,
                                    CircleShape,
                                )
                                .clickable { active.react(emoji) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(emoji, fontSize = 24.sp)
                        }
                    }
                    Box(
                        Modifier.padding(start = 2.dp)
                            .size(36.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                CircleShape,
                            )
                            .clickable(
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.message_more_emoji),
                                onClick = active.openEmojiPicker,
                            )
                            .semantics {
                                contentDescription = context.getString(R.string.message_more_emoji)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            null,
                            Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
