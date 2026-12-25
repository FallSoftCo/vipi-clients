package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class SqClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class SqFusedCliticSpec(
    val lemma: String,
    val gloss: String,
    val sublabel: String,
    val pairs: List<Pair<String, String>>,
)

internal data class SqAdmirSpec(
    val lemma: String,
    val pos: String,
    val gloss: String,
    val perNum: String,
)

internal data class SqDefSuffixRule(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
    val adds: List<String>,
)

internal data class SqVerbFallbackRule(
    val suffix: String,
    val features: Map<String, String>,
    val label: String,
    val vends: List<String>,
)

internal data class SqDerivFallbackRule(
    val suffix: String,
    val pos: String,
    val dropChars: Int,
    val addStr: String,
    val features: Map<String, String>,
    val label: String,
    val cardId: String,
)

internal data class SqFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object SqGrammarRules {
    const val SQ_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Albanian-STAF (CC BY-SA 4.0) · FrequencyWords (MIT)"

    val TOKEN_RE_SQ =
        Regex(
            """[A-Za-zÇËçë]++(?:['’][A-Za-zÇËçë]++)*+(?:-[A-Za-zÇËçë]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zÇËçë]""")

    val SQ_FUSED_CLITICS: Map<String, SqFusedCliticSpec> =
        mapOf(
            "ma" to
                SqFusedCliticSpec(
                    "më",
                    "it to me (më+e)",
                    "1sg.dat + 3sg.acc",
                    listOf("më" to "to me", "e" to "it/him/her"),
                ),
            "ta" to
                SqFusedCliticSpec(
                    "të",
                    "it to you (të+e)",
                    "2sg.dat + 3sg.acc",
                    listOf("të" to "to you", "e" to "it/him/her"),
                ),
            "ia" to
                SqFusedCliticSpec(
                    "i",
                    "it to him/her (i+e)",
                    "3sg.dat + 3sg.acc",
                    listOf("i" to "to him/her", "e" to "it/him/her"),
                ),
            "ua" to
                SqFusedCliticSpec(
                    "u",
                    "it to them (u+e)",
                    "3pl.dat + 3sg.acc",
                    listOf("u" to "to them", "e" to "it/him/her"),
                ),
            "jua" to
                SqFusedCliticSpec(
                    "ju",
                    "it to you all (ju+e)",
                    "2pl.dat + 3sg.acc",
                    listOf("ju" to "to you pl.", "e" to "it/him/her"),
                ),
            "m'i" to
                SqFusedCliticSpec(
                    "më",
                    "them to me (më+i)",
                    "1sg.dat + 3pl.acc",
                    listOf("më" to "to me", "i" to "them"),
                ),
            "t'i" to
                SqFusedCliticSpec(
                    "të",
                    "them to you (të+i)",
                    "2sg.dat + 3pl.acc",
                    listOf("të" to "to you", "i" to "them"),
                ),
        )

    val SQ_ADMIRATIVE_FORMS: Map<String, SqAdmirSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                paskam|kam|verb|1sg admirative (oh, I have!)|1sg
                paske|kam|verb|2sg admirative (oh, you have!)|2sg
                paska|kam|verb|3sg admirative (turns out to have!)|3sg
                paskemi|kam|verb|1pl admirative (oh, we have!)|1pl
                paskeni|kam|verb|2pl admirative (oh, you all have!)|2pl
                paskan|kam|verb|3pl admirative (turns out they have!)|3pl
                qenkam|jam|aux|1sg admirative (wow, I really am!)|1sg
                qenke|jam|aux|2sg admirative (oh, you really are!)|2sg
                qenka|jam|aux|3sg admirative (wow, it turns out to be!)|3sg
                qenkemi|jam|aux|1pl admirative (wow, we really are!)|1pl
                qenkeni|jam|aux|2pl admirative (oh, you all are!)|2pl
                qenkan|jam|aux|3pl admirative (turns out they are!)|3pl
                ditkam|di|verb|1sg admirative (oh, I know!)|1sg
                ditke|di|verb|2sg admirative (oh, you know!)|2sg
                ditka|di|verb|3sg admirative (turns out he/she knows!)|3sg
                ardhka|vij|verb|3sg admirative (oh, actually came!)|3sg
                ardhkan|vij|verb|3pl admirative (oh, they came!)|3pl
                bëka|bëj|verb|3sg admirative (oh, actually makes/does!)|3sg
                bëke|bëj|verb|2sg admirative (oh, you do!)|2sg
                shkuaka|shkoj|verb|3sg admirative (oh, actually goes!)|3sg
                dashka|dua|verb|3sg admirative (oh, actually wants!)|3sg
                folka|flas|verb|3sg admirative (oh, actually speaks!)|3sg
                pasur|kam|verb|past participle of kam|ptcp
                """
            )
            .associate { p -> p[0] to SqAdmirSpec(p[1], p[2], p[3], p[4]) }

    val SQ_ADMIR_ENDINGS: List<String> = listOf("kam", "ke", "ka", "kemi", "keni", "kan")

    val SQ_DEF_SUFFIXES: List<SqDefSuffixRule> =
        listOf(
            SqDefSuffixRule(
                "ave",
                "pl gen/dat/abl def.",
                mapOf("num" to "pl", "case" to "dat", "def" to "def"),
                listOf("a", "ë", ""),
            ),
            SqDefSuffixRule(
                "eve",
                "pl gen/dat/abl def.",
                mapOf("num" to "pl", "case" to "dat", "def" to "def"),
                listOf("e", "ë", ""),
            ),
            SqDefSuffixRule(
                "ve",
                "pl gen/dat/abl def.",
                mapOf("num" to "pl", "case" to "dat", "def" to "def"),
                listOf("", "ë"),
            ),
            SqDefSuffixRule(
                "ën",
                "f.acc.sg def.",
                mapOf("num" to "sg", "gen" to "f", "case" to "acc", "def" to "def"),
                listOf("ë", ""),
            ),
            SqDefSuffixRule(
                "in",
                "m.acc.sg def.",
                mapOf("num" to "sg", "gen" to "m", "case" to "acc", "def" to "def"),
                listOf("", "ër", "ël", "ë"),
            ),
            SqDefSuffixRule(
                "un",
                "m.acc.sg def.",
                mapOf("num" to "sg", "gen" to "m", "case" to "acc", "def" to "def"),
                listOf(""),
            ),
            SqDefSuffixRule(
                "në",
                "f.acc.sg def.",
                mapOf("num" to "sg", "gen" to "f", "case" to "acc", "def" to "def"),
                listOf(""),
            ),
            SqDefSuffixRule(
                "it",
                "m.gen/dat/abl.sg def.",
                mapOf("num" to "sg", "gen" to "m", "case" to "gen", "def" to "def"),
                listOf("", "ër", "ël"),
            ),
            SqDefSuffixRule(
                "ut",
                "m.gen/dat/abl.sg def.",
                mapOf("num" to "sg", "gen" to "m", "case" to "gen", "def" to "def"),
                listOf(""),
            ),
            SqDefSuffixRule(
                "ës",
                "f.gen/dat/abl.sg def.",
                mapOf("num" to "sg", "gen" to "f", "case" to "gen", "def" to "def"),
                listOf("ë", ""),
            ),
            SqDefSuffixRule(
                "së",
                "f.gen/dat/abl.sg def.",
                mapOf("num" to "sg", "gen" to "f", "case" to "gen", "def" to "def"),
                listOf(""),
            ),
            SqDefSuffixRule(
                "ja",
                "f.nom.sg def.",
                mapOf("num" to "sg", "gen" to "f", "case" to "nom", "def" to "def"),
                listOf("", "e"),
            ),
            SqDefSuffixRule(
                "të",
                "pl def.",
                mapOf("num" to "pl", "case" to "nom", "def" to "def"),
                listOf(""),
            ),
            SqDefSuffixRule(
                "i",
                "m.nom.sg def.",
                mapOf("num" to "sg", "gen" to "m", "case" to "nom", "def" to "def"),
                listOf("", "ër", "ël", "ë"),
            ),
            SqDefSuffixRule(
                "u",
                "m.nom.sg def.",
                mapOf("num" to "sg", "gen" to "m", "case" to "nom", "def" to "def"),
                listOf(""),
            ),
            SqDefSuffixRule(
                "a",
                "f.nom.sg def.",
                mapOf("num" to "sg", "gen" to "f", "case" to "nom", "def" to "def"),
                listOf("ë", ""),
            ),
            SqDefSuffixRule(
                "t",
                "pl def.",
                mapOf("num" to "pl", "case" to "nom", "def" to "def"),
                listOf(""),
            ),
        )

    val SQ_ARTICULATED_ADJS: Set<String> =
        setOf(
            "mirë",
            "mira",
            "madh",
            "madhe",
            "mëdha",
            "mëdhenj",
            "vogël",
            "vogla",
            "vegjël",
            "ri",
            "re",
            "rinj",
            "reja",
            "vjetër",
            "bukur",
            "bukura",
            "bukurë",
            "gjatë",
            "shkurtër",
            "lartë",
            "larta",
            "gjerë",
            "gjera",
            "vështirë",
            "lehtë",
            "fortë",
            "butë",
            "nxehtë",
            "ftohtë",
            "ngrohtë",
            "pastër",
            "bardhë",
            "zi",
            "zezë",
            "kuq",
            "kuqe",
            "kaltër",
            "gjelbër",
            "rëndësishëm",
            "rëndësishme",
            "dukshëm",
            "dukshme",
            "nevojshëm",
            "nevojshme",
            "mundshëm",
            "mundshme",
            "saktë",
            "drejtë",
            "vërtetë",
            "plotë",
            "parë",
            "dytë",
            "tretë",
            "fundit",
            "vetëm",
            "lumtur",
            "gëzuar",
            "lodhur",
            "hapur",
            "mbyllur",
            "shkruar",
            "përgatitur",
        )

    val SQ_PREP_CASES: Set<String> =
        setOf(
            "në",
            "me",
            "për",
            "pa",
            "mbi",
            "nën",
            "nëpër",
            "deri",
            "nga",
            "te",
            "tek",
            "prej",
            "afër",
            "larg",
            "para",
            "pas",
            "gjatë",
            "rreth",
            "kundër",
            "sipas",
        )

    val SQ_GHEG_PARTICIPLES: Set<String> =
        setOf(
            "ba",
            "shku",
            "pa",
            "than",
            "ardh",
            "fol",
            "punu",
            "lexu",
            "hangër",
            "pi",
            "marr",
            "dhan",
            "gjet",
            "kthy",
        )

    val SQ_GHEG_MAP: Map<String, Pair<String, String>> =
        mapOf(
            "ba" to ("bëj" to "do / make"),
            "shku" to ("shkoj" to "go"),
            "pa" to ("shoh" to "see"),
            "than" to ("them" to "say"),
            "ardh" to ("vij" to "come"),
            "fol" to ("flas" to "speak"),
            "punu" to ("punoj" to "work"),
            "lexu" to ("lexoj" to "read"),
        )

    val CLOSED_EXACT_SQ: Map<String, SqClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                jam|aux|jam|am|tense=pres,per=1,num=sg|sq:tense:PRS
                je|aux|jam|are (2sg)|tense=pres,per=2,num=sg|sq:tense:PRS
                është|aux|jam|is|tense=pres,per=3,num=sg|sq:tense:PRS
                jemi|aux|jam|are (1pl)|tense=pres,per=1,num=pl|sq:tense:PRS
                jeni|aux|jam|are (2pl/Ju)|tense=pres,per=2,num=pl|sq:tense:PRS
                janë|aux|jam|are (3pl)|tense=pres,per=3,num=pl|sq:tense:PRS
                isha|aux|jam|was (1sg impf.)|tense=impf,per=1,num=sg|sq:tense:IMPF
                ishe|aux|jam|were (2sg impf.)|tense=impf,per=2,num=sg|sq:tense:IMPF
                ishte|aux|jam|was (3sg impf.)|tense=impf,per=3,num=sg|sq:tense:IMPF
                ishim|aux|jam|were (1pl impf.)|tense=impf,per=1,num=pl|sq:tense:IMPF
                ishin|aux|jam|were (3pl impf.)|tense=impf,per=3,num=pl|sq:tense:IMPF
                jetë|aux|jam|be (3sg subj.)|mood=subj,per=3,num=sg|sq:mood:subj
                jenë|aux|jam|be (3pl subj.)|mood=subj,per=3,num=pl|sq:mood:subj
                kam|aux|kam|have (1sg)|tense=pres,per=1,num=sg|sq:tense:PRS,sq:tense:PERF
                ke|aux|kam|have (2sg)|tense=pres,per=2,num=sg|sq:tense:PRS,sq:tense:PERF
                ka|aux|kam|has / there is|tense=pres,per=3,num=sg|sq:tense:PRS,sq:tense:PERF
                kemi|aux|kam|have (1pl)|tense=pres,per=1,num=pl|sq:tense:PRS,sq:tense:PERF
                keni|aux|kam|have (2pl/Ju)|tense=pres,per=2,num=pl|sq:tense:PRS,sq:tense:PERF
                kanë|aux|kam|have (3pl)|tense=pres,per=3,num=pl|sq:tense:PRS,sq:tense:PERF
                kisha|aux|kam|had (1sg impf.)|tense=impf,per=1,num=sg|sq:tense:IMPF
                kishte|aux|kam|had (3sg impf.)|tense=impf,per=3,num=sg|sq:tense:IMPF
                ketë|aux|kam|have (3sg subj.)|mood=subj,per=3,num=sg|sq:mood:subj
                së|det|i|linking art. (f.gen/dat def.)|gen=f,case=gen,def=def|sq:art:linker
                një|det|një|a / an / one|def=indef|sq:pos:noun
                më|pron|unë|me / to me / more|per=1,num=sg|sq:clitic:obj
                na|pron|ne|us / to us (clitic)|per=1,num=pl|sq:clitic:obj
                u|part|u|medio-passive past clitic|voice=mpass|sq:voice:mid,sq:clitic:obj
                do|part|do|will (future particle)|tense=fut|sq:tense:FUT,sq:mood:subj
                po|part|po|yes / progressive marker||sq:tense:PRS,sq:pos:adv
                nuk|part|nuk|not (factual)|polarity=neg|sq:neg:nuk_mos
                s'|part|nuk|not (clitic)|polarity=neg|sq:neg:nuk_mos
                mos|part|mos|don’t / not (subj./imp.)|polarity=neg|sq:neg:nuk_mos,sq:mood:IMP
                jo|part|jo|no|polarity=neg|sq:neg:nuk_mos
                a|part|a|question particle / or|mood=int|sq:pos:adv
                unë|pron|unë|I|case=nom,per=1,num=sg|sq:pron:core,sq:case:NOM
                ti|pron|ti|you (sg.)|case=nom,per=2,num=sg|sq:pron:core,sq:case:NOM
                ty|pron|ti|you (obj.)|case=acc,per=2,num=sg|sq:pron:core,sq:case:ACC
                mua|pron|unë|me (tonic obj.)|case=acc,per=1,num=sg|sq:pron:core,sq:case:ACC
                ai|pron|ai|he / that (m.)|case=nom,per=3,num=sg,gen=m|sq:pron:core
                ajo|pron|ajo|she / that (f.)|case=nom,per=3,num=sg,gen=f|sq:pron:core
                ne|pron|ne|we|case=nom,per=1,num=pl|sq:pron:core
                ju|pron|ju|you (pl./polite Ju)|per=2,num=pl|sq:pron:core
                ata|pron|ata|they (m./mixed)|per=3,num=pl,gen=m|sq:pron:core
                ato|pron|ato|they (f.)|per=3,num=pl,gen=f|sq:pron:core
                ky|det|ky|this (m.)|gen=m,num=sg|sq:pron:core
                kjo|det|kjo|this (f.)|gen=f,num=sg|sq:pron:core
                këtë|det|ky|this (acc.)|case=acc,num=sg|sq:pron:core,sq:case:ACC
                im|det|im|my (m.)|gen=m,num=sg|sq:pron:core
                ime|det|im|my (f.)|gen=f,num=sg|sq:pron:core
                tim|det|im|my (m.obl.)|gen=m,case=acc|sq:pron:core
                tij|pron|ai|his (gen.)|case=gen,gen=m|sq:pron:core,sq:case:GEN_DAT
                saj|pron|ajo|her / hers (gen.)|case=gen,gen=f|sq:pron:core,sq:case:GEN_DAT
                çfarë|pron|çfarë|what||sq:pron:core
                kush|pron|kush|who|case=nom|sq:pron:core
                cili|pron|cili|which / who (m.)||sq:pron:core
                gjë|noun|gjë|thing / anything|gen=f,num=sg|sq:pos:noun
                në|prep|në|in / at / to|gov_case=acc|sq:prep:core
                me|prep|me|with|gov_case=acc|sq:prep:core
                për|prep|për|for / about|gov_case=acc|sq:prep:core
                nga|prep|nga|from / toward (+Nom!)|gov_case=nom|sq:prep:core,sq:case:NOM
                te|prep|te|at (someone’s, +Nom!)|gov_case=nom|sq:prep:core,sq:case:NOM
                tek|prep|te|at (someone’s, +Nom!)|gov_case=nom|sq:prep:core,sq:case:NOM
                prej|prep|prej|from / of (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
                pa|prep|pa|without|gov_case=acc|sq:prep:core
                mbi|prep|mbi|on / over|gov_case=acc|sq:prep:core
                nën|prep|nën|under|gov_case=acc|sq:prep:core
                afër|prep|afër|near (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
                para|prep|para|before / in front (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
                pas|prep|pas|after / behind (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
                gjatë|prep|gjatë|during (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
                rreth|prep|rreth|around / about (+Abl)|gov_case=abl|sq:prep:core,sq:case:ABL
                deri|prep|deri|until / up to|gov_case=acc|sq:prep:core
                dhe|conj|dhe|and||sq:conj:core
                edhe|conj|edhe|and / also||sq:conj:core
                por|conj|por|but||sq:conj:core
                ose|conj|ose|or||sq:conj:core
                që|conj_sub|që|that / who / which||sq:conj:core
                se|conj_sub|se|that / because / than||sq:conj:core
                sepse|conj_sub|sepse|because||sq:conj:core
                kur|conj_sub|kur|when||sq:conj:core
                nëse|conj_sub|nëse|if||sq:conj:core
                ndërsa|conj_sub|ndërsa|while / whereas||sq:conj:core
                si|adv|si|how / like / as||sq:pos:adv
                ku|adv|ku|where||sq:pos:adv
                sa|adv|sa|how much / how!||sq:pos:adv
                pse|adv|pse|why||sq:pos:adv
                këtu|adv|këtu|here||sq:pos:adv
                atje|adv|atje|there||sq:pos:adv
                tani|adv|tani|now||sq:pos:adv
                sot|adv|sot|today||sq:pos:adv
                nesër|adv|nesër|tomorrow||sq:pos:adv
                dje|adv|dje|yesterday||sq:pos:adv
                shumë|adv|shumë|very / much||sq:pos:adv
                mirë|adv|mirë|well / good||sq:pos:adv
                bukur|adv|bukur|nicely / beautifully||sq:pos:adv
                herët|adv|herët|early||sq:pos:adv
                shpejt|adv|shpejt|quickly||sq:pos:adv
                çdo|det|çdo|every / each||sq:pron:core
                o|intj|o|oh! (vocative marker)||sq:register:gheg
                faleminderit|intj|faleminderit|thank you!||sq:pos:adv
                çkemi|intj|çkemi|hey, what’s up?!||sq:register:gheg
                tung|intj|tung|hi / bye (Gheg)||sq:register:gheg
                mirëmëngjes|intj|mirëmëngjes|good morning||sq:pos:adv
                mirëdita|intj|mirëdita|good afternoon||sq:pos:adv
                """
            )
            .associate { p ->
                p[0] to
                    SqClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = p[5].split(',').filter(String::isNotEmpty),
                    )
            }

    val SQ_VERB_FALLBACKS: List<SqVerbFallbackRule> =
        listOf(
            SqVerbFallbackRule(
                "oni",
                mapOf("per" to "2", "num" to "pl", "tense" to "pres"),
                "2pl/imp",
                listOf("oj"),
            ),
            SqVerbFallbackRule(
                "eni",
                mapOf("per" to "2", "num" to "pl", "tense" to "pres"),
                "2pl/imp",
                listOf("ej", "j", ""),
            ),
            SqVerbFallbackRule(
                "ni",
                mapOf("per" to "2", "num" to "pl", "mood" to "imp"),
                "2pl/imp",
                listOf("", "j"),
            ),
            SqVerbFallbackRule(
                "ojnë",
                mapOf("per" to "3", "num" to "pl", "tense" to "pres"),
                "3pl pres",
                listOf("oj"),
            ),
            SqVerbFallbackRule(
                "ejnë",
                mapOf("per" to "3", "num" to "pl", "tense" to "pres"),
                "3pl pres",
                listOf("ej"),
            ),
            SqVerbFallbackRule(
                "jmë",
                mapOf("per" to "1", "num" to "pl", "tense" to "pres"),
                "1pl pres",
                listOf("j"),
            ),
            SqVerbFallbackRule(
                "ova",
                mapOf("per" to "1", "num" to "sg", "tense" to "aor"),
                "1sg aor",
                listOf("oj"),
            ),
            SqVerbFallbackRule(
                "ove",
                mapOf("per" to "2", "num" to "sg", "tense" to "aor"),
                "2sg aor",
                listOf("oj"),
            ),
            SqVerbFallbackRule(
                "oi",
                mapOf("per" to "3", "num" to "sg", "tense" to "aor"),
                "3sg aor",
                listOf("oj"),
            ),
            SqVerbFallbackRule(
                "uam",
                mapOf("per" to "1", "num" to "pl", "tense" to "aor"),
                "1pl aor",
                listOf("oj"),
            ),
            SqVerbFallbackRule(
                "uan",
                mapOf("per" to "3", "num" to "pl", "tense" to "aor"),
                "3pl aor",
                listOf("oj"),
            ),
            SqVerbFallbackRule("uar", mapOf("form" to "ptcp"), "participle", listOf("oj")),
            SqVerbFallbackRule(
                "hem",
                mapOf("per" to "1", "num" to "sg", "voice" to "mpass"),
                "1sg mpass",
                listOf("j", "oj", ""),
            ),
            SqVerbFallbackRule(
                "het",
                mapOf("per" to "3", "num" to "sg", "voice" to "mpass"),
                "3sg mpass",
                listOf("j", "oj", ""),
            ),
            SqVerbFallbackRule(
                "hen",
                mapOf("per" to "3", "num" to "pl", "voice" to "mpass"),
                "3pl mpass",
                listOf("j", "oj", ""),
            ),
        )

    val SQ_DERIV_FALLBACKS: List<SqDerivFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                imeve|noun|3||num=pl,case=dat,def=def|pl.obl def.|sq:def:article
                imet|noun|2||num=pl,def=def|pl def.|sq:def:article
                imin|noun|2||num=sg,case=acc,def=def|acc.sg def.|sq:def:article
                imit|noun|2||num=sg,case=gen,def=def|gen/dat.sg def.|sq:def:article
                imi|noun|1||num=sg,case=nom,def=def|nom.sg def.|sq:def:article
                ime|noun|1||num=pl,def=indef|pl indef.|sq:pos:noun
                im|noun|0||num=sg,def=indef|verbal noun|sq:pos:noun
                izmi|noun|1|ëm|num=sg,def=def|m.sg def.|sq:def:article
                izmin|noun|2|ëm|num=sg,case=acc,def=def|m.acc def.|sq:def:article
                izmit|noun|2|ëm|num=sg,case=gen,def=def|m.gen def.|sq:def:article
                izëm|noun|0||num=sg,def=indef|abstract noun|sq:pos:noun
                sinë|noun|2||num=sg,gen=f,case=acc,def=def|f.acc def.|sq:def:article
                sisë|noun|2||num=sg,gen=f,case=gen,def=def|f.gen def.|sq:def:article
                sia|noun|1||num=sg,gen=f,case=nom,def=def|f.nom def.|sq:def:article
                ike|adj|1||gen=f|f./pl adj|sq:pos:adj
                ikë|adj|1||gen=f|f./pl adj|sq:pos:adj
                ik|adj|0|||adj (-ik)|sq:pos:adj
                ore|adj|1||gen=f|f./pl adj|sq:pos:adj
                ale|adj|1||gen=f|f./pl adj|sq:pos:adj
                ive|adj|1||gen=f|f./pl adj|sq:pos:adj
                shme|adj|4|shëm|gen=f|f./pl adj|sq:pos:adj
                shëm|adj|0|||adj (-shëm)|sq:pos:adj
                isht|adv|0|||adv (-isht)|sq:pos:adv
                """
            )
            .map { p ->
                SqDerivFallbackRule(
                    suffix = p[0],
                    pos = p[1],
                    dropChars = p[2].toInt(),
                    addStr = p[3],
                    features = V2GrammarPackEngine.parseFeatMap(p[4]),
                    label = p[5],
                    cardId = p[6],
                )
            }

    private val CASE_MAP =
        listOf(
            "NOM" to "sq:case:NOM",
            "ACC" to "sq:case:ACC",
            "GEN" to "sq:case:GEN_DAT",
            "DAT" to "sq:case:GEN_DAT",
            "ABL" to "sq:case:ABL",
        )
    private val CLITIC_DOUBLING_PRONS = setOf("më", "të", "i", "e", "na", "ju")
    private val NOM_PREPS = setOf("nga", "te", "tek")
    private val NOUN_PRON_PROPN = setOf("noun", "pron", "propn")

    fun foldSq(s: String): String =
        V2GrammarPackEngine.stripNonSpacingMarks(s.lowercase(Locale.ROOT).trim().replace('’', '\''))

    fun foldSqPhrase(s: String): String = foldSq(s).replace("'", "")

    fun humanSqFeats(feats: String): SqFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        when {
            "ADM" in parts || "ADMIR" in parts -> {
                f["mood"] = "adm"
                cards += "sq:mood:admirative"
            }
            "SBJV" in parts -> {
                f["mood"] = "subj"
                cards += "sq:mood:subj"
            }
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "sq:mood:IMP"
            }
        }
        when {
            "DEF" in parts -> {
                f["def"] = "def"
                cards += "sq:def:article"
            }
            "NDEF" in parts || "INDF" in parts -> f["def"] = "indef"
        }
        if ("MPASS" in parts || "PASS" in parts) {
            f["voice"] = "mpass"
            cards += "sq:voice:mid"
        }
        for ((c, cid) in CASE_MAP) {
            if (c in parts) {
                f["case"] = c.lowercase(Locale.ROOT)
                cards += cid
                break
            }
        }
        applyTenseAndAgr(parts, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val moodNonAdm = if (f["mood"] == "adm") "" else f["mood"].orEmpty()
        val lbl =
            listOf(
                    if (f["mood"] == "adm") "ADMIR" else "",
                    f["case"].orEmpty(),
                    f["def"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                    f["tense"].orEmpty().ifEmpty { moodNonAdm },
                    if (f["voice"] == "mpass") "mpass" else "",
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return SqFeatResult(f, cards, lbl)
    }

    private fun applyTenseAndAgr(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        when {
            "AOR" in parts || ("PST" in parts && "IPFV" !in parts) -> {
                f["tense"] = "aor"
                cards += "sq:tense:AOR"
            }
            "IPFV" in parts -> {
                f["tense"] = "impf"
                cards += "sq:tense:IMPF"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "sq:tense:FUT"
            }
            "PRS" in parts && f["mood"] != "adm" && f["mood"] != "imp" -> {
                f["tense"] = "pres"
                cards += "sq:tense:PRS"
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
            val low = raw.lowercase(Locale.ROOT).replace('’', '\'')
            val p = tokens[wi].primary
            val feats = p?.features.orEmpty()
            detectAdmirDefAndLinker(tokens, wordIdxs, k, wi, raw, low, p, feats, out)
            detectClauseAndClitics(tokens, wordIdxs, k, wi, raw, low, p, feats, out)
        }
        return out
    }

    private fun detectAdmirDefAndLinker(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        low: String,
        p: UniversalEntry?,
        feats: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        val lem = p?.lemma.orEmpty()
        if (feats["mood"] == "adm") {
            out +=
                ClauseBracket(
                    type = "admirative_mood_sq",
                    shortLabel = "admirative",
                    label = "Admirative mood / habitore ($raw)",
                    surface = raw,
                    explanation =
                        "Albanian admirative “$raw” ($lem) expresses surprise, wonder, or sudden realization!",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (feats["def"] == "def" && p?.pos == "noun") {
            out +=
                ClauseBracket(
                    type = "postposed_definite_sq",
                    shortLabel = "def. noun",
                    label = "Postposed definite article ($raw)",
                    surface = raw,
                    explanation =
                        "Albanian glues the definite article onto the end of “$lem” → “$raw”.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if ((feats["role"] == "linking_article" || low == "së") && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val rj = tokens[wj].raw
            val p2 = tokens[wj].primary
            val kindLbl = if (p2?.pos in NOUN_PRON_PROPN) "genitive" else "adjective"
            out +=
                ClauseBracket(
                    type = "linking_article_sq",
                    shortLabel = "linker $raw",
                    label = "Preposed linking article ($raw $rj — $kindLbl)",
                    surface = "$raw $rj",
                    explanation =
                        "Albanian linking article “$raw” agrees with the head noun to link $kindLbl “$rj”!",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
    }

    private fun detectClauseAndClitics(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        low: String,
        p: UniversalEntry?,
        feats: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        if (
            low == "do" &&
                k + 2 < wordIdxs.size &&
                tokens[wordIdxs[k + 1]].raw.lowercase(Locale.ROOT) == "të"
        ) {
            val rj = tokens[wordIdxs[k + 1]].raw
            val wk = wordIdxs[k + 2]
            val rk = tokens[wk].raw
            out +=
                ClauseBracket(
                    type = "future_do_te_sq",
                    shortLabel = "do të (fut)",
                    label = "Albanian future (do të $rk)",
                    surface = "$raw $rj $rk",
                    explanation = "Invariant future particle do + subjunctive të + finite verb.",
                    startIdx = wi,
                    endIdx = wk,
                )
        } else if (
            p?.pos == "part" &&
                low == "të" &&
                k + 1 < wordIdxs.size &&
                !(k > 0 && tokens[wordIdxs[k - 1]].raw.lowercase(Locale.ROOT) == "do")
        ) {
            val wj = wordIdxs[k + 1]
            val rj = tokens[wj].raw
            out +=
                ClauseBracket(
                    type = "subjunctive_te_sq",
                    shortLabel = "të-subj.",
                    label = "Albanian subjunctive (të $rj)",
                    surface = "$raw $rj",
                    explanation =
                        "Standard Tosk Albanian replaces infinitives with subjunctive particle të + conjugated verb.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        detectCliticsAndPrep(tokens, wordIdxs, k, wi, raw, low, p, feats, out)
    }

    private fun detectCliticsAndPrep(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        low: String,
        p: UniversalEntry?,
        feats: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        if (feats["clitic"] == "fused_pair") {
            out +=
                ClauseBracket(
                    type = "fused_clitic_sq",
                    shortLabel = "fused clitic",
                    label = "Fused clitic pair ($raw)",
                    surface = raw,
                    explanation =
                        p?.extraNote.orEmpty().ifEmpty {
                            "Indirect + direct object clitics fused into one word."
                        },
                    startIdx = wi,
                    endIdx = wi,
                )
        } else if (low in CLITIC_DOUBLING_PRONS && p?.pos == "pron" && k + 2 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val wk = wordIdxs[k + 2]
            if (
                tokens[wj].primary?.pos == "verb" &&
                    tokens[wk].primary?.features?.get("def") == "def"
            ) {
                val rj = tokens[wj].raw
                val rk = tokens[wk].raw
                out +=
                    ClauseBracket(
                        type = "clitic_doubling_sq",
                        shortLabel = "clitic doubling",
                        label = "Clitic doubling ($raw $rj $rk)",
                        surface = "$raw $rj $rk",
                        explanation = "Pre-verbal clitic “$raw” doubles definite object “$rk”!",
                        startIdx = wi,
                        endIdx = wk,
                    )
            }
        }
        if (
            low == "me" &&
                k + 1 < wordIdxs.size &&
                tokens[wordIdxs[k + 1]].primary?.features?.get("register") == "gheg"
        ) {
            val wj = wordIdxs[k + 1]
            val rj = tokens[wj].raw
            out +=
                ClauseBracket(
                    type = "gheg_me_infinitive",
                    shortLabel = "Gheg me+inf",
                    label = "Gheg infinitive (me $rj)",
                    surface = "$raw $rj",
                    explanation =
                        "Northern Albania & Kosovo Gheg uses me + short participle where standard Tosk uses të + subjunctive.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        if (low == "po" && feats["aspect"] == "prog" && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val rj = tokens[wj].raw
            out +=
                ClauseBracket(
                    type = "progressive_po_sq",
                    shortLabel = "po (prog.)",
                    label = "Live progressive (po $rj)",
                    surface = "$raw $rj",
                    explanation =
                        "Pre-verbal particle po marks an action underway at this exact moment.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        if (low in NOM_PREPS && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            if (tokens[wj].primary?.pos in NOUN_PRON_PROPN) {
                val rj = tokens[wj].raw
                out +=
                    ClauseBracket(
                        type = "prep_nominative_sq",
                        shortLabel = "$low +Nom!",
                        label = "Nominative-governing preposition ($raw $rj)",
                        surface = "$raw $rj",
                        explanation =
                            "Uniquely in the Balkans, Albanian “$low” governs the Nominative case!",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
    }
}
