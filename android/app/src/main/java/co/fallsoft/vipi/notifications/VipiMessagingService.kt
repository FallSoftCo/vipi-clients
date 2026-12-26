package co.fallsoft.vipi.notifications

import android.content.Context
import android.os.Looper
import android.os.UserManager
import android.util.Log
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.etiquette.PushWakeNotificationMetadata
import co.fallsoft.vipi.transport.DeliverySessions
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * FCM receiver that immediately drains encrypted inbox messages and posts alerts while Play
 * Services holds the high-priority wake lock, falling back to durable WorkManager retries if the
 * fast path fails or times out.
 */
class VipiMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushDelivery.clearPushRegistered(this)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            PushDelivery.request(this, registration = true, synchronous = false)
            return
        }
        val registered = runCatching {
            runBlocking(Dispatchers.IO) {
                registerNewTokenDirectly(applicationContext, token, TOKEN_SYNC_TIMEOUT_MS)
            }
        }
            .getOrDefault(false)
        if (!registered) {
            PushDelivery.request(this, registration = true, synchronous = true)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (!shouldHandlePushData(message.data)) return
        val urgency = message.data["urgency"]
        val wakeMeta = PushWakeNotificationMetadata.parse(message.data)
        val isSkdmSync = message.data["kind"] == "skdm_sync" || urgency == "skdm_sync"
        val effectiveUrgency =
            when {
                isSkdmSync -> "skdm_sync"
                wakeMeta.isWakeV1 -> "wake-v1"
                else -> urgency
            }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            PushDelivery.request(
                this,
                immediateFallback = true,
                synchronous = false,
                urgency = effectiveUrgency,
            )
            return
        }
        val urgent = isUrgentPush(effectiveUrgency)
        if (urgent) {
            activeNormalSyncJob.getAndSet(null)?.cancel()
        }
        val timeoutMs = fastPathTimeoutForUrgency(effectiveUrgency)
        val delivered = runCatching {
            runBlocking(Dispatchers.IO) {
                val job = coroutineContext[Job]
                if (!urgent) activeNormalSyncJob.set(job)
                try {
                    syncInboxAndNotify(
                        applicationContext,
                        timeoutMs = timeoutMs,
                        urgency = effectiveUrgency,
                    )
                } finally {
                    if (!urgent) activeNormalSyncJob.compareAndSet(job, null)
                }
            }
        }
            .onFailure { failure ->
                Log.w(TAG, "FCM fast-path exception: ${failure.javaClass.simpleName}")
            }
            .getOrDefault(false)
        if (!delivered) {
            val unlocked =
                runCatching {
                    getSystemService(UserManager::class.java)?.isUserUnlocked
                }
                    .getOrNull() ?: true
            val stillSignedInOrLocked =
                !unlocked ||
                    runCatching { Authentication(applicationContext).userID != null }
                        .getOrDefault(true)
            if (stillSignedInOrLocked) {
                Log.w(
                    TAG,
                    "FCM fast-path incomplete (urgency=${effectiveUrgency ?: "normal"}); queuing worker",
                )
                PushDelivery.request(
                    this,
                    immediateFallback = true,
                    synchronous = true,
                    urgency = effectiveUrgency,
                )
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onDeletedMessages() {
        PushDelivery.request(this, immediateFallback = true, synchronous = true)
    }

    companion object {
        private const val TAG = "VipiMessagingService"
        internal const val FAST_PATH_TIMEOUT_MS = 18_000L
        internal const val NORMAL_FAST_PATH_TIMEOUT_MS = 10_000L
        private const val TOKEN_SYNC_TIMEOUT_MS = 8_000L
        private val ALLOWED_URGENCIES =
            setOf("normal", "call", "call_cancel", "skdm_sync", "wake-v1", "deferred_wake")
        private val URGENT_URGENCIES = setOf("call", "call_cancel")
        private val activeNormalSyncJob = AtomicReference<Job?>(null)

        internal fun isUrgentPush(urgency: String?): Boolean = urgency in URGENT_URGENCIES

        internal fun fastPathTimeoutForUrgency(urgency: String?): Long =
            if (isUrgentPush(urgency)) FAST_PATH_TIMEOUT_MS else NORMAL_FAST_PATH_TIMEOUT_MS

        internal fun shouldHandlePushData(data: Map<String, String>): Boolean {
            if (data["kind"] == "skdm_sync") return true
            if (VipiPushKind.isHandledWireKind(data["kind"])) {
                val urgency = data["urgency"]
                return urgency == null || urgency in ALLOWED_URGENCIES
            }
            val wakeMeta = PushWakeNotificationMetadata.parse(data)
            if (wakeMeta.isWakeV1) return true
            if (!wakeMeta.isInboxChanged) return false
            val urgency = data["urgency"]
            return urgency == null || urgency in ALLOWED_URGENCIES
        }

        private suspend fun registerNewTokenDirectly(
            context: Context,
            token: String,
            timeoutMs: Long,
        ): Boolean {
            if (!BuildConfig.FIREBASE_CONFIGURED || token.isBlank()) return false
            val app = context.applicationContext
            val auth = Authentication(app)
            val user = auth.userID ?: return true
            val startedGeneration = auth.generation
            if (!isPushRegistrationAllowed(app)) return true
            val hasDeletion = {
                suspendRunCatching { PrivateDeletionStore(app).load() }.getOrNull() != null
            }
            if (hasDeletion()) return true
            var leased: ChatSession? = null
            return try {
                withTimeoutOrNull(timeoutMs) {
                    executeGuardedPushRegistration(
                        expectedUser = user,
                        startedGeneration = startedGeneration,
                        currentGeneration = { auth.generation },
                        notificationsAllowed = { isPushRegistrationAllowed(app) },
                        isCurrentAccount = auth::isCurrentAccount,
                        hasPendingDeletion = hasDeletion,
                        acquireAndCheckReady = {
                            val active =
                                withContext(Dispatchers.Main.immediate) {
                                    DeliverySessions.acquire(app, auth, user).also { leased = it }
                                }
                            val ready =
                                withContext(Dispatchers.Main.immediate) {
                                    active.ready && !active.isSessionClosed
                                }
                            if (ready) true else null
                        },
                        fetchToken = { token },
                        registerToken = { liveToken ->
                            val active = leased ?: return@executeGuardedPushRegistration
                            val deletionPending = hasDeletion()
                            withContext(Dispatchers.Main.immediate) {
                                if (
                                    !active.isSessionClosed &&
                                        active.userID == user &&
                                        auth.generation == startedGeneration &&
                                        auth.isCurrentAccount(user) &&
                                        isPushRegistrationAllowed(app) &&
                                        !deletionPending
                                ) {
                                    active.registerPush(liveToken)
                                }
                            }
                        },
                        release = {
                            leased?.let { session ->
                                leased = null
                                withContext(NonCancellable + Dispatchers.Main.immediate) {
                                    DeliverySessions.release(session)
                                }
                            }
                        },
                    )
                } ?: false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            } finally {
                leased?.let { session ->
                    withContext(NonCancellable + Dispatchers.Main.immediate) {
                        DeliverySessions.release(session)
                    }
                }
            }
        }
    }
}
