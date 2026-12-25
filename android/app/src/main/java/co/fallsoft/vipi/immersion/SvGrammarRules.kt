package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class SvAuxSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class SvClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
)

internal data class SvSuffixRule(
    val suffix: String,
    val features: Map<String, String>,
    val cardId: String,
    val wantPos: Set<String>,
)

internal data class SvFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object SvGrammarRules {
    val RAW_CHUNK_RE =
        Regex(
            """[A-Za-zÅÄÖåäöÉé0-9]++(?:[:\-][A-Za-zÅÄÖåäöÉé0-9]++)*+|[.,!?;:()\[\]"“”«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–…\-]+$""")
    val LETTER_RE = Regex("""[A-Za-zÅÄÖåäöÉé]""")

    val SUBCLAUSE_TRIGGERS_SV =
        setOf(
            "att",
            "eftersom",
            "om",
            "när",
            "fastän",
            "fast",
            "medan",
            "innan",
            "tills",
            "trots",
            "som",
            "därför",
            "hur",
            "varför",
            "var",
            "vem",
            "vad",
            "vilken",
            "vilket",
            "vilka",
        )

    val BIFF_ADVERBS_SV =
        setOf(
            "inte",
            "aldrig",
            "alltid",
            "ofta",
            "sällan",
            "redan",
            "bara",
            "ju",
            "väl",
            "nog",
            "kanske",
            "tyvärr",
        )

    val MODAL_PARTICLES_SV =
        setOf("ju", "väl", "nog", "liksom", "typ", "ba", "visst", "alltså", "asså")

    val DEPONENT_VERBS_SV =
        setOf(
            "finnas",
            "finns",
            "fanns",
            "funnits",
            "hoppas",
            "hoppades",
            "hoppats",
            "trivas",
            "trivdes",
            "trivts",
            "minnas",
            "mindes",
            "mints",
            "synas",
            "syntes",
            "synts",
            "tyckas",
            "tycktes",
            "tyckts",
            "lyckas",
            "lyckades",
            "lyckats",
            "låtsas",
            "låtsades",
            "låtsats",
            "andas",
            "andades",
            "andats",
            "ses",
            "sågs",
            "setts",
            "höras",
            "hörs",
            "hördes",
            "hörts",
            "möts",
            "mötas",
            "möttes",
        )

    val VARA_HA_AUX_SV: Map<String, SvAuxSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                är|aux|vara|am / is / are|tense=pres
                var|aux|vara|was / were|tense=past
                vara|aux|vara|be (inf.)|form=inf
                varit|aux|vara|been (supine)|form=sup
                vore|aux|vara|were / would be|mood=subj
                har|aux|ha|have / has|tense=pres
                hade|aux|ha|had|tense=past
                ha|aux|ha|have (inf.)|form=inf
                haft|aux|ha|had (supine)|form=sup
                ska|aux|ska|shall / going to|tense=pres
                skall|aux|ska|shall|tense=pres
                skulle|aux|ska|would / should|tense=past
                kan|aux|kunna|can|tense=pres
                kunde|aux|kunna|could|tense=past
                kunna|aux|kunna|be able to|form=inf
                kunnat|aux|kunna|been able (sup.)|form=sup
                måste|aux|måste|must / had to|tense=pres
                vill|aux|vilja|want(s)|tense=pres
                ville|aux|vilja|wanted|tense=past
                bör|aux|böra|ought to / should|tense=pres
                borde|aux|böra|should / ought to|tense=past
                blir|verb|bli|becomes / gets|tense=pres
                blev|verb|bli|became / got|tense=past
                bli|verb|bli|become (inf.)|form=inf
                blivit|verb|bli|become (supine)|form=sup
                finns|verb|finnas|exists / there is|tense=pres,voice=deponent
                fanns|verb|finnas|existed / there was|tense=past,voice=deponent
                funnits|verb|finnas|existed (supine)|form=sup,voice=deponent
                """
            )
            .associate { p ->
                p[0] to SvAuxSpec(p[1], p[2], p[3], V2GrammarPackEngine.parseFeatMap(p[4]))
            }

    val CLOSED_EXACT_SV: Map<String, SvClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                en|det|en|a / one (utrum)|c
                ett|det|en|a / one (neutrum)|n
                min|det|min|my (en)|c
                mitt|det|min|my (ett)|n
                mina|det|min|my (pl.)|pl
                din|det|din|your (en)|c
                ditt|det|din|your (ett)|n
                dina|det|din|your (pl.)|pl
                sin|det|sin|his/her/their own (en)|refl c
                sitt|det|sin|his/her/their own (ett)|refl n
                sina|det|sin|his/her/their own (pl.)|refl pl
                vår|det|vår|our (en)|c
                vårt|det|vår|our (ett)|n
                våra|det|vår|our (pl.)|pl
                er|det|er|your (pl.) / you|c/obj
                ert|det|er|your (pl. ett)|n
                era|det|er|your (pl.)|pl
                hans|det|han|his|gen
                hennes|det|hon|her|gen
                deras|det|de|their|gen
                ingen|det|ingen|no / nobody (en)|c
                inget|det|ingen|no / nothing (ett)|n
                inga|det|ingen|no (pl.)|pl
                någon|det|någon|some / someone (en)|c
                något|det|någon|some / something (ett)|n
                några|det|någon|some / a few (pl.)|pl
                nån|pron|någon|someone / any (spoken)|spoken c
                nåt|pron|någon|something / any (spoken)|spoken n
                denna|det|denna|this (en)|c
                detta|det|denna|this (ett)|n
                dessa|det|denna|these|pl
                alla|det|all|all / everyone|pl
                allt|pron|all|everything|n
                varje|det|varje|every / each|
                jag|pron|jag|I|1sg subj
                mig|pron|jag|me / myself|1sg obj
                du|pron|du|you|2sg subj
                dig|pron|du|you / yourself|2sg obj
                han|pron|han|he|3sg m
                honom|pron|han|him|3sg m obj
                hon|pron|hon|she|3sg f
                henne|pron|hon|her|3sg f obj
                hen|pron|hen|they (singular neutral)|3sg
                vi|pron|vi|we|1pl subj
                oss|pron|vi|us / ourselves|1pl obj
                ni|pron|ni|you all|2pl subj
                dem|pron|de|them|3pl obj
                dom|pron|de|they / them (spoken)|spoken 3pl
                sig|pron|sig|oneself / himself / herself|3 refl
                man|pron|man|one / people|indef
                vem|pron|vem|who|interrog
                vad|pron|vad|what|interrog
                som|pron|som|who / which / that / as|rel
                själv|pron|själv|myself / yourself|
                i|prep|i|in / for [time]|
                på|prep|på|on / at / in|
                till|prep|till|to / until|
                från|prep|från|from|
                med|prep|med|with / too|
                för|prep|för|for / too|
                av|prep|av|of / by / off|
                hos|prep|hos|at [someone’s] place|
                mot|prep|mot|toward / against|
                utan|prep|utan|without / but rather|
                genom|prep|genom|through / by|
                under|prep|under|under / during|
                över|prep|över|over / across|
                efter|prep|efter|after|
                före|prep|före|before|
                mellan|prep|mellan|between|
                nära|prep|nära|near / close to|
                bredvid|prep|bredvid|next to / beside|
                och|conj|och|and|
                men|conj|men|but|
                eller|conj|eller|or|
                så|conj|så|so / thus|
                eftersom|conj_sub|eftersom|because / since|
                när|conj_sub|när|when|
                fastän|conj_sub|fastän|although|
                medan|conj_sub|medan|while|
                innan|conj_sub|innan|before|
                inte|part_neg|inte|not|neg
                mer|adv|mer|more|cmp
                mera|adv|mer|more|cmp
                mest|adv|mest|most|sup
                högsta|adj|hög|highest (sup.)|sup
                största|adj|stor|largest / greatest|sup
                bästa|adj|bra|best (sup.)|sup
                flera|det|flera|several / multiple|pl
                flesta|adj|flesta|most (pl.)|sup
                aldrig|adv|aldrig|never|neg
                alltid|adv|alltid|always|
                redan|adv|redan|already|
                snart|adv|snart|soon|
                nu|adv|nu|now|
                idag|adv|idag|today|
                imorgon|adv|imorgon|tomorrow|
                igår|adv|igår|yesterday|
                ikväll|adv|ikväll|tonight|
                här|adv|här|here (location)|loc
                hit|adv|hit|here (motion to)|dir
                där|adv|där|there (location)|loc
                dit|adv|dit|there (motion to)|dir
                hemma|adv|hemma|at home (location)|loc
                hem|adv|hem|home (motion to)|dir
                väldigt|adv|väldigt|very|
                mycket|adv|mycket|very / much / a lot|
                gärna|adv|gärna|gladly / would love to|
                precis|adv|precis|exactly / right / just|
                faktiskt|adv|faktiskt|actually / in fact|
                kul|adj|kul|fun / nice (invariant!)|inv
                ju|part|ju|as you know / after all|modal
                väl|part|väl|surely / right? / well|modal
                nog|part|nog|probably / enough|modal
                liksom|part|liksom|kinda / like|modal
                typ|part|typ|like / roughly|modal
                ba|part|bara|was like / just (slang)|modal
                asså|part|alltså|honestly / I mean|modal
                """
            )
            .associate { p -> p[0] to SvClosedSpec(p[1], p[2], p[3], p.getOrElse(4) { "" }) }

    val SUFFIX_FALLBACKS_SV: List<SvSuffixRule> =
        listOf(
            SvSuffixRule(
                "ens",
                mapOf("def" to "def", "case" to "gen", "gen" to "c"),
                "sv:noun:def",
                setOf("noun"),
            ),
            SvSuffixRule(
                "ets",
                mapOf("def" to "def", "case" to "gen", "gen" to "n"),
                "sv:noun:def",
                setOf("noun"),
            ),
            SvSuffixRule(
                "erna",
                mapOf("def" to "def", "num" to "pl"),
                "sv:noun:def",
                setOf("noun"),
            ),
            SvSuffixRule(
                "arna",
                mapOf("def" to "def", "num" to "pl"),
                "sv:noun:def",
                setOf("noun"),
            ),
            SvSuffixRule(
                "orna",
                mapOf("def" to "def", "num" to "pl"),
                "sv:noun:def",
                setOf("noun"),
            ),
            SvSuffixRule("ar", mapOf("num" to "pl"), "sv:noun:indef", setOf("noun")),
            SvSuffixRule("er", mapOf("num" to "pl"), "sv:noun:indef", setOf("noun")),
            SvSuffixRule("en", mapOf("def" to "def", "gen" to "c"), "sv:noun:def", setOf("noun")),
            SvSuffixRule("et", mapOf("def" to "def", "gen" to "n"), "sv:noun:def", setOf("noun")),
            SvSuffixRule("na", mapOf("def" to "def", "num" to "pl"), "sv:noun:def", setOf("noun")),
            SvSuffixRule("s", mapOf("case" to "gen"), "sv:noun:gen", setOf("noun", "propn")),
            SvSuffixRule("t", mapOf("gen" to "n"), "sv:pos:adj", setOf("adj")),
            SvSuffixRule("a", mapOf("num" to "pl"), "sv:pos:adj", setOf("adj")),
        )

    fun foldSv(s: String): String =
        s.lowercase(Locale.ROOT).trim().replace('’', '\'').replace('ʼ', '\'')

    fun foldSvAscii(s: String): String = V2GrammarPackEngine.stripNonSpacingMarks(foldSv(s))

    fun humanSvFeats(feats: String, norm: String = ""): SvFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NFIN" in parts) {
            cards += "sv:form:NFIN"
            f["form"] = "inf"
            if ("PASS" in parts) {
                f["voice"] = "pass"
                cards += "sv:voice:PASS"
            }
            return SvFeatResult(f, cards, if ("PASS" in parts) "inf. pass." else "infinitive")
        }
        if ("V.CVB" in parts) {
            cards += "sv:form:SUP"
            f["form"] = "sup"
            if ("PASS" in parts) {
                f["voice"] = "pass"
                cards += "sv:voice:PASS"
            }
            return SvFeatResult(f, cards, "supine")
        }
        if ("V.PTCP" in parts) {
            return SvFeatResult(mapOf("form" to "ptcp"), listOf("sv:form:PTCP"), "participle")
        }
        applyNominalAndVerbFeats(parts, norm, f, cards)
        val lbl =
            listOf(
                    f["def"].orEmpty(),
                    f["case"].orEmpty(),
                    f["gen"].orEmpty(),
                    f["num"].orEmpty(),
                    f["tense"].orEmpty(),
                    f["mood"].orEmpty(),
                    f["voice"].orEmpty(),
                    f["deg"].orEmpty(),
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return SvFeatResult(f, cards, lbl)
    }

    private fun applyNominalAndVerbFeats(
        parts: Set<String>,
        norm: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("N" in parts) {
            if ("DEF" in parts) {
                f["def"] = "def"
                cards += "sv:noun:def"
            } else {
                f["def"] = "indef"
                cards += "sv:noun:indef"
            }
            if ("GEN" in parts) {
                f["case"] = "gen"
                cards += "sv:noun:gen"
            }
        }
        if ("PASS" in parts || norm in DEPONENT_VERBS_SV) {
            f["voice"] = if (norm in DEPONENT_VERBS_SV) "deponent" else "pass"
            cards += "sv:voice:PASS"
        }
        when {
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "sv:mood:IMP"
            }
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "sv:tense:PST"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "sv:tense:PRS"
            }
        }
        if ("SG" in parts && "V" !in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        if ("NEUT" in parts) f["gen"] = "n" else if ("MASC+FEM" in parts) f["gen"] = "c"
        if ("CMPR" in parts) f["deg"] = "cmp" else if ("SPRL" in parts) f["deg"] = "sup"
    }

    fun detectConstructions(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        detectBiff(wToks)?.let { out += it }
        detectV2(wToks)?.let { out += it }
        detectDoubleDef(wToks)?.let { out += it }
        detectHarSupine(wToks)?.let { out += it }
        return out
    }

    private fun detectBiff(wToks: List<UniversalToken>): ClauseBracket? {
        for (i in 0 until wToks.size - 3) {
            val trigN = foldSv(wToks[i].raw)
            if (trigN !in SUBCLAUSE_TRIGGERS_SV || wToks[i].primary?.pos == "part") continue
            for (advI in listOf(i + 2, i + 3)) {
                if (advI + 1 < wToks.size && foldSv(wToks[advI].raw) in BIFF_ADVERBS_SV) {
                    val vpPos = wToks[advI + 1].primary?.pos
                    if (vpPos == "verb" || vpPos == "aux") {
                        return ClauseBracket(
                            type = "biff_subclause",
                            shortLabel = "BIFF",
                            label =
                                "BIFF subclause order (${wToks[i].raw} … ${wToks[advI].raw} ${wToks[advI + 1].raw})",
                            surface =
                                "${wToks[i].raw} ${wToks[i + 1].raw} ${wToks[advI].raw} ${wToks[advI + 1].raw}",
                            explanation =
                                "Inside the “${wToks[i].raw}” subclause, BIFF word order places “${wToks[advI].raw}” BEFORE the finite verb “${wToks[advI + 1].raw}”.",
                        )
                    }
                }
            }
        }
        return null
    }

    private fun detectV2(wToks: List<UniversalToken>): ClauseBracket? {
        if (wToks.size < 3) return null
        val p0 = wToks[0].primary
        val p1 = wToks[1].primary
        val p2 = wToks[2].primary
        val w0 = foldSv(wToks[0].raw)
        val w2 = foldSv(wToks[2].raw)
        if (
            p0?.pos == "adv" &&
                w0 !in setOf("hur", "var", "när", "varför") &&
                (p1?.pos == "verb" || p1?.pos == "aux") &&
                p2?.pos == "pron" &&
                w2 in setOf("jag", "du", "han", "hon", "hen", "vi", "ni", "de", "dom", "man")
        ) {
            return ClauseBracket(
                type = "v2_inversion",
                shortLabel = "V2",
                label =
                    "V2 subject-verb inversion (${wToks[0].raw} ${wToks[1].raw} ${wToks[2].raw})",
                surface = "${wToks[0].raw} ${wToks[1].raw} ${wToks[2].raw}",
                explanation =
                    "Fronting “${wToks[0].raw}” into slot 1 keeps the verb “${wToks[1].raw}” in V2 slot 2 and inverts subject “${wToks[2].raw}”.",
            )
        }
        return null
    }

    private fun detectDoubleDef(wToks: List<UniversalToken>): ClauseBracket? {
        for (i in 0 until wToks.size - 2) {
            if (foldSv(wToks[i].raw) !in setOf("den", "det", "de")) continue
            if (wToks[i + 1].primary?.pos != "adj") continue
            val np = wToks[i + 2].primary
            if (np?.pos == "noun" && np.features["def"] == "def") {
                return ClauseBracket(
                    type = "double_definiteness",
                    shortLabel = "den…-en",
                    label =
                        "Double definiteness (${wToks[i].raw} ${wToks[i + 1].raw} ${wToks[i + 2].raw})",
                    surface = "${wToks[i].raw} ${wToks[i + 1].raw} ${wToks[i + 2].raw}",
                    explanation =
                        "Swedish marks definiteness TWICE when an adjective modifies a definite noun: front “${wToks[i].raw}” + suffixed “${wToks[i + 2].raw}”.",
                )
            }
        }
        return null
    }

    private fun detectHarSupine(wToks: List<UniversalToken>): ClauseBracket? {
        for (i in 0 until wToks.size - 1) {
            if (wToks[i].primary?.lemma != "ha") continue
            val supT =
                wToks.subList(minOf(i + 1, wToks.size), minOf(i + 4, wToks.size)).firstOrNull {
                    it.primary?.features?.get("form") == "sup"
                } ?: continue
            return ClauseBracket(
                type = "har_supine",
                shortLabel = "supinum",
                label = "Perfect with supine (${wToks[i].raw} … ${supT.raw})",
                surface = "${wToks[i].raw} ${supT.raw}",
                explanation =
                    "Pairs auxiliary “${wToks[i].raw}” with invariant Swedish supine “${supT.raw}”.",
            )
        }
        return null
    }
}
