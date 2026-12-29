package co.fallsoft.vipi.chat

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.ChatThreadKind
import co.fallsoft.vipi.walkieflow.CommittedExpressCapture
import co.fallsoft.vipi.walkieflow.TriageActionKind
import co.fallsoft.vipi.walkieflow.WalkieFlowSessionState
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Bundled Floor `0` Walkie / `"Call me"` wiring passed cleanly into [InboxRowBindingContext]. */
internal data class InboxWalkieHooks(
    val session: WalkieFlowSessionState,
    val pipeline: WalkieAudioPipeline,
    val onOpenCallMe: (UUID) -> Unit,
    val onStartForRow: (InboxEntry) -> Unit,
    val onCancelForRow: (InboxEntry) -> Unit,
    val onCommitForRow: (InboxEntry, CommittedExpressCapture) -> Unit,
)

/** Renders a Floor `0` main inbox row wrapped with [WalkieSwipeChatRow] wired to real mic E2EE. */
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
    val swipePhase = controller.gestureState.phase
    val isWalkieActive =
        swipePhase == ChatRowSwipePhase.EXPRESS_WALKIE_PTT ||
            swipePhase == ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE

    LaunchedEffect(isWalkieActive, row.key) {
        if (isWalkieActive && !walkieHooks.pipeline.isRecording && isTrusted && !rowIsGuest) {
            walkieHooks.onStartForRow(row)
        } else if (
            !isWalkieActive &&
                walkieHooks.pipeline.isRecording &&
                walkieHooks.pipeline.activeTargetKey == row.key
        ) {
            walkieHooks.onCancelForRow(row)
        }
    }

    val isPipelineForRow = walkieHooks.pipeline.activeTargetKey == row.key
    val liveAudioLevel = if (isPipelineForRow) walkieHooks.pipeline.liveAmplitude else 0f
    val recordedElapsedMs =
        if (isPipelineForRow && walkieHooks.pipeline.isRecording) {
            walkieHooks.pipeline.elapsedMs
        } else null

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
            liveAudioLevel = liveAudioLevel,
            recordedElapsedMs = recordedElapsedMs,
        )
    val swipeActions =
        WalkieSwipeRowActions(
            onOpenThread = onClick,
            onCallMeTap = { if (peerId != null) walkieHooks.onOpenCallMe(peerId) },
            onExpressCommitted = { capture -> walkieHooks.onCommitForRow(row, capture) },
            onExpressCancelled = { walkieHooks.onCancelForRow(row) },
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
): InboxWalkieHooks {
    val context = LocalContext.current.applicationContext
    val pipeline = remember(scope) { WalkieAudioPipeline(scope) }
    val micPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                scope.launch {
                    snackbarHost.showSnackbar("Microphone permission required for walkie-talkie")
                }
            }
        }
    DisposableEffect(pipeline) { onDispose { pipeline.cancel() } }

    return remember(chat, scope, snackbarHost, pipeline, context, micPermissionLauncher) {
        InboxWalkieHooks(
            session = WalkieFlowSessionState(),
            pipeline = pipeline,
            onOpenCallMe = onOpenCallMe,
            onStartForRow = { row ->
                val accountId = chat?.profile?.id
                if (accountId == null || !chat.ready) {
                    scope.launch { snackbarHost.showSnackbar("Connect before sending a walkie") }
                } else if (!pipeline.hasMicPermission(context)) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    pipeline.startRecording(
                        context = context,
                        accountId = accountId,
                        targetKey = row.key,
                        onFailure = { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
                    )
                }
            },
            onCancelForRow = { row ->
                if (pipeline.activeTargetKey == row.key) pipeline.cancel()
            },
            onCommitForRow = { row, _ ->
                dispatchWalkieRowCommit(context, chat, pipeline, scope, snackbarHost, row)
            },
        )
    }
}

private fun dispatchWalkieRowCommit(
    context: android.content.Context,
    chat: ChatSession?,
    pipeline: WalkieAudioPipeline,
    scope: CoroutineScope,
    snackbarHost: SnackbarHostState,
    row: InboxEntry,
) {
    val session = chat ?: return
    val accountId = session.profile?.id ?: return
    val repo = AttachmentRepository(context, accountId)
    when (row) {
        is InboxEntry.Direct -> {
            val peerName = session.name(row.thread.peer)
            val ref = ConversationRef.Direct(row.thread.peer)
            val candidateLanguages =
                listOfNotNull(
                        session.targetLanguage(ref),
                        session.translationFor(ref)?.source,
                        java.util.Locale.getDefault().language,
                    )
                    .filter { it.isNotBlank() }
            pipeline.finishAndSendToDirect(
                chat = session,
                peer = row.thread.peer,
                repository = repo,
                workScope = session.sessionMediaScope,
                onSent = { durMs ->
                    val label = WalkieAudioMath.formatDurationSeconds(durMs)
                    scope.launch { snackbarHost.showSnackbar("Sent walkie ($label) to $peerName") }
                },
                onError = { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
                context = context,
                candidateLanguageCodes = candidateLanguages,
            )
        }
        is InboxGroup -> {
            val groupsSession =
                session.groups
                    ?: run {
                        pipeline.cancel()
                        return
                    }
            val ref = ConversationRef.Group(row.group.id)
            val candidateLanguages =
                listOfNotNull(
                        session.targetLanguage(ref),
                        session.translationFor(ref)?.source,
                        java.util.Locale.getDefault().language,
                    )
                    .filter { it.isNotBlank() }
            pipeline.finishAndSendToGroup(
                session = groupsSession,
                group = row.group,
                repository = repo,
                workScope = session.sessionMediaScope,
                onSent = { durMs ->
                    val label = WalkieAudioMath.formatDurationSeconds(durMs)
                    scope.launch {
                        snackbarHost.showSnackbar("Sent walkie ($label) to ${row.group.title}")
                    }
                },
                onError = { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
                context = context,
                candidateLanguageCodes = candidateLanguages,
            )
        }
    }
}
