package co.fallsoft.vipi.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.MainActivity
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.MessageTranslationPhase
import co.fallsoft.vipi.media.CallSignalPayload
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Coordinates WorkManager inbox-sync scheduling and privacy-preserving Android notifications. Never
 * displays plaintext on a locked screen or while the app process is in the foreground.
 */
internal object PushDelivery {
    const val CHANNEL = "vipi_messages_alerts"
    const val LEGACY_CHANNEL = "vipi_messages"
    const val ACTION = "co.fallsoft.vipi.OPEN_INBOX"
    const val ACTION_OPEN_CALL = "co.fallsoft.vipi.OPEN_CALL"
    private const val INBOX_WORK = "vipi-inbox"
    private const val REGISTER_WORK = "vipi-push-registration"
    private const val GROUP = "vipi-delivery"
    private val enqueueExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "vipi-push-enqueue").apply { isDaemon = true }
    }

    internal enum class InboxEnqueueAction {
        ENQUEUE_REPLACE,
        APPEND_SUCCESSOR,
        COALESCE_NOOP,
    }

    /**
     * Pure 2-slot coalescing decision: permits at most 1 RUNNING + 1 queued (ENQUEUED/BLOCKED)
     * successor job so wakeups arriving during an active drain are never lost while offline/push
     * storms can never build unbounded WorkManager chains.
     */
    internal fun decideInboxEnqueueAction(states: List<WorkInfo.State>): InboxEnqueueAction {
        val hasQueued = states.any { it == WorkInfo.State.ENQUEUED || it == WorkInfo.State.BLOCKED }
        if (hasQueued) return InboxEnqueueAction.COALESCE_NOOP
        val hasRunning = states.any { it == WorkInfo.State.RUNNING }
        return if (hasRunning) InboxEnqueueAction.APPEND_SUCCESSOR
        else InboxEnqueueAction.ENQUEUE_REPLACE
    }

    internal fun enqueueUniqueCoalesced(
        workManager: WorkManager,
        uniqueName: String,
        request: OneTimeWorkRequest,
    ): InboxEnqueueAction {
        val states = runCatching {
            workManager.getWorkInfosForUniqueWork(uniqueName).get().map { it.state }
        }
            .getOrDefault(emptyList())
        val action = decideInboxEnqueueAction(states)
        when (action) {
            InboxEnqueueAction.COALESCE_NOOP -> Unit
            InboxEnqueueAction.APPEND_SUCCESSOR ->
                workManager.enqueueUniqueWork(
                    uniqueName,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    request,
                )
            InboxEnqueueAction.ENQUEUE_REPLACE ->
                workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, request)
        }
        return action
    }

    fun request(context: Context, registration: Boolean = false) {
        if (!BuildConfig.FIREBASE_CONFIGURED) return
        val appContext = context.applicationContext
        val builder =
            OneTimeWorkRequestBuilder<InboxWorker>()
                .setInputData(workDataOf("registration" to registration))
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag(GROUP)
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        val request = builder.build()
        val uniqueName = if (registration) REGISTER_WORK else INBOX_WORK
        enqueueExecutor.execute {
            runCatching {
                enqueueUniqueCoalesced(WorkManager.getInstance(appContext), uniqueName, request)
            }
        }
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag(GROUP)
        clearPosted(context)
    }

    fun permissionGranted(context: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    fun allowed(context: Context) =
        permissionGranted(context) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            context
                .getSystemService(NotificationManager::class.java)
                .getNotificationChannel(CHANNEL)
                ?.importance != NotificationManager.IMPORTANCE_NONE

    private const val ALERT_ID = 1
    private const val INCOMING_CALL_ALERT_ID = 4
    private const val TAG_PREFIX = "vipi-message-"
    private const val INCOMING_CALL_TAG = "vipi-incoming-call"

    internal data class Alert(
        val tag: String?,
        val notification: Notification,
        val deliveries: Map<UUID, String>,
    )

    private fun tag(account: String, peer: UUID): String =
        TAG_PREFIX + UUID.nameUUIDFromBytes("$account/$peer".toByteArray())

    private fun posted(context: Context) =
        context.getSystemService(NotificationManager::class.java).activeNotifications.filter {
            it.id == ALERT_ID && (it.tag == null || it.tag.startsWith(TAG_PREFIX))
        }

    fun clearPosted(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        posted(context).forEach { manager.cancel(it.tag, it.id) }
        clearIncomingCall(context)
    }

    fun clearIncomingCall(context: Context) {
        NotificationManagerCompat.from(context).cancel(INCOMING_CALL_TAG, INCOMING_CALL_ALERT_ID)
    }

    fun notifyIncomingCall(context: Context, account: String, callId: String) {
        if (!allowed(context)) return
        val foreground = runCatching {
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
            .getOrDefault(false)
        if (foreground) return
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_CALL)
                .setIdentifier("$INCOMING_CALL_TAG-$callId")
                .putExtra("notification_account", account)
                .putExtra("notification_call_id", callId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending =
            PendingIntent.getActivity(
                context,
                INCOMING_CALL_ALERT_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.vipi_notification)
                .setContentTitle(context.getString(R.string.notification_incoming_call_title))
                .setContentText(context.getString(R.string.notification_incoming_call_body))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setTimeoutAfter(CallSignalPayload.MAX_OFFER_AGE_MS)
                .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(INCOMING_CALL_TAG, INCOMING_CALL_ALERT_ID, notification)
        } catch (_: SecurityException) {
            /* permission changed */
        }
    }

    fun clearPeer(context: Context, account: String, peer: UUID) {
        NotificationManagerCompat.from(context).cancel(tag(account, peer), ALERT_ID)
    }

    fun previewLine(text: String): String? {
        val line =
            text
                .replace(
                    Regex("[\\p{Cc}\\p{Z}\\u061C\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]+"),
                    " ",
                )
                .trim()
        if (line.isEmpty()) return null
        return if (line.codePointCount(0, line.length) <= 160) line
        else line.substring(0, line.offsetByCodePoints(0, 159)).trimEnd() + "…"
    }

    // Wait briefly for the same account-owned tasks as chat. Notification delivery
    // never prepares a translation model. Rebuild eligibility after any suspension.
    internal suspend fun awaitNotificationImmersion(context: Context, chat: ChatSession) {
        if (!allowed(context) || !context.getSystemService(UserManager::class.java).isUserUnlocked)
            return
        withContext(Dispatchers.Main.immediate) {
            if (
                !chat.notificationPreviews ||
                    ProcessLifecycleOwner.get()
                        .lifecycle
                        .currentState
                        .isAtLeast(Lifecycle.State.STARTED)
            )
                return@withContext
            withTimeoutOrNull(1500) {
                for (thread in chat.threads.asSequence().filter { it.unread > 0 }.take(4)) {
                    if (chat.contacts[thread.peer] == null) continue
                    val delivery =
                        suspendRunCatching { chat.notificationDelivery(thread.peer, true) }
                            .getOrNull() ?: continue
                    val original = delivery.originalForImmersion ?: continue
                    if (!delivery.pending) continue
                    val owner = chat.translationFor(ConversationRef.Direct(thread.peer)) ?: continue
                    // The receive path has already queued this immutable message for chat. Observe
                    // that work without starting another lesson or changing its vocabulary order.
                    owner.retain(delivery.id, original)
                    try {
                        snapshotFlow { owner.state(delivery.id, original)?.phase }
                            .first {
                                it == MessageTranslationPhase.READY ||
                                    it == MessageTranslationPhase.FAILED
                            }
                    } finally {
                        owner.release(delivery.id, original)
                    }
                }
            }
        }
    }

    internal suspend fun notifyAsync(context: Context, chat: ChatSession) {
        withContext(Dispatchers.IO) {
            if (!allowed(context)) return@withContext
            val foreground =
                withContext(Dispatchers.Main.immediate) {
                    ProcessLifecycleOwner.get()
                        .lifecycle
                        .currentState
                        .isAtLeast(Lifecycle.State.STARTED)
                }
            if (foreground) return@withContext
            val protectedStorageAvailable =
                context.getSystemService(UserManager::class.java).isUserUnlocked
            val alerts = buildNotifications(context, chat, protectedStorageAvailable)
            postAlerts(context, chat, alerts)
        }
    }

    fun notify(context: Context, chat: ChatSession) {
        if (
            !allowed(context) ||
                ProcessLifecycleOwner.get()
                    .lifecycle
                    .currentState
                    .isAtLeast(Lifecycle.State.STARTED)
        )
            return
        val protectedStorageAvailable =
            context.getSystemService(UserManager::class.java).isUserUnlocked
        val alerts = buildNotifications(context, chat, protectedStorageAvailable)
        postAlerts(context, chat, alerts)
    }

    private fun postAlerts(context: Context, chat: ChatSession, alerts: List<Alert>) {
        val manager = NotificationManagerCompat.from(context)
        val current = alerts.map { it.tag }.toSet()
        posted(context).filter { it.tag !in current }.forEach { manager.cancel(it.tag, it.id) }
        // Empty deliveries describe the desired shade state but have already
        // been posted. A duplicate wake or a new peer must respect dismissal.
        try {
            for (alert in alerts) if (alert.deliveries.isNotEmpty()) {
                manager.notify(alert.tag, ALERT_ID, alert.notification)
                chat.notificationPosted(alert.deliveries)
            }
        } catch (_: SecurityException) {
            /* permission changed */
        }
    }

    internal fun shouldPostMessageRequestAlert(
        notificationPreviews: Boolean,
        protectedStorageAvailable: Boolean,
    ): Boolean = notificationPreviews && protectedStorageAvailable

    internal fun buildNotifications(
        context: Context,
        chat: ChatSession,
        protectedStorageAvailable: Boolean,
    ): List<Alert> {
        if (!chat.ready || chat.needsReauthentication || chat.needsDeviceRecovery)
            return emptyList()
        val unread =
            chat.threads.filter {
                it.unread > 0 &&
                    it.peer !in chat.blockedPeers &&
                    it.peer !in chat.peersNeedingRecovery
            }
        if (unread.isEmpty()) return emptyList()
        fun build(
            peer: UUID?,
            sender: String? = null,
            body: String? = null,
        ): Notification {
            val intent =
                Intent(context, MainActivity::class.java)
                    .setAction(ACTION)
                    .setIdentifier(
                        peer?.let { tag(chat.userID, it) }
                            ?: "vipi-inbox-" + UUID.nameUUIDFromBytes(chat.userID.toByteArray())
                    )
                    .putExtra("notification_account", chat.userID)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (peer != null) intent.putExtra("notification_peer", peer.toString())
            val pending =
                PendingIntent.getActivity(
                    context,
                    ALERT_ID,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val builder =
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.vipi_notification)
                    .setContentTitle(sender ?: context.getString(R.string.app_brand_name))
                    .setContentText(
                        body ?: context.getString(R.string.notification_new_message_body)
                    )
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            if (body != null && peer != null)
                builder
                    .setGroup(tag(chat.userID, peer))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPublicVersion(build(null))
            return builder.build()
        }
        val alerts = mutableListOf<Alert>()
        val hidden = mutableListOf<UUID>()
        val hiddenDeliveries = mutableMapOf<UUID, String>()
        for (thread in unread) {
            val peer = thread.peer
            val name =
                chat.contacts[peer]?.let { previewLine(it.displayName) ?: previewLine(it.username) }
            val receipt =
                runCatching { chat.notificationDelivery(peer, protectedStorageAvailable) }
                    .getOrNull() ?: continue
            val newDelivery = if (receipt.pending) mapOf(peer to receipt.id) else emptyMap()
            if (receipt.isMessageRequest) {
                if (
                    !shouldPostMessageRequestAlert(
                        chat.notificationPreviews,
                        protectedStorageAvailable,
                    )
                ) {
                    hidden += peer
                    hiddenDeliveries.putAll(newDelivery)
                } else {
                    val requestBody =
                        context.getString(R.string.notification_new_message_request_body)
                    alerts +=
                        Alert(tag(chat.userID, peer), build(peer, null, requestBody), newDelivery)
                }
                continue
            }
            val body = if (name != null) receipt.preview else null
            if (body != null)
                alerts += Alert(tag(chat.userID, peer), build(peer, name, body), newDelivery)
            else {
                hidden += peer
                hiddenDeliveries.putAll(newDelivery)
            }
        }
        if (hidden.isNotEmpty())
            alerts += Alert(null, build(hidden.singleOrNull()), hiddenDeliveries)
        return alerts
    }

    private const val PUSH_REG_PREFS = "vipi_push_registration"
    private const val KEY_CONFIRMED_WATERMARK = "confirmed_user_device"

    internal fun isPushRegistered(context: Context, userID: String, deviceId: UUID): Boolean =
        runCatching {
            context.applicationContext
                .getSharedPreferences(PUSH_REG_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_CONFIRMED_WATERMARK, null) == "$userID:$deviceId"
        }
        .getOrDefault(false)

    internal fun markPushRegistered(context: Context, userID: String, deviceId: UUID) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PUSH_REG_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CONFIRMED_WATERMARK, "$userID:$deviceId")
                .apply()
        }
    }

    internal fun clearPushRegistered(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PUSH_REG_PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_CONFIRMED_WATERMARK)
                .apply()
        }
    }
}
