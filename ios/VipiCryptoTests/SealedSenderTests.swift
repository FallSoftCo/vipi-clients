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
            grant: bobGrant, vault: nseVault, device: bobCore.device, trustRoots: trustRoots) { bobGrant }
        XCTAssertEqual(preview.sender, "Alice Display")
        XCTAssertEqual(preview.body, "Hello via sealed sender")
        XCTAssertEqual(preview.peer, alice)

        // Wrong trust root must reject
        let wrongBobCore = try MessagingCore(vault: bobVault, trustRoots: [PrivateKey.generate().publicKey])
        XCTAssertThrowsError(try wrongBobCore.receiveIncoming(wire, account: bob, now: now))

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
            previous: GroupApprovedRoster(group_id: groupID, revision: 1, members: [.init(user_id: actor, role: .owner)]),
            authenticatedSender: actor)
        XCTAssertEqual(next.revision, 2)
    }

    func testValidatesPythonIssuedSenderCertificateFixture() throws {
        let rootPubData = try XCTUnwrap(Data(base64Encoded: "BfL+EUk9a/YnBTc/NORAmF7nN8LsTfrz9Y4SR5mv87dg"))
        let certData = try XCTUnwrap(Data(base64Encoded: "Cr8BEAEZAKyCHaMBAAAiIQV1o3I9qICTWUO2PGd+zD/yU+qcZihdi6t+HhwSetDXOSppCiUIARIhBTouZTvGS0wOSUXBD8YgDPDL0mwh6PMn1JpjLBdWN0FpEkBG5UJOeyczXff1IWovc4u58cjrflMCXA/uoU4OJ2rUIeH4un0hBbqPmp4Q7oeHCcJ8DTZ8AMh8orvJvzd0O2uDMiQxMTExMTExMS0yMjIyLTQzMzMtODQ0NC01NTU1NTU1NTU1NTUSQNsAkGIEEeUq3d01xatVqIqo0uulpSw21vIjbly4KvdZ6eflvMc9RiWx9SYDbSbEOu3Q4cSL7XYx9RSEWbxiPwQ="))
        let rootPub = try PublicKey(rootPubData)
        let cert = try SenderCertificate(certData)
        XCTAssertEqual(cert.senderUuid, "11111111-2222-4333-8444-555555555555")
        XCTAssertEqual(cert.deviceId, 1)
        XCTAssertEqual(cert.expiration, 1_800_086_400_000)
        XCTAssertTrue(cert.validate(trustRoots: [rootPub], time: 1_800_000_000_000))
        XCTAssertFalse(cert.validate(trustRoots: [PrivateKey.generate().publicKey], time: 1_800_000_000_000))
        XCTAssertFalse(cert.validate(trustRoots: [rootPub], time: 1_800_086_400_001))
    }
}
