import Darwin
import Foundation
import LibSignalClient
import UIKit
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

// MARK: - Thread-Safe URLProtocol Mock for NotificationServiceProcessor

private final class NotificationServiceMockProtocol: URLProtocol {
    struct MockResponse: Sendable {
        let statusCode: Int
        let headers: [String: String]
        let body: Data
        let delayMs: UInt64
        let streamChunks: [Data]?
        let redirectLocation: String?

        init(
            statusCode: Int = 200,
            headers: [String: String] = ["Content-Type": "application/json"],
            body: Data = Data(),
            delayMs: UInt64 = 0,
            streamChunks: [Data]? = nil,
            redirectLocation: String? = nil
        ) {
            self.statusCode = statusCode
            self.headers = headers
            self.body = body
            self.delayMs = delayMs
            self.streamChunks = streamChunks
            self.redirectLocation = redirectLocation
        }
    }

    final class State: @unchecked Sendable {
        let lock = NSLock()
        var handler: (@Sendable (URLRequest) -> MockResponse)?
        var recordedURLs: [URL] = []

        func reset(handler: (@Sendable (URLRequest) -> MockResponse)?) {
            lock.withLock {
                self.handler = handler
                self.recordedURLs.removeAll()
            }
        }

        func invoke(_ request: URLRequest) -> MockResponse {
            let h = lock.withLock {
                if let url = request.url { recordedURLs.append(url) }
                return handler
            }
            return h?(request) ?? MockResponse(statusCode: 500)
        }

        func urls() -> [URL] {
            lock.withLock { recordedURLs }
        }
    }

    static let state = State()
    private var cancelled = false

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let responseSpec = Self.state.invoke(request)
        let url = request.url ?? NotificationServiceProcessor.defaultEndpoint
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            guard let self else { return }
            if responseSpec.delayMs > 0 {
                Thread.sleep(forTimeInterval: Double(responseSpec.delayMs) / 1_000.0)
            }
            if self.cancelled { return }
            if let redirectLoc = responseSpec.redirectLocation, let redirectURL = URL(string: redirectLoc) {
                var headers = responseSpec.headers
                headers["Location"] = redirectLoc
                let redirectResp = HTTPURLResponse(
                    url: url, statusCode: responseSpec.statusCode, httpVersion: "HTTP/1.1", headerFields: headers)!
                self.client?.urlProtocol(
                    self, wasRedirectedTo: URLRequest(url: redirectURL), redirectResponse: redirectResp)
                if !self.cancelled {
                    self.client?.urlProtocol(self, didReceive: redirectResp, cacheStoragePolicy: .notAllowed)
                    self.client?.urlProtocolDidFinishLoading(self)
                }
                return
            }
            let httpResp = HTTPURLResponse(
                url: url, statusCode: responseSpec.statusCode, httpVersion: "HTTP/1.1",
                headerFields: responseSpec.headers)!
            self.client?.urlProtocol(self, didReceive: httpResp, cacheStoragePolicy: .notAllowed)
            if let chunks = responseSpec.streamChunks {
                for chunk in chunks {
                    if self.cancelled { return }
                    self.client?.urlProtocol(self, didLoad: chunk)
                }
            } else if !responseSpec.body.isEmpty {
                self.client?.urlProtocol(self, didLoad: responseSpec.body)
            }
            if !self.cancelled {
                self.client?.urlProtocolDidFinishLoading(self)
            }
        }
    }

    override func stopLoading() {
        cancelled = true
    }
}

private final class SpyReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
    private let lock = NSLock()
    private var pending: [String: UNNotificationRequest] = [:]
    private(set) var removedPending: [String] = []
    private(set) var removedDelivered: [String] = []

    func authorizationStatus() async -> UNAuthorizationStatus { .authorized }
    func requestAlertAndSoundAuthorization() async throws -> Bool { true }

    func add(_ request: UNNotificationRequest) async throws {
        lock.withLock {
            pending[request.identifier] = request
        }
    }

    func removePendingRequests(withIdentifiers identifiers: [String]) {
        lock.withLock {
            for id in identifiers {
                pending.removeValue(forKey: id)
                removedPending.append(id)
            }
        }
    }

    func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {
        lock.withLock {
            removedDelivered.append(contentsOf: identifiers)
        }
    }

    func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] {
        lock.withLock {
            pending.keys.filter { $0.hasPrefix(prefix) }.sorted()
        }
    }

    func allPendingIdentifiers() -> Set<String> {
        lock.withLock {
            Set(pending.keys)
        }
    }
}

final class NotificationServiceAndSecurityGateTests: XCTestCase {
    private static let validSha256 =
        "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0"

    private struct PairFixture {
        let alice: UUID
        let bob: UUID
        let root: URL
        let aliceDir: URL
        let bobDir: URL
        let aliceVault: MessageVault
        let bobVault: MessageVault
        let aliceCore: MessagingCore
        let bobCore: MessagingCore
        let grant: NotificationGrant

        func cleanup() {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }
    }

    private func makeFixture(acceptOnBob: Bool = true) throws -> PairFixture {
        let alice = UUID(), bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("nse-sec-\(UUID())")
        let aliceDir = root.appendingPathComponent("alice")
        let bobDir = root.appendingPathComponent("bob")
        let aliceVault = try MessageVault(account: alice, directory: aliceDir)
        let bobVault = try MessageVault(account: bob, directory: bobDir)
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobPub = try bobCore.keys.publication(now: now, count: 1)
        let req1 = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: req1,
            response: ClaimedKeys(
                request_id: req1, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: try XCTUnwrap(bobPub.one_time.first)))

        let alicePub = try aliceCore.keys.publication(now: now, count: 1)
        let req2 = UUID()
        _ = try bobCore.keys.establish(
            peer: alice, requestID: req2,
            response: ClaimedKeys(
                request_id: req2, user_id: alice, device_id: aliceCore.device.id, signal_device_id: 1,
                registration_id: alicePub.registration_id, identity_key: alicePub.identity_key,
                signed: alicePub.signed, one_time: try XCTUnwrap(alicePub.one_time.first)))

        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -5))
        try aliceVault.transaction { try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob) }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            if acceptOnBob {
                try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
            }
        }
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let grant = NotificationGrant(account: bob, epoch: consent.epoch, key: bobKey)
        return PairFixture(
            alice: alice, bob: bob, root: root, aliceDir: aliceDir, bobDir: bobDir,
            aliceVault: aliceVault, bobVault: bobVault, aliceCore: aliceCore, bobCore: bobCore, grant: grant)
    }

    private func makeEnvelopeJSON(
        routed: RoutedMessage, peer: UUID, displayName: String, acceptedAt: Double
    ) throws -> Data {
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let createdAt = iso.string(from: Date(timeIntervalSince1970: Double(routed.envelope.createdAt) / 1000.0))
        let payload: [String: Any] = [
            "id": routed.envelope.id.uuidString.lowercased(),
            "peer": peer.uuidString.lowercased(),
            "display_name": displayName,
            "accepted_at": acceptedAt,
            "messages": [
                [
                    "id": routed.envelope.id.uuidString.lowercased(),
                    "sender_id": peer.uuidString.lowercased(),
                    "sender_device_id": routed.senderDevice.uuidString.lowercased(),
                    "recipient_device_id": routed.recipientDevice.uuidString.lowercased(),
                    "created_at": createdAt,
                    "cipher_type": routed.envelope.type,
                    "ciphertext": routed.envelope.ciphertext.base64EncodedString()
                ]
            ]
        ]
        return try JSONSerialization.data(withJSONObject: payload)
    }

    private func makeNotificationRequest(
        kind: String = "inbox_changed",
        ticket: String = String(repeating: "t", count: 96),
        title: String = "Vipi",
        body: String = "New message"
    ) -> UNNotificationRequest {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.userInfo = ["kind": kind, "preview": ticket]
        return UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
    }

    private func makeMockSessionFactory() -> @Sendable () -> URLSession {
        {
            let config = URLSessionConfiguration.ephemeral
            config.httpShouldSetCookies = false
            config.urlCache = nil
            config.protocolClasses = [NotificationServiceMockProtocol.self]
            return URLSession(
                configuration: config,
                delegate: NotificationServiceRefuseRedirects(),
                delegateQueue: nil
            )
        }
    }

    private struct DeliveredNotification: Sendable {
        let title: String
        let body: String
        let hasSound: Bool
        let interruptionLevel: UNNotificationInterruptionLevel
        let categoryIdentifier: String
        let localPeer: String?
        let localMessage: String?
    }

    private func deliver(
        _ processor: NotificationServiceProcessor,
        request: UNNotificationRequest,
        expireAfterMs: UInt64? = nil
    ) async -> DeliveredNotification {
        await withCheckedContinuation { continuation in
            final class Once: @unchecked Sendable {
                let lock = NSLock()
                var done = false
                let cont: CheckedContinuation<DeliveredNotification, Never>
                init(_ cont: CheckedContinuation<DeliveredNotification, Never>) { self.cont = cont }
                func resume(_ content: DeliveredNotification) {
                    let shouldResume = lock.withLock {
                        let first = !done
                        done = true
                        return first
                    }
                    if shouldResume { cont.resume(returning: content) }
                }
            }
            let once = Once(continuation)
            processor.didReceive(request) { content in
                once.resume(
                    DeliveredNotification(
                        title: content.title,
                        body: content.body,
                        hasSound: content.sound != nil,
                        interruptionLevel: content.interruptionLevel,
                        categoryIdentifier: content.categoryIdentifier,
                        localPeer: content.userInfo["local_peer"] as? String,
                        localMessage: content.userInfo["local_message"] as? String
                    )
                )
            }
            if let expireAfterMs {
                DispatchQueue.global().asyncAfter(deadline: .now() + .milliseconds(Int(expireAfterMs))) {
                    processor.serviceExtensionTimeWillExpire()
                }
            }
        }
    }

    // MARK: - 1. Real NotificationServiceProcessor & NotificationEnvelope Incoming call_signal

    func testNotificationServiceIncomingCallOfferRedirectsSizeCapRevocationAndExpiry() async throws {
        let env = try makeFixture(acceptOnBob: true)
        defer {
            NotificationServiceMockProtocol.state.reset(handler: nil)
            env.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // 1A. Fresh incoming call_signal offer from trusted friend succeeds end-to-end via URLProtocol!
        let callID = UUID()
        let offer = CallSignalPayload.makeOffer(
            callID: callID,
            sdp: [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 \(Self.validSha256)",
                "a=rtpmap:111 opus/48000/2"
            ].joined(separator: "\r\n") + "\r\n",
            sentAtMs: now,
            preRingWarm: true
        )
        let routedOffer = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: offer.fallbackText(), createdAt: now, now: now,
            silent: false, callSignal: offer)
        let offerJSON = try makeEnvelopeJSON(
            routed: routedOffer, peer: env.alice, displayName: "Alice", acceptedAt: Double(now) / 1000.0)

        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: offerJSON)
        }
        let grant = env.grant
        let bobDir = env.bobDir
        let processor = NotificationServiceProcessor(
            sessionFactory: makeMockSessionFactory(),
            grantProvider: { grant },
            rootProvider: { bobDir },
            nowMs: { now }
        )

        let delivered = await deliver(processor, request: makeNotificationRequest())
        XCTAssertEqual(delivered.title, "Alice")
        XCTAssertEqual(delivered.body, String(localized: "Incoming voice call"))
        XCTAssertTrue(delivered.hasSound)
        XCTAssertEqual(delivered.localPeer, env.alice.uuidString)
        XCTAssertEqual(delivered.localMessage, routedOffer.envelope.id.uuidString)
        let syncMarker = try env.bobVault.transaction {
            try env.bobVault.get("notification-sync", routedOffer.envelope.id.uuidString.lowercased())
        }
        XCTAssertEqual(syncMarker, Data([1]))
        XCTAssertTrue(try ConversationHistory(vault: env.bobVault).messages(peer: env.alice).isEmpty)

        // Duplicate delivery of the same offer silences sound (`repeated == true`).
        let repeated = await deliver(processor, request: makeNotificationRequest())
        XCTAssertEqual(repeated.title, "Alice")
        XCTAssertEqual(repeated.body, String(localized: "Incoming voice call"))
        XCTAssertFalse(repeated.hasSound)

        // 1B. Non-offer call_signal (hangup) and stale offer (>45s) MUST be rejected!
        let hangup = CallSignalPayload.makeHangup(callID: callID, reason: .missed, sentAtMs: now + 10)
        let routedHangup = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: hangup.fallbackText(), createdAt: now + 10, now: now + 10,
            silent: true, callSignal: hangup)
        let hangupJSON = try makeEnvelopeJSON(
            routed: routedHangup, peer: env.alice, displayName: "Alice", acceptedAt: Double(now + 10) / 1000.0)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: hangupJSON)
        }
        let hangupResp = await deliver(processor, request: makeNotificationRequest(body: "Generic fallback"))
        XCTAssertEqual(hangupResp.body, "Generic fallback")

        let staleOffer = CallSignalPayload.makeOffer(
            callID: UUID(),
            sdp: "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\n",
            sentAtMs: now - 50_000
        )
        let routedStale = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: staleOffer.fallbackText(), createdAt: now + 20, now: now + 20,
            silent: false, callSignal: staleOffer)
        let staleJSON = try makeEnvelopeJSON(
            routed: routedStale, peer: env.alice, displayName: "Alice", acceptedAt: Double(now + 20) / 1000.0)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: staleJSON)
        }
        let staleResp = await deliver(processor, request: makeNotificationRequest(body: "Generic fallback"))
        XCTAssertEqual(staleResp.body, "Generic fallback")

        // 1C. RefuseRedirects blocks HTTP 302 redirects (redirect target NEVER requested).
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(
                statusCode: 302,
                redirectLocation: "https://attacker.example.com/steal-secret"
            )
        }
        let redirectResp = await deliver(processor, request: makeNotificationRequest(body: "Redirect blocked"))
        XCTAssertEqual(redirectResp.body, "Redirect blocked")
        XCTAssertFalse(
            NotificationServiceMockProtocol.state.urls().contains { $0.host == "attacker.example.com" }
        )

        // 1D. 800 KB stream cap rejects oversized payload (both Content-Length and chunked stream).
        let bigChunk = Data(repeating: 0x41, count: 250_000)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(
                statusCode: 200,
                headers: ["Content-Type": "application/json"],
                streamChunks: [bigChunk, bigChunk, bigChunk, bigChunk]
            )
        }
        let capResp = await deliver(processor, request: makeNotificationRequest(body: "Cap enforced"))
        XCTAssertEqual(capResp.body, "Cap enforced")

        // 1E. Grant revocation causes fail-closed generic fallback.
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: offerJSON)
        }
        let revokedProcessor = NotificationServiceProcessor(
            sessionFactory: makeMockSessionFactory(),
            grantProvider: { nil },
            rootProvider: { bobDir },
            nowMs: { now }
        )
        let revokedResp = await deliver(revokedProcessor, request: makeNotificationRequest(body: "Revoked fallback"))
        XCTAssertEqual(revokedResp.body, "Revoked fallback")

        // 1F. serviceExtensionTimeWillExpire cancels slow fetch and returns original content immediately.
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: offerJSON, delayMs: 4_000)
        }
        let expiredResp = await deliver(
            processor, request: makeNotificationRequest(body: "Expired fallback"), expireAfterMs: 60)
        XCTAssertEqual(expiredResp.body, "Expired fallback")

        // 1G. Pass-through on wrong kind or short ticket without network call.
        NotificationServiceMockProtocol.state.reset { _ in
            XCTFail("Must not hit network on invalid ticket")
            return NotificationServiceMockProtocol.MockResponse(statusCode: 500)
        }
        let passThrough = await deliver(
            processor, request: makeNotificationRequest(kind: "other", ticket: "short", body: "Untouched"))
        XCTAssertEqual(passThrough.body, "Untouched")
    }

    func testNotificationEnvelopeRejectsUntrustedBlockedAndIdentityChangedCallOffers() throws {
        // Untrusted peer call offer rejected by NotificationEnvelope.previewWithPeer
        let untrusted = try makeFixture(acceptOnBob: false)
        defer { untrusted.cleanup() }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let offer = CallSignalPayload.makeOffer(
            callID: UUID(),
            sdp: "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\n",
            sentAtMs: now
        )
        let routed = try untrusted.aliceCore.queue(
            id: UUID(), peer: untrusted.bob, text: offer.fallbackText(), createdAt: now, now: now,
            silent: false, callSignal: offer)
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let wire = RoutedMessage.Received(
            id: routed.envelope.id, sender_id: untrusted.alice, sender_device_id: routed.senderDevice,
            recipient_device_id: routed.recipientDevice,
            created_at: iso.string(from: Date(timeIntervalSince1970: Double(now) / 1000.0)),
            cipher_type: routed.envelope.type, ciphertext: routed.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let nse = NotificationEnvelope(
            id: wire.id, peer: untrusted.alice, display_name: "Stranger",
            accepted_at: Double(now) / 1000.0, messages: [wire])
        let extVault = try MessageVault(
            account: untrusted.bob, directory: untrusted.bobDir, previewKey: untrusted.grant.key)
        defer { try? extVault.close() }
        XCTAssertThrowsError(
            try nse.previewWithPeer(
                grant: untrusted.grant, vault: extVault, device: untrusted.bobCore.device, nowMs: now
            ) { untrusted.grant }
        )

        // Trusted peer marked blocked or identity-changed is ALSO rejected!
        let trusted = try makeFixture(acceptOnBob: true)
        defer { trusted.cleanup() }
        let routed2 = try trusted.aliceCore.queue(
            id: UUID(), peer: trusted.bob, text: offer.fallbackText(), createdAt: now, now: now,
            silent: false, callSignal: offer)
        let wire2 = RoutedMessage.Received(
            id: routed2.envelope.id, sender_id: trusted.alice, sender_device_id: routed2.senderDevice,
            recipient_device_id: routed2.recipientDevice,
            created_at: iso.string(from: Date(timeIntervalSince1970: Double(now) / 1000.0)),
            cipher_type: routed2.envelope.type, ciphertext: routed2.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let nse2 = NotificationEnvelope(
            id: wire2.id, peer: trusted.alice, display_name: "Alice",
            accepted_at: Double(now) / 1000.0, messages: [wire2])
        try trusted.bobVault.transaction {
            try trusted.bobVault.put("blocked", trusted.alice.uuidString.lowercased(), Data([1]))
        }
        let extVault2 = try MessageVault(
            account: trusted.bob, directory: trusted.bobDir, previewKey: trusted.grant.key)
        defer { try? extVault2.close() }
        XCTAssertThrowsError(
            try nse2.previewWithPeer(
                grant: trusted.grant, vault: extVault2, device: trusted.bobCore.device, nowMs: now
            ) { trusted.grant }
        )
        try trusted.bobVault.transaction {
            try trusted.bobVault.remove("blocked", trusted.alice.uuidString.lowercased())
            try trusted.bobVault.put("identity-change", trusted.alice.uuidString.lowercased(), Data([1]))
        }
        XCTAssertThrowsError(
            try nse2.previewWithPeer(
                grant: trusted.grant, vault: extVault2, device: trusted.bobCore.device, nowMs: now
            ) { trusted.grant }
        )
    }

    private static func currentPhysFootprintBytes() -> UInt64 {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let kr = withUnsafeMutablePointer(to: &info) { ptr in
            ptr.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { intPtr in
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), intPtr, &count)
            }
        }
        return kr == KERN_SUCCESS ? info.phys_footprint : 0
    }

    func testNSERejectsGroupsV2PayloadsHasGroupContextAndStaysWithin24MBMemoryDelta() async throws {
        let env = try makeFixture(acceptOnBob: true)
        defer {
            NotificationServiceMockProtocol.state.reset(handler: nil)
            env.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let grant = env.grant
        let bobDir = env.bobDir
        let processor = NotificationServiceProcessor(
            sessionFactory: makeMockSessionFactory(),
            grantProvider: { grant },
            rootProvider: { bobDir },
            nowMs: { now }
        )

        // 1. Groups v2 APNs payload (`{"kind": "inbox_changed"}` with NO `preview` key) MUST make ZERO network calls
        //    and preserve generic notification text untouched!
        NotificationServiceMockProtocol.state.reset { _ in
            XCTFail("Groups v2 push payload without preview ticket must never trigger network fetch")
            return NotificationServiceMockProtocol.MockResponse(statusCode: 500)
        }
        let groupPushContent = UNMutableNotificationContent()
        groupPushContent.title = "Vipi"
        groupPushContent.body = "You have a new message."
        groupPushContent.userInfo = ["kind": "inbox_changed"]
        let groupPushRequest = UNNotificationRequest(
            identifier: UUID().uuidString, content: groupPushContent, trigger: nil)
        let groupDelivered = await deliver(processor, request: groupPushRequest)
        XCTAssertEqual(groupDelivered.title, "Vipi")
        XCTAssertEqual(groupDelivered.body, "You have a new message.")
        XCTAssertNil(groupDelivered.localPeer)
        XCTAssertTrue(NotificationServiceMockProtocol.state.urls().isEmpty)

        // 2. Relay returning group_id != nil / group_kind == "skdm" / cipher_type == 7 MUST fail closed!
        let routed = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Group leak attempt", createdAt: now, now: now, silent: false)
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let groupID = UUID()
        let groupContextPayload: [String: Any] = [
            "id": routed.envelope.id.uuidString.lowercased(),
            "peer": env.alice.uuidString.lowercased(),
            "display_name": "Alice",
            "accepted_at": Double(now) / 1000.0,
            "messages": [
                [
                    "id": routed.envelope.id.uuidString.lowercased(),
                    "sender_id": env.alice.uuidString.lowercased(),
                    "sender_device_id": routed.senderDevice.uuidString.lowercased(),
                    "recipient_device_id": routed.recipientDevice.uuidString.lowercased(),
                    "created_at": iso.string(from: Date(timeIntervalSince1970: Double(now) / 1000.0)),
                    "cipher_type": GroupsV2SenderKeys.senderKeyCipherType,
                    "ciphertext": routed.envelope.ciphertext.base64EncodedString(),
                    "group_id": groupID.uuidString.lowercased(),
                    "group_epoch": 2,
                    "group_message_id": UUID().uuidString.lowercased(),
                    "group_kind": "skdm"
                ]
            ]
        ]
        let groupEnvData = try JSONSerialization.data(withJSONObject: groupContextPayload)
        let decodedEnv = try JSONDecoder().decode(NotificationEnvelope.self, from: groupEnvData)
        XCTAssertTrue(decodedEnv.messages[0].hasGroupContext)
        let extVault = try MessageVault(account: env.bob, directory: bobDir, previewKey: grant.key)
        defer { try? extVault.close() }
        XCTAssertThrowsError(
            try decodedEnv.previewWithPeer(
                grant: grant, vault: extVault, device: env.bobCore.device, nowMs: now
            ) { grant },
            "NotificationEnvelope must fail closed on any message with hasGroupContext == true"
        )

        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: groupEnvData)
        }
        let footprintBefore = Self.currentPhysFootprintBytes()
        let rejectedResp = await deliver(
            processor, request: makeNotificationRequest(body: "Generic group fallback"))
        let footprintAfter = Self.currentPhysFootprintBytes()
        XCTAssertEqual(rejectedResp.body, "Generic group fallback")
        XCTAssertNil(rejectedResp.localPeer)

        // 3. Resident memory delta during NSE processing must remain well below the 24 MB iOS NSE Jetsam cap!
        let deltaBytes = footprintAfter > footprintBefore ? (footprintAfter - footprintBefore) : 0
        XCTAssertLessThan(
            deltaBytes, 24 * 1024 * 1024,
            "NSE processing delta memory (\(deltaBytes) B) must stay strictly below 24 MB Jetsam limit")
    }

    // MARK: - 2. VipiCollabStore.loadTabSplit Trusted Non-Member Regression + Blocked/Identity-Change Gates

    func testLoadTabSplitRejectsTrustedNonMemberAndAllowsApprovedMemberOnly() throws {
        let env = try makeFixture(acceptOnBob: true)
        defer { env.cleanup() }
        let carol = UUID()
        let groupID = UUID()
        let splitID = UUID()
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // Bob has a private group with Carol (Alice is an accepted 1:1 friend, NOT in groupID!).
        let groupRoster: [String: Any] = [
            "members": [
                ["user_id": env.bob.uuidString.lowercased()],
                ["user_id": carol.uuidString.lowercased()]
            ]
        ]
        let splitPayload = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            groupID: groupID,
            title: "Private Group Dinner",
            currency: "USD",
            totalMinor: 8000,
            creditorID: env.bob,
            mode: .equal,
            sharesMinor: [
                env.bob.uuidString.lowercased(): 4000,
                carol.uuidString.lowercased(): 4000
            ],
            creditorRails: [],
            nowMs: now
        )
        try env.bobVault.transaction {
            try MessageRequests.markAcceptedInTransaction(env.bobVault, peer: carol)
            try env.bobVault.put(
                "group-approved", groupID.uuidString.lowercased(),
                JSONSerialization.data(withJSONObject: groupRoster))
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                env.bobVault, ref: .group(groupID), payload: splitPayload, now: now)
        }

        // Accepted 1:1 friend Alice (NOT in groupID) MUST get nil!
        XCTAssertNil(
            VipiCollabStore.loadTabSplit(
                env.bobVault, primaryRef: .direct(env.alice), groupID: groupID,
                splitID: splitID.uuidString.lowercased())
        )

        // Approved group member Carol resolves the linked group split cleanly.
        let resolvedForCarol = VipiCollabStore.loadTabSplit(
            env.bobVault, primaryRef: .direct(carol), groupID: groupID,
            splitID: splitID.uuidString.lowercased())
        XCTAssertEqual(resolvedForCarol?.title, "Private Group Dinner")

        // Mismatched group ref is also rejected.
        XCTAssertNil(
            VipiCollabStore.loadTabSplit(
                env.bobVault, primaryRef: .group(UUID()), groupID: groupID,
                splitID: splitID.uuidString.lowercased())
        )

        // If group-membership-conflict exists, even Carol cannot fall through to the group scope!
        try env.bobVault.transaction {
            try env.bobVault.put("group-membership-conflict", groupID.uuidString.lowercased(), Data([1]))
        }
        XCTAssertNil(
            VipiCollabStore.loadTabSplit(
                env.bobVault, primaryRef: .direct(carol), groupID: groupID,
                splitID: splitID.uuidString.lowercased())
        )
    }

    func testBlockedAndIdentityChangedPeersRejectedAcrossJournalCollabAndGroupScopes() throws {
        let env = try makeFixture(acceptOnBob: true)
        defer { env.cleanup() }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let groupID = UUID()

        let payReq = PaymentRequestPayload(
            splitID: UUID().uuidString.lowercased(),
            title: "Blocked Split",
            amountMinor: 1200,
            currency: "USD",
            memo: "Lunch",
            creditorID: env.alice.uuidString.lowercased(),
            creditorRails: [PaymentRail(kind: .venmo, handle: "alice-pay", currency: "USD", priority: 1)]
        )
        let callMe = CallMePayload.makeRequest(urgency: .soon, preset: .in20Min, topic: "Quick chat", nowMs: now)
        let collab = VipiCollabPayload(
            version: 1,
            id: UUID().uuidString.lowercased(),
            kind: .checklist,
            op: .create,
            hlc: VipiCollabHLC(epochMs: now, seq: 1, actor: "alice001")!.rawValue,
            title: "Blocked list"
        )

        for gateKind in ["blocked", "identity-change"] {
            try env.bobVault.transaction {
                try env.bobVault.remove("blocked", env.alice.uuidString.lowercased())
                try env.bobVault.remove("identity-change", env.alice.uuidString.lowercased())
                try env.bobVault.put(gateKind, env.alice.uuidString.lowercased(), Data([1]))
            }

            // VipiCollabStore rejects both .direct and .group incoming collab_obj!
            let directMerged = try env.bobVault.transaction {
                try VipiCollabStore.applyIncomingInTransaction(
                    env.bobVault, ref: .direct(env.alice), payload: collab, sender: env.alice, now: now)
            }
            let groupMerged = try env.bobVault.transaction {
                try VipiCollabStore.applyIncomingInTransaction(
                    env.bobVault, ref: .group(groupID), payload: collab, sender: env.alice, now: now)
            }
            XCTAssertNil(directMerged, "Expected direct collab rejected under \(gateKind)")
            XCTAssertNil(groupMerged, "Expected group collab rejected under \(gateKind)")
            XCTAssertFalse(VipiCollabStore.canReadScope(env.bobVault, ref: .direct(env.alice)))
            XCTAssertTrue(VipiCollabStore.list(env.bobVault, ref: .direct(env.alice)).isEmpty)

            // MessageJournal skips payment_request, call_me, and collab_obj from blocked/identity-changed peer!
            let msgID = UUID()
            let routed = try env.aliceCore.queue(
                id: msgID, peer: env.bob, text: "Check \(gateKind)", createdAt: now + 100, now: now + 100,
                collabObj: collab, callMe: callMe, paymentRequest: payReq)
            _ = try env.bobCore.receive(routed, now: now + 100)
            let saved = try env.bobVault.transaction {
                try env.bobVault.get("incoming", msgID.uuidString.lowercased()).map {
                    try JSONDecoder().decode(StoredChat.self, from: $0)
                }
            }
            XCTAssertNotNil(saved)
            XCTAssertNil(saved?.paymentRequest, "payment_request must be dropped under \(gateKind)")
            XCTAssertNil(saved?.callMe, "call_me must be dropped under \(gateKind)")
            XCTAssertNil(saved?.collabObj, "collab_obj must be dropped under \(gateKind)")
            XCTAssertNil(CallMeStore.activePing(in: env.bobVault, peer: env.alice, now: now + 100))
        }
    }

    func testNotificationServiceSanctuaryGateSilencesNonVIPAndAllowsVIP() async throws {
        let env = try makeFixture(acceptOnBob: true)
        defer {
            NotificationServiceMockProtocol.state.reset(handler: nil)
            env.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1_000)
        let grant = env.grant
        let bobDir = env.bobDir
        let gateURL = bobDir.appendingPathComponent(NotificationServiceProcessor.sanctuaryGateFileName)

        let msg1 = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Hey non-VIP", createdAt: now, now: now, silent: false)
        let env1 = try makeEnvelopeJSON(
            routed: msg1, peer: env.alice, displayName: "Alice", acceptedAt: Double(now) / 1_000.0)
        let nonVIPGate: [String: Any] = [
            "isActive": true,
            "expiresAtMs": now + 60_000,
            "vipPeerIds": [UUID().uuidString.lowercased()]
        ]
        try JSONSerialization.data(withJSONObject: nonVIPGate).write(to: gateURL)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: env1)
        }
        let processor = NotificationServiceProcessor(
            sessionFactory: makeMockSessionFactory(),
            grantProvider: { grant },
            rootProvider: { bobDir },
            nowMs: { now }
        )
        let silenced = await deliver(processor, request: makeNotificationRequest())
        XCTAssertFalse(silenced.hasSound)
        XCTAssertEqual(silenced.interruptionLevel, .passive)
        XCTAssertEqual(silenced.title, "")
        XCTAssertEqual(silenced.body, String(localized: "You have a new message."))
        XCTAssertEqual(silenced.categoryIdentifier, "")

        // VIP sender breaks through normally.
        let msg2 = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Hey VIP", createdAt: now + 10, now: now + 10, silent: false)
        let env2 = try makeEnvelopeJSON(
            routed: msg2, peer: env.alice, displayName: "Alice", acceptedAt: Double(now + 10) / 1_000.0)
        let vipGate: [String: Any] = [
            "isActive": true,
            "expiresAtMs": now + 60_000,
            "vipPeerIds": [env.alice.uuidString.lowercased()]
        ]
        try JSONSerialization.data(withJSONObject: vipGate).write(to: gateURL)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: env2)
        }
        let vipDelivered = await deliver(processor, request: makeNotificationRequest())
        XCTAssertTrue(vipDelivered.hasSound)
        XCTAssertNotEqual(vipDelivered.interruptionLevel, .passive)
        XCTAssertEqual(vipDelivered.title, "Alice")
        XCTAssertEqual(vipDelivered.body, "Hey VIP")

        // Expired gate does NOT silence non-VIP.
        let msg3 = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "After expiry", createdAt: now + 20, now: now + 20, silent: false)
        let env3 = try makeEnvelopeJSON(
            routed: msg3, peer: env.alice, displayName: "Alice", acceptedAt: Double(now + 20) / 1_000.0)
        let expiredGate: [String: Any] = [
            "isActive": true,
            "expiresAtMs": now - 1,
            "vipPeerIds": []
        ]
        try JSONSerialization.data(withJSONObject: expiredGate).write(to: gateURL)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: env3)
        }
        let expiredDelivered = await deliver(processor, request: makeNotificationRequest())
        XCTAssertTrue(expiredDelivered.hasSound)
        XCTAssertNotEqual(expiredDelivered.interruptionLevel, .passive)
    }

    // MARK: - 3. Bundled Golden Wire Vectors: chat_features

    func testChatFeaturesGoldenWireVectors() throws {
        let bundle = Bundle(for: Self.self)
        let fixtureURL = try XCTUnwrap(bundle.url(forResource: "wire-vectors-v1", withExtension: "json"))
        let root = try XCTUnwrap(JSONSerialization.jsonObject(with: try Data(contentsOf: fixtureURL)) as? [String: Any])
        let section = try XCTUnwrap(root["chat_features"] as? [String: Any])
        let decoder = JSONDecoder()

        for entry in try XCTUnwrap(section["valid_features"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let parentText = try XCTUnwrap(entry["parent_text"] as? String)
            let wireJSON = try XCTUnwrap(entry["wire_json"] as? String)
            let wrapped = try decoder.decode(WireChatFeatures.self, from: Data(wireJSON.utf8))
            let valid = wrapped.value?.validated(in: parentText)
            XCTAssertNotNil(valid, "Expected valid chat_features for \(name)")
        }

        for entry in try XCTUnwrap(section["invalid_features"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let parentText = try XCTUnwrap(entry["parent_text"] as? String)
            let wireJSON = try XCTUnwrap(entry["wire_json"] as? String)
            let wrapped = try decoder.decode(WireChatFeatures.self, from: Data(wireJSON.utf8))
            XCTAssertNil(
                wrapped.value?.validated(in: parentText), "Expected invalid chat_features rejected for \(name)")
        }
    }

    // MARK: - 4. Real AccountDeletion.eraseLocal Full Purge (All Wave 5/6 Caches, Grants, Files & Schedulers)

    @MainActor
    func testAccountDeletionEraseLocalPurgesEveryStoreCacheGrantAndSchedulerWhilePreservingOtherAccount() async throws {
        let targetAccount = UUID()
        let otherAccount = UUID()
        let targetUser = "erase-target-\(UUID().uuidString)"
        let otherUser = "erase-other-\(UUID().uuidString)"

        let targetVault = try MessageVault(account: targetAccount)
        let otherVault = try MessageVault(account: otherAccount)
        let targetVaultDir = targetVault.url.deletingLastPathComponent()
        let otherVaultDir = otherVault.url.deletingLastPathComponent()

        let previousGrant = try? NotificationAccess.grant()
        let savedDefaultsKeys = [
            "onboardingStep", "knownLanguage", "targetLanguage", "immersionMode", "guestMode",
            "full-message-gestures-v1-seen", "voiceNoteCaptionsEnabled", "invitationUsername",
            "pendingNotificationPreviews", NativePronunciationStore.offlineOnlyDefaultsKey,
            AuthenticationManager.ephemeralNextSignInKey
        ]
        let savedDefaults: [(String, Any?)] = savedDefaultsKeys.map { ($0, UserDefaults.standard.object(forKey: $0)) }
        let savedPendingLink = try? KeychainStore.read(account: "pending-identity-link")
        defer {
            try? targetVault.close()
            try? otherVault.close()
            try? FileManager.default.removeItem(at: targetVaultDir)
            try? FileManager.default.removeItem(at: otherVaultDir)
            try? HistoryBackupStore.erasePrivateFiles(account: targetAccount)
            try? HistoryBackupStore.erasePrivateFiles(account: otherAccount)
            try? AttachmentRepository.eraseFiles(account: targetAccount)
            try? AttachmentRepository.eraseFiles(account: otherAccount)
            KeychainStore.delete(account: "messages-" + targetAccount.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + otherAccount.uuidString.lowercased())
            KeychainStore.delete(account: "profile-" + targetUser)
            KeychainStore.delete(account: "profile-" + otherUser)
            if let savedPendingLink {
                try? KeychainStore.save(savedPendingLink, account: "pending-identity-link")
            }
            NativePronunciationStore.shared.clearTransientCache()
            for (key, value) in savedDefaults {
                if let value {
                    UserDefaults.standard.set(value, forKey: key)
                } else {
                    UserDefaults.standard.removeObject(forKey: key)
                }
            }
            if let previousGrant {
                try? NotificationAccess.authorize(previousGrant)
            } else {
                try? NotificationAccess.revoke()
            }
        }

        // 1. Seed vaults (including ALL Groups v2 vault kinds!) & Keychain profile entries
        let allGroupsV2Kinds = GroupsV2SenderKeys.allDeviceVaultKinds + ["group-approved", "group-approved-history"]
        let seededGroupID = UUID().uuidString.lowercased()
        try targetVault.transaction {
            try targetVault.put("test", "k", Data("target".utf8))
            for kind in allGroupsV2Kinds {
                try targetVault.put(kind, "\(seededGroupID)/item", Data("target-\(kind)".utf8))
            }
        }
        try otherVault.transaction {
            try otherVault.put("test", "k", Data("keep".utf8))
            for kind in allGroupsV2Kinds {
                try otherVault.put(kind, "\(seededGroupID)/item", Data("keep-\(kind)".utf8))
            }
        }
        try KeychainStore.save(Data("p1".utf8), account: "profile-" + targetUser)
        try KeychainStore.save(Data("p2".utf8), account: "profile-" + otherUser)

        // 1B. Seed UserDefaults keys + Stage 2 pronunciation .vpack bucket/bloom/orphan files on shared store
        UserDefaults.standard.set(true, forKey: "voiceNoteCaptionsEnabled")
        UserDefaults.standard.set("invited_friend_handle", forKey: "invitationUsername")
        UserDefaults.standard.set(true, forKey: "pendingNotificationPreviews")
        UserDefaults.standard.set(true, forKey: NativePronunciationStore.offlineOnlyDefaultsKey)
        let pronShared = NativePronunciationStore.shared
        let pronBloom = VpackBloomFilter.build(language: "es", canonicalKeys: ["hola"], bitCount: 1_024, hashCount: 5)
        try pronShared.installBloomFilterData(pronBloom.encode(), language: "es", bucketCount: 512)
        let bucketRoot = try pronShared.storage.bucketCacheDirectory()
        let seededBucketDir = bucketRoot.appendingPathComponent("es", isDirectory: true)
        try FileManager.default.createDirectory(at: seededBucketDir, withIntermediateDirectories: true)
        let seededBucketVpack = seededBucketDir.appendingPathComponent("0a.vpack")
        let seededCoreOrphan = try pronShared.storage.corePacksDirectory()
            .appendingPathComponent(".es-core-v1.partial-erase-test")
        try FileManager.default.createDirectory(
            at: seededCoreOrphan.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data("bucket-vpack-bytes".utf8).write(to: seededBucketVpack)
        try Data("partial-orphan".utf8).write(to: seededCoreOrphan)
        XCTAssertTrue(FileManager.default.fileExists(atPath: seededBucketVpack.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: seededCoreOrphan.path))

        // 2. Seed NotificationAccess.grant() for targetAccount
        let targetKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + targetAccount.uuidString.lowercased()))
        try NotificationAccess.authorize(NotificationGrant(account: targetAccount, epoch: UUID(), key: targetKey))
        XCTAssertEqual(try NotificationAccess.grant()?.account, targetAccount)

        // 3. Seed AttachmentRepository files for both accounts
        let targetRepo = try AttachmentRepository(account: targetAccount)
        let otherRepo = try AttachmentRepository(account: otherAccount)
        let tmpPhoto = FileManager.default.temporaryDirectory.appendingPathComponent("erase-photo-\(UUID()).jpg")
        let img = UIGraphicsImageRenderer(size: CGSize(width: 32, height: 32)).image { ctx in
            UIColor.systemBlue.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 32, height: 32))
        }
        try XCTUnwrap(img.jpegData(compressionQuality: 0.8)).write(to: tmpPhoto)
        defer { try? FileManager.default.removeItem(at: tmpPhoto) }
        let targetManifest = try await targetRepo.prepare(source: tmpPhoto, kind: .photo)
        let otherManifest = try await otherRepo.prepare(source: tmpPhoto, kind: .photo)
        let targetAttURL = targetRepo.ciphertext(targetManifest.original)
        let otherAttURL = otherRepo.ciphertext(otherManifest.original)
        XCTAssertTrue(FileManager.default.fileExists(atPath: targetAttURL.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: otherAttURL.path))

        // 4. Seed HistoryBackupStore private files for both accounts
        let targetBackup = try HistoryBackupStore.temporaryURL(account: targetAccount)
        let otherBackup = try HistoryBackupStore.temporaryURL(account: otherAccount)
        try Data("b1".utf8).write(to: targetBackup)
        try Data("b2".utf8).write(to: otherBackup)
        XCTAssertTrue(FileManager.default.fileExists(atPath: targetBackup.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: otherBackup.path))

        // 5. Seed VoiceTranscriptCoordinator, ChatMediaDrawerThumbnailCache, and LocalPhotoVision shared caches
        let seededAttID = "erase-att-\(UUID().uuidString)"
        await VoiceTranscriptCoordinator.shared.cancelAndPurge(attachmentIDs: [seededAttID])
        let wasTranscriptPurged = await VoiceTranscriptCoordinator.shared.isPurged(seededAttID)
        XCTAssertTrue(wasTranscriptPurged)

        await ChatMediaDrawerThumbnailCache.shared.store(
            try XCTUnwrap(img.cgImage), account: targetAccount, attachmentID: seededAttID)
        let cachedThumbBefore = await ChatMediaDrawerThumbnailCache.shared.image(
            account: targetAccount, attachmentID: seededAttID)
        XCTAssertNotNil(cachedThumbBefore)

        await LocalPhotoVision.shared.cancelAndPurge(attachmentIDs: [seededAttID])
        let visionPurgedBefore = await LocalPhotoVision.shared.isPurged(seededAttID)
        XCTAssertTrue(visionPurgedBefore)

        // 6. Seed MessageReminderScheduler & CallMeSnoozeScheduler for BOTH target & other accounts
        let spyCenter = SpyReminderCenter()
        let peerID = UUID()
        let targetRem = MessageReminderScheduler.makeRequest(
            account: targetAccount, ref: .direct(peerID), messageID: UUID(),
            messageTimestampMs: 1_000, fireDate: Date().addingTimeInterval(3600))
        let otherRem = MessageReminderScheduler.makeRequest(
            account: otherAccount, ref: .direct(peerID), messageID: UUID(),
            messageTimestampMs: 1_000, fireDate: Date().addingTimeInterval(3600))
        try await spyCenter.add(targetRem.request)
        try await spyCenter.add(otherRem.request)

        let targetSnooze = try await CallMeSnoozeScheduler.scheduleSnooze(
            account: targetAccount, peer: peerID, pingID: UUID().uuidString.lowercased(), center: spyCenter)
        let otherSnooze = try await CallMeSnoozeScheduler.scheduleSnooze(
            account: otherAccount, peer: peerID, pingID: UUID().uuidString.lowercased(), center: spyCenter)
        guard case .scheduled(let targetSnoozeID) = targetSnooze,
            case .scheduled(let otherSnoozeID) = otherSnooze
        else {
            return XCTFail("Expected both snoozes scheduled")
        }

        // Execute awaitable AccountDeletion.eraseLocal!
        try targetVault.close()
        let record = DeletionRecord(
            account: targetAccount, userID: targetUser,
            secret: String(repeating: "s", count: 43), createdAt: Date(), phase: .requested)
        try await AccountDeletion.eraseLocal(record, reminderCenter: spyCenter)

        // Assert EVERY SINGLE store/cache/grant/file/scheduler is cleared for targetAccount!
        XCTAssertNil(try NotificationAccess.grant())
        XCTAssertFalse(FileManager.default.fileExists(atPath: targetVaultDir.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: targetBackup.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: targetAttURL.path))
        XCTAssertNil(try KeychainStore.read(account: "messages-" + targetAccount.uuidString.lowercased()))
        XCTAssertNil(try KeychainStore.read(account: "profile-" + targetUser))
        XCTAssertNil(UserDefaults.standard.object(forKey: "voiceNoteCaptionsEnabled"))
        XCTAssertNil(UserDefaults.standard.object(forKey: "invitationUsername"))
        XCTAssertNil(UserDefaults.standard.object(forKey: "pendingNotificationPreviews"))
        XCTAssertNil(UserDefaults.standard.object(forKey: NativePronunciationStore.offlineOnlyDefaultsKey))
        XCTAssertFalse(pronShared.hasCachedCatalog)
        XCTAssertFalse(FileManager.default.fileExists(atPath: seededBucketVpack.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: bucketRoot.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: seededCoreOrphan.path))

        let transcriptPurgedAfter = await VoiceTranscriptCoordinator.shared.isPurged(seededAttID)
        XCTAssertFalse(transcriptPurgedAfter)
        let thumbAfter = await ChatMediaDrawerThumbnailCache.shared.image(
            account: targetAccount, attachmentID: seededAttID)
        XCTAssertNil(thumbAfter)
        let visionPurgedAfter = await LocalPhotoVision.shared.isPurged(seededAttID)
        XCTAssertFalse(visionPurgedAfter)

        let remainingPending = spyCenter.allPendingIdentifiers()
        XCTAssertFalse(remainingPending.contains(targetRem.record.notificationIdentifier))
        XCTAssertFalse(remainingPending.contains(targetSnoozeID))

        // Assert otherAccount's data (including ALL Groups v2 vault kinds!), files, keys, and reminders remain 100% INTACT!
        XCTAssertEqual(try otherVault.transaction { try otherVault.get("test", "k") }, Data("keep".utf8))
        try otherVault.readTransaction {
            for kind in allGroupsV2Kinds {
                XCTAssertEqual(
                    try otherVault.get(kind, "\(seededGroupID)/item"), Data("keep-\(kind)".utf8),
                    "Other account's Groups v2 '\(kind)' data must remain untouched")
            }
        }
        XCTAssertTrue(FileManager.default.fileExists(atPath: otherBackup.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: otherAttURL.path))
        XCTAssertEqual(try KeychainStore.read(account: "profile-" + otherUser), Data("p2".utf8))
        XCTAssertTrue(remainingPending.contains(otherRem.record.notificationIdentifier))
        XCTAssertTrue(remainingPending.contains(otherSnoozeID))
    }

    // MARK: - Short Local Voice & Walkie Notification Transcripts

    private func makeVoiceManifest(
        durationMillis: Int = 6_400,
        transcriptPreview: String? = nil,
        transcriptLang: String? = nil
    ) -> AttachmentManifest {
        AttachmentManifest(
            version: 1,
            id: UUID().uuidString.lowercased(),
            kind: .voice,
            key: Data(repeating: 0x42, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(),
                role: "original",
                plaintextBytes: 4_096,
                ciphertextBytes: 4_124,
                ciphertextSHA256: String(repeating: "a", count: 64)
            ),
            thumbnail: nil,
            filename: "voice.m4a",
            contentType: "audio/mp4",
            width: nil,
            height: nil,
            durationMillis: durationMillis,
            transcript_preview: transcriptPreview,
            transcript_lang: transcriptLang
        )
    }

    func testAttachmentManifestBackwardCompatibleAndSanitizedTranscriptRoundTrip() throws {
        // Legacy JSON without transcript fields decodes cleanly and omits them on re-encode.
        let legacyID = UUID().uuidString.lowercased()
        let blobID = UUID().uuidString.lowercased()
        let legacyKeyB64 = Data(repeating: 0x11, count: 32).base64EncodedString()
        let legacySHA = String(repeating: "b", count: 64)
        let legacyJSON = """
            {
              "version": 1,
              "id": "\(legacyID)",
              "kind": "voice",
              "key": "\(legacyKeyB64)",
              "original": {
                "blob_id": "\(blobID)",
                "role": "original",
                "plaintext_bytes": 1024,
                "ciphertext_bytes": 1052,
                "ciphertext_sha256": "\(legacySHA)"
              },
              "filename": "voice.m4a",
              "content_type": "audio/mp4",
              "duration_ms": 4200
            }
            """.data(using: .utf8)!
        let decodedLegacy = try JSONDecoder().decode(AttachmentManifest.self, from: legacyJSON)
        try decodedLegacy.validate()
        XCTAssertNil(decodedLegacy.transcript_preview)
        XCTAssertNil(decodedLegacy.transcript_lang)
        let reencodedLegacy = String(decoding: try JSONEncoder().encode(decodedLegacy), as: UTF8.self)
        XCTAssertFalse(reencodedLegacy.contains("transcript_preview"))
        XCTAssertFalse(reencodedLegacy.contains("transcript_lang"))

        // Manifest with BiDi/control/multiline transcript sanitizes on decode and round-trips cleanly.
        let dirtyJSON = """
            {
              "version": 1,
              "id": "\(legacyID)",
              "kind": "voice",
              "key": "\(legacyKeyB64)",
              "original": {
                "blob_id": "\(blobID)",
                "role": "original",
                "plaintext_bytes": 1024,
                "ciphertext_bytes": 1052,
                "ciphertext_sha256": "\(legacySHA)"
              },
              "filename": "voice.m4a",
              "content_type": "audio/mp4",
              "duration_ms": 4200,
              "transcript_preview": "  Running\\u202E\\nlate\\t\\u2066now\\u2069\\u0000  ",
              "transcript_lang": " EN_us "
            }
            """.data(using: .utf8)!
        let decodedDirty = try JSONDecoder().decode(AttachmentManifest.self, from: dirtyJSON)
        try decodedDirty.validate()
        XCTAssertEqual(decodedDirty.transcript_preview, "Running late now")
        XCTAssertEqual(decodedDirty.transcript_lang, "en-us")
        let roundTrip = try JSONDecoder().decode(
            AttachmentManifest.self, from: JSONEncoder().encode(decodedDirty))
        XCTAssertEqual(roundTrip, decodedDirty)
    }

    func testShortVoiceTranscriptHelperSkipsLongClipsAndFailsOpenOnTimeout() async {
        final class FakeEngine: VoiceNoteTranscriptEngine, @unchecked Sendable {
            private let lock = NSLock()
            private var capCalls = 0
            private var transcribeCalls = 0
            let installedLangs: Set<String>
            let delayMs: UInt64
            let output: String

            init(installedLangs: Set<String>, delayMs: UInt64 = 0, output: String = "Hey there") {
                self.installedLangs = installedLangs
                self.delayMs = delayMs
                self.output = output
            }

            func counts() -> (cap: Int, transcribe: Int) {
                lock.withLock { (capCalls, transcribeCalls) }
            }

            func capability(for languageCode: String) async -> VoiceTranscriptCapability {
                lock.withLock { capCalls += 1 }
                if installedLangs.contains(languageCode) {
                    return .availableOffline(
                        engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                        localeIdentifier: "\(languageCode)-US",
                        maxAudioDurationMs: 180_000
                    )
                }
                return .unavailable(reason: .offlineAssetMissing)
            }

            func transcribe(
                audioURL: URL, languageCode: String, audioDurationMs: Int64
            ) async throws -> VoiceTranscriptMetadata {
                lock.withLock { transcribeCalls += 1 }
                if delayMs > 0 {
                    try await Task.sleep(for: .milliseconds(Int64(delayMs)))
                }
                return VoiceTranscriptMetadata(
                    engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                    languageCode: languageCode,
                    localeIdentifier: "\(languageCode)-US",
                    audioDurationMs: audioDurationMs,
                    segments: [VoiceTranscriptSegment(index: 0, text: output, startMs: 0, durationMs: 500)],
                    fullText: output,
                    generatedAtEpochMs: 1_765_500_000_000
                )
            }
        }

        let dummyURL = FileManager.default.temporaryDirectory.appendingPathComponent("short-clip-\(UUID()).m4a")

        // 1. Duration > 30s skips engine completely.
        let overLimitEngine = FakeEngine(installedLangs: ["en"])
        let overLimitResult = await ShortVoiceTranscriptHelper.transcribeShortClipBestEffort(
            audioURL: dummyURL,
            durationMs: 30_001,
            candidateLanguageCodes: ["en"],
            engine: overLimitEngine
        )
        XCTAssertNil(overLimitResult)
        XCTAssertEqual(overLimitEngine.counts().cap, 0)
        XCTAssertEqual(overLimitEngine.counts().transcribe, 0)

        // 2. Uninstalled model skips transcribe completely.
        let missingModelEngine = FakeEngine(installedLangs: [])
        let missingModelResult = await ShortVoiceTranscriptHelper.transcribeShortClipBestEffort(
            audioURL: dummyURL,
            durationMs: 4_000,
            candidateLanguageCodes: ["en"],
            engine: missingModelEngine
        )
        XCTAssertNil(missingModelResult)
        XCTAssertEqual(missingModelEngine.counts().cap, 1)
        XCTAssertEqual(missingModelEngine.counts().transcribe, 0)

        // 3. Slow engine hits timeout and fails open promptly.
        let slowEngine = FakeEngine(installedLangs: ["en"], delayMs: 2_500, output: "Too slow")
        let started = ProcessInfo.processInfo.systemUptime
        let timeoutResult = await ShortVoiceTranscriptHelper.transcribeShortClipBestEffort(
            audioURL: dummyURL,
            durationMs: 5_000,
            candidateLanguageCodes: ["en"],
            engine: slowEngine,
            timeoutSeconds: 0.15
        )
        let elapsed = ProcessInfo.processInfo.systemUptime - started
        XCTAssertNil(timeoutResult)
        XCTAssertLessThan(elapsed, 1.0)

        // 4. Installed fallback language succeeds and sanitizes output.
        let readyEngine = FakeEngine(installedLangs: ["es"], output: "  Hola\n\u{202E}amigos!  ")
        let ok = await ShortVoiceTranscriptHelper.transcribeShortClipBestEffort(
            audioURL: dummyURL,
            durationMs: 3_500,
            candidateLanguageCodes: ["en", "es"],
            engine: readyEngine
        )
        XCTAssertEqual(ok?.preview, "Hola amigos!")
        XCTAssertEqual(ok?.lang, "es")
    }

    func testNotificationServiceShowsVoiceTranscriptOnlyForUnlockedKnownSenderAndRedactsWhenHiddenOrRequest()
        async throws
    {
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // Known, trusted sender with voice note placeholder + walkie placeholder.
        let env = try makeFixture(acceptOnBob: true)
        defer {
            NotificationServiceMockProtocol.state.reset(handler: nil)
            env.cleanup()
        }
        let grant = env.grant
        let bobDir = env.bobDir
        let processor = NotificationServiceProcessor(
            sessionFactory: makeMockSessionFactory(),
            grantProvider: { grant },
            rootProvider: { bobDir },
            nowMs: { now }
        )

        let voiceManifest = makeVoiceManifest(
            transcriptPreview: "Meet me\u{202E} downstairs\nin five",
            transcriptLang: "en"
        )
        let routedVoice = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Voice message", createdAt: now, now: now,
            attachments: [voiceManifest])
        let voiceJSON = try makeEnvelopeJSON(
            routed: routedVoice, peer: env.alice, displayName: "Alice", acceptedAt: Double(now) / 1000.0)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: voiceJSON)
        }
        let deliveredVoice = await deliver(processor, request: makeNotificationRequest())
        XCTAssertEqual(deliveredVoice.title, "Alice")
        XCTAssertEqual(deliveredVoice.body, "🎤 \"Meet me downstairs in five\"")

        // Walkie-Talkie placeholder also shows instant transcript preview.
        let walkieManifest = makeVoiceManifest(transcriptPreview: "Coffee in ten?", transcriptLang: "en")
        let routedWalkie = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Voice walkie", createdAt: now + 10, now: now + 10,
            attachments: [walkieManifest])
        let walkieJSON = try makeEnvelopeJSON(
            routed: routedWalkie, peer: env.alice, displayName: "Alice", acceptedAt: Double(now + 10) / 1000.0)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: walkieJSON)
        }
        let deliveredWalkie = await deliver(processor, request: makeNotificationRequest())
        XCTAssertEqual(deliveredWalkie.body, "🎤 \"Coffee in ten?\"")

        // Hidden preview strictly redacts transcript_preview back to generic "Voice message".
        let hiddenManifest = makeVoiceManifest(transcriptPreview: "Top secret code 9999", transcriptLang: "en")
        let routedHidden = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Voice message", createdAt: now + 20, now: now + 20,
            attachments: [hiddenManifest])
        let hiddenJSON = try makeEnvelopeJSON(
            routed: routedHidden, peer: env.alice, displayName: "Alice", acceptedAt: Double(now + 20) / 1000.0)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: hiddenJSON)
        }
        let hiddenContent = UNMutableNotificationContent()
        hiddenContent.title = "Vipi"
        hiddenContent.body = "You have a new message."
        hiddenContent.sound = .default
        hiddenContent.userInfo = [
            "kind": "inbox_changed",
            "preview": String(repeating: "t", count: 120),
            "hide_preview": true
        ]
        let hiddenReq = UNNotificationRequest(identifier: UUID().uuidString, content: hiddenContent, trigger: nil)
        let deliveredHidden = await deliver(processor, request: hiddenReq)
        XCTAssertEqual(deliveredHidden.body, String(localized: "Voice message"))
        XCTAssertFalse(deliveredHidden.body.contains("9999"))

        // Unaccepted message request strictly redacts transcript_preview to "New message request".
        let reqEnv = try makeFixture(acceptOnBob: false)
        defer { reqEnv.cleanup() }
        let reqGrant = reqEnv.grant
        let reqBobDir = reqEnv.bobDir
        let reqProcessor = NotificationServiceProcessor(
            sessionFactory: makeMockSessionFactory(),
            grantProvider: { reqGrant },
            rootProvider: { reqBobDir },
            nowMs: { now }
        )
        let reqManifest = makeVoiceManifest(transcriptPreview: "Secret stranger snippet", transcriptLang: "en")
        let routedReq = try reqEnv.aliceCore.queue(
            id: UUID(), peer: reqEnv.bob, text: "Voice message", createdAt: now, now: now,
            attachments: [reqManifest])
        let reqJSON = try makeEnvelopeJSON(
            routed: routedReq, peer: reqEnv.alice, displayName: "Stranger", acceptedAt: Double(now) / 1000.0)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: reqJSON)
        }
        let deliveredReq = await deliver(reqProcessor, request: makeNotificationRequest())
        XCTAssertEqual(deliveredReq.body, String(localized: "New message request"))
        XCTAssertFalse(deliveredReq.body.contains("stranger"))
    }

    func testNotificationServiceDeduplicatesRepeatedVoiceMessageAndRespectsCaptionOptOut() async throws {
        let env = try makeFixture(acceptOnBob: true)
        defer {
            NotificationServiceMockProtocol.state.reset(handler: nil)
            NotificationAccess.clearVoiceNoteCaptionsPreference(root: env.bobDir)
            env.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        final class FinishLog: @unchecked Sendable {
            let lock = NSLock()
            var entries: [(NotificationServiceProcessor.FinishOutcome, Bool, Bool)] = []
            func append(_ entry: (NotificationServiceProcessor.FinishOutcome, Bool, Bool)) {
                lock.withLock { entries.append(entry) }
            }
            func snapshot() -> [(NotificationServiceProcessor.FinishOutcome, Bool, Bool)] {
                lock.withLock { entries }
            }
        }
        let finishLog = FinishLog()
        let bobGrant = env.grant
        let bobDir = env.bobDir
        let processor = NotificationServiceProcessor(
            sessionFactory: makeMockSessionFactory(),
            grantProvider: { bobGrant },
            rootProvider: { bobDir },
            nowMs: { now },
            onFinish: { outcome, _, decrypted, repeated in
                finishLog.append((outcome, decrypted, repeated))
            }
        )

        // 1. First delivery with captions enabled emits consolidated preview once (repeated == false).
        NotificationAccess.setVoiceNoteCaptionsAllowed(true, root: bobDir)
        let msgID = UUID()
        let manifest = makeVoiceManifest(transcriptPreview: "Pick up fresh bread", transcriptLang: "en")
        let routed = try env.aliceCore.queue(
            id: msgID, peer: env.bob, text: "Voice message", createdAt: now, now: now,
            attachments: [manifest])
        let envelopeJSON = try makeEnvelopeJSON(
            routed: routed, peer: env.alice, displayName: "Alice", acceptedAt: Double(now) / 1000.0)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: envelopeJSON)
        }
        let first = await deliver(processor, request: makeNotificationRequest())
        XCTAssertEqual(first.body, "🎤 \"Pick up fresh bread\"")
        XCTAssertEqual(first.localMessage?.lowercased(), msgID.uuidString.lowercased())

        // 2. Second delivery of the exact same message_id returns repeated == true with identical identifier.
        let second = await deliver(processor, request: makeNotificationRequest())
        XCTAssertEqual(second.body, "🎤 \"Pick up fresh bread\"")
        XCTAssertEqual(second.localMessage?.lowercased(), msgID.uuidString.lowercased())
        let logAfterRepeat = finishLog.snapshot()
        XCTAssertEqual(logAfterRepeat.count, 2)
        XCTAssertEqual(logAfterRepeat[0].2, false)
        XCTAssertEqual(logAfterRepeat[1].2, true)

        // 3. Disabling local voiceNoteCaptionsEnabled hides transcript_preview even when hide_preview is absent!
        NotificationAccess.setVoiceNoteCaptionsAllowed(false, root: bobDir)
        let optedOutManifest = makeVoiceManifest(transcriptPreview: "Private medical note 7744", transcriptLang: "en")
        let routedOptOut = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Voice message", createdAt: now + 30, now: now + 30,
            attachments: [optedOutManifest])
        let optedOutJSON = try makeEnvelopeJSON(
            routed: routedOptOut, peer: env.alice, displayName: "Alice", acceptedAt: Double(now + 30) / 1000.0)
        NotificationServiceMockProtocol.state.reset { _ in
            NotificationServiceMockProtocol.MockResponse(statusCode: 200, body: optedOutJSON)
        }
        let deliveredOptOut = await deliver(processor, request: makeNotificationRequest())
        XCTAssertEqual(deliveredOptOut.body, String(localized: "Voice message"))
        XCTAssertFalse(deliveredOptOut.body.contains("7744"))
    }
}
