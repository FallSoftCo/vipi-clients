import AVFoundation
import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor private final class MockCallTransport: ChatTransport {
    var turnResponseData: Data?
    var turnError: Error?
    var turnRequestCount = 0

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        _ = (method, body, device, query)
        if path == "/v1/calls/turn-credentials" {
            turnRequestCount += 1
            if let turnError { throw turnError }
            if let turnResponseData {
                return try JSONDecoder().decode(T.self, from: turnResponseData)
            }
            throw ServiceFailure(status: 503, code: "turn_unavailable")
        }
        throw ServiceFailure(status: 404, code: "unmocked_route")
    }
}

@MainActor private final class MockVoiceCallMediaEngine: VoiceCallMediaEngine {
    var isLocalAudioEnabled = false
    var isRemotePlayoutEnabled = false
    var isPreRingWarm = false
    var isHealthChannelOpen = true
    var isClipsChannelOpen = true
    var currentLocalSdpFingerprint: String? = "sha-256 AA:BB:CC:DD:EE:FF"
    var currentRemoteSdpFingerprint: String?

    var onLocalIceCandidate: ((IceCandidatePayload) -> Void)?
    var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)?
    var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)?
    var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)?
    var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)?

    var startOutgoingOfferCount = 0
    var preparedIncomingOfferCount = 0
    var acceptedAnswerCount = 0
    var iceRestartCount = 0
    var lastIceServers: [TurnIceServer] = []
    var sentHealthPackets: [VipiHealthPacket] = []
    var sentInstantClips: [InstantClipWirePacket] = []

    private static let sha256Offer =
        "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
    private static let sha256Answer =
        "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00"

    func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
        _ = forceRelay
        startOutgoingOfferCount += 1
        lastIceServers = iceServers
        isLocalAudioEnabled = true
        isRemotePlayoutEnabled = true
        return [
            "v=0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "a=ice-ufrag:ufrag1234",
            "a=ice-pwd:password12345678901234",
            "a=fingerprint:sha-256 \(Self.sha256Offer)",
            "a=rtpmap:111 opus/48000/2"
        ].joined(separator: "\r\n") + "\r\n"
    }

    func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws {
        _ = forceRelay
        preparedIncomingOfferCount += 1
        lastIceServers = iceServers
        isPreRingWarm = true
        // Pre-Ring ICE Warm-Up invariant: mic & remote playout strictly OFF until Answer!
        isLocalAudioEnabled = false
        isRemotePlayoutEnabled = false
        currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
    }

    func acceptIncomingAndCreateAnswer() async throws -> String {
        acceptedAnswerCount += 1
        isPreRingWarm = false
        isLocalAudioEnabled = true
        isRemotePlayoutEnabled = true
        return [
            "v=0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "a=ice-ufrag:ufrag1234",
            "a=ice-pwd:password12345678901234",
            "a=fingerprint:sha-256 \(Self.sha256Answer)",
            "a=rtpmap:111 opus/48000/2"
        ].joined(separator: "\r\n") + "\r\n"
    }

    func applyRemoteAnswer(sdp: String) async throws {
        currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
    }

    func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String {
        currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
        return "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\n"
    }

    func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String {
        _ = (packetLossPercent, spottyTier1)
        iceRestartCount += 1
        return "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\n"
    }

    func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async { _ = candidate }
    func setLocalAudioEnabled(_ enabled: Bool) { isLocalAudioEnabled = enabled }
    func setRemotePlayoutEnabled(_ enabled: Bool) { isRemotePlayoutEnabled = enabled }
    func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) { _ = (enableRed, spottyTier1) }
    func sendHealthPacket(_ packet: VipiHealthPacket) { sentHealthPackets.append(packet) }

    @discardableResult
    func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool {
        guard isClipsChannelOpen else { return false }
        sentInstantClips.append(packet)
        return true
    }

    func audioSessionDidActivate(_ session: AVAudioSession) { _ = session }
    func audioSessionDidDeactivate(_ session: AVAudioSession) { _ = session }

    func close() {
        isLocalAudioEnabled = false
        isRemotePlayoutEnabled = false
        isPreRingWarm = false
    }
}

@MainActor private final class MockCallKitManager: CallKitManaging {
    var onStartOutgoing: ((UUID) -> Void)?
    var onAnswerCall: ((UUID) -> Void)?
    var onEndCall: ((UUID) -> Void)?
    var onSetMuted: ((UUID, Bool) -> Void)?
    var onProviderDidReset: (() -> Void)?
    var onAudioSessionActivated: ((AVAudioSession) -> Void)?
    var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?

    var reportedIncomingCallIDs: [UUID] = []
    var startedOutgoingCallIDs: [UUID] = []
    var requestedAnswerCallIDs: [UUID] = []
    var requestedEndCallIDs: [UUID] = []
    var connectedOutgoingCallIDs: [UUID] = []
    var endedCallReasons: [(UUID, CallHangupReason)] = []

    func reportIncomingCallSynchronously(
        callUUID: UUID, peerDisplayName: String, peerHandle: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        _ = (peerDisplayName, peerHandle)
        reportedIncomingCallIDs.append(callUUID)
        completion(nil)
    }

    func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
        _ = (peerDisplayName, peerHandle)
        startedOutgoingCallIDs.append(callUUID)
    }

    func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
        requestedAnswerCallIDs.append(callUUID)
        onAnswerCall?(callUUID)
        completion(nil)
    }

    func reportOutgoingCallConnecting(callUUID: UUID) { _ = callUUID }
    func reportOutgoingCallConnected(callUUID: UUID) { connectedOutgoingCallIDs.append(callUUID) }
    func requestEndCall(callUUID: UUID) { requestedEndCallIDs.append(callUUID) }
    func requestSetMuted(callUUID: UUID, muted: Bool) { _ = (callUUID, muted) }
    func reportCallEnded(callUUID: UUID, reason: CallHangupReason) { endedCallReasons.append((callUUID, reason)) }
}

@MainActor private final class MockCallAudioRouter: CallAudioRouting {
    var currentRoute: CallAudioRoute = .earpiece
    var isSpeakerEnabled = false
    var localVad = false
    var zeroPcmFault = false
    var isNetworkTransitioning = false
    var allowRecordPermission = true
    var onRouteChanged: ((CallAudioRoute) -> Void)?
    var onNetworkPathTransition: ((Bool, String) -> Void)?

    var playedEarcons: [CallHealthEarconCue] = []
    var switchedToPhoneMicCount = 0
    var lastPlayedClipRate: Float?

    func requestRecordPermission() async -> Bool { allowRecordPermission }
    func prepareForCall() {}
    func audioSessionActivatedByCallKit(_ session: AVAudioSession) { _ = session }
    func audioSessionDeactivatedByCallKit(_ session: AVAudioSession) { _ = session }
    func setSpeakerEnabled(_ enabled: Bool) {
        isSpeakerEnabled = enabled
        currentRoute = enabled ? .speaker : .earpiece
    }
    func switchToPhoneMic() {
        switchedToPhoneMicCount += 1
        zeroPcmFault = false
        currentRoute = .earpiece
    }
    func playEarcon(_ cue: CallHealthEarconCue) { playedEarcons.append(cue) }
    func ingestCapturedPcmForGuard(samples: [Int16], nowMs: Int64) { _ = (samples, nowMs) }
    func ingestMediaSourceTelemetry(
        audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
    ) {
        var guardState = CallPcmGuardState()
        let result = guardState.ingestMediaSourceStats(
            audioLevel: audioLevel,
            energyDelta: energyDelta,
            durationDelta: durationDelta,
            isMuted: isMuted,
            nowMs: nowMs
        )
        localVad = result.localVad
        zeroPcmFault = result.zeroPcmFault
    }
    func startInstantClipRecording() async throws {}
    func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)? {
        (Data([0x11, 0x22, 0x33]), 2_400, "audio/mp4")
    }
    func cancelInstantClipRecording() {}
    func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void) {
        _ = data
        lastPlayedClipRate = rate
        onFinish()
    }
    func stopInstantClipPlayback() {}
    func teardown() {}
}

@MainActor final class Wave6C1Tests: XCTestCase {
    private func cleanup(accounts: [UUID], root: URL, vaults: [MessageVault]) {
        for vault in vaults { try? vault.close() }
        try? FileManager.default.removeItem(at: root)
        for id in accounts {
            KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            KeychainStore.delete(account: "profile-test-" + id.uuidString.lowercased())
        }
    }

    private func makeSessionEnv(trusted: Bool = true) throws -> (
        alice: UUID, bob: UUID, root: URL, vault: MessageVault,
        session: ChatSession, transport: MockCallTransport
    ) {
        let alice = UUID()
        let bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("w6c1-\(UUID())")
        let vault = try MessageVault(account: alice, directory: root.appendingPathComponent("a"))
        let transport = MockCallTransport()
        let session = ChatSession(
            qualificationAPI: transport,
            userID: "test-" + alice.uuidString.lowercased(),
            ready: true,
            profile: ChatProfile(id: alice, username: "alice", display_name: "Alice"),
            vault: vault
        )
        session.core = try MessagingCore(vault: vault)
        session.history = try ConversationHistory(vault: vault)
        if trusted {
            try MessageRequests.accept(vault, peer: bob)
            session.acceptedPeers.insert(bob)
        }
        return (alice, bob, root, vault, session, transport)
    }

    // MARK: - 1. Fail-Closed Trust, Blocked & Identity-Change Gates

    func testVoiceCallControllerFailsClosedOnUntrustedBlockedAndIdentityChangedPeers() async throws {
        let env = try makeSessionEnv(trusted: false)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.vault]) }

        let engine = MockVoiceCallMediaEngine()
        let callKit = MockCallKitManager()
        let audio = MockCallAudioRouter()
        let controller = VoiceCallController(
            chat: env.session, engine: engine, callKit: callKit, audioRouter: audio, autoSync: false
        )

        // 1. Unaccepted Message Request -> outgoing throws & incoming offer ignored
        do {
            try await controller.startOutgoingCall(peer: env.bob)
            XCTFail("Expected unaccepted message request to fail closed")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.code, "message_request_not_accepted")
        }
        let offer = CallSignalPayload.makeOffer(
            callID: UUID(), sdp: "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n", sentAtMs: env.session.now
        )
        controller.handleIncomingSignal(offer, from: env.bob, nowMs: env.session.now)
        XCTAssertNil(controller.activeCall)
        XCTAssertTrue(callKit.reportedIncomingCallIDs.isEmpty)

        // 2. Accept peer, then mark identity-change -> outgoing throws & incoming ignored
        try MessageRequests.accept(env.vault, peer: env.bob)
        env.session.acceptedPeers.insert(env.bob)
        env.session.changedIdentities.insert(env.bob)
        do {
            try await controller.startOutgoingCall(peer: env.bob)
            XCTFail("Expected identity-change peer to fail closed")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.code, "peer_identity_review_required")
        }
        controller.handleIncomingSignal(offer, from: env.bob, nowMs: env.session.now)
        XCTAssertNil(controller.activeCall)
        XCTAssertTrue(callKit.reportedIncomingCallIDs.isEmpty)

        // 3. Clear identity change, mark blocked -> outgoing throws & incoming ignored
        env.session.changedIdentities.remove(env.bob)
        env.session.blockedPeers.insert(env.bob)
        do {
            try await controller.startOutgoingCall(peer: env.bob)
            XCTFail("Expected blocked peer to fail closed")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.code, "contact_blocked")
        }
        controller.handleIncomingSignal(offer, from: env.bob, nowMs: env.session.now)
        XCTAssertNil(controller.activeCall)
        XCTAssertTrue(callKit.reportedIncomingCallIDs.isEmpty)
    }

    // MARK: - 2. Pre-Ring ICE Warm-Up Mic-Disabled-Until-Answer & Stale Offer Guard

    func testPreRingIceWarmUpKeepsMicDisabledUntilAnswerAndRejectsStaleOffers() async throws {
        let env = try makeSessionEnv(trusted: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.vault]) }

        let now: Int64 = 1_765_670_400_000
        let engine = MockVoiceCallMediaEngine()
        let callKit = MockCallKitManager()
        let audio = MockCallAudioRouter()
        let controller = VoiceCallController(
            chat: env.session, engine: engine, callKit: callKit, audioRouter: audio,
            clockMs: { now }, autoSync: false
        )

        // Stale offer (> 45s old) is silently dropped before CallKit or ICE warm-up
        let staleOffer = CallSignalPayload.makeOffer(
            callID: UUID(), sdp: "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n", sentAtMs: now - 46_000
        )
        controller.handleIncomingSignal(staleOffer, from: env.bob, nowMs: now)
        XCTAssertNil(controller.activeCall)
        XCTAssertTrue(callKit.reportedIncomingCallIDs.isEmpty)

        // Fresh offer: synchronous CallKit report + background Pre-Ring ICE warm-up with mic OFF!
        let callID = UUID()
        let freshOffer = CallSignalPayload.makeOffer(
            callID: callID,
            sdp: [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 "
                    + "12:34:56:78:9A:BC:DE:F0:12:34:56:78:9A:BC:DE:F0:"
                    + "12:34:56:78:9A:BC:DE:F0:12:34:56:78:9A:BC:DE:F0"
            ].joined(separator: "\r\n") + "\r\n",
            sentAtMs: now - 2_000
        )
        controller.handleIncomingSignal(freshOffer, from: env.bob, nowMs: now)

        // Synchronous invariant: CallKit MUST already have the incoming call report immediately.
        XCTAssertEqual(callKit.reportedIncomingCallIDs, [callID])
        XCTAssertEqual(controller.activeCall?.state, .incomingRinging)
        XCTAssertEqual(controller.activeCall?.isPreRingWarm, true)

        // Wait for async warm-up task to prepare ICE/TURN while still ringing.
        await controller.preRingWarmTask?.value
        XCTAssertEqual(engine.preparedIncomingOfferCount, 1)
        XCTAssertTrue(engine.isPreRingWarm)
        // CRITICAL INVARIANT: mic and playout MUST remain OFF until user taps Answer!
        XCTAssertFalse(engine.isLocalAudioEnabled)
        XCTAssertFalse(engine.isRemotePlayoutEnabled)

        // User taps Answer -> mic & playout enable, Answer SDP sent!
        await controller.answerIncomingCallAsync()
        XCTAssertEqual(engine.acceptedAnswerCount, 1)
        XCTAssertTrue(engine.isLocalAudioEnabled)
        XCTAssertTrue(engine.isRemotePlayoutEnabled)
        XCTAssertEqual(controller.activeCall?.state, .connecting)
    }

    // MARK: - 3. Auto-Clearing "Call Me" on Call Connected

    func testCallMeStoreAutoClearsTheInstantCallConnects() async throws {
        let env = try makeSessionEnv(trusted: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.vault]) }

        let now = env.session.now
        let ping = CallMePayload.makeRequest(
            urgency: .soon, preset: .freeFor30m, topic: "Quick dinner plan", nowMs: now
        )
        try env.vault.transaction {
            _ = try CallMeStore.receiveInTransaction(
                env.vault, peer: env.bob, payload: ping, createdAt: now, now: now
            )
        }
        XCTAssertNotNil(CallMeStore.activePing(in: env.vault, peer: env.bob, now: now))

        let engine = MockVoiceCallMediaEngine()
        let callKit = MockCallKitManager()
        let audio = MockCallAudioRouter()
        let controller = VoiceCallController(
            chat: env.session, engine: engine, callKit: callKit, audioRouter: audio,
            clockMs: { now }, autoSync: false
        )

        try await controller.startOutgoingCall(peer: env.bob)
        XCTAssertEqual(controller.activeCall?.state, .outgoingDialing)
        // Still dialing -> ping still active until call actually connects.
        XCTAssertNotNil(CallMeStore.activePing(in: env.vault, peer: env.bob, now: now))

        // Engine reports ICE/media connected -> CallMeStore.resolveOnCallConnected fires automatically!
        engine.onConnectionStateChanged?(.connected)
        XCTAssertEqual(controller.activeCall?.state, .connected)
        XCTAssertNil(CallMeStore.activePing(in: env.vault, peer: env.bob, now: now))
        XCTAssertEqual(callKit.connectedOutgoingCallIDs.count, 1)
    }

    // MARK: - 4. Instant Clips Fallback, 0.75× Learner Replay & BT Zero-PCM Recovery

    func testInstantClipsFallbackLearnerReplayAndBtMicRouteRecovery() async throws {
        let env = try makeSessionEnv(trusted: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.vault]) }

        var now = env.session.now
        let engine = MockVoiceCallMediaEngine()
        let callKit = MockCallKitManager()
        let audio = MockCallAudioRouter()
        let controller = VoiceCallController(
            chat: env.session, engine: engine, callKit: callKit, audioRouter: audio,
            clockMs: { now }, autoSync: false
        )

        try await controller.startOutgoingCall(peer: env.bob)
        engine.onConnectionStateChanged?(.connected)

        // Simulate Bluetooth Zero-PCM fault >= 800ms -> micRouteFault + .micFault earcon
        audio.currentRoute = .bluetooth(name: "AirPods Pro")
        audio.zeroPcmFault = true
        let healthyStats = VoiceEngineStatsSnapshot(
            rxAudioPkts500ms: 25, rxLossPermille: 0, concealedMs500ms: 0, rttMs: 45, receivedMediaNow: true
        )
        controller.processHealthTick(stats: healthyStats, nowMs: now)
        now += 850
        controller.processHealthTick(stats: healthyStats, nowMs: now)
        XCTAssertEqual(controller.activeCall?.healthState, .micRouteFault)
        XCTAssertTrue(audio.playedEarcons.contains(.micFault))
        XCTAssertEqual(engine.sentHealthPackets.count, 2)

        // 1-tap [Use Phone Mic] recovers route without dropping the active call
        controller.switchToPhoneMic()
        XCTAssertEqual(audio.switchedToPhoneMicCount, 1)
        XCTAssertEqual(controller.activeCall?.healthState, .calm)
        XCTAssertEqual(controller.activeCall?.state, .connected)

        // Switch to Instant Clips -> continuous mic turns off; clip sends over DataChannel when open
        controller.switchToInstantClips()
        XCTAssertEqual(controller.activeCall?.state, .instantClips)
        XCTAssertFalse(engine.isLocalAudioEnabled)
        controller.sendInstantClipData(Data([0x01, 0x02, 0x03]), durationMs: 2_500)
        XCTAssertEqual(engine.sentInstantClips.count, 1)
        XCTAssertEqual(controller.activeCall?.instantClips.count, 1)

        // Close SCTP DataChannel -> falls back cleanly to E2EE MessagingCore draft
        engine.isClipsChannelOpen = false
        controller.sendInstantClipData(Data([0x04, 0x05, 0x06]), durationMs: 3_000)
        XCTAssertEqual(engine.sentInstantClips.count, 1)
        XCTAssertEqual(controller.activeCall?.instantClips.count, 2)

        // Toggle learner replay speed to 0.75× and play clip
        controller.toggleClipPlaybackRate()
        XCTAssertEqual(controller.activeCall?.clipPlaybackRate, 0.75)
        let firstClip = try XCTUnwrap(controller.activeCall?.instantClips.first)
        controller.playInstantClip(firstClip)
        XCTAssertEqual(audio.lastPlayedClipRate, 0.75)

        // Resume live call re-enables mic and returns to .connected
        controller.resumeLiveCallFromClips()
        XCTAssertEqual(controller.activeCall?.state, .connected)
        XCTAssertTrue(engine.isLocalAudioEnabled)
    }

    // MARK: - 5. MessagingCore urgency="call" & TURN Credential Decoding + 503 STUN Fallback

    func testMessagingCoreCallSignalWireUrgencyAndTurnCredentialDecoding() async throws {
        // TURN Cloudflare array format
        let cloudflareJSON = Data(
            """
            {
              "ice_servers": [
                {
                  "urls": ["turn:turn.cloudflare.com:3478?transport=udp", "turns:turn.cloudflare.com:5349?transport=tcp"],
                  "username": "cf-user",
                  "credential": "cf-pass"
                }
              ],
              "ttl": 3600
            }
            """.utf8
        )
        let decodedCF = try JSONDecoder().decode(TurnCredentialsResponse.self, from: cloudflareJSON)
        XCTAssertEqual(decodedCF.ttlSeconds, 3600)
        XCTAssertEqual(decodedCF.resolvedIceServers.count, 1)
        XCTAssertEqual(decodedCF.resolvedIceServers[0].username, "cf-user")

        // Flat Coturn format
        let coturnJSON = Data(
            """
            {
              "urls": "turn:turn.mambovipi.app:3478",
              "username": "1765674000:abc",
              "credential": "hmac-token",
              "ttl": 1800
            }
            """.utf8
        )
        let decodedCoturn = try JSONDecoder().decode(TurnCredentialsResponse.self, from: coturnJSON)
        XCTAssertEqual(decodedCoturn.resolvedIceServers.first?.urls, ["turn:turn.mambovipi.app:3478"])

        // 503 graceful STUN fallback
        let env = try makeSessionEnv(trusted: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.vault]) }
        env.transport.turnError = ServiceFailure(status: 503, code: "turn_unavailable")
        let fallback = await env.transport.fetchTurnCredentials(device: try XCTUnwrap(env.session.core?.device))
        XCTAssertEqual(fallback, TurnCredentialsResponse.stunFallback)

        // MessagingCore E2EE call_signal round-trip + urgency="call" + zero timeline pollution
        let bobVault = try MessageVault(account: env.bob, directory: env.root.appendingPathComponent("b"))
        defer { try? bobVault.close() }
        let bobCore = try MessagingCore(vault: bobVault)
        let aliceCore = try XCTUnwrap(env.session.core)
        let now = env.session.now
        let bobKeys = try bobCore.keys.publication(now: now, count: 1)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: env.bob,
            requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: env.bob, device_id: bobCore.device.id,
                signal_device_id: 1, registration_id: bobKeys.registration_id,
                identity_key: bobKeys.identity_key, signed: bobKeys.signed,
                one_time: try XCTUnwrap(bobKeys.one_time.first)
            )
        )
        try MessageRequests.accept(bobVault, peer: env.alice)

        let offer = CallSignalPayload.makeOffer(
            callID: UUID(), sdp: "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n", sentAtMs: now
        )
        let routed = try aliceCore.queue(
            id: UUID(), peer: env.bob, text: offer.fallbackText(),
            createdAt: now, now: now, silent: offer.shouldSendSilently, callSignal: offer
        )
        XCTAssertEqual(routed.urgency, "call")
        XCTAssertFalse(routed.silent)
        let wireJSON = try XCTUnwrap(
            try JSONSerialization.jsonObject(with: routed.sendData()) as? [String: Any]
        )
        XCTAssertEqual(wireJSON["urgency"] as? String, "call")
        XCTAssertNil(wireJSON["silent"])

        let received = try bobCore.receive(routed, now: now)
        XCTAssertEqual(received.callSignal, offer)
        let bobHistory = try ConversationHistory(vault: bobVault)
        XCTAssertTrue(try bobHistory.messages(peer: env.alice).isEmpty)
    }
}
