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
 * Shared inbox drain + notification poster used by both immediate FCM wakes (`VipiMessagingService`)
 * and durable `WorkManager` retries (`InboxWorker`). Returns `true` when sync completed cleanly or
 * there is no active signed-in account; returns `false` when a durable WorkManager retry is needed.
 */
internal suspend fun syncInboxAndNotify(context: Context, timeoutMs: Long): Boolean =
    withContext(Dispatchers.Main.immediate) {
        val app = context.applicationContext
        if (!BuildConfig.FIREBASE_CONFIGURED) return@withContext true
        val auth = Authentication(app)
        val user = auth.userID ?: return@withContext true
        if (
            runCatching { PrivateDeletionStore(app).load() }.getOrElse {
                return@withContext false
            } != null
        )
            return@withContext true
        var chat: ChatSession? = null
        try {
            withTimeout(timeoutMs) {
                chat = DeliverySessions.acquire(app, auth, user)
                val active = requireNotNull(chat)
                // Push must never register a replacement phone or create a profile.
                if (!active.ready) return@withTimeout true
                active.checkInboxProtocol()
                active.synchronize()
                if (
                    auth.isCurrentAccount(user) && PrivateDeletionStore(app).load() == null
                ) {
                    PushDelivery.awaitNotificationImmersion(app, active)
                    if (
                        auth.isCurrentAccount(user) && PrivateDeletionStore(app).load() == null
                    )
                        PushDelivery.notify(app, active)
                }
                active.lastSyncComplete
            }
        } catch (cancelled: CancellationException) {
            if (cancelled is TimeoutCancellationException) false else throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            chat?.let(DeliverySessions::release)
        }
    }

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
            if (!inputData.getBoolean("registration", false)) {
                return@withContext if (syncInboxAndNotify(applicationContext, timeoutMs = 90_000)) {
                    Result.success()
                } else if (runAttemptCount < 3) {
                    Result.retry()
                } else {
                    Result.failure()
                }
            }
            var chat: ChatSession? = null
            try {
                withTimeout(90_000) {
                    chat = DeliverySessions.acquire(applicationContext, auth, user)
                    val active = requireNotNull(chat)
                    if (!active.ready) return@withTimeout
                    val messaging = FirebaseMessaging.getInstance()
                    messaging.isAutoInitEnabled = true
                    val token = messaging.token.await()
                    active.registerPush(token)
                }
                Result.success()
            } catch (_: TimeoutCancellationException) {
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            } catch (_: Exception) {
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            } finally {
                chat?.let(DeliverySessions::release)
            }
        }
}
