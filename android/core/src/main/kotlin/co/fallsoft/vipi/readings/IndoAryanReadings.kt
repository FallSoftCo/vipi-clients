package co.fallsoft.vipi.readings

/**
 * Deterministic phonological schwa-deletion romanizer for Indo-Aryan scripts (`hi`, `mr`, `gu`,
 * `bn`) with exact UTF-16 piece alignment for tap-to-speak highlighting.
 *
 * Eliminates mechanical ICU zombie schwas (e.g. `आप कल आना` -> `āp kal ānā`, NOT `āpa kala ānā`)
 * while preserving exact literal text, URLs, emails, and punctuation verbatim.
 */
object IndoAryanReadings {
    data class Piece(
        val startUTF16: Int,
        val endUTF16: Int,
        val source: String,
        val rendered: String,
    )

    data class Result(val reading: String, val pieces: List<Piece>)

    val supportedLanguages: Set<String> = setOf("hi", "mr", "gu", "bn")

    fun supports(language: String): Boolean = language in supportedLanguages

    fun resolve(text: String, language: String): Result {
        require(supports(language)) { "Unsupported Indo-Aryan reading language: $language" }
        val protected = LexiconReadings.protectedRanges(text)
        val pieces = mutableListOf<Piece>()
        val out = StringBuilder(text.length)
        var offset = 0
        for (range in protected) {
            if (range.first > offset) {
                resolveSlice(text, offset, range.first, language, pieces, out)
            }
            val start = maxOf(offset, range.first)
            val end = range.last + 1
            if (end > start) {
                val literal = text.substring(start, end)
                pieces += Piece(start, end, literal, literal)
                out.append(literal)
                offset = end
            }
        }
        if (offset < text.length) {
            resolveSlice(text, offset, text.length, language, pieces, out)
        }
        return Result(out.toString(), pieces)
    }

    private fun resolveSlice(
        text: String,
        sliceStart: Int,
        sliceEnd: Int,
        language: String,
        pieces: MutableList<Piece>,
        out: StringBuilder,
    ) {
        var i = sliceStart
        while (i < sliceEnd) {
            if (isScriptChar(text[i], language)) {
                val start = i
                while (i < sliceEnd && isScriptChar(text[i], language)) i++
                val word = text.substring(start, i)
                val rendered = romanizeWord(word, language)
                pieces += Piece(start, i, word, rendered)
                out.append(rendered)
            } else {
                val start = i
                while (i < sliceEnd && !isScriptChar(text[i], language)) i++
                val literal = text.substring(start, i)
                pieces += Piece(start, i, literal, literal)
                out.append(literal)
            }
        }
    }

    private fun isScriptChar(ch: Char, language: String): Boolean =
        when (language) {
            "hi",
            "mr" -> ch in '\u0900'..'\u0963' || ch in '\u0970'..'\u097F'
            "gu" -> ch in '\u0A80'..'\u0AE5' || ch in '\u0AF0'..'\u0AFF'
            "bn" -> ch in '\u0980'..'\u09E5' || ch in '\u09F0'..'\u09FF'
            else -> false
        }

    private enum class UnitKind {
        CONSONANT,
        VOWEL,
        SIGN,
        OTHER,
    }

    private data class Unit(
        val kind: UnitKind,
        val base: String,
        var vowel: String = "",
        var hasExplicitVowel: Boolean = false,
        var hasHalant: Boolean = false,
        var hasAnusvara: Boolean = false,
        var hasChandrabindu: Boolean = false,
        var hasVisarga: Boolean = false,
        val rawConsonant: Char = '\u0000',
        val isConjunct: Boolean = false,
    )

    private fun romanizeWord(word: String, language: String): String {
        val units = parseUnits(word, language)
        if (units.isEmpty()) return word
        applySchwaDeletion(units, language)
        val sb = StringBuilder(word.length * 2)
        for (idx in units.indices) {
            val u = units[idx]
            sb.append(u.base)
            if (u.kind == UnitKind.CONSONANT) {
                sb.append(u.vowel)
            }
            if (u.hasAnusvara) {
                val nextCons = units.getOrNull(idx + 1)?.takeIf { it.kind == UnitKind.CONSONANT }
                sb.append(homorganicNasal(nextCons?.base))
            }
            if (u.hasChandrabindu) {
                sb.append(if (idx == units.lastIndex) "\u0303" else "n")
            }
            if (u.hasVisarga) sb.append("ḥ")
        }
        return sb.toString()
    }

    private fun homorganicNasal(nextBase: String?): String =
        when {
            nextBase == null -> "n"
            nextBase.startsWith("p") || nextBase.startsWith("b") || nextBase.startsWith("m") -> "m"
            else -> "n"
        }

    private fun parseUnits(word: String, language: String): MutableList<Unit> {
        val units = mutableListOf<Unit>()
        val inherent = if (language == "bn") "o" else "a"
        val halant =
            when (language) {
                "gu" -> '\u0ACD'
                "bn" -> '\u09CD'
                else -> '\u094D'
            }
        val nukta =
            when (language) {
                "gu" -> '\u0ABC'
                "bn" -> '\u09BC'
                else -> '\u093C'
            }
        val anusvara =
            when (language) {
                "gu" -> '\u0A82'
                "bn" -> '\u0982'
                else -> '\u0902'
            }
        val chandrabindu =
            when (language) {
                "gu" -> '\u0A81'
                "bn" -> '\u0981'
                else -> '\u0901'
            }
        val visarga =
            when (language) {
                "gu" -> '\u0A83'
                "bn" -> '\u0983'
                else -> '\u0903'
            }

        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val cons = consonantMap(ch, language)
            if (cons != null) {
                var roman = cons
                var next = i + 1
                if (next < word.length && word[next] == nukta) {
                    roman = nuktaConsonant(ch, language) ?: roman
                    next++
                }
                val afterHalant = units.lastOrNull()?.hasHalant == true
                val isKhandaTa = ch == '\u09CE'
                val u =
                    Unit(
                        kind = UnitKind.CONSONANT,
                        base = roman,
                        vowel = if (isKhandaTa) "" else inherent,
                        hasExplicitVowel = isKhandaTa,
                        hasHalant = isKhandaTa,
                        rawConsonant = ch,
                        isConjunct = afterHalant,
                    )
                if (next < word.length) {
                    val m = word[next]
                    if (m == halant) {
                        u.vowel = ""
                        u.hasHalant = true
                        u.hasExplicitVowel = true
                        next++
                    } else {
                        val matra = matraMap(m, language)
                        if (matra != null) {
                            u.vowel = matra
                            u.hasExplicitVowel = true
                            next++
                        }
                    }
                }
                next = appendTrailingModifiers(word, next, u, anusvara, chandrabindu, visarga)
                units += u
                i = next
                continue
            }
            val indVowel = independentVowelMap(ch, language)
            if (indVowel != null) {
                val u = Unit(kind = UnitKind.VOWEL, base = indVowel, hasExplicitVowel = true)
                val next = appendTrailingModifiers(word, i + 1, u, anusvara, chandrabindu, visarga)
                units += u
                i = next
                continue
            }
            if (ch == anusvara || ch == chandrabindu || ch == visarga) {
                val prev = units.lastOrNull()
                if (prev != null) {
                    when (ch) {
                        anusvara -> prev.hasAnusvara = true
                        chandrabindu -> prev.hasChandrabindu = true
                        visarga -> prev.hasVisarga = true
                    }
                }
                i++
                continue
            }
            if (ch == '\u200C' || ch == '\u200D' || ch == halant || ch == nukta || isAvagraha(ch)) {
                i++
                continue
            }
            specialUnit(ch)?.let {
                units += it
                i++
                continue
            }
            units += Unit(kind = UnitKind.OTHER, base = ch.toString())
            i++
        }
        return units
    }

    private fun appendTrailingModifiers(
        word: String,
        startIndex: Int,
        unit: Unit,
        anusvara: Char,
        chandrabindu: Char,
        visarga: Char,
    ): Int {
        var next = startIndex
        while (next < word.length) {
            when (word[next]) {
                anusvara -> unit.hasAnusvara = true
                chandrabindu -> unit.hasChandrabindu = true
                visarga -> unit.hasVisarga = true
                else -> return next
            }
            next++
        }
        return next
    }

    private fun isAvagraha(ch: Char): Boolean = ch == '\u093D' || ch == '\u09BD' || ch == '\u0ABD'

    private fun specialUnit(ch: Char): Unit? =
        if (ch == '\u0950' || ch == '\u0AD0') {
            Unit(kind = UnitKind.VOWEL, base = "oṃ", hasExplicitVowel = true)
        } else null

    private fun applySchwaDeletion(units: MutableList<Unit>, language: String) {
        if (units.size <= 1) return

        // Rule 1: Word-final schwa deletion (except after halant conjuncts or single-syllable
        // words)
        val last = units.last()
        if (
            last.kind == UnitKind.CONSONANT &&
                !last.hasExplicitVowel &&
                !last.hasAnusvara &&
                !last.hasChandrabindu &&
                !last.hasVisarga &&
                !last.isConjunct
        ) {
            val prev = units[units.lastIndex - 1]
            val keepFinalYa =
                last.base == "y" && (prev.vowel == "i" || prev.vowel == "ī" || prev.vowel == "u")
            val keepBengaliFinalO =
                language == "bn" && (prev.vowel == "o" && units.size == 2 && last.base == "ch")
            if (!keepFinalYa && !keepBengaliFinalO) {
                last.vowel = ""
            }
        }

        // Rule 2: Ohala / Pandey medial syncope in VC_aCV contexts.
        for (idx in 1 until units.lastIndex) {
            val u = units[idx]
            if (
                u.kind != UnitKind.CONSONANT ||
                    u.hasExplicitVowel ||
                    u.hasHalant ||
                    u.hasAnusvara ||
                    u.hasChandrabindu ||
                    u.hasVisarga ||
                    u.isConjunct
            ) {
                continue
            }
            val prev = units[idx - 1]
            val next = units[idx + 1]
            val prevHasVowel =
                prev.kind == UnitKind.VOWEL ||
                    (prev.kind == UnitKind.CONSONANT && prev.vowel.isNotEmpty())
            val nextIsConsonantWithFullVowel =
                next.kind == UnitKind.CONSONANT &&
                    !next.hasHalant &&
                    next.vowel.isNotEmpty() &&
                    (next.hasExplicitVowel || idx + 1 < units.lastIndex)
            if (prevHasVowel && nextIsConsonantWithFullVowel) {
                u.vowel = ""
            }
        }

        // Rule 3: For Bengali, inherent vowel of non-initial bare syllables is typically 'a'/'o';
        // word-initial 'a' stays 'a' before a full vowel or in loanwords like नमस्कार -> namaskār.
        if (language == "bn") {
            val first = units.first()
            if (first.kind == UnitKind.CONSONANT && !first.hasExplicitVowel && first.vowel == "o") {
                if (
                    units.size >= 3 &&
                        units[1].kind == UnitKind.CONSONANT &&
                        units[1].vowel.isEmpty()
                ) {
                    first.vowel = "a"
                }
            }
        }
    }

    private fun independentVowelMap(ch: Char, language: String): String? =
        when (language) {
            "hi",
            "mr" ->
                when (ch) {
                    '\u0905' -> "a"
                    '\u0906' -> "ā"
                    '\u0907' -> "i"
                    '\u0908' -> "ī"
                    '\u0909' -> "u"
                    '\u090A' -> "ū"
                    '\u090B' -> "ṛ"
                    '\u090D',
                    '\u0972' -> "ĕ"
                    '\u090E',
                    '\u090F' -> "e"
                    '\u0910' -> "ai"
                    '\u0911' -> "ŏ"
                    '\u0912',
                    '\u0913' -> "o"
                    '\u0914' -> "au"
                    else -> null
                }
            "gu" ->
                when (ch) {
                    '\u0A85' -> "a"
                    '\u0A86' -> "ā"
                    '\u0A87' -> "i"
                    '\u0A88' -> "ī"
                    '\u0A89' -> "u"
                    '\u0A8A' -> "ū"
                    '\u0A8B' -> "ṛ"
                    '\u0A8D' -> "ĕ"
                    '\u0A8F' -> "e"
                    '\u0A90' -> "ai"
                    '\u0A91' -> "ŏ"
                    '\u0A93' -> "o"
                    '\u0A94' -> "au"
                    else -> null
                }
            "bn" ->
                when (ch) {
                    '\u0985' -> "o"
                    '\u0986' -> "ā"
                    '\u0987' -> "i"
                    '\u0988' -> "ī"
                    '\u0989' -> "u"
                    '\u098A' -> "ū"
                    '\u098B' -> "ṛ"
                    '\u098F' -> "e"
                    '\u0990' -> "oi"
                    '\u0993' -> "o"
                    '\u0994' -> "ou"
                    else -> null
                }
            else -> null
        }

    private fun matraMap(ch: Char, language: String): String? =
        when (language) {
            "hi",
            "mr" ->
                when (ch) {
                    '\u093E' -> "ā"
                    '\u093F' -> "i"
                    '\u0940' -> "ī"
                    '\u0941' -> "u"
                    '\u0942' -> "ū"
                    '\u0943' -> "ṛ"
                    '\u0945' -> "ĕ"
                    '\u0946',
                    '\u0947' -> "e"
                    '\u0948' -> "ai"
                    '\u0949' -> "ŏ"
                    '\u094A',
                    '\u094B' -> "o"
                    '\u094C' -> "au"
                    else -> null
                }
            "gu" ->
                when (ch) {
                    '\u0ABE' -> "ā"
                    '\u0ABF' -> "i"
                    '\u0AC0' -> "ī"
                    '\u0AC1' -> "u"
                    '\u0AC2' -> "ū"
                    '\u0AC3' -> "ṛ"
                    '\u0AC5' -> "ĕ"
                    '\u0AC7' -> "e"
                    '\u0AC8' -> "ai"
                    '\u0AC9' -> "ŏ"
                    '\u0ACB' -> "o"
                    '\u0ACC' -> "au"
                    else -> null
                }
            "bn" ->
                when (ch) {
                    '\u09BE' -> "ā"
                    '\u09BF' -> "i"
                    '\u09C0' -> "ī"
                    '\u09C1' -> "u"
                    '\u09C2' -> "ū"
                    '\u09C3' -> "ṛ"
                    '\u09C7' -> "e"
                    '\u09C8' -> "oi"
                    '\u09CB' -> "o"
                    '\u09CC' -> "ou"
                    else -> null
                }
            else -> null
        }

    private fun consonantMap(ch: Char, language: String): String? {
        val offset =
            when (language) {
                "hi",
                "mr" -> ch.code - 0x0915
                "gu" -> ch.code - 0x0A95
                "bn" -> ch.code - 0x0995
                else -> -1
            }
        if (offset !in 0..38) {
            return when (ch) {
                '\u0958' -> "q"
                '\u0959' -> "kh"
                '\u095A' -> "ġ"
                '\u095B' -> "z"
                '\u095C',
                '\u09DC' -> "ṛ"
                '\u095D',
                '\u09DD' -> "ṛh"
                '\u095E' -> "f"
                '\u095F',
                '\u09DF' -> "y"
                '\u09CE' -> "t"
                else -> null
            }
        }
        return when (offset) {
            0 -> "k"
            1 -> "kh"
            2 -> "g"
            3 -> "gh"
            4 -> "ṅ"
            5 -> "c"
            6 -> "ch"
            7 -> "j"
            8 -> "jh"
            9 -> "ñ"
            10 -> "ṭ"
            11 -> "ṭh"
            12 -> "ḍ"
            13 -> "ḍh"
            14 -> "ṇ"
            15 -> "t"
            16 -> "th"
            17 -> "d"
            18 -> "dh"
            19 -> "n"
            20 -> "n"
            21 -> "p"
            22 -> "ph"
            23 -> "b"
            24 -> "bh"
            25 -> "m"
            26 -> "y"
            27 -> "r"
            28 -> "r"
            29 -> "l"
            30 -> "ḷ"
            31 -> "ḷ"
            32 -> if (language == "bn") "b" else "v"
            33 -> "sh"
            34 -> "ṣ"
            35 -> "s"
            36 -> "h"
            else -> null
        }
    }

    private fun nuktaConsonant(ch: Char, language: String): String? =
        when (language) {
            "hi",
            "mr" ->
                when (ch) {
                    '\u0915' -> "q"
                    '\u0916' -> "kh"
                    '\u0917' -> "ġ"
                    '\u091C' -> "z"
                    '\u0921' -> "ṛ"
                    '\u0922' -> "ṛh"
                    '\u092B' -> "f"
                    '\u092F' -> "y"
                    else -> null
                }
            "bn" ->
                when (ch) {
                    '\u09A1' -> "ṛ"
                    '\u09A2' -> "ṛh"
                    '\u09AF' -> "y"
                    else -> null
                }
            else -> null
        }
}
