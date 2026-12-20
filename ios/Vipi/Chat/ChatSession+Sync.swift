import Foundation
import LibSignalClient
import VipiCore

private struct SyncCallBatchKey: Hashable {
    let sender: UUID
    let callID: String
}

extension ChatSession {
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
        } catch {}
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
    func synchronizeWaitingForCompletion() async {
        guard ready, !needsReauthentication, !closed else { return }
        if !syncing && !historyBusy {
            await synchronize()
            return
        }
        syncAgain = true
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
            await synchronize()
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
    func synchronize() async {
        guard ready, !needsReauthentication, !closed, let core else { return }
        if historyBusy {
            syncAgain = true
            return
        }
        if syncing {
            syncAgain = true
            return
        }
        syncing = true
        let backgroundLease = BackgroundTaskLease(name: "vipi-vault-sync")
        var didCompleteNormally = false
        defer {
            syncing = false
            backgroundLease.end()
            resumeSyncWaiters()
            if didCompleteNormally && syncAgain && !closed && ready && !needsReauthentication && !historyBusy {
                Task { @MainActor [weak self] in await self?.synchronize() }
            } else {
                scheduleBackgroundSuspensionIfIdle()
            }
        }
        repeat {
            syncAgain = false
            var passHadNotice = false
            scheduleCapabilityRegistrationIfNeeded()
            do {
                var cursor: String? = nil
                var seenCursors = Set<String>()
                // The server bounds a recipient's queue at 10,000. Start from
                // the beginning on each sync so failed items can recover.
                // Isolate transient inbox fetch failures so `groups.synchronize()` is never starved.
                do {
                    for _ in 0..<100 {
                        let inbox: Inbox = try await request(
                            "GET", "/v1/messages/pending", device: core.device,
                            query: cursor.map { ["after": $0] } ?? [:])
                        var batchCallSignals: [(sender: UUID, signal: CallSignalPayload)] = []
                        for item in inbox.messages {
                            if item.hasGroupContext {
                                // Incomplete/unknown metadata can never fall through to direct chat.
                                guard let groups else { continue }
                                guard let senderID = item.sender_id, let senderDeviceID = item.sender_device_id else {
                                    continue
                                }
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
                                } catch { groups.notice = GroupsSession.explanation(error) }
                                continue
                            }
                            if let senderID = item.sender_id, blockedPeers.contains(senderID) { continue }
                            let result = try await processDirectIncomingAsync(
                                item, core: core, vault: vault, account: profile!.id, nowMs: now,
                                certNowMs: certValidationNow, blockedSnapshot: blockedPeers,
                                acceptedSnapshot: acceptedPeers)
                            guard !closed else { throw CancellationError() }
                            switch result {
                            case .processed(
                                let sender, let inserted, let notificationArrival, let isReceipt,
                                let droppedBlocked, let text, let isSilentControl, let callSignal,
                                let isPendingRequest, let isTrustedPeer):
                                if !isReceipt && !droppedBlocked, let text {
                                    guard !blockedPeers.contains(sender), !changedIdentities.contains(sender) else {
                                        continue
                                    }
                                    invalidateAvatar(for: sender)
                                    if (inserted || notificationArrival), let signal = callSignal {
                                        batchCallSignals.append((sender: sender, signal: signal))
                                    }
                                    if !isSilentControl && (inserted || notificationArrival) {
                                        peerNotices.removeValue(forKey: sender)
                                        activity?.event(.typing(sender, false))
                                        if isPendingRequest {
                                            pendingRequestPeers.insert(sender)
                                        } else if isTrustedPeer {
                                            acceptedPeers.insert(sender)
                                        }
                                        messageCommitted(.init(id: item.id.uuidString, text: text, peer: sender))
                                        offerPreview(id: item.id, peer: sender, text: text)
                                    }
                                }
                            case .retiredDevice, .duplicatedMessage:
                                continue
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
                        dispatchBatchCallSignals(batchCallSignals, nowMs: now)
                        guard let next = inbox.next_cursor else { break }
                        guard seenCursors.insert(next).inserted else {
                            throw ServiceFailure(status: 0, code: "invalid_inbox_cursor")
                        }
                        cursor = next
                    }
                } catch is CancellationError {
                    throw CancellationError()
                } catch {
                    if !Self.isTransientSyncError(error) {
                        passHadNotice = true
                        notice = Self.explanation(error)
                    }
                    if needsReauthentication || needsDeviceReplacement || closed {
                        throw error
                    }
                }
                // Isolate receipt-ack failures so sends, groups, and key checks are never starved.
                try await drainPendingDirectReceipts(core: core, passHadNotice: &passHadNotice)
                if !needsReauthentication, !needsDeviceReplacement, !closed {
                    await checkKeyInventoryIfNeeded()
                }
                let pendingSealedReceipts = try await pendingSealedDeliveryReceiptsAsync(core: core)
                if !pendingSealedReceipts.isEmpty {
                    do {
                        try await ensureSenderCertificate(core)
                        for (peer, ids) in pendingSealedReceipts {
                            if blockedPeers.contains(peer) || changedIdentities.contains(peer) {
                                try await removeSealedDeliveryReceiptsAsync(core: core, ids: ids)
                                continue
                            }
                            if !isTrustedLive(peer) { continue }
                            do {
                                if let routed = try await queueSealedReceiptAsync(
                                    core: core, ids: ids, kind: "delivery", peer: peer,
                                    nowMs: now, certNowMs: certValidationNow)
                                {
                                    let _: Status = try await request(
                                        "POST", "/v1/messages", body: routed.body, device: core.device)
                                    try await removeSealedDeliveryReceiptsAsync(core: core, ids: ids)
                                }
                            } catch let error as ServiceFailure where error.status == 429 || error.status == 503 {
                                break
                            } catch {}
                        }
                    } catch {}
                }
                try await drainPendingDrafts(core: core, passHadNotice: &passHadNotice)
                try await drainPendingOutbox(core: core, passHadNotice: &passHadNotice)
                if let groups, !needsReauthentication, !needsDeviceReplacement, !closed {
                    await groups.synchronize()
                    try await drainGroupPendingReceipts(groups: groups, core: core)
                }
                if !passHadNotice && changedIdentities.isEmpty { notice = nil }
                try await reloadAsyncRetryingBusy()
            } catch is CancellationError { break } catch {
                if !Self.isTransientSyncError(error) && !Self.isSQLiteBusyError(error) {
                    notice = Self.explanation(error)
                }
                break
            }
        } while syncAgain && !Task.isCancelled
        didCompleteNormally = true
        // Release `syncing` before running low-priority contact-name HTTP lookups so coalesced
        // sends arriving during name resolution start immediately instead of being abandoned.
        syncing = false
        resumeSyncWaiters()
        scheduleForegroundOutboxRetryIfNeeded()
        if !closed && ready && !needsReauthentication && !isInBackground && !Task.isCancelled {
            try? await resolveUnknownNames()
        }
    }

    private func reloadAsyncRetryingBusy() async throws {
        for attempt in 0..<3 {
            do {
                try await reloadAsync()
                return
            } catch is CancellationError {
                throw CancellationError()
            } catch {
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
                nowMs: now, certNowMs: certValidationNow)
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
            try await applyOutgoingStatusAsync(core: core, id: snapshot.id, state: state)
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
            if Self.isTerminalLocalMediaError(error) {
                try? await applyOutgoingStatusAsync(core: core, id: snapshot.id, state: "failed")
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
        return error.status == 429 || error.status == 503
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
        return deliverablePending
    }

    func scheduleForegroundOutboxRetryIfNeeded() {
        outboxRetryTask?.cancel()
        outboxRetryTask = nil
        guard !isInBackground, !closed, ready, !needsReauthentication, !needsDeviceReplacement else {
            outboxRetryAttempt = 0
            return
        }
        let idx = min(outboxRetryAttempt, Self.outboxRetryDelaysSeconds.count - 1)
        let delaySeconds = Self.outboxRetryDelaysSeconds[idx]
        outboxRetryTask = Task { @MainActor [weak self] in
            guard let self, await self.hasDeliverableOutboxItemsAsync() else {
                self?.outboxRetryAttempt = 0
                return
            }
            guard !Task.isCancelled, !self.isInBackground, !self.closed, self.ready else { return }
            self.outboxRetryAttempt = min(self.outboxRetryAttempt + 1, Self.outboxRetryDelaysSeconds.count - 1)
            try? await Task.sleep(for: .milliseconds(Int64((delaySeconds * 1_000).rounded())))
            guard !Task.isCancelled, !self.isInBackground, !self.closed, self.ready else { return }
            await self.synchronize()
        }
    }

    private func dispatchBatchCallSignals(
        _ batchCallSignals: [(sender: UUID, signal: CallSignalPayload)], nowMs: Int64
    ) {
        guard !batchCallSignals.isEmpty else { return }
        // Pre-scan the decrypted batch for matching `(sender, call_id, HANGUP)` so a
        // cancelled call arriving in the same inbox page never flashes CallKit ringing.
        let cancelledKeys = Set(
            batchCallSignals.compactMap { entry -> SyncCallBatchKey? in
                guard entry.signal.type == .hangup else { return nil }
                return SyncCallBatchKey(sender: entry.sender, callID: entry.signal.callID)
            }
        )
        for entry in batchCallSignals {
            let batchKey = SyncCallBatchKey(sender: entry.sender, callID: entry.signal.callID)
            if cancelledKeys.contains(batchKey),
                entry.signal.type == .offer || entry.signal.type == .ringing
                    || entry.signal.type == .ice
            {
                continue
            }
            ensureVoiceCalls().handleIncomingSignal(entry.signal, from: entry.sender, nowMs: nowMs)
        }
    }

    private func drainPendingDirectReceipts(core: MessagingCore, passHadNotice: inout Bool) async throws {
        for id in try await pendingDirectReceiptsAsync(core: core) {
            do {
                let status: Status = try await request(
                    "POST", "/v1/messages/\(id.uuidString.lowercased())/receipt", device: core.device)
                if ["delivered", "expired", "unavailable", "identity_changed"].contains(status.state) {
                    try await acceptDirectReceiptAsync(core: core, id: id)
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch let error as ServiceFailure {
                if needsReauthentication || needsDeviceReplacement || closed {
                    throw error
                }
                if [400, 403, 404, 410].contains(error.status) {
                    // The plaintext was committed before this receipt was queued;
                    // prune terminal server errors so the ack queue never wedges sync.
                    try await acceptDirectReceiptAsync(core: core, id: id)
                } else {
                    if !Self.isTransientSyncError(error) {
                        passHadNotice = true
                        notice = Self.explanation(error)
                    }
                    break
                }
            } catch {
                if needsReauthentication || needsDeviceReplacement || closed {
                    throw error
                }
                if !Self.isTransientSyncError(error) {
                    passHadNotice = true
                    notice = Self.explanation(error)
                }
                break
            }
        }
    }

    private func drainGroupPendingReceipts(groups: GroupsSession, core: MessagingCore) async throws {
        for id in try await pendingGroupReceiptsAsync(groups: groups) {
            do {
                let status: Status = try await request(
                    "POST", "/v1/messages/\(id.uuidString.lowercased())/receipt", device: core.device)
                if ["delivered", "expired", "unavailable", "identity_changed"].contains(status.state) {
                    try await acceptGroupReceiptAsync(groups: groups, id: id)
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch let failure as ServiceFailure {
                if needsReauthentication || needsDeviceReplacement || closed {
                    throw failure
                }
                if [400, 403, 404, 410].contains(failure.status) {
                    try await acceptGroupReceiptAsync(groups: groups, id: id)
                } else {
                    break
                }
            } catch {
                if needsReauthentication || needsDeviceReplacement || closed {
                    throw error
                }
                break
            }
        }
    }
}
