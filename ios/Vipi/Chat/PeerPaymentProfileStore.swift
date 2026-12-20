import Foundation
import VipiCore

/// Local persisted settings for the user's own zero-knowledge E2EE payment profile.
struct OwnPaymentProfileRecord: Codable, Equatable, Sendable {
    var scope: PaymentProfileVisibilityScope
    var defaultCurrency: String
    var rails: [PaymentRail]
    var revision: Int64
    var confirmedPiiRailKinds: Set<PaymentRailKind>

    static let empty = OwnPaymentProfileRecord(
        scope: .off,
        defaultCurrency: "USD",
        rails: [],
        revision: 0,
        confirmedPiiRailKinds: []
    )
}

/// Ownership: Vault-backed encrypted persistence, 3-tier visibility gating, identity-change lock,
/// and per-device receipt tracking for zero-knowledge E2EE payment profiles (`"payment_profile"`).
/// Threading: Core operations execute synchronously inside `MessageVault` transactions.
/// Security: Zero server storage; never piggybacked to untrusted Message Requests, blocked peers,
/// or identity-changed peers; hard-locks 1-tap Pay when peer has an unverified `identity-change` record.
enum PeerPaymentProfileStore {
    static let ownProfileKind = "own-payment-profile"
    static let peerProfileKind = "peer-payment-profile"
    static let sentReceiptKind = "sent-payment-profile"
    private static let ownProfileID = "current"
    private static let localKind = "local"
    private static let maxRevisionID = "payment-profile-max-rev"

    private struct SentReceipt: Codable, Equatable {
        let revision: Int64
        let fingerprint: String
        let wasNonEmpty: Bool
    }

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    private static func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    private static func receiptKey(peer: UUID, deviceKey: String) -> String {
        "\(key(peer))/\(deviceKey.lowercased())"
    }

    // MARK: - Own Profile & Visibility Scope

    static func loadOwnInTransaction(_ vault: MessageVault) throws -> OwnPaymentProfileRecord {
        guard let data = try vault.get(ownProfileKind, ownProfileID),
            let decoded = try? decoder.decode(OwnPaymentProfileRecord.self, from: data)
        else { return .empty }
        return decoded
    }

    static func loadOwn(in vault: MessageVault?) -> OwnPaymentProfileRecord {
        guard let vault else { return .empty }
        return (try? vault.transaction { try loadOwnInTransaction(vault) }) ?? .empty
    }

    @discardableResult
    static func saveOwn(
        in vault: MessageVault,
        scope: PaymentProfileVisibilityScope,
        defaultCurrency: String,
        rails: [PaymentRail],
        confirmedPiiRailKinds: Set<PaymentRailKind> = [],
        now: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws -> OwnPaymentProfileRecord {
        guard let normalizedCurrency = PaymentHandleValidator.normalizeCurrency(defaultCurrency),
            rails.count <= PeerPaymentProfile.maxRails
        else { throw MessageJournal.Failure.invalidMessage }

        var validatedRails: [PaymentRail] = []
        for (idx, rail) in rails.enumerated() {
            let numbered = PaymentRail(
                kind: rail.kind,
                handle: rail.handle,
                currency: rail.currency,
                priority: idx + 1
            )
            guard let clean = numbered.validated() else {
                throw MessageJournal.Failure.invalidMessage
            }
            validatedRails.append(clean)
        }

        return try vault.transaction {
            let existing = try loadOwnInTransaction(vault)
            let changed =
                existing.scope != scope
                || existing.defaultCurrency != normalizedCurrency
                || existing.rails != validatedRails
                || existing.confirmedPiiRailKinds != confirmedPiiRailKinds

            let revision = changed ? try bumpRevisionInTransaction(vault, now: now) : max(1, existing.revision)
            let updated = OwnPaymentProfileRecord(
                scope: scope,
                defaultCurrency: normalizedCurrency,
                rails: validatedRails,
                revision: revision,
                confirmedPiiRailKinds: confirmedPiiRailKinds
            )
            try vault.put(ownProfileKind, ownProfileID, encoder.encode(updated))
            return updated
        }
    }

    /// Returns creditor rails eligible for embedding inside an outbound Tab Split / Payment Request DM.
    static func creditorRailsForSplit(in vault: MessageVault?) -> [PaymentRail] {
        let own = loadOwn(in: vault)
        guard own.scope == .onSplitOnly || own.scope == .trustedContacts else { return [] }
        return own.rails.compactMap { $0.validated() }
    }

    private static func bumpRevisionInTransaction(_ vault: MessageVault, now: Int64) throws -> Int64 {
        let current =
            try vault.get(localKind, maxRevisionID)
            .flatMap { Int64(String(decoding: $0, as: UTF8.self)) } ?? 0
        let safeNow = max(1, now)
        let next = current < Int64.max ? max(current + 1, safeNow) : Int64.max
        try vault.put(localKind, maxRevisionID, Data(String(next).utf8))
        return next
    }

    // MARK: - Passive Piggyback & Sent Receipts

    /// Resolves whether `"payment_profile"` should be piggybacked on an outbound message to `peer`.
    /// Only attaches rails when `scope == .trustedContacts` and peer passes the Hard Trust Gate.
    /// Emits a revision-bumped tombstone (`rails: []`) if rails were previously sent to this device
    /// and the user subsequently cleared them or narrowed scope below `.trustedContacts`.
    static func outboundProfileForPiggybackInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        peerDevice: UUID? = nil,
        requireDirectTrust: Bool = true,
        now: Int64
    ) throws -> PeerPaymentProfile? {
        guard peer != vault.account else { return nil }
        let peerKey = key(peer)
        guard try vault.get("blocked", peerKey) == nil,
            try vault.get("identity-change", peerKey) == nil
        else { return nil }
        if requireDirectTrust {
            guard try MessageRequests.isTrustedInTransaction(vault, peer: peer) else { return nil }
        }

        let deviceKey: String
        if let peerDevice {
            deviceKey = key(peerDevice)
        } else if let raw = try vault.get("peer-device", peerKey) {
            deviceKey = String(decoding: raw, as: UTF8.self)
        } else {
            return nil
        }

        let own = try loadOwnInTransaction(vault)
        let receiptID = receiptKey(peer: peer, deviceKey: deviceKey)
        let priorReceipt = try vault.get(sentReceiptKind, receiptID).flatMap {
            try? decoder.decode(SentReceipt.self, from: $0)
        }

        let desiredProfile: PeerPaymentProfile?
        let passiveRails = own.rails.filter { !$0.kind.isCopyOnly }
        if own.scope == .trustedContacts, !passiveRails.isEmpty {
            let rev = max(1, own.revision)
            desiredProfile = PeerPaymentProfile(
                revision: rev,
                defaultCurrency: own.defaultCurrency,
                rails: passiveRails
            ).validated()
        } else if let priorReceipt, priorReceipt.wasNonEmpty {
            let nextPriorRev = priorReceipt.revision < Int64.max ? priorReceipt.revision + 1 : Int64.max
            let rev = max(nextPriorRev, max(own.revision, now))
            desiredProfile = PeerPaymentProfile.cleared(
                revision: rev,
                defaultCurrency: own.defaultCurrency
            )
        } else {
            desiredProfile = nil
        }

        guard let candidate = desiredProfile else { return nil }
        if let priorReceipt,
            priorReceipt.revision >= candidate.revision,
            priorReceipt.fingerprint == candidate.fingerprint
        {
            return nil
        }
        return candidate
    }

    static func markSentReceiptInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        peerDeviceKey: String,
        revision: Int64,
        fingerprint: String,
        wasNonEmpty: Bool
    ) throws {
        let receiptID = receiptKey(peer: peer, deviceKey: peerDeviceKey)
        if let bytes = try vault.get(sentReceiptKind, receiptID),
            let existing = try? decoder.decode(SentReceipt.self, from: bytes),
            existing.revision >= revision
        {
            return
        }
        try vault.put(
            sentReceiptKind,
            receiptID,
            encoder.encode(SentReceipt(revision: revision, fingerprint: fingerprint, wasNonEmpty: wasNonEmpty))
        )
    }

    // MARK: - Inbound Peer Payment Profile & Safety Lock

    static let maxFutureRevisionSkewMs: Int64 = 86_400_000

    static func receiveInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        profile rawProfile: PeerPaymentProfile?,
        requireDirectTrust: Bool,
        now: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws {
        guard let rawProfile, peer != vault.account else { return }
        let peerKey = key(peer)
        guard try vault.get("blocked", peerKey) == nil,
            try vault.get("identity-change", peerKey) == nil
        else { return }
        if requireDirectTrust {
            guard try MessageRequests.isTrustedInTransaction(vault, peer: peer) else { return }
        }
        guard let validatedRaw = rawProfile.validated() else { return }
        let clampedRevision: Int64
        if now > 0 {
            let (sum, overflow) = now.addingReportingOverflow(Self.maxFutureRevisionSkewMs)
            let maxAllowed = overflow ? Int64.max : sum
            clampedRevision = min(validatedRaw.revision, maxAllowed)
        } else {
            clampedRevision = validatedRaw.revision
        }
        let validated =
            clampedRevision == validatedRaw.revision
            ? validatedRaw
            : PeerPaymentProfile(
                version: validatedRaw.version,
                revision: clampedRevision,
                defaultCurrency: validatedRaw.defaultCurrency,
                rails: validatedRaw.rails
            )

        if let existingBytes = try vault.get(peerProfileKind, peerKey),
            let existing = try? decoder.decode(PeerPaymentProfile.self, from: existingBytes),
            validated.revision <= existing.revision
        {
            return
        }
        try vault.put(peerProfileKind, peerKey, encoder.encode(validated))
    }

    static func storedPeerProfile(in vault: MessageVault, peer: UUID) throws -> PeerPaymentProfile? {
        try vault.transaction {
            guard let data = try vault.get(peerProfileKind, key(peer)),
                let decoded = try? decoder.decode(PeerPaymentProfile.self, from: data)
            else { return nil }
            return decoded.validated()
        }
    }

    static func activePeerProfile(in vault: MessageVault, peer: UUID) -> PeerPaymentProfile? {
        guard
            let profile = try? vault.transaction({ () -> PeerPaymentProfile? in
                let peerKey = key(peer)
                guard try vault.get("blocked", peerKey) == nil,
                    try vault.get("identity-change", peerKey) == nil
                else { return nil }
                guard let data = try vault.get(peerProfileKind, peerKey),
                    let decoded = try? decoder.decode(PeerPaymentProfile.self, from: data)
                else { return nil }
                return decoded.validated()
            }),
            !profile.isEmpty
        else { return nil }
        return profile
    }

    /// Hard-locks 1-tap Pay buttons and handle copy whenever `peer` has an unverified
    /// `identity-change` record in the encrypted vault.
    static func isIdentityChangeLockedInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        try vault.get("identity-change", key(peer)) != nil
    }

    static func isIdentityChangeLocked(in vault: MessageVault?, peer: UUID) -> Bool {
        guard let vault else { return false }
        return (try? vault.transaction { try isIdentityChangeLockedInTransaction(vault, peer: peer) }) ?? true
    }

    /// Verifies canonical case-insensitive UUID match between a `payment_request`'s `creditorID`
    /// and the authenticated sender (`peer` for incoming cards, `accountID` for outgoing cards).
    static func isAuthorizedPaymentRequest(
        _ request: PaymentRequestPayload,
        outgoing: Bool,
        peer: UUID,
        accountID: UUID
    ) -> Bool {
        guard let creditorUUID = UUID(uuidString: request.creditorID),
            request.validated() != nil
        else { return false }
        return creditorUUID == (outgoing ? accountID : peer)
    }

    // MARK: - Deletion & Block Cleanup

    static func wipeDirectInTransaction(_ vault: MessageVault, peer: UUID) throws {
        let peerKey = key(peer)
        try vault.remove(peerProfileKind, peerKey)
        let prefix = peerKey + "/"
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(sentReceiptKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for id in page {
                try vault.remove(sentReceiptKind, id)
            }
            if page.count < 100 { break }
            before = page.last
        }
    }
}

#if !VIPI_NOTIFICATION_EXTENSION
extension ChatSession {
    func ownPaymentProfile() -> OwnPaymentProfileRecord {
        _ = revision
        return PeerPaymentProfileStore.loadOwn(in: vault)
    }

    func isPaymentLockedForIdentityChange(peer: UUID) -> Bool {
        _ = revision
        if changedIdentities.contains(peer) { return true }
        return PeerPaymentProfileStore.isIdentityChangeLocked(in: vault, peer: peer)
    }

    func isAuthorizedPaymentRequest(_ request: PaymentRequestPayload, outgoing: Bool, peer: UUID) -> Bool {
        guard let selfID = profile?.id else { return false }
        return PeerPaymentProfileStore.isAuthorizedPaymentRequest(
            request, outgoing: outgoing, peer: peer, accountID: selfID)
    }
}
#endif
