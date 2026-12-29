package co.fallsoft.vipi.alonetime

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale

/** Decision emitted when evaluating an incoming call/notification against active Sanctuary. */
enum class SanctuaryGateDecision {
    ALLOW_SANCTUARY_INACTIVE,
    ALLOW_VIP_BREAKTHROUGH,
    SUPPRESS_NON_VIP,
}

/** Synchronous, immutable snapshot persisted to SharedPreferences for call & notification gates. */
data class AloneTimeSanctuaryGateSnapshot(
    val isActive: Boolean,
    val vipPeerIds: Set<String>,
    val expiresAtMs: Long?,
) {
    fun evaluateIncoming(
        peerId: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): SanctuaryGateDecision {
        val activeNow = isActive && (expiresAtMs == null || nowMs < expiresAtMs)
        if (!activeNow) return SanctuaryGateDecision.ALLOW_SANCTUARY_INACTIVE
        val normalizedPeer = peerId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        if (normalizedPeer != null && normalizedPeer in vipPeerIds) {
            return SanctuaryGateDecision.ALLOW_VIP_BREAKTHROUGH
        }
        return SanctuaryGateDecision.SUPPRESS_NON_VIP
    }

    fun shouldAllowIncoming(peerId: String?, nowMs: Long = System.currentTimeMillis()): Boolean =
        evaluateIncoming(peerId, nowMs) != SanctuaryGateDecision.SUPPRESS_NON_VIP

    companion object {
        val INACTIVE =
            AloneTimeSanctuaryGateSnapshot(
                isActive = false,
                vipPeerIds = emptySet(),
                expiresAtMs = null,
            )
    }
}

/**
 * Shared synchronous gateway letting `VoiceCallController`, `ChatSynchronizer`, and background
 * notification paths honor active Alone Time Sanctuary & VIP breakthrough peers without touching
 * SQLCipher or Compose state.
 */
object AloneTimeSanctuaryGate {
    internal const val KEY_ACTIVE = "gate_active"
    internal const val KEY_EXPIRES_AT_MS = "gate_expires_at_ms"
    internal const val KEY_VIP_IDS_CSV = "gate_vip_ids_csv"

    @Volatile private var inMemorySnapshot: AloneTimeSanctuaryGateSnapshot? = null

    fun currentSnapshot(
        context: Context? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): AloneTimeSanctuaryGateSnapshot {
        val raw =
            inMemorySnapshot
                ?: context
                    ?.applicationContext
                    ?.getSharedPreferences(AloneTimeLocalStore.PREFS_NAME, Context.MODE_PRIVATE)
                    ?.let(::readFromPrefs)
                ?: AloneTimeSanctuaryGateSnapshot.INACTIVE
        return if (raw.isActive && raw.expiresAtMs != null && nowMs >= raw.expiresAtMs) {
            AloneTimeSanctuaryGateSnapshot(
                isActive = false,
                vipPeerIds = raw.vipPeerIds,
                expiresAtMs = null,
            )
        } else {
            raw
        }
    }

    fun shouldAllowIncoming(
        context: Context? = null,
        peerId: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = currentSnapshot(context, nowMs).shouldAllowIncoming(peerId, nowMs)

    fun evaluateIncoming(
        context: Context? = null,
        peerId: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): SanctuaryGateDecision = currentSnapshot(context, nowMs).evaluateIncoming(peerId, nowMs)

    internal fun publish(snapshot: AloneTimeSanctuaryGateSnapshot, prefs: SharedPreferences?) {
        val normalized =
            snapshot.copy(
                vipPeerIds =
                    snapshot.vipPeerIds
                        .map { it.trim().lowercase(Locale.ROOT) }
                        .filter { it.isNotEmpty() }
                        .toSet()
            )
        if (normalized == inMemorySnapshot) return
        inMemorySnapshot = normalized
        prefs?.edit()?.apply {
            putBoolean(KEY_ACTIVE, normalized.isActive)
            if (normalized.expiresAtMs != null) putLong(KEY_EXPIRES_AT_MS, normalized.expiresAtMs)
            else remove(KEY_EXPIRES_AT_MS)
            putString(KEY_VIP_IDS_CSV, normalized.vipPeerIds.joinToString(","))
            apply()
        }
    }

    internal fun clearInMemory() {
        inMemorySnapshot = AloneTimeSanctuaryGateSnapshot.INACTIVE
    }

    internal fun readFromPrefs(prefs: SharedPreferences): AloneTimeSanctuaryGateSnapshot {
        val active = prefs.getBoolean(KEY_ACTIVE, false)
        val expiresAt =
            if (prefs.contains(KEY_EXPIRES_AT_MS))
                prefs.getLong(KEY_EXPIRES_AT_MS, 0L).takeIf { it > 0L }
            else null
        val vipRaw = prefs.getString(KEY_VIP_IDS_CSV, "").orEmpty()
        val vipSet =
            vipRaw
                .split(',')
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .toSet()
        return AloneTimeSanctuaryGateSnapshot(
            isActive = active,
            vipPeerIds = vipSet,
            expiresAtMs = expiresAt,
        )
    }
}
