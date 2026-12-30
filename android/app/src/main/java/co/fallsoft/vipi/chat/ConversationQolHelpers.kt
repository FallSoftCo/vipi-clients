package co.fallsoft.vipi.chat

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.VoicePlaybackResumePolicy
import co.fallsoft.vipi.media.VoiceTimelineSlot
import co.fallsoft.vipi.media.mediaLabel
import co.fallsoft.vipi.notifications.MessageReminderWorker
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Ephemeral QoL UI state holder shared by 1:1 conversations to keep screens compact and modular.
 */
internal class DirectConversationQolState {
    var jumpBackAnchor by mutableStateOf<JumpBackAnchor?>(null)
    var initialUnreadCount by mutableIntStateOf(-1)
    var unreadDigest by mutableStateOf<UnreadDigest?>(null)
    var unreadDigestDismissed by mutableStateOf(false)
    var showSearchSheet by mutableStateOf(false)
    var remindTarget by mutableStateOf<MessageReminderTarget?>(null)
    var autoPlayVoiceMessageId by mutableStateOf<UUID?>(null)
    var autoPlayVoiceTrigger by mutableIntStateOf(0)
    val playedWalkieIds = WalkieAutoplayDeduplicator()

    fun consumeAutoPlay(messageId: UUID) {
        if (autoPlayVoiceMessageId == messageId) {
            autoPlayVoiceMessageId = null
        }
    }

    fun captureUnreadIfNeeded(
        messages: List<ChatItem>,
        threadUnread: Int,
        selfAccountId: UUID?,
        isMessageRequest: Boolean,
        blocked: Boolean,
    ) {
        if (initialUnreadCount >= 0) return
        initialUnreadCount = threadUnread
        if (
            !isMessageRequest &&
                !blocked &&
                threadUnread >= UnreadDigestBuilder.MIN_UNREAD_FOR_DIGEST
        ) {
            unreadDigest = buildDirectUnreadDigest(messages, threadUnread, selfAccountId)
        }
    }

    val activeDigest: UnreadDigest?
        get() = if (unreadDigestDismissed) null else unreadDigest
}

/** Toggles a private local bookmark in [SavedMessageStore] and shows a calm confirmation toast. */
internal fun toggleSavedMessageWithFeedback(
    context: Context,
    vault: VaultStore?,
    ref: ConversationRef,
    messageId: UUID,
    senderId: UUID?,
    excerpt: String,
    timestampMs: Long,
    onChanged: () -> Unit,
) {
    if (vault == null) return
    val saved =
        SavedMessageStore.toggleSave(
            vault = vault,
            ref = ref,
            messageId = messageId,
            senderId = senderId,
            excerpt = excerpt,
            messageTimestampMs = timestampMs,
        )
    Toast.makeText(
            context,
            if (saved) R.string.message_saved_toast else R.string.message_unsaved_toast,
            Toast.LENGTH_SHORT,
        )
        .show()
    onChanged()
}

/**
 * Schedules a 100% local WorkManager reminder and records its trigger time in [SavedMessageStore].
 */
internal fun scheduleMessageReminderWithFeedback(
    context: Context,
    accountUserId: String,
    vault: VaultStore?,
    ref: ConversationRef,
    target: MessageReminderTarget,
    preset: ReminderPreset,
    locale: Locale,
    onChanged: () -> Unit,
) {
    val triggerAtMs =
        MessageReminderWorker.schedule(
            context = context,
            accountUserId = accountUserId,
            ref = ref,
            messageId = target.messageId,
            preset = preset,
        )
    if (vault != null) {
        SavedMessageStore.setReminder(
            vault = vault,
            ref = ref,
            messageId = target.messageId,
            senderId = target.senderId,
            excerpt = target.excerpt,
            messageTimestampMs = target.messageTimestampMs,
            reminderAtMs = triggerAtMs,
        )
    }
    val formatted =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
            .format(Date(triggerAtMs))
    Toast.makeText(
            context,
            context.getString(R.string.remind_me_scheduled_toast, formatted),
            Toast.LENGTH_SHORT,
        )
        .show()
    onChanged()
}

/** Resolves the immediately next consecutive voice note message ID in a 1:1 timeline. */
internal fun resolveNextConsecutiveDirectVoiceMessageId(
    messages: List<ChatItem>,
    finishedMessageId: UUID,
): UUID? {
    val slots = messages.map { item ->
        val voice = item.attachments.firstOrNull { it.kind == AttachmentKind.VOICE }
        VoiceTimelineSlot(
            messageId = item.id.toString(),
            attachmentId = voice?.id?.toString(),
            isVoiceNote = voice != null,
        )
    }
    return VoicePlaybackResumePolicy.resolveNextConsecutiveVoiceMessageId(
            slots,
            finishedMessageId.toString(),
        )
        ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
}

/**
 * Automatically clears an active [JumpBackAnchor] once manual scrolling reaches the saved anchor.
 */
@Composable
internal fun JumpBackAutoClearEffect(
    list: LazyListState,
    anchor: JumpBackAnchor?,
    followingLatest: Boolean,
    latestMessageId: UUID?,
    onClear: () -> Unit,
) {
    val latestAnchor by rememberUpdatedState(anchor)
    val latestFollowing by rememberUpdatedState(followingLatest)
    val latestTailId by rememberUpdatedState(latestMessageId)
    val latestClear by rememberUpdatedState(onClear)
    LaunchedEffect(list, anchor?.returnMessageID) {
        if (anchor == null) return@LaunchedEffect
        snapshotFlow {
            val visible =
                list.layoutInfo.visibleItemsInfo
                    .mapNotNull { (it.key as? UUID)?.toString() }
                    .toSet()
            Triple(list.isScrollInProgress, visible, latestFollowing)
        }
            .collect { (scrolling, visible, atLatest) ->
                if (
                    scrolling &&
                        JumpBackAnchorPolicy.shouldClearOnScroll(
                            anchor = latestAnchor,
                            visibleMessageIds = visible,
                            isAtLatest = atLatest,
                            latestMessageId = latestTailId?.toString(),
                        )
                ) {
                    latestClear()
                }
            }
    }
}

internal class DirectQolActions(
    val qol: DirectConversationQolState,
    val jumpTo: (ChatItem, JumpBackSource) -> Unit,
    val jumpBack: () -> Unit,
    val jumpFromDigest: (UUID) -> Unit,
    val toggleSave: (ChatItem) -> Unit,
    val remind: (ChatItem) -> Unit,
    val onVoiceCompleted: (UUID) -> Unit,
)

@Composable
internal fun rememberDirectQolActions(
    context: Context,
    chat: ChatSession,
    peer: UUID,
    conversation: ConversationRef.Direct,
    qol: DirectConversationQolState,
    list: LazyListState,
    loaded: Boolean,
    pendingJumpMessageId: UUID?,
    onConsumeJumpMessage: () -> Unit,
    followingLatest: Boolean,
    onFollowingLatestChange: (Boolean) -> Unit,
    currentMessages: () -> List<ChatItem>,
    onMessagesUpdate: (List<ChatItem>) -> Unit,
    onEarlierAvailable: (Boolean) -> Unit,
    onHighlight: (UUID) -> Unit,
    onJumpToLatest: () -> Unit,
    motionEnabled: Boolean,
    scope: CoroutineScope,
): DirectQolActions {
    val latestMessages by rememberUpdatedState(currentMessages)
    val latestFollowing by rememberUpdatedState(followingLatest)
    val jumpTo: (ChatItem, JumpBackSource) -> Unit = { row, source ->
        jumpToDirectMessageWithAnchor(
            qol,
            chat,
            peer,
            row,
            source,
            list,
            latestFollowing,
            onFollowingLatestChange,
            { latestMessages() },
            onMessagesUpdate,
            onEarlierAvailable,
            onHighlight,
            motionEnabled,
            scope,
        )
    }
    LaunchedEffect(loaded, pendingJumpMessageId) {
        val targetId = pendingJumpMessageId ?: return@LaunchedEffect
        if (!loaded) return@LaunchedEffect
        chat.sessionHistory?.find(peer, targetId)?.let { jumpTo(it, JumpBackSource.SEARCH) }
        onConsumeJumpMessage()
    }
    JumpBackAutoClearEffect(
        list,
        qol.jumpBackAnchor,
        followingLatest,
        currentMessages().lastOrNull()?.id,
    ) {
        qol.jumpBackAnchor = null
    }
    return remember(qol, chat, peer, conversation, motionEnabled) {
        DirectQolActions(
            qol = qol,
            jumpTo = jumpTo,
            jumpBack = {
                jumpBackInDirectConversation(
                    qol,
                    chat,
                    peer,
                    list,
                    { latestMessages() },
                    onMessagesUpdate,
                    onEarlierAvailable,
                    onHighlight,
                    onJumpToLatest,
                    motionEnabled,
                    scope,
                )
            },
            jumpFromDigest = { id ->
                chat.sessionHistory?.find(peer, id)?.let { jumpTo(it, JumpBackSource.DIGEST) }
            },
            toggleSave = { item ->
                val senderId = if (item.outgoing) chat.profile?.id else peer
                toggleSavedMessageWithFeedback(
                    context,
                    chat.streakVault,
                    conversation,
                    item.id,
                    senderId,
                    item.text,
                    item.createdAt,
                    chat::bumpRevision,
                )
            },
            remind = { item ->
                val senderId = if (item.outgoing) chat.profile?.id else peer
                qol.remindTarget =
                    MessageReminderTarget(item.id, senderId, item.text, item.createdAt)
            },
            onVoiceCompleted = { finishedId ->
                resolveNextConsecutiveDirectVoiceMessageId(latestMessages(), finishedId)?.let {
                    nextId ->
                    qol.autoPlayVoiceMessageId = nextId
                    qol.autoPlayVoiceTrigger++
                }
            },
        )
    }
}

internal fun jumpToDirectMessageWithAnchor(
    qol: DirectConversationQolState,
    chat: ChatSession,
    peer: UUID,
    row: ChatItem,
    source: JumpBackSource,
    list: LazyListState,
    followingLatest: Boolean,
    onFollowingLatestChange: (Boolean) -> Unit,
    currentMessages: () -> List<ChatItem>,
    onMessagesUpdate: (List<ChatItem>) -> Unit,
    onEarlierAvailable: (Boolean) -> Unit,
    onHighlight: (UUID) -> Unit,
    motionEnabled: Boolean,
    scope: CoroutineScope,
) {
    val messages = currentMessages()
    val anchorId = currentReadingAnchorMessageId(list, messages.map { it.id }, followingLatest)
    qol.jumpBackAnchor =
        JumpBackAnchorPolicy.recordJump(
            current = qol.jumpBackAnchor,
            returnMessageID = anchorId?.toString(),
            targetMessageID = row.id.toString(),
            source = source,
            nowMs = System.currentTimeMillis(),
        )
    onFollowingLatestChange(false)
    scope.launch {
        jumpToQuotedTimelineMessage(
            chat,
            peer,
            row,
            list,
            currentMessages,
            onMessagesUpdate,
            onEarlierAvailable,
            onHighlight,
            motionEnabled = motionEnabled,
            unreadDigest = qol.activeDigest,
        )
    }
}

internal fun jumpBackInDirectConversation(
    qol: DirectConversationQolState,
    chat: ChatSession,
    peer: UUID,
    list: LazyListState,
    currentMessages: () -> List<ChatItem>,
    onMessagesUpdate: (List<ChatItem>) -> Unit,
    onEarlierAvailable: (Boolean) -> Unit,
    onHighlight: (UUID) -> Unit,
    onJumpToLatest: () -> Unit,
    motionEnabled: Boolean,
    scope: CoroutineScope,
) {
    val anchor = qol.jumpBackAnchor ?: return
    qol.jumpBackAnchor = null
    val messages = currentMessages()
    val targetUuid = runCatching { UUID.fromString(anchor.returnMessageID) }.getOrNull()
    if (targetUuid == null || messages.lastOrNull()?.id == targetUuid) {
        onJumpToLatest()
        return
    }
    val row =
        messages.firstOrNull { it.id == targetUuid } ?: chat.sessionHistory?.find(peer, targetUuid)
    if (row == null) {
        onJumpToLatest()
        return
    }
    scope.launch {
        jumpToQuotedTimelineMessage(
            chat,
            peer,
            row,
            list,
            currentMessages,
            onMessagesUpdate,
            onEarlierAvailable,
            onHighlight,
            motionEnabled = motionEnabled,
            unreadDigest = qol.activeDigest,
        )
    }
}

internal fun finishDirectSendOnComposeScope(
    requestSync: () -> Unit,
    composeScope: CoroutineScope,
    revealOnFrame: suspend () -> Unit,
) {
    requestSync()
    composeScope.launch { revealOnFrame() }
}

internal suspend fun commitAndSyncDirectMedia(
    commit: () -> Unit,
    requestSync: () -> Unit,
    onCommittedSend: () -> Unit,
    onFinishSend: suspend () -> Unit,
) {
    commit()
    requestSync()
    onCommittedSend()
    onFinishSend()
}

internal suspend fun sendDirectConversationMedia(
    context: Context,
    chat: ChatSession,
    peer: UUID,
    manifest: AttachmentManifest,
    captionOverride: String?,
    draftText: String,
    draftActions: MessageActionDraft,
    closePreview: () -> Unit,
    onClearText: () -> Unit,
    onCommittedSend: () -> Unit,
    onFinishSend: suspend () -> Unit,
) {
    val caption =
        (captionOverride ?: draftText).ifBlank { context.getString(manifest.kind.mediaLabel()) }
    commitAndSyncDirectMedia(
        commit = {
            chat.sendMediaWithFeatures(
                caption,
                peer,
                manifest,
                draftActions.forSend(caption),
                onCommitted = {
                    draftActions.clear()
                    closePreview()
                    onClearText()
                },
            )
        },
        requestSync = chat::requestSynchronize,
        onCommittedSend = onCommittedSend,
        onFinishSend = onFinishSend,
    )
}
