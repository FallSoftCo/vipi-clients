package co.fallsoft.vipi.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import co.fallsoft.vipi.R
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonPolicy
import co.fallsoft.vipi.broadcasts.topEdgeVerticalFade
import co.fallsoft.vipi.chat.BASE_TIMELINE_BOTTOM_PADDING_DP
import co.fallsoft.vipi.chat.BottomAnchoredTimeline
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabPlanSheetState
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.GestureDiscoveryCoach
import co.fallsoft.vipi.chat.JumpBackAnchor
import co.fallsoft.vipi.chat.JumpBackSource
import co.fallsoft.vipi.chat.LongPressDisambiguationTooltip
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.ReactionCornerHintStore
import co.fallsoft.vipi.chat.TimelineDayDivider
import co.fallsoft.vipi.chat.TimelineDayEntry
import co.fallsoft.vipi.chat.TimelineFloatingControlsBar
import co.fallsoft.vipi.chat.UnreadDigest
import co.fallsoft.vipi.chat.UnreadDigestCard
import co.fallsoft.vipi.chat.VipiEmptyTimelineCard
import co.fallsoft.vipi.chat.animateOrJumpToItem
import co.fallsoft.vipi.chat.buildTimelineEntries
import co.fallsoft.vipi.chat.computeGroupBurstFlags
import co.fallsoft.vipi.chat.isEligibleForGestureTooltip
import co.fallsoft.vipi.chat.latestGroupReactionCornerHintMessageId
import co.fallsoft.vipi.chat.rememberOverlayBlurModifiers
import co.fallsoft.vipi.chat.timelineItemIndexForId
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.ui.ConversationWallpaperBackdrop
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import co.fallsoft.vipi.ui.rememberWaterClock
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class GroupTimelineData(
    val session: GroupsSession,
    val groupID: UUID,
    val group: GroupSnapshot?,
    val messages: List<GroupMessage>,
    val heldMessages: List<GroupIncoming>,
    val people: List<ChatProfile>,
    val revision: Int,
    val ref: ConversationRef.Group,
    val translation: ConversationTranslation,
    val gestures: FullMessageGestures,
    val audio: ConversationAutoplay,
    val draftActions: MessageActionDraft,
)

internal data class GroupTimelineState(
    val blockedPeers: Set<UUID> = emptySet(),
    val highlight: UUID?,
    val followingLatest: Boolean,
    val newMessagesBelow: Int,
    val motionEnabled: Boolean,
    val composerFocused: Boolean,
    val deferGesturesBanner: Boolean,
    val savedMessageIds: Set<UUID> = emptySet(),
    val unreadDigest: UnreadDigest? = null,
    val jumpBackAnchor: JumpBackAnchor? = null,
    val gestureCoach: GestureDiscoveryCoach? = null,
    val deepTooltipVisible: Boolean = false,
    val isActiveMember: Boolean = true,
    val autoPlayVoiceMessageId: UUID? = null,
    val autoPlayVoiceTrigger: Int = 0,
)

internal data class GroupTimelineHost(
    val inputFocus: FocusRequester,
    val list: LazyListState,
    val scope: CoroutineScope,
    val chat: ChatSession? = null,
    val plans: CollabPlanSheetState? = null,
    val photoRepository: AttachmentRepository? = null,
    val author: (UUID) -> String,
)

@Immutable
internal data class GroupTimelineActions(
    val onHighlight: (UUID?) -> Unit,
    val onCopyDraft: (String) -> Unit,
    val onInfo: () -> Unit,
    val onActionError: (Boolean) -> Unit,
    val onJumpToLatest: () -> Unit,
    val onReportMessage: (GroupMessage) -> Unit,
    val onReportPerson: (UUID, String) -> Unit,
    val onBlockSender: (UUID, String) -> Unit,
)

@Immutable
internal data class GroupTimelineQolActions(
    val onDismissUnreadDigest: () -> Unit = {},
    val onJumpBack: () -> Unit = {},
    val onDismissJumpBack: () -> Unit = {},
    val onToggleSaveMessage: ((GroupMessage) -> Unit)? = null,
    val onRemindMessage: ((GroupMessage) -> Unit)? = null,
    val onJumpToMessageWithSource: (UUID, JumpBackSource) -> Unit = { _, _ -> },
    val onVoiceAutoPlayConsumed: ((UUID) -> Unit)? = null,
    val onWalkieRevealHeightChanged: (Dp) -> Unit = {},
)

@Composable
internal fun BoxScope.GroupConversationTimeline(
    data: GroupTimelineData,
    state: GroupTimelineState,
    host: GroupTimelineHost,
    actions: GroupTimelineActions,
    qolActions: GroupTimelineQolActions = GroupTimelineQolActions(),
    bottomPadding: Dp = BASE_TIMELINE_BOTTOM_PADDING_DP.dp,
) {
    val session = data.session
    val groupID = data.groupID
    val group = data.group
    val messages = data.messages
    val heldMessages = data.heldMessages
    val people = data.people
    val revision = data.revision
    val ref = data.ref
    val translation = data.translation
    val gestures = data.gestures
    val audio = data.audio
    val draftActions = data.draftActions
    val blockedPeers = state.blockedPeers
    val highlight = state.highlight
    val followingLatest = state.followingLatest
    val newMessagesBelow = state.newMessagesBelow
    val motionEnabled = state.motionEnabled
    val composerFocused = state.composerFocused
    val deferGesturesBanner = state.deferGesturesBanner
    val savedMessageIds = state.savedMessageIds
    val unreadDigest = state.unreadDigest
    val jumpBackAnchor = state.jumpBackAnchor
    val inputFocus = host.inputFocus
    val list = host.list
    val scope = host.scope
    val chat = host.chat
    val plans = host.plans
    val author = host.author
    val onHighlight = actions.onHighlight
    val onCopyDraft = actions.onCopyDraft
    val onInfo = actions.onInfo
    val onActionError = actions.onActionError
    val onJumpToLatest = actions.onJumpToLatest
    val onReportMessage = actions.onReportMessage
    val onReportPerson = actions.onReportPerson
    val onBlockSender = actions.onBlockSender
    val onDismissUnreadDigest = qolActions.onDismissUnreadDigest
    val onJumpBack = qolActions.onJumpBack
    val onDismissJumpBack = qolActions.onDismissJumpBack
    val onToggleSaveMessage = qolActions.onToggleSaveMessage
    val onRemindMessage = qolActions.onRemindMessage
    val onJumpToMessageWithSource = qolActions.onJumpToMessageWithSource
    val blur = rememberOverlayBlurModifiers(gestures.actions.overlay != null, motionEnabled)
    val rowBlurModifier = blur.rowModifier
    val timelineEntries =
        remember(messages, unreadDigest) {
            buildTimelineEntries(messages, { it.createdAt }, { it.id }, unreadDigest = unreadDigest)
        }
    var latestReactionHintId =
        rememberLatestGroupReactionHintId(
            vault = session.store.vault,
            ref = ref,
            messages = messages,
            revision = revision,
            blockedPeers = blockedPeers,
            reactionCornerOpens = gestures.actions.reactionCornerOpens,
        )
    val leadingItems = (if (messages.isEmpty()) 1 else 0) + heldMessages.size
    val coachTargetMessageId =
        rememberGroupCoachTargetId(messages, session.account, translation, state.isActiveMember)
    val walkieController = remember(groupID) { GroupWalkieInlineController() }
    val walkieExpanded = walkieController.expanded
    val walkiePhotoRepo = host.photoRepository
    val walkieEnabled =
        state.isActiveMember && chat != null && walkiePhotoRepo != null && group != null
    val walkieScrollConnection =
        rememberGroupWalkieScrollConnection(
            list = list,
            enabled = walkieEnabled,
            expanded = walkieExpanded,
            isRecording = walkieController.isRecording,
            motionEnabled = motionEnabled,
            onExpand = { walkieController.expanded = true },
            onCollapse = { walkieController.expanded = false },
            controller = walkieController,
        )
    val entryBindings =
        GroupTimelineEntryBindings(
            timelineEntries = timelineEntries,
            leadingItems = leadingItems,
            latestReactionHintId = latestReactionHintId,
            coachTargetMessageId = coachTargetMessageId,
            rowBlurModifier = rowBlurModifier,
            data = data,
            state = state,
            host = host,
            actions = actions,
            qolActions = qolActions,
        )
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            GroupTimelineWaterBackdrop(translation.mode, motionEnabled, blur.backgroundModifier)
            BottomAnchoredTimeline(
                list = list,
                followingLatest = followingLatest,
                hasMessages = messages.isNotEmpty(),
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    Modifier.fillMaxSize()
                        .groupWalkiePullUpHoldPointer(walkieController, walkieEnabled)
                        .nestedScroll(walkieScrollConnection)
                        .topEdgeVerticalFade(ParticipantChatHorizonPolicy.TIMELINE_TOP_FADE_DP.dp)
                        .fullMessageGestures(gestures),
                    state = list,
                    contentPadding =
                        PaddingValues(
                            start = 18.dp,
                            end = 18.dp,
                            top = ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP.dp + 12.dp,
                            bottom = bottomPadding,
                        ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (messages.isEmpty())
                        item(key = "group-empty", contentType = "group-empty") {
                            GroupEmptyTimelineHeader(rowBlurModifier)
                        }
                    items(
                        heldMessages,
                        key = { "held:${it.routed.envelope.id}" },
                        contentType = { "held-message" },
                    ) {
                        GroupHeldReviewCard(
                            rowBlurModifier = rowBlurModifier,
                            onInfo = onInfo,
                            onRetry = { session.retryHeld(groupID) },
                            modifier =
                                Modifier.animateItem(
                                    fadeInSpec = VipiMotion.fadeSpec(motionEnabled),
                                    placementSpec = VipiMotion.smoothIntOffset(motionEnabled),
                                    fadeOutSpec = VipiMotion.fadeSpec(motionEnabled),
                                ),
                        )
                    }
                    itemsIndexed(
                        timelineEntries,
                        key = { _, e -> e.stableKey },
                        contentType = { _, e -> e.contentType },
                    ) { idx, entry ->
                        GroupTimelineEntryItem(
                            entry = entry,
                            idx = idx,
                            bindings = entryBindings,
                            modifier =
                                Modifier.animateItem(
                                    fadeInSpec = VipiMotion.fadeSpec(motionEnabled),
                                    placementSpec = VipiMotion.smoothIntOffset(motionEnabled),
                                    fadeOutSpec = VipiMotion.fadeSpec(motionEnabled),
                                ),
                        )
                    }
                }
            }
            GroupLongPressDisambiguationOverlay(state.gestureCoach, gestures, translation.source)
            TimelineFloatingControlsBar(
                jumpBackAnchor = jumpBackAnchor,
                onJumpBack = onJumpBack,
                onDismissJumpBack = onDismissJumpBack,
                showJumpToLatest = !followingLatest && messages.isNotEmpty(),
                newMessagesBelow = newMessagesBelow,
                onJumpToLatest = {
                    onJumpToLatest()
                    scope.launch {
                        list.animateOrJumpToItem(
                            (list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0),
                            motionEnabled = motionEnabled,
                        )
                    }
                },
                modifier = rowBlurModifier,
                motionEnabled = motionEnabled,
            )
        }
        if (state.isActiveMember && chat != null && group != null && walkiePhotoRepo != null) {
            GroupWalkieUnderLayerSlot(
                host =
                    GroupWalkieUnderLayerHost(
                        chat = chat,
                        session = session,
                        group = group,
                        repository = walkiePhotoRepo,
                    ),
                expanded = walkieExpanded,
                motionEnabled = motionEnabled,
                onExpand = { walkieController.expanded = true },
                onRecordingChanged = { walkieController.isRecording = it },
                onRevealHeightChanged = qolActions.onWalkieRevealHeightChanged,
                controller = walkieController,
                modifier = rowBlurModifier,
            )
        }
    }
}

private data class GroupTimelineEntryBindings(
    val timelineEntries: List<TimelineDayEntry<GroupMessage>>,
    val leadingItems: Int,
    val latestReactionHintId: UUID?,
    val coachTargetMessageId: UUID?,
    val rowBlurModifier: Modifier,
    val data: GroupTimelineData,
    val state: GroupTimelineState,
    val host: GroupTimelineHost,
    val actions: GroupTimelineActions,
    val qolActions: GroupTimelineQolActions,
)

@Composable
private fun GroupTimelineEntryItem(
    entry: TimelineDayEntry<GroupMessage>,
    idx: Int,
    bindings: GroupTimelineEntryBindings,
    modifier: Modifier = Modifier,
) {
    val data = bindings.data
    val state = bindings.state
    val host = bindings.host
    val actions = bindings.actions
    val qolActions = bindings.qolActions
    val translation = data.translation
    val gestures = data.gestures
    val rowBlurModifier = bindings.rowBlurModifier
    when (entry) {
        is TimelineDayEntry.DayDivider ->
            TimelineDayDivider(
                day = entry.day,
                timestampMs = entry.timestampMs,
                modifier = modifier.then(rowBlurModifier),
                targetLanguage = translation.target,
                showingMeaning = gestures.meaning,
            )
        is TimelineDayEntry.UnreadDigestEntry ->
            UnreadDigestCard(
                digest = entry.digest,
                onJumpToMessage = { targetId ->
                    qolActions.onJumpToMessageWithSource(targetId, JumpBackSource.DIGEST)
                },
                onDismiss = qolActions.onDismissUnreadDigest,
                modifier = modifier.then(rowBlurModifier),
                motionEnabled = state.motionEnabled,
            )
        is TimelineDayEntry.Message -> {
            val message = entry.item
            val isSelected = gestures.actions.overlay?.id == message.id.toString()
            val burst = groupBurstAt(bindings.timelineEntries, idx, message, data.session.account)
            GroupMessageRow(
                GroupMessageRowContext(
                    data.session,
                    data.groupID,
                    data.group,
                    data.messages,
                    data.people,
                    data.revision,
                    data.ref,
                    translation,
                    gestures,
                    data.audio,
                    data.draftActions,
                    host.inputFocus,
                    host.list,
                    host.scope,
                    host.author,
                    host.chat,
                    host.plans,
                    GroupMessageMediaHost(
                        photoRepository = host.photoRepository,
                        autoPlayVoiceTrigger =
                            if (state.autoPlayVoiceMessageId == message.id)
                                state.autoPlayVoiceTrigger
                            else 0,
                        onVoiceAutoPlayConsumed = qolActions.onVoiceAutoPlayConsumed,
                    ),
                ),
                GroupMessageRowState(
                    message,
                    state.highlight,
                    data.heldMessages.size,
                    isSelected,
                    message.id == bindings.latestReactionHintId,
                    message.id in state.savedMessageIds,
                    burst,
                    gestureCoach =
                        if (message.id == bindings.coachTargetMessageId) state.gestureCoach
                        else null,
                    deepTooltipVisible = state.deepTooltipVisible,
                    composing = state.composerFocused,
                    voiceActive = false,
                ),
                GroupMessageRowActions(
                    actions.onHighlight,
                    actions.onCopyDraft,
                    actions.onInfo,
                    actions.onActionError,
                    {
                        timelineItemIndexForId(
                            bindings.timelineEntries,
                            it,
                            leadingItemCount = bindings.leadingItems,
                        )
                    },
                    actions.onReportMessage,
                    actions.onReportPerson,
                    actions.onBlockSender,
                    qolActions.onToggleSaveMessage,
                    qolActions.onRemindMessage,
                    { qolActions.onJumpToMessageWithSource(it, JumpBackSource.QUOTE_REPLY) },
                ),
                modifier.then(if (isSelected) Modifier.zIndex(1f) else rowBlurModifier),
            )
        }
    }
}

@Composable
private fun rememberGroupCoachTargetId(
    messages: List<GroupMessage>,
    account: UUID,
    translation: ConversationTranslation,
    isActiveMember: Boolean,
): UUID? =
    remember(messages, account, translation.source, translation.target, isActiveMember) {
        if (!isActiveMember) null
        else
            messages
                .lastOrNull { msg ->
                    isEligibleForGestureTooltip(
                        outgoing = msg.sender == account,
                        hasMediaOnlyPlaceholder = msg.hasMediaOnlyPlaceholder,
                        sourceLanguage = translation.source,
                        targetLanguage = translation.target,
                        withheld = msg.delivery == GroupDelivery.WITHHELD,
                    )
                }
                ?.id
    }

@Composable
private fun BoxScope.GroupLongPressDisambiguationOverlay(
    coach: GestureDiscoveryCoach?,
    gestures: FullMessageGestures,
    nativeLanguageCode: String,
) {
    if (coach == null) return
    LongPressDisambiguationTooltip(
        coach = coach,
        gestures = gestures,
        nativeLanguageCode = nativeLanguageCode,
        modifier = Modifier.align(Alignment.BottomCenter),
    )
}

private fun groupBurstAt(
    entries: List<TimelineDayEntry<GroupMessage>>,
    idx: Int,
    message: GroupMessage,
    account: UUID,
) =
    computeGroupBurstFlags(
        senderId = message.sender,
        isOutgoing = message.sender == account,
        previousSenderId =
            (entries.getOrNull(idx - 1) as? TimelineDayEntry.Message<GroupMessage>)?.item?.sender,
        nextSenderId =
            (entries.getOrNull(idx + 1) as? TimelineDayEntry.Message<GroupMessage>)?.item?.sender,
    )

@Composable
private fun rememberLatestGroupReactionHintId(
    vault: co.fallsoft.vipi.crypto.VaultStore,
    ref: ConversationRef.Group,
    messages: List<GroupMessage>,
    revision: Int,
    blockedPeers: Set<UUID>,
    reactionCornerOpens: Int,
): UUID? {
    var latestReactionHintId by remember(ref) { mutableStateOf<UUID?>(null) }
    LaunchedEffect(vault, ref, messages, revision, blockedPeers, reactionCornerOpens) {
        latestReactionHintId =
            if (reactionCornerOpens >= ReactionCornerHintStore.RETIREMENT_OPENS) null
            else
                withContext(Dispatchers.IO) {
                    latestGroupReactionCornerHintMessageId(messages, blockedPeers) { msg ->
                        ConversationReactions(vault).visible(ref, msg.id, msg.sender).isNotEmpty()
                    }
                }
    }
    return latestReactionHintId
}

@Composable
private fun BoxScope.GroupTimelineWaterBackdrop(
    mode: ImmersionMode,
    motionEnabled: Boolean,
    blurModifier: Modifier,
) {
    ConversationWallpaperBackdrop(
        deep = mode == ImmersionMode.FULL_MESSAGES,
        motionEnabled = motionEnabled,
        modifier =
            Modifier.matchParentSize()
                .then(blurModifier)
                .topEdgeVerticalFade(ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP.dp),
        clock = rememberWaterClock(),
        plainBackground = prefersIncreasedContrast(),
    )
}

@Composable
private fun GroupEmptyTimelineHeader(modifier: Modifier) {
    VipiEmptyTimelineCard(
        title = stringResource(R.string.group_empty_title),
        detail = stringResource(R.string.group_empty_detail),
        modifier = modifier,
    )
}

@Composable
private fun GroupHeldReviewCard(
    rowBlurModifier: Modifier,
    onInfo: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.then(rowBlurModifier).fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.group_held_review_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.group_held_review_detail),
            style = MaterialTheme.typography.bodyLarge,
        )
        TextButton(onClick = onInfo) { Text(stringResource(R.string.group_review_sender_info)) }
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.group_try_open_saved_message))
        }
    }
}
