package co.fallsoft.vipi.etiquette

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.PeerTimezoneCalculator
import co.fallsoft.vipi.chat.PeerTimezoneHint
import co.fallsoft.vipi.chat.parseCanonicalUuid
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

/** Wire mode under `ChatPayload.etiquette.mode`. */
enum class EtiquetteMode(val wireName: String) {
    STANDARD("standard"),
    SILENT("silent"),
    DEFER("defer"),
    URGENT_KNOCK("urgent_knock"),
    HOLD_BURST("hold_burst"),
    DIGEST("digest");

    companion object {
        fun fromWire(raw: String?): EtiquetteMode? = entries.firstOrNull { it.wireName == raw }
    }
}

/** Named receiver-local bucket under `ChatPayload.etiquette.bucket`. */
enum class EtiquetteBucket(val wireName: String, val fixedDefaultMin: Int?) {
    NEXT_OPEN("next_open", fixedDefaultMin = null),
    MID_MORNING("mid_morning", fixedDefaultMin = 570),
    LUNCH("lunch", fixedDefaultMin = 750),
    AFTER_WORK("after_work", fixedDefaultMin = 1080),
    EVENING("evening", fixedDefaultMin = 1200),
    TOMORROW_MORNING("tomorrow_morning", fixedDefaultMin = 540),
    CUSTOM("custom", fixedDefaultMin = null);

    companion object {
        fun fromWire(raw: String?): EtiquetteBucket? = entries.firstOrNull { it.wireName == raw }
    }
}

/**
 * Validated E2EE `ChatPayload.etiquette` model.
 *
 * Deferred visible messages ALWAYS stay at `required_chat_features_version == 0` so they are never
 * subject to the 64/pair/7d non-timeline control cap or guest lockout.
 */
data class EtiquettePayload(
    val version: Int = VERSION,
    val mode: EtiquetteMode,
    val bucket: EtiquetteBucket? = null,
    val deliverAlertAtMs: Long? = null,
    val targetTz: String? = null,
    val burstGroupId: String? = null,
    val burstHoldSec: Int? = null,
    val note: String? = null,
) {
    val requiredChatFeaturesVersion: Int
        get() = REQUIRED_CHAT_FEATURES_VERSION

    fun clamped(createdAtMs: Long): EtiquettePayload {
        val clampedDeliver = deliverAlertAtMs?.let {
            min(max(it, createdAtMs), createdAtMs + MAX_DEFER_HORIZON_MS)
        }
        val cleanTz = PeerTimezoneHint.normalizeZoneId(targetTz)
        val cleanBurstId = burstGroupId?.let { parseCanonicalUuid(it)?.toString() }
        val clampedBurstSec = burstHoldSec?.coerceIn(MIN_BURST_HOLD_SEC, MAX_BURST_HOLD_SEC)
        return copy(
            deliverAlertAtMs = clampedDeliver,
            targetTz = cleanTz,
            burstGroupId = cleanBurstId,
            burstHoldSec = clampedBurstSec,
            note = null,
        )
    }

    fun toCanonicalJson(): String =
        CollabJsonValue.Obj(
                mapOf(
                    "version" to CollabJsonValue.IntNum(version.toLong()),
                    "mode" to CollabJsonValue.Str(mode.wireName),
                    "bucket" to
                        (bucket?.let { CollabJsonValue.Str(it.wireName) } ?: CollabJsonValue.Null),
                    "deliver_alert_at_ms" to
                        (deliverAlertAtMs?.let { CollabJsonValue.IntNum(it) }
                            ?: CollabJsonValue.Null),
                    "target_tz" to
                        (targetTz?.let { CollabJsonValue.Str(it) } ?: CollabJsonValue.Null),
                    "burst_group_id" to
                        (burstGroupId?.let { CollabJsonValue.Str(it) } ?: CollabJsonValue.Null),
                    "burst_hold_sec" to
                        (burstHoldSec?.let { CollabJsonValue.IntNum(it.toLong()) }
                            ?: CollabJsonValue.Null),
                    "note" to CollabJsonValue.Null,
                )
            )
            .toCanonicalJson()

    companion object {
        const val FIELD_NAME = "etiquette"
        const val VERSION = 1
        const val REQUIRED_CHAT_FEATURES_VERSION = 0
        const val MIN_CUSTOM_LEAD_MS = 300_000L
        const val MAX_DEFER_HORIZON_MS = 172_800_000L
        const val MIN_BURST_HOLD_SEC = 90
        const val MAX_BURST_HOLD_SEC = 180
        const val DEFAULT_BURST_HOLD_SEC = 90
        const val MAX_BURST_CAP_MS = 180_000L

        fun fallbackMode(transportSilent: Boolean): EtiquetteMode =
            if (transportSilent) EtiquetteMode.SILENT else EtiquetteMode.STANDARD

        /**
         * Fault-tolerant wire decode: unknown `mode` falls back to `silent` when [transportSilent]
         * is `true`, else `standard` (never rings unexpectedly).
         */
        fun decodeWire(
            json: String,
            createdAtMs: Long,
            transportSilent: Boolean,
        ): DecodedEtiquetteResult {
            val fallback = fallbackMode(transportSilent)
            val obj =
                CollabJsonValue.parse(json) as? CollabJsonValue.Obj
                    ?: return DecodedEtiquetteResult(null, fallback)
            val version = obj.entries["version"]?.asLongOrNull()?.toInt()
            val rawMode = obj.entries["mode"]?.asStringOrNull()
            if (version != VERSION || rawMode == null) {
                return DecodedEtiquetteResult(null, fallback)
            }
            val mode = EtiquetteMode.fromWire(rawMode) ?: fallback
            val bucket =
                decodeOptionalBucket(obj.entries["bucket"])
                    ?: return DecodedEtiquetteResult(null, fallback)
            val rawDeliver =
                decodeOptionalLong(obj.entries["deliver_alert_at_ms"])
                    ?: return DecodedEtiquetteResult(null, fallback)
            val rawTz =
                decodeOptionalString(obj.entries["target_tz"])
                    ?: return DecodedEtiquetteResult(null, fallback)
            val rawBurstId =
                decodeOptionalBurstUuid(obj.entries["burst_group_id"])
                    ?: return DecodedEtiquetteResult(null, fallback)
            val rawBurstSec =
                decodeOptionalBurstSec(obj.entries["burst_hold_sec"])
                    ?: return DecodedEtiquetteResult(null, fallback)

            if (mode == EtiquetteMode.DEFER && rawDeliver.value == null && bucket.value == null) {
                return DecodedEtiquetteResult(null, fallback)
            }
            if (
                mode == EtiquetteMode.HOLD_BURST &&
                    (rawBurstId.value == null || rawBurstSec.value == null)
            ) {
                return DecodedEtiquetteResult(null, fallback)
            }
            val normalized =
                EtiquettePayload(
                        version = VERSION,
                        mode = mode,
                        bucket = bucket.value,
                        deliverAlertAtMs = rawDeliver.value,
                        targetTz = rawTz.value,
                        burstGroupId = rawBurstId.value,
                        burstHoldSec = rawBurstSec.value,
                        note = null,
                    )
                    .clamped(createdAtMs)
            return DecodedEtiquetteResult(payload = normalized, effectiveMode = normalized.mode)
        }

        private data class Boxed<T>(val value: T?)

        private fun decodeOptionalBucket(raw: CollabJsonValue?): Boxed<EtiquetteBucket>? =
            when (raw) {
                null,
                CollabJsonValue.Null -> Boxed(null)
                is CollabJsonValue.Str -> Boxed(EtiquetteBucket.fromWire(raw.value))
                else -> null
            }

        private fun decodeOptionalLong(raw: CollabJsonValue?): Boxed<Long>? =
            when (raw) {
                null,
                CollabJsonValue.Null -> Boxed(null)
                else -> raw.asLongOrNull()?.let { Boxed(it) }
            }

        private fun decodeOptionalString(raw: CollabJsonValue?): Boxed<String>? =
            when (raw) {
                null,
                CollabJsonValue.Null -> Boxed(null)
                is CollabJsonValue.Str -> Boxed(raw.value)
                else -> null
            }

        private fun decodeOptionalBurstUuid(raw: CollabJsonValue?): Boxed<String>? =
            when (raw) {
                null,
                CollabJsonValue.Null -> Boxed(null)
                is CollabJsonValue.Str ->
                    parseCanonicalUuid(raw.value)?.let { Boxed(it.toString()) }
                else -> null
            }

        private fun decodeOptionalBurstSec(raw: CollabJsonValue?): Boxed<Int>? =
            when (raw) {
                null,
                CollabJsonValue.Null -> Boxed(null)
                else -> {
                    val sec = raw.asLongOrNull()?.toInt()
                    if (sec != null && sec in MIN_BURST_HOLD_SEC..MAX_BURST_HOLD_SEC) {
                        Boxed(sec)
                    } else {
                        null
                    }
                }
            }
    }
}

/** Fault-tolerant decode result pairing validated [payload] with [effectiveMode]. */
data class DecodedEtiquetteResult(
    val payload: EtiquettePayload?,
    val effectiveMode: EtiquetteMode,
)

/** Validation result for `"Pick a time…"` (`[+5m, +48h]`). */
data class CustomPickTimeValidation(
    val isValid: Boolean,
    val clampedMs: Long?,
    val errorCode: String?,
)

/** Row kind inside the 5-row long-press Send Etiquette sheet. */
enum class EtiquetteSheetRowKind(val wireName: String) {
    SILENT_NOW("silent_now"),
    NEXT_OPEN("next_open"),
    MID_MORNING("mid_morning"),
    LUNCH("lunch"),
    AFTER_WORK("after_work"),
    EVENING("evening"),
    TOMORROW_MORNING("tomorrow_morning"),
    PICK_A_TIME("pick_a_time"),
}

/** Single row descriptor for the 5-row Etiquette sheet. */
data class EtiquetteSheetRow(
    val kind: EtiquetteSheetRowKind,
    val deliverAlertAtMs: Long?,
    val targetTz: String?,
)

/** Resolved bucket timestamp + target IANA timezone. */
data class ResolvedEtiquetteSlot(
    val bucket: EtiquetteBucket,
    val deliverAlertAtMs: Long,
    val targetTz: String,
)

/** Group member input for Groups v2 per-member local-TZ bucket resolution. */
data class GroupEtiquetteMemberInput(
    val memberId: String,
    val tz: String,
    val routineHint: PeerRoutineHint? = null,
)

/** Per-member resolved delivery & coarse 30-min UTC wake bucket for Groups v2. */
data class GroupEtiquetteMemberResolution(
    val memberId: String,
    val deliverAlertAtMs: Long,
    val wakeBucketUtcMs: Long,
)

/**
 * Evolved composer Whisper Pill state (1:1 trusted peer in routine hold or `>= 2h` quiet hours).
 */
data class WhisperPillEvaluation(
    val isVisible: Boolean,
    val reason: String?,
    val holdUntilMs: Long?,
    val localizedClockLabel: String?,
)

/** Resolves named buckets, 5-row composer menus, and Groups v2 per-member etiquette slots. */
object EtiquetteSlotResolver {
    private const val DEFAULT_MORNING_OPEN_MIN = 540
    private const val TIMEZONE_QUIET_END_MIN = 420

    fun validateCustomPickTime(nowMs: Long, pickedMs: Long): CustomPickTimeValidation {
        if (pickedMs < nowMs + EtiquettePayload.MIN_CUSTOM_LEAD_MS) {
            return CustomPickTimeValidation(
                isValid = false,
                clampedMs = null,
                errorCode = "too_soon",
            )
        }
        if (pickedMs > nowMs + EtiquettePayload.MAX_DEFER_HORIZON_MS) {
            return CustomPickTimeValidation(
                isValid = false,
                clampedMs = null,
                errorCode = "exceeds_max_horizon",
            )
        }
        return CustomPickTimeValidation(isValid = true, clampedMs = pickedMs, errorCode = null)
    }

    /** Resolves a named [bucket] using `routine_hint` -> `timezone_hint` -> sender TZ defaults. */
    fun resolveBucket(
        bucket: EtiquetteBucket,
        nowMs: Long,
        senderTz: String,
        peerRoutineHint: PeerRoutineHint? = null,
        peerTimezoneId: String? = null,
    ): ResolvedEtiquetteSlot {
        require(bucket != EtiquetteBucket.CUSTOM) { "Use validateCustomPickTime for CUSTOM bucket" }
        val activeHint = peerRoutineHint?.validated()?.takeIf { it.enabled && it.tz != null }
        val cleanPeerTz = PeerTimezoneHint.normalizeZoneId(peerTimezoneId)
        val cleanSenderTz = PeerTimezoneHint.normalizeZoneId(senderTz) ?: "UTC"
        val effectiveTz = activeHint?.tz ?: cleanPeerTz ?: cleanSenderTz
        val zone = ZoneId.of(effectiveTz)

        val resolvedMs =
            when (bucket) {
                EtiquetteBucket.NEXT_OPEN ->
                    resolveNextOpenMs(nowMs, zone, activeHint, hasPeerTz = cleanPeerTz != null)
                EtiquetteBucket.TOMORROW_MORNING -> resolveTomorrowMorningMs(nowMs, zone)
                EtiquetteBucket.MID_MORNING,
                EtiquetteBucket.LUNCH,
                EtiquetteBucket.AFTER_WORK,
                EtiquetteBucket.EVENING ->
                    resolveNamedDailyBucketMs(bucket, nowMs, zone, activeHint)
                EtiquetteBucket.CUSTOM -> nowMs + EtiquettePayload.MIN_CUSTOM_LEAD_MS
            }
        val clamped = min(max(resolvedMs, nowMs), nowMs + EtiquettePayload.MAX_DEFER_HORIZON_MS)
        return ResolvedEtiquetteSlot(
            bucket = bucket,
            deliverAlertAtMs = clamped,
            targetTz = effectiveTz,
        )
    }

    private fun hintToSchedule(hint: PeerRoutineHint, tz: String): LocalRoutineSchedule {
        val blocks =
            hint.windows.mapIndexed { idx, w ->
                LocalRoutineBlock(
                    id = "hint-$idx",
                    kind = w.kind,
                    zone =
                        if (w.kind == RoutineWindowKind.DOWNTIME) VipiTownZone.SLEEPING
                        else VipiTownZone.WORK,
                    vibe = VipiTownVibe.QUIET,
                    days = w.days,
                    startMin = w.startMin,
                    endMin = w.endMin,
                )
            }
        return LocalRoutineSchedule(tz = tz, blocks = blocks)
    }

    private fun resolveNextOpenMs(
        nowMs: Long,
        zone: ZoneId,
        activeHint: PeerRoutineHint?,
        hasPeerTz: Boolean,
    ): Long {
        if (activeHint != null && activeHint.tz != null) {
            val schedule = hintToSchedule(activeHint, activeHint.tz)
            val eval = LocalRoutineEngine.evaluate(schedule, nowMs)
            if (eval.isAlertHolding && eval.holdEndsAtMs != null && eval.holdEndsAtMs > nowMs) {
                return eval.holdEndsAtMs
            }
            val hasDowntime = activeHint.windows.any { it.kind == RoutineWindowKind.DOWNTIME }
            val localHour = Instant.ofEpochMilli(nowMs).atZone(zone).hour
            if (!hasDowntime && PeerTimezoneCalculator.isQuietHour(localHour)) {
                return nextOccurrenceAfter(nowMs, zone, TIMEZONE_QUIET_END_MIN)
            }
            return nextOccurrenceAfter(nowMs, zone, DEFAULT_MORNING_OPEN_MIN)
        }
        if (hasPeerTz) {
            val localHour = Instant.ofEpochMilli(nowMs).atZone(zone).hour
            if (PeerTimezoneCalculator.isQuietHour(localHour)) {
                return nextOccurrenceAfter(nowMs, zone, TIMEZONE_QUIET_END_MIN)
            }
        }
        return nextOccurrenceAfter(nowMs, zone, DEFAULT_MORNING_OPEN_MIN)
    }

    private fun resolveTomorrowMorningMs(nowMs: Long, zone: ZoneId): Long {
        val tomorrow = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().plusDays(1)
        val candidate =
            LocalRoutineEngine.resolveLocalDateMinuteMs(tomorrow, DEFAULT_MORNING_OPEN_MIN, zone)
        return if (candidate > nowMs) {
            candidate
        } else {
            LocalRoutineEngine.resolveLocalDateMinuteMs(
                tomorrow.plusDays(1),
                DEFAULT_MORNING_OPEN_MIN,
                zone,
            )
        }
    }

    private fun minuteForBucketOnDay(
        bucket: EtiquetteBucket,
        isoDay: Int,
        activeHint: PeerRoutineHint?,
    ): Int {
        val matchKind =
            when (bucket) {
                EtiquetteBucket.LUNCH -> RoutineWindowKind.LUNCH
                EtiquetteBucket.AFTER_WORK -> RoutineWindowKind.AFTER_WORK
                else -> null
            }
        if (matchKind != null && activeHint != null) {
            val win =
                activeHint.windows.firstOrNull {
                    it.kind == matchKind && WeekdayMask.containsIsoDay(it.days, isoDay)
                }
            if (win != null) return win.startMin.coerceIn(0, 1439)
        }
        return bucket.fixedDefaultMin ?: DEFAULT_MORNING_OPEN_MIN
    }

    private fun resolveNamedDailyBucketMs(
        bucket: EtiquetteBucket,
        nowMs: Long,
        zone: ZoneId,
        activeHint: PeerRoutineHint?,
    ): Long {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        for (offset in 0L..2L) {
            val date = today.plusDays(offset)
            val minute = minuteForBucketOnDay(bucket, date.dayOfWeek.value, activeHint)
            val candidate = LocalRoutineEngine.resolveLocalDateMinuteMs(date, minute, zone)
            if (candidate > nowMs) return candidate
        }
        return nowMs + EtiquettePayload.MIN_CUSTOM_LEAD_MS
    }

    private fun nextOccurrenceAfter(nowMs: Long, zone: ZoneId, minuteOfDay: Int): Long {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        for (offset in 0L..2L) {
            val candidate =
                LocalRoutineEngine.resolveLocalDateMinuteMs(
                    today.plusDays(offset),
                    minuteOfDay,
                    zone,
                )
            if (candidate > nowMs) return candidate
        }
        return nowMs + EtiquettePayload.MIN_CUSTOM_LEAD_MS
    }

    /**
     * Builds the compact 5-row long-press Send Etiquette sheet:
     * 1. `silent_now`
     * 2. `next_open` 3 & 4. Next 2 distinct upcoming named slots (`>= nowMs + 5m`, deduped against
     *    `next_open`)
     * 5. `pick_a_time`
     */
    fun buildComposerSheetRows(
        nowMs: Long,
        senderTz: String,
        peerRoutineHint: PeerRoutineHint? = null,
        peerTimezoneId: String? = null,
    ): List<EtiquetteSheetRow> {
        val nextOpen =
            resolveBucket(
                EtiquetteBucket.NEXT_OPEN,
                nowMs,
                senderTz,
                peerRoutineHint,
                peerTimezoneId,
            )
        val targetTz = nextOpen.targetTz
        val zone = ZoneId.of(targetTz)
        val activeHint = peerRoutineHint?.validated()?.takeIf { it.enabled && it.tz != null }
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val tomorrow = today.plusDays(1)
        val minEligibleMs = nowMs + EtiquettePayload.MIN_CUSTOM_LEAD_MS
        val maxEligibleMs = nowMs + EtiquettePayload.MAX_DEFER_HORIZON_MS

        val rawCandidates = buildNamedCandidates(today, tomorrow, zone, activeHint)
        val picked = ArrayList<EtiquetteSheetRow>(2)
        val usedTimestamps = HashSet<Long>()
        usedTimestamps.add(nextOpen.deliverAlertAtMs)
        for ((kind, ts) in rawCandidates) {
            if (ts in minEligibleMs..maxEligibleMs && usedTimestamps.add(ts)) {
                picked.add(EtiquetteSheetRow(kind, ts, targetTz))
                if (picked.size == 2) break
            }
        }

        return buildList(5) {
            add(EtiquetteSheetRow(EtiquetteSheetRowKind.SILENT_NOW, null, null))
            add(
                EtiquetteSheetRow(
                    EtiquetteSheetRowKind.NEXT_OPEN,
                    nextOpen.deliverAlertAtMs,
                    targetTz,
                )
            )
            addAll(picked)
            add(EtiquetteSheetRow(EtiquetteSheetRowKind.PICK_A_TIME, null, targetTz))
        }
    }

    private fun buildNamedCandidates(
        today: java.time.LocalDate,
        tomorrow: java.time.LocalDate,
        zone: ZoneId,
        activeHint: PeerRoutineHint?,
    ): List<Pair<EtiquetteSheetRowKind, Long>> {
        fun slot(date: java.time.LocalDate, bucket: EtiquetteBucket): Long {
            val minute = minuteForBucketOnDay(bucket, date.dayOfWeek.value, activeHint)
            return LocalRoutineEngine.resolveLocalDateMinuteMs(date, minute, zone)
        }
        return listOf(
            EtiquetteSheetRowKind.MID_MORNING to slot(today, EtiquetteBucket.MID_MORNING),
            EtiquetteSheetRowKind.LUNCH to slot(today, EtiquetteBucket.LUNCH),
            EtiquetteSheetRowKind.AFTER_WORK to slot(today, EtiquetteBucket.AFTER_WORK),
            EtiquetteSheetRowKind.EVENING to slot(today, EtiquetteBucket.EVENING),
            EtiquetteSheetRowKind.TOMORROW_MORNING to
                LocalRoutineEngine.resolveLocalDateMinuteMs(
                    tomorrow,
                    DEFAULT_MORNING_OPEN_MIN,
                    zone,
                ),
            EtiquetteSheetRowKind.MID_MORNING to slot(tomorrow, EtiquetteBucket.MID_MORNING),
            EtiquetteSheetRowKind.LUNCH to slot(tomorrow, EtiquetteBucket.LUNCH),
            EtiquetteSheetRowKind.AFTER_WORK to slot(tomorrow, EtiquetteBucket.AFTER_WORK),
        )
    }

    /** Resolves a named bucket locally per Groups v2 member's own IANA timezone. */
    fun resolveGroupV2Members(
        bucket: EtiquetteBucket,
        createdAtMs: Long,
        members: List<GroupEtiquetteMemberInput>,
    ): List<GroupEtiquetteMemberResolution> = members.map { member ->
        val cleanMemberTz = PeerTimezoneHint.normalizeZoneId(member.tz) ?: "UTC"
        val slot =
            resolveBucket(
                bucket = bucket,
                nowMs = createdAtMs,
                senderTz = cleanMemberTz,
                peerRoutineHint = member.routineHint,
                peerTimezoneId = cleanMemberTz,
            )
        val wakeBucket =
            PushWakeScheduleMath.quantizeTo30MinUtcBucket(slot.deliverAlertAtMs, createdAtMs)
        GroupEtiquetteMemberResolution(
            memberId = member.memberId,
            deliverAlertAtMs = slot.deliverAlertAtMs,
            wakeBucketUtcMs = wakeBucket,
        )
    }

    /**
     * Evaluates the evolved single-line composer Whisper Pill before send (strictly gated by
     * [trust]; supports same-timezone `routine_hint` focus/downtime as well as `>= 2h` cross-TZ
     * quiet hours).
     */
    fun evaluateWhisperPill(
        nowMs: Long,
        senderTz: String,
        peerName: String,
        localeIdentifier: String,
        peerRoutineHint: PeerRoutineHint?,
        peerTimezoneId: String?,
        trust: EtiquetteTrustContext,
    ): WhisperPillEvaluation {
        if (!trust.canShareOrAcceptProfileHints) {
            return WhisperPillEvaluation(false, null, null, null)
        }
        val cleanSenderTz = PeerTimezoneHint.normalizeZoneId(senderTz) ?: "UTC"
        val senderZone = ZoneId.of(cleanSenderTz)
        val activeHint = peerRoutineHint?.validated()?.takeIf { it.enabled && it.tz != null }
        if (activeHint != null && activeHint.tz != null) {
            val schedule = hintToSchedule(activeHint, activeHint.tz)
            val eval = LocalRoutineEngine.evaluate(schedule, nowMs)
            if (eval.isAlertHolding && eval.holdEndsAtMs != null && eval.holdEndsAtMs > nowMs) {
                val peerZdt = Instant.ofEpochMilli(nowMs).atZone(ZoneId.of(activeHint.tz))
                val clock =
                    String.format(java.util.Locale.ROOT, "%02d:%02d", peerZdt.hour, peerZdt.minute)
                val label =
                    PeerTimezoneCalculator.formatLabelForPeer(clock, peerName, localeIdentifier)
                val reason =
                    if (eval.activeKind == RoutineWindowKind.DOWNTIME) "peer_routine_downtime"
                    else "peer_routine_focus"
                return WhisperPillEvaluation(true, reason, eval.holdEndsAtMs, label)
            }
        }
        val cleanPeerTz = PeerTimezoneHint.normalizeZoneId(peerTimezoneId)
        if (cleanPeerTz != null) {
            val hintObj = PeerTimezoneHint(revision = 1L, tz = cleanPeerTz)
            val status =
                PeerTimezoneCalculator.compute(
                    peerHint = hintObj,
                    peerDisplayName = peerName,
                    nowMs = nowMs,
                    localZone = senderZone,
                    locale = java.util.Locale.forLanguageTag(localeIdentifier.replace('_', '-')),
                    is24Hour = true,
                )
            if (status != null && status.isPeerQuietHours) {
                val holdUntil =
                    resolveBucket(
                            EtiquetteBucket.NEXT_OPEN,
                            nowMs,
                            cleanSenderTz,
                            null,
                            cleanPeerTz,
                        )
                        .deliverAlertAtMs
                return WhisperPillEvaluation(
                    isVisible = true,
                    reason = "peer_timezone_quiet_hours",
                    holdUntilMs = holdUntil,
                    localizedClockLabel = status.labelForPeer,
                )
            }
        }
        return WhisperPillEvaluation(false, null, null, null)
    }
}

/**
 * Enforces the anti-pull-forward invariant:
 * 1. Once sent, sender CANNOT mutate or pull forward an outgoing message's etiquette.
 * 2. On duplicate/replayed incoming envelopes for the same `message_id`, receiver monotonically
 *    retains the quieter / later delivery timing.
 */
object EtiquetteMutationGuard {
    /** Outgoing etiquette is strictly immutable after send (no pull-forward, no un-silencing). */
    fun isSenderPostSendEditAllowed(
        original: EtiquettePayload,
        attempted: EtiquettePayload,
    ): Boolean = false

    private fun quietnessRank(mode: EtiquetteMode): Int =
        when (mode) {
            EtiquetteMode.SILENT -> 3
            EtiquetteMode.DEFER,
            EtiquetteMode.DIGEST,
            EtiquetteMode.HOLD_BURST -> 2
            EtiquetteMode.STANDARD -> 1
            EtiquetteMode.URGENT_KNOCK -> 0
        }

    /**
     * Reconciles a replayed envelope for an existing `message_id` without allowing pull-forward.
     */
    fun reconcileIncomingReplay(
        existing: EtiquettePayload,
        replayed: EtiquettePayload,
    ): EtiquettePayload {
        val existingRank = quietnessRank(existing.mode)
        val replayedRank = quietnessRank(replayed.mode)
        if (existingRank > replayedRank) return existing
        if (replayedRank > existingRank) return replayed
        if (existing.mode == EtiquetteMode.DEFER && replayed.mode == EtiquetteMode.DEFER) {
            val existingTs = existing.deliverAlertAtMs ?: 0L
            val replayedTs = replayed.deliverAlertAtMs ?: 0L
            return if (replayedTs > existingTs) replayed else existing
        }
        if (
            existing.mode == EtiquetteMode.HOLD_BURST && replayed.mode == EtiquetteMode.HOLD_BURST
        ) {
            val existingHold = existing.burstHoldSec ?: EtiquettePayload.DEFAULT_BURST_HOLD_SEC
            val replayedHold = replayed.burstHoldSec ?: EtiquettePayload.DEFAULT_BURST_HOLD_SEC
            return if (replayedHold > existingHold) replayed else existing
        }
        return existing
    }
}
