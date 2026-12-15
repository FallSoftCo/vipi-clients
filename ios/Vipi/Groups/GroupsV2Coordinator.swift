import Foundation
import LibSignalClient
import VipiCore

/// Wire payload carried inside a Groups v2 single-ciphertext `SenderKeyMessage` (`kind = "message"`).
struct GroupV2BroadcastPayload: Codable {
    static let wireVersion = 2
    static let wireKind = "group-v2-message"

    let version: Int
    let kind: String
    let group_id: UUID
    let message_id: UUID
    let sender: UUID
    let sender_device_id: UUID
    let epoch: Int
    let membership_revision: Int
    let createdAt: Int64
    let text: String
    var attachments: [AttachmentManifest]? = nil
    var features: WireChatFeatures? = nil
    var collab_obj: EncodedCollabObject? = nil
    var learning_context: EncodedLearningContext? = nil
    var payment_profile: EncodedPaymentProfile? = nil
    var mention_user_ids: [UUID]? = nil
}

struct GroupBroadcastCursor: Codable, Equatable, Sendable {
    var last_seq: Int
    var last_acked_seq: Int
}

/// Ownership: Orchestrates Groups v2 Sender Keys distribution, single-ciphertext broadcast send/sync,
/// hash-chained compact controls, delta roster sync, quarantine self-healing, and `1 -> 2` upgrades.
/// Threading: `@MainActor`; performs network I/O asynchronously and commits cryptographic and journal
/// mutations atomically inside `MessageVault` transactions.
/// Security: Never trusts relay roster snapshots without locally approved membership / verified
/// `CompactGroupControl` or `BootstrapRosterPacket` hash chains, and enforces mandatory Sender Key
/// rotation before encrypting after any member removal.
@MainActor final class GroupsV2Coordinator {
    static let cursorKind = "group-broadcast-cursor"

    let account: UUID
    let api: GroupsAPI
    let store: GroupsStore
    let membership: GroupsMembership
    let senderKeys: GroupsV2SenderKeys
    private let blockedPeersProvider: () -> Set<UUID>
    private let uploadAttachments: ([AttachmentManifest]) async throws -> Void
    private let onCommitted: (GroupMessage) -> Void
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    init(
        account: UUID,
        api: GroupsAPI,
        store: GroupsStore,
        membership: GroupsMembership,
        core: MessagingCore,
        blockedPeersProvider: @escaping () -> Set<UUID> = { [] },
        uploadAttachments: @escaping ([AttachmentManifest]) async throws -> Void = { _ in },
        onCommitted: @escaping (GroupMessage) -> Void = { _ in }
    ) {
        self.account = account
        self.api = api
        self.store = store
        self.membership = membership
        self.senderKeys = GroupsV2SenderKeys(vault: store.vault, core: core)
        self.blockedPeersProvider = blockedPeersProvider
        self.uploadAttachments = uploadAttachments
        self.onCommitted = onCommitted
    }

    private func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    private var nowMs: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

    // MARK: - Broadcast Cursor Persistence

    func cursor(for groupID: UUID) throws -> GroupBroadcastCursor {
        try store.vault.readTransaction {
            try cursorInTransaction(for: groupID)
        }
    }

    private func cursorInTransaction(for groupID: UUID) throws -> GroupBroadcastCursor {
        guard let bytes = try store.vault.get(Self.cursorKind, key(groupID)) else {
            return GroupBroadcastCursor(last_seq: 0, last_acked_seq: 0)
        }
        return try decoder.decode(GroupBroadcastCursor.self, from: bytes)
    }

    private func advanceCursor(groupID: UUID, lastSeq: Int, ackedSeq: Int? = nil) throws {
        try store.vault.transaction {
            var current = try cursorInTransaction(for: groupID)
            current.last_seq = max(current.last_seq, lastSeq)
            if let ackedSeq {
                current.last_acked_seq = max(current.last_acked_seq, ackedSeq)
            }
            try store.vault.put(Self.cursorKind, key(groupID), encoder.encode(current))
        }
    }

    // MARK: - Best-Effort Non-Blocking PreKey Claim & SKDM Fanout

    /// Ensures all reachable active co-members hold our current Sender Key.
    /// Claims missing peer bundles in batches of 50 (`POST /v1/groups/{id}/keys/claim`) with seamless
    /// `last_resort_kem` support, and delivers pairwise SKDMs in batches of <= 100 (`POST /v1/groups/{id}/skdm`).
    /// Never blocks the group if a single peer is blocked, offline, or stale.
    @discardableResult
    func ensureSenderKeyDistributed(
        for group: GroupSnapshot,
        targetSubset: Set<UUID>? = nil,
        bootstrapPacketZlib: Data? = nil,
        bootstrapTargets: Set<UUID> = []
    ) async throws -> GroupSKDMDistributionSummary {
        let now = nowMs
        let ensured = try senderKeys.ensureLocalDistributionMessage(groupID: group.id, nowMs: now)
        let blocked = blockedPeersProvider()
        var missing = try senderKeys.recipientsNeedingDistribution(
            groupID: group.id, activeMembers: group.members, blockedPeers: blocked)
        if let targetSubset {
            missing = missing.filter { targetSubset.contains($0.user_id) }
        }
        guard !missing.isEmpty else {
            return GroupSKDMDistributionSummary(rotated: ensured.rotated, delivered: [], skipped: [])
        }

        // 1. Batch-claim missing pairwise sessions in chunks of 50.
        let needSession: [GroupMember] = missing.filter { member in
            guard let devID = member.device_id else { return false }
            let peerKey = key(member.user_id)
            let hasValidSession =
                (try? store.vault.readTransaction {
                    let storedDev = try store.vault.get("peer-device", peerKey)
                    let devMatches = storedDev == Data(key(devID).utf8)
                    let sessionExists =
                        try senderKeys.core.store.loadSession(
                            for: GroupsV2SenderKeys.senderAddress(for: member.user_id), context: NullContext()) != nil
                    return devMatches && sessionExists
                }) == true
            return !hasValidSession
        }
        for chunkStart in stride(from: 0, to: needSession.count, by: GroupsAPI.maxGroupKeyClaimBatch) {
            let chunkEnd = min(chunkStart + GroupsAPI.maxGroupKeyClaimBatch, needSession.count)
            let chunk = Array(needSession[chunkStart..<chunkEnd])
            let claims = chunk.map { (userID: $0.user_id, requestID: UUID()) }
            do {
                let claimed = try await api.claimGroupKeys(groupID: group.id, claims: claims)
                for bundle in claimed.bundles {
                    do {
                        _ = try senderKeys.core.keys.establish(
                            peer: bundle.user_id, requestID: bundle.request_id, response: bundle)
                    } catch SignalKeys.Failure.existingSession {
                        continue
                    } catch {
                        continue
                    }
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                // Best-effort: proceed with already-established peers rather than stalling the room.
                break
            }
        }

        // 2. Seal SKDMs for every ready peer and send in batches of <= 100.
        let sealed = try senderKeys.sealSKDMEnvelopes(
            groupID: group.id,
            epoch: group.epoch,
            skdm: ensured.skdm,
            keyGeneration: ensured.meta.key_generation,
            recipients: missing,
            bootstrapPacketZlib: bootstrapPacketZlib,
            bootstrapTargets: bootstrapTargets)
        var deliveredAll: [UUID] = []
        var skippedAll: [UUID] = sealed.skippedPeers
        let deviceByUser = Dictionary(
            uniqueKeysWithValues: missing.compactMap { member in
                member.device_id.map { (member.user_id, $0) }
            })
        for batchStart in stride(from: 0, to: sealed.envelopes.count, by: GroupsAPI.maxSKDMBatchSize) {
            let batchEnd = min(batchStart + GroupsAPI.maxSKDMBatchSize, sealed.envelopes.count)
            let batch = Array(sealed.envelopes[batchStart..<batchEnd])
            do {
                let response = try await api.sendSKDMBatch(
                    groupID: group.id, epoch: group.epoch, envelopes: batch, createdAtMs: now)
                deliveredAll.append(contentsOf: response.delivered)
                skippedAll.append(contentsOf: response.skipped_blocked)
                skippedAll.append(contentsOf: response.skipped_stale_device)
                let deliveredPairs: [(userID: UUID, deviceID: UUID)] = response.delivered.compactMap { uid in
                    deviceByUser[uid].map { (uid, $0) }
                }
                try senderKeys.recordDistributed(groupID: group.id, delivered: deliveredPairs)
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                skippedAll.append(contentsOf: batch.map(\.recipient_id))
            }
        }
        return GroupSKDMDistributionSummary(
            rotated: ensured.rotated, delivered: deliveredAll, skipped: skippedAll)
    }

    // MARK: - Single-Ciphertext Broadcast Send

    func sendBroadcastMessage(
        _ message: GroupMessage,
        roster: GroupSnapshot,
        mentionUserIDs: [UUID] = []
    ) async throws -> GroupBroadcastReceipt {
        guard roster.isV2 else { throw GroupsFailure.invalidResponse }
        if let attachments = message.attachments, !attachments.isEmpty {
            guard attachments.count <= GroupsV2Policy.maxAttachmentsPerMessage else {
                throw GroupsFailure.invalidMessage
            }
            try await uploadAttachments(attachments)
        }

        // Best-effort SKDM distribution (auto-rotates first if REMOVE / age / count triggered).
        _ = try await ensureSenderKeyDistributed(for: roster)

        let now = nowMs
        let behavior = roster.largeRoomBehavior
        let clampedMentions = Array(
            Set(mentionUserIDs.filter { $0 != account })
        ).sorted { $0.uuidString < $1.uuidString }.prefix(behavior.maxMentionsPerMessage)
        let mentionList = Array(clampedMentions)

        let payloadBytes: Data = try store.vault.readTransaction {
            var payload = GroupV2BroadcastPayload(
                version: GroupV2BroadcastPayload.wireVersion,
                kind: GroupV2BroadcastPayload.wireKind,
                group_id: roster.id,
                message_id: message.id,
                sender: account,
                sender_device_id: api.device.id,
                epoch: roster.epoch,
                membership_revision: message.membershipRevision,
                createdAt: message.createdAt,
                text: message.text,
                attachments: message.attachments,
                features: message.features.map(WireChatFeatures.init),
                collab_obj: message.collabObj.map(EncodedCollabObject.init),
                mention_user_ids: mentionList.isEmpty ? nil : mentionList)
            var fitted = try ChatFeatures.fit(message.features) { candidate in
                var copy = payload
                copy.features = candidate.map(WireChatFeatures.init)
                return try encoder.encode(copy)
            }
            payload.features = fitted.0.map(WireChatFeatures.init)
            if behavior.broadcastPaymentProfile, message.features?.reaction == nil {
                if let pp = try PeerPaymentProfileStore.outboundProfileForPiggybackInTransaction(
                    store.vault, peer: roster.id, peerDevice: api.device.id, requireDirectTrust: false, now: now)
                {
                    var candidate = payload
                    candidate.payment_profile = EncodedPaymentProfile(pp)
                    if let encoded = try? encoder.encode(candidate), encoded.count <= 58_000 {
                        payload = candidate
                        fitted.1 = encoded
                    }
                }
            }
            return fitted.1
        }

        let encrypted = try senderKeys.encryptBroadcast(payloadBytes, groupID: roster.id, nowMs: now)
        let attachmentBlobIDs: [UUID] = (message.attachments ?? [])
            .flatMap(\.blobIDs)
            .compactMap(UUID.init(uuidString:))
        let isSilent = message.silent == true || message.collabObj?.op == .patch || message.features?.reaction != nil
        let request = GroupBroadcastRequest(
            messageID: message.id,
            expectedEpoch: roster.epoch,
            kind: "message",
            cipherType: encrypted.cipherType,
            ciphertext: encrypted.ciphertext,
            attachmentIDs: attachmentBlobIDs,
            mentionUserIDs: mentionList,
            silent: isSilent,
            createdAtMs: message.createdAt)
        let receipt = try await api.sendBroadcast(groupID: roster.id, request)
        guard receipt.admitted, receipt.message_id == message.id, receipt.group_id == roster.id else {
            throw GroupsFailure.invalidResponse
        }
        try store.vault.transaction {
            var accepted = message
            accepted.delivery = .accepted
            accepted.broadcastSeq = receipt.seq
            try store.saveMessageInTransaction(accepted)
            if let reaction = accepted.features?.reaction {
                let target = try store.messageInTransaction(accepted.groupID, id: reaction.message_id)
                let known =
                    target?.sender == reaction.target_sender_id && target?.features?.reaction == nil
                    && (target?.delivery == .accepted || target?.delivery == .received)
                try MessageReactions.apply(
                    store.vault, scope: .group, conversation: accepted.groupID, actor: accepted.sender,
                    device: api.device.id, event: accepted.id, reaction: reaction, targetKnown: known)
            } else {
                try MessageReactions.resolve(
                    store.vault,
                    id: MessageReactions.key(.group, accepted.groupID, accepted.id, accepted.sender))
                if accepted.sender == account {
                    try? recordSuccessfulChatSend(
                        store.vault,
                        key: "group-message/\(key(accepted.groupID))/\(key(accepted.id))",
                        authoredAt: accepted.createdAt)
                }
            }
            var cur = try cursorInTransaction(for: roster.id)
            cur.last_seq = max(cur.last_seq, receipt.seq)
            cur.last_acked_seq = max(cur.last_acked_seq, receipt.seq)
            try store.vault.put(Self.cursorKind, key(roster.id), encoder.encode(cur))
        }
        return receipt
    }

    // MARK: - Hash-Chained Compact Control Broadcast (~260 B)

    /// Broadcasts a single `CompactGroupControl` over the group's Sender Key (`~260 B` plaintext).
    /// When `control.action == .remove` or `control.rotateSenderKey`, rotates our local Sender Key and
    /// distributes the new `SKDM` ONLY to remaining active members before encrypting.
    func broadcastCompactControl(
        _ control: CompactGroupControl,
        roster: GroupSnapshot,
        newJoiners: Set<UUID> = []
    ) async throws -> GroupBroadcastReceipt {
        guard roster.isV2 else { throw GroupsFailure.invalidResponse }
        if control.action == .remove || control.rotateSenderKey {
            let removedIDs = control.delta.removed.compactMap(UUID.init(uuidString:))
            for removed in removedIDs {
                try senderKeys.markRotationNeeded(groupID: roster.id, removedUserID: removed)
            }
            if removedIDs.isEmpty { try senderKeys.markRotationNeeded(groupID: roster.id) }
        }
        var bootstrapZlib: Data? = nil
        if !newJoiners.isEmpty {
            let nextV2: GroupsV2Roster = try store.vault.readTransaction {
                guard let previous = try membership.currentInTransaction(roster.id) else {
                    throw GroupsFailure.unapprovedMembership
                }
                let prevV2 = previous.toV2Roster(
                    epoch: previous.epoch ?? roster.epoch, maxMembers: roster.effectiveMaxMembers)
                return try GroupsV2ControlValidator.applyCompactControl(
                    currentRoster: prevV2, control: control, authenticatedSender: account.uuidString.lowercased())
            }
            bootstrapZlib = try buildBootstrapPacketZlib(
                for: nextV2, groupID: roster.id, titleKeyOverrideB64: control.titleKeyB64)
        }
        _ = try await ensureSenderKeyDistributed(
            for: roster, bootstrapPacketZlib: bootstrapZlib, bootstrapTargets: newJoiners)
        let canonicalBytes = Data(control.toCanonicalJSON().utf8)
        let now = nowMs
        let encrypted = try senderKeys.encryptBroadcast(canonicalBytes, groupID: roster.id, nowMs: now)
        let receipt = try await api.sendBroadcast(
            groupID: roster.id,
            GroupBroadcastRequest(
                messageID: UUID(), expectedEpoch: roster.epoch, kind: "control",
                cipherType: encrypted.cipherType, ciphertext: encrypted.ciphertext,
                silent: true, createdAtMs: now))
        try store.vault.transaction {
            _ = try membership.applyCompactControlInTransaction(
                control, currentEpoch: roster.epoch, maxMembers: roster.effectiveMaxMembers,
                authenticatedSender: account)
            var cur = try cursorInTransaction(for: roster.id)
            cur.last_seq = max(cur.last_seq, receipt.seq)
            cur.last_acked_seq = max(cur.last_acked_seq, receipt.seq)
            try store.vault.put(Self.cursorKind, key(roster.id), encoder.encode(cur))
        }
        return receipt
    }

    func buildBootstrapPacketZlib(
        for v2Roster: GroupsV2Roster, groupID: UUID, titleKeyOverrideB64: String? = nil
    ) throws -> Data {
        try store.vault.readTransaction {
            let hash = GroupsV2RosterHash.compute(roster: v2Roster)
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
        guard let approved = try membership.current(roster.id) else { return nil }
        let v2Roster = approved.toV2Roster(
            epoch: approved.epoch ?? roster.epoch, maxMembers: roster.effectiveMaxMembers)
        return try buildBootstrapPacketZlib(for: v2Roster, groupID: roster.id)
    }

    // MARK: - Ordered Broadcast Sync, Self-Healing Quarantine & ACK

    @discardableResult
    func syncBroadcasts(for group: GroupSnapshot) async throws -> GroupBroadcastSyncResult {
        guard group.isV2 else {
            return GroupBroadcastSyncResult(receivedMessages: [], appliedControls: 0, quarantinedCount: 0, ackedSeq: 0)
        }
        var currentCursor = try cursor(for: group.id)
        var afterSeq = max(currentCursor.last_seq, group.joined_seq ?? 0)
        var receivedMessages: [GroupMessage] = []
        var appliedControls = 0
        var missingSenders = Set<UUID>()
        var highestSeq = afterSeq

        for _ in 0..<25 {
            let page = try await api.fetchBroadcasts(groupID: group.id, afterSeq: afterSeq, limit: 100)
            for item in page.messages {
                highestSeq = max(highestSeq, item.seq)
                let outcome = try processBroadcastItem(item, group: group)
                switch outcome {
                case .message(let msg, let newlyInserted):
                    if newlyInserted {
                        receivedMessages.append(msg)
                    }
                case .controlApplied:
                    appliedControls += 1
                case .quarantinedMissingKey(let senderID):
                    missingSenders.insert(senderID)
                case .ignored:
                    break
                }
            }
            afterSeq = highestSeq
            if !page.has_more || page.messages.isEmpty { break }
        }

        if highestSeq > currentCursor.last_seq {
            try advanceCursor(groupID: group.id, lastSeq: highestSeq)
            do {
                let ack = try await api.ackBroadcast(groupID: group.id, seq: highestSeq)
                try advanceCursor(groupID: group.id, lastSeq: highestSeq, ackedSeq: ack.last_acked_seq)
                currentCursor.last_acked_seq = ack.last_acked_seq
            } catch is CancellationError {
                throw CancellationError()
            } catch {}
        }

        if !missingSenders.isEmpty {
            let ordered = Array(missingSenders).sorted { $0.uuidString < $1.uuidString }
            for start in stride(from: 0, to: ordered.count, by: GroupsAPI.maxSKDMRequestSenders) {
                let end = min(start + GroupsAPI.maxSKDMRequestSenders, ordered.count)
                _ = try? await api.requestSKDM(groupID: group.id, senderUserIDs: Array(ordered[start..<end]))
            }
        }

        for msg in receivedMessages where msg.features?.reaction == nil && msg.collabObj?.op != .patch {
            onCommitted(msg)
        }
        return GroupBroadcastSyncResult(
            receivedMessages: receivedMessages,
            appliedControls: appliedControls,
            quarantinedCount: missingSenders.count,
            ackedSeq: max(currentCursor.last_acked_seq, highestSeq))
    }

    private enum BroadcastProcessOutcome {
        case message(GroupMessage, inserted: Bool)
        case controlApplied
        case quarantinedMissingKey(UUID)
        case ignored
    }

    private func processBroadcastItem(
        _ item: GroupBroadcastItem, group: GroupSnapshot
    ) throws -> BroadcastProcessOutcome {
        guard item.sender_id != account else { return .ignored }
        let blocked = blockedPeersProvider()
        guard !blocked.contains(item.sender_id), item.cipher_type == GroupsV2SenderKeys.senderKeyCipherType else {
            return .ignored
        }
        let senderBlockedInVault =
            (try? store.vault.readTransaction {
                try store.vault.get("blocked", key(item.sender_id)) != nil
            }) == true
        guard !senderBlockedInVault else { return .ignored }

        // Verify sender is an active member of our locally approved roster.
        let senderApproved = try store.vault.readTransaction {
            guard try store.vault.get("group-membership-conflict", key(group.id)) == nil,
                let approved = try membership.currentInTransaction(group.id)
            else { return false }
            return approved.contains(item.sender_id) && approved.contains(account)
        }
        guard senderApproved else {
            // Retain encrypted ciphertext in quarantine until membership bootstrap catches up.
            try senderKeys.quarantineBroadcast(makeQuarantined(item, groupID: group.id))
            return .quarantinedMissingKey(item.sender_id)
        }

        let clear: Data
        do {
            clear = try senderKeys.decryptBroadcast(item.ciphertext, from: item.sender_id, groupID: group.id)
        } catch {
            try senderKeys.quarantineBroadcast(makeQuarantined(item, groupID: group.id))
            return .quarantinedMissingKey(item.sender_id)
        }
        return try applyDecryptedBroadcast(clear, item: item, group: group)
    }

    private func makeQuarantined(_ item: GroupBroadcastItem, groupID: UUID) -> GroupV2QuarantinedBroadcast {
        GroupV2QuarantinedBroadcast(
            group_id: groupID, seq: item.seq, message_id: item.message_id, sender_id: item.sender_id,
            sender_device_id: item.sender_device_id, epoch: item.epoch, kind: item.kind,
            cipher_type: item.cipher_type, ciphertext: item.ciphertext, attachment_ids: item.attachment_ids,
            silent: item.silent, created_at: item.created_at, expires_at: item.expires_at,
            quarantined_at_ms: nowMs)
    }

    private func applyDecryptedBroadcast(
        _ clear: Data, item: GroupBroadcastItem, group: GroupSnapshot
    ) throws -> BroadcastProcessOutcome {
        if item.kind == "control" {
            guard let obj = try JSONSerialization.jsonObject(with: clear) as? [String: Any] else {
                throw GroupsFailure.invalidMessage
            }
            let control = try CompactGroupControl.fromJSON(obj)
            try store.vault.transaction {
                _ = try membership.applyCompactControlInTransaction(
                    control, currentEpoch: group.epoch, maxMembers: group.effectiveMaxMembers,
                    authenticatedSender: item.sender_id)
                if control.action == .remove || control.rotateSenderKey {
                    let removed = control.delta.removed.compactMap(UUID.init(uuidString:))
                    for uid in removed {
                        try senderKeys.markRotationNeededInTransaction(groupID: group.id, removedUserID: uid)
                    }
                    if removed.isEmpty { try senderKeys.markRotationNeededInTransaction(groupID: group.id) }
                }
            }
            return .controlApplied
        }

        let payload = try decoder.decode(GroupV2BroadcastPayload.self, from: clear)
        guard payload.version == GroupV2BroadcastPayload.wireVersion,
            payload.kind == GroupV2BroadcastPayload.wireKind,
            payload.group_id == group.id, payload.message_id == item.message_id,
            payload.sender == item.sender_id, payload.sender_device_id == item.sender_device_id,
            (!payload.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                || !(payload.attachments ?? []).isEmpty),
            payload.text.utf8.count <= 32_768
        else { throw GroupsFailure.invalidMessage }

        let validCollab = payload.collab_obj?.value?.validated()
        let message = GroupMessage(
            id: payload.message_id, groupID: group.id, epoch: item.epoch,
            membershipRevision: payload.membership_revision, sender: item.sender_id, text: payload.text,
            createdAt: payload.createdAt, delivery: .received,
            features: payload.features?.value?.validated(in: payload.text), collabObj: validCollab,
            silent: item.silent ? true : nil, attachments: payload.attachments, broadcastSeq: item.seq)
        let behavior = group.largeRoomBehavior
        let inserted: Bool = try store.vault.transaction {
            let existed = try store.messageInTransaction(group.id, id: message.id) != nil
            try store.saveMessageInTransaction(message)
            if let reaction = message.features?.reaction {
                let target = try store.messageInTransaction(group.id, id: reaction.message_id)
                let known =
                    target?.sender == reaction.target_sender_id && target?.features?.reaction == nil
                    && (target?.delivery == .accepted || target?.delivery == .received)
                try MessageReactions.apply(
                    store.vault, scope: .group, conversation: group.id, actor: message.sender,
                    device: item.sender_device_id, event: message.id, reaction: reaction, targetKnown: known)
            } else {
                try MessageReactions.resolve(
                    store.vault, id: MessageReactions.key(.group, group.id, message.id, message.sender))
            }
            if let lc = payload.learning_context?.value {
                try PeerLearningStore.receiveInTransaction(
                    store.vault, ref: .group(group.id), peer: item.sender_id, context: lc)
            }
            if behavior.broadcastPaymentProfile, let pp = payload.payment_profile?.value {
                try PeerPaymentProfileStore.receiveInTransaction(
                    store.vault, peer: item.sender_id, profile: pp, requireDirectTrust: false)
            }
            if let validCollab {
                try VipiCollabStore.applyIncomingInTransaction(
                    store.vault, ref: .group(group.id), payload: validCollab, sender: item.sender_id, now: nowMs)
            }
            return !existed
        }
        return .message(message, inserted: inserted)
    }

    // MARK: - Incoming SKDM & Quarantine Replay

    /// Processes a pairwise `group_kind == "skdm"` envelope from `/v1/messages/pending`, applies any
    /// verified `BootstrapRosterPacket`, and immediately replays quarantined broadcasts from that sender.
    @discardableResult
    func receiveIncomingSKDM(_ item: GroupIncoming, group: GroupSnapshot?) throws -> [GroupMessage] {
        guard let payload = try senderKeys.receivePairwiseSKDMEnvelope(item, nowMs: nowMs) else { return [] }
        if let bootstrapBytes = payload.bootstrap_roster_zlib {
            let packet = try BootstrapRosterPacket.decodeAndVerify(bootstrapBytes)
            guard packet.groupID == item.group_id.uuidString.lowercased(),
                packet.toRoster().role(for: item.sender_id.uuidString.lowercased()) != nil
            else { throw GroupsFailure.invalidResponse }
            try store.vault.transaction { _ = try membership.bootstrapFromPacketInTransaction(packet) }
        }
        guard let group else { return [] }
        return try replayQuarantined(group: group, senderID: item.sender_id)
    }

    @discardableResult
    func replayQuarantined(group: GroupSnapshot, senderID: UUID? = nil) throws -> [GroupMessage] {
        let waiting = try senderKeys.quarantinedBroadcasts(groupID: group.id, senderID: senderID)
        var recovered: [GroupMessage] = []
        for entry in waiting {
            let item = GroupBroadcastItem(
                seq: entry.seq, message_id: entry.message_id, sender_id: entry.sender_id,
                sender_device_id: entry.sender_device_id, epoch: entry.epoch, kind: entry.kind,
                cipher_type: entry.cipher_type, ciphertext: entry.ciphertext,
                attachment_ids: entry.attachment_ids, silent: entry.silent,
                created_at: entry.created_at, expires_at: entry.expires_at)
            guard
                let clear = try? senderKeys.decryptBroadcast(
                    item.ciphertext, from: item.sender_id, groupID: group.id)
            else { continue }
            if case .message(let msg, let inserted) = try applyDecryptedBroadcast(clear, item: item, group: group) {
                try senderKeys.removeQuarantinedBroadcast(groupID: group.id, messageID: entry.message_id)
                if inserted {
                    recovered.append(msg)
                    if msg.features?.reaction == nil && msg.collabObj?.op != .patch { onCommitted(msg) }
                }
            } else {
                try senderKeys.removeQuarantinedBroadcast(groupID: group.id, messageID: entry.message_id)
            }
        }
        return recovered
    }

    // MARK: - Delta Roster Sync & 1 -> 2 Upgrade

    func syncRosterDelta(cached: GroupSnapshot) async throws -> GroupSnapshot {
        let delta = try await api.detailDelta(cached.id, sinceEpoch: cached.isCompactSummary ? nil : cached.epoch)
        switch delta {
        case .unchanged(let meta):
            var updated = cached
            updated.protocol_version = meta.protocol_version
            updated.broadcast_seq = meta.broadcast_seq
            updated.last_acked_seq = meta.last_acked_seq
            updated.push_level = meta.push_level
            updated.member_count = meta.member_count
            return updated
        case .full(let fresh):
            let oldIDs = Set(cached.members.map(\.user_id))
            let newIDs = Set(fresh.members.map(\.user_id))
            let departed = oldIDs.subtracting(newIDs)
            if !departed.isEmpty {
                for uid in departed {
                    try senderKeys.markRotationNeeded(groupID: fresh.id, removedUserID: uid)
                }
            }
            return fresh
        }
    }

    func respondToSKDMRequest(
        group: GroupSnapshot, requesterID: UUID, requesterDeviceID: UUID
    ) async throws {
        guard requesterID != account, group.isV2 else { return }
        try senderKeys.invalidatePeerDevice(groupID: group.id, userID: requesterID)
        var updatedGroup = group
        if let idx = updatedGroup.members.firstIndex(where: { $0.user_id == requesterID }),
            updatedGroup.members[idx].device_id != requesterDeviceID
        {
            let m = updatedGroup.members[idx]
            updatedGroup.members[idx] = GroupMember(
                user_id: m.user_id, display_name: m.display_name, username: m.username,
                role: m.role, joined_epoch: m.joined_epoch, device_id: requesterDeviceID,
                chat_features_version: m.chat_features_version)
        }
        let bootstrap = try buildBootstrapPacketZlib(for: updatedGroup)
        _ = try await ensureSenderKeyDistributed(
            for: updatedGroup,
            targetSubset: [requesterID],
            bootstrapPacketZlib: bootstrap,
            bootstrapTargets: [requesterID])
    }
}

struct GroupSKDMDistributionSummary: Equatable, Sendable {
    let rotated: Bool
    let delivered: [UUID]
    let skipped: [UUID]
}

struct GroupBroadcastSyncResult: Equatable, Sendable {
    let receivedMessages: [GroupMessage]
    let appliedControls: Int
    let quarantinedCount: Int
    let ackedSeq: Int
}
