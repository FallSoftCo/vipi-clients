package co.fallsoft.vipi.immersion

import java.util.Locale

/** Static English (`en`) linguistic tables, contraction rules, and UniMorph decoders. */
internal object EnGrammarRules {
    data class AuxVerbSpec(
        val subpos: String,
        val features: Map<String, String>,
        val gloss: String,
    )

    data class SpokenReductionSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val morphemes: List<MorphemePiece>,
    )

    data class ClosedEnSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val subpos: String,
        val cardId: String,
    )

    data class SuffixFallbackRule(
        val suffix: String,
        val restores: List<String>,
        val posWant: Set<String>,
        val cardId: String,
        val label: String,
        val features: Map<String, String>,
    )

    val RAW_CHUNK_RE =
        Regex(
            """['’]?[A-Za-z0-9\p{Mn}]++(?:['’\-][A-Za-z0-9\p{Mn}]++)*+['’]?|[.,!?;:()\[\]"“”«»—–…]+|\s+|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–…]+$""")
    val ASCII_LETTER_RE = Regex("""[A-Za-z]""")
    val DECADE_APOS_RE = Regex("""^['’]\d{2}s?$""")
    val DOUBLE_CONTR_RE =
        Regex(
            """^([A-Za-z]+)(n['’]t)(['’]ve)$|^([A-Za-z]+)(['’]d|['’]ll)(['’]ve)$""",
            RegexOption.IGNORE_CASE,
        )
    val NEG_NT_RE = Regex("""^([A-Za-z]+)(n['’]t)$""", RegexOption.IGNORE_CASE)
    val ENCLITIC_EN_RE =
        Regex("""^([A-Za-z0-9]+)(['’](?:m|re|ve|ll|d|s))$""", RegexOption.IGNORE_CASE)

    val SENT_END_PUNCTS = setOf(".", "!", "?", "\"", "“", "‘", "'")

    val KEEP_WHOLE_APOS =
        setOf(
            "y'all",
            "ain't",
            "o'clock",
            "ma'am",
            "c'mon",
            "ne'er",
            "rock'n'roll",
            "'cause",
            "'em",
            "'til",
            "'bout",
            "'ya",
        )

    val MODALS =
        setOf(
            "can",
            "ca",
            "could",
            "will",
            "wo",
            "would",
            "shall",
            "sha",
            "should",
            "may",
            "might",
            "must",
        )

    val MODAL_GLOSS: Map<String, Pair<String, String>> =
        mapOf(
            "can" to ("can" to "can / be able"),
            "ca" to ("can" to "can (in can’t)"),
            "could" to ("could" to "could (past / polite)"),
            "will" to ("will" to "will (future)"),
            "wo" to ("will" to "will (in won’t)"),
            "would" to ("would" to "would (conditional / habit)"),
            "shall" to ("shall" to "shall (offer / formal fut.)"),
            "sha" to ("shall" to "shall (in shan’t)"),
            "should" to ("should" to "should (advice / expectation)"),
            "may" to ("may" to "may (possibility / permission)"),
            "might" to ("might" to "might (possibility)"),
            "must" to ("must" to "must (necessity / deduction)"),
        )

    val BE_FORMS: Map<String, AuxVerbSpec> =
        mapOf(
            "be" to AuxVerbSpec("infinitive", mapOf("form" to "inf"), "be"),
            "am" to
                AuxVerbSpec(
                    "1sg pres",
                    mapOf("per" to "1", "num" to "sg", "tense" to "pres"),
                    "am",
                ),
            "is" to
                AuxVerbSpec(
                    "3sg pres",
                    mapOf("per" to "3", "num" to "sg", "tense" to "pres"),
                    "is",
                ),
            "are" to AuxVerbSpec("pres", mapOf("tense" to "pres"), "are"),
            "was" to AuxVerbSpec("1/3sg past", mapOf("num" to "sg", "tense" to "past"), "was"),
            "were" to AuxVerbSpec("past / irrealis", mapOf("tense" to "past"), "were"),
            "been" to AuxVerbSpec("past participle", mapOf("form" to "ptcp"), "been"),
            "being" to AuxVerbSpec("pres. participle", mapOf("form" to "ing"), "being"),
        )

    val HAVE_FORMS: Map<String, AuxVerbSpec> =
        mapOf(
            "have" to AuxVerbSpec("pres / inf", mapOf("tense" to "pres"), "have"),
            "has" to
                AuxVerbSpec(
                    "3sg pres",
                    mapOf("per" to "3", "num" to "sg", "tense" to "pres"),
                    "has",
                ),
            "had" to AuxVerbSpec("past / ptcp", mapOf("tense" to "past"), "had"),
            "having" to AuxVerbSpec("pres. participle", mapOf("form" to "ing"), "having"),
        )

    val DO_FORMS: Map<String, AuxVerbSpec> =
        mapOf(
            "do" to AuxVerbSpec("pres / inf", mapOf("tense" to "pres"), "do"),
            "does" to
                AuxVerbSpec(
                    "3sg pres",
                    mapOf("per" to "3", "num" to "sg", "tense" to "pres"),
                    "does",
                ),
            "did" to AuxVerbSpec("past", mapOf("tense" to "past"), "did"),
            "done" to AuxVerbSpec("past participle", mapOf("form" to "ptcp"), "done"),
            "doing" to AuxVerbSpec("pres. participle", mapOf("form" to "ing"), "doing"),
        )

    val SPOKEN_REDUCTIONS: Map<String, SpokenReductionSpec> =
        mapOf(
            "gonna" to
                SpokenReductionSpec(
                    "verb",
                    "go",
                    "going to (future plan)",
                    listOf(
                        MorphemePiece("gon", "going", "verb"),
                        MorphemePiece("na", "to", "part"),
                    ),
                ),
            "wanna" to
                SpokenReductionSpec(
                    "verb",
                    "want",
                    "want to",
                    listOf(MorphemePiece("wan", "want", "verb"), MorphemePiece("na", "to", "part")),
                ),
            "gotta" to
                SpokenReductionSpec(
                    "verb",
                    "get",
                    "(have) got to / must",
                    listOf(MorphemePiece("got", "got", "verb"), MorphemePiece("ta", "to", "part")),
                ),
            "kinda" to
                SpokenReductionSpec(
                    "adv",
                    "kind of",
                    "kind of / somewhat",
                    listOf(MorphemePiece("kind", "kind", "noun"), MorphemePiece("a", "of", "prep")),
                ),
            "sorta" to
                SpokenReductionSpec(
                    "adv",
                    "sort of",
                    "sort of / somewhat",
                    listOf(MorphemePiece("sort", "sort", "noun"), MorphemePiece("a", "of", "prep")),
                ),
            "lemme" to
                SpokenReductionSpec(
                    "verb",
                    "let",
                    "let me",
                    listOf(MorphemePiece("lem", "let", "verb"), MorphemePiece("me", "me", "pron")),
                ),
            "gimme" to
                SpokenReductionSpec(
                    "verb",
                    "give",
                    "give me",
                    listOf(MorphemePiece("gim", "give", "verb"), MorphemePiece("me", "me", "pron")),
                ),
            "dunno" to
                SpokenReductionSpec(
                    "verb",
                    "know",
                    "don’t know",
                    listOf(
                        MorphemePiece("dun", "do not", "aux"),
                        MorphemePiece("no", "know", "verb"),
                    ),
                ),
            "ain't" to
                SpokenReductionSpec(
                    "aux",
                    "be",
                    "am/is/are/have not",
                    listOf(
                        MorphemePiece("ai", "be / have", "aux"),
                        MorphemePiece("n't", "not", "part"),
                    ),
                ),
            "y'all" to
                SpokenReductionSpec(
                    "pron",
                    "y'all",
                    "you all (pl.)",
                    listOf(MorphemePiece("y'", "you", "pron"), MorphemePiece("all", "all", "det")),
                ),
            "c'mon" to
                SpokenReductionSpec(
                    "intj",
                    "come on",
                    "come on!",
                    listOf(MorphemePiece("c'm", "come", "verb"), MorphemePiece("on", "on", "part")),
                ),
        )

    val CLOSED_EXACT: Map<String, ClosedEnSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            the|det|the|the (specific)|def|en:det:a_an_the
            a|det|a|a / one|indef|en:det:a_an_the
            an|det|a|an (+ vowel sound)|indef|en:det:a_an_the
            every|det|every|every|quant|en:det:quant_dem
            each|det|each|each|quant|en:det:quant_dem
            another|det|another|another|quant|en:det:quant_dem
            some|det|some|some|quant|en:det:quant_dem
            any|det|any|any|quant|en:det:quant_dem
            either|det|either|either|quant|en:det:quant_dem
            neither|det|neither|neither|quant|en:det:quant_dem
            both|det|both|both|quant|en:det:quant_dem
            many|adj|many|many (+ plural)|quant|en:det:quant_dem
            few|adj|few|few (+ plural)|quant|en:det:quant_dem
            several|adj|several|several|quant|en:det:quant_dem
            other|adj|other|other||en:pos:adj
            first|adj|first|first (1st)|ordinal|en:pos:adj
            second|adj|second|second (2nd)|ordinal|en:pos:adj
            third|adj|third|third (3rd)|ordinal|en:pos:adj
            able|adj|able|able (be able to)||en:pos:adj
            former|adj|former|former||en:pos:adj
            large|adj|large|large||en:pos:adj
            i|pron|I|I (1sg subj.)|1sg subj|en:pron:core
            me|pron|I|me (1sg obj.)|1sg obj|en:pron:core
            my|det|my|my|1sg poss|en:pron:core
            mine|pron|mine|mine|1sg poss pron|en:pron:core
            myself|pron|myself|myself|1sg refl|en:pron:core
            you|pron|you|you (sg. & pl.)|2nd|en:pron:core
            your|det|your|your|2nd poss|en:pron:core
            yours|pron|yours|yours|2nd poss pron|en:pron:core
            yourself|pron|yourself|yourself|2sg refl|en:pron:core
            yourselves|pron|yourselves|yourselves|2pl refl|en:pron:core
            he|pron|he|he (3sg m. subj.)|3sg m subj|en:pron:core
            him|pron|he|him (3sg m. obj.)|3sg m obj|en:pron:core
            his|det|his|his|3sg m poss|en:pron:core
            himself|pron|himself|himself|3sg m refl|en:pron:core
            she|pron|she|she (3sg f. subj.)|3sg f subj|en:pron:core
            hers|pron|hers|hers|3sg f poss pron|en:pron:core
            herself|pron|herself|herself|3sg f refl|en:pron:core
            it|pron|it|it|3sg n|en:pron:core
            its|det|its|its (no apostrophe!)|3sg n poss|en:pron:core
            itself|pron|itself|itself|3sg n refl|en:pron:core
            we|pron|we|we (1pl subj.)|1pl subj|en:pron:core
            us|pron|we|us (1pl obj.)|1pl obj|en:pron:core
            our|det|our|our|1pl poss|en:pron:core
            ours|pron|ours|ours|1pl poss pron|en:pron:core
            ourselves|pron|ourselves|ourselves|1pl refl|en:pron:core
            they|pron|they|they (3pl / sg. neutral)|3pl subj|en:pron:core
            them|pron|they|them (3pl obj.)|3pl obj|en:pron:core
            their|det|their|their|3pl poss|en:pron:core
            theirs|pron|theirs|theirs|3pl poss pron|en:pron:core
            themselves|pron|themselves|themselves|3pl refl|en:pron:core
            who|pron|who|who|rel/interrog|en:pron:core
            whom|pron|whom|whom (obj.)|rel/interrog|en:pron:core
            whose|pron|whose|whose|poss rel|en:pron:core
            someone|pron|someone|someone|indef|en:pron:core
            somebody|pron|somebody|somebody|indef|en:pron:core
            something|pron|something|something|indef|en:pron:core
            anyone|pron|anyone|anyone|indef|en:pron:core
            anybody|pron|anybody|anybody|indef|en:pron:core
            anything|pron|anything|anything|indef|en:pron:core
            everyone|pron|everyone|everyone|indef|en:pron:core
            everybody|pron|everybody|everybody|indef|en:pron:core
            everything|pron|everything|everything|indef|en:pron:core
            nobody|pron|nobody|nobody|neg indef|en:pron:core
            nothing|pron|nothing|nothing|neg indef|en:pron:core
            not|part|not|not|neg|en:contr:neg_nt
            never|adv|never|never|neg freq|en:pos:adv
            always|adv|always|always|freq|en:pos:adv
            often|adv|often|often|freq|en:pos:adv
            usually|adv|usually|usually|freq|en:pos:adv
            already|adv|already|already|aspect|en:pos:adv
            also|adv|also|also||en:pos:adv
            very|adv|very|very|degree|en:pos:adv
            really|adv|really|really|degree|en:pos:adv
            too|adv|too|too / also|degree|en:pos:adv
            quite|adv|quite|quite|degree|en:pos:adv
            almost|adv|almost|almost|degree|en:pos:adv
            perhaps|adv|perhaps|perhaps||en:pos:adv
            maybe|adv|maybe|maybe||en:pos:adv
            ago|adv|ago|ago (in the past)|time|en:tense:PST
            later|adv|late|later|cmp|en:pos:adv
            here|adv|here|here|place|en:pos:adv
            where|adv|where|where|wh-adv|en:pos:adv
            when|adv|when|when|wh-adv|en:conj:core
            why|adv|why|why|wh-adv|en:pos:adv
            how|adv|how|how|wh-adv|en:pos:adv
            and|conj|and|and|coord|en:conj:core
            but|conj|but|but|coord|en:conj:core
            or|conj|or|or|coord|en:conj:core
            nor|conj|nor|nor|coord|en:conj:core
            yet|adv|yet|yet||en:pos:adv
            because|conj_sub|because|because|sub|en:conj:core
            although|conj_sub|although|although|sub|en:conj:core
            though|conj_sub|though|though|sub|en:conj:core
            if|conj_sub|if|if|cond|en:conj:core
            unless|conj_sub|unless|unless (if not)|cond|en:conj:core
            whether|conj_sub|whether|whether|sub|en:conj:core
            while|conj_sub|while|while|sub|en:conj:core
            whereas|conj_sub|whereas|whereas|sub|en:conj:core
            than|prep|than|than (comparison)||en:pos:adj
            of|prep|of|of||en:prep:in_on_at
            in|prep|in|in (enclosed / month / year)||en:prep:in_on_at
            on|prep|on|on (surface / day / date)||en:prep:in_on_at
            at|prep|at|at (exact point / clock time)||en:prep:in_on_at
            from|prep|from|from||en:prep:in_on_at
            with|prep|with|with||en:prep:in_on_at
            without|prep|without|without||en:prep:in_on_at
            by|prep|by|by (agent / means / deadline)||en:prep:in_on_at
            into|prep|into|into||en:prep:in_on_at
            onto|prep|onto|onto||en:prep:in_on_at
            through|prep|through|through||en:prep:in_on_at
            during|prep|during|during||en:prep:in_on_at
            between|prep|between|between||en:prep:in_on_at
            among|prep|among|among||en:prep:in_on_at
            against|prep|against|against||en:prep:in_on_at
            under|prep|under|under||en:prep:in_on_at
            within|prep|within|within||en:prep:in_on_at
            across|prep|across|across||en:prep:in_on_at
            toward|prep|toward|toward||en:prep:in_on_at
            towards|prep|towards|towards||en:prep:in_on_at
            despite|prep|despite|despite (no 'of'!)||en:prep:in_on_at
            for|prep|for|for (duration / recipient)||en:contrast:since_for
            since|prep|since|since (start time / because)||en:contrast:since_for
            """
            )
            .associate { c -> c[0] to ClosedEnSpec(c[1], c[2], c[3], c[4], c[5]) }

    val DET_LIKE =
        "' 's a all an another any both each every few her his its many much my no our several some such that the their these this those your ’s"
            .split(" ")
            .toSet()
    val SUBJ_PRON = "i you he she it we they who y'all".split(" ").toSet()
    val SUBJ_3SG_PRON =
        "anyone everybody everyone everything he it nobody nothing she somebody someone something who"
            .split(" ")
            .toSet()
    val OBJ_PRON =
        "her herself him himself it itself me myself ourselves them themselves us whom you yourself"
            .split(" ")
            .toSet()
    val ACTIVE_PERF_PARTICIPLES =
        "appeared arrived become been begun changed come died disappeared drunk eaten fallen finished gone got gotten grown had happened left lived lost occurred returned risen run slept spoken started stayed talked walked won worked"
            .split(" ")
            .toSet()
    val SCONJ_PREV_VERBS =
        "add added afraid agree agreed announce announced argue argued argues assume aware believe believed believes certain claim claimed claims clear confident confirm confirmed convinced decide decided discover discovered doubt ensure estimate estimated evidence explain explained fact fear feel felt find found glad happy hope hoped hopes idea imagine in indicate indicated insist insisted knew know knows learn learned likely mean means meant news note noted now obvious possible proof prove realize realized reason report reported reports reveal revealed said saw say says see show showed shown shows sign so state stated such suggest suggested suggests sure tell tells think thinks thought told true warn warned wish worry"
            .split(" ")
            .toSet()
    val CARDINAL_NUMS =
        "billion eight eighteen eighty eleven fifteen fifty five forty four fourteen hundred million nine nineteen ninety one seven seventeen seventy six sixteen sixty ten thirteen thirty thousand three trillion twelve twenty two zero"
            .split(" ")
            .toSet()
    val PHRASAL_PARTICLES =
        "after along around away back down forward in into off on out over through up"
            .split(" ")
            .toSet()
    val UNCOUNTABLE_TRAPS =
        "advice baggage equipment feedback furniture hardware homework housework information knowledge luggage news progress research scenery software traffic weather"
            .split(" ")
            .toSet()
    val COMMON_BASE_VERBS =
        "be have do go get make take see come say tell know think find give work use try leave put keep let"
            .split(" ")
            .toSet()
    val NEVER_BASE_VERBS =
        "me him us them war world city country year years day days people men women children school home life death sea earth north south east west"
            .split(" ")
            .toSet()
    val IRREG_PAST_PARTICIPLES =
        "been done had gone seen made taken known given found told said written built sent left kept put set cut hit brought bought thought caught taught"
            .split(" ")
            .toSet()
    val NON_NOMINAL_HEADS =
        "to of in on at for with by from and or but that which who is are was were has have had as than if when while because"
            .split(" ")
            .toSet()
    val PRON_HOSTS_FOR_S =
        "it he she that there here what who where when why how everything nothing something"
            .split(" ")
            .toSet()
    val HOMOGRAPH_BASE_GUARDS = "people media data news number former later".split(" ").toSet()
    val PERF_MID_ADVS =
        "already never ever just also always often still only recently".split(" ").toSet()
    val DO_NON_VERB_OBJS =
        "homework business nothing something anything everything well good".split(" ").toSet()
    val TO_PREV_PREPS =
        "forward according prior close next due thanks compared similar related married dedicated committed opposed addicted accustomed up down back out"
            .split(" ")
            .toSet()
    val HER_NON_HEADS = "in on at to for with from by that who and or".split(" ").toSet()
    val COPULA_OR_MODALS =
        "is are was were has have had will can would could should may might".split(" ").toSet()
    val THERE_EXPL_NEXT =
        "is are was were 's 're 'll has have had will would can could should may might must seems seemed"
            .split(" ")
            .toSet()
    val LIKE_VERB_PREV =
        "would 'd do don't n't to will can could might should also really".split(" ").toSet()
    val FINITE_VERBS_AFTER =
        "is are was were has have had did does can will would".split(" ").toSet()

    val SUFFIX_FALLBACKS =
        listOf(
            SuffixFallbackRule(
                "ing",
                listOf("", "e"),
                setOf("verb"),
                "en:form:ING",
                "-ing",
                mapOf("form" to "ing"),
            ),
            SuffixFallbackRule(
                "ed",
                listOf("", "e", "y"),
                setOf("verb"),
                "en:tense:PST",
                "past / ptcp",
                mapOf("tense" to "past"),
            ),
            SuffixFallbackRule(
                "ies",
                listOf("y"),
                setOf("noun", "verb"),
                "en:pos:noun",
                "plural / 3sg",
                mapOf("num" to "pl"),
            ),
            SuffixFallbackRule(
                "es",
                listOf("", "e"),
                setOf("noun", "verb"),
                "en:pos:noun",
                "plural / 3sg",
                mapOf("num" to "pl"),
            ),
            SuffixFallbackRule(
                "s",
                listOf(""),
                setOf("noun", "verb"),
                "en:pos:noun",
                "plural / 3sg",
                mapOf("num" to "pl"),
            ),
        )

    fun foldEn(s: String): String {
        val t = s.lowercase(Locale.ROOT).trim().replace('’', '\'')
        return V2GrammarPackEngine.stripNonSpacingMarks(t)
    }

    fun humanEnFeats(feats: String): Triple<Map<String, String>, List<String>, String> {
        val parts = feats.split(';').toSet()
        if ("N" in parts && "PL" in parts) {
            return Triple(mapOf("num" to "pl"), listOf("en:pos:noun"), "plural")
        }
        if ("ADJ" in parts) {
            return when {
                "CMPR" in parts ->
                    Triple(mapOf("deg" to "cmp"), listOf("en:pos:adj"), "comparative (-er)")
                "SPRL" in parts ->
                    Triple(mapOf("deg" to "sup"), listOf("en:pos:adj"), "superlative (-est)")
                else -> Triple(emptyMap(), listOf("en:pos:adj"), "")
            }
        }
        if ("V.PTCP" in parts && "PRS" in parts) {
            return Triple(mapOf("form" to "ing"), listOf("en:form:ING"), "-ing participle / gerund")
        }
        if ("V.PTCP" in parts && "PST" in parts) {
            return Triple(mapOf("form" to "ptcp"), listOf("en:form:PTCP"), "past participle")
        }
        if ("PST" in parts) {
            return Triple(mapOf("tense" to "past"), listOf("en:tense:PST"), "simple past")
        }
        if ("PRS" in parts && "3" in parts && "SG" in parts) {
            return Triple(
                mapOf("tense" to "pres", "per" to "3", "num" to "sg"),
                listOf("en:tense:PRS"),
                "3sg present (-s)",
            )
        }
        if ("NFIN" in parts) {
            return Triple(mapOf("form" to "inf"), listOf("en:tense:PRS"), "base verb")
        }
        return Triple(emptyMap(), emptyList(), "")
    }
}
