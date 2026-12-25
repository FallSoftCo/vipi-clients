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
import co.fallsoft.vipi.quota.QuotaRingBufferState
import co.fallsoft.vipi.quota.QuotaRingEntry
import co.fallsoft.vipi.quota.SubscriptionEntitlementTier
import co.fallsoft.vipi.quota.TrendPromptContext
import co.fallsoft.vipi.quota.TrendPromptDecision
import co.fallsoft.vipi.quota.TrendPromptResponse
import co.fallsoft.vipi.quota.VipiFreeFeature
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.ServerClock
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val persistenceMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val drainListeners = CopyOnWriteArrayList<(List<String>) -> Unit>()
    private val visiblePausedProviders = CopyOnWriteArrayList<() -> List<String>>()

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
    @Volatile private var playBillingSheetLaunched = false
    @Volatile
    internal var lastPersistenceError: String? = null
        private set

    private var sessionEpoch: Long = 0L
    private var persistentState = QuotaPersistentState()
    private var entitlementCache = CachedEntitlementState()
    private val inFlightReservations = LinkedHashMap<String, Long>()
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

    fun addVisiblePausedItemsProvider(provider: () -> List<String>) {
        visiblePausedProviders.addIfAbsent(provider)
    }

    fun removeVisiblePausedItemsProvider(provider: () -> List<String>) {
        visiblePausedProviders.remove(provider)
    }

    private fun resolveVisiblePausedItemIds(explicit: List<String>): List<String> {
        if (explicit.isNotEmpty()) return explicit
        val collected = LinkedHashSet<String>()
        for (provider in visiblePausedProviders.toList()) {
            runCatching { provider() }.getOrNull()?.forEach(collected::add)
        }
        return collected.toList()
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
        val capturedEpoch: Long
        synchronized(lock) {
            if (closed) return
            sessionEpoch++
            capturedEpoch = sessionEpoch
            previousClient = billingClient
            vault = vaultStore
            boundAccountId = accountId
            isGuestAccount = isGuest
            persistentState = normalizedState
            entitlementCache = loadedCache
            inFlightReservations.clear()
            hasRecentErrorOrFailure = false
            playBillingSheetLaunched = false
            createdClient =
                customBillingClient
                    ?: api?.let { transport ->
                        val gw =
                            gatewayFactory?.invoke(scope)
                                ?: context?.let { RealPlayBillingGateway(it, scope, monoClockMs) }
                        gw?.let {
                            ImmersionBillingClient(
                                api = transport,
                                accountId = accountId,
                                gateway = it,
                                expectedBillingAccountId = {
                                    synchronized(lock) { entitlementCache.billingAccountId }
                                },
                            )
                        }
                    }
            billingClient = createdClient
        }
        previousClient?.close()
        createdClient?.gateway?.setPurchasesListener { status, records ->
            scope.launch {
                if (isEpochActive(capturedEpoch)) {
                    handlePlayPurchasesUpdate(status, records)
                }
            }
        }
        publishSnapshotAsync()
        if (!isGuest && createdClient != null) {
            scope.launch {
                if (!isEpochActive(capturedEpoch)) return@launch
                prefetchOffer()
                refreshEntitlements()
                retryPendingPurchaseIfPresent()
                reconcileUnacknowledgedPlayPurchases()
            }
        }
    }

    /** Reconciles Play Billing and backend entitlement state when returning to the foreground. */
    suspend fun onAppResumed() {
        val epoch = currentEpochOrNull() ?: return
        if (playBillingSheetLaunched) {
            playBillingSheetLaunched = false
            if (!hasAnyPendingPlaySubscription()) {
                updatePurchasePending(false)
            }
        }
        if (!isEpochActive(epoch) || isGuestAccount) return
        retryPendingPurchaseIfPresent()
        refreshEntitlements()
        reconcileUnacknowledgedPlayPurchases()
        if (prefetchedOffer == null) prefetchOffer()
    }

    private suspend fun hasAnyPendingPlaySubscription(): Boolean {
        val client = billingClient ?: return false
        return try {
            client.gateway.queryOwnedSubscriptions().any { rec ->
                rec.pending &&
                    rec.productIds.any { it in ImmersionPlayProducts.RESTORABLE_PRODUCT_IDS }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            false
        }
    }

    /** Refreshes server entitlements and pre-fetches Play Billing offer in the background. */
    suspend fun refreshEntitlements(): EntitlementSyncResult? {
        val epoch = currentEpochOrNull() ?: return null
        val client = billingClient ?: return null
        if (isGuestAccount) return null
        val result = client.fetchEntitlements()
        if (!isEpochActive(epoch)) return null
        applyEntitlementSyncResult(
            result,
            visiblePausedItemIds = resolveVisiblePausedItemIds(emptyList()),
        )
        return result
    }

    /** Pre-fetches the annual Play Billing offer so `<30s` checkout renders price on frame 1. */
    suspend fun prefetchOffer(): AnnualOfferQuote? {
        val epoch = currentEpochOrNull() ?: return null
        val client = billingClient ?: return null
        val quote = client.gateway.prefetchAnnualOffer()
        if (isEpochActive(epoch) && quote != null) {
            withContext(mainDispatcher) {
                if (isEpochActive(epoch)) prefetchedOffer = quote
            }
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
        val rawServerMs = serverClockMs()
        val (decision, shouldPersist, openSheet) =
            synchronized(lock) {
                val entCtx = buildEntitlementContextLocked()
                val serverMs = resolveObservedServerFloorLocked(nowMs, rawServerMs)
                val (normalized, clock) =
                    ImmersionQuotaCore.normalizeRingBuffer(
                        persistentState.ringState,
                        nowMs,
                        serverMs,
                    )
                pruneInFlightReservationsLocked(normalized, clock.effectiveNowMs)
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
                    // Reopened rolling-24h slots stay paused until explicit user tap or unlock.
                    return@synchronized Triple(
                        buildDeferredBacklogDecision(normalized, clock),
                        false,
                        false,
                    )
                }
                val evalState = withOtherInFlightReservationsLocked(normalized, cleanId)
                val evaluated =
                    ImmersionQuotaCore.evaluate(
                        evalState,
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
                if (
                    evaluated.outcome == QuotaEvaluationOutcome.ALLOW_AND_COUNT && cleanId != null
                ) {
                    inFlightReservations[cleanId] = evaluated.effectiveNowMs
                }
                val persist =
                    evaluated.outcome == QuotaEvaluationOutcome.SILENT_PAUSE ||
                        evaluated.outcome == QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT ||
                        evaluated.outcome == QuotaEvaluationOutcome.ALLOW_UNLIMITED_ENTITLED
                val realEntries = normalized.entries
                val nextRing =
                    if (persist) {
                        val atCap =
                            (realEntries.size + inFlightReservations.size) >=
                                ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT
                        evaluated.updatedState.copy(
                            entries = realEntries,
                            checkoutDismissedInPauseWave =
                                atCap && evaluated.updatedState.checkoutDismissedInPauseWave,
                        )
                    } else normalized
                persistentState = persistentState.copy(ringState = nextRing)
                val cleanDecision = evaluated.copy(updatedState = nextRing)
                Triple(cleanDecision, persist, cleanDecision.shouldPresentCheckoutSheet)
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
     * Releases an uncommitted preflight reservation when translation fails, abstains, or cancels.
     */
    fun releaseCountableReservation(itemId: String?) {
        val cleanId = ImmersionQuotaCore.sanitizeItemId(itemId) ?: return
        synchronized(lock) { inFlightReservations.remove(cleanId) }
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
        val rawServerMs = serverClockMs()
        val (decision, openSheet) =
            synchronized(lock) {
                val serverMs = resolveObservedServerFloorLocked(nowMs, rawServerMs)
                val (normalized, clock) =
                    ImmersionQuotaCore.normalizeRingBuffer(
                        persistentState.ringState,
                        nowMs,
                        serverMs,
                    )
                pruneInFlightReservationsLocked(normalized, clock.effectiveNowMs)
                val cleanId = ImmersionQuotaCore.sanitizeItemId(itemId)
                if (cleanId != null) inFlightReservations.remove(cleanId)
                val evalState = withOtherInFlightReservationsLocked(normalized, cleanId)
                val evaluated =
                    ImmersionQuotaCore.evaluate(
                        evalState,
                        QuotaEvaluationRequest(
                            event = event,
                            itemId = itemId,
                            deviceNowMs = nowMs,
                            serverObservedMs = serverMs,
                            isExplicitUserIntent = isExplicitUserIntent,
                            entitlement = buildEntitlementContextLocked(),
                        ),
                    )
                val cleanDecision = stripReservationEntries(evaluated)
                var nextState = persistentState.copy(ringState = cleanDecision.updatedState)
                if (
                    cleanDecision.chargedUnits > 0 ||
                        cleanDecision.outcome == QuotaEvaluationOutcome.ALLOW_UNLIMITED_ENTITLED
                ) {
                    hasRecentErrorOrFailure = false
                    val surface = event.countableSurface
                    if (surface != null && cleanDecision.chargedUnits > 0) {
                        nextState =
                            nextState.copy(
                                dailyAggregates =
                                    recordDailySignalLocked(
                                        nextState.dailyAggregates,
                                        cleanDecision.effectiveNowMs,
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
                cleanDecision to cleanDecision.shouldPresentCheckoutSheet
            }
        persistPersistentStateAsync()
        if (openSheet) {
            checkoutOpenedFromPauseWave = true
            publishCheckoutVisibility(visible = true, statusRes = null)
        } else {
            publishSnapshotAsync()
        }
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
        val rawServerMs = serverClockMs()
        val (decision, shouldPersist) =
            synchronized(lock) {
                val serverMs = resolveObservedServerFloorLocked(nowMs, rawServerMs)
                if (
                    event == ImmersionInteractionEvent.MISSING_OFFLINE_MODEL ||
                        event == ImmersionInteractionEvent.TRANSLATION_FAILURE ||
                        event == ImmersionInteractionEvent.ALREADY_IN_TARGET_LANGUAGE
                ) {
                    ImmersionQuotaCore.sanitizeItemId(itemId)?.let(inFlightReservations::remove)
                }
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
        val rawServerMs = serverClockMs()
        val decision =
            synchronized(lock) {
                val serverMs = resolveObservedServerFloorLocked(nowMs, rawServerMs)
                val (normalized, clock) =
                    ImmersionQuotaCore.normalizeRingBuffer(
                        persistentState.ringState,
                        nowMs,
                        serverMs,
                    )
                pruneInFlightReservationsLocked(normalized, clock.effectiveNowMs)
                val cleanId = ImmersionQuotaCore.sanitizeItemId(itemId)
                val evalState = withOtherInFlightReservationsLocked(normalized, cleanId)
                val evaluated =
                    ImmersionQuotaCore.evaluate(
                        evalState,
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
                val cleanDecision = stripReservationEntries(evaluated)
                var nextState = persistentState.copy(ringState = cleanDecision.updatedState)
                if (cleanDecision.chargedUnits > 0) {
                    if (cleanId != null) inFlightReservations.remove(cleanId)
                    nextState =
                        nextState.copy(
                            dailyAggregates =
                                recordDailySignalLocked(
                                    nextState.dailyAggregates,
                                    cleanDecision.effectiveNowMs,
                                    immersedDelta = 1,
                                    surface = ImmersionCountableSurface.CHAT_MESSAGE,
                                )
                        )
                }
                persistentState = nextState
                cleanDecision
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
                val atCap =
                    (persistentState.ringState.entries.size + inFlightReservations.size) >=
                        ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT
                val dismissedRing =
                    if (atCap) persistentState.ringState.copy(checkoutDismissedInPauseWave = true)
                    else ImmersionQuotaCore.recordPauseCheckoutDismissal(persistentState.ringState)
                persistentState = persistentState.copy(ringState = dismissedRing)
            }
            persistPersistentStateAsync()
        }
        publishCheckoutVisibility(visible = false, statusRes = null)
    }

    suspend fun startAnnualPurchase(activity: Activity) {
        val epoch = currentEpochOrNull()
        val client = billingClient
        if (epoch == null || client == null) {
            publishCheckoutStatus(R.string.quota_checkout_store_unavailable)
            return
        }
        if (checkoutBusy) return
        updateCheckoutBusy(true)
        publishCheckoutStatus(null)
        try {
            var billingId = synchronized(lock) { entitlementCache.billingAccountId }
            if (billingId == null) {
                refreshEntitlements()
                billingId = synchronized(lock) { entitlementCache.billingAccountId }
            }
            val quote = prefetchedOffer ?: prefetchOffer()
            if (!isEpochActive(epoch) || quote == null || billingId == null) {
                publishCheckoutStatus(R.string.quota_checkout_store_unavailable)
                return
            }
            playBillingSheetLaunched = true
            updatePurchasePending(true)
            when (client.gateway.launchAnnualPurchase(activity, quote, billingId)) {
                PlayBillingLaunchResult.LAUNCHED -> Unit
                PlayBillingLaunchResult.ALREADY_OWNED -> {
                    playBillingSheetLaunched = false
                    updatePurchasePending(false)
                    reconcileOwnedSubscriptionsInternal(
                        visiblePausedItemIds = resolveVisiblePausedItemIds(emptyList()),
                        reportEmptyAsError = true,
                    )
                }
                PlayBillingLaunchResult.USER_CANCELED -> {
                    playBillingSheetLaunched = false
                    updatePurchasePending(false)
                }
                PlayBillingLaunchResult.UNAVAILABLE -> {
                    playBillingSheetLaunched = false
                    updatePurchasePending(false)
                    publishCheckoutStatus(R.string.quota_checkout_store_unavailable)
                }
                PlayBillingLaunchResult.ERROR -> {
                    playBillingSheetLaunched = false
                    updatePurchasePending(false)
                    publishCheckoutStatus(R.string.quota_checkout_retry_notice)
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            playBillingSheetLaunched = false
            updatePurchasePending(false)
            publishCheckoutStatus(R.string.quota_checkout_retry_notice)
        } finally {
            updateCheckoutBusy(false)
        }
    }

    suspend fun restorePurchases(visiblePausedItemIds: List<String> = emptyList()): Boolean {
        if (currentEpochOrNull() == null || billingClient == null || checkoutBusy) return false
        updateCheckoutBusy(true)
        publishCheckoutStatus(null)
        return try {
            reconcileOwnedSubscriptionsInternal(
                visiblePausedItemIds = resolveVisiblePausedItemIds(visiblePausedItemIds),
                reportEmptyAsError = true,
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            publishCheckoutStatus(R.string.quota_checkout_retry_notice)
            false
        } finally {
            updateCheckoutBusy(false)
        }
    }

    private suspend fun reconcileOwnedSubscriptionsInternal(
        visiblePausedItemIds: List<String>,
        reportEmptyAsError: Boolean,
    ): Boolean {
        val epoch = currentEpochOrNull() ?: return false
        val client = billingClient ?: return false
        val owned = client.gateway.queryOwnedSubscriptions()
        if (!isEpochActive(epoch)) return false
        val matching = owned.filter { rec ->
            rec.productIds.any { it in ImmersionPlayProducts.RESTORABLE_PRODUCT_IDS }
        }
        if (matching.isEmpty()) {
            if (!reportEmptyAsError) return false
            val refreshed = refreshEntitlements()
            val active =
                (refreshed as? EntitlementSyncResult.Verified)
                    ?.snapshot
                    ?.tier
                    ?.grantsUnlimitedImmersion == true
            if (!active) publishCheckoutStatus(R.string.quota_checkout_no_purchases)
            return active
        }
        return processPlayPurchaseRecords(matching, visiblePausedItemIds)
    }

    internal suspend fun reconcileUnacknowledgedPlayPurchases() {
        val epoch = currentEpochOrNull() ?: return
        val client = billingClient ?: return
        if (isGuestAccount) return
        val expectedBillingId = synchronized(lock) { entitlementCache.billingAccountId } ?: return
        val owned =
            try {
                client.gateway.queryOwnedSubscriptions()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                return
            }
        if (!isEpochActive(epoch)) return
        val candidates =
            ImmersionPlayProducts.filterUnacknowledgedForAccount(owned, expectedBillingId)
        if (candidates.isNotEmpty()) {
            processPlayPurchaseRecords(
                records = candidates,
                visiblePausedItemIds = resolveVisiblePausedItemIds(emptyList()),
                silentBackground = true,
            )
        }
    }

    internal suspend fun handlePlayPurchasesUpdate(
        status: PlayBillingLaunchResult,
        records: List<PlayPurchaseRecord>,
        visiblePausedItemIds: List<String> = emptyList(),
    ) {
        if (currentEpochOrNull() == null) return
        playBillingSheetLaunched = false
        val resolvedVisible = resolveVisiblePausedItemIds(visiblePausedItemIds)
        when (status) {
            PlayBillingLaunchResult.USER_CANCELED -> updatePurchasePending(false)
            PlayBillingLaunchResult.ALREADY_OWNED -> {
                updatePurchasePending(false)
                reconcileOwnedSubscriptionsInternal(resolvedVisible, reportEmptyAsError = true)
            }
            PlayBillingLaunchResult.UNAVAILABLE -> {
                updatePurchasePending(false)
                publishCheckoutStatus(R.string.quota_checkout_store_unavailable)
            }
            PlayBillingLaunchResult.ERROR -> {
                updatePurchasePending(false)
                publishCheckoutStatus(R.string.quota_checkout_retry_notice)
            }
            PlayBillingLaunchResult.LAUNCHED -> processPlayPurchaseRecords(records, resolvedVisible)
        }
    }

    private enum class SinglePurchaseVerifyOutcome {
        VERIFIED_UNLIMITED,
        ACCOUNT_MISMATCH,
        NOT_UNLOCKED,
        OPTIMISTIC_OFFLINE_HELD,
        EPOCH_ABORTED,
    }

    private suspend fun processPlayPurchaseRecords(
        records: List<PlayPurchaseRecord>,
        visiblePausedItemIds: List<String>,
        silentBackground: Boolean = false,
    ): Boolean {
        val epoch = currentEpochOrNull() ?: return false
        val relevant = records.filter { rec ->
            rec.productIds.any { it in ImmersionPlayProducts.RESTORABLE_PRODUCT_IDS }
        }
        val anyPending = relevant.any { it.pending }
        val purchased = ImmersionPlayProducts.sortEligiblePurchases(relevant)
        if (purchased.isEmpty()) {
            updatePurchasePending(anyPending)
            if (!silentBackground) {
                publishCheckoutStatus(
                    if (anyPending) R.string.quota_checkout_pending
                    else R.string.quota_checkout_no_purchases
                )
            }
            return false
        }
        val expectedBillingId = synchronized(lock) { entitlementCache.billingAccountId }
        var unlockedAny = false
        var sawAccountMismatch = false
        for (record in purchased) {
            val outcome =
                verifySinglePlayPurchaseRecord(
                    epoch = epoch,
                    record = record,
                    expectedBillingId = expectedBillingId,
                    visiblePausedItemIds = visiblePausedItemIds,
                    silentBackground = silentBackground,
                )
            when (outcome) {
                SinglePurchaseVerifyOutcome.EPOCH_ABORTED -> return false
                SinglePurchaseVerifyOutcome.VERIFIED_UNLIMITED -> {
                    unlockedAny = true
                    break
                }
                SinglePurchaseVerifyOutcome.OPTIMISTIC_OFFLINE_HELD -> unlockedAny = true
                SinglePurchaseVerifyOutcome.ACCOUNT_MISMATCH -> sawAccountMismatch = true
                SinglePurchaseVerifyOutcome.NOT_UNLOCKED -> Unit
            }
        }
        if (!unlockedAny && !silentBackground) {
            if (sawAccountMismatch) publishCheckoutStatus(R.string.error_purchase_account_mismatch)
            else if (checkoutStatusRes == null) {
                publishCheckoutStatus(R.string.quota_checkout_no_purchases)
            }
        }
        updatePurchasePending(anyPending && !unlockedAny)
        return unlockedAny
    }

    private suspend fun verifySinglePlayPurchaseRecord(
        epoch: Long,
        record: PlayPurchaseRecord,
        expectedBillingId: String?,
        visiblePausedItemIds: List<String>,
        silentBackground: Boolean,
    ): SinglePurchaseVerifyOutcome {
        if (!isEpochActive(epoch)) return SinglePurchaseVerifyOutcome.EPOCH_ABORTED
        val recordAccountId = record.obfuscatedAccountId?.trim()?.lowercase(Locale.ROOT)
        if (
            recordAccountId != null &&
                expectedBillingId != null &&
                recordAccountId != expectedBillingId
        ) {
            return SinglePurchaseVerifyOutcome.ACCOUNT_MISMATCH
        }
        val strictlyBoundFresh =
            !record.acknowledged &&
                expectedBillingId != null &&
                recordAccountId != null &&
                recordAccountId == expectedBillingId
        if (strictlyBoundFresh) {
            unlockAndDrainInternal(
                offlineJws =
                    OfflineSignedJwsEntitlement(
                        signatureVerified = true,
                        productId = ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID,
                        accountMatchesCurrentUser = true,
                        expiresAtMs = deviceClockMs() + ImmersionQuotaPolicy.OUTAGE_GRACE_MS,
                    ),
                pendingToken = record.purchaseToken,
                visiblePausedItemIds = visiblePausedItemIds,
            )
        }
        val client = billingClient ?: return SinglePurchaseVerifyOutcome.NOT_UNLOCKED
        val syncResult = client.verifyGooglePurchase(record.purchaseToken)
        if (!isEpochActive(epoch)) return SinglePurchaseVerifyOutcome.EPOCH_ABORTED
        applyEntitlementSyncResult(
            result = syncResult,
            visiblePausedItemIds = visiblePausedItemIds,
            submittedToken = record.purchaseToken,
            suppressUiError = silentBackground,
        )
        return when (syncResult) {
            is EntitlementSyncResult.Verified ->
                if (currentEntitlementResolution().hasUnlimitedImmersion)
                    SinglePurchaseVerifyOutcome.VERIFIED_UNLIMITED
                else SinglePurchaseVerifyOutcome.NOT_UNLOCKED
            is EntitlementSyncResult.TransientUnavailable ->
                if (strictlyBoundFresh) SinglePurchaseVerifyOutcome.OPTIMISTIC_OFFLINE_HELD
                else {
                    if (!silentBackground)
                        publishCheckoutStatus(R.string.quota_checkout_retry_notice)
                    SinglePurchaseVerifyOutcome.NOT_UNLOCKED
                }
            is EntitlementSyncResult.AuthoritativeRejected ->
                if (syncResult.code == "purchase_account_mismatch")
                    SinglePurchaseVerifyOutcome.ACCOUNT_MISMATCH
                else SinglePurchaseVerifyOutcome.NOT_UNLOCKED
        }
    }

    internal suspend fun retryPendingPurchaseIfPresent() {
        val epoch = currentEpochOrNull() ?: return
        val pendingToken = synchronized(lock) { entitlementCache.pendingPurchaseToken } ?: return
        val client = billingClient ?: return
        if (isGuestAccount) return
        val result = client.verifyGooglePurchase(pendingToken)
        if (!isEpochActive(epoch)) return
        applyEntitlementSyncResult(
            result = result,
            visiblePausedItemIds = resolveVisiblePausedItemIds(emptyList()),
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
        val rawServerMs = serverClockMs()
        val resolvedVisible = resolveVisiblePausedItemIds(visiblePausedItemIds)
        val result =
            synchronized(lock) {
                val serverMs = resolveObservedServerFloorLocked(nowMs, rawServerMs)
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
                        visiblePausedItemIds = resolvedVisible,
                    )
                if (unlock.unlocked) inFlightReservations.clear()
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
        suppressUiError: Boolean = false,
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
                applyAuthoritativeEntitlementRejection(result.code, suppressUiError)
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
                entitlementCache =
                    entitlementCache.withVerifiedSnapshot(
                        snap = snap,
                        nowMs = nowMs,
                        lastObservedServerMs = persistentState.ringState.lastObservedServerMs,
                        submittedToken = submittedToken,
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
                if (unlock.unlocked) inFlightReservations.clear()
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

    private fun applyTransientOutageGrace(nowMs: Long) {
        isBackendReachable = false
        synchronized(lock) {
            entitlementCache =
                entitlementCache.withTransientOutageGrace(
                    nowMs = nowMs,
                    lastObservedServerMs = persistentState.ringState.lastObservedServerMs,
                )
        }
        persistEntitlementCacheAsync()
        publishSnapshotAsync()
    }

    private fun applyAuthoritativeEntitlementRejection(
        code: String,
        suppressUiError: Boolean = false,
    ) {
        isBackendReachable = true
        synchronized(lock) { entitlementCache = entitlementCache.withAuthoritativeRejection() }
        persistEntitlementCacheAsync()
        publishSnapshotAsync(bumpRevision = true)
        if (!suppressUiError) {
            publishCheckoutStatus(
                when (code) {
                    "purchase_account_mismatch" -> R.string.error_purchase_account_mismatch
                    "purchase_environment_mismatch" -> R.string.error_purchase_environment_mismatch
                    else -> R.string.error_purchase_invalid
                }
            )
        }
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
            val nowMs = deviceClockMs()
            val clock =
                ImmersionQuotaCore.resolveEffectiveClock(
                    nowMs,
                    resolveObservedServerFloorLocked(nowMs, serverClockMs()),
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
            val nowMs = deviceClockMs()
            val (normalized, _) =
                ImmersionQuotaCore.normalizeRingBuffer(
                    persistentState.ringState,
                    nowMs,
                    resolveObservedServerFloorLocked(nowMs, serverClockMs()),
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
            val nowMs = deviceClockMs()
            val (normalized, _) =
                ImmersionQuotaCore.normalizeRingBuffer(
                    persistentState.ringState,
                    nowMs,
                    resolveObservedServerFloorLocked(nowMs, serverClockMs()),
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
            inFlightReservations.clear()
        }
        persistAllSyncIfVaultOpen()
        publishSnapshotSyncIfOnMain()
    }

    /** Atomically wipes local vault keys + in-memory ring/entitlement/trend/backlog state. */
    fun wipeForErasure(trigger: QuotaErasureTrigger): QuotaErasureResult {
        val activeVault: VaultStore?
        val clientToClose: ImmersionBillingClient?
        val result: QuotaErasureResult
        val closeBilling = trigger != QuotaErasureTrigger.DEVICE_REPLACEMENT
        synchronized(lock) {
            sessionEpoch++
            activeVault = vault
            result = ImmersionQuotaCore.wipeOnAccountErasure(trigger)
            persistentState = result.clearedState
            entitlementCache = CachedEntitlementState()
            inFlightReservations.clear()
            dailySurfaceMaskDay = -1L
            dailySurfacesUsed.clear()
            hasRecentErrorOrFailure = false
            checkoutOpenedFromPauseWave = false
            playBillingSheetLaunched = false
            isBackendReachable = true
            if (closeBilling) {
                clientToClose = billingClient
                billingClient = null
            } else {
                clientToClose = null
            }
        }
        clientToClose?.close()
        if (activeVault != null) {
            runCatching { ImmersionQuotaStore.wipeAll(activeVault, trigger) }
        }
        ServerClock.shared.reset()
        runOnMainImmediate {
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
            sessionEpoch++
            inFlightReservations.clear()
            clientToClose = billingClient
            billingClient = null
            vault = null
            boundAccountId = null
        }
        ImmersionQuotaStore.unregisterController(this)
        drainListeners.clear()
        visiblePausedProviders.clear()
        clientToClose?.close()
        scope.cancel()
    }

    private fun currentEpochOrNull(): Long? =
        synchronized(lock) { if (closed) null else sessionEpoch }

    private fun isEpochActive(expectedEpoch: Long): Boolean =
        synchronized(lock) { !closed && sessionEpoch == expectedEpoch }

    /**
     * Prevents cold-offline backward clock ping-pong (`lastObservedServerMs == 0L`): if the user
     * immerses items or syncs entitlements at `T0` and then winds the device clock backward below
     * `T0` while offline, clamps effective time at the observed high-water floor while still
     * flagging `rollbackClamped = true`.
     */
    private fun resolveObservedServerFloorLocked(nowMs: Long, serverMs: Long?): Long? {
        if (serverMs != null) return serverMs
        val maxEntryMs = persistentState.ringState.entries.maxOfOrNull { it.immersedAtMs } ?: 0L
        val localHighWater = maxOf(maxEntryMs, entitlementCache.lastSyncedAtMs)
        return if (
            persistentState.ringState.lastObservedServerMs == 0L &&
                localHighWater > 0L &&
                nowMs < localHighWater
        ) {
            localHighWater
        } else null
    }

    private fun pruneInFlightReservationsLocked(
        normalized: QuotaRingBufferState,
        effectiveNowMs: Long,
    ) {
        if (inFlightReservations.isEmpty()) return
        val counted = normalized.entries.mapTo(HashSet()) { it.itemId }
        val iter = inFlightReservations.entries.iterator()
        while (iter.hasNext()) {
            val (id, reservedAt) = iter.next()
            if (id in counted || (effectiveNowMs - reservedAt) >= RESERVATION_TTL_MS) {
                iter.remove()
            }
        }
    }

    private fun withOtherInFlightReservationsLocked(
        normalized: QuotaRingBufferState,
        currentCleanId: String?,
    ): QuotaRingBufferState {
        if (inFlightReservations.isEmpty()) return normalized
        val others =
            inFlightReservations.entries
                .filter { (id, _) -> id != currentCleanId }
                .mapIndexed { idx, (_, ts) ->
                    QuotaRingEntry(
                        itemId = "$RESERVATION_ENTRY_PREFIX$idx",
                        surface = ImmersionCountableSurface.CHAT_MESSAGE,
                        immersedAtMs = ts,
                    )
                }
        if (others.isEmpty()) return normalized
        val combined =
            (normalized.entries + others).takeLast(ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT)
        return normalized.copy(entries = combined)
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

    private fun buildDeferredBacklogDecision(
        normalized: QuotaRingBufferState,
        clock: co.fallsoft.vipi.quota.EffectiveQuotaClock,
    ): QuotaEvaluationDecision {
        val used = normalized.entries.size
        val rem = (ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT - used).coerceAtLeast(0)
        val nextSlot =
            if (used >= ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT)
                normalized.entries
                    .minOfOrNull { it.immersedAtMs }
                    ?.plus(ImmersionQuotaPolicy.ROLLING_WINDOW_MS)
            else null
        return QuotaEvaluationDecision(
            outcome = QuotaEvaluationOutcome.SILENT_PAUSE,
            reason = "paused_backlog_waits_for_explicit_intent",
            chargedUnits = 0,
            usedInWindow = used,
            remainingFreeInWindow = rem,
            nextSlotAvailableAtMs = nextSlot,
            effectiveNowMs = clock.effectiveNowMs,
            rollbackClamped = clock.rollbackClamped,
            showVisibleMeter = ImmersionQuotaPolicy.SHOW_VISIBLE_METER,
            shouldPresentCheckoutSheet = false,
            showSubtlePausedGlyph = normalized.checkoutDismissedInPauseWave,
            showFakeFailureOrMissingModelCopy = false,
            keepReadableInSourceLanguage = true,
            updatedState = normalized,
        )
    }

    private fun stripReservationEntries(
        evaluated: QuotaEvaluationDecision
    ): QuotaEvaluationDecision {
        val committed =
            evaluated.updatedState.entries.filterNot {
                it.itemId.startsWith(RESERVATION_ENTRY_PREFIX)
            }
        val ring = evaluated.updatedState.copy(entries = committed)
        return evaluated.copy(
            usedInWindow = committed.size,
            remainingFreeInWindow =
                (ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT - committed.size).coerceAtLeast(0),
            updatedState = ring,
        )
    }

    private fun persistPersistentStateAsync() = enqueueVaultWrite { store ->
        val state = synchronized(lock) { persistentState }
        ImmersionQuotaStore.savePersistentState(store, state)
    }

    private fun persistEntitlementCacheAsync() = enqueueVaultWrite { store ->
        val cache = synchronized(lock) { entitlementCache }
        ImmersionQuotaStore.saveEntitlementCache(store, cache)
    }

    private fun enqueueVaultWrite(write: (VaultStore) -> Unit) {
        val (store, epoch) =
            synchronized(lock) {
                val activeVault = vault ?: return
                if (closed) return
                activeVault to sessionEpoch
            }
        scope.launch(ioDispatcher) {
            persistenceMutex.withLock {
                val stillValid =
                    synchronized(lock) { !closed && sessionEpoch == epoch && vault === store }
                if (!stillValid) return@withLock
                try {
                    write(store)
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

    private fun runOnMainImmediate(action: () -> Unit) {
        if (!mainDispatcher.isDispatchNeeded(kotlin.coroutines.EmptyCoroutineContext)) action()
        else scope.launch(mainDispatcher) { action() }
    }

    private fun publishSnapshotAsync(bumpRevision: Boolean = false) {
        val snap = computeUiSnapshot()
        runOnMainImmediate { applyUiSnapshot(snap, bumpRevision) }
    }

    private fun publishSnapshotSyncIfOnMain() = publishSnapshotAsync(bumpRevision = true)

    private data class QuotaUiSnapshot(
        val unlimited: Boolean,
        val tier: SubscriptionEntitlementTier,
        val pausedIds: Set<String>,
        val dismissedInWave: Boolean,
    )

    private fun computeUiSnapshot(): QuotaUiSnapshot =
        synchronized(lock) {
            val nowMs = deviceClockMs()
            val clock =
                ImmersionQuotaCore.resolveEffectiveClock(
                    nowMs,
                    resolveObservedServerFloorLocked(nowMs, serverClockMs()),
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
        runOnMainImmediate {
            applyUiSnapshot(snap, bumpRevision = false)
            checkoutSheetVisible = visible
            checkoutStatusRes = statusRes
        }
    }

    private fun publishCheckoutStatus(resId: Int?) = runOnMainImmediate {
        checkoutStatusRes = resId
    }

    private fun updateCheckoutBusy(busy: Boolean) = runOnMainImmediate { checkoutBusy = busy }

    private fun updatePurchasePending(pending: Boolean) = runOnMainImmediate {
        checkoutPurchasePending = pending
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
        private const val RESERVATION_TTL_MS = 120_000L
        private const val RESERVATION_ENTRY_PREFIX = "__inflight_quota_rsv__:"

        private fun defaultMonoMs(): Long =
            runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L).takeIf { it > 0L }
                ?: (System.nanoTime() / 1_000_000L)

        fun photoOcrItemId(attachmentId: String): String =
            ImmersionQuotaStore.photoOcrItemId(attachmentId)

        fun browserPageItemId(rawUrl: String): String =
            ImmersionQuotaStore.browserPageItemId(rawUrl)
    }
}
