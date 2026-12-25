import Foundation
import os
import StoreKit
import VipiCore

/// Single entitlement slot inside `GET /v1/entitlements` or `POST /v1/purchases/apple`.
struct EntitlementSlotPayload: Decodable, Equatable, Sendable {
    let active: Bool?
    let expiresAt: String?
    let expiresAtMs: Int64?
    let outageGraceUntil: String?
    let outageGraceUntilMs: Int64?
    let revoked: Bool?
    let accessSource: String?
    let verificationUnavailable: Bool?

    private enum CodingKeys: String, CodingKey {
        case active
        case expiresAt = "expires_at"
        case expiresAtMs = "expires_at_ms"
        case outageGraceUntil = "outage_grace_until"
        case outageGraceUntilMs = "outage_grace_until_ms"
        case revoked
        case accessSource = "access_source"
        case verificationUnavailable = "verification_unavailable"
    }

    var resolvedExpiresAtMs: Int64? {
        expiresAtMs ?? EntitlementSnapshotPayload.parseISO8601Ms(expiresAt)
    }

    var resolvedOutageGraceUntilMs: Int64? {
        outageGraceUntilMs ?? EntitlementSnapshotPayload.parseISO8601Ms(outageGraceUntil)
    }

    private static let nonPaidSources: Set<String> = [
        "free", "cardless_trial", "trial", "guest", "none"
    ]

    var isPaidOrComplimentarySource: Bool {
        guard let raw = accessSource?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
            !raw.isEmpty
        else {
            return active == true
        }
        return !Self.nonPaidSources.contains(raw)
    }

    func isCurrentlyActiveOrInGrace(nowMs: Int64) -> Bool {
        guard isPaidOrComplimentarySource, revoked != true else { return false }
        if active == true || verificationUnavailable == true { return true }
        if let grace = resolvedOutageGraceUntilMs, nowMs <= grace { return true }
        if let exp = resolvedExpiresAtMs, nowMs < exp { return true }
        return false
    }
}

/// Forward- and backward-compatible decoder for `GET /v1/entitlements` and
/// `POST /v1/purchases/apple`, preserving legacy `base` / `bot_mini` paid grants
/// while never confusing free ordinary chat (`base.access_source == "free"`) with
/// paid unlimited immersion.
struct EntitlementSnapshotPayload: Decodable, Equatable, Sendable {
    struct PurchasesReady: Decodable, Equatable, Sendable {
        let apple: Bool?
        let google: Bool?
    }

    let immersionUnlimited: EntitlementSlotPayload?
    let base: EntitlementSlotPayload?
    let botMini: EntitlementSlotPayload?
    let tier: String?
    let revoked: Bool?
    let serverTime: String?
    let serverNowMs: Int64?
    let appAccountToken: UUID?
    let purchasesReady: PurchasesReady?
    let immersionPurchasesReady: PurchasesReady?

    private enum CodingKeys: String, CodingKey {
        case immersionUnlimited = "immersion_unlimited"
        case base
        case botMini = "bot_mini"
        case tier
        case revoked
        case serverTime = "server_time"
        case serverNowMs = "server_now_ms"
        case appAccountToken = "app_account_token"
        case purchasesReady = "purchases_ready"
        case immersionPurchasesReady = "immersion_purchases_ready"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        immersionUnlimited = try container.decodeIfPresent(EntitlementSlotPayload.self, forKey: .immersionUnlimited)
        base = try container.decodeIfPresent(EntitlementSlotPayload.self, forKey: .base)
        botMini = try container.decodeIfPresent(EntitlementSlotPayload.self, forKey: .botMini)
        tier = try container.decodeIfPresent(String.self, forKey: .tier)
        revoked = try container.decodeIfPresent(Bool.self, forKey: .revoked)
        serverTime = try container.decodeIfPresent(String.self, forKey: .serverTime)
        serverNowMs = try container.decodeIfPresent(Int64.self, forKey: .serverNowMs)
        if let rawToken = try container.decodeIfPresent(String.self, forKey: .appAccountToken) {
            appAccountToken = UUID(uuidString: rawToken.trimmingCharacters(in: .whitespacesAndNewlines))
        } else {
            appAccountToken = nil
        }
        purchasesReady = try container.decodeIfPresent(PurchasesReady.self, forKey: .purchasesReady)
        immersionPurchasesReady = try container.decodeIfPresent(
            PurchasesReady.self, forKey: .immersionPurchasesReady
        )
    }

    struct ResolvedBackendEntitlement: Equatable, Sendable {
        let tier: SubscriptionEntitlementTier
        let expiresAtMs: Int64?
        let outageGraceUntilMs: Int64?
        let explicitlyRevoked: Bool
        let serverNowMs: Int64?
        let appAccountToken: UUID?
        let applePurchasesReady: Bool
    }

    static func parseISO8601Ms(_ raw: String?) -> Int64? {
        guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else {
            return nil
        }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = formatter.date(from: trimmed) {
            return Int64((date.timeIntervalSince1970 * 1_000).rounded())
        }
        formatter.formatOptions = [.withInternetDateTime]
        if let date = formatter.date(from: trimmed) {
            return Int64((date.timeIntervalSince1970 * 1_000).rounded())
        }
        return nil
    }

    var resolvedServerNowMs: Int64? {
        serverNowMs ?? Self.parseISO8601Ms(serverTime)
    }

    func resolve(nowMs: Int64) -> ResolvedBackendEntitlement {
        let serverMs = resolvedServerNowMs
        let effectiveRefMs = max(nowMs, serverMs ?? 0)
        let appleReady = immersionPurchasesReady?.apple ?? purchasesReady?.apple ?? true
        let candidates: [(SubscriptionEntitlementTier, EntitlementSlotPayload?)] = [
            (.immersionUnlimited, immersionUnlimited),
            (.legacyBase, base),
            (.legacyBotMini, botMini)
        ]

        // Prefer any active or in-grace paid slot so an expired/revoked row on one product
        // never shadows a still-active legacy base or bot_mini subscription.
        for (slotTier, maybeSlot) in candidates {
            guard let slot = maybeSlot, slot.isCurrentlyActiveOrInGrace(nowMs: effectiveRefMs) else {
                continue
            }
            if let resolved = Self.resolveSlot(
                slot,
                tier: slotTier,
                nowMs: effectiveRefMs,
                serverNowMs: serverMs,
                appAccountToken: appAccountToken,
                appleReady: appleReady
            ) {
                return resolved
            }
        }

        if let rawTier = tier,
            let parsedTier = SubscriptionEntitlementTier.fromWireName(rawTier),
            parsedTier.grantsUnlimitedImmersion,
            revoked != true
        {
            return ResolvedBackendEntitlement(
                tier: parsedTier,
                expiresAtMs: nil,
                outageGraceUntilMs: nil,
                explicitlyRevoked: false,
                serverNowMs: serverMs,
                appAccountToken: appAccountToken,
                applePurchasesReady: appleReady
            )
        }

        for (slotTier, maybeSlot) in candidates {
            guard let slot = maybeSlot, slot.isPaidOrComplimentarySource else { continue }
            if let resolved = Self.resolveSlot(
                slot,
                tier: slotTier,
                nowMs: effectiveRefMs,
                serverNowMs: serverMs,
                appAccountToken: appAccountToken,
                appleReady: appleReady
            ) {
                return resolved
            }
        }

        let anyExplicitRevoke =
            revoked == true || immersionUnlimited?.revoked == true
            || (base?.isPaidOrComplimentarySource == true && base?.revoked == true)
            || (botMini?.isPaidOrComplimentarySource == true && botMini?.revoked == true)
        return ResolvedBackendEntitlement(
            tier: .free,
            expiresAtMs: nil,
            outageGraceUntilMs: nil,
            explicitlyRevoked: anyExplicitRevoke,
            serverNowMs: serverMs,
            appAccountToken: appAccountToken,
            applePurchasesReady: appleReady
        )
    }

    private static func resolveSlot(
        _ slot: EntitlementSlotPayload,
        tier: SubscriptionEntitlementTier,
        nowMs: Int64,
        serverNowMs: Int64?,
        appAccountToken: UUID?,
        appleReady: Bool
    ) -> ResolvedBackendEntitlement? {
        guard slot.isPaidOrComplimentarySource else { return nil }
        if slot.revoked == true {
            return ResolvedBackendEntitlement(
                tier: .free,
                expiresAtMs: nil,
                outageGraceUntilMs: nil,
                explicitlyRevoked: true,
                serverNowMs: serverNowMs,
                appAccountToken: appAccountToken,
                applePurchasesReady: appleReady
            )
        }
        let expires = slot.resolvedExpiresAtMs
        let graceUntil: Int64? =
            slot.resolvedOutageGraceUntilMs
            ?? (slot.verificationUnavailable == true ? nowMs + ImmersionQuotaPolicy.outageGraceMs : nil)
        if slot.active == true || graceUntil != nil {
            return ResolvedBackendEntitlement(
                tier: tier,
                expiresAtMs: expires,
                outageGraceUntilMs: graceUntil,
                explicitlyRevoked: false,
                serverNowMs: serverNowMs,
                appAccountToken: appAccountToken,
                applePurchasesReady: appleReady
            )
        }
        if let expires {
            return ResolvedBackendEntitlement(
                tier: tier,
                expiresAtMs: expires,
                outageGraceUntilMs: graceUntil,
                explicitlyRevoked: false,
                serverNowMs: serverNowMs,
                appAccountToken: appAccountToken,
                applePurchasesReady: appleReady
            )
        }
        return nil
    }
}

/// Encrypted local-only entitlement cache persisted strictly under
/// `ImmersionQuotaPolicy.localOnlyVaultKeys` inside `MessageVault` and excluded from backups.
struct EntitlementCacheRecord: Codable, Equatable, Sendable {
    var backendTier: SubscriptionEntitlementTier = .free
    var backendExpiresAtMs: Int64? = nil
    var outageGraceUntilMs: Int64? = nil
    var backendExplicitlyRevoked: Bool = false
    var lastSyncedAtMs: Int64? = nil
    var appAccountToken: UUID? = nil
    var offlineSignedJws: OfflineSignedJwsEntitlement? = nil
    var pendingSyncJws: String? = nil
    var pendingSyncTransactionId: String? = nil
    var lastSyncedTransactionId: String? = nil
    var hardRejectedTransactionIds: [String]? = nil
    var accountCreatedAtMs: Int64 = 0

    func evaluationContext(
        platform: QuotaClientPlatform = .ios,
        isBackendReachable: Bool
    ) -> EntitlementEvaluationContext {
        EntitlementEvaluationContext(
            platform: platform,
            backendTier: backendTier,
            backendExpiresAtMs: backendExpiresAtMs,
            outageGraceUntilMs: outageGraceUntilMs,
            isBackendReachable: isBackendReachable,
            backendExplicitlyRevoked: backendExplicitlyRevoked,
            offlineSignedJws: offlineSignedJws
        )
    }
}

/// Ownership: Encrypted local-only persistence bridge between `MessageVault` and `VipiCore`
/// `ImmersionQuotaCore` / `QuotaPersistentCodec`.
/// Security: Writes strictly under `ImmersionQuotaPolicy.localOnlyVaultKinds` &
/// `ImmersionQuotaPolicy.localOnlyVaultKeys`, never exported in `.vipihistory`, and wiped
/// atomically on `AccountDeletion`, sign-out, and device replacement.
enum ImmersionQuotaVaultStore: Sendable {
    static let quotaKind = "immersion-quota"
    static let ringKind = "immersion-quota-ring"
    static let trendKind = "immersion-trend"

    static let stateKey = "immersion-quota-state-v1"
    static let ringKey = "immersion-quota-ring-v1"
    static let pauseKey = "immersion-pause-state-v1"
    static let entitlementCacheKey = "immersion-entitlement-cache-v1"
    static let trendAggregatesKey = "immersion-trend-aggregates-v1"
    static let trendBackoffKey = "immersion-trend-backoff-v1"

    private struct PauseSnapshot: Codable, Sendable {
        let pausedBacklogItemIds: [String]
        let lastTappedPausedItemId: String?
        let checkoutDismissedInPauseWave: Bool
    }

    private struct RingMirrorSnapshot: Codable, Sendable {
        let entries: [QuotaRingEntry]
        let lastObservedServerMs: Int64
    }

    struct LoadedBundle: Equatable, Sendable {
        let persistentState: QuotaPersistentState
        let entitlementCache: EntitlementCacheRecord
    }

    static func isExcludedFromHistoryBackup(kind: String, key: String) -> Bool {
        ImmersionQuotaCore.shouldExcludeFromHistoryBackup(vaultKind: kind, recordKey: key)
    }

    static func load(
        from vault: MessageVault,
        shouldAbort: (() -> Bool)? = nil
    ) -> LoadedBundle {
        do {
            return try vault.readTransaction(shouldAbort: shouldAbort) {
                try loadInTransaction(vault)
            }
        } catch {
            return LoadedBundle(
                persistentState: QuotaPersistentState(),
                entitlementCache: EntitlementCacheRecord()
            )
        }
    }

    static func loadInTransaction(_ vault: MessageVault) throws -> LoadedBundle {
        let state: QuotaPersistentState
        if let rawData = try vault.get(quotaKind, stateKey),
            let rawJson = String(data: rawData, encoding: .utf8),
            let decoded = ImmersionQuotaCore.decodePersistentStateJson(rawJson).state
        {
            state = decoded
        } else {
            state = QuotaPersistentState()
        }

        let entitlement: EntitlementCacheRecord
        if let cacheData = try vault.get(quotaKind, entitlementCacheKey),
            let decoded = try? JSONDecoder().decode(EntitlementCacheRecord.self, from: cacheData)
        {
            entitlement = decoded
        } else {
            entitlement = EntitlementCacheRecord()
        }
        return LoadedBundle(persistentState: state, entitlementCache: entitlement)
    }

    static func save(
        persistentState: QuotaPersistentState,
        entitlementCache: EntitlementCacheRecord,
        in vault: MessageVault,
        shouldAbort: (() -> Bool)? = nil
    ) throws {
        try vault.writeTransaction(shouldAbort: shouldAbort) {
            try saveInTransaction(
                persistentState: persistentState,
                entitlementCache: entitlementCache,
                in: vault
            )
        }
    }

    static func saveInTransaction(
        persistentState: QuotaPersistentState,
        entitlementCache: EntitlementCacheRecord,
        in vault: MessageVault
    ) throws {
        let encoder = JSONEncoder()
        let canonicalJson = ImmersionQuotaCore.encodePersistentStateJson(persistentState)
        try vault.put(quotaKind, stateKey, Data(canonicalJson.utf8))

        let ringMirror = RingMirrorSnapshot(
            entries: persistentState.ringState.entries,
            lastObservedServerMs: persistentState.ringState.lastObservedServerMs
        )
        try vault.put(ringKind, ringKey, try encoder.encode(ringMirror))

        let pauseMirror = PauseSnapshot(
            pausedBacklogItemIds: persistentState.ringState.pausedBacklogItemIds,
            lastTappedPausedItemId: persistentState.ringState.lastTappedPausedItemId,
            checkoutDismissedInPauseWave: persistentState.ringState.checkoutDismissedInPauseWave
        )
        try vault.put(quotaKind, pauseKey, try encoder.encode(pauseMirror))
        try vault.put(quotaKind, entitlementCacheKey, try encoder.encode(entitlementCache))
        try vault.put(trendKind, trendAggregatesKey, try encoder.encode(persistentState.dailyAggregates))
        try vault.put(trendKind, trendBackoffKey, try encoder.encode(persistentState.trendBackoff))
    }

    @discardableResult
    static func wipeAll(in vault: MessageVault, trigger: QuotaErasureTrigger) throws -> QuotaErasureResult {
        try vault.writeTransaction {
            try wipeAllInTransaction(vault, trigger: trigger)
        }
    }

    @discardableResult
    static func wipeAllInTransaction(
        _ vault: MessageVault,
        trigger: QuotaErasureTrigger
    ) throws -> QuotaErasureResult {
        let result = ImmersionQuotaCore.wipeOnAccountErasure(trigger: trigger)
        let targetKinds = Array(ImmersionQuotaPolicy.localOnlyVaultKinds) + ["local"]
        for kind in targetKinds {
            for key in result.wipedVaultKeys {
                try vault.remove(kind, key)
            }
        }
        for kind in ImmersionQuotaPolicy.localOnlyVaultKinds {
            let remainingIds = try vault.ids(kind)
            for id in remainingIds {
                try vault.remove(kind, id)
            }
        }
        return result
    }

    static func hasAnyPersistedQuotaRecords(in vault: MessageVault) -> Bool {
        (try? vault.readTransaction {
            for kind in ImmersionQuotaPolicy.localOnlyVaultKinds {
                if !(try vault.ids(kind)).isEmpty { return true }
            }
            for key in ImmersionQuotaPolicy.localOnlyVaultKeys {
                if try vault.get("local", key) != nil { return true }
            }
            return false
        }) ?? false
    }
}

/// Storefront-authoritative product metadata pre-fetched from StoreKit 2.
struct StoreKitProductSnapshot: Equatable, Sendable {
    let productId: String
    let displayName: String
    let displayPrice: String
    let monthlyEquivalentDisplayPrice: String?
    let hasFreeTrial: Bool
    let fetchedAtMs: Int64
}

/// Verified or unverified StoreKit 2 transaction payload bridged to `ImmersionQuotaCoordinator`.
struct StoreKitVerifiedTransaction: Sendable {
    let transactionId: String
    let productId: String
    let jwsRepresentation: String
    let appAccountToken: UUID?
    let expiresAtMs: Int64
    let revokedAtMs: Int64?
    let signatureVerified: Bool
    let finishAction: @Sendable () async -> Void

    init(
        transactionId: String,
        productId: String,
        jwsRepresentation: String,
        appAccountToken: UUID?,
        expiresAtMs: Int64,
        revokedAtMs: Int64? = nil,
        signatureVerified: Bool = true,
        finishAction: @escaping @Sendable () async -> Void = {}
    ) {
        self.transactionId = transactionId
        self.productId = productId
        self.jwsRepresentation = jwsRepresentation
        self.appAccountToken = appAccountToken
        self.expiresAtMs = expiresAtMs
        self.revokedAtMs = revokedAtMs
        self.signatureVerified = signatureVerified
        self.finishAction = finishAction
    }
}

enum StoreKitPurchaseOutcome: Sendable {
    case verified(StoreKitVerifiedTransaction)
    case unverified(productId: String)
    case cancelled
    case pending
    case productUnavailable
}

protocol ImmersionStoreKitDriver: Sendable {
    func fetchAnnualProduct() async throws -> StoreKitProductSnapshot?
    func purchaseAnnual(appAccountToken: UUID) async throws -> StoreKitPurchaseOutcome
    func syncAppStore() async throws
    func currentEntitlementTransactions() async -> [StoreKitVerifiedTransaction]
    func observeTransactionUpdates(
        _ handler: @escaping @Sendable (StoreKitVerifiedTransaction) async -> Void
    ) -> Task<Void, Never>
}

/// Production StoreKit 2 driver for `vipi.immersion.annual`.
final class LiveStoreKit2Driver: ImmersionStoreKitDriver, @unchecked Sendable {
    private let cachedProduct = OSAllocatedUnfairLock<Product?>(initialState: nil)

    func fetchAnnualProduct() async throws -> StoreKitProductSnapshot? {
        let products = try await Product.products(for: [ImmersionQuotaPolicy.annualProductId])
        guard let product = products.first(where: { $0.id == ImmersionQuotaPolicy.annualProductId }) else {
            return nil
        }
        cachedProduct.withLock { $0 = product }
        return Self.snapshot(for: product)
    }

    func purchaseAnnual(appAccountToken: UUID) async throws -> StoreKitPurchaseOutcome {
        let product: Product?
        if let cached = cachedProduct.withLock({ $0 }) {
            product = cached
        } else {
            let loaded = try await Product.products(for: [ImmersionQuotaPolicy.annualProductId])
            let match = loaded.first(where: { $0.id == ImmersionQuotaPolicy.annualProductId })
            cachedProduct.withLock { $0 = match }
            product = match
        }
        guard let product else { return .productUnavailable }
        let result = try await product.purchase(options: [.appAccountToken(appAccountToken)])
        switch result {
        case .success(let verification):
            switch verification {
            case .verified(let transaction):
                return .verified(Self.mapTransaction(transaction, jws: verification.jwsRepresentation, verified: true))
            case .unverified(let transaction, _):
                return .unverified(productId: transaction.productID)
            }
        case .userCancelled:
            return .cancelled
        case .pending:
            return .pending
        @unknown default:
            return .cancelled
        }
    }

    func syncAppStore() async throws {
        try await AppStore.sync()
    }

    func currentEntitlementTransactions() async -> [StoreKitVerifiedTransaction] {
        var collected: [StoreKitVerifiedTransaction] = []
        for await result in Transaction.currentEntitlements {
            switch result {
            case .verified(let tx):
                collected.append(Self.mapTransaction(tx, jws: result.jwsRepresentation, verified: true))
            case .unverified(let tx, _):
                collected.append(Self.mapTransaction(tx, jws: result.jwsRepresentation, verified: false))
            }
        }
        return collected
    }

    func observeTransactionUpdates(
        _ handler: @escaping @Sendable (StoreKitVerifiedTransaction) async -> Void
    ) -> Task<Void, Never> {
        Task.detached(priority: .utility) {
            for await result in Transaction.updates {
                guard !Task.isCancelled else { return }
                let mapped: StoreKitVerifiedTransaction
                switch result {
                case .verified(let tx):
                    mapped = Self.mapTransaction(tx, jws: result.jwsRepresentation, verified: true)
                case .unverified(let tx, _):
                    mapped = Self.mapTransaction(tx, jws: result.jwsRepresentation, verified: false)
                }
                await handler(mapped)
            }
        }
    }

    private static func snapshot(for product: Product) -> StoreKitProductSnapshot {
        let monthly = (product.price / Decimal(12)).formatted(product.priceFormatStyle)
        let hasTrial = product.subscription?.introductoryOffer?.paymentMode == .freeTrial
        return StoreKitProductSnapshot(
            productId: product.id,
            displayName: product.displayName,
            displayPrice: product.displayPrice,
            monthlyEquivalentDisplayPrice: monthly,
            hasFreeTrial: hasTrial,
            fetchedAtMs: ServerClock.wallNowMs()
        )
    }

    private static func mapTransaction(
        _ tx: StoreKit.Transaction,
        jws: String,
        verified: Bool
    ) -> StoreKitVerifiedTransaction {
        let expiresMs: Int64
        if let exp = tx.expirationDate {
            expiresMs = Int64((exp.timeIntervalSince1970 * 1_000).rounded())
        } else {
            expiresMs = Int64.max / 2
        }
        let revokedMs = tx.revocationDate.map { Int64(($0.timeIntervalSince1970 * 1_000).rounded()) }
        return StoreKitVerifiedTransaction(
            transactionId: String(tx.id),
            productId: tx.productID,
            jwsRepresentation: jws,
            appAccountToken: tx.appAccountToken,
            expiresAtMs: expiresMs,
            revokedAtMs: revokedMs,
            signatureVerified: verified,
            finishAction: { await tx.finish() }
        )
    }
}
