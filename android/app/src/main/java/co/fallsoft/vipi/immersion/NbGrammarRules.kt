package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class NbAuxSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val subpos: String,
)

internal data class NbClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
)

internal data class NbMorphRule(
    val suffix: String,
    val reps: List<String>,
    val wantPos: Set<String>,
    val subpos: String,
    val cardId: String,
    val features: Map<String, String>,
)

internal data class NbFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object NbGrammarRules {
    val TOKEN_RE_NB =
        Regex(
            """[A-Za-zÆØÅæøåÉé0-9]++(?:[-'’][A-Za-zÆØÅæøåÉé0-9]++)*+|[.,!?;:()\[\]"“”„‚«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„‚«»—–…]+$""")
    val LETTER_RE = Regex("""[A-Za-zÆØÅæøåÉé]""")

    val MODAL_PARTICLES_NB = setOf("jo", "vel", "nok", "bare", "liksom", "altså")

    val AUX_FORMS_NB: Map<String, NbAuxSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                er|aux|være|am / is / are|tense=pres|pres
                var|aux|være|was / were|tense=past|past
                vært|aux|være|been|form=ptcp|past participle
                være|aux|være|to be|form=inf|infinitive
                har|aux|ha|have / has|tense=pres|pres
                hadde|aux|ha|had|tense=past|past
                hatt|aux|ha|had (ptcp.)|form=ptcp|past participle
                ha|aux|ha|to have|form=inf|infinitive
                blir|aux|bli|becomes / is (pass.)|tense=pres|pres
                ble|aux|bli|became / was (pass.)|tense=past|past
                blei|aux|bli|became (spoken)|tense=past|past
                blitt|aux|bli|become / been (pass.)|form=ptcp|past participle
                bli|aux|bli|to become / be (pass.)|form=inf|infinitive
                kan|aux|kunne|can / know|tense=pres|modal pres
                kunne|aux|kunne|could / to be able|tense=past|modal past/inf
                vil|aux|ville|want to / will|tense=pres|modal pres
                ville|aux|ville|wanted / would|tense=past|modal past/inf
                skal|aux|skulle|shall / must / going to|tense=pres|modal pres
                skulle|aux|skulle|should / had to|tense=past|modal past/inf
                må|aux|måtte|must / have to|tense=pres|modal pres
                måtte|aux|måtte|had to|tense=past|modal past/inf
                bør|aux|burde|ought to / should|tense=pres|modal pres
                burde|aux|burde|ought to / should|tense=past|modal past
                får|verb|få|gets / receives|tense=pres|pres
                fikk|verb|få|got / received|tense=past|past
                fått|verb|få|gotten|form=ptcp|past participle
                """
            )
            .associate { p ->
                p[0] to NbAuxSpec(p[1], p[2], p[3], V2GrammarPackEngine.parseFeatMap(p[4]), p[5])
            }

    val CLOSED_EXACT_NB: Map<String, NbClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                i|prep|i|in / into|
                på|prep|på|on / at|
                til|prep|til|to / for / until|
                fra|prep|fra|from|
                med|prep|med|with|
                av|prep|av|of / by / off|
                for|prep|for|for / too / before|
                om|prep|om|about / in [time] / if|
                over|prep|over|over / above / across|
                under|prep|under|under / during|
                etter|prep|etter|after|
                før|prep|før|before|
                ved|prep|ved|by / at|
                mot|prep|mot|toward / against|
                mellom|prep|mellom|between|
                uten|prep|uten|without|
                gjennom|prep|gjennom|through|
                hos|prep|hos|at [someone’s] place|
                blant|prep|blant|among|
                nær|prep|nær|near / close to|
                ifra|prep|ifra|from / out|
                kontra|prep|kontra|versus / against|
                og|conj|og|and|
                men|conj|men|but|
                eller|conj|eller|or|
                samt|conj|samt|as well as|
                at|conj_sub|at|that|
                som|conj_sub|som|who / which / as|
                fordi|conj_sub|fordi|because|
                hvis|conj_sub|hvis|if|
                når|conj_sub|når|when / whenever|
                da|conj_sub|da|when (past) / then|
                selv|adv|selv|self / even|
                mens|conj_sub|mens|while|
                innen|prep|innen|within / before|
                siden|conj_sub|siden|since|
                enn|conj_sub|enn|than|
                å|part|å|to (infinitive)|inf
                ikke|part|ikke|not|neg
                en|det|en|a / one (m.)|en
                ei|det|en|a / one (f.)|ei
                et|det|en|a / one (n.)|et
                den|det|den|the / that / it (m/f)|en
                det|pron|den|it / that / the (n.)|et
                de|det|den|the / they / those|pl
                denne|det|denne|this (m/f)|en
                dette|det|denne|this (n.)|et
                disse|det|denne|these|pl
                min|det|min|my (m.)|en
                mi|det|min|my (f.)|ei
                mitt|det|min|my (n.)|et
                mine|det|min|my (pl.)|pl
                din|det|din|your (m.)|en
                di|det|din|your (f.)|ei
                ditt|det|din|your (n.)|et
                dine|det|din|your (pl.)|pl
                sin|det|sin|one’s own (m.)|refl
                si|det|sin|one’s own (f.)|refl
                sitt|det|sin|one’s own (n.)|refl
                sine|det|sin|one’s own (pl.)|refl
                hans|det|hans|his|poss
                hennes|det|hennes|her|poss
                vår|det|vår|our (m/f)|poss
                vårt|det|vår|our (n.)|poss
                våre|det|vår|our (pl.)|poss
                deres|det|deres|their / your (pl.)|poss
                alle|det|all|all / everyone|pl
                alt|pron|alt|everything / all|et
                mange|adj|mange|many|pl
                flere|adj|mange|more / several|comp
                noen|det|noen|some / anyone|
                noe|pron|noe|something / anything|et
                ingen|det|ingen|no / nobody|neg
                ingenting|pron|ingenting|nothing|neg
                hver|det|hver|each / every|
                annen|det|annen|other / second|en
                annet|det|annen|other (n.)|et
                andre|det|annen|others / other (pl.)|pl
                samme|det|samme|same|
                egen|det|egen|own|
                jeg|pron|jeg|I|1sg
                meg|pron|jeg|me|1sg obj
                du|pron|du|you|2sg
                deg|pron|du|you (obj.)|2sg obj
                han|pron|han|he|3sg m
                ham|pron|han|him|3sg obj
                hun|pron|hun|she|3sg f
                henne|pron|hun|her|3sg obj
                vi|pron|vi|we|1pl
                oss|pron|vi|us|1pl obj
                dere|pron|dere|you all (2pl)|2pl
                dem|pron|de|them|3pl obj
                seg|pron|seg|oneself (refl.)|refl
                man|pron|man|one / people|indef
                hva|pron|hva|what|wh
                hvem|pron|hvem|who|wh
                hvilken|det|hvilken|which|wh
                hvor|adv|hvor|where / how|wh
                hvordan|adv|hvordan|how|wh
                hvorfor|adv|hvorfor|why|wh
                også|adv|også|also / too|
                så|adv|så|so / then / saw|
                nå|adv|nå|now|
                her|adv|her|here|
                der|adv|der|there|
                veldig|adv|veldig|very|
                mye|adj|mye|much / a lot|
                mer|adj|mye|more|comp
                mest|adj|mye|most|sprl
                litt|adj|litt|a little|
                bra|adj|bra|good / well|
                godt|adj|god|well / good (n.)|
                helt|adj|hel|completely / quite|
                bare|adv|bare|just / only|modal
                gjerne|adv|gjerne|gladly / would like|
                likevel|adv|likevel|anyway / still|
                allerede|adv|allerede|already|
                fortsatt|adv|fortsatt|still|
                ofte|adj|ofte|often|
                alltid|adv|alltid|always|
                aldri|adv|aldri|never|neg
                hjem|adv|hjem|home (direction)|
                hjemme|adv|hjemme|at home (static)|
                ut|adv|ut|out (direction)|
                ute|adv|ute|outside (static)|
                inn|adv|inn|in (direction)|
                inne|adv|inne|inside (static)|
                opp|adv|opp|up (direction)|
                oppe|adv|oppe|up (static)|
                ned|adv|ned|down (direction)|
                nede|adv|nede|down (static)|
                lenger|adj|lenge|longer / further|comp
                svært|adj|svær|very / greatly|
                bedre|adj|god|better|comp
                best|adj|god|best|sprl
                sikkert|adj|sikker|surely / probably|
                jo|adv|jo|as you know / yes!|modal
                vel|adv|vel|probably / right?|modal
                nok|adv|nok|probably / enough|modal
                altså|adv|altså|really / I mean|modal
                liksom|adv|liksom|like / sort of|modal
                skikkelig|adj|skikkelig|really / properly|coll
                greit|adj|grei|okay / fine / fair|coll
                kult|adj|kul|cool! / awesome!|coll
                koselig|adj|koselig|cozy / lovely|coll
                joda|intj|joda|yeah sure!|coll
                neida|intj|neida|no worries / nah|coll
                hei|intj|hei|hi!|coll
                ja|intj|ja|yes|
                nei|intj|nei|no|
                takk|noun|takk|thanks|
                mvh|intj|med vennlig hilsen|kind regards (chat)|chat
                to|num|to|two|
                tre|num|tre|three|
                fire|num|fire|four|
                fem|num|fem|five|
                seks|num|seks|six|
                syv|num|syv|seven|
                sju|num|sju|seven|
                åtte|num|åtte|eight|
                ni|num|ni|nine|
                ti|num|ti|ten|
                """
            )
            .associate { p -> p[0] to NbClosedSpec(p[1], p[2], p[3], p.getOrElse(4) { "" }) }

    val MORPH_RULES_NB: List<NbMorphRule> =
        listOf(
            NbMorphRule(
                "ene",
                listOf("", "e"),
                setOf("noun"),
                "def pl",
                "nb:art:def_pl",
                mapOf("def" to "def", "num" to "pl"),
            ),
            NbMorphRule(
                "en",
                listOf("", "e"),
                setOf("noun"),
                "def m",
                "nb:art:def_en",
                mapOf("def" to "def", "gen" to "en", "num" to "sg"),
            ),
            NbMorphRule(
                "et",
                listOf("", "e"),
                setOf("noun", "verb"),
                "def n / past",
                "nb:art:def_et",
                mapOf("def" to "def", "gen" to "et", "num" to "sg"),
            ),
            NbMorphRule(
                "a",
                listOf("", "e"),
                setOf("noun"),
                "def f (-a)",
                "nb:art:def_a",
                mapOf("def" to "def", "gen" to "ei", "num" to "sg"),
            ),
            NbMorphRule(
                "te",
                listOf("e", ""),
                setOf("verb"),
                "past",
                "nb:tense:PST",
                mapOf("tense" to "past"),
            ),
            NbMorphRule(
                "de",
                listOf("e", ""),
                setOf("verb"),
                "past",
                "nb:tense:PST",
                mapOf("tense" to "past"),
            ),
            NbMorphRule(
                "r",
                listOf(""),
                setOf("verb"),
                "pres",
                "nb:tense:PRS",
                mapOf("tense" to "pres"),
            ),
            NbMorphRule(
                "er",
                listOf("", "e"),
                setOf("noun", "verb"),
                "pl / pres",
                "nb:pos:noun",
                mapOf("num" to "pl"),
            ),
            NbMorphRule(
                "e",
                listOf(""),
                setOf("adj", "noun"),
                "pl / def adj",
                "nb:pos:adj",
                mapOf("num" to "pl"),
            ),
            NbMorphRule(
                "t",
                listOf(""),
                setOf("adj"),
                "neuter adj",
                "nb:pos:adj",
                mapOf("gen" to "et"),
            ),
        )

    fun foldNb(s: String): String = s.lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun foldNbPhrase(s: String): String =
        foldNb(s).replace("æ", "ae").replace("ø", "o").replace("å", "a")

    fun humanNbFeats(feats: String, surf: String = ""): NbFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("PASS" in parts) {
            f["voice"] = "pass"
            cards += "nb:voice:s_pass"
        }
        if ("NFIN" in parts) {
            cards += "nb:form:NFIN"
            f["form"] = "inf"
            return NbFeatResult(f, cards, "infinitive")
        }
        if ("V.PTCP" in parts) {
            cards += "nb:form:PTCP"
            f["form"] = "ptcp"
            return NbFeatResult(f, cards, "participle")
        }
        applyNbDefTenseAgr(parts, surf, f, cards)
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
        return NbFeatResult(f, cards, lbl)
    }

    private fun applyNbDefTenseAgr(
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
                    "PL" in parts -> "nb:art:def_pl"
                    surfLow.endsWith("a") && "FEM" in parts -> "nb:art:def_a"
                    "NEUT" in parts || surfLow.endsWith("et") || surfLow.endsWith("t") ->
                        "nb:art:def_et"
                    else -> "nb:art:def_en"
                }
        }
        if ("GEN" in parts) {
            f["case"] = "gen"
            cards += "nb:case:GEN_S"
        }
        when {
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "nb:mood:IMP"
            }
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "nb:tense:PST"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "nb:tense:PRS"
            }
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        when {
            "NEUT" in parts -> f["gen"] = "et"
            "FEM" in parts -> f["gen"] = "ei"
            "MASC" in parts -> f["gen"] = "en"
        }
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
        for (idx in 0 until wToks.size - 2) {
            val w0 = foldNb(wToks[idx].raw)
            val p1 = wToks[idx + 1].primary
            val p2 = wToks[idx + 2].primary
            if (
                w0 in setOf("den", "det", "de") &&
                    p1?.pos == "adj" &&
                    p2?.pos == "noun" &&
                    p2.features["def"] == "def"
            ) {
                addCon(
                    "double_definiteness",
                    "double def.",
                    "Norwegian double definiteness (det + adj + noun-et)",
                    "${wToks[idx].raw} ${wToks[idx + 1].raw} ${wToks[idx + 2].raw}",
                    "Unlike Danish (*det store hus*), Norwegian marks definiteness TWICE: front determiner + suffixed definite noun!",
                )
            }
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
            val low = foldNb(t.raw)
            if (low in MODAL_PARTICLES_NB) {
                addCon(
                    "modal_particle",
                    "part. $low",
                    "Modal particle ($low)",
                    t.raw,
                    "Unstressed Norwegian modal particles add warmth, collaboration, and spoken nuance.",
                )
            }
            if (p?.features?.get("voice") == "pass") {
                addCon(
                    "s_passive",
                    "-s passiv",
                    "Synthetic -s passive",
                    t.raw,
                    "Norwegian -s passive marks general rules, present states, and passives after modals.",
                )
            }
            if (p?.features?.get("compound") == "yes") {
                addCon(
                    "compound_noun",
                    "compound",
                    "Norwegian compound noun",
                    t.raw,
                    "Final element of a Norwegian compound sets the gender and inflection.",
                )
            }
        }
        return out
    }

    private fun detectClauseV2AndNeg(
        cl: List<UniversalToken>,
        addCon: (String, String, String, String, String) -> Unit,
    ) {
        if (cl[0].primary?.pos != "pron" && cl[0].raw.lowercase(Locale.ROOT) !in SUBJ_PRONS_NB) {
            for (k in 1 until minOf(cl.size - 1, 4)) {
                val pk = cl[k].primary
                if (
                    (pk?.pos == "verb" || pk?.pos == "aux") &&
                        pk.features["form"] != "ptcp" &&
                        cl[k + 1].raw.lowercase(Locale.ROOT) in SUBJ_PRONS_NB
                ) {
                    addCon(
                        "v2_inversion",
                        "V2 order",
                        "V2 main-clause verb-second inversion",
                        "${cl[0].raw} … ${cl[k].raw} ${cl[k + 1].raw}",
                        "Fronting a time/place/topic phrase keeps the finite verb in slot 2 and inverts the subject behind it.",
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
                    "Inside Norwegian subordinate clauses (at, fordi, hvis, som), ikke sits IN FRONT of the finite verb.",
                )
            }
        }
    }

    private val SUBJ_PRONS_NB = setOf("jeg", "du", "han", "hun", "vi", "dere", "de", "det", "man")
}
