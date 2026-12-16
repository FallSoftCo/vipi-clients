import AVFoundation
import CryptoKit
import Darwin
import Foundation
import Network
import UIKit
import VipiCore
import XCTest
@testable import Vipi

/// Live two-phone cross-platform end-to-end suite executed simultaneously on physical iPhone SE
/// and physical Pixel 6 through real PostgreSQL 16 `vipi-backend`.
///
/// Uses an in-test `NWListener` TCP loopback proxy (`127.0.0.1:<localPort>` -> LAN relay) so
/// production `ServiceClient`, `CiphertextTransport`, and `Info.plist` ATS remain 100% untouched.
/// Skips hermetically unless `Documents/cross-platform-e2e-config.json` or
/// `VIPI_E2E_CONFIG_B64` is staged by `qa/e2e/run-cross-platform-e2e.py`.
@MainActor final class CrossPlatformLiveE2ETests: XCTestCase {
    struct AccountFixture: Decodable, ChatAccessTokenSource {
        let subject: String
        let username: String
        let display_name: String
        let access_token: String

        func accessToken(for userID: String, rejected: String?) async throws -> String {
            guard userID == subject, rejected == nil else {
                throw AuthenticationManager.SessionFailure.signInRequired
            }
            return access_token
        }
    }

    struct SharedIDs: Decodable {
        let split_id: String
        let trip_id: String
        let checklist_id: String
        let call_me_id: String
        let group_checklist_id: String
        let call_id: String
        let clip_id_a: String
        let clip_id_b: String
    }

    struct PronunciationConfig: Decodable {
        let cdn_port: UInt16
        let cdn_lan_host: String
        let cdn_fallback_hosts: [String]?
        let language: String
        let phrase: String
        let core_words: [String]
        let long_tail_word: String
        let absent_probe_word: String
        let bucket_count: Int
        let long_tail_bucket_hex: String
        let core_pack_sha256: String
        let bloom_sha256: String
        let bloom_bit_count: Int
        let bucket_sha256: String
    }

    struct Config: Decodable {
        let run_id: String
        let relay_lan_host: String
        let relay_lan_port: UInt16
        let relay_fallback_hosts: [String]?
        let trust_root_public_key: String
        let android: AccountFixture
        let ios: AccountFixture
        let ids: SharedIDs
        let pronunciation: PronunciationConfig
    }

    // MARK: - In-Test Loopback TCP Proxy (Zero Production ATS Edits)

    final class LoopbackRelayProxy: @unchecked Sendable {
        private let targetHost: NWEndpoint.Host
        private let targetPort: NWEndpoint.Port
        private let queue = DispatchQueue(label: "co.fallsoft.vipi.e2e.loopback-proxy")
        private var listener: NWListener?
        private var activePairs: [UUID: (NWConnection, NWConnection)] = [:]
        private var startContinuation: CheckedContinuation<UInt16, Error>?

        init(remoteHost: String, remotePort: UInt16) throws {
            self.targetHost = NWEndpoint.Host(remoteHost)
            guard let port = NWEndpoint.Port(rawValue: remotePort) else {
                throw ServiceFailure(status: 0, code: "invalid_relay_port")
            }
            self.targetPort = port
        }

        func start() async throws -> UInt16 {
            let params = NWParameters.tcp
            params.allowLocalEndpointReuse = true
            params.requiredLocalEndpoint = .hostPort(host: .ipv4(.loopback), port: .any)
            let created = try NWListener(using: params)
            self.listener = created

            return try await withCheckedThrowingContinuation { continuation in
                self.queue.async { [weak self] in
                    guard let self else {
                        continuation.resume(throwing: CancellationError())
                        return
                    }
                    self.startContinuation = continuation
                    created.stateUpdateHandler = { [weak self] state in
                        guard let self, let pending = self.startContinuation else { return }
                        switch state {
                        case .ready:
                            if let boundPort = created.port?.rawValue, boundPort > 0 {
                                self.startContinuation = nil
                                pending.resume(returning: boundPort)
                            }
                        case .failed(let error):
                            self.startContinuation = nil
                            pending.resume(throwing: error)
                        case .cancelled:
                            self.startContinuation = nil
                            pending.resume(throwing: CancellationError())
                        default:
                            break
                        }
                    }
                    created.newConnectionHandler = { [weak self] inbound in
                        self?.accept(inbound)
                    }
                    created.start(queue: self.queue)
                }
            }
        }

        func stop() {
            queue.sync {
                listener?.cancel()
                listener = nil
                for (_, pair) in activePairs {
                    pair.0.cancel()
                    pair.1.cancel()
                }
                activePairs.removeAll()
            }
        }

        private func accept(_ inbound: NWConnection) {
            let id = UUID()
            let outbound = NWConnection(host: targetHost, port: targetPort, using: .tcp)
            activePairs[id] = (inbound, outbound)

            let cleanup: @Sendable () -> Void = { [weak self] in
                guard let self else { return }
                self.queue.async {
                    guard let pair = self.activePairs.removeValue(forKey: id) else { return }
                    pair.0.cancel()
                    pair.1.cancel()
                }
            }

            inbound.stateUpdateHandler = { state in
                if case .failed(let err) = state {
                    print("[VipiCrossPlatformE2E-iOS][Proxy] inbound failed: \(err)")
                    cleanup()
                }
                if case .cancelled = state { cleanup() }
            }
            outbound.stateUpdateHandler = { [weak self] state in
                guard let self else { return }
                switch state {
                case .ready:
                    self.pump(from: inbound, to: outbound, cleanup: cleanup)
                    self.pump(from: outbound, to: inbound, cleanup: cleanup)
                case .failed(let err):
                    print(
                        "[VipiCrossPlatformE2E-iOS][Proxy] outbound(\(self.targetHost):\(self.targetPort)) failed: \(err)"
                    )
                    cleanup()
                case .cancelled:
                    cleanup()
                default:
                    break
                }
            }

            inbound.start(queue: queue)
            outbound.start(queue: queue)
        }

        private func pump(
            from source: NWConnection, to destination: NWConnection, cleanup: @escaping @Sendable () -> Void
        ) {
            source.receive(minimumIncompleteLength: 1, maximumLength: 65_536) {
                [weak self] data, _, isComplete, error in
                guard let self else { return }
                if let data, !data.isEmpty {
                    destination.send(
                        content: data,
                        contentContext: isComplete ? .finalMessage : .defaultMessage,
                        isComplete: isComplete,
                        completion: .contentProcessed { sendError in
                            if sendError != nil || isComplete {
                                cleanup()
                            } else {
                                self.pump(from: source, to: destination, cleanup: cleanup)
                            }
                        }
                    )
                } else if isComplete || error != nil {
                    cleanup()
                } else {
                    self.pump(from: source, to: destination, cleanup: cleanup)
                }
            }
        }
    }

    // MARK: - Headless CallKit / AudioRouter + Real WebRtcVoiceEngine Observer

    private final class HeadlessCallKit: CallKitManaging {
        var onStartOutgoing: ((UUID) -> Void)?
        var onAnswerCall: ((UUID) -> Void)?
        var onEndCall: ((UUID) -> Void)?
        var onSetMuted: ((UUID, Bool) -> Void)?
        var onProviderDidReset: (() -> Void)?
        var onAudioSessionActivated: ((AVAudioSession) -> Void)?
        var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?

        var reportedIncoming: [UUID] = []
        var reportedEnds: [(UUID, CallHangupReason)] = []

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
        func reportOutgoingCallConnecting(callUUID: UUID) { _ = callUUID }
        func reportOutgoingCallConnected(callUUID: UUID) { _ = callUUID }
        func requestEndCall(callUUID: UUID) { _ = callUUID }
        func requestSetMuted(callUUID: UUID, muted: Bool) { _ = (callUUID, muted) }
        func reportCallEnded(callUUID: UUID, reason: CallHangupReason) {
            reportedEnds.append((callUUID, reason))
        }
    }

    private final class HeadlessAudioRouter: CallAudioRouting {
        var currentRoute: CallAudioRoute = .earpiece
        var isSpeakerEnabled = false
        var localVad = false
        var zeroPcmFault = false
        var isNetworkTransitioning = false
        var onRouteChanged: ((CallAudioRoute) -> Void)?
        var onNetworkPathTransition: ((Bool, String) -> Void)?

        func requestRecordPermission() async -> Bool { true }
        func prepareForCall() {}
        func audioSessionActivatedByCallKit(_ session: AVAudioSession) { _ = session }
        func audioSessionDeactivatedByCallKit(_ session: AVAudioSession) { _ = session }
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
            onFinish()
        }
        func stopInstantClipPlayback() {}
        func teardown() {}
    }

    /// Thin forwarding wrapper around the REAL `WebRtcVoiceEngine` so we assert exact pre-ring
    /// invariants, ICE candidates, renegotiations, 24-byte `vipi-health` packets, and `vipi-clips`
    /// DataChannel traffic without modifying production code.
    @MainActor private final class ObservingRealWebRtcEngine: VoiceCallMediaEngine {
        let real: WebRtcVoiceEngine

        var preRingPrepared = false
        var preRingLocalAudioWasDisabled = false
        var preRingRemotePlayoutWasDisabled = false
        var addedRemoteIceCount = 0
        var generatedLocalIceCount = 0
        var renegotiatedAnswerCount = 0
        var closeCount = 0
        var receivedHealthPackets: [VipiHealthPacket] = []
        var receivedClips: [InstantClipWirePacket] = []
        var connectedObserved = false

        init(real: WebRtcVoiceEngine = WebRtcVoiceEngine()) {
            self.real = real
        }

        var isLocalAudioEnabled: Bool { real.isLocalAudioEnabled }
        var isRemotePlayoutEnabled: Bool { real.isRemotePlayoutEnabled }
        var isPreRingWarm: Bool { real.isPreRingWarm }
        var isHealthChannelOpen: Bool { real.isHealthChannelOpen }
        var isClipsChannelOpen: Bool { real.isClipsChannelOpen }
        var currentLocalSdpFingerprint: String? { real.currentLocalSdpFingerprint }
        var currentRemoteSdpFingerprint: String? { real.currentRemoteSdpFingerprint }
        var hasLocalOfferPending: Bool { real.hasLocalOfferPending }
        var signalingStateAllowsRemoteAnswer: Bool { real.signalingStateAllowsRemoteAnswer }

        var onLocalIceCandidate: ((IceCandidatePayload) -> Void)? {
            didSet {
                let handler = onLocalIceCandidate
                real.onLocalIceCandidate = { [weak self] cand in
                    self?.generatedLocalIceCount += 1
                    handler?(cand)
                }
            }
        }
        var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)? {
            didSet {
                let handler = onConnectionStateChanged
                real.onConnectionStateChanged = { [weak self] state in
                    if state == .connected { self?.connectedObserved = true }
                    handler?(state)
                }
            }
        }
        var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)? {
            didSet {
                let handler = onRemoteHealthPacket
                real.onRemoteHealthPacket = { [weak self] pkt in
                    self?.receivedHealthPackets.append(pkt)
                    handler?(pkt)
                }
            }
        }
        var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)? {
            didSet { real.onLocalStatsSample = onLocalStatsSample }
        }
        var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)? {
            didSet {
                let handler = onRemoteInstantClip
                real.onRemoteInstantClip = { [weak self] clip in
                    self?.receivedClips.append(clip)
                    handler?(clip)
                }
            }
        }

        func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
            try await real.startOutgoingOffer(iceServers: iceServers, forceRelay: forceRelay)
        }

        func startOutgoingOffer(
            iceServers: [TurnIceServer], forceRelay: Bool, initialMuted: Bool
        ) async throws -> String {
            try await real.startOutgoingOffer(
                iceServers: iceServers, forceRelay: forceRelay, initialMuted: initialMuted)
        }

        func updateIceServers(_ iceServers: [TurnIceServer], forceRelay: Bool) {
            real.updateIceServers(iceServers, forceRelay: forceRelay)
        }

        func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws {
            try await real.prepareIncomingOffer(sdp: sdp, iceServers: iceServers, forceRelay: forceRelay)
            preRingPrepared = true
            preRingLocalAudioWasDisabled = !real.isLocalAudioEnabled
            preRingRemotePlayoutWasDisabled = !real.isRemotePlayoutEnabled
        }

        func acceptIncomingAndCreateAnswer() async throws -> String {
            try await real.acceptIncomingAndCreateAnswer()
        }

        func applyRemoteAnswer(sdp: String) async throws {
            try await real.applyRemoteAnswer(sdp: sdp)
        }

        func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String {
            do {
                let answer = try await real.applyRemoteOfferAndCreateAnswer(sdp: sdp)
                renegotiatedAnswerCount += 1
                return answer
            } catch {
                print("[VipiCrossPlatformE2E-iOS] applyRemoteOfferAndCreateAnswer ERROR: \(error)")
                throw error
            }
        }

        func applyRemoteOfferAndCreateAnswer(sdp: String, polite: Bool) async throws -> String? {
            do {
                let answer = try await real.applyRemoteOfferAndCreateAnswer(sdp: sdp, polite: polite)
                if answer != nil { renegotiatedAnswerCount += 1 }
                return answer
            } catch {
                print("[VipiCrossPlatformE2E-iOS] applyRemoteOfferAndCreateAnswer(polite:) ERROR: \(error)")
                throw error
            }
        }

        func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String {
            try await real.triggerIceRestart(packetLossPercent: packetLossPercent, spottyTier1: spottyTier1)
        }

        func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async {
            addedRemoteIceCount += 1
            await real.addRemoteIceCandidate(candidate)
        }

        func setLocalAudioEnabled(_ enabled: Bool) { real.setLocalAudioEnabled(enabled) }
        func setRemotePlayoutEnabled(_ enabled: Bool) { real.setRemotePlayoutEnabled(enabled) }
        func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) {
            real.setDynamicRedPolicy(enableRed: enableRed, spottyTier1: spottyTier1)
        }
        func sendHealthPacket(_ packet: VipiHealthPacket) { real.sendHealthPacket(packet) }
        @discardableResult func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool {
            real.sendInstantClip(packet)
        }
        func audioSessionDidActivate(_ session: AVAudioSession) { real.audioSessionDidActivate(session) }
        func audioSessionDidDeactivate(_ session: AVAudioSession) { real.audioSessionDidDeactivate(session) }
        func close() {
            closeCount += 1
            real.close()
        }
    }

    // MARK: - Live Two-Phone Entry Point

    func testLiveTwoPhoneAllFiveScenariosWithPhysicalPixel6Peer() async throws {
        continueAfterFailure = false
        guard let config = try loadConfig() else {
            throw XCTSkip("Stage Documents/cross-platform-e2e-config.json or VIPI_E2E_CONFIG_B64 to run live E2E")
        }

        log("Local iPhone SE interfaces: \(describeLocalInterfaces())")
        let candidateHosts = [config.relay_lan_host] + (config.relay_fallback_hosts ?? [])
        let resolvedHost = try await resolveReachableRelayHost(
            candidates: candidateHosts, port: config.relay_lan_port)
        let proxy = try LoopbackRelayProxy(
            remoteHost: resolvedHost, remotePort: config.relay_lan_port)
        let localPort = try await proxy.start()
        defer { proxy.stop() }
        let localEndpoint = try XCTUnwrap(URL(string: "http://127.0.0.1:\(localPort)"))
        log(
            "Started in-test loopback TCP proxy http://127.0.0.1:\(localPort) -> \(resolvedHost):\(config.relay_lan_port)"
        )

        // Fast reachability probe through the loopback proxy (12s timeout).
        var probeReq = URLRequest(url: localEndpoint.appendingPathComponent("health/ready"))
        probeReq.timeoutInterval = 12
        let (healthData, healthResp) = try await URLSession.shared.data(for: probeReq)
        XCTAssertEqual(
            (healthResp as? HTTPURLResponse)?.statusCode, 200,
            "iPhone SE could not reach PG16 relay via \(resolvedHost):\(config.relay_lan_port): \(String(decoding: healthData, as: UTF8.self))"
        )

        #if DEBUG
        VipiTrustRoot.testExtraPublicKeyBase64 = config.trust_root_public_key
        defer { VipiTrustRoot.testExtraPublicKeyBase64 = nil }
        #endif

        var proof: [String: Any] = [
            "platform": "ios",
            "run_id": config.run_id,
            "loopback_proxy_port": Int(localPort)
        ]

        let api = try ServiceClient(
            authentication: config.ios, userID: config.ios.subject, endpoint: localEndpoint)
        let chat = try ChatSession(api: api, userID: config.ios.subject)
        var createdAccountID: UUID?
        defer {
            chat.voiceCalls?.close()
            chat.voiceCalls = nil
            try? chat.close()
            if let accountID = createdAccountID {
                cleanupSyntheticAccount(accountID)
            }
            try? FileManager.default.removeItem(at: configFileURL())
        }

        // Phase 0: Account, Device, LibSignal Keys, Sender Cert, Push Token & Peer Readiness
        log("Phase 0: Starting ChatSession and registering iPhone SE")
        await chat.start()
        if chat.needsProfile {
            await chat.createProfile(username: config.ios.username, name: config.ios.display_name)
        }
        let meProfile = try XCTUnwrap(chat.profile, chat.notice ?? "iPhone SE profile missing")
        let me = meProfile.id
        createdAccountID = me
        let core = try XCTUnwrap(chat.core)
        let device = core.device
        let vault = try XCTUnwrap(chat.vault)
        let groups = try XCTUnwrap(chat.groups)
        XCTAssertTrue(chat.ready && api.acceptsGroupEnvelopes, chat.notice ?? "iPhone SE not ready")

        try await waitForOwnCapabilities(api: api, me: me, device: device)
        let inv: ChatSession.Inventory = try await api.request("GET", "/v1/keys", device: device)
        XCTAssertGreaterThan(inv.revision, 0)
        XCTAssertGreaterThan(inv.remaining, 0)

        try await chat.registerPush(token: String(repeating: "ab", count: 32), environment: "sandbox")

        let pixelProfile = try await waitForPeerReady(
            chat: chat, api: api, device: device, peerUsername: config.android.username)
        let pixelID = pixelProfile.id
        log(
            "Phase 0 complete: me=\(me.uuidString.lowercased()) device=\(device.id.uuidString.lowercased()) pixelPeer=\(pixelID.uuidString.lowercased())"
        )
        proof["phase0"] = [
            "account_id": me.uuidString.lowercased(),
            "device_id": device.id.uuidString.lowercased(),
            "peer_id": pixelID.uuidString.lowercased(),
            "key_revision": Int(inv.revision),
            "remaining_one_time_keys": inv.remaining
        ]

        // Scenario 1: 1:1 LibSignal X3DH + Double Ratchet + Sealed Sender + Phase 6A QoL
        proof["scenario1"] = try await runScenario1(chat: chat, vault: vault, me: me, pixelID: pixelID)

        // Scenario 2: Cross-Platform Encrypted Media (Real Photo + Voice)
        proof["scenario2"] = try await runScenario2(chat: chat, me: me, pixelID: pixelID)

        // Scenario 3: Phase 6B VipiCollab CRDT + payment_request + call_me + Adversarial Tamper
        proof["scenario3"] = try await runScenario3(
            chat: chat, vault: vault, me: me, pixelID: pixelID, ids: config.ids)

        // Scenario 4: Live E2EE Group (loud + silent:true collab_obj PATCH)
        let scenario4Proof = try await runScenario4(
            chat: chat, groups: groups, vault: vault, me: me, pixelID: pixelID, ids: config.ids)
        proof["scenario4"] = scenario4Proof
        let scenario4GroupID = try XCTUnwrap(
            (scenario4Proof["group_id"] as? String).flatMap(UUID.init(uuidString:)))

        // Scenario 5: LIVE Cross-Platform E2EE WebRTC Voice Call (Pixel 6 <-> iPhone SE)
        proof["scenario5"] = try await runScenario5(
            chat: chat, api: api, vault: vault, device: device, me: me, pixelID: pixelID, ids: config.ids)

        // Scenario 6: Live Cross-Platform Universal Groups v2 (Sender Keys)
        proof["scenario6"] = try await runScenario6GroupsV2(
            chat: chat, groups: groups, me: me, pixelID: pixelID, scenario4GroupID: scenario4GroupID)

        // Scenario 7: Live Cross-Platform Native Human Pronunciation
        proof["scenario7"] = try await runScenario7Pronunciation(pron: config.pronunciation)

        let proofData = try JSONSerialization.data(withJSONObject: proof, options: [.sortedKeys])
        try proofData.write(to: receiptFileURL(), options: .atomic)
        let proofString = String(decoding: proofData, as: UTF8.self)
        print("VIPI_E2E_IOS_PROOF_JSON=\(proofString)")
    }

    // MARK: - Scenario 1

    private func runScenario1(
        chat: ChatSession, vault: MessageVault, me: UUID, pixelID: UUID
    ) async throws -> [String: Any] {
        log("Scenario 1: Waiting 1.5s for loud DM push capture, then receiving Pixel 6 DM #1")
        try await Task.sleep(for: .milliseconds(1_500))

        var msg1: ChatItem?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 400) {
            await chat.synchronize()
            msg1 = try chat.messages(pixelID).first {
                !$0.outgoing && $0.text.hasPrefix("E2E_S1_PIXEL_HELLO")
            }
            return msg1 != nil
        }
        let received1 = try XCTUnwrap(msg1)
        XCTAssertTrue(received1.text.contains("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"))

        let stored1: StoredChat = try XCTUnwrap(
            vault.transaction {
                try vault.get("incoming", received1.id.uuidString.lowercased()).map {
                    try JSONDecoder().decode(StoredChat.self, from: $0)
                }
            })
        XCTAssertEqual(stored1.envelope.type, 4, "Pixel 6 DM #1 must arrive as Sealed Sender (type=4)")

        // Verify PeerTimezoneStore, PeerLearningStore, and ChatMediaDrawerStore Music classification!
        let peerTZ = PeerTimezoneStore.activePeerHint(in: vault, peer: pixelID)
        XCTAssertEqual(peerTZ?.tz, "America/New_York", "PeerTimezoneStore must record America/New_York")

        let peerLC = PeerLearningStore.activePeerContext(in: vault, ref: .direct(pixelID), peer: pixelID)
        XCTAssertEqual(peerLC?.practice, "es", "PeerLearningStore must record practice=es")
        XCTAssertEqual(peerLC?.mode, .deep, "PeerLearningStore must record mode=deep")

        let musicPage = try ChatMediaDrawerStore.loadPage(vault, ref: .direct(pixelID), bucket: .music)
        let musicEntry = try XCTUnwrap(
            musicPage.entries.first {
                $0.bucket == .music && ($0.url?.contains("open.spotify.com/track/") == true)
            },
            "ChatMediaDrawerStore must classify Spotify track under .music"
        )
        log(
            "Scenario 1: Verified timezone=\(peerTZ?.tz ?? "nil"), learning=\(peerLC?.practice ?? "nil")/\(peerLC?.mode?.rawValue ?? "nil"), music=\(musicEntry.serviceLabel)"
        )

        // Accept message request so reactionSupport + Phase 6B direct trust succeed cleanly
        try chat.acceptMessageRequest(pixelID)
        XCTAssertTrue(chat.isTrustedLive(pixelID))
        try await waitUntil(timeoutSeconds: 20, pollIntervalMs: 300) {
            await chat.reactionSupport(pixelID)
        }

        // Send Sealed Sender quoted reply with silent: true (quiet send!) + 🎉 reaction
        let replyFeatures = ChatFeatures(
            reply: .init(
                message_id: received1.id,
                sender_id: pixelID,
                kind: "text",
                excerpt: ChatFeatures.excerpt(received1.text)
            )
        )
        let quietReplyID = try chat.send(
            "E2E_S1_IOS_QUIET_REPLY ¡Hola Pixel 6!",
            peer: pixelID,
            features: replyFeatures,
            silent: true
        )
        let reactionEventID = try await chat.sendReaction(
            peer: pixelID, target: received1.id, author: pixelID, emoji: "🎉")
        await chat.synchronize()

        let outgoingReply: StoredChat = try XCTUnwrap(
            vault.transaction {
                try vault.get("outgoing", quietReplyID.uuidString.lowercased()).map {
                    try JSONDecoder().decode(StoredChat.self, from: $0)
                }
            })
        XCTAssertEqual(outgoingReply.envelope.type, 4, "iPhone SE reply must use Sealed Sender (type=4)")
        XCTAssertEqual(outgoingReply.silent, true, "iPhone SE reply must carry silent=true")
        XCTAssertTrue(["accepted", "delivered", "read"].contains(outgoingReply.state))
        log("Scenario 1 PASSED: Verified Pixel 6 QoL + sent Sealed Sender quiet reply & 🎉 reaction")

        return [
            "received_msg1_id": received1.id.uuidString.lowercased(),
            "received_cipher_type": stored1.envelope.type,
            "peer_timezone": peerTZ?.tz ?? "",
            "peer_learning_practice": peerLC?.practice ?? "",
            "peer_learning_mode": peerLC?.mode?.rawValue ?? "",
            "drawer_music_service": musicEntry.serviceLabel,
            "quiet_reply_id": quietReplyID.uuidString.lowercased(),
            "quiet_reply_cipher_type": outgoingReply.envelope.type,
            "quiet_reply_silent": outgoingReply.silent == true,
            "reaction_event_id": reactionEventID.uuidString.lowercased(),
            "reaction_emoji": "🎉"
        ]
    }

    // MARK: - Scenario 2

    private func runScenario2(chat: ChatSession, me: UUID, pixelID: UUID) async throws -> [String: Any] {
        log("Scenario 2: Waiting for Pixel 6 encrypted PNG photo")
        var photoMsg: ChatItem?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 400) {
            await chat.synchronize()
            photoMsg = try chat.messages(pixelID).first {
                !$0.outgoing && $0.text.hasPrefix("E2E_S2_PHOTO:")
            }
            return photoMsg != nil
        }
        let receivedPhoto = try XCTUnwrap(photoMsg)
        let expectedPhotoSha = String(receivedPhoto.text.dropFirst("E2E_S2_PHOTO:".count))
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let photoManifest = try XCTUnwrap(receivedPhoto.attachments.first { $0.kind == .photo })
        let openedPhotoURL = try await chat.openMedia(photoManifest, peer: pixelID)
        defer { try? FileManager.default.removeItem(at: openedPhotoURL) }
        let openedPhotoData = try Data(contentsOf: openedPhotoURL)
        let actualPhotoSha = sha256Hex(openedPhotoData)
        XCTAssertEqual(
            actualPhotoSha, expectedPhotoSha,
            "Decrypted Pixel 6 photo SHA-256 must match byte-for-byte")
        let decodedImage = try XCTUnwrap(UIImage(data: openedPhotoData))
        XCTAssertEqual(Int(decodedImage.size.width * decodedImage.scale), 96)
        XCTAssertEqual(Int(decodedImage.size.height * decodedImage.scale), 64)

        // Generate a real 1.2s 16kHz PCM WAV voice payload on iPhone SE, encrypt & upload
        try await chat.confirmMediaCapability(pixelID)
        let wavData = makeSyntheticWavData(sampleRate: 16_000, durationSeconds: 1.2, frequencyHz: 660.0)
        let voiceSha = sha256Hex(wavData)
        let wavURL = FileManager.default.temporaryDirectory.appendingPathComponent("e2e-ios-voice-\(UUID()).wav")
        try wavData.write(to: wavURL)
        defer { try? FileManager.default.removeItem(at: wavURL) }

        let voiceManifest = try await AttachmentRepository(account: me).prepare(source: wavURL, kind: .voice)
        let voiceMsgID = try chat.sendAttachments(
            "E2E_S2_VOICE:\(voiceSha)", peer: pixelID, attachments: [voiceManifest])
        await chat.synchronize()
        let sentVoice = try XCTUnwrap(try chat.messages(pixelID).first { $0.id == voiceMsgID })
        XCTAssertTrue(["accepted", "delivered", "read"].contains(sentVoice.state))
        log("Scenario 2 PASSED: Photo verified (\(actualPhotoSha)), Voice sent (\(voiceSha))")

        return [
            "pixel_photo_msg_id": receivedPhoto.id.uuidString.lowercased(),
            "pixel_photo_sha256": actualPhotoSha,
            "pixel_photo_bytes": openedPhotoData.count,
            "ios_voice_msg_id": voiceMsgID.uuidString.lowercased(),
            "ios_voice_sha256": voiceSha,
            "ios_voice_bytes": wavData.count
        ]
    }

    // MARK: - Scenario 3

    private func runScenario3(
        chat: ChatSession, vault: MessageVault, me: UUID, pixelID: UUID, ids: SharedIDs
    ) async throws -> [String: Any] {
        log("Scenario 3: Waiting for Pixel 6 tab_split, trip, checklist, and call_me")
        var splitMsg: ChatItem?
        var tripMsg: ChatItem?
        var checklistMsg: ChatItem?
        var callMeMsg: ChatItem?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 400) {
            await chat.synchronize()
            let all = try chat.messages(pixelID)
            splitMsg = all.first { !$0.outgoing && $0.text.hasPrefix("E2E_S3_SPLIT:") }
            tripMsg = all.first { !$0.outgoing && $0.text.hasPrefix("E2E_S3_TRIP:") }
            checklistMsg = all.first { !$0.outgoing && $0.text.hasPrefix("E2E_S3_CHECKLIST:") }
            callMeMsg = all.first { !$0.outgoing && $0.text.hasPrefix("E2E_S3_CALLME:") }
            return splitMsg != nil && tripMsg != nil && checklistMsg != nil && callMeMsg != nil
        }

        let expectedSplitDigest = String(try XCTUnwrap(splitMsg).text.dropFirst("E2E_S3_SPLIT:".count))
        let expectedTripDigest = String(try XCTUnwrap(tripMsg).text.dropFirst("E2E_S3_TRIP:".count))
        let expectedChecklistDigest = String(try XCTUnwrap(checklistMsg).text.dropFirst("E2E_S3_CHECKLIST:".count))

        // Verify piggybacked PeerPaymentProfile + payment_request + initial CRDT digests + call_me
        let peerPayment = PeerPaymentProfileStore.activePeerProfile(in: vault, peer: pixelID)
        XCTAssertNotNil(peerPayment, "Pixel 6 payment_profile must be persisted via E2EE piggyback")
        XCTAssertTrue(
            peerPayment?.rails.contains { $0.kind == .venmo && $0.handle == "pixel-vipi" } == true,
            "Expected Pixel 6 Venmo rail")

        let storedSplitChat: StoredChat = try XCTUnwrap(
            vault.transaction {
                try vault.get("incoming", try XCTUnwrap(splitMsg).id.uuidString.lowercased()).map {
                    try JSONDecoder().decode(StoredChat.self, from: $0)
                }
            })
        let paymentReq = try XCTUnwrap(storedSplitChat.paymentRequest, "Incoming payment_request missing")
        XCTAssertEqual(paymentReq.splitID, ids.split_id)
        XCTAssertEqual(paymentReq.amountMinor, 2_400)
        XCTAssertEqual(paymentReq.creditorID, pixelID.uuidString.lowercased())
        XCTAssertFalse(paymentReq.creditorRails.isEmpty)

        let ref = ConversationRef.direct(pixelID)
        let initSplit = try XCTUnwrap(VipiCollabStore.load(vault, ref: ref, objectID: ids.split_id))
        let initTrip = try XCTUnwrap(VipiCollabStore.load(vault, ref: ref, objectID: ids.trip_id))
        let initChecklist = try XCTUnwrap(VipiCollabStore.load(vault, ref: ref, objectID: ids.checklist_id))
        XCTAssertEqual(initSplit.digest, expectedSplitDigest, "Initial tab_split digest mismatch")
        XCTAssertEqual(initTrip.digest, expectedTripDigest, "Initial trip digest mismatch")
        XCTAssertEqual(initChecklist.digest, expectedChecklistDigest, "Initial checklist digest mismatch")

        let activePing = CallMeStore.activePing(in: vault, peer: pixelID)
        XCTAssertEqual(activePing?.payload.id, ids.call_me_id)
        XCTAssertEqual(activePing?.payload.urgency, .soon)
        log("Scenario 3: Initial digests matched! Sending legitimate PATCHes + adversarial tab_split tamper PATCH")

        let now = Int64(Date().timeIntervalSince1970 * 1_000)

        // 1. Legitimate Trip PATCH: add stop-2
        let tripPatch = TripCollabCodec.makeUpsertStopPatch(
            tripID: ids.trip_id,
            stop: TripStopInput(
                id: "stop-2", day: 2, category: .activity, title: "Fushimi Inari", time: "09:30"),
            existingRank: nil,
            existingItems: initTrip.items,
            actorID: me,
            lastHlc: initTrip.hlc,
            nowMs: now + 100
        )
        try chat.send("Added Fushimi Inari", peer: pixelID, silent: true, collabObj: tripPatch)

        // 2. Legitimate Checklist PATCH: claim item-1
        let checklistPatch = ChecklistCollabCodec.makeToggleClaimPatch(
            checklistID: ids.checklist_id,
            itemID: "item-1",
            claimed: true,
            actorID: me,
            lastHlc: initChecklist.hlc,
            nowMs: now + 200
        )
        try chat.send("Claimed Power Adapter", peer: pixelID, silent: true, collabObj: checklistPatch)

        // 3. Legitimate Tab Split PATCH: mark debtor share settled via venmo
        let splitSettlePatch = TabSplitCollabCodec.makeDebtorMarkSentPatch(
            splitID: ids.split_id,
            debtorID: me,
            railKind: "venmo",
            lastHlc: initSplit.hlc,
            nowMs: now + 300
        )
        try chat.send("Marked split paid", peer: pixelID, silent: true, collabObj: splitSettlePatch)

        // 4. ADVERSARIAL tampered tab_split PATCH attempting to mutate total_minor & creditor_id
        let tamperHlc = VipiCollabHLC.next(
            nowMs: now + 5_000,
            last: VipiCollabHLC.parse(splitSettlePatch.hlc),
            actorID: me.uuidString.lowercased()
        ).rawValue
        let adversarialPatch = VipiCollabReducer.makePayload(
            id: ids.split_id,
            kind: .tabSplit,
            op: .patch,
            hlc: tamperHlc,
            title: "Hacked Split",
            fields: [
                "total_minor": CollabRegister(v: .int(100), hlc: tamperHlc),
                "creditor_id": CollabRegister(v: .string(me.uuidString.lowercased()), hlc: tamperHlc)
            ],
            items: [:],
            actorState: [:]
        )
        try chat.send("Adversarial split tamper", peer: pixelID, silent: true, collabObj: adversarialPatch)
        await chat.synchronize()

        let finalTrip = try XCTUnwrap(VipiCollabStore.load(vault, ref: ref, objectID: ids.trip_id))
        let finalChecklist = try XCTUnwrap(VipiCollabStore.load(vault, ref: ref, objectID: ids.checklist_id))
        let finalSplit = try XCTUnwrap(VipiCollabStore.load(vault, ref: ref, objectID: ids.split_id))
        let parsedSplit = try XCTUnwrap(TabSplitCollabCodec.parseState(from: finalSplit))
        XCTAssertEqual(parsedSplit.totalMinor, 4_800, "iOS local reducer must also reject non-creditor tamper")
        XCTAssertEqual(parsedSplit.creditorID, pixelID.uuidString.lowercased())

        try chat.send(
            "E2E_S3_PATCHES_DONE:\(finalTrip.digest):\(finalChecklist.digest):\(finalSplit.digest)",
            peer: pixelID,
            silent: true
        )
        await chat.synchronize()
        log(
            "Scenario 3 PASSED: final digests trip=\(finalTrip.digest) checklist=\(finalChecklist.digest) split=\(finalSplit.digest)"
        )

        return [
            "initial_split_digest": initSplit.digest,
            "initial_trip_digest": initTrip.digest,
            "initial_checklist_digest": initChecklist.digest,
            "final_trip_digest": finalTrip.digest,
            "final_checklist_digest": finalChecklist.digest,
            "final_split_digest": finalSplit.digest,
            "peer_payment_rail_count": peerPayment?.rails.count ?? 0,
            "payment_request_amount_minor": paymentReq.amountMinor,
            "call_me_id": activePing?.payload.id ?? "",
            "call_me_urgency": activePing?.payload.urgency.rawValue ?? ""
        ]
    }

    // MARK: - Scenario 4

    private func runScenario4(
        chat: ChatSession, groups: GroupsSession, vault: MessageVault, me: UUID, pixelID: UUID, ids: SharedIDs
    ) async throws -> [String: Any] {
        log("Scenario 4: Waiting for Pixel 6 E2EE group invitation")
        var invite: GroupInvitation?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 400) {
            await groups.refresh()
            invite = groups.invitations.first
            return invite != nil
        }
        let invitation = try XCTUnwrap(invite)
        let groupID = invitation.group_id
        await groups.answer(invitation, accept: true)
        XCTAssertNil(groups.notice, groups.notice ?? "group accept failed")
        log("Scenario 4: Accepted group \(groupID.uuidString.lowercased()). Waiting for bootstrap control")

        var proposal: GroupPendingControl?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 500, label: "s4_bootstrap") {
            await chat.synchronize()
            if let snap = groups.snapshot(groupID), snap.isV2, snap.isCompactSummary {
                await groups.syncGroupDelta(groupID)
            }
            if groups.approved(groupID, person: me) && groups.approved(groupID, person: pixelID) {
                return true
            }
            proposal = groups.pendingApprovals(groupID).first { groups.canBootstrap($0) }
            return proposal != nil
        }
        if let proposal {
            groups.confirmBootstrap(proposal)
        }
        XCTAssertTrue(groups.approved(groupID, person: me) && groups.approved(groupID, person: pixelID))

        try chat.send("E2E_S4_BOOTSTRAPPED:\(groupID.uuidString.lowercased())", peer: pixelID, silent: true)
        await chat.synchronize()

        // Allow push worker to record loud group message push before iPhone SE drains it.
        try await Task.sleep(for: .milliseconds(1_500))

        var loudMsg: GroupMessage?
        var groupChecklist: VipiCollabObject?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 400, label: "s4_group_messages") {
            if groups.snapshot(groupID)?.isV2 == true {
                await groups.syncGroupDelta(groupID)
            } else {
                await chat.synchronize()
            }
            loudMsg = groups.messages(groupID).first {
                $0.sender == pixelID && $0.delivery == .received && $0.text.hasPrefix("E2E_S4_LOUD_GROUP:")
            }
            let obj = VipiCollabStore.load(vault, ref: .group(groupID), objectID: ids.group_checklist_id)
            if obj?.items["g-2"] != nil {
                groupChecklist = obj
            }
            return loudMsg != nil && groupChecklist != nil
        }

        let resolvedGroupChecklist = try XCTUnwrap(groupChecklist)
        XCTAssertNotNil(resolvedGroupChecklist.items["g-1"])
        XCTAssertNotNil(resolvedGroupChecklist.items["g-2"])
        XCTAssertTrue(
            groups.messages(groupID).allSatisfy { $0.text != "Added Tent" },
            "Silent group collab_obj PATCH must NOT pollute iOS group timeline")

        let replyText = "E2E_S4_IOS_REPLY:\(resolvedGroupChecklist.digest)"
        if groups.snapshot(groupID)?.isCompactSummary == true {
            await groups.syncGroupDelta(groupID)
        }
        let snapshot = try XCTUnwrap(groups.snapshot(groupID))
        let sentReply = await groups.send(snapshot, text: replyText, silent: false)
        XCTAssertTrue(sentReply, groups.notice ?? "iPhone SE group reply failed")
        log("Scenario 4 PASSED: group=\(groupID.uuidString.lowercased()) digest=\(resolvedGroupChecklist.digest)")

        return [
            "group_id": groupID.uuidString.lowercased(),
            "loud_group_message_id": try XCTUnwrap(loudMsg).id.uuidString.lowercased(),
            "group_checklist_digest": resolvedGroupChecklist.digest,
            "silent_patch_kept_out_of_timeline": true,
            "ios_group_reply": replyText
        ]
    }

    // MARK: - Scenario 5

    private func runScenario5(
        chat: ChatSession, api: ServiceClient, vault: MessageVault, device: DeviceCredential,
        me: UUID, pixelID: UUID, ids: SharedIDs
    ) async throws -> [String: Any] {
        log("Scenario 5: Fetching real TURN credentials from live PG16 backend")
        let turnResp: TurnCredentialsResponse = try await api.request(
            "POST", "/v1/calls/turn-credentials", body: Data("{}".utf8), device: device)
        XCTAssertFalse(turnResp.iceServers.isEmpty, "TURN response must include ice_servers")
        XCTAssertTrue(
            turnResp.iceServers.contains { $0.username != nil && $0.credential != nil },
            "TURN response must contain Coturn HMAC-SHA1 username & credential")
        XCTAssertGreaterThanOrEqual(turnResp.ttlSeconds ?? 0, 60)

        // Confirm Scenario 3 call_me ping is STILL active right before the call connects.
        XCTAssertNotNil(
            CallMeStore.activePing(in: vault, peer: pixelID),
            "Active call_me must remain until WebRTC call connects")

        let realEngine = WebRtcVoiceEngine()
        let observingEngine = ObservingRealWebRtcEngine(real: realEngine)
        let callKit = HeadlessCallKit()
        let audioRouter = HeadlessAudioRouter()
        let controller = VoiceCallController(
            chat: chat, engine: observingEngine, callKit: callKit, audioRouter: audioRouter, autoSync: true)
        chat.voiceCalls = controller
        defer {
            controller.close()
            chat.voiceCalls = nil
        }

        // Wait 2.2s before first Scenario 5 poll (and poll every 700ms > capture_pushes' 500ms loop)
        // so Pixel 6's urgency="call" OFFER is guaranteed to be flushed into push-events.jsonl while in "accepted" state!
        try await Task.sleep(for: .milliseconds(2_200))

        log("Scenario 5: Polling for Pixel 6 E2EE OFFER and verifying Pre-Ring Warm-Up invariants")
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 700) {
            await chat.synchronize()
            return controller.activeCall?.state == .incomingRinging && observingEngine.preRingPrepared
        }

        // Verify Pre-Ring Warm-Up security invariants BEFORE answering!
        XCTAssertTrue(observingEngine.isPreRingWarm, "Engine must be in pre-ring warm state")
        XCTAssertTrue(
            observingEngine.preRingLocalAudioWasDisabled && !observingEngine.isLocalAudioEnabled,
            "Pre-Ring invariant violated: local audio MUST be disabled before Answer!")
        XCTAssertTrue(
            observingEngine.preRingRemotePlayoutWasDisabled && !observingEngine.isRemotePlayoutEnabled,
            "Pre-Ring invariant violated: remote playout MUST be disabled before Answer!")
        let remoteOfferFp = try XCTUnwrap(observingEngine.currentRemoteSdpFingerprint)
        log(
            "Scenario 5: Pre-Ring invariants PASSED (mic=OFF, playout=OFF, remoteFp=\(remoteOfferFp.prefix(30))). Answering!"
        )

        // Answer via real VoiceCallController -> acceptIncomingAndCreateAnswer -> sends ANSWER + trickles ICE!
        await controller.answerIncomingCallAsync()
        XCTAssertTrue(observingEngine.isLocalAudioEnabled)
        XCTAssertTrue(observingEngine.isRemotePlayoutEnabled)
        let localAnswerFp = try XCTUnwrap(observingEngine.currentLocalSdpFingerprint)
        await chat.synchronize()

        // Pump signaling until REAL DTLS-SRTP connection + both DataChannels open!
        try await waitUntil(timeoutSeconds: 45, pollIntervalMs: 450, label: "webrtc_connected") {
            await chat.synchronize()
            return observingEngine.connectedObserved
                && observingEngine.isHealthChannelOpen
                && observingEngine.isClipsChannelOpen
        }
        log(
            "Scenario 5: LIVE DTLS-SRTP CONNECTED + DataChannels OPEN! (rxIce=\(observingEngine.addedRemoteIceCount), txIce=\(observingEngine.generatedLocalIceCount))"
        )

        // Verify VoiceCallController.handleCallFirstConnected auto-resolved Scenario 3's active call_me ping!
        XCTAssertNil(
            CallMeStore.activePing(in: vault, peer: pixelID),
            "Active call_me must auto-resolve on WebRTC connect")

        // Exchange bidirectional 24-byte vipi-health binary packets over live DTLS-SRTP!
        var healthFromPixel: VipiHealthPacket?
        try await waitUntil(timeoutSeconds: 20, pollIntervalMs: 100, label: "health_seq_101") {
            healthFromPixel = observingEngine.receivedHealthPackets.first { $0.seq == 101 }
            return healthFromPixel != nil
        }
        let verifiedHealthFromPixel = try XCTUnwrap(healthFromPixel)
        XCTAssertEqual(verifiedHealthFromPixel.flags, .localVad)
        XCTAssertEqual(verifiedHealthFromPixel.rxAudioPkts500ms, 25)
        XCTAssertEqual(verifiedHealthFromPixel.rxLossPermille, 10)
        XCTAssertEqual(verifiedHealthFromPixel.rttMs, 12)
        XCTAssertEqual(verifiedHealthFromPixel.sentMonoMs, 55_555)

        let healthReply = VipiHealthPacket(
            flags: [.localVad, .btRoute],
            seq: 202,
            echoSeq: 101,
            rxAudioPkts500ms: 24,
            rxLossPermille: 5,
            concealedMs500ms: 0,
            rttMs: 11,
            sentMonoMs: 66_666
        )

        // Send reply health packet repeatedly until Pixel 6 initiates mid-call silent ICE_RESTART!
        try await waitUntil(timeoutSeconds: 30, pollIntervalMs: 450, label: "ice_restart_answer") {
            observingEngine.sendHealthPacket(healthReply)
            await chat.synchronize()
            return observingEngine.renegotiatedAnswerCount >= 1
        }
        await chat.synchronize()
        log("Scenario 5: Handled mid-call silent ICE_RESTART and sent renegotiated ANSWER!")

        // Wait for post-restart health ping seq=303 and echo seq=304 (echoSeq=303)
        try await waitUntil(timeoutSeconds: 20, pollIntervalMs: 100, label: "post_restart_health_303") {
            return observingEngine.receivedHealthPackets.contains { $0.seq == 303 }
        }
        let postRestartReply = VipiHealthPacket(
            flags: [],
            seq: 304,
            echoSeq: 303,
            rxAudioPkts500ms: 25,
            rxLossPermille: 0,
            concealedMs500ms: 0,
            rttMs: 9,
            sentMonoMs: 88_888
        )

        // Exchange real bidirectional vipi-clips DataChannel payloads phone-to-phone over DTLS-SRTP!
        let expectedClipAData = Data((0..<256).map { UInt8(($0 * 31 + 7) & 0xFF) })
        let expectedClipASha = sha256Hex(expectedClipAData)
        var clipFromPixel: InstantClipWirePacket?
        try await waitUntil(timeoutSeconds: 20, pollIntervalMs: 450, label: "vipi_clips_from_pixel") {
            observingEngine.sendHealthPacket(postRestartReply)
            await chat.synchronize()
            clipFromPixel = observingEngine.receivedClips.first { $0.clipID == ids.clip_id_a }
            return clipFromPixel != nil
        }
        let verifiedClipFromPixel = try XCTUnwrap(clipFromPixel)
        let actualClipASha = sha256Hex(try XCTUnwrap(verifiedClipFromPixel.decodedData))
        XCTAssertEqual(actualClipASha, expectedClipASha, "vipi-clips payload from Pixel 6 SHA-256 mismatch")
        XCTAssertEqual(verifiedClipFromPixel.durationMs, 1_400)
        XCTAssertEqual(verifiedClipFromPixel.mime, "audio/mp4")

        // Send return vipi-clips packet back to Pixel 6 over live DTLS-SRTP!
        let clipBData = Data((0..<192).map { UInt8(($0 * 19 + 3) & 0xFF) })
        let clipBSha = sha256Hex(clipBData)
        let clipBPacket = InstantClipWirePacket(
            clipID: ids.clip_id_b,
            durationMs: 1_200,
            mime: "audio/mp4",
            audioBase64: clipBData.base64EncodedString()
        )
        XCTAssertTrue(observingEngine.sendInstantClip(clipBPacket), "iPhone SE must send vipi-clips packet")
        log("Scenario 5: Bidirectional vipi-clips DataChannel verified! Waiting for E2EE HANGUP")

        // Wait for Pixel 6's clean E2EE HANGUP -> VoiceCallController tears down!
        try await waitUntil(timeoutSeconds: 30, pollIntervalMs: 450, label: "e2ee_hangup") {
            await chat.synchronize()
            return controller.activeCall == nil
        }
        XCTAssertGreaterThanOrEqual(observingEngine.closeCount, 1)
        XCTAssertEqual(callKit.reportedEnds.last?.1, .completed)
        log("Scenario 5 PASSED: Clean E2EE HANGUP received and WebRTC closed")

        return [
            "call_id": ids.call_id,
            "turn_ttl_seconds": turnResp.ttlSeconds ?? 0,
            "turn_server_count": turnResp.iceServers.count,
            "pre_ring_mic_disabled": observingEngine.preRingLocalAudioWasDisabled,
            "pre_ring_playout_disabled": observingEngine.preRingRemotePlayoutWasDisabled,
            "local_dtls_fingerprint": localAnswerFp,
            "remote_dtls_fingerprint": remoteOfferFp,
            "added_remote_ice_candidates": observingEngine.addedRemoteIceCount,
            "generated_local_ice_candidates": observingEngine.generatedLocalIceCount,
            "webrtc_connected": observingEngine.connectedObserved,
            "call_me_auto_resolved": true,
            "health_rx_seq": Int(verifiedHealthFromPixel.seq),
            "health_tx_seq": 202,
            "ice_restart_answers_sent": observingEngine.renegotiatedAnswerCount,
            "clip_a_sha256": actualClipASha,
            "clip_b_sha256": clipBSha,
            "hangup_received": true
        ]
    }

    // MARK: - Helpers

    private struct CapabilityResult: Decodable {
        let version: Int
        let device_id: UUID?
    }

    private func waitForOwnCapabilities(api: ServiceClient, me: UUID, device: DeviceCredential) async throws {
        let meKey = me.uuidString.lowercased()
        try await waitUntil(timeoutSeconds: 20, pollIntervalMs: 200) {
            let m: CapabilityResult? = try? await api.request("GET", "/v1/media/capability/\(meKey)", device: device)
            let cf: CapabilityResult? = try? await api.request(
                "GET", "/v1/people/\(meKey)/chat-features", device: device)
            return m?.version == 1 && m?.device_id == device.id && cf?.version == 1 && cf?.device_id == device.id
        }
    }

    private func waitForPeerReady(
        chat: ChatSession, api: ServiceClient, device: DeviceCredential, peerUsername: String
    ) async throws -> ChatProfile {
        var found: ChatProfile?
        try await waitUntil(timeoutSeconds: 90, pollIntervalMs: 2_500) {
            if found == nil {
                found = try? await chat.find(peerUsername)
            }
            guard let peer = found else { return false }
            let peerKey = peer.id.uuidString.lowercased()
            let m: CapabilityResult? = try? await api.request(
                "GET", "/v1/media/capability/\(peerKey)", device: device)
            let cf: CapabilityResult? = try? await api.request(
                "GET", "/v1/people/\(peerKey)/chat-features", device: device)
            return m?.version == 1 && m?.device_id != nil && cf?.version == 1 && cf?.device_id != nil
        }
        return try XCTUnwrap(found)
    }

    func waitUntil(
        timeoutSeconds: Double,
        pollIntervalMs: Int,
        label: String = "cross-platform condition",
        condition: @MainActor () async throws -> Bool
    ) async throws {
        let deadline = ContinuousClock.now.advanced(by: .milliseconds(Int(timeoutSeconds * 1_000)))
        while ContinuousClock.now < deadline {
            if try await condition() { return }
            try await Task.sleep(for: .milliseconds(pollIntervalMs))
        }
        throw ServiceFailure(status: 0, code: "timeout_waiting_for_\(label)")
    }

    private func makeSyntheticWavData(sampleRate: Int, durationSeconds: Double, frequencyHz: Double) -> Data {
        let frames = Int(Double(sampleRate) * durationSeconds)
        let dataBytes = frames * 2
        var data = Data(capacity: 44 + dataBytes)
        func appendLE16(_ v: UInt16) {
            var le = v.littleEndian
            data.append(Data(bytes: &le, count: 2))
        }
        func appendLE32(_ v: UInt32) {
            var le = v.littleEndian
            data.append(Data(bytes: &le, count: 4))
        }
        data.append(Data("RIFF".utf8))
        appendLE32(UInt32(36 + dataBytes))
        data.append(Data("WAVE".utf8))
        data.append(Data("fmt ".utf8))
        appendLE32(16)
        appendLE16(1)
        appendLE16(1)
        appendLE32(UInt32(sampleRate))
        appendLE32(UInt32(sampleRate * 2))
        appendLE16(2)
        appendLE16(16)
        data.append(Data("data".utf8))
        appendLE32(UInt32(dataBytes))
        for i in 0..<frames {
            let sample = Int16(sin(2.0 * Double.pi * frequencyHz * Double(i) / Double(sampleRate)) * 6_000.0)
            var le = sample.littleEndian
            data.append(Data(bytes: &le, count: 2))
        }
        return data
    }

    private func loadConfig() throws -> Config? {
        let url = configFileURL()
        if FileManager.default.fileExists(atPath: url.path) {
            return try JSONDecoder().decode(Config.self, from: Data(contentsOf: url))
        }
        if let b64 = ProcessInfo.processInfo.environment["VIPI_E2E_CONFIG_B64"],
            !b64.isEmpty,
            let raw = Data(base64Encoded: b64)
        {
            return try JSONDecoder().decode(Config.self, from: raw)
        }
        return nil
    }

    private func configFileURL() -> URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("cross-platform-e2e-config.json")
    }

    private func receiptFileURL() -> URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("cross-platform-e2e-ios-proof.json")
    }

    private func cleanupSyntheticAccount(_ accountID: UUID) {
        let key = accountID.uuidString.lowercased()
        KeychainStore.delete(account: "messages-" + key)
        if let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first {
            let dir = appSupport.appendingPathComponent("Vipi", isDirectory: true)
                .appendingPathComponent("messages-" + key, isDirectory: true)
            try? FileManager.default.removeItem(at: dir)
        }
    }

    func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    func resolveReachableRelayHost(candidates: [String], port: UInt16) async throws -> String {
        guard let nwPort = NWEndpoint.Port(rawValue: port) else {
            throw ServiceFailure(status: 0, code: "invalid_relay_port")
        }
        for host in candidates where !host.isEmpty {
            log("Probing relay candidate \(host):\(port)...")
            let ok = await probeTcpReachable(host: host, port: nwPort, timeoutSeconds: 2.5)
            log("Relay candidate \(host):\(port) reachable=\(ok)")
            if ok { return host }
        }
        throw ServiceFailure(status: 0, code: "no_reachable_relay_host")
    }

    private func probeTcpReachable(host: String, port: NWEndpoint.Port, timeoutSeconds: Double) async -> Bool {
        final class ProbeBox: @unchecked Sendable {
            let queue = DispatchQueue(label: "co.fallsoft.vipi.e2e.probe")
            var continuation: CheckedContinuation<Bool, Never>?
            var connection: NWConnection?
            var timer: DispatchSourceTimer?

            func finish(_ ok: Bool) {
                guard let cont = continuation else { return }
                continuation = nil
                timer?.cancel()
                timer = nil
                connection?.cancel()
                connection = nil
                cont.resume(returning: ok)
            }
        }
        let box = ProbeBox()
        return await withCheckedContinuation { continuation in
            box.queue.async {
                box.continuation = continuation
                let conn = NWConnection(host: NWEndpoint.Host(host), port: port, using: .tcp)
                box.connection = conn
                conn.stateUpdateHandler = { state in
                    switch state {
                    case .ready:
                        box.finish(true)
                    case .failed, .cancelled:
                        box.finish(false)
                    default:
                        break
                    }
                }
                let timer = DispatchSource.makeTimerSource(queue: box.queue)
                timer.schedule(deadline: .now() + timeoutSeconds)
                timer.setEventHandler { box.finish(false) }
                box.timer = timer
                timer.resume()
                conn.start(queue: box.queue)
            }
        }
    }

    private func describeLocalInterfaces() -> String {
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let first = ifaddr else { return "unavailable" }
        defer { freeifaddrs(ifaddr) }
        var entries: [String] = []
        var ptr: UnsafeMutablePointer<ifaddrs>? = first
        while let current = ptr {
            if let addr = current.pointee.ifa_addr {
                let family = Int32(addr.pointee.sa_family)
                if family == AF_INET || family == AF_INET6 {
                    var host = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                    let len =
                        family == AF_INET
                        ? socklen_t(MemoryLayout<sockaddr_in>.size)
                        : socklen_t(MemoryLayout<sockaddr_in6>.size)
                    if getnameinfo(addr, len, &host, socklen_t(host.count), nil, 0, NI_NUMERICHOST) == 0 {
                        let name = String(cString: current.pointee.ifa_name)
                        let ip = String(cString: host)
                        entries.append("\(name)=\(ip)")
                    }
                }
            }
            ptr = current.pointee.ifa_next
        }
        return entries.joined(separator: ", ")
    }

    func log(_ msg: String) {
        print("[VipiCrossPlatformE2E-iOS] \(msg)")
    }
}
