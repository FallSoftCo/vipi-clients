package co.fallsoft.vipi.notifications

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.PendingIntentCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.LocusIdCompat
import androidx.core.graphics.drawable.IconCompat
import co.fallsoft.vipi.MainActivity
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.enqueueOutgoingMessageAsync
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.Utf8ByteBounds
import co.fallsoft.vipi.crypto.VaultCorruptException
import co.fallsoft.vipi.crypto.VaultFullException
import co.fallsoft.vipi.crypto.VaultSqliteDurability
import co.fallsoft.vipi.transport.DeliverySessions
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class QuickReplyOutcome {
    SENT,
    OFFLINE_QUEUED,
    FAILED,
}

internal data class QuickReplyTarget(
    val account: String,
    val peer: UUID?,
    val groupId: UUID?,
    val tag: String,
    val title: String?,
    val originalBody: String?,
    val originalSender: String?,
    val senderId: UUID? = null,
    val allowShortcut: Boolean = true,
) {
    val isGroup: Boolean
        get() = groupId != null
}

internal data class QuickReplyMeta(
    val account: String,
    val peer: UUID?,
    val groupId: UUID?,
    val tag: String,
    val title: String?,
    val body: String,
    val senderName: String? = null,
    val allowReply: Boolean = false,
    val senderId: UUID? = null,
    val isMessageRequest: Boolean = false,
    val allowShortcut: Boolean = true,
)

internal fun applyMessageStyleAndReply(
    context: Context,
    builder: NotificationCompat.Builder,
    meta: QuickReplyMeta,
) {
    val isGroup = meta.groupId != null
    val conversationId =
        NotificationAvatarIcons.resolveShortcutTargetId(
            peer = meta.peer,
            groupId = meta.groupId,
            allowReply = meta.allowReply,
            isMessageRequest = meta.isMessageRequest,
        )
    val effectiveSenderName =
        meta.senderName?.takeIf { isGroup && it.isNotBlank() }
            ?: meta.title?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.app_brand_name)
    val senderKey =
        if (conversationId != null) {
            (if (isGroup) meta.senderId ?: meta.groupId else meta.peer)?.toString()
        } else {
            null
        }
    val senderIcon = senderKey?.let { key ->
        NotificationAvatarIcons.loadPersonIcon(context, key, effectiveSenderName)
    }
    if (conversationId != null && meta.allowShortcut) {
        val conversationTitle = meta.title?.takeIf { it.isNotBlank() } ?: effectiveSenderName
        val conversationIcon =
            if (!isGroup && senderKey == conversationId && senderIcon != null) {
                senderIcon
            } else {
                NotificationAvatarIcons.loadPersonIcon(context, conversationId, conversationTitle)
            }
        val shortcutId = NotificationAvatarIcons.shortcutIdFor(conversationId)
        builder.setShortcutId(shortcutId)
        builder.setLocusId(LocusIdCompat(shortcutId))
        NotificationAvatarIcons.ensureConversationShortcut(
            context = context,
            targetId = conversationId,
            displayName = conversationTitle,
            isGroup = isGroup,
            icon = conversationIcon,
        )
    }
    builder.setStyle(
        buildMessagingStyleIfEligible(
            context = context,
            title = meta.title,
            body = meta.body,
            senderName = meta.senderName,
            isGroup = isGroup,
            allowReply = meta.allowReply && !meta.isMessageRequest,
            senderKey = senderKey,
            senderIcon = senderIcon,
        )
    )
    if (meta.allowReply && !meta.isMessageRequest) {
        buildQuickReplyAction(context = context, meta = meta)?.let(builder::addAction)
    }
}

/**
 * Builds an inline `RemoteInput` reply action strictly for unlocked, non-request DM and GV2
 * notifications. Uses a deterministic per-target request code disjoint from alert IDs and
 * `incomingCallRequestCode` so concurrent threads never overwrite each other's `PendingIntent`.
 */
internal fun buildQuickReplyAction(
    context: Context,
    meta: QuickReplyMeta,
    protectedStorageAvailable: Boolean = true,
): NotificationCompat.Action? {
    if (
        !QuickReplyReceiver.isQuickReplyEligible(
            peer = meta.peer,
            groupId = meta.groupId,
            body = meta.body,
            isMessageRequest = meta.isMessageRequest,
            protectedStorageAvailable = protectedStorageAvailable,
        )
    ) {
        return null
    }
    val intent =
        Intent(context, QuickReplyReceiver::class.java)
            .setAction(QuickReplyReceiver.ACTION_QUICK_REPLY)
            .setIdentifier(meta.tag)
            .putExtra(QuickReplyReceiver.EXTRA_ACCOUNT, meta.account)
            .putExtra(QuickReplyReceiver.EXTRA_TAG, meta.tag)
            .putExtra(QuickReplyReceiver.EXTRA_ORIGINAL_BODY, meta.body)
            .putExtra(QuickReplyReceiver.EXTRA_ALLOW_SHORTCUT, meta.allowShortcut)
            .apply {
                meta.peer?.let { putExtra(QuickReplyReceiver.EXTRA_PEER, it.toString()) }
                meta.groupId?.let { putExtra(QuickReplyReceiver.EXTRA_GROUP, it.toString()) }
                meta.title
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        putExtra(QuickReplyReceiver.EXTRA_TITLE, it)
                    }
                meta.senderName
                    ?.takeIf { it.isNotBlank() }
                    ?.let {
                        putExtra(QuickReplyReceiver.EXTRA_ORIGINAL_SENDER, it)
                    }
                meta.senderId?.let {
                    putExtra(QuickReplyReceiver.EXTRA_ORIGINAL_SENDER_ID, it.toString())
                }
            }
    val pendingIntent =
        PendingIntentCompat.getBroadcast(
            context,
            QuickReplyReceiver.quickReplyRequestCode(meta.account, meta.peer, meta.groupId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT,
            true,
        ) ?: return null
    val remoteInput =
        RemoteInput.Builder(QuickReplyReceiver.KEY_REPLY_TEXT)
            .setLabel(context.getString(R.string.notification_reply_placeholder))
            .build()
    return NotificationCompat.Action.Builder(
            R.drawable.vipi_notification,
            context.getString(R.string.message_reply_action),
            pendingIntent,
        )
        .addRemoteInput(remoteInput)
        .setAllowGeneratedReplies(false)
        .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
        .setShowsUserInterface(false)
        .build()
}

/**
 * Upgrades unlocked non-request DM and GV2 notifications to `MessagingStyle` while keeping message
 * requests and locked alerts on `BigTextStyle`.
 */
internal fun buildMessagingStyleIfEligible(
    context: Context,
    title: String?,
    body: String,
    senderName: String?,
    isGroup: Boolean,
    allowReply: Boolean,
    timestampMs: Long = System.currentTimeMillis(),
    senderKey: String? = null,
    senderIcon: IconCompat? = null,
): NotificationCompat.Style {
    if (!allowReply) return NotificationCompat.BigTextStyle().bigText(body)
    val mePerson = Person.Builder().setName(context.getString(R.string.message_self)).build()
    val effectiveSenderName =
        senderName?.takeIf { isGroup && it.isNotBlank() }
            ?: title?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.app_brand_name)
    val senderPerson =
        Person.Builder()
            .setName(effectiveSenderName)
            .apply {
                if (!senderKey.isNullOrBlank()) setKey(senderKey)
                if (senderIcon != null) setIcon(senderIcon)
            }
            .build()
    val messageText = QuickReplyReceiver.extractGroupMessageText(body, senderName, isGroup)
    val style = NotificationCompat.MessagingStyle(mePerson).setGroupConversation(isGroup)
    if (isGroup && !title.isNullOrBlank()) style.setConversationTitle(title)
    return style.addMessage(messageText, timestampMs, senderPerson)
}

/**
 * Non-exported receiver executing inline notification quick replies through the single
 * `DeliverySessions` coordinator lease so DM Signal ratchets and GV2 sender keys stay serialized.
 */
class QuickReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_QUICK_REPLY) return
        val replyText =
            validateReplyText(
                RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY_TEXT)
            ) ?: return
        val target = parseTarget(intent) ?: return
        val app = context.applicationContext ?: context
        val pendingResult = goAsync() ?: return
        replyScope.launch {
            val persisted = AtomicBoolean(false)
            val unlocked = isDeviceUnlocked(app)
            try {
                val rawOutcome =
                    if (!unlocked) {
                        QuickReplyOutcome.FAILED
                    } else {
                        withTimeoutOrNull(RECEIVER_TIMEOUT_MS) {
                            executeQuickReply(app, target, replyText, persisted)
                        }
                            ?: if (persisted.get()) {
                                QuickReplyOutcome.OFFLINE_QUEUED
                            } else {
                                QuickReplyOutcome.FAILED
                            }
                    }
                if (rawOutcome == QuickReplyOutcome.OFFLINE_QUEUED) {
                    PushDelivery.recordOfflineQuickReply(app, target.tag)
                    PushDelivery.requestOutboxDrain(app)
                } else {
                    PushDelivery.clearOfflineQuickReplyTag(app, target.tag)
                }
                postReplyStatusNotification(
                    context = app,
                    target = target,
                    replyText = replyText,
                    outcome = rawOutcome,
                    unlocked = unlocked,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val fallbackOutcome = classifyQuickReplyError(error, persisted.get())
                if (fallbackOutcome == QuickReplyOutcome.OFFLINE_QUEUED) {
                    PushDelivery.recordOfflineQuickReply(app, target.tag)
                    PushDelivery.requestOutboxDrain(app)
                } else {
                    PushDelivery.clearOfflineQuickReplyTag(app, target.tag)
                }
                logWarn("quick_reply_failed:${error.javaClass.simpleName}")
                postReplyStatusNotification(
                    context = app,
                    target = target,
                    replyText = replyText,
                    outcome = fallbackOutcome,
                    unlocked = unlocked,
                )
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    private suspend fun executeQuickReply(
        app: Context,
        target: QuickReplyTarget,
        replyText: String,
        persisted: AtomicBoolean,
    ): QuickReplyOutcome {
        if (!isAccountSafeToSend(app, target.account)) return QuickReplyOutcome.FAILED
        val auth =
            suspendRunCatching { Authentication(app) }.getOrNull()
                ?: return QuickReplyOutcome.FAILED
        val user = auth.userID ?: return QuickReplyOutcome.FAILED
        if (user != target.account) return QuickReplyOutcome.FAILED
        val startedGeneration = auth.generation
        var leased: ChatSession? = null
        return try {
            val session =
                withContext(Dispatchers.Main.immediate) {
                    DeliverySessions.acquire(app, auth, user, deferVaultOpen = true).also {
                        leased = it
                    }
                }
            session.openCachedVaultAsync()
            val eligible = isPostAcquireSafe(app, auth, user, startedGeneration, session)
            if (!eligible) return QuickReplyOutcome.FAILED
            val peer = target.peer
            val groupId = target.groupId
            when {
                peer != null -> sendDirectReply(session, peer, replyText, persisted)
                groupId != null -> sendGroupReply(session, groupId, replyText, persisted)
                else -> QuickReplyOutcome.FAILED
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            logWarn("quick_reply_exec_error:${error.javaClass.simpleName}")
            classifyQuickReplyError(error, persisted.get())
        } finally {
            leased?.let { session ->
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    DeliverySessions.release(session)
                }
            }
        }
    }

    private suspend fun isAccountSafeToSend(app: Context, expectedAccount: String): Boolean {
        if (expectedAccount.isBlank() || !isDeviceUnlocked(app)) return false
        val deletionPending = suspendRunCatching {
            PrivateDeletionStore(app).load() != null
        }
            .getOrElse {
                return false
            }
        return !deletionPending
    }

    private suspend fun isPostAcquireSafe(
        app: Context,
        auth: Authentication,
        user: String,
        startedGeneration: UUID,
        session: ChatSession,
    ): Boolean {
        val deletionPending = suspendRunCatching {
            PrivateDeletionStore(app).load() != null
        }
            .getOrElse {
                return false
            }
        if (
            deletionPending ||
                auth.userID != user ||
                auth.generation != startedGeneration ||
                !auth.isCurrentAccount(user)
        ) {
            return false
        }
        return withContext(Dispatchers.Main.immediate) { isSessionReadyForReply(session) }
    }

    private fun isSessionReadyForReply(session: ChatSession): Boolean =
        !session.isSessionClosed &&
            session.ready &&
            !session.needsReauthentication &&
            !session.needsDeviceRecovery &&
            !session.guestExpired &&
            session.storageFault == null

    private fun isSessionTerminalForReply(session: ChatSession, peer: UUID? = null): Boolean =
        session.isSessionClosed ||
            session.needsReauthentication ||
            session.needsDeviceRecovery ||
            session.guestExpired ||
            session.storageFault != null ||
            (peer != null && (peer in session.blockedPeers || peer in session.peersNeedingRecovery))

    private suspend fun sendDirectReply(
        session: ChatSession,
        peer: UUID,
        replyText: String,
        persisted: AtomicBoolean,
    ): QuickReplyOutcome {
        val peerBlocked =
            withContext(Dispatchers.Main.immediate) {
                peer in session.blockedPeers || peer in session.peersNeedingRecovery
            }
        if (peerBlocked) return QuickReplyOutcome.FAILED
        val messageId =
            withContext(Dispatchers.Main.immediate) {
                enqueueOutgoingMessageAsync(session, replyText, peer, emptyList())
            }
        persisted.set(true)
        val syncFailure = suspendRunCatching {
            withContext(Dispatchers.Main.immediate) { session.synchronize() }
        }
            .exceptionOrNull()
        val journal = withContext(Dispatchers.Main.immediate) { session.sessionCore?.journal }
        val journalState =
            withContext(Dispatchers.IO) {
                journal?.outgoing(messageId)?.state ?: journal?.draft(messageId)?.state
            }
        val terminal =
            withContext(Dispatchers.Main.immediate) { isSessionTerminalForReply(session, peer) }
        val outcome =
            if (syncFailure != null) {
                classifyQuickReplyError(syncFailure, persisted = true).takeIf {
                    it == QuickReplyOutcome.FAILED
                } ?: classifyDirectJournalState(journalState, terminal)
            } else {
                classifyDirectJournalState(journalState, terminal)
            }
        if (shouldMarkReadForQuickReplyOutcome(outcome)) {
            session.markReadAsync(peer, clearNotifications = {})
        }
        return outcome
    }

    private suspend fun sendGroupReply(
        session: ChatSession,
        groupId: UUID,
        replyText: String,
        persisted: AtomicBoolean,
    ): QuickReplyOutcome {
        if (session.groups == null) return QuickReplyOutcome.FAILED
        val protocolReady =
            withContext(Dispatchers.Main.immediate) {
                ensureGroupProtocolReady(
                    hasCachedProtocol = { session.hasCachedGroupProtocolVersion },
                    checkProtocol = { session.checkInboxProtocol() },
                    isTerminal = { isSessionTerminalForReply(session) },
                )
            }
        if (!protocolReady) return QuickReplyOutcome.FAILED
        val groups = session.groups ?: return QuickReplyOutcome.FAILED
        val activeGroup =
            withContext(Dispatchers.Main.immediate) {
                if (!groups.isActive(groupId)) null else groups.group(groupId)
            } ?: return QuickReplyOutcome.FAILED
        var committedId: UUID? = null
        val committed =
            groups.send(
                group = activeGroup,
                text = replyText,
                onCommitted = { msg ->
                    committedId = msg.id
                    persisted.set(true)
                },
            )
        val msgId = committedId ?: return QuickReplyOutcome.FAILED
        if (!committed) return QuickReplyOutcome.FAILED
        val deliveryName =
            withContext(Dispatchers.IO) { groups.message(groupId, msgId)?.delivery?.name }
        val terminal =
            withContext(Dispatchers.Main.immediate) { isSessionTerminalForReply(session) }
        val outcome = classifyGroupDeliveryName(deliveryName, terminal)
        if (shouldMarkReadForQuickReplyOutcome(outcome)) {
            markRecentGroupMessagesRead(session, groupId)
        }
        return outcome
    }

    private suspend fun markRecentGroupMessagesRead(session: ChatSession, groupId: UUID) {
        val groups = session.groups ?: return
        val visibleIds =
            withContext(Dispatchers.IO) {
                groups
                    .pageMessages(groupId, before = null, limit = 50)
                    .mapNotNull { (_, msg) ->
                        msg.id.takeIf {
                            msg.sender != groups.account && msg.delivery.name == "RECEIVED"
                        }
                    }
                    .toSet()
            }
        val hasManualUnread =
            withContext(Dispatchers.IO) { groups.preferences(groupId).manualUnread }
        if (shouldMarkGroupReadAfterQuickReply(visibleIds, hasManualUnread)) {
            withContext(Dispatchers.Main.immediate) {
                groups.markRead(groupId, visibleIds, clearNotification = false)
            }
        }
    }

    private fun parseTarget(intent: Intent): QuickReplyTarget? {
        val account =
            intent.getStringExtra(EXTRA_ACCOUNT)?.takeIf { it.isNotBlank() } ?: return null
        val peerRaw = intent.getStringExtra(EXTRA_PEER)
        val groupRaw = intent.getStringExtra(EXTRA_GROUP)
        val peer = peerRaw?.let(::parseUuidOrNull)
        val groupId = groupRaw?.let(::parseUuidOrNull)
        if ((peer != null) == (groupId != null)) return null
        if (peerRaw != null && peer == null) return null
        if (groupRaw != null && groupId == null) return null
        val tag =
            intent.getStringExtra(EXTRA_TAG)?.takeIf { it.isNotBlank() }
                ?: if (peer != null) PushDelivery.tag(account, peer)
                else PushDelivery.groupTag(account, requireNotNull(groupId))
        return QuickReplyTarget(
            account = account,
            peer = peer,
            groupId = groupId,
            tag = tag,
            title = intent.getStringExtra(EXTRA_TITLE),
            originalBody = intent.getStringExtra(EXTRA_ORIGINAL_BODY),
            originalSender = intent.getStringExtra(EXTRA_ORIGINAL_SENDER),
            senderId = intent.getStringExtra(EXTRA_ORIGINAL_SENDER_ID)?.let(::parseUuidOrNull),
            allowShortcut = intent.getBooleanExtra(EXTRA_ALLOW_SHORTCUT, true),
        )
    }

    private fun parseUuidOrNull(raw: String): UUID? =
        try {
            UUID.fromString(raw)
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun isDeviceUnlocked(context: Context): Boolean =
        runCatching { context.getSystemService(UserManager::class.java)?.isUserUnlocked }
            .getOrNull() ?: true

    private fun buildContentIntent(context: Context, target: QuickReplyTarget): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(PushDelivery.ACTION)
                .setIdentifier(target.tag)
                .putExtra(EXTRA_ACCOUNT, target.account)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .apply {
                    if (target.peer != null) putExtra(EXTRA_PEER, target.peer.toString())
                    if (target.groupId != null) putExtra(EXTRA_GROUP, target.groupId.toString())
                }
        return PendingIntent.getActivity(
            context,
            PushDelivery.ALERT_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildRedactedPublicNotification(
        context: Context,
        contentIntent: PendingIntent,
        channelId: String,
        silent: Boolean,
    ): Notification =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.vipi_notification)
            .setContentTitle(context.getString(R.string.app_brand_name))
            .setContentText(context.getString(R.string.notification_new_message_body))
            .setContentIntent(contentIntent)
            .setSilent(silent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()

    private fun postReplyStatusNotification(
        context: Context,
        target: QuickReplyTarget,
        replyText: String,
        outcome: QuickReplyOutcome,
        unlocked: Boolean,
    ) {
        NotificationTaxonomy.ensureTypedChannels(context)
        val channelId =
            if (target.isGroup) {
                NotificationTaxonomy.CHANNEL_GROUP_MESSAGES
            } else {
                NotificationTaxonomy.CHANNEL_DM_MESSAGES
            }
        val silent = outcome != QuickReplyOutcome.FAILED
        val contentIntent = buildContentIntent(context, target)
        val statusRes =
            when (outcome) {
                QuickReplyOutcome.SENT -> R.string.notification_reply_sent
                QuickReplyOutcome.OFFLINE_QUEUED -> R.string.notification_reply_sending_offline
                QuickReplyOutcome.FAILED -> R.string.notification_reply_failed
            }
        val statusText = context.getString(statusRes)
        val brandName = context.getString(R.string.app_brand_name)
        val builder =
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.vipi_notification)
                .setContentTitle(if (unlocked) target.title ?: brandName else brandName)
                .setContentText(statusText)
                .setContentIntent(contentIntent)
                .setOnlyAlertOnce(true)
                .setSilent(silent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(
                    buildRedactedPublicNotification(context, contentIntent, channelId, silent)
                )
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        if (!unlocked || outcome == QuickReplyOutcome.FAILED) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(statusText))
        } else {
            val nowMs = System.currentTimeMillis()
            val conversationId =
                NotificationAvatarIcons.resolveShortcutTargetId(
                    peer = target.peer,
                    groupId = target.groupId,
                    allowReply = true,
                )
            val mePerson =
                Person.Builder().setName(context.getString(R.string.message_self)).build()
            val style =
                NotificationCompat.MessagingStyle(mePerson).setGroupConversation(target.isGroup)
            if (target.isGroup && !target.title.isNullOrBlank()) {
                style.setConversationTitle(target.title)
            }
            if (conversationId != null && target.allowShortcut) {
                val shortcutId = NotificationAvatarIcons.shortcutIdFor(conversationId)
                builder.setShortcutId(shortcutId)
                builder.setLocusId(LocusIdCompat(shortcutId))
            }
            val originalBody = target.originalBody
            if (!originalBody.isNullOrBlank()) {
                val senderLabel =
                    target.originalSender?.takeIf { target.isGroup && it.isNotBlank() }
                        ?: target.title?.takeIf { it.isNotBlank() }
                        ?: brandName
                val senderKey =
                    if (conversationId != null) {
                        (if (target.isGroup) target.senderId ?: target.groupId else target.peer)
                            ?.toString()
                    } else {
                        null
                    }
                val senderIcon = senderKey?.let { key ->
                    NotificationAvatarIcons.loadPersonIcon(context, key, senderLabel)
                }
                val originalText =
                    extractGroupMessageText(
                        originalBody,
                        target.originalSender,
                        target.isGroup,
                    )
                style.addMessage(
                    originalText,
                    (nowMs - 1L).coerceAtLeast(0L),
                    Person.Builder()
                        .setName(senderLabel)
                        .apply {
                            if (!senderKey.isNullOrBlank()) setKey(senderKey)
                            if (senderIcon != null) setIcon(senderIcon)
                        }
                        .build(),
                )
            }
            style.addMessage(replyText, nowMs, mePerson)
            builder.setSubText(statusText).setStyle(style)
        }
        try {
            NotificationManagerCompat.from(context)
                .notify(target.tag, PushDelivery.ALERT_ID, builder.build())
        } catch (_: SecurityException) {
            logWarn("quick_reply_notify_skip:security_exception")
        }
    }

    private fun logWarn(detail: String) {
        runCatching { Log.w("VipiPush", detail) }
    }

    companion object {
        const val ACTION_QUICK_REPLY = "co.fallsoft.vipi.QUICK_REPLY"
        const val KEY_REPLY_TEXT = "vipi_reply_text"
        internal const val MAX_REPLY_BYTES = 32_768
        internal const val RECEIVER_TIMEOUT_MS = 7_500L
        internal const val EXTRA_ACCOUNT = "notification_account"
        internal const val EXTRA_PEER = "notification_peer"
        internal const val EXTRA_GROUP = "notification_group"
        internal const val EXTRA_TAG = "notification_tag"
        internal const val EXTRA_TITLE = "notification_title"
        internal const val EXTRA_ORIGINAL_BODY = "notification_original_body"
        internal const val EXTRA_ORIGINAL_SENDER = "notification_original_sender"
        internal const val EXTRA_ORIGINAL_SENDER_ID = "notification_original_sender_id"
        internal const val EXTRA_ALLOW_SHORTCUT = "notification_allow_shortcut"

        private val TERMINAL_ERROR_CODES =
            setOf(
                "guest_cap_reached",
                "guest_expired",
                "account_deleted",
                "blocked",
                "contact_blocked",
                "recipient_identity_changed",
                "peer_identity_review_required",
                "device_revoked",
                "device_replacement_confirmation_required",
                "sign_in_required",
                "recent_sign_in_required",
                "guest_peer_not_allowed",
                "guest_text_only",
                "recipient_unavailable",
                "message_expired",
            )
        private val TERMINAL_HTTP_STATUSES = setOf(401, 403, 410, 413)
        private val replyScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        internal fun isQuickReplyEligible(
            peer: UUID?,
            groupId: UUID?,
            body: String?,
            isMessageRequest: Boolean,
            protectedStorageAvailable: Boolean,
        ): Boolean =
            protectedStorageAvailable &&
                !isMessageRequest &&
                !body.isNullOrBlank() &&
                ((peer != null) xor (groupId != null))

        internal fun quickReplyRequestCode(account: String, peer: UUID?, groupId: UUID?): Int {
            val targetKey =
                when {
                    peer != null -> "dm:$account:$peer"
                    groupId != null -> "gv2:$account:$groupId"
                    else -> "none:$account"
                }
            val digest =
                MessageDigest.getInstance("SHA-256").digest(targetKey.toByteArray(Charsets.UTF_8))
            val raw =
                ((digest[0].toInt() and 0x0F) shl 24) or
                    ((digest[1].toInt() and 0xFF) shl 16) or
                    ((digest[2].toInt() and 0xFF) shl 8) or
                    (digest[3].toInt() and 0xFF)
            // Reserve top nibble 0x4 so quick-reply request codes stay mathematically disjoint
            // from ALERT_ID (1..4) and incomingCallRequestCode(1..3, callId).
            return (0x4 shl 28) or raw
        }

        @SuppressLint("InlinedApi")
        internal fun quickReplyPendingIntentFlags(sdkInt: Int = Build.VERSION.SDK_INT): Int =
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (sdkInt >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0

        internal fun shouldMarkReadForQuickReplyOutcome(outcome: QuickReplyOutcome): Boolean =
            outcome == QuickReplyOutcome.SENT

        internal fun shouldMarkGroupReadAfterQuickReply(
            visibleIds: Set<UUID>,
            manualUnread: Boolean,
        ): Boolean = visibleIds.isNotEmpty() || manualUnread

        internal suspend fun ensureGroupProtocolReady(
            hasCachedProtocol: () -> Boolean,
            checkProtocol: suspend () -> Boolean,
            isTerminal: () -> Boolean,
        ): Boolean {
            if (!hasCachedProtocol()) {
                checkProtocol()
            }
            return !isTerminal()
        }

        internal fun validateReplyText(raw: CharSequence?): String? {
            val trimmed = raw?.toString()?.trim().orEmpty()
            if (trimmed.isEmpty() || Utf8ByteBounds.exceeds(trimmed, MAX_REPLY_BYTES)) return null
            return trimmed
        }

        internal fun classifyQuickReplyError(
            error: Throwable,
            persisted: Boolean,
        ): QuickReplyOutcome {
            val storageCause = VaultSqliteDurability.findVaultStorageCause(error)
            return when {
                error is VaultFullException ||
                    error is VaultCorruptException ||
                    storageCause != null -> QuickReplyOutcome.FAILED
                error is PeerIdentityChanged -> QuickReplyOutcome.FAILED
                error is ServiceFailure &&
                    (error.code in TERMINAL_ERROR_CODES ||
                        error.status in TERMINAL_HTTP_STATUSES) -> QuickReplyOutcome.FAILED
                error is TimeoutCancellationException || error is IOException ->
                    if (persisted) QuickReplyOutcome.OFFLINE_QUEUED else QuickReplyOutcome.FAILED
                else ->
                    if (persisted) QuickReplyOutcome.OFFLINE_QUEUED else QuickReplyOutcome.FAILED
            }
        }

        internal fun classifyDirectJournalState(
            state: String?,
            sessionTerminal: Boolean,
        ): QuickReplyOutcome =
            when {
                state in setOf("accepted", "delivered", "read") -> QuickReplyOutcome.SENT
                state in setOf("failed", "expired", "cancelled") -> QuickReplyOutcome.FAILED
                sessionTerminal -> QuickReplyOutcome.FAILED
                else -> QuickReplyOutcome.OFFLINE_QUEUED
            }

        internal fun classifyGroupDeliveryName(
            deliveryName: String?,
            sessionTerminal: Boolean,
        ): QuickReplyOutcome =
            when {
                deliveryName == "ACCEPTED" -> QuickReplyOutcome.SENT
                deliveryName in
                    setOf(
                        "FAILED",
                        "EXPIRED",
                        "MEMBERSHIP_CHANGED",
                        "IDENTITY_CHANGED",
                        "WITHHELD",
                    ) -> QuickReplyOutcome.FAILED
                sessionTerminal -> QuickReplyOutcome.FAILED
                else -> QuickReplyOutcome.OFFLINE_QUEUED
            }

        internal fun extractGroupMessageText(
            body: String,
            senderName: String?,
            isGroup: Boolean,
        ): String {
            if (!isGroup || senderName.isNullOrBlank()) return body
            val prefix = "$senderName: "
            return if (body.startsWith(prefix)) body.removePrefix(prefix) else body
        }
    }
}
