package co.fallsoft.vipi.chat

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Local reminder presets offered in the 1:1 and Group message action sheet. */
enum class ReminderPreset(val wire: String) {
    IN_ONE_HOUR("in_1h"),
    TONIGHT("tonight"),
    TOMORROW_MORNING("tomorrow_9am");

    companion object {
        fun fromWire(value: String?): ReminderPreset? = entries.firstOrNull { it.wire == value }
    }
}

/** Deterministic local trigger-time calculator for private message reminders. */
object ReminderScheduleCalculator {
    const val ONE_HOUR_MS = 60 * 60 * 1000L
    const val MIN_FUTURE_MARGIN_MS = 60 * 1000L
    val TONIGHT_TIME: LocalTime = LocalTime.of(20, 0)
    val TOMORROW_MORNING_TIME: LocalTime = LocalTime.of(9, 0)

    /**
     * Computes the epoch-ms trigger time for [preset] relative to [nowMs] in [zoneId].
     *
     * - [ReminderPreset.IN_ONE_HOUR]: exact `nowMs + 3_600_000L`.
     * - [ReminderPreset.TONIGHT]: today at `20:00` local time; if already within 1 minute of or
     *   past `20:00`, rolls cleanly to tomorrow at `20:00` so the trigger is always in the future.
     * - [ReminderPreset.TOMORROW_MORNING]: tomorrow at `09:00` local time.
     */
    fun computeTriggerEpochMs(
        preset: ReminderPreset,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val zonedNow = Instant.ofEpochMilli(nowMs).atZone(zoneId)
        return when (preset) {
            ReminderPreset.IN_ONE_HOUR -> nowMs + ONE_HOUR_MS
            ReminderPreset.TONIGHT -> {
                val todayTarget =
                    zonedNow
                        .toLocalDate()
                        .atTime(TONIGHT_TIME)
                        .atZone(zoneId)
                        .toInstant()
                        .toEpochMilli()
                if (todayTarget > nowMs + MIN_FUTURE_MARGIN_MS) {
                    todayTarget
                } else {
                    zonedNow
                        .toLocalDate()
                        .plusDays(1)
                        .atTime(TONIGHT_TIME)
                        .atZone(zoneId)
                        .toInstant()
                        .toEpochMilli()
                }
            }
            ReminderPreset.TOMORROW_MORNING ->
                zonedNow
                    .toLocalDate()
                    .plusDays(1)
                    .atTime(TOMORROW_MORNING_TIME)
                    .atZone(zoneId)
                    .toInstant()
                    .toEpochMilli()
        }
    }

    /** Positive delay in milliseconds from [nowMs] until the computed trigger instant. */
    fun computeDelayMs(
        preset: ReminderPreset,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long = (computeTriggerEpochMs(preset, nowMs, zoneId) - nowMs).coerceAtLeast(1_000L)
}

/** Deterministic WorkManager work names and cancellation tags for local message reminders. */
object SavedMessageWorkName {
    const val GLOBAL_TAG = "vipi-message-reminder"

    fun conversationTag(conversationKey: String): String =
        "vipi-message-reminder-conv-$conversationKey"

    fun uniqueWorkName(conversationKey: String, messageId: String): String =
        "vipi-message-reminder-$conversationKey-$messageId"
}

/**
 * Private per-message bookmark and/or local reminder record persisted encrypted in `VaultStore`
 * under `kind = "saved-message"`. Never leaves the device or touches server Postgres storage.
 */
data class SavedMessageRecord(
    val conversationKey: String,
    val messageId: String,
    val senderId: String? = null,
    val excerpt: String,
    val messageTimestampMs: Long,
    val savedAtMs: Long,
    val bookmarked: Boolean = true,
    val reminderAtMs: Long? = null,
) {
    init {
        require(conversationKey.isNotBlank()) { "conversationKey must not be blank" }
        require(messageId.isNotBlank()) { "messageId must not be blank" }
        require(messageTimestampMs >= 0L) { "messageTimestampMs must be >= 0" }
        require(savedAtMs >= 0L) { "savedAtMs must be >= 0" }
    }

    val storageKey: String
        get() = keyFor(conversationKey, messageId)

    fun encodeJson(): String {
        val sb = StringBuilder(160)
        sb.append("{\"v\":").append(VERSION)
        sb.append(",\"c\":")
        appendQuoted(sb, conversationKey)
        sb.append(",\"m\":")
        appendQuoted(sb, messageId)
        if (senderId != null) {
            sb.append(",\"s\":")
            appendQuoted(sb, senderId)
        }
        sb.append(",\"e\":")
        appendQuoted(sb, excerpt)
        sb.append(",\"mt\":").append(messageTimestampMs)
        sb.append(",\"st\":").append(savedAtMs)
        sb.append(",\"b\":").append(bookmarked)
        if (reminderAtMs != null) {
            sb.append(",\"r\":").append(reminderAtMs)
        }
        sb.append('}')
        return sb.toString()
    }

    companion object {
        const val VERSION = 1
        const val MAX_EXCERPT_CHARS = 240
        private val whitespacePattern = Regex("""\s+""")

        fun keyFor(conversationKey: String, messageId: String): String =
            "$conversationKey/$messageId"

        fun truncateExcerpt(raw: String, maxChars: Int = MAX_EXCERPT_CHARS): String {
            if (maxChars <= 0) return ""
            val cleaned =
                raw.replace(Regex("[\\p{Cc}]+"), " ").replace(whitespacePattern, " ").trim()
            if (cleaned.length <= maxChars) return cleaned
            return cleaned.take(maxChars - 1).trimEnd() + "…"
        }

        fun parseJson(json: String): SavedMessageRecord? = runCatching {
            val fields = parseObject(json.trim()) ?: return@runCatching null
            if ((fields["v"] as? Long)?.toInt() != VERSION) return@runCatching null
            val conversationKey =
                (fields["c"] as? String)?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val messageId =
                (fields["m"] as? String)?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val senderId = (fields["s"] as? String)?.takeIf { it.isNotBlank() }
            val excerpt = (fields["e"] as? String) ?: ""
            val messageTs = (fields["mt"] as? Long)?.takeIf { it >= 0L } ?: return@runCatching null
            val savedTs = (fields["st"] as? Long)?.takeIf { it >= 0L } ?: return@runCatching null
            val bookmarked = (fields["b"] as? Boolean) ?: true
            val reminderAt = (fields["r"] as? Long)?.takeIf { it > 0L }
            SavedMessageRecord(
                conversationKey = conversationKey,
                messageId = messageId,
                senderId = senderId,
                excerpt = excerpt,
                messageTimestampMs = messageTs,
                savedAtMs = savedTs,
                bookmarked = bookmarked,
                reminderAtMs = reminderAt,
            )
        }
            .getOrNull()

        private fun appendQuoted(sb: StringBuilder, text: String) {
            sb.append('"')
            for (ch in text) {
                when (ch) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\b' -> sb.append("\\b")
                    '\u000C' -> sb.append("\\f")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else ->
                        if (ch.code < 0x20) {
                            sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                        } else {
                            sb.append(ch)
                        }
                }
            }
            sb.append('"')
        }

        private fun parseObject(src: String): Map<String, Any?>? {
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
                                    val code =
                                        src.substring(pos, pos + 4).toIntOrNull(16) ?: return null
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
            fun parseValue(): Pair<Boolean, Any?> {
                skipWs()
                if (pos >= src.length) return false to null
                return when (src[pos]) {
                    '"' -> parseString()?.let { true to it } ?: (false to null)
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
                    'n' ->
                        if (src.startsWith("null", pos)) {
                            pos += 4
                            true to null
                        } else false to null
                    else -> {
                        val start = pos
                        if (src[pos] == '-') pos++
                        while (pos < src.length && src[pos].isDigit()) pos++
                        val num = src.substring(start, pos).toLongOrNull() ?: return false to null
                        true to num
                    }
                }
            }
            skipWs()
            if (pos >= src.length || src[pos] != '{') return null
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                skipWs()
                return if (pos == src.length) map else null
            }
            while (pos < src.length) {
                skipWs()
                val key = parseString() ?: return null
                skipWs()
                if (pos >= src.length || src[pos] != ':') return null
                pos++
                val (ok, value) = parseValue()
                if (!ok) return null
                map[key] = value
                skipWs()
                if (pos >= src.length) return null
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        skipWs()
                        return if (pos == src.length) map else null
                    }
                    else -> return null
                }
            }
            return null
        }
    }
}
