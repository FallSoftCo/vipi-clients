package co.fallsoft.vipi.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.UserManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.GuestSessionStore
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.resolveCallCancelUnknownSenders
import co.fallsoft.vipi.chat.runCallCancelFastPath
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.transport.BackgroundPushBudget
import co.fallsoft.vipi.transport.DeliverySessions
import com.google.firebase.messaging.FirebaseMessaging
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

internal fun isPushRegistrationAllowed(
    messagesAllowed: Boolean,
    incomingCallsAllowed: Boolean,
    isGuest: Boolean = false,
): Boolean = !isGuest && (messagesAllowed || incomingCallsAllowed)

internal fun isPushRegistrationAllowed(context: Context): Boolean =
    isPushRegistrationAllowed(
        messagesAllowed = PushDelivery.allowed(context),
        incomingCallsAllowed = PushDelivery.incomingCallAllowed(context),
        isGuest = GuestSessionStore.isPersistedGuestSession(PrivateRecords(context)),
    )

internal fun shouldRetryWhenSessionNotReady(
    userUnlocked: Boolean,
    cachedVaultLoadFailed: Boolean,
): Boolean = !userUnlocked || cachedVaultLoadFailed

internal fun isAccountActiveForPush(
    expectedUser: String,
    startedGeneration: UUID,
    currentGeneration: UUID,
    isCurrentAccount: (String) -> Boolean,
    hasPendingDeletion: () -> Boolean,
): Boolean =
    startedGeneration == currentGeneration &&
        isCurrentAccount(expectedUser) &&
        !hasPendingDeletion()

internal fun shouldPostInboxAlert(
    expectedUser: String,
    startedGeneration: UUID,
    currentGeneration: UUID,
    urgency: String?,
    notificationsAllowed: Boolean,
    isCurrentAccount: (String) -> Boolean,
    hasPendingDeletion: () -> Boolean,
): Boolean =
    urgency != "skdm_sync" &&
        notificationsAllowed &&
        isAccountActiveForPush(
            expectedUser = expectedUser,
            startedGeneration = startedGeneration,
            currentGeneration = currentGeneration,
            isCurrentAccount = isCurrentAccount,
            hasPendingDeletion = hasPendingDeletion,
        )

internal fun shouldPostFallbackAlert(
    synced: Boolean,
    runAttemptCount: Int,
    urgency: String?,
    expectedUser: String,
    startedGeneration: UUID,
    currentGeneration: UUID,
    notificationsAllowed: Boolean,
    isCurrentAccount: (String) -> Boolean,
    hasPendingDeletion: () -> Boolean,
): Boolean =
    !synced &&
        urgency !in setOf("call_cancel", "wake-v1", "deferred_wake") &&
        runAttemptCount == InboxWorker.FALLBACK_ALERT_ATTEMPT &&
        shouldPostInboxAlert(
            expectedUser = expectedUser,
            startedGeneration = startedGeneration,
            currentGeneration = currentGeneration,
            urgency = urgency,
            notificationsAllowed = notificationsAllowed,
            isCurrentAccount = isCurrentAccount,
            hasPendingDeletion = hasPendingDeletion,
        )

internal fun shouldRunPushRegistration(
    expectedUser: String,
    startedGeneration: UUID,
    currentGeneration: UUID,
    notificationsAllowed: Boolean,
    isCurrentAccount: (String) -> Boolean,
    hasPendingDeletion: () -> Boolean,
): Boolean =
    notificationsAllowed &&
        isAccountActiveForPush(
            expectedUser = expectedUser,
            startedGeneration = startedGeneration,
            currentGeneration = currentGeneration,
            isCurrentAccount = isCurrentAccount,
            hasPendingDeletion = hasPendingDeletion,
        )

internal suspend fun executeGuardedPushRegistration(
    expectedUser: String,
    startedGeneration: UUID,
    currentGeneration: () -> UUID,
    notificationsAllowed: () -> Boolean,
    isCurrentAccount: (String) -> Boolean,
    hasPendingDeletion: suspend () -> Boolean,
    acquireAndCheckReady: suspend () -> Boolean?,
    fetchToken: suspend () -> String,
    registerToken: suspend (String) -> Unit,
    release: suspend () -> Unit,
): Boolean {
    suspend fun stillEligible(): Boolean {
        val deletionPending = hasPendingDeletion()
        return shouldRunPushRegistration(
            expectedUser = expectedUser,
            startedGeneration = startedGeneration,
            currentGeneration = currentGeneration(),
            notificationsAllowed = notificationsAllowed(),
            isCurrentAccount = isCurrentAccount,
            hasPendingDeletion = { deletionPending },
        )
    }
    if (!stillEligible()) return true
    var acquired = false
    return try {
        val ready = acquireAndCheckReady()
        acquired = true
        when (ready) {
            null -> return false
            false -> return true
            true -> Unit
        }
        if (!stillEligible()) return true
        val token = fetchToken()
        if (!stillEligible()) return true
        registerToken(token)
        true
    } finally {
        if (acquired) {
            withContext(NonCancellable) { release() }
        }
    }
}

private fun logPushWarn(detail: String) {
    runCatching { Log.w("VipiPush", detail) }
}

private fun logPushInfo(detail: String) {
    runCatching { Log.i("VipiPush", detail) }
}

internal enum class DeletionLoadState {
    ABSENT,
    PENDING,
    UNAVAILABLE,
}

internal suspend fun loadDeletionState(loader: suspend () -> DeletionRecord?): DeletionLoadState =
    suspendRunCatching {
        loader()
    }
    .fold(
        onSuccess = { record ->
            if (record != null) DeletionLoadState.PENDING else DeletionLoadState.ABSENT
        },
        onFailure = { error ->
            logPushWarn("deletion_store_read_failed:${error.javaClass.simpleName}")
            DeletionLoadState.UNAVAILABLE
        },
    )

internal fun resolvePostSyncOutcome(
    syncOutcome: SyncInboxOutcome,
    postSyncDeletionState: DeletionLoadState,
): SyncInboxOutcome =
    when (postSyncDeletionState) {
        DeletionLoadState.UNAVAILABLE -> SyncInboxOutcome.RETRY
        DeletionLoadState.PENDING -> SyncInboxOutcome.COMPLETE
        DeletionLoadState.ABSENT -> syncOutcome
    }

private fun isDeviceUserUnlocked(context: Context): Boolean =
    runCatching { context.getSystemService(UserManager::class.java)?.isUserUnlocked }
        .onFailure { error ->
            logPushWarn("user_unlocked_check_failed:${error.javaClass.simpleName}")
        }
        .getOrNull() ?: true

private enum class BackgroundSyncOutcome {
    RAN,
    RETRY,
    NOT_READY_TERMINAL,
    STORAGE_FAULT,
}

internal enum class SyncInboxOutcome {
    COMPLETE,
    RETRY,
    STORAGE_FAULT,
}

internal fun shouldPostFallbackAlert(
    outcome: SyncInboxOutcome,
    runAttemptCount: Int,
    urgency: String?,
    expectedUser: String,
    startedGeneration: UUID,
    currentGeneration: UUID,
    notificationsAllowed: Boolean,
    isCurrentAccount: (String) -> Boolean,
    hasPendingDeletion: () -> Boolean,
): Boolean =
    outcome == SyncInboxOutcome.RETRY &&
        shouldPostFallbackAlert(
            synced = false,
            runAttemptCount = runAttemptCount,
            urgency = urgency,
            expectedUser = expectedUser,
            startedGeneration = startedGeneration,
            currentGeneration = currentGeneration,
            notificationsAllowed = notificationsAllowed,
            isCurrentAccount = isCurrentAccount,
            hasPendingDeletion = hasPendingDeletion,
        )

internal fun resolveInboxWorkerResult(
    outcome: SyncInboxOutcome,
    runAttemptCount: Int,
    maxTransientRetryAttempts: Int = InboxWorker.MAX_TRANSIENT_RETRY_ATTEMPTS,
): androidx.work.ListenableWorker.Result =
    when (outcome) {
        SyncInboxOutcome.COMPLETE -> androidx.work.ListenableWorker.Result.success()
        SyncInboxOutcome.STORAGE_FAULT -> androidx.work.ListenableWorker.Result.failure()
        SyncInboxOutcome.RETRY ->
            if (runAttemptCount < maxTransientRetryAttempts)
                androidx.work.ListenableWorker.Result.retry()
            else androidx.work.ListenableWorker.Result.failure()
    }

internal data class CallCancelPushRequest(
    val storageFaultCanRetry: () -> Boolean,
    val sessionReady: () -> Boolean,
    val userUnlocked: Boolean,
    val cachedVaultLoadFailed: Boolean,
    val drainCallSignals: suspend () -> Boolean,
    val loadDeletion: suspend () -> DeletionLoadState,
    val isAccountActive: () -> Boolean,
    val hasRingingCall: () -> Boolean,
    val clearIncomingCall: () -> Unit,
    val resolveUnknownSenders: suspend () -> Unit = {},
    val enqueueFollowUpSync: () -> Unit,
    val onHandled: () -> Unit,
)

internal suspend fun executeCallCancelPushSync(req: CallCancelPushRequest): SyncInboxOutcome {
    if (!req.storageFaultCanRetry()) {
        logPushInfo("call_cancel_skip reason=storage_fault")
        return SyncInboxOutcome.STORAGE_FAULT
    }
    if (!req.sessionReady()) {
        val retry = shouldRetryWhenSessionNotReady(req.userUnlocked, req.cachedVaultLoadFailed)
        logPushInfo("call_cancel_skip reason=${if (retry) "not_ready_retry" else "not_ready"}")
        return if (retry) SyncInboxOutcome.RETRY else SyncInboxOutcome.COMPLETE
    }
    if (!req.isAccountActive()) {
        logPushInfo("call_cancel_skip reason=account_inactive_pre_drain")
        return SyncInboxOutcome.COMPLETE
    }
    val drained = req.drainCallSignals()
    if (!req.storageFaultCanRetry()) {
        logPushInfo("call_cancel_skip reason=post_drain_storage_fault")
        return SyncInboxOutcome.STORAGE_FAULT
    }
    when (val deletionState = req.loadDeletion()) {
        DeletionLoadState.UNAVAILABLE -> {
            logPushInfo("call_cancel_skip reason=deletion_unavailable")
            return SyncInboxOutcome.RETRY
        }
        DeletionLoadState.PENDING -> {
            logPushInfo("call_cancel_skip reason=deletion_pending")
            return SyncInboxOutcome.COMPLETE
        }
        DeletionLoadState.ABSENT -> Unit
    }
    if (!req.isAccountActive()) {
        logPushInfo("call_cancel_skip reason=account_inactive")
        return SyncInboxOutcome.COMPLETE
    }
    val cleared = !req.hasRingingCall()
    if (cleared) req.clearIncomingCall()
    req.resolveUnknownSenders()
    if (drained) {
        req.enqueueFollowUpSync()
        req.onHandled()
    }
    logPushInfo("call_cancel_fast_path drained=$drained cleared=$cleared follow_up=$drained")
    return if (drained) SyncInboxOutcome.COMPLETE else SyncInboxOutcome.RETRY
}

private suspend fun executeCallCancelSessionSync(
    app: Context,
    active: ChatSession,
    auth: Authentication,
    user: String,
    startedGeneration: UUID,
    userUnlocked: Boolean,
    onCallCancelHandled: () -> Unit,
): SyncInboxOutcome {
    var pendingUnknownSenders = emptySet<UUID>()
    return executeCallCancelPushSync(
        CallCancelPushRequest(
            storageFaultCanRetry = { active.storageFaultLatch.canScheduleAutoRetry() },
            sessionReady = { active.ready },
            userUnlocked = userUnlocked,
            cachedVaultLoadFailed = active.cachedVaultLoadFailed,
            drainCallSignals = {
                val result =
                    withContext(Dispatchers.Main.immediate) { runCallCancelFastPath(active) }
                pendingUnknownSenders = result.unknownSenders
                result.drained
            },
            loadDeletion = { loadDeletionState { PrivateDeletionStore(app).load() } },
            isAccountActive = {
                isAccountActiveForPush(
                    user,
                    startedGeneration,
                    auth.generation,
                    auth::isCurrentAccount,
                ) {
                    false
                }
            },
            hasRingingCall = VoiceCallController::hasRingingCall,
            clearIncomingCall = { PushDelivery.clearIncomingCall(app) },
            resolveUnknownSenders = {
                if (pendingUnknownSenders.isNotEmpty()) {
                    withContext(Dispatchers.Main.immediate) {
                        resolveCallCancelUnknownSenders(active, pendingUnknownSenders)
                    }
                }
            },
            enqueueFollowUpSync = {
                PushDelivery.request(app, immediateFallback = true, synchronous = true)
            },
            onHandled = onCallCancelHandled,
        )
    )
}

private suspend fun executePushSessionSync(
    app: Context,
    active: ChatSession,
    auth: Authentication,
    user: String,
    startedGeneration: UUID,
    userUnlocked: Boolean,
    urgency: String?,
    debugNotificationsAllowed: ((Context) -> Boolean)?,
    onCallCancelHandled: () -> Unit = {},
    onNotified: () -> Unit,
): SyncInboxOutcome {
    if (urgency == "call_cancel") {
        return executeCallCancelSessionSync(
            app,
            active,
            auth,
            user,
            startedGeneration,
            userUnlocked,
            onCallCancelHandled,
        )
    }
    // Push must never register a replacement phone or create a profile.
    var protocolVerified = true
    var deferredProtocolRefresh = false
    var previousGroupProtocol = 0
    val syncOutcome =
        withContext(Dispatchers.Main.immediate) {
            if (!active.storageFaultLatch.canScheduleAutoRetry()) {
                return@withContext BackgroundSyncOutcome.STORAGE_FAULT
            }
            if (!active.ready) {
                return@withContext if (
                    shouldRetryWhenSessionNotReady(
                        userUnlocked = userUnlocked,
                        cachedVaultLoadFailed = active.cachedVaultLoadFailed,
                    )
                ) {
                    BackgroundSyncOutcome.RETRY
                } else {
                    BackgroundSyncOutcome.NOT_READY_TERMINAL
                }
            }
            if (active.hasCachedGroupProtocolVersion) {
                deferredProtocolRefresh = true
                previousGroupProtocol = active.groups?.serverProtocolVersion ?: 0
            } else {
                protocolVerified = active.checkInboxProtocol()
            }
            active.synchronize(backgroundPush = true)
            active.reconcileDueDeferredReleases(postNotifications = false)
            active.syncDeferredAlertsFromVault()
            if (!active.storageFaultLatch.canScheduleAutoRetry()) {
                BackgroundSyncOutcome.STORAGE_FAULT
            } else {
                BackgroundSyncOutcome.RAN
            }
        }
    when (syncOutcome) {
        BackgroundSyncOutcome.STORAGE_FAULT -> return SyncInboxOutcome.STORAGE_FAULT
        BackgroundSyncOutcome.RETRY -> return SyncInboxOutcome.RETRY
        BackgroundSyncOutcome.NOT_READY_TERMINAL -> return SyncInboxOutcome.COMPLETE
        BackgroundSyncOutcome.RAN -> Unit
    }
    val notifyDeletionState =
        notifyIfEligible(
            app,
            active,
            auth,
            user,
            startedGeneration,
            urgency,
            debugNotificationsAllowed,
            onNotified,
        )
    if (notifyDeletionState == DeletionLoadState.UNAVAILABLE) return SyncInboxOutcome.RETRY
    if (notifyDeletionState == DeletionLoadState.PENDING) return SyncInboxOutcome.COMPLETE
    if (deferredProtocolRefresh) {
        val upgraded =
            withContext(Dispatchers.Main.immediate) {
                protocolVerified = active.checkInboxProtocol()
                val nextProtocol = active.groups?.serverProtocolVersion ?: 0
                nextProtocol > previousGroupProtocol
            }
        if (upgraded) {
            val faulted =
                withContext(Dispatchers.Main.immediate) {
                    active.synchronize(backgroundPush = true)
                    !active.storageFaultLatch.canScheduleAutoRetry()
                }
            if (faulted) return SyncInboxOutcome.STORAGE_FAULT
            val postUpgradeDeletionState =
                notifyIfEligible(
                    app,
                    active,
                    auth,
                    user,
                    startedGeneration,
                    urgency,
                    debugNotificationsAllowed,
                    onNotified,
                )
            if (postUpgradeDeletionState == DeletionLoadState.UNAVAILABLE) {
                return SyncInboxOutcome.RETRY
            }
            if (postUpgradeDeletionState == DeletionLoadState.PENDING) {
                return SyncInboxOutcome.COMPLETE
            }
        }
    }
    return withContext(Dispatchers.Main.immediate) {
        when {
            !active.storageFaultLatch.canScheduleAutoRetry() -> SyncInboxOutcome.STORAGE_FAULT
            protocolVerified && active.lastSyncComplete -> SyncInboxOutcome.COMPLETE
            else -> SyncInboxOutcome.RETRY
        }
    }
}

private suspend fun notifyIfEligible(
    app: Context,
    active: ChatSession,
    auth: Authentication,
    user: String,
    startedGeneration: UUID,
    urgency: String?,
    debugNotificationsAllowed: ((Context) -> Boolean)?,
    onNotified: () -> Unit,
): DeletionLoadState {
    suspend fun deletionState(): DeletionLoadState = loadDeletionState {
        PrivateDeletionStore(app).load()
    }
    val allowedForUrgency: () -> Boolean = {
        debugNotificationsAllowed?.invoke(app)
            ?: if (urgency == "call") PushDelivery.incomingCallAllowed(app)
            else PushDelivery.allowed(app)
    }
    val initialDeletionState = deletionState()
    val urgencyTag = urgency ?: "normal"
    if (initialDeletionState != DeletionLoadState.ABSENT) {
        logPushInfo(
            "notify_skip urgency=$urgencyTag reason=deletion_${initialDeletionState.name.lowercase()}"
        )
        return initialDeletionState
    }
    if (
        !isAccountActiveForPush(
            expectedUser = user,
            startedGeneration = startedGeneration,
            currentGeneration = auth.generation,
            isCurrentAccount = auth::isCurrentAccount,
            hasPendingDeletion = { false },
        )
    ) {
        logPushInfo("notify_skip urgency=$urgencyTag reason=account_inactive")
        return DeletionLoadState.ABSENT
    }
    if (urgency == "skdm_sync") {
        logPushInfo("notify_skip urgency=skdm_sync reason=skdm_sync_only")
        return DeletionLoadState.ABSENT
    }
    if (urgency == "call_cancel" && !VoiceCallController.hasRingingCall()) {
        logPushInfo("call_cancel_clear_incoming")
        PushDelivery.clearIncomingCall(app)
    }
    val allowedNow = allowedForUrgency()
    if (
        !shouldPostInboxAlert(
            expectedUser = user,
            startedGeneration = startedGeneration,
            currentGeneration = auth.generation,
            urgency = urgency,
            notificationsAllowed = allowedNow,
            isCurrentAccount = auth::isCurrentAccount,
            hasPendingDeletion = { false },
        )
    ) {
        val reason =
            when {
                !allowedNow && debugNotificationsAllowed != null -> "debug_disallowed"
                !allowedNow -> PushDelivery.allowedDenyReason(app) ?: "disallowed"
                else -> "alert_ineligible"
            }
        logPushInfo("notify_skip urgency=$urgencyTag reason=$reason")
        return DeletionLoadState.ABSENT
    }
    if (!VipiMessagingService.isUrgentPush(urgency)) {
        PushDelivery.awaitNotificationImmersion(app, active)
    }
    val postImmersionDeletionState = deletionState()
    if (postImmersionDeletionState != DeletionLoadState.ABSENT) {
        logPushInfo(
            "notify_skip urgency=$urgencyTag reason=post_immersion_deletion_${postImmersionDeletionState.name.lowercase()}"
        )
        return postImmersionDeletionState
    }
    if (
        shouldPostInboxAlert(
            expectedUser = user,
            startedGeneration = startedGeneration,
            currentGeneration = auth.generation,
            urgency = urgency,
            notificationsAllowed = allowedForUrgency(),
            isCurrentAccount = auth::isCurrentAccount,
            hasPendingDeletion = { false },
        )
    ) {
        logPushInfo("notify_dispatch urgency=$urgencyTag")
        PushDelivery.notifyAsync(app, active)
        onNotified()
    } else {
        logPushInfo("notify_skip urgency=$urgencyTag reason=post_immersion_ineligible")
    }
    return DeletionLoadState.ABSENT
}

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
    preloadedGeneration: UUID? = null,
    debugTransport: co.fallsoft.vipi.transport.ChatTransport? = null,
    debugForceFirebaseConfigured: Boolean = false,
    debugNotificationsAllowed: ((Context) -> Boolean)? = null,
    urgency: String? = null,
    allowWithoutFirebase: Boolean = false,
): Boolean =
    syncInboxAndNotifyOutcome(
        context = context,
        timeoutMs = timeoutMs,
        preloadedAuth = preloadedAuth,
        preloadedUser = preloadedUser,
        preloadedGeneration = preloadedGeneration,
        debugTransport = debugTransport,
        debugForceFirebaseConfigured = debugForceFirebaseConfigured,
        debugNotificationsAllowed = debugNotificationsAllowed,
        urgency = urgency,
        allowWithoutFirebase = allowWithoutFirebase,
    ) == SyncInboxOutcome.COMPLETE

private const val INCOMING_CALL_WARMUP_LEASE_TIMEOUT_MS = 5_000L

private fun budgetContextForTimeout(timeoutMs: Long): kotlin.coroutines.CoroutineContext =
    if (timeoutMs <= VipiMessagingService.FAST_PATH_TIMEOUT_MS) {
        BackgroundPushBudget.forFastPath(timeoutMs)
    } else {
        kotlin.coroutines.EmptyCoroutineContext
    }

private fun effectiveUrgencyForPush(
    firebaseConfigured: Boolean,
    allowWithoutFirebase: Boolean,
    urgency: String?,
): String? = if (!firebaseConfigured && allowWithoutFirebase) "skdm_sync" else urgency

private suspend fun finishPushSessionLease(
    app: Context,
    leased: ChatSession?,
    notified: Boolean,
    storageFault: Boolean,
    auth: Authentication,
    user: String,
    startedGeneration: UUID,
    effectiveUrgency: String?,
    debugNotificationsAllowed: ((Context) -> Boolean)?,
) {
    if (leased == null) return
    if (!notified && !storageFault) {
        postPendingNotificationsBestEffort(
            app,
            leased,
            auth,
            user,
            startedGeneration,
            effectiveUrgency,
            debugNotificationsAllowed,
        )
    }
    withContext(NonCancellable + Dispatchers.Main.immediate) { DeliverySessions.release(leased) }
}

internal suspend fun syncInboxAndNotifyOutcome(
    context: Context,
    timeoutMs: Long,
    preloadedAuth: Authentication? = null,
    preloadedUser: String? = null,
    preloadedGeneration: UUID? = null,
    debugTransport: co.fallsoft.vipi.transport.ChatTransport? = null,
    debugForceFirebaseConfigured: Boolean = false,
    debugNotificationsAllowed: ((Context) -> Boolean)? = null,
    urgency: String? = null,
    allowWithoutFirebase: Boolean = false,
): SyncInboxOutcome =
    withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val firebaseConfigured =
            BuildConfig.FIREBASE_CONFIGURED || (BuildConfig.DEBUG && debugForceFirebaseConfigured)
        if (!firebaseConfigured && !allowWithoutFirebase)
            return@withContext SyncInboxOutcome.COMPLETE
        val effectiveUrgency =
            effectiveUrgencyForPush(firebaseConfigured, allowWithoutFirebase, urgency)
        check(debugTransport == null || BuildConfig.DEBUG)
        check(debugNotificationsAllowed == null || BuildConfig.DEBUG)
        val userUnlocked = isDeviceUserUnlocked(app)
        if (preloadedUser == null && !userUnlocked) return@withContext SyncInboxOutcome.RETRY
        val auth = preloadedAuth ?: Authentication(app)
        val user = preloadedUser ?: auth.userID ?: return@withContext SyncInboxOutcome.COMPLETE
        val startedGeneration = preloadedGeneration ?: auth.generation
        if (
            preloadedAuth == null &&
                suspendRunCatching { PrivateDeletionStore(app).load() }
                    .getOrElse {
                        return@withContext SyncInboxOutcome.RETRY
                    } != null
        )
            return@withContext SyncInboxOutcome.COMPLETE
        var chat: ChatSession? = null
        var notified = false
        var skipBestEffortNotify = false
        var storageFault = false
        val budgetContext = budgetContextForTimeout(timeoutMs)
        var syncFinished = false
        try {
            val outcome =
                runTimedPushSync(timeoutMs, budgetContext) {
                    val active =
                        withContext(Dispatchers.Main.immediate) {
                            DeliverySessions.acquire(app, auth, user, transport = debugTransport)
                                .also { chat = it }
                        }
                    executePushSessionSync(
                            app,
                            active,
                            auth,
                            user,
                            startedGeneration,
                            userUnlocked,
                            effectiveUrgency,
                            debugNotificationsAllowed,
                            onCallCancelHandled = { skipBestEffortNotify = true },
                        ) {
                            notified = true
                        }
                        .also { result ->
                            if (result == SyncInboxOutcome.STORAGE_FAULT) storageFault = true
                            syncFinished = true
                        }
                }
            if (syncFinished && !storageFault) {
                // Keep the transient FCM ChatSession lease alive through TURN credential fetch +
                // RINGING send AFTER executePushSessionSync's withTimeout so <5s left never flips
                // COMPLETE -> RETRY; finally unconditionally releases the lease.
                chat?.let { active ->
                    VoiceCallController.awaitIncomingWarmupIfInitialized(
                        active,
                        INCOMING_CALL_WARMUP_LEASE_TIMEOUT_MS,
                    )
                }
            }
            outcome
        } finally {
            finishPushSessionLease(
                app = app,
                leased = chat,
                notified = notified || skipBestEffortNotify,
                storageFault = storageFault,
                auth = auth,
                user = user,
                startedGeneration = startedGeneration,
                effectiveUrgency = effectiveUrgency,
                debugNotificationsAllowed = debugNotificationsAllowed,
            )
        }
    }

private suspend fun runTimedPushSync(
    timeoutMs: Long,
    budgetContext: kotlin.coroutines.CoroutineContext,
    block: suspend () -> SyncInboxOutcome,
): SyncInboxOutcome =
    try {
        withTimeout(timeoutMs) { withContext(budgetContext) { block() } }
    } catch (cancelled: CancellationException) {
        if (cancelled is TimeoutCancellationException) {
            Log.w("VipiPush", "syncInboxAndNotify timed out after ${timeoutMs}ms")
            SyncInboxOutcome.RETRY
        } else throw cancelled
    } catch (failure: Exception) {
        Log.w("VipiPush", "syncInboxAndNotify failed: ${failure.javaClass.simpleName}")
        SyncInboxOutcome.RETRY
    }

private suspend fun postPendingNotificationsBestEffort(
    app: Context,
    leased: ChatSession,
    auth: Authentication,
    user: String,
    startedGeneration: UUID,
    urgency: String?,
    debugNotificationsAllowed: ((Context) -> Boolean)?,
) {
    withContext(NonCancellable) {
        withTimeoutOrNull(1_500L) {
            val sessionUsable =
                withContext(Dispatchers.Main.immediate) { leased.ready && !leased.isSessionClosed }
            if (!sessionUsable) return@withTimeoutOrNull
            val deletionState = loadDeletionState { PrivateDeletionStore(app).load() }
            if (deletionState != DeletionLoadState.ABSENT) return@withTimeoutOrNull
            if (
                !isAccountActiveForPush(
                    expectedUser = user,
                    startedGeneration = startedGeneration,
                    currentGeneration = auth.generation,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            ) {
                return@withTimeoutOrNull
            }
            if (urgency == "skdm_sync") return@withTimeoutOrNull
            if (urgency == "call_cancel" && !VoiceCallController.hasRingingCall()) {
                PushDelivery.clearIncomingCall(app)
            }
            val allowed =
                debugNotificationsAllowed?.invoke(app)
                    ?: if (urgency == "call") PushDelivery.incomingCallAllowed(app)
                    else PushDelivery.allowed(app)
            if (
                shouldPostInboxAlert(
                    expectedUser = user,
                    startedGeneration = startedGeneration,
                    currentGeneration = auth.generation,
                    urgency = urgency,
                    notificationsAllowed = allowed,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            ) {
                suspendRunCatching { PushDelivery.notifyAsync(app, leased) }
                    .onFailure { error ->
                        logPushWarn("best_effort_notify_failed:${error.javaClass.simpleName}")
                    }
            }
        }
    }
}

internal data class InboxWorkerDependencies(
    val forceFirebaseConfigured: Boolean = false,
    val authFactory: (Context) -> Authentication = DEFAULT_AUTH_FACTORY,
    val deletionLoader: suspend (Context) -> DeletionRecord? = DEFAULT_DELETION_LOADER,
    val notificationsAllowedOverride: ((Context) -> Boolean)? = null,
    val syncExecutor: (suspend (Context, Long, Authentication, String) -> Boolean)? = null,
    val registerExecutor: (suspend (Context, Authentication, String) -> Unit)? = null,
) {
    internal val hasTestOverrides: Boolean
        get() =
            forceFirebaseConfigured ||
                authFactory !== DEFAULT_AUTH_FACTORY ||
                deletionLoader !== DEFAULT_DELETION_LOADER ||
                notificationsAllowedOverride != null ||
                syncExecutor != null ||
                registerExecutor != null

    companion object {
        internal val DEFAULT_AUTH_FACTORY: (Context) -> Authentication = ::Authentication
        internal val DEFAULT_DELETION_LOADER: suspend (Context) -> DeletionRecord? = { ctx ->
            PrivateDeletionStore(ctx).load()
        }
    }
}

/**
 * Durable WorkManager worker that drains encrypted inbox deliveries or refreshes FCM registration.
 * Acquires the account's shared DeliverySessions handle and never initiates device recovery.
 */
class InboxWorker
internal constructor(
    context: Context,
    parameters: WorkerParameters,
    private val dependencies: InboxWorkerDependencies,
) : CoroutineWorker(context, parameters) {
    constructor(
        context: Context,
        parameters: WorkerParameters,
    ) : this(context, parameters, InboxWorkerDependencies())

    init {
        check(BuildConfig.DEBUG || !dependencies.hasTestOverrides)
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        createForegroundInfo(applicationContext)

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val isOutboxRetry = inputData.getBoolean(PushDelivery.EXTRA_OUTBOX_RETRY, false)
            val firebaseConfigured =
                BuildConfig.FIREBASE_CONFIGURED ||
                    (BuildConfig.DEBUG && dependencies.forceFirebaseConfigured)
            if (!firebaseConfigured && !isOutboxRetry) return@withContext Result.success()
            val auth = dependencies.authFactory(applicationContext)
            val userUnlocked = isDeviceUserUnlocked(applicationContext)
            val user =
                auth.userID
                    ?: return@withContext if (!userUnlocked) retryOrFail() else Result.success()
            val startedGeneration = auth.generation
            val loadDeletion: suspend () -> DeletionLoadState = {
                loadDeletionState { dependencies.deletionLoader(applicationContext) }
            }
            when (loadDeletion()) {
                DeletionLoadState.PENDING -> return@withContext Result.success()
                DeletionLoadState.UNAVAILABLE -> return@withContext retryOrFail()
                DeletionLoadState.ABSENT -> Unit
            }
            val notificationsAllowed: () -> Boolean = {
                dependencies.notificationsAllowedOverride?.invoke(applicationContext)
                    ?: PushDelivery.allowed(applicationContext)
            }
            val registrationAllowed: () -> Boolean = {
                dependencies.notificationsAllowedOverride?.invoke(applicationContext)
                    ?: isPushRegistrationAllowed(applicationContext)
            }
            if (!inputData.getBoolean("registration", false)) {
                val urgency = inputData.getString("urgency")
                val syncOverride = dependencies.syncExecutor
                val outcome =
                    if (syncOverride != null) {
                        if (syncOverride(applicationContext, 90_000L, auth, user))
                            SyncInboxOutcome.COMPLETE
                        else SyncInboxOutcome.RETRY
                    } else {
                        syncInboxAndNotifyOutcome(
                            applicationContext,
                            timeoutMs = 90_000,
                            preloadedAuth = auth,
                            preloadedUser = user,
                            preloadedGeneration = startedGeneration,
                            debugNotificationsAllowed = dependencies.notificationsAllowedOverride,
                            urgency = urgency,
                            allowWithoutFirebase = isOutboxRetry,
                        )
                    }
                val postSyncDeletionState = loadDeletion()
                val effectiveOutcome = resolvePostSyncOutcome(outcome, postSyncDeletionState)
                var cachedAllowed: Boolean? = null
                val getAllowedNow: () -> Boolean = {
                    cachedAllowed ?: notificationsAllowed().also { cachedAllowed = it }
                }
                maybePostFallbackAlert(
                    firebaseConfigured = firebaseConfigured,
                    postSyncDeletionState = postSyncDeletionState,
                    effectiveOutcome = effectiveOutcome,
                    urgency = urgency,
                    user = user,
                    startedGeneration = startedGeneration,
                    auth = auth,
                    notificationsAllowed = getAllowedNow,
                )
                maybeRecordAgedBatteryRecovery(
                    applicationContext,
                    hasTestConfig = dependencies.hasTestOverrides,
                    outcome = effectiveOutcome,
                    runAttemptCount = runAttemptCount,
                    isOutboxRetry = isOutboxRetry,
                    enqueuedAtMs = inputData.getLong(PushDelivery.EXTRA_ENQUEUED_AT_MS, 0L),
                    notificationsAllowed = getAllowedNow,
                )
                return@withContext resolveInboxWorkerResult(effectiveOutcome, runAttemptCount)
            }
            runRegistrationWork(
                auth = auth,
                user = user,
                startedGeneration = startedGeneration,
                userUnlocked = userUnlocked,
                notificationsAllowed = registrationAllowed,
                loadDeletion = loadDeletion,
            )
        }

    private fun maybePostFallbackAlert(
        firebaseConfigured: Boolean,
        postSyncDeletionState: DeletionLoadState,
        effectiveOutcome: SyncInboxOutcome,
        urgency: String?,
        user: String,
        startedGeneration: UUID,
        auth: Authentication,
        notificationsAllowed: () -> Boolean,
    ) {
        if (
            !firebaseConfigured ||
                postSyncDeletionState != DeletionLoadState.ABSENT ||
                effectiveOutcome != SyncInboxOutcome.RETRY ||
                runAttemptCount != FALLBACK_ALERT_ATTEMPT ||
                urgency == "call_cancel" ||
                urgency == "skdm_sync"
        ) {
            return
        }
        if (
            shouldPostFallbackAlert(
                outcome = effectiveOutcome,
                runAttemptCount = runAttemptCount,
                urgency = urgency,
                expectedUser = user,
                startedGeneration = startedGeneration,
                currentGeneration = auth.generation,
                notificationsAllowed = notificationsAllowed(),
                isCurrentAccount = auth::isCurrentAccount,
                hasPendingDeletion = { false },
            )
        ) {
            PushDelivery.postFallbackNewMessagesAlert(applicationContext, user)
        }
    }

    private fun maybeRecordAgedBatteryRecovery(
        context: Context,
        hasTestConfig: Boolean,
        outcome: SyncInboxOutcome,
        runAttemptCount: Int,
        isOutboxRetry: Boolean,
        enqueuedAtMs: Long,
        notificationsAllowed: () -> Boolean,
    ) {
        if (hasTestConfig || outcome != SyncInboxOutcome.COMPLETE || isOutboxRetry) return
        val allowedNow = notificationsAllowed()
        val nowMs = System.currentTimeMillis()
        val ignoringBattery = OemBatteryOptimization.isIgnoringBatteryOptimizations(context)
        if (
            OemBatteryOptimization.shouldRecordAgedBatteryRecovery(
                hasTestConfig = false,
                outcomeComplete = true,
                isOutboxRetry = false,
                notificationsAllowed = allowedNow,
                ignoringBatteryOptimizations = ignoringBattery,
                enqueuedAtMs = enqueuedAtMs,
                completedAtMs = nowMs,
                systemBackgroundRestricted =
                    OemBatteryOptimization.isSystemBackgroundRestricted(context),
                runAttemptCount = runAttemptCount,
            )
        ) {
            OemBatteryOptimization.recordAgedRecoveryIfEligible(
                context = context,
                nowMs = nowMs,
                notificationsAllowed = allowedNow,
                ignoringBatteryOptimizations = ignoringBattery,
            )
        }
    }

    private fun retryOrFail(): Result =
        if (runAttemptCount < MAX_TRANSIENT_RETRY_ATTEMPTS) Result.retry() else Result.failure()

    private suspend fun registerTokenIfStillActive(
        active: ChatSession?,
        auth: Authentication,
        user: String,
        startedGeneration: UUID,
        regAllowed: () -> Boolean,
        token: String,
        loadDeletion: suspend () -> DeletionLoadState,
        onDeletionUnavailable: () -> Unit,
    ) {
        val session = active ?: return
        val deletionState = loadDeletion()
        if (deletionState == DeletionLoadState.UNAVAILABLE) {
            onDeletionUnavailable()
            return
        }
        val deletionPending = deletionState == DeletionLoadState.PENDING
        withContext(Dispatchers.Main.immediate) {
            if (
                !session.isSessionClosed &&
                    session.userID == user &&
                    auth.generation == startedGeneration &&
                    auth.isCurrentAccount(user) &&
                    regAllowed() &&
                    !deletionPending
            ) {
                session.registerPush(token)
            }
        }
    }

    private suspend fun acquireSessionForRegistration(
        auth: Authentication,
        user: String,
        userUnlocked: Boolean,
        onAcquired: (ChatSession) -> Unit,
    ): Boolean? {
        val active =
            withContext(Dispatchers.Main.immediate) {
                DeliverySessions.acquire(applicationContext, auth, user).also(onAcquired)
            }
        val (ready, cachedVaultLoadFailed, profileReady) =
            withContext(Dispatchers.Main.immediate) {
                Triple(
                    active.ready,
                    active.cachedVaultLoadFailed,
                    !active.needsProfile && !active.needsIdentitySetup && active.profile != null,
                )
            }
        if (ready && profileReady) return true
        return if (shouldRetryWhenSessionNotReady(userUnlocked, cachedVaultLoadFailed)) null
        else false
    }

    private suspend fun runRegistrationWork(
        auth: Authentication,
        user: String,
        startedGeneration: UUID,
        userUnlocked: Boolean,
        notificationsAllowed: () -> Boolean,
        loadDeletion: suspend () -> DeletionLoadState,
    ): Result {
        val registerOverride = dependencies.registerExecutor
        val regAllowed: () -> Boolean = {
            if (registerOverride != null && dependencies.notificationsAllowedOverride == null) {
                true
            } else {
                notificationsAllowed()
            }
        }
        val initialDeletionState = loadDeletion()
        if (initialDeletionState == DeletionLoadState.UNAVAILABLE) return retryOrFail()
        if (
            !shouldRunPushRegistration(
                expectedUser = user,
                startedGeneration = startedGeneration,
                currentGeneration = auth.generation,
                notificationsAllowed = regAllowed(),
                isCurrentAccount = auth::isCurrentAccount,
                hasPendingDeletion = { initialDeletionState == DeletionLoadState.PENDING },
            )
        ) {
            return Result.success()
        }
        if (registerOverride != null) {
            return try {
                registerOverride(applicationContext, auth, user)
                Result.success()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                logPushWarn("push_registration_override_failed:${failure.javaClass.simpleName}")
                retryOrFail()
            }
        }
        var chat: ChatSession? = null
        var deletionUnavailable = false
        val checkDeletionPending: suspend () -> Boolean = {
            when (loadDeletion()) {
                DeletionLoadState.ABSENT -> false
                DeletionLoadState.PENDING -> true
                DeletionLoadState.UNAVAILABLE -> {
                    deletionUnavailable = true
                    true
                }
            }
        }
        return try {
            val completed =
                withTimeout(90_000) {
                    executeGuardedPushRegistration(
                        expectedUser = user,
                        startedGeneration = startedGeneration,
                        currentGeneration = { auth.generation },
                        notificationsAllowed = regAllowed,
                        isCurrentAccount = auth::isCurrentAccount,
                        hasPendingDeletion = checkDeletionPending,
                        acquireAndCheckReady = {
                            acquireSessionForRegistration(auth, user, userUnlocked) { chat = it }
                        },
                        fetchToken = {
                            val messaging = FirebaseMessaging.getInstance()
                            messaging.isAutoInitEnabled = true
                            messaging.token.await()
                        },
                        registerToken = { token ->
                            registerTokenIfStillActive(
                                active = chat,
                                auth = auth,
                                user = user,
                                startedGeneration = startedGeneration,
                                regAllowed = regAllowed,
                                token = token,
                                loadDeletion = loadDeletion,
                                onDeletionUnavailable = { deletionUnavailable = true },
                            )
                        },
                        release = {
                            chat?.let { leased ->
                                chat = null
                                withContext(NonCancellable + Dispatchers.Main.immediate) {
                                    DeliverySessions.release(leased)
                                }
                            }
                        },
                    )
                }
            if (deletionUnavailable || !completed) retryOrFail() else Result.success()
        } catch (cancelled: CancellationException) {
            if (cancelled is TimeoutCancellationException) retryOrFail() else throw cancelled
        } catch (failure: Exception) {
            logPushWarn("push_registration_failed:${failure.javaClass.simpleName}")
            retryOrFail()
        } finally {
            chat?.let { leased ->
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    DeliverySessions.release(leased)
                }
            }
        }
    }

    companion object {
        internal const val SYNC_CHANNEL_ID = "vipi_background_sync"
        internal const val SYNC_NOTIFICATION_ID = 6
        internal const val MAX_TRANSIENT_RETRY_ATTEMPTS = 24
        internal const val FALLBACK_ALERT_ATTEMPT = 2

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
                    .setContentText(context.getString(R.string.notification_new_dm_body))
                    .setSilent(true)
                    .setOnlyAlertOnce(true)
                    .setOngoing(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .build()
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ForegroundInfo(
                    SYNC_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE,
                )
            } else {
                ForegroundInfo(SYNC_NOTIFICATION_ID, notification)
            }
        }
    }
}
