import Foundation
import VipiCore
#if !VIPI_NOTIFICATION_EXTENSION
import UserNotifications
#endif

/// Ownership: Vault-backed state store, trust gating, intelligent auto-clearing, and urgent
/// anti-spam guard for 1:1 `"Call Me"` callback pings (`kind = "call-me-active"`).
/// Threading: Core vault operations run synchronously inside `MessageVault` transactions.
/// Security: Strictly blocked on unaccepted Message Requests (`!isTrusted`), blocked peers,
/// and pending identity-change reviews; atomically purged on delete/block/account erase.
enum CallMeStore {
    static let activeKind = "call-me-active"
    static let urgentCooldownKind = "call-me-urgent-ts"
    /// Hard 24-hour upper bound on incoming Call-Me TTL (prevents `Int64.max` sticky-banner DoS).
    static let maxTTLMs: Int64 = 86_400_000

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    private static func peerKey(_ id: UUID) -> String { id.uuidString.lowercased() }
    private static func recordKey(peerKey: String, pingID: String) -> String {
        "\(peerKey.lowercased())/\(pingID.lowercased())"
    }

    // MARK: - Receive & Send Transitions

    @discardableResult
    static func receiveInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        payload rawPayload: CallMePayload,
        createdAt: Int64,
        now: Int64
    ) throws -> CallMeActiveRecord? {
        guard peer != vault.account, let payload = rawPayload.validated() else { return nil }
        let pKey = peerKey(peer)
        guard try vault.get("blocked", pKey) == nil,
            !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: pKey)),
            try MessageRequests.isTrustedInTransaction(vault, peer: peer)
        else { return nil }

        let key = recordKey(peerKey: pKey, pingID: payload.id)
        switch payload.action {
        case .request:
            let (sum, overflow) = now.addingReportingOverflow(Self.maxTTLMs)
            let maxAllowedExpiry = overflow ? Int64.max : sum
            let clampedExpiresAt = min(payload.expiresAtMs, maxAllowedExpiry)
            guard now < clampedExpiresAt else {
                try vault.remove(activeKind, key)
                #if !VIPI_NOTIFICATION_EXTENSION
                CallMeSnoozeScheduler.cancel(identifiers: [
                    CallMeActiveRecord.snoozeNotificationIdentifier(
                        account: vault.account, peerKey: pKey, pingID: payload.id)
                ])
                #endif
                return nil
            }
            let clampedPayload = CallMePayload(
                version: payload.version,
                id: payload.id,
                action: payload.action,
                urgency: payload.urgency,
                window: payload.window,
                delayMin: payload.delayMin,
                expiresAtMs: clampedExpiresAt,
                topic: payload.topic
            )
            // Enforce at most 1 active incoming Call-Me slot per peer (defeating Hydra queue DoS).
            let replacedSnoozeIDs = try removeOtherIncomingPingsInTransaction(
                vault, peerKey: pKey, keepingKey: key)
            #if !VIPI_NOTIFICATION_EXTENSION
            if !replacedSnoozeIDs.isEmpty {
                CallMeSnoozeScheduler.cancel(identifiers: replacedSnoozeIDs)
            }
            #endif
            let record = CallMeActiveRecord(
                payload: clampedPayload,
                peerID: pKey,
                outgoing: false,
                createdAtMs: createdAt
            )
            try vault.put(activeKind, key, encoder.encode(record))
            return record

        case .cancel, .resolved:
            try vault.remove(activeKind, key)
            #if !VIPI_NOTIFICATION_EXTENSION
            CallMeSnoozeScheduler.cancel(identifiers: [
                CallMeActiveRecord.snoozeNotificationIdentifier(
                    account: vault.account, peerKey: pKey, pingID: payload.id)
            ])
            #endif
            return nil

        case .ack:
            #if !VIPI_NOTIFICATION_EXTENSION
            CallMeSnoozeScheduler.cancel(identifiers: [
                CallMeActiveRecord.snoozeNotificationIdentifier(
                    account: vault.account, peerKey: pKey, pingID: payload.id)
            ])
            #endif
            if let bytes = try vault.get(activeKind, key),
                var existing = try? decoder.decode(CallMeActiveRecord.self, from: bytes)
            {
                existing.acknowledgedAtMs = now
                try vault.remove(activeKind, key)
                return existing
            }
            return nil
        }
    }

    private static func removeOtherIncomingPingsInTransaction(
        _ vault: MessageVault,
        peerKey: String,
        keepingKey: String
    ) throws -> [String] {
        let prefix = peerKey + "/"
        var cancelledIDs: [String] = []
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(activeKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for existingKey in page where existingKey != keepingKey {
                guard let raw = try vault.get(activeKind, existingKey),
                    let existing = try? decoder.decode(CallMeActiveRecord.self, from: raw)
                else {
                    try vault.remove(activeKind, existingKey)
                    continue
                }
                if !existing.outgoing {
                    let pingID = String(existingKey.dropFirst(prefix.count))
                    cancelledIDs.append(
                        CallMeActiveRecord.snoozeNotificationIdentifier(
                            account: vault.account, peerKey: peerKey, pingID: pingID)
                    )
                    try vault.remove(activeKind, existingKey)
                }
            }
            if page.count < 100 { break }
            before = page.last
        }
        return cancelledIDs
    }

    static func recordOutgoingInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        payload rawPayload: CallMePayload,
        createdAt: Int64,
        now: Int64
    ) throws {
        guard peer != vault.account, let payload = rawPayload.validated() else { return }
        let pKey = peerKey(peer)
        guard try vault.get("blocked", pKey) == nil,
            !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: pKey)),
            try MessageRequests.isTrustedInTransaction(vault, peer: peer)
        else { return }

        let key = recordKey(peerKey: pKey, pingID: payload.id)
        switch payload.action {
        case .request:
            guard !payload.isExpired(at: now) else { return }
            let record = CallMeActiveRecord(
                payload: payload,
                peerID: pKey,
                outgoing: true,
                createdAtMs: createdAt
            )
            try vault.put(activeKind, key, encoder.encode(record))
            if payload.urgency == .urgent {
                try vault.put(urgentCooldownKind, pKey, Data(String(now).utf8))
            }

        case .cancel, .resolved, .ack:
            try vault.remove(activeKind, key)
        }
    }

    // MARK: - Urgent Rate Limiting (1 per peer per 30 min)

    static func canSendUrgentInTransaction(_ vault: MessageVault, peer: UUID, now: Int64) throws -> Bool {
        let pKey = peerKey(peer)
        guard let bytes = try vault.get(urgentCooldownKind, pKey),
            let lastMs = Int64(String(decoding: bytes, as: UTF8.self))
        else { return true }
        return now - lastMs >= CallMePayload.urgentCooldownMs
    }

    static func canSendUrgent(in vault: MessageVault, peer: UUID, now: Int64 = currentEpochMs()) -> Bool {
        (try? vault.readTransaction { try canSendUrgentInTransaction(vault, peer: peer, now: now) }) ?? true
    }

    // MARK: - Active Ping Lookup & Auto-Clearing

    /// Pure read-only lookup for the most recent actionable `"Call Me"` ping (safe under WAL readTransaction).
    static func readActivePing(
        in vault: MessageVault,
        peer: UUID,
        now: Int64 = currentEpochMs(),
        includeSnoozed: Bool = false
    ) -> CallMeActiveRecord? {
        (try? vault.readTransaction {
            try selectActivePingInReadTransaction(vault, peer: peer, now: now, includeSnoozed: includeSnoozed)
        }) ?? nil
    }

    /// Pure read-only batch lookup for inbox rows (single `BEGIN DEFERRED` transaction, zero writes).
    static func readActivePings(
        in vault: MessageVault,
        peers: [UUID],
        now: Int64 = currentEpochMs(),
        includeSnoozed: Bool = false
    ) -> [UUID: CallMeActiveRecord] {
        guard !peers.isEmpty else { return [:] }
        return
            (try? vault.readTransaction {
                var result: [UUID: CallMeActiveRecord] = [:]
                for peer in peers {
                    if let record = try selectActivePingInReadTransaction(
                        vault, peer: peer, now: now, includeSnoozed: includeSnoozed)
                    {
                        result[peer] = record
                    }
                }
                return result
            }) ?? [:]
    }

    private static func selectActivePingInReadTransaction(
        _ vault: MessageVault,
        peer: UUID,
        now: Int64,
        includeSnoozed: Bool
    ) throws -> CallMeActiveRecord? {
        guard peer != vault.account else { return nil }
        let pKey = peerKey(peer)
        guard try vault.get("blocked", pKey) == nil,
            !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: pKey)),
            try MessageRequests.isTrustedInTransaction(vault, peer: peer)
        else { return nil }
        let prefix = pKey + "/"
        var candidates: [CallMeActiveRecord] = []
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(activeKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page {
                guard let raw = try vault.get(activeKind, key),
                    let record = try? decoder.decode(CallMeActiveRecord.self, from: raw),
                    !record.isTerminal(at: now),
                    record.isActionable(at: now, includeSnoozed: includeSnoozed)
                else { continue }
                candidates.append(record)
            }
            if page.count < 100 { break }
            before = page.last
        }
        return candidates.max { lhs, rhs in
            if lhs.outgoing != rhs.outgoing { return lhs.outgoing }
            return (lhs.createdAtMs, lhs.payload.id) < (rhs.createdAtMs, rhs.payload.id)
        }
    }

    /// Returns the most recent actionable `"Call Me"` ping for `peer`, automatically pruning any
    /// expired (`now >= expires_at_ms`) or terminal records. Strictly blocked on untrusted peers.
    static func activePing(
        in vault: MessageVault,
        peer: UUID,
        now: Int64 = currentEpochMs(),
        includeSnoozed: Bool = false
    ) -> CallMeActiveRecord? {
        (try? vault.transaction {
            try activePingInTransaction(vault, peer: peer, now: now, includeSnoozed: includeSnoozed)
        }) ?? nil
    }

    static func activePingInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        now: Int64 = currentEpochMs(),
        includeSnoozed: Bool = false
    ) throws -> CallMeActiveRecord? {
        guard peer != vault.account else { return nil }
        let pKey = peerKey(peer)
        guard try vault.get("blocked", pKey) == nil,
            !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: pKey)),
            try MessageRequests.isTrustedInTransaction(vault, peer: peer)
        else { return nil }

        let prefix = pKey + "/"
        var candidates: [CallMeActiveRecord] = []
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(activeKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page {
                guard let raw = try vault.get(activeKind, key),
                    let record = try? decoder.decode(CallMeActiveRecord.self, from: raw)
                else {
                    try vault.remove(activeKind, key)
                    continue
                }
                if record.isTerminal(at: now) {
                    try vault.remove(activeKind, key)
                    continue
                }
                if record.isActionable(at: now, includeSnoozed: includeSnoozed) {
                    candidates.append(record)
                }
            }
            if page.count < 100 { break }
            before = page.last
        }

        // Prefer incoming actionable requests over outgoing, then newest created timestamp.
        return candidates.max { lhs, rhs in
            if lhs.outgoing != rhs.outgoing { return lhs.outgoing }
            return (lhs.createdAtMs, lhs.payload.id) < (rhs.createdAtMs, rhs.payload.id)
        }
    }

    /// Snoozes an incoming active `"Call Me"` ping locally for `minutes` (default 30m).
    @discardableResult
    static func snooze(
        in vault: MessageVault,
        peer: UUID,
        pingID: String,
        minutes: Int = CallMePayload.defaultSnoozeMinutes,
        now: Int64 = currentEpochMs()
    ) throws -> CallMeActiveRecord? {
        try vault.transaction {
            let key = recordKey(peerKey: peerKey(peer), pingID: pingID)
            guard let raw = try vault.get(activeKind, key),
                var record = try? decoder.decode(CallMeActiveRecord.self, from: raw),
                !record.isTerminal(at: now)
            else { return nil }
            let snoozeMs = Int64(max(1, minutes)) * 60 * 1000
            record.snoozedUntilMs = now + snoozeMs
            try vault.put(activeKind, key, encoder.encode(record))
            return record
        }
    }

    /// Auto-clears all active `"Call Me"` records for `peerKey` when a call connects (Phase 6C hook).
    /// Returns the snooze notification identifiers that should be cancelled.
    @discardableResult
    static func resolveOnCallConnected(
        vault: MessageVault,
        peerKey rawPeerKey: String,
        now: Int64 = currentEpochMs()
    ) throws -> [String] {
        _ = now
        let normalizedPeerKey = rawPeerKey.lowercased()
        return try vault.transaction {
            try clearPeerPingsInTransaction(vault, peerKey: normalizedPeerKey)
        }
    }

    @discardableResult
    static func resolveOnCallConnected(
        vault: MessageVault,
        peer: UUID,
        now: Int64 = currentEpochMs()
    ) throws -> [String] {
        try resolveOnCallConnected(vault: vault, peerKey: peerKey(peer), now: now)
    }

    // MARK: - Atomic Cleanup

    @discardableResult
    static func purgeDirectInTransaction(_ vault: MessageVault, peer: UUID) throws -> [String] {
        let pKey = peerKey(peer)
        try vault.remove(urgentCooldownKind, pKey)
        return try clearPeerPingsInTransaction(vault, peerKey: pKey)
    }

    private static func clearPeerPingsInTransaction(_ vault: MessageVault, peerKey: String) throws -> [String] {
        let prefix = peerKey + "/"
        var cancelledNotificationIDs: [String] = []
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(activeKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page {
                let pingID = String(key.dropFirst(prefix.count))
                cancelledNotificationIDs.append(
                    CallMeActiveRecord.snoozeNotificationIdentifier(
                        account: vault.account,
                        peerKey: peerKey,
                        pingID: pingID
                    )
                )
                try vault.remove(activeKind, key)
            }
            if page.count < 100 { break }
            before = page.last
        }
        return cancelledNotificationIDs
    }

    private static func currentEpochMs() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000)
    }
}

#if !VIPI_NOTIFICATION_EXTENSION
/// 100% local `UNUserNotificationCenter` scheduler for `"Call Me"` 30-minute snooze reminders.
/// Never leaks peer names, handles, or callback topics onto the lock screen.
enum CallMeSnoozeScheduler {
    static let notificationKind = "call_me_snooze"

    enum Outcome: Equatable, Sendable {
        case scheduled(identifier: String)
        case permissionDenied
    }

    static func scheduleSnooze(
        account: UUID,
        peer: UUID,
        pingID: String,
        minutes: Int = CallMePayload.defaultSnoozeMinutes,
        center: any LocalReminderNotificationCenter = SystemLocalReminderNotificationCenter()
    ) async throws -> Outcome {
        let status = await center.authorizationStatus()
        switch status {
        case .authorized, .provisional, .ephemeral:
            break
        case .notDetermined:
            let granted = try await center.requestAlertAndSoundAuthorization()
            guard granted else { return .permissionDenied }
        case .denied:
            return .permissionDenied
        @unknown default:
            return .permissionDenied
        }

        let peerKey = peer.uuidString.lowercased()
        let identifier = CallMeActiveRecord.snoozeNotificationIdentifier(
            account: account,
            peerKey: peerKey,
            pingID: pingID
        )
        let content = UNMutableNotificationContent()
        content.title = String(localized: "Vipi")
        content.body = String(localized: "Callback reminder · Tap to return to chat")
        content.sound = VipiDefaultNotificationSound.notificationSound(isReply: false, messageId: nil)
        content.userInfo = [
            "kind": notificationKind,
            "local_account": account.uuidString.lowercased(),
            "local_peer": peerKey,
            "local_ping_id": pingID.lowercased()
        ]
        let trigger = UNTimeIntervalNotificationTrigger(
            timeInterval: TimeInterval(max(60, minutes * 60)),
            repeats: false
        )
        let request = UNNotificationRequest(identifier: identifier, content: content, trigger: trigger)
        center.removePendingRequests(withIdentifiers: [identifier])
        try await center.add(request)
        return .scheduled(identifier: identifier)
    }

    static func cancel(
        identifiers: [String],
        center: any LocalReminderNotificationCenter = SystemLocalReminderNotificationCenter()
    ) {
        guard !identifiers.isEmpty else { return }
        center.removePendingRequests(withIdentifiers: identifiers)
        center.removeDeliveredNotifications(withIdentifiers: identifiers)
    }

    static func cancelAll(
        forAccount account: UUID,
        center: any LocalReminderNotificationCenter = SystemLocalReminderNotificationCenter()
    ) async {
        let prefix = CallMeActiveRecord.snoozeAccountPrefix(account: account)
        let pending = await center.pendingRequestIdentifiers(withPrefix: prefix)
        cancel(identifiers: pending, center: center)
    }
}

extension ChatSession {
    /// Pure in-memory lookup for inbox rows (zero vault transactions inside `View.body`).
    func activeCallMeRecord(for peer: UUID, now: Int64? = nil) -> CallMeActiveRecord? {
        _ = revision
        let trustedInMemory =
            (acceptedPeers.contains(peer) || peer == profile?.id) && !pendingRequestPeers.contains(peer)
        guard !closed, trustedInMemory, !blockedPeers.contains(peer), !changedIdentities.contains(peer),
            let record = activeCallMePings[peer]
        else { return nil }
        let checkNow = now ?? self.now
        guard !record.isTerminal(at: checkNow), record.isActionable(at: checkNow) else { return nil }
        return record
    }

    /// Precomputes active `"Call Me"` badges off `@MainActor` via `vaultWork` (read-only).
    func refreshActiveCallMePings(for peers: [UUID]? = nil, now: Int64? = nil) async {
        guard !closed, let vault else {
            activeCallMePings = [:]
            return
        }
        let ownID = profile?.id
        let candidatePeers = (peers ?? acceptedThreads.map(\.peer)).filter { peer in
            let trustedInMemory = (acceptedPeers.contains(peer) || peer == ownID) && !pendingRequestPeers.contains(peer)
            return trustedInMemory && !blockedPeers.contains(peer) && !changedIdentities.contains(peer)
        }
        guard !candidatePeers.isEmpty else {
            activeCallMePings = [:]
            return
        }
        let effectiveNow = now ?? self.now
        let runner = vaultWork
        let generation = runner.currentGeneration
        let loaded = try? await runner.run(expectedGeneration: generation) { () -> [UUID: CallMeActiveRecord] in
            guard !runner.isClosed, runner.currentGeneration == generation else { throw CancellationError() }
            return CallMeStore.readActivePings(in: vault, peers: candidatePeers, now: effectiveNow)
        }
        guard !Task.isCancelled, !closed, self.vault === vault, runner.currentGeneration == generation,
            let loaded
        else { return }
        activeCallMePings = loaded.filter { peer, record in
            let trustedInMemory =
                (acceptedPeers.contains(peer) || peer == profile?.id) && !pendingRequestPeers.contains(peer)
            return trustedInMemory && !blockedPeers.contains(peer) && !changedIdentities.contains(peer)
                && !record.isTerminal(at: self.now) && record.isActionable(at: self.now)
        }
    }

    func activeCallMePing(for peer: UUID, now: Int64? = nil) -> CallMeActiveRecord? {
        _ = revision
        guard !closed, !blockedPeers.contains(peer), !changedIdentities.contains(peer),
            isTrustedLive(peer), let vault
        else { return nil }
        return CallMeStore.readActivePing(in: vault, peer: peer, now: now ?? self.now)
    }

    @discardableResult
    func sendCallMe(
        peer: UUID,
        payload: CallMePayload
    ) throws -> UUID {
        guard isTrustedLive(peer) else {
            throw ServiceFailure(status: 0, code: "message_request_not_accepted")
        }
        guard let validated = payload.validated() else {
            throw MessageJournal.Failure.invalidMessage
        }
        if validated.action == .request, validated.urgency == .urgent, let vault,
            !CallMeStore.canSendUrgent(in: vault, peer: peer, now: now)
        {
            throw ServiceFailure(status: 429, code: "call_me_urgent_cooldown")
        }
        if validated.action == .resolved || validated.action == .cancel || validated.action == .ack,
            let vault
        {
            let snoozeID = CallMeActiveRecord.snoozeNotificationIdentifier(
                account: vault.account,
                peerKey: peer.uuidString.lowercased(),
                pingID: validated.id
            )
            CallMeSnoozeScheduler.cancel(identifiers: [snoozeID])
        }
        return try send(
            validated.fallbackText(),
            peer: peer,
            silent: validated.shouldSendSilently,
            callMe: validated
        )
    }
}
#endif
