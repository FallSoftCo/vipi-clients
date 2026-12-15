package co.fallsoft.vipi.pronunciation

import java.text.Normalizer
import java.util.Locale

/**
 * Exact UTF-16 word span produced by [PronunciationTextNormalizer.tokenize].
 *
 * [startUtf16] is inclusive and [endUtf16] is exclusive, matching JVM/Swift UTF-16 code units.
 */
data class PronunciationWordSpan(
    val token: String,
    val startUtf16: Int,
    val endUtf16: Int,
    val canonicalKey: String,
    val punctuationAfter: String,
    val pauseNormalMs: Int,
    val pauseSlowMs: Int,
) {
    val utf16Range: IntRange
        get() = startUtf16 until endUtf16
}

/**
 * Deterministic cross-platform text normalizer, candidate generator, and word tokenizer shared
 * identically between Kotlin (`:core`) and Swift (`VipiCore`).
 */
object PronunciationTextNormalizer {
    const val STANDARD_GAP_NORMAL_MS = 65
    const val STANDARD_GAP_SLOW_MS = 180
    const val CLAUSE_PAUSE_NORMAL_MS = 140
    const val CLAUSE_PAUSE_SLOW_MS = 240
    const val SENTENCE_PAUSE_NORMAL_MS = 260
    const val SENTENCE_PAUSE_SLOW_MS = 380

    private const val CLAUSE_PUNCT = ",;:،؛、，：；"
    private const val SENTENCE_END_PUNCT = ".?!؟。？！…"
    private const val OPENING_PUNCT = "([{¿¡«“‘「『【"

    /** Extracts the canonical lowercase primary language subtag (e.g. `"es-MX"` -> `"es"`). */
    fun canonicalizeLanguage(language: String): String {
        val cleaned = language.trim().lowercase(Locale.ROOT).replace('_', '-')
        if (cleaned.isEmpty()) return ""
        val dash = cleaned.indexOf('-')
        return if (dash >= 0) cleaned.substring(0, dash) else cleaned
    }

    /** Returns the punctuation-sensitive inter-word pause duration in milliseconds. */
    fun pauseDurationMs(punctuationAfter: String, slow: Boolean): Int {
        for (ch in punctuationAfter) {
            if (ch in SENTENCE_END_PUNCT) {
                return if (slow) SENTENCE_PAUSE_SLOW_MS else SENTENCE_PAUSE_NORMAL_MS
            }
        }
        for (ch in punctuationAfter) {
            if (ch in CLAUSE_PUNCT) {
                return if (slow) CLAUSE_PAUSE_SLOW_MS else CLAUSE_PAUSE_NORMAL_MS
            }
        }
        return if (slow) STANDARD_GAP_SLOW_MS else STANDARD_GAP_NORMAL_MS
    }

    /** Normalizes a single word or multi-word phrase into its canonical lookup key. */
    fun normalize(text: String, language: String): String {
        val spans = tokenize(text, language)
        if (spans.isEmpty()) return ""
        val sb = StringBuilder()
        for (span in spans) {
            if (span.canonicalKey.isEmpty()) continue
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(span.canonicalKey)
        }
        return sb.toString()
    }

    /**
     * Returns ordered, phonetically faithful canonical lookup candidates.
     *
     * Never performs meaning- or pronunciation-changing degradation (never strips Latin diacritics,
     * Swahili verbal prefixes, or Arabic `"ال"` / proclitics). Only orthographically invariant
     * normalization (NFKC/NFC, case folding, punctuation/variation-selector trimming, curly
     * apostrophe/hyphen unification, and optional Arabic `tashkeel`/tatweel removal) is applied so
     * Vipi never pronounces a different word (e.g. `"año"` never falls back to `"ano"`).
     */
    fun lookupCandidates(text: String, language: String): List<String> {
        val baseLang = canonicalizeLanguage(language)
        val primary = normalize(text, baseLang)
        if (primary.isEmpty()) return emptyList()
        return listOf(primary)
    }

    /**
     * Safe sequential fallback splitter for word-stitching when an exact compound/elided token
     * misses the pack.
     *
     * Callers MUST always try the exact token first (e.g. `"l'eau"`, `"d'accord"`, `"c'est"`,
     * `"rendez-vous"`). Only on exact miss may they fall back to these ordered spoken parts:
     * - Hyphenated compounds (`"rendez-vous"` -> `["rendez", "vous"]`) across any language.
     * - Explicit French/Italian/Catalan apostrophe elisions (`l'`, `d'`, `j'`, `n'`, `s'`, `t'`,
     *   `c'`, `m'`, `qu'`) expanded into their ordered spoken clitic + stem (NEVER dropping the
     *   prefix!).
     *
     * Returns an empty list if [token] is not a supported compound/elision (e.g. English `"don't"`,
     * Swahili `"ng'ombe"`, French `"aujourd'hui"`).
     */
    fun splitCompoundFallback(token: String, language: String): List<String> {
        val baseLang = canonicalizeLanguage(language)
        val canonical = normalize(token, baseLang)
        if (canonical.isEmpty() || ' ' in canonical) return emptyList()

        if ('-' in canonical) {
            val parts = canonical.split('-').filter { it.isNotEmpty() }
            return if (parts.size >= 2) parts else emptyList()
        }

        if (baseLang != "fr" && baseLang != "it" && baseLang != "ca") return emptyList()
        val aposIdx = canonical.indexOf('\'')
        if (aposIdx <= 0 || aposIdx + 1 >= canonical.length) return emptyList()
        val rest = canonical.substring(aposIdx + 1)
        if ('\'' in rest) return emptyList()

        val prefix = canonical.substring(0, aposIdx + 1)
        val expanded =
            when (baseLang) {
                "fr" ->
                    when (prefix) {
                        "l'" -> "le"
                        "d'" -> "de"
                        "j'" -> "je"
                        "n'" -> "ne"
                        "s'" -> if (rest == "il" || rest == "ils") "si" else "se"
                        "t'" -> "te"
                        "c'" -> "ce"
                        "m'" -> "me"
                        "qu'" -> "que"
                        else -> null
                    }
                "it" ->
                    when (prefix) {
                        "l'" -> "la"
                        "d'" -> "di"
                        "c'" -> "ci"
                        "s'" -> "si"
                        "t'" -> "ti"
                        "m'" -> "mi"
                        "n'" -> "ne"
                        else -> null
                    }
                "ca" ->
                    when (prefix) {
                        "l'" -> "el"
                        "d'" -> "de"
                        "m'" -> "me"
                        "t'" -> "te"
                        "s'" -> "se"
                        "n'" -> "ne"
                        else -> null
                    }
                else -> null
            } ?: return emptyList()
        return listOf(expanded, rest)
    }

    /**
     * Tokenizes [text] into exact UTF-16 word spans with canonical keys, trailing punctuation, and
     * normal/slow pause durations.
     */
    fun tokenize(text: String, language: String): List<PronunciationWordSpan> {
        val baseLang = canonicalizeLanguage(language)
        val n = text.length
        val rawRanges = ArrayList<IntArray>()

        var i = 0
        while (i < n) {
            val cp = text.codePointAt(i)
            val cpLen = Character.charCount(cp)
            if (isWordStartCodePoint(cp)) {
                val start = i
                i += cpLen
                while (i < n) {
                    val nextCp = text.codePointAt(i)
                    val nextLen = Character.charCount(nextCp)
                    if (isWordContinuationCodePoint(nextCp)) {
                        i += nextLen
                    } else if (
                        isInternalJoiner(nextCp) &&
                            i + nextLen < n &&
                            isWordStartCodePoint(text.codePointAt(i + nextLen))
                    ) {
                        i += nextLen
                    } else {
                        break
                    }
                }
                rawRanges.add(intArrayOf(start, i))
            } else {
                i += cpLen
            }
        }

        if (rawRanges.isEmpty()) return emptyList()

        val spans = ArrayList<PronunciationWordSpan>(rawRanges.size)
        for (idx in rawRanges.indices) {
            val start = rawRanges[idx][0]
            val end = rawRanges[idx][1]
            val nextStart = if (idx + 1 < rawRanges.size) rawRanges[idx + 1][0] else n
            val punctBuilder = StringBuilder()
            var g = end
            while (g < nextStart) {
                val gCp = text.codePointAt(g)
                val gLen = Character.charCount(gCp)
                if (
                    !isWhitespaceCodePoint(gCp) &&
                        !isWordContinuationCodePoint(gCp) &&
                        !isVariationSelector(gCp) &&
                        !isOpeningPunct(gCp)
                ) {
                    punctBuilder.appendCodePoint(gCp)
                }
                g += gLen
            }
            val token = text.substring(start, end)
            val canonical = normalizeSingleToken(token, baseLang)
            val punctAfter = punctBuilder.toString()
            spans.add(
                PronunciationWordSpan(
                    token = token,
                    startUtf16 = start,
                    endUtf16 = end,
                    canonicalKey = canonical,
                    punctuationAfter = punctAfter,
                    pauseNormalMs = pauseDurationMs(punctAfter, slow = false),
                    pauseSlowMs = pauseDurationMs(punctAfter, slow = true),
                )
            )
        }
        return spans
    }

    private fun normalizeSingleToken(token: String, baseLang: String): String {
        val nfkc = Normalizer.normalize(token, Normalizer.Form.NFKC)
        val lowered = nfkc.lowercase(Locale.ROOT)
        val sb = StringBuilder(lowered.length)
        var i = 0
        while (i < lowered.length) {
            val cp = lowered.codePointAt(i)
            val len = Character.charCount(cp)
            when {
                isApostrophe(cp) -> sb.append('\'')
                isHyphen(cp) -> sb.append('-')
                isWordContinuationCodePoint(cp) -> sb.appendCodePoint(cp)
            }
            i += len
        }
        val trimmed = sb.toString().trim('\'', '-')
        val normalized = if (baseLang == "ar") normalizeArabicCore(trimmed) else trimmed
        return Normalizer.normalize(normalized, Normalizer.Form.NFC)
    }

    private fun normalizeArabicCore(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val code = ch.code
            if (
                code in 0x0610..0x061A ||
                    code in 0x064B..0x065F ||
                    code in 0x06D6..0x06ED ||
                    code == 0x0670 ||
                    code == 0x0640
            ) {
                continue
            }
            when (ch) {
                '\u0623',
                '\u0625',
                '\u0622',
                '\u0671' -> sb.append('\u0627')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun isVariationSelector(cp: Int): Boolean =
        cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF

    private fun isWordStartCodePoint(cp: Int): Boolean =
        when (Character.getType(cp).toByte()) {
            Character.UPPERCASE_LETTER,
            Character.LOWERCASE_LETTER,
            Character.TITLECASE_LETTER,
            Character.MODIFIER_LETTER,
            Character.OTHER_LETTER,
            Character.DECIMAL_DIGIT_NUMBER -> true
            else -> false
        }

    private fun isWordContinuationCodePoint(cp: Int): Boolean {
        if (isVariationSelector(cp)) return false
        if (isWordStartCodePoint(cp)) return true
        return when (Character.getType(cp).toByte()) {
            Character.NON_SPACING_MARK,
            Character.COMBINING_SPACING_MARK -> true
            else -> false
        }
    }

    private fun isWhitespaceCodePoint(cp: Int): Boolean {
        if (
            cp == ' '.code ||
                cp == '\t'.code ||
                cp == '\n'.code ||
                cp == '\r'.code ||
                cp == 0x0B ||
                cp == 0x0C
        ) {
            return true
        }
        return when (Character.getType(cp).toByte()) {
            Character.SPACE_SEPARATOR,
            Character.LINE_SEPARATOR,
            Character.PARAGRAPH_SEPARATOR -> true
            else -> false
        }
    }

    private fun isApostrophe(cp: Int): Boolean =
        cp == '\''.code ||
            cp == 0x2019 ||
            cp == 0x02BC ||
            cp == 0x2018 ||
            cp == 0x02B9 ||
            cp == '`'.code

    private fun isHyphen(cp: Int): Boolean = cp == '-'.code || cp == 0x2010 || cp == 0x2011

    private fun isInternalJoiner(cp: Int): Boolean = isApostrophe(cp) || isHyphen(cp)

    private fun isOpeningPunct(cp: Int): Boolean =
        cp <= 0xFFFF && OPENING_PUNCT.indexOf(cp.toChar()) >= 0
}
