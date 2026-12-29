import Foundation
import VipiCore

extension ChatSession {
    func recordIdentityChange(_ peer: UUID) throws {
        guard let vault else { return }
        try vault.transaction {
            try vault.put("identity-change", peer.uuidString.lowercased(), Data([1]))
            try EtiquetteHoldStore.clearConversationInTransaction(
                vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
        }
        changedIdentities.insert(peer)
        invalidatePeerTrustDerivedCaches(peer)
        voiceCalls?.terminateCallIfPeer(peer, reason: .failed)
        DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
    }
    func reviewPeerIdentity(_ peer: UUID) async throws -> PeerIdentityChange {
        guard ready, !historyBusy, let core, let vault, !blockedPeers.contains(peer) else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        let key = peer.uuidString.lowercased()
        let id: UUID = try vault.transaction {
            if let bytes = try vault.get("pending-review-claim", key),
                let id = UUID(uuidString: String(decoding: bytes, as: UTF8.self))
            {
                return id
            }
            let id = UUID()
            try vault.put("pending-review-claim", key, Data(id.uuidString.lowercased().utf8))
            return id
        }
        do {
            let value: ClaimedKeys = try await request(
                "POST", "/v1/people/\(key)/keys", body: body(["request_id": id.uuidString.lowercased()]),
                device: core.device)
            return try core.keys.reviewReplacement(peer: peer, requestID: id, response: value)
        } catch let error as ServiceFailure where error.status == 410 || error.code == "recipient_identity_changed" {
            try vault.transaction { try vault.remove("pending-review-claim", key) }
            throw error
        }
    }
    func acceptPeerIdentity(_ candidate: PeerIdentityChange) async throws {
        guard ready, !historyBusy, let core, let vault, !blockedPeers.contains(candidate.response.user_id) else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        let response = candidate.response, key = response.user_id.uuidString.lowercased()
        // Server rechecks the currently active recipient before replaying this
        // exact claim. An expired or displaced preview is never auto-retried.
        let current: ClaimedKeys
        do {
            current = try await request(
                "POST", "/v1/people/\(key)/keys",
                body: body(["request_id": response.request_id.uuidString.lowercased()]), device: core.device)
        } catch let error as ServiceFailure where error.status == 410 || error.code == "recipient_identity_changed" {
            try vault.transaction { try vault.remove("pending-review-claim", key) }
            throw error
        }
        guard ready, !historyBusy, self.core === core, current == response else {
            throw DurableSignalStore.Failure.identityChanged
        }
        _ = try core.keys.establish(
            peer: response.user_id, requestID: response.request_id, response: current, replacing: candidate)
        changedIdentities.remove(response.user_id)
        notice = nil
        try reload()
        await groups?.redistributeSenderKeysAfterPeerRecovery(response.user_id)
        await synchronize()
    }
    func savedFriends(matching query: String) -> [ChatProfile] {
        guard !closed, !needsReauthentication, let account = profile?.id else { return [] }
        var search = query.trimmingCharacters(in: .whitespacesAndNewlines)
        let handleOnly = search.hasPrefix("@")
        if handleOnly { search.removeFirst() }
        return contacts.values.filter { person in
            person.id != account && !blockedPeers.contains(person.id) && !isMessageRequest(person.id)
                && (search.isEmpty
                    || (handleOnly
                        ? BilingualSearchMatcher.matches(query: search, original: person.username, translated: nil)
                        : BilingualSearchMatcher.matchesAcrossFields(
                            query: search, fields: [person.username, person.display_name])))
        }.sorted {
            let order = $0.display_name.localizedStandardCompare($1.display_name)
            return order == .orderedSame ? $0.username < $1.username : order == .orderedAscending
        }
    }

    func isGuestPeer(_ peer: UUID) -> Bool {
        peer != profile?.id && contacts[peer]?.isGuestPeer == true
    }

    func savedFriend(_ peer: UUID, account: UUID) -> ChatProfile? {
        guard !closed, !needsReauthentication, account == profile?.id, account != peer,
            !blockedPeers.contains(peer)
        else { return nil }
        return contacts[peer]
    }

    func find(_ input: String) async throws -> ChatProfile {
        guard ready, !needsReauthentication, let account = profile?.id, let core, let vault else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        guard let username = FriendLookupUsername.normalize(input) else {
            throw ServiceFailure(status: 0, code: "invalid_username")
        }
        let value: ChatProfile = try await request("GET", "/v1/people/" + username, device: core.device)
        guard profile?.id == account, self.vault === vault, !needsReauthentication else { throw CancellationError() }
        guard value.id != account else { throw ServiceFailure(status: 0, code: "own_username") }
        guard !blockedPeers.contains(value.id) else { throw ServiceFailure(status: 0, code: "contact_blocked") }
        try vault.transaction {
            try vault.put("contact", value.id.uuidString.lowercased(), JSONEncoder().encode(value))
            try MessageRequests.markAcceptedInTransaction(vault, peer: value.id)
        }
        contacts[value.id] = value
        acceptedPeers.insert(value.id)
        pendingRequestPeers.remove(value.id)
        return value
    }
    func createInvitation() async throws -> URL {
        struct Created: Decodable {
            let url: URL
            let expires_at: String
        }
        guard let account = profile?.id, ready, !needsReauthentication else { throw CancellationError() }
        do {
            let response: Created = try await request("POST", "/v1/invitations")
            guard profile?.id == account, InvitationContinuation.token(in: response.url) != nil else {
                throw ServiceFailure(status: 0, code: "invalid_response")
            }
            return response.url
        } catch let failure as ServiceFailure {
            // Historical FastAPI has no matching route and returns its default 404.
            let missing = failure.status == 404 && ["service_unavailable", "not_found"].contains(failure.code)
            let disabled = failure.status == 503 && failure.code == "invitations_unavailable"
            guard missing || disabled, let profile, profile.id == account, ready, !needsReauthentication
            else { throw failure }
            let url = URL(string: "https://api.mambovipi.app/invite")!.appendingPathComponent(profile.username)
            guard FriendInvitationLink.username(in: url) == profile.username else { throw failure }
            return url
        }
    }

    func activateInvitation(_ draft: OutgoingInvitation) async throws {
        struct Activated: Decodable { let activated: Bool }
        guard draft.account == userID, ready, !needsReauthentication,
            let token = InvitationContinuation.token(in: draft.url)
        else { throw CancellationError() }
        let result: Activated = try await request(
            "POST", "/v1/invitations/activate", body: body(["token": token, "owner_secret": draft.owner_secret]))
        guard result.activated else { throw ServiceFailure(status: 0, code: "invalid_response") }
    }

    func claimInvitation(_ invite: InvitationContinuation, isCurrent: () -> Bool) async throws -> UUID {
        struct Claimed: Decodable {
            let inviter: ChatProfile?
            let status: String?
        }
        guard invite.owner == userID, let account = profile?.id, ready, !needsReauthentication, let vault,
            isCurrent()
        else { throw CancellationError() }
        let response: Claimed = try await request("POST", "/v1/invitations/claim", body: body(["token": invite.token]))
        guard let peer = response.inviter else {
            throw ServiceFailure(
                status: 202, code: response.status == "awaiting_inviter" ? "awaiting_inviter" : "invalid_response")
        }
        guard profile?.id == account, self.vault === vault, ready, !needsReauthentication, isCurrent()
        else { throw CancellationError() }
        guard peer.id != account else { throw ServiceFailure(status: 0, code: "own_username") }
        guard !blockedPeers.contains(peer.id) else { throw ServiceFailure(status: 0, code: "contact_blocked") }
        try vault.transaction {
            try vault.put("contact", peer.id.uuidString.lowercased(), JSONEncoder().encode(peer))
            try vault.put("invited-thread", peer.id.uuidString.lowercased(), Data([1]))
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer.id)
            try ConversationHistory.ensureThread(vault, peer: peer.id)
        }
        contacts[peer.id] = peer
        acceptedPeers.insert(peer.id)
        pendingRequestPeers.remove(peer.id)
        try reload()
        return peer.id
    }

    func name(_ peer: UUID) -> String {
        contacts[peer]?.display_name ?? importedPeers[peer]?.displayName ?? String(localized: "New conversation")
    }
    static let guestPeerRefreshThrottleSeconds: TimeInterval = 30

    /// Refreshes a currently-marked-guest peer's directory profile at most once per 30s so
    /// in-place guest -> full-account upgrades clear stale badges/usernames promptly without request storms.
    func scheduleGuestProfileRefreshIfNeeded(_ peer: UUID) {
        guard isGuestPeer(peer), !isInBackground, !backgroundGate.isInBackground else { return }
        Task { @MainActor [weak self] in
            guard let self, !self.closed else { return }
            _ = await self.refreshGuestPeerProfileIfDue(peer)
        }
    }

    @discardableResult
    func refreshGuestPeerProfileIfDue(_ peer: UUID, now: Date = Date()) async -> ChatProfile? {
        guard !closed, !isInBackground, !backgroundGate.isInBackground,
            isGuestPeer(peer), !blockedPeers.contains(peer)
        else { return contacts[peer] }
        if let nextAllowed = guestProfileRefreshAfter[peer], now < nextAllowed {
            return contacts[peer]
        }
        guestProfileRefreshAfter[peer] = now.addingTimeInterval(Self.guestPeerRefreshThrottleSeconds)
        let updated = await refreshPeerProfile(peer, force: true)
        if let updated, !updated.isGuestPeer {
            guestProfileRefreshAfter.removeValue(forKey: peer)
        }
        return updated
    }

    @discardableResult
    func refreshPeerProfile(_ peer: UUID, force: Bool = false) async -> ChatProfile? {
        guard !closed, peer != profile?.id, !blockedPeers.contains(peer),
            let core, let vault
        else { return contacts[peer] }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        if !force, contacts[peer] != nil,
            !IdentityOnboardingPolicy.isPeerContactStale(lastFetchedAtMs: contactFetchedAtMs[peer], nowMs: nowMs)
        {
            return contacts[peer]
        }
        do {
            let value: ChatProfile = try await request(
                "GET", "/v1/people/by-id/" + peer.uuidString.lowercased(), device: core.device)
            guard value.id == peer, value.id != profile?.id,
                IdentityOnboardingPolicy.isValidPeerProfile(
                    username: value.username, displayName: value.display_name)
            else { return contacts[peer] }
            let stampedMs = Int64(Date().timeIntervalSince1970 * 1_000)
            let key = peer.uuidString.lowercased()
            let encoded = try JSONEncoder().encode(value)
            try vault.transaction {
                try vault.put("contact", key, encoded)
                try vault.put("contact-fetched-at", key, Data(String(stampedMs).utf8))
            }
            if !closed {
                let previous = contacts[peer]
                contactFetchedAtMs[peer] = stampedMs
                contacts[peer] = value
                if !value.isGuestPeer {
                    guestProfileRefreshAfter.removeValue(forKey: peer)
                }
                if previous != value {
                    revision += 1
                }
            }
            return value
        } catch is CancellationError {
            return contacts[peer]
        } catch {
            return contacts[peer]
        }
    }

    /// Display metadata is not a Signal identity assertion. One bounded pass
    /// follows a completed inbox sync; offline and deleted peers retain history.
    /// Also refreshes known contacts whose cached profile exceeds the 24-hour TTL
    /// and currently-marked-guest peers (throttled per peer to detect account claims).
    func resolveUnknownNames() async throws {
        guard let core, let vault else { return }
        let now = Date()
        let nowMs = Int64(now.timeIntervalSince1970 * 1_000)
        let knownGroupPeers = groups?.groups.flatMap { $0.members.map(\.id) } ?? []
        let allPeers = Array(Set(threads.map(\.peer) + knownGroupPeers + Array(contacts.keys)))
        let unknown = allPeers.filter {
            $0 != profile?.id && contacts[$0] == nil && !blockedPeers.contains($0)
                && (nameLookupAfter[$0] ?? .distantPast) <= now
        }
        let guestRefresh = allPeers.filter {
            $0 != profile?.id && isGuestPeer($0) && !blockedPeers.contains($0)
                && (guestProfileRefreshAfter[$0] ?? .distantPast) <= now
        }
        let stale = allPeers.filter {
            $0 != profile?.id && contacts[$0] != nil && !blockedPeers.contains($0)
                && (nameLookupAfter[$0] ?? .distantPast) <= now
                && IdentityOnboardingPolicy.isPeerContactStale(
                    lastFetchedAtMs: contactFetchedAtMs[$0], nowMs: nowMs)
        }
        var seenCandidates = Set<UUID>()
        let candidates = (unknown + guestRefresh + stale)
            .filter { seenCandidates.insert($0).inserted }
            .prefix(20)
        for peer in candidates {
            if isGuestPeer(peer) {
                guestProfileRefreshAfter[peer] = now.addingTimeInterval(Self.guestPeerRefreshThrottleSeconds)
            } else {
                nameLookupAfter[peer] = now.addingTimeInterval(300)
            }
            do {
                let value: ChatProfile = try await request(
                    "GET", "/v1/people/by-id/" + peer.uuidString.lowercased(), device: core.device)
                guard value.id == peer, value.id != profile?.id,
                    IdentityOnboardingPolicy.isValidPeerProfile(
                        username: value.username, displayName: value.display_name)
                else { continue }
                let stampedMs = Int64(Date().timeIntervalSince1970 * 1_000)
                let key = peer.uuidString.lowercased()
                try vault.transaction {
                    try vault.put("contact", key, JSONEncoder().encode(value))
                    try vault.put("contact-fetched-at", key, Data(String(stampedMs).utf8))
                }
                let previous = contacts[peer]
                contactFetchedAtMs[peer] = stampedMs
                contacts[peer] = value
                if !value.isGuestPeer {
                    guestProfileRefreshAfter.removeValue(forKey: peer)
                }
                if previous != value {
                    revision += 1
                }
            } catch is CancellationError { throw CancellationError() } catch let error as ServiceFailure
                where error.status == 404
            {
                nameLookupAfter[peer] = now.addingTimeInterval(3600)
                guestProfileRefreshAfter[peer] = now.addingTimeInterval(3600)
            } catch { break }
        }
    }
    func report(peer: UUID, message: ChatItem?, reason: HumanReportReason) async throws {
        guard ready, let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        let saved = try HumanReportStore.prepare(vault: vault, peer: peer, message: message, reason: reason)
        try await submitReport(saved)
    }
    func report(peer: UUID, groupMessage: GroupMessage, reason: HumanReportReason) async throws {
        guard ready, let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        let saved = try HumanReportStore.prepareGroupMessage(
            vault: vault, peer: peer, message: groupMessage, reason: reason)
        try await submitReport(saved)
    }
    private func submitReport(_ report: SavedHumanReport) async throws {
        guard ready, let core, let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        if report.reported { return }
        let reply: HumanReportReply = try await request(
            "POST", "/v1/reports", body: JSONEncoder().encode(report.body), device: core.device)
        guard reply.reported, reply.report_id == report.body.report_id else {
            throw ServiceFailure(status: 0, code: "invalid_report_response")
        }
        try HumanReportStore.complete(vault: vault, report: report)
    }
    func refreshBlock(_ peer: UUID) async throws {
        guard let core else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        guard !changingBlocks.contains(peer) else { return }
        let version = blockVersions[peer, default: 0]
        let value: BlockStatus = try await request(
            "GET", "/v1/blocks/" + peer.uuidString.lowercased(), device: core.device)
        guard version == blockVersions[peer, default: 0], !changingBlocks.contains(peer) else { return }
        try recordBlock(value.blocked, peer: peer)
    }
    func setBlocked(_ blocked: Bool, peer: UUID) async throws {
        guard ready, let core else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        guard changingBlocks.insert(peer).inserted else { throw ServiceFailure(status: 0, code: "block_in_progress") }
        blockVersions[peer, default: 0] += 1
        defer { changingBlocks.remove(peer) }
        let value: BlockStatus = try await request(
            "PUT", "/v1/blocks/" + peer.uuidString.lowercased(), body: body(["blocked": blocked]), device: core.device)
        guard value.blocked == blocked else { throw ServiceFailure(status: 0, code: "invalid_block_response") }
        try recordBlock(blocked, peer: peer)
    }
    static let maxBatchBlockUserIDs = 100

    struct BatchBlockRequest: Encodable, Sendable {
        let user_ids: [String]
    }

    struct BatchBlockResult: Decodable, Equatable, Sendable {
        let blocked: [UUID]
        let unavailable: [UUID]
        let skipped_self: [UUID]

        private enum CodingKeys: String, CodingKey {
            case blocked, unavailable, skipped_self
        }

        init(blocked: [UUID], unavailable: [UUID], skipped_self: [UUID]) {
            self.blocked = blocked
            self.unavailable = unavailable
            self.skipped_self = skipped_self
        }

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            blocked = try c.decodeIfPresent([UUID].self, forKey: .blocked) ?? []
            unavailable = try c.decodeIfPresent([UUID].self, forKey: .unavailable) ?? []
            skipped_self = try c.decodeIfPresent([UUID].self, forKey: .skipped_self) ?? []
        }
    }

    /// Blocks up to 100 peers per `POST /v1/blocks/batch` request, handles `unavailable` expired
    /// no-account peers gracefully, commits local block (+ optional chat deletion) in a single
    /// off-main batched O(M) vault transaction, and refreshes `groups` once at the end.
    @discardableResult
    func blockPeersBatch(_ peers: [UUID], deleteLocalChats: Bool) async throws -> BatchBlockResult {
        guard ready, !closed, !isInBackground, !backgroundGate.isInBackground, let core, let vault else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        if deleteLocalChats && historyBusy {
            throw ServiceFailure(status: 0, code: "history_busy")
        }
        let selfID = profile?.id
        let uniquePeers = Array(Set(peers.filter { $0 != selfID }))
            .sorted { $0.uuidString.lowercased() < $1.uuidString.lowercased() }
        guard !uniquePeers.isEmpty else {
            return BatchBlockResult(blocked: [], unavailable: [], skipped_self: [])
        }
        guard uniquePeers.allSatisfy({ !changingBlocks.contains($0) }) else {
            throw ServiceFailure(status: 0, code: "block_in_progress")
        }
        for peer in uniquePeers {
            changingBlocks.insert(peer)
            blockVersions[peer, default: 0] += 1
        }
        defer {
            for peer in uniquePeers {
                changingBlocks.remove(peer)
            }
        }
        var allBlocked: [UUID] = []
        var allUnavailable: [UUID] = []
        var allSkippedSelf: [UUID] = []
        var useLegacySinglePUT = false
        let encoder = JSONEncoder()
        do {
            for start in stride(from: 0, to: uniquePeers.count, by: Self.maxBatchBlockUserIDs) {
                try Task.checkCancellation()
                guard !closed, !isInBackground, !backgroundGate.isInBackground else {
                    throw CancellationError()
                }
                let end = min(start + Self.maxBatchBlockUserIDs, uniquePeers.count)
                let chunk = Array(uniquePeers[start..<end])
                if !useLegacySinglePUT {
                    do {
                        let payload = try encoder.encode(
                            BatchBlockRequest(user_ids: chunk.map { $0.uuidString.lowercased() })
                        )
                        let response: BatchBlockResult = try await request(
                            "POST", "/v1/blocks/batch", body: payload, device: core.device
                        )
                        allBlocked.append(contentsOf: response.blocked)
                        allUnavailable.append(contentsOf: response.unavailable)
                        allSkippedSelf.append(contentsOf: response.skipped_self)
                        continue
                    } catch let failure as ServiceFailure where failure.status == 404 || failure.status == 405 {
                        useLegacySinglePUT = true
                    }
                }
                try await blockPeersLegacySinglePUT(
                    chunk,
                    device: core.device,
                    blocked: &allBlocked,
                    unavailable: &allUnavailable
                )
            }
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            // Preserve local consistency for peers already confirmed server-side before surfacing the error.
            let committedTargets = Set(allBlocked + allUnavailable).subtracting(selfID.map { [$0] } ?? [])
            if !committedTargets.isEmpty && !closed && !isInBackground && !backgroundGate.isInBackground {
                try? await applyBatchBlockLocally(
                    blockedSet: committedTargets,
                    deleteSet: [],
                    vault: vault
                )
            }
            throw error
        }
        let blockedSet = Set(allBlocked.filter { $0 != selfID })
        let unavailableSet = Set(allUnavailable.filter { $0 != selfID })
        let localBlockTargets = blockedSet.union(unavailableSet)
        let deleteSet = deleteLocalChats ? localBlockTargets : Set<UUID>()
        guard !localBlockTargets.isEmpty || !deleteSet.isEmpty else {
            return BatchBlockResult(
                blocked: allBlocked, unavailable: allUnavailable, skipped_self: allSkippedSelf
            )
        }
        try await applyBatchBlockLocally(
            blockedSet: localBlockTargets,
            deleteSet: deleteSet,
            vault: vault
        )
        return BatchBlockResult(
            blocked: allBlocked, unavailable: allUnavailable, skipped_self: allSkippedSelf
        )
    }

    private func blockPeersLegacySinglePUT(
        _ chunk: [UUID],
        device: DeviceCredential,
        blocked: inout [UUID],
        unavailable: inout [UUID]
    ) async throws {
        for peer in chunk {
            try Task.checkCancellation()
            guard !closed, !isInBackground, !backgroundGate.isInBackground else {
                throw CancellationError()
            }
            do {
                let value: BlockStatus = try await request(
                    "PUT", "/v1/blocks/" + peer.uuidString.lowercased(),
                    body: body(["blocked": true]), device: device
                )
                guard value.blocked else { throw ServiceFailure(status: 0, code: "invalid_block_response") }
                blocked.append(peer)
            } catch let failure as ServiceFailure where failure.status == 404 || failure.status == 410 {
                unavailable.append(peer)
            }
        }
    }

    private func applyBatchBlockLocally(
        blockedSet: Set<UUID>,
        deleteSet: Set<UUID>,
        vault: MessageVault
    ) async throws {
        guard !closed, !isInBackground, !backgroundGate.isInBackground, self.vault === vault else {
            throw CancellationError()
        }
        let keepContacts = Set(deleteSet.filter { isActiveGroupMember($0) })
        let gate = backgroundGate
        let runner = vaultWork
        let generation = runner.currentGeneration
        let outcome = try await runner.run(expectedGeneration: generation) {
            let shouldAbort: () -> Bool = {
                gate.isInBackground || runner.isClosed || runner.currentGeneration != generation
            }
            return try MessageRequests.blockAndDeleteBatch(
                vault,
                blockedPeers: blockedSet,
                deletePeers: deleteSet,
                removeContact: { !keepContacts.contains($0) },
                shouldAbort: shouldAbort
            )
        }
        guard !closed, !isInBackground, !gate.isInBackground, self.vault === vault else { return }
        if !outcome.cancelledSnoozeIDs.isEmpty {
            CallMeSnoozeScheduler.cancel(identifiers: outcome.cancelledSnoozeIDs)
        }
        if !outcome.cancelledReminderIDs.isEmpty {
            MessageReminderScheduler.cancel(identifiers: outcome.cancelledReminderIDs)
        }
        for peer in blockedSet {
            blockedPeers.insert(peer)
            pendingRequestPeers.remove(peer)
            invalidatePeerTrustDerivedCaches(peer)
            voiceCalls?.terminateCallIfPeer(peer, reason: .failed)
            DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
        }
        if !blockedSet.isEmpty {
            for group in groups?.groups ?? [] where group.isV2 {
                for member in group.members where blockedSet.contains(member.user_id) {
                    try? groups?.v2.senderKeys.markRotationNeeded(
                        groupID: group.id, removedUserID: member.user_id, clearInboundSenderKey: true
                    )
                }
            }
        }
        if !deleteSet.isEmpty {
            try finishBatchConversationDeletion(
                peers: deleteSet, vault: vault, keepContacts: keepContacts, deletedByPeer: outcome.deleted
            )
        } else {
            try reload()
            scheduleBadgeReconciliation()
        }
        if !blockedSet.isEmpty, !isInBackground, !gate.isInBackground, let groups {
            await groups.refresh()
        }
    }

    func recordBlock(_ blocked: Bool, peer: UUID) throws {
        guard let core else { return }
        _ = try core.journal.setBlocked(blocked, peer: peer)
        if blocked {
            blockedPeers.insert(peer)
            pendingRequestPeers.remove(peer)
            invalidatePeerTrustDerivedCaches(peer)
            voiceCalls?.terminateCallIfPeer(peer, reason: .failed)
            DeferredAlertScheduler.cancelForDirect(account: core.journal.vault.account, peer: peer)
            for group in groups?.groups ?? [] where group.isV2 && group.members.contains(where: { $0.user_id == peer })
            {
                try? groups?.v2.senderKeys.markRotationNeeded(
                    groupID: group.id, removedUserID: peer, clearInboundSenderKey: true)
            }
        } else {
            blockedPeers.remove(peer)
        }
        if groups != nil {
            Task { @MainActor [weak self] in
                await self?.groups?.refresh()
            }
        }
        try reload()
    }
    func securityNumber(_ peer: UUID) throws -> SecurityNumber? {
        guard let core else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        return try core.securityNumber(peer: peer)
    }
    func setIdentityVerified(_ verified: Bool, peer: UUID, compared: SecurityNumber) throws {
        guard let core else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        try core.setIdentityVerified(verified, peer: peer, compared: compared)
        if verified {
            changedIdentities.remove(peer)
        }
        revision += 1
    }
    func claimReplyNotificationInvitation() -> Bool {
        guard !closed, let vault, profile != nil else { return false }
        return
            (try? vault.transaction {
                let key = "reply-notification-invitation-v1"
                guard try vault.get("local", key) == nil else { return false }
                try vault.put("local", key, Data([1]))
                return true
            }) ?? false
    }
}
