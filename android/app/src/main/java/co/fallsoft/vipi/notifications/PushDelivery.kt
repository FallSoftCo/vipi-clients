package co.fallsoft.vipi.notifications

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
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
import co.fallsoft.vipi.chat.CustomSoundSyncCoordinator
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.MessageTranslationPhase
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.sounds.CustomSoundPlaybackAction
import co.fallsoft.vipi.sounds.CustomSoundSlot
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Coordinates WorkManager inbox-sync scheduling and privacy-preserving Android notifications. Never
 * displays plaintext on a locked screen or while the app UI is actively visible in the foreground.
 */
internal object PushDelivery {
    const val CHANNEL = "vipi_messages_alerts"
    const val INCOMING_CALL_CHANNEL = "vipi_incoming_calls"
    const val LEGACY_CHANNEL = "vipi_messages"
    const val ACTION = "co.fallsoft.vipi.OPEN_INBOX"
    const val ACTION_OPEN_CALL = "co.fallsoft.vipi.OPEN_CALL"
    const val ACTION_ANSWER_CALL = "co.fallsoft.vipi.ANSWER_CALL"
    const val ACTION_DECLINE_CALL = "co.fallsoft.vipi.DECLINE_CALL"
    internal const val TAG_SKDM_SYNC_ONLY = "vipi-skdm-sync-only"
    internal const val EXTRA_OUTBOX_RETRY = "outbox_retry"
    internal const val EXTRA_ENQUEUED_AT_MS = "enqueued_at_ms"
    private const val INBOX_WORK = "vipi-inbox"
    private const val OUTBOX_WORK = "vipi-outbox-drain"
    private const val REGISTER_WORK = "vipi-push-registration"
    private const val GROUP = "vipi-delivery"
    private val enqueueExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "vipi-push-enqueue").apply { isDaemon = true }
    }

    @Volatile private var activityVisibilityTracked = false
    @Volatile private var activityVisible = false
    private val _activityVisibilityChanges = MutableStateFlow(0L)
    internal val activityVisibilityChanges: StateFlow<Long> =
        _activityVisibilityChanges.asStateFlow()

    fun setActivityVisible(visible: Boolean) {
        activityVisibilityTracked = true
        activityVisible = visible
        _activityVisibilityChanges.value = _activityVisibilityChanges.value + 1L
    }

    internal fun resetActivityVisibilityForTests() {
        activityVisibilityTracked = false
        activityVisible = false
        _activityVisibilityChanges.value = _activityVisibilityChanges.value + 1L
    }

    internal fun evaluateUiActivelyVisible(
        interactive: Boolean,
        keyguardLocked: Boolean,
        activityVisibilityTracked: Boolean,
        activityVisible: Boolean,
        processStarted: Boolean,
    ): Boolean {
        if (!interactive || keyguardLocked || !processStarted) return false
        return !activityVisibilityTracked || activityVisible
    }

    internal fun isUiActivelyVisible(context: Context): Boolean {
        val interactive =
            runCatching { context.getSystemService(PowerManager::class.java)?.isInteractive }
                .getOrNull() ?: true
        val locked =
            runCatching { context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked }
                .getOrNull() ?: false
        val processStarted = runCatching {
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
            .getOrDefault(false)
        return evaluateUiActivelyVisible(
            interactive = interactive,
            keyguardLocked = locked,
            activityVisibilityTracked = activityVisibilityTracked,
            activityVisible = activityVisible,
            processStarted = processStarted,
        )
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
    internal fun decideInboxEnqueueAction(states: List<WorkInfo.State>): InboxEnqueueAction =
        decideInboxEnqueueAction(
            states.map { it to false },
            incomingIsSkdmSyncOnly = false,
        )

    /**
     * Tag-aware 2-slot coalescing decision: upgrades queued silent `skdm_sync` work when an
     * alerting request (`normal`/`call`) arrives, never downgrades a queued alerting request with
     * `skdm_sync`, and coalesces duplicate `skdm_sync` requests cleanly.
     */
    internal fun decideInboxEnqueueAction(
        workItems: List<Pair<WorkInfo.State, Boolean>>,
        incomingIsSkdmSyncOnly: Boolean,
    ): InboxEnqueueAction {
        val queued = workItems.filter { (state, _) ->
            state == WorkInfo.State.ENQUEUED || state == WorkInfo.State.BLOCKED
        }
        val hasRunning = workItems.any { (state, _) -> state == WorkInfo.State.RUNNING }
        if (queued.isNotEmpty()) {
            val allQueuedSkdmOnly = queued.all { (_, skdmOnly) -> skdmOnly }
            if (allQueuedSkdmOnly && !incomingIsSkdmSyncOnly) {
                return if (hasRunning) InboxEnqueueAction.APPEND_SUCCESSOR
                else InboxEnqueueAction.ENQUEUE_REPLACE
            }
            return InboxEnqueueAction.COALESCE_NOOP
        }
        return if (hasRunning) InboxEnqueueAction.APPEND_SUCCESSOR
        else InboxEnqueueAction.ENQUEUE_REPLACE
    }

    private const val ENQUEUE_COMMIT_TIMEOUT_MS = 2_500L

    private val workQueueLock = Any()
    private val cancelEpoch = AtomicLong(0L)

    @Volatile
    internal var debugWorkCanceller: ((Context, String) -> Unit)? = null
        set(value) {
            check(BuildConfig.DEBUG)
            field = value
        }

    internal fun currentCancelEpoch(): Long = synchronized(workQueueLock) { cancelEpoch.get() }

    internal fun shouldProceedWithEnqueue(capturedEpoch: Long, currentEpoch: Long): Boolean =
        capturedEpoch == currentEpoch

    internal fun executeCancelWork(cancelWork: () -> Unit): Long =
        synchronized(workQueueLock) {
            val next = cancelEpoch.incrementAndGet()
            cancelWork()
            next
        }

    internal fun executeGuardedWorkEnqueue(
        capturedEpoch: Long,
        isStillCurrent: () -> Boolean = { true },
        enqueueWork: () -> Unit,
    ): Boolean =
        synchronized(workQueueLock) {
            if (!shouldProceedWithEnqueue(capturedEpoch, cancelEpoch.get()) || !isStillCurrent()) {
                return false
            }
            enqueueWork()
            true
        }

    internal fun enqueueUniqueCoalesced(
        workManager: WorkManager,
        uniqueName: String,
        request: OneTimeWorkRequest,
        awaitCommit: Boolean = false,
        capturedEpoch: Long = currentCancelEpoch(),
        isStillCurrent: () -> Boolean = { true },
    ): InboxEnqueueAction {
        if (!shouldProceedWithEnqueue(capturedEpoch, currentCancelEpoch()) || !isStillCurrent()) {
            return InboxEnqueueAction.COALESCE_NOOP
        }
        val workItems = runCatching {
            workManager
                .getWorkInfosForUniqueWork(uniqueName)
                .get(ENQUEUE_COMMIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .map { it.state to (TAG_SKDM_SYNC_ONLY in it.tags) }
        }
            .getOrDefault(emptyList())
        val action =
            decideInboxEnqueueAction(
                workItems,
                incomingIsSkdmSyncOnly = TAG_SKDM_SYNC_ONLY in request.tags,
            )
        var operation: androidx.work.Operation? = null
        val enqueued =
            executeGuardedWorkEnqueue(capturedEpoch, isStillCurrent) {
                operation =
                    when (action) {
                        InboxEnqueueAction.COALESCE_NOOP -> null
                        InboxEnqueueAction.APPEND_SUCCESSOR ->
                            workManager.enqueueUniqueWork(
                                uniqueName,
                                ExistingWorkPolicy.APPEND_OR_REPLACE,
                                request,
                            )
                        InboxEnqueueAction.ENQUEUE_REPLACE ->
                            workManager.enqueueUniqueWork(
                                uniqueName,
                                ExistingWorkPolicy.REPLACE,
                                request,
                            )
                    }
            }
        if (!enqueued) return InboxEnqueueAction.COALESCE_NOOP
        val committed = operation
        if (awaitCommit && committed != null) {
            runCatching { committed.result.get(ENQUEUE_COMMIT_TIMEOUT_MS, TimeUnit.MILLISECONDS) }
        }
        return action
    }

    internal fun buildInboxWorkRequest(
        registration: Boolean = false,
        immediateFallback: Boolean = false,
        sdkInt: Int = Build.VERSION.SDK_INT,
        urgency: String? = null,
        outboxRetry: Boolean = false,
        enqueuedAtMs: Long = System.currentTimeMillis(),
    ): OneTimeWorkRequest {
        val data =
            when {
                outboxRetry -> workDataOf("registration" to false, EXTRA_OUTBOX_RETRY to true)
                registration -> workDataOf("registration" to true)
                urgency != null ->
                    workDataOf(
                        "registration" to false,
                        "urgency" to urgency,
                        EXTRA_ENQUEUED_AT_MS to enqueuedAtMs,
                    )
                else -> workDataOf("registration" to false, EXTRA_ENQUEUED_AT_MS to enqueuedAtMs)
            }
        val builder =
            OneTimeWorkRequestBuilder<InboxWorker>()
                .setInputData(data)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag(GROUP)
        if (urgency == "skdm_sync") {
            builder.addTag(TAG_SKDM_SYNC_ONLY)
        }
        // Immediate non-registration fallback wakeups from VipiMessagingService omit
        // NetworkType.CONNECTED on the first expedited attempt so Doze connectivity gating cannot
        // stall recovery while Play Services' high-priority network allowlist is active.
        if (registration || outboxRetry || !immediateFallback) {
            builder.setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
        }
        if (sdkInt >= 31 && !outboxRetry) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        return builder.build()
    }

    /**
     * Enqueues a `CONNECTED`-constrained durable WorkManager pass so queued DM and group outbox
     * messages drain automatically when connectivity returns (including builds without FCM).
     */
    fun requestOutboxDrain(context: Context) {
        val appContext = context.applicationContext ?: context
        val request = buildInboxWorkRequest(outboxRetry = true)
        val capturedEpoch = currentCancelEpoch()
        enqueueExecutor.execute {
            if (shouldProceedWithEnqueue(capturedEpoch, currentCancelEpoch())) {
                runCatching {
                    enqueueUniqueCoalesced(
                        WorkManager.getInstance(appContext),
                        OUTBOX_WORK,
                        request,
                        awaitCommit = false,
                        capturedEpoch = capturedEpoch,
                    )
                }
            }
        }
    }

    fun request(
        context: Context,
        registration: Boolean = false,
        immediateFallback: Boolean = false,
        synchronous: Boolean = false,
        urgency: String? = null,
    ) {
        if (!BuildConfig.FIREBASE_CONFIGURED) return
        val appContext = context.applicationContext
        val request =
            buildInboxWorkRequest(
                registration = registration,
                immediateFallback = immediateFallback,
                urgency = urgency,
            )
        val uniqueName = if (registration) REGISTER_WORK else INBOX_WORK
        val capturedEpoch = currentCancelEpoch()
        val enqueue = {
            if (shouldProceedWithEnqueue(capturedEpoch, currentCancelEpoch())) {
                runCatching {
                    enqueueUniqueCoalesced(
                        WorkManager.getInstance(appContext),
                        uniqueName,
                        request,
                        awaitCommit = true,
                        capturedEpoch = capturedEpoch,
                    )
                }
            }
            Unit
        }
        if (synchronous && Looper.myLooper() != Looper.getMainLooper()) {
            enqueue()
        } else {
            enqueueExecutor.execute(enqueue)
        }
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext ?: context
        val canceller = if (BuildConfig.DEBUG) debugWorkCanceller else null
        executeCancelWork {
            if (canceller != null) canceller(appContext, GROUP)
            else WorkManager.getInstance(appContext).cancelAllWorkByTag(GROUP)
        }
        clearAllOfflineQuickReplies(appContext)
        clearPosted(appContext)
    }

    fun ensureIncomingCallChannel(context: Context) {
        val notifications = context.getSystemService(NotificationManager::class.java) ?: return
        val ringtone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val audioAttributes =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        notifications.createNotificationChannel(
            NotificationChannel(
                    INCOMING_CALL_CHANNEL,
                    context.getString(R.string.notification_channel_calls),
                    NotificationManager.IMPORTANCE_HIGH,
                )
                .apply {
                    description = context.getString(R.string.notification_channel_calls_description)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    enableVibration(true)
                    setShowBadge(false)
                    setSound(ringtone, audioAttributes)
                }
        )
    }

    fun permissionGranted(context: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    private fun logPushInfo(detail: String) {
        runCatching { Log.i("VipiPush", detail) }
    }

    private fun logPushWarn(detail: String) {
        runCatching { Log.w("VipiPush", detail) }
    }

    internal fun allowedDenyReason(context: Context): String? =
        when {
            !permissionGranted(context) -> "post_notifications_denied"
            !NotificationManagerCompat.from(context).areNotificationsEnabled() ->
                "notifications_disabled"
            context
                .getSystemService(NotificationManager::class.java)
                .getNotificationChannel(CHANNEL)
                ?.importance == NotificationManager.IMPORTANCE_NONE -> "channel_muted"
            else -> null
        }

    fun allowed(context: Context) = allowedDenyReason(context) == null

    fun incomingCallAllowed(context: Context): Boolean {
        if (!permissionGranted(context)) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        ensureIncomingCallChannel(context)
        return context
            .getSystemService(NotificationManager::class.java)
            .getNotificationChannel(INCOMING_CALL_CHANNEL)
            ?.importance != NotificationManager.IMPORTANCE_NONE
    }

    internal const val ALERT_ID = 1
    private const val INCOMING_CALL_ALERT_ID = 4
    private const val TAG_PREFIX = "vipi-message-"
    private const val GROUP_TAG_PREFIX = "vipi-group-"
    private const val FALLBACK_TAG = "vipi-fallback-sync"
    private const val INCOMING_CALL_TAG = "vipi-incoming-call"
    private val incomingCallLock = Any()
    private var activeIncomingCallId: String? = null
    private var activeIncomingCallPeer: UUID? = null

    internal fun incomingCallRequestCode(kind: Int, callId: String): Int {
        val maskedKind = kind and 0x7
        val maskedHash = callId.hashCode() and 0x0FFF_FFFF
        return (maskedKind shl 28) or maskedHash
    }

    internal fun incomingCallIdentifier(kindLabel: String, callId: String): String =
        "$INCOMING_CALL_TAG-$kindLabel-$callId"

    internal fun shouldClearIncomingCall(
        postedCallId: String?,
        requestedCallId: String?,
        postedPeer: UUID? = null,
        requestedPeer: UUID? = null,
    ): Boolean {
        if (requestedCallId != null && requestedCallId.isBlank()) return false
        if (requestedCallId != null && postedCallId != null && postedCallId != requestedCallId) {
            return false
        }
        if (requestedPeer != null && postedPeer != null && postedPeer != requestedPeer) {
            return false
        }
        return true
    }

    internal data class Alert(
        val tag: String?,
        val notification: Notification,
        val deliveries: Map<UUID, String> = emptyMap(),
        val groupDeliveries: Map<UUID, String> = emptyMap(),
        val messageId: String? = null,
    )

    private val consolidatedTracker = ConsolidatedNotificationTracker()

    internal fun tag(account: String, peer: UUID): String =
        TAG_PREFIX + UUID.nameUUIDFromBytes("$account/$peer".toByteArray())

    internal fun groupTag(account: String, groupId: UUID): String =
        GROUP_TAG_PREFIX + UUID.nameUUIDFromBytes("$account/group/$groupId".toByteArray())

    private fun notificationManagerCompatOrNull(context: Context): NotificationManagerCompat? =
        if (context.getSystemService(Context.NOTIFICATION_SERVICE) is NotificationManager) {
            NotificationManagerCompat.from(context)
        } else null

    private fun posted(context: Context) =
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
            ?.activeNotifications
            ?.filter {
                it.id == ALERT_ID &&
                    (it.tag == null ||
                        it.tag == FALLBACK_TAG ||
                        it.tag.startsWith(TAG_PREFIX) ||
                        it.tag.startsWith(GROUP_TAG_PREFIX))
            }
            .orEmpty()

    fun clearPosted(context: Context) {
        consolidatedTracker.clearAll()
        notificationManagerCompatOrNull(context)?.let { manager ->
            posted(context).forEach { manager.cancel(it.tag, it.id) }
        }
        DeferredAlertScheduler.clearAllPostedForContext(context)
        clearFallbackAlert(context)
        clearIncomingCall(context)
        NotificationTaxonomy.clearGroupInviteNotifications(context)
    }

    fun clearFallbackAlert(context: Context) {
        notificationManagerCompatOrNull(context)?.cancel(FALLBACK_TAG, ALERT_ID)
    }

    fun postFallbackNewMessagesAlert(
        context: Context,
        account: String,
        kind: VipiPushKind? = null,
    ) {
        if (!allowed(context) || isUiActivelyVisible(context)) return
        if (
            !shouldAllowIncomingUnderSanctuary(
                context = context,
                peerId = null,
                protectedStorageAvailable = true,
            )
        ) {
            return
        }
        NotificationTaxonomy.ensureTypedChannels(context)
        val existing = runCatching { posted(context) }.getOrDefault(emptyList())
        if (existing.isNotEmpty()) return
        val channelId = NotificationTaxonomy.channelForKind(kind)
        val body = NotificationTaxonomy.fallbackCopyForKind(context, kind)
        val notification =
            buildMessageNotification(
                context = context,
                spec =
                    MessageNotificationSpec(
                        account = account,
                        body = body,
                        channelId = channelId,
                    ),
            )
        try {
            NotificationManagerCompat.from(context).notify(FALLBACK_TAG, ALERT_ID, notification)
        } catch (_: SecurityException) {
            return
        }
    }

    fun clearIncomingCall(context: Context, callId: String? = null, peer: UUID? = null) {
        synchronized(incomingCallLock) {
            if (
                !shouldClearIncomingCall(
                    activeIncomingCallId,
                    callId,
                    activeIncomingCallPeer,
                    peer,
                )
            ) {
                return
            }
            activeIncomingCallId = null
            activeIncomingCallPeer = null
            notificationManagerCompatOrNull(context)
                ?.cancel(INCOMING_CALL_TAG, INCOMING_CALL_ALERT_ID)
        }
    }

    internal fun buildIncomingCallNotification(
        context: Context,
        account: String,
        callId: String,
        callerName: String? = null,
        notificationPreviews: Boolean = false,
        protectedStorageAvailable: Boolean =
            runCatching { context.getSystemService(UserManager::class.java)?.isUserUnlocked }
                .getOrNull() ?: true,
        deviceLocked: Boolean =
            runCatching { context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked }
                .getOrNull() ?: false,
        callerPeer: UUID? = null,
    ): Notification {
        ensureIncomingCallChannel(context)
        val genericCaller = context.getString(R.string.notification_incoming_call_title)
        val showCaller =
            notificationPreviews &&
                protectedStorageAvailable &&
                !deviceLocked &&
                !callerName.isNullOrBlank()
        val displayCaller =
            if (showCaller) previewLine(callerName) ?: genericCaller else genericCaller

        val openIntent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_CALL)
                .setIdentifier(incomingCallIdentifier("open", callId))
                .putExtra("notification_account", account)
                .putExtra("notification_call_id", callId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val openPending =
            PendingIntent.getActivity(
                context,
                incomingCallRequestCode(1, callId),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val answerIntent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_ANSWER_CALL)
                .setIdentifier(incomingCallIdentifier("answer", callId))
                .putExtra("notification_account", account)
                .putExtra("notification_call_id", callId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val answerPending =
            PendingIntent.getActivity(
                context,
                incomingCallRequestCode(2, callId),
                answerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val declineIntent =
            Intent(context, IncomingCallActionReceiver::class.java)
                .setAction(ACTION_DECLINE_CALL)
                .setIdentifier(incomingCallIdentifier("decline", callId))
                .putExtra("notification_account", account)
                .putExtra("notification_call_id", callId)
                .apply {
                    if (callerPeer != null) {
                        putExtra("notification_call_peer", callerPeer.toString())
                    }
                }
        val declinePending =
            PendingIntent.getBroadcast(
                context,
                incomingCallRequestCode(3, callId),
                declineIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val callerPerson = Person.Builder().setName(displayCaller).setImportant(true).build()
        val publicPerson = Person.Builder().setName(genericCaller).setImportant(true).build()
        val publicVersion =
            NotificationCompat.Builder(context, INCOMING_CALL_CHANNEL)
                .setSmallIcon(R.drawable.vipi_notification)
                .setStyle(
                    NotificationCompat.CallStyle.forIncomingCall(
                        publicPerson,
                        declinePending,
                        answerPending,
                    )
                )
                .setContentIntent(openPending)
                .setOngoing(true)
                .setAutoCancel(false)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .build()

        return NotificationCompat.Builder(context, INCOMING_CALL_CHANNEL)
            .setSmallIcon(R.drawable.vipi_notification)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    callerPerson,
                    declinePending,
                    answerPending,
                )
            )
            .setContentIntent(openPending)
            .setFullScreenIntent(openPending, true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setTimeoutAfter(CallSignalPayload.MAX_OFFER_AGE_MS)
            .build()
    }

    fun notifyIncomingCall(
        context: Context,
        account: String,
        callId: String,
        callerName: String? = null,
        notificationPreviews: Boolean = false,
        callerPeer: UUID? = null,
    ) {
        if (!incomingCallAllowed(context) || isUiActivelyVisible(context)) return
        val notification =
            buildIncomingCallNotification(
                context = context,
                account = account,
                callId = callId,
                callerName = callerName,
                notificationPreviews = notificationPreviews,
                callerPeer = callerPeer,
            )
        synchronized(incomingCallLock) {
            try {
                NotificationManagerCompat.from(context)
                    .notify(INCOMING_CALL_TAG, INCOMING_CALL_ALERT_ID, notification)
                activeIncomingCallId = callId
                activeIncomingCallPeer = callerPeer
            } catch (_: SecurityException) {
                /* permission changed */
            }
        }
    }

    private const val OFFLINE_REPLY_PREFS = "vipi_push_offline_replies"
    private const val KEY_OFFLINE_REPLY_TAGS = "tags"
    private val offlineReplyLock = Any()

    internal fun recordOfflineQuickReply(context: Context, tag: String) {
        if (tag.isBlank()) return
        synchronized(offlineReplyLock) {
            runCatching {
                val prefs =
                    context.applicationContext.getSharedPreferences(
                        OFFLINE_REPLY_PREFS,
                        Context.MODE_PRIVATE,
                    )
                val updated =
                    HashSet(prefs.getStringSet(KEY_OFFLINE_REPLY_TAGS, emptySet()).orEmpty())
                if (updated.add(tag)) {
                    prefs.edit().putStringSet(KEY_OFFLINE_REPLY_TAGS, updated).apply()
                }
            }
        }
    }

    internal fun clearOfflineQuickReplyTag(
        context: Context,
        tag: String,
        cancelNotification: Boolean = false,
    ): Boolean {
        val removed =
            synchronized(offlineReplyLock) {
                runCatching {
                        val prefs =
                            context.applicationContext.getSharedPreferences(
                                OFFLINE_REPLY_PREFS,
                                Context.MODE_PRIVATE,
                            )
                        val current =
                            prefs.getStringSet(KEY_OFFLINE_REPLY_TAGS, emptySet()).orEmpty()
                        if (tag !in current) return@runCatching false
                        val updated = HashSet(current).apply { remove(tag) }
                        prefs.edit().putStringSet(KEY_OFFLINE_REPLY_TAGS, updated).apply()
                        true
                    }
                    .getOrDefault(false)
            }
        if (removed && cancelNotification) {
            runCatching { NotificationManagerCompat.from(context).cancel(tag, ALERT_ID) }
        }
        return removed
    }

    internal fun clearOfflineQuickReplyForPeer(context: Context, account: String, peer: UUID) {
        clearOfflineQuickReplyTag(context, tag(account, peer), cancelNotification = true)
    }

    internal fun clearAllOfflineQuickReplies(context: Context) {
        synchronized(offlineReplyLock) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(OFFLINE_REPLY_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_OFFLINE_REPLY_TAGS)
                    .apply()
            }
        }
    }

    fun clearPeer(context: Context, account: String, peer: UUID) {
        val notificationTag = tag(account, peer)
        consolidatedTracker.clearTag(notificationTag)
        clearOfflineQuickReplyTag(context, notificationTag, cancelNotification = false)
        notificationManagerCompatOrNull(context)?.cancel(notificationTag, ALERT_ID)
        DeferredAlertScheduler.clearPostedForConversation(
            context,
            accountUserId = account,
            conversationId = peer,
            isGroup = false,
        )
    }

    fun clearGroup(context: Context, account: String, groupId: UUID) {
        val notificationTag = groupTag(account, groupId)
        consolidatedTracker.clearTag(notificationTag)
        clearOfflineQuickReplyTag(context, notificationTag, cancelNotification = false)
        notificationManagerCompatOrNull(context)?.cancel(notificationTag, ALERT_ID)
        DeferredAlertScheduler.clearPostedForConversation(
            context,
            accountUserId = account,
            conversationId = groupId,
            isGroup = true,
        )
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
            if (!chat.notificationPreviews || isUiActivelyVisible(context)) return@withContext
            withTimeoutOrNull(1500) {
                awaitDirectNotificationImmersion(chat)
                awaitGroupNotificationImmersion(chat)
            }
        }
    }

    private suspend fun awaitDirectNotificationImmersion(chat: ChatSession) {
        for (thread in
            chat.threads
                .asSequence()
                .filter { it.unread > 0 && !chat.isDirectMuted(it.peer) }
                .take(4)) {
            if (chat.contacts[thread.peer] == null) continue
            val delivery =
                suspendRunCatching { chat.notificationDelivery(thread.peer, true) }.getOrNull()
                    ?: continue
            val original = delivery.originalForImmersion ?: continue
            if (!delivery.pending) continue
            awaitSingleTranslation(chat, ConversationRef.Direct(thread.peer), delivery.id, original)
        }
    }

    private suspend fun awaitGroupNotificationImmersion(chat: ChatSession) {
        val groupDeliveries = suspendRunCatching {
            chat.groupNotificationDeliveries(true)
        }
            .getOrDefault(emptyList())
        for (delivery in groupDeliveries.asSequence().filter { it.pending }.take(4)) {
            val original = delivery.originalForImmersion ?: continue
            awaitSingleTranslation(
                chat,
                ConversationRef.Group(delivery.groupId),
                delivery.messageId,
                original,
            )
        }
    }

    private suspend fun awaitSingleTranslation(
        chat: ChatSession,
        ref: ConversationRef,
        messageId: String,
        original: String,
    ) {
        val owner = chat.translationFor(ref) ?: return
        // The receive path has already queued this immutable message for chat. Observe
        // that work without starting another lesson or changing its vocabulary order.
        owner.retain(messageId, original)
        try {
            snapshotFlow { owner.state(messageId, original)?.phase }
                .first {
                    it == MessageTranslationPhase.READY || it == MessageTranslationPhase.FAILED
                }
        } finally {
            owner.release(messageId, original)
        }
    }

    internal suspend fun notifyAsync(context: Context, chat: ChatSession) {
        withContext(Dispatchers.IO) {
            allowedDenyReason(context)?.let { reason ->
                logPushInfo("notify_async_skip reason=$reason")
                return@withContext
            }
            val visible = withContext(Dispatchers.Main.immediate) { isUiActivelyVisible(context) }
            if (visible) {
                logPushInfo("notify_async_skip reason=ui_visible")
                return@withContext
            }
            val protectedStorageAvailable =
                context.getSystemService(UserManager::class.java).isUserUnlocked
            NotificationTaxonomy.ensureTypedChannels(context)
            val alerts = buildNotifications(context, chat, protectedStorageAvailable)
            postAlerts(context, chat, alerts)
            NotificationTaxonomy.postGroupInviteNotifications(
                context,
                chat,
                protectedStorageAvailable,
            )
        }
    }

    fun notify(context: Context, chat: ChatSession) {
        if (!allowed(context) || isUiActivelyVisible(context)) return
        val protectedStorageAvailable =
            context.getSystemService(UserManager::class.java).isUserUnlocked
        NotificationTaxonomy.ensureTypedChannels(context)
        val alerts = buildNotifications(context, chat, protectedStorageAvailable)
        postAlerts(context, chat, alerts)
        NotificationTaxonomy.postGroupInviteNotifications(context, chat, protectedStorageAvailable)
    }

    private fun postAlerts(context: Context, chat: ChatSession, alerts: List<Alert>) {
        val manager = NotificationManagerCompat.from(context)
        val current = alerts.map { it.tag }.toSet()
        posted(context).filter { it.tag !in current }.forEach { manager.cancel(it.tag, it.id) }
        // Empty deliveries describe the desired shade state but have already
        // been posted. A duplicate wake or a new peer/group must respect dismissal.
        var postedAlerts = 0
        var skippedAlreadyPosted = 0
        var directDeliveriesCount = 0
        var groupDeliveriesCount = 0
        try {
            for (alert in alerts) {
                if (alert.deliveries.isNotEmpty() || alert.groupDeliveries.isNotEmpty()) {
                    alert.tag?.let {
                        clearOfflineQuickReplyTag(context, it, cancelNotification = false)
                    }
                    val resolvedMessageId =
                        alert.messageId
                            ?: alert.deliveries.values.firstOrNull()
                            ?: alert.groupDeliveries.values.firstOrNull()
                    applyConsolidatedAlertFlags(
                        tracker = consolidatedTracker,
                        tag = alert.tag,
                        messageId = resolvedMessageId,
                        notification = alert.notification,
                    )
                    manager.notify(
                        alert.tag,
                        ConsolidatedVoiceNotificationPolicy.resolveConsolidatedNotificationId(
                            ALERT_ID
                        ),
                        alert.notification,
                    )
                    postedAlerts++
                    directDeliveriesCount += alert.deliveries.size
                    groupDeliveriesCount += alert.groupDeliveries.size
                    if (alert.deliveries.isNotEmpty()) chat.notificationPosted(alert.deliveries)
                    if (alert.groupDeliveries.isNotEmpty()) {
                        chat.groupNotificationPosted(alert.groupDeliveries)
                    }
                } else {
                    skippedAlreadyPosted++
                }
            }
            logPushInfo(
                "post_alerts alerts=${alerts.size} posted=$postedAlerts skipped_posted=$skippedAlreadyPosted direct_deliveries=$directDeliveriesCount group_deliveries=$groupDeliveriesCount"
            )
        } catch (_: SecurityException) {
            logPushWarn("post_alerts_skip reason=security_exception")
        }
    }

    internal fun shouldPostMessageRequestAlert(
        notificationPreviews: Boolean,
        protectedStorageAvailable: Boolean,
    ): Boolean = notificationPreviews && protectedStorageAvailable

    internal fun resolveAlertChannelAndSilence(
        route: CustomSoundRouteResult?,
        fallbackChannel: String = CHANNEL,
    ): Pair<String, Boolean> =
        when (route?.decision?.action) {
            CustomSoundPlaybackAction.PLAY_CUSTOM -> route.channelId to false
            CustomSoundPlaybackAction.SILENT -> fallbackChannel to true
            else -> fallbackChannel to false
        }

    internal fun applyConsolidatedAlertFlags(
        tracker: ConsolidatedNotificationTracker,
        tag: String?,
        messageId: String?,
        notification: Notification,
    ): Int {
        val isRepeat = tracker.recordPosted(tag, messageId)
        val updatedFlags = computeConsolidatedAlertFlags(notification.flags, isRepeat)
        notification.flags = updatedFlags
        return updatedFlags
    }

    internal fun computeConsolidatedAlertFlags(currentFlags: Int, isRepeat: Boolean): Int =
        if (isRepeat) currentFlags or Notification.FLAG_ONLY_ALERT_ONCE else currentFlags

    internal fun shouldAllowIncomingUnderSanctuarySnapshot(
        isActive: Boolean,
        expiresAtMs: Long?,
        vipIdsCsv: String?,
        peerId: String?,
        protectedStorageAvailable: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!protectedStorageAvailable) return true
        return co.fallsoft.vipi.core.SanctuaryGateContract.shouldAllowIncoming(
            isActive = isActive,
            expiresAtMs = expiresAtMs,
            vipPeerIds = co.fallsoft.vipi.core.SanctuaryGateContract.parseVipIdsCsv(vipIdsCsv),
            peerId = peerId,
            nowMs = nowMs,
        )
    }

    /**
     * Reads the shared `SanctuaryGateContract` SharedPreferences snapshot without importing
     * `alonetime` so the `notifications -> {transport, crypto}` architecture DAG stays strict.
     */
    internal fun shouldAllowIncomingUnderSanctuary(
        context: Context,
        peerId: String?,
        protectedStorageAvailable: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!protectedStorageAvailable) return true
        val prefs =
            try {
                context.applicationContext.getSharedPreferences(
                    co.fallsoft.vipi.core.SanctuaryGateContract.PREFS_NAME,
                    Context.MODE_PRIVATE,
                )
            } catch (_: Exception) {
                return true
            } ?: return true
        val active = prefs.getBoolean(co.fallsoft.vipi.core.SanctuaryGateContract.KEY_ACTIVE, false)
        val expiresAt =
            if (prefs.contains(co.fallsoft.vipi.core.SanctuaryGateContract.KEY_EXPIRES_AT_MS)) {
                prefs
                    .getLong(co.fallsoft.vipi.core.SanctuaryGateContract.KEY_EXPIRES_AT_MS, 0L)
                    .takeIf { it > 0L }
            } else null
        val vipRaw =
            prefs.getString(co.fallsoft.vipi.core.SanctuaryGateContract.KEY_VIP_IDS_CSV, "")
        return shouldAllowIncomingUnderSanctuarySnapshot(
            isActive = active,
            expiresAtMs = expiresAt,
            vipIdsCsv = vipRaw,
            peerId = peerId,
            protectedStorageAvailable = true,
            nowMs = nowMs,
        )
    }

    private data class MessageNotificationSpec(
        val account: String,
        val peer: UUID? = null,
        val groupId: UUID? = null,
        val title: String? = null,
        val body: String? = null,
        val groupKey: String? = null,
        val senderName: String? = null,
        val allowReply: Boolean = false,
        val allowShortcut: Boolean = true,
        val channelId: String = NotificationTaxonomy.CHANNEL_DM_MESSAGES,
        val silent: Boolean = false,
        val senderId: UUID? = null,
        val onlyAlertOnce: Boolean = false,
    )

    private fun buildMessageNotification(
        context: Context,
        spec: MessageNotificationSpec,
    ): Notification {
        val account = spec.account
        val peer = spec.peer
        val groupId = spec.groupId
        val title = spec.title
        val body = spec.body
        val groupKey = spec.groupKey
        val senderName = spec.senderName
        val allowReply = spec.allowReply
        val channelId = spec.channelId
        val silent = spec.silent
        val senderId = spec.senderId
        val identifier =
            when {
                peer != null -> tag(account, peer)
                groupId != null -> groupTag(account, groupId)
                else -> "vipi-inbox-" + UUID.nameUUIDFromBytes(account.toByteArray())
            }
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION)
                .setIdentifier(identifier)
                .putExtra("notification_account", account)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (peer != null) intent.putExtra("notification_peer", peer.toString())
        if (groupId != null) intent.putExtra("notification_group", groupId.toString())
        val pending =
            PendingIntent.getActivity(
                context,
                ALERT_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val builder =
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.vipi_notification)
                .setContentTitle(title ?: context.getString(R.string.app_brand_name))
                .setContentText(
                    body
                        ?: NotificationTaxonomy.fallbackCopyForKind(
                            context,
                            VipiPushKind.DM_MESSAGE,
                        )
                )
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setOnlyAlertOnce(spec.onlyAlertOnce)
                .setSilent(silent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        if (body != null && groupKey != null) {
            builder
                .setGroup(groupKey)
                .setPublicVersion(
                    buildMessageNotification(context, MessageNotificationSpec(account = account))
                )
            val meta =
                QuickReplyMeta(
                    account = account,
                    peer = peer,
                    groupId = groupId,
                    tag = groupKey,
                    title = title,
                    body = body,
                    senderName = senderName,
                    allowReply = allowReply,
                    allowShortcut = spec.allowShortcut,
                    senderId = senderId,
                )
            applyMessageStyleAndReply(context, builder, meta)
        }
        return builder.build()
    }

    private data class HiddenAlertsAccumulator(
        val peers: MutableList<UUID> = mutableListOf(),
        val groups: MutableList<UUID> = mutableListOf(),
        val directDeliveries: MutableMap<UUID, String> = mutableMapOf(),
        val groupDeliveries: MutableMap<UUID, String> = mutableMapOf(),
    )

    private fun collectDirectAlerts(
        context: Context,
        chat: ChatSession,
        protectedStorageAvailable: Boolean,
        alerts: MutableList<Alert>,
        hidden: HiddenAlertsAccumulator,
    ) {
        val unread =
            chat.threads.filter {
                it.unread > 0 &&
                    it.peer !in chat.blockedPeers &&
                    it.peer !in chat.peersNeedingRecovery &&
                    !chat.isDirectMuted(it.peer)
            }
        val nowMs = System.currentTimeMillis()
        for (thread in unread) {
            val peer = thread.peer
            if (
                !shouldAllowIncomingUnderSanctuary(
                    context,
                    peer.toString(),
                    protectedStorageAvailable,
                    nowMs,
                )
            ) {
                logPushInfo("direct_alert_suppressed reason=sanctuary")
                continue
            }
            val name =
                chat.contacts[peer]?.let { previewLine(it.displayName) ?: previewLine(it.username) }
            val receipt =
                runCatching { chat.notificationDelivery(peer, protectedStorageAvailable) }
                    .getOrNull() ?: continue
            val newDelivery = if (receipt.pending) mapOf(peer to receipt.id) else emptyMap()
            if (receipt.isMessageRequest) {
                appendMessageRequestAlert(
                    context = context,
                    chat = chat,
                    peer = peer,
                    newDelivery = newDelivery,
                    protectedStorageAvailable = protectedStorageAvailable,
                    alerts = alerts,
                    hidden = hidden,
                )
                continue
            }
            val body = if (name != null) receipt.preview else null
            if (body != null && name != null) {
                alerts +=
                    buildDirectMessageAlert(
                        context = context,
                        chat = chat,
                        peer = peer,
                        name = name,
                        body = body,
                        receipt = receipt,
                        newDelivery = newDelivery,
                        protectedStorageAvailable = protectedStorageAvailable,
                    )
            } else {
                hidden.peers += peer
                hidden.directDeliveries.putAll(newDelivery)
            }
        }
    }

    private fun appendMessageRequestAlert(
        context: Context,
        chat: ChatSession,
        peer: UUID,
        newDelivery: Map<UUID, String>,
        protectedStorageAvailable: Boolean,
        alerts: MutableList<Alert>,
        hidden: HiddenAlertsAccumulator,
    ) {
        if (!shouldPostMessageRequestAlert(chat.notificationPreviews, protectedStorageAvailable)) {
            hidden.peers += peer
            hidden.directDeliveries.putAll(newDelivery)
            return
        }
        val peerTag = tag(chat.userID, peer)
        val requestBody = context.getString(R.string.notification_new_message_request_body)
        alerts +=
            Alert(
                tag = peerTag,
                notification =
                    buildMessageNotification(
                        context = context,
                        spec =
                            MessageNotificationSpec(
                                account = chat.userID,
                                peer = peer,
                                title = null,
                                body = requestBody,
                                groupKey = peerTag,
                                channelId = NotificationTaxonomy.CHANNEL_MESSAGE_REQUESTS,
                            ),
                    ),
                deliveries = newDelivery,
            )
    }

    private fun buildDirectMessageAlert(
        context: Context,
        chat: ChatSession,
        peer: UUID,
        name: String,
        body: String,
        receipt: ChatSession.NotificationDelivery,
        newDelivery: Map<UUID, String>,
        protectedStorageAvailable: Boolean,
    ): Alert {
        val peerTag = tag(chat.userID, peer)
        val slot = if (receipt.isCallMe) CustomSoundSlot.CALL_ME else CustomSoundSlot.MESSAGE
        val route =
            if (receipt.pending) {
                CustomSoundSyncCoordinator.resolveDirectAlertRoute(
                    context = context,
                    chat = chat,
                    peer = peer,
                    slot = slot,
                    isMessageRequest = false,
                    displayLabel = name,
                )
            } else null
        val (resolvedChannel, isSilent) =
            resolveAlertChannelAndSilence(
                route,
                NotificationTaxonomy.dmChannelForMessage(
                    isReply = receipt.isReply,
                    messageId = receipt.id,
                ),
            )
        if (protectedStorageAvailable && !chat.isGuest) {
            NotificationAvatarIcons.persistAvatarBytes(
                context,
                peer.toString(),
                chat.avatar(peer)?.jpeg,
            )
        }
        val isInPlaceUpdate = consolidatedTracker.isSameMessageUpdate(peerTag, receipt.id)
        return Alert(
            tag = peerTag,
            notification =
                buildMessageNotification(
                    context = context,
                    spec =
                        MessageNotificationSpec(
                            account = chat.userID,
                            peer = peer,
                            title = name,
                            body = body,
                            groupKey = peerTag,
                            allowReply = protectedStorageAvailable,
                            allowShortcut = !chat.isGuest,
                            channelId = resolvedChannel,
                            silent = isSilent,
                            onlyAlertOnce = isInPlaceUpdate,
                        ),
                ),
            deliveries = newDelivery,
            messageId = receipt.id,
        )
    }

    private fun collectGroupAlerts(
        context: Context,
        chat: ChatSession,
        groupDeliveries: List<ChatSession.GroupNotificationDelivery>,
        alerts: MutableList<Alert>,
        hidden: HiddenAlertsAccumulator,
        protectedStorageAvailable: Boolean,
    ) {
        val nowMs = System.currentTimeMillis()
        for (delivery in groupDeliveries) {
            if (
                !shouldAllowIncomingUnderSanctuary(
                    context = context,
                    peerId = delivery.senderId?.toString(),
                    protectedStorageAvailable = protectedStorageAvailable,
                    nowMs = nowMs,
                )
            ) {
                logPushInfo("group_alert_suppressed reason=sanctuary")
                continue
            }
            val newGroupDelivery =
                if (delivery.pending) mapOf(delivery.groupId to delivery.messageId) else emptyMap()
            val formattedBody =
                delivery.preview?.let { preview ->
                    delivery.senderName?.let { "$it: $preview" } ?: preview
                }
            if (formattedBody != null) {
                val gTag = groupTag(chat.userID, delivery.groupId)
                val route =
                    if (delivery.pending) {
                        CustomSoundSyncCoordinator.resolveGroupAlertRoute(
                            context = context,
                            chat = chat,
                            groupId = delivery.groupId,
                            displayLabel = delivery.groupTitle,
                            isMuted = false,
                            senderId = delivery.senderId,
                        )
                    } else null
                val (resolvedChannel, isSilent) =
                    resolveAlertChannelAndSilence(
                        route,
                        NotificationTaxonomy.groupChannelForMessage(
                            isReply = delivery.isReply,
                            messageId = delivery.messageId,
                        ),
                    )
                if (protectedStorageAvailable && !chat.isGuest && delivery.senderId != null) {
                    NotificationAvatarIcons.persistAvatarBytes(
                        context,
                        delivery.senderId.toString(),
                        chat.avatar(delivery.senderId)?.jpeg,
                    )
                }
                val isInPlaceUpdate =
                    consolidatedTracker.isSameMessageUpdate(gTag, delivery.messageId)
                alerts +=
                    Alert(
                        tag = gTag,
                        notification =
                            buildMessageNotification(
                                context = context,
                                spec =
                                    MessageNotificationSpec(
                                        account = chat.userID,
                                        groupId = delivery.groupId,
                                        title = delivery.groupTitle,
                                        body = formattedBody,
                                        groupKey = gTag,
                                        senderName = delivery.senderName,
                                        allowReply = protectedStorageAvailable,
                                        allowShortcut = !chat.isGuest,
                                        channelId = resolvedChannel,
                                        silent = isSilent,
                                        senderId = delivery.senderId,
                                        onlyAlertOnce = isInPlaceUpdate,
                                    ),
                            ),
                        groupDeliveries = newGroupDelivery,
                        messageId = delivery.messageId,
                    )
            } else {
                hidden.groups += delivery.groupId
                hidden.groupDeliveries.putAll(newGroupDelivery)
            }
        }
    }

    internal fun buildNotifications(
        context: Context,
        chat: ChatSession,
        protectedStorageAvailable: Boolean,
    ): List<Alert> {
        if (!chat.ready || chat.needsReauthentication || chat.needsDeviceRecovery) {
            logPushInfo(
                "build_notifications_skip ready=${chat.ready} reauth=${chat.needsReauthentication} recovery=${chat.needsDeviceRecovery}"
            )
            return emptyList()
        }
        val groupDeliveries = runCatching {
            chat.groupNotificationDeliveries(protectedStorageAvailable)
        }
            .onFailure { error ->
                logPushWarn("group_deliveries_failed:${error.javaClass.simpleName}")
            }
            .getOrDefault(emptyList())
        val alerts = mutableListOf<Alert>()
        val hidden = HiddenAlertsAccumulator()
        collectDirectAlerts(context, chat, protectedStorageAvailable, alerts, hidden)
        val directAlertCount = alerts.size
        collectGroupAlerts(
            context,
            chat,
            groupDeliveries,
            alerts,
            hidden,
            protectedStorageAvailable,
        )
        logPushInfo(
            "build_notifications direct_alerts=$directAlertCount group_deliveries=${groupDeliveries.size} group_pending=${groupDeliveries.count { it.pending }} hidden_peers=${hidden.peers.size} hidden_groups=${hidden.groups.size}"
        )
        val totalHidden = hidden.peers.size + hidden.groups.size
        if (totalHidden > 0) {
            val singlePeer = if (totalHidden == 1) hidden.peers.singleOrNull() else null
            val singleGroup = if (totalHidden == 1) hidden.groups.singleOrNull() else null
            val hiddenKind =
                when {
                    singleGroup != null -> VipiPushKind.GROUP_MESSAGE
                    hidden.peers.isNotEmpty() && hidden.groups.isEmpty() -> VipiPushKind.DM_MESSAGE
                    hidden.groups.isNotEmpty() && hidden.peers.isEmpty() ->
                        VipiPushKind.GROUP_MESSAGE
                    else -> VipiPushKind.DM_MESSAGE
                }
            alerts +=
                Alert(
                    tag = null,
                    notification =
                        buildMessageNotification(
                            context = context,
                            spec =
                                MessageNotificationSpec(
                                    account = chat.userID,
                                    peer = singlePeer,
                                    groupId = singleGroup,
                                    body =
                                        NotificationTaxonomy.fallbackCopyForKind(
                                            context,
                                            hiddenKind,
                                        ),
                                    channelId = NotificationTaxonomy.channelForKind(hiddenKind),
                                ),
                        ),
                    deliveries = hidden.directDeliveries,
                    groupDeliveries = hidden.groupDeliveries,
                )
        }
        return alerts
    }

    private const val PUSH_REG_PREFS = "vipi_push_registration"
    private const val KEY_CONFIRMED_WATERMARK = "confirmed_user_device"
    private const val KEY_CONFIRMED_TOKEN_DIGEST = "confirmed_token_digest"
    private const val KEY_CONFIRMED_AT_MS = "confirmed_at_ms"
    internal const val PUSH_RECONFIRM_INTERVAL_MS = 24L * 60L * 60L * 1000L

    internal fun registrationFingerprint(userID: String, deviceId: UUID, token: String): String {
        val digest =
            MessageDigest.getInstance("SHA-256")
                .digest("$userID:$deviceId:$token".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    internal fun isPushRegistered(context: Context, userID: String, deviceId: UUID): Boolean =
        runCatching {
            context.applicationContext
                .getSharedPreferences(PUSH_REG_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_CONFIRMED_WATERMARK, null) == "$userID:$deviceId"
        }
        .getOrDefault(false)

    internal fun isPushRegistrationCurrent(
        context: Context,
        userID: String,
        deviceId: UUID,
        token: String,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = PUSH_RECONFIRM_INTERVAL_MS,
    ): Boolean = runCatching {
        if (token.isBlank()) return@runCatching false
        val prefs =
            context.applicationContext.getSharedPreferences(
                PUSH_REG_PREFS,
                Context.MODE_PRIVATE,
            )
        val savedDigest = prefs.getString(KEY_CONFIRMED_TOKEN_DIGEST, null)
        val confirmedAt = prefs.getLong(KEY_CONFIRMED_AT_MS, 0L)
        savedDigest == registrationFingerprint(userID, deviceId, token) &&
            confirmedAt > 0L &&
            nowMs >= confirmedAt &&
            (nowMs - confirmedAt) < maxAgeMs
    }
        .getOrDefault(false)

    internal fun markPushRegistered(
        context: Context,
        userID: String,
        deviceId: UUID,
        token: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PUSH_REG_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CONFIRMED_WATERMARK, "$userID:$deviceId")
                .apply {
                    if (!token.isNullOrBlank()) {
                        putString(
                            KEY_CONFIRMED_TOKEN_DIGEST,
                            registrationFingerprint(userID, deviceId, token),
                        )
                        putLong(KEY_CONFIRMED_AT_MS, nowMs)
                    } else {
                        remove(KEY_CONFIRMED_TOKEN_DIGEST)
                        remove(KEY_CONFIRMED_AT_MS)
                    }
                }
                .apply()
        }
    }

    private val lastServerPushRecoveryMonoMs = AtomicLong(0L)
    internal const val PUSH_RECOVERY_THROTTLE_MS = 60_000L

    internal fun resetPushRecoveryThrottleForTests() {
        lastServerPushRecoveryMonoMs.set(0L)
    }

    internal fun shouldTriggerPushRecovery(
        lastTriggeredMs: Long,
        nowMs: Long,
        throttleMs: Long = PUSH_RECOVERY_THROTTLE_MS,
    ): Boolean =
        lastTriggeredMs <= 0L || nowMs < lastTriggeredMs || (nowMs - lastTriggeredMs) >= throttleMs

    internal fun recoverRetiredRegistrationInternal(
        nowMs: Long,
        notificationsAllowed: Boolean,
        clearRegistered: () -> Unit,
        enqueueRegistration: () -> Unit,
    ): Boolean {
        clearRegistered()
        if (!notificationsAllowed) return false
        while (true) {
            val prev = lastServerPushRecoveryMonoMs.get()
            if (!shouldTriggerPushRecovery(prev, nowMs)) return false
            if (lastServerPushRecoveryMonoMs.compareAndSet(prev, nowMs)) {
                enqueueRegistration()
                return true
            }
        }
    }

    private fun isPushRegistrationAllowedSafely(context: Context): Boolean {
        val result = runCatching { isPushRegistrationAllowed(context) }
        return result.getOrDefault(false)
    }

    internal fun recoverRetiredRegistration(
        context: Context,
        nowMs: Long = SystemClock.elapsedRealtime(),
        notificationsAllowed: Boolean = isPushRegistrationAllowedSafely(context),
        clearRegistered: (Context) -> Unit = ::clearPushRegistered,
        enqueueRegistration: (Context) -> Unit = { ctx -> request(ctx, registration = true) },
    ): Boolean =
        recoverRetiredRegistrationInternal(
            nowMs = nowMs,
            notificationsAllowed = notificationsAllowed,
            clearRegistered = { clearRegistered(context) },
            enqueueRegistration = { enqueueRegistration(context) },
        )

    internal fun clearPushRegistered(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PUSH_REG_PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_CONFIRMED_WATERMARK)
                .remove(KEY_CONFIRMED_TOKEN_DIGEST)
                .remove(KEY_CONFIRMED_AT_MS)
                .apply()
        }
    }
}
