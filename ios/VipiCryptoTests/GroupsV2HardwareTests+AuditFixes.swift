import Foundation
import LibSignalClient
import VipiCore
import XCTest
@testable import Vipi

private final class StaticAccessTokenSource: ChatAccessTokenSource {
    func accessToken(for userID: String, rejected: String?) async throws -> String {
        "test-bearer-token-\(userID)"
    }
}

private final class AuditMockURLProtocol: URLProtocol {
    final class State: @unchecked Sendable {
        private let lock = NSLock()
        private var handler: (@Sendable (URLRequest) -> (Int, Data))?
        private var requests: [URLRequest] = []

        func reset(_ block: @escaping @Sendable (URLRequest) -> (Int, Data)) {
            lock.lock()
            handler = block
            requests = []
            lock.unlock()
        }

        func handle(_ request: URLRequest) -> (Int, Data) {
            lock.lock()
            requests.append(request)
            let block = handler
            lock.unlock()
            return block?(request) ?? (500, Data())
        }

        func recordedRequests() -> [URLRequest] {
            lock.lock()
            defer { lock.unlock() }
            return requests
        }
    }

    static let state = State()

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let (status, data) = Self.state.handle(request)
        let response = HTTPURLResponse(
            url: request.url!, statusCode: status, httpVersion: "HTTP/1.1",
            headerFields: ["Content-Type": "application/json"])!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: data)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

extension GroupsV2HardwareTests {
    // MARK: - 10. Production P0-1 (/v1/me Header + v1/v2 Negotiation) & Test Audit P0-2 (422 Fallbacks)

    func testGetMeSendsGroupProtocolV2HeaderNegotiatesV1AndV2AndHandles422FallbacksCleanly() async throws {
        // 1. Real ServiceClient sends X-Vipi-Group-Protocol: 2 on GET /v1/me.
        let accountID = UUID()
        let userID = "proto-user-\(UUID().uuidString.lowercased())"
        AuditMockURLProtocol.state.reset { req in
            let body = try! JSONSerialization.data(withJSONObject: [
                "id": accountID.uuidString.lowercased(),
                "username": "alice_v2",
                "display_name": "Alice V2",
                "group_protocol_version": 2
            ])
            return (200, body)
        }
        let client = try ServiceClient(
            authentication: StaticAccessTokenSource(),
            userID: userID,
            endpoint: URL(string: "https://api.mambovipi.app")!,
            protocolClasses: [AuditMockURLProtocol.self])
        let negotiated: AuthenticatedChatProfile = try await client.request("GET", "/v1/me")
        let recordedGetMe = try XCTUnwrap(AuditMockURLProtocol.state.recordedRequests().first)
        XCTAssertEqual(recordedGetMe.value(forHTTPHeaderField: "X-Vipi-Group-Protocol"), "2")
        XCTAssertEqual(negotiated.groupProtocolVersion, 2)
        XCTAssertTrue(negotiated.supportsGroups)

        // 2. ChatSession handles BOTH group_protocol_version == 1 and == 2 (and disables on unsupported 3).
        let root = makeTempRoot("p0-compat")
        defer { try? FileManager.default.removeItem(at: root) }
        let peer = try HardwarePeer(label: "self", root: root)
        defer {
            peer.cleanup()
            KeychainStore.delete(account: "profile-" + userID)
        }

        func decodeAuthProfile(version: Int?) throws -> AuthenticatedChatProfile {
            var dict: [String: Any] = [
                "id": peer.account.uuidString.lowercased(),
                "username": "alice_compat",
                "display_name": "Alice Compat"
            ]
            if let version { dict["group_protocol_version"] = version }
            return try JSONDecoder().decode(
                AuthenticatedChatProfile.self, from: JSONSerialization.data(withJSONObject: dict))
        }

        // 3. POST /v1/devices 422 fallback (strips group_protocol_version once) AND PUT /v1/keys 422 fallback
        //    (strips last_resort_kem once, zero spurious calls when has_last_resort_kem is omitted).
        var deviceAttempts = 0
        var keyPutAttempts = 0
        var inventoryRemaining = 0
        let compatTransport = LocalV2RelayTransport { method, path, _, body in
            if method == "POST", path == "/v1/devices" {
                deviceAttempts += 1
                let obj = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                if obj["group_protocol_version"] != nil {
                    throw ServiceFailure(status: 422, code: "validation_error")
                }
                return try JSONSerialization.data(withJSONObject: [
                    "id": peer.deviceID.uuidString.lowercased(),
                    "active": true
                ])
            }
            if method == "GET", path == "/v1/keys" {
                // Pre-v2 relay omits `has_last_resort_kem`.
                return try JSONSerialization.data(withJSONObject: [
                    "revision": keyPutAttempts >= 2 ? 1 : 0,
                    "remaining": inventoryRemaining
                ])
            }
            if method == "PUT", path == "/v1/keys" {
                keyPutAttempts += 1
                let obj = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                if obj["last_resort_kem"] != nil {
                    throw ServiceFailure(status: 422, code: "validation_error")
                }
                inventoryRemaining = 50
                return try JSONSerialization.data(withJSONObject: [
                    "revision": 1,
                    "remaining": 50
                ])
            }
            if method == "PUT", path == "/v1/devices/chat-features" {
                return try JSONSerialization.data(withJSONObject: ["version": 1])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }

        let session = ChatSession(
            qualificationAPI: compatTransport,
            userID: userID,
            ready: false,
            profile: ChatProfile(id: peer.account, username: "alice_compat", display_name: "Alice Compat"),
            vault: peer.vault)
        session.core = peer.core
        session.history = try ConversationHistory(vault: peer.vault)
        defer { try? session.close() }

        // Negotiate v1 cleanly.
        try session.openAuthenticatedProfile(try decodeAuthProfile(version: 1))
        XCTAssertNotNil(session.groups)
        XCTAssertEqual(session.groups?.negotiatedProtocolVersion, 1)
        XCTAssertEqual(session.groups?.supportsV2, false)

        // Negotiate v2 cleanly.
        try session.openAuthenticatedProfile(try decodeAuthProfile(version: 2))
        XCTAssertNotNil(session.groups)
        XCTAssertEqual(session.groups?.negotiatedProtocolVersion, 2)
        XCTAssertEqual(session.groups?.supportsV2, true)

        // Unsupported version closes groups cleanly.
        try session.openAuthenticatedProfile(try decodeAuthProfile(version: 3))
        XCTAssertNil(session.groups)
        try session.openAuthenticatedProfile(try decodeAuthProfile(version: 1))

        // Provision hits 422 on POST /v1/devices with group_protocol_version, retries once without it -> succeeds!
        // Then replenish hits 422 on PUT /v1/keys with last_resort_kem, retries once without it -> succeeds!
        try await session.provision()
        XCTAssertTrue(session.ready)
        XCTAssertEqual(deviceAttempts, 2, "POST /v1/devices must retry exactly once on HTTP 422")
        XCTAssertEqual(keyPutAttempts, 2, "PUT /v1/keys must retry exactly once on HTTP 422")

        // Subsequent replenish against pre-v2 relay (has_last_resort_kem omitted, remaining=50) sends ZERO PUT /v1/keys!
        try await session.replenish()
        XCTAssertEqual(keyPutAttempts, 2, "Omitted has_last_resort_kem must not trigger spurious PUT /v1/keys loop")

        // 4. Verify permanent HTTP 422 on BOTH endpoints fails cleanly after strictly 2 attempts (no infinite loop!).
        let peerFail = try HardwarePeer(label: "fail422", root: root)
        defer { peerFail.cleanup() }
        var failDevCalls = 0
        var failKeyCalls = 0
        let always422 = LocalV2RelayTransport { method, path, _, _ in
            if method == "POST", path == "/v1/devices" {
                failDevCalls += 1
                throw ServiceFailure(status: 422, code: "validation_error")
            }
            if method == "GET", path == "/v1/keys" {
                return try JSONSerialization.data(withJSONObject: ["revision": 0, "remaining": 0])
            }
            if method == "PUT", path == "/v1/keys" {
                failKeyCalls += 1
                throw ServiceFailure(status: 422, code: "validation_error")
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        let failSession = ChatSession(
            qualificationAPI: always422,
            userID: "fail422-\(UUID().uuidString.lowercased())",
            ready: false,
            profile: ChatProfile(id: peerFail.account, username: "fail_422", display_name: "Fail 422"),
            vault: peerFail.vault)
        failSession.core = peerFail.core
        defer { try? failSession.close() }
        do {
            try await failSession.provision()
            XCTFail("Permanent 422 on POST /v1/devices must throw")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 422)
        }
        XCTAssertEqual(failDevCalls, 2)

        do {
            try await failSession.replenish()
            XCTFail("Permanent 422 on PUT /v1/keys must throw")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 422)
        }
        XCTAssertEqual(failKeyCalls, 2)
    }

    // MARK: - 11. Test Audit P0-1: Concurrent Send-Before-Sync Never Skips Peer Broadcast or CompactGroupControl

    func testConcurrentSendBeforeSyncNeverSkipsPeerBroadcastOrCompactControl() async throws {
        let root = makeTempRoot("p0-concurrent-cursor")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        let carol = try HardwarePeer(label: "carol", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            carol.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try establishPairwise(from: alice, to: bob, now: now, oneTimeIndex: 0)
        try establishPairwise(from: bob, to: alice, now: now, oneTimeIndex: 0)
        let groupID = UUID()
        let gid = groupID.uuidString.lowercased()

        // Both Alice (owner) and Bob (admin) start at approved rev 2, broadcast cursor (10, 10).
        let baseMembers = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .admin)
        ]
        let baseSnap = GroupSnapshot(
            id: groupID, title: "Concurrent Room", epoch: 5, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .admin)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let bootstrapPkt = BootstrapRosterPacket(
            groupID: gid, epoch: 5, revision: 2, keyGeneration: 1, maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 2, members: baseMembers),
            members: baseMembers)
        for peer in [alice, bob] {
            try peer.vault.transaction {
                _ = try peer.membership.bootstrapFromPacketInTransaction(
                    bootstrapPkt, authenticatedSender: alice.account, serverGroup: baseSnap)
                let c = GroupBroadcastCursor(last_seq: 10, last_acked_seq: 10)
                try peer.vault.put(GroupsV2CryptoWorker.cursorKind, gid, JSONEncoder().encode(c))
            }
        }

        // Exchange Sender Keys between Alice & Bob so both can decrypt each other's broadcasts.
        let aliceSK = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        try alice.senderKeys.recordDistributed(groupID: groupID, delivered: [(bob.account, bob.deviceID)])
        try bob.senderKeys.processIncomingSKDM(aliceSK.skdm.serialize(), from: alice.account, groupID: groupID)
        let bobSK = try bob.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        try bob.senderKeys.recordDistributed(groupID: groupID, delivered: [(alice.account, alice.deviceID)])
        try alice.senderKeys.processIncomingSKDM(bobSK.skdm.serialize(), from: bob.account, groupID: groupID)

        // Relay state tracking every admitted broadcast item & after_seq query!
        var relayItems: [[String: Any]] = []
        var nextSeq = 10
        var observedAfterSeqs: [Int] = []

        func appendRelayItem(
            seq: Int, msgID: UUID, sender: HardwarePeer, epoch: Int, kind: String, cipherType: Int,
            ciphertext: Data, ts: Int64
        ) {
            relayItems.append([
                "seq": seq,
                "message_id": msgID.uuidString.lowercased(),
                "sender_id": sender.account.uuidString.lowercased(),
                "sender_device_id": sender.deviceID.uuidString.lowercased(),
                "epoch": epoch,
                "kind": kind,
                "cipher_type": cipherType,
                "ciphertext": ciphertext.base64EncodedString(),
                "attachment_ids": [],
                "silent": kind == "control",
                "created_at": makeISO8601(ts),
                "expires_at": makeISO8601(ts + 86_400_000)
            ])
        }

        // Step A: Bob posts chat message at seq = 11!
        nextSeq = 11
        let bobMsgID = UUID()
        let bobMsgPayload = GroupV2BroadcastPayload(
            messageID: bobMsgID.uuidString.lowercased(), groupID: gid,
            senderID: bob.account.uuidString.lowercased(), senderDeviceID: bob.deviceID.uuidString.lowercased(),
            epoch: 5, membershipRevision: 2, createdAtMs: now + 100, text: "Bob seq 11 must never be lost!")
        let bobEnc = try bob.senderKeys.encryptBroadcast(
            try bobMsgPayload.encode(), groupID: groupID, nowMs: now + 100)
        appendRelayItem(
            seq: 11, msgID: bobMsgID, sender: bob, epoch: 5, kind: "message",
            cipherType: bobEnc.cipherType, ciphertext: bobEnc.ciphertext, ts: now + 100)

        let aliceRelay = LocalV2RelayTransport { method, path, query, body in
            if method == "POST", path == "/v1/groups/\(gid)/broadcast" {
                let obj = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                nextSeq += 1
                let assigned = nextSeq
                let msgID = UUID(uuidString: obj["message_id"] as! String)!
                let ct = Data(base64Encoded: obj["ciphertext"] as! String)!
                appendRelayItem(
                    seq: assigned, msgID: msgID, sender: alice, epoch: obj["expected_epoch"] as! Int,
                    kind: obj["kind"] as! String, cipherType: obj["cipher_type"] as! Int,
                    ciphertext: ct, ts: now + 200)
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "seq": assigned, "message_id": msgID.uuidString.lowercased(),
                    "epoch": obj["expected_epoch"] as! Int, "kind": obj["kind"] as! String,
                    "created_at": self.makeISO8601(now + 200), "expires_at": self.makeISO8601(now + 86_400_000),
                    "admitted": true
                ])
            }
            if method == "GET", path == "/v1/groups/\(gid)/broadcast" {
                let after = Int(query["after_seq"] ?? "0") ?? 0
                observedAfterSeqs.append(after)
                let matching = relayItems.filter { ($0["seq"] as! Int) > after }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "latest_seq": nextSeq, "joined_seq": 0, "last_acked_seq": after,
                    "has_more": false, "messages": matching
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/broadcast/ack" {
                let obj = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                let ackSeq = obj["seq"] as! Int
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "last_acked_seq": ackSeq, "latest_seq": nextSeq
                ])
            }
            if method == "GET", path == "/v1/groups/\(gid)" {
                let epoch6Snap = GroupSnapshot(
                    id: groupID, title: "Concurrent Room", epoch: 6, state: "active",
                    members: [
                        alice.member(role: .owner), bob.member(role: .admin),
                        carol.member(role: .member, joinedEpoch: 6)
                    ],
                    invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
                return try JSONEncoder().encode(epoch6Snap)
            }
            XCTFail("Unexpected relay call: \(method) \(path)")
            throw GroupsFailure.invalidResponse
        }

        let aliceCoord = GroupsV2Coordinator(
            account: alice.account, api: GroupsAPI(transport: aliceRelay, device: alice.core.device),
            store: alice.store, membership: alice.membership, core: alice.core)

        // Step B: Before syncing seq 11, Alice sends her own message -> relay assigns seq = 12!
        let aliceMsg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 5, membershipRevision: 2,
            sender: alice.account, text: "Alice concurrent seq 12", createdAt: now + 200, delivery: .sending)
        let receipt12 = try await aliceCoord.sendBroadcastMessage(aliceMsg, roster: baseSnap)
        XCTAssertEqual(receipt12.seq, 12)

        // CRITICAL INVARIANT: Alice's local cursor MUST remain at 10 (NOT fast-forwarded to 12!).
        let cursorBeforeSync = try aliceCoord.cursor(for: groupID)
        XCTAssertEqual(cursorBeforeSync.last_seq, 10)
        XCTAssertEqual(cursorBeforeSync.last_acked_seq, 10)

        // Step C: Alice syncs -> fetches after_seq=10 -> receives [11, 12] -> applies Bob's 11, skips own 12,
        //         and advances cursor to (12, 12)!
        let sync1 = try await aliceCoord.syncBroadcasts(for: baseSnap)
        XCTAssertEqual(observedAfterSeqs, [10])
        XCTAssertEqual(sync1.receivedMessages.map(\.id), [bobMsgID])
        XCTAssertEqual(sync1.receivedMessages.first?.text, "Bob seq 11 must never be lost!")
        let cursorAfterSync1 = try aliceCoord.cursor(for: groupID)
        XCTAssertEqual(cursorAfterSync1.last_seq, 12)
        XCTAssertEqual(cursorAfterSync1.last_acked_seq, 12)

        // Step D: Now test CompactGroupControl at seq = 13 (Bob adds Carol) + Alice concurrently sends seq = 14!
        let membersRev3 =
            (baseMembers + [GroupsV2Member(userID: carol.account.uuidString.lowercased(), role: .member)])
            .sorted { $0.canonicalUserID < $1.canonicalUserID }
        let addCarolControl = CompactGroupControl(
            groupID: gid, action: .add, epoch: 6, fromRevision: 2, toRevision: 3,
            prevRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 2, members: baseMembers),
            nextRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 3, members: membersRev3),
            delta: CompactGroupControlDelta(
                added: [GroupsV2Member(userID: carol.account.uuidString.lowercased(), role: .member)]),
            actorID: bob.account.uuidString.lowercased(), rotateSenderKey: false)
        let ctrlEnc = try bob.senderKeys.encryptBroadcast(
            Data(addCarolControl.toCanonicalJSON().utf8), groupID: groupID, nowMs: now + 300)
        nextSeq = 13
        appendRelayItem(
            seq: 13, msgID: UUID(), sender: bob, epoch: 6, kind: "control",
            cipherType: ctrlEnc.cipherType, ciphertext: ctrlEnc.ciphertext, ts: now + 300)

        let aliceMsg14 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 5, membershipRevision: 2,
            sender: alice.account, text: "Alice concurrent seq 14", createdAt: now + 400, delivery: .sending)
        let receipt14 = try await aliceCoord.sendBroadcastMessage(aliceMsg14, roster: baseSnap)
        XCTAssertEqual(receipt14.seq, 14)
        XCTAssertEqual(try aliceCoord.cursor(for: groupID).last_seq, 12, "Must not skip seq 13 CompactGroupControl!")

        let sync2 = try await aliceCoord.syncBroadcasts(for: baseSnap)
        XCTAssertEqual(sync2.appliedControls, 1)
        let aliceRoster = try XCTUnwrap(try alice.membership.current(groupID))
        XCTAssertEqual(aliceRoster.revision, 3)
        XCTAssertTrue(aliceRoster.contains(carol.account))
        XCTAssertEqual(try aliceCoord.cursor(for: groupID), GroupBroadcastCursor(last_seq: 14, last_acked_seq: 14))
    }

    // MARK: - 12. Test Audit P1-3: Cross-Sender Replay, Duplicate Non-Spam, Out-of-Order Controls, Conflict & Large-Group SKDM

    func testQuarantineReplayAcrossSendersDuplicateNonSpamOutOfOrderControlsConflictAndLargeGroupSKDM() async throws {
        let root = makeTempRoot("p1-3-fixes")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        let carol = try HardwarePeer(label: "carol", root: root)
        let dave = try HardwarePeer(label: "dave", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            carol.cleanup()
            dave.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try establishPairwise(from: alice, to: bob, now: now, oneTimeIndex: 0)
        try establishPairwise(from: carol, to: bob, now: now, oneTimeIndex: 1)
        let groupID = UUID()
        let gid = groupID.uuidString.lowercased()

        let membersRev2 = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member),
            GroupsV2Member(userID: carol.account.uuidString.lowercased(), role: .member)
        ].sorted { $0.canonicalUserID < $1.canonicalUserID }
        let snapRev2 = GroupSnapshot(
            id: groupID, title: "Replay Room", epoch: 3, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member), carol.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 3, max_members: 250)

        // 1. Cross-sender quarantine replay on bootstrap:
        //    Carol sends Bob her SKDM (no bootstrap) AND broadcasts msgC BEFORE Alice's bootstrap SKDM arrives.
        let carolSK = try carol.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        let carolSealed = try carol.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 3, skdm: carolSK.skdm, keyGeneration: 1, recipients: [bob.member()])
        let carolIncomingSKDM = GroupIncoming(
            id: carolSealed.envelopes[0].id, sender_id: carol.account, sender_device_id: carol.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now),
            cipher_type: carolSealed.envelopes[0].cipher_type, ciphertext: carolSealed.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 3, group_message_id: carolSealed.envelopes[0].id, group_kind: "skdm")
        let bobWorker = GroupsV2CryptoWorker(
            account: bob.account, deviceID: bob.deviceID, store: bob.store,
            membership: bob.membership, senderKeys: bob.senderKeys)
        _ = try bobWorker.receiveIncomingSKDM(carolIncomingSKDM, group: snapRev2, blockedSnapshot: [], nowMs: now)
        XCTAssertNil(try bob.membership.current(groupID), "Carol is not admin and sent no bootstrap")

        let carolMsgID = UUID()
        let carolPayload = GroupV2BroadcastPayload(
            messageID: carolMsgID.uuidString.lowercased(), groupID: gid,
            senderID: carol.account.uuidString.lowercased(), senderDeviceID: carol.deviceID.uuidString.lowercased(),
            epoch: 3, membershipRevision: 2, createdAtMs: now + 50, text: "Carol pre-bootstrap message")
        let carolEnc = try carol.senderKeys.encryptBroadcast(
            try carolPayload.encode(), groupID: groupID, nowMs: now + 50)
        let carolItem = GroupBroadcastItem(
            seq: 1, message_id: carolMsgID, sender_id: carol.account, sender_device_id: carol.deviceID,
            epoch: 3, kind: "message", cipher_type: carolEnc.cipherType, ciphertext: carolEnc.ciphertext,
            created_at: makeISO8601(now + 50), expires_at: makeISO8601(now + 86_400_000))
        let preBootOutcome = try bobWorker.processBroadcastPage(
            items: [carolItem], group: snapRev2, blockedSnapshot: [], nowMs: now + 60)
        XCTAssertTrue(preBootOutcome.receivedMessages.isEmpty)
        XCTAssertEqual(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).count, 1)

        // Now Owner Alice sends her SKDM WITH bootstrap_roster_zlib -> Bob MUST replay Carol's quarantined message too!
        let bootstrapZlib = try BootstrapRosterPacket(
            groupID: gid, epoch: 3, revision: 2, keyGeneration: 1, maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 2, members: membersRev2),
            members: membersRev2
        ).encodeZlib()
        let aliceSK = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now + 70)
        let aliceSealed = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 3, skdm: aliceSK.skdm, keyGeneration: 1, recipients: [bob.member()],
            bootstrapPacketZlib: bootstrapZlib, bootstrapTargets: [bob.account])
        let aliceIncomingSKDM = GroupIncoming(
            id: aliceSealed.envelopes[0].id, sender_id: alice.account, sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 70),
            cipher_type: aliceSealed.envelopes[0].cipher_type, ciphertext: aliceSealed.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 3, group_message_id: aliceSealed.envelopes[0].id, group_kind: "skdm")
        let recovered = try bobWorker.receiveIncomingSKDM(
            aliceIncomingSKDM, group: snapRev2, blockedSnapshot: [], nowMs: now + 80)
        XCTAssertEqual(
            recovered.map(\.id), [carolMsgID],
            "Post-bootstrap quarantine replay must recover quarantined broadcasts across ALL senders, not only item.sender_id"
        )
        XCTAssertTrue(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).isEmpty)

        // 2. Duplicate broadcast (SignalError.duplicatedMessage) MUST NOT quarantine or spam /skdm-request!
        let dupOutcome = try bobWorker.processBroadcastPage(
            items: [carolItem], group: snapRev2, blockedSnapshot: [], nowMs: now + 90)
        XCTAssertTrue(dupOutcome.receivedMessages.isEmpty)
        XCTAssertTrue(
            dupOutcome.missingSenders.isEmpty,
            "Duplicate broadcast must be treated as idempotent without requesting SKDM")
        XCTAssertTrue(
            try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).isEmpty,
            "Duplicate broadcast must never be re-quarantined")

        // 3. Out-of-order CompactGroupControl replay (rev 3->4 arrives before rev 2->3 -> both apply cleanly!).
        let membersRev3 =
            (membersRev2 + [GroupsV2Member(userID: dave.account.uuidString.lowercased(), role: .member)])
            .sorted { $0.canonicalUserID < $1.canonicalUserID }
        let ctrl2to3 = CompactGroupControl(
            groupID: gid, action: .add, epoch: 4, fromRevision: 2, toRevision: 3,
            prevRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 2, members: membersRev2),
            nextRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 3, members: membersRev3),
            delta: CompactGroupControlDelta(
                added: [GroupsV2Member(userID: dave.account.uuidString.lowercased(), role: .member)]),
            actorID: alice.account.uuidString.lowercased(), rotateSenderKey: false)
        let membersRev4 = membersRev3.map {
            $0.canonicalUserID == dave.account.uuidString.lowercased()
                ? GroupsV2Member(userID: $0.canonicalUserID, role: .admin) : $0
        }
        let ctrl3to4 = CompactGroupControl(
            groupID: gid, action: .roleChanged, epoch: 5, fromRevision: 3, toRevision: 4,
            prevRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 3, members: membersRev3),
            nextRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 4, members: membersRev4),
            delta: CompactGroupControlDelta(
                roleChanges: [GroupsV2RoleChange(userID: dave.account.uuidString.lowercased(), newRole: .admin)]),
            actorID: alice.account.uuidString.lowercased(), rotateSenderKey: false)
        let c1Enc = try alice.senderKeys.encryptBroadcast(
            Data(ctrl2to3.toCanonicalJSON().utf8), groupID: groupID, nowMs: now + 100)
        let c2Enc = try alice.senderKeys.encryptBroadcast(
            Data(ctrl3to4.toCanonicalJSON().utf8), groupID: groupID, nowMs: now + 110)
        let itemC2 = GroupBroadcastItem(
            seq: 3, message_id: UUID(), sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 5, kind: "control", cipher_type: c2Enc.cipherType, ciphertext: c2Enc.ciphertext,
            created_at: makeISO8601(now + 110), expires_at: makeISO8601(now + 86_400_000))
        let itemC1 = GroupBroadcastItem(
            seq: 2, message_id: UUID(), sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 4, kind: "control", cipher_type: c1Enc.cipherType, ciphertext: c1Enc.ciphertext,
            created_at: makeISO8601(now + 100), expires_at: makeISO8601(now + 86_400_000))

        // Deliver C2 first -> quarantined without burning ratchet and without requesting SKDM!
        let ooo1 = try bobWorker.processBroadcastPage(
            items: [itemC2], group: snapRev2, blockedSnapshot: [], nowMs: now + 120)
        XCTAssertEqual(ooo1.appliedControls, 0)
        XCTAssertTrue(ooo1.missingSenders.isEmpty)
        XCTAssertEqual(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).count, 1)

        // Deliver C1 next -> C1 applies AND automatically replays quarantined C2 -> roster jumps cleanly to rev 4!
        let ooo2 = try bobWorker.processBroadcastPage(
            items: [itemC1], group: snapRev2, blockedSnapshot: [], nowMs: now + 130)
        XCTAssertEqual(ooo2.appliedControls, 2)
        XCTAssertEqual(try bob.membership.current(groupID)?.revision, 4)
        XCTAssertTrue(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).isEmpty)

        // 4. Roster hash conflict MUST write "group-membership-conflict" (not silent dead-letter)!
        let conflictCtrl = CompactGroupControl(
            groupID: gid, action: .titleRotated, epoch: 6, fromRevision: 4, toRevision: 5,
            prevRosterHash: String(repeating: "A", count: 44),
            nextRosterHash: String(repeating: "B", count: 44),
            delta: CompactGroupControlDelta(titleRotated: true),
            actorID: alice.account.uuidString.lowercased(),
            titleKeyB64: Data(repeating: 7, count: 32).base64EncodedString(),
            rotateSenderKey: false)
        let conflictEnc = try alice.senderKeys.encryptBroadcast(
            Data(conflictCtrl.toCanonicalJSON().utf8), groupID: groupID, nowMs: now + 140)
        let conflictItem = GroupBroadcastItem(
            seq: 4, message_id: UUID(), sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 6, kind: "control", cipher_type: conflictEnc.cipherType, ciphertext: conflictEnc.ciphertext,
            created_at: makeISO8601(now + 140), expires_at: makeISO8601(now + 86_400_000))
        _ = try bobWorker.processBroadcastPage(
            items: [conflictItem], group: snapRev2, blockedSnapshot: [], nowMs: now + 150)
        let conflictWritten = try bob.vault.readTransaction {
            try bob.vault.get("group-membership-conflict", gid) != nil
        }
        XCTAssertTrue(conflictWritten, "Roster hash mismatch must emit group-membership-conflict record")

        // 5. Large-group (> 25 members) incoming SKDM unverified auto-accept parity vs verified/small-group rejection!
        let largeGroupID = UUID()
        var largeMembers: [GroupMember] = [
            alice.member(role: .owner), bob.member(role: .member), carol.member(role: .member),
            dave.member(role: .member)
        ]
        for idx in 4..<26 {
            largeMembers.append(
                GroupMember(
                    user_id: UUID(), display_name: "M\(idx)", username: "m\(idx)",
                    role: .member, joined_epoch: 1, device_id: UUID(), chat_features_version: 1))
        }
        let largeSnap = GroupSnapshot(
            id: largeGroupID, title: "Large 26", epoch: 1, state: "active",
            members: largeMembers, invitations: [], protocol_version: 2, member_count: 26, max_members: 250)
        XCTAssertTrue(largeSnap.largeRoomBehavior.isLargeGroup)

        // Flush Bob's earlier pending OPK batch (already consumed by Alice & Carol) and mint fresh OPKs.
        let priorBobPub = try bob.core.keys.publication(now: now + 190, count: 2)
        try bob.core.keys.published(revision: priorBobPub.revision)
        let bobPub = try bob.core.keys.publication(now: now + 200, count: 6)
        // Reinstall Carol (brand new device + identity!)
        let carolCand = try carol.core.replacementCandidate()
        try carol.core.confirmDeviceReplacement(carolCand)
        let carolReinstalledCore = try MessagingCore(vault: carol.vault)
        let carolReinstalledSK = GroupsV2SenderKeys(vault: carol.vault, core: carolReinstalledCore)
        let carolReq = UUID()
        _ = try carolReinstalledCore.keys.establish(
            peer: bob.account, requestID: carolReq,
            response: ClaimedKeys(
                request_id: carolReq, user_id: bob.account, device_id: bob.deviceID, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))
        let carolNewSK = try carolReinstalledSK.ensureLocalDistributionMessage(groupID: largeGroupID, nowMs: now + 210)
        let carolNewSealed = try carolReinstalledSK.sealSKDMEnvelopes(
            groupID: largeGroupID, epoch: 1, skdm: carolNewSK.skdm, keyGeneration: 1, recipients: [bob.member()])
        let carolNewIncoming = GroupIncoming(
            id: carolNewSealed.envelopes[0].id, sender_id: carol.account,
            sender_device_id: carolReinstalledCore.device.id,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 210),
            cipher_type: carolNewSealed.envelopes[0].cipher_type, ciphertext: carolNewSealed.envelopes[0].ciphertext,
            group_id: largeGroupID, group_epoch: 1, group_message_id: carolNewSealed.envelopes[0].id,
            group_kind: "skdm")

        // Small group (<= 25) MUST still reject unverified reinstalled peer SKDM!
        XCTAssertThrowsError(
            try bob.senderKeys.receivePairwiseSKDMEnvelope(
                carolNewIncoming, nowMs: now + 220, autoAcceptUnverifiedLargeGroup: false)
        ) { err in
            XCTAssertEqual(err as? DurableSignalStore.Failure, .identityChanged)
        }
        // Large group (> 25) MUST auto-accept unverified reinstalled peer SKDM!
        let acceptedCarol = try bob.senderKeys.receivePairwiseSKDMEnvelope(
            carolNewIncoming, nowMs: now + 220, autoAcceptUnverifiedLargeGroup: true)
        XCTAssertNotNil(acceptedCarol)

        // Explicitly verified peer (Dave) MUST NEVER auto-accept even in large group (> 25)!
        try establishPairwise(from: dave, to: bob, now: now + 230, oneTimeIndex: 2)
        let daveOldSK = try dave.senderKeys.ensureLocalDistributionMessage(groupID: largeGroupID, nowMs: now + 230)
        let daveOldSealed = try dave.senderKeys.sealSKDMEnvelopes(
            groupID: largeGroupID, epoch: 1, skdm: daveOldSK.skdm, keyGeneration: 1, recipients: [bob.member()])
        _ = try bob.senderKeys.receivePairwiseSKDMEnvelope(
            GroupIncoming(
                id: daveOldSealed.envelopes[0].id, sender_id: dave.account, sender_device_id: dave.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 230),
                cipher_type: daveOldSealed.envelopes[0].cipher_type, ciphertext: daveOldSealed.envelopes[0].ciphertext,
                group_id: largeGroupID, group_epoch: 1, group_message_id: daveOldSealed.envelopes[0].id,
                group_kind: "skdm"),
            nowMs: now + 230, autoAcceptUnverifiedLargeGroup: true)
        let daveSecNum = try XCTUnwrap(try bob.core.securityNumber(peer: dave.account))
        try bob.core.setIdentityVerified(true, peer: dave.account, compared: daveSecNum)

        let daveCand = try dave.core.replacementCandidate()
        try dave.core.confirmDeviceReplacement(daveCand)
        let daveReinstalledCore = try MessagingCore(vault: dave.vault)
        let daveReinstalledSK = GroupsV2SenderKeys(vault: dave.vault, core: daveReinstalledCore)
        let daveReq = UUID()
        _ = try daveReinstalledCore.keys.establish(
            peer: bob.account, requestID: daveReq,
            response: ClaimedKeys(
                request_id: daveReq, user_id: bob.account, device_id: bob.deviceID, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[3]))
        let daveNewSK = try daveReinstalledSK.ensureLocalDistributionMessage(groupID: largeGroupID, nowMs: now + 240)
        let daveNewSealed = try daveReinstalledSK.sealSKDMEnvelopes(
            groupID: largeGroupID, epoch: 1, skdm: daveNewSK.skdm, keyGeneration: 2, recipients: [bob.member()])
        XCTAssertThrowsError(
            try bob.senderKeys.receivePairwiseSKDMEnvelope(
                GroupIncoming(
                    id: daveNewSealed.envelopes[0].id, sender_id: dave.account,
                    sender_device_id: daveReinstalledCore.device.id,
                    recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 240),
                    cipher_type: daveNewSealed.envelopes[0].cipher_type,
                    ciphertext: daveNewSealed.envelopes[0].ciphertext,
                    group_id: largeGroupID, group_epoch: 1, group_message_id: daveNewSealed.envelopes[0].id,
                    group_kind: "skdm"),
                nowMs: now + 240, autoAcceptUnverifiedLargeGroup: true)
        ) { err in
            XCTAssertEqual(err as? DurableSignalStore.Failure, .identityChanged)
        }
    }

    // MARK: - 13. Test Audit P1-4: Key-Generation Rotation Race (Both Directions) & Cold-Start Mid-SKDM Recovery

    func testKeyGenerationRotationRaceBothDirectionsAndColdStartMidSKDMRecovery() async throws {
        let root = makeTempRoot("p1-4-keygen-coldstart")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        let carol = try HardwarePeer(label: "carol", root: root)
        let dave = try HardwarePeer(label: "dave", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            carol.cleanup()
            dave.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try establishPairwise(from: alice, to: bob, now: now, oneTimeIndex: 0)
        try establishPairwise(from: alice, to: carol, now: now, oneTimeIndex: 0)
        let groupID = UUID()
        let gid = groupID.uuidString.lowercased()

        let members = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member),
            GroupsV2Member(userID: carol.account.uuidString.lowercased(), role: .member)
        ].sorted { $0.canonicalUserID < $1.canonicalUserID }
        let snap = GroupSnapshot(
            id: groupID, title: "KeyGen Race", epoch: 2, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member), carol.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
        let pkt = BootstrapRosterPacket(
            groupID: gid, epoch: 2, revision: 1, keyGeneration: 1, maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 1, members: members),
            members: members)
        for peer in [bob, carol] {
            try peer.vault.transaction {
                _ = try peer.membership.bootstrapFromPacketInTransaction(
                    pkt, authenticatedSender: alice.account, serverGroup: snap)
            }
        }

        // Alice creates KeyGen 1 and delivers SKDM_1 to both Bob and Carol.
        let gen1 = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        try bob.senderKeys.processIncomingSKDM(gen1.skdm.serialize(), from: alice.account, groupID: groupID)
        try carol.senderKeys.processIncomingSKDM(gen1.skdm.serialize(), from: alice.account, groupID: groupID)

        // Alice encrypts M1 under KeyGen 1.
        let m1ID = UUID()
        let m1Enc = try alice.senderKeys.encryptBroadcast(
            try GroupV2BroadcastPayload(
                messageID: m1ID.uuidString.lowercased(), groupID: gid,
                senderID: alice.account.uuidString.lowercased(), senderDeviceID: alice.deviceID.uuidString.lowercased(),
                epoch: 2, membershipRevision: 1, createdAtMs: now + 10, text: "Old epoch KeyGen 1 message"
            ).encode(), groupID: groupID, nowMs: now + 10)
        let m1Item = GroupBroadcastItem(
            seq: 1, message_id: m1ID, sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 2, kind: "message", cipher_type: m1Enc.cipherType, ciphertext: m1Enc.ciphertext,
            created_at: makeISO8601(now + 10), expires_at: makeISO8601(now + 86_400_000))

        // Alice rotates to KeyGen 2 and encrypts M2 under KeyGen 2!
        let gen2 = try alice.senderKeys.rotateLocalSenderKey(groupID: groupID, nowMs: now + 20)
        XCTAssertEqual(gen2.meta.key_generation, 2)
        let m2ID = UUID()
        let m2Enc = try alice.senderKeys.encryptBroadcast(
            try GroupV2BroadcastPayload(
                messageID: m2ID.uuidString.lowercased(), groupID: gid,
                senderID: alice.account.uuidString.lowercased(), senderDeviceID: alice.deviceID.uuidString.lowercased(),
                epoch: 2, membershipRevision: 1, createdAtMs: now + 30, text: "New epoch KeyGen 2 message"
            ).encode(), groupID: groupID, nowMs: now + 30)
        let m2Item = GroupBroadcastItem(
            seq: 2, message_id: m2ID, sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 2, kind: "message", cipher_type: m2Enc.cipherType, ciphertext: m2Enc.ciphertext,
            created_at: makeISO8601(now + 30), expires_at: makeISO8601(now + 86_400_000))

        // Direction 1 (Bob): Receives M2 (KeyGen 2) BEFORE SKDM_2 -> MUST quarantine & request SKDM, then recover on SKDM_2!
        let bobWorker = GroupsV2CryptoWorker(
            account: bob.account, deviceID: bob.deviceID, store: bob.store,
            membership: bob.membership, senderKeys: bob.senderKeys)
        let bobRace = try bobWorker.processBroadcastPage(
            items: [m2Item], group: snap, blockedSnapshot: [], nowMs: now + 40)
        XCTAssertTrue(bobRace.receivedMessages.isEmpty)
        XCTAssertTrue(
            bobRace.missingSenders.contains(alice.account), "Unknown new-epoch chain must trigger SKDM request")
        XCTAssertEqual(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).count, 1)

        // Deliver SKDM_2 to Bob -> M2 decrypts immediately!
        let sealedGen2 = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 2, skdm: gen2.skdm, keyGeneration: 2, recipients: [bob.member(), carol.member()])
        let bobEnv = try XCTUnwrap(sealedGen2.envelopes.first { $0.recipient_id == bob.account })
        let bobRecovered = try bobWorker.receiveIncomingSKDM(
            GroupIncoming(
                id: bobEnv.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 50),
                cipher_type: bobEnv.cipher_type, ciphertext: bobEnv.ciphertext,
                group_id: groupID, group_epoch: 2, group_message_id: bobEnv.id, group_kind: "skdm"),
            group: snap, blockedSnapshot: [], nowMs: now + 50)
        XCTAssertEqual(bobRecovered.map(\.id), [m2ID])
        XCTAssertEqual(bobRecovered.first?.text, "New epoch KeyGen 2 message")

        // Direction 2 (Carol): Receives SKDM_2 FIRST, THEN syncs [M1 (KeyGen 1), M2 (KeyGen 2)] -> BOTH decrypt cleanly!
        let carolWorker = GroupsV2CryptoWorker(
            account: carol.account, deviceID: carol.deviceID, store: carol.store,
            membership: carol.membership, senderKeys: carol.senderKeys)
        let carolEnv = try XCTUnwrap(sealedGen2.envelopes.first { $0.recipient_id == carol.account })
        _ = try carolWorker.receiveIncomingSKDM(
            GroupIncoming(
                id: carolEnv.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: carol.deviceID, created_at: makeISO8601(now + 60),
                cipher_type: carolEnv.cipher_type, ciphertext: carolEnv.ciphertext,
                group_id: groupID, group_epoch: 2, group_message_id: carolEnv.id, group_kind: "skdm"),
            group: snap, blockedSnapshot: [], nowMs: now + 60)
        let carolSync = try carolWorker.processBroadcastPage(
            items: [m1Item, m2Item], group: snap, blockedSnapshot: [], nowMs: now + 70)
        XCTAssertEqual(carolSync.receivedMessages.map(\.id), [m1ID, m2ID])
        XCTAssertEqual(
            carolSync.receivedMessages.map(\.text), ["Old epoch KeyGen 1 message", "New epoch KeyGen 2 message"])

        // 3. Cold-start recovery mid-SKDM distribution:
        //    Record distributed for Bob + skip backoff for Carol, leave Dave pending, close & reopen Alice's vault!
        try alice.senderKeys.recordDistributed(groupID: groupID, delivered: [(bob.account, bob.deviceID)])
        try alice.senderKeys.recordSkipBackoff(
            groupID: groupID, entries: [(carol.account, carol.deviceID, .queueFull)], nowMs: now + 80)
        let aliceAccount = alice.account
        let aliceDir = alice.directory
        try alice.vault.close()

        let reopenedVault = try MessageVault(account: aliceAccount, directory: aliceDir)
        defer { try? reopenedVault.close() }
        let reopenedCore = try MessagingCore(vault: reopenedVault)
        let reopenedSK = GroupsV2SenderKeys(vault: reopenedVault, core: reopenedCore)
        let afterRestart = try reopenedSK.ensureLocalDistributionMessage(groupID: groupID, nowMs: now + 90)
        XCTAssertFalse(afterRestart.rotated, "Cold start mid-SKDM must NOT needlessly rotate Sender Key")
        XCTAssertEqual(afterRestart.meta.key_generation, 2)
        let remaining = try reopenedSK.recipientsNeedingDistribution(
            groupID: groupID,
            activeMembers: [alice.member(role: .owner), bob.member(), carol.member(), dave.member()],
            blockedPeers: [], nowMs: now + 95)
        XCTAssertEqual(
            remaining.map(\.user_id), [dave.account],
            "After cold start, already-delivered Bob and backed-off Carol must be skipped, resuming ONLY Dave")
    }

    // MARK: - 14. GroupsSession+V2, GroupsV2BroadcastCodec, Broadcast Failure Surfacing & Device Replacement Wipe

    func testGroupsSessionV2BroadcastFailureSurfacingCodecRoundTripAndDeviceReplacementWipe() async throws {
        let root = makeTempRoot("p1-5-6-session-v2")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        let carol = try HardwarePeer(label: "carol", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            carol.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try establishPairwise(from: alice, to: bob, now: now, oneTimeIndex: 0)
        let groupID = UUID()
        let gid = groupID.uuidString.lowercased()

        // 1. GroupsV2BroadcastCodec full round-trip (attachments + reaction + collab + callMe + paymentRequest).
        let snapAB = GroupSnapshot(
            id: groupID, title: "Codec Room", epoch: 1, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let baseMsgID = UUID()
        let paymentReq = PaymentRequestPayload(
            splitID: UUID().uuidString.lowercased(),
            groupID: gid,
            title: "Dinner",
            amountMinor: 2500,
            currency: "USD",
            memo: "Dinner split",
            creditorID: alice.account.uuidString.lowercased(),
            creditorRails: [PaymentRail(kind: .venmo, handle: "alice-vipi", currency: "USD", priority: 1)])
        let callMe = CallMePayload(
            id: UUID().uuidString.lowercased(),
            action: .request,
            urgency: .soon,
            window: .whenFree,
            expiresAtMs: now + 3_600_000,
            topic: "Quick sync")
        let richMsg = GroupMessage(
            id: baseMsgID, groupID: groupID, epoch: 1, membershipRevision: 1,
            sender: alice.account, text: "Split dinner & call me", createdAt: now, delivery: .sending,
            paymentRequest: paymentReq, callMe: callMe)
        let encodedBytes = try alice.vault.readTransaction {
            try GroupsV2BroadcastCodec.encodePayloadInTransaction(
                message: richMsg, roster: snapAB, account: alice.account, deviceID: alice.deviceID,
                behavior: snapAB.largeRoomBehavior, vault: alice.vault, nowMs: now)
        }
        let (decodedMsg, inserted) = try bob.vault.transaction {
            try GroupsV2BroadcastCodec.applyMessagePlaintextInTransaction(
                encodedBytes,
                item: GroupBroadcastItem(
                    seq: 1, message_id: baseMsgID, sender_id: alice.account, sender_device_id: alice.deviceID,
                    epoch: 1, kind: "message", cipher_type: 7, ciphertext: Data(repeating: 1, count: 40),
                    created_at: makeISO8601(now), expires_at: makeISO8601(now + 86_400_000)),
                group: snapAB, store: bob.store, nowMs: now)
        }
        XCTAssertTrue(inserted)
        XCTAssertEqual(decodedMsg.text, "Split dinner & call me")
        XCTAssertEqual(decodedMsg.paymentRequest?.amountMinor, 2500)
        // R4-P1-30: Group broadcasts MUST ignore 1:1 Call-Me payloads.
        XCTAssertNil(decodedMsg.callMe)

        // 2. GroupsSession+V2: verify broadcastCompactControl failure is NEVER swallowed in
        //    approvePendingJoinRequests, changeV2, and leaveV2!
        let joinReqID = UUID()
        var failBroadcast = true
        var leaveEndpointCalled = false
        var declinedID: UUID?
        var skdmSent = false
        var seqCounter = 0

        let membersABJSON: [[String: Any]] = [
            [
                "user_id": alice.account.uuidString.lowercased(), "display_name": "Alice",
                "username": "alice", "role": "owner", "joined_epoch": 1,
                "device_id": alice.deviceID.uuidString.lowercased(), "chat_features_version": 1
            ],
            [
                "user_id": bob.account.uuidString.lowercased(), "display_name": "Bob",
                "username": "bob", "role": "member", "joined_epoch": 1,
                "device_id": bob.deviceID.uuidString.lowercased(), "chat_features_version": 1
            ]
        ]
        let membersABCJSON =
            membersABJSON + [
                [
                    "user_id": carol.account.uuidString.lowercased(), "display_name": "Carol",
                    "username": "carol", "role": "member", "joined_epoch": 2,
                    "device_id": carol.deviceID.uuidString.lowercased(), "chat_features_version": 1
                ]
            ]

        let sessionRelay = LocalV2RelayTransport { method, path, _, body in
            if method == "POST", path == "/v1/groups/\(gid)/join-requests/approve" {
                return try JSONSerialization.data(withJSONObject: [
                    "id": gid, "title": "Codec Room", "epoch": 2, "state": "active",
                    "members": membersABCJSON, "invitations": [], "protocol_version": 2,
                    "member_count": 3, "max_members": 250
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/join-requests/\(joinReqID.uuidString.lowercased())/decline"
            {
                declinedID = joinReqID
                return try JSONSerialization.data(withJSONObject: [
                    "declined": true, "request_id": joinReqID.uuidString.lowercased(), "epoch": 3
                ])
            }
            if method == "GET", path == "/v1/groups/\(gid)" {
                return try JSONSerialization.data(withJSONObject: [
                    "id": gid, "title": "Codec Room", "epoch": 3, "state": "active",
                    "members": membersABJSON, "invitations": [], "protocol_version": 2,
                    "member_count": 2, "max_members": 250
                ])
            }
            if method == "PATCH", path == "/v1/groups/\(gid)" {
                return try JSONSerialization.data(withJSONObject: [
                    "snapshot": [
                        "id": gid, "title": "Renamed", "epoch": 4, "state": "active",
                        "members": membersABJSON, "invitations": [], "protocol_version": 2,
                        "member_count": 2, "max_members": 250
                    ]
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/keys/claim" {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "bundles": [], "skipped": []
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/skdm" {
                skdmSent = true
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "epoch": 2, "delivered": [bob.account.uuidString.lowercased()],
                    "skipped_blocked": [], "skipped_stale_device": []
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/broadcast" {
                if failBroadcast {
                    throw ServiceFailure(status: 503, code: "service_unavailable")
                }
                seqCounter += 1
                let obj = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "seq": seqCounter, "message_id": obj["message_id"] as! String,
                    "epoch": obj["expected_epoch"] as! Int, "kind": obj["kind"] as! String,
                    "created_at": self.makeISO8601(now), "expires_at": self.makeISO8601(now + 86_400_000),
                    "admitted": true
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/leave" {
                leaveEndpointCalled = true
                return try JSONSerialization.data(withJSONObject: ["left": true])
            }
            XCTFail("Unexpected session relay call: \(method) \(path)")
            throw GroupsFailure.invalidResponse
        }

        try alice.vault.transaction {
            let initMembers = [
                GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
            ]
            let initPkt = BootstrapRosterPacket(
                groupID: gid, epoch: 1, revision: 1, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 1, members: initMembers),
                members: initMembers)
            _ = try alice.membership.bootstrapFromPacketInTransaction(
                initPkt, authenticatedSender: alice.account, serverGroup: snapAB)
        }
        let aliceSession = try GroupsSession(
            account: alice.account,
            api: GroupsAPI(transport: sessionRelay, device: alice.core.device),
            store: alice.store,
            crypto: GroupsCrypto(vault: alice.vault, core: alice.core, store: alice.store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { aliceSession.close() }
        try aliceSession.put(snapAB)

        // 2a. approvePendingJoinRequests fails & surfaces notice when broadcastCompactControl fails!
        let approveFailed = await aliceSession.approvePendingJoinRequests(snapAB, requestIDs: [joinReqID])
        XCTAssertFalse(approveFailed, "approvePendingJoinRequests must NOT swallow broadcastCompactControl failure")
        XCTAssertNotNil(aliceSession.notice)

        // 2b. changeV2 (rename) fails & surfaces notice when broadcastCompactControl fails!
        let titleKey = GroupTitleCrypto.newKey()
        let encTitle = try GroupTitleCrypto.encrypt("Renamed", keyData: titleKey)
        let renameFailed = await aliceSession.changeV2(
            snapAB, method: "PATCH", suffix: "",
            fields: ["encrypted_title": encTitle.base64EncodedString()], titleKey: titleKey)
        XCTAssertFalse(renameFailed, "changeV2 must NOT swallow broadcastCompactControl failure")
        XCTAssertNotNil(aliceSession.notice)

        // 2c. declinePendingJoinRequest & handleSKDMRequestedEvent succeed cleanly.
        let declined = await aliceSession.declinePendingJoinRequest(snapAB, requestID: joinReqID)
        XCTAssertTrue(declined)
        XCTAssertEqual(declinedID, joinReqID)
        await aliceSession.handleSKDMRequestedEvent(
            groupID: groupID, requesterID: bob.account, requesterDeviceID: bob.deviceID)
        XCTAssertTrue(skdmSent)

        // 2d. leaveV2 fails & surfaces notice (without calling /leave) when broadcastCompactControl fails!
        let bobSnap = GroupSnapshot(
            id: groupID, title: "Codec Room", epoch: 1, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        try bob.vault.transaction {
            let initMembers = [
                GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
            ]
            let initPkt = BootstrapRosterPacket(
                groupID: gid, epoch: 1, revision: 1, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 1, members: initMembers),
                members: initMembers)
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                initPkt, authenticatedSender: alice.account, serverGroup: bobSnap)
        }
        let bobSession = try GroupsSession(
            account: bob.account,
            api: GroupsAPI(transport: sessionRelay, device: bob.core.device),
            store: bob.store,
            crypto: GroupsCrypto(vault: bob.vault, core: bob.core, store: bob.store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { bobSession.close() }
        try bobSession.put(bobSnap)

        let leaveFailed = await bobSession.leaveV2(bobSnap)
        XCTAssertFalse(leaveFailed, "leaveV2 must NOT swallow broadcastCompactControl failure")
        XCTAssertNotNil(bobSession.notice)
        XCTAssertFalse(leaveEndpointCalled)

        // Now allow broadcast -> leaveV2 succeeds!
        failBroadcast = false
        let leaveOk = await bobSession.leaveV2(bobSnap)
        XCTAssertTrue(leaveOk)
        XCTAssertTrue(leaveEndpointCalled)

        // 3. Device replacement wipe (Test Audit P1-5): EVERY Groups v2 device vault kind MUST be wiped!
        let replacePeer = try HardwarePeer(label: "replace", root: root)
        defer { replacePeer.cleanup() }
        try replacePeer.vault.transaction {
            for kind in GroupsV2SenderKeys.allDeviceVaultKinds {
                try replacePeer.vault.put(kind, "\(gid)/entry", Data("seeded-\(kind)".utf8))
            }
        }
        let cand = try replacePeer.core.replacementCandidate()
        try replacePeer.core.confirmDeviceReplacement(cand)
        try replacePeer.vault.readTransaction {
            for kind in GroupsV2SenderKeys.allDeviceVaultKinds {
                XCTAssertTrue(
                    try replacePeer.vault.ids(kind).isEmpty,
                    "confirmDeviceReplacement must wipe all '\(kind)' rows")
            }
        }
    }

    func testBackToBackThreeMemberApproveJoinBootstrapsBothWithoutManualResync() async throws {
        let root = makeTempRoot("b2b-approve")
        defer { try? FileManager.default.removeItem(at: root) }
        let admin = try HardwarePeer(label: "maya", root: root)
        let memberA = try HardwarePeer(label: "kenji", root: root)
        let memberB = try HardwarePeer(label: "alex", root: root)
        defer {
            admin.cleanup()
            memberA.cleanup()
            memberB.cleanup()
        }
        let groupID = UUID()
        let gid = groupID.uuidString.lowercased()
        let serverMembers = [
            admin.member(role: .owner),
            memberA.member(role: .member),
            memberB.member(role: .member)
        ]
        let serverSnap = GroupSnapshot(
            id: groupID, title: "Kyoto Trip", epoch: 2, state: "active",
            members: serverMembers, invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
        let adminOnlySnap = GroupSnapshot(
            id: groupID, title: "Kyoto Trip", epoch: 2, state: "active",
            members: [admin.member(role: .owner)], invitations: [],
            protocol_version: 2, member_count: 1, max_members: 250)
        try admin.vault.transaction {
            let initMembers = [GroupsV2Member(userID: admin.account.uuidString.lowercased(), role: .owner)]
            let pkt = BootstrapRosterPacket(
                groupID: gid, epoch: 2, revision: 1, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 1, members: initMembers),
                members: initMembers)
            _ = try admin.membership.bootstrapFromPacketInTransaction(
                pkt, authenticatedSender: admin.account, serverGroup: adminOnlySnap)
        }
        try memberA.store.save(serverSnap)
        try memberB.store.save(serverSnap)

        let now: Int64 = 1_765_670_400_000
        let nowISO = makeISO8601(now)
        let expISO = makeISO8601(now + 7 * 86_400_000)
        try establishPairwise(from: admin, to: memberA, now: now, oneTimeIndex: 0)
        try establishPairwise(from: admin, to: memberB, now: now, oneTimeIndex: 1)

        let lock = NSLock()
        var pendingSKDMs: [UUID: [GroupIncoming]] = [:]
        var broadcasts: [GroupBroadcastItem] = []
        var seqCounter = 0
        var skdmRequestCount = 0

        func makeRelay(for actor: HardwarePeer) -> LocalV2RelayTransport {
            LocalV2RelayTransport { method, path, query, body in
                if method == "GET" && path == "/v1/groups/\(gid)" {
                    return try JSONEncoder().encode(serverSnap)
                }
                if method == "POST" && path == "/v1/groups/\(gid)/keys/claim" {
                    return try JSONSerialization.data(withJSONObject: [
                        "group_id": gid, "bundles": [], "skipped": []
                    ])
                }
                if method == "POST" && path == "/v1/groups/\(gid)/skdm" {
                    let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                    let envs = (obj?["envelopes"] as? [[String: Any]]) ?? []
                    var delivered: [String] = []
                    lock.withLock {
                        for env in envs {
                            guard let recipStr = env["recipient_id"] as? String,
                                let recipID = UUID(uuidString: recipStr),
                                let recipDevStr = env["recipient_device_id"] as? String,
                                let recipDevID = UUID(uuidString: recipDevStr),
                                let envIDStr = env["id"] as? String,
                                let envID = UUID(uuidString: envIDStr),
                                let ctB64 = env["ciphertext"] as? String,
                                let ct = Data(base64Encoded: ctB64),
                                let cipherType = env["cipher_type"] as? Int
                            else { continue }
                            pendingSKDMs[recipID, default: []].append(
                                GroupIncoming(
                                    id: envID, sender_id: actor.account, sender_device_id: actor.deviceID,
                                    recipient_device_id: recipDevID, created_at: nowISO,
                                    cipher_type: cipherType, ciphertext: ct,
                                    group_id: groupID, group_epoch: 2,
                                    group_message_id: envID, group_kind: "skdm"))
                            delivered.append(recipStr)
                        }
                    }
                    return try JSONSerialization.data(withJSONObject: [
                        "group_id": gid, "epoch": 2,
                        "delivered": delivered, "skipped_blocked": [], "skipped_stale_device": []
                    ])
                }
                if method == "POST" && path == "/v1/groups/\(gid)/broadcast" {
                    let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                    let msgID = UUID(uuidString: (obj?["message_id"] as? String) ?? "") ?? UUID()
                    let kind = (obj?["kind"] as? String) ?? "message"
                    let ct = Data(base64Encoded: (obj?["ciphertext"] as? String) ?? "") ?? Data()
                    let cipherType = (obj?["cipher_type"] as? Int) ?? 7
                    let seq: Int = lock.withLock {
                        seqCounter += 1
                        let next = seqCounter
                        broadcasts.append(
                            GroupBroadcastItem(
                                seq: next, message_id: msgID, sender_id: actor.account,
                                sender_device_id: actor.deviceID, epoch: 2, kind: kind,
                                cipher_type: cipherType, ciphertext: ct, attachment_ids: [],
                                silent: kind == "control",
                                created_at: nowISO, expires_at: expISO))
                        return next
                    }
                    return try JSONSerialization.data(withJSONObject: [
                        "admitted": true, "group_id": gid, "message_id": msgID.uuidString.lowercased(),
                        "seq": seq, "epoch": 2, "kind": kind,
                        "created_at": nowISO, "expires_at": expISO
                    ])
                }
                if method == "GET" && path == "/v1/groups/\(gid)/broadcast" {
                    let after = query["after_seq"].flatMap(Int.init) ?? 0
                    let (slice, latestSeq) = lock.withLock {
                        (broadcasts.filter { $0.seq > after }, broadcasts.count)
                    }
                    let encodedMsgs: [[String: Any]] = slice.map { item in
                        [
                            "seq": item.seq,
                            "message_id": item.message_id.uuidString.lowercased(),
                            "sender_id": item.sender_id.uuidString.lowercased(),
                            "sender_device_id": item.sender_device_id.uuidString.lowercased(),
                            "epoch": item.epoch,
                            "kind": item.kind,
                            "cipher_type": item.cipher_type,
                            "ciphertext": item.ciphertext.base64EncodedString(),
                            "attachment_ids": [],
                            "silent": item.silent,
                            "created_at": item.created_at,
                            "expires_at": item.expires_at
                        ]
                    }
                    return try JSONSerialization.data(withJSONObject: [
                        "group_id": gid, "latest_seq": latestSeq, "joined_seq": 0,
                        "last_acked_seq": 0, "has_more": false, "messages": encodedMsgs
                    ])
                }
                if method == "POST" && path == "/v1/groups/\(gid)/broadcast/ack" {
                    let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                    let seq = (obj?["last_acked_seq"] as? Int) ?? 0
                    return try JSONSerialization.data(withJSONObject: ["last_acked_seq": seq])
                }
                if method == "POST" && path == "/v1/groups/\(gid)/skdm-request" {
                    lock.withLock { skdmRequestCount += 1 }
                    return try JSONSerialization.data(withJSONObject: [
                        "group_id": gid,
                        "requester_id": actor.account.uuidString.lowercased(),
                        "requester_device_id": actor.deviceID.uuidString.lowercased(),
                        "notified": [admin.account.uuidString.lowercased()],
                        "skipped": []
                    ])
                }
                XCTFail("Unexpected relay call: \(method) \(path)")
                throw GroupsFailure.invalidResponse
            }
        }

        let adminCoord = GroupsV2Coordinator(
            account: admin.account, api: GroupsAPI(transport: makeRelay(for: admin), device: admin.core.device),
            store: admin.store, membership: admin.membership, core: admin.core,
            nowMsProvider: { now }, certNowMsProvider: { now })
        let memberACoord = GroupsV2Coordinator(
            account: memberA.account, api: GroupsAPI(transport: makeRelay(for: memberA), device: memberA.core.device),
            store: memberA.store, membership: memberA.membership, core: memberA.core,
            nowMsProvider: { now }, certNowMsProvider: { now })
        let memberBCoord = GroupsV2Coordinator(
            account: memberB.account, api: GroupsAPI(transport: makeRelay(for: memberB), device: memberB.core.device),
            store: memberB.store, membership: memberB.membership, core: memberB.core,
            nowMsProvider: { now }, certNowMsProvider: { now })
        defer {
            adminCoord.close()
            memberACoord.close()
            memberBCoord.close()
        }

        // Back-to-back approve A (partial roster vs server's 3 members) then immediately approve B!
        let mA = GroupsV2Member(userID: memberA.account.uuidString.lowercased(), role: .member)
        let mB = GroupsV2Member(userID: memberB.account.uuidString.lowercased(), role: .member)
        let adminMember = GroupsV2Member(userID: admin.account.uuidString.lowercased(), role: .owner)
        let rev1 = [adminMember]
        let rev2 = [adminMember, mA].sorted { $0.canonicalUserID < $1.canonicalUserID }
        let rev3 = [adminMember, mA, mB].sorted { $0.canonicalUserID < $1.canonicalUserID }
        let ctrlA = CompactGroupControl(
            groupID: gid, action: .add, epoch: 2, fromRevision: 1, toRevision: 2,
            prevRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 1, members: rev1),
            nextRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 2, members: rev2),
            delta: CompactGroupControlDelta(added: [mA]), actorID: admin.account.uuidString.lowercased())
        _ = try await adminCoord.broadcastCompactControl(ctrlA, roster: serverSnap, newJoiners: [memberA.account])
        let metaAfterA = try admin.senderKeys.meta(for: groupID)
        XCTAssertTrue(metaAfterA?.pending_bootstrap_peers?.contains(memberA.account.uuidString.lowercased()) == true)

        let ctrlB = CompactGroupControl(
            groupID: gid, action: .add, epoch: 2, fromRevision: 2, toRevision: 3,
            prevRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 2, members: rev2),
            nextRosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 3, members: rev3),
            delta: CompactGroupControlDelta(added: [mB]), actorID: admin.account.uuidString.lowercased())
        _ = try await adminCoord.broadcastCompactControl(ctrlB, roster: serverSnap, newJoiners: [memberB.account])
        let metaAfterB = try admin.senderKeys.meta(for: groupID)
        XCTAssertNil(metaAfterB?.pending_bootstrap_peers, "Both A and B must clear once matching 3-member packet sends")

        // Deliver queued SKDMs to both A and B — ZERO manual sendResyncToMember!
        let (aEnvs, bEnvs): ([GroupIncoming], [GroupIncoming]) = lock.withLock {
            let a = pendingSKDMs.removeValue(forKey: memberA.account) ?? []
            let b = pendingSKDMs.removeValue(forKey: memberB.account) ?? []
            return (a, b)
        }
        for env in aEnvs { _ = try await memberACoord.receiveIncomingSKDMAsync(env, group: serverSnap) }
        for env in bEnvs { _ = try await memberBCoord.receiveIncomingSKDMAsync(env, group: serverSnap) }
        XCTAssertNotNil(try memberA.membership.current(groupID), "Member A must bootstrap cleanly")
        XCTAssertNotNil(try memberB.membership.current(groupID), "Member B must bootstrap cleanly")

        // Admin sends 2 messages -> BOTH A and B decrypt cleanly!
        let msg1 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 3, sender: admin.account,
            text: "Booked our ryokan near Kiyomizu-dera!", createdAt: now + 100, delivery: .sending)
        let msg2 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 3, sender: admin.account,
            text: "Check-in starts at 3pm on Friday.", createdAt: now + 200, delivery: .sending)
        _ = try await adminCoord.sendBroadcastMessage(msg1, roster: serverSnap)
        _ = try await adminCoord.sendBroadcastMessage(msg2, roster: serverSnap)
        let syncA = try await memberACoord.syncBroadcasts(for: serverSnap)
        let syncB = try await memberBCoord.syncBroadcasts(for: serverSnap)
        XCTAssertEqual(Set(syncA.receivedMessages.map { $0.text }), Set([msg1.text, msg2.text]))
        XCTAssertEqual(Set(syncB.receivedMessages.map { $0.text }), Set([msg1.text, msg2.text]))

        // Verify epoch-bump bypasses 60s bootstrapRequestThrottleMs!
        let fresh = try HardwarePeer(label: "fresh", root: root)
        defer { fresh.cleanup() }
        var nowVal: Int64 = 10_000
        let freshCoord = GroupsV2Coordinator(
            account: fresh.account, api: GroupsAPI(transport: makeRelay(for: fresh), device: fresh.core.device),
            store: fresh.store, membership: fresh.membership, core: fresh.core,
            nowMsProvider: { nowVal })
        defer { freshCoord.close() }
        let req1 = await freshCoord.requestBootstrapIfNeeded(for: serverSnap)
        XCTAssertTrue(req1)
        nowVal += 1_000
        let req2 = await freshCoord.requestBootstrapIfNeeded(for: serverSnap)
        XCTAssertFalse(req2, "Same epoch must remain throttled inside 60s window")
        let bumped = GroupSnapshot(
            id: groupID, title: "Kyoto Trip", epoch: 3, state: "active",
            members: serverMembers, invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
        let req3 = await freshCoord.requestBootstrapIfNeeded(for: bumped)
        XCTAssertTrue(req3, "Epoch advance MUST bypass 60s bootstrap throttle")
        let finalReqCount = lock.withLock { skdmRequestCount }
        XCTAssertEqual(finalReqCount, 2)
    }
}
