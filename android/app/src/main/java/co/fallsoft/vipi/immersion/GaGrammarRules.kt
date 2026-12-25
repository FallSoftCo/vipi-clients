package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class GaPrepPronSpec(
    val basePrep: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class GaClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class GaMutationCand(
    val radicalLow: String,
    val mutType: String,
    val rule: String,
)

internal data class GaVerbSuffixRule(
    val suffix: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class GaFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object GaGrammarRules {
    const val GA_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Irish-IDT (CC BY-SA 3.0)"

    val TOKEN_RE_GA =
        Regex(
            """(?:[dmbDMB]['’][A-Za-zÁÉÍÓÚáéíóú]++)|[A-Za-zÁÉÍÓÚáéíóú]++(?:-[A-Za-zÁÉÍÓÚáéíóú]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»'’—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»'’—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zÁÉÍÓÚáéíóú]""")

    val GA_LEN_REV: List<Pair<String, String>> =
        listOf(
            "bh" to "b",
            "ch" to "c",
            "dh" to "d",
            "fh" to "f",
            "gh" to "g",
            "mh" to "m",
            "ph" to "p",
            "sh" to "s",
            "th" to "t",
        )

    val GA_ECL_REV: List<Pair<String, String>> =
        listOf(
            "bhf" to "f",
            "mb" to "b",
            "gc" to "c",
            "nd" to "d",
            "ng" to "g",
            "bp" to "p",
            "dt" to "t",
            "n-" to "",
        )

    val GA_ECL_TRIGGERS: Set<String> =
        setOf(
            "i",
            "ár",
            "bhur",
            "lenár",
            "go",
            "nach",
            "cá",
            "dá",
            "mura",
            "seacht",
            "ocht",
            "naoi",
            "deich",
            "in",
            "ón",
            "den",
            "don",
            "san",
            "an",
        )

    val GA_LEN_TRIGGERS: Set<String> =
        setOf(
            "mo",
            "do",
            "a",
            "an",
            "sa",
            "den",
            "don",
            "ó",
            "de",
            "faoi",
            "trí",
            "mar",
            "gan",
            "ní",
            "níor",
            "ar",
            "ba",
            "má",
            "dhá",
            "ceithre",
            "cúig",
            "sé",
            "bean",
            "maidin",
            "oíche",
            "cathair",
            "tír",
            "máthair",
            "deirfiúr",
            "cailín",
            "mhaidin",
            "sláinte",
        )

    val GA_PREP_PRONS: Map<String, GaPrepPronSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                agam|ag|at me (I have)|per=1,num=sg
                agat|ag|at you (you have)|per=2,num=sg
                aige|ag|at him (he has)|per=3,num=sg,gen=m
                aici|ag|at her (she has)|per=3,num=sg,gen=f
                againn|ag|at us (we have)|per=1,num=pl
                agaibh|ag|at you pl.|per=2,num=pl
                acu|ag|at them (they have)|per=3,num=pl
                liom|le|with me|per=1,num=sg
                leat|le|with you|per=2,num=sg
                leis|le|with him / with the|per=3,num=sg,gen=m
                léi|le|with her|per=3,num=sg,gen=f
                linn|le|with us|per=1,num=pl
                libh|le|with you pl.|per=2,num=pl
                leo|le|with them|per=3,num=pl
                dom|do|to/for me|per=1,num=sg
                domh|do|to/for me (Ulster)|per=1,num=sg
                duit|do|to/for you|per=2,num=sg
                dó|do|to/for him|per=3,num=sg,gen=m
                di|do|to/for her|per=3,num=sg,gen=f
                dúinn|do|to/for us|per=1,num=pl
                daoibh|do|to/for you pl.|per=2,num=pl
                dóibh|do|to/for them|per=3,num=pl
                orm|ar|on me|per=1,num=sg
                ort|ar|on you|per=2,num=sg
                air|ar|on him/it|per=3,num=sg,gen=m
                uirthi|ar|on her|per=3,num=sg,gen=f
                orainn|ar|on us|per=1,num=pl
                oraibh|ar|on you pl.|per=2,num=pl
                orthu|ar|on them|per=3,num=pl
                ionam|i|in me|per=1,num=sg
                ionat|i|in you|per=2,num=sg
                ann|i|in it / there|per=3,num=sg
                inti|i|in her|per=3,num=sg,gen=f
                iontu|i|in them|per=3,num=pl
                uaim|ó|from me|per=1,num=sg
                uait|ó|from you|per=2,num=sg
                uaidh|ó|from him|per=3,num=sg,gen=m
                uaithi|ó|from her|per=3,num=sg,gen=f
                uainn|ó|from us|per=1,num=pl
                uathu|ó|from them|per=3,num=pl
                chugam|chuig|to/toward me|per=1,num=sg
                chugat|chuig|to/toward you|per=2,num=sg
                chuige|chuig|to/toward him|per=3,num=sg,gen=m
                chuici|chuig|to/toward her|per=3,num=sg,gen=f
                romham|roimh|before me|per=1,num=sg
                romhat|roimh|before you|per=2,num=sg
                roimhe|roimh|before him|per=3,num=sg,gen=m
                fúm|faoi|under/about me|per=1,num=sg
                fút|faoi|under/about you|per=2,num=sg
                asat|as|out of you|per=2,num=sg
                asam|as|out of me|per=1,num=sg
                díom|de|off/of me|per=1,num=sg
                díot|de|off/of you|per=2,num=sg
                """
            )
            .associate { p ->
                p[0] to GaPrepPronSpec(p[1], p[2], V2GrammarPackEngine.parseFeatMap(p[3]))
            }

    val CLOSED_EXACT_GA: Map<String, GaClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                is|aux|is|is / are (copula)|copula=yes|ga:verb:copula_is
                ba|aux|is|was / would be (copula)|copula=yes,mood=cond|ga:verb:copula_is,ga:mood:COND
                ní|part|ní|not (+ séimhiú lenition!)|polarity=neg|ga:part:q_neg,ga:mut:lenition
                níor|part|níor|did not (past + len.)|polarity=neg,tense=past|ga:part:q_neg,ga:mut:lenition
                nach|part|nach|that not / isn’t (+ urú)|polarity=neg|ga:part:q_neg,ga:mut:eclipsis
                ná|part|ná|don’t! (neg. imp.)|polarity=neg,mood=imp|ga:mood:IMP,ga:part:q_neg
                tá|verb|bí|is / are (substantive)|tense=pres|ga:verb:ta,ga:syntax:vso
                atá|verb|bí|that is / who is (rel.)|tense=pres,rel=yes|ga:verb:ta
                níl|verb|bí|is not / are not|tense=pres,polarity=neg|ga:verb:ta,ga:part:q_neg
                bhfuil|verb|bí|is/are (dep. urú!)|tense=pres,mutation=eclipsis,mut_rule=f → bhf|ga:mut:eclipsis,ga:verb:ta
                bhí|verb|bí|was / were|tense=past,mutation=lenition|ga:verb:ta,ga:tense:PST
                raibh|verb|bí|was / may be (dep./subj.)|mood=subj|ga:mood:SUBJ,ga:verb:ta
                beidh|verb|bí|will be|tense=fut|ga:tense:FUT,ga:verb:ta
                bheadh|verb|bí|would be|mood=cond,mutation=lenition|ga:mood:COND,ga:verb:ta
                bí|verb|bí|be! (imp. / lemma)|mood=imp|ga:mood:IMP,ga:verb:ta
                chonaic|verb|feic|saw (past)|tense=past|ga:tense:PST,ga:syntax:vso
                chuaigh|verb|téigh|went (past)|tense=past|ga:tense:PST
                tháinig|verb|tar|came (past)|tense=past|ga:tense:PST
                rinne|verb|déan|did / made (past)|tense=past|ga:tense:PST
                fuair|verb|faigh|got / found (past)|tense=past|ga:tense:PST
                dúirt|verb|abair|said (past)|tense=past|ga:tense:PST
                deir|verb|abair|says (pres.)|tense=pres|ga:tense:PRS
                tugann|verb|tabhair|gives (pres.)|tense=pres|ga:tense:PRS
                thug|verb|tabhair|gave (past)|tense=past|ga:tense:PST
                rachaidh|verb|téigh|will go (fut.)|tense=fut|ga:tense:FUT
                tiocfaidh|verb|tar|will come (fut.)|tense=fut|ga:tense:FUT
                an|det|an|the (sg.) / Q (+urú)|def=def|ga:det:article,ga:part:q_neg
                na|det|an|the (pl. / f.gen)|def=def,num=pl|ga:det:article
                sa|prep|i|in the (i+an, +len.)|def=def|ga:prep:core
                san|prep|i|in the (before vowel)|def=def|ga:prep:core
                den|prep|de|of/from the (de+an)|def=def|ga:prep:core
                don|prep|do|to/for the (do+an)|def=def|ga:prep:core
                ón|prep|ó|from the (ó+an)|def=def|ga:prep:core
                lenár|prep|le|with our (+urú)|per=1,num=pl|ga:prep:core,ga:mut:eclipsis
                seo|det|seo|this / here||ga:pron:core
                sin|det|sin|that / there||ga:pron:core
                siúd|det|siúd|yonder / that||ga:pron:core
                mé|pron|mé|I / me|per=1,num=sg|ga:pron:core
                mise|pron|mé|I / me (emphatic)|per=1,num=sg|ga:pron:core
                tú|pron|tú|you (sg. subj.)|per=2,num=sg|ga:pron:core
                thú|pron|tú|you (sg. obj.)|per=2,num=sg,mutation=lenition|ga:pron:core
                sé|pron|sé|he / it (subj.)|per=3,num=sg,gen=m|ga:pron:core
                é|pron|é|him / it (obj./cop.)|per=3,num=sg,gen=m|ga:pron:core
                sí|pron|sí|she / it (subj.)|per=3,num=sg,gen=f|ga:pron:core
                í|pron|í|her / it (obj./cop.)|per=3,num=sg,gen=f|ga:pron:core
                muid|pron|muid|we / us|per=1,num=pl|ga:pron:core
                sinn|pron|sinn|we / us|per=1,num=pl|ga:pron:core
                sibh|pron|sibh|you (pl.)|per=2,num=pl|ga:pron:core
                siad|pron|siad|they (subj.)|per=3,num=pl|ga:pron:core
                iad|pron|iad|them (obj./cop.)|per=3,num=pl|ga:pron:core
                mo|det|mo|my (+ séimhiú!)|per=1,num=sg|ga:mut:lenition,ga:pron:core
                do|det|do|your (+len.) / to|per=2,num=sg|ga:mut:lenition,ga:prep:core
                ár|det|ár|our (+ urú!)|per=1,num=pl|ga:mut:eclipsis,ga:pron:core
                bhur|det|bhur|your pl. (+ urú!)|per=2,num=pl|ga:mut:eclipsis,ga:pron:core
                cad|pron|cad|what||ga:pron:core
                cé|pron|cé|who||ga:pron:core
                i|prep|i|in (+ urú eclipsis!)||ga:mut:eclipsis,ga:prep:core
                ag|prep|ag|at / -ing (prog.)||ga:asp:prog,ga:prep:core
                ar|prep|ar|on / past-Q (+len.)||ga:prep:core
                le|prep|le|with / for||ga:prep:core
                ó|prep|ó|from / since (+len.)||ga:prep:core
                de|prep|de|of / off (+len.)||ga:prep:core
                faoi|prep|faoi|under / about (+len.)||ga:prep:core
                trí|prep|trí|through (+len.) / three||ga:prep:core
                gan|prep|gan|without (+len.)||ga:prep:core
                go|part|go|adv. / that (+urú) / may||ga:mood:SUBJ,ga:pos:adv
                a|part|a|voc. / rel. / his·her·their||ga:case:VOC,ga:mut:lenition
                agus|conj|agus|and||ga:conj:core
                ach|conj|ach|but||ga:conj:core
                nó|conj|nó|or||ga:conj:core
                mar|conj_sub|mar|because / as / like||ga:conj:core
                má|conj_sub|má|if (real + len.)||ga:conj:core
                dá|conj_sub|dá|if (unreal + urú)||ga:conj:core,ga:mut:eclipsis
                nuair|conj_sub|nuair|when||ga:conj:core
                conas|adv|conas|how||ga:pos:adv
                cá|adv|cá|where (+urú)||ga:pos:adv,ga:mut:eclipsis
                anois|adv|anois|now||ga:pos:adv
                inniu|adv|inniu|today||ga:pos:adv
                amárach|adv|amárach|tomorrow||ga:pos:adv
                inné|adv|inné|yesterday||ga:pos:adv
                anseo|adv|anseo|here||ga:pos:adv
                ansin|adv|ansin|there / then||ga:pos:adv
                leor|adv|leor|enough (go leor)||ga:pos:adv
                maith|adj|maith|good / well||ga:pos:adj
                ceart|adj|ceart|right / correct / okay||ga:pos:adj
                slán|intj|slán|goodbye / safe / healthy||ga:pos:adv
                craic|noun|craic|fun / banter / news|gen=f|ga:pos:noun
                grma|intj|go raibh maith agat|thanks! (chat abbrev.)||ga:pos:adv
                haigh|intj|haigh|hi / hey!||ga:pos:adv
                bhuel|intj|bhuel|well… (chat)||ga:pos:adv
                sláinte|noun|sláinte|health / cheers!|gen=f|ga:pos:noun
                ais|noun|ais|back (ar ais)||ga:pos:adv
                bith|noun|bith|any at all (ar bith)||ga:pos:adv
                dia|noun|Dia|God (Dia duit!)|gen=m|ga:pos:noun
                baile|noun|baile|town / home|gen=m|ga:pos:noun
                átha|noun|áth|of ford (gen., Átha Cliath)|case=gen,gen=m|ga:case:GEN
                cliath|noun|cliath|of hurdles (Átha Cliath)|case=gen,gen=f|ga:case:GEN
                """
            )
            .associate { p ->
                p[0] to
                    GaClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = p[5].split(',').filter(String::isNotEmpty),
                    )
            }

    val GA_VERB_SUFFIX_RULES: List<GaVerbSuffixRule> =
        listOf(
            GaVerbSuffixRule("faidh", mapOf("tense" to "fut"), "ga:tense:FUT"),
            GaVerbSuffixRule("fidh", mapOf("tense" to "fut"), "ga:tense:FUT"),
            GaVerbSuffixRule("oidh", mapOf("tense" to "fut"), "ga:tense:FUT"),
            GaVerbSuffixRule("eoidh", mapOf("tense" to "fut"), "ga:tense:FUT"),
            GaVerbSuffixRule("eann", mapOf("tense" to "pres"), "ga:tense:PRS"),
            GaVerbSuffixRule("ann", mapOf("tense" to "pres"), "ga:tense:PRS"),
            GaVerbSuffixRule(
                "imid",
                mapOf("tense" to "pres", "per" to "1", "num" to "pl"),
                "ga:tense:PRS",
            ),
            GaVerbSuffixRule(
                "aim",
                mapOf("tense" to "pres", "per" to "1", "num" to "sg"),
                "ga:tense:PRS",
            ),
            GaVerbSuffixRule(
                "im",
                mapOf("tense" to "pres", "per" to "1", "num" to "sg"),
                "ga:tense:PRS",
            ),
        )

    private const val GA_VOWELS = "aeiouáéíóú"
    private val ELISION_PREFS = setOf("d'", "m'", "b'")
    private val OPTATIVE_NEXTS = setOf("raibh", "n-éirí", "dtuga")

    fun foldGa(s: String): String {
        val t = s.replace('’', '\'').replace('‘', '\'').lowercase(Locale.ROOT).trim()
        return V2GrammarPackEngine.stripNonSpacingMarks(t)
    }

    fun isMixedCaseEclipsis(raw: String): Boolean =
        raw.length >= 3 && raw[0].isLowerCase() && raw[1].isUpperCase()

    fun unmutateCandidatesGa(raw: String, prevLow: String = ""): List<GaMutationCand> {
        val low = raw.replace('’', '\'').lowercase(Locale.ROOT)
        val out = mutableListOf<GaMutationCand>()
        val seen = HashSet<Pair<String, String>>()

        fun add(cand: String, mtype: String, rule: String) {
            if (cand.length >= 2 && seen.add(cand to mtype)) {
                out += GaMutationCand(cand, mtype, rule)
            }
        }

        if (low.length >= 4 && low.substring(0, 2) in ELISION_PREFS) {
            val pref2 = low.substring(0, 2)
            val rest = low.substring(2)
            if (rest.startsWith("fh") && rest.length >= 3) {
                add("f" + rest.substring(2), "lenition", "f → ${pref2}fh")
            } else {
                add(rest, "lenition", "elision $pref2")
            }
        }

        fun emitEcl() {
            for ((pref, rad) in GA_ECL_REV) {
                if (low.startsWith(pref) && low.length > pref.length) {
                    val radLbl = rad.ifEmpty { "V" }
                    add(rad + low.substring(pref.length), "eclipsis", "$radLbl → $pref")
                }
            }
        }

        fun emitLen() {
            for ((pref, rad) in GA_LEN_REV) {
                if (low.startsWith(pref) && low.length > pref.length) {
                    if (pref == "bh" && low.startsWith("bhf")) continue
                    add(rad + low.substring(pref.length), "lenition", "$rad → $pref")
                }
            }
        }

        fun emitProth() {
            when {
                low.startsWith("t-") && low.length > 2 ->
                    add(low.substring(2), "prothesis", "V → t-V")
                low.startsWith("ts") && low.length > 2 ->
                    add(low.substring(1), "prothesis", "s → ts")
                low.startsWith("h") && low.length > 2 && low[1] in GA_VOWELS ->
                    add(low.substring(1), "prothesis", "V → hV")
            }
        }

        if (isMixedCaseEclipsis(raw) || prevLow in GA_ECL_TRIGGERS) {
            emitEcl()
            emitLen()
            emitProth()
        } else {
            emitLen()
            emitEcl()
            emitProth()
        }
        return out
    }

    fun humanGaFeats(feats: String): GaFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        applyMutCase(parts, f, cards)
        applyMoodTenseAgr(parts, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(
                    f["mutation"].orEmpty(),
                    f["case"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                    f["tense"].orEmpty().ifEmpty { f["mood"].orEmpty() },
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return GaFeatResult(f, cards, lbl)
    }

    private fun applyMutCase(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        when {
            "MUT_LEN" in parts || "LEN" in parts -> {
                f["mutation"] = "lenition"
                cards += "ga:mut:lenition"
            }
            "MUT_ECL" in parts || "ECL" in parts -> {
                f["mutation"] = "eclipsis"
                cards += "ga:mut:eclipsis"
            }
        }
        when {
            "GEN" in parts -> {
                f["case"] = "gen"
                cards += "ga:case:GEN"
            }
            "VOC" in parts -> {
                f["case"] = "voc"
                cards += "ga:case:VOC"
            }
            "DAT" in parts -> f["case"] = "dat"
            "NOM" in parts -> f["case"] = "nom"
        }
    }

    private fun applyMoodTenseAgr(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        when {
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "ga:mood:IMP"
            }
            "COND" in parts -> {
                f["mood"] = "cond"
                cards += "ga:mood:COND"
            }
            "SBJV" in parts -> {
                f["mood"] = "subj"
                cards += "ga:mood:SUBJ"
            }
        }
        when {
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "ga:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "ga:tense:FUT"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "ga:tense:PRS"
            }
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        when {
            "SG" in parts -> f["num"] = "sg"
            "PL" in parts -> f["num"] = "pl"
        }
        when {
            "MASC" in parts -> f["gen"] = "m"
            "FEM" in parts -> f["gen"] = "f"
        }
    }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val raw = tokens[wi].raw
            val low = raw.replace('’', '\'').lowercase(Locale.ROOT)
            val p = tokens[wi].primary
            val feats = p?.features.orEmpty()
            detectMutAndPrepPron(tokens, wordIdxs, k, wi, raw, p, feats, out)
            detectClauseSyntax(tokens, wordIdxs, k, wi, raw, low, out)
        }
        return out
    }

    private fun detectMutAndPrepPron(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        p: UniversalEntry?,
        feats: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        val lem = p?.lemma.orEmpty()
        val mut = feats["mutation"]
        if (mut == "lenition" || mut == "eclipsis") {
            val ctype = if (mut == "lenition") "lenition_seimhiu_ga" else "eclipsis_uru_ga"
            val lbl = if (mut == "lenition") "Séimhiú (lenition)" else "Urú (eclipsis)"
            val stI = if (k > 0) wordIdxs[k - 1] else wi
            val surf = if (stI != wi) "${tokens[stI].raw} $raw" else raw
            val rule = feats["mut_rule"] ?: mut
            out +=
                ClauseBracket(
                    type = ctype,
                    shortLabel = lbl,
                    label = "Irish $lbl ($raw ← $lem)",
                    surface = surf,
                    explanation = "Initial mutation ($rule): radical “$lem” → “$raw”.",
                    startIdx = stI,
                    endIdx = wi,
                )
        }
        if (feats["prep_pron"] == "yes") {
            val gl = p?.shortGloss.orEmpty()
            out +=
                ClauseBracket(
                    type = "prepositional_pronoun_ga",
                    shortLabel = "prep. pron.",
                    label = "Prepositional pronoun ($raw ← $lem)",
                    surface = raw,
                    explanation =
                        "Irish fuses preposition “$lem” + pronoun into one word “$raw” ($gl).",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
    }

    private fun detectClauseSyntax(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        low: String,
        out: MutableList<ClauseBracket>,
    ) {
        if (k + 1 >= wordIdxs.size) return
        val wj = wordIdxs[k + 1]
        val rj = tokens[wj].raw
        if (low == "is" || low == "ba") {
            out +=
                ClauseBracket(
                    type = "copula_is_ga",
                    shortLabel = "copula is",
                    label = "Irish copula ($raw $rj)",
                    surface = "$raw $rj",
                    explanation =
                        "Copula is/ba links permanent identity, professions, and preferences (contrasting with substantive tá).",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        if (low == "ag") {
            out +=
                ClauseBracket(
                    type = "progressive_ag_ga",
                    shortLabel = "ag + VN prog.",
                    label = "Progressive aspect (ag $rj)",
                    surface = "$raw $rj",
                    explanation =
                        "Substantive tá/bhí + ag + verbal noun expresses ongoing progressive action.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        if (low == "go" && rj.lowercase(Locale.ROOT) in OPTATIVE_NEXTS) {
            out +=
                ClauseBracket(
                    type = "optative_subjunctive_ga",
                    shortLabel = "go + subj.",
                    label = "Optative subjunctive ($raw $rj)",
                    surface = "$raw $rj",
                    explanation = "Live Irish wish/blessing subjunctive with go + eclipsis.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
    }
}
