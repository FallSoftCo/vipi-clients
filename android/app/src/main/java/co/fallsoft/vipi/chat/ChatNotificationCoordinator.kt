package co.fallsoft.vipi.chat

import co.fallsoft.vipi.immersion.ConversationRef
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
            val thread = store.get("thread", peer.toString()) ?: return@transaction null
            val summary = JSONObject(thread.toString(Charsets.UTF_8))
            // Old receipts predate dismissal tracking. Wait for a genuine new
            // arrival instead of reconstructing an alert on upgrade.
            if (summary.optInt("unread") <= 0 || !summary.optBoolean("notificationDeliveryTracked"))
                return@transaction null
            val id =
                summary.optString("notificationMessage").takeIf { it.isNotEmpty() }
                    ?: return@transaction null
            val pending =
                store.get("posted-notification", peer.toString())?.toString(Charsets.UTF_8) != id
            if (!protectedStorageAvailable)
                return@transaction ChatSession.NotificationDelivery(id, pending, null)
            val message =
                store.get("incoming", id)?.let(StoredChat::parse) ?: return@transaction null
            if (
                message.seen ||
                    message.state != "delivered" ||
                    message.envelope.sender != peer ||
                    message.envelope.recipient != store.account ||
                    message.envelope.id.toString() != id
            )
                return@transaction null
            val consent = store.get("local", "notification-previews")?.toString(Charsets.UTF_8)
            val preview =
                if (
                    notificationPreviews &&
                        consent != null &&
                        consent == summary.optString("notificationConsent")
                )
                    PushDelivery.previewLine(message.text)
                else null
            ChatSession.NotificationDelivery(
                id,
                pending,
                preview,
                message.text.takeIf { preview != null && it.length <= 512 },
            )
        } ?: return null
    val original = delivery.originalForImmersion ?: return delivery
    val face = translationFor(ConversationRef.Direct(peer))?.state(delivery.id, original)?.value
    val practice = face?.let { PushDelivery.previewLine(it.practiceReading ?: it.practiceText) }
    return if (practice == null) delivery else delivery.copy(preview = practice)
}

internal suspend fun ChatSession.registerDevicePushToken(token: String) {
    require(token.length in 1..4096 && token.none(Char::isISOControl))
    val activeCore = sessionCore ?: return
    if (!ready) return
    sessionRequest(
        "PUT",
        "/v1/devices/push",
        JSONObject().put("provider", "fcm").put("token", token).put("environment", "production"),
        activeCore.device,
    )
}
