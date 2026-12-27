package co.fallsoft.vipi.groups

import co.fallsoft.vipi.TestVaultStore
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * High-coverage JVM unit tests exercising real [GroupsV2Coordinator], [GroupsV2SenderKeys],
 * [GroupsV2BroadcastCodec], and [GroupsMutationCoordinator] / [GroupsV2MutationBridge] state
 * machines against real [TestVaultStore] atomic transactions and real AES-256-GCM authenticated
 * sender-key cryptography (with full libsignal-android 0.105.0 hardware verification on Pixel 6 in
 * `GroupsV2HardwareDeviceTest`).
 */
class GroupsV2CoordinatorAndAuditUnitTest {

    /**
     * Deterministic AES-256-GCM authenticated [GroupsV2CryptoBackend] preserving all security
     * invariants: `distributionId` pinning, chain/generation isolation, tamper rejection ->
     * `Invalid`, unknown sender/generation -> `MissingSenderKey`, replay -> `Duplicate`, and
     * retained historical key generations so old-epoch broadcasts decrypt after rotation.
     */
    private class AuthenticatedJvmV2Backend(
        private val vault: TestVaultStore,
        override val localDeviceId: UUID = UUID.randomUUID(),
        private val pairwiseShared: ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>,
    ) : GroupsV2CryptoBackend {
        private val rng = SecureRandom()
        private val chainCounter = AtomicInteger(0)

        private data class KeyState(val chainId: Int, val key: ByteArray)

        // (ownerAccount, groupId) -> list of KeyState (newest last, keeps up to 5)
        private val localKeys = HashMap<UUID, KeyState>()
        private val peerKeys = HashMap<Pair<UUID, UUID>, MutableList<KeyState>>()
        private val peerSessions = HashSet<UUID>()

        private fun gcmEncrypt(key: ByteArray, aad: ByteArray, plaintext: ByteArray): ByteArray {
            val iv = ByteArray(12).also(rng::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val ct = cipher.doFinal(plaintext)
            return iv + ct
        }

        private fun gcmDecrypt(key: ByteArray, aad: ByteArray, blob: ByteArray): ByteArray {
            require(blob.size >= 28)
            val iv = blob.copyOfRange(0, 12)
            val ct = blob.copyOfRange(12, blob.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            return cipher.doFinal(ct)
        }

        private fun uuidBytes(id: UUID): ByteArray =
            ByteBuffer.allocate(16)
                .putLong(id.mostSignificantBits)
                .putLong(id.leastSignificantBits)
                .array()

        override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean =
            localKeys.containsKey(groupId)

        override fun deleteLocalSenderKeyInTransaction(groupId: UUID) {
            localKeys.remove(groupId)
            vault.remove(GroupsV2SenderKeys.KIND_SENDER_KEY, "${vault.account}/$groupId")
        }

        override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray {
            val state =
                localKeys.getOrPut(groupId) {
                    val key = ByteArray(32).also(rng::nextBytes)
                    val chainId = chainCounter.incrementAndGet()
                    vault.put(GroupsV2SenderKeys.KIND_SENDER_KEY, "${vault.account}/$groupId", key)
                    KeyState(chainId, key)
                }
            return ByteBuffer.allocate(16 + 4 + 32)
                .put(uuidBytes(groupId))
                .putInt(state.chainId)
                .put(state.key)
                .array()
        }

        override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray {
            val state = requireNotNull(localKeys[groupId])
            val aad = uuidBytes(groupId)
            val encrypted = gcmEncrypt(state.key, aad, plaintext)
            return ByteBuffer.allocate(16 + 4 + encrypted.size)
                .put(aad)
                .putInt(state.chainId)
                .put(encrypted)
                .array()
        }

        override fun decryptBroadcastInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            ciphertext: ByteArray,
        ): BroadcastDecryptResult {
            if (ciphertext.size < 16 + 4 + 28) {
                return BroadcastDecryptResult.Invalid("truncated_ciphertext")
            }
            val buf = ByteBuffer.wrap(ciphertext)
            val distId = UUID(buf.long, buf.long)
            if (distId != groupId) {
                return BroadcastDecryptResult.Invalid("cross_group_distribution_id")
            }
            val chainId = buf.int
            val enc = ByteArray(buf.remaining()).also(buf::get)
            val states =
                peerKeys[senderUserId to groupId]
                    ?: return BroadcastDecryptResult.MissingSenderKey(senderUserId)
            val matched =
                states.firstOrNull { it.chainId == chainId }
                    ?: return BroadcastDecryptResult.MissingSenderKey(senderUserId)
            val replayKey =
                "$senderUserId:$groupId:$chainId:${Base64.getEncoder().encodeToString(enc.copyOfRange(0, 12))}"
            if (vault.get("test-seen", replayKey) != null) return BroadcastDecryptResult.Duplicate
            return try {
                val clear = gcmDecrypt(matched.key, uuidBytes(groupId), enc)
                vault.put("test-seen", replayKey, byteArrayOf(1))
                BroadcastDecryptResult.Decrypted(clear)
            } catch (err: Exception) {
                BroadcastDecryptResult.Invalid(err.message ?: "gcm_tag_mismatch")
            }
        }

        override fun processSenderKeyDistributionInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            skdmBytes: ByteArray,
        ) {
            require(skdmBytes.size == 16 + 4 + 32)
            val buf = ByteBuffer.wrap(skdmBytes)
            val distId = UUID(buf.long, buf.long)
            require(distId == groupId)
            val chainId = buf.int
            val key = ByteArray(32).also(buf::get)
            val list = peerKeys.getOrPut(senderUserId to groupId) { mutableListOf() }
            list.removeAll { it.chainId == chainId }
            list.add(KeyState(chainId, key))
            while (list.size > 5) list.removeAt(0)
            vault.put(GroupsV2SenderKeys.KIND_SENDER_KEY, "$senderUserId/$groupId", key)
        }

        override fun containsPeerSessionInTransaction(peerId: UUID): Boolean =
            peerId in peerSessions

        override fun hasPeerSession(peerId: UUID): Boolean = peerId in peerSessions

        override fun deletePeerSessionInTransaction(peerId: UUID) {
            peerSessions.remove(peerId)
        }

        override fun establishGroupPeer(
            peer: UUID,
            requestID: UUID,
            response: JSONObject,
            autoAcceptUnverifiedChange: Boolean,
        ) {
            val deviceId = UUID.fromString(response.getString("device_id"))
            val pairKey =
                if (vault.account.toString() < peer.toString()) vault.account to peer
                else peer to vault.account
            pairwiseShared.computeIfAbsent(pairKey) { ByteArray(32).also(rng::nextBytes) }
            peerSessions.add(peer)
            vault.transaction {
                vault.put("peer-device", peer.toString(), deviceId.toString().toByteArray())
            }
        }

        override fun sealPairwiseInTransaction(
            peerId: UUID,
            plaintext: ByteArray,
        ): Pair<Int, ByteArray> {
            val pairKey =
                if (vault.account.toString() < peerId.toString()) vault.account to peerId
                else peerId to vault.account
            val key = requireNotNull(pairwiseShared[pairKey]) { "No pairwise key for $peerId" }
            val aad = pairKey.first.toString().toByteArray()
            return 2 to gcmEncrypt(key, aad, plaintext)
        }

        override fun openPairwiseInTransaction(
            peerId: UUID,
            cipherType: Int,
            ciphertext: ByteArray,
        ): ByteArray {
            val pairKey =
                if (vault.account.toString() < peerId.toString()) vault.account to peerId
                else peerId to vault.account
            val key = requireNotNull(pairwiseShared[pairKey]) { "No pairwise key for $peerId" }
            val aad = pairKey.first.toString().toByteArray()
            return gcmDecrypt(key, aad, ciphertext)
        }
    }

    private class JvmV2Party(
        val id: UUID = UUID.randomUUID(),
        val name: String,
        val role: GroupRole = GroupRole.MEMBER,
        pairwiseShared: ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>,
    ) {
        val vault = TestVaultStore(account = id)
        val device = DeviceCredential(UUID.randomUUID(), "secret-$name")
        val backend = AuthenticatedJvmV2Backend(vault, device.id, pairwiseShared)
        val store = GroupsStore(vault)
        val membership = GroupsMembership(vault)
        val senderKeys = GroupsV2SenderKeys(vault, backend)

        fun member() = GroupMember(id, name, name.lowercase(Locale.ROOT), role, 1, device.id)

        fun v2Member() =
            GroupsV2Member(
                userId = id.toString().lowercase(Locale.ROOT),
                role =
                    when (role) {
                        GroupRole.OWNER -> GroupsV2Role.OWNER
                        GroupRole.ADMIN -> GroupsV2Role.ADMIN
                        GroupRole.MEMBER -> GroupsV2Role.MEMBER
                    },
            )
    }

    private class InMemoryV2Relay(
        val groupId: UUID,
        var epoch: Int = 1,
        val parties: MutableList<JvmV2Party>,
        initialSeq: Long = 0L,
    ) {
        val seqCounter = AtomicLong(initialSeq)
        val broadcasts = CopyOnWriteArrayList<JSONObject>()
        val pendingSkdms = HashMap<UUID, MutableList<JSONObject>>()
        val blockedClaimUsers = HashSet<UUID>()
        val transientClaimSkipUsers = HashSet<UUID>()
        val blockedSkdmUsers = HashSet<UUID>()
        val staleSkdmUsers = HashSet<UUID>()
        val ackedSeqs = CopyOnWriteArrayList<Pair<UUID, Long>>()
        val fetchedAfterSeqs = CopyOnWriteArrayList<Pair<UUID, Long>>()
        val skdmRequests = CopyOnWriteArrayList<Pair<UUID, List<UUID>>>()
        val keyClaimCalls = CopyOnWriteArrayList<Pair<UUID, List<UUID>>>()
        val skdmPostCalls = CopyOnWriteArrayList<Pair<UUID, List<UUID>>>()
        var failUpgradeCode: String? = null
        var failSkdmUpload = false
        var broadcastPageLimitOverride: Int? = null
        val joinRequests = mutableListOf<GroupJoinRequest>()
        var leaveV2Called = 0

        fun snapshot(
            protocolVersion: Int = 2,
            lastAckedSeq: Long = 0L,
            isCompactSummary: Boolean = false,
            pushLevel: GroupPushLevel = GroupPushLevel.ALL,
        ) =
            GroupSnapshot(
                id = groupId,
                title = "V2 Study Room",
                epoch = epoch,
                state = "active",
                members = if (isCompactSummary) emptyList() else parties.map { it.member() },
                invitations = emptyList(),
                joinRequests = joinRequests.toList(),
                protocolVersion = protocolVersion,
                maxMembers = 250,
                memberCount = parties.size,
                broadcastSeq = seqCounter.get(),
                lastAckedSeq = lastAckedSeq,
                pushLevel = pushLevel,
                isCompactSummary = isCompactSummary,
            )

        private fun snapshotJson(protocolVersion: Int = 2): JSONObject =
            JSONObject()
                .put("id", groupId.toString())
                .put("title", "V2 Study Room")
                .put("epoch", epoch)
                .put("state", "active")
                .put("protocol_version", protocolVersion)
                .put("max_members", 250)
                .put("member_count", parties.size)
                .put("broadcast_seq", seqCounter.get())
                .put("last_acked_seq", 0L)
                .put("push_level", "all")
                .put(
                    "members",
                    JSONArray().apply {
                        parties.forEach { p ->
                            put(
                                JSONObject()
                                    .put("user_id", p.id.toString())
                                    .put("display_name", p.name)
                                    .put("username", p.name.lowercase(Locale.ROOT))
                                    .put("role", p.role.name.lowercase(Locale.ROOT))
                                    .put("joined_epoch", 1)
                                    .put("device_id", p.device.id.toString())
                            )
                        }
                    },
                )
                .put("invitations", JSONArray())

        fun deliverPendingSkdmsTo(
            recipient: JvmV2Party,
            coord: GroupsV2Coordinator,
            snap: GroupSnapshot,
            nowMs: Long,
        ): List<GroupMessage> {
            val items = pendingSkdms.remove(recipient.id).orEmpty().toList()
            val out = mutableListOf<GroupMessage>()
            for (wire in items) {
                out +=
                    coord.receiveSkdmEnvelope(GroupIncoming.parse(wire, recipient.id), snap, nowMs)
            }
            return out
        }

        fun transportFor(actor: JvmV2Party): ChatTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    val nowIso = Instant.ofEpochMilli(1_765_670_400_000L).toString()
                    val expIso =
                        Instant.ofEpochMilli(1_765_670_400_000L + 7 * 86_400_000L).toString()
                    return when {
                        method == "GET" && path == "/v1/groups/$groupId" -> {
                            val since = query["since_epoch"]?.toIntOrNull()
                            if (since != null && since == epoch) {
                                JSONObject()
                                    .put("id", groupId.toString())
                                    .put("unchanged", true)
                                    .put("epoch", epoch)
                                    .put("protocol_version", 2)
                                    .put("broadcast_seq", seqCounter.get())
                                    .put("last_acked_seq", 0L)
                                    .put("push_level", "all")
                                    .put("member_count", parties.size)
                            } else {
                                snapshotJson()
                            }
                        }
                        method == "POST" && path == "/v1/groups/$groupId/keys/claim" -> {
                            val claims = body!!.getJSONArray("claims")
                            val claimedIds = mutableListOf<UUID>()
                            val bundles = JSONArray()
                            val skipped = JSONArray()
                            for (i in 0 until claims.length()) {
                                val entry = claims.getJSONObject(i)
                                val uid = UUID.fromString(entry.getString("user_id"))
                                claimedIds += uid
                                when {
                                    uid in blockedClaimUsers ->
                                        skipped.put(
                                            JSONObject()
                                                .put("user_id", uid.toString())
                                                .put("reason", SkdmPeerSkipState.REASON_BLOCKED)
                                        )
                                    uid in transientClaimSkipUsers ->
                                        skipped.put(
                                            JSONObject()
                                                .put("user_id", uid.toString())
                                                .put("reason", SkdmPeerSkipState.REASON_QUEUE_FULL)
                                        )
                                    else -> {
                                        val target = parties.first { it.id == uid }
                                        bundles.put(
                                            JSONObject()
                                                .put("user_id", uid.toString())
                                                .put("device_id", target.device.id.toString())
                                                .put("request_id", entry.getString("request_id"))
                                        )
                                    }
                                }
                            }
                            keyClaimCalls += actor.id to claimedIds
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("bundles", bundles)
                                .put("skipped", skipped)
                        }
                        method == "POST" && path == "/v1/groups/$groupId/skdm" -> {
                            if (failSkdmUpload) throw ServiceFailure(503, "skdm_overloaded")
                            val envelopes = body!!.getJSONArray("envelopes")
                            val delivered = JSONArray()
                            val skippedBlocked = JSONArray()
                            val skippedStale = JSONArray()
                            val targetIds = mutableListOf<UUID>()
                            for (i in 0 until envelopes.length()) {
                                val env = envelopes.getJSONObject(i)
                                val recipientId = UUID.fromString(env.getString("recipient_id"))
                                targetIds += recipientId
                                when {
                                    recipientId in blockedSkdmUsers ->
                                        skippedBlocked.put(recipientId.toString())
                                    recipientId in staleSkdmUsers ->
                                        skippedStale.put(recipientId.toString())
                                    else -> {
                                        val wire =
                                            JSONObject(env.toString())
                                                .put("sender_id", actor.id.toString())
                                                .put("sender_device_id", actor.device.id.toString())
                                                .put("created_at", nowIso)
                                                .put("group_id", groupId.toString())
                                                .put("group_epoch", body.getInt("epoch"))
                                                .put(
                                                    "group_message_id",
                                                    UUID.randomUUID().toString(),
                                                )
                                                .put("group_kind", "skdm")
                                        pendingSkdms
                                            .getOrPut(recipientId) { mutableListOf() }
                                            .add(wire)
                                        delivered.put(recipientId.toString())
                                    }
                                }
                            }
                            skdmPostCalls += actor.id to targetIds
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("epoch", body.getInt("epoch"))
                                .put("delivered", delivered)
                                .put("skipped_blocked", skippedBlocked)
                                .put("skipped_stale_device", skippedStale)
                        }
                        method == "POST" && path == "/v1/groups/$groupId/broadcast" -> {
                            val seq = seqCounter.incrementAndGet()
                            val createdIso = body!!.optString("created_at", nowIso)
                            val item =
                                JSONObject()
                                    .put("seq", seq)
                                    .put("message_id", body.getString("message_id"))
                                    .put("sender_id", actor.id.toString())
                                    .put("sender_device_id", actor.device.id.toString())
                                    .put("epoch", body.getInt("expected_epoch"))
                                    .put("kind", body.getString("kind"))
                                    .put("cipher_type", body.getInt("cipher_type"))
                                    .put("ciphertext", body.getString("ciphertext"))
                                    .put(
                                        "attachment_ids",
                                        body.optJSONArray("attachment_ids") ?: JSONArray(),
                                    )
                                    .put("silent", body.optBoolean("silent", false))
                                    .put("created_at", createdIso)
                                    .put("expires_at", expIso)
                            broadcasts.add(item)
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("seq", seq)
                                .put("message_id", body.getString("message_id"))
                                .put("epoch", body.getInt("expected_epoch"))
                                .put("kind", body.getString("kind"))
                                .put("created_at", createdIso)
                                .put("expires_at", expIso)
                                .put("admitted", true)
                        }
                        method == "GET" && path == "/v1/groups/$groupId/broadcast" -> {
                            val afterSeq = query["after_seq"]?.toLongOrNull() ?: 0L
                            fetchedAfterSeqs += actor.id to afterSeq
                            val limit =
                                broadcastPageLimitOverride ?: query["limit"]?.toIntOrNull() ?: 100
                            val eligible = broadcasts.filter { it.getLong("seq") > afterSeq }
                            val slice = eligible.take(limit)
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("latest_seq", seqCounter.get())
                                .put("joined_seq", 0L)
                                .put("last_acked_seq", afterSeq)
                                .put("has_more", eligible.size > slice.size)
                                .put("messages", JSONArray().apply { slice.forEach(::put) })
                        }
                        method == "POST" && path == "/v1/groups/$groupId/broadcast/ack" -> {
                            val seq = body!!.getLong("seq")
                            ackedSeqs += actor.id to seq
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("last_acked_seq", seq)
                                .put("latest_seq", seqCounter.get())
                        }
                        method == "POST" && path == "/v1/groups/$groupId/skdm-request" -> {
                            val arr = body!!.getJSONArray("sender_user_ids")
                            val ids =
                                (0 until arr.length()).map { UUID.fromString(arr.getString(it)) }
                            skdmRequests += actor.id to ids
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("requester_id", actor.id.toString())
                                .put("requester_device_id", actor.device.id.toString())
                                .put("notified", arr)
                                .put("skipped", JSONArray())
                        }
                        method == "POST" && path == "/v1/groups/$groupId/upgrade-v2" -> {
                            failUpgradeCode?.let { throw ServiceFailure(409, it) }
                            epoch++
                            snapshotJson(protocolVersion = 2)
                        }
                        method == "PUT" && path == "/v1/groups/$groupId/push-level" ->
                            JSONObject()
                                .put("group_id", groupId.toString())
                                .put("push_level", body!!.getString("push_level"))
                        method == "POST" && path == "/v1/groups/$groupId/join-requests/approve" -> {
                            val arr = body!!.getJSONArray("join_request_ids")
                            val ids =
                                (0 until arr.length())
                                    .map { UUID.fromString(arr.getString(it)) }
                                    .toSet()
                            joinRequests.removeAll { it.id in ids }
                            epoch++
                            snapshotJson()
                        }
                        method == "POST" &&
                            path.startsWith("/v1/groups/$groupId/join-requests/") &&
                            path.endsWith("/decline") -> {
                            epoch++
                            JSONObject().put("declined", true).put("epoch", epoch)
                        }
                        method == "POST" && path == "/v1/groups/$groupId/leave" -> {
                            leaveV2Called++
                            JSONObject().put("left", true)
                        }
                        else -> error("Unhandled route: $method $path")
                    }
                }
            }
    }

    private fun bootstrapParties(
        groupId: UUID,
        owner: JvmV2Party,
        parties: List<JvmV2Party>,
        snap: GroupSnapshot,
    ) {
        val v2Members = parties.map { it.v2Member() }.sortedBy { it.canonicalUserId }
        val gidLower = groupId.toString().lowercase(Locale.ROOT)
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
        for (p in parties) {
            p.store.save(snap)
            p.vault.transaction {
                p.membership.bootstrapFromPacketInTransaction(packet, owner.id, snap)
            }
        }
    }

    private fun newCoordinator(party: JvmV2Party, relay: InMemoryV2Relay): GroupsV2Coordinator =
        GroupsV2Coordinator(
            account = party.id,
            api = GroupsAPI(relay.transportFor(party), party.device),
            store = party.store,
            membership = party.membership,
            senderKeys = party.senderKeys,
            workDispatcher = Dispatchers.Unconfined,
        )

    @Test
    fun concurrentSendBeforeSyncNeverSkipsUnsyncedPeerBroadcastOrControl() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.ADMIN, pairwiseShared = shared)
        val charlie = JvmV2Party(name = "Charlie", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay =
            InMemoryV2Relay(
                groupId,
                epoch = 1,
                parties = mutableListOf(alice, bob),
                initialSeq = 10L,
            )
        val snap = relay.snapshot(lastAckedSeq = 10L)
        bootstrapParties(groupId, alice, listOf(alice, bob), snap)

        val aliceCoord = newCoordinator(alice, relay)
        val bobCoord = newCoordinator(bob, relay)

        // Both Alice and Bob are caught up at local cursor = 10 and have exchanged SKDMs.
        alice.senderKeys.saveBroadcastCursor(groupId, 10L)
        bob.senderKeys.saveBroadcastCursor(groupId, 10L)
        aliceCoord.distributeMissingSkdms(snap, nowMs = now)
        bobCoord.distributeMissingSkdms(snap, nowMs = now)
        relay.deliverPendingSkdmsTo(bob, bobCoord, snap, now)
        relay.deliverPendingSkdmsTo(alice, aliceCoord, snap, now)

        // 1. Bob posts broadcast seq=11 BEFORE Alice syncs!
        val bobMsgId = UUID.randomUUID()
        val bobMsg =
            GroupMessage(
                id = bobMsgId,
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = bob.id,
                text = "Peer broadcast at seq 11",
                createdAt = now + 100L,
                delivery = GroupDelivery.QUEUED,
            )
        val bobReceipt = bobCoord.sendBroadcastMessage(snap, bobMsg, nowMs = now + 100L)
        assertEquals(11L, bobReceipt.seq)
        // Bob WAS caught up at 10, so contiguous send advances Bob's local cursor cleanly to 11!
        assertEquals(11L, bob.senderKeys.broadcastCursor(groupId))

        // 2. Alice concurrently sends seq=12 WITHOUT having synced seq=11!
        val aliceMsgId = UUID.randomUUID()
        val aliceMsg =
            GroupMessage(
                id = aliceMsgId,
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = alice.id,
                text = "Local concurrent send at seq 12",
                createdAt = now + 200L,
                delivery = GroupDelivery.QUEUED,
            )
        val aliceReceipt = aliceCoord.sendBroadcastMessage(snap, aliceMsg, nowMs = now + 200L)
        assertEquals(12L, aliceReceipt.seq)

        // P0-1 INVARIANT: Alice's local cursor MUST stay at 10 (NEVER fast-forward to 12)!
        assertEquals(10L, alice.senderKeys.broadcastCursor(groupId))
        assertEquals(12L, alice.store.message(groupId, aliceMsgId)?.broadcastSeq)

        // 3. Even if snapshot carries a stale/fast-forwarded server lastAckedSeq=12, Alice's sync
        // MUST use her local cursor (10), fetch [11, 12], apply Bob's 11, deduplicate her own 12,
        // and advance cursor + ACK to 12!
        val synced =
            aliceCoord.syncGroupBroadcasts(snap.copy(lastAckedSeq = 12L), nowMs = now + 300L)
        assertEquals(listOf(bobMsgId), synced.map { it.id })
        assertEquals(10L, relay.fetchedAfterSeqs.last().second)
        assertEquals("Peer broadcast at seq 11", alice.store.message(groupId, bobMsgId)?.text)
        assertEquals(1, alice.store.messages(groupId).count { it.id == aliceMsgId })
        assertEquals(12L, alice.senderKeys.broadcastCursor(groupId))
        assertEquals(12L, relay.ackedSeqs.last().second)

        // 4. CompactGroupControl concurrent send-before-sync: Admin Bob adds Charlie at seq=13
        // (rev 1 -> 2), Alice concurrently sends seq=14 before syncing -> Alice MUST NOT skip 13
        // and MUST advance her local approved roster to rev 2 with matching hash!
        val prevMembers = listOf(alice.v2Member(), bob.v2Member()).sortedBy { it.canonicalUserId }
        val nextMembers = (prevMembers + charlie.v2Member()).sortedBy { it.canonicalUserId }
        val gidLower = groupId.toString().lowercase(Locale.ROOT)
        val addCtrl =
            CompactGroupControl(
                groupId = gidLower,
                action = CompactGroupControlAction.ADD,
                epoch = 1,
                fromRevision = 1,
                toRevision = 2,
                prevRosterHash = GroupsV2RosterHash.compute(gidLower, 1, prevMembers),
                nextRosterHash = GroupsV2RosterHash.compute(gidLower, 2, nextMembers),
                delta = CompactGroupControlDelta(added = listOf(charlie.v2Member())),
                actorId = bob.id.toString().lowercase(Locale.ROOT),
            )
        val ctrlReceipt = bobCoord.sendCompactControl(snap, addCtrl, nowMs = now + 400L)
        assertEquals(13L, ctrlReceipt.seq)

        val aliceMsg2Id = UUID.randomUUID()
        val aliceReceipt2 =
            aliceCoord.sendBroadcastMessage(
                snap,
                aliceMsg.copy(
                    id = aliceMsg2Id,
                    text = "Concurrent send during control",
                    createdAt = now + 500L,
                ),
                nowMs = now + 500L,
            )
        assertEquals(14L, aliceReceipt2.seq)
        assertEquals(12L, alice.senderKeys.broadcastCursor(groupId))

        aliceCoord.syncGroupBroadcasts(snap.copy(lastAckedSeq = 14L), nowMs = now + 600L)
        assertEquals(2, alice.membership.current(groupId)?.revision)
        assertTrue(alice.membership.current(groupId)?.contains(charlie.id) == true)
        assertEquals(14L, alice.senderKeys.broadcastCursor(groupId))
        assertNull(alice.vault.rawValue("group-membership-conflict", groupId.toString()))
    }

    @Test
    fun concurrentSendAtZeroInitialCursorPinsZeroAndNeverSkipsSeq1() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay =
            InMemoryV2Relay(
                groupId,
                epoch = 1,
                parties = mutableListOf(alice, bob),
                initialSeq = 0L,
            )
        val snap = relay.snapshot(lastAckedSeq = 0L)
        bootstrapParties(groupId, alice, listOf(alice, bob), snap)

        val aliceCoord = newCoordinator(alice, relay)
        val bobCoord = newCoordinator(bob, relay)
        aliceCoord.distributeMissingSkdms(snap, nowMs = now)
        bobCoord.distributeMissingSkdms(snap, nowMs = now)
        relay.deliverPendingSkdmsTo(bob, bobCoord, snap, now)
        relay.deliverPendingSkdmsTo(alice, aliceCoord, snap, now)

        val bobMsgId = UUID.randomUUID()
        bobCoord.sendBroadcastMessage(
            snap,
            GroupMessage(
                bobMsgId,
                groupId,
                1,
                1,
                bob.id,
                "First message at seq 1",
                now + 10L,
                GroupDelivery.QUEUED,
            ),
            nowMs = now + 10L,
        )
        // Alice never synced before (broadcastCursorOrNull == null) and sends seq=2!
        assertNull(alice.senderKeys.broadcastCursorOrNull(groupId))
        val aliceReceipt =
            aliceCoord.sendBroadcastMessage(
                snap,
                GroupMessage(
                    UUID.randomUUID(),
                    groupId,
                    1,
                    1,
                    alice.id,
                    "Seq 2",
                    now + 20L,
                    GroupDelivery.QUEUED,
                ),
                nowMs = now + 20L,
            )
        assertEquals(2L, aliceReceipt.seq)
        // Cursor MUST be pinned to 0L so even a server lastAckedSeq=2 cannot skip seq=1!
        assertEquals(0L, alice.senderKeys.broadcastCursorOrNull(groupId))

        val synced = aliceCoord.syncGroupBroadcasts(snap.copy(lastAckedSeq = 2L), nowMs = now + 30L)
        assertEquals(listOf(bobMsgId), synced.map { it.id })
        assertEquals(2L, alice.senderKeys.broadcastCursor(groupId))
    }

    @Test
    fun coordinatorDeltaSyncBackoffOutOfOrderControlReplayAndUpgradeLifecycle() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.ADMIN, pairwiseShared = shared)
        val charlie = JvmV2Party(name = "Charlie", role = GroupRole.MEMBER, pairwiseShared = shared)
        val dave = JvmV2Party(name = "Dave", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay =
            InMemoryV2Relay(groupId, epoch = 2, parties = mutableListOf(alice, bob, charlie, dave))
        val fullSnap = relay.snapshot()
        bootstrapParties(groupId, alice, listOf(alice, bob, charlie, dave), fullSnap)

        val aliceCoord = newCoordinator(alice, relay)
        val bobCoord = newCoordinator(bob, relay)

        // 1. ensureFullRoster expands compact summary & syncRosterDelta preserves roster on
        // unchanged
        val compact = fullSnap.copy(members = emptyList(), isCompactSummary = true)
        val expanded = aliceCoord.ensureFullRoster(compact)
        assertFalse(expanded.isCompactSummary)
        assertEquals(4, expanded.members.size)

        val unchanged = aliceCoord.syncRosterDelta(expanded)
        assertEquals(4, unchanged.members.size)

        // 2. Bounded SKDM skip/backoff: Charlie blocked, Dave transient queue_full
        relay.blockedClaimUsers.add(charlie.id)
        relay.transientClaimSkipUsers.add(dave.id)
        val dist1 = aliceCoord.distributeMissingSkdms(expanded, nowMs = now)
        assertTrue(dist1.rotated)
        assertEquals(1, dist1.deliveredCount) // Bob delivered
        assertTrue(alice.senderKeys.peerSkipState(groupId, charlie.id)?.isBlocked == true)
        assertFalse(alice.senderKeys.peerSkipState(groupId, dave.id)?.isBlocked == true)

        // Second call within 60s backoff -> ZERO claims/SKDMs sent!
        relay.keyClaimCalls.clear()
        relay.skdmPostCalls.clear()
        val dist2 = aliceCoord.distributeMissingSkdms(expanded, nowMs = now + 10_000L)
        assertEquals(0, dist2.deliveredCount)
        assertTrue(relay.keyClaimCalls.isEmpty())
        assertTrue(relay.skdmPostCalls.isEmpty())

        // After 61s backoff expiry, Dave recovers while blocked Charlie stays skipped!
        relay.transientClaimSkipUsers.remove(dave.id)
        val dist3 = aliceCoord.distributeMissingSkdms(expanded, nowMs = now + 61_000L)
        assertEquals(1, dist3.deliveredCount)
        assertFalse(relay.keyClaimCalls.any { charlie.id in it.second })

        // 3. Out-of-order CompactGroupControl replay (rev 2->3 arrives BEFORE rev 1->2)!
        relay.deliverPendingSkdmsTo(bob, bobCoord, expanded, now)
        val m1 =
            listOf(alice, bob, charlie, dave).map { it.v2Member() }.sortedBy { it.canonicalUserId }
        val m2 = listOf(alice, bob, charlie).map { it.v2Member() }.sortedBy { it.canonicalUserId }
        val m3 = listOf(alice, bob).map { it.v2Member() }.sortedBy { it.canonicalUserId }
        val gidLower = groupId.toString().lowercase(Locale.ROOT)
        val ctrl1To2 =
            CompactGroupControl(
                groupId = gidLower,
                action = CompactGroupControlAction.REMOVE,
                epoch = 2,
                fromRevision = 1,
                toRevision = 2,
                prevRosterHash = GroupsV2RosterHash.compute(gidLower, 1, m1),
                nextRosterHash = GroupsV2RosterHash.compute(gidLower, 2, m2),
                delta =
                    CompactGroupControlDelta(
                        removed = listOf(dave.id.toString().lowercase(Locale.ROOT))
                    ),
                actorId = alice.id.toString().lowercase(Locale.ROOT),
                rotateSenderKey = true,
            )
        val ctrl2To3 =
            CompactGroupControl(
                groupId = gidLower,
                action = CompactGroupControlAction.REMOVE,
                epoch = 2,
                fromRevision = 2,
                toRevision = 3,
                prevRosterHash = GroupsV2RosterHash.compute(gidLower, 2, m2),
                nextRosterHash = GroupsV2RosterHash.compute(gidLower, 3, m3),
                delta =
                    CompactGroupControlDelta(
                        removed = listOf(charlie.id.toString().lowercase(Locale.ROOT))
                    ),
                actorId = alice.id.toString().lowercase(Locale.ROOT),
                rotateSenderKey = true,
            )
        // Post rev 2->3 FIRST, then rev 1->2!
        aliceCoord.sendCompactControl(expanded, ctrl2To3, nowMs = now + 70_000L)
        relay.deliverPendingSkdmsTo(bob, bobCoord, expanded, now + 70_000L)
        bobCoord.syncGroupBroadcasts(expanded, nowMs = now + 71_000L)
        assertEquals(1, bob.membership.current(groupId)?.revision)
        assertEquals(1, bob.senderKeys.allQuarantined(groupId).size)

        // Now rev 1->2 arrives -> BOTH rev 1->2 AND quarantined rev 2->3 apply cleanly!
        aliceCoord.sendCompactControl(expanded, ctrl1To2, nowMs = now + 72_000L)
        relay.deliverPendingSkdmsTo(bob, bobCoord, expanded, now + 72_000L)
        bobCoord.syncGroupBroadcasts(expanded, nowMs = now + 73_000L)
        assertEquals(3, bob.membership.current(groupId)?.revision)
        assertTrue(bob.senderKeys.allQuarantined(groupId).isEmpty())

        // 4. setPushLevel + maybeUpgradeToV2 + approveJoinRequests + declineJoinRequest
        val muted = aliceCoord.setPushLevel(expanded, GroupPushLevel.MUTED)
        assertEquals(GroupPushLevel.MUTED, muted.pushLevel)
        assertTrue(alice.store.preferences(groupId).muted)

        val v1Snap = expanded.copy(protocolVersion = 1)
        assertNull(aliceCoord.maybeUpgradeToV2(v1Snap, serverProtocolVersion = 1))
        assertNull(
            aliceCoord.maybeUpgradeToV2(
                v1Snap,
                serverProtocolVersion = 2,
                activeMemberDeviceVersions = listOf(1, 2),
            )
        )
        relay.failUpgradeCode = "group_upgrade_not_ready"
        assertNull(
            aliceCoord.maybeUpgradeToV2(
                v1Snap,
                serverProtocolVersion = 2,
                activeMemberDeviceVersions = listOf(2, 2),
            )
        )
        relay.failUpgradeCode = null
        val upgraded =
            aliceCoord.maybeUpgradeToV2(
                v1Snap,
                serverProtocolVersion = 2,
                activeMemberDeviceVersions = listOf(2, 2),
            )
        assertEquals(2, upgraded?.protocolVersion)

        val joiner = JvmV2Party(name = "Eve", role = GroupRole.MEMBER, pairwiseShared = shared)
        val jrId = UUID.randomUUID()
        val declineJrId = UUID.randomUUID()
        relay.joinRequests +=
            GroupJoinRequest(jrId, joiner.id, now, "2027-01-01T00:00:00Z", "pending")
        relay.joinRequests +=
            GroupJoinRequest(declineJrId, UUID.randomUUID(), now, "2027-01-01T00:00:00Z", "pending")
        val withJoinReqs = relay.snapshot()
        relay.parties += joiner
        val declinedSnap = aliceCoord.declineJoinRequest(withJoinReqs, declineJrId)
        assertFalse(declinedSnap.joinRequests.any { it.id == declineJrId })
        val approvedSnap =
            aliceCoord.approveJoinRequests(declinedSnap, listOf(jrId), nowMs = now + 80_000L)
        assertTrue(approvedSnap.members.any { it.id == joiner.id })
        assertTrue(alice.membership.current(groupId)?.contains(joiner.id) == true)

        // 5. handleSkdmRequested invalidates single peer without rotating local Sender Key gen!
        val genBefore = alice.senderKeys.meta(groupId)!!.keyGeneration
        aliceCoord.handleSkdmRequested(approvedSnap, bob.id)
        assertEquals(genBefore, alice.senderKeys.meta(groupId)!!.keyGeneration)
    }

    @Test
    fun mutationBridgeBuildsAllCompactControlsAndRoutesV2MutationsCleanly() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.MEMBER, pairwiseShared = shared)
        val charlie = JvmV2Party(name = "Charlie", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay = InMemoryV2Relay(groupId, epoch = 1, parties = mutableListOf(alice, bob))
        val snap = relay.snapshot()
        bootstrapParties(groupId, alice, listOf(alice, bob), snap)
        val aliceCoord = newCoordinator(alice, relay)
        val aliceApi = GroupsAPI(relay.transportFor(alice), alice.device)
        val prev =
            listOf(
                GroupApprovedPerson(alice.id, GroupRole.OWNER),
                GroupApprovedPerson(bob.id, GroupRole.MEMBER),
            )
        val titleKey = ByteArray(32) { 0x33 }

        // Test ALL 7 GroupControlActions via buildCompactControlFromTransition!
        val addTransition =
            GroupRosterTransition(
                alice.id,
                GroupControlAction.ADD,
                charlie.id,
                1,
                2,
                1,
                prev,
                prev + GroupApprovedPerson(charlie.id, GroupRole.MEMBER),
                titleKey = titleKey,
            )
        val addCompact = buildCompactControlFromTransition(snap, addTransition)!!
        assertEquals(CompactGroupControlAction.ADD, addCompact.action)
        assertFalse(addCompact.rotateSenderKey)
        assertNotNull(addCompact.titleKeyB64)

        val roleCompact =
            buildCompactControlFromTransition(
                snap,
                GroupRosterTransition(
                    alice.id,
                    GroupControlAction.ROLE,
                    bob.id,
                    1,
                    2,
                    1,
                    prev,
                    listOf(
                        GroupApprovedPerson(alice.id, GroupRole.OWNER),
                        GroupApprovedPerson(bob.id, GroupRole.ADMIN),
                    ),
                    newRole = GroupRole.ADMIN,
                ),
            )!!
        assertEquals(CompactGroupControlAction.ROLE_CHANGED, roleCompact.action)
        assertEquals(GroupsV2Role.ADMIN, roleCompact.delta.roleChanges.single().newRole)

        val transferCompact =
            buildCompactControlFromTransition(
                snap,
                GroupRosterTransition(
                    alice.id,
                    GroupControlAction.TRANSFER,
                    bob.id,
                    1,
                    2,
                    1,
                    prev,
                    listOf(
                        GroupApprovedPerson(alice.id, GroupRole.ADMIN),
                        GroupApprovedPerson(bob.id, GroupRole.OWNER),
                    ),
                ),
            )!!
        assertEquals(CompactGroupControlAction.ROLE_CHANGED, transferCompact.action)
        assertEquals(2, transferCompact.delta.roleChanges.size)

        val renameCompact =
            buildCompactControlFromTransition(
                snap,
                GroupRosterTransition(
                    alice.id,
                    GroupControlAction.RENAME,
                    alice.id,
                    1,
                    2,
                    1,
                    prev,
                    prev,
                    titleKey = titleKey,
                ),
            )!!
        assertEquals(CompactGroupControlAction.TITLE_ROTATED, renameCompact.action)
        assertTrue(renameCompact.delta.titleRotated)

        val resyncCompact =
            buildCompactControlFromTransition(
                snap,
                GroupRosterTransition(
                    alice.id,
                    GroupControlAction.RESYNC,
                    bob.id,
                    1,
                    1,
                    1,
                    prev,
                    prev,
                ),
            )!!
        assertEquals(CompactGroupControlAction.RESYNC, resyncCompact.action)
        assertTrue(resyncCompact.delta.resync)

        // applyAndBroadcastV2JoinApproval applies ADD, clears plan/recovery, broadcasts control!
        val recovery = GroupsRecoveryJournal(alice.vault)
        val joinPlan =
            GroupJoinApprovalPlan(UUID.randomUUID(), snap, addTransition, alice.device.id)
        val joinScope = "$groupId/${charlie.id}"
        alice.vault.transaction {
            alice.vault.put("group-join-plan", joinScope, GroupsStore.bytes(joinPlan.json()))
        }
        relay.parties += charlie
        val joinHandled =
            applyAndBroadcastV2JoinApproval(
                account = alice.id,
                store = alice.store,
                membership = alice.membership,
                recovery = recovery,
                v2 = aliceCoord,
                plan = joinPlan,
                scope = joinScope,
                blockedPeers = emptySet(),
                nowMs = now,
            )
        assertTrue(joinHandled)
        assertNull(alice.vault.rawValue("group-join-plan", joinScope))
        assertEquals(2, alice.membership.current(groupId)?.revision)

        // applyAndBroadcastV2ChangeControl on REMOVE rotates Sender Key & applies rev 2->3!
        val genBeforeRemove = alice.senderKeys.meta(groupId)!!.keyGeneration
        val removeTransition =
            GroupRosterTransition(
                alice.id,
                GroupControlAction.REMOVE,
                charlie.id,
                2,
                3,
                2,
                prev + GroupApprovedPerson(charlie.id, GroupRole.MEMBER),
                prev,
            )
        relay.parties.remove(charlie)
        val removeCompact =
            applyAndBroadcastV2ChangeControl(
                account = alice.id,
                store = alice.store,
                membership = alice.membership,
                v2 = aliceCoord,
                previousGroup = snap.copy(epoch = 2),
                updatedGroup = relay.snapshot(),
                change = removeTransition,
                blockedPeers = emptySet(),
                nowMs = now + 100L,
            )
        assertNotNull(removeCompact)
        assertTrue(removeCompact!!.rotateSenderKey)
        assertEquals(genBeforeRemove + 1, alice.senderKeys.meta(groupId)!!.keyGeneration)
        assertEquals(3, alice.membership.current(groupId)?.revision)

        // broadcastV2LeaveAndCallApi broadcasts LEAVE compact control and invokes /leave!
        val leaveTransition =
            GroupRosterTransition(
                bob.id,
                GroupControlAction.LEAVE,
                bob.id,
                3,
                4,
                2,
                prev,
                listOf(GroupApprovedPerson(alice.id, GroupRole.OWNER)),
            )
        val leavePlan =
            GroupMutationPlan(
                snap.copy(epoch = 2),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "POST",
                "/leave",
                emptyMap(),
                alice.membership.current(groupId),
                alice.device.id,
            )
        broadcastV2LeaveAndCallApi(
            aliceApi,
            aliceCoord,
            leavePlan,
            leaveTransition,
            emptySet(),
            now + 200L,
        )
        assertEquals(1, relay.leaveV2Called)
    }

    @Test
    fun broadcastCodecForwardCompatMediaGrantMissingChainClassificationAndAllVaultKinds() {
        // 1. Forward-compatibility: unknown future JSON fields decode cleanly in Broadcast & SKDM!
        val groupId = UUID.randomUUID()
        val senderId = UUID.randomUUID()
        val senderDeviceId = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val nowMs = 1_765_670_450_000L
        val futureBroadcastJson =
            JSONObject()
                .put("kind", GroupV2BroadcastPayload.WIRE_KIND)
                .put("version", 1)
                .put("message_id", msgId.toString())
                .put("group_id", groupId.toString())
                .put("sender_id", senderId.toString())
                .put("sender_device_id", senderDeviceId.toString())
                .put("epoch", 3)
                .put("membership_revision", 2)
                .put("created_at_ms", nowMs)
                .put("text", "Forward-compatible fallback caption")
                .put("future_poll_v2", JSONObject().put("options", JSONArray().put("A").put("B")))
                .put("future_flag", true)
                .toString()
        val snap =
            GroupSnapshot(
                id = groupId,
                title = "Room",
                epoch = 3,
                state = "active",
                members =
                    listOf(
                        GroupMember(senderId, "Alice", "alice", GroupRole.OWNER, 1, senderDeviceId)
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        val item =
            BroadcastItem(
                seq = 5L,
                messageId = msgId,
                senderId = senderId,
                senderDeviceId = senderDeviceId,
                epoch = 3,
                kind = "message",
                cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                ciphertextB64 = "",
                attachmentIds = emptyList(),
                silent = false,
                createdAtMs = nowMs,
                expiresAt = "",
            )
        val decoded =
            GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                snap,
                item,
                futureBroadcastJson.toByteArray(Charsets.UTF_8),
                nowMs,
            )
        assertEquals("Forward-compatible fallback caption", decoded.message.text)

        val futureSkdmJson =
            JSONObject()
                .put("kind", GroupV2SKDMPayload.WIRE_KIND)
                .put("version", 1)
                .put("group_id", groupId.toString())
                .put("distribution_id", groupId.toString())
                .put("sender_id", senderId.toString())
                .put("sender_device_id", senderDeviceId.toString())
                .put("key_generation", 2)
                .put("skdm_b64", Base64.getEncoder().encodeToString(ByteArray(40) { 7 }))
                .put("future_pq_hint", "v2")
                .toString()
        val skdmParsed = GroupV2SKDMPayload.decode(futureSkdmJson.toByteArray(Charsets.UTF_8))
        assertEquals(2, skdmParsed.keyGeneration)

        // 2. GroupMediaGrant attachment_ids deduplication & cap (max 8)
        val attIds = List(10) { UUID.randomUUID() }
        val mediaReq =
            BroadcastSendRequest(
                messageId = msgId,
                expectedEpoch = 3,
                ciphertext = ByteArray(64) { 1 },
                attachmentIds = attIds.take(BroadcastSendRequest.MAX_ATTACHMENT_IDS),
            )
        assertEquals(8, mediaReq.toJson().getJSONArray("attachment_ids").length())
        assertThrows(IllegalArgumentException::class.java) {
            BroadcastSendRequest(
                    messageId = msgId,
                    expectedEpoch = 3,
                    ciphertext = ByteArray(64) { 1 },
                    attachmentIds = attIds,
                )
                .toJson()
        }

        // 3. Missing sender-key state classification distinguishes rotation race vs tamper!
        assertTrue(
            GroupsV2SenderKeys.isMissingSenderKeyStateMessage(
                "missing sender key state for distribution ID $groupId with chain ID 42"
            )
        )
        assertTrue(
            GroupsV2SenderKeys.isMissingSenderKeyStateMessage(
                "could not find chain ID 99 (known chain IDs: [1])"
            )
        )
        assertTrue(
            GroupsV2SenderKeys.isMissingSenderKeyStateMessage(
                "invalid sender key session with distribution ID $groupId"
            )
        )
        assertFalse(
            GroupsV2SenderKeys.isMissingSenderKeyStateMessage("Signature verification failed")
        )
        assertFalse(GroupsV2SenderKeys.isMissingSenderKeyStateMessage("decryption failed"))
        assertFalse(GroupsV2SenderKeys.isMissingSenderKeyStateMessage(null))

        // 4. Canonical ALL_VAULT_KINDS includes group-sk-count & group-sk-skip (P1-5)
        assertTrue("group-sk-count" in GroupsV2SenderKeys.ALL_VAULT_KINDS)
        assertTrue("group-sk-skip" in GroupsV2SenderKeys.ALL_VAULT_KINDS)
        assertTrue("sender-key" in GroupsV2SenderKeys.ALL_VAULT_KINDS)
        assertTrue("group-sk-meta" in GroupsV2SenderKeys.ALL_VAULT_KINDS)
        assertTrue("group-sk-peer" in GroupsV2SenderKeys.ALL_VAULT_KINDS)
        assertTrue("group-skdm-envelope" in GroupsV2SenderKeys.ALL_VAULT_KINDS)
        assertTrue("group-broadcast-quarantine" in GroupsV2SenderKeys.ALL_VAULT_KINDS)
        assertTrue("group-broadcast-cursor" in GroupsV2SenderKeys.ALL_VAULT_KINDS)
    }

    @Test
    fun undecryptableBroadcastQuarantinedStrictlyBeforeAckAndReplayedAfterColdSkdm() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay =
            InMemoryV2Relay(
                groupId = groupId,
                epoch = 1,
                parties = mutableListOf(alice, bob),
                initialSeq = 0L,
            )
        val snap = relay.snapshot()
        bootstrapParties(groupId, alice, listOf(alice, bob), snap)

        val aliceCoord = newCoordinator(alice, relay)

        // Alice distributes her SKDM (held in relay.pendingSkdms[bob.id]) and sends a broadcast.
        val sent =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = alice.id,
                text = "Quarantine before ack!",
                createdAt = now,
                delivery = GroupDelivery.QUEUED,
            )
        aliceCoord.sendBroadcastMessage(snap, sent, nowMs = now)
        val skdmWire = relay.pendingSkdms[bob.id]?.single()
        assertNotNull("Alice must have uploaded SKDM for Bob", skdmWire)

        // Wrap Bob's transport so we verify quarantine persistence AT THE EXACT MOMENT POST /ack
        // is invoked on the wire (proving quarantine ALWAYS happens before ackBroadcast).
        val baseTransport = relay.transportFor(bob)
        var quarantinedBeforeAck = false
        var ackCalls = 0
        val observingTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    if (method == "POST" && path == "/v1/groups/$groupId/broadcast/ack") {
                        ackCalls++
                        quarantinedBeforeAck =
                            bob.senderKeys.allQuarantined(groupId).any { it.messageId == sent.id }
                    }
                    return baseTransport.request(method, path, body, device, query)
                }
            }
        val bobCoord =
            GroupsV2Coordinator(
                account = bob.id,
                api = GroupsAPI(observingTransport, bob.device),
                store = bob.store,
                membership = bob.membership,
                senderKeys = bob.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
            )

        // Bob syncs broadcasts BEFORE receiving Alice's SKDM -> message cannot decrypt yet and
        // MUST stay quarantined without ACKing past seq 1.
        val beforeSkdm = bobCoord.syncGroupBroadcasts(snap, nowMs = now + 100L)
        assertTrue("Undecryptable message must not commit before SKDM", beforeSkdm.isEmpty())
        assertEquals(0, ackCalls)
        assertFalse(quarantinedBeforeAck)
        assertEquals(0L, bob.senderKeys.broadcastCursor(groupId))
        assertNull(bob.senderKeys.ackedBroadcastCursorOrNull(groupId))
        assertTrue(bob.senderKeys.allQuarantined(groupId).any { it.messageId == sent.id })
        assertTrue(
            "Bob must request missing SKDM from Alice",
            relay.skdmRequests.any { (requester, senders) ->
                requester == bob.id && alice.id in senders
            },
        )

        // Simulate cold start: Bob receives Alice's SKDM before group snapshot is cached in store
        // (remove cached snapshot temporarily, pass group = null). SKDM installs key, returns
        // empty.
        bob.vault.transaction { bob.vault.remove("group-roster", groupId.toString()) }
        val skdmIncoming = GroupIncoming.parse(skdmWire!!, bob.id)
        val coldRecovered =
            bobCoord.receiveSkdmEnvelope(skdmIncoming, group = null, nowMs = now + 200L)
        assertTrue(coldRecovered.isEmpty())
        assertTrue(
            "Quarantined item must remain stashed until group snapshot is available",
            bob.senderKeys.allQuarantined(groupId).any { it.messageId == sent.id },
        )

        // Once snapshot is cached and syncGroupBroadcasts runs, the message decrypts, quarantine
        // drains, and only THEN is POST /broadcast/ack sent for seq 1.
        bob.store.save(snap)
        val committed = mutableListOf<GroupMessage>()
        val replayed = bobCoord.syncGroupBroadcasts(snap, nowMs = now + 300L) { committed += it }
        assertEquals(1, replayed.size)
        assertEquals(sent.id, replayed.single().id)
        assertEquals("Quarantine before ack!", replayed.single().text)
        assertEquals(1, committed.size)
        assertTrue(
            "Quarantine must be drained after successful replay",
            bob.senderKeys.allQuarantined(groupId).isEmpty(),
        )
        assertEquals(1, ackCalls)
        assertEquals(1L, bob.senderKeys.broadcastCursor(groupId))
        assertEquals(1L, bob.senderKeys.ackedBroadcastCursorOrNull(groupId))
        assertEquals("Quarantine before ack!", bob.store.message(groupId, sent.id)?.text)
    }

    @Test
    fun rc5Gate4eStaleSnapshotDefersSkdmReceiptUntilFullRefreshAndResolvesTitle() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay =
            InMemoryV2Relay(
                groupId = groupId,
                epoch = 2,
                parties = mutableListOf(alice, bob),
                initialSeq = 0L,
            )
        val rotatedKey = GroupTitleCrypto.newKey()
        val encTitle = GroupTitleCrypto.encrypt("RC5 Live Room", rotatedKey)
        val serverSnap = relay.snapshot().copy(title = "", encryptedTitle = encTitle)
        bootstrapParties(groupId, alice, listOf(alice, bob), serverSnap)
        alice.vault.transaction {
            GroupTitleCrypto.saveKeyInTransaction(rotatedKey, 2, groupId, alice.vault)
        }
        // Clear Bob's local auth, title key, and snapshot to simulate post-`pm clear` takeover.
        bob.vault.transaction {
            bob.membership.clearActiveAuthorizationInTransaction(groupId)
            bob.vault.remove("group-title-key", groupId.toString())
            bob.vault.remove("group-roster", groupId.toString())
        }
        val aliceCoord = newCoordinator(alice, relay)
        aliceCoord.handleSkdmRequested(serverSnap, bob.id)
        val skdmWire = relay.pendingSkdms[bob.id]?.single()
        assertNotNull("Alice must send SKDM + bootstrap packet to Bob", skdmWire)
        val skdmIncoming = GroupIncoming.parse(skdmWire!!, bob.id)

        // Simulate Bob right after `pm clear`: no approved roster, no title key, stale epoch 1
        // snap.
        val staleSnap = serverSnap.copy(epoch = 1, isCompactSummary = true, members = emptyList())
        val baseTransport = relay.transportFor(bob)
        var fullDetailFetched = false
        val detailTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    if (method == "GET" && path == "/v1/groups/$groupId") {
                        assertFalse(
                            "Full refresh must omit since_epoch",
                            query.containsKey("since_epoch"),
                        )
                        fullDetailFetched = true
                        return snapshotWireJson(serverSnap)
                    }
                    return baseTransport.request(method, path, body, device, query)
                }
            }
        val bobCoord =
            GroupsV2Coordinator(
                account = bob.id,
                api = GroupsAPI(detailTransport, bob.device),
                store = bob.store,
                membership = bob.membership,
                senderKeys = bob.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
            )

        // Step 1: Sync receive against stale/compact snapshot MUST NOT ACK group-receipt!
        bobCoord.receiveSkdmEnvelope(skdmIncoming, group = staleSnap, nowMs = now)
        assertNull(bob.membership.current(groupId))
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isNotEmpty())
        assertNull(
            bob.vault.transaction {
                bob.vault.get("group-receipt", skdmIncoming.routed.envelope.id.toString())
            }
        )

        // Re-delivery before bootstrap finishes must also NOT prematurely write group-receipt.
        bobCoord.receiveSkdmEnvelope(skdmIncoming, group = null, nowMs = now + 10L)
        assertNull(
            bob.vault.transaction {
                bob.vault.get("group-receipt", skdmIncoming.routed.envelope.id.toString())
            }
        )

        // Step 2: Suspend refresh fetches full snapshot, bootstraps, resolves title, and ACKs!
        var updatedSnap: GroupSnapshot? = null
        bobCoord.receiveSkdmEnvelopeAndRefresh(
            item = skdmIncoming,
            group = staleSnap,
            nowMs = now + 20L,
            onGroupUpdated = { updatedSnap = it },
        )
        assertTrue("Full roster must be fetched", fullDetailFetched)
        assertNotNull(bob.membership.current(groupId))
        assertEquals(2, bob.vault.transaction { bob.membership.storedEpochInTransaction(groupId) })
        assertEquals("RC5 Live Room", updatedSnap?.title)
        assertTrue(rotatedKey.contentEquals(GroupTitleCrypto.loadRecord(groupId, bob.vault)?.key))
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isEmpty())
        assertNotNull(
            bob.vault.transaction {
                bob.vault.get("group-receipt", skdmIncoming.routed.envelope.id.toString())
            }
        )
    }

    @Test
    fun staleNonCompactSnapshotDoesNotDiscardValidRejoinBootstrapPacket() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay = InMemoryV2Relay(groupId, epoch = 2, parties = mutableListOf(alice, bob))
        val snapEpoch2 = relay.snapshot()
        bootstrapParties(groupId, alice, listOf(alice, bob), snapEpoch2)

        // Simulate kick + re-join at epoch 4 while Bob still has a non-compact stale epoch 2 snap.
        relay.epoch = 4
        val snapEpoch4 =
            relay
                .snapshot()
                .copy(
                    epoch = 4,
                    members =
                        listOf(
                            alice.member().copy(joinedEpoch = 1),
                            bob.member().copy(joinedEpoch = 4),
                        ),
                )
        val rotatedKey = GroupTitleCrypto.newKey()
        val encTitle = GroupTitleCrypto.encrypt("Rejoined Room", rotatedKey)
        val freshSnapEpoch4 = snapEpoch4.copy(title = "", encryptedTitle = encTitle)
        alice.vault.transaction {
            GroupTitleCrypto.saveKeyInTransaction(rotatedKey, 4, groupId, alice.vault)
        }
        newCoordinator(alice, relay).handleSkdmRequested(freshSnapEpoch4, bob.id)
        val skdmIncoming = GroupIncoming.parse(relay.pendingSkdms[bob.id]!!.single(), bob.id)

        val baseTransport = relay.transportFor(bob)
        val refreshTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject =
                    if (method == "GET" && path == "/v1/groups/$groupId")
                        snapshotWireJson(freshSnapEpoch4)
                    else baseTransport.request(method, path, body, device, query)
            }
        val bobCoord =
            GroupsV2Coordinator(
                account = bob.id,
                api = GroupsAPI(refreshTransport, bob.device),
                store = bob.store,
                membership = bob.membership,
                senderKeys = bob.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
            )

        // Against stale non-compact epoch 2 snapshot, pending bootstrap MUST NOT be discarded!
        bobCoord.receiveSkdmEnvelope(skdmIncoming, group = snapEpoch2, nowMs = now)
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isNotEmpty())
        assertNull(
            bob.vault.transaction {
                bob.vault.get("group-receipt", skdmIncoming.routed.envelope.id.toString())
            }
        )

        var updated: GroupSnapshot? = null
        bobCoord.receiveSkdmEnvelopeAndRefresh(
            item = skdmIncoming,
            group = snapEpoch2,
            nowMs = now + 50L,
            onGroupUpdated = { updated = it },
        )
        assertEquals(4, bob.vault.transaction { bob.membership.storedEpochInTransaction(groupId) })
        assertEquals("Rejoined Room", updated?.title)
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isEmpty())
        assertNotNull(
            bob.vault.transaction {
                bob.vault.get("group-receipt", skdmIncoming.routed.envelope.id.toString())
            }
        )
    }

    @Test
    fun quietRoomAutoBootstrapThrottleQuarantineRerequestAndPendingSkdmPolling() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val carol = JvmV2Party(name = "Carol", role = GroupRole.ADMIN, pairwiseShared = shared)
        val dave = JvmV2Party(name = "Dave", role = GroupRole.MEMBER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay =
            InMemoryV2Relay(
                groupId = groupId,
                epoch = 1,
                parties = mutableListOf(alice, carol, dave, bob),
            )
        val snap = relay.snapshot()
        val clock = AtomicLong(100_000L)
        val bobCoord =
            GroupsV2Coordinator(
                account = bob.id,
                api = GroupsAPI(relay.transportFor(bob), bob.device),
                store = bob.store,
                membership = bob.membership,
                senderKeys = bob.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
                monoClockMs = { clock.get() },
                wallClockMs = { 1_765_670_400_000L },
            )

        // Carol is blocked in vault -> only Alice (owner) must be targeted; Dave (member) excluded.
        bob.vault.transaction { bob.vault.put("blocked", carol.id.toString(), byteArrayOf(1)) }
        assertTrue(bobCoord.bootstrapRecovery.requestBootstrapIfNeeded(snap, emptySet()))
        assertTrue(bobCoord.bootstrapRecovery.isBootstrapSyncPending(groupId))
        assertEquals(1, relay.skdmRequests.size)
        assertEquals(listOf(alice.id), relay.skdmRequests.single().second)

        // Throttled within 60s.
        clock.addAndGet(59_999L)
        assertFalse(bobCoord.bootstrapRecovery.requestBootstrapIfNeeded(snap, emptySet()))
        assertEquals(1, relay.skdmRequests.size)

        // Allowed again at >= 60s.
        clock.addAndGet(1L)
        assertTrue(bobCoord.bootstrapRecovery.requestBootstrapIfNeeded(snap, emptySet()))
        assertEquals(2, relay.skdmRequests.size)

        // Quarantine sender re-request after bootstrap targets unblocked quarantined sender only.
        bootstrapParties(groupId, alice, listOf(alice, carol, dave, bob), snap)
        assertFalse(bobCoord.bootstrapRecovery.requestBootstrapIfNeeded(snap, emptySet()))
        assertFalse(bobCoord.bootstrapRecovery.isBootstrapSyncPending(groupId))
        val qUnblocked =
            QuarantinedBroadcast(
                groupId = groupId,
                seq = 1L,
                messageId = UUID.randomUUID(),
                senderId = dave.id,
                senderDeviceId = dave.device.id,
                epoch = 1,
                kind = "message",
                cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                ciphertextB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 0x11 }),
                attachmentIds = emptyList(),
                silent = false,
                createdAtMs = 1_765_670_400_000L,
                quarantinedAtMs = 1_765_670_400_000L,
            )
        bob.senderKeys.quarantineBroadcast(qUnblocked)
        bob.senderKeys.quarantineBroadcast(qUnblocked.copy(seq = 2L, senderId = carol.id))
        assertTrue(bobCoord.bootstrapRecovery.rerequestQuarantinedSenders(snap, emptySet()))
        assertEquals(3, relay.skdmRequests.size)
        assertEquals(listOf(dave.id), relay.skdmRequests.last().second)

        // GET /v1/groups/skdm-requests tolerates 404 and parses +00:00 ISO-8601 on 200.
        val aliceBase = relay.transportFor(alice)
        val transport404 =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    if (method == "GET" && path == "/v1/groups/skdm-requests") {
                        throw ServiceFailure(404, "not_found")
                    }
                    return aliceBase.request(method, path, body, device, query)
                }
            }
        assertTrue(GroupsV2Api(transport404, alice.device).pendingSkdmRequests().isEmpty())

        val transport200 =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    if (method == "GET" && path == "/v1/groups/skdm-requests") {
                        return JSONObject()
                            .put(
                                "requests",
                                JSONArray()
                                    .put(
                                        JSONObject()
                                            .put("group_id", groupId.toString())
                                            .put("requester_id", bob.id.toString())
                                            .put("requester_device_id", bob.device.id.toString())
                                            .put("requested_at", "2026-12-20T12:34:56+00:00")
                                    ),
                            )
                    }
                    return aliceBase.request(method, path, body, device, query)
                }
            }
        val parsed = GroupsV2Api(transport200, alice.device).pendingSkdmRequests()
        assertEquals(1, parsed.size)
        assertEquals(
            Instant.parse("2026-12-20T12:34:56Z").toEpochMilli(),
            parsed.single().requestedAtMs,
        )
        val aliceCoord =
            GroupsV2Coordinator(
                account = alice.id,
                api = GroupsAPI(transport200, alice.device),
                store = alice.store,
                membership = alice.membership,
                senderKeys = alice.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
            )
        // Blocked requester in vault must be skipped.
        alice.vault.transaction { alice.vault.put("blocked", bob.id.toString(), byteArrayOf(1)) }
        aliceCoord.pollAndRespondPendingSkdmRequests(mapOf(groupId to snap), emptySet())
        assertTrue(relay.pendingSkdms[bob.id].orEmpty().isEmpty())

        alice.vault.transaction { alice.vault.remove("blocked", bob.id.toString()) }
        aliceCoord.pollAndRespondPendingSkdmRequests(mapOf(groupId to snap), emptySet())
        assertTrue(relay.pendingSkdms[bob.id].orEmpty().isNotEmpty())

        // Silent FCM payload kind == "skdm_sync" must be accepted.
        assertTrue(
            co.fallsoft.vipi.notifications.VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "skdm_sync")
            )
        )
    }

    @Test
    fun blockedSenderQuarantinedMessageAndControlDeletedWithoutApplying() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.ADMIN, pairwiseShared = shared)
        val carol = JvmV2Party(name = "Carol", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay = InMemoryV2Relay(groupId, 1, mutableListOf(alice, bob))
        val snap = relay.snapshot()
        bootstrapParties(groupId, alice, listOf(alice, bob), snap)
        val initialRev = alice.membership.current(groupId)!!.revision

        // Install Bob's REAL sender key on Alice so removing the block check WOULD decrypt & apply!
        val bobCoord = newCoordinator(bob, relay)
        bobCoord.handleSkdmRequested(snap, alice.id)
        val bobSkdm = GroupIncoming.parse(relay.pendingSkdms[alice.id]!!.single(), alice.id)
        val aliceCoord = newCoordinator(alice, relay)
        aliceCoord.receiveSkdmEnvelope(bobSkdm, group = snap, nowMs = now)

        val realMsgId = UUID.randomUUID()
        val realMsgCipher =
            bob.senderKeys.encryptOrLoadPendingBroadcast(
                groupId = groupId,
                messageId = realMsgId,
                expectedEpoch = 1,
                kind = "message",
                plaintextProvider = {
                    GroupsV2BroadcastCodec.buildBroadcastPayloadInTransaction(
                            account = bob.id,
                            deviceId = bob.device.id,
                            store = bob.store,
                            group = snap,
                            message =
                                GroupMessage(
                                    id = realMsgId,
                                    group = groupId,
                                    sender = bob.id,
                                    epoch = 1,
                                    membershipRevision = initialRev,
                                    text = "Blocked real ciphertext",
                                    createdAt = now,
                                    delivery = GroupDelivery.QUEUED,
                                    broadcastSeq = null,
                                ),
                            approvedRevision = initialRev,
                            nowMs = now,
                        )
                        .encode()
                },
                nowMs = now,
            )
        val prevMembers = listOf(alice.v2Member(), bob.v2Member()).sortedBy { it.canonicalUserId }
        val nextMembers = (prevMembers + carol.v2Member()).sortedBy { it.canonicalUserId }
        val gidLower = groupId.toString().lowercase(Locale.ROOT)
        val realControl =
            CompactGroupControl(
                groupId = gidLower,
                action = CompactGroupControlAction.ADD,
                epoch = 1,
                fromRevision = initialRev,
                toRevision = initialRev + 1,
                prevRosterHash = GroupsV2RosterHash.compute(gidLower, initialRev, prevMembers),
                nextRosterHash = GroupsV2RosterHash.compute(gidLower, initialRev + 1, nextMembers),
                delta = CompactGroupControlDelta(added = listOf(carol.v2Member())),
                actorId = bob.id.toString().lowercase(Locale.ROOT),
            )
        val realCtrlId = UUID.randomUUID()
        val realCtrlCipher =
            bob.senderKeys.encryptOrLoadPendingBroadcast(
                groupId = groupId,
                messageId = realCtrlId,
                expectedEpoch = 1,
                kind = "control",
                plaintextProvider = {
                    realControl.toCanonicalJson().toByteArray(Charsets.UTF_8)
                },
                nowMs = now,
            )
        val qMsg =
            QuarantinedBroadcast(
                groupId = groupId,
                seq = 7L,
                messageId = realMsgId,
                senderId = bob.id,
                senderDeviceId = bob.device.id,
                epoch = 1,
                kind = "message",
                cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                ciphertextB64 = Base64.getEncoder().encodeToString(realMsgCipher),
                attachmentIds = emptyList(),
                silent = false,
                createdAtMs = now,
                quarantinedAtMs = now,
            )
        val qControl =
            qMsg.copy(
                seq = 8L,
                messageId = realCtrlId,
                kind = "control",
                ciphertextB64 = Base64.getEncoder().encodeToString(realCtrlCipher),
            )
        alice.senderKeys.quarantineBroadcast(qMsg)
        alice.senderKeys.quarantineBroadcast(qControl)
        alice.vault.transaction { alice.vault.put("blocked", bob.id.toString(), byteArrayOf(1)) }
        val authState =
            GroupsV2BroadcastCodec.loadSyncAuthState(alice.store, alice.membership, groupId)

        val (recovered, _) =
            GroupsV2BroadcastCodec.replayQuarantinedItems(
                account = alice.id,
                store = alice.store,
                membership = alice.membership,
                senderKeys = alice.senderKeys,
                activeGroup = snap,
                initialAuthState = authState,
                onlySenderId = null,
                nowMs = now,
            )
        assertTrue(recovered.isEmpty())
        assertTrue(alice.senderKeys.allQuarantined(groupId).isEmpty())
        assertEquals(initialRev, alice.membership.current(groupId)!!.revision)
        assertNull(alice.store.message(groupId, qMsg.messageId))

        // Incoming real broadcast from blocked sender returns Ignored WITHOUT quarantining.
        val incomingOutcome =
            GroupsV2BroadcastCodec.processIncomingBroadcast(
                account = alice.id,
                store = alice.store,
                membership = alice.membership,
                senderKeys = alice.senderKeys,
                group = snap,
                item = GroupsV2BroadcastCodec.toBroadcastItem(qMsg),
                authState = authState,
                nowMs = now,
            )
        assertEquals(AtomicBroadcastOutcome.Ignored, incomingOutcome)
        assertTrue(alice.senderKeys.allQuarantined(groupId).isEmpty())

        // handleSkdmRequested checks vault block BEFORE invalidating peer or syncing roster.
        relay.pendingSkdms.clear()
        val detailCallsBefore = AtomicInteger(0)
        val aliceBase = relay.transportFor(alice)
        val countingTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    if (method == "GET" && path == "/v1/groups/$groupId") {
                        detailCallsBefore.incrementAndGet()
                    }
                    return aliceBase.request(method, path, body, device, query)
                }
            }
        alice.senderKeys.ensureLocalSenderKey(groupId, now)
        alice.senderKeys.recordDelivered(groupId, mapOf(bob.id to bob.device.id))
        GroupsV2Coordinator(
                account = alice.id,
                api = GroupsAPI(countingTransport, alice.device),
                store = alice.store,
                membership = alice.membership,
                senderKeys = alice.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
            )
            .handleSkdmRequested(snap, bob.id, blockedPeers = emptySet())
        assertEquals(0, detailCallsBefore.get())
        assertTrue(relay.pendingSkdms[bob.id].orEmpty().isEmpty())
        assertEquals(
            bob.device.id,
            alice.senderKeys.meta(groupId)?.distributedToDevices?.get(bob.id),
        )
    }

    @Test
    fun round2BootstrapDepartureRotationRollbackAndProcessKillRecovery() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.MEMBER, pairwiseShared = shared)
        val eve = JvmV2Party(name = "Eve", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay = InMemoryV2Relay(groupId, epoch = 2, parties = mutableListOf(alice, bob, eve))
        val snapWithEve = relay.snapshot()
        bootstrapParties(groupId, alice, listOf(alice, bob, eve), snapWithEve)

        // Bob already holds a local sender key at epoch 2 with Eve in the roster.
        bob.senderKeys.ensureLocalSenderKey(groupId, now)
        assertFalse(bob.senderKeys.meta(groupId)?.needsRotation == true)

        // Eve departs -> epoch 3 snapshot drops Eve.
        relay.parties.removeAll { it.id == eve.id }
        relay.epoch = 3
        val rotatedKey = GroupTitleCrypto.newKey()
        val freshSnapNoEve =
            relay
                .snapshot()
                .copy(
                    title = "",
                    encryptedTitle = GroupTitleCrypto.encrypt("After Eve", rotatedKey),
                    members =
                        listOf(
                            alice.member().copy(joinedEpoch = 1),
                            bob.member().copy(joinedEpoch = 3),
                        ),
                )
        alice.vault.transaction {
            alice.membership.clearActiveAuthorizationInTransaction(groupId)
            val v2NoEve = listOf(alice.v2Member(), bob.v2Member()).sortedBy { it.canonicalUserId }
            val gidLower = groupId.toString().lowercase(Locale.ROOT)
            val pkt =
                BootstrapRosterPacket(
                    groupId = gidLower,
                    epoch = 3,
                    revision = 3,
                    keyGeneration = 2,
                    maxMembers = 250,
                    rosterHash = GroupsV2RosterHash.compute(gidLower, 3, v2NoEve),
                    members = v2NoEve,
                    titleKeyB64 = Base64.getEncoder().encodeToString(rotatedKey),
                )
            alice.membership.bootstrapFromPacketInTransaction(pkt, alice.id, freshSnapNoEve)
        }
        newCoordinator(alice, relay).handleSkdmRequested(freshSnapNoEve, bob.id)
        val skdmIncoming = GroupIncoming.parse(relay.pendingSkdms[bob.id]!!.single(), bob.id)

        // 1. Concurrent higher-epoch snapshot causes store.saveInTransaction to throw -> full
        //    rollback: NO partial auth change, NO group-receipt, KIND_PENDING_BOOTSTRAP preserved!
        val clock = AtomicLong(1_000L)
        val bobCoord =
            GroupsV2Coordinator(
                account = bob.id,
                api = GroupsAPI(relay.transportFor(bob), bob.device),
                store = bob.store,
                membership = bob.membership,
                senderKeys = bob.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
                monoClockMs = { clock.get() },
                wallClockMs = { 1_765_670_400_000L },
            )
        bobCoord.receiveSkdmEnvelope(skdmIncoming, group = snapWithEve, nowMs = now)
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isNotEmpty())
        bob.store.save(freshSnapNoEve.copy(epoch = 99))
        assertThrows(IllegalArgumentException::class.java) {
            bobCoord.bootstrapRecovery.applyPendingBootstrapWithSnapshot(
                groupId = groupId,
                snapshot = freshSnapNoEve,
                discardPermanentFailures = true,
                nowMs = now + 10L,
            )
        }
        assertEquals(2, bob.vault.transaction { bob.membership.storedEpochInTransaction(groupId) })
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isNotEmpty())
        assertNull(
            bob.vault.transaction {
                bob.vault.get("group-receipt", skdmIncoming.routed.envelope.id.toString())
            }
        )

        // 2. Fresh snapshot with stale epoch (< packet.epoch) does NOT discard pending bootstrap.
        bob.vault.transaction { bob.vault.remove("group-roster", groupId.toString()) }
        bob.store.save(snapWithEve)
        bobCoord.bootstrapRecovery.applyPendingBootstrapWithSnapshot(
            groupId = groupId,
            snapshot = snapWithEve,
            discardPermanentFailures = true,
            nowMs = now + 20L,
        )
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isNotEmpty())

        // 3. Process-kill recovery strictly via retryAllPendingBootstraps() (no inbox redelivery):
        //    marks needsRotation (Eve departed), bootstraps, resolves title, replays quarantined
        //    message, writes group-receipt, deletes KIND_PENDING_BOOTSTRAP!
        val quarantinedMsgId = UUID.randomUUID()
        val aliceCipher =
            alice.senderKeys.encryptOrLoadPendingBroadcast(
                groupId = groupId,
                messageId = quarantinedMsgId,
                expectedEpoch = 3,
                kind = "message",
                plaintextProvider = {
                    GroupsV2BroadcastCodec.buildBroadcastPayloadInTransaction(
                            account = alice.id,
                            deviceId = alice.device.id,
                            store = alice.store,
                            group = freshSnapNoEve,
                            message =
                                GroupMessage(
                                    id = quarantinedMsgId,
                                    group = groupId,
                                    sender = alice.id,
                                    epoch = 3,
                                    membershipRevision = 3,
                                    text = "Recovered after kill",
                                    createdAt = now + 30L,
                                    delivery = GroupDelivery.QUEUED,
                                    broadcastSeq = null,
                                ),
                            approvedRevision = 3,
                            nowMs = now + 30L,
                        )
                        .encode()
                },
                nowMs = now + 30L,
            )
        bob.senderKeys.quarantineBroadcast(
            QuarantinedBroadcast(
                groupId = groupId,
                seq = 1L,
                messageId = quarantinedMsgId,
                senderId = alice.id,
                senderDeviceId = alice.device.id,
                epoch = 3,
                kind = "message",
                cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                ciphertextB64 = Base64.getEncoder().encodeToString(aliceCipher),
                attachmentIds = emptyList(),
                silent = false,
                createdAtMs = now + 30L,
                quarantinedAtMs = now + 30L,
            )
        )
        val bobBase = relay.transportFor(bob)
        val freshTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject =
                    if (method == "GET" && path == "/v1/groups/$groupId")
                        snapshotWireJson(freshSnapNoEve)
                    else bobBase.request(method, path, body, device, query)
            }
        val bobRecoveryCoord =
            GroupsV2Coordinator(
                account = bob.id,
                api = GroupsAPI(freshTransport, bob.device),
                store = bob.store,
                membership = bob.membership,
                senderKeys = bob.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
                monoClockMs = { clock.get() },
                wallClockMs = { 1_765_670_400_000L },
            )
        val recoveredMsgs = mutableListOf<GroupMessage>()
        val updatedGroups = mutableListOf<GroupSnapshot>()
        bobRecoveryCoord.bootstrapRecovery.retryAllPendingBootstraps(
            groupsById = mapOf(groupId to snapWithEve),
            nowMs = now + 40L,
            onGroupUpdated = { updatedGroups += it },
            onCommitted = { recoveredMsgs += it },
        )
        assertTrue(
            "Departed member Eve in fresh snapshot MUST mark needsRotation",
            bob.senderKeys.meta(groupId)?.needsRotation == true,
        )
        assertEquals("After Eve", updatedGroups.single().title)
        assertEquals(3, bob.vault.transaction { bob.membership.storedEpochInTransaction(groupId) })
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isEmpty())
        assertNotNull(
            bob.vault.transaction {
                bob.vault.get("group-receipt", skdmIncoming.routed.envelope.id.toString())
            }
        )
        assertEquals(listOf("Recovered after kill"), recoveredMsgs.map { it.text })

        // 4. Forged non-admin pending bootstrap discarded when fresh.epoch >= packet.epoch.
        val forgedEnv = UUID.randomUUID()
        val forgedZlib =
            GroupsV2BroadcastCodec.buildBootstrapZlib(
                freshSnapNoEve,
                alice.membership,
                alice.store,
                3,
            )!!
        bob.vault.transaction {
            bob.vault.put(
                GroupsV2SenderKeys.KIND_PENDING_BOOTSTRAP,
                "${groupId.toString().lowercase(Locale.ROOT)}/${forgedEnv.toString().lowercase(Locale.ROOT)}",
                GroupsStore.bytes(
                    PendingBootstrapRecord(
                            groupId = groupId,
                            envelopeId = forgedEnv,
                            senderId = eve.id,
                            packetZlibB64 = Base64.getEncoder().encodeToString(forgedZlib),
                            receivedAtMs = now + 50L,
                        )
                        .json()
                ),
            )
        }
        bobRecoveryCoord.bootstrapRecovery.applyPendingBootstrapWithSnapshot(
            groupId = groupId,
            snapshot = freshSnapNoEve,
            discardPermanentFailures = true,
            nowMs = now + 50L,
        )
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isEmpty())
        assertNotNull(
            bob.vault.transaction { bob.vault.get("group-receipt", forgedEnv.toString()) }
        )

        // 5. Corrupt unparseable KIND_PENDING_BOOTSTRAP row is cleaned up consistently on read.
        val corruptEnv = UUID.randomUUID()
        val corruptKey =
            "${groupId.toString().lowercase(Locale.ROOT)}/${corruptEnv.toString().lowercase(Locale.ROOT)}"
        bob.vault.transaction {
            bob.vault.put(
                GroupsV2SenderKeys.KIND_PENDING_BOOTSTRAP,
                corruptKey,
                "{not-json".toByteArray(Charsets.UTF_8),
            )
        }
        assertTrue(bob.senderKeys.pendingBootstraps(groupId).isEmpty())
        assertNull(
            bob.vault.transaction {
                bob.vault.get(GroupsV2SenderKeys.KIND_PENDING_BOOTSTRAP, corruptKey)
            }
        )

        // 6. receiveSkdmEnvelopeAndRefresh also detects departure and marks needsRotation.
        val groupId2 = UUID.randomUUID()
        val eve2 = JvmV2Party(name = "Eve2", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay2 = InMemoryV2Relay(groupId2, epoch = 2, parties = mutableListOf(alice, bob, eve2))
        val snap2WithEve = relay2.snapshot()
        bootstrapParties(groupId2, alice, listOf(alice, bob, eve2), snap2WithEve)
        bob.senderKeys.ensureLocalSenderKey(groupId2, now)
        relay2.parties.removeAll { it.id == eve2.id }
        relay2.epoch = 3
        val snap2NoEve =
            relay2
                .snapshot()
                .copy(
                    members =
                        listOf(
                            alice.member().copy(joinedEpoch = 1),
                            bob.member().copy(joinedEpoch = 3),
                        )
                )
        alice.vault.transaction {
            alice.membership.clearActiveAuthorizationInTransaction(groupId2)
            val v2 = listOf(alice.v2Member(), bob.v2Member()).sortedBy { it.canonicalUserId }
            val g2 = groupId2.toString().lowercase(Locale.ROOT)
            val p2 =
                BootstrapRosterPacket(
                    groupId = g2,
                    epoch = 3,
                    revision = 3,
                    keyGeneration = 2,
                    maxMembers = 250,
                    rosterHash = GroupsV2RosterHash.compute(g2, 3, v2),
                    members = v2,
                    titleKeyB64 = null,
                )
            alice.membership.bootstrapFromPacketInTransaction(p2, alice.id, snap2NoEve)
        }
        newCoordinator(alice, relay2).handleSkdmRequested(snap2NoEve, bob.id)
        val skdm2 = GroupIncoming.parse(relay2.pendingSkdms[bob.id]!!.single(), bob.id)
        val b2Base = relay2.transportFor(bob)
        val bob2Coord =
            GroupsV2Coordinator(
                account = bob.id,
                api =
                    GroupsAPI(
                        object : ChatTransport {
                            override suspend fun request(
                                method: String,
                                path: String,
                                body: JSONObject?,
                                device: DeviceCredential?,
                                query: Map<String, String>,
                            ): JSONObject =
                                if (method == "GET" && path == "/v1/groups/$groupId2")
                                    snapshotWireJson(snap2NoEve)
                                else b2Base.request(method, path, body, device, query)
                        },
                        bob.device,
                    ),
                store = bob.store,
                membership = bob.membership,
                senderKeys = bob.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
                monoClockMs = { clock.get() },
                wallClockMs = { 1_765_670_400_000L },
            )
        bob2Coord.receiveSkdmEnvelopeAndRefresh(skdm2, group = snap2WithEve, nowMs = now)
        assertTrue(bob.senderKeys.meta(groupId2)?.needsRotation == true)
    }

    @Test
    fun round2ThrottlesRefreshBackoffConflictExpiryAndPushUrgency() = runBlocking {
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay = InMemoryV2Relay(groupId, epoch = 1, parties = mutableListOf(alice, bob))
        val snap = relay.snapshot()
        bootstrapParties(groupId, alice, listOf(alice, bob), snap)
        val clock = AtomicLong(500_000L)
        val wall = AtomicLong(1_765_670_400_000L)
        val skdmReqPosts = AtomicInteger(0)
        val detailGets = AtomicInteger(0)
        var failDetailStatus: Int? = null
        var failSkdmStatus: Int? = null
        val bobBase = relay.transportFor(bob)
        val transport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    if (method == "POST" && path == "/v1/groups/$groupId/skdm-request") {
                        skdmReqPosts.incrementAndGet()
                        failSkdmStatus?.let { throw ServiceFailure(it, "throttled") }
                    }
                    if (method == "GET" && path == "/v1/groups/$groupId") {
                        detailGets.incrementAndGet()
                        failDetailStatus?.let { throw ServiceFailure(it, "err") }
                    }
                    return bobBase.request(method, path, body, device, query)
                }
            }
        val bobCoord =
            GroupsV2Coordinator(
                account = bob.id,
                api = GroupsAPI(transport, bob.device),
                store = bob.store,
                membership = bob.membership,
                senderKeys = bob.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
                monoClockMs = { clock.get() },
                wallClockMs = { wall.get() },
            )

        // 1. Shared per-(group, sender) throttle: syncGroupBroadcasts + requestBootstrapIfNeeded
        //    emit ONLY 1 POST /skdm-request for Alice within 60s.
        bob.vault.transaction { bob.membership.clearActiveAuthorizationInTransaction(groupId) }
        val qAlice =
            QuarantinedBroadcast(
                groupId = groupId,
                seq = 1L,
                messageId = UUID.randomUUID(),
                senderId = alice.id,
                senderDeviceId = alice.device.id,
                epoch = 1,
                kind = "message",
                cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                ciphertextB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 0x44 }),
                attachmentIds = emptyList(),
                silent = false,
                createdAtMs = wall.get(),
                quarantinedAtMs = wall.get(),
            )
        relay.broadcasts +=
            JSONObject()
                .put("seq", 1L)
                .put("message_id", qAlice.messageId.toString())
                .put("sender_id", alice.id.toString())
                .put("sender_device_id", alice.device.id.toString())
                .put("epoch", 1)
                .put("kind", "message")
                .put("cipher_type", GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE)
                .put("ciphertext", qAlice.ciphertextB64)
                .put("attachment_ids", JSONArray())
                .put("silent", false)
                .put("created_at", Instant.ofEpochMilli(wall.get()).toString())
                .put("expires_at", Instant.ofEpochMilli(wall.get() + 86_400_000L).toString())
        bobCoord.syncGroupBroadcasts(snap, nowMs = wall.get())
        assertEquals(1, skdmReqPosts.get())
        // requestBootstrapIfNeeded right after must NOT double-POST for Alice!
        bobCoord.bootstrapRecovery.requestBootstrapIfNeeded(snap, emptySet())
        assertEquals(1, skdmReqPosts.get())
        // rerequestQuarantinedSenders must be skipped while unbootstrapped!
        assertFalse(bobCoord.bootstrapRecovery.rerequestQuarantinedSenders(snap, emptySet()))
        assertEquals(1, skdmReqPosts.get())

        // 2. Throttle MUST be retained on 429/503 failure and cleared on clearGroup().
        bobCoord.bootstrapRecovery.clearGroup(groupId)
        failSkdmStatus = 429
        assertFalse(bobCoord.bootstrapRecovery.requestBootstrapIfNeeded(snap, emptySet()))
        assertEquals(2, skdmReqPosts.get())
        clock.addAndGet(30_000L)
        assertFalse(bobCoord.bootstrapRecovery.requestBootstrapIfNeeded(snap, emptySet()))
        assertEquals("429 failure MUST keep 60s throttle intact", 2, skdmReqPosts.get())
        bobCoord.bootstrapRecovery.clearGroup(groupId)
        failSkdmStatus = null
        assertTrue(bobCoord.bootstrapRecovery.requestBootstrapIfNeeded(snap, emptySet()))
        assertEquals(3, skdmReqPosts.get())

        // 3. Expired quarantine and conflicted group MUST be skipped by
        // rerequestQuarantinedSenders.
        alice.vault.transaction { alice.membership.clearActiveAuthorizationInTransaction(groupId) }
        bootstrapParties(groupId, alice, listOf(alice, bob), snap)
        bob.senderKeys.quarantineBroadcast(
            qAlice.copy(quarantinedAtMs = wall.get() - GroupsV2SenderKeys.QUARANTINE_TTL_MS)
        )
        assertFalse(
            bobCoord.bootstrapRecovery.rerequestQuarantinedSenders(snap, emptySet(), force = true)
        )
        bob.senderKeys.quarantineBroadcast(qAlice.copy(seq = 2L, quarantinedAtMs = wall.get()))
        bob.vault.transaction {
            bob.vault.put("group-membership-conflict", groupId.toString(), byteArrayOf(1))
        }
        assertFalse(
            bobCoord.bootstrapRecovery.rerequestQuarantinedSenders(snap, emptySet(), force = true)
        )
        bob.vault.transaction { bob.vault.remove("group-membership-conflict", groupId.toString()) }

        // 4. Detail-refresh backoff prevents N× GET /v1/groups/{id} storm on 403/404/503.
        bobCoord.bootstrapRecovery.clearAll()
        failDetailStatus = 403
        assertNull(bobCoord.bootstrapRecovery.fetchFullDetailThrottled(groupId))
        assertNull(bobCoord.bootstrapRecovery.fetchFullDetailThrottled(groupId))
        assertNull(bobCoord.bootstrapRecovery.fetchFullDetailThrottled(groupId))
        assertEquals(1, detailGets.get())
        clock.addAndGet(299_999L)
        assertNull(bobCoord.bootstrapRecovery.fetchFullDetailThrottled(groupId))
        assertEquals(1, detailGets.get())
        clock.addAndGet(1L)
        failDetailStatus = 503
        assertNull(bobCoord.bootstrapRecovery.fetchFullDetailThrottled(groupId))
        assertEquals(2, detailGets.get())
        clock.addAndGet(19_999L)
        assertNull(bobCoord.bootstrapRecovery.fetchFullDetailThrottled(groupId))
        assertEquals(2, detailGets.get())

        // 5. PushDelivery fallback WorkRequest preserves urgency == "skdm_sync".
        val workReq =
            co.fallsoft.vipi.notifications.PushDelivery.buildInboxWorkRequest(
                immediateFallback = true,
                sdkInt = 31,
                urgency = "skdm_sync",
            )
        assertEquals("skdm_sync", workReq.workSpec.input.getString("urgency"))
    }

    @Test
    fun round3ClearGroupPostCommitRollbackAndFiveBogusBootstrapDetailStorm() = runBlocking {
        // 1. All 6 throttle/backoff entries survive if clearActiveAuthorizationForRejoinPostCommit
        //    rolls back, and clear ONLY when the transaction commits.
        val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
        val groupId = UUID.randomUUID()
        val alice = JvmV2Party(name = "Alice", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob = JvmV2Party(name = "Bob", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay = InMemoryV2Relay(groupId, epoch = 2, parties = mutableListOf(alice, bob))
        val snap = relay.snapshot()
        val clock = AtomicLong(100_000L)
        val wall = AtomicLong(1_765_670_400_000L)
        val failNextTx = java.util.concurrent.atomic.AtomicBoolean(false)
        val baseVault = bob.vault
        val flakyVault =
            object : co.fallsoft.vipi.crypto.VaultStore {
                override val account: UUID
                    get() = baseVault.account

                override fun <T> transaction(block: () -> T): T = baseVault.transaction {
                    val out = block()
                    if (failNextTx.get()) {
                        throw IllegalStateException("simulated SQLite commit failure")
                    }
                    out
                }

                override fun get(kind: String, id: String): ByteArray? = baseVault.get(kind, id)

                override fun put(kind: String, id: String, value: ByteArray) =
                    baseVault.put(kind, id, value)

                override fun remove(kind: String, id: String) = baseVault.remove(kind, id)

                override fun ids(kind: String): List<String> = baseVault.ids(kind)

                override fun pageIDs(
                    kind: String,
                    prefix: String,
                    before: String?,
                    limit: Int,
                ): List<String> = baseVault.pageIDs(kind, prefix, before, limit)
            }
        val flakyStore = GroupsStore(flakyVault)
        val flakyMembership = GroupsMembership(flakyVault)
        val flakySenderKeys = GroupsV2SenderKeys(flakyVault, bob.backend)
        val detailHits = AtomicInteger(0)
        val bobBase = relay.transportFor(bob)
        var detailFailure: Int? = 403
        val bobTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    if (method == "GET" && path == "/v1/groups/$groupId") {
                        detailHits.incrementAndGet()
                        detailFailure?.let { throw ServiceFailure(it, "forbidden") }
                    }
                    return bobBase.request(method, path, body, device, query)
                }
            }
        val recovery =
            GroupsV2BootstrapRecovery(
                account = bob.id,
                api = GroupsAPI(bobTransport, bob.device),
                store = flakyStore,
                membership = flakyMembership,
                senderKeys = flakySenderKeys,
                workDispatcher = Dispatchers.Unconfined,
                monoClockMs = { clock.get() },
                wallClockMs = { wall.get() },
            )
        // Populate all 6 maps: autoBootstrap + pendingSyncGroups + senderRequest, quarantine,
        // detailRefresh + detailRefreshStatus(403).
        assertTrue(recovery.requestBootstrapIfNeeded(snap, emptySet()))
        assertTrue(recovery.isBootstrapSyncPending(groupId))
        assertNull(recovery.fetchFullDetailThrottled(groupId))
        assertFalse(recovery.canRefreshDetailNow(groupId))
        // Temporarily bootstrap to populate lastQuarantineRequestMonoMs too.
        bootstrapParties(groupId, alice, listOf(alice, bob), snap)
        flakySenderKeys.quarantineBroadcast(
            QuarantinedBroadcast(
                groupId = groupId,
                seq = 1L,
                messageId = UUID.randomUUID(),
                senderId = alice.id,
                senderDeviceId = alice.device.id,
                epoch = 2,
                kind = "message",
                cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                ciphertextB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 0x12 }),
                attachmentIds = emptyList(),
                silent = false,
                createdAtMs = wall.get(),
                quarantinedAtMs = wall.get(),
            )
        )
        assertTrue(recovery.rerequestQuarantinedSenders(snap, emptySet(), force = true))

        // Force rollback inside clearActiveAuthorizationForRejoinPostCommit: all entries survive!
        failNextTx.set(true)
        assertThrows(IllegalStateException::class.java) {
            clearActiveAuthorizationForRejoinPostCommit(
                account = bob.id,
                store = flakyStore,
                membership = flakyMembership,
                senderKeys = flakySenderKeys,
                bootstrapRecovery = recovery,
                snapshot = snap.copy(epoch = 3),
                wasActive = true,
                previousEpoch = 2,
            )
        }
        failNextTx.set(false)
        assertTrue(recovery.isBootstrapSyncPending(groupId))
        assertFalse(recovery.canRefreshDetailNow(groupId))
        assertFalse(recovery.requestSkdmsThrottled(groupId, listOf(alice.id)))
        assertFalse(recovery.rerequestQuarantinedSenders(snap, emptySet()))

        // Commit succeeds -> all 6 maps cleared!
        clearActiveAuthorizationForRejoinPostCommit(
            account = bob.id,
            store = flakyStore,
            membership = flakyMembership,
            senderKeys = flakySenderKeys,
            bootstrapRecovery = recovery,
            snapshot = snap.copy(epoch = 3),
            wasActive = true,
            previousEpoch = 2,
        )
        assertFalse(recovery.isBootstrapSyncPending(groupId))
        assertTrue(recovery.canRefreshDetailNow(groupId))
        assertTrue(recovery.requestSkdmsThrottled(groupId, listOf(alice.id)))

        // 2. End-to-end receiveSkdmEnvelopeAndRefresh with 5 bogus/unapplicable
        //    bootstrap_roster_zlib envelopes in one drain performs EXACTLY 1 GET /v1/groups/{id}
        //    (no 5x storm!).
        val stormGroup = UUID.randomUUID()
        val alice2 = JvmV2Party(name = "Alice2", role = GroupRole.OWNER, pairwiseShared = shared)
        val bob2 = JvmV2Party(name = "Bob2", role = GroupRole.MEMBER, pairwiseShared = shared)
        val relay2 = InMemoryV2Relay(stormGroup, epoch = 2, parties = mutableListOf(alice2, bob2))
        val snap2 = relay2.snapshot()
        bootstrapParties(stormGroup, alice2, listOf(alice2, bob2), snap2)
        bob2.vault.transaction {
            bob2.membership.clearActiveAuthorizationInTransaction(stormGroup)
            bob2.vault.remove("group-roster", stormGroup.toString())
        }
        val stormGets = AtomicInteger(0)
        val bob2Base = relay2.transportFor(bob2)
        val bob2Coord =
            GroupsV2Coordinator(
                account = bob2.id,
                api =
                    GroupsAPI(
                        object : ChatTransport {
                            override suspend fun request(
                                method: String,
                                path: String,
                                body: JSONObject?,
                                device: DeviceCredential?,
                                query: Map<String, String>,
                            ): JSONObject {
                                if (method == "GET" && path == "/v1/groups/$stormGroup") {
                                    stormGets.incrementAndGet()
                                    throw ServiceFailure(403, "forbidden")
                                }
                                return bob2Base.request(method, path, body, device, query)
                            }
                        },
                        bob2.device,
                    ),
                store = bob2.store,
                membership = bob2.membership,
                senderKeys = bob2.senderKeys,
                workDispatcher = Dispatchers.Unconfined,
                monoClockMs = { clock.get() },
                wallClockMs = { wall.get() },
            )
        val alice2Coord = newCoordinator(alice2, relay2)
        val compactSnap2 = snap2.copy(isCompactSummary = true, members = emptyList())
        repeat(5) {
            relay2.pendingSkdms.clear()
            alice2Coord.handleSkdmRequested(snap2, bob2.id)
            val wire = relay2.pendingSkdms[bob2.id]!!.single()
            bob2Coord.receiveSkdmEnvelopeAndRefresh(
                item = GroupIncoming.parse(wire, bob2.id),
                group = compactSnap2,
                nowMs = wall.get(),
            )
        }
        assertEquals("5 bootstrap envelopes must trigger only 1 GET", 1, stormGets.get())
    }

    @Test
    fun backToBackThreeMemberApproveJoinAndEpochAdvanceBootstrapsBothWithoutManualResync() =
        runBlocking {
            val shared = ConcurrentHashMap<Pair<UUID, UUID>, ByteArray>()
            val groupId = UUID.randomUUID()
            val now = 1_765_670_400_000L
            val admin = JvmV2Party(name = "Maya", role = GroupRole.OWNER, pairwiseShared = shared)
            val memberA =
                JvmV2Party(name = "Kenji", role = GroupRole.MEMBER, pairwiseShared = shared)
            val memberB =
                JvmV2Party(name = "Alex", role = GroupRole.MEMBER, pairwiseShared = shared)
            val relay =
                InMemoryV2Relay(
                    groupId = groupId,
                    epoch = 2,
                    parties = mutableListOf(admin, memberA, memberB),
                    initialSeq = 0L,
                )
            val serverSnap = relay.snapshot(lastAckedSeq = 0L)

            // Admin starts locally approved with ONLY herself ({Maya}, rev=1) while the server
            // roster already contains all 3 members ({Maya, Kenji, Alex}, epoch=2).
            val adminInitialSnap =
                serverSnap.copy(members = listOf(serverSnap.members.first { it.id == admin.id }))
            bootstrapParties(groupId, admin, listOf(admin), adminInitialSnap)
            admin.store.save(serverSnap)

            val adminCoord = newCoordinator(admin, relay)
            val memberACoord = newCoordinator(memberA, relay)
            val memberBCoord = newCoordinator(memberB, relay)

            // Admin approves Member A first, then IMMEDIATELY approves Member B back-to-back
            // BEFORE Member A syncs anything — zero manual sendResyncToMember!
            val ctrlA =
                GroupsV2BroadcastCodec.buildAndApplyJoinApproveControl(
                    account = admin.id,
                    store = admin.store,
                    membership = admin.membership,
                    full = serverSnap,
                    resolved = serverSnap,
                    approvedIds = setOf(memberA.id),
                )
            assertNotNull("Expected ADD control for Member A", ctrlA)
            val metaAfterA = admin.senderKeys.meta(groupId)
            assertNotNull(metaAfterA)
            assertTrue(
                "Member A must be tracked in pendingBootstrapPeers until full matching roster is sent",
                memberA.id in metaAfterA!!.pendingBootstrapPeers,
            )

            // Flush A's control while local approved ({Maya, Kenji}) still doesn't match server
            // ({Maya, Kenji, Alex})
            flushPendingV2Controls(admin.store, adminCoord, serverSnap, emptySet(), nowMs = now)
            // Member A MUST still remain in pendingBootstrapPeers because server had 3 members!
            assertTrue(
                "Member A must remain pending until matching 3-member bootstrap packet is sent",
                memberA.id in admin.senderKeys.meta(groupId)!!.pendingBootstrapPeers,
            )

            // Immediately approve Member B back-to-back (local approved now becomes {Maya, Kenji,
            // Alex} matching server!)
            val ctrlB =
                GroupsV2BroadcastCodec.buildAndApplyJoinApproveControl(
                    account = admin.id,
                    store = admin.store,
                    membership = admin.membership,
                    full = serverSnap,
                    resolved = serverSnap,
                    approvedIds = setOf(memberB.id),
                )
            assertNotNull("Expected ADD control for Member B", ctrlB)
            flushPendingV2Controls(
                admin.store,
                adminCoord,
                serverSnap,
                emptySet(),
                nowMs = now + 50,
            )

            // After flushing B, pendingBootstrapPeers MUST be empty (both A and B received full
            // matching packet!)
            assertTrue(
                "Both A and B must be cleared from pendingBootstrapPeers once matching packet delivered",
                admin.senderKeys.meta(groupId)!!.pendingBootstrapPeers.isEmpty(),
            )

            // Deliver queued SKDMs to both Member A and Member B — BOTH must bootstrap cleanly!
            relay.deliverPendingSkdmsTo(memberA, memberACoord, serverSnap, now + 100)
            relay.deliverPendingSkdmsTo(memberB, memberBCoord, serverSnap, now + 100)
            assertNotNull(
                "Member A must be bootstrapped without manual sendResyncToMember",
                memberA.membership.current(groupId),
            )
            assertNotNull(
                "Member B must be bootstrapped without manual sendResyncToMember",
                memberB.membership.current(groupId),
            )
            assertTrue(memberA.membership.current(groupId)!!.contains(memberA.id))
            assertTrue(memberA.membership.current(groupId)!!.contains(memberB.id))
            assertTrue(memberB.membership.current(groupId)!!.contains(memberA.id))
            assertTrue(memberB.membership.current(groupId)!!.contains(memberB.id))

            // Admin sends 2 messages + Member B sends 1 message -> BOTH A and B decrypt ALL 3!
            val adminMsg1 =
                GroupMessage(
                    id = UUID.randomUUID(),
                    group = groupId,
                    epoch = serverSnap.epoch,
                    membershipRevision = 3,
                    sender = admin.id,
                    text = "Booked our ryokan near Kiyomizu-dera!",
                    createdAt = now + 200,
                    delivery = GroupDelivery.QUEUED,
                )
            val adminMsg2 =
                GroupMessage(
                    id = UUID.randomUUID(),
                    group = groupId,
                    epoch = serverSnap.epoch,
                    membershipRevision = 3,
                    sender = admin.id,
                    text = "Check-in starts at 3pm on Friday.",
                    createdAt = now + 250,
                    delivery = GroupDelivery.QUEUED,
                )
            adminCoord.sendBroadcastMessage(serverSnap, adminMsg1, nowMs = now + 200)
            adminCoord.sendBroadcastMessage(serverSnap, adminMsg2, nowMs = now + 250)

            memberBCoord.distributeMissingSkdms(serverSnap, nowMs = now + 300)
            relay.deliverPendingSkdmsTo(admin, adminCoord, serverSnap, now + 310)
            relay.deliverPendingSkdmsTo(memberA, memberACoord, serverSnap, now + 310)
            val bMsg =
                GroupMessage(
                    id = UUID.randomUUID(),
                    group = groupId,
                    epoch = serverSnap.epoch,
                    membershipRevision = 3,
                    sender = memberB.id,
                    text = "I'll grab IC cards at Kyoto Station.",
                    createdAt = now + 320,
                    delivery = GroupDelivery.QUEUED,
                )
            memberBCoord.sendBroadcastMessage(serverSnap, bMsg, nowMs = now + 320)

            val receivedByA = memberACoord.syncGroupBroadcasts(serverSnap, nowMs = now + 400)
            val receivedByB = memberBCoord.syncGroupBroadcasts(serverSnap, nowMs = now + 400)
            assertEquals(
                setOf(adminMsg1.text, adminMsg2.text, bMsg.text),
                receivedByA.map { it.text }.toSet(),
            )
            assertEquals(
                setOf(adminMsg1.text, adminMsg2.text),
                receivedByB.map { it.text }.toSet(),
            )

            // Also verify GroupsV2BootstrapRecovery NEVER suppresses a request across an epoch
            // bump!
            val freshMember =
                JvmV2Party(name = "Fresh", role = GroupRole.MEMBER, pairwiseShared = shared)
            val clock = AtomicLong(10_000L)
            val skdmReqCount = AtomicInteger(0)
            val baseTransport = relay.transportFor(freshMember)
            val countingRecovery =
                GroupsV2BootstrapRecovery(
                    account = freshMember.id,
                    api =
                        GroupsAPI(
                            object : ChatTransport {
                                override suspend fun request(
                                    method: String,
                                    path: String,
                                    body: JSONObject?,
                                    device: DeviceCredential?,
                                    query: Map<String, String>,
                                ): JSONObject {
                                    if (method == "POST" && path.endsWith("/skdm-request")) {
                                        skdmReqCount.incrementAndGet()
                                        return JSONObject()
                                            .put("group_id", groupId.toString())
                                            .put("requester_id", freshMember.id.toString())
                                            .put(
                                                "requester_device_id",
                                                freshMember.device.id.toString(),
                                            )
                                            .put(
                                                "notified",
                                                JSONArray().put(admin.id.toString()),
                                            )
                                            .put("skipped", JSONArray())
                                    }
                                    return baseTransport.request(method, path, body, device, query)
                                }
                            },
                            freshMember.device,
                        ),
                    store = freshMember.store,
                    membership = freshMember.membership,
                    senderKeys = freshMember.senderKeys,
                    workDispatcher = Dispatchers.Unconfined,
                    monoClockMs = { clock.get() },
                    wallClockMs = { now },
                )
            assertTrue(
                "Initial request at epoch=2 must send",
                countingRecovery.requestBootstrapIfNeeded(serverSnap, emptySet()),
            )
            assertEquals(1, skdmReqCount.get())
            clock.addAndGet(1_000L) // well inside 60s throttle
            assertFalse(
                "Duplicate request at SAME epoch=2 must be throttled",
                countingRecovery.requestBootstrapIfNeeded(serverSnap, emptySet()),
            )
            assertEquals(1, skdmReqCount.get())
            assertTrue(
                "Request after epoch bump 2->3 MUST NOT be throttled even 1s later",
                countingRecovery.requestBootstrapIfNeeded(serverSnap.copy(epoch = 3), emptySet()),
            )
            assertEquals(2, skdmReqCount.get())
        }

    private fun snapshotWireJson(snap: GroupSnapshot): JSONObject =
        JSONObject()
            .put("id", snap.id.toString())
            .put("title", snap.title)
            .put("epoch", snap.epoch)
            .put("state", snap.state)
            .put("protocol_version", snap.protocolVersion)
            .put("broadcast_seq", snap.broadcastSeq)
            .put("last_acked_seq", snap.lastAckedSeq)
            .put("joined_seq", snap.joinedSeq)
            .put("push_level", snap.pushLevel.wire)
            .put("member_count", snap.effectiveMemberCount)
            .put("max_members", snap.maxMembers)
            .also { obj ->
                snap.encryptedTitle?.let {
                    obj.put("encrypted_title", Base64.getEncoder().encodeToString(it))
                }
                if (!snap.isCompactSummary) {
                    obj.put(
                        "members",
                        JSONArray().apply {
                            snap.members.forEach {
                                put(
                                    JSONObject()
                                        .put("user_id", it.id.toString())
                                        .put("display_name", it.name)
                                        .put("username", it.username)
                                        .put("role", it.role.wire)
                                        .put("chat_features_version", it.chatFeaturesVersion)
                                        .put("joined_epoch", it.joinedEpoch)
                                        .put(
                                            "device_id",
                                            it.device?.toString() ?: JSONObject.NULL,
                                        )
                                )
                            }
                        },
                    )
                    obj.put("invitations", JSONArray())
                }
            }
}
