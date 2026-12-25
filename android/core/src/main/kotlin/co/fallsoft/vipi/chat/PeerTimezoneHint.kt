package co.fallsoft.vipi.chat

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * E2EE 1:1 piggybacked timezone hint inside `ChatPayload` JSON under key `"timezone_hint"`.
 *
 * Exact cross-platform wire schema (matches iOS byte-for-byte):
 * - Active: `{"version":1,"revision":<epoch_ms>,"tz":"Asia/Tokyo"}`
 * - Opt-out tombstone: `{"version":1,"revision":<epoch_ms>,"tz":null}`
 */
data class PeerTimezoneHint(
    val version: Int = VERSION,
    val revision: Long,
    val tz: String?,
) {
    val isCleared: Boolean
        get() = tz == null

    val fingerprint: String
        get() = if (tz == null) "off" else "on|$tz"

    /** Serializes to the exact cross-platform wire JSON object. */
    fun encodeJson(): String {
        val sb = StringBuilder(64)
        sb.append("{\"version\":").append(version)
        sb.append(",\"revision\":").append(revision)
        sb.append(",\"tz\":")
        if (tz == null) {
            sb.append("null")
        } else {
            sb.append('"')
            for (ch in tz) {
                when (ch) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    else -> sb.append(ch)
                }
            }
            sb.append('"')
        }
        sb.append('}')
        return sb.toString()
    }

    companion object {
        const val FIELD_NAME = "timezone_hint"
        const val VERSION = 1
        const val MAX_TZ_LENGTH = 64
        const val MIN_OFFSET_DELTA_SECONDS = 7_200
        const val QUIET_START_HOUR = 22
        const val QUIET_END_HOUR = 7

        private val availableZones: Set<String> by lazy {
            HashSet(ZoneId.getAvailableZoneIds()).apply { add("UTC") }
        }

        /** Returns [raw] trimmed if it is a valid canonical IANA timezone ID, or `null`. */
        fun normalizeZoneId(raw: String?): String? {
            val trimmed = raw?.trim() ?: return null
            if (trimmed.isEmpty() || trimmed.length > MAX_TZ_LENGTH) return null
            if (trimmed.any { it.isISOControl() || it.isWhitespace() }) return null
            if (trimmed !in availableZones) return null
            return runCatching { ZoneId.of(trimmed).id }.getOrNull()?.takeIf { it == trimmed }
        }

        /**
         * Fault-tolerant field validator shared with app-layer `JSONObject` parsing. Unknown
         * versions, non-positive revisions, and unrecognized zone IDs safely return `null`.
         */
        fun fromRawFields(
            version: Long?,
            revision: Long?,
            hasTzField: Boolean,
            tzIsNull: Boolean,
            tzString: String?,
        ): PeerTimezoneHint? {
            if (version != VERSION.toLong()) return null
            if (revision == null || revision <= 0L) return null
            if (!hasTzField || tzIsNull) {
                return PeerTimezoneHint(version = VERSION, revision = revision, tz = null)
            }
            val cleanTz = normalizeZoneId(tzString) ?: return null
            return PeerTimezoneHint(version = VERSION, revision = revision, tz = cleanTz)
        }

        /** Fault-tolerant pure-JVM JSON parser for `timezone_hint` objects. */
        fun parseJson(json: String): PeerTimezoneHint? = runCatching {
            val trimmed = json.trim()
            if (trimmed.length < 2 || trimmed.first() != '{' || trimmed.last() != '}') {
                return@runCatching null
            }
            val map = parseFlatJsonObject(trimmed) ?: return@runCatching null
            val version = map["version"] as? Long
            val revision = map["revision"] as? Long
            val hasTz = "tz" in map
            val rawTz = map["tz"]
            val tzIsNull = hasTz && rawTz == null
            val tzString = rawTz as? String
            if (hasTz && !tzIsNull && tzString == null) return@runCatching null
            fromRawFields(version, revision, hasTz, tzIsNull, tzString)
        }
            .getOrNull()

        private fun parseFlatJsonObject(src: String): Map<String, Any?>? {
            var pos = 0
            fun skipWs() {
                while (pos < src.length && src[pos].isWhitespace()) pos++
            }
            fun parseString(): String? {
                if (pos >= src.length || src[pos] != '"') return null
                pos++
                val out = StringBuilder()
                while (pos < src.length) {
                    val c = src[pos++]
                    when (c) {
                        '"' -> return out.toString()
                        '\\' -> {
                            if (pos >= src.length) return null
                            when (val esc = src[pos++]) {
                                '"',
                                '\\',
                                '/' -> out.append(esc)
                                'b' -> out.append('\b')
                                'f' -> out.append('\u000C')
                                'n' -> out.append('\n')
                                'r' -> out.append('\r')
                                't' -> out.append('\t')
                                'u' -> {
                                    if (pos + 4 > src.length) return null
                                    val hex = src.substring(pos, pos + 4)
                                    val code = hex.toIntOrNull(16) ?: return null
                                    out.append(code.toChar())
                                    pos += 4
                                }
                                else -> return null
                            }
                        }
                        else -> if (c.code < 0x20) return null else out.append(c)
                    }
                }
                return null
            }
            fun skipNested(openChar: Char, closeChar: Char): Boolean {
                if (pos >= src.length || src[pos] != openChar) return false
                var depth = 0
                while (pos < src.length) {
                    val c = src[pos]
                    if (c == '"') {
                        if (parseString() == null) return false
                        continue
                    }
                    pos++
                    if (c == openChar) depth++
                    else if (c == closeChar) {
                        depth--
                        if (depth == 0) return true
                    }
                }
                return false
            }
            fun parseValue(): Pair<Boolean, Any?> {
                skipWs()
                if (pos >= src.length) return false to null
                return when (src[pos]) {
                    '"' -> parseString()?.let { true to it } ?: (false to null)
                    '{' -> if (skipNested('{', '}')) true to Unit else false to null
                    '[' -> if (skipNested('[', ']')) true to Unit else false to null
                    'n' ->
                        if (src.startsWith("null", pos)) {
                            pos += 4
                            true to null
                        } else false to null
                    't' ->
                        if (src.startsWith("true", pos)) {
                            pos += 4
                            true to true
                        } else false to null
                    'f' ->
                        if (src.startsWith("false", pos)) {
                            pos += 5
                            true to false
                        } else false to null
                    else -> {
                        val start = pos
                        if (src[pos] == '-') pos++
                        while (pos < src.length && src[pos].isDigit()) pos++
                        if (pos == start || (pos == start + 1 && src[start] == '-')) {
                            return false to null
                        }
                        if (
                            pos < src.length &&
                                (src[pos] == '.' || src[pos] == 'e' || src[pos] == 'E')
                        ) {
                            while (
                                pos < src.length &&
                                    (src[pos].isDigit() ||
                                        src[pos] in setOf('.', 'e', 'E', '+', '-'))
                            ) {
                                pos++
                            }
                            return true to Unit
                        }
                        val parsed =
                            src.substring(start, pos).toLongOrNull() ?: return false to null
                        true to parsed
                    }
                }
            }

            skipWs()
            if (pos >= src.length || src[pos] != '{') return null
            pos++
            val result = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                skipWs()
                return if (pos == src.length) result else null
            }
            while (pos < src.length) {
                skipWs()
                val key = parseString() ?: return null
                skipWs()
                if (pos >= src.length || src[pos] != ':') return null
                pos++
                val (ok, value) = parseValue()
                if (!ok) return null
                result[key] = value
                skipWs()
                if (pos >= src.length) return null
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        skipWs()
                        return if (pos == src.length) result else null
                    }
                    else -> return null
                }
            }
            return null
        }
    }
}

/** Computed cross-timezone display model for a trusted 1:1 peer at least 2 hours away. */
data class PeerLocalTimeStatus(
    val peerZoneId: String,
    val formattedTime: String,
    val labelForPeer: String,
    val offsetDeltaSeconds: Int,
    val isPeerQuietHours: Boolean,
)

/** Deterministic cross-timezone clock and quiet-hours calculator (`>= 2h` delta gate). */
object PeerTimezoneCalculator {
    /** Returns `true` during local quiet hours (`22:00` inclusive to `07:00` exclusive). */
    fun isQuietHour(hourOfDay: Int): Boolean =
        hourOfDay >= PeerTimezoneHint.QUIET_START_HOUR ||
            hourOfDay < PeerTimezoneHint.QUIET_END_HOUR

    /**
     * Formats a calm localized whisper label across all 14 supported Vipi locales (matching
     * `R.string.peer_local_time_for_name` and Swift `PeerLocalTimeSnapshot.formatWhisperLabel`).
     */
    fun formatLabelForPeer(
        formattedTime: String,
        peerDisplayName: String,
        localeIdentifier: String,
    ): String {
        val trimmedName = peerDisplayName.trim()
        if (trimmedName.isEmpty()) return formattedTime
        val base =
            localeIdentifier.trim().replace('_', '-').lowercase(Locale.ROOT).substringBefore('-')
        val canonical =
            when (base) {
                "nb",
                "nn" -> "no"
                "iw" -> "he"
                "in" -> "id"
                "fil" -> "tl"
                else -> base
            }
        return when (canonical) {
            "ar" -> "$formattedTime لـ $trimmedName"
            "de" -> "$formattedTime für $trimmedName"
            "es",
            "pt" -> "$formattedTime para $trimmedName"
            "fr" -> "$formattedTime pour $trimmedName"
            "it" -> "$formattedTime per $trimmedName"
            "ja",
            "zh" -> "$formattedTime（$trimmedName）"
            "ko" -> "$formattedTime ($trimmedName)"
            "sw" -> "$formattedTime kwa $trimmedName"
            else -> "$formattedTime for $trimmedName"
        }
    }

    /**
     * Computes [PeerLocalTimeStatus] when [peerHint] carries a valid timezone whose UTC offset
     * differs from [localZone] by at least [PeerTimezoneHint.MIN_OFFSET_DELTA_SECONDS] (2 hours).
     * Returns `null` when unshared, cleared, invalid, or within `< 2h`.
     */
    fun compute(
        peerHint: PeerTimezoneHint?,
        peerDisplayName: String,
        nowMs: Long,
        localZone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.US,
        is24Hour: Boolean = false,
    ): PeerLocalTimeStatus? {
        val rawTz = peerHint?.tz ?: return null
        val cleanTz = PeerTimezoneHint.normalizeZoneId(rawTz) ?: return null
        val peerZone = ZoneId.of(cleanTz)
        val instant = Instant.ofEpochMilli(nowMs)
        val peerOffsetSeconds = peerZone.rules.getOffset(instant).totalSeconds
        val localOffsetSeconds = localZone.rules.getOffset(instant).totalSeconds
        val deltaSeconds = abs(peerOffsetSeconds - localOffsetSeconds)
        if (deltaSeconds < PeerTimezoneHint.MIN_OFFSET_DELTA_SECONDS) return null

        val peerDateTime = instant.atZone(peerZone)
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        val formattedTime = DateTimeFormatter.ofPattern(pattern, locale).format(peerDateTime)
        val label = formatLabelForPeer(formattedTime, peerDisplayName, locale.toLanguageTag())
        return PeerLocalTimeStatus(
            peerZoneId = peerZone.id,
            formattedTime = formattedTime,
            labelForPeer = label,
            offsetDeltaSeconds = deltaSeconds,
            isPeerQuietHours = isQuietHour(peerDateTime.hour),
        )
    }
}
