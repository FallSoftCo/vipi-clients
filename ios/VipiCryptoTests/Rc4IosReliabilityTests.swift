import AVFoundation
import CryptoKit
import Foundation
import LibSignalClient
import UserNotifications
import VipiCore
import XCTest

@testable import Vipi

// MARK: - Isolated URLProtocol for Real ServiceClient & NSE Boundary Tests

private final class Rc4URLProtocolState: @unchecked Sendable {
    struct RecordedRequest: Sendable {
        let method: String
        let path: String
        let headers: [String: String]
        let body: Data?
    }

    struct StubResponse: Sendable {
        let statusCode: Int
        let headers: [String: String]
        let body: Data

        init(statusCode: Int, headers: [String: String] = ["Content-Type": "application/json"], body: Data) {
            self.statusCode = statusCode
            self.headers = headers
            self.body = body
        }
    }

    private let lock = NSLock()
    private var requests: [RecordedRequest] = []
    private var handler: (@Sendable (URLRequest) -> StubResponse)?

    func reset(handler: (@Sendable (URLRequest) -> StubResponse)?) {
        lock.withLock {
            requests.removeAll()
            self.handler = handler
        }
    }

    func recordAndHandle(_ request: URLRequest) -> StubResponse {
        var body = request.httpBody
        if body == nil, let stream = request.httpBodyStream {
            stream.open()
            defer { stream.close() }
            var data = Data()
            var buffer = [UInt8](repeating: 0, count: 8192)
            while stream.hasBytesAvailable {
                let n = stream.read(&buffer, maxLength: buffer.count)
                if n > 0 { data.append(buffer, count: n) } else { break }
            }
            if !data.isEmpty { body = data }
        }
        let recorded = RecordedRequest(
            method: request.httpMethod ?? "GET",
            path: request.url?.path ?? "",
            headers: request.allHTTPHeaderFields ?? [:],
            body: body
        )
        let current = lock.withLock { () -> (@Sendable (URLRequest) -> StubResponse)? in
            requests.append(recorded)
            return handler
        }
        return current?(request) ?? StubResponse(statusCode: 500, body: Data(#"{"error":"unhandled"}"#.utf8))
    }

    func recordedRequests() -> [RecordedRequest] {
        lock.withLock { requests }
    }
}

private final class Rc4URLProtocol: URLProtocol {
    static let state = Rc4URLProtocolState()

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let stub = Self.state.recordAndHandle(request)
        guard let url = request.url,
            let response = HTTPURLResponse(
                url: url, statusCode: stub.statusCode, httpVersion: "HTTP/1.1", headerFields: stub.headers)
        else {
            client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
            return
        }
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: stub.body)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

private final class Rc4AtomicInt: @unchecked Sendable {
    private let lock = NSLock()
    private var raw = 0
    var value: Int { lock.withLock { raw } }
    func increment() { lock.withLock { raw += 1 } }
}

private final class Rc4StaticTokenSource: ChatAccessTokenSource {
    func accessToken(for userID: String, rejected: String?) async throws -> String {
        _ = (userID, rejected)
        return "rc4-test-bearer-token"
    }
}

// MARK: - Voice Call & Proximity Test Adapters (Exercise Real Controllers, Zero Stubbed State Machines)

@MainActor private final class Rc4MockVoiceEngine: VoiceCallMediaEngine {
    var onLocalIceCandidate: ((IceCandidatePayload) -> Void)?
    var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)?
    var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)?
    var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)?
    var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)?

    private(set) var isLocalAudioEnabled = false
    private(set) var isRemotePlayoutEnabled = false
    private(set) var isPreRingWarm = false
    private(set) var isHealthChannelOpen = true
    private(set) var isClipsChannelOpen = true
    private(set) var currentLocalSdpFingerprint: String?
    private(set) var currentRemoteSdpFingerprint: String?
    var hasLocalOfferPending = false
    var signalingStateAllowsRemoteAnswer = true

    var audioActivatedCount = 0
    var audioDeactivatedCount = 0
    var isAudioActivated = false
    var iceRestartAnswersCreated = 0

    let localOfferSdp: String
    let localAnswerSdp: String

    init(
        localFingerprint: String =
            "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99",
        ufrag: String = "localufrag1"
    ) {
        self.localOfferSdp =
            [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:\(ufrag)",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 \(localFingerprint)",
                "a=rtpmap:111 opus/48000/2"
            ].joined(separator: "\r\n") + "\r\n"
        self.localAnswerSdp = self.localOfferSdp
    }

    func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
        try await startOutgoingOffer(iceServers: iceServers, forceRelay: forceRelay, initialMuted: false)
    }

    func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool, initialMuted: Bool) async throws -> String {
        _ = (iceServers, forceRelay)
        isLocalAudioEnabled = !initialMuted
        isRemotePlayoutEnabled = true
        return localOfferSdp
    }

    func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws {
        _ = (sdp, iceServers, forceRelay)
        isPreRingWarm = true
        isLocalAudioEnabled = false
        isRemotePlayoutEnabled = false
    }

    func acceptIncomingAndCreateAnswer() async throws -> String {
        isPreRingWarm = false
        isLocalAudioEnabled = true
        isRemotePlayoutEnabled = true
        return localAnswerSdp
    }

    func applyRemoteAnswer(sdp: String) async throws {
        _ = sdp
    }

    func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String {
        iceRestartAnswersCreated += 1
        _ = sdp
        return localAnswerSdp
    }

    func applyRemoteOfferAndCreateAnswer(sdp: String, polite: Bool) async throws -> String? {
        _ = polite
        return try await applyRemoteOfferAndCreateAnswer(sdp: sdp)
    }

    func updateIceServers(_ iceServers: [TurnIceServer], forceRelay: Bool) {
        _ = (iceServers, forceRelay)
    }

    func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String {
        _ = (packetLossPercent, spottyTier1)
        return localOfferSdp
    }

    func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async { _ = candidate }
    func setLocalAudioEnabled(_ enabled: Bool) { isLocalAudioEnabled = enabled }
    func setRemotePlayoutEnabled(_ enabled: Bool) { isRemotePlayoutEnabled = enabled }
    func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) { _ = (enableRed, spottyTier1) }
    func sendHealthPacket(_ packet: VipiHealthPacket) { _ = packet }
    @discardableResult func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool {
        _ = packet
        return true
    }

    func audioSessionDidActivate(_ session: AVAudioSession) {
        _ = session
        isAudioActivated = true
        audioActivatedCount += 1
    }

    func audioSessionDidDeactivate(_ session: AVAudioSession) {
        _ = session
        isAudioActivated = false
        audioDeactivatedCount += 1
    }

    func close() {
        isLocalAudioEnabled = false
        isRemotePlayoutEnabled = false
        isAudioActivated = false
    }
}

@MainActor private final class Rc4MockCallKit: CallKitManaging {
    var onStartOutgoing: ((UUID) -> Void)?
    var onAnswerCall: ((UUID) -> Void)?
    var onEndCall: ((UUID) -> Void)?
    var onSetMuted: ((UUID, Bool) -> Void)?
    var onProviderDidReset: (() -> Void)?
    var onAudioSessionActivated: ((AVAudioSession) -> Void)?
    var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?

    var deferIncomingReportCompletion = false
    var pendingIncomingReportCompletion: (@Sendable (Error?) -> Void)?
    var failRequestAnswerWithError: Error?
    var reportedIncomingUUIDs: [UUID] = []
    var requestedAnswerUUIDs: [UUID] = []
    var requestedEndUUIDs: [UUID] = []

    func reportIncomingCallSynchronously(
        callUUID: UUID, peerDisplayName: String, peerHandle: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        _ = (peerDisplayName, peerHandle)
        reportedIncomingUUIDs.append(callUUID)
        if deferIncomingReportCompletion {
            pendingIncomingReportCompletion = completion
        } else {
            completion(nil)
        }
    }

    func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
        _ = (callUUID, peerDisplayName, peerHandle)
    }

    func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
        requestedAnswerUUIDs.append(callUUID)
        if let err = failRequestAnswerWithError {
            completion(err)
        } else {
            completion(nil)
            onAnswerCall?(callUUID)
        }
    }

    func reportOutgoingCallConnecting(callUUID: UUID) { _ = callUUID }
    func reportOutgoingCallConnected(callUUID: UUID) { _ = callUUID }
    func requestEndCall(callUUID: UUID) { requestedEndUUIDs.append(callUUID) }
    func requestSetMuted(callUUID: UUID, muted: Bool) { _ = (callUUID, muted) }
    func reportCallEnded(callUUID: UUID, reason: CallHangupReason) { _ = (callUUID, reason) }
}

@MainActor private final class Rc4MockAudioRouter: CallAudioRouting {
    var currentRoute: CallAudioRoute = .earpiece
    var isSpeakerEnabled = false
    var localVad = false
    var zeroPcmFault = false
    var isNetworkTransitioning = false
    var onRouteChanged: ((CallAudioRoute) -> Void)?
    var onNetworkPathTransition: ((Bool, String) -> Void)?

    var directFallbackActivatedCount = 0
    var callKitDeactivatedCount = 0

    func requestRecordPermission() async -> Bool { true }
    func prepareForCall() {}
    func audioSessionActivatedByCallKit(_ session: AVAudioSession) { _ = session }
    func audioSessionDeactivatedByCallKit(_ session: AVAudioSession) {
        _ = session
        callKitDeactivatedCount += 1
    }
    func activateSessionDirectlyForFallback() { directFallbackActivatedCount += 1 }
    func setSpeakerEnabled(_ enabled: Bool) { isSpeakerEnabled = enabled }
    func switchToPhoneMic() {}
    func playEarcon(_ cue: CallHealthEarconCue) { _ = cue }
    func ingestCapturedPcmForGuard(samples: [Int16], nowMs: Int64) { _ = (samples, nowMs) }
    func ingestMediaSourceTelemetry(
        audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
    ) { _ = (audioLevel, energyDelta, durationDelta, isMuted, nowMs) }
    func startInstantClipRecording() async throws {}
    func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)? { nil }
    func cancelInstantClipRecording() {}
    func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void) {
        _ = (data, rate, onFinish)
    }
    func stopInstantClipPlayback() {}
    func teardown() {}
}

@MainActor private final class Rc4TestProximityAdapter: VoiceNoteProximityAdapting {
    var isProximityMonitoringEnabled = false
    var proximityState = false
    var hasExternalAudioOutput = false
    var appliedRoutes: [Bool] = []

    func applyAudioRoute(earpiece: Bool) throws {
        appliedRoutes.append(earpiece)
    }
}

private final class Rc4ClosureTransport: ChatTransport {
    var handler: (String, String, Data?, DeviceCredential?, [String: String]) async throws -> Data

    init(handler: @escaping (String, String, Data?, DeviceCredential?, [String: String]) async throws -> Data) {
        self.handler = handler
    }

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        let data = try await handler(method, path, body, device, query)
        return try JSONDecoder().decode(type, from: data)
    }
}

private final class Rc4DummyEventSocket: ForegroundEventSocket {
    private var closedFlag = false
    private var continuation: CheckedContinuation<Void, Error>?

    var failureCode: Int { 0 }
    var isClosed: Bool { closedFlag }

    func receiveHint() async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            if closedFlag {
                cont.resume(throwing: CancellationError())
            } else {
                continuation = cont
            }
        }
    }

    func refreshAuthorization() async throws {}

    func close() {
        closedFlag = true
        let c = continuation
        continuation = nil
        c?.resume(throwing: CancellationError())
    }
}

// MARK: - RC4-B Comprehensive Non-Mocked Reliability Suite

@MainActor final class Rc4IosReliabilityTests: XCTestCase {

    private func makeTempRoot(_ label: String) -> URL {
        FileManager.default.temporaryDirectory.appendingPathComponent(
            "vipi-rc4-\(label)-\(UUID().uuidString.lowercased())")
    }

    private func makeISO8601(_ ms: Int64) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter.string(from: Date(timeIntervalSince1970: Double(ms) / 1000.0))
    }

    private func makeSenderCertificate(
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

    private func makeNSESessionFactory() -> @Sendable () -> URLSession {
        {
            let config = URLSessionConfiguration.ephemeral
            config.urlCache = nil
            config.httpCookieStorage = nil
            config.protocolClasses = [Rc4URLProtocol.self]
            return URLSession(configuration: config, delegate: NotificationServiceRefuseRedirects(), delegateQueue: nil)
        }
    }

    private func makeTestWavFile(in directory: URL, durationSeconds: Double = 1.5) throws -> URL {
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let url = directory.appendingPathComponent("voice-\(UUID().uuidString).wav")
        let sampleRate: UInt32 = 16_000
        let sampleCount = UInt32(Double(sampleRate) * durationSeconds)
        let dataBytes = sampleCount * 2
        var wav = Data()
        func appendLE<T: FixedWidthInteger>(_ value: T) {
            var v = value.littleEndian
            withUnsafeBytes(of: &v) { wav.append(contentsOf: $0) }
        }
        wav.append(Data("RIFF".utf8))
        appendLE(UInt32(36 + dataBytes))
        wav.append(Data("WAVEfmt ".utf8))
        appendLE(UInt32(16))
        appendLE(UInt16(1))
        appendLE(UInt16(1))
        appendLE(sampleRate)
        appendLE(sampleRate * 2)
        appendLE(UInt16(2))
        appendLE(UInt16(16))
        wav.append(Data("data".utf8))
        appendLE(dataBytes)
        for i in 0..<Int(sampleCount) {
            let s = Int16(sin(Double(i) * 2.0 * .pi * 440.0 / Double(sampleRate)) * 8_000)
            appendLE(s)
        }
        try wav.write(to: url)
        return url
    }

    // MARK: - 1. Blocker 2: Real ServiceClient GET /v1/me Lowercase X-Vipi-Device-ID + VoIP Push Self-Heal

    func testBlocker2RealServiceClientGetMeSendsDeviceHeaderOnStartAndVerifyAndSelfHealsVoip() async throws {
        let root = makeTempRoot("blocker2-serviceclient")
        let account = UUID()
        let accountStr = account.uuidString.lowercased()
        defer {
            Rc4URLProtocol.state.reset(handler: nil)
            KeychainStore.delete(account: "messages-" + accountStr)
            KeychainStore.delete(account: "profile-" + accountStr)
            try? FileManager.default.removeItem(at: root)
        }

        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let expectedDeviceID = core.device.id.uuidString.lowercased()
        let expectedSecret = core.device.secret
        try vault.transaction {
            try vault.put("local", "registered-device", Data(expectedDeviceID.utf8))
        }

        let tokenSource = Rc4StaticTokenSource()
        let client = try ServiceClient(
            authentication: tokenSource,
            userID: accountStr,
            endpoint: URL(string: "https://rc4.test.vipi")!,
            protocolClasses: [Rc4URLProtocol.self]
        )

        Rc4URLProtocol.state.reset { req in
            let path = req.url?.path ?? ""
            let method = req.httpMethod ?? "GET"
            if method == "GET" && path == "/v1/me" {
                let hasDeviceHeader = req.value(forHTTPHeaderField: "X-Vipi-Device-ID") != nil
                let payload: [String: Any] = [
                    "id": accountStr,
                    "username": "rc4_tester",
                    "display_name": "RC4 Tester",
                    "group_protocol_version": 2,
                    "push_registered": hasDeviceHeader ? false : NSNull(),
                    "voip_push_registered": hasDeviceHeader ? false : NSNull()
                ]
                let data = (try? JSONSerialization.data(withJSONObject: payload)) ?? Data()
                return .init(statusCode: 200, body: data)
            }
            if method == "GET" && path == "/v1/keys" {
                return .init(
                    statusCode: 200, body: Data(#"{"revision":1,"remaining":50,"has_last_resort_kem":true}"#.utf8))
            }
            if method == "GET" && path == "/v1/messages/pending" {
                return .init(statusCode: 200, body: Data(#"{"messages":[],"next_cursor":null}"#.utf8))
            }
            if method == "GET" && path == "/v1/groups" {
                return .init(statusCode: 200, body: Data(#"{"groups":[],"invitations":[]}"#.utf8))
            }
            if method == "PUT"
                && (path == "/v1/devices/push" || path == "/v1/devices/chat-features" || path == "/v1/media/capability")
            {
                return .init(statusCode: 200, body: Data(#"{"registered":true,"version":1}"#.utf8))
            }
            return .init(statusCode: 200, body: Data("{}".utf8))
        }

        let chat = try ChatSession(api: client, userID: accountStr)
        chat.vault = vault
        chat.core = core
        chat.history = try ConversationHistory(vault: vault)
        chat.profile = ChatProfile(id: account, username: "rc4_tester", display_name: "RC4 Tester")
        chat.ready = true
        defer { try? chat.close() }

        // A) start() sends X-Vipi-Device-ID (lowercase) + X-Vipi-Device-Secret on GET /v1/me and triggers VoIP heal.
        var voipRetiredDuringStart = false
        chat.onVoipPushRegistrationRetired = { voipRetiredDuringStart = true }
        await chat.start()
        let startMeRequests = Rc4URLProtocol.state.recordedRequests().filter {
            $0.method == "GET" && $0.path == "/v1/me"
        }
        XCTAssertEqual(startMeRequests.count, 1)
        XCTAssertEqual(startMeRequests[0].headers["X-Vipi-Device-ID"], expectedDeviceID)
        XCTAssertEqual(startMeRequests[0].headers["X-Vipi-Device-Secret"], expectedSecret)
        XCTAssertTrue(voipRetiredDuringStart, "voip_push_registered == false on start() must trigger retirement hook")

        // B) verifyServerPushRegistration() sends lowercase X-Vipi-Device-ID AND self-heals apns_voip!
        var fakeUptime: TimeInterval = 500
        let push = PushNotifications(
            notificationSettingsProvider: { NotificationSettingsSnapshot(authorizationStatus: .authorized) },
            registerRemoteNotificationsHandler: {},
            pushEnvironmentProvider: { "production" },
            uptimeProvider: { fakeUptime })
        let voip = PushKitBridge(
            callKit: Rc4MockCallKit(),
            pushEnvironmentProvider: { "production" },
            uptimeProvider: { fakeUptime })
        let voipToken = String(repeating: "fe", count: 32)
        await push.attach(chat)
        await voip.attach(chat, allowRegistration: true)
        voip.receivedVoipToken(voipToken)
        try await Task.sleep(for: .milliseconds(50))

        fakeUptime += 70
        await chat.verifyServerPushRegistration(notifications: push, voip: voip)

        let allMeRequests = Rc4URLProtocol.state.recordedRequests().filter { $0.method == "GET" && $0.path == "/v1/me" }
        XCTAssertEqual(allMeRequests.count, 2, "Both start() and verifyServerPushRegistration() must hit GET /v1/me")
        for req in allMeRequests {
            XCTAssertEqual(req.headers["X-Vipi-Device-ID"], expectedDeviceID)
            XCTAssertEqual(req.headers["X-Vipi-Device-Secret"], expectedSecret)
        }
        let voipPutRequests = Rc4URLProtocol.state.recordedRequests().filter { req in
            guard req.method == "PUT", req.path == "/v1/devices/push", let body = req.body,
                let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any]
            else { return false }
            return (obj["provider"] as? String) == "apns_voip" && (obj["token"] as? String) == voipToken
        }
        XCTAssertGreaterThanOrEqual(voipPutRequests.count, 2, "voip_push_registered == false must re-publish apns_voip")
    }

    // MARK: - 2. Blocker 1: acceptedUnverifiedMarker = Data([2]) Across Non-Payment Paths + Hard-Locked Payments

    func testBlocker1AcceptedUnverifiedMarkerUnblocksNSECallsStoresAndKeepsPaymentsHardLocked() async throws {
        let root = makeTempRoot("blocker1-reinstall")
        let aliceID = UUID(), bobID = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let expiresMs = UInt64(nowMs) + 86_400_000
        defer {
            for id in [aliceID, bobID] {
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            }
            try? FileManager.default.removeItem(at: root)
        }

        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]

        // Initial Alice device + Bob device
        let aliceV1Dir = root.appendingPathComponent("alice-v1")
        let aliceV2Dir = root.appendingPathComponent("alice-v2")
        let bobDir = root.appendingPathComponent("bob")
        let aliceV1Vault = try MessageVault(account: aliceID, directory: aliceV1Dir)
        let bobVault = try MessageVault(account: bobID, directory: bobDir)
        let aliceV1Core = try MessagingCore(vault: aliceV1Vault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)

        let consent = NotificationConsent(now: Date(timeIntervalSince1970: Double(nowMs) / 1000.0))
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: aliceID)
            let contactData = try JSONSerialization.data(withJSONObject: ["display_name": "Alice Reinstalled"])
            try bobVault.put("contact", aliceID.uuidString.lowercased(), contactData)
        }

        // Establish initial Bob -> AliceV1 session so Bob remembers AliceV1's identity key.
        let aliceV1Pub = try aliceV1Core.keys.publication(now: nowMs, count: 2)
        let req1 = UUID()
        _ = try bobCore.keys.establish(
            peer: aliceID, requestID: req1,
            response: ClaimedKeys(
                request_id: req1, user_id: aliceID, device_id: aliceV1Core.device.id, signal_device_id: 1,
                registration_id: aliceV1Pub.registration_id, identity_key: aliceV1Pub.identity_key,
                signed: aliceV1Pub.signed, one_time: aliceV1Pub.one_time[0]))
        try aliceV1Vault.close()
        KeychainStore.delete(account: "messages-" + aliceID.uuidString.lowercased())

        // Alice reinstalls with a brand-new identity key (AliceV2).
        let aliceV2Vault = try MessageVault(account: aliceID, directory: aliceV2Dir)
        let aliceV2Core = try MessagingCore(vault: aliceV2Vault, trustRoots: trustRoots)
        let aliceV2Pub = try aliceV2Core.keys.publication(now: nowMs + 100, count: 3)
        let aliceV2Cert = try makeSenderCertificate(
            senderUUID: aliceID, identityPub: try PublicKey(aliceV2Pub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        try aliceV2Core.keys.saveSenderCertificate(aliceV2Cert, expiresMs: expiresMs)

        // Bob reviews & accepts AliceV2's changed identity -> writes `acceptedUnverifiedMarker = Data([2])`!
        let req2 = UUID()
        let aliceV2Claim = ClaimedKeys(
            request_id: req2, user_id: aliceID, device_id: aliceV2Core.device.id, signal_device_id: 1,
            registration_id: aliceV2Pub.registration_id, identity_key: aliceV2Pub.identity_key,
            signed: aliceV2Pub.signed, one_time: aliceV2Pub.one_time[0])
        let review = try bobCore.keys.reviewReplacement(peer: aliceID, requestID: req2, response: aliceV2Claim)
        _ = try bobCore.keys.establish(
            peer: aliceID, requestID: req2, response: aliceV2Claim, replacing: review)

        // Confirm `identity-change` holds Data([2]) (accepted-unverified, NOT nil, NOT Data([1]))!
        let peerKey = aliceID.uuidString.lowercased()
        let storedMarker = try bobVault.readTransaction { try bobVault.get("identity-change", peerKey) }
        XCTAssertEqual(storedMarker, SignalKeys.acceptedUnverifiedMarker)
        XCTAssertFalse(
            try bobVault.readTransaction {
                try SignalKeys.hasUnreviewedIdentityChangeInTransaction(bobVault, peerKey: peerKey)
            })
        XCTAssertTrue(
            try bobVault.readTransaction {
                try PeerPaymentProfileStore.isIdentityChangeLockedInTransaction(bobVault, peer: aliceID)
            }, "Payment profiles MUST remain hard-locked under Data([2]) until manually verified")

        // AliceV2 establishes session to Bob and sends a real Sealed Sender (cipher_type == 4) message.
        let bobPub = try bobCore.keys.publication(now: nowMs + 200, count: 4)
        let reqAlice = UUID()
        _ = try aliceV2Core.keys.establish(
            peer: bobID, requestID: reqAlice,
            response: ClaimedKeys(
                request_id: reqAlice, user_id: bobID, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))

        let msgID = UUID()
        let routedText = try aliceV2Core.queue(
            id: msgID, peer: bobID, text: "Hello after reinstall!", createdAt: nowMs + 300, now: nowMs + 300,
            senderName: "Alice Reinstalled")
        XCTAssertEqual(routedText.envelope.type, 4)

        let grant = NotificationGrant(
            account: bobID, epoch: consent.epoch,
            key: try XCTUnwrap(KeychainStore.read(account: "messages-" + bobID.uuidString.lowercased())))
        let nseVault = try MessageVault(account: bobID, directory: bobDir, previewKey: grant.key)

        // 1) NSE NotificationEnvelope.previewWithPeer MUST succeed (decrypted=true) with Data([2])!
        let textWire = RoutedMessage.Received(
            id: msgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: makeISO8601(nowMs + 300), cipher_type: 4, ciphertext: routedText.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let envelope = NotificationEnvelope(
            id: msgID, peer: nil, display_name: nil, accepted_at: Double(nowMs + 300) / 1000.0, messages: [textWire])
        let preview = try envelope.previewWithPeer(
            grant: grant, vault: nseVault, device: bobCore.device, trustRoots: trustRoots
        ) { grant }
        XCTAssertEqual(preview.sender, "Alice Reinstalled")
        XCTAssertEqual(preview.body, "Hello after reinstall!")
        XCTAssertEqual(preview.peer, aliceID)

        // 2) PushKit decryptCallOfferForMainApp MUST succeed with Data([2])!
        let callID = UUID()
        let callOffer = CallSignalPayload.makeOffer(
            callID: callID,
            sdp: [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 "
                    + "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:"
                    + "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
            ].joined(separator: "\r\n") + "\r\n",
            sentAtMs: nowMs + 400)
        let callMsgID = UUID()
        let routedCall = try aliceV2Core.queue(
            id: callMsgID, peer: bobID, text: callOffer.fallbackText(), createdAt: nowMs + 400, now: nowMs + 400,
            senderName: "Alice Reinstalled", callSignal: callOffer)
        let callWire = RoutedMessage.Received(
            id: callMsgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: makeISO8601(nowMs + 400), cipher_type: 4, ciphertext: routedCall.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let callEnv = NotificationEnvelope(
            id: callMsgID, peer: nil, display_name: nil, accepted_at: Double(nowMs + 400) / 1000.0,
            messages: [callWire])
        let decryptedCall = try callEnv.decryptCallOfferForMainApp(
            account: bobID, vault: bobVault, device: bobCore.device, trustRoots: trustRoots, nowMs: nowMs + 450)
        XCTAssertEqual(decryptedCall?.callID, callID)
        XCTAssertEqual(decryptedCall?.peer, aliceID)

        // 3) ChatSession.notificationDestination MUST open the reinstalled peer!
        let bobChat = try ChatSession(
            api: Rc4ClosureTransport { _, _, _, _, _ in Data("{}".utf8) }, userID: bobID.uuidString)
        bobChat.vault = bobVault
        bobChat.core = bobCore
        bobChat.profile = ChatProfile(id: bobID, username: "bob", display_name: "Bob")
        bobChat.ready = true
        defer { try? bobChat.close() }
        XCTAssertEqual(bobChat.notificationDestination(account: bobID, peer: aliceID, message: msgID), aliceID)

        // 4) Non-payment stores (PeerTimezoneStore, CallMeStore) allow Data([2]) while
        //    MessageJournal payment_request stays hard-locked under Data([2])!
        try bobVault.transaction {
            let hint = try PeerTimezoneHint(revision: nowMs + 500, tz: "America/New_York")
            try PeerTimezoneStore.receiveInTransaction(bobVault, peer: aliceID, hint: hint)
            let savedHint = try PeerTimezoneStore.storedPeerHintInTransaction(bobVault, peer: aliceID)
            XCTAssertEqual(savedHint?.tz, "America/New_York", "PeerTimezoneStore must allow Data([2]) peers")

            let callMe = CallMePayload(
                id: UUID().uuidString.lowercased(), action: .request, urgency: .soon, window: .whenFree,
                expiresAtMs: nowMs + 3_600_000, topic: "Quick sync?")
            let pingApplied = try CallMeStore.receiveInTransaction(
                bobVault, peer: aliceID, payload: callMe, createdAt: nowMs + 500, now: nowMs + 500)
            XCTAssertNotNil(pingApplied, "CallMeStore must allow Data([2]) peers")
        }
        // Receive a payment_request sealed message from Data([2]) peer and confirm paymentRequest is stripped/locked!
        let payReq = PaymentRequestPayload(
            splitID: UUID().uuidString.lowercased(), title: "Coffee",
            amountMinor: 1500, currency: "USD", memo: "Coffee split",
            creditorID: aliceID.uuidString.lowercased(), creditorRails: [])
        let payMsgID = UUID()
        let routedPay = try aliceV2Core.queue(
            id: payMsgID, peer: bobID, text: "Coffee split", createdAt: nowMs + 560, now: nowMs + 560,
            paymentRequest: payReq)
        let payWire = RoutedMessage.Received(
            id: payMsgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: makeISO8601(nowMs + 560), cipher_type: 4, ciphertext: routedPay.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let payOutcome = try bobCore.receiveIncoming(payWire, account: bobID, now: nowMs + 560)
        XCTAssertNil(
            payOutcome.chat?.paymentRequest,
            "payment_request MUST remain hard-locked under Data([2]) until manually verified")

        // 5) Unreviewed Data([1]) MUST stay strictly redacted (NSE throws, decryptCallOfferForMainApp throws)!
        try bobVault.transaction { try bobVault.put("identity-change", peerKey, Data([1])) }
        let blockedMsgID = UUID()
        let routedBlocked = try aliceV2Core.queue(
            id: blockedMsgID, peer: bobID, text: "Must be redacted", createdAt: nowMs + 600, now: nowMs + 600)
        let blockedWire = RoutedMessage.Received(
            id: blockedMsgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: makeISO8601(nowMs + 600), cipher_type: 4, ciphertext: routedBlocked.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let blockedEnv = NotificationEnvelope(
            id: blockedMsgID, peer: nil, display_name: nil, accepted_at: Double(nowMs + 600) / 1000.0,
            messages: [blockedWire])
        XCTAssertThrowsError(
            try blockedEnv.previewWithPeer(
                grant: grant, vault: nseVault, device: bobCore.device, trustRoots: trustRoots
            ) { grant },
            "Unreviewed Data([1]) MUST fail closed in NSE")
        XCTAssertThrowsError(
            try callEnv.decryptCallOfferForMainApp(
                account: bobID, vault: bobVault, device: bobCore.device, trustRoots: trustRoots),
            "Unreviewed Data([1]) MUST block PushKit call offer decryption")
    }

    // MARK: - 3. Sealed-Sender already_delivered + Group v2 Encrypted NSE Preview + Group Deep-Link + WAL/Budget

    func testSealedSenderAlreadyDeliveredAndGroupV2NsePreviewAndDeepLink() async throws {
        let root = makeTempRoot("nse-already-delivered-groupv2")
        let aliceID = UUID(), bobID = UUID(), groupID = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let expiresMs = UInt64(nowMs) + 86_400_000
        defer {
            Rc4URLProtocol.state.reset(handler: nil)
            for id in [aliceID, bobID] {
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            }
            try? FileManager.default.removeItem(at: root)
        }

        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]

        let aliceVault = try MessageVault(account: aliceID, directory: root)
        let bobVault = try MessageVault(account: bobID, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)
        let consent = NotificationConsent(now: Date(timeIntervalSince1970: Double(nowMs) / 1000.0))

        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: aliceID)
            let contact = try JSONSerialization.data(withJSONObject: ["display_name": "Alice"])
            try bobVault.put("contact", aliceID.uuidString.lowercased(), contact)
        }
        let grant = NotificationGrant(
            account: bobID, epoch: consent.epoch,
            key: try XCTUnwrap(KeychainStore.read(account: "messages-" + bobID.uuidString.lowercased())))

        // Establish 1:1 Sealed Sender Alice -> Bob
        let bobPub = try bobCore.keys.publication(now: nowMs, count: 4)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bobID, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bobID, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))
        let alicePub = try aliceCore.keys.publication(now: nowMs, count: 2)
        let aliceCert = try makeSenderCertificate(
            senderUUID: aliceID, identityPub: try PublicKey(alicePub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        try aliceCore.keys.saveSenderCertificate(aliceCert, expiresMs: expiresMs)

        // --- Part A: Direct Sealed Sender HTTP 200 `already_delivered: true` local-vault fallback ---
        let directMsgID = UUID()
        let routed = try aliceCore.queue(
            id: directMsgID, peer: bobID, text: "Already ACKed by main app", createdAt: nowMs, now: nowMs,
            senderName: "Alice")
        let directWire = RoutedMessage.Received(
            id: directMsgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: makeISO8601(nowMs), cipher_type: 4, ciphertext: routed.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        _ = try bobCore.receiveIncoming(directWire, account: bobID, now: nowMs)

        Rc4URLProtocol.state.reset { _ in
            let body: [String: Any] = [
                "id": directMsgID.uuidString.lowercased(),
                "message_id": directMsgID.uuidString.lowercased(),
                "already_delivered": true,
                "peer": NSNull(),
                "display_name": NSNull(),
                "accepted_at": Double(nowMs) / 1000.0,
                "accepted_at_ms": nowMs,
                "messages": []
            ]
            return .init(statusCode: 200, body: (try? JSONSerialization.data(withJSONObject: body)) ?? Data())
        }
        let commitCount = Rc4AtomicInt()
        let processor = NotificationServiceProcessor(
            sessionFactory: makeNSESessionFactory(),
            grantProvider: { grant },
            rootProvider: { root },
            trustRoots: trustRoots,
            nowMs: { nowMs + 100 },
            onVaultCommitted: { commitCount.increment() }
        )
        struct DeliveredSnapshot: Sendable {
            let title: String
            let body: String
            let threadIdentifier: String
            let groupID: String?
            let badge: Int?

            init(_ content: UNNotificationContent) {
                title = content.title
                body = content.body
                threadIdentifier = content.threadIdentifier
                groupID = content.userInfo["vipi_group_id"] as? String
                badge = content.badge?.intValue
            }
        }
        func deliver(
            _ proc: NotificationServiceProcessor, content: UNMutableNotificationContent
        ) async -> DeliveredSnapshot {
            let req = UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
            return await withCheckedContinuation { (cont: CheckedContinuation<DeliveredSnapshot, Never>) in
                proc.didReceive(req) { cont.resume(returning: DeliveredSnapshot($0)) }
            }
        }

        let directTicket = String(repeating: "a", count: 96)
        let directReqContent = UNMutableNotificationContent()
        directReqContent.userInfo = ["kind": "inbox_changed", "preview": directTicket]
        let directDelivered = await deliver(processor, content: directReqContent)
        XCTAssertEqual(directDelivered.title, "Alice")
        XCTAssertEqual(directDelivered.body, "Already ACKed by main app")
        XCTAssertEqual(directDelivered.threadIdentifier, "vipi-direct-" + aliceID.uuidString.lowercased())
        XCTAssertEqual(directDelivered.badge, 1)

        // --- Part B: Real Group v2 Sender Keys Encrypted NSE Preview + Group Title + Deep-Link ---
        let aliceStore = GroupsStore(vault: aliceVault)
        let bobStore = GroupsStore(vault: bobVault)
        let aliceSK = GroupsV2SenderKeys(vault: aliceVault, core: aliceCore)
        let bobSK = GroupsV2SenderKeys(vault: bobVault, core: bobCore)
        let bobMembership = GroupsMembership(vault: bobVault)

        let titleKey = GroupTitleCrypto.newKey()
        let encTitle = try GroupTitleCrypto.encrypt("Tokyo Foodies", keyData: titleKey)
        let bobMember = GroupMember(
            user_id: bobID, display_name: "Bob", username: "bob", role: .member, joined_epoch: 1,
            device_id: bobCore.device.id, chat_features_version: 1)
        let snap = GroupSnapshot(
            id: groupID, title: "Tokyo Foodies", epoch: 2, state: "active",
            members: [
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "alice", role: .owner, joined_epoch: 1,
                    device_id: aliceCore.device.id, chat_features_version: 1),
                bobMember
            ],
            invitations: [], encrypted_title: encTitle,
            protocol_version: 2, member_count: 2, max_members: 250)
        try aliceStore.save(snap)
        try bobStore.save(snap)
        try bobStore.saveActiveIDs([groupID])
        try bobVault.transaction {
            try GroupTitleCrypto.saveKeyInTransaction(titleKey, epoch: 2, for: groupID, in: bobVault)
            let members = [
                GroupsV2Member(userID: aliceID.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bobID.uuidString.lowercased(), role: .member)
            ]
            let pkt = BootstrapRosterPacket(
                groupID: groupID.uuidString.lowercased(), epoch: 2, revision: 1, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(
                    groupID: groupID.uuidString.lowercased(), revision: 1, members: members),
                members: members)
            _ = try bobMembership.bootstrapFromPacketInTransaction(pkt, authenticatedSender: aliceID, serverGroup: snap)
        }

        // Distribute real LibSignalClient Sender Key from Alice -> Bob
        let ensured = try aliceSK.ensureLocalDistributionMessage(groupID: groupID, nowMs: nowMs + 200)
        let sealedSKDM = try aliceSK.sealSKDMEnvelopes(
            groupID: groupID, epoch: 2, skdm: ensured.skdm, keyGeneration: ensured.meta.key_generation,
            recipients: [bobMember])
        let incomingSKDM = GroupIncoming(
            id: sealedSKDM.envelopes[0].id, sender_id: aliceID, sender_device_id: aliceCore.device.id,
            recipient_device_id: bobCore.device.id, created_at: makeISO8601(nowMs + 200),
            cipher_type: sealedSKDM.envelopes[0].cipher_type, ciphertext: sealedSKDM.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 2, group_message_id: sealedSKDM.envelopes[0].id, group_kind: "skdm")
        _ = try bobSK.receivePairwiseSKDMEnvelope(incomingSKDM, nowMs: nowMs + 200)

        // Alice encrypts a real Group v2 Sender Key broadcast message
        let groupMsgID = UUID()
        let clearBroadcast = try GroupV2BroadcastPayload(
            messageID: groupMsgID.uuidString.lowercased(), groupID: groupID.uuidString.lowercased(),
            senderID: aliceID.uuidString.lowercased(), senderDeviceID: aliceCore.device.id.uuidString.lowercased(),
            epoch: 2, membershipRevision: 1, createdAtMs: nowMs + 300, text: "Ramen at 8pm?"
        ).encode()
        let groupEnc = try aliceSK.encryptBroadcast(clearBroadcast, groupID: groupID, nowMs: nowMs + 300)

        let groupCreatedISO = makeISO8601(nowMs + 300)
        let groupExpiresISO = makeISO8601(nowMs + 86_400_000)
        let aliceDeviceIDStr = aliceCore.device.id.uuidString.lowercased()
        Rc4URLProtocol.state.reset { _ in
            let payload: [String: Any] = [
                "kind": "group_v2",
                "group_id": groupID.uuidString.lowercased(),
                "broadcast_id": groupMsgID.uuidString.lowercased(),
                "seq": 7,
                "already_delivered": false,
                "accepted_at": Double(nowMs + 300) / 1000.0,
                "accepted_at_ms": nowMs + 300,
                "messages": [
                    [
                        "id": groupMsgID.uuidString.lowercased(),
                        "message_id": groupMsgID.uuidString.lowercased(),
                        "seq": 7,
                        "epoch": 2,
                        "kind": "message",
                        "sender_id": aliceID.uuidString.lowercased(),
                        "sender_device_id": aliceDeviceIDStr,
                        "sender_display_name": "Alice",
                        "cipher_type": groupEnc.cipherType,
                        "ciphertext": groupEnc.ciphertext.base64EncodedString(),
                        "attachment_ids": [],
                        "created_at": groupCreatedISO,
                        "created_at_ms": nowMs + 300,
                        "expires_at": groupExpiresISO,
                        "silent": false
                    ]
                ]
            ]
            return .init(statusCode: 200, body: (try? JSONSerialization.data(withJSONObject: payload)) ?? Data())
        }

        let groupReqContent = UNMutableNotificationContent()
        groupReqContent.userInfo = ["kind": "inbox_changed", "preview": String(repeating: "g", count: 96)]
        let groupDelivered = await deliver(processor, content: groupReqContent)
        XCTAssertEqual(groupDelivered.title, "Tokyo Foodies")
        XCTAssertEqual(groupDelivered.body, "Alice: Ramen at 8pm?")
        XCTAssertEqual(groupDelivered.threadIdentifier, "vipi-group-" + groupID.uuidString.lowercased())
        XCTAssertEqual(groupDelivered.groupID, groupID.uuidString.lowercased())
        XCTAssertEqual(groupDelivered.badge, 2, "Badge must sum 1 direct unread + 1 group unread")
        XCTAssertGreaterThanOrEqual(commitCount.value, 1, "NSE vault commit must fire Darwin notify")

        // Verify Group v2 `already_delivered: true` local lookup ALSO resolves the saved broadcast!
        Rc4URLProtocol.state.reset { _ in
            let payload: [String: Any] = [
                "kind": "group_v2",
                "group_id": groupID.uuidString.lowercased(),
                "broadcast_id": groupMsgID.uuidString.lowercased(),
                "seq": 7,
                "already_delivered": true,
                "accepted_at": Double(nowMs + 300) / 1000.0,
                "messages": []
            ]
            return .init(statusCode: 200, body: (try? JSONSerialization.data(withJSONObject: payload)) ?? Data())
        }
        let groupDeliveredAgain = await deliver(processor, content: groupReqContent)
        XCTAssertEqual(groupDeliveredAgain.title, "Tokyo Foodies")
        XCTAssertEqual(groupDeliveredAgain.body, "Alice: Ramen at 8pm?")

        // Verify Group deep-link destination resolution via PushNotifications + ChatSession!
        let bobChat = try ChatSession(
            api: Rc4ClosureTransport { _, _, _, _, _ in Data("{}".utf8) }, userID: bobID.uuidString)
        bobChat.vault = bobVault
        bobChat.core = bobCore
        bobChat.profile = ChatProfile(id: bobID, username: "bob", display_name: "Bob")
        bobChat.ready = true
        try bobChat.openGroups(bobVault, core: bobCore)
        try bobChat.groups?.put(snap)
        defer { try? bobChat.close() }
        XCTAssertEqual(bobChat.groupNotificationDestination(account: bobID, group: groupID), groupID)

        let push = PushNotifications(
            notificationSettingsProvider: { NotificationSettingsSnapshot(authorizationStatus: .authorized) },
            registerRemoteNotificationsHandler: {},
            pushEnvironmentProvider: { "production" })
        await push.attach(bobChat)
        await push.notificationOpened(
            kind: "inbox_changed", actionIdentifier: UNNotificationDefaultActionIdentifier,
            account: bobID, peer: nil, group: groupID)
        XCTAssertEqual(push.navigationDestination(for: bobChat), .group(groupID))
        push.clearInboxPresentation()

        // Verify wall-clock budget fail-fast (< 2s remaining) returns generic content immediately without network!
        let fixedUptime: TimeInterval = 100
        let tightProcessor = NotificationServiceProcessor(
            sessionFactory: makeNSESessionFactory(),
            grantProvider: { grant },
            rootProvider: { root },
            trustRoots: trustRoots,
            invocationBudgetSeconds: 1.0,
            uptimeProvider: { fixedUptime }
        )
        let budgetContent = UNMutableNotificationContent()
        budgetContent.body = "You have a new message."
        budgetContent.userInfo = ["kind": "inbox_changed", "preview": String(repeating: "z", count: 96)]
        let fastResult = await deliver(tightProcessor, content: budgetContent)
        XCTAssertEqual(fastResult.body, "You have a new message.")
        XCTAssertNil(fastResult.groupID)
    }

    // MARK: - 4. Groups v2 Pending Idempotency, 409 Terminal, Skip Purge, Unbootstrapped Leave

    func testGroupsV2PendingIdempotency409TerminalReinstallSkipPurgeAndUnbootstrappedLeave() async throws {
        let root = makeTempRoot("groups-v2-rc4")
        let aliceID = UUID(), bobID = UUID(), groupID = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        defer {
            for id in [aliceID, bobID] {
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            }
            try? FileManager.default.removeItem(at: root)
        }

        let aliceVault = try MessageVault(account: aliceID, directory: root)
        let bobVault = try MessageVault(account: bobID, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let aliceStore = GroupsStore(vault: aliceVault)
        let aliceMembership = GroupsMembership(vault: aliceVault)

        let snap = GroupSnapshot(
            id: groupID, title: "Design Team", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "alice", role: .owner, joined_epoch: 1,
                    device_id: aliceCore.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: bobID, display_name: "Bob", username: "bob", role: .member, joined_epoch: 1,
                    device_id: bobCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        try aliceStore.save(snap)
        try aliceStore.saveActiveIDs([groupID])
        try aliceVault.transaction {
            let members = [
                GroupsV2Member(userID: aliceID.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bobID.uuidString.lowercased(), role: .member)
            ]
            let pkt = BootstrapRosterPacket(
                groupID: groupID.uuidString.lowercased(), epoch: 1, revision: 1, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(
                    groupID: groupID.uuidString.lowercased(), revision: 1, members: members),
                members: members)
            _ = try aliceMembership.bootstrapFromPacketInTransaction(
                pkt, authenticatedSender: aliceID, serverGroup: snap)
            // Mark Bob's SKDM as already distributed so broadcast sends immediately
            let tracked = "\(groupID.uuidString.lowercased())/\(bobID.uuidString.lowercased())"
            try aliceVault.put("group-sk-dist", tracked, Data(bobCore.device.id.uuidString.lowercased().utf8))
        }

        var broadcastCiphertexts: [String] = []
        var mode = "fail503"
        let receiptCreatedISO = makeISO8601(nowMs)
        let receiptExpiresISO = makeISO8601(nowMs + 86_400_000)
        let transport = Rc4ClosureTransport { method, path, body, _, _ in
            if method == "POST", path.hasSuffix("/broadcast") {
                var msgIDStr = ""
                if let body, let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any] {
                    if let ct = obj["ciphertext"] as? String {
                        broadcastCiphertexts.append(ct)
                    }
                    msgIDStr = (obj["message_id"] as? String) ?? ""
                }
                if mode == "fail503" {
                    throw ServiceFailure(status: 503, code: "service_unavailable")
                }
                if mode == "conflict409" {
                    throw ServiceFailure(status: 409, code: "group_request_conflict")
                }
                let receipt: [String: Any] = [
                    "group_id": groupID.uuidString.lowercased(),
                    "seq": 1,
                    "message_id": msgIDStr,
                    "epoch": 1,
                    "kind": "message",
                    "created_at": receiptCreatedISO,
                    "expires_at": receiptExpiresISO,
                    "admitted": true
                ]
                return try JSONSerialization.data(withJSONObject: receipt)
            }
            if method == "POST", path.hasSuffix("/recover-leave") {
                return Data(#"{"left":true}"#.utf8)
            }
            return Data("{}".utf8)
        }

        let session = try GroupsSession(
            account: aliceID,
            api: GroupsAPI(transport: transport, device: aliceCore.device),
            store: aliceStore,
            crypto: GroupsCrypto(vault: aliceVault, core: aliceCore, store: aliceStore),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { session.close() }
        try session.put(snap)

        // 1) Atomic `"group-broadcast-pending"` idempotency: 503 failure -> retry replays IDENTICAL ciphertext!
        let msg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: aliceID,
            text: "Idempotent v2 message", createdAt: nowMs, delivery: .queued)
        try aliceStore.saveMessage(msg)

        await session.retry(msg)
        XCTAssertEqual(broadcastCiphertexts.count, 1)
        let pendingKey = "\(groupID.uuidString.lowercased())/\(msg.id.uuidString.lowercased())"
        let persistedPending = try aliceVault.readTransaction {
            try aliceVault.get(GroupsV2SenderKeys.pendingBroadcastKind, pendingKey)
        }
        XCTAssertNotNil(persistedPending, "Ciphertext must be atomically persisted in group-broadcast-pending on retry")

        mode = "ok"
        await session.retry(msg)
        XCTAssertEqual(broadcastCiphertexts.count, 2)
        XCTAssertEqual(
            broadcastCiphertexts[0], broadcastCiphertexts[1],
            "Retry must replay identical persisted ciphertext without double-advancing Sender Key ratchet")
        let clearedPending = try aliceVault.readTransaction {
            try aliceVault.get(GroupsV2SenderKeys.pendingBroadcastKind, pendingKey)
        }
        XCTAssertNil(clearedPending, "group-broadcast-pending must clear after broadcast commit")
        let savedAccepted = try aliceStore.message(groupID, id: msg.id)
        XCTAssertEqual(savedAccepted?.delivery, .accepted)

        // 2) `409 group_request_conflict` is terminal (`.failed`), clearing pending ciphertext!
        mode = "conflict409"
        let conflictMsg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: aliceID,
            text: "Conflict test", createdAt: nowMs + 10, delivery: .queued)
        try aliceStore.saveMessage(conflictMsg)
        await session.retry(conflictMsg)
        let savedConflict = try aliceStore.message(groupID, id: conflictMsg.id)
        XCTAssertEqual(savedConflict?.delivery, .failed, "409 group_request_conflict must transition to .failed")
        let conflictPending = try aliceVault.readTransaction {
            try aliceVault.get(
                GroupsV2SenderKeys.pendingBroadcastKind,
                "\(groupID.uuidString.lowercased())/\(conflictMsg.id.uuidString.lowercased())")
        }
        XCTAssertNil(conflictPending, "409 group_request_conflict must clear group-broadcast-pending")

        // 3) `SignalKeys.establish(..., replacing:)` purges all `"group-sk-skip"` entries for reinstalled peer!
        let bobPub = try bobCore.keys.publication(now: nowMs, count: 3)
        let claim1 = UUID()
        _ = try aliceCore.keys.establish(
            peer: bobID, requestID: claim1,
            response: ClaimedKeys(
                request_id: claim1, user_id: bobID, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))
        let skipKey = "\(groupID.uuidString.lowercased())/\(bobID.uuidString.lowercased())"
        try aliceVault.transaction { try aliceVault.put("group-sk-skip", skipKey, Data([1])) }
        try bobVault.close()
        KeychainStore.delete(account: "messages-" + bobID.uuidString.lowercased())
        let bobV2Vault = try MessageVault(account: bobID, directory: root.appendingPathComponent("bob-v2"))
        let bobV2Core = try MessagingCore(vault: bobV2Vault)
        let bobV2Pub = try bobV2Core.keys.publication(now: nowMs + 100, count: 2)
        let claim2 = UUID()
        let bobClaim2 = ClaimedKeys(
            request_id: claim2, user_id: bobID, device_id: bobV2Core.device.id, signal_device_id: 1,
            registration_id: bobV2Pub.registration_id, identity_key: bobV2Pub.identity_key,
            signed: bobV2Pub.signed, one_time: bobV2Pub.one_time[0])
        let review = try aliceCore.keys.reviewReplacement(peer: bobID, requestID: claim2, response: bobClaim2)
        _ = try aliceCore.keys.establish(peer: bobID, requestID: claim2, response: bobClaim2, replacing: review)
        try bobV2Vault.close()
        let remainingSkip = try aliceVault.readTransaction { try aliceVault.get("group-sk-skip", skipKey) }
        XCTAssertNil(remainingSkip, "SignalKeys.establish(replacing:) must purge peer group-sk-skip entries")

        // 4) `leave(_:)` on an unbootstrapped group (`approved == nil`) routes to `/recover-leave`!
        let unbootGroupID = UUID()
        let unbootSnap = GroupSnapshot(
            id: unbootGroupID, title: "Unbootstrapped", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "alice", role: .member, joined_epoch: 1,
                    device_id: aliceCore.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: bobID, display_name: "Bob", username: "bob", role: .owner, joined_epoch: 1,
                    device_id: bobCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        var hitRecoverLeave = false
        let recoverTransport = Rc4ClosureTransport { method, path, _, _, _ in
            if method == "POST", path.hasSuffix("/recover-leave") {
                hitRecoverLeave = true
                return Data(#"{"left":true}"#.utf8)
            }
            throw ServiceFailure(status: 500, code: "unexpected_path")
        }
        let recoverSession = try GroupsSession(
            account: aliceID,
            api: GroupsAPI(transport: recoverTransport, device: aliceCore.device),
            store: aliceStore,
            crypto: GroupsCrypto(vault: aliceVault, core: aliceCore, store: aliceStore),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { recoverSession.close() }
        try recoverSession.put(unbootSnap)
        XCTAssertTrue(recoverSession.isUnbootstrapped(unbootGroupID))
        let leftOK = await recoverSession.leave(unbootSnap)
        XCTAssertTrue(leftOK)
        XCTAssertTrue(hitRecoverLeave, "leave(_:) on unbootstrapped group must route to /recover-leave")
    }

    // MARK: - 5. Voice Calls: Lock-Screen WS Preservation, Glare Audio & Fallback, Timeouts, Opus RED Ufrag

    func testVoiceCallsLockScreenWsPreservationGlareAudioTimeoutsAndOpusRedUfrag() async throws {
        let root = makeTempRoot("voice-calls-rc4")
        // Ensure `localID < peerID` so local is the polite peer on glare!
        let ids = [UUID(), UUID()].sorted { $0.uuidString.lowercased() < $1.uuidString.lowercased() }
        let localID = ids[0], peerID = ids[1]
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        defer {
            KeychainStore.delete(account: "messages-" + localID.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
        }

        let vault = try MessageVault(account: localID, directory: root)
        let core = try MessagingCore(vault: vault)
        try vault.transaction {
            try vault.put("local", "registered-device", Data(core.device.id.uuidString.lowercased().utf8))
            try MessageRequests.markAcceptedInTransaction(vault, peer: peerID)
        }
        let transport = Rc4ClosureTransport { method, path, _, _, _ in
            if method == "POST", path == "/v1/calls/turn-credentials" {
                return Data(#"{"ice_servers":[{"urls":["stun:stun.cloudflare.com:3478"]}],"ttl":300}"#.utf8)
            }
            return Data("{}".utf8)
        }
        let chat = try ChatSession(api: transport, userID: localID.uuidString)
        chat.vault = vault
        chat.core = core
        chat.history = try ConversationHistory(vault: vault)
        chat.profile = ChatProfile(id: localID, username: "local", display_name: "Local")
        chat.acceptedPeers = [peerID]
        chat.ready = true
        defer { try? chat.close() }

        let engine = Rc4MockVoiceEngine()
        let callKit = Rc4MockCallKit()
        let router = Rc4MockAudioRouter()
        let calls = VoiceCallController(
            chat: chat, engine: engine, callKit: callKit, audioRouter: router,
            clockMs: { nowMs }, autoSync: false)
        chat.voiceCalls = calls

        // 1) Lock-screen / background WS preservation while call or pending PushKit call is active!
        let socket = Rc4DummyEventSocket()
        let events = ForegroundEvents(
            connect: { socket }, hint: {}, onConnected: {}, activity: { _ in }, authorizationEnded: {})
        chat.events = events
        events.start()
        try await Task.sleep(for: .milliseconds(30))

        let pushKitUUID = UUID()
        calls.stageProvisionalPushKitCall(uuid: pushKitUUID)
        XCTAssertTrue(chat.hasActiveVoiceCall)
        chat.prepareForBackgroundSuspension()
        XCTAssertFalse(socket.isClosed, "prepareForBackgroundSuspension MUST keep /v1/events open while call is active")
        chat.setForeground(false)
        XCTAssertFalse(socket.isClosed, "setForeground(false) MUST keep /v1/events open while call is active")
        _ = calls.clearUnadoptedPushKitCall(uuid: pushKitUUID)
        XCTAssertFalse(chat.hasActiveVoiceCall)
        chat.stopEventsIfBackgroundedAndIdle()
        XCTAssertTrue(socket.isClosed, "Closing idle background call must stop /v1/events")

        // 2) Glare: awaits reportIncomingCallSynchronously before answering + ignores old call's didDeactivate!
        try await calls.startOutgoingCall(peer: peerID)
        let oldCallID = try XCTUnwrap(calls.activeCall?.callID)
        callKit.onAudioSessionActivated?(AVAudioSession.sharedInstance())
        XCTAssertEqual(calls.activeAudioCallID, oldCallID)
        XCTAssertTrue(engine.isAudioActivated)

        callKit.deferIncomingReportCompletion = true
        let glareOfferID = UUID()
        let offerSdp1 =
            [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufragAAA",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 "
                    + "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:"
                    + "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00"
            ].joined(separator: "\r\n") + "\r\n"
        calls.handleIncomingSignal(
            .makeOffer(callID: glareOfferID, sdp: offerSdp1, sentAtMs: nowMs), from: peerID, nowMs: nowMs)
        XCTAssertEqual(calls.activeCall?.callID, glareOfferID)
        XCTAssertTrue(
            callKit.requestedAnswerUUIDs.isEmpty,
            "Glare MUST wait for reportIncomingCallSynchronously completion before calling requestAnswerCall")

        // Old call's delayed didDeactivate arrives AFTER new glare call is staged -> must NOT kill audio!
        let prevDeactivations = engine.audioDeactivatedCount
        callKit.onAudioSessionDeactivated?(AVAudioSession.sharedInstance())
        XCTAssertEqual(
            engine.audioDeactivatedCount, prevDeactivations,
            "Stale didDeactivate from yielded glare call must NOT deactivate new call's audio")

        // Now CallKit fails requestAnswerCall -> direct audio fallback MUST activate router & engine!
        callKit.failRequestAnswerWithError = NSError(domain: "CallKit", code: 4)
        callKit.pendingIncomingReportCompletion?(nil)
        try await Task.sleep(for: .milliseconds(80))
        XCTAssertEqual(callKit.requestedAnswerUUIDs, [glareOfferID])
        XCTAssertGreaterThanOrEqual(router.directFallbackActivatedCount, 1)
        XCTAssertTrue(engine.isAudioActivated, "requestAnswerCall failure fallback MUST activate audio directly")
        XCTAssertEqual(calls.activeCall?.state, .connecting)

        // 3) Opus RED `a=ice-ufrag` guard: unchanged ufrag stays `.connected`, changed ufrag enters `.reconnecting`!
        calls.handleEngineConnectionState(.connected)
        XCTAssertEqual(calls.activeCall?.state, .connected)

        let sameUfragRedSdp =
            [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 63 111",
                "a=ice-ufrag:ufragAAA",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 "
                    + "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:"
                    + "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00"
            ].joined(separator: "\r\n") + "\r\n"
        calls.handleIncomingSignal(
            .makeIceRestart(callID: glareOfferID, sdp: sameUfragRedSdp, sentAtMs: nowMs + 100),
            from: peerID, nowMs: nowMs + 100)
        try await Task.sleep(for: .milliseconds(40))
        XCTAssertEqual(
            calls.activeCall?.state, .connected,
            "Opus RED SDP renegotiation with unchanged ice-ufrag must NOT force .reconnecting")
        XCTAssertEqual(engine.iceRestartAnswersCreated, 1)

        // Real ICE restart with NEW ufrag -> enters `.reconnecting` and fires dead-peer timeout!
        calls.reconnectingDeadPeerTimeoutDuration = .milliseconds(80)
        let newUfragSdp =
            [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufragBBB",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 "
                    + "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:"
                    + "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00"
            ].joined(separator: "\r\n") + "\r\n"
        calls.handleIncomingSignal(
            .makeIceRestart(callID: glareOfferID, sdp: newUfragSdp, sentAtMs: nowMs + 200),
            from: peerID, nowMs: nowMs + 200)
        XCTAssertEqual(calls.activeCall?.state, .reconnecting)
        try await Task.sleep(for: .milliseconds(160))
        XCTAssertNil(calls.activeCall, "Reconnecting dead-peer timeout must tear down stuck call")

        // 4) Connecting timeout tears down a post-answer call that never reaches `.connected`!
        calls.connectingTimeoutDuration = .milliseconds(80)
        callKit.deferIncomingReportCompletion = false
        callKit.failRequestAnswerWithError = nil
        let call2 = UUID()
        calls.handleIncomingSignal(
            .makeOffer(callID: call2, sdp: offerSdp1, sentAtMs: nowMs), from: peerID, nowMs: nowMs)
        await calls.answerIncomingCallAsync()
        XCTAssertEqual(calls.activeCall?.state, .connecting)
        try await Task.sleep(for: .milliseconds(160))
        XCTAssertNil(calls.activeCall, "Post-answer connecting timeout must tear down stuck call")
    }

    // MARK: - 6. Outbox FIFO Ordering, Dedup Before Cert Expiry, Duplicate ACK, Protected LRU & Poll Complete

    func testOutboxOrderingDedupBeforeCertExpiryProtectedLruOfflineCachesAndUploadPoll() async throws {
        let root = makeTempRoot("outbox-media-rc4")
        let aliceID = UUID(), bobID = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        defer {
            Rc4URLProtocol.state.reset(handler: nil)
            for id in [aliceID, bobID] {
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            }
            try? FileManager.default.removeItem(at: root)
        }

        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]
        let aliceVault = try MessageVault(account: aliceID, directory: root)
        let bobVault = try MessageVault(account: bobID, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)
        let bobPub = try bobCore.keys.publication(now: nowMs, count: 4)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bobID, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bobID, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))
        let alicePub = try aliceCore.keys.publication(now: nowMs, count: 2)
        let shortCert = try makeSenderCertificate(
            senderUUID: aliceID, identityPub: try PublicKey(alicePub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: UInt64(nowMs) + 24 * 3_600_000)
        try aliceCore.keys.saveSenderCertificate(shortCert, expiresMs: UInt64(nowMs) + 24 * 3_600_000)

        // 1) MessageJournal.pending(now:limit:) sorts by (createdAt, id) ascending BEFORE slicing limit!
        let idOldest = UUID(uuidString: "ffffffff-0000-4000-8000-000000000001")!
        let idMiddle = UUID(uuidString: "00000001-0000-4000-8000-000000000002")!
        let idNewest = UUID(uuidString: "00000000-0000-4000-8000-000000000003")!
        _ = try aliceCore.queue(id: idNewest, peer: bobID, text: "third", createdAt: nowMs + 300, now: nowMs + 300)
        _ = try aliceCore.queue(id: idMiddle, peer: bobID, text: "second", createdAt: nowMs + 200, now: nowMs + 300)
        _ = try aliceCore.queue(id: idOldest, peer: bobID, text: "first", createdAt: nowMs + 100, now: nowMs + 300)

        let topTwo = try aliceCore.journal.pending(now: nowMs + 400, limit: 2)
        XCTAssertEqual(topTwo.map(\.id), [idOldest, idMiddle], "pending(limit:) must sort FIFO before slicing")

        // 2) MessagingCore.receiveIncoming deduplicates already-saved incoming BEFORE SenderCertificate expiry!
        let routed = try aliceCore.queue(
            id: UUID(), peer: bobID, text: "Dedup after cert expiry", createdAt: nowMs, now: nowMs)
        XCTAssertEqual(routed.envelope.type, 4, "Test precondition: envelope must be Sealed Sender type 4")
        let wire = RoutedMessage.Received(
            id: routed.envelope.id, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: makeISO8601(nowMs), cipher_type: routed.envelope.type, ciphertext: routed.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        _ = try bobCore.receiveIncoming(wire, account: bobID, now: nowMs)
        try bobCore.journal.receiptAccepted(routed.envelope.id)
        // Re-deliver same wire message 10 days AFTER SenderCertificate expired!
        let redelivered = try bobCore.receiveIncoming(wire, account: bobID, now: nowMs + 10 * 86_400_000)
        XCTAssertEqual(redelivered.chat?.text, "Dedup after cert expiry")
        XCTAssertTrue(try bobCore.journal.pendingReceipts().contains(routed.envelope.id))

        // 3) Terminal draft states & local media errors!
        XCTAssertEqual(ChatSession.terminalDraftState(ServiceFailure(status: 413, code: "media_too_large")), "failed")
        XCTAssertEqual(ChatSession.terminalDraftState(ServiceFailure(status: 404, code: "media_unavailable")), "failed")
        XCTAssertEqual(ChatSession.terminalDraftState(ServiceFailure(status: 409, code: "media_id_conflict")), "failed")
        XCTAssertTrue(ChatSession.isTerminalLocalMediaError(MediaCryptography.Failure.invalidFile))
        XCTAssertTrue(ChatSession.isTerminalLocalMediaError(NSError(domain: NSPOSIXErrorDomain, code: Int(ENOENT))))

        // 4) Protected LRU eviction: draft/pending/voice-preview/group-outbox blobs survive while stale blobs evict!
        let repo = try AttachmentRepository(
            account: aliceID,
            directory: root.appendingPathComponent("blobs"),
            protectedBlobIDsProvider: { ChatSession.protectedOutboxBlobIDs(in: aliceVault) },
            uploadCompletePollDelaysMs: [10, 10, 10, 10]
        )
        let protectedBlobID = UUID().uuidString.lowercased()
        let staleBlobID = UUID().uuidString.lowercased()
        let fakePart = MediaPart(
            blobID: protectedBlobID, role: "original",
            plaintextBytes: 228, ciphertextBytes: 256,
            ciphertextSHA256: String(repeating: "a", count: 64))
        let stalePart = MediaPart(
            blobID: staleBlobID, role: "original",
            plaintextBytes: 228, ciphertextBytes: 256,
            ciphertextSHA256: String(repeating: "b", count: 64))
        let manifest = AttachmentManifest(
            version: 1, id: UUID().uuidString.lowercased(), kind: .photo, key: MediaCryptography.freshKey(),
            original: fakePart, thumbnail: nil, filename: "photo.jpg", contentType: "image/jpeg",
            width: 100, height: 100, durationMillis: nil)
        try Data(repeating: 0xAB, count: 256).write(to: repo.ciphertext(fakePart))
        try Data(repeating: 0xCD, count: 256).write(to: repo.ciphertext(stalePart))
        try aliceVault.transaction {
            try aliceVault.put("voice-preview", "k1", JSONEncoder().encode(manifest))
        }
        repo.pruneCiphertextCache(limitBytes: 100)
        XCTAssertTrue(FileManager.default.fileExists(atPath: repo.ciphertext(fakePart).path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: repo.ciphertext(stalePart).path))

        // 5) pollUploadComplete retries 409 media_upload_incomplete (4x) & 429 Retry-After without re-uploading!
        let partBytes = Data(repeating: 0x5A, count: 128)
        let partHash = CryptoKitHelper.sha256Hex(partBytes)
        let uploadPart = MediaPart(
            blobID: UUID().uuidString.lowercased(), role: "original",
            plaintextBytes: 100, ciphertextBytes: partBytes.count, ciphertextSHA256: partHash)
        try partBytes.write(to: repo.ciphertext(uploadPart))
        let uploadManifest = AttachmentManifest(
            version: 1, id: UUID().uuidString.lowercased(), kind: .voice, key: MediaCryptography.freshKey(),
            original: uploadPart, thumbnail: nil, filename: "voice.m4a", contentType: "audio/mp4",
            width: nil, height: nil, durationMillis: 1200)

        let directPutCount = Rc4AtomicInt()
        var completeCallCount = 0
        Rc4URLProtocol.state.reset { req in
            if req.httpMethod == "PUT" {
                directPutCount.increment()
                return .init(statusCode: 200, body: Data())
            }
            return .init(statusCode: 200, body: Data())
        }
        let mediaTransport = try CiphertextTransport(
            endpoint: URL(string: "https://rc4.media.vipi")!,
            protocolClasses: [Rc4URLProtocol.self],
            authorize: { _ in "tok" })
        let uploadAPI = Rc4ClosureTransport { method, path, _, _, _ in
            if method == "POST", path == "/v1/media/uploads" {
                let dict: [String: Any] = [
                    "id": uploadPart.blobID,
                    "state": "uploading",
                    "ciphertext_bytes": uploadPart.ciphertextBytes,
                    "ciphertext_sha256": uploadPart.ciphertextSHA256,
                    "upload_url": "https://cdn.rc4.vipi/put/\(uploadPart.blobID)",
                    "upload_method": "PUT"
                ]
                return try JSONSerialization.data(withJSONObject: dict)
            }
            if method == "POST", path == "/v1/media/uploads/\(uploadPart.blobID)/complete" {
                completeCallCount += 1
                if completeCallCount <= 2 {
                    throw ServiceFailure(status: 409, code: "media_upload_incomplete")
                }
                if completeCallCount == 3 {
                    throw ServiceFailure(status: 429, code: "rate_limited", retryAfterSeconds: 0.05)
                }
                let dict: [String: Any] = [
                    "id": uploadPart.blobID,
                    "state": "ready",
                    "ciphertext_bytes": uploadPart.ciphertextBytes,
                    "ciphertext_sha256": uploadPart.ciphertextSHA256
                ]
                return try JSONSerialization.data(withJSONObject: dict)
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        try await repo.ensureUploaded(uploadManifest, api: uploadAPI, bytes: mediaTransport, device: aliceCore.device)
        XCTAssertEqual(directPutCount.value, 1, "pollUploadComplete must NOT re-upload bytes while polling 409/429")
        XCTAssertEqual(completeCallCount, 4)

        // 6) Offline capability cache (`peer-media-device` & `peer-chat-features-device`)!
        var offline = false
        let capTransport = Rc4ClosureTransport { method, path, _, _, _ in
            if offline { throw URLError(.notConnectedToInternet) }
            if method == "GET", path.hasPrefix("/v1/media/capability/") || path.hasSuffix("/chat-features") {
                return Data(
                    #"{"version":1,"device_id":"\#(bobCore.device.id.uuidString.lowercased())"}"#.utf8)
            }
            return Data("{}".utf8)
        }
        let aliceChat = try ChatSession(api: capTransport, userID: aliceID.uuidString)
        aliceChat.vault = aliceVault
        aliceChat.core = aliceCore
        aliceChat.profile = ChatProfile(id: aliceID, username: "alice", display_name: "Alice")
        aliceChat.acceptedPeers = [bobID]
        aliceChat.ready = true
        aliceChat.advertisedChatDevice = aliceCore.device.id
        aliceChat.mediaOverride = mediaTransport
        defer { try? aliceChat.close() }

        try await aliceChat.confirmMediaCapability(bobID)
        let reactionsOnline = await aliceChat.reactionSupport(bobID)
        XCTAssertTrue(reactionsOnline)

        // Go offline -> BOTH media capability & reaction support MUST succeed from vault cache!
        offline = true
        try await aliceChat.confirmMediaCapability(bobID)
        let reactionsOffline = await aliceChat.reactionSupport(bobID)
        XCTAssertTrue(reactionsOffline, "reactionSupport must succeed offline from peer-chat-features-device cache")
    }

    // MARK: - 7. Voice Note Scroll-Survival + Proximity Earpiece Routing + RTL Scrub + Calm Footer & Preview Defaults

    func testVoiceNoteScrollSurvivalProximityEarpieceRoutingRtlAndCalmFooter() async throws {
        let root = makeTempRoot("voice-note-calm")
        let account = UUID()
        defer {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
        }

        // 1) VoiceNotePlaybackController scroll-survival + proximity earpiece routing
        let wavURL = try makeTestWavFile(in: root, durationSeconds: 2.0)
        let adapter = Rc4TestProximityAdapter()
        let controller = VoiceNotePlaybackController(proximityAdapter: adapter)
        let attachmentID = UUID().uuidString.lowercased()
        let msgID = UUID()

        controller.markVisible(attachmentID)
        controller.toggle(
            attachmentID: attachmentID, messageID: msgID, senderName: "Alice", durationHint: 2.0,
            initialPosition: 0, savePosition: { _, _ in }, clearPosition: {}, onFinished: nil
        ) {
            let copy = root.appendingPathComponent("play-\(UUID().uuidString).wav")
            try FileManager.default.copyItem(at: wavURL, to: copy)
            return copy
        }
        let deadline = ContinuousClock.now + .seconds(2)
        while controller.state != .playing && ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(25))
        }
        XCTAssertEqual(controller.state, .playing)
        XCTAssertTrue(adapter.isProximityMonitoringEnabled, "Proximity monitoring must enable while playing on speaker")
        XCTAssertFalse(controller.shouldShowMiniPlayer, "Mini-player stays hidden while bubble is visible")

        // Scroll bubble off-screen (LazyVStack recycle -> onDisappear -> markHidden) -> MUST KEEP PLAYING!
        controller.markHidden(attachmentID)
        XCTAssertEqual(controller.state, .playing, "Scrolling off-screen MUST NOT stop playing voice note")
        XCTAssertTrue(
            controller.shouldShowMiniPlayer, "Pinned mini-player MUST appear when playing bubble scrolls away")

        // Hold phone to ear -> routes to earpiece!
        adapter.proximityState = true
        controller.handleProximityStateChanged()
        XCTAssertTrue(controller.isEarpieceRouted)
        XCTAssertEqual(adapter.appliedRoutes.last, true)

        // Move phone away from ear -> restores speaker!
        adapter.proximityState = false
        controller.handleProximityStateChanged()
        XCTAssertFalse(controller.isEarpieceRouted)
        XCTAssertEqual(adapter.appliedRoutes.last, false)

        // Connect Bluetooth headset -> disables proximity monitoring immediately!
        adapter.hasExternalAudioOutput = true
        controller.handleAudioRouteChanged()
        XCTAssertFalse(adapter.isProximityMonitoringEnabled)

        // Backgrounding / stopping ALWAYS restores isProximityMonitoringEnabled = false!
        adapter.hasExternalAudioOutput = false
        controller.handleAudioRouteChanged()
        XCTAssertTrue(adapter.isProximityMonitoringEnabled)
        controller.handleScenePhaseChanged(active: false)
        XCTAssertFalse(adapter.isProximityMonitoringEnabled)
        controller.stop()
        XCTAssertFalse(controller.isActive)
        XCTAssertFalse(adapter.isProximityMonitoringEnabled)

        // 2) RTL scrubbing fraction inversion!
        XCTAssertEqual(InlineVoiceNote.scrubFraction(locationX: 25, width: 100, isRTL: false), 0.25, accuracy: 0.001)
        XCTAssertEqual(InlineVoiceNote.scrubFraction(locationX: 25, width: 100, isRTL: true), 0.75, accuracy: 0.001)

        // 3) Fresh vault initializes BOTH outside-previews AND foreground-previews consistently!
        let freshVault = try MessageVault(account: account, directory: root)
        let (hasOutside, hasForeground) = try freshVault.readTransaction {
            (
                try freshVault.notificationConsent() != nil,
                try freshVault.get("local", "foreground-previews") == Data([1])
            )
        }
        XCTAssertTrue(hasOutside)
        XCTAssertTrue(hasForeground, "Fresh vault must enable foreground-previews consistently with outside-previews")

        // 4) Calm Chat Footer: offline sync leaves global chat.notice == nil & SQLITE_BUSY is recognized!
        let offlineTransport = Rc4ClosureTransport { _, _, _, _, _ in
            throw URLError(.notConnectedToInternet)
        }
        let chat = try ChatSession(api: offlineTransport, userID: account.uuidString)
        chat.vault = freshVault
        chat.core = try MessagingCore(vault: freshVault)
        chat.history = try ConversationHistory(vault: freshVault)
        chat.profile = ChatProfile(id: account, username: "calm", display_name: "Calm")
        chat.ready = true
        defer { try? chat.close() }
        await chat.synchronize()
        XCTAssertNil(chat.notice, "Transient offline background sync MUST NOT set global chat.notice")
        XCTAssertTrue(ChatSession.isSQLiteBusyError(MessageVault.Failure.database(5)))
        XCTAssertFalse(ChatSession.isSQLiteBusyError(MessageVault.Failure.missingKey))
    }
}

private enum CryptoKitHelper {
    static func sha256Hex(_ data: Data) -> String {
        var digest = SHA256()
        digest.update(data: data)
        return digest.finalize().map { String(format: "%02x", $0) }.joined()
    }
}
