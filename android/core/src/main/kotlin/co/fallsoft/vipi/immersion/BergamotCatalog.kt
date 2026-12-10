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
 * collapse blank lines). Delegates literal masking/restoration to the shared `O(N)`
 * [LiteralMasking] helper.
 */
object BergamotTextGuard {
    fun maskLiterals(text: String): MaskedText = LiteralMasking.mask(text, maskWrapperTags = false)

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
     * Restores every placeholder in [placeholders] inside [text] via [LiteralMasking.restore] with
     * SentencePiece-tolerant case and whitespace-split fallback.
     */
    fun restoreLiterals(text: String, placeholders: List<MaskedPlaceholder>): String? =
        LiteralMasking.restore(text, placeholders, allowFuzzyCaseAndSpacing = true)

    private fun containsTranslatableLetter(core: String, tokenSet: Set<String>): Boolean {
        if (tokenSet.isEmpty() || !core.contains('V')) {
            return MessageSegmentation.containsAnyLetter(core)
        }
        val stripped =
            LiteralMasking.EXISTING_TOKEN_REGEX.replace(core) { match ->
                if (match.value in tokenSet) " " else match.value
            }
        return MessageSegmentation.containsAnyLetter(stripped)
    }
}
