package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import java.time.ZoneId
import java.util.UUID
import org.json.JSONObject

/*
 * PeerTimezoneStore — encrypted local vault storage and E2EE 1:1 piggyback coordinator for
 * cross-timezone "Local Time Whisper" hints (`timezone_hint`).
 *
 * Ownership: Stores local sharing preference (`kind = "local"`, `id = "timezone-hint-global"`),
 * peer timezone hints (`kind = "peer-timezone-hint"`), and per-device delivery tracking
 * (`kind = "sent-timezone-hint"`) inside VaultStore with zero server Postgres state.
 * Security/failure invariants: Strictly gated OFF on unaccepted Message Requests (`!isTrusted`),
 * blocked peers, and peers needing identity recovery; opt-out emits a revision-bumped
 * `{"version":1,"revision":<epoch_ms>,"tz":null}` tombstone and purges sent/expired tombstones.
 */
internal object PeerTimezoneStore {
    const val KIND_LOCAL = "local"
    const val ID_GLOBAL = "timezone-hint-global"
    const val KIND_PEER = "peer-timezone-hint"
    const val KIND_SENT = "sent-timezone-hint"
    private const val MAX_WIRED_PAYLOAD_BYTES = 62_000
    internal const val TOMBSTONE_RETENTION_MS = MessageJournal.TTL

    private data class GlobalConfig(
        val sharingEnabled: Boolean,
        val tz: String?,
        val revision: Long,
    )

    private data class StoredPeerRecord(
        val hint: PeerTimezoneHint,
        val receivedAtMs: Long,
    )

    private data class SentRecord(val fingerprint: String, val revision: Long)

    fun peerKey(peer: UUID): String = "direct:$peer"

    fun deliveredKey(peer: UUID, device: String): String = "delivered:direct:$peer:$device"

    fun outgoingKey(messageId: UUID): String = "outgoing:$messageId"

    fun toJson(hint: PeerTimezoneHint): JSONObject =
        JSONObject()
            .put("version", hint.version)
            .put("revision", hint.revision)
            .put("tz", hint.tz ?: JSONObject.NULL)

    fun parseJson(raw: Any?): PeerTimezoneHint? {
        val obj = raw as? JSONObject ?: return null
        val versionVal = obj.opt("version") ?: return null
        val version =
            when (versionVal) {
                is Int -> versionVal.toLong()
                is Long -> versionVal
                else -> return null
            }
        val revVal = obj.opt("revision") ?: return null
        val revision =
            when (revVal) {
                is Int -> revVal.toLong()
                is Long -> revVal
                else -> return null
            }
        val hasTz = obj.has("tz")
        val tzIsNull = !hasTz || obj.isNull("tz")
        val tzString = if (tzIsNull) null else (obj.opt("tz") as? String ?: return null)
        return PeerTimezoneHint.fromRawFields(
            version = version,
            revision = revision,
            hasTzField = hasTz,
            tzIsNull = tzIsNull,
            tzString = tzString,
        )
    }

    /** Default ON when no local preference record has been written yet. */
    fun isSharingEnabled(vault: VaultStore): Boolean = vault.transaction {
        readGlobalInTransaction(vault)?.sharingEnabled ?: true
    }

    fun setSharingEnabled(
        vault: VaultStore,
        enabled: Boolean,
        now: Long = System.currentTimeMillis(),
        currentZoneId: String = ZoneId.systemDefault().id,
    ) = vault.transaction {
        val current = readGlobalInTransaction(vault)
        val nextRev = maxOf((current?.revision ?: 0L) + 1L, now.coerceAtLeast(1L))
        val cleanTz = if (enabled) PeerTimezoneHint.normalizeZoneId(currentZoneId) else null
        writeGlobalInTransaction(
            vault,
            GlobalConfig(sharingEnabled = enabled, tz = cleanTz, revision = nextRev),
        )
        purgeExpiredTombstonesInTransaction(vault, now)
    }

    fun effectiveLocalHint(
        vault: VaultStore,
        currentZoneId: String = ZoneId.systemDefault().id,
        now: Long = System.currentTimeMillis(),
    ): PeerTimezoneHint? = vault.transaction {
        effectiveLocalHintInTransaction(vault, currentZoneId, now)
    }

    fun effectiveLocalHintInTransaction(
        vault: VaultStore,
        currentZoneId: String = ZoneId.systemDefault().id,
        now: Long = System.currentTimeMillis(),
    ): PeerTimezoneHint? {
        val existing = readGlobalInTransaction(vault)
        if (existing != null && !existing.sharingEnabled) {
            val rev = maxOf(existing.revision, 1L)
            return PeerTimezoneHint(version = PeerTimezoneHint.VERSION, revision = rev, tz = null)
        }
        val cleanZone = PeerTimezoneHint.normalizeZoneId(currentZoneId) ?: return null
        val revision =
            if (existing != null && existing.tz == cleanZone && existing.revision > 0L) {
                existing.revision
            } else {
                val nextRev = maxOf((existing?.revision ?: 0L) + 1L, now.coerceAtLeast(1L))
                writeGlobalInTransaction(
                    vault,
                    GlobalConfig(sharingEnabled = true, tz = cleanZone, revision = nextRev),
                )
                nextRev
            }
        return PeerTimezoneHint(
            version = PeerTimezoneHint.VERSION,
            revision = revision,
            tz = cleanZone,
        )
    }

    fun attachIfNeededInTransaction(
        vault: VaultStore,
        payload: JSONObject,
        peer: UUID,
        peerDevice: String?,
        messageId: UUID,
        currentZoneId: String = ZoneId.systemDefault().id,
        now: Long = System.currentTimeMillis(),
        maxPayloadBytes: Int = MAX_WIRED_PAYLOAD_BYTES,
    ) {
        if (peer == vault.account) return
        if (vault.get("blocked", peer.toString()) != null) return
        if (vault.get("peer-recovery-needed", peer.toString()) != null) return
        if (!MessageRequests.isTrustedInTransaction(vault, peer)) return
        val device = peerDevice?.takeIf { it.isNotBlank() } ?: return
        val current = effectiveLocalHintInTransaction(vault, currentZoneId, now) ?: return
        val contact = "direct:$peer:$device"
        val delivered = readSentInTransaction(vault, deliveredKey(peer, device))
        val hasConflict = hasConflictingInflightInTransaction(vault, contact, current.fingerprint)

        // Never transmit a tombstone to a peer device that never received an active timezone hint.
        if (current.isCleared && delivered == null && !hasConflict) return
        if (delivered != null && delivered.fingerprint == current.fingerprint && !hasConflict)
            return

        payload.put(PeerTimezoneHint.FIELD_NAME, toJson(current))
        if (payload.toString().toByteArray(Charsets.UTF_8).size > maxPayloadBytes) {
            payload.remove(PeerTimezoneHint.FIELD_NAME)
            return
        }
        vault.put(
            KIND_SENT,
            outgoingKey(messageId),
            JSONObject()
                .put("peer", peer.toString())
                .put("device", device)
                .put("contact", contact)
                .put("fingerprint", current.fingerprint)
                .put("revision", current.revision)
                .toString()
                .toByteArray(Charsets.UTF_8),
        )
    }

    fun recordOutgoingStatusInTransaction(
        vault: VaultStore,
        messageId: UUID,
        status: String,
    ) {
        if (status == "accepted") return
        val outKey = outgoingKey(messageId)
        val raw = vault.get(KIND_SENT, outKey) ?: return
        val confirmed = status == "delivered" || status == "read"
        if (confirmed) {
            runCatching { JSONObject(raw.toString(Charsets.UTF_8)) }
                .getOrNull()
                ?.let { data ->
                    val contact = data.optString("contact")
                    val fingerprint = data.optString("fingerprint")
                    val revision = data.optLong("revision", 0L)
                    if (contact.isNotEmpty() && fingerprint.isNotEmpty() && revision > 0L) {
                        val dKey = "delivered:$contact"
                        val existing = readSentInTransaction(vault, dKey)
                        if (existing == null || revision >= existing.revision) {
                            if (fingerprint == "off") {
                                // Opt-out tombstone confirmed delivered — purge tracking row
                                // cleanly.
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
        now: Long = System.currentTimeMillis(),
    ) {
        if (peer == vault.account) return
        if (vault.get("blocked", peer.toString()) != null) return
        if (vault.get("peer-recovery-needed", peer.toString()) != null) return
        if (!MessageRequests.isTrustedInTransaction(vault, peer)) return
        val incoming = parseJson(raw) ?: return
        val key = peerKey(peer)
        val existing = readPeerRecordInTransaction(vault, peer)
        if (existing != null && incoming.revision <= existing.hint.revision) return
        val storedJson = toJson(incoming).put("received_at", now.coerceAtLeast(0L))
        vault.put(KIND_PEER, key, storedJson.toString().toByteArray(Charsets.UTF_8))
        purgeExpiredTombstonesInTransaction(vault, now)
    }

    fun peerTimezone(vault: VaultStore, peer: UUID): PeerTimezoneHint? = vault.transaction {
        peerTimezoneInTransaction(vault, peer)
    }

    fun peerTimezoneInTransaction(vault: VaultStore, peer: UUID): PeerTimezoneHint? {
        if (peer == vault.account) return null
        if (vault.get("blocked", peer.toString()) != null) return null
        if (vault.get("peer-recovery-needed", peer.toString()) != null) return null
        if (!MessageRequests.isTrustedInTransaction(vault, peer)) return null
        return readPeerRecordInTransaction(vault, peer)?.hint?.takeIf { !it.isCleared }
    }

    fun allPeerTimezonesInTransaction(vault: VaultStore): Map<UUID, PeerTimezoneHint> {
        val out = LinkedHashMap<UUID, PeerTimezoneHint>()
        for (rawKey in vault.ids(KIND_PEER)) {
            if (!rawKey.startsWith("direct:")) continue
            val peer =
                runCatching { UUID.fromString(rawKey.removePrefix("direct:")) }.getOrNull()
                    ?: continue
            peerTimezoneInTransaction(vault, peer)?.let { out[peer] = it }
        }
        return out
    }

    /** Purges expired tombstone rows older than [retentionMs] (default 72h relay TTL). */
    fun purgeExpiredTombstonesInTransaction(
        vault: VaultStore,
        now: Long = System.currentTimeMillis(),
        retentionMs: Long = TOMBSTONE_RETENTION_MS,
    ): Int {
        var removed = 0
        for (id in vault.ids(KIND_PEER)) {
            val bytes = vault.get(KIND_PEER, id) ?: continue
            val obj =
                runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: continue
            val hint = parseJson(obj)
            if (hint == null) {
                vault.remove(KIND_PEER, id)
                removed++
                continue
            }
            if (hint.isCleared) {
                val receivedAt = obj.optLong("received_at", 0L)
                if (receivedAt <= 0L || now - receivedAt >= retentionMs) {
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
        val prefixes = peerStrs.map { "delivered:direct:$it:" }
        for (peer in peers) vault.remove(KIND_PEER, peerKey(peer))
        for (id in vault.ids(KIND_SENT)) {
            if (prefixes.any { id.startsWith(it) }) {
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

    fun wipePeerEverywhereInTransaction(vault: VaultStore, peer: UUID) {
        wipeDirectInTransaction(vault, peer)
    }

    private fun readPeerRecordInTransaction(vault: VaultStore, peer: UUID): StoredPeerRecord? {
        val bytes = vault.get(KIND_PEER, peerKey(peer)) ?: return null
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val hint = parseJson(obj) ?: return null
        return StoredPeerRecord(hint = hint, receivedAtMs = obj.optLong("received_at", 0L))
    }

    private fun readGlobalInTransaction(vault: VaultStore): GlobalConfig? {
        val bytes = vault.get(KIND_LOCAL, ID_GLOBAL) ?: return null
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        if (obj.optInt("version") != PeerTimezoneHint.VERSION) return null
        val sharing = obj.optBoolean("sharing_enabled", true)
        val rawTz = if (!obj.has("tz") || obj.isNull("tz")) null else obj.opt("tz") as? String
        val tz = PeerTimezoneHint.normalizeZoneId(rawTz)
        val revision = obj.optLong("revision", 0L)
        return GlobalConfig(sharing, tz, revision)
    }

    private fun writeGlobalInTransaction(vault: VaultStore, config: GlobalConfig) {
        val json =
            JSONObject()
                .put("version", PeerTimezoneHint.VERSION)
                .put("sharing_enabled", config.sharingEnabled)
                .put("tz", config.tz ?: JSONObject.NULL)
                .put("revision", config.revision)
        vault.put(KIND_LOCAL, ID_GLOBAL, json.toString().toByteArray(Charsets.UTF_8))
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

internal fun ChatSession.peerTimezoneHint(peer: UUID): PeerTimezoneHint? {
    revision
    if (
        isGuest ||
            peer in blockedPeers ||
            peer in peersNeedingRecovery ||
            isMessageRequest(peer) ||
            (peer !in acceptedPeers && peer != profile?.id)
    ) {
        return null
    }
    return peerTimezoneHints[peer]
}

internal fun ChatSession.isLocalTimeSharingEnabled(): Boolean {
    revision
    val store = sessionVault ?: return true
    return PeerTimezoneStore.isSharingEnabled(store)
}

internal fun ChatSession.setLocalTimeSharingEnabled(enabled: Boolean) {
    val store = sessionVault ?: return
    PeerTimezoneStore.setSharingEnabled(store, enabled)
    bumpRevision()
}
