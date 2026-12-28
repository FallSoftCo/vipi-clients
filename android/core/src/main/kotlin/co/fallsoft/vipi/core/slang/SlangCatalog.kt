package co.fallsoft.vipi.core.slang

import java.util.Locale

/** Metadata entry for one immutable content-hashed `VSL1` pack in `slang-catalog-v1.json`. */
data class SlangPackSpec(
    val lang: String,
    val languageName: String,
    val remotePath: String,
    val rawBytes: Long,
    val rawSha256: String,
    val gzipBytes: Long,
    val gzipSha256: String,
    val sec1Count: Int,
    val sec2Count: Int,
    val sec3Count: Int,
    val payloadCrc32: String,
) {
    val localFileName: String
        get() = remotePath.substringAfterLast('/').removeSuffix(".gz")
}

/** Parsed and validated `vipi-slang-cdn-catalog-1` manifest. */
data class SlangCatalog(
    val schema: String,
    val generatedAt: String,
    val totalGzipBytes: Long,
    val totalRawBytes: Long,
    val packs: Map<String, SlangPackSpec>,
) {
    fun specFor(language: String): SlangPackSpec? =
        packs[SlangTranslationAugmenter.canonicalSlangLanguage(language)]

    companion object {
        const val CATALOG_SCHEMA = "vipi-slang-cdn-catalog-1"
        const val CATALOG_ASSET_PATH = "slang/slang-catalog-v1.json"
        const val CDN_BASE_URL = "https://voices.mambovipi.app"

        private val LANG_CODE_REGEX = Regex("^[a-z]{2,8}$")
        private val REMOTE_PATH_REGEX =
            Regex("^slang-v1/[a-z0-9][a-z0-9_-]{0,31}/[a-z0-9][a-z0-9._-]{0,120}\\.vsl1\\.gz$")
        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
        private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "::1")

        fun empty(): SlangCatalog =
            SlangCatalog(
                schema = CATALOG_SCHEMA,
                generatedAt = "",
                totalGzipBytes = 0L,
                totalRawBytes = 0L,
                packs = emptyMap(),
            )

        fun parse(json: String): SlangCatalog {
            val root =
                SlangJsonParser(json).parseRootObject()
                    ?: throw IllegalArgumentException("Slang catalog root must be a JSON object")
            val schema = root.requireNonBlankString("schema")
            require(schema == CATALOG_SCHEMA) { "Unsupported slang catalog schema: $schema" }
            val generatedAt = (root["generated_at"] as? String).orEmpty()
            val packCount = root["pack_count"] as? Long
            val totalGzipBytes = (root["total_gzip_bytes"] as? Long) ?: 0L
            val totalRawBytes = (root["total_raw_bytes"] as? Long) ?: 0L
            val rawPacks =
                root["packs"] as? List<*>
                    ?: throw IllegalArgumentException("Slang catalog missing 'packs' array")
            val packs = LinkedHashMap<String, SlangPackSpec>(rawPacks.size)
            for (item in rawPacks) {
                @Suppress("UNCHECKED_CAST")
                val obj =
                    item as? Map<String, Any?>
                        ?: throw IllegalArgumentException("Slang pack entry must be an object")
                val spec = parsePack(obj)
                require(spec.lang !in packs) { "Duplicate slang pack for '${spec.lang}'" }
                packs[spec.lang] = spec
            }
            if (packCount != null) {
                require(packCount.toInt() == packs.size) {
                    "Slang catalog pack_count ($packCount) != packs.size (${packs.size})"
                }
            }
            return SlangCatalog(
                schema = schema,
                generatedAt = generatedAt,
                totalGzipBytes = totalGzipBytes,
                totalRawBytes = totalRawBytes,
                packs = packs,
            )
        }

        private fun parsePack(obj: Map<String, Any?>): SlangPackSpec {
            val lang =
                ((obj["lang"] as? String) ?: (obj["language"] as? String))
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
                    ?: throw IllegalArgumentException("Missing slang pack 'lang'")
            require(LANG_CODE_REGEX.matches(lang)) { "Invalid slang pack language '$lang'" }
            val remotePath =
                ((obj["remote_path"] as? String) ?: (obj["path"] as? String))
                    ?.trim()
                    ?.trimStart('/')
                    ?: throw IllegalArgumentException(
                        "Missing slang pack 'remote_path' for '$lang'"
                    )
            require(REMOTE_PATH_REGEX.matches(remotePath) && !remotePath.contains("..")) {
                "Invalid slang pack remote_path '$remotePath'"
            }
            val rawBytes = obj.requireLong("raw_bytes")
            val gzipBytes = obj.requireLong("gzip_bytes")
            require(rawBytes > 0L && gzipBytes > 0L) {
                "Slang pack '$lang' byte counts must be positive"
            }
            val rawSha = obj.requireNonBlankString("raw_sha256").lowercase(Locale.ROOT)
            val gzipSha = obj.requireNonBlankString("gzip_sha256").lowercase(Locale.ROOT)
            require(SHA256_REGEX.matches(rawSha)) { "Invalid raw_sha256 for '$lang'" }
            require(SHA256_REGEX.matches(gzipSha)) { "Invalid gzip_sha256 for '$lang'" }
            return SlangPackSpec(
                lang = lang,
                languageName = (obj["language_name"] as? String).orEmpty().ifBlank { lang },
                remotePath = remotePath,
                rawBytes = rawBytes,
                rawSha256 = rawSha,
                gzipBytes = gzipBytes,
                gzipSha256 = gzipSha,
                sec1Count = ((obj["sec1_count"] as? Long) ?: 0L).toInt(),
                sec2Count = ((obj["sec2_count"] as? Long) ?: 0L).toInt(),
                sec3Count = ((obj["sec3_count"] as? Long) ?: 0L).toInt(),
                payloadCrc32 = (obj["payload_crc32"] as? String).orEmpty(),
            )
        }

        fun resolveDownloadUrl(
            baseUrl: String = CDN_BASE_URL,
            spec: SlangPackSpec,
            allowLoopbackHttp: Boolean = false,
        ): String {
            require(REMOTE_PATH_REGEX.matches(spec.remotePath) && !spec.remotePath.contains("..")) {
                "Unsafe slang pack remote_path '${spec.remotePath}'"
            }
            val trimmed = baseUrl.trim()
            val schemeEnd = trimmed.indexOf("://")
            require(schemeEnd > 0) { "Invalid slang CDN base URL" }
            val scheme = trimmed.substring(0, schemeEnd).lowercase(Locale.ROOT)
            val rest = trimmed.substring(schemeEnd + 3)
            require(!rest.contains('?') && !rest.contains('#')) {
                "Slang CDN base URL must not contain query or fragment"
            }
            val authority = rest.substringBefore('/')
            require(authority.isNotEmpty() && !authority.contains('@')) {
                "Slang CDN base URL must not contain credentials"
            }
            val host =
                if (authority.startsWith("[")) authority.substringAfter('[').substringBefore(']')
                else authority.substringBefore(':')
            val isLoopback = host.lowercase(Locale.ROOT) in LOOPBACK_HOSTS
            require(scheme == "https" || (allowLoopbackHttp && scheme == "http" && isLoopback)) {
                "Refusing non-HTTPS slang CDN URL"
            }
            val normalizedBase = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
            return "$normalizedBase${spec.remotePath}"
        }

        private fun Map<String, Any?>.requireNonBlankString(key: String): String =
            (this[key] as? String)?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("Missing or invalid string field '$key'")

        private fun Map<String, Any?>.requireLong(key: String): Long =
            this[key] as? Long
                ?: throw IllegalArgumentException("Missing or invalid integer field '$key'")
    }
}

/** Minimal strict pure-JVM JSON parser shared by `:core/slang` catalog and vector tests. */
class SlangJsonParser(private val src: String) {
    private var idx = 0

    @Suppress("UNCHECKED_CAST")
    fun parseRootObject(): Map<String, Any?>? {
        skipWs()
        val value = parseValue() ?: return null
        skipWs()
        require(idx == src.length) { "Unexpected trailing JSON content at index $idx" }
        return value as? Map<String, Any?>
    }

    private fun parseValue(): Any? {
        skipWs()
        require(idx < src.length) { "Unexpected end of JSON" }
        return when (src[idx]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> expectLiteral("true", true)
            'f' -> expectLiteral("false", false)
            'n' -> expectLiteral("null", null)
            '-',
            in '0'..'9' -> parseNumber()
            else -> throw IllegalArgumentException("Unexpected char '${src[idx]}' at $idx")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        idx++
        val map = LinkedHashMap<String, Any?>()
        skipWs()
        if (idx < src.length && src[idx] == '}') {
            idx++
            return map
        }
        while (true) {
            skipWs()
            require(idx < src.length && src[idx] == '"') { "Expected string key at $idx" }
            val key = parseString()
            skipWs()
            require(idx < src.length && src[idx] == ':') { "Expected ':' at $idx" }
            idx++
            map[key] = parseValue()
            skipWs()
            when {
                idx < src.length && src[idx] == ',' -> idx++
                idx < src.length && src[idx] == '}' -> {
                    idx++
                    return map
                }
                else -> throw IllegalArgumentException("Expected ',' or '}' at $idx")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        idx++
        val list = ArrayList<Any?>()
        skipWs()
        if (idx < src.length && src[idx] == ']') {
            idx++
            return list
        }
        while (true) {
            list.add(parseValue())
            skipWs()
            when {
                idx < src.length && src[idx] == ',' -> idx++
                idx < src.length && src[idx] == ']' -> {
                    idx++
                    return list
                }
                else -> throw IllegalArgumentException("Expected ',' or ']' at $idx")
            }
        }
    }

    private fun parseString(): String {
        idx++
        val sb = StringBuilder()
        while (idx < src.length) {
            val ch = src[idx++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> sb.append(parseEscape())
                else -> sb.append(ch)
            }
        }
        throw IllegalArgumentException("Unterminated JSON string")
    }

    private fun parseEscape(): Char {
        require(idx < src.length) { "Truncated escape sequence" }
        return when (val esc = src[idx++]) {
            '"',
            '\\',
            '/' -> esc
            'b' -> '\b'
            'f' -> '\u000C'
            'n' -> '\n'
            'r' -> '\r'
            't' -> '\t'
            'u' -> {
                require(idx + 4 <= src.length) { "Truncated \\u escape" }
                val hex = src.substring(idx, idx + 4)
                idx += 4
                hex.toInt(16).toChar()
            }
            else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
        }
    }

    private fun parseNumber(): Number {
        val start = idx
        if (src[idx] == '-') idx++
        while (idx < src.length && src[idx] in '0'..'9') idx++
        var isFloat = false
        if (idx < src.length && src[idx] == '.') {
            isFloat = true
            idx++
            while (idx < src.length && src[idx] in '0'..'9') idx++
        }
        if (idx < src.length && (src[idx] == 'e' || src[idx] == 'E')) {
            isFloat = true
            idx++
            if (idx < src.length && (src[idx] == '+' || src[idx] == '-')) idx++
            while (idx < src.length && src[idx] in '0'..'9') idx++
        }
        val token = src.substring(start, idx)
        return if (isFloat) token.toDouble() else token.toLong()
    }

    private fun expectLiteral(literal: String, value: Any?): Any? {
        require(src.startsWith(literal, idx)) { "Expected '$literal' at $idx" }
        idx += literal.length
        return value
    }

    private fun skipWs() {
        while (idx < src.length) {
            when (src[idx]) {
                ' ',
                '\t',
                '\r',
                '\n' -> idx++
                else -> return
            }
        }
    }
}
