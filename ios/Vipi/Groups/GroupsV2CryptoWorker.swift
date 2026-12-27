import Foundation
import LibSignalClient
import VipiCore
import os

struct PendingV2ControlOutboxRecord: Codable, Equatable, Sendable {
    let id: UUID
    let groupID: UUID
    var control: CompactGroupControl
    let newJoinerIDs: [UUID]
    let createdAtMs: Int64

    enum CodingKeys: String, CodingKey {
        case id, groupID, controlJSON, newJoinerIDs, createdAtMs
    }

    init(
        id: UUID, groupID: UUID, control: CompactGroupControl, newJoinerIDs: [UUID], createdAtMs: Int64
    ) {
        self.id = id
        self.groupID = groupID
        self.control = control
        self.newJoinerIDs = newJoinerIDs
        self.createdAtMs = createdAtMs
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(UUID.self, forKey: .id)
        groupID = try container.decode(UUID.self, forKey: .groupID)
        let controlJSON = try container.decode(String.self, forKey: .controlJSON)
        guard
            let dict = try JSONSerialization.jsonObject(with: Data(controlJSON.utf8)) as? [String: Any]
        else {
            throw DecodingError.dataCorruptedError(
                forKey: .controlJSON, in: container, debugDescription: "Invalid CompactGroupControl JSON")
        }
        control = try CompactGroupControl.fromJSON(dict)
        newJoinerIDs = try container.decode([UUID].self, forKey: .newJoinerIDs)
        createdAtMs = try container.decode(Int64.self, forKey: .createdAtMs)
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(id, forKey: .id)
        try container.encode(groupID, forKey: .groupID)
        try container.encode(control.toCanonicalJSON(), forKey: .controlJSON)
        try container.encode(newJoinerIDs, forKey: .newJoinerIDs)
        try container.encode(createdAtMs, forKey: .createdAtMs)
    }
}

/// Non-`@MainActor` cryptographic and SQLCipher execution engine for Groups v2 (`250–500` members).
/// Runs PQXDH `establishGroupPeer()`, pairwise `signalEncrypt()`, single-ciphertext `groupEncrypt()`,
/// `groupDecrypt()`, canonical `VipiCore` wire payload codecs, and batched `MessageVault` transactions
/// completely off `@MainActor` so large rooms never drop UI frames.
final class GroupsV2CryptoWorker: @unchecked Sendable {
    static let cursorKind = "group-broadcast-cursor"
    static let failedControlKind = "group-failed-control"
    static let controlOutboxKind = "group-control-outbox"
    static let pendingBroadcastKind = GroupsV2SenderKeys.pendingBroadcastKind
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "groups-v2-crypto")

    struct PendingBroadcastRecord: Codable, Equatable, Sendable {
        let message_id: UUID
        let expected_epoch: Int
        let kind: String
        let cipher_type: Int
        let ciphertext: Data
    }

    struct ClaimEstablishOutcome: Sendable {
        let backoffEntries: [(userID: UUID, deviceID: UUID, reason: GroupSKDMSkipState.Reason)]
        let identityChangedPeers: [UUID]
    }

    struct PreparedDistribution: Sendable {
        let skdmBytes: Data
        let keyGeneration: Int
        let rotated: Bool
        let missing: [GroupMember]
        let needSession: [GroupMember]
        let effectiveBootstrapTargets: Set<UUID>
        let catchUpBootstrapZlib: Data?
    }

    struct BroadcastPageOutcome: Sendable {
        let receivedMessages: [GroupMessage]
        let appliedControls: Int
        let missingSenders: Set<UUID>
        let highestSeq: Int
    }

    let account: UUID
    let deviceID: UUID
    let store: GroupsStore
    let membership: GroupsMembership
    let senderKeys: GroupsV2SenderKeys
    #if DEBUG
    var debugBlockedReadError: (any Error)?
    #endif

    private static func isFatalStorageError(_ error: Error) -> Bool {
        guard let kind = MessageVault.classify(error) else { return false }
        return kind == .storageFull || kind == .corrupt
    }

    private func isSenderBlockedInVault(_ senderID: UUID) throws -> Bool {
        try store.vault.readTransaction {
            #if DEBUG
            if let debugBlockedReadError { throw debugBlockedReadError }
            #endif
            return try store.vault.get("blocked", key(senderID)) != nil
        }
    }

    init(
        account: UUID,
        deviceID: UUID,
        store: GroupsStore,
        membership: GroupsMembership,
        senderKeys: GroupsV2SenderKeys
    ) {
        self.account = account
        self.deviceID = deviceID
        self.store = store
        self.membership = membership
        self.senderKeys = senderKeys
    }

    private func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    // MARK: - Cursor

    func cursor(for groupID: UUID) throws -> GroupBroadcastCursor {
        try store.vault.readTransaction { try cursorInTransaction(for: groupID) }
    }

    func cursorInTransaction(for groupID: UUID) throws -> GroupBroadcastCursor {
        guard let bytes = try store.vault.get(Self.cursorKind, key(groupID)) else {
            return GroupBroadcastCursor(last_seq: 0, last_acked_seq: 0)
        }
        return try JSONDecoder().decode(GroupBroadcastCursor.self, from: bytes)
    }

    func advanceCursor(groupID: UUID, lastSeq: Int, ackedSeq: Int? = nil) throws {
        try store.vault.transaction {
            var current = try cursorInTransaction(for: groupID)
            current.last_seq = max(current.last_seq, lastSeq)
            if let ackedSeq {
                current.last_acked_seq = max(current.last_acked_seq, ackedSeq)
            }
            try store.vault.put(Self.cursorKind, key(groupID), JSONEncoder().encode(current))
        }
    }

    /// Advances local broadcast cursor ONLY on contiguous advance (`effectiveCursor == seq - 1`).
    /// Never fast-forwards over unsynced peer broadcasts when another member posted `seq - 1`
    /// concurrently before our send; subsequent `syncBroadcasts` fetches the gap, applies peer
    /// items, deduplicates our own `seq`, and advances the cursor cleanly.
    private func advanceCursorContiguouslyInTransaction(
        groupID: UUID, seq: Int, joinedSeq: Int?
    ) throws {
        var cur = try cursorInTransaction(for: groupID)
        let effectiveLast = max(cur.last_seq, joinedSeq ?? 0)
        let effectiveAcked = max(cur.last_acked_seq, joinedSeq ?? 0)
        var changed = false
        if effectiveLast == seq - 1 {
            cur.last_seq = seq
            changed = true
        }
        if effectiveAcked == seq - 1 {
            cur.last_acked_seq = seq
            changed = true
        }
        if changed {
            try store.vault.put(Self.cursorKind, key(groupID), JSONEncoder().encode(cur))
        }
    }

    // MARK: - SKDM Distribution Crypto Off MainActor

    func prepareDistribution(
        group: GroupSnapshot,
        blocked: Set<UUID>,
        targetSubset: Set<UUID>?,
        bootstrapTargets: Set<UUID> = [],
        hasBootstrapPacket: Bool = false,
        nowMs: Int64,
        bypassBackoff: Bool
    ) throws -> PreparedDistribution {
        MainThreadGuard.assertOffMainThread("GroupsV2CryptoWorker.prepareDistribution")
        let largeGroupAutoAccept = group.largeRoomBehavior.isLargeGroup
        let ensured = try senderKeys.ensureLocalDistributionMessage(groupID: group.id, nowMs: nowMs)
        let isManager = group.canManage(account)
        let catchUpPeers: Set<UUID> =
            isManager
            ? try store.vault.transaction {
                let priorEpoch = try membership.currentInTransaction(group.id)?.effectiveEpoch
                return try senderKeys.peersNeedingBootstrapInTransaction(
                    groupID: group.id,
                    activeMembers: group.members,
                    blockedPeers: blocked,
                    currentEpoch: group.epoch,
                    priorApprovedEpoch: (priorEpoch ?? 0) > 0 ? priorEpoch : nil)
            }
            : []
        var catchUpBootstrapZlib: Data? = nil
        if !hasBootstrapPacket && !catchUpPeers.isEmpty && isManager {
            catchUpBootstrapZlib = try buildBootstrapPacketZlib(for: group)
        }
        let canDeliverBootstrap = hasBootstrapPacket || (catchUpBootstrapZlib != nil)
        let effectiveBootstrapTargets =
            canDeliverBootstrap ? bootstrapTargets.union(catchUpPeers) : bootstrapTargets
        // Always re-deliver SKDM to effectiveBootstrapTargets so an earlier non-bootstrapping
        // skdm_requested reply or stale-epoch SKDM never starves a valid bootstrap packet.
        if canDeliverBootstrap {
            for peerID in effectiveBootstrapTargets {
                try senderKeys.invalidatePeerDevice(groupID: group.id, userID: peerID)
            }
        }
        var missing = try senderKeys.recipientsNeedingDistribution(
            groupID: group.id,
            activeMembers: group.members,
            blockedPeers: blocked,
            nowMs: nowMs,
            largeGroupAutoAccept: largeGroupAutoAccept,
            bypassBackoff: bypassBackoff)
        if let targetSubset {
            let allowed =
                (canDeliverBootstrap && !catchUpPeers.isEmpty)
                ? targetSubset.union(catchUpPeers)
                : targetSubset
            missing = missing.filter { allowed.contains($0.user_id) }
        }
        guard !missing.isEmpty else {
            return PreparedDistribution(
                skdmBytes: ensured.skdm.serialize(),
                keyGeneration: ensured.meta.key_generation,
                rotated: ensured.rotated,
                missing: [],
                needSession: [],
                effectiveBootstrapTargets: effectiveBootstrapTargets,
                catchUpBootstrapZlib: catchUpBootstrapZlib)
        }
        let needSession: [GroupMember] = try store.vault.readTransaction {
            let ctx = NullContext()
            return missing.filter { member in
                guard let devID = member.device_id else { return false }
                let peerKey = key(member.user_id)
                let storedDev = try? store.vault.get("peer-device", peerKey)
                let devMatches = storedDev == Data(key(devID).utf8)
                let hasIdentityChange =
                    (try? SignalKeys.hasUnreviewedIdentityChangeInTransaction(store.vault, peerKey: peerKey)) == true
                let sessionExists =
                    (try? senderKeys.core.store.loadSession(
                        for: GroupsV2SenderKeys.senderAddress(for: member.user_id), context: ctx)) != nil
                return !(devMatches && sessionExists && !hasIdentityChange)
            }
        }
        return PreparedDistribution(
            skdmBytes: ensured.skdm.serialize(),
            keyGeneration: ensured.meta.key_generation,
            rotated: ensured.rotated,
            missing: missing,
            needSession: needSession,
            effectiveBootstrapTargets: effectiveBootstrapTargets,
            catchUpBootstrapZlib: catchUpBootstrapZlib)
    }

    func establishClaimedBundles(
        groupID: UUID,
        claimed: GroupKeyClaimResponse,
        deviceByUser: [UUID: UUID],
        largeGroupAutoAccept: Bool,
        nowMs: Int64
    ) -> ClaimEstablishOutcome {
        MainThreadGuard.assertOffMainThread("GroupsV2CryptoWorker.establishClaimedBundles")
        var backoffEntries: [(userID: UUID, deviceID: UUID, reason: GroupSKDMSkipState.Reason)] = []
        var identityChangedPeers: [UUID] = []
        for bundle in claimed.bundles {
            do {
                _ = try senderKeys.core.keys.establishGroupPeer(
                    peer: bundle.user_id,
                    requestID: bundle.request_id,
                    response: bundle,
                    autoAcceptUnverifiedChange: largeGroupAutoAccept)
            } catch SignalKeys.Failure.existingSession {
                continue
            } catch DurableSignalStore.Failure.identityChanged {
                let peerKey = key(bundle.user_id)
                do {
                    try store.vault.transaction {
                        try store.vault.put("identity-change", peerKey, Data([1]))
                    }
                } catch {
                    let errSummary = MessageVault.nonPIILogDescription(error)
                    Self.logger.error(
                        "groups_v2_identity_change_write_failed error=\(errSummary, privacy: .public)")
                }
                identityChangedPeers.append(bundle.user_id)
            } catch {
                backoffEntries.append((bundle.user_id, bundle.device_id, .localError))
            }
        }
        for skipped in claimed.skipped {
            guard let devID = deviceByUser[skipped.user_id] else { continue }
            let reason: GroupSKDMSkipState.Reason
            switch skipped.reason.lowercased() {
            case "blocked": reason = .skippedBlocked
            case "queue_full": reason = .queueFull
            case "stale_device": reason = .staleDevice
            default: reason = .localError
            }
            backoffEntries.append((skipped.user_id, devID, reason))
        }
        if !backoffEntries.isEmpty {
            do {
                try senderKeys.recordSkipBackoff(groupID: groupID, entries: backoffEntries, nowMs: nowMs)
            } catch {
                let errSummary = MessageVault.nonPIILogDescription(error)
                Self.logger.warning(
                    "groups_v2_skip_backoff_write_failed error=\(errSummary, privacy: .public)")
            }
        }
        return ClaimEstablishOutcome(backoffEntries: backoffEntries, identityChangedPeers: identityChangedPeers)
    }

    func sealSKDMs(
        groupID: UUID,
        epoch: Int,
        skdmBytes: Data,
        keyGeneration: Int,
        recipients: [GroupMember],
        bootstrapPacketZlib: Data?,
        bootstrapTargets: Set<UUID>,
        nowMs: Int64
    ) throws -> (envelopes: [GroupV2SealedSKDMEnvelope], skippedPeers: [UUID]) {
        MainThreadGuard.assertOffMainThread("GroupsV2CryptoWorker.sealSKDMs")
        let skdm = try SenderKeyDistributionMessage(bytes: skdmBytes)
        let sealed = try senderKeys.sealSKDMEnvelopes(
            groupID: groupID,
            epoch: epoch,
            skdm: skdm,
            keyGeneration: keyGeneration,
            recipients: recipients,
            bootstrapPacketZlib: bootstrapPacketZlib,
            bootstrapTargets: bootstrapTargets)
        if !sealed.skippedPeers.isEmpty {
            let deviceByUser = Dictionary(
                uniqueKeysWithValues: recipients.compactMap { m in m.device_id.map { (m.user_id, $0) } })
            let entries = sealed.skippedPeers.compactMap { uid -> (UUID, UUID, GroupSKDMSkipState.Reason)? in
                deviceByUser[uid].map { (uid, $0, .localError) }
            }
            do {
                try senderKeys.recordSkipBackoff(groupID: groupID, entries: entries, nowMs: nowMs)
            } catch {
                if Self.isFatalStorageError(error) { throw error }
                let errSummary = MessageVault.nonPIILogDescription(error)
                Self.logger.warning(
                    "groups_v2_seal_backoff_write_failed error=\(errSummary, privacy: .public)")
            }
        }
        return sealed
    }

    // MARK: - Canonical Broadcast Payload Encode & Encrypt (Idempotent Pending Replay)

    private func pendingBroadcastKey(groupID: UUID, messageID: UUID) -> String {
        "\(key(groupID))/\(key(messageID))"
    }

    func encodeAndEncryptBroadcast(
        message: GroupMessage,
        roster: GroupSnapshot,
        nowMs: Int64
    ) throws -> (ciphertext: Data, cipherType: Int) {
        MainThreadGuard.assertOffMainThread("GroupsV2CryptoWorker.encodeAndEncryptBroadcast")
        let behavior = roster.largeRoomBehavior
        let rowKey = pendingBroadcastKey(groupID: roster.id, messageID: message.id)
        return try store.vault.transaction {
            if let existingBytes = try store.vault.get(Self.pendingBroadcastKind, rowKey),
                let existing = try? JSONDecoder().decode(PendingBroadcastRecord.self, from: existingBytes),
                existing.message_id == message.id, existing.kind == "message",
                existing.expected_epoch == roster.epoch
            {
                return (existing.ciphertext, existing.cipher_type)
            }
            let payloadBytes = try GroupsV2BroadcastCodec.encodePayloadInTransaction(
                message: message,
                roster: roster,
                account: account,
                deviceID: deviceID,
                behavior: behavior,
                vault: store.vault,
                nowMs: nowMs)
            let encrypted = try senderKeys.encryptBroadcastInTransaction(
                payloadBytes, groupID: roster.id, nowMs: nowMs)
            let pending = PendingBroadcastRecord(
                message_id: message.id,
                expected_epoch: roster.epoch,
                kind: "message",
                cipher_type: encrypted.cipherType,
                ciphertext: encrypted.ciphertext)
            try store.vault.put(Self.pendingBroadcastKind, rowKey, JSONEncoder().encode(pending))
            return encrypted
        }
    }

    func encryptOrReplayCompactControlBroadcast(
        messageID: UUID,
        canonicalBytes: Data,
        roster: GroupSnapshot,
        nowMs: Int64
    ) throws -> (ciphertext: Data, cipherType: Int) {
        MainThreadGuard.assertOffMainThread("GroupsV2CryptoWorker.encryptOrReplayCompactControlBroadcast")
        let rowKey = pendingBroadcastKey(groupID: roster.id, messageID: messageID)
        return try store.vault.transaction {
            if let existingBytes = try store.vault.get(Self.pendingBroadcastKind, rowKey),
                let existing = try? JSONDecoder().decode(PendingBroadcastRecord.self, from: existingBytes),
                existing.message_id == messageID, existing.kind == "control",
                existing.expected_epoch == roster.epoch
            {
                return (existing.ciphertext, existing.cipher_type)
            }
            let encrypted = try senderKeys.encryptBroadcastInTransaction(
                canonicalBytes, groupID: roster.id, nowMs: nowMs)
            let pending = PendingBroadcastRecord(
                message_id: messageID,
                expected_epoch: roster.epoch,
                kind: "control",
                cipher_type: encrypted.cipherType,
                ciphertext: encrypted.ciphertext)
            try store.vault.put(Self.pendingBroadcastKind, rowKey, JSONEncoder().encode(pending))
            return encrypted
        }
    }

    func clearPendingBroadcast(groupID: UUID, messageID: UUID) throws {
        try store.vault.transaction {
            try store.vault.remove(
                Self.pendingBroadcastKind, pendingBroadcastKey(groupID: groupID, messageID: messageID))
        }
    }

    func commitAcceptedBroadcast(message: GroupMessage, rosterID: UUID, seq: Int, joinedSeq: Int? = nil) throws {
        MainThreadGuard.assertOffMainThread("GroupsV2CryptoWorker.commitAcceptedBroadcast")
        try store.vault.transaction {
            var accepted = message
            accepted.delivery = .accepted
            accepted.broadcastSeq = seq
            try store.saveMessageInTransaction(accepted)
            try store.vault.remove(
                Self.pendingBroadcastKind, pendingBroadcastKey(groupID: rosterID, messageID: message.id))
            if let reaction = accepted.features?.reaction {
                let target = try store.messageInTransaction(accepted.groupID, id: reaction.message_id)
                let known =
                    target?.sender == reaction.target_sender_id && target?.features?.reaction == nil
                    && (target?.delivery == .accepted || target?.delivery == .received)
                try MessageReactions.apply(
                    store.vault, scope: .group, conversation: accepted.groupID, actor: accepted.sender,
                    device: deviceID, event: accepted.id, reaction: reaction, targetKnown: known)
            } else {
                try MessageReactions.resolve(
                    store.vault,
                    id: MessageReactions.key(.group, accepted.groupID, accepted.id, accepted.sender))
                if accepted.sender == account {
                    do {
                        try recordSuccessfulChatSend(
                            store.vault,
                            key: "group-message/\(key(accepted.groupID))/\(key(accepted.id))",
                            authoredAt: accepted.createdAt)
                    } catch {
                        if Self.isFatalStorageError(error) { throw error }
                        let errSummary = MessageVault.nonPIILogDescription(error)
                        Self.logger.warning(
                            "groups_v2_record_send_failed error=\(errSummary, privacy: .public)")
                    }
                }
            }
            try advanceCursorContiguouslyInTransaction(groupID: rosterID, seq: seq, joinedSeq: joinedSeq)
        }
    }

    // MARK: - Compact Control & Bootstrap Helpers

    private func v2RosterMatchesSnapshot(_ v2Roster: GroupsV2Roster, _ snapshot: GroupSnapshot) -> Bool {
        guard !snapshot.isCompactSummary, !snapshot.members.isEmpty else { return false }
        guard v2Roster.canonicalGroupID == key(snapshot.id) else { return false }
        let serverSet = Set(snapshot.members.map { "\(key($0.user_id)):\($0.role.rawValue)" })
        let rosterSet = Set(v2Roster.members.map { "\($0.canonicalUserID):\($0.role.rawValue)" })
        return serverSet == rosterSet
    }

    func prepareCompactControlBootstrap(
        control: CompactGroupControl,
        roster: GroupSnapshot,
        newJoiners: Set<UUID>
    ) throws -> Data? {
        MainThreadGuard.assertOffMainThread("GroupsV2CryptoWorker.prepareCompactControlBootstrap")
        if control.action == .remove || control.rotateSenderKey {
            let removedIDs = control.delta.removed.compactMap(UUID.init(uuidString:))
            try store.vault.transaction {
                for removed in removedIDs {
                    try senderKeys.markRotationNeededInTransaction(
                        groupID: roster.id, removedUserID: removed, clearInboundSenderKey: removed != account)
                }
                if removedIDs.isEmpty {
                    try senderKeys.markRotationNeededInTransaction(groupID: roster.id)
                }
            }
        }
        guard !newJoiners.isEmpty else { return nil }
        try store.vault.transaction {
            try senderKeys.markBootstrapNeededPeersInTransaction(groupID: roster.id, peerIDs: newJoiners)
        }
        let nextV2: GroupsV2Roster = try store.vault.readTransaction {
            guard let previous = try membership.currentInTransaction(roster.id) else {
                throw GroupsFailure.unapprovedMembership
            }
            let prevV2 = previous.toV2Roster(
                epoch: roster.epoch, maxMembers: roster.effectiveMaxMembers)
            return try GroupsV2ControlValidator.applyCompactControl(
                currentRoster: prevV2, control: control, authenticatedSender: account.uuidString.lowercased())
        }
        // Only emit BootstrapRosterPacket when nextV2 matches the verified server snapshot;
        // otherwise keep newJoiners in pending_bootstrap_peers until the matching approval/send.
        guard v2RosterMatchesSnapshot(nextV2, roster) else { return nil }
        let boundV2 = GroupsV2Roster(
            groupID: nextV2.canonicalGroupID,
            epoch: roster.epoch,
            revision: nextV2.revision,
            members: nextV2.members,
            maxMembers: nextV2.maxMembers)
        return try buildBootstrapPacketZlib(
            for: boundV2, groupID: roster.id, titleKeyOverrideB64: control.titleKeyB64)
    }

    static func controlOutboxKey(groupID: UUID, toRevision: Int, recordID: UUID) -> String {
        let paddedRev = String(format: "%019lld", Int64(max(0, toRevision)))
        return "\(groupID.uuidString.lowercased())/\(paddedRev)/\(recordID.uuidString.lowercased())"
    }

    func enqueueControlOutboxInTransaction(_ record: PendingV2ControlOutboxRecord) throws {
        let rowKey = Self.controlOutboxKey(
            groupID: record.groupID, toRevision: record.control.toRevision, recordID: record.id)
        try store.vault.put(Self.controlOutboxKind, rowKey, JSONEncoder().encode(record))
    }

    func pendingControlOutbox(groupID: UUID) throws -> [PendingV2ControlOutboxRecord] {
        let prefix = key(groupID) + "/"
        let decoder = JSONDecoder()
        return try store.vault.readTransaction {
            var records: [PendingV2ControlOutboxRecord] = []
            var cursor: String? = nil
            while true {
                let page = try store.vault.pageIDs(Self.controlOutboxKind, prefix: prefix, before: cursor, limit: 100)
                if page.isEmpty { break }
                for rowKey in page {
                    if let bytes = try store.vault.get(Self.controlOutboxKind, rowKey),
                        let decoded = try? decoder.decode(PendingV2ControlOutboxRecord.self, from: bytes)
                    {
                        records.append(decoded)
                    }
                }
                if page.count < 100 { break }
                cursor = page.last
            }
            return records.sorted {
                ($0.control.toRevision, $0.createdAtMs, $0.id.uuidString)
                    < ($1.control.toRevision, $1.createdAtMs, $1.id.uuidString)
            }
        }
    }

    func removeControlOutbox(_ record: PendingV2ControlOutboxRecord) throws {
        try store.vault.transaction {
            try removeControlOutboxInTransaction(record)
        }
    }

    func removeControlOutboxInTransaction(_ record: PendingV2ControlOutboxRecord) throws {
        let rowKey = Self.controlOutboxKey(
            groupID: record.groupID, toRevision: record.control.toRevision, recordID: record.id)
        try store.vault.remove(Self.controlOutboxKind, rowKey)
    }

    func commitCompactControlBroadcast(
        control: CompactGroupControl,
        roster: GroupSnapshot,
        seq: Int,
        joinedSeq: Int? = nil,
        outboxRecord: PendingV2ControlOutboxRecord? = nil,
        controlMessageID: UUID? = nil
    ) throws {
        MainThreadGuard.assertOffMainThread("GroupsV2CryptoWorker.commitCompactControlBroadcast")
        try store.vault.transaction {
            _ = try membership.applyCompactControlInTransaction(
                control, currentEpoch: roster.epoch, maxMembers: roster.effectiveMaxMembers,
                authenticatedSender: account)
            if control.action == .add {
                for added in control.delta.added {
                    if let uid = UUID(uuidString: added.canonicalUserID), uid != account {
                        try senderKeys.clearPeerInboundStateInTransaction(groupID: roster.id, userID: uid)
                    }
                }
            }
            try advanceCursorContiguouslyInTransaction(groupID: roster.id, seq: seq, joinedSeq: joinedSeq)
            if let outboxRecord {
                try removeControlOutboxInTransaction(outboxRecord)
            }
            if let pendingID = controlMessageID ?? outboxRecord?.id {
                try store.vault.remove(
                    Self.pendingBroadcastKind, pendingBroadcastKey(groupID: roster.id, messageID: pendingID))
            }
        }
    }

    func buildBootstrapPacketZlib(
        for v2Roster: GroupsV2Roster, groupID: UUID, titleKeyOverrideB64: String? = nil
    ) throws -> Data {
        try store.vault.readTransaction {
            let hash = GroupsV2RosterHash.compute(
                groupID: v2Roster.canonicalGroupID,
                revision: v2Roster.revision,
                members: v2Roster.members)
            let storedTitleKey = try GroupTitleCrypto.loadRecordInTransaction(for: groupID, in: store.vault)?
                .key.base64EncodedString()
            let keyGen = try senderKeys.metaInTransaction(for: groupID)?.key_generation ?? 1
            let packet = BootstrapRosterPacket(
                groupID: v2Roster.canonicalGroupID, epoch: v2Roster.epoch, revision: v2Roster.revision,
                keyGeneration: keyGen, maxMembers: v2Roster.maxMembers, rosterHash: hash,
                members: v2Roster.members, titleKeyB64: titleKeyOverrideB64 ?? storedTitleKey)
            return try packet.encodeZlib()
        }
    }

    func buildBootstrapPacketZlib(for roster: GroupSnapshot) throws -> Data? {
        guard let approved = try membership.current(roster.id), approved.matches(roster) else { return nil }
        let v2Roster = approved.toV2Roster(epoch: roster.epoch, maxMembers: roster.effectiveMaxMembers)
        return try buildBootstrapPacketZlib(for: v2Roster, groupID: roster.id)
    }

    // MARK: - Batched Broadcast Page Decryption & Atomic Validation (Off MainActor)

    func processBroadcastPage(
        items: [GroupBroadcastItem],
        group: GroupSnapshot,
        blockedSnapshot: Set<UUID>,
        nowMs: Int64
    ) throws -> BroadcastPageOutcome {
        var receivedMessages: [GroupMessage] = []
        var appliedControls = 0
        var missingSenders = Set<UUID>()
        var highestSeq = 0

        // Cache group-approved + membership conflict ONCE per page (not per message!).
        let initialState: (hasConflict: Bool, approved: GroupApprovedRoster?) = try store.vault.readTransaction {
            let conflict = try store.vault.get("group-membership-conflict", key(group.id)) != nil
            let approved = try membership.currentInTransaction(group.id)
            return (conflict, approved)
        }
        var hasConflict = initialState.hasConflict
        var approvedIDs: Set<UUID>? = initialState.approved.map { Set($0.members.map(\.user_id)) }
        var vaultBlockedCache: [UUID: Bool] = [:]

        for item in items {
            if Task.isCancelled { throw CancellationError() }
            highestSeq = max(highestSeq, item.seq)
            guard item.sender_id != account,
                !blockedSnapshot.contains(item.sender_id),
                item.cipher_type == GroupsV2SenderKeys.senderKeyCipherType
            else { continue }

            let isBlockedInVault: Bool
            if let cached = vaultBlockedCache[item.sender_id] {
                isBlockedInVault = cached
            } else {
                let checked: Bool
                do {
                    checked = try isSenderBlockedInVault(item.sender_id)
                } catch {
                    let errSummary = MessageVault.nonPIILogDescription(error)
                    Self.logger.error(
                        "groups_v2_block_check_failed error=\(errSummary, privacy: .public)")
                    throw error
                }
                vaultBlockedCache[item.sender_id] = checked
                isBlockedInVault = checked
            }
            guard !isBlockedInVault else { continue }

            let senderApproved =
                !hasConflict
                && (approvedIDs?.contains(item.sender_id) == true)
                && (approvedIDs?.contains(account) == true)
            guard senderApproved else {
                try senderKeys.quarantineBroadcast(makeQuarantined(item, groupID: group.id, nowMs: nowMs))
                if !hasConflict {
                    missingSenders.insert(item.sender_id)
                }
                continue
            }

            switch try processSingleAuthorizedItem(item, group: group, nowMs: nowMs, quarantineOnFailure: true) {
            case .message(let msg, let inserted):
                if inserted { receivedMessages.append(msg) }
            case .controlApplied(let updatedRoster):
                appliedControls += 1
                approvedIDs = Set(updatedRoster.members.map(\.user_id))
            case .quarantinedMissingKey(let senderID):
                missingSenders.insert(senderID)
            case .conflictRecorded:
                hasConflict = true
            case .quarantinedOutOfOrderControl, .ignored:
                break
            }
        }

        if appliedControls > 0 && !hasConflict {
            let replayed = try replayQuarantinedPass(
                group: group, senderID: nil, blockedSnapshot: blockedSnapshot, nowMs: nowMs)
            receivedMessages.append(contentsOf: replayed.messages)
            appliedControls += replayed.appliedControls
        }

        return BroadcastPageOutcome(
            receivedMessages: receivedMessages,
            appliedControls: appliedControls,
            missingSenders: missingSenders,
            highestSeq: highestSeq)
    }

    private enum SingleItemResult {
        case message(GroupMessage, inserted: Bool)
        case controlApplied(GroupApprovedRoster)
        case quarantinedMissingKey(UUID)
        case quarantinedOutOfOrderControl
        case conflictRecorded
        case ignored
    }

    /// Decrypts and applies ONE authorized broadcast item atomically inside a single `vault.transaction`.
    /// Any cross-group mismatch or invalid payload rolls back the Sender Key ratchet cleanly.
    /// Out-of-order `CompactGroupControl` transitions are quarantined for replay on predecessor arrival;
    /// roster hash mismatches write `"group-membership-conflict"`; duplicate messages are ignored idempotently.
    private func processSingleAuthorizedItem(
        _ item: GroupBroadcastItem,
        group: GroupSnapshot,
        nowMs: Int64,
        quarantineOnFailure: Bool
    ) throws -> SingleItemResult {
        var decryptedControlIfFailed: CompactGroupControl? = nil
        do {
            return try store.vault.transaction {
                if item.kind != "control", try store.messageInTransaction(group.id, id: item.message_id) != nil {
                    try senderKeys.removeQuarantinedBroadcastInTransaction(
                        groupID: group.id, seq: item.seq, messageID: item.message_id, kind: item.kind)
                    return .ignored
                }
                let clear = try senderKeys.decryptBroadcastInTransaction(
                    item.ciphertext, from: item.sender_id, groupID: group.id)
                if item.kind == "control" {
                    guard let obj = try? JSONSerialization.jsonObject(with: clear) as? [String: Any],
                        let control = try? CompactGroupControl.fromJSON(obj),
                        control.groupID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == key(group.id),
                        control.epoch == item.epoch
                    else {
                        throw GroupsFailure.invalidMessage
                    }
                    decryptedControlIfFailed = control
                    let updated = try membership.applyCompactControlInTransaction(
                        control, currentEpoch: group.epoch, maxMembers: group.effectiveMaxMembers,
                        authenticatedSender: item.sender_id, envelopeEpoch: item.epoch)
                    if control.action == .remove || control.rotateSenderKey {
                        let removed = control.delta.removed.compactMap(UUID.init(uuidString:))
                        for uid in removed {
                            try senderKeys.markRotationNeededInTransaction(
                                groupID: group.id, removedUserID: uid, clearInboundSenderKey: true)
                        }
                        if removed.isEmpty {
                            try senderKeys.markRotationNeededInTransaction(groupID: group.id)
                        }
                    } else if control.action == .add {
                        for added in control.delta.added {
                            if let uid = UUID(uuidString: added.canonicalUserID), uid != account {
                                try senderKeys.clearPeerInboundStateInTransaction(groupID: group.id, userID: uid)
                            }
                        }
                    }
                    return .controlApplied(updated)
                }

                let (message, inserted) = try GroupsV2BroadcastCodec.applyMessagePlaintextInTransaction(
                    clear, item: item, group: group, store: store, nowMs: nowMs)
                return .message(message, inserted: inserted)
            }
        } catch GroupsV2SenderKeys.Failure.missingSenderKey {
            if quarantineOnFailure {
                try senderKeys.quarantineBroadcast(makeQuarantined(item, groupID: group.id, nowMs: nowMs))
            }
            return .quarantinedMissingKey(item.sender_id)
        } catch GroupsV2SenderKeys.Failure.distributionMismatch, GroupsV2SenderKeys.Failure.invalidCiphertext,
            SignalError.duplicatedMessage, SignalError.invalidSignature, SignalError.protobufError,
            SignalError.legacyCiphertextVersion, SignalError.unknownCiphertextVersion,
            SignalError.unrecognizedMessageVersion
        {
            // Cross-group replay, idempotent duplicate, tampered signature, or corrupt ciphertext:
            // reject/ignore and evict any matching quarantine poison row without burning ratchets
            // or spamming /skdm-request.
            removeQuarantinedItemLogging(groupID: group.id, item: item)
            return .ignored
        } catch is SignalError {
            // Missing or rotated Sender Key generation: quarantine until refreshed SKDM arrives.
            if quarantineOnFailure {
                try senderKeys.quarantineBroadcast(makeQuarantined(item, groupID: group.id, nowMs: nowMs))
            }
            return .quarantinedMissingKey(item.sender_id)
        } catch GroupsFailure.retryRequiresReview where item.kind == "control" {
            if quarantineOnFailure {
                try senderKeys.quarantineBroadcast(makeQuarantined(item, groupID: group.id, nowMs: nowMs))
            }
            markRotationIfRequired(decryptedControlIfFailed, groupID: group.id)
            return .quarantinedOutOfOrderControl
        } catch let error where item.kind == "control" && Self.isRosterConflictError(error) {
            if let failedControl = decryptedControlIfFailed {
                try recordMembershipConflictLogging(groupID: group.id, control: failedControl)
            }
            return .conflictRecorded
        } catch {
            if Self.isFatalStorageError(error) { throw error }
            return handleTerminalBroadcastError(
                error, groupID: group.id, item: item, decryptedControl: decryptedControlIfFailed)
        }
    }

    private func recordMembershipConflictLogging(groupID: UUID, control: CompactGroupControl) throws {
        do {
            try store.vault.transaction {
                try store.vault.put(
                    "group-membership-conflict", key(groupID), Data(control.toCanonicalJSON().utf8))
                if control.action == .remove || control.rotateSenderKey {
                    try senderKeys.markRotationNeededInTransaction(groupID: groupID, removedUserID: nil)
                }
            }
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.logger.error("groups_v2_conflict_write_failed error=\(errSummary, privacy: .public)")
            if Self.isFatalStorageError(error) { throw error }
        }
    }

    private func markRotationIfRequired(_ control: CompactGroupControl?, groupID: UUID) {
        guard let control, control.action == .remove || control.rotateSenderKey else { return }
        do {
            try senderKeys.markRotationNeeded(groupID: groupID, removedUserID: nil)
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.logger.error("groups_v2_mark_rotation_failed error=\(errSummary, privacy: .public)")
        }
    }

    private func handleTerminalBroadcastError(
        _ error: Error,
        groupID: UUID,
        item: GroupBroadcastItem,
        decryptedControl: CompactGroupControl?
    ) -> SingleItemResult {
        if item.kind == "control" {
            markRotationIfRequired(decryptedControl, groupID: groupID)
        }
        let isTransientOrVaultError =
            error is CancellationError || error is MessageVault.Failure || MessageVault.classify(error) != nil
        if !isTransientOrVaultError {
            removeQuarantinedItemLogging(groupID: groupID, item: item)
        }
        return .ignored
    }

    private func removeQuarantinedItemLogging(groupID: UUID, item: GroupBroadcastItem) {
        do {
            try senderKeys.removeQuarantinedBroadcast(
                groupID: groupID, seq: item.seq, messageID: item.message_id, kind: item.kind)
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.logger.warning("groups_v2_quarantine_remove_failed error=\(errSummary, privacy: .public)")
        }
    }

    private func removeQuarantinedLogging(groupID: UUID, entry: GroupV2QuarantinedBroadcast) {
        do {
            try senderKeys.removeQuarantinedBroadcast(
                groupID: groupID, seq: entry.seq, messageID: entry.message_id, kind: entry.kind)
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.logger.warning("groups_v2_quarantine_remove_failed error=\(errSummary, privacy: .public)")
        }
    }

    private static func isRosterConflictError(_ error: Error) -> Bool {
        if case MessageJournal.Failure.conflict = error { return true }
        guard let validation = error as? GroupsV2ValidationError else { return false }
        return validation == .prevRosterHashMismatch || validation == .nextRosterHashMismatch
            || validation == .rosterHashMismatch
    }

    private func makeQuarantined(_ item: GroupBroadcastItem, groupID: UUID, nowMs: Int64) -> GroupV2QuarantinedBroadcast
    {
        GroupV2QuarantinedBroadcast(
            group_id: groupID, seq: item.seq, message_id: item.message_id, sender_id: item.sender_id,
            sender_device_id: item.sender_device_id, epoch: item.epoch, kind: item.kind,
            cipher_type: item.cipher_type, ciphertext: item.ciphertext, attachment_ids: item.attachment_ids,
            silent: item.silent, created_at: item.created_at, expires_at: item.expires_at,
            quarantined_at_ms: nowMs)
    }

    // MARK: - Incoming SKDM & Re-Validated Quarantine Replay

    func receiveIncomingSKDM(
        _ item: GroupIncoming,
        group: GroupSnapshot?,
        blockedSnapshot: Set<UUID>,
        nowMs: Int64,
        certNowMs: Int64? = nil
    ) throws -> [GroupMessage] {
        try receiveIncomingSKDMOutcome(
            item, group: group, blockedSnapshot: blockedSnapshot, nowMs: nowMs, certNowMs: certNowMs
        ).messages
    }

    func receiveIncomingSKDMOutcome(
        _ item: GroupIncoming,
        group: GroupSnapshot?,
        blockedSnapshot: Set<UUID>,
        nowMs: Int64,
        certNowMs: Int64? = nil
    ) throws -> (messages: [GroupMessage], senderThrottleShouldClear: Bool, bootstrapRejectedStale: Bool) {
        let largeGroupAutoAccept = group?.largeRoomBehavior.isLargeGroup == true
        let txResult:
            (
                processed: Bool,
                keyAdvanced: Bool,
                deviceReplaced: Bool,
                bootstrapped: Bool,
                bootstrapRejectedStale: Bool
            ) = try store.vault.transaction {
                let senderKey = key(item.sender_id)
                let peerGenKey = "\(key(item.group_id))/\(senderKey)"
                let prevGen = try store.vault.get(GroupsV2SenderKeys.peerKeyGenKind, peerGenKey).flatMap {
                    Int(String(decoding: $0, as: UTF8.self))
                }
                let prevDevice = try store.vault.get("peer-device", senderKey)
                let incomingDevice = Data(key(item.sender_device_id).utf8)
                let prevApproved = try membership.currentInTransaction(item.group_id)
                guard
                    let payload = try senderKeys.receivePairwiseSKDMEnvelopeInTransaction(
                        item, nowMs: nowMs, certNowMs: certNowMs,
                        autoAcceptUnverifiedLargeGroup: largeGroupAutoAccept)
                else {
                    return (false, false, false, false, false)
                }
                let keyAdvanced = payload.keyGeneration > (prevGen ?? 0)
                let deviceReplaced = prevDevice != nil && prevDevice != incomingDevice
                var bootstrapped = false
                var bootstrapRejectedStale = false
                if let bootstrapBytes = try payload.bootstrapRosterZlibBytes() {
                    // Unconditionally ignore bootstrap_roster_zlib for active members at the current join epoch;
                    // allow verified admin re-bootstrap after kick/leave → re-invite (`R4-P0-5`).
                    if try membership.canAcceptBootstrapInTransaction(groupID: item.group_id, serverGroup: group) {
                        let packet = try BootstrapRosterPacket.decodeAndVerify(bootstrapBytes)
                        guard packet.groupID == key(item.group_id) else {
                            throw GroupsFailure.invalidResponse
                        }
                        if let serverGroup = group, !serverGroup.isCompactSummary,
                            packet.epoch < serverGroup.epoch
                        {
                            // Stale bootstrap packet from before a back-to-back approveJoin epoch bump:
                            // keep the valid sender key and immediately re-request at serverGroup.epoch.
                            bootstrapRejectedStale = true
                        } else {
                            let updated = try membership.bootstrapFromPacketInTransaction(
                                packet, authenticatedSender: item.sender_id, serverGroup: group)
                            bootstrapped = (prevApproved == nil) || (updated != prevApproved)
                        }
                    }
                }
                return (true, keyAdvanced, deviceReplaced, bootstrapped, bootstrapRejectedStale)
            }
        let activeGroup =
            group.flatMap { (!$0.isCompactSummary && !$0.members.isEmpty) ? $0 : nil }
            ?? (try? store.snapshots().first(where: { $0.id == item.group_id }))
            ?? group
        guard txResult.processed, let activeGroup else {
            let shouldClear =
                txResult.processed
                && (txResult.keyAdvanced || txResult.deviceReplaced || txResult.bootstrapped
                    || txResult.bootstrapRejectedStale)
            return ([], shouldClear, txResult.bootstrapRejectedStale)
        }
        // Replay quarantined broadcasts across ALL senders whose keys are now available
        // (essential after initial bootstrap or when a control unlocks another peer's messages).
        let recovered = try replayQuarantined(
            group: activeGroup, senderID: nil, blockedSnapshot: blockedSnapshot, nowMs: nowMs)
        let shouldClear =
            txResult.keyAdvanced || txResult.deviceReplaced || txResult.bootstrapped
            || txResult.bootstrapRejectedStale || !recovered.isEmpty
        return (recovered, shouldClear, txResult.bootstrapRejectedStale)
    }

    func replayPendingQuarantined(
        group: GroupSnapshot,
        blockedSnapshot: Set<UUID>,
        nowMs: Int64
    ) throws -> (messages: [GroupMessage], appliedControls: Int) {
        guard try senderKeys.hasQuarantinedBroadcasts(groupID: group.id) else {
            return ([], 0)
        }
        do {
            _ = try senderKeys.pruneExpiredMessageQuarantine(groupID: group.id, nowMs: nowMs)
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.logger.warning("groups_v2_quarantine_prune_failed error=\(errSummary, privacy: .public)")
        }
        let stored = try? store.snapshots().first(where: { $0.id == group.id })
        let activeGroup =
            stored.flatMap { (!$0.isCompactSummary && !$0.members.isEmpty && $0.epoch >= group.epoch) ? $0 : nil }
            ?? group
        return try replayQuarantinedPass(
            group: activeGroup, senderID: nil, blockedSnapshot: blockedSnapshot, nowMs: nowMs)
    }

    func replayQuarantined(
        group: GroupSnapshot,
        senderID: UUID?,
        blockedSnapshot: Set<UUID>,
        nowMs: Int64
    ) throws -> [GroupMessage] {
        try replayQuarantinedPass(group: group, senderID: senderID, blockedSnapshot: blockedSnapshot, nowMs: nowMs)
            .messages
    }

    private func replayQuarantinedPass(
        group: GroupSnapshot,
        senderID: UUID?,
        blockedSnapshot: Set<UUID>,
        nowMs: Int64
    ) throws -> (messages: [GroupMessage], appliedControls: Int) {
        var recovered: [GroupMessage] = []
        var totalControls = 0
        var activeSenderFilter = senderID

        for _ in 0..<8 {
            let waiting = try senderKeys.quarantinedBroadcasts(groupID: group.id, senderID: activeSenderFilter)
            guard !waiting.isEmpty else { break }

            let initialState: (hasConflict: Bool, approved: GroupApprovedRoster?) = try store.vault.readTransaction {
                let conflict = try store.vault.get("group-membership-conflict", key(group.id)) != nil
                let approved = try membership.currentInTransaction(group.id)
                return (conflict, approved)
            }
            guard !initialState.hasConflict else { break }
            var approvedIDs: Set<UUID>? = initialState.approved.map { Set($0.members.map(\.user_id)) }
            var appliedControlInPass = false
            var hitConflict = false

            for entry in waiting {
                if entry.kind != "control", nowMs - entry.quarantined_at_ms >= GroupsV2SenderKeys.quarantineTTLMs {
                    removeQuarantinedLogging(groupID: group.id, entry: entry)
                    continue
                }
                guard entry.sender_id != account,
                    entry.cipher_type == GroupsV2SenderKeys.senderKeyCipherType
                else {
                    removeQuarantinedLogging(groupID: group.id, entry: entry)
                    continue
                }
                let blockedInVault: Bool
                do {
                    blockedInVault = try isSenderBlockedInVault(entry.sender_id)
                } catch {
                    let errSummary = MessageVault.nonPIILogDescription(error)
                    Self.logger.error(
                        "groups_v2_replay_block_check_failed error=\(errSummary, privacy: .public)")
                    throw error
                }
                if blockedSnapshot.contains(entry.sender_id) || blockedInVault {
                    removeQuarantinedLogging(groupID: group.id, entry: entry)
                    continue
                }
                guard approvedIDs?.contains(entry.sender_id) == true,
                    approvedIDs?.contains(account) == true
                else {
                    continue
                }
                let item = GroupBroadcastItem(
                    seq: entry.seq, message_id: entry.message_id, sender_id: entry.sender_id,
                    sender_device_id: entry.sender_device_id, epoch: entry.epoch, kind: entry.kind,
                    cipher_type: entry.cipher_type, ciphertext: entry.ciphertext,
                    attachment_ids: entry.attachment_ids, silent: entry.silent,
                    created_at: entry.created_at, expires_at: entry.expires_at)

                switch try processSingleAuthorizedItem(item, group: group, nowMs: nowMs, quarantineOnFailure: false) {
                case .message(let msg, let inserted):
                    removeQuarantinedLogging(groupID: group.id, entry: entry)
                    if inserted { recovered.append(msg) }
                case .controlApplied(let updated):
                    approvedIDs = Set(updated.members.map(\.user_id))
                    appliedControlInPass = true
                    totalControls += 1
                    removeQuarantinedLogging(groupID: group.id, entry: entry)
                case .quarantinedMissingKey, .quarantinedOutOfOrderControl:
                    continue
                case .conflictRecorded:
                    removeQuarantinedLogging(groupID: group.id, entry: entry)
                    hitConflict = true
                case .ignored:
                    removeQuarantinedLogging(groupID: group.id, entry: entry)
                }
                if hitConflict { break }
            }
            if hitConflict || !appliedControlInPass { break }
            // Once a control advances approved membership, re-check all senders in the next pass.
            activeSenderFilter = nil
        }
        return (recovered, totalControls)
    }

    // MARK: - Roster Delta Departure Detection

    func detectDeparturesAndMarkRotation(cached: GroupSnapshot, fresh: GroupSnapshot) throws {
        MainThreadGuard.assertOffMainThread("GroupsV2CryptoWorker.detectDeparturesAndMarkRotation")
        guard fresh.isV2, !fresh.isCompactSummary else { return }
        let newIDs = Set(fresh.members.map(\.user_id))
        try store.vault.transaction {
            let oldIDs: Set<UUID>?
            if !cached.isCompactSummary && !cached.members.isEmpty {
                oldIDs = Set(cached.members.map(\.user_id))
            } else if let approved = try membership.currentInTransaction(fresh.id) {
                oldIDs = Set(approved.members.map(\.user_id))
            } else {
                oldIDs = nil
            }
            guard let oldIDs else {
                // Transitioning from an unknown compact prior roster: conservatively rotate local Sender Key.
                try senderKeys.markRotationNeededInTransaction(groupID: fresh.id)
                return
            }
            let departed = oldIDs.subtracting(newIDs)
            for uid in departed {
                try senderKeys.markRotationNeededInTransaction(groupID: fresh.id, removedUserID: uid)
            }
        }
    }
}
