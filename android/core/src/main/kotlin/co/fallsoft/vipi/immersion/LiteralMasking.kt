package co.fallsoft.vipi.immersion

data class MaskedPlaceholder(val token: String, val original: String)

data class MaskedText(val masked: String, val placeholders: List<MaskedPlaceholder>)

/**
 * Shared linear-time (`O(N)`) technical literal masking and restoration used by both
 * [GenAiTranslationPrompt] (Tier 0 GenAI) and [BergamotTextGuard] (Tier 1 Bergamot).
 *
 * Masks fenced code blocks, inline code spans, printable-ASCII URLs (stopping before CJK/Thai
 * characters and trimming unbalanced trailing punctuation), `@handles`, and optionally `<msg>` /
 * `<word>` prompt-wrapper breakout tags into collision-free opaque tokens (`VCOD0V`, `VURL0V`,
 * `VUSR0V`, `VTAG0V`).
 */
object LiteralMasking {
    private val FENCED_CODE_REGEX = Regex("```[\\s\\S]*?```")
    private val INLINE_CODE_REGEX = Regex("`[^`\\r\\n]+`")
    // Printable ASCII URL characters excluding `<`, `>`, `"`, `'` so CJK/Thai clauses glued after a
    // URL (e.g. "https://vipi.appを見て") are never swallowed into VURL0V.
    private val URL_REGEX = Regex("https?://[\\x21\\x23-\\x26\\x28-\\x3B\\x3D\\x3F-\\x7E]+")
    private val HANDLE_REGEX = Regex("(?<![A-Za-z0-9_])@[A-Za-z0-9_]+")
    internal val WRAPPER_TAG_REGEX = Regex("</?\\s*(?:msg|word)\\b[^>]*>?", RegexOption.IGNORE_CASE)
    internal val EXISTING_TOKEN_REGEX = Regex("V(?:COD|URL|USR|TAG)\\d+V", RegexOption.IGNORE_CASE)
    private val TOKEN_PARTS_REGEX = Regex("^([A-Z]+)(\\d+)([A-Z]+)$")
    private val TRAILING_URL_PUNCT = setOf('.', ',', '!', '?', ';', ':', ')', ']', '}')

    fun mask(text: String, maskWrapperTags: Boolean = false): MaskedText {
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
        if (maskWrapperTags) {
            working = WRAPPER_TAG_REGEX.replace(working) { match -> allocate("VTAG", match.value) }
        }
        return MaskedText(working, placeholders)
    }

    /**
     * Restores every placeholder in [placeholders] inside [text] via a single `O(N)` index pass
     * plus non-overlapping reassembly. Returns `null` if any placeholder token is missing,
     * duplicated, or overlaps.
     *
     * When [allowFuzzyCaseAndSpacing] is `true` (used for SentencePiece/Bergamot NMT), accepts
     * case-insensitive matches (preferring exact-case when unique) and falls back to
     * whitespace-split token matching (`VURL 0 V`) only when a contiguous token is absent. When
     * `false` (used for strict GenAI output validation), requires an exact-case unique match.
     */
    fun restore(
        text: String,
        placeholders: List<MaskedPlaceholder>,
        allowFuzzyCaseAndSpacing: Boolean = false,
    ): String? {
        if (placeholders.isEmpty()) return text
        val indexed = HashMap<String, MutableList<IntRange>>(placeholders.size)
        for (match in EXISTING_TOKEN_REGEX.findAll(text)) {
            val key = if (allowFuzzyCaseAndSpacing) match.value.uppercase() else match.value
            indexed.getOrPut(key) { mutableListOf() }.add(match.range)
        }

        data class Hit(val start: Int, val end: Int, val original: String)
        val hits = ArrayList<Hit>(placeholders.size)

        for (p in placeholders) {
            val match =
                findUniqueOccurrence(text, p.token, indexed, allowFuzzyCaseAndSpacing)
                    ?: return null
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

    /** Replaces all active placeholder tokens in [text] with a single space in one `O(N)` pass. */
    fun stripPlaceholders(text: String, placeholders: List<MaskedPlaceholder>): String {
        if (placeholders.isEmpty() || !text.contains('V', ignoreCase = true)) return text
        val tokenSet = placeholders.mapTo(HashSet(placeholders.size)) { it.token }
        return EXISTING_TOKEN_REGEX.replace(text) { match ->
            if (match.value in tokenSet) " " else match.value
        }
    }

    /**
     * Splits trailing sentence punctuation and unbalanced closing brackets/parens/braces off a
     * candidate URL in a single `O(L)` pass.
     */
    fun splitTrailingUrlPunctuation(raw: String): Pair<String, String> {
        var openParens = 0
        var closeParens = 0
        var openBrackets = 0
        var closeBrackets = 0
        var openBraces = 0
        var closeBraces = 0
        for (i in 0 until raw.length) {
            when (raw[i]) {
                '(' -> openParens++
                ')' -> closeParens++
                '[' -> openBrackets++
                ']' -> closeBrackets++
                '{' -> openBraces++
                '}' -> closeBraces++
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
                '}' -> {
                    if (openBraces >= closeBraces) break
                    closeBraces--
                }
            }
            end--
        }
        return raw.substring(0, end) to raw.substring(end)
    }

    private fun findUniqueOccurrence(
        text: String,
        token: String,
        indexed: Map<String, List<IntRange>>,
        allowFuzzyCaseAndSpacing: Boolean,
    ): IntRange? {
        if (!allowFuzzyCaseAndSpacing) {
            val exact = indexed[token] ?: return null
            return if (exact.size == 1) exact[0] else null
        }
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
}
