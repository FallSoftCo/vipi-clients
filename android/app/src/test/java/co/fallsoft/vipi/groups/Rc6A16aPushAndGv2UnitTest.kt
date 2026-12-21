package co.fallsoft.vipi.groups

import co.fallsoft.vipi.TestVaultStore
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Causal RED -> GREEN regression suite for RC6-A16a Bug #1a: quarantined GV2 `message` items hold
 * back `safeCursor` / broadcast ACK until resolved, while remaining strictly bounded by TTL,
 * blocked-peer/corrupt-row pruning, per-group count cap, and large-room lag cap so poison pills can
 * never pin the cursor indefinitely.
 */
class Rc6A16aPushAndGv2UnitTest {

    private class SimpleGcmBackend(private val vault: TestVaultStore) : GroupsV2CryptoBackend {
        override val localDeviceId: UUID = UUID.randomUUID()
        private val rng = SecureRandom()
        private val chainCounter = AtomicInteger(0)
        private val localKeys = HashMap<UUID, Pair<Int, ByteArray>>()
        private val peerKeys = HashMap<Pair<UUID, UUID>, Pair<Int, ByteArray>>()
        private val seenCiphertexts = HashSet<String>()

        private fun uuidBytes(id: UUID): ByteArray =
            ByteBuffer.allocate(16)
                .putLong(id.mostSignificantBits)
                .putLong(id.leastSignificantBits)
                .array()

        override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean =
            localKeys.containsKey(groupId)

        override fun deleteLocalSenderKeyInTransaction(groupId: UUID) {
            localKeys.remove(groupId)
        }

        override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray {
            val state =
                localKeys.getOrPut(groupId) {
                    val key = ByteArray(32).also(rng::nextBytes)
                    chainCounter.incrementAndGet() to key
                }
            return ByteBuffer.allocate(52)
                .put(uuidBytes(groupId))
                .putInt(state.first)
                .put(state.second)
                .array()
        }

        override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray {
            val (chainId, key) = requireNotNull(localKeys[groupId])
            val iv = ByteArray(12).also(rng::nextBytes)
            val aad = uuidBytes(groupId)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val ct = cipher.doFinal(plaintext)
            return ByteBuffer.allocate(20 + iv.size + ct.size)
                .put(aad)
                .putInt(chainId)
                .put(iv)
                .put(ct)
                .array()
        }

        override fun decryptBroadcastInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            ciphertext: ByteArray,
        ): BroadcastDecryptResult {
            if (ciphertext.size < 20 + 12 + 16) {
                return BroadcastDecryptResult.Invalid("truncated_ciphertext")
            }
            val buf = ByteBuffer.wrap(ciphertext)
            val dist = UUID(buf.long, buf.long)
            if (dist != groupId) return BroadcastDecryptResult.Invalid("dist_mismatch")
            val chainId = buf.int
            val state =
                peerKeys[senderUserId to groupId]
                    ?: return BroadcastDecryptResult.MissingSenderKey(senderUserId)
            if (state.first != chainId) {
                return BroadcastDecryptResult.MissingSenderKey(senderUserId)
            }
            val fp = Base64.getEncoder().encodeToString(ciphertext)
            if (fp in seenCiphertexts) return BroadcastDecryptResult.Duplicate
            val iv = ByteArray(12).also(buf::get)
            val ct = ByteArray(buf.remaining()).also(buf::get)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(state.second, "AES"),
                GCMParameterSpec(128, iv),
            )
            cipher.updateAAD(uuidBytes(groupId))
            return BroadcastDecryptResult.Decrypted(cipher.doFinal(ct)).also {
                seenCiphertexts += fp
            }
        }

        override fun processSenderKeyDistributionInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            skdmBytes: ByteArray,
        ) {
            val buf = ByteBuffer.wrap(skdmBytes)
            val dist = UUID(buf.long, buf.long)
            require(dist == groupId)
            val chainId = buf.int
            val key = ByteArray(32).also(buf::get)
            peerKeys[senderUserId to groupId] = chainId to key
        }

        override fun containsPeerSessionInTransaction(peerId: UUID): Boolean = false

        override fun hasPeerSession(peerId: UUID): Boolean = false

        override fun deletePeerSessionInTransaction(peerId: UUID) {}

        override fun establishGroupPeer(
            peer: UUID,
            requestID: UUID,
            response: JSONObject,
            autoAcceptUnverifiedChange: Boolean,
        ) {}

        override fun sealPairwiseInTransaction(
            peerId: UUID,
            plaintext: ByteArray,
        ): Pair<Int, ByteArray> = 4 to plaintext

        override fun openPairwiseInTransaction(
            peerId: UUID,
            cipherType: Int,
            ciphertext: ByteArray,
        ): ByteArray = ciphertext

        fun installPeerSkdmFrom(groupId: UUID, sender: SimpleGcmBackend, senderId: UUID) {
            val skdm = sender.createLocalSenderKeySkdmInTransaction(groupId)
            vault.transaction { processSenderKeyDistributionInTransaction(groupId, senderId, skdm) }
        }
    }

    private class Party(val role: GroupRole) {
        val id: UUID = UUID.randomUUID()
        val device = DeviceCredential(UUID.randomUUID(), "s".repeat(43))
        val vault = TestVaultStore(id)
        val store = GroupsStore(vault)
        val membership = GroupsMembership(vault)
        val backend = SimpleGcmBackend(vault)
        val senderKeys = GroupsV2SenderKeys(vault, backend)
    }

    private class BroadcastRelay(private val groupId: UUID, private val parties: List<Party>) {
        val items = CopyOnWriteArrayList<JSONObject>()
        val ackedSeqs = CopyOnWriteArrayList<Long>()
        private val seq = AtomicInteger(0)

        fun snapshot(): GroupSnapshot =
            GroupSnapshot(
                id = groupId,
                title = "N3 Room",
                epoch = 1,
                state = "active",
                members =
                    parties.map {
                        GroupMember(
                            id = it.id,
                            name = "M",
                            username = "m_${it.id.toString().take(6)}",
                            role = it.role,
                            joinedEpoch = 1,
                            device = it.device.id,
                        )
                    },
                invitations = emptyList(),
                protocolVersion = GroupProtocolNegotiation.PROTOCOL_V2,
                maxMembers = 250,
                memberCount = parties.size,
                lastAckedSeq = 0L,
            )

        fun bootstrap(vararg targets: Party) {
            val snap = snapshot()
            val owner = parties.first { it.role == GroupRole.OWNER }
            val v2Members =
                parties
                    .map { p ->
                        GroupsV2Member(
                            p.id.toString().lowercase(),
                            if (p.role == GroupRole.OWNER) GroupsV2Role.OWNER
                            else GroupsV2Role.MEMBER,
                        )
                    }
                    .sortedBy { it.canonicalUserId }
            val gidLower = groupId.toString().lowercase()
            val packet =
                BootstrapRosterPacket(
                    groupId = gidLower,
                    epoch = snap.epoch,
                    revision = 1,
                    keyGeneration = 1,
                    maxMembers = 250,
                    rosterHash = GroupsV2RosterHash.compute(gidLower, 1, v2Members),
                    members = v2Members,
                    titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 0x11 }),
                )
            for (target in targets) {
                target.store.save(snap)
                target.vault.transaction {
                    target.membership.bootstrapFromPacketInTransaction(packet, owner.id, snap)
                }
            }
        }

        fun sendMessage(sender: Party, text: String, nowMs: Long): GroupMessage {
            val msgId = UUID.randomUUID()
            val msg =
                GroupMessage(
                    id = msgId,
                    group = groupId,
                    epoch = 1,
                    membershipRevision = 1,
                    sender = sender.id,
                    text = text,
                    createdAt = nowMs,
                    delivery = GroupDelivery.RECEIVED,
                )
            val plaintext =
                GroupsV2BroadcastCodec.buildBroadcastPayload(
                        account = sender.id,
                        deviceId = sender.device.id,
                        store = sender.store,
                        group = snapshot(),
                        message = msg,
                        approvedRevision = 1,
                        nowMs = nowMs,
                    )
                    .encode()
            val ct =
                sender.vault.transaction {
                    sender.backend.createLocalSenderKeySkdmInTransaction(groupId)
                    sender.backend.encryptBroadcastInTransaction(groupId, plaintext)
                }
            val nextSeq = seq.incrementAndGet().toLong()
            items +=
                JSONObject()
                    .put("seq", nextSeq)
                    .put("message_id", msgId.toString())
                    .put("sender_id", sender.id.toString())
                    .put("sender_device_id", sender.device.id.toString())
                    .put("epoch", 1)
                    .put("kind", "message")
                    .put("cipher_type", GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE)
                    .put("ciphertext", Base64.getEncoder().encodeToString(ct))
                    .put("attachment_ids", JSONArray())
                    .put("silent", false)
                    .put("created_at", Instant.ofEpochMilli(nowMs).toString())
                    .put("expires_at", Instant.ofEpochMilli(nowMs + 86_400_000L).toString())
            return msg
        }

        fun coordinator(party: Party): GroupsV2Coordinator {
            val transport =
                object : ChatTransport {
                    override suspend fun request(
                        method: String,
                        path: String,
                        body: JSONObject?,
                        device: DeviceCredential?,
                        query: Map<String, String>,
                    ): JSONObject =
                        when {
                            method == "GET" && path == "/v1/groups/$groupId/broadcast" -> {
                                val afterSeq = query["after_seq"]?.toLongOrNull() ?: 0L
                                val limit = query["limit"]?.toIntOrNull() ?: 100
                                val filtered =
                                    items
                                        .filter { it.getLong("seq") > afterSeq }
                                        .sortedBy { it.getLong("seq") }
                                val page = filtered.take(limit)
                                JSONObject()
                                    .put("group_id", groupId.toString())
                                    .put("latest_seq", seq.get().toLong())
                                    .put("joined_seq", 0L)
                                    .put("last_acked_seq", afterSeq)
                                    .put("messages", JSONArray(page))
                                    .put("has_more", filtered.size > page.size)
                            }
                            method == "POST" && path == "/v1/groups/$groupId/broadcast/ack" -> {
                                val ackSeq = body!!.getLong("seq")
                                ackedSeqs += ackSeq
                                JSONObject()
                                    .put("group_id", groupId.toString())
                                    .put("last_acked_seq", ackSeq)
                                    .put("latest_seq", seq.get().toLong())
                            }
                            method == "POST" && path == "/v1/groups/$groupId/skdm-request" ->
                                JSONObject()
                                    .put("group_id", groupId.toString())
                                    .put("requester_id", party.id.toString())
                                    .put("requested", 1)
                            else -> JSONObject()
                        }
                }
            return GroupsV2Coordinator(
                account = party.id,
                api = GroupsAPI(transport, party.device),
                store = party.store,
                membership = party.membership,
                senderKeys = party.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
            )
        }
    }

    @Test
    fun missingSenderKeyMessageHoldsBackAckUntilSkdmReplay() = runBlocking {
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = Party(GroupRole.OWNER)
        val bob = Party(GroupRole.MEMBER)
        val relay = BroadcastRelay(groupId, listOf(alice, bob))
        relay.bootstrap(alice, bob)

        val sent = relay.sendMessage(alice, "Killed GV2 hello", now)
        val bobCoord = relay.coordinator(bob)

        val firstSync = bobCoord.syncGroupBroadcasts(relay.snapshot(), nowMs = now + 100L)
        assertTrue(firstSync.isEmpty())
        assertTrue(
            "Broadcast ACK must NOT advance past a quarantined missing-key message",
            relay.ackedSeqs.isEmpty(),
        )
        assertEquals(0L, bob.senderKeys.broadcastCursor(groupId))
        assertNull(bob.senderKeys.ackedBroadcastCursorOrNull(groupId))
        assertEquals(listOf(sent.id), bob.senderKeys.allQuarantined(groupId).map { it.messageId })

        bob.backend.installPeerSkdmFrom(groupId, alice.backend, alice.id)
        val secondSync = bobCoord.syncGroupBroadcasts(relay.snapshot(), nowMs = now + 200L)
        assertEquals(listOf(sent.id), secondSync.map { it.id })
        assertTrue(bob.senderKeys.allQuarantined(groupId).isEmpty())
        assertEquals(listOf(1L), relay.ackedSeqs.toList())
        assertEquals(1L, bob.senderKeys.broadcastCursor(groupId))
        assertEquals(1L, bob.senderKeys.ackedBroadcastCursorOrNull(groupId))
    }

    @Test
    fun unbootstrappedMessageHoldsBackAckUntilBootstrapped() = runBlocking {
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = Party(GroupRole.OWNER)
        val bob = Party(GroupRole.MEMBER)
        val relay = BroadcastRelay(groupId, listOf(alice, bob))
        relay.bootstrap(alice)
        bob.store.save(relay.snapshot())

        val sent = relay.sendMessage(alice, "Before bootstrap", now)
        val bobCoord = relay.coordinator(bob)
        bobCoord.syncGroupBroadcasts(relay.snapshot(), nowMs = now + 100L)
        assertTrue(
            "Broadcast ACK must NOT advance past an unbootstrapped quarantined message",
            relay.ackedSeqs.isEmpty(),
        )
        assertEquals(0L, bob.senderKeys.broadcastCursor(groupId))
        assertEquals(listOf(sent.id), bob.senderKeys.allQuarantined(groupId).map { it.messageId })
    }

    @Test
    fun expiredBlockedAndCorruptQuarantinedMessagesDoNotPinCursor() = runBlocking {
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = Party(GroupRole.OWNER)
        val bob = Party(GroupRole.MEMBER)
        val blockedPeer = UUID.randomUUID()
        val relay = BroadcastRelay(groupId, listOf(alice, bob))
        relay.bootstrap(alice, bob)

        val prefix = "${groupId.toString().lowercase()}/"
        bob.vault.transaction {
            bob.vault.put(
                GroupsV2SenderKeys.KIND_V2_QUARANTINE,
                "${prefix}0000000000000000001",
                "{corrupt".toByteArray(Charsets.UTF_8),
            )
            bob.senderKeys.quarantineBroadcastInTransaction(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = 2L,
                    messageId = UUID.randomUUID(),
                    senderId = alice.id,
                    senderDeviceId = alice.device.id,
                    epoch = 1,
                    kind = "message",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = "AAAA",
                    attachmentIds = emptyList(),
                    silent = false,
                    createdAtMs = now - GroupsV2SenderKeys.QUARANTINE_TTL_MS - 1_000L,
                    quarantinedAtMs = now - GroupsV2SenderKeys.QUARANTINE_TTL_MS - 1_000L,
                )
            )
            bob.senderKeys.quarantineBroadcastInTransaction(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = 3L,
                    messageId = UUID.randomUUID(),
                    senderId = blockedPeer,
                    senderDeviceId = UUID.randomUUID(),
                    epoch = 1,
                    kind = "message",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = "BBBB",
                    attachmentIds = emptyList(),
                    silent = false,
                    createdAtMs = now - 1_000L,
                    quarantinedAtMs = now - 1_000L,
                )
            )
        }
        bob.backend.installPeerSkdmFrom(groupId, alice.backend, alice.id)
        val sent = relay.sendMessage(alice, "After poison rows", now)
        val bobCoord = relay.coordinator(bob)
        val delivered =
            bobCoord.syncGroupBroadcasts(
                relay.snapshot(),
                blockedPeers = setOf(blockedPeer),
                nowMs = now,
            )
        assertEquals(listOf(sent.id), delivered.map { it.id })
        assertTrue(bob.senderKeys.allQuarantined(groupId).isEmpty())
        assertEquals(listOf(1L), relay.ackedSeqs.toList())
    }

    @Test
    fun poisonPillMessageBeyondLagCapUnpinsCursorWhileRetainingQuarantineForReplay() = runBlocking {
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = Party(GroupRole.OWNER)
        val carol = Party(GroupRole.MEMBER)
        val bob = Party(GroupRole.MEMBER)
        val relay = BroadcastRelay(groupId, listOf(alice, carol, bob))
        relay.bootstrap(alice, carol, bob)
        bob.backend.installPeerSkdmFrom(groupId, carol.backend, carol.id)

        val aliceMsg = relay.sendMessage(alice, "Missing key poison pill", now)
        repeat(505) { idx -> relay.sendMessage(carol, "Carol #$idx", now + idx + 1) }

        val bobCoord = relay.coordinator(bob)
        val firstSync = bobCoord.syncGroupBroadcasts(relay.snapshot(), nowMs = now + 1_000L)
        assertEquals(505, firstSync.size)
        assertEquals(
            "Lag cap must let broadcast ACK advance past seq 1 in large rooms",
            listOf(506L),
            relay.ackedSeqs.toList(),
        )
        assertEquals(
            "Quarantined message must stay retained for later SKDM replay",
            listOf(aliceMsg.id),
            bob.senderKeys.allQuarantined(groupId).map { it.messageId },
        )

        bob.backend.installPeerSkdmFrom(groupId, alice.backend, alice.id)
        val replayed = bobCoord.syncGroupBroadcasts(relay.snapshot(), nowMs = now + 2_000L)
        assertEquals(listOf(aliceMsg.id), replayed.map { it.id })
        assertTrue(bob.senderKeys.allQuarantined(groupId).isEmpty())
    }

    @Test
    fun overCapLegacyQuarantineDropsOldestMessagesAndPreservesControls() = runBlocking {
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val bob = Party(GroupRole.OWNER)
        val relay = BroadcastRelay(groupId, listOf(bob))
        relay.bootstrap(bob)
        val prefix = "${groupId.toString().lowercase()}/"
        val total = GroupsV2SenderKeys.MAX_QUARANTINED_PER_GROUP + 7
        bob.vault.transaction {
            for (seq in 1L..total.toLong()) {
                val item =
                    QuarantinedBroadcast(
                        groupId = groupId,
                        seq = seq,
                        messageId = UUID.randomUUID(),
                        senderId = UUID.randomUUID(),
                        senderDeviceId = UUID.randomUUID(),
                        epoch = 1,
                        kind = if (seq == 1L) "control" else "message",
                        cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                        ciphertextB64 = "AAAA",
                        attachmentIds = emptyList(),
                        silent = seq == 1L,
                        createdAtMs = now,
                        quarantinedAtMs = now,
                    )
                bob.vault.put(
                    GroupsV2SenderKeys.KIND_V2_QUARANTINE,
                    "$prefix${seq.toString().padStart(19, '0')}",
                    GroupsStore.bytes(item.json()),
                )
            }
        }
        relay.coordinator(bob).syncGroupBroadcasts(relay.snapshot(), nowMs = now)
        val remaining = bob.senderKeys.allQuarantined(groupId)
        assertEquals(GroupsV2SenderKeys.MAX_QUARANTINED_PER_GROUP, remaining.size)
        assertEquals(1L, remaining.first().seq)
        assertEquals("control", remaining.first().kind)
        assertEquals(9L, remaining[1].seq)
        assertTrue(relay.ackedSeqs.isEmpty())
    }

    @Test
    fun preBootstrapTerminalFailuresEvictQuarantineAndAdvanceCursor() = runBlocking {
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = Party(GroupRole.OWNER)
        val bob = Party(GroupRole.MEMBER)
        val relay = BroadcastRelay(groupId, listOf(alice, bob))
        relay.bootstrap(alice, bob)
        bob.backend.installPeerSkdmFrom(groupId, alice.backend, alice.id)

        // Ensure Alice has a local key matching Bob's installed SKDM, then encrypt a payload with
        // a mismatched inner group_id so decodeAndVerifyBroadcast throws
        // BroadcastBindingRollbackException.
        val wrongGroupId = UUID.randomUUID()
        val wrongMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = wrongGroupId,
                epoch = 1,
                membershipRevision = 1,
                sender = alice.id,
                text = "Spoofed group",
                createdAt = now,
                delivery = GroupDelivery.RECEIVED,
            )
        val wrongSnap = relay.snapshot().copy(id = wrongGroupId)
        val wrongPlaintext =
            GroupsV2BroadcastCodec.buildBroadcastPayload(
                    account = alice.id,
                    deviceId = alice.device.id,
                    store = alice.store,
                    group = wrongSnap,
                    message = wrongMsg,
                    approvedRevision = 1,
                    nowMs = now,
                )
                .encode()
        val bindingMismatchCt =
            alice.vault.transaction {
                alice.backend.encryptBroadcastInTransaction(groupId, wrongPlaintext)
            }

        bob.vault.transaction {
            // 1. invalid_ciphertext (malformed Base64)
            bob.senderKeys.quarantineBroadcastInTransaction(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = 1L,
                    messageId = UUID.randomUUID(),
                    senderId = alice.id,
                    senderDeviceId = alice.device.id,
                    epoch = 1,
                    kind = "message",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = "%%%NOT_BASE64%%%",
                    attachmentIds = emptyList(),
                    silent = false,
                    createdAtMs = now,
                    quarantinedAtMs = now,
                )
            )
            // 2. BroadcastDecryptResult.Invalid (truncated ciphertext)
            bob.senderKeys.quarantineBroadcastInTransaction(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = 2L,
                    messageId = UUID.randomUUID(),
                    senderId = alice.id,
                    senderDeviceId = alice.device.id,
                    epoch = 1,
                    kind = "message",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)),
                    attachmentIds = emptyList(),
                    silent = false,
                    createdAtMs = now,
                    quarantinedAtMs = now,
                )
            )
            // 3. BroadcastBindingRollbackException (valid GCM decrypt, wrong inner group_id)
            bob.senderKeys.quarantineBroadcastInTransaction(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = 3L,
                    messageId = wrongMsg.id,
                    senderId = alice.id,
                    senderDeviceId = alice.device.id,
                    epoch = 1,
                    kind = "message",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = Base64.getEncoder().encodeToString(bindingMismatchCt),
                    attachmentIds = emptyList(),
                    silent = false,
                    createdAtMs = now,
                    quarantinedAtMs = now,
                )
            )
        }

        val valid = relay.sendMessage(alice, "Valid after poison pills", now + 100L)
        val delivered =
            relay.coordinator(bob).syncGroupBroadcasts(relay.snapshot(), nowMs = now + 200L)
        assertEquals(listOf(valid.id), delivered.map { it.id })
        assertTrue(
            "Terminal poison-pill failures must be evicted from quarantine",
            bob.senderKeys.allQuarantined(groupId).isEmpty(),
        )
        assertEquals(listOf(1L), relay.ackedSeqs.toList())
    }
}
