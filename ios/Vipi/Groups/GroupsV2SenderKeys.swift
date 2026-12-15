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
/// matching Android byte-for-byte, and never leaks secrets into logs or errors.
struct GroupSenderKeyMeta: Codable, Equatable, Sendable {
    let distribution_id: UUID
    var key_generation: Int
    var created_at_ms: Int64
    var messages_sent: Int
    var distributed_to_devices: [String: String]
    var needs_rotation: Bool
}

struct GroupV2SKDMPayload: Codable, Equatable, Sendable {
    static let wireVersion = 2
    static let wireKind = "group-v2-skdm"

    let version: Int
    let kind: String
    let group_id: UUID
    let sender: UUID
    let sender_device_id: UUID
    let epoch: Int
    let key_generation: Int
    let skdm: Data
    var bootstrap_roster_zlib: Data? = nil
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
    static let quarantineKind = "group-sk-quarantine"
    static let skdmReceiptKind = "group-skdm-envelope"
    static let maxQuarantinedPerGroup = 100
    static let senderKeyCipherType = 7

    let vault: MessageVault
    let core: MessagingCore
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()
    private let context = NullContext()

    init(vault: MessageVault, core: MessagingCore) {
        self.vault = vault
        self.core = core
    }

    static func senderAddress(for userID: UUID) throws -> ProtocolAddress {
        try ProtocolAddress(name: userID.uuidString.lowercased(), deviceId: 1)
    }

    private func localAddress() throws -> ProtocolAddress {
        try Self.senderAddress(for: vault.account)
    }

    private func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    private func quarantineKey(groupID: UUID, messageID: UUID) -> String {
        "\(key(groupID))/\(key(messageID))"
    }

    // MARK: - Metadata & Rotation Policy

    func meta(for groupID: UUID) throws -> GroupSenderKeyMeta? {
        try vault.readTransaction { try metaInTransaction(for: groupID) }
    }

    func metaInTransaction(for groupID: UUID) throws -> GroupSenderKeyMeta? {
        guard let bytes = try vault.get(Self.metaKind, key(groupID)) else { return nil }
        return try decoder.decode(GroupSenderKeyMeta.self, from: bytes)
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
    func markRotationNeeded(groupID: UUID, removedUserID: UUID? = nil) throws {
        try vault.transaction {
            try markRotationNeededInTransaction(groupID: groupID, removedUserID: removedUserID)
        }
    }

    func markRotationNeededInTransaction(groupID: UUID, removedUserID: UUID? = nil) throws {
        let gKey = key(groupID)
        if var existing = try metaInTransaction(for: groupID) {
            existing.needs_rotation = true
            if let removedUserID {
                existing.distributed_to_devices.removeValue(forKey: key(removedUserID))
            }
            try vault.put(Self.metaKind, gKey, encoder.encode(existing))
        }
        if let removedUserID {
            let remote = try Self.senderAddress(for: removedUserID)
            try core.store.removeSenderKey(from: remote, distributionId: groupID)
        }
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
        let prevGen = try metaInTransaction(for: groupID)?.key_generation ?? 0
        let nextGen = max(prevGen + 1, serverKeyGeneration)
        let fresh = GroupSenderKeyMeta(
            distribution_id: groupID,
            key_generation: nextGen,
            created_at_ms: nowMs,
            messages_sent: 0,
            distributed_to_devices: [:],
            needs_rotation: false)
        try vault.put(Self.metaKind, key(groupID), encoder.encode(fresh))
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

    // MARK: - Best-Effort Non-Blocking SKDM Distribution

    func recipientsNeedingDistribution(
        groupID: UUID, activeMembers: [GroupMember], blockedPeers: Set<UUID>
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
                if (try? vault.get("identity-change", peerKey)) != nil { return false }
                return distributed[peerKey] != key(deviceID)
            }
        }
    }

    func invalidatePeerDevice(groupID: UUID, userID: UUID) throws {
        try vault.transaction {
            guard var existing = try metaInTransaction(for: groupID) else { return }
            existing.distributed_to_devices.removeValue(forKey: key(userID))
            try vault.put(Self.metaKind, key(groupID), encoder.encode(existing))
        }
    }

    /// Seals pairwise `SenderKeyDistributionMessage` envelopes for every recipient that has an
    /// active pinned Signal session, skipping unready or identity-changed peers so one peer never
    /// blocks a 250-member group.
    func sealSKDMEnvelopes(
        groupID: UUID,
        epoch: Int,
        skdm: SenderKeyDistributionMessage,
        keyGeneration: Int,
        recipients: [GroupMember],
        bootstrapPacketZlib: Data? = nil,
        bootstrapTargets: Set<UUID> = []
    ) throws -> (envelopes: [GroupV2SealedSKDMEnvelope], skippedPeers: [UUID]) {
        let skdmBytes = skdm.serialize()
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
                    try vault.get("identity-change", peerKey) == nil,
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
                    bootstrapPacketZlib != nil
                    && (bootstrapTargets.isEmpty || bootstrapTargets.contains(member.user_id))
                let payload = GroupV2SKDMPayload(
                    version: GroupV2SKDMPayload.wireVersion,
                    kind: GroupV2SKDMPayload.wireKind,
                    group_id: groupID,
                    sender: vault.account,
                    sender_device_id: core.device.id,
                    epoch: epoch,
                    key_generation: keyGeneration,
                    skdm: skdmBytes,
                    bootstrap_roster_zlib: includeBootstrap ? bootstrapPacketZlib : nil)
                let clear = try encoder.encode(payload)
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

    func recordDistributed(groupID: UUID, delivered: [(userID: UUID, deviceID: UUID)]) throws {
        guard !delivered.isEmpty else { return }
        try vault.transaction {
            guard var existing = try metaInTransaction(for: groupID) else { return }
            for (userID, deviceID) in delivered {
                existing.distributed_to_devices[key(userID)] = key(deviceID)
            }
            try vault.put(Self.metaKind, key(groupID), encoder.encode(existing))
        }
    }

    // MARK: - Single-Ciphertext Group Encrypt & Decrypt

    /// Encrypts 1 single Sender Key broadcast ciphertext (`cipher_type = 7`) for the group.
    /// Fails closed with `.rotationRequired` if mandatory rotation has not been performed yet.
    func encryptBroadcast(
        _ plaintext: Data, groupID: UUID, nowMs: Int64, serverKeyGeneration: Int = 1
    ) throws -> (ciphertext: Data, cipherType: Int) {
        try vault.transaction {
            guard !plaintext.isEmpty, plaintext.count <= 60_000 else { throw Failure.invalidPayload }
            let decision = try evaluateRotationInTransaction(
                groupID: groupID, nowMs: nowMs, serverKeyGeneration: serverKeyGeneration)
            guard !decision.mustRotate, var meta = try metaInTransaction(for: groupID) else {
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
            meta.messages_sent += 1
            try vault.put(Self.metaKind, key(groupID), encoder.encode(meta))
            return (serialized, cipherType)
        }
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

    /// Decrypts a pairwise `group_kind == "skdm"` inbox envelope, verifies binding, processes the
    /// Sender Key distribution message into `DurableSignalStore`, and returns the decoded payload
    /// (including optional `bootstrap_roster_zlib`).
    func receivePairwiseSKDMEnvelope(_ item: GroupIncoming, nowMs: Int64) throws -> GroupV2SKDMPayload? {
        try vault.transaction {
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
            guard try vault.get("blocked", senderKey) == nil,
                try vault.get("retired-peer-device", senderKey + "/" + key(item.sender_device_id)) == nil
            else { throw Failure.identityNotPinned }
            if let existingDev = try vault.get("peer-device", senderKey), existingDev != senderDeviceData {
                throw DurableSignalStore.Failure.identityChanged
            }
            let remote = try Self.senderAddress(for: item.sender_id)
            let local = try localAddress()
            let clear: Data
            if item.cipher_type == 4 {
                let usmc = try UnidentifiedSenderMessageContent(
                    message: item.ciphertext, identityStore: core.store, context: context)
                let cert = usmc.senderCertificate
                guard cert.validate(trustRoots: VipiTrustRoot.defaultTrustRoots, time: UInt64(max(0, nowMs))),
                    UUID(uuidString: cert.senderUuid) == item.sender_id, cert.deviceId == 1
                else { throw Failure.invalidPayload }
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
            } else if item.cipher_type == 3 {
                clear = try signalDecryptPreKey(
                    message: PreKeySignalMessage(bytes: item.ciphertext), from: remote, localAddress: local,
                    sessionStore: core.store, identityStore: core.store, preKeyStore: core.store,
                    signedPreKeyStore: core.store, kyberPreKeyStore: core.store, context: context)
            } else {
                clear = try signalDecrypt(
                    message: SignalMessage(bytes: item.ciphertext), from: remote, to: local,
                    sessionStore: core.store, identityStore: core.store, context: context)
            }
            let payload = try decoder.decode(GroupV2SKDMPayload.self, from: clear)
            guard payload.version == GroupV2SKDMPayload.wireVersion,
                payload.kind == GroupV2SKDMPayload.wireKind,
                payload.group_id == item.group_id,
                payload.sender == item.sender_id,
                payload.sender_device_id == item.sender_device_id
            else { throw Failure.invalidPayload }
            try processIncomingSKDMInTransaction(payload.skdm, from: item.sender_id, groupID: item.group_id)
            try vault.put("peer-device", senderKey, senderDeviceData)
            try vault.put(Self.skdmReceiptKind, envKey, fp)
            try vault.put("group-receipt", envKey, Data([1]))
            return payload
        }
    }

    func decryptBroadcast(_ ciphertext: Data, from senderID: UUID, groupID: UUID) throws -> Data {
        try vault.transaction {
            try decryptBroadcastInTransaction(ciphertext, from: senderID, groupID: groupID)
        }
    }

    func decryptBroadcastInTransaction(_ ciphertext: Data, from senderID: UUID, groupID: UUID) throws -> Data {
        guard (32...65_536).contains(ciphertext.count) else { throw Failure.invalidCiphertext }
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

    // MARK: - Self-Healing Quarantine for Missing Sender Keys

    func quarantineBroadcast(_ item: GroupV2QuarantinedBroadcast) throws {
        try vault.transaction {
            try quarantineBroadcastInTransaction(item)
        }
    }

    func quarantineBroadcastInTransaction(_ item: GroupV2QuarantinedBroadcast) throws {
        let prefix = key(item.group_id) + "/"
        let existingKeys = try vault.pageIDs(
            Self.quarantineKind, prefix: prefix, before: nil, limit: 100)
        if existingKeys.count >= Self.maxQuarantinedPerGroup, let oldest = existingKeys.last {
            try vault.remove(Self.quarantineKind, oldest)
        }
        try vault.put(
            Self.quarantineKind,
            quarantineKey(groupID: item.group_id, messageID: item.message_id),
            encoder.encode(item))
    }

    func quarantinedBroadcasts(groupID: UUID, senderID: UUID? = nil) throws -> [GroupV2QuarantinedBroadcast] {
        let prefix = key(groupID) + "/"
        return try vault.readTransaction {
            var items: [GroupV2QuarantinedBroadcast] = []
            var cursor: String? = nil
            while true {
                let page = try vault.pageIDs(Self.quarantineKind, prefix: prefix, before: cursor, limit: 100)
                for rowKey in page {
                    if let bytes = try vault.get(Self.quarantineKind, rowKey),
                        let decoded = try? decoder.decode(GroupV2QuarantinedBroadcast.self, from: bytes)
                    {
                        if senderID == nil || decoded.sender_id == senderID {
                            items.append(decoded)
                        }
                    }
                }
                if page.count < 100 { break }
                cursor = page.last
            }
            return items.sorted { ($0.seq, $0.message_id.uuidString) < ($1.seq, $1.message_id.uuidString) }
        }
    }

    func removeQuarantinedBroadcast(groupID: UUID, messageID: UUID) throws {
        try vault.transaction {
            try vault.remove(Self.quarantineKind, quarantineKey(groupID: groupID, messageID: messageID))
        }
    }
}
