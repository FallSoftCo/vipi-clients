package co.fallsoft.vipi.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.transport.DeliverySessions
import com.google.firebase.messaging.FirebaseMessaging
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Durable WorkManager worker that drains encrypted inbox deliveries or refreshes FCM registration.
 * Acquires the account's shared DeliverySessions handle and never initiates device recovery.
 */
class InboxWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.Main.immediate) {
            if (!BuildConfig.FIREBASE_CONFIGURED) return@withContext Result.success()
            val auth = Authentication(applicationContext)
            val user = auth.userID ?: return@withContext Result.success()
            if (
                runCatching { PrivateDeletionStore(applicationContext).load() }
                    .getOrElse {
                        return@withContext Result.failure()
                    } != null
            )
                return@withContext Result.success()
            var chat: ChatSession? = null
            try {
                withTimeout(90_000) {
                    chat = DeliverySessions.acquire(applicationContext, auth, user)
                    val active = requireNotNull(chat)
                    // Push must never register a replacement phone or create a profile.
                    if (!active.ready) return@withTimeout
                    if (inputData.getBoolean("registration", false)) {
                        val messaging = FirebaseMessaging.getInstance()
                        messaging.isAutoInitEnabled = true
                        val token = messaging.token.await()
                        active.registerPush(token)
                    } else {
                        active.checkInboxProtocol()
                        active.synchronize()
                        if (
                            auth.isCurrentAccount(user) &&
                                PrivateDeletionStore(applicationContext).load() == null
                        ) {
                            PushDelivery.awaitNotificationImmersion(applicationContext, active)
                            if (
                                auth.isCurrentAccount(user) &&
                                    PrivateDeletionStore(applicationContext).load() == null
                            )
                                PushDelivery.notify(applicationContext, active)
                        }
                        if (!active.lastSyncComplete) throw IOException("Delivery incomplete")
                    }
                }
                Result.success()
            } catch (_: TimeoutCancellationException) {
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            } finally {
                chat?.let(DeliverySessions::release)
            }
        }
}
