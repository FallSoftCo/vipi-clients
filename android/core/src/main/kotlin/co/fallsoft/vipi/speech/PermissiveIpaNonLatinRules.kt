package co.fallsoft.vipi.speech

/**
 * Clean-room non-Latin orthographic-to-IPA rule tables for Vipi's 5 non-Latin
 * transparent-orthography Piper VITS voices (`ka, mk, be, gu, mr`). Table-driven for low cyclomatic
 * complexity and mirrored identically in Swift `VipiCore`.
 */
internal object PermissiveIpaNonLatinRules {
    // 12. Georgian (ka)
    private val kaTable: Map<Char, IpaSegment> =
        mapOf(
            'ა' to IpaSegment("ɑ", true),
            'ე' to IpaSegment("ɛ", true),
            'ი' to IpaSegment("i", true),
            'ო' to IpaSegment("ɔ", true),
            'უ' to IpaSegment("u", true),
            'ბ' to IpaSegment("b", false),
            'გ' to IpaSegment("ɡ", false),
            'დ' to IpaSegment("d", false),
            'ვ' to IpaSegment("v", false),
            'ზ' to IpaSegment("z", false),
            'თ' to IpaSegment("tʰ", false),
            'კ' to IpaSegment("k", false),
            'ლ' to IpaSegment("l", false),
            'მ' to IpaSegment("m", false),
            'ნ' to IpaSegment("n", false),
            'პ' to IpaSegment("p", false),
            'ჟ' to IpaSegment("ʒ", false),
            'რ' to IpaSegment("ɾ", false),
            'ს' to IpaSegment("s", false),
            'ტ' to IpaSegment("t", false),
            'ფ' to IpaSegment("pʰ", false),
            'ქ' to IpaSegment("kʰ", false),
            'ღ' to IpaSegment("ʁ", false),
            'ყ' to IpaSegment("q", false),
            'შ' to IpaSegment("ʃ", false),
            'ჩ' to IpaSegment("tʃʰ", false),
            'ც' to IpaSegment("tsʰ", false),
            'ძ' to IpaSegment("dz", false),
            'წ' to IpaSegment("ts", false),
            'ჭ' to IpaSegment("tʃ", false),
            'ხ' to IpaSegment("χ", false),
            'ჯ' to IpaSegment("dʒ", false),
            'ჰ' to IpaSegment("h", false),
        )

    fun phonemizeGeorgian(word: String): String {
        val segs = ArrayList<IpaSegment>(word.length)
        for (ch in word) {
            val c = if (ch in '\u1C90'..'\u1CBA') (ch.code - 0x1C90 + 0x10D0).toChar() else ch
            kaTable[c]?.let { segs.add(it) }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, StressRule.Initial)
    }

    // 13. Macedonian (mk)
    private val mkTable: Map<Char, IpaSegment> =
        mapOf(
            'а' to IpaSegment("a", true),
            'е' to IpaSegment("ɛ", true),
            'ѐ' to IpaSegment("ɛ", true),
            'и' to IpaSegment("i", true),
            'ѝ' to IpaSegment("i", true),
            'о' to IpaSegment("ɔ", true),
            'у' to IpaSegment("u", true),
            'б' to IpaSegment("b", false),
            'в' to IpaSegment("v", false),
            'г' to IpaSegment("ɡ", false),
            'д' to IpaSegment("d", false),
            'ѓ' to IpaSegment("ɟ", false),
            'ж' to IpaSegment("ʒ", false),
            'з' to IpaSegment("z", false),
            'ѕ' to IpaSegment("dz", false),
            'ј' to IpaSegment("j", false),
            'к' to IpaSegment("k", false),
            'љ' to IpaSegment("ʎ", false),
            'м' to IpaSegment("m", false),
            'н' to IpaSegment("n", false),
            'њ' to IpaSegment("ɲ", false),
            'п' to IpaSegment("p", false),
            'р' to IpaSegment("r", false),
            'с' to IpaSegment("s", false),
            'т' to IpaSegment("t", false),
            'ќ' to IpaSegment("c", false),
            'ф' to IpaSegment("f", false),
            'х' to IpaSegment("x", false),
            'ц' to IpaSegment("ts", false),
            'ч' to IpaSegment("tʃ", false),
            'џ' to IpaSegment("dʒ", false),
            'ш' to IpaSegment("ʃ", false),
        )
    private val mkFinalDevoiced =
        mapOf(
            'б' to "p",
            'в' to "f",
            'г' to "k",
            'д' to "t",
            'ѓ' to "c",
            'ж' to "ʃ",
            'з' to "s",
            'ѕ' to "ts",
            'џ' to "tʃ",
        )

    fun phonemizeMacedonian(word: String): String {
        val segs = ArrayList<IpaSegment>(word.length)
        for (i in word.indices) {
            val ch = word[i]
            when {
                ch == 'л' -> {
                    val soft = i + 1 < word.length && word[i + 1] in "еиј"
                    segs.add(IpaSegment(if (soft) "l" else "ɫ", false))
                }
                i == word.lastIndex && mkFinalDevoiced[ch] != null ->
                    segs.add(IpaSegment(mkFinalDevoiced.getValue(ch), false))
                else -> mkTable[ch]?.let { segs.add(it) }
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, StressRule.Antepenultimate)
    }

    // 14. Belarusian (be)
    private val bePlainVowels =
        mapOf('а' to "a", 'о' to "ɔ", 'у' to "u", 'ы' to "ɨ", 'э' to "ɛ", 'і' to "i")
    private val beIotatedVowels = mapOf('е' to "ɛ", 'ё' to "ɔ", 'ю' to "u", 'я' to "a")
    private val beConsonants =
        mapOf(
            'б' to "b",
            'в' to "v",
            'г' to "ɣ",
            'д' to "d",
            'ж' to "ʒ",
            'з' to "z",
            'к' to "k",
            'м' to "m",
            'н' to "n",
            'п' to "p",
            'р' to "r",
            'с' to "s",
            'т' to "t",
            'ф' to "f",
            'х' to "x",
            'ц' to "ts",
            'ч' to "tʃ",
            'ш' to "ʃ",
        )
    private val beFinalDevoiced =
        mapOf('б' to "p", 'в' to "f", 'г' to "x", 'д' to "t", 'ж' to "ʃ", 'з' to "s")

    private fun isBelarusianPalatal(word: String, nextIndex: Int): Boolean =
        nextIndex < word.length && word[nextIndex] in "еёіюяь"

    private fun belarusianDigraph(word: String, index: Int): String? {
        if (word[index] != 'д' || index + 1 >= word.length) return null
        val second = word[index + 1]
        val isEnd = index + 2 == word.length
        return when (second) {
            'з' ->
                when {
                    isEnd -> "ts"
                    isBelarusianPalatal(word, index + 2) -> "dzʲ"
                    else -> "dz"
                }
            'ж' -> if (isEnd) "tʃ" else "dʒ"
            else -> null
        }
    }

    private fun belarusianConsonant(word: String, index: Int): String? {
        val ch = word[index]
        val nextPal = isBelarusianPalatal(word, index + 1)
        val base =
            if (ch == 'л') {
                if (nextPal) "l" else "ɫ"
            } else {
                (if (index == word.lastIndex) beFinalDevoiced[ch] else null) ?: beConsonants[ch]
            } ?: return null
        return if (nextPal && ch !in "жшчрц") "${base}ʲ" else base
    }

    fun phonemizeBelarusian(word: String): String {
        val segs = mutableListOf<IpaSegment>()
        var yoVowelIndex: Int? = null
        var vowelCount = 0
        var i = 0
        while (i < word.length) {
            val digraph = belarusianDigraph(word, i)
            if (digraph != null) {
                segs.add(IpaSegment(digraph, false))
                i += 2
                continue
            }
            val ch = word[i]
            val plainV = bePlainVowels[ch]
            val iotV = beIotatedVowels[ch]
            when {
                plainV != null -> {
                    segs.add(IpaSegment(plainV, true))
                    vowelCount++
                }
                iotV != null -> {
                    if (i == 0 || word[i - 1] in "аеёіоуыэюяь'") segs.add(IpaSegment("j", false))
                    segs.add(IpaSegment(iotV, true))
                    if (ch == 'ё') yoVowelIndex = vowelCount
                    vowelCount++
                }
                ch == 'ў' || ch == 'й' -> segs.add(IpaSegment(if (ch == 'ў') "w" else "j", false))
                else -> belarusianConsonant(word, i)?.let { segs.add(IpaSegment(it, false)) }
            }
            i++
        }
        val rule = yoVowelIndex?.let { StressRule.ExplicitVowel(it) } ?: StressRule.Penultimate
        return PermissiveIpaPhonemizer.applyStress(segs, rule)
    }

    // 15. Gujarati (gu) & 16. Marathi (mr) — shared Indic abugida driver.
    private data class IndicScriptConfig(
        val indVowels: Map<Char, String>,
        val consonants: Map<Char, String>,
        val nuktaConsonants: Map<Char, String>,
        val matras: Map<Char, String>,
        val virama: Char,
        val nukta: Char?,
        val anusvara: Char,
        val chandrabindu: Char,
        val visarga: Char,
        val modifiers: String,
        val velarStops: String,
        val palatalStops: String,
        val retroflexStops: String,
        val labialStops: String,
    )

    private val guConfig =
        IndicScriptConfig(
            indVowels =
                mapOf(
                    'અ' to "ə",
                    'આ' to "ɑː",
                    'ઇ' to "i",
                    'ઈ' to "iː",
                    'ઉ' to "u",
                    'ઊ' to "uː",
                    'ઋ' to "ɾu",
                    'ઍ' to "æ",
                    'એ' to "e",
                    'ઐ' to "əi",
                    'ઑ' to "ɔ",
                    'ઓ' to "o",
                    'ઔ' to "əu",
                ),
            consonants =
                mapOf(
                    'ક' to "k",
                    'ખ' to "kʰ",
                    'ગ' to "ɡ",
                    'ઘ' to "ɡʰ",
                    'ઙ' to "ŋ",
                    'ચ' to "tʃ",
                    'છ' to "tʃʰ",
                    'જ' to "dʒ",
                    'ઝ' to "dʒʰ",
                    'ઞ' to "ɲ",
                    'ટ' to "ʈ",
                    'ઠ' to "ʈʰ",
                    'ડ' to "ɖ",
                    'ઢ' to "ɖʰ",
                    'ણ' to "ɳ",
                    'ત' to "t",
                    'થ' to "tʰ",
                    'દ' to "d",
                    'ધ' to "dʰ",
                    'ન' to "n",
                    'પ' to "p",
                    'ફ' to "pʰ",
                    'બ' to "b",
                    'ભ' to "bʰ",
                    'મ' to "m",
                    'ય' to "j",
                    'ર' to "ɾ",
                    'લ' to "l",
                    'ળ' to "ɭ",
                    'વ' to "ʋ",
                    'શ' to "ʃ",
                    'ષ' to "ʂ",
                    'સ' to "s",
                    'હ' to "ɦ",
                ),
            nuktaConsonants = emptyMap(),
            matras =
                mapOf(
                    'ા' to "ɑː",
                    'િ' to "i",
                    'ી' to "iː",
                    'ુ' to "u",
                    'ૂ' to "uː",
                    'ૃ' to "ɾu",
                    'ૅ' to "æ",
                    'ે' to "e",
                    'ૈ' to "əi",
                    'ૉ' to "ɔ",
                    'ો' to "o",
                    'ૌ' to "əu",
                ),
            virama = '્',
            nukta = null,
            anusvara = 'ં',
            chandrabindu = 'ઁ',
            visarga = 'ઃ',
            modifiers = "ંઁઃ",
            velarStops = "કખગઘ",
            palatalStops = "ચછજઝ",
            retroflexStops = "ટઠડઢ",
            labialStops = "પફબભમ",
        )

    private val mrConfig =
        IndicScriptConfig(
            indVowels =
                mapOf(
                    'अ' to "ə",
                    'आ' to "ɑː",
                    'इ' to "i",
                    'ई' to "iː",
                    'उ' to "u",
                    'ऊ' to "uː",
                    'ऋ' to "ɾu",
                    'ऍ' to "æ",
                    'ॲ' to "æ",
                    'ए' to "e",
                    'ऐ' to "əi",
                    'ऑ' to "ɔ",
                    'ओ' to "o",
                    'औ' to "əu",
                ),
            consonants =
                mapOf(
                    'क' to "k",
                    'ख' to "kʰ",
                    'ग' to "ɡ",
                    'घ' to "ɡʰ",
                    'ङ' to "ŋ",
                    'च' to "tʃ",
                    'छ' to "tʃʰ",
                    'ज' to "dʒ",
                    'झ' to "dʒʰ",
                    'ञ' to "ɲ",
                    'ट' to "ʈ",
                    'ठ' to "ʈʰ",
                    'ड' to "ɖ",
                    'ढ' to "ɖʰ",
                    'ण' to "ɳ",
                    'त' to "t",
                    'थ' to "tʰ",
                    'द' to "d",
                    'ध' to "dʰ",
                    'न' to "n",
                    'प' to "p",
                    'फ' to "pʰ",
                    'ब' to "b",
                    'भ' to "bʰ",
                    'म' to "m",
                    'य' to "j",
                    'र' to "ɾ",
                    'ल' to "l",
                    'ळ' to "ɭ",
                    'व' to "ʋ",
                    'श' to "ʃ",
                    'ष' to "ʂ",
                    'स' to "s",
                    'ह' to "ɦ",
                ),
            nuktaConsonants =
                mapOf(
                    'क' to "q",
                    'ख' to "x",
                    'ग' to "ɣ",
                    'ज' to "z",
                    'ड' to "ɽ",
                    'ढ' to "ɽʰ",
                    'फ' to "f",
                ),
            matras =
                mapOf(
                    'ा' to "ɑː",
                    'ि' to "i",
                    'ी' to "iː",
                    'ु' to "u",
                    'ू' to "uː",
                    'ृ' to "ɾu",
                    'ॅ' to "æ",
                    'े' to "e",
                    'ै' to "əi",
                    'ॉ' to "ɔ",
                    'ो' to "o",
                    'ौ' to "əu",
                ),
            virama = '्',
            nukta = '़',
            anusvara = 'ं',
            chandrabindu = 'ँ',
            visarga = 'ः',
            modifiers = "ंँः",
            velarStops = "कखगघ",
            palatalStops = "चछजझ",
            retroflexStops = "टठडढ",
            labialStops = "पफबभम",
        )

    fun phonemizeGujarati(word: String): String = phonemizeIndic(word, guConfig)

    fun phonemizeMarathi(word: String): String = phonemizeIndic(word, mrConfig)

    private fun phonemizeIndic(word: String, config: IndicScriptConfig): String {
        val segs = mutableListOf<IpaSegment>()
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val indVowel = config.indVowels[ch]
            if (indVowel != null) {
                segs.add(IpaSegment(indVowel, true))
                i++
                continue
            }
            val hasNukta = config.nukta != null && word.getOrNull(i + 1) == config.nukta
            val cons = (if (hasNukta) config.nuktaConsonants[ch] else null) ?: config.consonants[ch]
            if (cons != null) {
                segs.add(IpaSegment(cons, false))
                val afterIdx = if (hasNukta) i + 2 else i + 1
                val next = word.getOrNull(afterIdx)
                val matra = next?.let { config.matras[it] }
                when {
                    next == config.virama -> i = afterIdx + 1
                    matra != null -> {
                        segs.add(IpaSegment(matra, true))
                        i = afterIdx + 1
                    }
                    else -> {
                        val atEnd =
                            afterIdx >= word.length ||
                                (afterIdx == word.lastIndex && word[afterIdx] in config.modifiers)
                        val afterVirama = i > 0 && word[i - 1] == config.virama
                        if (!(atEnd && segs.any { it.isVowel } && !afterVirama)) {
                            segs.add(IpaSegment("ə", true))
                        }
                        i = afterIdx
                    }
                }
                continue
            }
            when (ch) {
                config.anusvara ->
                    segs.add(IpaSegment(nasalForNextStop(word.getOrNull(i + 1), config), false))
                config.chandrabindu -> segs.add(IpaSegment("\u0303", false))
                config.visarga -> segs.add(IpaSegment("ɦ", false))
            }
            i++
        }
        return PermissiveIpaPhonemizer.applyStress(segs, StressRule.Initial)
    }

    private fun nasalForNextStop(next: Char?, config: IndicScriptConfig): String {
        if (next == null) return "n"
        return when {
            next in config.velarStops -> "ŋ"
            next in config.palatalStops -> "ɲ"
            next in config.retroflexStops -> "ɳ"
            next in config.labialStops -> "m"
            else -> "n"
        }
    }
}
