package co.fallsoft.vipi.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MarkChatRead
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.media.LocalSwipeExclusionRegistry
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.abs

internal const val INBOX_SWIPE_ACTION_WIDTH_DP = 76f

internal data class InboxRowActionCallbacks(
    val onTogglePin: (() -> Unit)? = null,
    val onToggleRead: () -> Unit,
    val onToggleMute: () -> Unit,
    val onToggleArchive: (() -> Unit)? = null,
    val onDeleteOrLeave: () -> Unit,
)

private data class SwipeButtonSpec(
    val label: String,
    val icon: ImageVector,
    val container: Color,
    val content: Color,
    val tag: String,
    val onClick: () -> Unit,
)

internal fun clampInboxSwipeLogicalOffset(
    rawLogicalDx: Float,
    maxLeadingPx: Float,
    maxTrailingPx: Float,
): Float = rawLogicalDx.coerceIn(-maxTrailingPx, maxLeadingPx)

internal fun settleInboxSwipeOffset(
    logicalOffsetPx: Float,
    maxLeadingPx: Float,
    maxTrailingPx: Float,
): Float =
    when {
        maxLeadingPx > 0f && logicalOffsetPx >= maxLeadingPx * 0.4f -> maxLeadingPx
        maxTrailingPx > 0f && logicalOffsetPx <= -maxTrailingPx * 0.4f -> -maxTrailingPx
        else -> 0f
    }

internal fun resolveSettledRowOffset(
    selectionMode: Boolean,
    revealedHere: Boolean,
    dragOffsetPx: Float,
    maxLeadingPx: Float,
    maxTrailingPx: Float,
): Float =
    if (selectionMode || !revealedHere) 0f
    else settleInboxSwipeOffset(dragOffsetPx, maxLeadingPx, maxTrailingPx)

private class InboxSwipeDragState(
    val rowKey: String,
    val maxLeadingPx: Float,
    val maxTrailingPx: Float,
    val settledOffsetPx: Float,
    val revealedKey: String?,
    val selectionMode: Boolean,
    val onRevealedKeyChange: (String?) -> Unit,
    val onDragStateChange: (Boolean, Float) -> Unit,
)

private fun settleAndCommitSwipe(state: InboxSwipeDragState, offsetPx: Float): Float {
    val settled = settleInboxSwipeOffset(offsetPx, state.maxLeadingPx, state.maxTrailingPx)
    state.onDragStateChange(false, settled)
    state.onRevealedKeyChange(if (settled != 0f) state.rowKey else null)
    return settled
}

private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.trackInboxSwipeGesture(
    down: androidx.compose.ui.input.pointer.PointerInputChange,
    rtl: Boolean,
    view: android.view.View,
    startOffset: Float,
    latestState: () -> InboxSwipeDragState,
) {
    var engaged = false
    var finishedCleanly = false
    var armed = abs(startOffset) > 0f
    var currentOffset = startOffset
    try {
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
            val dx = logicalSwipeDeltaX(change.position.x, down.position.x, rtl)
            val dy = abs(change.position.y - down.position.y)
            val timedOut =
                change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
            if (!engaged && ((dy > viewConfiguration.touchSlop && dy >= abs(dx)) || timedOut)) {
                break
            }
            val cur = latestState()
            if (!engaged && abs(dx) >= viewConfiguration.touchSlop * 1.5f && abs(dx) > dy * 1.4f) {
                engaged = true
                cur.onDragStateChange(true, currentOffset)
                if (cur.revealedKey != null && cur.revealedKey != cur.rowKey) {
                    cur.onRevealedKeyChange(null)
                }
            }
            if (!change.pressed) {
                if (engaged) {
                    change.consume()
                    currentOffset = settleAndCommitSwipe(cur, currentOffset)
                }
                finishedCleanly = true
                break
            }
            if (engaged) {
                currentOffset =
                    clampInboxSwipeLogicalOffset(
                        startOffset + dx,
                        cur.maxLeadingPx,
                        cur.maxTrailingPx,
                    )
                val nextArmed =
                    settleInboxSwipeOffset(currentOffset, cur.maxLeadingPx, cur.maxTrailingPx) != 0f
                if (nextArmed && !armed) VipiHaptics.swipeThresholdArm(view)
                armed = nextArmed
                cur.onDragStateChange(true, currentOffset)
                change.consume()
            }
        }
    } finally {
        val cur = latestState()
        if (engaged && !finishedCleanly) {
            currentOffset = settleAndCommitSwipe(cur, currentOffset)
        } else {
            cur.onDragStateChange(false, currentOffset)
        }
    }
}

private fun Modifier.inboxRowSwipeGesture(
    state: InboxSwipeDragState,
    rtl: Boolean,
    view: android.view.View,
    exclusions: co.fallsoft.vipi.media.SwipeExclusionRegistry?,
    coordinatesProvider: () -> LayoutCoordinates?,
): Modifier = composed {
    val latestState by rememberUpdatedState(state)
    pointerInput(state.rowKey, rtl, exclusions, state.selectionMode) {
        if (latestState.selectionMode) return@pointerInput
        val edgeMarginPx = 28.dp.toPx()
        val windowWidth = view.rootView.width.toFloat()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val pos =
                coordinatesProvider()?.takeIf { it.isAttached }?.localToWindow(down.position)
                    ?: return@awaitEachGesture
            if (isSwipeStartExcluded(pos, edgeMarginPx, windowWidth, exclusions)) {
                return@awaitEachGesture
            }
            val startState = latestState
            val startOffset =
                if (startState.revealedKey == startState.rowKey) startState.settledOffsetPx else 0f
            trackInboxSwipeGesture(down, rtl, view, startOffset) { latestState }
        }
    }
}

/**
 * Two-way swipe-to-reveal wrapper for inbox rows (leading pull: Pin/Unpin + Read/Unread; trailing
 * pull: Mute/Unmute + Archive/Unarchive; NO swipe-to-delete) plus a long-press context menu and
 * TalkBack custom accessibility actions.
 */
@Composable
internal fun InboxRowSwipeActions(
    rowKey: String,
    isGroup: Boolean,
    meta: InboxRowMeta,
    revealedKey: String?,
    onRevealedKeyChange: (String?) -> Unit,
    selectionMode: Boolean,
    actions: InboxRowActionCallbacks,
    modifier: Modifier = Modifier,
    content: @Composable (onLongClick: (() -> Unit)?) -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val view = LocalView.current
    val exclusions = LocalSwipeExclusionRegistry.current
    val motionEnabled = rememberVipiMotionEnabled()
    var menuOpen by remember(rowKey) { mutableStateOf(false) }

    val leadingSpecs = buildLeadingSwipeSpecs(rowKey, meta, actions)
    val trailingSpecs = buildTrailingSwipeSpecs(rowKey, meta, actions)
    val actionWidthDp = INBOX_SWIPE_ACTION_WIDTH_DP.dp
    val maxLeadingPx = with(density) { (actionWidthDp * leadingSpecs.size).toPx() }
    val maxTrailingPx = with(density) { (actionWidthDp * trailingSpecs.size).toPx() }

    var dragging by remember(rowKey) { mutableStateOf(false) }
    var dragOffsetPx by remember(rowKey) { mutableFloatStateOf(0f) }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(revealedKey, selectionMode) {
        if (selectionMode && revealedKey == rowKey) onRevealedKeyChange(null)
        if (revealedKey != rowKey && !dragging) dragOffsetPx = 0f
    }

    val settledOffsetPx =
        resolveSettledRowOffset(
            selectionMode = selectionMode,
            revealedHere = revealedKey == rowKey,
            dragOffsetPx = dragOffsetPx,
            maxLeadingPx = maxLeadingPx,
            maxTrailingPx = maxTrailingPx,
        )
    val animatedLogicalOffsetPx by
        animateFloatAsState(
            targetValue = if (dragging) dragOffsetPx else settledOffsetPx,
            animationSpec = if (dragging) snap() else VipiMotion.snappySpec(motionEnabled),
            label = "inbox-row-swipe-offset",
        )
    val currentRevealedKey by rememberUpdatedState(revealedKey)
    val currentOnReveal by rememberUpdatedState(onRevealedKeyChange)
    val dragState =
        InboxSwipeDragState(
            rowKey = rowKey,
            maxLeadingPx = maxLeadingPx,
            maxTrailingPx = maxTrailingPx,
            settledOffsetPx = settledOffsetPx,
            revealedKey = currentRevealedKey,
            selectionMode = selectionMode,
            onRevealedKeyChange = { currentOnReveal(it) },
            onDragStateChange = { isDragging, nextOffset ->
                dragging = isDragging
                dragOffsetPx = nextOffset
            },
        )
    val customA11yActions = buildRowCustomActions(isGroup, meta, actions)
    val closeAndRun: (() -> Unit) -> Unit = { fn ->
        onRevealedKeyChange(null)
        dragOffsetPx = 0f
        fn()
    }
    val openMenu: (() -> Unit)? =
        if (selectionMode) null
        else {
            {
                VipiHaptics.reactionMenuOpen(view)
                onRevealedKeyChange(null)
                dragOffsetPx = 0f
                menuOpen = true
            }
        }

    Box(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clipToBounds()
            .onGloballyPositioned { coordinates = it }
            .semantics { if (!selectionMode) customActions = customA11yActions }
            .inboxRowSwipeGesture(dragState, rtl, view, exclusions) { coordinates }
    ) {
        if (animatedLogicalOffsetPx > 0.5f && leadingSpecs.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.CenterStart).fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leadingSpecs.forEach { spec ->
                    SwipeActionPaneButton(spec, actionWidthDp) { closeAndRun(spec.onClick) }
                }
            }
        }
        if (animatedLogicalOffsetPx < -0.5f && trailingSpecs.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                trailingSpecs.forEach { spec ->
                    SwipeActionPaneButton(spec, actionWidthDp) { closeAndRun(spec.onClick) }
                }
            }
        }
        Box(
            Modifier.fillMaxWidth()
                .graphicsLayer {
                    translationX = if (rtl) -animatedLogicalOffsetPx else animatedLogicalOffsetPx
                }
                .background(
                    if (abs(animatedLogicalOffsetPx) > 0.5f) MaterialTheme.colorScheme.surface
                    else Color.Transparent
                )
        ) {
            content(openMenu)
            InboxRowContextMenu(
                expanded = menuOpen,
                isGroup = isGroup,
                meta = meta,
                actions = actions,
                onDismiss = { menuOpen = false },
            )
        }
    }
}

@Composable
private fun buildLeadingSwipeSpecs(
    rowKey: String,
    meta: InboxRowMeta,
    actions: InboxRowActionCallbacks,
): List<SwipeButtonSpec> {
    val colors = MaterialTheme.colorScheme
    val out = mutableListOf<SwipeButtonSpec>()
    actions.onTogglePin?.let { onPin ->
        out +=
            SwipeButtonSpec(
                label =
                    stringResource(
                        if (meta.isPinned) R.string.inbox_action_unpin
                        else R.string.inbox_action_pin
                    ),
                icon = Icons.Outlined.PushPin,
                container = colors.tertiaryContainer,
                content = colors.onTertiaryContainer,
                tag = "inbox-swipe-pin-$rowKey",
                onClick = onPin,
            )
    }
    out +=
        SwipeButtonSpec(
            label =
                stringResource(
                    if (meta.showsUnread) R.string.inbox_action_read_short
                    else R.string.inbox_action_unread_short
                ),
            icon =
                if (meta.showsUnread) Icons.Outlined.MarkChatRead
                else Icons.Outlined.MarkChatUnread,
            container = colors.primaryContainer,
            content = colors.onPrimaryContainer,
            tag = "inbox-swipe-read-$rowKey",
            onClick = actions.onToggleRead,
        )
    return out
}

@Composable
private fun buildTrailingSwipeSpecs(
    rowKey: String,
    meta: InboxRowMeta,
    actions: InboxRowActionCallbacks,
): List<SwipeButtonSpec> {
    val colors = MaterialTheme.colorScheme
    val out = mutableListOf<SwipeButtonSpec>()
    out +=
        SwipeButtonSpec(
            label =
                stringResource(
                    if (meta.muted) R.string.call_action_unmute else R.string.call_action_mute
                ),
            icon =
                if (meta.muted) Icons.Outlined.NotificationsActive
                else Icons.Outlined.NotificationsOff,
            container = colors.secondaryContainer,
            content = colors.onSecondaryContainer,
            tag = "inbox-swipe-mute-$rowKey",
            onClick = actions.onToggleMute,
        )
    actions.onToggleArchive?.let { onArchive ->
        out +=
            SwipeButtonSpec(
                label =
                    stringResource(
                        if (meta.archived) R.string.inbox_action_unarchive
                        else R.string.inbox_action_archive
                    ),
                icon = if (meta.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                container = colors.surfaceVariant,
                content = colors.onSurfaceVariant,
                tag = "inbox-swipe-archive-$rowKey",
                onClick = onArchive,
            )
    }
    return out
}

@Composable
private fun SwipeActionPaneButton(spec: SwipeButtonSpec, width: Dp, onClick: () -> Unit) {
    Column(
        Modifier.width(width)
            .fillMaxHeight()
            .background(spec.container)
            .testTag(spec.tag)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(
            spec.icon,
            contentDescription = null,
            tint = spec.content,
            modifier = Modifier.size(20.dp),
        )
        Text(
            spec.label,
            style = MaterialTheme.typography.labelSmall,
            color = spec.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun buildRowCustomActions(
    isGroup: Boolean,
    meta: InboxRowMeta,
    actions: InboxRowActionCallbacks,
): List<CustomAccessibilityAction> {
    val list = mutableListOf<CustomAccessibilityAction>()
    val pinLabel =
        stringResource(
            if (meta.isPinned) R.string.inbox_action_unpin else R.string.inbox_action_pin
        )
    val readLabel =
        stringResource(
            if (meta.showsUnread) R.string.inbox_action_mark_read
            else R.string.inbox_action_mark_unread
        )
    val muteLabel =
        stringResource(if (meta.muted) R.string.call_action_unmute else R.string.call_action_mute)
    val archiveLabel =
        stringResource(
            if (meta.archived) R.string.inbox_action_unarchive else R.string.inbox_action_archive
        )
    val deleteLabel =
        stringResource(if (isGroup) R.string.group_leave_action else R.string.delete_chat_action)
    actions.onTogglePin?.let { fn ->
        list +=
            CustomAccessibilityAction(pinLabel) {
                fn()
                true
            }
    }
    list +=
        CustomAccessibilityAction(readLabel) {
            actions.onToggleRead()
            true
        }
    list +=
        CustomAccessibilityAction(muteLabel) {
            actions.onToggleMute()
            true
        }
    actions.onToggleArchive?.let { fn ->
        list +=
            CustomAccessibilityAction(archiveLabel) {
                fn()
                true
            }
    }
    list +=
        CustomAccessibilityAction(deleteLabel) {
            actions.onDeleteOrLeave()
            true
        }
    return list
}

@Composable
private fun InboxRowContextMenu(
    expanded: Boolean,
    isGroup: Boolean,
    meta: InboxRowMeta,
    actions: InboxRowActionCallbacks,
    onDismiss: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        actions.onTogglePin?.let { onPin ->
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (meta.isPinned) R.string.inbox_action_unpin
                            else R.string.inbox_action_pin
                        )
                    )
                },
                leadingIcon = { Icon(Icons.Outlined.PushPin, null) },
                onClick = {
                    onDismiss()
                    onPin()
                },
            )
        }
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(
                        if (meta.showsUnread) R.string.inbox_action_mark_read
                        else R.string.inbox_action_mark_unread
                    )
                )
            },
            leadingIcon = {
                Icon(
                    if (meta.showsUnread) Icons.Outlined.MarkChatRead
                    else Icons.Outlined.MarkChatUnread,
                    null,
                )
            },
            onClick = {
                onDismiss()
                actions.onToggleRead()
            },
        )
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(
                        if (meta.muted) R.string.call_action_unmute else R.string.call_action_mute
                    )
                )
            },
            leadingIcon = {
                Icon(
                    if (meta.muted) Icons.Outlined.NotificationsActive
                    else Icons.Outlined.NotificationsOff,
                    null,
                )
            },
            onClick = {
                onDismiss()
                actions.onToggleMute()
            },
        )
        actions.onToggleArchive?.let { onArchive ->
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (meta.archived) R.string.inbox_action_unarchive
                            else R.string.inbox_action_archive
                        )
                    )
                },
                leadingIcon = {
                    Icon(
                        if (meta.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                        null,
                    )
                },
                onClick = {
                    onDismiss()
                    onArchive()
                },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(
                        if (isGroup) R.string.group_leave_action else R.string.delete_chat_action
                    ),
                    color = MaterialTheme.colorScheme.error,
                )
            },
            leadingIcon = {
                Icon(
                    if (isGroup) Icons.AutoMirrored.Outlined.ExitToApp
                    else Icons.Outlined.DeleteOutline,
                    null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            onClick = {
                onDismiss()
                actions.onDeleteOrLeave()
            },
        )
    }
}
