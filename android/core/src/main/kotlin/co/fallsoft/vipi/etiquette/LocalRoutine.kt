package co.fallsoft.vipi.etiquette

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.PeerTimezoneHint
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.max
import kotlin.math.min

/** Shareable coarse 30-min routine window kind (zero custom labels). */
enum class RoutineWindowKind(val wireName: String, val holdsAlerts: Boolean) {
    DOWNTIME("downtime", holdsAlerts = true),
    FOCUS("focus", holdsAlerts = true),
    LUNCH("lunch", holdsAlerts = false),
    AFTER_WORK("after_work", holdsAlerts = false);

    companion object {
        fun fromWire(raw: String?): RoutineWindowKind? = entries.firstOrNull { it.wireName == raw }
    }
}

/** Unified VipiTown / The Room abstract context zones driven by [LocalRoutineEngine]. */
enum class VipiTownZone(val wireName: String) {
    HOME("home"),
    WORK("work"),
    CAFE("cafe"),
    MARKET("market"),
    PARK("park"),
    GYM("gym"),
    TRANSIT("transit"),
    TRAVEL("travel"),
    STUDY("study"),
    SLEEPING("sleeping");

    companion object {
        fun fromWire(raw: String?): VipiTownZone? = entries.firstOrNull { it.wireName == raw }
    }
}

/** Unified VipiTown availability vibe enum. */
enum class VipiTownVibe(val wireName: String) {
    AROUND("around"),
    OPEN_DOOR("open_door"),
    RELAXED("relaxed"),
    FOCUS("focus"),
    QUIET("quiet");

    companion object {
        fun fromWire(raw: String?): VipiTownVibe? = entries.firstOrNull { it.wireName == raw }
    }
}

/** ISO-8601 Monday-first 7-bit weekday bitmask (`1..127`). */
object WeekdayMask {
    const val MONDAY = 1
    const val TUESDAY = 2
    const val WEDNESDAY = 4
    const val THURSDAY = 8
    const val FRIDAY = 16
    const val SATURDAY = 32
    const val SUNDAY = 64
    const val WEEKDAYS = 31
    const val WEEKENDS = 96
    const val ALL_DAYS = 127

    fun isValid(mask: Int): Boolean = mask in 1..ALL_DAYS

    fun bitForIsoDay(isoDayOfWeek: Int): Int {
        require(isoDayOfWeek in 1..7) { "isoDayOfWeek must be in 1..7" }
        return 1 shl (isoDayOfWeek - 1)
    }

    fun containsIsoDay(mask: Int, isoDayOfWeek: Int): Boolean =
        (mask and bitForIsoDay(isoDayOfWeek)) != 0
}

/** 1-tap local override kind (highest priority in [LocalRoutineEngine]). */
enum class LocalRoutineExceptionKind(val wireName: String) {
    PAUSE_ROUTINE("pause_routine"),
    ALONE_TIME("alone_time"),
    ZONE_OVERRIDE("zone_override");

    companion object {
        fun fromWire(raw: String?): LocalRoutineExceptionKind? = entries.firstOrNull {
            it.wireName == raw
        }
    }
}

/** Temporary 1-tap exception with mandatory auto-expiry. */
data class LocalRoutineException(
    val kind: LocalRoutineExceptionKind,
    val zone: VipiTownZone,
    val vibe: VipiTownVibe,
    val expiresAtMs: Long,
)

/** Full-precision local routine block stored only in encrypted `MessageVault` (`routine-local`). */
data class LocalRoutineBlock(
    val id: String,
    val kind: RoutineWindowKind?,
    val zone: VipiTownZone,
    val vibe: VipiTownVibe,
    val days: Int,
    val startMin: Int,
    val endMin: Int,
) {
    val isValidLocal: Boolean
        get() =
            id.isNotBlank() &&
                WeekdayMask.isValid(days) &&
                startMin in 0..1440 &&
                endMin in 0..1440 &&
                startMin != endMin
}

/** Single unified local routine schedule powering Etiquette, VipiTown, and Alone Time. */
data class LocalRoutineSchedule(
    val tz: String,
    val blocks: List<LocalRoutineBlock>,
    val shareRoutineHint: Boolean = true,
    val serverQuietWindowEnabled: Boolean = false,
    val exception: LocalRoutineException? = null,
)

/** Resolved on-device routine & VipiTown state at a specific timestamp. */
data class LocalRoutineEvaluation(
    val isAlertHolding: Boolean,
    val activeKind: RoutineWindowKind?,
    val zone: VipiTownZone,
    val vibe: VipiTownVibe,
    val holdEndsAtMs: Long?,
)

/** 60-minute quantized UTC quiet block optionally declared to `vipi-backend`. */
data class ServerQuietUtcBlock(
    val startUtcMin: Int,
    val endUtcMin: Int,
)

/** Recipient-declared coarse server quiet window (opt-in, default OFF, 60-min UTC blocks). */
data class ServerQuietWindow(
    val enabled: Boolean,
    val blocksUtc: List<ServerQuietUtcBlock>,
)

/** Result of evaluating device timezone travel on [LocalRoutineSchedule]. */
data class TimezoneTravelResult(
    val updatedSchedule: LocalRoutineSchedule,
    val tzChanged: Boolean,
    val revision: Long,
    val serverQuietWindow: ServerQuietWindow,
)

/** Uniform trust gate shared across `routine_hint`, `timezone_hint`, and `notification_sound`. */
data class EtiquetteTrustContext(
    val isTrusted: Boolean,
    val isBlocked: Boolean = false,
    val isGuest: Boolean = false,
    val hasUnreviewedIdentityChange: Boolean = false,
) {
    val canShareOrAcceptProfileHints: Boolean
        get() = isTrusted && !isBlocked && !isGuest && !hasUnreviewedIdentityChange
}

/** Privacy-rounded 30-min window inside [PeerRoutineHint] (zero custom labels). */
data class RoutineHintWindow(
    val kind: RoutineWindowKind,
    val days: Int,
    val startMin: Int,
    val endMin: Int,
) {
    val isValidWire: Boolean
        get() =
            WeekdayMask.isValid(days) &&
                startMin in 0..1440 &&
                endMin in 0..1440 &&
                startMin % LocalRoutineEngine.ROUTINE_QUANTUM_MIN == 0 &&
                endMin % LocalRoutineEngine.ROUTINE_QUANTUM_MIN == 0 &&
                startMin != endMin

    fun toJsonValue(): CollabJsonValue.Obj =
        CollabJsonValue.Obj(
            mapOf(
                "kind" to CollabJsonValue.Str(kind.wireName),
                "days" to CollabJsonValue.IntNum(days.toLong()),
                "start_min" to CollabJsonValue.IntNum(startMin.toLong()),
                "end_min" to CollabJsonValue.IntNum(endMin.toLong()),
            )
        )
}

/**
 * Trust-gated E2EE `ChatPayload.routine_hint` piggyback (default ON for trusted friends, max 4
 * windows, 30-min multiples only, zero custom labels, tombstoned when opted out).
 */
data class PeerRoutineHint(
    val version: Int = VERSION,
    val revision: Long,
    val enabled: Boolean,
    val tz: String?,
    val windows: List<RoutineHintWindow>,
) {
    fun validated(): PeerRoutineHint? {
        if (version != VERSION || revision <= 0L) return null
        if (!enabled) {
            if (tz != null || windows.isNotEmpty()) return null
            return this
        }
        val cleanTz = PeerTimezoneHint.normalizeZoneId(tz) ?: return null
        if (windows.size > MAX_WINDOWS || windows.any { !it.isValidWire }) return null
        return copy(tz = cleanTz)
    }

    fun toCanonicalJson(): String =
        CollabJsonValue.Obj(
                mapOf(
                    "version" to CollabJsonValue.IntNum(version.toLong()),
                    "revision" to CollabJsonValue.IntNum(revision),
                    "enabled" to CollabJsonValue.Bool(enabled),
                    "tz" to (tz?.let { CollabJsonValue.Str(it) } ?: CollabJsonValue.Null),
                    "windows" to CollabJsonValue.Arr(windows.map { it.toJsonValue() }),
                )
            )
            .toCanonicalJson()

    companion object {
        const val FIELD_NAME = "routine_hint"
        const val VERSION = 1
        const val MAX_WINDOWS = 4

        fun tombstone(revision: Long): PeerRoutineHint {
            require(revision > 0L) { "revision must be positive" }
            return PeerRoutineHint(
                version = VERSION,
                revision = revision,
                enabled = false,
                tz = null,
                windows = emptyList(),
            )
        }

        /**
         * Fault-tolerant wire parser; returns `null` if malformed, future-version, or untrusted.
         */
        fun parseWire(json: String, trust: EtiquetteTrustContext): PeerRoutineHint? {
            if (!trust.canShareOrAcceptProfileHints) return null
            val obj = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            val version = obj.entries["version"]?.asLongOrNull()?.toInt() ?: return null
            val revision = obj.entries["revision"]?.asLongOrNull() ?: return null
            val enabled = obj.entries["enabled"]?.asBoolOrNull() ?: return null
            val rawTzEntry = obj.entries["tz"]
            val tz: String? =
                when (rawTzEntry) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str -> rawTzEntry.value
                    else -> return null
                }
            val rawWindows = obj.entries["windows"] as? CollabJsonValue.Arr ?: return null
            if (rawWindows.items.size > MAX_WINDOWS) return null
            val windows = ArrayList<RoutineHintWindow>(rawWindows.items.size)
            for (item in rawWindows.items) {
                val wObj = item as? CollabJsonValue.Obj ?: return null
                val kind =
                    RoutineWindowKind.fromWire(wObj.entries["kind"]?.asStringOrNull())
                        ?: return null
                val days = wObj.entries["days"]?.asLongOrNull()?.toInt() ?: return null
                val startMin = wObj.entries["start_min"]?.asLongOrNull()?.toInt() ?: return null
                val endMin = wObj.entries["end_min"]?.asLongOrNull()?.toInt() ?: return null
                windows.add(RoutineHintWindow(kind, days, startMin, endMin))
            }
            return PeerRoutineHint(version, revision, enabled, tz, windows).validated()
        }

        /** Monotonic revision guard for `peer-routine-hint` vault storage. */
        fun shouldAcceptRevision(storedRevision: Long?, incomingRevision: Long): Boolean =
            incomingRevision > 0L && (storedRevision == null || incomingRevision > storedRevision)
    }
}

/** Pure deterministic engine for local routines, DST transitions, and coarse wire projections. */
object LocalRoutineEngine {
    const val ROUTINE_QUANTUM_MIN = 30
    const val SERVER_QUIET_QUANTUM_MIN = 60
    private const val MINUTES_PER_DAY = 1440

    /** Half-up 30-minute rounding (`[0, 1440]`), eliminating exact-minute alarm leaks. */
    fun roundTo30Min(rawMinute: Int): Int {
        val clamped = rawMinute.coerceIn(0, MINUTES_PER_DAY)
        return (((clamped + 15) / ROUTINE_QUANTUM_MIN) * ROUTINE_QUANTUM_MIN).coerceIn(
            0,
            MINUTES_PER_DAY,
        )
    }

    /**
     * Rounds `(startMin, endMin)` to 30-min multiples, returning `null` if collapsed to 0-length.
     */
    fun roundWindowTo30Min(startMin: Int, endMin: Int): Pair<Int, Int>? {
        val rStart = roundTo30Min(startMin)
        val rEnd = roundTo30Min(endMin)
        val normStart = if (rStart == MINUTES_PER_DAY && rEnd < MINUTES_PER_DAY) 0 else rStart
        if (normStart == rEnd || (normStart == 0 && rEnd == 0)) return null
        if (normStart == MINUTES_PER_DAY && rEnd == MINUTES_PER_DAY) return null
        return normStart to rEnd
    }

    /** Resolves local date + minute-of-day (`0..1440`) in [zone], snapping DST gaps to gap-end. */
    fun resolveLocalDateMinuteMs(date: LocalDate, minuteOfDay: Int, zone: ZoneId): Long {
        val targetDate = if (minuteOfDay == MINUTES_PER_DAY) date.plusDays(1) else date
        val cleanMin = if (minuteOfDay == MINUTES_PER_DAY) 0 else minuteOfDay.coerceIn(0, 1439)
        val ldt = LocalDateTime.of(targetDate, LocalTime.of(cleanMin / 60, cleanMin % 60))
        val trans = zone.rules.getTransition(ldt)
        val zdt =
            when {
                trans != null && trans.isGap -> trans.dateTimeAfter.atZone(zone)
                trans != null && trans.isOverlap ->
                    ZonedDateTime.ofStrict(ldt, trans.offsetBefore, zone)
                else -> ldt.atZone(zone)
            }
        return zdt.toInstant().toEpochMilli()
    }

    private data class ActiveInterval(
        val block: LocalRoutineBlock,
        val startMs: Long,
        val endMs: Long,
    )

    private fun activeIntervalsAt(
        blocks: List<LocalRoutineBlock>,
        zone: ZoneId,
        atMs: Long,
    ): List<ActiveInterval> {
        val localZdt = Instant.ofEpochMilli(atMs).atZone(zone)
        val today = localZdt.toLocalDate()
        val results = ArrayList<ActiveInterval>()
        for (dayOffset in -1L..1L) {
            val startDate = today.plusDays(dayOffset)
            val isoDay = startDate.dayOfWeek.value
            for (block in blocks) {
                if (!block.isValidLocal || !WeekdayMask.containsIsoDay(block.days, isoDay)) {
                    continue
                }
                val startMs = resolveLocalDateMinuteMs(startDate, block.startMin, zone)
                val endMs =
                    if (block.startMin < block.endMin) {
                        resolveLocalDateMinuteMs(startDate, block.endMin, zone)
                    } else {
                        resolveLocalDateMinuteMs(startDate.plusDays(1), block.endMin, zone)
                    }
                if (atMs in startMs until endMs) {
                    results.add(ActiveInterval(block, startMs, endMs))
                }
            }
        }
        return results
    }

    private fun resolveChainedHoldEndMs(
        blocks: List<LocalRoutineBlock>,
        zone: ZoneId,
        initialEndMs: Long,
    ): Long {
        var cursorMs = initialEndMs
        repeat(8) {
            val nextHolding =
                activeIntervalsAt(blocks, zone, cursorMs).filter {
                    it.block.kind?.holdsAlerts == true
                }
            val maxEnd = nextHolding.maxOfOrNull { it.endMs } ?: return cursorMs
            if (maxEnd <= cursorMs) return cursorMs
            cursorMs = maxEnd
        }
        return cursorMs
    }

    /**
     * Evaluates active routine state, VipiTown zone/vibe, and chained alert-hold end at [nowMs].
     */
    fun evaluate(schedule: LocalRoutineSchedule, nowMs: Long): LocalRoutineEvaluation {
        val cleanTz = PeerTimezoneHint.normalizeZoneId(schedule.tz) ?: "UTC"
        val zone = ZoneId.of(cleanTz)
        val activeException = schedule.exception?.takeIf { nowMs < it.expiresAtMs }
        if (activeException != null) {
            return when (activeException.kind) {
                LocalRoutineExceptionKind.PAUSE_ROUTINE ->
                    LocalRoutineEvaluation(
                        isAlertHolding = false,
                        activeKind = null,
                        zone = activeException.zone,
                        vibe = activeException.vibe,
                        holdEndsAtMs = null,
                    )
                LocalRoutineExceptionKind.ALONE_TIME -> {
                    val chained =
                        resolveChainedHoldEndMs(schedule.blocks, zone, activeException.expiresAtMs)
                    LocalRoutineEvaluation(
                        isAlertHolding = true,
                        activeKind = RoutineWindowKind.FOCUS,
                        zone = activeException.zone,
                        vibe = activeException.vibe,
                        holdEndsAtMs = max(activeException.expiresAtMs, chained),
                    )
                }
                LocalRoutineExceptionKind.ZONE_OVERRIDE -> {
                    val underlying = evaluateScheduleBlocksOnly(schedule.blocks, zone, nowMs)
                    underlying.copy(zone = activeException.zone, vibe = activeException.vibe)
                }
            }
        }
        return evaluateScheduleBlocksOnly(schedule.blocks, zone, nowMs)
    }

    private fun evaluateScheduleBlocksOnly(
        blocks: List<LocalRoutineBlock>,
        zone: ZoneId,
        nowMs: Long,
    ): LocalRoutineEvaluation {
        val active = activeIntervalsAt(blocks, zone, nowMs)
        val holding = active.filter { it.block.kind?.holdsAlerts == true }
        if (holding.isNotEmpty()) {
            val primary =
                holding.firstOrNull { it.block.kind == RoutineWindowKind.DOWNTIME }
                    ?: holding.first()
            val maxInitialEnd = holding.maxOf { it.endMs }
            val holdEnd = resolveChainedHoldEndMs(blocks, zone, maxInitialEnd)
            return LocalRoutineEvaluation(
                isAlertHolding = true,
                activeKind = primary.block.kind,
                zone = primary.block.zone,
                vibe = primary.block.vibe,
                holdEndsAtMs = holdEnd,
            )
        }
        val ambient = active.firstOrNull()
        return if (ambient != null) {
            LocalRoutineEvaluation(
                isAlertHolding = false,
                activeKind = ambient.block.kind,
                zone = ambient.block.zone,
                vibe = ambient.block.vibe,
                holdEndsAtMs = null,
            )
        } else {
            LocalRoutineEvaluation(
                isAlertHolding = false,
                activeKind = null,
                zone = VipiTownZone.HOME,
                vibe = VipiTownVibe.RELAXED,
                holdEndsAtMs = null,
            )
        }
    }

    /**
     * Returns [atMs] if open at [atMs], or the end of the active/chained hold window covering
     * [atMs].
     */
    fun nextOpenAtOrAfter(schedule: LocalRoutineSchedule, atMs: Long): Long {
        val state = evaluate(schedule, atMs)
        return if (state.isAlertHolding && state.holdEndsAtMs != null) {
            max(atMs, state.holdEndsAtMs)
        } else {
            atMs
        }
    }

    /** Derives privacy-preserving outbound `routine_hint` (default ON for trusted friends). */
    fun deriveRoutineHint(
        schedule: LocalRoutineSchedule,
        revision: Long,
        trust: EtiquetteTrustContext,
    ): PeerRoutineHint? {
        if (!trust.canShareOrAcceptProfileHints || revision <= 0L) return null
        if (!schedule.shareRoutineHint) return PeerRoutineHint.tombstone(revision)
        val cleanTz = PeerTimezoneHint.normalizeZoneId(schedule.tz) ?: return null
        val windows = ArrayList<RoutineHintWindow>()
        for (block in schedule.blocks) {
            val kind = block.kind ?: continue
            if (!block.isValidLocal) continue
            val rounded = roundWindowTo30Min(block.startMin, block.endMin) ?: continue
            val candidate = RoutineHintWindow(kind, block.days, rounded.first, rounded.second)
            if (candidate.isValidWire && candidate !in windows) {
                windows.add(candidate)
                if (windows.size == PeerRoutineHint.MAX_WINDOWS) break
            }
        }
        return PeerRoutineHint(
            version = PeerRoutineHint.VERSION,
            revision = revision,
            enabled = true,
            tz = cleanTz,
            windows = windows,
        )
    }

    /** Derives opt-in 60-min UTC server quiet window, auto-adjusting for DST and TZ travel. */
    fun deriveServerQuietWindow(schedule: LocalRoutineSchedule, nowMs: Long): ServerQuietWindow {
        if (!schedule.serverQuietWindowEnabled) {
            return ServerQuietWindow(enabled = false, blocksUtc = emptyList())
        }
        val cleanTz =
            PeerTimezoneHint.normalizeZoneId(schedule.tz)
                ?: return ServerQuietWindow(false, emptyList())
        val zone = ZoneId.of(cleanTz)
        val offsetMinutes = zone.rules.getOffset(Instant.ofEpochMilli(nowMs)).totalSeconds / 60
        val blocks = ArrayList<ServerQuietUtcBlock>()
        for (block in schedule.blocks) {
            if (block.kind != RoutineWindowKind.DOWNTIME || !block.isValidLocal) continue
            val rawStartUtc = modDay(block.startMin - offsetMinutes)
            val rawEndUtc = modDay(block.endMin - offsetMinutes)
            val qStart = (rawStartUtc / SERVER_QUIET_QUANTUM_MIN) * SERVER_QUIET_QUANTUM_MIN
            val qEndRaw =
                ((rawEndUtc + SERVER_QUIET_QUANTUM_MIN - 1) / SERVER_QUIET_QUANTUM_MIN) *
                    SERVER_QUIET_QUANTUM_MIN
            val qEnd = modDay(qEndRaw)
            if (qStart != qEnd) {
                val entry = ServerQuietUtcBlock(qStart, qEnd)
                if (entry !in blocks) blocks.add(entry)
            }
        }
        return ServerQuietWindow(enabled = blocks.isNotEmpty(), blocksUtc = blocks)
    }

    /**
     * Updates schedule on timezone shift, advancing revision monotonically & recomputing UTC
     * window.
     */
    fun applyTimezoneTravel(
        schedule: LocalRoutineSchedule,
        newTz: String,
        nowMs: Long,
        previousRevision: Long,
    ): TimezoneTravelResult {
        val cleanNewTz = PeerTimezoneHint.normalizeZoneId(newTz) ?: schedule.tz
        val changed = cleanNewTz != schedule.tz
        val updated = if (changed) schedule.copy(tz = cleanNewTz) else schedule
        val nextRev = if (changed) max(nowMs, previousRevision + 1L) else previousRevision
        val serverWindow = deriveServerQuietWindow(updated, nowMs)
        return TimezoneTravelResult(
            updatedSchedule = updated,
            tzChanged = changed,
            revision = nextRev,
            serverQuietWindow = serverWindow,
        )
    }

    private fun modDay(minutes: Int): Int {
        val m = minutes % MINUTES_PER_DAY
        return if (m < 0) m + MINUTES_PER_DAY else m
    }
}

/**
 * Deterministic `push_wakes` 30-min UTC bucket quantization and HMAC-SHA256 anti-stampede jitter.
 */
object PushWakeScheduleMath {
    const val WAKE_BUCKET_MS = 1_800_000L
    const val MAX_HORIZON_MS = 172_800_000L

    /** Clamps [targetMs] to `[createdAtMs, createdAtMs + 48h]` and ceil-quantizes to 30m UTC. */
    fun quantizeTo30MinUtcBucket(targetMs: Long, createdAtMs: Long): Long {
        val clamped = min(max(targetMs, createdAtMs), createdAtMs + MAX_HORIZON_MS)
        return ((clamped + WAKE_BUCKET_MS - 1L) / WAKE_BUCKET_MS) * WAKE_BUCKET_MS
    }

    /** Computes `HMAC-SHA256(secret, "<device_id_lower>:<bucket_sec>")[:8] mod spreadMs`. */
    fun deterministicJitterMs(
        secret: ByteArray,
        deviceId: String,
        wakeBucketAtMs: Long,
        spreadMs: Long,
    ): Long {
        require(spreadMs > 0L) { "spreadMs must be positive" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        val msg = "${deviceId.trim().lowercase(Locale.ROOT)}:${wakeBucketAtMs / 1000L}"
        val digest = mac.doFinal(msg.toByteArray(Charsets.UTF_8))
        var raw = 0UL
        for (i in 0 until 8) {
            raw = (raw shl 8) or (digest[i].toInt() and 0xFF).toULong()
        }
        return (raw % spreadMs.toULong()).toLong()
    }

    fun computeFireAtMs(
        secret: ByteArray,
        deviceId: String,
        createdAtMs: Long,
        targetMs: Long,
        spreadMs: Long,
    ): Long {
        val bucket = quantizeTo30MinUtcBucket(targetMs, createdAtMs)
        return bucket + deterministicJitterMs(secret, deviceId, bucket, spreadMs)
    }
}
