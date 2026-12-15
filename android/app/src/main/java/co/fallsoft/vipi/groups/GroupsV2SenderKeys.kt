package co.fallsoft.vipi.groups

import co.fallsoft.vipi.crypto.DurableSignalStore
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.VaultStore
import java.util.Base64
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.signal.libsignal.protocol.DuplicateMessageException
import org.signal.libsignal.protocol.InvalidMessageException
import org.signal.libsignal.protocol.LegacyMessageException
import org.signal.libsignal.protocol.NoSessionException
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.UntrustedIdentityException
import org.signal.libsignal.protocol.groups.GroupCipher
import org.signal.libsignal.protocol.groups.GroupSessionBuilder
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SenderKeyDistributionMessage
import org.signal.libsignal.protocol.message.SignalMessage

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
) {
    fun json(): JSONObject {
        val dist = JSONObject()
        for ((uid, did) in distributedToDevices) {
            dist.put(uid.toString().lowercase(Locale.ROOT), did.toString().lowercase(Locale.ROOT))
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
            .also { obj -> lastRotationReason?.let { obj.put("last_rotation_reason", it) } }
    }

    companion object {
        fun parse(o: JSONObject): GroupSenderKeyMeta {
            val gid = UUID.fromString(o.getString("group_id"))
            val distId =
                o.optString("distribution_id", "").takeIf { it.isNotEmpty() }?.let(UUID::fromString)
                    ?: gid
            val distObj = o.optJSONObject("distributed_to_devices") ?: JSONObject()
            val distributed = LinkedHashMap<UUID, UUID>(distObj.length())
            for (k in distObj.keys()) {
                val uid = runCatching { UUID.fromString(k) }.getOrNull() ?: continue
                val did =
                    runCatching { UUID.fromString(distObj.getString(k)) }.getOrNull() ?: continue
                distributed[uid] = did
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
                lastRotationReason = o.optString("last_rotation_reason", "").ifEmpty { null },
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
    val senderId: UUID,
    val senderDeviceId: UUID,
    val distributionId: UUID,
    val bootstrapPacket: BootstrapRosterPacket?,
)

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
                    runCatching { UUID.fromString(attArr.getString(idx)) }.getOrNull()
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
    private val store: DurableSignalStore,
    private val core: MessagingCore,
) {
    val localAddress: SignalProtocolAddress
        get() = senderAddress(vault.account)

    fun meta(groupId: UUID): GroupSenderKeyMeta? = vault.transaction { metaInTransaction(groupId) }

    fun metaInTransaction(groupId: UUID): GroupSenderKeyMeta? =
        vault.get(KIND_SK_META, groupId.toString().lowercase(Locale.ROOT))?.let {
            GroupSenderKeyMeta.parse(GroupsStore.json(it))
        }

    private fun saveMetaInTransaction(meta: GroupSenderKeyMeta) {
        vault.put(
            KIND_SK_META,
            meta.groupId.toString().lowercase(Locale.ROOT),
            GroupsStore.bytes(meta.json()),
        )
    }

    /**
     * Immediately invalidates and wipes the local Sender Key for [groupId] so forward secrecy is
     * guaranteed before the next broadcast after any member removal, departure, or block.
     */
    fun markRotationRequired(groupId: UUID, reason: String) = vault.transaction {
        markRotationRequiredInTransaction(groupId, reason)
    }

    fun markRotationRequiredInTransaction(groupId: UUID, reason: String) {
        store.deleteSenderKey(localAddress, groupId)
        val prior = metaInTransaction(groupId) ?: GroupSenderKeyMeta(groupId = groupId)
        saveMetaInTransaction(
            prior.copy(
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
        val recordPresent = store.loadSenderKey(localAddress, groupId) != null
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

        val builder = GroupSessionBuilder(store)
        if (decision.mustRotate) {
            store.deleteSenderKey(localAddress, groupId)
            val skdm = builder.create(localAddress, groupId)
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
                )
            saveMetaInTransaction(fresh)
            LocalSenderKeyPrepared(
                meta = fresh,
                skdmBytes = skdm.serialize(),
                rotated = true,
                rotationReasons = decision.reasons,
            )
        } else {
            val currentSkdm = builder.create(localAddress, groupId)
            LocalSenderKeyPrepared(
                meta = requireNotNull(existing),
                skdmBytes = currentSkdm.serialize(),
                rotated = false,
                rotationReasons = emptyList(),
            )
        }
    }

    /**
     * Returns active roster peers (excluding self, blocked peers, and peers without active devices)
     * whose current `device_id` has not yet received our active Sender Key.
     */
    fun missingDistributionTargets(
        groupId: UUID,
        rosterMembers: List<GroupMember>,
        blockedPeers: Set<UUID>,
        onlyTargets: Set<UUID>? = null,
    ): List<GroupMember> = vault.transaction {
        val current = metaInTransaction(groupId)
        val delivered = current?.distributedToDevices.orEmpty()
        rosterMembers.filter { member ->
            member.id != vault.account &&
                member.device != null &&
                member.id !in blockedPeers &&
                vault.get("blocked", member.id.toString()) == null &&
                (onlyTargets == null || member.id in onlyTargets) &&
                delivered[member.id] != member.device
        }
    }

    /** Marks a single requester peer as needing a fresh SKDM copy without rotating the key. */
    fun invalidateDistributedPeer(groupId: UUID, peerId: UUID) = vault.transaction {
        val current = metaInTransaction(groupId) ?: return@transaction
        if (peerId !in current.distributedToDevices) return@transaction
        saveMetaInTransaction(
            current.copy(distributedToDevices = current.distributedToDevices - peerId)
        )
    }

    /** Persists confirmed SKDM delivery for the exact `(userId -> deviceId)` pairs admitted. */
    fun recordDelivered(groupId: UUID, deliveredDevices: Map<UUID, UUID>) = vault.transaction {
        if (deliveredDevices.isEmpty()) return@transaction
        val current = metaInTransaction(groupId) ?: return@transaction
        if (current.needsRotation || !current.hasLocalKey) return@transaction
        saveMetaInTransaction(
            current.copy(distributedToDevices = current.distributedToDevices + deliveredDevices)
        )
    }

    /**
     * Encrypts 1 single Sender Key ciphertext (`cipher_type = 7`) for [groupId] and increments
     * `messages_sent` atomically inside a vault transaction.
     */
    fun encryptBroadcast(groupId: UUID, plaintext: ByteArray, nowMs: Long): ByteArray =
        vault.transaction {
            val current =
                requireNotNull(metaInTransaction(groupId)) {
                    "Local Sender Key has not been initialized for group $groupId"
                }
            require(!current.needsRotation && current.hasLocalKey) {
                "Sender Key rotation is mandatory before sending to group $groupId"
            }
            require(store.loadSenderKey(localAddress, groupId) != null) {
                "Missing local SenderKeyRecord for group $groupId"
            }
            val cipher = GroupCipher(store, localAddress).encrypt(groupId, plaintext)
            require(cipher.type == CiphertextMessage.SENDERKEY_TYPE) {
                "Expected SENDERKEY_TYPE (${CiphertextMessage.SENDERKEY_TYPE}), got ${cipher.type}"
            }
            val serialized = cipher.serialize()
            require(serialized.size in 32..MAX_BROADCAST_CIPHERTEXT_BYTES) {
                "Invalid Sender Key ciphertext size: ${serialized.size}"
            }
            saveMetaInTransaction(current.copy(messagesSent = current.messagesSent + 1))
            serialized
        }

    /**
     * Decrypts a single Sender Key broadcast ciphertext from [senderUserId] using the pinned
     * canonical sender address `SignalProtocolAddress(senderUserId.lowercase, 1)`.
     */
    fun decryptBroadcast(
        groupId: UUID,
        senderUserId: UUID,
        ciphertext: ByteArray,
    ): BroadcastDecryptResult = vault.transaction {
        if (ciphertext.size !in 32..MAX_BROADCAST_CIPHERTEXT_BYTES) {
            return@transaction BroadcastDecryptResult.Invalid("Invalid ciphertext size")
        }
        val senderAddr = senderAddress(senderUserId)
        if (store.loadSenderKey(senderAddr, groupId) == null) {
            return@transaction BroadcastDecryptResult.MissingSenderKey(senderUserId)
        }
        try {
            val clear = GroupCipher(store, senderAddr).decrypt(ciphertext)
            BroadcastDecryptResult.Decrypted(clear)
        } catch (_: NoSessionException) {
            BroadcastDecryptResult.MissingSenderKey(senderUserId)
        } catch (_: DuplicateMessageException) {
            BroadcastDecryptResult.Duplicate
        } catch (err: InvalidMessageException) {
            BroadcastDecryptResult.Invalid(err.message ?: "invalid_sender_key_message")
        } catch (err: LegacyMessageException) {
            BroadcastDecryptResult.Invalid(err.message ?: "legacy_sender_key_message")
        }
    }

    /**
     * Seals a pairwise Signal `CipherInput` envelope carrying our current `SKDM` (and optional
     * zlib-compressed [BootstrapRosterPacket] for new/reinstalled joiners) for one peer.
     */
    fun sealSkdmEnvelope(
        groupId: UUID,
        epoch: Int,
        recipientUserId: UUID,
        recipientDeviceId: UUID,
        skdmBytes: ByteArray,
        bootstrapPacketZlib: ByteArray? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): JSONObject = vault.transaction {
        val peerAddr = senderAddress(recipientUserId)
        require(store.containsSession(peerAddr)) {
            "Pairwise Signal session required before sealing SKDM for $recipientUserId"
        }
        val envelopeId = UUID.randomUUID()
        val inner =
            JSONObject()
                .put("version", 2)
                .put("kind", SKDM_PAYLOAD_KIND)
                .put("group_id", groupId.toString().lowercase(Locale.ROOT))
                .put("epoch", epoch)
                .put("sender_id", vault.account.toString().lowercase(Locale.ROOT))
                .put("sender_device_id", core.device.id.toString().lowercase(Locale.ROOT))
                .put("distribution_id", groupId.toString().lowercase(Locale.ROOT))
                .put("skdm", Base64.getEncoder().encodeToString(skdmBytes))
                .put("created_at", nowMs)
        if (bootstrapPacketZlib != null) {
            inner.put(
                "bootstrap_roster_zlib",
                Base64.getEncoder().encodeToString(bootstrapPacketZlib),
            )
        }
        val cipher = SessionCipher(store, localAddress, peerAddr).encrypt(GroupsStore.bytes(inner))
        val raw = cipher.serialize()
        require(cipher.type in setOf(2, 3) && raw.size in 32..MAX_BROADCAST_CIPHERTEXT_BYTES)
        JSONObject()
            .put("id", envelopeId.toString().lowercase(Locale.ROOT))
            .put("recipient_id", recipientUserId.toString().lowercase(Locale.ROOT))
            .put("recipient_device_id", recipientDeviceId.toString().lowercase(Locale.ROOT))
            .put("cipher_type", cipher.type)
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
        val skdm = SenderKeyDistributionMessage(skdmBytes)
        require(skdm.distributionId == groupId) {
            "SKDM distribution_id ${skdm.distributionId} does not match group $groupId"
        }
        val senderAddr = senderAddress(senderUserId)
        GroupSessionBuilder(store).process(senderAddr, skdm)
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
    ): OpenedSkdmPacket? = vault.transaction {
        val route = item.routed
        val env = route.envelope
        require(
            item.kind == "skdm" &&
                route.recipientDevice == core.device.id &&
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
            vault.put("group-receipt", envKey, byteArrayOf(1))
            return@transaction null
        }
        val peerAddr = senderAddress(env.sender)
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
            val verified = vault.get("identity-verification", env.sender.toString()) != null
            if (verified) throw PeerIdentityChanged(env.sender)
            store.deleteSession(peerAddr)
            vault.remove("identity", "${env.sender}/1")
            vault.remove("peer-device", env.sender.toString())
            vault.put("retired-peer-device", "${env.sender}/$savedDevice", byteArrayOf(1))
        }
        val cipher = SessionCipher(store, localAddress, peerAddr)
        val clear =
            try {
                if (env.type == 3) cipher.decrypt(PreKeySignalMessage(env.ciphertext))
                else cipher.decrypt(SignalMessage(env.ciphertext))
            } catch (_: UntrustedIdentityException) {
                throw PeerIdentityChanged(env.sender)
            }
        val payload = GroupsStore.json(clear)
        require(
            payload.strictInt("version") == 2 &&
                payload.getString("kind") == SKDM_PAYLOAD_KIND &&
                payload.uuid("group_id") == item.group &&
                payload.uuid("distribution_id") == item.group &&
                payload.uuid("sender_id") == env.sender &&
                payload.uuid("sender_device_id") == route.senderDevice
        )
        val skdmBytes = Base64.getDecoder().decode(payload.getString("skdm"))
        processSenderKeyDistributionInTransaction(
            groupId = item.group,
            senderUserId = env.sender,
            senderDeviceId = route.senderDevice,
            skdmBytes = skdmBytes,
        )
        val bootstrap =
            payload
                .optString("bootstrap_roster_zlib", "")
                .takeIf { it.isNotEmpty() }
                ?.let { b64 ->
                    val decoded =
                        BootstrapRosterPacket.decodeAndVerify(Base64.getDecoder().decode(b64))
                    require(UUID.fromString(decoded.groupId) == item.group)
                    decoded
                }
        vault.put(
            "peer-device",
            env.sender.toString(),
            route.senderDevice.toString().toByteArray(Charsets.UTF_8),
        )
        vault.put(KIND_SKDM_ENVELOPE, envKey, byteArrayOf(1))
        vault.put("group-receipt", envKey, byteArrayOf(1))
        OpenedSkdmPacket(
            groupId = item.group,
            epoch = payload.optInt("epoch", item.epoch),
            senderId = env.sender,
            senderDeviceId = route.senderDevice,
            distributionId = item.group,
            bootstrapPacket = bootstrap,
        )
    }

    /** Quarantines an undecryptable broadcast message while awaiting a peer's `SKDM`. */
    fun quarantineBroadcast(item: QuarantinedBroadcast) = vault.transaction {
        val prefix = "${item.groupId.toString().lowercase(Locale.ROOT)}/"
        val existingKeys = vault.ids(KIND_V2_QUARANTINE).filter { it.startsWith(prefix) }
        val key = "$prefix${item.seq.toString().padStart(19, '0')}"
        if (existingKeys.size >= MAX_QUARANTINED_PER_GROUP && key !in existingKeys) {
            val oldestKey = existingKeys.minOrNull()
            if (oldestKey != null) vault.remove(KIND_V2_QUARANTINE, oldestKey)
        }
        vault.put(KIND_V2_QUARANTINE, key, GroupsStore.bytes(item.json()))
    }

    fun quarantinedForSender(groupId: UUID, senderId: UUID): List<QuarantinedBroadcast> =
        vault.transaction {
            val prefix = "${groupId.toString().lowercase(Locale.ROOT)}/"
            vault
                .ids(KIND_V2_QUARANTINE)
                .filter { it.startsWith(prefix) }
                .mapNotNull { key ->
                    vault.get(KIND_V2_QUARANTINE, key)?.let {
                        runCatching { QuarantinedBroadcast.parse(GroupsStore.json(it)) }.getOrNull()
                    }
                }
                .filter { it.senderId == senderId }
                .sortedBy { it.seq }
        }

    fun quarantinedSenders(groupId: UUID): Set<UUID> = vault.transaction {
        val prefix = "${groupId.toString().lowercase(Locale.ROOT)}/"
        vault
            .ids(KIND_V2_QUARANTINE)
            .filter { it.startsWith(prefix) }
            .mapNotNull { key ->
                vault.get(KIND_V2_QUARANTINE, key)?.let {
                    runCatching { QuarantinedBroadcast.parse(GroupsStore.json(it)).senderId }
                        .getOrNull()
                }
            }
            .toSet()
    }

    fun removeQuarantined(groupId: UUID, seq: Long) = vault.transaction {
        val key = "${groupId.toString().lowercase(Locale.ROOT)}/${seq.toString().padStart(19, '0')}"
        vault.remove(KIND_V2_QUARANTINE, key)
    }

    fun broadcastCursor(groupId: UUID): Long = vault.transaction {
        broadcastCursorInTransaction(groupId)
    }

    fun broadcastCursorInTransaction(groupId: UUID): Long =
        vault
            .get(GroupsStore.GROUP_V2_CURSOR_KIND, groupId.toString())
            ?.toString(Charsets.UTF_8)
            ?.toLongOrNull() ?: 0L

    fun saveBroadcastCursor(groupId: UUID, seq: Long) = vault.transaction {
        saveBroadcastCursorInTransaction(groupId, seq)
    }

    fun saveBroadcastCursorInTransaction(groupId: UUID, seq: Long) {
        if (seq > broadcastCursorInTransaction(groupId)) {
            vault.put(
                GroupsStore.GROUP_V2_CURSOR_KIND,
                groupId.toString(),
                seq.toString().toByteArray(Charsets.UTF_8),
            )
        }
    }

    fun purgeGroupInTransaction(groupId: UUID) {
        store.deleteSenderKey(localAddress, groupId)
        purgeGroupMetadataInTransaction(vault, groupId)
    }

    companion object {
        const val SENDER_KEY_CIPHER_TYPE = CiphertextMessage.SENDERKEY_TYPE
        const val SKDM_PAYLOAD_KIND = "group-skdm"
        const val KIND_SK_META = "group-sk-meta"
        const val KIND_SK_PEER = "group-sk-peer"
        const val KIND_SKDM_ENVELOPE = "group-skdm-envelope"
        const val KIND_V2_QUARANTINE = "group-broadcast-quarantine"
        const val MAX_BROADCAST_CIPHERTEXT_BYTES = 65_536
        const val MAX_QUARANTINED_PER_GROUP = 128

        fun senderAddress(senderUserId: UUID): SignalProtocolAddress =
            SignalProtocolAddress(senderUserId.toString().lowercase(Locale.ROOT), 1)

        fun purgeGroupMetadataInTransaction(vault: VaultStore, groupId: UUID) {
            val gid = groupId.toString().lowercase(Locale.ROOT)
            vault.remove(GroupsStore.GROUP_V2_CURSOR_KIND, groupId.toString())
            vault.remove(KIND_SK_META, gid)
            val prefix = "$gid/"
            for (kind in listOf(KIND_SK_PEER, KIND_V2_QUARANTINE)) {
                vault.ids(kind).filter { it.startsWith(prefix) }.forEach { vault.remove(kind, it) }
            }
        }
    }
}
