package co.fallsoft.vipi

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupControlAction
import co.fallsoft.vipi.groups.GroupFanout
import co.fallsoft.vipi.groups.GroupInviteTitlePackage
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupRosterTransition
import co.fallsoft.vipi.groups.GroupTitleCrypto
import co.fallsoft.vipi.groups.PreparedGroupOperation
import java.time.Instant
import java.util.Base64
import java.util.Optional
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.signal.libsignal.metadata.certificate.CertificateValidator
import org.signal.libsignal.metadata.certificate.InvalidCertificateException
import org.signal.libsignal.metadata.certificate.SenderCertificate
import org.signal.libsignal.metadata.certificate.ServerCertificate
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey

/** Synthetic test keys only. Exercises real libsignal Sealed Sender + MessageVault on Android. */
@RunWith(AndroidJUnit4::class)
class SealedSenderDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun validatesPythonIssuedSenderCertificateFixture() {
        val rootPubB64 = "BfL+EUk9a/YnBTc/NORAmF7nN8LsTfrz9Y4SR5mv87dg"
        val certB64 =
            "Cr8BEAEZAKyCHaMBAAAiIQV1o3I9qICTWUO2PGd+zD/yU+qcZihdi6t+HhwSetDXOSppCiUIARIhBTouZTvGS0wOSUXBD8YgDPDL0mwh6PMn1JpjLBdWN0FpEkBG5UJOeyczXff1IWovc4u58cjrflMCXA/uoU4OJ2rUIeH4un0hBbqPmp4Q7oeHCcJ8DTZ8AMh8orvJvzd0O2uDMiQxMTExMTExMS0yMjIyLTQzMzMtODQ0NC01NTU1NTU1NTU1NTUSQNsAkGIEEeUq3d01xatVqIqo0uulpSw21vIjbly4KvdZ6eflvMc9RiWx9SYDbSbEOu3Q4cSL7XYx9RSEWbxiPwQ="
        val rootPub = ECPublicKey(Base64.getDecoder().decode(rootPubB64))
        val cert = SenderCertificate(Base64.getDecoder().decode(certB64))
        assertEquals("11111111-2222-4333-8444-555555555555", cert.senderUuid)
        assertEquals(1, cert.senderDeviceId)
        assertEquals(1_800_086_400_000L, cert.expiration)

        CertificateValidator(listOf(rootPub)).validate(cert, 1_800_000_000_000L)

        val wrongRoot = ECKeyPair.generate().publicKey
        assertThrows(InvalidCertificateException::class.java) {
            CertificateValidator(listOf(wrongRoot)).validate(cert, 1_800_000_000_000L)
        }
        assertThrows(InvalidCertificateException::class.java) {
            CertificateValidator(listOf(rootPub)).validate(cert, 1_800_086_400_001L)
        }
    }

    @Test
    fun sealedSenderEndToEndDeliveryReadReceiptsAndEncryptedGroupTitleVault() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val expiresMs = now + 86_400_000L
        val trustRoot = ECKeyPair.generate()
        val trustRoots = listOf(trustRoot.publicKey)

        val aliceVault = MessageVault(context, alice)
        val bobVault = MessageVault(context, bob)
        try {
            val aliceCore = MessagingCore(aliceVault, trustRoots)
            val bobCore = MessagingCore(bobVault, trustRoots)

            val bobPub = bobCore.keys.publication(now, 1)
            val bobClaimId = UUID.randomUUID()
            aliceCore.keys.establish(
                bob,
                bobClaimId,
                JSONObject()
                    .put("request_id", bobClaimId.toString())
                    .put("user_id", bob.toString())
                    .put("device_id", bobCore.device.id.toString())
                    .put("signal_device_id", 1)
                    .put("registration_id", bobPub.getInt("registration_id"))
                    .put("identity_key", bobPub.getString("identity_key"))
                    .put("signed", bobPub.getJSONObject("signed"))
                    .put("one_time", bobPub.getJSONArray("one_time").getJSONObject(0)),
            )

            val alicePub = aliceCore.keys.publication(now, 1)
            val aliceIdentityPub =
                ECPublicKey(Base64.getDecoder().decode(alicePub.getString("identity_key")))
            val bobIdentityPub =
                ECPublicKey(Base64.getDecoder().decode(bobPub.getString("identity_key")))

            val serverPair = ECKeyPair.generate()
            val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
            val aliceCert =
                serverCert.issue(
                    serverPair.privateKey,
                    alice.toString(),
                    Optional.empty(),
                    1,
                    aliceIdentityPub,
                    expiresMs,
                )
            val bobCert =
                serverCert.issue(
                    serverPair.privateKey,
                    bob.toString(),
                    Optional.empty(),
                    1,
                    bobIdentityPub,
                    expiresMs,
                )
            aliceCore.keys.saveSenderCertificate(aliceCert.serialized, expiresMs)
            bobCore.keys.saveSenderCertificate(bobCert.serialized, expiresMs)

            val msgId = UUID.randomUUID()
            val outgoing = aliceCore.queue(msgId, bob, "Hello Android Sealed Sender", now, now)
            assertEquals(4, outgoing.envelope.type)
            assertTrue(aliceCore.journal.pending(now).any { it.id == msgId })
            // Accepted Sealed Sender envelopes must leave the pending retry queue immediately so
            // they are never re-POSTed after the server deletes the row upon recipient receipt.
            aliceCore.journal.applyStatus(msgId, "accepted")
            assertFalse(aliceCore.journal.pending(now).any { it.id == msgId })
            assertEquals("accepted", aliceCore.journal.outgoing(msgId)?.state)

            // Simulate server inbox item WITHOUT sender_id / sender_device_id
            val wire =
                JSONObject()
                    .put("id", msgId.toString())
                    .put("recipient_device_id", bobCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(outgoing.envelope.ciphertext),
                    )

            val wrongCore = MessagingCore(bobVault, listOf(ECKeyPair.generate().publicKey))
            assertThrows(Exception::class.java) {
                wrongCore.receiveIncoming(wire, bob, now)
            }

            val received = bobCore.receiveIncoming(wire, bob, now)
            assertEquals(alice, received.sender)
            assertFalse(received.isReceipt)
            assertEquals("Hello Android Sealed Sender", received.chat?.text)

            val pendingReceipts = bobCore.journal.pendingSealedDeliveryReceipts()
            assertEquals(listOf(msgId), pendingReceipts[alice])

            val deliveryReceipt =
                bobCore.queueSealedReceipt(listOf(msgId), "delivery", alice, now + 1)!!
            assertTrue(deliveryReceipt.silent)
            assertEquals(4, deliveryReceipt.envelope.type)

            val delivWire =
                JSONObject()
                    .put("id", deliveryReceipt.envelope.id.toString())
                    .put("recipient_device_id", aliceCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now + 1).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(deliveryReceipt.envelope.ciphertext),
                    )
            val aliceDelivOutcome = aliceCore.receiveIncoming(delivWire, alice, now + 1)
            assertTrue(aliceDelivOutcome.isReceipt)
            assertEquals(bob, aliceDelivOutcome.sender)
            assertEquals("delivered", aliceCore.journal.outgoing(msgId)?.state)

            val readReceipt = bobCore.queueSealedReceipt(listOf(msgId), "read", alice, now + 2)!!
            assertTrue(readReceipt.silent)
            val readWire =
                JSONObject()
                    .put("id", readReceipt.envelope.id.toString())
                    .put("recipient_device_id", aliceCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now + 2).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(readReceipt.envelope.ciphertext),
                    )
            val aliceReadOutcome = aliceCore.receiveIncoming(readWire, alice, now + 2)
            assertTrue(aliceReadOutcome.isReceipt)
            assertEquals("read", aliceCore.journal.outgoing(msgId)?.state)

            val groupId = UUID.randomUUID()
            val key1 = GroupTitleCrypto.newKey()
            val key2 = GroupTitleCrypto.newKey()
            // Opaque Sealed Sender group invite title package round-trip + wrong-sender rejection
            val invitePkg = GroupInviteTitlePackage(groupId, 2, "Epoch Two", key2)
            val sealedInvite =
                aliceCore.keys.let {
                    aliceCore.encryptOpaqueSealed(invitePkg.encode(), bob, now + 3)!!
                }
            assertThrows(IllegalArgumentException::class.java) {
                bobCore.decryptOpaqueSealed(sealedInvite, bob, "wrong-sender", now + 3)
            }
            val decodedInvite =
                GroupInviteTitlePackage.parse(
                    bobCore.decryptOpaqueSealed(sealedInvite, alice, "invite-1", now + 3)
                )
            assertEquals(groupId, decodedInvite.groupId)
            assertEquals("Epoch Two", decodedInvite.title)
            assertArrayEquals(key2, decodedInvite.titleKey)

            GroupTitleCrypto.saveKey(decodedInvite.titleKey, decodedInvite.epoch, groupId, bobVault)
            GroupTitleCrypto.saveKey(key1, 1, groupId, bobVault)
            val stored = GroupTitleCrypto.loadRecord(groupId, bobVault)!!
            assertEquals(2, stored.epoch)
            assertArrayEquals(key2, stored.key)
            val titleCipher = GroupTitleCrypto.encrypt("Epoch Two", stored.key)
            assertEquals("Epoch Two", GroupTitleCrypto.decrypt(titleCipher, stored.key))

            // PreparedGroupOperation + GroupRosterTransition JSON round-trip with encrypted_title +
            // control
            val ctrlMsg = UUID.randomUUID()
            val fanout =
                GroupFanout(
                    groupId,
                    ctrlMsg,
                    2,
                    "{\"id\":\"$ctrlMsg\",\"epoch\":2,\"envelopes\":[]}",
                )
            val renameOp =
                PreparedGroupOperation.capture(
                    group = groupId,
                    request = UUID.randomUUID(),
                    action = "rename",
                    expectedEpoch = 2,
                    originalDevice = aliceCore.device.id,
                    fields =
                        mapOf("encrypted_title" to Base64.getEncoder().encodeToString(titleCipher)),
                    originalControl = fanout,
                )
            assertEquals(renameOp.body, PreparedGroupOperation.parse(renameOp.json()).body)

            val inviteOp =
                PreparedGroupOperation.capture(
                    group = groupId,
                    request = UUID.randomUUID(),
                    action = "invite",
                    expectedEpoch = 2,
                    originalDevice = aliceCore.device.id,
                    fields =
                        mapOf(
                            "target_id" to bob.toString(),
                            "encrypted_title" to Base64.getEncoder().encodeToString(sealedInvite),
                        ),
                )
            assertEquals(inviteOp.body, PreparedGroupOperation.parse(inviteOp.json()).body)

            val transition =
                GroupRosterTransition(
                    actor = alice,
                    action = GroupControlAction.RENAME,
                    target = alice,
                    fromRevision = 1,
                    toRevision = 2,
                    serverEpoch = 2,
                    previousMembers = listOf(GroupApprovedPerson(alice, GroupRole.OWNER)),
                    members = listOf(GroupApprovedPerson(alice, GroupRole.OWNER)),
                    titleKey = key2,
                )
            assertEquals(transition, GroupRosterTransition.parse(transition.json()))
        } finally {
            aliceVault.close()
            bobVault.close()
        }
    }

    @Test
    fun sealedSenderInTxBlockCheckDropsEvenWhenOuterIsBlockedReturnsFalse() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val expiresMs = now + 86_400_000L
        val trustRoot = ECKeyPair.generate()
        val trustRoots = listOf(trustRoot.publicKey)

        val aliceVault = MessageVault(context, alice)
        val bobVault = MessageVault(context, bob)
        try {
            val aliceCore = MessagingCore(aliceVault, trustRoots)
            val bobCore = MessagingCore(bobVault, trustRoots)

            val bobPub = bobCore.keys.publication(now, 1)
            val bobClaimId = UUID.randomUUID()
            aliceCore.keys.establish(
                bob,
                bobClaimId,
                JSONObject()
                    .put("request_id", bobClaimId.toString())
                    .put("user_id", bob.toString())
                    .put("device_id", bobCore.device.id.toString())
                    .put("signal_device_id", 1)
                    .put("registration_id", bobPub.getInt("registration_id"))
                    .put("identity_key", bobPub.getString("identity_key"))
                    .put("signed", bobPub.getJSONObject("signed"))
                    .put("one_time", bobPub.getJSONArray("one_time").getJSONObject(0)),
            )
            val alicePub = aliceCore.keys.publication(now, 1)
            val aliceIdentityPub =
                ECPublicKey(Base64.getDecoder().decode(alicePub.getString("identity_key")))
            val serverPair = ECKeyPair.generate()
            val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
            val aliceCert =
                serverCert.issue(
                    serverPair.privateKey,
                    alice.toString(),
                    Optional.empty(),
                    1,
                    aliceIdentityPub,
                    expiresMs,
                )
            aliceCore.keys.saveSenderCertificate(aliceCert.serialized, expiresMs)

            val msgId = UUID.randomUUID()
            val outgoing = aliceCore.queue(msgId, bob, "Blocked in-tx", now, now)
            assertEquals(4, outgoing.envelope.type)
            val wire =
                JSONObject()
                    .put("id", msgId.toString())
                    .put("recipient_device_id", bobCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(outgoing.envelope.ciphertext),
                    )

            // Block Alice inside Bob's vault ONLY while outer isBlocked returns false.
            bobVault.transaction { bobVault.put("blocked", alice.toString(), byteArrayOf(1)) }
            val outcome = bobCore.receiveIncoming(wire, bob, now, isBlocked = { false })
            assertTrue(outcome.droppedBlocked)
            assertEquals(alice, outcome.sender)
            assertNull(outcome.chat)
            assertNull(bobVault.transaction { bobVault.get("incoming", msgId.toString()) })
            assertNotNull(
                bobVault.transaction { bobVault.get("sealed-blocked-handled", msgId.toString()) }
            )
            assertNotNull(bobVault.transaction { bobVault.get("receipt", msgId.toString()) })

            // Also verify cipherType != 4 (direct PreKey) vault-block check drops when outer
            // isBlocked returns false.
            val directMsgId = UUID.randomUUID()
            val directWire =
                JSONObject()
                    .put("id", directMsgId.toString())
                    .put("sender_id", alice.toString())
                    .put("sender_device_id", aliceCore.device.id.toString())
                    .put("recipient_device_id", bobCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now + 1).toString())
                    .put("cipher_type", 3)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(ByteArray(48) { 0x22 }),
                    )
            val directOutcome =
                bobCore.receiveIncoming(directWire, bob, now + 1, isBlocked = { false })
            assertTrue(directOutcome.droppedBlocked)
            assertEquals(alice, directOutcome.sender)
            assertNull(directOutcome.chat)
            assertNull(bobVault.transaction { bobVault.get("incoming", directMsgId.toString()) })
        } finally {
            aliceVault.close()
            bobVault.close()
        }
    }
}
