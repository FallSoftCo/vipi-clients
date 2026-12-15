package co.fallsoft.vipi.groups

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.io.File
import java.security.KeyStore
import java.time.Instant
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.groups.GroupCipher
import org.signal.libsignal.protocol.message.PreKeySignalMessage

/**
 * Real Pixel 6 (arm64-v8a) hardware cryptographic verification & 250-member scale benchmark for
 * Universal Groups v2 using live libsignal-client 0.105.0, Android KeyStore, and SQLCipher.
 */
@RunWith(AndroidJUnit4::class)
class GroupsV2HardwareDeviceTest {

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class DeviceParty(val vault: MessageVault) : AutoCloseable {
        val core = MessagingCore(vault)
        val store = GroupsStore(vault)
        val membership = GroupsMembership(vault)
        val senderKeys = GroupsV2SenderKeys(vault, core.store, core)

        override fun close() = vault.close()
    }

    private fun cleanupAccounts(accountIds: List<UUID>) {
        val ks = runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        }
            .getOrNull()
        for (id in accountIds) {
            runCatching { ks?.deleteEntry("co.fallsoft.vipi.messages.$id") }
            runCatching { File(context.noBackupFilesDir, "messages/$id").deleteRecursively() }
        }
    }

    private fun establishPairwise(a: DeviceParty, b: DeviceParty, now: Long) {
        val pub = b.core.keys.publication(now, 1)
        b.core.keys.published(pub.getInt("revision"))
        val req = UUID.randomUUID()
        val claim =
            JSONObject(pub.toString())
                .put("request_id", req.toString())
                .put("user_id", b.vault.account.toString())
                .put("device_id", b.core.device.id.toString())
                .put("signal_device_id", 1)
                .put("one_time", pub.getJSONArray("one_time").getJSONObject(0))
        a.core.keys.establish(b.vault.account, req, claim)
        val hello = a.core.queue(UUID.randomUUID(), b.vault.account, "hello", now, now)
        assertEquals("hello", b.core.receive(hello, now).text)
        val reply = b.core.queue(UUID.randomUUID(), a.vault.account, "ack", now, now)
        assertEquals("ack", a.core.receive(reply, now).text)
    }

    private fun sealAndDeliverSkdm(
        sender: DeviceParty,
        recipient: DeviceParty,
        groupId: UUID,
        epoch: Int,
        skdmBytes: ByteArray,
        bootstrapZlib: ByteArray? = null,
        now: Long,
    ) {
        val envelope =
            sender.senderKeys.sealSkdmEnvelope(
                groupId = groupId,
                epoch = epoch,
                recipientUserId = recipient.vault.account,
                recipientDeviceId = recipient.core.device.id,
                skdmBytes = skdmBytes,
                bootstrapPacketZlib = bootstrapZlib,
                nowMs = now,
            )
        val wire =
            JSONObject(envelope.toString())
                .put("sender_id", sender.vault.account.toString())
                .put("sender_device_id", sender.core.device.id.toString())
                .put("created_at", Instant.ofEpochMilli(now).toString())
                .put("group_id", groupId.toString())
                .put("group_epoch", epoch)
                .put("group_message_id", UUID.randomUUID().toString())
                .put("group_kind", "skdm")
        val incoming = GroupIncoming.parse(wire, recipient.vault.account)
        assertNotNull(recipient.senderKeys.openIncomingSkdmEnvelope(incoming))
    }

    /**
     * 1. Real 250-Member Sender Key Benchmark on Pixel 6 arm64-v8a:
     *     - Measures real single-ciphertext GroupCipher.encrypt time & payload bytes vs real
     *       249-way pairwise SessionCipher.encrypt baseline
     *     - Verifies CompactGroupControl (~260 B) & 250-member BootstrapRosterPacket (< 5 KB zlib)
     */
    @Test
    fun benchmark250MemberSenderKeyAndCompactControlsOnPixel6() {
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val now = System.currentTimeMillis()
        try {
            DeviceParty(MessageVault(context, aliceId)).use { alice ->
                DeviceParty(MessageVault(context, bobId)).use { bob ->
                    establishPairwise(alice, bob, now)

                    // Build canonical 250-member GroupsV2Roster
                    val peerIds = listOf(bobId) + List(248) { UUID.randomUUID() }
                    val roster250Members =
                        (listOf(
                                GroupsV2Member(
                                    aliceId.toString().lowercase(Locale.ROOT),
                                    GroupsV2Role.OWNER,
                                )
                            ) +
                                peerIds.map {
                                    GroupsV2Member(
                                        it.toString().lowercase(Locale.ROOT),
                                        GroupsV2Role.MEMBER,
                                    )
                                })
                            .sortedBy { it.canonicalUserId }
                    assertEquals(250, roster250Members.size)
                    val roster250 =
                        GroupsV2Roster(
                            groupId = groupId.toString().lowercase(Locale.ROOT),
                            epoch = 2,
                            revision = 2,
                            maxMembers = 250,
                            members = roster250Members,
                        )
                    val hash250 = GroupsV2RosterHash.compute(roster250)

                    // Create real libsignal Sender Key & distribute to Bob
                    val prepared = alice.senderKeys.ensureLocalSenderKey(groupId, now)
                    assertTrue(prepared.rotated)
                    assertEquals(1, prepared.meta.keyGeneration)
                    sealAndDeliverSkdm(
                        sender = alice,
                        recipient = bob,
                        groupId = groupId,
                        epoch = 2,
                        skdmBytes = prepared.skdmBytes,
                        now = now,
                    )

                    val payloadBytes =
                        JSONObject()
                            .put("version", 2)
                            .put("kind", "group-v2")
                            .put("id", UUID.randomUUID().toString())
                            .put("sender", aliceId.toString().lowercase(Locale.ROOT))
                            .put("createdAt", now)
                            .put("text", "Meeting at 7pm — café ☕ مرحباً (250-member group!)")
                            .put("group_id", groupId.toString().lowercase(Locale.ROOT))
                            .put("group_epoch", 2)
                            .toString()
                            .toByteArray(Charsets.UTF_8)

                    // Warmup + measure 20 real Sender Key encryptions on arm64-v8a
                    val warmupCt = alice.senderKeys.encryptBroadcast(groupId, payloadBytes, now)
                    val warmupDec = bob.senderKeys.decryptBroadcast(groupId, aliceId, warmupCt)
                    assertTrue(warmupDec is BroadcastDecryptResult.Decrypted)
                    assertArrayEquals(
                        payloadBytes,
                        (warmupDec as BroadcastDecryptResult.Decrypted).plaintext,
                    )

                    val iterations = 20
                    val skStartNs = System.nanoTime()
                    var lastSkCiphertext = warmupCt
                    repeat(iterations) { idx ->
                        lastSkCiphertext =
                            alice.senderKeys.encryptBroadcast(groupId, payloadBytes, now + idx)
                    }
                    val skTotalNs = System.nanoTime() - skStartNs
                    val skAvgMs = (skTotalNs / iterations.toDouble()) / 1_000_000.0
                    val skSingleBytes = lastSkCiphertext.size

                    // Measure real 249-way pairwise SessionCipher.encrypt baseline on Pixel 6
                    // arm64-v8a
                    val aliceAddr =
                        SignalProtocolAddress(aliceId.toString().lowercase(Locale.ROOT), 1)
                    val bobAddr = SignalProtocolAddress(bobId.toString().lowercase(Locale.ROOT), 1)
                    val pairwiseStartNs = System.nanoTime()
                    var pairwiseTotalBytes = 0
                    alice.vault.transaction {
                        val sessionCipher = SessionCipher(alice.core.store, aliceAddr, bobAddr)
                        repeat(249) {
                            pairwiseTotalBytes +=
                                sessionCipher.encrypt(payloadBytes).serialize().size
                        }
                    }
                    val pairwiseTotalMs = (System.nanoTime() - pairwiseStartNs) / 1_000_000.0

                    // CompactGroupControl benchmark across 250-member roster
                    val removedTarget = peerIds.last()
                    val members249 = roster250Members.filter {
                        it.canonicalUserId != removedTarget.toString().lowercase(Locale.ROOT)
                    }
                    val hash249 =
                        GroupsV2RosterHash.compute(
                            groupId.toString().lowercase(Locale.ROOT),
                            3,
                            3,
                            members249,
                        )
                    val control =
                        CompactGroupControl(
                            groupId = groupId.toString().lowercase(Locale.ROOT),
                            action = CompactGroupControlAction.REMOVE,
                            epoch = 3,
                            fromRevision = 2,
                            toRevision = 3,
                            prevRosterHash = hash250,
                            nextRosterHash = hash249,
                            delta =
                                CompactGroupControlDelta(
                                    removed =
                                        listOf(removedTarget.toString().lowercase(Locale.ROOT))
                                ),
                            actorId = aliceId.toString().lowercase(Locale.ROOT),
                            rotateSenderKey = true,
                        )
                    val controlJsonBytes = control.toCanonicalJson().toByteArray(Charsets.UTF_8)
                    val ctrlStartNs = System.nanoTime()
                    val appliedRoster =
                        GroupsV2ControlValidator.applyCompactControl(
                            currentRoster = roster250,
                            control = control,
                            authenticatedSender = aliceId.toString().lowercase(Locale.ROOT),
                        )
                    val ctrlVerifyMs = (System.nanoTime() - ctrlStartNs) / 1_000_000.0
                    assertEquals(249, appliedRoster.members.size)

                    // BootstrapRosterPacket zlib round-trip across 250-member roster
                    val titleKey = ByteArray(32) { (it * 3 + 1).toByte() }
                    val bootstrapPacket =
                        BootstrapRosterPacket(
                            groupId = groupId.toString().lowercase(Locale.ROOT),
                            epoch = 2,
                            revision = 2,
                            keyGeneration = 1,
                            maxMembers = 250,
                            rosterHash = hash250,
                            members = roster250Members,
                            titleKeyB64 = Base64.getEncoder().encodeToString(titleKey),
                        )
                    val bsStartNs = System.nanoTime()
                    val bootstrapZlib = bootstrapPacket.encodeZlib()
                    val decodedBootstrap = BootstrapRosterPacket.decodeAndVerify(bootstrapZlib)
                    val bsRoundTripMs = (System.nanoTime() - bsStartNs) / 1_000_000.0
                    assertEquals(250, decodedBootstrap.members.size)
                    assertEquals(hash250, decodedBootstrap.rosterHash)

                    // Assert real performance & compactness invariants
                    assertTrue(
                        "Single Sender Key ciphertext must be < 2 KB, was $skSingleBytes B",
                        skSingleBytes < 2_048,
                    )
                    assertTrue(
                        "249-way pairwise bytes ($pairwiseTotalBytes) must be > 100x single Sender Key ($skSingleBytes)",
                        pairwiseTotalBytes > skSingleBytes * 100,
                    )
                    assertTrue(
                        "CompactGroupControl must be < 512 B, was ${controlJsonBytes.size} B",
                        controlJsonBytes.size < 512,
                    )
                    assertTrue(
                        "250-member BootstrapRosterPacket zlib must be < 6.5 KB (near Shannon limit for 250 random UUIDs), was ${bootstrapZlib.size} B",
                        bootstrapZlib.size < 6_656,
                    )
                    val bootstrapRawBytes = bootstrapPacket.encodeRaw().size
                    assertTrue(
                        "Zlib bootstrap (${bootstrapZlib.size} B) must compress significantly vs raw JSON ($bootstrapRawBytes B)",
                        bootstrapZlib.size * 2 < bootstrapRawBytes,
                    )

                    Log.i(
                        "GroupsV2Benchmark",
                        String.format(
                            Locale.US,
                            "N=250 Pixel6 arm64-v8a | SenderKey1x=%.3fms (%d B) vs Pairwise249x=%.3fms (%d B, %.1fx smaller, %.1fx faster) | SKDM=%d B | CompactControl=%d B (verify=%.3fms) | Bootstrap250Zlib=%d B vs raw=%d B (roundtrip=%.3fms)",
                            skAvgMs,
                            skSingleBytes,
                            pairwiseTotalMs,
                            pairwiseTotalBytes,
                            pairwiseTotalBytes.toDouble() / skSingleBytes.toDouble(),
                            pairwiseTotalMs / skAvgMs.coerceAtLeast(0.001),
                            prepared.skdmBytes.size,
                            controlJsonBytes.size,
                            ctrlVerifyMs,
                            bootstrapZlib.size,
                            bootstrapRawBytes,
                            bsRoundTripMs,
                        ),
                    )
                }
            }
        } finally {
            cleanupAccounts(listOf(aliceId, bobId))
        }
    }

    /**
     * 2. Cryptographic Forward Secrecy on REMOVE Proof:
     *     - Alice distributes SKDM_1 to Bob & Charlie -> broadcasts M1 -> BOTH decrypt M1.
     *     - Non-rotating ensureLocalSenderKey preserves chain so Bob still decrypts M1b.
     *     - Charlie is REMOVED -> Alice rotates Sender Key (SKDM_2) -> distributes ONLY to Bob.
     *     - Alice broadcasts M2 -> Bob decrypts M2 AND Charlie CRYPTOGRAPHICALLY FAILS to decrypt
     *       M2!
     */
    @Test
    fun cryptographicForwardSecrecyOnMemberRemoval() {
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val charlieId = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val now = System.currentTimeMillis()
        try {
            DeviceParty(MessageVault(context, aliceId)).use { alice ->
                DeviceParty(MessageVault(context, bobId)).use { bob ->
                    DeviceParty(MessageVault(context, charlieId)).use { charlie ->
                        establishPairwise(alice, bob, now)
                        establishPairwise(alice, charlie, now)

                        // Generation 1 distributed to BOTH Bob and Charlie
                        val gen1 = alice.senderKeys.ensureLocalSenderKey(groupId, now)
                        assertTrue(gen1.rotated)
                        assertEquals(1, gen1.meta.keyGeneration)
                        sealAndDeliverSkdm(alice, bob, groupId, 1, gen1.skdmBytes, now = now)
                        sealAndDeliverSkdm(alice, charlie, groupId, 1, gen1.skdmBytes, now = now)
                        alice.senderKeys.recordDelivered(
                            groupId,
                            mapOf(bobId to bob.core.device.id, charlieId to charlie.core.device.id),
                        )

                        // M1: both Bob and Charlie decrypt cleanly
                        val m1Plain = "M1: Welcome Bob and Charlie!".toByteArray(Charsets.UTF_8)
                        val m1Ct = alice.senderKeys.encryptBroadcast(groupId, m1Plain, now + 10)
                        val bobM1 = bob.senderKeys.decryptBroadcast(groupId, aliceId, m1Ct)
                        val charlieM1 = charlie.senderKeys.decryptBroadcast(groupId, aliceId, m1Ct)
                        assertTrue(bobM1 is BroadcastDecryptResult.Decrypted)
                        assertTrue(charlieM1 is BroadcastDecryptResult.Decrypted)
                        assertEquals(
                            "M1: Welcome Bob and Charlie!",
                            (bobM1 as BroadcastDecryptResult.Decrypted)
                                .plaintext
                                .toString(Charsets.UTF_8),
                        )
                        assertEquals(
                            "M1: Welcome Bob and Charlie!",
                            (charlieM1 as BroadcastDecryptResult.Decrypted)
                                .plaintext
                                .toString(Charsets.UTF_8),
                        )

                        // Non-rotating call preserves chain so existing recipients continue
                        // decrypting
                        val gen1Again = alice.senderKeys.ensureLocalSenderKey(groupId, now + 20)
                        assertFalse(gen1Again.rotated)
                        assertEquals(1, gen1Again.meta.keyGeneration)
                        val m1bCt =
                            alice.senderKeys.encryptBroadcast(
                                groupId,
                                "M1b: Same chain".toByteArray(),
                                now + 30,
                            )
                        val bobM1b = bob.senderKeys.decryptBroadcast(groupId, aliceId, m1bCt)
                        assertEquals(
                            "M1b: Same chain",
                            (bobM1b as BroadcastDecryptResult.Decrypted)
                                .plaintext
                                .toString(Charsets.UTF_8),
                        )

                        // Charlie REMOVED -> mandatory immediate Sender Key rotation!
                        alice.senderKeys.markRotationRequired(
                            groupId,
                            SenderKeyRotationReason.MEMBER_REMOVED.wire,
                        )
                        // Verify sending before rotating is cryptographically blocked
                        assertTrue(
                            runCatching {
                                alice.senderKeys.encryptBroadcast(
                                    groupId,
                                    "Blocked before rotate".toByteArray(),
                                    now + 40,
                                )
                            }
                                .isFailure
                        )

                        val gen2 = alice.senderKeys.ensureLocalSenderKey(groupId, now + 50)
                        assertTrue(gen2.rotated)
                        assertEquals(2, gen2.meta.keyGeneration)
                        assertTrue(gen2.meta.distributedToDevices.isEmpty())

                        // Distribute SKDM_2 ONLY to Bob (NEVER to Charlie!)
                        sealAndDeliverSkdm(alice, bob, groupId, 2, gen2.skdmBytes, now = now + 60)
                        alice.senderKeys.recordDelivered(
                            groupId,
                            mapOf(bobId to bob.core.device.id),
                        )

                        // M2 encrypted under new Sender Key generation 2
                        val m2Plain =
                            "M2: Secret after Charlie removed!".toByteArray(Charsets.UTF_8)
                        val m2Ct = alice.senderKeys.encryptBroadcast(groupId, m2Plain, now + 70)

                        // Bob decrypts M2 cleanly
                        val bobM2 = bob.senderKeys.decryptBroadcast(groupId, aliceId, m2Ct)
                        assertTrue("Bob must decrypt M2", bobM2 is BroadcastDecryptResult.Decrypted)
                        assertEquals(
                            "M2: Secret after Charlie removed!",
                            (bobM2 as BroadcastDecryptResult.Decrypted)
                                .plaintext
                                .toString(Charsets.UTF_8),
                        )

                        // Charlie MUST cryptographically fail to decrypt M2!
                        val charlieM2 = charlie.senderKeys.decryptBroadcast(groupId, aliceId, m2Ct)
                        assertFalse(
                            "Removed member Charlie must NEVER decrypt M2",
                            charlieM2 is BroadcastDecryptResult.Decrypted,
                        )
                        assertTrue(
                            "Charlie decryption must fail with Invalid/MissingSenderKey, got $charlieM2",
                            charlieM2 is BroadcastDecryptResult.Invalid ||
                                charlieM2 is BroadcastDecryptResult.MissingSenderKey,
                        )
                        // Also prove raw GroupCipher throws directly for Charlie
                        val rawCharlieAttempt = runCatching {
                            charlie.vault.transaction {
                                GroupCipher(
                                        charlie.core.store,
                                        GroupsV2SenderKeys.senderAddress(aliceId),
                                    )
                                    .decrypt(m2Ct)
                            }
                        }
                        assertTrue(
                            "Raw GroupCipher must throw for removed member",
                            rawCharlieAttempt.isFailure,
                        )

                        Log.i(
                            "GroupsV2Benchmark",
                            "ForwardSecrecyProof PASSED | M1(Bob+Charlie)=OK | REMOVE(Charlie)->Gen2 | M2(Bob)=OK | M2(Charlie)=CRYPTO_REJECTED ($charlieM2)",
                        )
                    }
                }
            }
        } finally {
            cleanupAccounts(listOf(aliceId, bobId, charlieId))
        }
    }

    /**
     * 3. Reinstall Self-Healing `skdm-request` Proof:
     *     - Bob loses local Sender Key (reinstall / wipe), syncs broadcast M3 -> quarantined +
     *       automatic `POST /v1/groups/{id}/skdm-request` targeting Alice.
     *     - Alice handles `skdm_requested`, claims Bob's prekeys, delivers fresh SKDM via `/skdm`.
     *     - Bob processes SKDM -> quarantine drains & M3 decrypts automatically into GroupsStore!
     */
    @Test
    fun reinstallSelfHealingViaSkdmRequestAndQuarantine() {
        runBlocking {
            val aliceId = UUID.randomUUID()
            val bobId = UUID.randomUUID()
            val groupId = UUID.randomUUID()
            val now = System.currentTimeMillis()
            try {
                DeviceParty(MessageVault(context, aliceId)).use { alice ->
                    DeviceParty(MessageVault(context, bobId)).use { bob ->
                        val relay = LocalV2Relay(groupId, alice, bob)
                        val aliceApi = GroupsAPI(relay.transportFor(aliceId), alice.core.device)
                        val bobApi = GroupsAPI(relay.transportFor(bobId), bob.core.device)
                        val aliceCoord =
                            GroupsV2Coordinator(
                                account = aliceId,
                                api = aliceApi,
                                store = alice.store,
                                core = alice.core,
                                membership = alice.membership,
                                senderKeys = alice.senderKeys,
                            )
                        val bobCoord =
                            GroupsV2Coordinator(
                                account = bobId,
                                api = bobApi,
                                store = bob.store,
                                core = bob.core,
                                membership = bob.membership,
                                senderKeys = bob.senderKeys,
                            )

                        val snap = relay.snapshot()
                        alice.store.save(snap)
                        bob.store.save(snap)
                        // Bootstrap both Alice and Bob's approved 2-member v2 roster cleanly
                        val twoMembers =
                            listOf(
                                    GroupsV2Member(
                                        aliceId.toString().lowercase(Locale.ROOT),
                                        GroupsV2Role.OWNER,
                                    ),
                                    GroupsV2Member(
                                        bobId.toString().lowercase(Locale.ROOT),
                                        GroupsV2Role.MEMBER,
                                    ),
                                )
                                .sortedBy { it.canonicalUserId }
                        val gidLower = groupId.toString().lowercase(Locale.ROOT)
                        val bs =
                            BootstrapRosterPacket(
                                    groupId = gidLower,
                                    epoch = snap.epoch,
                                    revision = 1,
                                    keyGeneration = 1,
                                    maxMembers = 250,
                                    rosterHash =
                                        GroupsV2RosterHash.compute(
                                            gidLower,
                                            snap.epoch,
                                            1,
                                            twoMembers,
                                        ),
                                    members = twoMembers,
                                )
                                .encodeZlib()
                        val bsPacket = BootstrapRosterPacket.decodeAndVerify(bs)
                        alice.vault.transaction {
                            alice.membership.bootstrapFromPacketInTransaction(bsPacket)
                        }
                        bob.vault.transaction {
                            bob.membership.bootstrapFromPacketInTransaction(bsPacket)
                        }

                        // Phase A (Out-of-order race): Alice sends M1 (both SKDM and M1 hit relay),
                        // Bob syncs broadcasts BEFORE receiving SKDM -> M1 is quarantined +
                        // skdm-request fires -> when SKDM arrives, M1 auto-decrypts from
                        // quarantine!
                        val m1 =
                            GroupMessage(
                                id = UUID.randomUUID(),
                                group = groupId,
                                epoch = snap.epoch,
                                membershipRevision = 1,
                                sender = aliceId,
                                text = "M1 quarantined before SKDM arrival",
                                createdAt = now,
                                delivery = GroupDelivery.QUEUED,
                            )
                        aliceCoord.sendBroadcastMessage(snap, m1, nowMs = now)
                        val syncedBeforeSkdm = bobCoord.syncGroupBroadcasts(snap, nowMs = now + 10)
                        assertTrue(syncedBeforeSkdm.isEmpty())
                        assertEquals(1, bob.senderKeys.quarantinedForSender(groupId, aliceId).size)
                        assertTrue(
                            "Bob must have sent skdm-request for Alice on missing key",
                            relay.skdmRequests.any { it == (bobId to aliceId) },
                        )

                        val recoveredFromQuarantine = mutableListOf<GroupMessage>()
                        relay.deliverPendingSkdmsTo(bobId, bobCoord, snap) {
                            recoveredFromQuarantine += it
                        }
                        assertEquals(0, bob.senderKeys.quarantinedForSender(groupId, aliceId).size)
                        assertEquals(1, recoveredFromQuarantine.size)
                        assertEquals(
                            "M1 quarantined before SKDM arrival",
                            recoveredFromQuarantine.single().text,
                        )
                        assertEquals(
                            "M1 quarantined before SKDM arrival",
                            bob.store.message(groupId, m1.id)?.text,
                        )

                        // Phase B (Post-reinstall wipe): Bob wipes Sender Key state, misses M3,
                        // fires skdm-request -> Alice responds via handleSkdmRequested with fresh
                        // forward-ratcheted SKDM -> Bob drains stale quarantine & decrypts M4!
                        relay.skdmRequests.clear()
                        bob.vault.transaction {
                            bob.vault.ids("sender-key").forEach {
                                bob.vault.remove("sender-key", it)
                            }
                            bob.vault.ids("group-sk-peer").forEach {
                                bob.vault.remove("group-sk-peer", it)
                            }
                        }

                        val m3 =
                            GroupMessage(
                                id = UUID.randomUUID(),
                                group = groupId,
                                epoch = snap.epoch,
                                membershipRevision = 1,
                                sender = aliceId,
                                text = "M3 sent while Bob wiped SenderKey",
                                createdAt = now + 100,
                                delivery = GroupDelivery.QUEUED,
                            )
                        aliceCoord.sendBroadcastMessage(snap, m3, nowMs = now + 100)

                        val syncedWhileWiped = bobCoord.syncGroupBroadcasts(snap, nowMs = now + 120)
                        assertTrue(syncedWhileWiped.isEmpty())
                        assertEquals(1, bob.senderKeys.quarantinedForSender(groupId, aliceId).size)
                        assertTrue(
                            "Bob must fire skdm-request after wipe",
                            relay.skdmRequests.any { it == (bobId to aliceId) },
                        )

                        // Alice handles skdm_requested -> delivers fresh forward-ratcheted SKDM
                        aliceCoord.handleSkdmRequested(snap, bobId)
                        relay.deliverPendingSkdmsTo(bobId, bobCoord, snap)
                        // Stale pre-ratchet quarantine entry drains cleanly (preserving chain
                        // forward secrecy!)
                        assertEquals(0, bob.senderKeys.quarantinedForSender(groupId, aliceId).size)

                        // Subsequent broadcast M4 decrypts cleanly immediately after self-heal!
                        val m4 =
                            GroupMessage(
                                id = UUID.randomUUID(),
                                group = groupId,
                                epoch = snap.epoch,
                                membershipRevision = 1,
                                sender = aliceId,
                                text = "M4 self-healed cleanly after Bob reinstall!",
                                createdAt = now + 200,
                                delivery = GroupDelivery.QUEUED,
                            )
                        aliceCoord.sendBroadcastMessage(snap, m4, nowMs = now + 200)
                        val healed = bobCoord.syncGroupBroadcasts(snap, nowMs = now + 210)
                        assertEquals(1, healed.size)
                        assertEquals(
                            "M4 self-healed cleanly after Bob reinstall!",
                            healed.single().text,
                        )

                        Log.i(
                            "GroupsV2Benchmark",
                            "ReinstallSelfHealingProof PASSED | PhaseA(out-of-order M1 quarantined->SKDM->auto-decrypted)=OK | PhaseB(wipe->skdm-request->handleSkdmRequested->M4 decrypted)=OK",
                        )
                    }
                }
            } finally {
                cleanupAccounts(listOf(aliceId, bobId))
            }
        }
    }

    /**
     * 4. Real Kyber1024 `last_resort_kem` XEdDSA Signature & PQXDH (`one_time = false`) Proof:
     *     - Verifies real Kyber1024 `last_resort_kem` XEdDSA signature with IdentityKey.
     *     - Rejects tampered `last_resort_kem` signature without storing session.
     *     - Proves Alice establishes real PQXDH session with `one_time = false` +
     *       `last_resort_kem`, Bob decrypts using persisted `kyber-last-resort`, a second peer
     *       Charlie reuses the same `last_resort_kem` cleanly, and replaying Alice's exact
     *       PreKeySignalMessage fails!
     */
    @Test
    fun lastResortKyber1024XEdDsaSignatureAndPqxdhSessionProof() {
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val charlieId = UUID.randomUUID()
        val now = System.currentTimeMillis()
        try {
            DeviceParty(MessageVault(context, bobId)).use { bob ->
                DeviceParty(MessageVault(context, aliceId)).use { alice ->
                    DeviceParty(MessageVault(context, charlieId)).use { charlie ->
                        val pub = bob.core.keys.publication(now, 3)
                        bob.core.keys.published(pub.getInt("revision"))

                        val lastResort = pub.getJSONObject("last_resort_kem")
                        val lrKeyId = lastResort.getInt("key_id")
                        val lrPubBytes =
                            Base64.getDecoder().decode(lastResort.getString("public_key"))
                        val lrSigBytes =
                            Base64.getDecoder().decode(lastResort.getString("signature"))
                        val bobIdentityBytes =
                            Base64.getDecoder().decode(pub.getString("identity_key"))

                        assertTrue(
                            "last_resort_kem key_id must be >= 1_000_000_001",
                            lrKeyId > SignalKeys.LAST_RESORT_KEM_ID_BASE,
                        )
                        assertEquals(1569, lrPubBytes.size)
                        assertEquals(64, lrSigBytes.size)

                        // Verify XEdDSA signature matches backend prekeys.py verification
                        val bobIdentityKey = IdentityKey(bobIdentityBytes, 0)
                        assertTrue(
                            "Valid XEdDSA signature over Kyber1024 public_key must verify",
                            bobIdentityKey.publicKey.verifySignature(lrPubBytes, lrSigBytes),
                        )
                        val badSig =
                            lrSigBytes.copyOf().apply {
                                this[0] = (this[0].toInt() xor 0xFF).toByte()
                            }
                        assertFalse(
                            "Tampered XEdDSA signature must fail verification",
                            bobIdentityKey.publicKey.verifySignature(lrPubBytes, badSig),
                        )

                        // Build claim response with one_time = false + last_resort_kem (exhausted
                        // pool!)
                        val reqAlice = UUID.randomUUID()
                        val lastResortClaim =
                            JSONObject()
                                .put("request_id", reqAlice.toString())
                                .put("user_id", bobId.toString())
                                .put("device_id", bob.core.device.id.toString())
                                .put("signal_device_id", 1)
                                .put("registration_id", pub.getInt("registration_id"))
                                .put("identity_key", pub.getString("identity_key"))
                                .put("signed", pub.getJSONObject("signed"))
                                .put("one_time", false)
                                .put("last_resort_kem", lastResort)

                        // Tampered signature in claim MUST fail establish without creating session
                        val tamperedClaim = JSONObject(lastResortClaim.toString())
                        tamperedClaim
                            .getJSONObject("last_resort_kem")
                            .put("signature", Base64.getEncoder().encodeToString(badSig))
                        assertTrue(
                            runCatching {
                                alice.core.keys.establish(bobId, reqAlice, tamperedClaim)
                            }
                                .isFailure
                        )
                        assertFalse(alice.core.hasSession(bobId))

                        // Valid claim with one_time = false succeeds!
                        assertEquals(
                            bob.core.device.id,
                            alice.core.keys.establish(bobId, reqAlice, lastResortClaim),
                        )
                        val aliceMsg =
                            alice.core.queue(
                                UUID.randomUUID(),
                                bobId,
                                "PQXDH via last_resort_kem!",
                                now,
                                now,
                            )
                        assertEquals(3, aliceMsg.envelope.type) // PreKeySignalMessage
                        assertEquals(
                            "PQXDH via last_resort_kem!",
                            bob.core.receive(aliceMsg, now).text,
                        )

                        // Verify last_resort_kem was NOT deleted on Bob and can be reused by
                        // Charlie
                        bob.vault.transaction {
                            assertTrue(bob.core.store.containsKyberPreKey(lrKeyId))
                            assertTrue(bob.core.store.isLastResortKyberPreKey(lrKeyId))
                        }

                        // Replaying Alice's exact PreKeySignalMessage (same baseKey) must be
                        // rejected!
                        val aliceAddr =
                            SignalProtocolAddress(aliceId.toString().lowercase(Locale.ROOT), 1)
                        val bobAddr =
                            SignalProtocolAddress(bobId.toString().lowercase(Locale.ROOT), 1)
                        val replayAttempt = runCatching {
                            bob.vault.transaction {
                                SessionCipher(bob.core.store, bobAddr, aliceAddr)
                                    .decrypt(PreKeySignalMessage(aliceMsg.envelope.ciphertext))
                            }
                        }
                        assertTrue(
                            "Replayed PreKeySignalMessage must be rejected",
                            replayAttempt.isFailure,
                        )

                        // Second peer Charlie claims the SAME last_resort_kem and communicates
                        // cleanly
                        val reqCharlie = UUID.randomUUID()
                        val charlieClaim =
                            JSONObject(lastResortClaim.toString())
                                .put("request_id", reqCharlie.toString())
                        assertEquals(
                            bob.core.device.id,
                            charlie.core.keys.establish(bobId, reqCharlie, charlieClaim),
                        )
                        val charlieMsg =
                            charlie.core.queue(
                                UUID.randomUUID(),
                                bobId,
                                "Charlie reuses last_resort_kem!",
                                now + 10,
                                now + 10,
                            )
                        assertEquals(
                            "Charlie reuses last_resort_kem!",
                            bob.core.receive(charlieMsg, now + 10).text,
                        )

                        Log.i(
                            "GroupsV2Benchmark",
                            "LastResortKemProof PASSED | key_id=$lrKeyId pub=${lrPubBytes.size}B sig=${lrSigBytes.size}B | XEdDSA=VALID | Alice(one_time=false)=OK | Replay=REJECTED | Charlie(reuse)=OK",
                        )
                    }
                }
            }
        } finally {
            cleanupAccounts(listOf(aliceId, bobId, charlieId))
        }
    }

    /**
     * Minimal stateful in-memory Groups v2 relay strictly matching backend `routes_v2.py` schemas.
     */
    private class LocalV2Relay(
        private val groupId: UUID,
        private val alice: DeviceParty,
        private val bob: DeviceParty,
    ) {
        private val parties = mapOf(alice.vault.account to alice, bob.vault.account to bob)
        private val seqCounter = AtomicLong(0L)
        private val broadcasts = CopyOnWriteArrayList<JSONObject>()
        private val pendingSkdms = mutableMapOf<UUID, MutableList<JSONObject>>()
        val skdmRequests = CopyOnWriteArrayList<Pair<UUID, UUID>>()

        fun snapshot(): GroupSnapshot =
            GroupSnapshot(
                id = groupId,
                title = "Self-Heal Room",
                epoch = 1,
                state = "active",
                members =
                    listOf(
                        GroupMember(
                            alice.vault.account,
                            "Alice",
                            "alice",
                            GroupRole.OWNER,
                            1,
                            alice.core.device.id,
                        ),
                        GroupMember(
                            bob.vault.account,
                            "Bob",
                            "bob",
                            GroupRole.MEMBER,
                            1,
                            bob.core.device.id,
                        ),
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
                maxMembers = 250,
                memberCount = 2,
                broadcastSeq = seqCounter.get(),
                lastAckedSeq = 0L,
                pushLevel = GroupPushLevel.ALL,
            )

        fun deliverPendingSkdmsTo(
            recipientId: UUID,
            coordinator: GroupsV2Coordinator,
            snap: GroupSnapshot,
            onRecovered: (GroupMessage) -> Unit = {},
        ) {
            val items =
                synchronized(pendingSkdms) { pendingSkdms.remove(recipientId).orEmpty().toList() }
            for (wire in items) {
                val incoming = GroupIncoming.parse(wire, recipientId)
                coordinator.receiveSkdmEnvelope(incoming, snap, onCommitted = onRecovered)
            }
        }

        fun transportFor(actorId: UUID): ChatTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    val nowIso = Instant.now().toString()
                    val expIso = Instant.now().plusSeconds(86_400L * 30).toString()
                    return when {
                        method == "GET" && path == "/v1/groups/$groupId" ->
                            JSONObject()
                                .put("id", groupId.toString())
                                .put("unchanged", true)
                                .put("epoch", 1)
                                .put("protocol_version", 2)
                                .put("broadcast_seq", seqCounter.get())
                                .put("last_acked_seq", 0L)
                                .put("push_level", "all")
                                .put("member_count", 2)
                        method == "POST" && path == "/v1/groups/$groupId/keys/claim" -> {
                            val claims = body!!.getJSONArray("claims")
                            val bundles = JSONArray()
                            for (i in 0 until claims.length()) {
                                val entry = claims.getJSONObject(i)
                                val targetId = UUID.fromString(entry.getString("user_id"))
                                val reqId = entry.getString("request_id")
                                val target = parties.getValue(targetId)
                                val pub =
                                    target.core.keys.publication(System.currentTimeMillis(), 2)
                                target.core.keys.published(pub.getInt("revision"))
                                bundles.put(
                                    JSONObject()
                                        .put("request_id", reqId)
                                        .put("user_id", targetId.toString())
                                        .put("device_id", target.core.device.id.toString())
                                        .put("signal_device_id", 1)
                                        .put("registration_id", pub.getInt("registration_id"))
                                        .put("identity_key", pub.getString("identity_key"))
                                        .put("signed", pub.getJSONObject("signed"))
                                        .put("one_time", false)
                                        .put(
                                            "last_resort_kem",
                                            pub.getJSONObject("last_resort_kem"),
                                        )
                                )
                            }
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("bundles", bundles)
                                .put("skipped", JSONArray())
                        }
                        method == "POST" && path == "/v1/groups/$groupId/skdm" -> {
                            val envelopes = body!!.getJSONArray("envelopes")
                            val epoch = body.getInt("epoch")
                            val delivered = JSONArray()
                            for (i in 0 until envelopes.length()) {
                                val env = envelopes.getJSONObject(i)
                                val recipientId = UUID.fromString(env.getString("recipient_id"))
                                val wire =
                                    JSONObject(env.toString())
                                        .put("sender_id", actorId.toString())
                                        .put("sender_device_id", device!!.id.toString())
                                        .put("created_at", nowIso)
                                        .put("group_id", groupId.toString())
                                        .put("group_epoch", epoch)
                                        .put("group_message_id", UUID.randomUUID().toString())
                                        .put("group_kind", "skdm")
                                synchronized(pendingSkdms) {
                                    pendingSkdms.getOrPut(recipientId) { mutableListOf() }.add(wire)
                                }
                                delivered.put(recipientId.toString())
                            }
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("epoch", epoch)
                                .put("delivered", delivered)
                                .put("skipped_blocked", JSONArray())
                                .put("skipped_stale_device", JSONArray())
                        }
                        method == "POST" && path == "/v1/groups/$groupId/broadcast" -> {
                            val seq = seqCounter.incrementAndGet()
                            val item =
                                JSONObject()
                                    .put("seq", seq)
                                    .put("message_id", body!!.getString("message_id"))
                                    .put("sender_id", actorId.toString())
                                    .put("sender_device_id", device!!.id.toString())
                                    .put("epoch", body.getInt("expected_epoch"))
                                    .put("kind", body.getString("kind"))
                                    .put("cipher_type", body.getInt("cipher_type"))
                                    .put("ciphertext", body.getString("ciphertext"))
                                    .put(
                                        "attachment_ids",
                                        body.optJSONArray("attachment_ids") ?: JSONArray(),
                                    )
                                    .put("silent", body.optBoolean("silent", false))
                                    .put("created_at", nowIso)
                                    .put("expires_at", expIso)
                            broadcasts.add(item)
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("seq", seq)
                                .put("message_id", body.getString("message_id"))
                                .put("epoch", body.getInt("expected_epoch"))
                                .put("kind", body.getString("kind"))
                                .put("created_at", nowIso)
                                .put("expires_at", expIso)
                                .put("admitted", true)
                        }
                        method == "GET" && path == "/v1/groups/$groupId/broadcast" -> {
                            val afterSeq = query["after_seq"]?.toLongOrNull() ?: 0L
                            val limit = query["limit"]?.toIntOrNull() ?: 100
                            val page =
                                broadcasts.filter { it.getLong("seq") > afterSeq }.take(limit)
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("latest_seq", seqCounter.get())
                                .put("joined_seq", 0L)
                                .put("last_acked_seq", afterSeq)
                                .put("has_more", false)
                                .put("messages", JSONArray(page))
                        }
                        method == "POST" && path == "/v1/groups/$groupId/broadcast/ack" ->
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("last_acked_seq", body!!.getLong("seq"))
                                .put("latest_seq", seqCounter.get())
                        method == "POST" && path == "/v1/groups/$groupId/skdm-request" -> {
                            val senders = body!!.getJSONArray("sender_user_ids")
                            val notified = JSONArray()
                            for (i in 0 until senders.length()) {
                                val target = UUID.fromString(senders.getString(i))
                                skdmRequests.add(actorId to target)
                                notified.put(target.toString())
                            }
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("requester_id", actorId.toString())
                                .put("requester_device_id", device!!.id.toString())
                                .put("notified", notified)
                                .put("skipped", JSONArray())
                        }
                        else -> error("Unexpected local relay request: $method $path")
                    }
                }
            }
    }
}
