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
    private val BARE_DOMAIN_TLDS =
        setOf(
            "org",
            "com",
            "net",
            "io",
            "app",
            "co",
            "dev",
            "edu",
            "gov",
            "ai",
            "gg",
            "me",
            "uk",
            "de",
            "fr",
            "jp",
            "br",
            "in",
        )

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
        working = maskBareDomains(working, placeholders, ::allocate)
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

    private data class HostScanResult(
        val hostEnd: Int,
        val labelCount: Int,
        val lastLabelStart: Int,
        val lastLabelEnd: Int,
        val valid: Boolean,
    )

    private fun scanBareDomainHost(text: String, start: Int): HostScanResult {
        val n = text.length
        var pos = start
        var labelCount = 0
        var lastLabelStart = start
        var lastLabelEnd = start
        while (true) {
            val lblStart = pos
            if (pos >= n || !isAsciiAlnum(text[pos])) {
                return HostScanResult(pos, labelCount, lastLabelStart, lastLabelEnd, valid = false)
            }
            while (pos < n && (isAsciiAlnum(text[pos]) || text[pos] == '-')) {
                pos++
            }
            if (text[pos - 1] == '-') {
                return HostScanResult(pos, labelCount, lastLabelStart, lastLabelEnd, valid = false)
            }
            labelCount++
            lastLabelStart = lblStart
            lastLabelEnd = pos
            if (pos + 1 < n && text[pos] == '.' && isAsciiAlnum(text[pos + 1])) {
                pos++
            } else {
                return HostScanResult(pos, labelCount, lastLabelStart, lastLabelEnd, valid = true)
            }
        }
    }

    private fun isCombiningMark(cp: Int): Boolean {
        val type = Character.getType(cp)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }

    private fun isSpacelessScript(cp: Int): Boolean =
        when (Character.UnicodeScript.of(cp)) {
            Character.UnicodeScript.HAN,
            Character.UnicodeScript.HIRAGANA,
            Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.THAI,
            Character.UnicodeScript.LAO,
            Character.UnicodeScript.KHMER,
            Character.UnicodeScript.MYANMAR -> true
            else -> false
        }

    private fun isValidDomainRightBoundary(text: String, hostEnd: Int): Boolean {
        val n = text.length
        if (hostEnd >= n) return true
        val next = text[hostEnd]
        if (next == '/') return true
        if (isAsciiAlnum(next) || next == '_' || next == '-' || next == '@') return false
        if (next == '.' && hostEnd + 1 < n && isAsciiAlnum(text[hostEnd + 1])) return false
        val cp = text.codePointAt(hostEnd)
        if (isCombiningMark(cp)) return false
        return !(Character.isLetterOrDigit(cp) && !isSpacelessScript(cp))
    }

    /**
     * Zero-recursion `O(N)` scanner returning exact inclusive UTF-16 ranges of bare multi-label
     * domain names (e.g. `pool.ntp.org`, `vipi.app`, `docs.github.io/guide`, `POOL.NTP.ORG`) with
     * trailing sentence punctuation stripped. Shared by [mask] and `IncrementalWords` so literal
     * protection has zero regex stack overflow risk and exact boundary parity.
     */
    fun findBareDomainRanges(text: String): List<IntRange> =
        scanBareDomainRanges(text, blockedRanges = emptyList())

    private fun maskBareDomains(
        text: String,
        existingPlaceholders: List<MaskedPlaceholder>,
        allocate: (String, String) -> String,
    ): String {
        if (!text.contains('.')) return text
        val allocatedSet =
            if (existingPlaceholders.isEmpty()) emptySet()
            else existingPlaceholders.mapTo(HashSet(existingPlaceholders.size)) { it.token }
        val blockedRanges =
            if (allocatedSet.isEmpty()) emptyList()
            else
                EXISTING_TOKEN_REGEX.findAll(text)
                    .filter { it.value in allocatedSet }
                    .map { it.range }
                    .toList()
        val domainRanges = scanBareDomainRanges(text, blockedRanges)
        if (domainRanges.isEmpty()) return text
        val out = StringBuilder(text.length)
        var cursor = 0
        for (range in domainRanges) {
            out.append(text, cursor, range.first)
            out.append(allocate("VURL", text.substring(range.first, range.last + 1)))
            cursor = range.last + 1
        }
        out.append(text, cursor, text.length)
        return out.toString()
    }

    private fun advanceBlockedCursor(blockedRanges: List<IntRange>, cursor: Int, pos: Int): Int {
        var idx = cursor
        while (idx < blockedRanges.size && blockedRanges[idx].last < pos) idx++
        return idx
    }

    private fun overlapsBlockedRange(
        blockedRanges: List<IntRange>,
        cursor: Int,
        start: Int,
        endExclusive: Int,
    ): Boolean {
        val idx = advanceBlockedCursor(blockedRanges, cursor, start)
        return idx < blockedRanges.size && blockedRanges[idx].first < endExclusive
    }

    private fun scanBareDomainPathEnd(
        text: String,
        hostEnd: Int,
        blockedRanges: List<IntRange>,
        blockCursor: Int,
    ): Int {
        val n = text.length
        if (hostEnd >= n || text[hostEnd] != '/') return hostEnd
        var rawEnd = hostEnd
        var bIdx = advanceBlockedCursor(blockedRanges, blockCursor, hostEnd)
        var hitBlocked = false
        while (rawEnd < n && isUrlPathChar(text[rawEnd])) {
            bIdx = advanceBlockedCursor(blockedRanges, bIdx, rawEnd)
            if (bIdx < blockedRanges.size && rawEnd >= blockedRanges[bIdx].first) {
                hitBlocked = true
                break
            }
            rawEnd++
        }
        if (hitBlocked && rawEnd > hostEnd && text[rawEnd - 1] == '/') {
            rawEnd--
        }
        return rawEnd
    }

    private fun scanBareDomainRanges(
        text: String,
        blockedRanges: List<IntRange>,
    ): List<IntRange> {
        if (!text.contains('.')) return emptyList()
        val n = text.length
        val ranges = ArrayList<IntRange>()
        var i = 0
        var bIdx = 0
        while (i < n) {
            bIdx = advanceBlockedCursor(blockedRanges, bIdx, i)
            if (bIdx < blockedRanges.size && i in blockedRanges[bIdx]) {
                i = blockedRanges[bIdx].last + 1
                continue
            }
            val ch = text[i]
            if (!isAsciiAlnum(ch) || isBlockedDomainLeftBoundary(text, i)) {
                i++
                continue
            }
            val scan = scanBareDomainHost(text, i)
            val isDomain =
                scan.valid &&
                    scan.labelCount >= 2 &&
                    !overlapsBlockedRange(blockedRanges, bIdx, i, scan.hostEnd) &&
                    isValidDomainRightBoundary(text, scan.hostEnd) &&
                    isValidBareDomainTld(
                        text,
                        i,
                        scan.hostEnd,
                        scan.lastLabelStart,
                        scan.lastLabelEnd,
                    )
            if (isDomain) {
                val rawEnd = scanBareDomainPathEnd(text, scan.hostEnd, blockedRanges, bIdx)
                val (domain, _) = splitTrailingUrlPunctuation(text.substring(i, rawEnd))
                if (domain.isNotEmpty()) {
                    ranges += i until (i + domain.length)
                }
                i = rawEnd
            } else {
                i = scan.hostEnd
            }
        }
        return ranges
    }

    private fun isValidBareDomainTld(
        text: String,
        hostStart: Int,
        hostEnd: Int,
        tldStart: Int,
        tldEnd: Int,
    ): Boolean {
        val len = tldEnd - tldStart
        if (len !in 2..3) return false
        var hasUpper = false
        var hasLower = false
        for (k in tldStart until tldEnd) {
            val c = text[k]
            when {
                c in 'a'..'z' -> hasLower = true
                c in 'A'..'Z' -> hasUpper = true
                else -> return false
            }
        }
        if (hasUpper && hasLower) return false
        val tldLower = text.substring(tldStart, tldEnd).lowercase(java.util.Locale.ROOT)
        if (tldLower !in BARE_DOMAIN_TLDS) return false
        if (hasUpper) {
            for (k in hostStart until hostEnd) {
                if (text[k] in 'a'..'z') return false
            }
        }
        return true
    }

    private fun isAsciiAlnum(ch: Char): Boolean = ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9'

    private fun isBlockedDomainLeftBoundary(text: String, start: Int): Boolean {
        if (start <= 0) return false
        val prev = text[start - 1]
        if (
            isAsciiAlnum(prev) ||
                prev == '_' ||
                prev == '@' ||
                prev == '.' ||
                prev == '/' ||
                prev == '-'
        ) {
            return true
        }
        val prevCp = text.codePointBefore(start)
        if (isCombiningMark(prevCp)) return true
        return Character.isLetterOrDigit(prevCp) && !isSpacelessScript(prevCp)
    }

    private fun isUrlPathChar(ch: Char): Boolean {
        val code = ch.code
        return code == 0x21 ||
            code in 0x23..0x26 ||
            code in 0x28..0x3B ||
            code == 0x3D ||
            code in 0x3F..0x7E
    }
}
