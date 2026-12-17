package co.fallsoft.vipi.speech

import java.text.Normalizer
import java.util.Locale

internal data class IpaSegment(val ipa: String, val isVowel: Boolean)

internal sealed interface StressRule {
    data object Initial : StressRule

    data object Penultimate : StressRule

    data object Antepenultimate : StressRule

    data class ExplicitVowel(val vowelPosition: Int) : StressRule
}

/**
 * Clean-room, commercially permissible grapheme-to-IPA phonemizer for transparent-orthography Piper
 * VITS voices (`phonemeType = "rule_ipa"`). Authored from standard public IPA phonology with zero
 * GPL/eSpeak dependency, and mirrored identically in Swift `VipiCore` (`PermissiveIpaPhonemizer`).
 */
object PermissiveIpaPhonemizer {
    val supportedLanguages: Set<String> =
        setOf(
            "sw",
            "eo",
            "ka",
            "mk",
            "sq",
            "lv",
            "et",
            "cy",
            "be",
            "mt",
            "is",
            "af",
            "lt",
            "gu",
            "mr",
            "ga",
        )

    private val digitWords: Map<String, List<String>> =
        mapOf(
            "sw" to
                listOf(
                    "sifuri",
                    "moja",
                    "mbili",
                    "tatu",
                    "nne",
                    "tano",
                    "sita",
                    "saba",
                    "nane",
                    "tisa",
                ),
            "eo" to listOf("nulo", "unu", "du", "tri", "kvar", "kvin", "ses", "sep", "ok", "naŭ"),
            "ka" to
                listOf(
                    "ნული",
                    "ერთი",
                    "ორი",
                    "სამი",
                    "ოთხი",
                    "ხუთი",
                    "ექვსი",
                    "შვიდი",
                    "რვა",
                    "ცხრა",
                ),
            "mk" to
                listOf(
                    "нула",
                    "еден",
                    "два",
                    "три",
                    "четири",
                    "пет",
                    "шест",
                    "седум",
                    "осум",
                    "девет",
                ),
            "sq" to
                listOf(
                    "zero",
                    "një",
                    "dy",
                    "tre",
                    "katër",
                    "pesë",
                    "gjashtë",
                    "shtatë",
                    "tetë",
                    "nëntë",
                ),
            "lv" to
                listOf(
                    "nulle",
                    "viens",
                    "divi",
                    "trīs",
                    "četri",
                    "pieci",
                    "seši",
                    "septiņi",
                    "astoņi",
                    "deviņi",
                ),
            "et" to
                listOf(
                    "null",
                    "üks",
                    "kaks",
                    "kolm",
                    "neli",
                    "viis",
                    "kuus",
                    "seitse",
                    "kaheksa",
                    "üheksa",
                ),
            "cy" to
                listOf(
                    "sero",
                    "un",
                    "dau",
                    "tri",
                    "pedwar",
                    "pump",
                    "chwech",
                    "saith",
                    "wyth",
                    "naw",
                ),
            "be" to
                listOf(
                    "нуль",
                    "адзін",
                    "два",
                    "тры",
                    "чатыры",
                    "пяць",
                    "шэсць",
                    "сем",
                    "восем",
                    "дзевяць",
                ),
            "mt" to
                listOf(
                    "żero",
                    "wieħed",
                    "tnejn",
                    "tlieta",
                    "erbgħa",
                    "ħamsa",
                    "sitta",
                    "sebgħa",
                    "tmienja",
                    "disgħa",
                ),
            "is" to
                listOf(
                    "núll",
                    "einn",
                    "tveir",
                    "þrír",
                    "fjórir",
                    "fimm",
                    "sex",
                    "sjö",
                    "átta",
                    "níu",
                ),
            "af" to
                listOf("nul", "een", "twee", "drie", "vier", "vyf", "ses", "sewe", "agt", "nege"),
            "lt" to
                listOf(
                    "nulis",
                    "vienas",
                    "du",
                    "trys",
                    "keturi",
                    "penki",
                    "šeši",
                    "septyni",
                    "aštuoni",
                    "devyni",
                ),
            "gu" to listOf("શૂન્ય", "એક", "બે", "ત્રણ", "ચાર", "પાંચ", "છ", "સાત", "આઠ", "નવ"),
            "mr" to listOf("शून्य", "एक", "दोन", "तीन", "चार", "पाच", "सहा", "सात", "आठ", "नऊ"),
            "ga" to
                listOf(
                    "náid",
                    "haon",
                    "dó",
                    "trí",
                    "ceathair",
                    "cúig",
                    "sé",
                    "seacht",
                    "ocht",
                    "naoi",
                ),
        )

    fun canonicalLanguage(language: String): String {
        val raw = language.trim().replace('_', '-').lowercase(Locale.ROOT)
        val primary = raw.substringBefore('-')
        return when (primary) {
            "nb" -> "no"
            "iw" -> "he"
            "in" -> "id"
            "fil" -> "tl"
            else -> primary
        }
    }

    fun supports(language: String): Boolean = canonicalLanguage(language) in supportedLanguages

    fun phonemize(text: String, language: String): List<String> {
        val lang = canonicalLanguage(language)
        if (lang !in supportedLanguages) return emptyList()
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC).replace('\u2019', '\'')
        val clauses = splitClauses(nfc)
        val output = mutableListOf<String>()
        for ((clauseBody, terminator) in clauses) {
            val ipaClause = phonemizeClause(clauseBody, lang)
            if (ipaClause.isNotEmpty()) {
                output.add(if (terminator != null) ipaClause + terminator else ipaClause)
            }
        }
        return output
    }

    fun phonemizeWord(word: String, language: String): String {
        val lang = canonicalLanguage(language)
        if (lang !in supportedLanguages) return ""
        val cleaned =
            Normalizer.normalize(word, Normalizer.Form.NFC)
                .replace('\u2019', '\'')
                .trim()
                .lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return ""
        if (isAllDigits(cleaned)) {
            val table = digitWords[lang] ?: return ""
            return cleaned
                .mapNotNull { digitValue(it) }
                .map { phonemizeSingleWord(table[it], lang) }
                .filter { it.isNotEmpty() }
                .joinToString(" ")
        }
        return phonemizeSingleWord(cleaned, lang)
    }

    private fun phonemizeClause(clause: String, lang: String): String {
        val tokens = tokenizeClause(clause)
        if (tokens.isEmpty()) return ""
        val sb = StringBuilder(clause.length * 2)
        var hasWord = false
        for (token in tokens) {
            when (token) {
                is ClauseToken.Word -> {
                    val ipa = phonemizeWord(token.text, lang)
                    if (ipa.isNotEmpty()) {
                        if (hasWord) sb.append(' ')
                        sb.append(ipa)
                        hasWord = true
                    }
                }
                is ClauseToken.Punctuation -> {
                    if (hasWord) {
                        sb.append(token.symbol)
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun phonemizeSingleWord(lowerWord: String, lang: String): String {
        val trimmed = lowerWord.trim('\'')
        if (trimmed.isEmpty()) return ""
        return when (lang) {
            "sw" -> PermissiveIpaLatinRules.phonemizeSwahili(trimmed)
            "eo" -> PermissiveIpaLatinRules.phonemizeEsperanto(trimmed)
            "sq" -> PermissiveIpaLatinRules.phonemizeAlbanian(trimmed)
            "lv" -> PermissiveIpaLatinRules.phonemizeLatvian(trimmed)
            "et" -> PermissiveIpaLatinRules.phonemizeEstonian(trimmed)
            "cy" -> PermissiveIpaLatinRules.phonemizeWelsh(trimmed)
            "mt" -> PermissiveIpaLatinRules.phonemizeMaltese(trimmed)
            "is" -> PermissiveIpaLatinRules.phonemizeIcelandic(trimmed)
            "af" -> PermissiveIpaLatinRules.phonemizeAfrikaans(trimmed)
            "lt" -> PermissiveIpaLatinRules.phonemizeLithuanian(trimmed)
            "ga" -> PermissiveIpaLatinRules.phonemizeIrish(trimmed)
            "ka" -> PermissiveIpaNonLatinRules.phonemizeGeorgian(trimmed)
            "mk" -> PermissiveIpaNonLatinRules.phonemizeMacedonian(trimmed)
            "be" -> PermissiveIpaNonLatinRules.phonemizeBelarusian(trimmed)
            "gu" -> PermissiveIpaNonLatinRules.phonemizeGujarati(trimmed)
            "mr" -> PermissiveIpaNonLatinRules.phonemizeMarathi(trimmed)
            else -> ""
        }
    }

    internal fun applyStress(segments: List<IpaSegment>, rule: StressRule): String {
        if (segments.isEmpty()) return ""
        val vowelIndices = mutableListOf<Int>()
        for (i in segments.indices) {
            if (segments[i].isVowel) vowelIndices.add(i)
        }
        if (vowelIndices.isEmpty()) {
            return segments.joinToString("") { it.ipa }
        }
        val targetPos =
            when (rule) {
                StressRule.Initial -> 0
                StressRule.Penultimate -> if (vowelIndices.size >= 2) vowelIndices.size - 2 else 0
                StressRule.Antepenultimate ->
                    if (vowelIndices.size >= 3) vowelIndices.size - 3 else 0
                is StressRule.ExplicitVowel ->
                    rule.vowelPosition.coerceIn(0, vowelIndices.lastIndex)
            }
        val targetVowelIdx = vowelIndices[targetPos]
        val insertIdx =
            if (targetPos == 0) {
                0
            } else {
                val prevVowelIdx = vowelIndices[targetPos - 1]
                val consonantGap = targetVowelIdx - prevVowelIdx - 1
                if (consonantGap <= 0) targetVowelIdx else targetVowelIdx - 1
            }
        val sb = StringBuilder(segments.size * 2 + 2)
        for (i in segments.indices) {
            if (i == insertIdx) sb.append('ˈ')
            sb.append(segments[i].ipa)
        }
        return sb.toString()
    }

    private sealed interface ClauseToken {
        data class Word(val text: String) : ClauseToken

        data class Punctuation(val symbol: Char) : ClauseToken
    }

    private fun splitClauses(text: String): List<Pair<String, Char?>> {
        val result = mutableListOf<Pair<String, Char?>>()
        val current = StringBuilder()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when (ch) {
                '\n',
                '\r' -> {
                    val body = current.toString().trim()
                    if (body.isNotEmpty()) result.add(body to null)
                    current.clear()
                }
                '.',
                '!',
                '?',
                '।',
                '॥' -> {
                    val normalizedTerm = if (ch == '।' || ch == '॥') '.' else ch
                    while (
                        i + 1 < text.length &&
                            (text[i + 1] == '.' ||
                                text[i + 1] == '!' ||
                                text[i + 1] == '?' ||
                                text[i + 1] == '।' ||
                                text[i + 1] == '॥')
                    ) {
                        i++
                    }
                    val body = current.toString().trim()
                    if (body.isNotEmpty()) result.add(body to normalizedTerm)
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) result.add(tail to null)
        return result
    }

    private fun tokenizeClause(clause: String): List<ClauseToken> {
        val tokens = mutableListOf<ClauseToken>()
        val wordBuf = StringBuilder()
        var currentIsDigit = false

        fun flushWord() {
            if (wordBuf.isNotEmpty()) {
                val built = wordBuf.toString().trim('\'')
                if (built.isNotEmpty()) tokens.add(ClauseToken.Word(built))
                wordBuf.clear()
            }
            currentIsDigit = false
        }

        var i = 0
        while (i < clause.length) {
            val cp = clause.codePointAt(i)
            val count = Character.charCount(cp)
            val ch = clause[i]
            val isDigit = count == 1 && digitValue(ch) != null
            val isLetter = isWordCodePoint(cp)
            when {
                isDigit -> {
                    if (wordBuf.isNotEmpty() && !currentIsDigit) flushWord()
                    currentIsDigit = true
                    wordBuf.append(ch)
                }
                isLetter -> {
                    if (wordBuf.isNotEmpty() && currentIsDigit) flushWord()
                    currentIsDigit = false
                    wordBuf.append(clause, i, i + count)
                }
                ch == '\'' && wordBuf.isNotEmpty() && !currentIsDigit -> {
                    wordBuf.append('\'')
                }
                ch == ',' || ch == ';' || ch == ':' -> {
                    flushWord()
                    tokens.add(ClauseToken.Punctuation(ch))
                }
                else -> flushWord()
            }
            i += count
        }
        flushWord()
        return tokens
    }

    private fun isAllDigits(text: String): Boolean =
        text.isNotEmpty() && text.all { digitValue(it) != null }

    private fun digitValue(ch: Char): Int? =
        when (ch) {
            in '0'..'9' -> ch - '0'
            in '\u0966'..'\u096F' -> ch - '\u0966'
            in '\u0AE6'..'\u0AEF' -> ch - '\u0AE6'
            else -> null
        }

    private fun isWordCodePoint(cp: Int): Boolean =
        (cp in 0x0041..0x005A) ||
            (cp in 0x0061..0x007A) ||
            (cp in 0x00C0..0x00D6) ||
            (cp in 0x00D8..0x00F6) ||
            (cp in 0x00F8..0x024F) ||
            (cp in 0x0300..0x036F) ||
            (cp in 0x0400..0x052F) ||
            (cp in 0x0900..0x0963) ||
            (cp in 0x0970..0x097F) ||
            (cp in 0x0A80..0x0AE3) ||
            (cp in 0x0AF0..0x0AFF) ||
            (cp in 0x10A0..0x10FF) ||
            (cp in 0x1C90..0x1CBF) ||
            (cp in 0x1E00..0x1EFF)

    /**
     * Pure Piper VITS phoneme-to-ID encoder matching `piper-phonemize`: normalizes the clause (NFD
     * for IPA models, NFC for grapheme `"text"` models), prepends BOS (`^`) + PAD (`_`),
     * interleaves every mapped symbol with PAD (`_`), and appends EOS (`$`). When [matchMultiChar]
     * is true (e.g. Lithuanian `phoneme_type = "lithuanian"`), longest multi-scalar keys in
     * [phonemeIdMap] such as diphthongs (`aɪ`, `aʊ`, `ɔɪ`, `eɪ`, `oʊ`) are matched before single
     * codepoints.
     */
    fun encodePiperIds(
        sentence: String,
        phonemeIdMap: Map<String, List<Int>>,
        useNfc: Boolean = false,
        matchMultiChar: Boolean = false,
    ): LongArray {
        val bos = phonemeIdMap["^"] ?: listOf(1)
        val eos = phonemeIdMap["$"] ?: listOf(2)
        val pad = phonemeIdMap["_"] ?: listOf(0)
        val codePoints = mutableListOf<String>()
        if (useNfc) {
            val normalized = Normalizer.normalize(sentence, Normalizer.Form.NFC)
            var idx = 0
            while (idx < normalized.length) {
                val cp = normalized.codePointAt(idx)
                val count = Character.charCount(cp)
                codePoints.add(normalized.substring(idx, idx + count))
                idx += count
            }
        } else {
            // Preserve precomposed IPA base symbols explicitly present in phonemeIdMap (e.g. 'ç'
            // U+00E7) while NFD-decomposing combining diacritics (e.g. 'ã' -> 'a' + U+0303).
            val nfc = Normalizer.normalize(sentence, Normalizer.Form.NFC)
            var idx = 0
            while (idx < nfc.length) {
                val cp = nfc.codePointAt(idx)
                val count = Character.charCount(cp)
                val sym = nfc.substring(idx, idx + count)
                if (sym in phonemeIdMap) {
                    codePoints.add(sym)
                } else {
                    val nfd = Normalizer.normalize(sym, Normalizer.Form.NFD)
                    var dIdx = 0
                    while (dIdx < nfd.length) {
                        val dCp = nfd.codePointAt(dIdx)
                        val dCount = Character.charCount(dCp)
                        codePoints.add(nfd.substring(dIdx, dIdx + dCount))
                        dIdx += dCount
                    }
                }
                idx += count
            }
        }
        val maxKeyScalars =
            if (matchMultiChar) {
                phonemeIdMap.keys.maxOfOrNull { it.codePointCount(0, it.length) }?.coerceAtLeast(1)
                    ?: 1
            } else {
                1
            }
        val ids = ArrayList<Long>(codePoints.size * 2 + bos.size + pad.size + eos.size)
        bos.forEach { ids.add(it.toLong()) }
        pad.forEach { ids.add(it.toLong()) }
        var pos = 0
        while (pos < codePoints.size) {
            var matched: List<Int>? = null
            var consumed = 1
            if (maxKeyScalars > 1) {
                val limit = minOf(maxKeyScalars, codePoints.size - pos)
                for (len in limit downTo 2) {
                    val candidate = buildString {
                        for (k in 0 until len) append(codePoints[pos + k])
                    }
                    val found = phonemeIdMap[candidate]
                    if (found != null) {
                        matched = found
                        consumed = len
                        break
                    }
                }
            }
            if (matched == null) {
                matched = phonemeIdMap[codePoints[pos]]
                consumed = 1
            }
            if (matched != null) {
                matched.forEach { ids.add(it.toLong()) }
                pad.forEach { ids.add(it.toLong()) }
            }
            pos += consumed
        }
        eos.forEach { ids.add(it.toLong()) }
        return LongArray(ids.size) { ids[it] }
    }
}
