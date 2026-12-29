import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class PeerLearningStoreTests: XCTestCase {
    private struct UnusedTransport: ChatTransport {
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?,
            query: [String: String], as type: T.Type
        ) async throws -> T {
            throw ServiceFailure(status: 0, code: "unused")
        }
    }

    private func makePair() throws -> (
        alice: UUID, bob: UUID, root: URL,
        aliceVault: MessageVault, bobVault: MessageVault,
        aliceCore: MessagingCore, bobCore: MessagingCore
    ) {
        let alice = UUID(), bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("plc-\(UUID())")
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
        return (alice, bob, root, aliceVault, bobVault, aliceCore, bobCore)
    }

    private func cleanupPair(alice: UUID, bob: UUID, root: URL, vaults: [MessageVault]) {
        for vault in vaults { try? vault.close() }
        try? FileManager.default.removeItem(at: root)
        for id in [alice, bob] {
            KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
        }
    }

    func testDirectE2EERoundTripReceiptsMonotonicRevisionAndPerChatScoping() throws {
        let env = try makePair()
        defer { cleanupPair(alice: env.alice, bob: env.bob, root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        try PeerLearningStore.syncLocalDefaults(in: env.aliceVault, known: "en", practice: "es", mode: .deep)
        try MessageRequests.accept(env.bobVault, peer: env.alice)

        // 1. First send attaches learning_context and updates Bob's stored peer context on receive.
        let m1ID = UUID()
        let m1 = try env.aliceCore.queue(id: m1ID, peer: env.bob, text: "Hola", createdAt: now, now: now)
        _ = try env.bobCore.receive(m1, now: now)
        let received1 = try XCTUnwrap(
            PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
        XCTAssertEqual(received1.practice, "es")
        XCTAssertEqual(received1.known, "en")
        XCTAssertEqual(received1.mode, .deep)

        // Confirm m1 accepted -> receipt saved, m2 omits redundant learning_context.
        try env.aliceCore.journal.applyStatus(m1ID, state: "accepted")
        let m2ID = UUID()
        let m2 = try env.aliceCore.queue(
            id: m2ID, peer: env.bob, text: "Segunda", createdAt: now + 1000, now: now + 1000)
        let m2Stored = try XCTUnwrap(env.aliceCore.journal.outgoing(m2ID))
        XCTAssertNil(m2Stored.includedLearningContextRevision)
        _ = try env.bobCore.receive(m2, now: now + 1000)

        // 2. Per-chat language override for Bob only affects Bob, never Carol.
        let carol = UUID()
        try ConversationLanguageStore(vault: env.aliceVault).set(.direct(env.bob), target: "fr")
        let m3ID = UUID()
        let m3 = try env.aliceCore.queue(
            id: m3ID, peer: env.bob, text: "Bonjour", createdAt: now + 2000, now: now + 2000)
        _ = try env.bobCore.receive(m3, now: now + 2000)
        let received3 = try XCTUnwrap(
            PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
        XCTAssertEqual(received3.practice, "fr")
        XCTAssertGreaterThan(received3.revision, received1.revision)
        try env.aliceCore.journal.applyStatus(m3ID, state: "accepted")

        // Carol's conversation remains at account default ("es"), unaffected by Bob's override.
        try env.aliceVault.transaction {
            try MessageRequests.markAcceptedInTransaction(env.aliceVault, peer: carol)
            try env.aliceVault.put(
                "peer-device", carol.uuidString.lowercased(), Data(UUID().uuidString.lowercased().utf8))
            let carolLC = try PeerLearningStore.outboundContextIfNeededInTransaction(
                env.aliceVault, ref: .direct(carol), peer: carol, now: now + 2500)
            XCTAssertEqual(carolLC?.practice, "es")
        }

        // 3. Stale out-of-order lower revision does not overwrite newer revision.
        try env.bobVault.transaction {
            let stale = try PeerLearningContext(
                revision: received1.revision, practice: "ja", known: "en", mode: .shallow)
            try PeerLearningStore.receiveInTransaction(
                env.bobVault, ref: .direct(env.alice), peer: env.alice, context: stale)
        }
        let afterStale = try XCTUnwrap(
            PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
        XCTAssertEqual(afterStale.practice, "fr")
        XCTAssertEqual(afterStale.revision, received3.revision)

        // 4. Opt-out queues null-clearing tombstone and clears peer's active header cleanly.
        try PeerLearningStore.setChatSharing(in: env.aliceVault, ref: .direct(env.bob), enabled: false, now: now + 3000)
        let m4ID = UUID()
        let m4 = try env.aliceCore.queue(id: m4ID, peer: env.bob, text: "Quiet", createdAt: now + 3000, now: now + 3000)
        _ = try env.bobCore.receive(m4, now: now + 3000)
        let tombstone = try XCTUnwrap(
            PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
        XCTAssertNil(tombstone.practice)
        XCTAssertNil(tombstone.known)
        XCTAssertNil(tombstone.mode)
        XCTAssertGreaterThan(tombstone.revision, received3.revision)
        XCTAssertNil(PeerLearningStore.activePeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
    }

    func testHardTrustGateSuppressesRequestsBlockedAndIdentityChangedAndDeleteWipesDirectOnly() throws {
        let env = try makePair()
        defer { cleanupPair(alice: env.alice, bob: env.bob, root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        try PeerLearningStore.syncLocalDefaults(in: env.aliceVault, known: "en", practice: "es", mode: .deep)

        // Bob has NOT accepted Alice (Alice is a Message Request on Bob's device).
        let strangerMsg = try env.aliceCore.queue(id: UUID(), peer: env.bob, text: "Hi Bob", createdAt: now, now: now)
        _ = try env.bobCore.receive(strangerMsg, now: now)
        XCTAssertTrue(try MessageRequests.isMessageRequest(env.bobVault, peer: env.alice))

        let bobSession = ChatSession(
            qualificationAPI: UnusedTransport(), userID: "bob-qa-\(UUID())", ready: true,
            profile: ChatProfile(id: env.bob, username: "bob", display_name: "Bob"),
            vault: env.bobVault)
        try bobSession.reload()
        // Hard trust gate rejects pre-trust inbound storage and suppresses peerLearningContext.
        XCTAssertNil(
            try PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
        XCTAssertNil(bobSession.peerLearningContext(direct: env.alice))

        // Outbound trust gate suppresses attaching context to untrusted, blocked, or identity-changed peers.
        let untrustedPeer = UUID()
        try env.aliceVault.transaction {
            try env.aliceVault.put(
                "peer-device", untrustedPeer.uuidString.lowercased(), Data(UUID().uuidString.lowercased().utf8))
            XCTAssertNil(
                try PeerLearningStore.outboundContextIfNeededInTransaction(
                    env.aliceVault, ref: .direct(untrustedPeer), peer: untrustedPeer, now: now))

            try MessageRequests.markAcceptedInTransaction(env.aliceVault, peer: untrustedPeer)
            try env.aliceVault.put("identity-change", untrustedPeer.uuidString.lowercased(), Data([1]))
            XCTAssertNil(
                try PeerLearningStore.outboundContextIfNeededInTransaction(
                    env.aliceVault, ref: .direct(untrustedPeer), peer: untrustedPeer, now: now))
        }

        // Accept Alice -> subsequent trusted message populates context; also seed a shared group context for Alice.
        try bobSession.acceptMessageRequest(env.alice)
        XCTAssertNil(bobSession.peerLearningContext(direct: env.alice))
        let trustedMsg = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Thanks for accepting!", createdAt: now + 25, now: now + 25)
        _ = try env.bobCore.receive(trustedMsg, now: now + 25)
        try bobSession.reload()
        XCTAssertEqual(bobSession.peerLearningContext(direct: env.alice)?.practice, "es")
        let groupID = UUID()
        try env.bobVault.transaction {
            let groupCtx = try PeerLearningContext(revision: now + 50, practice: "ja", known: "en", mode: .shallow)
            try PeerLearningStore.receiveInTransaction(
                env.bobVault, ref: .group(groupID), peer: env.alice, context: groupCtx)
        }

        // Delete direct conversation -> wipes direct context, preserves group context.
        try MessageRequests.deleteConversation(env.bobVault, peer: env.alice, removeContact: false)
        XCTAssertNil(
            try PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
        XCTAssertEqual(
            try PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .group(groupID), peer: env.alice)?.practice,
            "ja")

        // Block Alice -> wipes group context too!
        try env.bobCore.journal.setBlocked(true, peer: env.alice)
        XCTAssertNil(
            try PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .group(groupID), peer: env.alice))
        try bobSession.close()
    }

    func testGroupCryptoFanoutReceiptsAndReceive() throws {
        let alice = UUID(), bob = UUID(), carol = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("grp-plc-\(UUID())")
        let vaults = try [alice, bob, carol].enumerated().map { idx, id in
            try MessageVault(account: id, directory: root.appendingPathComponent("\(idx)"))
        }
        defer {
            for v in vaults { try? v.close() }
            try? FileManager.default.removeItem(at: root)
            for id in [alice, bob, carol] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let cores = try vaults.map { try MessagingCore(vault: $0) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let accounts = [alice, bob, carol]
        for peerIdx in 1..<3 {
            let pub = try cores[peerIdx].keys.publication(now: now, count: 1), req = UUID()
            _ = try cores[0].keys.establish(
                peer: accounts[peerIdx], requestID: req,
                response: ClaimedKeys(
                    request_id: req, user_id: accounts[peerIdx], device_id: cores[peerIdx].device.id,
                    signal_device_id: 1, registration_id: pub.registration_id, identity_key: pub.identity_key,
                    signed: pub.signed, one_time: try XCTUnwrap(pub.one_time.first)))
            let hello = try cores[0].queue(id: UUID(), peer: accounts[peerIdx], text: "hi", createdAt: now, now: now)
            _ = try cores[peerIdx].receive(hello, now: now)
            let reply = try cores[peerIdx].queue(id: UUID(), peer: alice, text: "hey", createdAt: now, now: now)
            _ = try cores[0].receive(reply, now: now)
        }
        let groupID = UUID()
        let members = accounts.enumerated().map { idx, id in
            GroupMember(
                user_id: id, display_name: "P\(idx)", username: "p\(idx)", role: idx == 0 ? .owner : .member,
                joined_epoch: 1, device_id: cores[idx].device.id, chat_features_version: 1)
        }
        let roster = GroupSnapshot(
            id: groupID, title: "Study", epoch: 1, state: "active", members: members, invitations: [])
        for idx in 0..<3 {
            // Seed approved roster directly so fanout preparation and receipt can run cleanly in isolation.
            let approved = GroupApprovedRoster(
                group_id: groupID, revision: 1,
                members: accounts.enumerated().map { i, id in
                    GroupApprovedPerson(user_id: id, role: i == 0 ? .owner : .member)
                })
            try vaults[idx].transaction {
                try vaults[idx].put("group-approved", groupID.uuidString.lowercased(), JSONEncoder().encode(approved))
            }
        }

        try PeerLearningStore.syncLocalDefaults(in: vaults[0], known: "en", practice: "es", mode: .shallow)
        let aliceCrypto = GroupsCrypto(vault: vaults[0], core: cores[0], store: GroupsStore(vault: vaults[0]))
        let bobCrypto = GroupsCrypto(vault: vaults[1], core: cores[1], store: GroupsStore(vault: vaults[1]))

        let msg1 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: alice,
            text: "Hola grupo", createdAt: now, delivery: .queued)
        let fanout1 = try aliceCrypto.prepare(msg1, roster: roster, now: now)

        let body1 = try XCTUnwrap(JSONSerialization.jsonObject(with: fanout1.body) as? [String: Any])
        let env1 = try XCTUnwrap(body1["envelopes"] as? [[String: Any]])
        let bobEnv = try XCTUnwrap(env1.first { ($0["recipient_id"] as? String) == bob.uuidString.lowercased() })
        var wire = bobEnv
        wire["sender_id"] = alice.uuidString.lowercased()
        wire["sender_device_id"] = cores[0].device.id.uuidString.lowercased()
        wire["created_at"] = body1["created_at"]
        wire["group_id"] = groupID.uuidString.lowercased()
        wire["group_epoch"] = 1
        wire["group_message_id"] = msg1.id.uuidString.lowercased()
        wire["group_kind"] = "message"
        let incoming1 = try JSONDecoder().decode(GroupIncoming.self, from: JSONSerialization.data(withJSONObject: wire))
        _ = try bobCrypto.receive(incoming1, now: now)

        let bobStored = try XCTUnwrap(
            PeerLearningStore.storedPeerContext(in: vaults[1], ref: .group(groupID), peer: alice))
        XCTAssertEqual(bobStored.practice, "es")
        XCTAssertEqual(bobStored.mode, .shallow)
        // Direct context for Alice on Bob's vault remains unaffected.
        XCTAssertNil(try PeerLearningStore.storedPeerContext(in: vaults[1], ref: .direct(alice), peer: alice))

        // Admitting fanout1 confirms both Bob and Carol's sent receipts.
        let deliveries = env1.map { ["id": $0["id"]!, "state": "accepted", "expires_at": "2026-12-30T00:00:00Z"] }
        let acceptance = try JSONDecoder().decode(
            GroupFanout.Acceptance.self,
            from: JSONSerialization.data(withJSONObject: [
                "id": msg1.id.uuidString.lowercased(), "group_id": groupID.uuidString.lowercased(),
                "epoch": 1, "admitted": true, "deliveries": deliveries
            ]))
        try aliceCrypto.accepted(acceptance, fanout: fanout1)

        // Second message omits learning_context for Bob (confirmed), while a newly added device wouldn't be confirmed.
        try vaults[0].transaction {
            XCTAssertNil(
                try PeerLearningStore.outboundContextIfNeededInTransaction(
                    vaults[0], ref: .group(groupID), peer: bob, peerDevice: cores[1].device.id, now: now + 100))
            XCTAssertNotNil(
                try PeerLearningStore.outboundContextIfNeededInTransaction(
                    vaults[0], ref: .group(groupID), peer: bob, peerDevice: UUID(), now: now + 100))
        }
    }

    func testGentleRecastsOptInDefaultsOffPiggybacksOnToggleAndWipesOnDelete() throws {
        let env = try makePair()
        defer { cleanupPair(alice: env.alice, bob: env.bob, root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let ref = ConversationRef.direct(env.bob)
        try PeerLearningStore.syncLocalDefaults(in: env.aliceVault, known: "en", practice: "es", mode: .deep)
        try MessageRequests.accept(env.aliceVault, peer: env.bob)
        try MessageRequests.accept(env.bobVault, peer: env.alice)

        // Default OFF: wire payload omits allow_gentle_recasts.
        XCTAssertFalse(PeerLearningStore.isGentleRecastsAllowed(in: env.aliceVault, ref: ref))
        let msg1 = try env.aliceCore.queue(id: UUID(), peer: env.bob, text: "Hola", createdAt: now, now: now)
        _ = try env.bobCore.receive(msg1, now: now)
        let bobBefore = try XCTUnwrap(
            PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
        XCTAssertEqual(bobBefore.practice, "es")
        XCTAssertFalse(bobBefore.allowGentleRecasts)

        // Explicit opt-in bumps fingerprint and piggybacks allow_gentle_recasts: true over E2EE.
        try PeerLearningStore.setGentleRecastsAllowed(in: env.aliceVault, ref: ref, enabled: true, now: now + 50)
        XCTAssertTrue(PeerLearningStore.isGentleRecastsAllowed(in: env.aliceVault, ref: ref))
        let msg2 = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Yo quiero café", createdAt: now + 60, now: now + 60)
        _ = try env.bobCore.receive(msg2, now: now + 60)
        let bobAfter = try XCTUnwrap(
            PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
        XCTAssertTrue(bobAfter.allowGentleRecasts)

        // Pausing chat sharing forces a cleared tombstone with allowGentleRecasts == false.
        try PeerLearningStore.setChatSharing(in: env.aliceVault, ref: ref, enabled: false, now: now + 100)
        let msg3 = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Pausado", createdAt: now + 110, now: now + 110)
        _ = try env.bobCore.receive(msg3, now: now + 110)
        let bobCleared = try XCTUnwrap(
            PeerLearningStore.storedPeerContext(in: env.bobVault, ref: .direct(env.alice), peer: env.alice))
        XCTAssertFalse(bobCleared.isShared)
        XCTAssertFalse(bobCleared.allowGentleRecasts)

        // Deleting conversation wipes local opt-in state back to default OFF.
        try env.aliceVault.transaction {
            try PeerLearningStore.wipeDirectInTransaction(env.aliceVault, peer: env.bob)
        }
        XCTAssertFalse(PeerLearningStore.isGentleRecastsAllowed(in: env.aliceVault, ref: ref))
    }
}
