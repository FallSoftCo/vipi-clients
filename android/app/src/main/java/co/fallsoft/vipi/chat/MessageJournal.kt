package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.ChatUsageCounter
import co.fallsoft.vipi.crypto.GroupsVaultKinds
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MessageAttachments
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.sounds.CustomSoundSlot
import co.fallsoft.vipi.transport.ServerClock
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

/*
 * MessageJournal — durable direct-message outbox, inbox, draft, and receipt ledger.
 *
 * Ownership: Tracks outgoing drafts, encrypted envelopes, delivered incoming records, thread
 * unread counters, and pending server/sealed receipts inside MessageVault.
 * Threading/persistence: Every state transition executes inside an atomic MessageVault transaction.
 * Security/failure invariants: Durable inbox commit and receipt enqueue happen atomically before
 * any remote acknowledgement; duplicate envelope IDs are rejected or idempotently deduplicated.
 */
internal data class ChatEnvelope(
    val id: UUID,
    val sender: UUID,
    val recipient: UUID,
    val createdAt: Long,
    val type: Int,
    val ciphertext: ByteArray,
) {
    fun json() =
        JSONObject()
            .put("id", id.toString())
            .put("sender", sender.toString())
            .put("recipient", recipient.toString())
            .put("createdAt", createdAt)
            .put("type", type)
            .put("ciphertext", Base64.getEncoder().encodeToString(ciphertext))

    fun fingerprint(): ByteArray =
        MessageDigest.getInstance("SHA-256")
            .digest(
                "$id\u0000$sender\u0000$recipient\u0000$createdAt\u0000$type\u0000".toByteArray() +
                    ciphertext
            )

    companion object {
        fun parse(value: JSONObject) =
            ChatEnvelope(
                UUID.fromString(value.getString("id")),
                UUID.fromString(value.getString("sender")),
                UUID.fromString(value.getString("recipient")),
                value.getLong("createdAt"),
                value.getInt("type"),
                Base64.getDecoder().decode(value.getString("ciphertext")),
            )
    }
}

internal data class StoredChat(
    val envelope: ChatEnvelope,
    val text: String,
    val state: String,
    val seen: Boolean = false,
    val attachments: List<AttachmentManifest> = emptyList(),
    val features: ChatFeatures = ChatFeatures.EMPTY,
    val silent: Boolean = false,
    val serverAcceptedAtMs: Long? = null,
) {
    fun encode() =
        JSONObject()
            .put("envelope", envelope.json())
            .put("text", text)
            .put("state", state)
            .put("seen", seen)
            .also {
                features.write(it)
                if (silent) it.put("silent", true)
                if (attachments.isNotEmpty())
                    it.put("attachments", MessageAttachments.json(attachments))
                serverAcceptedAtMs
                    ?.takeIf { ts -> ts > 0L }
                    ?.let { ts ->
                        it.put("server_accepted_at_ms", ts)
                    }
            }
            .toString()
            .toByteArray(Charsets.UTF_8)

    companion object {
        fun parse(bytes: ByteArray): StoredChat {
            val value = JSONObject(bytes.toString(Charsets.UTF_8))
            val accepted = ServerClock.parsePositiveOptionalLong(value, "server_accepted_at_ms")
            return StoredChat(
                ChatEnvelope.parse(value.getJSONObject("envelope")),
                value.getString("text"),
                value.getString("state"),
                value.optBoolean("seen"),
                MessageAttachments.parse(value),
                ChatFeatures.parse(value, value.getString("text")),
                value.optBoolean("silent", false),
                serverAcceptedAtMs = accepted,
            )
        }
    }
}

internal data class DraftChat(
    val id: UUID,
    val recipient: UUID,
    val text: String,
    val createdAt: Long,
    val state: String = "queued",
    val attachments: List<AttachmentManifest> = emptyList(),
    val features: ChatFeatures = ChatFeatures.EMPTY,
    val silent: Boolean = false,
) {
    fun encode() =
        JSONObject()
            .put("id", id.toString())
            .put("recipient", recipient.toString())
            .put("text", text)
            .put("createdAt", createdAt)
            .put("state", state)
            .also {
                features.write(it)
                if (silent) it.put("silent", true)
                if (attachments.isNotEmpty())
                    it.put("attachments", MessageAttachments.json(attachments))
            }
            .toString()
            .toByteArray(Charsets.UTF_8)

    companion object {
        fun parse(data: ByteArray): DraftChat {
            val v = JSONObject(data.toString(Charsets.UTF_8))
            return DraftChat(
                UUID.fromString(v.getString("id")),
                UUID.fromString(v.getString("recipient")),
                v.getString("text"),
                v.getLong("createdAt"),
                v.getString("state"),
                MessageAttachments.parse(v),
                ChatFeatures.parse(v, v.getString("text")),
                v.optBoolean("silent", false),
            )
        }
    }
}

/**
 * Transport-independent journal: retry returns the exact saved ciphertext; a receipt is permissible
 * only after receive() has returned from its commit.
 */
internal class MessageJournal(private val vault: VaultStore) {
    fun saveDraft(
        id: UUID,
        recipient: UUID,
        text: String,
        createdAt: Long,
        now: Long,
        consumeCompose: Boolean = false,
        attachments: List<AttachmentManifest> = emptyList(),
        consumeVoiceDraft: Boolean = false,
        features: ChatFeatures = ChatFeatures.EMPTY,
        silent: Boolean = false,
    ) = vault.transaction {
        saveDraftInTransaction(
            id,
            recipient,
            text,
            createdAt,
            now,
            consumeCompose,
            attachments,
            consumeVoiceDraft,
            features,
            silent,
        )
    }

    fun saveDraftInTransaction(
        id: UUID,
        recipient: UUID,
        text: String,
        createdAt: Long,
        now: Long,
        consumeCompose: Boolean = false,
        attachments: List<AttachmentManifest> = emptyList(),
        consumeVoiceDraft: Boolean = false,
        features: ChatFeatures = ChatFeatures.EMPTY,
        silent: Boolean = false,
    ) {
        MessageAttachments.validate(attachments)
        require(
            now >= 0 &&
                createdAt >= 0 &&
                createdAt <= Math.addExact(now, 300_000) &&
                now < Math.addExact(createdAt, TTL)
        )
        require(text.isNotBlank() && !co.fallsoft.vipi.crypto.Utf8ByteBounds.exceeds(text, 32768))
        vault.get("outgoing", id.toString())?.let {
            val saved = StoredChat.parse(it)
            require(
                saved.text == text &&
                    saved.features == features &&
                    saved.attachments == attachments &&
                    saved.envelope.recipient == recipient &&
                    saved.envelope.createdAt == createdAt &&
                    saved.silent == silent
            ) {
                "Message ID conflict"
            }
            return
        }
        val draft =
            DraftChat(
                id,
                recipient,
                text,
                createdAt,
                attachments = attachments,
                features = features,
                silent = silent,
            )
        val existing = vault.get("draft", id.toString())
        if (existing != null) {
            require(DraftChat.parse(existing) == draft) { "Message ID conflict" }
            if (!consumeCompose && !consumeVoiceDraft) return
        }
        if (consumeVoiceDraft && existing == null) {
            val expected = attachments.single()
            require(expected.kind == AttachmentKind.VOICE)
            val bytes = requireNotNull(vault.get(VoiceDrafts.RECORD, recipient.toString()))
            check(AttachmentManifest.parse(JSONObject(bytes.toString(Charsets.UTF_8))) == expected)
            vault.remove(VoiceDrafts.RECORD, recipient.toString())
        }
        vault.put("draft", id.toString(), draft.encode())
        if (consumeCompose && (features.reply != null || features.preview != null)) {
            MessageActionDraft.removeIfMatchingInTransaction(
                vault,
                ConversationRef.Direct(recipient),
                features,
            )
        }
        Wave6BChatHooks.onDirectSaveDraftInTransaction(vault, recipient, features, now)
        if (!features.isNonTimelineEvent) {
            MessageRequests.markAcceptedInTransaction(vault, recipient)
            ConversationHistory.record(vault, "draft", id, recipient, createdAt)
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = recipient,
                messageId = id,
                timestampMs = createdAt,
                outgoing = true,
                senderId = vault.account,
                text = text,
                preview = features.preview,
                attachments = attachments,
            )
        }
        if (
            consumeCompose &&
                vault
                    .get("compose", recipient.toString())
                    ?.contentEquals(text.toByteArray(Charsets.UTF_8)) == true
        )
            vault.remove("compose", recipient.toString())
    }

    fun draft(id: UUID): DraftChat? = vault.transaction {
        vault.get("draft", id.toString())?.let(DraftChat::parse)
    }

    fun pendingDrafts(now: Long): List<DraftChat> = vault.transaction {
        require(now >= 0)
        vault.ids("draft").mapNotNull { id ->
            val saved = DraftChat.parse(requireNotNull(vault.get("draft", id)))
            if (now >= Math.addExact(saved.createdAt, TTL)) {
                vault.put("draft", id, saved.copy(state = "expired").encode())
                null
            } else if (saved.state == "queued") saved else null
        }
    }

    fun queue(
        id: UUID,
        recipient: UUID,
        text: String,
        createdAt: Long,
        now: Long,
        attachments: List<AttachmentManifest> = emptyList(),
        features: ChatFeatures = ChatFeatures.EMPTY,
        senderDevice: UUID? = null,
        silent: Boolean = false,
        isGuestAccount: Boolean = false,
        encrypt: (ByteArray) -> Pair<Int, ByteArray>,
    ): ChatEnvelope {
        // Retry of an already-saved outgoing envelope MUST NOT re-enter saveDraft().
        val existingOutgoing = vault.transaction {
            require(now >= 0)
            vault.get("outgoing", id.toString())?.let { saved ->
                val existing = StoredChat.parse(saved)
                require(
                    existing.text == text &&
                        existing.features == features &&
                        existing.attachments == attachments &&
                        existing.envelope.recipient == recipient &&
                        existing.envelope.createdAt == createdAt &&
                        existing.silent == silent
                ) {
                    "Message ID conflict"
                }
                check(
                    existing.state in setOf("queued", "accepted") &&
                        now < Math.addExact(createdAt, TTL)
                ) {
                    "Message is terminal"
                }
                existing.envelope
            }
        }
        if (existingOutgoing != null) return existingOutgoing
        // Save the user's text before attempting session establishment/encryption.
        saveDraft(
            id,
            recipient,
            text,
            createdAt,
            now,
            attachments = attachments,
            features = features,
            silent = silent,
        )
        return vault.transaction {
            require(now >= 0)
            vault.get("outgoing", id.toString())?.let { saved ->
                val existing = StoredChat.parse(saved)
                require(
                    existing.text == text &&
                        existing.features == features &&
                        existing.attachments == attachments &&
                        existing.envelope.recipient == recipient &&
                        existing.envelope.createdAt == createdAt &&
                        existing.silent == silent
                ) {
                    "Message ID conflict"
                }
                check(
                    existing.state in setOf("queued", "accepted") &&
                        now < Math.addExact(createdAt, TTL)
                ) {
                    "Message is terminal"
                }
                return@transaction existing.envelope
            }
            require(text.isNotBlank() && text.toByteArray(Charsets.UTF_8).size <= 32768)
            require(
                createdAt >= 0 &&
                    createdAt <= Math.addExact(now, 300_000) &&
                    now < Math.addExact(createdAt, TTL)
            )
            val peerDevice =
                vault.get("peer-device", recipient.toString())?.toString(Charsets.UTF_8)
            val payload =
                JSONObject()
                    .put("version", 1)
                    .put("id", id.toString())
                    .put("sender", vault.account.toString())
                    .put("recipient", recipient.toString())
                    .put("createdAt", createdAt)
                    .put("text", text)
                    .also {
                        if (attachments.isNotEmpty())
                            it.put("attachments", MessageAttachments.json(attachments))
                        if (senderDevice != null)
                            it.put("sender_device_id", senderDevice.toString())
                        // Write message features before optional piggybacks (58 KB cap).
                        features.writeWire(it)
                        attachDirectPiggybacksInTransaction(
                            vault = vault,
                            payload = it,
                            recipient = recipient,
                            peerDevice = peerDevice,
                            messageId = id,
                            features = features,
                            now = now,
                            isGuestAccount = isGuestAccount,
                        )
                    }
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            val (type, ciphertext) = encrypt(payload)
            require(type in setOf(2, 3, 4) && ciphertext.size in 32..65536)
            val envelope = ChatEnvelope(id, vault.account, recipient, createdAt, type, ciphertext)
            vault.put(
                "outgoing",
                id.toString(),
                StoredChat(
                        envelope,
                        text,
                        "queued",
                        attachments = attachments,
                        features = features,
                        silent = silent,
                    )
                    .encode(),
            )
            vault.put("pending", id.toString(), byteArrayOf(1))
            vault.remove("draft", id.toString())
            if (!features.isNonTimelineEvent) {
                ConversationHistory.record(vault, "outgoing", id, recipient, createdAt)
                ChatMediaDrawerStore.indexDirectMessageInTransaction(
                    vault = vault,
                    peer = recipient,
                    messageId = id,
                    timestampMs = createdAt,
                    outgoing = true,
                    senderId = vault.account,
                    text = text,
                    preview = features.preview,
                    attachments = attachments,
                )
            }
            envelope
        }
    }

    fun receive(
        envelope: ChatEnvelope,
        now: Long,
        decrypt: (Int, ByteArray) -> ByteArray,
    ): StoredChat =
        receive(envelope, now, serverAcceptedAtMs = null, validateRoute = {}, decrypt = decrypt)

    fun receive(
        envelope: ChatEnvelope,
        now: Long,
        serverAcceptedAtMs: Long? = null,
        transportSilent: Boolean = false,
        validateRoute: () -> Unit,
        decrypt: (Int, ByteArray) -> ByteArray,
    ): StoredChat = vault.transaction {
        receiveInTransaction(
            envelope,
            now,
            validateRoute,
            serverAcceptedAtMs,
            transportSilent = transportSilent,
            decrypt = decrypt,
        )
    }

    fun receiveInTransaction(
        envelope: ChatEnvelope,
        now: Long,
        validateRoute: () -> Unit = {},
        serverAcceptedAtMs: Long? = null,
        transportSilent: Boolean = false,
        decrypt: (Int, ByteArray) -> ByteArray,
    ): StoredChat {
        require(now >= 0)
        require(
            envelope.recipient == vault.account &&
                envelope.type in setOf(2, 3, 4) &&
                envelope.ciphertext.size in 32..65536
        )
        validateRoute()
        vault.get("incoming", envelope.id.toString())?.let {
            val saved = StoredChat.parse(it)
            require(saved.envelope.fingerprint().contentEquals(envelope.fingerprint())) {
                "Message ID conflict"
            }
            vault.put("receipt", envelope.id.toString(), byteArrayOf(1))
            return saved
        }
        require(
            envelope.createdAt >= 0 &&
                envelope.createdAt <= Math.addExact(now, 300_000) &&
                now < Math.addExact(envelope.createdAt, TTL)
        )
        val clear = decrypt(envelope.type, envelope.ciphertext)
        require(clear.size <= 65536)
        val payload = JSONObject(clear.toString(Charsets.UTF_8))
        require(
            payload.getInt("version") == 1 &&
                payload.getString("id") == envelope.id.toString() &&
                payload.getString("sender") == envelope.sender.toString() &&
                payload.getString("recipient") == vault.account.toString() &&
                payload.getLong("createdAt") == envelope.createdAt
        ) {
            "Authenticated message metadata mismatch"
        }
        val text = payload.getString("text")
        require(text.isNotBlank() && text.toByteArray(Charsets.UTF_8).size <= 32768)
        val rawFeatures =
            ChatFeatures.parse(payload, text, transportSilent || payload.optBoolean("silent"))
        val sanitizedFeatures = sanitizeIncomingFeaturesInTransaction(envelope, rawFeatures)
        val validAcceptedAtMs = serverAcceptedAtMs?.takeIf { it > 0L }
        val holdOutcome =
            EtiquetteHoldStore.evaluateIncomingDirectInTransaction(
                vault = vault,
                sender = envelope.sender,
                messageId = envelope.id,
                createdAtMs = envelope.createdAt,
                nowMs = now,
                etiquette = sanitizedFeatures.etiquette,
                transportSilent = transportSilent,
                isNonTimelineControl = sanitizedFeatures.isNonTimelineEvent,
            )
        val storedSilent =
            holdOutcome.isSilent || sanitizedFeatures.etiquette?.mode == EtiquetteMode.SILENT
        return StoredChat(
                envelope,
                text,
                "delivered",
                attachments = MessageAttachments.parse(payload),
                features = sanitizedFeatures,
                silent = storedSilent,
                serverAcceptedAtMs = validAcceptedAtMs,
            )
            .also {
                applyDirectReceiveSideEffectsInTransaction(
                    envelope = envelope,
                    payload = payload,
                    saved = it,
                    text = text,
                    now = now,
                    validAcceptedAtMs = validAcceptedAtMs,
                    holdOutcome = holdOutcome,
                )
            }
    }

    private fun applyDirectReceiveSideEffectsInTransaction(
        envelope: ChatEnvelope,
        payload: JSONObject,
        saved: StoredChat,
        text: String,
        now: Long,
        validAcceptedAtMs: Long?,
        holdOutcome: IncomingEtiquetteHoldOutcome,
    ) {
        payload.optJSONObject("profile_avatar")?.let(ProfileAvatar::parse)?.let { update ->
            if (update.revision > (vault.avatar(envelope.sender)?.revision ?: 0))
                vault.storeAvatar(envelope.sender, update)
        }
        payload.opt("learning_context")?.let { rawContext ->
            PeerLearningContextStore.receivePeerInTransaction(
                vault = vault,
                ref = ConversationRef.Direct(envelope.sender),
                peer = envelope.sender,
                raw = rawContext,
            )
        }
        payload.opt(PeerTimezoneHint.FIELD_NAME)?.let { rawTz ->
            PeerTimezoneStore.receivePeerInTransaction(
                vault = vault,
                peer = envelope.sender,
                raw = rawTz,
                now = now,
            )
        }
        payload.opt(PeerRoutineHint.FIELD_NAME)?.let { rawRoutine ->
            LocalRoutineStore.receivePeerInTransaction(
                vault = vault,
                peer = envelope.sender,
                raw = rawRoutine,
                nowMs = now,
            )
        }
        payload.opt(CustomSoundStore.WIRE_FIELD_NAME)?.let { rawSound ->
            val trustCtx = LocalRoutineStore.trustContextInTransaction(vault, envelope.sender)
            CustomSoundStore.receiveDirectInTransaction(
                vault = vault,
                sender = envelope.sender,
                rawField = rawSound,
                isTrusted = trustCtx.isTrusted,
                isBlocked = trustCtx.isBlocked,
                hasRecovery = trustCtx.hasUnreviewedIdentityChange,
                nowMs = now,
                isGuest = trustCtx.isGuest,
            )
        }
        payload.opt(GentleRecastStore.WIRE_FIELD_NAME)?.let { rawRecast ->
            val trustCtx = LocalRoutineStore.trustContextInTransaction(vault, envelope.sender)
            GentleRecastStore.receiveDirectInTransaction(
                vault = vault,
                sender = envelope.sender,
                rawField = rawRecast,
                isTrusted = trustCtx.isTrusted,
                isBlocked = trustCtx.isBlocked,
                hasUnreviewedIdentityChange = trustCtx.hasUnreviewedIdentityChange,
                nowMs = now,
            )
        }
        Wave6BChatHooks.onDirectReceiveInTransaction(
            vault,
            envelope.sender,
            payload,
            saved.features,
            now,
        )
        vault.put("incoming", envelope.id.toString(), saved.encode())
        val ref = ConversationRef.Direct(envelope.sender)
        val reactions = ConversationReactions(vault)
        val change = saved.features.reaction
        if (!saved.features.isNonTimelineEvent) {
            ConversationStreaks.direct(vault, envelope.sender, false, envelope.createdAt)
            ConversationHistory.record(
                vault,
                "incoming",
                envelope.id,
                envelope.sender,
                envelope.createdAt,
                unread = !holdOutcome.isHeld,
                serverAcceptedAtMs = validAcceptedAtMs,
                silent = holdOutcome.isSilent || holdOutcome.isHeld,
            )
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = envelope.sender,
                messageId = envelope.id,
                timestampMs = envelope.createdAt,
                outgoing = false,
                senderId = envelope.sender,
                text = text,
                preview = saved.features.preview,
                attachments = saved.attachments,
            )
            reactions.resolve(ref, envelope.id, envelope.sender)
        } else if (change != null) {
            require(saved.attachments.isEmpty())
            val device =
                requireNotNull(vault.get("incoming-route", envelope.id.toString()))
                    .toString(Charsets.UTF_8)
            reactions.record(ref, change, envelope.sender, UUID.fromString(device), envelope.id)
        }
        vault.put("receipt", envelope.id.toString(), byteArrayOf(1))
    }

    private fun sanitizeIncomingFeaturesInTransaction(
        envelope: ChatEnvelope,
        rawFeatures: ChatFeatures,
    ): ChatFeatures {
        val trustedSender = MessageRequests.isTrustedInTransaction(vault, envelope.sender)
        return rawFeatures.copy(
            reply =
                rawFeatures.reply?.takeIf {
                    it.sender == vault.account || it.sender == envelope.sender
                },
            paymentRequest =
                rawFeatures.paymentRequest?.takeIf {
                    trustedSender &&
                        !MessageRequests.isBlockedInTransaction(vault, envelope.sender) &&
                        !PeerPaymentProfileStore.hasUnverifiedIdentityChangeInTransaction(
                            vault,
                            envelope.sender,
                        ) &&
                        PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                            request = it,
                            outgoing = false,
                            peer = envelope.sender,
                            accountId = vault.account,
                        )
                },
        )
    }

    fun outgoing(id: UUID): StoredChat? = vault.transaction {
        vault.get("outgoing", id.toString())?.let(StoredChat::parse)
    }

    /**
     * Atomically requeues a `"failed"` direct message (including messages with attachments) without
     * leaving duplicate failed rows or silently no-opping:
     * - Failed `"draft"` rows (never encrypted/sent) transition back to `"queued"` in place,
     *   reusing their original UUID if still within [TTL].
     * - Failed `"outgoing"` rows (rejected by server or missing ciphertext) are replaced atomically
     *   with a fresh `"queued"` draft UUID and updated `"thread"` pointers so retrying avoids
     *   `message_id_conflict` while preserving `text`, `attachments`, `features`, and `silent`.
     */
    fun retryFailedMessage(id: UUID, recipient: UUID, now: Long): UUID? = vault.transaction {
        require(now >= 0)
        vault.get("draft", id.toString())?.let { raw ->
            val draft = DraftChat.parse(raw)
            if (
                draft.recipient != recipient ||
                    draft.state != "failed" ||
                    draft.features.reaction != null
            ) {
                return@transaction null
            }
            if (now >= Math.addExact(draft.createdAt, TTL)) {
                vault.put("draft", id.toString(), draft.copy(state = "expired").encode())
                return@transaction null
            }
            vault.put("draft", id.toString(), draft.copy(state = "queued").encode())
            return@transaction draft.id
        }
        val rawOutgoing = vault.get("outgoing", id.toString()) ?: return@transaction null
        val saved = StoredChat.parse(rawOutgoing)
        if (
            saved.envelope.recipient != recipient ||
                saved.state != "failed" ||
                saved.features.reaction != null
        ) {
            return@transaction null
        }
        val oldCursor =
            "$recipient/" +
                String.format(java.util.Locale.ROOT, "%019d", saved.envelope.createdAt) +
                "/$id"
        val newId = UUID.randomUUID()
        val newCursor =
            "$recipient/" + String.format(java.util.Locale.ROOT, "%019d", now) + "/$newId"
        vault.remove("outgoing", id.toString())
        vault.remove("pending", id.toString())
        ChatMediaDrawerStore.removeDirectMessageInTransaction(
            vault = vault,
            peer = recipient,
            messageId = id,
            timestampMs = saved.envelope.createdAt,
            outgoing = true,
            senderId = vault.account,
            text = saved.text,
            preview = saved.features.preview,
            attachments = saved.attachments,
        )
        ConversationHistory.removeCursorAndRepairThreadInTransaction(
            vault = vault,
            peer = recipient,
            oldCursor = oldCursor,
            replacementCursor = newCursor,
            replacementCreatedAt = now,
            replacementId = newId,
        )
        saveDraftInTransaction(
            id = newId,
            recipient = recipient,
            text = saved.text,
            createdAt = now,
            now = now,
            consumeCompose = false,
            attachments = saved.attachments,
            consumeVoiceDraft = false,
            features = saved.features,
            silent = saved.silent,
        )
        newId
    }

    fun pendingReceipts(): List<UUID> = vault.transaction {
        vault.ids("receipt").map(UUID::fromString)
    }

    fun receiptAccepted(id: UUID) = vault.transaction { vault.remove("receipt", id.toString()) }

    fun pending(now: Long, limit: Int = 100): List<ChatEnvelope> = vault.transaction {
        require(now >= 0 && limit in 1..100)
        EtiquetteHoldStore.sweepDeletedOrExpiredInTransaction(vault, now)
        val live = mutableListOf<ChatEnvelope>()
        for (id in vault.ids("pending")) {
            val item = StoredChat.parse(requireNotNull(vault.get("outgoing", id)))
            if (now >= Math.addExact(item.envelope.createdAt, TTL)) {
                vault.put("outgoing", id, item.copy(state = "expired").encode())
                vault.remove("pending", id)
            } else {
                live += item.envelope
            }
        }
        live.sortWith(compareBy<ChatEnvelope>({ it.createdAt }, { it.id.toString() }))
        if (live.size <= limit) live else live.subList(0, limit).toList()
    }

    fun setBlocked(blocked: Boolean, peer: UUID) = vault.transaction {
        setBlockedBatchInTransaction(vault, blocked, setOf(peer))
    }

    fun applyStatus(id: UUID, state: String, serverAcceptedAtMs: Long? = null) = vault.transaction {
        applyStatusInTransaction(id, state, serverAcceptedAtMs)
    }

    fun applyStatusInTransaction(id: UUID, state: String, serverAcceptedAtMs: Long? = null) {
        require(state in setOf("accepted", "delivered", "read", "failed", "expired"))
        val raw =
            vault.get("outgoing", id.toString())
                ?: run {
                    vault.remove("pending", id.toString())
                    return
                }
        val saved = StoredChat.parse(raw)
        // Late/duplicate network responses cannot regress a committed terminal state.
        if (
            saved.state == "read" ||
                (saved.state == "delivered" && state != "read") ||
                (state !in setOf("delivered", "read") &&
                    saved.state in setOf("failed", "expired", "cancelled"))
        )
            return
        if (
            !saved.features.isNonTimelineEvent &&
                state in setOf("accepted", "delivered", "read") &&
                saved.envelope.sender == vault.account
        )
            ChatUsageCounter.directAccepted(vault, id.toString(), saved.envelope.createdAt)
        vault.avatarStatus(id, state)
        PeerLearningContextStore.recordOutgoingStatusInTransaction(
            vault = vault,
            messageId = id,
            status = state,
            acceptOnAccepted = false,
        )
        PeerTimezoneStore.recordOutgoingStatusInTransaction(
            vault = vault,
            messageId = id,
            status = state,
        )
        LocalRoutineStore.recordOutgoingStatusInTransaction(
            vault = vault,
            messageId = id,
            status = state,
        )
        CustomSoundStore.recordOutgoingStatusInTransaction(
            vault = vault,
            messageId = id,
            status = state,
        )
        Wave6BChatHooks.onDirectOutgoingStatusInTransaction(vault, id, state)
        val validAccepted = serverAcceptedAtMs?.takeIf {
            it > 0L && state in setOf("accepted", "delivered", "read")
        }
        val effectiveAccepted = saved.serverAcceptedAtMs ?: validAccepted
        val updated = saved.copy(state = state, serverAcceptedAtMs = effectiveAccepted)
        ConversationStreaks.outgoing(vault, updated)
        vault.put("outgoing", id.toString(), updated.encode())
        if (
            saved.serverAcceptedAtMs == null &&
                effectiveAccepted != null &&
                !saved.features.isNonTimelineEvent
        ) {
            ConversationHistory.refreshDisplayLatest(
                vault,
                saved.envelope.recipient,
                id,
                saved.envelope.createdAt,
                effectiveAccepted,
            )
        }
        if (state in setOf("accepted", "delivered", "read")) {
            val reactions = ConversationReactions(vault)
            val ref = ConversationRef.Direct(saved.envelope.recipient)
            val change = saved.features.reaction
            if (!saved.features.isNonTimelineEvent) reactions.resolve(ref, id, vault.account)
            else if (change != null) {
                val actorDevice =
                    vault.get("action-origin-device", id.toString())?.toString(Charsets.UTF_8)
                val current =
                    vault.get("local", "service-device")?.let(GroupsStore::json)?.getString("id")
                if (actorDevice != null && actorDevice == current)
                    reactions.record(ref, change, vault.account, UUID.fromString(actorDevice), id)
            }
        }
        // Sealed-sender (cipher_type == 4) rows are deleted on the server upon recipient receipt,
        // so once accepted they must leave the retry queue and advance via sealed receipts only.
        if (state != "accepted" || saved.envelope.type == 4) vault.remove("pending", id.toString())
    }

    fun queueSealedDeliveryReceiptInTransaction(id: UUID, peer: UUID) {
        vault.put(
            "sealed-delivery-receipt",
            id.toString(),
            peer.toString().toByteArray(Charsets.UTF_8),
        )
    }

    fun pendingSealedDeliveryReceipts(): Map<UUID, List<UUID>> = vault.transaction {
        val grouped = linkedMapOf<UUID, MutableList<UUID>>()
        for (id in vault.ids("sealed-delivery-receipt")) {
            val data = vault.get("sealed-delivery-receipt", id) ?: continue
            val peer = UUID.fromString(data.toString(Charsets.UTF_8))
            grouped.getOrPut(peer) { mutableListOf() }.add(UUID.fromString(id))
        }
        grouped
    }

    fun removeSealedDeliveryReceipts(ids: List<UUID>) = vault.transaction {
        ids.forEach { vault.remove("sealed-delivery-receipt", it.toString()) }
    }

    fun deleteMessage(peer: UUID, id: UUID): HeldConversationMeta? = vault.transaction {
        deleteMessageInTransaction(peer, id)
    }

    fun deleteMessageInTransaction(peer: UUID, id: UUID): HeldConversationMeta? {
        val key = id.toString()
        for (kind in listOf("incoming", "outgoing", "draft", "imported")) {
            val bytes = vault.get(kind, key) ?: continue
            val ts =
                when (kind) {
                    "imported" -> GroupsStore.json(bytes).optLong("sent_at_ms", 0L)
                    "draft" -> DraftChat.parse(bytes).createdAt
                    else -> StoredChat.parse(bytes).envelope.createdAt
                }
            val cursor = "$peer/" + String.format(Locale.ROOT, "%019d", ts) + "/$id"
            vault.remove("history", cursor)
            vault.remove(kind, key)
        }
        vault.remove("pending", key)
        val muted = ChatListPrefsStore.getDirectInTransaction(vault, peer).muted
        return EtiquetteHoldStore.onMessageDeletedOrExpiredInTransaction(
            vault = vault,
            conversationId = peer,
            isGroup = false,
            messageId = id,
            muted = muted,
        )
    }

    fun deleteConversation(
        peer: UUID,
        removeContact: Boolean = true,
    ): MessageRequests.DeletedConversation =
        MessageRequests.deleteConversation(vault, peer, removeContact)

    companion object {
        const val TTL = 72 * 60 * 60 * 1000L
        const val MAX_PIGGYBACK_PAYLOAD_BYTES = 58 * 1024

        internal fun setBlockedBatchInTransaction(
            vault: VaultStore,
            blocked: Boolean,
            peers: Set<UUID>,
        ) {
            if (peers.isEmpty()) return
            if (!blocked) {
                for (peer in peers) {
                    vault.remove("blocked", peer.toString())
                    clearBlockedSenderKeySkipsInTransaction(vault, peer)
                }
                return
            }
            for (peer in peers) {
                vault.put("blocked", peer.toString(), byteArrayOf(1))
                SealedReceiptOutbox.purgePeerInTransaction(vault, peer)
                CallMeStore.wipeDirectInTransaction(vault, peer)
            }
            PeerLearningContextStore.wipePeersEverywhereBatchInTransaction(vault, peers)
            PeerTimezoneStore.wipeDirectBatchInTransaction(vault, peers)
            LocalRoutineStore.wipeDirectBatchInTransaction(vault, peers)
            EtiquetteHoldStore.cancelDirectBatchInTransaction(vault, peers)
            PeerPaymentProfileStore.wipePeersEverywhereBatchInTransaction(vault, peers)
            CustomSoundStore.wipeDirectBatchInTransaction(vault, peers)
            for (id in vault.ids("draft")) {
                val draft = vault.get("draft", id)?.let(DraftChat::parse) ?: continue
                if (draft.recipient in peers && draft.state == "queued") {
                    vault.put("draft", id, draft.copy(state = "cancelled").encode())
                }
            }
            for (id in vault.ids("pending")) {
                val saved = vault.get("outgoing", id)?.let(StoredChat::parse) ?: continue
                if (saved.envelope.recipient in peers) {
                    if (saved.state in setOf("queued", "accepted")) {
                        vault.put("outgoing", id, saved.copy(state = "cancelled").encode())
                    }
                    vault.remove("pending", id)
                }
            }
        }

        internal fun attachDirectPiggybacksInTransaction(
            vault: VaultStore,
            payload: JSONObject,
            recipient: UUID,
            peerDevice: String?,
            messageId: UUID,
            features: ChatFeatures,
            now: Long,
            isGuestAccount: Boolean = false,
        ) {
            if (
                features.isNonTimelineEvent ||
                    features.reaction != null ||
                    features.callSignal != null
            ) {
                return
            }
            val selfGuest = isGuestAccount || LocalRoutineStore.isSelfGuestInTransaction(vault)
            vault.attachOwnAvatar(payload, recipient, messageId, MAX_PIGGYBACK_PAYLOAD_BYTES)
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault = vault,
                payload = payload,
                ref = ConversationRef.Direct(recipient),
                peer = recipient,
                peerDevice = peerDevice,
                messageId = messageId,
                maxPayloadBytes = MAX_PIGGYBACK_PAYLOAD_BYTES,
            )
            PeerTimezoneStore.attachIfNeededInTransaction(
                vault = vault,
                payload = payload,
                peer = recipient,
                peerDevice = peerDevice,
                messageId = messageId,
                now = now,
                maxPayloadBytes = MAX_PIGGYBACK_PAYLOAD_BYTES,
            )
            LocalRoutineStore.attachIfNeededInTransaction(
                vault = vault,
                payload = payload,
                peer = recipient,
                peerDevice = peerDevice,
                messageId = messageId,
                nowMs = now,
                maxPayloadBytes = MAX_PIGGYBACK_PAYLOAD_BYTES,
                isSelfGuest = selfGuest,
            )
            Wave6BChatHooks.onDirectQueuePayloadInTransaction(
                vault = vault,
                payload = payload,
                recipient = recipient,
                peerDevice = peerDevice,
                messageId = messageId,
                features = features,
                nowMs = now,
                maxPayloadBytes = MAX_PIGGYBACK_PAYLOAD_BYTES,
            )
            val soundSlot =
                if (features.callMe != null) CustomSoundSlot.CALL_ME else CustomSoundSlot.MESSAGE
            val peerTrust =
                LocalRoutineStore.trustContextInTransaction(
                    vault = vault,
                    peer = recipient,
                    isSelfGuest = selfGuest,
                )
            CustomSoundStore.attachDirectPiggybackInTransaction(
                vault = vault,
                payload = payload,
                recipient = recipient,
                peerDevice = peerDevice,
                messageId = messageId,
                slot = soundSlot,
                isTrusted = peerTrust.isTrusted,
                isBlocked = peerTrust.isBlocked,
                hasRecovery = peerTrust.hasUnreviewedIdentityChange,
                maxPayloadBytes = MAX_PIGGYBACK_PAYLOAD_BYTES,
                isGuest = peerTrust.isGuest,
            )
        }

        internal fun clearBlockedSenderKeySkipsInTransaction(vault: VaultStore, peer: UUID) {
            val skipSuffix = "/${peer.toString().lowercase(Locale.ROOT)}"
            for (key in vault.ids(GroupsVaultKinds.SK_SKIP)) {
                if (!key.endsWith(skipSuffix)) continue
                val raw = vault.get(GroupsVaultKinds.SK_SKIP, key) ?: continue
                val parsed =
                    runCatching { JSONObject(raw.toString(Charsets.UTF_8)) }.getOrNull() ?: continue
                if (
                    parsed.optString("reason") == "blocked" ||
                        parsed.optLong("next_retry_at_ms", 0L) == Long.MAX_VALUE
                ) {
                    vault.remove(GroupsVaultKinds.SK_SKIP, key)
                }
            }
        }
    }
}
