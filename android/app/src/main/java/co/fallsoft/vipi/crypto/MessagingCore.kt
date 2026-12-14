package co.fallsoft.vipi.crypto

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.groups.GroupIncoming
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.transport.DeviceCredential
import java.time.Instant
import java.util.Base64
import java.util.Optional
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.signal.libsignal.metadata.ProtocolUntrustedIdentityException
import org.signal.libsignal.metadata.SealedSessionCipher
import org.signal.libsignal.metadata.certificate.CertificateValidator
import org.signal.libsignal.metadata.protocol.UnidentifiedSenderMessageContent
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SignalMessage

/*
 * MessagingCore — direct E2EE Signal + Sealed Sender encryption and decryption engine.
 *
 * Ownership: Wraps DurableSignalStore, SignalKeys, and MessageJournal to seal outgoing messages/
 * receipts and open incoming direct or sealed-sender packets in one atomic vault transaction.
 * Threading/persistence: Purely synchronous within MessageVault transactions; no network I/O.
 * Security/failure invariants: Validates sender certificates against VipiTrustRoot, fails closed
 * on peer identity mismatch (PeerIdentityChanged) or retired peer devices (RetiredPeerMessage).
 */
internal class PeerIdentityChanged(val peer: UUID) : Exception("Peer encryption identity changed")

internal class RetiredPeerMessage : Exception("Message belongs to a retired peer device")

internal data class RoutedMessage(
    val envelope: ChatEnvelope,
    val senderDevice: UUID,
    val recipientDevice: UUID,
    val attachmentIds: List<UUID> = emptyList(),
    val featureEvent: Boolean = false,
    val silent: Boolean = false,
    val urgency: String? = null,
) {
    fun sendJSON() =
        JSONObject()
            .put("id", envelope.id)
            .put("recipient_id", envelope.recipient)
            .put("recipient_device_id", recipientDevice)
            .put("created_at", Instant.ofEpochMilli(envelope.createdAt).toString())
            .put("cipher_type", envelope.type)
            .put("ciphertext", Base64.getEncoder().encodeToString(envelope.ciphertext))
            .also { body ->
                if (featureEvent) body.put("required_chat_features_version", 1)
                if (silent) body.put("silent", true)
                if (urgency != null) body.put("urgency", urgency)
                if (attachmentIds.isNotEmpty())
                    body.put(
                        "attachment_ids",
                        org.json.JSONArray(attachmentIds.map(UUID::toString)),
                    )
            }

    companion object {
        fun received(value: JSONObject, account: UUID) =
            RoutedMessage(
                ChatEnvelope(
                    UUID.fromString(value.getString("id")),
                    UUID.fromString(value.getString("sender_id")),
                    account,
                    Instant.parse(value.getString("created_at")).toEpochMilli(),
                    value.getInt("cipher_type"),
                    Base64.getDecoder().decode(value.getString("ciphertext")),
                ),
                UUID.fromString(value.getString("sender_device_id")),
                UUID.fromString(value.getString("recipient_device_id")),
            )
    }
}

internal class MessagingCore(
    private val vault: MessageVault,
    private val trustRoots: List<ECPublicKey> = VipiTrustRoot.defaultTrustRoots(),
) {
    data class ReceivedOutcome(val sender: UUID, val chat: StoredChat?, val isReceipt: Boolean)

    val store = DurableSignalStore(vault)
    val keys = SignalKeys(store)
    val journal = MessageJournal(vault)
    val device = DeviceCredential.load(vault)
    private val local = SignalProtocolAddress(vault.account.toString(), 1)

    fun hasSession(peer: UUID) = vault.transaction {
        store.containsSession(SignalProtocolAddress(peer.toString(), 1))
    }

    fun securityNumber(peer: UUID): SecurityNumber? = vault.transaction {
        securityNumberInTransaction(peer)
    }

    private fun securityNumberInTransaction(peer: UUID): SecurityNumber? {
        if (peer == vault.account) return null
        val remote = store.getIdentity(SignalProtocolAddress(peer.toString(), 1)) ?: return null
        return SecurityNumber.make(
            vault.account,
            store.identityKeyPair.publicKey,
            peer,
            remote,
            vault.get("identity-verification", peer.toString())?.toString(Charsets.UTF_8),
        )
    }

    fun setIdentityVerified(verified: Boolean, peer: UUID, compared: SecurityNumber) =
        vault.transaction {
            val current = securityNumberInTransaction(peer)
            check(
                current != null &&
                    current.binding == compared.binding &&
                    current.digits == compared.digits
            ) {
                "Encryption identity changed; compare again"
            }
            if (verified) {
                vault.put(
                    "identity-verification",
                    peer.toString(),
                    current.binding.toByteArray(Charsets.UTF_8),
                )
                vault.remove("identity-change", peer.toString())
            } else vault.remove("identity-verification", peer.toString())
        }

    fun queue(
        id: UUID,
        peer: UUID,
        text: String,
        createdAt: Long,
        now: Long,
        attachments: List<AttachmentManifest> = emptyList(),
        features: ChatFeatures = ChatFeatures.EMPTY,
        silent: Boolean = false,
        urgency: String? = null,
    ): RoutedMessage {
        val envelope =
            journal.queue(
                id,
                peer,
                text,
                createdAt,
                now,
                attachments,
                features,
                device.id,
                silent = silent,
            ) { clear ->
                val target =
                    requireNotNull(vault.get("peer-device", peer.toString())) {
                        "Recipient keys required"
                    }
                val address = SignalProtocolAddress(peer.toString(), 1)
                val cipher = SessionCipher(store, local, address).encrypt(clear)
                vault.put("outgoing-route", id.toString(), target)
                val cert = keys.cachedSenderCertificateInTransaction(now)
                if (cert != null) {
                    val hint =
                        if (features.isNonTimelineEvent)
                            UnidentifiedSenderMessageContent.CONTENT_HINT_IMPLICIT
                        else UnidentifiedSenderMessageContent.CONTENT_HINT_DEFAULT
                    val usmc =
                        UnidentifiedSenderMessageContent(cipher, cert, hint, Optional.empty())
                    val sealed =
                        SealedSessionCipher(store, vault.account, null, 1).encrypt(address, usmc)
                    4 to sealed
                } else {
                    cipher.type to cipher.serialize()
                }
            }
        val target = vault.transaction {
            UUID.fromString(
                requireNotNull(vault.get("outgoing-route", id.toString())).toString(Charsets.UTF_8)
            )
        }
        val saved = requireNotNull(journal.outgoing(id))
        val resolvedUrgency =
            urgency ?: if (saved.features.callSignal?.requiresCallUrgency == true) "call" else null
        return RoutedMessage(
            envelope,
            device.id,
            target,
            saved.attachments.flatMap { it.blobIds },
            saved.features.reaction != null,
            silent = saved.silent,
            urgency = resolvedUrgency,
        )
    }

    fun queueSealedReceipt(ids: List<UUID>, kind: String, peer: UUID, now: Long): RoutedMessage? {
        if (ids.isEmpty() || kind !in setOf("delivery", "read")) return null
        return vault.transaction {
            val address = SignalProtocolAddress(peer.toString(), 1)
            val cert = keys.cachedSenderCertificateInTransaction(now) ?: return@transaction null
            val targetRaw = vault.get("peer-device", peer.toString()) ?: return@transaction null
            val targetDevice = UUID.fromString(targetRaw.toString(Charsets.UTF_8))
            if (!store.containsSession(address)) return@transaction null
            val envelopeId = UUID.randomUUID()
            val payload =
                JSONObject()
                    .put("version", 1)
                    .put("kind", "receipt")
                    .put("sender", vault.account.toString())
                    .put("recipient", peer.toString())
                    .put("sender_device_id", device.id.toString())
                    .put("receipt_type", kind)
                    .put("message_ids", JSONArray(ids.map(UUID::toString)))
                    .put("createdAt", now)
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            val cipher = SessionCipher(store, local, address).encrypt(payload)
            val usmc =
                UnidentifiedSenderMessageContent(
                    cipher,
                    cert,
                    UnidentifiedSenderMessageContent.CONTENT_HINT_IMPLICIT,
                    Optional.empty(),
                )
            val sealed = SealedSessionCipher(store, vault.account, null, 1).encrypt(address, usmc)
            RoutedMessage(
                ChatEnvelope(envelopeId, vault.account, peer, now, 4, sealed),
                device.id,
                targetDevice,
                silent = true,
            )
        }
    }

    fun encryptOpaqueSealed(plaintext: ByteArray, peer: UUID, now: Long): ByteArray? =
        vault.transaction {
            val cert = keys.cachedSenderCertificateInTransaction(now) ?: return@transaction null
            val address = SignalProtocolAddress(peer.toString(), 1)
            val cipher = SessionCipher(store, local, address).encrypt(plaintext)
            val usmc =
                UnidentifiedSenderMessageContent(
                    cipher,
                    cert,
                    UnidentifiedSenderMessageContent.CONTENT_HINT_RESENDABLE,
                    Optional.empty(),
                )
            SealedSessionCipher(store, vault.account, null, 1).encrypt(address, usmc)
        }

    private fun decryptSealedInTransaction(sealed: ByteArray, now: Long): Pair<UUID, ByteArray> {
        val validator = CertificateValidator(trustRoots)
        val result =
            try {
                SealedSessionCipher(store, vault.account, null, 1).decrypt(validator, sealed, now)
            } catch (e: ProtocolUntrustedIdentityException) {
                throw PeerIdentityChanged(UUID.fromString(e.sender))
            }
        val senderUUID = UUID.fromString(result.senderUuid)
        require(senderUUID != vault.account && result.deviceId == 1)
        return senderUUID to result.paddedMessage
    }

    fun decryptOpaqueSealed(
        sealed: ByteArray,
        expectedSender: UUID,
        cacheKey: String,
        now: Long,
    ): ByteArray = vault.transaction {
        vault.get("sealed-opaque-cache", cacheKey)?.let {
            return@transaction it
        }
        val (senderUUID, clear) = decryptSealedInTransaction(sealed, now)
        require(senderUUID == expectedSender)
        vault.put("sealed-opaque-cache", cacheKey, clear)
        clear
    }

    fun receiveIncoming(
        raw: JSONObject,
        account: UUID,
        now: Long,
        validatePeer: (UUID) -> Unit = {},
    ): ReceivedOutcome {
        val cipherType = raw.getInt("cipher_type")
        if (cipherType != 4) {
            val routed = RoutedMessage.received(raw, account)
            validatePeer(routed.envelope.sender)
            val saved = receive(routed, now)
            return ReceivedOutcome(routed.envelope.sender, saved, false)
        }
        require(!GroupIncoming.hasContext(raw))
        val msgId = UUID.fromString(raw.getString("id"))
        val recipientDevice = UUID.fromString(raw.getString("recipient_device_id"))
        require(recipientDevice == device.id)
        val createdAt = Instant.parse(raw.getString("created_at")).toEpochMilli()
        val ciphertext = Base64.getDecoder().decode(raw.getString("ciphertext"))
        require(ciphertext.size in 32..65536)
        return vault.transaction {
            val (senderUUID, clear) = decryptSealedInTransaction(ciphertext, now)
            val peerKey = senderUUID.toString()
            validatePeer(senderUUID)
            if (vault.get("sealed-receipt-handled", msgId.toString()) != null) {
                vault.put("receipt", msgId.toString(), byteArrayOf(1))
                return@transaction ReceivedOutcome(senderUUID, null, true)
            }
            vault.get("incoming", msgId.toString())?.let { existingBytes ->
                val saved = StoredChat.parse(existingBytes)
                val env = ChatEnvelope(msgId, senderUUID, account, createdAt, 4, ciphertext)
                require(saved.envelope.fingerprint().contentEquals(env.fingerprint())) {
                    "Message ID conflict"
                }
                vault.put("receipt", msgId.toString(), byteArrayOf(1))
                return@transaction ReceivedOutcome(senderUUID, saved, false)
            }
            require(clear.size <= 65536)
            val payload = JSONObject(clear.toString(Charsets.UTF_8))
            val senderDeviceStr = payload.optString("sender_device_id", "")
            if (senderDeviceStr.isNotEmpty()) {
                val senderDevice = UUID.fromString(senderDeviceStr)
                val deviceBytes = senderDevice.toString().toByteArray(Charsets.UTF_8)
                if (vault.get("retired-peer-device", "$peerKey/$senderDevice") != null)
                    throw RetiredPeerMessage()
                vault.get("peer-device", peerKey)?.let {
                    if (!it.contentEquals(deviceBytes)) throw PeerIdentityChanged(senderUUID)
                }
                vault.put("peer-device", peerKey, deviceBytes)
                vault.put("incoming-route", msgId.toString(), deviceBytes)
            }
            if (payload.optString("kind") == "receipt") {
                require(
                    payload.getInt("version") == 1 &&
                        payload.getString("sender") == peerKey &&
                        payload.getString("recipient") == account.toString()
                )
                val type = payload.getString("receipt_type")
                val ids = payload.getJSONArray("message_ids")
                val targetState =
                    when (type) {
                        "delivery" -> "delivered"
                        "read" -> "read"
                        else -> null
                    }
                if (targetState != null) {
                    repeat(ids.length()) { idx ->
                        val targetId = UUID.fromString(ids.getString(idx))
                        if (vault.get("outgoing", targetId.toString()) != null) {
                            journal.applyStatusInTransaction(targetId, targetState)
                        }
                    }
                }
                vault.put("sealed-receipt-handled", msgId.toString(), byteArrayOf(1))
                vault.put("receipt", msgId.toString(), byteArrayOf(1))
                return@transaction ReceivedOutcome(senderUUID, null, true)
            }
            val env = ChatEnvelope(msgId, senderUUID, account, createdAt, 4, ciphertext)
            val saved = journal.receiveInTransaction(env, now) { _, _ -> clear }
            if (!saved.features.isNonTimelineEvent) {
                journal.queueSealedDeliveryReceiptInTransaction(msgId, senderUUID)
            }
            ReceivedOutcome(senderUUID, saved, false)
        }
    }

    fun receive(value: RoutedMessage, now: Long): StoredChat {
        require(value.recipientDevice == device.id)
        val peer = value.envelope.sender.toString()
        val sender = value.senderDevice.toString().toByteArray()
        return journal.receive(
            value.envelope,
            now,
            validateRoute = {
                vault.get("incoming-route", value.envelope.id.toString())?.let {
                    require(it.contentEquals(sender)) { "Message route changed" }
                }
                // Durable duplicates remain governed by their original route and authenticated
                // envelope fingerprint.
                if (vault.get("incoming", value.envelope.id.toString()) == null) {
                    if (vault.get("retired-peer-device", "$peer/${value.senderDevice}") != null)
                        throw RetiredPeerMessage()
                    vault.get("peer-device", peer)?.let {
                        if (!it.contentEquals(sender))
                            throw PeerIdentityChanged(value.envelope.sender)
                    }
                }
            },
        ) { type, bytes ->
            val cipher = SessionCipher(store, local, SignalProtocolAddress(peer, 1))
            val clear =
                try {
                    if (type == 3) cipher.decrypt(PreKeySignalMessage(bytes))
                    else cipher.decrypt(SignalMessage(bytes))
                } catch (_: org.signal.libsignal.protocol.UntrustedIdentityException) {
                    throw PeerIdentityChanged(value.envelope.sender)
                }
            vault.put("peer-device", peer, sender)
            vault.put("incoming-route", value.envelope.id.toString(), sender)
            clear
        }
    }
}
