package co.fallsoft.vipi.crypto

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.LocalRoutineStore
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.PeerTimezoneStore
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.etiquette.DirectEtiquetteWirePlanner
import co.fallsoft.vipi.etiquette.EtiquetteBucket
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.etiquette.EtiquetteSlotResolver
import co.fallsoft.vipi.etiquette.WireDeliveryMode
import co.fallsoft.vipi.groups.GroupIncoming
import co.fallsoft.vipi.groups.canonicalLowerUuid
import co.fallsoft.vipi.groups.optNonNullString
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.transport.DeviceCredential
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import java.util.Locale
import java.util.Optional
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.signal.libsignal.metadata.InvalidMetadataMessageException
import org.signal.libsignal.metadata.ProtocolUntrustedIdentityException
import org.signal.libsignal.metadata.SealedSessionCipher
import org.signal.libsignal.metadata.certificate.CertificateValidator
import org.signal.libsignal.metadata.certificate.InvalidCertificateException
import org.signal.libsignal.metadata.certificate.SenderCertificate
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
internal fun isGuestContactInTransaction(vault: VaultStore, peer: UUID): Boolean {
    val raw = vault.get("contact", peer.toString()) ?: return false
    return try {
        JSONObject(raw.toString(Charsets.UTF_8)).optBoolean("is_guest", false)
    } catch (_: org.json.JSONException) {
        false
    }
}

internal data class DirectQueueOptions(
    val silent: Boolean = false,
    val urgency: String? = null,
    val certNow: Long? = null,
    val isGuestAccount: Boolean = false,
    val bypassSealedSender: Boolean = false,
)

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
    val acceptedAtMs: Long? = null,
    val wakeBucketAtMs: Long? = null,
    val deliveryMode: WireDeliveryMode? = null,
    val burstHoldSeconds: Int? = null,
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
                if (deliveryMode != null) body.put("delivery_mode", deliveryMode.wireName)
                if (wakeBucketAtMs != null) {
                    body.put("wake_bucket_at", Instant.ofEpochMilli(wakeBucketAtMs).toString())
                }
                if (burstHoldSeconds != null) body.put("burst_hold_seconds", burstHoldSeconds)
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
                silent = value.optBoolean("silent", false),
                acceptedAtMs = MessagingCore.parsePositiveOptionalLong(value, "accepted_at_ms"),
            )
    }
}

internal class MessagingCore(
    private val vault: VaultStore,
    private val trustRoots: List<ECPublicKey> = VipiTrustRoot.defaultTrustRoots(),
    monoClockMs: () -> Long = SignalKeys.Companion::defaultMonoClockMs,
) {
    data class ReceivedOutcome(
        val sender: UUID,
        val chat: StoredChat?,
        val isReceipt: Boolean,
        val droppedBlocked: Boolean = false,
        val establishedNewSession: Boolean = false,
    )

    val store = DurableSignalStore(vault)
    val keys = SignalKeys(store, monoClockMs)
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
        certNow: Long? = null,
        isGuestAccount: Boolean = false,
    ): RoutedMessage =
        queueWithOptions(
            id = id,
            peer = peer,
            text = text,
            createdAt = createdAt,
            now = now,
            attachments = attachments,
            features = features,
            options =
                DirectQueueOptions(
                    silent = silent,
                    urgency = urgency,
                    certNow = certNow,
                    isGuestAccount = isGuestAccount,
                ),
        )

    internal fun queueWithOptions(
        id: UUID,
        peer: UUID,
        text: String,
        createdAt: Long,
        now: Long,
        attachments: List<AttachmentManifest> = emptyList(),
        features: ChatFeatures = ChatFeatures.EMPTY,
        options: DirectQueueOptions = DirectQueueOptions(),
    ): RoutedMessage {
        val silent = options.silent
        val urgency = options.urgency
        val certNow = options.certNow
        val isGuestAccount = options.isGuestAccount
        val bypassSealedSender = options.bypassSealedSender
        val effectiveCertNow = certNow ?: now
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
                isGuestAccount = isGuestAccount,
            ) { clear ->
                val target =
                    requireNotNull(vault.get("peer-device", peer.toString())) {
                        "Recipient keys required"
                    }
                val address = SignalProtocolAddress(peer.toString(), 1)
                val cipher = SessionCipher(store, local, address).encrypt(clear)
                vault.put("outgoing-route", id.toString(), target)
                // Guests enforce sender_id == guest_allowed_peer_id; backend silently drops
                // SealedSender (cipher_type = 4) envelopes addressed to guest peers.
                val skipSealedSender =
                    bypassSealedSender || isGuestContactInTransaction(vault, peer)
                val cert =
                    if (skipSealedSender) null
                    else keys.cachedSenderCertificateInTransaction(effectiveCertNow)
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
        val resolvedUrgency = urgency ?: saved.features.callSignal?.transportUrgency
        val etiquette = saved.features.etiquette
        val resolvedDeliverAtMs =
            resolveDirectDeliverAtMs(peer, saved.envelope.createdAt, etiquette)
        val isCallOffer = resolvedUrgency == "call"
        val wirePlan =
            DirectEtiquetteWirePlanner.planDirect(
                etiquette = etiquette,
                createdAtMs = saved.envelope.createdAt,
                resolvedDeliverAtMs = resolvedDeliverAtMs,
                transportSilent =
                    if (isCallOffer) false else (saved.silent || saved.features.isNonTimelineEvent),
                isNonTimelineControl =
                    if (isCallOffer) false
                    else (saved.features.isNonTimelineEvent || saved.features.reaction != null),
                urgency = resolvedUrgency,
            )
        return RoutedMessage(
            envelope,
            device.id,
            target,
            saved.attachments.flatMap { it.blobIds },
            saved.features.reaction != null,
            silent = wirePlan.silent,
            urgency = resolvedUrgency,
            wakeBucketAtMs = wirePlan.wakeBucketAtMs,
            deliveryMode = wirePlan.deliveryMode,
            burstHoldSeconds = wirePlan.burstHoldSeconds,
        )
    }

    private fun resolveDirectDeliverAtMs(
        peer: UUID,
        createdAtMs: Long,
        etiquette: EtiquettePayload?,
    ): Long? {
        if (etiquette == null || etiquette.mode != EtiquetteMode.DEFER) return null
        return etiquette.deliverAlertAtMs
            ?: etiquette.bucket
                ?.takeIf { it != EtiquetteBucket.CUSTOM }
                ?.let { bucket ->
                    val (senderTz, peerHint, peerTz) =
                        vault.transaction {
                            Triple(
                                LocalRoutineStore.readConfigInTransaction(vault).schedule.tz,
                                LocalRoutineStore.peerRoutineHintInTransaction(vault, peer),
                                PeerTimezoneStore.peerTimezoneInTransaction(vault, peer)?.tz,
                            )
                        }
                    EtiquetteSlotResolver.resolveBucket(
                            bucket = bucket,
                            nowMs = createdAtMs,
                            senderTz = senderTz,
                            peerRoutineHint = peerHint,
                            peerTimezoneId = etiquette.targetTz ?: peerTz,
                        )
                        .deliverAlertAtMs
                }
    }

    internal data class PreparedSealedReceipt(
        val routed: RoutedMessage,
        val certExpiresMs: Long,
    )

    fun queueSealedReceipt(
        ids: List<UUID>,
        kind: String,
        peer: UUID,
        now: Long,
        certNow: Long? = null,
    ): RoutedMessage? {
        if (ids.isEmpty() || kind !in setOf("delivery", "read")) return null
        return vault.transaction {
            queueSealedReceiptInTransaction(ids, kind, peer, now, certNow)?.routed
        }
    }

    internal fun queueSealedReceiptInTransaction(
        ids: List<UUID>,
        kind: String,
        peer: UUID,
        now: Long,
        certNow: Long? = null,
    ): PreparedSealedReceipt? {
        if (ids.isEmpty() || kind !in setOf("delivery", "read")) return null
        if (isGuestContactInTransaction(vault, peer)) return null
        val effectiveCertNow = certNow ?: now
        val address = SignalProtocolAddress(peer.toString(), 1)
        val cert = keys.cachedSenderCertificateInTransaction(effectiveCertNow) ?: return null
        val storedExpiresMs =
            vault.get("sender-cert", "current")?.let {
                runCatching { JSONObject(it.toString(Charsets.UTF_8)).optLong("expires_ms", 0L) }
                    .getOrNull()
            }
        val certExpiresMs =
            storedExpiresMs?.takeIf { it > 0L }?.let { minOf(it, cert.expiration) }
                ?: cert.expiration
        val targetRaw = vault.get("peer-device", peer.toString()) ?: return null
        val targetDevice = UUID.fromString(targetRaw.toString(Charsets.UTF_8))
        if (!store.containsSession(address)) return null
        val envelopeId = UUID.randomUUID()
        val payload =
            JSONObject()
                .put("version", 1)
                .put("kind", "receipt")
                .put("sender", vault.account.toString())
                .put("recipient", peer.toString())
                .put("sender_device_id", device.id.toString())
                .put("receipt_type", kind)
                .put("target_id", ids.first().toString())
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
        return PreparedSealedReceipt(
            routed =
                RoutedMessage(
                    ChatEnvelope(envelopeId, vault.account, peer, now, 4, sealed),
                    device.id,
                    targetDevice,
                    silent = true,
                ),
            certExpiresMs = certExpiresMs,
        )
    }

    fun encryptOpaqueSealed(
        plaintext: ByteArray,
        peer: UUID,
        now: Long,
        certNow: Long? = null,
    ): ByteArray? = vault.transaction {
        val cert =
            keys.cachedSenderCertificateInTransaction(certNow ?: now) ?: return@transaction null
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

    private enum class OuterInterceptReason {
        BLOCKED,
        RETIRED_DEVICE,
        IDENTITY_MISMATCH,
        UNEXPECTED_SENDER,
    }

    /**
     * Subclasses libsignal's public [CertificateValidator] so outer [SenderCertificate] validation
     * and blocked/retired/identity checks execute BEFORE [SealedSessionCipher] touches inner
     * `SessionCipher.decrypt`, one-time EC prekeys, Kyber-1024 prekeys, or Signal ratchet state
     * (A-P1-4).
     */
    private inner class GuardedCertificateValidator(
        private val expectedSender: UUID? = null,
        private val isBlocked: (UUID) -> Boolean = { false },
        private val outerSenderDeviceId: String? = null,
    ) : CertificateValidator(trustRoots) {
        var validatedSender: UUID? = null
            private set

        var validatedCertIdentityBytes: ByteArray? = null
            private set

        var interceptReason: OuterInterceptReason? = null
            private set

        override fun validate(certificate: SenderCertificate, validationTime: Long) {
            super.validate(certificate, validationTime)
            val senderUUID =
                try {
                    UUID.fromString(certificate.senderUuid)
                } catch (e: Exception) {
                    throw InvalidCertificateException(e)
                }
            if (senderUUID == vault.account || certificate.senderDeviceId != 1) {
                throw InvalidCertificateException("Invalid sealed sender identity or device id")
            }
            val certKeyBytes = certificate.key.serialize()
            validatedSender = senderUUID
            validatedCertIdentityBytes = certKeyBytes
            if (expectedSender != null && senderUUID != expectedSender) {
                interceptReason = OuterInterceptReason.UNEXPECTED_SENDER
                throw InvalidCertificateException("Unexpected sealed sender")
            }
            val peerKey = senderUUID.toString()
            if (isBlocked(senderUUID) || vault.get("blocked", peerKey) != null) {
                interceptReason = OuterInterceptReason.BLOCKED
                throw InvalidCertificateException("Blocked sealed sender")
            }
            if (
                outerSenderDeviceId != null &&
                    vault.get("retired-peer-device", "$peerKey/$outerSenderDeviceId") != null
            ) {
                interceptReason = OuterInterceptReason.RETIRED_DEVICE
                throw InvalidCertificateException("Retired peer device")
            }
            val pinnedIdentity = store.getIdentity(SignalProtocolAddress(peerKey, 1))
            if (pinnedIdentity != null && !pinnedIdentity.serialize().contentEquals(certKeyBytes)) {
                interceptReason = OuterInterceptReason.IDENTITY_MISMATCH
                throw InvalidCertificateException("Sealed sender certificate identity mismatch")
            }
        }
    }

    private fun isBlockedOutsideOrInVault(
        sender: UUID,
        outerIsBlocked: (UUID) -> Boolean,
    ): Boolean =
        outerIsBlocked(sender) ||
            vault.transaction { vault.get("blocked", sender.toString()) != null }

    private fun blockedCheckInTransaction(outerIsBlocked: (UUID) -> Boolean): (UUID) -> Boolean =
        { sender ->
            outerIsBlocked(sender) || vault.get("blocked", sender.toString()) != null
        }

    private fun decryptSealedCheckedInTransaction(
        sealed: ByteArray,
        validationTimeMs: Long,
        expectedSender: UUID? = null,
        isBlocked: (UUID) -> Boolean = { false },
        outerSenderDeviceId: String? = null,
    ): Pair<UUID, ByteArray?> {
        val validator = GuardedCertificateValidator(expectedSender, isBlocked, outerSenderDeviceId)
        val result =
            try {
                SealedSessionCipher(store, vault.account, null, 1)
                    .decrypt(validator, sealed, validationTimeMs)
            } catch (e: InvalidMetadataMessageException) {
                val sender = validator.validatedSender
                when (validator.interceptReason) {
                    OuterInterceptReason.BLOCKED -> return requireNotNull(sender) to null
                    OuterInterceptReason.RETIRED_DEVICE -> throw RetiredPeerMessage()
                    OuterInterceptReason.IDENTITY_MISMATCH ->
                        throw PeerIdentityChanged(requireNotNull(sender))
                    OuterInterceptReason.UNEXPECTED_SENDER ->
                        throw IllegalArgumentException("Unexpected sealed sender")
                    null -> throw e
                }
            } catch (_: ProtocolUntrustedIdentityException) {
                val sender =
                    validator.validatedSender ?: throw IllegalStateException("Missing sender")
                throw PeerIdentityChanged(sender)
            }
        val senderUUID = UUID.fromString(result.senderUuid)
        require(senderUUID != vault.account && result.deviceId == 1)
        val certIdentityBytes = requireNotNull(validator.validatedCertIdentityBytes)
        val savedIdentity = store.getIdentity(SignalProtocolAddress(senderUUID.toString(), 1))
        if (savedIdentity == null || !savedIdentity.serialize().contentEquals(certIdentityBytes)) {
            throw PeerIdentityChanged(senderUUID)
        }
        return senderUUID to result.paddedMessage
    }

    fun decryptOpaqueSealed(
        sealed: ByteArray,
        expectedSender: UUID,
        cacheKey: String,
        now: Long,
        stampedAtMs: Long? = null,
        maxStampAgeMs: Long = GROUP_INVITE_CERT_MAX_AGE_MS,
        certNow: Long? = null,
    ): ByteArray = vault.transaction {
        vault.get("sealed-opaque-cache", cacheKey)?.let {
            return@transaction it
        }
        val validationMs = resolveCertValidationTimeMs(certNow ?: now, stampedAtMs, maxStampAgeMs)
        val (senderUUID, clear) =
            decryptSealedCheckedInTransaction(
                sealed = sealed,
                validationTimeMs = validationMs,
                expectedSender = expectedSender,
            )
        require(senderUUID == expectedSender)
        val bytes = requireNotNull(clear)
        vault.put("sealed-opaque-cache", cacheKey, bytes)
        bytes
    }

    /**
     * Decrypts a sealed-sender opaque payload from any non-blocked, pinned, non-self sender. Reuses
     * [GuardedCertificateValidator] so invalid certificates, blocked peers, identity mismatches,
     * and self-spoofing are rejected BEFORE Signal ratchet state is mutated.
     */
    fun decryptOpaqueSealed(
        ciphertext: ByteArray,
        now: Long,
        isBlocked: (UUID) -> Boolean = { false },
        stampedAtMs: Long? = null,
        maxStampAgeMs: Long = PENDING_CERT_MAX_AGE_MS,
        certNow: Long? = null,
    ): Pair<UUID, ByteArray>? = vault.transaction {
        try {
            val validationMs =
                resolveCertValidationTimeMs(certNow ?: now, stampedAtMs, maxStampAgeMs)
            val (senderUUID, clear) =
                decryptSealedCheckedInTransaction(
                    sealed = ciphertext,
                    validationTimeMs = validationMs,
                    expectedSender = null,
                    isBlocked = blockedCheckInTransaction(isBlocked),
                )
            val bytes = clear ?: return@transaction null
            senderUUID to bytes
        } catch (_: Exception) {
            null
        }
    }

    private fun receiveNonSealedIncoming(
        raw: JSONObject,
        account: UUID,
        now: Long,
        isBlocked: (UUID) -> Boolean,
    ): ReceivedOutcome {
        val routed = RoutedMessage.received(raw, account)
        if (isBlockedOutsideOrInVault(routed.envelope.sender, isBlocked)) {
            return ReceivedOutcome(routed.envelope.sender, null, false, droppedBlocked = true)
        }
        return ReceivedOutcome(
            routed.envelope.sender,
            receive(routed, now, serverAcceptedAtMs = routed.acceptedAtMs),
            false,
        )
    }

    fun receiveIncoming(
        raw: JSONObject,
        account: UUID,
        now: Long,
        certNow: Long? = null,
        isBlocked: (UUID) -> Boolean = { false },
    ): ReceivedOutcome {
        requireDirectEnvelope(raw)
        if (raw.getInt("cipher_type") != 4) {
            return receiveNonSealedIncoming(raw, account, now, isBlocked)
        }
        val msgId = UUID.fromString(raw.getString("id"))
        val recipientDevice = UUID.fromString(raw.getString("recipient_device_id"))
        require(recipientDevice == device.id)
        val createdAt = Instant.parse(raw.getString("created_at")).toEpochMilli()
        val acceptedAtMs = parsePositiveOptionalLong(raw, "accepted_at_ms")
        val ciphertext = Base64.getDecoder().decode(raw.getString("ciphertext"))
        require(ciphertext.size in 32..65536)
        val ciphertextHash = sha256(ciphertext)
        return vault.transaction {
            // Deduplicate BEFORE invoking SealedSessionCipher.decrypt() so an interrupted ACK
            // never double-decrypts an already-ratcheted Signal message into
            // ProtocolDuplicateMessageException.
            vault.get("incoming", msgId.toString())?.let { existingBytes ->
                val saved = StoredChat.parse(existingBytes)
                val env =
                    ChatEnvelope(msgId, saved.envelope.sender, account, createdAt, 4, ciphertext)
                require(saved.envelope.fingerprint().contentEquals(env.fingerprint())) {
                    "Message ID conflict"
                }
                vault.put("receipt", msgId.toString(), byteArrayOf(1))
                return@transaction ReceivedOutcome(saved.envelope.sender, saved, false)
            }
            vault.get("sealed-receipt-handled", msgId.toString())?.let { existingBytes ->
                val sender = parseHandledSealedMarker(existingBytes, ciphertextHash, account)
                vault.put("receipt", msgId.toString(), byteArrayOf(1))
                return@transaction ReceivedOutcome(sender, null, true)
            }
            vault.get("sealed-blocked-handled", msgId.toString())?.let { existingBytes ->
                val sender = parseHandledSealedMarker(existingBytes, ciphertextHash, account)
                vault.put("receipt", msgId.toString(), byteArrayOf(1))
                return@transaction ReceivedOutcome(
                    sender,
                    null,
                    isReceipt = false,
                    droppedBlocked = true,
                )
            }
            val certValidationMs =
                resolveCertValidationTimeMs(certNow ?: now, acceptedAtMs, PENDING_CERT_MAX_AGE_MS)
            val outerSenderDevice =
                raw.optNonNullString("sender_device_id")?.takeIf { it.isNotEmpty() }
            var establishedNewSession = false
            val (senderUUID, clear) =
                store.trackNewSessionCreated({ establishedNewSession = true }) {
                    decryptSealedCheckedInTransaction(
                        sealed = ciphertext,
                        validationTimeMs = certValidationMs,
                        isBlocked = blockedCheckInTransaction(isBlocked),
                        outerSenderDeviceId = outerSenderDevice,
                    )
                }
            val peerKey = senderUUID.toString()
            if (clear == null) {
                // Dequeue the server envelope cleanly BEFORE inner SessionCipher decryption so a
                // blocked sender can never consume EC/Kyber prekeys or mutate Signal ratchet state.
                vault.put(
                    "sealed-blocked-handled",
                    msgId.toString(),
                    encodeHandledSealedMarker(ciphertextHash, senderUUID),
                )
                vault.put("receipt", msgId.toString(), byteArrayOf(1))
                return@transaction ReceivedOutcome(
                    senderUUID,
                    null,
                    isReceipt = false,
                    droppedBlocked = true,
                )
            }
            require(clear.size <= 65536)
            val payload = JSONObject(clear.toString(Charsets.UTF_8))
            val senderDeviceStr = payload.optNonNullString("sender_device_id").orEmpty()
            require(senderDeviceStr.isNotEmpty()) {
                "Missing sender_device_id on sealed message"
            }
            val senderDevice = UUID.fromString(senderDeviceStr)
            require(senderDevice.toString() == senderDeviceStr) { "Invalid sender_device_id" }
            val deviceBytes = senderDevice.toString().toByteArray(Charsets.UTF_8)
            if (vault.get("retired-peer-device", "$peerKey/$senderDevice") != null)
                throw RetiredPeerMessage()
            vault.get("peer-device", peerKey)?.let {
                if (!it.contentEquals(deviceBytes)) throw PeerIdentityChanged(senderUUID)
            }
            vault.put("peer-device", peerKey, deviceBytes)
            vault.put("incoming-route", msgId.toString(), deviceBytes)
            if (payload.optNonNullString("kind") == "receipt") {
                val (targetState, targetIds) = validateSealedReceipt(payload, senderUUID, account)
                if (targetState != null) {
                    for (targetId in targetIds) {
                        val savedOutgoing =
                            vault.get("outgoing", targetId.toString())?.let(StoredChat::parse)
                        if (
                            savedOutgoing != null && savedOutgoing.envelope.recipient == senderUUID
                        ) {
                            journal.applyStatusInTransaction(targetId, targetState)
                        }
                    }
                }
                vault.put(
                    "sealed-receipt-handled",
                    msgId.toString(),
                    encodeHandledSealedMarker(ciphertextHash, senderUUID),
                )
                vault.put("receipt", msgId.toString(), byteArrayOf(1))
                return@transaction ReceivedOutcome(
                    senderUUID,
                    null,
                    true,
                    establishedNewSession = establishedNewSession,
                )
            }
            val env = ChatEnvelope(msgId, senderUUID, account, createdAt, 4, ciphertext)
            val saved =
                journal.receiveInTransaction(
                    env,
                    now,
                    serverAcceptedAtMs = acceptedAtMs,
                    transportSilent = raw.optBoolean("silent", false),
                ) { _, _ ->
                    clear
                }
            if (
                !saved.features.isNonTimelineEvent &&
                    !isGuestContactInTransaction(vault, senderUUID)
            ) {
                journal.queueSealedDeliveryReceiptInTransaction(msgId, senderUUID)
            }
            ReceivedOutcome(
                senderUUID,
                saved,
                false,
                establishedNewSession = establishedNewSession,
            )
        }
    }

    fun receive(
        value: RoutedMessage,
        now: Long,
        serverAcceptedAtMs: Long? = null,
    ): StoredChat {
        require(value.recipientDevice == device.id)
        val peer = value.envelope.sender.toString()
        val sender = value.senderDevice.toString().toByteArray()
        return journal.receive(
            value.envelope,
            now,
            serverAcceptedAtMs = serverAcceptedAtMs,
            transportSilent = value.silent,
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

    companion object {
        internal const val PENDING_CERT_MAX_AGE_MS = 73L * 3_600_000L
        internal const val GROUP_INVITE_CERT_MAX_AGE_MS = 8L * 86_400_000L
        internal const val CERT_MAX_FUTURE_SKEW_MS = 5L * 60_000L

        internal fun resolveCertValidationTimeMs(
            now: Long,
            stampedAtMs: Long?,
            maxAgeMs: Long,
        ): Long {
            if (stampedAtMs == null) return now
            val minValid = now - maxAgeMs
            val maxValid = now + CERT_MAX_FUTURE_SKEW_MS
            return if (stampedAtMs in minValid..maxValid) stampedAtMs else now
        }

        private fun sha256(bytes: ByteArray): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(bytes)

        internal fun parsePositiveOptionalLong(obj: JSONObject, key: String): Long? {
            val value: Any? = obj.opt(key)
            val parsed =
                when (value) {
                    is Long -> value
                    is Int -> value.toLong()
                    else -> null
                }
            return parsed?.takeIf { it > 0L }
        }

        private fun encodeHandledSealedMarker(ciphertextHash: ByteArray, sender: UUID): ByteArray =
            JSONObject()
                .put("hash", Base64.getEncoder().encodeToString(ciphertextHash))
                .put("sender", sender.toString())
                .toString()
                .toByteArray(Charsets.UTF_8)

        internal fun requireDirectEnvelope(raw: JSONObject) {
            require(!GroupIncoming.hasContext(raw)) {
                "Group-context envelope rejected by direct MessagingCore receiver"
            }
        }

        internal fun validateSealedReceipt(
            payload: JSONObject,
            authenticatedSender: UUID,
            recipientAccount: UUID,
        ): Pair<String?, List<UUID>> {
            val rawVersion = payload.get("version")
            require(
                (rawVersion is Int || rawVersion is Long) && (rawVersion as Number).toLong() == 1L
            )
            val senderKey = authenticatedSender.toString().lowercase(Locale.ROOT)
            val recipientKey = recipientAccount.toString().lowercase(Locale.ROOT)
            require(
                payload.canonicalLowerUuid("sender").toString() == senderKey &&
                    payload.canonicalLowerUuid("recipient").toString() == recipientKey
            )
            val parsedIds =
                if (payload.has("message_ids") && !payload.isNull("message_ids")) {
                    val ids = payload.getJSONArray("message_ids")
                    (0 until ids.length()).map { idx ->
                        val rawId = ids.get(idx)
                        require(rawId is String && rawId.length == 36) {
                            "Expected canonical lowercase UUID in sealed receipt message_ids"
                        }
                        UUID.fromString(rawId).also {
                            require(it.toString() == rawId) {
                                "Expected canonical lowercase UUID in sealed receipt message_ids"
                            }
                        }
                    }
                } else {
                    val rawTarget = payload.get("target_id")
                    require(rawTarget is String && rawTarget.length == 36) {
                        "Expected canonical lowercase UUID in sealed receipt target_id"
                    }
                    listOf(
                        UUID.fromString(rawTarget).also {
                            require(it.toString() == rawTarget) {
                                "Expected canonical lowercase UUID in sealed receipt target_id"
                            }
                        }
                    )
                }
            val targetState =
                when (payload.getString("receipt_type")) {
                    "delivery" -> "delivered"
                    "read" -> "read"
                    else -> null
                }
            return targetState to parsedIds
        }

        private fun parseHandledSealedMarker(
            bytes: ByteArray,
            ciphertextHash: ByteArray,
            fallbackAccount: UUID,
        ): UUID {
            if (bytes.contentEquals(byteArrayOf(1))) return fallbackAccount
            val obj = JSONObject(bytes.toString(Charsets.UTF_8))
            val savedHash = Base64.getDecoder().decode(obj.getString("hash"))
            require(savedHash.contentEquals(ciphertextHash)) { "Message ID conflict" }
            val senderStr = obj.optNonNullString("sender").orEmpty()
            return if (senderStr.isNotEmpty()) UUID.fromString(senderStr) else fallbackAccount
        }
    }
}
