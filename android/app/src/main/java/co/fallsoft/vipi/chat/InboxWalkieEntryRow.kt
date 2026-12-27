package co.fallsoft.vipi.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.walkieflow.ChatThreadKind
import co.fallsoft.vipi.walkieflow.CommittedExpressCapture
import co.fallsoft.vipi.walkieflow.ExpressCaptureMode
import co.fallsoft.vipi.walkieflow.TriageActionKind
import co.fallsoft.vipi.walkieflow.WalkieFlowSessionState
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Bundled Floor `0` Walkie / `"Call me"` wiring passed cleanly into [InboxRowBindingContext]. */
internal data class InboxWalkieHooks(
    val session: WalkieFlowSessionState,
    val onOpenCallMe: (UUID) -> Unit,
    val onExpressCommitted: (CommittedExpressCapture) -> Unit,
)

/** Renders a Floor `0` main inbox row wrapped with [WalkieSwipeChatRow]. */
@Composable
internal fun WalkieInboxManagedEntryRow(
    ctx: InboxRowBindingContext,
    row: InboxEntry,
    meta: InboxRowMeta,
    callbacks: InboxRowActionCallbacks,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val walkieHooks = ctx.walkieHooks ?: return
    val isGroup = row is InboxGroup
    val peerId = (row as? InboxEntry.Direct)?.thread?.peer
    val isTrusted = if (peerId != null) ctx.chat.isTrustedLive(peerId) else true
    val rowIsGuest = ctx.isGuest || (peerId != null && ctx.chat.contacts[peerId]?.isGuest == true)
    val displayName =
        when (row) {
            is InboxEntry.Direct -> ctx.chat.name(row.thread.peer)
            is InboxGroup -> row.group.title
        }
    val controller =
        remember(walkieHooks.session, row.key) { WalkieSwipeRowController(walkieHooks.session) }
    val swipeState =
        WalkieSwipeRowUiState(
            threadId = row.key,
            displayName = displayName,
            threadKind = if (isGroup) ChatThreadKind.GROUP else ChatThreadKind.DIRECT,
            isTrusted = isTrusted,
            isGuest = rowIsGuest,
            isPinned = meta.isPinned,
            isMuted = meta.muted,
            isArchived = meta.archived,
            isUnread = meta.showsUnread,
            selectionMode = ctx.selectMode,
            supportsCallMe = !isGroup && isTrusted && !rowIsGuest,
        )
    val swipeActions =
        WalkieSwipeRowActions(
            onOpenThread = onClick,
            onCallMeTap = { if (peerId != null) walkieHooks.onOpenCallMe(peerId) },
            onExpressCommitted = walkieHooks.onExpressCommitted,
            onTriageAction = { kind ->
                when (kind) {
                    TriageActionKind.PIN -> callbacks.onTogglePin?.invoke()
                    TriageActionKind.UNREAD -> callbacks.onToggleRead()
                    TriageActionKind.MUTE -> callbacks.onToggleMute()
                    TriageActionKind.ARCHIVE -> callbacks.onToggleArchive?.invoke()
                }
            },
        )
    val rowClick: () -> Unit = {
        if (controller.settledLogicalOffsetDp != 0) {
            controller.closeSettledTray()
            ctx.onRevealedKeyChange(null)
        } else {
            onClick()
        }
    }
    WalkieSwipeChatRow(
        state = swipeState,
        actions = swipeActions,
        controller = controller,
        openRowId = ctx.revealedKey,
        onOpenRowIdChange = ctx.onRevealedKeyChange,
        modifier = modifier,
    ) {
        InboxEntryRowContent(ctx, row, meta, rowClick, callbacks.onDeleteOrLeave)
    }
}

@Composable
internal fun InboxEntryRowContent(
    ctx: InboxRowBindingContext,
    row: InboxEntry,
    meta: InboxRowMeta,
    open: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    when (row) {
        is InboxEntry.Direct ->
            InboxConversationRow(
                chat = ctx.chat,
                thread = row.thread,
                streak = ctx.streaks[row.thread.peer] ?: 0,
                chrome =
                    InboxRowChrome(
                        pinned = meta.isPinned,
                        muted = meta.muted,
                        archived = meta.archived && !ctx.isArchivedList,
                        manualUnread = meta.manualUnread,
                        selectionMode = ctx.selectMode,
                        selected = row.key in ctx.selectedKeys,
                        isNoAccount = ctx.chat.contacts[row.thread.peer]?.isGuest == true,
                        onLongClick = onLongClick,
                    ),
                open = open,
            )
        is InboxGroup ->
            InboxRow(
                id = row.group.id,
                name = row.group.title,
                unreadCount = row.unread,
                time = row.latest?.createdAt,
                streak = ctx.groupStreaks[row.group.id] ?: 0,
                group = true,
                open = open,
                chrome =
                    InboxRowChrome(
                        pinned = meta.isPinned,
                        muted = meta.muted,
                        archived = meta.archived && !ctx.isArchivedList,
                        manualUnread = meta.manualUnread,
                        selectionMode = ctx.selectMode,
                        selected = row.key in ctx.selectedKeys,
                        onLongClick = onLongClick,
                    ),
            ) {
                row.latest?.let { message ->
                    InboxMessagePreview(
                        ctx.chat,
                        ConversationRef.Group(row.group.id),
                        message.renderID,
                        message.text,
                        meta.showsUnread,
                        skipTranslation = message.hasMediaOnlyPlaceholder,
                    )
                }
                    ?: Text(
                        stringResource(R.string.groups_title),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }
    }
}

@Composable
internal fun InboxCallMeSheetHost(
    chat: ChatSession?,
    peer: UUID?,
    scope: CoroutineScope,
    snackbarHost: SnackbarHostState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    if (chat == null || peer == null) return
    CallMeSheet(
        chat = chat,
        peer = peer,
        scope = scope,
        onSent = {
            onDismiss()
            scope.launch {
                snackbarHost.showSnackbar(context.getString(R.string.callme_menu_action))
            }
        },
        onError = { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun rememberInboxWalkieHooks(
    chat: ChatSession?,
    scope: CoroutineScope,
    snackbarHost: SnackbarHostState,
    onOpenCallMe: (UUID) -> Unit,
): InboxWalkieHooks =
    remember(chat, scope, snackbarHost) {
        InboxWalkieHooks(
            session = WalkieFlowSessionState(),
            onOpenCallMe = onOpenCallMe,
            onExpressCommitted = { capture ->
                notifyExpressCommitted(scope, snackbarHost, capture)
            },
        )
    }

internal fun notifyExpressCommitted(
    scope: CoroutineScope,
    snackbarHost: SnackbarHostState,
    capture: CommittedExpressCapture,
) {
    val label =
        if (capture.mode == ExpressCaptureMode.VIDEO_CIRCLE) "Video circle" else "Walkie-talkie"
    scope.launch { snackbarHost.showSnackbar("$label ready (${capture.durationMs / 1000}s)") }
}
