import CryptoKit
import Foundation
import Observation
import VipiCore

/// Ownership: Account-scoped coordinator enforcing the Phase 0 rolling-24h (`100/24h`)
/// immersion quota, monotonic `ServerClock` rollback guard, StoreKit 2 `<30s` checkout &
/// `Transaction.updates` sync, 72h outage grace, and calm behavioral trend advisor.
/// Threading: `@MainActor @Observable`; delegates pure policy rules to `VipiCore`
/// `ImmersionQuotaCore` & `ImmersionTrendAdvisor` and persists strictly inside `MessageVault`.
/// Security: Never logs or exports JWS tokens or quota/trend state into `.vipihistory`;
/// finishes StoreKit 2 transactions only after backend confirmation and wipes atomically on erasure.
@MainActor @Observable final class ImmersionQuotaCoordinator {
    enum CheckoutHostTarget: Equatable, Sendable {
        case root
        case browser
        case photoViewer
    }

    private final class WeakInstance {
        weak var value: ImmersionQuotaCoordinator?
        init(_ value: ImmersionQuotaCoordinator) { self.value = value }
    }

    private static var activeInstances: [ObjectIdentifier: WeakInstance] = [:]
    private(set) static weak var active: ImmersionQuotaCoordinator?

    private static func registerActive(_ instance: ImmersionQuotaCoordinator) {
        activeInstances = activeInstances.filter { $0.value.value != nil }
        activeInstances[ObjectIdentifier(instance)] = WeakInstance(instance)
        active = instance
    }

    private static func unregisterActive(_ instance: ImmersionQuotaCoordinator) {
        activeInstances.removeValue(forKey: ObjectIdentifier(instance))
        if active === instance {
            active = activeInstances.values.compactMap(\.value).last
        }
    }

    static func wipeAllActiveForErasure(trigger: QuotaErasureTrigger) {
        let instances = activeInstances.values.compactMap(\.value)
        for instance in instances {
            instance.wipeForErasure(trigger: trigger, vault: nil)
        }
        activeInstances.removeAll()
        active = nil
        ServerClock.shared.reset()
    }

    private(set) var ringState = QuotaRingBufferState()
    private(set) var dailyAggregates: [DailyImmersionAggregate] = []
    private(set) var trendBackoff = TrendBackoffState()
    private(set) var entitlementCache = EntitlementCacheRecord()
    private(set) var prefetchedProduct: StoreKitProductSnapshot?
    private(set) var isPrefetchingProduct = false
    private(set) var isPurchasing = false
    private(set) var isRestoring = false
    private(set) var isBackendReachable = true
    private(set) var checkoutError: String?
    var checkoutPresented = false
    var checkoutHostTarget: CheckoutHostTarget = .root
    private(set) var checkoutOpenedFromPauseWave = false
    private(set) var entitlementRevision = 0
    private(set) var stateRevision = 0
    private(set) var lastDrainedItemIds: [String] = []
    private(set) var isGuestAccount = false

    @ObservationIgnored private weak var vault: MessageVault?
    @ObservationIgnored private var accountID: UUID?
    @ObservationIgnored private var transport: (any ChatTransport)?
    @ObservationIgnored private let storeKit: any ImmersionStoreKitDriver
    @ObservationIgnored private let serverClock: ServerClock
    @ObservationIgnored private let nowProvider: @Sendable () -> Int64
    @ObservationIgnored private let sessionId: String
    @ObservationIgnored private var transactionUpdatesTask: Task<Void, Never>?
    @ObservationIgnored private var prefetchTask: Task<Void, Never>?
    @ObservationIgnored private var pendingFinishActions: [String: @Sendable () async -> Void] = [:]
    @ObservationIgnored private var daySurfaceSets: [Int64: Set<ImmersionCountableSurface>] = [:]
    @ObservationIgnored private var unlockObservers: [UUID: @MainActor ([String]) -> Void] = [:]
    @ObservationIgnored private var shouldAbortVaultIO: @Sendable () -> Bool = { false }
    @ObservationIgnored private var hasPendingVaultPersist = false

    init(
        storeKit: any ImmersionStoreKitDriver = LiveStoreKit2Driver(),
        serverClock: ServerClock = .shared,
        nowProvider: @escaping @Sendable () -> Int64 = { ServerClock.wallNowMs() },
        sessionId: String = UUID().uuidString
    ) {
        self.storeKit = storeKit
        self.serverClock = serverClock
        self.nowProvider = nowProvider
        self.sessionId = sessionId
    }

    var effectiveClock: EffectiveQuotaClock {
        ImmersionQuotaCore.resolveEffectiveClock(
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs(),
            lastObservedServerMs: ringState.lastObservedServerMs,
            existingEntries: ringState.entries
        )
    }

    var effectiveNowMs: Int64 { effectiveClock.effectiveNowMs }

    var entitlementResolution: EntitlementResolution {
        ImmersionQuotaCore.resolveEntitlement(
            ctx: entitlementCache.evaluationContext(platform: .ios, isBackendReachable: isBackendReachable),
            effectiveNowMs: effectiveNowMs
        )
    }

    var hasUnlimitedImmersion: Bool { entitlementResolution.hasUnlimitedImmersion }

    var showsSubtlePausedGlyph: Bool {
        !hasUnlimitedImmersion && ringState.checkoutDismissedInPauseWave
    }

    var normalizedUsedCount: Int {
        let (normalized, _) = ImmersionQuotaCore.normalizeRingBuffer(
            state: ringState,
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs()
        )
        return normalized.entries.count
    }

    var persistentState: QuotaPersistentState {
        QuotaPersistentState(
            version: ImmersionQuotaPolicy.schemaVersion,
            ringState: ringState,
            dailyAggregates: dailyAggregates,
            trendBackoff: trendBackoff
        )
    }

    func bind(
        vault: MessageVault,
        accountID: UUID,
        transport: (any ChatTransport)?,
        isGuest: Bool = false,
        shouldAbortVaultIO: @escaping @Sendable () -> Bool = { false },
        startStoreKit: Bool = true
    ) {
        self.vault = vault
        self.accountID = accountID
        self.transport = transport
        self.isGuestAccount = isGuest
        self.shouldAbortVaultIO = shouldAbortVaultIO
        self.hasPendingVaultPersist = false
        let loaded = ImmersionQuotaVaultStore.load(from: vault, shouldAbort: shouldAbortVaultIO)
        let (normalized, clock) = ImmersionQuotaCore.normalizeRingBuffer(
            state: loaded.persistentState.ringState,
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs()
        )
        ringState = normalized
        dailyAggregates = loaded.persistentState.dailyAggregates
        trendBackoff = loaded.persistentState.trendBackoff
        entitlementCache = loaded.entitlementCache
        if entitlementCache.accountCreatedAtMs <= 0 {
            entitlementCache.accountCreatedAtMs = clock.effectiveNowMs
            persistState()
        }
        Self.registerActive(self)
        stateRevision += 1
        entitlementRevision += 1
        if startStoreKit {
            startTransactionUpdatesListener()
            prefetchTask?.cancel()
            prefetchTask = Task { @MainActor [weak self] in
                await self?.prefetchAnnualProduct()
            }
        }
    }

    func updateGuestState(_ isGuest: Bool) {
        isGuestAccount = isGuest
    }

    func setBackendReachable(_ reachable: Bool) {
        if isBackendReachable != reachable {
            isBackendReachable = reachable
            entitlementRevision += 1
        }
    }

    func seedAccountCreatedAtForTesting(_ createdAtMs: Int64) {
        entitlementCache.accountCreatedAtMs = createdAtMs
        persistState()
    }

    func closeSession() {
        transactionUpdatesTask?.cancel()
        transactionUpdatesTask = nil
        prefetchTask?.cancel()
        prefetchTask = nil
        pendingFinishActions.removeAll()
        unlockObservers.removeAll()
        checkoutPresented = false
        checkoutOpenedFromPauseWave = false
        checkoutError = nil
        hasPendingVaultPersist = false
        shouldAbortVaultIO = { false }
        vault = nil
        transport = nil
        accountID = nil
        Self.unregisterActive(self)
    }

    func flushPendingVaultPersistIfNeeded() {
        guard hasPendingVaultPersist, !shouldAbortVaultIO() else { return }
        persistState()
    }

    @discardableResult
    func wipeForErasure(trigger: QuotaErasureTrigger, vault overrideVault: MessageVault? = nil) -> QuotaErasureResult {
        transactionUpdatesTask?.cancel()
        transactionUpdatesTask = nil
        prefetchTask?.cancel()
        prefetchTask = nil
        pendingFinishActions.removeAll()
        daySurfaceSets.removeAll()
        let result: QuotaErasureResult
        if let targetVault = overrideVault ?? vault,
            let wiped = try? ImmersionQuotaVaultStore.wipeAll(in: targetVault, trigger: trigger)
        {
            result = wiped
        } else {
            result = ImmersionQuotaCore.wipeOnAccountErasure(trigger: trigger)
        }
        ringState = result.clearedState.ringState
        dailyAggregates = result.clearedState.dailyAggregates
        trendBackoff = result.clearedState.trendBackoff
        entitlementCache = EntitlementCacheRecord()
        checkoutPresented = false
        checkoutOpenedFromPauseWave = false
        checkoutError = nil
        lastDrainedItemIds = []
        serverClock.reset()
        stateRevision += 1
        entitlementRevision += 1
        return result
    }

    func addUnlockObserver(_ observer: @escaping @MainActor ([String]) -> Void) -> UUID {
        let id = UUID()
        unlockObservers[id] = observer
        return id
    }

    func removeUnlockObserver(_ id: UUID) {
        unlockObservers.removeValue(forKey: id)
    }

    // MARK: - Canonical Item Identifiers

    func photoOcrItemId(for attachmentID: String) -> String {
        let trimmed = attachmentID.trimmingCharacters(in: .whitespacesAndNewlines)
        let candidate = "photo:\(trimmed)"
        if ImmersionQuotaCore.sanitizeItemId(candidate) != nil {
            return candidate
        }
        return "photo:\(Self.shortHexDigest(trimmed))"
    }

    func browserPageItemId(for url: URL) -> String {
        var components = URLComponents(url: url, resolvingAgainstBaseURL: false)
        components?.fragment = nil
        let scheme = (components?.scheme ?? "https").lowercased()
        let host = (components?.host ?? "").lowercased()
        let path = components?.percentEncodedPath ?? ""
        let query = components?.percentEncodedQuery.map { "?\($0)" } ?? ""
        let canonical = "\(scheme)://\(host)\(path)\(query)"
        let digest =
            vault?.opaqueID(scope: "immersion-browser-page-v1", value: canonical).prefix(32).description
            ?? Self.shortHexDigest(canonical)
        return "browser:\(digest)"
    }

    // MARK: - Counting & Silent Pause Evaluation

    func isPausedBacklogItem(_ itemId: String) -> Bool {
        guard let clean = ImmersionQuotaCore.sanitizeItemId(itemId) else { return false }
        let (normalized, _) = ImmersionQuotaCore.normalizeRingBuffer(
            state: ringState,
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs()
        )
        return normalized.pausedBacklogItemIds.contains(clean)
    }

    func isAlreadyCountedInWindow(_ itemId: String) -> Bool {
        guard let clean = ImmersionQuotaCore.sanitizeItemId(itemId) else { return false }
        let (normalized, _) = ImmersionQuotaCore.normalizeRingBuffer(
            state: ringState,
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs()
        )
        return normalized.entries.contains { $0.itemId == clean }
    }

    /// Evaluates whether translation may proceed BEFORE invoking an on-device model.
    /// Does not charge `+1` until `commitSuccessfulImmersion` succeeds (guaranteeing translation
    /// failures and missing models charge `0`), while immediately committing silent-pause state
    /// and opening pre-fetched checkout on explicit user pulls at `101+`.
    @discardableResult
    func preCheckBeforeTranslation(
        event: ImmersionInteractionEvent,
        itemId: String,
        isExplicitUserIntent: Bool = false,
        bypassPauseWaveSuppression: Bool = false,
        hostTarget: CheckoutHostTarget = .root
    ) -> QuotaEvaluationDecision {
        let request = QuotaEvaluationRequest(
            event: event,
            itemId: itemId,
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs(),
            isExplicitUserIntent: isExplicitUserIntent,
            bypassPauseWaveSuppression: bypassPauseWaveSuppression,
            entitlement: entitlementCache.evaluationContext(
                platform: .ios,
                isBackendReachable: isBackendReachable
            )
        )
        let decision = ImmersionQuotaCore.evaluate(state: ringState, request: request)
        switch decision.outcome {
        case .silentPause:
            ringState = decision.updatedState
            persistState()
            stateRevision += 1
        case .openPrefetchedCheckout:
            ringState = decision.updatedState
            persistState()
            stateRevision += 1
            openCheckout(fromPauseWave: true, hostTarget: hostTarget)
        case .allowUnlimitedEntitled:
            if ringState != decision.updatedState {
                ringState = decision.updatedState
                persistState()
                stateRevision += 1
            }
        case .allowAndCount, .allowAlreadyCounted, .allowFreeExempt, .honestModelOrFailureNotice:
            break
        }
        return decision
    }

    /// Commits `+1` unique immersion AFTER on-device translation succeeds, updating both the
    /// rolling 24h ring buffer and local behavioral trend numeric aggregates.
    @discardableResult
    func commitSuccessfulImmersion(
        event: ImmersionInteractionEvent,
        itemId: String,
        isExplicitUserIntent: Bool = false
    ) -> QuotaEvaluationDecision {
        let request = QuotaEvaluationRequest(
            event: event,
            itemId: itemId,
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs(),
            isExplicitUserIntent: isExplicitUserIntent,
            bypassPauseWaveSuppression: false,
            entitlement: entitlementCache.evaluationContext(
                platform: .ios,
                isBackendReachable: isBackendReachable
            )
        )
        let decision = ImmersionQuotaCore.evaluate(state: ringState, request: request)
        ringState = decision.updatedState
        if decision.chargedUnits > 0, let surface = event.countableSurface {
            recordCountedAggregate(surface: surface, effectiveNowMs: decision.effectiveNowMs)
        }
        persistState()
        stateRevision += 1
        return decision
    }

    /// Evaluates an explicit user tap on a paused `101+` item. Consumes a reopened rolling-24h
    /// slot cleanly if one expired, or presents the pre-fetched one-sheet checkout otherwise.
    @discardableResult
    func evaluateExplicitPausedTap(
        itemId: String,
        bypassPauseWaveSuppression: Bool = false,
        hostTarget: CheckoutHostTarget = .root
    ) -> QuotaEvaluationDecision {
        let request = QuotaEvaluationRequest(
            event: .explicitImmersionIntentOnPaused,
            itemId: itemId,
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs(),
            isExplicitUserIntent: true,
            bypassPauseWaveSuppression: bypassPauseWaveSuppression,
            entitlement: entitlementCache.evaluationContext(
                platform: .ios,
                isBackendReachable: isBackendReachable
            )
        )
        let decision = ImmersionQuotaCore.evaluate(state: ringState, request: request)
        ringState = decision.updatedState
        if decision.chargedUnits > 0 {
            recordCountedAggregate(surface: .chatMessage, effectiveNowMs: decision.effectiveNowMs)
        }
        persistState()
        stateRevision += 1
        if decision.shouldPresentCheckoutSheet {
            openCheckout(fromPauseWave: true, hostTarget: hostTarget)
        }
        return decision
    }

    /// Records strictly exempt interactions (`0` quota charge) and updates behavioral gesture depth.
    @discardableResult
    func recordExemptInteraction(_ event: ImmersionInteractionEvent) -> QuotaEvaluationDecision {
        let request = QuotaEvaluationRequest(
            event: event,
            itemId: nil,
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs(),
            isExplicitUserIntent: false,
            bypassPauseWaveSuppression: false,
            entitlement: entitlementCache.evaluationContext(
                platform: .ios,
                isBackendReachable: isBackendReachable
            )
        )
        let decision = ImmersionQuotaCore.evaluate(state: ringState, request: request)
        if decision.outcome == .allowFreeExempt {
            recordGestureAggregate(event: event, effectiveNowMs: decision.effectiveNowMs)
            persistState()
        }
        return decision
    }

    // MARK: - Checkout Sheet & StoreKit 2 Lifecycle

    func openCheckout(fromPauseWave: Bool, hostTarget: CheckoutHostTarget = .root) {
        checkoutError = nil
        checkoutOpenedFromPauseWave = fromPauseWave
        checkoutHostTarget = hostTarget
        checkoutPresented = true
        if prefetchedProduct == nil && !isPrefetchingProduct {
            Task { @MainActor [weak self] in
                await self?.prefetchAnnualProduct()
            }
        }
    }

    func dismissCheckout() {
        if checkoutOpenedFromPauseWave && !hasUnlimitedImmersion {
            ringState = ImmersionQuotaCore.recordPauseCheckoutDismissal(ringState)
            persistState()
            stateRevision += 1
        }
        checkoutPresented = false
        checkoutOpenedFromPauseWave = false
        checkoutError = nil
    }

    func checkoutValidationCandidate(
        estimatedOpenLatencyMs: Int64 = 120,
        regionPermitsDirectWebBillingLink: Bool = false
    ) -> CheckoutSheetCandidate {
        let displayPrice = prefetchedProduct?.displayPrice ?? ""
        return CheckoutSheetCandidate(
            productId: prefetchedProduct?.productId ?? ImmersionQuotaPolicy.annualProductId,
            googlePlayBasePlanId: ImmersionQuotaPolicy.googlePlayBasePlanId,
            isProductPrefetched: prefetchedProduct != nil,
            estimatedOpenLatencyMs: estimatedOpenLatencyMs,
            storefrontLocalizedAnnualPrice: displayPrice,
            hasFreeTrialOffer: prefetchedProduct?.hasFreeTrial ?? false,
            annualFontSizePt: 20.0,
            annualFontWeight: 700,
            monthlyEquivShown: prefetchedProduct?.monthlyEquivalentDisplayPrice != nil,
            monthlyEquivFontSizePt: 13.0,
            monthlyEquivFontWeight: 400,
            hasRestorePurchasesAction: true,
            hasTermsAndPrivacyLinks: true,
            hasNotNowDismissAction: true,
            showsDirectWebBillingLink: false,
            regionPermitsDirectWebBillingLink: regionPermitsDirectWebBillingLink
        )
    }

    func prefetchAnnualProduct() async {
        guard !isPrefetchingProduct else { return }
        isPrefetchingProduct = true
        defer { isPrefetchingProduct = false }
        if let fetched = try? await storeKit.fetchAnnualProduct() {
            prefetchedProduct = fetched
        }
    }

    func startTransactionUpdatesListener() {
        guard transactionUpdatesTask == nil else { return }
        transactionUpdatesTask = storeKit.observeTransactionUpdates { [weak self] tx in
            await self?.handleTransactionUpdate(tx)
        }
    }

    func refreshEntitlements() async {
        if let transport, !isGuestAccount {
            do {
                let snapshot: EntitlementSnapshotPayload = try await transport.request("GET", "/v1/entitlements")
                isBackendReachable = true
                applyBackendSnapshot(snapshot)
                if let pendingJws = entitlementCache.pendingSyncJws {
                    await retryPendingServerSync(jws: pendingJws)
                }
            } catch is CancellationError {
                return
            } catch {
                if VipiErrorCopy.isTransientBillingOutage(error) {
                    isBackendReachable = false
                    entitlementRevision += 1
                }
            }
        }
        await reconcileStoreKitCurrentEntitlements(visiblePausedItemIds: [])
    }

    @discardableResult
    func purchaseAnnual(visiblePausedItemIds: [String] = []) async -> Bool {
        guard !isPurchasing else { return false }
        guard !isGuestAccount, let token = entitlementCache.appAccountToken ?? accountID else {
            checkoutError = String(localized: "Save your account before subscribing.")
            return false
        }
        isPurchasing = true
        checkoutError = nil
        defer { isPurchasing = false }

        do {
            let outcome = try await storeKit.purchaseAnnual(appAccountToken: token)
            switch outcome {
            case .verified(let tx):
                return await acceptAndSyncTransaction(
                    tx,
                    visiblePausedItemIds: visiblePausedItemIds,
                    closeCheckoutOnUnlock: true
                )
            case .unverified:
                checkoutError = String(localized: "We couldn’t verify your App Store purchase. Please try again.")
                return false
            case .cancelled:
                return false
            case .pending:
                checkoutError = String(localized: "Your purchase is waiting for Apple approval.")
                return false
            case .productUnavailable:
                checkoutError = String(localized: "Subscription pricing isn’t available right now. Please try again.")
                return false
            }
        } catch is CancellationError {
            return false
        } catch {
            checkoutError = String(localized: "We couldn’t finish your purchase. Please try again.")
            return false
        }
    }

    @discardableResult
    func restorePurchases(visiblePausedItemIds: [String] = []) async -> Bool {
        guard !isRestoring else { return false }
        isRestoring = true
        checkoutError = nil
        defer { isRestoring = false }

        do {
            try await storeKit.syncAppStore()
        } catch is CancellationError {
            return false
        } catch {
            checkoutError = String(localized: "We couldn’t check App Store purchases right now. Please try again.")
            return false
        }

        await reconcileStoreKitCurrentEntitlements(visiblePausedItemIds: visiblePausedItemIds)
        if !hasUnlimitedImmersion {
            await refreshEntitlements()
        }
        if hasUnlimitedImmersion {
            _ = triggerUnlockAndDrain(visiblePausedItemIds: visiblePausedItemIds)
            checkoutPresented = false
            checkoutOpenedFromPauseWave = false
            return true
        }
        checkoutError = String(localized: "No active unlimited immersion subscription was found for this account.")
        return false
    }

    func handleTransactionUpdate(_ tx: StoreKitVerifiedTransaction) async {
        _ = await acceptAndSyncTransaction(
            tx,
            visiblePausedItemIds: [],
            closeCheckoutOnUnlock: false
        )
    }

    // MARK: - Behavioral Trend Advisor (Calm Idle Break Only)

    func evaluateCalmTrendPrompt(
        isCalmIdleBreak: Bool,
        isMidConversation: Bool,
        isDowntimeOrAloneTimeActive: Bool,
        isOnboardingActive: Bool,
        isAccountDeletionInProgress: Bool,
        hasRecentErrorOrFailure: Bool
    ) -> TrendPromptDecision {
        let context = TrendPromptContext(
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs(),
            lastObservedServerMs: ringState.lastObservedServerMs,
            accountCreatedAtMs: entitlementCache.accountCreatedAtMs,
            currentSessionId: sessionId,
            platform: .ios,
            isSignedIn: accountID != nil,
            isGuest: isGuestAccount,
            hasUnlimitedEntitlement: hasUnlimitedImmersion,
            isCalmIdleBreak: isCalmIdleBreak,
            isMidConversation: isMidConversation,
            isDowntimeOrAloneTimeActive: isDowntimeOrAloneTimeActive,
            isOnboardingActive: isOnboardingActive,
            isAccountDeletionInProgress: isAccountDeletionInProgress,
            hasRecentErrorOrFailure: hasRecentErrorOrFailure
        )
        return ImmersionTrendAdvisor.evaluateCalmPrompt(
            dailyAggregates: dailyAggregates,
            backoffState: trendBackoff,
            context: context
        )
    }

    @discardableResult
    func respondToTrendPrompt(
        _ response: TrendPromptResponse,
        hostTarget: CheckoutHostTarget = .root
    ) -> TrendPromptResponseOutcome {
        let outcome = ImmersionTrendAdvisor.recordPromptResponse(
            backoffState: trendBackoff,
            response: response,
            effectiveNowMs: effectiveNowMs,
            sessionId: sessionId
        )
        trendBackoff = outcome.updatedBackoff
        persistState()
        stateRevision += 1
        if outcome.opensPrefetchedCheckout {
            openCheckout(fromPauseWave: false, hostTarget: hostTarget)
        }
        return outcome
    }

    /// Test/setup helper for deterministic aggregate persistence verification.
    func replaceDailyAggregatesForTesting(_ aggregates: [DailyImmersionAggregate]) {
        dailyAggregates = aggregates
        persistState()
        stateRevision += 1
    }

    // MARK: - Private Reconciliation & Persistence Helpers

    private func observedServerMs() -> Int64? {
        let wall = nowProvider()
        let clockNow = serverClock.effectiveServerNowMs(localWallMs: wall)
        if clockNow != wall {
            return clockNow
        }
        return nil
    }

    private func matchesCurrentAccount(_ token: UUID?) -> Bool {
        guard let token else { return true }
        if let expected = entitlementCache.appAccountToken, token == expected { return true }
        if let accountID, token == accountID { return true }
        return false
    }

    private func reconcileStoreKitCurrentEntitlements(visiblePausedItemIds: [String]) async {
        let transactions = await storeKit.currentEntitlementTransactions()
        guard !transactions.isEmpty else { return }
        let sorted = transactions.sorted { $0.expiresAtMs > $1.expiresAtMs }
        for tx in sorted {
            if await acceptAndSyncTransaction(
                tx,
                visiblePausedItemIds: visiblePausedItemIds,
                closeCheckoutOnUnlock: false
            ) {
                return
            }
        }
    }

    @discardableResult
    private func acceptAndSyncTransaction(
        _ tx: StoreKitVerifiedTransaction,
        visiblePausedItemIds: [String],
        closeCheckoutOnUnlock: Bool
    ) async -> Bool {
        let accountMatches = matchesCurrentAccount(tx.appAccountToken)
        let candidateJws = OfflineSignedJwsEntitlement(
            signatureVerified: tx.signatureVerified,
            productId: tx.productId,
            accountMatchesCurrentUser: accountMatches,
            expiresAtMs: tx.expiresAtMs,
            revokedAtMs: tx.revokedAtMs
        )

        if tx.revokedAtMs != nil {
            entitlementCache.offlineSignedJws = candidateJws
            entitlementCache.backendExplicitlyRevoked = true
            entitlementCache.backendTier = .free
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            persistState()
            entitlementRevision += 1
            if await syncAppleJwsToBackend(jws: tx.jwsRepresentation) == .synced {
                await tx.finishAction()
            }
            return false
        }

        let probeContext = EntitlementEvaluationContext(
            platform: .ios,
            backendTier: .free,
            backendExpiresAtMs: nil,
            outageGraceUntilMs: nil,
            isBackendReachable: isBackendReachable,
            backendExplicitlyRevoked: false,
            offlineSignedJws: candidateJws
        )
        let resolution = ImmersionQuotaCore.resolveEntitlement(
            ctx: probeContext,
            effectiveNowMs: effectiveNowMs
        )
        guard resolution.hasUnlimitedImmersion else {
            checkoutError = Self.denialCopy(for: resolution.reason)
            return false
        }

        // Immediately unlock locally via verified StoreKit 2 JWS and drain paused backlog (<30s UX).
        let preUnlockRingState = ringState
        entitlementCache.offlineSignedJws = candidateJws
        entitlementCache.backendExplicitlyRevoked = false
        entitlementCache.pendingSyncJws = tx.jwsRepresentation
        entitlementCache.pendingSyncTransactionId = tx.transactionId
        pendingFinishActions[tx.transactionId] = tx.finishAction
        persistState()
        entitlementRevision += 1

        _ = triggerUnlockAndDrain(visiblePausedItemIds: visiblePausedItemIds)
        if closeCheckoutOnUnlock {
            checkoutPresented = false
            checkoutOpenedFromPauseWave = false
        }

        switch await syncAppleJwsToBackend(jws: tx.jwsRepresentation) {
        case .synced:
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            persistState()
            if let finish = pendingFinishActions.removeValue(forKey: tx.transactionId) {
                await finish()
            }
            return true
        case .transientOutage:
            // Verified JWS remains unlocked locally under 72h outage grace; transaction stays
            // unfinished so StoreKit 2 / foreground refresh completes server sync cleanly.
            isBackendReachable = false
            entitlementRevision += 1
            return true
        case .hardRejected:
            ringState = preUnlockRingState
            entitlementCache.offlineSignedJws = nil
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            pendingFinishActions.removeValue(forKey: tx.transactionId)
            persistState()
            stateRevision += 1
            entitlementRevision += 1
            checkoutError = String(
                localized: "This App Store purchase belongs to a different Vipi account or couldn’t be confirmed."
            )
            return false
        }
    }

    private enum BackendSyncStatus {
        case synced
        case transientOutage
        case hardRejected
    }

    private func syncAppleJwsToBackend(jws: String) async -> BackendSyncStatus {
        guard let transport, !isGuestAccount else { return .transientOutage }
        guard let body = try? JSONSerialization.data(withJSONObject: ["signed_transaction_info": jws]) else {
            return .hardRejected
        }
        do {
            let snapshot: EntitlementSnapshotPayload = try await transport.request(
                "POST",
                "/v1/purchases/apple",
                body: body
            )
            isBackendReachable = true
            applyBackendSnapshot(snapshot)
            return .synced
        } catch is CancellationError {
            return .transientOutage
        } catch {
            if VipiErrorCopy.isHardBillingPurchaseRejection(error) {
                return .hardRejected
            }
            return .transientOutage
        }
    }

    private func retryPendingServerSync(jws: String) async {
        let status = await syncAppleJwsToBackend(jws: jws)
        switch status {
        case .synced:
            let txId = entitlementCache.pendingSyncTransactionId
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            persistState()
            if let txId, let finish = pendingFinishActions.removeValue(forKey: txId) {
                await finish()
            }
        case .hardRejected:
            entitlementCache.offlineSignedJws = nil
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            persistState()
            entitlementRevision += 1
        case .transientOutage:
            break
        }
    }

    private func applyBackendSnapshot(_ snapshot: EntitlementSnapshotPayload) {
        let wasEntitled = hasUnlimitedImmersion
        let resolved = snapshot.resolve(nowMs: nowProvider())
        if let serverMs = resolved.serverNowMs, serverMs > ringState.lastObservedServerMs {
            let (normalized, _) = ImmersionQuotaCore.normalizeRingBuffer(
                state: ringState,
                deviceNowMs: nowProvider(),
                serverObservedMs: serverMs
            )
            ringState = normalized
        }
        entitlementCache.backendTier = resolved.tier
        entitlementCache.backendExpiresAtMs = resolved.expiresAtMs
        entitlementCache.outageGraceUntilMs = resolved.outageGraceUntilMs
        entitlementCache.backendExplicitlyRevoked = resolved.explicitlyRevoked
        entitlementCache.lastSyncedAtMs = resolved.serverNowMs ?? effectiveNowMs
        if let token = resolved.appAccountToken {
            entitlementCache.appAccountToken = token
        }
        if resolved.explicitlyRevoked {
            entitlementCache.offlineSignedJws = nil
        }
        persistState()
        entitlementRevision += 1
        if !wasEntitled && hasUnlimitedImmersion {
            _ = triggerUnlockAndDrain(visiblePausedItemIds: [])
        }
    }

    @discardableResult
    func triggerUnlockAndDrain(visiblePausedItemIds: [String]) -> QuotaBacklogUnlockResult {
        let result = ImmersionQuotaCore.unlockAndDrainPausedBacklog(
            state: ringState,
            entitlementContext: entitlementCache.evaluationContext(
                platform: .ios,
                isBackendReachable: isBackendReachable
            ),
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs(),
            visiblePausedItemIds: visiblePausedItemIds
        )
        ringState = result.updatedState
        if result.unlocked {
            lastDrainedItemIds = result.drainedItemIds
            persistState()
            stateRevision += 1
            entitlementRevision += 1
            let observers = Array(unlockObservers.values)
            for observer in observers {
                observer(result.drainedItemIds)
            }
        }
        return result
    }

    private func recordCountedAggregate(surface: ImmersionCountableSurface, effectiveNowMs: Int64) {
        let dayIndex = max(0, effectiveNowMs) / ImmersionQuotaPolicy.rollingWindowMs
        var surfaces = daySurfaceSets[dayIndex] ?? []
        surfaces.insert(surface)
        daySurfaceSets[dayIndex] = surfaces
        let isOcrOrBrowser = (surface == .photoOcr || surface == .browserPage) ? 1 : 0
        updateDailyAggregate(dayIndex: dayIndex) { existing in
            DailyImmersionAggregate(
                dayIndex: dayIndex,
                immersedCount: existing.immersedCount + 1,
                audioTapCount: existing.audioTapCount,
                holdRevealCount: existing.holdRevealCount,
                scriptOrDepthToggleCount: existing.scriptOrDepthToggleCount,
                ocrOrBrowserCount: existing.ocrOrBrowserCount + isOcrOrBrowser,
                distinctSurfaceCount: max(existing.distinctSurfaceCount, surfaces.count)
            )
        }
    }

    private func recordGestureAggregate(event: ImmersionInteractionEvent, effectiveNowMs: Int64) {
        let dayIndex = max(0, effectiveNowMs) / ImmersionQuotaPolicy.rollingWindowMs
        switch event {
        case .audioPlaybackTap, .pronunciationTap:
            updateDailyAggregate(dayIndex: dayIndex) { existing in
                DailyImmersionAggregate(
                    dayIndex: dayIndex,
                    immersedCount: existing.immersedCount,
                    audioTapCount: existing.audioTapCount + 1,
                    holdRevealCount: existing.holdRevealCount,
                    scriptOrDepthToggleCount: existing.scriptOrDepthToggleCount,
                    ocrOrBrowserCount: existing.ocrOrBrowserCount,
                    distinctSurfaceCount: existing.distinctSurfaceCount
                )
            }
        case .holdToRevealNative:
            updateDailyAggregate(dayIndex: dayIndex) { existing in
                DailyImmersionAggregate(
                    dayIndex: dayIndex,
                    immersedCount: existing.immersedCount,
                    audioTapCount: existing.audioTapCount,
                    holdRevealCount: existing.holdRevealCount + 1,
                    scriptOrDepthToggleCount: existing.scriptOrDepthToggleCount,
                    ocrOrBrowserCount: existing.ocrOrBrowserCount,
                    distinctSurfaceCount: existing.distinctSurfaceCount
                )
            }
        case .scriptRomanizationToggle, .shallowDeepToggleExisting:
            updateDailyAggregate(dayIndex: dayIndex) { existing in
                DailyImmersionAggregate(
                    dayIndex: dayIndex,
                    immersedCount: existing.immersedCount,
                    audioTapCount: existing.audioTapCount,
                    holdRevealCount: existing.holdRevealCount,
                    scriptOrDepthToggleCount: existing.scriptOrDepthToggleCount + 1,
                    ocrOrBrowserCount: existing.ocrOrBrowserCount,
                    distinctSurfaceCount: existing.distinctSurfaceCount
                )
            }
        default:
            break
        }
    }

    private func updateDailyAggregate(
        dayIndex: Int64,
        mutate: (DailyImmersionAggregate) -> DailyImmersionAggregate
    ) {
        var next = ImmersionTrendAdvisor.pruneHistory(
            dailyAggregates: dailyAggregates,
            currentDayIndex: dayIndex
        )
        if let idx = next.firstIndex(where: { $0.dayIndex == dayIndex }) {
            next[idx] = mutate(next[idx])
        } else {
            next.append(mutate(DailyImmersionAggregate(dayIndex: dayIndex)))
        }
        dailyAggregates = ImmersionTrendAdvisor.pruneHistory(
            dailyAggregates: next,
            currentDayIndex: dayIndex
        )
    }

    private func persistState() {
        guard let vault else { return }
        if shouldAbortVaultIO() {
            hasPendingVaultPersist = true
            return
        }
        do {
            try ImmersionQuotaVaultStore.save(
                persistentState: persistentState,
                entitlementCache: entitlementCache,
                in: vault,
                shouldAbort: shouldAbortVaultIO
            )
            hasPendingVaultPersist = false
        } catch {
            // Defer persistence cleanly when background suspension aborts vault I/O (`0xdead10cc` guard).
            hasPendingVaultPersist = true
            _ = error
        }
    }

    private static func denialCopy(for reason: String) -> String {
        switch reason {
        case "jws_account_mismatch":
            return String(localized: "This App Store purchase belongs to a different Vipi account.")
        case "entitlement_revoked":
            return String(localized: "This subscription was refunded or canceled.")
        default:
            return String(localized: "We couldn’t verify your App Store purchase. Please try again.")
        }
    }

    private static func shortHexDigest(_ raw: String) -> String {
        SHA256.hash(data: Data(raw.utf8)).prefix(16).map { String(format: "%02x", $0) }.joined()
    }
}
