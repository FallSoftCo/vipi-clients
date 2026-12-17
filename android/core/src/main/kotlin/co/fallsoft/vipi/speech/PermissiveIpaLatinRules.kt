package co.fallsoft.vipi.speech

/**
 * Clean-room Latin-script orthographic-to-IPA rule tables for Vipi's 11 Latin
 * transparent-orthography Piper VITS voices (`sw, eo, sq, lv, et, cy, mt, is, af, lt, ga`).
 * Table-driven for low cyclomatic complexity and mirrored identically in Swift `VipiCore`.
 */
internal object PermissiveIpaLatinRules {
    private data class MultiRule(val literal: String, val segments: List<IpaSegment>)

    private fun rule(literal: String, ipa: String, isVowel: Boolean) =
        MultiRule(literal, listOf(IpaSegment(ipa, isVowel)))

    private fun rule2(literal: String, first: IpaSegment, second: IpaSegment) =
        MultiRule(literal, listOf(first, second))

    private fun String.matchesAt(index: Int, literal: String): Boolean =
        regionMatches(index, literal, 0, literal.length)

    private fun matchRule(word: String, index: Int, rules: List<MultiRule>): MultiRule? =
        rules.firstOrNull {
            word.matchesAt(index, it.literal)
        }

    private val defaultConsonants: Map<Char, String> =
        mapOf(
            'b' to "b",
            'c' to "k",
            'd' to "d",
            'f' to "f",
            'g' to "ɡ",
            'h' to "h",
            'j' to "j",
            'k' to "k",
            'l' to "l",
            'm' to "m",
            'n' to "n",
            'p' to "p",
            'q' to "k",
            'r' to "r",
            's' to "s",
            't' to "t",
            'v' to "v",
            'w' to "w",
            'x' to "ks",
            'y' to "j",
            'z' to "z",
        )

    private fun applyTable(
        word: String,
        multi: List<MultiRule>,
        single: Map<Char, IpaSegment>,
        stress: StressRule,
    ): String {
        val segs = mutableListOf<IpaSegment>()
        var i = 0
        while (i < word.length) {
            val hit = matchRule(word, i, multi)
            if (hit != null) {
                segs.addAll(hit.segments)
                i += hit.literal.length
            } else {
                val ch = word[i]
                val mapped = single[ch]
                if (mapped != null) {
                    segs.add(mapped)
                } else if (ch != '\'') {
                    defaultConsonants[ch]?.let { segs.add(IpaSegment(it, false)) }
                }
                i++
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, stress)
    }

    // 1. Swahili (sw)
    private val swMulti =
        listOf(
            rule("ng'", "ŋ", false),
            rule("ch", "tʃ", false),
            rule("dh", "ð", false),
            rule("gh", "ɣ", false),
            rule("kh", "x", false),
            rule("ng", "ŋɡ", false),
            rule("ny", "ɲ", false),
            rule("sh", "ʃ", false),
            rule("th", "θ", false),
        )
    private val swSingle =
        mapOf(
            'a' to IpaSegment("a", true),
            'e' to IpaSegment("ɛ", true),
            'i' to IpaSegment("i", true),
            'o' to IpaSegment("ɔ", true),
            'u' to IpaSegment("u", true),
            'c' to IpaSegment("tʃ", false),
            'j' to IpaSegment("dʒ", false),
            'r' to IpaSegment("ɾ", false),
        )

    fun phonemizeSwahili(word: String): String =
        applyTable(word, swMulti, swSingle, StressRule.Penultimate)

    // 2. Esperanto (eo)
    private val eoSingle =
        mapOf(
            'a' to IpaSegment("a", true),
            'e' to IpaSegment("e", true),
            'i' to IpaSegment("i", true),
            'o' to IpaSegment("o", true),
            'u' to IpaSegment("u", true),
            'c' to IpaSegment("ts", false),
            'ĉ' to IpaSegment("tʃ", false),
            'ĝ' to IpaSegment("dʒ", false),
            'ĥ' to IpaSegment("x", false),
            'ĵ' to IpaSegment("ʒ", false),
            'ŝ' to IpaSegment("ʃ", false),
            'ŭ' to IpaSegment("w", false),
        )

    fun phonemizeEsperanto(word: String): String =
        applyTable(word, emptyList(), eoSingle, StressRule.Penultimate)

    // 3. Albanian (sq)
    private val sqMulti =
        listOf(
            rule("dh", "ð", false),
            rule("gj", "ɟ", false),
            rule("ll", "ɫ", false),
            rule("nj", "ɲ", false),
            rule("rr", "r", false),
            rule("sh", "ʃ", false),
            rule("th", "θ", false),
            rule("xh", "dʒ", false),
            rule("zh", "ʒ", false),
        )
    private val sqSingle =
        mapOf(
            'a' to IpaSegment("a", true),
            'e' to IpaSegment("ɛ", true),
            'ë' to IpaSegment("ə", true),
            'i' to IpaSegment("i", true),
            'o' to IpaSegment("ɔ", true),
            'u' to IpaSegment("u", true),
            'y' to IpaSegment("y", true),
            'c' to IpaSegment("ts", false),
            'ç' to IpaSegment("tʃ", false),
            'q' to IpaSegment("c", false),
            'r' to IpaSegment("ɾ", false),
            'x' to IpaSegment("dz", false),
        )

    fun phonemizeAlbanian(word: String): String =
        applyTable(word, sqMulti, sqSingle, StressRule.Penultimate)

    // 4. Latvian (lv)
    private val lvMulti =
        listOf(rule("dž", "dʒ", false), rule("dz", "dz", false), rule("ie", "iɛ", true))
    private val lvSingle =
        mapOf(
            'a' to IpaSegment("a", true),
            'ā' to IpaSegment("aː", true),
            'e' to IpaSegment("ɛ", true),
            'ē' to IpaSegment("ɛː", true),
            'i' to IpaSegment("i", true),
            'ī' to IpaSegment("iː", true),
            'o' to IpaSegment("ɔ", true),
            'u' to IpaSegment("u", true),
            'ū' to IpaSegment("uː", true),
            'c' to IpaSegment("ts", false),
            'č' to IpaSegment("tʃ", false),
            'ģ' to IpaSegment("ɟ", false),
            'h' to IpaSegment("x", false),
            'ķ' to IpaSegment("c", false),
            'ļ' to IpaSegment("ʎ", false),
            'ņ' to IpaSegment("ɲ", false),
            'š' to IpaSegment("ʃ", false),
            'ž' to IpaSegment("ʒ", false),
        )

    fun phonemizeLatvian(word: String): String =
        applyTable(word, lvMulti, lvSingle, StressRule.Initial)

    // 5. Estonian (et)
    private val etVowels =
        mapOf(
            'a' to "ɑ",
            'e' to "e",
            'i' to "i",
            'o' to "o",
            'u' to "u",
            'õ' to "ɤ",
            'ä' to "æ",
            'ö' to "ø",
            'ü' to "y",
            'y' to "y",
        )
    private val etSpecialCons = mapOf('c' to "ts", 'š' to "ʃ", 'ž' to "ʒ", 'w' to "v")

    fun phonemizeEstonian(word: String): String {
        val segs = mutableListOf<IpaSegment>()
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val doubled = i + 1 < word.length && word[i + 1] == ch
            val vowel = etVowels[ch]
            val special = etSpecialCons[ch]
            val cons = defaultConsonants[ch]
            when {
                vowel != null -> {
                    segs.add(IpaSegment(if (doubled) "${vowel}ː" else vowel, true))
                    i += if (doubled) 2 else 1
                }
                special != null -> {
                    segs.add(IpaSegment(special, false))
                    i++
                }
                cons != null -> {
                    val geminate = doubled && ch in "ptkslmnrfv"
                    segs.add(IpaSegment(if (geminate) "${cons}ː" else cons, false))
                    i += if (geminate) 2 else 1
                }
                else -> i++
            }
        }
        return PermissiveIpaPhonemizer.applyStress(segs, StressRule.Initial)
    }

    // 6. Welsh (cy)
    private val cyMulti =
        listOf(
            rule("ch", "x", false),
            rule("dd", "ð", false),
            rule("ff", "f", false),
            rule("ph", "f", false),
            rule("ng", "ŋ", false),
            rule("ll", "ɬ", false),
            rule("rh", "r", false),
            rule("th", "θ", false),
            rule("ae", "ai", true),
            rule("ai", "ai", true),
            rule("au", "ai", true),
            rule("aw", "au", true),
            rule("ei", "əi", true),
            rule("eu", "əi", true),
            rule("ew", "ɛu", true),
            rule("oe", "ɔi", true),
            rule("oi", "ɔi", true),
            rule("ow", "ɔu", true),
            rule("wy", "ʊi", true),
            rule("yw", "əu", true),
        )
    private val cySingle =
        mapOf(
            'a' to IpaSegment("a", true),
            'â' to IpaSegment("aː", true),
            'e' to IpaSegment("ɛ", true),
            'ê' to IpaSegment("eː", true),
            'i' to IpaSegment("ɪ", true),
            'î' to IpaSegment("iː", true),
            'o' to IpaSegment("ɔ", true),
            'ô' to IpaSegment("oː", true),
            'u' to IpaSegment("ɨ", true),
            'û' to IpaSegment("ɨː", true),
            'ŵ' to IpaSegment("uː", true),
            'ŷ' to IpaSegment("ɨː", true),
            'f' to IpaSegment("v", false),
            'j' to IpaSegment("dʒ", false),
        )

    fun phonemizeWelsh(word: String): String {
        val segs = mutableListOf<IpaSegment>()
        var i = 0
        while (i < word.length) {
            if (word.matchesAt(i, "si") && i + 2 < word.length && word[i + 2] in "aâeêoôuûwŵ") {
                segs.add(IpaSegment("ʃ", false))
                i += 2
                continue
            }
            val hit = matchRule(word, i, cyMulti)
            if (hit != null) {
                segs.addAll(hit.segments)
                i += hit.literal.length
                continue
            }
            val ch = word[i]
            when {
                ch == 'w' -> {
                    val glide = i == 0 && i + 1 < word.length && word[i + 1] in "aâeêiîoôuûyŷ"
                    segs.add(IpaSegment(if (glide) "w" else "ʊ", !glide))
                }
                ch == 'y' -> {
                    val hasLater = (i + 1 until word.length).any { word[it] in "aâeêiîoôuûwŵyŷ" }
                    segs.add(IpaSegment(if (hasLater) "ə" else "ɨ", true))
                }
                cySingle[ch] != null -> segs.add(cySingle.getValue(ch))
                defaultConsonants[ch] != null ->
                    segs.add(IpaSegment(defaultConsonants.getValue(ch), false))
            }
            i++
        }
        return PermissiveIpaPhonemizer.applyStress(segs, StressRule.Penultimate)
    }

    // 7. Maltese (mt)
    private val mtVowels =
        mapOf(
            'a' to ("a" to false),
            'à' to ("a" to true),
            'e' to ("ɛ" to false),
            'è' to ("ɛ" to true),
            'i' to ("ɪ" to false),
            'ì' to ("ɪ" to true),
            'o' to ("ɔ" to false),
            'ò' to ("ɔ" to true),
            'u' to ("ʊ" to false),
            'ù' to ("ʊ" to true),
        )
    private val mtGhVowels =
        mapOf(
            'a' to "aː",
            'à' to "aː",
            'e' to "ɛː",
            'è' to "ɛː",
            'i' to "iː",
            'ì' to "iː",
            'o' to "ɔː",
            'ò' to "ɔː",
            'u' to "uː",
            'ù' to "uː",
        )
    private val mtCons =
        mapOf(
            'ċ' to "tʃ",
            'ġ' to "dʒ",
            'ħ' to "ħ",
            'q' to "ʔ",
            'r' to "ɾ",
            'x' to "ʃ",
            'z' to "ts",
            'ż' to "z",
        )

    fun phonemizeMaltese(word: String): String {
        val segs = mutableListOf<IpaSegment>()
        var accentedIdx: Int? = null
        var vowelCount = 0
        var i = 0
        while (i < word.length) {
            if (word.matchesAt(i, "għ")) {
                val last = segs.lastOrNull()
                val nextLong = word.getOrNull(i + 2)?.let { mtGhVowels[it] }
                if (last != null && last.isVowel && !last.ipa.endsWith("ː")) {
                    segs[segs.lastIndex] = IpaSegment("${last.ipa}ː", true)
                    i += 2
                } else if (nextLong != null) {
                    segs.add(IpaSegment(nextLong, true))
                    vowelCount++
                    i += 3
                } else {
                    i += 2
                }
                continue
            }
            if (word.matchesAt(i, "ie")) {
                segs.add(IpaSegment("iː", true))
                vowelCount++
                i += 2
                continue
            }
            if (word.matchesAt(i, "zz")) {
                segs.add(IpaSegment("tts", false))
                i += 2
                continue
            }
            val ch = word[i]
            val v = mtVowels[ch]
            if (v != null) {
                segs.add(IpaSegment(v.first, true))
                if (v.second) accentedIdx = vowelCount
                vowelCount++
            } else if (ch == 'h') {
                if (i == word.lastIndex) segs.add(IpaSegment("ħ", false))
            } else {
                (mtCons[ch] ?: defaultConsonants[ch])?.let { segs.add(IpaSegment(it, false)) }
            }
            i++
        }
        val rule = accentedIdx?.let { StressRule.ExplicitVowel(it) } ?: StressRule.Penultimate
        return PermissiveIpaPhonemizer.applyStress(segs, rule)
    }

    // 8. Icelandic (is)
    private val isMulti =
        listOf(
            rule("au", "œi", true),
            rule("ei", "ei", true),
            rule("ey", "ei", true),
            rule2("pp", IpaSegment("h", false), IpaSegment("p", false)),
            rule2("tt", IpaSegment("h", false), IpaSegment("t", false)),
            rule2("kk", IpaSegment("h", false), IpaSegment("k", false)),
            rule2("hv", IpaSegment("k", false), IpaSegment("v", false)),
            rule("hj", "ç", false),
            rule("kj", "c", false),
            rule("gj", "ɟ", false),
            rule2("ng", IpaSegment("ŋ", false), IpaSegment("ɡ", false)),
            rule2("nk", IpaSegment("ŋ", false), IpaSegment("k", false)),
        )
    private val isSingle =
        mapOf(
            'a' to listOf(IpaSegment("a", true)),
            'á' to listOf(IpaSegment("au", true)),
            'e' to listOf(IpaSegment("ɛ", true)),
            'é' to listOf(IpaSegment("j", false), IpaSegment("ɛ", true)),
            'i' to listOf(IpaSegment("ɪ", true)),
            'í' to listOf(IpaSegment("i", true)),
            'ý' to listOf(IpaSegment("i", true)),
            'o' to listOf(IpaSegment("ɔ", true)),
            'ó' to listOf(IpaSegment("ou", true)),
            'u' to listOf(IpaSegment("ʏ", true)),
            'ú' to listOf(IpaSegment("u", true)),
            'y' to listOf(IpaSegment("ɪ", true)),
            'æ' to listOf(IpaSegment("ai", true)),
            'ö' to listOf(IpaSegment("œ", true)),
            'ð' to listOf(IpaSegment("ð", false)),
            'þ' to listOf(IpaSegment("θ", false)),
            'b' to listOf(IpaSegment("p", false)),
            'd' to listOf(IpaSegment("t", false)),
            'x' to listOf(IpaSegment("xs", false)),
        )

    fun phonemizeIcelandic(word: String): String {
        val segs = mutableListOf<IpaSegment>()
        var i = 0
        while (i < word.length) {
            if (i > 0 && word.matchesAt(i, "ll")) {
                segs.add(IpaSegment("t", false))
                segs.add(IpaSegment("l", false))
                i += 2
                continue
            }
            val hit = matchRule(word, i, isMulti)
            if (hit != null) {
                segs.addAll(hit.segments)
                i += hit.literal.length
                continue
            }
            val ch = word[i]
            val prevV = i > 0 && word[i - 1] in "aáeéiíoóuúyýæö"
            val nextV = i + 1 < word.length && word[i + 1] in "aáeéiíoóuúyýæö"
            when {
                ch == 'f' ->
                    segs.add(
                        IpaSegment(if (prevV && (nextV || i == word.lastIndex)) "v" else "f", false)
                    )
                ch == 'g' -> segs.add(IpaSegment(if (prevV && nextV) "ɣ" else "ɡ", false))
                isSingle[ch] != null -> segs.addAll(isSingle.getValue(ch))
                defaultConsonants[ch] != null ->
                    segs.add(IpaSegment(defaultConsonants.getValue(ch), false))
            }
            i++
        }
        return PermissiveIpaPhonemizer.applyStress(segs, StressRule.Initial)
    }

    // 9. Afrikaans (af)
    private val afMulti =
        listOf(
            rule("aai", "ɑːi", true),
            rule("eeu", "iːu", true),
            rule("ieu", "iːu", true),
            rule("ooi", "oːi", true),
            rule("oei", "ui", true),
            rule("aa", "ɑː", true),
            rule("ee", "eː", true),
            rule("ie", "i", true),
            rule("oo", "oː", true),
            rule("uu", "yː", true),
            rule("oe", "u", true),
            rule("eu", "øː", true),
            rule("ui", "œy", true),
            rule("ei", "əi", true),
            rule("ou", "əu", true),
            rule("au", "əu", true),
            rule("ch", "x", false),
            rule("dj", "dʒ", false),
            rule("gh", "ɡ", false),
            rule("ng", "ŋ", false),
            rule2("nk", IpaSegment("ŋ", false), IpaSegment("k", false)),
            rule("sj", "ʃ", false),
            rule("tj", "tʃ", false),
        )
    private val afSingle =
        mapOf(
            'a' to IpaSegment("a", true),
            'ê' to IpaSegment("ɛː", true),
            'ë' to IpaSegment("ɛ", true),
            'i' to IpaSegment("ə", true),
            'î' to IpaSegment("iː", true),
            'ï' to IpaSegment("i", true),
            'o' to IpaSegment("ɔ", true),
            'ô' to IpaSegment("ɔː", true),
            'u' to IpaSegment("œ", true),
            'û' to IpaSegment("œː", true),
            'y' to IpaSegment("əi", true),
            'g' to IpaSegment("x", false),
            'h' to IpaSegment("ɦ", false),
            'v' to IpaSegment("f", false),
        )
    private val afPrefixes = listOf("ver", "her", "ont", "ge", "be")

    fun phonemizeAfrikaans(word: String): String {
        val hasPrefix = afPrefixes.any { word.length >= it.length + 3 && word.startsWith(it) }
        val segs = mutableListOf<IpaSegment>()
        var i = 0
        while (i < word.length) {
            val hit = matchRule(word, i, afMulti)
            if (hit != null) {
                segs.addAll(hit.segments)
                i += hit.literal.length
                continue
            }
            val ch = word[i]
            when {
                ch == 'e' -> {
                    val schwa =
                        (i == word.lastIndex && segs.any { it.isVowel }) || (hasPrefix && i <= 2)
                    segs.add(IpaSegment(if (schwa) "ə" else "ɛ", true))
                }
                ch == 'd' -> segs.add(IpaSegment(if (i == word.lastIndex) "t" else "d", false))
                ch == 'w' -> segs.add(IpaSegment(if (i == 0) "v" else "w", false))
                afSingle[ch] != null -> segs.add(afSingle.getValue(ch))
                defaultConsonants[ch] != null ->
                    segs.add(IpaSegment(defaultConsonants.getValue(ch), false))
            }
            i++
        }
        val rule = if (hasPrefix) StressRule.ExplicitVowel(1) else StressRule.Initial
        return PermissiveIpaPhonemizer.applyStress(segs, rule)
    }

    // 10. Lithuanian (lt)
    private val ltMulti =
        listOf(
            rule("ai", "aɪ", true),
            rule("au", "aʊ", true),
            rule("ei", "eɪ", true),
            rule("oi", "ɔɪ", true),
            rule("ou", "oʊ", true),
            rule("ie", "iɛ", true),
            rule("uo", "uɔ", true),
            rule("ch", "x", false),
        )
    private val ltVowelsSingle =
        mapOf(
            'a' to "a",
            'ą' to "aː",
            'e' to "ɛ",
            'ę' to "ɛː",
            'ė' to "eː",
            'į' to "iː",
            'y' to "iː",
            'o' to "oː",
            'u' to "ʊ",
            'ų' to "uː",
            'ū' to "uː",
        )
    private val ltSpecialCons = mapOf('c' to "ts", 'č' to "tʃ", 'h' to "ɣ", 'š' to "ʃ", 'ž' to "ʒ")

    fun phonemizeLithuanian(word: String): String {
        val frontVowels = "eęėiįy"
        val segs = mutableListOf<IpaSegment>()
        var i = 0
        while (i < word.length) {
            val hit = matchRule(word, i, ltMulti)
            if (hit != null) {
                segs.addAll(hit.segments)
                i += hit.literal.length
                continue
            }
            if (word.matchesAt(i, "dž") || word.matchesAt(i, "dz")) {
                val base = if (word[i + 1] == 'ž') "dʒ" else "dz"
                val pal = i + 2 < word.length && word[i + 2] in frontVowels
                segs.add(IpaSegment(if (pal) "${base}ʲ" else base, false))
                i += 2
                continue
            }
            val ch = word[i]
            val nextFront = i + 1 < word.length && word[i + 1] in frontVowels
            when {
                ch == 'i' -> {
                    val softens =
                        i > 0 &&
                            word[i - 1] !in "aąeęėiįyoųūu" &&
                            i + 1 < word.length &&
                            word[i + 1] in "aąoųūu"
                    if (!softens) segs.add(IpaSegment("ɪ", true))
                }
                ltVowelsSingle[ch] != null ->
                    segs.add(IpaSegment(ltVowelsSingle.getValue(ch), true))
                ch == 'l' -> segs.add(IpaSegment(if (nextFront) "lʲ" else "ɫ", false))
                else ->
                    (ltSpecialCons[ch] ?: defaultConsonants[ch])?.let { c ->
                        val pal = nextFront && ch != 'j' && ch != 'h'
                        segs.add(IpaSegment(if (pal) "${c}ʲ" else c, false))
                    }
            }
            i++
        }
        return PermissiveIpaPhonemizer.applyStress(segs, StressRule.Initial)
    }

    // 11. Irish (ga)
    private val gaVowelGroups =
        listOf(
            rule("aoi", "iː", true),
            rule("uío", "iː", true),
            rule("aei", "eː", true),
            rule("eai", "a", true),
            rule("eoi", "oː", true),
            rule("iai", "iə", true),
            rule("uai", "uə", true),
            rule("ae", "eː", true),
            rule("éa", "eː", true),
            rule("éi", "eː", true),
            rule("ao", "iː", true),
            rule("ío", "iː", true),
            rule("eá", "aː", true),
            rule("ái", "aː", true),
            rule("eo", "oː", true),
            rule("eó", "oː", true),
            rule("ói", "oː", true),
            rule("iú", "uː", true),
            rule("úi", "uː", true),
            rule("ia", "iə", true),
            rule("ua", "uə", true),
            rule("ea", "a", true),
            rule("ai", "a", true),
            rule("ei", "ɛ", true),
            rule("oi", "ɛ", true),
            rule("io", "ɪ", true),
            rule("ui", "ɪ", true),
            rule("iu", "ʊ", true),
        )
    private val gaSingleVowels =
        mapOf(
            'a' to "a",
            'á' to "aː",
            'e' to "ɛ",
            'é' to "eː",
            'i' to "ɪ",
            'í' to "iː",
            'o' to "ɔ",
            'ó' to "oː",
            'u' to "ʊ",
            'ú' to "uː",
        )
    private val gaEclipsis =
        listOf(
            Triple("bhf", "w", "vʲ"),
            Triple("mb", "m", "mʲ"),
            Triple("gc", "ɡ", "ɡʲ"),
            Triple("nd", "n", "nʲ"),
            Triple("ng", "ŋ", "ŋ"),
            Triple("bp", "b", "bʲ"),
            Triple("dt", "d", "dʲ"),
        )

    private fun isIrishSlender(word: String, start: Int, endExclusive: Int): Boolean {
        val prev = start > 0 && word[start - 1] in "eéií"
        val next = endExclusive < word.length && word[endExclusive] in "eéií"
        return prev || next
    }

    private fun consumeIrishLenition(
        word: String,
        index: Int,
        segs: MutableList<IpaSegment>,
    ): Int? {
        if (index + 1 >= word.length || word[index + 1] != 'h') return null
        val slender = isIrishSlender(word, index, index + 2)
        return when (word[index]) {
            'f' -> 2
            'b',
            'm' -> {
                segs.add(IpaSegment(if (slender) "vʲ" else if (index == 0) "w" else "v", false))
                2
            }
            'c' -> {
                segs.add(IpaSegment(if (slender) "ç" else "x", false))
                2
            }
            'd',
            'g' -> {
                if (index == 0) {
                    segs.add(IpaSegment(if (slender) "j" else "ɣ", false))
                } else {
                    val last = segs.lastOrNull()
                    if (last != null && last.isVowel && !last.ipa.endsWith("ː")) {
                        segs[segs.lastIndex] = IpaSegment("${last.ipa}ː", true)
                    }
                }
                2
            }
            'p' -> {
                segs.add(IpaSegment("f", false))
                2
            }
            's' -> {
                segs.add(IpaSegment(if (slender) "ç" else "h", false))
                2
            }
            't' -> {
                if (index + 2 < word.length) segs.add(IpaSegment("h", false))
                2
            }
            else -> null
        }
    }

    fun phonemizeIrish(word: String): String {
        val segs = mutableListOf<IpaSegment>()
        var i = 0
        val eclipsis = gaEclipsis.firstOrNull { word.matchesAt(0, it.first) }
        if (eclipsis != null) {
            val slender = isIrishSlender(word, 0, eclipsis.first.length)
            segs.add(IpaSegment(if (slender) eclipsis.third else eclipsis.second, false))
            i = eclipsis.first.length
        }
        while (i < word.length) {
            val hit = matchRule(word, i, gaVowelGroups)
            if (hit != null) {
                segs.addAll(hit.segments)
                i += hit.literal.length
                continue
            }
            val lenited = consumeIrishLenition(word, i, segs)
            if (lenited != null) {
                i += lenited
                continue
            }
            val ch = word[i]
            val slender = isIrishSlender(word, i, i + 1)
            when {
                gaSingleVowels[ch] != null ->
                    segs.add(IpaSegment(gaSingleVowels.getValue(ch), true))
                ch == 's' -> segs.add(IpaSegment(if (slender) "ʃ" else "s", false))
                ch == 'r' -> segs.add(IpaSegment(if (slender) "ɾʲ" else "ɾ", false))
                ch != '\'' ->
                    defaultConsonants[ch]?.let { c ->
                        val pal = slender && ch in "bcdfglmnpdt"
                        segs.add(IpaSegment(if (pal) "${c}ʲ" else c, false))
                    }
            }
            i++
        }
        return PermissiveIpaPhonemizer.applyStress(segs, StressRule.Initial)
    }
}
