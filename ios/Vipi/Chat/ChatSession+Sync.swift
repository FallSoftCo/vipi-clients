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
        let hasPending = try vault.transaction { try vault.get("key-directory", "pending") != nil }
        let spkStale = try core.keys.needsSignedPreKeyRotation(now: now)
        // Distinguish explicit `false` (upgraded server missing last_resort_kem) from `nil`
        // (pre-v2 server omitting the field, which must not trigger endless empty uploads).
        let missingLastResort = inventory.has_last_resort_kem == false
        if hasPending || inventory.remaining < SignalKeys.replenishmentThreshold || spkStale || missingLastResort {
            let count =
                inventory.remaining < SignalKeys.replenishmentThreshold ? SignalKeys.defaultReplenishmentBatch : 0
            let publication = try core.keys.publication(
                now: now, count: count, forceLastResortKem: missingLastResort)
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
            try core.keys.published(revision: response.revision)
        }
        nextKeyInventoryCheckUptime = ProcessInfo.processInfo.systemUptime + Self.keyInventoryCheckInterval
    }
    func checkKeyInventoryIfNeeded(force: Bool = false) async {
        guard ready, !needsReauthentication, !needsDeviceReplacement, !closed, let core, let vault else { return }
        let hasPending = (try? vault.readTransaction { try vault.get("key-directory", "pending") != nil }) == true
        let spkStale = (try? core.keys.needsSignedPreKeyRotation(now: now)) == true
        let due = force || hasPending || spkStale || ProcessInfo.processInfo.systemUptime >= nextKeyInventoryCheckUptime
        guard due else { return }
        do {
            try await replenish()
        } catch {}
    }
    func ensureSenderCertificate(_ core: MessagingCore) async throws {
        if try core.keys.cachedSenderCertificate(now: certValidationNow) != nil { return }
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
        try core.keys.saveSenderCertificate(
            data, expiresMs: response.expires_ms, serverNowMs: response.server_now_ms)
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
        if try core.hasSession(peer: peer) { return }
        let key = peer.uuidString.lowercased()
        let requestID: UUID = try vault.transaction {
            if let data = try vault.get("pending-claim", key),
                let value = UUID(uuidString: String(decoding: data, as: UTF8.self))
            {
                return value
            }
            let value = UUID()
            try vault.put("pending-claim", key, Data(value.uuidString.lowercased().utf8))
            return value
        }
        do {
            let response: ClaimedKeys = try await request(
                "POST", "/v1/people/\(key)/keys", body: body(["request_id": requestID.uuidString.lowercased()]),
                device: core.device)
            _ = try core.keys.establish(peer: peer, requestID: requestID, response: response)
            try vault.transaction { try vault.remove("pending-claim", key) }
        } catch let error as ServiceFailure where error.status == 410 {
            try vault.transaction { try vault.remove("pending-claim", key) }
            throw error
        } catch DurableSignalStore.Failure.identityChanged {
            try recordIdentityChange(peer)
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
                                    let changedRoute = try vault.transaction {
                                        let savedDevice = try vault.get(
                                            "peer-device", senderID.uuidString.lowercased())
                                        return try vault.get("identity", senderID.uuidString.lowercased() + "/1") != nil
                                            && savedDevice != nil
                                            && savedDevice != Data(senderDeviceID.uuidString.lowercased().utf8)
                                    }
                                    let largeGroupUnverifiedAutoAccept =
                                        incoming.group_kind == "skdm"
                                        && (groups.snapshot(incoming.group_id)?.largeRoomBehavior.isLargeGroup == true)
                                        && ((try? vault.readTransaction {
                                            try SignalKeys.canAutoAcceptLargeGroupIdentityChangeInTransaction(
                                                vault, peer: senderID)
                                        }) == true)
                                    if changedRoute && !largeGroupUnverifiedAutoAccept {
                                        try recordIdentityChange(senderID)
                                    }
                                    if incoming.group_kind == "skdm" {
                                        try await groups.receivedSKDM(incoming)
                                        if largeGroupUnverifiedAutoAccept {
                                            changedIdentities.remove(senderID)
                                        }
                                    } else if incoming.group_kind == "control" {
                                        try groups.receivedControl(incoming)
                                    } else {
                                        _ = try groups.received(incoming)
                                    }
                                } catch DurableSignalStore.Failure.identityChanged {
                                    try recordIdentityChange(senderID)
                                    groups.notice = GroupsSession.explanation(GroupsFailure.identityChanged)
                                } catch { groups.notice = GroupsSession.explanation(error) }
                                continue
                            }
                            if let senderID = item.sender_id, blockedPeers.contains(senderID) { continue }
                            do {
                                var inserted = false
                                let outcome = try core.receiveIncoming(
                                    item, account: profile!.id, now: now,
                                    certNow: certValidationNow,
                                    isBlocked: { self.blockedPeers.contains($0) },
                                    onNew: { inserted = true })
                                let notificationArrival =
                                    try vault?.transaction {
                                        let id = item.id.uuidString.lowercased()
                                        guard try vault?.get("notification-sync", id) != nil else { return false }
                                        try vault?.remove("notification-sync", id)
                                        return true
                                    } ?? false
                                if !outcome.isReceipt && !outcome.droppedBlocked, let received = outcome.chat {
                                    invalidateAvatar(for: outcome.sender)
                                    if (inserted || notificationArrival), let signal = received.callSignal {
                                        batchCallSignals.append((sender: outcome.sender, signal: signal))
                                    }
                                    if !MessageJournal.isSilentControlMessage(
                                        features: received.features, collabObj: received.collabObj,
                                        callMe: received.callMe, callSignal: received.callSignal,
                                        ignoredReactionEvent: received.ignoredReactionEvent == true)
                                        && (inserted || notificationArrival)
                                    {
                                        peerNotices.removeValue(forKey: outcome.sender)
                                        activity?.event(.typing(outcome.sender, false))
                                        if let vault, !acceptedPeers.contains(outcome.sender),
                                            !blockedPeers.contains(outcome.sender),
                                            (try? MessageRequests.isMessageRequest(vault, peer: outcome.sender)) == true
                                        {
                                            pendingRequestPeers.insert(outcome.sender)
                                        }
                                        messageCommitted(
                                            .init(id: item.id.uuidString, text: received.text, peer: outcome.sender))
                                        offerPreview(id: item.id, peer: outcome.sender, text: received.text)
                                    }
                                }
                            } catch DurableSignalStore.Failure.retiredDevice {
                                continue
                            } catch SignalError.duplicatedMessage {
                                // Already decrypted on an earlier ratchet step (e.g. interrupted ACK or NSE handoff);
                                // ACK cleanly so the duplicate row does not wedge sync or flash a decrypt banner.
                                try? vault?.transaction {
                                    try vault?.put("receipt", item.id.uuidString.lowercased(), Data([1]))
                                }
                                continue
                            } catch DurableSignalStore.Failure.identityChanged {
                                if let senderID = core.peekSenderUUID(
                                    item, now: now, certNow: certValidationNow) ?? item.sender_id
                                {
                                    try recordIdentityChange(senderID)
                                    peerNotices[senderID] = String(
                                        localized:
                                            "A friend’s encryption keys changed. Review their encryption details before continuing."
                                    )
                                } else {
                                    passHadNotice = true
                                    notice = String(
                                        localized:
                                            "A friend’s encryption keys changed. Review their encryption details before continuing."
                                    )
                                }
                            } catch {
                                let decryptMessage = String(
                                    localized:
                                        "A message couldn’t be opened securely. Your existing conversations are saved.")
                                if let senderID = core.peekSenderUUID(
                                    item, now: now, certNow: certValidationNow) ?? item.sender_id
                                {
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
                let pendingSealedReceipts = try core.journal.pendingSealedDeliveryReceipts()
                if !pendingSealedReceipts.isEmpty {
                    do {
                        try await ensureSenderCertificate(core)
                        for (peer, ids) in pendingSealedReceipts {
                            if blockedPeers.contains(peer) || changedIdentities.contains(peer) {
                                try core.journal.removeSealedDeliveryReceipts(ids)
                                continue
                            }
                            if !isTrustedLive(peer) { continue }
                            do {
                                if let routed = try core.queueSealedReceipt(
                                    ids: ids, kind: "delivery", peer: peer, now: now, certNow: certValidationNow)
                                {
                                    let _: Status = try await request(
                                        "POST", "/v1/messages", body: routed.sendData(), device: core.device)
                                    try core.journal.removeSealedDeliveryReceipts(ids)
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
        for draft in try core.journal.pendingDrafts(now: now) {
            try await drainSingleDraft(draft, core: core, passHadNotice: &passHadNotice)
        }
    }

    private func drainSingleDraft(_ draft: DraftChat, core: MessagingCore, passHadNotice: inout Bool) async throws {
        do {
            if blockedPeers.contains(draft.recipient) || changedIdentities.contains(draft.recipient) {
                return
            }
            try await uploadAttachments(draft.attachments ?? [], core: core)
            if blockedPeers.contains(draft.recipient) || changedIdentities.contains(draft.recipient) {
                return
            }
            try await establish(draft.recipient)
            try await ensureSenderCertificate(core)
            if blockedPeers.contains(draft.recipient) || changedIdentities.contains(draft.recipient) {
                return
            }
            guard isDraftStillQueued(draft.id) else { return }
            _ = try core.queue(
                id: draft.id, peer: draft.recipient, text: draft.text, createdAt: draft.createdAt, now: now,
                certNow: certValidationNow,
                attachments: draft.attachments ?? [], features: draft.features,
                senderName: profile?.display_name, silent: draft.silent == true,
                collabObj: draft.collabObj, callMe: draft.callMe, paymentRequest: draft.paymentRequest,
                callSignal: draft.callSignal)
        } catch is CancellationError {
            throw CancellationError()
        } catch let error as ServiceFailure {
            let terminal = Self.terminalDraftState(error)
            if let state = terminal { try? core.journal.applyDraftStatus(draft.id, state: state) }
            if terminal != nil || !Self.isTransientSyncError(error) {
                passHadNotice = true
                notice = Self.explanation(error)
            }
            if needsReauthentication || needsDeviceReplacement || closed { throw error }
        } catch {
            if Self.isTerminalLocalMediaError(error) {
                try? core.journal.applyDraftStatus(draft.id, state: "failed")
                passHadNotice = true
                notice = Self.explanation(error)
            } else if !Self.isTransientSyncError(error) {
                passHadNotice = true
                notice = Self.explanation(error)
            }
            if needsReauthentication || needsDeviceReplacement || closed { throw error }
        }
    }

    private func isDraftStillQueued(_ id: UUID) -> Bool {
        (try? vault?.readTransaction {
            guard let bytes = try vault?.get("draft", id.uuidString.lowercased()),
                let current = try? JSONDecoder().decode(DraftChat.self, from: bytes)
            else { return false }
            return current.state == "queued"
        }) == true
    }

    private func drainPendingOutbox(core: MessagingCore, passHadNotice: inout Bool) async throws {
        for envelope in try core.journal.pending(now: now) {
            let shouldBreak = try await drainSingleEnvelope(envelope, core: core, passHadNotice: &passHadNotice)
            if shouldBreak { break }
        }
    }

    private func drainSingleEnvelope(
        _ envelope: ChatEnvelope, core: MessagingCore, passHadNotice: inout Bool
    ) async throws -> Bool {
        if blockedPeers.contains(envelope.recipient) { return false }
        guard let saved = try core.journal.outgoing(envelope.id) else { return false }
        do {
            if saved.state == "queued" { try await uploadAttachments(saved.attachments ?? [], core: core) }
            if blockedPeers.contains(envelope.recipient) || changedIdentities.contains(envelope.recipient) {
                return false
            }
            guard try core.journal.outgoing(envelope.id) != nil else { return false }
            let routed = try core.queue(
                id: envelope.id, peer: envelope.recipient, text: saved.text, createdAt: envelope.createdAt,
                now: now, certNow: certValidationNow, attachments: saved.attachments ?? [], features: saved.features,
                senderName: profile?.display_name, silent: saved.silent == true,
                collabObj: saved.collabObj, callMe: saved.callMe, paymentRequest: saved.paymentRequest,
                callSignal: saved.callSignal)
            let status: Status = try await request(
                "POST", "/v1/messages", body: routed.sendData(), device: core.device)
            if status.state == "identity_changed" { try recordIdentityChange(envelope.recipient) }
            let state = ["unavailable", "identity_changed"].contains(status.state) ? "failed" : status.state
            try core.journal.applyStatus(envelope.id, state: state)
            if saved.features?.reaction == nil, !["accepted", "delivered", "read"].contains(saved.state),
                ["accepted", "delivered"].contains(state)
            {
                activity?.outgoingAccepted(envelope.id, peer: envelope.recipient)
            }
            return false
        } catch is CancellationError {
            throw CancellationError()
        } catch let error as ServiceFailure {
            return try handleOutboxServiceFailure(
                error, envelope: envelope, saved: saved, core: core, passHadNotice: &passHadNotice)
        } catch {
            if Self.isTerminalLocalMediaError(error) {
                try? core.journal.applyStatus(envelope.id, state: "failed")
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
        _ error: ServiceFailure, envelope: ChatEnvelope, saved: StoredChat, core: MessagingCore,
        passHadNotice: inout Bool
    ) throws -> Bool {
        if error.code == "recipient_identity_changed" { try recordIdentityChange(envelope.recipient) }
        let terminal = Self.terminalSendState(error) ?? Self.terminalDraftState(error)
        if let state = terminal { try core.journal.applyStatus(envelope.id, state: state) }
        if error.status == 403 && error.code == "call_conversation_required",
            let failedCallID = saved.callSignal?.callUUID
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
        guard !isInBackground, !closed, ready, !needsReauthentication, !needsDeviceReplacement,
            hasDeliverableOutboxItems()
        else {
            outboxRetryAttempt = 0
            return
        }
        let idx = min(outboxRetryAttempt, Self.outboxRetryDelaysSeconds.count - 1)
        let delaySeconds = Self.outboxRetryDelaysSeconds[idx]
        outboxRetryAttempt = min(outboxRetryAttempt + 1, Self.outboxRetryDelaysSeconds.count - 1)
        outboxRetryTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .milliseconds(Int64((delaySeconds * 1_000).rounded())))
            guard !Task.isCancelled, let self, !self.isInBackground, !self.closed, self.ready else { return }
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
        for id in try core.journal.pendingReceipts() {
            do {
                let status: Status = try await request(
                    "POST", "/v1/messages/\(id.uuidString.lowercased())/receipt", device: core.device)
                if ["delivered", "expired", "unavailable", "identity_changed"].contains(status.state) {
                    try core.journal.receiptAccepted(id)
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
                    try core.journal.receiptAccepted(id)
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
        for id in try groups.pendingReceipts() {
            do {
                let status: Status = try await request(
                    "POST", "/v1/messages/\(id.uuidString.lowercased())/receipt", device: core.device)
                if ["delivered", "expired", "unavailable", "identity_changed"].contains(status.state) {
                    try groups.receiptAccepted(id)
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch let failure as ServiceFailure {
                if needsReauthentication || needsDeviceReplacement || closed {
                    throw failure
                }
                if [400, 403, 404, 410].contains(failure.status) {
                    try groups.receiptAccepted(id)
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
