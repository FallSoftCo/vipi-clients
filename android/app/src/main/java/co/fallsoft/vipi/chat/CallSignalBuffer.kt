package co.fallsoft.vipi.chat

import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSessionStateMachine
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import java.util.UUID

/**
 * Bounded per-`(peer, callId)` hangup/decline tombstone cache (`64` global / `8` per-peer / `120s`
 * TTL) and bounded pre-`OFFER` `ICE` candidate buffer (`16` global / `4` per-peer / `4` per-call /
 * `15s` TTL).
 *
 * All local TTL tracking strictly uses a monotonic clock (`nowMonoMs`, i.e., `elapsedRealtime`).
 * Wire `sentAtMs` wall-clock freshness checks are intentionally separated into [isSignalFresh] so
 * wall-clock skew can never purge local tombstones or buffered ICE candidates.
 */
internal class CallSignalBuffer {
    private data class TombstoneEntry(val recordedAtMonoMs: Long, val seq: Long)

    private data class BufferedIceEntry(
        val signal: CallSignalPayload,
        val receivedAtMonoMs: Long,
        val seq: Long,
    )

    private val callTombstones = LinkedHashMap<Pair<UUID, String>, TombstoneEntry>()
    private val callIdTombstones = LinkedHashMap<String, TombstoneEntry>()
    private val preOfferIceBuffer =
        LinkedHashMap<Pair<UUID, String>, MutableList<BufferedIceEntry>>()
    private var nextTombstoneSeq = 0L
    private var nextIceSeq = 0L

    private fun isAlive(recordedAtMonoMs: Long, nowMonoMs: Long, ttlMs: Long): Boolean =
        nowMonoMs >= recordedAtMonoMs && (nowMonoMs - recordedAtMonoMs) < ttlMs

    private fun pruneTombstones(nowMonoMs: Long) {
        callTombstones.entries.removeAll {
            !isAlive(it.value.recordedAtMonoMs, nowMonoMs, TOMBSTONE_TTL_MS)
        }
        callIdTombstones.entries.removeAll {
            !isAlive(it.value.recordedAtMonoMs, nowMonoMs, TOMBSTONE_TTL_MS)
        }
    }

    private fun prunePreOfferIce(nowMonoMs: Long) {
        val iter = preOfferIceBuffer.entries.iterator()
        while (iter.hasNext()) {
            val list = iter.next().value
            list.removeAll { !isAlive(it.receivedAtMonoMs, nowMonoMs, PRE_OFFER_ICE_TTL_MS) }
            if (list.isEmpty()) iter.remove()
        }
    }

    private fun evictOldestTombstoneMatching(predicate: (Pair<UUID, String>) -> Boolean) {
        val oldest =
            callTombstones.entries
                .asSequence()
                .filter { predicate(it.key) }
                .minWithOrNull(compareBy({ it.value.recordedAtMonoMs }, { it.value.seq }))
                ?.key ?: return
        callTombstones.remove(oldest)
    }

    private fun evictOldestIceMatching(predicate: (Pair<UUID, String>) -> Boolean) {
        val oldestKey =
            preOfferIceBuffer.entries
                .asSequence()
                .filter { predicate(it.key) && it.value.isNotEmpty() }
                .minWithOrNull(
                    compareBy({ it.value.first().receivedAtMonoMs }, { it.value.first().seq })
                )
                ?.key ?: return
        val list = preOfferIceBuffer[oldestKey] ?: return
        list.removeAt(0)
        if (list.isEmpty()) preOfferIceBuffer.remove(oldestKey)
    }

    fun recordTombstone(peer: UUID?, callId: String, nowMonoMs: Long) {
        pruneTombstones(nowMonoMs)
        val entry = TombstoneEntry(nowMonoMs, ++nextTombstoneSeq)
        if (peer != null) {
            val key = peer to callId
            callTombstones.remove(key)
            callTombstones[key] = entry
            preOfferIceBuffer.remove(key)
            while (callTombstones.keys.count { it.first == peer } > MAX_TOMBSTONES_PER_PEER) {
                evictOldestTombstoneMatching { it.first == peer }
            }
            while (callTombstones.size > MAX_TOMBSTONES) {
                evictOldestTombstoneMatching { true }
            }
        } else {
            callIdTombstones.remove(callId)
            callIdTombstones[callId] = entry
            preOfferIceBuffer.keys.removeAll { it.second == callId }
            while (callIdTombstones.size > MAX_TOMBSTONES) {
                val oldest =
                    callIdTombstones.entries
                        .minWithOrNull(compareBy({ it.value.recordedAtMonoMs }, { it.value.seq }))
                        ?.key ?: break
                callIdTombstones.remove(oldest)
            }
        }
    }

    fun isTombstoned(peer: UUID, callId: String, nowMonoMs: Long): Boolean {
        pruneTombstones(nowMonoMs)
        return (peer to callId) in callTombstones || callId in callIdTombstones
    }

    fun isCallIdTombstoned(callId: String, nowMonoMs: Long): Boolean {
        pruneTombstones(nowMonoMs)
        return callId in callIdTombstones
    }

    fun isTombstonedOrLocalDeclined(peer: UUID?, callId: String, nowMonoMs: Long): Boolean {
        pruneTombstones(nowMonoMs)
        if (callId in callIdTombstones) return true
        return peer != null && (peer to callId) in callTombstones
    }

    fun bufferPreOfferIce(peer: UUID, signal: CallSignalPayload, nowMonoMs: Long) {
        if (signal.ice == null) return
        pruneTombstones(nowMonoMs)
        prunePreOfferIce(nowMonoMs)
        val key = peer to signal.callId
        if (key in callTombstones || signal.callId in callIdTombstones) return
        while ((preOfferIceBuffer[key]?.size ?: 0) >= MAX_PRE_OFFER_ICE_PER_CALL) {
            evictOldestIceMatching { it == key }
        }
        while (
            preOfferIceBuffer.entries
                .asSequence()
                .filter { it.key.first == peer }
                .sumOf { it.value.size } >= MAX_PRE_OFFER_ICE_PER_PEER
        ) {
            evictOldestIceMatching { it.first == peer }
        }
        while (preOfferIceBuffer.values.sumOf { it.size } >= MAX_PRE_OFFER_ICE_ENTRIES) {
            evictOldestIceMatching { true }
        }
        preOfferIceBuffer
            .getOrPut(key) { mutableListOf() }
            .add(BufferedIceEntry(signal, nowMonoMs, ++nextIceSeq))
    }

    fun drainPreOfferIce(peer: UUID, callId: String, nowMonoMs: Long): List<CallSignalPayload> {
        prunePreOfferIce(nowMonoMs)
        return preOfferIceBuffer.remove(peer to callId)?.map { it.signal }.orEmpty()
    }

    fun dropPreOfferIce(peer: UUID, callId: String) {
        preOfferIceBuffer.remove(peer to callId)
    }

    fun clear() {
        callTombstones.clear()
        callIdTombstones.clear()
        preOfferIceBuffer.clear()
    }

    fun recordOutOfOrderSignal(
        peer: UUID,
        signal: CallSignalPayload,
        current: ActiveVoiceCallState?,
        nowWallMs: Long,
        nowMonoMs: Long,
    ) {
        when (signal.type) {
            CallSignalType.HANGUP,
            CallSignalType.BUSY ->
                if (isSignalFresh(signal.sentAtMs, nowWallMs, TOMBSTONE_TTL_MS)) {
                    recordTombstone(peer, signal.callId, nowMonoMs)
                }
            CallSignalType.ICE -> {
                val allowPreOffer =
                    current == null ||
                        !current.sessionState.isActiveSession ||
                        (current.sessionState == CallSessionState.OUTGOING_DIALING &&
                            current.peer == peer)
                if (
                    allowPreOffer &&
                        signal.ice != null &&
                        isSignalFresh(
                            signal.sentAtMs,
                            nowWallMs,
                            CallSignalPayload.MAX_OFFER_AGE_MS,
                        )
                ) {
                    bufferPreOfferIce(peer, signal, nowMonoMs)
                }
            }
            else -> Unit
        }
    }

    internal data class GlareOutcome(
        val proceed: Boolean,
        val replyBusy: Boolean = false,
        val autoAnswer: Boolean = false,
        val preserveMuted: Boolean = false,
        val yieldedOutgoing: Pair<UUID, String>? = null,
    )

    fun resolveIncomingOfferGlare(
        existing: ActiveVoiceCallState?,
        selfAccountId: UUID?,
        peer: UUID,
        incomingCallId: String,
    ): GlareOutcome {
        if (existing == null || !existing.sessionState.isActiveSession) return GlareOutcome(true)
        if (existing.peer == peer && existing.callId == incomingCallId) {
            return GlareOutcome(proceed = false)
        }
        if (existing.peer == peer && existing.sessionState == CallSessionState.OUTGOING_DIALING) {
            val polite =
                selfAccountId?.let {
                    CallSessionStateMachine.isPolitePeer(it.toString(), peer.toString())
                } ?: true
            if (!polite) {
                dropPreOfferIce(peer, incomingCallId)
                return GlareOutcome(proceed = false)
            }
            return GlareOutcome(
                proceed = true,
                autoAnswer = true,
                preserveMuted = existing.muted,
                yieldedOutgoing = existing.peer to existing.callId,
            )
        }
        return GlareOutcome(proceed = false, replyBusy = true)
    }

    companion object {
        const val MAX_TOMBSTONES = 64
        const val MAX_TOMBSTONES_PER_PEER = 8
        const val TOMBSTONE_TTL_MS = 120_000L
        const val MAX_PRE_OFFER_ICE_ENTRIES = 16
        const val MAX_PRE_OFFER_ICE_PER_PEER = 4
        const val MAX_PRE_OFFER_ICE_PER_CALL = 4
        const val PRE_OFFER_ICE_TTL_MS = 15_000L
        const val MAX_ACTIVE_CALL_PENDING_ICE = 64

        /**
         * Wall-clock wire freshness gate comparing wire [sentAtMs] strictly against wall-clock
         * [nowWallMs] (never monotonic time).
         */
        fun isSignalFresh(sentAtMs: Long, nowWallMs: Long, maxAgeMs: Long): Boolean {
            if (sentAtMs <= 0L || nowWallMs <= 0L || maxAgeMs < 0L) return false
            return if (sentAtMs > nowWallMs) {
                (sentAtMs - nowWallMs) <= CallSignalPayload.MAX_FUTURE_SKEW_MS
            } else {
                (nowWallMs - sentAtMs) <= maxAgeMs
            }
        }
    }
}
