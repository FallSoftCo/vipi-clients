package co.fallsoft.vipi.core

import java.util.Locale

/** Shared decision emitted when evaluating an incoming alert/call against active Sanctuary. */
enum class SanctuaryGateOutcome {
    ALLOW_SANCTUARY_INACTIVE,
    ALLOW_VIP_BREAKTHROUGH,
    SUPPRESS_NON_VIP,
}

/**
 * Pure JVM contract shared between `:app` `alonetime` and `notifications` without creating a
 * forbidden `notifications -> alonetime` subsystem edge in the Android DAG.
 */
object SanctuaryGateContract {
    const val PREFS_NAME = "alone_time_prefs"
    const val KEY_ACTIVE = "gate_active"
    const val KEY_EXPIRES_AT_MS = "gate_expires_at_ms"
    const val KEY_VIP_IDS_CSV = "gate_vip_ids_csv"

    fun normalizePeerId(peerId: String?): String? =
        peerId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    fun parseVipIdsCsv(rawCsv: String?): Set<String> {
        if (rawCsv.isNullOrBlank()) return emptySet()
        return rawCsv.split(',').mapNotNull(::normalizePeerId).toSet()
    }

    fun formatVipIdsCsv(peerIds: Collection<String>): String =
        peerIds.mapNotNull(::normalizePeerId).toSet().joinToString(",")

    fun evaluateIncoming(
        isActive: Boolean,
        expiresAtMs: Long?,
        vipPeerIds: Set<String>,
        peerId: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): SanctuaryGateOutcome {
        val normalizedExpiry = expiresAtMs?.takeIf { it > 0L }
        val activeNow = isActive && (normalizedExpiry == null || nowMs < normalizedExpiry)
        if (!activeNow) return SanctuaryGateOutcome.ALLOW_SANCTUARY_INACTIVE
        val normalizedPeer = normalizePeerId(peerId)
        if (normalizedPeer != null && normalizedPeer in vipPeerIds) {
            return SanctuaryGateOutcome.ALLOW_VIP_BREAKTHROUGH
        }
        return SanctuaryGateOutcome.SUPPRESS_NON_VIP
    }

    fun shouldAllowIncoming(
        isActive: Boolean,
        expiresAtMs: Long?,
        vipPeerIds: Set<String>,
        peerId: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean =
        evaluateIncoming(
            isActive = isActive,
            expiresAtMs = expiresAtMs,
            vipPeerIds = vipPeerIds,
            peerId = peerId,
            nowMs = nowMs,
        ) != SanctuaryGateOutcome.SUPPRESS_NON_VIP
}
