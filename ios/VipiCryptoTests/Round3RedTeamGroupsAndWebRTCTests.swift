import AVFoundation
import CallKit
import Foundation
import LibSignalClient
import VipiCore
import XCTest
@testable import Vipi

@MainActor
final class Round3RedTeamGroupsAndWebRTCTests: XCTestCase {
    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("\(prefix)-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func makeSnapshot(
        id: UUID, epoch: Int, title: String = "Squad", members: [GroupMember]
    ) -> GroupSnapshot {
        GroupSnapshot(id: id, title: title, epoch: epoch, state: "active", members: members, invitations: [])
    }

    private final class StubTransport: ChatTransport {
        var handler: ((String, String, Data?, [String: String]) async throws -> Data)?
        var calls: [(method: String, path: String)] = []
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            calls.append((method, path))
            let data = try await handler!(method, path, body, query)
            return try JSONDecoder().decode(type, from: data)
        }
    }

    // MARK: - P0 #2: group-history Lazy Backfill After Upgrade

    func testGroupHistoryBackfillNeverHidesLegacyMessagesAfterSingleNewMessage() async throws {
        let account = UUID(), peer = UUID(), groupID = UUID()
        let dir = try makeTempDir("r3-group-backfill")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + account.uuidString.lowercased()) }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let store = GroupsStore(vault: vault)
        let core = try MessagingCore(vault: vault)

        // Simulate 130 legacy pre-upgrade group-message rows (NO group-history, NO group-history-meta)
        try vault.transaction {
            for i in 0..<130 {
                let msg = GroupMessage(
                    id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
                    text: "Legacy message \(i)", createdAt: Int64(1_700_000_000_000 + i * 1000), delivery: .received)
                let key = groupID.uuidString.lowercased() + "/" + msg.id.uuidString.lowercased()
                try vault.put("group-message", key, JSONEncoder().encode(msg))
            }
        }

        // Save 1 new post-upgrade message (writes 1 group-history entry while backfillDone remains false!)
        let newest = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Post-upgrade message", createdAt: 1_700_000_200_000, delivery: .received)
        try store.saveMessage(newest)

        let backfillBefore = try vault.readTransaction {
            try GroupsStore.isHistoryBackfillDoneInTransaction(vault, group: groupID)
        }
        XCTAssertFalse(backfillBefore)

        // unread() and GroupInboxSummary.load() must count ALL 131 messages, not just 1!
        XCTAssertEqual(try store.unread(groupID, account: account), 131)
        let summary = try await GroupInboxSummary.load(vault, group: groupID)
        XCTAssertEqual(summary.unread, 131)
        XCTAssertEqual(summary.latest?.id, newest.id)

        // historyPage() backfills to completion and returns full newest-first page with hasMore == true
        let transport = StubTransport()
        let session = try GroupsSession(
            account: account, api: GroupsAPI(transport: transport, device: core.device), store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store), preparePeer: { _ in },
            identityReview: { _ in false })
        let page1 = session.historyPage(groupID, before: nil, limit: 50)
        XCTAssertEqual(page1.messages.count, 50)
        XCTAssertTrue(page1.hasMore)
        XCTAssertEqual(page1.messages.first?.id, newest.id)

        let backfillAfter = try vault.readTransaction {
            try GroupsStore.isHistoryBackfillDoneInTransaction(vault, group: groupID)
        }
        XCTAssertTrue(backfillAfter)
        let page2 = session.historyPage(groupID, before: page1.nextCursor, limit: 100)
        XCTAssertEqual(page2.messages.count, 81)
        XCTAssertFalse(page2.hasMore)
    }

    // MARK: - P1 #8: GroupLocalPreferences Legacy readIDs Preservation & Clock-Skew Watermark

    func testGroupPreferencesPreservesLegacyReadIDsAndHandlesClockSkewExplicitUnread() throws {
        let account = UUID(), peer = UUID(), groupID = UUID()
        let dir = try makeTempDir("r3-group-prefs")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + account.uuidString.lowercased()) }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let store = GroupsStore(vault: vault)

        // Seed 200 legacy read messages + legacy JSON with 200 readIDs
        var legacyIDs: [UUID] = []
        for i in 0..<200 {
            let id = UUID()
            legacyIDs.append(id)
            let msg = GroupMessage(
                id: id, groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
                text: "Read \(i)", createdAt: Int64(1_700_000_000_000 + i * 1000), delivery: .received)
            try store.saveMessage(msg)
        }
        let legacyJSON = try JSONSerialization.data(withJSONObject: [
            "muted": false, "draft": "", "readIDs": legacyIDs.map { $0.uuidString.lowercased() }
        ])
        try vault.transaction {
            try vault.put("group-preferences", groupID.uuidString.lowercased(), legacyJSON)
        }

        // Saving draft / muting BEFORE markRead must NOT truncate >128 legacy readIDs!
        try store.updatePreferences(groupID) { $0.draft = "hello" }
        try store.updatePreferences(groupID) { $0.muted = true }
        XCTAssertEqual(try store.unread(groupID, account: account), 0)

        // Compact legacy readIDs via GroupsSession.markRead even when all visible IDs are already read
        let core = try MessagingCore(vault: vault)
        let session = try GroupsSession(
            account: account, api: GroupsAPI(transport: StubTransport(), device: core.device), store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store), preparePeer: { _ in },
            identityReview: { _ in false })
        session.markRead(groupID, visible: [legacyIDs.last!])
        let compacted = try store.preferences(groupID)
        XCTAssertTrue(compacted.legacyReadIDs.isEmpty)
        XCTAssertNotNil(compacted.lastReadTimestamp)
        XCTAssertEqual(try store.unread(groupID, account: account), 0)

        // Clock-skew late message with createdAt <= watermark becomes explicitUnreadIDs
        let skewID = UUID()
        let skewMsg = GroupMessage(
            id: skewID, groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Skewed offline message", createdAt: 1_700_000_050_000, delivery: .received)
        try store.saveMessage(skewMsg)
        XCTAssertEqual(try store.unread(groupID, account: account), 1)
        XCTAssertTrue(try store.preferences(groupID).explicitUnreadIDs.contains(skewID))

        // Reading a newer message while older unread exists must NOT advance watermark past older unread
        let olderUnread = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Older unread", createdAt: 1_700_000_300_000, delivery: .received)
        let newerRead = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Newer read", createdAt: 1_700_000_400_000, delivery: .received)
        try store.saveMessage(olderUnread)
        try store.saveMessage(newerRead)
        try store.markRead(groupID, visible: [newerRead.id])
        XCTAssertEqual(try store.unread(groupID, account: account), 2)  // skewID + olderUnread
        XCTAssertLessThan(try store.preferences(groupID).lastReadTimestamp ?? .max, olderUnread.createdAt)

        try store.markRead(groupID, visible: [skewID, olderUnread.id])
        XCTAssertEqual(try store.unread(groupID, account: account), 0)
    }

    // MARK: - P0 #4: Device-Reinstall Group Resync & Recover-Leave

    func testReinstallGroupResyncAndRecoverLeave() async throws {
        let alice = UUID(), bob = UUID(), groupID = UUID()
        let dir = try makeTempDir("r3-group-resync")
        addTeardownBlock {
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let now: Int64 = 1_760_000_000_000
        let aliceVault = try MessageVault(account: alice, directory: dir.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: dir.appendingPathComponent("b"))
        defer {
            try? aliceVault.close()
            try? bobVault.close()
        }
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)

        // Establish pairwise Signal session Alice -> Bob & pin Alice on Bob
        let bobPub = try bobCore.keys.publication(now: now)
        let req = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: req,
            response: ClaimedKeys(
                request_id: req, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))
        let alicePub = try aliceCore.keys.publication(now: now)
        try bobVault.transaction {
            try bobVault.put("identity", alice.uuidString.lowercased() + "/1", alicePub.identity_key)
            try bobVault.put(
                "peer-device", alice.uuidString.lowercased(), Data(aliceCore.device.id.uuidString.lowercased().utf8))
        }

        let members = [
            GroupMember(
                user_id: alice, display_name: "Alice", username: "alice", role: .owner, joined_epoch: 1,
                device_id: aliceCore.device.id),
            GroupMember(
                user_id: bob, display_name: "Bob", username: "bob", role: .member, joined_epoch: 2,
                device_id: bobCore.device.id)
        ]
        let snap = makeSnapshot(id: groupID, epoch: 2, title: "Study", members: members)
        let titleKey = GroupTitleCrypto.newKey()
        try GroupTitleCrypto.saveKey(titleKey, epoch: 2, for: groupID, in: aliceVault)
        try aliceVault.transaction {
            let approved = GroupApprovedRoster(
                group_id: groupID, revision: 2,
                members: [.init(user_id: alice, role: .owner), .init(user_id: bob, role: .member)])
            let bytes = try JSONEncoder().encode(approved)
            try aliceVault.put("group-approved", groupID.uuidString.lowercased(), bytes)
            try aliceVault.put("group-approved-history", groupID.uuidString.lowercased() + "/2", bytes)
        }

        var capturedControlBody: Data?
        let aliceTransport = StubTransport()
        aliceTransport.handler = { method, path, body, _ in
            if method == "GET", path == "/v1/groups/\(groupID.uuidString.lowercased())" {
                return try JSONEncoder().encode(snap)
            }
            if method == "POST", path == "/v1/groups/\(groupID.uuidString.lowercased())/controls" {
                capturedControlBody = body
                let obj = try JSONSerialization.jsonObject(with: body!) as! [String: Any]
                let envs = obj["envelopes"] as! [[String: Any]]
                let deliveries = envs.map {
                    ["id": $0["id"]!, "state": "accepted", "expires_at": "2026-12-31T00:00:00Z"]
                }
                return try JSONSerialization.data(withJSONObject: [
                    "id": obj["id"]!, "group_id": groupID.uuidString.lowercased(), "epoch": 2,
                    "admitted": true, "deliveries": deliveries
                ])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }

        let aliceStore = GroupsStore(vault: aliceVault)
        let aliceSession = try GroupsSession(
            account: alice, api: GroupsAPI(transport: aliceTransport, device: aliceCore.device), store: aliceStore,
            crypto: GroupsCrypto(vault: aliceVault, core: aliceCore, store: aliceStore), preparePeer: { _ in },
            identityReview: { _ in false })
        let sent = await aliceSession.sendResyncToMember(group: groupID, target: bob)
        XCTAssertTrue(sent)

        // Deliver encrypted resync control to reinstalled Bob (who has group-approved == nil)
        let rawBody = try XCTUnwrap(capturedControlBody)
        let parsed = try JSONSerialization.jsonObject(with: rawBody) as! [String: Any]
        let env = (parsed["envelopes"] as! [[String: Any]]).first!
        let incoming = GroupIncoming(
            id: UUID(uuidString: env["id"] as! String)!, sender_id: alice, sender_device_id: aliceCore.device.id,
            recipient_device_id: bobCore.device.id, created_at: parsed["created_at"] as! String,
            cipher_type: env["cipher_type"] as! Int, ciphertext: Data(base64Encoded: env["ciphertext"] as! String)!,
            group_id: groupID, group_epoch: 2, group_message_id: UUID(uuidString: parsed["id"] as! String)!,
            group_kind: "control")

        let bobStore = GroupsStore(vault: bobVault)
        let bobTransport = StubTransport()
        let bobSession = try GroupsSession(
            account: bob, api: GroupsAPI(transport: bobTransport, device: bobCore.device), store: bobStore,
            crypto: GroupsCrypto(vault: bobVault, core: bobCore, store: bobStore), preparePeer: { _ in },
            identityReview: { _ in false })
        try bobSession.receivedControl(incoming)
        let pending = bobSession.pendingApprovals(groupID)
        XCTAssertEqual(pending.count, 1)
        XCTAssertTrue(bobSession.canBootstrap(pending[0]))
        bobSession.confirmBootstrap(pending[0])
        XCTAssertEqual(try bobSession.membership.current(groupID)?.revision, 2)
        XCTAssertEqual(try GroupTitleCrypto.loadRecord(for: groupID, in: bobVault)?.key, titleKey)

        // Also verify "reapprove" wire alias decodes cleanly as .resync
        let reapproveJSON = try JSONSerialization.data(withJSONObject: [
            "actor_id": alice.uuidString.lowercased(),
            "action": "reapprove",
            "target_id": bob.uuidString.lowercased(),
            "from_revision": 2,
            "to_revision": 2,
            "server_epoch": 2,
            "previous_members": [
                ["user_id": alice.uuidString.lowercased(), "role": "owner"],
                ["user_id": bob.uuidString.lowercased(), "role": "member"]
            ],
            "members": [
                ["user_id": alice.uuidString.lowercased(), "role": "owner"],
                ["user_id": bob.uuidString.lowercased(), "role": "member"]
            ]
        ])
        let decodedReapprove = try JSONDecoder().decode(GroupRosterTransition.self, from: reapproveJSON)
        XCTAssertEqual(decodedReapprove.action, .resync)

        // Also test unbootstrapped recover-leave cleanly hits POST /v1/groups/{id}/recover-leave
        let orphanGroupID = UUID()
        let orphanSnap = makeSnapshot(id: orphanGroupID, epoch: 3, title: "Orphan", members: members)
        try bobSession.put(orphanSnap)
        bobTransport.handler = { method, path, _, _ in
            XCTAssertEqual(method, "POST")
            XCTAssertEqual(path, "/v1/groups/\(orphanGroupID.uuidString.lowercased())/recover-leave")
            return Data("{\"left\":true}".utf8)
        }
        let left = await bobSession.leave(orphanSnap)
        XCTAssertTrue(left)
        XCTAssertFalse(bobSession.isActive(orphanGroupID))
    }

    // MARK: - P0 #5: GroupsOperationRecovery Cancellation Flow

    func testGroupsOperationRecoveryResolvesCancelledAndUnblocksNewMutations() async throws {
        let alice = UUID(), bob = UUID(), groupID = UUID()
        let dir = try makeTempDir("r3-group-cancel")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased()) }
        let vault = try MessageVault(account: alice, directory: dir)
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)
        let store = GroupsStore(vault: vault)

        let members = [
            GroupMember(
                user_id: alice, display_name: "Alice", username: "alice", role: .owner, joined_epoch: 1,
                device_id: core.device.id)
        ]
        let snap1 = makeSnapshot(id: groupID, epoch: 1, title: "Original", members: members)
        let snap2 = makeSnapshot(id: groupID, epoch: 2, title: "Concurrent Rename", members: members)
        try store.save(snap1)
        let membership = GroupsMembership(vault: vault)
        try membership.createdLocally(snap1, expectedID: groupID)

        let transport = StubTransport()
        var cancelledRequestID: String?
        transport.handler = { method, path, _, _ in
            if method == "POST", path.hasSuffix("/invitations") {
                throw ServiceFailure(status: 409, code: "group_epoch_changed")
            }
            if method == "POST", path.contains("/operations/"), path.hasSuffix("/cancel") {
                let parts = path.split(separator: "/")
                let reqID = String(parts[parts.count - 2])
                cancelledRequestID = reqID
                return try JSONSerialization.data(withJSONObject: [
                    "status": "cancelled", "group_id": groupID.uuidString.lowercased(),
                    "request_id": reqID, "expected_epoch": 1
                ])
            }
            if method == "GET", path == "/v1/groups/\(groupID.uuidString.lowercased())" {
                return try JSONEncoder().encode(snap2)
            }
            throw ServiceFailure(status: 500, code: "unexpected")
        }

        let session = try GroupsSession(
            account: alice, api: GroupsAPI(transport: transport, device: core.device), store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store), preparePeer: { _ in },
            identityReview: { _ in false })

        // Attempt invite that fails with 409 group_epoch_changed
        let ok = await session.change(
            snap1, method: "POST", suffix: "/invitations", fields: ["user_id": bob.uuidString.lowercased()])
        XCTAssertFalse(ok)
        XCTAssertEqual(session.pendingChanges(groupID), 1)
        XCTAssertTrue(session.hasRecoverableChange(groupID))

        // Check saved change -> server returns cancelled receipt -> populates recoveryReview
        let checked = await session.checkSavedGroupChange(groupID)
        XCTAssertTrue(checked)
        XCTAssertNotNil(cancelledRequestID)
        XCTAssertEqual(session.recoveryReview?.current.epoch, 2)

        // Confirm cancelled change -> archives and clears pending group-mutation cleanly!
        let confirmed = await session.confirmCancelledGroupChange()
        XCTAssertTrue(confirmed)
        XCTAssertNil(session.recoveryReview)
        XCTAssertEqual(session.pendingChanges(groupID), 0)
        XCTAssertEqual(session.snapshot(groupID)?.epoch, 2)
    }

    // MARK: - P0 #6 + P1 #9: Real WebRTC Glare, Stale Answer, resume_live, Pre-Answer Clip Block, Cancel-During-TURN & CallKit Error

    func testRealWebRtcPerfectNegotiationGlareAndStaleAnswerDoNotTeardown() async throws {
        let engineA = WebRtcVoiceEngine()
        let engineB = WebRtcVoiceEngine()
        defer {
            engineA.close()
            engineB.close()
        }
        // Establish initial connected SDP pair
        let offer = try await engineA.startOutgoingOffer(iceServers: [], forceRelay: false)
        try await engineB.prepareIncomingOffer(sdp: offer, iceServers: [], forceRelay: false)
        let answer = try await engineB.acceptIncomingAndCreateAnswer()
        try await engineA.applyRemoteAnswer(sdp: answer)
        XCTAssertFalse(engineA.hasLocalOfferPending)
        XCTAssertFalse(engineB.hasLocalOfferPending)

        // Stale duplicate answer in stable state must NOT throw!
        try await engineA.applyRemoteAnswer(sdp: answer)

        // Simultaneous ICE restart glare: both peers enter .haveLocalOffer
        let restartA = try await engineA.triggerIceRestart(packetLossPercent: 5, spottyTier1: false)
        let restartB = try await engineB.triggerIceRestart(packetLossPercent: 5, spottyTier1: false)
        XCTAssertTrue(engineA.hasLocalOfferPending)
        XCTAssertTrue(engineB.hasLocalOfferPending)

        // Impolite peer (A) ignores incoming restartB cleanly (returns nil)
        let ignored = try await engineA.applyRemoteOfferAndCreateAnswer(sdp: restartB, polite: false)
        XCTAssertNil(ignored)
        XCTAssertTrue(engineA.hasLocalOfferPending)

        // Polite peer (B) rolls back its local offer, applies restartA, and emits valid answer
        let politeAnswer = try await engineB.applyRemoteOfferAndCreateAnswer(sdp: restartA, polite: true)
        XCTAssertNotNil(politeAnswer)
        XCTAssertFalse(engineB.hasLocalOfferPending)

        // Impolite peer (A) applies politeAnswer cleanly -> both stable!
        try await engineA.applyRemoteAnswer(sdp: try XCTUnwrap(politeAnswer))
        XCTAssertFalse(engineA.hasLocalOfferPending)
    }

    private final class SlowCancelEngine: VoiceCallMediaEngine {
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
        var startOutgoingCount = 0
        var closeCount = 0
        var acceptContinuation: CheckedContinuation<String, Never>?

        private let validSdp =
            "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=ice-ufrag:ufrag1234\r\na=ice-pwd:password12345678901234\r\n"
            + "a=fingerprint:sha-256 "
            + "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0\r\n"
            + "a=rtpmap:111 opus/48000/2\r\n"

        func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
            startOutgoingCount += 1
            isLocalAudioEnabled = true
            isRemotePlayoutEnabled = true
            return validSdp
        }
        func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws {
            isPreRingWarm = true
        }
        func acceptIncomingAndCreateAnswer() async throws -> String {
            await withCheckedContinuation { cont in
                acceptContinuation = cont
            }
        }
        func applyRemoteAnswer(sdp: String) async throws {}
        func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String { validSdp }
        func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String { validSdp }
        func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async {}
        func setLocalAudioEnabled(_ enabled: Bool) { isLocalAudioEnabled = enabled }
        func setRemotePlayoutEnabled(_ enabled: Bool) { isRemotePlayoutEnabled = enabled }
        func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) {}
        func sendHealthPacket(_ packet: VipiHealthPacket) {}
        func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool { true }
        func audioSessionDidActivate(_ session: AVAudioSession) {}
        func audioSessionDidDeactivate(_ session: AVAudioSession) {}
        func close() {
            closeCount += 1
            isLocalAudioEnabled = false
            isRemotePlayoutEnabled = false
        }
    }

    private final class FailingCallKit: CallKitManaging {
        var onStartOutgoing: ((UUID) -> Void)?
        var onAnswerCall: ((UUID) -> Void)?
        var onEndCall: ((UUID) -> Void)?
        var onSetMuted: ((UUID, Bool) -> Void)?
        var onProviderDidReset: (() -> Void)?
        var onAudioSessionActivated: ((AVAudioSession) -> Void)?
        var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?
        var rejectIncomingError: Error?
        var reportedEnded = 0

        func reportIncomingCallSynchronously(
            callUUID: UUID, peerDisplayName: String, peerHandle: String,
            completion: @escaping @Sendable (Error?) -> Void
        ) {
            completion(rejectIncomingError)
        }
        func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {}
        func reportOutgoingCallConnecting(callUUID: UUID) {}
        func reportOutgoingCallConnected(callUUID: UUID) {}
        func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) { completion(nil) }
        func requestEndCall(callUUID: UUID) {}
        func requestSetMuted(callUUID: UUID, muted: Bool) {}
        func reportCallEnded(callUUID: UUID, reason: CallHangupReason) { reportedEnded += 1 }
    }

    private final class FakeAudioRouter: CallAudioRouting {
        var currentRoute: CallAudioRoute = .earpiece
        var isSpeakerEnabled = false
        var localVad = false
        var zeroPcmFault = false
        var isNetworkTransitioning = false
        var onRouteChanged: ((CallAudioRoute) -> Void)?
        var onNetworkPathTransition: ((Bool, String) -> Void)?
        var playedClips = 0

        func requestRecordPermission() async -> Bool { true }
        func prepareForCall() {}
        func audioSessionActivatedByCallKit(_ session: AVAudioSession) {}
        func audioSessionDeactivatedByCallKit(_ session: AVAudioSession) {}
        func setSpeakerEnabled(_ enabled: Bool) { isSpeakerEnabled = enabled }
        func switchToPhoneMic() {}
        func playEarcon(_ cue: CallHealthEarconCue) {}
        func ingestCapturedPcmForGuard(samples: [Int16], nowMs: Int64) {}
        func startInstantClipRecording() async throws {}
        func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)? { nil }
        func cancelInstantClipRecording() {}
        func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void) {
            playedClips += 1
            onFinish()
        }
        func stopInstantClipPlayback() {}
        func ingestMediaSourceTelemetry(
            audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
        ) {}
        func teardown() {}
    }

    func testVoiceCallResumeLivePreAnswerClipBlockCancelDuringTurnAndCallKitRejection() async throws {
        let account = UUID(), peer = UUID()
        let dir = try makeTempDir("r3-voice")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + account.uuidString.lowercased()) }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)
        try vault.transaction {
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
            try vault.put("peer-device", peer.uuidString.lowercased(), Data(UUID().uuidString.lowercased().utf8))
            try vault.put("local", "registered-device", Data(core.device.id.uuidString.lowercased().utf8))
        }
        let transport = StubTransport()
        var turnContinuation: CheckedContinuation<Data, Error>?
        transport.handler = { _, path, _, _ in
            if path == "/v1/calls/turn-credentials" {
                return try await withCheckedThrowingContinuation { cont in
                    turnContinuation = cont
                }
            }
            return Data("{\"messages\":[],\"next_cursor\":null}".utf8)
        }
        let chat = ChatSession(
            qualificationAPI: transport, userID: "user_r3_voice", ready: true,
            profile: ChatProfile(id: account, username: "me", display_name: "Me"), vault: vault)
        chat.core = core
        chat.history = try ConversationHistory(vault: vault)
        chat.acceptedPeers = [peer]

        let engine = SlowCancelEngine()
        let callKit = FailingCallKit()
        let router = FakeAudioRouter()
        let controller = VoiceCallController(
            chat: chat, engine: engine, callKit: callKit, audioRouter: router, autoSync: false)

        // 1. Cancel outgoing call during TURN fetch -> engine.startOutgoingOffer is NEVER called!
        let dialTask = Task { try? await controller.startOutgoingCall(peer: peer) }
        for _ in 0..<20 where turnContinuation == nil {
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertNotNil(controller.activeCall)
        controller.endActiveCall()
        turnContinuation?.resume(returning: Data("{\"ice_servers\":[]}".utf8))
        await dialTask.value
        XCTAssertEqual(engine.startOutgoingCount, 0)
        XCTAssertFalse(engine.isLocalAudioEnabled)

        // 2. CallKit error on incoming offer tears down incoming call cleanly with callKitAction == .none
        let validSdp =
            "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=ice-ufrag:ufrag1234\r\na=ice-pwd:password12345678901234\r\n"
            + "a=fingerprint:sha-256 "
            + "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0\r\n"
            + "a=rtpmap:111 opus/48000/2\r\n"
        callKit.rejectIncomingError = NSError(domain: "CallKitTest", code: 1)
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        transport.handler = { _, _, _, _ in Data("{\"ice_servers\":[]}".utf8) }
        controller.handleIncomingSignal(
            .makeOffer(callID: UUID(), sdp: validSdp, sentAtMs: now), from: peer, nowMs: now)
        for _ in 0..<20 where controller.activeCall != nil {
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertNil(controller.activeCall)
        XCTAssertEqual(callKit.reportedEnded, 0)

        // 3. Pre-answer incoming instantClip is STRICTLY blocked (zero audio played!)
        callKit.rejectIncomingError = nil
        let callID = UUID()
        controller.handleIncomingSignal(
            .makeOffer(callID: callID, sdp: validSdp, sentAtMs: now), from: peer, nowMs: now)
        XCTAssertEqual(controller.activeCall?.state, .incomingRinging)
        controller.handleIncomingSignal(
            .makeInstantClip(callID: callID, audioData: Data("clip".utf8), durationMs: 1000, sentAtMs: now),
            from: peer, nowMs: now)
        XCTAssertEqual(controller.activeCall?.state, .incomingRinging)
        XCTAssertEqual(router.playedClips, 0)

        // 4. Connected -> InstantClips -> incoming resume_live -> Connected with mic & playout re-enabled
        let answerTask = Task { await controller.answerIncomingCallAsync() }
        for _ in 0..<20 where engine.acceptContinuation == nil {
            try await Task.sleep(for: .milliseconds(10))
        }
        engine.acceptContinuation?.resume(returning: validSdp)
        await answerTask.value
        controller.handleEngineConnectionState(.connected)
        XCTAssertEqual(controller.activeCall?.state, .connected)
        controller.switchToInstantClips(notifyPeer: false)
        XCTAssertEqual(controller.activeCall?.state, .instantClips)
        XCTAssertFalse(engine.isLocalAudioEnabled)
        controller.handleIncomingSignal(
            .makeResumeLive(callID: callID, sentAtMs: now + 500), from: peer, nowMs: now + 500)
        XCTAssertEqual(controller.activeCall?.state, .connected)
        XCTAssertTrue(engine.isLocalAudioEnabled)
        XCTAssertTrue(engine.isRemotePlayoutEnabled)

        // 5. Local resumeLiveCallFromClips() dispatches .resumeLive signal to peer
        controller.switchToInstantClips(notifyPeer: false)
        controller.resumeLiveCallFromClips()
        XCTAssertEqual(controller.activeCall?.state, .connected)
        let drafts = try core.journal.pendingDrafts(now: now + 2000)
        XCTAssertTrue(drafts.contains { $0.callSignal?.type == .resumeLive })
        controller.close()

        // 6. Hangup while acceptIncomingAndCreateAnswer() is awaiting must NOT send ghost .answer!
        let ghostCallID = UUID()
        engine.acceptContinuation = nil
        controller.handleIncomingSignal(
            .makeOffer(callID: ghostCallID, sdp: validSdp, sentAtMs: now + 1000), from: peer, nowMs: now + 1000)
        let ghostAnswerTask = Task { await controller.answerIncomingCallAsync() }
        for _ in 0..<20 where engine.acceptContinuation == nil {
            try await Task.sleep(for: .milliseconds(10))
        }
        let closeBeforeGhost = engine.closeCount
        controller.endActiveCall()
        engine.acceptContinuation?.resume(returning: validSdp)
        await ghostAnswerTask.value
        XCTAssertGreaterThan(engine.closeCount, closeBeforeGhost)
        XCTAssertFalse(engine.isLocalAudioEnabled)
        let ghostDrafts = try core.journal.pendingDrafts(now: now + 2000)
        XCTAssertFalse(
            ghostDrafts.contains { $0.callSignal?.callUUID == ghostCallID && $0.callSignal?.type == .answer })
    }

    // MARK: - P1 #13: Own-Device Replacement Recreates GroupsSession

    func testConfirmDeviceReplacementRecreatesGroupsSessionBoundToNewCore() async throws {
        let account = UUID()
        let dir = try makeTempDir("r3-device-replace")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + account.uuidString.lowercased()) }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let oldCore = try MessagingCore(vault: vault)

        let transport = StubTransport()
        transport.handler = { method, path, body, _ in
            if method == "POST", path == "/v1/devices" {
                let obj = try JSONSerialization.jsonObject(with: body!) as? [String: Any]
                let idStr = obj?["device_id"] as? String ?? UUID().uuidString.lowercased()
                return Data("{\"id\":\"\(idStr)\",\"active\":true}".utf8)
            }
            if method == "GET", path == "/v1/keys" {
                return Data("{\"revision\":0,\"remaining\":0}".utf8)
            }
            if method == "PUT", path == "/v1/keys" {
                let pub = try JSONDecoder().decode(KeyPublication.self, from: body!)
                return Data("{\"revision\":\(pub.revision),\"remaining\":\(pub.one_time.count)}".utf8)
            }
            return Data("{\"version\":1}".utf8)
        }
        let chat = ChatSession(
            qualificationAPI: transport, userID: "user_r3_replace", ready: false,
            profile: ChatProfile(id: account, username: "alice", display_name: "Alice"), vault: vault)
        chat.core = oldCore
        chat.history = try ConversationHistory(vault: vault)
        try chat.openGroups(vault, core: oldCore)
        chat.needsDeviceReplacement = true

        let oldDeviceID = oldCore.device.id
        let candidate = try chat.deviceReplacementCandidate()
        try await chat.confirmDeviceReplacement(candidate)

        let newCore = try XCTUnwrap(chat.core)
        let newGroups = try XCTUnwrap(chat.groups)
        XCTAssertNotEqual(newCore.device.id, oldDeviceID)
        XCTAssertEqual(newGroups.api.device.id, newCore.device.id)
        XCTAssertTrue(newGroups.crypto.messagingCore === newCore)
        try chat.close()
    }
}
