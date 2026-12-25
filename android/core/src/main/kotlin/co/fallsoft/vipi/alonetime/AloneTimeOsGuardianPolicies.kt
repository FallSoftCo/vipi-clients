package co.fallsoft.vipi.alonetime

import co.fallsoft.vipi.chat.CollabJsonValue
import java.security.MessageDigest
import kotlin.math.min

/** Clamped iOS `DeviceActivitySchedule` plan enforcing Apple's `>= 15 min` interval floor. */
data class IosDeviceActivitySchedulePlan(
    val startMinOfDay: Int,
    val effectiveEndMinOfDay: Int,
    val effectiveDurationMinutes: Int,
    val clampedToMinFloor: Boolean,
    val spansMidnight: Boolean,
    val effectiveDriftThresholdSec: Int,
    val effectiveWarningLeadSec: Int,
    val includesPastActivity: Boolean,
)

/** Policy clamping iOS `DeviceActivityMonitor` schedules and thresholds. */
object IosDeviceActivityPolicy {
    fun clampSchedule(
        startMinOfDay: Int,
        endMinOfDay: Int,
        requestedDriftThresholdSec: Int = AloneTimeConstants.DEFAULT_DRIFT_THRESHOLD_SEC,
        requestedWarningLeadSec: Int = 0,
    ): IosDeviceActivitySchedulePlan {
        val cleanStart = startMinOfDay.coerceIn(0, 1439)
        val cleanEndRaw = endMinOfDay.coerceIn(0, 1440)
        val rawDurationMin =
            when {
                cleanEndRaw > cleanStart -> cleanEndRaw - cleanStart
                cleanEndRaw < cleanStart -> (1440 - cleanStart) + cleanEndRaw
                else -> 0
            }
        val effectiveDurationMin =
            rawDurationMin.coerceIn(AloneTimeConstants.IOS_DEVICE_ACTIVITY_MIN_INTERVAL_MIN, 1440)
        val clampedToFloor =
            rawDurationMin < AloneTimeConstants.IOS_DEVICE_ACTIVITY_MIN_INTERVAL_MIN
        val sumMin = cleanStart + effectiveDurationMin
        val effectiveEnd = if (sumMin == 1440) 1440 else sumMin % 1440
        val maxDriftSec = min(AloneTimeConstants.MAX_DRIFT_THRESHOLD_SEC, effectiveDurationMin * 60)
        val effectiveDriftSec =
            requestedDriftThresholdSec.coerceIn(
                AloneTimeConstants.MIN_DRIFT_THRESHOLD_SEC,
                maxDriftSec,
            )
        val effectiveWarningSec =
            if (requestedWarningLeadSec <= 0 || requestedWarningLeadSec >= effectiveDriftSec) {
                0
            } else {
                requestedWarningLeadSec
            }
        return IosDeviceActivitySchedulePlan(
            startMinOfDay = cleanStart,
            effectiveEndMinOfDay = effectiveEnd,
            effectiveDurationMinutes = effectiveDurationMin,
            clampedToMinFloor = clampedToFloor,
            spansMidnight = sumMin > 1440,
            effectiveDriftThresholdSec = effectiveDriftSec,
            effectiveWarningLeadSec = effectiveWarningSec,
            includesPastActivity = true,
        )
    }
}

/**
 * Minimal App Group JSON state snapshot read by `DeviceActivityMonitor` / `ShieldConfiguration`
 * extensions (**zero `MessageVault` keys, zero plaintext app names/bundle IDs**).
 */
data class IosGuardianAppGroupSnapshot(
    val version: Int = VERSION,
    val phase: AloneTimePhase,
    val sessionEndsAtMs: Long?,
    val quickCheckEndsAtMs: Long?,
    val cooldownEndsAtMs: Long?,
    val driftCount: Int,
    val driftThresholdSec: Int,
    val opaqueTokenHashes: List<String>,
    val shelfOffRampKinds: List<AloneTimeShelfKind>,
) {
    fun validated(): IosGuardianAppGroupSnapshot? {
        if (version != VERSION || driftCount < 0) return null
        if (
            driftThresholdSec !in
                AloneTimeConstants.MIN_DRIFT_THRESHOLD_SEC..AloneTimeConstants
                        .MAX_DRIFT_THRESHOLD_SEC
        ) {
            return null
        }
        if (
            opaqueTokenHashes.size > AloneTimeConstants.MAX_OPAQUE_TOKEN_HASHES ||
                opaqueTokenHashes.any { !isValidSha256Hex(it) }
        ) {
            return null
        }
        if (shelfOffRampKinds.size > AloneTimeConstants.MAX_SHELF_ITEMS) return null
        val normalized = copy(opaqueTokenHashes = opaqueTokenHashes.distinct().sorted())
        val encoded = normalized.toCanonicalJson()
        if (
            encoded.toByteArray(Charsets.UTF_8).size >
                AloneTimeConstants.MAX_APP_GROUP_SNAPSHOT_BYTES
        ) {
            return null
        }
        return normalized
    }

    fun toCanonicalJson(): String =
        CollabJsonValue.Obj(
                mapOf(
                    "version" to CollabJsonValue.IntNum(version.toLong()),
                    "phase" to CollabJsonValue.Str(phase.wireName),
                    "session_ends_at_ms" to
                        (sessionEndsAtMs?.let { CollabJsonValue.IntNum(it) }
                            ?: CollabJsonValue.Null),
                    "quick_check_ends_at_ms" to
                        (quickCheckEndsAtMs?.let { CollabJsonValue.IntNum(it) }
                            ?: CollabJsonValue.Null),
                    "cooldown_ends_at_ms" to
                        (cooldownEndsAtMs?.let { CollabJsonValue.IntNum(it) }
                            ?: CollabJsonValue.Null),
                    "drift_count" to CollabJsonValue.IntNum(driftCount.toLong()),
                    "drift_threshold_sec" to CollabJsonValue.IntNum(driftThresholdSec.toLong()),
                    "opaque_token_hashes" to
                        CollabJsonValue.Arr(opaqueTokenHashes.map { CollabJsonValue.Str(it) }),
                    "shelf_off_ramp_kinds" to
                        CollabJsonValue.Arr(
                            shelfOffRampKinds.map { CollabJsonValue.Str(it.wireName) }
                        ),
                )
            )
            .toCanonicalJson()

    companion object {
        const val VERSION = 1

        private val ALLOWED_KEYS: Set<String> =
            setOf(
                "version",
                "phase",
                "session_ends_at_ms",
                "quick_check_ends_at_ms",
                "cooldown_ends_at_ms",
                "drift_count",
                "drift_threshold_sec",
                "opaque_token_hashes",
                "shelf_off_ramp_kinds",
            )

        fun hashOpaqueToken(rawTokenBytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(rawTokenBytes)
            val sb = StringBuilder(64)
            for (b in digest) {
                val v = b.toInt() and 0xFF
                sb.append(HEX_CHARS[v ushr 4])
                sb.append(HEX_CHARS[v and 0x0F])
            }
            return sb.toString()
        }

        fun isValidSha256Hex(candidate: String): Boolean =
            candidate.length == 64 && candidate.all { it in '0'..'9' || it in 'a'..'f' }

        fun parseAndValidate(json: String): IosGuardianAppGroupSnapshot? {
            if (
                json.toByteArray(Charsets.UTF_8).size >
                    AloneTimeConstants.MAX_APP_GROUP_SNAPSHOT_BYTES
            ) {
                return null
            }
            val obj = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            if (!ALLOWED_KEYS.containsAll(obj.entries.keys)) return null
            val version = obj.entries["version"]?.asLongOrNull()?.toInt() ?: return null
            val phase =
                AloneTimePhase.fromWire(obj.entries["phase"]?.asStringOrNull()) ?: return null
            val sessionEnd = parseOptionalLong(obj.entries["session_ends_at_ms"]) ?: return null
            val quickCheckEnd =
                parseOptionalLong(obj.entries["quick_check_ends_at_ms"]) ?: return null
            val cooldownEnd = parseOptionalLong(obj.entries["cooldown_ends_at_ms"]) ?: return null
            val driftCount = obj.entries["drift_count"]?.asLongOrNull()?.toInt() ?: return null
            val driftThreshold =
                obj.entries["drift_threshold_sec"]?.asLongOrNull()?.toInt() ?: return null
            val rawHashes =
                obj.entries["opaque_token_hashes"] as? CollabJsonValue.Arr ?: return null
            if (rawHashes.items.size > AloneTimeConstants.MAX_OPAQUE_TOKEN_HASHES) return null
            val hashes = ArrayList<String>(rawHashes.items.size)
            for (item in rawHashes.items) {
                val str = item.asStringOrNull() ?: return null
                hashes.add(str)
            }
            val rawKinds =
                obj.entries["shelf_off_ramp_kinds"] as? CollabJsonValue.Arr ?: return null
            if (rawKinds.items.size > AloneTimeConstants.MAX_SHELF_ITEMS) return null
            val kinds = ArrayList<AloneTimeShelfKind>(rawKinds.items.size)
            for (item in rawKinds.items) {
                val parsed = AloneTimeShelfKind.fromWire(item.asStringOrNull()) ?: return null
                kinds.add(parsed)
            }
            return IosGuardianAppGroupSnapshot(
                    version = version,
                    phase = phase,
                    sessionEndsAtMs = sessionEnd.value,
                    quickCheckEndsAtMs = quickCheckEnd.value,
                    cooldownEndsAtMs = cooldownEnd.value,
                    driftCount = driftCount,
                    driftThresholdSec = driftThreshold,
                    opaqueTokenHashes = hashes,
                    shelfOffRampKinds = kinds,
                )
                .validated()
        }

        private data class BoxedOptionalLong(val value: Long?)

        private fun parseOptionalLong(entry: CollabJsonValue?): BoxedOptionalLong? =
            when (entry) {
                null,
                CollabJsonValue.Null -> BoxedOptionalLong(null)
                else -> entry.asLongOrNull()?.let { BoxedOptionalLong(it) }
            }

        private const val HEX_CHARS = "0123456789abcdef"
    }
}

/**
 * Operating modes for Android Tier 2 `UsageStatsManager` guardian (never `AccessibilityService`).
 */
enum class AndroidGuardianMode(val wireName: String) {
    FORBIDDEN_ACCESSIBILITY_REJECTED("forbidden_accessibility_rejected"),
    IDLE_SESSION_INACTIVE("idle_session_inactive"),
    PAUSED_QUICK_CHECK("paused_quick_check"),
    TIER1_FALLBACK_PERMISSION_REVOKED("tier1_fallback_permission_revoked"),
    TIER1_FALLBACK_FGS_TIMEOUT("tier1_fallback_fgs_timeout"),
    TIER1_FALLBACK_NO_NUDGE_SURFACE("tier1_fallback_no_nudge_surface"),
    DEGRADED_BATTERY_SAVER("degraded_battery_saver"),
    ACTIVE_GUARDIAN("active_guardian");

    companion object {
        fun fromWire(raw: String?): AndroidGuardianMode? = entries.firstOrNull {
            it.wireName == raw
        }
    }
}

/** Calm intervention surface chosen on Android when cumulative drift threshold is crossed. */
enum class AndroidNudgeSurface(val wireName: String) {
    NONE("none"),
    CALM_NOTIFICATION("calm_notification"),
    SOFT_OVERLAY_CARD("soft_overlay_card"),
    IN_APP_SHELF_ONLY("in_app_shelf_only");

    companion object {
        fun fromWire(raw: String?): AndroidNudgeSurface? = entries.firstOrNull {
            it.wireName == raw
        }
    }
}

/** Live OS permission, Battery Saver, and FGS lifecycle inputs on Android. */
data class AndroidGuardianRuntimeInput(
    val sessionPhase: AloneTimePhase,
    val usageStatsPermissionGranted: Boolean,
    val notificationsPermissionGranted: Boolean,
    val overlayPermissionGranted: Boolean = false,
    val batterySaverActive: Boolean = false,
    val fgsTimedOut: Boolean = false,
    val cumulativeForegroundDriftSec: Int = 0,
    val driftThresholdSec: Int = AloneTimeConstants.DEFAULT_DRIFT_THRESHOLD_SEC,
    val accessibilityServiceRequested: Boolean = false,
)

/**
 * Deterministic degradation and nudge routing decision for Android `UsageStatsManager` guardian.
 */
data class AndroidGuardianDecision(
    val mode: AndroidGuardianMode,
    val reason: String,
    val shouldRunSpecialUseFgs: Boolean,
    val recommendedPollIntervalSec: Int,
    val nudgeSurface: AndroidNudgeSurface,
    val tier1SanctuaryPreserved: Boolean,
)

/**
 * Evaluates Android `UsageStatsManager` health, Battery Saver backoff, FGS `onTimeout`, and
 * revocation.
 */
object AndroidGuardianHealthPolicy {
    const val NORMAL_POLL_INTERVAL_SEC = 15
    const val COARSE_POLL_INTERVAL_SEC = 60

    fun evaluate(input: AndroidGuardianRuntimeInput): AndroidGuardianDecision {
        if (input.accessibilityServiceRequested) {
            return AndroidGuardianDecision(
                mode = AndroidGuardianMode.FORBIDDEN_ACCESSIBILITY_REJECTED,
                reason = "accessibility_service_forbidden",
                shouldRunSpecialUseFgs = false,
                recommendedPollIntervalSec = 0,
                nudgeSurface = AndroidNudgeSurface.NONE,
                tier1SanctuaryPreserved = input.sessionPhase.isSanctuaryActive,
            )
        }
        if (!input.sessionPhase.isSanctuaryActive) {
            return AndroidGuardianDecision(
                mode = AndroidGuardianMode.IDLE_SESSION_INACTIVE,
                reason = "session_not_active",
                shouldRunSpecialUseFgs = false,
                recommendedPollIntervalSec = 0,
                nudgeSurface = AndroidNudgeSurface.NONE,
                tier1SanctuaryPreserved = false,
            )
        }
        if (!input.usageStatsPermissionGranted) {
            return AndroidGuardianDecision(
                mode = AndroidGuardianMode.TIER1_FALLBACK_PERMISSION_REVOKED,
                reason = "usage_stats_permission_revoked",
                shouldRunSpecialUseFgs = false,
                recommendedPollIntervalSec = 0,
                nudgeSurface = AndroidNudgeSurface.IN_APP_SHELF_ONLY,
                tier1SanctuaryPreserved = true,
            )
        }
        if (input.fgsTimedOut) {
            return AndroidGuardianDecision(
                mode = AndroidGuardianMode.TIER1_FALLBACK_FGS_TIMEOUT,
                reason = "fgs_on_timeout_graceful_stop",
                shouldRunSpecialUseFgs = false,
                recommendedPollIntervalSec = 0,
                nudgeSurface = AndroidNudgeSurface.IN_APP_SHELF_ONLY,
                tier1SanctuaryPreserved = true,
            )
        }
        if (!input.notificationsPermissionGranted && !input.overlayPermissionGranted) {
            return AndroidGuardianDecision(
                mode = AndroidGuardianMode.TIER1_FALLBACK_NO_NUDGE_SURFACE,
                reason = "no_out_of_app_nudge_permission",
                shouldRunSpecialUseFgs = false,
                recommendedPollIntervalSec = 0,
                nudgeSurface = AndroidNudgeSurface.IN_APP_SHELF_ONLY,
                tier1SanctuaryPreserved = true,
            )
        }
        if (input.sessionPhase == AloneTimePhase.QUICK_CHECK_PASS) {
            return AndroidGuardianDecision(
                mode = AndroidGuardianMode.PAUSED_QUICK_CHECK,
                reason = "quick_check_pass_active",
                shouldRunSpecialUseFgs = input.notificationsPermissionGranted,
                recommendedPollIntervalSec = COARSE_POLL_INTERVAL_SEC,
                nudgeSurface = AndroidNudgeSurface.NONE,
                tier1SanctuaryPreserved = true,
            )
        }
        val cleanThreshold =
            input.driftThresholdSec.coerceIn(
                AloneTimeConstants.MIN_DRIFT_THRESHOLD_SEC,
                AloneTimeConstants.MAX_DRIFT_THRESHOLD_SEC,
            )
        val driftExceeded = input.cumulativeForegroundDriftSec >= cleanThreshold
        if (input.batterySaverActive) {
            val nudge =
                when {
                    !driftExceeded -> AndroidNudgeSurface.NONE
                    input.notificationsPermissionGranted -> AndroidNudgeSurface.CALM_NOTIFICATION
                    else -> AndroidNudgeSurface.IN_APP_SHELF_ONLY
                }
            return AndroidGuardianDecision(
                mode = AndroidGuardianMode.DEGRADED_BATTERY_SAVER,
                reason = "battery_saver_coarse_polling",
                shouldRunSpecialUseFgs = input.notificationsPermissionGranted,
                recommendedPollIntervalSec = COARSE_POLL_INTERVAL_SEC,
                nudgeSurface = nudge,
                tier1SanctuaryPreserved = true,
            )
        }
        val nudge =
            when {
                !driftExceeded -> AndroidNudgeSurface.NONE
                input.overlayPermissionGranted -> AndroidNudgeSurface.SOFT_OVERLAY_CARD
                input.notificationsPermissionGranted -> AndroidNudgeSurface.CALM_NOTIFICATION
                else -> AndroidNudgeSurface.IN_APP_SHELF_ONLY
            }
        return AndroidGuardianDecision(
            mode = AndroidGuardianMode.ACTIVE_GUARDIAN,
            reason = if (driftExceeded) "drift_threshold_crossed" else "monitoring_within_budget",
            shouldRunSpecialUseFgs = input.notificationsPermissionGranted,
            recommendedPollIntervalSec = NORMAL_POLL_INTERVAL_SEC,
            nudgeSurface = nudge,
            tier1SanctuaryPreserved = true,
        )
    }
}
