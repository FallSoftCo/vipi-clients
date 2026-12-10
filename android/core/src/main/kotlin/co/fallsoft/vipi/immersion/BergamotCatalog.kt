package co.fallsoft.vipi.immersion

/**
 * Pure JVM catalog, routing planner, Marian YAML config builder, and technical-literal/layout guard
 * for Mozilla Firefox Translations v3.0 (Bergamot, MPL-2.0) on-device packs.
 *
 * Ownership: Defines the 56 canonical Bergamot languages, offline routing between Tier 1 Bergamot
 * and Tier 2 ML Kit without ever authorizing downloads, and literal/newline preservation around raw
 * SentencePiece/Marian inference.
 */
data class BergamotFileSpec(
    val fileType: String,
    val name: String,
    val decompressedBytes: Long,
    val decompressedSha256: String,
)

data class BergamotDirectionSpec(
    val source: String,
    val target: String,
    val version: String,
    val architecture: String,
    val files: List<BergamotFileSpec>,
) {
    val modelFile: BergamotFileSpec
        get() = files.first { it.fileType == "model" }

    val lexFile: BergamotFileSpec?
        get() = files.firstOrNull { it.fileType == "lex" }

    val srcVocabFile: BergamotFileSpec
        get() =
            files.firstOrNull { it.fileType == "srcvocab" }
                ?: files.first { it.fileType == "vocab" }

    val trgVocabFile: BergamotFileSpec
        get() =
            files.firstOrNull { it.fileType == "trgvocab" }
                ?: files.first { it.fileType == "vocab" }
}

data class BergamotLanguageSpec(
    val vipiCode: String,
    val mozillaCode: String,
    val nameEn: String,
    val packName: String,
    val compressedBytes: Long,
    val decompressedBytes: Long,
    val enToXx: BergamotDirectionSpec,
    val xxToEn: BergamotDirectionSpec,
)

data class BergamotManifest(
    val schema: String,
    val license: String,
    val languages: Map<String, BergamotLanguageSpec>,
)

enum class BergamotRouteEngine {
    BERGAMOT,
    ML_KIT,
}

data class BergamotRouteHop(
    val source: String,
    val target: String,
    val engine: BergamotRouteEngine,
)

data class BergamotRoutePlan(val hops: List<BergamotRouteHop>)

object BergamotCatalog {
    const val MANIFEST_SCHEMA = "vipi-bergamot-manifest-1"
    const val MANIFEST_ASSET_PATH = "translation/bergamot-v3-manifest.json"

    /**
     * Exact 56 canonical Vipi language codes with bidirectional Mozilla Firefox Translations v3.0
     * (`en↔xx`) Play Asset Delivery packs (`bergamot_<code>`).
     */
    val SUPPORTED_CODES: Set<String> =
        setOf(
            "af",
            "ar",
            "az",
            "be",
            "bg",
            "bn",
            "bs",
            "ca",
            "cs",
            "da",
            "de",
            "el",
            "es",
            "et",
            "eu",
            "fa",
            "fi",
            "fr",
            "gl",
            "gu",
            "he",
            "hi",
            "hr",
            "hu",
            "id",
            "is",
            "it",
            "ja",
            "kn",
            "ko",
            "lt",
            "lv",
            "ml",
            "mr",
            "ms",
            "nl",
            "no",
            "pl",
            "pt",
            "ro",
            "ru",
            "sk",
            "sl",
            "sq",
            "sr",
            "sv",
            "ta",
            "te",
            "th",
            "tl",
            "tr",
            "ug",
            "uk",
            "ur",
            "vi",
            "zh",
        )

    /** Six bidirectional languages added by Mozilla Bergamot beyond ML Kit's 59-language set. */
    val BERGAMOT_ONLY_CODES: Set<String> = setOf("az", "bs", "eu", "ml", "sr", "ug")

    fun packNameFor(code: String): String {
        val canonical = canonicalLanguageTag(code).lowercase().replace('-', '_')
        return "bergamot_$canonical"
    }

    fun isBergamotLanguage(code: String): Boolean = canonicalLanguageTag(code) in SUPPORTED_CODES

    /**
     * Plans the strictly offline translation route between [source] and [target] given the sets of
     * currently installed non-English models in Bergamot and ML Kit.
     *
     * Rules:
     * - For each non-English leg, prefer installed Bergamot whenever [bergamotSupported] is true;
     *   otherwise fall back to installed ML Kit if [mlKitSupportedCodes] supports the code.
     * - If both legs of a non-English pair route through ML Kit, collapse to a single direct ML Kit
     *   hop to match existing behavior.
     * - Cross-engine pairs (e.g., `sw→fr` = `sw→en` ML Kit + `en→fr` Bergamot) pivot cleanly via
     *   English (`en`).
     * - Returns `null` if any required leg has no installed offline model.
     */
    fun planRoute(
        source: String,
        target: String,
        bergamotInstalled: Set<String>,
        mlKitInstalled: Set<String>,
        bergamotSupported: Boolean,
        mlKitSupportedCodes: Set<String>,
    ): BergamotRoutePlan? {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        if (src == dst) return BergamotRoutePlan(emptyList())

        fun engineFor(code: String): BergamotRouteEngine? {
            if (bergamotSupported && code in SUPPORTED_CODES && code in bergamotInstalled) {
                return BergamotRouteEngine.BERGAMOT
            }
            if (code in mlKitSupportedCodes && code in mlKitInstalled) {
                return BergamotRouteEngine.ML_KIT
            }
            return null
        }

        if (src == "en") {
            val eng = engineFor(dst) ?: return null
            return BergamotRoutePlan(listOf(BergamotRouteHop("en", dst, eng)))
        }
        if (dst == "en") {
            val eng = engineFor(src) ?: return null
            return BergamotRoutePlan(listOf(BergamotRouteHop(src, "en", eng)))
        }

        val leg1 = engineFor(src) ?: return null
        val leg2 = engineFor(dst) ?: return null
        if (leg1 == BergamotRouteEngine.ML_KIT && leg2 == BergamotRouteEngine.ML_KIT) {
            return BergamotRoutePlan(listOf(BergamotRouteHop(src, dst, BergamotRouteEngine.ML_KIT)))
        }
        return BergamotRoutePlan(
            listOf(BergamotRouteHop(src, "en", leg1), BergamotRouteHop("en", dst, leg2))
        )
    }

    /**
     * Generates a YAML configuration string for `BergamotNative.nativeCreateModel`, safely quoting
     * all filesystem paths and rejecting control characters or line breaks.
     */
    fun buildMarianConfigYaml(
        modelPath: String,
        srcVocabPath: String,
        trgVocabPath: String,
        lexPath: String?,
    ): String {
        val qModel = yamlQuotePath(modelPath)
        val qSrcVocab = yamlQuotePath(srcVocabPath)
        val qTrgVocab = yamlQuotePath(trgVocabPath)
        val shortlistBlock =
            if (lexPath != null) {
                val qLex = yamlQuotePath(lexPath)
                "shortlist:\n  - $qLex\n  - false\n"
            } else {
                ""
            }
        return buildString {
            append("models:\n")
            append("  - ").append(qModel).append('\n')
            append("vocabs:\n")
            append("  - ").append(qSrcVocab).append('\n')
            append("  - ").append(qTrgVocab).append('\n')
            append(shortlistBlock)
            append("beam-size: 1\n")
            append("normalize: 1.0\n")
            append("word-penalty: 0\n")
            append("max-length-break: 128\n")
            append("mini-batch-words: 1024\n")
            append("workspace: 96\n")
            append("max-length-factor: 2.0\n")
            append("skip-cost: true\n")
            append("cpu-threads: 0\n")
            append("quiet: true\n")
            append("quiet-translation: true\n")
            append("gemm-precision: int8shiftAlphaAll\n")
            append("alignment: soft\n")
        }
    }

    private fun yamlQuotePath(path: String): String {
        require(path.isNotBlank()) { "Bergamot file path must not be blank" }
        require(path.none { it == '\n' || it == '\r' || it == '\u0000' }) {
            "Bergamot file path contains forbidden control characters"
        }
        return "'${path.replace("'", "''")}'"
    }
}

data class BergamotLineSegment(
    val prefixWhitespace: String,
    val core: String,
    val suffixWhitespace: String,
    val lineBreakAfter: String,
    val needsTranslation: Boolean,
)

/**
 * Protects fenced code blocks, inline code spans, URLs, `@handles`, and multi-line whitespace
 * layout around raw Bergamot NMT calls (which otherwise translate words inside backticks or
 * collapse blank lines).
 */
object BergamotTextGuard {
    private val FENCED_CODE_REGEX = Regex("```[\\s\\S]*?```")
    private val INLINE_CODE_REGEX = Regex("`[^`\\r\\n]+`")
    private val URL_REGEX = Regex("https?://[\\x21\\x23-\\x26\\x28-\\x3B\\x3D\\x3F-\\x7E]+")
    private val HANDLE_REGEX = Regex("(?<![A-Za-z0-9_])@[A-Za-z0-9_]+")
    private val TRAILING_URL_PUNCT = setOf('.', ',', '!', '?', ';', ':', ')', ']', '}')
    private val EXISTING_TOKEN_REGEX = Regex("V(?:COD|URL|USR)\\d+V", RegexOption.IGNORE_CASE)
    private val TOKEN_PARTS_REGEX = Regex("^([A-Z]+)(\\d+)([A-Z]+)$")

    fun maskLiterals(text: String): MaskedText {
        val placeholders = mutableListOf<MaskedPlaceholder>()
        val usedTokens =
            EXISTING_TOKEN_REGEX.findAll(text).mapTo(mutableSetOf()) { it.value.uppercase() }
        val nextIndexByPrefix = HashMap<String, Int>(4)

        fun allocate(prefix: String, original: String): String {
            var idx = nextIndexByPrefix[prefix] ?: 0
            while (true) {
                val candidate = "$prefix${idx}V"
                idx++
                if (candidate !in usedTokens) {
                    nextIndexByPrefix[prefix] = idx
                    usedTokens += candidate
                    placeholders += MaskedPlaceholder(candidate, original)
                    return candidate
                }
            }
        }

        var working = FENCED_CODE_REGEX.replace(text) { match -> allocate("VCOD", match.value) }
        working = INLINE_CODE_REGEX.replace(working) { match -> allocate("VCOD", match.value) }
        working =
            URL_REGEX.replace(working) { match ->
                val (url, trailing) = splitTrailingUrlPunctuation(match.value)
                if (url.length <= "https://".length) match.value
                else allocate("VURL", url) + trailing
            }
        working = HANDLE_REGEX.replace(working) { match -> allocate("VUSR", match.value) }
        return MaskedText(working, placeholders)
    }

    fun splitPreservingLayout(
        maskedText: String,
        placeholders: List<MaskedPlaceholder>,
    ): List<BergamotLineSegment> {
        val segments = mutableListOf<BergamotLineSegment>()
        val tokenSet =
            if (placeholders.isEmpty()) emptySet()
            else placeholders.mapTo(HashSet(placeholders.size)) { it.token }
        var cursor = 0
        val n = maskedText.length
        while (cursor <= n) {
            var lineEnd = cursor
            while (lineEnd < n && maskedText[lineEnd] != '\n' && maskedText[lineEnd] != '\r') {
                lineEnd++
            }
            val line = maskedText.substring(cursor, lineEnd)
            val lineBreak =
                when {
                    lineEnd >= n -> ""
                    maskedText[lineEnd] == '\r' &&
                        lineEnd + 1 < n &&
                        maskedText[lineEnd + 1] == '\n' -> "\r\n"
                    else -> maskedText[lineEnd].toString()
                }
            var lead = 0
            while (lead < line.length && (line[lead] == ' ' || line[lead] == '\t')) lead++
            var trail = line.length
            while (trail > lead && (line[trail - 1] == ' ' || line[trail - 1] == '\t')) trail--
            val prefix = line.substring(0, lead)
            val core = line.substring(lead, trail)
            val suffix = line.substring(trail)
            val needsTranslation = core.isNotEmpty() && containsTranslatableLetter(core, tokenSet)
            segments +=
                BergamotLineSegment(
                    prefixWhitespace = prefix,
                    core = core,
                    suffixWhitespace = suffix,
                    lineBreakAfter = lineBreak,
                    needsTranslation = needsTranslation,
                )
            if (lineBreak.isEmpty()) break
            cursor = lineEnd + lineBreak.length
        }
        return segments
    }

    fun reassemble(segments: List<BergamotLineSegment>, translatedCores: List<String>): String {
        require(segments.size == translatedCores.size)
        return buildString {
            for (i in segments.indices) {
                val seg = segments[i]
                append(seg.prefixWhitespace)
                append(translatedCores[i])
                append(seg.suffixWhitespace)
                append(seg.lineBreakAfter)
            }
        }
    }

    /**
     * Restores every placeholder in [placeholders] inside [text] via a single non-overlapping pass.
     * Indexes contiguous tokens in one O(N) pass (exact-case preferred, then case-insensitive),
     * falling back to whitespace-split SentencePiece matching (`V COD 0 V`) only when missing.
     * Returns `null` if any placeholder is missing, duplicated, or overlaps.
     */
    fun restoreLiterals(text: String, placeholders: List<MaskedPlaceholder>): String? {
        if (placeholders.isEmpty()) return text
        val indexed = HashMap<String, MutableList<IntRange>>(placeholders.size)
        for (match in EXISTING_TOKEN_REGEX.findAll(text)) {
            indexed.getOrPut(match.value.uppercase()) { mutableListOf() }.add(match.range)
        }

        data class Hit(val start: Int, val end: Int, val original: String)
        val hits = ArrayList<Hit>(placeholders.size)

        for (p in placeholders) {
            val match = findUniqueOccurrence(text, p.token, indexed) ?: return null
            hits += Hit(match.first, match.last + 1, p.original)
        }
        hits.sortBy { it.start }
        for (i in 1 until hits.size) {
            if (hits[i].start < hits[i - 1].end) return null
        }
        val out = StringBuilder(text.length)
        var cursor = 0
        for (hit in hits) {
            out.append(text, cursor, hit.start)
            out.append(hit.original)
            cursor = hit.end
        }
        out.append(text, cursor, text.length)
        return out.toString()
    }

    private fun findUniqueOccurrence(
        text: String,
        token: String,
        indexed: Map<String, List<IntRange>>,
    ): IntRange? {
        val candidates = indexed[token.uppercase()]
        if (candidates != null) {
            if (candidates.size == 1) return candidates[0]
            val exact = candidates.filter { range ->
                text.regionMatches(range.first, token, 0, token.length)
            }
            return if (exact.size == 1) exact[0] else null
        }
        val parts = TOKEN_PARTS_REGEX.matchEntire(token) ?: return null
        val loose =
            Regex(
                "\\b${Regex.escape(parts.groupValues[1])}\\s*${parts.groupValues[2]}\\s*${Regex.escape(parts.groupValues[3])}\\b",
                RegexOption.IGNORE_CASE,
            )
        val matches = loose.findAll(text).take(2).toList()
        return if (matches.size == 1) matches[0].range else null
    }

    private fun containsTranslatableLetter(
        core: String,
        tokenSet: Set<String>,
    ): Boolean {
        if (tokenSet.isEmpty() || !core.contains('V')) {
            return MessageSegmentation.containsAnyLetter(core)
        }
        val stripped =
            EXISTING_TOKEN_REGEX.replace(core) { match ->
                if (match.value in tokenSet) " " else match.value
            }
        return MessageSegmentation.containsAnyLetter(stripped)
    }

    private fun splitTrailingUrlPunctuation(raw: String): Pair<String, String> {
        var openParens = 0
        var closeParens = 0
        var openBrackets = 0
        var closeBrackets = 0
        for (i in 0 until raw.length) {
            when (raw[i]) {
                '(' -> openParens++
                ')' -> closeParens++
                '[' -> openBrackets++
                ']' -> closeBrackets++
            }
        }
        var end = raw.length
        while (end > 0 && raw[end - 1] in TRAILING_URL_PUNCT) {
            when (raw[end - 1]) {
                ')' -> {
                    if (openParens >= closeParens) break
                    closeParens--
                }
                ']' -> {
                    if (openBrackets >= closeBrackets) break
                    closeBrackets--
                }
            }
            end--
        }
        return raw.substring(0, end) to raw.substring(end)
    }
}
