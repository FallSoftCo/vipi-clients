package co.fallsoft.vipi.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.transport.DeliverySessions
import com.google.firebase.messaging.FirebaseMessaging
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shared inbox drain + notification poster used by both immediate FCM wakes
 * (`VipiMessagingService`) and durable `WorkManager` retries (`InboxWorker`). Returns `true` when
 * sync completed cleanly or there is no active signed-in account; returns `false` when a durable
 * WorkManager retry is needed.
 */
internal suspend fun syncInboxAndNotify(
    context: Context,
    timeoutMs: Long,
    preloadedAuth: Authentication? = null,
    preloadedUser: String? = null,
    debugTransport: co.fallsoft.vipi.transport.ChatTransport? = null,
    debugForceFirebaseConfigured: Boolean = false,
    urgency: String? = null,
): Boolean =
    withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val firebaseConfigured =
            BuildConfig.FIREBASE_CONFIGURED || (BuildConfig.DEBUG && debugForceFirebaseConfigured)
        if (!firebaseConfigured) return@withContext true
        check(debugTransport == null || BuildConfig.DEBUG)
        val auth = preloadedAuth ?: Authentication(app)
        val user = preloadedUser ?: auth.userID ?: return@withContext true
        if (
            preloadedAuth == null &&
                suspendRunCatching { PrivateDeletionStore(app).load() }
                    .getOrElse {
                        return@withContext false
                    } != null
        )
            return@withContext true
        var chat: ChatSession? = null
        var notified = false
        try {
            withTimeout(timeoutMs) {
                val active =
                    withContext(Dispatchers.Main.immediate) {
                        DeliverySessions.acquire(app, auth, user, transport = debugTransport).also {
                            chat = it
                        }
                    }
                // Push must never register a replacement phone or create a profile.
                val synchronized =
                    withContext(Dispatchers.Main.immediate) {
                        if (!active.ready) return@withContext false
                        active.checkInboxProtocol()
                        active.synchronize(backgroundPush = true)
                        true
                    }
                if (!synchronized) return@withTimeout true
                if (auth.isCurrentAccount(user) && PrivateDeletionStore(app).load() == null) {
                    if (urgency == "call_cancel" && !VoiceCallController.hasRingingCall()) {
                        PushDelivery.clearIncomingCall(app)
                    }
                    PushDelivery.awaitNotificationImmersion(app, active)
                    if (auth.isCurrentAccount(user) && PrivateDeletionStore(app).load() == null) {
                        PushDelivery.notifyAsync(app, active)
                        notified = true
                    }
                }
                withContext(Dispatchers.Main.immediate) { active.lastSyncComplete }
            }
        } catch (cancelled: CancellationException) {
            if (cancelled is TimeoutCancellationException) {
                Log.w("VipiPush", "syncInboxAndNotify timed out after ${timeoutMs}ms")
                false
            } else throw cancelled
        } catch (failure: Exception) {
            Log.w("VipiPush", "syncInboxAndNotify failed: ${failure.javaClass.simpleName}")
            false
        } finally {
            val leased = chat
            if (leased != null) {
                if (!notified) {
                    postPendingNotificationsBestEffort(app, leased, auth, user, urgency)
                }
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    DeliverySessions.release(leased)
                }
            }
        }
    }

private suspend fun postPendingNotificationsBestEffort(
    app: Context,
    leased: ChatSession,
    auth: Authentication,
    user: String,
    urgency: String?,
) {
    withContext(NonCancellable) {
        withTimeoutOrNull(1_500L) {
            val sessionUsable =
                withContext(Dispatchers.Main.immediate) { leased.ready && !leased.isSessionClosed }
            val canNotify =
                sessionUsable &&
                    auth.isCurrentAccount(user) &&
                    suspendRunCatching { PrivateDeletionStore(app).load() }.getOrNull() == null
            if (!canNotify) return@withTimeoutOrNull
            if (urgency == "call_cancel" && !VoiceCallController.hasRingingCall()) {
                PushDelivery.clearIncomingCall(app)
            }
            suspendRunCatching { PushDelivery.notifyAsync(app, leased) }
        }
    }
}

/**
 * Durable WorkManager worker that drains encrypted inbox deliveries or refreshes FCM registration.
 * Acquires the account's shared DeliverySessions handle and never initiates device recovery.
 */
class InboxWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun getForegroundInfo(): ForegroundInfo =
        createForegroundInfo(applicationContext)

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val testConfig = if (BuildConfig.DEBUG) debugTestConfig else null
            val firebaseConfigured =
                BuildConfig.FIREBASE_CONFIGURED || testConfig?.forceFirebaseConfigured == true
            if (!firebaseConfigured) return@withContext Result.success()
            val auth =
                testConfig?.authFactory?.invoke(applicationContext)
                    ?: Authentication(applicationContext)
            val user = auth.userID ?: return@withContext Result.success()
            val pendingDeletion = suspendRunCatching {
                testConfig?.deletionLoader?.invoke(applicationContext)
                    ?: PrivateDeletionStore(applicationContext).load()
            }
                .getOrElse {
                    return@withContext Result.failure()
                }
            if (pendingDeletion != null) return@withContext Result.success()
            if (!inputData.getBoolean("registration", false)) {
                val synced =
                    if (testConfig?.syncExecutor != null) {
                        testConfig.syncExecutor.invoke(applicationContext, 90_000L, auth, user)
                    } else {
                        syncInboxAndNotify(
                            applicationContext,
                            timeoutMs = 90_000,
                            preloadedAuth = auth,
                            preloadedUser = user,
                        )
                    }
                return@withContext if (synced) {
                    Result.success()
                } else if (runAttemptCount < 3) {
                    Result.retry()
                } else {
                    Result.failure()
                }
            }
            if (testConfig?.registerExecutor != null) {
                return@withContext try {
                    testConfig.registerExecutor.invoke(applicationContext, auth, user)
                    Result.success()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (runAttemptCount < 3) Result.retry() else Result.failure()
                }
            }
            var chat: ChatSession? = null
            try {
                withTimeout(90_000) {
                    val active =
                        withContext(Dispatchers.Main.immediate) {
                            DeliverySessions.acquire(applicationContext, auth, user).also {
                                chat = it
                            }
                        }
                    val ready = withContext(Dispatchers.Main.immediate) { active.ready }
                    if (!ready) return@withTimeout
                    val messaging = FirebaseMessaging.getInstance()
                    messaging.isAutoInitEnabled = true
                    val token = messaging.token.await()
                    withContext(Dispatchers.Main.immediate) { active.registerPush(token) }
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
                chat?.let { leased ->
                    withContext(NonCancellable + Dispatchers.Main.immediate) {
                        DeliverySessions.release(leased)
                    }
                }
            }
        }

    internal data class DebugTestConfig(
        val forceFirebaseConfigured: Boolean = true,
        val authFactory: ((Context) -> Authentication)? = null,
        val deletionLoader: ((Context) -> DeletionRecord?)? = null,
        val syncExecutor: (suspend (Context, Long, Authentication, String) -> Boolean)? = null,
        val registerExecutor: (suspend (Context, Authentication, String) -> Unit)? = null,
    )

    companion object {
        internal const val SYNC_CHANNEL_ID = "vipi_background_sync"
        internal const val SYNC_NOTIFICATION_ID = 6

        internal fun createForegroundInfo(context: Context): ForegroundInfo {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager != null && manager.getNotificationChannel(SYNC_CHANNEL_ID) == null) {
                val channel =
                    NotificationChannel(
                            SYNC_CHANNEL_ID,
                            context.getString(R.string.notification_channel_messages),
                            NotificationManager.IMPORTANCE_LOW,
                        )
                        .apply {
                            setShowBadge(false)
                            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                        }
                manager.createNotificationChannel(channel)
            }
            val notification =
                NotificationCompat.Builder(context, SYNC_CHANNEL_ID)
                    .setSmallIcon(R.drawable.vipi_notification)
                    .setContentTitle(context.getString(R.string.app_brand_name))
                    .setContentText(context.getString(R.string.notification_new_message_body))
                    .setSilent(true)
                    .setOnlyAlertOnce(true)
                    .setOngoing(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .build()
            return ForegroundInfo(SYNC_NOTIFICATION_ID, notification)
        }

        @Volatile
        internal var debugTestConfig: DebugTestConfig? = null
            set(value) {
                check(BuildConfig.DEBUG)
                field = value
            }
    }
}
