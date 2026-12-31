package co.fallsoft.vipi.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.alonetime.AloneTimeSanctuaryGate
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonPolicy
import co.fallsoft.vipi.chat.ChatArtifactFooterOnly
import co.fallsoft.vipi.chat.ChatArtifactModeStrip
import co.fallsoft.vipi.chat.ChatArtifactPage
import co.fallsoft.vipi.chat.ChatArtifactsHorizontalPager
import co.fallsoft.vipi.chat.ChatInlineMediaPane
import co.fallsoft.vipi.chat.ChatInlinePlansPane
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ConversationWindowInsets
import co.fallsoft.vipi.chat.DeepImmersionStuckTracker
import co.fallsoft.vipi.chat.JumpBackAutoClearEffect
import co.fallsoft.vipi.chat.JumpBackSource
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.MessageReactionOverlayHostWithGrammar
import co.fallsoft.vipi.chat.MessageReminderTarget
import co.fallsoft.vipi.chat.WalkieAutoplayPolicy
import co.fallsoft.vipi.chat.animateOrJumpToItem
import co.fallsoft.vipi.chat.isEligibleForGestureTooltip
import co.fallsoft.vipi.chat.recordTimelineViewportTop
import co.fallsoft.vipi.chat.rememberBoundGestureDiscoveryCoach
import co.fallsoft.vipi.chat.rememberChatArtifactCounts
import co.fallsoft.vipi.chat.rememberDeepImmersionHeaderTooltipState
import co.fallsoft.vipi.chat.scrollToChatArtifactPage
import co.fallsoft.vipi.chat.toggleSavedMessageWithFeedback
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.HoldEducation
import co.fallsoft.vipi.immersion.ImmersionBrowserHost
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.RememberNeuralVoiceHotReload
import co.fallsoft.vipi.immersion.rememberPracticeLanguageSwitcher
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.notifications.ReceivedMessageNotificationEffect
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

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
    var pagedEntries by
        remember(session, groupID) { mutableStateOf<List<Pair<String, GroupMessage>>>(emptyList()) }
    var hasOlderMessages by remember(session, groupID) { mutableStateOf(false) }
    var heldMessagesRaw by
        remember(session, groupID) { mutableStateOf<List<GroupIncoming>>(emptyList()) }
    var savedMessageIds by remember(session, groupID) { mutableStateOf<Set<UUID>>(emptySet()) }
    var text by remember(session.account, groupID) { mutableStateOf("") }
    var draftLoaded by remember(session.account, groupID) { mutableStateOf(false) }
    GroupDraftLifecycleEffect(session, groupID, draftLoaded) { loaded ->
        if (text.isEmpty() && loaded.isNotEmpty()) text = loaded
        draftLoaded = true
    }
    fun updateDraftText(next: String) {
        text = next
        if (draftLoaded) session.scheduleDraft(groupID, next)
    }
    fun clearDraftText() {
        text = ""
        if (draftLoaded) session.discardDraft(groupID)
    }
    var savedSenderNames by
        remember(session, groupID) { mutableStateOf<Map<UUID, String>>(emptyMap()) }
    val ref = remember(groupID) { ConversationRef.Group(groupID) }
    val qol = remember(groupID) { GroupConversationQolState() }
    LaunchedEffect(session, groupID, revision) {
        try {
            val loaded =
                loadGroupTimelineBatch(
                    session,
                    groupID,
                    ref,
                    pagedEntries.mapTo(HashSet()) { it.second.sender },
                    !qol.initialCaptured,
                )
            val newestChrono = loaded.newestDesc.asReversed()
            val merged =
                if (pagedEntries.isEmpty()) {
                    hasOlderMessages = loaded.newestDesc.size == 50
                    newestChrono
                } else {
                    val newestById = newestChrono.associateBy { it.second.id }
                    GroupMessage.sortedEntries(
                        pagedEntries.filter { it.second.id !in newestById } + newestChrono
                    )
                }
            pagedEntries = merged
            heldMessagesRaw = loaded.held
            savedMessageIds = loaded.savedIds
            savedSenderNames = loaded.senderNames
            loaded.preferences?.let {
                qol.captureUnreadIfNeeded(
                    GroupSafetyFilter.visibleMessages(merged.map { it.second }, blockedPeers),
                    it,
                    session.account,
                )
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // Keep existing timeline snapshot if vault closes mid-load.
        }
    }
    val messages =
        remember(pagedEntries, blockedPeers) {
            GroupSafetyFilter.visibleMessages(pagedEntries.map { it.second }, blockedPeers)
        }
    val heldMessages =
        remember(heldMessagesRaw, blockedPeers) {
            GroupSafetyFilter.visibleHeldMessages(heldMessagesRaw, blockedPeers)
        }
    val draftActions =
        remember(session, ref) {
            MessageActionDraft(session.store.vault, ref, loadImmediately = false)
        }
    LaunchedEffect(draftActions) { draftActions.loadAsync() }
    val inputFocus = remember(groupID) { FocusRequester() }
    val self = stringResource(R.string.message_self)
    val unknown = stringResource(R.string.message_unknown_author)
    var actionError by remember(groupID) { mutableStateOf(false) }
    var reportTarget by remember(groupID) { mutableStateOf<GroupReportTarget?>(null) }
    var blockTarget by remember(groupID) { mutableStateOf<GroupMemberBlockTarget?>(null) }
    var blockBusy by remember(groupID) { mutableStateOf(false) }
    var safetyNotice by remember(groupID) { mutableStateOf<String?>(null) }
    var composerIssue by remember(groupID) { mutableStateOf(GroupComposerIssueSnapshot()) }
    var highlight by remember(groupID) { mutableStateOf<UUID?>(null) }
    LaunchedEffect(highlight) {
        if (highlight != null) {
            delay(900)
            highlight = null
        }
    }
    fun author(id: UUID) =
        if (id == session.account) self
        else group?.members?.find { it.id == id }?.name ?: savedSenderNames[id] ?: unknown
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var topBarHeightPx by remember(groupID) { mutableIntStateOf(0) }
    var horizonCollapseTrigger by remember(groupID) { mutableIntStateOf(0) }
    LaunchedEffect(list.isScrollInProgress) {
        if (list.isScrollInProgress) horizonCollapseTrigger++
    }
    val motionEnabled = rememberVipiMotionEnabled()
    var followingLatest by remember(groupID) { mutableStateOf(true) }
    var newMessagesBelow by remember(groupID) { mutableIntStateOf(0) }
    var knownMessageIds by remember(groupID) { mutableStateOf<Set<UUID>?>(null) }
    var composerFocused by remember(groupID) { mutableStateOf(false) }
    var walkieRevealHeightDp by remember(groupID) { mutableStateOf(0.dp) }
    var revealCueVisible by remember { mutableStateOf(false) }
    val deepStuckTracker = remember(groupID) { DeepImmersionStuckTracker() }
    val holdEducation = remember(session) { HoldEducation(session.store.vault) }
    val context = LocalContext.current
    val (groupPhotoRepository, groupVoiceDrafts) = rememberGroupMediaSession(session)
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
    val gestures = rememberGroupGesturesWithHints(session, groupID, translation.mode, scope)
    val gestureCoach = rememberBoundGestureDiscoveryCoach(gestures)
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
    DisposableEffect(lifecycle, audio, session, groupID, chat, group?.effectiveMemberCount) {
        val owner = Any()
        val autoplayAllowed = GroupsV2LargeRoomGuard.allowsContinuousTtsAutoplay(group)
        if (!autoplayAllowed && audio.enabled) audio.setAutoplayEnabled(false)
        session.observe(owner) { message ->
            if (
                WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                    text = message.text,
                    attachments = message.attachments,
                    isOutgoing = message.sender == session.account,
                    isForeground = foreground,
                    isVoiceCallActive = CallAudioArbitration.isVoiceCallActive,
                    isSanctuaryBlocked =
                        !AloneTimeSanctuaryGate.shouldAllowIncoming(
                            context = context,
                            peerId = message.sender.toString(),
                            nowMs = chat.effectiveServerNowMs,
                        ),
                    isMessageRequest = false,
                    isBlocked = message.sender in chat.blockedPeers,
                    isSilent = message.silent,
                    messageId = message.id,
                    playedIds = qol.playedWalkieIds.snapshot(),
                ) && message.delivery == GroupDelivery.RECEIVED
            ) {
                if (qol.playedWalkieIds.markPlayed(message.id)) {
                    qol.autoPlayVoiceMessageId = message.id
                    qol.autoPlayVoiceTrigger++
                }
            } else if (
                autoplayAllowed &&
                    GroupSafetyFilter.shouldAutoplay(message, groupID, chat.blockedPeers) &&
                    foreground
            ) {
                val id = message.id
                audio.offerStored(message.renderID) { session.messageOriginal(groupID, id) }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (event == Lifecycle.Event.ON_STOP) {
                if (draftLoaded) session.flushDraft(groupID)
                audio.background()
                speech.stop()
                gestures.endTouchHold()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            session.removeObserver(owner)
            lifecycle.removeObserver(observer)
            audio.setAutoplayEnabled(false)
        }
    }
    LaunchedEffect(groupID) { session.onGroupOpened(groupID) }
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
    GroupLoadOlderMessagesEffect(
        list = list,
        session = session,
        groupID = groupID,
        hasOlderMessages = hasOlderMessages,
        readEntries = { pagedEntries },
        onHasOlderChange = { hasOlderMessages = it },
        onEntriesChange = { pagedEntries = it },
    )
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val imeVisible by
        remember(imeInsets, density) { derivedStateOf { imeInsets.getBottom(density) > 0 } }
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
                contentWindowInsets =
                    WindowInsets.systemBars.only(ConversationWindowInsets.scaffoldSides),
            ) { padding ->
                val topBarHeightDp = with(density) { topBarHeightPx.toDp() }
                val onChatPage = pagerState.currentPage == ChatArtifactPage.CHAT.index
                val deepHeaderTooltip =
                    rememberGroupDeepHeaderTooltip(
                        messages = messages,
                        selfAccount = session.account,
                        source = source,
                        target = target,
                        isActiveMember = isActiveMember,
                        tracker = deepStuckTracker,
                        gestures = gestures,
                        deepModeActive = translation.mode == ImmersionMode.FULL_MESSAGES,
                        imeVisible = imeVisible,
                        onChatPage = onChatPage,
                    ) {
                        audio.stopPlayback()
                        changeMode(ImmersionMode.NEW_WORD)
                    }
                val overlapTopDp =
                    if (onChatPage) {
                        (topBarHeightDp - ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP.dp)
                            .coerceAtLeast(0.dp)
                    } else {
                        topBarHeightDp
                    }
                Box(
                    Modifier.fillMaxSize()
                        .padding(bottom = padding.calculateBottomPadding())
                        .consumeWindowInsets(
                            PaddingValues(bottom = padding.calculateBottomPadding())
                        )
                        .windowInsetsPadding(ConversationWindowInsets.horizontalContent())
                        .imePadding()
                ) {
                    GroupConversationTopBarSlot(
                        GroupTopBarSlotParams(
                            chat,
                            session,
                            groupID,
                            group,
                            revision,
                            messages,
                            translation,
                            audio,
                            switcher,
                            source,
                            target,
                            defaultTarget,
                            targetUsesDefault,
                            changeMode,
                            onLanguage,
                            onUseDefaultLanguage,
                            onInfo,
                            { qol.showSearchSheet = true },
                            qol.plans,
                            horizonCollapseTrigger,
                            deepHeaderTooltip,
                            { topBarHeightPx = it },
                            onBack,
                        )
                    )
                    Column(Modifier.fillMaxSize().padding(top = overlapTopDp).zIndex(1f)) {
                        val deepTooltipVisible =
                            deepHeaderTooltip.visible &&
                                !imeVisible &&
                                pagerState.currentPage == ChatArtifactPage.CHAT.index
                        val groupRail =
                            rememberGroupFloatingRailBundle(
                                env =
                                    GroupFloatingActionEnv(
                                        session,
                                        safetyNotice,
                                        actionError,
                                        composerIssue,
                                        source,
                                        target,
                                        translation,
                                        switcher,
                                        speech,
                                        downloadsEnabled,
                                        voiceHelp,
                                        warmups,
                                        imeVisible,
                                        scope,
                                        isActiveMember,
                                        notificationPrompts,
                                        notificationPreviews,
                                        onNotificationPermission,
                                        { safetyNotice = null },
                                        { actionError = false },
                                    ),
                                suppressed = !onChatPage,
                            )
                        Box(
                            Modifier.weight(1f)
                                .fillMaxWidth()
                                .recordTimelineViewportTop(gestures.actions)
                        ) {
                            ChatArtifactsHorizontalPager(
                                pagerState = pagerState,
                                artifactsEnabled = true,
                                swipeEnabled = !imeVisible && !overlayOpen,
                                motionEnabled = motionEnabled,
                                scope = scope,
                                chatContent = {
                                    GroupConversationTimeline(
                                        GroupTimelineData(
                                            session,
                                            groupID,
                                            group,
                                            messages,
                                            heldMessages,
                                            people,
                                            revision,
                                            ref,
                                            translation,
                                            gestures,
                                            audio,
                                            draftActions,
                                        ),
                                        GroupTimelineState(
                                            blockedPeers,
                                            highlight,
                                            followingLatest,
                                            newMessagesBelow,
                                            motionEnabled,
                                            composerFocused,
                                            revealCueVisible || !foreground,
                                            savedMessageIds,
                                            qol.activeDigest,
                                            qol.jumpBackAnchor,
                                            gestureCoach = gestureCoach,
                                            deepTooltipVisible = deepTooltipVisible,
                                            isActiveMember = isActiveMember,
                                            autoPlayVoiceMessageId = qol.autoPlayVoiceMessageId,
                                            autoPlayVoiceTrigger = qol.autoPlayVoiceTrigger,
                                        ),
                                        GroupTimelineHost(
                                            inputFocus,
                                            list,
                                            scope,
                                            chat,
                                            qol.plans,
                                            groupPhotoRepository,
                                            ::author,
                                        ),
                                        GroupTimelineActions(
                                            { highlight = it },
                                            ::updateDraftText,
                                            onInfo,
                                            { actionError = it },
                                            {
                                                followingLatest = true
                                                newMessagesBelow = 0
                                                qol.jumpBackAnchor = null
                                            },
                                            { selected ->
                                                reportTarget =
                                                    GroupReportTarget(
                                                        selected.sender,
                                                        author(selected.sender),
                                                        selected,
                                                    )
                                            },
                                            { senderId, senderName ->
                                                reportTarget =
                                                    GroupReportTarget(senderId, senderName, null)
                                            },
                                            { senderId, senderName ->
                                                audio.stopPlayback()
                                                blockTarget =
                                                    GroupMemberBlockTarget(senderId, senderName)
                                            },
                                        ),
                                        buildGroupTimelineQolActions(
                                            GroupTimelineQolInput(
                                                context = context,
                                                session = session,
                                                ref = ref,
                                                qol = qol,
                                                messages = messages,
                                                heldCount = heldMessages.size,
                                                list = list,
                                                motionEnabled = motionEnabled,
                                                scope = scope,
                                                jumpFromArtifact = ::jumpFromArtifact,
                                                onJumpLatest = {
                                                    followingLatest = true
                                                    newMessagesBelow = 0
                                                },
                                                onHighlight = { highlight = it },
                                                onWalkieRevealHeightChanged = {
                                                    walkieRevealHeightDp = it
                                                },
                                            )
                                        ),
                                        bottomPadding = groupRail.timelineBottomPadding,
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
                                    GroupArtifactMediaPane(
                                        chat = chat,
                                        session = session,
                                        groupID = groupID,
                                        ref = ref,
                                        revision = revision,
                                        blockedPeers = blockedPeers,
                                        messages = messages,
                                        photoRepository = groupPhotoRepository,
                                        translation = translation,
                                        author = ::author,
                                        onJumpToMessage = { targetId ->
                                            jumpFromArtifact(targetId, JumpBackSource.MEDIA_DRAWER)
                                        },
                                    )
                                },
                            )
                            GroupFloatingActionRailHost(
                                env = groupRail.env,
                                suppressed = !onChatPage,
                                action = groupRail.action,
                                usePrecomputedAction = true,
                                modifier =
                                    Modifier.align(Alignment.BottomEnd)
                                        .padding(
                                            end = 14.dp,
                                            bottom =
                                                if (onChatPage) walkieRevealHeightDp + 10.dp
                                                else 10.dp,
                                        ),
                            )
                        }
                        GroupReadReceiptEffects(
                            groupID = groupID,
                            foreground = foreground,
                            session = session,
                            messages = messages,
                            list = list,
                        )
                        GroupConversationFooterHost(
                            GroupConversationFooterParams(
                                page = pagerState.currentPage,
                                artifactCounts = artifactCounts,
                                imeVisible = imeVisible,
                                isActiveMember = isActiveMember,
                                selectArtifactPage = ::selectArtifactPage,
                                chat = chat,
                                session = session,
                                groupID = groupID,
                                group = group,
                                messages = messages,
                                translation = translation,
                                draftActions = draftActions,
                                text = text,
                                onTextChange = ::updateDraftText,
                                onClearText = {
                                    deepStuckTracker.recordReplySent()
                                    clearDraftText()
                                },
                                inputFocus = inputFocus,
                                composerFocused = composerFocused,
                                onFocusChange = { composerFocused = it },
                                groupPhotoRepository = groupPhotoRepository,
                                groupVoiceDrafts = groupVoiceDrafts,
                                chrome =
                                    GroupComposerChromeState(
                                        speech,
                                        target,
                                        downloadsEnabled,
                                        voiceHelp,
                                        warmups,
                                        actionError,
                                        notificationPrompts,
                                        {
                                            if (audio.enabled || audio.manualMessage != null)
                                                audio.stopPlayback()
                                        },
                                        { qol.showTabSplitSheet = true },
                                        qol.plans,
                                        imeVisible = imeVisible,
                                        onIssueSnapshotChanged = { composerIssue = it },
                                    ),
                                author = ::author,
                                scope = scope,
                            )
                        )
                    }
                }
            }
            GroupConversationTrailingOverlays(
                GroupTrailingOverlaysParams(
                    gestures = gestures,
                    speech = speech,
                    target = target,
                    audio = audio,
                    chat = chat,
                    session = session,
                    ref = ref,
                    group = group,
                    messages = messages,
                    translation = translation,
                    qol = qol,
                    author = ::author,
                    scope = scope,
                    onSafetyNotice = { safetyNotice = it },
                    onSelectSearchHit = { jumpFromArtifact(it, JumpBackSource.SEARCH) },
                    reportTarget = reportTarget,
                    blockTarget = blockTarget,
                    blockBusy = blockBusy,
                    onBlockBusyChange = { blockBusy = it },
                    onDismissReport = { reportTarget = null },
                    onDismissBlock = { blockTarget = null },
                    onBlockedV1 = {
                        audio.stopPlayback()
                        onBack()
                    },
                )
            )
        }
    }
}

@Composable
private fun rememberGroupDeepHeaderTooltip(
    messages: List<GroupMessage>,
    selfAccount: UUID,
    source: String,
    target: String,
    isActiveMember: Boolean,
    tracker: DeepImmersionStuckTracker,
    gestures: co.fallsoft.vipi.immersion.FullMessageGestures,
    deepModeActive: Boolean,
    imeVisible: Boolean,
    onChatPage: Boolean,
    onSwitchToShallow: () -> Unit,
): co.fallsoft.vipi.chat.DeepImmersionHeaderTooltipState {
    val hasForeign =
        remember(messages, selfAccount, source, target, isActiveMember) {
            isActiveMember &&
                messages.any { msg ->
                    isEligibleForGestureTooltip(
                        outgoing = msg.sender == selfAccount,
                        hasMediaOnlyPlaceholder = msg.hasMediaOnlyPlaceholder,
                        sourceLanguage = source,
                        targetLanguage = target,
                        withheld = msg.delivery == GroupDelivery.WITHHELD,
                    )
                }
        }
    return rememberDeepImmersionHeaderTooltipState(
        tracker = tracker,
        gestures = gestures,
        deepModeActive = deepModeActive,
        blocked = false,
        isMessageRequest = false,
        compact = false,
        hasImmersionModeAction = true,
        hasVisibleForeignMessage = hasForeign && !imeVisible && onChatPage,
        onSwitchToShallow = onSwitchToShallow,
    )
}

private data class GroupTopBarSlotParams(
    val chat: ChatSession,
    val session: GroupsSession,
    val groupID: UUID,
    val group: GroupSnapshot?,
    val revision: Int,
    val messages: List<GroupMessage>,
    val translation: ConversationTranslation,
    val audio: ConversationAutoplay,
    val switcher: co.fallsoft.vipi.immersion.PracticeLanguageSwitcher,
    val source: String,
    val target: String,
    val defaultTarget: String,
    val targetUsesDefault: Boolean,
    val changeMode: (ImmersionMode) -> Unit,
    val onLanguage: (String) -> Unit,
    val onUseDefaultLanguage: () -> Unit,
    val onInfo: () -> Unit,
    val onOpenSearch: () -> Unit,
    val plans: co.fallsoft.vipi.chat.CollabPlanSheetState?,
    val horizonCollapseTrigger: Int,
    val deepImmersionTooltip: co.fallsoft.vipi.chat.DeepImmersionHeaderTooltipState?,
    val onTopBarHeightChanged: (Int) -> Unit,
    val onBack: () -> Unit,
)

@Composable
private fun androidx.compose.foundation.layout.BoxScope.GroupConversationTopBarSlot(
    p: GroupTopBarSlotParams
) {
    Box(Modifier.align(Alignment.TopCenter).zIndex(0f)) {
        GroupConversationTopBar(
            chat = p.chat,
            session = p.session,
            groupID = p.groupID,
            group = p.group,
            revision = p.revision,
            messages = p.messages,
            translation = p.translation,
            audio = p.audio,
            switcher = p.switcher,
            language =
                GroupTopBarLanguageState(
                    source = p.source,
                    target = p.target,
                    defaultTarget = p.defaultTarget,
                    targetUsesDefault = p.targetUsesDefault,
                    changeMode = p.changeMode,
                    onLanguage = p.onLanguage,
                    onUseDefaultLanguage = p.onUseDefaultLanguage,
                ),
            plans = p.plans,
            horizonCollapseTrigger = p.horizonCollapseTrigger,
            deepImmersionTooltip = p.deepImmersionTooltip,
            actions =
                GroupTopBarActions(
                    onInfo = p.onInfo,
                    onOpenSearch = p.onOpenSearch,
                    onTopBarHeightChanged = p.onTopBarHeightChanged,
                    onBack = p.onBack,
                ),
        )
    }
}

private data class GroupTrailingOverlaysParams(
    val gestures: co.fallsoft.vipi.immersion.FullMessageGestures,
    val speech: SpeechPlayback,
    val target: String,
    val audio: ConversationAutoplay,
    val chat: ChatSession,
    val session: GroupsSession,
    val ref: ConversationRef.Group,
    val group: GroupSnapshot?,
    val messages: List<GroupMessage>,
    val translation: ConversationTranslation,
    val qol: GroupConversationQolState,
    val author: (UUID) -> String,
    val scope: kotlinx.coroutines.CoroutineScope,
    val onSafetyNotice: (String?) -> Unit,
    val onSelectSearchHit: (UUID) -> Unit,
    val reportTarget: GroupReportTarget?,
    val blockTarget: GroupMemberBlockTarget?,
    val blockBusy: Boolean,
    val onBlockBusyChange: (Boolean) -> Unit,
    val onDismissReport: () -> Unit,
    val onDismissBlock: () -> Unit,
    val onBlockedV1: () -> Unit,
)

@Composable
private fun GroupConversationTrailingOverlays(params: GroupTrailingOverlaysParams) {
    MessageReactionOverlayHostWithGrammar(
        params.gestures,
        params.speech,
        params.target,
        params.audio,
    )
    GroupConversationQolOverlays(
        chat = params.chat,
        session = params.session,
        ref = params.ref,
        group = params.group,
        messages = params.messages,
        translation = params.translation,
        qol = params.qol,
        author = params.author,
        scope = params.scope,
        onError = params.onSafetyNotice,
        onSelectSearchHit = params.onSelectSearchHit,
    )
    GroupConversationSafetyDialogs(
        chat = params.chat,
        session = params.session,
        group = params.group,
        reportTarget = params.reportTarget,
        blockTarget = params.blockTarget,
        blockBusy = params.blockBusy,
        onBlockBusyChange = params.onBlockBusyChange,
        onDismissReport = params.onDismissReport,
        onReported = params.onSafetyNotice,
        onDismissBlock = params.onDismissBlock,
        onBlockedV1 = params.onBlockedV1,
    )
}

private data class GroupTimelineQolInput(
    val context: android.content.Context,
    val session: GroupsSession,
    val ref: ConversationRef.Group,
    val qol: GroupConversationQolState,
    val messages: List<GroupMessage>,
    val heldCount: Int,
    val list: androidx.compose.foundation.lazy.LazyListState,
    val motionEnabled: Boolean,
    val scope: kotlinx.coroutines.CoroutineScope,
    val jumpFromArtifact: (UUID, JumpBackSource) -> Unit,
    val onJumpLatest: () -> Unit,
    val onHighlight: (UUID?) -> Unit,
    val onWalkieRevealHeightChanged: (Dp) -> Unit = {},
)

private fun buildGroupTimelineQolActions(input: GroupTimelineQolInput): GroupTimelineQolActions =
    GroupTimelineQolActions(
        { input.qol.unreadDigestDismissed = true },
        {
            jumpBackInGroupConversation(
                input.qol,
                input.messages,
                input.heldCount,
                input.list,
                input.onJumpLatest,
                input.onHighlight,
                input.motionEnabled,
                input.scope,
            )
        },
        { input.qol.jumpBackAnchor = null },
        { msg ->
            toggleSavedMessageWithFeedback(
                input.context,
                input.session.store.vault,
                input.ref,
                msg.id,
                msg.sender,
                msg.text,
                msg.createdAt,
            ) {
                input.session.revision++
            }
        },
        { msg ->
            input.qol.remindTarget =
                MessageReminderTarget(msg.id, msg.sender, msg.text, msg.createdAt)
        },
        input.jumpFromArtifact,
        { input.qol.consumeAutoPlay(it) },
        input.onWalkieRevealHeightChanged,
    )

private data class GroupConversationFooterParams(
    val page: Int,
    val artifactCounts: co.fallsoft.vipi.chat.ChatArtifactCounts,
    val imeVisible: Boolean,
    val isActiveMember: Boolean,
    val selectArtifactPage: (ChatArtifactPage) -> Unit,
    val chat: ChatSession,
    val session: GroupsSession,
    val groupID: UUID,
    val group: GroupSnapshot?,
    val messages: List<GroupMessage>,
    val translation: ConversationTranslation,
    val draftActions: MessageActionDraft,
    val text: String,
    val onTextChange: (String) -> Unit,
    val onClearText: () -> Unit,
    val inputFocus: FocusRequester,
    val composerFocused: Boolean,
    val onFocusChange: (Boolean) -> Unit,
    val groupPhotoRepository: AttachmentRepository,
    val groupVoiceDrafts: VoiceDrafts,
    val chrome: GroupComposerChromeState,
    val author: (UUID) -> String,
    val scope: kotlinx.coroutines.CoroutineScope,
)

@Composable
private fun GroupConversationFooterHost(params: GroupConversationFooterParams) {
    co.fallsoft.vipi.immersion.ViewportVoicePracticeDockHost {
        if (params.page == ChatArtifactPage.CHAT.index) {
            androidx.compose.foundation.layout.Column {
                if (!params.imeVisible) {
                    ChatArtifactModeStrip(
                        params.page,
                        params.artifactCounts,
                        params.selectArtifactPage,
                    )
                }
                GroupConversationComposer(
                    mediaHost =
                        GroupComposerMediaHost(
                            params.chat,
                            params.groupPhotoRepository,
                            params.groupVoiceDrafts,
                        ),
                    session = params.session,
                    groupID = params.groupID,
                    group = params.group,
                    messages = params.messages,
                    translation = params.translation,
                    draftActions = params.draftActions,
                    text = params.text,
                    onTextChange = params.onTextChange,
                    onClearText = params.onClearText,
                    inputFocus = params.inputFocus,
                    composerFocused = params.composerFocused,
                    onFocusChange = params.onFocusChange,
                    chrome = params.chrome,
                    author = params.author,
                    scope = params.scope,
                )
            }
        } else {
            ChatArtifactFooterOnly(
                params.page,
                params.artifactCounts,
                params.imeVisible,
                params.selectArtifactPage,
            )
        }
    }
}

@Composable
private fun GroupLoadOlderMessagesEffect(
    list: androidx.compose.foundation.lazy.LazyListState,
    session: GroupsSession,
    groupID: UUID,
    hasOlderMessages: Boolean,
    readEntries: () -> List<Pair<String, GroupMessage>>,
    onHasOlderChange: (Boolean) -> Unit,
    onEntriesChange: (List<Pair<String, GroupMessage>>) -> Unit,
) {
    var loadingOlder by remember(session, groupID) { mutableStateOf(false) }
    LaunchedEffect(list, groupID, hasOlderMessages) {
        snapshotFlow { list.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { firstIndex ->
                if (firstIndex <= 3 && hasOlderMessages && !loadingOlder) {
                    val current = readEntries()
                    val oldestCursor = current.minOfOrNull { it.first } ?: return@collect
                    loadingOlder = true
                    try {
                        val olderDesc =
                            withContext(Dispatchers.IO) {
                                suspendRunCatching {
                                        session.pageMessages(
                                            groupID,
                                            before = oldestCursor,
                                            limit = 50,
                                        )
                                    }
                                    .getOrDefault(emptyList())
                            }
                        if (olderDesc.isEmpty()) {
                            onHasOlderChange(false)
                        } else {
                            val seen = current.mapTo(HashSet()) { it.second.id }
                            val olderChrono =
                                olderDesc.asReversed().filter { seen.add(it.second.id) }
                            onEntriesChange(GroupMessage.sortedEntries(olderChrono + current))
                            onHasOlderChange(olderDesc.size == 50)
                        }
                    } finally {
                        loadingOlder = false
                    }
                }
            }
    }
}

@Composable
private fun GroupDraftLifecycleEffect(
    session: GroupsSession,
    groupID: UUID,
    draftLoaded: Boolean,
    onLoaded: (String) -> Unit,
) {
    LaunchedEffect(session, groupID) {
        val loaded =
            withContext(Dispatchers.IO) {
                suspendRunCatching { session.draft(groupID) }.getOrDefault("")
            }
        if (!draftLoaded) onLoaded(loaded)
    }
    DisposableEffect(session, groupID) {
        onDispose { if (draftLoaded) session.flushDraft(groupID) }
    }
}

@Composable
private fun rememberGroupMediaSession(
    session: GroupsSession
): Pair<AttachmentRepository, VoiceDrafts> {
    val context = LocalContext.current
    val repo =
        remember(context, session.account) {
            AttachmentRepository(context.applicationContext, session.account)
        }
    val drafts =
        remember(session.store.vault, repo) {
            VoiceDrafts(session.store.vault, repo, scopePrefix = "group")
        }
    DisposableEffect(drafts) { onDispose { drafts.close() } }
    return repo to drafts
}

@Composable
private fun GroupArtifactMediaPane(
    chat: ChatSession,
    session: GroupsSession,
    groupID: UUID,
    ref: ConversationRef.Group,
    revision: Int,
    blockedPeers: Set<UUID>,
    messages: List<GroupMessage>,
    photoRepository: AttachmentRepository,
    translation: ConversationTranslation,
    author: (UUID) -> String,
    onJumpToMessage: (UUID) -> Unit,
) {
    ChatInlineMediaPane(
        vault = session.store.vault,
        ref = ref,
        isGroup = true,
        revision = revision,
        blockedSenders = blockedPeers,
        photoRepository = photoRepository,
        translation = translation,
        author = author,
        openPhoto = { manifest ->
            val sender =
                messages.firstOrNull { m -> m.attachments.any { it.id == manifest.id } }?.sender
                    ?: session.account
            chat.viewGroupPhoto(groupID, sender, manifest, photoRepository)
        },
        onJumpToMessage = onJumpToMessage,
        onSavedChanged = { session.revision++ },
    )
}

@Composable
private fun GroupConversationSafetyDialogs(
    chat: ChatSession,
    session: GroupsSession,
    group: GroupSnapshot?,
    reportTarget: GroupReportTarget?,
    blockTarget: GroupMemberBlockTarget?,
    blockBusy: Boolean,
    onBlockBusyChange: (Boolean) -> Unit,
    onDismissReport: () -> Unit,
    onReported: (String) -> Unit,
    onDismissBlock: () -> Unit,
    onBlockedV1: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    reportTarget?.let { targetReport ->
        GroupHumanReportDialog(
            chat = chat,
            target = targetReport,
            onDismiss = onDismissReport,
            onReported = onReported,
            scope = scope,
        )
    }
    GroupMemberBlockDialogs(
        chat = chat,
        session = session,
        target = blockTarget,
        busy = blockBusy,
        onBusyChange = onBlockBusyChange,
        onDismiss = onDismissBlock,
        onBlocked = onBlockedV1,
        scope = scope,
        isV2 = group?.isV2 == true,
    )
}

@Composable
private fun GroupReadReceiptEffects(
    groupID: UUID,
    foreground: Boolean,
    session: GroupsSession,
    messages: List<GroupMessage>,
    list: androidx.compose.foundation.lazy.LazyListState,
) {
    val readable =
        remember(messages, session.account) {
            messages
                .filter { it.delivery == GroupDelivery.RECEIVED && it.sender != session.account }
                .map { it.id }
                .toSet()
        }
    LaunchedEffect(groupID, foreground) {
        if (foreground) {
            withContext(Dispatchers.IO) {
                suspendRunCatching { session.clearManualUnread(groupID) }
            }
        }
    }
    LaunchedEffect(groupID, foreground, list, readable) {
        if (readable.isEmpty()) return@LaunchedEffect
        snapshotFlow { list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? UUID }.toSet() }
            .distinctUntilChanged()
            .collect { visible ->
                if (foreground && visible.isNotEmpty()) {
                    val visibleReadable = visible.intersect(readable)
                    if (visibleReadable.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            suspendRunCatching { session.markRead(groupID, visibleReadable) }
                        }
                    }
                }
            }
    }
}
