package co.fallsoft.vipi.auth

import java.math.BigDecimal
import java.util.Base64

/**
 * Pure JVM JWT expiration reader for proactive client-side refresh scheduling. Never validates
 * signatures and fails safe to `null` / `false` on opaque or malformed tokens.
 */
fun parseJwtExpirationEpochSeconds(token: String): Long? {
    if (token.length > 65_536) return null
    val parts = token.split('.')
    if (parts.size != 3 || parts[0].isEmpty() || parts[1].isEmpty()) return null
    val headerJson = decodeBase64UrlUtf8(parts[0]) ?: return null
    if (!isJsonObject(headerJson)) return null
    val payloadJson = decodeBase64UrlUtf8(parts[1]) ?: return null
    return extractTopLevelNumericExp(payloadJson)
}

fun isJwtExpiredOrExpiringSoon(
    token: String,
    nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    skewSeconds: Long = 90L,
): Boolean {
    val exp = parseJwtExpirationEpochSeconds(token) ?: return false
    if (exp <= nowEpochSeconds) return true
    val effectiveSkew = skewSeconds.coerceAtLeast(0L)
    if (nowEpochSeconds < 0L && exp > Long.MAX_VALUE + nowEpochSeconds) return false
    return (exp - nowEpochSeconds) <= effectiveSkew
}

private fun decodeBase64UrlUtf8(segment: String): String? = runCatching {
    Base64.getUrlDecoder().decode(segment).toString(Charsets.UTF_8)
}
    .getOrNull()

private fun isJsonObject(raw: String): Boolean {
    val trimmed = raw.trim()
    return trimmed.startsWith('{') && trimmed.endsWith('}')
}

private fun extractTopLevelNumericExp(json: String): Long? {
    val scanner = JsonObjectScanner(json)
    return scanner.findExpEpochSeconds()
}

private class JsonObjectScanner(private val text: String) {
    private var index = 0

    fun findExpEpochSeconds(): Long? {
        skipWhitespace()
        if (!consume('{')) return null
        skipWhitespace()
        if (peek() == '}') return null
        while (index < text.length) {
            skipWhitespace()
            val key = readString() ?: return null
            skipWhitespace()
            if (!consume(':')) return null
            skipWhitespace()
            if (key == "exp") {
                return readNumericLong()
            }
            if (!skipValue()) return null
            skipWhitespace()
            when (peek()) {
                ',' -> index++
                '}' -> return null
                else -> return null
            }
        }
        return null
    }

    private fun peek(): Char? = if (index < text.length) text[index] else null

    private fun consume(expected: Char): Boolean {
        if (peek() != expected) return false
        index++
        return true
    }

    private fun skipWhitespace() {
        while (index < text.length && text[index] in charArrayOf(' ', '\t', '\r', '\n')) {
            index++
        }
    }

    private fun readString(): String? {
        if (!consume('"')) return null
        val out = StringBuilder()
        while (index < text.length) {
            val ch = text[index++]
            when (ch) {
                '"' -> return out.toString()
                '\\' -> {
                    if (index >= text.length) return null
                    val esc = text[index++]
                    when (esc) {
                        '"',
                        '\\',
                        '/' -> out.append(esc)
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (index + 4 > text.length) return null
                            val hex = text.substring(index, index + 4)
                            val code = hex.toIntOrNull(16) ?: return null
                            out.append(code.toChar())
                            index += 4
                        }
                        else -> return null
                    }
                }
                else -> {
                    if (ch.code < 0x20) return null
                    out.append(ch)
                }
            }
        }
        return null
    }

    private fun readNumericLong(): Long? {
        val start = index
        if (peek() == '-') index++
        val intStart = index
        while (index < text.length && text[index] in '0'..'9') index++
        if (index == intStart) return null
        if (index > intStart + 1 && text[intStart] == '0') return null
        var isSimpleInt = true
        if (peek() == '.') {
            isSimpleInt = false
            index++
            val fracStart = index
            while (index < text.length && text[index] in '0'..'9') index++
            if (index == fracStart) return null
        }
        if (peek() == 'e' || peek() == 'E') {
            isSimpleInt = false
            index++
            if (peek() == '+' || peek() == '-') index++
            val expStart = index
            while (index < text.length && text[index] in '0'..'9') index++
            if (index == expStart) return null
        }
        val raw = text.substring(start, index)
        return if (isSimpleInt) {
            raw.toLongOrNull()
        } else {
            runCatching { BigDecimal(raw).toBigInteger().longValueExact() }.getOrNull()
        }
    }

    private fun skipValue(): Boolean {
        skipWhitespace()
        return when (peek()) {
            '"' -> readString() != null
            '{' -> skipBalanced('{', '}')
            '[' -> skipBalanced('[', ']')
            't' -> consumeLiteral("true")
            'f' -> consumeLiteral("false")
            'n' -> consumeLiteral("null")
            '-',
            in '0'..'9' -> readNumberToken()
            else -> false
        }
    }

    private fun skipBalanced(open: Char, close: Char): Boolean {
        if (!consume(open)) return false
        var depth = 1
        while (index < text.length && depth > 0) {
            when (text[index]) {
                '"' -> if (readString() == null) return false
                open -> {
                    depth++
                    index++
                }
                close -> {
                    depth--
                    index++
                }
                else -> index++
            }
        }
        return depth == 0
    }

    private fun consumeLiteral(literal: String): Boolean {
        if (!text.startsWith(literal, index)) return false
        index += literal.length
        return true
    }

    private fun readNumberToken(): Boolean {
        val start = index
        if (peek() == '-') index++
        val intStart = index
        while (index < text.length && text[index] in '0'..'9') index++
        if (index == intStart) return false
        if (peek() == '.') {
            index++
            val fracStart = index
            while (index < text.length && text[index] in '0'..'9') index++
            if (index == fracStart) return false
        }
        if (peek() == 'e' || peek() == 'E') {
            index++
            if (peek() == '+' || peek() == '-') index++
            val expStart = index
            while (index < text.length && text[index] in '0'..'9') index++
            if (index == expStart) return false
        }
        return index > start
    }
}
