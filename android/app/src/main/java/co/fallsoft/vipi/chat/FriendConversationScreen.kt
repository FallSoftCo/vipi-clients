package co.fallsoft.vipi.chat

import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageGestureCue
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionBrowserHost
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.RememberNeuralVoiceHotReload
import co.fallsoft.vipi.immersion.rememberPracticeLanguageSwitcher
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.notifications.ReceivedMessageNotificationEffect
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.rememberWaterClock
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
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
    val gestures =
        remember(chat, peer, source, target) {
            FullMessageGestures().also {
                it.mode = translation?.mode ?: ImmersionMode.NEW_WORD
                it.actions.reactionCornerOpens = ReactionCornerHintStore.openCount(chat.streakVault)
                it.actions.onOverlayOpened = {
                    it.actions.reactionCornerOpens =
                        ReactionCornerHintStore.recordOpen(chat.streakVault)
                }
            }
        }
    val speech =
        remember(chat, peer, source, target, downloadsEnabled) {
            SpeechPlayback(
                context,
                target,
                scope,
                autoDownloadNeuralVoice = downloadsEnabled,
                allowCellularNeuralVoice = false,
            )
        }
    val warmups = remember(source, target) { mapOf(source to "1", target to "1") }
    RememberNeuralVoiceHotReload(target, speech, warmups)
    val audio =
        remember(translation, speech) {
            translation?.let {
                ConversationAutoplay(it, speech, scope) { dialogs.showVoiceHelp = true }
            }
        }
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
    var revealCueVisible by remember { mutableStateOf(false) }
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
    fun refresh() {
        try {
            val current = chat.messages(peer)
            val ids = current.map { it.id }.toSet()
            if (loaded && !followingLatest)
                newMessagesBelow += current.count { incoming ->
                    !incoming.outgoing && messages.none { it.id == incoming.id }
                }
            messages = (current + messages.filter { it.id !in ids }).sortedBy { it.cursor }
            if (!loaded) {
                text = chat.compose(peer)
                earlierAvailable = current.size == 50
                loaded = true
                qol.captureUnreadIfNeeded(
                    messages,
                    chat.threads.firstOrNull { it.peer == peer }?.unread ?: 0,
                    chat.profile?.id,
                    isMessageRequest,
                    blocked,
                )
            }
            if (followingLatest) chat.markRead(peer)
        } catch (_: Exception) {
            error = context.getString(R.string.chat_saved_open_failed)
        }
    }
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
    )
    LaunchedEffect(messages.lastOrNull()?.id, jumpRevision, peerTyping) {
        // Let appended rows and IME constraints measure before choosing the tail.
        withFrameNanos {}
        if (followingLatest && messages.isNotEmpty()) revealNewestMessage()
    }
    LaunchedEffect(followingLatest) {
        if (followingLatest) {
            newMessagesBelow = 0
            chat.markRead(peer)
        }
    }
    val overlayOpen =
        dialogs.overlayOpen ||
            requestDialogs.anyOpen ||
            qol.showSearchSheet ||
            qol.remindTarget != null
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
                !blocked &&
                    !isMessageRequest &&
                    notificationEducation?.let { it.friend != null || it.settingsUnavailable } ==
                        true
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
                list.stopScroll()
                withFrameNanos {}
                revealNewestMessage()
                chat.synchronize()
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
            fun menuOption(action: () -> Unit): () -> Unit = {
                dialogs.options = false
                action()
            }
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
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
                            dialogs.copyOriginImeVisible = keyboardInsets.getBottom(viewDensity) > 0
                            dialogs.copyOriginComposerFocused = composing
                            dialogs.options = true
                        },
                        onDismissOptions = { dialogs.options = false },
                        onCopyOriginal =
                            menuOption {
                                audio?.setAutoplayEnabled(false)
                                // A hidden keyboard must not reopen when the modal returns focus to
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
                            if (drawerAllowed) menuOption { qol.showSearchSheet = true } else null,
                        onOpenCallMe =
                            if (drawerAllowed && !blocked)
                                menuOption { dialogs.showCallMeSheet = true }
                            else null,
                        plans = if (drawerAllowed && !blocked) dialogs.plans else null,
                        scope = scope,
                        onError = { error = it },
                        onBack = back,
                    )
                },
                bottomBar = {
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
                            if (audio?.enabled == true || audio?.manualMessage != null) {
                                audio.stopPlayback()
                            }
                        },
                        onOpenTabSplit =
                            if (drawerAllowed && !blocked) ({ dialogs.openTabSplit() }) else null,
                        plans = if (drawerAllowed && !blocked) dialogs.plans else null,
                        sendMedia = sendMedia,
                        onSendText = { prepared, silent ->
                            if (!loaded) return@FriendConversationComposer
                            try {
                                chat.sendWithFeatures(
                                    text,
                                    peer,
                                    draftActions.forSend(text),
                                    preparedTranslation = prepared,
                                    silent = silent,
                                )
                                draftActions.clear()
                                text = ""
                                recordDirectSendCommitted()
                                scope.launch { finishDirectSend() }
                            } catch (failure: Exception) {
                                error = ChatSession.explanation(context, failure)
                            }
                        },
                    )
                },
            ) { padding ->
                PullToRefreshBox(
                    isRefreshing = userRefreshing,
                    onRefresh = {
                        scope.launch {
                            userRefreshing = true
                            try {
                                chat.synchronize()
                                refresh()
                            } finally {
                                userRefreshing = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize().padding(padding),
                ) {
                    Column(Modifier.fillMaxSize()) {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            // Below one complete reading line plus the existing list/bubble
                            // insets, the IME owns this viewport. Keep the list state outside
                            // this branch and restore it when typing ends; never paint a strip.
                            val showTranscript =
                                keyboardInsets.getBottom(viewDensity) == 0 ||
                                    maxHeight >=
                                        metrics.messageLineHeight +
                                            36.dp +
                                            EmbeddedMessageVerticalPadding * 2
                            if (!showTranscript)
                                Box(
                                    Modifier.fillMaxSize().testTag("conversation-compact-composing")
                                )
                            // A saved history index must not be measured against a temporary
                            // empty list while the encrypted rows hydrate after recreation.
                            if (showTranscript && !loaded && error == null)
                                CircularProgressIndicator(Modifier.align(Alignment.Center))
                            if (showTranscript && loaded) {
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
                                        revealCueVisible ||
                                            metrics.compact ||
                                            !foreground ||
                                            overlayOpen,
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
                                    onJumpToQuote = {
                                        qolActions.jumpTo(it, JumpBackSource.QUOTE_REPLY)
                                    },
                                    onError = { error = it },
                                    onOpenGesturesGuide = { dialogs.showGesturesGuide = true },
                                    onDismissGesturesGuide = { gesturesGuideDismissed = true },
                                    qol = qol,
                                    qolActions = qolActions,
                                    savedMessageIds = savedIds,
                                    onOpenSecurityNumber = { dialogs.showSecurityNumber = true },
                                    onSplitReceipt =
                                        if (drawerAllowed && !blocked) dialogs::openTabSplit
                                        else null,
                                    plans = if (drawerAllowed && !blocked) dialogs.plans else null,
                                )
                            }
                        }
                        FullMessageGestureCue(
                            gestures,
                            chat.holdEducation,
                            composing,
                            list.isScrollInProgress || metrics.compact,
                            foreground = foreground && !overlayOpen,
                            onVisibilityChanged = { revealCueVisible = it },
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
            )
        }
    }
}
