package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class DaAuxSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val subpos: String,
)

internal data class DaClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
)

internal data class DaMorphRule(
    val suffix: String,
    val reps: List<String>,
    val wantPos: Set<String>,
    val subpos: String,
    val cardId: String,
    val features: Map<String, String>,
)

internal data class DaFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object DaGrammarRules {
    val TOKEN_RE_DA =
        Regex(
            """[A-Za-zÆØÅæøåÉé0-9]++(?:[-'’][A-Za-zÆØÅæøåÉé0-9]++)*+|[.,!?;:()\[\]"“”„‚«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„‚«»—–…]+$""")
    val LETTER_RE = Regex("""[A-Za-zÆØÅæøåÉé]""")

    val MODAL_PARTICLES_DA = setOf("jo", "vel", "nok", "lige", "altså")

    val AUX_FORMS_DA: Map<String, DaAuxSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                er|aux|være|am / is / are|tense=pres|pres
                var|aux|være|was / were|tense=past|past
                været|aux|være|been|form=ptcp|past participle
                være|aux|være|to be|form=inf|infinitive
                har|aux|have|have / has|tense=pres|pres
                havde|aux|have|had|tense=past|past
                haft|aux|have|had (ptcp.)|form=ptcp|past participle
                have|aux|have|to have|form=inf|infinitive
                bliver|aux|blive|becomes / is (pass.)|tense=pres|pres
                blev|aux|blive|became / was (pass.)|tense=past|past
                blevet|aux|blive|become / been (pass.)|form=ptcp|past participle
                blive|aux|blive|to become / be (pass.)|form=inf|infinitive
                kan|aux|kunne|can / know|tense=pres|modal pres
                kunne|aux|kunne|could / to be able|tense=past|modal past/inf
                vil|aux|ville|want to / will|tense=pres|modal pres
                ville|aux|ville|wanted / would|tense=past|modal past/inf
                skal|aux|skulle|shall / must / going to|tense=pres|modal pres
                skulle|aux|skulle|should / had to|tense=past|modal past/inf
                må|aux|måtte|may / must|tense=pres|modal pres
                måtte|aux|måtte|had to / might|tense=past|modal past/inf
                bør|aux|burde|ought to / should|tense=pres|modal pres
                burde|aux|burde|ought to / should|tense=past|modal past
                tør|aux|turde|dare|tense=pres|modal pres
                fået|verb|få|gotten / received|form=ptcp|past participle
                gået|verb|gå|gone / walked|form=ptcp|past participle
                set|verb|se|seen|form=ptcp|past participle
                nævnt|verb|nævne|mentioned|form=ptcp|past participle
                gjort|verb|gøre|done / made|form=ptcp|past participle
                sagt|verb|sige|said|form=ptcp|past participle
                lagt|verb|lægge|laid / put|form=ptcp|past participle
                """
            )
            .associate { p ->
                p[0] to DaAuxSpec(p[1], p[2], p[3], V2GrammarPackEngine.parseFeatMap(p[4]), p[5])
            }

    val CLOSED_EXACT_DA: Map<String, DaClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                i|prep|i|in / into|
                på|prep|på|on / at|
                til|prep|til|to / for / until|
                fra|prep|fra|from|
                med|prep|med|with|
                af|prep|af|of / by / off|
                for|prep|for|for / too / before|
                om|prep|om|about / in [time] / if|
                over|prep|over|over / above / across|
                under|prep|under|under / during|
                efter|prep|efter|after|
                før|prep|før|before|
                ved|prep|ved|by / at / know|
                mod|prep|mod|toward / against|
                mellem|prep|mellem|between|
                uden|prep|uden|without|
                gennem|prep|gennem|through|
                hos|prep|hos|at [someone’s] place|
                blandt|prep|blandt|among|
                foran|prep|foran|in front of|
                og|conj|og|and|
                men|conj|men|but|
                eller|conj|eller|or|
                samt|conj|samt|as well as|
                fordi|conj_sub|fordi|because|
                hvis|conj_sub|hvis|if / whose|
                når|conj_sub|når|when / whenever|
                da|conj_sub|da|when (past) / surely|
                selvom|conj_sub|selvom|although|
                mens|conj_sub|mens|while|
                inden|conj_sub|inden|before|
                siden|conj_sub|siden|since|
                end|conj_sub|end|than|
                som|conj_sub|som|who / which / as|
                en|det|en|a / one (common)|en
                et|det|en|a / one (neuter)|et
                den|det|den|the / that / it (c.)|en
                det|pron|det|it / that / the (n.)|et
                de|det|den|the / they / those|pl
                denne|det|denne|this (c.)|en
                dette|det|denne|this (n.)|et
                disse|det|denne|these|pl
                min|det|min|my (c.)|en
                mit|det|min|my (n.)|et
                mine|det|min|my (pl.)|pl
                din|det|din|your (c.)|en
                dit|det|din|your (n.)|et
                dine|det|din|your (pl.)|pl
                sin|det|sin|one’s own (c.)|refl
                sit|det|sin|one’s own (n.)|refl
                sine|det|sin|one’s own (pl.)|refl
                hans|det|hans|his|poss
                hendes|det|hendes|her|poss
                vores|det|vores|our|poss
                jeres|det|jeres|your (pl.)|poss
                deres|det|deres|their|poss
                alle|det|al|all / everyone|pl
                alt|det|al|everything / all (n.)|et
                mange|adj|mange|many|pl
                flere|adj|mange|more / several|comp
                nogle|det|nogen|some (pl.)|pl
                nogen|pron|nogen|anyone / some|
                noget|pron|nogen|something / anything|et
                ingen|det|ingen|no / nobody|neg
                intet|det|ingen|nothing / no (n.)|neg
                hver|det|hver|each / every|
                hvert|det|hver|each / every (n.)|et
                anden|det|anden|other / second|en
                andet|det|anden|other (n.)|et
                andre|det|anden|others / other (pl.)|pl
                samme|adj|samme|same|
                egen|adj|egen|own|
                jeg|pron|jeg|I|1sg
                mig|pron|jeg|me|1sg obj
                du|pron|du|you|2sg
                dig|pron|du|you (obj.)|2sg obj
                han|pron|han|he|3sg m
                ham|pron|han|him|3sg obj
                hun|pron|hun|she|3sg f
                hende|pron|hun|her|3sg obj
                vi|pron|vi|we|1pl
                os|pron|vi|us|1pl obj
                jer|pron|I|you all (obj.)|2pl obj
                dem|pron|de|them|3pl obj
                sig|pron|sig|oneself (refl.)|refl
                man|pron|man|one / people|indef
                hvad|pron|hvad|what|wh
                hvem|pron|hvem|who|wh
                hvilken|det|hvilken|which|wh
                hvor|adv|hvor|where / how|wh
                hvordan|adv|hvordan|how|wh
                hvorfor|adv|hvorfor|why|wh
                hvornår|adv|hvornår|when|wh
                ikke|adv|ikke|not|neg
                aldrig|adv|aldrig|never|neg
                også|adv|også|also / too|
                så|adv|så|so / then / saw|
                nu|adv|nu|now|
                her|adv|her|here|
                der|adv|der|there / who (subj.)|
                meget|adv|meget|very / much|
                mere|adv|mere|more|comp
                mest|adv|mest|most|sprl
                lidt|adv|lidt|a little|
                godt|adv|god|well / good (n.)|
                helt|adv|helt|completely / quite|
                kun|adv|kun|only|
                bare|adv|bare|just / only|
                gerne|adv|gerne|gladly / would like|
                alligevel|adv|alligevel|anyway / still|
                allerede|adv|allerede|already|
                stadig|adv|stadig|still|
                ofte|adv|ofte|often|
                altid|adv|altid|always|
                hjem|adv|hjem|home (direction)|
                hjemme|adv|hjemme|at home (static)|
                ud|adv|ud|out (direction)|
                ude|adv|ude|outside (static)|
                ind|adv|ind|in (direction)|
                inde|adv|inde|inside (static)|
                op|adv|op|up (direction)|
                oppe|adv|oppe|up (static)|
                jo|adv|jo|as you know / yes!|modal
                vel|adv|vel|probably / right?|modal
                nok|adv|nok|probably / enough|modal
                lige|adv|lige|just / briefly|modal
                altså|adv|altså|really / I mean / so|modal
                sagtens|adv|sagtens|easily / sure thing|coll
                mega|adv|mega|mega / super (chat)|coll
                vildt|adv|vild|wildly / super (chat)|coll
                fedt|adj|fed|awesome! / cool!|coll
                super|adv|super|super / great|coll
                ja|intj|ja|yes|
                nej|intj|nej|no|
                hej|intj|hej|hi! / bye!|coll
                nå|intj|nå|oh! / well then|coll
                ej|intj|ej|no way! / aw!|coll
                tak|noun|tak|thanks|
                undskyld|intj|undskyld|sorry / excuse me|
                kh|intj|kærlig hilsen|warm regards (chat)|chat
                vh|intj|venlig hilsen|kind regards (chat)|chat
                to|num|to|two|
                tre|num|tre|three|
                fire|num|fire|four|
                fem|num|fem|five|
                seks|num|seks|six|
                syv|num|syv|seven|
                otte|num|otte|eight|
                ni|num|ni|nine|
                ti|num|ti|ten|
                """
            )
            .associate { p -> p[0] to DaClosedSpec(p[1], p[2], p[3], p.getOrElse(4) { "" }) }

    val MORPH_RULES_DA: List<DaMorphRule> =
        listOf(
            DaMorphRule(
                "ene",
                listOf("", "e"),
                setOf("noun"),
                "def pl",
                "da:art:def_pl",
                mapOf("def" to "def", "num" to "pl"),
            ),
            DaMorphRule(
                "erne",
                listOf("", "e"),
                setOf("noun"),
                "def pl",
                "da:art:def_pl",
                mapOf("def" to "def", "num" to "pl"),
            ),
            DaMorphRule(
                "ne",
                listOf("", "e"),
                setOf("noun"),
                "def pl",
                "da:art:def_pl",
                mapOf("def" to "def", "num" to "pl"),
            ),
            DaMorphRule(
                "en",
                listOf("", "e"),
                setOf("noun"),
                "def common",
                "da:art:def_en",
                mapOf("def" to "def", "gen" to "en", "num" to "sg"),
            ),
            DaMorphRule(
                "et",
                listOf("", "e"),
                setOf("noun"),
                "def neuter",
                "da:art:def_et",
                mapOf("def" to "def", "gen" to "et", "num" to "sg"),
            ),
            DaMorphRule(
                "ede",
                listOf("e", ""),
                setOf("verb"),
                "past",
                "da:tense:PST",
                mapOf("tense" to "past"),
            ),
            DaMorphRule(
                "te",
                listOf("e", ""),
                setOf("verb"),
                "past",
                "da:tense:PST",
                mapOf("tense" to "past"),
            ),
            DaMorphRule(
                "r",
                listOf(""),
                setOf("verb"),
                "pres",
                "da:tense:PRS",
                mapOf("tense" to "pres"),
            ),
            DaMorphRule(
                "er",
                listOf("", "e"),
                setOf("noun", "verb"),
                "pl / pres",
                "da:pos:noun",
                mapOf("num" to "pl"),
            ),
            DaMorphRule(
                "e",
                listOf(""),
                setOf("adj", "noun"),
                "pl / def adj",
                "da:pos:adj",
                mapOf("num" to "pl"),
            ),
            DaMorphRule(
                "t",
                listOf(""),
                setOf("adj"),
                "neuter adj",
                "da:pos:adj",
                mapOf("gen" to "et"),
            ),
        )

    fun foldDa(s: String): String = s.lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun foldDaPhrase(s: String): String =
        foldDa(s).replace("æ", "ae").replace("ø", "o").replace("å", "a")

    fun humanDaFeats(feats: String, surf: String = ""): DaFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("PASS" in parts) {
            f["voice"] = "pass"
            cards += "da:voice:s_pass"
        }
        if ("NFIN" in parts) {
            cards += "da:form:NFIN"
            f["form"] = "inf"
            return DaFeatResult(f, cards, "infinitive")
        }
        if ("V.PTCP" in parts) {
            cards += "da:form:PTCP"
            f["form"] = "ptcp"
            return DaFeatResult(f, cards, "participle")
        }
        applyDaDefTenseAgr(parts, surf, f, cards)
        val lbl =
            listOf(
                    f["def"].orEmpty(),
                    f["case"].orEmpty(),
                    f["gen"].orEmpty(),
                    f["num"].orEmpty(),
                    f["tense"].orEmpty(),
                    f["voice"].orEmpty(),
                    f["mood"].orEmpty(),
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return DaFeatResult(f, cards, lbl)
    }

    private fun applyDaDefTenseAgr(
        parts: Set<String>,
        surf: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        val surfLow = surf.lowercase(Locale.ROOT)
        if ("DEF" in parts) {
            f["def"] = "def"
            cards +=
                when {
                    "PL" in parts -> "da:art:def_pl"
                    "NEUT" in parts || surfLow.endsWith("et") || surfLow.endsWith("t") ->
                        "da:art:def_et"
                    else -> "da:art:def_en"
                }
        }
        if ("GEN" in parts) {
            f["case"] = "gen"
            cards += "da:case:GEN_S"
        }
        when {
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "da:mood:IMP"
            }
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "da:tense:PST"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "da:tense:PRS"
            }
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        if ("NEUT" in parts) f["gen"] = "et" else if ("MASC+FEM" in parts) f["gen"] = "en"
    }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wToks: List<UniversalToken>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        val seen = HashSet<String>()
        fun addCon(ctype: String, slbl: String, lbl: String, surf: String, expl: String) {
            if (seen.add(ctype)) out += ClauseBracket(ctype, slbl, lbl, surf, expl)
        }
        val clauses = mutableListOf(mutableListOf<UniversalToken>())
        for (t in tokens) {
            if (t.kind == "punct" && t.raw in setOf(".", "!", "?", ";")) {
                if (clauses.last().isNotEmpty()) clauses += mutableListOf<UniversalToken>()
            } else if (t.kind == "word") {
                clauses.last() += t
            }
        }
        for (cl in clauses) {
            if (cl.size < 2) continue
            detectClauseV2AndNeg(cl, ::addCon)
        }
        for (t in wToks) {
            val p = t.primary
            val low = foldDa(t.raw)
            if (low in MODAL_PARTICLES_DA) {
                addCon(
                    "modal_particle",
                    "part. $low",
                    "Modal particle ($low)",
                    t.raw,
                    "Unstressed Danish modal particles soften tone and encode shared knowledge or politeness.",
                )
            }
            if (p?.features?.get("voice") == "pass") {
                addCon(
                    "s_passive",
                    "-s passiv",
                    "Synthetic -s passive",
                    t.raw,
                    "Danish -s passive marks general rules, schedules, and passives after modal verbs.",
                )
            }
            if (p?.features?.get("compound") == "yes") {
                addCon(
                    "compound_noun",
                    "compound",
                    "Danish compound noun",
                    t.raw,
                    "Final component of a Danish compound sets the core meaning, en/et gender, and plural.",
                )
            }
        }
        return out
    }

    private fun detectClauseV2AndNeg(
        cl: List<UniversalToken>,
        addCon: (String, String, String, String, String) -> Unit,
    ) {
        if (cl[0].primary?.pos != "pron" && cl[0].raw.lowercase(Locale.ROOT) !in SUBJ_PRONS_DA) {
            for (k in 1 until minOf(cl.size - 1, 4)) {
                val pk = cl[k].primary
                val nextTok = cl[k + 1]
                val isSubj =
                    nextTok.raw.lowercase(Locale.ROOT) in SUBJ_PRONS_DA ||
                        (nextTok.raw == "I" && nextTok.primary?.pos == "pron")
                if (
                    (pk?.pos == "verb" || pk?.pos == "aux") &&
                        pk.features["form"] != "ptcp" &&
                        isSubj
                ) {
                    addCon(
                        "v2_inversion",
                        "V2 order",
                        "V2 main-clause verb-second inversion",
                        "${cl[0].raw} … ${cl[k].raw} ${nextTok.raw}",
                        "Fronting a time/place/topic phrase keeps the conjugated verb in slot 2 and inverts the subject behind it.",
                    )
                    break
                }
            }
        }
        for (k in 0 until cl.size - 1) {
            val nextPos = cl[k + 1].primary?.pos
            if (
                cl[k].raw.lowercase(Locale.ROOT) == "ikke" &&
                    (nextPos == "verb" || nextPos == "aux")
            ) {
                addCon(
                    "subordinate_neg_order",
                    "sub ikke+V",
                    "Subordinate clause order (ikke before verb!)",
                    "${cl[k].raw} ${cl[k + 1].raw}",
                    "Inside Danish subordinate clauses (at, fordi, hvis, som), ikke jumps IN FRONT of the finite verb.",
                )
            }
        }
    }

    private val SUBJ_PRONS_DA = setOf("jeg", "du", "han", "hun", "vi", "de", "det", "man")
}
