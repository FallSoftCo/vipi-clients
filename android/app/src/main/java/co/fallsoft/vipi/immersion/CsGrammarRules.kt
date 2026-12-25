package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class CsBytSpec(
    val pos: String,
    val gloss: String,
    val features: Map<String, String>,
    val subpos: String,
)

internal data class CsClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
)

internal data class CsNounCaseRule(
    val suffix: String,
    val reps: List<String>,
    val label: String,
    val cardId: String,
)

internal data class CsFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object CsGrammarRules {
    val TOKEN_RE_CS =
        Regex(
            """[A-Za-zÁČĎÉĚÍŇÓŘŠŤÚŮÝŽáčďéěíňóřšťúůýž0-9]++(?:-[A-Za-zÁČĎÉĚÍŇÓŘŠŤÚŮÝŽáčďéěíňóřšťúůýž0-9]++)*+|[.,!?;:()\[\]"“”„‚«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„‚«»—–…]+$""")
    val LETTER_RE = Regex("""[A-Za-zÁČĎÉĚÍŇÓŘŠŤÚŮÝŽáčďéěíňóřšťúůýž]""")

    val WACKERNAGEL_SLOT: Set<String> =
        setOf(
            "jsem",
            "jsi",
            "jsme",
            "jste",
            "bych",
            "bys",
            "by",
            "bychom",
            "byste",
            "se",
            "si",
            "mi",
            "ti",
            "mu",
            "nam",
            "vam",
            "jim",
            "me",
            "te",
            "ho",
            "ji",
            "je",
            "to",
        )

    val PREP_CASES_CS: Map<String, String> =
        mapOf(
            "bez" to "genitive",
            "do" to "genitive",
            "od" to "genitive",
            "ode" to "genitive",
            "z" to "genitive",
            "ze" to "genitive",
            "u" to "genitive",
            "kolem" to "genitive",
            "vedle" to "genitive",
            "blízko" to "genitive",
            "během" to "genitive",
            "místo" to "genitive",
            "kromě" to "genitive",
            "k" to "dative",
            "ke" to "dative",
            "ku" to "dative",
            "proti" to "dative",
            "kvůli" to "dative",
            "díky" to "dative",
            "naproti" to "dative",
            "pro" to "accusative",
            "přes" to "accusative",
            "skrz" to "accusative",
            "v" to "locative (in) / acc (day)",
            "ve" to "locative (in) / acc (day)",
            "na" to "locative (on/at) / acc (onto/to)",
            "o" to "locative (about) / acc",
            "po" to "locative (after/along)",
            "při" to "locative (during/at)",
            "s" to "instrumental (with)",
            "se" to "instrumental (with)",
            "před" to "instrumental (in front of)",
            "za" to "instrumental (behind) / acc (for/in)",
            "pod" to "instrumental (under)",
            "nad" to "instrumental (above)",
            "mezi" to "instrumental (between)",
        )

    val BYT_FORMS_CS: Map<String, CsBytSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                jsem|aux|am / [1sg past aux]|per=1,num=sg,tense=pres|1sg pres/aux
                jsi|aux|are / [2sg past aux]|per=2,num=sg,tense=pres|2sg pres/aux
                je|aux|is|per=3,num=sg,tense=pres|3sg pres
                jsme|aux|are / [1pl past aux]|per=1,num=pl,tense=pres|1pl pres/aux
                jste|aux|are / [2pl past aux]|per=2,num=pl,tense=pres|2pl pres/aux
                jsou|aux|are|per=3,num=pl,tense=pres|3pl pres
                není|aux|is not|per=3,num=sg,tense=pres,neg=yes|3sg pres neg
                nejsem|aux|am not|per=1,num=sg,tense=pres,neg=yes|1sg pres neg
                nejsi|aux|are not|per=2,num=sg,tense=pres,neg=yes|2sg pres neg
                nejsme|aux|are not (we)|per=1,num=pl,tense=pres,neg=yes|1pl pres neg
                nejste|aux|are not (you)|per=2,num=pl,tense=pres,neg=yes|2pl pres neg
                nejsou|aux|are not (they)|per=3,num=pl,tense=pres,neg=yes|3pl pres neg
                byl|aux|was (m.)|tense=past,gen=m,num=sg|past m.sg
                byla|aux|was (f.)|tense=past,gen=f,num=sg|past f.sg
                bylo|aux|was (n.)|tense=past,gen=n,num=sg|past n.sg
                byli|aux|were (m.anim)|tense=past,num=pl|past m.pl
                byly|aux|were (f./m.inan)|tense=past,num=pl|past pl
                nebyl|aux|was not (m.)|tense=past,gen=m,num=sg,neg=yes|past m.sg neg
                nebyla|aux|was not (f.)|tense=past,gen=f,num=sg,neg=yes|past f.sg neg
                nebylo|aux|was not (n.)|tense=past,gen=n,num=sg,neg=yes|past n.sg neg
                nebyli|aux|were not|tense=past,num=pl,neg=yes|past pl neg
                budu|aux|will be / will|per=1,num=sg,tense=fut|1sg fut
                budeš|aux|will be / will|per=2,num=sg,tense=fut|2sg fut
                bude|aux|will be / will|per=3,num=sg,tense=fut|3sg fut
                budeme|aux|will be / will|per=1,num=pl,tense=fut|1pl fut
                budete|aux|will be / will|per=2,num=pl,tense=fut|2pl fut
                budou|aux|will be / will|per=3,num=pl,tense=fut|3pl fut
                nebudu|aux|won’t be / won’t|per=1,num=sg,tense=fut,neg=yes|1sg fut neg
                nebude|aux|won’t be / won’t|per=3,num=sg,tense=fut,neg=yes|3sg fut neg
                bych|aux|would (1sg)|per=1,num=sg,mood=cond|1sg cond
                bys|aux|would (2sg)|per=2,num=sg,mood=cond|2sg cond
                by|aux|would (3rd)|mood=cond|cond
                bychom|aux|would (1pl)|per=1,num=pl,mood=cond|1pl cond
                byste|aux|would (2pl)|per=2,num=pl,mood=cond|2pl cond
                seš|aux|you are (spoken)|per=2,num=sg,tense=pres,register=colloquial|2sg spoken
                být|aux|to be|form=inf|infinitive
                """
            )
            .associate { p ->
                p[0] to CsBytSpec(p[1], p[2], V2GrammarPackEngine.parseFeatMap(p[3]), p[4])
            }

    val CLOSED_EXACT_CS: Map<String, CsClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                v|prep|v|in / on|+loc/acc
                ve|prep|v|in / on|+loc/acc
                na|prep|na|on / at / to|+loc/acc
                do|prep|do|into / to|+gen
                z|prep|z|from / out of|+gen
                ze|prep|z|from / out of|+gen
                s|prep|s|with|+ins
                k|prep|k|toward / to|+dat
                ke|prep|k|toward / to|+dat
                ku|prep|k|toward / to|+dat
                o|prep|o|about / by|+loc/acc
                po|prep|po|after / along|+loc
                pro|prep|pro|for|+acc
                za|prep|za|behind / for / in|+ins/acc
                od|prep|od|from / since|+gen
                ode|prep|od|from / since|+gen
                u|prep|u|at / near / by|+gen
                bez|prep|bez|without|+gen
                před|prep|před|before / in front of|+ins/acc
                pod|prep|pod|under|+ins/acc
                nad|prep|nad|above / over|+ins/acc
                mezi|prep|mezi|between / among|+ins/acc
                přes|prep|přes|across / over / via|+acc
                při|prep|při|during / at|+loc
                proti|prep|proti|against|+dat
                kvůli|prep|kvůli|because of|+dat
                kolem|prep|kolem|around / past|+gen
                vedle|prep|vedle|next to|+gen
                během|prep|během|during|+gen
                podle|prep|podle|according to|+gen
                a|conj|a|and|
                i|conj|i|and also / even|
                ale|conj|ale|but|
                nebo|conj|nebo|or|
                ani|conj|ani|neither / not even|
                však|conj|však|however|
                že|conj_sub|že|that|
                když|conj_sub|když|when / if|
                protože|conj_sub|protože|because|
                pokud|conj_sub|pokud|if / as long as|
                jestli|conj_sub|jestli|if / whether|
                než|conj_sub|než|than / before|
                jako|conj_sub|jako|as / like|
                zatímco|conj_sub|zatímco|while / whereas|
                přestože|conj_sub|přestože|although|
                ačkoli|conj_sub|ačkoli|although|
                aby|conj_sub|aby|so that / in order to|cond
                abych|conj_sub|aby|so that I|1sg
                abys|conj_sub|aby|so that you|2sg
                abychom|conj_sub|aby|so that we|1pl
                abyste|conj_sub|aby|so that you (pl)|2pl
                kdyby|conj_sub|kdyby|if (would)|cond
                kdybych|conj_sub|kdyby|if I would|1sg
                kdybys|conj_sub|kdyby|if you would|2sg
                já|pron|já|I|1sg
                on|pron|on|he|3sg m
                ona|pron|on|she|3sg f
                ono|pron|on|it|3sg n
                my|pron|já|we|1pl
                vy|pron|ty|you (formal/pl.)|2pl
                oni|pron|on|they (m.anim)|3pl
                ony|pron|on|they (f./inan)|3pl
                mi|pron|já|to me (clitic)|1sg dat
                mně|pron|já|to me|1sg dat/loc
                mě|pron|já|me|1sg acc/gen
                mnou|pron|já|with me|1sg ins
                tě|pron|ty|you (clitic)|2sg acc
                tobě|pron|ty|to you|2sg dat/loc
                tebe|pron|ty|you (acc/gen)|2sg
                mu|pron|on|to him/it (clitic)|3sg dat
                ho|pron|on|him/it (clitic)|3sg acc
                jej|pron|on|him/it|3sg acc
                jeho|det|jeho|his / its|poss
                jí|pron|on|to her / her|3sg f
                ji|pron|on|her (acc)|3sg f.acc
                její|det|její|her (poss.)|poss
                jejich|det|jejich|their|poss
                něj|pron|on|him (after prep)|3sg m
                něho|pron|on|him (after prep)|3sg m
                ni|pron|on|her (after prep)|3sg f.acc
                ní|pron|on|her (after prep)|3sg f
                nám|pron|já|to us|1pl dat
                nás|pron|já|us|1pl acc/gen
                vám|pron|ty|to you (pl/pol)|2pl dat
                vás|pron|ty|you (pl/pol)|2pl acc/gen
                jim|pron|on|to them|3pl dat
                jich|pron|on|of them|3pl gen
                si|pron|se|for oneself (dat.)|refl dat
                co|pron|co|what|interrog
                kdo|pron|kdo|who|interrog
                nic|pron|nic|nothing|neg
                nikdo|pron|nikdo|nobody|neg
                něco|pron|něco|something|indef
                někdo|pron|někdo|someone|indef
                všechno|det|všechen|everything / all|n
                všichni|det|všechen|everyone / all|pl
                ten|det|ten|that / this (m.)|m
                ta|det|ten|that / this (f.)|f
                to|det|ten|that / it (n.)|n
                ti|pron|ty|to you / those|dat
                ty|pron|ty|you / those|2sg
                tom|det|ten|that (loc.)|loc
                toho|det|ten|that (gen/acc)|gen
                tomu|det|ten|that (dat.)|dat
                tím|det|ten|with/by that|ins
                té|det|ten|that (f.gen/dat/loc)|f
                tu|adv|tu|here / that (f.acc)|
                tento|det|tento|this (m.)|m
                tato|det|tento|this (f.)|f
                toto|det|tento|this (n.)|n
                tohoto|det|tento|this (gen/acc)|gen
                této|det|tento|this (f.)|f
                těchto|det|tento|these (gen/loc)|pl
                tomuto|det|tento|this (dat.)|dat
                tímto|det|tento|with this (ins.)|ins
                tuto|det|tento|this (f.acc)|f.acc
                těmito|det|tento|with these|ins pl
                každý|det|každý|every / each (m.)|m
                každá|det|každý|every (f.)|f
                každé|det|každý|every (n.)|n
                každého|det|každý|every (gen)|gen
                let|noun|rok|years (gen. pl.)|gen pl
                letech|noun|rok|years (loc. pl.)|loc pl
                letům|noun|rok|years (dat. pl.)|dat pl
                lety|noun|rok|years (ins. pl.)|ins pl
                třeba|adv|třeba|for example / maybe / needed|
                až|part|až|until / even / up to|
                tedy|conj|tedy|so / therefore / that is|
                nejlépe|adv|dobře|best|sprl
                nejvíc|adv|více|most|sprl
                nejvíce|adv|více|most|sprl
                největší|adj|velký|biggest / greatest|sprl
                největším|adj|velký|biggest (dat/ins)|sprl
                nejlepší|adj|dobrý|best|sprl
                nejlepších|adj|dobrý|best (gen/loc pl)|sprl
                mám|verb|mít|I have|1sg pres
                máš|verb|mít|you have|2sg pres
                má|verb|mít|has|3sg pres
                máme|verb|mít|we have|1pl pres
                máte|verb|mít|you have (pl/pol)|2pl pres
                mají|verb|mít|they have|3pl pres
                měl|verb|mít|had (m.)|past m
                měla|verb|mít|had (f.)|past f
                mělo|verb|mít|had (n.)|past n
                měli|verb|mít|had (pl.)|past pl
                který|det|který|which / who (m.)|rel
                která|det|který|which / who (f.)|rel
                které|det|který|which / who|rel
                kteří|det|který|who (m.pl)|rel
                kterých|det|který|which (gen/loc pl)|rel
                kterým|det|který|which (dat/ins)|rel
                můj|det|můj|my (m.)|m
                moje|det|můj|my|f/n/pl
                tvůj|det|tvůj|your (m.)|m
                tvoje|det|tvůj|your|
                náš|det|náš|our (m.)|m
                naše|det|náš|our|
                váš|det|váš|your (pl/pol)|m
                vaše|det|váš|your (pl/pol)|
                svůj|det|svůj|one’s own (m.)|refl
                svou|det|svůj|one’s own (f.acc)|refl
                své|det|svůj|one’s own|refl
                svých|det|svůj|one’s own (pl)|refl
                jeden|num|jeden|one (m.)|m
                jedna|num|jeden|one (f.)|f
                jedno|num|jeden|one (n.)|n
                dva|num|dva|two (m.)|m
                dvě|num|dva|two (f./n.)|f/n
                tři|num|tři|three|
                čtyři|num|čtyři|four|
                pět|num|pět|five|
                ne|part|ne|no / not|neg
                ano|part|ano|yes|
                jo|part|jo|yeah (spoken)|coll
                jen|part|jen|only / just|
                už|adv|už|already / anymore|
                ještě|adv|ještě|still / yet / more|
                také|adv|také|also / too|
                taky|adv|taky|also / too (spoken)|coll
                tak|adv|tak|so / thus|
                tam|adv|tam|there|
                tady|adv|tady|here|
                dnes|adv|dnes|today|
                včera|adv|včera|yesterday|
                zítra|adv|zítra|tomorrow|
                teď|adv|teď|now|
                pak|adv|pak|then / afterwards|
                velmi|adv|velmi|very|
                moc|adv|moc|very / too much|
                víc|adv|více|more|comp
                více|adv|více|more|comp
                proč|adv|proč|why|
                kde|adv|kde|where|
                kam|adv|kam|where to|
                kdy|adv|kdy|when|
                jak|adv|jak|how|
                asi|part|asi|probably / about|
                snad|part|snad|hopefully / maybe|
                prý|part|prý|supposedly|
                prej|part|prý|supposedly (spoken)|coll
                prostě|part|prostě|just / simply|coll
                fakt|part|fakt|really / seriously|coll
                jasně|adv|jasně|sure / clearly|coll
                hele|intj|hele|hey / look (spoken)|coll
                ahoj|intj|ahoj|hi / bye|
                čau|intj|čau|hi / bye (casual)|coll
                díky|intj|díky|thanks!|coll
                prosím|intj|prosit|please / you’re welcome|
                půjde|verb|jít|will go|3sg fut
                půjdu|verb|jít|I will go|1sg fut
                půjdeš|verb|jít|you will go|2sg fut
                půjdeme|verb|jít|we will go|1pl fut
                pojedu|verb|jet|I will go (vehicle)|1sg fut
                pojede|verb|jet|will go (vehicle)|3sg fut
                """
            )
            .associate { p -> p[0] to CsClosedSpec(p[1], p[2], p[3], p.getOrElse(4) { "" }) }

    val OBECNA_MAP_CS: Map<String, Pair<String, String>> =
        mapOf(
            "dobrej" to ("dobrý" to "obecná čeština -ý → -ej"),
            "velkej" to ("velký" to "obecná čeština -ý → -ej"),
            "malej" to ("malý" to "obecná čeština -ý → -ej"),
            "novej" to ("nový" to "obecná čeština -ý → -ej"),
            "hezkej" to ("hezký" to "obecná čeština -ý → -ej"),
            "starej" to ("starý" to "obecná čeština -ý → -ej"),
            "vokno" to ("okno" to "obecná čeština prothetic v- before o-"),
            "von" to ("on" to "obecná čeština prothetic v- before o-"),
            "vona" to ("ona" to "obecná čeština prothetic v- before o-"),
        )

    val VOCATIVE_HINTS_CS: Map<String, Pair<String, String>> =
        mapOf(
            "pane" to ("pán" to "sir / Mr."),
            "petře" to ("Petr" to "Petr"),
            "honzo" to ("Honza" to "Honza"),
            "doktore" to ("doktor" to "doctor"),
            "příteli" to ("přítel" to "friend"),
            "kamaráde" to ("kamarád" to "friend"),
            "evo" to ("Eva" to "Eva"),
            "jano" to ("Jana" to "Jana"),
            "maminko" to ("maminka" to "mom"),
            "tati" to ("táta" to "dad"),
            "jane" to ("Jan" to "Jan"),
            "martine" to ("Martin" to "Martin"),
        )

    val ADJ_SUFFIXES_CS: List<Triple<String, String, String>> =
        listOf(
            Triple("ého", "gen/acc m/n", "cs:case:GEN"),
            Triple("ému", "dat m/n", "cs:case:DAT"),
            Triple("ými", "ins pl", "cs:case:INS"),
            Triple("ých", "gen/loc pl", "cs:case:GEN"),
            Triple("ým", "dat/ins", "cs:case:INS"),
            Triple("ou", "acc/ins f", "cs:case:ACC"),
            Triple("ej", "m.sg (obecná)", "cs:reg:obecna"),
            Triple("é", "f/n/pl", "cs:pos:adj"),
            Triple("á", "f.sg", "cs:pos:adj"),
            Triple("í", "pl/soft", "cs:pos:adj"),
        )

    val NOUN_CASE_FALLBACKS_CS: List<CsNounCaseRule> =
        listOf(
            CsNounCaseRule("em", listOf("", "e", "o"), "ins sg", "cs:case:INS"),
            CsNounCaseRule("ovi", listOf("", "a"), "dat/loc m.anim", "cs:case:DAT"),
            CsNounCaseRule("ům", listOf("", "o", "a"), "dat pl", "cs:case:DAT"),
            CsNounCaseRule("ech", listOf("", "o", "a"), "loc pl", "cs:case:LOC"),
            CsNounCaseRule("ách", listOf("a", ""), "loc pl", "cs:case:LOC"),
            CsNounCaseRule("ami", listOf("a", ""), "ins pl", "cs:case:INS"),
            CsNounCaseRule("emi", listOf("e", ""), "ins pl", "cs:case:INS"),
            CsNounCaseRule("ou", listOf("a", ""), "ins f.sg", "cs:case:INS"),
            CsNounCaseRule("ze", listOf("ha"), "loc/dat (h→z)", "cs:case:LOC"),
            CsNounCaseRule("ce", listOf("ka"), "loc/dat (k→c)", "cs:case:LOC"),
            CsNounCaseRule("ře", listOf("r", "ra"), "loc/voc (r→ř)", "cs:case:LOC"),
            CsNounCaseRule("u", listOf("a", "", "o"), "acc/gen/dat", "cs:case:ACC"),
            CsNounCaseRule("y", listOf("a", "", "o"), "gen/pl", "cs:case:GEN"),
            CsNounCaseRule("a", listOf("", "o"), "gen/acc", "cs:case:GEN"),
            CsNounCaseRule("e", listOf("a", "", "o"), "loc/voc/pl", "cs:case:LOC"),
            CsNounCaseRule("ě", listOf("a", "", "o"), "loc/dat", "cs:case:LOC"),
            CsNounCaseRule("i", listOf("", "e", "a"), "loc/dat/pl", "cs:case:LOC"),
            CsNounCaseRule("í", listOf("", "e", "a"), "gen/loc/ins", "cs:case:GEN"),
            CsNounCaseRule("ů", listOf("", "o"), "gen pl", "cs:case:GEN"),
        )

    private val CASE_MAP =
        listOf(
            Triple("NOM", "nom", "cs:case:NOM"),
            Triple("GEN", "gen", "cs:case:GEN"),
            Triple("DAT", "dat", "cs:case:DAT"),
            Triple("ACC", "acc", "cs:case:ACC"),
            Triple("VOC", "voc", "cs:case:VOC"),
            Triple("ESS", "loc", "cs:case:LOC"),
            Triple("INS", "ins", "cs:case:INS"),
        )

    fun foldCs(s: String): String =
        V2GrammarPackEngine.stripNonSpacingMarks(s.lowercase(Locale.ROOT).trim().replace('’', '\''))

    fun humanCsFeats(feats: String, aspect: String = ""): CsFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NFIN" in parts) {
            cards += "cs:form:NFIN"
            if (aspect == "pfv") cards += "cs:asp:PFV"
            else if (aspect == "impf") cards += "cs:asp:IPFV"
            f["form"] = "inf"
            if (aspect.isNotEmpty()) f["asp"] = aspect
            return CsFeatResult(f, cards, "inf. $aspect".trim())
        }
        for ((um, out, cid) in CASE_MAP) {
            if (um in parts) {
                f["case"] = out
                cards += cid
                break
            }
        }
        applyVerbAndAgrFeats(parts, aspect, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(
                    f["case"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                    f["tense"].orEmpty(),
                    f["mood"].orEmpty(),
                    f["asp"].orEmpty(),
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return CsFeatResult(f, cards, lbl)
    }

    private fun applyVerbAndAgrFeats(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "cs:mood:IMP"
        } else if ("COND" in parts) {
            f["mood"] = "cond"
            cards += "cs:mood:COND"
        }
        when {
            "V.PTCP" in parts || "PST" in parts ->
                if ("PASS" in parts) {
                    f["form"] = "pass.ptcp"
                    cards += "cs:form:PTCP"
                } else {
                    f["tense"] = "past"
                    cards += "cs:tense:PST"
                }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "cs:tense:FUT"
            }
            "PRS" in parts ->
                if (aspect == "pfv") {
                    f["tense"] = "fut"
                    cards += "cs:tense:FUT"
                } else {
                    f["tense"] = "pres"
                    cards += "cs:tense:PRS"
                }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cards += "cs:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cards += "cs:asp:IPFV"
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        when {
            "MASC" in parts -> f["gen"] = "m"
            "FEM" in parts -> f["gen"] = "f"
            "NEUT" in parts -> f["gen"] = "n"
        }
    }

    fun detectConstructions(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        val seen = HashSet<String>()
        fun addCon(ctype: String, slbl: String, lbl: String, surf: String, expl: String) {
            if (seen.add(ctype)) out += ClauseBracket(ctype, slbl, lbl, surf, expl)
        }
        var i = 0
        while (i < wToks.size) {
            if (isWackernagel(wToks[i])) {
                var j = i + 1
                while (j < wToks.size && isWackernagel(wToks[j])) j++
                if (j - i >= 2) {
                    val cluster = wToks.subList(i, j).joinToString(" ") { it.raw }
                    addCon(
                        "wackernagel_clitics",
                        "2P clitics",
                        "Wackernagel 2nd-position clitic cluster",
                        cluster,
                        "Czech clitics “$cluster” lock into clause slot 2 in strict order: aux/cond → se/si → dative → accusative.",
                    )
                }
                i = j
            } else {
                i++
            }
        }
        val hasNegWord = wToks.any { foldCs(it.raw) in NEG_CONCORD_WORDS }
        for ((idx, t) in wToks.withIndex()) {
            val p = t.primary ?: continue
            val low = t.raw.lowercase(Locale.ROOT)
            if (p.features["neg"] == "yes") {
                addCon(
                    "negation_ne",
                    "ne- neg",
                    "Prefixed verb negation (ne-)" + if (hasNegWord) " + negative concord" else "",
                    t.raw,
                    "Czech prefixes ne- directly onto the verb (není for 3sg být) and requires negative concord.",
                )
            }
            if (
                p.lemma == "být" &&
                    p.features["tense"] == "fut" &&
                    idx + 1 < wToks.size &&
                    wToks[idx + 1].primary?.pos == "verb"
            ) {
                addCon(
                    "future_impf",
                    "budu + inf",
                    "Imperfective compound future (budu + inf.)",
                    "${t.raw} ${wToks[idx + 1].raw}",
                    "Uses budu/budeš/bude + imperfective infinitive (never with perfective verbs!).",
                )
            }
            val prepGov = PREP_CASES_CS[low]
            if (p.pos == "prep" && prepGov != null && idx + 1 < wToks.size) {
                addCon(
                    "prep_case",
                    "+${prepGov.take(3)}",
                    "Preposition ${t.raw} + $prepGov",
                    "${t.raw} ${wToks[idx + 1].raw}",
                    "“${t.raw}” governs the $prepGov case.",
                )
            }
        }
        return out
    }

    private fun isWackernagel(t: UniversalToken): Boolean {
        val pos = t.primary?.pos
        return foldCs(t.raw) in WACKERNAGEL_SLOT && (pos == "aux" || pos == "pron")
    }

    private val NEG_CONCORD_WORDS =
        setOf("nikdo", "nic", "nikdy", "nikde", "zadny", "zadna", "zadne")
}
