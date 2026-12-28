package co.fallsoft.vipi.etiquette

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.PeerTimezoneHint
import co.fallsoft.vipi.chat.parseCanonicalUuid
import co.fallsoft.vipi.groups.GroupPushLevel
import java.time.Instant
import kotlin.math.max
import kotlin.math.min

/**
 * Per-group (`group_member_cursors.etiquette_mode`) or per-device (`devices.etiquette_mode`)
 * receiver etiquette preference synced with `vipi-backend` commit `6dd65a6c`.
 */
enum class GroupEtiquettePreferenceMode(val wireName: String) {
    DEFAULT("default"),
    NEXT_OPEN("next_open"),
    SILENT("silent"),
    HOLD_BURST("hold_burst");

    companion object {
        fun fromWire(raw: String?): GroupEtiquettePreferenceMode =
            entries.firstOrNull { it.wireName == raw } ?: DEFAULT

        fun fromWireStrict(raw: String?): GroupEtiquettePreferenceMode? = entries.firstOrNull {
            it.wireName == raw
        }
    }
}

/**
 * Validated group or device etiquette preference pairing `etiquette_mode` and `burst_hold_seconds`.
 */
data class GroupEtiquettePreference(
    val mode: GroupEtiquettePreferenceMode = GroupEtiquettePreferenceMode.DEFAULT,
    val burstHoldSeconds: Int? = null,
) {
    val effectiveBurstHoldSeconds: Int?
        get() =
            if (mode == GroupEtiquettePreferenceMode.HOLD_BURST) {
                (burstHoldSeconds ?: EtiquettePayload.DEFAULT_BURST_HOLD_SEC).coerceIn(
                    EtiquettePayload.MIN_BURST_HOLD_SEC,
                    EtiquettePayload.MAX_BURST_HOLD_SEC,
                )
            } else {
                null
            }

    val isValidWire: Boolean
        get() =
            when (mode) {
                GroupEtiquettePreferenceMode.HOLD_BURST ->
                    burstHoldSeconds == null ||
                        burstHoldSeconds in
                            EtiquettePayload.MIN_BURST_HOLD_SEC..EtiquettePayload.MAX_BURST_HOLD_SEC
                else -> burstHoldSeconds == null
            }

    fun normalized(): GroupEtiquettePreference =
        if (mode == GroupEtiquettePreferenceMode.HOLD_BURST) {
            GroupEtiquettePreference(
                mode = GroupEtiquettePreferenceMode.HOLD_BURST,
                burstHoldSeconds = effectiveBurstHoldSeconds,
            )
        } else {
            GroupEtiquettePreference(mode = mode, burstHoldSeconds = null)
        }

    fun toCanonicalJson(): String =
        CollabJsonValue.Obj(
                mapOf(
                    "etiquette_mode" to CollabJsonValue.Str(mode.wireName),
                    "burst_hold_seconds" to
                        (effectiveBurstHoldSeconds?.let { CollabJsonValue.IntNum(it.toLong()) }
                            ?: CollabJsonValue.Null),
                )
            )
            .toCanonicalJson()

    companion object {
        val DEFAULT = GroupEtiquettePreference()
        val PRESET_BURST_HOLD_SECONDS: List<Int> = listOf(90, 120, 150, 180)

        fun fromWire(modeRaw: String?, burstHoldSeconds: Int?): GroupEtiquettePreference {
            val mode = GroupEtiquettePreferenceMode.fromWire(modeRaw)
            val hold =
                if (mode == GroupEtiquettePreferenceMode.HOLD_BURST) {
                    (burstHoldSeconds ?: EtiquettePayload.DEFAULT_BURST_HOLD_SEC).coerceIn(
                        EtiquettePayload.MIN_BURST_HOLD_SEC,
                        EtiquettePayload.MAX_BURST_HOLD_SEC,
                    )
                } else {
                    null
                }
            return GroupEtiquettePreference(mode = mode, burstHoldSeconds = hold)
        }
    }
}

/**
 * Outer transport `delivery_mode` values accepted by `vipi-backend` `6dd65a6c` across `POST
 * /v1/messages`, `POST /v1/groups/{id}/broadcast`, and `POST /v1/groups/{id}/messages`.
 */
enum class WireDeliveryMode(val wireName: String) {
    STANDARD("standard"),
    IMMEDIATE("immediate"),
    CONTROL("control"),
    SILENT_NOW("silent_now"),
    SILENT("silent"),
    DEFER("defer"),
    NEXT_OPEN("next_open"),
    HOLD_BURST("hold_burst");

    /** Mirrors backend `_norm_mode`: `immediate -> standard`, `silent -> silent_now`. */
    fun normalizedForBackend(): WireDeliveryMode =
        when (this) {
            IMMEDIATE -> STANDARD
            SILENT -> SILENT_NOW
            else -> this
        }

    val isAllowedForGroupMember: Boolean
        get() = this != CONTROL

    companion object {
        fun fromWire(raw: String?): WireDeliveryMode? = entries.firstOrNull { it.wireName == raw }

        fun validateBurstHoldSeconds(raw: Int?): Int? =
            when {
                raw == null -> EtiquettePayload.DEFAULT_BURST_HOLD_SEC
                raw in EtiquettePayload.MIN_BURST_HOLD_SEC..EtiquettePayload.MAX_BURST_HOLD_SEC ->
                    raw
                else -> null
            }
    }
}

/** Validated outer HTTP delivery metadata for `POST /v1/messages` (1:1 direct send). */
data class DirectDeliveryWirePlan(
    val silent: Boolean,
    val deliveryMode: WireDeliveryMode?,
    val wakeBucketAtMs: Long?,
    val burstHoldSeconds: Int?,
)

/**
 * Plans outer HTTP metadata for 1:1 `POST /v1/messages` matching `SendInput` in backend `6dd65a6c`.
 */
object DirectEtiquetteWirePlanner {
    fun planDirect(
        etiquette: EtiquettePayload?,
        createdAtMs: Long,
        resolvedDeliverAtMs: Long? = null,
        transportSilent: Boolean = false,
        isNonTimelineControl: Boolean = false,
        urgency: String? = null,
    ): DirectDeliveryWirePlan {
        if (isNonTimelineControl || (urgency != null && urgency != "normal")) {
            val forcedSilent =
                if (urgency == "call") false else (transportSilent || isNonTimelineControl)
            return DirectDeliveryWirePlan(
                silent = forcedSilent,
                deliveryMode = null,
                wakeBucketAtMs = null,
                burstHoldSeconds = null,
            )
        }
        if (etiquette == null) {
            return DirectDeliveryWirePlan(
                silent = transportSilent,
                deliveryMode = null,
                wakeBucketAtMs = null,
                burstHoldSeconds = null,
            )
        }
        return when (etiquette.mode) {
            EtiquetteMode.SILENT ->
                DirectDeliveryWirePlan(
                    silent = true,
                    deliveryMode = WireDeliveryMode.SILENT_NOW,
                    wakeBucketAtMs = null,
                    burstHoldSeconds = null,
                )
            EtiquetteMode.HOLD_BURST -> {
                val holdSec =
                    (etiquette.burstHoldSec ?: EtiquettePayload.DEFAULT_BURST_HOLD_SEC).coerceIn(
                        EtiquettePayload.MIN_BURST_HOLD_SEC,
                        EtiquettePayload.MAX_BURST_HOLD_SEC,
                    )
                DirectDeliveryWirePlan(
                    silent = false,
                    deliveryMode = WireDeliveryMode.HOLD_BURST,
                    wakeBucketAtMs = null,
                    burstHoldSeconds = holdSec,
                )
            }
            EtiquetteMode.DEFER -> {
                val targetMs = resolvedDeliverAtMs ?: etiquette.deliverAlertAtMs
                val bucketMs = targetMs?.let {
                    PushWakeScheduleMath.quantizeTo30MinUtcBucket(it, createdAtMs)
                }
                val wireMode =
                    if (etiquette.bucket == EtiquetteBucket.NEXT_OPEN) {
                        WireDeliveryMode.NEXT_OPEN
                    } else if (bucketMs != null) {
                        WireDeliveryMode.DEFER
                    } else {
                        null
                    }
                DirectDeliveryWirePlan(
                    silent = false,
                    deliveryMode = wireMode,
                    wakeBucketAtMs = bucketMs,
                    burstHoldSeconds = null,
                )
            }
            EtiquetteMode.STANDARD,
            EtiquetteMode.URGENT_KNOCK,
            EtiquetteMode.DIGEST ->
                DirectDeliveryWirePlan(
                    silent = transportSilent,
                    deliveryMode = null,
                    wakeBucketAtMs = null,
                    burstHoldSeconds = null,
                )
        }
    }
}

/** Active open `hold_burst` coalescing window tracked per conversation (`<= 180s` hard ceiling). */
data class HoldBurstWindowState(
    val burstGroupId: String? = null,
    val burstStartedAtMs: Long,
    val burstCapAtMs: Long,
    val fireAtMs: Long,
    val holdSeconds: Int,
    val messageIds: List<String>,
) {
    val burstCount: Int
        get() = messageIds.size
}

/** Deterministic outcome of scheduling or coalescing a `hold_burst` message. */
data class HoldBurstStepResult(
    val state: HoldBurstWindowState?,
    val releaseAtMs: Long,
    val coalesced: Boolean,
    val cappedAtCeiling: Boolean,
    val overriddenByQuietWindow: Boolean,
    val burstCount: Int,
)

/**
 * Pure deterministic `hold_burst` (`90..180s`, `<= 180s` ceiling) coalescing engine mirroring
 * `backend/vipi/push/deferred_schedule.py::schedule_hold_burst_wakes_batch`.
 */
object HoldBurstCoalescer {
    const val MIN_HOLD_SEC = EtiquettePayload.MIN_BURST_HOLD_SEC
    const val MAX_HOLD_SEC = EtiquettePayload.MAX_BURST_HOLD_SEC
    const val DEFAULT_HOLD_SEC = EtiquettePayload.DEFAULT_BURST_HOLD_SEC
    const val MAX_BURST_CAP_MS = EtiquettePayload.MAX_BURST_CAP_MS

    fun clampHoldSeconds(raw: Int?): Int =
        (raw ?: DEFAULT_HOLD_SEC).coerceIn(MIN_HOLD_SEC, MAX_HOLD_SEC)

    fun scheduleOrCoalesce(
        existing: HoldBurstWindowState?,
        messageId: String,
        nowMs: Long,
        requestedHoldSec: Int? = null,
        receiverSchedule: LocalRoutineSchedule? = null,
        burstGroupId: String? = null,
    ): HoldBurstStepResult {
        val holdSec = clampHoldSeconds(requestedHoldSec)
        val holdMs = holdSec * 1_000L
        val openExisting = existing?.takeIf { it.fireAtMs > nowMs && it.burstCapAtMs > nowMs }

        if (openExisting != null && messageId in openExisting.messageIds) {
            return HoldBurstStepResult(
                state = openExisting,
                releaseAtMs = openExisting.fireAtMs,
                coalesced = true,
                cappedAtCeiling = openExisting.fireAtMs >= openExisting.burstCapAtMs,
                overriddenByQuietWindow = false,
                burstCount = openExisting.burstCount,
            )
        }

        val tentativeFire =
            if (openExisting != null) {
                val hardCap =
                    min(openExisting.burstCapAtMs, openExisting.burstStartedAtMs + MAX_BURST_CAP_MS)
                min(max(openExisting.fireAtMs, nowMs + holdMs), hardCap)
            } else {
                min(nowMs + holdMs, nowMs + MAX_BURST_CAP_MS)
            }

        val quietOverrideEnd = quietWindowOverrideEndMs(receiverSchedule, nowMs, tentativeFire)
        if (quietOverrideEnd != null && quietOverrideEnd > tentativeFire) {
            val combinedCount = (openExisting?.burstCount ?: 0) + 1
            return HoldBurstStepResult(
                state = null,
                releaseAtMs = quietOverrideEnd,
                coalesced = openExisting != null,
                cappedAtCeiling = false,
                overriddenByQuietWindow = true,
                burstCount = combinedCount,
            )
        }

        if (openExisting != null) {
            val hardCap =
                min(openExisting.burstCapAtMs, openExisting.burstStartedAtMs + MAX_BURST_CAP_MS)
            val candidateFire = nowMs + holdMs
            val newFire = min(max(openExisting.fireAtMs, candidateFire), hardCap)
            val newHold = max(openExisting.holdSeconds, holdSec)
            val updated =
                HoldBurstWindowState(
                    burstGroupId = openExisting.burstGroupId ?: burstGroupId,
                    burstStartedAtMs = openExisting.burstStartedAtMs,
                    burstCapAtMs = hardCap,
                    fireAtMs = newFire,
                    holdSeconds = newHold,
                    messageIds = openExisting.messageIds + messageId,
                )
            return HoldBurstStepResult(
                state = updated,
                releaseAtMs = newFire,
                coalesced = true,
                cappedAtCeiling = candidateFire > hardCap,
                overriddenByQuietWindow = false,
                burstCount = updated.burstCount,
            )
        }

        val capAt = nowMs + MAX_BURST_CAP_MS
        val fireAt = min(nowMs + holdMs, capAt)
        val created =
            HoldBurstWindowState(
                burstGroupId = burstGroupId,
                burstStartedAtMs = nowMs,
                burstCapAtMs = capAt,
                fireAtMs = fireAt,
                holdSeconds = holdSec,
                messageIds = listOf(messageId),
            )
        return HoldBurstStepResult(
            state = created,
            releaseAtMs = fireAt,
            coalesced = false,
            cappedAtCeiling = false,
            overriddenByQuietWindow = false,
            burstCount = 1,
        )
    }

    internal fun quietWindowOverrideEndMs(
        schedule: LocalRoutineSchedule?,
        nowMs: Long,
        tentativeFireMs: Long,
    ): Long? {
        if (schedule == null) return null
        val evalNow = LocalRoutineEngine.evaluate(schedule, nowMs)
        val endNow = if (evalNow.isAlertHolding) evalNow.holdEndsAtMs else null
        val endAtFire = LocalRoutineEngine.nextOpenAtOrAfter(schedule, tentativeFireMs)
        val candidateFireEnd = if (endAtFire > tentativeFireMs) endAtFire else null
        val best = listOfNotNull(endNow, candidateFireEnd).maxOrNull()
        return best?.takeIf { it > tentativeFireMs }
    }
}

/** Per-member input for Groups v2 single-ciphertext broadcast etiquette planning. */
data class GroupBroadcastMemberEtiquetteInput(
    val memberId: String,
    val tz: String? = null,
    val routineHint: PeerRoutineHint? = null,
    val explicitMode: WireDeliveryMode? = null,
    val explicitBurstHoldSec: Int? = null,
)

/**
 * Outer HTTP wire metadata for `POST /v1/groups/{id}/broadcast` (strictly outside the untouched
 * Sender-Key ciphertext blob), matching `BroadcastSendInput` in backend `6dd65a6c`.
 */
data class GroupBroadcastEtiquetteWirePlan(
    val isControl: Boolean = false,
    val silent: Boolean = false,
    val deliveryMode: WireDeliveryMode? = null,
    val wakeBucketAtMs: Long? = null,
    val burstHoldSeconds: Int? = null,
    val memberWakeBucketsMs: Map<String, Long> = emptyMap(),
    val memberDeliveryModes: Map<String, WireDeliveryMode> = emptyMap(),
    val memberBurstHoldSeconds: Map<String, Int> = emptyMap(),
) {
    /** Enforces all 11 invariants of `BroadcastSendInput.validate_broadcast_delivery`. */
    fun isValidForBackend(): Boolean {
        val topMode = deliveryMode?.normalizedForBackend()
        val hasWake = wakeBucketAtMs != null || memberWakeBucketsMs.isNotEmpty()
        if (memberDeliveryModes.values.any { !it.isAllowedForGroupMember }) return false
        val normMemberModes = memberDeliveryModes.mapValues { it.value.normalizedForBackend() }
        if (isControl) return validateControlPlan(topMode, hasWake)
        if (!validateTopLevelRules(topMode, hasWake, normMemberModes)) return false
        return validateMemberMaps(topMode, normMemberModes)
    }

    private fun validateControlPlan(topMode: WireDeliveryMode?, hasWake: Boolean): Boolean =
        !hasWake &&
            burstHoldSeconds == null &&
            memberDeliveryModes.isEmpty() &&
            memberBurstHoldSeconds.isEmpty() &&
            topMode !in CONTROL_FORBIDDEN_MODES

    private fun validateTopLevelRules(
        topMode: WireDeliveryMode?,
        hasWake: Boolean,
        normMemberModes: Map<String, WireDeliveryMode>,
    ): Boolean {
        val hasBurst =
            topMode == WireDeliveryMode.HOLD_BURST ||
                normMemberModes.values.any { it == WireDeliveryMode.HOLD_BURST }
        if (burstHoldSeconds != null) {
            if (!hasBurst || WireDeliveryMode.validateBurstHoldSeconds(burstHoldSeconds) == null) {
                return false
            }
        }
        if (topMode == WireDeliveryMode.DEFER && !hasWake) return false
        if (topMode == WireDeliveryMode.HOLD_BURST && (silent || wakeBucketAtMs != null)) {
            return false
        }
        if (topMode == WireDeliveryMode.NEXT_OPEN && silent) return false
        if (topMode == WireDeliveryMode.STANDARD && silent) return false
        if (wakeBucketAtMs != null && (silent || topMode in WAKE_FORBIDDEN_TOP_MODES)) {
            return false
        }
        if (
            silent &&
                (memberWakeBucketsMs.isNotEmpty() ||
                    normMemberModes.values.any { it != WireDeliveryMode.SILENT_NOW })
        ) {
            return false
        }
        return true
    }

    private fun validateMemberMaps(
        topMode: WireDeliveryMode?,
        normMemberModes: Map<String, WireDeliveryMode>,
    ): Boolean {
        for ((uid, sec) in memberBurstHoldSeconds) {
            if (WireDeliveryMode.validateBurstHoldSeconds(sec) == null) return false
            if ((normMemberModes[uid] ?: topMode) != WireDeliveryMode.HOLD_BURST) return false
        }
        for ((uid, normM) in normMemberModes) {
            if (
                normM == WireDeliveryMode.DEFER &&
                    wakeBucketAtMs == null &&
                    uid !in memberWakeBucketsMs
            ) {
                return false
            }
            if (normM in MEMBER_WAKE_FORBIDDEN_MODES && uid in memberWakeBucketsMs) return false
        }
        return memberWakeBucketsMs.keys.none { uid ->
            uid !in normMemberModes && topMode in IMPLICIT_WAKE_FORBIDDEN_TOP_MODES
        }
    }

    companion object {
        private val CONTROL_FORBIDDEN_MODES =
            setOf(
                WireDeliveryMode.DEFER,
                WireDeliveryMode.SILENT_NOW,
                WireDeliveryMode.STANDARD,
                WireDeliveryMode.NEXT_OPEN,
                WireDeliveryMode.HOLD_BURST,
            )
        private val WAKE_FORBIDDEN_TOP_MODES =
            setOf(
                WireDeliveryMode.STANDARD,
                WireDeliveryMode.CONTROL,
                WireDeliveryMode.SILENT_NOW,
                WireDeliveryMode.HOLD_BURST,
            )
        private val MEMBER_WAKE_FORBIDDEN_MODES =
            setOf(
                WireDeliveryMode.STANDARD,
                WireDeliveryMode.SILENT_NOW,
                WireDeliveryMode.HOLD_BURST,
            )
        private val IMPLICIT_WAKE_FORBIDDEN_TOP_MODES =
            setOf(
                WireDeliveryMode.STANDARD,
                WireDeliveryMode.CONTROL,
                WireDeliveryMode.SILENT_NOW,
            )
    }

    fun toCanonicalWireJson(): String {
        val entries = LinkedHashMap<String, CollabJsonValue>()
        entries["silent"] = CollabJsonValue.Bool(silent)
        deliveryMode?.let { entries["delivery_mode"] = CollabJsonValue.Str(it.wireName) }
        wakeBucketAtMs?.let {
            entries["wake_bucket_at"] = CollabJsonValue.Str(Instant.ofEpochMilli(it).toString())
        }
        burstHoldSeconds?.let {
            entries["burst_hold_seconds"] = CollabJsonValue.IntNum(it.toLong())
        }
        if (memberWakeBucketsMs.isNotEmpty()) {
            entries["member_wake_buckets"] =
                CollabJsonValue.Obj(
                    memberWakeBucketsMs.entries
                        .sortedBy { it.key }
                        .associate { (k, v) ->
                            k to CollabJsonValue.Str(Instant.ofEpochMilli(v).toString())
                        }
                )
        }
        if (memberDeliveryModes.isNotEmpty()) {
            entries["member_delivery_modes"] =
                CollabJsonValue.Obj(
                    memberDeliveryModes.entries
                        .sortedBy { it.key }
                        .associate { (k, v) -> k to CollabJsonValue.Str(v.wireName) }
                )
        }
        if (memberBurstHoldSeconds.isNotEmpty()) {
            entries["member_burst_hold_seconds"] =
                CollabJsonValue.Obj(
                    memberBurstHoldSeconds.entries
                        .sortedBy { it.key }
                        .associate { (k, v) -> k to CollabJsonValue.IntNum(v.toLong()) }
                )
        }
        return CollabJsonValue.Obj(entries).toCanonicalJson()
    }
}

/** Receiver-side wake routing outcome mirroring backend `enqueue_broadcast_pushes`. */
enum class GroupMemberWakeRouteKind(val wireName: String) {
    SUPPRESSED("suppressed"),
    SILENT("silent"),
    DEFERRED_BUCKET("deferred_bucket"),
    HOLD_BURST("hold_burst"),
    IMMEDIATE("immediate"),
}

/**
 * Per-member receiver wake deferral verdict matching backend `6dd65a6c` `enqueue_broadcast_pushes`.
 */
data class GroupMemberWakeDeferralVerdict(
    val route: GroupMemberWakeRouteKind,
    val wakeBucketAtMs: Long? = null,
    val burstHoldSeconds: Int? = null,
    val reason: String,
)

/**
 * Pure Groups v2 etiquette planner for outbound per-receiver wake/mode metadata and receiver-side
 * wake deferral parity with `vipi-backend` commit `6dd65a6c`.
 */
object GroupEtiquettePlanner {
    const val MAX_MEMBER_OVERRIDES = 500

    fun planBroadcast(
        etiquette: EtiquettePayload?,
        createdAtMs: Long,
        senderTz: String,
        members: List<GroupBroadcastMemberEtiquetteInput> = emptyList(),
        transportSilent: Boolean = false,
        isControl: Boolean = false,
    ): GroupBroadcastEtiquetteWirePlan {
        if (isControl) {
            return GroupBroadcastEtiquetteWirePlan(isControl = true, silent = true)
        }
        if (etiquette == null) {
            return GroupBroadcastEtiquetteWirePlan(
                silent = transportSilent,
                deliveryMode = if (transportSilent) WireDeliveryMode.SILENT_NOW else null,
            )
        }
        return when (etiquette.mode) {
            EtiquetteMode.SILENT ->
                GroupBroadcastEtiquetteWirePlan(
                    silent = true,
                    deliveryMode = WireDeliveryMode.SILENT_NOW,
                )
            EtiquetteMode.HOLD_BURST -> planHoldBurstBroadcast(etiquette, createdAtMs, members)
            EtiquetteMode.DEFER -> planDeferredBroadcast(etiquette, createdAtMs, senderTz, members)
            EtiquetteMode.STANDARD,
            EtiquetteMode.URGENT_KNOCK,
            EtiquetteMode.DIGEST ->
                GroupBroadcastEtiquetteWirePlan(
                    silent = transportSilent,
                    deliveryMode = if (transportSilent) WireDeliveryMode.SILENT_NOW else null,
                )
        }
    }

    private fun planHoldBurstBroadcast(
        etiquette: EtiquettePayload,
        createdAtMs: Long,
        members: List<GroupBroadcastMemberEtiquetteInput>,
    ): GroupBroadcastEtiquetteWirePlan {
        val topHold = HoldBurstCoalescer.clampHoldSeconds(etiquette.burstHoldSec)
        val memberWakes = LinkedHashMap<String, Long>()
        val memberModes = LinkedHashMap<String, WireDeliveryMode>()
        val memberHolds = LinkedHashMap<String, Int>()
        for (member in members.take(MAX_MEMBER_OVERRIDES)) {
            val uid = parseCanonicalUuid(member.memberId)?.toString() ?: continue
            val expMode = member.explicitMode?.takeIf { it.isAllowedForGroupMember }
            when (expMode?.normalizedForBackend()) {
                WireDeliveryMode.SILENT_NOW -> memberModes[uid] = WireDeliveryMode.SILENT_NOW
                WireDeliveryMode.STANDARD -> memberModes[uid] = WireDeliveryMode.STANDARD
                WireDeliveryMode.NEXT_OPEN -> {
                    memberModes[uid] = WireDeliveryMode.NEXT_OPEN
                    resolveMemberBucketMs(EtiquetteBucket.NEXT_OPEN, createdAtMs, member)?.let {
                        memberWakes[uid] = it
                    }
                }
                WireDeliveryMode.DEFER -> {
                    resolveMemberBucketMs(EtiquetteBucket.NEXT_OPEN, createdAtMs, member)?.let {
                        memberModes[uid] = WireDeliveryMode.DEFER
                        memberWakes[uid] = it
                    }
                }
                WireDeliveryMode.HOLD_BURST,
                null -> {
                    if (member.explicitBurstHoldSec != null) {
                        val clamped =
                            HoldBurstCoalescer.clampHoldSeconds(member.explicitBurstHoldSec)
                        if (clamped != topHold) {
                            memberHolds[uid] = clamped
                        }
                    }
                }
                WireDeliveryMode.CONTROL,
                WireDeliveryMode.IMMEDIATE,
                WireDeliveryMode.SILENT -> Unit
            }
        }
        return GroupBroadcastEtiquetteWirePlan(
            silent = false,
            deliveryMode = WireDeliveryMode.HOLD_BURST,
            wakeBucketAtMs = null,
            burstHoldSeconds = topHold,
            memberWakeBucketsMs = memberWakes,
            memberDeliveryModes = memberModes,
            memberBurstHoldSeconds = memberHolds,
        )
    }

    private fun planDeferredBroadcast(
        etiquette: EtiquettePayload,
        createdAtMs: Long,
        senderTz: String,
        members: List<GroupBroadcastMemberEtiquetteInput>,
    ): GroupBroadcastEtiquetteWirePlan {
        val bucket = etiquette.bucket
        val isNextOpen = bucket == EtiquetteBucket.NEXT_OPEN
        val memberWakes = LinkedHashMap<String, Long>()
        val memberModes = LinkedHashMap<String, WireDeliveryMode>()
        val memberHolds = LinkedHashMap<String, Int>()

        for (member in members.take(MAX_MEMBER_OVERRIDES)) {
            val uid = parseCanonicalUuid(member.memberId)?.toString() ?: continue
            val expMode = member.explicitMode?.takeIf { it.isAllowedForGroupMember }
            when (expMode?.normalizedForBackend()) {
                WireDeliveryMode.SILENT_NOW -> {
                    memberModes[uid] = WireDeliveryMode.SILENT_NOW
                }
                WireDeliveryMode.STANDARD -> {
                    memberModes[uid] = WireDeliveryMode.STANDARD
                }
                WireDeliveryMode.HOLD_BURST -> {
                    memberModes[uid] = WireDeliveryMode.HOLD_BURST
                    memberHolds[uid] =
                        HoldBurstCoalescer.clampHoldSeconds(member.explicitBurstHoldSec)
                }
                WireDeliveryMode.NEXT_OPEN,
                WireDeliveryMode.DEFER,
                null -> {
                    if (bucket != null && bucket != EtiquetteBucket.CUSTOM) {
                        resolveMemberBucketMs(bucket, createdAtMs, member)?.let {
                            memberWakes[uid] = it
                        }
                    }
                }
                WireDeliveryMode.CONTROL,
                WireDeliveryMode.IMMEDIATE,
                WireDeliveryMode.SILENT -> Unit
            }
        }

        val defaultWakeMs: Long? =
            if (isNextOpen) {
                etiquette.deliverAlertAtMs?.let {
                    PushWakeScheduleMath.quantizeTo30MinUtcBucket(it, createdAtMs)
                }
            } else {
                val targetMs =
                    etiquette.deliverAlertAtMs
                        ?: bucket
                            ?.takeIf { it != EtiquetteBucket.CUSTOM }
                            ?.let { b ->
                                val cleanSenderTz =
                                    PeerTimezoneHint.normalizeZoneId(senderTz) ?: "UTC"
                                EtiquetteSlotResolver.resolveBucket(
                                        bucket = b,
                                        nowMs = createdAtMs,
                                        senderTz = cleanSenderTz,
                                        peerRoutineHint = null,
                                        peerTimezoneId = etiquette.targetTz ?: cleanSenderTz,
                                    )
                                    .deliverAlertAtMs
                            }
                targetMs?.let { PushWakeScheduleMath.quantizeTo30MinUtcBucket(it, createdAtMs) }
            }

        val topMode = if (isNextOpen) WireDeliveryMode.NEXT_OPEN else WireDeliveryMode.DEFER
        return GroupBroadcastEtiquetteWirePlan(
            silent = false,
            deliveryMode = topMode,
            wakeBucketAtMs = defaultWakeMs,
            burstHoldSeconds = null,
            memberWakeBucketsMs = memberWakes,
            memberDeliveryModes = memberModes,
            memberBurstHoldSeconds = memberHolds,
        )
    }

    private fun resolveMemberBucketMs(
        bucket: EtiquetteBucket,
        createdAtMs: Long,
        member: GroupBroadcastMemberEtiquetteInput,
    ): Long? {
        val validHint = member.routineHint?.validated()?.takeIf { it.enabled && it.tz != null }
        val cleanTz = validHint?.tz ?: PeerTimezoneHint.normalizeZoneId(member.tz) ?: return null
        val slot =
            EtiquetteSlotResolver.resolveBucket(
                bucket = bucket,
                nowMs = createdAtMs,
                senderTz = cleanTz,
                peerRoutineHint = validHint,
                peerTimezoneId = cleanTz,
            )
        return PushWakeScheduleMath.quantizeTo30MinUtcBucket(slot.deliverAlertAtMs, createdAtMs)
    }

    /**
     * Pure receiver wake-deferral router mirroring
     * `vipi/groups/broadcast.py::enqueue_broadcast_pushes` in backend `6dd65a6c` for a single group
     * member device.
     */
    fun resolveReceiverWakeDeferral(
        pushLevel: GroupPushLevel,
        isMentioned: Boolean,
        senderDefaultMode: WireDeliveryMode?,
        senderMemberMode: WireDeliveryMode?,
        senderDefaultWakeBucketMs: Long?,
        senderMemberWakeBucketMs: Long?,
        senderBurstHoldSeconds: Int?,
        cursorPreference: GroupEtiquettePreference,
        devicePreference: GroupEtiquettePreference,
        nowMs: Long,
        activeQuietWindowEndMs: Long? = null,
    ): GroupMemberWakeDeferralVerdict {
        if (pushLevel == GroupPushLevel.MUTED) {
            return GroupMemberWakeDeferralVerdict(
                route = GroupMemberWakeRouteKind.SUPPRESSED,
                reason = "push_level_muted",
            )
        }
        if (pushLevel == GroupPushLevel.MENTIONS && !isMentioned) {
            return GroupMemberWakeDeferralVerdict(
                route = GroupMemberWakeRouteKind.SUPPRESSED,
                reason = "mentions_only_unmatched",
            )
        }
        val senderMode = (senderMemberMode ?: senderDefaultMode)?.normalizedForBackend()
        if (senderMode == WireDeliveryMode.SILENT_NOW) {
            return GroupMemberWakeDeferralVerdict(
                route = GroupMemberWakeRouteKind.SILENT,
                reason = "sender_silent",
            )
        }
        if (cursorPreference.mode == GroupEtiquettePreferenceMode.SILENT) {
            return GroupMemberWakeDeferralVerdict(
                route = GroupMemberWakeRouteKind.SILENT,
                reason = "cursor_etiquette_silent",
            )
        }
        if (devicePreference.mode == GroupEtiquettePreferenceMode.SILENT) {
            return GroupMemberWakeDeferralVerdict(
                route = GroupMemberWakeRouteKind.SILENT,
                reason = "device_etiquette_silent",
            )
        }
        val explicitWake =
            senderMemberWakeBucketMs
                ?: if (
                    senderMode == null ||
                        senderMode == WireDeliveryMode.DEFER ||
                        senderMode == WireDeliveryMode.NEXT_OPEN
                ) {
                    senderDefaultWakeBucketMs
                } else {
                    null
                }
        if (explicitWake != null) {
            val finalWake =
                if (activeQuietWindowEndMs != null && activeQuietWindowEndMs > explicitWake) {
                    PushWakeScheduleMath.quantizeTo30MinUtcBucket(activeQuietWindowEndMs, nowMs)
                } else {
                    explicitWake
                }
            return GroupMemberWakeDeferralVerdict(
                route = GroupMemberWakeRouteKind.DEFERRED_BUCKET,
                wakeBucketAtMs = finalWake,
                reason = "explicit_wake_bucket",
            )
        }
        if (activeQuietWindowEndMs != null && activeQuietWindowEndMs > nowMs) {
            val qBucket =
                PushWakeScheduleMath.quantizeTo30MinUtcBucket(activeQuietWindowEndMs, nowMs)
            return GroupMemberWakeDeferralVerdict(
                route = GroupMemberWakeRouteKind.DEFERRED_BUCKET,
                wakeBucketAtMs = qBucket,
                reason = "device_quiet_window_override",
            )
        }
        val burstTriggered =
            senderMode == WireDeliveryMode.HOLD_BURST ||
                cursorPreference.mode == GroupEtiquettePreferenceMode.HOLD_BURST ||
                devicePreference.mode == GroupEtiquettePreferenceMode.HOLD_BURST
        if (burstTriggered) {
            val sHold =
                if (senderMode == WireDeliveryMode.HOLD_BURST) {
                    HoldBurstCoalescer.clampHoldSeconds(senderBurstHoldSeconds)
                } else 0
            val cHold = cursorPreference.effectiveBurstHoldSeconds ?: 0
            val dHold = devicePreference.effectiveBurstHoldSeconds ?: 0
            val resolvedHold =
                HoldBurstCoalescer.clampHoldSeconds(maxOf(sHold, cHold, dHold).takeIf { it > 0 })
            return GroupMemberWakeDeferralVerdict(
                route = GroupMemberWakeRouteKind.HOLD_BURST,
                burstHoldSeconds = resolvedHold,
                reason = "hold_burst_scheduled",
            )
        }
        return GroupMemberWakeDeferralVerdict(
            route = GroupMemberWakeRouteKind.IMMEDIATE,
            reason = "immediate_wake",
        )
    }
}

/**
 * Pure parser for backend `push/providers.py` wake/burst push metadata (`kind`, `wake`,
 * `wake_version`, `urgency`, `burst_count`), shared identically across Android FCM and iOS
 * APNs/NSE.
 */
data class PushWakeNotificationMetadata(
    val isInboxChanged: Boolean,
    val isWakeV1: Boolean,
    val burstCount: Int?,
) {
    val isHoldBurstWake: Boolean
        get() = isWakeV1 && burstCount != null

    companion object {
        private val WAKE_V1_KINDS = setOf("wake-v1", "wake_v1", "deferred_wake", "wake")
        private val WAKE_V1_VALUES = setOf("wake-v1", "wake_v1")
        private val WAKE_V1_URGENCIES = setOf("wake-v1", "wake_v1", "deferred_wake")

        fun isWakeV1Kind(kind: String?): Boolean {
            val clean = kind?.trim()?.takeIf { it.isNotEmpty() } ?: return false
            return clean in WAKE_V1_KINDS
        }

        fun parse(fields: Map<String, String?>): PushWakeNotificationMetadata {
            val kind = fields["kind"]?.trim()
            val wake = fields["wake"]?.trim()
            val wakeVersion = fields["wake_version"]?.trim()
            val urgency = fields["urgency"]?.trim()
            val isWake =
                isWakeV1Kind(kind) ||
                    (wake != null && wake in WAKE_V1_VALUES) ||
                    (wakeVersion != null && wakeVersion in WAKE_V1_VALUES) ||
                    (urgency != null && urgency in WAKE_V1_URGENCIES)
            val parsedBurst = fields["burst_count"]?.trim()?.toIntOrNull()?.takeIf { it >= 1 }
            return PushWakeNotificationMetadata(
                isInboxChanged = kind == "inbox_changed",
                isWakeV1 = isWake,
                burstCount = parsedBurst,
            )
        }
    }
}
