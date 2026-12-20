package co.fallsoft.vipi.backup

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import org.json.JSONObject

/**
 * Pure-Kotlin strict RFC 8259 flat JSON object parser for `VIPIHST1` backup records.
 *
 * Avoids `android.util.JsonReader` stub limitations on JVM while enforcing stricter invariants:
 * strict UTF-8, no duplicate keys, no trailing bytes/commas, no unescaped control characters, valid
 * Unicode surrogate pairs only, and values restricted to strings, `null`, or canonical non-negative
 * integer `Long`s (`0|[1-9][0-9]*`).
 */
internal object StrictFlatJsonParser {
    private const val MAX_FIELDS = 16
    internal const val MAX_RECORD_BYTES = 262_144

    fun parseObject(bytes: ByteArray, maxBytes: Int = MAX_RECORD_BYTES): JSONObject {
        if (bytes.size > maxBytes) {
            throw IOException("Backup record exceeds maximum allowed size")
        }
        val text =
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        return Reader(text).parseRootObject()
    }

    internal fun strictUtf8Bytes(value: String): ByteArray {
        val encoded =
            Charsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .encode(CharBuffer.wrap(value))
        return ByteArray(encoded.remaining()).also(encoded::get)
    }

    private class Reader(private val input: String) {
        private var pos = 0

        fun parseRootObject(): JSONObject {
            skipWhitespace()
            expect('{')
            skipWhitespace()
            val result = JSONObject()
            val seen = HashSet<String>()
            if (peek() == '}') {
                pos++
                skipWhitespace()
                ensureEnd()
                return result
            }
            while (true) {
                if (seen.size >= MAX_FIELDS) throw IOException("Too many fields in backup record")
                skipWhitespace()
                if (peek() != '"') throw IOException("Expected object key string")
                val name = readString()
                if (!seen.add(name)) throw IOException("Duplicate key in backup record")
                skipWhitespace()
                expect(':')
                skipWhitespace()
                val value = readFlatValue()
                result.put(name, value)
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        skipWhitespace()
                        ensureEnd()
                        return result
                    }
                    else -> throw IOException("Expected ',' or '}' in backup record")
                }
            }
        }

        private fun readFlatValue(): Any {
            return when (val ch = peek()) {
                '"' -> readString()
                'n' -> {
                    expectLiteral("null")
                    JSONObject.NULL
                }
                in '0'..'9' -> readNonNegativeLong()
                else -> throw IOException("Unsupported backup record value token: '$ch'")
            }
        }

        private fun readNonNegativeLong(): Long {
            val start = pos
            val first = input[pos++]
            if (first == '0') {
                val next = peekOrNull()
                if (next != null && next in '0'..'9') {
                    throw IOException("Leading zero in backup record integer")
                }
            } else {
                while (pos < input.length && input[pos] in '0'..'9') {
                    pos++
                }
            }
            val next = peekOrNull()
            if (next == '.' || next == 'e' || next == 'E') {
                throw IOException("Non-integer number in backup record")
            }
            val raw = input.substring(start, pos)
            return raw.toLongOrNull() ?: throw IOException("Integer overflow in backup record")
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when {
                    ch == '"' -> return out.toString()
                    ch == '\\' -> appendEscaped(out)
                    ch.code < 0x20 ->
                        throw IOException("Unescaped control character in JSON string")
                    Character.isHighSurrogate(ch) -> {
                        if (pos >= input.length || !Character.isLowSurrogate(input[pos])) {
                            throw IOException("Unpaired high surrogate in JSON string")
                        }
                        out.append(ch)
                        out.append(input[pos++])
                    }
                    Character.isLowSurrogate(ch) ->
                        throw IOException("Unpaired low surrogate in JSON string")
                    else -> out.append(ch)
                }
            }
            throw IOException("Unterminated JSON string")
        }

        private fun appendEscaped(out: StringBuilder) {
            if (pos >= input.length) throw IOException("Unterminated escape sequence")
            when (val esc = input[pos++]) {
                '"' -> out.append('"')
                '\\' -> out.append('\\')
                '/' -> out.append('/')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'u' -> appendUnicodeEscape(out)
                else -> throw IOException("Invalid JSON escape sequence: \\$esc")
            }
        }

        private fun appendUnicodeEscape(out: StringBuilder) {
            val codeUnit = readHex4().toChar()
            if (Character.isHighSurrogate(codeUnit)) {
                if (pos + 6 > input.length || input[pos] != '\\' || input[pos + 1] != 'u') {
                    throw IOException("Unpaired escaped high surrogate")
                }
                pos += 2
                val lowUnit = readHex4().toChar()
                if (!Character.isLowSurrogate(lowUnit)) {
                    throw IOException("Invalid escaped low surrogate")
                }
                out.append(codeUnit)
                out.append(lowUnit)
            } else if (Character.isLowSurrogate(codeUnit)) {
                throw IOException("Unpaired escaped low surrogate")
            } else {
                out.append(codeUnit)
            }
        }

        private fun readHex4(): Int {
            if (pos + 4 > input.length) throw IOException("Truncated \\u escape")
            var value = 0
            repeat(4) {
                val ch = input[pos++]
                val digit =
                    when (ch) {
                        in '0'..'9' -> ch - '0'
                        in 'a'..'f' -> ch - 'a' + 10
                        in 'A'..'F' -> ch - 'A' + 10
                        else -> throw IOException("Invalid ASCII hex digit in \\u escape")
                    }
                value = (value shl 4) or digit
            }
            return value
        }

        private fun skipWhitespace() {
            while (pos < input.length) {
                when (input[pos]) {
                    ' ',
                    '\t',
                    '\n',
                    '\r' -> pos++
                    else -> return
                }
            }
        }

        private fun peek(): Char =
            if (pos < input.length) input[pos] else throw IOException("Unexpected end of JSON")

        private fun peekOrNull(): Char? = if (pos < input.length) input[pos] else null

        private fun expect(expected: Char) {
            if (peek() != expected) throw IOException("Expected '$expected' in backup record")
            pos++
        }

        private fun expectLiteral(literal: String) {
            if (!input.startsWith(literal, pos)) {
                throw IOException("Expected '$literal' in backup record")
            }
            pos += literal.length
        }

        private fun ensureEnd() {
            if (pos != input.length) throw IOException("Trailing data after backup record")
        }
    }
}
