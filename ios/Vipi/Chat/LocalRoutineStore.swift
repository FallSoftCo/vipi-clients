import Foundation
import VipiCore

/// Per-contact etiquette override and urgent-knock cooldown state stored in `MessageVault`.
struct ContactEtiquettePolicyRecord: Codable, Equatable, Sendable {
    var override: ContactEtiquetteOverride = .default
    var vipUrgentOnly: Bool = false
    var allowCustomSound: Bool = true
    var lastUrgentKnockAtMs: Int64? = nil

    var isDefault: Bool {
        override == .default && !vipUrgentOnly && allowCustomSound && lastUrgentKnockAtMs == nil
    }
}

/// Ownership: Vault-backed persistence, trust gating, timezone-travel revisioning, and
/// E2EE `routine_hint` piggyback state for the unified `LocalRoutine` engine.
/// Threading: Core vault operations run synchronously inside `MessageVault` transactions.
/// Security: Strictly gated OFF for Message Requests, blocked peers, guests, and unreviewed
/// identity changes; rounds shared windows to 30-min multiples with zero custom labels.
enum LocalRoutineStore {
    static let localScheduleKind = "routine-local"
    static let localScheduleID = "current"
    static let peerHintKind = "peer-routine-hint"
    static let sentReceiptKind = "sent-routine-hint"
    static let contactPolicyKind = "etiquette-contact-policy"
    private static let localSnapshotKind = "routine-hint-local"
    private static let localSnapshotID = "current"
    private static let localKind = "local"
    private static let localMaxRevisionID = "routine-hint-max-rev"
    private static let privacyKind = "privacy"
    private static let globalUrgentKnockID = "etiquette-urgent-knock"
    private static let deviceEtiquetteID = "etiquette-device-preference"

    private struct LocalSnapshot: Codable, Equatable {
        let revision: Int64
        let fingerprint: String
        let hint: PeerRoutineHint
    }

    private struct SentReceipt: Codable, Equatable {
        let revision: Int64
        let fingerprint: String
    }

    private struct ContactGuestProbe: Decodable {
        let is_guest: Bool?
    }

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    private static func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    private static func receiptKey(peer: UUID, deviceKey: String) -> String {
        "\(key(peer))/\(deviceKey)"
    }

    // MARK: - Unified Local Schedule (`routine-local`)

    static func defaultSchedule(tz: String = TimeZone.current.identifier) -> LocalRoutineSchedule {
        let cleanTz = PeerTimezoneHint.normalizeTimezoneID(tz) ?? "UTC"
        return LocalRoutineSchedule(
            tz: cleanTz,
            blocks: [],
            shareRoutineHint: true,
            serverQuietWindowEnabled: false,
            exception: nil
        )
    }

    static func loadScheduleInTransaction(
        _ vault: MessageVault,
        fallbackTz: String = TimeZone.current.identifier
    ) throws -> LocalRoutineSchedule {
        guard let bytes = try vault.get(localScheduleKind, localScheduleID),
            let decoded = try? decoder.decode(LocalRoutineSchedule.self, from: bytes)
        else {
            return defaultSchedule(tz: fallbackTz)
        }
        return decoded
    }

    static func loadSchedule(
        in vault: MessageVault?,
        fallbackTz: String = TimeZone.current.identifier
    ) -> LocalRoutineSchedule {
        guard let vault else { return defaultSchedule(tz: fallbackTz) }
        return
            (try? vault.readTransaction {
                try loadScheduleInTransaction(vault, fallbackTz: fallbackTz)
            }) ?? defaultSchedule(tz: fallbackTz)
    }

    static func saveSchedule(
        in vault: MessageVault,
        schedule: LocalRoutineSchedule,
        now: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws {
        try vault.transaction {
            try saveScheduleInTransaction(vault, schedule: schedule, now: now)
        }
    }

    static func saveScheduleInTransaction(
        _ vault: MessageVault,
        schedule: LocalRoutineSchedule,
        now: Int64
    ) throws {
        try vault.put(localScheduleKind, localScheduleID, encoder.encode(schedule))
        _ = try reconcileLocalSnapshotInTransaction(
            vault,
            schedule: schedule,
            now: now,
            createTombstoneIfMissing: !schedule.shareRoutineHint
        )
    }

    @discardableResult
    static func applyTimezoneTravelIfNeeded(
        in vault: MessageVault,
        newTz: String = TimeZone.current.identifier,
        now: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws -> TimezoneTravelResult {
        try vault.transaction {
            try applyTimezoneTravelInTransaction(vault, newTz: newTz, now: now)
        }
    }

    @discardableResult
    static func applyTimezoneTravelInTransaction(
        _ vault: MessageVault,
        newTz: String,
        now: Int64
    ) throws -> TimezoneTravelResult {
        let current = try loadScheduleInTransaction(vault, fallbackTz: newTz)
        let prevRevision = try currentMaxRevisionInTransaction(vault)
        let result = LocalRoutineEngine.applyTimezoneTravel(
            schedule: current,
            newTz: newTz,
            nowMs: now,
            previousRevision: prevRevision
        )
        if result.tzChanged {
            try vault.put(localScheduleKind, localScheduleID, encoder.encode(result.updatedSchedule))
            try vault.put(localKind, localMaxRevisionID, Data(String(result.revision).utf8))
            _ = try reconcileLocalSnapshotInTransaction(
                vault,
                schedule: result.updatedSchedule,
                now: result.revision,
                createTombstoneIfMissing: false
            )
        }
        return result
    }

    // MARK: - Global Urgent Knock Toggle (Default OFF) & Per-Contact Policy

    static func isGlobalUrgentKnockEnabledInTransaction(_ vault: MessageVault) throws -> Bool {
        try vault.get(privacyKind, globalUrgentKnockID) == Data([1])
    }

    static func isGlobalUrgentKnockEnabled(in vault: MessageVault?) -> Bool {
        guard let vault else { return false }
        return (try? vault.readTransaction { try isGlobalUrgentKnockEnabledInTransaction(vault) }) ?? false
    }

    static func setGlobalUrgentKnockEnabled(in vault: MessageVault, enabled: Bool) throws {
        try vault.transaction {
            try vault.put(privacyKind, globalUrgentKnockID, Data([enabled ? 1 : 0]))
        }
    }

    static func deviceEtiquettePreferenceInTransaction(_ vault: MessageVault) throws -> GroupEtiquettePreference {
        guard let bytes = try vault.get(privacyKind, deviceEtiquetteID),
            let decoded = try? decoder.decode(GroupEtiquettePreference.self, from: bytes)
        else {
            return .default
        }
        return decoded.normalized()
    }

    static func deviceEtiquettePreference(in vault: MessageVault?) -> GroupEtiquettePreference {
        guard let vault else { return .default }
        return (try? vault.readTransaction { try deviceEtiquettePreferenceInTransaction(vault) }) ?? .default
    }

    static func saveDeviceEtiquettePreference(
        in vault: MessageVault, preference: GroupEtiquettePreference
    ) throws {
        let normalized = preference.normalized()
        try vault.transaction {
            if normalized.mode == .default {
                try vault.remove(privacyKind, deviceEtiquetteID)
            } else {
                try vault.put(privacyKind, deviceEtiquetteID, encoder.encode(normalized))
            }
        }
    }

    static func contactPolicyInTransaction(
        _ vault: MessageVault,
        peer: UUID
    ) throws -> ContactEtiquettePolicyRecord {
        guard let bytes = try vault.get(contactPolicyKind, key(peer)),
            let decoded = try? decoder.decode(ContactEtiquettePolicyRecord.self, from: bytes)
        else {
            return ContactEtiquettePolicyRecord()
        }
        return decoded
    }

    static func saveContactPolicyInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        policy: ContactEtiquettePolicyRecord
    ) throws {
        let peerKey = key(peer)
        if policy.isDefault {
            try vault.remove(contactPolicyKind, peerKey)
        } else {
            try vault.put(contactPolicyKind, peerKey, encoder.encode(policy))
        }
    }

    static func saveContactPolicy(
        in vault: MessageVault,
        peer: UUID,
        policy: ContactEtiquettePolicyRecord
    ) throws {
        try vault.transaction {
            try saveContactPolicyInTransaction(vault, peer: peer, policy: policy)
        }
    }

    static func recordUrgentKnockInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        atMs: Int64
    ) throws {
        var policy = try contactPolicyInTransaction(vault, peer: peer)
        policy.lastUrgentKnockAtMs = atMs
        try saveContactPolicyInTransaction(vault, peer: peer, policy: policy)
    }

    // MARK: - Trust Gating

    static func isGuestPeerInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        guard let bytes = try vault.get("contact", key(peer)),
            let probe = try? decoder.decode(ContactGuestProbe.self, from: bytes)
        else { return false }
        return probe.is_guest == true
    }

    static func trustContextInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        isGuestAccount: Bool = false,
        isGuestPeer: Bool? = nil
    ) throws -> EtiquetteTrustContext {
        guard peer != vault.account else {
            return EtiquetteTrustContext(isTrusted: false, isBlocked: false, isGuest: isGuestAccount)
        }
        let peerKey = key(peer)
        let blocked = try vault.get("blocked", peerKey) != nil
        let identityChanged = try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey)
        let trusted = try MessageRequests.isTrustedInTransaction(vault, peer: peer)
        let peerGuest: Bool
        if let explicit = isGuestPeer {
            peerGuest = explicit
        } else {
            peerGuest = try isGuestPeerInTransaction(vault, peer: peer)
        }
        return EtiquetteTrustContext(
            isTrusted: trusted,
            isBlocked: blocked,
            isGuest: isGuestAccount || peerGuest,
            hasUnreviewedIdentityChange: identityChanged
        )
    }

    // MARK: - Outbound Piggyback & Receipts

    private static func currentMaxRevisionInTransaction(_ vault: MessageVault) throws -> Int64 {
        try vault.get(localKind, localMaxRevisionID)
            .flatMap { Int64(String(decoding: $0, as: UTF8.self)) } ?? 0
    }

    private static func bumpRevisionInTransaction(_ vault: MessageVault, now: Int64) throws -> Int64 {
        let current = try currentMaxRevisionInTransaction(vault)
        let safeNow = max(1, now)
        let next = current < Int64.max ? max(current + 1, safeNow) : Int64.max
        try vault.put(localKind, localMaxRevisionID, Data(String(next).utf8))
        return next
    }

    static func hintFingerprint(_ hint: PeerRoutineHint) -> String {
        guard hint.enabled else { return "0|" }
        let parts = hint.windows.map { "\($0.kind.rawValue):\($0.days):\($0.startMin)-\($0.endMin)" }
        return "1|\(hint.tz ?? "")|\(parts.joined(separator: ","))"
    }

    private static func reconcileLocalSnapshotInTransaction(
        _ vault: MessageVault,
        schedule: LocalRoutineSchedule,
        now: Int64,
        createTombstoneIfMissing: Bool
    ) throws -> LocalSnapshot? {
        let existing = try vault.get(localSnapshotKind, localSnapshotID).flatMap {
            try? decoder.decode(LocalSnapshot.self, from: $0)
        }
        let fullTrust = EtiquetteTrustContext(isTrusted: true)
        guard let probe = LocalRoutineEngine.deriveRoutineHint(schedule: schedule, revision: 1, trust: fullTrust)
        else { return nil }
        let desiredFp = hintFingerprint(probe)
        if let existing, existing.fingerprint == desiredFp {
            return existing
        }
        if !probe.enabled {
            let hasPriorSent = try !vault.ids(sentReceiptKind).isEmpty
            guard createTombstoneIfMissing || existing != nil || hasPriorSent else { return nil }
        }
        let revision = try bumpRevisionInTransaction(vault, now: now)
        guard
            let updated = LocalRoutineEngine.deriveRoutineHint(
                schedule: schedule, revision: revision, trust: fullTrust
            )
        else { return nil }
        let snapshot = LocalSnapshot(revision: revision, fingerprint: desiredFp, hint: updated)
        try vault.put(localSnapshotKind, localSnapshotID, encoder.encode(snapshot))
        return snapshot
    }

    /// Resolves whether a `routine_hint` payload should be piggybacked on an outgoing 1:1 message.
    /// Hard OFF for unaccepted Message Requests, blocked peers, guests, and unreviewed identity changes.
    static func outboundRoutineHintIfNeededInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        peerDevice: UUID? = nil,
        isGuestAccount: Bool = false,
        isGuestPeer: Bool? = nil,
        currentTimeZoneID: String = TimeZone.current.identifier,
        now: Int64
    ) throws -> PeerRoutineHint? {
        let trust = try trustContextInTransaction(
            vault, peer: peer, isGuestAccount: isGuestAccount, isGuestPeer: isGuestPeer)
        guard trust.canShareOrAcceptProfileHints else { return nil }

        let peerKey = key(peer)
        let resolvedDeviceKey: String
        if let peerDevice {
            resolvedDeviceKey = key(peerDevice)
        } else if let target = try vault.get("peer-device", peerKey) {
            resolvedDeviceKey = String(decoding: target, as: UTF8.self)
        } else {
            return nil
        }

        let schedule = try loadScheduleInTransaction(vault, fallbackTz: currentTimeZoneID)
        guard
            let snapshot = try reconcileLocalSnapshotInTransaction(
                vault, schedule: schedule, now: now, createTombstoneIfMissing: false
            )
        else { return nil }

        let receiptID = receiptKey(peer: peer, deviceKey: resolvedDeviceKey)
        let priorReceipt: SentReceipt? = try vault.get(sentReceiptKind, receiptID).flatMap {
            try? decoder.decode(SentReceipt.self, from: $0)
        }
        if !snapshot.hint.enabled {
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

    // MARK: - Inbound Peer Routine Hint

    static func receiveInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        hint: PeerRoutineHint?,
        isGuestAccount: Bool = false,
        isGuestPeer: Bool? = nil
    ) throws {
        guard let hint, let validated = hint.validated() else { return }
        let trust = try trustContextInTransaction(
            vault, peer: peer, isGuestAccount: isGuestAccount, isGuestPeer: isGuestPeer)
        guard trust.canShareOrAcceptProfileHints else { return }
        let peerKey = key(peer)
        let storedRevision: Int64? = try vault.get(peerHintKind, peerKey).flatMap {
            try? decoder.decode(PeerRoutineHint.self, from: $0).revision
        }
        guard
            PeerRoutineHint.shouldAcceptRevision(
                storedRevision: storedRevision, incomingRevision: validated.revision
            )
        else { return }
        try vault.put(peerHintKind, peerKey, encoder.encode(validated))
    }

    static func storedPeerHintInTransaction(_ vault: MessageVault, peer: UUID) throws -> PeerRoutineHint? {
        guard let bytes = try vault.get(peerHintKind, key(peer)),
            let decoded = try? decoder.decode(PeerRoutineHint.self, from: bytes)
        else { return nil }
        return decoded.validated()
    }

    static func activePeerHint(
        in vault: MessageVault,
        peer: UUID,
        isGuestAccount: Bool = false,
        isGuestPeer: Bool? = nil
    ) -> PeerRoutineHint? {
        try? vault.readTransaction {
            let trust = try trustContextInTransaction(
                vault, peer: peer, isGuestAccount: isGuestAccount, isGuestPeer: isGuestPeer)
            guard trust.canShareOrAcceptProfileHints,
                let stored = try storedPeerHintInTransaction(vault, peer: peer),
                stored.enabled
            else { return nil }
            return stored
        }
    }

    // MARK: - Cleanup

    static func wipeDirectInTransaction(_ vault: MessageVault, peer: UUID) throws {
        let peerKey = key(peer)
        try vault.remove(peerHintKind, peerKey)
        try vault.remove(contactPolicyKind, peerKey)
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
    func etiquetteTrustContext(direct peer: UUID) -> EtiquetteTrustContext {
        _ = revision
        return EtiquetteTrustContext(
            isTrusted: !closed && isTrustedLive(peer),
            isBlocked: blockedPeers.contains(peer),
            isGuest: isGuestAccount || isGuestPeer(peer),
            hasUnreviewedIdentityChange: changedIdentities.contains(peer)
        )
    }

    func peerRoutineHint(direct peer: UUID) -> PeerRoutineHint? {
        _ = revision
        let trust = etiquetteTrustContext(direct: peer)
        guard trust.canShareOrAcceptProfileHints, let vault else { return nil }
        return LocalRoutineStore.activePeerHint(
            in: vault, peer: peer, isGuestAccount: isGuestAccount, isGuestPeer: isGuestPeer(peer))
    }

    func localRoutineSchedule() -> LocalRoutineSchedule {
        _ = revision
        return LocalRoutineStore.loadSchedule(in: vault)
    }

    func saveLocalRoutineSchedule(_ schedule: LocalRoutineSchedule, syncServer: Bool = false) throws {
        guard let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        try LocalRoutineStore.saveSchedule(in: vault, schedule: schedule, now: now)
        revision += 1
        if syncServer {
            Task { @MainActor [weak self] in
                try? await self?.syncServerQuietWindow(schedule: schedule)
            }
        }
    }

    func isGlobalUrgentKnockEnabled() -> Bool {
        _ = revision
        return LocalRoutineStore.isGlobalUrgentKnockEnabled(in: vault)
    }

    func setGlobalUrgentKnockEnabled(_ enabled: Bool) throws {
        guard let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        try LocalRoutineStore.setGlobalUrgentKnockEnabled(in: vault, enabled: enabled)
        revision += 1
    }

    func reconcileTimezoneTravelIfNeeded() {
        guard let vault, !closed, !isInBackground, !backgroundGate.isInBackground else { return }
        let currentTz = TimeZone.current.identifier
        guard
            let result = try? LocalRoutineStore.applyTimezoneTravelIfNeeded(
                in: vault, newTz: currentTz, now: now)
        else { return }
        if result.tzChanged {
            revision += 1
            if result.updatedSchedule.serverQuietWindowEnabled {
                Task { @MainActor [weak self] in
                    try? await self?.syncServerQuietWindow(schedule: result.updatedSchedule)
                }
            }
        }
    }

    func deviceEtiquettePreference() -> GroupEtiquettePreference {
        _ = revision
        return LocalRoutineStore.deviceEtiquettePreference(in: vault)
    }

    func syncDeviceEtiquettePreference(_ preference: GroupEtiquettePreference) async throws {
        guard let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        let normalized = preference.normalized()
        try LocalRoutineStore.saveDeviceEtiquettePreference(in: vault, preference: normalized)
        revision += 1
        let schedule = LocalRoutineStore.loadSchedule(in: vault)
        try await syncServerQuietWindow(
            schedule: schedule,
            deviceEtiquette: normalized,
            includeDefaultEtiquette: true
        )
    }

    func syncServerQuietWindow(
        schedule: LocalRoutineSchedule,
        deviceEtiquette: GroupEtiquettePreference? = nil,
        includeDefaultEtiquette: Bool = false
    ) async throws {
        guard ready, !closed, !needsReauthentication, !isGuestAccount, let core else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        let window = LocalRoutineEngine.deriveServerQuietWindow(schedule: schedule, nowMs: now)
        let blocks = window.blocksUtc.map {
            ["start_utc_min": $0.startUtcMin, "end_utc_min": $0.endUtcMin]
        }
        let resolvedPref = (deviceEtiquette ?? LocalRoutineStore.deviceEtiquettePreference(in: vault)).normalized()
        var payload: [String: Any] = ["enabled": window.enabled, "blocks_utc": blocks]
        if includeDefaultEtiquette || resolvedPref.mode != .default {
            payload["etiquette_mode"] = resolvedPref.mode.rawValue
            if resolvedPref.mode == .holdBurst, let holdSec = resolvedPref.effectiveBurstHoldSeconds {
                payload["burst_hold_seconds"] = holdSec
            }
        }
        let _: NoContentResponse = try await request(
            "PUT", "/v1/devices/quiet-window", body: body(payload), device: core.device)
    }
}
#endif
