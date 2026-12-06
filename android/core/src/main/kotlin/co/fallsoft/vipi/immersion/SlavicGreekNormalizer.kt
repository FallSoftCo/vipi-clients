package co.fallsoft.vipi.immersion

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.text.Normalizer
import java.util.Locale
import java.util.zip.GZIPInputStream

data class NormalizedToken(
    val start: Int,
    val end: Int,
    val raw: String,
    val nativeForm: String,
    val confidenceMargin: Double,
    val isCodeMixLoanword: Boolean = false,
)

data class NormalizationResult(
    val language: String,
    val normalizedText: String,
    val tokens: List<NormalizedToken>,
)

/**
 * Pure JVM beam-WFST normalizer + native frequency-lexicon rescorer for Tier 1 Slavic (`ru`, `uk`,
 * `bg`, `mk`) and Greeklish (`el`) Romanized utterances.
 *
 * Strictly enforces Pedagogical Abstention: if any content token has no attested native lexicon
 * entry, normalization returns `null` rather than guessing or emitting unverified spellings.
 */
class SlavicGreekNormalizer(
    private val lexicons: Map<String, Map<String, Pair<String, Double>>>,
    private val attestedLoanwords: Set<String> = emptySet(),
) {
    private data class Rule(val src: String, val dst: String, val cost: Double)

    private data class Candidate(val nativeForm: String, val score: Double)

    fun supports(language: String): Boolean = language in supportedLanguages && language in lexicons

    fun normalizeSentence(text: String, language: String): NormalizationResult? {
        val lang = canonicalLanguageTag(language)
        val lexicon = lexicons[lang] ?: return null
        val matches = tokenRegex.findAll(text).toList()
        if (matches.isEmpty()) return null

        val out = StringBuilder(text.length)
        val normalizedTokens = mutableListOf<NormalizedToken>()
        var cursor = 0
        var alphaCount = 0
        var loanwordCount = 0

        for (match in matches) {
            if (match.range.first > cursor) {
                out.append(text, cursor, match.range.first)
            }
            val raw = match.value
            val lower = raw.lowercase(Locale.ROOT)
            val hasLetter = lower.any { it in 'a'..'z' }
            if (!hasLetter) {
                out.append(raw)
                cursor = match.range.last + 1
                continue
            }
            alphaCount++
            val resolved = resolveWord(lower, lang, lexicon)
            if (resolved != null) {
                val (nativeWord, margin) = resolved
                val cased = applyCase(raw, nativeWord, lang)
                out.append(cased)
                normalizedTokens +=
                    NormalizedToken(
                        start = match.range.first,
                        end = match.range.last + 1,
                        raw = raw,
                        nativeForm = nativeWord,
                        confidenceMargin = margin,
                    )
            } else if (lower in attestedLoanwords) {
                loanwordCount++
                out.append(raw)
                normalizedTokens +=
                    NormalizedToken(
                        start = match.range.first,
                        end = match.range.last + 1,
                        raw = raw,
                        nativeForm = raw,
                        confidenceMargin = 1.0,
                        isCodeMixLoanword = true,
                    )
            } else {
                // Pedagogical Abstention: unattested token aborts sentence normalization.
                return null
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) out.append(text, cursor, text.length)
        if (alphaCount == 0 || alphaCount == loanwordCount) return null
        // Structural code-mix density guard: require at least half of alpha tokens to normalize
        // natively.
        if (loanwordCount * 2 > alphaCount) return null
        return NormalizationResult(lang, out.toString(), normalizedTokens)
    }

    private fun resolveWord(
        word: String,
        lang: String,
        lexicon: Map<String, Pair<String, Double>>,
    ): Pair<String, Double>? {
        if (word.length > 28) return null
        val rules = rulesFor(lang)
        val beamSize = 28
        // Position-indexed Viterbi / beam lattice over [0..word.length]
        val chart = Array(word.length + 1) { HashMap<String, Double>() }
        chart[0][""] = 0.0
        for (i in 0 until word.length) {
            val current = chart[i]
            if (current.isEmpty()) continue
            val pruned =
                if (current.size > beamSize) {
                    current.entries.sortedByDescending { it.value }.take(beamSize)
                } else {
                    current.entries
                }
            for ((prefix, score) in pruned) {
                for (rule in rules) {
                    if (word.startsWith(rule.src, i)) {
                        val nextPos = i + rule.src.length
                        val nextStr = prefix + rule.dst
                        val nextScore = score + rule.cost
                        val existing = chart[nextPos][nextStr]
                        if (existing == null || nextScore > existing) {
                            chart[nextPos][nextStr] = nextScore
                        }
                    }
                }
            }
        }
        val finals = chart[word.length]
        if (finals.isEmpty()) return null

        val attested = HashMap<String, Double>()
        for ((surface, wfstScore) in finals) {
            val lookupKey =
                if (lang == "el") stripGreekAccents(finalizeGreekSigma(surface)) else surface
            val entry = lexicon[lookupKey] ?: continue
            val combined = wfstScore + 0.22 * entry.second
            val prev = attested[entry.first]
            if (prev == null || combined > prev) {
                attested[entry.first] = combined
            }
        }
        if (attested.isEmpty()) return null
        val ranked = attested.entries.sortedByDescending { it.value }
        val best = ranked.first()
        val margin = if (ranked.size >= 2) best.value - ranked[1].value else 10.0
        return best.key to margin
    }

    private fun applyCase(raw: String, nativeWord: String, lang: String): String {
        if (raw.isEmpty() || nativeWord.isEmpty()) return nativeWord
        return if (raw[0].isUpperCase()) {
            nativeWord.replaceFirstChar { it.titlecase(Locale.forLanguageTag(lang)) }
        } else {
            nativeWord
        }
    }

    private fun finalizeGreekSigma(text: String): String =
        if (text.endsWith("σ")) text.dropLast(1) + "ς" else text

    private fun rulesFor(lang: String): List<Rule> =
        when (lang) {
            "ru" -> ruRules
            "uk" -> ukRules
            "bg" -> bgRules
            "mk" -> mkRules
            "el" -> elRules
            else -> emptyList()
        }

    companion object {
        val supportedLanguages: Set<String> = setOf("ru", "uk", "bg", "mk", "el")
        private val tokenRegex = Regex("[A-Za-z0-9']+")

        fun stripGreekAccents(input: String): String {
            val decomposed = Normalizer.normalize(input.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            val sb = StringBuilder(decomposed.length)
            for (ch in decomposed) {
                if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                    sb.append(if (ch == 'ς') 'σ' else ch)
                }
            }
            return sb.toString()
        }

        fun loadFromGzip(
            gzipStream: InputStream,
            attestedLoanwords: Set<String> = emptySet(),
        ): SlavicGreekNormalizer =
            GZIPInputStream(gzipStream).use { gz -> loadFromPlain(gz, attestedLoanwords) }

        fun loadFromPlain(
            stream: InputStream,
            attestedLoanwords: Set<String> = emptySet(),
        ): SlavicGreekNormalizer {
            val lexicons = HashMap<String, HashMap<String, Pair<String, Double>>>()
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                for (line in lines) {
                    val t1 = line.indexOf('\t')
                    if (t1 <= 0) continue
                    val t2 = line.indexOf('\t', t1 + 1)
                    if (t2 <= t1 + 1) continue
                    val lang = line.substring(0, t1)
                    if (lang !in supportedLanguages) continue
                    val word = line.substring(t1 + 1, t2)
                    val lp = line.substring(t2 + 1).toDoubleOrNull() ?: continue
                    val map = lexicons.getOrPut(lang) { HashMap(20_000) }
                    val key = if (lang == "el") stripGreekAccents(word) else word
                    val existing = map[key]
                    if (existing == null || lp > existing.second) {
                        map[key] = word to lp
                    }
                }
            }
            return SlavicGreekNormalizer(lexicons, attestedLoanwords)
        }

        private val ruRules =
            listOf(
                Rule("shch", "щ", 0.0),
                Rule("sch", "щ", -0.2),
                Rule("zh", "ж", 0.0),
                Rule("kh", "х", 0.0),
                Rule("ts", "ц", 0.0),
                Rule("ch", "ч", 0.0),
                Rule("sh", "ш", 0.0),
                Rule("sh", "шь", -0.22),
                Rule("yu", "ю", 0.0),
                Rule("ju", "ю", -0.1),
                Rule("ya", "я", 0.0),
                Rule("ja", "я", -0.1),
                Rule("yo", "ё", 0.0),
                Rule("jo", "ё", -0.1),
                Rule("ye", "е", -0.1),
                Rule("je", "е", -0.15),
                Rule("iy", "ий", -0.05),
                Rule("iy", "ый", -0.08),
                Rule("yy", "ый", -0.05),
                Rule("ij", "ий", -0.08),
                Rule("yj", "ый", -0.08),
                Rule("a", "а", 0.0),
                Rule("b", "б", 0.0),
                Rule("v", "в", 0.0),
                Rule("w", "в", -0.2),
                Rule("g", "г", 0.0),
                Rule("d", "д", 0.0),
                Rule("d", "дь", -0.3),
                Rule("e", "е", 0.0),
                Rule("e", "ё", -0.25),
                Rule("e", "э", -0.35),
                Rule("z", "з", 0.0),
                Rule("i", "и", 0.0),
                Rule("i", "й", -0.25),
                Rule("i", "ы", -0.4),
                Rule("y", "ы", 0.0),
                Rule("y", "й", -0.12),
                Rule("y", "и", -0.3),
                Rule("y", "ь", -0.45),
                Rule("j", "й", 0.0),
                Rule("j", "ж", -0.35),
                Rule("k", "к", 0.0),
                Rule("l", "л", 0.0),
                Rule("l", "ль", -0.22),
                Rule("m", "м", 0.0),
                Rule("n", "н", 0.0),
                Rule("n", "нь", -0.25),
                Rule("o", "о", 0.0),
                Rule("p", "п", 0.0),
                Rule("r", "р", 0.0),
                Rule("r", "рь", -0.3),
                Rule("s", "с", 0.0),
                Rule("s", "сь", -0.28),
                Rule("t", "т", 0.0),
                Rule("t", "ть", -0.22),
                Rule("u", "у", 0.0),
                Rule("f", "ф", 0.0),
                Rule("h", "х", -0.05),
                Rule("c", "ц", -0.05),
                Rule("c", "ч", -0.3),
                Rule("'", "ь", 0.0),
                Rule("'", "ъ", -0.25),
                Rule("'", "", -0.4),
            )

        private val ukRules =
            listOf(
                Rule("shch", "щ", 0.0),
                Rule("zh", "ж", 0.0),
                Rule("kh", "х", 0.0),
                Rule("ts", "ц", 0.0),
                Rule("ch", "ч", 0.0),
                Rule("sh", "ш", 0.0),
                Rule("yu", "ю", 0.0),
                Rule("iu", "ю", -0.05),
                Rule("ya", "я", 0.0),
                Rule("ia", "я", -0.05),
                Rule("ye", "є", 0.0),
                Rule("ie", "є", -0.08),
                Rule("yi", "ї", 0.0),
                Rule("a", "а", 0.0),
                Rule("b", "б", 0.0),
                Rule("v", "в", 0.0),
                Rule("h", "г", 0.0),
                Rule("h", "х", -0.18),
                Rule("g", "г", -0.05),
                Rule("g", "ґ", -0.25),
                Rule("d", "д", 0.0),
                Rule("d", "дь", -0.25),
                Rule("e", "е", 0.0),
                Rule("e", "є", -0.3),
                Rule("z", "з", 0.0),
                Rule("y", "и", 0.0),
                Rule("y", "й", -0.15),
                Rule("y", "ь", -0.4),
                Rule("i", "і", 0.0),
                Rule("i", "и", -0.18),
                Rule("i", "ї", -0.3),
                Rule("i", "й", -0.3),
                Rule("j", "й", 0.0),
                Rule("k", "к", 0.0),
                Rule("l", "л", 0.0),
                Rule("l", "ль", -0.22),
                Rule("m", "м", 0.0),
                Rule("n", "н", 0.0),
                Rule("n", "нь", -0.25),
                Rule("o", "о", 0.0),
                Rule("p", "п", 0.0),
                Rule("r", "р", 0.0),
                Rule("s", "с", 0.0),
                Rule("s", "сь", -0.22),
                Rule("t", "т", 0.0),
                Rule("t", "ть", -0.22),
                Rule("u", "у", 0.0),
                Rule("f", "ф", 0.0),
                Rule("c", "ц", -0.05),
                Rule("'", "ь", 0.0),
                Rule("'", "'", -0.15),
            )

        private val bgRules =
            listOf(
                Rule("sht", "щ", 0.0),
                Rule("6t", "щ", 0.0),
                Rule("zh", "ж", 0.0),
                Rule("ch", "ч", 0.0),
                Rule("sh", "ш", 0.0),
                Rule("ts", "ц", 0.0),
                Rule("yu", "ю", 0.0),
                Rule("iu", "ю", -0.05),
                Rule("ya", "я", 0.0),
                Rule("ia", "я", -0.05),
                Rule("4", "ч", 0.0),
                Rule("6", "ш", 0.0),
                Rule("a", "а", 0.0),
                Rule("a", "ъ", -0.18),
                Rule("b", "б", 0.0),
                Rule("v", "в", 0.0),
                Rule("w", "в", -0.15),
                Rule("g", "г", 0.0),
                Rule("d", "д", 0.0),
                Rule("e", "е", 0.0),
                Rule("z", "з", 0.0),
                Rule("i", "и", 0.0),
                Rule("i", "й", -0.2),
                Rule("y", "й", 0.0),
                Rule("y", "ъ", -0.15),
                Rule("y", "и", -0.2),
                Rule("j", "й", 0.0),
                Rule("j", "ж", -0.3),
                Rule("k", "к", 0.0),
                Rule("l", "л", 0.0),
                Rule("m", "м", 0.0),
                Rule("n", "н", 0.0),
                Rule("o", "о", 0.0),
                Rule("p", "п", 0.0),
                Rule("r", "р", 0.0),
                Rule("s", "с", 0.0),
                Rule("t", "т", 0.0),
                Rule("u", "у", 0.0),
                Rule("u", "ъ", -0.22),
                Rule("f", "ф", 0.0),
                Rule("h", "х", 0.0),
                Rule("c", "ц", 0.0),
                Rule("c", "ч", -0.25),
                Rule("'", "ь", 0.0),
            )

        private val mkRules =
            listOf(
                Rule("dzh", "џ", 0.0),
                Rule("dz", "ѕ", 0.0),
                Rule("gj", "ѓ", 0.0),
                Rule("kj", "ќ", 0.0),
                Rule("lj", "љ", 0.0),
                Rule("nj", "њ", 0.0),
                Rule("zh", "ж", 0.0),
                Rule("ch", "ч", 0.0),
                Rule("sh", "ш", 0.0),
                Rule("ts", "ц", 0.0),
                Rule("a", "а", 0.0),
                Rule("b", "б", 0.0),
                Rule("v", "в", 0.0),
                Rule("g", "г", 0.0),
                Rule("d", "д", 0.0),
                Rule("e", "е", 0.0),
                Rule("z", "з", 0.0),
                Rule("i", "и", 0.0),
                Rule("j", "ј", 0.0),
                Rule("k", "к", 0.0),
                Rule("k", "ќ", -0.25),
                Rule("l", "л", 0.0),
                Rule("m", "м", 0.0),
                Rule("n", "н", 0.0),
                Rule("o", "о", 0.0),
                Rule("p", "п", 0.0),
                Rule("r", "р", 0.0),
                Rule("s", "с", 0.0),
                Rule("t", "т", 0.0),
                Rule("u", "у", 0.0),
                Rule("f", "ф", 0.0),
                Rule("h", "х", 0.0),
                Rule("c", "ц", 0.0),
                Rule("c", "ч", -0.22),
            )

        private val elRules =
            listOf(
                Rule("th", "θ", 0.0),
                Rule("ch", "χ", 0.0),
                Rule("ps", "ψ", 0.0),
                Rule("ks", "ξ", 0.0),
                Rule("ph", "φ", 0.0),
                Rule("mp", "μπ", 0.0),
                Rule("nt", "ντ", 0.0),
                Rule("gk", "γκ", 0.0),
                Rule("ou", "ου", 0.0),
                Rule("ai", "αι", 0.0),
                Rule("ei", "ει", 0.0),
                Rule("oi", "οι", 0.0),
                Rule("av", "αυ", 0.0),
                Rule("af", "αυ", -0.08),
                Rule("ev", "ευ", 0.0),
                Rule("ef", "ευ", -0.05),
                Rule("8", "θ", 0.0),
                Rule("3", "ξ", 0.0),
                Rule("4", "ψ", 0.0),
                Rule("0", "ο", 0.0),
                Rule("a", "α", 0.0),
                Rule("b", "β", -0.05),
                Rule("v", "β", 0.0),
                Rule("g", "γ", 0.0),
                Rule("d", "δ", 0.0),
                Rule("e", "ε", 0.0),
                Rule("e", "αι", -0.22),
                Rule("z", "ζ", 0.0),
                Rule("h", "η", 0.0),
                Rule("i", "ι", 0.0),
                Rule("i", "η", -0.08),
                Rule("i", "υ", -0.14),
                Rule("i", "ει", -0.16),
                Rule("i", "οι", -0.22),
                Rule("y", "υ", 0.0),
                Rule("y", "η", -0.1),
                Rule("y", "ι", -0.15),
                Rule("y", "γ", -0.25),
                Rule("k", "κ", 0.0),
                Rule("l", "λ", 0.0),
                Rule("m", "μ", 0.0),
                Rule("n", "ν", 0.0),
                Rule("x", "χ", 0.0),
                Rule("x", "ξ", -0.08),
                Rule("o", "ο", 0.0),
                Rule("o", "ω", -0.12),
                Rule("w", "ω", 0.0),
                Rule("p", "π", 0.0),
                Rule("r", "ρ", 0.0),
                Rule("s", "σ", 0.0),
                Rule("t", "τ", 0.0),
                Rule("u", "υ", 0.0),
                Rule("u", "ου", -0.2),
                Rule("f", "φ", 0.0),
            )
    }
}
