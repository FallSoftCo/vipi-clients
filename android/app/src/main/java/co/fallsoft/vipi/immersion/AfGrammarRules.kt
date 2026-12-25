package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class AfContrSpec(
    val expansion: String,
    val gloss: String,
    val lemma: String,
    val morphemes: List<MorphemePiece>,
)

internal data class AfClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class AfFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

/**
 * Static Afrikaans (`af`) double negation, `het` + `ge-` past, diminutives, compounds, V2 & South
 * African chat rules.
 */
internal object AfGrammarRules {
    const val AF_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Afrikaans-AfriBooms (CC BY-SA 4.0) · FrequencyWords (MIT)"

    val TOKEN_RE_AF =
        Regex(
            """(?:['’]n\b)|[A-Za-zÀ-ÖØ-öø-ÿ]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿ]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zÀ-ÖØ-öø-ÿ]""")

    val AF_NEG_OPENERS: Set<String> =
        setOf("nie", "geen", "nooit", "niks", "niemand", "nêrens", "nerens")
    val AF_MODALS: Set<String> =
        setOf("sal", "sou", "kan", "kon", "wil", "wou", "moet", "moes", "mag")
    val AF_SUBORDINATORS: Set<String> =
        setOf(
            "dat",
            "omdat",
            "as",
            "wanneer",
            "terwyl",
            "sodat",
            "hoewel",
            "voordat",
            "nadat",
            "toe",
            "indien",
            "tensy",
            "of",
        )
    val AF_INSEP_PREFIXES: List<String> = listOf("be", "ge", "er", "her", "ont", "ver")
    val AF_SEP_PREFIXES: List<String> =
        listOf(
            "terug",
            "saam",
            "voor",
            "oor",
            "uit",
            "aan",
            "af",
            "by",
            "in",
            "na",
            "om",
            "op",
            "reg",
            "toe",
            "weg",
            "deur",
        )

    val AF_IRREG_PAST_LEMMAS: Map<String, Pair<String, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                was|wees|was / were
                gewees|wees|been
                gehad|hê|had (ptcp.)
                geword|word|become (ptcp.)
                kon|kan|could
                wou|wil|wanted
                moes|moet|had to
                sou|sal|would
                gekom|kom|came / come
                gegaan|gaan|went / gone
                gedoen|doen|did / done
                gesien|sien|saw / seen
                gesê|sê|said
                gegee|gee|gave / given
                geweet|weet|knew / known
                geëet|eet|ate / eaten
                gedrink|drink|drank / drunk
                gelees|lees|read (past)
                geskryf|skryf|wrote / written
                gewerk|werk|worked
                gepraat|praat|spoke / spoken
                gestuur|stuur|sent
                gebou|bou|built
                gekoop|koop|bought
                gevind|vind|found
                gemaak|maak|made
                geneem|neem|took / taken
                gebring|bring|brought
                gedink|dink|thought
                gebly|bly|stayed
                gehelp|help|helped
                gebel|bel|called / phoned
                opgebel|opbel|called up
                aangekom|aankom|arrived
                teruggekom|terugkom|came back
                """
            )
            .associate { it[0] to (it[1] to it[2]) }

    val AF_CONTR_SPLIT: Map<String, AfContrSpec> =
        mapOf(
            "dis" to
                AfContrSpec(
                    "dit is",
                    "it is / that’s",
                    "dit",
                    listOf(
                        MorphemePiece("d", "it (dit)", "pron"),
                        MorphemePiece("is", "is", "aux"),
                    ),
                ),
            "ek's" to
                AfContrSpec(
                    "ek is",
                    "I am",
                    "ek",
                    listOf(MorphemePiece("ek", "I", "pron"), MorphemePiece("'s", "am (is)", "aux")),
                ),
            "hy's" to
                AfContrSpec(
                    "hy is",
                    "he is",
                    "hy",
                    listOf(MorphemePiece("hy", "he", "pron"), MorphemePiece("'s", "is", "aux")),
                ),
            "sy's" to
                AfContrSpec(
                    "sy is",
                    "she is",
                    "sy",
                    listOf(MorphemePiece("sy", "she", "pron"), MorphemePiece("'s", "is", "aux")),
                ),
            "daar's" to
                AfContrSpec(
                    "daar is",
                    "there is",
                    "daar",
                    listOf(
                        MorphemePiece("daar", "there", "adv"),
                        MorphemePiece("'s", "is", "aux"),
                    ),
                ),
            "wat's" to
                AfContrSpec(
                    "wat is",
                    "what is",
                    "wat",
                    listOf(MorphemePiece("wat", "what", "pron"), MorphemePiece("'s", "is", "aux")),
                ),
        )

    val CLOSED_EXACT_AF: Map<String, AfClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                die|det|die|the|def=def|af:det:articles
                'n|det|'n|a / an|def=indef|af:det:articles
                geen|det|geen|no / not any|polarity=neg|af:neg:double,af:det:articles
                hierdie|det|hierdie|this / these|dem=prox|af:det:articles
                daardie|det|daardie|that / those|dem=dist|af:det:articles
                elke|det|elk|every / each||af:det:articles
                alle|det|al|all|num=pl|af:det:articles
                al|det|al|all / already||af:pos:adv
                baie|det|baie|very / much / many||af:pos:adv
                min|det|min|few / little||af:pos:adv
                ander|adj|ander|other||af:pos:adj
                sommige|det|sommige|some||af:det:articles
                enig|det|enig|any / only||af:det:articles
                enige|det|enige|any||af:det:articles
                nie|part|nie|not (negation brace)|polarity=neg|af:neg:double
                nooit|adv|nooit|never|polarity=neg|af:neg:double,af:pos:adv
                niks|pron|niks|nothing|polarity=neg|af:neg:double,af:pron:core
                niemand|pron|niemand|nobody|polarity=neg|af:neg:double,af:pron:core
                nerens|adv|nêrens|nowhere|polarity=neg|af:neg:double,af:pos:adv
                te|part|te|to (inf.) / too||af:prog:besig
                se|part|se|’s (possessive linker)|poss=yes|af:pron:poss_se
                is|aux|wees|am / is / are|tense=pres|af:tense:PRS,af:voice:PASS
                wees|aux|wees|to be|form=inf|af:tense:PRS
                was|aux|wees|was / were|tense=past|af:tense:PST_IRREG
                gewees|aux|wees|been|tense=past,form=ptcp|af:tense:PST
                het|aux|het|have / has (past aux)|tense=pres|af:tense:PST,af:tense:PRS
                he|verb|hê|to have|form=inf|af:tense:PRS
                gehad|verb|hê|had (ptcp.)|tense=past,form=ptcp|af:tense:PST
                word|aux|word|become / be (pass.)|tense=pres,voice=pass|af:voice:PASS
                geword|aux|word|become (ptcp.)|tense=past,form=ptcp|af:voice:PASS,af:tense:PST
                sal|aux|sal|will / shall|tense=fut|af:tense:FUT,af:modal:core
                sou|aux|sal|would / should|tense=past,mood=cond|af:tense:PST_IRREG,af:modal:core
                kan|aux|kan|can / be able|tense=pres|af:modal:core
                kon|aux|kan|could|tense=past|af:tense:PST_IRREG,af:modal:core
                wil|aux|wil|want(s)|tense=pres|af:modal:core
                wou|aux|wil|wanted|tense=past|af:tense:PST_IRREG,af:modal:core
                moet|aux|moet|must / have to|tense=pres|af:modal:core
                moes|aux|moet|had to|tense=past|af:tense:PST_IRREG,af:modal:core
                mag|aux|mag|may / be allowed|tense=pres|af:modal:core
                ek|pron|ek|I|per=1,num=sg,case=nom|af:pron:core
                my|pron|my|me / my|per=1,num=sg|af:pron:core
                jy|pron|jy|you (sg.)|per=2,num=sg,case=nom|af:pron:core
                jou|pron|jou|you (obj.) / your|per=2,num=sg|af:pron:core
                u|pron|u|you (formal) / your|per=2,pol=formal|af:pron:core
                hy|pron|hy|he|per=3,num=sg,gen=m,case=nom|af:pron:core
                hom|pron|hy|him|per=3,num=sg,gen=m,case=acc|af:pron:core
                sy|pron|sy|she / his|per=3,num=sg|af:pron:core
                haar|pron|haar|her|per=3,num=sg,gen=f|af:pron:core
                dit|pron|dit|it / this / that|per=3,num=sg|af:pron:core
                ons|pron|ons|we / us / our|per=1,num=pl|af:pron:core
                julle|pron|julle|you all / your (pl.)|per=2,num=pl|af:pron:core
                hulle|pron|hulle|they / them / their|per=3,num=pl|af:pron:core
                hul|det|hulle|their (short)|per=3,num=pl|af:pron:core
                wie|pron|wie|who||af:pron:core
                wat|pron|wat|what / that / which||af:pron:core
                alles|pron|alles|everything||af:pron:core
                iets|pron|iets|something||af:pron:core
                iemand|pron|iemand|someone||af:pron:core
                almal|pron|almal|everyone||af:pron:core
                mekaar|pron|mekaar|each other||af:pron:core
                self|pron|self|self / myself||af:pron:core
                vir|prep|vir|for / [anim. obj.]||af:prep:vir
                in|prep|in|in / into||af:prep:core
                op|prep|op|on / at / up||af:prep:core
                by|prep|by|at / near / with||af:prep:core
                met|prep|met|with||af:prep:core
                van|prep|van|of / from||af:prep:core
                na|prep|na|to / toward / after||af:prep:core
                uit|prep|uit|out of / from||af:prep:core
                oor|prep|oor|over / about||af:prep:core
                onder|prep|onder|under / among||af:prep:core
                deur|prep|deur|through / by||af:prep:core
                tot|prep|tot|until / to||af:prep:core
                tussen|prep|tussen|between||af:prep:core
                voor|prep|voor|before / in front of||af:prep:core
                agter|prep|agter|behind||af:prep:core
                langs|prep|langs|next to / along||af:prep:core
                naby|prep|naby|near||af:prep:core
                sonder|prep|sonder|without||af:prep:core
                om|prep|om|around / at / in order||af:prep:core
                teen|prep|teen|against||af:prep:core
                binne|prep|binne|inside / within||af:prep:core
                buite|prep|buite|outside||af:prep:core
                aan|prep|aan|on / at / to||af:prep:core
                af|adv|af|off / down||af:pos:adv
                en|conj|en|and||af:conj:core
                maar|conj|maar|but / just||af:conj:core
                want|conj|want|because / for (V2)||af:conj:core
                of|conj|of|or / whether||af:conj:core
                dat|conj_sub|dat|that (verb-final)||af:conj:core,af:syntax:v2
                omdat|conj_sub|omdat|because (verb-final)||af:conj:core,af:syntax:v2
                as|conj_sub|as|if / when / than||af:conj:core,af:syntax:v2
                wanneer|conj_sub|wanneer|when||af:conj:core,af:syntax:v2
                terwyl|conj_sub|terwyl|while||af:conj:core,af:syntax:v2
                sodat|conj_sub|sodat|so that||af:conj:core,af:syntax:v2
                hoewel|conj_sub|hoewel|although||af:conj:core,af:syntax:v2
                voordat|conj_sub|voordat|before||af:conj:core,af:syntax:v2
                nadat|conj_sub|nadat|after||af:conj:core,af:syntax:v2
                toe|conj_sub|toe|when (past) / then||af:conj:core
                besig|adj|besig|busy / -ing (prog.)||af:prog:besig,af:pos:adj
                hoe|adv|hoe|how||af:pos:adv
                waar|adv|waar|where / true||af:pos:adv
                hoekom|adv|hoekom|why||af:pos:adv
                hier|adv|hier|here||af:pos:adv
                daar|adv|daar|there||af:pos:adv
                nou|adv|nou|now||af:pos:adv
                nou-nou|adv|nou-nou|in a bit / just now||af:pos:adv
                vandag|adv|vandag|today||af:pos:adv
                more|adv|môre|tomorrow / morning||af:pos:adv
                gister|adv|gister|yesterday||af:pos:adv
                later|adv|later|later||af:pos:adv
                vroeg|adv|vroeg|early||af:pos:adv
                gou|adv|gou|soon / quickly||af:pos:adv
                net|adv|net|just / only||af:pos:adv
                ook|adv|ook|also / too||af:pos:adv
                weer|adv|weer|again / weather||af:pos:adv
                altijd|adv|altyd|always||af:pos:adv
                altyd|adv|altyd|always||af:pos:adv
                dikwels|adv|dikwels|often||af:pos:adv
                tuis|adv|tuis|at home||af:pos:adv
                vinnig|adv|vinnig|fast / quickly||af:pos:adv
                klaar|adj|klaar|finished / ready||af:pos:adj
                goed|adj|goed|good / well||af:pos:adj
                goeie|adj|goed|good (attr.)||af:pos:adj
                nuwe|adj|nuut|new (attr.)||af:pos:adj
                lekker|adj|lekker|nice / tasty / great||af:pos:adj
                mos|part|mos|as you know / surely||af:pos:adv
                darem|adv|darem|really / at least||af:pos:adv
                tog|adv|tog|yet / surely / though||af:pos:adv
                ja|intj|ja|yes||af:pos:adv
                nee|intj|nee|no||af:neg:double
                ja-nee|intj|ja-nee|well yes / definitely||af:pos:adv
                ag|intj|ag|oh / aw / come on||af:pos:adv
                howzit|intj|howzit|hey / how’s it going||af:pos:adv
                sharp|intj|sharp|cool / all good / bye||af:pos:adv
                dankie|intj|dankie|thank you / thanks||af:pos:adv
                asseblief|adv|asseblief|please||af:pos:adv
                jammer|adj|jammer|sorry / pity||af:pos:adj
                bietjie|noun|bietjie|a little bit (dim.)|dim=yes|af:morph:dim
                koppie|noun|koppie|cup (dim.) / small hill|dim=yes|af:morph:dim
                bakkie|noun|bakkie|pickup truck / small bowl|dim=yes|af:morph:dim
                braai|verb|braai|barbecue / grill|tense=pres|af:tense:PRS
                koffiewinkel|noun|koffiewinkel|coffee shop|comp=yes|af:morph:compound
                treinstasie|noun|treinstasie|train station|comp=yes|af:morph:compound
                verjaarsdag|noun|verjaarsdag|birthday|comp=yes|af:morph:compound
                """
            )
            .associate {
                it[0] to
                    AfClosedSpec(
                        pos = it[1],
                        lemma = it[2],
                        gloss = it[3],
                        features = V2GrammarPackEngine.parseFeatMap(it[4]),
                        cardIds = it[5].split(',').filter(String::isNotEmpty),
                    )
            }

    private val CLAUSE_BREAK_PUNCTS: Set<String> = setOf(".", "!", "?", ";", ",")
    private val SENT_BREAK_PUNCTS: Set<String> = setOf(".", "!", "?", ";")

    fun foldAf(s: String): String {
        val t = s.replace('’', '\'').replace('‘', '\'').lowercase(Locale.ROOT).trim()
        return V2GrammarPackEngine.stripNonSpacingMarks(t)
    }

    fun humanAfFeats(feats: String): AfFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("PST" in parts || "V.PTCP" in parts) {
            f["tense"] = "past"
            if ("V.PTCP" in parts) f["form"] = "ptcp"
            cards += "af:tense:PST"
        } else if ("PRS" in parts) {
            f["tense"] = "pres"
            cards += "af:tense:PRS"
        }
        if ("PL" in parts) {
            f["num"] = "pl"
            cards += "af:noun:pl"
        } else if ("SG" in parts) {
            f["num"] = "sg"
        }
        if ("DIM" in parts) {
            f["dim"] = "yes"
            cards += "af:morph:dim"
        }
        if ("CMPR" in parts) f["deg"] = "comp" else if ("SPRL" in parts) f["deg"] = "sup"
        val lbl =
            listOf(
                    f["num"].orEmpty(),
                    f["tense"].orEmpty(),
                    f["form"].orEmpty(),
                    if (f["dim"] != null) "dim." else "",
                    f["deg"].orEmpty(),
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return AfFeatResult(f, cards, lbl)
    }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        detectDoubleNegation(tokens, wordIdxs, out)
        for ((k, wi) in wordIdxs.withIndex()) {
            val raw = tokens[wi].raw
            val n = foldAf(raw)
            val p = tokens[wi].primary
            val feats = p?.features.orEmpty()
            if (feats["dim"] == "yes") {
                out +=
                    ClauseBracket(
                        type = "diminutive_af",
                        shortLabel = "diminutive",
                        label = "Afrikaans diminutive ($raw)",
                        surface = raw,
                        explanation = "Productive diminutive suffix on “${p?.lemma.orEmpty()}”.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            if (feats["comp"] == "yes") {
                out +=
                    ClauseBracket(
                        type = "compound_noun_af",
                        shortLabel = "compound",
                        label = "Compound noun ($raw)",
                        surface = raw,
                        explanation =
                            "Germanic closed compound noun with the head noun on the right.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            detectClauseAt(tokens, wordIdxs, k, wi, raw, n, out)
        }
        return out
    }

    private fun detectDoubleNegation(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        val usedNeg = HashSet<Int>()
        for ((k, wi) in wordIdxs.withIndex()) {
            if (wi in usedNeg || foldAf(tokens[wi].raw) !in AF_NEG_OPENERS) continue
            for (m in (k + 1) until wordIdxs.size) {
                val wj = wordIdxs[m]
                if (hasBreakPunct(tokens, wi + 1, wj, CLAUSE_BREAK_PUNCTS)) break
                if (foldAf(tokens[wj].raw) == "nie") {
                    usedNeg += wi
                    usedNeg += wj
                    val surf = "${tokens[wi].raw} … ${tokens[wj].raw}"
                    out +=
                        ClauseBracket(
                            type = "double_negation_af",
                            shortLabel = "nie … nie",
                            label = "Afrikaans double negation ($surf)",
                            surface = surf,
                            explanation =
                                "Afrikaans wraps negated clauses in a double negation brace: opening nie/geen/nooit/niks plus closing nie at clause end!",
                            startIdx = wi,
                            endIdx = wj,
                        )
                    break
                }
            }
        }
    }

    private fun detectClauseAt(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        n: String,
        out: MutableList<ClauseBracket>,
    ) {
        when {
            n == "het" -> detectHetPast(tokens, wordIdxs, k, wi, raw, out)
            n == "sal" -> detectSalFuture(tokens, wordIdxs, k, wi, raw, out)
            n == "word" || n == "is" -> detectPassive(tokens, wordIdxs, k, wi, raw, out)
            n == "besig" &&
                k + 2 < wordIdxs.size &&
                foldAf(tokens[wordIdxs[k + 1]].raw) == "om" -> {
                val endI = if (k + 3 < wordIdxs.size) wordIdxs[k + 3] else wordIdxs[k + 2]
                val endRaw = tokens[endI].raw
                out +=
                    ClauseBracket(
                        type = "besig_progressive_af",
                        shortLabel = "besig om te",
                        label = "Progressive aspect (besig om te $endRaw)",
                        surface = "besig om te $endRaw",
                        explanation = "Explicit right-now progressive using besig om te + verb.",
                        startIdx = wi,
                        endIdx = endI,
                    )
            }
            n == "se" && k > 0 && k + 1 < wordIdxs.size -> {
                val wp = wordIdxs[k - 1]
                val wn = wordIdxs[k + 1]
                val surf = "${tokens[wp].raw} se ${tokens[wn].raw}"
                out +=
                    ClauseBracket(
                        type = "possessive_se_af",
                        shortLabel = "possessive se",
                        label = "Possessive linker se ($surf)",
                        surface = surf,
                        explanation =
                            "Invariant possessive linker se attaches to any possessor noun phrase (like English ’s).",
                        startIdx = wp,
                        endIdx = wn,
                    )
            }
            n in AF_SUBORDINATORS && k + 1 < wordIdxs.size ->
                out +=
                    ClauseBracket(
                        type = "subordinate_vfinal_af",
                        shortLabel = "verb-final clause",
                        label = "Verb-final subordinate clause ($raw…)",
                        surface = raw,
                        explanation =
                            "Subordinating conjunction “$raw” sends the finite verb to the end of its clause.",
                        startIdx = wi,
                        endIdx = wi,
                    )
        }
    }

    private fun detectHetPast(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        out: MutableList<ClauseBracket>,
    ) {
        val hi = minOf(wordIdxs.size, k + 8)
        for (m in (k + 1) until hi) {
            val wj = wordIdxs[m]
            if (hasBreakPunct(tokens, wi + 1, wj, SENT_BREAK_PUNCTS)) break
            val p2 = tokens[wj].primary
            val n2 = foldAf(tokens[wj].raw)
            val isPtcp = p2?.features?.get("form") == "ptcp"
            val isInsep = p2?.pos == "verb" && AF_INSEP_PREFIXES.any { n2.startsWith(it) }
            if (isPtcp || isInsep) {
                val surf = "$raw … ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "het_ge_past_af",
                        shortLabel = "het + ge- past",
                        label = "Afrikaans analytic past ($surf)",
                        surface = surf,
                        explanation =
                            "Afrikaans builds the past tense with invariant het + clause-final ge- participle (dropping ge- on inseparable prefixes).",
                        startIdx = wi,
                        endIdx = wj,
                    )
                break
            }
        }
    }

    private fun detectSalFuture(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        out: MutableList<ClauseBracket>,
    ) {
        val hi = minOf(wordIdxs.size, k + 7)
        for (m in (k + 1) until hi) {
            val wj = wordIdxs[m]
            val pos2 = tokens[wj].primary?.pos
            if (pos2 == "verb" || pos2 == "aux") {
                val surf = "$raw … ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "sal_future_af",
                        shortLabel = "sal future",
                        label = "Afrikaans future ($surf)",
                        surface = surf,
                        explanation = "Invariant future auxiliary sal + clause-final verb.",
                        startIdx = wi,
                        endIdx = wj,
                    )
                break
            }
        }
    }

    private fun detectPassive(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        out: MutableList<ClauseBracket>,
    ) {
        val hi = minOf(wordIdxs.size, k + 6)
        for (m in (k + 1) until hi) {
            val wj = wordIdxs[m]
            val p2 = tokens[wj].primary
            if (p2?.features?.get("form") == "ptcp" && foldAf(tokens[wj].raw) != "gewees") {
                val surf = "$raw … ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "passive_voice_af",
                        shortLabel = "passive",
                        label = "Afrikaans passive ($surf)",
                        surface = surf,
                        explanation =
                            "Present passive uses word + ge- participle; past passive uses is + ge- participle!",
                        startIdx = wi,
                        endIdx = wj,
                    )
                break
            }
        }
    }

    private fun hasBreakPunct(
        tokens: List<UniversalToken>,
        from: Int,
        to: Int,
        breaks: Set<String>,
    ): Boolean {
        for (x in from until to) {
            if (tokens[x].kind == "punct" && tokens[x].raw in breaks) return true
        }
        return false
    }
}
