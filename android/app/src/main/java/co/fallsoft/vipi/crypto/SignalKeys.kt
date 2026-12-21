package co.fallsoft.vipi.crypto

import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.StoredChat
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.signal.libsignal.metadata.certificate.SenderCertificate
import org.signal.libsignal.protocol.*
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.state.*

/*
 * SignalKeys — prekey publication, X3DH/PQXDH session establishment, and peer key recovery.
 *
 * Ownership: Generates Curve25519/Kyber prekey bundles, caches sender certificates, establishes
 * pairwise sessions, and computes/commits recovery safety previews against DurableSignalStore.
 * Threading/persistence: Private keys and exact upload retry payloads are durably committed to
 * MessageVault before any HTTP publication; no networking occurs inside vault transactions.
 * Security/failure invariants: Strict base64/length validation on all remote key bundles; identity
 * replacement requires an explicit confirmed RecoveryPreview bound to a pending request ID.
 */
internal class SignalKeys(
    private val store: DurableSignalStore,
    private val monoClockMs: () -> Long = Companion::defaultMonoClockMs,
) {
    private val vault
        get() = store.vault

    private fun ByteArray.b64() = Base64.getEncoder().encodeToString(this)

    private fun bytes(value: JSONObject, name: String, size: Int): ByteArray {
        val text = value.getString(name)
        val data = Base64.getDecoder().decode(text)
        require(data.size == size && data.b64() == text)
        return data
    }

    private fun integer(name: String) =
        vault.get("key-directory", name)?.toString(Charsets.UTF_8)?.toInt() ?: 0

    private fun setInteger(name: String, value: Int) =
        vault.put("key-directory", name, value.toString().toByteArray())

    fun signedPreKeyNeedsRotation(now: Long): Boolean = vault.transaction {
        signedPreKeyNeedsRotationInTransaction(now)
    }

    fun signedPreKeyNeedsRotationInTransaction(now: Long): Boolean {
        val previousSigned = integer("signed")
        if (previousSigned == 0) return true
        val old = store.loadSignedPreKey(previousSigned)
        return now - old.timestamp >= SIGNED_PREKEY_ROTATION_MS
    }

    fun needsLastResortKem(): Boolean = vault.transaction { needsLastResortKemInTransaction() }

    fun needsLastResortKemInTransaction(): Boolean = integer("last_resort_kem") == 0

    fun lastResortKemNeedsRotation(now: Long): Boolean = vault.transaction {
        lastResortKemNeedsRotationInTransaction(now)
    }

    fun lastResortKemNeedsRotationInTransaction(now: Long): Boolean {
        val previous = integer("last_resort_kem")
        if (previous == 0) return true
        val old = store.loadKyberPreKey(previous)
        return now - old.timestamp >= SIGNED_PREKEY_ROTATION_MS
    }

    fun publication(
        now: Long,
        count: Int = DEFAULT_PREKEY_BATCH,
        forceLastResortPublish: Boolean = false,
    ): JSONObject = vault.transaction {
        require(now >= 0 && count in 0..MAX_PREKEY_BATCH)
        vault.get("key-directory", "pending")?.let {
            return@transaction JSONObject(it.toString(Charsets.UTF_8))
        }
        val identity = store.identityKeyPair
        val previousSigned = integer("signed")
        val old = if (previousSigned == 0) null else store.loadSignedPreKey(previousSigned)
        val rotatingSigned = old == null || now - old.timestamp >= SIGNED_PREKEY_ROTATION_MS
        val previousLastResort = integer("last_resort_kem")
        val oldLastResort =
            if (previousLastResort == 0) null else store.loadKyberPreKey(previousLastResort)
        val rotatingLastResort =
            oldLastResort == null || now - oldLastResort.timestamp >= SIGNED_PREKEY_ROTATION_MS
        require(count > 0 || rotatingSigned || rotatingLastResort || forceLastResortPublish) {
            "Empty one-time prekey publication is only valid during Signed Pre-Key or Last-Resort KEM rotation"
        }
        val signed =
            if (rotatingSigned) {
                val pair = ECKeyPair.generate()
                val id = Math.addExact(previousSigned, 1)
                SignedPreKeyRecord(
                        id,
                        now,
                        pair,
                        identity.privateKey.calculateSignature(pair.publicKey.serialize()),
                    )
                    .also {
                        store.storeSignedPreKey(id, it)
                        setInteger("signed", id)
                    }
            } else old
        val lastResort =
            if (rotatingLastResort) {
                val kem = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
                val id =
                    if (previousLastResort == 0) LAST_RESORT_KEM_ID_BASE + 1
                    else Math.addExact(previousLastResort, 1)
                val sig = identity.privateKey.calculateSignature(kem.publicKey.serialize())
                KyberPreKeyRecord(id, now, kem, sig).also {
                    store.storeLastResortKyberPreKey(id, it)
                    setInteger("last_resort_kem", id)
                }
            } else oldLastResort
        val keys = JSONArray()
        if (count > 0) {
            val first = Math.addExact(integer("high"), 1)
            val last = Math.addExact(first, count - 1)
            for (id in first..last) {
                val ec = ECKeyPair.generate()
                val kem = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
                val signature = identity.privateKey.calculateSignature(kem.publicKey.serialize())
                store.storePreKey(id, PreKeyRecord(id, ec))
                store.storeKyberPreKey(id, KyberPreKeyRecord(id, now, kem, signature))
                keys.put(
                    JSONObject()
                        .put("id", id)
                        .put("ec_key", ec.publicKey.serialize().b64())
                        .put("key", kem.publicKey.serialize().b64())
                        .put("signature", signature.b64())
                )
            }
            setInteger("high", last)
        }
        if (rotatingSigned) {
            pruneExpiredSignedPreKeysInTransaction(
                now = now,
                keepIds = setOf(signed.id, previousSigned),
            )
        }
        if (rotatingLastResort) {
            pruneExpiredLastResortKyberInTransaction(
                now = now,
                keepIds = setOf(lastResort.id, previousLastResort),
            )
        }
        val body =
            JSONObject()
                .put("revision", Math.addExact(integer("revision"), 1))
                .put("registration_id", store.localRegistrationId)
                .put("identity_key", identity.publicKey.serialize().b64())
                .put(
                    "signed",
                    JSONObject()
                        .put("id", signed.id)
                        .put("key", signed.keyPair.publicKey.serialize().b64())
                        .put("signature", signed.signature.b64()),
                )
                .put("one_time", keys)
                .put(
                    "last_resort_kem",
                    JSONObject()
                        .put("key_id", lastResort.id)
                        .put("public_key", lastResort.keyPair.publicKey.serialize().b64())
                        .put("signature", lastResort.signature.b64()),
                )
        vault.put("key-directory", "pending", body.toString().toByteArray(Charsets.UTF_8))
        body
    }

    fun published(revision: Int) = vault.transaction {
        if (integer("revision") == revision) return@transaction
        val body =
            JSONObject(
                requireNotNull(vault.get("key-directory", "pending")).toString(Charsets.UTF_8)
            )
        require(body.getInt("revision") == revision)
        setInteger("revision", revision)
        vault.remove("key-directory", "pending")
        val activeSignedId = integer("signed")
        if (activeSignedId > 0 && store.containsSignedPreKey(activeSignedId)) {
            val activeSigned = store.loadSignedPreKey(activeSignedId)
            pruneExpiredSignedPreKeysInTransaction(
                now = activeSigned.timestamp,
                keepIds = setOf(activeSignedId),
            )
        }
        val activeLastResortId = integer("last_resort_kem")
        if (activeLastResortId > 0 && store.containsKyberPreKey(activeLastResortId)) {
            val activeLastResort = store.loadKyberPreKey(activeLastResortId)
            pruneExpiredLastResortKyberInTransaction(
                now = activeLastResort.timestamp,
                keepIds = setOf(activeLastResortId),
            )
        }
    }

    private fun pruneExpiredSignedPreKeysInTransaction(now: Long, keepIds: Set<Int>) {
        for (idStr in vault.ids("signed-prekey")) {
            val id = idStr.toIntOrNull() ?: continue
            if (id in keepIds) continue
            val record = runCatching { store.loadSignedPreKey(id) }.getOrNull() ?: continue
            if (now - record.timestamp >= SIGNED_PREKEY_RETAIN_MS) {
                store.removeSignedPreKey(id)
            }
        }
    }

    private fun pruneExpiredLastResortKyberInTransaction(now: Long, keepIds: Set<Int>) {
        val lastResortIds = vault.ids("kyber-last-resort")
        for (idStr in lastResortIds) {
            val id = idStr.toIntOrNull() ?: continue
            if (id in keepIds) continue
            val record = runCatching { store.loadKyberPreKey(id) }.getOrNull()
            if (record == null || now - record.timestamp >= SIGNED_PREKEY_RETAIN_MS) {
                vault.remove("kyber-prekey", idStr)
                vault.remove("kyber-last-resort", idStr)
                val usagePrefix = "$id/"
                vault
                    .ids("kyber-used")
                    .filter { it.startsWith(usagePrefix) }
                    .forEach { vault.remove("kyber-used", it) }
            }
        }
    }

    private data class Parsed(
        val device: UUID,
        val bundle: PreKeyBundle,
        val fingerprint: ByteArray,
    )

    private fun parse(peer: UUID, requestID: UUID, response: JSONObject): Parsed {
        require(UUID.fromString(response.getString("user_id")) == peer && peer != vault.account)
        require(
            UUID.fromString(response.getString("request_id")) == requestID &&
                response.getInt("signal_device_id") == 1
        )
        val device = UUID.fromString(response.getString("device_id"))
        val registration = response.getInt("registration_id")
        require(registration in 1..16380)
        val identityBytes = bytes(response, "identity_key", 33)
        val signed = response.getJSONObject("signed")
        val sid = signed.getInt("id")
        val signedKeyBytes = bytes(signed, "key", 33)
        val signedSigBytes = bytes(signed, "signature", 64)
        require(sid > 0)

        val one = response.optJSONObject("one_time")
        val bundle: PreKeyBundle
        val digest = MessageDigest.getInstance("SHA-256")
        if (one != null) {
            val kid = one.getInt("id")
            require(kid > 0)
            val ecKeyBytes = bytes(one, "ec_key", 33)
            val kemKeyBytes = bytes(one, "key", 1569)
            val kemSigBytes = bytes(one, "signature", 64)
            bundle =
                PreKeyBundle(
                    registration,
                    1,
                    kid,
                    ECPublicKey(ecKeyBytes),
                    sid,
                    ECPublicKey(signedKeyBytes),
                    signedSigBytes,
                    IdentityKey(identityBytes),
                    kid,
                    KEMPublicKey(kemKeyBytes),
                    kemSigBytes,
                )
            // Digest semantic fields, not JSON property order. Persist alongside the
            // resulting ratchet so a delayed HTTP retry cannot reset its session.
            digest.update("$peer/$device/$registration/$sid/$kid/".toByteArray())
            listOf(
                    identityBytes,
                    signedKeyBytes,
                    signedSigBytes,
                    ecKeyBytes,
                    kemKeyBytes,
                    kemSigBytes,
                )
                .forEach(digest::update)
            require(bundle.identityKey.publicKey.verifySignature(signedKeyBytes, signedSigBytes))
            require(bundle.identityKey.publicKey.verifySignature(kemKeyBytes, kemSigBytes))
        } else {
            val oneTimeValue = response.opt("one_time")
            require(
                oneTimeValue == null || oneTimeValue == false || oneTimeValue == JSONObject.NULL
            ) {
                "Invalid one_time field in prekey claim response"
            }
            val lastResort =
                requireNotNull(response.optJSONObject("last_resort_kem")) {
                    "Missing one_time or last_resort_kem prekey bundle"
                }
            val lrId = lastResort.getInt("key_id")
            require(lrId > 0)
            val lrPubBytes = bytes(lastResort, "public_key", 1569)
            val lrSigBytes = bytes(lastResort, "signature", 64)
            bundle =
                PreKeyBundle(
                    registration,
                    1,
                    PreKeyBundle.NULL_PRE_KEY_ID,
                    null,
                    sid,
                    ECPublicKey(signedKeyBytes),
                    signedSigBytes,
                    IdentityKey(identityBytes),
                    lrId,
                    KEMPublicKey(lrPubBytes),
                    lrSigBytes,
                )
            digest.update("$peer/$device/$registration/$sid/lr:$lrId/".toByteArray())
            listOf(identityBytes, signedKeyBytes, signedSigBytes, lrPubBytes, lrSigBytes)
                .forEach(digest::update)
            require(bundle.identityKey.publicKey.verifySignature(signedKeyBytes, signedSigBytes))
            require(bundle.identityKey.publicKey.verifySignature(lrPubBytes, lrSigBytes))
        }
        val fingerprint = digest.digest()
        return Parsed(device, bundle, fingerprint)
    }

    fun establish(peer: UUID, requestID: UUID, response: JSONObject): UUID = vault.transaction {
        establishInTransaction(peer, requestID, parse(peer, requestID, response))
    }

    /**
     * Establishes or re-establishes a pairwise Signal session for a group peer from a batch key
     * claim (`POST /v1/groups/{id}/keys/claim`), supporting both one-time and `last_resort_kem`
     * PQXDH bundles.
     *
     * Explicitly verified contacts always fail closed with [PeerIdentityChanged] on key rotation;
     * in large groups (`> 25`), unverified co-member reinstalls may auto-accept so one peer never
     * stalls the room.
     */
    fun establishGroupPeer(
        peer: UUID,
        requestID: UUID,
        response: JSONObject,
        autoAcceptUnverifiedChange: Boolean = false,
    ): UUID = vault.transaction {
        val parsed = parse(peer, requestID, response)
        val (device, bundle, fingerprint) = parsed
        vault.get("key-claim", requestID.toString())?.let {
            require(it.contentEquals(fingerprint))
            return@transaction device
        }
        val address = SignalProtocolAddress(peer.toString(), 1)
        val existingDevice = vault.get("peer-device", peer.toString())?.toString(Charsets.UTF_8)
        val existingIdentity = store.getIdentity(address)
        val identityMatches = existingIdentity == null || existingIdentity == bundle.identityKey
        val deviceMatches = existingDevice == null || existingDevice == device.toString()
        if (store.containsSession(address) && deviceMatches && identityMatches) {
            vault.put("key-claim", requestID.toString(), fingerprint)
            return@transaction device
        }
        if (!deviceMatches || !identityMatches) {
            val protectedFromAutoAccept =
                isProtectedFromLargeGroupAutoAcceptInTransaction(vault, peer)
            if (protectedFromAutoAccept || !autoAcceptUnverifiedChange) {
                throw PeerIdentityChanged(peer)
            }
            store.deleteSession(address)
            vault.remove("identity", "$peer/1")
            vault.remove("peer-device", peer.toString())
            vault.remove("pending-claim", peer.toString())
            if (existingDevice != null && existingDevice != device.toString()) {
                vault.put("retired-peer-device", "$peer/$existingDevice", byteArrayOf(1))
            }
            val skipSuffix = "/${peer.toString().lowercase(java.util.Locale.ROOT)}"
            vault
                .ids("group-sk-skip")
                .filter { it.endsWith(skipSuffix) }
                .forEach {
                    vault.remove("group-sk-skip", it)
                }
            recordPeerIdentityRecoveredInTransaction(vault, peer, ACCEPTED_UNVERIFIED_MARKER)
        }
        SessionBuilder(store, address, SignalProtocolAddress(vault.account.toString(), 1))
            .process(bundle)
        vault.put("peer-device", peer.toString(), device.toString().toByteArray())
        vault.put("key-claim", requestID.toString(), fingerprint)
        device
    }

    private fun establishInTransaction(peer: UUID, requestID: UUID, parsed: Parsed): UUID {
        val (device, bundle, fingerprint) = parsed
        vault.get("key-claim", requestID.toString())?.let {
            require(it.contentEquals(fingerprint))
            return device
        }
        val address = SignalProtocolAddress(peer.toString(), 1)
        check(!store.containsSession(address)) {
            "A session already exists; do not reset it from the directory"
        }
        vault.get("peer-device", peer.toString())?.let {
            if (it.toString(Charsets.UTF_8) != device.toString()) throw PeerIdentityChanged(peer)
        }
        store.getIdentity(address)?.let {
            if (it != bundle.identityKey) throw PeerIdentityChanged(peer)
        }
        SessionBuilder(store, address, SignalProtocolAddress(vault.account.toString(), 1))
            .process(bundle)
        vault.put("peer-device", peer.toString(), device.toString().toByteArray())
        vault.put("key-claim", requestID.toString(), fingerprint)
        return device
    }

    data class RecoveryPreview(
        val peer: UUID,
        val requestID: UUID,
        val device: UUID,
        val bundleDigest: String,
        val previousDevice: String,
        val previousIdentity: String,
        val number: SecurityNumber,
    )

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    fun previewRecovery(peer: UUID, requestID: UUID, response: JSONObject): RecoveryPreview =
        vault.transaction {
            val parsed = parse(peer, requestID, response)
            require(vault.get("key-claim", requestID.toString()) == null) {
                "This key claim was already used"
            }
            val priorDevice =
                requireNotNull(vault.get("peer-device", peer.toString())).toString(Charsets.UTF_8)
            val priorIdentity =
                requireNotNull(store.getIdentity(SignalProtocolAddress(peer.toString(), 1)))
            require(
                priorDevice != parsed.device.toString() ||
                    priorIdentity != parsed.bundle.identityKey
            ) {
                "Your friend's encryption keys have not changed"
            }
            RecoveryPreview(
                peer,
                requestID,
                parsed.device,
                parsed.fingerprint.hex(),
                priorDevice,
                priorIdentity.serialize().hex(),
                SecurityNumber.make(
                    vault.account,
                    store.identityKeyPair.publicKey,
                    peer,
                    parsed.bundle.identityKey,
                    null,
                ),
            )
        }

    fun confirmRecovery(compared: RecoveryPreview, currentResponse: JSONObject): UUID =
        vault.transaction {
            val peer = compared.peer
            val requestID = compared.requestID
            val parsed = parse(peer, requestID, currentResponse)
            require(
                parsed.device == compared.device &&
                    parsed.fingerprint.hex() == compared.bundleDigest
            )
            require(vault.get("key-claim", requestID.toString()) == null) {
                "This key claim was already used"
            }
            require(
                vault.get("peer-device", peer.toString())?.toString(Charsets.UTF_8) ==
                    compared.previousDevice
            )
            val address = SignalProtocolAddress(peer.toString(), 1)
            require(store.getIdentity(address)?.serialize()?.hex() == compared.previousIdentity)
            val number =
                SecurityNumber.make(
                    vault.account,
                    store.identityKeyPair.publicKey,
                    peer,
                    parsed.bundle.identityKey,
                    null,
                )
            require(
                number.binding == compared.number.binding && number.digits == compared.number.digits
            )
            // No journal, route or global replay receipt is removed. Old sends stay terminal and
            // bound.
            store.deleteSession(address)
            vault.remove("identity", "$peer/1")
            vault.remove("peer-device", peer.toString())
            vault.remove("identity-verification", peer.toString())
            vault.remove("pending-claim", peer.toString())
            val device = establishInTransaction(peer, requestID, parsed)
            if (compared.previousDevice != device.toString())
                vault.put("retired-peer-device", "$peer/${compared.previousDevice}", byteArrayOf(1))
            for (id in vault.ids("pending")) {
                val item = StoredChat.parse(requireNotNull(vault.get("outgoing", id)))
                if (item.envelope.recipient == peer) {
                    if (item.state in setOf("queued", "accepted"))
                        vault.put("outgoing", id, item.copy(state = "failed").encode())
                    vault.remove("pending", id)
                }
            }
            for (id in vault.ids("draft")) {
                val item = DraftChat.parse(requireNotNull(vault.get("draft", id)))
                if (item.recipient == peer && item.state == "queued")
                    vault.put("draft", id, item.copy(state = "cancelled").encode())
            }
            recordPeerIdentityRecoveredInTransaction(vault, peer, ACCEPTED_UNVERIFIED_MARKER)
            device
        }

    fun cachedSenderCertificate(now: Long): SenderCertificate? = vault.transaction {
        cachedSenderCertificateInTransaction(now)
    }

    fun cachedSenderCertificateInTransaction(now: Long): SenderCertificate? {
        val raw = vault.get("sender-cert", "current") ?: return null
        val o = JSONObject(raw.toString(Charsets.UTF_8))
        val expiresMs = o.getLong("expires_ms")
        val idKey = java.util.Base64.getDecoder().decode(o.getString("identity_key"))
        val localIdentity = store.identityKeyPair.publicKey.serialize()
        if (!idKey.contentEquals(localIdentity)) return null
        val hasMonoAnchor =
            o.has("fetched_mono_ms") &&
                !o.isNull("fetched_mono_ms") &&
                o.has("initial_remaining_ms") &&
                !o.isNull("initial_remaining_ms")
        val wallRemaining = expiresMs - now
        val remainingMs =
            if (hasMonoAnchor) {
                val fetchedMono = o.getLong("fetched_mono_ms")
                val initialRemaining = o.getLong("initial_remaining_ms")
                val nowMono = monoClockMs()
                if (nowMono >= fetchedMono) {
                    val monoRemaining = initialRemaining - (nowMono - fetchedMono)
                    minOf(monoRemaining, wallRemaining)
                } else {
                    wallRemaining
                }
            } else {
                wallRemaining
            }
        if (remainingMs <= SENDER_CERT_REFRESH_THRESHOLD_MS) return null
        return SenderCertificate(java.util.Base64.getDecoder().decode(o.getString("certificate")))
    }

    fun saveSenderCertificate(
        bytes: ByteArray,
        expiresMs: Long,
        serverNowMs: Long? = null,
        fetchedAtWallMs: Long = System.currentTimeMillis(),
    ) = vault.transaction {
        val cert = SenderCertificate(bytes)
        val localIdentity = store.identityKeyPair.publicKey.serialize()
        require(
            cert.senderUuid.equals(vault.account.toString(), ignoreCase = true) &&
                cert.senderDeviceId == 1 &&
                cert.key.serialize().contentEquals(localIdentity)
        ) {
            "Sender certificate does not match local identity"
        }
        val anchorWallMs = serverNowMs ?: fetchedAtWallMs
        val initialRemainingMs = expiresMs - anchorWallMs
        val fetchedMonoMs = monoClockMs()
        val enc = java.util.Base64.getEncoder()
        val payloadObj =
            JSONObject()
                .put("certificate", enc.encodeToString(bytes))
                .put("expires_ms", expiresMs)
                .put("identity_key", enc.encodeToString(localIdentity))
                .put("fetched_mono_ms", fetchedMonoMs)
                .put("initial_remaining_ms", initialRemainingMs)
        if (serverNowMs != null) {
            payloadObj.put("server_now_ms", serverNowMs)
        }
        vault.put("sender-cert", "current", payloadObj.toString().toByteArray(Charsets.UTF_8))
    }

    companion object {
        internal const val DEFAULT_PREKEY_BATCH = 50
        internal const val MAX_PREKEY_BATCH = 100
        internal const val MAX_PREKEY_POOL = 500
        internal const val PREKEY_REPLENISH_THRESHOLD = 25
        internal const val LAST_RESORT_KEM_ID_BASE = 1_000_000_000
        internal const val SENDER_CERT_REFRESH_THRESHOLD_MS = 12L * 3_600_000L
        internal const val SIGNED_PREKEY_ROTATION_MS = 7L * 86_400_000L
        internal const val SIGNED_PREKEY_RETAIN_MS = 14L * 86_400_000L

        internal fun defaultMonoClockMs(): Long = runCatching {
            android.os.SystemClock.elapsedRealtime()
        }
            .getOrElse { System.nanoTime() / 1_000_000L }

        /**
         * Persisted under `"identity-change"` after a peer's new keys are auto-accepted in a large
         * group (`> 25`) so payment locks stay hard-armed while allowing a group-only peer's 2nd
         * reinstall to auto-accept until explicit verification clears `"identity-change"`.
         */
        internal val ACCEPTED_UNVERIFIED_MARKER: ByteArray = byteArrayOf(2)

        internal fun hasUnreviewedIdentityChangeInTransaction(
            vault: VaultStore,
            peer: UUID,
        ): Boolean {
            val marker = vault.get("identity-change", peer.toString()) ?: return false
            return !marker.contentEquals(ACCEPTED_UNVERIFIED_MARKER)
        }

        /**
         * Returns true when [peer] MUST NEVER be silently auto-accepted during a large-group (`>
         * 25`) key claim or SKDM device swap: explicitly verified contacts, any peer with an
         * existing 1:1 thread or conversation history, accepted/invited message requests, or active
         * unreviewed `identity-change` / `pending-recovery` / `peer-recovery-needed` safety locks.
         */
        internal fun isProtectedFromLargeGroupAutoAcceptInTransaction(
            vault: VaultStore,
            peer: UUID,
        ): Boolean {
            val peerKey = peer.toString()
            return vault.get("identity-verification", peerKey) != null ||
                vault.get("thread", peerKey) != null ||
                vault.pageIDs("history", "$peerKey/", null, 1).isNotEmpty() ||
                vault.get("accepted-peer", peerKey) != null ||
                vault.get("peer-has-outgoing", peerKey) != null ||
                vault.get("invited-thread", peerKey) != null ||
                hasUnreviewedIdentityChangeInTransaction(vault, peer) ||
                vault.get("pending-recovery", peerKey) != null ||
                vault.get("peer-recovery-needed", peerKey) != null
        }

        internal fun recordPeerIdentityRecoveredInTransaction(vault: VaultStore, peer: UUID) =
            recordPeerIdentityRecoveredInTransaction(vault, peer, byteArrayOf(1))

        internal fun recordPeerIdentityRecoveredInTransaction(
            vault: VaultStore,
            peer: UUID,
            identityChangeMarker: ByteArray,
        ) {
            vault.remove("pending-recovery", peer.toString())
            vault.remove("peer-recovery-needed", peer.toString())
            val skipSuffix = "/${peer.toString().lowercase(java.util.Locale.ROOT)}"
            vault
                .ids("group-sk-skip")
                .filter { it.endsWith(skipSuffix) }
                .forEach {
                    vault.remove("group-sk-skip", it)
                }
            PeerPaymentProfileStore.markIdentityChangeInTransaction(
                vault,
                peer,
                identityChangeMarker,
            )
        }
    }
}
