package co.fallsoft.vipi.core.slang

import java.util.Locale

/** Metadata entry for one immutable content-hashed bidirectional `VSL2` direct-pair pack. */
data class SlangPairPackSpec(
    val pair: String,
    val langA: String,
    val langB: String,
    val langAName: String,
    val langBName: String,
    val tier: Int,
    val remotePath: String,
    val rawBytes: Long,
    val rawSha256: String,
    val gzipBytes: Long,
    val gzipSha256: String,
    val abCount: Int,
    val baCount: Int,
    val culturalAbCount: Int,
    val culturalBaCount: Int,
    val refinedAbCount: Int,
    val refinedBaCount: Int,
    val payloadCrc32: String,
) {
    val localFileName: String
        get() = remotePath.substringAfterLast('/').removeSuffix(".gz")
}

/** Parsed and validated `vipi-slang-pair-cdn-catalog-2` manifest (`pairs-catalog-v2.json`). */
data class SlangPairCatalog(
    val schema: String,
    val version: Int,
    val generatedAt: String,
    val totalGzipBytes: Long,
    val totalRawBytes: Long,
    val pairs: Map<String, SlangPairPackSpec>,
) {
    fun specFor(lang1: String, lang2: String): SlangPairPackSpec? {
        val key = canonicalPairId(lang1, lang2) ?: return null
        return pairs[key]
    }

    companion object {
        const val CATALOG_SCHEMA = "vipi-slang-pair-cdn-catalog-2"
        const val CATALOG_ASSET_PATH = "slang/pairs-catalog-v2.json"
        const val CDN_BASE_URL = SlangCatalog.CDN_BASE_URL
        const val MAX_RAW_PAIR_BYTES = 8L * 1024L * 1024L

        private val LANG_CODE_REGEX = Regex("^[a-z]{2,8}$")
        private val REMOTE_PATH_REGEX =
            Regex(
                "^pairs/[a-z]{2,8}-[a-z]{2,8}/pair-[a-z]{2,8}-[a-z]{2,8}-v2-[0-9a-f]{8}\\.vsl2\\.gz$"
            )
        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
        private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "::1")

        fun canonicalPairLangs(lang1: String, lang2: String): Pair<String, String>? {
            val a = SlangTranslationAugmenter.canonicalSlangLanguage(lang1)
            val b = SlangTranslationAugmenter.canonicalSlangLanguage(lang2)
            if (a.isEmpty() || b.isEmpty() || a == b) return null
            if (!LANG_CODE_REGEX.matches(a) || !LANG_CODE_REGEX.matches(b)) return null
            return if (a < b) a to b else b to a
        }

        fun canonicalPairId(lang1: String, lang2: String): String? {
            val (a, b) = canonicalPairLangs(lang1, lang2) ?: return null
            return "$a-$b"
        }

        fun empty(): SlangPairCatalog =
            SlangPairCatalog(
                schema = CATALOG_SCHEMA,
                version = 2,
                generatedAt = "",
                totalGzipBytes = 0L,
                totalRawBytes = 0L,
                pairs = emptyMap(),
            )

        fun parse(json: String): SlangPairCatalog {
            val root =
                SlangJsonParser(json).parseRootObject()
                    ?: throw IllegalArgumentException(
                        "Slang pair catalog root must be a JSON object"
                    )
            val schema = root.requireNonBlankString("schema")
            require(schema == CATALOG_SCHEMA) { "Unsupported slang pair catalog schema: $schema" }
            val version = ((root["version"] as? Long) ?: 2L).toInt()
            require(version == 2) { "Unsupported slang pair catalog version: $version" }
            val generatedAt = (root["generated_at"] as? String).orEmpty()
            val pairCount = root["pair_count"] as? Long
            val directionCount = root["direction_count"] as? Long
            val totalGzipBytes = (root["total_gzip_bytes"] as? Long) ?: 0L
            val totalRawBytes = (root["total_raw_bytes"] as? Long) ?: 0L
            val rawPairs =
                root["pairs"] as? List<*>
                    ?: throw IllegalArgumentException("Slang pair catalog missing 'pairs' array")
            val pairs = LinkedHashMap<String, SlangPairPackSpec>(rawPairs.size)
            for (item in rawPairs) {
                @Suppress("UNCHECKED_CAST")
                val obj =
                    item as? Map<String, Any?>
                        ?: throw IllegalArgumentException("Slang pair entry must be an object")
                val spec = parsePair(obj)
                require(spec.pair !in pairs) { "Duplicate slang pair entry '${spec.pair}'" }
                pairs[spec.pair] = spec
            }
            if (pairCount != null) {
                require(pairCount.toInt() == pairs.size) {
                    "Slang pair catalog pair_count ($pairCount) != pairs.size (${pairs.size})"
                }
            }
            if (directionCount != null) {
                require(directionCount.toInt() == pairs.size * 2) {
                    "Slang pair catalog direction_count ($directionCount) != pairs.size * 2 (${pairs.size * 2})"
                }
            }
            return SlangPairCatalog(
                schema = schema,
                version = version,
                generatedAt = generatedAt,
                totalGzipBytes = totalGzipBytes,
                totalRawBytes = totalRawBytes,
                pairs = pairs,
            )
        }

        private fun parsePair(obj: Map<String, Any?>): SlangPairPackSpec {
            val langA = obj.requireNonBlankString("lang_a").lowercase(Locale.ROOT)
            val langB = obj.requireNonBlankString("lang_b").lowercase(Locale.ROOT)
            require(LANG_CODE_REGEX.matches(langA) && LANG_CODE_REGEX.matches(langB)) {
                "Invalid pair languages '$langA', '$langB'"
            }
            require(langA < langB) { "Non-canonical pair order '$langA' >= '$langB'" }
            val expectedPair = "$langA-$langB"
            val pair = obj.requireNonBlankString("pair").lowercase(Locale.ROOT)
            require(pair == expectedPair) { "Pair id '$pair' does not match '$expectedPair'" }

            val remotePath =
                ((obj["remote_path"] as? String) ?: (obj["path"] as? String))
                    ?.trim()
                    ?.trimStart('/')
                    ?: throw IllegalArgumentException("Missing remote_path for '$pair'")
            require(REMOTE_PATH_REGEX.matches(remotePath) && !remotePath.contains("..")) {
                "Invalid slang pair remote_path '$remotePath'"
            }
            val rawBytes = obj.requireLong("raw_bytes")
            val gzipBytes = obj.requireLong("gzip_bytes")
            require(rawBytes in 1L..MAX_RAW_PAIR_BYTES && gzipBytes in 1L..rawBytes) {
                "Invalid byte bounds for pair '$pair': raw=$rawBytes, gzip=$gzipBytes"
            }
            val rawSha = obj.requireNonBlankString("raw_sha256").lowercase(Locale.ROOT)
            val gzipSha = obj.requireNonBlankString("gzip_sha256").lowercase(Locale.ROOT)
            require(SHA256_REGEX.matches(rawSha) && SHA256_REGEX.matches(gzipSha)) {
                "Invalid SHA-256 for pair '$pair'"
            }
            return SlangPairPackSpec(
                pair = pair,
                langA = langA,
                langB = langB,
                langAName = (obj["lang_a_name"] as? String).orEmpty().ifBlank { langA },
                langBName = (obj["lang_b_name"] as? String).orEmpty().ifBlank { langB },
                tier = ((obj["tier"] as? Long) ?: 1L).toInt(),
                remotePath = remotePath,
                rawBytes = rawBytes,
                rawSha256 = rawSha,
                gzipBytes = gzipBytes,
                gzipSha256 = gzipSha,
                abCount = ((obj["ab_count"] as? Long) ?: 0L).toInt(),
                baCount = ((obj["ba_count"] as? Long) ?: 0L).toInt(),
                culturalAbCount = ((obj["cultural_ab_count"] as? Long) ?: 0L).toInt(),
                culturalBaCount = ((obj["cultural_ba_count"] as? Long) ?: 0L).toInt(),
                refinedAbCount = ((obj["refined_ab_count"] as? Long) ?: 0L).toInt(),
                refinedBaCount = ((obj["refined_ba_count"] as? Long) ?: 0L).toInt(),
                payloadCrc32 = (obj["payload_crc32"] as? String).orEmpty(),
            )
        }

        fun resolveDownloadUrl(
            baseUrl: String = CDN_BASE_URL,
            spec: SlangPairPackSpec,
            allowLoopbackHttp: Boolean = false,
        ): String {
            require(REMOTE_PATH_REGEX.matches(spec.remotePath) && !spec.remotePath.contains("..")) {
                "Unsafe slang pair remote_path '${spec.remotePath}'"
            }
            val trimmed = baseUrl.trim()
            val schemeEnd = trimmed.indexOf("://")
            require(schemeEnd > 0) { "Invalid slang pair CDN base URL" }
            val scheme = trimmed.substring(0, schemeEnd).lowercase(Locale.ROOT)
            val rest = trimmed.substring(schemeEnd + 3)
            require(!rest.contains('?') && !rest.contains('#')) {
                "Slang pair CDN base URL must not contain query or fragment"
            }
            val authority = rest.substringBefore('/')
            require(authority.isNotEmpty() && !authority.contains('@')) {
                "Slang pair CDN base URL must not contain credentials"
            }
            val host =
                if (authority.startsWith("[")) authority.substringAfter('[').substringBefore(']')
                else authority.substringBefore(':')
            val isLoopback = host.lowercase(Locale.ROOT) in LOOPBACK_HOSTS
            require(scheme == "https" || (allowLoopbackHttp && scheme == "http" && isLoopback)) {
                "Refusing non-HTTPS slang pair CDN URL"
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
