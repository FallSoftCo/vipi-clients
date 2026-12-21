package co.fallsoft.vipi.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.BottomAnchoredTimeline
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabPlanSheetState
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.JumpBackAnchor
import co.fallsoft.vipi.chat.JumpBackSource
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.ReactionCornerHintStore
import co.fallsoft.vipi.chat.TimelineDayDivider
import co.fallsoft.vipi.chat.TimelineDayEntry
import co.fallsoft.vipi.chat.TimelineFloatingControlsBar
import co.fallsoft.vipi.chat.UnreadDigest
import co.fallsoft.vipi.chat.UnreadDigestCard
import co.fallsoft.vipi.chat.animateOrJumpToItem
import co.fallsoft.vipi.chat.buildTimelineEntries
import co.fallsoft.vipi.chat.latestGroupReactionCornerHintMessageId
import co.fallsoft.vipi.chat.rememberOverlayBlurModifiers
import co.fallsoft.vipi.chat.timelineItemIndexForId
import co.fallsoft.vipi.immersion.ChatGesturesFloatingBanner
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.ui.VipiMotion
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BoxScope.GroupConversationTimeline(
    session: GroupsSession,
    groupID: UUID,
    group: GroupSnapshot?,
    messages: List<GroupMessage>,
    heldMessages: List<GroupIncoming>,
    people: List<ChatProfile>,
    revision: Int,
    ref: ConversationRef.Group,
    translation: ConversationTranslation,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay,
    draftActions: MessageActionDraft,
    inputFocus: FocusRequester,
    list: LazyListState,
    blockedPeers: Set<UUID> = emptySet(),
    highlight: UUID?,
    followingLatest: Boolean,
    newMessagesBelow: Int,
    motionEnabled: Boolean,
    gesturesGuideDismissed: Boolean,
    composerFocused: Boolean,
    deferGesturesBanner: Boolean,
    author: (UUID) -> String,
    onHighlight: (UUID?) -> Unit,
    onCopyDraft: (String) -> Unit,
    onInfo: () -> Unit,
    onActionError: (Boolean) -> Unit,
    onJumpToLatest: () -> Unit,
    onOpenGesturesGuide: () -> Unit,
    onDismissGesturesGuide: () -> Unit,
    onReportMessage: (GroupMessage) -> Unit,
    onReportPerson: (UUID, String) -> Unit,
    onBlockSender: (UUID, String) -> Unit,
    unreadDigest: UnreadDigest? = null,
    onDismissUnreadDigest: () -> Unit = {},
    jumpBackAnchor: JumpBackAnchor? = null,
    onJumpBack: () -> Unit = {},
    onDismissJumpBack: () -> Unit = {},
    savedMessageIds: Set<UUID> = emptySet(),
    onToggleSaveMessage: ((GroupMessage) -> Unit)? = null,
    onRemindMessage: ((GroupMessage) -> Unit)? = null,
    onJumpToMessageWithSource: (UUID, JumpBackSource) -> Unit = { _, _ -> },
    chat: ChatSession? = null,
    plans: CollabPlanSheetState? = null,
    scope: CoroutineScope,
) {
    val rowBlurModifier =
        rememberOverlayBlurModifiers(gestures.actions.overlay != null, motionEnabled).rowModifier
    val timelineEntries =
        remember(messages, unreadDigest) {
            buildTimelineEntries(messages, { it.createdAt }, { it.id }, unreadDigest = unreadDigest)
        }
    var latestReactionHintId by remember(ref) { mutableStateOf<UUID?>(null) }
    LaunchedEffect(
        session.store.vault,
        ref,
        messages,
        revision,
        blockedPeers,
        gestures.actions.reactionCornerOpens,
    ) {
        latestReactionHintId =
            if (gestures.actions.reactionCornerOpens >= ReactionCornerHintStore.RETIREMENT_OPENS) {
                null
            } else {
                val vault = session.store.vault
                withContext(Dispatchers.IO) {
                    latestGroupReactionCornerHintMessageId(messages, blockedPeers) { msg ->
                        ConversationReactions(vault).visible(ref, msg.id, msg.sender).isNotEmpty()
                    }
                }
            }
    }
    val leadingItems = (if (messages.isEmpty()) 1 else 0) + heldMessages.size
    Column(Modifier.fillMaxSize()) {
        ChatGesturesFloatingBanner(
            dismissed = gesturesGuideDismissed,
            composing = composerFocused,
            deferred = deferGesturesBanner,
            onOpenGuide = onOpenGesturesGuide,
            onDismiss = {
                ChatGesturesGuideStore.dismiss(session.store.vault)
                onDismissGesturesGuide()
            },
            modifier = Modifier.align(Alignment.CenterHorizontally).then(rowBlurModifier),
        )
        BottomAnchoredTimeline(
            list = list,
            followingLatest = followingLatest,
            hasMessages = messages.isNotEmpty(),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                Modifier.fillMaxSize().fullMessageGestures(gestures),
                state = list,
                contentPadding =
                    PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (messages.isEmpty())
                    item(key = "group-empty") { GroupEmptyTimelineHeader(rowBlurModifier) }
                items(heldMessages, key = { "held:${it.routed.envelope.id}" }) {
                    Column(
                        Modifier.animateItem(
                                fadeInSpec = VipiMotion.fadeSpec(motionEnabled),
                                placementSpec = VipiMotion.smoothIntOffset(motionEnabled),
                                fadeOutSpec = VipiMotion.fadeSpec(motionEnabled),
                            )
                            .then(rowBlurModifier)
                            .fillMaxWidth()
                            .padding(16.dp),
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
                        TextButton(onClick = onInfo) {
                            Text(stringResource(R.string.group_review_sender_info))
                        }
                        TextButton(onClick = { session.retryHeld(groupID) }) {
                            Text(stringResource(R.string.group_try_open_saved_message))
                        }
                    }
                }
                items(timelineEntries, key = { it.stableKey }) { entry ->
                    val itemAnimModifier =
                        Modifier.animateItem(
                            fadeInSpec = VipiMotion.fadeSpec(motionEnabled),
                            placementSpec = VipiMotion.smoothIntOffset(motionEnabled),
                            fadeOutSpec = VipiMotion.fadeSpec(motionEnabled),
                        )
                    when (entry) {
                        is TimelineDayEntry.DayDivider ->
                            TimelineDayDivider(
                                day = entry.day,
                                timestampMs = entry.timestampMs,
                                modifier = itemAnimModifier.then(rowBlurModifier),
                                targetLanguage = translation.target,
                                showingMeaning = gestures.meaning,
                            )
                        is TimelineDayEntry.UnreadDigestEntry ->
                            UnreadDigestCard(
                                digest = entry.digest,
                                onJumpToMessage = { targetId ->
                                    onJumpToMessageWithSource(targetId, JumpBackSource.DIGEST)
                                },
                                onDismiss = onDismissUnreadDigest,
                                modifier = itemAnimModifier.then(rowBlurModifier),
                                motionEnabled = motionEnabled,
                            )
                        is TimelineDayEntry.Message -> {
                            val message = entry.item
                            val isSelected = gestures.actions.overlay?.id == message.id.toString()
                            GroupMessageRow(
                                session = session,
                                groupID = groupID,
                                group = group,
                                message = message,
                                messages = messages,
                                people = people,
                                revision = revision,
                                ref = ref,
                                translation = translation,
                                gestures = gestures,
                                audio = audio,
                                draftActions = draftActions,
                                inputFocus = inputFocus,
                                list = list,
                                highlight = highlight,
                                onHighlight = onHighlight,
                                author = author,
                                onCopyDraft = onCopyDraft,
                                onInfo = onInfo,
                                onActionError = onActionError,
                                scope = scope,
                                heldCount = heldMessages.size,
                                rowModifier =
                                    itemAnimModifier.then(
                                        if (isSelected) Modifier.zIndex(1f) else rowBlurModifier
                                    ),
                                spotlight = isSelected,
                                showReactionCornerHint = message.id == latestReactionHintId,
                                quoteJumpIndex = { targetId ->
                                    timelineItemIndexForId(
                                        timelineEntries,
                                        targetId,
                                        leadingItemCount = leadingItems,
                                    )
                                },
                                onReportMessage = onReportMessage,
                                onReportPerson = onReportPerson,
                                onBlockSender = onBlockSender,
                                saved = message.id in savedMessageIds,
                                onToggleSave = onToggleSaveMessage,
                                onRemindMe = onRemindMessage,
                                onJumpToQuote = { targetId ->
                                    onJumpToMessageWithSource(targetId, JumpBackSource.QUOTE_REPLY)
                                },
                                chat = chat,
                                plans = plans,
                            )
                        }
                    }
                }
            }
        }
    }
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

@Composable
private fun GroupEmptyTimelineHeader(modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.group_empty_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            stringResource(R.string.group_empty_detail),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            stringResource(R.string.chat_gestures_inline_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
