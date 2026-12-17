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
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = store,
                peer = peer,
                notificationPreviews = notificationPreviews,
                protectedStorageAvailable = protectedStorageAvailable,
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
    PushDelivery.markPushRegistered(appContext, userID, activeCore.device.id)
}
