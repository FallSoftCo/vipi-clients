import Foundation
import LibSignalClient
import VipiCore
import os

private struct SyncCallBatchKey: Hashable {
    let sender: UUID
    let callID: String
}

private struct SyncTaskOutcome: Sendable {
    let didCompleteNormally: Bool
    let hitFatalStorageError: Bool
}

extension ChatSession {
    nonisolated private static let syncLogger = Logger(subsystem: "co.fallsoft.vipi", category: "sync")
    func replenish() async throws {
        guard let core, let vault else { return }
        let inventory: Inventory = try await request("GET", "/v1/keys", device: core.device)
        let missingLastResort = inventory.has_last_resort_kem == false
        if let publication = try await buildKeyPublicationIfNeeded(
            core: core, vault: vault, remaining: inventory.remaining,
            missingLastResort: missingLastResort, nowMs: now)
        {
            let response: Inventory
            do {
                response = try await request(
                    "PUT", "/v1/keys", body: JSONEncoder().encode(publication), device: core.device)
            } catch let failure as ServiceFailure
                where failure.status == 422 && publication.last_resort_kem != nil
            {
                // Pre-v2 relays enforce strict schema validation and reject `last_resort_kem`.
                // Strip `last_resort_kem` and retry once cleanly without looping.
                var legacyPublication = publication
                legacyPublication.last_resort_kem = nil
                response = try await request(
                    "PUT", "/v1/keys", body: JSONEncoder().encode(legacyPublication), device: core.device)
            }
            try await markKeysPublishedAsync(core: core, revision: response.revision)
        }
        nextKeyInventoryCheckUptime = ProcessInfo.processInfo.systemUptime + Self.keyInventoryCheckInterval
    }
    func checkKeyInventoryIfNeeded(force: Bool = false) async {
        guard ready, !needsReauthentication, !needsDeviceReplacement, !closed, let core, let vault else { return }
        let needsWork = await shouldCheckKeyInventoryAsync(core: core, vault: vault, nowMs: now)
        let due = force || needsWork || ProcessInfo.processInfo.systemUptime >= nextKeyInventoryCheckUptime
        guard due else { return }
        do {
            try await replenish()
        } catch is CancellationError {
            return
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.syncLogger.warning("key_inventory_replenish_failed error=\(errSummary, privacy: .public)")
        }
    }
    func ensureSenderCertificate(_ core: MessagingCore) async throws {
        if try await hasCachedSenderCertificateAsync(core: core, certNowMs: certValidationNow) { return }
        let response: CertificateResult
        do {
            response = try await request("GET", "/v1/sender-certificate", device: core.device)
        } catch let failure as ServiceFailure where failure.status == 409 && failure.code == "prekeys_required" {
            try await replenish()
            response = try await request("GET", "/v1/sender-certificate", device: core.device)
        }
        guard let data = Data(base64Encoded: response.certificate) else {
            throw ServiceFailure(status: 0, code: "invalid_sender_certificate")
        }
        try await saveSenderCertificateAsync(
            core: core, data: data, expiresMs: response.expires_ms, serverNowMs: response.server_now_ms)
    }

    func resumeSyncWaiters() {
        guard !syncWaiters.isEmpty else { return }
        let waiters = Array(syncWaiters.values)
        syncWaiters.removeAll()
        for waiter in waiters {
            waiter.resume()
        }
    }

    /// Runs a full synchronization pass and awaits completion even if another pass (or history work)
    /// is currently in flight, preventing PushKit VoIP handoff from prematurely hanging up.
    func synchronizeWaitingForCompletion(forceGroupSync: Bool = false) async {
        guard ready, !needsReauthentication, !closed else { return }
        if !syncing && !historyBusy {
            await synchronize(forceGroupSync: forceGroupSync)
            return
        }
        syncAgain = true
        if forceGroupSync { pendingForceGroupSync = true }
        let waiterID = UUID()
        await withTaskCancellationHandler {
            await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
                if (!self.syncing && !self.historyBusy) || self.closed {
                    continuation.resume()
                    return
                }
                self.syncWaiters[waiterID] = continuation
            }
        } onCancel: {
            Task { @MainActor [weak self] in
                self?.syncWaiters.removeValue(forKey: waiterID)?.resume()
            }
        }
        if syncAgain && !closed && ready && !needsReauthentication && !syncing && !historyBusy {
            let shouldForce = pendingForceGroupSync || forceGroupSync
            pendingForceGroupSync = false
            await synchronize(forceGroupSync: shouldForce)
        }
    }

    func establish(_ peer: UUID) async throws {
        guard let core, let vault else { return }
        guard let requestID = try await preparePendingClaimAsync(core: core, vault: vault, peer: peer) else { return }
        let key = peer.uuidString.lowercased()
        do {
            let response: ClaimedKeys = try await request(
                "POST", "/v1/people/\(key)/keys", body: body(["request_id": requestID.uuidString.lowercased()]),
                device: core.device)
            try await establishSessionAsync(
                core: core, vault: vault, peer: peer, requestID: requestID, response: response)
        } catch let error as ServiceFailure where error.status == 410 {
            try await removePendingClaimAsync(vault: vault, peer: peer)
            throw error
        } catch DurableSignalStore.Failure.identityChanged {
            try await recordIdentityChangeAsync(peer)
            throw ServiceFailure(status: 0, code: "peer_identity_review_required")
        }
    }
    func synchronize(forceGroupSync: Bool = false) async {
        guard ready, !needsReauthentication, !closed, let core else { return }
        if forceGroupSync { pendingForceGroupSync = true }
        if historyBusy {
            syncAgain = true
            return
        }
        if syncing {
            syncAgain = true
            return
        }
        syncing = true
        let backgroundLease =
            backgroundLeaseFactory?("vipi-vault-sync") ?? BackgroundTaskLease(name: "vipi-vault-sync")
        let leaseExpired = OSAllocatedUnfairLock(initialState: false)
        var didCompleteNormally = false
        var hitFatalStorageError = false
        let syncTask = Task { @MainActor [weak self] () -> SyncTaskOutcome in
            guard let self else {
                return SyncTaskOutcome(didCompleteNormally: false, hitFatalStorageError: false)
            }
            if backgroundLease.wasLeaseDenied && self.isInBackground && !self.hasActiveVoiceCall
                && !self.quickReplyActive
            {
                return SyncTaskOutcome(didCompleteNormally: false, hitFatalStorageError: false)
            }
            var fatal = false
            repeat {
                guard !Task.isCancelled, !self.closed else { break }
                let passForceGroupSync = self.pendingForceGroupSync
                self.pendingForceGroupSync = false
                self.syncAgain = false
                var passHadNotice = false
                self.scheduleCapabilityRegistrationIfNeeded()
                do {
                    try await self.runSingleSyncPass(
                        core: core, passHadNotice: &passHadNotice, forceGroupSync: passForceGroupSync)
                    if !passHadNotice && self.changedIdentities.isEmpty { self.notice = nil }
                    try await self.reloadAsyncRetryingBusy()
                } catch is CancellationError {
                    break
                } catch {
                    if Self.isStorageFullError(error) || Self.isDatabaseCorruptError(error) {
                        fatal = true
                        self.notice = Self.explanation(error)
                        self.outboxRetryTask?.cancel()
                        self.outboxRetryTask = nil
                        break
                    }
                    if !Self.isTransientSyncError(error) && !Self.isSQLiteBusyError(error) {
                        self.notice = Self.explanation(error)
                    }
                    break
                }
            } while self.syncAgain && !Task.isCancelled
            return SyncTaskOutcome(didCompleteNormally: !Task.isCancelled && !fatal, hitFatalStorageError: fatal)
        }
        backgroundLease.setExpirationHandler { [weak self] in
            leaseExpired.withLock { $0 = true }
            syncTask.cancel()
            Task { @MainActor [weak self] in
                guard let self else { return }
                if !self.hasActiveVoiceCall, !self.quickReplyActive, self.backgroundGate.isInBackground,
                    let vault = self.vault
                {
                    let gate = self.backgroundGate
                    Task.detached(priority: .userInitiated) {
                        guard gate.isInBackground else { return }
                        do {
                            try vault.checkpointAndSuspend(
                                passive: true,
                                shouldAbort: { !gate.isInBackground },
                                skipCheckpoint: { true })
                        } catch {
                            let errSummary = MessageVault.nonPIILogDescription(error)
                            Self.syncLogger.error(
                                "sync_expiration_suspend_failed error=\(errSummary, privacy: .public)"
                            )
                        }
                    }
                }
            }
        }
        defer {
            syncing = false
            backgroundLease.end()
            resumeSyncWaiters()
            let expired = leaseExpired.withLock { $0 }
            if !expired && !hitFatalStorageError && didCompleteNormally && syncAgain && !closed && ready
                && !needsReauthentication && !historyBusy
            {
                let nextForce = pendingForceGroupSync
                Task { @MainActor [weak self] in await self?.synchronize(forceGroupSync: nextForce) }
            } else {
                scheduleBackgroundSuspensionIfIdle(skipCheckpoint: hitFatalStorageError)
            }
        }
        let outcome = await withTaskCancellationHandler {
            await syncTask.value
        } onCancel: {
            syncTask.cancel()
        }
        didCompleteNormally = outcome.didCompleteNormally
        hitFatalStorageError = outcome.hitFatalStorageError
        // Release `syncing` before running low-priority contact-name HTTP lookups so coalesced
        // sends arriving during name resolution start immediately instead of being abandoned.
        syncing = false
        resumeSyncWaiters()
        let expired = leaseExpired.withLock { $0 }
        if !hitFatalStorageError && !expired {
            scheduleForegroundOutboxRetryIfNeeded()
        }
        if !closed && ready && !needsReauthentication && !isInBackground && !Task.isCancelled
            && !hitFatalStorageError && !expired
        {
            do {
                try await resolveUnknownNames()
            } catch is CancellationError {
                return
            } catch {
                let errSummary = MessageVault.nonPIILogDescription(error)
                Self.syncLogger.debug("resolve_unknown_names_failed error=\(errSummary, privacy: .public)")
            }
        }
    }

    private func runSingleSyncPass(
        core: MessagingCore, passHadNotice: inout Bool, forceGroupSync: Bool
    ) async throws {
        do {
            try await syncPendingInboxPages(core: core, passHadNotice: &passHadNotice)
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            if Self.isStorageFullError(error) || Self.isDatabaseCorruptError(error) { throw error }
            if !Self.isTransientSyncError(error) {
                passHadNotice = true
                notice = Self.explanation(error)
            }
            if needsReauthentication || needsDeviceReplacement || closed {
                throw error
            }
        }
        // Signal-grade receipt fast path: flush coalesced sealed delivery receipts immediately
        // after draining the inbox so ✓ -> ✓✓ lands BEFORE direct receipt ACKs and key checks.
        _ = try await drainPendingSealedReceiptsIfPossible(core: core)
        // Isolate receipt-ack failures so sends, groups, and key checks are never starved.
        try await drainPendingDirectReceipts(core: core, passHadNotice: &passHadNotice)
        if !needsReauthentication, !needsDeviceReplacement, !closed {
            await checkKeyInventoryIfNeeded()
        }
        try await drainPendingDrafts(core: core, passHadNotice: &passHadNotice)
        try await drainPendingOutbox(core: core, passHadNotice: &passHadNotice)
        if let groups, !needsReauthentication, !needsDeviceReplacement, !closed, !hasActiveVoiceCall {
            await groups.synchronize(force: forceGroupSync)
            try await drainGroupPendingReceipts(groups: groups, core: core)
        }
        if !isInBackground, !hasActiveVoiceCall, !isGuestAccount, !needsReauthentication,
            !needsDeviceReplacement, !closed, let broadcastsStore = BroadcastsLocalStore.activeInstanceOrNull()
        {
            await CircleBroadcastPublisher.sync(chat: self, store: broadcastsStore, force: forceGroupSync)
        }
    }

    private func syncPendingInboxPages(core: MessagingCore, passHadNotice: inout Bool) async throws {
        var cursor: String? = nil
        var seenCursors = Set<String>()
        // The server bounds a recipient's queue at 10,000. Start from
        // the beginning on each sync so failed items can recover.
        for _ in 0..<100 {
            try Task.checkCancellation()
            let inbox: Inbox = try await request(
                "GET", "/v1/messages/pending", device: core.device,
                query: cursor.map { ["after": $0] } ?? [:])
            observeInvitationsRevision(inbox.invitations_revision)
            var batchCallSignals: [(sender: UUID, signal: CallSignalPayload)] = []
            for item in inbox.messages {
                try Task.checkCancellation()
                if item.hasGroupContext {
                    try await processIncomingGroupItem(item)
                } else {
                    try await processIncomingDirectItem(
                        item, core: core, batchCallSignals: &batchCallSignals, passHadNotice: &passHadNotice)
                }
            }
            dispatchBatchCallSignals(batchCallSignals, nowMs: now)
            guard let next = inbox.next_cursor else { break }
            guard seenCursors.insert(next).inserted else {
                throw ServiceFailure(status: 0, code: "invalid_inbox_cursor")
            }
            cursor = next
        }
    }

    private func processIncomingGroupItem(_ item: RoutedMessage.Received) async throws {
        // Incomplete/unknown metadata can never fall through to direct chat.
        guard let groups, let senderID = item.sender_id, let senderDeviceID = item.sender_device_id else { return }
        do {
            let incoming = try item.groupIncoming()
            guard let vault else { throw CancellationError() }
            let isLargeGroupSKDM =
                incoming.group_kind == "skdm"
                && (groups.snapshot(incoming.group_id)?.largeRoomBehavior.isLargeGroup == true)
            let route = try await checkGroupIncomingRouteAsync(
                vault: vault, senderID: senderID, senderDeviceID: senderDeviceID,
                isLargeGroupSKDM: isLargeGroupSKDM)
            if route.changedRoute && !route.largeGroupUnverifiedAutoAccept {
                try await recordIdentityChangeAsync(senderID)
            }
            if incoming.group_kind == "skdm" {
                try await groups.receivedSKDM(incoming)
                if route.largeGroupUnverifiedAutoAccept {
                    changedIdentities.remove(senderID)
                }
            } else if incoming.group_kind == "control" {
                try await groups.receivedControlAsync(incoming)
            } else {
                _ = try await groups.receivedAsync(incoming)
            }
        } catch DurableSignalStore.Failure.identityChanged {
            try await recordIdentityChangeAsync(senderID)
            groups.notice = GroupsSession.explanation(GroupsFailure.identityChanged)
        } catch {
            if Self.isStorageFullError(error) || Self.isDatabaseCorruptError(error) { throw error }
            groups.notice = GroupsSession.explanation(error)
        }
    }

    private func processIncomingDirectItem(
        _ item: RoutedMessage.Received,
        core: MessagingCore,
        batchCallSignals: inout [(sender: UUID, signal: CallSignalPayload)],
        passHadNotice: inout Bool
    ) async throws {
        if let senderID = item.sender_id, blockedPeers.contains(senderID) { return }
        let result = try await processDirectIncomingAsync(
            item, core: core, vault: vault, account: profile!.id, nowMs: now,
            certNowMs: certValidationNow, isGuestAccount: isGuestAccount,
            blockedSnapshot: blockedPeers, acceptedSnapshot: acceptedPeers)
        guard !closed else { throw CancellationError() }
        switch result {
        case .processed(
            let sender, let inserted, let notificationArrival, let isReceipt,
            let droppedBlocked, let text, let attachments, let isSilentControl, let callSignal,
            let isPendingRequest, let isTrustedPeer, let heldReleaseAtMs,
            let heldCount, let isEtiquetteSilent, let isMuted):
            guard !isReceipt, !droppedBlocked, let text,
                !blockedPeers.contains(sender), !changedIdentities.contains(sender)
            else { return }
            invalidateAvatar(for: sender)
            if (inserted || notificationArrival), let signal = callSignal {
                batchCallSignals.append((sender: sender, signal: signal))
            }
            guard !isSilentControl, inserted || notificationArrival else { return }
            peerNotices.removeValue(forKey: sender)
            activity?.event(.typing(sender, false))
            scheduleGuestProfileRefreshIfNeeded(sender)
            if isPendingRequest {
                pendingRequestPeers.insert(sender)
            } else if isTrustedPeer {
                acceptedPeers.insert(sender)
                if !isGuestAccount && !isInBackground && !backgroundGate.isInBackground {
                    Task { @MainActor [weak self] in
                        guard let self, !self.closed else { return }
                        await CustomSoundStore.hydratePeerSoundsIfNeeded(peer: sender, chat: self)
                    }
                }
            }
            messageCommitted(.init(id: item.id.uuidString, text: text, peer: sender))
            if let releaseAtMs = heldReleaseAtMs {
                if !isMuted, let accountID = profile?.id {
                    let convID = DeferredAlertScheduler.conversationIdentifier(scope: "direct", targetID: sender)
                    Task {
                        _ = await DeferredAlertScheduler.scheduleRelease(
                            account: accountID, conversationID: convID, scope: "direct",
                            targetID: sender, releaseAtMs: releaseAtMs, heldCount: heldCount)
                    }
                }
            } else if !isEtiquetteSilent {
                offerPreview(id: item.id, peer: sender, text: text, attachments: attachments)
            }
        case .retiredDevice, .duplicatedMessage:
            return
        case .identityChanged(let senderID):
            let message = String(
                localized:
                    "A friend’s encryption keys changed. Review their encryption details before continuing."
            )
            if let senderID {
                try await recordIdentityChangeAsync(senderID)
                peerNotices[senderID] = message
            } else {
                passHadNotice = true
                notice = message
            }
        case .decryptFailed(let senderID):
            let decryptMessage = String(
                localized:
                    "A message couldn’t be opened securely. Your existing conversations are saved.")
            if let senderID {
                peerNotices[senderID] = decryptMessage
            } else {
                passHadNotice = true
                notice = decryptMessage
            }
        }
    }

    @discardableResult
    func drainPendingSealedReceiptsIfPossible(core: MessagingCore) async throws -> Bool {
        let pendingSealedReceipts = try await pendingSealedDeliveryReceiptsAsync(core: core)
        guard !pendingSealedReceipts.isEmpty else { return true }
        let hasTrustedLivePending = pendingSealedReceipts.keys.contains { peer in
            !blockedPeers.contains(peer) && !changedIdentities.contains(peer) && !isGuestPeer(peer)
                && isTrustedLive(peer)
        }
        guard hasTrustedLivePending else {
            for (peer, ids) in pendingSealedReceipts
            where blockedPeers.contains(peer) || changedIdentities.contains(peer) || isGuestPeer(peer) {
                try await clearSealedReceiptsAndCacheAsync(core: core, peer: peer, deliveryIDs: ids)
            }
            return true
        }
        do {
            try await ensureSenderCertificate(core)
            var allCompleted = true
            for (peer, ids) in pendingSealedReceipts {
                let outcome = try await sendSingleSealedDeliveryReceipt(core: core, peer: peer, ids: ids)
                if !outcome.completed { allCompleted = false }
                if outcome.shouldBreak { return false }
            }
            return allCompleted
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            if needsReauthentication || needsDeviceReplacement || closed || Self.isAuthOrFatalError(error) {
                throw error
            }
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.syncLogger.warning("sealed_receipt_drain_failed error=\(errSummary, privacy: .public)")
            return false
        }
    }

    private func sendSingleSealedDeliveryReceipt(
        core: MessagingCore, peer: UUID, ids: [UUID]
    ) async throws -> (completed: Bool, shouldBreak: Bool) {
        if blockedPeers.contains(peer) || changedIdentities.contains(peer) || isGuestPeer(peer) {
            try await clearSealedReceiptsAndCacheAsync(core: core, peer: peer, deliveryIDs: ids)
            return (true, false)
        }
        guard isTrustedLive(peer) else { return (true, false) }
        var activeSealed: MessagingCore.CachedSealedReceipt?
        do {
            guard
                let sealed = try await cachedOrQueueSealedReceiptAsync(
                    core: core, ids: ids, kind: "delivery", peer: peer,
                    nowMs: now, certNowMs: certValidationNow)
            else { return (false, false) }
            activeSealed = sealed
            let _: Status = try await request("POST", "/v1/messages", body: sealed.body, device: core.device)
            try await completeSealedReceiptAsync(
                core: core, kind: "delivery", peer: peer, envelopeID: sealed.envelopeID, ids: sealed.messageIDs)
            return (true, false)
        } catch is CancellationError {
            throw CancellationError()
        } catch let error as ServiceFailure {
            return try await handleSealedDeliveryFailure(
                error, core: core, peer: peer, ids: ids, activeSealed: activeSealed)
        } catch {
            if needsReauthentication || needsDeviceReplacement || closed || Self.isAuthOrFatalError(error) {
                throw error
            }
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.syncLogger.warning("sealed_receipt_send_failed error=\(errSummary, privacy: .public)")
            return (false, false)
        }
    }

    private func handleSealedDeliveryFailure(
        _ error: ServiceFailure, core: MessagingCore, peer: UUID, ids: [UUID],
        activeSealed: MessagingCore.CachedSealedReceipt?
    ) async throws -> (completed: Bool, shouldBreak: Bool) {
        if needsReauthentication || needsDeviceReplacement || closed || Self.isAuthOrFatalError(error) {
            throw error
        }
        if [400, 403, 404, 409, 410].contains(error.status) {
            if error.status == 409 && error.code == "recipient_identity_changed" {
                try await recordIdentityChangeAsync(peer)
            }
            if let activeSealed {
                try await completeSealedReceiptAsync(
                    core: core, kind: "delivery", peer: peer,
                    envelopeID: activeSealed.envelopeID, ids: activeSealed.messageIDs)
            } else {
                try await clearSealedReceiptsAndCacheAsync(core: core, peer: peer, deliveryIDs: ids)
            }
            return (true, false)
        }
        if error.status == 429 || error.status == 503 { return (false, true) }
        let errSummary = MessageVault.nonPIILogDescription(error)
        Self.syncLogger.warning("sealed_receipt_send_failed error=\(errSummary, privacy: .public)")
        return (false, false)
    }

    private func reloadAsyncRetryingBusy() async throws {
        for attempt in 0..<3 {
            do {
                try await reloadAsync()
                return
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                if Self.isStorageFullError(error) || Self.isDatabaseCorruptError(error) {
                    throw error
                }
                if Self.isSQLiteBusyError(error), attempt < 2 {
                    try? await Task.sleep(for: .milliseconds(60 * (attempt + 1)))
                    continue
                }
                if Self.isSQLiteBusyError(error) {
                    return
                }
                notice = String(localized: "Your saved conversations couldn’t be opened. Please try again.")
                return
            }
        }
    }

    private func drainPendingDrafts(core: MessagingCore, passHadNotice: inout Bool) async throws {
        for draft in try await pendingDraftSnapshotsAsync(core: core, nowMs: now) {
            try await drainSingleDraft(draft, core: core, passHadNotice: &passHadNotice)
        }
    }

    private func drainSingleDraft(
        _ draft: SyncDraftSnapshot, core: MessagingCore, passHadNotice: inout Bool
    ) async throws {
        do {
            if blockedPeers.contains(draft.recipient) || changedIdentities.contains(draft.recipient) {
                return
            }
            try await uploadAttachments(draft.attachments, core: core, peer: draft.recipient)
            if blockedPeers.contains(draft.recipient) || changedIdentities.contains(draft.recipient) {
                return
            }
            try await establish(draft.recipient)
            try await ensureSenderCertificate(core)
            if blockedPeers.contains(draft.recipient) || changedIdentities.contains(draft.recipient) {
                return
            }
            try await queueDraftIfStillQueuedAsync(
                draft, core: core, vault: vault, senderName: profile?.display_name,
                nowMs: now, certNowMs: certValidationNow, isGuestAccount: isGuestAccount)
        } catch is CancellationError {
            throw CancellationError()
        } catch let error as ServiceFailure {
            let terminal = Self.terminalDraftState(error)
            if let state = terminal { await applyDraftStatusAsync(core: core, id: draft.id, state: state) }
            if terminal != nil || !Self.isTransientSyncError(error) {
                passHadNotice = true
                notice = Self.explanation(error)
            }
            if needsReauthentication || needsDeviceReplacement || closed { throw error }
        } catch {
            if Self.isStorageFullError(error) || Self.isDatabaseCorruptError(error) { throw error }
            if Self.isTerminalLocalMediaError(error) {
                await applyDraftStatusAsync(core: core, id: draft.id, state: "failed")
                passHadNotice = true
                notice = Self.explanation(error)
            } else if !Self.isTransientSyncError(error) {
                passHadNotice = true
                notice = Self.explanation(error)
            }
            if needsReauthentication || needsDeviceReplacement || closed { throw error }
        }
    }

    private func drainPendingOutbox(core: MessagingCore, passHadNotice: inout Bool) async throws {
        for envelope in try await pendingOutboxSnapshotsAsync(core: core, nowMs: now) {
            let shouldBreak = try await drainSingleEnvelope(envelope, core: core, passHadNotice: &passHadNotice)
            if shouldBreak { break }
        }
    }

    private func drainSingleEnvelope(
        _ snapshot: SyncOutboxEnvelopeSnapshot, core: MessagingCore, passHadNotice: inout Bool
    ) async throws -> Bool {
        if blockedPeers.contains(snapshot.recipient) { return false }
        do {
            if snapshot.state == "queued" {
                try await uploadAttachments(snapshot.attachments, core: core, peer: snapshot.recipient)
            }
            if blockedPeers.contains(snapshot.recipient) || changedIdentities.contains(snapshot.recipient) {
                return false
            }
            guard
                let routed = try await encodedOutgoingRetryAsync(
                    snapshot, core: core, senderName: profile?.display_name,
                    nowMs: now, certNowMs: certValidationNow)
            else { return false }
            let status: Status = try await request(
                "POST", "/v1/messages", body: routed.body, device: core.device)
            if status.state == "identity_changed" { try await recordIdentityChangeAsync(snapshot.recipient) }
            let state = ["unavailable", "identity_changed"].contains(status.state) ? "failed" : status.state
            let acceptedAtMs = status.accepted_at_ms.flatMap { $0 > 0 ? $0 : nil }
            try await applyOutgoingStatusAsync(
                core: core, id: snapshot.id, state: state, serverAcceptedAtMs: acceptedAtMs)
            if !snapshot.hasReaction, !["accepted", "delivered", "read"].contains(snapshot.state),
                ["accepted", "delivered"].contains(state)
            {
                activity?.outgoingAccepted(snapshot.id, peer: snapshot.recipient)
            }
            return false
        } catch is CancellationError {
            throw CancellationError()
        } catch let error as ServiceFailure {
            return try await handleOutboxServiceFailure(
                error, snapshot: snapshot, core: core, passHadNotice: &passHadNotice)
        } catch {
            if Self.isStorageFullError(error) || Self.isDatabaseCorruptError(error) { throw error }
            if Self.isTerminalLocalMediaError(error) {
                do {
                    try await applyOutgoingStatusAsync(core: core, id: snapshot.id, state: "failed")
                } catch is CancellationError {
                    throw CancellationError()
                } catch {
                    if Self.isStorageFullError(error) || Self.isDatabaseCorruptError(error) { throw error }
                    let errSummary = MessageVault.nonPIILogDescription(error)
                    Self.syncLogger.error("outbox_mark_failed_error error=\(errSummary, privacy: .public)")
                }
                passHadNotice = true
                notice = Self.explanation(error)
            } else if !Self.isTransientSyncError(error) {
                passHadNotice = true
                notice = Self.explanation(error)
            }
            if needsReauthentication || needsDeviceReplacement || closed { throw error }
            return false
        }
    }

    private func handleOutboxServiceFailure(
        _ error: ServiceFailure, snapshot: SyncOutboxEnvelopeSnapshot, core: MessagingCore,
        passHadNotice: inout Bool
    ) async throws -> Bool {
        if error.code == "recipient_identity_changed" { try await recordIdentityChangeAsync(snapshot.recipient) }
        if error.code == "guest_cap_reached" {
            markGuestCapReachedLocally(count: guestOutboundCap)
        }
        let terminal = Self.terminalSendState(error) ?? Self.terminalDraftState(error)
        if let state = terminal { try await applyOutgoingStatusAsync(core: core, id: snapshot.id, state: state) }
        if error.status == 403 && error.code == "call_conversation_required",
            let failedCallID = snapshot.callUUID
        {
            voiceCalls?.terminateCallIfMatching(
                callID: failedCallID, reason: .failed, errorMessage: Self.explanation(error))
        }
        if terminal != nil || !Self.isTransientSyncError(error) {
            passHadNotice = true
            notice = Self.explanation(error)
        }
        if needsReauthentication || needsDeviceReplacement || closed { throw error }
        // Isolate 1:1 rate-limit/transient failures so `groups.synchronize()` is never starved.
        return error.status == 429 || error.status == 503 || error.code == "guest_cap_reached"
    }

    func hasDeliverableOutboxItems() -> Bool {
        guard let core, !closed, ready else { return false }
        let deliverableDrafts =
            (try? core.journal.pendingDrafts(now: now).contains {
                !blockedPeers.contains($0.recipient) && !changedIdentities.contains($0.recipient)
            }) == true
        if deliverableDrafts { return true }
        let deliverablePending =
            (try? core.journal.pending(now: now).contains {
                !blockedPeers.contains($0.recipient) && !changedIdentities.contains($0.recipient)
            }) == true
        if deliverablePending { return true }
        let deliverableSealedReceipts =
            (try? core.journal.pendingSealedDeliveryReceipts().keys.contains { peer in
                !blockedPeers.contains(peer) && !changedIdentities.contains(peer) && !isGuestPeer(peer)
                    && isTrustedLive(peer)
            }) == true
        return deliverableSealedReceipts
    }

    func scheduleForegroundOutboxRetryIfNeeded(immediate: Bool = false) {
        outboxRetryTask?.cancel()
        outboxRetryTask = nil
        guard !isInBackground, !closed, ready, !needsReauthentication, !needsDeviceReplacement else {
            outboxRetryAttempt = 0
            return
        }
        if immediate {
            outboxRetryAttempt = 0
        }
        let idx = min(outboxRetryAttempt, Self.outboxRetryDelaysSeconds.count - 1)
        let delaySeconds = immediate ? 0.0 : Self.outboxRetryDelaysSeconds[idx]
        outboxRetryTask = Task { @MainActor [weak self] in
            guard let self, await self.hasDeliverableOutboxItemsAsync() else {
                self?.outboxRetryAttempt = 0
                return
            }
            guard !Task.isCancelled, !self.isInBackground, !self.closed, self.ready else { return }
            self.outboxRetryAttempt = min(self.outboxRetryAttempt + 1, Self.outboxRetryDelaysSeconds.count - 1)
            if delaySeconds > 0 {
                try? await Task.sleep(for: .milliseconds(Int64((delaySeconds * 1_000).rounded())))
            }
            guard !Task.isCancelled, !self.isInBackground, !self.closed, self.ready else { return }
            await self.synchronize()
        }
    }

    static func filterCancelledBatchCallSignals(
        _ batchCallSignals: [(sender: UUID, signal: CallSignalPayload)]
    ) -> [(sender: UUID, signal: CallSignalPayload)] {
        guard !batchCallSignals.isEmpty else { return [] }
        // Pre-scan the decrypted batch for matching `(sender, call_id, HANGUP/BUSY)` so a
        // cancelled or busy call arriving in the same inbox page never flashes CallKit ringing.
        let cancelledKeys = Set(
            batchCallSignals.compactMap { entry -> SyncCallBatchKey? in
                guard entry.signal.type == .hangup || entry.signal.type == .busy else { return nil }
                return SyncCallBatchKey(sender: entry.sender, callID: entry.signal.callID)
            }
        )
        return batchCallSignals.filter { entry in
            let batchKey = SyncCallBatchKey(sender: entry.sender, callID: entry.signal.callID)
            if cancelledKeys.contains(batchKey),
                entry.signal.type == .offer || entry.signal.type == .ringing
                    || entry.signal.type == .ice
            {
                return false
            }
            return true
        }
    }

    private func dispatchBatchCallSignals(
        _ batchCallSignals: [(sender: UUID, signal: CallSignalPayload)], nowMs: Int64
    ) {
        let filtered = Self.filterCancelledBatchCallSignals(batchCallSignals)
        for entry in filtered {
            ensureVoiceCalls().handleIncomingSignal(entry.signal, from: entry.sender, nowMs: nowMs)
        }
    }

    private struct BatchReceiptRequest: Encodable {
        let message_ids: [String]
    }
    private struct BatchReceiptResponse: Decodable {
        let acknowledged_ids: [UUID]?
    }

    private func acknowledgeReceiptIDsBatch(
        _ pendingIDs: [UUID],
        device: DeviceCredential,
        onAccept: (UUID) async throws -> Void,
        onNonTransientError: ((ServiceFailure) -> Void)? = nil
    ) async throws {
        var offset = 0
        while offset < pendingIDs.count {
            let end = min(offset + 64, pendingIDs.count)
            let chunk = Array(pendingIDs[offset..<end])
            offset = end
            let payload = try JSONEncoder().encode(
                BatchReceiptRequest(message_ids: chunk.map { $0.uuidString.lowercased() }))
            var fallbackToSingle = false
            do {
                let reply: BatchReceiptResponse = try await request(
                    "POST", "/v1/messages/receipts", body: payload, device: device)
                let allowed = Set(chunk)
                let acked = (reply.acknowledged_ids ?? []).filter { allowed.contains($0) }
                for id in acked { try await onAccept(id) }
                if acked.count < chunk.count { break }
            } catch is CancellationError {
                throw CancellationError()
            } catch let error as ServiceFailure {
                if needsReauthentication || needsDeviceReplacement || closed { throw error }
                if error.status == 404 {
                    fallbackToSingle = true
                } else {
                    if !Self.isTransientSyncError(error) { onNonTransientError?(error) }
                    break
                }
            } catch {
                if Self.isStorageFullError(error) || Self.isDatabaseCorruptError(error) { throw error }
                if needsReauthentication || needsDeviceReplacement || closed { throw error }
                break
            }
            if fallbackToSingle {
                let finished = try await acknowledgeReceiptIDsSingleFallback(
                    chunk, device: device, onAccept: onAccept, onNonTransientError: onNonTransientError)
                if !finished { return }
            }
        }
    }

    private func acknowledgeReceiptIDsSingleFallback(
        _ ids: [UUID],
        device: DeviceCredential,
        onAccept: (UUID) async throws -> Void,
        onNonTransientError: ((ServiceFailure) -> Void)?
    ) async throws -> Bool {
        for id in ids {
            do {
                let status: Status = try await request(
                    "POST", "/v1/messages/\(id.uuidString.lowercased())/receipt", device: device)
                if ["delivered", "expired", "unavailable", "identity_changed"].contains(status.state) {
                    try await onAccept(id)
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch let error as ServiceFailure {
                if needsReauthentication || needsDeviceReplacement || closed { throw error }
                if [400, 403, 404, 410].contains(error.status) {
                    try await onAccept(id)
                } else {
                    if !Self.isTransientSyncError(error) { onNonTransientError?(error) }
                    return false
                }
            } catch {
                if Self.isStorageFullError(error) || Self.isDatabaseCorruptError(error) {
                    throw error
                }
                if needsReauthentication || needsDeviceReplacement || closed { throw error }
                return false
            }
        }
        return true
    }

    private func drainPendingDirectReceipts(core: MessagingCore, passHadNotice: inout Bool) async throws {
        let pendingIDs = try await pendingDirectReceiptsAsync(core: core)
        var nonTransientError: ServiceFailure?
        try await acknowledgeReceiptIDsBatch(
            pendingIDs,
            device: core.device,
            onAccept: { id in try await acceptDirectReceiptAsync(core: core, id: id) },
            onNonTransientError: { nonTransientError = $0 }
        )
        if let nonTransientError {
            passHadNotice = true
            notice = Self.explanation(nonTransientError)
        }
    }

    private func drainGroupPendingReceipts(groups: GroupsSession, core: MessagingCore) async throws {
        let pendingIDs = try await pendingGroupReceiptsAsync(groups: groups)
        try await acknowledgeReceiptIDsBatch(
            pendingIDs,
            device: core.device,
            onAccept: { id in try await acceptGroupReceiptAsync(groups: groups, id: id) }
        )
    }
}
