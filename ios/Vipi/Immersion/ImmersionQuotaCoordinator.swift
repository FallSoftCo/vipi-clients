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
        case shareSheet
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

    private struct InFlightReservation: Equatable, Sendable {
        let surface: ImmersionCountableSurface
        let reservedAtMs: Int64
    }

    private static let reservationStaleTtlMs: Int64 = 60_000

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
    @ObservationIgnored private var inFlightReservations: [String: InFlightReservation] = [:]
    @ObservationIgnored private var inFlightSyncTransactionIds: Set<String> = []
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
        inFlightReservations.removeAll()
        inFlightSyncTransactionIds.removeAll()
        daySurfaceSets.removeAll()
        for entry in normalized.entries {
            let dayIndex = max(0, entry.immersedAtMs) / ImmersionQuotaPolicy.rollingWindowMs
            daySurfaceSets[dayIndex, default: []].insert(entry.surface)
        }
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
        flushPendingVaultPersistIfNeeded()
        transactionUpdatesTask?.cancel()
        transactionUpdatesTask = nil
        prefetchTask?.cancel()
        prefetchTask = nil
        pendingFinishActions.removeAll()
        inFlightReservations.removeAll()
        inFlightSyncTransactionIds.removeAll()
        daySurfaceSets.removeAll()
        unlockObservers.removeAll()
        ringState = QuotaRingBufferState()
        dailyAggregates = []
        trendBackoff = TrendBackoffState()
        entitlementCache = EntitlementCacheRecord()
        lastDrainedItemIds = []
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
        inFlightReservations.removeAll()
        inFlightSyncTransactionIds.removeAll()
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
        let canonical: String
        if var components = URLComponents(url: url, resolvingAgainstBaseURL: false),
            let host = components.host, !host.isEmpty
        {
            components.fragment = nil
            let scheme = (components.scheme ?? "https").lowercased()
            let lowerHost = host.lowercased()
            let path = components.percentEncodedPath
            let query = components.percentEncodedQuery.map { "?\($0)" } ?? ""
            canonical = "\(scheme)://\(lowerHost)\(path)\(query)"
        } else {
            canonical =
                url.absoluteString
                .split(separator: "#", maxSplits: 1, omittingEmptySubsequences: false)
                .first.map(String.init) ?? url.absoluteString
        }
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
    /// Reserves an in-flight slot so parallel translations racing on slot #100 cannot exceed the
    /// `100/24h` cap, while releasing reservations on failure/cancel so failed models charge `0`.
    @discardableResult
    func preCheckBeforeTranslation(
        event: ImmersionInteractionEvent,
        itemId: String,
        isExplicitUserIntent: Bool = false,
        bypassPauseWaveSuppression: Bool = false,
        hostTarget: CheckoutHostTarget = .root
    ) -> QuotaEvaluationDecision {
        let cleanId = ImmersionQuotaCore.sanitizeItemId(itemId)
        let probeState = buildProbeStateWithReservations(excluding: cleanId)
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
        let decision = ImmersionQuotaCore.evaluate(state: probeState, request: request)
        switch decision.outcome {
        case .silentPause:
            ringState = stripSyntheticReservations(from: decision.updatedState)
            persistState()
            stateRevision += 1
        case .openPrefetchedCheckout:
            ringState = stripSyntheticReservations(from: decision.updatedState)
            persistState()
            stateRevision += 1
            openCheckout(fromPauseWave: true, hostTarget: hostTarget)
        case .allowUnlimitedEntitled:
            inFlightReservations.removeAll()
            let updated = stripSyntheticReservations(from: decision.updatedState)
            if ringState != updated {
                ringState = updated
                persistState()
                stateRevision += 1
            }
        case .allowAndCount:
            if let cleanId, let surface = event.countableSurface {
                inFlightReservations[cleanId] = InFlightReservation(
                    surface: surface,
                    reservedAtMs: decision.effectiveNowMs
                )
            }
        case .allowAlreadyCounted, .allowFreeExempt, .honestModelOrFailureNotice:
            break
        }
        return decision
    }

    /// Releases an unconsumed in-flight slot reservation when translation fails, is cancelled, or abstains.
    func releasePendingImmersion(itemId: String) {
        guard let cleanId = ImmersionQuotaCore.sanitizeItemId(itemId) else { return }
        inFlightReservations.removeValue(forKey: cleanId)
    }

    /// Commits `+1` unique immersion AFTER on-device translation succeeds, updating both the
    /// rolling 24h ring buffer and local behavioral trend numeric aggregates.
    @discardableResult
    func commitSuccessfulImmersion(
        event: ImmersionInteractionEvent,
        itemId: String,
        isExplicitUserIntent: Bool = false
    ) -> QuotaEvaluationDecision {
        if let cleanId = ImmersionQuotaCore.sanitizeItemId(itemId) {
            inFlightReservations.removeValue(forKey: cleanId)
        }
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
            let effectiveCount = normalizedUsedCount + inFlightReservations.count
            if effectiveCount >= ImmersionQuotaPolicy.freeRollingQuotaLimit {
                ringState = QuotaRingBufferState(
                    entries: ringState.entries,
                    lastObservedServerMs: ringState.lastObservedServerMs,
                    pausedBacklogItemIds: ringState.pausedBacklogItemIds,
                    lastTappedPausedItemId: ringState.lastTappedPausedItemId,
                    checkoutDismissedInPauseWave: true
                )
            } else {
                ringState = ImmersionQuotaCore.recordPauseCheckoutDismissal(ringState)
            }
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
            var syncedPending = false
            if let pendingJws = entitlementCache.pendingSyncJws {
                syncedPending = await retryPendingServerSync(jws: pendingJws)
            }
            if !syncedPending {
                do {
                    let snapshot: EntitlementSnapshotPayload = try await transport.request("GET", "/v1/entitlements")
                    isBackendReachable = true
                    applyBackendSnapshot(snapshot)
                } catch is CancellationError {
                    return
                } catch {
                    if VipiErrorCopy.isHardBillingPurchaseRejection(error) {
                        isBackendReachable = true
                        entitlementCache.backendTier = .free
                        entitlementCache.backendExpiresAtMs = nil
                        entitlementCache.outageGraceUntilMs = nil
                        entitlementCache.backendExplicitlyRevoked = true
                        entitlementCache.offlineSignedJws = nil
                        entitlementCache.lastSyncedTransactionId = nil
                        persistState()
                        entitlementRevision += 1
                        return
                    }
                    if VipiErrorCopy.isTransientBillingOutage(error) {
                        isBackendReachable = false
                        entitlementRevision += 1
                    }
                }
            }
        }
        await reconcileStoreKitCurrentEntitlements(visiblePausedItemIds: [], forceServerSync: false)
    }

    @discardableResult
    func purchaseAnnual(visiblePausedItemIds: [String] = []) async -> Bool {
        guard !isPurchasing else { return false }
        guard !isGuestAccount, let token = entitlementCache.appAccountToken ?? accountID else {
            checkoutError = String(localized: "Create your account before subscribing.")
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

        await reconcileStoreKitCurrentEntitlements(
            visiblePausedItemIds: visiblePausedItemIds,
            forceServerSync: true
        )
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

    private func pruneInFlightReservations(normalizedEntries: [QuotaRingEntry], nowMs: Int64) {
        let committedIds = Set(normalizedEntries.map(\.itemId))
        inFlightReservations = inFlightReservations.filter { key, value in
            !committedIds.contains(key) && (nowMs - value.reservedAtMs) < Self.reservationStaleTtlMs
        }
    }

    private func buildProbeStateWithReservations(excluding excludedId: String?) -> QuotaRingBufferState {
        let (normalized, clock) = ImmersionQuotaCore.normalizeRingBuffer(
            state: ringState,
            deviceNowMs: nowProvider(),
            serverObservedMs: observedServerMs()
        )
        pruneInFlightReservations(normalizedEntries: normalized.entries, nowMs: clock.effectiveNowMs)
        let synthetic = inFlightReservations.compactMap { key, res -> QuotaRingEntry? in
            guard key != excludedId else { return nil }
            return QuotaRingEntry(itemId: key, surface: res.surface, immersedAtMs: res.reservedAtMs)
        }
        guard !synthetic.isEmpty else { return ringState }
        return QuotaRingBufferState(
            entries: normalized.entries + synthetic,
            lastObservedServerMs: normalized.lastObservedServerMs,
            pausedBacklogItemIds: normalized.pausedBacklogItemIds,
            lastTappedPausedItemId: normalized.lastTappedPausedItemId,
            checkoutDismissedInPauseWave: normalized.checkoutDismissedInPauseWave
        )
    }

    private func stripSyntheticReservations(from updated: QuotaRingBufferState) -> QuotaRingBufferState {
        guard !inFlightReservations.isEmpty else { return updated }
        let realIds = Set(ringState.entries.compactMap { ImmersionQuotaCore.sanitizeItemId($0.itemId) })
        return QuotaRingBufferState(
            entries: updated.entries.filter { realIds.contains($0.itemId) },
            lastObservedServerMs: updated.lastObservedServerMs,
            pausedBacklogItemIds: updated.pausedBacklogItemIds,
            lastTappedPausedItemId: updated.lastTappedPausedItemId,
            checkoutDismissedInPauseWave: updated.checkoutDismissedInPauseWave
        )
    }

    private func observedServerMs() -> Int64? {
        serverClock.anchoredServerNowMs(localWallMs: nowProvider())
    }

    private static func canonicalUnlimitedProductId(_ raw: String) -> String {
        let norm = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return norm == "vipi.botmini.annual" ? "vipi.bot_mini.annual" : norm
    }

    private func matchesCurrentAccount(_ token: UUID?) -> Bool {
        guard let token else { return true }
        if let expected = entitlementCache.appAccountToken, token == expected { return true }
        if let accountID, token == accountID { return true }
        return false
    }

    private func recordHardRejectedTransactionId(_ txId: String) {
        var rejected = entitlementCache.hardRejectedTransactionIds ?? []
        if !rejected.contains(txId) {
            rejected.append(txId)
            if rejected.count > 32 {
                rejected.removeFirst(rejected.count - 32)
            }
            entitlementCache.hardRejectedTransactionIds = rejected
        }
    }

    private func clearHardRejectedTransactionId(_ txId: String) {
        guard var rejected = entitlementCache.hardRejectedTransactionIds else { return }
        rejected.removeAll { $0 == txId }
        entitlementCache.hardRejectedTransactionIds = rejected.isEmpty ? nil : rejected
    }

    private func reconcileStoreKitCurrentEntitlements(
        visiblePausedItemIds: [String],
        forceServerSync: Bool
    ) async {
        let transactions = await storeKit.currentEntitlementTransactions()
        guard !transactions.isEmpty else { return }
        let rejected = Set(entitlementCache.hardRejectedTransactionIds ?? [])
        let sorted = transactions.sorted { $0.expiresAtMs > $1.expiresAtMs }
        for tx in sorted {
            if !forceServerSync && rejected.contains(tx.transactionId) {
                continue
            }
            let canonicalProduct = Self.canonicalUnlimitedProductId(tx.productId)
            if !forceServerSync,
                tx.revokedAtMs == nil,
                tx.signatureVerified,
                matchesCurrentAccount(tx.appAccountToken),
                ImmersionQuotaPolicy.allowedUnlimitedProductIds.contains(canonicalProduct),
                tx.expiresAtMs > effectiveNowMs,
                hasUnlimitedImmersion,
                entitlementCache.lastSyncedTransactionId == tx.transactionId,
                entitlementCache.pendingSyncJws == nil
            {
                let freshJws = OfflineSignedJwsEntitlement(
                    signatureVerified: true,
                    productId: canonicalProduct,
                    accountMatchesCurrentUser: true,
                    expiresAtMs: tx.expiresAtMs,
                    revokedAtMs: nil
                )
                if entitlementCache.offlineSignedJws != freshJws {
                    entitlementCache.offlineSignedJws = freshJws
                    persistState()
                }
                return
            }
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
        if inFlightSyncTransactionIds.contains(tx.transactionId) {
            return hasUnlimitedImmersion
        }
        inFlightSyncTransactionIds.insert(tx.transactionId)
        defer { inFlightSyncTransactionIds.remove(tx.transactionId) }

        let canonicalProduct = Self.canonicalUnlimitedProductId(tx.productId)
        let accountMatches = matchesCurrentAccount(tx.appAccountToken)
        let isAllowedProduct = ImmersionQuotaPolicy.allowedUnlimitedProductIds.contains(canonicalProduct)
        let candidateJws = OfflineSignedJwsEntitlement(
            signatureVerified: tx.signatureVerified,
            productId: canonicalProduct,
            accountMatchesCurrentUser: accountMatches,
            expiresAtMs: tx.expiresAtMs,
            revokedAtMs: tx.revokedAtMs
        )

        if tx.revokedAtMs != nil {
            guard tx.signatureVerified, accountMatches, isAllowedProduct else {
                return false
            }
            return await applyVerifiedRevocation(tx, candidateJws: candidateJws)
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
            if closeCheckoutOnUnlock || checkoutPresented {
                checkoutError = Self.denialCopy(for: resolution.reason)
            }
            return false
        }

        if tx.appAccountToken == nil, transport != nil, !isGuestAccount {
            return await syncUnattributedTransactionServerFirst(
                tx,
                candidateJws: candidateJws,
                visiblePausedItemIds: visiblePausedItemIds,
                closeCheckoutOnUnlock: closeCheckoutOnUnlock
            )
        }

        // Immediately unlock locally via verified attributed StoreKit 2 JWS and drain paused backlog (<30s UX).
        let preUnlockRingState = ringState
        inFlightReservations.removeAll()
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
            entitlementCache.lastSyncedTransactionId = tx.transactionId
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            clearHardRejectedTransactionId(tx.transactionId)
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
            isBackendReachable = true
            ringState = preUnlockRingState
            entitlementCache.offlineSignedJws = nil
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            if !entitlementCache.backendTier.grantsUnlimitedImmersion {
                entitlementCache.backendExplicitlyRevoked = true
                entitlementCache.outageGraceUntilMs = nil
            }
            pendingFinishActions.removeValue(forKey: tx.transactionId)
            recordHardRejectedTransactionId(tx.transactionId)
            persistState()
            stateRevision += 1
            entitlementRevision += 1
            checkoutError = String(
                localized: "This App Store purchase belongs to a different Vipi account or couldn’t be confirmed."
            )
            return false
        }
    }

    private func applyVerifiedRevocation(
        _ tx: StoreKitVerifiedTransaction,
        candidateJws: OfflineSignedJwsEntitlement
    ) async -> Bool {
        entitlementCache.offlineSignedJws = candidateJws
        entitlementCache.backendExplicitlyRevoked = true
        entitlementCache.backendTier = .free
        entitlementCache.lastSyncedTransactionId = nil
        entitlementCache.pendingSyncJws = nil
        entitlementCache.pendingSyncTransactionId = nil
        persistState()
        entitlementRevision += 1
        if await syncAppleJwsToBackend(jws: tx.jwsRepresentation) == .synced {
            await tx.finishAction()
        }
        return false
    }

    private func syncUnattributedTransactionServerFirst(
        _ tx: StoreKitVerifiedTransaction,
        candidateJws: OfflineSignedJwsEntitlement,
        visiblePausedItemIds: [String],
        closeCheckoutOnUnlock: Bool
    ) async -> Bool {
        switch await syncAppleJwsToBackend(jws: tx.jwsRepresentation) {
        case .synced:
            inFlightReservations.removeAll()
            entitlementCache.offlineSignedJws = candidateJws
            entitlementCache.lastSyncedTransactionId = tx.transactionId
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            clearHardRejectedTransactionId(tx.transactionId)
            persistState()
            _ = triggerUnlockAndDrain(visiblePausedItemIds: visiblePausedItemIds)
            if closeCheckoutOnUnlock {
                checkoutPresented = false
                checkoutOpenedFromPauseWave = false
            }
            await tx.finishAction()
            return true
        case .transientOutage:
            inFlightReservations.removeAll()
            entitlementCache.offlineSignedJws = candidateJws
            entitlementCache.backendExplicitlyRevoked = false
            entitlementCache.pendingSyncJws = tx.jwsRepresentation
            entitlementCache.pendingSyncTransactionId = tx.transactionId
            pendingFinishActions[tx.transactionId] = tx.finishAction
            isBackendReachable = false
            persistState()
            entitlementRevision += 1
            _ = triggerUnlockAndDrain(visiblePausedItemIds: visiblePausedItemIds)
            if closeCheckoutOnUnlock {
                checkoutPresented = false
                checkoutOpenedFromPauseWave = false
            }
            return true
        case .hardRejected:
            isBackendReachable = true
            if !entitlementCache.backendTier.grantsUnlimitedImmersion {
                entitlementCache.backendExplicitlyRevoked = true
                entitlementCache.outageGraceUntilMs = nil
            }
            recordHardRejectedTransactionId(tx.transactionId)
            persistState()
            if closeCheckoutOnUnlock || checkoutPresented {
                checkoutError = String(
                    localized: "This App Store purchase belongs to a different Vipi account or couldn’t be confirmed."
                )
            }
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
            if VipiErrorCopy.isBillingPurchaseSyncConflict(error) {
                return await reconcileAfterSyncConflict(transport: transport)
            }
            if VipiErrorCopy.isHardBillingPurchaseRejection(error) {
                return .hardRejected
            }
            return .transientOutage
        }
    }

    private func reconcileAfterSyncConflict(transport: any ChatTransport) async -> BackendSyncStatus {
        do {
            let snapshot: EntitlementSnapshotPayload = try await transport.request("GET", "/v1/entitlements")
            isBackendReachable = true
            let resolved = snapshot.resolve(nowMs: nowProvider())
            applyBackendSnapshot(snapshot)
            if resolved.tier.grantsUnlimitedImmersion && !resolved.explicitlyRevoked {
                return .synced
            }
            return .hardRejected
        } catch is CancellationError {
            return .transientOutage
        } catch {
            return VipiErrorCopy.isTransientBillingOutage(error) ? .transientOutage : .hardRejected
        }
    }

    @discardableResult
    private func retryPendingServerSync(jws: String) async -> Bool {
        let status = await syncAppleJwsToBackend(jws: jws)
        switch status {
        case .synced:
            let txId = entitlementCache.pendingSyncTransactionId
            if let txId {
                entitlementCache.lastSyncedTransactionId = txId
                clearHardRejectedTransactionId(txId)
            }
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            persistState()
            if let txId, let finish = pendingFinishActions.removeValue(forKey: txId) {
                await finish()
            }
            return true
        case .hardRejected:
            isBackendReachable = true
            if let txId = entitlementCache.pendingSyncTransactionId {
                recordHardRejectedTransactionId(txId)
            }
            entitlementCache.offlineSignedJws = nil
            entitlementCache.pendingSyncJws = nil
            entitlementCache.pendingSyncTransactionId = nil
            if !entitlementCache.backendTier.grantsUnlimitedImmersion {
                entitlementCache.backendExplicitlyRevoked = true
                entitlementCache.outageGraceUntilMs = nil
            }
            persistState()
            entitlementRevision += 1
            return false
        case .transientOutage:
            return false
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
        if resolved.explicitlyRevoked && entitlementCache.pendingSyncJws == nil {
            entitlementCache.offlineSignedJws = nil
            entitlementCache.lastSyncedTransactionId = nil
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
