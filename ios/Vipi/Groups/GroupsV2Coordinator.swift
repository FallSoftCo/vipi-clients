import Foundation
import LibSignalClient
import VipiCore
import os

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
    static let bootstrapRequestThrottleMs: Int64 = 60_000
    static let detailRefreshThrottleMs: Int64 = 20_000

    let account: UUID
    let api: GroupsAPI
    let store: GroupsStore
    let membership: GroupsMembership
    let senderKeys: GroupsV2SenderKeys
    let vaultWork: VaultWorkRunner
    private let ownsVaultWork: Bool
    private(set) var closed = false
    nonisolated let closedState = OSAllocatedUnfairLock(initialState: false)
    let worker: GroupsV2CryptoWorker
    let blockedPeersProvider: () -> Set<UUID>
    private let uploadAttachments: ([AttachmentManifest]) async throws -> Void
    let onCommitted: (GroupMessage) -> Void
    private let nowMsProvider: () -> Int64
    private let certNowMsProvider: () -> Int64
    var onRosterRefreshed: ((GroupSnapshot) -> Void)?
    var onPeerIdentityChanged: ((UUID) -> Void)?
    var onBootstrapStateChanged: ((UUID, Bool) -> Void)?
    private var lastBootstrapRequestAtMs: [UUID: Int64] = [:]
    private var lastBootstrapRequestEpoch: [UUID: Int] = [:]
    private var lastSenderRequestAtMs: [UUID: [UUID: Int64]] = [:]
    private var lastSenderRequestEpoch: [UUID: [UUID: Int]] = [:]
    private var lastDetailRefreshAttemptAtMs: [UUID: Int64] = [:]
    private(set) var bootstrapPendingGroupIDs: Set<UUID> = []

    init(
        account: UUID,
        api: GroupsAPI,
        store: GroupsStore,
        membership: GroupsMembership,
        core: MessagingCore,
        blockedPeersProvider: @escaping () -> Set<UUID> = { [] },
        uploadAttachments: @escaping ([AttachmentManifest]) async throws -> Void = { _ in },
        onCommitted: @escaping (GroupMessage) -> Void = { _ in },
        onRosterRefreshed: ((GroupSnapshot) -> Void)? = nil,
        nowMsProvider: @escaping () -> Int64 = { ServerClock.shared.effectiveServerNowMs() },
        certNowMsProvider: @escaping () -> Int64 = { ServerClock.shared.sealedCertCheckNowMs() },
        vaultWork: VaultWorkRunner? = nil,
        ownsVaultWork: Bool = true
    ) {
        self.account = account
        self.api = api
        self.store = store
        self.membership = membership
        self.vaultWork = vaultWork ?? VaultWorkRunner()
        self.ownsVaultWork = (vaultWork == nil) ? true : ownsVaultWork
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
        self.nowMsProvider = nowMsProvider
        self.certNowMsProvider = certNowMsProvider
    }

    var nowMs: Int64 { nowMsProvider() }

    func clockSnapshot() -> (nowMs: Int64, certNowMs: Int64) {
        let now = nowMsProvider()
        return (now, max(certNowMsProvider(), now))
    }

    func applyBootstrappedSKDM(groupID: UUID, senderID: UUID, clearThrottle: Bool) {
        bootstrapPendingGroupIDs.remove(groupID)
        lastBootstrapRequestAtMs.removeValue(forKey: groupID)
        lastBootstrapRequestEpoch.removeValue(forKey: groupID)
        if clearThrottle {
            lastSenderRequestAtMs[groupID]?.removeValue(forKey: senderID)
            lastSenderRequestEpoch[groupID]?.removeValue(forKey: senderID)
        }
    }

    func resetBootstrapThrottle(groupID: UUID) {
        lastBootstrapRequestAtMs.removeValue(forKey: groupID)
        lastBootstrapRequestEpoch.removeValue(forKey: groupID)
        lastSenderRequestAtMs.removeValue(forKey: groupID)
        lastSenderRequestEpoch.removeValue(forKey: groupID)
        bootstrapPendingGroupIDs.remove(groupID)
    }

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
        let prepared = try await runVaultWork { worker, _ in
            try worker.prepareDistribution(
                group: group,
                blocked: blocked,
                targetSubset: targetSubset,
                bootstrapTargets: bootstrapTargets,
                hasBootstrapPacket: bootstrapPacketZlib != nil,
                nowMs: now,
                bypassBackoff: bypassBackoff)
        }
        let effectiveBootstrapZlib = bootstrapPacketZlib ?? prepared.catchUpBootstrapZlib
        let effectiveBootstrapTargets =
            effectiveBootstrapZlib != nil ? prepared.effectiveBootstrapTargets : []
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
        let sealed = try await runVaultWork { worker, _ in
            try worker.sealSKDMs(
                groupID: group.id,
                epoch: group.epoch,
                skdmBytes: prepared.skdmBytes,
                keyGeneration: prepared.keyGeneration,
                recipients: prepared.missing,
                bootstrapPacketZlib: effectiveBootstrapZlib,
                bootstrapTargets: effectiveBootstrapTargets,
                nowMs: now)
        }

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
                try await recordSKDMBatchOutcome(
                    groupID: group.id,
                    epoch: group.epoch,
                    response: response,
                    deviceByUser: deviceByUser,
                    bootstrappedTargets: effectiveBootstrapZlib != nil ? effectiveBootstrapTargets : [],
                    nowMs: now)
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
                try? await runVaultWork { worker, isCurrent in
                    guard isCurrent() else { throw CancellationError() }
                    try? worker.senderKeys.recordSkipBackoff(groupID: group.id, entries: entries, nowMs: now)
                }
                skippedAll.append(contentsOf: batch.map(\.recipient_id))
            }
        }
        return GroupSKDMDistributionSummary(
            rotated: prepared.rotated, delivered: deliveredAll, skipped: skippedAll)
    }

    private func recordSKDMBatchOutcome(
        groupID: UUID,
        epoch: Int,
        response: GroupSKDMBatchResponse,
        deviceByUser: [UUID: UUID],
        bootstrappedTargets: Set<UUID>,
        nowMs: Int64
    ) async throws {
        let deliveredPairs: [(userID: UUID, deviceID: UUID)] = response.delivered.compactMap { uid in
            deviceByUser[uid].map { (uid, $0) }
        }
        let deliveredBootstraps =
            bootstrappedTargets.isEmpty
            ? Set<UUID>()
            : Set(response.delivered).intersection(bootstrappedTargets)
        var skipEntries: [(userID: UUID, deviceID: UUID, reason: GroupSKDMSkipState.Reason)] = []
        for uid in response.skipped_blocked {
            if let devID = deviceByUser[uid] { skipEntries.append((uid, devID, .skippedBlocked)) }
        }
        for uid in response.skipped_stale_device {
            if let devID = deviceByUser[uid] { skipEntries.append((uid, devID, .staleDevice)) }
        }
        let finalSkips = skipEntries
        try await runVaultWork { worker, isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try worker.senderKeys.recordDistributed(
                groupID: groupID, delivered: deliveredPairs,
                epoch: epoch, bootstrappedPeers: deliveredBootstraps)
            try worker.senderKeys.recordSkipBackoff(groupID: groupID, entries: finalSkips, nowMs: nowMs)
        }
    }

    private func claimMissingSessions(
        groupID: UUID,
        needSession: [GroupMember],
        deviceByUser: [UUID: UUID],
        largeGroupAutoAccept: Bool,
        nowMs: Int64
    ) async throws {
        for chunkStart in stride(from: 0, to: needSession.count, by: GroupsAPI.maxGroupKeyClaimBatch) {
            try Task.checkCancellation()
            let chunkEnd = min(chunkStart + GroupsAPI.maxGroupKeyClaimBatch, needSession.count)
            let chunk = Array(needSession[chunkStart..<chunkEnd])
            let claims = chunk.map { (userID: $0.user_id, requestID: UUID()) }
            do {
                let claimed = try await api.claimGroupKeys(groupID: groupID, claims: claims)
                let outcome = try await runVaultWork { worker, isCurrent in
                    guard isCurrent() else { throw CancellationError() }
                    return worker.establishClaimedBundles(
                        groupID: groupID,
                        claimed: claimed,
                        deviceByUser: deviceByUser,
                        largeGroupAutoAccept: largeGroupAutoAccept,
                        nowMs: nowMs)
                }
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
                try? await runVaultWork { worker, isCurrent in
                    guard isCurrent() else { throw CancellationError() }
                    try? worker.senderKeys.recordSkipBackoff(groupID: groupID, entries: entries, nowMs: nowMs)
                }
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

        let encrypted = try await runVaultWork { worker, _ in
            try worker.encodeAndEncryptBroadcast(message: message, roster: roster, nowMs: now)
        }

        let attachmentBlobIDs: [UUID] = (message.attachments ?? [])
            .flatMap(\.blobIDs)
            .compactMap(UUID.init(uuidString:))
        let baseSilent =
            message.silent == true || message.collabObj?.op == .patch || message.features?.reaction != nil
        let wirePlan = await planBroadcastEtiquette(
            message: message, roster: roster, baseSilent: baseSilent)
        let memberWakes = Dictionary(
            uniqueKeysWithValues: wirePlan.memberWakeBucketsMs.compactMap { k, v in
                UUID(uuidString: k).map { ($0, v) }
            }
        )
        let memberModes = Dictionary(
            uniqueKeysWithValues: wirePlan.memberDeliveryModes.compactMap { k, v in
                UUID(uuidString: k).map { ($0, v) }
            }
        )
        let memberHolds = Dictionary(
            uniqueKeysWithValues: wirePlan.memberBurstHoldSeconds.compactMap { k, v in
                UUID(uuidString: k).map { ($0, v) }
            }
        )
        let request = GroupBroadcastRequest(
            messageID: message.id,
            expectedEpoch: roster.epoch,
            kind: "message",
            cipherType: encrypted.cipherType,
            ciphertext: encrypted.ciphertext,
            attachmentIDs: attachmentBlobIDs,
            mentionUserIDs: mentionList,
            silent: wirePlan.silent,
            wakeBucketAtMs: wirePlan.wakeBucketAtMs,
            createdAtMs: message.createdAt,
            deliveryMode: wirePlan.deliveryMode,
            burstHoldSeconds: wirePlan.burstHoldSeconds,
            memberWakeBucketsMs: memberWakes,
            memberDeliveryModes: memberModes,
            memberBurstHoldSeconds: memberHolds)
        let receipt = try await api.sendBroadcast(groupID: roster.id, request)
        guard receipt.admitted, receipt.message_id == message.id, receipt.group_id == roster.id else {
            throw GroupsFailure.invalidResponse
        }
        try await runVaultWork { worker, isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try worker.commitAcceptedBroadcast(
                message: message, rosterID: roster.id, seq: receipt.seq, joinedSeq: roster.joined_seq)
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
        newJoiners: Set<UUID> = [],
        outboxRecord: PendingV2ControlOutboxRecord? = nil
    ) async throws -> GroupBroadcastReceipt {
        guard roster.isV2 else { throw GroupsFailure.invalidResponse }
        let bootstrapZlib = try await runVaultWork { worker, _ in
            try worker.prepareCompactControlBootstrap(control: control, roster: roster, newJoiners: newJoiners)
        }
        _ = try await ensureSenderKeyDistributed(
            for: roster, bootstrapPacketZlib: bootstrapZlib, bootstrapTargets: newJoiners)

        let canonicalBytes = Data(control.toCanonicalJSON().utf8)
        let now = nowMs
        let controlMessageID = outboxRecord?.id ?? UUID()
        let encrypted = try await runVaultWork { worker, _ in
            try worker.encryptOrReplayCompactControlBroadcast(
                messageID: controlMessageID, canonicalBytes: canonicalBytes, roster: roster, nowMs: now)
        }

        let receipt = try await api.sendBroadcast(
            groupID: roster.id,
            GroupBroadcastRequest(
                messageID: controlMessageID, expectedEpoch: roster.epoch, kind: "control",
                cipherType: encrypted.cipherType, ciphertext: encrypted.ciphertext,
                silent: true, createdAtMs: now))
        try await runVaultWork { worker, isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try worker.commitCompactControlBroadcast(
                control: control, roster: roster, seq: receipt.seq, joinedSeq: roster.joined_seq,
                outboxRecord: outboxRecord, controlMessageID: controlMessageID)
        }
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
        var currentCursor = try await runVaultWork { worker, _ in
            try worker.cursor(for: group.id)
        }
        var afterSeq = max(currentCursor.last_seq, group.joined_seq ?? 0)
        var receivedMessages: [GroupMessage] = []
        var receivedMessageIDs = Set<UUID>()
        var appliedControls = 0
        var missingSenders = Set<UUID>()
        var highestSeq = afterSeq
        var maxPageEpoch = group.epoch
        let blocked = blockedPeersProvider()

        for _ in 0..<25 {
            try Task.checkCancellation()
            let page = try await api.fetchBroadcasts(groupID: group.id, afterSeq: afterSeq, limit: 100)
            for item in page.messages {
                maxPageEpoch = max(maxPageEpoch, item.epoch)
            }
            let now = nowMs
            let pageOutcome = try await runVaultWork { worker, isCurrent in
                guard isCurrent() else { throw CancellationError() }
                return try worker.processBroadcastPage(
                    items: page.messages, group: group, blockedSnapshot: blocked, nowMs: now)
            }
            highestSeq = max(highestSeq, pageOutcome.highestSeq)
            for msg in pageOutcome.receivedMessages where receivedMessageIDs.insert(msg.id).inserted {
                receivedMessages.append(msg)
            }
            appliedControls += pageOutcome.appliedControls
            missingSenders.formUnion(pageOutcome.missingSenders)
            afterSeq = highestSeq
            if !page.has_more || page.messages.isEmpty { break }
        }

        var activeGroup = group
        if maxPageEpoch > group.epoch, let refreshed = try? await syncRosterDelta(cached: group) {
            onRosterRefreshed?(refreshed)
            activeGroup = refreshed
        }

        // Also replay any previously quarantined broadcasts whose Sender Key or bootstrap state
        // arrived out-of-order or during cold start (even when `page.messages` is empty).
        let replayNow = nowMs
        let replayGroup = activeGroup
        let pendingReplay = try await runVaultWork { worker, isCurrent in
            guard isCurrent() else { throw CancellationError() }
            return try worker.replayPendingQuarantined(
                group: replayGroup, blockedSnapshot: blocked, nowMs: replayNow)
        }
        for msg in pendingReplay.messages where receivedMessageIDs.insert(msg.id).inserted {
            receivedMessages.append(msg)
        }
        appliedControls += pendingReplay.appliedControls

        let pruneNow = nowMs
        let groupID = group.id
        let observedHighSeq = highestSeq
        let earliestGap = try await runVaultWork { worker, isCurrent in
            guard isCurrent() else { throw CancellationError() }
            _ = try? worker.senderKeys.pruneExpiredOrBlockedControlQuarantine(
                groupID: groupID, blockedPeers: blocked, nowMs: pruneNow)
            _ = try? worker.senderKeys.pruneExpiredOrBlockedMessageQuarantine(
                groupID: groupID, blockedPeers: blocked, nowMs: pruneNow)
            return try worker.senderKeys.minUnresolvedBroadcastSeq(
                groupID: groupID, nowMs: pruneNow, blockedPeers: blocked,
                highestObservedSeq: observedHighSeq)
        }
        let safeSeq: Int
        if let earliestGap {
            // Never advance or ACK the server cursor past an unresolved control or bounded message gap.
            safeSeq = min(highestSeq, max(currentCursor.last_seq, earliestGap - 1))
        } else {
            safeSeq = highestSeq
        }

        currentCursor.last_acked_seq = try await advanceAndAckBroadcastCursor(
            groupID: group.id, safeSeq: safeSeq, currentCursor: currentCursor)

        if !missingSenders.isEmpty {
            let requestNow = nowMs
            let ordered = filterUnthrottledSenders(
                Array(missingSenders).sorted { $0.uuidString < $1.uuidString },
                groupID: group.id, now: requestNow, force: false, epoch: activeGroup.epoch)
            for start in stride(from: 0, to: ordered.count, by: GroupsAPI.maxSKDMRequestSenders) {
                let end = min(start + GroupsAPI.maxSKDMRequestSenders, ordered.count)
                let batch = Array(ordered[start..<end])
                recordSenderRequests(batch, groupID: group.id, now: requestNow, epoch: activeGroup.epoch)
                _ = try? await api.requestSKDM(groupID: group.id, senderUserIDs: batch)
            }
        }

        for msg in receivedMessages where !msg.isNonTimelineEvent {
            onCommitted(msg)
        }
        await scheduleHeldGroupAlertsIfNeeded(groupID: group.id, received: receivedMessages, now: nowMs)
        return GroupBroadcastSyncResult(
            receivedMessages: receivedMessages,
            appliedControls: appliedControls,
            quarantinedCount: missingSenders.count,
            ackedSeq: max(currentCursor.last_acked_seq, safeSeq))
    }

    private func planBroadcastEtiquette(
        message: GroupMessage,
        roster: GroupSnapshot,
        baseSilent: Bool
    ) async -> GroupBroadcastEtiquetteWirePlan {
        guard let etiquette = message.etiquette else {
            return GroupEtiquettePlanner.planBroadcast(
                etiquette: nil,
                createdAtMs: message.createdAt,
                senderTz: TimeZone.current.identifier,
                transportSilent: baseSilent
            )
        }
        let blocked = blockedPeersProvider()
        let selfAccount = account
        let memberList = Array(
            roster.members.filter { $0.user_id != selfAccount && !blocked.contains($0.user_id) }
                .prefix(GroupEtiquettePlanner.maxMemberOverrides)
        )
        let fallbackTz = TimeZone.current.identifier
        let gathered: (senderTz: String, members: [GroupBroadcastMemberEtiquetteInput]) =
            (try? await runVaultWork { worker, _ in
                let vault = worker.store.vault
                let decoder = JSONDecoder()
                return try vault.readTransaction {
                    let localTz: String =
                        (try? vault.get("routine-local", "current"))
                        .flatMap { try? decoder.decode(LocalRoutineSchedule.self, from: $0).tz }
                        ?? fallbackTz
                    var inputs: [GroupBroadcastMemberEtiquetteInput] = []
                    inputs.reserveCapacity(memberList.count)
                    for member in memberList {
                        let peerKey = member.user_id.uuidString.lowercased()
                        if (try? vault.get("blocked", peerKey)) != nil { continue }
                        let hint: PeerRoutineHint? =
                            (try? vault.get("peer-routine-hint", peerKey))
                            .flatMap { try? decoder.decode(PeerRoutineHint.self, from: $0).validated() }
                            .flatMap { $0.enabled ? $0 : nil }
                        let tz: String? =
                            hint?.tz
                            ?? (try? vault.get("peer-timezone-hint", peerKey))
                            .flatMap { try? decoder.decode(PeerTimezoneHint.self, from: $0) }
                            .flatMap(\.tz)
                        inputs.append(
                            GroupBroadcastMemberEtiquetteInput(
                                memberId: peerKey,
                                tz: tz,
                                routineHint: hint
                            )
                        )
                    }
                    return (localTz, inputs)
                }
            }) ?? (fallbackTz, [])
        return GroupEtiquettePlanner.planBroadcast(
            etiquette: etiquette,
            createdAtMs: message.createdAt,
            senderTz: gathered.senderTz,
            members: gathered.members,
            transportSilent: baseSilent
        )
    }

    private func scheduleHeldGroupAlertsIfNeeded(
        groupID: UUID, received: [GroupMessage], now: Int64
    ) async {
        guard received.contains(where: { $0.heldUntilMs.map { $0 > now } == true }) else { return }
        let convKey = EtiquetteHoldStore.groupConversationKey(groupID)
        let metaAndMuted: (EtiquetteHoldStore.ConversationMeta, Bool)? = try? await runVaultWork { worker, _ in
            try worker.store.vault.readTransaction {
                guard let meta = try EtiquetteHoldStore.metaInTransaction(worker.store.vault, conversationKey: convKey)
                else { return nil }
                let muted = try EtiquetteHoldStore.isGroupMutedInTransaction(worker.store.vault, groupID: groupID)
                return (meta, muted)
            }
        }
        guard let (meta, isMuted) = metaAndMuted, !isMuted else { return }
        let convID = DeferredAlertScheduler.conversationIdentifier(scope: "group", targetID: groupID)
        _ = await DeferredAlertScheduler.scheduleRelease(
            account: account, conversationID: convID, scope: "group", targetID: groupID,
            releaseAtMs: meta.earliestReleaseAtMs, heldCount: meta.heldCount)
    }

    private func advanceAndAckBroadcastCursor(
        groupID: UUID, safeSeq: Int, currentCursor: GroupBroadcastCursor
    ) async throws -> Int {
        guard safeSeq > currentCursor.last_seq || safeSeq > currentCursor.last_acked_seq else {
            return currentCursor.last_acked_seq
        }
        if safeSeq > currentCursor.last_seq {
            try await runVaultWork { worker, isCurrent in
                guard isCurrent() else { throw CancellationError() }
                try worker.advanceCursor(groupID: groupID, lastSeq: safeSeq)
            }
        }
        do {
            let ack = try await api.ackBroadcast(groupID: groupID, seq: safeSeq)
            try await runVaultWork { worker, isCurrent in
                guard isCurrent() else { throw CancellationError() }
                try worker.advanceCursor(groupID: groupID, lastSeq: safeSeq, ackedSeq: ack.last_acked_seq)
            }
            return max(currentCursor.last_acked_seq, ack.last_acked_seq)
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            return currentCursor.last_acked_seq
        }
    }

    // MARK: - Incoming SKDM & Quarantine Replay

    /// Processes a pairwise `group_kind == "skdm"` envelope from `/v1/messages/pending`, applies any
    /// initial admin-authenticated `BootstrapRosterPacket` (unconditionally ignoring `bootstrap_roster_zlib`
    /// once local approved membership exists), and replays quarantined broadcasts after re-validating
    /// membership and block state.
    /// Synchronous SKDM handler retained for direct test harnesses; production async paths
    /// must call `receiveIncomingSKDMAsync` or `receiveIncomingSKDMRefreshing`.
    @discardableResult
    func receiveIncomingSKDM(_ item: GroupIncoming, group: GroupSnapshot?) throws -> [GroupMessage] {
        let snapshot = clockSnapshot()
        let outcome = try worker.receiveIncomingSKDMOutcome(
            item, group: group, blockedSnapshot: blockedPeersProvider(),
            nowMs: snapshot.nowMs, certNowMs: snapshot.certNowMs)
        let isBootstrapped = (try? membership.current(item.group_id)) != nil
        if isBootstrapped {
            bootstrapPendingGroupIDs.remove(item.group_id)
            lastBootstrapRequestAtMs.removeValue(forKey: item.group_id)
            lastBootstrapRequestEpoch.removeValue(forKey: item.group_id)
            if outcome.senderThrottleShouldClear {
                // Only clear the per-sender throttle when bootstrapped AND the SKDM actually
                // advanced keyGeneration, replaced sender device, completed bootstrap, or recovered messages.
                lastSenderRequestAtMs[item.group_id]?.removeValue(forKey: item.sender_id)
                lastSenderRequestEpoch[item.group_id]?.removeValue(forKey: item.sender_id)
            }
        } else if outcome.bootstrapRejectedStale {
            resetBootstrapThrottle(groupID: item.group_id)
        }
        for msg in outcome.messages where !msg.isNonTimelineEvent {
            onCommitted(msg)
        }
        return outcome.messages
    }

    /// Pre-refreshes a full group snapshot when `group` is missing, compact, or older than `item.group_epoch`
    /// (and retries once if `bootstrapFromPacketInTransaction` hits `.noPermission` against a stale snapshot)
    /// so valid pairwise SKDMs are not rolled back alongside bootstrap validation.
    @discardableResult
    func receiveIncomingSKDMRefreshing(_ item: GroupIncoming, group: GroupSnapshot?) async throws -> [GroupMessage] {
        var activeGroup = group
        var didAttemptRefresh = false
        let needsPreRefresh =
            activeGroup == nil || activeGroup!.isCompactSummary || activeGroup!.epoch < item.group_epoch
        if needsPreRefresh {
            let now = nowMs
            if !isDetailRefreshThrottled(groupID: item.group_id, now: now) {
                didAttemptRefresh = true
                if let refreshed = try await fetchFullSnapshotForSKDM(
                    item.group_id, cached: activeGroup, recordThrottle: true)
                {
                    activeGroup = refreshed
                }
            }
        }
        do {
            return try await receiveIncomingSKDMAsync(item, group: activeGroup)
        } catch GroupsFailure.noPermission {
            guard !didAttemptRefresh else { throw GroupsFailure.noPermission }
            let now = nowMs
            guard !isDetailRefreshThrottled(groupID: item.group_id, now: now),
                let refreshed = try await fetchFullSnapshotForSKDM(
                    item.group_id, cached: activeGroup, recordThrottle: true),
                activeGroup == nil
                    || activeGroup!.isCompactSummary
                    || refreshed.epoch > activeGroup!.epoch
                    || refreshed.members != activeGroup!.members
            else {
                throw GroupsFailure.noPermission
            }
            return try await receiveIncomingSKDMAsync(item, group: refreshed)
        }
    }

    private func isDetailRefreshThrottled(groupID: UUID, now: Int64) -> Bool {
        guard let last = lastDetailRefreshAttemptAtMs[groupID] else { return false }
        return now >= last && now - last < Self.detailRefreshThrottleMs
    }

    func fetchFullSnapshotForSKDM(
        _ groupID: UUID, cached: GroupSnapshot?, recordThrottle: Bool = false
    ) async throws -> GroupSnapshot? {
        if recordThrottle {
            lastDetailRefreshAttemptAtMs[groupID] = nowMs
        }
        let fetched: GroupSnapshot
        do {
            fetched = try await api.detail(groupID)
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            return nil
        }
        try Task.checkCancellation()
        guard !fetched.isCompactSummary else { return nil }
        let rotationBaseline: GroupSnapshot?
        if let cached {
            rotationBaseline = cached
        } else if (try? membership.current(fetched.id)) != nil {
            rotationBaseline = GroupSnapshot(
                id: fetched.id, title: fetched.title, epoch: fetched.epoch, state: fetched.state,
                members: [], invitations: [], protocol_version: fetched.protocol_version,
                member_count: fetched.effectiveMemberCount, max_members: fetched.max_members)
        } else {
            rotationBaseline = nil
        }
        if let rotationBaseline {
            try? await runVaultWork { worker, isCurrent in
                guard isCurrent() else { throw CancellationError() }
                try worker.detectDeparturesAndMarkRotation(cached: rotationBaseline, fresh: fetched)
            }
        }
        onRosterRefreshed?(fetched)
        return fetched
    }

    /// Synchronous quarantine replay retained for direct test harnesses; production async paths
    /// must call `replayQuarantinedAsync`.
    @discardableResult
    func replayQuarantined(group: GroupSnapshot, senderID: UUID? = nil) throws -> [GroupMessage] {
        let recovered = try worker.replayQuarantined(
            group: group, senderID: senderID, blockedSnapshot: blockedPeersProvider(), nowMs: nowMs)
        for msg in recovered where !msg.isNonTimelineEvent {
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
            updated.etiquette_mode = meta.etiquette_mode
            updated.burst_hold_seconds = meta.burst_hold_seconds
            return updated
        case .full(let fresh):
            try await runVaultWork { worker, isCurrent in
                guard isCurrent() else { throw CancellationError() }
                try worker.detectDeparturesAndMarkRotation(cached: cached, fresh: fresh)
            }
            return fresh
        }
    }

    func respondToSKDMRequest(
        group: GroupSnapshot, requesterID: UUID, requesterDeviceID: UUID
    ) async throws {
        guard requesterID != account, group.isV2 else { return }
        try await runVaultWork { worker, isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try worker.senderKeys.invalidatePeerDevice(groupID: group.id, userID: requesterID)
        }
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
            ? try await runVaultWork { worker, _ in
                try worker.buildBootstrapPacketZlib(for: finalGroup)
            }
            : nil
        _ = try await ensureSenderKeyDistributed(
            for: finalGroup,
            targetSubset: [requesterID],
            bootstrapPacketZlib: bootstrap,
            bootstrapTargets: includeBootstrap ? [requesterID] : [],
            bypassBackoff: true)
    }

    // MARK: - Self-Healing Bootstrap, Quarantine Re-Request & Durable Request Polling

    func isBootstrapPending(groupID: UUID) -> Bool {
        bootstrapPendingGroupIDs.contains(groupID)
    }

    func markBootstrapResolved(groupID: UUID) {
        bootstrapPendingGroupIDs.remove(groupID)
    }

    func clearBootstrapState(groupID: UUID) {
        bootstrapPendingGroupIDs.remove(groupID)
        lastBootstrapRequestAtMs.removeValue(forKey: groupID)
        lastBootstrapRequestEpoch.removeValue(forKey: groupID)
        lastSenderRequestAtMs.removeValue(forKey: groupID)
        lastSenderRequestEpoch.removeValue(forKey: groupID)
        lastDetailRefreshAttemptAtMs.removeValue(forKey: groupID)
    }

    func clearAllBootstrapState() {
        bootstrapPendingGroupIDs.removeAll()
        lastBootstrapRequestAtMs.removeAll()
        lastBootstrapRequestEpoch.removeAll()
        lastSenderRequestAtMs.removeAll()
        lastSenderRequestEpoch.removeAll()
        lastDetailRefreshAttemptAtMs.removeAll()
    }

    func close() {
        closed = true
        closedState.withLock { $0 = true }
        if ownsVaultWork {
            vaultWork.invalidate()
        }
        clearAllBootstrapState()
    }

    private func filterUnthrottledSenders(
        _ senders: [UUID], groupID: UUID, now: Int64, force: Bool, epoch: Int? = nil
    ) -> [UUID] {
        guard !force, let perSender = lastSenderRequestAtMs[groupID] else { return senders }
        let perSenderEpoch = lastSenderRequestEpoch[groupID]
        return senders.filter { uid in
            if let epoch, epoch > (perSenderEpoch?[uid] ?? 0) {
                return true
            }
            guard let last = perSender[uid] else { return true }
            return now < last || now - last >= Self.bootstrapRequestThrottleMs
        }
    }

    private func recordSenderRequests(_ senders: [UUID], groupID: UUID, now: Int64, epoch: Int? = nil) {
        for uid in senders {
            lastSenderRequestAtMs[groupID, default: [:]][uid] = now
            if let epoch, epoch > 0 {
                lastSenderRequestEpoch[groupID, default: [:]][uid] = epoch
            }
        }
    }

    @discardableResult
    func requestBootstrapIfNeeded(for group: GroupSnapshot, force: Bool = false) async -> Bool {
        guard group.isV2 else { return false }
        let state = try? store.vault.readTransaction {
            let unbootstrapped = try membership.currentInTransaction(group.id) == nil
            let conflict = try store.vault.get("group-membership-conflict", group.id.uuidString.lowercased()) != nil
            return (unbootstrapped, conflict)
        }
        guard let state, state.0, !state.1 else {
            bootstrapPendingGroupIDs.remove(group.id)
            return false
        }
        let now = nowMs
        let epochAdvanced = group.epoch > (lastBootstrapRequestEpoch[group.id] ?? 0)
        if !force, !epochAdvanced, let last = lastBootstrapRequestAtMs[group.id],
            now >= last, now - last < Self.bootstrapRequestThrottleMs
        {
            return false
        }
        let blocked = blockedPeersProvider()
        let candidates = group.members
            .filter {
                ($0.role == .owner || $0.role == .admin) && $0.user_id != account && !blocked.contains($0.user_id)
            }
            .sorted { lhs, rhs in
                if lhs.role != rhs.role { return lhs.role == .owner }
                return lhs.user_id.uuidString < rhs.user_id.uuidString
            }
            .map(\.user_id)
        let admins = filterUnthrottledSenders(
            candidates, groupID: group.id, now: now, force: force, epoch: group.epoch)
        guard !admins.isEmpty else { return false }
        lastBootstrapRequestAtMs[group.id] = now
        if group.epoch > 0 {
            lastBootstrapRequestEpoch[group.id] = group.epoch
        }
        var sentAny = false
        for start in stride(from: 0, to: admins.count, by: GroupsAPI.maxSKDMRequestSenders) {
            guard !Task.isCancelled else { break }
            let end = min(start + GroupsAPI.maxSKDMRequestSenders, admins.count)
            let batch = Array(admins[start..<end])
            recordSenderRequests(batch, groupID: group.id, now: now, epoch: group.epoch)
            if (try? await api.requestSKDM(groupID: group.id, senderUserIDs: batch)) != nil {
                sentAny = true
            }
        }
        if sentAny {
            bootstrapPendingGroupIDs.insert(group.id)
        }
        return sentAny
    }

    @discardableResult
    func reRequestQuarantinedSenders(
        for group: GroupSnapshot, force: Bool = false, excluding: Set<UUID> = []
    ) async -> Bool {
        guard group.isV2 else { return false }
        let hasConflict =
            (try? store.vault.readTransaction {
                try store.vault.get("group-membership-conflict", group.id.uuidString.lowercased()) != nil
            }) == true
        guard !hasConflict else { return false }
        let now = nowMs
        guard let senders = try? senderKeys.quarantinedSenders(groupID: group.id, nowMs: now), !senders.isEmpty else {
            return false
        }
        let blocked = blockedPeersProvider()
        let candidates = senders.subtracting(blocked).subtracting([account]).subtracting(excluding)
            .sorted { $0.uuidString < $1.uuidString }
        let ordered = filterUnthrottledSenders(
            candidates, groupID: group.id, now: now, force: force, epoch: group.epoch)
        guard !ordered.isEmpty else { return false }
        var sentAny = false
        for start in stride(from: 0, to: ordered.count, by: GroupsAPI.maxSKDMRequestSenders) {
            guard !Task.isCancelled else { break }
            let end = min(start + GroupsAPI.maxSKDMRequestSenders, ordered.count)
            let batch = Array(ordered[start..<end])
            recordSenderRequests(batch, groupID: group.id, now: now, epoch: group.epoch)
            if (try? await api.requestSKDM(groupID: group.id, senderUserIDs: batch)) != nil {
                sentAny = true
            }
        }
        return sentAny
    }

    @discardableResult
    func pollSKDMRequests(groups: [GroupSnapshot]) async -> Bool {
        let response: GroupSKDMRequestsListResponse
        do {
            response = try await api.fetchSKDMRequests()
        } catch let failure as ServiceFailure where failure.status == 404 {
            return true
        } catch {
            return false
        }
        let blocked = blockedPeersProvider()
        var groupByID = Dictionary(
            groups.filter(\.isV2).map { ($0.id, $0) },
            uniquingKeysWith: { _, latest in latest })
        var seen = Set<String>()
        for item in response.requests where item.requester_id != account && !blocked.contains(item.requester_id) {
            guard !Task.isCancelled else { return false }
            let dedupKey = "\(item.group_id)/\(item.requester_id)/\(item.requester_device_id)"
            guard seen.insert(dedupKey).inserted else { continue }
            guard var group = groupByID[item.group_id] else { continue }
            if group.isCompactSummary {
                do {
                    guard let fetched = try await fetchFullSnapshotForSKDM(item.group_id, cached: group) else {
                        continue
                    }
                    group = fetched
                    groupByID[item.group_id] = fetched
                } catch is CancellationError {
                    return false
                } catch {
                    continue
                }
            }
            guard group.members.contains(where: { $0.user_id == item.requester_id }) else { continue }
            try? await respondToSKDMRequest(
                group: group, requesterID: item.requester_id, requesterDeviceID: item.requester_device_id)
        }
        return !Task.isCancelled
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
