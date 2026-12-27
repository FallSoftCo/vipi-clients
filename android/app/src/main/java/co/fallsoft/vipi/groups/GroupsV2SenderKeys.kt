package co.fallsoft.vipi.groups

import android.util.Log
import co.fallsoft.vipi.crypto.DurableSignalStore
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.RetiredPeerMessage
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.crypto.VaultStore
import java.util.Base64
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.message.CiphertextMessage

/*
 * GroupsV2SenderKeys — Signal Sender Keys crypto engine, SKDM sealing/processing, mandatory
 * forward-secrecy rotation, and missing-key quarantine for Universal Groups v2 (250-500 members).
 *
 * Ownership: Wraps libsignal-client 0.105.0 GroupSessionBuilder & GroupCipher against
 * DurableSignalStore ("sender-key") and MessageVault metadata ("group-sk-meta",
 * "group-broadcast-quarantine").
 * Threading/persistence: Synchronous within MessageVault transactions; zero network I/O.
 * Security/failure invariants: Canonical distributionId == groupId; canonical sender address ==
 * SignalProtocolAddress(senderUserId.lowercase, 1) matching iOS byte-for-byte; any member removal
 * or departure immediately wipes the local Sender Key and forces rotation before the next send.
 */
internal data class GroupSenderKeyMeta(
    val groupId: UUID,
    val distributionId: UUID = groupId,
    val keyGeneration: Int = 1,
    val createdAtMs: Long = 0L,
    val messagesSent: Int = 0,
    val distributedToDevices: Map<UUID, UUID> = emptyMap(),
    val needsRotation: Boolean = false,
    val hasLocalKey: Boolean = false,
    val lastRotationReason: String? = null,
    val pendingBootstrapPeers: Set<UUID> = emptySet(),
    val distributedToEpochs: Map<UUID, Int> = emptyMap(),
) {
    fun json(): JSONObject {
        val dist = JSONObject()
        for ((uid, did) in distributedToDevices) {
            dist.put(uid.toString().lowercase(Locale.ROOT), did.toString().lowercase(Locale.ROOT))
        }
        val distEpochs = JSONObject()
        for ((uid, ep) in distributedToEpochs) {
            distEpochs.put(uid.toString().lowercase(Locale.ROOT), ep)
        }
        return JSONObject()
            .put("group_id", groupId.toString().lowercase(Locale.ROOT))
            .put("distribution_id", distributionId.toString().lowercase(Locale.ROOT))
            .put("key_generation", keyGeneration)
            .put("created_at_ms", createdAtMs)
            .put("messages_sent", messagesSent)
            .put("distributed_to_devices", dist)
            .put("needs_rotation", needsRotation)
            .put("has_local_key", hasLocalKey)
            .put(
                "pending_bootstrap_peers",
                JSONArray(pendingBootstrapPeers.map { it.toString().lowercase(Locale.ROOT) }),
            )
            .put("distributed_to_epochs", distEpochs)
            .also { obj -> lastRotationReason?.let { obj.put("last_rotation_reason", it) } }
    }

    companion object {
        fun parse(o: JSONObject): GroupSenderKeyMeta {
            val gid = UUID.fromString(o.getString("group_id"))
            val distId =
                o.optNonNullString("distribution_id")
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(UUID::fromString) ?: gid
            val distObj = o.optJSONObject("distributed_to_devices") ?: JSONObject()
            val distributed = LinkedHashMap<UUID, UUID>(distObj.length())
            for (k in distObj.keys()) {
                val uid =
                    GroupsV2SenderKeys.parseStoredRecord("sk_meta_uid") { UUID.fromString(k) }
                        ?: continue
                val did =
                    GroupsV2SenderKeys.parseStoredRecord("sk_meta_did") {
                        UUID.fromString(distObj.getString(k))
                    } ?: continue
                distributed[uid] = did
            }
            val pendingArr = o.optJSONArray("pending_bootstrap_peers") ?: JSONArray()
            val pending = LinkedHashSet<UUID>(pendingArr.length())
            for (i in 0 until pendingArr.length()) {
                GroupsV2SenderKeys.parseStoredRecord("sk_meta_pending_boot") {
                        UUID.fromString(pendingArr.getString(i))
                    }
                    ?.let(pending::add)
            }
            val epochsObj = o.optJSONObject("distributed_to_epochs") ?: JSONObject()
            val epochs = LinkedHashMap<UUID, Int>(epochsObj.length())
            for (k in epochsObj.keys()) {
                val uid =
                    GroupsV2SenderKeys.parseStoredRecord("sk_meta_epoch_uid") { UUID.fromString(k) }
                        ?: continue
                val ep = epochsObj.optInt(k, 0)
                if (ep > 0) epochs[uid] = ep
            }
            return GroupSenderKeyMeta(
                groupId = gid,
                distributionId = distId,
                keyGeneration = o.optInt("key_generation", 1).coerceAtLeast(1),
                createdAtMs = o.optLong("created_at_ms", 0L),
                messagesSent = o.optInt("messages_sent", 0).coerceAtLeast(0),
                distributedToDevices = distributed,
                needsRotation = o.optBoolean("needs_rotation", false),
                hasLocalKey = o.optBoolean("has_local_key", false),
                lastRotationReason = o.optNonNullString("last_rotation_reason")?.ifEmpty { null },
                pendingBootstrapPeers = pending,
                distributedToEpochs = epochs,
            )
        }
    }
}

internal data class LocalSenderKeyPrepared(
    val meta: GroupSenderKeyMeta,
    val skdmBytes: ByteArray,
    val rotated: Boolean,
    val rotationReasons: List<SenderKeyRotationReason>,
)

internal sealed class BroadcastDecryptResult {
    data class Decrypted(val plaintext: ByteArray) : BroadcastDecryptResult()

    data class MissingSenderKey(val senderId: UUID) : BroadcastDecryptResult()

    data object Duplicate : BroadcastDecryptResult()

    data class Invalid(val reason: String) : BroadcastDecryptResult()
}

internal data class OpenedSkdmPacket(
    val groupId: UUID,
    val epoch: Int,
    val keyGeneration: Int,
    val senderId: UUID,
    val senderDeviceId: UUID,
    val distributionId: UUID,
    val bootstrapPacket: BootstrapRosterPacket?,
    val envelopeId: UUID = UUID(0L, 0L),
)

internal data class PendingBootstrapRecord(
    val groupId: UUID,
    val envelopeId: UUID,
    val senderId: UUID,
    val packetZlibB64: String,
    val receivedAtMs: Long,
) {
    fun decodePacket(): BootstrapRosterPacket =
        BootstrapRosterPacket.decodeAndVerify(Base64.getDecoder().decode(packetZlibB64))

    fun json(): JSONObject =
        JSONObject()
            .put("group_id", groupId.toString().lowercase(Locale.ROOT))
            .put("envelope_id", envelopeId.toString().lowercase(Locale.ROOT))
            .put("sender_id", senderId.toString().lowercase(Locale.ROOT))
            .put("packet_zlib_b64", packetZlibB64)
            .put("received_at_ms", receivedAtMs)

    companion object {
        fun parse(o: JSONObject) =
            PendingBootstrapRecord(
                groupId = UUID.fromString(o.getString("group_id")),
                envelopeId = UUID.fromString(o.getString("envelope_id")),
                senderId = UUID.fromString(o.getString("sender_id")),
                packetZlibB64 = o.getString("packet_zlib_b64"),
                receivedAtMs = o.optLong("received_at_ms", 0L),
            )
    }
}

internal data class QuarantinedBroadcast(
    val groupId: UUID,
    val seq: Long,
    val messageId: UUID,
    val senderId: UUID,
    val senderDeviceId: UUID,
    val epoch: Int,
    val kind: String,
    val cipherType: Int,
    val ciphertextB64: String,
    val attachmentIds: List<UUID>,
    val silent: Boolean,
    val createdAtMs: Long,
    val quarantinedAtMs: Long,
) {
    fun json(): JSONObject =
        JSONObject()
            .put("group_id", groupId.toString().lowercase(Locale.ROOT))
            .put("seq", seq)
            .put("message_id", messageId.toString().lowercase(Locale.ROOT))
            .put("sender_id", senderId.toString().lowercase(Locale.ROOT))
            .put("sender_device_id", senderDeviceId.toString().lowercase(Locale.ROOT))
            .put("epoch", epoch)
            .put("kind", kind)
            .put("cipher_type", cipherType)
            .put("ciphertext", ciphertextB64)
            .put(
                "attachment_ids",
                JSONArray(attachmentIds.map { it.toString().lowercase(Locale.ROOT) }),
            )
            .put("silent", silent)
            .put("created_at_ms", createdAtMs)
            .put("quarantined_at_ms", quarantinedAtMs)

    companion object {
        fun parse(o: JSONObject): QuarantinedBroadcast {
            val attArr = o.optJSONArray("attachment_ids") ?: JSONArray()
            val attachments =
                (0 until attArr.length()).mapNotNull { idx ->
                    GroupsV2SenderKeys.parseStoredRecord("quarantine_att_uuid") {
                        UUID.fromString(attArr.getString(idx))
                    }
                }
            return QuarantinedBroadcast(
                groupId = UUID.fromString(o.getString("group_id")),
                seq = o.getLong("seq"),
                messageId = UUID.fromString(o.getString("message_id")),
                senderId = UUID.fromString(o.getString("sender_id")),
                senderDeviceId = UUID.fromString(o.getString("sender_device_id")),
                epoch = o.getInt("epoch"),
                kind = o.getString("kind"),
                cipherType = o.optInt("cipher_type", GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE),
                ciphertextB64 = o.getString("ciphertext"),
                attachmentIds = attachments,
                silent = o.optBoolean("silent", false),
                createdAtMs = o.getLong("created_at_ms"),
                quarantinedAtMs = o.getLong("quarantined_at_ms"),
            )
        }
    }
}

internal class GroupsV2SenderKeys(
    private val vault: VaultStore,
    internal val backend: GroupsV2CryptoBackend,
) {
    constructor(
        vault: VaultStore,
        store: DurableSignalStore,
        core: MessagingCore,
    ) : this(vault, LibsignalGroupsV2CryptoBackend(store, core))

    val localAddress: SignalProtocolAddress
        get() = senderAddress(vault.account)

    val localDeviceId: UUID
        get() = backend.localDeviceId

    fun meta(groupId: UUID): GroupSenderKeyMeta? = vault.transaction { metaInTransaction(groupId) }

    fun metaInTransaction(groupId: UUID): GroupSenderKeyMeta? {
        val gid = groupId.toString().lowercase(Locale.ROOT)
        val parsed =
            vault.get(KIND_SK_META, gid)?.let { GroupSenderKeyMeta.parse(GroupsStore.json(it)) }
                ?: return null
        val splitCount =
            vault.get(KIND_SK_COUNT, gid)?.toString(Charsets.UTF_8)?.toIntOrNull()?.coerceAtLeast(0)
        return if (splitCount != null && splitCount != parsed.messagesSent) {
            parsed.copy(messagesSent = maxOf(parsed.messagesSent, splitCount))
        } else {
            parsed
        }
    }

    private fun saveMetaInTransaction(meta: GroupSenderKeyMeta) {
        val gid = meta.groupId.toString().lowercase(Locale.ROOT)
        vault.put(KIND_SK_META, gid, GroupsStore.bytes(meta.json()))
        vault.put(KIND_SK_COUNT, gid, meta.messagesSent.toString().toByteArray(Charsets.UTF_8))
    }

    /**
     * Immediately invalidates and wipes the local Sender Key for [groupId] so forward secrecy is
     * guaranteed before the next broadcast after any member removal, departure, or block.
     */
    fun markRotationRequired(groupId: UUID, reason: String) = vault.transaction {
        markRotationRequiredInTransaction(groupId, reason)
    }

    fun markRotationRequiredInTransaction(groupId: UUID, reason: String) {
        backend.deleteLocalSenderKeyInTransaction(groupId)
        val prior = metaInTransaction(groupId) ?: GroupSenderKeyMeta(groupId = groupId)
        saveMetaInTransaction(
            prior.copy(
                messagesSent = 0,
                distributedToDevices = emptyMap(),
                needsRotation = true,
                hasLocalKey = false,
                lastRotationReason = reason,
            )
        )
    }

    /**
     * Ensures the local device has a valid, up-to-date Sender Key for [groupId], rotating
     * automatically whenever [SenderKeyRotationPolicy] requires it (member removal, `>= 2,000`
     * messages, `>= 7 days`, device replacement, or `serverKeyGeneration` bump).
     */
    fun ensureLocalSenderKey(
        groupId: UUID,
        nowMs: Long,
        serverKeyGeneration: Int = 0,
        forceRotate: Boolean = false,
        forceReason: String? = null,
    ): LocalSenderKeyPrepared = vault.transaction {
        val existing = metaInTransaction(groupId)
        val recordPresent = backend.hasLocalSenderKeyInTransaction(groupId)
        val decision =
            if (existing == null || !existing.hasLocalKey || !recordPresent) {
                SenderKeyRotationDecision(
                    mustRotate = true,
                    reasons = listOf(SenderKeyRotationReason.DEVICE_REPLACED),
                )
            } else {
                val baseDecision =
                    SenderKeyRotationPolicy.evaluate(
                        SenderKeyRotationState(
                            keyGeneration = existing.keyGeneration,
                            serverKeyGeneration =
                                maxOf(existing.keyGeneration, serverKeyGeneration),
                            createdAtMs = existing.createdAtMs,
                            messagesSent = existing.messagesSent,
                            memberRemovedSinceLastSend = existing.needsRotation || forceRotate,
                            deviceReplaced = false,
                        ),
                        nowMs = nowMs,
                    )
                if (forceRotate && !baseDecision.mustRotate) {
                    SenderKeyRotationDecision(
                        mustRotate = true,
                        reasons = listOf(SenderKeyRotationReason.MEMBER_REMOVED),
                    )
                } else {
                    baseDecision
                }
            }

        if (decision.mustRotate) {
            backend.deleteLocalSenderKeyInTransaction(groupId)
            val skdmBytes = backend.createLocalSenderKeySkdmInTransaction(groupId)
            val nextGen =
                maxOf((existing?.keyGeneration ?: 0) + 1, serverKeyGeneration.coerceAtLeast(1))
            val reasonWire =
                forceReason ?: decision.reasons.firstOrNull()?.wire ?: "rotation_policy"
            val fresh =
                GroupSenderKeyMeta(
                    groupId = groupId,
                    distributionId = groupId,
                    keyGeneration = nextGen,
                    createdAtMs = nowMs,
                    messagesSent = 0,
                    distributedToDevices = emptyMap(),
                    needsRotation = false,
                    hasLocalKey = true,
                    lastRotationReason = reasonWire,
                    pendingBootstrapPeers = existing?.pendingBootstrapPeers.orEmpty(),
                )
            saveMetaInTransaction(fresh)
            LocalSenderKeyPrepared(
                meta = fresh,
                skdmBytes = skdmBytes,
                rotated = true,
                rotationReasons = decision.reasons,
            )
        } else {
            val currentSkdmBytes = backend.createLocalSenderKeySkdmInTransaction(groupId)
            LocalSenderKeyPrepared(
                meta = requireNotNull(existing),
                skdmBytes = currentSkdmBytes,
                rotated = false,
                rotationReasons = emptyList(),
            )
        }
    }

    /**
     * Returns active roster peers (excluding self, blocked peers, peers without active devices, and
     * peers under persisted skip/backoff for their current `device_id`) whose current `device_id`
     * has not yet received our active Sender Key.
     */
    fun missingDistributionTargets(
        groupId: UUID,
        rosterMembers: List<GroupMember>,
        blockedPeers: Set<UUID>,
        onlyTargets: Set<UUID>? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): List<GroupMember> = vault.transaction {
        val gid = groupId.toString().lowercase(Locale.ROOT)
        val current = metaInTransaction(groupId)
        val delivered = current?.distributedToDevices.orEmpty()
        rosterMembers.filter { member ->
            val deviceId = member.device
            if (
                member.id == vault.account ||
                    deviceId == null ||
                    member.id in blockedPeers ||
                    vault.get("blocked", member.id.toString()) != null ||
                    vault.get("peer-recovery-needed", member.id.toString()) != null ||
                    (onlyTargets != null && member.id !in onlyTargets) ||
                    delivered[member.id] == deviceId
            ) {
                false
            } else {
                val skip = peerSkipStateInTransaction(gid, member.id)
                skip == null || !skip.shouldSkip(deviceId, nowMs)
            }
        }
    }

    fun peerSkipState(groupId: UUID, peerId: UUID): SkdmPeerSkipState? = vault.transaction {
        peerSkipStateInTransaction(groupId.toString().lowercase(Locale.ROOT), peerId)
    }

    private fun peerSkipStateInTransaction(gidLower: String, peerId: UUID): SkdmPeerSkipState? =
        vault.get(KIND_SK_SKIP, "$gidLower/${peerId.toString().lowercase(Locale.ROOT)}")?.let {
            parseStoredRecord("peer_skip_parse") { SkdmPeerSkipState.parse(GroupsStore.json(it)) }
        }

    /** Persists per-`(groupId, userId, deviceId)` skip/backoff state preventing retry storms. */
    fun recordPeerSkips(
        groupId: UUID,
        entries: List<Triple<UUID, UUID, String>>,
        blocked: Boolean,
        nowMs: Long,
    ) = vault.transaction {
        if (entries.isEmpty()) return@transaction
        val gid = groupId.toString().lowercase(Locale.ROOT)
        for ((peerId, deviceId, reason) in entries) {
            val uid = peerId.toString().lowercase(Locale.ROOT)
            val prev = peerSkipStateInTransaction(gid, peerId)
            val next = SkdmPeerSkipState.nextState(prev, deviceId, reason, blocked, nowMs)
            vault.put(KIND_SK_SKIP, "$gid/$uid", GroupsStore.bytes(next.json()))
        }
    }

    /** Marks a single requester peer as needing a fresh SKDM copy without rotating the key. */
    fun invalidateDistributedPeer(groupId: UUID, peerId: UUID) = vault.transaction {
        val gid = groupId.toString().lowercase(Locale.ROOT)
        val uid = peerId.toString().lowercase(Locale.ROOT)
        if (vault.get("blocked", peerId.toString()) == null) {
            vault.remove(KIND_SK_SKIP, "$gid/$uid")
        }
        val current = metaInTransaction(groupId) ?: return@transaction
        if (peerId !in current.distributedToDevices) return@transaction
        saveMetaInTransaction(
            current.copy(distributedToDevices = current.distributedToDevices - peerId)
        )
    }

    /**
     * Records peers whose `BootstrapRosterPacket` must be delivered once the roster matches server.
     */
    internal fun markBootstrapNeededPeersInTransaction(groupId: UUID, peerIds: Set<UUID>) {
        val targets = peerIds.filter { it != vault.account }.toSet()
        if (targets.isEmpty()) return
        val gid = groupId.toString().lowercase(Locale.ROOT)
        for (peerId in targets) {
            if (vault.get("blocked", peerId.toString()) == null) {
                vault.remove(KIND_SK_SKIP, "$gid/${peerId.toString().lowercase(Locale.ROOT)}")
            }
        }
        val current = metaInTransaction(groupId) ?: GroupSenderKeyMeta(groupId = groupId)
        saveMetaInTransaction(
            current.copy(
                pendingBootstrapPeers = current.pendingBootstrapPeers + targets,
                distributedToDevices = current.distributedToDevices - targets,
            )
        )
    }

    /**
     * Collects peers awaiting a matching `BootstrapRosterPacket`: explicit [pendingBootstrapPeers]
     * plus members added at/after [priorApprovedEpoch] whose last delivered SKDM predates
     * [currentEpoch] (never touching settled older members in large rooms).
     */
    internal fun peersNeedingBootstrapInTransaction(
        groupId: UUID,
        rosterMembers: List<GroupMember>,
        blockedPeers: Set<UUID>,
        currentEpoch: Int,
        priorApprovedEpoch: Int?,
    ): Set<UUID> {
        val current = metaInTransaction(groupId) ?: return emptySet()
        val activeById = rosterMembers.associateBy { it.id }
        val result = LinkedHashSet<UUID>()
        for (peerId in current.pendingBootstrapPeers) {
            val member = activeById[peerId] ?: continue
            if (
                peerId != vault.account &&
                    member.device != null &&
                    peerId !in blockedPeers &&
                    vault.get("blocked", peerId.toString()) == null
            ) {
                result += peerId
            }
        }
        if (priorApprovedEpoch != null && currentEpoch > priorApprovedEpoch) {
            for (member in rosterMembers) {
                if (
                    member.id == vault.account ||
                        member.device == null ||
                        member.id in blockedPeers ||
                        vault.get("blocked", member.id.toString()) != null
                ) {
                    continue
                }
                val deliveredEpoch = current.distributedToEpochs[member.id] ?: 0
                if (member.joinedEpoch >= priorApprovedEpoch && deliveredEpoch < currentEpoch) {
                    result += member.id
                }
            }
        }
        return result
    }

    /** Persists confirmed SKDM delivery for the exact `(userId -> deviceId)` pairs admitted. */
    fun recordDelivered(
        groupId: UUID,
        deliveredDevices: Map<UUID, UUID>,
        epoch: Int? = null,
        bootstrappedPeers: Set<UUID> = emptySet(),
    ) = vault.transaction {
        if (deliveredDevices.isEmpty()) return@transaction
        val gid = groupId.toString().lowercase(Locale.ROOT)
        for (peerId in deliveredDevices.keys) {
            vault.remove(KIND_SK_SKIP, "$gid/${peerId.toString().lowercase(Locale.ROOT)}")
        }
        val current = metaInTransaction(groupId) ?: return@transaction
        if (current.needsRotation || !current.hasLocalKey) return@transaction
        val nextEpochs =
            if (epoch != null && epoch > 0) {
                current.distributedToEpochs + deliveredDevices.keys.associateWith { epoch }
            } else {
                current.distributedToEpochs
            }
        val nextPendingBootstrap =
            if (bootstrappedPeers.isEmpty()) current.pendingBootstrapPeers
            else current.pendingBootstrapPeers - bootstrappedPeers
        saveMetaInTransaction(
            current.copy(
                distributedToDevices = current.distributedToDevices + deliveredDevices,
                distributedToEpochs = nextEpochs,
                pendingBootstrapPeers = nextPendingBootstrap,
            )
        )
    }

    /**
     * Encrypts 1 single Sender Key ciphertext (`cipher_type = 7`) for [groupId] and increments
     * `group-sk-count` atomically inside a vault transaction without rewriting `group-sk-meta`.
     */
    fun encryptBroadcast(groupId: UUID, plaintext: ByteArray, nowMs: Long): ByteArray =
        vault.transaction {
            encryptBroadcastInTransaction(groupId, plaintext)
        }

    internal fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray {
        val current =
            requireNotNull(metaInTransaction(groupId)) {
                "Local Sender Key has not been initialized for group $groupId"
            }
        require(!current.needsRotation && current.hasLocalKey) {
            "Sender Key rotation is mandatory before sending to group $groupId"
        }
        require(backend.hasLocalSenderKeyInTransaction(groupId)) {
            "Missing local SenderKeyRecord for group $groupId"
        }
        val serialized = backend.encryptBroadcastInTransaction(groupId, plaintext)
        require(serialized.size in 32..MAX_BROADCAST_CIPHERTEXT_BYTES) {
            "Invalid Sender Key ciphertext size: ${serialized.size}"
        }
        val gid = groupId.toString().lowercase(Locale.ROOT)
        vault.put(
            KIND_SK_COUNT,
            gid,
            (current.messagesSent + 1).toString().toByteArray(Charsets.UTF_8),
        )
        return serialized
    }

    /**
     * Atomically replays a previously persisted Sender Key ciphertext for `(groupId, messageId)`
     * while `expectedEpoch` and `kind` still match, OR encrypts once and persists the exact
     * ciphertext into `"group-broadcast-pending"` inside the exact same vault transaction as
     * [encryptBroadcastInTransaction] so retries never advance the Sender Key ratchet twice.
     */
    fun encryptOrLoadPendingBroadcast(
        groupId: UUID,
        messageId: UUID,
        expectedEpoch: Int,
        kind: String,
        plaintextProvider: () -> ByteArray,
        nowMs: Long,
    ): ByteArray = vault.transaction {
        val key = pendingBroadcastKey(groupId, messageId)
        val existing =
            vault.get(KIND_V2_PENDING_BROADCAST, key)?.let { raw ->
                parseStoredRecord("pending_broadcast_parse") { GroupsStore.json(raw) }
            }
        if (
            existing != null &&
                existing.optInt("expected_epoch", -1) == expectedEpoch &&
                existing.optNonNullString("kind") == kind
        ) {
            val cachedB64 = existing.optNonNullString("ciphertext_b64").orEmpty()
            if (cachedB64.isNotEmpty()) {
                val cached =
                    parseStoredRecord("pending_broadcast_b64") {
                        Base64.getDecoder().decode(cachedB64)
                    }
                if (cached != null && cached.size in 32..MAX_BROADCAST_CIPHERTEXT_BYTES) {
                    return@transaction cached
                }
            }
        }
        val serialized = encryptBroadcastInTransaction(groupId, plaintextProvider())
        val record =
            JSONObject()
                .put("group_id", groupId.toString().lowercase(Locale.ROOT))
                .put("message_id", messageId.toString().lowercase(Locale.ROOT))
                .put("expected_epoch", expectedEpoch)
                .put("kind", kind)
                .put("ciphertext_b64", Base64.getEncoder().encodeToString(serialized))
                .put("created_at_ms", nowMs)
        vault.put(KIND_V2_PENDING_BROADCAST, key, GroupsStore.bytes(record))
        serialized
    }

    fun clearPendingBroadcast(groupId: UUID, messageId: UUID) = vault.transaction {
        clearPendingBroadcastInTransaction(groupId, messageId)
    }

    fun clearPendingBroadcastInTransaction(groupId: UUID, messageId: UUID) {
        vault.remove(KIND_V2_PENDING_BROADCAST, pendingBroadcastKey(groupId, messageId))
    }

    private fun pendingBroadcastKey(groupId: UUID, messageId: UUID): String =
        "${groupId.toString().lowercase(Locale.ROOT)}/${messageId.toString().lowercase(Locale.ROOT)}"

    /**
     * Decrypts a single Sender Key broadcast ciphertext from [senderUserId] using the pinned
     * canonical sender address `SignalProtocolAddress(senderUserId.lowercase, 1)`.
     */
    fun decryptBroadcast(
        groupId: UUID,
        senderUserId: UUID,
        ciphertext: ByteArray,
    ): BroadcastDecryptResult = vault.transaction {
        decryptBroadcastInTransaction(groupId, senderUserId, ciphertext)
    }

    /**
     * In-transaction decrypt enforcing `SenderKeyMessage.distributionId == groupId` BEFORE invoking
     * `GroupCipher.decrypt` so cross-group replays never burn or advance a peer's Sender Key chain.
     */
    fun decryptBroadcastInTransaction(
        groupId: UUID,
        senderUserId: UUID,
        ciphertext: ByteArray,
    ): BroadcastDecryptResult =
        backend.decryptBroadcastInTransaction(groupId, senderUserId, ciphertext)

    /**
     * Seals a pairwise Signal `CipherInput` envelope carrying `:core`'s canonical
     * [GroupV2SKDMPayload] (matching iOS byte-for-byte) with optional zlib-compressed
     * [BootstrapRosterPacket] for newly joining or reinstalled members.
     */
    fun sealSkdmEnvelope(
        groupId: UUID,
        epoch: Int,
        recipientUserId: UUID,
        recipientDeviceId: UUID,
        skdmBytes: ByteArray,
        bootstrapPacketZlib: ByteArray? = null,
        nowMs: Long = System.currentTimeMillis(),
        keyGeneration: Int? = null,
    ): JSONObject = vault.transaction {
        require(backend.containsPeerSessionInTransaction(recipientUserId)) {
            "Pairwise Signal session required before sealing SKDM for $recipientUserId"
        }
        val effectiveGen =
            (keyGeneration ?: metaInTransaction(groupId)?.keyGeneration ?: 1).coerceAtLeast(1)
        val envelopeId = UUID.randomUUID()
        val canonicalGid = groupId.toString().lowercase(Locale.ROOT)
        val innerPayload =
            GroupV2SKDMPayload(
                groupId = canonicalGid,
                distributionId = canonicalGid,
                senderId = vault.account.toString().lowercase(Locale.ROOT),
                senderDeviceId = backend.localDeviceId.toString().lowercase(Locale.ROOT),
                keyGeneration = effectiveGen,
                skdmB64 = Base64.getEncoder().encodeToString(skdmBytes),
                bootstrapRosterZlib =
                    bootstrapPacketZlib?.let { Base64.getEncoder().encodeToString(it) },
            )
        val (cipherType, raw) =
            backend.sealPairwiseInTransaction(recipientUserId, innerPayload.encode())
        require(cipherType in setOf(2, 3) && raw.size in 32..MAX_BROADCAST_CIPHERTEXT_BYTES)
        JSONObject()
            .put("id", envelopeId.toString().lowercase(Locale.ROOT))
            .put("recipient_id", recipientUserId.toString().lowercase(Locale.ROOT))
            .put("recipient_device_id", recipientDeviceId.toString().lowercase(Locale.ROOT))
            .put("cipher_type", cipherType)
            .put("ciphertext", Base64.getEncoder().encodeToString(raw))
    }

    /**
     * Processes a raw `SenderKeyDistributionMessage` directly into `DurableSignalStore` for
     * `(senderUserId, groupId)`.
     */
    fun processSenderKeyDistribution(
        groupId: UUID,
        senderUserId: UUID,
        senderDeviceId: UUID,
        skdmBytes: ByteArray,
    ) = vault.transaction {
        processSenderKeyDistributionInTransaction(groupId, senderUserId, senderDeviceId, skdmBytes)
    }

    fun processSenderKeyDistributionInTransaction(
        groupId: UUID,
        senderUserId: UUID,
        senderDeviceId: UUID,
        skdmBytes: ByteArray,
    ) {
        backend.processSenderKeyDistributionInTransaction(groupId, senderUserId, skdmBytes)
        vault.put(
            KIND_SK_PEER,
            "${groupId.toString().lowercase(Locale.ROOT)}/${senderUserId.toString().lowercase(Locale.ROOT)}",
            senderDeviceId.toString().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8),
        )
    }

    /**
     * Decrypts a pairwise `group_kind == "skdm"` incoming envelope from `/v1/messages/pending`,
     * installs the sender's `SenderKeyDistributionMessage`, and decodes any attached
     * [BootstrapRosterPacket].
     */
    fun openIncomingSkdmEnvelope(
        item: GroupIncoming,
        autoAcceptUnverifiedLargeGroup: Boolean = false,
        deferBootstrapReceipt: Boolean = false,
    ): OpenedSkdmPacket? = vault.transaction {
        val route = item.routed
        val env = route.envelope
        require(
            item.kind == "skdm" &&
                route.recipientDevice == backend.localDeviceId &&
                env.recipient == vault.account &&
                env.sender != vault.account &&
                env.type in setOf(2, 3) &&
                env.ciphertext.size in 32..MAX_BROADCAST_CIPHERTEXT_BYTES
        )
        if (vault.get("blocked", env.sender.toString()) != null) {
            vault.put("group-receipt", env.id.toString(), byteArrayOf(1))
            return@transaction null
        }
        val envKey = env.id.toString()
        vault.get(KIND_SKDM_ENVELOPE, envKey)?.let {
            if (!hasPendingBootstrapEnvelopeInTransaction(item.group, env.id)) {
                vault.put("group-receipt", envKey, byteArrayOf(1))
            }
            return@transaction null
        }
        if (vault.get("retired-peer-device", "${env.sender}/${route.senderDevice}") != null) {
            throw RetiredPeerMessage()
        }
        val savedDevice = vault.get("peer-device", env.sender.toString())?.toString(Charsets.UTF_8)
        if (
            savedDevice != null &&
                savedDevice != route.senderDevice.toString() &&
                !autoAcceptUnverifiedLargeGroup
        ) {
            throw PeerIdentityChanged(env.sender)
        }
        if (
            savedDevice != null &&
                savedDevice != route.senderDevice.toString() &&
                autoAcceptUnverifiedLargeGroup
        ) {
            if (SignalKeys.isProtectedFromLargeGroupAutoAcceptInTransaction(vault, env.sender)) {
                throw PeerIdentityChanged(env.sender)
            }
            backend.deletePeerSessionInTransaction(env.sender)
            vault.remove("identity", "${env.sender}/1")
            vault.remove("peer-device", env.sender.toString())
            vault.put("retired-peer-device", "${env.sender}/$savedDevice", byteArrayOf(1))
            SignalKeys.recordPeerIdentityRecoveredInTransaction(
                vault,
                env.sender,
                SignalKeys.ACCEPTED_UNVERIFIED_MARKER,
            )
        }
        val clear = backend.openPairwiseInTransaction(env.sender, env.type, env.ciphertext)
        val payload = GroupV2SKDMPayload.decode(clear)
        val expectedGroupId = item.group.toString().lowercase(Locale.ROOT)
        require(
            payload.groupId == expectedGroupId &&
                payload.distributionId == expectedGroupId &&
                UUID.fromString(payload.senderId) == env.sender &&
                UUID.fromString(payload.senderDeviceId) == route.senderDevice
        ) {
            "SKDM payload binding mismatch"
        }
        val peerScopeKey = "$expectedGroupId/${env.sender.toString().lowercase(Locale.ROOT)}"
        val previousSenderDevice = vault.get(KIND_SK_PEER, peerScopeKey)?.toString(Charsets.UTF_8)
        val previousKeyGen =
            vault.get(KIND_SK_PEER_GEN, peerScopeKey)?.toString(Charsets.UTF_8)?.toIntOrNull()
        val sameSenderDevice =
            previousSenderDevice == null ||
                previousSenderDevice == route.senderDevice.toString().lowercase(Locale.ROOT)
        if (sameSenderDevice && previousKeyGen != null && payload.keyGeneration < previousKeyGen) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_KEY_GENERATION,
                "SKDM key_generation regression: ${payload.keyGeneration} < $previousKeyGen",
            )
        }
        val skdmBytes = payload.skdmBytes()
        processSenderKeyDistributionInTransaction(
            groupId = item.group,
            senderUserId = env.sender,
            senderDeviceId = route.senderDevice,
            skdmBytes = skdmBytes,
        )
        vault.put(
            KIND_SK_PEER_GEN,
            peerScopeKey,
            payload.keyGeneration.toString().toByteArray(Charsets.UTF_8),
        )
        return@transaction finalizeOpenedSkdmInTransaction(
            item = item,
            env = env,
            route = route,
            envKey = envKey,
            payload = payload,
            deferBootstrapReceipt = deferBootstrapReceipt,
        )
    }

    private fun finalizeOpenedSkdmInTransaction(
        item: GroupIncoming,
        env: co.fallsoft.vipi.chat.ChatEnvelope,
        route: co.fallsoft.vipi.crypto.RoutedMessage,
        envKey: String,
        payload: GroupV2SKDMPayload,
        deferBootstrapReceipt: Boolean,
    ): OpenedSkdmPacket {
        val rawBootstrapZlib = payload.bootstrapRosterZlibBytes()
        val bootstrap = rawBootstrapZlib?.let { rawZlib ->
            val decoded = BootstrapRosterPacket.decodeAndVerify(rawZlib)
            require(UUID.fromString(decoded.groupId) == item.group)
            decoded
        }
        vault.put(
            "peer-device",
            env.sender.toString(),
            route.senderDevice.toString().toByteArray(Charsets.UTF_8),
        )
        vault.put(KIND_SKDM_ENVELOPE, envKey, byteArrayOf(1))
        if (bootstrap != null && deferBootstrapReceipt) {
            savePendingBootstrapInTransaction(
                PendingBootstrapRecord(
                    groupId = item.group,
                    envelopeId = env.id,
                    senderId = env.sender,
                    packetZlibB64 = Base64.getEncoder().encodeToString(rawBootstrapZlib),
                    receivedAtMs = System.currentTimeMillis(),
                )
            )
        } else {
            vault.put("group-receipt", envKey, byteArrayOf(1))
        }
        return OpenedSkdmPacket(
            groupId = item.group,
            epoch = item.epoch,
            keyGeneration = payload.keyGeneration,
            senderId = env.sender,
            senderDeviceId = route.senderDevice,
            distributionId = item.group,
            bootstrapPacket = bootstrap,
            envelopeId = env.id,
        )
    }

    private fun pendingBootstrapKey(groupId: UUID, envelopeId: UUID): String =
        "${groupId.toString().lowercase(Locale.ROOT)}/${envelopeId.toString().lowercase(Locale.ROOT)}"

    private fun parsePendingBootstrapRecord(raw: ByteArray): PendingBootstrapRecord? =
        parseStoredRecord("pending_bootstrap_parse") {
            PendingBootstrapRecord.parse(GroupsStore.json(raw))
        }

    private fun parseQuarantinedBroadcast(raw: ByteArray): QuarantinedBroadcast? =
        parseStoredRecord("quarantine_parse") { QuarantinedBroadcast.parse(GroupsStore.json(raw)) }

    private fun hasPendingBootstrapEnvelopeInTransaction(
        groupId: UUID,
        envelopeId: UUID,
    ): Boolean {
        val key = pendingBootstrapKey(groupId, envelopeId)
        val raw = vault.get(KIND_PENDING_BOOTSTRAP, key) ?: return false
        val parsed = parsePendingBootstrapRecord(raw)
        if (parsed == null) {
            vault.remove(KIND_PENDING_BOOTSTRAP, key)
            return false
        }
        return true
    }

    private fun savePendingBootstrapInTransaction(record: PendingBootstrapRecord) {
        vault.put(
            KIND_PENDING_BOOTSTRAP,
            pendingBootstrapKey(record.groupId, record.envelopeId),
            GroupsStore.bytes(record.json()),
        )
    }

    fun pendingBootstraps(groupId: UUID? = null): List<PendingBootstrapRecord> = vault.transaction {
        val prefix = groupId?.let { "${it.toString().lowercase(Locale.ROOT)}/" }
        vault
            .ids(KIND_PENDING_BOOTSTRAP)
            .filter { prefix == null || it.startsWith(prefix) }
            .mapNotNull { key ->
                val raw = vault.get(KIND_PENDING_BOOTSTRAP, key) ?: return@mapNotNull null
                val parsed = parsePendingBootstrapRecord(raw)
                if (parsed == null) {
                    vault.remove(KIND_PENDING_BOOTSTRAP, key)
                }
                parsed
            }
            .sortedBy { it.receivedAtMs }
    }

    fun commitSkdmReceiptAndClearPendingInTransaction(
        groupId: UUID,
        envelopeId: UUID,
        clearAllForGroup: Boolean = false,
    ) {
        vault.put("group-receipt", envelopeId.toString(), byteArrayOf(1))
        vault.remove(KIND_PENDING_BOOTSTRAP, pendingBootstrapKey(groupId, envelopeId))
        if (clearAllForGroup) {
            val prefix = "${groupId.toString().lowercase(Locale.ROOT)}/"
            vault
                .ids(KIND_PENDING_BOOTSTRAP)
                .filter { it.startsWith(prefix) }
                .forEach { key ->
                    vault.get(KIND_PENDING_BOOTSTRAP, key)?.let { raw ->
                        parsePendingBootstrapRecord(raw)?.let { rec ->
                            vault.put("group-receipt", rec.envelopeId.toString(), byteArrayOf(1))
                        }
                    }
                    vault.remove(KIND_PENDING_BOOTSTRAP, key)
                }
        }
    }

    /** Quarantines an undecryptable or unbootstrapped broadcast while awaiting keys/bootstrap. */
    fun quarantineBroadcast(item: QuarantinedBroadcast) = vault.transaction {
        quarantineBroadcastInTransaction(item)
    }

    fun quarantineBroadcastInTransaction(item: QuarantinedBroadcast) {
        val prefix = "${item.groupId.toString().lowercase(Locale.ROOT)}/"
        val existingKeys = vault.ids(KIND_V2_QUARANTINE).filter { it.startsWith(prefix) }
        val key = "$prefix${item.seq.toString().padStart(19, '0')}"
        val existingQuarantinedAt =
            vault
                .get(KIND_V2_QUARANTINE, key)
                ?.let(::parseQuarantinedBroadcast)
                ?.quarantinedAtMs
                ?.takeIf { it > 0L }
        val effectiveItem =
            if (existingQuarantinedAt != null && existingQuarantinedAt < item.quarantinedAtMs) {
                item.copy(quarantinedAtMs = existingQuarantinedAt)
            } else {
                item
            }
        if (existingKeys.size >= MAX_QUARANTINED_PER_GROUP && key !in existingKeys) {
            // Never evict kind == "control" entries so the roster hash chain stays intact.
            val oldestNonControlKey =
                existingKeys.sorted().firstOrNull { candidateKey ->
                    val parsed =
                        vault
                            .get(KIND_V2_QUARANTINE, candidateKey)
                            ?.let(::parseQuarantinedBroadcast)
                    parsed?.kind != "control"
                }
            if (oldestNonControlKey != null) {
                vault.remove(KIND_V2_QUARANTINE, oldestNonControlKey)
            } else if (effectiveItem.kind != "control") {
                return
            }
        }
        vault.put(KIND_V2_QUARANTINE, key, GroupsStore.bytes(effectiveItem.json()))
    }

    fun allQuarantined(groupId: UUID): List<QuarantinedBroadcast> = vault.transaction {
        val prefix = "${groupId.toString().lowercase(Locale.ROOT)}/"
        vault
            .ids(KIND_V2_QUARANTINE)
            .filter { it.startsWith(prefix) }
            .mapNotNull { key ->
                vault.get(KIND_V2_QUARANTINE, key)?.let(::parseQuarantinedBroadcast)
            }
            .sortedBy { it.seq }
    }

    fun quarantinedForSender(groupId: UUID, senderId: UUID): List<QuarantinedBroadcast> =
        allQuarantined(groupId).filter { it.senderId == senderId }

    fun quarantinedSenders(groupId: UUID): Set<UUID> =
        allQuarantined(groupId).mapTo(LinkedHashSet()) { it.senderId }

    fun removeQuarantined(groupId: UUID, seq: Long) = vault.transaction {
        removeQuarantinedInTransaction(groupId, seq)
    }

    fun removeQuarantinedInTransaction(groupId: UUID, seq: Long) {
        val key = "${groupId.toString().lowercase(Locale.ROOT)}/${seq.toString().padStart(19, '0')}"
        vault.remove(KIND_V2_QUARANTINE, key)
    }

    /**
     * Prunes corrupt, expired ([QUARANTINE_TTL_MS] = 7 days), or [blockedPeers] quarantine entries,
     * then returns the lowest remaining unresolved `kind == "control"` sequence number if any.
     */
    fun minUnresolvedControlSeqInTransaction(
        groupId: UUID,
        blockedPeers: Set<UUID>,
        nowMs: Long,
    ): Long? = scanAndPruneQuarantineInTransaction(groupId, blockedPeers, nowMs, null).first

    /**
     * Returns the lowest unresolved quarantined sequence (both `control` and `message`) so
     * broadcast ACK never skips an unbootstrapped or missing-key message. Strictly bounded to avoid
     * poison- pill pinning in large rooms: corrupt/expired/blocked rows are pruned immediately,
     * excess legacy rows beyond [MAX_QUARANTINED_PER_GROUP] drop oldest non-control rows, and
     * `message` rows lagging more than [MAX_MESSAGE_CURSOR_HOLDBACK_LAG] behind
     * [highestObservedSeq] stop holding back the cursor while remaining quarantined for SKDM
     * replay.
     */
    fun minUnresolvedBroadcastSeqInTransaction(
        groupId: UUID,
        blockedPeers: Set<UUID>,
        nowMs: Long,
        highestObservedSeq: Long,
    ): Long? {
        val (minControl, minMessage) =
            scanAndPruneQuarantineInTransaction(groupId, blockedPeers, nowMs, highestObservedSeq)
        return when {
            minControl == null -> minMessage
            minMessage == null -> minControl
            else -> minOf(minControl, minMessage)
        }
    }

    private fun scanAndPruneQuarantineInTransaction(
        groupId: UUID,
        blockedPeers: Set<UUID>,
        nowMs: Long,
        highestObservedSeq: Long?,
    ): Pair<Long?, Long?> {
        val prefix = "${groupId.toString().lowercase(Locale.ROOT)}/"
        var minControlSeq: Long? = null
        var controlCount = 0
        val messages = mutableListOf<Pair<String, QuarantinedBroadcast>>()
        for (key in vault.ids(KIND_V2_QUARANTINE).filter { it.startsWith(prefix) }) {
            val raw = vault.get(KIND_V2_QUARANTINE, key) ?: continue
            val parsed = parseQuarantinedBroadcast(raw)
            if (parsed == null) {
                vault.remove(KIND_V2_QUARANTINE, key)
                continue
            }
            val expired =
                parsed.quarantinedAtMs > 0L && nowMs - parsed.quarantinedAtMs >= QUARANTINE_TTL_MS
            val blocked =
                parsed.senderId in blockedPeers ||
                    vault.get("blocked", parsed.senderId.toString()) != null
            if (expired || blocked) {
                vault.remove(KIND_V2_QUARANTINE, key)
                continue
            }
            if (parsed.kind == "control") {
                controlCount++
                if (minControlSeq == null || parsed.seq < minControlSeq) {
                    minControlSeq = parsed.seq
                }
            } else {
                messages += key to parsed
            }
        }
        val excess = (controlCount + messages.size) - MAX_QUARANTINED_PER_GROUP
        val keptMessages =
            if (excess > 0) {
                val sorted = messages.sortedBy { it.second.seq }
                sorted.take(excess).forEach { (key, _) -> vault.remove(KIND_V2_QUARANTINE, key) }
                sorted.drop(excess)
            } else messages
        val minMessageSeq = highestObservedSeq?.let { highest ->
            keptMessages
                .asSequence()
                .map { it.second.seq }
                .filter { highest - it <= MAX_MESSAGE_CURSOR_HOLDBACK_LAG }
                .minOrNull()
        }
        return minControlSeq to minMessageSeq
    }

    fun broadcastCursor(groupId: UUID): Long = vault.transaction {
        broadcastCursorInTransaction(groupId)
    }

    fun broadcastCursorOrNull(groupId: UUID): Long? = vault.transaction {
        broadcastCursorOrNullInTransaction(groupId)
    }

    fun broadcastCursorOrNullInTransaction(groupId: UUID): Long? =
        vault
            .get(GroupsStore.GROUP_V2_CURSOR_KIND, groupId.toString())
            ?.toString(Charsets.UTF_8)
            ?.toLongOrNull()

    fun broadcastCursorInTransaction(groupId: UUID): Long =
        broadcastCursorOrNullInTransaction(groupId) ?: 0L

    fun ackedBroadcastCursorOrNull(groupId: UUID): Long? = vault.transaction {
        ackedBroadcastCursorOrNullInTransaction(groupId)
    }

    fun ackedBroadcastCursorOrNullInTransaction(groupId: UUID): Long? =
        vault
            .get(KIND_BROADCAST_ACKED_CURSOR, groupId.toString())
            ?.toString(Charsets.UTF_8)
            ?.toLongOrNull()

    fun saveAckedBroadcastCursor(groupId: UUID, seq: Long) = vault.transaction {
        saveAckedBroadcastCursorInTransaction(groupId, seq)
    }

    fun saveAckedBroadcastCursorInTransaction(groupId: UUID, seq: Long) {
        val current = ackedBroadcastCursorOrNullInTransaction(groupId)
        if (current == null || seq > current) {
            vault.put(
                KIND_BROADCAST_ACKED_CURSOR,
                groupId.toString(),
                seq.toString().toByteArray(Charsets.UTF_8),
            )
        }
    }

    fun saveBroadcastCursor(groupId: UUID, seq: Long) = vault.transaction {
        saveBroadcastCursorInTransaction(groupId, seq)
    }

    fun saveBroadcastCursorInTransaction(groupId: UUID, seq: Long) {
        val current = broadcastCursorOrNullInTransaction(groupId)
        if (current == null || seq > current) {
            vault.put(
                GroupsStore.GROUP_V2_CURSOR_KIND,
                groupId.toString(),
                seq.toString().toByteArray(Charsets.UTF_8),
            )
        }
    }

    fun pinBroadcastCursorInTransaction(groupId: UUID, seq: Long) {
        if (broadcastCursorOrNullInTransaction(groupId) == null) {
            vault.put(
                GroupsStore.GROUP_V2_CURSOR_KIND,
                groupId.toString(),
                seq.coerceAtLeast(0L).toString().toByteArray(Charsets.UTF_8),
            )
        }
    }

    fun clearPeerSenderKeyStateInTransaction(groupId: UUID, peerId: UUID) {
        backend.deletePeerSenderKeyInTransaction(groupId, peerId)
        clearPeerKeyMetadataInTransaction(vault, groupId, peerId)
    }

    fun purgeGroupInTransaction(groupId: UUID) {
        backend.deleteLocalSenderKeyInTransaction(groupId)
        val suffix = "/$groupId"
        val lowerSuffix = "/${groupId.toString().lowercase(Locale.ROOT)}"
        vault
            .ids(KIND_SENDER_KEY)
            .filter { it.endsWith(suffix) || it.endsWith(lowerSuffix) }
            .forEach { vault.remove(KIND_SENDER_KEY, it) }
        purgeGroupMetadataInTransaction(vault, groupId)
    }

    companion object {
        private const val TAG = "GroupsV2SenderKeys"

        internal fun <T> parseStoredRecord(label: String, block: () -> T): T? =
            try {
                block()
            } catch (error: JSONException) {
                logSenderKeysWarn("$label:${error.javaClass.simpleName}")
                null
            } catch (error: IllegalArgumentException) {
                logSenderKeysWarn("$label:${error.javaClass.simpleName}")
                null
            }

        private fun logSenderKeysWarn(detail: String) {
            runCatching { Log.w(TAG, detail) }
        }

        const val SENDER_KEY_CIPHER_TYPE = CiphertextMessage.SENDERKEY_TYPE
        const val SKDM_PAYLOAD_KIND = GroupV2SKDMPayload.WIRE_KIND
        const val KIND_SENDER_KEY = co.fallsoft.vipi.crypto.GroupsVaultKinds.SENDER_KEY
        const val KIND_SK_META = co.fallsoft.vipi.crypto.GroupsVaultKinds.SK_META
        const val KIND_SK_COUNT = co.fallsoft.vipi.crypto.GroupsVaultKinds.SK_COUNT
        const val KIND_SK_PEER = co.fallsoft.vipi.crypto.GroupsVaultKinds.SK_PEER
        const val KIND_SK_PEER_GEN = co.fallsoft.vipi.crypto.GroupsVaultKinds.SK_PEER_GEN
        const val KIND_SK_SKIP = co.fallsoft.vipi.crypto.GroupsVaultKinds.SK_SKIP
        const val KIND_SKDM_ENVELOPE = co.fallsoft.vipi.crypto.GroupsVaultKinds.SKDM_ENVELOPE
        const val KIND_V2_QUARANTINE = co.fallsoft.vipi.crypto.GroupsVaultKinds.V2_QUARANTINE
        const val KIND_V2_CONTROL_OUTBOX =
            co.fallsoft.vipi.crypto.GroupsVaultKinds.V2_CONTROL_OUTBOX
        const val KIND_V2_PENDING_BROADCAST =
            co.fallsoft.vipi.crypto.GroupsVaultKinds.V2_PENDING_BROADCAST
        const val KIND_BROADCAST_ACKED_CURSOR =
            co.fallsoft.vipi.crypto.GroupsVaultKinds.BROADCAST_ACKED_CURSOR
        const val KIND_PENDING_BOOTSTRAP =
            co.fallsoft.vipi.crypto.GroupsVaultKinds.PENDING_BOOTSTRAP
        const val MAX_BROADCAST_CIPHERTEXT_BYTES = 65_536
        const val MAX_QUARANTINED_PER_GROUP = 128
        const val MAX_MESSAGE_CURSOR_HOLDBACK_LAG = 500L
        const val QUARANTINE_TTL_MS = 7L * 24L * 60L * 60L * 1_000L

        val ALL_VAULT_KINDS: List<String> = co.fallsoft.vipi.crypto.GroupsVaultKinds.ALL

        internal fun isMissingSenderKeyStateMessage(message: String?): Boolean {
            if (message.isNullOrBlank()) return false
            val low = message.lowercase(Locale.ROOT)
            return low.contains("missing sender key state") ||
                low.contains("could not find chain id") ||
                low.contains("invalid sender key session") ||
                low.contains("no sender key")
        }

        fun senderAddress(senderUserId: UUID): SignalProtocolAddress =
            SignalProtocolAddress(senderUserId.toString().lowercase(Locale.ROOT), 1)

        fun clearPeerKeyMetadataInTransaction(vault: VaultStore, groupId: UUID, peerId: UUID) {
            val scopeKey =
                "${groupId.toString().lowercase(Locale.ROOT)}/${peerId.toString().lowercase(Locale.ROOT)}"
            vault.remove(KIND_SK_PEER, scopeKey)
            vault.remove(KIND_SK_PEER_GEN, scopeKey)
            vault.remove(KIND_SK_SKIP, scopeKey)
        }

        fun purgePeerSkipsInTransaction(vault: VaultStore, peerId: UUID): Int {
            val suffix = "/${peerId.toString().lowercase(Locale.ROOT)}"
            val matching = vault.ids(KIND_SK_SKIP).filter { it.endsWith(suffix) }
            matching.forEach { vault.remove(KIND_SK_SKIP, it) }
            return matching.size
        }

        fun purgeGroupMetadataInTransaction(vault: VaultStore, groupId: UUID) {
            val gid = groupId.toString().lowercase(Locale.ROOT)
            vault.remove(GroupsStore.GROUP_V2_CURSOR_KIND, groupId.toString())
            vault.remove(KIND_BROADCAST_ACKED_CURSOR, groupId.toString())
            vault.remove(GroupsMembership.KIND_APPROVED_EPOCH, groupId.toString())
            vault.remove(KIND_SK_META, gid)
            vault.remove(KIND_SK_COUNT, gid)
            val prefix = "$gid/"
            for (kind in
                listOf(
                    KIND_SK_PEER,
                    KIND_SK_PEER_GEN,
                    KIND_SK_SKIP,
                    KIND_V2_QUARANTINE,
                    KIND_V2_CONTROL_OUTBOX,
                    KIND_V2_PENDING_BROADCAST,
                    KIND_PENDING_BOOTSTRAP,
                )) {
                vault.ids(kind).filter { it.startsWith(prefix) }.forEach { vault.remove(kind, it) }
            }
        }
    }
}
