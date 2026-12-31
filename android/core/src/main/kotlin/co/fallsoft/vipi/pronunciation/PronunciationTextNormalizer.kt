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
    const val MIN_STUDIO_PHRASE_WORDS = 2
    const val MAX_STUDIO_PHRASE_WORDS = 6

    private const val CLAUSE_PUNCT = ",;:،؛、，：；"
    private const val SENTENCE_END_PUNCT = ".?!؟。？！…"
    private const val OPENING_PUNCT = "([{¿¡«“‘「『【"

    // Full ISO-639-1 / ISO-639-2(B/T) / ISO-639-3 / deprecated / dialect aliases -> canonical Vipi
    // language code, aligned identically with Python `normalizer.py` & Swift `VipiCore` (F-P2-1).
    private val LANGUAGE_ALIASES: Map<String, String> =
        mapOf(
            // Core 11
            "eng" to "en",
            "spa" to "es",
            "fra" to "fr",
            "fre" to "fr",
            "deu" to "de",
            "ger" to "de",
            "ita" to "it",
            "por" to "pt",
            "jpn" to "ja",
            "kor" to "ko",
            "zho" to "zh",
            "chi" to "zh",
            "cmn" to "zh",
            "yue" to "zh",
            "wuu" to "zh",
            "ara" to "ar",
            "arb" to "ar",
            "arz" to "ar",
            "arq" to "ar",
            "ary" to "ar",
            "apc" to "ar",
            "ars" to "ar",
            "acm" to "ar",
            "acw" to "ar",
            "ajp" to "ar",
            "swa" to "sw",
            "swh" to "sw",
            "swc" to "sw",
            // Additional ML Kit + Bergamot languages
            "afr" to "af",
            "bel" to "be",
            "bul" to "bg",
            "ben" to "bn",
            "cat" to "ca",
            "ces" to "cs",
            "cze" to "cs",
            "cym" to "cy",
            "wel" to "cy",
            "dan" to "da",
            "ell" to "el",
            "gre" to "el",
            "epo" to "eo",
            "est" to "et",
            "ekk" to "et",
            "fas" to "fa",
            "pes" to "fa",
            "per" to "fa",
            "prs" to "fa",
            "fin" to "fi",
            "gle" to "ga",
            "glg" to "gl",
            "guj" to "gu",
            "heb" to "he",
            "iw" to "he",
            "hin" to "hi",
            "hrv" to "hr",
            "hat" to "ht",
            "hun" to "hu",
            "ind" to "id",
            "in" to "id",
            "isl" to "is",
            "ice" to "is",
            "kat" to "ka",
            "geo" to "ka",
            "kan" to "kn",
            "lit" to "lt",
            "lav" to "lv",
            "lvs" to "lv",
            "mkd" to "mk",
            "mac" to "mk",
            "mar" to "mr",
            "msa" to "ms",
            "zsm" to "ms",
            "zlm" to "ms",
            "may" to "ms",
            "mlt" to "mt",
            "nld" to "nl",
            "dut" to "nl",
            "nor" to "no",
            "nob" to "no",
            "nno" to "no",
            "nb" to "no",
            "nn" to "no",
            "pol" to "pl",
            "ron" to "ro",
            "rum" to "ro",
            "mo" to "ro",
            "mol" to "ro",
            "rus" to "ru",
            "slk" to "sk",
            "slo" to "sk",
            "slv" to "sl",
            "sqi" to "sq",
            "alb" to "sq",
            "als" to "sq",
            "aln" to "sq",
            "swe" to "sv",
            "tam" to "ta",
            "tel" to "te",
            "tha" to "th",
            "tgl" to "tl",
            "fil" to "tl",
            "tur" to "tr",
            "ukr" to "uk",
            "urd" to "ur",
            "vie" to "vi",
            "aze" to "az",
            "azj" to "az",
            "azb" to "az",
            "bos" to "bs",
            "eus" to "eu",
            "baq" to "eu",
            "mal" to "ml",
            "srp" to "sr",
            "uig" to "ug",
        )

    private val TURKIC_LANGUAGES = setOf("tr", "az")
    private val CYRILLIC_SLAVIC_LANGUAGES = setOf("ru", "uk", "be", "bg", "sr", "mk")
    private val PERSIAN_URDU_LANGUAGES = setOf("fa", "ur")
    private val INDIC_JOINER_LANGUAGES =
        setOf("ml", "hi", "bn", "ta", "te", "kn", "mr", "gu", "pa", "si")
    private val INDIC_VIRAMAS =
        setOf(
            0x094D, // Devanagari
            0x09CD, // Bengali
            0x0A4D, // Gurmukhi
            0x0ACD, // Gujarati
            0x0B4D, // Oriya
            0x0BCD, // Tamil
            0x0C4D, // Telugu
            0x0CCD, // Kannada
            0x0D4D, // Malayalam
            0x0DCA, // Sinhala
        )

    /** Extracts the canonical lowercase primary language subtag (e.g. `"es-MX"` -> `"es"`). */
    fun canonicalizeLanguage(language: String): String {
        val cleaned = language.trim().lowercase(Locale.ROOT).replace('_', '-')
        if (cleaned.isEmpty()) return ""
        val dash = cleaned.indexOf('-')
        val primary = if (dash >= 0) cleaned.substring(0, dash) else cleaned
        return LANGUAGE_ALIASES[primary] ?: primary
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

    /** Returns `true` iff [wordCount] falls inside the `studio-phrases-v1` `2..6` word window. */
    fun isStudioPhraseWordCount(wordCount: Int): Boolean =
        wordCount in MIN_STUDIO_PHRASE_WORDS..MAX_STUDIO_PHRASE_WORDS

    /**
     * Returns `true` iff [text] tokenizes to an everyday `2..6` word phrase eligible for
     * `studio-phrases-v1/` lookup (strictly excluding single-word taps and long sentences).
     */
    fun isEligibleStudioPhrase(text: String, language: String): Boolean {
        val baseLang = canonicalizeLanguage(language)
        if (baseLang.isEmpty()) return false
        val count = tokenize(text, baseLang).count { it.canonicalKey.isNotEmpty() }
        return isStudioPhraseWordCount(count)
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
                    } else if (nextCp == 0x200C && baseLang in PERSIAN_URDU_LANGUAGES) {
                        var j = i
                        while (j < n && text[j] == '\u200C') {
                            j += 1
                        }
                        if (j < n && isWordStartCodePoint(text.codePointAt(j))) {
                            i = j
                        } else {
                            break
                        }
                    } else if (
                        (nextCp == 0x200C || nextCp == 0x200D) && baseLang in INDIC_JOINER_LANGUAGES
                    ) {
                        var j = i
                        while (j < n && (text[j] == '\u200C' || text[j] == '\u200D')) {
                            j += 1
                        }
                        if (j < n && isWordStartCodePoint(text.codePointAt(j))) {
                            i = j
                        } else if (
                            nextCp == 0x200D &&
                                i > start &&
                                Character.codePointBefore(text, i) in INDIC_VIRAMAS
                        ) {
                            // Preserve Indic chillu virama + trailing ZWJ (e.g. Malayalam
                            // "അവന്\u200d").
                            i += nextLen
                        } else {
                            break
                        }
                    } else if (
                        isInternalJoinerForLanguage(nextCp, baseLang) &&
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
                        gCp != 0x200C &&
                        gCp != 0x200D &&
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
        val lowered =
            if (baseLang in TURKIC_LANGUAGES) {
                lowercaseTurkic(nfkc)
            } else {
                nfkc.lowercase(Locale.ROOT)
            }
        val allowZwnj = baseLang in PERSIAN_URDU_LANGUAGES || baseLang in INDIC_JOINER_LANGUAGES
        val allowZwj = baseLang in INDIC_JOINER_LANGUAGES
        val allowHebrewPunct = baseLang == "he"
        val sb = StringBuilder(lowered.length)
        var i = 0
        while (i < lowered.length) {
            val cp = lowered.codePointAt(i)
            val len = Character.charCount(cp)
            when {
                isApostrophe(cp) -> sb.append('\'')
                isHyphen(cp) -> sb.append('-')
                allowHebrewPunct && (cp == 0x05F3 || cp == 0x05F4) -> sb.appendCodePoint(cp)
                allowZwnj && cp == 0x200C -> sb.append('\u200C')
                allowZwj && cp == 0x200D -> sb.append('\u200D')
                baseLang == "el" && (cp == 0x03F9 || cp == 0x03F2) -> sb.append('\u03C3')
                isWordContinuationCodePoint(cp) -> sb.appendCodePoint(cp)
            }
            i += len
        }
        val trimmed = trimTokenEdges(sb.toString(), baseLang)
        val langNormalized =
            when {
                baseLang == "ar" -> normalizeArabicCore(trimmed)
                baseLang == "el" -> normalizeGreekFinalSigma(trimmed)
                baseLang == "he" -> normalizeHebrewCore(trimmed)
                baseLang in CYRILLIC_SLAVIC_LANGUAGES -> normalizeCyrillicStress(trimmed)
                baseLang in PERSIAN_URDU_LANGUAGES -> normalizePersianUrduCore(trimmed)
                else -> trimmed
            }
        return Normalizer.normalize(trimTokenEdges(langNormalized, baseLang), Normalizer.Form.NFC)
    }

    /**
     * Deterministic Turkic (`tr`, `az`) case-folding (F-P0-2): maps `İ` (`\u0130`) -> `i` and `I`
     * (`\u0049`) -> `ı` (`\u0131`) BEFORE lowercasing, then strips combining dot above (`\u0307`)
     * immediately following `'i'`.
     */
    private fun lowercaseTurkic(text: String): String {
        val pre = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '\u0130' -> pre.append('i')
                'I' -> pre.append('\u0131')
                else -> pre.append(ch)
            }
        }
        val lowered = pre.toString().lowercase(Locale.ROOT)
        val out = StringBuilder(lowered.length)
        var prevWasLatinSmallI = false
        for (ch in lowered) {
            if (ch == '\u0307' && prevWasLatinSmallI) {
                continue
            }
            out.append(ch)
            prevWasLatinSmallI = (ch == 'i')
        }
        return out.toString()
    }

    /**
     * Greek (`el`) final sigma rule (F-P1-1): converts `σ` (`\u03C3`) at token end or before `-` /
     * non-letter when preceded by a Greek/cased letter to `ς` (`\u03C2`).
     */
    private fun normalizeGreekFinalSigma(text: String): String {
        if (text.isEmpty() || '\u03C3' !in text) return text
        val cps = ArrayList<Int>(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            cps.add(cp)
            i += Character.charCount(cp)
        }
        val sb = StringBuilder(text.length)
        for (idx in cps.indices) {
            val cp = cps[idx]
            if (cp == 0x03C3) {
                var p = idx - 1
                while (p >= 0 && isCombiningMark(cps[p])) p--
                val precededByLetter = p >= 0 && isGreekOrCasedLetter(cps[p])

                var q = idx + 1
                while (q < cps.size && isCombiningMark(cps[q])) q++
                val followedByLetter = q < cps.size && isWordStartCodePoint(cps[q])

                if (precededByLetter && !followedByLetter) {
                    sb.append('\u03C2')
                } else {
                    sb.append('\u03C3')
                }
            } else {
                sb.appendCodePoint(cp)
            }
        }
        return sb.toString()
    }

    private fun isCombiningMark(cp: Int): Boolean =
        when (Character.getType(cp).toByte()) {
            Character.NON_SPACING_MARK,
            Character.COMBINING_SPACING_MARK -> true
            else -> false
        }

    private fun isGreekOrCasedLetter(cp: Int): Boolean {
        if (cp in 0x0370..0x03FF || cp in 0x1F00..0x1FFF) {
            return isWordStartCodePoint(cp)
        }
        return when (Character.getType(cp).toByte()) {
            Character.UPPERCASE_LETTER,
            Character.LOWERCASE_LETTER,
            Character.TITLECASE_LETTER -> true
            else -> false
        }
    }

    /** Strips Hebrew niqqud & cantillation marks (`\u0591..\u05C7`); keeps `\u05F3`/`\u05F4`. */
    private fun normalizeHebrewCore(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (ch.code in 0x0591..0x05C7) continue
            sb.append(ch)
        }
        return sb.toString()
    }

    /**
     * Strips combining acute stress accent (`\u0301`) after Cyrillic characters (`\u0400..\u052F`).
     */
    private fun normalizeCyrillicStress(text: String): String {
        val sb = StringBuilder(text.length)
        var prevCp = -1
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val len = Character.charCount(cp)
            if (cp == 0x0301 && prevCp in 0x0400..0x052F) {
                i += len
                continue
            }
            sb.appendCodePoint(cp)
            prevCp = cp
            i += len
        }
        return sb.toString()
    }

    /**
     * Persian & Urdu (`fa`, `ur`) normalization: strips Arabic/Persian diacritics & tatweel, folds
     * Arabic Yeh (`\u064A`) -> Persian Yeh (`\u06CC`) and Arabic Kaf (`\u0643`) -> Persian Kaf
     * (`\u06A9`), while preserving word-internal ZWNJ (`\u200C`).
     */
    private fun normalizePersianUrduCore(text: String): String {
        val sb = StringBuilder(text.length)
        var prevWasZwnj = false
        for (ch in text) {
            val code = ch.code
            if (
                code in 0x064B..0x065F || code == 0x0670 || code in 0x06D6..0x06ED || code == 0x0640
            ) {
                continue
            }
            if (code == 0x200C) {
                if (prevWasZwnj) continue
                sb.append('\u200C')
                prevWasZwnj = true
                continue
            }
            prevWasZwnj = false
            when (ch) {
                '\u064A' -> sb.append('\u06CC')
                '\u0643' -> sb.append('\u06A9')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Strips leading/trailing apostrophes, hyphens, Hebrew geresh/gershayim, ZWNJ, and stray ZWJ.
     * For Indic languages, preserves a trailing ZWJ (`\u200D`) ONLY when immediately preceded by an
     * Indic virama (3-way parity spec for Malayalam/Indic chillu forms).
     */
    private fun trimTokenEdges(text: String, baseLang: String): String {
        if (text.isEmpty()) return ""
        var start = 0
        var end = text.length
        while (start < end) {
            val ch = text[start]
            if (
                ch == '\'' ||
                    ch == '-' ||
                    ch == '\u200C' ||
                    ch == '\u200D' ||
                    ch == '\u05F3' ||
                    ch == '\u05F4'
            ) {
                start++
            } else {
                break
            }
        }
        val preserveViramaZwj = baseLang in INDIC_JOINER_LANGUAGES
        while (end > start) {
            val ch = text[end - 1]
            when {
                ch == '\'' || ch == '-' || ch == '\u200C' || ch == '\u05F3' || ch == '\u05F4' ->
                    end--
                ch == '\u200D' -> {
                    val precededByVirama =
                        preserveViramaZwj &&
                            end - 1 > start &&
                            Character.codePointBefore(text, end - 1) in INDIC_VIRAMAS
                    if (precededByVirama) break else end--
                }
                else -> break
            }
        }
        return text.substring(start, end)
    }

    private fun isInternalJoinerForLanguage(cp: Int, baseLang: String): Boolean {
        if (isInternalJoiner(cp)) return true
        if (baseLang == "he" && (cp == 0x05F3 || cp == 0x05F4)) return true
        if (
            cp == 0x200C &&
                (baseLang in PERSIAN_URDU_LANGUAGES || baseLang in INDIC_JOINER_LANGUAGES)
        ) {
            return true
        }
        if (cp == 0x200D && baseLang in INDIC_JOINER_LANGUAGES) return true
        return false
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

    private val REGIONAL_ACCENT_LABELS: Map<String, String> =
        mapOf(
            "es-MX" to "Mexico",
            "es-AR" to "Argentina",
            "es-CO" to "Colombia",
            "es-ES" to "Spain",
            "es-419" to "Latin America",
            "ar-EG" to "Egypt",
            "ar-LB" to "Lebanon",
            "ar-MA" to "Morocco",
            "ar-SA" to "Saudi Arabia",
            "ar-001" to "Modern Standard",
            "nl-BE" to "Belgium",
            "nl-NL" to "Netherlands",
            "zh-TW" to "Taiwan",
            "zh-CN" to "China",
            "de-AT" to "Austria",
            "de-CH" to "Switzerland",
            "de-DE" to "Germany",
            "fr-CA" to "Canada",
            "fr-FR" to "France",
            "pt-PT" to "Portugal",
            "pt-BR" to "Brazil",
            "en-US" to "US",
            "en-GB" to "UK",
            "en-AU" to "Australia",
            "en-IN" to "India",
            "en-CA" to "Canada",
            "en-IE" to "Ireland",
            "en-NZ" to "New Zealand",
            "en-ZA" to "South Africa",
        )

    /**
     * Formats a BCP-47 regional accent tag (e.g. `"ar-MA"`, `"nl-BE"`, `"es-419"`) into a concise
     * human-readable regional label. Returns `null` for bare base-language tags (`"es"`).
     */
    fun formatRegionalAccentLabel(accent: String?): String? {
        val raw = accent?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parts = raw.replace('_', '-').split('-').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val lang = parts[0].lowercase(Locale.ROOT)
        val regionSubtag =
            parts.drop(1).firstOrNull { part ->
                (part.length == 2 && part.all { it in 'A'..'Z' || it in 'a'..'z' }) ||
                    (part.length == 3 && part.all { it in '0'..'9' })
            } ?: return raw
        val region = regionSubtag.uppercase(Locale.ROOT)
        val canonicalKey = "$lang-$region"
        REGIONAL_ACCENT_LABELS[canonicalKey]?.let {
            return it
        }
        if (region == "001") return "Modern Standard"
        val localized = Locale.forLanguageTag("en-$region").getDisplayCountry(Locale.ENGLISH).trim()
        return if (
            localized.isNotEmpty() &&
                !localized.equals(region, ignoreCase = true) &&
                !localized.equals("Unknown Region", ignoreCase = true)
        ) {
            localized
        } else {
            canonicalKey
        }
    }
}
