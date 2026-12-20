import AVFoundation
import Foundation
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class AuditHardeningTests: XCTestCase {
    private final class MockSyncTransport: ChatTransport {
        var inboxMessages: [[String: Any]] = []

        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?,
            query: [String: String], as type: T.Type
        ) async throws -> T {
            _ = (body, device, query)
            if method == "GET", path == "/v1/messages/pending" {
                let items = inboxMessages
                inboxMessages = []
                let data = try JSONSerialization.data(withJSONObject: ["messages": items])
                return try JSONDecoder().decode(T.self, from: data)
            }
            if method == "GET", path == "/v1/keys" {
                let data = try JSONSerialization.data(withJSONObject: ["revision": 1, "remaining": 50])
                return try JSONDecoder().decode(T.self, from: data)
            }
            if method == "POST", path.hasSuffix("/delivered") {
                let data = try JSONSerialization.data(withJSONObject: ["state": "delivered"])
                return try JSONDecoder().decode(T.self, from: data)
            }
            if method == "GET", path == "/v1/calls/turn-credentials" {
                throw ServiceFailure(status: 503, code: "turn_unavailable")
            }
            throw ServiceFailure(status: 404, code: "unmocked_route")
        }
    }

    private final class SpyVoiceEngine: VoiceCallMediaEngine {
        var isLocalAudioEnabled = false
        var isRemotePlayoutEnabled = false
        var isPreRingWarm = false
        var isHealthChannelOpen = true
        var isClipsChannelOpen = true
        var currentLocalSdpFingerprint: String?
        var currentRemoteSdpFingerprint: String?
        var onLocalIceCandidate: ((IceCandidatePayload) -> Void)?
        var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)?
        var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)?
        var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)?
        var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)?

        var closeCount = 0
        var iceRestartAnswersCreated = 0
        var sentHealthPackets: [VipiHealthPacket] = []

        private static let sha256Offer =
            "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0"
        private static let sha256Answer =
            "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00"
        private static let sha256Restart =
            "55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44"

        func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
            _ = (iceServers, forceRelay)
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
            iceRestartAnswersCreated += 1
            currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
            return [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 \(Self.sha256Restart)",
                "a=rtpmap:111 opus/48000/2"
            ].joined(separator: "\r\n") + "\r\n"
        }

        func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String {
            _ = (packetLossPercent, spottyTier1)
            return "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\n"
        }

        func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async { _ = candidate }
        func setLocalAudioEnabled(_ enabled: Bool) { isLocalAudioEnabled = enabled }
        func setRemotePlayoutEnabled(_ enabled: Bool) { isRemotePlayoutEnabled = enabled }
        func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) { _ = (enableRed, spottyTier1) }
        func sendHealthPacket(_ packet: VipiHealthPacket) { sentHealthPackets.append(packet) }
        func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool {
            _ = packet
            return true
        }
        func audioSessionDidActivate(_ session: AVAudioSession) { _ = session }
        func audioSessionDidDeactivate(_ session: AVAudioSession) { _ = session }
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
        var requestedAnswers: [UUID] = []
        var requestedEnds: [UUID] = []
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
            requestedAnswers.append(callUUID)
            onAnswerCall?(callUUID)
            completion(nil)
        }

        func reportOutgoingCallConnecting(callUUID: UUID) { _ = callUUID }
        func reportOutgoingCallConnected(callUUID: UUID) { _ = callUUID }
        func requestEndCall(callUUID: UUID) { requestedEnds.append(callUUID) }
        func requestSetMuted(callUUID: UUID, muted: Bool) { _ = (callUUID, muted) }
        func reportCallEnded(callUUID: UUID, reason: CallHangupReason) { reportedEnds.append((callUUID, reason)) }
    }

    private final class SpyAudioRouter: CallAudioRouting {
        var currentRoute: CallAudioRoute = .earpiece
        var isSpeakerEnabled = false
        var localVad = false
        var zeroPcmFault = false
        var isNetworkTransitioning = false
        var allowPermission = true
        var onRouteChanged: ((CallAudioRoute) -> Void)?
        var onNetworkPathTransition: ((Bool, String) -> Void)?
        var pcmGuard = CallPcmGuardState()

        func requestRecordPermission() async -> Bool { allowPermission }
        func prepareForCall() {}
        func audioSessionActivatedByCallKit(_ session: AVAudioSession) { _ = session }
        func audioSessionDeactivatedByCallKit(_ session: AVAudioSession) { _ = session }
        func setSpeakerEnabled(_ enabled: Bool) { isSpeakerEnabled = enabled }
        func switchToPhoneMic() { zeroPcmFault = false }
        func playEarcon(_ cue: CallHealthEarconCue) { _ = cue }
        func ingestCapturedPcmForGuard(samples: [Int16], nowMs: Int64) {
            let res = pcmGuard.ingest(samples: samples, nowMs: nowMs)
            localVad = res.localVad
            zeroPcmFault = res.zeroPcmFault
        }
        func ingestMediaSourceTelemetry(
            audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
        ) {
            let res = pcmGuard.ingestMediaSourceStats(
                audioLevel: audioLevel,
                energyDelta: energyDelta,
                durationDelta: durationDelta,
                isMuted: isMuted,
                nowMs: nowMs
            )
            localVad = res.localVad
            zeroPcmFault = res.zeroPcmFault
        }
        func startInstantClipRecording() async throws {}
        func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)? { nil }
        func cancelInstantClipRecording() {}
        func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void) {
            _ = (data, rate)
            onFinish()
        }
        func stopInstantClipPlayback() {}
        func teardown() {
            pcmGuard.reset()
            localVad = false
            zeroPcmFault = false
        }
    }

    private func makePair(acceptOnBob: Bool = true) throws -> (
        alice: UUID, bob: UUID, root: URL,
        aliceVault: MessageVault, bobVault: MessageVault,
        aliceCore: MessagingCore, bobCore: MessagingCore
    ) {
        let alice = UUID(), bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("hardening-\(UUID())")
        let aliceVault = try MessageVault(account: alice, directory: root.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: root.appendingPathComponent("b"))
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let bobKeys = try bobCore.keys.publication(now: now, count: 1)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobKeys.registration_id, identity_key: bobKeys.identity_key,
                signed: bobKeys.signed, one_time: try XCTUnwrap(bobKeys.one_time.first)))
        let aliceKeys = try aliceCore.keys.publication(now: now, count: 1)
        let reqID2 = UUID()
        _ = try bobCore.keys.establish(
            peer: alice, requestID: reqID2,
            response: ClaimedKeys(
                request_id: reqID2, user_id: alice, device_id: aliceCore.device.id, signal_device_id: 1,
                registration_id: aliceKeys.registration_id, identity_key: aliceKeys.identity_key,
                signed: aliceKeys.signed, one_time: try XCTUnwrap(aliceKeys.one_time.first)))
        try MessageRequests.accept(aliceVault, peer: bob)
        if acceptOnBob {
            try MessageRequests.accept(bobVault, peer: alice)
        }
        return (alice, bob, root, aliceVault, bobVault, aliceCore, bobCore)
    }

    private func cleanup(accounts: [UUID], root: URL, vaults: [MessageVault]) {
        for vault in vaults { try? vault.close() }
        try? FileManager.default.removeItem(at: root)
        for id in accounts {
            KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
        }
    }

    // MARK: - P0-2: Untrusted payment_request, Mismatched Creditor, Cross-Scope Split Leak & Non-Member Mirror

    func testUntrustedAndMismatchedPaymentRequestDroppedAndLoadTabSplitNeverFallsThroughToGroup() throws {
        let env = try makePair(acceptOnBob: false)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // 1. Untrusted stranger sends payment_request -> dropped from StoredChat on Bob.
        let strangerReq = PaymentRequestPayload(
            splitID: UUID().uuidString.lowercased(),
            title: "Phishing",
            amountMinor: 9900,
            currency: "USD",
            memo: "Urgent",
            creditorID: env.alice.uuidString.lowercased(),
            creditorRails: [PaymentRail(kind: .venmo, handle: "alice", currency: "USD", priority: 1)]
        )
        let m1ID = UUID()
        let m1 = try env.aliceCore.queue(
            id: m1ID, peer: env.bob, text: strangerReq.fallbackText(), createdAt: now, now: now,
            paymentRequest: strangerReq)
        _ = try env.bobCore.receive(m1, now: now)
        let bobHistory = try ConversationHistory(vault: env.bobVault)
        let received1 = try XCTUnwrap(bobHistory.messages(peer: env.alice).first { $0.id == m1ID })
        XCTAssertNil(received1.paymentRequest)

        // 2. Seed a group split in Bob's vault; untrusted direct peer MUST NOT see it via group fallthrough!
        let groupID = UUID()
        let splitID = UUID()
        let groupSplit = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            groupID: groupID,
            title: "Private Group Tab",
            currency: "USD",
            totalMinor: 4000,
            creditorID: env.bob,
            mode: .equal,
            sharesMinor: [env.bob.uuidString.lowercased(): 4000],
            creditorRails: [],
            nowMs: now
        )
        try env.bobVault.transaction {
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                env.bobVault, ref: .group(groupID), payload: groupSplit, now: now)
        }
        XCTAssertNil(
            VipiCollabStore.loadTabSplit(
                env.bobVault, primaryRef: .direct(env.alice), groupID: groupID, splitID: splitID.uuidString)
        )

        // 3. Non-member direct split update MUST NOT mirror into group scope!
        try MessageRequests.accept(env.bobVault, peer: env.alice)
        let bobMember = GroupMember(
            user_id: env.bob, display_name: "Bob", username: "bob", role: .owner,
            joined_epoch: 1, device_id: env.bobCore.device.id
        )
        let bobSoloSnapshot = GroupSnapshot(
            id: groupID, title: "Private Group", epoch: 1, state: "active",
            members: [bobMember], invitations: []
        )
        try GroupsMembership(vault: env.bobVault).createdLocally(bobSoloSnapshot, expectedID: groupID)
        try env.bobVault.transaction {
            let attackerPatch = TabSplitCollabCodec.makeDebtorMarkSentPatch(
                splitID: splitID.uuidString.lowercased(),
                groupID: groupID.uuidString.lowercased(),
                debtorID: env.alice,
                railKind: "venmo",
                lastHlc: groupSplit.hlc,
                nowMs: now + 1000
            )
            _ = try VipiCollabStore.applyIncomingInTransaction(
                env.bobVault, ref: .direct(env.alice), payload: attackerPatch, sender: env.alice, now: now + 1000)
        }
        let bobGroupSplit = try XCTUnwrap(
            VipiCollabStore.load(env.bobVault, ref: .group(groupID), objectID: splitID.uuidString))
        XCTAssertNil(bobGroupSplit.actorState[env.alice.uuidString.lowercased()])

        // 4. Trusted Alice sending payment_request claiming Carol as creditor -> dropped!
        let carol = UUID()
        let forgedCreditorReq = PaymentRequestPayload(
            splitID: UUID().uuidString.lowercased(),
            title: "Forged Creditor",
            amountMinor: 5000,
            currency: "USD",
            memo: "Pay Carol",
            creditorID: carol.uuidString.lowercased(),
            creditorRails: [PaymentRail(kind: .venmo, handle: "carol", currency: "USD", priority: 1)]
        )
        let m2ID = UUID()
        let m2 = try env.aliceCore.queue(
            id: m2ID, peer: env.bob, text: forgedCreditorReq.fallbackText(), createdAt: now + 2000, now: now + 2000,
            paymentRequest: forgedCreditorReq)
        _ = try env.bobCore.receive(m2, now: now + 2000)
        let received2 = try XCTUnwrap(bobHistory.messages(peer: env.alice).first { $0.id == m2ID })
        XCTAssertNil(received2.paymentRequest)
    }

    // MARK: - P0-3: NSE Pre-Decrypted Background call_signal Handoff

    func testNsePreDecryptedCallSignalOfferStillRingsOnForegroundSync() async throws {
        let env = try makePair(acceptOnBob: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let callID = UUID()
        let sha256Offer =
            "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0"
        let offer = CallSignalPayload.makeOffer(
            callID: callID,
            sdp: [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 \(sha256Offer)",
                "a=rtpmap:111 opus/48000/2"
            ].joined(separator: "\r\n") + "\r\n",
            sentAtMs: now,
            preRingWarm: true
        )
        let msgID = UUID()
        let routed = try env.aliceCore.queue(
            id: msgID, peer: env.bob, text: offer.fallbackText(), createdAt: now, now: now,
            silent: false, callSignal: offer)
        let envelope = routed.envelope

        let isoFormatter = ISO8601DateFormatter()
        isoFormatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let createdISO = isoFormatter.string(from: Date(timeIntervalSince1970: Double(envelope.createdAt) / 1_000.0))

        // Exercise REAL NotificationEnvelope.previewWithPeer end-to-end (no manual vault hacks):
        // decrypts the incoming call_signal offer on a separate extension vault connection, persists
        // the `notification-sync` handoff marker, does NOT pollute ConversationHistory, and returns
        // a privacy-safe incoming-call preview.
        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -2))
        try env.bobVault.transaction {
            try env.bobVault.put("local", "registered-device", Data(env.bobCore.device.id.uuidString.lowercased().utf8))
            try env.bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
        }
        let bobVaultKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + env.bob.uuidString.lowercased()))
        let grant = NotificationGrant(account: env.bob, epoch: consent.epoch, key: bobVaultKey)
        let extensionVault = try MessageVault(
            account: env.bob, directory: env.root.appendingPathComponent("b"), previewKey: grant.key)
        defer { try? extensionVault.close() }

        let wireMessage = RoutedMessage.Received(
            id: envelope.id, sender_id: envelope.sender, sender_device_id: routed.senderDevice,
            recipient_device_id: routed.recipientDevice, created_at: createdISO,
            cipher_type: envelope.type, ciphertext: envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let nseEnvelope = NotificationEnvelope(
            id: envelope.id, peer: env.alice, display_name: "Alice",
            accepted_at: Double(now) / 1_000.0, messages: [wireMessage])
        let preview = try nseEnvelope.previewWithPeer(
            grant: grant, vault: extensionVault, device: env.bobCore.device, nowMs: now
        ) { grant }
        XCTAssertEqual(preview.sender, "Alice")
        XCTAssertEqual(preview.body, String(localized: "Incoming voice call"))
        XCTAssertFalse(preview.repeated)
        XCTAssertNil(preview.immersion)
        XCTAssertEqual(preview.peer, env.alice)
        let handoffMarker = try env.bobVault.transaction {
            try env.bobVault.get("notification-sync", envelope.id.uuidString.lowercased())
        }
        XCTAssertEqual(handoffMarker, Data([1]))
        XCTAssertTrue(try ConversationHistory(vault: env.bobVault).messages(peer: env.alice).isEmpty)

        let transport = MockSyncTransport()
        transport.inboxMessages = [
            [
                "id": envelope.id.uuidString.lowercased(),
                "sender_id": envelope.sender.uuidString.lowercased(),
                "sender_device_id": routed.senderDevice.uuidString.lowercased(),
                "recipient_device_id": routed.recipientDevice.uuidString.lowercased(),
                "created_at": createdISO,
                "cipher_type": envelope.type,
                "ciphertext": envelope.ciphertext.base64EncodedString()
            ]
        ]

        let bobSession = ChatSession(
            qualificationAPI: transport, userID: "bob-nse-\(UUID())", ready: true,
            profile: ChatProfile(id: env.bob, username: "bob", display_name: "Bob"),
            vault: env.bobVault)
        bobSession.core = env.bobCore
        bobSession.history = try ConversationHistory(vault: env.bobVault)
        bobSession.acceptedPeers.insert(env.alice)
        let engine = SpyVoiceEngine()
        let callKit = SpyCallKit()
        let router = SpyAudioRouter()
        bobSession.voiceCalls = VoiceCallController(
            chat: bobSession, engine: engine, callKit: callKit, audioRouter: router,
            clockMs: { now + 500 }, autoSync: false
        )
        try bobSession.reload()

        await bobSession.synchronize()
        XCTAssertEqual(bobSession.voiceCalls?.activeCall?.callID, callID)
        XCTAssertEqual(bobSession.voiceCalls?.activeCall?.state, .incomingRinging)
        XCTAssertEqual(callKit.reportedIncoming, [callID])

        bobSession.voiceCalls?.close()
        try bobSession.close()
    }

    // MARK: - P0-4 & P1-5: Passive PII Rail Stripping + Group silent: true

    func testPassivePaymentProfileStripsCopyOnlyPiiRailsWhileSplitRetainsThem() throws {
        let env = try makePair(acceptOnBob: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let rails = [
            PaymentRail(kind: .venmo, handle: "maya-chen", currency: "USD", priority: 1),
            PaymentRail(kind: .zelle, handle: "+14155551234", currency: "USD", priority: 2),
            PaymentRail(kind: .appleCash, handle: "4155551234", currency: "USD", priority: 3),
            PaymentRail(kind: .sepaIban, handle: "DE89370400440532013000", currency: "EUR", priority: 4)
        ]
        _ = try PeerPaymentProfileStore.saveOwn(
            in: env.aliceVault,
            scope: .trustedContacts,
            defaultCurrency: "USD",
            rails: rails,
            confirmedPiiRailKinds: [.zelle, .appleCash, .sepaIban, .pixEvp],
            now: now
        )

        // Explicit split retains all 4 rails (including copy-only PII rails).
        XCTAssertEqual(PeerPaymentProfileStore.creditorRailsForSplit(in: env.aliceVault).count, 4)

        // Passive trustedContacts piggyback strips all isCopyOnly PII rails, leaving ONLY Venmo.
        let piggyback: PeerPaymentProfile? = try env.aliceVault.transaction {
            try PeerPaymentProfileStore.outboundProfileForPiggybackInTransaction(
                env.aliceVault, peer: env.bob, peerDevice: env.bobCore.device.id, now: now)
        }
        XCTAssertEqual(piggyback?.rails.map(\.kind), [.venmo])

        // Verify pixEvp (UUID random key) is also stripped from passive piggybacks.
        _ = try PeerPaymentProfileStore.saveOwn(
            in: env.aliceVault,
            scope: .trustedContacts,
            defaultCurrency: "BRL",
            rails: [
                PaymentRail(
                    kind: .pixEvp, handle: "123e4567-e89b-12d3-a456-426614174000", currency: "BRL", priority: 1)
            ],
            confirmedPiiRailKinds: [.pixEvp],
            now: now + 1000
        )
        let pixOnlyPiggyback: PeerPaymentProfile? = try env.aliceVault.transaction {
            try PeerPaymentProfileStore.outboundProfileForPiggybackInTransaction(
                env.aliceVault, peer: env.bob, peerDevice: env.bobCore.device.id, now: now + 1000)
        }
        XCTAssertNil(pixOnlyPiggyback)
    }

    func testGroupCryptoPrepareEmitsSilentFlagForCollabPatch() throws {
        let env = try makePair(acceptOnBob: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let groupID = UUID()
        let aliceMember = GroupMember(
            user_id: env.alice, display_name: "Alice", username: "alice", role: .owner,
            joined_epoch: 1, device_id: env.aliceCore.device.id)
        let bobMember = GroupMember(
            user_id: env.bob, display_name: "Bob", username: "bob", role: .member,
            joined_epoch: 1, device_id: env.bobCore.device.id)
        let ownerSnapshot = GroupSnapshot(
            id: groupID, title: "Trip", epoch: 1, state: "active",
            members: [aliceMember], invitations: []
        )
        let roster = GroupSnapshot(
            id: groupID, title: "Trip", epoch: 2, state: "active",
            members: [aliceMember, bobMember], invitations: []
        )
        try GroupsMembership(vault: env.aliceVault).createdLocally(ownerSnapshot, expectedID: groupID)
        let aliceControl = GroupsControlCrypto(vault: env.aliceVault, core: env.aliceCore)
        let addBob = GroupRosterTransition(
            actor_id: env.alice, action: .add, target_id: env.bob, from_revision: 1, to_revision: 2, server_epoch: 2,
            previous_members: [GroupApprovedPerson(user_id: env.alice, role: .owner)],
            members: [
                GroupApprovedPerson(user_id: env.alice, role: .owner),
                GroupApprovedPerson(user_id: env.bob, role: .member)
            ])
        let ctrlFanout = try aliceControl.prepare(id: UUID(), roster: roster, change: addBob, now: now)
        let ctrlBody = try XCTUnwrap(JSONSerialization.jsonObject(with: ctrlFanout.body) as? [String: Any])
        let ctrlEnvelopes = try XCTUnwrap(ctrlBody["envelopes"] as? [[String: Any]])
        let ctrlDeliveries = ctrlEnvelopes.map {
            ["id": $0["id"]!, "state": "accepted", "expires_at": "2026-12-30T00:00:00Z"]
        }
        let ctrlAccepted = try JSONDecoder().decode(
            GroupFanout.Acceptance.self,
            from: JSONSerialization.data(withJSONObject: [
                "id": ctrlFanout.messageID.uuidString.lowercased(),
                "group_id": groupID.uuidString.lowercased(),
                "epoch": ctrlFanout.epoch,
                "admitted": true,
                "deliveries": ctrlDeliveries
            ])
        )
        try aliceControl.accepted(ctrlAccepted, fanout: ctrlFanout)
        try aliceControl.reconciled(ctrlFanout)

        let crypto = GroupsCrypto(
            vault: env.aliceVault, core: env.aliceCore, store: GroupsStore(vault: env.aliceVault))

        let hlc = VipiCollabHLC.next(nowMs: now, last: nil, actorID: env.alice.uuidString.lowercased()).rawValue
        let patch = VipiCollabPayload(
            version: 1, id: UUID().uuidString.lowercased(), kind: .checklist, op: .patch,
            hlc: hlc,
            items: ["i1": CollabItem(rank: "a0", deleted: false, hlc: hlc, data: ["checked": .bool(true)])]
        )
        let patchMsg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: env.alice,
            text: "Updated list", createdAt: now, delivery: .queued, collabObj: patch, silent: true
        )
        let patchFanout = try crypto.prepare(patchMsg, roster: roster, now: now)
        let patchBody = try XCTUnwrap(JSONSerialization.jsonObject(with: patchFanout.body) as? [String: Any])
        XCTAssertEqual(patchBody["silent"] as? Bool, true)

        let normalMsg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2, sender: env.alice,
            text: "Hello everyone", createdAt: now + 100, delivery: .queued
        )
        let normalFanout = try crypto.prepare(normalMsg, roster: roster, now: now + 100)
        let normalBody = try XCTUnwrap(JSONSerialization.jsonObject(with: normalFanout.body) as? [String: Any])
        XCTAssertNil(normalBody["silent"])
    }

    // MARK: - P1-8: CallMe Snooze Routing, Block Cancellation, Unsolicited Timezone Tombstone, Group Purge & LocalPhotoVision Reset

    func testCallMeSnoozeNotificationRoutingAndPostBlockCancellation() throws {
        let env = try makePair(acceptOnBob: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobSession = ChatSession(
            qualificationAPI: MockSyncTransport(), userID: "bob-snooze-\(UUID())", ready: true,
            profile: ChatProfile(id: env.bob, username: "bob", display_name: "Bob"),
            vault: env.bobVault)
        bobSession.core = env.bobCore
        bobSession.history = try ConversationHistory(vault: env.bobVault)
        bobSession.acceptedPeers.insert(env.alice)
        try bobSession.reload()
        defer {
            PushNotifications.shared.clearInboxPresentation()
            try? bobSession.close()
        }

        // Trusted peer -> navigates to `.friend(alice)`.
        PushNotifications.shared.callMeSnoozeOpened(
            account: env.bob, peer: env.alice, actionIdentifier: UNNotificationDefaultActionIdentifier)
        XCTAssertEqual(PushNotifications.shared.navigationDestination(for: bobSession), .friend(env.alice))

        // Seed active CallMe ping on Bob, then block Alice -> returns snooze ID & cancels!
        let ping = CallMePayload.makeRequest(urgency: .soon, preset: .whenFree, topic: "Quick sync", nowMs: now)
        try env.bobVault.transaction {
            _ = try CallMeStore.receiveInTransaction(
                env.bobVault, peer: env.alice, payload: ping, createdAt: now, now: now)
        }
        let cancelled = try env.bobCore.journal.setBlocked(true, peer: env.alice)
        XCTAssertEqual(
            cancelled,
            [
                CallMeActiveRecord.snoozeNotificationIdentifier(
                    account: env.bob, peerKey: env.alice.uuidString.lowercased(), pingID: ping.id)
            ]
        )
        bobSession.blockedPeers.insert(env.alice)
        try bobSession.reload()
        XCTAssertNil(PushNotifications.shared.navigationDestination(for: bobSession))
    }

    func testTimezoneOptOutDoesNotEmitUnsolicitedTombstoneToUnsharedPeer() throws {
        let env = try makePair(acceptOnBob: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // Alice turns OFF local time sharing before ever sending Bob a hint.
        try PeerTimezoneStore.setSharing(in: env.aliceVault, enabled: false, now: now)
        let outbound = try env.aliceVault.transaction {
            try PeerTimezoneStore.outboundHintIfNeededInTransaction(
                env.aliceVault, peer: env.bob, peerDevice: env.bobCore.device.id, now: now + 1000)
        }
        XCTAssertNil(outbound)
    }

    func testDeleteGroupInTransactionCancelsRemindersAndPurgesAllGroupSecrets() throws {
        let env = try makePair(acceptOnBob: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let groupID = UUID()
        let groupKey = groupID.uuidString.lowercased()
        let msgID = UUID()

        let groupRef = ConversationRef.group(groupID)
        try env.bobVault.transaction {
            try env.bobVault.put("group-invite-link", groupKey, Data("secret-invite".utf8))
            try env.bobVault.put("group-title-key", groupKey, Data(repeating: 7, count: 32))
            let ctx = try PeerLearningContext(revision: now, practice: "ja", known: "en", mode: .deep)
            try PeerLearningStore.receiveInTransaction(
                env.bobVault, ref: groupRef, peer: env.alice, context: ctx)
        }
        try SavedMessageStore.save(
            env.bobVault,
            record: SavedMessageRecord(
                conversationKey: groupRef.storageKey,
                messageID: msgID,
                messageTimestampMs: now,
                savedAtMs: now,
                outgoing: false,
                senderID: env.alice,
                excerpt: "Remember flight"
            )
        )
        let reminder = MessageReminderRecord(
            notificationIdentifier: MessageReminderRecord.makeNotificationIdentifier(
                account: env.bob, conversationKey: groupRef.storageKey, messageID: msgID),
            conversationKey: groupRef.storageKey,
            messageID: msgID,
            messageTimestampMs: now,
            fireAtMs: now + 60_000
        )
        try SavedMessageStore.saveReminder(env.bobVault, record: reminder)

        let cancelled = try env.bobVault.transaction {
            try GroupsStore.deleteGroupInTransaction(env.bobVault, group: groupID)
        }
        XCTAssertEqual(cancelled.count, 1)
        try env.bobVault.transaction {
            XCTAssertNil(try env.bobVault.get("group-invite-link", groupKey))
            XCTAssertNil(try env.bobVault.get("group-title-key", groupKey))
            XCTAssertNil(
                try PeerLearningStore.storedPeerContextInTransaction(
                    env.bobVault, ref: .group(groupID), peer: env.alice))
        }
    }

    func testLocalPhotoVisionResetClearsPurgedIDs() async {
        let vision = LocalPhotoVision()
        await vision.cancelAndPurge(attachmentIDs: ["hardening-att-1", "hardening-att-2"])
        let countBefore = await vision.purgedCount()
        XCTAssertEqual(countBefore, 2)
        await vision.reset()
        let countAfter = await vision.purgedCount()
        XCTAssertEqual(countAfter, 0)
    }

    // MARK: - P1-6 & P1-7: CallKit, Telemetry, Ring Timeout, Trust Termination & Pruning

    func testCallKitDoubleEndPreventionProviderResetAnswerRoutingAndPermissions() async throws {
        let env = try makePair(acceptOnBob: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobSession = ChatSession(
            qualificationAPI: MockSyncTransport(), userID: "bob-calls-\(UUID())", ready: true,
            profile: ChatProfile(id: env.bob, username: "bob", display_name: "Bob"),
            vault: env.bobVault)
        bobSession.core = env.bobCore
        bobSession.history = try ConversationHistory(vault: env.bobVault)
        bobSession.acceptedPeers.insert(env.alice)
        try bobSession.reload()
        let engine = SpyVoiceEngine()
        let callKit = SpyCallKit()
        let router = SpyAudioRouter()
        let controller = VoiceCallController(
            chat: bobSession, engine: engine, callKit: callKit, audioRouter: router,
            clockMs: { now }, autoSync: false
        )
        bobSession.voiceCalls = controller
        defer {
            controller.close()
            try? bobSession.close()
        }

        // 1. Mic permission denial blocks outgoing call.
        router.allowPermission = false
        do {
            try await controller.startOutgoingCall(peer: env.alice)
            XCTFail("Expected microphone_permission_denied")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.code, "microphone_permission_denied")
        }
        router.allowPermission = true

        // 2. Incoming offer + in-app Answer routes through CallKit requestAnswerCall.
        let call1 = UUID()
        let fp1 =
            "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
        let offer1 = CallSignalPayload.makeOffer(
            callID: call1,
            sdp: [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 \(fp1)",
                "a=rtpmap:111 opus/48000/2"
            ].joined(separator: "\r\n") + "\r\n",
            sentAtMs: now
        )
        controller.handleIncomingSignal(offer1, from: env.alice, nowMs: now)
        controller.answerIncomingCall()
        XCTAssertEqual(callKit.requestedAnswers, [call1])
        try await Task.sleep(for: .milliseconds(30))
        XCTAssertEqual(controller.activeCall?.state, .connecting)

        // 3. Live media-source telemetry drives localVad and zeroPcmFault.
        controller.handleEngineConnectionState(.connected)
        controller.processHealthTick(
            stats: VoiceEngineStatsSnapshot(
                rxAudioPkts500ms: 25, rxLossPermille: 0, concealedMs500ms: 0, rttMs: 40, receivedMediaNow: true,
                localAudioLevel: 0.15, localAudioEnergyDelta: 0.01, localAudioSamplesDurationDelta: 0.5,
                hasLocalAudioSourceStats: true
            ),
            nowMs: now + 500
        )
        XCTAssertTrue(router.localVad)
        XCTAssertFalse(router.zeroPcmFault)

        controller.processHealthTick(
            stats: VoiceEngineStatsSnapshot(
                rxAudioPkts500ms: 25, rxLossPermille: 0, concealedMs500ms: 0, rttMs: 40, receivedMediaNow: true,
                localAudioLevel: 0.0, localAudioEnergyDelta: 0.0, localAudioSamplesDurationDelta: 0.5,
                hasLocalAudioSourceStats: true
            ),
            nowMs: now + 1_000
        )
        XCTAssertFalse(router.localVad)
        XCTAssertTrue(router.zeroPcmFault)

        // 4. Mid-call ice_restart creates answer and updates fingerprint.
        let fp2 =
            "CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB"
        let restartOffer = CallSignalPayload.makeIceRestart(
            callID: call1,
            sdp: [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 \(fp2)",
                "a=rtpmap:111 opus/48000/2"
            ].joined(separator: "\r\n") + "\r\n",
            sentAtMs: now + 1_500
        )
        controller.handleIncomingSignal(restartOffer, from: env.alice, nowMs: now + 1_500)
        try await Task.sleep(for: .milliseconds(30))
        XCTAssertEqual(engine.iceRestartAnswersCreated, 1)

        // 5. switchToInstantClips emits silent instant_clip mode-switch signal.
        controller.switchToInstantClips()
        XCTAssertEqual(controller.activeCall?.state, .instantClips)
        let drafts = try env.bobVault.transaction { try env.bobVault.ids("draft") }
        let hasModeSwitch = try env.bobVault.transaction {
            try drafts.contains { id in
                guard let raw = try env.bobVault.get("draft", id),
                    let draft = try? JSONDecoder().decode(DraftChat.self, from: raw)
                else { return false }
                return draft.callSignal?.type == .instantClip && draft.silent == true
            }
        }
        XCTAssertTrue(hasModeSwitch)

        // 6. Local endActiveCall calls ONLY requestEndCall (never reportCallEnded).
        controller.endActiveCall(reason: .completed)
        XCTAssertEqual(callKit.requestedEnds, [call1])
        XCTAssertTrue(callKit.reportedEnds.isEmpty)

        // 7. providerDidReset immediately tears down active call without calling back into CallKit.
        callKit.requestedEnds.removeAll()
        callKit.reportedEnds.removeAll()
        let call2 = UUID()
        controller.handleIncomingSignal(
            .makeOffer(
                callID: call2,
                sdp: [
                    "v=0",
                    "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                    "a=ice-ufrag:ufrag1234",
                    "a=ice-pwd:password12345678901234",
                    "a=fingerprint:sha-256 \(fp1)",
                    "a=rtpmap:111 opus/48000/2"
                ].joined(separator: "\r\n") + "\r\n",
                sentAtMs: now
            ),
            from: env.alice,
            nowMs: now
        )
        let closesBefore = engine.closeCount
        callKit.onProviderDidReset?()
        XCTAssertNil(controller.activeCall)
        XCTAssertGreaterThan(engine.closeCount, closesBefore)
        XCTAssertTrue(callKit.requestedEnds.isEmpty)
        XCTAssertTrue(callKit.reportedEnds.isEmpty)

        // 8. Ring timeout tears down unanswered outgoing call with .missed.
        controller.ringTimeoutDuration = .milliseconds(60)
        try await controller.startOutgoingCall(peer: env.alice)
        let timedOutID = try XCTUnwrap(controller.activeCall?.callID)
        try await Task.sleep(for: .milliseconds(160))
        XCTAssertNil(controller.activeCall)
        XCTAssertEqual(controller.missedCallFollowUpPeer, env.alice)
        XCTAssertEqual(callKit.reportedEnds.last?.0, timedOutID)
        XCTAssertEqual(callKit.reportedEnds.last?.1, .missed)

        // 9. Identity change immediately terminates active call.
        controller.ringTimeoutDuration = .seconds(45)
        try await controller.startOutgoingCall(peer: env.alice)
        XCTAssertNotNil(controller.activeCall)
        try bobSession.recordIdentityChange(env.alice)
        XCTAssertNil(controller.activeCall)
    }

    func testPruneCallSignalsRemovesCompletedRowsWhileKeepingPendingHangup() throws {
        let env = try makePair(acceptOnBob: true)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let callID = UUID()
        let iceSignal = CallSignalPayload.makeIce(
            callID: callID,
            candidate: IceCandidatePayload(sdpMid: "0", sdpMLineIndex: 0, candidate: "candidate:1"),
            sentAtMs: now
        )
        let m1ID = UUID()
        let m1 = try env.aliceCore.queue(
            id: m1ID, peer: env.bob, text: iceSignal.fallbackText(), createdAt: now, now: now,
            silent: true, callSignal: iceSignal)
        try env.aliceCore.journal.applyStatus(m1ID, state: "delivered")

        let hangupSignal = CallSignalPayload.makeHangup(callID: callID, reason: .completed, sentAtMs: now + 100)
        let m2ID = UUID()
        _ = try env.aliceCore.queue(
            id: m2ID, peer: env.bob, text: hangupSignal.fallbackText(), createdAt: now + 100, now: now + 100,
            silent: true, callSignal: hangupSignal)

        // Receive m1 on Bob and ack its receipt -> becomes prunable!
        _ = try env.bobCore.receive(m1, now: now)
        try env.bobCore.journal.receiptAccepted(m1ID)

        // Alice prunes completed call signals: m1 (delivered) pruned, m2 (still pending hangup) kept!
        let prunedAlice = try env.aliceCore.journal.pruneCallSignals(forCallID: callID)
        XCTAssertEqual(prunedAlice, 1)
        XCTAssertNil(try env.aliceCore.journal.outgoing(m1ID))
        XCTAssertNotNil(try env.aliceCore.journal.outgoing(m2ID))
    }

    // MARK: - UX Update: Horizontal Swipe-to-Artifacts Policy

    func testArtifactSwipePolicyPreservesBackEdgeUnidirectionalReplyAndUntrustedLock() {
        // 1. Left edge (< 28pt) on Chat never begins paging (preserves NavigationStack pop-back).
        XCTAssertTrue(
            ConversationArtifactSwipePolicy.isInLeadingBackEdge(startWindowX: 20, windowWidth: 390, rtl: false))
        XCTAssertFalse(
            ConversationArtifactSwipePolicy.shouldBegin(
                enabled: true, currentPageIndex: 0, logicalVx: -500, vy: 0,
                inLeadingBackEdge: true, insideHorizontalScrollView: false
            )
        )
        // RTL leading edge is on the right side (>= width - 28).
        XCTAssertTrue(
            ConversationArtifactSwipePolicy.isInLeadingBackEdge(startWindowX: 370, windowWidth: 390, rtl: true))

        // 2. On Chat (page 0), swipe RIGHT (logicalVx > 0) is strictly ignored so unidirectional bubble reply wins!
        XCTAssertFalse(
            ConversationArtifactSwipePolicy.shouldBegin(
                enabled: true, currentPageIndex: 0, logicalVx: 600, vy: 0,
                inLeadingBackEdge: false, insideHorizontalScrollView: false
            )
        )

        // 3. On Chat (page 0), swipe LEFT (logicalVx < 0) begins and advances to Plans -> Media!
        XCTAssertTrue(
            ConversationArtifactSwipePolicy.shouldBegin(
                enabled: true, currentPageIndex: 0, logicalVx: -600, vy: 40,
                inLeadingBackEdge: false, insideHorizontalScrollView: false
            )
        )
        XCTAssertEqual(
            ConversationArtifactSwipePolicy.targetPageIndex(
                currentIndex: 0, logicalDx: -120, logicalVelocityX: -100, pageWidth: 390),
            1
        )
        XCTAssertEqual(
            ConversationArtifactSwipePolicy.targetPageIndex(
                currentIndex: 1, logicalDx: -20, logicalVelocityX: -500, pageWidth: 390),
            2
        )
        XCTAssertEqual(
            ConversationArtifactSwipePolicy.targetPageIndex(
                currentIndex: 2, logicalDx: 100, logicalVelocityX: 50, pageWidth: 390),
            1
        )

        // 4. Untrusted Message Requests (enabled == false) and horizontal chip strips never begin paging.
        XCTAssertFalse(
            ConversationArtifactSwipePolicy.shouldBegin(
                enabled: false, currentPageIndex: 0, logicalVx: -600, vy: 0,
                inLeadingBackEdge: false, insideHorizontalScrollView: false
            )
        )
        XCTAssertFalse(
            ConversationArtifactSwipePolicy.shouldBegin(
                enabled: true, currentPageIndex: 1, logicalVx: -600, vy: 0,
                inLeadingBackEdge: false, insideHorizontalScrollView: true
            )
        )
    }
}
