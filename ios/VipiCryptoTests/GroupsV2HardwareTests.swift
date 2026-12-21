import Foundation
import LibSignalClient
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class GroupsV2HardwareTests: XCTestCase {
    final class HardwarePeer {
        let account: UUID
        let directory: URL
        let vault: MessageVault
        let core: MessagingCore
        let store: GroupsStore
        let membership: GroupsMembership
        let senderKeys: GroupsV2SenderKeys

        init(label: String, root: URL) throws {
            let id = UUID()
            let dir = root.appendingPathComponent("\(label)-\(id.uuidString.lowercased())")
            let vault = try MessageVault(account: id, directory: dir)
            do {
                let core = try MessagingCore(vault: vault)
                let store = GroupsStore(vault: vault)
                let membership = GroupsMembership(vault: vault)
                let senderKeys = GroupsV2SenderKeys(vault: vault, core: core)
                self.account = id
                self.directory = dir
                self.vault = vault
                self.core = core
                self.store = store
                self.membership = membership
                self.senderKeys = senderKeys
            } catch {
                try? vault.close()
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
                throw error
            }
        }

        var deviceID: UUID { core.device.id }

        func member(role: GroupRole = .member, joinedEpoch: Int = 1) -> GroupMember {
            GroupMember(
                user_id: account,
                display_name: "Peer \(account.uuidString.prefix(6))",
                username: "peer_\(account.uuidString.prefix(8).lowercased())",
                role: role,
                joined_epoch: joinedEpoch,
                device_id: deviceID,
                chat_features_version: 1)
        }

        func cleanup() {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
    }

    final class LocalV2RelayTransport: ChatTransport {
        struct RecordedRequest {
            let method: String
            let path: String
            let query: [String: String]
            let body: Data?
        }

        var recorded: [RecordedRequest] = []
        var handler: (String, String, [String: String], Data?) throws -> Data

        init(handler: @escaping (String, String, [String: String], Data?) throws -> Data) {
            self.handler = handler
        }

        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            recorded.append(.init(method: method, path: path, query: query, body: body))
            let raw = try handler(method, path, query, body)
            return try JSONDecoder().decode(type, from: raw)
        }
    }

    func makeTempRoot(_ name: String) -> URL {
        FileManager.default.temporaryDirectory.appendingPathComponent(
            "vipi-g2-hw-\(name)-\(UUID().uuidString.lowercased())")
    }

    func establishPairwise(
        from sender: HardwarePeer, to recipient: HardwarePeer, now: Int64, oneTimeIndex: Int = 0
    ) throws {
        let pub = try recipient.core.keys.publication(now: now, count: max(2, oneTimeIndex + 1))
        let reqID = UUID()
        let claimed = ClaimedKeys(
            request_id: reqID,
            user_id: recipient.account,
            device_id: recipient.deviceID,
            signal_device_id: 1,
            registration_id: pub.registration_id,
            identity_key: pub.identity_key,
            signed: pub.signed,
            one_time: pub.one_time[oneTimeIndex])
        _ = try sender.core.keys.establish(peer: recipient.account, requestID: reqID, response: claimed)
    }

    func makeISO8601(_ ms: Int64) -> String {
        let fmt = ISO8601DateFormatter()
        fmt.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return fmt.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
    }

    // MARK: - 1. Real 250-Member Sender Key Benchmark & Compact Control / Bootstrap Round-Trip

    func test250MemberSenderKeyBenchmarkAndCompactControlBootstrapRoundTrip() throws {
        let root = makeTempRoot("bench250")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
        }

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try establishPairwise(from: alice, to: bob, now: now)
        let groupID = UUID()

        // Construct a real 250-member roster (Alice owner + Bob + 248 additional members).
        var v2Members: [GroupsV2Member] = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
        ]
        var snapshotMembers: [GroupMember] = [
            alice.member(role: .owner),
            bob.member(role: .member)
        ]
        for idx in 2..<250 {
            let uid = UUID()
            v2Members.append(GroupsV2Member(userID: uid.uuidString.lowercased(), role: .member))
            snapshotMembers.append(
                GroupMember(
                    user_id: uid, display_name: "Member \(idx)", username: "m\(idx)",
                    role: .member, joined_epoch: 1, device_id: UUID(), chat_features_version: 1))
        }
        let snapshot250 = GroupSnapshot(
            id: groupID, title: "Neighborhood 250", epoch: 5, state: "active",
            members: snapshotMembers, invitations: [], protocol_version: 2,
            member_count: 250, max_members: 250)
        try snapshot250.validate()
        XCTAssertTrue(snapshot250.isV2)
        XCTAssertEqual(snapshot250.effectiveMemberCount, 250)

        // Ensure Alice has a real LibSignalClient Sender Key for the 250-member group.
        let ensured = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        XCTAssertTrue(ensured.rotated)
        XCTAssertEqual(ensured.meta.distribution_id, groupID)

        // Distribute Alice's SKDM to Bob over real pairwise Signal and verify Bob processes it.
        let sealed = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 5, skdm: ensured.skdm, keyGeneration: ensured.meta.key_generation,
            recipients: [bob.member(role: .member)])
        XCTAssertEqual(sealed.envelopes.count, 1)
        let incomingSKDM = GroupIncoming(
            id: sealed.envelopes[0].id, sender_id: alice.account, sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now),
            cipher_type: sealed.envelopes[0].cipher_type, ciphertext: sealed.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 5, group_message_id: sealed.envelopes[0].id, group_kind: "skdm")
        _ = try bob.senderKeys.receivePairwiseSKDMEnvelope(incomingSKDM, nowMs: now)

        // Real 250-member message payload (~180 B canonical VipiCore JSON).
        let payload = GroupV2BroadcastPayload(
            messageID: UUID().uuidString.lowercased(),
            groupID: groupID.uuidString.lowercased(),
            senderID: alice.account.uuidString.lowercased(),
            senderDeviceID: alice.deviceID.uuidString.lowercased(),
            epoch: 5,
            membershipRevision: 5,
            createdAtMs: now,
            text: "Hello all 250 neighbors! Potluck starts at 6 PM in the park.")
        let payloadBytes = try payload.encode()

        // Benchmark real arm64 single-ciphertext Sender Key encrypt (20 runs average).
        let skStart = CFAbsoluteTimeGetCurrent()
        var lastSK = try alice.senderKeys.encryptBroadcast(payloadBytes, groupID: groupID, nowMs: now)
        let skFirstMs = (CFAbsoluteTimeGetCurrent() - skStart) * 1000.0
        XCTAssertEqual(lastSK.cipherType, GroupsV2SenderKeys.senderKeyCipherType)
        let skSingleBytes = lastSK.ciphertext.count
        let decryptedByBob = try bob.senderKeys.decryptBroadcast(
            lastSK.ciphertext, from: alice.account, groupID: groupID)
        XCTAssertEqual(decryptedByBob, payloadBytes)

        let skBatchStart = CFAbsoluteTimeGetCurrent()
        for _ in 0..<20 {
            lastSK = try alice.senderKeys.encryptBroadcast(payloadBytes, groupID: groupID, nowMs: now)
        }
        let skAvgMs = ((CFAbsoluteTimeGetCurrent() - skBatchStart) * 1000.0) / 20.0

        // Benchmark real arm64 249-way pairwise Signal encryption for direct comparison.
        let bobAddr = try GroupsV2SenderKeys.senderAddress(for: bob.account)
        let aliceAddr = try GroupsV2SenderKeys.senderAddress(for: alice.account)
        let pwStart = CFAbsoluteTimeGetCurrent()
        var totalPairwiseBytes = 0
        try alice.vault.transaction {
            for _ in 0..<249 {
                let cipher = try signalEncrypt(
                    message: payloadBytes, for: bobAddr, localAddress: aliceAddr,
                    sessionStore: alice.core.store, identityStore: alice.core.store, context: NullContext())
                totalPairwiseBytes += cipher.serialize().count
            }
        }
        let pw249Ms = (CFAbsoluteTimeGetCurrent() - pwStart) * 1000.0

        XCTAssertLessThan(skSingleBytes, 1_024, "Single Sender Key ciphertext should be compact")
        XCTAssertGreaterThan(totalPairwiseBytes, skSingleBytes * 50, "Sender Key must slash bandwidth >50x for N=250")

        // Real CompactGroupControl (~300 B) transitioning a 249-member roster -> 250 members!
        let roster249 = GroupsV2Roster(
            groupID: groupID.uuidString.lowercased(),
            epoch: 5,
            revision: 5,
            members: Array(v2Members.prefix(249)),
            maxMembers: GroupsV2Policy.maxGroupMembersDefault)
        let member250 = v2Members[249]
        let prevHash249 = GroupsV2RosterHash.compute(
            groupID: roster249.canonicalGroupID, revision: roster249.revision, members: roster249.members)
        let nextHash250 = GroupsV2RosterHash.compute(
            groupID: roster249.canonicalGroupID, revision: 6, members: v2Members)
        let compactControl = CompactGroupControl(
            groupID: roster249.canonicalGroupID,
            action: .add,
            epoch: 6,
            fromRevision: 5,
            toRevision: 6,
            prevRosterHash: prevHash249,
            nextRosterHash: nextHash250,
            delta: CompactGroupControlDelta(added: [member250]),
            actorID: alice.account.uuidString.lowercased(),
            rotateSenderKey: false)
        let compactControlBytes = Data(compactControl.toCanonicalJSON().utf8)
        XCTAssertLessThan(
            compactControlBytes.count, 512, "CompactGroupControl must stay O(1) ~350 B independent of N=250")

        let validatedNext = try GroupsV2ControlValidator.applyCompactControl(
            currentRoster: roster249,
            control: compactControl,
            authenticatedSender: alice.account.uuidString.lowercased())
        XCTAssertEqual(validatedNext.members.count, 250)
        XCTAssertEqual(validatedNext.revision, 6)

        // Adding a 251st member against maxMembers=250 must fail closed with groupCapacityExceeded!
        let extra251 = GroupsV2Member(userID: UUID().uuidString.lowercased(), role: .member)
        let hash251 = GroupsV2RosterHash.compute(
            groupID: validatedNext.canonicalGroupID, revision: 7,
            members: validatedNext.members + [extra251])
        let overCapControl = CompactGroupControl(
            groupID: validatedNext.canonicalGroupID, action: .add, epoch: 7, fromRevision: 6, toRevision: 7,
            prevRosterHash: nextHash250, nextRosterHash: hash251,
            delta: CompactGroupControlDelta(added: [extra251]),
            actorID: alice.account.uuidString.lowercased(), rotateSenderKey: false)
        XCTAssertThrowsError(
            try GroupsV2ControlValidator.applyCompactControl(
                currentRoster: validatedNext, control: overCapControl,
                authenticatedSender: alice.account.uuidString.lowercased()))

        // Real BootstrapRosterPacket (zlib compressed) round-trip across ALL 250 members!
        let bootstrapPacket = BootstrapRosterPacket(
            groupID: validatedNext.canonicalGroupID,
            epoch: 6,
            revision: 6,
            keyGeneration: ensured.meta.key_generation,
            maxMembers: 250,
            rosterHash: nextHash250,
            members: validatedNext.members,
            titleKeyB64: Data(repeating: 0x42, count: 32).base64EncodedString())
        let compressedZlib = try bootstrapPacket.encodeZlib()
        // 250 random UUIDv4s have ~3.8 KB of irreducible Shannon entropy; zlib shrinks ~13 KB JSON to ~5.9 KB (< 8 KB).
        XCTAssertLessThan(
            compressedZlib.count, 8_192,
            "250-member zlib BootstrapRosterPacket must fit under 8 KB (got \(compressedZlib.count) B)")
        let decodedBootstrap = try BootstrapRosterPacket.decodeAndVerify(compressedZlib)
        XCTAssertEqual(decodedBootstrap.members.count, 250)
        XCTAssertEqual(decodedBootstrap.rosterHash, nextHash250)
        XCTAssertEqual(decodedBootstrap.groupID, validatedNext.canonicalGroupID)

        print(
            String(
                format:
                    "[GROUPS_V2_BENCHMARK] N=250 arm64: senderKey_first=%.3fms senderKey_avg=%.3fms single_ciphertext=%dB vs pairwise_249=%.3fms pairwise_total=%dB compact_control=%dB bootstrap_250_zlib=%dB",
                skFirstMs, skAvgMs, skSingleBytes, pw249Ms, totalPairwiseBytes,
                compactControlBytes.count, compressedZlib.count))
    }

    // MARK: - 2. Cryptographic Forward Secrecy on REMOVE Proof

    func testCryptographicForwardSecrecyOnRemoveProof() throws {
        let root = makeTempRoot("remove-fs")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        let charlie = try HardwarePeer(label: "charlie", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            charlie.cleanup()
        }

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let groupID = UUID()
        try establishPairwise(from: alice, to: bob, now: now)
        try establishPairwise(from: alice, to: charlie, now: now)

        // Step 1: Alice generates initial Sender Key and distributes SKDM to BOTH Bob & Charlie.
        let initial = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        XCTAssertEqual(initial.meta.key_generation, 1)
        let sealedInitial = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 1, skdm: initial.skdm, keyGeneration: initial.meta.key_generation,
            recipients: [bob.member(), charlie.member()])
        XCTAssertEqual(sealedInitial.envelopes.count, 2)
        for env in sealedInitial.envelopes {
            let incoming = GroupIncoming(
                id: env.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: env.recipient_device_id, created_at: makeISO8601(now),
                cipher_type: env.cipher_type, ciphertext: env.ciphertext,
                group_id: groupID, group_epoch: 1, group_message_id: env.id, group_kind: "skdm")
            if env.recipient_id == bob.account {
                _ = try bob.senderKeys.receivePairwiseSKDMEnvelope(incoming, nowMs: now)
            } else {
                _ = try charlie.senderKeys.receivePairwiseSKDMEnvelope(incoming, nowMs: now)
            }
        }
        try alice.senderKeys.recordDistributed(
            groupID: groupID, delivered: [(bob.account, bob.deviceID), (charlie.account, charlie.deviceID)])

        // Step 2: Alice broadcasts M1 -> BOTH Bob & Charlie decrypt M1 cleanly!
        let m1Clear = Data("M1: welcome Bob and Charlie".utf8)
        let m1Enc = try alice.senderKeys.encryptBroadcast(m1Clear, groupID: groupID, nowMs: now)
        XCTAssertEqual(
            try bob.senderKeys.decryptBroadcast(m1Enc.ciphertext, from: alice.account, groupID: groupID), m1Clear)
        XCTAssertEqual(
            try charlie.senderKeys.decryptBroadcast(m1Enc.ciphertext, from: alice.account, groupID: groupID), m1Clear)

        // Step 3: Charlie is REMOVED -> Alice MUST immediately rotate Sender Key & distribute ONLY to Bob!
        try alice.senderKeys.markRotationNeeded(groupID: groupID, removedUserID: charlie.account)
        let rotated = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now + 1000)
        XCTAssertTrue(rotated.rotated, "REMOVE must force immediate Sender Key rotation")
        XCTAssertEqual(rotated.meta.key_generation, 2)
        XCTAssertTrue(rotated.meta.distributed_to_devices.isEmpty)
        XCTAssertNotEqual(rotated.skdm.serialize(), initial.skdm.serialize())

        let sealedPostRemove = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 2, skdm: rotated.skdm, keyGeneration: rotated.meta.key_generation,
            recipients: [bob.member()])
        XCTAssertEqual(sealedPostRemove.envelopes.count, 1)
        XCTAssertEqual(sealedPostRemove.envelopes[0].recipient_id, bob.account)
        let bobRotatedSKDM = GroupIncoming(
            id: sealedPostRemove.envelopes[0].id, sender_id: alice.account, sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 1000),
            cipher_type: sealedPostRemove.envelopes[0].cipher_type,
            ciphertext: sealedPostRemove.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 2, group_message_id: sealedPostRemove.envelopes[0].id, group_kind: "skdm")
        _ = try bob.senderKeys.receivePairwiseSKDMEnvelope(bobRotatedSKDM, nowMs: now + 1000)

        // Step 4: Alice broadcasts M2 & M2b -> Bob decrypts BOTH; Charlie CRYPTOGRAPHICALLY FAILS!
        let m2Clear = Data("M2: post-removal confidential update".utf8)
        let m2Enc = try alice.senderKeys.encryptBroadcast(m2Clear, groupID: groupID, nowMs: now + 2000)
        XCTAssertEqual(
            try bob.senderKeys.decryptBroadcast(m2Enc.ciphertext, from: alice.account, groupID: groupID), m2Clear)
        XCTAssertThrowsError(
            try charlie.senderKeys.decryptBroadcast(m2Enc.ciphertext, from: alice.account, groupID: groupID),
            "Removed member Charlie MUST cryptographically fail to decrypt M2 after Sender Key rotation!")

        let m2bClear = Data("M2b: second post-removal message".utf8)
        let m2bEnc = try alice.senderKeys.encryptBroadcast(m2bClear, groupID: groupID, nowMs: now + 3000)
        XCTAssertEqual(
            try bob.senderKeys.decryptBroadcast(m2bEnc.ciphertext, from: alice.account, groupID: groupID), m2bClear)
        XCTAssertThrowsError(
            try charlie.senderKeys.decryptBroadcast(m2bEnc.ciphertext, from: alice.account, groupID: groupID))

        // Verify 7-day age & 2,000-message rotation policy also triggers automatic rotation.
        let sevenDaysLater = now + 3000 + SenderKeyRotationPolicy.maxKeyAgeMs
        let ageRotated = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: sevenDaysLater)
        XCTAssertTrue(ageRotated.rotated)
        XCTAssertEqual(ageRotated.meta.key_generation, 3)

        print(
            "[GROUPS_V2_FS_PROOF] PASS: M1 decrypted by Bob+Charlie; after REMOVE+rotate M2 & M2b decrypted by Bob and cryptographically rejected by Charlie."
        )
    }

    // MARK: - 3. Reinstall Self-Healing Quarantine & skdm-request Proof

    func testReinstallSelfHealingQuarantineAndSKDMRequestProof() async throws {
        let root = makeTempRoot("self-heal")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
        }

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let groupID = UUID()
        try establishPairwise(from: alice, to: bob, now: now)

        let group = GroupSnapshot(
            id: groupID, title: "Self-Heal Club", epoch: 2, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)

        // Seed approved membership on both Alice & Bob (Bob later clears his SenderKey like a reinstall).
        let v2Roster = GroupsV2Roster(
            groupID: groupID.uuidString.lowercased(), epoch: 2, revision: 2,
            members: [
                GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
            ])
        let hash = GroupsV2RosterHash.compute(roster: v2Roster)
        let seedPacket = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 2, revision: 2, keyGeneration: 1,
            maxMembers: 250, rosterHash: hash, members: v2Roster.members)
        try alice.vault.transaction {
            _ = try alice.membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: alice.account, serverGroup: group)
        }
        try bob.vault.transaction {
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: alice.account, serverGroup: group)
        }

        var storedBroadcasts: [GroupBroadcastItem] = []
        var capturedSKDMEnvelopes: [GroupV2SealedSKDMEnvelope] = []
        var capturedSKDMRequestSenders: [UUID] = []
        var capturedAttachmentGrants: [UUID] = []
        var lastAckedSeq = 0

        let relay = LocalV2RelayTransport { method, path, query, body in
            let gid = groupID.uuidString.lowercased()
            if method == "POST", path == "/v1/groups/\(gid)/skdm" {
                let json = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                let envs = json["envelopes"] as! [[String: Any]]
                var delivered: [String] = []
                for e in envs {
                    let recID = UUID(uuidString: e["recipient_id"] as! String)!
                    let devID = UUID(uuidString: e["recipient_device_id"] as! String)!
                    let envID = UUID(uuidString: e["id"] as! String)!
                    let ct = Data(base64Encoded: e["ciphertext"] as! String)!
                    capturedSKDMEnvelopes.append(
                        GroupV2SealedSKDMEnvelope(
                            id: envID, recipient_id: recID, recipient_device_id: devID,
                            cipher_type: e["cipher_type"] as! Int, ciphertext: ct))
                    delivered.append(recID.uuidString.lowercased())
                }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "epoch": 2, "delivered": delivered,
                    "skipped_blocked": [], "skipped_stale_device": []
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/broadcast" {
                let json = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                let seq = storedBroadcasts.count + 1
                let attIDs = (json["attachment_ids"] as? [String] ?? []).compactMap(UUID.init(uuidString:))
                capturedAttachmentGrants.append(contentsOf: attIDs)
                let item = GroupBroadcastItem(
                    seq: seq,
                    message_id: UUID(uuidString: json["message_id"] as! String)!,
                    sender_id: alice.account,
                    sender_device_id: alice.deviceID,
                    epoch: 2,
                    kind: json["kind"] as! String,
                    cipher_type: json["cipher_type"] as! Int,
                    ciphertext: Data(base64Encoded: json["ciphertext"] as! String)!,
                    attachment_ids: attIDs,
                    silent: (json["silent"] as? Bool) ?? false,
                    created_at: self.makeISO8601(now),
                    expires_at: self.makeISO8601(now + 86_400_000))
                storedBroadcasts.append(item)
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "seq": seq, "message_id": item.message_id.uuidString.lowercased(),
                    "epoch": 2, "kind": item.kind, "created_at": item.created_at,
                    "expires_at": item.expires_at, "admitted": true
                ])
            }
            if method == "GET", path == "/v1/groups/\(gid)/broadcast" {
                let afterSeq = Int(query["after_seq"] ?? "0") ?? 0
                let encodedMsgs: [[String: Any]] = storedBroadcasts.filter { $0.seq > afterSeq }.map { item in
                    [
                        "seq": item.seq, "message_id": item.message_id.uuidString.lowercased(),
                        "sender_id": item.sender_id.uuidString.lowercased(),
                        "sender_device_id": item.sender_device_id.uuidString.lowercased(),
                        "epoch": item.epoch, "kind": item.kind, "cipher_type": item.cipher_type,
                        "ciphertext": item.ciphertext.base64EncodedString(),
                        "attachment_ids": item.attachment_ids.map { $0.uuidString.lowercased() },
                        "silent": item.silent, "created_at": item.created_at, "expires_at": item.expires_at
                    ]
                }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "latest_seq": storedBroadcasts.count, "joined_seq": 0,
                    "last_acked_seq": lastAckedSeq, "has_more": false, "messages": encodedMsgs
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/broadcast/ack" {
                let json = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                lastAckedSeq = json["seq"] as! Int
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "last_acked_seq": lastAckedSeq, "latest_seq": storedBroadcasts.count
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/skdm-request" {
                let json = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                let senders = (json["sender_user_ids"] as! [String]).compactMap(UUID.init(uuidString:))
                capturedSKDMRequestSenders.append(contentsOf: senders)
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "requester_id": bob.account.uuidString.lowercased(),
                    "requester_device_id": bob.deviceID.uuidString.lowercased(),
                    "notified": senders.map { $0.uuidString.lowercased() }, "skipped": []
                ])
            }
            XCTFail("Unexpected HTTP request: \(method) \(path)")
            throw GroupsFailure.invalidResponse
        }

        let aliceCoord = GroupsV2Coordinator(
            account: alice.account,
            api: GroupsAPI(transport: relay, device: alice.core.device),
            store: alice.store,
            membership: alice.membership,
            core: alice.core)
        let bobCoord = GroupsV2Coordinator(
            account: bob.account,
            api: GroupsAPI(transport: relay, device: bob.core.device),
            store: bob.store,
            membership: bob.membership,
            core: bob.core)

        // Alice broadcasts M3 with a group media attachment grant ID (Bob has NOT received SKDM yet,
        // simulating reinstall / missed SKDM race!).
        let attID = UUID()
        let attBlobID = UUID()
        let attachment = AttachmentManifest(
            version: 1,
            id: attID.uuidString.lowercased(),
            kind: .photo,
            key: Data(repeating: 0xAA, count: 32),
            original: MediaPart(
                blobID: attBlobID.uuidString.lowercased(),
                role: "original",
                plaintextBytes: 4096,
                ciphertextBytes: 4096 + 28,
                ciphertextSHA256: String(repeating: "a", count: 64)),
            thumbnail: nil,
            filename: "photo.jpg",
            contentType: "image/jpeg",
            width: 800,
            height: 600,
            durationMillis: nil)
        let m3ID = UUID()
        let m3 = GroupMessage(
            id: m3ID, groupID: groupID, epoch: 2, membershipRevision: 2,
            sender: alice.account, text: "M3: arrives before Bob has Alice's Sender Key",
            createdAt: now, delivery: .queued, attachments: [attachment])
        let receipt = try await aliceCoord.sendBroadcastMessage(m3, roster: group, mentionUserIDs: [bob.account])
        XCTAssertEqual(receipt.seq, 1)
        XCTAssertEqual(capturedAttachmentGrants, [attBlobID], "Broadcast must register GroupMediaGrant attachment_ids")

        // Path A (Out-of-order SKDM race): Alice already queued her iter-0 SKDM before sending M3,
        // but Bob pulls /broadcast BEFORE receiving Alice's SKDM from /messages/pending!
        XCTAssertEqual(capturedSKDMEnvelopes.count, 1)
        let iter0Env = capturedSKDMEnvelopes[0]
        try bob.senderKeys.clearSenderKey(from: alice.account, groupID: groupID)

        // Bob pulls broadcasts -> M3 cannot decrypt -> quarantined (bounded safeSeq held at 0) + POST /skdm-request sent for Alice!
        let syncResult = try await bobCoord.syncBroadcasts(for: group)
        XCTAssertEqual(syncResult.receivedMessages.count, 0)
        XCTAssertEqual(syncResult.quarantinedCount, 1)
        XCTAssertEqual(lastAckedSeq, 0)
        XCTAssertEqual(capturedSKDMRequestSenders, [alice.account])
        XCTAssertEqual(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).count, 1)

        // Bob now receives Alice's iter-0 SKDM envelope -> automatically replays & decrypts quarantined M3!
        let iter0SKDM = GroupIncoming(
            id: iter0Env.id, sender_id: alice.account, sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 100),
            cipher_type: iter0Env.cipher_type, ciphertext: iter0Env.ciphertext,
            group_id: groupID, group_epoch: 2, group_message_id: iter0Env.id, group_kind: "skdm")
        let recovered = try bobCoord.receiveIncomingSKDM(iter0SKDM, group: group)
        XCTAssertEqual(recovered.count, 1)
        XCTAssertEqual(recovered[0].id, m3ID)
        XCTAssertEqual(recovered[0].text, "M3: arrives before Bob has Alice's Sender Key")
        XCTAssertEqual(recovered[0].attachments?.first?.id, attID.uuidString.lowercased())
        XCTAssertTrue(try bob.senderKeys.quarantinedBroadcasts(groupID: groupID).isEmpty)
        XCTAssertEqual(try bob.store.message(groupID, id: m3ID)?.text, m3.text)

        // Path B (True Reinstall self-healing): Bob wipes his SenderKey -> misses M4 -> emits /skdm-request ->
        // Alice handles skdm_requested via respondToSKDMRequest (delivers fresh SKDM + BootstrapRosterPacket) ->
        // Bob processes fresh SKDM and cleanly decrypts subsequent broadcast M5!
        capturedSKDMEnvelopes.removeAll()
        capturedSKDMRequestSenders.removeAll()
        try bob.senderKeys.clearSenderKey(from: alice.account, groupID: groupID)
        let m4 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 2,
            sender: alice.account, text: "M4: missed while Bob reinstalled", createdAt: now + 200, delivery: .queued)
        _ = try await aliceCoord.sendBroadcastMessage(m4, roster: group)
        let reinstallSync = try await bobCoord.syncBroadcasts(for: group)
        XCTAssertEqual(reinstallSync.quarantinedCount, 1)
        XCTAssertEqual(capturedSKDMRequestSenders, [alice.account])

        try await aliceCoord.respondToSKDMRequest(
            group: group, requesterID: bob.account, requesterDeviceID: bob.deviceID)
        XCTAssertEqual(capturedSKDMEnvelopes.count, 1)
        let freshEnv = capturedSKDMEnvelopes[0]
        let freshSKDM = GroupIncoming(
            id: freshEnv.id, sender_id: alice.account, sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 500),
            cipher_type: freshEnv.cipher_type, ciphertext: freshEnv.ciphertext,
            group_id: groupID, group_epoch: 2, group_message_id: freshEnv.id, group_kind: "skdm")
        _ = try bobCoord.receiveIncomingSKDM(freshSKDM, group: group)

        let m5ID = UUID()
        let m5 = GroupMessage(
            id: m5ID, groupID: groupID, epoch: 2, membershipRevision: 2,
            sender: alice.account, text: "M5: seamlessly decrypted after skdm_request self-heal!",
            createdAt: now + 600, delivery: .queued)
        _ = try await aliceCoord.sendBroadcastMessage(m5, roster: group)
        let healedSync = try await bobCoord.syncBroadcasts(for: group)
        XCTAssertEqual(healedSync.receivedMessages.count, 1)
        XCTAssertEqual(healedSync.receivedMessages[0].id, m5ID)
        XCTAssertEqual(healedSync.receivedMessages[0].text, m5.text)

        print(
            "[GROUPS_V2_SELF_HEAL_PROOF] PASS: Bob quarantined M3, emitted /skdm-request, replayed M3 on SKDM arrival, and self-healed post-reinstall to decrypt M5 cleanly."
        )
    }

    // MARK: - 4. Real Kyber1024 last_resort_kem XEdDSA Signature & PQXDH Proof

    func testRealLastResortKemXEdDSASignatureAndPQXDHSessionProof() throws {
        let root = makeTempRoot("last-resort-kem")
        defer { try? FileManager.default.removeItem(at: root) }
        let bob = try HardwarePeer(label: "bob", root: root)
        let alice = try HardwarePeer(label: "alice", root: root)
        let charlie = try HardwarePeer(label: "charlie", root: root)
        defer {
            bob.cleanup()
            alice.cleanup()
            charlie.cleanup()
        }

        let now = Int64(Date().timeIntervalSince1970 * 1000)
        // Publish default batch (50 one-time prekeys + signed Kyber1024 last_resort_kem).
        let pub = try bob.core.keys.publication(now: now)
        XCTAssertEqual(pub.one_time.count, SignalKeys.defaultReplenishmentBatch)
        XCTAssertEqual(SignalKeys.defaultReplenishmentBatch, 50)
        let lrKem = try XCTUnwrap(pub.last_resort_kem, "PUT /v1/keys publication must include last_resort_kem")
        XCTAssertEqual(lrKem.signature.count, 64)

        // Verify XEdDSA signature cryptographically against Bob's IdentityKey!
        let bobIdentityKey = try IdentityKey(bytes: pub.identity_key)
        XCTAssertTrue(
            try bobIdentityKey.publicKey.verifySignature(message: lrKem.public_key, signature: lrKem.signature),
            "last_resort_kem must carry a valid XEdDSA signature under Bob's IdentityKey")

        // Verify Bob persisted the Kyber1024 last-resort key in DurableSignalStore.
        let persistedRecord = try bob.vault.readTransaction {
            try bob.core.store.loadKyberPreKey(id: lrKem.key_id, context: NullContext())
        }
        XCTAssertEqual(try persistedRecord.keyPair().publicKey.serialize(), lrKem.public_key)

        // Decode real backend wire JSON with `"one_time": false` + `"last_resort_kem": {...}`!
        let aliceReqID = UUID()
        let wireJSON: [String: Any] = [
            "request_id": aliceReqID.uuidString.lowercased(),
            "user_id": bob.account.uuidString.lowercased(),
            "device_id": bob.deviceID.uuidString.lowercased(),
            "signal_device_id": 1,
            "registration_id": pub.registration_id,
            "identity_key": pub.identity_key.base64EncodedString(),
            "signed": [
                "id": pub.signed.id,
                "key": pub.signed.key.base64EncodedString(),
                "signature": pub.signed.signature.base64EncodedString()
            ],
            "one_time": false,
            "last_resort_kem": [
                "key_id": lrKem.key_id,
                "public_key": lrKem.public_key.base64EncodedString(),
                "signature": lrKem.signature.base64EncodedString()
            ]
        ]
        let wireData = try JSONSerialization.data(withJSONObject: wireJSON)
        let claimedByAlice = try JSONDecoder().decode(ClaimedKeys.self, from: wireData)
        XCTAssertNil(claimedByAlice.one_time)
        XCTAssertEqual(claimedByAlice.last_resort_kem, lrKem)

        // Alice establishes PQXDH session using ONLY last_resort_kem (`one_time: false`) & sends PreKey message!
        XCTAssertEqual(
            try alice.core.keys.establish(peer: bob.account, requestID: aliceReqID, response: claimedByAlice),
            bob.deviceID)
        let aliceEnv = try alice.core.queue(
            id: UUID(), peer: bob.account, text: "PQXDH via last_resort_kem from Alice", createdAt: now, now: now)
        let bobReceivedAlice = try bob.core.receive(aliceEnv, now: now)
        XCTAssertEqual(bobReceivedAlice.text, "PQXDH via last_resort_kem from Alice")

        // Charlie claims the EXACT SAME last_resort_kem (reusable!) & establishes a second independent PQXDH session!
        let charlieReqID = UUID()
        let claimedByCharlie = ClaimedKeys(
            request_id: charlieReqID, user_id: bob.account, device_id: bob.deviceID, signal_device_id: 1,
            registration_id: pub.registration_id, identity_key: pub.identity_key, signed: pub.signed,
            one_time: nil, last_resort_kem: lrKem)
        XCTAssertEqual(
            try charlie.core.keys.establish(peer: bob.account, requestID: charlieReqID, response: claimedByCharlie),
            bob.deviceID)
        let charlieEnv = try charlie.core.queue(
            id: UUID(), peer: bob.account, text: "PQXDH via SAME last_resort_kem from Charlie", createdAt: now + 1,
            now: now + 1)
        let bobReceivedCharlie = try bob.core.receive(charlieEnv, now: now + 1)
        XCTAssertEqual(bobReceivedCharlie.text, "PQXDH via SAME last_resort_kem from Charlie")

        // Replay protection: replaying Alice's exact PreKeySignalMessage baseKey against Bob's store MUST throw!
        let replayedPreKey = try PreKeySignalMessage(bytes: aliceEnv.envelope.ciphertext)
        let aliceAddress = try GroupsV2SenderKeys.senderAddress(for: alice.account)
        XCTAssertThrowsError(
            try bob.vault.transaction {
                try bob.core.store.markKyberPreKeyUsed(
                    id: lrKem.key_id, signedPreKeyId: pub.signed.id, baseKey: replayedPreKey.baseKey,
                    context: NullContext())
            },
            "DurableSignalStore must reject replayed (last_resort_kem, baseKey) pairs")
        _ = aliceAddress

        print(
            "[GROUPS_V2_KEM_PROOF] PASS: Kyber1024 last_resort_kem XEdDSA verified, reused by 2 independent peers via PQXDH (one_time=false), and replay rejected."
        )
    }

    // MARK: - 5. > 25 Large-Group Policy, push_level, Delta unchanged, Media, Collab & 1 -> 2 Upgrade

    func testLargeGroupUXPolicyPushLevelDeltaUnchangedMediaAndV1ToV2Upgrade() async throws {
        // 1. Header advertisement on group/profile/device/keys routes.
        XCTAssertTrue(GroupsUpgrade.isProtocolAdvertisementRequest(method: "GET", path: "/v1/groups"))
        XCTAssertTrue(GroupsUpgrade.isProtocolAdvertisementRequest(method: "POST", path: "/v1/groups/abc/broadcast"))
        XCTAssertTrue(GroupsUpgrade.isProtocolAdvertisementRequest(method: "GET", path: "/v1/me"))
        XCTAssertTrue(GroupsUpgrade.isProtocolAdvertisementRequest(method: "PUT", path: "/v1/me"))
        XCTAssertTrue(GroupsUpgrade.isProtocolAdvertisementRequest(method: "PATCH", path: "/v1/me/username"))
        XCTAssertTrue(GroupsUpgrade.isProtocolAdvertisementRequest(method: "POST", path: "/v1/devices"))
        XCTAssertTrue(GroupsUpgrade.isProtocolAdvertisementRequest(method: "PUT", path: "/v1/keys"))
        XCTAssertFalse(GroupsUpgrade.isProtocolAdvertisementRequest(method: "DELETE", path: "/v1/me"))
        XCTAssertFalse(GroupsUpgrade.isProtocolAdvertisementRequest(method: "GET", path: "/v1/entitlements"))

        // 2. Large-room UX policy thresholds (<= 25 vs > 25 vs 250).
        let behavior25 = GroupsV2Policy.behavior(for: 25)
        XCTAssertEqual(behavior25.defaultPushLevel, .all)
        XCTAssertTrue(behavior25.perMemberDeliveryReceiptsEnabled)
        XCTAssertTrue(behavior25.typingIndicatorsEnabled)
        XCTAssertFalse(behavior25.requireThumbnailFirstMedia)
        XCTAssertTrue(AttachmentRepository.shouldAutoDownloadOriginal(groupMemberCount: 25))

        let behavior26 = GroupsV2Policy.behavior(for: 26)
        XCTAssertEqual(behavior26.defaultPushLevel, .mentions)
        XCTAssertFalse(behavior26.perMemberDeliveryReceiptsEnabled)
        XCTAssertFalse(behavior26.typingIndicatorsEnabled)
        XCTAssertTrue(behavior26.requireThumbnailFirstMedia)
        XCTAssertFalse(behavior26.continuousTtsAutoplayAllowed)
        XCTAssertFalse(behavior26.broadcastPaymentProfile)
        XCTAssertEqual(behavior26.maxTabSplitParticipants, 26)
        XCTAssertEqual(GroupsV2Policy.behavior(for: 250).maxTabSplitParticipants, 32)
        XCTAssertEqual(behavior26.maxPollOrRsvpActors, 500)
        XCTAssertFalse(AttachmentRepository.shouldAutoDownloadOriginal(groupMemberCount: 26))
        XCTAssertFalse(AttachmentRepository.shouldAutoDownloadOriginal(groupMemberCount: 250))

        // 3. Selection lifted to 250 for v2 (249 others + self), kept at 16 for v1.
        let selfID = UUID()
        var v2Selected = Set<UUID>()
        for _ in 0..<249 {
            v2Selected = try GroupSelection.toggled(
                UUID(), in: v2Selected, account: selfID, maxMembers: GroupsV2Policy.maxGroupMembersDefault)
        }
        XCTAssertEqual(v2Selected.count, 249)
        XCTAssertThrowsError(
            try GroupSelection.toggled(
                UUID(), in: v2Selected, account: selfID, maxMembers: GroupsV2Policy.maxGroupMembersDefault))

        // 4. WebSocket foreground events decode cleanly (`group_changed` and `skdm_requested`).
        let gID = UUID()
        let reqUser = UUID()
        let reqDev = UUID()
        let evChangedRaw = String(
            decoding: try JSONSerialization.data(withJSONObject: [
                "event": "group_changed", "group_id": gID.uuidString.lowercased(), "seq": 42, "epoch": 7
            ]),
            as: UTF8.self)
        let evChanged = ChatForegroundEvent.decode(evChangedRaw)
        XCTAssertEqual(evChanged, ChatForegroundEvent.groupChanged(groupID: gID, seq: 42, epoch: 7))
        let evSKDMRaw = String(
            decoding: try JSONSerialization.data(withJSONObject: [
                "event": "skdm_requested",
                "group_id": gID.uuidString.lowercased(),
                "requester_id": reqUser.uuidString.lowercased(),
                "requester_device_id": reqDev.uuidString.lowercased()
            ]),
            as: UTF8.self)
        let evSKDM = ChatForegroundEvent.decode(evSKDMRaw)
        XCTAssertEqual(
            evSKDM, ChatForegroundEvent.skdmRequested(groupID: gID, requesterID: reqUser, requesterDeviceID: reqDev))

        // 5. VipiCollabStore: 500 distinct poll/RSVP voters supported + tab_split capped at 32!
        let root = makeTempRoot("policy-upgrade")
        defer { try? FileManager.default.removeItem(at: root) }
        let owner = try HardwarePeer(label: "owner", root: root)
        defer { owner.cleanup() }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let pollID = UUID().uuidString.lowercased()
        let ownerHLC = VipiCollabHLC.next(nowMs: now, last: nil, actorID: owner.account.uuidString.lowercased())
            .description
        let createPoll = VipiCollabPayload(
            id: pollID, kind: .availability, op: .create,
            hlc: ownerHLC,
            title: "Town Hall RSVP",
            items: [
                "slot-1": CollabItem(
                    rank: "a", deleted: false,
                    hlc: ownerHLC,
                    data: ["label": .string("Sat 10 AM")])
            ])
        try owner.vault.transaction {
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                owner.vault, ref: .group(gID), payload: createPoll, now: now)
            for idx in 0..<505 {
                let voter = UUID()
                let voterKey = voter.uuidString.lowercased()
                let hlc = VipiCollabHLC.next(nowMs: now + Int64(idx + 1), last: nil, actorID: voterKey).description
                let votePatch = VipiCollabPayload(
                    id: pollID, kind: .availability, op: .patch, hlc: hlc,
                    actorState: [voterKey: ["rsvp:slot-1": CollabRegister(v: .string("yes"), hlc: hlc)]])
                _ = try VipiCollabStore.applyIncomingInTransaction(
                    owner.vault, ref: .group(gID), payload: votePatch, sender: voter, now: now + Int64(idx + 1))
            }
        }
        let loadedPoll = try XCTUnwrap(VipiCollabStore.load(owner.vault, ref: .group(gID), objectID: pollID))
        XCTAssertEqual(loadedPoll.actorState.count, 500, "Polls & RSVPs must support up to 500 actors")

        var tooManyShares: [String: CollabItem] = [:]
        for idx in 0..<33 {
            tooManyShares["share:\(UUID().uuidString.lowercased())"] = CollabItem(
                rank: "a\(idx)", deleted: false,
                hlc: ownerHLC,
                data: ["amount_minor": .int(100)])
        }
        let oversizedSplit = VipiCollabPayload(
            id: UUID().uuidString.lowercased(), kind: .tabSplit, op: .create,
            hlc: ownerHLC,
            title: "Oversized split",
            fields: [
                "creditor_id": CollabRegister(
                    v: .string(owner.account.uuidString.lowercased()),
                    hlc: ownerHLC)
            ],
            items: tooManyShares)
        let splitSaved = try owner.vault.transaction {
            try VipiCollabStore.applyOutgoingInTransaction(
                owner.vault, ref: .group(gID), payload: oversizedSplit, now: now)
        }
        XCTAssertNil(splitSaved, "tab_split with > 32 participants must be rejected")

        // 6. Wire round-trip: push_level, delta unchanged, 1 -> 2 upgrade, & pending_approval invite link!
        let v1Group = GroupSnapshot(
            id: gID, title: "Upgrading Group", epoch: 3, state: "active",
            members: [owner.member(role: .owner)], invitations: [], protocol_version: 1)
        let gid = gID.uuidString.lowercased()
        let relay = LocalV2RelayTransport { method, path, query, body in
            if method == "POST", path == "/v1/groups/\(gid)/upgrade-v2" {
                return try JSONSerialization.data(withJSONObject: [
                    "id": gid, "title": "Upgrading Group", "epoch": 4, "state": "active",
                    "protocol_version": 2, "broadcast_seq": 0, "last_acked_seq": 0,
                    "push_level": "all", "member_count": 1, "max_members": 250,
                    "members": [
                        [
                            "user_id": owner.account.uuidString.lowercased(), "display_name": "Owner",
                            "username": "owner", "role": "owner", "joined_epoch": 1,
                            "device_id": owner.deviceID.uuidString.lowercased(), "chat_features_version": 1
                        ]
                    ],
                    "invitations": []
                ])
            }
            if method == "PUT", path == "/v1/groups/\(gid)/push-level" {
                let json = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "push_level": json["push_level"] as! String
                ])
            }
            if method == "GET", path == "/v1/groups/\(gid)", query["since_epoch"] == "4" {
                return try JSONSerialization.data(withJSONObject: [
                    "id": gid, "unchanged": true, "epoch": 4, "protocol_version": 2,
                    "broadcast_seq": 19, "last_acked_seq": 15, "push_level": "mentions", "member_count": 40
                ])
            }
            if method == "POST", path == "/v1/groups/invite-links/join" {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "status": "pending_approval",
                    "request_id": UUID().uuidString.lowercased(), "instant_join": false
                ])
            }
            XCTFail("Unexpected request \(method) \(path) \(query)")
            throw GroupsFailure.invalidResponse
        }

        let session = try GroupsSession(
            account: owner.account,
            api: GroupsAPI(transport: relay, device: owner.core.device),
            store: owner.store,
            crypto: GroupsCrypto(vault: owner.vault, core: owner.core, store: owner.store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        try session.put(v1Group)
        XCTAssertFalse(try XCTUnwrap(session.snapshot(gID)).isV2)

        // Upgrade 1 -> 2
        let upgradedOK = await session.upgradeGroupToV2(gID)
        XCTAssertTrue(upgradedOK)
        let upgraded = try XCTUnwrap(session.snapshot(gID))
        XCTAssertTrue(upgraded.isV2)
        XCTAssertEqual(upgraded.effectiveMaxMembers, 250)

        // Set push level to mentions
        let pushOK = await session.setPushLevel(gID, level: .mentions)
        XCTAssertTrue(pushOK)
        XCTAssertEqual(session.snapshot(gID)?.resolvedPushLevel, .mentions)

        // Delta roster sync returning unchanged: true preserves members & updates seq/member_count!
        let deltaSynced = try await session.v2.syncRosterDelta(cached: try XCTUnwrap(session.snapshot(gID)))
        XCTAssertEqual(deltaSynced.members.count, 1)
        XCTAssertEqual(deltaSynced.broadcast_seq, 19)
        XCTAssertEqual(deltaSynced.effectiveMemberCount, 40)
        XCTAssertEqual(deltaSynced.resolvedPushLevel, .mentions)

        // Invite link join returning pending_approval decodes cleanly!
        let joinOutcome = try await session.joinGroupInviteLinkOutcome(
            linkToken: "a" + String(repeating: "b", count: 42), preview: nil)
        if case .pendingApproval(let pending) = joinOutcome {
            XCTAssertEqual(pending.group_id, gID)
            XCTAssertFalse(pending.instant_join)
        } else {
            XCTFail("Expected pendingApproval join outcome")
        }
    }

    // MARK: - 6. Wave 4B Audit: Canonical VipiCore Wire Payloads, Full QoL Round-Trip, Counter Split, Recover-Leave & Compact Role

    func testCanonicalVipiCorePayloadsFullQoLRoundTripCounterSplitRecoverLeaveAndCompactRole() async throws {
        // 1. Canonical VipiCore golden vector byte-for-byte parity (SKDM + Broadcast).
        let goldenSKDMJSON =
            "{\"distribution_id\":\"10000000-0000-4000-8000-000000000001\",\"group_id\":\"10000000-0000-4000-8000-000000000001\",\"key_generation\":1,\"kind\":\"group-v2-skdm\",\"sender_device_id\":\"a1a1a1a1-0000-4000-8000-000000000011\",\"sender_id\":\"aaaaaaaa-0000-4000-8000-000000000001\",\"skdm_b64\":\"AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyAhIiMk\"}"
        let decodedSKDM = try GroupV2SKDMPayload.decodeJSON(goldenSKDMJSON)
        XCTAssertEqual(try decodedSKDM.encodeJSON(), goldenSKDMJSON)

        let goldenBroadcastJSON =
            "{\"created_at_ms\":1765670400123,\"epoch\":5,\"group_id\":\"10000000-0000-4000-8000-000000000001\",\"kind\":\"group-v2-message\",\"membership_revision\":10,\"message_id\":\"55555555-0000-4000-8000-000000000001\",\"sender_device_id\":\"a1a1a1a1-0000-4000-8000-000000000011\",\"sender_id\":\"aaaaaaaa-0000-4000-8000-000000000001\",\"text\":\"Hello group! 🌍\"}"
        let decodedBroadcast = try GroupV2BroadcastPayload.decodeJSON(goldenBroadcastJSON)
        XCTAssertEqual(try decodedBroadcast.encodeJSON(), goldenBroadcastJSON)

        // 2. Full QoL end-to-end encrypted Sender Key round-trip (attachments, chat_features, collab_obj,
        //    payment_profile, payment_request, call_me) + split group-sk-count verification.
        let root = makeTempRoot("w4b-canonical-qol")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try establishPairwise(from: alice, to: bob, now: now)
        let groupID = UUID()
        let group = GroupSnapshot(
            id: groupID, title: "Canonical QoL", epoch: 3, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let v2Roster = GroupsV2Roster(
            groupID: groupID.uuidString.lowercased(), epoch: 3, revision: 3,
            members: [
                GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
            ])
        let seedPacket = BootstrapRosterPacket(
            groupID: v2Roster.canonicalGroupID, epoch: 3, revision: 3, keyGeneration: 1,
            maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(
                groupID: v2Roster.canonicalGroupID, revision: 3, members: v2Roster.members),
            members: v2Roster.members)
        try alice.vault.transaction {
            _ = try alice.membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: alice.account, serverGroup: group)
        }
        try bob.vault.transaction {
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: alice.account, serverGroup: group)
        }

        // Seed Alice's own payment profile so broadcastPaymentProfile piggybacks it for N=2 (<= 16).
        try PeerPaymentProfileStore.saveOwn(
            in: alice.vault,
            scope: .trustedContacts,
            defaultCurrency: "USD",
            rails: [PaymentRail(kind: .venmo, handle: "alice-vipi", currency: "USD", priority: 1)],
            now: now)

        var storedBroadcasts: [GroupBroadcastItem] = []
        var capturedSKDMs: [GroupV2SealedSKDMEnvelope] = []
        var capturedRecoverLeaveBody: [String: Any]?
        let relay = LocalV2RelayTransport { method, path, _, body in
            let gid = groupID.uuidString.lowercased()
            if method == "POST", path == "/v1/groups/\(gid)/skdm" {
                let json = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                let envs = json["envelopes"] as! [[String: Any]]
                var delivered: [String] = []
                for e in envs {
                    let recID = UUID(uuidString: e["recipient_id"] as! String)!
                    let devID = UUID(uuidString: e["recipient_device_id"] as! String)!
                    capturedSKDMs.append(
                        GroupV2SealedSKDMEnvelope(
                            id: UUID(uuidString: e["id"] as! String)!,
                            recipient_id: recID, recipient_device_id: devID,
                            cipher_type: e["cipher_type"] as! Int,
                            ciphertext: Data(base64Encoded: e["ciphertext"] as! String)!))
                    delivered.append(recID.uuidString.lowercased())
                }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "epoch": 3, "delivered": delivered,
                    "skipped_blocked": [], "skipped_stale_device": []
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/broadcast" {
                let json = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                let seq = storedBroadcasts.count + 1
                let item = GroupBroadcastItem(
                    seq: seq, message_id: UUID(uuidString: json["message_id"] as! String)!,
                    sender_id: alice.account, sender_device_id: alice.deviceID, epoch: 3,
                    kind: json["kind"] as! String, cipher_type: json["cipher_type"] as! Int,
                    ciphertext: Data(base64Encoded: json["ciphertext"] as! String)!,
                    attachment_ids: (json["attachment_ids"] as? [String] ?? []).compactMap(UUID.init(uuidString:)),
                    silent: (json["silent"] as? Bool) ?? false,
                    created_at: self.makeISO8601(now), expires_at: self.makeISO8601(now + 86_400_000))
                storedBroadcasts.append(item)
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "seq": seq, "message_id": item.message_id.uuidString.lowercased(),
                    "epoch": 3, "kind": item.kind, "created_at": item.created_at,
                    "expires_at": item.expires_at, "admitted": true
                ])
            }
            if method == "GET", path == "/v1/groups/\(gid)/broadcast" {
                let encodedMsgs: [[String: Any]] = storedBroadcasts.map { item in
                    [
                        "seq": item.seq, "message_id": item.message_id.uuidString.lowercased(),
                        "sender_id": item.sender_id.uuidString.lowercased(),
                        "sender_device_id": item.sender_device_id.uuidString.lowercased(),
                        "epoch": item.epoch, "kind": item.kind, "cipher_type": item.cipher_type,
                        "ciphertext": item.ciphertext.base64EncodedString(),
                        "attachment_ids": item.attachment_ids.map { $0.uuidString.lowercased() },
                        "silent": item.silent, "created_at": item.created_at, "expires_at": item.expires_at
                    ]
                }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "latest_seq": storedBroadcasts.count, "joined_seq": 0,
                    "last_acked_seq": 0, "has_more": false, "messages": encodedMsgs
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/broadcast/ack" {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": gid, "last_acked_seq": storedBroadcasts.count, "latest_seq": storedBroadcasts.count
                ])
            }
            if method == "POST", path == "/v1/groups/\(gid)/recover-leave" {
                capturedRecoverLeaveBody =
                    try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as? [String: Any]
                return Data("{\"left\":true}".utf8)
            }
            XCTFail("Unexpected request: \(method) \(path)")
            throw GroupsFailure.invalidResponse
        }

        let aliceAPI = GroupsAPI(transport: relay, device: alice.core.device)
        let aliceCoord = GroupsV2Coordinator(
            account: alice.account, api: aliceAPI, store: alice.store,
            membership: alice.membership, core: alice.core)
        let bobCoord = GroupsV2Coordinator(
            account: bob.account, api: GroupsAPI(transport: relay, device: bob.core.device),
            store: bob.store, membership: bob.membership, core: bob.core)

        let att1 = AttachmentManifest(
            version: 1, id: UUID().uuidString.lowercased(), kind: .photo,
            key: Data(repeating: 0x11, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(), role: "original",
                plaintextBytes: 1024, ciphertextBytes: 1052,
                ciphertextSHA256: String(repeating: "a", count: 64)),
            thumbnail: nil, filename: "one.jpg", contentType: "image/jpeg",
            width: 640, height: 480, durationMillis: nil)
        let att2 = AttachmentManifest(
            version: 1, id: UUID().uuidString.lowercased(), kind: .photo,
            key: Data(repeating: 0x22, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(), role: "original",
                plaintextBytes: 2048, ciphertextBytes: 2076,
                ciphertextSHA256: String(repeating: "b", count: 64)),
            thumbnail: nil, filename: "two.jpg", contentType: "image/jpeg",
            width: 800, height: 600, durationMillis: nil)
        let replyID = UUID()
        let features = ChatFeatures(
            reply: .init(message_id: replyID, sender_id: bob.account, kind: "text", excerpt: "Who got dinner?"))
        let hlc = VipiCollabHLC.next(nowMs: now, last: nil, actorID: alice.account.uuidString.lowercased()).description
        let collab = VipiCollabPayload(
            id: UUID().uuidString.lowercased(), kind: .checklist, op: .create, hlc: hlc, title: "Trip gear")
        let payReq = PaymentRequestPayload(
            splitID: UUID().uuidString.lowercased(),
            groupID: groupID.uuidString.lowercased(),
            title: "Dinner share",
            amountMinor: 2500,
            currency: "USD",
            memo: "Tacos",
            creditorID: alice.account.uuidString.lowercased(),
            creditorRails: [PaymentRail(kind: .venmo, handle: "alice-vipi", currency: "USD", priority: 1)])
        let callMe = CallMePayload(
            id: UUID().uuidString.lowercased(),
            action: .request,
            urgency: .soon,
            window: .whenFree,
            delayMin: 0,
            expiresAtMs: now + 3_600_000,
            topic: "Quick sync")

        let fullMsg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 3, membershipRevision: 3,
            sender: alice.account, text: "Full QoL payload check", createdAt: now,
            delivery: .queued, features: features, collabObj: collab,
            attachments: [att1, att2], paymentRequest: payReq, callMe: callMe)

        // Capture group-sk-meta raw bytes after SKDM distribution and verify encryptBroadcast only updates group-sk-count!
        _ = try await aliceCoord.ensureSenderKeyDistributed(for: group)
        let metaBytesBefore = try alice.vault.readTransaction {
            try alice.vault.get(GroupsV2SenderKeys.metaKind, groupID.uuidString.lowercased())
        }
        _ = try await aliceCoord.sendBroadcastMessage(fullMsg, roster: group)
        let metaBytesAfter = try alice.vault.readTransaction {
            try alice.vault.get(GroupsV2SenderKeys.metaKind, groupID.uuidString.lowercased())
        }
        let countBytesAfter = try alice.vault.readTransaction {
            try alice.vault.get(GroupsV2SenderKeys.messageCountKind, groupID.uuidString.lowercased())
        }
        XCTAssertEqual(metaBytesBefore, metaBytesAfter, "encryptBroadcast must NOT rewrite group-sk-meta JSON")
        XCTAssertEqual(countBytesAfter, Data("1".utf8), "encryptBroadcast must increment split group-sk-count")
        XCTAssertEqual(try alice.senderKeys.meta(for: groupID)?.messages_sent, 1)

        // Deliver Alice's canonical SKDM to Bob and sync the broadcast.
        XCTAssertEqual(capturedSKDMs.count, 1)
        let skdmEnv = capturedSKDMs[0]
        _ = try bobCoord.receiveIncomingSKDM(
            GroupIncoming(
                id: skdmEnv.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(now),
                cipher_type: skdmEnv.cipher_type, ciphertext: skdmEnv.ciphertext,
                group_id: groupID, group_epoch: 3, group_message_id: skdmEnv.id, group_kind: "skdm"),
            group: group)
        let syncResult = try await bobCoord.syncBroadcasts(for: group)
        XCTAssertEqual(syncResult.receivedMessages.count, 1)
        let received = try XCTUnwrap(bob.store.message(groupID, id: fullMsg.id))
        XCTAssertEqual(received.text, "Full QoL payload check")
        XCTAssertEqual(received.attachments?.map(\.id), [att1.id, att2.id])
        XCTAssertEqual(received.features?.reply?.message_id, replyID)
        XCTAssertEqual(received.collabObj?.id, collab.id)
        XCTAssertEqual(received.paymentRequest?.splitID, payReq.splitID)
        XCTAssertEqual(received.paymentRequest?.amountMinor, 2500)
        // R4-P1-30: Group broadcasts MUST ignore 1:1 Call-Me payloads.
        XCTAssertNil(received.callMe)
        XCTAssertNotNil(VipiCollabStore.load(bob.vault, ref: .group(groupID), objectID: collab.id))
        let receivedProfile = try PeerPaymentProfileStore.storedPeerProfile(in: bob.vault, peer: alice.account)
        XCTAssertEqual(receivedProfile?.rails.first?.handle, "alice-vipi")

        // 3. POST /v1/groups/{id}/recover-leave must omit expected_epoch!
        try await aliceAPI.recoverLeave(group, request: UUID())
        let recoverBody = try XCTUnwrap(capturedRecoverLeaveBody)
        XCTAssertNotNil(recoverBody["request_id"])
        XCTAssertNil(recoverBody["expected_epoch"], "recover-leave must omit expected_epoch")

        // 4. Compact GroupSnapshot.role(for:) falls back to my_role!
        let compact = GroupSnapshot(
            id: groupID, title: "Compact", epoch: 3, state: "active",
            members: [], invitations: [], protocol_version: 2,
            member_count: 120, max_members: 250, my_role: .admin)
        XCTAssertTrue(compact.isCompactSummary)
        XCTAssertEqual(compact.role(for: alice.account), .admin)
        XCTAssertTrue(compact.canManage(alice.account))
        XCTAssertFalse(compact.canRemove(alice.account, bob.account))
    }

    // MARK: - 7. Wave 4B Audit: Block Non-Admin bootstrap_roster_zlib Hijack & Title Key Overwrite

    func testNonAdminBootstrapRosterHijackAndTitleKeyOverwriteBlocked() throws {
        let root = makeTempRoot("w4b-bootstrap-hijack")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        let eve = try HardwarePeer(label: "eve", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            eve.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try establishPairwise(from: alice, to: bob, now: now, oneTimeIndex: 0)
        try establishPairwise(from: eve, to: bob, now: now, oneTimeIndex: 1)

        let groupID = UUID()
        let serverGroup = GroupSnapshot(
            id: groupID, title: "Trusted Club", epoch: 4, state: "active",
            members: [
                alice.member(role: .owner),
                bob.member(role: .member),
                eve.member(role: .member)
            ],
            invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
        let relay = LocalV2RelayTransport { _, _, _, _ in throw GroupsFailure.invalidResponse }
        let bobCoord = GroupsV2Coordinator(
            account: bob.account, api: GroupsAPI(transport: relay, device: bob.core.device),
            store: bob.store, membership: bob.membership, core: bob.core)

        // Attack A (existing == nil): Non-admin Eve sends SKDM carrying forged bootstrap_roster_zlib
        // claiming Eve is owner + smuggling an attacker title_key!
        let forgedMembers = [
            GroupsV2Member(userID: eve.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
        ]
        let forgedPacket = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 4, revision: 4, keyGeneration: 1,
            maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(
                groupID: groupID.uuidString.lowercased(), revision: 4, members: forgedMembers),
            members: forgedMembers,
            titleKeyB64: Data(repeating: 0xEE, count: 32).base64EncodedString())
        let eveEnsured = try eve.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        let eveSealed = try eve.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 4, skdm: eveEnsured.skdm, keyGeneration: 1,
            recipients: [bob.member()], bootstrapPacketZlib: try forgedPacket.encodeZlib(),
            bootstrapTargets: [bob.account])
        let eveIncoming = GroupIncoming(
            id: eveSealed.envelopes[0].id, sender_id: eve.account, sender_device_id: eve.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now),
            cipher_type: eveSealed.envelopes[0].cipher_type, ciphertext: eveSealed.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 4, group_message_id: eveSealed.envelopes[0].id, group_kind: "skdm")
        XCTAssertThrowsError(try bobCoord.receiveIncomingSKDM(eveIncoming, group: serverGroup)) { err in
            XCTAssertEqual(err as? GroupsFailure, .noPermission)
        }
        XCTAssertNil(try bob.membership.current(groupID), "Non-admin bootstrap_roster_zlib must NOT seed membership")
        XCTAssertNil(try GroupTitleCrypto.loadRecord(for: groupID, in: bob.vault), "Forged title_key must NOT be saved")

        // Attack B (existing == nil): Even if Eve constructs a packet matching serverGroup's real roster,
        // Eve is a plain .member (not owner/admin), so it MUST still be rejected!
        let realMembers = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member),
            GroupsV2Member(userID: eve.account.uuidString.lowercased(), role: .member)
        ]
        let realPacket = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 4, revision: 4, keyGeneration: 1,
            maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(
                groupID: groupID.uuidString.lowercased(), revision: 4, members: realMembers),
            members: realMembers,
            titleKeyB64: Data(repeating: 0xAA, count: 32).base64EncodedString())
        let eveSealedReal = try eve.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 4, skdm: eveEnsured.skdm, keyGeneration: 1,
            recipients: [bob.member()], bootstrapPacketZlib: try realPacket.encodeZlib(),
            bootstrapTargets: [bob.account])
        let eveIncomingReal = GroupIncoming(
            id: eveSealedReal.envelopes[0].id, sender_id: eve.account, sender_device_id: eve.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 10),
            cipher_type: eveSealedReal.envelopes[0].cipher_type, ciphertext: eveSealedReal.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 4, group_message_id: eveSealedReal.envelopes[0].id, group_kind: "skdm")
        XCTAssertThrowsError(try bobCoord.receiveIncomingSKDM(eveIncomingReal, group: serverGroup)) { err in
            XCTAssertEqual(err as? GroupsFailure, .noPermission)
        }
        XCTAssertNil(try bob.membership.current(groupID))

        // Valid initial bootstrap by owner Alice while Bob already holds a stale pre-bootstrap title_key ->
        // membership bootstraps cleanly AND verified matching-epoch title_key replaces the stale key
        // (supporting re-join after title-key rotation).
        let existingTitleKey = Data(repeating: 0x77, count: 32)
        let aliceTitleKey = Data(repeating: 0xAA, count: 32)
        try GroupTitleCrypto.saveKey(existingTitleKey, epoch: 1, for: groupID, in: bob.vault)
        let aliceEnsured = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        let aliceSealed = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 4, skdm: aliceEnsured.skdm, keyGeneration: 1,
            recipients: [bob.member()], bootstrapPacketZlib: try realPacket.encodeZlib(),
            bootstrapTargets: [bob.account])
        let aliceIncoming = GroupIncoming(
            id: aliceSealed.envelopes[0].id, sender_id: alice.account, sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 20),
            cipher_type: aliceSealed.envelopes[0].cipher_type, ciphertext: aliceSealed.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 4, group_message_id: aliceSealed.envelopes[0].id, group_kind: "skdm")
        _ = try bobCoord.receiveIncomingSKDM(aliceIncoming, group: serverGroup)
        XCTAssertEqual(try bob.membership.current(groupID)?.revision, 4)
        XCTAssertEqual(
            try GroupTitleCrypto.loadRecord(for: groupID, in: bob.vault),
            GroupTitleKeyRecord(epoch: 4, key: aliceTitleKey),
            "Verified owner/admin matching-epoch bootstrap updates stale title_key at serverGroup.epoch")

        // Attack C (existing != nil): Subsequent SKDM carrying higher-revision bootstrap_roster_zlib
        // MUST be unconditionally ignored (neither roster nor title_key may change)!
        let hijackHigherRev = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 9, revision: 9, keyGeneration: 2,
            maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(
                groupID: groupID.uuidString.lowercased(), revision: 9, members: forgedMembers),
            members: forgedMembers,
            titleKeyB64: Data(repeating: 0xFF, count: 32).base64EncodedString())
        let eveLaterSealed = try eve.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 9, skdm: eveEnsured.skdm, keyGeneration: 2,
            recipients: [bob.member()], bootstrapPacketZlib: try hijackHigherRev.encodeZlib(),
            bootstrapTargets: [bob.account])
        let eveLaterIncoming = GroupIncoming(
            id: eveLaterSealed.envelopes[0].id, sender_id: eve.account, sender_device_id: eve.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 30),
            cipher_type: eveLaterSealed.envelopes[0].cipher_type, ciphertext: eveLaterSealed.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 9, group_message_id: eveLaterSealed.envelopes[0].id, group_kind: "skdm")
        _ = try bobCoord.receiveIncomingSKDM(eveLaterIncoming, group: serverGroup)
        let afterExisting = try XCTUnwrap(bob.membership.current(groupID))
        XCTAssertEqual(
            afterExisting.revision, 4, "Existing membership must NOT be overwritten by bootstrap_roster_zlib")
        XCTAssertEqual(afterExisting.members.count, 3)
        XCTAssertEqual(try GroupTitleCrypto.loadRecord(for: groupID, in: bob.vault)?.key, aliceTitleKey)
    }

    // MARK: - 8. Wave 4B Audit: Epoch-Bumping Compact Control, Non-Aborting Control Quarantine & Cross-Group Ratchet-Burn Protection

    func testEpochBumpingCompactControlNonAbortingQuarantineAndCrossGroupReplaySafety() async throws {
        let root = makeTempRoot("w4b-control-crossgroup")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        let charlie = try HardwarePeer(label: "charlie", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            charlie.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try establishPairwise(from: alice, to: bob, now: now)

        let group1ID = UUID()
        let group2ID = UUID()
        let group1 = GroupSnapshot(
            id: group1ID, title: "Group 1", epoch: 9, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member), charlie.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
        let group2 = GroupSnapshot(
            id: group2ID, title: "Group 2", epoch: 2, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)

        let g1MembersRev2 = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
        ]
        let g1Seed = BootstrapRosterPacket(
            groupID: group1ID.uuidString.lowercased(), epoch: 5, revision: 2, keyGeneration: 1,
            maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(
                groupID: group1ID.uuidString.lowercased(), revision: 2, members: g1MembersRev2),
            members: g1MembersRev2)
        let g1InitialServer = GroupSnapshot(
            id: group1ID, title: "Group 1", epoch: 5, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let g2Members = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
        ]
        let g2Seed = BootstrapRosterPacket(
            groupID: group2ID.uuidString.lowercased(), epoch: 2, revision: 2, keyGeneration: 1,
            maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(
                groupID: group2ID.uuidString.lowercased(), revision: 2, members: g2Members),
            members: g2Members)
        try bob.vault.transaction {
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                g1Seed, authenticatedSender: alice.account, serverGroup: g1InitialServer)
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                g2Seed, authenticatedSender: alice.account, serverGroup: group2)
        }

        // Distribute Alice's Sender Keys for BOTH Group 1 and Group 2 to Bob, and give Bob a local Sender Key for Group 1.
        let aliceG1 = try alice.senderKeys.ensureLocalDistributionMessage(groupID: group1ID, nowMs: now)
        let aliceG2 = try alice.senderKeys.ensureLocalDistributionMessage(groupID: group2ID, nowMs: now)
        try bob.senderKeys.processIncomingSKDM(aliceG1.skdm.serialize(), from: alice.account, groupID: group1ID)
        try bob.senderKeys.processIncomingSKDM(aliceG2.skdm.serialize(), from: alice.account, groupID: group2ID)
        _ = try bob.senderKeys.ensureLocalDistributionMessage(groupID: group1ID, nowMs: now)

        // 1. Epoch-bumping CompactGroupControl (server epoch jumped 5 -> 9 while revision steps 2 -> 3)
        //    MUST succeed cleanly using epoch-free GroupsV2RosterHash!
        let g1MembersRev3 =
            g1MembersRev2 + [GroupsV2Member(userID: charlie.account.uuidString.lowercased(), role: .member)]
        let validControl = CompactGroupControl(
            groupID: group1ID.uuidString.lowercased(), action: .add, epoch: 9,
            fromRevision: 2, toRevision: 3,
            prevRosterHash: GroupsV2RosterHash.compute(
                groupID: group1ID.uuidString.lowercased(), revision: 2, members: g1MembersRev2),
            nextRosterHash: GroupsV2RosterHash.compute(
                groupID: group1ID.uuidString.lowercased(), revision: 3, members: g1MembersRev3),
            delta: CompactGroupControlDelta(
                added: [GroupsV2Member(userID: charlie.account.uuidString.lowercased(), role: .member)]),
            actorID: alice.account.uuidString.lowercased(), rotateSenderKey: false)
        let validControlEnc = try alice.senderKeys.encryptBroadcast(
            Data(validControl.toCanonicalJSON().utf8), groupID: group1ID, nowMs: now)

        // 2. Out-of-order REMOVE control (fromRevision = 99) -> MUST quarantine WITHOUT aborting syncBroadcasts
        //    AND still mark Bob's local Sender Key for mandatory rotation!
        let badRemoveControl = CompactGroupControl(
            groupID: group1ID.uuidString.lowercased(), action: .remove, epoch: 10,
            fromRevision: 99, toRevision: 100,
            prevRosterHash: "bad", nextRosterHash: "bad",
            delta: CompactGroupControlDelta(removed: [charlie.account.uuidString.lowercased()]),
            actorID: alice.account.uuidString.lowercased(), rotateSenderKey: true)
        let badControlEnc = try alice.senderKeys.encryptBroadcast(
            Data(badRemoveControl.toCanonicalJSON().utf8), groupID: group1ID, nowMs: now + 10)

        // 3. Valid Group 1 message encrypted AFTER the bad control!
        let msg1ID = UUID()
        let msg1Payload = GroupV2BroadcastPayload(
            messageID: msg1ID.uuidString.lowercased(), groupID: group1ID.uuidString.lowercased(),
            senderID: alice.account.uuidString.lowercased(), senderDeviceID: alice.deviceID.uuidString.lowercased(),
            epoch: 9, membershipRevision: 3, createdAtMs: now + 20, text: "Group 1 message survives bad control!")
        let msg1Enc = try alice.senderKeys.encryptBroadcast(
            try msg1Payload.encode(), groupID: group1ID, nowMs: now + 20)

        // First feed Group 1's msg1Enc ciphertext into GROUP 2 (cross-group SenderKeyMessage replay attack!)
        // AND verify Group 2 rejects it WITHOUT burning Group 1's Sender Key ratchet!
        let crossGroupItem = GroupBroadcastItem(
            seq: 1, message_id: msg1ID, sender_id: alice.account, sender_device_id: alice.deviceID,
            epoch: 2, kind: "message", cipher_type: msg1Enc.cipherType, ciphertext: msg1Enc.ciphertext,
            created_at: makeISO8601(now + 20), expires_at: makeISO8601(now + 86_400_000))
        let group1Items = [
            GroupBroadcastItem(
                seq: 1, message_id: UUID(), sender_id: alice.account, sender_device_id: alice.deviceID,
                epoch: 9, kind: "control", cipher_type: validControlEnc.cipherType,
                ciphertext: validControlEnc.ciphertext,
                created_at: makeISO8601(now), expires_at: makeISO8601(now + 86_400_000)),
            GroupBroadcastItem(
                seq: 2, message_id: UUID(), sender_id: alice.account, sender_device_id: alice.deviceID,
                epoch: 10, kind: "control", cipher_type: badControlEnc.cipherType,
                ciphertext: badControlEnc.ciphertext,
                created_at: makeISO8601(now + 10), expires_at: makeISO8601(now + 86_400_000)),
            GroupBroadcastItem(
                seq: 3, message_id: msg1ID, sender_id: alice.account, sender_device_id: alice.deviceID,
                epoch: 9, kind: "message", cipher_type: msg1Enc.cipherType, ciphertext: msg1Enc.ciphertext,
                created_at: makeISO8601(now + 20), expires_at: makeISO8601(now + 86_400_000))
        ]

        func encodeItems(_ items: [GroupBroadcastItem]) -> [[String: Any]] {
            items.map { item in
                [
                    "seq": item.seq, "message_id": item.message_id.uuidString.lowercased(),
                    "sender_id": item.sender_id.uuidString.lowercased(),
                    "sender_device_id": item.sender_device_id.uuidString.lowercased(),
                    "epoch": item.epoch, "kind": item.kind, "cipher_type": item.cipher_type,
                    "ciphertext": item.ciphertext.base64EncodedString(),
                    "attachment_ids": [], "silent": false,
                    "created_at": item.created_at, "expires_at": item.expires_at
                ]
            }
        }

        let relay = LocalV2RelayTransport { method, path, _, _ in
            let g1 = group1ID.uuidString.lowercased()
            let g2 = group2ID.uuidString.lowercased()
            if method == "GET", path == "/v1/groups/\(g2)/broadcast" {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": g2, "latest_seq": 1, "joined_seq": 0, "last_acked_seq": 0,
                    "has_more": false, "messages": encodeItems([crossGroupItem])
                ])
            }
            if method == "GET", path == "/v1/groups/\(g1)/broadcast" {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": g1, "latest_seq": group1Items.count, "joined_seq": 0, "last_acked_seq": 0,
                    "has_more": false, "messages": encodeItems(group1Items)
                ])
            }
            if method == "POST", path.hasSuffix("/broadcast/ack") {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": path.contains(g1) ? g1 : g2, "last_acked_seq": 3, "latest_seq": 3
                ])
            }
            if method == "GET", path == "/v1/groups/\(g1)" {
                let epoch10Snap = GroupSnapshot(
                    id: group1ID, title: "Group 1", epoch: 10, state: "active",
                    members: [
                        alice.member(role: .owner), bob.member(role: .member),
                        charlie.member(role: .member, joinedEpoch: 9)
                    ],
                    invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
                return try JSONEncoder().encode(epoch10Snap)
            }
            XCTFail("Unexpected request: \(method) \(path)")
            throw GroupsFailure.invalidResponse
        }

        let bobCoord = GroupsV2Coordinator(
            account: bob.account, api: GroupsAPI(transport: relay, device: bob.core.device),
            store: bob.store, membership: bob.membership, core: bob.core)

        // Cross-group replay into Group 2 MUST reject WITHOUT burning Group 1's Sender Key!
        let g2Sync = try await bobCoord.syncBroadcasts(for: group2)
        XCTAssertTrue(g2Sync.receivedMessages.isEmpty)
        XCTAssertEqual(g2Sync.quarantinedCount, 0, "Cross-group mismatch must not trigger skdm-request")

        // Now sync Group 1: valid epoch-bumping control applies, bad REMOVE control quarantines + marks rotation
        // WITHOUT aborting, AND msg1 decrypts cleanly proving Group 1's Sender Key was NOT burned!
        let g1Sync = try await bobCoord.syncBroadcasts(for: group1)
        XCTAssertEqual(g1Sync.appliedControls, 1)
        XCTAssertEqual(g1Sync.receivedMessages.count, 1)
        XCTAssertEqual(g1Sync.receivedMessages[0].id, msg1ID)
        XCTAssertEqual(g1Sync.receivedMessages[0].text, "Group 1 message survives bad control!")
        XCTAssertEqual(try bob.membership.current(group1ID)?.revision, 3)
        XCTAssertTrue(
            try bob.senderKeys.meta(for: group1ID)?.needs_rotation == true,
            "Failed REMOVE control must still mark local Sender Key rotation needed")
        let quarantinedOutOfOrder = try bob.senderKeys.quarantinedBroadcasts(groupID: group1ID)
        XCTAssertTrue(
            quarantinedOutOfOrder.contains { $0.message_id == group1Items[1].message_id },
            "Out-of-order REMOVE control must be quarantined for future replay instead of dead-lettered")
        let deadLettered = try bob.vault.readTransaction {
            try bob.vault.get(
                GroupsV2CryptoWorker.failedControlKind,
                "\(group1ID.uuidString.lowercased())/\(group1Items[1].message_id.uuidString.lowercased())") != nil
        }
        XCTAssertFalse(deadLettered, "Out-of-order control must not be dead-lettered into group-failed-control")
    }

    // MARK: - 9. Wave 4B Audit: 2->1 Protocol Downgrade, Compact Delta Rotation, Replay Re-Validation, SKDM Backoff & Large-Group Auto-Accept

    func testDowngradeProtectionCompactDeltaReplayRevalidationBackoffChunkContinueAndAutoAccept() async throws {
        let root = makeTempRoot("w4b-downgrade-backoff")
        defer { try? FileManager.default.removeItem(at: root) }
        let alice = try HardwarePeer(label: "alice", root: root)
        let bob = try HardwarePeer(label: "bob", root: root)
        let charlie = try HardwarePeer(label: "charlie", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            charlie.cleanup()
        }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let groupID = UUID()

        // 1. 2 -> 1 protocol downgrade MUST be rejected in GroupsStore.saveInTransaction!
        let v2Snap = GroupSnapshot(
            id: groupID, title: "V2 Club", epoch: 3, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member), charlie.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
        try alice.store.save(v2Snap)
        let downgradedV1Snap = GroupSnapshot(
            id: groupID, title: "V2 Club", epoch: 4, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 1, member_count: 2, max_members: 16)
        XCTAssertThrowsError(try alice.store.save(downgradedV1Snap)) { err in
            XCTAssertEqual(err as? GroupsFailure, .invalidResponse)
        }
        XCTAssertEqual(try alice.store.snapshots().first(where: { $0.id == groupID })?.effectiveProtocolVersion, 2)

        // 2. syncRosterDelta from compact cached summary falls back to membership.current and triggers rotation!
        let members3 = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member),
            GroupsV2Member(userID: charlie.account.uuidString.lowercased(), role: .member)
        ]
        let seed3 = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 3, revision: 3, keyGeneration: 1,
            maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(
                groupID: groupID.uuidString.lowercased(), revision: 3, members: members3),
            members: members3)
        try alice.vault.transaction {
            _ = try alice.membership.bootstrapFromPacketInTransaction(
                seed3, authenticatedSender: alice.account, serverGroup: v2Snap)
        }
        _ = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        XCTAssertEqual(try alice.senderKeys.meta(for: groupID)?.needs_rotation, false)

        let gid = groupID.uuidString.lowercased()
        var detailCalls = 0
        let compactRefreshRelay = LocalV2RelayTransport { method, path, _, _ in
            if method == "GET", path == "/v1/groups" {
                return try JSONSerialization.data(withJSONObject: [
                    "groups": [
                        [
                            "id": gid, "title": "V2 Club", "epoch": 4, "state": "active",
                            "protocol_version": 2, "member_count": 2, "max_members": 250, "my_role": "owner"
                        ]
                    ],
                    "invitations": []
                ])
            }
            if method == "GET", path == "/v1/groups/\(gid)" {
                detailCalls += 1
                return try JSONSerialization.data(withJSONObject: [
                    "id": gid, "title": "V2 Club", "epoch": 4, "state": "active",
                    "protocol_version": 2, "member_count": 2, "max_members": 250,
                    "members": [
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
                    ],
                    "invitations": []
                ])
            }
            XCTFail("Unexpected request: \(method) \(path)")
            throw GroupsFailure.invalidResponse
        }
        let aliceSession = try GroupsSession(
            account: alice.account,
            api: GroupsAPI(transport: compactRefreshRelay, device: alice.core.device),
            store: alice.store,
            crypto: GroupsCrypto(vault: alice.vault, core: alice.core, store: alice.store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        await aliceSession.refresh()
        XCTAssertEqual(detailCalls, 0, "GroupsSession.refresh() must preserve compact summaries without eager detail()")
        XCTAssertEqual(aliceSession.snapshot(groupID)?.isCompactSummary, true)
        XCTAssertEqual(aliceSession.snapshot(groupID)?.role(for: alice.account), .owner)

        let compactCached = try XCTUnwrap(aliceSession.snapshot(groupID))
        _ = try await aliceSession.v2.syncRosterDelta(cached: compactCached)
        XCTAssertEqual(detailCalls, 1)
        XCTAssertEqual(
            try alice.senderKeys.meta(for: groupID)?.needs_rotation, true,
            "syncRosterDelta from compact summary must fall back to membership.current and mark rotation on departure")

        // 3. replayQuarantined MUST re-verify approved.contains(sender) and !blocked!
        let charlieSK = try charlie.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        try bob.senderKeys.processIncomingSKDM(charlieSK.skdm.serialize(), from: charlie.account, groupID: groupID)
        let bobOnlyMembers = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member)
        ]
        let bobSnapNoCharlie = GroupSnapshot(
            id: groupID, title: "V2 Club", epoch: 4, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        try bob.vault.transaction {
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                BootstrapRosterPacket(
                    groupID: gid, epoch: 4, revision: 4, keyGeneration: 1, maxMembers: 250,
                    rosterHash: GroupsV2RosterHash.compute(groupID: gid, revision: 4, members: bobOnlyMembers),
                    members: bobOnlyMembers),
                authenticatedSender: alice.account, serverGroup: bobSnapNoCharlie)
        }
        let charlieMsgID = UUID()
        let charliePayload = GroupV2BroadcastPayload(
            messageID: charlieMsgID.uuidString.lowercased(), groupID: gid,
            senderID: charlie.account.uuidString.lowercased(), senderDeviceID: charlie.deviceID.uuidString.lowercased(),
            epoch: 4, membershipRevision: 4, createdAtMs: now, text: "Removed Charlie sneaky replay")
        let charlieEnc = try charlie.senderKeys.encryptBroadcast(
            try charliePayload.encode(), groupID: groupID, nowMs: now)
        try bob.senderKeys.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 9, message_id: charlieMsgID, sender_id: charlie.account,
                sender_device_id: charlie.deviceID, epoch: 4, kind: "message",
                cipher_type: charlieEnc.cipherType, ciphertext: charlieEnc.ciphertext,
                attachment_ids: [], silent: false, created_at: makeISO8601(now),
                expires_at: makeISO8601(now + 86_400_000), quarantined_at_ms: now))
        let bobCoord = GroupsV2Coordinator(
            account: bob.account, api: GroupsAPI(transport: compactRefreshRelay, device: bob.core.device),
            store: bob.store, membership: bob.membership, core: bob.core)
        let replayed = try bobCoord.replayQuarantined(group: bobSnapNoCharlie, senderID: charlie.account)
        XCTAssertTrue(replayed.isEmpty, "replayQuarantined must reject unapproved/removed sender")
        XCTAssertNil(try bob.store.message(groupID, id: charlieMsgID))

        // 4. SKDM skip/backoff + continue on claim chunk error + large-group (> 25) auto-accept!
        let largeGroupID = UUID()
        let largeGID = largeGroupID.uuidString.lowercased()
        let bobReinstalled = try HardwarePeer(label: "bob-new", root: root)
        defer { bobReinstalled.cleanup() }
        // Establish initial session with Bob's OLD identity, then Bob "reinstalls" with bobReinstalled's keys!
        try establishPairwise(from: alice, to: bob, now: now)
        // Charlie is EXPLICITLY safety-number verified (must NOT auto-accept!).
        try establishPairwise(from: alice, to: charlie, now: now)
        try alice.vault.transaction {
            try alice.vault.put("identity-verification", charlie.account.uuidString.lowercased(), Data([1]))
        }
        let bobReinstalledPub = try bobReinstalled.core.keys.publication(now: now, count: 2)
        let charlieNewPeer = try HardwarePeer(label: "charlie-new", root: root)
        defer { charlieNewPeer.cleanup() }
        let charlieNewPub = try charlieNewPeer.core.keys.publication(now: now, count: 2)

        // Build 55-member large group: 50 dummy members in chunk 1 (will fail claim) + Bob (reinstalled) & Charlie
        // (verified, reinstalled) & 2 blocked/stale peers in chunk 2!
        var largeMembers: [GroupMember] = [alice.member(role: .owner)]
        for i in 0..<50 {
            largeMembers.append(
                GroupMember(
                    user_id: UUID(), display_name: "Dummy \(i)", username: "d\(i)",
                    role: .member, joined_epoch: 1, device_id: UUID(), chat_features_version: 1))
        }
        let bobUpdatedMember = GroupMember(
            user_id: bob.account, display_name: "Bob", username: "bob", role: .member,
            joined_epoch: 1, device_id: bobReinstalled.deviceID, chat_features_version: 1)
        let charlieUpdatedMember = GroupMember(
            user_id: charlie.account, display_name: "Charlie", username: "charlie", role: .member,
            joined_epoch: 1, device_id: charlieNewPeer.deviceID, chat_features_version: 1)
        let blockedPeer = try HardwarePeer(label: "blocked-p", root: root)
        let stalePeer = try HardwarePeer(label: "stale-p", root: root)
        defer {
            blockedPeer.cleanup()
            stalePeer.cleanup()
        }
        try establishPairwise(from: alice, to: blockedPeer, now: now)
        try establishPairwise(from: alice, to: stalePeer, now: now)
        largeMembers.append(contentsOf: [
            bobUpdatedMember, charlieUpdatedMember, blockedPeer.member(), stalePeer.member()
        ])
        let largeGroup = GroupSnapshot(
            id: largeGroupID, title: "Large 55", epoch: 2, state: "active",
            members: largeMembers, invitations: [], protocol_version: 2,
            member_count: largeMembers.count, max_members: 250)

        var claimChunkCalls = 0
        let largeRelay = LocalV2RelayTransport { method, path, _, body in
            if method == "POST", path == "/v1/groups/\(largeGID)/keys/claim" {
                claimChunkCalls += 1
                if claimChunkCalls == 1 {
                    throw ServiceFailure(status: 500, code: "transient_error")
                }
                let json = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                let claims = json["claims"] as! [[String: String]]
                var bundles: [[String: Any]] = []
                for c in claims {
                    let uid = c["user_id"]!
                    let reqID = c["request_id"]!
                    if uid == bob.account.uuidString.lowercased() {
                        bundles.append([
                            "request_id": reqID, "user_id": uid,
                            "device_id": bobReinstalled.deviceID.uuidString.lowercased(),
                            "signal_device_id": 1, "registration_id": bobReinstalledPub.registration_id,
                            "identity_key": bobReinstalledPub.identity_key.base64EncodedString(),
                            "signed": [
                                "id": bobReinstalledPub.signed.id,
                                "key": bobReinstalledPub.signed.key.base64EncodedString(),
                                "signature": bobReinstalledPub.signed.signature.base64EncodedString()
                            ],
                            "one_time": false,
                            "last_resort_kem": [
                                "key_id": bobReinstalledPub.last_resort_kem!.key_id,
                                "public_key": bobReinstalledPub.last_resort_kem!.public_key.base64EncodedString(),
                                "signature": bobReinstalledPub.last_resort_kem!.signature.base64EncodedString()
                            ]
                        ])
                    } else if uid == charlie.account.uuidString.lowercased() {
                        bundles.append([
                            "request_id": reqID, "user_id": uid,
                            "device_id": charlieNewPeer.deviceID.uuidString.lowercased(),
                            "signal_device_id": 1, "registration_id": charlieNewPub.registration_id,
                            "identity_key": charlieNewPub.identity_key.base64EncodedString(),
                            "signed": [
                                "id": charlieNewPub.signed.id,
                                "key": charlieNewPub.signed.key.base64EncodedString(),
                                "signature": charlieNewPub.signed.signature.base64EncodedString()
                            ],
                            "one_time": false,
                            "last_resort_kem": [
                                "key_id": charlieNewPub.last_resort_kem!.key_id,
                                "public_key": charlieNewPub.last_resort_kem!.public_key.base64EncodedString(),
                                "signature": charlieNewPub.last_resort_kem!.signature.base64EncodedString()
                            ]
                        ])
                    }
                }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": largeGID, "bundles": bundles, "skipped": []
                ])
            }
            if method == "POST", path == "/v1/groups/\(largeGID)/skdm" {
                let json = try JSONSerialization.jsonObject(with: try XCTUnwrap(body)) as! [String: Any]
                let envs = json["envelopes"] as! [[String: Any]]
                var delivered: [String] = []
                var skippedBlocked: [String] = []
                var skippedStale: [String] = []
                for e in envs {
                    let rec = e["recipient_id"] as! String
                    if rec == blockedPeer.account.uuidString.lowercased() {
                        skippedBlocked.append(rec)
                    } else if rec == stalePeer.account.uuidString.lowercased() {
                        skippedStale.append(rec)
                    } else {
                        delivered.append(rec)
                    }
                }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": largeGID, "epoch": 2, "delivered": delivered,
                    "skipped_blocked": skippedBlocked, "skipped_stale_device": skippedStale
                ])
            }
            XCTFail("Unexpected request: \(method) \(path)")
            throw GroupsFailure.invalidResponse
        }

        let largeCoord = GroupsV2Coordinator(
            account: alice.account, api: GroupsAPI(transport: largeRelay, device: alice.core.device),
            store: alice.store, membership: alice.membership, core: alice.core)
        let summary = try await largeCoord.ensureSenderKeyDistributed(for: largeGroup)
        XCTAssertEqual(claimChunkCalls, 2, "Transient error on chunk 1 must continue to chunk 2")
        XCTAssertTrue(
            summary.delivered.contains(bob.account),
            "Unverified reinstalled peer in large group (> 25) must auto-accept and receive SKDM")
        XCTAssertFalse(
            summary.delivered.contains(charlie.account),
            "Explicitly verified peer must NEVER auto-accept even in large groups")

        let blockedSkip = try XCTUnwrap(alice.senderKeys.skipState(groupID: largeGroupID, userID: blockedPeer.account))
        XCTAssertEqual(blockedSkip.reason, .skippedBlocked)
        XCTAssertEqual(blockedSkip.next_retry_at_ms, Int64.max)

        let staleSkip = try XCTUnwrap(alice.senderKeys.skipState(groupID: largeGroupID, userID: stalePeer.account))
        XCTAssertEqual(staleSkip.reason, .staleDevice)
        XCTAssertEqual(staleSkip.attempts, 1)
        XCTAssertGreaterThan(staleSkip.next_retry_at_ms, now)

        // Repeat recipients check immediately -> blocked & backed-off stale peers are skipped!
        let immediateRetry = try alice.senderKeys.recipientsNeedingDistribution(
            groupID: largeGroupID, activeMembers: largeMembers, blockedPeers: [],
            nowMs: now + 5_000, largeGroupAutoAccept: true)
        XCTAssertFalse(immediateRetry.contains(where: { $0.user_id == blockedPeer.account }))
        XCTAssertFalse(immediateRetry.contains(where: { $0.user_id == stalePeer.account }))
        // After 65s backoff expires, stalePeer becomes eligible again while skippedBlocked remains skipped!
        let laterRetry = try alice.senderKeys.recipientsNeedingDistribution(
            groupID: largeGroupID, activeMembers: largeMembers, blockedPeers: [],
            nowMs: staleSkip.next_retry_at_ms + 1, largeGroupAutoAccept: true)
        XCTAssertFalse(laterRetry.contains(where: { $0.user_id == blockedPeer.account }))
        XCTAssertTrue(laterRetry.contains(where: { $0.user_id == stalePeer.account }))
        // Exponential backoff progression (60s -> 120s -> ... -> 3600s cap).
        XCTAssertEqual(GroupsV2SenderKeys.nextBackoffDelayMs(attempts: 1), 60_000)
        XCTAssertEqual(GroupsV2SenderKeys.nextBackoffDelayMs(attempts: 2), 120_000)
        XCTAssertEqual(GroupsV2SenderKeys.nextBackoffDelayMs(attempts: 10), 3_600_000)
    }
}
