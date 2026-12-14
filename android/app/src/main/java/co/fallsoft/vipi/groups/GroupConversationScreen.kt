package co.fallsoft.vipi.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatArtifactFooterOnly
import co.fallsoft.vipi.chat.ChatArtifactModeStrip
import co.fallsoft.vipi.chat.ChatArtifactPage
import co.fallsoft.vipi.chat.ChatArtifactsHorizontalPager
import co.fallsoft.vipi.chat.ChatInlineMediaPane
import co.fallsoft.vipi.chat.ChatInlinePlansPane
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.JumpBackAutoClearEffect
import co.fallsoft.vipi.chat.JumpBackSource
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.MessageReactionOverlayHost
import co.fallsoft.vipi.chat.MessageReminderTarget
import co.fallsoft.vipi.chat.ReactionCornerHintStore
import co.fallsoft.vipi.chat.SavedMessageStore
import co.fallsoft.vipi.chat.animateOrJumpToItem
import co.fallsoft.vipi.chat.rememberChatArtifactCounts
import co.fallsoft.vipi.chat.scrollToChatArtifactPage
import co.fallsoft.vipi.chat.toggleSavedMessageWithFeedback
import co.fallsoft.vipi.immersion.ChatGesturesGuideDialog
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestureCue
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.HoldEducation
import co.fallsoft.vipi.immersion.ImmersionBrowserHost
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.RememberNeuralVoiceHotReload
import co.fallsoft.vipi.immersion.rememberPracticeLanguageSwitcher
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.notifications.ReceivedMessageNotificationEffect
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun GroupConversationScreen(
    chat: ChatSession,
    session: GroupsSession,
    groupID: UUID,
    people: List<ChatProfile>,
    translation: ConversationTranslation,
    source: String,
    target: String,
    defaultTarget: String,
    targetUsesDefault: Boolean,
    changeMode: (ImmersionMode) -> Unit,
    onLanguage: (String) -> Unit,
    onUseDefaultLanguage: () -> Unit,
    onInfo: () -> Unit,
    onBack: () -> Unit,
    downloadsEnabled: Boolean = true,
    notificationPrompts: NotificationPromptCoordinator? = null,
    notificationPreviews: Boolean = true,
    onNotificationPermission: () -> Unit = {},
    pendingJumpMessageId: UUID? = null,
    onConsumeJumpMessage: () -> Unit = {},
) {
    val revision = session.revision
    val group = session.group(groupID)
    val blockedPeers = chat.blockedPeers
    val messages = GroupSafetyFilter.visibleMessages(session.messages(groupID), blockedPeers)
    val heldMessages =
        GroupSafetyFilter.visibleHeldMessages(session.heldMessages(groupID), blockedPeers)
    var text by
        remember(session.account, groupID) { mutableStateOf(session.preferences(groupID).draft) }
    val ref = remember(groupID) { ConversationRef.Group(groupID) }
    val qol = remember(groupID) { GroupConversationQolState() }
    LaunchedEffect(groupID) {
        qol.captureUnreadIfNeeded(messages, session.preferences(groupID).read, session.account)
    }
    val savedMessageIds =
        remember(revision, groupID) {
            SavedMessageStore.savedMessageIds(session.store.vault, ref)
        }
    val draftActions = remember(session, ref) { MessageActionDraft(session.store.vault, ref) }
    val inputFocus = remember(groupID) { FocusRequester() }
    val self = stringResource(R.string.message_self)
    val unknown = stringResource(R.string.message_unknown_author)
    var actionError by remember(groupID) { mutableStateOf(false) }
    var reportTarget by remember(groupID) { mutableStateOf<GroupReportTarget?>(null) }
    var blockTarget by remember(groupID) { mutableStateOf<GroupMemberBlockTarget?>(null) }
    var blockBusy by remember(groupID) { mutableStateOf(false) }
    var safetyNotice by remember(groupID) { mutableStateOf<String?>(null) }
    var highlight by remember(groupID) { mutableStateOf<UUID?>(null) }
    LaunchedEffect(highlight) {
        if (highlight != null) {
            delay(900)
            highlight = null
        }
    }
    fun author(id: UUID) =
        if (id == session.account) self
        else
            group?.members?.find { it.id == id }?.name
                ?: session.savedSenderName(groupID, id)
                ?: unknown
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val motionEnabled = rememberVipiMotionEnabled()
    var followingLatest by remember(groupID) { mutableStateOf(true) }
    var newMessagesBelow by remember(groupID) { mutableIntStateOf(0) }
    var knownMessageIds by remember(groupID) { mutableStateOf<Set<UUID>?>(null) }
    var composerFocused by remember(groupID) { mutableStateOf(false) }
    var showGesturesGuide by remember { mutableStateOf(false) }
    var gesturesGuideDismissed by
        remember(session) {
            mutableStateOf(ChatGesturesGuideStore.isDismissed(session.store.vault))
        }
    var revealCueVisible by remember { mutableStateOf(false) }
    val holdEducation = remember(session) { HoldEducation(session.store.vault) }
    val context = LocalContext.current
    val speech =
        remember(session, groupID, source, target, downloadsEnabled) {
            SpeechPlayback(
                context,
                target,
                scope,
                autoDownloadNeuralVoice = downloadsEnabled,
                allowCellularNeuralVoice = false,
            )
        }
    var voiceHelp by remember(speech) { mutableStateOf(false) }
    val audio =
        remember(translation, speech) {
            ConversationAutoplay(translation, speech, scope) { voiceHelp = true }
        }
    val gestures =
        remember(session, groupID, translation.mode) {
            FullMessageGestures().also {
                it.mode = translation.mode
                it.actions.reactionCornerOpens =
                    ReactionCornerHintStore.openCount(session.store.vault)
                it.actions.onOverlayOpened = {
                    it.actions.reactionCornerOpens =
                        ReactionCornerHintStore.recordOpen(session.store.vault)
                }
            }
        }
    val switcher = rememberPracticeLanguageSwitcher(source, downloadsEnabled, translation)
    var autoRequestedModels by remember(source, target) { mutableStateOf(emptySet<String>()) }
    val missingInputs = translation.missingInputLanguages
    LaunchedEffect(missingInputs, translation.preparationFailed, source, target) {
        val needed = buildSet {
            addAll(missingInputs)
            if (translation.preparationFailed) {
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
    val warmups = remember(source, target) { mapOf(source to "1", target to "1") }
    RememberNeuralVoiceHotReload(target, speech, warmups)
    LaunchedEffect(speech) { speech.prepare(warmups) }
    LaunchedEffect(speech.state) { if (speech.state == SpeechState.READY) voiceHelp = false }
    DisposableEffect(audio) { onDispose { audio.close() } }
    DisposableEffect(speech) { onDispose { speech.close() } }
    DisposableEffect(notificationPrompts, groupID) {
        onDispose { notificationPrompts?.clearTransientConversationPrompt() }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var foreground by remember {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val isActiveMember = session.isActive(groupID) && group?.role(session.account) != null
    ReceivedMessageNotificationEffect(
        key = groupID,
        eligible = isActiveMember,
        hasReceivedMessages =
            isActiveMember &&
                messages.any {
                    it.delivery == GroupDelivery.RECEIVED && it.sender != session.account
                },
        isScrolling = { list.isScrollInProgress },
        foreground = { foreground },
        onClear = { notificationPrompts?.clearTransientConversationPrompt() },
        onOffer = {
            notificationPrompts?.offerForReceivedMessage(group?.title.orEmpty(), isGroup = true)
        },
    )
    DisposableEffect(lifecycle, audio, session, groupID, chat) {
        val owner = Any()
        session.observe(owner) { message ->
            if (
                GroupSafetyFilter.shouldAutoplay(message, groupID, chat.blockedPeers) && foreground
            ) {
                val id = message.id
                audio.offerStored(message.renderID) { session.messageOriginal(groupID, id) }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (event == Lifecycle.Event.ON_STOP) {
                audio.background()
                speech.stop()
                gestures.held = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            session.removeObserver(owner)
            lifecycle.removeObserver(observer)
            audio.setAutoplayEnabled(false)
        }
    }
    LaunchedEffect(groupID) { session.refresh() }
    LaunchedEffect(list, groupID) {
        snapshotFlow {
            val layout = list.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()
            val nearBottom =
                last != null && layout.viewportSize.height > 0 && !list.canScrollForward
            Triple(
                list.isScrollInProgress,
                nearBottom,
                layout.visibleItemsInfo.firstOrNull()?.index == list.firstVisibleItemIndex,
            )
        }
            .collect { (scrolling, nearBottom, measuredPosition) ->
                if (measuredPosition && (scrolling || nearBottom)) followingLatest = nearBottom
            }
    }
    LaunchedEffect(messages, followingLatest) {
        val currentIds = messages.map { it.id }.toSet()
        if (followingLatest) {
            newMessagesBelow = 0
        } else {
            knownMessageIds?.let { previous ->
                newMessagesBelow += messages.count {
                    it.delivery == GroupDelivery.RECEIVED &&
                        it.sender != session.account &&
                        it.id !in previous
                }
            }
        }
        knownMessageIds = currentIds
    }
    LaunchedEffect(messages.lastOrNull()?.id) {
        if (followingLatest && pendingJumpMessageId == null && messages.isNotEmpty()) {
            withFrameNanos {}
            if (followingLatest && !list.isScrollInProgress && messages.isNotEmpty())
                list.animateOrJumpToItem(
                    (list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0),
                    motionEnabled = motionEnabled,
                )
        }
    }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focusManager = LocalFocusManager.current
    val pagerState =
        rememberPagerState(
            initialPage = ChatArtifactPage.CHAT.index,
            pageCount = { ChatArtifactPage.PAGE_COUNT },
        )
    val artifactCounts =
        rememberChatArtifactCounts(session.store.vault, ref, revision, enabled = true)
    fun selectArtifactPage(page: ChatArtifactPage) {
        if (page != ChatArtifactPage.CHAT) focusManager.clearFocus(force = true)
        scrollToChatArtifactPage(scope, pagerState, page, motionEnabled)
    }
    fun jumpFromArtifact(targetId: UUID, jumpSource: JumpBackSource) {
        selectArtifactPage(ChatArtifactPage.CHAT)
        jumpToGroupMessageWithAnchor(
            qol,
            targetId,
            jumpSource,
            messages,
            heldMessages.size,
            list,
            followingLatest,
            { followingLatest = it },
            { highlight = it },
            motionEnabled,
            scope,
        )
    }
    val overlayOpen =
        showGesturesGuide ||
            reportTarget != null ||
            blockTarget != null ||
            qol.showSearchSheet ||
            qol.showTabSplitSheet ||
            qol.remindTarget != null
    LaunchedEffect(pendingJumpMessageId, messages, heldMessages) {
        val targetId = pendingJumpMessageId ?: return@LaunchedEffect
        jumpFromArtifact(targetId, JumpBackSource.MEDIA_DRAWER)
        onConsumeJumpMessage()
    }
    JumpBackAutoClearEffect(list, qol.jumpBackAnchor, followingLatest, messages.lastOrNull()?.id) {
        qol.jumpBackAnchor = null
    }
    ImmersionBrowserHost(
        sourceLanguage = source,
        targetLanguage = target,
        translation = translation,
        speech = speech,
    ) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter,
        ) {
            Scaffold(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
                topBar = {
                    GroupConversationTopBar(
                        chat = chat,
                        session = session,
                        groupID = groupID,
                        group = group,
                        revision = revision,
                        messages = messages,
                        translation = translation,
                        audio = audio,
                        switcher = switcher,
                        source = source,
                        target = target,
                        defaultTarget = defaultTarget,
                        targetUsesDefault = targetUsesDefault,
                        changeMode = changeMode,
                        onLanguage = onLanguage,
                        onUseDefaultLanguage = onUseDefaultLanguage,
                        onInfo = onInfo,
                        onOpenSearch = { qol.showSearchSheet = true },
                        onOpenGesturesGuide = { showGesturesGuide = true },
                        plans = qol.plans,
                        onBack = onBack,
                    )
                },
            ) { padding ->
                Column(
                    Modifier.fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                        .imePadding()
                ) {
                    GroupConversationStatusBanners(
                        session = session,
                        safetyNotice = safetyNotice,
                        source = source,
                        target = target,
                        translation = translation,
                        switcher = switcher,
                    )
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        ChatArtifactsHorizontalPager(
                            pagerState = pagerState,
                            artifactsEnabled = true,
                            swipeEnabled = !imeVisible && !overlayOpen,
                            motionEnabled = motionEnabled,
                            scope = scope,
                            chatContent = {
                                GroupConversationTimeline(
                                    session = session,
                                    groupID = groupID,
                                    group = group,
                                    messages = messages,
                                    heldMessages = heldMessages,
                                    people = people,
                                    revision = revision,
                                    ref = ref,
                                    translation = translation,
                                    gestures = gestures,
                                    audio = audio,
                                    draftActions = draftActions,
                                    inputFocus = inputFocus,
                                    list = list,
                                    blockedPeers = blockedPeers,
                                    highlight = highlight,
                                    followingLatest = followingLatest,
                                    newMessagesBelow = newMessagesBelow,
                                    motionEnabled = motionEnabled,
                                    gesturesGuideDismissed = gesturesGuideDismissed,
                                    composerFocused = composerFocused,
                                    deferGesturesBanner = revealCueVisible || !foreground,
                                    author = ::author,
                                    onHighlight = { highlight = it },
                                    onCopyDraft = { draft ->
                                        text = draft
                                        session.draft(groupID, draft)
                                    },
                                    onInfo = onInfo,
                                    onActionError = { actionError = it },
                                    onJumpToLatest = {
                                        followingLatest = true
                                        newMessagesBelow = 0
                                        qol.jumpBackAnchor = null
                                    },
                                    onOpenGesturesGuide = { showGesturesGuide = true },
                                    onDismissGesturesGuide = { gesturesGuideDismissed = true },
                                    onReportMessage = { selected ->
                                        reportTarget =
                                            GroupReportTarget(
                                                peer = selected.sender,
                                                peerName = author(selected.sender),
                                                message = selected,
                                            )
                                    },
                                    onReportPerson = { senderId, senderName ->
                                        reportTarget =
                                            GroupReportTarget(
                                                peer = senderId,
                                                peerName = senderName,
                                                message = null,
                                            )
                                    },
                                    onBlockSender = { senderId, senderName ->
                                        audio.stopPlayback()
                                        blockTarget = GroupMemberBlockTarget(senderId, senderName)
                                    },
                                    unreadDigest = qol.activeDigest,
                                    onDismissUnreadDigest = { qol.unreadDigestDismissed = true },
                                    jumpBackAnchor = qol.jumpBackAnchor,
                                    onJumpBack = {
                                        jumpBackInGroupConversation(
                                            qol,
                                            messages,
                                            heldMessages.size,
                                            list,
                                            {
                                                followingLatest = true
                                                newMessagesBelow = 0
                                            },
                                            { highlight = it },
                                            motionEnabled,
                                            scope,
                                        )
                                    },
                                    onDismissJumpBack = { qol.jumpBackAnchor = null },
                                    savedMessageIds = savedMessageIds,
                                    onToggleSaveMessage = { msg ->
                                        toggleSavedMessageWithFeedback(
                                            context,
                                            session.store.vault,
                                            ref,
                                            msg.id,
                                            msg.sender,
                                            msg.text,
                                            msg.createdAt,
                                        ) {
                                            session.revision++
                                        }
                                    },
                                    onRemindMessage = { msg ->
                                        qol.remindTarget =
                                            MessageReminderTarget(
                                                msg.id,
                                                msg.sender,
                                                msg.text,
                                                msg.createdAt,
                                            )
                                    },
                                    onJumpToMessageWithSource = { targetId, jumpSource ->
                                        jumpFromArtifact(targetId, jumpSource)
                                    },
                                    chat = chat,
                                    plans = qol.plans,
                                    scope = scope,
                                )
                            },
                            plansContent = {
                                ChatInlinePlansPane(
                                    vault = session.store.vault,
                                    ref = ref,
                                    revision = revision,
                                    canCreate = isActiveMember,
                                    plans = qol.plans,
                                    onOpenTabSplit =
                                        if (isActiveMember) ({ qol.showTabSplitSheet = true })
                                        else null,
                                )
                            },
                            mediaContent = {
                                ChatInlineMediaPane(
                                    vault = session.store.vault,
                                    ref = ref,
                                    isGroup = true,
                                    revision = revision,
                                    blockedSenders = blockedPeers,
                                    photoRepository = null,
                                    translation = translation,
                                    author = ::author,
                                    openPhoto = null,
                                    onJumpToMessage = { targetId ->
                                        jumpFromArtifact(targetId, JumpBackSource.MEDIA_DRAWER)
                                    },
                                    onSavedChanged = { session.revision++ },
                                )
                            },
                        )
                    }
                    val readable =
                        messages
                            .filter {
                                it.delivery == GroupDelivery.RECEIVED &&
                                    it.sender != session.account
                            }
                            .map { it.id }
                            .toSet()
                    LaunchedEffect(groupID, foreground, list, readable) {
                        snapshotFlow {
                            list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? UUID }.toSet()
                        }
                            .distinctUntilChanged()
                            .collect { visible ->
                                if (foreground && visible.isNotEmpty())
                                    session.markRead(groupID, visible)
                            }
                    }
                    if (pagerState.currentPage == ChatArtifactPage.CHAT.index) {
                        FullMessageGestureCue(
                            gestures,
                            holdEducation,
                            composerFocused,
                            deferred = list.isScrollInProgress,
                            foreground = foreground,
                            onVisibilityChanged = { revealCueVisible = it },
                        )
                        if (!imeVisible) {
                            ChatArtifactModeStrip(
                                pagerState.currentPage,
                                artifactCounts,
                                ::selectArtifactPage,
                            )
                        }
                        GroupConversationComposer(
                            session = session,
                            groupID = groupID,
                            group = group,
                            messages = messages,
                            translation = translation,
                            draftActions = draftActions,
                            text = text,
                            onTextChange = {
                                text = it
                                session.draft(groupID, it)
                            },
                            onClearText = { text = "" },
                            inputFocus = inputFocus,
                            composerFocused = composerFocused,
                            onFocusChange = { composerFocused = it },
                            speech = speech,
                            target = target,
                            downloadsEnabled = downloadsEnabled,
                            voiceHelp = voiceHelp,
                            warmups = warmups,
                            actionError = actionError,
                            author = ::author,
                            scope = scope,
                            notificationPrompts = notificationPrompts,
                            notificationPreviews = notificationPreviews,
                            onNotificationPermission = onNotificationPermission,
                            onBeforeSpeak = {
                                if (audio.enabled || audio.manualMessage != null)
                                    audio.stopPlayback()
                            },
                            onOpenTabSplit = { qol.showTabSplitSheet = true },
                            plans = qol.plans,
                        )
                    } else {
                        ChatArtifactFooterOnly(
                            pagerState.currentPage,
                            artifactCounts,
                            imeVisible,
                            ::selectArtifactPage,
                        )
                    }
                }
            }
            MessageReactionOverlayHost(gestures)
            if (showGesturesGuide)
                ChatGesturesGuideDialog {
                    gesturesGuideDismissed = true
                    ChatGesturesGuideStore.dismiss(session.store.vault)
                    showGesturesGuide = false
                }
            reportTarget?.let { targetReport ->
                GroupHumanReportDialog(
                    chat = chat,
                    target = targetReport,
                    onDismiss = { reportTarget = null },
                    onReported = { safetyNotice = it },
                    scope = scope,
                )
            }
            GroupConversationQolOverlays(
                chat = chat,
                session = session,
                ref = ref,
                group = group,
                messages = messages,
                translation = translation,
                qol = qol,
                author = ::author,
                scope = scope,
                onError = { safetyNotice = it },
                onSelectSearchHit = { targetId ->
                    jumpFromArtifact(targetId, JumpBackSource.SEARCH)
                },
            )
            GroupMemberBlockDialogs(
                chat = chat,
                session = session,
                target = blockTarget,
                busy = blockBusy,
                onBusyChange = { blockBusy = it },
                onDismiss = { blockTarget = null },
                onBlocked = {
                    audio.stopPlayback()
                    onBack()
                },
                scope = scope,
            )
        }
    }
}
