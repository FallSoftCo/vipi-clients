import CryptoKit
import Foundation
import LibSignalClient
import os

/// Signal-iOS-style inline delivery receipt flush & group-invite enrichment for the NSE.
///
/// Strictly preserves Vipi's zero-SQLite-during-network invariant: every `MessageVault` handle is
/// opened, read/written, and closed **before** any `URLSession` request is issued.
enum NotificationServiceReceiptFlush {
    static let minimumRemainingBudgetSeconds: TimeInterval = 4.0
    static let maxRequestTimeoutSeconds: TimeInterval = 3.0
    static let maxResourceTimeoutSeconds: TimeInterval = 3.5
    static let maxBatchReceiptIDs = 64
    private static let maxResponseBytes = 256_000
    private static let terminalReceiptStates: Set<String> = [
        "delivered", "expired", "unavailable", "identity_changed"
    ]
    private static let permanentHTTPStatuses: Set<Int> = [400, 403, 404, 409, 410]
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "nse-receipts")

    struct FlushOutcome: Equatable, Sendable {
        let skippedForBudget: Bool
        let sealedSent: Int
        let sealedFailed: Int
        let serverAcked: Int
    }

    struct GroupInviteEnrichment: Equatable, Sendable {
        let body: String
        let invitationID: UUID?
        let decryptedTitle: Bool
    }

    static func makeBoundedSession() -> URLSession {
        NotificationServiceProcessor.makeBoundedSession(
            requestTimeout: maxRequestTimeoutSeconds,
            resourceTimeout: maxResourceTimeoutSeconds
        )
    }

    static func apiURL(for endpoint: URL, path: String) -> URL {
        URL(string: path, relativeTo: endpoint)?.absoluteURL ?? endpoint
    }

    private struct PreparedFlushBatch: Sendable {
        let device: DeviceCredential
        let sealedEnvelopes: [PreparedSealedEnvelope]
        let directReceiptIDs: [UUID]
    }

    private struct PreparedSealedEnvelope: Sendable {
        let peer: UUID
        let envelopeID: UUID
        let messageIDs: [UUID]
        let body: Data
    }

    private struct SealedCompletion: Sendable {
        let peer: UUID
        let envelopeID: UUID
        let messageIDs: [UUID]
        let isIdentityChanged: Bool
    }

    private static func prepareFlushBatch(
        grant: NotificationGrant,
        root: URL,
        trustRoots: [PublicKey],
        nowMs: Int64
    ) -> PreparedFlushBatch? {
        do {
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer { try? vault.close() }
            let core = try MessagingCore(vault: vault, trustRoots: trustRoots)
            let pendingSealed = try core.journal.pendingSealedDeliveryReceipts()
            var envelopes: [PreparedSealedEnvelope] = []
            for (peer, ids) in pendingSealed {
                let peerKey = peer.uuidString.lowercased()
                let isBlockedOrGuest = try vault.readTransaction {
                    try vault.get("blocked", peerKey) != nil
                        || LocalRoutineStore.isGuestPeerInTransaction(vault, peer: peer)
                }
                guard !isBlockedOrGuest,
                    try MessageRequests.isTrusted(vault, peer: peer, memoize: false)
                else { continue }
                if let cached = try core.cachedOrQueueSealedReceipt(
                    ids: ids, kind: "delivery", peer: peer, now: nowMs, certNow: nowMs)
                {
                    envelopes.append(
                        PreparedSealedEnvelope(
                            peer: peer, envelopeID: cached.envelopeID,
                            messageIDs: cached.messageIDs, body: cached.body))
                }
            }
            let directIDs = Array(try core.journal.pendingReceipts().prefix(maxBatchReceiptIDs))
            guard !envelopes.isEmpty || !directIDs.isEmpty else { return nil }
            return PreparedFlushBatch(
                device: core.device, sealedEnvelopes: envelopes, directReceiptIDs: directIDs)
        } catch {
            logger.debug("nse_receipt_prepare_failed")
            return nil
        }
    }

    /// Flushes coalesced sealed delivery receipts (for trusted, non-blocked peers only) and
    /// batch server receipt ACKs with zero SQLite handles open across HTTP round trips.
    static func flushInlineDeliveryReceipts(
        grant: NotificationGrant,
        root: URL,
        baseEndpoint: URL,
        remainingBudgetSeconds: TimeInterval,
        trustRoots: [PublicKey],
        nowMs: Int64,
        sessionFactory: @Sendable () -> URLSession = makeBoundedSession,
        onBeforeNetworkRequest: (@Sendable () -> Void)? = nil
    ) async -> FlushOutcome {
        guard remainingBudgetSeconds >= minimumRemainingBudgetSeconds else {
            return FlushOutcome(skippedForBudget: true, sealedSent: 0, sealedFailed: 0, serverAcked: 0)
        }
        // Phase A: Open vault, prepare coalesced sealed envelopes & receipt IDs, then CLOSE SQLite.
        guard
            let prepared = prepareFlushBatch(
                grant: grant, root: root, trustRoots: trustRoots, nowMs: nowMs)
        else {
            return FlushOutcome(skippedForBudget: false, sealedSent: 0, sealedFailed: 0, serverAcked: 0)
        }

        // Phase B: Perform bounded HTTPS requests with ZERO SQLite handles open!
        onBeforeNetworkRequest?()
        let session = sessionFactory()
        defer { session.invalidateAndCancel() }
        var completedSealed: [SealedCompletion] = []
        var sealedFailed = 0
        for item in prepared.sealedEnvelopes {
            if Task.isCancelled { break }
            let result = await postSealedEnvelope(
                item, device: prepared.device, baseEndpoint: baseEndpoint, session: session)
            switch result {
            case .done(let identityChanged):
                completedSealed.append(
                    SealedCompletion(
                        peer: item.peer, envelopeID: item.envelopeID,
                        messageIDs: item.messageIDs, isIdentityChanged: identityChanged))
            case .retryLater:
                sealedFailed += 1
            }
        }
        let ackedIDs =
            Task.isCancelled
            ? []
            : await postBatchServerReceipts(
                ids: prepared.directReceiptIDs,
                device: prepared.device,
                baseEndpoint: baseEndpoint,
                session: session
            )
        guard !completedSealed.isEmpty || !ackedIDs.isEmpty else {
            return FlushOutcome(
                skippedForBudget: false, sealedSent: 0, sealedFailed: sealedFailed, serverAcked: 0)
        }

        // Phase C: Reopen vault strictly to record completions, then CLOSE SQLite.
        var sealedSent = 0
        var serverAcked = 0
        do {
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer {
                _ = vault.checkpointWalPassivelyIfNeeded()
                try? vault.close()
            }
            let core = try MessagingCore(vault: vault, trustRoots: trustRoots)
            for done in completedSealed {
                if done.isIdentityChanged {
                    try? vault.transaction {
                        try vault.put("peer-identity-review", done.peer.uuidString.lowercased(), Data([1]))
                    }
                }
                do {
                    try core.completeSealedReceipt(
                        kind: "delivery", peer: done.peer,
                        envelopeID: done.envelopeID, ids: done.messageIDs)
                    sealedSent += 1
                } catch {
                    sealedFailed += 1
                }
            }
            for id in ackedIDs {
                if (try? core.journal.receiptAccepted(id)) != nil {
                    serverAcked += 1
                }
            }
        } catch {
            logger.debug("nse_receipt_commit_failed")
        }
        return FlushOutcome(
            skippedForBudget: false, sealedSent: sealedSent,
            sealedFailed: sealedFailed, serverAcked: serverAcked)
    }

    private enum SealedPostResult {
        case done(identityChanged: Bool)
        case retryLater
    }

    private static func postSealedEnvelope(
        _ item: PreparedSealedEnvelope,
        device: DeviceCredential,
        baseEndpoint: URL,
        session: URLSession
    ) async -> SealedPostResult {
        var req = URLRequest(url: apiURL(for: baseEndpoint, path: "/v1/notifications/sealed-receipt"))
        req.httpMethod = "POST"
        req.httpBody = item.body
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        req.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        do {
            let (data, response) = try await BoundedHTTPClient.data(
                for: req, using: session, maxBytes: maxResponseBytes)
            if (200...299).contains(response.statusCode) {
                return .done(identityChanged: false)
            }
            if permanentHTTPStatuses.contains(response.statusCode) {
                struct ErrCode: Decodable { let code: String? }
                let code = (try? JSONDecoder().decode(ErrCode.self, from: data))?.code
                return .done(identityChanged: response.statusCode == 409 && code == "recipient_identity_changed")
            }
            return .retryLater
        } catch {
            return .retryLater
        }
    }

    /// Calls `POST /v1/messages/receipts` (1..64 UUIDs), falling back to single
    /// `POST /v1/messages/{id}/receipt` if an older server returns HTTP `404`.
    static func postBatchServerReceipts(
        ids: [UUID],
        device: DeviceCredential,
        baseEndpoint: URL,
        session: URLSession
    ) async -> [UUID] {
        guard !ids.isEmpty else { return [] }
        let chunk = Array(ids.prefix(maxBatchReceiptIDs))
        struct BatchBody: Encodable { let message_ids: [String] }
        struct BatchReply: Decodable { let acknowledged_ids: [UUID]? }
        var req = URLRequest(url: apiURL(for: baseEndpoint, path: "/v1/notifications/receipts"))
        req.httpMethod = "POST"
        req.httpBody = try? JSONEncoder().encode(
            BatchBody(message_ids: chunk.map { $0.uuidString.lowercased() }))
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        req.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        do {
            let (data, response) = try await BoundedHTTPClient.data(
                for: req, using: session, maxBytes: maxResponseBytes)
            if response.statusCode == 200 {
                let decoded = try JSONDecoder().decode(BatchReply.self, from: data)
                let allowed = Set(chunk)
                return (decoded.acknowledged_ids ?? []).filter { allowed.contains($0) }
            }
            if response.statusCode == 404 {
                return await postSingleReceiptFallback(
                    ids: chunk, device: device, baseEndpoint: baseEndpoint, session: session)
            }
            return []
        } catch {
            return []
        }
    }

    private static func postSingleReceiptFallback(
        ids: [UUID],
        device: DeviceCredential,
        baseEndpoint: URL,
        session: URLSession
    ) async -> [UUID] {
        struct SingleReply: Decodable { let state: String }
        var accepted: [UUID] = []
        for id in ids {
            if Task.isCancelled { break }
            var req = URLRequest(
                url: apiURL(for: baseEndpoint, path: "/v1/messages/\(id.uuidString.lowercased())/receipt"))
            req.httpMethod = "POST"
            req.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
            req.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
            do {
                let (data, response) = try await BoundedHTTPClient.data(
                    for: req, using: session, maxBytes: maxResponseBytes)
                if response.statusCode == 200,
                    let decoded = try? JSONDecoder().decode(SingleReply.self, from: data),
                    terminalReceiptStates.contains(decoded.state)
                {
                    accepted.append(id)
                } else if permanentHTTPStatuses.contains(response.statusCode) {
                    accepted.append(id)
                } else {
                    break
                }
            } catch {
                break
            }
        }
        return accepted
    }

    /// 3-phase zero-SQLite-during-network enrichment for `kind == "group_invite"` pushes.
    static func enrichGroupInviteNotification(
        entityID: UUID?,
        grant: NotificationGrant,
        root: URL,
        baseEndpoint: URL,
        trustRoots: [PublicKey],
        nowMs: Int64,
        sessionFactory: @Sendable () -> URLSession = makeBoundedSession,
        onBeforeNetworkRequest: (@Sendable () -> Void)? = nil
    ) async -> GroupInviteEnrichment {
        let fallback = GroupInviteEnrichment(
            body: NotificationTaxonomy.fallbackBody(for: .groupInvite),
            invitationID: entityID,
            decryptedTitle: false
        )
        guard let targetID = entityID else { return fallback }
        // Phase 1: Read device credential and CLOSE SQLite.
        let device: DeviceCredential
        do {
            device = try {
                let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
                defer { try? vault.close() }
                return try DeviceCredential.registered(vault: vault)
            }()
        } catch {
            return fallback
        }
        // Phase 2: Fetch single pending invitation via device-secret NSE endpoint with ZERO SQLite open.
        onBeforeNetworkRequest?()
        struct InviteWire: Decodable {
            let id: UUID
            let group_id: UUID
            let title: String?
            let invited_by: UUID
            let encrypted_title: Data?
            let group_encrypted_title: Data?
        }
        var req = URLRequest(
            url: apiURL(
                for: baseEndpoint,
                path: "/v1/notifications/group-invite/\(targetID.uuidString.lowercased())"))
        req.httpMethod = "GET"
        req.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        req.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        let session = sessionFactory()
        defer { session.invalidateAndCancel() }
        let matched: InviteWire
        do {
            let (data, response) = try await BoundedHTTPClient.data(
                for: req, using: session, maxBytes: maxResponseBytes)
            guard response.statusCode == 200 else { return fallback }
            matched = try JSONDecoder().decode(InviteWire.self, from: data)
            guard matched.id == targetID else { return fallback }
        } catch {
            return fallback
        }
        // Phase 3: Decrypt sealed title package and resolve inviter label, then CLOSE SQLite.
        do {
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer { try? vault.close() }
            let core = try MessagingCore(vault: vault, trustRoots: trustRoots)
            let inviterKey = matched.invited_by.uuidString.lowercased()
            struct ContactInfo: Decodable {
                let display_name: String?
                let username: String?
            }
            let contact = try vault.readTransaction {
                try vault.get("contact", inviterKey).flatMap {
                    try? JSONDecoder().decode(ContactInfo.self, from: $0)
                }
            }
            let inviterLabel = NotificationTaxonomy.formatInviterLabel(
                displayName: contact?.display_name, username: contact?.username)
            var resolvedTitle: String? = matched.title
            var didDecrypt = false
            if let sealed = matched.encrypted_title,
                let clear = try? core.decryptOpaqueSealed(
                    sealed,
                    expectedSender: matched.invited_by,
                    cacheKey: "group-invite/" + matched.id.uuidString.lowercased(),
                    now: nowMs,
                    certNow: nowMs
                )
            {
                struct TitlePkg: Decodable {
                    let group_id: UUID
                    let title: String
                    let title_key: Data
                }
                if let pkg = try? JSONDecoder().decode(TitlePkg.self, from: clear),
                    pkg.group_id == matched.group_id
                {
                    if let latestEnc = matched.group_encrypted_title,
                        pkg.title_key.count == 32,
                        latestEnc.count >= 29,
                        let box = try? AES.GCM.SealedBox(combined: latestEnc),
                        let latestClear = try? AES.GCM.open(box, using: SymmetricKey(data: pkg.title_key))
                    {
                        resolvedTitle = String(decoding: latestClear, as: UTF8.self)
                    } else {
                        resolvedTitle = pkg.title
                    }
                    didDecrypt = true
                }
            }
            return GroupInviteEnrichment(
                body: NotificationTaxonomy.formatGroupInviteBody(
                    inviterLabel: inviterLabel, groupTitle: resolvedTitle),
                invitationID: matched.id,
                decryptedTitle: didDecrypt
            )
        } catch {
            return fallback
        }
    }
}
