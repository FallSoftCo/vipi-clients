import Foundation
import LibSignalClient
import SQLite3
import VipiCore

/// Pure `Sendable` outcomes returned from `ChatSession.vaultWork` so `synchronize()`
/// performs zero Signal/PQXDH/AES-GCM/SQLite work on `@MainActor`.
enum DirectIncomingSyncResult: Sendable {
    case processed(
        sender: UUID,
        inserted: Bool,
        notificationArrival: Bool,
        isReceipt: Bool,
        droppedBlocked: Bool,
        text: String?,
        attachments: [AttachmentManifest] = [],
        isSilentControl: Bool,
        callSignal: CallSignalPayload?,
        isPendingRequest: Bool,
        isTrustedPeer: Bool,
        heldReleaseAtMs: Int64?,
        heldCount: Int,
        isEtiquetteSilent: Bool,
        isMuted: Bool
    )
    case retiredDevice
    case duplicatedMessage
    case identityChanged(senderID: UUID?)
    case decryptFailed(senderID: UUID?)
}

struct GroupIncomingRouteCheck: Sendable {
    let changedRoute: Bool
    let largeGroupUnverifiedAutoAccept: Bool
}

struct SyncOutboxEnvelopeSnapshot: Sendable {
    let id: UUID
    let recipient: UUID
    let createdAt: Int64
    let state: String
    let attachments: [AttachmentManifest]
    let hasReaction: Bool
    let callUUID: UUID?
}

struct SyncDraftSnapshot: Sendable {
    let id: UUID
    let recipient: UUID
    let text: String
    let createdAt: Int64
    let attachments: [AttachmentManifest]
    let features: ChatFeatures?
    let silent: Bool
    let etiquette: EtiquettePayload?
    let collabObj: VipiCollabPayload?
    let callMe: CallMePayload?
    let paymentRequest: PaymentRequestPayload?
    let callSignal: CallSignalPayload?
}

struct EncodedRoutedSend: Sendable {
    let body: Data
}

extension ChatSession {
    func runSyncVaultWork<T: Sendable>(
        _ operation: @escaping @Sendable (@escaping @Sendable () -> Bool) throws -> T
    ) async throws -> T {
        guard !closed else { throw CancellationError() }
        let runner = vaultWork
        let generation = runner.currentGeneration
        return try await runner.run(expectedGeneration: generation) {
            let isCurrent: @Sendable () -> Bool = {
                !Task.isCancelled && !runner.isClosed && runner.currentGeneration == generation
            }
            guard isCurrent() else { throw CancellationError() }
            return try operation(isCurrent)
        }
    }

    func recordIdentityChangeAsync(_ peer: UUID) async throws {
        guard let vault, !closed else { return }
        let peerKey = peer.uuidString.lowercased()
        try await runSyncVaultWork { isCurrent in
            try vault.transaction {
                guard isCurrent() else { throw CancellationError() }
                try vault.put("identity-change", peerKey, Data([1]))
                try EtiquetteHoldStore.clearConversationInTransaction(
                    vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
            }
        }
        guard !closed, self.vault === vault else { return }
        changedIdentities.insert(peer)
        invalidatePeerTrustDerivedCaches(peer)
        voiceCalls?.terminateCallIfPeer(peer, reason: .failed)
        DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
    }

    func buildKeyPublicationIfNeeded(
        core: MessagingCore,
        vault: MessageVault,
        remaining: Int,
        missingLastResort: Bool,
        nowMs: Int64
    ) async throws -> KeyPublication? {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            let hasPending = try vault.readTransaction { try vault.get("key-directory", "pending") != nil }
            let spkStale = try coreBox.value.keys.needsSignedPreKeyRotation(now: nowMs)
            guard hasPending || remaining < SignalKeys.replenishmentThreshold || spkStale || missingLastResort else {
                return nil
            }
            guard isCurrent() else { throw CancellationError() }
            let count = remaining < SignalKeys.replenishmentThreshold ? SignalKeys.defaultReplenishmentBatch : 0
            return try coreBox.value.keys.publication(
                now: nowMs, count: count, forceLastResortKem: missingLastResort)
        }
    }

    func markKeysPublishedAsync(core: MessagingCore, revision: UInt32) async throws {
        let coreBox = VaultWorkBox(core)
        try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try coreBox.value.keys.published(revision: revision)
        }
    }

    func shouldCheckKeyInventoryAsync(core: MessagingCore, vault: MessageVault, nowMs: Int64) async -> Bool {
        let coreBox = VaultWorkBox(core)
        let needsCheck = try? await runSyncVaultWork { _ in
            let hasPending = try vault.readTransaction { try vault.get("key-directory", "pending") != nil }
            let spkStale = try coreBox.value.keys.needsSignedPreKeyRotation(now: nowMs)
            return hasPending || spkStale
        }
        return needsCheck == true
    }

    func hasCachedSenderCertificateAsync(core: MessagingCore, certNowMs: Int64) async throws -> Bool {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { _ in
            try coreBox.value.keys.cachedSenderCertificate(now: certNowMs) != nil
        }
    }

    func saveSenderCertificateAsync(
        core: MessagingCore, data: Data, expiresMs: UInt64, serverNowMs: Int64?
    ) async throws {
        let coreBox = VaultWorkBox(core)
        try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try coreBox.value.keys.saveSenderCertificate(data, expiresMs: expiresMs, serverNowMs: serverNowMs)
        }
    }

    func preparePendingClaimAsync(core: MessagingCore, vault: MessageVault, peer: UUID) async throws -> UUID? {
        let coreBox = VaultWorkBox(core)
        let key = peer.uuidString.lowercased()
        return try await runSyncVaultWork { isCurrent in
            if try coreBox.value.hasSession(peer: peer) { return nil }
            return try vault.transaction {
                guard isCurrent() else { throw CancellationError() }
                if let data = try vault.get("pending-claim", key),
                    let value = UUID(uuidString: String(decoding: data, as: UTF8.self))
                {
                    return value
                }
                let value = UUID()
                try vault.put("pending-claim", key, Data(value.uuidString.lowercased().utf8))
                return value
            }
        }
    }

    func establishSessionAsync(
        core: MessagingCore, vault: MessageVault, peer: UUID, requestID: UUID, response: ClaimedKeys
    ) async throws {
        let coreBox = VaultWorkBox(core)
        let key = peer.uuidString.lowercased()
        try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            _ = try coreBox.value.keys.establish(peer: peer, requestID: requestID, response: response)
            try vault.transaction {
                guard isCurrent() else { throw CancellationError() }
                try vault.remove("pending-claim", key)
            }
        }
    }

    func removePendingClaimAsync(vault: MessageVault, peer: UUID) async throws {
        let key = peer.uuidString.lowercased()
        try await runSyncVaultWork { isCurrent in
            try vault.transaction {
                guard isCurrent() else { throw CancellationError() }
                try vault.remove("pending-claim", key)
            }
        }
    }

    func checkGroupIncomingRouteAsync(
        vault: MessageVault,
        senderID: UUID,
        senderDeviceID: UUID,
        isLargeGroupSKDM: Bool
    ) async throws -> GroupIncomingRouteCheck {
        let senderKey = senderID.uuidString.lowercased()
        let deviceBytes = Data(senderDeviceID.uuidString.lowercased().utf8)
        return try await runSyncVaultWork { _ in
            try vault.readTransaction {
                let savedDevice = try vault.get("peer-device", senderKey)
                let changed =
                    try vault.get("identity", senderKey + "/1") != nil
                    && savedDevice != nil
                    && savedDevice != deviceBytes
                let autoAccept =
                    isLargeGroupSKDM
                    && (try? SignalKeys.canAutoAcceptLargeGroupIdentityChangeInTransaction(vault, peer: senderID))
                        == true
                return GroupIncomingRouteCheck(changedRoute: changed, largeGroupUnverifiedAutoAccept: autoAccept)
            }
        }
    }

    func processDirectIncomingAsync(
        _ item: RoutedMessage.Received,
        core: MessagingCore,
        vault: MessageVault?,
        account: UUID,
        nowMs: Int64,
        certNowMs: Int64,
        isGuestAccount: Bool = false,
        blockedSnapshot: Set<UUID>,
        acceptedSnapshot: Set<UUID>
    ) async throws -> DirectIncomingSyncResult {
        let coreBox = VaultWorkBox(core)
        let itemBox = VaultWorkBox(item)
        return try await runSyncVaultWork { isCurrent in
            let receivedItem = itemBox.value
            do {
                guard isCurrent() else { throw CancellationError() }
                var inserted = false
                let outcome = try coreBox.value.receiveIncoming(
                    receivedItem, account: account, now: nowMs, certNow: certNowMs,
                    isGuestAccount: isGuestAccount,
                    isBlocked: { blockedSnapshot.contains($0) },
                    onNew: { inserted = true })
                guard isCurrent() else { throw CancellationError() }
                let idKey = receivedItem.id.uuidString.lowercased()
                let notificationArrival: Bool
                if let vault {
                    notificationArrival = try vault.transaction {
                        guard isCurrent() else { throw CancellationError() }
                        guard try vault.get("notification-sync", idKey) != nil else { return false }
                        try vault.remove("notification-sync", idKey)
                        return true
                    }
                } else {
                    notificationArrival = false
                }
                if outcome.isReceipt || outcome.droppedBlocked || outcome.chat == nil {
                    return .processed(
                        sender: outcome.sender, inserted: inserted, notificationArrival: notificationArrival,
                        isReceipt: outcome.isReceipt, droppedBlocked: outcome.droppedBlocked,
                        text: nil, isSilentControl: true, callSignal: nil,
                        isPendingRequest: false, isTrustedPeer: false,
                        heldReleaseAtMs: nil, heldCount: 0, isEtiquetteSilent: false, isMuted: false)
                }
                let received = outcome.chat!
                let isSilent = MessageJournal.isSilentControlMessage(
                    features: received.features, collabObj: received.collabObj,
                    callMe: received.callMe, callSignal: received.callSignal,
                    ignoredReactionEvent: received.ignoredReactionEvent == true)
                var isPendingRequest = false
                var isTrustedPeer = acceptedSnapshot.contains(outcome.sender) || outcome.sender == account
                var heldReleaseAtMs: Int64? = nil
                var heldCount = 0
                var isMuted = false
                let isEtiquetteSilent = received.etiquette?.mode == .silent || received.silent == true
                if let vault, !isSilent, inserted || notificationArrival {
                    if !acceptedSnapshot.contains(outcome.sender), !blockedSnapshot.contains(outcome.sender) {
                        isPendingRequest =
                            (try? MessageRequests.isMessageRequest(vault, peer: outcome.sender)) == true
                        isTrustedPeer =
                            !isPendingRequest
                            && (try? MessageRequests.isTrusted(vault, peer: outcome.sender, memoize: true)) == true
                    }
                    let convKey = EtiquetteHoldStore.directConversationKey(outcome.sender)
                    if let meta = try? vault.readTransaction({
                        try EtiquetteHoldStore.metaInTransaction(vault, conversationKey: convKey)
                    }) {
                        heldReleaseAtMs = meta.earliestReleaseAtMs
                        heldCount = meta.heldCount
                        isMuted =
                            (try? vault.readTransaction {
                                try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: outcome.sender).muted
                            }) == true
                    }
                }
                return .processed(
                    sender: outcome.sender, inserted: inserted, notificationArrival: notificationArrival,
                    isReceipt: false, droppedBlocked: false, text: received.text,
                    attachments: received.attachments ?? [],
                    isSilentControl: isSilent, callSignal: received.callSignal,
                    isPendingRequest: isPendingRequest, isTrustedPeer: isTrustedPeer,
                    heldReleaseAtMs: heldReleaseAtMs, heldCount: heldCount,
                    isEtiquetteSilent: isEtiquetteSilent, isMuted: isMuted)
            } catch {
                return try Self.mapDirectIncomingError(
                    error, item: receivedItem, core: coreBox.value, vault: vault,
                    nowMs: nowMs, certNowMs: certNowMs, isCurrent: isCurrent)
            }
        }
    }

    nonisolated private static func mapDirectIncomingError(
        _ error: Error,
        item: RoutedMessage.Received,
        core: MessagingCore,
        vault: MessageVault?,
        nowMs: Int64,
        certNowMs: Int64,
        isCurrent: () -> Bool
    ) throws -> DirectIncomingSyncResult {
        if error is CancellationError { throw CancellationError() }
        if case MessageVault.Failure.database(let code) = error, code == SQLITE_MISUSE {
            throw CancellationError()
        }
        if let kind = MessageVault.classify(error), kind == .storageFull || kind == .corrupt || kind == .busy {
            throw error
        }
        if case DurableSignalStore.Failure.retiredDevice = error {
            return .retiredDevice
        }
        if case SignalError.duplicatedMessage = error {
            guard isCurrent() else { throw CancellationError() }
            let idKey = item.id.uuidString.lowercased()
            try? vault?.transaction {
                guard isCurrent() else { throw CancellationError() }
                try vault?.put("receipt", idKey, Data([1]))
            }
            return .duplicatedMessage
        }
        guard isCurrent() else { throw CancellationError() }
        let senderID = core.peekSenderUUID(item, now: nowMs, certNow: certNowMs) ?? item.sender_id
        if case DurableSignalStore.Failure.identityChanged = error {
            return .identityChanged(senderID: senderID)
        }
        return .decryptFailed(senderID: senderID)
    }

    func pendingSealedDeliveryReceiptsAsync(core: MessagingCore) async throws -> [UUID: [UUID]] {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { _ in try coreBox.value.journal.pendingSealedDeliveryReceipts() }
    }

    func removeSealedDeliveryReceiptsAsync(core: MessagingCore, ids: [UUID]) async throws {
        let coreBox = VaultWorkBox(core)
        try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try coreBox.value.journal.removeSealedDeliveryReceipts(ids)
        }
    }

    func canSendSealedReceiptAsync(
        core: MessagingCore, peer: UUID, nowMs: Int64, certNowMs: Int64
    ) async throws -> Bool {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { _ in
            try coreBox.value.canSendSealedReceipt(to: peer, now: nowMs, certNow: certNowMs)
        }
    }

    func cachedOrQueueSealedReceiptAsync(
        core: MessagingCore, ids: [UUID], kind: String, peer: UUID, nowMs: Int64, certNowMs: Int64
    ) async throws -> MessagingCore.CachedSealedReceipt? {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            return try coreBox.value.cachedOrQueueSealedReceipt(
                ids: ids, kind: kind, peer: peer, now: nowMs, certNow: certNowMs)
        }
    }

    func completeSealedReceiptAsync(
        core: MessagingCore, kind: String, peer: UUID, envelopeID: UUID, ids: [UUID]
    ) async throws {
        let coreBox = VaultWorkBox(core)
        try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try coreBox.value.completeSealedReceipt(kind: kind, peer: peer, envelopeID: envelopeID, ids: ids)
        }
    }

    func clearSealedReceiptsAndCacheAsync(
        core: MessagingCore, peer: UUID, deliveryIDs: [UUID]
    ) async throws {
        let coreBox = VaultWorkBox(core)
        try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try coreBox.value.clearSealedReceiptsAndCache(for: peer, deliveryIDs: deliveryIDs)
        }
    }

    func queueSealedReceiptAsync(
        core: MessagingCore, ids: [UUID], kind: String, peer: UUID, nowMs: Int64, certNowMs: Int64
    ) async throws -> EncodedRoutedSend? {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            guard
                let routed = try coreBox.value.queueSealedReceipt(
                    ids: ids, kind: kind, peer: peer, now: nowMs, certNow: certNowMs)
            else { return nil }
            return EncodedRoutedSend(body: try routed.sendData())
        }
    }

    func pendingDraftSnapshotsAsync(core: MessagingCore, nowMs: Int64) async throws -> [SyncDraftSnapshot] {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { _ in
            try coreBox.value.journal.pendingDrafts(now: nowMs).map {
                SyncDraftSnapshot(
                    id: $0.id, recipient: $0.recipient, text: $0.text, createdAt: $0.createdAt,
                    attachments: $0.attachments ?? [], features: $0.features, silent: $0.silent == true,
                    etiquette: $0.etiquette, collabObj: $0.collabObj, callMe: $0.callMe,
                    paymentRequest: $0.paymentRequest, callSignal: $0.callSignal)
            }
        }
    }

    func queueDraftIfStillQueuedAsync(
        _ draft: SyncDraftSnapshot,
        core: MessagingCore,
        vault: MessageVault?,
        senderName: String?,
        nowMs: Int64,
        certNowMs: Int64,
        isGuestAccount: Bool = false
    ) async throws {
        let coreBox = VaultWorkBox(core)
        let key = draft.id.uuidString.lowercased()
        try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            let stillQueued =
                (try? vault?.readTransaction {
                    guard let bytes = try vault?.get("draft", key),
                        let current = try? JSONDecoder().decode(DraftChat.self, from: bytes)
                    else { return false }
                    return current.state == "queued"
                }) == true
            guard stillQueued, isCurrent() else { return }
            _ = try coreBox.value.queue(
                id: draft.id, peer: draft.recipient, text: draft.text, createdAt: draft.createdAt,
                now: nowMs, certNow: certNowMs, attachments: draft.attachments, features: draft.features,
                senderName: senderName, silent: draft.silent, etiquette: draft.etiquette,
                isGuestAccount: isGuestAccount, collabObj: draft.collabObj, callMe: draft.callMe,
                paymentRequest: draft.paymentRequest, callSignal: draft.callSignal)
        }
    }

    func applyDraftStatusAsync(core: MessagingCore, id: UUID, state: String) async {
        let coreBox = VaultWorkBox(core)
        try? await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try coreBox.value.journal.applyDraftStatus(id, state: state)
        }
    }

    func pendingOutboxSnapshotsAsync(core: MessagingCore, nowMs: Int64) async throws -> [SyncOutboxEnvelopeSnapshot] {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { _ in
            try coreBox.value.journal.pending(now: nowMs).compactMap { env in
                guard let saved = try coreBox.value.journal.outgoing(env.id) else { return nil }
                return SyncOutboxEnvelopeSnapshot(
                    id: env.id, recipient: env.recipient, createdAt: env.createdAt, state: saved.state,
                    attachments: saved.attachments ?? [], hasReaction: saved.features?.reaction != nil,
                    callUUID: saved.callSignal?.callUUID)
            }
        }
    }

    /// Loads an already-encrypted outgoing envelope in a read-only transaction without
    /// re-running `saveDraft` or taking `BEGIN IMMEDIATE`. Never re-sends terminal rows
    /// (`delivered`, `failed`, `expired`, `read`, `cancelled`), and fails closed cleanly on
    /// legacy rows missing their pinned `outgoing-route` so sync never wedges.
    func encodedOutgoingRetryAsync(
        _ snapshot: SyncOutboxEnvelopeSnapshot, core: MessagingCore, senderName: String?, nowMs: Int64,
        certNowMs: Int64
    ) async throws -> EncodedRoutedSend? {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            switch try coreBox.value.routedOutgoingLookup(id: snapshot.id) {
            case .ready(let existing):
                return EncodedRoutedSend(body: try existing.sendData())
            case .notDeliverable:
                return nil
            case .missingRoute:
                guard isCurrent() else { throw CancellationError() }
                try? coreBox.value.journal.applyStatus(snapshot.id, state: "failed")
                return nil
            }
        }
    }

    func applyOutgoingStatusAsync(
        core: MessagingCore, id: UUID, state: String, serverAcceptedAtMs: Int64? = nil
    ) async throws {
        let coreBox = VaultWorkBox(core)
        try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try coreBox.value.journal.applyStatus(id, state: state, serverAcceptedAtMs: serverAcceptedAtMs)
        }
    }

    func pendingDirectReceiptsAsync(core: MessagingCore) async throws -> [UUID] {
        let coreBox = VaultWorkBox(core)
        return try await runSyncVaultWork { _ in try coreBox.value.journal.pendingReceipts() }
    }

    func acceptDirectReceiptAsync(core: MessagingCore, id: UUID) async throws {
        let coreBox = VaultWorkBox(core)
        try await runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            try coreBox.value.journal.receiptAccepted(id)
        }
    }

    func pendingGroupReceiptsAsync(groups: GroupsSession) async throws -> [UUID] {
        let cryptoBox = VaultWorkBox(groups.crypto)
        let latch = groups.closedState
        return try await runSyncVaultWork { isCurrent in
            guard isCurrent(), !latch.withLock({ $0 }) else { throw CancellationError() }
            return try cryptoBox.value.receipts()
        }
    }

    func acceptGroupReceiptAsync(groups: GroupsSession, id: UUID) async throws {
        let cryptoBox = VaultWorkBox(groups.crypto)
        let latch = groups.closedState
        try await runSyncVaultWork { isCurrent in
            guard isCurrent(), !latch.withLock({ $0 }) else { throw CancellationError() }
            try cryptoBox.value.receiptAccepted(id)
        }
    }

    func hasDeliverableOutboxItemsAsync() async -> Bool {
        guard let core, let vault, !closed, ready else { return false }
        let blockedSnapshot = blockedPeers
        let changedSnapshot = changedIdentities
        let acceptedSnapshot = acceptedPeers
        let pendingReqSnapshot = pendingRequestPeers
        let selfAccount = profile?.id
        let nowMs = now
        let coreBox = VaultWorkBox(core)
        let vaultBox = VaultWorkBox(vault)
        let hasItems = try? await runSyncVaultWork { _ in
            let deliverableDrafts =
                (try? coreBox.value.journal.pendingDrafts(now: nowMs).contains {
                    !blockedSnapshot.contains($0.recipient) && !changedSnapshot.contains($0.recipient)
                }) == true
            if deliverableDrafts { return true }
            let deliverablePending =
                (try? coreBox.value.journal.pending(now: nowMs).contains {
                    !blockedSnapshot.contains($0.recipient) && !changedSnapshot.contains($0.recipient)
                }) == true
            if deliverablePending { return true }
            let deliverableSealed =
                (try? coreBox.value.journal.pendingSealedDeliveryReceipts().keys.contains { peer in
                    if blockedSnapshot.contains(peer) || changedSnapshot.contains(peer) { return false }
                    if peer == selfAccount || acceptedSnapshot.contains(peer) { return true }
                    if pendingReqSnapshot.contains(peer) { return false }
                    return (try? MessageRequests.isTrusted(vaultBox.value, peer: peer, memoize: false))
                        == true
                }) == true
            return deliverableSealed
        }
        return hasItems == true
    }
}
