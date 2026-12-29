package co.fallsoft.vipi.chat

import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.Utf8ByteBounds
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionBrowserHost
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.SpeechNoticeDedupe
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

private data class DirectTopBarMenuEnv(
    val dialogs: FriendConversationDialogState,
    val requestDialogs: MessageRequestDialogState,
    val qol: DirectConversationQolState,
    val keyboardInsets: WindowInsets,
    val viewDensity: androidx.compose.ui.unit.Density,
    val composing: Boolean,
    val audio: co.fallsoft.vipi.speech.ConversationAutoplay?,
    val focusManager: androidx.compose.ui.focus.FocusManager,
    val isMessageRequest: Boolean,
    val blocked: Boolean,
    val drawerAllowed: Boolean,
)

private fun buildFriendTopBarMenuActions(
    env: DirectTopBarMenuEnv,
    onOpenLanguageBridge: () -> Unit,
    menuOption: (() -> Unit) -> () -> Unit,
): FriendTopBarMenuActions {
    val dialogs = env.dialogs
    val requestDialogs = env.requestDialogs
    return FriendTopBarMenuActions(
        onOpenOptions = {
            dialogs.copyOriginImeVisible = env.keyboardInsets.getBottom(env.viewDensity) > 0
            dialogs.copyOriginComposerFocused = env.composing
            dialogs.options = true
        },
        onDismissOptions = { dialogs.options = false },
        onCopyOriginal =
            menuOption {
                env.audio?.setAutoplayEnabled(false)
                if (!dialogs.copyOriginImeVisible && dialogs.copyOriginComposerFocused)
                    env.focusManager.clearFocus(force = true)
                dialogs.chooseCopy = true
            },
        onOpenGesturesGuide = menuOption { dialogs.showGesturesGuide = true },
        onOpenReport = menuOption { dialogs.chooseReport = true },
        onOpenSecurityNumber = menuOption { dialogs.showSecurityNumber = true },
        onOpenBlockConfirm =
            menuOption {
                if (env.isMessageRequest) requestDialogs.confirmBlockRequest = true
                else dialogs.confirmBlock = true
            },
        onOpenDeleteChat =
            menuOption {
                if (env.isMessageRequest) requestDialogs.confirmDeleteRequest = true
                else requestDialogs.confirmDeleteChat = true
            },
        onOpenLanguageBridge = onOpenLanguageBridge,
        onOpenMediaDrawer =
            if (env.drawerAllowed) menuOption { dialogs.showMediaDrawer = true } else null,
        onOpenSearch =
            if (env.drawerAllowed) menuOption { env.qol.showSearchSheet = true } else null,
        onOpenCallMe =
            if (env.drawerAllowed && !env.blocked) menuOption { dialogs.showCallMeSheet = true }
            else null,
        onOpenCustomSound =
            if (env.drawerAllowed && !env.blocked) {
                menuOption { dialogs.showCustomSoundSheet = true }
            } else null,
    )
}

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
    val lifecycle = LocalLifecycleOwner.current
    var foreground by rememberLifecycleResumedState(lifecycle)
    val peerTyping = foreground && chat.isPeerTyping(peer)
    var composing by remember { mutableStateOf(false) }
    var showLanguageBridge by remember(peer) { mutableStateOf(false) }
    var gesturesGuideDismissed by rememberGesturesGuideDismissed(chat.streakVault)
    var revealCueVisit by remember(peer) { mutableStateOf(RevealCueVisitState()) }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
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
    val list = rememberLazyListState()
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
            val hasReplyInvitation =
                hasDirectReplyInvitation(canOfferReplyNotification, notificationEducation)
            val bubbleFailures = audio?.failures?.values?.toList().orEmpty()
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
                ) || hasStandaloneSpeechError(speech, dialogs.showVoiceHelp, bubbleFailures)
            fun acceptRequest() {
                chat.acceptMessageRequest(peer)
                refresh()
            }
            val metrics =
                computeFriendConversationMetrics(
                    maxHeight,
                    topBarHeightPx,
                    messages.isNotEmpty(),
                    hasReplyInvitation,
                    hasStatus,
                    maxWidth,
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
            val sendEnv =
                DirectTextSendEnv(
                    context,
                    chat,
                    peer,
                    loaded,
                    draftActions,
                    scope,
                    sendEnqueueInFlight,
                    { text },
                    { text = "" },
                    ::recordDirectSendCommitted,
                    { error = it },
                    finishDirectSend,
                )
            val sendText = buildDirectTextSender(sendEnv)
            val sendMedia =
                buildDirectMediaSender(
                    context,
                    chat,
                    peer,
                    draftActions,
                    { text },
                    { text = "" },
                    ::recordDirectSendCommitted,
                    finishDirectSend,
                )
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
                topBar = {
                    DirectConversationTopBarSlot(
                        topBarContext =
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
                        topBarState =
                            FriendTopBarState(
                                blocked,
                                dialogs.blockBusy,
                                dialogs.options,
                                isMessageRequest,
                                metrics.compact,
                                metrics.compactBarHeight,
                            ),
                        menuEnv =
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
                        actions =
                            FriendTopBarActions(
                                onConversationLanguage,
                                onUseDefaultConversationLanguage,
                                onImmersionMode,
                                { topBarHeightPx = it },
                                { error = it },
                                back,
                            ),
                        voicePlayback = voicePlayback,
                        onOpenLanguageBridge = { dialogs.showContactProfile = true },
                        menuOption = ::menuOption,
                    )
                },
                bottomBar = {
                    DirectChatBottomBar(
                        page = pagerState.currentPage,
                        counts = artifactCounts,
                        showStrip =
                            artifactsEnabled &&
                                !imeVisible &&
                                !voiceActive &&
                                !(metrics.landscapeCompact && composing),
                        onSelectPage = selectArtifactPage,
                        composerContext =
                            FriendComposerContext(
                                chat,
                                peer,
                                photoOwner,
                                photoRepository,
                                source,
                                target,
                                translation,
                                switcher,
                                speech,
                                warmups,
                                draftActions,
                                ::author,
                            ),
                        composerState =
                            FriendComposerState(
                                text,
                                loaded,
                                blocked,
                                dialogs.blockBusy,
                                isMessageRequest,
                                requestDialogs,
                                voiceActive,
                                rejectedDraftEdit,
                                messageTooLong,
                                dialogs.showVoiceHelp,
                                downloadsEnabled,
                                error,
                                bubbleFailures,
                                localGuestOutgoingCount,
                            ),
                        composerLayout =
                            FriendComposerLayout(
                                metrics.compact,
                                metrics.footerMaxHeight,
                                metrics.minimumComposerHeight,
                                metrics.composerMaxHeight,
                                composerStatusScroll,
                                inputFocus,
                            ),
                        inputActions =
                            FriendComposerInputActions(
                                { text = it },
                                { voiceActive = it },
                                { rejectedDraftEdit = it },
                                { error = it },
                                { composing = it },
                                sendMedia,
                                sendText,
                            ),
                        navActions =
                            FriendComposerNavActions(
                                onNotificationPermission,
                                ::acceptRequest,
                                { dialogs.confirmBlock = true },
                                { dialogs.showSecurityNumber = true },
                                back,
                                {
                                    if (audio?.enabled == true || audio?.manualMessage != null)
                                        audio.stopPlayback()
                                },
                                if (artifactsEnabled) ({ dialogs.openTabSplit() }) else null,
                            ),
                        extras =
                            DirectBottomBarExtras(
                                imeVisible,
                                metrics.landscapeCompact,
                                notificationEducation,
                                if (artifactsEnabled) dialogs.plans else null,
                            ),
                    )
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
                        DirectConversationTimelineWithTooltips(
                            gestureCoach,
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
                            FriendTimelineState(
                                peerTyping,
                                followingLatest,
                                newMessagesBelow,
                                blocked,
                                isMessageRequest,
                                highlight,
                                animateBackground,
                                gesturesGuideDismissed,
                                composing,
                                revealCueVisit.deferBanner(
                                    metrics.compact,
                                    foreground,
                                    overlayOpen,
                                ),
                                savedIds,
                            ),
                            FriendTimelineHost(
                                waterClock,
                                list,
                                inputFocus,
                                scope,
                                qol,
                                qolActions,
                                if (artifactsEnabled) dialogs.plans else null,
                            ),
                            FriendTimelineActions(
                                ::acceptRequest,
                                { followingLatest = it },
                                ::resetToLatestAndJump,
                                earlier,
                                dialogs::openReport,
                                { qolActions.jumpTo(it, JumpBackSource.QUOTE_REPLY) },
                                { error = it },
                                { dialogs.showGesturesGuide = true },
                                { gesturesGuideDismissed = true },
                                { dialogs.showSecurityNumber = true },
                                if (artifactsEnabled) dialogs::openTabSplit else null,
                            ),
                            DirectTooltipChromeState(
                                source,
                                target,
                                translation?.mode == ImmersionMode.FULL_MESSAGES,
                                imeVisible,
                                pagerState.currentPage == ChatArtifactPage.CHAT.index,
                                voiceActive,
                                metrics.compact,
                                onImmersionMode != null,
                            ),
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
            if (dialogs.showContactProfile) {
                val profileParams =
                    DirectContactProfileParams(
                        chat,
                        peer,
                        conversation,
                        messages,
                        source,
                        target,
                        blocked,
                        isMessageRequest,
                        drawerAllowed,
                        dialogs,
                        requestDialogs,
                        qol,
                        translation,
                        switcher,
                        onConversationLanguage,
                        { showLanguageBridge = true },
                        { error = it },
                        { dialogs.showContactProfile = false },
                    )
                DirectContactProfileHost(profileParams)
            }
            ChatGrammarOverlayHost(gestures, speech, target, audio)
        }
    }
}

private data class DirectBottomBarExtras(
    val imeVisible: Boolean,
    val compact: Boolean,
    val notificationEducation: ReplyNotificationEducation?,
    val plans: CollabPlanSheetState?,
)

@Composable
private fun DirectChatBottomBar(
    page: Int,
    counts: ChatArtifactCounts,
    showStrip: Boolean,
    onSelectPage: (ChatArtifactPage) -> Unit,
    composerContext: FriendComposerContext,
    composerState: FriendComposerState,
    composerLayout: FriendComposerLayout,
    inputActions: FriendComposerInputActions,
    navActions: FriendComposerNavActions,
    extras: DirectBottomBarExtras,
) {
    if (page == ChatArtifactPage.CHAT.index) {
        Column {
            DirectChatModeStripSlot(showStrip, page, counts, onSelectPage, extras.compact)
            FriendConversationComposer(
                composerContext,
                composerState,
                composerLayout,
                inputActions,
                navActions,
                extras.notificationEducation,
                extras.plans,
            )
        }
    } else {
        ChatArtifactFooterOnly(page, counts, extras.imeVisible, onSelectPage)
    }
}

@Composable
private fun DirectConversationVisibilityAndReadEffects(
    context: android.content.Context,
    chat: ChatSession,
    peer: UUID,
    list: androidx.compose.foundation.lazy.LazyListState,
    messages: List<ChatItem>,
    followingLatest: Boolean,
    foreground: Boolean,
    overlayOpen: Boolean,
    isMessageRequest: Boolean,
    onClearNewBelow: () -> Unit,
) {
    DirectConversationMarkReadEffect(
        context = context,
        chat = chat,
        peer = peer,
        followingLatest = followingLatest,
        foreground = foreground,
        onClearNewBelow = onClearNewBelow,
    )
    DirectConversationVisibleMessagesEffect(
        chat = chat,
        peer = peer,
        list = list,
        messages = messages,
        messageTextInset =
            with(LocalDensity.current) { EmbeddedMessageVerticalPadding.roundToPx() },
        foreground = foreground,
        overlayOpen = overlayOpen,
        isMessageRequest = isMessageRequest,
    )
}

@Composable
private fun DirectConversationTopBarSlot(
    topBarContext: FriendTopBarContext,
    topBarState: FriendTopBarState,
    menuEnv: DirectTopBarMenuEnv,
    actions: FriendTopBarActions,
    voicePlayback: co.fallsoft.vipi.media.VoiceNotePlaybackController?,
    onOpenLanguageBridge: () -> Unit,
    menuOption: (() -> Unit) -> () -> Unit,
) {
    Column {
        FriendConversationTopBar(
            topBarContext,
            topBarState,
            buildFriendTopBarMenuActions(menuEnv, onOpenLanguageBridge, menuOption),
            actions,
        )
        voicePlayback?.let { co.fallsoft.vipi.media.VoiceNoteMiniPlayerBar(controller = it) }
    }
}

private data class DirectTooltipChromeState(
    val nativeLanguageCode: String,
    val targetLanguageCode: String,
    val deepModeActive: Boolean,
    val imeVisible: Boolean,
    val onChatPage: Boolean,
    val voiceActive: Boolean,
    val compact: Boolean,
    val hasImmersionModeAction: Boolean,
)

@Composable
private fun DirectConversationTimelineWithTooltips(
    coach: GestureDiscoveryCoach,
    data: FriendTimelineData,
    state: FriendTimelineState,
    host: FriendTimelineHost,
    actions: FriendTimelineActions,
    chrome: DirectTooltipChromeState,
) {
    val (deepTooltipDismissed) = rememberDeepImmersionTooltipDismissed()
    val deepTooltipVisible =
        shouldShowDirectDeepImmersionTooltip(
            deepModeActive = chrome.deepModeActive,
            dismissed = deepTooltipDismissed,
            blocked = state.blocked,
            isMessageRequest = state.isMessageRequest,
            compact = chrome.compact,
            hasImmersionModeAction = chrome.hasImmersionModeAction,
        ) && !chrome.imeVisible && chrome.onChatPage
    val coachTargetMessageId =
        remember(
            data.messages,
            chrome.nativeLanguageCode,
            chrome.targetLanguageCode,
            state.isMessageRequest,
            state.blocked,
        ) {
            findLatestDirectGestureTooltipMessageId(
                messages = data.messages,
                sourceLanguage = chrome.nativeLanguageCode,
                targetLanguage = chrome.targetLanguageCode,
                isMessageRequest = state.isMessageRequest,
                blocked = state.blocked,
            )
        }
    val tooltipHost =
        remember(
            coach,
            coachTargetMessageId,
            data.gestures,
            chrome.nativeLanguageCode,
            deepTooltipVisible,
            state.composing,
            chrome.voiceActive,
            actions.onOpenGesturesGuide,
        ) {
            DirectGestureTooltipHost(
                coach = coach,
                targetMessageId = coachTargetMessageId,
                gestures = data.gestures,
                nativeLanguageCode = chrome.nativeLanguageCode,
                deepTooltipVisible = deepTooltipVisible,
                composing = state.composing,
                voiceActive = chrome.voiceActive,
                onOpenGuide = actions.onOpenGesturesGuide,
            )
        }
    Box(Modifier.fillMaxSize().recordTimelineViewportTop(data.gestures.actions)) {
        CompositionLocalProvider(LocalDirectGestureTooltipHost provides tooltipHost) {
            FriendConversationTimeline(data, state, host, actions)
        }
        LongPressDisambiguationTooltip(
            coach = coach,
            gestures = data.gestures,
            nativeLanguageCode = chrome.nativeLanguageCode,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun rememberDirectHighlight(
    conversation: ConversationRef.Direct
): androidx.compose.runtime.MutableState<UUID?> {
    val state = remember(conversation) { mutableStateOf<UUID?>(null) }
    LaunchedEffect(state.value) {
        if (state.value != null) {
            delay(900)
            state.value = null
        }
    }
    return state
}

@Composable
private fun DirectChatModeStrip(
    currentPage: Int,
    counts: ChatArtifactCounts,
    onSelectPage: (ChatArtifactPage) -> Unit,
    compact: Boolean = false,
) {
    ChatArtifactModeStrip(
        currentPage,
        counts,
        onSelectPage,
        Modifier.windowInsetsPadding(ConversationWindowInsets.horizontalContent()),
        compact = compact,
    )
}

@Composable
private fun rememberLocalGuestOutgoingCount(messages: List<ChatItem>, isGuest: Boolean): Int =
    remember(messages, isGuest) {
        if (!isGuest) 0
        else
            messages.count {
                !it.features.isNonTimelineEvent &&
                    it.outgoing &&
                    it.state !in setOf("failed", "expired")
            }
    }

private fun hasStandaloneSpeechError(
    speech: co.fallsoft.vipi.speech.SpeechPlayback,
    showVoiceHelp: Boolean,
    bubbleFailures: Collection<String>,
): Boolean =
    SpeechNoticeDedupe.standaloneComposerError(
        speech.state,
        speech.error,
        showVoiceHelp,
        bubbleFailures,
    ) != null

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

internal fun shouldOfferDirectReplyNotificationPrompt(
    blocked: Boolean,
    isMessageRequest: Boolean,
    isGuest: Boolean,
): Boolean = !blocked && !isMessageRequest && !isGuest

private fun hasDirectReplyInvitation(
    canOffer: Boolean,
    notificationEducation: ReplyNotificationEducation?,
): Boolean =
    canOffer && notificationEducation?.let { it.friend != null || it.settingsUnavailable } == true

private data class RevealCueVisitState(
    val visible: Boolean = false,
    val shownThisVisit: Boolean = false,
) {
    fun seen(nowVisible: Boolean) =
        copy(visible = nowVisible, shownThisVisit = shownThisVisit || nowVisible)

    fun canOfferNotification(gestures: FullMessageGestures): Boolean =
        !visible && !shownThisVisit && !gestures.held && gestures.pressedMessageId == null

    fun deferBanner(compact: Boolean, foreground: Boolean, overlayOpen: Boolean): Boolean =
        visible || compact || !foreground || overlayOpen
}
