package co.fallsoft.vipi.chat

import java.math.BigDecimal
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.floor

/**
 * Parses a canonical 36-character UUID string, rejecting lenient JVM short forms (e.g.
 * `"1-1-4001-8001-1"`) to match Swift `UUID(uuidString:)` exactly.
 */
fun parseCanonicalUuid(raw: String): UUID? {
    if (raw.length != 36) return null
    val parsed = runCatching { UUID.fromString(raw) }.getOrNull() ?: return null
    return parsed.takeIf { raw.lowercase(Locale.ROOT) == it.toString() }
}

/**
 * Pure-JVM canonical JSON AST and recursive-descent parser shared across `:core` Wave 6B codecs.
 */
sealed interface CollabJsonValue {
    data object Null : CollabJsonValue

    data class Bool(val value: Boolean) : CollabJsonValue

    data class IntNum(val value: Long) : CollabJsonValue

    data class DoubleNum(val value: Double) : CollabJsonValue

    data class Str(val value: String) : CollabJsonValue

    data class Arr(val items: List<CollabJsonValue>) : CollabJsonValue

    data class Obj(val entries: Map<String, CollabJsonValue>) : CollabJsonValue

    fun asStringOrNull(): String? = (this as? Str)?.value

    fun asLongOrNull(): Long? =
        when (this) {
            is IntNum -> value
            is DoubleNum ->
                if (
                    value.isFinite() &&
                        value % 1.0 == 0.0 &&
                        value >= Long.MIN_VALUE.toDouble() &&
                        value < Long.MAX_VALUE.toDouble()
                ) {
                    value.toLong()
                } else {
                    null
                }
            else -> null
        }

    fun asBoolOrNull(): Boolean? = (this as? Bool)?.value

    fun toCanonicalJson(): String {
        val sb = StringBuilder()
        appendJson(sb, this)
        return sb.toString()
    }

    companion object {
        val UNICODE_SCALAR_COMPARATOR =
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

        fun appendJson(sb: StringBuilder, value: CollabJsonValue) {
            when (value) {
                Null -> sb.append("null")
                is Bool -> sb.append(if (value.value) "true" else "false")
                is IntNum -> sb.append(value.value)
                is DoubleNum -> {
                    val d = value.value
                    when {
                        !d.isFinite() -> sb.append("null")
                        d == 0.0 -> sb.append('0')
                        d == floor(d) && abs(d) < 1e15 -> sb.append(d.toLong())
                        else ->
                            sb.append(BigDecimal.valueOf(d).stripTrailingZeros().toPlainString())
                    }
                }
                is Str -> appendEscapedString(sb, value.value)
                is Arr -> {
                    sb.append('[')
                    value.items.forEachIndexed { idx, elem ->
                        if (idx > 0) sb.append(',')
                        appendJson(sb, elem)
                    }
                    sb.append(']')
                }
                is Obj -> {
                    sb.append('{')
                    value.entries.keys.sortedWith(UNICODE_SCALAR_COMPARATOR).forEachIndexed {
                        idx,
                        key ->
                        if (idx > 0) sb.append(',')
                        appendEscapedString(sb, key)
                        sb.append(':')
                        appendJson(sb, value.entries[key] ?: Null)
                    }
                    sb.append('}')
                }
            }
        }

        fun appendEscapedString(sb: StringBuilder, text: String) {
            require(!hasUnpairedSurrogate(text)) {
                "Unpaired UTF-16 surrogate is forbidden in canonical JSON"
            }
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
                    else -> {
                        if (ch.code < 0x20) {
                            sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                        } else {
                            sb.append(ch)
                        }
                    }
                }
            }
            sb.append('"')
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

        const val MAX_JSON_INPUT_CHARS = 1_048_576
        const val MAX_STRING_LENGTH = 65_536
        const val MAX_ARRAY_ITEMS = 1_024
        const val MAX_OBJECT_ENTRIES = 1_024

        fun parse(
            json: String,
            maxChars: Int = MAX_JSON_INPUT_CHARS,
            maxArrayItems: Int = MAX_ARRAY_ITEMS,
        ): CollabJsonValue? {
            if (json.length > maxChars) return null
            return CollabJsonReader(json, maxChars, maxArrayItems).parseRoot()
        }
    }
}

private class CollabJsonReader(
    private val src: String,
    private val maxChars: Int = CollabJsonValue.MAX_JSON_INPUT_CHARS,
    private val maxArrayItems: Int = CollabJsonValue.MAX_ARRAY_ITEMS,
) {
    private var pos = 0

    fun parseRoot(): CollabJsonValue? {
        if (src.length > maxChars) return null
        val value = parseValue(depth = 0) ?: return null
        skipWs()
        return if (pos == src.length) value else null
    }

    private fun skipWs() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun parseValue(depth: Int): CollabJsonValue? {
        if (depth > 24) return null
        skipWs()
        if (pos >= src.length) return null
        return when (src[pos]) {
            '{' -> parseObject(depth + 1)
            '[' -> parseArray(depth + 1)
            '"' -> parseString()?.let { CollabJsonValue.Str(it) }
            't' ->
                if (src.startsWith("true", pos)) {
                    pos += 4
                    CollabJsonValue.Bool(true)
                } else null
            'f' ->
                if (src.startsWith("false", pos)) {
                    pos += 5
                    CollabJsonValue.Bool(false)
                } else null
            'n' ->
                if (src.startsWith("null", pos)) {
                    pos += 4
                    CollabJsonValue.Null
                } else null
            else -> parseNumber()
        }
    }

    private fun parseObject(depth: Int): CollabJsonValue.Obj? {
        if (pos >= src.length || src[pos] != '{') return null
        pos++
        skipWs()
        val map = LinkedHashMap<String, CollabJsonValue>()
        if (pos < src.length && src[pos] == '}') {
            pos++
            return CollabJsonValue.Obj(map)
        }
        while (pos < src.length) {
            if (map.size >= CollabJsonValue.MAX_OBJECT_ENTRIES) return null
            skipWs()
            val key = parseString() ?: return null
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
                    return CollabJsonValue.Obj(map)
                }
                else -> return null
            }
        }
        return null
    }

    private fun parseArray(depth: Int): CollabJsonValue.Arr? {
        if (pos >= src.length || src[pos] != '[') return null
        pos++
        skipWs()
        val items = ArrayList<CollabJsonValue>()
        if (pos < src.length && src[pos] == ']') {
            pos++
            return CollabJsonValue.Arr(items)
        }
        while (pos < src.length) {
            if (items.size >= maxArrayItems) return null
            val elem = parseValue(depth) ?: return null
            items.add(elem)
            skipWs()
            if (pos >= src.length) return null
            when (src[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return CollabJsonValue.Arr(items)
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
            when (c) {
                '"' -> {
                    val result = out.toString()
                    return if (CollabJsonValue.hasUnpairedSurrogate(result)) null else result
                }
                '\\' -> {
                    if (out.length >= CollabJsonValue.MAX_STRING_LENGTH) return null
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
                            val code = src.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                            out.append(code.toChar())
                            pos += 4
                        }
                        else -> return null
                    }
                }
                else -> {
                    if (c.code < 0x20 || out.length >= CollabJsonValue.MAX_STRING_LENGTH) {
                        return null
                    }
                    out.append(c)
                }
            }
        }
        return null
    }

    private fun parseNumber(): CollabJsonValue? {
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
            val d = token.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
            CollabJsonValue.DoubleNum(d)
        } else {
            val l = token.toLongOrNull()
            if (l != null) CollabJsonValue.IntNum(l)
            else token.toDoubleOrNull()?.takeIf { it.isFinite() }?.let(CollabJsonValue::DoubleNum)
        }
    }
}
