package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class CaContrSpec(
    val p1: String,
    val p2: String,
    val gloss: String,
    val cardId: String,
    val features: Map<String, String>,
)

internal data class CaVaigSpec(
    val subpos: String,
    val features: Map<String, String>,
)

internal data class CaAuxSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val subpos: String,
)

internal data class CaCliticSpec(
    val lemma: String,
    val gloss: String,
    val cardId: String,
)

internal data class CaClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
)

internal data class CaFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object CaGrammarRules {
    val RAW_CHUNK_RE_CA =
        Regex(
            """[A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ0-9]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ0-9]++)*+['’]?|[.,!?;:()\[\]"“”«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–…]+$""")
    val LETTER_RE = Regex("""[A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ]""")
    val ELISION_PREFIX_CA_RE =
        Regex("""^([ldmtsn])['’](?=[A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ])""", RegexOption.IGNORE_CASE)
    val PROCLITIC_PAIR_CA_RE =
        Regex("""^(me|te|se|ne)(['’](?:n|l|ls|m|t|s))$""", RegexOption.IGNORE_CASE)
    val ENCLITIC_TAIL_CA_RE =
        Regex(
            """^([A-Za-zÀ-ÖØ-öø-ÿ·ŀĿ]{2,})((?:-(?:me|te|se|nos|vos|us|lo|la|los|les|li|ho|ne|hi|m|t|s|l|n|ns)|['’](?:m|t|s|l|n|ls|ns))+(?:['’](?:ho|hi|n|l|ls|m|t|s))?)$""",
            RegexOption.IGNORE_CASE,
        )
    val CLITIC_SPLIT_RE = Regex("""[-'’]+""")

    val CONTR_CA: Map<String, CaContrSpec> =
        mapOf(
            "al" to
                CaContrSpec(
                    "a",
                    "el",
                    "to/at the (m.sg.)",
                    "ca:contr:prep_art",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "als" to
                CaContrSpec(
                    "a",
                    "els",
                    "to/at the (m.pl.)",
                    "ca:contr:prep_art",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "del" to
                CaContrSpec(
                    "de",
                    "el",
                    "of/from the (m.sg.)",
                    "ca:contr:prep_art",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "dels" to
                CaContrSpec(
                    "de",
                    "els",
                    "of/from the (m.pl.)",
                    "ca:contr:prep_art",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "pel" to
                CaContrSpec(
                    "per",
                    "el",
                    "by/through the (m.sg.)",
                    "ca:contr:prep_art",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "pels" to
                CaContrSpec(
                    "per",
                    "els",
                    "by/through the (m.pl.)",
                    "ca:contr:prep_art",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "cal" to
                CaContrSpec(
                    "ca",
                    "el",
                    "at [someone’s] place / is needed",
                    "ca:contr:prep_art",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "cals" to
                CaContrSpec(
                    "ca",
                    "els",
                    "at [their] place",
                    "ca:contr:prep_art",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
        )

    val VAIG_AUX_CA: Map<String, CaVaigSpec> =
        mapOf(
            "vaig" to
                CaVaigSpec(
                    "1sg past aux (or go)",
                    mapOf("per" to "1", "num" to "sg", "tense" to "past"),
                ),
            "vas" to
                CaVaigSpec(
                    "2sg past aux (or go)",
                    mapOf("per" to "2", "num" to "sg", "tense" to "past"),
                ),
            "va" to
                CaVaigSpec(
                    "3sg past aux (or goes)",
                    mapOf("per" to "3", "num" to "sg", "tense" to "past"),
                ),
            "vam" to
                CaVaigSpec("1pl past aux", mapOf("per" to "1", "num" to "pl", "tense" to "past")),
            "vàrem" to
                CaVaigSpec("1pl past aux", mapOf("per" to "1", "num" to "pl", "tense" to "past")),
            "vau" to
                CaVaigSpec("2pl past aux", mapOf("per" to "2", "num" to "pl", "tense" to "past")),
            "vàreu" to
                CaVaigSpec("2pl past aux", mapOf("per" to "2", "num" to "pl", "tense" to "past")),
            "van" to
                CaVaigSpec(
                    "3pl past aux (or go)",
                    mapOf("per" to "3", "num" to "pl", "tense" to "past"),
                ),
        )

    val SER_ESTAR_HAVER_CA: Map<String, CaAuxSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                soc|aux|ser|am|per=1,num=sg,tense=pres|1sg pres
                sóc|aux|ser|am|per=1,num=sg,tense=pres|1sg pres
                ets|aux|ser|are (2sg)|per=2,num=sg,tense=pres|2sg pres
                és|aux|ser|is|per=3,num=sg,tense=pres|3sg pres
                som|aux|ser|are (1pl)|per=1,num=pl,tense=pres|1pl pres
                sou|aux|ser|are (2pl)|per=2,num=pl,tense=pres|2pl pres
                són|aux|ser|are (3pl)|per=3,num=pl,tense=pres|3pl pres
                era|aux|ser|was (impf.)|num=sg,tense=impf|1/3sg impf
                eren|aux|ser|were (impf.)|per=3,num=pl,tense=impf|3pl impf
                serà|aux|ser|will be|per=3,num=sg,tense=fut|3sg fut
                sigui|aux|ser|be (subj.)|num=sg,mood=subj|1/3sg subj
                estat|aux|estar|been|form=ptcp|past participle
                estic|aux|estar|am (state)|per=1,num=sg,tense=pres|1sg pres
                estàs|aux|estar|are (state)|per=2,num=sg,tense=pres|2sg pres
                està|aux|estar|is (state)|per=3,num=sg,tense=pres|3sg pres
                estem|aux|estar|are (1pl state)|per=1,num=pl,tense=pres|1pl pres
                estan|aux|estar|are (3pl state)|per=3,num=pl,tense=pres|3pl pres
                estava|aux|estar|was (state)|num=sg,tense=impf|1/3sg impf
                he|aux|haver|have (1sg aux)|per=1,num=sg,tense=pres|1sg aux
                has|aux|haver|have (2sg aux)|per=2,num=sg,tense=pres|2sg aux
                ha|aux|haver|has / there is|per=3,num=sg,tense=pres|3sg aux
                hem|aux|haver|have (1pl aux)|per=1,num=pl,tense=pres|1pl aux
                heu|aux|haver|have (2pl aux)|per=2,num=pl,tense=pres|2pl aux
                han|aux|haver|have (3pl aux)|per=3,num=pl,tense=pres|3pl aux
                havia|aux|haver|had (impf. aux)|num=sg,tense=impf|1/3sg impf
                havien|aux|haver|had (3pl aux)|per=3,num=pl,tense=impf|3pl impf
                hagi|aux|haver|have (subj.)|num=sg,mood=subj|1/3sg subj
                faig|verb|fer|I do / make|per=1,num=sg,tense=pres|1sg pres
                fas|verb|fer|you do / make|per=2,num=sg,tense=pres|2sg pres
                fa|verb|fer|does / makes / ago|per=3,num=sg,tense=pres|3sg pres
                fem|verb|fer|we do / make|per=1,num=pl,tense=pres|1pl pres
                feu|verb|fer|you do / make (pl)|per=2,num=pl,tense=pres|2pl pres
                fan|verb|fer|they do / make|per=3,num=pl,tense=pres|3pl pres
                fet|verb|fer|done / made|form=ptcp|past participle
                millor|adj|millor|better / best|deg=comp|comp
                pitjor|adj|pitjor|worse / worst|deg=comp|comp
                """
            )
            .associate { p ->
                p[0] to CaAuxSpec(p[1], p[2], p[3], V2GrammarPackEngine.parseFeatMap(p[4]), p[5])
            }

    val CLITIC_GLOSS_CA: Map<String, CaCliticSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                em|jo|me / to me|ca:clitic:pronoms_febles
                me|jo|me / to me|ca:clitic:pronoms_febles
                m|jo|me / to me|ca:clitic:pronoms_febles
                et|tu|you / to you|ca:clitic:pronoms_febles
                te|tu|you / to you|ca:clitic:pronoms_febles
                t|tu|you / to you|ca:clitic:pronoms_febles
                es|ell|oneself (refl.)|ca:clitic:pronoms_febles
                se|ell|oneself (refl.)|ca:clitic:pronoms_febles
                s|ell|oneself (refl.)|ca:clitic:pronoms_febles
                ens|jo|us / to us|ca:clitic:pronoms_febles
                nos|jo|us / to us|ca:clitic:pronoms_febles
                ns|jo|us / to us|ca:clitic:pronoms_febles
                us|tu|you (pl.) / to you|ca:clitic:pronoms_febles
                vos|tu|you (pl.)|ca:clitic:pronoms_febles
                li|ell|to him / her|ca:clitic:pronoms_febles
                lo|ell|him / it (m.)|ca:clitic:pronoms_febles
                la|ell|her / it (f.)|ca:clitic:pronoms_febles
                los|ell|them (m.)|ca:clitic:pronoms_febles
                les|ell|them (f.)|ca:clitic:pronoms_febles
                ls|ell|them (m.)|ca:clitic:pronoms_febles
                l|ell|him / her / it|ca:clitic:pronoms_febles
                ho|ho|it (neuter clause)|ca:clitic:ho
                en|en|some / of it / from there|ca:clitic:en
                ne|en|some / of it|ca:clitic:en
                n|en|some / of it|ca:clitic:en
                hi|hi|there / to it|ca:clitic:hi
                """
            )
            .associate { p -> p[0] to CaCliticSpec(p[1], p[2], p[3]) }

    val CLOSED_EXACT_CA: Map<String, CaClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                de|prep|de|of / from|
                a|prep|a|to / at / in|
                amb|prep|amb|with|
                per|prep|per|by / through / for|
                sense|prep|sense|without|
                entre|prep|entre|between / among|
                sobre|prep|sobre|on / about|
                sota|prep|sota|under|
                fins|prep|fins|until / even|
                des|prep|des|since / from|
                cap|det|cap|no / any / towards|
                contra|prep|contra|against|
                segons|prep|segons|according to|
                durant|prep|durant|during|
                mentre|conj_sub|mentre|while|
                quan|conj_sub|quan|when|
                perquè|conj_sub|perquè|because / so that|
                si|conj_sub|si|if|
                encara|adv|encara|still / yet|
                doncs|conj|doncs|so / well then|coll
                i|conj|i|and|
                o|conj|o|or|
                però|conj|però|but|
                ni|conj|ni|neither / nor|
                com|conj_sub|com|how / as / like|
                un|det|un|a / one (m.)|m
                una|det|un|a / one (f.)|f
                uns|det|un|some (m.)|m.pl
                unes|det|un|some (f.)|f.pl
                aquest|det|aquest|this (m.)|m
                aquesta|det|aquest|this (f.)|f
                aquests|det|aquest|these (m.)|m.pl
                aquestes|det|aquest|these (f.)|f.pl
                aquell|det|aquell|that (m.)|m
                aquella|det|aquell|that (f.)|f
                meu|det|meu|my (m.)|m
                meva|det|meu|my (f.)|f
                teu|det|teu|your (m.)|m
                teva|det|teu|your (f.)|f
                seu|det|seu|his/her/their (m.)|m
                seva|det|seu|his/her/their (f.)|f
                seus|det|seu|his/her/their (m.pl)|m.pl
                seves|det|seu|his/her/their (f.pl)|f.pl
                nostre|det|nostre|our|
                nostra|det|nostre|our (f.)|f
                vostre|det|vostre|your (pl)|
                tot|det|tot|all / everything|
                tota|det|tot|all / whole (f.)|f
                tots|det|tot|all (m.pl)|m.pl
                totes|det|tot|all (f.pl)|f.pl
                tothom|pron|tothom|everyone|
                cada|det|cada|each / every|
                altre|det|altre|other (m.)|m
                altra|det|altre|other (f.)|f
                altres|det|altre|other (pl.)|pl
                jo|pron|jo|I|1sg
                tu|pron|tu|you|2sg
                ell|pron|ell|he / it|3sg m
                ella|pron|ell|she / it|3sg f
                ells|pron|ell|they (m.)|3pl m
                elles|pron|ell|they (f.)|3pl f
                nosaltres|pron|jo|we / us|1pl
                vosaltres|pron|tu|you all|2pl
                vostè|pron|vostè|you (formal)|formal
                vós|pron|vós|you (polite)|formal
                em|pron|jo|me / to me|clitic
                et|pron|tu|you / to you|clitic
                es|pron|ell|oneself (refl.)|clitic
                ens|pron|jo|us / to us|clitic
                us|pron|tu|you (pl.) / to you|clitic
                li|pron|ell|to him/her|clitic
                ho|pron|ho|it (neuter)|clitic
                hi|pron|hi|there / to it|clitic
                qui|pron|qui|who|rel/interrog
                què|pron|què|what|interrog
                això|pron|això|this / that|dem
                allò|pron|allò|that (over there)|dem
                res|pron|res|nothing / anything|neg
                ningú|pron|ningú|nobody|neg
                no|adv|no|not / no|neg
                sí|adv|sí|yes|
                ja|adv|ja|already / right now|
                molt|adv|molt|very / much|
                molta|det|molt|much / a lot (f.)|f
                molts|det|molt|many (m.)|m.pl
                moltes|det|molt|many (f.)|f.pl
                més|adv|més|more / most|
                menys|adv|menys|less|
                bé|adv|bé|well / fine|
                també|adv|també|also / too|
                només|adv|només|only|
                sempre|adv|sempre|always|
                mai|adv|mai|never / ever|neg
                avui|adv|avui|today|
                ahir|adv|ahir|yesterday|
                demà|adv|demà|tomorrow|
                ara|adv|ara|now|
                aquí|adv|aquí|here|
                allà|adv|allà|there|
                on|adv|on|where|
                aviat|adv|aviat|soon / early|
                gaire|adv|gaire|much (neg/Q)|
                força|adv|força|quite / plenty|
                massa|adv|massa|too much|
                gens|adv|gens|not at all|
                dos|num|dos|two (m.)|m
                dues|num|dos|two (f.)|f
                tres|num|tres|three|
                quatre|num|quatre|four|
                cinc|num|cinc|five|
                deu|num|deu|ten / must|
                vint-i-cinc|num|vint-i-cinc|twenty-five|
                oi|intj|oi|right? / isn’t it?|coll
                apa|intj|apa|come on! / off we go!|coll
                vale|intj|vale|okay / got it (chat)|coll
                genial|adj|genial|awesome / great|coll
                merci|intj|merci|thanks! (chat)|coll
                vinga|intj|vinga|come on! / let’s go!|coll
                ostres|intj|ostres|whoa! / gosh!|coll
                guai|adj|guai|cool / awesome (slang)|slang
                adéu|intj|adéu|goodbye!|coll
                sisplau|intj|si us plau|please (chat)|chat
                """
            )
            .associate { p -> p[0] to CaClosedSpec(p[1], p[2], p[3], p.getOrElse(4) { "" }) }

    fun foldCa(s: String): String {
        val t =
            s.lowercase(Locale.ROOT)
                .trim()
                .replace('’', '\'')
                .replace("l·l", "ll")
                .replace("ŀl", "ll")
                .replace("·", "")
        return V2GrammarPackEngine.stripNonSpacingMarks(t)
    }

    fun humanCaFeats(feats: String): CaFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NFIN" in parts)
            return CaFeatResult(mapOf("form" to "inf"), listOf("ca:form:NFIN"), "infinitive")
        if ("V.CVB" in parts)
            return CaFeatResult(mapOf("form" to "gerund"), listOf("ca:form:GER"), "gerund")
        if ("V.PTCP" in parts) {
            f["form"] = "ptcp"
            if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
            if ("PL" in parts) f["num"] = "pl"
            return CaFeatResult(f, listOf("ca:form:PTCP"), "past participle")
        }
        applyCaMoodTenseAgr(parts, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(perNum, f["gen"].orEmpty(), f["tense"].orEmpty(), f["mood"].orEmpty())
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return CaFeatResult(f, cards, lbl)
    }

    private fun applyCaMoodTenseAgr(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        when {
            "SBJV" in parts -> {
                f["mood"] = "subj"
                cards += "ca:mood:SBJV"
            }
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "ca:mood:IMP"
            }
            "COND" in parts -> {
                f["mood"] = "cond"
                cards += "ca:mood:COND"
            }
        }
        when {
            "PST" in parts && "IPFV" in parts -> {
                f["tense"] = "impf"
                cards += "ca:tense:IPFV"
            }
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "ca:tense:PERIPH_PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "ca:tense:FUT"
            }
            "PRS" in parts && f["mood"] !in setOf("subj", "imp", "cond") -> {
                f["tense"] = "pres"
                cards += "ca:tense:PRS"
            }
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
    }

    fun detectConstructions(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        val seen = HashSet<String>()
        fun addCon(ctype: String, slbl: String, lbl: String, surf: String, expl: String) {
            if (seen.add(ctype)) out += ClauseBracket(ctype, slbl, lbl, surf, expl)
        }
        for ((idx, t) in wToks.withIndex()) {
            val p = t.primary
            val low = t.raw.lowercase(Locale.ROOT).replace('’', '\'')
            if (p?.pos == "aux" && p.lemma == "anar" && idx + 1 < wToks.size) {
                addCon(
                    "periphrastic_past",
                    "vaig + inf",
                    "Periphrastic PAST tense (vaig + infinitive = preterite!)",
                    "${t.raw} ${wToks[idx + 1].raw}",
                    "In Catalan, vaig/vas/va/vam/vau/van + infinitive is the everyday completed PAST tense — NEVER future!",
                )
            }
            if (p?.features?.get("clitic") == "enclitic") {
                addCon(
                    "enclitic_pronoms_febles",
                    "pron. febles",
                    "Enclitic pronoms febles combo",
                    t.raw,
                    "Catalan attaches weak pronouns after imperatives, infinitives, and gerunds with hyphens or apostrophes.",
                )
            }
            if (idx + 1 < wToks.size && p?.pos == "pron" && wToks[idx + 1].primary?.pos == "pron") {
                val nextLow = wToks[idx + 1].raw.lowercase(Locale.ROOT).replace('’', '\'')
                if (
                    low.endsWith("'") ||
                        nextLow.startsWith("'") ||
                        nextLow in setOf("ho", "hi", "en")
                ) {
                    addCon(
                        "clitic_combo",
                        "m’ho / l’hi",
                        "Combined pronoms febles cluster",
                        "${t.raw}${wToks[idx + 1].raw}",
                        "Two Catalan weak pronouns fused tightly before the verb (e.g. m’ho, l’hi, te’n, n’hi).",
                    )
                }
            }
            if ("l·l" in low || "ŀl" in low) {
                addCon(
                    "geminated_l",
                    "l·l",
                    "Geminated L (ela geminada)",
                    t.raw,
                    "The interpunct l·l marks a double [ll] sound, distinct from palatal ll.",
                )
            }
        }
        return out
    }
}
