package co.fallsoft.vipi.immersion

import java.util.Locale

/**
 * Pure JVM immutable data models, strict CDN catalog parser, URL validator, and bounded LRU cache
 * for Vipi offline grammar explanations (`0× → 1× → 2×`).
 *
 * Ownership: Shared contract between `:core` unit tests and `:app` SQLite engines/UI across all 65
 * flagship languages (`ar, en, es, fr, pt, it, de, ru, tr, he, fa, hi, ur, ja, ko, zh, nl, pl, uk,
 * sv, el, cs, ro, ca, da, nb, sk, hr, sr, bg, sl, is, sq, fi, hu, et, lt, lv, sw, id, ms, vi, tl,
 * af, az, eu, be, bs, mk, gl, ga, cy, th, bn, ta, te, mr, gu, kn, ml, ka, ug, eo, ht, mt`). Zero
 * Android/third-party imports.
 */
data class GrammarUpstream(
    val name: String,
    val license: String,
    val attribution: String = "",
    val url: String = "",
)

data class GrammarPackSpec(
    val language: String,
    val variety: String?,
    val dbSchema: String,
    val runtimeData: String,
    val path: String,
    val bytes: Long,
    val sha256: String,
    val gzipBytes: Long,
    val gzipSha256: String,
    val license: String,
    val zeroGplLgplNc: Boolean,
    val upstreams: List<GrammarUpstream>,
) {
    val isRtl: Boolean
        get() =
            language == "ar" ||
                language == "he" ||
                language == "fa" ||
                language == "ur" ||
                language == "ug"

    val attributionSummary: String
        get() =
            if (upstreams.isEmpty()) license
            else upstreams.joinToString(" · ") { "${it.name} (${it.license})" }
}

data class GrammarCatalog(
    val schema: String,
    val generatedAt: String,
    val totalGzipBytes: Long,
    val totalRawBytes: Long,
    val packs: Map<String, GrammarPackSpec>,
) {
    fun specFor(language: String): GrammarPackSpec? =
        packs[canonicalGrammarLanguage(language)]
            ?: packs[canonicalLanguageTag(language)]
            ?: packs[language.trim().lowercase(Locale.ROOT)]

    companion object {
        const val CATALOG_SCHEMA = "vipi-grammar-cdn-catalog-1"
        const val CATALOG_ASSET_PATH = "grammar/grammar-catalog-v1.json"
        const val CDN_BASE_URL = "https://voices.mambovipi.app/"
        const val DEFAULT_CACHE_CAPACITY = 1_024
        val FLAGSHIP_LANGUAGES: List<String> =
            listOf(
                "ar",
                "en",
                "es",
                "fr",
                "pt",
                "it",
                "de",
                "ru",
                "tr",
                "he",
                "fa",
                "hi",
                "ur",
                "ja",
                "ko",
                "zh",
                "nl",
                "pl",
                "uk",
                "sv",
                "el",
                "cs",
                "ro",
                "ca",
                "da",
                "nb",
                "sk",
                "hr",
                "sr",
                "bg",
                "sl",
                "is",
                "sq",
                "fi",
                "hu",
                "et",
                "lt",
                "lv",
                "sw",
                "id",
                "ms",
                "vi",
                "tl",
                "af",
                "az",
                "eu",
                "be",
                "bs",
                "mk",
                "gl",
                "ga",
                "cy",
                "th",
                "bn",
                "ta",
                "te",
                "mr",
                "gu",
                "kn",
                "ml",
                "ka",
                "ug",
                "eo",
                "ht",
                "mt",
            )

        fun canonicalGrammarLanguage(tag: String): String =
            when (val base = canonicalLanguageTag(tag)) {
                "no" -> "nb"
                else -> base
            }

        private val LANG_CODE_REGEX = Regex("^[a-z]{2,8}$")
        private val RUNTIME_FILE_REGEX = Regex("^[a-z0-9][a-z0-9._-]{0,120}\\.sqlite$")
        private val REL_PATH_REGEX =
            Regex("^grammar-v1/[a-z0-9][a-z0-9_-]{0,31}/[a-z0-9][a-z0-9._-]{0,120}\\.sqlite\\.gz$")
        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
        private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "::1")

        fun parse(json: String): GrammarCatalog {
            val root =
                GrammarJsonParser(json).parseRootObject()
                    ?: throw IllegalArgumentException("Grammar catalog root must be a JSON object")
            val schema = root.requireString("schema")
            require(schema == CATALOG_SCHEMA) { "Unsupported grammar catalog schema: $schema" }
            val generatedAt = root.optString("generated_at").orEmpty()
            val packCount = root.optLong("pack_count")
            val totalGzipBytes = root.optLong("total_gzip_bytes") ?: 0L
            val totalRawBytes = root.optLong("total_raw_bytes") ?: 0L
            val rawPacks =
                root["packs"] as? List<*>
                    ?: throw IllegalArgumentException("Grammar catalog missing 'packs' array")
            val packs = LinkedHashMap<String, GrammarPackSpec>(rawPacks.size)
            for (item in rawPacks) {
                @Suppress("UNCHECKED_CAST")
                val obj =
                    item as? Map<String, Any?>
                        ?: throw IllegalArgumentException("Grammar pack entry must be an object")
                val spec = parsePack(obj)
                require(spec.language !in packs) {
                    "Duplicate grammar pack for language '${spec.language}'"
                }
                packs[spec.language] = spec
            }
            require(packs.isNotEmpty()) { "Grammar catalog must contain at least one pack" }
            if (packCount != null) {
                require(packCount.toInt() == packs.size) {
                    "Grammar catalog pack_count ($packCount) != packs.size (${packs.size})"
                }
            }
            return GrammarCatalog(
                schema = schema,
                generatedAt = generatedAt,
                totalGzipBytes = totalGzipBytes,
                totalRawBytes = totalRawBytes,
                packs = packs,
            )
        }

        private fun parsePack(obj: Map<String, Any?>): GrammarPackSpec {
            val language = obj.requireString("language").lowercase(Locale.ROOT)
            require(LANG_CODE_REGEX.matches(language)) { "Invalid grammar language '$language'" }
            val variety = obj.optString("variety")
            val dbSchema = obj.requireString("db_schema")
            val runtimeData = obj.requireString("runtime_data")
            require(RUNTIME_FILE_REGEX.matches(runtimeData)) {
                "Invalid grammar runtime filename '$runtimeData'"
            }
            val path = obj.requireString("path")
            require(REL_PATH_REGEX.matches(path) && !path.contains("..")) {
                "Invalid grammar pack path '$path'"
            }
            val bytes = obj.requireLong("bytes")
            val gzipBytes = obj.requireLong("gzip_bytes")
            require(bytes > 0L && gzipBytes > 0L) {
                "Grammar pack '$language' sizes must be positive"
            }
            val sha256 = obj.requireString("sha256").lowercase(Locale.ROOT)
            val gzipSha256 = obj.requireString("gzip_sha256").lowercase(Locale.ROOT)
            require(SHA256_REGEX.matches(sha256)) { "Invalid raw sha256 for '$language'" }
            require(SHA256_REGEX.matches(gzipSha256)) { "Invalid gzip sha256 for '$language'" }
            val license = obj.requireString("license")
            val zeroCopyleft = obj["zero_gpl_lgpl_nc"] as? Boolean ?: false
            require(zeroCopyleft) { "Grammar pack '$language' must have zero_gpl_lgpl_nc=true" }
            val upstreamsRaw = obj["upstreams"] as? List<*> ?: emptyList<Any?>()
            val upstreams = upstreamsRaw.mapNotNull { entry ->
                @Suppress("UNCHECKED_CAST")
                val m = entry as? Map<String, Any?> ?: return@mapNotNull null
                val name = m.optString("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val lic = m.optString("license").orEmpty()
                GrammarUpstream(
                    name = name,
                    license = lic,
                    attribution = m.optString("attribution").orEmpty(),
                    url = m.optString("url").orEmpty(),
                )
            }
            return GrammarPackSpec(
                language = language,
                variety = variety,
                dbSchema = dbSchema,
                runtimeData = runtimeData,
                path = path,
                bytes = bytes,
                sha256 = sha256,
                gzipBytes = gzipBytes,
                gzipSha256 = gzipSha256,
                license = license,
                zeroGplLgplNc = zeroCopyleft,
                upstreams = upstreams,
            )
        }

        /**
         * Builds and validates an HTTPS download URL for [spec] under [baseUrl], rejecting path
         * traversal, credentials, query strings, fragments, and non-HTTPS schemes (except explicit
         * loopback test servers when [allowLoopbackHttp] is true).
         */
        fun resolveDownloadUrl(
            baseUrl: String = CDN_BASE_URL,
            spec: GrammarPackSpec,
            allowLoopbackHttp: Boolean = false,
        ): String {
            require(REL_PATH_REGEX.matches(spec.path) && !spec.path.contains("..")) {
                "Unsafe grammar pack path '${spec.path}'"
            }
            val trimmed = baseUrl.trim()
            val schemeEnd = trimmed.indexOf("://")
            require(schemeEnd > 0) { "Invalid grammar base URL" }
            val scheme = trimmed.substring(0, schemeEnd).lowercase(Locale.ROOT)
            val rest = trimmed.substring(schemeEnd + 3)
            require(!rest.contains('?') && !rest.contains('#')) {
                "Grammar base URL must not contain query or fragment"
            }
            val authority = rest.substringBefore('/')
            require(authority.isNotEmpty() && !authority.contains('@')) {
                "Grammar base URL must not contain credentials"
            }
            val host =
                if (authority.startsWith("[")) authority.substringAfter('[').substringBefore(']')
                else authority.substringBefore(':')
            val isLoopback = host.lowercase(Locale.ROOT) in LOOPBACK_HOSTS
            require(scheme == "https" || (allowLoopbackHttp && scheme == "http" && isLoopback)) {
                "Refusing non-HTTPS grammar CDN URL"
            }
            val normalizedBase = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
            return "$normalizedBase${spec.path}"
        }
    }
}

/** Thread-safe bounded LRU cache used by all offline SQLite grammar analyzers. */
class GrammarBoundedCache<K : Any, V>(
    private val maxEntries: Int = GrammarCatalog.DEFAULT_CACHE_CAPACITY
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private val lock = Any()
    private val map =
        object : LinkedHashMap<K, V>(minOf(maxEntries, 64), 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
                size > maxEntries
        }

    fun get(key: K): V? = synchronized(lock) { map[key] }

    fun put(key: K, value: V) {
        synchronized(lock) { map[key] = value }
    }

    fun getOrPut(key: K, compute: () -> V): V {
        synchronized(lock) {
            if (map.containsKey(key)) {
                @Suppress("UNCHECKED_CAST")
                return map[key] as V
            }
        }
        val computed = compute()
        synchronized(lock) {
            if (map.containsKey(key)) {
                @Suppress("UNCHECKED_CAST")
                return map[key] as V
            }
            map[key] = computed
            return computed
        }
    }

    fun size(): Int = synchronized(lock) { map.size }

    fun clear() {
        synchronized(lock) { map.clear() }
    }
}

/**
 * Heuristic language chooser for opening Grammar from chat messages across all 65 flagship packs.
 */
object GrammarLanguageDetection {
    private val SUPPORTED_SET = GrammarCatalog.FLAGSHIP_LANGUAGES.toSet()

    fun detectForMessage(
        text: String,
        preferredLanguage: String?,
        fallbackLanguage: String?,
    ): String {
        val pref =
            preferredLanguage?.let(GrammarCatalog::canonicalGrammarLanguage)?.takeIf {
                it in SUPPORTED_SET
            }
        val fall =
            fallbackLanguage?.let(GrammarCatalog::canonicalGrammarLanguage)?.takeIf {
                it in SUPPORTED_SET
            }
        detectNonLatinScript(text, pref)?.let {
            return it
        }
        if (pref != null) return pref
        return detectLatinAccentHint(text, fall) ?: fall ?: "es"
    }

    private data class ScriptFlags(
        var hasHebrew: Boolean = false,
        var hasDevanagari: Boolean = false,
        var hasMarathiDistinct: Boolean = false,
        var hasBengali: Boolean = false,
        var hasGujarati: Boolean = false,
        var hasTamil: Boolean = false,
        var hasTelugu: Boolean = false,
        var hasKannada: Boolean = false,
        var hasMalayalam: Boolean = false,
        var hasThai: Boolean = false,
        var hasGeorgian: Boolean = false,
        var hasGreek: Boolean = false,
        var hasArabic: Boolean = false,
        var hasUyghurDistinct: Boolean = false,
        var hasUrduDistinct: Boolean = false,
        var hasPersianDistinct: Boolean = false,
        var hasArabicDistinct: Boolean = false,
        var hasArabicTaMarbuta: Boolean = false,
        var hasZwnj: Boolean = false,
        var hasHangul: Boolean = false,
        var hasKana: Boolean = false,
        var hasHan: Boolean = false,
        var hasCyrillic: Boolean = false,
        var hasBelarusianDistinct: Boolean = false,
        var hasMacedonianDistinct: Boolean = false,
        var hasUkrainianExclusive: Boolean = false,
        var hasSharedUkBeI: Boolean = false,
        var hasSerbianExclusive: Boolean = false,
        var hasSharedSrMk: Boolean = false,
        var hasRussianDistinct: Boolean = false,
        var hasRussianOnlyDistinct: Boolean = false,
        var hasNonBeCyrillic: Boolean = false,
    )

    private fun detectNonLatinScript(text: String, pref: String?): String? {
        val flags = ScriptFlags()
        for (ch in text) {
            classifyNonLatinChar(ch, flags)
        }
        return resolveScriptLanguage(flags, pref)
    }

    private fun classifyNonLatinChar(ch: Char, flags: ScriptFlags) {
        val code = ch.code
        when {
            code in 0x0590..0x05FF -> flags.hasHebrew = true
            code in 0x0900..0x097F && code != 0x0964 && code != 0x0965 -> {
                flags.hasDevanagari = true
                if (ch == '\u0933') flags.hasMarathiDistinct = true
            }
            code in 0x0980..0x09FF -> flags.hasBengali = true
            code in 0x0A80..0x0AFF -> flags.hasGujarati = true
            code in 0x0B80..0x0BFF -> flags.hasTamil = true
            code in 0x0C00..0x0C7F -> flags.hasTelugu = true
            code in 0x0C80..0x0CFF -> flags.hasKannada = true
            code in 0x0D00..0x0D7F -> flags.hasMalayalam = true
            code in 0x0E00..0x0E7F -> flags.hasThai = true
            code in 0x10A0..0x10FF || code in 0x2D00..0x2D2F -> flags.hasGeorgian = true
            code in 0x0370..0x03FF || code in 0x1F00..0x1FFF -> flags.hasGreek = true
            code == 0x200C -> flags.hasZwnj = true
            isArabicBlockCode(code) -> classifyArabicChar(ch, flags)
            code in 0xAC00..0xD7A3 || code in 0x3130..0x318F -> flags.hasHangul = true
            code in 0x3040..0x30FF -> flags.hasKana = true
            code in 0x4E00..0x9FFF -> flags.hasHan = true
            code in 0x0400..0x04FF -> classifyCyrillicChar(ch, flags)
        }
    }

    private fun classifyArabicChar(ch: Char, flags: ScriptFlags) {
        flags.hasArabic = true
        when (ch) {
            in "\u06D5\u06D0\u06C6\u06C7\u06C8\u06CB\u06AD" -> flags.hasUyghurDistinct = true
            in "\u0679\u0688\u0691\u06BA\u06D2\u06BE\u06C1\u06C2\u06C3\u06D4" ->
                flags.hasUrduDistinct = true
            in "\u067E\u0686\u0698\u06AF\u06A9\u06CC" -> flags.hasPersianDistinct = true
            '\u0629' -> {
                flags.hasArabicDistinct = true
                flags.hasArabicTaMarbuta = true
            }
            '\u0649' -> flags.hasArabicDistinct = true
        }
    }

    private fun classifyCyrillicChar(ch: Char, flags: ScriptFlags) {
        flags.hasCyrillic = true
        when (ch) {
            in "ўЎ" -> flags.hasBelarusianDistinct = true
            in "ѓЃќЌѕЅ" -> flags.hasMacedonianDistinct = true
            in "єЄїЇґҐ" -> flags.hasUkrainianExclusive = true
            in "іІ" -> flags.hasSharedUkBeI = true
            in "ђЂћЋ" -> flags.hasSerbianExclusive = true
            in "јЈљЉњЊџЏ" -> flags.hasSharedSrMk = true
            in "ёЁыЫэЭ" -> {
                flags.hasRussianDistinct = true
                flags.hasRussianOnlyDistinct = true
            }
            in "ъЪ" -> {
                flags.hasRussianDistinct = true
                flags.hasNonBeCyrillic = true
            }
            in "иИ" -> flags.hasNonBeCyrillic = true
        }
    }

    private fun isArabicBlockCode(code: Int): Boolean =
        code in 0x0600..0x06FF ||
            code in 0x0750..0x077F ||
            code in 0xFB50..0xFDFF ||
            code in 0xFE70..0xFEFF

    private fun resolveSouthAndCaucasusScript(flags: ScriptFlags, pref: String?): String? =
        when {
            flags.hasDevanagari -> if (flags.hasMarathiDistinct || pref == "mr") "mr" else "hi"
            flags.hasBengali -> "bn"
            flags.hasGujarati -> "gu"
            flags.hasTamil -> "ta"
            flags.hasTelugu -> "te"
            flags.hasKannada -> "kn"
            flags.hasMalayalam -> "ml"
            flags.hasThai -> "th"
            flags.hasGeorgian -> "ka"
            else -> null
        }

    private fun resolveScriptLanguage(flags: ScriptFlags, pref: String?): String? =
        resolveSouthAndCaucasusScript(flags, pref)
            ?: when {
                flags.hasHebrew -> "he"
                flags.hasGreek -> "el"
                flags.hasArabic -> resolvePersoArabicLanguage(flags, pref)
                flags.hasHangul -> "ko"
                flags.hasKana -> "ja"
                flags.hasHan -> if (pref == "ja") "ja" else "zh"
                flags.hasCyrillic -> resolveCyrillicLanguage(flags, pref)
                else -> null
            }

    private fun resolveCyrillicLanguage(flags: ScriptFlags, pref: String?): String =
        when {
            flags.hasBelarusianDistinct -> "be"
            flags.hasMacedonianDistinct -> "mk"
            flags.hasUkrainianExclusive -> "uk"
            flags.hasSerbianExclusive -> "sr"
            flags.hasSharedUkBeI ->
                if (pref == "be" || (flags.hasRussianOnlyDistinct && !flags.hasNonBeCyrillic)) "be"
                else "uk"
            flags.hasSharedSrMk -> if (pref == "mk") "mk" else "sr"
            !flags.hasNonBeCyrillic && pref == "be" -> "be"
            !flags.hasRussianDistinct && (pref == "uk" || pref == "sr" || pref == "mk") -> pref
            !flags.hasRussianOnlyDistinct && pref == "bg" -> "bg"
            else -> "ru"
        }

    private fun resolvePersoArabicLanguage(flags: ScriptFlags, pref: String?): String =
        when {
            flags.hasUyghurDistinct -> "ug"
            flags.hasUrduDistinct -> "ur"
            flags.hasPersianDistinct || flags.hasZwnj -> if (pref == "ur") "ur" else "fa"
            !flags.hasArabicTaMarbuta && pref == "ug" -> "ug"
            !flags.hasArabicDistinct && (pref == "fa" || pref == "ur") -> pref
            else -> "ar"
        }

    private fun detectLatinAccentHint(text: String, fall: String?): String? {
        if ("l·l" in text || "L·L" in text || 'ŀ' in text || 'Ŀ' in text) return "ca"
        var mask = 0
        for (ch in text) {
            mask = mask or classifyLatinHintBit(ch)
        }
        return resolveLatinHintMask(mask, fall)
    }

    private val LATIN_HINT_TABLE: List<Pair<String, Int>> =
        listOf(
            "șȘțȚăĂţŢ" to (1 shl 0),
            "ğĞıİ" to (1 shl 1),
            "şŞ" to (1 shl 2),
            "łŁąĄęĘśŚźŹćĆńŃ" to (1 shl 3),
            "řŘěĚůŮ" to (1 shl 4),
            "øØæÆ" to (1 shl 5),
            "åÅ" to (1 shl 6),
            "ßẞäÄ" to (1 shl 7),
            "¿¡ñÑ" to (1 shl 8),
            "ãÃõÕ" to (1 shl 9),
            "œŒ" to (1 shl 10),
            "þÞðÐ" to (1 shl 11),
            "őŐűŰ" to (1 shl 12),
            "ėĖįĮųŲ" to (1 shl 13),
            "āĀēĒīĪģĢķĶļĻņŅ" to (1 shl 14),
            "ĺĹŕŔľĽ" to (1 shl 15),
            "đĐ" to (1 shl 16),
            "čČšŠžŽ" to (1 shl 17),
            "ắằẳẵặấầẩẫậếềểễệốồổỗộớờởỡợứừửữựảạẻẽẹỉĩịỏọủũụỷỹỵơưƠƯ" to (1 shl 18),
            "əƏ" to (1 shl 19),
            "ŵŴŷŶ" to (1 shl 20),
            "¿¡" to (1 shl 21),
            "ĉĈĝĜĥĤĵĴŝŜŭŬ" to (1 shl 22),
            "ħĦċĊġĠ" to (1 shl 23),
            "żŻ" to (1 shl 24),
        )

    private fun classifyLatinHintBit(ch: Char): Int {
        var bits = 0
        for ((chars, bit) in LATIN_HINT_TABLE) {
            if (ch in chars) bits = bits or bit
        }
        return bits
    }

    private val UNIQUE_MASK_ORDER: List<Pair<Int, String>> =
        listOf(
            (1 shl 18) to "vi",
            (1 shl 22) to "eo",
            (1 shl 23) to "mt",
            (1 shl 19) to "az",
            (1 shl 20) to "cy",
            (1 shl 11) to "is",
            (1 shl 12) to "hu",
            (1 shl 13) to "lt",
            (1 shl 14) to "lv",
            (1 shl 15) to "sk",
            (1 shl 0) to "ro",
            (1 shl 3) to "pl",
            (1 shl 4) to "cs",
        )

    private val CARON_FALLBACK_LANGS = setOf("sk", "hr", "sr", "bs", "sl", "lt", "lv")

    private fun resolveLatinHintMask(mask: Int, fall: String?): String? {
        for ((bit, lang) in UNIQUE_MASK_ORDER) {
            if (mask and bit != 0) return lang
        }
        return resolveSharedLatinHintMask(mask, fall)
    }

    private fun resolveSharedLatinHintMask(mask: Int, fall: String?): String? =
        when {
            mask and (1 shl 24) != 0 -> if (fall == "mt") "mt" else "pl"
            (mask and ((1 shl 1) or (1 shl 2))) != 0 -> if (fall == "az") "az" else "tr"
            mask and (1 shl 16) != 0 -> if (fall == "sr" || fall == "bs") fall else "hr"
            mask and (1 shl 17) != 0 -> if (fall in CARON_FALLBACK_LANGS) fall else "cs"
            mask and (1 shl 5) != 0 -> if (fall == "da") "da" else "nb"
            mask and (1 shl 6) != 0 -> if (fall == "da" || fall == "nb") fall else "sv"
            mask and (1 shl 7) != 0 -> if (fall == "fi" || fall == "et") fall else "de"
            mask and (1 shl 21) != 0 -> "es"
            mask and (1 shl 8) != 0 -> if (fall == "gl") "gl" else "es"
            mask and (1 shl 9) != 0 -> if (fall == "et") "et" else "pt"
            mask and (1 shl 10) != 0 -> "fr"
            else -> null
        }
}

// ---------- Universal Cross-Language Display & Concept-Graph Models ----------

data class CrossLangRow(
    val lang: String,
    val form: String,
    val gloss: String,
    val note: String,
)

data class CharBreakdown(
    val ch: String,
    val reading: String,
    val meaning: String,
    val radical: String = "",
    val strokes: Int = 0,
    val grade: String = "",
    val readingAlt: String = "",
)

data class MorphemePiece(
    val form: String,
    val gloss: String,
    val role: String,
)

data class UniversalCard(
    val cardId: String,
    val category: String,
    val code: String,
    val localForm: String,
    val title: String,
    val explanation: String,
    val example: String,
)

data class ConceptEdge(val rel: String, val to: String)

data class ConceptNode(
    val conceptId: String,
    val lang: String,
    val title: String,
    val localTerm: String,
    val level: Int,
    val plainDef: String,
    val example: String,
    val extraNote: String,
    val edges: List<ConceptEdge>,
)

data class RootSibling(val lemma: String, val pos: String, val gloss: String)

data class UniversalEntry(
    val surface: String,
    val reading: String,
    val shortGloss: String,
    val senses: List<String>,
    val lemma: String,
    val pos: String,
    val subpos: String,
    val morphemes: List<MorphemePiece>,
    val features: Map<String, String>,
    val paradigm: Map<String, String>,
    val chars: List<CharBreakdown>,
    val extraNote: String,
    val cards: List<UniversalCard>,
    val conceptIds: List<String>,
    val root: String = "",
    val rootSiblings: List<RootSibling> = emptyList(),
    val altReadings: List<UniversalEntry> = emptyList(),
    val sunMoonNote: String = "",
    val dialectTag: String = "",
    val wiktVerbInfo: String = "",
    val wiktUsageNotes: String = "",
    val wiktExample: String = "",
    val wiktEtymology: String = "",
    val plurals: String = "",
    val registerTag: String = "",
)

data class UniversalToken(
    val kind: String, // "word" | "protected" | "punct" | "other"
    val raw: String,
    val startUtf16: Int,
    val endUtf16: Int,
    val resolved: Boolean = false,
    val chatNotes: List<String> = emptyList(),
    val primary: UniversalEntry? = null,
)

data class ClauseBracket(
    val type: String,
    val shortLabel: String,
    val label: String,
    val surface: String,
    val explanation: String,
    val startIdx: Int = -1,
    val endIdx: Int = -1,
)

typealias UniversalConstruction = ClauseBracket

data class UniversalPhrase(
    val phraseId: String,
    val displayForm: String,
    val meaning: String,
    val explanation: String,
)

data class UniversalRegisterFlag(
    val surface: String,
    val variety: String,
    val localForm: String,
    val stdEquiv: String,
    val note: String,
)

data class UniversalMessage(
    val lang: String,
    val isRtl: Boolean,
    val input: String,
    val registerStatus: String,
    val registerFlags: List<UniversalRegisterFlag>,
    val phrases: List<UniversalPhrase>,
    val constructions: List<ClauseBracket>,
    val conceptOccurrences: Map<String, List<Int>>,
    val tokens: List<UniversalToken>,
)

interface GrammarPackEngine : AutoCloseable {
    val lang: String
    val isRtl: Boolean
    val attribution: String
    val concepts: Map<String, ConceptNode>
    val crossLang: Map<String, List<CrossLangRow>>

    fun explain(text: String): UniversalMessage

    fun inspectLemma(lemma: String): UniversalToken? = null
}

// ---------- Arabic Engine Internal Models ----------

data class TokenSpan(
    val kind: String, // "arabic" | "protected" | "punct" | "other" | "space"
    val raw: String,
    val startUtf16: Int,
    val endUtf16: Int,
    val cleanUnfolded: String = "",
    val norm: String = "",
    val hasDiacritics: Boolean = false,
    val userDiacSkeleton: String = "",
    val trailingTanween: String = "",
    val chatNotes: List<String> = emptyList(),
)

data class GrammarCard(
    val cardId: String,
    val category: String,
    val code: String,
    val arabic: String,
    val title: String,
    val explanation: String,
    val example: String,
    val source: String,
)

data class WiktionaryInfo(
    val glosses: String = "",
    val usageNotes: String = "",
    val verbInfo: String = "",
    val derivType: String = "",
    val etymology: String = "",
    val exampleText: String = "",
    val plurals: String = "",
    val register: String = "",
    val isColloquial: Boolean = false,
)

data class MorphCandidate(
    val source: String,
    val prefixSurf: String,
    val stemSurf: String,
    val suffixSurf: String,
    val prefixDiac: String,
    val stemDiac: String,
    val suffixDiac: String,
    val wordDiac: String,
    val lemmaDiac: String,
    val lemmaNorm: String,
    val lemmaSkel: String,
    val pos: String,
    val udPos: String,
    val gloss: String,
    val prefixGloss: String,
    val suffixGloss: String,
    val root: String,
    val pattern: String,
    val patternAbstract: String,
    val verbForm: String,
    val prc3: String,
    val prc2: String,
    val prc1: String,
    val prc0: String,
    val enc0: String,
    val asp: String,
    val vox: String,
    val mod: String,
    val per: String,
    val gen: String,
    val num: String,
    val stt: String,
    val cas: String,
    val rat: String,
    val bw: String,
    val posLexLogprob: Double,
    val score: Double = 0.0,
    val governedMod: String = "",
    val wikt: WiktionaryInfo = WiktionaryInfo(),
    val orthoNotes: List<String> = emptyList(),
)

data class AnalyzedCandidate(
    val raw: MorphCandidate,
    val shortGloss: String,
    val senses: List<String>,
    val cards: List<GrammarCard>,
    val conceptIds: List<String>,
    val rootSiblings: List<RootSibling>,
    val features: Map<String, String>,
)

data class ExplainedToken(
    val kind: String,
    val raw: String,
    val startUtf16: Int,
    val endUtf16: Int,
    val resolved: Boolean = false,
    val ambiguous: Boolean = false,
    val chatNotes: List<String> = emptyList(),
    val primary: AnalyzedCandidate? = null,
    val alternatives: List<AnalyzedCandidate> = emptyList(),
)

data class PhraseMatch(
    val phraseId: String,
    val startToken: Int,
    val endToken: Int,
    val startUtf16: Int,
    val endUtf16: Int,
    val surface: String,
    val arabicDiac: String,
    val literalGloss: String,
    val meaning: String,
    val register: String,
    val explanation: String,
)

data class ConstructionNote(
    val type: String,
    val shortLabel: String,
    val label: String,
    val firstTokenIndex: Int,
    val secondTokenIndex: Int,
    val startUtf16: Int,
    val endUtf16: Int,
    val surface: String,
    val explanation: String,
)

data class DialectFlag(
    val surface: String,
    val startUtf16: Int,
    val endUtf16: Int,
    val dialect: String,
    val arabic: String,
    val msaEquiv: String,
    val note: String,
)

data class ExplainedMessage(
    val input: String,
    val msaStatus: String,
    val dialectFlags: List<DialectFlag>,
    val phrases: List<PhraseMatch>,
    val constructions: List<ConstructionNote>,
    val conceptOccurrences: Map<String, List<Int>>,
    val tokens: List<ExplainedToken>,
)

// ---------- Minimal Strict JSON Parser (Pure JVM, Zero Dependencies) ----------

private fun Map<String, Any?>.requireString(key: String): String =
    (this[key] as? String)?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("Missing or invalid string field '$key'")

private fun Map<String, Any?>.optString(key: String): String? = this[key] as? String

private fun Map<String, Any?>.requireLong(key: String): Long =
    this[key] as? Long ?: throw IllegalArgumentException("Missing or invalid integer field '$key'")

private fun Map<String, Any?>.optLong(key: String): Long? = this[key] as? Long

private class GrammarJsonParser(private val src: String) {
    private var idx = 0

    @Suppress("UNCHECKED_CAST")
    fun parseRootObject(): Map<String, Any?>? {
        skipWs()
        val value = parseValue() ?: return null
        skipWs()
        require(idx == src.length) { "Unexpected trailing content at index $idx" }
        return value as? Map<String, Any?>
    }

    private fun parseValue(): Any? {
        skipWs()
        if (idx >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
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
            if (idx < src.length && src[idx] == ',') {
                idx++
            } else if (idx < src.length && src[idx] == '}') {
                idx++
                return map
            } else {
                throw IllegalArgumentException("Expected ',' or '}' at $idx")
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
            if (idx < src.length && src[idx] == ',') {
                idx++
            } else if (idx < src.length && src[idx] == ']') {
                idx++
                return list
            } else {
                throw IllegalArgumentException("Expected ',' or ']' at $idx")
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
