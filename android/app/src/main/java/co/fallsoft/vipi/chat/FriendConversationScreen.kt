package co.fallsoft.vipi.chat

import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionBrowserHost
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.rememberPracticeLanguageSwitcher
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.notifications.ReceivedMessageNotificationEffect
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.rememberWaterClock
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    val messageTooLong = text.toByteArray(Charsets.UTF_8).size > 32768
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
    val draftActions =
        remember(chat.streakVault, conversation) {
            MessageActionDraft(chat.streakVault, conversation)
        }
    val inputFocus = remember(conversation) { FocusRequester() }
    var highlight by remember(conversation) { mutableStateOf<UUID?>(null) }
    LaunchedEffect(highlight) {
        if (highlight != null) {
            delay(900)
            highlight = null
        }
    }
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
    val photoRepository =
        remember(photoOwner) {
            if (photoOwner != null) AttachmentRepository(context.applicationContext, photoOwner)
            else null
        }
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
    val lifecycle = LocalLifecycleOwner.current
    var foreground by
        remember(lifecycle) {
            mutableStateOf(lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
    val peerTyping = foreground && chat.isPeerTyping(peer)
    var composing by remember { mutableStateOf(false) }
    var showLanguageBridge by remember(peer) { mutableStateOf(false) }
    var gesturesGuideDismissed by
        remember(chat) { mutableStateOf(ChatGesturesGuideStore.isDismissed(chat.streakVault)) }
    var revealCueVisit by remember(peer) { mutableStateOf(RevealCueVisitState()) }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val composerStatusScroll = rememberScrollState()
    LaunchedEffect(peer, error, chat.notice, speech.error, messageTooLong, rejectedDraftEdit) {
        composerStatusScroll.scrollTo(0)
    }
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
    val list = rememberLazyListState()
    val motionEnabled = rememberVipiMotionEnabled()
    val messageTextInset = with(LocalDensity.current) { EmbeddedMessageVerticalPadding.roundToPx() }
    suspend fun revealNewestMessage(animateScroll: Boolean = motionEnabled) {
        revealNewestTimelineMessage(
            list = list,
            messages = { messages },
            isFollowingLatest = { followingLatest },
            messageTextInset = messageTextInset,
            motionEnabled = motionEnabled,
            animateScroll = animateScroll,
            onPositioningChanged = { positioningLatest = it },
        )
    }
    DirectTimelineScrollObservers(
        list = list,
        peer = peer,
        messages = messages,
        followingLatest = followingLatest,
        positioningLatest = positioningLatest,
        onFollowingLatestChange = { followingLatest = it },
        onRevealNewest = { animate -> revealNewestMessage(animate) },
    )
    fun refresh() =
        refreshDirectConversation(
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
    fun earlier() =
        loadEarlierTimelineMessages(
            context,
            chat,
            peer,
            list,
            messages,
            { messages = it },
            { earlierAvailable = it },
            { followingLatest = it },
            { error = it },
            unreadDigest = qol.activeDigest,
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
    ReceivedMessageNotificationEffect(
        key = peer,
        eligible = loaded && !blocked && !isMessageRequest,
        hasReceivedMessages =
            !blocked &&
                !isMessageRequest &&
                messages.any { !it.outgoing && it.state != "imported" },
        isScrolling = { list.isScrollInProgress },
        foreground = { foreground },
        onClear = { if (blocked || isMessageRequest) notificationEducation?.clearPresentation() },
        onOffer = { notificationEducation?.receivedMessageOpened(chat.name(peer)) },
        canOffer = { revealCueVisit.canOfferNotification(gestures) },
    )
    LaunchedEffect(messages.lastOrNull()?.id, jumpRevision, peerTyping) {
        // Let appended rows and IME constraints measure before choosing the tail.
        withFrameNanos {}
        if (followingLatest && messages.isNotEmpty()) revealNewestMessage()
    }
    DirectConversationMarkReadEffect(
        context = context,
        chat = chat,
        peer = peer,
        followingLatest = followingLatest,
        foreground = foreground,
        onClearNewBelow = { newMessagesBelow = 0 },
    )
    val overlayOpen = isDirectOverlayOpen(dialogs, requestDialogs, qol)
    val savedIds =
        remember(chat.revision, peer) {
            chat.streakVault?.let { SavedMessageStore.savedMessageIds(it, conversation) }.orEmpty()
        }
    DirectConversationVisibleMessagesEffect(
        chat = chat,
        peer = peer,
        list = list,
        messages = messages,
        messageTextInset = messageTextInset,
        foreground = foreground,
        overlayOpen = overlayOpen,
        isMessageRequest = isMessageRequest,
    )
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
            val hasReplyInvitation =
                hasDirectReplyInvitation(blocked, isMessageRequest, notificationEducation)
            val hasStatus =
                hasFriendConversationStatus(
                    context,
                    chat,
                    peer,
                    target,
                    downloadsEnabled,
                    hasReplyInvitation,
                    rejectedDraftEdit,
                    messageTooLong,
                    dialogs.showVoiceHelp,
                    speech,
                    error,
                    translation,
                    switcher,
                )
            fun acceptRequest() {
                chat.acceptMessageRequest(peer)
                refresh()
            }
            val metrics =
                computeFriendConversationMetrics(
                    maxHeight = maxHeight,
                    topBarHeightPx = topBarHeightPx,
                    hasMessages = messages.isNotEmpty(),
                    hasReplyInvitation = hasReplyInvitation,
                    hasStatus = hasStatus,
                )
            suspend fun finishDirectSend() {
                finishDirectSendOnComposeScope(chat::requestSynchronize, scope) {
                    list.stopScroll()
                    withFrameNanos {}
                    revealNewestMessage()
                }
            }
            fun recordDirectSendCommitted() {
                if (!blocked && !isMessageRequest)
                    notificationEducation?.committedUserSend(chat.name(peer))
                chat.composerActivity(peer, false)
                error = null
                followingLatest = true
                newMessagesBelow = 0
                qol.jumpBackAnchor = null
                jumpRevision++
                refresh()
            }
            val sendMedia: suspend (AttachmentManifest, String?, () -> Unit) -> Unit =
                { manifest, captionOverride, closePreview ->
                    sendDirectConversationMedia(
                        context,
                        chat,
                        peer,
                        manifest,
                        captionOverride,
                        text,
                        draftActions,
                        closePreview,
                        { text = "" },
                        ::recordDirectSendCommitted,
                        ::finishDirectSend,
                    )
                }
            var voiceActive by remember(chat, peer) { mutableStateOf(false) }
            val artifactsEnabled = drawerAllowed && !blocked
            val imeVisible by
                remember(keyboardInsets, viewDensity) {
                    derivedStateOf { keyboardInsets.getBottom(viewDensity) > 0 }
                }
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
                topBar = {
                    Column {
                        FriendConversationTopBar(
                            chat = chat,
                            peer = peer,
                            messages = messages,
                            source = source,
                            target = target,
                            targetUsesDefault = targetUsesDefault,
                            blocked = blocked,
                            blockBusy = dialogs.blockBusy,
                            options = dialogs.options,
                            isMessageRequest = isMessageRequest,
                            compact = metrics.compact,
                            compactBarHeight = metrics.compactBarHeight,
                            translation = translation,
                            switcher = switcher,
                            audio = audio,
                            onConversationLanguage = onConversationLanguage,
                            onUseDefaultConversationLanguage = onUseDefaultConversationLanguage,
                            onImmersionMode = onImmersionMode,
                            onTopBarHeightChanged = { topBarHeightPx = it },
                            onOpenOptions = {
                                dialogs.copyOriginImeVisible =
                                    keyboardInsets.getBottom(viewDensity) > 0
                                dialogs.copyOriginComposerFocused = composing
                                dialogs.options = true
                            },
                            onDismissOptions = { dialogs.options = false },
                            onCopyOriginal =
                                menuOption {
                                    audio?.setAutoplayEnabled(false)
                                    // A hidden keyboard must not reopen when the modal returns
                                    // focus to
                                    // the
                                    // composer. Keep its text/selection; active typing restores
                                    // normally.
                                    if (
                                        !dialogs.copyOriginImeVisible &&
                                            dialogs.copyOriginComposerFocused
                                    )
                                        focusManager.clearFocus(force = true)
                                    dialogs.chooseCopy = true
                                },
                            onOpenGesturesGuide = menuOption { dialogs.showGesturesGuide = true },
                            onOpenReport = menuOption { dialogs.chooseReport = true },
                            onOpenSecurityNumber = menuOption { dialogs.showSecurityNumber = true },
                            onOpenBlockConfirm =
                                menuOption {
                                    if (isMessageRequest) requestDialogs.confirmBlockRequest = true
                                    else dialogs.confirmBlock = true
                                },
                            onOpenDeleteChat =
                                menuOption {
                                    if (isMessageRequest) requestDialogs.confirmDeleteRequest = true
                                    else requestDialogs.confirmDeleteChat = true
                                },
                            onOpenLanguageBridge =
                                if (!isMessageRequest && !blocked) ({ showLanguageBridge = true })
                                else null,
                            onOpenMediaDrawer =
                                if (drawerAllowed) menuOption { dialogs.showMediaDrawer = true }
                                else null,
                            onOpenSearch =
                                if (drawerAllowed) menuOption { qol.showSearchSheet = true }
                                else null,
                            onOpenCallMe =
                                if (drawerAllowed && !blocked)
                                    menuOption { dialogs.showCallMeSheet = true }
                                else null,
                            plans = if (drawerAllowed && !blocked) dialogs.plans else null,
                            scope = scope,
                            onError = { error = it },
                            onBack = back,
                        )
                        voicePlayback?.let {
                            co.fallsoft.vipi.media.VoiceNoteMiniPlayerBar(controller = it)
                        }
                    }
                },
                bottomBar = {
                    if (pagerState.currentPage == ChatArtifactPage.CHAT.index) {
                        Column {
                            if (artifactsEnabled && !imeVisible && !voiceActive) {
                                ChatArtifactModeStrip(
                                    pagerState.currentPage,
                                    artifactCounts,
                                    selectArtifactPage,
                                )
                            }
                            FriendConversationComposer(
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
                                notificationEducation = notificationEducation,
                                onNotificationPermission = onNotificationPermission,
                                text = text,
                                onTextChange = { text = it },
                                loaded = loaded,
                                blocked = blocked,
                                blockBusy = dialogs.blockBusy,
                                isMessageRequest = isMessageRequest,
                                requestDialogs = requestDialogs,
                                onAcceptRequest = ::acceptRequest,
                                voiceActive = voiceActive,
                                onVoiceActiveChange = { voiceActive = it },
                                rejectedDraftEdit = rejectedDraftEdit,
                                onRejectedDraftEditChange = { rejectedDraftEdit = it },
                                messageTooLong = messageTooLong,
                                showVoiceHelp = dialogs.showVoiceHelp,
                                downloadsEnabled = downloadsEnabled,
                                error = error,
                                onErrorChange = { error = it },
                                compact = metrics.compact,
                                footerMaxHeight = metrics.footerMaxHeight,
                                minimumComposerHeight = metrics.minimumComposerHeight,
                                composerMaxHeight = metrics.composerMaxHeight,
                                composerStatusScroll = composerStatusScroll,
                                inputFocus = inputFocus,
                                onComposingChange = { composing = it },
                                onConfirmBlock = { dialogs.confirmBlock = true },
                                onShowSecurityNumber = { dialogs.showSecurityNumber = true },
                                onBack = back,
                                onBeforeSpeak = {
                                    if (audio?.enabled == true || audio?.manualMessage != null)
                                        audio.stopPlayback()
                                },
                                onOpenTabSplit =
                                    if (artifactsEnabled) ({ dialogs.openTabSplit() }) else null,
                                plans = if (artifactsEnabled) dialogs.plans else null,
                                sendMedia = sendMedia,
                                onSendText = { prepared, silent ->
                                    sendDirectConversationText(
                                        context,
                                        chat,
                                        peer,
                                        text,
                                        loaded,
                                        draftActions,
                                        prepared,
                                        silent,
                                        { text = "" },
                                        ::recordDirectSendCommitted,
                                        { error = it },
                                        ::finishDirectSend,
                                        scope,
                                    )
                                },
                            )
                        }
                    } else {
                        ChatArtifactFooterOnly(
                            pagerState.currentPage,
                            artifactCounts,
                            imeVisible,
                            selectArtifactPage,
                        )
                    }
                },
            ) { padding ->
                DirectConversationArtifactPager(
                    chat = chat,
                    peer = peer,
                    conversation = conversation,
                    pagerState = pagerState,
                    artifactsEnabled = artifactsEnabled,
                    swipeEnabled = artifactsEnabled && !voiceActive && !imeVisible && !overlayOpen,
                    motionEnabled = motionEnabled,
                    scope = scope,
                    dialogs = dialogs,
                    photoRepository = photoRepository,
                    translation = translation,
                    author = ::author,
                    onJumpFromMedia = { msgId ->
                        selectArtifactPage(ChatArtifactPage.CHAT)
                        chat.sessionHistory?.find(peer, msgId)?.let {
                            qolActions.jumpTo(it, JumpBackSource.MEDIA_DRAWER)
                        }
                    },
                    modifier = Modifier.fillMaxSize().padding(padding),
                ) {
                    DirectConversationChatPaneShell(
                        isRefreshing = userRefreshing,
                        onRefresh = {
                            syncDirectConversation(scope, chat, ::refresh) { userRefreshing = it }
                        },
                        imeVisible = imeVisible,
                        messageLineHeight = metrics.messageLineHeight,
                        loaded = loaded,
                        hasError = error != null,
                        gestures = gestures,
                        holdEducation = chat.holdEducation,
                        composing = composing,
                        deferGestureCue = list.isScrollInProgress || metrics.compact,
                        foreground = foreground && !overlayOpen,
                        onRevealCueVisibilityChanged = { revealCueVisit = revealCueVisit.seen(it) },
                    ) {
                        FriendConversationTimeline(
                            chat = chat,
                            peer = peer,
                            conversation = conversation,
                            messages = messages,
                            earlierAvailable = earlierAvailable,
                            peerTyping = peerTyping,
                            followingLatest = followingLatest,
                            newMessagesBelow = newMessagesBelow,
                            photoOwner = photoOwner,
                            photoRepository = photoRepository,
                            blocked = blocked,
                            isMessageRequest = isMessageRequest,
                            onAcceptRequest = ::acceptRequest,
                            highlight = highlight,
                            animateBackground = animateBackground,
                            waterClock = waterClock,
                            list = list,
                            translation = translation,
                            gestures = gestures,
                            audio = audio,
                            draftActions = draftActions,
                            inputFocus = inputFocus,
                            scope = scope,
                            gesturesGuideDismissed = gesturesGuideDismissed,
                            composing = composing,
                            deferGesturesBanner =
                                revealCueVisit.deferBanner(
                                    metrics.compact,
                                    foreground,
                                    overlayOpen,
                                ),
                            author = ::author,
                            onFollowingLatestChange = { followingLatest = it },
                            onJumpToLatest = {
                                followingLatest = true
                                newMessagesBelow = 0
                                qol.jumpBackAnchor = null
                                jumpRevision++
                            },
                            onLoadEarlier = ::earlier,
                            onReportMessage = dialogs::openReport,
                            onJumpToQuote = { qolActions.jumpTo(it, JumpBackSource.QUOTE_REPLY) },
                            onError = { error = it },
                            onOpenGesturesGuide = { dialogs.showGesturesGuide = true },
                            onDismissGesturesGuide = { gesturesGuideDismissed = true },
                            qol = qol,
                            qolActions = qolActions,
                            savedMessageIds = savedIds,
                            onOpenSecurityNumber = { dialogs.showSecurityNumber = true },
                            onSplitReceipt = if (artifactsEnabled) dialogs::openTabSplit else null,
                            plans = if (artifactsEnabled) dialogs.plans else null,
                        )
                    }
                }
            }
            DirectConversationOverlaysHost(
                chat,
                peer,
                conversation,
                messages,
                source,
                target,
                blocked,
                drawerAllowed,
                showLanguageBridge,
                dialogs,
                requestDialogs,
                qolActions,
                gestures,
                photoRepository,
                translation,
                switcher,
                onConversationLanguage,
                ::author,
                { showLanguageBridge = false },
                { gesturesGuideDismissed = true },
                { error = it },
                ::refresh,
                back,
                scope,
                { selectArtifactPage(ChatArtifactPage.CHAT) },
            )
        }
    }
}

private fun syncDirectConversation(
    scope: kotlinx.coroutines.CoroutineScope,
    chat: ChatSession,
    onRefresh: () -> Unit,
    setRefreshing: (Boolean) -> Unit,
) {
    scope.launch {
        setRefreshing(true)
        try {
            chat.synchronize()
            onRefresh()
        } finally {
            setRefreshing(false)
        }
    }
}

private fun isDirectOverlayOpen(
    dialogs: FriendConversationDialogState,
    requestDialogs: MessageRequestDialogState,
    qol: DirectConversationQolState,
): Boolean =
    dialogs.overlayOpen || requestDialogs.anyOpen || qol.showSearchSheet || qol.remindTarget != null

private fun hasDirectReplyInvitation(
    blocked: Boolean,
    isMessageRequest: Boolean,
    notificationEducation: ReplyNotificationEducation?,
): Boolean =
    !blocked &&
        !isMessageRequest &&
        notificationEducation?.let { it.friend != null || it.settingsUnavailable } == true

private data class RevealCueVisitState(
    val visible: Boolean = false,
    val shownThisVisit: Boolean = false,
) {
    fun seen(nowVisible: Boolean) =
        copy(visible = nowVisible, shownThisVisit = shownThisVisit || nowVisible)

    fun canOfferNotification(gestures: FullMessageGestures): Boolean =
        !visible && !shownThisVisit && !gestures.held && gestures.pressedMessageId == null

    fun deferBanner(compact: Boolean, foreground: Boolean, overlayOpen: Boolean): Boolean =
        visible || shownThisVisit || compact || !foreground || overlayOpen
}
