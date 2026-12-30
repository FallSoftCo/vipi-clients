import Foundation
import LibSignalClient
import XCTest
import VipiCore
@testable import Vipi

final class SealedSenderTests: XCTestCase {
    private func makeCertificate(
        senderUUID: UUID, identityPub: PublicKey, trustRootPriv: PrivateKey, expiresMs: UInt64
    ) throws -> Data {
        let serverPriv = PrivateKey.generate()
        let serverCert = try ServerCertificate(keyId: 1, publicKey: serverPriv.publicKey, trustRoot: trustRootPriv)
        let senderAddr = try SealedSenderAddress(e164: nil, uuidString: senderUUID.uuidString.lowercased(), deviceId: 1)
        let senderCert = try SenderCertificate(
            sender: senderAddr, publicKey: identityPub, expiration: expiresMs,
            signerCertificate: serverCert, signerKey: serverPriv)
        return senderCert.serialize()
    }

    func testSealedSenderEndToEndDeliveryReadReceiptsAndNotificationPreview() throws {
        let alice = UUID(), bob = UUID(), now = Int64(Date().timeIntervalSince1970 * 1000)
        let expiresMs = UInt64(now) + 86_400_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            try? FileManager.default.removeItem(at: root)
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]

        let aliceVault = try MessageVault(account: alice, directory: root)
        let bobVault = try MessageVault(account: bob, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)

        let bobConsent = NotificationConsent(now: Date(timeIntervalSinceNow: -2))
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(bobConsent))
            try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
        }
        let bobGrant = NotificationGrant(
            account: bob, epoch: bobConsent.epoch,
            key: try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased())))
        let nseVault = try MessageVault(account: bob, directory: root, previewKey: bobGrant.key)

        // Publish & establish sessions
        let bobPub = try bobCore.keys.publication(now: now)
        let bobReq = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: bobReq,
            response: ClaimedKeys(
                request_id: bobReq, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))

        let alicePub = try aliceCore.keys.publication(now: now)
        let aliceIdentity = try PublicKey(alicePub.identity_key)
        let bobIdentity = try PublicKey(bobPub.identity_key)

        let aliceCert = try makeCertificate(
            senderUUID: alice, identityPub: aliceIdentity, trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        let bobCert = try makeCertificate(
            senderUUID: bob, identityPub: bobIdentity, trustRootPriv: trustRootPriv, expiresMs: expiresMs)

        try aliceCore.keys.saveSenderCertificate(aliceCert, expiresMs: expiresMs)
        try bobCore.keys.saveSenderCertificate(bobCert, expiresMs: expiresMs)

        let msgID = UUID()
        let outgoing = try aliceCore.queue(
            id: msgID, peer: bob, text: "Hello via sealed sender", createdAt: now, now: now,
            senderName: "Alice Display")
        XCTAssertEqual(outgoing.envelope.type, 4)

        let date = ISO8601DateFormatter()
        date.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let wire = RoutedMessage.Received(
            id: msgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: date.string(from: Date(timeIntervalSince1970: Double(now) / 1000)),
            cipher_type: 4, ciphertext: outgoing.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)

        // Test NotificationExtension preview with nil peer & nil display_name
        let nseEnvelope = NotificationEnvelope(
            id: msgID, peer: nil, display_name: nil, accepted_at: Double(now) / 1000, messages: [wire])
        let preview = try nseEnvelope.previewWithPeer(
            grant: bobGrant, vault: nseVault, device: bobCore.device, trustRoots: trustRoots
        ) { bobGrant }
        XCTAssertEqual(preview.sender, "Alice Display")
        XCTAssertEqual(preview.body, "Hello via sealed sender")
        XCTAssertEqual(preview.peer, alice)

        // Wrong trust root must reject an unseen sealed message without writing it or advancing the ratchet.
        let unseenMsgID = UUID()
        let unseenOutgoing = try aliceCore.queue(
            id: unseenMsgID, peer: bob, text: "Unseen sealed message", createdAt: now, now: now,
            senderName: "Alice Display")
        let unseenWire = RoutedMessage.Received(
            id: unseenMsgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
            created_at: date.string(from: Date(timeIntervalSince1970: Double(now) / 1000)),
            cipher_type: 4, ciphertext: unseenOutgoing.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let wrongBobCore = try MessagingCore(vault: bobVault, trustRoots: [PrivateKey.generate().publicKey])
        XCTAssertThrowsError(try wrongBobCore.receiveIncoming(unseenWire, account: bob, now: now))
        XCTAssertNil(try bobVault.readTransaction { try bobVault.get("incoming", unseenMsgID.uuidString.lowercased()) })
        let acceptedUnseen = try bobCore.receiveIncoming(unseenWire, account: bob, now: now)
        XCTAssertEqual(acceptedUnseen.chat?.text, "Unseen sealed message")

        // Bob sends sealed delivery & read receipts back to Alice
        let deliveryReceipt = try XCTUnwrap(
            bobCore.queueSealedReceipt(ids: [msgID], kind: "delivery", peer: alice, now: now + 1))
        XCTAssertTrue(deliveryReceipt.silent)
        XCTAssertEqual(deliveryReceipt.envelope.type, 4)
        let delivWire = RoutedMessage.Received(
            id: deliveryReceipt.envelope.id, sender_id: nil, sender_device_id: nil,
            recipient_device_id: aliceCore.device.id,
            created_at: date.string(from: Date(timeIntervalSince1970: Double(now + 1) / 1000)),
            cipher_type: 4, ciphertext: deliveryReceipt.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let delivOutcome = try aliceCore.receiveIncoming(delivWire, account: alice, now: now + 1)
        XCTAssertTrue(delivOutcome.isReceipt)
        XCTAssertEqual(try aliceCore.journal.outgoing(msgID)?.state, "delivered")

        let readReceipt = try XCTUnwrap(
            bobCore.queueSealedReceipt(ids: [msgID], kind: "read", peer: alice, now: now + 2))
        let readWire = RoutedMessage.Received(
            id: readReceipt.envelope.id, sender_id: nil, sender_device_id: nil,
            recipient_device_id: aliceCore.device.id,
            created_at: date.string(from: Date(timeIntervalSince1970: Double(now + 2) / 1000)),
            cipher_type: 4, ciphertext: readReceipt.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let readOutcome = try aliceCore.receiveIncoming(readWire, account: alice, now: now + 2)
        XCTAssertTrue(readOutcome.isReceipt)
        XCTAssertEqual(try aliceCore.journal.outgoing(msgID)?.state, "read")

        // Opaque Sealed Sender group invite title package round-trip + sender validation
        let groupID = UUID()
        let titleKey = GroupTitleCrypto.newKey()
        let invitePkg = GroupInviteTitlePackage(
            group_id: groupID, epoch: 1, title: "Private Family", title_key: titleKey)
        let sealedPkg = try XCTUnwrap(
            aliceCore.encryptOpaqueSealed(try JSONEncoder().encode(invitePkg), for: bob, now: now + 3))
        XCTAssertThrowsError(
            try bobCore.decryptOpaqueSealed(
                sealedPkg, expectedSender: bob, cacheKey: "wrong-sender", now: now + 3))
        let decryptedPkgData = try bobCore.decryptOpaqueSealed(
            sealedPkg, expectedSender: alice, cacheKey: "invite-1", now: now + 3)
        let decodedPkg = try JSONDecoder().decode(GroupInviteTitlePackage.self, from: decryptedPkgData)
        XCTAssertEqual(decodedPkg.group_id, groupID)
        XCTAssertEqual(decodedPkg.title, "Private Family")
        XCTAssertEqual(decodedPkg.title_key, titleKey)
        let titleCipher = try GroupTitleCrypto.encrypt("Private Family", keyData: decodedPkg.title_key)
        XCTAssertEqual(GroupTitleCrypto.decrypt(titleCipher, keyData: decodedPkg.title_key), "Private Family")
    }

    func testEncryptedGroupTitleAndTransition() throws {
        let groupID = UUID()
        let keyData = GroupTitleCrypto.newKey()
        let cipher = try GroupTitleCrypto.encrypt("Secret Family Chat", keyData: keyData)
        XCTAssertFalse(String(decoding: cipher, as: UTF8.self).contains("Secret"))
        XCTAssertEqual(GroupTitleCrypto.decrypt(cipher, keyData: keyData), "Secret Family Chat")
        XCTAssertNil(GroupTitleCrypto.decrypt(cipher, keyData: GroupTitleCrypto.newKey()))

        let actor = UUID()
        let transition = GroupRosterTransition(
            actor_id: actor, action: .rename, target_id: actor, from_revision: 1, to_revision: 2,
            server_epoch: 2, previous_members: [.init(user_id: actor, role: .owner)],
            members: [.init(user_id: actor, role: .owner)], title_key: keyData)
        let encoded = try JSONEncoder().encode(transition)
        let decoded = try JSONDecoder().decode(GroupRosterTransition.self, from: encoded)
        XCTAssertEqual(decoded, transition)
        let next = try decoded.validated(
            group: groupID,
            previous: GroupApprovedRoster(
                group_id: groupID, revision: 1, members: [.init(user_id: actor, role: .owner)]),
            authenticatedSender: actor)
        XCTAssertEqual(next.revision, 2)
    }

    func testValidatesPythonIssuedSenderCertificateFixture() throws {
        let rootPubData = try XCTUnwrap(Data(base64Encoded: "BfL+EUk9a/YnBTc/NORAmF7nN8LsTfrz9Y4SR5mv87dg"))
        let certData = try XCTUnwrap(
            Data(
                base64Encoded:
                    "Cr8BEAEZAKyCHaMBAAAiIQV1o3I9qICTWUO2PGd+zD/yU+qcZihdi6t+HhwSetDXOSppCiUIARIhBTouZTvGS0wOSUXBD8YgDPDL0mwh6PMn1JpjLBdWN0FpEkBG5UJOeyczXff1IWovc4u58cjrflMCXA/uoU4OJ2rUIeH4un0hBbqPmp4Q7oeHCcJ8DTZ8AMh8orvJvzd0O2uDMiQxMTExMTExMS0yMjIyLTQzMzMtODQ0NC01NTU1NTU1NTU1NTUSQNsAkGIEEeUq3d01xatVqIqo0uulpSw21vIjbly4KvdZ6eflvMc9RiWx9SYDbSbEOu3Q4cSL7XYx9RSEWbxiPwQ="
            ))
        let rootPub = try PublicKey(rootPubData)
        let cert = try SenderCertificate(certData)
        XCTAssertEqual(cert.senderUuid, "11111111-2222-4333-8444-555555555555")
        XCTAssertEqual(cert.deviceId, 1)
        XCTAssertEqual(cert.expiration, 1_800_086_400_000)
        XCTAssertTrue(cert.validate(trustRoots: [rootPub], time: 1_800_000_000_000))
        XCTAssertFalse(cert.validate(trustRoots: [PrivateKey.generate().publicKey], time: 1_800_000_000_000))
        XCTAssertFalse(cert.validate(trustRoots: [rootPub], time: 1_800_086_400_001))
    }

    func testPeerReplacementThenMultiplePendingPreKeySealedMessagesDecryptCleanly() throws {
        let alice = UUID(), bob = UUID(), now = Int64(Date().timeIntervalSince1970 * 1000)
        let expiresMs = UInt64(now) + 86_400_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            try? FileManager.default.removeItem(at: root)
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
        }
        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]

        let aliceVault = try MessageVault(account: alice, directory: root)
        let bobVault = try MessageVault(account: bob, directory: root)
        var aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)

        // Initial session: Alice v1 -> Bob
        let bobPub1 = try bobCore.keys.publication(now: now)
        let claim1 = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: claim1,
            response: ClaimedKeys(
                request_id: claim1, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub1.registration_id, identity_key: bobPub1.identity_key,
                signed: bobPub1.signed, one_time: bobPub1.one_time[0]))
        let alicePub1 = try aliceCore.keys.publication(now: now)
        let aliceCert1 = try makeCertificate(
            senderUUID: alice, identityPub: try PublicKey(alicePub1.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        try aliceCore.keys.saveSenderCertificate(aliceCert1, expiresMs: expiresMs)

        let date = ISO8601DateFormatter()
        date.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let m0ID = UUID()
        let m0Out = try aliceCore.queue(id: m0ID, peer: bob, text: "initial", createdAt: now, now: now)
        _ = try bobCore.receiveIncoming(
            RoutedMessage.Received(
                id: m0ID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
                created_at: date.string(from: Date(timeIntervalSince1970: Double(now) / 1000)),
                cipher_type: 4, ciphertext: m0Out.envelope.ciphertext,
                group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil),
            account: bob, now: now)

        // Alice replaces her device -> Alice v2
        let replacement = try aliceCore.replacementCandidate()
        try aliceCore.confirmDeviceReplacement(replacement)
        aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let alicePub2 = try aliceCore.keys.publication(now: now + 10)
        let aliceCert2 = try makeCertificate(
            senderUUID: alice, identityPub: try PublicKey(alicePub2.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        try aliceCore.keys.saveSenderCertificate(aliceCert2, expiresMs: expiresMs)

        // Alice v2 claims a fresh prekey for Bob and sends 3 messages before Bob replies
        let claim2 = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: claim2,
            response: ClaimedKeys(
                request_id: claim2, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub1.registration_id, identity_key: bobPub1.identity_key,
                signed: bobPub1.signed, one_time: bobPub1.one_time[1]))

        var pendingWires: [RoutedMessage.Received] = []
        for idx in 1...3 {
            let msgID = UUID()
            let t = now + Int64(idx * 1000)
            let out = try aliceCore.queue(id: msgID, peer: bob, text: "msg \(idx)", createdAt: t, now: t)
            pendingWires.append(
                RoutedMessage.Received(
                    id: msgID, sender_id: nil, sender_device_id: nil, recipient_device_id: bobCore.device.id,
                    created_at: date.string(from: Date(timeIntervalSince1970: Double(t) / 1000)),
                    cipher_type: 4, ciphertext: out.envelope.ciphertext,
                    group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil))
        }

        // Bob detects identityChanged on the first pending message
        XCTAssertThrowsError(try bobCore.receiveIncoming(pendingWires[0], account: bob, now: now + 5000)) { error in
            guard case DurableSignalStore.Failure.identityChanged = error else {
                return XCTFail("Expected identityChanged, got \(error)")
            }
        }

        // Bob reviews and accepts Alice v2's keys
        let reviewReq = UUID()
        let claimedAlice2 = ClaimedKeys(
            request_id: reviewReq, user_id: alice, device_id: aliceCore.device.id, signal_device_id: 1,
            registration_id: alicePub2.registration_id, identity_key: alicePub2.identity_key,
            signed: alicePub2.signed, one_time: alicePub2.one_time[0])
        let change = try bobCore.keys.reviewReplacement(peer: alice, requestID: reviewReq, response: claimedAlice2)
        _ = try bobCore.keys.establish(
            peer: alice, requestID: reviewReq, response: claimedAlice2, replacing: change)

        // All 3 queued PreKeySignalMessages from Alice v2 must now decrypt cleanly
        for (idx, wire) in pendingWires.enumerated() {
            let outcome = try bobCore.receiveIncoming(wire, account: bob, now: now + 6000)
            XCTAssertEqual(outcome.chat?.text, "msg \(idx + 1)")
        }

        // And Bob can send back to Alice v2
        let bobCert = try makeCertificate(
            senderUUID: bob, identityPub: try PublicKey(bobPub1.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        try bobCore.keys.saveSenderCertificate(bobCert, expiresMs: expiresMs)
        let replyID = UUID()
        let reply = try bobCore.queue(
            id: replyID, peer: alice, text: "reply to v2", createdAt: now + 7000, now: now + 7000)
        let aliceOutcome = try aliceCore.receiveIncoming(
            RoutedMessage.Received(
                id: replyID, sender_id: nil, sender_device_id: nil, recipient_device_id: aliceCore.device.id,
                created_at: date.string(from: Date(timeIntervalSince1970: Double(now + 7000) / 1000)),
                cipher_type: 4, ciphertext: reply.envelope.ciphertext,
                group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil),
            account: alice, now: now + 7000)
        XCTAssertEqual(aliceOutcome.chat?.text, "reply to v2")

        // Accepted Sealed Sender (cipher_type == 4) envelopes must immediately leave the pending retry queue
        // so clients never re-POST them after the server deletes the row on recipient receipt acknowledgement.
        XCTAssertTrue(try bobCore.journal.pending(now: now + 7000).contains { $0.id == replyID })
        try bobCore.journal.applyStatus(replyID, state: "accepted")
        XCTAssertFalse(try bobCore.journal.pending(now: now + 7000).contains { $0.id == replyID })
        XCTAssertEqual(try bobCore.journal.outgoing(replyID)?.state, "accepted")
        // Delivery progression still advances cleanly via sealed receipt after leaving pending.
        try bobCore.journal.applyStatus(replyID, state: "delivered")
        XCTAssertEqual(try bobCore.journal.outgoing(replyID)?.state, "delivered")
    }

    func testGuestPeerBypassesSealedSenderForMessagesReceiptsAndOpaquePayloads() throws {
        let host = UUID(), guestPeer = UUID(), trustedPeer = UUID()
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let expiresMs = UInt64(now) + 86_400_000
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            try? FileManager.default.removeItem(at: root)
            for id in [host, guestPeer, trustedPeer] {
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            }
        }
        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]

        let hostVault = try MessageVault(account: host, directory: root)
        let guestVault = try MessageVault(account: guestPeer, directory: root)
        let trustedVault = try MessageVault(account: trustedPeer, directory: root)
        let hostCore = try MessagingCore(vault: hostVault, trustRoots: trustRoots)
        let guestCore = try MessagingCore(vault: guestVault, trustRoots: trustRoots)
        let trustedCore = try MessagingCore(vault: trustedVault, trustRoots: trustRoots)

        let guestProfile = ChatProfile(
            id: guestPeer, username: "g_7eefb42f434aa962", display_name: "EU Guest", is_guest: true)
        let trustedProfile = ChatProfile(
            id: trustedPeer, username: "trusted_friend", display_name: "Trusted Friend", is_guest: false)
        let encoder = JSONEncoder()
        try hostVault.transaction {
            try hostVault.put("contact", guestPeer.uuidString.lowercased(), try encoder.encode(guestProfile))
            try hostVault.put("contact", trustedPeer.uuidString.lowercased(), try encoder.encode(trustedProfile))
            try MessageRequests.markAcceptedInTransaction(hostVault, peer: guestPeer)
            try MessageRequests.markAcceptedInTransaction(hostVault, peer: trustedPeer)
        }

        let hostPub = try hostCore.keys.publication(now: now)
        let hostCert = try makeCertificate(
            senderUUID: host, identityPub: try PublicKey(hostPub.identity_key),
            trustRootPriv: trustRootPriv, expiresMs: expiresMs)
        try hostCore.keys.saveSenderCertificate(hostCert, expiresMs: expiresMs)

        let guestPub = try guestCore.keys.publication(now: now)
        let guestReq = UUID()
        _ = try hostCore.keys.establish(
            peer: guestPeer, requestID: guestReq,
            response: ClaimedKeys(
                request_id: guestReq, user_id: guestPeer, device_id: guestCore.device.id, signal_device_id: 1,
                registration_id: guestPub.registration_id, identity_key: guestPub.identity_key,
                signed: guestPub.signed, one_time: guestPub.one_time[0]))

        let trustedPub = try trustedCore.keys.publication(now: now)
        let trustedReq = UUID()
        _ = try hostCore.keys.establish(
            peer: trustedPeer, requestID: trustedReq,
            response: ClaimedKeys(
                request_id: trustedReq, user_id: trustedPeer, device_id: trustedCore.device.id, signal_device_id: 1,
                registration_id: trustedPub.registration_id, identity_key: trustedPub.identity_key,
                signed: trustedPub.signed, one_time: trustedPub.one_time[0]))

        // Outgoing DM to guest peer MUST NOT wrap in SealedSender (cipher_type == 3, not 4),
        // MUST omit required_chat_features_version and urgency so guest home cell accepts it.
        let guestMsgID = UUID()
        let guestOutgoing = try hostCore.queue(
            id: guestMsgID, peer: guestPeer, text: "Welcome from US host", createdAt: now, now: now,
            senderName: "Host", urgency: "urgent")
        XCTAssertEqual(guestOutgoing.envelope.type, 3)
        XCTAssertNotEqual(guestOutgoing.envelope.type, 4)
        XCTAssertFalse(guestOutgoing.requiresChatFeatures)
        XCTAssertNil(guestOutgoing.urgency)
        let guestWireJSON = try XCTUnwrap(
            JSONSerialization.jsonObject(with: guestOutgoing.sendData()) as? [String: Any])
        XCTAssertEqual(guestWireJSON["cipher_type"] as? Int, 3)
        XCTAssertNil(guestWireJSON["required_chat_features_version"])
        XCTAssertNil(guestWireJSON["urgency"])
        let guestDecrypted = try guestCore.receive(guestOutgoing, now: now)
        XCTAssertEqual(guestDecrypted.text, "Welcome from US host")

        // Outgoing reaction control to guest peer must also bypass SealedSender and strip cfv/urgency.
        let guestReactionID = UUID()
        let guestReaction = try hostCore.queue(
            id: guestReactionID, peer: guestPeer, text: "Reaction", createdAt: now + 10, now: now + 10,
            features: .init(
                reaction: .init(message_id: guestMsgID, target_sender_id: guestPeer, sequence: 1, emoji: "👍")),
            senderName: "Host", urgency: "urgent")
        XCTAssertNotEqual(guestReaction.envelope.type, 4)
        XCTAssertFalse(guestReaction.requiresChatFeatures)
        XCTAssertNil(guestReaction.urgency)

        // Retry lookup must also keep guest reaction/urgency flags stripped.
        let guestLookup = try XCTUnwrap(hostCore.routedOutgoing(id: guestReactionID, urgency: "urgent"))
        XCTAssertFalse(guestLookup.requiresChatFeatures)
        XCTAssertNil(guestLookup.urgency)

        // Pre-seed a stale sealed receipt cache entry for guestPeer and confirm it is scrubbed & bypassed.
        let staleCacheKey = "delivery/" + guestPeer.uuidString.lowercased()
        let staleReceiptID = UUID()
        let staleEntry = MessagingCore.CachedSealedReceipt(
            kind: "delivery", peer: guestPeer, recipientDevice: guestCore.device.id,
            messageIDs: [staleReceiptID], envelopeID: UUID(), body: Data("{}".utf8),
            certExpiresMs: Int64(expiresMs))
        try hostVault.transaction {
            try hostVault.put(
                MessagingCore.sealedReceiptCacheKind, staleCacheKey, try encoder.encode(staleEntry))
        }
        XCTAssertFalse(try hostCore.canSendSealedReceipt(to: guestPeer, now: now))
        XCTAssertNil(
            try hostCore.queueSealedReceipt(ids: [staleReceiptID], kind: "delivery", peer: guestPeer, now: now))
        XCTAssertNil(
            try hostCore.cachedOrQueueSealedReceipt(
                ids: [staleReceiptID], kind: "delivery", peer: guestPeer, now: now))
        XCTAssertNil(
            try hostVault.readTransaction { try hostVault.get(MessagingCore.sealedReceiptCacheKind, staleCacheKey) })
        XCTAssertNil(try hostCore.encryptOpaqueSealed(Data("invite".utf8), for: guestPeer, now: now))

        // Incoming message from guest peer must NOT enqueue a sealed delivery receipt.
        let guestToHostMsgID = UUID()
        let guestToHost = try guestCore.queue(
            id: guestToHostMsgID, peer: host, text: "Hi host", createdAt: now + 100, now: now + 100)
        let date = ISO8601DateFormatter()
        date.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let guestWire = RoutedMessage.Received(
            id: guestToHostMsgID, sender_id: guestPeer, sender_device_id: guestCore.device.id,
            recipient_device_id: hostCore.device.id,
            created_at: date.string(from: Date(timeIntervalSince1970: Double(now + 100) / 1000)),
            cipher_type: guestToHost.envelope.type, ciphertext: guestToHost.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil)
        let incomingOutcome = try hostCore.receiveIncoming(guestWire, account: host, now: now + 100)
        XCTAssertEqual(incomingOutcome.chat?.text, "Hi host")
        XCTAssertNil(try hostCore.journal.pendingSealedDeliveryReceipts()[guestPeer])

        // Non-guest trusted peer MUST continue using SealedSender (cipher_type == 4).
        let trustedMsgID = UUID()
        let trustedOutgoing = try hostCore.queue(
            id: trustedMsgID, peer: trustedPeer, text: "Hello trusted friend", createdAt: now, now: now,
            senderName: "Host")
        XCTAssertEqual(trustedOutgoing.envelope.type, 4)
        XCTAssertTrue(try hostCore.canSendSealedReceipt(to: trustedPeer, now: now))
        let trustedReceipt = try XCTUnwrap(
            hostCore.queueSealedReceipt(ids: [trustedMsgID], kind: "delivery", peer: trustedPeer, now: now + 1))
        XCTAssertEqual(trustedReceipt.envelope.type, 4)
        XCTAssertNotNil(try hostCore.encryptOpaqueSealed(Data("invite".utf8), for: trustedPeer, now: now + 2))
    }
}
