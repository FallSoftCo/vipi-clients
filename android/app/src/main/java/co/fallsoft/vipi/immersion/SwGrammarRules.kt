package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class SwSubjRule(
    val prefix: String,
    val gloss: String,
    val code: String,
)

internal data class SwTenseRule(
    val prefix: String,
    val gloss: String,
    val code: String,
    val cardId: String,
)

internal data class SwAdjPrefixRule(
    val prefix: String,
    val gloss: String,
    val cardId: String,
)

internal data class SwHaveSpec(
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class SwClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val cardId: String,
)

internal data class SwExtRule(
    val suffix: String,
    val gloss: String,
    val restoreA: String,
)

internal data class SwPluralNounRule(
    val plPrefix: String,
    val sgPrefixes: List<String>,
    val classLabel: String,
    val cardId: String,
)

internal data class SwStaticHit(
    val lemma: String,
    val pos: String,
    val shortGloss: String,
    val senses: List<String>,
    val cardIds: List<String>,
    val subpos: String = "",
    val morphemes: List<MorphemePiece>? = null,
    val features: Map<String, String> = emptyMap(),
    val extraConcepts: List<String> = emptyList(),
    val usageLookupKeys: List<String> = emptyList(),
)

internal data class SwStemMatch(
    val row: GrammarLexRow,
    val morphemes: List<MorphemePiece>,
    val extraCardIds: List<String>,
)

internal data class SwObjStemMatch(
    val row: GrammarLexRow,
    val objMorphs: List<MorphemePiece>,
    val rootMorphs: List<MorphemePiece>,
    val extraCardIds: List<String>,
)

/**
 * Declarative Swahili (`sw`) Bantu noun-class (ngeli 1–18) concord tables, agglutinative verb
 * prefix slots, verbal extensions, locative `-ni` & copula rules, and East African chat data.
 */
internal object SwGrammarRules {
    val TOKEN_RE_SW =
        Regex(
            """[A-Za-z'’]++(?:-[A-Za-z'’]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”‘’«»—–…]+$""")

    val SW_SUBJ_AFF: List<SwSubjRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ni|1sg (I)|1sg
                tu|1pl (we)|1pl
                wa|3pl/cl.2 (they)|3pl/c2
                vi|cl.8 (things pl.)|c8
                ki|cl.7 (thing sg.)|c7
                ch|cl.7 (before V)|c7
                vy|cl.8 (before V)|c8
                li|cl.5 (sg.)|c5
                ya|cl.6 (pl.)|c6
                zi|cl.10 (pl.)|c10
                pa|cl.16 (spot loc.)|c16
                ku|cl.15/17 (inf./loc.)|c17
                kw|cl.15/17 (before V)|c17
                mu|cl.18 (inside loc.)|c18
                u|2sg (you) / cl.3,11|2sg/c3
                a|3sg/cl.1 (he/she)|3sg/c1
                m|2pl (you all)|2pl
                i|cl.4/9|c9/c4
                """
            )
            .map { SwSubjRule(it[0], it[1], it[2]) }

    val SW_SUBJ_NEG: List<SwSubjRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                hatu|neg 1pl (we not)|1pl
                hawa|neg 3pl/cl.2 (they not)|3pl/c2
                ham|neg 2pl (you-pl not)|2pl
                havi|neg cl.8|c8
                haki|neg cl.7|c7
                hali|neg cl.5|c5
                haya|neg cl.6|c6
                hazi|neg cl.10|c10
                hapa|neg cl.16|c16
                haku|neg cl.17|c17
                hai|neg cl.4/9|c9/c4
                hau|neg cl.3/11|c3
                si|neg 1sg (I not)|1sg
                hu|neg 2sg (you not)|2sg
                ha|neg 3sg/cl.1 (he/she not)|3sg/c1
                """
            )
            .map { SwSubjRule(it[0], it[1], it[2]) }

    val SW_TENSE_AFF: List<SwTenseRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                mesha|already (-mesha-)|perf_already|sw:v:tense_aff
                ngali|past cond. (would have)|cond_past|sw:v:ki_ka_cond
                nge|pres. cond. (would)|cond|sw:v:ki_ka_cond
                na|pres./prog. (-na-)|pres|sw:v:tense_aff
                li|past (-li-)|past|sw:v:tense_aff
                ta|future (-ta-)|fut|sw:v:tense_aff
                me|perfect (-me-)|perf|sw:v:tense_aff
                ki|if/while (-ki-)|sit|sw:v:ki_ka_cond
                ka|narrative (-ka-)|narr|sw:v:ki_ka_cond
                """
            )
            .map { SwTenseRule(it[0], it[1], it[2], it[3]) }

    val SW_TENSE_NEG: List<SwTenseRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ngali|would not have|cond_past|sw:v:ki_ka_cond
                nge|would not|cond|sw:v:ki_ka_cond
                ku|past neg (-ku-)|past_neg|sw:v:neg
                ja|not yet (-ja-)|not_yet|sw:v:neg
                ta|future neg (-ta-)|fut_neg|sw:v:neg
                ki|if not (-sipo-/-ki-)|sit_neg|sw:v:ki_ka_cond
                """
            )
            .map { SwTenseRule(it[0], it[1], it[2], it[3]) }

    val SW_REL_INFIX: List<Pair<String, String>> =
        listOf(
            "cho" to "rel cl.7 (which)",
            "vyo" to "rel cl.8 (which/how)",
            "ye" to "rel cl.1 (who)",
            "lo" to "rel cl.5 (which)",
            "yo" to "rel cl.4/6/9 (which)",
            "zo" to "rel cl.10 (which)",
            "po" to "rel cl.16 (when/where)",
            "ko" to "rel cl.17 (where)",
            "mo" to "rel cl.18 (wherein)",
            "wo" to "rel cl.2/3/11",
            "o" to "rel cl.2/3/11 (who/which)",
        )

    val SW_OBJ_PREFIX: List<Pair<String, String>> =
        listOf(
            "ji" to "oneself (refl.)",
            "ni" to "me (1sg obj.)",
            "ku" to "you (2sg obj.)",
            "tu" to "us (1pl obj.)",
            "wa" to "them (3pl/c2 obj.)",
            "mw" to "him/her (before V)",
            "vi" to "them (cl.8 obj.)",
            "ki" to "it (cl.7 obj.)",
            "li" to "it (cl.5 obj.)",
            "ya" to "them (cl.6 obj.)",
            "zi" to "them (cl.10 obj.)",
            "m" to "him/her (cl.1 obj.)",
            "u" to "it (cl.3/11 obj.)",
            "i" to "it/them (cl.4/9 obj.)",
        )

    val SW_MONOSYLLABIC_ROOTS: Map<String, String> =
        mapOf(
            "ja" to "come",
            "la" to "eat",
            "nywa" to "drink",
            "fa" to "die",
            "wa" to "be / become",
            "pa" to "give",
            "cha" to "dawn / fear",
            "nya" to "rain",
        )

    val SW_ADJ_PREFIXES: List<SwAdjPrefixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                mw|cl.1/3 (before V)|sw:nc:1_2
                wa|cl.2 pl.|sw:nc:1_2
                mi|cl.4 pl.|sw:nc:3_4_11
                ma|cl.6 pl.|sw:nc:5_6
                ji|cl.5 sg.|sw:nc:5_6
                ki|cl.7 sg.|sw:nc:7_8
                ch|cl.7 (before V)|sw:nc:7_8
                vi|cl.8 pl.|sw:nc:7_8
                vy|cl.8 (before V)|sw:nc:7_8
                ny|cl.9/10 (before V)|sw:nc:9_10
                pa|cl.16 loc.|sw:nc:15_18_loc
                ku|cl.15/17|sw:nc:15_18_loc
                m|cl.1/3 sg.|sw:nc:1_2
                n|cl.9/10|sw:nc:9_10
                """
            )
            .map { SwAdjPrefixRule(it[0], it[1], it[2]) }

    val SW_POSS_STEMS: Map<String, Pair<String, String>> =
        mapOf(
            "angu" to ("-angu" to "my"),
            "ako" to ("-ako" to "your"),
            "ake" to ("-ake" to "his/her/its"),
            "etu" to ("-etu" to "our"),
            "enu" to ("-enu" to "your (pl.)"),
            "ao" to ("-ao" to "their"),
        )

    val SW_POSS_CONCORDS: List<Pair<String, String>> =
        listOf(
            "vy" to "cl.8",
            "ch" to "cl.7",
            "kw" to "cl.15/17",
            "mw" to "cl.18",
            "w" to "cl.1/2/3/11",
            "y" to "cl.4/6/9",
            "l" to "cl.5",
            "z" to "cl.10",
            "p" to "cl.16",
        )

    val SW_LOC_COPULA_SUBJ: Map<String, String> =
        mapOf(
            "ni" to "1sg (I am)",
            "u" to "2sg (you are)",
            "yu" to "3sg/cl.1 (he/she is)",
            "tu" to "1pl (we are)",
            "m" to "2pl (you all are)",
            "wa" to "3pl/cl.2 (they are)",
            "i" to "cl.4/9 (it is)",
            "zi" to "cl.10 (they are)",
            "ki" to "cl.7 (it is)",
            "vi" to "cl.8 (they are)",
            "li" to "cl.5 (it is)",
            "ya" to "cl.6 (they are)",
            "pa" to "cl.16 (there is)",
            "ku" to "cl.17 (there is)",
        )

    val SW_HAVE_FORMS: Map<String, SwHaveSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                nina|na|I have|per=1,num=sg,tense=pres
                una|na|you have|per=2,num=sg,tense=pres
                ana|na|he/she has|per=3,num=sg,tense=pres
                tuna|na|we have|per=1,num=pl,tense=pres
                mna|na|you (pl.) have|per=2,num=pl,tense=pres
                wana|na|they have|per=3,num=pl,tense=pres
                kuna|kuna|there is / are|cl=17,tense=pres
                pana|pana|there is (right here)|cl=16,tense=pres
                sina|sina|I don’t have|per=1,num=sg,neg=yes
                huna|huna|you don’t have|per=2,num=sg,neg=yes
                hana|hana|he/she doesn’t have|per=3,num=sg,neg=yes
                hatuna|hatuna|we don’t have|per=1,num=pl,neg=yes
                hamna|hamna|you-pl don’t have / there isn’t|neg=yes
                hawana|hawana|they don’t have|per=3,num=pl,neg=yes
                hakuna|hakuna|there is no|cl=17,neg=yes
                hapana|hapana|no / there isn’t here|cl=16,neg=yes
                """
            )
            .associate {
                it[0] to SwHaveSpec(it[1], it[2], V2GrammarPackEngine.parseFeatMap(it[3]))
            }

    val SW_EXT_RULES: List<SwExtRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ishwa|caus. + passive|a
                eshwa|caus. + passive|a
                liwa|appl. + passive|a
                lewa|appl. + passive|a
                iwa|passive (-iw-)|a
                ewa|passive (-ew-)|a
                ika|stative (-ik-)|a
                eka|stative (-ek-)|a
                isha|causative (-ish-)|a
                esha|causative (-esh-)|a
                ana|reciprocal (-an-)|a
                lia|applicative (-li-)|a
                lea|applicative (-le-)|a
                wa|passive (-w-)|a
                ia|applicative (-i-)|a
                ea|applicative (-e-)|a
                """
            )
            .map { SwExtRule(it[0], it[1], it[2]) }

    val SW_PLURAL_NOUN_RULES: List<SwPluralNounRule> =
        listOf(
            SwPluralNounRule("wa", listOf("m", "mw"), "cl.2 pl.", "sw:nc:1_2"),
            SwPluralNounRule("vi", listOf("ki", "ch"), "cl.8 pl.", "sw:nc:7_8"),
            SwPluralNounRule("vy", listOf("ch", "ki"), "cl.8 pl.", "sw:nc:7_8"),
            SwPluralNounRule("mi", listOf("m", "mw"), "cl.4 pl.", "sw:nc:3_4_11"),
            SwPluralNounRule("ma", listOf("", "ji", "j"), "cl.6 pl.", "sw:nc:5_6"),
        )

    val CLOSED_SW: Map<String, SwClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ni|aux|ni|am / is / are|sw:v:cop_have
                si|aux|si|am/is/are not|sw:v:cop_have
                na|prep|na|and / with / by|sw:pos:assoc_prep_conj
                kwa|prep|kwa|by / for / to / at|sw:pos:assoc_prep_conj
                katika|prep|katika|in / inside / at|sw:pos:assoc_prep_conj
                kwenye|prep|kwenye|in / on / having|sw:pos:assoc_prep_conj
                bila|prep|bila|without|sw:pos:assoc_prep_conj
                mpaka|prep|mpaka|until / up to|sw:pos:assoc_prep_conj
                hadi|prep|hadi|until / up to|sw:pos:assoc_prep_conj
                toka|prep|toka|from / since|sw:pos:assoc_prep_conj
                kutoka|prep|toka|from|sw:pos:assoc_prep_conj
                kuhusu|prep|husu|about / concerning|sw:pos:assoc_prep_conj
                wa|prep|wa|of (cl. 1/2/3/11)|sw:pos:assoc_prep_conj
                ya|prep|ya|of (cl. 4/6/9)|sw:pos:assoc_prep_conj
                cha|prep|cha|of (cl. 7)|sw:pos:assoc_prep_conj
                vya|prep|vya|of (cl. 8)|sw:pos:assoc_prep_conj
                la|prep|la|of (cl. 5)|sw:pos:assoc_prep_conj
                za|prep|za|of (cl. 10)|sw:pos:assoc_prep_conj
                pa|prep|pa|of (cl. 16 spot)|sw:pos:assoc_prep_conj
                mwa|prep|mwa|of (cl. 18 inside)|sw:pos:assoc_prep_conj
                lakini|conj|lakini|but / however|sw:pos:assoc_prep_conj
                bali|conj|bali|rather / on the contrary|sw:pos:assoc_prep_conj
                au|conj|au|or|sw:pos:assoc_prep_conj
                ama|conj|ama|or / either|sw:pos:assoc_prep_conj
                tena|adv|tena|again / furthermore|sw:pos:pron_adv
                kwamba|conj_sub|kwamba|that (clause)|sw:pos:assoc_prep_conj
                ili|conj_sub|ili|in order that (+ -e)|sw:pos:assoc_prep_conj
                kama|conj_sub|kama|if / like / around|sw:pos:assoc_prep_conj
                ingawa|conj_sub|ingawa|although|sw:pos:assoc_prep_conj
                tangu|conj_sub|tangu|since|sw:pos:assoc_prep_conj
                mimi|pron|mimi|I / me|sw:pos:pron_adv
                wewe|pron|wewe|you (sg.)|sw:pos:pron_adv
                yeye|pron|yeye|he / she|sw:pos:pron_adv
                sisi|pron|sisi|we / us|sw:pos:pron_adv
                nyinyi|pron|nyinyi|you (pl.)|sw:pos:pron_adv
                ninyi|pron|ninyi|you (pl.)|sw:pos:pron_adv
                wao|pron|wao|they / them|sw:pos:pron_adv
                hii|det|hii|this (cl. 9) / these (cl. 4)|sw:pos:adj_num_dem
                hiyo|det|hiyo|that (mentioned, cl. 9)|sw:pos:adj_num_dem
                ile|det|ile|that (cl. 9/4)|sw:pos:adj_num_dem
                huu|det|huu|this (cl. 3/11)|sw:pos:adj_num_dem
                huyu|det|huyu|this person (cl. 1)|sw:pos:adj_num_dem
                hawa|det|hawa|these people (cl. 2)|sw:pos:adj_num_dem
                hiki|det|hiki|this (cl. 7)|sw:pos:adj_num_dem
                hivi|det|hivi|these (cl. 8) / like this|sw:pos:adj_num_dem
                kile|det|kile|that (cl. 7)|sw:pos:adj_num_dem
                vile|det|vile|those (cl. 8)|sw:pos:adj_num_dem
                hili|det|hili|this (cl. 5)|sw:pos:adj_num_dem
                hilo|det|hilo|that (mentioned, cl. 5)|sw:pos:adj_num_dem
                haya|det|haya|these (cl. 6) / alright!|sw:pos:adj_num_dem
                hizi|det|hizi|these (cl. 10)|sw:pos:adj_num_dem
                zile|det|zile|those (cl. 10)|sw:pos:adj_num_dem
                kila|det|kila|every / each|sw:pos:adj_num_dem
                je|part|je|Q? / how?|sw:pos:assoc_prep_conj
                sana|adv|sana|very / very much|sw:pos:pron_adv
                sasa|adv|sasa|now|sw:pos:pron_adv
                bado|adv|bado|still / not yet|sw:pos:pron_adv
                tayari|adj|tayari|ready / already|sw:pos:adj_num_dem
                leo|adv|leo|today|sw:pos:pron_adv
                kesho|adv|kesho|tomorrow|sw:pos:pron_adv
                jana|adv|jana|yesterday|sw:pos:pron_adv
                hapa|adv|hapa|right here (cl. 16)|sw:nc:15_18_loc
                pale|adv|pale|over there (cl. 16)|sw:nc:15_18_loc
                huku|adv|huku|around here / while (cl. 17)|sw:nc:15_18_loc
                kule|adv|kule|over there (cl. 17)|sw:nc:15_18_loc
                wapi|adv|wapi|where?|sw:pos:pron_adv
                lini|adv|lini|when?|sw:pos:pron_adv
                nani|pron|nani|who?|sw:pos:pron_adv
                nini|pron|nini|what?|sw:pos:pron_adv
                gani|det|gani|what kind of / which?|sw:pos:adj_num_dem
                vipi|pron|vipi|how? / what’s up?|sw:pos:pron_adv
                mambo|noun|jambo|what’s up! / matters (cl. 6)|sw:nc:5_6
                habari|noun|habari|news / how is…? (cl. 9/10)|sw:nc:9_10
                poa|adj|poa|cool! / great! (chat)|sw:pos:adj_num_dem
                sawa|adj|sawa|okay! / equal|sw:pos:adj_num_dem
                safi|adj|safi|clean / awesome! (invar.)|sw:pos:adj_num_dem
                freshi|adj|freshi|fresh! / great! (slang)|sw:pos:adj_num_dem
                asante|intj|asante|thank you!|sw:pos:pron_adv
                asanteni|intj|asante|thank you all! (2pl)|sw:pos:pron_adv
                karibu|intj|karibu|welcome! / near|sw:pos:pron_adv
                karibuni|intj|karibu|welcome (all)!|sw:pos:pron_adv
                pole|intj|pole|empathy / take heart!|sw:pos:pron_adv
                poleni|intj|pole|empathy to you all!|sw:pos:pron_adv
                samahani|intj|samahani|excuse me / sorry!|sw:pos:pron_adv
                tafadhali|intj|tafadhali|please|sw:pos:pron_adv
                basi|part|basi|well then / enough!|sw:pos:pron_adv
                kweli|adv|kweli|truly / really!|sw:pos:pron_adv
                ndiyo|intj|ndiyo|yes / indeed|sw:pos:pron_adv
                shikamoo|intj|shikamoo|respectful greeting to elder|sw:pos:pron_adv
                marahaba|intj|marahaba|elder’s reply to Shikamoo|sw:pos:pron_adv
                twende|verb|enda|let’s go! (tu+end+e)|sw:v:subj_imp
                njoo|verb|ja|come! (2sg imp.)|sw:v:subj_imp
                njooni|verb|ja|come (all)! (2pl imp.)|sw:v:subj_imp
                """
            )
            .associate { it[0] to SwClosedSpec(it[1], it[2], it[3], it[4]) }

    private val CL1_NOUNS: Set<String> =
        setOf(
            "mtu",
            "mtoto",
            "mwalimu",
            "mwanafunzi",
            "mgeni",
            "mzee",
            "mke",
            "mume",
            "mungu",
            "rafiki",
            "daktari",
            "baba",
            "mama",
            "kaka",
            "dada",
        )

    private val CL2_NOUNS: Set<String> =
        setOf("watu", "watoto", "walimu", "wanafunzi", "wageni", "wazee", "wanawake", "wanaume")

    val POS_FALLBACK_CARDS: Map<String, String> =
        mapOf(
            "noun" to "sw:nc:9_10",
            "propn" to "sw:nc:1_2",
            "adj" to "sw:pos:adj_num_dem",
            "num" to "sw:pos:adj_num_dem",
            "det" to "sw:pos:adj_num_dem",
            "verb" to "sw:v:tense_aff",
            "aux" to "sw:v:cop_have",
            "pron" to "sw:pos:pron_adv",
            "adv" to "sw:pos:pron_adv",
            "intj" to "sw:pos:pron_adv",
            "prep" to "sw:pos:assoc_prep_conj",
            "conj" to "sw:pos:assoc_prep_conj",
            "conj_sub" to "sw:pos:assoc_prep_conj",
            "part" to "sw:pos:assoc_prep_conj",
        )
    val MONO_KU_TENSES: Set<String> =
        setOf("pres", "past", "fut", "perf", "perf_already", "cond", "cond_past")
    val CORE_SUBJ_PREFIXES: Set<String> = setOf("ni", "u", "a", "tu", "m", "wa")
    val LEX_PREFERRED_POS: Set<String> =
        setOf("noun", "adj", "adv", "prep", "conj", "pron", "intj", "propn")
    val NA_PREP_PREVS: Set<String> =
        setOf("pamoja", "karibu", "sawa", "tofauti", "mbali", "kulingana", "kutokana", "kuhusiana")
    val LOC_COPULA_CLITICS: List<Pair<String, String>> =
        listOf(
            "po" to "specific spot cl.16",
            "ko" to "area/location cl.17",
            "mo" to "inside cl.18",
        )

    fun foldSw(s: String): String = s.lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun matchStaticWord(norm: String, prevNorm: String, prevIsPassive: Boolean): SwStaticHit? {
        if (norm == "na") {
            val isPrep = prevIsPassive || prevNorm in NA_PREP_PREVS
            val sense =
                if (isPrep) "preposition 'with / by'" else "conjunction / linker 'and / with'"
            return SwStaticHit(
                lemma = "na",
                pos = if (isPrep) "prep" else "conj",
                shortGloss = if (isPrep) "with / by" else "and / with",
                senses = listOf(sense),
                cardIds = listOf("sw:pos:assoc_prep_conj"),
                usageLookupKeys = listOf("na"),
            )
        }
        SW_HAVE_FORMS[norm]?.let { h ->
            return SwStaticHit(
                lemma = h.lemma,
                pos = "verb",
                shortGloss = h.gloss,
                senses = listOf("Swahili present possession/existence (${h.gloss})"),
                cardIds = listOf("sw:v:cop_have"),
                subpos = "have / exist",
                features = h.features,
                extraConcepts =
                    if (h.features["neg"] != null) listOf("sw:negation_tenses") else emptyList(),
                usageLookupKeys = listOf("na"),
            )
        }
        matchLocCopulaRelAndPoss(norm)?.let {
            return it
        }
        CLOSED_SW[norm]?.let { cl ->
            return SwStaticHit(
                lemma = cl.lemma,
                pos = cl.pos,
                shortGloss = cl.gloss,
                senses = listOf(cl.gloss),
                cardIds = listOf(cl.cardId),
                usageLookupKeys = listOf(cl.lemma, norm),
            )
        }
        return null
    }

    private fun matchLocCopulaRelAndPoss(norm: String): SwStaticHit? {
        for ((lloc, ldesc) in LOC_COPULA_CLITICS) {
            if (norm.endsWith(lloc) && norm.length > 2) {
                val sp = norm.dropLast(2)
                SW_LOC_COPULA_SUBJ[sp]?.let { sgl ->
                    return SwStaticHit(
                        lemma = "kuwa",
                        pos = "aux",
                        shortGloss = "$sgl at/here",
                        senses = listOf("locative present copula ($sgl, $ldesc)"),
                        cardIds = listOf("sw:v:cop_have", "sw:nc:15_18_loc"),
                        subpos = "loc. copula (-$lloc)",
                        morphemes =
                            listOf(
                                MorphemePiece(sp, sgl, "subj"),
                                MorphemePiece(lloc, ldesc, "loc"),
                            ),
                        features = mapOf("loc" to lloc),
                        extraConcepts = listOf("sw:locative_ni_associative"),
                    )
                }
            }
            if (
                norm.startsWith("ha") &&
                    norm.endsWith(lloc) &&
                    norm.length >= 4 &&
                    norm.substring(2, norm.length - 2) in SW_LOC_COPULA_SUBJ
            ) {
                return SwStaticHit(
                    lemma = "kuwa",
                    pos = "aux",
                    shortGloss = "is not there",
                    senses = listOf("negative locative copula ($norm)"),
                    cardIds = listOf("sw:v:cop_have", "sw:v:neg"),
                    subpos = "neg loc. (-$lloc)",
                    features = mapOf("loc" to lloc, "neg" to "yes"),
                )
            }
        }
        if (norm.startsWith("amba") && norm.length >= 6) {
            val relTail = norm.substring(4)
            return SwStaticHit(
                lemma = "amba",
                pos = "pron",
                shortGloss = "who / which / that",
                senses = listOf("relative pronoun amba- + -$relTail"),
                cardIds = listOf("sw:v:obj_rel"),
                subpos = "rel -$relTail",
                morphemes =
                    listOf(
                        MorphemePiece("amba", "who/which", "rel"),
                        MorphemePiece(relTail, "class concord", "concord"),
                    ),
                extraConcepts = listOf("sw:noun_classes"),
            )
        }
        for ((pc, pcdesc) in SW_POSS_CONCORDS) {
            if (!norm.startsWith(pc)) continue
            val pstemRaw = norm.substring(pc.length)
            val pstem = SW_POSS_STEMS[pstemRaw] ?: continue
            return SwStaticHit(
                lemma = norm,
                pos = "det",
                shortGloss = "${pstem.second} ($pcdesc)",
                senses = listOf("class-agreeing possessive '${pstem.second}' ($pcdesc)"),
                cardIds = listOf("sw:pos:pron_adv"),
                subpos = "poss ($pcdesc)",
                morphemes =
                    listOf(
                        MorphemePiece(pc, pcdesc, "concord"),
                        MorphemePiece(pstemRaw, pstem.second, "poss"),
                    ),
                extraConcepts = listOf("sw:noun_classes"),
            )
        }
        return null
    }

    fun inferSwNounClass(surfNorm: String): Pair<String, String> =
        when {
            surfNorm in CL1_NOUNS -> "1" to "sw:nc:1_2"
            surfNorm in CL2_NOUNS -> "2" to "sw:nc:1_2"
            surfNorm.startsWith("ki") && surfNorm != "kila" -> "7" to "sw:nc:7_8"
            surfNorm.startsWith("vi") && surfNorm.length >= 4 -> "8" to "sw:nc:7_8"
            surfNorm.startsWith("ch") && surfNorm.length >= 4 -> "7" to "sw:nc:7_8"
            surfNorm.startsWith("vy") && surfNorm.length >= 4 -> "8" to "sw:nc:7_8"
            surfNorm.startsWith("mi") && surfNorm.length >= 4 -> "4" to "sw:nc:3_4_11"
            surfNorm.startsWith("ma") && surfNorm.length >= 4 -> "6" to "sw:nc:5_6"
            (surfNorm.startsWith("m") || surfNorm.startsWith("mw")) &&
                surfNorm.length >= 3 &&
                surfNorm[1] !in "aeiou" -> "3" to "sw:nc:3_4_11"
            surfNorm.startsWith("u") && surfNorm.length >= 4 -> "11" to "sw:nc:3_4_11"
            surfNorm.startsWith("ku") && surfNorm.length >= 4 -> "15" to "sw:nc:15_18_loc"
            else -> "9/10" to "sw:nc:9_10"
        }

    fun detectConstructions(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for (t in wToks) {
            val p = t.primary ?: continue
            val roles = p.morphemes.mapTo(HashSet()) { it.role }
            if (
                p.pos == "verb" &&
                    p.morphemes.size >= 4 &&
                    ("tense" in roles || "subj_neg" in roles)
            ) {
                val chain = p.morphemes.joinToString("-") { it.form }
                out +=
                    ClauseBracket(
                        type = "bantu_verb_complex",
                        shortLabel = chain,
                        label = "Bantu agglutinative verb complex ($chain)",
                        surface = t.raw,
                        explanation =
                            "Swahili packs Subject + Tense + (Relative) + (Object) + Root + (Extensions) + Final Vowel into a single word.",
                    )
            }
            if ("ext" in roles) {
                out +=
                    ClauseBracket(
                        type = "verbal_extension",
                        shortLabel = "mnyambuliko",
                        label = "Bantu verbal extension (-w- / -i- / -an- / -ish-)",
                        surface = t.raw,
                        explanation =
                            "Derivational root suffix shifting valency (passive, applicative 'for/to', reciprocal 'each other', or causative).",
                    )
            }
            if (p.features["case"] == "loc") {
                out +=
                    ClauseBracket(
                        type = "locative_ni",
                        shortLabel = "-ni (16–18)",
                        label = "Locative -ni suffix (Classes 16–18)",
                        surface = t.raw,
                        explanation =
                            "Turns a noun into 'in/at/to/from' and shifts agreement to locative Classes 16–18 (pa-/ku-/mu-).",
                    )
            }
        }
        return out
    }
}
