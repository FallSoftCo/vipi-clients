package co.fallsoft.vipi.immersion

import java.util.Locale

/**
 * Static Polish (`pl`) linguistic tables, 7-case & mobile-clitic rules, feature decoders, and
 * clause-level syntax detector.
 */
internal object PlGrammarRules {
    data class MobileHostSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val cliticSuffix: String,
        val features: Map<String, String>,
    )

    data class VerbMobileEnding(
        val suffix: String,
        val features: Map<String, String>,
        val morphemes: List<MorphemePiece>,
    )

    data class PanPaniSpec(val lemma: String, val gloss: String, val caseTag: String)

    data class BycFormSpec(val subpos: String, val features: Map<String, String>)

    data class ClosedPlSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val subpos: String,
    )

    data class FeatsResult(
        val features: Map<String, String>,
        val cardIds: List<String>,
        val label: String,
    )

    val RAW_CHUNK_RE =
        Regex(
            """[A-Za-zĄĆĘŁŃÓŚŹŻąćęłńóśźż0-9]++(?:-[A-Za-zĄĆĘŁŃÓŚŹŻąćęłńóśźż0-9]++)*+|[.,!?;:()\[\]"“”„«»—–…]+|\s+|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–…\-]+$""")
    val LETTER_RE = Regex("""[A-Za-zĄĆĘŁŃÓŚŹŻąćęłńóśźż]""")

    val MOBILE_HOST_CLITICS_PL: Map<String, MobileHostSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                gdybym|conj_sub|gdyby|if I (would)|bym|per=1,num=sg,mood=cond
                gdybyś|conj_sub|gdyby|if you (would)|byś|per=2,num=sg,mood=cond
                gdybyśmy|conj_sub|gdyby|if we (would)|byśmy|per=1,num=pl,mood=cond
                gdybyście|conj_sub|gdyby|if you all (would)|byście|per=2,num=pl,mood=cond
                żebym|conj_sub|żeby|so that I|m|per=1,num=sg,mood=cond
                żebyś|conj_sub|żeby|so that you|ś|per=2,num=sg,mood=cond
                żebyśmy|conj_sub|żeby|so that we|śmy|per=1,num=pl,mood=cond
                żebyście|conj_sub|żeby|so that you all|ście|per=2,num=pl,mood=cond
                abym|conj_sub|aby|so that I|m|per=1,num=sg,mood=cond
                abyś|conj_sub|aby|so that you|ś|per=2,num=sg,mood=cond
                abyśmy|conj_sub|aby|so that we|śmy|per=1,num=pl,mood=cond
                jakbym|conj_sub|jakby|as if I|m|per=1,num=sg,mood=cond
                jakbyś|conj_sub|jakby|as if you|ś|per=2,num=sg,mood=cond
                cośmy|pron|co|what we (did)|śmy|per=1,num=pl,tense=past
                coście|pron|co|what you all (did)|ście|per=2,num=pl,tense=past
                żeśmy|part|że|(emph. past) we|śmy|per=1,num=pl,tense=past
                żeście|part|że|(emph. past) you|ście|per=2,num=pl,tense=past
                """
            )
            .associate { r ->
                r[0] to
                    MobileHostSpec(r[1], r[2], r[3], r[4], V2GrammarPackEngine.parseFeatMap(r[5]))
            }

    val VERB_MOBILE_ENDINGS_PL: List<VerbMobileEnding> =
        listOf(
            VerbMobileEnding(
                "byśmy",
                mapOf("per" to "1", "num" to "pl", "mood" to "cond"),
                listOf(
                    MorphemePiece("by", "would", "clitic"),
                    MorphemePiece("śmy", "1pl", "clitic"),
                ),
            ),
            VerbMobileEnding(
                "byście",
                mapOf("per" to "2", "num" to "pl", "mood" to "cond"),
                listOf(
                    MorphemePiece("by", "would", "clitic"),
                    MorphemePiece("ście", "2pl", "clitic"),
                ),
            ),
            VerbMobileEnding(
                "bym",
                mapOf("per" to "1", "num" to "sg", "mood" to "cond"),
                listOf(MorphemePiece("by", "would", "clitic"), MorphemePiece("m", "1sg", "clitic")),
            ),
            VerbMobileEnding(
                "byś",
                mapOf("per" to "2", "num" to "sg", "mood" to "cond"),
                listOf(MorphemePiece("by", "would", "clitic"), MorphemePiece("ś", "2sg", "clitic")),
            ),
            VerbMobileEnding(
                "by",
                mapOf("per" to "3", "mood" to "cond"),
                listOf(MorphemePiece("by", "would", "clitic")),
            ),
            VerbMobileEnding(
                "śmy",
                mapOf("per" to "1", "num" to "pl", "tense" to "past"),
                listOf(MorphemePiece("śmy", "1pl", "clitic")),
            ),
            VerbMobileEnding(
                "ście",
                mapOf("per" to "2", "num" to "pl", "tense" to "past"),
                listOf(MorphemePiece("ście", "2pl", "clitic")),
            ),
            VerbMobileEnding(
                "em",
                mapOf("per" to "1", "num" to "sg", "gen" to "m", "tense" to "past"),
                listOf(MorphemePiece("em", "1sg.m", "clitic")),
            ),
            VerbMobileEnding(
                "eś",
                mapOf("per" to "2", "num" to "sg", "gen" to "m", "tense" to "past"),
                listOf(MorphemePiece("eś", "2sg.m", "clitic")),
            ),
            VerbMobileEnding(
                "m",
                mapOf("per" to "1", "num" to "sg", "gen" to "f", "tense" to "past"),
                listOf(MorphemePiece("m", "1sg.f", "clitic")),
            ),
            VerbMobileEnding(
                "ś",
                mapOf("per" to "2", "num" to "sg", "gen" to "f", "tense" to "past"),
                listOf(MorphemePiece("ś", "2sg.f", "clitic")),
            ),
        )

    val PAN_PANI_FORMS: Map<String, PanPaniSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                pan|Pan|you (sir, nom.)|nom
                pana|Pan|you (sir, acc./gen.)|acc/gen
                panu|Pan|to you (sir, dat.)|dat
                panem|Pan|with you (sir, ins.)|ins
                panie|Pan|sir! (voc./loc.)|voc/loc
                pani|Pani|you (ma’am, nom./gen./dat./loc.)|nom/obl
                panią|Pani|you (ma’am, acc./ins.)|acc/ins
                państwo|Państwo|you all (polite, nom.)|nom
                państwa|Państwo|you all (polite, acc./gen.)|acc/gen
                państwu|Państwo|to you all (polite, dat.)|dat
                """
            )
            .associate { r -> r[0] to PanPaniSpec(r[1], r[2], r[3]) }

    val BYC_FORMS_PL: Map<String, BycFormSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                jestem|1s pres|per=1,num=sg,tense=pres
                jesteś|2s pres|per=2,num=sg,tense=pres
                jest|3s pres|per=3,num=sg,tense=pres
                jesteśmy|1p pres|per=1,num=pl,tense=pres
                jesteście|2p pres|per=2,num=pl,tense=pres
                są|3p pres|per=3,num=pl,tense=pres
                byłem|1s.m past|per=1,num=sg,gen=m,tense=past
                byłam|1s.f past|per=1,num=sg,gen=f,tense=past
                byłeś|2s.m past|per=2,num=sg,gen=m,tense=past
                byłaś|2s.f past|per=2,num=sg,gen=f,tense=past
                był|3s.m past|per=3,num=sg,gen=m,tense=past
                była|3s.f past|per=3,num=sg,gen=f,tense=past
                było|3s.n past|per=3,num=sg,gen=n,tense=past
                byli|3p.vir past|per=3,num=pl,gen=m.pers,tense=past
                były|3p.nvir past|per=3,num=pl,tense=past
                byliśmy|1p.vir past|per=1,num=pl,gen=m.pers,tense=past
                byłyśmy|1p.nvir past|per=1,num=pl,tense=past
                będę|1s fut|per=1,num=sg,tense=fut
                będziesz|2s fut|per=2,num=sg,tense=fut
                będzie|3s fut|per=3,num=sg,tense=fut
                będziemy|1p fut|per=1,num=pl,tense=fut
                będziecie|2p fut|per=2,num=pl,tense=fut
                będą|3p fut|per=3,num=pl,tense=fut
                bądź|2s imp|per=2,num=sg,mood=imp
                """
            )
            .associate { r -> r[0] to BycFormSpec(r[1], V2GrammarPackEngine.parseFeatMap(r[2])) }

    val PREP_CASES_PL: Map<String, String> =
        V2GrammarPackEngine.parseTableRows(
                """
                do|genitive
                od|genitive
                bez|genitive
                dla|genitive
                u|genitive
                koło|genitive
                obok|genitive
                podczas|genitive
                dzięki|dative
                przeciw|dative
                ku|dative
                przez|accusative
                przy|locative
                w|locative (static) / accusative (motion)
                we|locative (static) / accusative (motion)
                na|locative (static) / accusative (motion)
                o|locative (about) / accusative (for)
                po|locative (after/along) / accusative (for)
                z|instrumental (with) / genitive (from)
                ze|instrumental (with) / genitive (from)
                przed|instrumental (static) / accusative (motion)
                za|instrumental (behind) / accusative (for/in)
                nad|instrumental / accusative
                pod|instrumental / accusative
                między|instrumental / accusative
                """
            )
            .associate { r -> r[0] to r[1] }

    val CLOSED_EXACT_PL: Map<String, ClosedPlSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                się|pron|się|oneself / each other|refl
                nie|part|nie|not / no|neg
                czy|part|czy|whether / Q|interrog
                no|part|no|yeah / well!|disc
                by|aux|by|would (cond.)|cond
                niech|part|niech|let / may|imp
                i|conj|i|and|
                oraz|conj|oraz|and / as well as|
                a|conj|a|and / whereas|
                ale|conj|ale|but|
                lub|conj|lub|or|
                albo|conj|albo|or / either|
                że|conj_sub|że|that|
                żeby|conj_sub|żeby|in order to / that|
                aby|conj_sub|aby|in order to|
                bo|conj_sub|bo|because|
                ponieważ|conj_sub|ponieważ|because / since|
                jeśli|conj_sub|jeśli|if|
                jeżeli|conj_sub|jeżeli|if|
                gdy|conj_sub|gdy|when|
                gdyby|conj_sub|gdyby|if (would)|
                kiedy|adv|kiedy|when|
                choć|conj_sub|choć|although|
                chociaż|conj_sub|chociaż|although|
                jako|conj_sub|jako|as / in the role of|
                jak|conj_sub|jak|as / how / when|
                który|det|który|which / who (m.)|rel m
                która|det|który|which / who (f.)|rel f
                które|det|który|which (n./pl.)|rel n/pl
                którego|det|który|which (gen./acc.)|rel gen
                której|det|który|which (f. obl.)|rel f.obl
                którzy|det|który|who (vir.pl.)|rel vir
                których|det|który|whose / which (pl.)|rel gen/loc
                wiele|det|wiele|many / much|quant
                wielu|det|wiele|many (gen./vir.)|quant
                więcej|det|więcej|more|cmp
                r|noun|rok|year (abbr. r.)|abbr.
                ja|pron|ja|I|1sg nom
                mnie|pron|ja|me (stressed)|1sg gen/dat/acc/loc
                mi|pron|ja|to me (clitic)|1sg dat
                mną|pron|ja|with me (ins.)|1sg ins
                ty|pron|ty|you (informal)|2sg nom
                ciebie|pron|ty|you (stressed)|2sg gen/acc
                cię|pron|ty|you (clitic)|2sg acc/gen
                tobie|pron|ty|to you (stressed)|2sg dat/loc
                ci|pron|ty|to you (clitic) / these (vir.)|2sg dat
                tobą|pron|ty|with you (ins.)|2sg ins
                on|pron|on|he|3sg m
                ona|pron|ona|she|3sg f
                ono|pron|ono|it|3sg n
                oni|pron|oni|they (men/mixed)|3pl vir
                one|pron|one|they (non-male)|3pl nvir
                go|pron|on|him / it (clitic)|3sg gen/acc
                mu|pron|on|to him (clitic)|3sg dat
                jego|pron|on|his / him|3sg gen
                niego|pron|on|him (after prep.)|3sg gen/acc
                jemu|pron|on|to him|3sg dat
                niemu|pron|on|to him (after prep.)|3sg dat
                nim|pron|on|him (ins./loc.)|3sg ins/loc
                jej|pron|ona|her / to her|3sg f gen/dat
                nią|pron|ona|her (ins./acc.)|3sg f ins/acc
                niej|pron|ona|her (after prep.)|3sg f gen/dat/loc
                ich|pron|oni|their / them|3pl gen/acc
                nich|pron|oni|them (after prep.)|3pl gen/loc
                im|pron|oni|to them|3pl dat
                nimi|pron|oni|with them (ins.)|3pl ins
                my|pron|my|we|1pl nom
                nas|pron|my|us|1pl gen/acc/loc
                nam|pron|my|to us|1pl dat
                nami|pron|my|with us|1pl ins
                wy|pron|wy|you all|2pl nom
                was|pron|wy|you all (obj.)|2pl gen/acc/loc
                wam|pron|wy|to you all|2pl dat
                wami|pron|wy|with you all|2pl ins
                kto|pron|kto|who|nom
                co|pron|co|what|nom/acc
                nic|pron|nic|nothing|neg
                nikt|pron|nikt|nobody|neg
                wszystko|pron|wszystko|everything|n
                wszyscy|pron|wszyscy|everyone (vir.)|pl vir
                ten|det|ten|this (m.)|m nom
                ta|det|ten|this (f.)|f nom
                te|det|ten|these (non-vir.)|pl nvir
                tego|det|ten|this (gen./acc.)|m/n gen
                tej|det|ten|this (f. obl.)|f gen/dat/loc
                tę|det|ten|this (f. acc.)|f acc
                tym|det|ten|this (ins./loc.)|m/n ins/loc
                tych|det|ten|these (gen./loc.)|pl gen/loc
                to|pron|to|this / it / is|dem/cop
                mój|det|mój|my (m.)|m
                moja|det|mój|my (f.)|f
                moje|det|mój|my (n./pl.)|n/pl
                moi|det|mój|my (vir.pl.)|pl vir
                twój|det|twój|your (m.)|m
                twoja|det|twój|your (f.)|f
                twoje|det|twój|your (n./pl.)|n/pl
                swój|det|swój|one’s own (m.)|m
                swoja|det|swój|one’s own (f.)|f
                swoje|det|swój|one’s own (n./pl.)|n/pl
                swoją|det|swój|one’s own (f.acc/ins)|f acc/ins
                swoim|det|swój|one’s own (ins./loc.)|ins/loc
                nasz|det|nasz|our (m.)|m
                nasza|det|nasz|our (f.)|f
                nasze|det|nasz|our (n./pl.)|n/pl
                w|prep|w|in / into|
                we|prep|w|in / into|
                z|prep|z|with / from|
                ze|prep|z|with / from|
                na|prep|na|on / at / to|
                do|prep|do|to / into / until|
                od|prep|od|from / since|
                u|prep|u|at [someone’s]|
                o|prep|o|about / at [hour]|
                po|prep|po|after / along / in [lang]|
                przez|prep|przez|through / by|
                dla|prep|dla|for|
                bez|prep|bez|without|
                przy|prep|przy|by / near / while|
                przed|prep|przed|before / in front of|
                za|prep|za|behind / for / in [time]|
                nad|prep|nad|above / by [water]|
                pod|prep|pod|under / near|
                między|prep|między|between / among|
                już|part|już|already / now|
                jeszcze|part|jeszcze|still / yet / more|
                tylko|part|tylko|only|
                też|part|też|also / too|
                teraz|adv|teraz|now / right now|
                dzisiaj|adv|dzisiaj|today|
                dziś|adv|dziś|today|
                jutro|adv|jutro|tomorrow|
                wczoraj|adv|wczoraj|yesterday|
                rano|adv|rano|in the morning|
                bardzo|adv|bardzo|very / very much|
                bardziej|adv|bardzo|more (comp.)|cmp
                najbardziej|adv|bardzo|most (sup.)|sup
                dobrze|adv|dobrze|well / okay|
                lepiej|adv|dobrze|better (comp.)|cmp
                najlepiej|adv|dobrze|best (sup.)|sup
                gorzej|adv|źle|worse (comp.)|cmp
                mniej|adv|mało|less (comp.)|cmp
                dłużej|adv|długo|longer (comp.)|cmp
                wcześniej|adv|wcześnie|earlier (comp.)|cmp
                później|adv|późno|later (comp.)|cmp
                szybciej|adv|szybko|faster (comp.)|cmp
                częściej|adv|często|more often (comp.)|cmp
                łatwiej|adv|łatwo|more easily (comp.)|cmp
                trudniej|adv|trudno|harder (comp.)|cmp
                bliżej|adv|blisko|closer (comp.)|cmp
                dalej|adv|daleko|further / keep going|cmp
                wyżej|adv|wysoko|higher (comp.)|cmp
                niżej|adv|nisko|lower (comp.)|cmp
                trzeba|adv|trzeba|one must / need to|modal
                można|adv|można|one may / possible|modal
                warto|adv|warto|it’s worth|modal
                proszę|part|proszę|please / here you go|polite
                """
            )
            .associate { r -> r[0] to ClosedPlSpec(r[1], r[2], r[3], r.getOrElse(4) { "" }) }

    val CASE_SUFFIXES_PL: List<Triple<String, String, String>> =
        listOf(
            Triple("ego", "pl:case:GEN", "gen/acc m/n"),
            Triple("emu", "pl:case:DAT", "dat m/n"),
            Triple("ymi", "pl:case:INS", "ins pl"),
            Triple("imi", "pl:case:INS", "ins pl"),
            Triple("ych", "pl:case:GEN", "gen/loc pl"),
            Triple("ich", "pl:case:GEN", "gen/loc pl"),
            Triple("owi", "pl:case:DAT", "dat m"),
            Triple("ach", "pl:case:LOC", "loc pl"),
            Triple("ami", "pl:case:INS", "ins pl"),
            Triple("ow", "pl:case:GEN", "gen pl"),
            Triple("om", "pl:case:DAT", "dat pl"),
            Triple("em", "pl:case:INS", "ins sg"),
            Triple("ie", "pl:case:LOC", "loc/voc sg"),
            Triple("ą", "pl:case:INS", "acc/ins f"),
            Triple("ę", "pl:case:ACC", "acc f"),
            Triple("a", "pl:case:GEN", "gen sg"),
            Triple("u", "pl:case:GEN", "gen/loc sg"),
        )

    fun foldPl(s: String): String {
        val t = s.lowercase(Locale.ROOT).trim().replace('ł', 'l').replace('’', '\'')
        return V2GrammarPackEngine.stripNonSpacingMarks(t)
    }

    fun humanPlFeats(feats: String, aspect: String = ""): FeatsResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NFIN" in parts) {
            cards += "pl:form:NFIN"
            if (aspect == "pfv") cards += "pl:asp:PFV"
            else if (aspect == "impf") cards += "pl:asp:IPFV"
            f["form"] = "inf"
            if (aspect.isNotEmpty()) f["asp"] = aspect
            return FeatsResult(f, cards, "inf. $aspect".trim())
        }
        if ("V.PTCP" in parts || "V.CVB" in parts || "IMPERS" in parts) {
            cards += "pl:form:PTCP"
            f["form"] = if ("IMPERS" in parts) "impers" else "ptcp"
        }
        applyPlCaseAndTense(parts, aspect, f, cards)
        applyPlPersonNumberGender(parts, f)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(f["case"], f["gen"], perNum, f["tense"], f["mood"], f["asp"])
                .filterNotNull()
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return FeatsResult(f, cards, lbl)
    }

    private fun applyPlCaseAndTense(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        val caseMap =
            listOf(
                "NOM" to "NOM",
                "GEN" to "GEN",
                "DAT" to "DAT",
                "ACC" to "ACC",
                "INS" to "INS",
                "ESS" to "LOC",
                "VOC" to "VOC",
            )
        for ((c, cidS) in caseMap) {
            if (c in parts) {
                f["case"] = cidS.lowercase(Locale.ROOT)
                cards += "pl:case:$cidS"
                break
            }
        }
        if ("COND" in parts) {
            f["mood"] = "cond"
            cards += "pl:mood:COND"
        } else if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "pl:mood:IMP"
        }
        when {
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "pl:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "pl:tense:FUT"
            }
            "PRS" in parts -> {
                if (aspect == "pfv") {
                    f["tense"] = "fut"
                    cards += "pl:tense:FUT"
                } else {
                    f["tense"] = "pres"
                    cards += "pl:tense:PRS"
                }
            }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            if ("pl:asp:PFV" !in cards) cards += "pl:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            if ("pl:asp:IPFV" !in cards) cards += "pl:asp:IPFV"
        }
    }

    private fun applyPlPersonNumberGender(parts: Set<String>, f: MutableMap<String, String>) {
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        when {
            "MASC" in parts && "HUM" in parts -> f["gen"] = "m.pers"
            "MASC" in parts -> f["gen"] = "m"
            "FEM" in parts -> f["gen"] = "f"
            "NEUT" in parts -> f["gen"] = "n"
        }
    }

    fun detectConstructions(wToks: List<UniversalToken>): Pair<List<ClauseBracket>, Boolean> {
        val out = mutableListOf<ClauseBracket>()
        detectMobileClitic(wToks)?.let { out += it }
        detectNegationGenitive(wToks)?.let { out += it }
        detectReflexiveSie(wToks)?.let { out += it }
        detectPrepCase(wToks)?.let { out += it }
        val hasPanPani = wToks.any { it.primary?.features?.get("politeness") == "pan_pani" }
        if (hasPanPani) {
            out +=
                ClauseBracket(
                    type = "register_pan_pani",
                    shortLabel = "Pan/Pani",
                    label = "Polite 3rd-person address (Pan / Pani)",
                    surface = "Pan / Pani",
                    explanation =
                        "Polish formal respect uses 3rd-person titles Pan / Pani / Państwo + 3rd-person verb.",
                )
        }
        return out to hasPanPani
    }

    private fun detectMobileClitic(wToks: List<UniversalToken>): ClauseBracket? {
        for (i in wToks.indices) {
            val t = wToks[i]
            if (t.primary?.features?.get("mobile_clitic") == "yes") {
                val vTok =
                    wToks.subList(minOf(i + 1, wToks.size), minOf(i + 5, wToks.size)).firstOrNull {
                        it.primary?.pos == "verb"
                    }
                return ClauseBracket(
                    type = "mobile_clitic",
                    shortLabel = "clitic hop",
                    label = "Mobile clitic (${t.raw}${if (vTok != null) " … ${vTok.raw}" else ""})",
                    surface = if (vTok != null) "${t.raw} … ${vTok.raw}" else t.raw,
                    explanation =
                        "Person/conditional clitic attached directly to “${t.raw}” instead of the verb.",
                )
            }
        }
        return null
    }

    private fun detectNegationGenitive(wToks: List<UniversalToken>): ClauseBracket? {
        for (i in 0 until wToks.size - 2) {
            if (
                wToks[i].raw.lowercase(Locale.ROOT) == "nie" &&
                    wToks[i + 1].primary?.pos in setOf("verb", "aux")
            ) {
                val genT =
                    wToks.subList(i + 2, minOf(i + 5, wToks.size)).firstOrNull {
                        it.primary?.features?.get("case") == "gen"
                    }
                if (genT != null) {
                    return ClauseBracket(
                        type = "negation_genitive",
                        shortLabel = "nie+Gen",
                        label =
                            "Negation → Genitive (${wToks[i].raw} ${wToks[i + 1].raw} … ${genT.raw})",
                        surface = "nie ${wToks[i + 1].raw} … ${genT.raw}",
                        explanation =
                            "Negating “${wToks[i + 1].raw}” shifts direct object “${genT.raw}” from Biernik (Acc.) into Dopełniacz (Gen.).",
                    )
                }
            }
        }
        return null
    }

    private fun detectReflexiveSie(wToks: List<UniversalToken>): ClauseBracket? {
        for (i in wToks.indices) {
            if (wToks[i].raw.lowercase(Locale.ROOT) == "się") {
                val before = wToks.subList(maxOf(0, i - 2), i)
                val after = wToks.subList(minOf(i + 1, wToks.size), minOf(i + 3, wToks.size))
                val nearV = (before + after).firstOrNull { it.primary?.pos == "verb" }
                if (nearV != null) {
                    return ClauseBracket(
                        type = "reflexive_sie",
                        shortLabel = "się",
                        label = "Reflexive / reciprocal verb (${nearV.raw} … się)",
                        surface = "${nearV.raw} się",
                        explanation = "Movable reflexive particle “się” pairs with “${nearV.raw}”.",
                    )
                }
            }
        }
        return null
    }

    private fun detectPrepCase(wToks: List<UniversalToken>): ClauseBracket? {
        for (i in 0 until wToks.size - 1) {
            val w1 = wToks[i].raw.lowercase(Locale.ROOT)
            val gov = PREP_CASES_PL[w1] ?: continue
            return ClauseBracket(
                type = "prep_case",
                shortLabel = "+${gov.take(4)}",
                label = "Preposition ${wToks[i].raw} + $gov",
                surface = "${wToks[i].raw} ${wToks[i + 1].raw}",
                explanation = "“${wToks[i].raw}” governs $gov.",
            )
        }
        return null
    }
}
