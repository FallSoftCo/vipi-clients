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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageGestureCue
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.RememberNeuralVoiceHotReload
import co.fallsoft.vipi.immersion.hasConversationVoiceUpgradeBanner
import co.fallsoft.vipi.immersion.rememberPracticeLanguageSwitcher
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.mediaLabel
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.rememberWaterClock
import java.lang.ref.WeakReference
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var options by remember(peer) { mutableStateOf(false) }
    var confirmBlock by remember(peer) { mutableStateOf(false) }
    var blockBusy by remember(peer) { mutableStateOf(false) }
    var chooseReport by remember(peer) { mutableStateOf(false) }
    var chooseCopy by remember(peer) { mutableStateOf(false) }
    var copyOriginImeVisible by remember(peer) { mutableStateOf(false) }
    var copyOriginComposerFocused by remember(peer) { mutableStateOf(false) }
    var reportedMessage by remember(peer) { mutableStateOf<ChatItem?>(null) }
    var reportReason by remember(peer) { mutableStateOf("") }
    var reporting by remember(peer) { mutableStateOf(false) }
    var showSecurityNumber by remember(peer) { mutableStateOf(false) }
    var showVoiceHelp by remember(peer) { mutableStateOf(false) }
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
    var autoRequestedModels by remember(source, target) { mutableStateOf(emptySet<String>()) }
    val missingInputs = translation?.missingInputLanguages.orEmpty()
    LaunchedEffect(missingInputs, translation?.preparationFailed, source, target) {
        val needed = buildSet {
            addAll(missingInputs)
            if (translation?.preparationFailed == true) {
                add(source)
                add(target)
            }
        }
        val fresh = needed - autoRequestedModels
        if (fresh.isNotEmpty()) {
            autoRequestedModels = autoRequestedModels + fresh
            switcher.requestModels(needed + setOf(source, target))
        }
    }
    val gestures =
        remember(chat, peer, source, target) {
            FullMessageGestures().also { it.mode = translation?.mode ?: ImmersionMode.NEW_WORD }
        }
    val speech =
        remember(chat, peer, source, target) {
            SpeechPlayback(context, target, scope, autoDownloadNeuralVoice = downloadsEnabled)
        }
    val warmups = remember(source, target) { mapOf(source to "1", target to "1") }
    RememberNeuralVoiceHotReload(target, speech, warmups)
    val audio =
        remember(translation, speech) {
            translation?.let { ConversationAutoplay(it, speech, scope) { showVoiceHelp = true } }
        }
    DisposableEffect(audio, chat, peer) {
        val owner = WeakReference(chat)
        if (audio != null)
            chat.observeNewMessages(audio, peer) { id, _ ->
                audio.offerStored(id) { owner.get()?.messageOriginal(id) }
            }
        onDispose {
            if (audio != null) {
                chat.removeNewMessageObserver(audio)
                audio.close()
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current
    var foreground by
        remember(lifecycle) {
            mutableStateOf(lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
    val peerTyping = foreground && chat.isPeerTyping(peer)
    var composing by remember { mutableStateOf(false) }
    var showGesturesGuide by remember { mutableStateOf(false) }
    var gesturesGuideDismissed by
        remember(chat) { mutableStateOf(ChatGesturesGuideStore.isDismissed(chat.streakVault)) }
    var revealCueVisible by remember { mutableStateOf(false) }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val composerStatusScroll = rememberScrollState()
    LaunchedEffect(peer, error, chat.notice, speech.error, messageTooLong, rejectedDraftEdit) {
        composerStatusScroll.scrollTo(0)
    }
    LaunchedEffect(speech) { speech.prepare(warmups) }
    LaunchedEffect(speech.state) { if (speech.state == SpeechState.READY) showVoiceHelp = false }
    DisposableEffect(lifecycle, speech, audio) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                foreground = false
                chat.composerActivity(peer, false)
                chat.visibleMessages(peer, emptyList(), emptyList())
                gestures.held = false
                audio?.background()
                speech.stop()
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                foreground = true
                translation?.refreshAvailability()
                speech.prepare(warmups)
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose {
            lifecycle.lifecycle.removeObserver(observer)
            chat.composerActivity(peer, false)
            chat.visibleMessages(peer, emptyList(), emptyList())
        }
    }
    DisposableEffect(speech) { onDispose { speech.close() } }
    DisposableEffect(notificationEducation, peer) {
        onDispose { notificationEducation?.clearPresentation() }
    }
    val list = rememberLazyListState()
    val messageTextInset = with(LocalDensity.current) { EmbeddedMessageVerticalPadding.roundToPx() }
    suspend fun revealNewestMessage() {
        revealNewestTimelineMessage(
            list = list,
            messages = { messages },
            isFollowingLatest = { followingLatest },
            messageTextInset = messageTextInset,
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
        onRevealNewest = ::revealNewestMessage,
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
            }
            if (followingLatest) chat.markRead(peer)
        } catch (_: Exception) {
            error = context.getString(R.string.chat_saved_open_failed)
        }
    }
    fun earlier() {
        try {
            val existing = messages.map { it.id }.toSet()
            val anchor = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key in existing }
            val page = chat.messages(peer, messages.firstOrNull()?.cursor)
            val ids = messages.map { it.id }.toSet()
            messages = page.reversed().filter { it.id !in ids } + messages
            earlierAvailable = page.size == 50
            if (anchor != null) {
                followingLatest = false
                val index = messages.indexOfFirst { it.id == anchor.key }
                if (index >= 0) list.requestScrollToItem(index + 1, -anchor.offset)
            }
        } catch (_: Exception) {
            error = context.getString(R.string.chat_earlier_open_failed)
        }
    }
    fun jumpToQuote(row: ChatItem) {
        followingLatest = false
        scope.launch {
            var before = messages.firstOrNull()?.cursor
            val older = mutableListOf<ChatItem>()
            while (before != null && before > row.cursor && messages.none { it.id == row.id }) {
                val page = withContext(Dispatchers.IO) { chat.messages(peer, before) }
                if (page.isEmpty()) break
                older.addAll(page)
                before = page.last().cursor
                earlierAvailable = page.size == 50
            }
            if (older.isNotEmpty())
                messages = (older + messages).distinctBy { it.id }.sortedBy { it.cursor }
            val index = messages.indexOfFirst { it.id == row.id }
            if (index >= 0) {
                highlight = row.id
                withFrameNanos {}
                list.scrollToItem(index + 1)
            }
        }
    }
    LaunchedEffect(peer) {
        refresh()
        blockBusy = true
        try {
            chat.refreshBlock(peer)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = context.getString(R.string.chat_block_check_failed)
        } finally {
            blockBusy = false
        }
        chat.synchronize()
    }
    LaunchedEffect(chat.revision) { refresh() }
    val hasReceivedMessages = messages.any { !it.outgoing && it.state != "imported" }
    LaunchedEffect(peer, loaded, hasReceivedMessages) {
        if (loaded && hasReceivedMessages)
            notificationEducation?.receivedMessageOpened(chat.name(peer))
    }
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
        options ||
            chooseCopy ||
            chooseReport ||
            showSecurityNumber ||
            confirmBlock ||
            reportedMessage != null
    LaunchedEffect(chat, peer, foreground, overlayOpen) {
        try {
            snapshotFlow {
                val layout = list.layoutInfo
                if (!foreground || overlayOpen) emptyList<ChatItem>()
                else {
                    val visibleKeys =
                        layout.visibleItemsInfo
                            .filter { row ->
                                val overlap =
                                    minOf(row.offset + row.size, layout.viewportEndOffset) -
                                        maxOf(row.offset, layout.viewportStartOffset)
                                overlap >= minOf(row.size, messageTextInset * 2 + 24)
                            }
                            .map { it.key }
                            .toSet()
                    messages.filter { it.id in visibleKeys && it.state != "imported" }
                }
            }
                .collect { visible ->
                    chat.visibleMessages(
                        peer,
                        visible.filter { !it.outgoing }.take(64).map { it.id },
                        visible
                            .filter {
                                it.outgoing && it.state in setOf("accepted", "delivered", "read")
                            }
                            .take(64)
                            .map { it.id },
                    )
                }
        } finally {
            chat.visibleMessages(peer, emptyList(), emptyList())
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewDensity = LocalDensity.current
        val keyboardInsets = WindowInsets.ime
        val hasReplyInvitation =
            notificationEducation?.let { it.friend != null || it.settingsUnavailable } == true
        val hasStatus =
            hasReplyInvitation ||
                rejectedDraftEdit ||
                messageTooLong ||
                showVoiceHelp ||
                hasConversationVoiceUpgradeBanner(context, target, speech, downloadsEnabled) ||
                speech.state == SpeechState.UNAVAILABLE ||
                (speech.state != SpeechState.UNAVAILABLE && speech.error != null) ||
                error != null ||
                chat.notice != null ||
                translation?.preparationFailed == true ||
                switcher.downloadingNames != null ||
                switcher.errorNotice != null ||
                chat.needsDeviceRecovery ||
                peer in chat.peersNeedingRecovery
        val metrics =
            computeFriendConversationMetrics(
                maxHeight = maxHeight,
                topBarHeightPx = topBarHeightPx,
                hasMessages = messages.isNotEmpty(),
                hasReplyInvitation = hasReplyInvitation,
                hasStatus = hasStatus,
            )
        val sendMedia: suspend (AttachmentManifest, String?, () -> Unit) -> Unit =
            { manifest, captionOverride, closePreview ->
                val rawCaption = captionOverride ?: text
                val caption = rawCaption.ifBlank { context.getString(manifest.kind.mediaLabel()) }
                val committed = {
                    closePreview()
                    text = ""
                }
                chat.sendMediaWithFeatures(caption, peer, manifest, draftActions.forSend(caption)) {
                    draftActions.clear()
                    committed()
                }
                notificationEducation?.committedUserSend(chat.name(peer))
                chat.composerActivity(peer, false)
                error = null
                followingLatest = true
                newMessagesBelow = 0
                jumpRevision++
                refresh()
                list.stopScroll()
                withFrameNanos {}
                revealNewestMessage()
                chat.synchronize()
            }
        var voiceActive by remember(chat, peer) { mutableStateOf(false) }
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
                    blockBusy = blockBusy,
                    options = options,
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
                        copyOriginImeVisible = keyboardInsets.getBottom(viewDensity) > 0
                        copyOriginComposerFocused = composing
                        options = true
                    },
                    onDismissOptions = { options = false },
                    onCopyOriginal = {
                        audio?.setAutoplayEnabled(false)
                        // A hidden keyboard must not reopen when the modal returns focus to the
                        // composer. Keep its text/selection; active typing restores normally.
                        if (!copyOriginImeVisible && copyOriginComposerFocused)
                            focusManager.clearFocus(force = true)
                        options = false
                        chooseCopy = true
                    },
                    onOpenGesturesGuide = {
                        options = false
                        showGesturesGuide = true
                    },
                    onOpenReport = {
                        options = false
                        chooseReport = true
                    },
                    onOpenSecurityNumber = {
                        options = false
                        showSecurityNumber = true
                    },
                    onOpenBlockConfirm = {
                        options = false
                        confirmBlock = true
                    },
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
                    blockBusy = blockBusy,
                    voiceActive = voiceActive,
                    onVoiceActiveChange = { voiceActive = it },
                    rejectedDraftEdit = rejectedDraftEdit,
                    onRejectedDraftEditChange = { rejectedDraftEdit = it },
                    messageTooLong = messageTooLong,
                    showVoiceHelp = showVoiceHelp,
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
                    onConfirmBlock = { confirmBlock = true },
                    onShowSecurityNumber = { showSecurityNumber = true },
                    onBack = back,
                    sendMedia = sendMedia,
                    onSendText = {
                        if (!loaded) return@FriendConversationComposer
                        try {
                            chat.sendWithFeatures(text, peer, draftActions.forSend(text))
                            draftActions.clear()
                            notificationEducation?.committedUserSend(chat.name(peer))
                            chat.composerActivity(peer, false)
                            text = ""
                            error = null
                            followingLatest = true
                            newMessagesBelow = 0
                            jumpRevision++
                            refresh()
                            scope.launch {
                                list.stopScroll()
                                withFrameNanos {}
                                revealNewestMessage()
                                chat.synchronize()
                            }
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
                            Box(Modifier.fillMaxSize().testTag("conversation-compact-composing"))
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
                                    jumpRevision++
                                },
                                onLoadEarlier = ::earlier,
                                onReportMessage = {
                                    reportedMessage = it
                                    reportReason = ""
                                },
                                onJumpToQuote = ::jumpToQuote,
                                onError = { error = it },
                                onOpenGesturesGuide = { showGesturesGuide = true },
                                onDismissGesturesGuide = { gesturesGuideDismissed = true },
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
        MessageReactionOverlayHost(gestures)
    }
    FriendConversationDialogs(
        chat = chat,
        peer = peer,
        messages = messages,
        blocked = blocked,
        showGesturesGuide = showGesturesGuide,
        onDismissGesturesGuide = {
            gesturesGuideDismissed = true
            showGesturesGuide = false
        },
        showSecurityNumber = showSecurityNumber,
        onDismissSecurityNumber = { showSecurityNumber = false },
        chooseCopy = chooseCopy,
        onDismissCopy = { chooseCopy = false },
        chooseReport = chooseReport,
        onSelectReportMessage = { selected ->
            reportedMessage = selected
            reportReason = ""
            chooseReport = false
        },
        onDismissChooseReport = { chooseReport = false },
        reportedMessage = reportedMessage,
        reportReason = reportReason,
        onReportReasonChange = { reportReason = it },
        reporting = reporting,
        onReportingChange = { reporting = it },
        onDismissReportedMessage = { reportedMessage = null },
        confirmBlock = confirmBlock,
        onDismissConfirmBlock = { confirmBlock = false },
        onBlockBusyChange = { blockBusy = it },
        onErrorChange = { error = it },
        onRefresh = ::refresh,
        scope = scope,
    )
}
