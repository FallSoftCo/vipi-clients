package co.fallsoft.vipi.broadcasts

import java.security.MessageDigest
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

/** Typed outcome for pure-core validation and wire codec operations. */
sealed interface BroadcastCodecResult<out T> {
    data class Ok<T>(val value: T) : BroadcastCodecResult<T>

    data class Err(val errorCode: String) : BroadcastCodecResult<Nothing>

    val valueOrNull: T?
        get() = (this as? Ok)?.value

    val errorOrNull: String?
        get() = (this as? Err)?.errorCode
}

/**
 * Strict pure-JVM JSON AST and parser supporting 64 KiB Base64 ciphertexts (`87,384` chars), strict
 * boolean vs integer distinction (`StrictBool` / `strict=True`), duplicate-key rejection, and
 * deterministic sorted-key canonical serialization.
 */
sealed interface BroadcastJson {
    data object Null : BroadcastJson

    data class BoolVal(val value: Boolean) : BroadcastJson

    data class IntVal(val value: Long) : BroadcastJson

    data class DoubleVal(val value: Double) : BroadcastJson

    data class StrVal(val value: String) : BroadcastJson

    data class ArrVal(val items: List<BroadcastJson>) : BroadcastJson

    data class ObjVal(val entries: Map<String, BroadcastJson>) : BroadcastJson

    fun strictString(): String? = (this as? StrVal)?.value

    fun strictBool(): Boolean? = (this as? BoolVal)?.value

    fun strictLong(): Long? = (this as? IntVal)?.value

    fun strictInt(): Int? =
        (this as? IntVal)?.value?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()

    fun toCanonicalJson(): String {
        val sb = StringBuilder()
        appendCanonical(sb, this)
        return sb.toString()
    }

    companion object {
        const val MAX_JSON_INPUT_CHARS = 524_288
        const val MAX_STRING_LENGTH = 180_000
        const val MAX_ARRAY_ITEMS = 1_024
        const val MAX_OBJECT_ENTRIES = 1_024
        const val MAX_NESTING_DEPTH = 24

        private val KEY_COMPARATOR =
            Comparator<String> { a, b ->
                val itA = a.codePoints().iterator()
                val itB = b.codePoints().iterator()
                while (itA.hasNext() && itB.hasNext()) {
                    val cpA = itA.nextInt()
                    val cpB = itB.nextInt()
                    if (cpA != cpB) return@Comparator cpA.compareTo(cpB)
                }
                when {
                    itA.hasNext() -> 1
                    itB.hasNext() -> -1
                    else -> 0
                }
            }

        fun parse(raw: String): BroadcastJson? {
            if (raw.isEmpty() || raw.length > MAX_JSON_INPUT_CHARS) return null
            return StrictBroadcastJsonReader(raw).parseRoot()
        }

        internal fun hasUnpairedSurrogate(text: String): Boolean {
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (Character.isHighSurrogate(c)) {
                    if (i + 1 >= text.length || !Character.isLowSurrogate(text[i + 1])) return true
                    i += 2
                } else if (Character.isLowSurrogate(c)) {
                    return true
                } else {
                    i++
                }
            }
            return false
        }

        private fun appendCanonical(sb: StringBuilder, value: BroadcastJson) {
            when (value) {
                Null -> sb.append("null")
                is BoolVal -> sb.append(if (value.value) "true" else "false")
                is IntVal -> sb.append(value.value)
                is DoubleVal -> {
                    val d = value.value
                    if (!d.isFinite()) sb.append("null") else sb.append(d)
                }
                is StrVal -> appendEscaped(sb, value.value)
                is ArrVal -> {
                    sb.append('[')
                    value.items.forEachIndexed { idx, item ->
                        if (idx > 0) sb.append(',')
                        appendCanonical(sb, item)
                    }
                    sb.append(']')
                }
                is ObjVal -> {
                    sb.append('{')
                    value.entries.keys.sortedWith(KEY_COMPARATOR).forEachIndexed { idx, key ->
                        if (idx > 0) sb.append(',')
                        appendEscaped(sb, key)
                        sb.append(':')
                        appendCanonical(sb, value.entries[key] ?: Null)
                    }
                    sb.append('}')
                }
            }
        }

        private fun appendEscaped(sb: StringBuilder, text: String) {
            require(!hasUnpairedSurrogate(text)) { "Unpaired surrogate in canonical JSON" }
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
    }
}

private class StrictBroadcastJsonReader(private val src: String) {
    private var pos = 0

    fun parseRoot(): BroadcastJson? {
        val v = parseValue(0) ?: return null
        skipWs()
        return if (pos == src.length) v else null
    }

    private fun skipWs() {
        while (pos < src.length && src[pos] in " \t\r\n") pos++
    }

    private fun parseValue(depth: Int): BroadcastJson? {
        if (depth > BroadcastJson.MAX_NESTING_DEPTH) return null
        skipWs()
        if (pos >= src.length) return null
        return when (src[pos]) {
            '{' -> parseObject(depth + 1)
            '[' -> parseArray(depth + 1)
            '"' -> parseString()?.let(BroadcastJson::StrVal)
            't' ->
                if (src.startsWith("true", pos)) {
                    pos += 4
                    BroadcastJson.BoolVal(true)
                } else null
            'f' ->
                if (src.startsWith("false", pos)) {
                    pos += 5
                    BroadcastJson.BoolVal(false)
                } else null
            'n' ->
                if (src.startsWith("null", pos)) {
                    pos += 4
                    BroadcastJson.Null
                } else null
            else -> parseNumber()
        }
    }

    private fun parseObject(depth: Int): BroadcastJson.ObjVal? {
        pos++
        skipWs()
        val map = LinkedHashMap<String, BroadcastJson>()
        if (pos < src.length && src[pos] == '}') {
            pos++
            return BroadcastJson.ObjVal(map)
        }
        while (pos < src.length) {
            if (map.size >= BroadcastJson.MAX_OBJECT_ENTRIES) return null
            skipWs()
            val key = parseString() ?: return null
            if (key in map) return null
            skipWs()
            if (pos >= src.length || src[pos] != ':') return null
            pos++
            val value = parseValue(depth) ?: return null
            map[key] = value
            skipWs()
            if (pos >= src.length) return null
            when (src[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return BroadcastJson.ObjVal(map)
                }
                else -> return null
            }
        }
        return null
    }

    private fun parseArray(depth: Int): BroadcastJson.ArrVal? {
        pos++
        skipWs()
        val items = ArrayList<BroadcastJson>()
        if (pos < src.length && src[pos] == ']') {
            pos++
            return BroadcastJson.ArrVal(items)
        }
        while (pos < src.length) {
            if (items.size >= BroadcastJson.MAX_ARRAY_ITEMS) return null
            val item = parseValue(depth) ?: return null
            items.add(item)
            skipWs()
            if (pos >= src.length) return null
            when (src[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return BroadcastJson.ArrVal(items)
                }
                else -> return null
            }
        }
        return null
    }

    private fun parseString(): String? {
        if (pos >= src.length || src[pos] != '"') return null
        pos++
        val out = StringBuilder()
        while (pos < src.length) {
            val c = src[pos++]
            if (c == '"') {
                val res = out.toString()
                return if (BroadcastJson.hasUnpairedSurrogate(res)) null else res
            }
            if (c == '\\') {
                if (pos >= src.length || out.length >= BroadcastJson.MAX_STRING_LENGTH) return null
                if (!appendEscape(out)) return null
            } else {
                if (c.code < 0x20 || out.length >= BroadcastJson.MAX_STRING_LENGTH) return null
                out.append(c)
            }
        }
        return null
    }

    private fun appendEscape(out: StringBuilder): Boolean {
        return when (val esc = src[pos++]) {
            '"',
            '\\',
            '/' -> {
                out.append(esc)
                true
            }
            'b' -> {
                out.append('\b')
                true
            }
            'f' -> {
                out.append('\u000C')
                true
            }
            'n' -> {
                out.append('\n')
                true
            }
            'r' -> {
                out.append('\r')
                true
            }
            't' -> {
                out.append('\t')
                true
            }
            'u' -> {
                if (pos + 4 > src.length) return false
                val code = src.substring(pos, pos + 4).toIntOrNull(16) ?: return false
                out.append(code.toChar())
                pos += 4
                true
            }
            else -> false
        }
    }

    private fun parseNumber(): BroadcastJson? {
        val start = pos
        if (src[pos] == '-') pos++
        val digitsStart = pos
        while (pos < src.length && src[pos].isDigit()) pos++
        if (pos == digitsStart) return null
        var isFloat = false
        if (pos < src.length && src[pos] == '.') {
            isFloat = true
            pos++
            val fracStart = pos
            while (pos < src.length && src[pos].isDigit()) pos++
            if (pos == fracStart) return null
        }
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            val expStart = pos
            while (pos < src.length && src[pos].isDigit()) pos++
            if (pos == expStart) return null
        }
        val token = src.substring(start, pos)
        return if (isFloat) {
            token.toDoubleOrNull()?.takeIf { it.isFinite() }?.let(BroadcastJson::DoubleVal)
        } else {
            token.toLongOrNull()?.let(BroadcastJson::IntVal)
        }
    }
}

/**
 * Pure-JVM UAX #29 extended grapheme cluster counter, deterministic truncator, and text sanitizer
 * matching Swift 6 `String.count` identically across emoji ZWJ sequences, skin tones, regional
 * indicator flags, Hangul Jamo L/V/T, and combining marks.
 */
object BroadcastGraphemes {
    private fun isDisallowedControl(cp: Int): Boolean =
        (cp in 0x0000..0x001F && cp != '\n'.code && cp != '\r'.code && cp != '\t'.code) ||
            cp in 0x007F..0x009F ||
            cp in 0x202A..0x202E ||
            cp in 0x2066..0x2069

    private fun isUnicodeWhitespace(cp: Int): Boolean =
        Character.isWhitespace(cp) || Character.isSpaceChar(cp)

    private fun isGraphemeExtender(cp: Int): Boolean {
        val t = Character.getType(cp).toByte()
        return t == Character.NON_SPACING_MARK ||
            t == Character.ENCLOSING_MARK ||
            t == Character.COMBINING_SPACING_MARK ||
            cp in 0xFE00..0xFE0F ||
            cp in 0xE0100..0xE01EF ||
            cp in 0x1F3FB..0x1F3FF ||
            cp in 0xE0020..0xE007F
    }

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    private fun isHangulL(cp: Int): Boolean = cp in 0x1100..0x115F || cp in 0xA960..0xA97C

    private fun isHangulV(cp: Int): Boolean = cp in 0x1160..0x11A7 || cp in 0xD7B0..0xD7C6

    private fun isHangulT(cp: Int): Boolean = cp in 0x11A8..0x11FF || cp in 0xD7CB..0xD7FB

    private fun isHangulLVOrLVT(cp: Int): Boolean = cp in 0xAC00..0xD7A3

    private fun isHangulLV(cp: Int): Boolean = isHangulLVOrLVT(cp) && (cp - 0xAC00) % 28 == 0

    private fun isEmojiBase(cp: Int): Boolean =
        cp in 0x1F000..0x1FAFF ||
            cp in 0x2600..0x27BF ||
            cp in 0x2300..0x23FF ||
            cp in 0x2B00..0x2BFF ||
            cp in 0x25AA..0x25FE ||
            cp in 0x2194..0x21AA ||
            cp == 0x203C ||
            cp == 0x2049 ||
            cp == 0x00A9 ||
            cp == 0x00AE ||
            cp == 0x2122 ||
            cp == 0x2139 ||
            cp == 0x24C2 ||
            cp == 0x2934 ||
            cp == 0x2935 ||
            cp == 0x3030 ||
            cp == 0x303D ||
            cp == 0x3297 ||
            cp == 0x3299

    private fun advanceHangulCluster(text: String, firstCp: Int, afterFirst: Int): Int {
        var idx = afterFirst
        var sawV = isHangulV(firstCp) || isHangulLV(firstCp)
        var sawT = isHangulT(firstCp) || (isHangulLVOrLVT(firstCp) && !isHangulLV(firstCp))
        var inL = isHangulL(firstCp)
        while (idx < text.length) {
            val cp = text.codePointAt(idx)
            when {
                inL && isHangulL(cp) -> idx += Character.charCount(cp)
                inL && (isHangulV(cp) || isHangulLV(cp)) -> {
                    inL = false
                    sawV = true
                    idx += Character.charCount(cp)
                }
                inL && isHangulLVOrLVT(cp) -> {
                    inL = false
                    sawT = true
                    idx += Character.charCount(cp)
                }
                sawV && !sawT && isHangulV(cp) -> idx += Character.charCount(cp)
                (sawV || sawT) && isHangulT(cp) -> {
                    sawV = false
                    sawT = true
                    idx += Character.charCount(cp)
                }
                else -> break
            }
        }
        return idx
    }

    fun nextGraphemeEnd(text: String, start: Int): Int {
        if (start >= text.length) return text.length
        val firstCp = text.codePointAt(start)
        var idx = start + Character.charCount(firstCp)
        if (firstCp == '\r'.code && idx < text.length && text[idx] == '\n') {
            return idx + 1
        }
        if (
            isHangulL(firstCp) ||
                isHangulV(firstCp) ||
                isHangulT(firstCp) ||
                isHangulLVOrLVT(firstCp)
        ) {
            idx = advanceHangulCluster(text, firstCp, idx)
        } else if (isRegionalIndicator(firstCp) && idx < text.length) {
            val secondCp = text.codePointAt(idx)
            if (isRegionalIndicator(secondCp)) {
                idx += Character.charCount(secondCp)
            }
        }
        var inEmoji = isEmojiBase(firstCp)
        while (idx < text.length) {
            val cp = text.codePointAt(idx)
            if (isGraphemeExtender(cp)) {
                idx += Character.charCount(cp)
            } else if (cp == 0x200D && inEmoji) {
                val afterZwj = idx + Character.charCount(cp)
                if (afterZwj < text.length && isEmojiBase(text.codePointAt(afterZwj))) {
                    idx = afterZwj + Character.charCount(text.codePointAt(afterZwj))
                    inEmoji = true
                } else {
                    break
                }
            } else {
                break
            }
        }
        return idx
    }

    fun count(text: String): Int {
        var clusters = 0
        var idx = 0
        while (idx < text.length) {
            idx = nextGraphemeEnd(text, idx)
            clusters++
        }
        return clusters
    }

    fun truncate(text: String, maxGraphemes: Int): String {
        if (maxGraphemes <= 0 || text.isEmpty()) return ""
        var clusters = 0
        var idx = 0
        while (idx < text.length && clusters < maxGraphemes) {
            idx = nextGraphemeEnd(text, idx)
            clusters++
        }
        return if (idx >= text.length) text else text.substring(0, idx)
    }

    /**
     * Live-typing single-line sanitizer: converts `\r\n`/`\r`/`\n`/`\t` to `' '` and strips
     * disallowed control/BiDi characters and unpaired surrogates without trimming spaces.
     */
    fun sanitizeSingleLineDraft(raw: String): String {
        if (BroadcastJson.hasUnpairedSurrogate(raw)) return ""
        val sb = StringBuilder(raw.length)
        var prevCarriageReturn = false
        var idx = 0
        while (idx < raw.length) {
            val cp = raw.codePointAt(idx)
            idx += Character.charCount(cp)
            if (cp == '\n'.code && prevCarriageReturn) {
                prevCarriageReturn = false
                continue
            }
            prevCarriageReturn = (cp == '\r'.code)
            if (cp == '\n'.code || cp == '\r'.code || cp == '\t'.code) {
                sb.append(' ')
            } else if (isDisallowedControl(cp)) {
                continue
            } else {
                sb.appendCodePoint(cp)
            }
        }
        return sb.toString()
    }

    fun sanitizeSingleLine(raw: String): String {
        if (BroadcastJson.hasUnpairedSurrogate(raw)) return ""
        val sb = StringBuilder(raw.length)
        var prevSpace = false
        var idx = 0
        while (idx < raw.length) {
            val cp = raw.codePointAt(idx)
            idx += Character.charCount(cp)
            if (isDisallowedControl(cp)) continue
            if (cp == '\n'.code || cp == '\r'.code || cp == '\t'.code || isUnicodeWhitespace(cp)) {
                if (!prevSpace && sb.isNotEmpty()) {
                    sb.append(' ')
                    prevSpace = true
                }
            } else {
                sb.appendCodePoint(cp)
                prevSpace = false
            }
        }
        if (sb.isNotEmpty() && sb[sb.length - 1] == ' ') {
            sb.setLength(sb.length - 1)
        }
        return sb.toString()
    }
}

/**
 * Canonical protocol constants, domain-separated `distributionHash` matching `vipi-backend`
 * (`723bb874`), TTL clamping, and strict Base64 / ISO-8601 helpers.
 */
object BroadcastsPolicy {
    const val SCHEMA_VERSION = 1
    const val DISTRIBUTION_HASH_DOMAIN_PREFIX = "vipi-broadcast-dist-v1\u0000"
    const val MIN_TTL_SECONDS = 60
    const val MAX_TTL_SECONDS = 86_400
    const val DEFAULT_TTL_SECONDS = 86_400
    const val MAX_WIRE_RAW_TTL_SECONDS = 31_536_000
    const val MIN_CIPHERTEXT_BYTES = 32
    const val MAX_CIPHERTEXT_BYTES = 65_536
    const val MIN_SEALED_HEADER_BYTES = 32
    const val MAX_SEALED_HEADER_BYTES = 4_096
    const val MIN_CIRCLE_SLOT = 0
    const val MAX_CIRCLE_SLOT = 63
    const val MAX_DISTRIBUTION_ID_LEN = 128
    const val MAX_KIND_SLUG_LEN = 32
    const val MAX_RECIPIENTS = 128
    const val MAX_FETCH_LIMIT = 100
    const val DEFAULT_FETCH_LIMIT = 50
    const val MAX_ACK_BATCH = 100
    const val MAX_CURSOR_LEN = 512

    const val MIN_BROADCAST_TTL_MS = 60_000L
    const val MAX_BROADCAST_TTL_MS = 86_400_000L
    const val MAX_STATUS_NOTE_GRAPHEMES = 60
    const val MAX_CAPTION_GRAPHEMES = 280
    const val MAX_VOICE_TRANSCRIPT_GRAPHEMES = 160
    const val MAX_VOICE_POSTCARD_DURATION_MS = 60_000L
    const val MAX_VOICE_WAVEFORM_SAMPLES = 96
    const val MAX_DM_REPLY_STUB_BYTES = 8_192

    const val MORNING_START_MIN = 300
    const val MORNING_END_MIN = 690
    const val GOODNIGHT_START_MIN = 1_200
    const val GOODNIGHT_END_MIN = 120
    const val CROSS_TZ_MIN_DELTA_SECONDS = 7_200
    const val CROSS_TZ_MAX_AGE_MS = 21_600_000L

    const val HORIZON_FRESH_MAX_AGE_MS = 3_600_000L
    const val HORIZON_WARM_MAX_AGE_MS = 21_600_000L
    const val HORIZON_TOP_ORB_LIMIT = 3

    const val DEFAULT_WIDGET_ITEMS = 4
    const val MAX_WIDGET_ITEMS = 8

    const val MAX_PARCEL_CARDS = 3
    const val MAX_PARCEL_CARD_SECONDS = 60
    const val MAX_PARCEL_TOTAL_SECONDS = 60

    val RITUAL_MILESTONES: List<Int> = listOf(10, 30, 100, 365)

    val LOCAL_VAULT_KINDS: Set<String> =
        setOf(
            "broadcast-payload",
            "broadcast-circle-key",
            "ritual-keepsake",
            "broadcast-widget-snapshot",
            "parcel-unwrap-state",
        )

    private val KIND_SLUG_REGEX = Regex("^[a-z][a-z0-9_]{0,31}$")
    private val DISTRIBUTION_ID_REGEX = Regex("^[A-Za-z0-9_.:-]{1,128}$")
    private val HEX64_REGEX = Regex("^[0-9a-f]{64}$")
    private val SENDER_LEAK_KEYS = setOf("sender_id", "sender_device_id")

    fun sha256Hex(rawBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawBytes)
        val out = StringBuilder(64)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            out.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0F])
        }
        return out.toString()
    }

    fun sha256Hex(utf8Text: String): String = sha256Hex(utf8Text.toByteArray(Charsets.UTF_8))

    /**
     * Computes the exact `vipi-backend` (`723bb874`) `hash_distribution_id` 64-hex SHA-256 digest:
     * `SHA-256("vipi-broadcast-dist-v1\0" + ("dist:<id>" | "slot:<slot>" | "default"))`.
     */
    fun distributionHash(distributionId: String?, circleSlot: Int? = null): String {
        val token =
            when {
                distributionId != null -> "dist:$distributionId"
                circleSlot != null -> "slot:$circleSlot"
                else -> "default"
            }
        return sha256Hex(DISTRIBUTION_HASH_DOMAIN_PREFIX + token)
    }

    /** Clamps valid requested `ttlSeconds` (`1..31,536,000`) strictly into `[60, 86_400]`. */
    fun clampTtlSeconds(ttlSeconds: Int): Int? {
        if (ttlSeconds < 1 || ttlSeconds > MAX_WIRE_RAW_TTL_SECONDS) return null
        return ttlSeconds.coerceIn(MIN_TTL_SECONDS, MAX_TTL_SECONDS)
    }

    fun isValidKindSlug(raw: String): Boolean = KIND_SLUG_REGEX.matches(raw)

    fun isValidDistributionId(raw: String): Boolean = DISTRIBUTION_ID_REGEX.matches(raw)

    fun isValidSha256Hex(raw: String): Boolean = HEX64_REGEX.matches(raw)

    fun isSenderLeakKey(key: String): Boolean = key.lowercase(Locale.ROOT) in SENDER_LEAK_KEYS

    fun decodeStrictBase64(raw: String): ByteArray? {
        if (raw.isEmpty() || raw.length % 4 != 0) return null
        for (i in raw.indices) {
            val ch = raw[i]
            val ok =
                ch in 'A'..'Z' ||
                    ch in 'a'..'z' ||
                    ch in '0'..'9' ||
                    ch == '+' ||
                    ch == '/' ||
                    (ch == '=' && i >= raw.length - 2)
            if (!ok) return null
        }
        if (raw[raw.length - 2] == '=' && raw[raw.length - 1] != '=') return null
        val decoded =
            try {
                Base64.getDecoder().decode(raw)
            } catch (_: IllegalArgumentException) {
                return null
            }
        return if (Base64.getEncoder().encodeToString(decoded) == raw) decoded else null
    }

    fun encodeBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun parseIsoTimestampMs(raw: String): Long? {
        if (raw.isEmpty() || raw.length > 64) return null
        return try {
            OffsetDateTime.parse(raw).toInstant().toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }

    fun formatIsoTimestampUtc(epochMs: Long): String =
        DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
            Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.UTC)
        )
}
