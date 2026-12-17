package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject

/*
 * CallMeStore — encrypted local vault persistence and auto-clearing lifecycle store for 1:1
 * actionable `"Call Me"` pings (`call_me`).
 *
 * Ownership: Stores per-peer active callback records in `VaultStore` under `kind = "call-me-active"`
 * keyed by `<peer_uuid>`, plus anti-spam urgent throttle timestamps under `kind = "call-me-meta"`.
 * Security/failure invariants: Strictly blocked on unaccepted Message Requests (`!isTrusted`),
 * blocked peers, and peers needing identity recovery; automatically clears expired (`now >=
 * expires_at_ms`), cancelled, acknowledged, and call-resolved pings; exposes
 * `resolveOnCallConnected(vault, peerKey)` for Phase 6C WebRTC integration.
 */
internal object CallMeStore {
    const val KIND_ACTIVE = "call-me-active"
    const val KIND_META = "call-me-meta"
    private val globalPurgeEpoch = AtomicLong(0L)

    fun currentPurgeEpoch(): Long = globalPurgeEpoch.get()

    fun bumpGlobalPurgeEpoch() {
        globalPurgeEpoch.incrementAndGet()
    }

    fun toJson(payload: CallMePayload): JSONObject = JSONObject(payload.encodeJson())

    fun parseJson(raw: Any?): CallMePayload? {
        val jsonStr =
            when (raw) {
                is JSONObject -> raw.toString()
                is String -> raw
                else -> return null
            }
        return CallMePayload.parseJson(jsonStr)
    }

    fun canSendUrgent(
        vault: VaultStore,
        peer: UUID,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = vault.transaction { canSendUrgentInTransaction(vault, peer, nowMs) }

    fun canSendUrgentInTransaction(
        vault: VaultStore,
        peer: UUID,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val last =
            vault.get(KIND_META, urgentMetaKey(peer))?.toString(Charsets.UTF_8)?.toLongOrNull()
        return CallMeStateMachine.canSendUrgent(last, nowMs)
    }

    /** Records an incoming 1:1 `call_me` payload. Fails closed on untrusted Message Requests. */
    fun receiveInTransaction(
        vault: VaultStore,
        peer: UUID,
        payload: CallMePayload,
        nowMs: Long = System.currentTimeMillis(),
    ): CallMeRecord? {
        if (peer == vault.account) return null
        if (vault.get("blocked", peer.toString()) != null) return null
        if (PeerPaymentProfileStore.hasUnverifiedIdentityChangeInTransaction(vault, peer))
            return null
        if (!MessageRequests.isTrustedInTransaction(vault, peer)) return null

        val key = peer.toString()
        val current = readRawInTransaction(vault, key)
        val effectivePayload =
            if (payload.action == CallMeAction.REQUEST && payload.urgency == CallMeUrgency.URGENT) {
                val rxKey = rxUrgentMetaKey(peer)
                val lastRx = vault.get(KIND_META, rxKey)?.toString(Charsets.UTF_8)?.toLongOrNull()
                if (lastRx != null && !CallMeStateMachine.canSendUrgent(lastRx, nowMs)) {
                    payload.copy(urgency = CallMeUrgency.CASUAL)
                } else {
                    vault.put(KIND_META, rxKey, nowMs.toString().toByteArray(Charsets.UTF_8))
                    payload
                }
            } else {
                payload
            }
        val reduced =
            CallMeStateMachine.reduce(
                current = current,
                incoming = effectivePayload,
                peerId = key,
                outgoing = false,
                nowMs = nowMs,
            )
        return persistOrClearInTransaction(vault, key, reduced, nowMs)
    }

    /** Records an outgoing 1:1 `call_me` payload and enforces urgent rate-limiting metadata. */
    fun recordOutgoing(
        vault: VaultStore,
        peer: UUID,
        payload: CallMePayload,
        nowMs: Long = System.currentTimeMillis(),
    ): CallMeRecord? = vault.transaction {
        recordOutgoingInTransaction(vault, peer, payload, nowMs)
    }

    fun recordOutgoingInTransaction(
        vault: VaultStore,
        peer: UUID,
        payload: CallMePayload,
        nowMs: Long = System.currentTimeMillis(),
    ): CallMeRecord? {
        if (peer == vault.account) return null
        if (vault.get("blocked", peer.toString()) != null) return null
        if (PeerPaymentProfileStore.hasUnverifiedIdentityChangeInTransaction(vault, peer))
            return null

        if (payload.action == CallMeAction.REQUEST && payload.urgency == CallMeUrgency.URGENT) {
            vault.put(KIND_META, urgentMetaKey(peer), nowMs.toString().toByteArray(Charsets.UTF_8))
        }
        val key = peer.toString()
        val current = readRawInTransaction(vault, key)
        val reduced =
            CallMeStateMachine.reduce(
                current = current,
                incoming = payload,
                peerId = key,
                outgoing = true,
                nowMs = nowMs,
            )
        return persistOrClearInTransaction(vault, key, reduced, nowMs)
    }

    /**
     * Returns the live (active or snoozed) `"Call Me"` record for [peer], automatically pruning
     * expired entries (`nowMs >= expiresAtMs`) and failing closed on untrusted/blocked peers.
     */
    fun activeForPeer(
        vault: VaultStore,
        peer: UUID,
        nowMs: Long = System.currentTimeMillis(),
    ): CallMeRecord? = vault.transaction { activeForPeerInTransaction(vault, peer, nowMs) }

    fun activeForPeerInTransaction(
        vault: VaultStore,
        peer: UUID,
        nowMs: Long = System.currentTimeMillis(),
    ): CallMeRecord? {
        if (peer == vault.account) return null
        val key = peer.toString()
        if (vault.get("blocked", key) != null) return null
        if (PeerPaymentProfileStore.hasUnverifiedIdentityChangeInTransaction(vault, peer))
            return null
        if (!MessageRequests.isTrustedInTransaction(vault, peer)) return null
        val stored = readRawInTransaction(vault, key) ?: return null
        val effective = CallMeStateMachine.effectiveStatus(stored, nowMs)
        if (effective.isTerminal) {
            vault.remove(KIND_ACTIVE, key)
            return null
        }
        return if (effective == stored.status) stored else stored.copy(status = effective)
    }

    /**
     * Returns all active/unexpired `"Call Me"` records keyed by peer UUID, pruning expired rows.
     */
    fun allActive(
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
    ): Map<UUID, CallMeRecord> = vault.transaction {
        val out = LinkedHashMap<UUID, CallMeRecord>()
        for (key in vault.ids(KIND_ACTIVE)) {
            val peer = runCatching { UUID.fromString(key) }.getOrNull()
            if (peer == null) {
                vault.remove(KIND_ACTIVE, key)
                continue
            }
            val record = activeForPeerInTransaction(vault, peer, nowMs)
            if (record != null) out[peer] = record
        }
        out
    }

    /** Snoozes an active incoming `"Call Me"` ping locally for [durationMs] (default 30m). */
    fun snooze(
        vault: VaultStore,
        peer: UUID,
        durationMs: Long = CallMePayload.SNOOZE_DURATION_MS,
        nowMs: Long = System.currentTimeMillis(),
    ): CallMeRecord? = vault.transaction {
        val key = peer.toString()
        val current = activeForPeerInTransaction(vault, peer, nowMs) ?: return@transaction null
        val snoozed = CallMeStateMachine.snooze(current, nowMs, durationMs)
        persistOrClearInTransaction(vault, key, snoozed, nowMs)
    }

    /**
     * Phase 6C WebRTC call hook: automatically resolves and clears any active `"Call Me"` ping for
     * [peerKey] the moment a call connects or a callback is placed.
     */
    fun resolveOnCallConnected(
        vault: VaultStore,
        peerKey: String,
        nowMs: Long = System.currentTimeMillis(),
    ): CallMeRecord? = vault.transaction {
        val current = readRawInTransaction(vault, peerKey) ?: return@transaction null
        val resolved = CallMeStateMachine.resolveOnCallConnected(current, nowMs)
        vault.remove(KIND_ACTIVE, peerKey)
        resolved
    }

    fun resolveOnCallConnected(
        vault: VaultStore,
        peer: UUID,
        nowMs: Long = System.currentTimeMillis(),
    ): CallMeRecord? = resolveOnCallConnected(vault, peer.toString(), nowMs)

    fun wipeDirectInTransaction(vault: VaultStore, peer: UUID) {
        vault.remove(KIND_ACTIVE, peer.toString())
        vault.remove(KIND_META, urgentMetaKey(peer))
        vault.remove(KIND_META, rxUrgentMetaKey(peer))
    }

    fun purgeAllInTransaction(vault: VaultStore) {
        for (id in vault.ids(KIND_ACTIVE)) vault.remove(KIND_ACTIVE, id)
        for (id in vault.ids(KIND_META)) vault.remove(KIND_META, id)
    }

    private fun urgentMetaKey(peer: UUID): String = "urgent:$peer"

    private fun rxUrgentMetaKey(peer: UUID): String = "rx-urgent:$peer"

    private fun readRawInTransaction(vault: VaultStore, key: String): CallMeRecord? {
        val bytes = vault.get(KIND_ACTIVE, key) ?: return null
        return CallMeRecord.parseJson(bytes.toString(Charsets.UTF_8))
    }

    private fun persistOrClearInTransaction(
        vault: VaultStore,
        key: String,
        record: CallMeRecord?,
        nowMs: Long,
    ): CallMeRecord? {
        if (record == null || CallMeStateMachine.effectiveStatus(record, nowMs).isTerminal) {
            vault.remove(KIND_ACTIVE, key)
            return record
        }
        vault.put(KIND_ACTIVE, key, record.encodeJson().toByteArray(Charsets.UTF_8))
        return record
    }
}
