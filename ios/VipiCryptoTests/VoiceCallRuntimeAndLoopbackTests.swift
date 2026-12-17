import AVFoundation
import CallKit
import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor
final class VoiceCallRuntimeAndLoopbackTests: XCTestCase {
    private static let validSha256A =
        "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0"
    private static let validSha256B =
        "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00"

    private final class MockSyncTransport: ChatTransport {
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            let value: [String: Any]
            if path == "/v1/calls/turn-credentials" {
                value = ["ice_servers": [["urls": ["stun:stun.cloudflare.com:3478"]]], "ttl": 300]
            } else {
                value = ["messages": [], "next_cursor": NSNull()]
            }
            return try JSONDecoder().decode(type, from: JSONSerialization.data(withJSONObject: value))
        }
    }

    private final class SpyVoiceEngine: VoiceCallMediaEngine {
        var isLocalAudioEnabled = false
        var isRemotePlayoutEnabled = false
        var isPreRingWarm = false
        var isHealthChannelOpen = true
        var isClipsChannelOpen = true
        var currentLocalSdpFingerprint: String? = "sha-256 \(VoiceCallRuntimeAndLoopbackTests.validSha256A)"
        var currentRemoteSdpFingerprint: String?
        var onLocalIceCandidate: ((IceCandidatePayload) -> Void)?
        var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)?
        var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)?
        var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)?
        var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)?

        var addedIceCandidates: [IceCandidatePayload] = []
        var activatedSessions = 0
        var deactivatedSessions = 0
        var iceRestartCount = 0
        var sentClips: [InstantClipWirePacket] = []
        var allowClipDataChannel = true
        var closeCount = 0

        func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
            _ = (iceServers, forceRelay)
            isLocalAudioEnabled = true
            isRemotePlayoutEnabled = true
            return
                "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=fingerprint:sha-256 \(VoiceCallRuntimeAndLoopbackTests.validSha256A)\r\na=rtpmap:111 opus/48000/2\r\n"
        }

        func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws {
            _ = (iceServers, forceRelay)
            isPreRingWarm = true
            isLocalAudioEnabled = false
            isRemotePlayoutEnabled = false
            currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
        }

        func acceptIncomingAndCreateAnswer() async throws -> String {
            isPreRingWarm = false
            isLocalAudioEnabled = true
            isRemotePlayoutEnabled = true
            return
                "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=fingerprint:sha-256 \(VoiceCallRuntimeAndLoopbackTests.validSha256B)\r\na=rtpmap:111 opus/48000/2\r\n"
        }

        func applyRemoteAnswer(sdp: String) async throws {
            currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
        }

        func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String {
            currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
            return
                "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=fingerprint:sha-256 \(VoiceCallRuntimeAndLoopbackTests.validSha256B)\r\na=rtpmap:111 opus/48000/2\r\n"
        }

        func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String {
            _ = (packetLossPercent, spottyTier1)
            iceRestartCount += 1
            return
                "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=fingerprint:sha-256 \(VoiceCallRuntimeAndLoopbackTests.validSha256A)\r\na=rtpmap:111 opus/48000/2\r\n"
        }

        func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async {
            addedIceCandidates.append(candidate)
        }
        func setLocalAudioEnabled(_ enabled: Bool) { isLocalAudioEnabled = enabled }
        func setRemotePlayoutEnabled(_ enabled: Bool) { isRemotePlayoutEnabled = enabled }
        func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) { _ = (enableRed, spottyTier1) }
        func sendHealthPacket(_ packet: VipiHealthPacket) { _ = packet }
        func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool {
            sentClips.append(packet)
            return allowClipDataChannel
        }
        func audioSessionDidActivate(_ session: AVAudioSession) {
            _ = session
            activatedSessions += 1
        }
        func audioSessionDidDeactivate(_ session: AVAudioSession) {
            _ = session
            deactivatedSessions += 1
        }
        func close() {
            closeCount += 1
            isLocalAudioEnabled = false
            isRemotePlayoutEnabled = false
            isPreRingWarm = false
        }
    }

    private final class SpyCallKit: CallKitManaging {
        var onStartOutgoing: ((UUID) -> Void)?
        var onAnswerCall: ((UUID) -> Void)?
        var onEndCall: ((UUID) -> Void)?
        var onSetMuted: ((UUID, Bool) -> Void)?
        var onProviderDidReset: (() -> Void)?
        var onAudioSessionActivated: ((AVAudioSession) -> Void)?
        var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?

        var reportedIncoming: [UUID] = []
        var requestedEnds: [UUID] = []
        var reportedEnds: [(UUID, CallHangupReason)] = []
        var requestedMutes: [(UUID, Bool)] = []
        var outgoingConnecting: [UUID] = []
        var outgoingConnected: [UUID] = []

        func reportIncomingCallSynchronously(
            callUUID: UUID, peerDisplayName: String, peerHandle: String,
            completion: @escaping @Sendable (Error?) -> Void
        ) {
            _ = (peerDisplayName, peerHandle)
            reportedIncoming.append(callUUID)
            completion(nil)
        }
        func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
            _ = (callUUID, peerDisplayName, peerHandle)
        }
        func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
            completion(nil)
            onAnswerCall?(callUUID)
        }
        func reportOutgoingCallConnecting(callUUID: UUID) { outgoingConnecting.append(callUUID) }
        func reportOutgoingCallConnected(callUUID: UUID) { outgoingConnected.append(callUUID) }
        func requestEndCall(callUUID: UUID) { requestedEnds.append(callUUID) }
        func requestSetMuted(callUUID: UUID, muted: Bool) { requestedMutes.append((callUUID, muted)) }
        func reportCallEnded(callUUID: UUID, reason: CallHangupReason) { reportedEnds.append((callUUID, reason)) }
    }

    private final class SpyAudioRouter: CallAudioRouting {
        var currentRoute: CallAudioRoute = .earpiece
        var isSpeakerEnabled = false
        var localVad = false
        var zeroPcmFault = false
        var isNetworkTransitioning = false
        var onRouteChanged: ((CallAudioRoute) -> Void)?
        var onNetworkPathTransition: ((Bool, String) -> Void)?
        var activatedCount = 0
        var deactivatedCount = 0
        var playedClips = 0

        func requestRecordPermission() async -> Bool { true }
        func prepareForCall() {}
        func audioSessionActivatedByCallKit(_ session: AVAudioSession) {
            _ = session
            activatedCount += 1
        }
        func audioSessionDeactivatedByCallKit(_ session: AVAudioSession) {
            _ = session
            deactivatedCount += 1
        }
        func setSpeakerEnabled(_ enabled: Bool) { isSpeakerEnabled = enabled }
        func switchToPhoneMic() {}
        func playEarcon(_ cue: CallHealthEarconCue) { _ = cue }
        func ingestCapturedPcmForGuard(samples: [Int16], nowMs: Int64) { _ = (samples, nowMs) }
        func ingestMediaSourceTelemetry(
            audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
        ) {
            _ = (audioLevel, energyDelta, durationDelta, isMuted, nowMs)
        }
        func startInstantClipRecording() async throws {}
        func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)? { nil }
        func cancelInstantClipRecording() {}
        func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void) {
            _ = (data, rate)
            playedClips += 1
            onFinish()
        }
        func stopInstantClipPlayback() {}
        func teardown() {}
    }

    private func makeChatSession() throws -> (
        session: ChatSession, vault: MessageVault, root: URL, account: UUID, peer: UUID
    ) {
        let account = UUID(), peer = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("voice-ctrl-\(UUID())")
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        try MessageRequests.accept(vault, peer: peer)
        let session = ChatSession(
            qualificationAPI: MockSyncTransport(),
            userID: "voice-test-\(UUID())",
            ready: true,
            profile: ChatProfile(id: account, username: "alice", display_name: "Alice"),
            vault: vault
        )
        session.core = core
        session.history = try ConversationHistory(vault: vault)
        session.acceptedPeers.insert(peer)
        return (session, vault, root, account, peer)
    }

    private func waitUntil(
        timeoutMs: Int = 2_000,
        pollMs: Int = 5,
        condition: @MainActor () -> Bool
    ) async throws -> Bool {
        let deadline = ContinuousClock.now.advanced(by: .milliseconds(timeoutMs))
        while !condition() && ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(pollMs))
        }
        return condition()
    }

    // MARK: - 1. Real CallKitBridge Configuration & CXProviderDelegate Callbacks

    func testCallKitBridgePrivacyConfigDelegatesAndReasonMapping() async throws {
        let bridge = CallKitBridge()
        defer { bridge.cxProvider.invalidate() }
        // Let any automatic initial CXProvider reset settle before attaching spy counters.
        var initialResetSeen = false
        bridge.onProviderDidReset = { initialResetSeen = true }
        _ = try await waitUntil(timeoutMs: 80) { initialResetSeen }
        let config = bridge.providerConfiguration
        XCTAssertFalse(config.includesCallsInRecents, "E2EE calls must never leak to Recents/iCloud")
        XCTAssertFalse(config.supportsVideo)
        XCTAssertEqual(config.maximumCallsPerCallGroup, 1)
        XCTAssertEqual(config.maximumCallGroups, 1)
        XCTAssertTrue(config.supportedHandleTypes.contains(.generic))

        let callID = UUID()
        var started: UUID?
        var answered: UUID?
        var ended: UUID?
        var mutedEvent: (UUID, Bool)?
        var resetCount = 0
        var activatedCount = 0
        var deactivatedCount = 0

        bridge.onStartOutgoing = { started = $0 }
        bridge.onAnswerCall = { answered = $0 }
        bridge.onEndCall = { ended = $0 }
        bridge.onSetMuted = { mutedEvent = ($0, $1) }
        bridge.onProviderDidReset = { resetCount += 1 }
        bridge.onAudioSessionActivated = { _ in activatedCount += 1 }
        bridge.onAudioSessionDeactivated = { _ in deactivatedCount += 1 }

        let startAction = CXStartCallAction(call: callID, handle: CXHandle(type: .generic, value: "alice"))
        bridge.provider(bridge.cxProvider, perform: startAction)
        let answerAction = CXAnswerCallAction(call: callID)
        bridge.provider(bridge.cxProvider, perform: answerAction)
        let muteAction = CXSetMutedCallAction(call: callID, muted: true)
        bridge.provider(bridge.cxProvider, perform: muteAction)
        let endAction = CXEndCallAction(call: callID)
        bridge.provider(bridge.cxProvider, perform: endAction)
        bridge.provider(bridge.cxProvider, didActivate: AVAudioSession.sharedInstance())
        bridge.provider(bridge.cxProvider, didDeactivate: AVAudioSession.sharedInstance())
        bridge.providerDidReset(bridge.cxProvider)

        let callbacksDelivered = try await waitUntil {
            started == callID && answered == callID && mutedEvent?.0 == callID && ended == callID
                && resetCount >= 1 && activatedCount == 1 && deactivatedCount >= 2
        }
        XCTAssertTrue(callbacksDelivered)

        XCTAssertEqual(started, callID)
        XCTAssertEqual(answered, callID)
        XCTAssertEqual(mutedEvent?.0, callID)
        XCTAssertEqual(mutedEvent?.1, true)
        XCTAssertEqual(ended, callID)
        XCTAssertEqual(resetCount, 1)
        XCTAssertEqual(activatedCount, 1)
        XCTAssertEqual(deactivatedCount, 2)  // didDeactivate + providerDidReset

        // Exercise outgoing/end CallKit reporting methods across all CallHangupReason cases.
        bridge.reportOutgoingCallConnecting(callUUID: callID)
        bridge.reportOutgoingCallConnected(callUUID: callID)
        bridge.requestSetMuted(callUUID: callID, muted: false)
        for reason in CallHangupReason.allCases {
            bridge.reportCallEnded(callUUID: UUID(), reason: reason)
        }
    }

    // MARK: - 2. Real VoiceCallController CallKit/Signaling/Network/InstantClips Paths

    func testVoiceCallControllerCallKitDelegatesSignalingNetworkHandoffAndClipsCap() async throws {
        let env = try makeChatSession()
        defer {
            try? env.session.close()
            try? env.vault.close()
            try? FileManager.default.removeItem(at: env.root)
            KeychainStore.delete(account: "messages-" + env.account.uuidString.lowercased())
        }
        var clock: Int64 = 1_765_670_400_000
        let engine = SpyVoiceEngine()
        let callKit = SpyCallKit()
        let router = SpyAudioRouter()
        let controller = VoiceCallController(
            chat: env.session, engine: engine, callKit: callKit, audioRouter: router,
            clockMs: { clock }, autoSync: false
        )
        defer { controller.close() }

        // 2A. Incoming offer -> CallKit onEndCall while ringing declines with ZERO double-end bounce!
        let call1 = UUID()
        let offer1 = CallSignalPayload.makeOffer(
            callID: call1,
            sdp:
                "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=fingerprint:sha-256 \(Self.validSha256B)\r\na=rtpmap:111 opus/48000/2\r\n",
            sentAtMs: clock
        )
        controller.handleIncomingSignal(offer1, from: env.peer, nowMs: clock)
        XCTAssertEqual(controller.activeCall?.state, .incomingRinging)

        callKit.onEndCall?(call1)
        XCTAssertNil(controller.activeCall)
        XCTAssertTrue(callKit.requestedEnds.isEmpty, "fromCallKit end must NOT call requestEndCall")
        XCTAssertTrue(callKit.reportedEnds.isEmpty, "fromCallKit end must NOT call reportCallEnded")

        // 2B. Outgoing call -> ringing -> answer -> ICE -> audioSessionActivated -> mute -> network handoff -> clips cap!
        try await controller.startOutgoingCall(peer: env.peer)
        let call2 = try XCTUnwrap(controller.activeCall?.callID)
        XCTAssertEqual(controller.activeCall?.state, .outgoingDialing)

        controller.handleIncomingSignal(
            .makeRinging(callID: call2, sentAtMs: clock + 100), from: env.peer, nowMs: clock + 100)
        // Queue ICE candidate before answer ready, then apply answer -> candidate drains!
        let ice1 = IceCandidatePayload(
            sdpMid: "0", sdpMLineIndex: 0, candidate: "candidate:1 1 udp 2122260223 192.0.2.1 54400 typ host")
        controller.handleIncomingSignal(
            .makeIce(callID: call2, candidate: ice1, sentAtMs: clock + 150), from: env.peer, nowMs: clock + 150)

        let answerSdp =
            "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=fingerprint:sha-256 \(Self.validSha256B)\r\na=rtpmap:111 opus/48000/2\r\n"
        controller.handleIncomingSignal(
            .makeAnswer(callID: call2, sdp: answerSdp, sentAtMs: clock + 200), from: env.peer, nowMs: clock + 200)
        let answerApplied = try await waitUntil {
            controller.activeCall?.state == .connecting && engine.addedIceCandidates == [ice1]
        }
        XCTAssertTrue(answerApplied)
        XCTAssertEqual(controller.activeCall?.state, .connecting)
        XCTAssertEqual(engine.addedIceCandidates, [ice1])

        // Audio session activated/deactivated from CallKit forwards to router + engine
        callKit.onAudioSessionActivated?(AVAudioSession.sharedInstance())
        XCTAssertEqual(router.activatedCount, 1)
        XCTAssertEqual(engine.activatedSessions, 1)

        // Engine connects -> CallKit mute toggles engine mic
        engine.onConnectionStateChanged?(.connected)
        XCTAssertEqual(controller.activeCall?.state, .connected)
        callKit.onSetMuted?(call2, true)
        XCTAssertEqual(controller.activeCall?.isMuted, true)
        XCTAssertFalse(engine.isLocalAudioEnabled)
        callKit.onSetMuted?(call2, false)
        XCTAssertEqual(controller.activeCall?.isMuted, false)
        XCTAssertTrue(engine.isLocalAudioEnabled)

        // Network path transition triggers proactive ICE restart & reconnecting state
        clock += 6_000
        router.onNetworkPathTransition?(true, "cellular")
        let iceRestarted = try await waitUntil { engine.iceRestartCount == 1 }
        XCTAssertTrue(iceRestarted)
        XCTAssertEqual(engine.iceRestartCount, 1)
        engine.onConnectionStateChanged?(.disconnected)
        XCTAssertEqual(controller.activeCall?.state, .reconnecting)
        engine.onConnectionStateChanged?(.connected)
        XCTAssertEqual(controller.activeCall?.state, .connected)

        // receiveInstantClip deduplication + strict 24-clip cap!
        let dupID = UUID().uuidString.lowercased()
        let clipAudio = Data([0x01, 0x02, 0x03, 0x04])
        controller.receiveInstantClip(
            id: dupID, audioData: clipAudio, durationMs: 1_200, mime: "audio/mp4", nowMs: clock)
        controller.receiveInstantClip(
            id: dupID, audioData: clipAudio, durationMs: 1_200, mime: "audio/mp4", nowMs: clock + 1)
        XCTAssertEqual(controller.activeCall?.instantClips.count, 1)

        for i in 0..<26 {
            controller.receiveInstantClip(
                id: UUID().uuidString.lowercased(),
                audioData: clipAudio,
                durationMs: 1_000 + i * 10,
                mime: "audio/mp4",
                nowMs: clock + Int64(10 + i)
            )
        }
        XCTAssertEqual(controller.activeCall?.instantClips.count, 24)
        controller.toggleClipPlaybackRate()
        XCTAssertEqual(controller.activeCall?.clipPlaybackRate, 0.75)
        let playsBefore = router.playedClips
        if let firstClip = controller.activeCall?.instantClips.first {
            controller.playInstantClip(firstClip)
            XCTAssertEqual(router.playedClips, playsBefore + 1)
        }

        // CallKit onEndCall while active ends with ZERO double-end bounce!
        callKit.onEndCall?(call2)
        XCTAssertNil(controller.activeCall)
        XCTAssertTrue(callKit.requestedEnds.isEmpty)
        XCTAssertTrue(callKit.reportedEnds.isEmpty)

        // 2C. Incoming .busy and .failed engine teardown
        try await controller.startOutgoingCall(peer: env.peer)
        let call3 = try XCTUnwrap(controller.activeCall?.callID)
        controller.handleIncomingSignal(
            .makeBusy(callID: call3, sentAtMs: clock + 100), from: env.peer, nowMs: clock + 100)
        XCTAssertNil(controller.activeCall)
        XCTAssertEqual(callKit.reportedEnds.last?.0, call3)
        XCTAssertEqual(callKit.reportedEnds.last?.1, .busy)

        try await controller.startOutgoingCall(peer: env.peer)
        let call4 = try XCTUnwrap(controller.activeCall?.callID)
        engine.onConnectionStateChanged?(.failed)
        XCTAssertNil(controller.activeCall)
        XCTAssertEqual(callKit.reportedEnds.last?.0, call4)
        XCTAssertEqual(callKit.reportedEnds.last?.1, .failed)

        // 2D. Incoming .hangup(.completed) tears down active call cleanly
        try await controller.startOutgoingCall(peer: env.peer)
        let call5 = try XCTUnwrap(controller.activeCall?.callID)
        controller.handleIncomingSignal(
            .makeHangup(callID: call5, reason: .completed, sentAtMs: clock + 200), from: env.peer, nowMs: clock + 200)
        XCTAssertNil(controller.activeCall)
        XCTAssertEqual(callKit.reportedEnds.last?.0, call5)
        XCTAssertEqual(callKit.reportedEnds.last?.1, .completed)
    }

    // MARK: - 3. Real CallPcmGuardState & CallAudioRouter

    func testCallPcmGuardStateAndCallAudioRouterPaths() {
        var guardState = CallPcmGuardState()
        // Empty samples: no state change
        let empty = guardState.ingest(samples: [], nowMs: 1_000)
        XCTAssertFalse(empty.localVad)
        XCTAssertFalse(empty.zeroPcmFault)

        // All-zero buffer flags zeroPcmFault and tracks streak duration
        let zeros = [Int16](repeating: 0, count: 480)
        let z1 = guardState.ingest(samples: zeros, nowMs: 1_000)
        XCTAssertFalse(z1.localVad)
        XCTAssertTrue(z1.zeroPcmFault)
        XCTAssertEqual(guardState.zeroDurationMs(at: 1_850), 850)

        // Quiet room floor below -42 dBFS clears zeroPcmFault without tripping VAD
        let quiet = [Int16](repeating: 20, count: 480)
        let q1 = guardState.ingest(samples: quiet, nowMs: 2_000)
        XCTAssertFalse(q1.zeroPcmFault)
        XCTAssertFalse(q1.localVad)
        XCTAssertEqual(guardState.zeroDurationMs(at: 2_500), 0)

        // Active speech sine wave (~-12 dBFS) trips localVad == true, zeroPcmFault == false
        let speech: [Int16] = (0..<480).map { i in
            Int16(sin(Double(i) * 2.0 * .pi * 440.0 / 48_000.0) * 8_000.0)
        }
        let s1 = guardState.ingest(samples: speech, nowMs: 3_000)
        XCTAssertTrue(s1.localVad)
        XCTAssertFalse(s1.zeroPcmFault)

        guardState.reset()
        XCTAssertFalse(guardState.localVad)
        XCTAssertFalse(guardState.zeroPcmFault)

        // Real CallAudioRouter routes, PCM guard, earcons, playback fallback, and teardown
        XCTAssertTrue(CallAudioRoute.bluetooth(name: "AirPods").isBluetooth)
        XCTAssertFalse(CallAudioRoute.speaker.isBluetooth)
        XCTAssertEqual(CallAudioRoute.bluetooth(name: "").displayName, String(localized: "Bluetooth"))
        XCTAssertEqual(CallAudioRoute.wiredHeadset(name: "").displayName, String(localized: "Headphones"))
        XCTAssertEqual(CallAudioRoute.earpiece.symbolName, "iphone")
        XCTAssertEqual(CallAudioRoute.speaker.symbolName, "speaker.wave.3.fill")
        XCTAssertEqual(CallAudioRoute.bluetooth(name: "Pods").symbolName, "airpodspro")
        XCTAssertEqual(CallAudioRoute.wiredHeadset(name: "Wire").symbolName, "headphones")

        let router = CallAudioRouter()
        router.prepareForCall()
        router.ingestCapturedPcmForGuard(samples: zeros, nowMs: 1_000)
        XCTAssertTrue(router.zeroPcmFault)
        router.ingestCapturedPcmForGuard(samples: speech, nowMs: 1_500)
        XCTAssertTrue(router.localVad)
        XCTAssertFalse(router.zeroPcmFault)
        router.ingestMediaSourceTelemetry(
            audioLevel: 0.0, energyDelta: 0.0, durationDelta: 0.5, isMuted: true, nowMs: 2_000)
        XCTAssertFalse(router.localVad)
        XCTAssertFalse(router.zeroPcmFault)
        router.setSpeakerEnabled(true)
        router.setSpeakerEnabled(false)
        router.switchToPhoneMic()
        router.playEarcon(.none)
        router.playEarcon(.linkPaused)
        router.playEarcon(.backOnline)
        router.playEarcon(.micFault)
        var finishedInvalidClip = false
        router.playInstantClip(data: Data([0x00, 0x01]), rate: 0.75) {
            finishedInvalidClip = true
        }
        XCTAssertTrue(finishedInvalidClip)
        router.teardown()
        XCTAssertFalse(router.isSpeakerEnabled)
    }

    // MARK: - 4. REAL Dual-Engine In-Process Loopback `WebRtcVoiceEngine` on iOS Simulator!

    func testRealDualWebRtcVoiceEngineLoopbackPreRingInvariantAndDataChannels() async throws {
        let caller = WebRtcVoiceEngine()
        let callee = WebRtcVoiceEngine()
        defer {
            caller.close()
            callee.close()
        }

        var callerConnected = false
        var calleeConnected = false
        var receivedHealth: VipiHealthPacket?
        var receivedClip: InstantClipWirePacket?
        var pendingCallerCandidates: [IceCandidatePayload] = []
        var pendingCalleeCandidates: [IceCandidatePayload] = []
        var calleeOfferSet = false
        var callerAnswerSet = false

        caller.onConnectionStateChanged = { state in
            if state == .connected { callerConnected = true }
        }
        callee.onConnectionStateChanged = { state in
            if state == .connected { calleeConnected = true }
        }
        callee.onRemoteHealthPacket = { packet in
            receivedHealth = packet
        }
        callee.onRemoteInstantClip = { clip in
            receivedClip = clip
        }
        caller.onLocalIceCandidate = { candidate in
            if calleeOfferSet {
                Task { @MainActor in await callee.addRemoteIceCandidate(candidate) }
            } else {
                pendingCallerCandidates.append(candidate)
            }
        }
        callee.onLocalIceCandidate = { candidate in
            if callerAnswerSet {
                Task { @MainActor in await caller.addRemoteIceCandidate(candidate) }
            } else {
                pendingCalleeCandidates.append(candidate)
            }
        }

        // 1. Caller creates real libwebrtc Opus SDP offer with FEC + ptime=20 + RFC 4572 DTLS fingerprint.
        let offerSdp = try await caller.startOutgoingOffer(iceServers: [], forceRelay: false)
        XCTAssertTrue(offerSdp.contains("useinbandfec=1"))
        XCTAssertTrue(offerSdp.contains("a=ptime:20"))
        XCTAssertNotNil(SdpAudioPolicy.extractDtlsFingerprint(from: offerSdp))
        XCTAssertNotNil(caller.currentLocalSdpFingerprint)

        // 2. Callee prepares incoming offer (Pre-Ring ICE Warm-Up):
        //    mic & remote playout MUST remain strictly FALSE while ICE warms up!
        try await callee.prepareIncomingOffer(sdp: offerSdp, iceServers: [], forceRelay: false)
        calleeOfferSet = true
        XCTAssertTrue(callee.isPreRingWarm)
        XCTAssertFalse(callee.isLocalAudioEnabled, "Pre-Ring invariant violated: mic enabled before Answer!")
        XCTAssertFalse(callee.isRemotePlayoutEnabled, "Pre-Ring invariant violated: playout enabled before Answer!")
        XCTAssertEqual(callee.currentRemoteSdpFingerprint, caller.currentLocalSdpFingerprint)

        for c in pendingCallerCandidates {
            await callee.addRemoteIceCandidate(c)
        }
        pendingCallerCandidates.removeAll()

        // 3. Callee answers -> mic & remote playout immediately enable!
        let answerSdp = try await callee.acceptIncomingAndCreateAnswer()
        XCTAssertFalse(callee.isPreRingWarm)
        XCTAssertTrue(callee.isLocalAudioEnabled)
        XCTAssertTrue(callee.isRemotePlayoutEnabled)
        XCTAssertNotNil(SdpAudioPolicy.extractDtlsFingerprint(from: answerSdp))

        // 4. Caller applies real remote Answer SDP + queued ICE candidates.
        try await caller.applyRemoteAnswer(sdp: answerSdp)
        callerAnswerSet = true
        XCTAssertEqual(caller.currentRemoteSdpFingerprint, callee.currentLocalSdpFingerprint)
        for c in pendingCalleeCandidates {
            await caller.addRemoteIceCandidate(c)
        }
        pendingCalleeCandidates.removeAll()

        // 5. Wait for REAL loopback DTLS-SRTP + SCTP DataChannels (`vipi-health` & `vipi-clips`) to open!
        let deadline = ContinuousClock.now.advanced(by: .seconds(12))
        while !(callerConnected && calleeConnected && caller.isHealthChannelOpen && caller.isClipsChannelOpen)
            && ContinuousClock.now < deadline
        {
            try await Task.sleep(for: .milliseconds(50))
        }
        XCTAssertTrue(callerConnected, "Caller WebRTC loopback failed to connect")
        XCTAssertTrue(calleeConnected, "Callee WebRTC loopback failed to connect")
        XCTAssertTrue(caller.isHealthChannelOpen, "vipi-health DataChannel failed to open")
        XCTAssertTrue(caller.isClipsChannelOpen, "vipi-clips DataChannel failed to open")

        // 6. Send & receive REAL 24-byte VipiHealthPacket over `vipi-health` DataChannel!
        let sentHealth = VipiHealthPacket(
            flags: [.localVad, .btRoute],
            seq: 77,
            echoSeq: 76,
            rxAudioPkts500ms: 25,
            rxLossPermille: 20,
            concealedMs500ms: 0,
            rttMs: 14,
            sentMonoMs: 123_456
        )
        caller.sendHealthPacket(sentHealth)

        // 7. Send & receive REAL InstantClipWirePacket over `vipi-clips` DataChannel!
        let sentClip = InstantClipWirePacket(
            clipID: UUID().uuidString.lowercased(),
            durationMs: 1_500,
            mime: "audio/mp4",
            audioBase64: Data([0xDE, 0xAD, 0xBE, 0xEF]).base64EncodedString()
        )
        XCTAssertTrue(caller.sendInstantClip(sentClip))

        let dcDeadline = ContinuousClock.now.advanced(by: .seconds(5))
        while (receivedHealth == nil || receivedClip == nil) && ContinuousClock.now < dcDeadline {
            try await Task.sleep(for: .milliseconds(30))
        }
        XCTAssertEqual(receivedHealth, sentHealth)
        XCTAssertEqual(receivedClip, sentClip)

        // 8. Dynamic RED policy + mute/unmute + simultaneous ICE restart SDP glare rollback recovery.
        caller.setDynamicRedPolicy(enableRed: true, spottyTier1: false)
        caller.setLocalAudioEnabled(false)
        XCTAssertFalse(caller.isLocalAudioEnabled)
        caller.setLocalAudioEnabled(true)
        XCTAssertTrue(caller.isLocalAudioEnabled)
        let restartSdp = try await caller.triggerIceRestart(packetLossPercent: 6.0, spottyTier1: false)
        XCTAssertTrue(restartSdp.contains("a=rtpmap:63 red/48000/2"))
        XCTAssertTrue(restartSdp.contains("maxaveragebitrate=48000"))
        // Induce real SDP glare on callee (have-local-offer) and verify rollback + answer recovery!
        _ = try await callee.triggerIceRestart(packetLossPercent: 0.0, spottyTier1: false)
        let restartAnswer = try await callee.applyRemoteOfferAndCreateAnswer(sdp: restartSdp)
        try await caller.applyRemoteAnswer(sdp: restartAnswer)

        // 9. Clean teardown.
        caller.close()
        callee.close()
        XCTAssertFalse(caller.isLocalAudioEnabled)
        XCTAssertFalse(callee.isLocalAudioEnabled)
    }

    func testHealthTickDoesNotTriggerProactiveIceRestartBeforeFirstConnect() async throws {
        let env = try makeChatSession()
        defer {
            try? env.session.close()
            try? env.vault.close()
            try? FileManager.default.removeItem(at: env.root)
            KeychainStore.delete(account: "messages-" + env.account.uuidString.lowercased())
        }
        var clock: Int64 = 1_765_670_400_000
        let engine = SpyVoiceEngine()
        let callKit = SpyCallKit()
        let router = SpyAudioRouter()
        let controller = VoiceCallController(
            chat: env.session,
            engine: engine,
            callKit: callKit,
            audioRouter: router,
            clockMs: { clock },
            autoSync: false
        )
        defer { controller.close() }
        let callID = UUID()
        let offerSdp =
            "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=fingerprint:sha-256 \(Self.validSha256B)\r\na=rtpmap:111 opus/48000/2\r\n"
        controller.handleIncomingSignal(
            CallSignalPayload.makeOffer(callID: callID, sdp: offerSdp, sentAtMs: clock),
            from: env.peer,
            nowMs: clock
        )
        let incomingReady = try await waitUntil { controller.activeCall?.state == .incomingRinging }
        XCTAssertTrue(incomingReady)
        // User answers 8 seconds later -> still `.connecting`, not yet `.connected`.
        clock += 8_000
        await controller.answerIncomingCallAsync()
        XCTAssertEqual(controller.activeCall?.state, .connecting)
        // Health ticks during `.connecting` must NOT fire premature ICE restart before initial connect.
        controller.processHealthTick(
            stats: VoiceEngineStatsSnapshot(
                rxAudioPkts500ms: 0, rxLossPermille: 0, concealedMs500ms: 0, rttMs: 0, receivedMediaNow: false
            ),
            nowMs: clock + 500
        )
        let prematureRestart = try await waitUntil(timeoutMs: 50) { engine.iceRestartCount > 0 }
        XCTAssertFalse(prematureRestart)
        XCTAssertEqual(engine.iceRestartCount, 0)
    }

    func testWebRtcVoiceEnginePreservesCallKitActivationAcrossOfferPreparation() async throws {
        let engine = WebRtcVoiceEngine()
        defer { engine.close() }

        // Real hardware race: CallKit activates AVAudioSession while TURN credentials are in flight.
        engine.audioSessionDidActivate(AVAudioSession.sharedInstance())
        XCTAssertTrue(engine.isCallKitAudioSessionActivated)

        let offer = try await engine.startOutgoingOffer(
            iceServers: [], forceRelay: false, initialMuted: true
        )
        XCTAssertFalse(offer.isEmpty)
        XCTAssertTrue(
            engine.isCallKitAudioSessionActivated,
            "startOutgoingOffer must preserve CallKit AVAudioSession activation acquired during TURN fetch"
        )
        XCTAssertFalse(engine.isLocalAudioEnabled)
        XCTAssertFalse(engine.isNativeLocalAudioTrackEnabled)

        engine.setLocalAudioEnabled(true)
        XCTAssertTrue(engine.isNativeLocalAudioTrackEnabled)

        engine.close()
        XCTAssertFalse(engine.isCallKitAudioSessionActivated)
        let closedStats = await engine.collectCallStats()
        XCTAssertEqual(closedStats, .empty)
    }
}
