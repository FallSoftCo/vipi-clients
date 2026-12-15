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

    fun publication(now: Long, count: Int = 20): JSONObject = vault.transaction {
        require(now >= 0 && count in 0..20)
        vault.get("key-directory", "pending")?.let {
            return@transaction JSONObject(it.toString(Charsets.UTF_8))
        }
        val identity = store.identityKeyPair
        val previousSigned = integer("signed")
        val old = if (previousSigned == 0) null else store.loadSignedPreKey(previousSigned)
        val rotatingSigned = old == null || now - old.timestamp >= SIGNED_PREKEY_ROTATION_MS
        require(count > 0 || rotatingSigned) {
            "Empty one-time prekey publication is only valid during Signed Pre-Key rotation"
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
        val signed = response.getJSONObject("signed")
        val one = response.getJSONObject("one_time")
        val sid = signed.getInt("id")
        val kid = one.getInt("id")
        require(sid > 0 && kid > 0)
        val bundle =
            PreKeyBundle(
                registration,
                1,
                kid,
                ECPublicKey(bytes(one, "ec_key", 33)),
                sid,
                ECPublicKey(bytes(signed, "key", 33)),
                bytes(signed, "signature", 64),
                IdentityKey(bytes(response, "identity_key", 33)),
                kid,
                KEMPublicKey(bytes(one, "key", 1569)),
                bytes(one, "signature", 64),
            )
        // Digest semantic fields, not JSON property order. Persist alongside the
        // resulting ratchet so a delayed HTTP retry cannot reset its session.
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("$peer/$device/$registration/$sid/$kid/".toByteArray())
        listOf(
                bytes(response, "identity_key", 33),
                bytes(signed, "key", 33),
                bytes(signed, "signature", 64),
                bytes(one, "ec_key", 33),
                bytes(one, "key", 1569),
                bytes(one, "signature", 64),
            )
            .forEach(digest::update)
        val fingerprint = digest.digest()
        require(
            bundle.identityKey.publicKey.verifySignature(
                bytes(signed, "key", 33),
                bytes(signed, "signature", 64),
            )
        )
        require(
            bundle.identityKey.publicKey.verifySignature(
                bytes(one, "key", 1569),
                bytes(one, "signature", 64),
            )
        )
        return Parsed(device, bundle, fingerprint)
    }

    fun establish(peer: UUID, requestID: UUID, response: JSONObject): UUID = vault.transaction {
        establishInTransaction(peer, requestID, parse(peer, requestID, response))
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
            recordPeerIdentityRecoveredInTransaction(vault, peer)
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
        val hasServerNow = o.has("server_now_ms") && !o.isNull("server_now_ms")
        val hasMonoAnchor =
            o.has("fetched_mono_ms") &&
                !o.isNull("fetched_mono_ms") &&
                o.has("initial_remaining_ms") &&
                !o.isNull("initial_remaining_ms")
        val remainingMs =
            if (hasMonoAnchor) {
                val fetchedMono = o.getLong("fetched_mono_ms")
                val initialRemaining = o.getLong("initial_remaining_ms")
                val nowMono = monoClockMs()
                if (nowMono >= fetchedMono) {
                    val monoRemaining = initialRemaining - (nowMono - fetchedMono)
                    if (hasServerNow) monoRemaining else minOf(monoRemaining, expiresMs - now)
                } else {
                    expiresMs - now
                }
            } else {
                expiresMs - now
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
        internal const val SENDER_CERT_REFRESH_THRESHOLD_MS = 12L * 3_600_000L
        internal const val SIGNED_PREKEY_ROTATION_MS = 7L * 86_400_000L

        internal fun defaultMonoClockMs(): Long = runCatching {
            android.os.SystemClock.elapsedRealtime()
        }
            .getOrElse { System.nanoTime() / 1_000_000L }

        internal fun recordPeerIdentityRecoveredInTransaction(vault: VaultStore, peer: UUID) {
            vault.remove("pending-recovery", peer.toString())
            vault.remove("peer-recovery-needed", peer.toString())
            PeerPaymentProfileStore.markIdentityChangeInTransaction(vault, peer)
        }
    }
}
