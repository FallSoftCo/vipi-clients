import Foundation
import VipiCore

/// Ownership: Vault-backed persistence, trust gating, and receipt tracking for E2EE 1:1
/// peer timezone hints (`"timezone_hint"` inside `ChatPayload`).
/// Threading: Core vault operations execute synchronously inside `MessageVault` transactions;
/// `ChatSession` helpers run on `@MainActor`.
/// Security: Strictly gated OFF on unaccepted Message Requests, blocked peers, and pending
/// identity-change reviews; zero server storage; wiped atomically on delete/block/account erase.
enum PeerTimezoneStore {
    static let peerHintKind = "peer-timezone-hint"
    static let sentReceiptKind = "sent-timezone-hint"
    private static let localSnapshotKind = "timezone-hint-local"
    private static let localSnapshotID = "current"
    private static let privacyKind = "privacy"
    private static let privacyShareLocalTimeID = "share-local-time"
    private static let localKind = "local"
    private static let localMaxRevisionID = "timezone-hint-max-rev"

    private struct LocalSnapshot: Codable, Equatable {
        let revision: Int64
        let fingerprint: String
        let hint: PeerTimezoneHint
    }

    private struct SentReceipt: Codable, Equatable {
        let revision: Int64
        let fingerprint: String
    }

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    private static func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    private static func receiptKey(peer: UUID, deviceKey: String) -> String {
        "\(key(peer))/\(deviceKey)"
    }

    // MARK: - Privacy Preference (Default ON)

    static func isSharingEnabledInTransaction(_ vault: MessageVault) throws -> Bool {
        guard let data = try vault.get(privacyKind, privacyShareLocalTimeID) else { return true }
        return data != Data([0])
    }

    static func isSharingEnabled(in vault: MessageVault?) -> Bool {
        guard let vault else { return true }
        return (try? vault.transaction { try isSharingEnabledInTransaction(vault) }) ?? true
    }

    static func setSharing(
        in vault: MessageVault,
        enabled: Bool,
        currentTimeZoneID: String = TimeZone.current.identifier,
        now: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws {
        try vault.transaction {
            let previous = try isSharingEnabledInTransaction(vault)
            try vault.put(privacyKind, privacyShareLocalTimeID, Data([enabled ? 1 : 0]))
            if previous != enabled {
                _ = try reconcileLocalSnapshotInTransaction(
                    vault,
                    currentTimeZoneID: currentTimeZoneID,
                    now: now,
                    createClearedIfMissing: !enabled
                )
            }
        }
    }

    // MARK: - Outbound Piggyback & Receipts

    private static func bumpRevisionInTransaction(_ vault: MessageVault, now: Int64) throws -> Int64 {
        let current =
            try vault.get(localKind, localMaxRevisionID)
            .flatMap { Int64(String(decoding: $0, as: UTF8.self)) } ?? 0
        let safeNow = max(1, now)
        let next = current < Int64.max ? max(current + 1, safeNow) : Int64.max
        try vault.put(localKind, localMaxRevisionID, Data(String(next).utf8))
        return next
    }

    private static func reconcileLocalSnapshotInTransaction(
        _ vault: MessageVault,
        currentTimeZoneID: String,
        now: Int64,
        createClearedIfMissing: Bool = false
    ) throws -> LocalSnapshot? {
        let enabled = try isSharingEnabledInTransaction(vault)
        let existing = try vault.get(localSnapshotKind, localSnapshotID).flatMap {
            try? decoder.decode(LocalSnapshot.self, from: $0)
        }

        if enabled {
            guard let normalized = PeerTimezoneHint.normalizeTimezoneID(currentTimeZoneID) else { return nil }
            let desired = try PeerTimezoneHint(revision: 1, tz: normalized)
            if let existing, existing.fingerprint == desired.fingerprint {
                return existing
            }
            let revision = try bumpRevisionInTransaction(vault, now: now)
            let updated = try PeerTimezoneHint(revision: revision, tz: normalized)
            let snapshot = LocalSnapshot(revision: revision, fingerprint: updated.fingerprint, hint: updated)
            try vault.put(localSnapshotKind, localSnapshotID, encoder.encode(snapshot))
            return snapshot
        } else {
            let cleared = try PeerTimezoneHint.cleared(revision: 1)
            if let existing, existing.fingerprint == cleared.fingerprint {
                return existing
            }
            let hasPriorSent = try !vault.ids(sentReceiptKind).isEmpty
            guard createClearedIfMissing || existing != nil || hasPriorSent else { return nil }
            let revision = try bumpRevisionInTransaction(vault, now: now)
            let tombstone = try PeerTimezoneHint.cleared(revision: revision)
            let snapshot = LocalSnapshot(revision: revision, fingerprint: tombstone.fingerprint, hint: tombstone)
            try vault.put(localSnapshotKind, localSnapshotID, encoder.encode(snapshot))
            return snapshot
        }
    }

    /// Resolves whether a `timezone_hint` payload should be piggybacked on a 1:1 message.
    /// Enforces the Hard Trust Gate: never attaches on unaccepted Message Requests, blocked peers,
    /// or pending identity-change reviews.
    static func outboundHintIfNeededInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        peerDevice: UUID? = nil,
        currentTimeZoneID: String = TimeZone.current.identifier,
        now: Int64
    ) throws -> PeerTimezoneHint? {
        guard peer != vault.account else { return nil }
        let peerKey = key(peer)
        guard try vault.get("blocked", peerKey) == nil,
            !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey)),
            try MessageRequests.isTrustedInTransaction(vault, peer: peer)
        else { return nil }

        let resolvedDeviceKey: String
        if let peerDevice {
            resolvedDeviceKey = key(peerDevice)
        } else if let target = try vault.get("peer-device", peerKey) {
            resolvedDeviceKey = String(decoding: target, as: UTF8.self)
        } else {
            return nil
        }

        guard
            let snapshot = try reconcileLocalSnapshotInTransaction(
                vault, currentTimeZoneID: currentTimeZoneID, now: now)
        else {
            return nil
        }

        let receiptID = receiptKey(peer: peer, deviceKey: resolvedDeviceKey)
        let priorReceipt: SentReceipt? = try vault.get(sentReceiptKind, receiptID).flatMap {
            try? decoder.decode(SentReceipt.self, from: $0)
        }
        if !snapshot.hint.isShared {
            // Never emit unsolicited clearing tombstones to peers that never received an active hint.
            guard let priorReceipt, priorReceipt.fingerprint != snapshot.fingerprint else {
                return nil
            }
            return snapshot.hint
        }
        if let priorReceipt,
            priorReceipt.revision >= snapshot.revision,
            priorReceipt.fingerprint == snapshot.fingerprint
        {
            return nil
        }
        return snapshot.hint
    }

    static func markSentReceiptInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        peerDeviceKey: String,
        revision: Int64,
        fingerprint: String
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
            encoder.encode(SentReceipt(revision: revision, fingerprint: fingerprint))
        )
    }

    // MARK: - Inbound Storage & Read APIs

    static func receiveInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        hint: PeerTimezoneHint?
    ) throws {
        guard let hint, peer != vault.account else { return }
        let peerKey = key(peer)
        guard try vault.get("blocked", peerKey) == nil,
            !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey)),
            try MessageRequests.isTrustedInTransaction(vault, peer: peer)
        else { return }
        guard let validated = hint.validated() else { return }
        if let existingBytes = try vault.get(peerHintKind, peerKey),
            let existing = try? decoder.decode(PeerTimezoneHint.self, from: existingBytes),
            validated.revision <= existing.revision
        {
            return
        }
        try vault.put(peerHintKind, peerKey, encoder.encode(validated))
    }

    static func storedPeerHint(in vault: MessageVault, peer: UUID) throws -> PeerTimezoneHint? {
        try vault.transaction {
            try storedPeerHintInTransaction(vault, peer: peer)
        }
    }

    static func storedPeerHintInTransaction(_ vault: MessageVault, peer: UUID) throws -> PeerTimezoneHint? {
        guard let bytes = try vault.get(peerHintKind, key(peer)),
            let decoded = try? decoder.decode(PeerTimezoneHint.self, from: bytes)
        else { return nil }
        return decoded.validated()
    }

    static func activePeerHint(in vault: MessageVault, peer: UUID) -> PeerTimezoneHint? {
        guard let stored = try? storedPeerHint(in: vault, peer: peer),
            stored.isShared
        else { return nil }
        return stored
    }

    // MARK: - Deletion & Block Cleanup

    static func wipeDirectInTransaction(_ vault: MessageVault, peer: UUID) throws {
        let peerKey = key(peer)
        try vault.remove(peerHintKind, peerKey)
        let prefix = peerKey + "/"
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(sentReceiptKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for id in page { try vault.remove(sentReceiptKind, id) }
            if page.count < 100 { break }
            before = page.last
        }
    }
}

#if !VIPI_NOTIFICATION_EXTENSION
extension ChatSession {
    func peerTimezoneHint(direct peer: UUID) -> PeerTimezoneHint? {
        _ = revision
        guard !closed, !blockedPeers.contains(peer), !changedIdentities.contains(peer),
            isTrustedLive(peer), let vault
        else { return nil }
        return PeerTimezoneStore.activePeerHint(in: vault, peer: peer)
    }

    func peerLocalTime(
        direct peer: UUID,
        now: Date = Date(),
        localTimeZone: TimeZone = .current
    ) -> PeerLocalTimeSnapshot? {
        guard let tz = peerTimezoneHint(direct: peer)?.tz else { return nil }
        return PeerLocalTimePolicy.evaluate(peerTimeZoneID: tz, localTimeZone: localTimeZone, now: now)
    }

    func isLocalTimeSharingEnabled() -> Bool {
        _ = revision
        return PeerTimezoneStore.isSharingEnabled(in: vault)
    }

    func setLocalTimeSharing(_ enabled: Bool) {
        guard let vault else { return }
        try? PeerTimezoneStore.setSharing(in: vault, enabled: enabled, now: now)
        revision += 1
    }
}
#endif
