package co.fallsoft.vipi.immersion

import android.icu.text.BreakIterator
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.PronunciationWordSpan
import java.util.Locale

/**
 * Android-aware word tokenizer for the Native Human Pronunciation Engine.
 *
 * - For spaced languages, delegates directly to `:core`'s canonical
 *   [PronunciationTextNormalizer.tokenize].
 * - For unspaced scripts (`ja`, `zh`, `th`), segments sentences into real words using Android's
 *   built-in ICU dictionary [BreakIterator.getWordInstance], filtering out punctuation and
 *   whitespace while preserving exact UTF-16 ranges, trailing punctuation, and pause durations.
 */
internal object PronunciationWordTokenizer {
    private val UNSPACED_SCRIPT_LANGUAGES = setOf("ja", "zh", "th")
    private const val OPENING_PUNCT = "([{¿¡«“‘「『【（《〈"

    fun isUnspacedScriptLanguage(language: String): Boolean =
        PronunciationTextNormalizer.canonicalizeLanguage(language) in UNSPACED_SCRIPT_LANGUAGES

    fun tokenize(
        text: String,
        language: String,
        wordRangeSplitter: ((String, String) -> List<IntRange>)? = null,
    ): List<PronunciationWordSpan> {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (text.isBlank()) return emptyList()
        if (baseLang !in UNSPACED_SCRIPT_LANGUAGES) {
            return PronunciationTextNormalizer.tokenize(text, baseLang)
        }
        val rawRanges =
            (wordRangeSplitter?.invoke(text, baseLang) ?: segmentWithBreakIterator(text, baseLang))
                .filter { !it.isEmpty() && it.first >= 0 && it.last < text.length }
                .sortedBy { it.first }
        if (rawRanges.isEmpty()) return emptyList()

        val spans = ArrayList<PronunciationWordSpan>(rawRanges.size)
        val n = text.length
        for (idx in rawRanges.indices) {
            val start = rawRanges[idx].first
            val end = rawRanges[idx].last + 1
            val token = text.substring(start, end)
            val canonical = PronunciationTextNormalizer.normalize(token, baseLang)
            if (canonical.isEmpty()) continue
            val nextStart = if (idx + 1 < rawRanges.size) rawRanges[idx + 1].first else n
            val punctBuilder = StringBuilder()
            var g = end
            while (g < nextStart) {
                val gCp = text.codePointAt(g)
                val gLen = Character.charCount(gCp)
                if (
                    !isWhitespace(gCp) &&
                        !isWordChar(gCp) &&
                        !isVariationSelector(gCp) &&
                        !isOpeningPunct(gCp)
                ) {
                    punctBuilder.appendCodePoint(gCp)
                }
                g += gLen
            }
            val punctAfter = punctBuilder.toString()
            spans.add(
                PronunciationWordSpan(
                    token = token,
                    startUtf16 = start,
                    endUtf16 = end,
                    canonicalKey = canonical,
                    punctuationAfter = punctAfter,
                    pauseNormalMs =
                        PronunciationTextNormalizer.pauseDurationMs(punctAfter, slow = false),
                    pauseSlowMs =
                        PronunciationTextNormalizer.pauseDurationMs(punctAfter, slow = true),
                )
            )
        }
        return spans
    }

    private fun segmentWithBreakIterator(text: String, baseLang: String): List<IntRange> {
        val locale = Locale.forLanguageTag(baseLang)
        val icu =
            try {
                BreakIterator.getWordInstance(locale)
            } catch (_: RuntimeException) {
                null
            }
        if (icu != null) {
            icu.setText(text)
            return collectWordRanges(
                text = text,
                first = icu::first,
                next = icu::next,
                done = BreakIterator.DONE,
            )
        }
        val jvm = java.text.BreakIterator.getWordInstance(locale)
        jvm.setText(text)
        return collectWordRanges(
            text = text,
            first = jvm::first,
            next = jvm::next,
            done = java.text.BreakIterator.DONE,
        )
    }

    private inline fun collectWordRanges(
        text: String,
        first: () -> Int,
        next: () -> Int,
        done: Int,
    ): List<IntRange> {
        val result = ArrayList<IntRange>()
        var start = first()
        var end = next()
        while (end != done) {
            if (end > start && containsWordCodePoint(text, start, end)) {
                result.add(start until end)
            }
            start = end
            end = next()
        }
        return result
    }

    private fun containsWordCodePoint(text: String, start: Int, end: Int): Boolean {
        var i = start
        while (i < end) {
            val cp = text.codePointAt(i)
            if (isWordChar(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun isWordChar(cp: Int): Boolean =
        when (Character.getType(cp).toByte()) {
            Character.UPPERCASE_LETTER,
            Character.LOWERCASE_LETTER,
            Character.TITLECASE_LETTER,
            Character.MODIFIER_LETTER,
            Character.OTHER_LETTER,
            Character.DECIMAL_DIGIT_NUMBER -> true
            else -> false
        }

    private fun isWhitespace(cp: Int): Boolean {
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

    private fun isVariationSelector(cp: Int): Boolean =
        cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF

    private fun isOpeningPunct(cp: Int): Boolean =
        cp <= 0xFFFF && OPENING_PUNCT.indexOf(cp.toChar()) >= 0
}
