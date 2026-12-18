package co.fallsoft.vipi.notifications

import android.util.Log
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
        PushDelivery.clearPushRegistered(this)
        PushDelivery.request(this, registration = true)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (!shouldHandlePushData(message.data)) return
        val urgency = message.data["urgency"]
        val delivered = runCatching {
            runBlocking(Dispatchers.IO) {
                syncInboxAndNotify(
                    applicationContext,
                    timeoutMs = FAST_PATH_TIMEOUT_MS,
                    urgency = urgency,
                )
            }
        }
            .onFailure { failure ->
                Log.w(TAG, "FCM fast-path exception: ${failure.javaClass.simpleName}")
            }
            .getOrDefault(false)
        if (!delivered) {
            Log.w(TAG, "FCM fast-path incomplete (urgency=${urgency ?: "normal"}); queuing worker")
            PushDelivery.request(this)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onDeletedMessages() {
        PushDelivery.request(this)
    }

    companion object {
        private const val TAG = "VipiMessagingService"
        internal const val FAST_PATH_TIMEOUT_MS = 18_000L
        private val ALLOWED_URGENCIES = setOf("normal", "call", "call_cancel")

        internal fun shouldHandlePushData(data: Map<String, String>): Boolean {
            if (data["kind"] != "inbox_changed") return false
            if (data.keys.any { it != "kind" && it != "urgency" }) return false
            val urgency = data["urgency"]
            return urgency == null || urgency in ALLOWED_URGENCIES
        }
    }
}
