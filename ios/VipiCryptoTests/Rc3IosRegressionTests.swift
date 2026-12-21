import AVFoundation
import Foundation
import LibSignalClient
import UIKit
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

// MARK: - Thread-Safe URLProtocol Stub for RC3 NSE 404 Local-Vault Fallback Tests

private final class Rc3NSEURLProtocol: URLProtocol {
    struct StubResponse: Sendable {
        let statusCode: Int
        let body: Data
        let headers: [String: String]

        init(statusCode: Int, body: Data = Data(), headers: [String: String] = ["Content-Type": "application/json"]) {
            self.statusCode = statusCode
            self.body = body
            self.headers = headers
        }
    }

    final class State: @unchecked Sendable {
        private let lock = NSLock()
        private var handler: (@Sendable (URLRequest) -> StubResponse)?
        private var requests: [URLRequest] = []

        func reset(handler: (@Sendable (URLRequest) -> StubResponse)?) {
            lock.lock()
            self.handler = handler
            self.requests = []
            lock.unlock()
        }

        func handle(_ request: URLRequest) -> StubResponse {
            lock.lock()
            requests.append(request)
            let h = handler
            lock.unlock()
            return h?(request) ?? StubResponse(statusCode: 500)
        }

        func count() -> Int {
            lock.lock()
            defer { lock.unlock() }
            return requests.count
        }
    }

    static let state = State()

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let response = Self.state.handle(request)
        let url = request.url ?? NotificationServiceProcessor.defaultEndpoint
        if let http = HTTPURLResponse(
            url: url, statusCode: response.statusCode, httpVersion: "HTTP/1.1", headerFields: response.headers)
        {
            client?.urlProtocol(self, didReceive: http, cacheStoragePolicy: .notAllowed)
        }
        if !response.body.isEmpty {
            client?.urlProtocol(self, didLoad: response.body)
        }
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

// MARK: - RC3 iOS Hardware & Protocol Regression Suite

@MainActor
final class Rc3IosRegressionTests: XCTestCase {
    private static let vectorFpA =
        "dc:e8:2b:cf:11:22:33:44:55:66:77:88:99:aa:bb:cc:dd:ee:ff:00:01:02:03:04:05:06:07:08:09:0a:0b:0c"
    private static let vectorFpB =
        "C6:25:D3:1E:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:10:20:30:40:50:60:70:80:90:A0:B0:C0"
    private static let expectedVectorSasAB = "07:81:80:72"
    private static let vectorFpC =
        "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0"
    private static let vectorFpD =
        "0F:1E:2D:3C:4B:5A:69:78:87:96:A5:B4:C3:D2:E1:F0:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:01"
    private static let expectedVectorSasCD = "12:2B:20:7C"

    private func makeISO8601(_ ms: Int64) -> String {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000.0))
    }

    private func makeTempRoot(_ name: String) -> URL {
        FileManager.default.temporaryDirectory.appendingPathComponent(
            "vipi-rc3-\(name)-\(UUID().uuidString.lowercased())")
    }

    private func makeMockNSESessionFactory() -> @Sendable () -> URLSession {
        return {
            let config = URLSessionConfiguration.ephemeral
            config.protocolClasses = [Rc3NSEURLProtocol.self]
            config.httpShouldSetCookies = false
            config.urlCache = nil
            return URLSession(
                configuration: config,
                delegate: NotificationServiceRefuseRedirects(),
                delegateQueue: nil)
        }
    }

    private func makeAudioSdp(fingerprint: String) -> String {
        [
            "v=0",
            "o=- 1 1 IN IP4 127.0.0.1",
            "s=-",
            "t=0 0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "a=ice-ufrag:ufrag1234",
            "a=ice-pwd:password12345678901234",
            "a=fingerprint:sha-256 \(fingerprint)",
            "a=rtpmap:111 opus/48000/2",
            ""
        ].joined(separator: "\r\n")
    }

    // MARK: - Part 1: Groups v2 Undecryptable Broadcast Quarantine Before ACK & Replay (RC2_42H_WAKE_GV2)

    func testGroupsV2UndecryptableBroadcastQuarantinedBeforeAckAndReplayedOnEmptySyncPage() async throws {
        let root = makeTempRoot("gv2-quarantine-replay")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            try? FileManager.default.removeItem(at: root)
        }

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        // Establish pairwise Signal session Alice -> Bob for real SKDM delivery.
        let bobPub = try bob.core.keys.publication(now: now, count: 2)
        let reqID = UUID()
        let claimed = ClaimedKeys(
            request_id: reqID,
            user_id: bob.account,
            device_id: bob.deviceID,
            signal_device_id: 1,
            registration_id: bobPub.registration_id,
            identity_key: bobPub.identity_key,
            signed: bobPub.signed,
            one_time: bobPub.one_time[0])
        _ = try alice.core.keys.establish(peer: bob.account, requestID: reqID, response: claimed)

        let groupID = UUID()
        let snap = GroupSnapshot(
            id: groupID, title: "RC3 Wake Group", epoch: 1, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let v2Roster = GroupsV2Roster(
            groupID: groupID.uuidString.lowercased(), epoch: 1, revision: 1,
            members: [
                GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
            ])
        let seedPacket = BootstrapRosterPacket(
            groupID: v2Roster.canonicalGroupID, epoch: 1, revision: 1, keyGeneration: 1,
            maxMembers: 250, rosterHash: GroupsV2RosterHash.compute(roster: v2Roster),
            members: v2Roster.members)
        try alice.vault.transaction {
            _ = try alice.membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: alice.account, serverGroup: snap)
        }
        try bob.vault.transaction {
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: alice.account, serverGroup: snap)
        }
        try bob.store.save(snap)

        // Alice creates her real LibSignal Sender Key and encrypts RC2_42H_WAKE_GV2 BEFORE Bob has her SKDM.
        let ensured = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        let sealedSKDM = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 1, skdm: ensured.skdm, keyGeneration: ensured.meta.key_generation,
            recipients: [bob.member()])
        XCTAssertEqual(sealedSKDM.envelopes.count, 1)
        let skdmEnv = sealedSKDM.envelopes[0]

        let wakeMsgID = UUID()
        let wakePayload = GroupV2BroadcastPayload(
            messageID: wakeMsgID.uuidString.lowercased(),
            groupID: groupID.uuidString.lowercased(),
            senderID: alice.account.uuidString.lowercased(),
            senderDeviceID: alice.deviceID.uuidString.lowercased(),
            epoch: 1,
            membershipRevision: 1,
            createdAtMs: now + 10,
            text: "RC2_42H_WAKE_GV2")
        let encrypted = try alice.senderKeys.encryptBroadcast(
            try wakePayload.encode(), groupID: groupID, nowMs: now + 10)
        let broadcastItem: [String: Any] = [
            "seq": 1,
            "message_id": wakeMsgID.uuidString.lowercased(),
            "sender_id": alice.account.uuidString.lowercased(),
            "sender_device_id": alice.deviceID.uuidString.lowercased(),
            "epoch": 1,
            "kind": "message",
            "cipher_type": encrypted.cipherType,
            "ciphertext": encrypted.ciphertext.base64EncodedString(),
            "attachment_ids": [],
            "silent": false,
            "created_at": makeISO8601(now + 10),
            "expires_at": makeISO8601(now + 86_400_000)
        ]

        var serverLastAcked = 0
        var quarantinedAtExactAckMoment = false
        var ackCallCount = 0
        var skdmRequestedSenders: [String] = []
        let gidLower = groupID.uuidString.lowercased()
        let bobTransport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, query, body in
            if method == "GET" && path == "/v1/groups/\(gidLower)/broadcast" {
                let afterSeq = Int(query["after_seq"] ?? "0") ?? 0
                let items: [[String: Any]] = afterSeq < 1 ? [broadcastItem] : []
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower,
                        "latest_seq": 1,
                        "joined_seq": 0,
                        "last_acked_seq": serverLastAcked,
                        "messages": items,
                        "has_more": false
                    ])
            }
            if method == "POST" && path == "/v1/groups/\(gidLower)/broadcast/ack" {
                ackCallCount += 1
                let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                let seq = obj?["seq"] as? Int ?? 0
                serverLastAcked = max(serverLastAcked, seq)
                // CRITICAL INVARIANT: quarantine MUST ALREADY be persisted in SQLCipher BEFORE POST /ack!
                quarantinedAtExactAckMoment =
                    (try? bob.senderKeys.quarantinedBroadcasts(groupID: groupID))?.contains(where: {
                        $0.message_id == wakeMsgID
                    }) == true
                return try JSONSerialization.data(
                    withJSONObject: ["group_id": gidLower, "last_acked_seq": serverLastAcked])
            }
            if method == "POST" && path == "/v1/groups/\(gidLower)/skdm-request" {
                let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                skdmRequestedSenders = obj?["sender_user_ids"] as? [String] ?? []
                return try JSONSerialization.data(
                    withJSONObject: ["group_id": gidLower, "requested": skdmRequestedSenders])
            }
            throw GroupsFailure.invalidResponse
        }

        var committedMessages: [GroupMessage] = []
        let bobCoord = GroupsV2Coordinator(
            account: bob.account,
            api: GroupsAPI(transport: bobTransport, device: bob.core.device),
            store: bob.store,
            membership: bob.membership,
            core: bob.core,
            onCommitted: { committedMessages.append($0) })

        // 1. Bob syncs broadcasts BEFORE receiving Alice's SKDM -> quarantined & cursor held back + SKDM requested.
        let firstSync = try await bobCoord.syncBroadcasts(for: snap)
        XCTAssertTrue(firstSync.receivedMessages.isEmpty)
        XCTAssertEqual(ackCallCount, 0)
        XCTAssertEqual(serverLastAcked, 0)
        XCTAssertFalse(
            quarantinedAtExactAckMoment,
            "Undecryptable missingSenderKey message MUST NOT be ACKed past while within bounded cursor holdback")
        XCTAssertEqual(skdmRequestedSenders, [alice.account.uuidString.lowercased()])
        XCTAssertEqual(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).map(\.message_id), [wakeMsgID])

        // 2. Simulate cold-start race: Bob receives Alice's SKDM before group snapshot is in store (`group: nil`).
        try bob.vault.transaction { try bob.vault.remove("group-roster", gidLower) }
        let skdmIncoming = GroupIncoming(
            id: skdmEnv.id,
            sender_id: alice.account,
            sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID,
            created_at: makeISO8601(now + 20),
            cipher_type: skdmEnv.cipher_type,
            ciphertext: skdmEnv.ciphertext,
            group_id: groupID,
            group_epoch: 1,
            group_message_id: skdmEnv.id,
            group_kind: "skdm")
        let coldReplay = try bobCoord.receiveIncomingSKDM(skdmIncoming, group: nil)
        XCTAssertTrue(coldReplay.isEmpty, "Cold SKDM without snapshot installs key and preserves quarantine")
        XCTAssertEqual(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).map(\.message_id), [wakeMsgID])

        // 3. Subsequent syncBroadcasts decrypts seq 1, drains quarantine, and only THEN ACKs seq 1.
        try bob.store.save(snap)
        let secondSync = try await bobCoord.syncBroadcasts(for: snap)
        XCTAssertEqual(secondSync.receivedMessages.map(\.id), [wakeMsgID])
        XCTAssertEqual(secondSync.receivedMessages.first?.text, "RC2_42H_WAKE_GV2")
        XCTAssertEqual(ackCallCount, 1)
        XCTAssertEqual(serverLastAcked, 1)
        XCTAssertEqual(committedMessages.map(\.id), [wakeMsgID])
        XCTAssertEqual(try bob.store.message(groupID, id: wakeMsgID)?.text, "RC2_42H_WAKE_GV2")
        XCTAssertTrue(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).isEmpty)

        // 4. Repeat sync is 100% idempotent (zero duplicate deliveries).
        let thirdSync = try await bobCoord.syncBroadcasts(for: snap)
        XCTAssertTrue(thirdSync.receivedMessages.isEmpty)
        XCTAssertEqual(committedMessages.count, 1)
    }

    func testGroupsV2ImmediateQuarantineReplayOrderAndTtlPruning() throws {
        let root = makeTempRoot("gv2-order-ttl")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            try? FileManager.default.removeItem(at: root)
        }

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let bobPub = try bob.core.keys.publication(now: now, count: 2)
        let reqID = UUID()
        _ = try alice.core.keys.establish(
            peer: bob.account,
            requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bob.account, device_id: bob.deviceID, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))

        let groupID = UUID()
        let snap = GroupSnapshot(
            id: groupID, title: "Order Group", epoch: 1, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let v2Roster = GroupsV2Roster(
            groupID: groupID.uuidString.lowercased(), epoch: 1, revision: 1,
            members: [
                GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
            ])
        let seedPacket = BootstrapRosterPacket(
            groupID: v2Roster.canonicalGroupID, epoch: 1, revision: 1, keyGeneration: 1,
            maxMembers: 250, rosterHash: GroupsV2RosterHash.compute(roster: v2Roster),
            members: v2Roster.members)
        try alice.vault.transaction {
            _ = try alice.membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: alice.account, serverGroup: snap)
        }
        try bob.vault.transaction {
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: alice.account, serverGroup: snap)
        }
        try bob.store.save(snap)

        let ensured = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        let sealedSKDM = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 1, skdm: ensured.skdm, keyGeneration: ensured.meta.key_generation,
            recipients: [bob.member()])

        let m1ID = UUID(), m2ID = UUID()
        let enc1 = try alice.senderKeys.encryptBroadcast(
            try GroupV2BroadcastPayload(
                messageID: m1ID.uuidString.lowercased(), groupID: groupID.uuidString.lowercased(),
                senderID: alice.account.uuidString.lowercased(), senderDeviceID: alice.deviceID.uuidString.lowercased(),
                epoch: 1, membershipRevision: 1, createdAtMs: now + 10, text: "First"
            ).encode(),
            groupID: groupID, nowMs: now + 10)
        let enc2 = try alice.senderKeys.encryptBroadcast(
            try GroupV2BroadcastPayload(
                messageID: m2ID.uuidString.lowercased(), groupID: groupID.uuidString.lowercased(),
                senderID: alice.account.uuidString.lowercased(), senderDeviceID: alice.deviceID.uuidString.lowercased(),
                epoch: 1, membershipRevision: 1, createdAtMs: now + 20, text: "Second"
            ).encode(),
            groupID: groupID, nowMs: now + 20)

        let worker = GroupsV2CryptoWorker(
            account: bob.account, deviceID: bob.deviceID, store: bob.store,
            membership: bob.membership, senderKeys: bob.senderKeys)

        // Quarantine out of order (seq 2 before seq 1) + an aged-out (>7d) stale entry
        let item2 = GroupBroadcastItem(
            seq: 2, message_id: m2ID, sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 1, kind: "message", cipher_type: enc2.cipherType, ciphertext: enc2.ciphertext,
            created_at: makeISO8601(now + 20), expires_at: makeISO8601(now + 86_400_000))
        let item1 = GroupBroadcastItem(
            seq: 1, message_id: m1ID, sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 1, kind: "message", cipher_type: enc1.cipherType, ciphertext: enc1.ciphertext,
            created_at: makeISO8601(now + 10), expires_at: makeISO8601(now + 86_400_000))
        _ = try worker.processBroadcastPage(items: [item2, item1], group: snap, blockedSnapshot: [], nowMs: now + 25)

        let staleID = UUID()
        try bob.senderKeys.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 99, message_id: staleID, sender_id: alice.account,
                sender_device_id: alice.deviceID, epoch: 1, kind: "message", cipher_type: 7,
                ciphertext: Data(repeating: 0xAA, count: 40), attachment_ids: [], silent: false,
                created_at: makeISO8601(now - 9 * 86_400_000), expires_at: makeISO8601(now - 2 * 86_400_000),
                quarantined_at_ms: now - 8 * 86_400_000))

        // SKDM arrives -> immediate replay recovers [First, Second] in exact seq order AND prunes expired staleID!
        let skdmEnv = sealedSKDM.envelopes[0]
        let skdmIncoming = GroupIncoming(
            id: skdmEnv.id, sender_id: alice.account, sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 30),
            cipher_type: skdmEnv.cipher_type, ciphertext: skdmEnv.ciphertext,
            group_id: groupID, group_epoch: 1, group_message_id: skdmEnv.id, group_kind: "skdm")
        let recovered = try worker.receiveIncomingSKDM(skdmIncoming, group: snap, blockedSnapshot: [], nowMs: now + 35)
        XCTAssertEqual(recovered.map(\.text), ["First", "Second"])
        XCTAssertTrue(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).isEmpty)
    }

    // MARK: - Part 2: Symmetric 4-Byte Call DTLS SAS Across OFFER, ANSWER, and ICE_RESTART

    private final class FixedSdpVoiceEngine: VoiceCallMediaEngine {
        var offerSdp: String
        var answerSdp: String
        var restartAnswerSdp: String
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

        init(offerSdp: String, answerSdp: String, restartAnswerSdp: String) {
            self.offerSdp = offerSdp
            self.answerSdp = answerSdp
            self.restartAnswerSdp = restartAnswerSdp
        }

        func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
            _ = (iceServers, forceRelay)
            currentLocalSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: offerSdp)
            return offerSdp
        }
        func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws {
            _ = (iceServers, forceRelay)
            currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
        }
        func acceptIncomingAndCreateAnswer() async throws -> String {
            currentLocalSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: answerSdp)
            return answerSdp
        }
        func applyRemoteAnswer(sdp: String) async throws {
            currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
        }
        func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String {
            currentRemoteSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: sdp)
            currentLocalSdpFingerprint = SdpAudioPolicy.extractDtlsFingerprint(from: restartAnswerSdp)
            return restartAnswerSdp
        }
        func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String {
            _ = (packetLossPercent, spottyTier1)
            return offerSdp
        }
        func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async { _ = candidate }
        func setLocalAudioEnabled(_ enabled: Bool) { isLocalAudioEnabled = enabled }
        func setRemotePlayoutEnabled(_ enabled: Bool) { isRemotePlayoutEnabled = enabled }
        func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) { _ = (enableRed, spottyTier1) }
        func sendHealthPacket(_ packet: VipiHealthPacket) { _ = packet }
        func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool {
            _ = packet
            return true
        }
        func audioSessionDidActivate(_ session: AVAudioSession) { _ = session }
        func audioSessionDidDeactivate(_ session: AVAudioSession) { _ = session }
        func close() {}
    }

    private final class StubCallKit: CallKitManaging {
        var onStartOutgoing: ((UUID) -> Void)?
        var onAnswerCall: ((UUID) -> Void)?
        var onEndCall: ((UUID) -> Void)?
        var onSetMuted: ((UUID, Bool) -> Void)?
        var onProviderDidReset: (() -> Void)?
        var onAudioSessionActivated: ((AVAudioSession) -> Void)?
        var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?
        func reportIncomingCallSynchronously(
            callUUID: UUID, peerDisplayName: String, peerHandle: String,
            completion: @escaping @Sendable (Error?) -> Void
        ) {
            _ = (callUUID, peerDisplayName, peerHandle)
            completion(nil)
        }
        func updateIncomingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
            _ = (callUUID, peerDisplayName, peerHandle)
        }
        func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
            _ = (callUUID, peerDisplayName, peerHandle)
        }
        func reportOutgoingCallConnecting(callUUID: UUID) { _ = callUUID }
        func reportOutgoingCallConnected(callUUID: UUID) { _ = callUUID }
        func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
            _ = callUUID
            completion(nil)
        }
        func requestEndCall(callUUID: UUID) { _ = callUUID }
        func reportCallEnded(callUUID: UUID, reason: CallHangupReason) { _ = (callUUID, reason) }
        func requestSetMuted(callUUID: UUID, muted: Bool) { _ = (callUUID, muted) }
        func discardQueuedActions(for callUUID: UUID) { _ = callUUID }
    }

    private final class StubAudioRouter: CallAudioRouting {
        var currentRoute: CallAudioRoute = .earpiece
        var isSpeakerEnabled = false
        var localVad = false
        var zeroPcmFault = false
        var isNetworkTransitioning = false
        var isAudioSessionActiveForHealth = true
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
        func startInstantClipRecording() async throws {}
        func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)? { nil }
        func cancelInstantClipRecording() {}
        func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void) {
            _ = (data, rate)
            onFinish()
        }
        func stopInstantClipPlayback() {}
        func reconfigureForLiveCallAfterClips() {}
        func ingestMediaSourceTelemetry(
            audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
        ) {
            _ = (audioLevel, energyDelta, durationDelta, isMuted, nowMs)
        }
        func teardown() {}
    }

    private final class CallTurnMockTransport: ChatTransport {
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            _ = (method, body, device, query)
            let payload: [String: Any]
            if path == "/v1/calls/turn-credentials" {
                payload = ["ice_servers": [["urls": ["stun:stun.cloudflare.com:3478"]]], "ttl": 300]
            } else {
                payload = ["messages": [], "next_cursor": NSNull()]
            }
            return try JSONDecoder().decode(type, from: JSONSerialization.data(withJSONObject: payload))
        }
    }

    func testVoiceCallControllerSymmetricSasAcrossOfferAnswerAndIceRestart() async throws {
        let root = makeTempRoot("call-sas")
        let callerID = UUID(), calleeID = UUID()
        defer {
            KeychainStore.delete(account: "messages-" + callerID.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + calleeID.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
        }

        let callerVault = try MessageVault(account: callerID, directory: root)
        let calleeVault = try MessageVault(account: calleeID, directory: root)
        let callerCore = try MessagingCore(vault: callerVault)
        let calleeCore = try MessagingCore(vault: calleeVault)
        try callerVault.transaction { try MessageRequests.markAcceptedInTransaction(callerVault, peer: calleeID) }
        try calleeVault.transaction { try MessageRequests.markAcceptedInTransaction(calleeVault, peer: callerID) }

        let callerChat = try ChatSession(api: CallTurnMockTransport(), userID: callerID.uuidString)
        callerChat.profile = ChatProfile(id: callerID, username: "caller", display_name: "Caller")
        callerChat.vault = callerVault
        callerChat.core = callerCore
        callerChat.history = try ConversationHistory(vault: callerVault)
        callerChat.acceptedPeers = [calleeID]
        callerChat.ready = true

        let calleeChat = try ChatSession(api: CallTurnMockTransport(), userID: calleeID.uuidString)
        calleeChat.profile = ChatProfile(id: calleeID, username: "callee", display_name: "Callee")
        calleeChat.vault = calleeVault
        calleeChat.core = calleeCore
        calleeChat.history = try ConversationHistory(vault: calleeVault)
        calleeChat.acceptedPeers = [callerID]
        calleeChat.ready = true

        defer {
            try? callerChat.close()
            try? calleeChat.close()
        }

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let sdpA = makeAudioSdp(fingerprint: Self.vectorFpA)
        let sdpB = makeAudioSdp(fingerprint: Self.vectorFpB)
        let sdpC = makeAudioSdp(fingerprint: Self.vectorFpC)
        let sdpD = makeAudioSdp(fingerprint: Self.vectorFpD)

        let callerEngine = FixedSdpVoiceEngine(offerSdp: sdpA, answerSdp: sdpA, restartAnswerSdp: sdpC)
        let calleeEngine = FixedSdpVoiceEngine(offerSdp: sdpB, answerSdp: sdpB, restartAnswerSdp: sdpD)
        let caller = VoiceCallController(
            chat: callerChat, engine: callerEngine, callKit: StubCallKit(),
            audioRouter: StubAudioRouter(), clockMs: { now }, autoSync: false)
        let callee = VoiceCallController(
            chat: calleeChat, engine: calleeEngine, callKit: StubCallKit(),
            audioRouter: StubAudioRouter(), clockMs: { now }, autoSync: false)

        // 1. Caller sends OFFER -> pre-answer SAS shows caller's 4-byte prefix.
        try await caller.startOutgoingCall(peer: calleeID)
        let callID = try XCTUnwrap(caller.activeCall?.callID)
        XCTAssertEqual(caller.activeCall?.dtlsFingerprintPrefix, "DC:E8:2B:CF")

        // 2. Callee receives OFFER -> pre-answer SAS shows remote offer's 4-byte prefix.
        let offerPayload = CallSignalPayload(
            callID: callID.uuidString.lowercased(), type: .offer, sentAtMs: now, sdp: sdpA)
        callee.handleIncomingSignal(offerPayload, from: callerID, nowMs: now)
        XCTAssertEqual(callee.activeCall?.dtlsFingerprintPrefix, "DC:E8:2B:CF")

        // 3. Callee answers -> callee SAS immediately becomes canonical symmetric `07:81:80:72`!
        await callee.answerIncomingCallAsync()
        XCTAssertEqual(callee.activeCall?.dtlsFingerprintPrefix, Self.expectedVectorSasAB)

        // 4. Caller receives ANSWER -> caller SAS immediately becomes identical `07:81:80:72`!
        let answerPayload = CallSignalPayload(
            callID: callID.uuidString.lowercased(), type: .answer, sentAtMs: now + 10, sdp: sdpB)
        caller.handleIncomingSignal(answerPayload, from: calleeID, nowMs: now + 10)
        XCTAssertEqual(caller.activeCall?.dtlsFingerprintPrefix, Self.expectedVectorSasAB)
        XCTAssertEqual(caller.activeCall?.dtlsFingerprintPrefix, callee.activeCall?.dtlsFingerprintPrefix)

        // 5. Remote ICE_RESTART with new DTLS fingerprints (C, D) updates symmetric SAS to `12:2B:20:7C`!
        callee.handleEngineConnectionState(.connected)
        let restartPayload = CallSignalPayload(
            callID: callID.uuidString.lowercased(), type: .iceRestart, sentAtMs: now + 50, sdp: sdpC)
        callee.handleIncomingSignal(restartPayload, from: callerID, nowMs: now + 50)
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(callee.activeCall?.dtlsFingerprintPrefix, Self.expectedVectorSasCD)

        caller.close()
        callee.close()
    }

    // MARK: - Part 3: Push Zero-Drop Fixes (P1-6, P1-9, P1-10, P2)

    private final class PushSelfHealMockTransport: ChatTransport {
        var pushRegisteredReply: Bool? = false
        var voipPushRegisteredReply: Bool? = true
        var putPushCount = 0
        var putVoipPushCount = 0
        var lastPushToken: String?
        var lastVoipPushToken: String?
        var recordedMeDevices: [DeviceCredential?] = []
        var accountID: UUID = UUID()

        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            _ = query
            if method == "GET" && path == "/v1/me" {
                recordedMeDevices.append(device)
                var dict: [String: Any] = [
                    "id": accountID.uuidString.lowercased(),
                    "username": "push_qa",
                    "display_name": "Push QA",
                    "group_protocol_version": 2
                ]
                // Mirror live backend contract: `push_registered` & `voip_push_registered` are only
                // authoritative when `X-Vipi-Device-ID` (`device != nil`) is attached.
                if device != nil {
                    if let pushRegisteredReply {
                        dict["push_registered"] = pushRegisteredReply
                    }
                    if let voipPushRegisteredReply {
                        dict["voip_push_registered"] = voipPushRegisteredReply
                    }
                }
                return try JSONDecoder().decode(type, from: JSONSerialization.data(withJSONObject: dict))
            }
            if method == "PUT" && path == "/v1/devices/push" {
                if let body, let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any] {
                    if (obj["provider"] as? String) == "apns_voip" {
                        putVoipPushCount += 1
                        lastVoipPushToken = obj["token"] as? String
                    } else {
                        putPushCount += 1
                        lastPushToken = obj["token"] as? String
                    }
                } else {
                    putPushCount += 1
                }
                return try JSONDecoder().decode(type, from: Data(#"{"registered":true}"#.utf8))
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
    }

    func testP1_6PushRegisteredFalseTriggersImmediateThrottledSelfHealAndBackwardCompatDecode() async throws {
        // 1. Decode `push_registered` & `voip_push_registered`: false, true, and omitted.
        let id = UUID().uuidString.lowercased()
        let falseProfile = try JSONDecoder().decode(
            AuthenticatedChatProfile.self,
            from: Data(
                #"{"id":"\#(id)","username":"u1","display_name":"U1","push_registered":false,"voip_push_registered":false}"#
                    .utf8))
        XCTAssertEqual(falseProfile.pushRegistered, false)
        XCTAssertEqual(falseProfile.voipPushRegistered, false)
        let trueProfile = try JSONDecoder().decode(
            AuthenticatedChatProfile.self,
            from: Data(
                #"{"id":"\#(id)","username":"u1","display_name":"U1","push_registered":true,"voip_push_registered":true}"#
                    .utf8))
        XCTAssertEqual(trueProfile.pushRegistered, true)
        XCTAssertEqual(trueProfile.voipPushRegistered, true)
        let omittedProfile = try JSONDecoder().decode(
            AuthenticatedChatProfile.self,
            from: Data(#"{"id":"\#(id)","username":"u1","display_name":"U1"}"#.utf8))
        XCTAssertNil(omittedProfile.pushRegistered)
        XCTAssertNil(omittedProfile.voipPushRegistered)

        // 2. Real ChatSession + isolated PushNotifications & PushKitBridge instances with cached tokens.
        let root = makeTempRoot("push-self-heal")
        let account = UUID()
        defer {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
        }
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let transport = PushSelfHealMockTransport()
        transport.accountID = account
        let chat = try ChatSession(api: transport, userID: account.uuidString)
        chat.profile = ChatProfile(id: account, username: "push_qa", display_name: "Push QA")
        chat.vault = vault
        chat.core = core
        chat.ready = true
        defer { try? chat.close() }

        var fakeUptime: TimeInterval = 1_000
        var remoteRegisterCalls = 0
        var authStatus: UNAuthorizationStatus = .authorized
        let push = PushNotifications(
            notificationSettingsProvider: { NotificationSettingsSnapshot(authorizationStatus: authStatus) },
            registerRemoteNotificationsHandler: { remoteRegisterCalls += 1 },
            pushEnvironmentProvider: { "production" },
            uptimeProvider: { fakeUptime })
        let voip = PushKitBridge(
            callKit: CallKitBridge.shared,
            pushEnvironmentProvider: { "production" },
            uptimeProvider: { fakeUptime })
        await push.attach(chat)
        await voip.attach(chat, allowRegistration: true)
        let voipToken = String(repeating: "ab", count: 32)
        push.receivedToken(Data([0xDE, 0xAD, 0xBE, 0xEF]))
        voip.receivedVoipToken(voipToken)
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(transport.putPushCount, 1)
        XCTAssertEqual(transport.putVoipPushCount, 1)
        XCTAssertEqual(push.registeredTokenForTesting, "deadbeef")
        XCTAssertEqual(voip.registeredToken, voipToken)

        // Server returns `push_registered: false` & `voip_push_registered: false` -> BOTH re-register & send device!
        transport.pushRegisteredReply = false
        transport.voipPushRegisteredReply = false
        await chat.verifyServerPushRegistration(notifications: push, voip: voip)
        XCTAssertEqual(
            transport.recordedMeDevices.last??.id, core.device.id, "GET /v1/me MUST attach device credential")
        XCTAssertEqual(transport.putPushCount, 2, "push_registered == false must re-register immediately")
        XCTAssertEqual(transport.putVoipPushCount, 2, "voip_push_registered == false must re-register immediately")
        XCTAssertEqual(push.registeredTokenForTesting, "deadbeef")
        XCTAssertEqual(voip.registeredToken, voipToken)
        XCTAssertGreaterThanOrEqual(remoteRegisterCalls, 2)

        // Within 60s throttle window -> clears cached tokens but does NOT spin-loop PUT!
        fakeUptime += 15
        await chat.verifyServerPushRegistration(notifications: push, voip: voip)
        XCTAssertEqual(transport.putPushCount, 2, "60s retry throttle must prevent alert spin-looping")
        XCTAssertEqual(transport.putVoipPushCount, 2, "60s retry throttle must prevent VoIP spin-looping")
        XCTAssertNil(push.registeredTokenForTesting)
        XCTAssertNil(voip.registeredToken)

        // After 60s throttle expires -> both re-register cleanly!
        fakeUptime += 61
        await chat.verifyServerPushRegistration(notifications: push, voip: voip)
        XCTAssertEqual(transport.putPushCount, 3, "Self-heal must resume after 60s throttle elapses")
        XCTAssertEqual(transport.putVoipPushCount, 3, "VoIP self-heal must resume after 60s throttle elapses")
        XCTAssertEqual(push.registeredTokenForTesting, "deadbeef")
        XCTAssertEqual(voip.registeredToken, voipToken)

        // When OS authorization is denied -> never triggers alert registration!
        fakeUptime += 120
        authStatus = .denied
        let deniedPush = PushNotifications(
            notificationSettingsProvider: { NotificationSettingsSnapshot(authorizationStatus: .denied) },
            registerRemoteNotificationsHandler: { XCTFail("Must not register when OS auth denied") },
            pushEnvironmentProvider: { "production" },
            uptimeProvider: { fakeUptime })
        let healedDenied = await deniedPush.recoverRetiredRegistration(for: chat)
        XCTAssertFalse(healedDenied)
    }

    func testP1_10WillPresentInInactiveStateAndPublishGuardsChatReady() async throws {
        // 1. VipiAppDelegate.willPresent suppresses ONLY in `.active`, shows `[.banner, .sound]` in `.inactive`/`.background`.
        var syncCount = 0
        var state: UIApplication.State = .active
        let delegate = VipiAppDelegate(
            backgroundInboxSync: {
                syncCount += 1
                return .newData
            },
            applicationStateProvider: { state })

        let activeOptions = await delegate.presentForegroundNotification(kind: "inbox_changed")
        XCTAssertEqual(activeOptions, [], "Active focused foreground suppresses duplicate alert")

        state = .inactive
        let inactiveOptions = await delegate.presentForegroundNotification(kind: "inbox_changed")
        XCTAssertEqual(
            inactiveOptions, [.banner, .sound],
            "Foreground `.inactive` overlay must present banner + sound")

        state = .background
        let backgroundOptions = await delegate.presentForegroundNotification(kind: "inbox_changed")
        XCTAssertEqual(backgroundOptions, [.banner, .sound])
        XCTAssertEqual(syncCount, 3)

        // Reminder notifications still show even in `.active`.
        state = .active
        let reminderOptions = await delegate.presentForegroundNotification(
            kind: MessageReminderScheduler.notificationKind)
        XCTAssertEqual(reminderOptions, [.banner, .sound])

        // 2. PushNotifications.publish() guards `chat.ready` so returning from Settings never sets spurious notice.
        let transport = PushSelfHealMockTransport()
        let notReadyChat = try ChatSession(api: transport, userID: UUID().uuidString)
        notReadyChat.ready = false
        let push = PushNotifications(
            notificationSettingsProvider: { NotificationSettingsSnapshot(authorizationStatus: .authorized) },
            registerRemoteNotificationsHandler: {},
            pushEnvironmentProvider: { "production" })
        await push.attach(notReadyChat)
        push.receivedToken(Data([0x01, 0x02, 0x03, 0x04]))
        await push.publish()
        XCTAssertEqual(transport.putPushCount, 0, "publish() must not call registerPush while chat.ready == false")
        XCTAssertNil(push.notice, "publish() must not show spurious device_not_ready error notice")
    }

    func testP1_9NseHttp404LocalVaultFallbackAndP2CaptionlessMediaAndClockSkew() async throws {
        let root = makeTempRoot("nse-404-p2")
        let aliceID = UUID(), bobID = UUID(), strangerID = UUID(), skewID = UUID()
        defer {
            Rc3NSEURLProtocol.state.reset(handler: nil)
            for id in [aliceID, bobID, strangerID, skewID] {
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            }
            try? FileManager.default.removeItem(at: root)
        }

        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let aliceVault = try MessageVault(account: aliceID, directory: root)
        let strangerVault = try MessageVault(account: strangerID, directory: root)
        let skewVault = try MessageVault(account: skewID, directory: root)
        let bobVault = try MessageVault(account: bobID, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault)
        let strangerCore = try MessagingCore(vault: strangerVault)
        let skewCore = try MessagingCore(vault: skewVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let bobHistory = try ConversationHistory(vault: bobVault)
        let consent = NotificationConsent(now: Date(timeIntervalSince1970: Double(nowMs) / 1000.0))
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: aliceID)
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: skewID)
            let contactData = try JSONSerialization.data(withJSONObject: ["display_name": "Alice"])
            try bobVault.put("contact", aliceID.uuidString.lowercased(), contactData)
            let skewContactData = try JSONSerialization.data(withJSONObject: ["display_name": "SkewPeer"])
            try bobVault.put("contact", skewID.uuidString.lowercased(), skewContactData)
        }
        let grant = NotificationGrant(
            account: bobID,
            epoch: consent.epoch,
            key: try XCTUnwrap(KeychainStore.read(account: "messages-" + bobID.uuidString.lowercased())))

        let bobPub = try bobCore.keys.publication(now: nowMs, count: 4)
        for (idx, senderCore) in [aliceCore, strangerCore, skewCore].enumerated() {
            let req = UUID()
            _ = try senderCore.keys.establish(
                peer: bobID,
                requestID: req,
                response: ClaimedKeys(
                    request_id: req, user_id: bobID, device_id: bobCore.device.id, signal_device_id: 1,
                    registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                    signed: bobPub.signed, one_time: bobPub.one_time[idx]))
        }

        // --- P1-9 Case A: Main app already synced & saved Alice's message; NSE gets HTTP 404 -> local vault fallback! ---
        let syncedRouted = try aliceCore.queue(
            id: UUID(), peer: bobID, text: "Already synced by main app", createdAt: nowMs, now: nowMs)
        let syncedWire = RoutedMessage.Received(
            id: syncedRouted.envelope.id, sender_id: aliceID, sender_device_id: aliceCore.device.id,
            recipient_device_id: bobCore.device.id, created_at: makeISO8601(nowMs),
            cipher_type: syncedRouted.envelope.type, ciphertext: syncedRouted.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        _ = try bobCore.receiveIncoming(syncedWire, account: bobID, now: nowMs)

        Rc3NSEURLProtocol.state.reset { _ in
            Rc3NSEURLProtocol.StubResponse(statusCode: 404, body: Data(#"{"error":"not_found"}"#.utf8))
        }
        let processor = NotificationServiceProcessor(
            sessionFactory: makeMockNSESessionFactory(),
            grantProvider: { grant },
            rootProvider: { root },
            nowMs: { nowMs + 1_000 })

        let reqContent = UNMutableNotificationContent()
        reqContent.title = "Vipi"
        reqContent.body = "You have a new message."
        reqContent.sound = .default
        reqContent.userInfo = ["kind": "inbox_changed", "preview": String(repeating: "t", count: 100)]
        let request = UNNotificationRequest(identifier: UUID().uuidString, content: reqContent, trigger: nil)
        struct DeliveredSnapshot: Sendable {
            let title: String
            let body: String
            let localMessage: String?
        }
        func deliver(_ req: UNNotificationRequest) async -> DeliveredSnapshot {
            await withCheckedContinuation { cont in
                processor.didReceive(req) { content in
                    cont.resume(
                        returning: DeliveredSnapshot(
                            title: content.title,
                            body: content.body,
                            localMessage: content.userInfo["local_message"] as? String))
                }
            }
        }

        let delivered404 = await deliver(request)
        XCTAssertEqual(delivered404.title, "Alice")
        XCTAssertEqual(delivered404.body, "Already synced by main app")
        XCTAssertEqual(delivered404.localMessage, syncedRouted.envelope.id.uuidString)

        // --- P1-9 Case B: Untrusted stranger already in vault + HTTP 404 -> hides content ("New message request")! ---
        try bobHistory.markRead(aliceID)
        let strangerRouted = try strangerCore.queue(
            id: UUID(), peer: bobID, text: "Secret untrusted text", createdAt: nowMs + 2_000, now: nowMs + 2_000)
        let strangerWire = RoutedMessage.Received(
            id: strangerRouted.envelope.id, sender_id: strangerID, sender_device_id: strangerCore.device.id,
            recipient_device_id: bobCore.device.id, created_at: makeISO8601(nowMs + 2_000),
            cipher_type: strangerRouted.envelope.type, ciphertext: strangerRouted.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        _ = try bobCore.receiveIncoming(strangerWire, account: bobID, now: nowMs + 2_000)
        let deliveredUntrusted404 = await deliver(request)
        XCTAssertEqual(deliveredUntrusted404.title, String(localized: "Vipi"))
        XCTAssertEqual(deliveredUntrusted404.body, String(localized: "New message request"))
        XCTAssertNotEqual(deliveredUntrusted404.body, "Secret untrusted text")

        // --- P1-9 Case C: Already-read message + HTTP 404 -> falls back cleanly to generic alert! ---
        try bobHistory.markRead(strangerID)
        let deliveredGeneric404 = await deliver(request)
        XCTAssertEqual(deliveredGeneric404.title, "Vipi")
        XCTAssertEqual(deliveredGeneric404.body, "You have a new message.")

        // --- P2: Captionless media DM labels (Photo, Voice message, Video) + untrusted hiding + clock-skew consent ---
        let extVault = try MessageVault(account: bobID, directory: root, previewKey: grant.key)
        defer { try? extVault.close() }

        func makeAttachment(_ kind: AttachmentKind) -> AttachmentManifest {
            let part = MediaPart(
                blobID: UUID().uuidString.lowercased(), role: "original",
                plaintextBytes: 128, ciphertextBytes: 156,
                ciphertextSHA256: String(repeating: "a", count: 64))
            let (filename, contentType, duration): (String, String, Int?) = {
                switch kind {
                case .photo: return ("photo.jpg", "image/jpeg", nil)
                case .voice: return ("voice.m4a", "audio/mp4", 1_500)
                case .video: return ("video.mp4", "video/mp4", 2_500)
                case .file: return ("doc.pdf", "application/pdf", nil)
                }
            }()
            return AttachmentManifest(
                version: 1, id: UUID().uuidString.lowercased(), kind: kind,
                key: Data(repeating: 9, count: 32), original: part, thumbnail: nil,
                filename: filename, contentType: contentType,
                width: kind == .photo ? 640 : nil, height: kind == .photo ? 480 : nil,
                durationMillis: duration)
        }

        func encryptCaptionlessMedia(
            from senderCore: MessagingCore, vault senderVault: MessageVault, senderID: UUID,
            attachment: AttachmentManifest, createdAt ts: Int64
        ) throws -> RoutedMessage.Received {
            let msgID = UUID()
            let payload = ChatPayload(
                version: 1, id: msgID.uuidString.lowercased(), sender: senderID.uuidString.lowercased(),
                recipient: bobID.uuidString.lowercased(), createdAt: ts, text: "",
                attachments: [attachment])
            let clear = try JSONEncoder().encode(payload)
            let encrypted: CiphertextMessage = try senderVault.transaction {
                let remoteAddr = try ProtocolAddress(name: bobID.uuidString.lowercased(), deviceId: 1)
                let localAddr = try ProtocolAddress(name: senderID.uuidString.lowercased(), deviceId: 1)
                return try signalEncrypt(
                    message: clear, for: remoteAddr, localAddress: localAddr,
                    sessionStore: senderCore.store, identityStore: senderCore.store, context: NullContext())
            }
            return RoutedMessage.Received(
                id: msgID, sender_id: senderID, sender_device_id: senderCore.device.id,
                recipient_device_id: bobCore.device.id, created_at: makeISO8601(ts),
                cipher_type: Int(encrypted.messageType.rawValue), ciphertext: encrypted.serialize(),
                group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        }

        let mediaCases: [(AttachmentKind, String)] = [
            (.photo, String(localized: "Photo")),
            (.voice, String(localized: "Voice message")),
            (.video, String(localized: "Video")),
            (.file, String(localized: "Attachment"))
        ]
        for (offset, (kind, expectedLabel)) in mediaCases.enumerated() {
            let ts = nowMs + Int64(10_000 + offset * 1_000)
            let wire = try encryptCaptionlessMedia(
                from: aliceCore, vault: aliceVault, senderID: aliceID,
                attachment: makeAttachment(kind), createdAt: ts)
            let env = NotificationEnvelope(
                id: wire.id, peer: aliceID, display_name: "Alice", accepted_at: Double(ts) / 1000.0, messages: [wire])
            let card = try env.preview(grant: grant, vault: extVault, device: bobCore.device) { grant }
            XCTAssertEqual(card.sender, "Alice")
            XCTAssertEqual(card.body, expectedLabel)
            XCTAssertNil(card.immersion)
        }

        // Captionless photo from untrusted stranger MUST still hide content!
        let untrustedPhotoTs = nowMs + 20_000
        let untrustedPhotoWire = try encryptCaptionlessMedia(
            from: strangerCore, vault: strangerVault, senderID: strangerID,
            attachment: makeAttachment(.photo), createdAt: untrustedPhotoTs)
        let untrustedEnv = NotificationEnvelope(
            id: untrustedPhotoWire.id, peer: strangerID, display_name: "Stranger",
            accepted_at: Double(untrustedPhotoTs) / 1000.0, messages: [untrustedPhotoWire])
        let untrustedCard = try untrustedEnv.preview(grant: grant, vault: extVault, device: bobCore.device) { grant }
        XCTAssertEqual(untrustedCard.sender, String(localized: "Vipi"))
        XCTAssertEqual(untrustedCard.body, String(localized: "New message request"))

        // Clock-skew safe consent: use a fresh trusted peer thread so `accepted_at = consent.since - 30.0`
        // is not ordered behind Alice's earlier media DM (`nowMs + 13_000`), verifying 30s skew succeeds
        // while 180s behind (genuinely pre-consent) fails closed!
        let skewTs = nowMs + 30_000
        let skewRouted = try skewCore.queue(
            id: UUID(), peer: bobID, text: "Modest clock skew OK", createdAt: skewTs, now: skewTs)
        let skewWire = RoutedMessage.Received(
            id: skewRouted.envelope.id, sender_id: skewID, sender_device_id: skewCore.device.id,
            recipient_device_id: bobCore.device.id, created_at: makeISO8601(skewTs),
            cipher_type: skewRouted.envelope.type, ciphertext: skewRouted.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let modestSkewEnv = NotificationEnvelope(
            id: skewWire.id, peer: skewID, display_name: "SkewPeer",
            accepted_at: consent.since - 30.0, messages: [skewWire])
        let skewCard = try modestSkewEnv.preview(grant: grant, vault: extVault, device: bobCore.device) { grant }
        XCTAssertEqual(skewCard.body, "Modest clock skew OK")

        let preConsentTs = nowMs + 31_000
        let preRouted = try skewCore.queue(
            id: UUID(), peer: bobID, text: "Genuine pre-consent", createdAt: preConsentTs, now: preConsentTs)
        let preWire = RoutedMessage.Received(
            id: preRouted.envelope.id, sender_id: skewID, sender_device_id: skewCore.device.id,
            recipient_device_id: bobCore.device.id, created_at: makeISO8601(preConsentTs),
            cipher_type: preRouted.envelope.type, ciphertext: preRouted.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let preConsentEnv = NotificationEnvelope(
            id: preWire.id, peer: skewID, display_name: "SkewPeer",
            accepted_at: consent.since - 180.0, messages: [preWire])
        XCTAssertThrowsError(try preConsentEnv.preview(grant: grant, vault: extVault, device: bobCore.device) { grant })
    }

    // MARK: - Part 4: TTS / Word-Timing / Audio-Scheduling Fixes (Bugs 1–5 + Piper VITS Cap Parity)

    func testBug1UnderrunClockRebaseAndBug2FormatRebuildResetOnRealAudioEngine() async throws {
        // Pure boundary checks for `rebasedScheduledFrames`.
        XCTAssertEqual(
            SpeechPlayback.rebasedScheduledFrames(
                scheduledFrames: 4_800, liveSampleTime: 9_600, isPlaying: true, hasScheduledBuffers: false),
            9_600,
            "Underrun rebase must advance scheduledFrames to liveSampleTime when node is playing with empty queue")
        XCTAssertEqual(
            SpeechPlayback.rebasedScheduledFrames(
                scheduledFrames: 4_800, liveSampleTime: 2_400, isPlaying: true, hasScheduledBuffers: true),
            4_800,
            "Must NOT rebase during active playback when live clock is still behind scheduledFrames")
        XCTAssertEqual(
            SpeechPlayback.rebasedScheduledFrames(
                scheduledFrames: 4_800, liveSampleTime: 9_600, isPlaying: true, hasScheduledBuffers: true),
            9_600,
            "Must rebase when render clock has already passed scheduledFrames behind AVAudioUnitTimePitch")
        XCTAssertEqual(
            SpeechPlayback.rebasedScheduledFrames(
                scheduledFrames: 4_800, liveSampleTime: 9_600, isPlaying: false, hasScheduledBuffers: false),
            4_800,
            "Must NOT rebase when node is not playing")

        // Real AVAudioEngine + AVAudioPlayerNode on hardware: schedule 24 kHz Chunk 1, wait past underrun,
        // schedule 24 kHz Chunk 2 -> verify rebase; then schedule 22_050 Hz Chunk 3 -> verify format rebuild resets!
        let playback = SpeechPlayback()
        defer { playback.close() }
        VoiceAudioHandoff.claim(playback) { playback.stop() }
        let msg = "rc3-audio-engine-test"
        let spoken = "Alpha Beta Gamma" as NSString

        let chunk1Samples = [Float](repeating: 0, count: 1_200)  // 50 ms @ 24 kHz
        let chunk1 = RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"), milliseconds: 50, sampleRate: 24_000, channels: 1,
            marks: [SpeechMark(start: 0, length: 5, byteSampleOffset: 0)],
            pcm: BufferedPCM(sampleRate: 24_000, channels: 1, samples: chunk1Samples))
        try playback.scheduleAudioChunk(
            audio: chunk1, chunkLength: 6, textOffset: 0, spokenText: spoken,
            pauseBetweenSpans: false, pauseOffsets: [], selectedRate: 1.0, message: msg, request: playback.epoch)
        XCTAssertEqual(playback.scheduledFrames, 1_200)

        // Wait long enough for 50 ms buffer to play out and enter underrun (player stays playing, scheduled empty).
        try await Task.sleep(for: .milliseconds(220))
        let chunk2 = RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"), milliseconds: 50, sampleRate: 24_000, channels: 1,
            marks: [SpeechMark(start: 0, length: 4, byteSampleOffset: 0)],
            pcm: BufferedPCM(sampleRate: 24_000, channels: 1, samples: chunk1Samples))
        let liveBeforeChunk2 =
            playback.player?.lastRenderTime.flatMap { playback.player?.playerTime(forNodeTime: $0)?.sampleTime } ?? 0
        try playback.scheduleAudioChunk(
            audio: chunk2, chunkLength: 5, textOffset: 6, spokenText: spoken,
            pauseBetweenSpans: false, pauseOffsets: [], selectedRate: 1.0, message: msg, request: playback.epoch)
        let betaWord = try XCTUnwrap(playback.timedWords.first { $0.text == "Beta" })
        XCTAssertGreaterThanOrEqual(
            betaWord.start, liveBeforeChunk2,
            "Chunk 2 highlight start must be rebased to >= live player sample time after underrun")

        // Bug 2: Scheduling a different sample rate (22,050 Hz) rebuilds AVAudioEngine AND resets scheduledFrames + timedWords!
        let chunk3 = RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"), milliseconds: 50, sampleRate: 22_050, channels: 1,
            marks: [SpeechMark(start: 0, length: 5, byteSampleOffset: 0)],
            pcm: BufferedPCM(sampleRate: 22_050, channels: 1, samples: [Float](repeating: 0, count: 1_102)))
        try playback.scheduleAudioChunk(
            audio: chunk3, chunkLength: 5, textOffset: 11, spokenText: spoken,
            pauseBetweenSpans: false, pauseOffsets: [], selectedRate: 1.0, message: msg, request: playback.epoch)
        XCTAssertEqual(
            playback.timedWords.map(\.text), ["Gamma"],
            "Format rebuild must clear prior Chunk 1/2 timedWords")
        XCTAssertEqual(playback.timedWords.first?.start, 0, "Format rebuild must reset scheduledFrames to 0")
        XCTAssertEqual(playback.scheduledFrames, 1_102)
    }

    func testBug2DirectNeuralCanonical24kHzAndPerSpanLanguage() async throws {
        let playback = SpeechPlayback()
        defer { playback.close() }

        final class Recorder: @unchecked Sendable {
            private let lock = NSLock()
            var calls: [(text: String, language: String)] = []
            func append(_ text: String, _ language: String) {
                lock.lock()
                calls.append((text, language))
                lock.unlock()
            }
        }
        let recorder = Recorder()
        playback.directNeuralRenderer = { text, language in
            recorder.append(text, language)
            let rate: Double = language == "es" ? 16_000 : 22_050
            let frames = Int(rate * 0.30)
            var samples = [Float](repeating: 0, count: frames)
            for i in (frames / 6)..<(frames * 5 / 6) {
                samples[i] = 0.25 * sin(Float(i) * 0.1)
            }
            return RenderedSpeech(
                file: URL(fileURLWithPath: "/dev/null"),
                milliseconds: 300,
                sampleRate: rate,
                channels: 1,
                marks: [
                    SpeechMark(
                        start: 0, length: text.trimmingCharacters(in: .whitespaces).utf16.count,
                        byteSampleOffset: 0, source: SpeechMark.syntheticEstimateSource)
                ],
                pcm: BufferedPCM(sampleRate: rate, channels: 1, samples: samples))
        }

        let rendered = try await playback.renderDirectNeuralChunk([("Hello ", "en"), ("hola", "es")])
        XCTAssertEqual(recorder.calls.map(\.language), ["en", "es"], "Each span must render in its own language")
        XCTAssertEqual(rendered.sampleRate, 24_000, "Direct neural chunk must resample to canonical 24 kHz")
        XCTAssertEqual(rendered.channels, 1)
        XCTAssertEqual(rendered.pcm?.sampleRate, 24_000)
        XCTAssertEqual(rendered.marks.count, 2)
        XCTAssertEqual(rendered.marks[0].start, 0)
        XCTAssertEqual(rendered.marks[0].length, 5)
        XCTAssertEqual(rendered.marks[1].start, 6)
        XCTAssertEqual(rendered.marks[1].length, 4)
        XCTAssertGreaterThan(rendered.marks[1].byteSampleOffset, rendered.marks[0].byteSampleOffset)
    }

    func testBug3SpeechFileWriterInt16MarkScalingBothUrlPathsAndFormatValidation() async throws {
        let root = makeTempRoot("speech-writer")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }

        let int16Format = try XCTUnwrap(
            AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 22_050, channels: 1, interleaved: false))
        let float32Format = try XCTUnwrap(
            AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: 22_050, channels: 1, interleaved: false))
        let interleavedInt16Stereo = try XCTUnwrap(
            AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 22_050, channels: 2, interleaved: true))
        let nonInterleavedInt16Stereo = try XCTUnwrap(
            AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 22_050, channels: 2, interleaved: false))

        func makeBuffer(format: AVAudioFormat, frames: AVAudioFrameCount) throws -> AVAudioPCMBuffer {
            let buf = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: max(1, frames)))
            buf.frameLength = frames
            if frames > 0, let int16 = buf.int16ChannelData {
                for i in 0..<Int(frames) { int16[0][i] = 1000 }
            } else if frames > 0, let flt = buf.floatChannelData {
                for i in 0..<Int(frames) { flt[0][i] = 0.1 }
            }
            return buf
        }

        let marker = AVSpeechSynthesisMarker(wordRange: NSRange(location: 0, length: 5), atByteSampleOffset: 2_000)

        // 1. url == nil path with Int16 (2 bytes/frame) -> byteSampleOffset 2000 (frame 1000) rescales to 4000!
        let memRendered: RenderedSpeech = try await withCheckedThrowingContinuation { cont in
            let writer = SpeechFileWriter(url: nil, continuation: cont)
            do {
                writer.acceptMarkers([marker])
                writer.accept(try makeBuffer(format: int16Format, frames: 2_000))
                writer.accept(try makeBuffer(format: int16Format, frames: 0))
            } catch {
                writer.fail(error)
            }
        }
        XCTAssertEqual(memRendered.marks.first?.byteSampleOffset, 4_000)

        // 2. url != nil path with Int16 (2 bytes/frame) -> MUST ALSO rescale byteSampleOffset 2000 to 4000!
        let fileURL = root.appendingPathComponent("int16-test.caf")
        let fileRendered: RenderedSpeech = try await withCheckedThrowingContinuation { cont in
            let writer = SpeechFileWriter(url: fileURL, continuation: cont)
            do {
                writer.acceptMarkers([marker])
                writer.accept(try makeBuffer(format: int16Format, frames: 2_000))
                writer.accept(try makeBuffer(format: int16Format, frames: 0))
            } catch {
                writer.fail(error)
            }
        }
        XCTAssertEqual(
            fileRendered.marks.first?.byteSampleOffset, 4_000,
            "SpeechFileWriter url != nil path must rescale Int16 marks to Float32 4 bytes/frame")
        let reopened = try AVAudioFile(forReading: fileURL)
        XCTAssertEqual(reopened.processingFormat.streamDescription.pointee.mBytesPerFrame, 4)

        // 3. Mismatched commonFormat (Int16 -> Float32 at same sampleRate & channels) throws formatMismatch!
        do {
            let _: RenderedSpeech = try await withCheckedThrowingContinuation { cont in
                let writer = SpeechFileWriter(url: nil, continuation: cont)
                do {
                    writer.accept(try makeBuffer(format: int16Format, frames: 256))
                    writer.accept(try makeBuffer(format: float32Format, frames: 256))
                } catch {
                    writer.fail(error)
                }
            }
            XCTFail("Expected LocalSpeechError.formatMismatch for commonFormat change")
        } catch LocalSpeechError.formatMismatch {
            // Expected
        }

        // 4. Mismatched isInterleaved (interleaved -> non-interleaved stereo) throws formatMismatch!
        do {
            let _: RenderedSpeech = try await withCheckedThrowingContinuation { cont in
                let writer = SpeechFileWriter(url: nil, continuation: cont)
                do {
                    writer.accept(try makeBuffer(format: interleavedInt16Stereo, frames: 256))
                    writer.accept(try makeBuffer(format: nonInterleavedInt16Stereo, frames: 256))
                } catch {
                    writer.fail(error)
                }
            }
            XCTFail("Expected LocalSpeechError.formatMismatch for isInterleaved change")
        } catch LocalSpeechError.formatMismatch {
            // Expected
        }
    }

    func testBug4SyntheticMarksBypassGuardRmsGuidedMarksAndStitcherBridgeCap() {
        let text = "Hello world"
        let rate: Double = 24_000
        // Synthetic proportional marks MUST NOT satisfy `marksCoverWords`.
        let syntheticMarks = PiperPhonemeEncoder.estimateWordMarks(text: text, totalFrames: 24_000).map {
            SpeechMark(
                start: $0.startUTF16, length: $0.lengthUTF16, byteSampleOffset: $0.frame * 4,
                source: SpeechMark.syntheticEstimateSource)
        }
        XCTAssertFalse(
            SpeechChunks.marksCoverWords(syntheticMarks, text: text, language: "en"),
            "Synthetic proportional marks must never bypass RMS guidedMarks")

        // Build PCM with voiced burst 1 at 0.05s..0.30s, long silence 0.30s..0.85s, voiced burst 2 at 0.85s..1.15s.
        var samples = [Float](repeating: 0, count: Int(rate * 1.25))
        for i in Int(rate * 0.05)..<Int(rate * 0.30) { samples[i] = 0.3 * sin(Float(i) * 0.09) }
        for i in Int(rate * 0.85)..<Int(rate * 1.15) { samples[i] = 0.3 * sin(Float(i) * 0.11) }
        let pcm = BufferedPCM(sampleRate: rate, channels: 1, samples: samples)

        // Passing synthetic marks into guidedMarks must ignore them and align "world" onto burst 2 (~0.85s)!
        let aligned = LocalSpeechPair.guidedMarks(pcm: pcm, text: text, language: "en", marks: syntheticMarks)
        XCTAssertEqual(aligned.count, 2)
        let word2Frame = aligned[1].byteSampleOffset / 4
        XCTAssertGreaterThanOrEqual(
            word2Frame, Int(rate * 0.78),
            "RMS guidedMarks must align word 2 to voiced burst 2 across silence rather than linear midpoint")

        // HumanSpeechStitcher runaway neural bridge cap: max(2_200, scalarCount * 350) ms.
        XCTAssertEqual(HumanSpeechStitcher.maxNeuralBridgeWordSamples(token: "chat"), 2_200 * 24)
        XCTAssertEqual(HumanSpeechStitcher.maxNeuralBridgeWordSamples(token: "extraordinaire"), 14 * 350 * 24)

        let normalBridge = BufferedPCM(
            sampleRate: 24_000, channels: 1,
            samples: (0..<(24_000 / 2)).map { 0.2 * sin(Float($0) * 0.08) })
        XCTAssertNotNil(HumanSpeechStitcher.prepareBoundedBridgedWord(token: "chat", bridged: normalBridge))

        let runawayBridge = BufferedPCM(
            sampleRate: 24_000, channels: 1,
            samples: (0..<(24_000 * 4)).map { 0.2 * sin(Float($0) * 0.08) })
        XCTAssertNil(
            HumanSpeechStitcher.prepareBoundedBridgedWord(token: "chat", bridged: runawayBridge),
            "Runaway bridged word exceeding 2_200ms cap must abort stitching cleanly")
    }

    func testBug5LocalVoiceFreshSynthesizerOnCancelAndLeadingWhitespaceCoalescing() async throws {
        // 1. SpeechChunks.coalesced preserves leading whitespace so LocalSpeechPair.join marks never shift!
        let spans: [(text: String, language: String)] = [("  ", "en"), ("Hello", "en"), (" ", "en"), ("world", "es")]
        let coalesced = SpeechChunks.coalesced(spans)
        XCTAssertEqual(coalesced.map(\.text).joined(), "  Hello world")
        XCTAssertEqual(coalesced.count, 2)
        XCTAssertEqual(coalesced[0].text, "  Hello ")
        XCTAssertEqual(coalesced[1].text, "world")
        XCTAssertTrue(SpeechChunks.coalesced([("   ", "en")]).isEmpty)

        // Verify LocalSpeechPair.joinInMemory preserves exact UTF-16 offset `2` for "Hello" and `8` for "world".
        let part1 = RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"), milliseconds: 100, sampleRate: 24_000, channels: 1,
            marks: [SpeechMark(start: 2, length: 5, byteSampleOffset: 0)],
            pcm: BufferedPCM(sampleRate: 24_000, channels: 1, samples: [Float](repeating: 0.1, count: 2_400)))
        let part2 = RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"), milliseconds: 100, sampleRate: 24_000, channels: 1,
            marks: [SpeechMark(start: 0, length: 5, byteSampleOffset: 0)],
            pcm: BufferedPCM(sampleRate: 24_000, channels: 1, samples: [Float](repeating: 0.1, count: 2_400)))
        let joined = try LocalSpeechPair.joinInMemory([
            .init(file: nil, timing: part1, textLength: coalesced[0].text.utf16.count),
            .init(file: nil, timing: part2, textLength: coalesced[1].text.utf16.count)
        ])
        XCTAssertEqual(joined.marks.map(\.start), [2, 8])

        // 2. Real LocalVoice on hardware: cancel/timeout replaces AVSpeechSynthesizer so next render never stalls!
        let voices = await LocalVoice.installedVoices()
        guard let enVoice = try? LocalVoice(language: "en", available: voices, neuralRuntimeAvailable: false) else {
            throw XCTSkip("No system English AVSpeechSynthesisVoice installed")
        }
        let initialSynthID = enVoice.synthesizerObjectID
        enVoice.qualificationStallTimeout = .milliseconds(40)
        let root = makeTempRoot("local-voice-cancel")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }

        do {
            _ = try await enVoice.render("Stalled utterance", to: root.appendingPathComponent("stalled.caf"))
            XCTFail("Expected LocalSpeechError.timedOut")
        } catch LocalSpeechError.timedOut {
            // Expected timeout triggers finish()
        }
        XCTAssertNotEqual(
            enVoice.synthesizerObjectID, initialSynthID,
            "Timeout/cancel must replace AVSpeechSynthesizer with a fresh instance")

        enVoice.qualificationStallTimeout = nil
        let recovered = try await enVoice.renderToMemory(
            "Hello", fallbackURL: root.appendingPathComponent("recovered.caf"))
        XCTAssertGreaterThan(recovered.milliseconds, 0, "Subsequent render after timeout must succeed cleanly")
    }
}
