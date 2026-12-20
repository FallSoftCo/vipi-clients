import Foundation
import LibSignalClient
import UserNotifications
import VipiCore
import os

/// Refuses HTTP redirects for notification envelope fetches so device credentials never follow redirects.
final class NotificationServiceRefuseRedirects: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(
        _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

/// Shared Notification Service Extension processor executed by `VipiNotificationService.NotificationService`
/// and directly unit-tested against real `NotificationEnvelope`, `URLProtocol`, redirect refusal,
/// 800 KB stream cap, grant revocation, and expiration handling.
final class NotificationServiceProcessor: @unchecked Sendable {
    static let maxEnvelopeBytes = 800_000
    static let defaultEndpoint = URL(string: "https://api.mambovipi.app/v1/notifications/envelope")!
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "nse")

    private struct Display: Sendable {
        let account: UUID, peer: UUID, message: UUID
        let sender: String, body: String
        let repeated: Bool
    }

    private struct PendingInvocation {
        let original: UNNotificationContent
        let delivery: (UNNotificationContent) -> Void
        var operation: Task<Void, Never>?
    }

    private actor SerialGate {
        private var locked = false
        private var waiters: [CheckedContinuation<Void, Never>] = []

        func acquire() async {
            if !locked {
                locked = true
                return
            }
            await withCheckedContinuation { continuation in
                waiters.append(continuation)
            }
        }

        func release() {
            if waiters.isEmpty {
                locked = false
            } else {
                let next = waiters.removeFirst()
                next.resume()
            }
        }
    }

    private let endpoint: URL
    private let sessionFactory: @Sendable () -> URLSession
    private let grantProvider: @Sendable () throws -> NotificationGrant?
    private let rootProvider: @Sendable () -> URL?
    private let trustRoots: [PublicKey]
    private let nowMs: (@Sendable () -> Int64)?

    private let serialGate = SerialGate()
    private let lock = NSLock()
    private var activeRequests: [UUID: PendingInvocation] = [:]

    init(
        endpoint: URL = NotificationServiceProcessor.defaultEndpoint,
        sessionFactory: @escaping @Sendable () -> URLSession = NotificationServiceProcessor.makeDefaultSession,
        grantProvider: @escaping @Sendable () throws -> NotificationGrant? = { try NotificationAccess.grant() },
        rootProvider: @escaping @Sendable () -> URL? = { NotificationAccess.root },
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        nowMs: (@Sendable () -> Int64)? = nil
    ) {
        self.endpoint = endpoint
        self.sessionFactory = sessionFactory
        self.grantProvider = grantProvider
        self.rootProvider = rootProvider
        self.trustRoots = trustRoots
        self.nowMs = nowMs
    }

    static func makeDefaultSession() -> URLSession {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.urlCache = nil
        config.timeoutIntervalForRequest = 6
        config.timeoutIntervalForResource = 9
        return URLSession(
            configuration: config,
            delegate: NotificationServiceRefuseRedirects(),
            delegateQueue: nil
        )
    }

    func didReceive(
        _ request: UNNotificationRequest,
        withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void
    ) {
        let isInbox = request.content.userInfo["kind"] as? String == "inbox_changed"
        let candidateTicket = request.content.userInfo["preview"] as? String
        let validTicket = candidateTicket.flatMap { (80...1024).contains($0.utf8.count) ? $0 : nil }
        let rawHintedID =
            (request.content.userInfo["message_id"] as? String)
            ?? (request.content.userInfo["local_message"] as? String)
        let hintedMessageID = rawHintedID.flatMap(UUID.init(uuidString:))
        Self.logger.notice(
            "nse_did_receive inbox=\(isInbox, privacy: .public) hasTicket=\(validTicket != nil, privacy: .public)")
        guard isInbox, let ticket = validTicket else {
            contentHandler(request.content)
            return
        }
        let invocationID = UUID()
        lock.lock()
        activeRequests[invocationID] = PendingInvocation(
            original: request.content, delivery: contentHandler, operation: nil)
        let task = Task { [weak self] in
            guard let self else { return }
            // Serialize NSE push bursts (`maxConcurrency = 1`) so parallel tasks never stack
            // `MessageVault` handles, 800 KB HTTP buffers, or `TranslationSession` over the 24 MB cap.
            await self.serialGate.acquire()
            defer { Task { await self.serialGate.release() } }
            do {
                try Task.checkCancellation()
                guard let grant = try self.grantProvider(), let root = self.rootProvider() else {
                    self.finish(invocationID: invocationID)
                    return
                }
                let card = try await self.resolveNotificationCard(
                    ticket: ticket, hintedMessageID: hintedMessageID, grant: grant, root: root)
                guard let card else {
                    self.finish(invocationID: invocationID)
                    return
                }
                let body = try await self.applyBoundedImmersion(
                    for: card, grant: grant, root: root)
                guard try self.grantProvider() == grant else {
                    self.finish(invocationID: invocationID)
                    return
                }
                self.finish(
                    invocationID: invocationID,
                    card: Display(
                        account: grant.account, peer: card.peer, message: card.id,
                        sender: card.sender, body: body, repeated: card.repeated))
            } catch {
                self.finish(invocationID: invocationID)
            }
        }
        if activeRequests[invocationID] != nil {
            activeRequests[invocationID]?.operation = task
        } else {
            task.cancel()
        }
        lock.unlock()
    }

    private struct ResolvedCard: Sendable {
        let id: UUID
        let peer: UUID
        let acceptedAt: Double
        let sender: String
        let body: String
        let repeated: Bool
        let immersion: NotificationImmersion?
        let device: DeviceCredential
    }

    private enum EnvelopeFetchResult {
        case envelope(NotificationEnvelope)
        case notFound(hintedMessageID: UUID?)
        case failed
    }

    private func fetchEnvelope(ticket: String, device: DeviceCredential) async throws -> EnvelopeFetchResult {
        var lookup = URLRequest(url: endpoint)
        lookup.httpMethod = "POST"
        lookup.httpBody = try JSONEncoder().encode(["ticket": ticket])
        lookup.setValue("application/json", forHTTPHeaderField: "Content-Type")
        lookup.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        lookup.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        let session = sessionFactory()
        defer { session.invalidateAndCancel() }
        let (data, httpResponse) = try await BoundedHTTPClient.data(
            for: lookup,
            using: session,
            maxBytes: Self.maxEnvelopeBytes
        )
        if httpResponse.statusCode == 200 {
            return .envelope(try JSONDecoder().decode(NotificationEnvelope.self, from: data))
        }
        if httpResponse.statusCode == 404 {
            struct NotFoundHint: Decodable {
                let id: UUID?
                let message_id: UUID?
            }
            let hint = try? JSONDecoder().decode(NotFoundHint.self, from: data)
            return .notFound(hintedMessageID: hint?.message_id ?? hint?.id)
        }
        return .failed
    }

    private func resolveNotificationCard(
        ticket: String, hintedMessageID: UUID?, grant: NotificationGrant, root: URL
    ) async throws -> ResolvedCard? {
        // Phase 1: Read registered device credentials and CLOSE MessageVault BEFORE HTTPS!
        let device: DeviceCredential
        do {
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer { try? vault.close() }
            device = try DeviceCredential.registered(vault: vault)
        }
        try Task.checkCancellation()
        // Phase 2: Bounded HTTPS fetch with zero SQLite handles open.
        let fetched = try await fetchEnvelope(ticket: ticket, device: device)
        try Task.checkCancellation()
        // Phase 3: Reopen MessageVault strictly for local Signal decrypt or HTTP 404 local-vault
        // fallback, then CLOSE MessageVault BEFORE running TranslationSession!
        switch fetched {
        case .envelope(let match):
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer { try? vault.close() }
            let card = try match.previewWithPeer(
                grant: grant, vault: vault, device: device, trustRoots: trustRoots,
                nowMs: nowMs?()
            ) {
                try Task.checkCancellation()
                return try self.grantProvider()
            }
            return ResolvedCard(
                id: match.id, peer: card.peer, acceptedAt: match.accepted_at,
                sender: card.sender, body: card.body, repeated: card.repeated,
                immersion: card.immersion, device: device)
        case .notFound(let responseHintID):
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer { try? vault.close() }
            let fallback = try NotificationEnvelope.localVaultFallbackPreview(
                grant: grant,
                vault: vault,
                device: device,
                hintedMessageID: responseHintID ?? hintedMessageID,
                nowMs: nowMs?(),
                checkGrant: {
                    try Task.checkCancellation()
                    return try self.grantProvider()
                }
            )
            guard let fallback else { return nil }
            return ResolvedCard(
                id: fallback.id, peer: fallback.peer, acceptedAt: fallback.acceptedAt,
                sender: fallback.sender, body: fallback.body, repeated: fallback.repeated,
                immersion: fallback.immersion, device: device)
        case .failed:
            return nil
        }
    }

    private func applyBoundedImmersion(
        for card: ResolvedCard, grant: NotificationGrant, root: URL
    ) async throws -> String {
        guard let plan = card.immersion else { return card.body }
        // Phase 4: Run bounded translation with zero SQLite locks held.
        let prediction =
            plan.request == nil
            ? nil
            : await NotificationImmersion.boundedPrediction {
                await plan.installedPrediction()
            }
        try Task.checkCancellation()
        let current: NotificationLanguage?
        do {
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer { try? vault.close() }
            current = try NotificationEnvelope.currentLanguage(
                messageID: card.id, peer: card.peer, acceptedAt: card.acceptedAt,
                grant: grant, vault: vault, device: card.device
            ) {
                try Task.checkCancellation()
                return try self.grantProvider()
            }
        }
        if current == plan.language {
            let line = NotificationAccess.line(plan.face(prediction: prediction))
            if !line.isEmpty { return line }
        }
        return card.body
    }

    private func finish(invocationID: UUID, card: Display? = nil) {
        lock.lock()
        let pending = activeRequests.removeValue(forKey: invocationID)
        lock.unlock()
        guard let pending else { return }
        var result = pending.original
        if let card, let display = pending.original.mutableCopy() as? UNMutableNotificationContent {
            display.title = card.sender
            display.body = card.body
            if card.repeated { display.sound = nil }
            display.userInfo = [
                "kind": "inbox_changed", "local_account": card.account.uuidString,
                "local_peer": card.peer.uuidString, "local_message": card.message.uuidString
            ]
            result = display
        }
        Self.logger.notice(
            "nse_finish decrypted=\(card != nil, privacy: .public) repeated=\(card?.repeated == true, privacy: .public)"
        )
        pending.delivery(result)
    }

    func serviceExtensionTimeWillExpire() {
        lock.lock()
        let pending = Array(activeRequests.values)
        activeRequests.removeAll()
        lock.unlock()
        Self.logger.notice("nse_time_will_expire pending=\(pending.count, privacy: .public)")
        for item in pending {
            item.operation?.cancel()
            item.delivery(item.original)
        }
    }

    #if !VIPI_NOTIFICATION_EXTENSION
    struct MainAppVaultAccess: Sendable {
        let account: UUID
        let directory: URL
        let key: Data
    }

    static func resolveMainAppVaultAccess(
        readKeychain: (String) throws -> Data? = KeychainStore.read(account:),
        sharedRoot: URL? = NotificationAccess.root,
        legacyRoot: URL = NotificationAccess.legacyRoot
    ) -> MainAppVaultAccess? {
        guard let sessionData = try? readKeychain("session"),
            let session = try? JSONDecoder().decode(VipiSession.self, from: sessionData),
            let profileData = try? readKeychain("profile-" + session.userID),
            let profile = try? JSONDecoder().decode(ChatProfile.self, from: profileData)
        else { return nil }
        let accountKey = profile.id.uuidString.lowercased()
        guard let vaultKey = try? readKeychain("messages-" + accountKey), vaultKey.count == 32 else {
            return nil
        }
        let fm = FileManager.default
        let candidates = [sharedRoot, legacyRoot].compactMap(\.self)
        guard
            let root = candidates.first(where: { candidate in
                fm.fileExists(
                    atPath: candidate.appendingPathComponent(accountKey, isDirectory: true)
                        .appendingPathComponent("messages.sqlite").path)
            })
        else {
            return nil
        }
        return MainAppVaultAccess(account: profile.id, directory: root, key: vaultKey)
    }

    static func envelopeEndpoint(for baseEndpoint: URL) -> URL {
        URL(string: "/v1/notifications/envelope", relativeTo: baseEndpoint)?.absoluteURL ?? defaultEndpoint
    }

    /// Fetches and decrypts an incoming VoIP call offer ticket headlessly for `PushKitBridge`
    /// when the app is woken in the background before `ChatSession` attaches, using the main
    /// app's own Keychain credentials and encrypted vault (independent of NSE preview grants)
    /// while keeping SQLite strictly closed across the HTTPS round trip.
    static func fetchDecryptedCallOffer(
        ticket: String,
        endpoint: URL = NotificationServiceProcessor.defaultEndpoint,
        sessionFactory: @Sendable () -> URLSession = NotificationServiceProcessor.makeDefaultSession,
        vaultAccessProvider: @Sendable () -> MainAppVaultAccess? = { resolveMainAppVaultAccess() },
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        nowMs: Int64? = nil
    ) async -> NotificationEnvelope.DecryptedCallOfferResult? {
        guard (80...1024).contains(ticket.utf8.count),
            let access = vaultAccessProvider()
        else { return nil }
        let device: DeviceCredential
        do {
            let vault = try MessageVault(account: access.account, directory: access.directory, previewKey: access.key)
            defer {
                try? vault.checkpointAndSuspend()
                try? vault.close()
            }
            device = try DeviceCredential.registered(vault: vault)
        } catch {
            return nil
        }
        let match: NotificationEnvelope
        do {
            var lookup = URLRequest(url: endpoint)
            lookup.httpMethod = "POST"
            lookup.httpBody = try JSONEncoder().encode(["ticket": ticket])
            lookup.setValue("application/json", forHTTPHeaderField: "Content-Type")
            lookup.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
            lookup.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
            let session = sessionFactory()
            defer { session.invalidateAndCancel() }
            let (data, response) = try await BoundedHTTPClient.data(
                for: lookup, using: session, maxBytes: Self.maxEnvelopeBytes)
            guard response.statusCode == 200 else { return nil }
            match = try JSONDecoder().decode(NotificationEnvelope.self, from: data)
        } catch {
            return nil
        }
        do {
            let vault = try MessageVault(account: access.account, directory: access.directory, previewKey: access.key)
            defer {
                try? vault.checkpointAndSuspend()
                try? vault.close()
            }
            return try match.decryptCallOfferForMainApp(
                account: access.account, vault: vault, device: device, trustRoots: trustRoots, nowMs: nowMs)
        } catch {
            return nil
        }
    }
    #endif
}
