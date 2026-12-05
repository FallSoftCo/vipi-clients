package co.fallsoft.vipi.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Thin FCM service translating push wakes and token rotations into durable WorkManager jobs. No
 * decryption or network I/O runs directly on the Firebase service thread.
 */
class VipiMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushDelivery.request(this, registration = true)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data == mapOf("kind" to "inbox_changed")) PushDelivery.request(this)
    }

    @Deprecated("Deprecated in Java")
    override fun onDeletedMessages() {
        PushDelivery.request(this)
    }
}
