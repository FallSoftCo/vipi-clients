package co.fallsoft.vipi.chat

import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.alonetime.AloneTimeSanctuaryGate
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonPolicy
import co.fallsoft.vipi.crypto.Utf8ByteBounds
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ImmersionBrowserHost
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.rememberPracticeLanguageSwitcher
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.notifications.ReceivedMessageNotificationEffect
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.rememberWaterClock
import java.util.UUID
import kotlinx.coroutines.launch

internal data class FriendConversationGuestHooks(
    val onRequestGuestClaim: () -> Unit = {},
    val onGuestStartFresh: () -> Unit = {},
    val onGuestExpiredSignIn: () -> Unit = {},
    val showAddDeveloperPrompt: Boolean = false,
    val addDeveloperBusy: Boolean = false,
    val addDeveloperError: String? = null,
    val onAddDeveloper: () -> Unit = {},
    val onSkipAddDeveloper: () -> Unit = {},
)

internal val LocalFriendConversationGuestHooks =
    androidx.compose.runtime.compositionLocalOf { FriendConversationGuestHooks() }

@Composable
private fun rememberRevealAndObserveTimeline(
    list: androidx.compose.foundation.lazy.LazyListState,
    peer: UUID,
    messages: () -> List<ChatItem>,
    isFollowingLatest: () -> Boolean,
    positioningLatest: Boolean,
    motionEnabled: Boolean,
    onFollowingLatestChange: (Boolean) -> Unit,
    onPositioningChanged: (Boolean) -> Unit,
): suspend (Boolean) -> Unit {
    val messageTextInset = with(LocalDensity.current) { EmbeddedMessageVerticalPadding.roundToPx() }
    val revealNewest: suspend (Boolean) -> Unit = { animateScroll ->
        revealNewestTimelineMessage(
            list,
            messages,
            isFollowingLatest,
            messageTextInset,
            motionEnabled,
            animateScroll,
            onPositioningChanged,
        )
    }
    DirectTimelineScrollObservers(
        list = list,
        peer = peer,
        messages = messages(),
        followingLatest = isFollowingLatest(),
        positioningLatest = positioningLatest,
        onFollowingLatestChange = onFollowingLatestChange,
        onRevealNewest = { animate -> revealNewest(animate) },
    )
    return revealNewest
}

@Composable
private fun rememberDirectPhotoRepository(
    context: android.content.Context,
    photoOwner: UUID?,
): AttachmentRepository? =
    remember(photoOwner) {
        if (photoOwner != null) AttachmentRepository(context.applicationContext, photoOwner)
        else null
    }

@Composable
private fun rememberLifecycleResumedState(lifecycle: androidx.lifecycle.LifecycleOwner) =
    remember(lifecycle) {
        mutableStateOf(lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

@Composable
private fun ResetScrollOnKeys(
    scrollState: androidx.compose.foundation.ScrollState,
    vararg keys: Any?,
) {
    LaunchedEffect(*keys) { scrollState.scrollTo(0) }
}

private suspend fun finishDirectSendAndReveal(
    requestSync: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    list: androidx.compose.foundation.lazy.LazyListState,
    reveal: suspend () -> Unit,
) {
    finishDirectSendOnComposeScope(requestSync, scope) {
        list.stopScroll()
        withFrameNanos {}
        reveal()
    }
}

private fun commitDirectSendFeedback(
    chat: ChatSession,
    peer: UUID,
    canOfferReplyNotification: Boolean,
    notificationEducation: ReplyNotificationEducation?,
    clearError: () -> Unit,
    resetToLatest: () -> Unit,
    refresh: () -> Unit,
) {
    if (canOfferReplyNotification) notificationEducation?.committedUserSend(chat.name(peer))
    chat.composerActivity(peer, false)
    clearError()
    resetToLatest()
    refresh()
}

private data class DirectTextSendEnv(
    val context: android.content.Context,
    val chat: ChatSession,
    val peer: UUID,
    val loaded: Boolean,
    val draftActions: MessageActionDraft,
    val scope: kotlinx.coroutines.CoroutineScope,
    val inFlight: androidx.compose.runtime.MutableState<Boolean>,
    val currentText: () -> String,
    val clearText: () -> Unit,
    val onCommitted: () -> Unit,
    val onError: (String?) -> Unit,
    val onFinish: suspend () -> Unit,
)

private fun buildDirectTextSender(
    env: DirectTextSendEnv
): (co.fallsoft.vipi.immersion.FullMessageTranslation?, EtiquetteSendSelection) -> Unit =
    { prepared, etiquetteSelection ->
        launchGuardedDirectSend(env.scope, env.inFlight) {
            sendDirectConversationText(
                env.context,
                env.chat,
                env.peer,
                env.currentText(),
                env.loaded,
                env.draftActions,
                prepared,
                etiquetteSelection,
                env.clearText,
                env.onCommitted,
                env.onError,
                env.onFinish,
            )
        }
    }

@Composable
private fun rememberImeVisible(
    keyboardInsets: WindowInsets,
    viewDensity: androidx.compose.ui.unit.Density,
): androidx.compose.runtime.State<Boolean> =
    remember(keyboardInsets, viewDensity) {
        derivedStateOf { keyboardInsets.getBottom(viewDensity) > 0 }
    }

private fun buildDirectMediaSender(
    context: android.content.Context,
    chat: ChatSession,
    peer: UUID,
    draftActions: MessageActionDraft,
    currentText: () -> String,
    clearText: () -> Unit,
    onCommitted: () -> Unit,
    onFinish: suspend () -> Unit,
): suspend (AttachmentManifest, String?, () -> Unit) -> Unit =
    { manifest, captionOverride, closePreview ->
        sendDirectConversationMedia(
            context,
            chat,
            peer,
            manifest,
            captionOverride,
            currentText(),
            draftActions,
            closePreview,
            clearText,
            onCommitted,
            onFinish,
        )
    }

@Composable
private fun DirectChatModeStripSlot(
    visible: Boolean,
    page: Int,
    counts: ChatArtifactCounts,
    onSelectPage: (ChatArtifactPage) -> Unit,
    compact: Boolean,
) {
    if (visible) DirectChatModeStrip(page, counts, onSelectPage, compact)
}

@Composable
internal fun FriendConversationScreen(
    chat: ChatSession,
    peer: UUID,
    source: String = "en",
    animateBackground: Boolean = true,
    waterClock: WaterClock = rememberWaterClock(),
    onConversationLanguage: ((String) -> Unit)? = null,
    onUseDefaultConversationLanguage: (() -> Unit)? = null,
    onImmersionMode: ((ImmersionMode) -> Unit)? = null,
    notificationEducation: ReplyNotificationEducation? = null,
    onNotificationPermission: () -> Unit = {},
    downloadsEnabled: Boolean = true,
    pendingJumpMessageId: UUID? = null,
    onConsumeJumpMessage: () -> Unit = {},
    back: () -> Unit,
) {
    var messages by remember(peer) { mutableStateOf<List<ChatItem>>(emptyList()) }
    var text by remember(peer) { mutableStateOf("") }
    var error by remember(peer) { mutableStateOf<String?>(null) }
    var rejectedDraftEdit by remember(peer) { mutableStateOf(false) }
    val messageTooLong = remember(text) { Utf8ByteBounds.exceeds(text, 32768) }
    val sendEnqueueInFlight = remember(peer) { mutableStateOf(false) }
    var earlierAvailable by remember(peer) { mutableStateOf(false) }
    var loaded by remember(peer) { mutableStateOf(false) }
    var userRefreshing by remember(peer) { mutableStateOf(false) }
    val dialogs = remember(peer) { FriendConversationDialogState() }
    val qol = remember(peer) { DirectConversationQolState() }
    var followingLatest by rememberSaveable(peer) { mutableStateOf(true) }
    var positioningLatest by remember(peer) { mutableStateOf(false) }
    var newMessagesBelow by remember(peer) { mutableIntStateOf(0) }
    var jumpRevision by remember(peer) { mutableIntStateOf(0) }
    val conversation = remember(peer) { ConversationRef.Direct(peer) }
    val draftActions = rememberDeferredActionDraft(chat, peer, conversation)
    val inputFocus = remember(conversation) { FocusRequester() }
    var highlight by rememberDirectHighlight(conversation)
    val self = stringResource(R.string.message_self)
    val unknown = stringResource(R.string.message_unknown_author)
    fun author(id: UUID) =
        when (id) {
            chat.profile?.id -> self
            peer -> chat.name(peer)
            else -> unknown
        }
    val target = chat.targetLanguage(conversation)
    val targetUsesDefault = chat.usesDefaultLanguage(conversation)
    LaunchedEffect(chat, peer) {
        chat.visitedConversation = true
        chat.activateConversation(conversation)
    }
    val blocked = peer in chat.blockedPeers
    val isMessageRequest = chat.isMessageRequest(peer)
    val drawerAllowed =
        remember(chat.revision, peer, isMessageRequest, messages.isEmpty()) {
            !isMessageRequest && (messages.isEmpty() || chat.isTrustedLive(peer))
        }
    val requestDialogs = remember(peer) { MessageRequestDialogState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val photoOwner = chat.profile?.id
    val photoRepository = rememberDirectPhotoRepository(context, photoOwner)
    val focusManager = LocalFocusManager.current
    val translation = chat.translationFor(conversation)
    val switcher = rememberPracticeLanguageSwitcher(source, downloadsEnabled, translation)
    val (gestures, speech, warmups, audio) =
        rememberDirectConversationMediaControllers(
            context,
            chat,
            peer,
            source,
            target,
            downloadsEnabled,
            translation,
            dialogs,
            scope,
        )
    val gestureCoach = rememberBoundGestureDiscoveryCoach(gestures)
    val deepStuckTracker = remember(peer) { DeepImmersionStuckTracker() }
    val lifecycle = LocalLifecycleOwner.current
    var foreground by rememberLifecycleResumedState(lifecycle)
    val peerTyping = foreground && chat.isPeerTyping(peer)
    var composing by remember { mutableStateOf(false) }
    var showLanguageBridge by remember(peer) { mutableStateOf(false) }
    var revealCueVisit by remember(peer) { mutableStateOf(RevealCueVisitState()) }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    var horizonCollapseTrigger by remember(peer) { mutableIntStateOf(0) }
    val (voiceCallController, rawInChatCall) = rememberInChatCallState(chat, peer)
    val inChatCall =
        rawInChatCall?.copy(onOpenSecurityNumber = { dialogs.showSecurityNumber = true })
    val composerStatusScroll = rememberScrollState()
    ResetScrollOnKeys(
        composerStatusScroll,
        peer,
        error,
        chat.notice,
        speech.error,
        messageTooLong,
        rejectedDraftEdit,
    )
    DirectConversationLifecycleEffects(
        chat = chat,
        peer = peer,
        lifecycle = lifecycle,
        audio = audio,
        speech = speech,
        gestures = gestures,
        translation = translation,
        warmups = warmups,
        notificationEducation = notificationEducation,
        onForegroundChange = { foreground = it },
        onVoiceHelpDismiss = { dialogs.showVoiceHelp = false },
    )
    val latestForeground by rememberUpdatedState(foreground)
    val latestBlocked by rememberUpdatedState(blocked)
    val latestIsMessageRequest by rememberUpdatedState(isMessageRequest)
    DisposableEffect(chat, peer, qol, context) {
        val walkieOwner = Any()
        chat.observeIncomingWalkies(walkieOwner, peer) { msgId, body, attachments, isSilent ->
            val allowed =
                WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                    text = body,
                    attachments = attachments,
                    isOutgoing = false,
                    isForeground = latestForeground,
                    isVoiceCallActive = CallAudioArbitration.isVoiceCallActive,
                    isSanctuaryBlocked =
                        !AloneTimeSanctuaryGate.shouldAllowIncoming(
                            context = context,
                            peerId = peer.toString(),
                            nowMs = chat.effectiveServerNowMs,
                        ),
                    isMessageRequest = latestIsMessageRequest,
                    isBlocked = latestBlocked,
                    isSilent = isSilent,
                    messageId = msgId,
                    playedIds = qol.playedWalkieIds.snapshot(),
                )
            if (allowed && qol.playedWalkieIds.markPlayed(msgId)) {
                qol.autoPlayVoiceMessageId = msgId
                qol.autoPlayVoiceTrigger++
            }
        }
        onDispose { chat.removeIncomingWalkieObserver(walkieOwner) }
    }
    val list = rememberLazyListState()
    LaunchedEffect(list.isScrollInProgress) {
        if (list.isScrollInProgress) horizonCollapseTrigger++
    }
    val motionEnabled = rememberVipiMotionEnabled()
    val revealNewestMessage =
        rememberRevealAndObserveTimeline(
            list,
            peer,
            { messages },
            { followingLatest },
            positioningLatest,
            motionEnabled,
            { followingLatest = it },
            { positioningLatest = it },
        )
    fun refresh() {
        scope.launch {
            refreshDirectConversationAsync(
                context,
                chat,
                peer,
                qol,
                messages,
                DirectRefreshFlags(loaded, followingLatest, foreground, isMessageRequest, blocked),
                { messages = it },
                { newMessagesBelow += it },
                { draft, earlier ->
                    text = draft
                    earlierAvailable = earlier
                    loaded = true
                },
                { error = it },
            )
        }
    }
    val earlier =
        rememberLoadEarlierTimelineAction(
            context,
            chat,
            peer,
            list,
            scope,
            { messages },
            { messages = it },
            { earlierAvailable = it },
            { followingLatest = it },
            { error = it },
            { qol.activeDigest },
        )
    val qolActions =
        rememberDirectQolActions(
            context,
            chat,
            peer,
            conversation,
            qol,
            list,
            loaded,
            pendingJumpMessageId,
            onConsumeJumpMessage,
            followingLatest,
            { followingLatest = it },
            { messages },
            { messages = it },
            { earlierAvailable = it },
            { highlight = it },
            {
                followingLatest = true
                newMessagesBelow = 0
                jumpRevision++
            },
            motionEnabled,
            scope,
        )
    DirectConversationOpenEffects(
        context = context,
        chat = chat,
        peer = peer,
        source = source,
        target = target,
        translation = translation,
        switcher = switcher,
        onRefresh = ::refresh,
        onBlockBusyChange = { dialogs.blockBusy = it },
        onError = { error = it },
    )
    LaunchedEffect(chat.revision) { refresh() }
    val canOfferReplyNotification =
        shouldOfferDirectReplyNotificationPrompt(blocked, isMessageRequest, chat.isGuest)
    ReceivedMessageNotificationEffect(
        key = peer,
        eligible = loaded && canOfferReplyNotification,
        hasReceivedMessages =
            canOfferReplyNotification && messages.any { !it.outgoing && it.state != "imported" },
        isScrolling = { list.isScrollInProgress },
        foreground = { foreground },
        onClear = { if (!canOfferReplyNotification) notificationEducation?.clearPresentation() },
        onOffer = { notificationEducation?.receivedMessageOpened(chat.name(peer)) },
        canOffer = { revealCueVisit.canOfferNotification(gestures) },
    )
    LaunchedEffect(messages.lastOrNull()?.id, jumpRevision, peerTyping) {
        // Let appended rows and IME constraints measure before choosing the tail.
        withFrameNanos {}
        if (followingLatest && messages.isNotEmpty()) revealNewestMessage(motionEnabled)
    }
    val overlayOpen = isDirectOverlayOpen(dialogs, requestDialogs, qol)
    val savedIds = rememberSavedMessageIds(chat.streakVault, chat.revision, conversation)
    DirectConversationVisibilityAndReadEffects(
        context,
        chat,
        peer,
        list,
        messages,
        followingLatest,
        foreground,
        overlayOpen,
        isMessageRequest,
    ) {
        newMessagesBelow = 0
    }
    val voicePlayback = co.fallsoft.vipi.media.LocalVoiceNotePlaybackController.current
    ImmersionBrowserHost(
        sourceLanguage = source,
        targetLanguage = target,
        translation = translation,
        speech = speech,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val viewDensity = LocalDensity.current
            val keyboardInsets = WindowInsets.ime
            val bubbleFailures = audio?.failures?.values?.toList().orEmpty()
            val hasStatus = rejectedDraftEdit || messageTooLong
            fun acceptRequest() {
                chat.acceptMessageRequest(peer)
                refresh()
            }
            val metrics =
                computeFriendConversationMetrics(
                    maxHeight,
                    topBarHeightPx,
                    messages.isNotEmpty(),
                    hasReplyInvitation = false,
                    hasStatus = hasStatus,
                    maxWidth = maxWidth,
                )
            val finishDirectSend: suspend () -> Unit = {
                finishDirectSendAndReveal(chat::requestSynchronize, scope, list) {
                    revealNewestMessage(motionEnabled)
                }
            }
            fun resetToLatestAndJump() {
                followingLatest = true
                newMessagesBelow = 0
                qol.jumpBackAnchor = null
                jumpRevision++
            }
            fun recordDirectSendCommitted() {
                deepStuckTracker.recordReplySent()
                commitDirectSendFeedback(
                    chat,
                    peer,
                    canOfferReplyNotification,
                    notificationEducation,
                    { error = null },
                    ::resetToLatestAndJump,
                    ::refresh,
                )
            }
            val sendHandlers =
                buildDirectSendHandlers(
                    DirectSendHandlersEnv(
                        context = context,
                        chat = chat,
                        peer = peer,
                        loaded = loaded,
                        draftActions = draftActions,
                        scope = scope,
                        sendEnqueueInFlight = sendEnqueueInFlight,
                        readText = { text },
                        clearText = { text = "" },
                        onCommitted = ::recordDirectSendCommitted,
                        onError = { error = it },
                        finishDirectSend = finishDirectSend,
                    )
                )
            val sendText = sendHandlers.first
            val sendMedia = sendHandlers.second
            var voiceActive by remember(chat, peer) { mutableStateOf(false) }
            val artifactsEnabled = drawerAllowed && !blocked && !chat.isGuest
            val localGuestOutgoingCount = rememberLocalGuestOutgoingCount(messages, chat.isGuest)
            val imeVisible by rememberImeVisible(keyboardInsets, viewDensity)
            val artifactPager =
                rememberChatArtifactPagerController(
                    chat.streakVault,
                    conversation,
                    chat.revision,
                    artifactsEnabled,
                    pendingJumpMessageId,
                    focusManager,
                    scope,
                    motionEnabled,
                )
            val pagerState = artifactPager.pagerState
            val artifactCounts = artifactPager.counts
            val selectArtifactPage: (ChatArtifactPage) -> Unit = artifactPager::select
            fun menuOption(action: () -> Unit): () -> Unit = {
                dialogs.options = false
                action()
            }
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets =
                    WindowInsets.systemBars.only(ConversationWindowInsets.scaffoldSides),
                bottomBar = {
                    DirectConversationBottomBarHost(
                        DirectBottomBarHostInput(
                            page = pagerState.currentPage,
                            counts = artifactCounts,
                            showStrip =
                                artifactsEnabled &&
                                    inChatCall == null &&
                                    !imeVisible &&
                                    !voiceActive &&
                                    !(metrics.landscapeCompact && composing),
                            onSelectPage = selectArtifactPage,
                            chat = chat,
                            peer = peer,
                            photoOwner = photoOwner,
                            photoRepository = photoRepository,
                            source = source,
                            target = target,
                            translation = translation,
                            switcher = switcher,
                            speech = speech,
                            warmups = warmups,
                            draftActions = draftActions,
                            author = ::author,
                            text = text,
                            loaded = loaded,
                            blocked = blocked,
                            dialogs = dialogs,
                            isMessageRequest = isMessageRequest,
                            requestDialogs = requestDialogs,
                            voiceActive = voiceActive,
                            rejectedDraftEdit = rejectedDraftEdit,
                            messageTooLong = messageTooLong,
                            downloadsEnabled = downloadsEnabled,
                            error = error,
                            bubbleFailures = bubbleFailures,
                            localGuestOutgoingCount = localGuestOutgoingCount,
                            metrics = metrics,
                            composerStatusScroll = composerStatusScroll,
                            inputFocus = inputFocus,
                            onTextChange = { text = it },
                            onVoiceActiveChange = { voiceActive = it },
                            onRejectedDraftEditChange = { rejectedDraftEdit = it },
                            onErrorChange = { error = it },
                            onComposingChange = { composing = it },
                            sendMedia = sendMedia,
                            sendText = sendText,
                            onNotificationPermission = onNotificationPermission,
                            onAcceptRequest = ::acceptRequest,
                            back = back,
                            audio = audio,
                            artifactsEnabled = artifactsEnabled,
                            imeVisible = imeVisible,
                            voiceCallController = voiceCallController,
                            inChatCall = inChatCall?.call,
                        )
                    )
                },
            ) { padding ->
                val topBarHeightDp = with(viewDensity) { topBarHeightPx.toDp() }
                val onChatPage = pagerState.currentPage == ChatArtifactPage.CHAT.index
                val deepHeaderTooltip =
                    rememberDirectDeepHeaderTooltip(
                        DirectDeepHeaderTooltipParams(
                            messages,
                            source,
                            target,
                            isMessageRequest,
                            blocked,
                            deepStuckTracker,
                            gestures,
                            translation,
                            metrics.compact,
                            imeVisible,
                            onChatPage,
                            onImmersionMode,
                        ) {
                            audio?.stopPlayback()
                            onImmersionMode?.invoke(ImmersionMode.NEW_WORD)
                        }
                    )
                val overlapTopDp = computeDirectOverlapTopDp(onChatPage, inChatCall, topBarHeightDp)
                Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
                    DirectConversationMainPane(
                        topBar =
                            DirectMainPaneTopBar(
                                FriendTopBarContext(
                                    chat,
                                    peer,
                                    messages,
                                    source,
                                    target,
                                    targetUsesDefault,
                                    translation,
                                    switcher,
                                    audio,
                                    if (drawerAllowed && !blocked) dialogs.plans else null,
                                    scope,
                                ),
                                FriendTopBarState(
                                    blocked,
                                    dialogs.blockBusy,
                                    dialogs.options,
                                    isMessageRequest,
                                    metrics.compact,
                                    metrics.compactBarHeight,
                                    horizonCollapseTrigger,
                                    inChatCall,
                                    deepHeaderTooltip,
                                ),
                                DirectTopBarMenuEnv(
                                    dialogs,
                                    requestDialogs,
                                    qol,
                                    keyboardInsets,
                                    viewDensity,
                                    composing,
                                    audio,
                                    focusManager,
                                    isMessageRequest,
                                    blocked,
                                    drawerAllowed,
                                ),
                                FriendTopBarActions(
                                    onConversationLanguage,
                                    onUseDefaultConversationLanguage,
                                    onImmersionMode,
                                    { topBarHeightPx = it },
                                    { error = it },
                                    back,
                                ),
                                voicePlayback,
                                ::menuOption,
                                topBarHeightDp,
                                overlapTopDp,
                                voiceCallController,
                            ),
                        pager =
                            DirectMainPanePager(
                                pagerState,
                                artifactsEnabled,
                                artifactsEnabled && !voiceActive && !imeVisible && !overlayOpen,
                                motionEnabled,
                                selectArtifactPage,
                                userRefreshing,
                                {
                                    syncDirectConversation(scope, chat, ::refresh) {
                                        userRefreshing = it
                                    }
                                },
                                metrics.messageLineHeight,
                                loaded,
                                error != null,
                                list.isScrollInProgress || metrics.compact,
                                foreground && !overlayOpen,
                                { revealCueVisit = revealCueVisit.seen(it) },
                                gestureCoach,
                                speech,
                                downloadsEnabled,
                                errorText = error,
                                showVoiceHelp = dialogs.showVoiceHelp,
                                notificationEducation = notificationEducation,
                                onNotificationPermission = onNotificationPermission,
                                onClearError = { error = null },
                            ),
                        timelineData =
                            FriendTimelineData(
                                chat,
                                peer,
                                conversation,
                                messages,
                                earlierAvailable,
                                photoOwner,
                                photoRepository,
                                translation,
                                gestures,
                                audio,
                                draftActions,
                                ::author,
                            ),
                        timelineState =
                            FriendTimelineState(
                                peerTyping,
                                followingLatest,
                                newMessagesBelow,
                                blocked,
                                isMessageRequest,
                                highlight,
                                animateBackground,
                                composing,
                                revealCueVisit.deferBanner(
                                    metrics.compact,
                                    foreground,
                                    overlayOpen,
                                ),
                                savedIds,
                            ),
                        timelineHost =
                            FriendTimelineHost(
                                waterClock,
                                list,
                                inputFocus,
                                scope,
                                qol,
                                qolActions,
                                if (artifactsEnabled) dialogs.plans else null,
                            ),
                        timelineActions =
                            FriendTimelineActions(
                                ::acceptRequest,
                                { followingLatest = it },
                                ::resetToLatestAndJump,
                                earlier,
                                dialogs::openReport,
                                { qolActions.jumpTo(it, JumpBackSource.QUOTE_REPLY) },
                                { error = it },
                                { dialogs.showSecurityNumber = true },
                                if (artifactsEnabled) dialogs::openTabSplit else null,
                            ),
                        tooltipState =
                            DirectTooltipChromeState(
                                source,
                                target,
                                deepHeaderTooltip.visible,
                                imeVisible,
                                pagerState.currentPage == ChatArtifactPage.CHAT.index,
                                voiceActive,
                            ),
                    )
                }
            }
            DirectConversationTrailingOverlays(
                DirectTrailingOverlaysParams(
                    chat,
                    peer,
                    conversation,
                    messages,
                    source,
                    target,
                    blocked,
                    isMessageRequest,
                    drawerAllowed,
                    showLanguageBridge,
                    dialogs,
                    requestDialogs,
                    qol,
                    qolActions,
                    gestures,
                    speech,
                    photoRepository,
                    translation,
                    switcher,
                    audio,
                    onConversationLanguage,
                    ::author,
                    { showLanguageBridge = false },
                    { showLanguageBridge = true },
                    { error = it },
                    ::refresh,
                    back,
                    scope,
                    { selectArtifactPage(ChatArtifactPage.CHAT) },
                    { dialogs.showContactProfile = false },
                )
            )
        }
    }
}

private data class DirectDeepHeaderTooltipParams(
    val messages: List<ChatItem>,
    val source: String,
    val target: String,
    val isMessageRequest: Boolean,
    val blocked: Boolean,
    val tracker: DeepImmersionStuckTracker,
    val gestures: co.fallsoft.vipi.immersion.FullMessageGestures,
    val translation: co.fallsoft.vipi.immersion.ConversationTranslation?,
    val compact: Boolean,
    val imeVisible: Boolean,
    val onChatPage: Boolean,
    val onImmersionMode: ((ImmersionMode) -> Unit)?,
    val onSwitchToShallow: () -> Unit,
)

@Composable
private fun rememberDirectDeepHeaderTooltip(
    p: DirectDeepHeaderTooltipParams
): DeepImmersionHeaderTooltipState {
    val hasForeign =
        remember(p.messages, p.source, p.target) {
            findLatestDirectGestureTooltipMessageId(
                messages = p.messages,
                sourceLanguage = p.source,
                targetLanguage = p.target,
                isMessageRequest = p.isMessageRequest,
                blocked = p.blocked,
            ) != null
        }
    return rememberDeepImmersionHeaderTooltipState(
        tracker = p.tracker,
        gestures = p.gestures,
        deepModeActive = p.translation?.mode == ImmersionMode.FULL_MESSAGES,
        blocked = p.blocked,
        isMessageRequest = p.isMessageRequest,
        compact = p.compact,
        hasImmersionModeAction = p.onImmersionMode != null,
        hasVisibleForeignMessage = hasForeign && !p.imeVisible && p.onChatPage,
        onSwitchToShallow = p.onSwitchToShallow,
    )
}

private fun computeDirectOverlapTopDp(
    onChatPage: Boolean,
    inChatCall: InChatCallHorizonState?,
    topBarHeightDp: androidx.compose.ui.unit.Dp,
): androidx.compose.ui.unit.Dp =
    if (onChatPage && inChatCall?.call?.sessionState != CallSessionState.INSTANT_CLIPS) {
        (topBarHeightDp - ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP.dp).coerceAtLeast(0.dp)
    } else {
        topBarHeightDp
    }

private data class DirectSendHandlersEnv(
    val context: android.content.Context,
    val chat: ChatSession,
    val peer: UUID,
    val loaded: Boolean,
    val draftActions: MessageActionDraft,
    val scope: kotlinx.coroutines.CoroutineScope,
    val sendEnqueueInFlight: androidx.compose.runtime.MutableState<Boolean>,
    val readText: () -> String,
    val clearText: () -> Unit,
    val onCommitted: () -> Unit,
    val onError: (String?) -> Unit,
    val finishDirectSend: suspend () -> Unit,
)

private fun buildDirectSendHandlers(
    env: DirectSendHandlersEnv
): Pair<
    (co.fallsoft.vipi.immersion.FullMessageTranslation?, EtiquetteSendSelection) -> Unit,
    suspend (AttachmentManifest, String?, () -> Unit) -> Unit,
> {
    val sendText =
        buildDirectTextSender(
            DirectTextSendEnv(
                env.context,
                env.chat,
                env.peer,
                env.loaded,
                env.draftActions,
                env.scope,
                env.sendEnqueueInFlight,
                env.readText,
                env.clearText,
                env.onCommitted,
                env.onError,
                env.finishDirectSend,
            )
        )
    val sendMedia =
        buildDirectMediaSender(
            env.context,
            env.chat,
            env.peer,
            env.draftActions,
            env.readText,
            env.clearText,
            env.onCommitted,
            env.finishDirectSend,
        )
    return sendText to sendMedia
}

private data class DirectBottomBarHostInput(
    val page: Int,
    val counts: ChatArtifactCounts,
    val showStrip: Boolean,
    val onSelectPage: (ChatArtifactPage) -> Unit,
    val chat: ChatSession,
    val peer: UUID,
    val photoOwner: UUID?,
    val photoRepository: AttachmentRepository?,
    val source: String,
    val target: String,
    val translation: co.fallsoft.vipi.immersion.ConversationTranslation?,
    val switcher: co.fallsoft.vipi.immersion.PracticeLanguageSwitcher,
    val speech: co.fallsoft.vipi.speech.SpeechPlayback,
    val warmups: Map<String, String>,
    val draftActions: MessageActionDraft,
    val author: (UUID) -> String,
    val text: String,
    val loaded: Boolean,
    val blocked: Boolean,
    val dialogs: FriendConversationDialogState,
    val isMessageRequest: Boolean,
    val requestDialogs: MessageRequestDialogState,
    val voiceActive: Boolean,
    val rejectedDraftEdit: Boolean,
    val messageTooLong: Boolean,
    val downloadsEnabled: Boolean,
    val error: String?,
    val bubbleFailures: Collection<String>,
    val localGuestOutgoingCount: Int,
    val metrics: FriendConversationLayoutMetrics,
    val composerStatusScroll: androidx.compose.foundation.ScrollState,
    val inputFocus: FocusRequester,
    val onTextChange: (String) -> Unit,
    val onVoiceActiveChange: (Boolean) -> Unit,
    val onRejectedDraftEditChange: (Boolean) -> Unit,
    val onErrorChange: (String?) -> Unit,
    val onComposingChange: (Boolean) -> Unit,
    val sendMedia: suspend (AttachmentManifest, String?, () -> Unit) -> Unit,
    val sendText:
        (co.fallsoft.vipi.immersion.FullMessageTranslation?, EtiquetteSendSelection) -> Unit,
    val onNotificationPermission: () -> Unit,
    val onAcceptRequest: () -> Unit,
    val back: () -> Unit,
    val audio: co.fallsoft.vipi.speech.ConversationAutoplay?,
    val artifactsEnabled: Boolean,
    val imeVisible: Boolean,
    val voiceCallController: VoiceCallController,
    val inChatCall: ActiveVoiceCallState?,
)

@Composable
private fun DirectConversationBottomBarHost(p: DirectBottomBarHostInput) {
    DirectChatBottomBar(
        page = p.page,
        counts = p.counts,
        showStrip = p.showStrip,
        onSelectPage = p.onSelectPage,
        composerContext =
            FriendComposerContext(
                p.chat,
                p.peer,
                p.photoOwner,
                p.photoRepository,
                p.source,
                p.target,
                p.translation,
                p.switcher,
                p.speech,
                p.warmups,
                p.draftActions,
                p.author,
            ),
        composerState =
            FriendComposerState(
                p.text,
                p.loaded,
                p.blocked,
                p.dialogs.blockBusy,
                p.isMessageRequest,
                p.requestDialogs,
                p.voiceActive,
                p.rejectedDraftEdit,
                p.messageTooLong,
                p.dialogs.showVoiceHelp,
                p.downloadsEnabled,
                p.error,
                p.bubbleFailures,
                p.localGuestOutgoingCount,
            ),
        composerLayout =
            FriendComposerLayout(
                p.metrics.compact,
                p.metrics.footerMaxHeight,
                p.metrics.minimumComposerHeight,
                p.metrics.composerMaxHeight,
                p.composerStatusScroll,
                p.inputFocus,
                imeVisible = p.imeVisible,
            ),
        inputActions =
            FriendComposerInputActions(
                p.onTextChange,
                p.onVoiceActiveChange,
                p.onRejectedDraftEditChange,
                p.onErrorChange,
                p.onComposingChange,
                p.sendMedia,
                p.sendText,
            ),
        navActions =
            FriendComposerNavActions(
                p.onNotificationPermission,
                p.onAcceptRequest,
                { p.dialogs.confirmBlock = true },
                { p.dialogs.showSecurityNumber = true },
                p.back,
                {
                    if (p.audio?.enabled == true || p.audio?.manualMessage != null)
                        p.audio.stopPlayback()
                },
                if (p.artifactsEnabled) ({ p.dialogs.openTabSplit() }) else null,
            ),
        extras =
            DirectBottomBarExtras(
                imeVisible = p.imeVisible,
                compact = p.metrics.landscapeCompact,
                plans = if (p.artifactsEnabled) p.dialogs.plans else null,
                voiceCallController = p.voiceCallController,
                inChatCall = p.inChatCall,
            ),
    )
}

private data class DirectTrailingOverlaysParams(
    val chat: ChatSession,
    val peer: UUID,
    val conversation: ConversationRef.Direct,
    val messages: List<ChatItem>,
    val source: String,
    val target: String,
    val blocked: Boolean,
    val isMessageRequest: Boolean,
    val drawerAllowed: Boolean,
    val showLanguageBridge: Boolean,
    val dialogs: FriendConversationDialogState,
    val requestDialogs: MessageRequestDialogState,
    val qol: DirectConversationQolState,
    val qolActions: DirectQolActions,
    val gestures: co.fallsoft.vipi.immersion.FullMessageGestures,
    val speech: co.fallsoft.vipi.speech.SpeechPlayback?,
    val photoRepository: AttachmentRepository?,
    val translation: co.fallsoft.vipi.immersion.ConversationTranslation?,
    val switcher: co.fallsoft.vipi.immersion.PracticeLanguageSwitcher,
    val audio: co.fallsoft.vipi.speech.ConversationAutoplay?,
    val onConversationLanguage: ((String) -> Unit)?,
    val author: (UUID) -> String,
    val onDismissLanguageBridge: () -> Unit,
    val onOpenLanguageBridge: () -> Unit,
    val onError: (String?) -> Unit,
    val onRefresh: () -> Unit,
    val onBack: () -> Unit,
    val scope: kotlinx.coroutines.CoroutineScope,
    val onSelectChatPage: () -> Unit,
    val onDismissContactProfile: () -> Unit,
)

@Composable
private fun DirectConversationTrailingOverlays(p: DirectTrailingOverlaysParams) {
    DirectConversationOverlaysHost(
        p.chat,
        p.peer,
        p.conversation,
        p.messages,
        p.source,
        p.target,
        p.blocked,
        p.drawerAllowed,
        p.showLanguageBridge,
        p.dialogs,
        p.requestDialogs,
        p.qolActions,
        p.gestures,
        p.photoRepository,
        p.translation,
        p.switcher,
        p.onConversationLanguage,
        p.author,
        p.onDismissLanguageBridge,
        p.onError,
        p.onRefresh,
        p.onBack,
        p.scope,
        p.onSelectChatPage,
    )
    if (p.dialogs.showContactProfile) {
        DirectContactProfileHost(
            DirectContactProfileParams(
                p.chat,
                p.peer,
                p.conversation,
                p.messages,
                p.source,
                p.target,
                p.blocked,
                p.isMessageRequest,
                p.drawerAllowed,
                p.dialogs,
                p.requestDialogs,
                p.qol,
                p.translation,
                p.switcher,
                p.onConversationLanguage,
                p.onOpenLanguageBridge,
                p.onError,
                p.onDismissContactProfile,
            )
        )
    }
    ChatGrammarOverlayHost(p.gestures, p.speech, p.target, p.audio)
}

private data class DirectMainPaneTopBar(
    val topBarContext: FriendTopBarContext,
    val topBarState: FriendTopBarState,
    val menuEnv: DirectTopBarMenuEnv,
    val actions: FriendTopBarActions,
    val voicePlayback: co.fallsoft.vipi.media.VoiceNotePlaybackController?,
    val menuOption: (() -> Unit) -> () -> Unit,
    val topBarHeightDp: androidx.compose.ui.unit.Dp,
    val overlapTopDp: androidx.compose.ui.unit.Dp,
    val voiceCallController: VoiceCallController,
)

private data class DirectMainPanePager(
    val pagerState: androidx.compose.foundation.pager.PagerState,
    val artifactsEnabled: Boolean,
    val swipeEnabled: Boolean,
    val motionEnabled: Boolean,
    val selectArtifactPage: (ChatArtifactPage) -> Unit,
    val userRefreshing: Boolean,
    val onRefresh: () -> Unit,
    val messageLineHeight: androidx.compose.ui.unit.Dp,
    val loaded: Boolean,
    val hasError: Boolean,
    val deferGestureCue: Boolean,
    val foreground: Boolean,
    val onRevealCueVisibilityChanged: (Boolean) -> Unit,
    val gestureCoach: GestureDiscoveryCoach,
    val speech: co.fallsoft.vipi.speech.SpeechPlayback?,
    val downloadsEnabled: Boolean,
    val errorText: String? = null,
    val showVoiceHelp: Boolean = false,
    val notificationEducation: ReplyNotificationEducation? = null,
    val onNotificationPermission: () -> Unit = {},
    val onClearError: () -> Unit = {},
)

@Composable
private fun BoxScope.DirectConversationMainPane(
    topBar: DirectMainPaneTopBar,
    pager: DirectMainPanePager,
    timelineData: FriendTimelineData,
    timelineState: FriendTimelineState,
    timelineHost: FriendTimelineHost,
    timelineActions: FriendTimelineActions,
    tooltipState: DirectTooltipChromeState,
) {
    val dialogs = topBar.menuEnv.dialogs
    val inChatCall = topBar.topBarState.inChatCall
    DirectConversationTopBarSlot(
        topBarContext = topBar.topBarContext,
        topBarState = topBar.topBarState,
        menuEnv = topBar.menuEnv,
        actions = topBar.actions,
        voicePlayback = topBar.voicePlayback,
        onOpenLanguageBridge = { dialogs.showContactProfile = true },
        menuOption = topBar.menuOption,
        modifier = Modifier.align(Alignment.TopCenter).zIndex(0f),
    )
    if (inChatCall?.call?.sessionState == CallSessionState.INSTANT_CLIPS) {
        Box(
            Modifier.fillMaxSize()
                .padding(top = topBar.topBarHeightDp, start = 16.dp, end = 16.dp)
                .zIndex(1f)
        ) {
            InstantClipsSection(call = inChatCall.call, controller = topBar.voiceCallController)
        }
        return
    }
    DirectConversationArtifactPager(
        chat = timelineData.chat,
        peer = timelineData.peer,
        conversation = timelineData.conversation,
        pagerState = pager.pagerState,
        artifactsEnabled = pager.artifactsEnabled,
        swipeEnabled = pager.swipeEnabled,
        motionEnabled = pager.motionEnabled,
        scope = timelineHost.scope,
        dialogs = dialogs,
        photoRepository = timelineData.photoRepository,
        translation = timelineData.translation,
        author = timelineData.author,
        onJumpFromMedia = { msgId ->
            pager.selectArtifactPage(ChatArtifactPage.CHAT)
            timelineData.chat.sessionHistory?.find(timelineData.peer, msgId)?.let {
                timelineHost.qolActions?.jumpTo(it, JumpBackSource.MEDIA_DRAWER)
            }
        },
        modifier = Modifier.fillMaxSize().padding(top = topBar.overlapTopDp).zIndex(1f),
    ) {
        DirectConversationChatPaneShell(
            isRefreshing = pager.userRefreshing,
            onRefresh = pager.onRefresh,
            imeVisible = tooltipState.imeVisible,
            messageLineHeight = pager.messageLineHeight,
            loaded = pager.loaded,
            hasError = pager.hasError,
            gestures = timelineData.gestures,
            holdEducation = timelineData.chat.holdEducation,
            composing = timelineState.composing,
            deferGestureCue = pager.deferGestureCue,
            foreground = pager.foreground,
            onRevealCueVisibilityChanged = pager.onRevealCueVisibilityChanged,
        ) {
            val floatingAction =
                rememberDirectFloatingChatAction(
                    DirectFloatingActionEnv(
                        chat = timelineData.chat,
                        peer = timelineData.peer,
                        source = tooltipState.nativeLanguageCode,
                        target = tooltipState.targetLanguageCode,
                        translation = timelineData.translation,
                        switcher = topBar.topBarContext.switcher,
                        speech = pager.speech,
                        downloadsEnabled = pager.downloadsEnabled,
                        showVoiceHelp = pager.showVoiceHelp,
                        errorText = pager.errorText,
                        blocked = timelineState.blocked,
                        isMessageRequest = timelineState.isMessageRequest,
                        imeVisible = tooltipState.imeVisible,
                        notificationEducation = pager.notificationEducation,
                        onNotificationPermission = pager.onNotificationPermission,
                        onBack = topBar.actions.onBack,
                        onShowSecurityNumber = timelineActions.onOpenSecurityNumber,
                        onClearError = pager.onClearError,
                    )
                )
            DirectConversationTimelineWithTooltips(
                pager.gestureCoach,
                timelineData,
                timelineState,
                timelineHost,
                timelineActions,
                tooltipState,
                speech = pager.speech,
                downloadsEnabled = pager.downloadsEnabled,
                suppressVoicePill = inChatCall != null,
                floatingAction = floatingAction,
            )
        }
    }
}

internal fun shouldOfferDirectReplyNotificationPrompt(
    blocked: Boolean,
    isMessageRequest: Boolean,
    isGuest: Boolean,
): Boolean = !blocked && !isMessageRequest && !isGuest
