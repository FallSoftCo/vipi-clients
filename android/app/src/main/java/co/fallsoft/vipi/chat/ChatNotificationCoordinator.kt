package co.fallsoft.vipi.chat

import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.formatVoiceNotificationBody
import co.fallsoft.vipi.media.mediaLabel
import co.fallsoft.vipi.media.sanitizeTranscriptPreview
import co.fallsoft.vipi.notifications.ConsolidatedVoiceNotificationPolicy
import co.fallsoft.vipi.notifications.PushDelivery
import java.util.UUID
import org.json.JSONObject

/**
 * Formats an attachment-only notification body. For voice attachments carrying a valid E2EE
 * sender-side transcript preview, returns `"🎤 \"<sanitized>\""` without downloading audio.
 */
internal fun formatAttachmentNotificationPreview(
    attachment: AttachmentManifest?,
    attachmentLabel: (AttachmentKind) -> String?,
    sanitizePreview: (String) -> String?,
): String? {
    attachment ?: return null
    val fallback = attachmentLabel(attachment.kind)?.let(sanitizePreview)
    if (attachment.kind == AttachmentKind.VOICE) {
        val cleanTranscript = sanitizeTranscriptPreview(attachment.transcriptPreview)
        return ConsolidatedVoiceNotificationPolicy.consolidateVoiceBody(
                sanitizedTranscript = cleanTranscript,
                fallbackLabel = fallback.orEmpty(),
                formatWithTranscript = ::formatVoiceNotificationBody,
            )
            .takeIf { it.isNotEmpty() }
    }
    return fallback
}

/**
 * Resolves `(preview, originalForImmersion)` for a notification, treating voice/media-only
 * placeholders (including `"Voice message"` and `"Voice walkie"`) as attachment-only so E2EE
 * `transcriptPreview` is rendered and placeholder strings are never sent to translation.
 */
internal fun resolveNotificationPreview(
    text: String,
    attachments: List<AttachmentManifest>,
    attachmentLabel: (AttachmentKind) -> String?,
    sanitizePreview: (String) -> String?,
): Pair<String?, String?> {
    val mediaOnly = isMediaOnlyPlaceholder(text, attachments)
    val preview =
        if (text.isNotBlank() && !mediaOnly) sanitizePreview(text)
        else
            formatAttachmentNotificationPreview(
                attachment = attachments.firstOrNull(),
                attachmentLabel = attachmentLabel,
                sanitizePreview = sanitizePreview,
            )
    val originalForImmersion = text.takeIf {
        preview != null && !mediaOnly && it.isNotBlank() && it.length <= 512
    }
    return preview to originalForImmersion
}

internal fun ChatSession.updateNotificationPreviews(enabled: Boolean) {
    val store = sessionVault ?: return
    store.transaction {
        if (enabled)
            store.put(
                "local",
                "notification-previews",
                UUID.randomUUID().toString().toByteArray(),
            )
        else store.remove("local", "notification-previews")
    }
    notificationPreviews = enabled
    if (!enabled) PushDelivery.clearPosted(appContext)
}

internal fun ChatSession.buildNotificationDelivery(
    peer: UUID,
    protectedStorageAvailable: Boolean,
): ChatSession.NotificationDelivery? {
    if (
        !ready ||
            isSessionClosed ||
            needsReauthentication ||
            needsDeviceRecovery ||
            peer in blockedPeers ||
            peer in peersNeedingRecovery
    )
        return null
    val store = sessionVault ?: return null
    val delivery =
        store.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = store,
                peer = peer,
                notificationPreviews = notificationPreviews,
                protectedStorageAvailable = protectedStorageAvailable,
                attachmentLabel = { kind -> appContext.getString(kind.mediaLabel()) },
            )
        } ?: return null
    val original = delivery.originalForImmersion ?: return delivery
    val face = translationFor(ConversationRef.Direct(peer))?.state(delivery.id, original)?.value
    val practice = face?.let { PushDelivery.previewLine(it.practiceReading ?: it.practiceText) }
    return if (practice == null) delivery else delivery.copy(preview = practice)
}

internal fun buildGroupNotificationDeliveries(
    chat: ChatSession,
    protectedStorageAvailable: Boolean,
): List<ChatSession.GroupNotificationDelivery> {
    if (
        !chat.ready ||
            chat.isSessionClosed ||
            chat.needsReauthentication ||
            chat.needsDeviceRecovery
    ) {
        return emptyList()
    }
    val groupSession = chat.groups ?: return emptyList()
    val candidates = groupSession.alertCandidates(chat.profile?.username)
    if (candidates.isEmpty()) return emptyList()
    val allowPreviews = chat.notificationPreviews && protectedStorageAvailable
    return candidates.map { candidate ->
        val group = candidate.group
        val message = candidate.message
        val groupTitle =
            PushDelivery.previewLine(group.title)
                ?: chat.appContext.getString(co.fallsoft.vipi.R.string.app_brand_name)
        val senderName =
            if (allowPreviews) {
                val resolved =
                    groupSession.memberDisplayName(group, message.sender)
                        ?: chat.contacts[message.sender]?.displayName
                        ?: chat.contacts[message.sender]?.username
                resolved?.let(PushDelivery::previewLine)
            } else null
        val (basePreview, originalForImmersion) =
            if (allowPreviews) {
                resolveNotificationPreview(
                    text = message.text,
                    attachments = message.attachments,
                    attachmentLabel = { kind -> chat.appContext.getString(kind.mediaLabel()) },
                    sanitizePreview = PushDelivery::previewLine,
                )
            } else null to null
        val face = originalForImmersion?.let {
            chat.translationFor(ConversationRef.Group(group.id))?.state(message.renderID, it)?.value
        }
        val practice = face?.let { PushDelivery.previewLine(it.practiceReading ?: it.practiceText) }
        ChatSession.GroupNotificationDelivery(
            groupId = group.id,
            groupTitle = groupTitle,
            messageId = message.renderID,
            pending = candidate.pending,
            preview = practice ?: basePreview,
            senderName = senderName,
            originalForImmersion = originalForImmersion,
            senderId = message.sender,
            isReply = message.features.reply != null,
        )
    }
}

internal fun buildIncomingDirectBanner(
    chat: ChatSession,
    peer: UUID,
    id: String,
    text: String,
    attachments: List<AttachmentManifest> = emptyList(),
): ChatSession.IncomingBannerMessage? {
    if (
        !chat.ready || chat.isSessionClosed || peer in chat.blockedPeers || chat.isDirectMuted(peer)
    )
        return null
    val isRequest = chat.isMessageRequest(peer)
    val title =
        if (isRequest) chat.appContext.getString(co.fallsoft.vipi.R.string.app_brand_name)
        else
            PushDelivery.previewLine(chat.name(peer))
                ?: chat.appContext.getString(co.fallsoft.vipi.R.string.app_brand_name)
    val preview =
        when {
            isRequest ->
                if (chat.notificationPreviews) {
                    chat.appContext.getString(
                        co.fallsoft.vipi.R.string.notification_new_message_request_body
                    )
                } else null
            chat.notificationPreviews -> {
                val mediaOnly = isMediaOnlyPlaceholder(text, attachments)
                val face =
                    if (mediaOnly) null
                    else chat.translationFor(ConversationRef.Direct(peer))?.state(id, text)?.value
                val translated = face?.let { it.practiceReading ?: it.practiceText }
                if (translated != null) {
                    PushDelivery.previewLine(translated)
                } else {
                    resolveNotificationPreview(
                            text = text,
                            attachments = attachments,
                            attachmentLabel = { kind ->
                                chat.appContext.getString(kind.mediaLabel())
                            },
                            sanitizePreview = PushDelivery::previewLine,
                        )
                        .first
                }
            }
            else -> null
        }
    return ChatSession.IncomingBannerMessage(
        conversation = ConversationRef.Direct(peer),
        messageId = id,
        title = title,
        senderName = null,
        preview = preview,
    )
}

internal fun buildIncomingGroupBanner(
    chat: ChatSession,
    message: co.fallsoft.vipi.groups.GroupMessage,
): ChatSession.IncomingBannerMessage? {
    if (!chat.ready || chat.isSessionClosed) return null
    val groupSession = chat.groups ?: return null
    val group = groupSession.group(message.group) ?: return null
    val prefs = groupSession.preferences(group.id)
    val alertable =
        co.fallsoft.vipi.groups.GroupNotificationSupport.isMessageAlertable(
            group = group,
            prefs = prefs,
            message = message,
            account = groupSession.account,
            selfUsername = chat.profile?.username,
            blockedPeers = chat.blockedPeers,
        )
    if (!alertable) return null
    val groupTitle =
        PushDelivery.previewLine(group.title)
            ?: chat.appContext.getString(co.fallsoft.vipi.R.string.app_brand_name)
    val senderName =
        if (chat.notificationPreviews) {
            val resolved =
                groupSession.memberDisplayName(group, message.sender)
                    ?: chat.contacts[message.sender]?.displayName
                    ?: chat.contacts[message.sender]?.username
            resolved?.let(PushDelivery::previewLine)
        } else null
    val preview =
        if (chat.notificationPreviews) {
            val mediaOnly = isMediaOnlyPlaceholder(message.text, message.attachments)
            val face =
                if (mediaOnly) null
                else
                    chat
                        .translationFor(ConversationRef.Group(group.id))
                        ?.state(message.renderID, message.text)
                        ?.value
            val translated = face?.let { it.practiceReading ?: it.practiceText }
            if (translated != null) {
                PushDelivery.previewLine(translated)
            } else {
                resolveNotificationPreview(
                        text = message.text,
                        attachments = message.attachments,
                        attachmentLabel = { kind -> chat.appContext.getString(kind.mediaLabel()) },
                        sanitizePreview = PushDelivery::previewLine,
                    )
                    .first
            }
        } else null
    return ChatSession.IncomingBannerMessage(
        conversation = ConversationRef.Group(group.id),
        messageId = message.renderID,
        title = groupTitle,
        senderName = senderName,
        preview = preview,
    )
}

/**
 * Single-flight coalescer ensuring concurrent cold-start triggers for the same `(account, device,
 * token)` issue only one `PUT /v1/devices/push` HTTP request, never propagate an owner coroutine's
 * cancellation to non-cancelled waiters, and serialize writes per session so a slow older token PUT
 * cannot overwrite a newer rotated token.
 */
internal class PushRegistrationCoalescer {
    private class OwnerCancelledException : RuntimeException()

    private val lock = Any()
    private val writeMutex = kotlinx.coroutines.sync.Mutex()
    private var latestKey: String? = null
    private var inFlightKey: String? = null
    private var inFlightDeferred: kotlinx.coroutines.CompletableDeferred<Result<Unit>>? = null

    suspend fun run(key: String, block: suspend () -> Unit) {
        synchronized(lock) { latestKey = key }
        while (true) {
            var isOwner = false
            val deferred =
                synchronized(lock) {
                    val active = inFlightDeferred
                    if (inFlightKey == key && active != null) {
                        active
                    } else {
                        kotlinx.coroutines.CompletableDeferred<Result<Unit>>().also {
                            inFlightKey = key
                            inFlightDeferred = it
                            isOwner = true
                        }
                    }
                }
            if (!isOwner) {
                val outcome = deferred.await()
                if (outcome.isSuccess) return
                val error = outcome.exceptionOrNull()
                if (error is OwnerCancelledException) {
                    // Owner was cancelled independently; loop so a live waiter retries cleanly.
                    continue
                }
                if (error != null) throw error
                return
            }
            try {
                writeMutex.lock()
                try {
                    val stale = synchronized(lock) { latestKey != null && latestKey != key }
                    if (!stale) block()
                } finally {
                    writeMutex.unlock()
                }
                deferred.complete(Result.success(Unit))
                return
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                synchronized(lock) {
                    if (inFlightDeferred === deferred) {
                        inFlightKey = null
                        inFlightDeferred = null
                    }
                }
                deferred.complete(Result.failure(OwnerCancelledException()))
                throw cancelled
            } catch (error: Throwable) {
                synchronized(lock) {
                    if (inFlightDeferred === deferred) {
                        inFlightKey = null
                        inFlightDeferred = null
                    }
                }
                deferred.complete(Result.failure(error))
                throw error
            } finally {
                synchronized(lock) {
                    if (inFlightDeferred === deferred) {
                        inFlightKey = null
                        inFlightDeferred = null
                    }
                }
            }
        }
    }
}

/** Coordinates single-job execution with trailing rerun coalescing for `ensurePushRegistered`. */
internal class PushRegistrationScheduleGate<K> {
    private val lock = Any()
    private var activeKey: K? = null
    private var activeJob: kotlinx.coroutines.Job? = null
    private var rerunRequested = false

    fun launchOrScheduleRerun(
        key: K,
        createLazyJob: () -> kotlinx.coroutines.Job,
    ) {
        val toStart =
            synchronized(lock) {
                val running = activeJob?.let { !it.isCompleted && !it.isCancelled } == true
                if (running && activeKey == key) {
                    rerunRequested = true
                    return
                }
                if (running) activeJob?.cancel()
                activeKey = key
                rerunRequested = false
                createLazyJob().also { activeJob = it }
            }
        toStart.start()
    }

    fun consumeRerun(key: K, job: kotlinx.coroutines.Job): Boolean =
        synchronized(lock) {
            if (activeKey == key && activeJob === job && rerunRequested) {
                rerunRequested = false
                true
            } else {
                false
            }
        }

    fun finish(key: K, job: kotlinx.coroutines.Job) {
        synchronized(lock) {
            if (activeKey == key && activeJob === job) {
                activeKey = null
                activeJob = null
                rerunRequested = false
            }
        }
    }

    fun cancelAll() {
        synchronized(lock) {
            activeJob?.cancel()
            activeJob = null
            activeKey = null
            rerunRequested = false
        }
    }
}

internal suspend fun ChatSession.registerDevicePushToken(token: String) {
    require(token.length in 1..4096 && token.none(Char::isISOControl))
    val activeCore = sessionCore ?: return
    if (!ready || isSessionClosed || needsProfile || needsIdentitySetup || profile == null) return
    val key = "$userID:${activeCore.device.id}:$token"
    pushRegistrationCoalescer.run(key) {
        if (
            PushDelivery.isPushRegistrationCurrent(appContext, userID, activeCore.device.id, token)
        ) {
            return@run
        }
        sessionRequest(
            "PUT",
            "/v1/devices/push",
            JSONObject()
                .put("provider", "fcm")
                .put("token", token)
                .put("environment", "production"),
            activeCore.device,
        )
        PushDelivery.markPushRegistered(appContext, userID, activeCore.device.id, token)
    }
}
