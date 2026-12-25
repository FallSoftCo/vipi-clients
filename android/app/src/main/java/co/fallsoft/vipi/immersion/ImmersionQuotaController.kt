package co.fallsoft.vipi.immersion

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.quota.CheckoutSheetCandidate
import co.fallsoft.vipi.quota.DailyImmersionAggregate
import co.fallsoft.vipi.quota.EntitlementEvaluationContext
import co.fallsoft.vipi.quota.EntitlementResolution
import co.fallsoft.vipi.quota.FreeFeatureAccessDecision
import co.fallsoft.vipi.quota.ImmersionCountableSurface
import co.fallsoft.vipi.quota.ImmersionInteractionEvent
import co.fallsoft.vipi.quota.ImmersionQuotaCore
import co.fallsoft.vipi.quota.ImmersionQuotaPolicy
import co.fallsoft.vipi.quota.ImmersionTrendAdvisor
import co.fallsoft.vipi.quota.OfflineSignedJwsEntitlement
import co.fallsoft.vipi.quota.QuotaBacklogUnlockResult
import co.fallsoft.vipi.quota.QuotaClientPlatform
import co.fallsoft.vipi.quota.QuotaErasureResult
import co.fallsoft.vipi.quota.QuotaErasureTrigger
import co.fallsoft.vipi.quota.QuotaEvaluationDecision
import co.fallsoft.vipi.quota.QuotaEvaluationOutcome
import co.fallsoft.vipi.quota.QuotaEvaluationRequest
import co.fallsoft.vipi.quota.QuotaPersistentState
import co.fallsoft.vipi.quota.SubscriptionEntitlementTier
import co.fallsoft.vipi.quota.TrendPromptContext
import co.fallsoft.vipi.quota.TrendPromptDecision
import co.fallsoft.vipi.quota.TrendPromptResponse
import co.fallsoft.vipi.quota.VipiFreeFeature
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.ServerClock
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalImmersionQuotaController =
    staticCompositionLocalOf<ImmersionQuotaController?> { null }

/**
 * Account-scoped runtime coordinator for Phase 0 Rolling 24h Immersion Quota (`100/24h`), silent
 * hard pause at `101+`, `<30s` pre-fetched Play Billing one-sheet checkout, `72h` outage grace,
 * instant unlock + backlog drain, and calm local behavioral trend advisor
 * (`ImmersionTrendAdvisor`).
 *
 * Threading: shared state transitions synchronize briefly under [lock] and publish Compose snapshot
 * fields on [mainDispatcher]. Encrypted [VaultStore] writes never run inside Compose composition.
 */
internal class ImmersionQuotaController(
    private val context: Context? = null,
    private val deviceClockMs: () -> Long = System::currentTimeMillis,
    private val serverClockMs: () -> Long? = { ServerClock.shared.anchoredServerNowMs() },
    private val monoClockMs: () -> Long = ::defaultMonoMs,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val gatewayFactory: ((CoroutineScope) -> PlayBillingGateway)? = null,
) : AutoCloseable {
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val drainListeners = CopyOnWriteArrayList<(List<String>) -> Unit>()

    @Volatile private var vault: VaultStore? = null
    @Volatile
    internal var boundAccountId: UUID? = null
        private set

    @Volatile private var billingClient: ImmersionBillingClient? = null
    @Volatile private var closed = false
    @Volatile private var isGuestAccount = false
    @Volatile private var isBackendReachable = true
    @Volatile private var hasRecentErrorOrFailure = false
    @Volatile private var checkoutOpenedFromPauseWave = false
    @Volatile
    internal var lastPersistenceError: String? = null
        private set

    private var persistentState = QuotaPersistentState()
    private var entitlementCache = CachedEntitlementState()
    private var dailySurfaceMaskDay: Long = -1L
    private val dailySurfacesUsed = mutableSetOf<ImmersionCountableSurface>()

    var checkoutSheetVisible by mutableStateOf(false)
        private set

    var checkoutBusy by mutableStateOf(false)
        private set

    var checkoutPurchasePending by mutableStateOf(false)
        private set

    var checkoutStatusRes by mutableStateOf<Int?>(null)
        private set

    var prefetchedOffer by mutableStateOf<AnnualOfferQuote?>(null)
        private set

    var hasUnlimitedImmersion by mutableStateOf(false)
        private set

    var entitlementTier by mutableStateOf(SubscriptionEntitlementTier.FREE)
        private set

    var pausedItemIds by mutableStateOf<Set<String>>(emptySet())
        private set

    var checkoutDismissedInPauseWave by mutableStateOf(false)
        private set

    var calmTrendPromptVisible by mutableStateOf(false)
        private set

    var quotaRevision by mutableIntStateOf(0)
        private set

    init {
        ImmersionQuotaStore.registerController(this)
    }

    fun addBacklogDrainListener(listener: (List<String>) -> Unit) {
        drainListeners.addIfAbsent(listener)
    }

    fun removeBacklogDrainListener(listener: (List<String>) -> Unit) {
        drainListeners.remove(listener)
    }

    fun attachSession(
        vaultStore: VaultStore,
        accountId: UUID,
        api: ChatTransport?,
        isGuest: Boolean,
        customBillingClient: ImmersionBillingClient? = null,
    ) {
        val nowMs = deviceClockMs()
        val loadedState = ImmersionQuotaStore.loadPersistentState(vaultStore)
        val loadedCache = ImmersionQuotaStore.loadEntitlementCache(vaultStore, nowMs)
        val (normalizedRing, _) =
            ImmersionQuotaCore.normalizeRingBuffer(loadedState.ringState, nowMs, serverClockMs())
        val normalizedState = loadedState.copy(ringState = normalizedRing)

        val previousClient: ImmersionBillingClient?
        val createdClient: ImmersionBillingClient?
        synchronized(lock) {
            if (closed) return
            previousClient = billingClient
            vault = vaultStore
            boundAccountId = accountId
            isGuestAccount = isGuest
            persistentState = normalizedState
            entitlementCache = loadedCache
            hasRecentErrorOrFailure = false
            createdClient =
                customBillingClient
                    ?: api?.let { transport ->
                        val gw =
                            gatewayFactory?.invoke(scope)
                                ?: context?.let { RealPlayBillingGateway(it, scope, monoClockMs) }
                        gw?.let { ImmersionBillingClient(transport, accountId, it) }
                    }
            billingClient = createdClient
        }
        previousClient?.close()
        createdClient?.gateway?.setPurchasesListener { status, records ->
            scope.launch { handlePlayPurchasesUpdate(status, records) }
        }
        publishSnapshotAsync()
        if (!isGuest && createdClient != null) {
            scope.launch {
                prefetchOffer()
                refreshEntitlements()
                retryPendingPurchaseIfPresent()
            }
        }
    }

    /** Refreshes server entitlements and pre-fetches Play Billing offer in the background. */
    suspend fun refreshEntitlements(): EntitlementSyncResult? {
        val client = billingClient ?: return null
        if (closed || isGuestAccount) return null
        val result = client.fetchEntitlements()
        applyEntitlementSyncResult(result, visiblePausedItemIds = emptyList())
        return result
    }

    /** Pre-fetches the annual Play Billing offer so `<30s` checkout renders price on frame 1. */
    suspend fun prefetchOffer(): AnnualOfferQuote? {
        val client = billingClient ?: return null
        if (closed) return null
        val quote = client.gateway.prefetchAnnualOffer()
        if (!closed && quote != null) {
            withContext(mainDispatcher) { prefetchedOffer = quote }
        }
        return quote
    }

    /**
     * Checks whether a NEW countable item (chat message, group v2 message, photo OCR, or browser
     * page) may proceed to translation, or must enter `SILENT_PAUSE` / `OPEN_PREFETCHED_CHECKOUT`.
     *
     * Does NOT consume a quota slot on `ALLOW_AND_COUNT`; callers MUST invoke
     * [commitCountableImmersion] strictly after translation succeeds so failures/missing models
     * never consume slots.
     */
    fun preflightCountableImmersion(
        itemId: String,
        event: ImmersionInteractionEvent,
        isExplicitUserIntent: Boolean = false,
        bypassPauseWaveSuppression: Boolean = false,
        allowReopenPausedItem: Boolean = false,
    ): QuotaEvaluationDecision {
        val nowMs = deviceClockMs()
        val serverMs = serverClockMs()
        val (decision, shouldPersist, openSheet) =
            synchronized(lock) {
                val entCtx = buildEntitlementContextLocked()
                val (normalized, clock) =
                    ImmersionQuotaCore.normalizeRingBuffer(
                        persistentState.ringState,
                        nowMs,
                        serverMs,
                    )
                val cleanId = ImmersionQuotaCore.sanitizeItemId(itemId)
                // Reopened rolling-24h slots must NEVER be silently burned in the background by
                // previously paused 101+ items; only explicit tap or unlimited unlock drains them.
                if (
                    !allowReopenPausedItem &&
                        !isExplicitUserIntent &&
                        cleanId != null &&
                        cleanId in normalized.pausedBacklogItemIds &&
                        !ImmersionQuotaCore.resolveEntitlement(entCtx, clock.effectiveNowMs)
                            .hasUnlimitedImmersion
                ) {
                    val used = normalized.entries.size
                    val rem =
                        (ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT - used).coerceAtLeast(0)
                    val pausedDecision =
                        QuotaEvaluationDecision(
                            outcome = QuotaEvaluationOutcome.SILENT_PAUSE,
                            reason = "paused_backlog_waits_for_explicit_intent",
                            chargedUnits = 0,
                            usedInWindow = used,
                            remainingFreeInWindow = rem,
                            nextSlotAvailableAtMs =
                                if (used >= ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT)
                                    normalized.entries
                                        .minOfOrNull { it.immersedAtMs }
                                        ?.plus(ImmersionQuotaPolicy.ROLLING_WINDOW_MS)
                                else null,
                            effectiveNowMs = clock.effectiveNowMs,
                            rollbackClamped = clock.rollbackClamped,
                            showVisibleMeter = ImmersionQuotaPolicy.SHOW_VISIBLE_METER,
                            shouldPresentCheckoutSheet = false,
                            showSubtlePausedGlyph = normalized.checkoutDismissedInPauseWave,
                            showFakeFailureOrMissingModelCopy = false,
                            keepReadableInSourceLanguage = true,
                            updatedState = normalized,
                        )
                    return@synchronized Triple(pausedDecision, false, false)
                }
                val evaluated =
                    ImmersionQuotaCore.evaluate(
                        normalized,
                        QuotaEvaluationRequest(
                            event = event,
                            itemId = itemId,
                            deviceNowMs = nowMs,
                            serverObservedMs = serverMs,
                            isExplicitUserIntent = isExplicitUserIntent,
                            bypassPauseWaveSuppression = bypassPauseWaveSuppression,
                            entitlement = entCtx,
                        ),
                    )
                val persist =
                    evaluated.outcome == QuotaEvaluationOutcome.SILENT_PAUSE ||
                        evaluated.outcome == QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT ||
                        evaluated.outcome == QuotaEvaluationOutcome.ALLOW_UNLIMITED_ENTITLED
                if (persist) {
                    persistentState = persistentState.copy(ringState = evaluated.updatedState)
                } else {
                    persistentState = persistentState.copy(ringState = normalized)
                }
                Triple(evaluated, persist, evaluated.shouldPresentCheckoutSheet)
            }
        if (shouldPersist) persistPersistentStateAsync()
        if (openSheet) {
            checkoutOpenedFromPauseWave = true
            publishCheckoutVisibility(visible = true, statusRes = null)
        } else if (shouldPersist) {
            publishSnapshotAsync()
        }
        return decision
    }

    /**
     * Atomically commits `+1` quota slot for a unique newly immersed item strictly AFTER local
     * translation succeeds, recording numeric-only local trend aggregates.
     */
    fun commitCountableImmersion(
        itemId: String,
        event: ImmersionInteractionEvent,
        isExplicitUserIntent: Boolean = false,
    ): QuotaEvaluationDecision {
        val nowMs = deviceClockMs()
        val serverMs = serverClockMs()
        val decision =
            synchronized(lock) {
                val evaluated =
                    ImmersionQuotaCore.evaluate(
                        persistentState.ringState,
                        QuotaEvaluationRequest(
                            event = event,
                            itemId = itemId,
                            deviceNowMs = nowMs,
                            serverObservedMs = serverMs,
                            isExplicitUserIntent = isExplicitUserIntent,
                            entitlement = buildEntitlementContextLocked(),
                        ),
                    )
                var nextState = persistentState.copy(ringState = evaluated.updatedState)
                if (
                    evaluated.chargedUnits > 0 ||
                        evaluated.outcome == QuotaEvaluationOutcome.ALLOW_UNLIMITED_ENTITLED
                ) {
                    hasRecentErrorOrFailure = false
                    val surface = event.countableSurface
                    if (surface != null && evaluated.chargedUnits > 0) {
                        nextState =
                            nextState.copy(
                                dailyAggregates =
                                    recordDailySignalLocked(
                                        nextState.dailyAggregates,
                                        evaluated.effectiveNowMs,
                                        immersedDelta = 1,
                                        ocrOrBrowserDelta =
                                            if (
                                                surface == ImmersionCountableSurface.PHOTO_OCR ||
                                                    surface ==
                                                        ImmersionCountableSurface.BROWSER_PAGE
                                            )
                                                1
                                            else 0,
                                        surface = surface,
                                    )
                            )
                    }
                }
                persistentState = nextState
                evaluated
            }
        persistPersistentStateAsync()
        publishSnapshotAsync()
        return decision
    }

    /**
     * Records strictly exempt (`0` quota charge) interactions: audio taps, hold-to-reveal, script
     * or shallow↔deep toggles, `LiveComposerLens` previews, Grammar `0×→2×`, history imports,
     * already-in-target messages, missing offline models, and translation failures.
     */
    fun recordExemptInteraction(
        event: ImmersionInteractionEvent,
        itemId: String? = null,
    ): QuotaEvaluationDecision {
        require(event.countableSurface == null) {
            "Use preflightCountableImmersion/commitCountableImmersion for countable events: $event"
        }
        val nowMs = deviceClockMs()
        val serverMs = serverClockMs()
        val (decision, shouldPersist) =
            synchronized(lock) {
                val evaluated =
                    ImmersionQuotaCore.evaluate(
                        persistentState.ringState,
                        QuotaEvaluationRequest(
                            event = event,
                            itemId = itemId,
                            deviceNowMs = nowMs,
                            serverObservedMs = serverMs,
                            entitlement = buildEntitlementContextLocked(),
                        ),
                    )
                if (
                    event == ImmersionInteractionEvent.MISSING_OFFLINE_MODEL ||
                        event == ImmersionInteractionEvent.TRANSLATION_FAILURE
                ) {
                    hasRecentErrorOrFailure = true
                }
                val updatedAggs =
                    when (event) {
                        ImmersionInteractionEvent.AUDIO_PLAYBACK_TAP,
                        ImmersionInteractionEvent.PRONUNCIATION_TAP ->
                            recordDailySignalLocked(
                                persistentState.dailyAggregates,
                                evaluated.effectiveNowMs,
                                audioTapDelta = 1,
                            )
                        ImmersionInteractionEvent.HOLD_TO_REVEAL_NATIVE ->
                            recordDailySignalLocked(
                                persistentState.dailyAggregates,
                                evaluated.effectiveNowMs,
                                holdRevealDelta = 1,
                            )
                        ImmersionInteractionEvent.SCRIPT_ROMANIZATION_TOGGLE,
                        ImmersionInteractionEvent.SHALLOW_DEEP_TOGGLE_EXISTING ->
                            recordDailySignalLocked(
                                persistentState.dailyAggregates,
                                evaluated.effectiveNowMs,
                                scriptOrDepthDelta = 1,
                            )
                        else -> null
                    }
                if (updatedAggs != null) {
                    persistentState =
                        persistentState.copy(
                            ringState = evaluated.updatedState,
                            dailyAggregates = updatedAggs,
                        )
                    evaluated to true
                } else {
                    evaluated to false
                }
            }
        if (shouldPersist) persistPersistentStateAsync()
        return decision
    }

    /**
     * Handles an explicit user tap on a `101+` paused bubble, photo, or browser page.
     * - If a rolling-24h slot reopened, charges `+1` for ONLY that tapped item and notifies
     *   listeners to immerse it immediately.
     * - If still at `100/100` and checkout was not dismissed in this wave (or user tapped the
     *   explicit paused chip with [bypassPauseWaveSuppression]), opens `<30s` checkout sheet.
     */
    fun onExplicitIntentOnPaused(
        itemId: String,
        bypassPauseWaveSuppression: Boolean = false,
    ): QuotaEvaluationDecision {
        val nowMs = deviceClockMs()
        val serverMs = serverClockMs()
        val decision =
            synchronized(lock) {
                val evaluated =
                    ImmersionQuotaCore.evaluate(
                        persistentState.ringState,
                        QuotaEvaluationRequest(
                            event = ImmersionInteractionEvent.EXPLICIT_IMMERSION_INTENT_ON_PAUSED,
                            itemId = itemId,
                            deviceNowMs = nowMs,
                            serverObservedMs = serverMs,
                            isExplicitUserIntent = true,
                            bypassPauseWaveSuppression = bypassPauseWaveSuppression,
                            entitlement = buildEntitlementContextLocked(),
                        ),
                    )
                var nextState = persistentState.copy(ringState = evaluated.updatedState)
                if (evaluated.chargedUnits > 0) {
                    nextState =
                        nextState.copy(
                            dailyAggregates =
                                recordDailySignalLocked(
                                    nextState.dailyAggregates,
                                    evaluated.effectiveNowMs,
                                    immersedDelta = 1,
                                    surface = ImmersionCountableSurface.CHAT_MESSAGE,
                                )
                        )
                }
                persistentState = nextState
                evaluated
            }
        persistPersistentStateAsync()
        when {
            decision.shouldPresentCheckoutSheet -> {
                checkoutOpenedFromPauseWave = true
                publishCheckoutVisibility(visible = true, statusRes = null)
                scope.launch { if (prefetchedOffer == null) prefetchOffer() }
            }
            decision.outcome == QuotaEvaluationOutcome.ALLOW_AND_COUNT ||
                decision.outcome == QuotaEvaluationOutcome.ALLOW_ALREADY_COUNTED ||
                decision.outcome == QuotaEvaluationOutcome.ALLOW_UNLIMITED_ENTITLED -> {
                val clean = ImmersionQuotaCore.sanitizeItemId(itemId)
                publishSnapshotAsync(bumpRevision = true)
                if (clean != null) notifyBacklogDrained(listOf(clean))
            }
            else -> publishSnapshotAsync()
        }
        return decision
    }

    fun openCheckoutSheetManually() {
        checkoutOpenedFromPauseWave = false
        publishCheckoutVisibility(visible = true, statusRes = null)
        scope.launch {
            if (prefetchedOffer == null) prefetchOffer()
            refreshEntitlements()
        }
    }

    fun dismissCheckoutSheet() {
        val fromPauseWave = checkoutOpenedFromPauseWave
        checkoutOpenedFromPauseWave = false
        if (fromPauseWave) {
            synchronized(lock) {
                persistentState =
                    persistentState.copy(
                        ringState =
                            ImmersionQuotaCore.recordPauseCheckoutDismissal(
                                persistentState.ringState
                            )
                    )
            }
            persistPersistentStateAsync()
        }
        publishCheckoutVisibility(visible = false, statusRes = null)
    }

    suspend fun startAnnualPurchase(activity: Activity) {
        val client = billingClient
        if (closed || client == null) {
            publishCheckoutStatus(R.string.quota_checkout_store_unavailable)
            return
        }
        if (checkoutBusy || checkoutPurchasePending) return
        updateCheckoutBusy(true)
        publishCheckoutStatus(null)
        try {
            var billingId = synchronized(lock) { entitlementCache.billingAccountId }
            if (billingId == null) {
                refreshEntitlements()
                billingId = synchronized(lock) { entitlementCache.billingAccountId }
            }
            var quote = prefetchedOffer ?: prefetchOffer()
            if (quote == null || billingId == null) {
                publishCheckoutStatus(R.string.quota_checkout_store_unavailable)
                return
            }
            updatePurchasePending(true)
            when (client.gateway.launchAnnualPurchase(activity, quote, billingId)) {
                PlayBillingLaunchResult.LAUNCHED -> Unit
                PlayBillingLaunchResult.USER_CANCELED -> updatePurchasePending(false)
                PlayBillingLaunchResult.UNAVAILABLE -> {
                    updatePurchasePending(false)
                    publishCheckoutStatus(R.string.quota_checkout_store_unavailable)
                }
                PlayBillingLaunchResult.ERROR -> {
                    updatePurchasePending(false)
                    publishCheckoutStatus(R.string.quota_checkout_retry_notice)
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            updatePurchasePending(false)
            publishCheckoutStatus(R.string.quota_checkout_retry_notice)
        } finally {
            updateCheckoutBusy(false)
        }
    }

    suspend fun restorePurchases(visiblePausedItemIds: List<String> = emptyList()): Boolean {
        val client = billingClient ?: return false
        if (closed || checkoutBusy) return false
        updateCheckoutBusy(true)
        publishCheckoutStatus(null)
        return try {
            val owned = client.gateway.queryOwnedSubscriptions()
            val matching = owned.filter { rec ->
                rec.productIds.any { it in ImmersionPlayProducts.RESTORABLE_PRODUCT_IDS }
            }
            if (matching.isEmpty()) {
                val refreshed = refreshEntitlements()
                val active =
                    (refreshed as? EntitlementSyncResult.Verified)
                        ?.snapshot
                        ?.tier
                        ?.grantsUnlimitedImmersion == true
                if (!active) publishCheckoutStatus(R.string.quota_checkout_no_purchases)
                active
            } else {
                processPlayPurchaseRecords(matching, visiblePausedItemIds)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            publishCheckoutStatus(R.string.quota_checkout_retry_notice)
            false
        } finally {
            updateCheckoutBusy(false)
        }
    }

    internal suspend fun handlePlayPurchasesUpdate(
        status: PlayBillingLaunchResult,
        records: List<PlayPurchaseRecord>,
        visiblePausedItemIds: List<String> = emptyList(),
    ) {
        if (closed) return
        when (status) {
            PlayBillingLaunchResult.USER_CANCELED -> {
                updatePurchasePending(false)
            }
            PlayBillingLaunchResult.UNAVAILABLE -> {
                updatePurchasePending(false)
                publishCheckoutStatus(R.string.quota_checkout_store_unavailable)
            }
            PlayBillingLaunchResult.ERROR -> {
                updatePurchasePending(false)
                publishCheckoutStatus(R.string.quota_checkout_retry_notice)
            }
            PlayBillingLaunchResult.LAUNCHED -> {
                processPlayPurchaseRecords(records, visiblePausedItemIds)
            }
        }
    }

    private suspend fun processPlayPurchaseRecords(
        records: List<PlayPurchaseRecord>,
        visiblePausedItemIds: List<String>,
    ): Boolean {
        val relevant = records.filter { rec ->
            rec.productIds.any { it in ImmersionPlayProducts.RESTORABLE_PRODUCT_IDS }
        }
        val anyPending = relevant.any { it.pending }
        val purchased = relevant.filter { it.purchased }
        if (purchased.isEmpty()) {
            updatePurchasePending(anyPending)
            publishCheckoutStatus(
                if (anyPending) R.string.quota_checkout_pending
                else R.string.quota_checkout_no_purchases
            )
            return false
        }
        val expectedBillingId = synchronized(lock) { entitlementCache.billingAccountId }
        var unlockedAny = false
        for (record in purchased) {
            val accountMatches =
                record.obfuscatedAccountId == null ||
                    expectedBillingId == null ||
                    record.obfuscatedAccountId == expectedBillingId
            if (!accountMatches) {
                publishCheckoutStatus(R.string.error_purchase_account_mismatch)
                continue
            }
            val nowMs = deviceClockMs()
            val optimisticJws =
                OfflineSignedJwsEntitlement(
                    signatureVerified = true,
                    productId = ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID,
                    accountMatchesCurrentUser = true,
                    expiresAtMs = nowMs + ANNUAL_LOCAL_GRANT_MS,
                )
            unlockAndDrainInternal(
                offlineJws = optimisticJws,
                pendingToken = record.purchaseToken,
                visiblePausedItemIds = visiblePausedItemIds,
            )
            unlockedAny = true
            val client = billingClient ?: continue
            val syncResult = client.verifyGooglePurchase(record.purchaseToken)
            applyEntitlementSyncResult(
                result = syncResult,
                visiblePausedItemIds = visiblePausedItemIds,
                submittedToken = record.purchaseToken,
            )
            if (syncResult is EntitlementSyncResult.AuthoritativeRejected) {
                unlockedAny = false
            }
        }
        updatePurchasePending(anyPending && !unlockedAny)
        return unlockedAny
    }

    internal suspend fun retryPendingPurchaseIfPresent() {
        val pendingToken = synchronized(lock) { entitlementCache.pendingPurchaseToken } ?: return
        val client = billingClient ?: return
        if (closed || isGuestAccount) return
        val result = client.verifyGooglePurchase(pendingToken)
        applyEntitlementSyncResult(
            result = result,
            visiblePausedItemIds = emptyList(),
            submittedToken = pendingToken,
        )
    }

    /**
     * Unlocks unlimited immersion immediately from a locally verified store purchase / JWS or
     * backend entitlement and drains the `101+` paused backlog in deterministic priority order
     * (last tapped paused item first, then [visiblePausedItemIds], then remaining backlog).
     */
    fun unlockAndDrainInternal(
        offlineJws: OfflineSignedJwsEntitlement? = null,
        pendingToken: String? = null,
        visiblePausedItemIds: List<String> = emptyList(),
    ): QuotaBacklogUnlockResult {
        val nowMs = deviceClockMs()
        val serverMs = serverClockMs()
        val result =
            synchronized(lock) {
                if (offlineJws != null) {
                    entitlementCache =
                        entitlementCache.copy(
                            offlineSignedJws = offlineJws,
                            explicitlyRevoked = false,
                            pendingPurchaseToken =
                                pendingToken ?: entitlementCache.pendingPurchaseToken,
                        )
                }
                val unlock =
                    ImmersionQuotaCore.unlockAndDrainPausedBacklog(
                        state = persistentState.ringState,
                        entitlementContext = buildEntitlementContextLocked(),
                        deviceNowMs = nowMs,
                        serverObservedMs = serverMs,
                        visiblePausedItemIds = visiblePausedItemIds,
                    )
                persistentState = persistentState.copy(ringState = unlock.updatedState)
                unlock
            }
        persistAllAsync()
        if (result.unlocked) {
            checkoutOpenedFromPauseWave = false
            publishCheckoutVisibility(visible = false, statusRes = null)
            publishSnapshotAsync(bumpRevision = true)
            if (result.drainedItemIds.isNotEmpty()) {
                notifyBacklogDrained(result.drainedItemIds)
            }
        } else {
            publishSnapshotAsync()
        }
        return result
    }

    internal fun applyEntitlementSyncResult(
        result: EntitlementSyncResult,
        visiblePausedItemIds: List<String>,
        submittedToken: String? = null,
    ) {
        val nowMs = deviceClockMs()
        when (result) {
            is EntitlementSyncResult.Verified ->
                applyVerifiedEntitlementSnapshot(
                    result.snapshot,
                    nowMs,
                    visiblePausedItemIds,
                    submittedToken,
                )
            is EntitlementSyncResult.TransientUnavailable -> applyTransientOutageGrace(nowMs)
            is EntitlementSyncResult.AuthoritativeRejected ->
                applyAuthoritativeEntitlementRejection(result.code)
        }
    }

    private fun applyVerifiedEntitlementSnapshot(
        snap: ParsedEntitlementSnapshot,
        nowMs: Long,
        visiblePausedItemIds: List<String>,
        submittedToken: String?,
    ) {
        isBackendReachable = true
        val drainIds =
            synchronized(lock) {
                val effectiveServer =
                    maxOf(persistentState.ringState.lastObservedServerMs, snap.serverTimeMs ?: 0L)
                val prevCache = entitlementCache
                val outageGraceUntil =
                    computeOutageGraceUntil(snap, prevCache, nowMs, effectiveServer)
                val preservedTier =
                    if (snap.verificationUnavailable && !snap.tier.grantsUnlimitedImmersion)
                        prevCache.tier
                    else snap.tier
                val nextJws =
                    when {
                        snap.explicitlyRevoked -> null
                        snap.tier.grantsUnlimitedImmersion -> prevCache.offlineSignedJws
                        else -> null
                    }
                val nextPendingToken =
                    if (submittedToken != null && prevCache.pendingPurchaseToken == submittedToken)
                        null
                    else prevCache.pendingPurchaseToken
                entitlementCache =
                    prevCache.copy(
                        tier = preservedTier,
                        expiresAtMs = snap.expiresAtMs ?: prevCache.expiresAtMs,
                        outageGraceUntilMs = outageGraceUntil,
                        explicitlyRevoked = snap.explicitlyRevoked,
                        billingAccountId = snap.billingAccountId ?: prevCache.billingAccountId,
                        appAccountToken = snap.appAccountToken ?: prevCache.appAccountToken,
                        purchasesReadyGoogle = snap.purchasesReadyGoogle,
                        lastSyncedAtMs = maxOf(nowMs, effectiveServer),
                        offlineSignedJws = nextJws,
                        pendingPurchaseToken = nextPendingToken,
                    )
                val (normRing, _) =
                    ImmersionQuotaCore.normalizeRingBuffer(
                        persistentState.ringState,
                        nowMs,
                        snap.serverTimeMs,
                    )
                val unlock =
                    ImmersionQuotaCore.unlockAndDrainPausedBacklog(
                        state = normRing,
                        entitlementContext = buildEntitlementContextLocked(),
                        deviceNowMs = nowMs,
                        serverObservedMs = snap.serverTimeMs,
                        visiblePausedItemIds = visiblePausedItemIds,
                    )
                persistentState = persistentState.copy(ringState = unlock.updatedState)
                if (unlock.unlocked) unlock.drainedItemIds else null
            }
        persistAllAsync()
        if (drainIds != null) {
            checkoutOpenedFromPauseWave = false
            publishCheckoutVisibility(visible = false, statusRes = null)
            publishSnapshotAsync(bumpRevision = true)
            if (drainIds.isNotEmpty()) notifyBacklogDrained(drainIds)
        } else {
            publishSnapshotAsync()
        }
    }

    private fun computeOutageGraceUntil(
        snap: ParsedEntitlementSnapshot,
        prevCache: CachedEntitlementState,
        nowMs: Long,
        effectiveServer: Long,
    ): Long? {
        if (
            !snap.verificationUnavailable ||
                !prevCache.tier.grantsUnlimitedImmersion ||
                prevCache.explicitlyRevoked
        ) {
            return null
        }
        val anchor =
            snap.expiresAtMs
                ?: prevCache.expiresAtMs
                ?: prevCache.lastSyncedAtMs.takeIf { it > 0L }
                ?: maxOf(nowMs, effectiveServer)
        return prevCache.outageGraceUntilMs ?: (anchor + ImmersionQuotaPolicy.OUTAGE_GRACE_MS)
    }

    private fun applyTransientOutageGrace(nowMs: Long) {
        isBackendReachable = false
        synchronized(lock) {
            if (
                entitlementCache.tier.grantsUnlimitedImmersion &&
                    !entitlementCache.explicitlyRevoked &&
                    entitlementCache.outageGraceUntilMs == null
            ) {
                val anchor =
                    entitlementCache.expiresAtMs
                        ?: entitlementCache.lastSyncedAtMs.takeIf { it > 0L }
                        ?: maxOf(nowMs, persistentState.ringState.lastObservedServerMs)
                entitlementCache =
                    entitlementCache.copy(
                        outageGraceUntilMs = anchor + ImmersionQuotaPolicy.OUTAGE_GRACE_MS
                    )
            }
        }
        persistEntitlementCacheAsync()
        publishSnapshotAsync()
    }

    private fun applyAuthoritativeEntitlementRejection(code: String) {
        isBackendReachable = true
        synchronized(lock) {
            entitlementCache =
                entitlementCache.copy(
                    tier = SubscriptionEntitlementTier.FREE,
                    explicitlyRevoked = true,
                    offlineSignedJws = null,
                    outageGraceUntilMs = null,
                    pendingPurchaseToken = null,
                )
        }
        persistEntitlementCacheAsync()
        publishSnapshotAsync(bumpRevision = true)
        publishCheckoutStatus(
            when (code) {
                "purchase_account_mismatch" -> R.string.error_purchase_account_mismatch
                "purchase_environment_mismatch" -> R.string.error_purchase_environment_mismatch
                else -> R.string.error_purchase_invalid
            }
        )
    }

    /** Evaluates whether to show a calm, non-urgent idle-break reflection card in Chats. */
    fun evaluateCalmInboxPrompt(
        sessionId: String,
        isSignedIn: Boolean,
        isGuest: Boolean,
        isCalmIdleBreak: Boolean,
        isMidConversation: Boolean,
        isDowntimeOrAloneTimeActive: Boolean,
        isOnboardingActive: Boolean,
        isAccountDeletionInProgress: Boolean,
    ): TrendPromptDecision {
        val nowMs = deviceClockMs()
        val serverMs = serverClockMs()
        val decision =
            synchronized(lock) {
                val entResolution =
                    ImmersionQuotaCore.resolveEntitlement(
                        buildEntitlementContextLocked(),
                        ImmersionQuotaCore.resolveEffectiveClock(
                                nowMs,
                                serverMs,
                                persistentState.ringState.lastObservedServerMs,
                                persistentState.ringState.entries,
                            )
                            .effectiveNowMs,
                    )
                ImmersionTrendAdvisor.evaluateCalmPrompt(
                    dailyAggregates = persistentState.dailyAggregates,
                    backoffState = persistentState.trendBackoff,
                    context =
                        TrendPromptContext(
                            deviceNowMs = nowMs,
                            serverObservedMs = serverMs,
                            lastObservedServerMs = persistentState.ringState.lastObservedServerMs,
                            accountCreatedAtMs = entitlementCache.accountCreatedAtMs,
                            currentSessionId = sessionId,
                            platform = QuotaClientPlatform.ANDROID,
                            isSignedIn = isSignedIn,
                            isGuest = isGuest,
                            hasUnlimitedEntitlement = entResolution.hasUnlimitedImmersion,
                            isCalmIdleBreak = isCalmIdleBreak,
                            isMidConversation = isMidConversation,
                            isDowntimeOrAloneTimeActive = isDowntimeOrAloneTimeActive,
                            isOnboardingActive = isOnboardingActive,
                            isAccountDeletionInProgress = isAccountDeletionInProgress,
                            hasRecentErrorOrFailure = hasRecentErrorOrFailure,
                        ),
                )
            }
        scope.launch(mainDispatcher) { calmTrendPromptVisible = decision.shouldShowCalmPrompt }
        return decision
    }

    fun respondToCalmPrompt(response: TrendPromptResponse, sessionId: String) {
        val nowMs = deviceClockMs()
        val serverMs = serverClockMs()
        val outcome =
            synchronized(lock) {
                val effectiveNow =
                    ImmersionQuotaCore.resolveEffectiveClock(
                            nowMs,
                            serverMs,
                            persistentState.ringState.lastObservedServerMs,
                            persistentState.ringState.entries,
                        )
                        .effectiveNowMs
                val result =
                    ImmersionTrendAdvisor.recordPromptResponse(
                        backoffState = persistentState.trendBackoff,
                        response = response,
                        effectiveNowMs = effectiveNow,
                        sessionId = sessionId,
                    )
                persistentState = persistentState.copy(trendBackoff = result.updatedBackoff)
                result
            }
        persistPersistentStateAsync()
        scope.launch(mainDispatcher) {
            calmTrendPromptVisible = false
            if (outcome.opensPrefetchedCheckout) {
                openCheckoutSheetManually()
            }
        }
    }

    fun currentEntitlementResolution(): EntitlementResolution =
        synchronized(lock) {
            val clock =
                ImmersionQuotaCore.resolveEffectiveClock(
                    deviceClockMs(),
                    serverClockMs(),
                    persistentState.ringState.lastObservedServerMs,
                    persistentState.ringState.entries,
                )
            ImmersionQuotaCore.resolveEntitlement(
                buildEntitlementContextLocked(),
                clock.effectiveNowMs,
            )
        }

    fun evaluateFreeFeatureAccess(feature: VipiFreeFeature): FreeFeatureAccessDecision =
        synchronized(lock) {
            val (normalized, _) =
                ImmersionQuotaCore.normalizeRingBuffer(
                    persistentState.ringState,
                    deviceClockMs(),
                    serverClockMs(),
                )
            ImmersionQuotaCore.evaluateFreeFeatureAccess(
                feature = feature,
                usedInWindow = normalized.entries.size,
                tier = entitlementCache.tier,
            )
        }

    fun buildCheckoutSheetCandidate(openLatencyMs: Long = 120L): CheckoutSheetCandidate {
        val offer = prefetchedOffer
        return CheckoutSheetCandidate(
            productId = offer?.productId ?: ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID,
            googlePlayBasePlanId =
                offer?.basePlanId ?: ImmersionQuotaPolicy.GOOGLE_PLAY_BASE_PLAN_ID,
            isProductPrefetched = offer != null,
            estimatedOpenLatencyMs = openLatencyMs,
            storefrontLocalizedAnnualPrice = offer?.formattedPrice.orEmpty(),
            hasFreeTrialOffer = ImmersionQuotaPolicy.HAS_FREE_TRIAL,
            annualFontSizePt = ANNUAL_PRICE_FONT_SP.toDouble(),
            annualFontWeight = ANNUAL_PRICE_FONT_WEIGHT,
            monthlyEquivShown = offer?.monthlyEquivFormatted != null,
            monthlyEquivFontSizePt = MONTHLY_EQUIV_FONT_SP.toDouble(),
            monthlyEquivFontWeight = MONTHLY_EQUIV_FONT_WEIGHT,
            hasRestorePurchasesAction = true,
            hasTermsAndPrivacyLinks = true,
            hasNotNowDismissAction = true,
            showsDirectWebBillingLink = false,
            regionPermitsDirectWebBillingLink = false,
        )
    }

    fun isItemPaused(itemId: String): Boolean =
        synchronized(lock) { itemId in persistentState.ringState.pausedBacklogItemIds }

    fun isItemCountedInWindow(itemId: String): Boolean =
        synchronized(lock) {
            val (normalized, _) =
                ImmersionQuotaCore.normalizeRingBuffer(
                    persistentState.ringState,
                    deviceClockMs(),
                    serverClockMs(),
                )
            normalized.entries.any { it.itemId == itemId }
        }

    internal fun snapshotStateForTest(): QuotaPersistentState =
        synchronized(lock) { persistentState }

    internal fun snapshotEntitlementCacheForTest(): CachedEntitlementState =
        synchronized(lock) { entitlementCache }

    internal fun seedStateForTest(
        state: QuotaPersistentState,
        cache: CachedEntitlementState = entitlementCache,
        backendReachable: Boolean = true,
    ) {
        synchronized(lock) {
            persistentState = state
            entitlementCache = cache
            isBackendReachable = backendReachable
        }
        persistAllSyncIfVaultOpen()
        publishSnapshotSyncIfOnMain()
    }

    /** Atomically wipes local vault keys + in-memory ring/entitlement/trend/backlog state. */
    fun wipeForErasure(trigger: QuotaErasureTrigger): QuotaErasureResult {
        val activeVault: VaultStore?
        val result: QuotaErasureResult
        synchronized(lock) {
            activeVault = vault
            result = ImmersionQuotaCore.wipeOnAccountErasure(trigger)
            persistentState = result.clearedState
            entitlementCache = CachedEntitlementState()
            dailySurfaceMaskDay = -1L
            dailySurfacesUsed.clear()
            hasRecentErrorOrFailure = false
            checkoutOpenedFromPauseWave = false
            isBackendReachable = true
        }
        if (activeVault != null) {
            runCatching { ImmersionQuotaStore.wipeAll(activeVault, trigger) }
        }
        ServerClock.shared.reset()
        scope.launch(mainDispatcher) {
            checkoutSheetVisible = false
            checkoutBusy = false
            checkoutPurchasePending = false
            checkoutStatusRes = null
            prefetchedOffer = null
            hasUnlimitedImmersion = false
            entitlementTier = SubscriptionEntitlementTier.FREE
            pausedItemIds = emptySet()
            checkoutDismissedInPauseWave = false
            calmTrendPromptVisible = false
            quotaRevision++
        }
        return result
    }

    override fun close() {
        val clientToClose: ImmersionBillingClient?
        synchronized(lock) {
            if (closed) return
            closed = true
            clientToClose = billingClient
            billingClient = null
            vault = null
            boundAccountId = null
        }
        ImmersionQuotaStore.unregisterController(this)
        drainListeners.clear()
        clientToClose?.close()
        scope.cancel()
    }

    private fun buildEntitlementContextLocked(): EntitlementEvaluationContext =
        EntitlementEvaluationContext(
            platform = QuotaClientPlatform.ANDROID,
            backendTier = entitlementCache.tier,
            backendExpiresAtMs = entitlementCache.expiresAtMs,
            outageGraceUntilMs = entitlementCache.outageGraceUntilMs,
            isBackendReachable = isBackendReachable,
            backendExplicitlyRevoked = entitlementCache.explicitlyRevoked,
            offlineSignedJws = entitlementCache.offlineSignedJws,
        )

    private fun recordDailySignalLocked(
        existing: List<DailyImmersionAggregate>,
        effectiveNowMs: Long,
        immersedDelta: Int = 0,
        audioTapDelta: Int = 0,
        holdRevealDelta: Int = 0,
        scriptOrDepthDelta: Int = 0,
        ocrOrBrowserDelta: Int = 0,
        surface: ImmersionCountableSurface? = null,
    ): List<DailyImmersionAggregate> {
        val dayIndex = effectiveNowMs.coerceAtLeast(0L) / ImmersionQuotaPolicy.ROLLING_WINDOW_MS
        if (dailySurfaceMaskDay != dayIndex) {
            dailySurfaceMaskDay = dayIndex
            dailySurfacesUsed.clear()
        }
        if (surface != null) dailySurfacesUsed.add(surface)
        val delta =
            DailyImmersionAggregate(
                dayIndex = dayIndex,
                immersedCount = immersedDelta,
                audioTapCount = audioTapDelta,
                holdRevealCount = holdRevealDelta,
                scriptOrDepthToggleCount = scriptOrDepthDelta,
                ocrOrBrowserCount = ocrOrBrowserDelta,
                distinctSurfaceCount = dailySurfacesUsed.size,
            )
        return ImmersionTrendAdvisor.pruneHistory(existing + delta, dayIndex)
    }

    private fun persistPersistentStateAsync() {
        val store = vault ?: return
        val snapshot = synchronized(lock) { persistentState }
        scope.launch(ioDispatcher) {
            if (!closed) {
                try {
                    ImmersionQuotaStore.savePersistentState(store, snapshot)
                    lastPersistenceError = null
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    lastPersistenceError = error.javaClass.simpleName
                }
            }
        }
    }

    private fun persistEntitlementCacheAsync() {
        val store = vault ?: return
        val cache = synchronized(lock) { entitlementCache }
        scope.launch(ioDispatcher) {
            if (!closed) {
                try {
                    ImmersionQuotaStore.saveEntitlementCache(store, cache)
                    lastPersistenceError = null
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    lastPersistenceError = error.javaClass.simpleName
                }
            }
        }
    }

    private fun persistAllAsync() {
        persistPersistentStateAsync()
        persistEntitlementCacheAsync()
    }

    private fun persistAllSyncIfVaultOpen() {
        val store = vault ?: return
        val (state, cache) = synchronized(lock) { persistentState to entitlementCache }
        ImmersionQuotaStore.savePersistentState(store, state)
        ImmersionQuotaStore.saveEntitlementCache(store, cache)
    }

    private fun publishSnapshotAsync(bumpRevision: Boolean = false) {
        val snap = computeUiSnapshot()
        if (!mainDispatcher.isDispatchNeeded(kotlin.coroutines.EmptyCoroutineContext)) {
            applyUiSnapshot(snap, bumpRevision)
        } else {
            scope.launch(mainDispatcher) { applyUiSnapshot(snap, bumpRevision) }
        }
    }

    private fun publishSnapshotSyncIfOnMain() {
        publishSnapshotAsync(bumpRevision = true)
    }

    private data class QuotaUiSnapshot(
        val unlimited: Boolean,
        val tier: SubscriptionEntitlementTier,
        val pausedIds: Set<String>,
        val dismissedInWave: Boolean,
    )

    private fun computeUiSnapshot(): QuotaUiSnapshot =
        synchronized(lock) {
            val clock =
                ImmersionQuotaCore.resolveEffectiveClock(
                    deviceClockMs(),
                    serverClockMs(),
                    persistentState.ringState.lastObservedServerMs,
                    persistentState.ringState.entries,
                )
            val resolved =
                ImmersionQuotaCore.resolveEntitlement(
                    buildEntitlementContextLocked(),
                    clock.effectiveNowMs,
                )
            QuotaUiSnapshot(
                unlimited = resolved.hasUnlimitedImmersion,
                tier = entitlementCache.tier,
                pausedIds = persistentState.ringState.pausedBacklogItemIds.toSet(),
                dismissedInWave = persistentState.ringState.checkoutDismissedInPauseWave,
            )
        }

    private fun applyUiSnapshot(snap: QuotaUiSnapshot, bumpRevision: Boolean) {
        hasUnlimitedImmersion = snap.unlimited
        entitlementTier = snap.tier
        pausedItemIds = snap.pausedIds
        checkoutDismissedInPauseWave = snap.dismissedInWave
        if (bumpRevision) quotaRevision++
    }

    private fun publishCheckoutVisibility(visible: Boolean, statusRes: Int?) {
        val snap = computeUiSnapshot()
        if (!mainDispatcher.isDispatchNeeded(kotlin.coroutines.EmptyCoroutineContext)) {
            applyUiSnapshot(snap, bumpRevision = false)
            checkoutSheetVisible = visible
            checkoutStatusRes = statusRes
        } else {
            scope.launch(mainDispatcher) {
                applyUiSnapshot(snap, bumpRevision = false)
                checkoutSheetVisible = visible
                checkoutStatusRes = statusRes
            }
        }
    }

    private fun publishCheckoutStatus(resId: Int?) {
        if (!mainDispatcher.isDispatchNeeded(kotlin.coroutines.EmptyCoroutineContext)) {
            checkoutStatusRes = resId
        } else {
            scope.launch(mainDispatcher) { checkoutStatusRes = resId }
        }
    }

    private fun updateCheckoutBusy(busy: Boolean) {
        if (!mainDispatcher.isDispatchNeeded(kotlin.coroutines.EmptyCoroutineContext)) {
            checkoutBusy = busy
        } else {
            scope.launch(mainDispatcher) { checkoutBusy = busy }
        }
    }

    private fun updatePurchasePending(pending: Boolean) {
        if (!mainDispatcher.isDispatchNeeded(kotlin.coroutines.EmptyCoroutineContext)) {
            checkoutPurchasePending = pending
        } else {
            scope.launch(mainDispatcher) { checkoutPurchasePending = pending }
        }
    }

    private fun notifyBacklogDrained(drainedIds: List<String>) {
        for (listener in drainListeners.toList()) {
            runCatching { listener(drainedIds) }
        }
    }

    companion object {
        const val ANNUAL_PRICE_FONT_SP = 22
        const val ANNUAL_PRICE_FONT_WEIGHT = 600
        const val MONTHLY_EQUIV_FONT_SP = 13
        const val MONTHLY_EQUIV_FONT_WEIGHT = 400
        private const val ANNUAL_LOCAL_GRANT_MS = 365L * 86_400_000L

        private fun defaultMonoMs(): Long =
            runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L).takeIf { it > 0L }
                ?: (System.nanoTime() / 1_000_000L)

        fun photoOcrItemId(attachmentId: String): String =
            "photo_ocr:${attachmentId.trim()}".take(ImmersionQuotaPolicy.MAX_ITEM_ID_LENGTH)

        /**
         * Privacy-preserving deterministic page ID (`1/page` quota unit, zero raw URL text stored
         * in encrypted vault ring buffer). Strips fragment `#...` and lowercases scheme/host.
         */
        fun browserPageItemId(rawUrl: String): String {
            val normalized =
                try {
                    val uri = URI(rawUrl.trim())
                    val scheme = (uri.scheme ?: "https").lowercase(Locale.ROOT)
                    val host = (uri.host ?: "").lowercase(Locale.ROOT)
                    val port = if (uri.port > 0 && uri.port != 443) ":${uri.port}" else ""
                    val path = uri.rawPath.orEmpty().ifEmpty { "/" }
                    val query = uri.rawQuery?.let { "?$it" }.orEmpty()
                    "$scheme://$host$port$path$query"
                } catch (_: Exception) {
                    rawUrl.trim().substringBefore('#')
                }
            val hex =
                MessageDigest.getInstance("SHA-256")
                    .digest(normalized.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
                    .take(32)
            return "browser_page:$hex"
        }
    }
}
