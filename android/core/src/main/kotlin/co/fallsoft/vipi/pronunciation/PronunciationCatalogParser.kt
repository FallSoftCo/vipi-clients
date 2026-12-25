package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** Structured validation error codes for `v1/catalog-v1.json`, identical across Kotlin & Swift. */
enum class PronunciationCatalogErrorCode(val wire: String) {
    PAYLOAD_TOO_LARGE("payload_too_large"),
    INVALID_JSON("invalid_json"),
    UNSUPPORTED_SCHEMA_VERSION("unsupported_schema_version"),
    INVALID_CDN_BASE_URL("invalid_cdn_base_url"),
    INVALID_LANGUAGE("invalid_language"),
    DUPLICATE_LANGUAGE("duplicate_language"),
    INVALID_PACK_REVISION("invalid_pack_revision"),
    UNSAFE_PATH("unsafe_path"),
    INVALID_SHA256("invalid_sha256"),
    INVALID_SIZE("invalid_size"),
    INVALID_BUCKET_COUNT("invalid_bucket_count"),
}

class PronunciationCatalogParseException(
    val code: PronunciationCatalogErrorCode,
    message: String,
) : IllegalArgumentException(message)

/** Validated Stage 1 Core Pack specification inside `v1/catalog-v1.json`. */
data class VpackCatalogCorePack(
    val path: String,
    val bytes: Long,
    val sha256: String,
    val terms: Int = 0,
    val clips: Int = 0,
    val speakers: Int = 0,
    val headerCrc32c: String? = null,
)

/** Validated Stage 2 `k ≈ 100` privacy-bucket specification inside `v1/catalog-v1.json`. */
data class VpackCatalogBuckets(
    val numBuckets: Int,
    val urlTemplate: String,
    val emittedBuckets: Int? = null,
    val terms: Int? = null,
    val clips: Int? = null,
    val totalBytes: Long? = null,
) {
    /** Substitutes a validated lowercase hex bucket ID (`^[0-9a-f]{2,4}$`) into [urlTemplate]. */
    fun resolveBucketPath(bucketHex: String): String {
        val normalized = bucketHex.trim().lowercase(Locale.ROOT)
        if (!PronunciationCatalogParser.isValidBucketHex(normalized)) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.UNSAFE_PATH,
                "Invalid bucket hex id: '$bucketHex'",
            )
        }
        return PronunciationCatalogParser.sanitizeRelativePath(
            urlTemplate.replace("{bucket_hex}", normalized)
        )
    }
}

/** Validated optional Stage 2 `VBF1` Bloom filter specification inside `v1/catalog-v1.json`. */
data class VpackCatalogBloom(val path: String, val bytes: Long, val sha256: String)

/** Validated per-language manifest entry inside `v1/catalog-v1.json`. */
data class VpackCatalogEntry(
    val language: String,
    val packRevision: Long,
    val corePack: VpackCatalogCorePack,
    val buckets: VpackCatalogBuckets,
    val bloom: VpackCatalogBloom? = null,
    val notices: String? = null,
)

/** Validated multi-language `v1/catalog-v1.json` manifest shared across Android & iOS. */
data class VpackCatalogManifest(
    val schemaVersion: Int,
    val cdnBaseUrl: String,
    val generatedAt: String? = null,
    val languages: Map<String, VpackCatalogEntry>,
    val orderedLanguages: List<VpackCatalogEntry>,
    val packKind: String? = null,
    val vpackVersion: Int = VpackReader.FORMAT_VERSION,
    val sourceId: String? = null,
    val licenseId: Int? = null,
) {
    /** `true` only for disjoint Studio Voice catalogs (`studio_tts`, `.vpack` v2, license 7). */
    val isStudioCatalog: Boolean
        get() =
            packKind == PronunciationCatalogParser.STUDIO_PACK_KIND &&
                vpackVersion == VpackReader.STUDIO_FORMAT_VERSION &&
                licenseId == VpackLicense.STUDIO_VOICE.id

    /**
     * `true` only for disjoint Studio Phrases catalogs (`studio-phrases-v1/`, `studio_tts`,
     * `.vpack` v2, license 7).
     */
    val isStudioPhrasesCatalog: Boolean
        get() =
            isStudioCatalog &&
                orderedLanguages.isNotEmpty() &&
                orderedLanguages.all { entry ->
                    entry.corePack.path.startsWith(
                        PronunciationCatalogParser.STUDIO_PHRASES_PATH_PREFIX
                    ) &&
                        entry.buckets.urlTemplate.startsWith(
                            PronunciationCatalogParser.STUDIO_PHRASES_PATH_PREFIX
                        ) &&
                        (entry.bloom == null ||
                            entry.bloom.path.startsWith(
                                PronunciationCatalogParser.STUDIO_PHRASES_PATH_PREFIX
                            ))
                }

    /**
     * Looks up a language entry using canonical primary language subtag (e.g. `"es-MX"` -> `"es"`).
     */
    fun entry(forLanguage: String): VpackCatalogEntry? {
        val code = PronunciationTextNormalizer.canonicalizeLanguage(forLanguage)
        return if (PronunciationCatalogParser.isSafeLanguageCode(code)) languages[code] else null
    }
}

/**
 * Pure-JVM fail-closed parser & validator for `v1/catalog-v1.json`.
 *
 * Security & parity invariants:
 * - Enforces `schema_version == 1` and hard `512 KiB` catalog byte budget.
 * - Rejects JSON boolean/float type confusion on all integer fields.
 * - Requires `num_buckets` strictly power-of-2 in `1..65536` (eliminates iOS `SIGTRAP` risk).
 * - Requires `core_pack.sha256` (and optional `bloom.sha256`) 64-char hex and strict size bounds.
 * - Rejects relative paths containing `..`, leading/trailing `/`, schemes, colons, backslashes,
 *   queries, fragments, or control characters.
 * - Treats `bloom` as optional (`null` or omitted) and defaults omitted/null `buckets.url_template`
 *   to `"v1/{lang}/b/{bucket_hex}.vpack"` so sparse languages never break the catalog.
 * - Ignores unknown extra JSON fields for forward compatibility with future catalog revisions.
 */
object PronunciationCatalogParser {
    const val SCHEMA_VERSION = 1
    const val DEFAULT_CATALOG_PATH = "v1/catalog-v1.json"
    const val STUDIO_CATALOG_PATH = "studio-v1/catalog-v1.json"
    const val STUDIO_PHRASES_CATALOG_PATH = "studio-phrases-v1/catalog-v1.json"
    const val STUDIO_PHRASES_PATH_PREFIX = "studio-phrases-v1/"
    const val STUDIO_PACK_KIND = "studio_tts"
    const val DEFAULT_CDN_BASE_URL = "https://voices.mambovipi.app"
    const val STUDIO_PHRASES_CATALOG_URL = "$DEFAULT_CDN_BASE_URL/$STUDIO_PHRASES_CATALOG_PATH"
    const val MAX_CATALOG_BYTES = 512 * 1024
    const val MIN_CORE_PACK_BYTES = 64L
    const val MAX_CORE_PACK_BYTES = 25_000_000L
    const val MIN_BLOOM_BYTES = 16L
    const val MAX_BLOOM_BYTES = 4L * 1024L * 1024L
    const val MAX_PACK_REVISION = 0xFFFFFFFFL
    const val MAX_COUNT_METADATA = 10_000_000

    private val LANG_CODE_REGEX = Regex("^[a-z]{2,8}$")
    private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    private val BUCKET_HEX_REGEX = Regex("^[0-9a-f]{2,4}$")
    private val CONTENT_HASH_SUFFIX_REGEX = Regex("^[0-9a-f]{8,64}$")

    fun isSafeLanguageCode(code: String): Boolean = LANG_CODE_REGEX.matches(code)

    fun isValidSha256Hex(value: String): Boolean = SHA256_HEX_REGEX.matches(value)

    fun isValidBucketHex(value: String): Boolean = BUCKET_HEX_REGEX.matches(value)

    /**
     * Accepts BOTH legacy unversioned (`v1/{lang}/{lang}-core-v1.vpack`) and content-hashed
     * (`v1/{lang}/{lang}-core-v1-{sha8}.vpack`) Stage 1 Core Pack CDN paths (F-P1-2).
     */
    fun isValidCorePackPath(path: String, language: String): Boolean {
        val clean = runCatching { sanitizeRelativePath(path) }.getOrNull() ?: return false
        val fileName = clean.substringAfterLast('/')
        val lowerName = fileName.lowercase(Locale.ROOT)
        val legacyName = "$language-core-v1.vpack"
        if (lowerName == legacyName) return true
        val hashedPrefix = "$language-core-v1-"
        if (lowerName.startsWith(hashedPrefix) && lowerName.endsWith(".vpack")) {
            val hashPart =
                fileName.substring(hashedPrefix.length, fileName.length - ".vpack".length)
            return CONTENT_HASH_SUFFIX_REGEX.matches(hashPart)
        }
        return false
    }

    /**
     * Accepts BOTH legacy unversioned (`v1/{lang}/bloom-v1.bin`) and content-hashed
     * (`v1/{lang}/bloom-v1-{sha8}.bin`) Stage 2 Bloom filter CDN paths (F-P1-2).
     */
    fun isValidBloomPath(path: String): Boolean {
        val clean = runCatching { sanitizeRelativePath(path) }.getOrNull() ?: return false
        val fileName = clean.substringAfterLast('/')
        val lowerName = fileName.lowercase(Locale.ROOT)
        if (lowerName == "bloom-v1.bin") return true
        if (lowerName.startsWith("bloom-v1-") && lowerName.endsWith(".bin")) {
            val hashPart = fileName.substring("bloom-v1-".length, fileName.length - ".bin".length)
            return CONTENT_HASH_SUFFIX_REGEX.matches(hashPart)
        }
        return false
    }

    fun isValidBucketCount(count: Int): Boolean = VpackBucketKey.isValidBucketCount(count)

    fun defaultBucketUrlTemplate(language: String): String = "v1/$language/b/{bucket_hex}.vpack"

    fun parse(jsonBytes: ByteArray, allowLoopbackHttp: Boolean = false): VpackCatalogManifest {
        if (jsonBytes.size > MAX_CATALOG_BYTES) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.PAYLOAD_TOO_LARGE,
                "Catalog exceeds $MAX_CATALOG_BYTES bytes (${jsonBytes.size} B)",
            )
        }
        val text = decodeStrictUtf8(jsonBytes)
        return parseValidatedText(text, allowLoopbackHttp)
    }

    fun parse(jsonText: String, allowLoopbackHttp: Boolean = false): VpackCatalogManifest {
        val bytes = jsonText.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_CATALOG_BYTES) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.PAYLOAD_TOO_LARGE,
                "Catalog exceeds $MAX_CATALOG_BYTES bytes (${bytes.size} B)",
            )
        }
        return parseValidatedText(jsonText, allowLoopbackHttp)
    }

    fun sanitizeRelativePath(path: String, allowTemplateBraces: Boolean = false): String {
        val trimmed = path.trim()
        if (
            trimmed.isEmpty() ||
                trimmed.startsWith("/") ||
                trimmed.endsWith("/") ||
                trimmed.contains("..") ||
                trimmed.contains("\\") ||
                trimmed.contains("?") ||
                trimmed.contains("#") ||
                trimmed.contains("://") ||
                trimmed.contains("//") ||
                trimmed.contains(":")
        ) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.UNSAFE_PATH,
                "Unsafe CDN relative path: '$path'",
            )
        }
        for (ch in trimmed) {
            val allowed =
                ch in 'a'..'z' ||
                    ch in 'A'..'Z' ||
                    ch in '0'..'9' ||
                    ch == '.' ||
                    ch == '_' ||
                    ch == '-' ||
                    ch == '/' ||
                    (allowTemplateBraces && (ch == '{' || ch == '}'))
            if (!allowed) {
                throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.UNSAFE_PATH,
                    "Disallowed character in CDN relative path: '$path'",
                )
            }
        }
        val segments = trimmed.split('/')
        for (segment in segments) {
            if (segment.isEmpty() || segment == "." || segment == "..") {
                throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.UNSAFE_PATH,
                    "Unsafe path segment in CDN relative path: '$path'",
                )
            }
        }
        return trimmed
    }

    private fun parseValidatedText(
        jsonText: String,
        allowLoopbackHttp: Boolean,
    ): VpackCatalogManifest {
        val root =
            CollabJsonValue.parse(jsonText) as? CollabJsonValue.Obj
                ?: throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.INVALID_JSON,
                    "Catalog root must be a JSON object",
                )

        val schemaVersionLong = requireExactLong(root, "schema_version")
        if (schemaVersionLong != SCHEMA_VERSION.toLong()) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.UNSUPPORTED_SCHEMA_VERSION,
                "Unsupported catalog schema_version=$schemaVersionLong",
            )
        }

        val cdnBaseUrl = parseCdnBaseUrl(root.entries["cdn_base_url"], allowLoopbackHttp)
        val generatedAt = parseOptionalString(root.entries["generated_at"], "generated_at")
        val packKind = parseOptionalString(root.entries["pack_kind"], "pack_kind")
        val sourceId = parseOptionalString(root.entries["source_id"], "source_id")
        val vpackVersion =
            parseOptionalBoundedLong(root, "vpack_version", 1L, 16L)?.toInt()
                ?: VpackReader.FORMAT_VERSION
        val licenseId = parseOptionalBoundedLong(root, "license_id", 0L, 255L)?.toInt()

        val languagesArr =
            root.entries["languages"] as? CollabJsonValue.Arr
                ?: throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.INVALID_JSON,
                    "Catalog missing 'languages' JSON array",
                )

        val byLang = LinkedHashMap<String, VpackCatalogEntry>(languagesArr.items.size)
        val ordered = ArrayList<VpackCatalogEntry>(languagesArr.items.size)

        for (item in languagesArr.items) {
            val entryObj =
                item as? CollabJsonValue.Obj
                    ?: throw PronunciationCatalogParseException(
                        PronunciationCatalogErrorCode.INVALID_JSON,
                        "Catalog language entry must be a JSON object",
                    )
            val entry = parseLanguageEntry(entryObj)
            if (byLang.put(entry.language, entry) != null) {
                throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.DUPLICATE_LANGUAGE,
                    "Duplicate catalog language entry '${entry.language}'",
                )
            }
            ordered.add(entry)
        }

        return VpackCatalogManifest(
            schemaVersion = SCHEMA_VERSION,
            cdnBaseUrl = cdnBaseUrl,
            generatedAt = generatedAt,
            languages = byLang,
            orderedLanguages = ordered,
            packKind = packKind,
            vpackVersion = vpackVersion,
            sourceId = sourceId,
            licenseId = licenseId,
        )
    }

    private fun parseLanguageEntry(obj: CollabJsonValue.Obj): VpackCatalogEntry {
        val rawLang = requireString(obj, "lang")
        val lang = rawLang.trim().lowercase(Locale.ROOT)
        if (!isSafeLanguageCode(lang)) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_LANGUAGE,
                "Unsafe or invalid catalog language code: '$rawLang'",
            )
        }

        val packRev =
            when (val rawRev = obj.entries["pack_rev"]) {
                null,
                CollabJsonValue.Null -> 1L
                is CollabJsonValue.IntNum -> {
                    if (rawRev.value !in 1L..MAX_PACK_REVISION) {
                        throw PronunciationCatalogParseException(
                            PronunciationCatalogErrorCode.INVALID_PACK_REVISION,
                            "pack_rev out of range for $lang: ${rawRev.value}",
                        )
                    }
                    rawRev.value
                }
                else ->
                    throw PronunciationCatalogParseException(
                        PronunciationCatalogErrorCode.INVALID_JSON,
                        "pack_rev must be an integer for $lang",
                    )
            }

        val coreObj =
            obj.entries["core_pack"] as? CollabJsonValue.Obj
                ?: throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.INVALID_JSON,
                    "Missing core_pack object for $lang",
                )
        val corePath = sanitizeRelativePath(requireString(coreObj, "path"))
        if (!isValidCorePackPath(corePath, lang)) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.UNSAFE_PATH,
                "core_pack.path must match legacy or content-hashed core pack filename for $lang: '$corePath'",
            )
        }
        val coreBytes = requireExactLong(coreObj, "bytes")
        if (coreBytes !in MIN_CORE_PACK_BYTES..MAX_CORE_PACK_BYTES) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_SIZE,
                "core_pack.bytes out of bounds for $lang: $coreBytes",
            )
        }
        val coreSha = requireString(coreObj, "sha256").trim().lowercase(Locale.ROOT)
        if (!isValidSha256Hex(coreSha)) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_SHA256,
                "Invalid core_pack.sha256 for $lang",
            )
        }
        val coreSpec =
            VpackCatalogCorePack(
                path = corePath,
                bytes = coreBytes,
                sha256 = coreSha,
                terms = parseOptionalCountInt(coreObj.entries["terms"], "core_pack.terms") ?: 0,
                clips = parseOptionalCountInt(coreObj.entries["clips"], "core_pack.clips") ?: 0,
                speakers =
                    parseOptionalCountInt(coreObj.entries["speakers"], "core_pack.speakers") ?: 0,
                headerCrc32c =
                    parseOptionalString(
                        coreObj.entries["header_crc32c"],
                        "core_pack.header_crc32c",
                    ),
            )

        val bucketsObj =
            obj.entries["buckets"] as? CollabJsonValue.Obj
                ?: throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.INVALID_JSON,
                    "Missing buckets object for $lang",
                )
        val numBucketsLong = requireExactLong(bucketsObj, "num_buckets")
        if (
            numBucketsLong < 1L ||
                numBucketsLong > VpackBucketKey.MAX_BUCKET_COUNT.toLong() ||
                !isValidBucketCount(numBucketsLong.toInt())
        ) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_BUCKET_COUNT,
                "buckets.num_buckets must be power-of-2 in 1..${VpackBucketKey.MAX_BUCKET_COUNT} for $lang, got $numBucketsLong",
            )
        }
        val rawTemplate =
            parseOptionalString(bucketsObj.entries["url_template"], "buckets.url_template")
        val urlTemplate =
            if (rawTemplate == null) {
                defaultBucketUrlTemplate(lang)
            } else {
                val clean = sanitizeRelativePath(rawTemplate, allowTemplateBraces = true)
                if (!clean.contains("{bucket_hex}")) {
                    throw PronunciationCatalogParseException(
                        PronunciationCatalogErrorCode.UNSAFE_PATH,
                        "buckets.url_template missing {bucket_hex} placeholder for $lang",
                    )
                }
                sanitizeRelativePath(clean.replace("{bucket_hex}", "00"))
                clean
            }
        val bucketsSpec =
            VpackCatalogBuckets(
                numBuckets = numBucketsLong.toInt(),
                urlTemplate = urlTemplate,
                emittedBuckets =
                    parseOptionalCountInt(
                        bucketsObj.entries["emitted_buckets"],
                        "buckets.emitted_buckets",
                    ),
                terms = parseOptionalCountInt(bucketsObj.entries["terms"], "buckets.terms"),
                clips = parseOptionalCountInt(bucketsObj.entries["clips"], "buckets.clips"),
                totalBytes =
                    parseOptionalNonNegLong(
                        bucketsObj.entries["total_bytes"],
                        "buckets.total_bytes",
                    ),
            )

        val bloomSpec =
            when (val rawBloom = obj.entries["bloom"]) {
                null,
                CollabJsonValue.Null -> null
                is CollabJsonValue.Obj -> {
                    val bPath = sanitizeRelativePath(requireString(rawBloom, "path"))
                    if (!isValidBloomPath(bPath)) {
                        throw PronunciationCatalogParseException(
                            PronunciationCatalogErrorCode.UNSAFE_PATH,
                            "bloom.path must match legacy or content-hashed bloom filename for $lang: '$bPath'",
                        )
                    }
                    val bBytes = requireExactLong(rawBloom, "bytes")
                    if (bBytes !in MIN_BLOOM_BYTES..MAX_BLOOM_BYTES) {
                        throw PronunciationCatalogParseException(
                            PronunciationCatalogErrorCode.INVALID_SIZE,
                            "bloom.bytes out of bounds for $lang: $bBytes",
                        )
                    }
                    val bSha = requireString(rawBloom, "sha256").trim().lowercase(Locale.ROOT)
                    if (!isValidSha256Hex(bSha)) {
                        throw PronunciationCatalogParseException(
                            PronunciationCatalogErrorCode.INVALID_SHA256,
                            "Invalid bloom.sha256 for $lang",
                        )
                    }
                    VpackCatalogBloom(path = bPath, bytes = bBytes, sha256 = bSha)
                }
                else ->
                    throw PronunciationCatalogParseException(
                        PronunciationCatalogErrorCode.INVALID_JSON,
                        "bloom must be a JSON object or null for $lang",
                    )
            }

        val notices =
            parseOptionalString(obj.entries["notices"], "notices")?.let { sanitizeRelativePath(it) }

        return VpackCatalogEntry(
            language = lang,
            packRevision = packRev,
            corePack = coreSpec,
            buckets = bucketsSpec,
            bloom = bloomSpec,
            notices = notices,
        )
    }

    private fun parseCdnBaseUrl(value: CollabJsonValue?, allowLoopbackHttp: Boolean): String {
        val raw =
            when (value) {
                null,
                CollabJsonValue.Null -> DEFAULT_CDN_BASE_URL
                is CollabJsonValue.Str -> value.value
                else ->
                    throw PronunciationCatalogParseException(
                        PronunciationCatalogErrorCode.INVALID_CDN_BASE_URL,
                        "cdn_base_url must be a string",
                    )
            }
        val trimmed = raw.trim().trimEnd('/')
        if (
            trimmed.isEmpty() ||
                trimmed.contains('?') ||
                trimmed.contains('#') ||
                trimmed.contains('@') ||
                trimmed.any { it <= ' ' || it.code == 0x7F }
        ) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_CDN_BASE_URL,
                "Invalid cdn_base_url: '$raw'",
            )
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        val afterScheme =
            when {
                lower.startsWith("https://") -> trimmed.substring("https://".length)
                allowLoopbackHttp && lower.startsWith("http://") -> {
                    val rest = trimmed.substring("http://".length)
                    val hostPort = rest.substringBefore('/')
                    val isLoopback =
                        hostPort == "127.0.0.1" ||
                            hostPort.startsWith("127.0.0.1:") ||
                            hostPort.equals("localhost", ignoreCase = true) ||
                            hostPort.lowercase(Locale.ROOT).startsWith("localhost:") ||
                            hostPort == "[::1]" ||
                            hostPort.startsWith("[::1]:")
                    if (!isLoopback) {
                        throw PronunciationCatalogParseException(
                            PronunciationCatalogErrorCode.INVALID_CDN_BASE_URL,
                            "Cleartext HTTP cdn_base_url requires loopback host: '$raw'",
                        )
                    }
                    rest
                }
                else ->
                    throw PronunciationCatalogParseException(
                        PronunciationCatalogErrorCode.INVALID_CDN_BASE_URL,
                        "cdn_base_url must use HTTPS: '$raw'",
                    )
            }
        val host = afterScheme.substringBefore('/')
        if (host.isEmpty() || afterScheme.contains("..")) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_CDN_BASE_URL,
                "Invalid host/path in cdn_base_url: '$raw'",
            )
        }
        return trimmed
    }

    private fun decodeStrictUtf8(bytes: ByteArray): String {
        if (bytes.isEmpty()) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_JSON,
                "Empty catalog JSON payload",
            )
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (ex: CharacterCodingException) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_JSON,
                "Invalid UTF-8 in catalog JSON: ${ex.message}",
            )
        }
    }

    private fun requireString(obj: CollabJsonValue.Obj, key: String): String {
        val value = obj.entries[key]
        if (value !is CollabJsonValue.Str) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_JSON,
                "Missing or non-string field '$key'",
            )
        }
        return value.value
    }

    private fun parseOptionalString(value: CollabJsonValue?, field: String): String? =
        when (value) {
            null,
            CollabJsonValue.Null -> null
            is CollabJsonValue.Str -> value.value
            else ->
                throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.INVALID_JSON,
                    "Field '$field' must be a string or null",
                )
        }

    private fun requireExactLong(obj: CollabJsonValue.Obj, key: String): Long {
        val value = obj.entries[key]
        if (value !is CollabJsonValue.IntNum) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_JSON,
                "Missing or non-integer field '$key'",
            )
        }
        return value.value
    }

    private fun parseOptionalCountInt(value: CollabJsonValue?, field: String): Int? =
        when (value) {
            null,
            CollabJsonValue.Null -> null
            is CollabJsonValue.IntNum -> {
                if (value.value !in 0L..MAX_COUNT_METADATA.toLong()) {
                    throw PronunciationCatalogParseException(
                        PronunciationCatalogErrorCode.INVALID_JSON,
                        "Count field '$field' out of range: ${value.value}",
                    )
                }
                value.value.toInt()
            }
            else ->
                throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.INVALID_JSON,
                    "Field '$field' must be an integer or null",
                )
        }

    private fun parseOptionalBoundedLong(
        obj: CollabJsonValue.Obj,
        key: String,
        min: Long,
        max: Long,
    ): Long? =
        when (val value = obj.entries[key]) {
            null,
            CollabJsonValue.Null -> null
            is CollabJsonValue.IntNum -> {
                if (value.value !in min..max) {
                    throw PronunciationCatalogParseException(
                        PronunciationCatalogErrorCode.INVALID_JSON,
                        "Field '$key' out of range [$min, $max]: ${value.value}",
                    )
                }
                value.value
            }
            else ->
                throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.INVALID_JSON,
                    "Field '$key' must be an integer or null",
                )
        }

    private fun parseOptionalNonNegLong(value: CollabJsonValue?, field: String): Long? =
        when (value) {
            null,
            CollabJsonValue.Null -> null
            is CollabJsonValue.IntNum -> {
                if (value.value < 0L) {
                    throw PronunciationCatalogParseException(
                        PronunciationCatalogErrorCode.INVALID_JSON,
                        "Field '$field' must be >= 0: ${value.value}",
                    )
                }
                value.value
            }
            else ->
                throw PronunciationCatalogParseException(
                    PronunciationCatalogErrorCode.INVALID_JSON,
                    "Field '$field' must be an integer or null",
                )
        }
}
