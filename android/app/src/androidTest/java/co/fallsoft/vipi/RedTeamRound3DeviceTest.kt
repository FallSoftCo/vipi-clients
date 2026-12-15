package co.fallsoft.vipi

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.media.AudioManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.crypto.DurableSignalStore
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PrivateRecordKeyLostException
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.crypto.VipiTrustRoot
import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupInviteTitlePackage
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupTitleCrypto
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.media.CallAudioRouter
import co.fallsoft.vipi.media.CallForegroundService
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.WebRtcVoiceEngine
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.time.Instant
import java.util.Base64
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.signal.libsignal.metadata.InvalidMetadataMessageException
import org.signal.libsignal.metadata.certificate.InvalidCertificateException
import org.signal.libsignal.metadata.certificate.ServerCertificate
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey

/**
 * Round-3 Red-Team physical Pixel 6 (`arm64-v8a`) regression suite exercising real libsignal, real
 * SQLite/AndroidKeyStore `MessageVault` + `PrivateRecords`, real arm64 `WebRtcVoiceEngine`, real
 * `CallAudioRouter` + `CallForegroundService`, real `ChatSession` + `ChatSynchronizer`, and real
 * `GroupsSession` recovery paths.
 */
@RunWith(AndroidJUnit4::class)
class RedTeamRound3DeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun isolatedContext(root: File, name: String): ContextWrapper =
        object : ContextWrapper(context) {
            override fun getNoBackupFilesDir() = File(root, "$name-nb").apply { mkdirs() }

            override fun getFilesDir() = File(root, "$name-files").apply { mkdirs() }

            override fun getCacheDir() = File(root, "$name-cache").apply { mkdirs() }

            override fun getApplicationContext() = this
        }

    private fun issueCert(
        serverCert: ServerCertificate,
        serverPair: ECKeyPair,
        account: UUID,
        identityKeyB64: String,
        expiresMs: Long,
    ): ByteArray {
        val pub = ECPublicKey(Base64.getDecoder().decode(identityKeyB64))
        return serverCert
            .issue(serverPair.privateKey, account.toString(), Optional.empty(), 1, pub, expiresMs)
            .serialized
    }

    private fun establishPair(
        initiator: MessagingCore,
        responder: MessagingCore,
        responderId: UUID,
        now: Long,
    ): JSONObject {
        val pub = responder.keys.publication(now, 2)
        val reqId = UUID.randomUUID()
        initiator.keys.establish(
            responderId,
            reqId,
            JSONObject()
                .put("request_id", reqId.toString())
                .put("user_id", responderId.toString())
                .put("device_id", responder.device.id.toString())
                .put("signal_device_id", 1)
                .put("registration_id", pub.getInt("registration_id"))
                .put("identity_key", pub.getString("identity_key"))
                .put("signed", pub.getJSONObject("signed"))
                .put("one_time", pub.getJSONArray("one_time").getJSONObject(0)),
        )
        return pub
    }

    // --- Finding #1 + #19 (recipient binding on sealed receipts) ---
    @Test
    fun sealedSenderDedupBeforeDecryptCoversIncomingReceiptsBlockedPeersAndReceiptSpoofing() {
        val root = File(context.cacheDir, "r3-sealed-dedup-${UUID.randomUUID()}").apply { mkdirs() }
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val mallory = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val expiresMs = now + 86_400_000L
        val trustRoot = ECKeyPair.generate()
        val serverPair = ECKeyPair.generate()
        val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
        val roots = listOf(trustRoot.publicKey)

        val aliceVault = MessageVault(isolatedContext(root, "alice"), alice)
        val bobVault = MessageVault(isolatedContext(root, "bob"), bob)
        val malloryVault = MessageVault(isolatedContext(root, "mallory"), mallory)
        try {
            val aliceCore = MessagingCore(aliceVault, roots)
            val bobCore = MessagingCore(bobVault, roots)
            val malloryCore = MessagingCore(malloryVault, roots)

            val bobPub = establishPair(aliceCore, bobCore, bob, now)
            val alicePub = aliceCore.keys.publication(now, 2)
            establishPair(malloryCore, aliceCore, alice, now)
            val malloryPub = malloryCore.keys.publication(now, 2)

            aliceCore.keys.saveSenderCertificate(
                issueCert(
                    serverCert,
                    serverPair,
                    alice,
                    alicePub.getString("identity_key"),
                    expiresMs,
                ),
                expiresMs,
            )
            bobCore.keys.saveSenderCertificate(
                issueCert(serverCert, serverPair, bob, bobPub.getString("identity_key"), expiresMs),
                expiresMs,
            )
            malloryCore.keys.saveSenderCertificate(
                issueCert(
                    serverCert,
                    serverPair,
                    mallory,
                    malloryPub.getString("identity_key"),
                    expiresMs,
                ),
                expiresMs,
            )

            // 1. Re-delivery of exact same Sealed Sender message (`incoming`) MUST dedup BEFORE
            //    decrypting (zero ProtocolDuplicateMessageException) and re-enqueue receipt!
            val msg1Id = UUID.randomUUID()
            val out1 = aliceCore.queue(msg1Id, bob, "First sealed message", now, now)
            val wire1 =
                JSONObject()
                    .put("id", msg1Id.toString())
                    .put("recipient_device_id", bobCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(out1.envelope.ciphertext),
                    )
            val firstRecv = bobCore.receiveIncoming(wire1, bob, now)
            assertEquals("First sealed message", firstRecv.chat?.text)
            bobCore.journal.receiptAccepted(msg1Id)
            assertFalse(msg1Id in bobCore.journal.pendingReceipts())

            val replayRecv = bobCore.receiveIncoming(wire1, bob, now + 5)
            assertEquals(alice, replayRecv.sender)
            assertEquals("First sealed message", replayRecv.chat?.text)
            assertTrue(
                "Deduplicated incoming sealed message MUST re-enqueue server ACK receipt",
                msg1Id in bobCore.journal.pendingReceipts(),
            )

            // Conflicting ciphertext for same msgId MUST throw Message ID conflict!
            val conflictingWire =
                JSONObject(wire1.toString())
                    .put(
                        "ciphertext",
                        Base64.getEncoder()
                            .encodeToString(ByteArray(out1.envelope.ciphertext.size) { 9 }),
                    )
            assertThrows(IllegalArgumentException::class.java) {
                bobCore.receiveIncoming(conflictingWire, bob, now + 6)
            }

            // 2. Spoofed sealed receipt from Mallory referencing Alice->Bob's msg1Id MUST NOT
            //    advance Alice's outgoing state (Finding #19 recipient binding)!
            aliceCore.journal.applyStatus(msg1Id, "accepted")
            val spoofedReceipt =
                malloryCore.queueSealedReceipt(listOf(msg1Id), "read", alice, now + 7)!!
            val spoofWire =
                JSONObject()
                    .put("id", spoofedReceipt.envelope.id.toString())
                    .put("recipient_device_id", aliceCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now + 7).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(spoofedReceipt.envelope.ciphertext),
                    )
            val spoofOutcome = aliceCore.receiveIncoming(spoofWire, alice, now + 7)
            assertTrue(spoofOutcome.isReceipt)
            assertEquals(
                "Spoofed sealed receipt from third-party Mallory MUST NOT mutate Alice->Bob state",
                "accepted",
                aliceCore.journal.outgoing(msg1Id)?.state,
            )

            // 3. Real sealed delivery receipt from Bob -> re-delivery MUST dedup via
            //    `sealed-receipt-handled` BEFORE decrypting (no ProtocolDuplicateMessageException)!
            val realReceipt =
                bobCore.queueSealedReceipt(listOf(msg1Id), "delivery", alice, now + 8)!!
            val receiptWire =
                JSONObject()
                    .put("id", realReceipt.envelope.id.toString())
                    .put("recipient_device_id", aliceCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now + 8).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(realReceipt.envelope.ciphertext),
                    )
            val r1 = aliceCore.receiveIncoming(receiptWire, alice, now + 8)
            assertTrue(r1.isReceipt)
            assertEquals("delivered", aliceCore.journal.outgoing(msg1Id)?.state)
            aliceCore.journal.receiptAccepted(realReceipt.envelope.id)

            val r2 = aliceCore.receiveIncoming(receiptWire, alice, now + 9)
            assertTrue(r2.isReceipt)
            assertEquals(bob, r2.sender)
            assertTrue(
                "Replayed sealed receipt MUST re-enqueue receipt without re-decrypting",
                realReceipt.envelope.id in aliceCore.journal.pendingReceipts(),
            )

            // 4. Blocked peer Sealed Sender envelope -> first unseal stores
            // `sealed-blocked-handled`
            //    + `receipt`; re-delivery after interrupted ACK MUST dedup WITHOUT re-decrypting!
            bobCore.journal.setBlocked(true, alice)
            val blockedMsgId = UUID.randomUUID()
            val outBlocked =
                aliceCore.queue(blockedMsgId, bob, "Blocked message", now + 10, now + 10)
            val blockedWire =
                JSONObject()
                    .put("id", blockedMsgId.toString())
                    .put("recipient_device_id", bobCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now + 10).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(outBlocked.envelope.ciphertext),
                    )
            val b1 = bobCore.receiveIncoming(blockedWire, bob, now + 10)
            assertTrue(b1.droppedBlocked)
            assertTrue(blockedMsgId in bobCore.journal.pendingReceipts())
            bobCore.journal.receiptAccepted(blockedMsgId)

            val b2 = bobCore.receiveIncoming(blockedWire, bob, now + 11)
            assertTrue("Replayed blocked sealed message must dedup cleanly", b2.droppedBlocked)
            assertTrue(
                "Replayed blocked sealed message MUST re-enqueue ACK receipt",
                blockedMsgId in bobCore.journal.pendingReceipts(),
            )
        } finally {
            aliceVault.close()
            bobVault.close()
            malloryVault.close()
            root.deleteRecursively()
        }
    }

    // --- Finding #3 + #13 (accepted_at_ms cert validation, monotonic cache, 7-day SPK rotation)
    // ---
    @Test
    fun sealedCertAcceptedAtMsMonotonicCacheRefreshAndSpkOnlyRotation() {
        val root = File(context.cacheDir, "r3-cert-spk-${UUID.randomUUID()}").apply { mkdirs() }
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val tSend = 1_700_000_000_000L
        val certExpires = tSend + 24L * 3_600_000L // valid for 24h after send
        val tReceiveOffline =
            tSend + 48L * 3_600_000L // Bob reconnects 48h later (24h past expiry!)
        val trustRoot = ECKeyPair.generate()
        val serverPair = ECKeyPair.generate()
        val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
        val roots = listOf(trustRoot.publicKey)

        val aliceVault = MessageVault(isolatedContext(root, "alice"), alice)
        val bobVault = MessageVault(isolatedContext(root, "bob"), bob)
        try {
            val monoClock = AtomicLong(100_000L)
            val aliceKeys = SignalKeys(DurableSignalStore(aliceVault), monoClock::get)
            val aliceCore = MessagingCore(aliceVault, roots)
            val bobCore = MessagingCore(bobVault, roots)

            establishPair(aliceCore, bobCore, bob, tSend)
            val alicePub = aliceCore.keys.publication(tSend, 1)
            aliceCore.keys.published(alicePub.getInt("revision"))
            val certBytes =
                issueCert(
                    serverCert,
                    serverPair,
                    alice,
                    alicePub.getString("identity_key"),
                    certExpires,
                )
            aliceCore.keys.saveSenderCertificate(certBytes, certExpires, serverNowMs = tSend)

            // 1. Send message + opaque group invite while cert is valid at tSend.
            val msgId = UUID.randomUUID()
            val outgoing = aliceCore.queue(msgId, bob, "Delivered after 48h flight", tSend, tSend)
            val invitePkg =
                GroupInviteTitlePackage(
                    UUID.randomUUID(),
                    1,
                    "Flight Group",
                    GroupTitleCrypto.newKey(),
                )
            val sealedInvite = aliceCore.encryptOpaqueSealed(invitePkg.encode(), bob, tSend)!!

            // 2. Without accepted_at_ms at tReceiveOffline (past certExpires), validation MUST
            // fail!
            val wireNoStamp =
                JSONObject()
                    .put("id", msgId.toString())
                    .put("recipient_device_id", bobCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(tSend).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(outgoing.envelope.ciphertext),
                    )
            val noStampErr =
                assertThrows(InvalidMetadataMessageException::class.java) {
                    bobCore.receiveIncoming(wireNoStamp, bob, tReceiveOffline)
                }
            assertTrue(
                "Expired cert without accepted_at_ms must fail certificate validation",
                noStampErr.cause is InvalidCertificateException,
            )

            // 3. With server-stamped accepted_at_ms = tSend (within 73h sanity window), decrypts
            // cleanly!
            val wireWithStamp = JSONObject(wireNoStamp.toString()).put("accepted_at_ms", tSend)
            val received = bobCore.receiveIncoming(wireWithStamp, bob, tReceiveOffline)
            assertEquals("Delivered after 48h flight", received.chat?.text)

            // 4. Opaque group invite at tSend + 5 days (past 24h cert expiry, within 8d invite
            // window):
            val tInviteOpen = tSend + 5L * 86_400_000L
            val inviteNoStampErr =
                assertThrows(InvalidMetadataMessageException::class.java) {
                    bobCore.decryptOpaqueSealed(
                        sealedInvite,
                        alice,
                        "inv-no-stamp",
                        tInviteOpen,
                        null,
                    )
                }
            assertTrue(inviteNoStampErr.cause is InvalidCertificateException)
            val decodedInvite =
                GroupInviteTitlePackage.parse(
                    bobCore.decryptOpaqueSealed(
                        sealedInvite,
                        alice,
                        "inv-stamped",
                        tInviteOpen,
                        stampedAtMs = tSend,
                    )
                )
            assertEquals("Flight Group", decodedInvite.title)

            // 5. Monotonic SenderCertificate cache anchored to server_now_ms (Finding #3):
            //    Save 24h cert at mono=100_000. Advance mono by 13h -> only 11h (<= 12h) remain!
            //    Even if local wall clock lags 20h behind tSend, cached cert MUST return null so
            //    client proactively refreshes!
            aliceKeys.saveSenderCertificate(certBytes, certExpires, serverNowMs = tSend)
            assertNotNull(
                aliceVault.transaction { aliceKeys.cachedSenderCertificateInTransaction(tSend) }
            )
            monoClock.addAndGet(13L * 3_600_000L)
            val laggingWallClock = tSend - 20L * 3_600_000L
            assertNull(
                "Monotonic cache must invalidate once <= 12h lifetime remains even with lagging wall clock",
                aliceVault.transaction {
                    aliceKeys.cachedSenderCertificateInTransaction(laggingWallClock)
                },
            )

            // 6. 7-day Signed Pre-Key rotation with count = 0 (empty one_time list) (Finding #13):
            assertFalse(aliceCore.keys.signedPreKeyNeedsRotation(tSend + 6L * 86_400_000L))
            assertTrue(aliceCore.keys.signedPreKeyNeedsRotation(tSend + 7L * 86_400_000L))
            val spkOnly = aliceCore.keys.publication(tSend + 7L * 86_400_000L, count = 0)
            assertEquals(0, spkOnly.getJSONArray("one_time").length())
            assertTrue(
                "Signed prekey id must increment on 7-day rotation",
                spkOnly.getJSONObject("signed").getInt("id") >
                    alicePub.getJSONObject("signed").getInt("id"),
            )
            assertFalse(aliceCore.keys.signedPreKeyNeedsRotation(tSend + 7L * 86_400_000L + 1_000L))
        } finally {
            aliceVault.close()
            bobVault.close()
            root.deleteRecursively()
        }
    }

    // --- Finding #18 ---
    @Test
    fun messageVaultConcurrentMultiThreadInitializationProducesConsistentDek() {
        val root = File(context.cacheDir, "r3-vault-race-${UUID.randomUUID()}").apply { mkdirs() }
        val ctx = isolatedContext(root, "race")
        val account = UUID.randomUUID()
        val threads = 8
        val startGate = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        val errors = CopyOnWriteArrayList<Throwable>()
        try {
            val futures =
                (0 until threads).map { idx ->
                    pool.submit {
                        startGate.await()
                        runCatching {
                            MessageVault(ctx, account).use { vault ->
                                vault.transaction {
                                    vault.put("race-test", "k-$idx", "v-$idx".toByteArray())
                                }
                            }
                        }
                            .onFailure { errors += it }
                    }
                }
            startGate.countDown()
            futures.forEach { it.get(20, TimeUnit.SECONDS) }
            assertTrue("Concurrent MessageVault opens failed: $errors", errors.isEmpty())

            MessageVault(ctx, account).use { verifyVault ->
                verifyVault.transaction {
                    for (idx in 0 until threads) {
                        assertEquals(
                            "v-$idx",
                            verifyVault.get("race-test", "k-$idx")?.toString(Charsets.UTF_8),
                        )
                    }
                }
            }
        } finally {
            pool.shutdownNow()
            runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply {
                    load(null)
                    deleteEntry("co.fallsoft.vipi.messages.$account")
                }
            }
            root.deleteRecursively()
        }
    }

    // --- Finding #8 + #17 (Real AndroidKeyStore KeyStore loss recovery + AccountDeletion erasure)
    // ---
    @Test
    fun realAndroidKeyStoreLossRecoveryAndAccountDeletionErasesInvitationRecords() {
        val root = File(context.cacheDir, "r3-ks-erase-${UUID.randomUUID()}").apply { mkdirs() }
        val ctx = isolatedContext(root, "ks")
        val account = UUID.randomUUID()
        try {
            val records = PrivateRecords(ctx)
            records.write("session", JSONObject().put("access", "token-1"))
            records.write("pending-invitation", JSONObject().put("code", "inv-1"))

            // Delete the REAL AndroidKeyStore entry to reproduce OEM/restore KeyStore loss!
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.private.v1")
            }
            assertThrows(PrivateRecordKeyLostException::class.java) { records.read("session") }
            assertTrue(
                "recoverLostKeyStore must recover real AndroidKeyStore loss",
                records.recoverLostKeyStore(),
            )
            assertNull(records.read("session"))
            assertNull(records.read("pending-invitation"))

            // Fresh writes succeed with regenerated AndroidKeyStore key.
            records.write("outgoing-invitations", JSONObject().put("items", JSONArray().put("a")))
            records.write("pending-invitation", JSONObject().put("token", "pending-tok"))
            assertNotNull(records.read("outgoing-invitations"))
            assertNotNull(records.read("pending-invitation"))

            // Finding #17: AccountDeletion.eraseLocal MUST delete outgoing-invitations &
            // pending-invitation!
            AccountDeletion.eraseLocal(
                ctx,
                DeletionRecord(
                    account = account,
                    userID = "user-erase-test",
                    secret = "secret-1234",
                    createdAt = System.currentTimeMillis(),
                ),
            )
            assertNull(
                "AccountDeletion.eraseLocal must remove outgoing-invitations",
                records.read("outgoing-invitations"),
            )
            assertNull(
                "AccountDeletion.eraseLocal must remove pending-invitation",
                records.read("pending-invitation"),
            )
        } finally {
            root.deleteRecursively()
        }
    }

    // --- Finding #15 (Real android.util.JsonReader + MessageVault) ---
    @Test
    fun historyBackupMergeMarksPeerAcceptedOnOutgoingImportEvenAfterNoOutgoingMemoization() {
        val root = File(context.cacheDir, "r3-backup-${UUID.randomUUID()}").apply { mkdirs() }
        val self = UUID.randomUUID()
        val peerWithOutgoing = UUID.randomUUID()
        val peerIncomingOnly = UUID.randomUUID()
        val file = File(root, "r3.vipihistory")
        try {
            MessageVault(isolatedContext(root, "bak"), self).use { vault ->
                vault.transaction {
                    assertFalse(MessageRequests.isTrustedInTransaction(vault, peerWithOutgoing))
                    assertFalse(
                        MessageRequests.hasOutgoingHistoryInTransaction(
                            vault,
                            peerWithOutgoing,
                            memoize = true,
                        )
                    )
                }
                HistoryBackupCodec.write(file, "passphrase-1234", self) { emit ->
                    emit(
                        JSONObject()
                            .put("type", "peer")
                            .put("id", peerWithOutgoing.toString())
                            .put("username", JSONObject.NULL)
                            .put("display_name", JSONObject.NULL)
                    )
                    emit(
                        JSONObject()
                            .put("type", "peer")
                            .put("id", peerIncomingOnly.toString())
                            .put("username", JSONObject.NULL)
                            .put("display_name", JSONObject.NULL)
                    )
                    emit(
                        JSONObject()
                            .put("type", "message")
                            .put("id", UUID.randomUUID().toString())
                            .put("peer_id", peerWithOutgoing.toString())
                            .put("direction", "outgoing")
                            .put("sent_at_ms", 1_700_000_000_000L)
                            .put("text", "Hi from previous device")
                    )
                    emit(
                        JSONObject()
                            .put("type", "message")
                            .put("id", UUID.randomUUID().toString())
                            .put("peer_id", peerIncomingOnly.toString())
                            .put("direction", "incoming")
                            .put("sent_at_ms", 1_700_000_000_500L)
                            .put("text", "Stranger message")
                    )
                }
                val store = HistoryBackupStore(vault)
                val inspected = store.validate(file, "passphrase-1234")
                assertEquals(
                    HistoryBackupStore.Imported(2, 0),
                    store.merge(file, "passphrase-1234", inspected),
                )
                vault.transaction {
                    assertTrue(
                        "Outgoing imported message MUST mark peer accepted",
                        MessageRequests.isTrustedInTransaction(vault, peerWithOutgoing),
                    )
                    assertFalse(
                        "Incoming-only imported message must NOT confer peer trust",
                        MessageRequests.isTrustedInTransaction(vault, peerIncomingOnly),
                    )
                }
            }
        } finally {
            runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply {
                    load(null)
                    deleteEntry("co.fallsoft.vipi.messages.$self")
                }
            }
            root.deleteRecursively()
        }
    }

    // --- Finding #14 + #19 (Real Android ICU emoji + 512px JPEG thumbnail cap) ---
    @Test
    fun chatFeaturesRealAndroidIcuReactionAnd512pxThumbnailCap() {
        val targetId = UUID.randomUUID().toString()
        val senderId = UUID.randomUUID().toString()

        // Real Android ICU accepts standard emoji reaction.
        val valid =
            JSONObject()
                .put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "reaction",
                            JSONObject()
                                .put("message_id", targetId)
                                .put("target_sender_id", senderId)
                                .put("sequence", 1)
                                .put("emoji", "❤️"),
                        ),
                )
        assertEquals("❤️", ChatFeatures.parse(valid, ChatFeatures.EVENT_BODY).reaction?.emoji)

        // Multi-grapheme / malformed emoji drops fault-tolerantly without throwing.
        val multi =
            JSONObject()
                .put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "reaction",
                            JSONObject()
                                .put("message_id", targetId)
                                .put("target_sender_id", senderId)
                                .put("sequence", 1)
                                .put("emoji", "❤️❤️"),
                        ),
                )
        val dropped = ChatFeatures.parse(multi, ChatFeatures.EVENT_BODY)
        assertNull(dropped.reaction)
        assertTrue(dropped.isNonTimelineEvent)

        // 512x512 JPEG accepted; 513x513 JPEG rejected!
        fun jpegBase64(w: Int, h: Int): String {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 40, baos)
            bmp.recycle()
            return Base64.getEncoder().encodeToString(baos.toByteArray())
        }
        assertNotNull(
            "512x512 JPEG thumbnail must be accepted",
            ChatFeatures.thumbnail(jpegBase64(512, 512)),
        )
        assertNull(
            "513x513 JPEG thumbnail must be rejected",
            ChatFeatures.thumbnail(jpegBase64(513, 513)),
        )
    }

    // --- Finding #5 + #6 (Real arm64-v8a WebRtcVoiceEngine loopback on Pixel 6) ---
    @Test
    fun webRtcVoiceEngineZeroPreAnswerIceLeakFastAnswerRaceAndSymmetricGlareOnPixel6() {
        val caller = WebRtcVoiceEngine(context)
        val callee = WebRtcVoiceEngine(context)
        val callerOfferLatch = CountDownLatch(1)
        val callerOffer = AtomicReference<String?>(null)
        val calleeAnswerLatch = CountDownLatch(1)
        val calleeAnswer = AtomicReference<String?>(null)
        val callerConnected = CountDownLatch(1)
        val calleeConnected = CountDownLatch(1)
        val answered = AtomicBoolean(false)
        val calleePreAnswerIce = CopyOnWriteArrayList<IceCandidatePayload>()
        val calleePostAnswerIce = CopyOnWriteArrayList<IceCandidatePayload>()

        val callerRestartOffer = AtomicReference<String?>(null)
        val calleeRestartOffer = AtomicReference<String?>(null)
        val callerRestartOfferLatch = CountDownLatch(1)
        val calleeRestartOfferLatch = CountDownLatch(1)
        val politeRestartAnswerLatch = CountDownLatch(1)
        val politeRestartAnswer = AtomicReference<String?>(null)
        val anyFailure = AtomicBoolean(false)
        val glarePhase = AtomicBoolean(false)

        val callerListener =
            object : VoiceCallEngineListener {
                override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) {
                    if (!isIceRestart) {
                        callerOffer.set(sdp)
                        callerOfferLatch.countDown()
                    } else {
                        callerRestartOffer.set(sdp)
                        callerRestartOfferLatch.countDown()
                    }
                }

                override fun onLocalAnswerReady(sdp: String) = Unit

                override fun onLocalIceCandidate(candidate: IceCandidatePayload) {
                    callee.addRemoteIceCandidate(candidate)
                }

                override fun onConnectionStateChanged(
                    connected: Boolean,
                    disconnected: Boolean,
                    failed: Boolean,
                ) {
                    if (connected) callerConnected.countDown()
                    if (failed) anyFailure.set(true)
                }

                override fun onRemoteHealthPacket(packet: CallHealthPacket) = Unit

                override fun onRemoteInstantClip(
                    clipId: String,
                    bytes: ByteArray,
                    durationMs: Int,
                    mime: String,
                ) = Unit

                override fun onPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int) =
                    Unit
            }

        val calleeListener =
            object : VoiceCallEngineListener {
                override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) {
                    if (isIceRestart) {
                        calleeRestartOffer.set(sdp)
                        calleeRestartOfferLatch.countDown()
                    }
                }

                override fun onLocalAnswerReady(sdp: String) {
                    if (!glarePhase.get()) {
                        calleeAnswer.set(sdp)
                        calleeAnswerLatch.countDown()
                    } else {
                        politeRestartAnswer.set(sdp)
                        politeRestartAnswerLatch.countDown()
                    }
                }

                override fun onLocalIceCandidate(candidate: IceCandidatePayload) {
                    if (!answered.get()) {
                        calleePreAnswerIce += candidate
                    } else {
                        calleePostAnswerIce += candidate
                        caller.addRemoteIceCandidate(candidate)
                    }
                }

                override fun onConnectionStateChanged(
                    connected: Boolean,
                    disconnected: Boolean,
                    failed: Boolean,
                ) {
                    if (connected) calleeConnected.countDown()
                    if (failed) anyFailure.set(true)
                }

                override fun onRemoteHealthPacket(packet: CallHealthPacket) = Unit

                override fun onRemoteInstantClip(
                    clipId: String,
                    bytes: ByteArray,
                    durationMs: Int,
                    mime: String,
                ) = Unit

                override fun onPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int) =
                    Unit
            }

        try {
            caller.startOutgoingCall(emptyList(), callerListener)
            assertTrue(
                "Caller must generate SDP offer",
                callerOfferLatch.await(15, TimeUnit.SECONDS),
            )
            val offerSdp = requireNotNull(callerOffer.get())

            // Fast-answer race: call answerIncomingCall() IMMEDIATELY after prepareIncomingOffer()
            // while setRemoteDescription(OFFER) is still executing asynchronously!
            callee.prepareIncomingOffer(offerSdp, emptyList(), calleeListener)
            assertTrue(
                "Zero outbound ICE candidates may leak before answerIncomingCall()",
                calleePreAnswerIce.isEmpty(),
            )
            answered.set(true)
            callee.answerIncomingCall()
            assertTrue(
                "Fast-answer race must still emit valid SDP answer without failing",
                calleeAnswerLatch.await(15, TimeUnit.SECONDS),
            )
            val answerSdp = requireNotNull(calleeAnswer.get())
            assertTrue("Answer must negotiate sendrecv audio", answerSdp.contains("a=sendrecv"))
            caller.applyRemoteAnswer(answerSdp)

            assertTrue(
                "Caller DTLS-SRTP loopback must connect",
                callerConnected.await(15, TimeUnit.SECONDS),
            )
            assertTrue(
                "Callee DTLS-SRTP loopback must connect",
                calleeConnected.await(15, TimeUnit.SECONDS),
            )
            assertTrue(
                "Buffered callee ICE candidates must flush post-answer",
                calleePostAnswerIce.isNotEmpty(),
            )

            // Symmetric ICE_RESTART glare (Finding #5): both engines initiate restartIce() at once!
            glarePhase.set(true)
            caller.restartIce()
            callee.restartIce()
            assertTrue(callerRestartOfferLatch.await(15, TimeUnit.SECONDS))
            assertTrue(calleeRestartOfferLatch.await(15, TimeUnit.SECONDS))

            // Impolite caller ignores colliding restart offer; polite callee rolls back & answers!
            caller.applyRemoteIceRestartOffer(
                requireNotNull(calleeRestartOffer.get()),
                polite = false,
            )
            callee.applyRemoteIceRestartOffer(
                requireNotNull(callerRestartOffer.get()),
                polite = true,
            )
            assertTrue(
                "Polite peer must roll back colliding glare offer and emit answer",
                politeRestartAnswerLatch.await(15, TimeUnit.SECONDS),
            )
            val restartAns = requireNotNull(politeRestartAnswer.get())
            caller.applyRemoteAnswer(restartAns)
            // Duplicate / stale ANSWER in STABLE state must be ignored cleanly without failure!
            caller.applyRemoteAnswer(restartAns)
            Thread.sleep(300)
            assertFalse(
                "Glare resolution + stale ANSWER must NEVER fail the call",
                anyFailure.get(),
            )
        } finally {
            caller.close()
            callee.close()
        }
    }

    // --- Finding #7 (Real CallAudioRouter audio focus + CallForegroundService safety) ---
    @Test
    fun callAudioRouterFocusCallbacksAndCallForegroundServiceSafetyOnPixel6() {
        val router = CallAudioRouter(context)
        val lostTransient = AtomicReference<Boolean?>(null)
        val gainedCount = AtomicInteger(0)
        try {
            router.activateForCall(
                onRouteChanged = {},
                onAudioFocusLost = { transient -> lostTransient.set(transient) },
                onAudioFocusGained = { gainedCount.incrementAndGet() },
            )
            router.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertEquals(true, lostTransient.get())
            router.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals(1, gainedCount.get())
            router.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
            assertEquals(false, lostTransient.get())

            // CallForegroundService must handle start & stop safely even without RECORD_AUDIO.
            CallForegroundService.start(context)
            CallForegroundService.stop(context)
        } finally {
            router.release()
        }
    }

    // --- Findings #1, #4, #12, #13 (Real ChatSynchronizer + GroupsSession Loopback on Pixel 6) ---
    @Test
    fun chatSynchronizerAckFirstClockAheadIsolationPrekeyReplenishAndGroupResyncRecoverLeave() =
        runBlocking {
            val root =
                File(context.cacheDir, "r3-sync-group-${UUID.randomUUID()}").apply { mkdirs() }
            val aliceId = UUID.randomUUID()
            val bobId = UUID.randomUUID()
            val carolId = UUID.randomUUID()
            val trustRoot = ECKeyPair.generate()
            val serverPair = ECKeyPair.generate()
            val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
            val prevTrust = VipiTrustRoot.testExtraPublicKeyBase64
            VipiTrustRoot.testExtraPublicKeyBase64 =
                Base64.getEncoder().encodeToString(trustRoot.publicKey.serialize())

            val profiles = ConcurrentHashMap<UUID, ChatProfile>()
            val bundles = ConcurrentHashMap<UUID, JSONObject>()
            val inboxes = ConcurrentHashMap<UUID, CopyOnWriteArrayList<JSONObject>>()
            val aliceCallOrder = CopyOnWriteArrayList<String>()
            val keyUploadsByOwner = ConcurrentHashMap<UUID, AtomicInteger>()
            val remainingKeysByOwner = ConcurrentHashMap<UUID, AtomicInteger>()
            val clockAheadTarget = AtomicReference<UUID?>(null)
            val recoverLeaveHits = CopyOnWriteArrayList<UUID>()
            val groupsById = ConcurrentHashMap<UUID, GroupSnapshot>()
            val groupControls = ConcurrentHashMap<UUID, CopyOnWriteArrayList<JSONObject>>()

            fun transportFor(owner: UUID): ChatTransport =
                object : ChatTransport {
                    override suspend fun request(
                        method: String,
                        path: String,
                        body: JSONObject?,
                        device: DeviceCredential?,
                        query: Map<String, String>,
                    ): JSONObject {
                        if (owner == aliceId) aliceCallOrder += "$method $path"
                        return when {
                            method == "GET" && path == "/v1/me" ->
                                profiles[owner]?.json()?.put("group_protocol_version", 1)
                                    ?: throw ServiceFailure(404, "profile_required")
                            method == "PUT" && path == "/v1/me" -> {
                                val req = requireNotNull(body)
                                val p =
                                    ChatProfile(
                                        owner,
                                        req.getString("username"),
                                        req.getString("display_name"),
                                    )
                                profiles[owner] = p
                                p.json().put("group_protocol_version", 1)
                            }
                            method == "POST" && path == "/v1/devices" ->
                                JSONObject()
                                    .put("id", requireNotNull(body).getString("device_id"))
                                    .put("active", true)
                            method == "PUT" && path == "/v1/keys" -> {
                                val req = requireNotNull(body)
                                keyUploadsByOwner
                                    .computeIfAbsent(owner) { AtomicInteger(0) }
                                    .incrementAndGet()
                                val count = req.optJSONArray("one_time")?.length() ?: 0
                                val rem =
                                    remainingKeysByOwner.computeIfAbsent(owner) { AtomicInteger(0) }
                                if (count > 0) rem.set(count)
                                bundles[owner] =
                                    JSONObject(req.toString())
                                        .put("user_id", owner.toString())
                                        .put("device_id", requireNotNull(device).id.toString())
                                        .put("signal_device_id", 1)
                                JSONObject()
                                    .put("revision", req.getInt("revision"))
                                    .put("remaining", rem.get())
                            }
                            method == "GET" && path == "/v1/keys" ->
                                JSONObject()
                                    .put("revision", if (bundles.containsKey(owner)) 1 else 0)
                                    .put("remaining", remainingKeysByOwner[owner]?.get() ?: 0)
                            method == "POST" &&
                                path.startsWith("/v1/people/") &&
                                path.endsWith("/keys") -> {
                                val target =
                                    UUID.fromString(
                                        path.removePrefix("/v1/people/").removeSuffix("/keys")
                                    )
                                val b = requireNotNull(bundles[target])
                                JSONObject(b.toString())
                                    .put("request_id", requireNotNull(body).getString("request_id"))
                                    .put("one_time", b.getJSONArray("one_time").getJSONObject(0))
                            }
                            method == "GET" && path == "/v1/sender-certificate" -> {
                                val b = requireNotNull(bundles[owner])
                                val nowMs = System.currentTimeMillis()
                                val exp = nowMs + 86_400_000L
                                val cert =
                                    issueCert(
                                        serverCert,
                                        serverPair,
                                        owner,
                                        b.getString("identity_key"),
                                        exp,
                                    )
                                JSONObject()
                                    .put("certificate", Base64.getEncoder().encodeToString(cert))
                                    .put("expires_ms", exp)
                                    .put("server_now_ms", nowMs)
                            }
                            method == "POST" && path == "/v1/chat-features" ->
                                JSONObject().put("chat_features_version", 1)
                            method == "GET" &&
                                path.startsWith("/v1/people/") &&
                                path.endsWith("/chat-features") -> {
                                val target =
                                    UUID.fromString(
                                        path
                                            .removePrefix("/v1/people/")
                                            .removeSuffix("/chat-features")
                                    )
                                JSONObject()
                                    .put("version", 1)
                                    .put(
                                        "device_id",
                                        bundles[target]?.getString("device_id") ?: JSONObject.NULL,
                                    )
                            }
                            method == "GET" && path.startsWith("/v1/people/") -> {
                                val target = UUID.fromString(path.removePrefix("/v1/people/"))
                                requireNotNull(profiles[target]).json()
                            }
                            method == "POST" && path == "/v1/messages" -> {
                                val req = requireNotNull(body)
                                val recipient = UUID.fromString(req.getString("recipient_id"))
                                if (recipient == clockAheadTarget.get()) {
                                    throw ServiceFailure(400, "clock_ahead")
                                }
                                val wire =
                                    JSONObject()
                                        .put("id", req.getString("id"))
                                        .put(
                                            "recipient_device_id",
                                            req.optString(
                                                "recipient_device_id",
                                                bundles[recipient]?.getString("device_id") ?: "",
                                            ),
                                        )
                                        .put("created_at", req.getString("created_at"))
                                        .put("accepted_at_ms", System.currentTimeMillis())
                                        .put("cipher_type", req.getInt("cipher_type"))
                                        .put("ciphertext", req.getString("ciphertext"))
                                inboxes
                                    .computeIfAbsent(recipient) { CopyOnWriteArrayList() }
                                    .add(wire)
                                JSONObject().put("state", "accepted")
                            }
                            method == "GET" && path == "/v1/messages/pending" -> {
                                val items = inboxes[owner].orEmpty()
                                JSONObject().put("messages", JSONArray(items))
                            }
                            method == "POST" &&
                                path.startsWith("/v1/messages/") &&
                                path.endsWith("/receipt") -> {
                                val ackId =
                                    path.removePrefix("/v1/messages/").removeSuffix("/receipt")
                                inboxes[owner]?.removeIf { it.getString("id") == ackId }
                                JSONObject().put("state", "delivered")
                            }
                            method == "GET" && path == "/v1/messages/status" ->
                                JSONObject().put("statuses", JSONArray())
                            method == "GET" && path == "/v1/blocks" ->
                                JSONObject().put("blocked", JSONArray())
                            method == "GET" && path == "/v1/groups" ->
                                JSONObject()
                                    .put(
                                        "groups",
                                        JSONArray(
                                            groupsById.values
                                                .filter { g -> g.members.any { it.id == owner } }
                                                .map { it.json() }
                                        ),
                                    )
                                    .put("invitations", JSONArray())
                            method == "GET" &&
                                path.startsWith("/v1/groups/") &&
                                !path.endsWith("/pending") -> {
                                val gid = UUID.fromString(path.removePrefix("/v1/groups/"))
                                requireNotNull(groupsById[gid]).json()
                            }
                            method == "POST" &&
                                path.startsWith("/v1/groups/") &&
                                path.endsWith("/controls") -> {
                                val gid =
                                    UUID.fromString(
                                        path.removePrefix("/v1/groups/").removeSuffix("/controls")
                                    )
                                val req = requireNotNull(body)
                                val ctrlId = req.getString("id")
                                val epoch = req.getInt("epoch")
                                val createdAt =
                                    req.optString("created_at", Instant.now().toString())
                                val envs = req.getJSONArray("envelopes")
                                val deliveries = JSONArray()
                                for (i in 0 until envs.length()) {
                                    val e = envs.getJSONObject(i)
                                    val envId = e.getString("id")
                                    val recip = UUID.fromString(e.getString("recipient_id"))
                                    val item =
                                        JSONObject()
                                            .put("id", envId)
                                            .put("sender_id", owner.toString())
                                            .put(
                                                "sender_device_id",
                                                requireNotNull(device).id.toString(),
                                            )
                                            .put(
                                                "recipient_device_id",
                                                e.getString("recipient_device_id"),
                                            )
                                            .put("created_at", createdAt)
                                            .put("cipher_type", e.getInt("cipher_type"))
                                            .put("ciphertext", e.getString("ciphertext"))
                                            .put("group_id", gid.toString())
                                            .put("group_epoch", epoch)
                                            .put("group_message_id", ctrlId)
                                            .put("group_kind", "control")
                                    inboxes
                                        .computeIfAbsent(recip) { CopyOnWriteArrayList() }
                                        .add(item)
                                    deliveries.put(
                                        JSONObject().put("id", envId).put("state", "accepted")
                                    )
                                }
                                JSONObject()
                                    .put("admitted", true)
                                    .put("id", ctrlId)
                                    .put("group_id", gid.toString())
                                    .put("epoch", epoch)
                                    .put("deliveries", deliveries)
                            }
                            method == "POST" &&
                                path.startsWith("/v1/groups/") &&
                                path.endsWith("/recover-leave") -> {
                                val gid =
                                    UUID.fromString(
                                        path
                                            .removePrefix("/v1/groups/")
                                            .removeSuffix("/recover-leave")
                                    )
                                recoverLeaveHits += gid
                                groupsById.computeIfPresent(gid) { _, snap ->
                                    snap.copy(members = snap.members.filterNot { it.id == owner })
                                }
                                JSONObject().put("left", true)
                            }
                            else -> JSONObject()
                        }
                    }
                }

            var alice: ChatSession? = null
            var bob: ChatSession? = null
            var carol: ChatSession? = null
            try {
                withContext(Dispatchers.Main) {
                    val aliceSession =
                        ChatSession(
                            isolatedContext(root, "alice"),
                            transportFor(aliceId),
                            aliceId.toString(),
                        )
                    val bobSession =
                        ChatSession(
                            isolatedContext(root, "bob"),
                            transportFor(bobId),
                            bobId.toString(),
                        )
                    val carolSession =
                        ChatSession(
                            isolatedContext(root, "carol"),
                            transportFor(carolId),
                            carolId.toString(),
                        )
                    alice = aliceSession
                    bob = bobSession
                    carol = carolSession

                    aliceSession.start()
                    aliceSession.createProfile("alice_r3", "Alice")
                    bobSession.start()
                    bobSession.createProfile("bob_r3", "Bob")
                    carolSession.start()
                    carolSession.createProfile("carol_r3", "Carol")

                    // Finding #1 (ACK before inbox drain) + Finding #12 (clock_ahead isolation) +
                    // Finding #13 (prekey replenishment when remaining < 10):
                    val aliceVault = requireNotNull(aliceSession.streakVault)
                    val preSeededReceiptId = UUID.randomUUID()
                    aliceVault.transaction {
                        aliceVault.put("receipt", preSeededReceiptId.toString(), byteArrayOf(1))
                    }
                    // Simulate prekey inventory dropping to 3 on server, and force immediate check!
                    remainingKeysByOwner[aliceId]!!.set(3)
                    aliceSession.nextKeyInventoryCheckMonoMs = 0L
                    val uploadsBefore = keyUploadsByOwner[aliceId]!!.get()

                    // Queue message to Bob (will hit HTTP 400 clock_ahead) AND message to Carol
                    // (must still deliver without head-of-line freeze!).
                    clockAheadTarget.set(bobId)
                    aliceSession.send("Clock-skewed to Bob", bobId)
                    aliceSession.send("Healthy to Carol", carolId)

                    aliceCallOrder.clear()
                    aliceSession.synchronize()

                    val ackIdx =
                        aliceCallOrder.indexOf("POST /v1/messages/$preSeededReceiptId/receipt")
                    val drainIdx = aliceCallOrder.indexOf("GET /v1/messages/pending")
                    assertTrue(
                        "Direct receipt ACK must execute BEFORE GET /v1/messages/pending ($aliceCallOrder)",
                        ackIdx in 0 until drainIdx,
                    )
                    assertTrue(
                        "Peer Carol MUST still receive message despite Bob hitting clock_ahead",
                        inboxes[carolId].orEmpty().isNotEmpty(),
                    )
                    assertTrue(
                        "Low prekey inventory (remaining=3) must automatically trigger PUT /v1/keys",
                        keyUploadsByOwner[aliceId]!!.get() > uploadsBefore,
                    )

                    // Finding #4: Group reinstall recovery via sendResyncToMember + recover-leave!
                    clockAheadTarget.set(null)
                    val groupId = UUID.randomUUID()
                    val titleKey = GroupTitleCrypto.newKey()
                    val encTitle = GroupTitleCrypto.encrypt("Recovery Squad", titleKey)
                    val snapshot =
                        GroupSnapshot(
                            id = groupId,
                            title = "",
                            epoch = 2,
                            state = "active",
                            members =
                                listOf(
                                    GroupMember(
                                        aliceId,
                                        "Alice",
                                        "alice_r3",
                                        GroupRole.OWNER,
                                        1,
                                        UUID.fromString(bundles[aliceId]!!.getString("device_id")),
                                    ),
                                    GroupMember(
                                        bobId,
                                        "Bob",
                                        "bob_r3",
                                        GroupRole.MEMBER,
                                        1,
                                        UUID.fromString(bundles[bobId]!!.getString("device_id")),
                                    ),
                                    GroupMember(
                                        carolId,
                                        "Carol",
                                        "carol_r3",
                                        GroupRole.MEMBER,
                                        1,
                                        UUID.fromString(bundles[carolId]!!.getString("device_id")),
                                    ),
                                ),
                            invitations = emptyList(),
                            encryptedTitle = encTitle,
                        )
                    groupsById[groupId] = snapshot

                    // Seed Alice as already-approved group owner (revision 2) with titleKey; Bob
                    // and Carol are reinstalled (group-approved == null)!
                    val aliceGroups = requireNotNull(aliceSession.groups)
                    val bobGroups = requireNotNull(bobSession.groups)
                    val carolGroups = requireNotNull(carolSession.groups)
                    val approvedRoster =
                        listOf(
                            GroupApprovedPerson(aliceId, GroupRole.OWNER),
                            GroupApprovedPerson(bobId, GroupRole.MEMBER),
                            GroupApprovedPerson(carolId, GroupRole.MEMBER),
                        )
                    aliceVault.transaction {
                        val rosterJson =
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("revision", 2)
                                .put("members", JSONArray(approvedRoster.map { it.json() }))
                                .toString()
                                .toByteArray()
                        aliceVault.put("group-approved", groupId.toString(), rosterJson)
                        aliceVault.put("group-approved-history", "$groupId/2", rosterJson)
                        GroupTitleCrypto.saveKeyInTransaction(titleKey, 2, groupId, aliceVault)
                    }
                    aliceGroups.synchronize()
                    bobGroups.synchronize()
                    carolGroups.synchronize()

                    // Alice sends authenticated RESYNC control to reinstalled Bob!
                    val resyncSent = aliceGroups.sendResyncToMember(groupId, bobId)
                    assertTrue(
                        "Alice sendResyncToMember must succeed (notice=${aliceGroups.notice}, calls=$aliceCallOrder)",
                        resyncSent,
                    )
                    // Bob drains pending inbox: because reinstalled Bob has not yet pinned Alice's
                    // identity, the RESYNC control is safely held until Bob establishes Alice's
                    // Signal identity; once pinned, retryHeld unlocks it for bootstrap review!
                    bobSession.synchronize()
                    assertTrue(
                        "Reinstalled Bob without pinned Alice identity must hold RESYNC control",
                        bobGroups.heldControls(groupId).isNotEmpty(),
                    )
                    bobSession.send("Hey Alice, please resync me", aliceId)
                    bobSession.synchronize()
                    bobGroups.retryHeld(groupId)
                    val bobPending = bobGroups.pendingApprovals(groupId).firstOrNull()
                    assertNotNull(
                        "Reinstalled Bob must receive Alice's RESYNC control",
                        bobPending,
                    )
                    assertTrue(
                        "canBootstrap must accept RESYNC control for reinstalled member",
                        bobGroups.canBootstrap(bobPending!!),
                    )
                    bobGroups.confirmBootstrap(bobPending)
                    val bobVault = requireNotNull(bobSession.streakVault)
                    assertNotNull(
                        "confirmBootstrap on RESYNC must restore group-approved",
                        GroupsMembership(bobVault).current(groupId),
                    )
                    assertArrayEquals(
                        "confirmBootstrap on RESYNC must restore group-title-key",
                        titleKey,
                        GroupTitleCrypto.loadRecord(groupId, bobVault)?.key,
                    )

                    // Unbootstrapped reinstalled Carol calls leave() -> invokes POST
                    // /recover-leave!
                    val carolVault = requireNotNull(carolSession.streakVault)
                    assertNull(GroupsMembership(carolVault).current(groupId))
                    val carolSnap = requireNotNull(carolGroups.group(groupId))
                    assertTrue(
                        "Unbootstrapped member leave() must succeed via recover-leave",
                        carolGroups.leave(carolSnap),
                    )
                    assertTrue(
                        "Server must receive POST /v1/groups/{id}/recover-leave",
                        groupId in recoverLeaveHits,
                    )
                }
            } finally {
                VipiTrustRoot.testExtraPublicKeyBase64 = prevTrust
                withContext(Dispatchers.Main) {
                    alice?.close()
                    bob?.close()
                    carol?.close()
                }
                for (id in listOf(aliceId, bobId, carolId)) {
                    runCatching {
                        KeyStore.getInstance("AndroidKeyStore").apply {
                            load(null)
                            deleteEntry("co.fallsoft.vipi.messages.$id")
                        }
                    }
                }
                root.deleteRecursively()
            }
        }
}
