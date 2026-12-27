import CryptoKit
import Foundation
import LibSignalClient
import VipiCore

/// Ownership: Signal Sender Keys engine for Universal Groups v2 (`250–500` members), built directly
/// on `LibSignalClient v0.105.0` and `DurableSignalStore` (`"sender-key"`).
/// Threading: Every key mutation, rotation, encryption, decryption, and quarantine update runs inside
/// a single `MessageVault` transaction so chain state and metadata never diverge across crashes.
/// Security: Enforces mandatory Sender Key rotation on `REMOVE` / departure / age >= 7d / count >= 2,000,
/// binds canonical `distributionId == groupID` and `ProtocolAddress(userID.lowercased(), deviceId: 1)`
/// matching Android byte-for-byte, validates `SenderKeyMessage.distributionId` before `groupDecrypt`,
/// and never leaks secrets into logs or errors.
struct GroupSenderKeyMeta: Codable, Equatable, Sendable {
    let distribution_id: UUID
    var key_generation: Int
    var created_at_ms: Int64
    var messages_sent: Int
    var distributed_to_devices: [String: String]
    var needs_rotation: Bool
    var pending_bootstrap_peers: [String]? = nil
    var distributed_to_epochs: [String: Int]? = nil
}

struct GroupSKDMSkipState: Codable, Equatable, Sendable {
    enum Reason: String, Codable, Equatable, Sendable {
        case skippedBlocked = "skipped_blocked"
        case staleDevice = "stale_device"
        case queueFull = "queue_full"
        case localError = "local_error"
    }

    let device_id: UUID
    let reason: Reason
    var attempts: Int
    var next_retry_at_ms: Int64
}

struct GroupV2QuarantinedBroadcast: Codable, Equatable, Sendable {
    let group_id: UUID
    let seq: Int
    let message_id: UUID
    let sender_id: UUID
    let sender_device_id: UUID
    let epoch: Int
    let kind: String
    let cipher_type: Int
    let ciphertext: Data
    let attachment_ids: [UUID]
    let silent: Bool
    let created_at: String
    let expires_at: String
    let quarantined_at_ms: Int64
}

struct GroupV2SealedSKDMEnvelope: Codable, Equatable, Sendable {
    let id: UUID
    let recipient_id: UUID
    let recipient_device_id: UUID
    let cipher_type: Int
    let ciphertext: Data
}

final class GroupsV2SenderKeys: @unchecked Sendable {
    enum Failure: Error, Equatable {
        case rotationRequired
        case missingSenderKey
        case distributionMismatch
        case invalidPayload
        case invalidCiphertext
        case identityNotPinned
    }

    static let metaKind = "group-sk-meta"
    static let messageCountKind = "group-sk-count"
    static let skipBackoffKind = "group-sk-skip"
    static let quarantineKind = "group-sk-quarantine"
    static let skdmReceiptKind = "group-skdm-envelope"
    static let pendingBroadcastKind = "group-broadcast-pending"
    /// Canonical list of all device-scoped Groups v2 vault kinds cleared on local device replacement.
    static let allDeviceVaultKinds: [String] = [
        "sender-key",
        metaKind,
        messageCountKind,
        skipBackoffKind,
        quarantineKind,
        controlQuarantineKind,
        peerKeyGenKind,
        skdmReceiptKind,
        pendingBroadcastKind,
        GroupsV2CryptoWorker.cursorKind,
        GroupsV2CryptoWorker.failedControlKind
    ]
    static let maxQuarantinedPerGroup = 128
    static let senderKeyCipherType = 7
    static let baseBackoffMs: Int64 = 60_000
    static let maxBackoffMs: Int64 = 3_600_000

    let vault: MessageVault
    let core: MessagingCore
    private let context = NullContext()

    init(vault: MessageVault, core: MessagingCore) {
        self.vault = vault
        self.core = core
    }

    static func senderAddress(for userID: UUID) throws -> ProtocolAddress {
        try ProtocolAddress(name: userID.uuidString.lowercased(), deviceId: 1)
    }

    static func nextBackoffDelayMs(attempts: Int) -> Int64 {
        let shift = min(max(0, attempts - 1), 10)
        return min(maxBackoffMs, baseBackoffMs << shift)
    }

    private func localAddress() throws -> ProtocolAddress {
        try Self.senderAddress(for: vault.account)
    }

    private func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    private func skipKey(groupID: UUID, userID: UUID) -> String {
        "\(key(groupID))/\(key(userID))"
    }

    // MARK: - Metadata, Message Counter & Rotation Policy

    func messageCountInTransaction(for groupID: UUID, fallbackMeta: GroupSenderKeyMeta? = nil) throws -> Int {
        if let raw = try vault.get(Self.messageCountKind, key(groupID)),
            let parsed = Int(String(decoding: raw, as: UTF8.self)), parsed >= 0
        {
            return parsed
        }
        return fallbackMeta?.messages_sent ?? 0
    }

    func meta(for groupID: UUID) throws -> GroupSenderKeyMeta? {
        try vault.readTransaction { try metaInTransaction(for: groupID) }
    }

    func metaInTransaction(for groupID: UUID) throws -> GroupSenderKeyMeta? {
        guard let bytes = try vault.get(Self.metaKind, key(groupID)) else { return nil }
        var decoded = try JSONDecoder().decode(GroupSenderKeyMeta.self, from: bytes)
        decoded.messages_sent = try messageCountInTransaction(for: groupID, fallbackMeta: decoded)
        return decoded
    }

    func evaluateRotationInTransaction(
        groupID: UUID, nowMs: Int64, serverKeyGeneration: Int = 1, deviceReplaced: Bool = false
    ) throws -> SenderKeyRotationDecision {
        guard let meta = try metaInTransaction(for: groupID) else {
            return SenderKeyRotationDecision(mustRotate: true, reasons: [.keyGenerationAdvanced])
        }
        let state = SenderKeyRotationState(
            keyGeneration: meta.key_generation,
            serverKeyGeneration: max(serverKeyGeneration, meta.key_generation),
            createdAtMs: meta.created_at_ms,
            messagesSent: meta.messages_sent,
            memberRemovedSinceLastSend: meta.needs_rotation,
            deviceReplaced: deviceReplaced)
        return SenderKeyRotationPolicy.evaluate(state: state, nowMs: nowMs)
    }

    /// Marks the local Sender Key for mandatory rotation before the next group broadcast
    /// (e.g. after any member removal, departure, or peer block).
    /// Pass `clearInboundSenderKey: true` ONLY after an authenticated `REMOVE` control or local
    /// block has taken effect; unauthenticated server roster diffs must preserve the departed
    /// peer's inbound Sender Key long enough to decrypt retained `kind="control"` broadcasts
    /// (e.g. `leaveV2` or a deleted admin's final `TITLE_ROTATED` control under `A-P1-2`).
    func markRotationNeeded(
        groupID: UUID, removedUserID: UUID? = nil, clearInboundSenderKey: Bool = false
    ) throws {
        try vault.transaction {
            try markRotationNeededInTransaction(
                groupID: groupID, removedUserID: removedUserID, clearInboundSenderKey: clearInboundSenderKey)
        }
    }

    func markRotationNeededInTransaction(
        groupID: UUID, removedUserID: UUID? = nil, clearInboundSenderKey: Bool = false
    ) throws {
        let gKey = key(groupID)
        if var existing = try metaInTransaction(for: groupID) {
            existing.needs_rotation = true
            if let removedUserID {
                existing.distributed_to_devices.removeValue(forKey: key(removedUserID))
            }
            try vault.put(Self.metaKind, gKey, JSONEncoder().encode(existing))
        }
        if let removedUserID {
            try vault.remove(Self.skipBackoffKind, skipKey(groupID: groupID, userID: removedUserID))
            if clearInboundSenderKey {
                try clearPeerInboundStateInTransaction(groupID: groupID, userID: removedUserID)
            }
        }
    }

    /// Clears a departed or newly re-added peer's inbound Sender Key, skip backoff, and monotonic
    /// `key_generation` floor so a kick/leave → re-invite cycle can cleanly accept their fresh
    /// `keyGeneration == 1` SKDM (`R4-P0-5`).
    func clearPeerInboundStateInTransaction(groupID: UUID, userID: UUID) throws {
        let scopeKey = "\(key(groupID))/\(key(userID))"
        try vault.remove(Self.peerKeyGenKind, scopeKey)
        try vault.remove(Self.skipBackoffKind, scopeKey)
        let remote = try Self.senderAddress(for: userID)
        try core.store.removeSenderKey(from: remote, distributionId: groupID)
    }

    /// Immediately wipes the local sending Sender Key record and generates a brand-new chain key +
    /// Ed25519 signing key (`SenderKeyDistributionMessage`), guaranteeing cryptographic forward secrecy.
    @discardableResult
    func rotateLocalSenderKey(groupID: UUID, nowMs: Int64, serverKeyGeneration: Int = 1) throws -> (
        skdm: SenderKeyDistributionMessage, meta: GroupSenderKeyMeta
    ) {
        try vault.transaction {
            try rotateLocalSenderKeyInTransaction(
                groupID: groupID, nowMs: nowMs, serverKeyGeneration: serverKeyGeneration)
        }
    }

    @discardableResult
    func rotateLocalSenderKeyInTransaction(
        groupID: UUID, nowMs: Int64, serverKeyGeneration: Int = 1
    ) throws -> (skdm: SenderKeyDistributionMessage, meta: GroupSenderKeyMeta) {
        let local = try localAddress()
        try core.store.removeSenderKey(from: local, distributionId: groupID)
        let skdm = try SenderKeyDistributionMessage(
            from: local, distributionId: groupID, store: core.store, context: context)
        let prevMeta = try metaInTransaction(for: groupID)
        let prevGen = prevMeta?.key_generation ?? 0
        let nextGen = max(prevGen + 1, serverKeyGeneration)
        let fresh = GroupSenderKeyMeta(
            distribution_id: groupID,
            key_generation: nextGen,
            created_at_ms: nowMs,
            messages_sent: 0,
            distributed_to_devices: [:],
            needs_rotation: false,
            pending_bootstrap_peers: prevMeta?.pending_bootstrap_peers,
            distributed_to_epochs: nil)
        try vault.put(Self.metaKind, key(groupID), JSONEncoder().encode(fresh))
        try vault.put(Self.messageCountKind, key(groupID), Data("0".utf8))
        return (skdm, fresh)
    }

    /// Ensures a valid, non-stale local Sender Key exists, rotating immediately when mandatory
    /// forward-secrecy or hygiene triggers apply (`REMOVE`, `>= 7d`, `>= 2,000` msgs, device replace).
    func ensureLocalDistributionMessage(
        groupID: UUID, nowMs: Int64, serverKeyGeneration: Int = 1, deviceReplaced: Bool = false
    ) throws -> (skdm: SenderKeyDistributionMessage, meta: GroupSenderKeyMeta, rotated: Bool) {
        try vault.transaction {
            let decision = try evaluateRotationInTransaction(
                groupID: groupID, nowMs: nowMs, serverKeyGeneration: serverKeyGeneration,
                deviceReplaced: deviceReplaced)
            let local = try localAddress()
            let hasRecord =
                try core.store.loadSenderKey(
                    from: local, distributionId: groupID, context: context) != nil
            if decision.mustRotate || !hasRecord {
                let created = try rotateLocalSenderKeyInTransaction(
                    groupID: groupID, nowMs: nowMs, serverKeyGeneration: serverKeyGeneration)
                return (created.skdm, created.meta, true)
            }
            let skdm = try SenderKeyDistributionMessage(
                from: local, distributionId: groupID, store: core.store, context: context)
            guard let existing = try metaInTransaction(for: groupID) else {
                throw Failure.rotationRequired
            }
            return (skdm, existing, false)
        }
    }

    // MARK: - SKDM Skip / Backoff Persistence

    func skipState(groupID: UUID, userID: UUID) throws -> GroupSKDMSkipState? {
        try vault.readTransaction {
            try skipStateInTransaction(groupID: groupID, userID: userID)
        }
    }

    func skipStateInTransaction(groupID: UUID, userID: UUID) throws -> GroupSKDMSkipState? {
        guard let raw = try vault.get(Self.skipBackoffKind, skipKey(groupID: groupID, userID: userID)) else {
            return nil
        }
        return try? JSONDecoder().decode(GroupSKDMSkipState.self, from: raw)
    }

    func recordSkipBackoff(
        groupID: UUID,
        entries: [(userID: UUID, deviceID: UUID, reason: GroupSKDMSkipState.Reason)],
        nowMs: Int64
    ) throws {
        guard !entries.isEmpty else { return }
        try vault.transaction {
            let encoder = JSONEncoder()
            for entry in entries {
                let rowKey = skipKey(groupID: groupID, userID: entry.userID)
                let next: GroupSKDMSkipState
                if entry.reason == .skippedBlocked {
                    next = GroupSKDMSkipState(
                        device_id: entry.deviceID,
                        reason: .skippedBlocked,
                        attempts: 1,
                        next_retry_at_ms: Int64.max)
                } else {
                    let prior = try skipStateInTransaction(groupID: groupID, userID: entry.userID)
                    let attempts =
                        (prior?.device_id == entry.deviceID && prior?.reason != .skippedBlocked)
                        ? min((prior?.attempts ?? 0) + 1, 20)
                        : 1
                    let delay = Self.nextBackoffDelayMs(attempts: attempts)
                    let retryAt = nowMs <= Int64.max - delay ? nowMs + delay : Int64.max
                    next = GroupSKDMSkipState(
                        device_id: entry.deviceID,
                        reason: entry.reason,
                        attempts: attempts,
                        next_retry_at_ms: retryAt)
                }
                try vault.put(Self.skipBackoffKind, rowKey, encoder.encode(next))
            }
        }
    }

    // MARK: - Best-Effort Non-Blocking SKDM Distribution

    func recipientsNeedingDistribution(
        groupID: UUID,
        activeMembers: [GroupMember],
        blockedPeers: Set<UUID>,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        largeGroupAutoAccept: Bool = false,
        bypassBackoff: Bool = false
    ) throws -> [GroupMember] {
        try vault.readTransaction {
            let distributed = try metaInTransaction(for: groupID)?.distributed_to_devices ?? [:]
            return activeMembers.filter { member in
                guard member.user_id != vault.account,
                    !blockedPeers.contains(member.user_id),
                    let deviceID = member.device_id
                else { return false }
                let peerKey = key(member.user_id)
                if (try? vault.get("blocked", peerKey)) != nil { return false }
                if (try? SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey)) == true {
                    return false
                }
                if distributed[peerKey] == key(deviceID) {
                    return false
                }
                if !bypassBackoff,
                    let skip = try? skipStateInTransaction(groupID: groupID, userID: member.user_id),
                    skip.device_id == deviceID
                {
                    if skip.reason == .skippedBlocked || nowMs < skip.next_retry_at_ms {
                        return false
                    }
                }
                return true
            }
        }
    }

    func invalidatePeerDevice(groupID: UUID, userID: UUID) throws {
        try vault.transaction {
            try vault.remove(Self.skipBackoffKind, skipKey(groupID: groupID, userID: userID))
            guard var existing = try metaInTransaction(for: groupID) else { return }
            existing.distributed_to_devices.removeValue(forKey: key(userID))
            try vault.put(Self.metaKind, key(groupID), JSONEncoder().encode(existing))
        }
    }

    /// Seals pairwise `SenderKeyDistributionMessage` envelopes using canonical `VipiCore.GroupV2SKDMPayload`
    /// for every recipient that has an active pinned Signal session, skipping unready or identity-changed
    /// peers so one peer never blocks a 250–500 member group.
    func sealSKDMEnvelopes(
        groupID: UUID,
        epoch _: Int,
        skdm: SenderKeyDistributionMessage,
        keyGeneration: Int,
        recipients: [GroupMember],
        bootstrapPacketZlib: Data? = nil,
        bootstrapTargets: Set<UUID> = []
    ) throws -> (envelopes: [GroupV2SealedSKDMEnvelope], skippedPeers: [UUID]) {
        let skdmB64 = skdm.serialize().base64EncodedString()
        let bootstrapB64 = bootstrapPacketZlib?.base64EncodedString()
        let gid = key(groupID)
        let selfID = key(vault.account)
        let selfDeviceID = key(core.device.id)
        return try vault.transaction {
            let local = try localAddress()
            var envelopes: [GroupV2SealedSKDMEnvelope] = []
            var skipped: [UUID] = []
            envelopes.reserveCapacity(recipients.count)
            for member in recipients {
                guard member.user_id != vault.account, let deviceID = member.device_id else {
                    skipped.append(member.user_id)
                    continue
                }
                let peerKey = key(member.user_id)
                guard try vault.get("blocked", peerKey) == nil,
                    !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey)),
                    try vault.get("peer-device", peerKey) == Data(key(deviceID).utf8)
                else {
                    skipped.append(member.user_id)
                    continue
                }
                let address = try Self.senderAddress(for: member.user_id)
                guard try core.store.loadSession(for: address, context: context) != nil else {
                    skipped.append(member.user_id)
                    continue
                }
                let includeBootstrap =
                    bootstrapB64 != nil
                    && (bootstrapTargets.isEmpty || bootstrapTargets.contains(member.user_id))
                let payload = GroupV2SKDMPayload(
                    groupID: gid,
                    distributionID: gid,
                    senderID: selfID,
                    senderDeviceID: selfDeviceID,
                    keyGeneration: keyGeneration,
                    skdmB64: skdmB64,
                    bootstrapRosterZlib: includeBootstrap ? bootstrapB64 : nil)
                let clear = try payload.encode()
                let cipher = try signalEncrypt(
                    message: clear, for: address, localAddress: local,
                    sessionStore: core.store, identityStore: core.store, context: context)
                let serialized = cipher.serialize()
                let cipherType = Int(cipher.messageType.rawValue)
                guard [2, 3].contains(cipherType), (32...65_536).contains(serialized.count) else {
                    skipped.append(member.user_id)
                    continue
                }
                envelopes.append(
                    GroupV2SealedSKDMEnvelope(
                        id: UUID(),
                        recipient_id: member.user_id,
                        recipient_device_id: deviceID,
                        cipher_type: cipherType,
                        ciphertext: serialized))
            }
            return (envelopes, skipped)
        }
    }

    /// Persists peers that must receive a matching `BootstrapRosterPacket` once the local approved
    /// roster matches the server snapshot (prevents back-to-back `approveJoin` starvation).
    func markBootstrapNeededPeersInTransaction(groupID: UUID, peerIDs: Set<UUID>) throws {
        let targets = peerIDs.filter { $0 != vault.account }.map(key)
        guard !targets.isEmpty else { return }
        for peerKey in targets {
            if (try? vault.get("blocked", peerKey)) == nil {
                try vault.remove(Self.skipBackoffKind, "\(key(groupID))/\(peerKey)")
            }
        }
        var existing =
            try metaInTransaction(for: groupID)
            ?? GroupSenderKeyMeta(
                distribution_id: groupID, key_generation: 1, created_at_ms: 0, messages_sent: 0,
                distributed_to_devices: [:], needs_rotation: false)
        var pending = Set(existing.pending_bootstrap_peers ?? [])
        for peerKey in targets {
            pending.insert(peerKey)
            existing.distributed_to_devices.removeValue(forKey: peerKey)
        }
        existing.pending_bootstrap_peers = pending.sorted()
        try vault.put(Self.metaKind, key(groupID), JSONEncoder().encode(existing))
    }

    /// Collects peers needing a matching `BootstrapRosterPacket`: explicit `pending_bootstrap_peers`
    /// plus members added at/after `priorApprovedEpoch` whose last delivered SKDM predates `currentEpoch`
    /// (never touching settled older members in large rooms).
    func peersNeedingBootstrapInTransaction(
        groupID: UUID,
        activeMembers: [GroupMember],
        blockedPeers: Set<UUID>,
        currentEpoch: Int,
        priorApprovedEpoch: Int?
    ) throws -> Set<UUID> {
        guard let existing = try metaInTransaction(for: groupID) else { return [] }
        let byID = Dictionary(uniqueKeysWithValues: activeMembers.map { ($0.user_id, $0) })
        var result = Set<UUID>()
        for rawID in existing.pending_bootstrap_peers ?? [] {
            guard let uid = UUID(uuidString: rawID),
                uid != vault.account,
                !blockedPeers.contains(uid),
                let member = byID[uid],
                member.device_id != nil,
                (try? vault.get("blocked", key(uid))) == nil
            else { continue }
            result.insert(uid)
        }
        if let priorApprovedEpoch, currentEpoch > priorApprovedEpoch {
            let deliveredEpochs = existing.distributed_to_epochs ?? [:]
            for member in activeMembers {
                guard member.user_id != vault.account,
                    member.device_id != nil,
                    !blockedPeers.contains(member.user_id),
                    (try? vault.get("blocked", key(member.user_id))) == nil
                else { continue }
                let sentEpoch = deliveredEpochs[key(member.user_id)] ?? 0
                if member.joined_epoch >= priorApprovedEpoch && sentEpoch < currentEpoch {
                    result.insert(member.user_id)
                }
            }
        }
        return result
    }

    func recordDistributed(
        groupID: UUID,
        delivered: [(userID: UUID, deviceID: UUID)],
        epoch: Int? = nil,
        bootstrappedPeers: Set<UUID> = []
    ) throws {
        guard !delivered.isEmpty else { return }
        try vault.transaction {
            guard var existing = try metaInTransaction(for: groupID) else { return }
            var epochs = existing.distributed_to_epochs ?? [:]
            for (userID, deviceID) in delivered {
                let peerKey = key(userID)
                existing.distributed_to_devices[peerKey] = key(deviceID)
                if let epoch, epoch > 0 {
                    epochs[peerKey] = epoch
                }
                try vault.remove(Self.skipBackoffKind, skipKey(groupID: groupID, userID: userID))
            }
            existing.distributed_to_epochs = epochs.isEmpty ? nil : epochs
            if !bootstrappedPeers.isEmpty, let priorPending = existing.pending_bootstrap_peers {
                let cleared = Set(bootstrappedPeers.map(key))
                let remaining = priorPending.filter { !cleared.contains($0) }
                existing.pending_bootstrap_peers = remaining.isEmpty ? nil : remaining
            }
            try vault.put(Self.metaKind, key(groupID), JSONEncoder().encode(existing))
        }
    }

    // MARK: - Single-Ciphertext Group Encrypt & Decrypt

    /// Encrypts 1 single Sender Key broadcast ciphertext (`cipher_type = 7`) for the group.
    /// Increments only the tiny `"group-sk-count"` counter key instead of rewriting `"group-sk-meta"`.
    /// Fails closed with `.rotationRequired` if mandatory rotation has not been performed yet.
    func encryptBroadcast(
        _ plaintext: Data, groupID: UUID, nowMs: Int64, serverKeyGeneration: Int = 1
    ) throws -> (ciphertext: Data, cipherType: Int) {
        try vault.transaction {
            try encryptBroadcastInTransaction(
                plaintext, groupID: groupID, nowMs: nowMs, serverKeyGeneration: serverKeyGeneration)
        }
    }

    func encryptBroadcastInTransaction(
        _ plaintext: Data, groupID: UUID, nowMs: Int64, serverKeyGeneration: Int = 1
    ) throws -> (ciphertext: Data, cipherType: Int) {
        guard !plaintext.isEmpty, plaintext.count <= 60_000 else { throw Failure.invalidPayload }
        let decision = try evaluateRotationInTransaction(
            groupID: groupID, nowMs: nowMs, serverKeyGeneration: serverKeyGeneration)
        guard !decision.mustRotate, let meta = try metaInTransaction(for: groupID) else {
            throw Failure.rotationRequired
        }
        let local = try localAddress()
        let cipher = try groupEncrypt(
            plaintext, from: local, distributionId: groupID, store: core.store, context: context)
        let serialized = cipher.serialize()
        let cipherType = Int(cipher.messageType.rawValue)
        guard cipherType == Self.senderKeyCipherType, (32...65_536).contains(serialized.count) else {
            throw Failure.invalidCiphertext
        }
        let nextCount = meta.messages_sent + 1
        try vault.put(Self.messageCountKind, key(groupID), Data(String(nextCount).utf8))
        return (serialized, cipherType)
    }

    func processIncomingSKDM(
        _ skdmBytes: Data, from senderID: UUID, groupID: UUID
    ) throws {
        try vault.transaction {
            try processIncomingSKDMInTransaction(skdmBytes, from: senderID, groupID: groupID)
        }
    }

    func processIncomingSKDMInTransaction(
        _ skdmBytes: Data, from senderID: UUID, groupID: UUID
    ) throws {
        let skdm = try SenderKeyDistributionMessage(bytes: skdmBytes)
        guard skdm.distributionId == groupID else { throw Failure.distributionMismatch }
        let remote = try Self.senderAddress(for: senderID)
        try processSenderKeyDistributionMessage(skdm, from: remote, store: core.store, context: context)
    }

    /// Decrypts a pairwise `group_kind == "skdm"` inbox envelope, verifies canonical `VipiCore.GroupV2SKDMPayload`
    /// bindings, processes the Sender Key distribution message into `DurableSignalStore`, and returns the decoded payload.
    /// In large groups (`> 25` members), automatically accepts unverified peer device/identity rotations
    /// (matching Android `GroupsV2SenderKeys`) while strictly enforcing `identityChanged` for safety-number-verified peers.
    func receivePairwiseSKDMEnvelope(
        _ item: GroupIncoming, nowMs: Int64, autoAcceptUnverifiedLargeGroup: Bool = false
    ) throws -> GroupV2SKDMPayload? {
        try vault.transaction {
            try receivePairwiseSKDMEnvelopeInTransaction(
                item, nowMs: nowMs, autoAcceptUnverifiedLargeGroup: autoAcceptUnverifiedLargeGroup)
        }
    }

    func receivePairwiseSKDMEnvelopeInTransaction(
        _ item: GroupIncoming, nowMs: Int64, certNowMs: Int64? = nil, autoAcceptUnverifiedLargeGroup: Bool = false
    ) throws -> GroupV2SKDMPayload? {
        guard item.group_kind == "skdm", item.recipient_device_id == core.device.id,
            item.sender_id != vault.account, item.group_epoch > 0,
            [2, 3, 4].contains(item.cipher_type), (32...65_536).contains(item.ciphertext.count)
        else { throw Failure.invalidPayload }
        let envKey = key(item.id)
        let fp = Data(
            SHA256.hash(
                data: item.ciphertext
                    + Data("skdm/\(item.group_id)/\(item.sender_id)/\(item.sender_device_id)".utf8)))
        if let prior = try vault.get(Self.skdmReceiptKind, envKey) {
            guard prior == fp else { throw MessageJournal.Failure.conflict }
            try vault.put("group-receipt", envKey, Data([1]))
            return nil
        }
        let senderKey = key(item.sender_id)
        let senderDeviceData = Data(key(item.sender_device_id).utf8)
        if try vault.get("blocked", senderKey) != nil
            || vault.get("retired-peer-device", senderKey + "/" + key(item.sender_device_id)) != nil
        {
            // Record receipt so blocked/retired SKDMs dequeue immediately instead of stalling 72h.
            try vault.put(Self.skdmReceiptKind, envKey, fp)
            try vault.put("group-receipt", envKey, Data([1]))
            return nil
        }
        let remote = try Self.senderAddress(for: item.sender_id)
        let local = try localAddress()
        let canAutoAcceptLargeGroup: Bool
        if autoAcceptUnverifiedLargeGroup {
            canAutoAcceptLargeGroup = try SignalKeys.canAutoAcceptLargeGroupIdentityChangeInTransaction(
                vault, peer: item.sender_id)
        } else {
            canAutoAcceptLargeGroup = false
        }
        let previousPeerDevice = try vault.get("peer-device", senderKey)
        if let existingDev = previousPeerDevice, existingDev != senderDeviceData {
            guard canAutoAcceptLargeGroup else {
                throw DurableSignalStore.Failure.identityChanged
            }
            let oldDevice = String(decoding: existingDev, as: UTF8.self)
            if UUID(uuidString: oldDevice) != nil {
                try vault.put("retired-peer-device", senderKey + "/" + oldDevice, Data([1]))
            }
            try vault.remove("session", senderKey + "/1")
            try vault.remove("identity", senderKey + "/1")
            try vault.remove("peer-device", senderKey)
            try vault.remove("pending-claim", senderKey)
            try vault.put("identity-change", senderKey, SignalKeys.acceptedUnverifiedMarker)
            try vault.remove("pending-review-claim", senderKey)
            try SignalKeys.purgeGroupSKDMSkipEntriesInTransaction(vault, peerKey: senderKey)
        } else if canAutoAcceptLargeGroup, item.cipher_type == 3,
            let preKeyMsg = try? PreKeySignalMessage(bytes: item.ciphertext),
            let existingIdentity = try core.store.identity(for: remote, context: context),
            existingIdentity.publicKey.serialize() != preKeyMsg.identityKey.serialize()
        {
            try vault.remove("session", senderKey + "/1")
            try vault.remove("identity", senderKey + "/1")
            try vault.remove("pending-claim", senderKey)
            try vault.put("identity-change", senderKey, SignalKeys.acceptedUnverifiedMarker)
            try vault.remove("pending-review-claim", senderKey)
            try SignalKeys.purgeGroupSKDMSkipEntriesInTransaction(vault, peerKey: senderKey)
        }
        let clear = try decryptPairwiseSKDMInTransaction(
            item, from: remote, to: local, senderKey: senderKey, nowMs: certNowMs ?? nowMs)
        let payload = try GroupV2SKDMPayload.decode(clear)
        guard payload.groupID == key(item.group_id),
            payload.distributionID == key(item.group_id),
            payload.senderID == key(item.sender_id),
            payload.senderDeviceID == key(item.sender_device_id)
        else { throw Failure.invalidPayload }
        let peerGenKey = "\(key(item.group_id))/\(senderKey)"
        let sameSenderDevice = previousPeerDevice == nil || previousPeerDevice == senderDeviceData
        if sameSenderDevice,
            let rawGen = try vault.get(Self.peerKeyGenKind, peerGenKey),
            let lastGen = Int(String(decoding: rawGen, as: UTF8.self)),
            payload.keyGeneration < lastGen
        {
            // Enforce monotonic key_generation per (groupId, senderId) on the same sender device:
            // ignore reordered/stale SKDM while allowing fresh generation 1 after device replacement.
            try vault.put(Self.skdmReceiptKind, envKey, fp)
            try vault.put("group-receipt", envKey, Data([1]))
            return nil
        }
        let skdmBytes = try payload.skdmBytes()
        try processIncomingSKDMInTransaction(skdmBytes, from: item.sender_id, groupID: item.group_id)
        try vault.put(Self.peerKeyGenKind, peerGenKey, Data(String(payload.keyGeneration).utf8))
        try vault.put("peer-device", senderKey, senderDeviceData)
        try vault.put(Self.skdmReceiptKind, envKey, fp)
        try vault.put("group-receipt", envKey, Data([1]))
        return payload
    }

    private func decryptPairwiseSKDMInTransaction(
        _ item: GroupIncoming,
        from remote: ProtocolAddress,
        to local: ProtocolAddress,
        senderKey: String,
        nowMs: Int64
    ) throws -> Data {
        if item.cipher_type == 4 {
            let usmc = try UnidentifiedSenderMessageContent(
                message: item.ciphertext, identityStore: core.store, context: context)
            let cert = usmc.senderCertificate
            guard cert.validate(trustRoots: VipiTrustRoot.defaultTrustRoots, time: UInt64(max(0, nowMs))),
                UUID(uuidString: cert.senderUuid) == item.sender_id, cert.deviceId == 1
            else { throw Failure.invalidPayload }
            let certIdentityData = cert.publicKey.serialize()
            if let pinnedIdentity = try vault.get("identity", senderKey + "/1"),
                pinnedIdentity != certIdentityData
            {
                throw DurableSignalStore.Failure.identityChanged
            }
            let clear: Data
            if usmc.messageType == .preKey {
                clear = try signalDecryptPreKey(
                    message: PreKeySignalMessage(bytes: usmc.contents), from: remote, localAddress: local,
                    sessionStore: core.store, identityStore: core.store, preKeyStore: core.store,
                    signedPreKeyStore: core.store, kyberPreKeyStore: core.store, context: context)
            } else if usmc.messageType == .whisper {
                clear = try signalDecrypt(
                    message: SignalMessage(bytes: usmc.contents), from: remote, to: local,
                    sessionStore: core.store, identityStore: core.store, context: context)
            } else {
                throw Failure.invalidPayload
            }
            guard try vault.get("identity", senderKey + "/1") == certIdentityData else {
                throw DurableSignalStore.Failure.identityChanged
            }
            return clear
        }
        if item.cipher_type == 3 {
            return try signalDecryptPreKey(
                message: PreKeySignalMessage(bytes: item.ciphertext), from: remote, localAddress: local,
                sessionStore: core.store, identityStore: core.store, preKeyStore: core.store,
                signedPreKeyStore: core.store, kyberPreKeyStore: core.store, context: context)
        }
        return try signalDecrypt(
            message: SignalMessage(bytes: item.ciphertext), from: remote, to: local,
            sessionStore: core.store, identityStore: core.store, context: context)
    }

    func decryptBroadcast(_ ciphertext: Data, from senderID: UUID, groupID: UUID) throws -> Data {
        try vault.transaction {
            try decryptBroadcastInTransaction(ciphertext, from: senderID, groupID: groupID)
        }
    }

    func decryptBroadcastInTransaction(_ ciphertext: Data, from senderID: UUID, groupID: UUID) throws -> Data {
        guard (32...65_536).contains(ciphertext.count) else { throw Failure.invalidCiphertext }
        let skm: SenderKeyMessage
        do {
            skm = try SenderKeyMessage(bytes: ciphertext)
        } catch {
            throw Failure.invalidCiphertext
        }
        guard skm.distributionId == groupID else {
            throw Failure.distributionMismatch
        }
        let remote = try Self.senderAddress(for: senderID)
        guard try core.store.loadSenderKey(from: remote, distributionId: groupID, context: context) != nil else {
            throw Failure.missingSenderKey
        }
        return try groupDecrypt(ciphertext, from: remote, store: core.store, context: context)
    }

    /// Removes the stored Sender Key for `(senderID, groupID)` (used on reinstall recovery or removal).
    func clearSenderKey(from senderID: UUID, groupID: UUID) throws {
        try vault.transaction {
            try core.store.removeSenderKey(from: try Self.senderAddress(for: senderID), distributionId: groupID)
        }
    }
}
