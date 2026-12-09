package co.fallsoft.vipi.immersion

/** Semantic category of an on-device detected tag on a photo. */
enum class PhotoVisionKind {
    OBJECT,
    TEXT,
}

/** Normalized `0..1000` bounding box in source-image coordinates (`x2 > x1`, `y2 > y1`). */
data class PhotoVisionBox(val x1: Int, val y1: Int, val x2: Int, val y2: Int) {
    init {
        require(x1 in 0..1000 && y1 in 0..1000 && x2 in 0..1000 && y2 in 0..1000) {
            "PhotoVisionBox coordinates must be in 0..1000: ($x1,$y1,$x2,$y2)"
        }
        require(x2 > x1 && y2 > y1) {
            "PhotoVisionBox must have positive area: ($x1,$y1,$x2,$y2)"
        }
    }

    val width: Int
        get() = x2 - x1

    val height: Int
        get() = y2 - y1

    val centerX: Int
        get() = (x1 + x2) / 2

    val centerY: Int
        get() = (y1 + y2) / 2

    val area: Int
        get() = width * height
}

/** Normalized `0..1000` anchor point in source-image coordinates. */
data class PhotoVisionAnchor(val x: Int, val y: Int) {
    init {
        require(x in 0..1000 && y in 0..1000) {
            "PhotoVisionAnchor coordinates must be in 0..1000: ($x,$y)"
        }
    }
}

/** Single on-device detected object or OCR text block on a photo. */
data class PhotoVisionTag(
    val id: String,
    val kind: PhotoVisionKind,
    val label: String,
    val score: Int,
    val bbox: PhotoVisionBox,
    val anchor: PhotoVisionAnchor,
    val pack: String? = null,
    val script: String? = null,
) {
    init {
        require(id.isNotBlank()) { "PhotoVisionTag id must not be blank" }
        require(label.isNotBlank()) { "PhotoVisionTag label must not be blank" }
        require(score in 0..100) { "PhotoVisionTag score must be in 0..100: $score" }
    }
}

/** Versioned per-attachment on-device vision result persisted inside encrypted MessageVault. */
data class PhotoVisionMetadata(
    val schema: Int = CURRENT_SCHEMA,
    val engine: String,
    val tags: List<PhotoVisionTag>,
    val generatedAtEpochMs: Long,
) {
    init {
        require(schema == CURRENT_SCHEMA) { "Unsupported PhotoVisionMetadata schema: $schema" }
        require(engine.isNotBlank()) { "PhotoVisionMetadata engine must not be blank" }
        require(generatedAtEpochMs >= 0L) {
            "PhotoVisionMetadata generatedAtEpochMs must be >= 0: $generatedAtEpochMs"
        }
    }

    fun encodeJson(): String = PhotoVisionJson.encodeMetadata(this)

    companion object {
        const val CURRENT_SCHEMA = 1
        const val ENGINE_OCR_ONLY = "os-ocr-v1"
        const val ENGINE_FULL_VISION = "dfine-siglip2-v1"

        fun parseJson(json: String): PhotoVisionMetadata = PhotoVisionJson.parseMetadata(json)

        fun parseJsonOrNull(json: String): PhotoVisionMetadata? = runCatching {
            parseJson(json)
        }
            .getOrNull()
    }
}

/**
 * Pure-JVM strict JSON codec for [PhotoVisionMetadata] with zero `org.json` / Android dependencies.
 */
internal object PhotoVisionJson {
    private const val MAX_JSON_BYTES = 512 * 1024
    private const val MAX_DEPTH = 16

    fun encodeMetadata(meta: PhotoVisionMetadata): String {
        val sb = StringBuilder(256 + meta.tags.size * 128)
        sb.append('{')
        appendField(sb, "schema", meta.schema)
        sb.append(',')
        appendStringField(sb, "engine", meta.engine)
        sb.append(',')
        appendField(sb, "generated_at_epoch_ms", meta.generatedAtEpochMs)
        sb.append(",\"tags\":[")
        meta.tags.forEachIndexed { index, tag ->
            if (index > 0) sb.append(',')
            encodeTag(sb, tag)
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun encodeTag(sb: StringBuilder, tag: PhotoVisionTag) {
        sb.append('{')
        appendStringField(sb, "id", tag.id)
        sb.append(',')
        appendStringField(sb, "kind", tag.kind.name.lowercase())
        sb.append(',')
        appendStringField(sb, "label", tag.label)
        sb.append(',')
        appendField(sb, "score", tag.score)
        sb.append(",\"bbox\":[")
        sb.append(tag.bbox.x1)
            .append(',')
            .append(tag.bbox.y1)
            .append(',')
            .append(tag.bbox.x2)
            .append(',')
            .append(tag.bbox.y2)
        sb.append("],\"anchor\":[")
        sb.append(tag.anchor.x).append(',').append(tag.anchor.y)
        sb.append(']')
        if (tag.pack != null) {
            sb.append(',')
            appendStringField(sb, "pack", tag.pack)
        }
        if (tag.script != null) {
            sb.append(',')
            appendStringField(sb, "script", tag.script)
        }
        sb.append('}')
    }

    private fun appendField(sb: StringBuilder, key: String, value: Int) {
        appendQuoted(sb, key)
        sb.append(':').append(value)
    }

    private fun appendField(sb: StringBuilder, key: String, value: Long) {
        appendQuoted(sb, key)
        sb.append(':').append(value)
    }

    private fun appendStringField(sb: StringBuilder, key: String, value: String) {
        appendQuoted(sb, key)
        sb.append(':')
        appendQuoted(sb, value)
    }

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
                        sb.append("\\u")
                        sb.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
            }
        }
        sb.append('"')
    }

    fun parseMetadata(json: String): PhotoVisionMetadata {
        require(json.length <= MAX_JSON_BYTES) { "PhotoVisionMetadata JSON too large" }
        val parser = StrictParser(json)
        val root = parser.parseRootObject()
        val schema = root.requireInt("schema")
        val engine = root.requireString("engine")
        val generatedAt = root.requireLong("generated_at_epoch_ms")
        val rawTags = root.requireList("tags")
        val tags = rawTags.map { item -> parseTag(asObject(item, "tag")) }
        return PhotoVisionMetadata(
            schema = schema,
            engine = engine,
            tags = tags,
            generatedAtEpochMs = generatedAt,
        )
    }

    private fun parseTag(obj: Map<String, Any?>): PhotoVisionTag {
        val id = obj.requireString("id")
        val kindRaw = obj.requireString("kind")
        val kind =
            when (kindRaw) {
                "object",
                "OBJECT" -> PhotoVisionKind.OBJECT
                "text",
                "TEXT" -> PhotoVisionKind.TEXT
                else -> throw IllegalArgumentException("Unknown PhotoVisionKind: $kindRaw")
            }
        val label = obj.requireString("label")
        val score = obj.requireInt("score")
        val bboxList = obj.requireList("bbox")
        require(bboxList.size == 4) { "bbox must have exactly 4 elements" }
        val bbox =
            PhotoVisionBox(
                x1 = asInt(bboxList[0], "bbox[0]"),
                y1 = asInt(bboxList[1], "bbox[1]"),
                x2 = asInt(bboxList[2], "bbox[2]"),
                y2 = asInt(bboxList[3], "bbox[3]"),
            )
        val anchorList = obj.requireList("anchor")
        require(anchorList.size == 2) { "anchor must have exactly 2 elements" }
        val anchor =
            PhotoVisionAnchor(
                x = asInt(anchorList[0], "anchor[0]"),
                y = asInt(anchorList[1], "anchor[1]"),
            )
        val pack = obj.optionalString("pack")
        val script = obj.optionalString("script")
        return PhotoVisionTag(
            id = id,
            kind = kind,
            label = label,
            score = score,
            bbox = bbox,
            anchor = anchor,
            pack = pack,
            script = script,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun asObject(value: Any?, field: String): Map<String, Any?> =
        (value as? Map<String, Any?>)
            ?: throw IllegalArgumentException("Expected object for $field")

    private fun asInt(value: Any?, field: String): Int {
        val longVal = (value as? Long) ?: throw IllegalArgumentException("Expected int for $field")
        require(longVal in Int.MIN_VALUE..Int.MAX_VALUE) { "Int out of range for $field" }
        return longVal.toInt()
    }

    private fun Map<String, Any?>.requireString(key: String): String =
        (this[key] as? String) ?: throw IllegalArgumentException("Missing string '$key'")

    private fun Map<String, Any?>.optionalString(key: String): String? {
        val raw = this[key] ?: return null
        return (raw as? String)
            ?: throw IllegalArgumentException("Expected string or null for '$key'")
    }

    private fun Map<String, Any?>.requireInt(key: String): Int = asInt(this[key], key)

    private fun Map<String, Any?>.requireLong(key: String): Long =
        (this[key] as? Long) ?: throw IllegalArgumentException("Missing integer '$key'")

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.requireList(key: String): List<Any?> =
        (this[key] as? List<Any?>) ?: throw IllegalArgumentException("Missing array '$key'")

    private class StrictParser(private val input: String) {
        private var pos = 0

        fun parseRootObject(): Map<String, Any?> {
            skipWhitespace()
            val obj = parseObject(0)
            skipWhitespace()
            require(pos == input.length) { "Unexpected trailing content at index $pos" }
            return obj
        }

        private fun parseValue(depth: Int): Any? {
            require(depth <= MAX_DEPTH) { "JSON nesting exceeds maximum depth" }
            skipWhitespace()
            require(pos < input.length) { "Unexpected end of JSON input" }
            return when (input[pos]) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-',
                in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '${input[pos]}' at $pos")
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue(depth)
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            expect('[')
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue(depth))
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> {
                        require(pos < input.length) { "Unterminated string escape" }
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                require(pos + 4 <= input.length) { "Truncated unicode escape" }
                                val hex = input.substring(pos, pos + 4)
                                val code =
                                    hex.toIntOrNull(16)
                                        ?: throw IllegalArgumentException("Invalid \\u$hex")
                                pos += 4
                                sb.append(code.toChar())
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                        }
                    }
                    ch.code < 0x20 ->
                        throw IllegalArgumentException("Unescaped control character in string")
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            require(pos < input.length && input[pos] in '0'..'9') { "Invalid number at $start" }
            if (input[pos] == '0') {
                pos++
            } else {
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
            var isFloat = false
            if (peek() == '.') {
                isFloat = true
                pos++
                require(pos < input.length && input[pos] in '0'..'9') {
                    "Invalid fraction at $start"
                }
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
            if (peek() == 'e' || peek() == 'E') {
                isFloat = true
                pos++
                if (peek() == '+' || peek() == '-') pos++
                require(pos < input.length && input[pos] in '0'..'9') {
                    "Invalid exponent at $start"
                }
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
            val token = input.substring(start, pos)
            return if (isFloat) {
                token.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid double '$token'")
            } else {
                token.toLongOrNull() ?: throw IllegalArgumentException("Invalid long '$token'")
            }
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            require(input.startsWith(expected, pos)) { "Invalid literal at $pos" }
            pos += expected.length
            return result
        }

        private fun expect(ch: Char) {
            require(pos < input.length && input[pos] == ch) { "Expected '$ch' at $pos" }
            pos++
        }

        private fun peek(): Char? = if (pos < input.length) input[pos] else null

        private fun skipWhitespace() {
            while (pos < input.length && input[pos] in " \t\r\n") pos++
        }
    }
}
