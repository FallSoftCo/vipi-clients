package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.PeerLearningContextStore
import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.chat.parseCanonicalUuid
import co.fallsoft.vipi.crypto.ChatUsageCounter
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.immersion.ConversationRef
import java.time.Instant
import java.util.Base64
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SignalMessage

/*
 * GroupsCrypto — pairwise-encrypted group message fanout and incoming decryption.
 *
 * Ownership: Encrypts group text/reactions per approved member device using MessagingCore
 * pairwise sessions and decrypts incoming group fanout payloads into GroupsStore.
 * Threading/persistence: All crypto state updates and durable message writes share one atomic
 * MessageVault transaction; no network I/O occurs inside transactions.
 * Security/failure invariants: Only locally approved roster members at the bound epoch may send
 * or receive fanout; unpinned or changed peer identities fail closed with PeerIdentityChanged.
 */
internal data class GroupFanout(
    val group: UUID,
    val message: UUID,
    val epoch: Int,
    val body: String,
) {
    fun json() =
        JSONObject()
            .put("group", group)
            .put("message", message)
            .put("epoch", epoch)
            .put("body", body)

    companion object {
        fun parse(o: JSONObject) =
            GroupFanout(o.uuid("group"), o.uuid("message"), o.getInt("epoch"), o.getString("body"))
    }
}

internal data class GroupIncoming(
    val routed: RoutedMessage,
    val group: UUID,
    val epoch: Int,
    val message: UUID,
    val kind: String,
) {
    fun json(): JSONObject {
        val e = routed.envelope
        return JSONObject()
            .put("id", e.id)
            .put("sender_id", e.sender)
            .put("sender_device_id", routed.senderDevice)
            .put("recipient_device_id", routed.recipientDevice)
            .put("created_at", Instant.ofEpochMilli(e.createdAt))
            .put("cipher_type", e.type)
            .put("ciphertext", Base64.getEncoder().encodeToString(e.ciphertext))
            .put("group_id", group)
            .put("group_epoch", epoch)
            .put("group_message_id", message)
            .put("group_kind", kind)
    }

    companion object {
        private val fields = listOf("group_id", "group_epoch", "group_message_id", "group_kind")

        fun hasContext(o: JSONObject) = fields.any { o.has(it) && !o.isNull(it) }

        fun parse(o: JSONObject, account: UUID): GroupIncoming {
            require(fields.all { o.has(it) && !o.isNull(it) })
            val kind = o.getString("group_kind")
            val epoch = o.strictInt("group_epoch")
            require(kind in setOf("message", "control", "skdm") && epoch > 0)
            return GroupIncoming(
                RoutedMessage.received(o, account),
                o.uuid("group_id"),
                epoch,
                o.uuid("group_message_id"),
                kind,
            )
        }
    }
}

/**
 * All pairwise encryption + immutable fanout commit atomically. HTTP retries use saved bytes; no
 * new encryption after an uncertain result.
 */
internal class GroupsCrypto(
    private val vault: VaultStore,
    private val core: MessagingCore,
    private val storage: GroupsStore,
) {
    val messagingCore
        get() = core

    private val holdBudget = GroupsHoldBudget(vault)
    private val membership = GroupsMembership(vault)
    private val local = SignalProtocolAddress(vault.account.toString(), 1)

    fun prepare(message: GroupMessage, roster: GroupSnapshot, now: Long): GroupFanout {
        roster.validate()
        return vault.transaction {
            val key = "${message.group}/${message.id}"
            vault.get("group-fanout", key)?.let {
                return@transaction GroupFanout.parse(GroupsStore.json(it)).also { saved ->
                    require(
                        saved.group == message.group &&
                            saved.message == message.id &&
                            saved.epoch == message.epoch
                    )
                    val original =
                        requireNotNull(storage.messageInTransaction(message.group, message.id))
                    require(
                        original.sender == message.sender &&
                            original.membershipRevision == message.membershipRevision &&
                            original.text == message.text &&
                            original.features == message.features &&
                            original.createdAt == message.createdAt &&
                            original.silent == message.silent
                    ) {
                        "Group fanout retry changed its message"
                    }
                }
            }
            require(
                message.group == roster.id &&
                    message.epoch == roster.epoch &&
                    message.sender == vault.account &&
                    roster.role(vault.account) != null
            )
            require(
                message.text.isNotBlank() &&
                    message.text.toByteArray(Charsets.UTF_8).size <= 32768 &&
                    message.createdAt >= 0 &&
                    message.createdAt <= Math.addExact(now, 300_000) &&
                    now < Math.addExact(message.createdAt, MessageJournal.TTL)
            )
            require(
                vault.ids("group-control-outgoing").none { it.startsWith("${roster.id}/") } &&
                    vault.ids("group-mutation").none { it.contains(roster.id.toString()) } &&
                    vault.ids("group-join-plan").none { it.startsWith("${roster.id}/") }
            ) {
                "A group change is waiting to be confirmed. Retry it before sending."
            }
            require(vault.get("group-membership-conflict", roster.id.toString()) == null) {
                "Conflicting authenticated approvals need review. Messages are paused."
            }
            val approved =
                requireNotNull(membership.currentInTransaction(roster.id)) {
                    "Authenticated group membership is missing. Ask an existing admin to approve the people."
                }
            require(approved.matches(roster) && message.membershipRevision == approved.revision) {
                "The people in this group haven’t been confirmed securely. Ask an existing admin to approve the change before sending."
            }
            val recipients = roster.members.filter { it.id != vault.account }
            require(recipients.isNotEmpty()) { "Invite someone to join before sending." }
            if (message.features.reaction != null)
                require(recipients.all { it.chatFeaturesVersion >= 1 && it.device != null })
            val envelopes = JSONArray()
            recipients.forEach { member ->
                require(vault.get("blocked", member.id.toString()) == null) {
                    "Review the people in this group before sending."
                }
                val device =
                    requireNotNull(member.device) {
                        "Someone needs to reconnect their device before this message can be sent to everyone."
                    }
                if (
                    vault.get("peer-device", member.id.toString())?.toString(Charsets.UTF_8) !=
                        device.toString() ||
                        vault.get("peer-recovery-needed", member.id.toString()) != null
                )
                    throw PeerIdentityChanged(member.id)
                val id = UUID.randomUUID()
                val payload =
                    JSONObject()
                        .put("version", 2)
                        .put("kind", "group")
                        .put("id", id)
                        .put("sender", vault.account)
                        .put("recipient", member.id)
                        .put("sender_device_id", core.device.id)
                        .put("createdAt", message.createdAt)
                        .put("text", message.text)
                        .put("group_id", roster.id)
                        .put("group_epoch", roster.epoch)
                        .put("group_message_id", message.id)
                        .put("group_revision", approved.revision)
                writeOutgoingGroupFeatures(message.features, payload)
                if (!message.features.isNonTimelineEvent) {
                    PeerLearningContextStore.attachIfNeededInTransaction(
                        vault = vault,
                        payload = payload,
                        ref = ConversationRef.Group(roster.id),
                        peer = member.id,
                        peerDevice = device.toString(),
                        messageId = id,
                    )
                    if (
                        GroupsV2Policy.behaviorFor(roster.effectiveMemberCount)
                            .broadcastPaymentProfile
                    ) {
                        Wave6BChatHooks.onGroupPreparePayloadInTransaction(
                            vault = vault,
                            payload = payload,
                            groupId = roster.id,
                            peer = member.id,
                            peerDevice = device.toString(),
                            messageId = id,
                            features = message.features,
                            nowMs = now,
                        )
                    }
                }
                val cipher =
                    SessionCipher(core.store, local, SignalProtocolAddress(member.id.toString(), 1))
                        .encrypt(GroupsStore.bytes(payload))
                require(cipher.type in setOf(2, 3) && cipher.serialize().size <= 65536)
                envelopes.put(
                    JSONObject()
                        .put("id", id)
                        .put("recipient_id", member.id)
                        .put("recipient_device_id", device)
                        .put("cipher_type", cipher.type)
                        .put(
                            "ciphertext",
                            Base64.getEncoder().encodeToString(cipher.serialize()),
                        )
                )
            }
            val body = buildFanoutRequestBody(message, roster.epoch, envelopes)
            require(body.toByteArray(Charsets.UTF_8).size <= 1_400_000)
            val result = GroupFanout(roster.id, message.id, roster.epoch, body)
            storage.saveMessageInTransaction(message)
            vault.put("group-fanout", key, GroupsStore.bytes(result.json()))
            result
        }
    }

    fun pending(group: UUID, message: UUID) = vault.transaction {
        vault.get("group-fanout", "$group/$message")?.let {
            GroupFanout.parse(GroupsStore.json(it))
        }
    }

    fun accepted(response: JSONObject, fanout: GroupFanout) {
        require(
            response.getBoolean("admitted") &&
                response.uuid("id") == fanout.message &&
                response.uuid("group_id") == fanout.group &&
                response.getInt("epoch") == fanout.epoch
        )
        val deliveries = response.getJSONArray("deliveries").objects()
        require(
            deliveries.map { it.uuid("id") }.toSet() ==
                JSONObject(fanout.body)
                    .getJSONArray("envelopes")
                    .objects()
                    .map { it.uuid("id") }
                    .toSet()
        )
        require(
            deliveries.all {
                it.getString("state") in
                    setOf(
                        "accepted",
                        "delivered",
                        "expired",
                        "failed",
                        "unavailable",
                        "identity_changed",
                    )
            }
        )
        vault.transaction {
            val message = requireNotNull(storage.messageInTransaction(fanout.group, fanout.message))
            val state =
                when {
                    deliveries.all { it.getString("state") in setOf("accepted", "delivered") } ->
                        GroupDelivery.ACCEPTED
                    deliveries.any { it.getString("state") == "identity_changed" } ->
                        GroupDelivery.IDENTITY_CHANGED
                    deliveries.any { it.getString("state") == "unavailable" } ->
                        GroupDelivery.MEMBERSHIP_CHANGED
                    deliveries.any { it.getString("state") == "expired" } -> GroupDelivery.EXPIRED
                    else -> GroupDelivery.FAILED
                }
            if (!message.features.isNonTimelineEvent && state == GroupDelivery.ACCEPTED)
                ChatUsageCounter.groupAccepted(vault, message.id.toString(), message.createdAt)
            storage.saveMessageInTransaction(message.copy(delivery = state))
            deliveries.forEach { delivery ->
                PeerLearningContextStore.recordOutgoingStatusInTransaction(
                    vault = vault,
                    messageId = delivery.uuid("id"),
                    status = delivery.getString("state"),
                    acceptOnAccepted = true,
                )
                Wave6BChatHooks.onGroupDeliveryStatusInTransaction(
                    vault = vault,
                    deliveryId = delivery.uuid("id"),
                    status = delivery.getString("state"),
                )
            }
            if (deliveries.all { it.getString("state") in setOf("accepted", "delivered") })
                vault.remove("group-fanout", "${fanout.group}/${fanout.message}")
        }
    }

    fun receive(item: GroupIncoming, now: Long): GroupMessage? = vault.transaction {
        val route = item.routed
        val envelope = route.envelope
        require(
            item.kind == "message" &&
                route.recipientDevice == core.device.id &&
                envelope.recipient == vault.account &&
                item.epoch > 0 &&
                envelope.sender != vault.account &&
                envelope.type in setOf(2, 3) &&
                envelope.ciphertext.size in 32..65536
        )
        val fingerprint =
            envelope.fingerprint() +
                "${item.group}/${item.epoch}/${item.message}/${route.senderDevice}/${route.recipientDevice}"
                    .toByteArray(Charsets.UTF_8)
        vault.get("group-envelope", envelope.id.toString())?.let { saved ->
            require(saved.contentEquals(fingerprint)) { "Group envelope context changed" }
            val message =
                requireNotNull(storage.messageInTransaction(item.group, item.message)).also {
                    require(it.sender == envelope.sender)
                }
            vault.put("group-receipt", envelope.id.toString(), byteArrayOf(1))
            return@transaction message
        }
        val held = vault.get("group-held-envelope", envelope.id.toString())?.let(GroupsStore::json)
        held?.let {
            require(
                Base64.getDecoder().decode(it.getString("fingerprint")).contentEquals(fingerprint)
            ) {
                "Held envelope changed"
            }
        }
        val firstSeen = held?.strictLong("firstSeenAt") ?: now
        require(
            envelope.createdAt >= 0 &&
                envelope.createdAt <= Math.addExact(firstSeen, 300_000) &&
                firstSeen < Math.addExact(envelope.createdAt, MessageJournal.TTL)
        )
        require(
            vault.get("blocked", envelope.sender.toString()) == null &&
                vault.get("retired-peer-device", "${envelope.sender}/${route.senderDevice}") == null
        )
        val pinned = vault.get("identity", "${envelope.sender}/1")
        if (
            pinned == null ||
                vault.get("peer-device", envelope.sender.toString())?.toString(Charsets.UTF_8) !=
                    route.senderDevice.toString() ||
                vault.get("peer-recovery-needed", envelope.sender.toString()) != null
        ) {
            if (held == null) {
                val bytes =
                    GroupsStore.bytes(
                        JSONObject()
                            .put("item", item.json())
                            .put("firstSeenAt", now)
                            .put("fingerprint", Base64.getEncoder().encodeToString(fingerprint))
                    )
                holdBudget.reserveInTransaction(
                    "message",
                    envelope.id.toString(),
                    item.group,
                    bytes.size,
                )
                vault.put("group-held-envelope", envelope.id.toString(), bytes)
            }
            return@transaction null
        }
        val cipher =
            SessionCipher(core.store, local, SignalProtocolAddress(envelope.sender.toString(), 1))
        val clear =
            try {
                if (envelope.type == 3) cipher.decrypt(PreKeySignalMessage(envelope.ciphertext))
                else cipher.decrypt(SignalMessage(envelope.ciphertext))
            } catch (_: org.signal.libsignal.protocol.UntrustedIdentityException) {
                throw PeerIdentityChanged(envelope.sender)
            }
        require(vault.get("identity", "${envelope.sender}/1")?.contentEquals(pinned) == true)
        val payload = GroupsStore.json(clear)
        require(
            payload.strictInt("version") == 2 &&
                payload.getString("kind") == "group" &&
                payload.uuid("id") == envelope.id &&
                payload.uuid("sender") == envelope.sender &&
                payload.uuid("recipient") == vault.account &&
                payload.uuid("sender_device_id") == route.senderDevice
        )
        require(
            payload.uuid("group_id") == item.group &&
                payload.strictInt("group_epoch") == item.epoch &&
                payload.uuid("group_message_id") == item.message &&
                payload.strictLong("createdAt") == envelope.createdAt
        )
        val text = payload.getString("text")
        require(text.isNotBlank() && text.toByteArray(Charsets.UTF_8).size <= 32768)
        val revision = payload.strictInt("group_revision")
        require(revision > 0)
        val approved = membership.currentInTransaction(item.group)
        val authorized =
            vault.get("group-membership-conflict", item.group.toString()) == null &&
                approved != null &&
                approved.revision == revision &&
                approved.contains(envelope.sender) &&
                approved.contains(vault.account)
        val features = parseIncomingGroupFeatures(payload, text, envelope.sender, route.silent)
        var message =
            GroupMessage(
                item.message,
                item.group,
                item.epoch,
                revision,
                envelope.sender,
                text,
                envelope.createdAt,
                if (authorized) GroupDelivery.RECEIVED else GroupDelivery.WITHHELD,
                if (authorized) null
                else if (approved == null || revision > approved.revision) "approval"
                else "changed",
                features,
                route.senderDevice.takeIf { features.reaction != null },
            )
        if (
            storage.messageInTransaction(message.group, message.id)?.delivery ==
                GroupDelivery.RECEIVED
        )
            message = message.copy(delivery = GroupDelivery.RECEIVED, withheldReason = null)
        holdBudget.releaseInTransaction("message", envelope.id.toString())
        message =
            saveIncomingGroupMessageWithEtiquetteInTransaction(
                message,
                item.group,
                envelope.sender,
                route.senderDevice,
                pinned,
                now,
                route.silent,
            )
        if (message.delivery == GroupDelivery.RECEIVED) {
            payload.opt("learning_context")?.let { rawContext ->
                PeerLearningContextStore.receivePeerInTransaction(
                    vault = vault,
                    ref = ConversationRef.Group(item.group),
                    peer = envelope.sender,
                    raw = rawContext,
                )
            }
            Wave6BChatHooks.onGroupReceiveInTransaction(
                vault = vault,
                groupId = item.group,
                sender = envelope.sender,
                payload = payload,
                features = features,
                nowMs = now,
            )
        }
        vault.put(
            "peer-device",
            envelope.sender.toString(),
            route.senderDevice.toString().toByteArray(Charsets.UTF_8),
        )
        vault.put("group-envelope", envelope.id.toString(), fingerprint)
        vault.put("group-receipt", envelope.id.toString(), byteArrayOf(1))
        vault.remove("group-held-envelope", envelope.id.toString())
        message
    }

    private fun saveIncomingGroupMessageWithEtiquetteInTransaction(
        message: GroupMessage,
        groupId: UUID,
        sender: UUID,
        senderDevice: UUID,
        pinned: ByteArray,
        nowMs: Long,
        transportSilent: Boolean,
    ): GroupMessage {
        val quarantineKey = "${message.group}/${message.id}"
        if (message.delivery == GroupDelivery.WITHHELD) {
            val proof =
                GroupsStore.bytes(
                    JSONObject()
                        .put("identity", Base64.getEncoder().encodeToString(pinned))
                        .put("device", senderDevice)
                )
            holdBudget.reserveInTransaction(
                "quarantine",
                quarantineKey,
                message.group,
                GroupsStore.bytes(message.json()).size + proof.size,
            )
            vault.put("group-quarantine-proof", quarantineKey, proof)
        } else {
            holdBudget.releaseInTransaction("quarantine", quarantineKey)
            vault.remove("group-quarantine-proof", quarantineKey)
        }
        val effective =
            if (
                message.delivery != GroupDelivery.RECEIVED ||
                    message.features.isNonTimelineEvent ||
                    storage.messageInTransaction(message.group, message.id) != null
            ) {
                message
            } else {
                val holdOutcome =
                    EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                        vault = vault,
                        groupId = groupId,
                        sender = sender,
                        messageId = message.id,
                        createdAtMs = message.createdAt,
                        nowMs = nowMs,
                        etiquette = message.features.etiquette,
                        transportSilent = transportSilent,
                        isNonTimelineControl = false,
                    )
                val resolvedSilent =
                    if (message.features.etiquette != null) {
                        holdOutcome.isSilent ||
                            message.features.etiquette.mode == EtiquetteMode.SILENT
                    } else {
                        holdOutcome.isSilent || transportSilent
                    }
                message.copy(silent = resolvedSilent)
            }
        storage.saveMessageInTransaction(effective)
        return effective
    }

    fun heldEnvelopes() = vault.transaction {
        vault.ids("group-held-envelope").map {
            GroupIncoming.parse(
                GroupsStore.json(requireNotNull(vault.get("group-held-envelope", it)))
                    .getJSONObject("item"),
                vault.account,
            )
        }
    }

    fun releaseAuthorized(group: UUID): List<GroupMessage> = vault.transaction {
        if (vault.get("group-membership-conflict", group.toString()) != null)
            return@transaction emptyList()
        val approved = membership.currentInTransaction(group) ?: return@transaction emptyList()
        storage
            .quarantinedMessagesInTransaction(group)
            .filter { message ->
                if (
                    message.delivery != GroupDelivery.WITHHELD ||
                        message.membershipRevision != approved.revision ||
                        !approved.contains(message.sender) ||
                        !approved.contains(vault.account)
                )
                    false
                else
                    vault.get("group-quarantine-proof", "${message.group}/${message.id}")?.let {
                        bytes ->
                        val proof = GroupsStore.json(bytes)
                        val device = proof.uuid("device")
                        vault
                            .get("identity", "${message.sender}/1")
                            ?.contentEquals(
                                Base64.getDecoder().decode(proof.getString("identity"))
                            ) == true &&
                            vault
                                .get("peer-device", message.sender.toString())
                                ?.toString(Charsets.UTF_8) == device.toString() &&
                            vault.get("blocked", message.sender.toString()) == null &&
                            vault.get("peer-recovery-needed", message.sender.toString()) == null &&
                            vault.get("retired-peer-device", "${message.sender}/$device") == null
                    } == true
            }
            .map { message ->
                message.copy(delivery = GroupDelivery.RECEIVED, withheldReason = null).also {
                    storage.saveMessageInTransaction(it)
                    Wave6BChatHooks.onGroupReleaseAuthorizedInTransaction(vault, it)
                    holdBudget.releaseInTransaction("quarantine", "${it.group}/${it.id}")
                    vault.remove("group-quarantine-proof", "${it.group}/${it.id}")
                }
            }
            .let(GroupMessage::sorted)
    }

    fun receipts() = vault.transaction { vault.ids("group-receipt").map(UUID::fromString) }

    fun receiptAccepted(id: UUID) = vault.transaction {
        vault.remove("group-receipt", id.toString())
    }

    companion object {
        internal fun writeOutgoingGroupFeatures(features: ChatFeatures, payload: JSONObject) {
            // Call-Me pings are strictly 1:1 DM signals; never emit call_me in group payloads.
            features.copy(callMe = null).writeWire(payload)
        }

        internal fun parseIncomingGroupFeatures(
            payload: JSONObject,
            text: String,
            sender: UUID,
            transportSilent: Boolean = payload.optBoolean("silent", false),
        ): ChatFeatures {
            val raw = ChatFeatures.parse(payload, text, transportSilent)
            return raw.copy(
                callMe = null,
                paymentRequest =
                    raw.paymentRequest?.takeIf { parseCanonicalUuid(it.creditorId) == sender },
            )
        }

        internal fun buildFanoutRequestBody(
            message: GroupMessage,
            epoch: Int,
            envelopes: JSONArray,
        ): String =
            JSONObject()
                .put("id", message.id)
                .put("epoch", epoch)
                .put("created_at", Instant.ofEpochMilli(message.createdAt))
                .put("envelopes", envelopes)
                .also {
                    if (message.features.reaction != null)
                        it.put("required_chat_features_version", 1)
                    val etiquetteMode = message.features.etiquette?.mode
                    if (
                        message.silent ||
                            message.features.isNonTimelineEvent ||
                            etiquetteMode == EtiquetteMode.SILENT
                    )
                        it.put("silent", true)
                }
                .toString()
    }
}
