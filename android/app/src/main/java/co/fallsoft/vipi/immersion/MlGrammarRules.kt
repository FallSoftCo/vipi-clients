package co.fallsoft.vipi.immersion

import java.text.Normalizer

internal data class MlFusedPronSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val stemDisp: String,
    val postpDisp: String,
    val postpGloss: String,
    val subpos: String,
    val card1: String,
    val card2: String,
)

internal data class MlIrregVerbSpec(
    val lemma: String,
    val pos: String,
    val gloss: String,
    val subpos: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class MlClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
    val cardId: String,
)

internal data class MlCaseSuffixRule(
    val suffix: String,
    val gloss: String,
    val tag: String,
    val cardId: String,
)

internal data class MlEncliticRule(
    val suffix: String,
    val display: String,
    val gloss: String,
    val role: String,
    val cardId: String,
)

internal data class MlDerivRule(
    val suffix: String,
    val display: String,
    val label: String,
    val outPos: String,
)

internal data class MlPluralRule(
    val suffix: String,
    val display: String,
    val repl: String,
)

internal data class MlVerbEndingRule(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
    val cardId: String,
)

/**
 * Static Malayalam (`ml`, മലയാളം + ISO-15919) chillu + ZWNJ/ZWJ normalization, romanizer, ZERO-PNG
 * verb tables, 7 cases + gemination sandhi, and construction detector.
 */
internal object MlGrammarRules {
    const val ML_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT) · Tatoeba (CC BY 2.0 FR)"

    const val CHANDRAKKALA: Char = '\u0d4d'

    val CHILLU_SET: Set<Char> = setOf('ൺ', 'ൻ', 'ർ', 'ൽ', 'ൾ', 'ൿ')

    val TOKEN_RE_ML =
        Regex(
            """[\u0D00-\u0D7F\u200c\u200d]++|[0-9൦-൯]++(?:[.,][0-9൦-൯]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_ML = Regex("""^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++$""")
    val NUM_RE_ML = Regex("""^[0-9൦-൯]++(?:[.,][0-9൦-൯]++)*+$""")
    val ML_CHAR_RE = Regex("""[\u0D00-\u0D7F]""")

    private val LEGACY_CHILLU_MAP: List<Pair<String, String>> =
        listOf(
            "\u0d23\u0d4d\u200d" to "\u0d7a",
            "\u0d28\u0d4d\u200d" to "\u0d7b",
            "\u0d30\u0d4d\u200d" to "\u0d7c",
            "\u0d32\u0d4d\u200d" to "\u0d7d",
            "\u0d33\u0d4d\u200d" to "\u0d7e",
            "\u0d15\u0d4d\u200d" to "\u0d7f",
        )

    private val INDEP_V: Map<Char, String> =
        mapOf(
            'അ' to "a",
            'ആ' to "ā",
            'ഇ' to "i",
            'ഈ' to "ī",
            'ഉ' to "u",
            'ഊ' to "ū",
            'ഋ' to "ṛ",
            'എ' to "e",
            'ഏ' to "ē",
            'ഐ' to "ai",
            'ഒ' to "o",
            'ഓ' to "ō",
            'ഔ' to "au",
        )
    private val MATRA_V: Map<Char, String> =
        mapOf(
            'ാ' to "ā",
            'ി' to "i",
            'ീ' to "ī",
            'ു' to "u",
            'ൂ' to "ū",
            'ൃ' to "ṛ",
            'െ' to "e",
            'േ' to "ē",
            'ൈ' to "ai",
            'ൊ' to "o",
            'ോ' to "ō",
            'ൌ' to "au",
            'ൗ' to "au",
        )
    private val CONS: Map<Char, String> =
        mapOf(
            'ക' to "k",
            'ഖ' to "kh",
            'ഗ' to "g",
            'ഘ' to "gh",
            'ങ' to "ṅ",
            'ച' to "c",
            'ഛ' to "ch",
            'ജ' to "j",
            'ഝ' to "jh",
            'ഞ' to "ñ",
            'ട' to "ṭ",
            'ഠ' to "ṭh",
            'ഡ' to "ḍ",
            'ഢ' to "ḍh",
            'ണ' to "ṇ",
            'ത' to "t",
            'ഥ' to "th",
            'ദ' to "d",
            'ധ' to "dh",
            'ന' to "n",
            'പ' to "p",
            'ഫ' to "ph",
            'ബ' to "b",
            'ഭ' to "bh",
            'മ' to "m",
            'യ' to "y",
            'ര' to "r",
            'റ' to "ṟ",
            'ല' to "l",
            'ള' to "ḷ",
            'ഴ' to "ḻ",
            'വ' to "v",
            'ശ' to "ś",
            'ഷ' to "ṣ",
            'സ' to "s",
            'ഹ' to "h",
        )
    private val CHILLUS: Map<Char, String> =
        mapOf('ൺ' to "ṇ", 'ൻ' to "n", 'ർ' to "r", 'ൽ' to "l", 'ൾ' to "ḷ", 'ൿ' to "k")

    fun translateMalayalamDigits(raw: String): String =
        buildString(raw.length) {
            for (c in raw) {
                if (c in '൦'..'൯') append(('0'.code + (c.code - '൦'.code)).toChar()) else append(c)
            }
        }

    fun normMl(s: String): String {
        var t = s.trim()
        for ((legacy, atomic) in LEGACY_CHILLU_MAP) t = t.replace(legacy, atomic)
        t = Normalizer.normalize(t, Normalizer.Form.NFC)
        for ((legacy, atomic) in LEGACY_CHILLU_MAP) t = t.replace(legacy, atomic)
        t = t.replace("\u0d7b\u0d31", "\u0d28\u0d4d\u0d31")
        return t.replace("\u200d", "").replace("\u200c", "")
    }

    fun foldMl(s: String): String = V2GrammarPackEngine.collapseWhitespace(normMl(s))

    fun romanizeMl(word: String): String {
        val s = normMl(word)
        if (s.isEmpty()) return ""
        val out = StringBuilder(s.length * 2)
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            val cRom = CONS[ch]
            if (cRom != null) {
                i = appendConsonantMl(s, i, n, cRom, out)
            } else {
                appendNonConsonantMl(ch, out)
                i += 1
            }
        }
        return out.toString()
    }

    private fun appendConsonantMl(
        s: String,
        i: Int,
        n: Int,
        cRom: String,
        out: StringBuilder,
    ): Int {
        if (i + 1 < n && s[i + 1] == CHANDRAKKALA) {
            out.append(cRom)
            return i + 2
        }
        val mv = if (i + 1 < n) MATRA_V[s[i + 1]] else null
        if (mv != null) {
            out.append(cRom).append(mv)
            return i + 2
        }
        out.append(cRom).append('a')
        return i + 1
    }

    private fun appendNonConsonantMl(ch: Char, out: StringBuilder) {
        val chillu = CHILLUS[ch]
        val iv = INDEP_V[ch]
        when {
            chillu != null -> out.append(chillu)
            iv != null -> out.append(iv)
            ch == 'ം' -> out.append("ṁ")
            ch == 'ഃ' -> out.append("ḥ")
            ch == '\u0d4e' -> out.append('r')
            ch in '൦'..'൯' -> out.append(('0'.code + (ch.code - '൦'.code)).toChar())
            ch in '0'..'9' -> out.append(ch)
        }
    }

    val FUSED_PRON_ML: Map<String, MlFusedPronSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                എന്നെ|pron|ഞാൻ|me (acc.)|എൻ|എ|acc.|1sg acc|ml:case:acc_inst|ml:pron:clusivity
                എനിക്ക്|pron|ഞാൻ|to me / I have-feel|എനി|ക്ക്|dat.|1sg dat|ml:case:dat_ku|ml:pron:clusivity
                എന്റെ|pron|ഞാൻ|my / mine|എൻ|ന്റെ|gen.|1sg gen|ml:case:gen_loc|ml:ortho:chillu
                എന്നോട്|pron|ഞാൻ|to / with me (soc.)|എൻ|ഓട്|soc.|1sg soc|ml:case:acc_inst|ml:pron:clusivity
                എന്നാൽ|pron|ഞാൻ|by me (or ‘however’)|എൻ|ആൽ|inst.|1sg inst|ml:case:acc_inst|ml:conj:core
                നമ്മളെ|pron|നമ്മൾ|us (inclusive acc.)|നമ്മൾ|എ|acc.|1pl.incl acc|ml:pron:clusivity|ml:case:acc_inst
                നമുക്ക്|pron|നമ്മൾ|to us / let’s! (incl.)|നമു|ക്ക്|dat.|1pl.incl dat|ml:pron:clusivity|ml:case:dat_ku
                നമ്മുടെ|pron|നമ്മൾ|our (inclusive!)|നമ്മ|ഉടെ|gen.|1pl.incl gen|ml:pron:clusivity|ml:case:gen_loc
                നമ്മോട്|pron|നമ്മൾ|with us (inclusive)|നമ്മ|ഓട്|soc.|1pl.incl soc|ml:pron:clusivity|ml:case:acc_inst
                ഞങ്ങളെ|pron|ഞങ്ങൾ|us (exclusive acc.)|ഞങ്ങൾ|എ|acc.|1pl.excl acc|ml:pron:clusivity|ml:case:acc_inst
                ഞങ്ങൾക്ക്|pron|ഞങ്ങൾ|to us (exclusive!)|ഞങ്ങൾ|ക്ക്|dat.|1pl.excl dat|ml:pron:clusivity|ml:case:dat_ku
                ഞങ്ങളുടെ|pron|ഞങ്ങൾ|our (exclusive!)|ഞങ്ങൾ|ഉടെ|gen.|1pl.excl gen|ml:pron:clusivity|ml:case:gen_loc
                നിന്നെ|pron|നീ|you (2sg acc.)|നിൻ|എ|acc.|2sg acc|ml:case:acc_inst|ml:polite:thankal_ningal
                നിനക്ക്|pron|നീ|to you (2sg)|നിന|ക്ക്|dat.|2sg dat|ml:case:dat_ku|ml:polite:thankal_ningal
                നിന്റെ|pron|നീ|your (2sg)|നിൻ|ന്റെ|gen.|2sg gen|ml:case:gen_loc|ml:polite:thankal_ningal
                നിന്നോട്|pron|നീ|with / to you (2sg)|നിൻ|ഓട്|soc.|2sg soc|ml:case:acc_inst|ml:polite:thankal_ningal
                നിങ്ങളെ|pron|നിങ്ങൾ|you (polite/pl. acc.)|നിങ്ങൾ|എ|acc.|2pl/hon acc|ml:polite:thankal_ningal|ml:case:acc_inst
                നിങ്ങൾക്ക്|pron|നിങ്ങൾ|to you (polite/pl.)|നിങ്ങൾ|ക്ക്|dat.|2pl/hon dat|ml:polite:thankal_ningal|ml:case:dat_ku
                നിങ്ങളുടെ|pron|നിങ്ങൾ|your (polite/pl.)|നിങ്ങൾ|ഉടെ|gen.|2pl/hon gen|ml:polite:thankal_ningal|ml:case:gen_loc
                നിങ്ങളോട്|pron|നിങ്ങൾ|with / to you (polite)|നിങ്ങൾ|ഓട്|soc.|2pl/hon soc|ml:polite:thankal_ningal|ml:case:acc_inst
                താങ്കളെ|pron|താങ്കൾ|you (formal hon. acc.)|താങ്കൾ|എ|acc.|formal acc|ml:polite:thankal_ningal|ml:case:acc_inst
                താങ്കൾക്ക്|pron|താങ്കൾ|to you (formal hon.)|താങ്കൾ|ക്ക്|dat.|formal dat|ml:polite:thankal_ningal|ml:case:dat_ku
                താങ്കളുടെ|pron|താങ്കൾ|your (formal hon.)|താങ്കൾ|ഉടെ|gen.|formal gen|ml:polite:thankal_ningal|ml:case:gen_loc
                അവനെ|pron|അവൻ|him (acc.)|അവൻ|എ|acc.|3sg.m acc|ml:case:acc_inst|ml:ortho:chillu
                അവന്|pron|അവൻ|to him|അവൻ|ന്|dat.|3sg.m dat|ml:case:dat_ku|ml:ortho:chillu
                അവന്റെ|pron|അവൻ|his (gen.)|അവൻ|ന്റെ|gen.|3sg.m gen|ml:case:gen_loc|ml:ortho:chillu
                അവനോട്|pron|അവൻ|to / with him|അവൻ|ഓട്|soc.|3sg.m soc|ml:case:acc_inst|ml:ortho:chillu
                അവളെ|pron|അവൾ|her (acc.)|അവൾ|എ|acc.|3sg.f acc|ml:case:acc_inst|ml:ortho:chillu
                അവൾക്ക്|pron|അവൾ|to her|അവൾ|ക്ക്|dat.|3sg.f dat|ml:case:dat_ku|ml:ortho:chillu
                അവളുടെ|pron|അവൾ|her (gen.)|അവൾ|ഉടെ|gen.|3sg.f gen|ml:case:gen_loc|ml:ortho:chillu
                അവരെ|pron|അവർ|them / hon. (acc.)|അവർ|എ|acc.|3pl/hon acc|ml:case:acc_inst|ml:ortho:chillu
                അവർക്ക്|pron|അവർ|to them / hon.|അവർ|ക്ക്|dat.|3pl/hon dat|ml:case:dat_ku|ml:ortho:chillu
                അവരുടെ|pron|അവർ|their / hon. (gen.)|അവർ|ഉടെ|gen.|3pl/hon gen|ml:case:gen_loc|ml:ortho:chillu
                അതിനെ|pron|അത്|that / it (acc.)|അതിൻ|എ|acc.|3sg.n acc|ml:case:acc_inst|ml:pron:clusivity
                അതിന്|pron|അത്|to/for that|അതി|ന്|dat.|3sg.n dat|ml:case:dat_ku|ml:pron:clusivity
                അതിന്റെ|pron|അത്|its (gen.)|അതിൻ|ന്റെ|gen.|3sg.n gen|ml:case:gen_loc|ml:pron:clusivity
                ഇതിനെ|pron|ഇത്|this (acc.)|ഇതിൻ|എ|acc.|3sg.n acc|ml:case:acc_inst|ml:pron:clusivity
                ഇതിന്|pron|ഇത്|to/for this|ഇതി|ന്|dat.|3sg.n dat|ml:case:dat_ku|ml:pron:clusivity
                തന്റെ|pron|താൻ|one’s own / your (peer)|തൻ|ന്റെ|gen.|refl/peer gen|ml:case:gen_loc|ml:polite:thankal_ningal
                തനിക്ക്|pron|താൻ|to oneself / to you|തനി|ക്ക്|dat.|refl/peer dat|ml:case:dat_ku|ml:polite:thankal_ningal
                ആർക്ക്|pron|ആര്|to whom?|ആർ|ക്ക്|dat.|q dat|ml:case:dat_ku|ml:part:question
                ആരെ|pron|ആര്|whom?|ആർ|എ|acc.|q acc|ml:case:acc_inst|ml:part:question
                """
            )
            .associate {
                it[0] to
                    MlFusedPronSpec(
                        pos = it[1],
                        lemma = it[2],
                        gloss = it[3],
                        stemDisp = it[4],
                        postpDisp = it[5],
                        postpGloss = it[6],
                        subpos = it[7],
                        card1 = it[8],
                        card2 = it[9],
                    )
            }

    val IRREG_VERBS_ML: Map<String, MlIrregVerbSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ആണ്|ആകുക|aux|is / am / are (copula)|equational copula (0-PNG!)|tense=pres,png_agreement=none|ml:verb:copula_split
                ആണോ|ആകുക|aux|is it / are you? (+ -ഓ Q)|copula + -ഓ Q|tense=pres,q=yes,png_agreement=none|ml:part:question
                ആയിരുന്നു|ആകുക|aux|was / were (0-PNG!)|past copula (0-PNG!)|tense=past,png_agreement=none|ml:verb:copula_split
                ആയിരിക്കും|ആകുക|aux|will be / probably|fut copula (0-PNG!)|tense=fut,png_agreement=none|ml:verb:zero_png
                അല്ല|ആകുക|aux|is NOT (equational neg.)|neg copula|neg=yes,png_agreement=none|ml:verb:copula_split
                അല്ലേ|ആകുക|part|isn’t it / right?|tag question|q=yes|ml:register:spoken
                ഉണ്ട്|ഉണ്ട്|aux|exists / there is / have|existential copula (0-PNG!)|tense=pres,png_agreement=none|ml:verb:copula_split
                ഉണ്ടോ|ഉണ്ട്|aux|is there / do you have?|existential + -ഓ Q|tense=pres,q=yes,png_agreement=none|ml:part:question
                ഉണ്ടായിരുന്നു|ഉണ്ട്|aux|there was / had|past existential|tense=past,png_agreement=none|ml:verb:copula_split
                ഇല്ല|ഇല്ല|part|no / is not / have not|existential/verbal neg|neg=yes|ml:verb:copula_split
                വന്നു|വരിക|verb|came (all persons: 0-PNG!)|past (0-PNG)|tense=past,png_agreement=none|ml:verb:zero_png
                വരുന്നു|വരിക|verb|come / is coming (0-PNG!)|present (0-PNG)|tense=pres,png_agreement=none|ml:verb:zero_png
                വരും|വരിക|verb|will come (all persons!)|future (0-PNG)|tense=fut,png_agreement=none|ml:verb:zero_png
                വന്നോ|വരിക|verb|did (you/he/they) come?|past + -ഓ Q|tense=past,q=yes,png_agreement=none|ml:part:question
                വന്നില്ല|വരിക|verb|did not come (0-PNG!)|past neg|tense=past,neg=yes,png_agreement=none|ml:verb:copula_split
                വന്നാൽ|വരിക|verb|if (one) comes|conditional (-ആൽ)|mood=cond|ml:form:nonfin
                വരൂ|വരിക|verb|please come! (-ഊ)|polite imp (-ഊ)|mood=imp,polite=ningal|ml:polite:thankal_ningal
                വാ|വരിക|verb|come! (2sg നീ)|intimate imp|mood=imp|ml:polite:thankal_ningal
                പോയി|പോകുക|verb|went (all persons: 0-PNG!)|past (0-PNG)|tense=past,png_agreement=none|ml:verb:zero_png
                പോകുന്നു|പോകുക|verb|go / is going (0-PNG!)|present (0-PNG)|tense=pres,png_agreement=none|ml:verb:zero_png
                പോകും|പോകുക|verb|will go (all persons!)|future (0-PNG)|tense=fut,png_agreement=none|ml:verb:zero_png
                പോകാം|പോകുക|verb|let’s go! / can go|hortative/abil (-ആം)|mood=hort,png_agreement=none|ml:verb:modal
                പോയില്ല|പോകുക|verb|did not go (0-PNG!)|past neg|tense=past,neg=yes,png_agreement=none|ml:verb:copula_split
                ചെയ്തു|ചെയ്യുക|verb|did (all persons: 0-PNG!)|past (0-PNG)|tense=past,png_agreement=none|ml:verb:zero_png
                ചെയ്യുന്നു|ചെയ്യുക|verb|do / is doing (0-PNG!)|present (0-PNG)|tense=pres,png_agreement=none|ml:verb:zero_png
                ചെയ്യും|ചെയ്യുക|verb|will do (all persons!)|future (0-PNG)|tense=fut,png_agreement=none|ml:verb:zero_png
                ചെയ്യൂ|ചെയ്യുക|verb|please do! (-ഊ)|polite imp (-ഊ)|mood=imp,polite=ningal|ml:polite:thankal_ningal
                പറഞ്ഞു|പറയുക|verb|said / told (0-PNG!)|past (0-PNG)|tense=past,png_agreement=none|ml:verb:zero_png
                പറയുന്നു|പറയുക|verb|say / is saying (0-PNG!)|present (0-PNG)|tense=pres,png_agreement=none|ml:verb:zero_png
                പറയൂ|പറയുക|verb|please tell! (-ഊ)|polite imp (-ഊ)|mood=imp,polite=ningal|ml:polite:thankal_ningal
                കണ്ടു|കാണുക|verb|saw (all persons: 0-PNG!)|past (0-PNG)|tense=past,png_agreement=none|ml:verb:zero_png
                കാണാം|കാണുക|verb|see you! / let’s see|hortative (-ആം)|mood=hort,png_agreement=none|ml:register:spoken
                തന്നു|തരിക|verb|gave (to 1st/2nd, 0-PNG!)|past (0-PNG)|tense=past,png_agreement=none|ml:verb:zero_png
                തരൂ|തരിക|verb|please give! (-ഊ)|polite imp (-ഊ)|mood=imp,polite=ningal|ml:polite:thankal_ningal
                ഇരിക്കൂ|ഇരിക്കുക|verb|please sit! (-ഊ)|polite imp (-ഊ)|mood=imp,polite=ningal|ml:polite:thankal_ningal
                അറിയാം|അറിയുക|verb|know (+ dative!)|abil/experiencer|modal=know,png_agreement=none|ml:verb:modal
                അറിയില്ല|അറിയുക|verb|don’t know (+ dative!)|neg experiencer|neg=yes,png_agreement=none|ml:verb:copula_split
                വേണം|വേണം|aux|want / need / must|modal|modal=need|ml:verb:modal
                വേണ്ട|വേണ്ട|aux|don’t want / don’t!|neg modal|neg=yes,mood=imp|ml:verb:modal
                കഴിയും|കഴിയുക|aux|can / able (+ dat)|modal|modal=can|ml:verb:modal
                പറ്റും|പറ്റുക|aux|possible / can (spoken)|spoken modal|modal=can|ml:register:spoken
                പറ്റില്ല|പറ്റുക|aux|can’t / impossible|spoken neg modal|neg=yes|ml:register:spoken
                ഉണ്ടായ|ഉണ്ടാകുക|verb|occurred / that arose|past rel ptcp|tense=past,form=part|ml:form:nonfin
                കറുത്ത|കറുക്കുക|adj|black / dark|rel ptcp adj||ml:pos:adj
                """
            )
            .associate {
                it[0] to
                    MlIrregVerbSpec(
                        lemma = it[1],
                        pos = it[2],
                        gloss = it[3],
                        subpos = it[4],
                        features = V2GrammarPackEngine.parseFeatMap(it[5]),
                        cardId = it[6],
                    )
            }

    val CLOSED_ML: Map<String, MlClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ഞാൻ|pron|ഞാൻ|I (chillu -ൻ!)|1sg|ml:ortho:chillu
                നമ്മൾ|pron|നമ്മൾ|we (inclusive: you & I!)|1pl.incl|ml:pron:clusivity
                നാം|pron|നാം|we (inclusive literary)|1pl.incl|ml:pron:clusivity
                ഞങ്ങൾ|pron|ഞങ്ങൾ|we (exclusive: not you!)|1pl.excl|ml:pron:clusivity
                നീ|pron|നീ|you (intimate sg.)|2sg|ml:polite:thankal_ningal
                താൻ|pron|താൻ|you (friendly peer) / self|2sg peer / refl|ml:polite:thankal_ningal
                നിങ്ങൾ|pron|നിങ്ങൾ|you (polite / plural)|2pl/hon|ml:polite:thankal_ningal
                താങ്കൾ|pron|താങ്കൾ|you (formal honorific)|formal hon|ml:polite:thankal_ningal
                അവൻ|pron|അവൻ|he (that man, chillu -ൻ)|3sg m|ml:ortho:chillu
                ഇവൻ|pron|ഇവൻ|he (this man)|3sg m prox|ml:ortho:chillu
                അവൾ|pron|അവൾ|she (that woman, chillu -ൾ)|3sg f|ml:ortho:chillu
                ഇവൾ|pron|ഇവൾ|she (this woman)|3sg f prox|ml:ortho:chillu
                അവർ|pron|അവർ|they / he-she (hon., chillu -ർ)|3pl/hon|ml:ortho:chillu
                ഇവർ|pron|ഇവർ|they / he-she (hon. prox)|3pl/hon|ml:ortho:chillu
                അത്|pron|അത്|that / it|3sg n|ml:pron:clusivity
                ഇത്|pron|ഇത്|this / it|3sg n prox|ml:pron:clusivity
                ഈ|det|ഈ|this / these|prox det|ml:pron:clusivity
                ആ|det|ആ|that / those|dist det|ml:pron:clusivity
                ഒരു|det|ഒരു|one / a|indef art|ml:pos:propn_num
                ഏത്|det|ഏത്|which?|q det|ml:part:question
                എന്ത്|pron|എന്ത്|what?|q|ml:part:question
                എന്താ|pron|എന്ത്|what is it? (= എന്താണ്)|spoken q|ml:register:spoken
                എന്താണ്|pron|എന്ത്|what is (it)?|എന്ത്+ആണ്|ml:part:question
                ആര്|pron|ആര്|who?|q|ml:part:question
                ആരാ|pron|ആര്|who is it? (= ആരാണ്)|spoken q|ml:register:spoken
                എവിടെ|adv|എവിടെ|where?|q|ml:part:question
                എവിടെയാ|adv|എവിടെ|where is (it)? (spoken)|spoken q|ml:register:spoken
                എപ്പോൾ|adv|എപ്പോൾ|when?|q|ml:part:question
                എങ്ങനെ|adv|എങ്ങനെ|how?|q|ml:part:question
                എന്തുകൊണ്ട്|adv|എന്തുകൊണ്ട്|why?|q|ml:part:question
                എന്തിനാ|adv|എന്തിന്|why / what for? (spoken)|spoken q|ml:register:spoken
                എത്ര|det|എത്ര|how much / how many?|q|ml:part:question
                അതെ|intj|അതെ|yes / that’s right|affirm|ml:polite:chat
                ശരി|intj|ശരി|okay / alright / right|affirm|ml:polite:chat
                നന്ദി|noun|നന്ദി|thank you|polite|ml:polite:chat
                നമസ്കാരം|intj|നമസ്കാരം|hello / greetings|polite|ml:polite:chat
                സുഖമാണോ|noun|സുഖം|how are you? (‘is it well?’)|സുഖം+ആണ്+ഓ|ml:polite:chat
                കുഴപ്പമില്ല|noun|കുഴപ്പം|no problem / not bad!|കുഴപ്പം+ഇല്ല|ml:polite:chat
                സാരമില്ല|intj|സാരമില്ല|never mind / it’s okay|reassurance|ml:polite:chat
                ദയവായി|adv|ദയവായി|please / kindly|polite|ml:polite:thankal_ningal
                വളരെ|adv|വളരെ|very / much|degree|ml:pos:adv
                കുറച്ച്|adv|കുറച്ച്|a little / some|quant|ml:pos:adv
                ഇപ്പോൾ|adv|ഇപ്പോൾ|now|temp|ml:pos:adv
                ഇപ്പോ|adv|ഇപ്പോൾ|now (spoken)|spoken temp|ml:register:spoken
                ഇന്ന്|adv|ഇന്ന്|today|temp|ml:pos:adv
                ഇന്നലെ|adv|ഇന്നലെ|yesterday|temp|ml:pos:adv
                നാളെ|adv|നാളെ|tomorrow|temp|ml:pos:adv
                ഇവിടെ|adv|ഇവിടെ|here|place|ml:pos:adv
                അവിടെ|adv|അവിടെ|there|place|ml:pos:adv
                പിന്നീട്|adv|പിന്നീട്|later / afterwards|temp|ml:pos:adv
                പിന്നെ|adv|പിന്നെ|then / by the way|discourse|ml:register:spoken
                ഉം|conj|ഉം|and / also (-ഉം clitic)|coord/focus|ml:part:clitics
                പക്ഷേ|conj|പക്ഷേ|but / however|advers|ml:conj:core
                അല്ലെങ്കിൽ|conj|അല്ലെങ്കിൽ|or / otherwise|coord|ml:conj:core
                എന്ന്|conj_sub|എന്ന്|that (quotative)|quot|ml:conj:core
                എന്ന|part|എന്ന|called / that (attrib.)|quot rel|ml:conj:core
                കൂടെ|prep|കൂടെ|with / along (+ gen)|postp|ml:case:gen_loc
                വേണ്ടി|prep|വേണ്ടി|for (+ dat -ന്/-ക്ക്)|postp|ml:case:dat_ku
                ശേഷം|prep|ശേഷം|after (+ dat/past)|postp|ml:case:dat_ku
                മുമ്പ്|prep|മുമ്പ്|before|postp|ml:case:dat_ku
                മുകളിൽ|prep|മുകളിൽ|on / above|postp|ml:case:gen_loc
                താഴെ|prep|താഴെ|under / below|postp|ml:case:gen_loc
                അടുത്ത്|prep|അടുത്ത്|near|postp|ml:case:gen_loc
                കുറിച്ച്|prep|കുറിച്ച്|about (+ acc -എ)|postp|ml:case:acc_inst
                ഒന്ന്|num|ഒന്ന്|one / please (softener)|card|ml:pos:propn_num
                രണ്ട്|num|രണ്ട്|two|card|ml:pos:propn_num
                മൂന്ന്|num|മൂന്ന്|three|card|ml:pos:propn_num
                നാല്|num|നാല്|four|card|ml:pos:propn_num
                അഞ്ച്|num|അഞ്ച്|five|card|ml:pos:propn_num
                നല്ല|adj|നല്ല|good / nice||ml:pos:adj
                പുതിയ|adj|പുതിയ|new||ml:pos:adj
                വലിയ|adj|വലിയ|big / great||ml:pos:adj
                ചെറിയ|adj|ചെറിയ|small||ml:pos:adj
                ട്ടോ|part|കേട്ടോ|okay / mind you! (chat)|chat tag|ml:register:spoken
                ൽ|prep|ഇൽ|in / at (-ഇൽ locative)|loc suffix|ml:case:gen_loc
                മാത്രമല്ല|adv|മാത്രം|not only that|മാത്രം+അല്ല|ml:verb:copula_split
                പിന്നാലെ|prep|പിന്നാലെ|behind / right after|postp|ml:case:gen_loc
                മുന്നിൽ|prep|മുന്നിൽ|in front of|postp|ml:case:gen_loc
                ഏതാനും|det|ഏതാനും|a few / some|quant|ml:pos:adj
                എന്നിവ|pron|എന്നിവ|and so on / these things|quot pl|ml:conj:core
                എന്നിവർ|pron|എന്നിവർ|and others (human)|quot hum pl|ml:conj:core
                പുറമേ|prep|പുറമേ|besides / outside|postp|ml:case:dat_ku
                ഗവൺമെന്റ്|noun|ഗവൺമെന്റ്|government|loan|ml:ortho:chillu
                പ്രസിഡന്റ്|noun|പ്രസിഡന്റ്|president|loan|ml:ortho:chillu
                സുപ്രീം|adj|സുപ്രീം|supreme|loan|ml:pos:adj
                കേസ്|noun|കേസ്|case|loan|ml:pos:noun
                തെരഞ്ഞെടുപ്പ്|noun|തെരഞ്ഞെടുപ്പ്|election||ml:pos:noun
                ട്രെയിനർ|noun|ട്രെയിനർ|trainer|loan|ml:ortho:chillu
                """
            )
            .associate { it[0] to MlClosedSpec(it[1], it[2], it[3], it[4], it[5]) }

    val CASE_SUFFIXES_ML: List<MlCaseSuffixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ിൽനിന്ന്|ablative (‘from’)|abl|ml:case:gen_loc
                യിലേക്ക്|allative (‘towards/into’)|dat|ml:case:dat_ku
                ിലേക്ക്|allative (‘into’)|dat|ml:case:dat_ku
                ത്തിന്റെ|genitive (-ം→-ത്തിന്റെ)|gen|ml:case:gen_loc
                ത്തിന്|dative (-ം→-ത്തിന്)|dat|ml:case:dat_ku
                ത്തിൽ|locative (-ം→-ത്തിൽ)|loc|ml:case:gen_loc
                ത്തോട്|sociative (-ം→-ത്തോട്)|soc|ml:case:acc_inst
                ത്താൽ|instrumental (-ം→-ത്താൽ)|inst|ml:case:acc_inst
                ത്തെ|accusative (-ം→-ത്തെ)|acc|ml:case:acc_inst
                യുടെ|genitive (-ഉടെ)|gen|ml:case:gen_loc
                ുടെ|genitive (-ഉടെ)|gen|ml:case:gen_loc
                ിന്റെ|genitive (-ന്റെ)|gen|ml:case:gen_loc
                ന്റെ|genitive (-ന്റെ)|gen|ml:case:gen_loc
                യ്ക്ക്|dative (-ക്ക്)|dat|ml:case:dat_ku
                ക്ക്|dative (-ക്ക്)|dat|ml:case:dat_ku
                ിന്|dative (-ന്)|dat|ml:case:dat_ku
                ന്|dative (-ന്)|dat|ml:case:dat_ku
                യോട്|sociative (‘with/to’)|soc|ml:case:acc_inst
                ോട്|sociative (‘with/to’)|soc|ml:case:acc_inst
                യാൽ|instrumental (-ആൽ)|inst|ml:case:acc_inst
                ാൽ|instrumental (-ആൽ)|inst|ml:case:acc_inst
                യിൽ|locative (-ഇൽ)|loc|ml:case:gen_loc
                ിൽ|locative (-ഇൽ)|loc|ml:case:gen_loc
                യെ|accusative (-എ)|acc|ml:case:acc_inst
                ിനെ|accusative (-ഇനെ)|acc|ml:case:acc_inst
                െ|accusative (-എ)|acc|ml:case:acc_inst
                """
            )
            .map { MlCaseSuffixRule(it[0], it[1], it[2], it[3]) }

    val ENCLITICS_ML: List<MlEncliticRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                യാണോ|ആണോ|is it? (ആണ് + -ഓ Q)|copula_q|ml:part:question
                മാണോ|ആണോ|is it? (-ം + ആണ് + -ഓ Q)|copula_q|ml:part:question
                ആണോ|ആണോ|is it? (ആണ് + -ഓ Q)|copula_q|ml:part:question
                യാണ്|ആണ്|is (equational copula)|copula|ml:verb:copula_split
                മാണ്|ആണ്|is (-ം + ആണ്)|copula|ml:verb:copula_split
                ാണ്|ആണ്|is (equational copula)|copula|ml:verb:copula_split
                യല്ലേ|അല്ലേ|isn’t it? (tag Q)|q_clitic|ml:part:question
                ല്ലേ|അല്ലേ|isn’t it? (tag Q)|q_clitic|ml:part:question
                യല്ല|അല്ല|is NOT (equational neg.)|neg_copula|ml:verb:copula_split
                മല്ല|അല്ല|is NOT (-ം + അല്ല)|neg_copula|ml:verb:copula_split
                ല്ല|അല്ല|is NOT|neg_copula|ml:verb:copula_split
                യില്ല|ഇല്ല|not / none (-ഇല്ല)|neg|ml:verb:copula_split
                മില്ല|ഇല്ല|no / none (-ം + ഇല്ല)|neg|ml:verb:copula_split
                മുണ്ട്|ഉണ്ട്|exists / has (-ം + ഉണ്ട്)|exist_copula|ml:verb:copula_split
                യുണ്ട്|ഉണ്ട്|exists / has (-ഉണ്ട്)|exist_copula|ml:verb:copula_split
                യും|ഉം|and / also (-ഉം)|clitic|ml:part:clitics
                വും|ഉം|and / also (-ം + ഉം)|clitic|ml:part:clitics
                ും|ഉം|and / also (-ഉം)|clitic|ml:part:clitics
                ോ|ഓ|yes/no question? (-ഓ)|q_clitic|ml:part:question
                """
            )
            .map { MlEncliticRule(it[0], it[1], it[2], it[3], it[4]) }

    val DERIV_SUFFIXES_ML: List<MlDerivRule> =
        listOf(
            MlDerivRule("മായി", "ആയി", "adverbial (-ആയി)", "adv"),
            MlDerivRule("യായി", "ആയി", "adverbial (-ആയി)", "adv"),
            MlDerivRule("ായി", "ആയി", "adverbial (-ആയി)", "adv"),
            MlDerivRule("മായ", "ആയ", "adjectival (-ആയ)", "adj"),
            MlDerivRule("യായ", "ആയ", "adjectival (-ആയ)", "adj"),
            MlDerivRule("ായ", "ആയ", "adjectival (-ആയ)", "adj"),
        )

    val PLURAL_SUFFIXES_ML: List<MlPluralRule> =
        listOf(
            MlPluralRule("ങ്ങൾ", "കൾ", "ം"),
            MlPluralRule("ങ്ങള", "കൾ", "ം"),
            MlPluralRule("ക്കൾ", "കൾ", ""),
            MlPluralRule("ക്കള", "കൾ", ""),
            MlPluralRule("കൾ", "കൾ", ""),
            MlPluralRule("കള", "കൾ", ""),
            MlPluralRule("മാർ", "മാർ", ""),
            MlPluralRule("മാര", "മാർ", ""),
        )

    val VERB_ENDINGS_ML: List<MlVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ുകൊണ്ടിരിക്കുന്നു|progressive (0-PNG!)|aspect=prog,png_agreement=none|ml:aspect:prog_perf
                ിട്ടുണ്ട്|present perfect (0-PNG!)|aspect=perf,png_agreement=none|ml:aspect:prog_perf
                ച്ചിട്ടുണ്ട്|present perfect (0-PNG!)|aspect=perf,png_agreement=none|ml:aspect:prog_perf
                ുന്നില്ല|present neg (0-PNG!)|tense=pres,neg=yes,png_agreement=none|ml:verb:copula_split
                ട്ടില്ല|perfect neg (0-PNG!)|neg=yes,png_agreement=none|ml:verb:copula_split
                പ്പെടുന്നു|passive present (0-PNG!)|voice=pass,tense=pres,png_agreement=none|ml:voice:passive
                പ്പെട്ടു|passive past (0-PNG!)|voice=pass,tense=past,png_agreement=none|ml:voice:passive
                ുന്നതിന്|verbal noun dat. (-ഉന്നതിന്)|form=ger,case=dat|ml:form:nonfin
                ുന്നതിൽ|verbal noun loc. (-ഉന്നതിൽ)|form=ger,case=loc|ml:form:nonfin
                ുന്നത്|nominalized pres. (-ഉന്നത്)|form=ger,tense=pres|ml:form:nonfin
                ച്ചത്|nominalized past (-ച്ചത്)|form=ger,tense=past|ml:form:nonfin
                ഞ്ഞത്|nominalized past (-ഞ്ഞത്)|form=ger,tense=past|ml:form:nonfin
                ത്തത്|nominalized past (-ത്തത്)|form=ger,tense=past|ml:form:nonfin
                തത്|nominalized past (-തത്)|form=ger,tense=past|ml:form:nonfin
                ുന്ന|pres. rel. participle (-ഉന്ന)|form=part,tense=pres|ml:form:nonfin
                ുന്നു|present (-ഉന്നു, 0-PNG!)|tense=pres,png_agreement=none|ml:verb:zero_png
                ും|future (-ഉം, 0-PNG!)|tense=fut,png_agreement=none|ml:verb:zero_png
                ിച്ചു|past (-ഇച്ചു, 0-PNG!)|tense=past,png_agreement=none|ml:verb:zero_png
                ച്ചു|past (-ച്ചു, 0-PNG!)|tense=past,png_agreement=none|ml:verb:zero_png
                ഞ്ഞു|past (-ഞ്ഞു, 0-PNG!)|tense=past,png_agreement=none|ml:verb:zero_png
                ത്തു|past (-ത്തു, 0-PNG!)|tense=past,png_agreement=none|ml:verb:zero_png
                തു|past (-തു, 0-PNG!)|tense=past,png_agreement=none|ml:verb:zero_png
                ച്ച്|past converb (-ച്ച്)|form=conv,tense=past|ml:form:nonfin
                ഞ്ഞ്|past converb (-ഞ്ഞ്)|form=conv,tense=past|ml:form:nonfin
                ത്ത്|past converb (-ത്ത്)|form=conv,tense=past|ml:form:nonfin
                ത്|past converb (-ത്)|form=conv,tense=past|ml:form:nonfin
                ച്ച|past rel. participle (-ച്ച)|form=part,tense=past|ml:form:nonfin
                ഞ്ഞ|past rel. participle (-ഞ്ഞ)|form=part,tense=past|ml:form:nonfin
                ത്ത|past rel. participle (-ത്ത)|form=part,tense=past|ml:form:nonfin
                ത|past rel. participle (-ത)|form=part,tense=past|ml:form:nonfin
                ി|past (-ഇ, 0-PNG!)|tense=past,png_agreement=none|ml:verb:zero_png
                ാൻ|purpose infinitive (-ആൻ)|form=inf|ml:form:nonfin
                ാൽ|conditional (‘if’ -ആൽ)|mood=cond|ml:form:nonfin
                ാം|hortative / ability (-ആം)|mood=hort,png_agreement=none|ml:verb:modal
                ണം|obligation (‘must’ -ണം, 0-PNG!)|modal=must,png_agreement=none|ml:verb:modal
                ൂ|polite imperative (-ഊ)|mood=imp,polite=ningal|ml:polite:thankal_ningal
                രുത്|prohibitive (‘don’t!’ -അരുത്)|mood=imp,neg=yes|ml:verb:modal
                """
            )
            .map {
                MlVerbEndingRule(
                    suffix = it[0],
                    label = it[1],
                    features = V2GrammarPackEngine.parseFeatMap(it[2]),
                    cardId = it[3],
                )
            }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        var subjWi = -1
        for (wi in wordIdxs) {
            val raw = tokens[wi].raw
            val p1 = tokens[wi].primary
            val f1 = p1?.features.orEmpty()
            val m1 = p1?.morphemes.orEmpty()
            val normW = foldMl(raw)
            if (p1?.pos == "pron" && f1["case"].isNullOrEmpty()) subjWi = wi
            if (f1["png_agreement"] == "none" && p1?.pos == "verb") {
                val stI = if (subjWi in 0 until wi) subjWi else wi
                val surfZ = if (stI < wi) "${tokens[subjWi].raw} … $raw" else raw
                out +=
                    ClauseBracket(
                        type = "zero_png_verb_agreement",
                        shortLabel = "0-PNG verb!",
                        label = "Malayalam zero-PNG-agreement finite verb ($surfZ)",
                        surface = surfZ,
                        explanation =
                            "Unlike Tamil/Telugu/Kannada, Malayalam finite verb “$raw” (${p1.lemma}) carries ZERO subject person, number, or gender agreement!",
                        startIdx = stI,
                        endIdx = wi,
                    )
            }
            val chillus = normW.filter { it in CHILLU_SET }.toList().sorted()
            if (chillus.isNotEmpty()) {
                out +=
                    ClauseBracket(
                        type = "chillu_consonant",
                        shortLabel = "chillu ൺ/ൻ/ർ/ൽ/ൾ",
                        label = "Malayalam chillu pure consonant ($raw)",
                        surface = raw,
                        explanation =
                            "Contains atomic Malayalam chillaksharam pure consonant (${chillus.joinToString(", ")}).",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            if (p1 != null && p1.pos != "pron" && m1.any { it.role == "case" }) {
                val tail =
                    if (!f1["sandhi"].isNullOrEmpty()) " with stop gemination/oblique sandhi."
                    else "."
                out +=
                    ClauseBracket(
                        type = "agglutinative_case_sandhi",
                        shortLabel = "വിഭക്തി case",
                        label = "Malayalam case + sandhi ($raw)",
                        surface = raw,
                        explanation =
                            "Agglutinative Malayalam case suffix attached to “${p1.lemma}”$tail",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
        }
        appendClusivityBracket(tokens, wordIdxs, out)
        return out
    }

    private fun appendClusivityBracket(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val hasIncl = "നമ്മൾ" in lemsSeen || "നാം" in lemsSeen
        if (!hasIncl && "ഞങ്ങൾ" !in lemsSeen) return
        val which =
            if (hasIncl) "നമ്മൾ / നാം (inclusive ‘you & I’)" else "ഞങ്ങൾ (exclusive ‘we, not you’)"
        val surf =
            when {
                "നമ്മൾ" in lemsSeen -> "നമ്മൾ"
                "നാം" in lemsSeen -> "നാം"
                else -> "ഞങ്ങൾ"
            }
        out +=
            ClauseBracket(
                type = "inclusive_exclusive_we",
                shortLabel = "നമ്മൾ vs. ഞങ്ങൾ",
                label = "Clusivity distinction: $which",
                surface = surf,
                explanation =
                    "Malayalam distinguishes inclusive നമ്മൾ/നാം from exclusive ഞങ്ങൾ — here using $which.",
            )
    }
}
