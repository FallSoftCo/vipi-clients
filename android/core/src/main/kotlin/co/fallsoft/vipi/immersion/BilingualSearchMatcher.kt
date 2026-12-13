package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.Locale

/**
 * Pure JVM diacritic- and case-insensitive bilingual search matcher.
 *
 * Normalizes Latin combining accents (e.g. `café` -> `cafe`, `mañana` -> `manana`) and Arabic
 * harakat/tashkeel while preserving CJK/kana/Hangul distinctions (e.g. Japanese dakuten `が` vs
 * `か`), matching queries seamlessly against original text and local cached immersion/reading text.
 */
object BilingualSearchMatcher {
    private val whitespaceRegex = Regex("\\s+")

    fun normalize(text: String): String {
        if (text.isEmpty()) return ""
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val filtered =
            StringBuilder(decomposed.length).apply {
                var offset = 0
                while (offset < decomposed.length) {
                    val cp = decomposed.codePointAt(offset)
                    offset += Character.charCount(cp)
                    if (isStrippedSearchMark(cp)) continue
                    appendCodePoint(cp)
                }
            }
        return Normalizer.normalize(filtered.toString(), Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .trim()
            .replace(whitespaceRegex, " ")
    }

    fun matches(query: String, vararg candidates: String?): Boolean =
        matches(query, candidates.asIterable())

    fun matches(query: String, candidates: Iterable<String?>): Boolean {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return true
        val normalizedCandidates = candidates.mapNotNull { candidate ->
            candidate?.let(::normalize)?.takeIf { it.isNotEmpty() }
        }
        if (normalizedCandidates.isEmpty()) return false
        if (normalizedCandidates.any { it.contains(normalizedQuery) }) return true
        val terms = normalizedQuery.split(' ').filter { it.isNotEmpty() }
        return terms.size > 1 &&
            terms.all { term -> normalizedCandidates.any { it.contains(term) } }
    }

    private fun isStrippedSearchMark(cp: Int): Boolean =
        cp in 0x0300..0x036F || // Combining Diacritical Marks (Latin/Greek/Cyrillic accents)
            cp in 0x064B..0x065F || // Arabic tashkeel / harakat
            cp == 0x0670 || // Arabic superscript alef
            cp in 0x0591..0x05C7 // Hebrew cantillation / niqqud
}
