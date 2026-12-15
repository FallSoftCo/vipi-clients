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

    private val LATIN_ACCENT_LANGUAGES = setOf("es", "fr", "de", "it", "pt", "en")
    private val ARABIC_SINGLE_PROCLITICS =
        charArrayOf('\u0648', '\u0628', '\u0644', '\u0641', '\u0643')
    private val SWAHILI_SUBJECT_PREFIXES = listOf("ni", "tu", "wa", "u", "a", "m")
    private val SWAHILI_TAM_MARKERS = listOf("na", "li", "ta", "me")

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
     * Returns ordered, deduplicated canonical lookup candidates (exact canonical key first,
     * followed by language-specific fallback candidates).
     */
    fun lookupCandidates(text: String, language: String): List<String> {
        val baseLang = canonicalizeLanguage(language)
        val primary = normalize(text, baseLang)
        if (primary.isEmpty()) return emptyList()

        val result = ArrayList<String>(4)
        fun addUnique(candidate: String) {
            if (candidate.isNotEmpty() && candidate !in result) {
                result.add(candidate)
            }
        }

        addUnique(primary)
        when {
            baseLang == "ar" -> {
                fun addWithTaMarbuta(value: String) {
                    addUnique(value)
                    if ('\u0629' in value) {
                        addUnique(value.replace('\u0629', '\u0647'))
                    }
                }
                addWithTaMarbuta(primary)
                if (' ' !in primary) {
                    if (primary.startsWith("ال") && primary.length >= 4) {
                        addWithTaMarbuta(primary.substring(2))
                    }
                    for (proclitic in ARABIC_SINGLE_PROCLITICS) {
                        if (primary[0] == proclitic && primary.length >= 4) {
                            val rest = primary.substring(1)
                            addWithTaMarbuta(rest)
                            if (rest.startsWith("ال") && rest.length >= 4) {
                                addWithTaMarbuta(rest.substring(2))
                            }
                            break
                        }
                    }
                }
            }
            baseLang == "sw" -> {
                if (' ' !in primary && primary.length >= 5) {
                    for (subject in SWAHILI_SUBJECT_PREFIXES) {
                        if (primary.startsWith(subject)) {
                            val afterSubject = primary.substring(subject.length)
                            for (tam in SWAHILI_TAM_MARKERS) {
                                if (afterSubject.startsWith(tam)) {
                                    val stem = afterSubject.substring(tam.length)
                                    if (stem.length >= 2) {
                                        addUnique(stem)
                                        if (!stem.startsWith("ku") && !stem.startsWith("kw")) {
                                            addUnique("ku$stem")
                                        }
                                    }
                                    break
                                }
                            }
                            break
                        }
                    }
                }
            }
            baseLang in LATIN_ACCENT_LANGUAGES -> {
                addUnique(stripLatinAccents(primary))
            }
        }
        return result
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
                cp == '-'.code || isWordContinuationCodePoint(cp) -> sb.appendCodePoint(cp)
            }
            i += len
        }
        val trimmed = sb.toString().trim('\'', '-')
        return if (baseLang == "ar") normalizeArabicCore(trimmed) else trimmed
    }

    private fun normalizeArabicCore(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val code = ch.code
            if (code in 0x064B..0x065F || code == 0x0670 || code == 0x0640) {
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

    private fun stripLatinAccents(text: String): String {
        val nfd = Normalizer.normalize(text, Normalizer.Form.NFD)
        val sb = StringBuilder(nfd.length)
        for (ch in nfd) {
            val code = ch.code
            if (code !in 0x0300..0x036F) {
                sb.append(ch)
            }
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC)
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

    private fun isApostrophe(cp: Int): Boolean = cp == '\''.code || cp == 0x2019 || cp == 0x02BC

    private fun isInternalJoiner(cp: Int): Boolean = isApostrophe(cp) || cp == '-'.code

    private fun isOpeningPunct(cp: Int): Boolean =
        cp <= 0xFFFF && OPENING_PUNCT.indexOf(cp.toChar()) >= 0
}
