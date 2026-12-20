import Foundation
import LibSignalClient
import VipiCore

struct GroupBroadcastCursor: Codable, Equatable, Sendable {
    var last_seq: Int
    var last_acked_seq: Int
}

/// Ownership: Orchestrates Groups v2 Sender Keys distribution, single-ciphertext broadcast send/sync,
/// hash-chained compact controls, delta roster sync, quarantine self-healing, and `1 -> 2` upgrades.
/// Threading: `@MainActor` coordinator that dispatches ALL heavy PQXDH `establishGroupPeer()`,
/// `signalEncrypt()`, `groupEncrypt()`, `groupDecrypt()`, and batched SQLCipher `vault` transactions
/// off `@MainActor` via `GroupsV2CryptoWorker`, publishing UI refreshes back on `@MainActor`.
/// Security: Never trusts relay roster snapshots without locally approved membership / verified
/// `CompactGroupControl` or admin-authenticated `BootstrapRosterPacket` hash chains, enforces mandatory
/// Sender Key rotation on any removal/departure, and blocks cross-group `SenderKeyMessage` replay.
@MainActor final class GroupsV2Coordinator {
    static let cursorKind = GroupsV2CryptoWorker.cursorKind

    let account: UUID
    let api: GroupsAPI
    let store: GroupsStore
    let membership: GroupsMembership
    let senderKeys: GroupsV2SenderKeys
    private let worker: GroupsV2CryptoWorker
    private let blockedPeersProvider: () -> Set<UUID>
    private let uploadAttachments: ([AttachmentManifest]) async throws -> Void
    private let onCommitted: (GroupMessage) -> Void
    var onRosterRefreshed: ((GroupSnapshot) -> Void)?
    var onPeerIdentityChanged: ((UUID) -> Void)?

    init(
        account: UUID,
        api: GroupsAPI,
        store: GroupsStore,
        membership: GroupsMembership,
        core: MessagingCore,
        blockedPeersProvider: @escaping () -> Set<UUID> = { [] },
        uploadAttachments: @escaping ([AttachmentManifest]) async throws -> Void = { _ in },
        onCommitted: @escaping (GroupMessage) -> Void = { _ in },
        onRosterRefreshed: ((GroupSnapshot) -> Void)? = nil
    ) {
        self.account = account
        self.api = api
        self.store = store
        self.membership = membership
        let senderKeysEngine = GroupsV2SenderKeys(vault: store.vault, core: core)
        self.senderKeys = senderKeysEngine
        self.worker = GroupsV2CryptoWorker(
            account: account,
            deviceID: api.device.id,
            store: store,
            membership: membership,
            senderKeys: senderKeysEngine)
        self.blockedPeersProvider = blockedPeersProvider
        self.uploadAttachments = uploadAttachments
        self.onCommitted = onCommitted
        self.onRosterRefreshed = onRosterRefreshed
    }

    private var nowMs: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

    // MARK: - Broadcast Cursor & Durable Control Outbox

    func cursor(for groupID: UUID) throws -> GroupBroadcastCursor {
        try worker.cursor(for: groupID)
    }

    func enqueueControlOutboxInTransaction(_ record: PendingV2ControlOutboxRecord) throws {
        try worker.enqueueControlOutboxInTransaction(record)
    }

    func pendingControlOutbox(groupID: UUID) throws -> [PendingV2ControlOutboxRecord] {
        try worker.pendingControlOutbox(groupID: groupID)
    }

    func removeControlOutbox(_ record: PendingV2ControlOutboxRecord) throws {
        try worker.removeControlOutbox(record)
    }

    func clearPendingBroadcast(groupID: UUID, messageID: UUID) throws {
        try worker.clearPendingBroadcast(groupID: groupID, messageID: messageID)
    }

    // MARK: - Best-Effort Non-Blocking PreKey Claim & SKDM Fanout

    /// Ensures all reachable active co-members hold our current Sender Key.
    /// Claims missing peer bundles in batches of 50 (`POST /v1/groups/{id}/keys/claim`) with seamless
    /// `last_resort_kem` support, persists per-peer skip/backoff state, auto-accepts unverified identity
    /// rotation in large groups (`> 25`), and delivers pairwise SKDMs in batches of `<= 100`.
    @discardableResult
    func ensureSenderKeyDistributed(
        for group: GroupSnapshot,
        targetSubset: Set<UUID>? = nil,
        bootstrapPacketZlib: Data? = nil,
        bootstrapTargets: Set<UUID> = [],
        bypassBackoff: Bool = false,
        retriedStaleEpoch: Bool = false
    ) async throws -> GroupSKDMDistributionSummary {
        let now = nowMs
        let blocked = blockedPeersProvider()
        let worker = self.worker
        let prepared = try await Task.detached(priority: .userInitiated) {
            try worker.prepareDistribution(
                group: group,
                blocked: blocked,
                targetSubset: targetSubset,
                nowMs: now,
                bypassBackoff: bypassBackoff)
        }.value
        guard !prepared.missing.isEmpty else {
            return GroupSKDMDistributionSummary(rotated: prepared.rotated, delivered: [], skipped: [])
        }

        let largeGroupAutoAccept = group.largeRoomBehavior.isLargeGroup
        let deviceByUser = Dictionary(
            uniqueKeysWithValues: prepared.missing.compactMap { member in
                member.device_id.map { (member.user_id, $0) }
            })

        // 1. Batch-claim missing pairwise sessions in chunks of 50; never abort remaining chunks on 1 failure.
        try await claimMissingSessions(
            groupID: group.id,
            needSession: prepared.needSession,
            deviceByUser: deviceByUser,
            largeGroupAutoAccept: largeGroupAutoAccept,
            nowMs: now)

        // 2. Seal SKDMs off @MainActor and send in batches of <= 100.
        let sealed = try await Task.detached(priority: .userInitiated) {
            try worker.sealSKDMs(
                groupID: group.id,
                epoch: group.epoch,
                skdmBytes: prepared.skdmBytes,
                keyGeneration: prepared.keyGeneration,
                recipients: prepared.missing,
                bootstrapPacketZlib: bootstrapPacketZlib,
                bootstrapTargets: bootstrapTargets,
                nowMs: now)
        }.value

        var deliveredAll: [UUID] = []
        var skippedAll: [UUID] = sealed.skippedPeers
        for batchStart in stride(from: 0, to: sealed.envelopes.count, by: GroupsAPI.maxSKDMBatchSize) {
            try Task.checkCancellation()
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
                var skipEntries: [(userID: UUID, deviceID: UUID, reason: GroupSKDMSkipState.Reason)] = []
                for uid in response.skipped_blocked {
                    if let devID = deviceByUser[uid] { skipEntries.append((uid, devID, .skippedBlocked)) }
                }
                for uid in response.skipped_stale_device {
                    if let devID = deviceByUser[uid] { skipEntries.append((uid, devID, .staleDevice)) }
                }
                let finalSkips = skipEntries
                try await Task.detached(priority: .userInitiated) {
                    try worker.senderKeys.recordDistributed(groupID: group.id, delivered: deliveredPairs)
                    try worker.senderKeys.recordSkipBackoff(groupID: group.id, entries: finalSkips, nowMs: now)
                }.value
            } catch is CancellationError {
                throw CancellationError()
            } catch let failure as ServiceFailure
                where failure.status == 409
                && (failure.code == "stale_group_epoch" || failure.code == "group_epoch_changed")
            {
                // Never poison per-peer exponential skip backoff on epoch drift (`R4-P1-26`);
                // refresh the roster delta and retry SKDM delivery once at the current epoch.
                guard !retriedStaleEpoch else { throw failure }
                let refreshed = try await syncRosterDelta(cached: group)
                onRosterRefreshed?(refreshed)
                return try await ensureSenderKeyDistributed(
                    for: refreshed,
                    targetSubset: targetSubset,
                    bootstrapPacketZlib: bootstrapPacketZlib,
                    bootstrapTargets: bootstrapTargets,
                    bypassBackoff: bypassBackoff,
                    retriedStaleEpoch: true)
            } catch {
                let reason = Self.backoffReason(for: error)
                let entries = batch.map { (userID: $0.recipient_id, deviceID: $0.recipient_device_id, reason: reason) }
                await Task.detached(priority: .userInitiated) {
                    try? worker.senderKeys.recordSkipBackoff(groupID: group.id, entries: entries, nowMs: now)
                }.value
                skippedAll.append(contentsOf: batch.map(\.recipient_id))
            }
        }
        return GroupSKDMDistributionSummary(
            rotated: prepared.rotated, delivered: deliveredAll, skipped: skippedAll)
    }

    private func claimMissingSessions(
        groupID: UUID,
        needSession: [GroupMember],
        deviceByUser: [UUID: UUID],
        largeGroupAutoAccept: Bool,
        nowMs: Int64
    ) async throws {
        let worker = self.worker
        for chunkStart in stride(from: 0, to: needSession.count, by: GroupsAPI.maxGroupKeyClaimBatch) {
            try Task.checkCancellation()
            let chunkEnd = min(chunkStart + GroupsAPI.maxGroupKeyClaimBatch, needSession.count)
            let chunk = Array(needSession[chunkStart..<chunkEnd])
            let claims = chunk.map { (userID: $0.user_id, requestID: UUID()) }
            do {
                let claimed = try await api.claimGroupKeys(groupID: groupID, claims: claims)
                let outcome = await Task.detached(priority: .userInitiated) {
                    worker.establishClaimedBundles(
                        groupID: groupID,
                        claimed: claimed,
                        deviceByUser: deviceByUser,
                        largeGroupAutoAccept: largeGroupAutoAccept,
                        nowMs: nowMs)
                }.value
                for peer in outcome.identityChangedPeers {
                    onPeerIdentityChanged?(peer)
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                let reason = Self.backoffReason(for: error)
                let entries = chunk.compactMap { m -> (UUID, UUID, GroupSKDMSkipState.Reason)? in
                    m.device_id.map { (m.user_id, $0, reason) }
                }
                await Task.detached(priority: .userInitiated) {
                    try? worker.senderKeys.recordSkipBackoff(groupID: groupID, entries: entries, nowMs: nowMs)
                }.value
            }
        }
    }

    private static func backoffReason(for error: Error) -> GroupSKDMSkipState.Reason {
        if let failure = error as? ServiceFailure,
            failure.status == 429 || failure.code == "queue_full" || failure.code == "rate_limited"
        {
            return .queueFull
        }
        return .localError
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

        let worker = self.worker
        let encrypted = try await Task.detached(priority: .userInitiated) {
            try worker.encodeAndEncryptBroadcast(message: message, roster: roster, nowMs: now)
        }.value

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
        try await Task.detached(priority: .userInitiated) {
            try worker.commitAcceptedBroadcast(
                message: message, rosterID: roster.id, seq: receipt.seq, joinedSeq: roster.joined_seq)
        }.value
        return receipt
    }

    // MARK: - Hash-Chained Compact Control Broadcast (~260 B)

    /// Broadcasts a single `CompactGroupControl` over the group's Sender Key (`~260 B` plaintext).
    /// When `control.action == .remove` or `control.rotateSenderKey`, rotates our local Sender Key and
    /// distributes the new `SKDM` ONLY to remaining active members before encrypting.
    func broadcastCompactControl(
        _ control: CompactGroupControl,
        roster: GroupSnapshot,
        newJoiners: Set<UUID> = [],
        outboxRecord: PendingV2ControlOutboxRecord? = nil
    ) async throws -> GroupBroadcastReceipt {
        guard roster.isV2 else { throw GroupsFailure.invalidResponse }
        let worker = self.worker
        let bootstrapZlib = try await Task.detached(priority: .userInitiated) {
            try worker.prepareCompactControlBootstrap(control: control, roster: roster, newJoiners: newJoiners)
        }.value
        _ = try await ensureSenderKeyDistributed(
            for: roster, bootstrapPacketZlib: bootstrapZlib, bootstrapTargets: newJoiners)

        let canonicalBytes = Data(control.toCanonicalJSON().utf8)
        let now = nowMs
        let controlMessageID = outboxRecord?.id ?? UUID()
        let encrypted = try await Task.detached(priority: .userInitiated) {
            try worker.encryptOrReplayCompactControlBroadcast(
                messageID: controlMessageID, canonicalBytes: canonicalBytes, roster: roster, nowMs: now)
        }.value

        let receipt = try await api.sendBroadcast(
            groupID: roster.id,
            GroupBroadcastRequest(
                messageID: controlMessageID, expectedEpoch: roster.epoch, kind: "control",
                cipherType: encrypted.cipherType, ciphertext: encrypted.ciphertext,
                silent: true, createdAtMs: now))
        try await Task.detached(priority: .userInitiated) {
            try worker.commitCompactControlBroadcast(
                control: control, roster: roster, seq: receipt.seq, joinedSeq: roster.joined_seq,
                outboxRecord: outboxRecord, controlMessageID: controlMessageID)
        }.value
        return receipt
    }

    func buildBootstrapPacketZlib(
        for v2Roster: GroupsV2Roster, groupID: UUID, titleKeyOverrideB64: String? = nil
    ) throws -> Data {
        try worker.buildBootstrapPacketZlib(
            for: v2Roster, groupID: groupID, titleKeyOverrideB64: titleKeyOverrideB64)
    }

    func buildBootstrapPacketZlib(for roster: GroupSnapshot) throws -> Data? {
        try worker.buildBootstrapPacketZlib(for: roster)
    }

    // MARK: - Ordered Broadcast Sync, Self-Healing Quarantine & ACK

    @discardableResult
    func syncBroadcasts(for group: GroupSnapshot) async throws -> GroupBroadcastSyncResult {
        guard group.isV2 else {
            return GroupBroadcastSyncResult(receivedMessages: [], appliedControls: 0, quarantinedCount: 0, ackedSeq: 0)
        }
        let worker = self.worker
        var currentCursor = try await Task.detached(priority: .userInitiated) {
            try worker.cursor(for: group.id)
        }.value
        var afterSeq = max(currentCursor.last_seq, group.joined_seq ?? 0)
        var receivedMessages: [GroupMessage] = []
        var receivedMessageIDs = Set<UUID>()
        var appliedControls = 0
        var missingSenders = Set<UUID>()
        var highestSeq = afterSeq
        let blocked = blockedPeersProvider()

        for _ in 0..<25 {
            try Task.checkCancellation()
            let page = try await api.fetchBroadcasts(groupID: group.id, afterSeq: afterSeq, limit: 100)
            let now = nowMs
            let pageOutcome = try await Task.detached(priority: .userInitiated) {
                try worker.processBroadcastPage(
                    items: page.messages, group: group, blockedSnapshot: blocked, nowMs: now)
            }.value
            highestSeq = max(highestSeq, pageOutcome.highestSeq)
            for msg in pageOutcome.receivedMessages where receivedMessageIDs.insert(msg.id).inserted {
                receivedMessages.append(msg)
            }
            appliedControls += pageOutcome.appliedControls
            missingSenders.formUnion(pageOutcome.missingSenders)
            afterSeq = highestSeq
            if !page.has_more || page.messages.isEmpty { break }
        }

        // Also replay any previously quarantined broadcasts whose Sender Key or bootstrap state
        // arrived out-of-order or during cold start (even when `page.messages` is empty).
        let replayNow = nowMs
        let pendingReplay = try await Task.detached(priority: .userInitiated) {
            try worker.replayPendingQuarantined(
                group: group, blockedSnapshot: blocked, nowMs: replayNow)
        }.value
        for msg in pendingReplay.messages where receivedMessageIDs.insert(msg.id).inserted {
            receivedMessages.append(msg)
        }
        appliedControls += pendingReplay.appliedControls

        let pruneNow = nowMs
        let groupID = group.id
        let earliestControlGap = try await Task.detached(priority: .userInitiated) {
            _ = try? worker.senderKeys.pruneExpiredOrBlockedControlQuarantine(
                groupID: groupID, blockedPeers: blocked, nowMs: pruneNow)
            return try worker.senderKeys.minUnresolvedControlSeq(
                groupID: groupID, nowMs: pruneNow, blockedPeers: blocked)
        }.value
        let safeSeq: Int
        if let earliestControlGap {
            // Never advance or ACK the server cursor past an unresolved control gap.
            safeSeq = min(highestSeq, max(currentCursor.last_seq, earliestControlGap - 1))
        } else {
            safeSeq = highestSeq
        }

        if safeSeq > currentCursor.last_seq || safeSeq > currentCursor.last_acked_seq {
            let finalSeq = safeSeq
            if finalSeq > currentCursor.last_seq {
                try await Task.detached(priority: .userInitiated) {
                    try worker.advanceCursor(groupID: group.id, lastSeq: finalSeq)
                }.value
            }
            do {
                let ack = try await api.ackBroadcast(groupID: group.id, seq: finalSeq)
                try await Task.detached(priority: .userInitiated) {
                    try worker.advanceCursor(groupID: group.id, lastSeq: finalSeq, ackedSeq: ack.last_acked_seq)
                }.value
                currentCursor.last_acked_seq = max(currentCursor.last_acked_seq, ack.last_acked_seq)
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
            ackedSeq: max(currentCursor.last_acked_seq, safeSeq))
    }

    // MARK: - Incoming SKDM & Quarantine Replay

    /// Processes a pairwise `group_kind == "skdm"` envelope from `/v1/messages/pending`, applies any
    /// initial admin-authenticated `BootstrapRosterPacket` (unconditionally ignoring `bootstrap_roster_zlib`
    /// once local approved membership exists), and replays quarantined broadcasts after re-validating
    /// membership and block state.
    @discardableResult
    func receiveIncomingSKDM(_ item: GroupIncoming, group: GroupSnapshot?) throws -> [GroupMessage] {
        let recovered = try worker.receiveIncomingSKDM(
            item, group: group, blockedSnapshot: blockedPeersProvider(), nowMs: nowMs)
        for msg in recovered where msg.features?.reaction == nil && msg.collabObj?.op != .patch {
            onCommitted(msg)
        }
        return recovered
    }

    @discardableResult
    func replayQuarantined(group: GroupSnapshot, senderID: UUID? = nil) throws -> [GroupMessage] {
        let recovered = try worker.replayQuarantined(
            group: group, senderID: senderID, blockedSnapshot: blockedPeersProvider(), nowMs: nowMs)
        for msg in recovered where msg.features?.reaction == nil && msg.collabObj?.op != .patch {
            onCommitted(msg)
        }
        return recovered
    }

    // MARK: - Delta Roster Sync & SKDM Re-Distribution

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
            let worker = self.worker
            try await Task.detached(priority: .userInitiated) {
                try worker.detectDeparturesAndMarkRotation(cached: cached, fresh: fresh)
            }.value
            return fresh
        }
    }

    func respondToSKDMRequest(
        group: GroupSnapshot, requesterID: UUID, requesterDeviceID: UUID
    ) async throws {
        guard requesterID != account, group.isV2 else { return }
        let worker = self.worker
        try await Task.detached(priority: .userInitiated) {
            try worker.senderKeys.invalidatePeerDevice(groupID: group.id, userID: requesterID)
        }.value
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
        let includeBootstrap = updatedGroup.canManage(account)
        let finalGroup = updatedGroup
        let bootstrap: Data? =
            includeBootstrap
            ? try await Task.detached(priority: .userInitiated) {
                try worker.buildBootstrapPacketZlib(for: finalGroup)
            }.value
            : nil
        _ = try await ensureSenderKeyDistributed(
            for: finalGroup,
            targetSubset: [requesterID],
            bootstrapPacketZlib: bootstrap,
            bootstrapTargets: includeBootstrap ? [requesterID] : [],
            bypassBackoff: true)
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
