import Foundation
import LibSignalClient
import UserNotifications
import VipiCore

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

    private let endpoint: URL
    private let sessionFactory: @Sendable () -> URLSession
    private let grantProvider: @Sendable () throws -> NotificationGrant?
    private let rootProvider: @Sendable () -> URL?
    private let trustRoots: [PublicKey]
    private let nowMs: (@Sendable () -> Int64)?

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
        guard request.content.userInfo["kind"] as? String == "inbox_changed",
            let ticket = request.content.userInfo["preview"] as? String,
            (80...1024).contains(ticket.utf8.count)
        else {
            contentHandler(request.content)
            return
        }
        let invocationID = UUID()
        lock.lock()
        activeRequests[invocationID] = PendingInvocation(
            original: request.content, delivery: contentHandler, operation: nil)
        let task = Task { [weak self] in
            guard let self else { return }
            do {
                guard let grant = try self.grantProvider(), let root = self.rootProvider() else {
                    self.finish(invocationID: invocationID)
                    return
                }
                let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
                defer { try? vault.close() }
                let device = try DeviceCredential.registered(vault: vault)
                var lookup = URLRequest(url: self.endpoint)
                lookup.httpMethod = "POST"
                lookup.httpBody = try JSONEncoder().encode(["ticket": ticket])
                lookup.setValue("application/json", forHTTPHeaderField: "Content-Type")
                lookup.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
                lookup.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
                let session = self.sessionFactory()
                defer { session.invalidateAndCancel() }
                let (data, httpResponse) = try await BoundedHTTPClient.data(
                    for: lookup,
                    using: session,
                    maxBytes: Self.maxEnvelopeBytes
                )
                guard httpResponse.statusCode == 200 else {
                    self.finish(invocationID: invocationID)
                    return
                }
                let match = try JSONDecoder().decode(NotificationEnvelope.self, from: data)
                let card = try match.previewWithPeer(
                    grant: grant, vault: vault, device: device, trustRoots: self.trustRoots,
                    nowMs: self.nowMs?()
                ) {
                    try Task.checkCancellation()
                    return try self.grantProvider()
                }
                var body = card.body
                if let plan = card.immersion {
                    let prediction =
                        plan.request == nil
                        ? nil
                        : await NotificationImmersion.boundedPrediction {
                            await plan.installedPrediction()
                        }
                    let current = try match.currentLanguage(grant: grant, vault: vault, device: device) {
                        try Task.checkCancellation()
                        return try self.grantProvider()
                    }
                    if current == plan.language {
                        let line = NotificationAccess.line(plan.face(prediction: prediction))
                        if !line.isEmpty { body = line }
                    }
                }
                guard try self.grantProvider() == grant else {
                    self.finish(invocationID: invocationID)
                    return
                }
                self.finish(
                    invocationID: invocationID,
                    card: Display(
                        account: grant.account, peer: card.peer, message: match.id,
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
        pending.delivery(result)
    }

    func serviceExtensionTimeWillExpire() {
        lock.lock()
        let pending = Array(activeRequests.values)
        activeRequests.removeAll()
        lock.unlock()
        for item in pending {
            item.operation?.cancel()
            item.delivery(item.original)
        }
    }
}
