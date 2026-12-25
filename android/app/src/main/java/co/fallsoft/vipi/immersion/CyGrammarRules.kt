package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class CyCliticSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class CyConjPrepSpec(
    val basePrep: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class CyClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class CyMutationCand(
    val radicalLow: String,
    val mutType: String,
    val rule: String,
)

internal data class CyVerbSuffixRule(
    val suffix: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class CyFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object CyGrammarRules {
    const val CY_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Welsh-CCG (CC BY-SA 4.0)"

    val TOKEN_RE_CY =
        Regex(
            """[A-Za-zÀ-ÖØ-öø-ÿŴŵŶŷ]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿŴŵŶŷ]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zÀ-ÖØ-öø-ÿŴŵŶŷ]""")

    val CY_CLITIC_SPLIT_ORDER: List<String> =
        listOf("'th", "'ch", "'r", "'n", "'i", "'u", "'w", "'m")

    val CY_CLITIC_SUFFIXES: Map<String, CyCliticSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                'r|det|y|the (post-vowel)|def=def|cy:det:article
                'n|part|yn|in / aspect / pred.||cy:asp:yn,cy:pred:yn
                'i|pron|ei|his / her / him / her|per=3,num=sg|cy:pron:core
                'u|pron|eu|their / them|per=3,num=pl|cy:pron:core
                'w|pron|ei|his / her / its (after i)|per=3|cy:pron:core
                'm|pron|fy|my / me|per=1,num=sg|cy:pron:core
                'th|pron|dy|your / you|per=2,num=sg|cy:pron:core
                'ch|pron|eich|your / you (pl./pol.)|per=2,num=pl|cy:pron:core
                """
            )
            .associate { p ->
                p[0] to
                    CyCliticSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = p[5].split(',').filter(String::isNotEmpty),
                    )
            }

    val CY_SOFT_REV: List<Pair<String, List<String>>> =
        listOf(
            "dd" to listOf("d"),
            "g" to listOf("c"),
            "b" to listOf("p"),
            "d" to listOf("t"),
            "f" to listOf("b", "m"),
            "l" to listOf("ll"),
            "r" to listOf("rh"),
        )

    val CY_NASAL_REV: List<Pair<String, List<String>>> =
        listOf(
            "ngh" to listOf("c"),
            "mh" to listOf("p"),
            "nh" to listOf("t"),
            "ng" to listOf("g"),
            "m" to listOf("b"),
            "n" to listOf("d"),
        )

    val CY_ASP_REV: List<Pair<String, List<String>>> =
        listOf(
            "ch" to listOf("c"),
            "ph" to listOf("p"),
            "th" to listOf("t"),
        )

    val CY_SM_TRIGGERS: Set<String> =
        setOf(
            "i",
            "o",
            "am",
            "ar",
            "at",
            "dan",
            "dros",
            "drwy",
            "gan",
            "heb",
            "hyd",
            "tan",
            "trwy",
            "wrth",
            "dy",
            "dau",
            "dwy",
            "neu",
            "pan",
            "mor",
            "rhy",
            "yn",
            "'n",
            "y",
            "'r",
            "yr",
            "ei",
            "un",
            "gath",
            "cath",
            "dinas",
            "tref",
            "hwyl",
            "noswaith",
            "afon",
            "ffordd",
            "gwlad",
            "merch",
            "mam",
            "prysur",
        )

    val CY_NM_TRIGGERS: Set<String> = setOf("fy", "yn", "ym", "yng")
    val CY_AM_TRIGGERS: Set<String> = setOf("a", "â", "gyda", "tri", "chwe", "tua", "ei", "oni")

    val CY_BOD_FORMS: Set<String> =
        setOf(
            "bod",
            "fod",
            "dw",
            "ydw",
            "rydw",
            "wyf",
            "wyt",
            "ydwyt",
            "rwyt",
            "mae",
            "ydy",
            "yw",
            "sy",
            "sydd",
            "dyn",
            "ydyn",
            "rydyn",
            "ydym",
            "dych",
            "dach",
            "ydych",
            "rydych",
            "maen",
            "maent",
            "roeddwn",
            "roeddet",
            "roedd",
            "oedd",
            "roedden",
            "roeddech",
            "bu",
            "bum",
            "bydda",
            "byddi",
            "bydd",
            "byddwn",
            "byddwch",
            "byddan",
            "baswn",
            "baset",
            "basai",
            "basen",
            "dydw",
            "dwyt",
            "dydy",
            "does",
            "oes",
            "nid",
            "nag",
            "nac",
        )

    val CY_CONJ_PREPS: Map<String, CyConjPrepSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                arnaf|ar|on me (1sg)|per=1,num=sg
                arna|ar|on me (1sg colloq.)|per=1,num=sg
                arnat|ar|on you (2sg)|per=2,num=sg
                arno|ar|on him/it (3m)|per=3,num=sg,gen=m
                arni|ar|on her/it (3f)|per=3,num=sg,gen=f
                arnom|ar|on us (1pl)|per=1,num=pl
                arnon|ar|on us (1pl)|per=1,num=pl
                arnoch|ar|on you (2pl/chi)|per=2,num=pl
                arnynt|ar|on them (3pl)|per=3,num=pl
                arnyn|ar|on them (3pl)|per=3,num=pl
                gen|gan|with me (have, 1sg)|per=1,num=sg
                gennyf|gan|with me (1sg)|per=1,num=sg
                gennyt|gan|with you (2sg)|per=2,num=sg
                ganddo|gan|with him (3m)|per=3,num=sg,gen=m
                ganddi|gan|with her (3f)|per=3,num=sg,gen=f
                gennym|gan|with us (1pl)|per=1,num=pl
                gennych|gan|with you (2pl/chi)|per=2,num=pl
                ganddynt|gan|with them (3pl)|per=3,num=pl
                imi|i|to/for me (1sg)|per=1,num=sg
                iti|i|to/for you (2sg)|per=2,num=sg
                iddo|i|to/for him (3m)|per=3,num=sg,gen=m
                iddi|i|to/for her (3f)|per=3,num=sg,gen=f
                inni|i|to/for us (1pl)|per=1,num=pl
                ichwi|i|to/for you (2pl)|per=2,num=pl
                iddynt|i|to/for them (3pl)|per=3,num=pl
                iddyn|i|to/for them (3pl)|per=3,num=pl
                wrtha|wrth|to/by me (1sg)|per=1,num=sg
                wrthaf|wrth|to/by me (1sg)|per=1,num=sg
                wrthot|wrth|to/by you (2sg)|per=2,num=sg
                wrtho|wrth|to/by him (3m)|per=3,num=sg,gen=m
                wrthi|wrth|to/by her (3f)|per=3,num=sg,gen=f
                wrthon|wrth|to/by us (1pl)|per=1,num=pl
                wrthoch|wrth|to/by you (2pl)|per=2,num=pl
                wrthyn|wrth|to/by them (3pl)|per=3,num=pl
                amdana|am|about me (1sg)|per=1,num=sg
                amdano|am|about him (3m)|per=3,num=sg,gen=m
                amdani|am|about her (3f)|per=3,num=sg,gen=f
                amdanon|am|about us (1pl)|per=1,num=pl
                ohono|o|of him/it (3m)|per=3,num=sg,gen=m
                ohoni|o|of her/it (3f)|per=3,num=sg,gen=f
                ohonyn|o|of them (3pl)|per=3,num=pl
                ataf|at|toward me (1sg)|per=1,num=sg
                ato|at|toward him (3m)|per=3,num=sg,gen=m
                ati|at|toward her (3f)|per=3,num=sg,gen=f
                """
            )
            .associate { p ->
                p[0] to CyConjPrepSpec(p[1], p[2], V2GrammarPackEngine.parseFeatMap(p[3]))
            }

    val CLOSED_EXACT_CY: Map<String, CyClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                y|det|y|the (before cons.)|def=def|cy:det:article
                yr|det|y|the (before vowel/h)|def=def|cy:det:article
                'r|det|y|the (after vowel)|def=def|cy:det:article
                yn|part|yn|in / aspect / pred.||cy:asp:yn,cy:pred:yn
                'n|part|yn|aspect / pred. (’n)||cy:asp:yn,cy:pred:yn
                ym|prep|yn|in (+ Nasal Mut. m-)|mut_trig=nasal|cy:mut:nasal,cy:prep:core
                yng|prep|yn|in (+ Nasal Mut. ng-)|mut_trig=nasal|cy:mut:nasal,cy:prep:core
                wedi|aux|wedi|after / have (perf.)|asp=perf|cy:asp:wedi
                dim|part|dim|no / nothing|polarity=neg|cy:neg:ddim
                ddim|part|dim|not (soft-mut. dim!)|polarity=neg,mutation=soft|cy:neg:ddim,cy:mut:soft
                nid|part|ni|not (literary)|polarity=neg|cy:neg:ddim
                nad|part|na|that not (neg. sub.)|polarity=neg|cy:neg:ddim
                hyn|pron|hyn|this / these||cy:pron:core
                hynny|pron|hynny|that / those||cy:pron:core
                er|prep|er|for / since / despite||cy:prep:core
                â|prep|â|with (+AM)|mut_trig=aspirate|cy:prep:core
                ni|pron|ni|we / us|per=1,num=pl|cy:pron:core
                nac|part|na|no / nor|polarity=neg|cy:neg:ddim
                nag|part|na|no / than|polarity=neg|cy:neg:ddim
                bod|verb|bod|to be (verb-noun)|form=vn|cy:verb:bod,cy:verb:vn
                dw|aux|bod|am (1sg colloq.)|tense=pres,per=1,num=sg|cy:verb:bod
                ydw|aux|bod|am (1sg)|tense=pres,per=1,num=sg|cy:verb:bod
                rydw|aux|bod|am (1sg)|tense=pres,per=1,num=sg|cy:verb:bod
                wyt|aux|bod|are (2sg ti)|tense=pres,per=2,num=sg|cy:verb:bod
                rwyt|aux|bod|are (2sg)|tense=pres,per=2,num=sg|cy:verb:bod
                mae|aux|bod|is / are (3sg)|tense=pres,per=3,num=sg|cy:verb:bod
                ydy|aux|bod|is (3sg Q/ans)|tense=pres,per=3,num=sg|cy:verb:bod
                yw|aux|bod|is (3sg ident.)|tense=pres,per=3,num=sg|cy:verb:bod
                sy|aux|bod|who/which is (rel.)|tense=pres,rel=yes|cy:verb:bod
                sydd|aux|bod|who/which is (rel.)|tense=pres,rel=yes|cy:verb:bod
                dyn|aux|bod|are (1pl)|tense=pres,per=1,num=pl|cy:verb:bod
                dych|aux|bod|are (2pl/chi)|tense=pres,per=2,num=pl|cy:verb:bod
                dach|aux|bod|are (2pl North)|tense=pres,per=2,num=pl|cy:verb:bod
                ydych|aux|bod|are (2pl/chi)|tense=pres,per=2,num=pl|cy:verb:bod
                maen|aux|bod|are (3pl)|tense=pres,per=3,num=pl|cy:verb:bod
                dydw|aux|bod|am not (1sg neg)|tense=pres,per=1,num=sg,polarity=neg|cy:neg:ddim,cy:verb:bod
                dydy|aux|bod|is not (3sg neg)|tense=pres,per=3,num=sg,polarity=neg|cy:neg:ddim,cy:verb:bod
                oes|aux|bod|is there (Q/exist)|tense=pres,per=3,num=sg|cy:verb:bod
                does|aux|bod|there isn’t (neg)|tense=pres,per=3,num=sg,polarity=neg|cy:neg:ddim,cy:verb:bod
                roedd|aux|bod|was (3sg impf)|tense=past,per=3,num=sg|cy:verb:bod
                oedd|aux|bod|was (3sg impf)|tense=past,per=3,num=sg|cy:verb:bod
                roeddwn|aux|bod|was (1sg impf)|tense=past,per=1,num=sg|cy:verb:bod
                bydda|aux|bod|will be (1sg)|tense=fut,per=1,num=sg|cy:tense:FUT,cy:verb:bod
                byddi|aux|bod|will be (2sg)|tense=fut,per=2,num=sg|cy:tense:FUT,cy:verb:bod
                bydd|aux|bod|will be (3sg)|tense=fut,per=3,num=sg|cy:tense:FUT,cy:verb:bod
                byddwn|aux|bod|will/would be (1pl/1sg)|mood=cond,per=1|cy:mood:COND,cy:verb:bod
                baswn|aux|bod|would be (1sg)|mood=cond,per=1,num=sg|cy:mood:COND,cy:verb:bod
                baset|aux|bod|would be (2sg)|mood=cond,per=2,num=sg|cy:mood:COND,cy:verb:bod
                basai|aux|bod|would be (3sg)|mood=cond,per=3,num=sg|cy:mood:COND,cy:verb:bod
                es|verb|mynd|went (1sg)|tense=past,per=1,num=sg|cy:tense:PST
                aeth|verb|mynd|went (3sg)|tense=past,per=3,num=sg|cy:tense:PST
                des|verb|dod|came (1sg)|tense=past,per=1,num=sg|cy:tense:PST
                daeth|verb|dod|came (3sg)|tense=past,per=3,num=sg|cy:tense:PST
                gwnes|verb|gwneud|did (1sg)|tense=past,per=1,num=sg|cy:tense:PST
                gwnaeth|verb|gwneud|did (3sg)|tense=past,per=3,num=sg|cy:tense:PST
                dewch|verb|dod|come! (imp. pl/chi)|mood=imp,per=2,num=pl|cy:mood:IMP
                gwela|verb|gweld|will see (1sg)|tense=fut,per=1,num=sg|cy:tense:FUT
                gwelwch|verb|gweld|you see (2pl/chi)|tense=pres,per=2,num=pl|cy:tense:FUT
                i|prep|i|to (+SM) / I (pron.)||cy:prep:core,cy:pron:core
                fi|pron|fi|I / me|per=1,num=sg|cy:pron:core
                ti|pron|ti|you (informal sg.)|per=2,num=sg|cy:pron:core
                di|pron|ti|you (echo/obj. 2sg)|per=2,num=sg|cy:pron:core
                e|pron|ef|he / him (South)|per=3,num=sg,gen=m|cy:pron:core
                fe|pron|ef|he / him (South)|per=3,num=sg,gen=m|cy:pron:core
                fo|pron|ef|he / him (North)|per=3,num=sg,gen=m|cy:pron:core
                hi|pron|hi|she / her|per=3,num=sg,gen=f|cy:pron:core
                chi|pron|chi|you (pl. / polite)|per=2,num=pl|cy:pron:core
                nhw|pron|hwy|they / them|per=3,num=pl|cy:pron:core
                fy|det|fy|my (+ Nasal Mut.!)|per=1,num=sg,mut_trig=nasal|cy:mut:nasal,cy:pron:core
                dy|det|dy|your (+ Soft Mut.!)|per=2,num=sg,mut_trig=soft|cy:mut:soft,cy:pron:core
                ei|det|ei|his (+SM) / her (+AM)|per=3,num=sg|cy:mut:soft,cy:pron:core
                ein|det|ein|our|per=1,num=pl|cy:pron:core
                eich|det|eich|your (pl./polite)|per=2,num=pl|cy:pron:core
                eu|det|eu|their|per=3,num=pl|cy:pron:core
                popeth|pron|popeth|everything||cy:pron:core
                beth|pron|beth|what||cy:pron:core
                pwy|pron|pwy|who||cy:pron:core
                o|prep|o|from / of (+SM)|mut_trig=soft|cy:prep:core
                am|prep|am|for / about / at (+SM)|mut_trig=soft|cy:prep:core
                ar|prep|ar|on (+SM)|mut_trig=soft|cy:prep:core
                gan|prep|gan|by / with (+SM)|mut_trig=soft|cy:prep:core
                gyda|prep|gyda|with (+AM)|mut_trig=aspirate|cy:prep:core
                wrth|prep|wrth|by / next to (+SM)|mut_trig=soft|cy:prep:core
                mewn|prep|mewn|in (indefinite)||cy:prep:core
                dros|prep|dros|over / for (+SM)|mut_trig=soft|cy:prep:core
                trwy|prep|trwy|through (+SM)|mut_trig=soft|cy:prep:core
                heb|prep|heb|without (+SM)|mut_trig=soft|cy:prep:core
                a|conj|a|and (+Aspirate Mut.)|mut_trig=aspirate|cy:conj:core,cy:mut:aspirate
                ac|conj|a|and (before vowel)||cy:conj:core
                ond|conj|ond|but||cy:conj:core
                neu|conj|neu|or (+SM)|mut_trig=soft|cy:conj:core
                os|conj_sub|os|if||cy:conj:core
                pan|conj_sub|pan|when (+SM)|mut_trig=soft|cy:conj:core
                oherwydd|conj_sub|oherwydd|because||cy:conj:core
                fel|prep|fel|like / as||cy:prep:core
                sut|adv|sut|how||cy:pos:adv
                shwmae|intj|shwmae|hey! / how’s it going?||cy:pos:adv
                helo|intj|helo|hello!||cy:pos:adv
                diolch|intj|diolch|thank you / thanks!||cy:pos:adv
                croeso|intj|croeso|welcome / you’re welcome||cy:pos:adv
                hwyl|noun|hwyl|fun / cheer / bye!|gen=f|cy:pos:noun
                iawn|adv|iawn|very / fine / okay!||cy:pos:adv
                heddiw|adv|heddiw|today||cy:pos:adv
                yfory|adv|yfory|tomorrow||cy:pos:adv
                ddoe|adv|ddoe|yesterday||cy:pos:adv
                nawr|adv|nawr|now (South)||cy:pos:adv
                rwan|adv|rŵan|now (North)||cy:pos:adv
                yma|adv|yma|here||cy:pos:adv
                yna|adv|yna|there / then||cy:pos:adv
                eisiau|noun|eisiau|want / need||cy:verb:vn
                gwbl|noun|cwbl|all (soft-mut.: o gwbl)|mutation=soft|cy:mut:soft,cy:pos:noun
                ots|noun|ots|matter / odds (dim ots)||cy:pos:noun
                mewn_adv|adv|mewn|in / inside||cy:pos:adv
                """
            )
            .associate { p ->
                p[0] to
                    CyClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = p[5].split(',').filter(String::isNotEmpty),
                    )
            }

    val CY_VERB_SUFFIX_RULES: List<CyVerbSuffixRule> =
        listOf(
            CyVerbSuffixRule(
                "ais",
                mapOf("tense" to "past", "per" to "1", "num" to "sg"),
                "cy:tense:PST",
            ),
            CyVerbSuffixRule(
                "aist",
                mapOf("tense" to "past", "per" to "2", "num" to "sg"),
                "cy:tense:PST",
            ),
            CyVerbSuffixRule(
                "odd",
                mapOf("tense" to "past", "per" to "3", "num" to "sg"),
                "cy:tense:PST",
            ),
            CyVerbSuffixRule(
                "wch",
                mapOf("mood" to "imp", "per" to "2", "num" to "pl"),
                "cy:mood:IMP",
            ),
        )

    private const val G_DEL_INITIALS = "aeiouwyrlâêîôûŵŷ"
    private val NM_PRIORITY_PREVS = setOf("fy", "ym", "yng")
    private val AM_PRIORITY_PREVS = setOf("a", "â", "gyda", "tri", "chwe", "tua")
    private val ASPECT_MARKERS = setOf("yn", "'n", "wedi")

    fun foldCy(s: String): String {
        val t = s.replace('’', '\'').replace('‘', '\'').lowercase(Locale.ROOT).trim()
        return V2GrammarPackEngine.stripNonSpacingMarks(t)
    }

    fun unmutateCandidatesCy(low: String, prevLow: String = ""): List<CyMutationCand> {
        val out = mutableListOf<CyMutationCand>()
        val seen = HashSet<Pair<String, String>>()

        fun add(cand: String, mtype: String, rule: String) {
            if (cand.length >= 2 && seen.add(cand to mtype)) {
                out += CyMutationCand(cand, mtype, rule)
            }
        }

        fun emitTable(table: List<Pair<String, List<String>>>, mtype: String, skipDd: Boolean) {
            for ((pref, rads) in table) {
                if (!low.startsWith(pref) || low.length <= pref.length) continue
                if (skipDd && pref == "d" && low.startsWith("dd")) continue
                val tail = low.substring(pref.length)
                for (rad in rads) add(rad + tail, mtype, "$rad → $pref")
            }
        }

        fun emitNm() = emitTable(CY_NASAL_REV, "nasal", skipDd = false)
        fun emitAm() = emitTable(CY_ASP_REV, "aspirate", skipDd = false)
        fun emitSm() {
            emitTable(CY_SOFT_REV, "soft", skipDd = true)
            if (low.isNotEmpty() && low[0] in G_DEL_INITIALS) {
                add("g" + low, "soft", "g → ∅")
            }
        }

        when {
            prevLow in NM_PRIORITY_PREVS || prevLow == "yn" -> {
                emitNm()
                emitSm()
                emitAm()
            }
            prevLow in AM_PRIORITY_PREVS -> {
                emitAm()
                emitSm()
                emitNm()
            }
            else -> {
                emitSm()
                emitNm()
                emitAm()
            }
        }
        return out
    }

    fun humanCyFeats(feats: String): CyFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        applyMutFormMoodTense(parts, f, cards)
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
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val tmf =
            f["tense"].orEmpty().ifEmpty { f["mood"].orEmpty() }.ifEmpty { f["form"].orEmpty() }
        val lbl =
            listOf(f["mutation"].orEmpty(), f["gen"].orEmpty(), perNum, tmf)
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return CyFeatResult(f, cards, lbl)
    }

    private fun applyMutFormMoodTense(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        when {
            "MUT_SM" in parts -> {
                f["mutation"] = "soft"
                cards += "cy:mut:soft"
            }
            "MUT_NM" in parts -> {
                f["mutation"] = "nasal"
                cards += "cy:mut:nasal"
            }
            "MUT_AM" in parts -> {
                f["mutation"] = "aspirate"
                cards += "cy:mut:aspirate"
            }
        }
        if ("VN" in parts || "NFIN" in parts) {
            f["form"] = "vn"
            cards += "cy:verb:vn"
        }
        when {
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "cy:mood:IMP"
            }
            "COND" in parts -> {
                f["mood"] = "cond"
                cards += "cy:mood:COND"
            }
        }
        when {
            "PST" in parts || "IPFV" in parts -> {
                f["tense"] = "past"
                cards += "cy:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "cy:tense:FUT"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "cy:asp:yn"
            }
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
            val lem = p?.lemma.orEmpty()
            detectMutAndConjPrep(tokens, wordIdxs, k, wi, raw, lem, feats, out)
            if (low in CY_BOD_FORMS) {
                detectBodAspect(tokens, wordIdxs, k, wi, raw, out)
            }
        }
        return out
    }

    private fun detectMutAndConjPrep(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        lem: String,
        feats: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        val mut = feats["mutation"]
        if (mut == "soft" || mut == "nasal" || mut == "aspirate") {
            val mLbl =
                when (mut) {
                    "soft" -> "Soft Mutation"
                    "nasal" -> "Nasal Mutation"
                    else -> "Aspirate Mutation"
                }
            val stI = if (k > 0) wordIdxs[k - 1] else wi
            val surf = if (stI != wi) "${tokens[stI].raw} $raw" else raw
            val rule = feats["mut_rule"] ?: mut
            out +=
                ClauseBracket(
                    type = "${mut}_mutation_cy",
                    shortLabel = mLbl,
                    label = "Welsh $mLbl ($raw ← $lem)",
                    surface = surf,
                    explanation =
                        "Initial consonant mutation: radical “$lem” mutates into “$raw” ($rule).",
                    startIdx = stI,
                    endIdx = wi,
                )
        }
        if (feats["conj_prep"] == "yes") {
            out +=
                ClauseBracket(
                    type = "conjugated_prep_cy",
                    shortLabel = "conj. prep",
                    label = "Conjugated preposition ($raw ← $lem)",
                    surface = raw,
                    explanation =
                        "Welsh fuses person endings directly onto preposition “$lem” → “$raw”.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
    }

    private fun detectBodAspect(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        out: MutableList<ClauseBracket>,
    ) {
        val endM = minOf(wordIdxs.size, k + 5)
        for (m in (k + 1) until endM) {
            val wj = wordIdxs[m]
            val nj = tokens[wj].raw.replace('’', '\'').lowercase(Locale.ROOT)
            if (nj in ASPECT_MARKERS && m + 1 < wordIdxs.size) {
                val wk = wordIdxs[m + 1]
                val rj = tokens[wj].raw
                val rk = tokens[wk].raw
                val asp = if (nj == "wedi") "perfect (wedi)" else "ongoing (yn)"
                out +=
                    ClauseBracket(
                        type = "bod_aspect_vso_cy",
                        shortLabel = "VSO bod+$nj",
                        label = "VSO bod + $asp ($raw … $rj $rk)",
                        surface = "$raw … $rj $rk",
                        explanation =
                            "Welsh VSO periphrastic aspect: conjugated bod + $nj + “$rk”.",
                        startIdx = wi,
                        endIdx = wk,
                    )
                break
            }
        }
    }
}
