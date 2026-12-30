package co.fallsoft.vipi.chat

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.SurfaceRequest
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.ChatThreadKind
import co.fallsoft.vipi.walkieflow.CommittedExpressCapture
import co.fallsoft.vipi.walkieflow.TriageActionKind
import co.fallsoft.vipi.walkieflow.WalkieFlowSessionState
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Bundled Floor `0` Walkie / Video Circle / `"Call me"` wiring passed into
 * [InboxRowBindingContext].
 */
internal data class InboxWalkieHooks(
    val session: WalkieFlowSessionState,
    val pipeline: WalkieAudioPipeline,
    val videoPipeline: WalkieVideoCirclePipeline,
    val onOpenCallMe: (UUID) -> Unit,
    val onStartForRow: (InboxEntry) -> Unit,
    val onStartVideoForRow: (InboxEntry, LifecycleOwner) -> Unit,
    val onCancelAudioForRow: (InboxEntry) -> Unit,
    val onCancelVideoForRow: (InboxEntry) -> Unit,
    val onCancelForRow: (InboxEntry) -> Unit,
    val onCommitForRow: (InboxEntry, CommittedExpressCapture) -> Unit,
)

/**
 * Renders a Floor `0` main inbox row wrapped with [WalkieSwipeChatRow] wired to real E2EE capture.
 */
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = vipiPalette()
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

    LaunchedEffect(swipePhase, row.key, isTrusted, rowIsGuest) {
        syncWalkiePipelinesForPhase(
            walkieHooks = walkieHooks,
            row = row,
            lifecycleOwner = lifecycleOwner,
            swipePhase = swipePhase,
            canCapture = isTrusted && !rowIsGuest,
        )
    }

    val isAudioForRow = walkieHooks.pipeline.activeTargetKey == row.key
    val isVideoForRow = walkieHooks.videoPipeline.activeTargetKey == row.key
    val liveAudioLevel = if (isAudioForRow) walkieHooks.pipeline.liveAmplitude else 0f
    val recordedElapsedMs =
        when {
            isVideoForRow && walkieHooks.videoPipeline.isRecording ->
                walkieHooks.videoPipeline.elapsedMs
            isAudioForRow && walkieHooks.pipeline.isRecording -> walkieHooks.pipeline.elapsedMs
            else -> null
        }
    val videoSurfaceRequest =
        if (isVideoForRow && swipePhase == ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE) {
            walkieHooks.videoPipeline.surfaceRequest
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
        cameraPreviewContent = {
            WalkieVideoCirclePreviewSurface(
                surfaceRequest = videoSurfaceRequest,
                fallbackTint = palette.spokenInk,
            )
        },
        modifier = modifier,
    ) {
        InboxEntryRowContent(ctx, row, meta, rowClick, callbacks.onDeleteOrLeave)
    }
}

private fun syncWalkiePipelinesForPhase(
    walkieHooks: InboxWalkieHooks,
    row: InboxEntry,
    lifecycleOwner: LifecycleOwner,
    swipePhase: ChatRowSwipePhase,
    canCapture: Boolean,
) {
    when (swipePhase) {
        ChatRowSwipePhase.EXPRESS_WALKIE_PTT -> {
            if (
                walkieHooks.videoPipeline.isActive &&
                    walkieHooks.videoPipeline.activeTargetKey == row.key
            ) {
                walkieHooks.onCancelVideoForRow(row)
            }
            if (!walkieHooks.pipeline.isRecording && canCapture) {
                walkieHooks.onStartForRow(row)
            }
        }
        ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE -> {
            if (
                walkieHooks.pipeline.isRecording && walkieHooks.pipeline.activeTargetKey == row.key
            ) {
                walkieHooks.onCancelAudioForRow(row)
            }
            if (!walkieHooks.videoPipeline.isActive && canCapture) {
                walkieHooks.onStartVideoForRow(row, lifecycleOwner)
            }
        }
        else -> {
            if (
                walkieHooks.pipeline.isRecording && walkieHooks.pipeline.activeTargetKey == row.key
            ) {
                walkieHooks.onCancelAudioForRow(row)
            }
            if (
                walkieHooks.videoPipeline.isActive &&
                    walkieHooks.videoPipeline.activeTargetKey == row.key
            ) {
                walkieHooks.onCancelVideoForRow(row)
            }
        }
    }
}

@Composable
private fun WalkieVideoCirclePreviewSurface(
    surfaceRequest: SurfaceRequest?,
    fallbackTint: Color,
) {
    if (surfaceRequest != null) {
        CameraXViewfinder(
            surfaceRequest = surfaceRequest,
            modifier = Modifier.fillMaxSize().testTag("video-circle-live-camerax"),
        )
    } else {
        Icon(
            imageVector = Icons.Outlined.Videocam,
            contentDescription = null,
            tint = fallbackTint,
            modifier = Modifier.size(28.dp).testTag("video-circle-camera-fallback"),
        )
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val pipeline = remember(scope) { WalkieAudioPipeline(scope) }
    val videoPipeline = remember(scope) { WalkieVideoCirclePipeline(scope) }
    val micPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                scope.launch {
                    snackbarHost.showSnackbar("Microphone permission required for walkie-talkie")
                }
            }
        }
    val cameraPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                scope.launch {
                    snackbarHost.showSnackbar(WalkieVideoCircleMath.CAMERA_PERMISSION_ERROR)
                }
            }
        }
    DisposableEffect(pipeline, videoPipeline, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_DESTROY -> videoPipeline.cancel()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            pipeline.cancel()
            videoPipeline.cancel()
        }
    }

    return remember(
        chat,
        scope,
        snackbarHost,
        pipeline,
        videoPipeline,
        context,
        micPermissionLauncher,
        cameraPermissionLauncher,
    ) {
        InboxWalkieHooks(
            session = WalkieFlowSessionState(),
            pipeline = pipeline,
            videoPipeline = videoPipeline,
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
            onStartVideoForRow = { row, owner ->
                val accountId = chat?.profile?.id
                if (accountId == null || !chat.ready) {
                    scope.launch {
                        snackbarHost.showSnackbar("Connect before sending a video circle")
                    }
                } else if (!videoPipeline.hasCameraPermission(context)) {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    scope.launch {
                        snackbarHost.showSnackbar(WalkieVideoCircleMath.CAMERA_PERMISSION_ERROR)
                    }
                } else {
                    videoPipeline.startRecording(
                        context = context,
                        lifecycleOwner = owner,
                        targetKey = row.key,
                        onFailure = { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
                    )
                }
            },
            onCancelAudioForRow = { row ->
                if (pipeline.activeTargetKey == row.key) pipeline.cancel()
            },
            onCancelVideoForRow = { row ->
                if (videoPipeline.activeTargetKey == row.key) videoPipeline.cancel()
            },
            onCancelForRow = { row ->
                if (pipeline.activeTargetKey == row.key) pipeline.cancel()
                if (videoPipeline.activeTargetKey == row.key) videoPipeline.cancel()
            },
            onCommitForRow = { row, capture ->
                dispatchExpressCaptureCommit(
                    mode = capture.mode,
                    onAudioPtt = {
                        if (videoPipeline.activeTargetKey == row.key) videoPipeline.cancel()
                        dispatchWalkieRowCommit(context, chat, pipeline, scope, snackbarHost, row)
                    },
                    onVideoCircle = {
                        if (pipeline.activeTargetKey == row.key) pipeline.cancel()
                        dispatchVideoCircleRowCommit(
                            context,
                            chat,
                            videoPipeline,
                            scope,
                            snackbarHost,
                            row,
                        )
                    },
                )
            },
        )
    }
}

private fun dispatchVideoCircleRowCommit(
    context: Context,
    chat: ChatSession?,
    videoPipeline: WalkieVideoCirclePipeline,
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
            videoPipeline.finishAndSendToDirect(
                chat = session,
                peer = row.thread.peer,
                repository = repo,
                workScope = session.sessionMediaScope,
                onSent = { durMs ->
                    val label = WalkieVideoCircleMath.formatDurationSeconds(durMs)
                    scope.launch {
                        snackbarHost.showSnackbar("Sent video circle ($label) to $peerName")
                    }
                },
                onError = { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
            )
        }
        is InboxGroup -> {
            val groupsSession =
                session.groups
                    ?: run {
                        videoPipeline.cancel()
                        return
                    }
            videoPipeline.finishAndSendToGroup(
                session = groupsSession,
                group = row.group,
                repository = repo,
                workScope = session.sessionMediaScope,
                onSent = { durMs ->
                    val label = WalkieVideoCircleMath.formatDurationSeconds(durMs)
                    scope.launch {
                        snackbarHost.showSnackbar(
                            "Sent video circle ($label) to ${row.group.title}"
                        )
                    }
                },
                onError = { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
            )
        }
    }
}

private fun dispatchWalkieRowCommit(
    context: Context,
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
                        Locale.getDefault().language,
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
                        Locale.getDefault().language,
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
