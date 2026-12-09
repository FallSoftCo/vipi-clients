package co.fallsoft.vipi.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * FCM receiver that immediately drains encrypted inbox messages and posts alerts while Play
 * Services holds the high-priority wake lock, falling back to durable WorkManager retries if the
 * fast path fails or times out.
 */
class VipiMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushDelivery.request(this, registration = true)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data != mapOf("kind" to "inbox_changed")) return
        val delivered =
            runCatching {
                    runBlocking(Dispatchers.Main) {
                        syncInboxAndNotify(applicationContext, timeoutMs = 12_000)
                    }
                }
                .getOrDefault(false)
        if (!delivered) PushDelivery.request(this)
    }

    @Deprecated("Deprecated in Java")
    override fun onDeletedMessages() {
        PushDelivery.request(this)
    }
}
