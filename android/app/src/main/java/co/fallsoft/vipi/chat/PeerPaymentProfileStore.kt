package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject

/*
 * PeerPaymentProfileStore — zero-knowledge encrypted local storage and E2EE piggyback coordinator
 * for optional payment handles (`payment_profile`) and 1:1 `payment_request` cards.
 *
 * Ownership: Stores local own config (`kind = "own-payment-profile"`), received peer profiles
 * (`kind = "peer-payment-profile"`), and per-device delivery tracking (`kind = "sent-payment-profile"`)
 * inside VaultStore with zero server Postgres state.
 * Security/failure invariants:
 * - Three-tier visibility scope: OFF (default) / ON_SPLIT_ONLY / TRUSTED_CONTACTS.
 * - Strictly gated OFF on unaccepted Message Requests (`!isTrusted`), blocked peers, and peers
 *   with unverified identity changes (`identity-change` / `peer-recovery-needed`).
 * - Never transmits raw payment URLs; validates every handle through PaymentHandleValidator.
 * - Clearing rails or lowering scope emits revision-bumped tombstones (`"rails": []`) only to
 *   peer devices that previously received an active profile.
 */
internal object PeerPaymentProfileStore {
    const val KIND_OWN = "own-payment-profile"
    const val ID_OWN_CONFIG = "config"
    const val KIND_PEER = "peer-payment-profile"
    const val KIND_SENT = "sent-payment-profile"
    const val KIND_IDENTITY_CHANGE = "identity-change"
    private const val MAX_WIRED_PAYLOAD_BYTES = 62_000
    internal const val TOMBSTONE_RETENTION_MS = MessageJournal.TTL
    private val globalPurgeEpoch = AtomicLong(0L)

    data class OwnPaymentProfileConfig(
        val scope: PaymentProfileScope = PaymentProfileScope.OFF,
        val defaultCurrency: String = "USD",
        val rails: List<PaymentRail> = emptyList(),
        val revision: Long = 0L,
    )

    private data class StoredPeerProfile(
        val profile: PeerPaymentProfile,
        val receivedAtMs: Long,
    )

    private data class SentRecord(val fingerprint: String, val revision: Long)

    fun currentPurgeEpoch(): Long = globalPurgeEpoch.get()

    fun bumpGlobalPurgeEpoch() {
        globalPurgeEpoch.incrementAndGet()
    }

    fun peerKey(peer: UUID): String = "peer:$peer"

    fun deliveredKey(ref: ConversationRef, peer: UUID, device: String): String =
        "delivered:${ref.storageKey}:$peer:$device"

    fun outgoingKey(messageId: UUID): String = "outgoing:$messageId"

    fun toJson(profile: PeerPaymentProfile): JSONObject = JSONObject(profile.encodeJson())

    fun parseJson(raw: Any?): PeerPaymentProfile? {
        val jsonStr =
            when (raw) {
                is JSONObject -> raw.toString()
                is String -> raw
                else -> return null
            }
        return PeerPaymentProfile.parseJson(jsonStr)
    }

    fun paymentRequestToJson(request: PaymentRequestPayload): JSONObject =
        JSONObject(request.encodeJson())

    fun parsePaymentRequestJson(raw: Any?): PaymentRequestPayload? {
        val jsonStr =
            when (raw) {
                is JSONObject -> raw.toString()
                is String -> raw
                else -> return null
            }
        return PaymentRequestPayload.parseJson(jsonStr)
    }

    /**
     * Identity-Change Safety Lock: true if peer has unverified identity-change or recovery state.
     */
    fun hasUnverifiedIdentityChange(vault: VaultStore, peer: UUID): Boolean = vault.transaction {
        hasUnverifiedIdentityChangeInTransaction(vault, peer)
    }

    fun hasUnverifiedIdentityChangeInTransaction(vault: VaultStore, peer: UUID): Boolean {
        val key = peer.toString()
        return vault.get(KIND_IDENTITY_CHANGE, key) != null ||
            vault.get("peer-recovery-needed", key) != null
    }

    /**
     * Verifies canonical case-insensitive UUID match between a `payment_request`'s `creditorId` and
     * the authenticated sender (`peer` for incoming cards, `accountId` for outgoing cards), plus
     * structural payload invariants matching iOS `I11a`.
     */
    fun isAuthorizedPaymentRequest(
        request: PaymentRequestPayload,
        outgoing: Boolean,
        peer: UUID,
        accountId: UUID,
    ): Boolean {
        if (request.version != PaymentRequestPayload.VERSION) return false
        if (request.amountMinor !in 1L..PaymentRequestPayload.MAX_AMOUNT_MINOR) return false
        if (PaymentHandleValidator.validateCurrency(request.currency) == null) return false
        if (request.title.isBlank()) return false
        val splitUuid = parseCanonicalUuid(request.splitId) ?: return false
        val groupId = request.groupId
        if (groupId != null && parseCanonicalUuid(groupId) == null) {
            return false
        }
        val creditorUuid = parseCanonicalUuid(request.creditorId) ?: return false
        val expectedCreditor = if (outgoing) accountId else peer
        return splitUuid.toString().isNotEmpty() && creditorUuid == expectedCreditor
    }

    fun markIdentityChangeInTransaction(vault: VaultStore, peer: UUID) {
        markIdentityChangeInTransaction(vault, peer, byteArrayOf(1))
    }

    fun markIdentityChangeInTransaction(vault: VaultStore, peer: UUID, marker: ByteArray) {
        val key = peer.toString()
        val existing = vault.get(KIND_IDENTITY_CHANGE, key)
        if (
            existing != null &&
                existing.contentEquals(byteArrayOf(1)) &&
                !marker.contentEquals(existing)
        ) {
            return
        }
        vault.put(KIND_IDENTITY_CHANGE, key, marker.copyOf())
    }

    fun clearIdentityChangeInTransaction(vault: VaultStore, peer: UUID) {
        vault.remove(KIND_IDENTITY_CHANGE, peer.toString())
    }

    fun readOwnConfig(vault: VaultStore): OwnPaymentProfileConfig = vault.transaction {
        readOwnConfigInTransaction(vault)
    }

    fun saveOwnConfig(
        vault: VaultStore,
        scope: PaymentProfileScope,
        defaultCurrency: String,
        rails: List<PaymentRail>,
        nowMs: Long = System.currentTimeMillis(),
    ): OwnPaymentProfileConfig = vault.transaction {
        val existing = readOwnConfigInTransaction(vault)
        val cleanCurrency = PaymentHandleValidator.validateCurrency(defaultCurrency) ?: "USD"
        val cleanRails =
            rails
                .mapNotNull { rail ->
                    val validHandle =
                        PaymentHandleValidator.validateWireHandle(rail.kind, rail.handle)
                            ?: return@mapNotNull null
                    val railCurrency =
                        PaymentHandleValidator.validateCurrency(rail.currency) ?: cleanCurrency
                    rail.copy(handle = validHandle, currency = railCurrency)
                }
                .distinctBy { it.kind to it.handle }
                .take(PeerPaymentProfile.MAX_RAILS)
                .mapIndexed { idx, rail -> rail.copy(priority = idx + 1) }
        val nextRev = maxOf(existing.revision + 1L, nowMs.coerceAtLeast(1L))
        val updated =
            OwnPaymentProfileConfig(
                scope = scope,
                defaultCurrency = cleanCurrency,
                rails = cleanRails,
                revision = nextRev,
            )
        writeOwnConfigInTransaction(vault, updated)
        purgeExpiredTombstonesInTransaction(vault, nowMs)
        updated
    }

    fun clearOwnRails(
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
    ): OwnPaymentProfileConfig = vault.transaction {
        val existing = readOwnConfigInTransaction(vault)
        val nextRev = maxOf(existing.revision + 1L, nowMs.coerceAtLeast(1L))
        val cleared = existing.copy(rails = emptyList(), revision = nextRev)
        writeOwnConfigInTransaction(vault, cleared)
        cleared
    }

    /** Returns own validated rails eligible for embedding inside an outbound split / payment DM. */
    fun railsForOutboundSplit(vault: VaultStore): List<PaymentRail> = vault.transaction {
        val cfg = readOwnConfigInTransaction(vault)
        if (cfg.scope == PaymentProfileScope.OFF) emptyList() else cfg.rails
    }

    /** Computes the passive E2EE piggyback payload for `TRUSTED_CONTACTS` (or tombstone). */
    fun effectivePassiveWireProfileInTransaction(vault: VaultStore): PeerPaymentProfile? {
        val cfg = readOwnConfigInTransaction(vault)
        if (cfg.revision <= 0L) return null
        val passiveRails =
            if (cfg.scope == PaymentProfileScope.TRUSTED_CONTACTS) {
                // Passive piggyback shares linkable rails only; PII copy-only rails stay on splits.
                cfg.rails.filter { !it.kind.isPiiCopyOnly }
            } else {
                emptyList()
            }
        return PeerPaymentProfile(
            version = PeerPaymentProfile.VERSION,
            revision = cfg.revision,
            defaultCurrency = cfg.defaultCurrency,
            rails = passiveRails,
        )
    }

    fun attachIfNeededInTransaction(
        vault: VaultStore,
        payload: JSONObject,
        ref: ConversationRef,
        peer: UUID,
        peerDevice: String?,
        messageId: UUID,
        nowMs: Long = System.currentTimeMillis(),
        maxPayloadBytes: Int = MAX_WIRED_PAYLOAD_BYTES,
    ) {
        if (peer == vault.account) return
        if (ref is ConversationRef.Direct && ref.peer != peer) return
        if (vault.get("blocked", peer.toString()) != null) return
        if (hasUnverifiedIdentityChangeInTransaction(vault, peer)) return
        if (ref is ConversationRef.Direct && !MessageRequests.isTrustedInTransaction(vault, peer)) {
            return
        }
        val device = peerDevice?.takeIf { it.isNotBlank() } ?: return
        val current = effectivePassiveWireProfileInTransaction(vault) ?: return
        val contact = "${ref.storageKey}:$peer:$device"
        val delivered = readSentInTransaction(vault, deliveredKey(ref, peer, device))
        val hasConflict = hasConflictingInflightInTransaction(vault, contact, current.fingerprint)

        // Never emit a cleared tombstone to a peer device that never received an active profile.
        if (current.isCleared && delivered == null && !hasConflict) return
        if (delivered != null && delivered.fingerprint == current.fingerprint && !hasConflict) {
            return
        }

        payload.put(PeerPaymentProfile.FIELD_NAME, toJson(current))
        if (payload.toString().toByteArray(Charsets.UTF_8).size > maxPayloadBytes) {
            payload.remove(PeerPaymentProfile.FIELD_NAME)
            return
        }
        vault.put(
            KIND_SENT,
            outgoingKey(messageId),
            JSONObject()
                .put("ref", ref.storageKey)
                .put("peer", peer.toString())
                .put("device", device)
                .put("contact", contact)
                .put("fingerprint", current.fingerprint)
                .put("revision", current.revision)
                .put("cleared", current.isCleared)
                .put("sent_at", nowMs)
                .toString()
                .toByteArray(Charsets.UTF_8),
        )
    }

    fun recordOutgoingStatusInTransaction(
        vault: VaultStore,
        messageId: UUID,
        status: String,
        acceptOnAccepted: Boolean = false,
    ) {
        if (!acceptOnAccepted && status == "accepted") return
        val outKey = outgoingKey(messageId)
        val raw = vault.get(KIND_SENT, outKey) ?: return
        val confirmed =
            status == "delivered" || status == "read" || (acceptOnAccepted && status == "accepted")
        if (confirmed) {
            runCatching { JSONObject(raw.toString(Charsets.UTF_8)) }
                .getOrNull()
                ?.let { data ->
                    val contact = data.optString("contact")
                    val fingerprint = data.optString("fingerprint")
                    val revision = data.optLong("revision", 0L)
                    val cleared = data.optBoolean("cleared", false)
                    if (contact.isNotEmpty() && fingerprint.isNotEmpty() && revision > 0L) {
                        val dKey = "delivered:$contact"
                        val existing = readSentInTransaction(vault, dKey)
                        if (existing == null || revision >= existing.revision) {
                            if (cleared) {
                                vault.remove(KIND_SENT, dKey)
                            } else {
                                vault.put(
                                    KIND_SENT,
                                    dKey,
                                    JSONObject()
                                        .put("fingerprint", fingerprint)
                                        .put("revision", revision)
                                        .toString()
                                        .toByteArray(Charsets.UTF_8),
                                )
                            }
                        }
                    }
                }
        }
        vault.remove(KIND_SENT, outKey)
    }

    fun receivePeerInTransaction(
        vault: VaultStore,
        peer: UUID,
        raw: Any?,
        nowMs: Long = System.currentTimeMillis(),
        requireDirectTrust: Boolean = true,
    ) {
        if (peer == vault.account) return
        if (vault.get("blocked", peer.toString()) != null) return
        if (hasUnverifiedIdentityChangeInTransaction(vault, peer)) return
        if (requireDirectTrust && !MessageRequests.isTrustedInTransaction(vault, peer)) return
        val rawIncoming = parseJson(raw) ?: return
        val maxRevision = CollabHlc.maxAllowedEpochMs(nowMs)
        val incoming =
            if (rawIncoming.revision > maxRevision) {
                rawIncoming.copy(revision = maxRevision)
            } else {
                rawIncoming
            }
        val key = peerKey(peer)
        val existing = readPeerRecordInTransaction(vault, peer)
        if (existing != null && incoming.revision <= existing.profile.revision) return
        val storedJson = toJson(incoming).put("received_at", nowMs.coerceAtLeast(0L))
        vault.put(KIND_PEER, key, storedJson.toString().toByteArray(Charsets.UTF_8))
        purgeExpiredTombstonesInTransaction(vault, nowMs)
    }

    fun peerProfile(
        vault: VaultStore,
        peer: UUID,
        requireDirectTrust: Boolean = true,
    ): PeerPaymentProfile? = vault.transaction {
        peerProfileInTransaction(vault, peer, requireDirectTrust)
    }

    fun peerProfileInTransaction(
        vault: VaultStore,
        peer: UUID,
        requireDirectTrust: Boolean = true,
    ): PeerPaymentProfile? {
        if (peer == vault.account) return null
        if (vault.get("blocked", peer.toString()) != null) return null
        if (hasUnverifiedIdentityChangeInTransaction(vault, peer)) return null
        if (requireDirectTrust && !MessageRequests.isTrustedInTransaction(vault, peer)) return null
        return readPeerRecordInTransaction(vault, peer)?.profile?.takeIf { !it.isCleared }
    }

    fun purgeExpiredTombstonesInTransaction(
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
        retentionMs: Long = TOMBSTONE_RETENTION_MS,
    ): Int {
        var removed = 0
        for (id in vault.ids(KIND_PEER)) {
            val bytes = vault.get(KIND_PEER, id) ?: continue
            val obj =
                runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: continue
            val parsed = parseJson(obj)
            if (parsed == null) {
                vault.remove(KIND_PEER, id)
                removed++
                continue
            }
            if (parsed.isCleared) {
                val receivedAt = obj.optLong("received_at", 0L)
                if (receivedAt <= 0L || nowMs - receivedAt >= retentionMs) {
                    vault.remove(KIND_PEER, id)
                    removed++
                }
            }
        }
        return removed
    }

    fun wipeDirectInTransaction(vault: VaultStore, peer: UUID) {
        wipeDirectBatchInTransaction(vault, setOf(peer))
    }

    fun wipeDirectBatchInTransaction(vault: VaultStore, peers: Set<UUID>) {
        if (peers.isEmpty()) return
        val peerStrs = peers.mapTo(HashSet()) { it.toString() }
        val directRefs = peers.mapTo(HashSet()) { ConversationRef.Direct(it).storageKey }
        val deliveredPrefixes = directRefs.map { "delivered:$it:" }
        for (peer in peers) vault.remove(KIND_PEER, peerKey(peer))
        for (id in vault.ids(KIND_SENT)) {
            if (deliveredPrefixes.any { id.startsWith(it) }) {
                vault.remove(KIND_SENT, id)
            } else if (id.startsWith("outgoing:")) {
                val obj =
                    vault.get(KIND_SENT, id)?.let {
                        runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                    }
                val ref = obj?.optString("ref")
                val recordedPeer = obj?.optString("peer")
                if (
                    (ref != null && ref in directRefs) ||
                        (recordedPeer != null && recordedPeer in peerStrs)
                ) {
                    vault.remove(KIND_SENT, id)
                }
            }
        }
    }

    fun wipeGroupInTransaction(vault: VaultStore, groupId: UUID) {
        val groupRef = ConversationRef.Group(groupId).storageKey
        val deliveredPrefix = "delivered:$groupRef:"
        for (id in vault.ids(KIND_SENT)) {
            if (id.startsWith(deliveredPrefix)) {
                vault.remove(KIND_SENT, id)
            } else if (id.startsWith("outgoing:")) {
                val obj =
                    vault.get(KIND_SENT, id)?.let {
                        runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                    }
                if (obj?.optString("ref") == groupRef) {
                    vault.remove(KIND_SENT, id)
                }
            }
        }
    }

    fun wipePeerEverywhereInTransaction(vault: VaultStore, peer: UUID) {
        wipePeersEverywhereBatchInTransaction(vault, setOf(peer))
    }

    fun wipePeersEverywhereBatchInTransaction(vault: VaultStore, peers: Set<UUID>) {
        if (peers.isEmpty()) return
        val peerStrs = peers.mapTo(HashSet()) { it.toString() }
        val directRefs = peers.mapTo(HashSet()) { ConversationRef.Direct(it).storageKey }
        val deliveredDirectPrefixes = directRefs.map { "delivered:$it:" }
        for (peer in peers) vault.remove(KIND_PEER, peerKey(peer))
        for (id in vault.ids(KIND_SENT)) {
            val matchesDirect = deliveredDirectPrefixes.any { id.startsWith(it) }
            val matchesGroup = id.startsWith("delivered:group:") && peerStrs.any { ":$it:" in id }
            if (matchesDirect || matchesGroup) {
                vault.remove(KIND_SENT, id)
            } else if (id.startsWith("outgoing:")) {
                val recordedPeer =
                    vault
                        .get(KIND_SENT, id)
                        ?.let {
                            runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                        }
                        ?.optString("peer")
                if (recordedPeer != null && recordedPeer in peerStrs) vault.remove(KIND_SENT, id)
            }
        }
    }

    private fun readOwnConfigInTransaction(vault: VaultStore): OwnPaymentProfileConfig {
        val bytes = vault.get(KIND_OWN, ID_OWN_CONFIG) ?: return OwnPaymentProfileConfig()
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull()
                ?: return OwnPaymentProfileConfig()
        val scope = PaymentProfileScope.fromWire(obj.optString("scope")) ?: PaymentProfileScope.OFF
        val currency =
            PaymentHandleValidator.validateCurrency(obj.optString("default_currency")) ?: "USD"
        val revision = obj.optLong("revision", 0L)
        val rawRails = obj.optJSONArray("rails")
        val rails = ArrayList<PaymentRail>()
        if (rawRails != null) {
            for (i in 0 until rawRails.length()) {
                val r = rawRails.optJSONObject(i) ?: continue
                val kind = PaymentRailKind.fromWire(r.optString("kind")) ?: continue
                val handle =
                    PaymentHandleValidator.validateWireHandle(kind, r.optString("handle"))
                        ?: continue
                val rCurrency =
                    PaymentHandleValidator.validateCurrency(r.optString("currency")) ?: currency
                val priority = r.optInt("priority", rails.size + 1).coerceIn(1, 100)
                rails.add(PaymentRail(kind, handle, rCurrency, priority))
            }
        }
        return OwnPaymentProfileConfig(
            scope = scope,
            defaultCurrency = currency,
            rails = rails.sortedBy { it.priority },
            revision = revision,
        )
    }

    private fun writeOwnConfigInTransaction(vault: VaultStore, config: OwnPaymentProfileConfig) {
        val railsArr = JSONArray()
        for (rail in config.rails) {
            railsArr.put(
                JSONObject()
                    .put("kind", rail.kind.wire)
                    .put("handle", rail.handle)
                    .put("currency", rail.currency)
                    .put("priority", rail.priority)
            )
        }
        val json =
            JSONObject()
                .put("version", PeerPaymentProfile.VERSION)
                .put("scope", config.scope.wire)
                .put("default_currency", config.defaultCurrency)
                .put("revision", config.revision)
                .put("rails", railsArr)
        vault.put(KIND_OWN, ID_OWN_CONFIG, json.toString().toByteArray(Charsets.UTF_8))
    }

    private fun readPeerRecordInTransaction(vault: VaultStore, peer: UUID): StoredPeerProfile? {
        val bytes = vault.get(KIND_PEER, peerKey(peer)) ?: return null
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val profile = parseJson(obj) ?: return null
        return StoredPeerProfile(profile = profile, receivedAtMs = obj.optLong("received_at", 0L))
    }

    private fun readSentInTransaction(vault: VaultStore, key: String): SentRecord? {
        val bytes = vault.get(KIND_SENT, key) ?: return null
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val fp = obj.optString("fingerprint").takeIf { it.isNotEmpty() } ?: return null
        val rev = obj.optLong("revision", 0L).takeIf { it > 0L } ?: return null
        return SentRecord(fp, rev)
    }

    private fun hasConflictingInflightInTransaction(
        vault: VaultStore,
        contact: String,
        currentFingerprint: String,
    ): Boolean {
        for (id in vault.ids(KIND_SENT)) {
            if (!id.startsWith("outgoing:")) continue
            val obj =
                vault.get(KIND_SENT, id)?.let {
                    runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                } ?: continue
            if (
                obj.optString("contact") == contact &&
                    obj.optString("fingerprint") != currentFingerprint
            ) {
                return true
            }
        }
        return false
    }
}
