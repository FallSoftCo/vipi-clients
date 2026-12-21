import AVFoundation
import Foundation
import LibSignalClient
import PushKit
import UserNotifications
import VipiCore
import WorkOS
import XCTest

@testable import Vipi

private final class I13MockURLProtocol: URLProtocol, @unchecked Sendable {
    struct MockResponse: Sendable {
        let statusCode: Int
        let body: Data
        let headers: [String: String]

        init(
            statusCode: Int = 200, body: Data = Data(), headers: [String: String] = ["Content-Type": "application/json"]
        ) {
            self.statusCode = statusCode
            self.body = body
            self.headers = headers
        }
    }

    final class State: @unchecked Sendable {
        private let lock = NSLock()
        private var handler: (@Sendable (URLRequest) -> MockResponse)?

        func reset(handler: (@Sendable (URLRequest) -> MockResponse)?) {
            lock.withLock { self.handler = handler }
        }

        func respond(to request: URLRequest) -> MockResponse {
            let h = lock.withLock { handler }
            return h?(request) ?? MockResponse(statusCode: 500)
        }
    }

    static let state = State()

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let spec = Self.state.respond(to: request)
        let url = request.url ?? NotificationServiceProcessor.defaultEndpoint
        let response = HTTPURLResponse(
            url: url, statusCode: spec.statusCode, httpVersion: "HTTP/1.1", headerFields: spec.headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        if !spec.body.isEmpty {
            client?.urlProtocol(self, didLoad: spec.body)
        }
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

@MainActor
private final class I13SpyCallKit: CallKitManaging {
    var onStartOutgoing: ((UUID) -> Void)?
    var onAnswerCall: ((UUID) -> Void)?
    var onEndCall: ((UUID) -> Void)?
    var onSetMuted: ((UUID, Bool) -> Void)?
    var onProviderDidReset: (() -> Void)?
    var onAudioSessionActivated: ((AVAudioSession) -> Void)?
    var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?

    private(set) var reportedIncoming: [UUID] = []
    private(set) var updatedCalls: [(UUID, String, String)] = []
    private(set) var endedCalls: [(UUID, CallHangupReason)] = []
    private(set) var discardedUUIDs: [UUID] = []

    func reportIncomingCallSynchronously(
        callUUID: UUID, peerDisplayName: String, peerHandle: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        reportedIncoming.append(callUUID)
        completion(nil)
    }

    func reportIncomingVoipCall(
        callUUID: UUID, placeholderName: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        reportedIncoming.append(callUUID)
        completion(nil)
    }

    func updateIncomingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
        updatedCalls.append((callUUID, peerDisplayName, peerHandle))
    }

    func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {}
    func requestStartOutgoingCall(
        callUUID: UUID, peerDisplayName: String, peerHandle: String, previewsAllowed: Bool
    ) {}
    func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
        completion(nil)
    }
    func reportOutgoingCallConnecting(callUUID: UUID) {}
    func reportOutgoingCallConnected(callUUID: UUID) {}
    func requestEndCall(callUUID: UUID) {}
    func requestSetMuted(callUUID: UUID, muted: Bool) {}

    func reportCallEnded(callUUID: UUID, reason: CallHangupReason) {
        endedCalls.append((callUUID, reason))
    }

    func discardQueuedActions(for callUUID: UUID) {
        discardedUUIDs.append(callUUID)
    }
}

@MainActor
private final class I13ScriptedTransport: ChatTransport {
    struct RecordedRequest: Sendable {
        let method: String
        let path: String
        let body: Data?
    }

    var recorded: [RecordedRequest] = []
    var postMessageHandler: (@MainActor (RecordedRequest) throws -> Data)?

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        let req = RecordedRequest(method: method, path: path, body: body)
        recorded.append(req)
        if method == "GET" && path == "/v1/messages/pending" {
            return try JSONDecoder().decode(T.self, from: Data(#"{"messages":[],"next_cursor":null}"#.utf8))
        }
        if method == "POST" && path == "/v1/messages" {
            if let handler = postMessageHandler {
                let data = try handler(req)
                return try JSONDecoder().decode(T.self, from: data)
            }
            return try JSONDecoder().decode(T.self, from: Data(#"{"state":"accepted"}"#.utf8))
        }
        if method == "POST" && path.hasSuffix("/receipts") {
            return try JSONDecoder().decode(T.self, from: Data(#"{"acknowledged":[],"read":[]}"#.utf8))
        }
        if method == "GET" && path == "/v1/keys" {
            return try JSONDecoder().decode(
                T.self, from: Data(#"{"revision":1,"remaining":50,"has_last_resort_kem":true}"#.utf8))
        }
        throw ServiceFailure(status: 404, code: "unexpected_route")
    }
}

final class I13AuditFixesTests: XCTestCase {
    private static let validSha256 =
        "00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF"

    private static let validSDP =
        [
            "v=0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "a=ice-ufrag:ufrag1234",
            "a=ice-pwd:password12345678901234",
            "a=fingerprint:sha-256 \(validSha256)",
            "a=rtpmap:111 opus/48000/2"
        ].joined(separator: "\r\n") + "\r\n"

    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("\(prefix)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func makeCertificate(
        senderUUID: UUID, identityPub: PublicKey, trustRootPriv: PrivateKey, expiresMs: UInt64
    ) throws -> Data {
        let serverPriv = PrivateKey.generate()
        let serverCert = try ServerCertificate(keyId: 1, publicKey: serverPriv.publicKey, trustRoot: trustRootPriv)
        let senderAddr = try SealedSenderAddress(e164: nil, uuidString: senderUUID.uuidString.lowercased(), deviceId: 1)
        let senderCert = try SenderCertificate(
            sender: senderAddr, publicKey: identityPub, expiration: expiresMs,
            signerCertificate: serverCert, signerKey: serverPriv)
        return senderCert.serialize()
    }

    private func makeMockNSESessionFactory() -> @Sendable () -> URLSession {
        {
            let config = URLSessionConfiguration.ephemeral
            config.protocolClasses = [I13MockURLProtocol.self]
            config.httpShouldSetCookies = false
            config.urlCache = nil
            return URLSession(configuration: config, delegate: NotificationServiceRefuseRedirects(), delegateQueue: nil)
        }
    }

    private struct DeliveredNotificationSnapshot: Sendable {
        let title: String
        let body: String
        let hasSound: Bool
    }

    private func deliver(
        _ processor: NotificationServiceProcessor,
        request: UNNotificationRequest
    ) async -> DeliveredNotificationSnapshot {
        await withCheckedContinuation { cont in
            processor.didReceive(request) { content in
                cont.resume(
                    returning: DeliveredNotificationSnapshot(
                        title: content.title, body: content.body, hasSound: content.sound != nil))
            }
        }
    }

    private func makeClaim(
        peer: UUID, deviceID: UUID, pub: KeyPublication, requestID: UUID = UUID()
    ) -> ClaimedKeys {
        ClaimedKeys(
            request_id: requestID, user_id: peer, device_id: deviceID, signal_device_id: 1,
            registration_id: pub.registration_id, identity_key: pub.identity_key,
            signed: pub.signed, one_time: pub.one_time.first, last_resort_kem: pub.last_resort_kem)
    }

    private func makeSealedPairFixture(
        prefix: String
    ) throws -> (
        root: URL,
        alice: UUID, bob: UUID,
        aliceVault: MessageVault, bobVault: MessageVault,
        aliceCore: MessagingCore, bobCore: MessagingCore,
        trustRootPriv: PrivateKey,
        nowMs: Int64,
        cleanup: () -> Void
    ) {
        let alice = UUID()
        let bob = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let expiresMs = UInt64(nowMs) + 86_400_000
        let root = try makeTempDir(prefix)
        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]
        let aliceVault = try MessageVault(account: alice, directory: root)
        let bobVault = try MessageVault(account: bob, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)

        let bobPub = try bobCore.keys.publication(now: nowMs)
        let alicePub = try aliceCore.keys.publication(now: nowMs)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: reqID,
            response: makeClaim(peer: bob, deviceID: bobCore.device.id, pub: bobPub, requestID: reqID))

        let aliceCert = try makeCertificate(
            senderUUID: alice, identityPub: try PublicKey(alicePub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        let bobCert = try makeCertificate(
            senderUUID: bob, identityPub: try PublicKey(bobPub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        try aliceCore.keys.saveSenderCertificate(aliceCert, expiresMs: expiresMs, serverNowMs: nowMs)
        try bobCore.keys.saveSenderCertificate(bobCert, expiresMs: expiresMs, serverNowMs: nowMs)

        try aliceVault.transaction {
            try aliceVault.put("local", "registered-device", Data(aliceCore.device.id.uuidString.lowercased().utf8))
            try aliceVault.put("local", "initialized", Data([1]))
            try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob)
        }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "initialized", Data([1]))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
        }

        // Send 1 Alice -> Bob message so Bob has a live Double Ratchet session + pinned peer-device.
        let helloID = UUID()
        let routed = try aliceCore.queue(
            id: helloID, peer: bob, text: "Hello", createdAt: nowMs, now: nowMs, senderName: "Alice")
        let wire = RoutedMessage.Received(
            id: helloID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs),
            cipher_type: 4, ciphertext: routed.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: nowMs)
        _ = try bobCore.receiveIncoming(wire, account: bob, now: nowMs)

        let cleanup = {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }
        return (root, alice, bob, aliceVault, bobVault, aliceCore, bobCore, trustRootPriv, nowMs, cleanup)
    }

    // MARK: - 1. P1 #12: Cold-Launch Remaining-TTL Ring Timeout & Cancellation

    @MainActor func testColdLaunchRingTimeoutEndsCallUnansweredAndHonorsRemainingOfferTTL() async throws {
        let ticket = String(repeating: "a", count: 96)
        let callID = UUID()
        let wallNow: Int64 = 1_765_500_000_000
        let offer = CallSignalPayload.makeOffer(
            callID: callID, sdp: Self.validSDP, sentAtMs: wallNow - 44_850)
        let spyKit = I13SpyCallKit()
        let bridge = PushKitBridge(
            callKit: spyKit,
            headlessOfferFetcher: { _ in
                PushKitBridge.HeadlessVoipOffer(
                    callID: callID, peerName: "Alice", peerHandle: "alice",
                    peer: UUID(), signal: offer, previewsAllowed: true)
            },
            clockMs: { 10_000 },
            wallClockMs: { wallNow },
            coldLaunchRingTimeoutMs: 45_000)

        let done = expectation(description: "headless resolve finished")
        let uuid = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticket, type: .voIP) { done.fulfill() })
        await fulfillment(of: [done], timeout: 2.0)

        XCTAssertEqual(bridge.pendingColdLaunchRingTimeoutCountForTesting, 1)
        XCTAssertTrue(spyKit.endedCalls.isEmpty)

        // ~150 ms remained on the 45 s offer TTL; wait for the timeout to fire `.missed` (.unanswered).
        try await Task.sleep(for: .milliseconds(350))
        XCTAssertEqual(spyKit.endedCalls.count, 1)
        XCTAssertEqual(spyKit.endedCalls.first?.0, uuid)
        XCTAssertEqual(spyKit.endedCalls.first?.1, .missed)
        XCTAssertTrue(bridge.pendingColdLaunchCalls.isEmpty)
        XCTAssertEqual(bridge.pendingColdLaunchRingTimeoutCountForTesting, 0)

        // Already-expired offer ends immediately with `.missed` without scheduling a timer.
        let expiredCallID = UUID()
        let expiredOffer = CallSignalPayload.makeOffer(
            callID: expiredCallID, sdp: Self.validSDP, sentAtMs: wallNow - 50_000)
        let spyExpired = I13SpyCallKit()
        let bridgeExpired = PushKitBridge(
            callKit: spyExpired,
            headlessOfferFetcher: { _ in
                PushKitBridge.HeadlessVoipOffer(
                    callID: expiredCallID, peerName: "Alice", peerHandle: "alice",
                    peer: UUID(), signal: expiredOffer, previewsAllowed: true)
            },
            clockMs: { 10_000 },
            wallClockMs: { wallNow })
        let expiredDone = expectation(description: "expired resolve finished")
        let expiredUUID = try XCTUnwrap(
            bridgeExpired.handleIncomingVoipPush(ticket: ticket, type: .voIP) { expiredDone.fulfill() })
        await fulfillment(of: [expiredDone], timeout: 2.0)
        XCTAssertEqual(spyExpired.endedCalls.first?.0, expiredUUID)
        XCTAssertEqual(spyExpired.endedCalls.first?.1, .missed)
        XCTAssertTrue(bridgeExpired.pendingColdLaunchCalls.isEmpty)
        XCTAssertEqual(bridgeExpired.pendingColdLaunchRingTimeoutCountForTesting, 0)
    }

    @MainActor func testColdLaunchRingTimeoutCancelsCleanlyOnResetAndClear() async throws {
        let ticket = String(repeating: "b", count: 96)
        let callID = UUID()
        let spyKit = I13SpyCallKit()
        let bridge = PushKitBridge(
            callKit: spyKit,
            headlessOfferFetcher: { _ in
                PushKitBridge.HeadlessVoipOffer(
                    callID: callID, peerName: "Alice", peerHandle: "alice",
                    peer: UUID(), signal: nil, previewsAllowed: true)
            },
            clockMs: { 5_000 },
            coldLaunchRingTimeoutMs: 200)

        let done1 = expectation(description: "first resolve")
        let uuid1 = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticket, type: .voIP) { done1.fulfill() })
        await fulfillment(of: [done1], timeout: 2.0)
        XCTAssertEqual(bridge.pendingColdLaunchRingTimeoutCountForTesting, 1)

        // CallKit provider reset cancels pending ring timeout AND clears pending cold-launch calls.
        bridge.handleCallKitProviderDidReset()
        XCTAssertEqual(bridge.pendingColdLaunchRingTimeoutCountForTesting, 0)
        XCTAssertTrue(bridge.pendingColdLaunchCalls.isEmpty)
        try await Task.sleep(for: .milliseconds(300))
        XCTAssertTrue(spyKit.endedCalls.isEmpty, "Cancelled resetEpoch timer must not end call after reset")
        bridge.clearCallState(callID: callID, provisionalUUID: uuid1)

        // Explicit clearCallState cancels pending ring timeout cleanly.
        let done2 = expectation(description: "second resolve")
        let uuid2 = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticket, type: .voIP) { done2.fulfill() })
        await fulfillment(of: [done2], timeout: 2.0)
        XCTAssertEqual(bridge.pendingColdLaunchRingTimeoutCountForTesting, 1)
        bridge.clearCallState(callID: callID, provisionalUUID: uuid2)
        XCTAssertEqual(bridge.pendingColdLaunchRingTimeoutCountForTesting, 0)
        try await Task.sleep(for: .milliseconds(300))
        XCTAssertTrue(spyKit.endedCalls.isEmpty)

        // detach() cancels pending ring timeout cleanly and ends provisional CallKit call.
        let done3 = expectation(description: "third resolve")
        let uuid3 = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticket, type: .voIP) { done3.fulfill() })
        await fulfillment(of: [done3], timeout: 2.0)
        XCTAssertEqual(bridge.pendingColdLaunchRingTimeoutCountForTesting, 1)
        bridge.detach()
        XCTAssertEqual(bridge.pendingColdLaunchRingTimeoutCountForTesting, 0)
        XCTAssertEqual(spyKit.endedCalls.count, 1)
        XCTAssertEqual(spyKit.endedCalls.first?.0, uuid3)
        try await Task.sleep(for: .milliseconds(300))
        XCTAssertEqual(spyKit.endedCalls.count, 1)
    }

    // MARK: - 2. P1 #12: Non-VoIP / Expired Call Push Copy

    func testNonVoipAndExpiredCallPushesDoNotRenderGenericMessageCopy() async throws {
        let fx = try makeSealedPairFixture(prefix: "i13-nse-call")
        defer {
            I13MockURLProtocol.state.reset(handler: nil)
            fx.cleanup()
        }
        let bobConsent = NotificationConsent(now: Date(timeIntervalSinceNow: -2))
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + fx.bob.uuidString.lowercased()))
        try fx.bobVault.transaction {
            try fx.bobVault.put("local", "outside-previews", JSONEncoder().encode(bobConsent))
        }
        let grant = NotificationGrant(account: fx.bob, epoch: bobConsent.epoch, key: bobKey)
        let rootURL = fx.root
        let trustRootPub = fx.trustRootPriv.publicKey
        let testNowMs = fx.nowMs + 100
        let processor = NotificationServiceProcessor(
            sessionFactory: makeMockNSESessionFactory(),
            grantProvider: { grant },
            rootProvider: { rootURL },
            trustRoots: [trustRootPub],
            nowMs: { testNowMs })

        // 1. Fresh non-VoIP call fallback without grant labels clearly as "Incoming voice call".
        let noGrantProcessor = NotificationServiceProcessor(
            sessionFactory: makeMockNSESessionFactory(),
            grantProvider: { nil },
            rootProvider: { rootURL },
            trustRoots: [trustRootPub],
            nowMs: { testNowMs })
        let fallbackContent = UNMutableNotificationContent()
        fallbackContent.title = "Vipi"
        fallbackContent.body = "You have a new message."
        fallbackContent.sound = .default
        fallbackContent.userInfo = [
            "kind": "inbox_changed",
            "urgency": "call",
            "preview": String(repeating: "p", count: 96)
        ]
        let fallbackDelivered = await deliver(
            noGrantProcessor,
            request: UNNotificationRequest(identifier: UUID().uuidString, content: fallbackContent, trigger: nil))
        XCTAssertEqual(fallbackDelivered.body, String(localized: "Incoming voice call"))
        XCTAssertNotEqual(fallbackDelivered.body, "You have a new message.")

        // 2. Expired call offer (>45s) renders muted "Call ended" instead of "You have a new message.".
        let staleOffer = CallSignalPayload.makeOffer(
            callID: UUID(), sdp: Self.validSDP, sentAtMs: fx.nowMs - 50_000)
        let routedStale = try fx.aliceCore.queue(
            id: UUID(), peer: fx.bob, text: staleOffer.fallbackText(),
            createdAt: fx.nowMs + 10, now: fx.nowMs + 10, silent: false, callSignal: staleOffer)
        let stalePayload: [String: Any] = [
            "id": routedStale.envelope.id.uuidString.lowercased(),
            "peer": fx.alice.uuidString.lowercased(),
            "display_name": "Alice",
            "accepted_at": Double(fx.nowMs + 10) / 1_000.0,
            "accepted_at_ms": fx.nowMs + 10,
            "messages": [
                [
                    "id": routedStale.envelope.id.uuidString.lowercased(),
                    "sender_id": fx.alice.uuidString.lowercased(),
                    "sender_device_id": fx.aliceCore.device.id.uuidString.lowercased(),
                    "recipient_device_id": fx.bobCore.device.id.uuidString.lowercased(),
                    "created_at": RoutedMessage.formatISO8601UTC(epochMs: fx.nowMs + 10),
                    "cipher_type": routedStale.envelope.type,
                    "ciphertext": routedStale.envelope.ciphertext.base64EncodedString()
                ]
            ]
        ]
        let staleJSON = try JSONSerialization.data(withJSONObject: stalePayload)
        I13MockURLProtocol.state.reset { _ in
            I13MockURLProtocol.MockResponse(statusCode: 200, body: staleJSON)
        }
        let staleDelivered = await deliver(
            processor,
            request: UNNotificationRequest(identifier: UUID().uuidString, content: fallbackContent, trigger: nil))
        XCTAssertEqual(staleDelivered.body, String(localized: "Call ended"))
        XCTAssertFalse(staleDelivered.hasSound)

        // 3. Non-offer call signal (hangup) also renders muted "Call ended".
        let hangup = CallSignalPayload.makeHangup(callID: UUID(), reason: .missed, sentAtMs: fx.nowMs + 20)
        let routedHangup = try fx.aliceCore.queue(
            id: UUID(), peer: fx.bob, text: hangup.fallbackText(),
            createdAt: fx.nowMs + 20, now: fx.nowMs + 20, silent: true, callSignal: hangup)
        let hangupPayload: [String: Any] = [
            "id": routedHangup.envelope.id.uuidString.lowercased(),
            "peer": fx.alice.uuidString.lowercased(),
            "display_name": "Alice",
            "accepted_at": Double(fx.nowMs + 20) / 1_000.0,
            "accepted_at_ms": fx.nowMs + 20,
            "messages": [
                [
                    "id": routedHangup.envelope.id.uuidString.lowercased(),
                    "sender_id": fx.alice.uuidString.lowercased(),
                    "sender_device_id": fx.aliceCore.device.id.uuidString.lowercased(),
                    "recipient_device_id": fx.bobCore.device.id.uuidString.lowercased(),
                    "created_at": RoutedMessage.formatISO8601UTC(epochMs: fx.nowMs + 20),
                    "cipher_type": routedHangup.envelope.type,
                    "ciphertext": routedHangup.envelope.ciphertext.base64EncodedString()
                ]
            ]
        ]
        let hangupJSON = try JSONSerialization.data(withJSONObject: hangupPayload)
        I13MockURLProtocol.state.reset { _ in
            I13MockURLProtocol.MockResponse(statusCode: 200, body: hangupJSON)
        }
        let hangupDelivered = await deliver(
            processor,
            request: UNNotificationRequest(identifier: UUID().uuidString, content: fallbackContent, trigger: nil))
        XCTAssertEqual(hangupDelivered.body, String(localized: "Call ended"))
        XCTAssertFalse(hangupDelivered.hasSound)

        // 4. HTTP 404 / already_delivered race for a committed expired call signal propagates suppression
        // from localVaultFallbackPreview -> muted "Call ended" (never "Incoming voice call" with sound).
        XCTAssertThrowsError(
            try NotificationEnvelope.localVaultFallbackPreview(
                grant: grant, vault: fx.bobVault, device: fx.bobCore.device,
                hintedMessageID: routedStale.envelope.id, nowMs: fx.nowMs + 100,
                checkGrant: { grant })
        ) { error in
            XCTAssertEqual(error as? CallNotificationSuppression, .expiredOffer)
        }
        let notFoundBody = try JSONSerialization.data(
            withJSONObject: ["error": "not_found", "message_id": routedStale.envelope.id.uuidString.lowercased()])
        I13MockURLProtocol.state.reset { _ in
            I13MockURLProtocol.MockResponse(statusCode: 404, body: notFoundBody)
        }
        let race404Delivered = await deliver(
            processor,
            request: UNNotificationRequest(identifier: UUID().uuidString, content: fallbackContent, trigger: nil))
        XCTAssertEqual(race404Delivered.body, String(localized: "Call ended"))
        XCTAssertFalse(race404Delivered.hasSound)
    }

    // MARK: - 3. Exact Integer-Millisecond ISO-8601 Formatting

    func testExactIntegerMillisecondISO8601AcrossAll1000MillisecondsAndLeapBoundaries() throws {
        // Base: 2026-12-20T15:04:05Z (exact UTC integer seconds)
        var components = DateComponents()
        components.calendar = Calendar(identifier: .gregorian)
        components.timeZone = TimeZone(secondsFromGMT: 0)
        components.year = 2026
        components.month = 12
        components.day = 20
        components.hour = 15
        components.minute = 4
        components.second = 5
        let baseSeconds = Int64(try XCTUnwrap(components.date).timeIntervalSince1970)
        let baseMs = baseSeconds * 1_000

        for ms in Int64(0)...Int64(999) {
            let expectedMs = String(format: "%03lld", ms)
            XCTAssertEqual(
                RoutedMessage.formatISO8601UTC(epochMs: baseMs + ms),
                "2026-12-20T15:04:05.\(expectedMs)Z",
                "Float rounding drift at ms=\(ms)")
        }

        // Exact epoch, pre-epoch, leap day 2000 & 2024, non-leap 2100.
        XCTAssertEqual(RoutedMessage.formatISO8601UTC(epochMs: 0), "1970-01-01T00:00:00.000Z")
        XCTAssertEqual(RoutedMessage.formatISO8601UTC(epochMs: -1), "1969-12-31T23:59:59.999Z")
        XCTAssertEqual(RoutedMessage.formatISO8601UTC(epochMs: 951_868_799_999), "2000-02-29T23:59:59.999Z")
        XCTAssertEqual(RoutedMessage.formatISO8601UTC(epochMs: 1_709_164_800_000), "2024-02-29T00:00:00.000Z")
        XCTAssertEqual(RoutedMessage.formatISO8601UTC(epochMs: 4_107_542_400_000), "2100-03-01T00:00:00.000Z")

        // RoutedMessage.sendData() must emit exact ms (e.g., .123 and .997).
        let msg = RoutedMessage(
            envelope: ChatEnvelope(
                id: UUID(), sender: UUID(), recipient: UUID(),
                createdAt: baseMs + 123, type: 4, ciphertext: Data(repeating: 0x01, count: 40)),
            senderDevice: UUID(), recipientDevice: UUID())
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: msg.sendData()) as? [String: Any])
        XCTAssertEqual(json["created_at"] as? String, "2026-12-20T15:04:05.123Z")
    }

    // MARK: - 4. P1 #15: Sealed Receipt Caching, Terminal Drops, 409 Recovery & 401 Rethrow

    @MainActor func testSealedDeliveryReceiptReusesCiphertextAcrossRetriesDropsTerminalAndRethrows401() async throws {
        let fx = try makeSealedPairFixture(prefix: "i13-sealed-dlv")
        defer { fx.cleanup() }

        let transport = I13ScriptedTransport()
        let chat = ChatSession(
            qualificationAPI: transport,
            userID: fx.bob.uuidString.lowercased(),
            ready: true,
            profile: ChatProfile(id: fx.bob, username: "bob", display_name: "Bob"),
            vault: fx.bobVault)
        chat.core = fx.bobCore
        chat.acceptedPeers.insert(fx.alice)

        // Seed 1 pending delivery receipt (bob already received Alice's hello message).
        let receiptIDs = try fx.bobCore.journal.pendingSealedDeliveryReceipts()[fx.alice] ?? []
        XCTAssertEqual(receiptIDs.count, 1)

        // Transient 503 x2, then 200 -> exact same body bytes & envelopeID, ratchet advances once!
        var seenBodies: [Data] = []
        var attempt = 0
        transport.postMessageHandler = { req in
            if let body = req.body { seenBodies.append(body) }
            attempt += 1
            if attempt <= 2 {
                throw ServiceFailure(status: 503, code: "service_unavailable")
            }
            return Data(#"{"state":"accepted"}"#.utf8)
        }
        await chat.synchronize()
        await chat.synchronize()
        XCTAssertEqual(seenBodies.count, 2)
        XCTAssertEqual(seenBodies[0], seenBodies[1], "Transient 503 retry must reuse identical ciphertext bytes")
        // Verify ratchet session bytes did not change on the 2nd retry!
        let sessionAfterRetry1 = try fx.bobVault.readTransaction {
            try fx.bobVault.get("session", fx.alice.uuidString.lowercased() + "/1")
        }
        let cachedAfterRetry = try fx.bobCore.cachedOrQueueSealedReceipt(
            ids: receiptIDs, kind: "delivery", peer: fx.alice, now: fx.nowMs + 5_000)
        let sessionAfterRetry2 = try fx.bobVault.readTransaction {
            try fx.bobVault.get("session", fx.alice.uuidString.lowercased() + "/1")
        }
        XCTAssertEqual(sessionAfterRetry1, sessionAfterRetry2, "Cached receipt reuse must not advance Double Ratchet")
        XCTAssertEqual(cachedAfterRetry?.body, seenBodies[0])

        await chat.synchronize()
        XCTAssertEqual(seenBodies.count, 3)
        XCTAssertEqual(seenBodies[0], seenBodies[2])
        XCTAssertTrue((try fx.bobCore.journal.pendingSealedDeliveryReceipts()).isEmpty)
        XCTAssertNil(
            try fx.bobVault.readTransaction {
                try fx.bobVault.get(
                    MessagingCore.sealedReceiptCacheKind, "delivery/" + fx.alice.uuidString.lowercased())
            })

        // Verify Alice can decrypt the cached receipt envelope cleanly.
        let jsonObj = try XCTUnwrap(JSONSerialization.jsonObject(with: seenBodies[2]) as? [String: Any])
        let wire = RoutedMessage.Received(
            id: try XCTUnwrap(UUID(uuidString: try XCTUnwrap(jsonObj["id"] as? String))),
            sender_id: nil, sender_device_id: nil, recipient_device_id: fx.aliceCore.device.id,
            created_at: try XCTUnwrap(jsonObj["created_at"] as? String),
            cipher_type: 4,
            ciphertext: try XCTUnwrap(Data(base64Encoded: try XCTUnwrap(jsonObj["ciphertext"] as? String))),
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: fx.nowMs)
        let outcome = try fx.aliceCore.receiveIncoming(wire, account: fx.alice, now: fx.nowMs)
        XCTAssertTrue(outcome.isReceipt)

        // Terminal HTTP statuses (400, 403, 404, 409 message_id_conflict, 410) drop queued receipt & cache cleanly.
        for (status, code) in [
            (400, "invalid_request"), (403, "blocked"), (404, "recipient_unavailable"),
            (409, "message_id_conflict"), (410, "message_expired")
        ] {
            let msgID = UUID()
            try fx.bobVault.transaction {
                try fx.bobCore.journal.queueSealedDeliveryReceiptInTransaction(id: msgID, peer: fx.alice)
            }
            transport.postMessageHandler = { _ in throw ServiceFailure(status: status, code: code) }
            await chat.synchronize()
            XCTAssertTrue(
                (try fx.bobCore.journal.pendingSealedDeliveryReceipts()).isEmpty,
                "HTTP \(status) \(code) must drop queued sealed delivery receipt")
            XCTAssertNil(
                try fx.bobVault.readTransaction {
                    try fx.bobVault.get(
                        MessagingCore.sealedReceiptCacheKind, "delivery/" + fx.alice.uuidString.lowercased())
                })
            XCTAssertFalse(
                chat.changedIdentities.contains(fx.alice),
                "HTTP \(status) \(code) must not falsely mark peer identity changed")
        }

        // 401 keeps queued receipt & cached ciphertext intact and sets needsReauthentication.
        let authMsgID = UUID()
        try fx.bobVault.transaction {
            try fx.bobCore.journal.queueSealedDeliveryReceiptInTransaction(id: authMsgID, peer: fx.alice)
        }
        transport.postMessageHandler = { _ in throw ServiceFailure(status: 401, code: "sign_in_required") }
        await chat.synchronize()
        XCTAssertTrue(chat.needsReauthentication)
        XCTAssertEqual(try fx.bobCore.journal.pendingSealedDeliveryReceipts()[fx.alice], [authMsgID])
        XCTAssertNotNil(
            try fx.bobVault.readTransaction {
                try fx.bobVault.get(
                    MessagingCore.sealedReceiptCacheKind, "delivery/" + fx.alice.uuidString.lowercased())
            })
        // Reset auth state for the 409 recipient_identity_changed check.
        chat.authenticationRecovery.authenticated()

        // 409 recipient_identity_changed drops queued receipt & cache AND triggers recordIdentityChange.
        transport.postMessageHandler = { _ in
            throw ServiceFailure(status: 409, code: "recipient_identity_changed")
        }
        await chat.synchronize()
        XCTAssertTrue((try fx.bobCore.journal.pendingSealedDeliveryReceipts()).isEmpty)
        XCTAssertTrue(chat.changedIdentities.contains(fx.alice))
        XCTAssertEqual(
            try fx.bobVault.readTransaction {
                try fx.bobVault.get("identity-change", fx.alice.uuidString.lowercased())
            },
            Data([1]))
    }

    @MainActor func testSealedReadReceiptReusesCiphertextDropsTerminalAndRethrows401() async throws {
        let fx = try makeSealedPairFixture(prefix: "i13-sealed-read")
        defer { fx.cleanup() }
        let incomingID = try XCTUnwrap(try fx.bobCore.journal.pendingSealedDeliveryReceipts()[fx.alice]?.first)
        try fx.bobCore.journal.removeSealedDeliveryReceipts([incomingID])

        let transport = I13ScriptedTransport()
        let chat = ChatSession(
            qualificationAPI: transport,
            userID: fx.bob.uuidString.lowercased(),
            ready: true,
            profile: ChatProfile(id: fx.bob, username: "bob", display_name: "Bob"),
            vault: fx.bobVault)
        chat.core = fx.bobCore
        chat.acceptedPeers.insert(fx.alice)
        chat.configureActivity(fx.bobVault)
        defer { chat.activity?.close() }

        // 1. Transient 503 x2 must cache & replay identical sealed read receipt bytes (zero plaintext `/receipts` leak).
        var readBodies: [Data] = []
        var calls = 0
        transport.postMessageHandler = { req in
            if let body = req.body { readBodies.append(body) }
            calls += 1
            if calls <= 2 {
                throw ServiceFailure(status: 503, code: "service_unavailable")
            }
            return Data(#"{"state":"accepted"}"#.utf8)
        }
        chat.visibleMessages(fx.alice, incoming: [incomingID], outgoing: [])
        try await Task.sleep(for: .milliseconds(350))
        let sessionAfterFirstSend = try fx.bobVault.readTransaction {
            try fx.bobVault.get("session", fx.alice.uuidString.lowercased() + "/1")
        }
        chat.activity?.wake()
        try await Task.sleep(for: .milliseconds(350))
        let sessionMidRetry = try fx.bobVault.readTransaction {
            try fx.bobVault.get("session", fx.alice.uuidString.lowercased() + "/1")
        }
        chat.activity?.wake()
        try await Task.sleep(for: .milliseconds(350))
        XCTAssertEqual(readBodies.count, 3)
        XCTAssertEqual(readBodies[0], readBodies[1])
        XCTAssertEqual(readBodies[0], readBodies[2])
        XCTAssertFalse(transport.recorded.contains { $0.path.hasSuffix("/receipts") })
        XCTAssertNotNil(sessionAfterFirstSend)
        XCTAssertEqual(
            sessionAfterFirstSend, sessionMidRetry,
            "Transient 503 retry for sealed read receipt must not advance Double Ratchet")
        XCTAssertTrue(
            try fx.bobVault.readTransaction {
                try fx.bobVault.ids("read-pending").isEmpty
            })
        XCTAssertNil(
            try fx.bobVault.readTransaction {
                try fx.bobVault.get(MessagingCore.sealedReceiptCacheKind, "read/" + fx.alice.uuidString.lowercased())
            })

        // 2. Seed another incoming message, fail with 409 recipient_identity_changed -> drops read-pending & marks identity change.
        let msg2ID = UUID()
        let routed2 = try fx.aliceCore.queue(
            id: msg2ID, peer: fx.bob, text: "Second", createdAt: fx.nowMs + 100, now: fx.nowMs + 100,
            senderName: "Alice")
        let wire2 = RoutedMessage.Received(
            id: msg2ID, sender_id: nil, sender_device_id: nil, recipient_device_id: fx.bobCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: fx.nowMs + 100),
            cipher_type: 4, ciphertext: routed2.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: fx.nowMs + 100)
        _ = try fx.bobCore.receiveIncoming(wire2, account: fx.bob, now: fx.nowMs + 100)
        try fx.bobCore.journal.removeSealedDeliveryReceipts([msg2ID])

        // 401 keeps read-pending & cached bytes intact and flips needsReauthentication.
        transport.postMessageHandler = { _ in throw ServiceFailure(status: 401, code: "sign_in_required") }
        chat.visibleMessages(fx.alice, incoming: [msg2ID], outgoing: [])
        try await Task.sleep(for: .milliseconds(350))
        XCTAssertTrue(chat.needsReauthentication)
        XCTAssertFalse(try fx.bobVault.readTransaction { try fx.bobVault.ids("read-pending").isEmpty })
        XCTAssertNotNil(
            try fx.bobVault.readTransaction {
                try fx.bobVault.get(MessagingCore.sealedReceiptCacheKind, "read/" + fx.alice.uuidString.lowercased())
            })

        // Clear auth error and return 409 recipient_identity_changed -> drops read-pending & cache + marks identity change.
        chat.authenticationRecovery.authenticated()
        transport.postMessageHandler = { _ in throw ServiceFailure(status: 409, code: "recipient_identity_changed") }
        chat.activity?.wake()
        try await Task.sleep(for: .milliseconds(350))
        XCTAssertTrue(try fx.bobVault.readTransaction { try fx.bobVault.ids("read-pending").isEmpty })
        XCTAssertNil(
            try fx.bobVault.readTransaction {
                try fx.bobVault.get(MessagingCore.sealedReceiptCacheKind, "read/" + fx.alice.uuidString.lowercased())
            })
        XCTAssertTrue(chat.changedIdentities.contains(fx.alice))
    }

    func testCachedSealedReceiptResealsWhenCertExpiresOrLegacyEntryLacksExpiry() throws {
        let fx = try makeSealedPairFixture(prefix: "i13-receipt-cert-exp")
        defer { fx.cleanup() }
        let msgID = try XCTUnwrap(try fx.bobCore.journal.pendingSealedDeliveryReceipts()[fx.alice]?.first)
        let first = try XCTUnwrap(
            try fx.bobCore.cachedOrQueueSealedReceipt(
                ids: [msgID], kind: "delivery", peer: fx.alice, now: fx.nowMs))
        let expiry = try XCTUnwrap(first.certExpiresMs)

        // Before expiry, cache returns identical bytes and envelopeID.
        let reused = try XCTUnwrap(
            try fx.bobCore.cachedOrQueueSealedReceipt(
                ids: [msgID], kind: "delivery", peer: fx.alice, now: expiry - 1))
        XCTAssertEqual(reused.envelopeID, first.envelopeID)
        XCTAssertEqual(reused.body, first.body)

        // Install a renewed SenderCertificate expiring later, then retry at >= old expiry -> must re-seal!
        let newExpiresMs = UInt64(expiry) + 86_400_000
        let bobPub = try fx.bobCore.keys.publication(now: expiry)
        let renewedCert = try makeCertificate(
            senderUUID: fx.bob, identityPub: try PublicKey(bobPub.identity_key),
            trustRootPriv: fx.trustRootPriv, expiresMs: newExpiresMs)
        try fx.bobCore.keys.saveSenderCertificate(renewedCert, expiresMs: newExpiresMs, serverNowMs: expiry)
        let resealed = try XCTUnwrap(
            try fx.bobCore.cachedOrQueueSealedReceipt(
                ids: [msgID], kind: "delivery", peer: fx.alice, now: expiry))
        XCTAssertNotEqual(resealed.envelopeID, first.envelopeID)
        XCTAssertNotEqual(resealed.body, first.body)
        XCTAssertEqual(resealed.certExpiresMs, Int64(newExpiresMs))

        // Legacy cached entry without certExpiresMs defaults to 0 and forces re-seal cleanly.
        let legacy = MessagingCore.CachedSealedReceipt(
            kind: "delivery", peer: fx.alice, recipientDevice: fx.aliceCore.device.id,
            messageIDs: [msgID], envelopeID: resealed.envelopeID, body: resealed.body, certExpiresMs: nil)
        try fx.bobVault.transaction {
            try fx.bobVault.put(
                MessagingCore.sealedReceiptCacheKind, "delivery/" + fx.alice.uuidString.lowercased(),
                JSONEncoder().encode(legacy))
        }
        let upgraded = try XCTUnwrap(
            try fx.bobCore.cachedOrQueueSealedReceipt(
                ids: [msgID], kind: "delivery", peer: fx.alice, now: expiry + 1))
        XCTAssertNotEqual(upgraded.envelopeID, resealed.envelopeID)
        XCTAssertEqual(upgraded.certExpiresMs, Int64(newExpiresMs))
    }

    // MARK: - 5. P1 #16: Large-Group (>25) Peer 2nd Reinstall Auto-Accept & group-sk-skip Purge

    func testLargeGroupPeerSecondReinstallAutoAcceptsAndPurgesSkipBackoffWhileProtectingVerifiedPeer() throws {
        let localID = UUID()
        let groupOnlyPeer = UUID()
        let verifiedPeer = UUID()
        let groupID = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let root = try makeTempDir("i13-large-group-reinstall")
        defer {
            try? FileManager.default.removeItem(at: root)
            for id in [localID, groupOnlyPeer, verifiedPeer] {
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            }
        }

        let localVault = try MessageVault(account: localID, directory: root)
        let localCore = try MessagingCore(vault: localVault)
        let v1Vault = try MessageVault(account: groupOnlyPeer, directory: root)
        let v1Core = try MessagingCore(vault: v1Vault)
        let v1Pub = try v1Core.keys.publication(now: nowMs)
        let req1 = UUID()
        _ = try localCore.keys.establishGroupPeer(
            peer: groupOnlyPeer, requestID: req1,
            response: makeClaim(peer: groupOnlyPeer, deviceID: v1Core.device.id, pub: v1Pub, requestID: req1))
        try? v1Vault.close()

        // 1st reinstall: plant group-sk-skip, then auto-accept in >25 group.
        let v2Dir = root.appendingPathComponent("v2", isDirectory: true)
        try FileManager.default.createDirectory(at: v2Dir, withIntermediateDirectories: true)
        let v2Vault = try MessageVault(account: groupOnlyPeer, directory: v2Dir)
        let v2Core = try MessagingCore(vault: v2Vault)
        let v2Pub = try v2Core.keys.publication(now: nowMs + 1_000)
        let skipRowKey = "\(groupID.uuidString.lowercased())/\(groupOnlyPeer.uuidString.lowercased())"
        try localVault.transaction {
            try localVault.put("group-sk-skip", skipRowKey, Data("stale".utf8))
        }
        let req2 = UUID()
        let dev2 = try localCore.keys.establishGroupPeer(
            peer: groupOnlyPeer, requestID: req2,
            response: makeClaim(peer: groupOnlyPeer, deviceID: v2Core.device.id, pub: v2Pub, requestID: req2),
            autoAcceptUnverifiedChange: true)
        XCTAssertEqual(dev2, v2Core.device.id)
        XCTAssertNil(try localVault.readTransaction { try localVault.get("group-sk-skip", skipRowKey) })
        XCTAssertEqual(
            try localVault.readTransaction {
                try localVault.get("identity-change", groupOnlyPeer.uuidString.lowercased())
            },
            SignalKeys.acceptedUnverifiedMarker)
        try? v2Vault.close()

        // 2nd reinstall: `acceptedUnverifiedMarker` is STILL present; auto-accept MUST succeed and purge skip!
        let v3Dir = root.appendingPathComponent("v3", isDirectory: true)
        try FileManager.default.createDirectory(at: v3Dir, withIntermediateDirectories: true)
        let v3Vault = try MessageVault(account: groupOnlyPeer, directory: v3Dir)
        let v3Core = try MessagingCore(vault: v3Vault)
        let v3Pub = try v3Core.keys.publication(now: nowMs + 2_000)
        try localVault.transaction {
            try localVault.put("group-sk-skip", skipRowKey, Data("stale-2".utf8))
        }
        let req3 = UUID()
        let dev3 = try localCore.keys.establishGroupPeer(
            peer: groupOnlyPeer, requestID: req3,
            response: makeClaim(peer: groupOnlyPeer, deviceID: v3Core.device.id, pub: v3Pub, requestID: req3),
            autoAcceptUnverifiedChange: true)
        XCTAssertEqual(dev3, v3Core.device.id)
        XCTAssertNil(try localVault.readTransaction { try localVault.get("group-sk-skip", skipRowKey) })
        XCTAssertEqual(
            try localVault.readTransaction {
                try localVault.get("identity-change", groupOnlyPeer.uuidString.lowercased())
            },
            SignalKeys.acceptedUnverifiedMarker,
            "Payment-lock marker must stay armed until explicit safety-number verification")
        try? v3Vault.close()

        // Unreviewed identity-change alert (`Data([1])`) must block auto-accept.
        try localVault.transaction {
            try localVault.put("identity-change", groupOnlyPeer.uuidString.lowercased(), Data([1]))
        }
        let unreviewedCheck = try localVault.readTransaction {
            try SignalKeys.canAutoAcceptLargeGroupIdentityChangeInTransaction(localVault, peer: groupOnlyPeer)
        }
        XCTAssertFalse(unreviewedCheck)

        // Verified peer must NEVER auto-accept identity change.
        let vp1Vault = try MessageVault(account: verifiedPeer, directory: root)
        let vp1Core = try MessagingCore(vault: vp1Vault)
        let vp1Pub = try vp1Core.keys.publication(now: nowMs)
        let vpReq1 = UUID()
        _ = try localCore.keys.establishGroupPeer(
            peer: verifiedPeer, requestID: vpReq1,
            response: makeClaim(peer: verifiedPeer, deviceID: vp1Core.device.id, pub: vp1Pub, requestID: vpReq1))
        let number = try XCTUnwrap(try localCore.securityNumber(peer: verifiedPeer))
        try localCore.setIdentityVerified(true, peer: verifiedPeer, compared: number)
        try? vp1Vault.close()

        let vp2Dir = root.appendingPathComponent("vp2", isDirectory: true)
        try FileManager.default.createDirectory(at: vp2Dir, withIntermediateDirectories: true)
        let vp2Vault = try MessageVault(account: verifiedPeer, directory: vp2Dir)
        let vp2Core = try MessagingCore(vault: vp2Vault)
        let vp2Pub = try vp2Core.keys.publication(now: nowMs + 3_000)
        let vpReq2 = UUID()
        XCTAssertThrowsError(
            try localCore.keys.establishGroupPeer(
                peer: verifiedPeer, requestID: vpReq2,
                response: makeClaim(peer: verifiedPeer, deviceID: vp2Core.device.id, pub: vp2Pub, requestID: vpReq2),
                autoAcceptUnverifiedChange: true))
        try? vp2Vault.close()
        try? localVault.close()
    }

    func testLargeGroupReceivePairwiseSKDMPurgesSkipBackoffOnSecondReinstall() throws {
        let localID = UUID()
        let peerID = UUID()
        let groupID = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let root = try makeTempDir("i13-skdm-reinstall")
        defer {
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + localID.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + peerID.uuidString.lowercased())
        }
        let localVault = try MessageVault(account: localID, directory: root)
        let localCore = try MessagingCore(vault: localVault)
        let localPub = try localCore.keys.publication(now: nowMs)
        let localSK = GroupsV2SenderKeys(vault: localVault, core: localCore)

        func sendSKDM(peerDir: URL, keyGen: Int, oneTimeIndex: Int) throws -> GroupIncoming {
            let pVault = try MessageVault(account: peerID, directory: peerDir)
            defer { try? pVault.close() }
            let pCore = try MessagingCore(vault: pVault)
            let pSK = GroupsV2SenderKeys(vault: pVault, core: pCore)
            let reqID = UUID()
            let claim = ClaimedKeys(
                request_id: reqID, user_id: localID, device_id: localCore.device.id, signal_device_id: 1,
                registration_id: localPub.registration_id, identity_key: localPub.identity_key,
                signed: localPub.signed, one_time: localPub.one_time[oneTimeIndex],
                last_resort_kem: localPub.last_resort_kem)
            _ = try pCore.keys.establishGroupPeer(peer: localID, requestID: reqID, response: claim)
            let (skdm, _) = try pSK.rotateLocalSenderKey(
                groupID: groupID, nowMs: nowMs, serverKeyGeneration: keyGen)
            let member = GroupMember(
                user_id: localID, display_name: "Local", username: "local",
                role: .member, joined_epoch: 1, device_id: localCore.device.id)
            let (envelopes, _) = try pSK.sealSKDMEnvelopes(
                groupID: groupID, epoch: 1, skdm: skdm, keyGeneration: keyGen, recipients: [member])
            let env = try XCTUnwrap(envelopes.first)
            return GroupIncoming(
                id: env.id, sender_id: peerID, sender_device_id: pCore.device.id,
                recipient_device_id: localCore.device.id, created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs),
                cipher_type: env.cipher_type, ciphertext: env.ciphertext,
                group_id: groupID, group_epoch: 1, group_message_id: env.id, group_kind: "skdm")
        }

        let skipRowKey = "\(groupID.uuidString.lowercased())/\(peerID.uuidString.lowercased())"
        let d1 = root.appendingPathComponent("p1", isDirectory: true)
        let d2 = root.appendingPathComponent("p2", isDirectory: true)
        let d3 = root.appendingPathComponent("p3", isDirectory: true)
        for d in [d1, d2, d3] { try FileManager.default.createDirectory(at: d, withIntermediateDirectories: true) }

        _ = try localSK.receivePairwiseSKDMEnvelope(
            try sendSKDM(peerDir: d1, keyGen: 1, oneTimeIndex: 0), nowMs: nowMs, autoAcceptUnverifiedLargeGroup: true)

        // 1st reinstall
        try localVault.transaction { try localVault.put("group-sk-skip", skipRowKey, Data("s1".utf8)) }
        _ = try localSK.receivePairwiseSKDMEnvelope(
            try sendSKDM(peerDir: d2, keyGen: 1, oneTimeIndex: 1),
            nowMs: nowMs + 1_000, autoAcceptUnverifiedLargeGroup: true)
        XCTAssertNil(try localVault.readTransaction { try localVault.get("group-sk-skip", skipRowKey) })

        // 2nd reinstall
        try localVault.transaction { try localVault.put("group-sk-skip", skipRowKey, Data("s2".utf8)) }
        _ = try localSK.receivePairwiseSKDMEnvelope(
            try sendSKDM(peerDir: d3, keyGen: 1, oneTimeIndex: 2),
            nowMs: nowMs + 2_000, autoAcceptUnverifiedLargeGroup: true)
        XCTAssertNil(try localVault.readTransaction { try localVault.get("group-sk-skip", skipRowKey) })
        try? localVault.close()
    }

    // MARK: - 6. P2s: dispatchBatchCallSignals `.busy` Pre-Scan & Auth Refresh Terminal Codes

    @MainActor func testDispatchBatchCallSignalsBusyPreScanSuppressesRingFlash() {
        let sender = UUID()
        let cancelledCallID = UUID()
        let activeCallID = UUID()
        let nowMs: Int64 = 1_765_500_000_000
        let ice = IceCandidatePayload(
            sdpMid: "0", sdpMLineIndex: 0, candidate: "candidate:1 1 UDP 1 127.0.0.1 9 typ host")
        let batch: [(sender: UUID, signal: CallSignalPayload)] = [
            (sender, CallSignalPayload.makeOffer(callID: cancelledCallID, sdp: Self.validSDP, sentAtMs: nowMs)),
            (sender, CallSignalPayload.makeRinging(callID: cancelledCallID, sentAtMs: nowMs + 1)),
            (sender, CallSignalPayload.makeIce(callID: cancelledCallID, candidate: ice, sentAtMs: nowMs + 2)),
            (sender, CallSignalPayload.makeBusy(callID: cancelledCallID, sentAtMs: nowMs + 3)),
            (sender, CallSignalPayload.makeOffer(callID: activeCallID, sdp: Self.validSDP, sentAtMs: nowMs + 4))
        ]
        let filtered = ChatSession.filterCancelledBatchCallSignals(batch)
        XCTAssertEqual(filtered.count, 2)
        XCTAssertEqual(filtered[0].signal.type, .busy)
        XCTAssertEqual(filtered[0].signal.callID, cancelledCallID.uuidString.lowercased())
        XCTAssertEqual(filtered[1].signal.type, .offer)
        XCTAssertEqual(filtered[1].signal.callID, activeCallID.uuidString.lowercased())
    }

    @MainActor func testRefreshRequiresSignInHandlesInvalidTokenAndSessionExpired() {
        for code in ["invalid_grant", "invalid_token", "session_expired"] {
            XCTAssertTrue(
                AuthenticationManager.refreshRequiresSignIn(
                    WorkOSError.badRequest(APIError(statusCode: 400, message: "expired", code: code))),
                "Expected code=\(code) to require sign-in")
            XCTAssertTrue(
                AuthenticationManager.refreshRequiresSignIn(
                    WorkOSError.badRequest(
                        APIError(statusCode: 400, message: "expired", raw: .object(["error": .string(code)])))),
                "Expected raw error=\(code) to require sign-in")
            XCTAssertFalse(
                AuthenticationManager.refreshRequiresSignIn(
                    WorkOSError.badRequest(APIError(statusCode: 400, message: code))),
                "message field alone must not trigger sign-in for \(code)")
        }
    }
}
