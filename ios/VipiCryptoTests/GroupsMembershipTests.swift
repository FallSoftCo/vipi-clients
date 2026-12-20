import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class GroupsMembershipTests: XCTestCase {
    func testSharedAuthenticatedMembershipFixtures() throws {
        let url = try XCTUnwrap(
            Bundle(for: Self.self).url(forResource: "groups-membership-cases", withExtension: "json"))
        let root = try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as! [String: Any]
        let decoder = JSONDecoder()
        for fixture in root["cases"] as! [[String: Any]] {
            let name = fixture["name"] as! String
            do {
                guard fixture["identity_pinned"] as? Bool == true else { throw GroupsFailure.identityChanged }
                let group = UUID(uuidString: fixture["group_id"] as! String)!
                let previous = try decoder.decode(
                    [GroupApprovedPerson].self, from: JSONSerialization.data(withJSONObject: fixture["previous"]!))
                let approved = GroupApprovedRoster(
                    group_id: group, revision: fixture["revision"] as! Int, members: previous)
                let transition = try decoder.decode(
                    GroupRosterTransition.self, from: JSONSerialization.data(withJSONObject: fixture["control"]!))
                let next = try transition.validated(
                    group: group, previous: approved,
                    authenticatedSender: UUID(uuidString: fixture["authenticated_actor"] as! String)!)
                XCTAssertNil(fixture["error"], name)
                XCTAssertEqual(next.revision, approved.revision + 1, name)
                XCTAssertEqual(Set(next.members), Set(transition.members), name)
            } catch { XCTAssertNotNil(fixture["error"], "Unexpected rejection: \(name): \(error)") }
        }
    }
    func testSelectionCountsCreatorAndCannotSelectSelf() throws {
        let account = UUID(), people = (0..<15).map { _ in UUID() }
        var selected = Set<UUID>()
        for person in people { selected = try GroupSelection.toggled(person, in: selected, account: account) }
        XCTAssertEqual(selected.count, 15)
        XCTAssertThrowsError(try GroupSelection.toggled(UUID(), in: selected, account: account))
        XCTAssertThrowsError(try GroupSelection.toggled(account, in: [], account: account))
        XCTAssertEqual(try GroupSelection.toggled(people[0], in: selected, account: account).count, 14)
    }
    func testRelayMemberAndRoleChangesNeverMatchApprovedRoster() {
        let account = UUID(), peer = UUID(), group = UUID()
        let approved = GroupApprovedRoster(
            group_id: group, revision: 1, members: [.init(user_id: account, role: .owner)])
        let snapshot = GroupSnapshot(
            id: group, title: "Friends", epoch: 99, state: "active",
            members: [
                .init(
                    user_id: account, display_name: "A", username: "aaa", role: .owner, joined_epoch: 1,
                    device_id: UUID()),
                .init(
                    user_id: peer, display_name: "B", username: "bbb", role: .member, joined_epoch: 99,
                    device_id: UUID())
            ], invitations: [])
        XCTAssertFalse(approved.matches(snapshot))
        XCTAssertFalse(approved.contains(peer))
    }

    private func makeISO8601(_ ms: Int64) -> String {
        let fmt = ISO8601DateFormatter()
        fmt.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return fmt.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
    }

    private func establishPairwise(
        from sender: GroupsV2HardwareTests.HardwarePeer,
        to recipient: GroupsV2HardwareTests.HardwarePeer,
        now: Int64,
        oneTimeIndex: Int = 0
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

    private func makeV2Members(
        owner: GroupsV2HardwareTests.HardwarePeer, member: GroupsV2HardwareTests.HardwarePeer
    ) -> [GroupsV2Member] {
        [
            GroupsV2Member(userID: owner.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: member.account.uuidString.lowercased(), role: .member)
        ].sorted { $0.canonicalUserID < $1.canonicalUserID }
    }

    private func makeV2Snapshot(
        groupID: UUID, epoch: Int, owner: GroupsV2HardwareTests.HardwarePeer,
        member: GroupsV2HardwareTests.HardwarePeer, joinedEpoch: Int = 1
    ) -> GroupSnapshot {
        GroupSnapshot(
            id: groupID, title: "Team", epoch: epoch, state: "active",
            members: [
                owner.member(role: .owner, joinedEpoch: 1),
                member.member(role: .member, joinedEpoch: joinedEpoch)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
    }

    func testBootstrapOverwritesRotatedTitleKeyAndEnforcesServerEpoch() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc6-boot-\(UUID().uuidString)")
        let owner = UUID(), member = UUID(), outsider = UUID(), groupID = UUID()
        defer {
            KeychainStore.delete(account: "messages-" + member.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
        }
        let vault = try MessageVault(account: member, directory: root)
        defer { try? vault.close() }
        let membership = GroupsMembership(vault: vault)
        let oldKey = Data(repeating: 0x11, count: 32)
        let rotatedKey = Data(repeating: 0x22, count: 32)
        let spoofKey = Data(repeating: 0x33, count: 32)
        let members = [
            GroupsV2Member(userID: owner.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: member.uuidString.lowercased(), role: .member)
        ].sorted { $0.canonicalUserID < $1.canonicalUserID }
        // Intentionally make revision (9) > server epoch (5) to prove we store serverGroup.epoch (5),
        // NOT max(epoch, revision).
        let hash = GroupsV2RosterHash.compute(
            groupID: groupID.uuidString.lowercased(), revision: 9, members: members)
        let snapEpoch5 = GroupSnapshot(
            id: groupID, title: "Team", epoch: 5, state: "active",
            members: [
                .init(
                    user_id: owner, display_name: "Owner", username: "owner1", role: .owner, joined_epoch: 1,
                    device_id: UUID()),
                .init(
                    user_id: member, display_name: "Member", username: "mem1", role: .member, joined_epoch: 4,
                    device_id: UUID())
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)

        try vault.transaction {
            try GroupTitleCrypto.saveKeyInTransaction(oldKey, epoch: 1, for: groupID, in: vault)
        }
        let zeroEpochPacket = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 0, revision: 9, keyGeneration: 1, maxMembers: 250,
            rosterHash: hash, members: members, titleKeyB64: rotatedKey.base64EncodedString())
        XCTAssertThrowsError(
            try vault.transaction {
                try membership.bootstrapFromPacketInTransaction(
                    zeroEpochPacket, authenticatedSender: owner, serverGroup: snapEpoch5)
            })
        let stalePacket = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 4, revision: 9, keyGeneration: 1, maxMembers: 250,
            rosterHash: hash, members: members, titleKeyB64: rotatedKey.base64EncodedString())
        XCTAssertThrowsError(
            try vault.transaction {
                try membership.bootstrapFromPacketInTransaction(
                    stalePacket, authenticatedSender: owner, serverGroup: snapEpoch5)
            })
        XCTAssertThrowsError(
            try vault.transaction {
                try membership.bootstrapFromPacketInTransaction(
                    BootstrapRosterPacket(
                        groupID: groupID.uuidString.lowercased(), epoch: 5, revision: 9, keyGeneration: 1,
                        maxMembers: 250, rosterHash: hash, members: members,
                        titleKeyB64: spoofKey.base64EncodedString()),
                    authenticatedSender: outsider, serverGroup: snapEpoch5)
            })
        XCTAssertEqual(try GroupTitleCrypto.loadRecord(for: groupID, in: vault)?.key, oldKey)

        let validPacket = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 5, revision: 9, keyGeneration: 1, maxMembers: 250,
            rosterHash: hash, members: members, titleKeyB64: rotatedKey.base64EncodedString())
        let savedRecord = try vault.transaction {
            _ = try membership.bootstrapFromPacketInTransaction(
                validPacket, authenticatedSender: owner, serverGroup: snapEpoch5)
            return try GroupTitleCrypto.loadRecordInTransaction(for: groupID, in: vault)
        }
        XCTAssertEqual(savedRecord?.key, rotatedKey)
        XCTAssertEqual(savedRecord?.epoch, 5)

        // Post-bootstrap packet cannot overwrite an already-bootstrapped member's title key or roster.
        let latePacket = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 5, revision: 9, keyGeneration: 2, maxMembers: 250,
            rosterHash: hash, members: members, titleKeyB64: spoofKey.base64EncodedString())
        try vault.transaction {
            _ = try membership.bootstrapFromPacketInTransaction(
                latePacket, authenticatedSender: owner, serverGroup: snapEpoch5)
        }
        XCTAssertEqual(try GroupTitleCrypto.loadRecord(for: groupID, in: vault)?.key, rotatedKey)
    }

    func testBuildBootstrapPacketZlibUsesRosterEpochOnlyWhenApprovedMatches() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-bs-ep-\(UUID().uuidString)")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let eve = try GroupsV2HardwareTests.HardwarePeer(label: "eve", root: root)
        defer {
            alice.cleanup()
            eve.cleanup()
            try? FileManager.default.removeItem(at: root)
        }
        let groupID = UUID()
        let createdEpoch1 = GroupSnapshot(
            id: groupID, title: "Room", epoch: 1, state: "active",
            members: [alice.member(role: .owner, joinedEpoch: 1)],
            invitations: [], protocol_version: 2, member_count: 1, max_members: 250)
        try alice.membership.createdLocally(createdEpoch1, expectedID: groupID)
        let worker = GroupsV2CryptoWorker(
            account: alice.account, deviceID: alice.deviceID, store: alice.store,
            membership: alice.membership, senderKeys: alice.senderKeys)

        let renamedEpoch5 = GroupSnapshot(
            id: groupID, title: "Room Renamed", epoch: 5, state: "active",
            members: [alice.member(role: .owner, joinedEpoch: 1)],
            invitations: [], protocol_version: 2, member_count: 1, max_members: 250)
        let matchingBytes = try XCTUnwrap(worker.buildBootstrapPacketZlib(for: renamedEpoch5))
        let matchingPacket = try BootstrapRosterPacket.decodeAndVerify(matchingBytes)
        XCTAssertEqual(matchingPacket.epoch, 5)

        let injectedEpoch5 = makeV2Snapshot(groupID: groupID, epoch: 5, owner: alice, member: eve)
        XCTAssertNil(try worker.buildBootstrapPacketZlib(for: injectedEpoch5))

        // Legacy/V1 approved record with `epoch == nil` and `!approved.matches(roster)` must return nil
        // (never stamp untrusted `roster.epoch` onto a disagreeing roster).
        let legacyNilEpoch = GroupApprovedRoster(
            group_id: groupID, revision: 1,
            members: [.init(user_id: alice.account, role: .owner)], epoch: nil)
        try alice.vault.transaction {
            try alice.vault.put(
                "group-approved", groupID.uuidString.lowercased(), JSONEncoder().encode(legacyNilEpoch))
        }
        XCTAssertNil(try worker.buildBootstrapPacketZlib(for: injectedEpoch5))
    }

    func testReceiveIncomingSKDMRefreshingHandlesStaleCompactAndNilSnapshotsWithoutRollback() async throws {
        let now: Int64 = 1_765_000_000_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-skdm-ref-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: root) }

        let scenarios: [(label: String, cachedMode: String, itemEpoch: Int, rotatedByte: UInt8)] = [
            ("stale", "stale", 5, 0x22),
            ("compact", "compact", 5, 0x33),
            ("nil", "nil", 5, 0x44),
            ("retry-stale-item-epoch", "stale", 4, 0x55)
        ]
        for scenario in scenarios {
            let alice = try GroupsV2HardwareTests.HardwarePeer(label: "a-\(scenario.label)", root: root)
            let bob = try GroupsV2HardwareTests.HardwarePeer(label: "b-\(scenario.label)", root: root)
            defer {
                alice.cleanup()
                bob.cleanup()
            }
            let groupID = UUID()
            let gidLower = groupID.uuidString.lowercased()
            let fullEpoch5 = makeV2Snapshot(groupID: groupID, epoch: 5, owner: alice, member: bob, joinedEpoch: 4)
            let staleEpoch4 = makeV2Snapshot(groupID: groupID, epoch: 4, owner: alice, member: bob, joinedEpoch: 1)
            let compactEpoch5 = GroupSnapshot(
                id: groupID, title: "Team", epoch: 5, state: "active", members: [], invitations: [],
                protocol_version: 2, member_count: 2, max_members: 250, my_role: .member)
            let oldTitleKey = Data(repeating: 0x11, count: 32)
            let rotatedTitleKey = Data(repeating: scenario.rotatedByte, count: 32)
            try GroupTitleCrypto.saveKey(oldTitleKey, epoch: 1, for: groupID, in: bob.vault)
            try establishPairwise(from: alice, to: bob, now: now)

            let members = makeV2Members(owner: alice, member: bob)
            let packet = BootstrapRosterPacket(
                groupID: gidLower, epoch: 5, revision: 7, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 7, members: members),
                members: members, titleKeyB64: rotatedTitleKey.base64EncodedString())
            let ensured = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
            let sealed = try alice.senderKeys.sealSKDMEnvelopes(
                groupID: groupID, epoch: scenario.itemEpoch, skdm: ensured.skdm, keyGeneration: 1,
                recipients: [bob.member()], bootstrapPacketZlib: try packet.encodeZlib(),
                bootstrapTargets: [bob.account])
            let msgID = UUID()
            let msgPlain = try alice.vault.readTransaction {
                try GroupsV2BroadcastCodec.encodePayloadInTransaction(
                    message: GroupMessage(
                        id: msgID, groupID: groupID, epoch: 5, membershipRevision: 7,
                        sender: alice.account, text: "hello-\(scenario.label)",
                        createdAt: now + 50, delivery: .queued),
                    roster: fullEpoch5, account: alice.account, deviceID: alice.deviceID,
                    behavior: fullEpoch5.largeRoomBehavior, vault: alice.vault, nowMs: now + 50)
            }
            let encMsg = try alice.senderKeys.encryptBroadcast(msgPlain, groupID: groupID, nowMs: now + 50)
            try bob.senderKeys.quarantineBroadcast(
                GroupV2QuarantinedBroadcast(
                    group_id: groupID, seq: 1, message_id: msgID, sender_id: alice.account,
                    sender_device_id: alice.deviceID, epoch: 5, kind: "message",
                    cipher_type: encMsg.cipherType, ciphertext: encMsg.ciphertext, attachment_ids: [],
                    silent: false, created_at: makeISO8601(now + 50), expires_at: makeISO8601(now + 86_400_000),
                    quarantined_at_ms: now + 55))

            var detailFetches = 0
            var refreshedSnapshot: GroupSnapshot?
            let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, _ in
                if method == "GET" && path == "/v1/groups/\(gidLower)" {
                    detailFetches += 1
                    return try JSONEncoder().encode(fullEpoch5)
                }
                throw ServiceFailure(status: 404, code: "not_found")
            }
            let bobCoord = GroupsV2Coordinator(
                account: bob.account, api: GroupsAPI(transport: transport, device: bob.core.device),
                store: bob.store, membership: bob.membership, core: bob.core,
                onRosterRefreshed: { refreshedSnapshot = $0 }, nowMsProvider: { now + 60 })
            let initialGroup: GroupSnapshot?
            switch scenario.cachedMode {
            case "stale": initialGroup = staleEpoch4
            case "compact": initialGroup = compactEpoch5
            default: initialGroup = nil
            }
            let env = sealed.envelopes[0]
            let incoming = GroupIncoming(
                id: env.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 60),
                cipher_type: env.cipher_type, ciphertext: env.ciphertext,
                group_id: groupID, group_epoch: scenario.itemEpoch, group_message_id: env.id, group_kind: "skdm")
            let recovered = try await bobCoord.receiveIncomingSKDMRefreshing(incoming, group: initialGroup)
            XCTAssertEqual(detailFetches, 1, scenario.label)
            XCTAssertEqual(refreshedSnapshot?.epoch, 5, scenario.label)
            XCTAssertEqual(try bob.membership.current(groupID)?.revision, 7, scenario.label)
            XCTAssertEqual(
                try GroupTitleCrypto.loadRecord(for: groupID, in: bob.vault),
                GroupTitleKeyRecord(epoch: 5, key: rotatedTitleKey), scenario.label)
            XCTAssertEqual(recovered.map(\.text), ["hello-\(scenario.label)"], scenario.label)
        }

        // Mismatched packet epoch (4 != server 5) and epoch 0 must fail closed even after refresh.
        for badEpoch in [0, 4] {
            let alice = try GroupsV2HardwareTests.HardwarePeer(label: "bad-a-\(badEpoch)", root: root)
            let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bad-b-\(badEpoch)", root: root)
            defer {
                alice.cleanup()
                bob.cleanup()
            }
            let groupID = UUID()
            let gidLower = groupID.uuidString.lowercased()
            let fullEpoch5 = makeV2Snapshot(groupID: groupID, epoch: 5, owner: alice, member: bob)
            let oldKey = Data(repeating: 0x19, count: 32)
            try GroupTitleCrypto.saveKey(oldKey, epoch: 1, for: groupID, in: bob.vault)
            try establishPairwise(from: alice, to: bob, now: now)
            let members = makeV2Members(owner: alice, member: bob)
            let badPacket = BootstrapRosterPacket(
                groupID: gidLower, epoch: badEpoch, revision: 2, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 2, members: members),
                members: members, titleKeyB64: Data(repeating: 0xEE, count: 32).base64EncodedString())
            let ensured = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
            let sealed = try alice.senderKeys.sealSKDMEnvelopes(
                groupID: groupID, epoch: max(1, badEpoch), skdm: ensured.skdm, keyGeneration: 1,
                recipients: [bob.member()], bootstrapPacketZlib: try badPacket.encodeZlib(),
                bootstrapTargets: [bob.account])
            let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, _ in
                if method == "GET" && path == "/v1/groups/\(gidLower)" { return try JSONEncoder().encode(fullEpoch5) }
                throw ServiceFailure(status: 404, code: "not_found")
            }
            let bobCoord = GroupsV2Coordinator(
                account: bob.account, api: GroupsAPI(transport: transport, device: bob.core.device),
                store: bob.store, membership: bob.membership, core: bob.core, nowMsProvider: { now + 10 })
            let env = sealed.envelopes[0]
            let incoming = GroupIncoming(
                id: env.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(now + 10),
                cipher_type: env.cipher_type, ciphertext: env.ciphertext,
                group_id: groupID, group_epoch: max(1, badEpoch), group_message_id: env.id, group_kind: "skdm")
            do {
                _ = try await bobCoord.receiveIncomingSKDMRefreshing(incoming, group: fullEpoch5)
                XCTFail("Expected rejection for bad packet epoch \(badEpoch)")
            } catch let error as GroupsFailure {
                XCTAssertEqual(error, .noPermission)
            }
            XCTAssertNil(try bob.membership.current(groupID))
            XCTAssertEqual(try GroupTitleCrypto.loadRecord(for: groupID, in: bob.vault)?.key, oldKey)
        }
    }

    func testQuietRoomBootstrapAutoRequestThrottleAndQuarantineReRequest() async throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-heal-\(UUID().uuidString)")
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        let owner = UUID(), admin = UUID(), blockedAdmin = UUID(), plainMember = UUID(), groupID = UUID()
        defer {
            bob.cleanup()
            try? FileManager.default.removeItem(at: root)
        }
        let gidLower = groupID.uuidString.lowercased()
        let group = GroupSnapshot(
            id: groupID, title: "Quiet Room", epoch: 3, state: "active",
            members: [
                .init(
                    user_id: owner, display_name: "O", username: "owner", role: .owner, joined_epoch: 1,
                    device_id: UUID()),
                .init(
                    user_id: admin, display_name: "A", username: "admin", role: .admin, joined_epoch: 1,
                    device_id: UUID()),
                .init(
                    user_id: blockedAdmin, display_name: "B", username: "blocked", role: .admin, joined_epoch: 1,
                    device_id: UUID()),
                .init(
                    user_id: plainMember, display_name: "M", username: "member", role: .member, joined_epoch: 2,
                    device_id: UUID()),
                bob.member(role: .member, joinedEpoch: 3)
            ],
            invitations: [], protocol_version: 2, member_count: 5, max_members: 250)

        var clockMs: Int64 = 1_765_000_000_000
        var shouldFailRequest = false
        var requestedBatches: [[String]] = []
        let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, body in
            if method == "POST" && path == "/v1/groups/\(gidLower)/skdm-request" {
                if shouldFailRequest { throw ServiceFailure(status: 503, code: "unavailable") }
                let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                let senders = obj?["sender_user_ids"] as? [String] ?? []
                requestedBatches.append(senders)
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower,
                        "requester_id": bob.account.uuidString.lowercased(),
                        "requester_device_id": bob.deviceID.uuidString.lowercased(),
                        "notified": senders,
                        "skipped": []
                    ])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        let coord = GroupsV2Coordinator(
            account: bob.account, api: GroupsAPI(transport: transport, device: bob.core.device),
            store: bob.store, membership: bob.membership, core: bob.core,
            blockedPeersProvider: { [blockedAdmin] }, nowMsProvider: { clockMs })

        shouldFailRequest = true
        let offlineSent = await coord.requestBootstrapIfNeeded(for: group)
        XCTAssertFalse(offlineSent)
        XCTAssertFalse(coord.isBootstrapPending(groupID: groupID))

        shouldFailRequest = false
        clockMs += 60_000
        let firstSent = await coord.requestBootstrapIfNeeded(for: group)
        XCTAssertTrue(firstSent)
        XCTAssertTrue(coord.isBootstrapPending(groupID: groupID))
        let expectedAdmins = Set([owner.uuidString.lowercased(), admin.uuidString.lowercased()])
        XCTAssertEqual(Set(requestedBatches.last ?? []), expectedAdmins)

        // Throttled within 60s window.
        clockMs += 59_999
        let throttled = await coord.requestBootstrapIfNeeded(for: group)
        XCTAssertFalse(throttled)
        XCTAssertEqual(requestedBatches.count, 1)

        // Re-fires once 60s elapsed.
        clockMs += 1
        let secondSent = await coord.requestBootstrapIfNeeded(for: group)
        XCTAssertTrue(secondSent)
        XCTAssertEqual(requestedBatches.count, 2)

        coord.markBootstrapResolved(groupID: groupID)
        XCTAssertFalse(coord.isBootstrapPending(groupID: groupID))

        // Membership conflict blocks auto-request.
        try bob.vault.transaction {
            try bob.vault.put("group-membership-conflict", gidLower, Data("{}".utf8))
        }
        let conflictSent = await coord.requestBootstrapIfNeeded(for: group, force: true)
        XCTAssertFalse(conflictSent)
        XCTAssertEqual(requestedBatches.count, 2)
        try bob.vault.transaction { try bob.vault.remove("group-membership-conflict", gidLower) }

        // Quarantined senders re-request excludes blocked & self and enforces 60s throttle.
        for (idx, sender) in [plainMember, blockedAdmin, bob.account].enumerated() {
            try bob.senderKeys.quarantineBroadcast(
                GroupV2QuarantinedBroadcast(
                    group_id: groupID, seq: idx + 1, message_id: UUID(),
                    sender_id: sender, sender_device_id: UUID(), epoch: 3, kind: "message", cipher_type: 7,
                    ciphertext: Data(repeating: 0xAA, count: 40), attachment_ids: [], silent: false,
                    created_at: makeISO8601(clockMs), expires_at: makeISO8601(clockMs + 86_400_000),
                    quarantined_at_ms: clockMs))
        }
        XCTAssertEqual(
            try bob.senderKeys.quarantinedSenders(groupID: groupID, nowMs: clockMs),
            [plainMember, blockedAdmin, bob.account])
        let q1 = await coord.reRequestQuarantinedSenders(for: group)
        XCTAssertTrue(q1)
        XCTAssertEqual(requestedBatches.last, [plainMember.uuidString.lowercased()])
        clockMs += 59_999
        let qThrottled = await coord.reRequestQuarantinedSenders(for: group)
        XCTAssertFalse(qThrottled)
        clockMs += 1
        let q2 = await coord.reRequestQuarantinedSenders(for: group)
        XCTAssertTrue(q2)
        XCTAssertEqual(requestedBatches.count, 4)
    }

    func testSyncBroadcastsMaxPageEpochTriggersRosterDeltaRefresh() async throws {
        let now: Int64 = 1_765_000_000_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-epoch-\(UUID().uuidString)")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            try? FileManager.default.removeItem(at: root)
        }
        let groupID = UUID()
        let gidLower = groupID.uuidString.lowercased()
        let cachedEpoch2 = makeV2Snapshot(groupID: groupID, epoch: 2, owner: alice, member: bob)
        let freshEpoch4 = makeV2Snapshot(groupID: groupID, epoch: 4, owner: alice, member: bob)
        var deltaQueries: [String?] = []
        var refreshed: GroupSnapshot?

        let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, query, _ in
            if method == "GET" && path == "/v1/groups/\(gidLower)/broadcast" {
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "latest_seq": 1, "joined_seq": 0, "last_acked_seq": 0, "has_more": false,
                        "messages": [
                            [
                                "seq": 1, "message_id": UUID().uuidString.lowercased(),
                                "sender_id": alice.account.uuidString.lowercased(),
                                "sender_device_id": alice.deviceID.uuidString.lowercased(),
                                "epoch": 4, "kind": "message", "cipher_type": 7,
                                "ciphertext": Data(repeating: 0x01, count: 40).base64EncodedString(),
                                "attachment_ids": [], "silent": false,
                                "created_at": self.makeISO8601(now), "expires_at": self.makeISO8601(now + 86_400_000)
                            ]
                        ]
                    ])
            }
            if method == "GET" && path == "/v1/groups/\(gidLower)" {
                deltaQueries.append(query["since_epoch"])
                return try JSONEncoder().encode(freshEpoch4)
            }
            if method == "POST" && path == "/v1/groups/\(gidLower)/broadcast/ack" {
                return try JSONSerialization.data(withJSONObject: ["group_id": gidLower, "last_acked_seq": 1])
            }
            if method == "POST" && path == "/v1/groups/\(gidLower)/skdm-request" {
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "requester_id": bob.account.uuidString.lowercased(),
                        "requester_device_id": bob.deviceID.uuidString.lowercased(),
                        "notified": [alice.account.uuidString.lowercased()], "skipped": []
                    ])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        let coord = GroupsV2Coordinator(
            account: bob.account, api: GroupsAPI(transport: transport, device: bob.core.device),
            store: bob.store, membership: bob.membership, core: bob.core,
            onRosterRefreshed: { refreshed = $0 }, nowMsProvider: { now })
        _ = try await coord.syncBroadcasts(for: cachedEpoch2)
        XCTAssertEqual(deltaQueries, ["2"])
        XCTAssertEqual(refreshed?.epoch, 4)
    }

    func testPollSKDMRequestsParsesPlusZeroOffsetHandles404AndResponds() async throws {
        let now: Int64 = 1_765_000_000_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-poll-\(UUID().uuidString)")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            try? FileManager.default.removeItem(at: root)
        }
        let groupID = UUID()
        let gidLower = groupID.uuidString.lowercased()
        let fullEpoch3 = makeV2Snapshot(groupID: groupID, epoch: 3, owner: alice, member: bob, joinedEpoch: 3)
        let compactEpoch3 = GroupSnapshot(
            id: groupID, title: "Team", epoch: 3, state: "active", members: [], invitations: [],
            protocol_version: 2, member_count: 2, max_members: 250, my_role: .owner)
        let createdEpoch1 = GroupSnapshot(
            id: groupID, title: "Team", epoch: 1, state: "active",
            members: [alice.member(role: .owner, joinedEpoch: 1), bob.member(role: .member, joinedEpoch: 1)],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        // Seed Alice with an approved roster at epoch 1 matching epoch 3 members so buildBootstrapPacketZlib upgrades packet epoch to 3!
        let members = makeV2Members(owner: alice, member: bob)
        let initPacket = BootstrapRosterPacket(
            groupID: gidLower, epoch: 1, revision: 1, keyGeneration: 1, maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 1, members: members),
            members: members, titleKeyB64: Data(repeating: 0xAB, count: 32).base64EncodedString())
        try alice.vault.transaction {
            try alice.membership.bootstrapFromPacketInTransaction(
                initPacket, authenticatedSender: alice.account, serverGroup: createdEpoch1)
        }
        try establishPairwise(from: alice, to: bob, now: now)

        // Verify `+00:00` whole-second and fractional microsecond ISO-8601 parsing.
        let sampleJSON = Data(
            """
            {"requests":[
              {"group_id":"\(gidLower)","requester_id":"\(bob.account.uuidString.lowercased())","requester_device_id":"\(bob.deviceID.uuidString.lowercased())","requested_at":"2026-12-20T16:55:00+00:00"},
              {"group_id":"\(gidLower)","requester_id":"\(bob.account.uuidString.lowercased())","requester_device_id":"\(bob.deviceID.uuidString.lowercased())","requested_at":"2026-12-20T16:55:00.123456+00:00"},
              {"group_id":"\(gidLower)","requester_id":"\(alice.account.uuidString.lowercased())","requester_device_id":"\(alice.deviceID.uuidString.lowercased())","requested_at":"2026-12-20T16:55:01+00:00"},
              {"group_id":"\(gidLower)","requester_id":"\(UUID().uuidString.lowercased())","requester_device_id":"\(UUID().uuidString.lowercased())","requested_at":"2026-12-20T16:55:02+00:00"}
            ]}
            """.utf8)
        let decoded = try JSONDecoder().decode(GroupSKDMRequestsListResponse.self, from: sampleJSON)
        XCTAssertEqual(decoded.requests.count, 4)
        XCTAssertNotNil(decoded.requests[0].requestedAtDate)
        XCTAssertNotNil(decoded.requests[1].requestedAtDate)

        var return404 = true
        var sentEnvelopes: [GroupV2SealedSKDMEnvelope] = []
        var refreshed: GroupSnapshot?
        let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, body in
            if method == "GET" && path == "/v1/groups/skdm-requests" {
                if return404 { throw ServiceFailure(status: 404, code: "not_found") }
                return sampleJSON
            }
            if method == "GET" && path == "/v1/groups/\(gidLower)" {
                return try JSONEncoder().encode(fullEpoch3)
            }
            if method == "POST" && path == "/v1/groups/\(gidLower)/skdm" {
                let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                let envs = obj?["envelopes"] as? [[String: Any]] ?? []
                for env in envs {
                    sentEnvelopes.append(
                        GroupV2SealedSKDMEnvelope(
                            id: UUID(uuidString: env["id"] as! String)!,
                            recipient_id: UUID(uuidString: env["recipient_id"] as! String)!,
                            recipient_device_id: UUID(uuidString: env["recipient_device_id"] as! String)!,
                            cipher_type: env["cipher_type"] as! Int,
                            ciphertext: Data(base64Encoded: env["ciphertext"] as! String)!))
                }
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "epoch": obj?["epoch"] as? Int ?? 3,
                        "delivered": [bob.account.uuidString.lowercased()],
                        "skipped_blocked": [], "skipped_stale_device": []
                    ])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        let aliceCoord = GroupsV2Coordinator(
            account: alice.account, api: GroupsAPI(transport: transport, device: alice.core.device),
            store: alice.store, membership: alice.membership, core: alice.core,
            onRosterRefreshed: { refreshed = $0 }, nowMsProvider: { now })

        // 404 tolerance before Backend B1 deploys.
        await aliceCoord.pollSKDMRequests(groups: [compactEpoch3])
        XCTAssertTrue(sentEnvelopes.isEmpty)

        // Active response path: deduplicates Bob, skips self & non-member, expands compact group, sends epoch-3 bootstrap!
        return404 = false
        await aliceCoord.pollSKDMRequests(groups: [compactEpoch3])
        XCTAssertEqual(refreshed?.epoch, 3)
        XCTAssertEqual(sentEnvelopes.count, 1)

        let bobWorker = GroupsV2CryptoWorker(
            account: bob.account, deviceID: bob.deviceID, store: bob.store,
            membership: bob.membership, senderKeys: bob.senderKeys)
        let incoming = GroupIncoming(
            id: sentEnvelopes[0].id, sender_id: alice.account, sender_device_id: alice.deviceID,
            recipient_device_id: bob.deviceID, created_at: makeISO8601(now),
            cipher_type: sentEnvelopes[0].cipher_type, ciphertext: sentEnvelopes[0].ciphertext,
            group_id: groupID, group_epoch: 3, group_message_id: sentEnvelopes[0].id, group_kind: "skdm")
        _ = try bobWorker.receiveIncomingSKDM(incoming, group: fullEpoch3, blockedSnapshot: [], nowMs: now)
        XCTAssertEqual(
            try GroupTitleCrypto.loadRecord(for: groupID, in: bob.vault),
            GroupTitleKeyRecord(epoch: 3, key: Data(repeating: 0xAB, count: 32)))
    }

    func testPollSKDMRequestsCompactExpansionRotatesOnDepartureAndSkipsBlocked() async throws {
        let now: Int64 = 1_765_000_000_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-r1-poll-\(UUID().uuidString)")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        let carol = try GroupsV2HardwareTests.HardwarePeer(label: "carol", root: root)
        let blockedPeer = try GroupsV2HardwareTests.HardwarePeer(label: "blocked", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            carol.cleanup()
            blockedPeer.cleanup()
            try? FileManager.default.removeItem(at: root)
        }
        let groupID = UUID()
        let gidLower = groupID.uuidString.lowercased()
        let initialMembers = [
            GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member),
            GroupsV2Member(userID: carol.account.uuidString.lowercased(), role: .member),
            GroupsV2Member(userID: blockedPeer.account.uuidString.lowercased(), role: .member)
        ].sorted { $0.canonicalUserID < $1.canonicalUserID }
        let initialSnap = GroupSnapshot(
            id: groupID, title: "Room", epoch: 1, state: "active",
            members: [
                alice.member(role: .owner), bob.member(role: .member),
                carol.member(role: .member), blockedPeer.member(role: .member)
            ],
            invitations: [], protocol_version: 2, member_count: 4, max_members: 250)
        let initPkt = BootstrapRosterPacket(
            groupID: gidLower, epoch: 1, revision: 1, keyGeneration: 1, maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 1, members: initialMembers),
            members: initialMembers)
        try alice.vault.transaction {
            try alice.membership.bootstrapFromPacketInTransaction(
                initPkt, authenticatedSender: alice.account, serverGroup: initialSnap)
        }
        _ = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
        try alice.senderKeys.recordSkipBackoff(
            groupID: groupID,
            entries: [(blockedPeer.account, blockedPeer.deviceID, .skippedBlocked)],
            nowMs: now)
        try establishPairwise(from: alice, to: bob, now: now)
        try establishPairwise(from: alice, to: blockedPeer, now: now)

        // Compact summary hides Carol's departure; full snapshot after fetch removes Carol.
        let compactSnap = GroupSnapshot(
            id: groupID, title: "Room", epoch: 2, state: "active", members: [], invitations: [],
            protocol_version: 2, member_count: 3, max_members: 250, my_role: .owner)
        let fullSnapCarolGone = GroupSnapshot(
            id: groupID, title: "Room", epoch: 2, state: "active",
            members: [alice.member(role: .owner), bob.member(role: .member), blockedPeer.member(role: .member)],
            invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
        let pollJSON = Data(
            """
            {"requests":[
              {"group_id":"\(gidLower)","requester_id":"\(blockedPeer.account.uuidString.lowercased())","requester_device_id":"\(blockedPeer.deviceID.uuidString.lowercased())","requested_at":"2026-12-20T16:55:00+00:00"},
              {"group_id":"\(gidLower)","requester_id":"\(bob.account.uuidString.lowercased())","requester_device_id":"\(bob.deviceID.uuidString.lowercased())","requested_at":"2026-12-20T16:55:01+00:00"}
            ]}
            """.utf8)
        var recipientsSent: [UUID] = []
        let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, body in
            if method == "GET" && path == "/v1/groups/skdm-requests" { return pollJSON }
            if method == "GET" && path == "/v1/groups/\(gidLower)" {
                return try JSONEncoder().encode(fullSnapCarolGone)
            }
            if method == "POST" && path == "/v1/groups/\(gidLower)/skdm" {
                let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                for env in obj?["envelopes"] as? [[String: Any]] ?? [] {
                    recipientsSent.append(UUID(uuidString: env["recipient_id"] as! String)!)
                }
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "epoch": 2,
                        "delivered": [bob.account.uuidString.lowercased()],
                        "skipped_blocked": [], "skipped_stale_device": []
                    ])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        let coord = GroupsV2Coordinator(
            account: alice.account, api: GroupsAPI(transport: transport, device: alice.core.device),
            store: alice.store, membership: alice.membership, core: alice.core,
            blockedPeersProvider: { [blockedPeer.account] }, nowMsProvider: { now })
        await coord.pollSKDMRequests(groups: [compactSnap])

        XCTAssertEqual(recipientsSent, [bob.account])
        XCTAssertEqual(try alice.senderKeys.meta(for: groupID)?.key_generation, 2)
        let blockedSkip = try alice.vault.readTransaction {
            try alice.senderKeys.skipStateInTransaction(groupID: groupID, userID: blockedPeer.account)
        }
        XCTAssertEqual(blockedSkip?.reason, .skippedBlocked)
    }

    func testFetchFullSnapshotForSKDMWithCompactOrNilCachedTriggersDepartureRotation() async throws {
        let now: Int64 = 1_765_000_000_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-r1-dep-\(UUID().uuidString)")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        let carol = try GroupsV2HardwareTests.HardwarePeer(label: "carol", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            carol.cleanup()
            try? FileManager.default.removeItem(at: root)
        }
        for useNil in [false, true] {
            let groupID = UUID()
            let gidLower = groupID.uuidString.lowercased()
            let membersABC = [
                GroupsV2Member(userID: alice.account.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bob.account.uuidString.lowercased(), role: .member),
                GroupsV2Member(userID: carol.account.uuidString.lowercased(), role: .member)
            ].sorted { $0.canonicalUserID < $1.canonicalUserID }
            let snapABC = GroupSnapshot(
                id: groupID, title: "Room", epoch: 1, state: "active",
                members: [alice.member(role: .owner), bob.member(role: .member), carol.member(role: .member)],
                invitations: [], protocol_version: 2, member_count: 3, max_members: 250)
            let pkt = BootstrapRosterPacket(
                groupID: gidLower, epoch: 1, revision: 1, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 1, members: membersABC),
                members: membersABC)
            try alice.vault.transaction {
                try alice.membership.bootstrapFromPacketInTransaction(
                    pkt, authenticatedSender: alice.account, serverGroup: snapABC)
            }
            _ = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
            let compactCached = GroupSnapshot(
                id: groupID, title: "Room", epoch: 2, state: "active", members: [], invitations: [],
                protocol_version: 2, member_count: 2, max_members: 250, my_role: .owner)
            let fullCarolGone = makeV2Snapshot(groupID: groupID, epoch: 2, owner: alice, member: bob)
            var refreshed: GroupSnapshot?
            let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, _ in
                if method == "GET" && path == "/v1/groups/\(gidLower)" {
                    return try JSONEncoder().encode(fullCarolGone)
                }
                throw ServiceFailure(status: 404, code: "not_found")
            }
            let coord = GroupsV2Coordinator(
                account: alice.account, api: GroupsAPI(transport: transport, device: alice.core.device),
                store: alice.store, membership: alice.membership, core: alice.core,
                onRosterRefreshed: { refreshed = $0 }, nowMsProvider: { now })
            _ = try await coord.fetchFullSnapshotForSKDM(groupID, cached: useNil ? nil : compactCached)
            XCTAssertEqual(refreshed?.members.count, 2)
            XCTAssertEqual(try alice.senderKeys.meta(for: groupID)?.needs_rotation, true)
        }
    }

    func testUnbootstrappedSyncDoesNotDoublePostSKDMAndExpiredQuarantineIsFiltered() async throws {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-r1-dedup-\(UUID().uuidString)")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        let carol = UUID()
        defer {
            alice.cleanup()
            bob.cleanup()
            try? FileManager.default.removeItem(at: root)
        }
        let groupID = UUID()
        let gidLower = groupID.uuidString.lowercased()
        let snap = makeV2Snapshot(groupID: groupID, epoch: 3, owner: alice, member: bob, joinedEpoch: 3)
        try bob.store.save(snap)
        try bob.store.saveActiveIDs([groupID])
        // Quarantine an active message from owner Alice AND an expired message from Carol.
        try bob.senderKeys.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 1, message_id: UUID(), sender_id: alice.account,
                sender_device_id: alice.deviceID, epoch: 3, kind: "message", cipher_type: 7,
                ciphertext: Data(repeating: 0xAA, count: 40), attachment_ids: [], silent: false,
                created_at: makeISO8601(nowMs), expires_at: makeISO8601(nowMs + 86_400_000),
                quarantined_at_ms: nowMs))
        try bob.senderKeys.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 2, message_id: UUID(), sender_id: carol,
                sender_device_id: UUID(), epoch: 3, kind: "message", cipher_type: 7,
                ciphertext: Data(repeating: 0xBB, count: 40), attachment_ids: [], silent: false,
                created_at: makeISO8601(nowMs - 8 * 86_400_000), expires_at: makeISO8601(nowMs - 86_400_000),
                quarantined_at_ms: nowMs - 8 * 86_400_000))
        XCTAssertEqual(try bob.senderKeys.quarantinedSenders(groupID: groupID, nowMs: nowMs), [alice.account])

        var skdmRequestCalls: [[String]] = []
        let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, body in
            if method == "GET" && path == "/v1/groups" {
                let encodedSnap = try JSONSerialization.jsonObject(with: JSONEncoder().encode(snap))
                return try JSONSerialization.data(withJSONObject: ["groups": [encodedSnap], "invitations": []])
            }
            if method == "GET" && path == "/v1/groups/skdm-requests" {
                throw ServiceFailure(status: 404, code: "not_found")
            }
            if method == "GET" && path == "/v1/groups/\(gidLower)/broadcast" {
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "latest_seq": 0, "joined_seq": 0,
                        "last_acked_seq": 0, "has_more": false, "messages": []
                    ])
            }
            if method == "POST" && path == "/v1/groups/\(gidLower)/skdm-request" {
                let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                let senders = obj?["sender_user_ids"] as? [String] ?? []
                skdmRequestCalls.append(senders)
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "requester_id": bob.account.uuidString.lowercased(),
                        "requester_device_id": bob.deviceID.uuidString.lowercased(),
                        "notified": senders, "skipped": []
                    ])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        let session = try GroupsSession(
            account: bob.account, api: GroupsAPI(transport: transport, device: bob.core.device),
            store: bob.store, crypto: GroupsCrypto(vault: bob.vault, core: bob.core, store: bob.store),
            preparePeer: { _ in }, identityReview: { _ in false })
        await session.synchronize()
        XCTAssertEqual(skdmRequestCalls.count, 1)
        XCTAssertEqual(skdmRequestCalls.first, [alice.account.uuidString.lowercased()])

        await session.requestBootstrapAndQuarantineIfNeeded(groupID)
        XCTAssertEqual(skdmRequestCalls.count, 1)

        // Coordinator syncBroadcasts also shares the per-sender 60s throttle window.
        var clockMs = nowMs
        var coordRequests = 0
        let coordTransport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, _ in
            if method == "GET" && path == "/v1/groups/\(gidLower)/broadcast" {
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "latest_seq": 1, "joined_seq": 0,
                        "last_acked_seq": 0, "has_more": false,
                        "messages": [
                            [
                                "seq": 1, "message_id": UUID().uuidString.lowercased(),
                                "sender_id": alice.account.uuidString.lowercased(),
                                "sender_device_id": alice.deviceID.uuidString.lowercased(),
                                "epoch": 3, "kind": "message", "cipher_type": 7,
                                "ciphertext": Data(repeating: 0x01, count: 40).base64EncodedString(),
                                "attachment_ids": [], "silent": false,
                                "created_at": self.makeISO8601(clockMs),
                                "expires_at": self.makeISO8601(clockMs + 86_400_000)
                            ]
                        ]
                    ])
            }
            if method == "POST" && path == "/v1/groups/\(gidLower)/broadcast/ack" {
                return try JSONSerialization.data(withJSONObject: ["group_id": gidLower, "last_acked_seq": 1])
            }
            if method == "POST" && path == "/v1/groups/\(gidLower)/skdm-request" {
                coordRequests += 1
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "requester_id": bob.account.uuidString.lowercased(),
                        "requester_device_id": bob.deviceID.uuidString.lowercased(),
                        "notified": [alice.account.uuidString.lowercased()], "skipped": []
                    ])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        let bobCoord = GroupsV2Coordinator(
            account: bob.account, api: GroupsAPI(transport: coordTransport, device: bob.core.device),
            store: bob.store, membership: bob.membership, core: bob.core, nowMsProvider: { clockMs })
        _ = try await bobCoord.syncBroadcasts(for: snap)
        XCTAssertEqual(coordRequests, 1)
        _ = await bobCoord.reRequestQuarantinedSenders(for: snap)
        XCTAssertEqual(coordRequests, 1)
        clockMs += 60_000
        _ = await bobCoord.reRequestQuarantinedSenders(for: snap)
        XCTAssertEqual(coordRequests, 2)
    }

    func testReceiveIncomingSKDMRefreshingNoDoubleFetchAndThrottlesNoPermissionRetries() async throws {
        let now: Int64 = 1_765_000_000_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-r1-thr-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: root) }

        // A: 503 on pre-refresh must NOT trigger a second api.detail call in the same invocation.
        do {
            let alice = try GroupsV2HardwareTests.HardwarePeer(label: "a-503", root: root)
            let bob = try GroupsV2HardwareTests.HardwarePeer(label: "b-503", root: root)
            defer {
                alice.cleanup()
                bob.cleanup()
            }
            let groupID = UUID()
            let gidLower = groupID.uuidString.lowercased()
            try establishPairwise(from: alice, to: bob, now: now)
            let members = makeV2Members(owner: alice, member: bob)
            let pkt = BootstrapRosterPacket(
                groupID: gidLower, epoch: 5, revision: 2, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 2, members: members),
                members: members)
            let ensured = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
            let sealed = try alice.senderKeys.sealSKDMEnvelopes(
                groupID: groupID, epoch: 5, skdm: ensured.skdm, keyGeneration: 1,
                recipients: [bob.member()], bootstrapPacketZlib: try pkt.encodeZlib(),
                bootstrapTargets: [bob.account])
            var fetches = 0
            let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, _ in
                if method == "GET" && path == "/v1/groups/\(gidLower)" {
                    fetches += 1
                    throw ServiceFailure(status: 503, code: "unavailable")
                }
                throw ServiceFailure(status: 404, code: "not_found")
            }
            let coord = GroupsV2Coordinator(
                account: bob.account, api: GroupsAPI(transport: transport, device: bob.core.device),
                store: bob.store, membership: bob.membership, core: bob.core, nowMsProvider: { now })
            let env = sealed.envelopes[0]
            let incoming = GroupIncoming(
                id: env.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(now),
                cipher_type: env.cipher_type, ciphertext: env.ciphertext,
                group_id: groupID, group_epoch: 5, group_message_id: env.id, group_kind: "skdm")
            do {
                _ = try await coord.receiveIncomingSKDMRefreshing(incoming, group: nil)
                XCTFail("Expected noPermission when snapshot unavailable")
            } catch let error as GroupsFailure {
                XCTAssertEqual(error, .noPermission)
            }
            XCTAssertEqual(fetches, 1)
        }

        // B: Repeated .noPermission retries are throttled for 20s per group.
        do {
            let alice = try GroupsV2HardwareTests.HardwarePeer(label: "a-thr", root: root)
            let bob = try GroupsV2HardwareTests.HardwarePeer(label: "b-thr", root: root)
            defer {
                alice.cleanup()
                bob.cleanup()
            }
            let groupID = UUID()
            let gidLower = groupID.uuidString.lowercased()
            let staleEpoch4 = makeV2Snapshot(groupID: groupID, epoch: 4, owner: alice, member: bob)
            try establishPairwise(from: alice, to: bob, now: now)
            let members = makeV2Members(owner: alice, member: bob)
            let pkt = BootstrapRosterPacket(
                groupID: gidLower, epoch: 5, revision: 2, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 2, members: members),
                members: members)
            let ensured = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: now)
            let sealed = try alice.senderKeys.sealSKDMEnvelopes(
                groupID: groupID, epoch: 4, skdm: ensured.skdm, keyGeneration: 1,
                recipients: [bob.member()], bootstrapPacketZlib: try pkt.encodeZlib(),
                bootstrapTargets: [bob.account])
            var clockMs = now
            var fetches = 0
            let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, _ in
                if method == "GET" && path == "/v1/groups/\(gidLower)" {
                    fetches += 1
                    return try JSONEncoder().encode(staleEpoch4)
                }
                throw ServiceFailure(status: 404, code: "not_found")
            }
            let coord = GroupsV2Coordinator(
                account: bob.account, api: GroupsAPI(transport: transport, device: bob.core.device),
                store: bob.store, membership: bob.membership, core: bob.core, nowMsProvider: { clockMs })
            let env = sealed.envelopes[0]
            let incoming = GroupIncoming(
                id: env.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(now),
                cipher_type: env.cipher_type, ciphertext: env.ciphertext,
                group_id: groupID, group_epoch: 4, group_message_id: env.id, group_kind: "skdm")
            for _ in 0..<2 {
                do {
                    _ = try await coord.receiveIncomingSKDMRefreshing(incoming, group: staleEpoch4)
                    XCTFail("Expected noPermission")
                } catch let error as GroupsFailure {
                    XCTAssertEqual(error, .noPermission)
                }
                clockMs += 19_999
            }
            XCTAssertEqual(fetches, 1)
            clockMs += 1
            do {
                _ = try await coord.receiveIncomingSKDMRefreshing(incoming, group: staleEpoch4)
                XCTFail("Expected noPermission")
            } catch let error as GroupsFailure {
                XCTAssertEqual(error, .noPermission)
            }
            XCTAssertEqual(fetches, 2)
        }
    }

    func testBootstrapRejectsStaleEqualEpochTitleKeyOverwrite() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-r1-eqtk-\(UUID().uuidString)")
        let owner = UUID(), member = UUID(), groupID = UUID()
        defer {
            KeychainStore.delete(account: "messages-" + member.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
        }
        let vault = try MessageVault(account: member, directory: root)
        defer { try? vault.close() }
        let membership = GroupsMembership(vault: vault)
        let newerInviteKey = Data(repeating: 0x77, count: 32)
        let olderAdminKey = Data(repeating: 0x44, count: 32)
        let members = [
            GroupsV2Member(userID: owner.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: member.uuidString.lowercased(), role: .member)
        ].sorted { $0.canonicalUserID < $1.canonicalUserID }
        let hash = GroupsV2RosterHash.compute(groupID: groupID.uuidString.lowercased(), revision: 3, members: members)
        let snapEpoch5 = GroupSnapshot(
            id: groupID, title: "Team", epoch: 5, state: "active",
            members: [
                .init(
                    user_id: owner, display_name: "Owner", username: "owner1", role: .owner, joined_epoch: 1,
                    device_id: UUID()),
                .init(
                    user_id: member, display_name: "Member", username: "mem1", role: .member, joined_epoch: 5,
                    device_id: UUID())
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        try vault.transaction {
            try GroupTitleCrypto.saveKeyInTransaction(newerInviteKey, epoch: 5, for: groupID, in: vault)
        }
        let packet = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 5, revision: 3, keyGeneration: 1, maxMembers: 250,
            rosterHash: hash, members: members, titleKeyB64: olderAdminKey.base64EncodedString())
        let saved = try vault.transaction {
            _ = try membership.bootstrapFromPacketInTransaction(
                packet, authenticatedSender: owner, serverGroup: snapEpoch5)
            return try GroupTitleCrypto.loadRecordInTransaction(for: groupID, in: vault)
        }
        XCTAssertEqual(saved, GroupTitleKeyRecord(epoch: 5, key: newerInviteKey))
    }

    func testDeparturePathsClearBootstrapStateAndConflictBlocksQuarantineRequest() async throws {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-r1-clr-\(UUID().uuidString)")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            try? FileManager.default.removeItem(at: root)
        }
        for mode in ["leaveV2", "recoverLeave", "refreshDeparted"] {
            let groupID = UUID()
            let gidLower = groupID.uuidString.lowercased()
            let snap = makeV2Snapshot(groupID: groupID, epoch: 3, owner: alice, member: bob, joinedEpoch: 3)
            try bob.store.save(snap)
            try bob.store.saveActiveIDs([groupID])
            if mode == "leaveV2" {
                let members = makeV2Members(owner: alice, member: bob)
                let pkt = BootstrapRosterPacket(
                    groupID: gidLower, epoch: 3, revision: 3, keyGeneration: 1, maxMembers: 250,
                    rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 3, members: members),
                    members: members)
                try bob.vault.transaction {
                    try bob.membership.bootstrapFromPacketInTransaction(
                        pkt, authenticatedSender: alice.account, serverGroup: snap)
                }
            }
            var requestCount = 0
            let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, body in
                if method == "GET" && path == "/v1/groups" {
                    return try JSONSerialization.data(withJSONObject: ["groups": [], "invitations": []])
                }
                if method == "GET" && path == "/v1/groups/\(gidLower)" { return try JSONEncoder().encode(snap) }
                if method == "POST" && path == "/v1/groups/\(gidLower)/keys/claim" {
                    return try JSONSerialization.data(
                        withJSONObject: ["group_id": gidLower, "bundles": [], "skipped": []])
                }
                if method == "POST" && path == "/v1/groups/\(gidLower)/broadcast" {
                    let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                    return try JSONSerialization.data(
                        withJSONObject: [
                            "group_id": gidLower, "seq": 1,
                            "message_id": obj?["message_id"] as? String ?? UUID().uuidString.lowercased(),
                            "epoch": obj?["expected_epoch"] as? Int ?? 3,
                            "kind": obj?["kind"] as? String ?? "control",
                            "created_at": self.makeISO8601(nowMs),
                            "expires_at": self.makeISO8601(nowMs + 86_400_000),
                            "admitted": true
                        ])
                }
                if method == "POST" && path == "/v1/groups/\(gidLower)/leave" {
                    return try JSONSerialization.data(withJSONObject: ["left": true])
                }
                if method == "POST" && path == "/v1/groups/\(gidLower)/recover-leave" {
                    return try JSONSerialization.data(withJSONObject: ["left": true])
                }
                if method == "POST" && path == "/v1/groups/\(gidLower)/skdm-request" {
                    requestCount += 1
                    let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                    let senders = obj?["sender_user_ids"] as? [String] ?? []
                    return try JSONSerialization.data(
                        withJSONObject: [
                            "group_id": gidLower, "requester_id": bob.account.uuidString.lowercased(),
                            "requester_device_id": bob.deviceID.uuidString.lowercased(),
                            "notified": senders, "skipped": []
                        ])
                }
                throw ServiceFailure(status: 404, code: "not_found")
            }
            let session = try GroupsSession(
                account: bob.account, api: GroupsAPI(transport: transport, device: bob.core.device),
                store: bob.store, crypto: GroupsCrypto(vault: bob.vault, core: bob.core, store: bob.store),
                preparePeer: { _ in }, identityReview: { _ in false })
            if mode == "leaveV2" {
                try bob.vault.transaction { try bob.vault.remove("group-approved", gidLower) }
            }
            let sent1 = await session.v2.requestBootstrapIfNeeded(for: snap)
            XCTAssertTrue(sent1, mode)
            XCTAssertTrue(session.v2.isBootstrapPending(groupID: groupID), mode)
            if mode == "leaveV2" {
                let members = makeV2Members(owner: alice, member: bob)
                let pkt = BootstrapRosterPacket(
                    groupID: gidLower, epoch: 3, revision: 3, keyGeneration: 1, maxMembers: 250,
                    rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 3, members: members),
                    members: members)
                try bob.vault.transaction {
                    try bob.membership.bootstrapFromPacketInTransaction(
                        pkt, authenticatedSender: alice.account, serverGroup: snap)
                }
                let left = await session.leave(snap)
                XCTAssertTrue(left, mode)
            } else if mode == "recoverLeave" {
                let recovered = await session.recoverLeave(snap)
                XCTAssertTrue(recovered, mode)
            } else {
                await session.refresh()
            }
            XCTAssertFalse(session.v2.isBootstrapPending(groupID: groupID), mode)
            let sent2 = await session.v2.requestBootstrapIfNeeded(for: snap)
            XCTAssertTrue(sent2, "Throttle state must be cleared after \(mode)")
            XCTAssertEqual(requestCount, 2, mode)
            // Verify conflict guard on reRequestQuarantinedSenders even with force: true.
            try bob.senderKeys.quarantineBroadcast(
                GroupV2QuarantinedBroadcast(
                    group_id: groupID, seq: 1, message_id: UUID(), sender_id: alice.account,
                    sender_device_id: alice.deviceID, epoch: 3, kind: "message", cipher_type: 7,
                    ciphertext: Data(repeating: 0xAA, count: 40), attachment_ids: [], silent: false,
                    created_at: makeISO8601(nowMs), expires_at: makeISO8601(nowMs + 86_400_000),
                    quarantined_at_ms: nowMs))
            try bob.vault.transaction {
                try bob.vault.put("group-membership-conflict", gidLower, Data("{}".utf8))
            }
            let blockedByConflict = await session.v2.reRequestQuarantinedSenders(for: snap, force: true)
            XCTAssertFalse(blockedByConflict, mode)
            XCTAssertEqual(requestCount, 2, mode)
        }
    }

    func testIncomingSKDMThrottleClearOnlyOnBootstrapKeyAdvanceOrRecovery() async throws {
        let now: Int64 = 1_765_000_000_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i1-r3-thr-\(UUID().uuidString)")
        let alice = try GroupsV2HardwareTests.HardwarePeer(label: "alice", root: root)
        let bob = try GroupsV2HardwareTests.HardwarePeer(label: "bob", root: root)
        defer {
            alice.cleanup()
            bob.cleanup()
            try? FileManager.default.removeItem(at: root)
        }
        let groupID = UUID()
        let gidLower = groupID.uuidString.lowercased()
        let snap = makeV2Snapshot(groupID: groupID, epoch: 2, owner: alice, member: bob, joinedEpoch: 2)
        try establishPairwise(from: alice, to: bob, now: now)

        var clockMs = now
        var skdmRequestCount = 0
        let transport = GroupsV2HardwareTests.LocalV2RelayTransport { method, path, _, body in
            if method == "POST" && path == "/v1/groups/\(gidLower)/skdm-request" {
                skdmRequestCount += 1
                let obj = try JSONSerialization.jsonObject(with: body ?? Data()) as? [String: Any]
                let senders = obj?["sender_user_ids"] as? [String] ?? []
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "requester_id": bob.account.uuidString.lowercased(),
                        "requester_device_id": bob.deviceID.uuidString.lowercased(),
                        "notified": senders, "skipped": []
                    ])
            }
            if method == "GET" && path == "/v1/groups/\(gidLower)/broadcast" {
                return try JSONSerialization.data(
                    withJSONObject: [
                        "group_id": gidLower, "latest_seq": 0, "joined_seq": 0,
                        "last_acked_seq": 0, "has_more": false, "messages": []
                    ])
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }
        let bobCoord = GroupsV2Coordinator(
            account: bob.account, api: GroupsAPI(transport: transport, device: bob.core.device),
            store: bob.store, membership: bob.membership, core: bob.core, nowMsProvider: { clockMs })

        // (a) Unbootstrapped SKDM without bootstrap packet must NOT clear pending or throttle state.
        let initialBootstrapSent = await bobCoord.requestBootstrapIfNeeded(for: snap)
        XCTAssertTrue(initialBootstrapSent)
        XCTAssertTrue(bobCoord.isBootstrapPending(groupID: groupID))
        XCTAssertEqual(skdmRequestCount, 1)
        let aliceGen1 = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: clockMs)
        let sealedNoBootstrap = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 2, skdm: aliceGen1.skdm, keyGeneration: 1,
            recipients: [bob.member()], bootstrapPacketZlib: nil, bootstrapTargets: [])
        let envNoBootstrap = sealedNoBootstrap.envelopes[0]
        _ = try bobCoord.receiveIncomingSKDM(
            GroupIncoming(
                id: envNoBootstrap.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(clockMs),
                cipher_type: envNoBootstrap.cipher_type, ciphertext: envNoBootstrap.ciphertext,
                group_id: groupID, group_epoch: 2, group_message_id: envNoBootstrap.id, group_kind: "skdm"),
            group: snap)
        XCTAssertTrue(bobCoord.isBootstrapPending(groupID: groupID))
        let retryBootstrapThrottled = await bobCoord.requestBootstrapIfNeeded(for: snap)
        XCTAssertFalse(retryBootstrapThrottled)
        try bob.senderKeys.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 1, message_id: UUID(), sender_id: alice.account,
                sender_device_id: alice.deviceID, epoch: 2, kind: "message", cipher_type: 7,
                ciphertext: Data(repeating: 0xAA, count: 40), attachment_ids: [], silent: false,
                created_at: makeISO8601(clockMs), expires_at: makeISO8601(clockMs + 86_400_000),
                quarantined_at_ms: clockMs))
        let unbootstrappedQuarantineThrottled = await bobCoord.reRequestQuarantinedSenders(for: snap)
        XCTAssertFalse(unbootstrappedQuarantineThrottled)
        XCTAssertEqual(skdmRequestCount, 1)

        // Bootstrap Bob and re-seed Alice's sender throttle (e.g. a subsequent quarantine request).
        let members = makeV2Members(owner: alice, member: bob)
        let bootPkt = BootstrapRosterPacket(
            groupID: gidLower, epoch: 2, revision: 2, keyGeneration: 1, maxMembers: 250,
            rosterHash: GroupsV2RosterHash.compute(groupID: gidLower, revision: 2, members: members),
            members: members)
        try bob.vault.transaction {
            _ = try bob.membership.bootstrapFromPacketInTransaction(
                bootPkt, authenticatedSender: alice.account, serverGroup: snap)
        }
        clockMs += 60_000
        try bob.senderKeys.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 2, message_id: UUID(), sender_id: alice.account,
                sender_device_id: alice.deviceID, epoch: 2, kind: "message", cipher_type: 7,
                ciphertext: Data(repeating: 0xBB, count: 40), attachment_ids: [], silent: false,
                created_at: makeISO8601(clockMs), expires_at: makeISO8601(clockMs + 86_400_000),
                quarantined_at_ms: clockMs))
        let seededQuarantineSent = await bobCoord.reRequestQuarantinedSenders(for: snap)
        XCTAssertTrue(seededQuarantineSent)
        XCTAssertEqual(skdmRequestCount, 2)

        // (b) Same-keyGeneration SKDM with new env.id and zero recovered messages must NOT clear throttle.
        let sealedSameGen = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 2, skdm: aliceGen1.skdm, keyGeneration: 1,
            recipients: [bob.member()], bootstrapPacketZlib: nil, bootstrapTargets: [])
        let envSameGen = sealedSameGen.envelopes[0]
        let sameGenRecovered = try bobCoord.receiveIncomingSKDM(
            GroupIncoming(
                id: envSameGen.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(clockMs + 10),
                cipher_type: envSameGen.cipher_type, ciphertext: envSameGen.ciphertext,
                group_id: groupID, group_epoch: 2, group_message_id: envSameGen.id, group_kind: "skdm"),
            group: snap)
        XCTAssertTrue(sameGenRecovered.isEmpty)
        try bob.senderKeys.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 3, message_id: UUID(), sender_id: alice.account,
                sender_device_id: alice.deviceID, epoch: 2, kind: "message", cipher_type: 7,
                ciphertext: Data(repeating: 0xCC, count: 40), attachment_ids: [], silent: false,
                created_at: makeISO8601(clockMs + 10), expires_at: makeISO8601(clockMs + 86_400_000),
                quarantined_at_ms: clockMs + 10))
        XCTAssertEqual(try bob.senderKeys.quarantinedSenders(groupID: groupID, nowMs: clockMs + 10), [alice.account])
        let sameGenThrottled = await bobCoord.reRequestQuarantinedSenders(for: snap)
        XCTAssertFalse(sameGenThrottled)
        XCTAssertEqual(skdmRequestCount, 2)

        // (c) Strictly higher keyGeneration (2 > 1) MUST clear throttle so follow-up self-heal fires immediately.
        try alice.senderKeys.markRotationNeeded(groupID: groupID)
        let aliceGen2 = try alice.senderKeys.ensureLocalDistributionMessage(groupID: groupID, nowMs: clockMs + 20)
        XCTAssertEqual(aliceGen2.meta.key_generation, 2)
        let sealedGen2 = try alice.senderKeys.sealSKDMEnvelopes(
            groupID: groupID, epoch: 2, skdm: aliceGen2.skdm, keyGeneration: 2,
            recipients: [bob.member()], bootstrapPacketZlib: nil, bootstrapTargets: [])
        let envGen2 = sealedGen2.envelopes[0]
        _ = try bobCoord.receiveIncomingSKDM(
            GroupIncoming(
                id: envGen2.id, sender_id: alice.account, sender_device_id: alice.deviceID,
                recipient_device_id: bob.deviceID, created_at: makeISO8601(clockMs + 20),
                cipher_type: envGen2.cipher_type, ciphertext: envGen2.ciphertext,
                group_id: groupID, group_epoch: 2, group_message_id: envGen2.id, group_kind: "skdm"),
            group: snap)
        try bob.senderKeys.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 4, message_id: UUID(), sender_id: alice.account,
                sender_device_id: alice.deviceID, epoch: 2, kind: "message", cipher_type: 7,
                ciphertext: Data(repeating: 0xDD, count: 40), attachment_ids: [], silent: false,
                created_at: makeISO8601(clockMs + 20), expires_at: makeISO8601(clockMs + 86_400_000),
                quarantined_at_ms: clockMs + 20))
        XCTAssertEqual(try bob.senderKeys.quarantinedSenders(groupID: groupID, nowMs: clockMs + 20), [alice.account])
        let afterGen2Sent = await bobCoord.reRequestQuarantinedSenders(for: snap)
        XCTAssertTrue(afterGen2Sent)
        XCTAssertEqual(skdmRequestCount, 3)
    }
}
