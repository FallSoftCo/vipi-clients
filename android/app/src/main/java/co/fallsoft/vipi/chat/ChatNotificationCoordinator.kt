package co.fallsoft.vipi.chat

import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.mediaLabel
import co.fallsoft.vipi.notifications.PushDelivery
import java.util.UUID
import org.json.JSONObject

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
        val rawText =
            message.text.takeIf { it.isNotBlank() }
                ?: message.attachments.firstOrNull()?.kind?.let {
                    chat.appContext.getString(it.mediaLabel())
                }
        val basePreview = if (allowPreviews) rawText?.let(PushDelivery::previewLine) else null
        val originalForImmersion =
            message.text.takeIf { basePreview != null && it.isNotBlank() && it.length <= 512 }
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
        )
    }
}

internal fun buildIncomingDirectBanner(
    chat: ChatSession,
    peer: UUID,
    id: String,
    text: String,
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
                val face = chat.translationFor(ConversationRef.Direct(peer))?.state(id, text)?.value
                val preferred = face?.let { it.practiceReading ?: it.practiceText } ?: text
                PushDelivery.previewLine(preferred)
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
    val rawText =
        message.text.takeIf { it.isNotBlank() }
            ?: message.attachments.firstOrNull()?.kind?.let {
                chat.appContext.getString(it.mediaLabel())
            }
    val preview =
        if (chat.notificationPreviews) {
            val face =
                chat
                    .translationFor(ConversationRef.Group(group.id))
                    ?.state(message.renderID, message.text)
                    ?.value
            val preferred = face?.let { it.practiceReading ?: it.practiceText } ?: rawText
            preferred?.let(PushDelivery::previewLine)
        } else null
    return ChatSession.IncomingBannerMessage(
        conversation = ConversationRef.Group(group.id),
        messageId = message.renderID,
        title = groupTitle,
        senderName = senderName,
        preview = preview,
    )
}

internal suspend fun ChatSession.registerDevicePushToken(token: String) {
    require(token.length in 1..4096 && token.none(Char::isISOControl))
    val activeCore = sessionCore ?: return
    if (!ready || isSessionClosed || needsProfile || needsIdentitySetup || profile == null) return
    sessionRequest(
        "PUT",
        "/v1/devices/push",
        JSONObject().put("provider", "fcm").put("token", token).put("environment", "production"),
        activeCore.device,
    )
    PushDelivery.markPushRegistered(appContext, userID, activeCore.device.id, token)
}
