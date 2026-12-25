package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class BsClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class BsFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal data class BsFallbackRule(
    val suffix: String,
    val features: Map<String, String>,
    val label: String,
)

/**
 * Static Bosnian (`bs`) 7-case rules, 6-slot enclitic chain, ijekavian + preserved 'h' +
 * Orientalisms, Future I truncation, construction detectors, and UniMorph feature decoders.
 */
internal object BsGrammarRules {
    val TOKEN_RE_BS =
        Regex(
            """[A-Za-zČĆĐŠŽčćđšž]++(?:-[A-Za-zČĆĐŠŽčćđšž]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zČĆĐŠŽčćđšž]""")

    val BS_FUT_CLITICS: Set<String> = setOf("ću", "ćeš", "će", "ćemo", "ćete")

    val BS_MODALS: Set<String> =
        setOf(
            "htjeti",
            "moći",
            "morati",
            "trebati",
            "željeti",
            "voljeti",
            "smjeti",
            "početi",
            "prestati",
            "hoću",
            "hoćeš",
            "hoće",
            "hoćemo",
            "hoćete",
            "neću",
            "nećeš",
            "neće",
            "mogu",
            "možeš",
            "može",
            "možemo",
            "možete",
            "moram",
            "moraš",
            "mora",
            "moramo",
            "morate",
            "moraju",
            "želim",
            "želiš",
            "želi",
            "želimo",
            "želite",
            "žele",
            "trebam",
            "trebaš",
            "treba",
        )

    val BS_DISTINCT_WORDS: Set<String> =
        setOf(
            "kahva",
            "kahvu",
            "kahve",
            "kahvom",
            "kahvi",
            "lahko",
            "lahak",
            "lahka",
            "mehko",
            "mahala",
            "mahali",
            "mahalu",
            "mahale",
            "merhaba",
            "ćejf",
            "ćejfu",
            "ćejfa",
            "komšija",
            "komšije",
            "komšiju",
            "komšiji",
            "baš",
            "jaran",
            "jarane",
            "jarana",
            "hajde",
            "ba",
            "bolan",
            "bona",
            "čaršija",
            "čaršiji",
            "čaršiju",
            "sahat",
            "sedmica",
            "sedmice",
            "sedmicu",
            "hiljada",
            "tačno",
            "općina",
            "voz",
            "vozom",
            "vozdra",
            "sevdah",
            "rahatlokum",
            "burek",
            "ćevapi",
            "avlija",
            "pendžer",
            "šta",
        )

    val BS_IJE_WORDS: Set<String> =
        setOf(
            "mlijeko",
            "mlijeka",
            "vrijeme",
            "vremena",
            "vremenu",
            "dijete",
            "djeteta",
            "djeca",
            "lijep",
            "lijepa",
            "lijepo",
            "lijepi",
            "lijepu",
            "lijepog",
            "lijepoj",
            "uvijek",
            "bijel",
            "bijela",
            "bijelo",
            "rijeka",
            "rijeci",
            "svijet",
            "svijeta",
            "riječ",
            "riječi",
            "gdje",
            "čovjek",
            "čovjeka",
            "pjesma",
            "mjesto",
            "mjestu",
            "htjeti",
            "vidjeti",
            "željeti",
            "voljeti",
            "razumjeti",
            "živjeti",
            "vjerovati",
            "djevojka",
            "dječak",
            "nedjelja",
            "ponedjeljak",
            "srijeda",
            "ljeto",
            "vjetar",
            "ovdje",
            "negdje",
            "nigdje",
            "poslije",
            "prije",
            "vijest",
            "vijesti",
        )

    private val PREP_OBJ_POS = setOf("noun", "pron", "adj", "propn")
    private val CASE_CODES = listOf("NOM", "GEN", "DAT", "ACC", "VOC", "LOC", "ESS", "INS")

    val BS_CLITIC_SLOTS: Map<String, Pair<Int, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                li|1|Q particle
                sam|2|aux 1sg
                si|2|aux 2sg
                smo|2|aux 1pl
                ste|2|aux 2pl
                su|2|aux 3pl
                ću|2|fut 1sg
                ćeš|2|fut 2sg
                će|2|fut 3sg/pl
                ćemo|2|fut 1pl
                ćete|2|fut 2pl
                bih|2|cond 1sg
                bi|2|cond 2/3
                bismo|2|cond 1pl
                biste|2|cond 2pl
                mi|3|dat 1sg
                ti|3|dat 2sg
                mu|3|dat 3m/n
                joj|3|dat 3f
                nam|3|dat 1pl
                vam|3|dat 2pl
                im|3|dat 3pl
                me|4|acc 1sg
                te|4|acc 2sg
                ga|4|acc 3m/n
                ju|4|acc 3f
                nas|4|acc 1pl
                vas|4|acc 2pl
                ih|4|acc 3pl
                se|5|refl
                je|6|aux 3sg / acc 3f
                """
            )
            .associate { p -> p[0] to (p[1].toInt() to p[2]) }

    val BS_PREP_CASES: Map<String, Pair<String, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                u|loc (place) / acc (motion)|in / into
                na|loc (place) / acc (motion)|on / to / at
                iz|gen|from / out of
                od|gen|from / since / than
                do|gen|to / until
                bez|gen|without
                kod|gen|at (someone’s)
                zbog|gen|because of
                između|gen|between
                poslije|gen|after
                prije|gen|before
                oko|gen|around
                blizu|gen|near
                k|dat|toward
                ka|dat|toward
                prema|dat|toward
                za|acc (for) / ins (behind)|for / behind
                kroz|acc|through
                o|loc|about
                po|loc / acc|along / by
                pri|loc|at / near
                s|ins (with) / gen (off)|with
                sa|ins (with) / gen (off)|with
                pod|ins / acc|under
                nad|ins / acc|above
                pred|ins / acc|before
                """
            )
            .associate { p -> p[0] to (p[1] to p[2]) }

    val CLOSED_EXACT_BS: Map<String, BsClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                sam|aux|biti|am / past aux|tense=pres,per=1,num=sg|bs:clitic:cluster,bs:tense:PRS
                si|aux|biti|are (2sg)|tense=pres,per=2,num=sg|bs:clitic:cluster,bs:tense:PRS
                je|aux|biti|is / aux 3sg|tense=pres,per=3,num=sg|bs:clitic:cluster,bs:tense:PRS
                smo|aux|biti|are (1pl)|tense=pres,per=1,num=pl|bs:clitic:cluster,bs:tense:PRS
                ste|aux|biti|are (2pl/Vi)|tense=pres,per=2,num=pl|bs:clitic:cluster,bs:tense:PRS
                su|aux|biti|are (3pl)|tense=pres,per=3,num=pl|bs:clitic:cluster,bs:tense:PRS
                jesam|aux|biti|am (stressed)|tense=pres,per=1,num=sg|bs:tense:PRS
                jesi|aux|biti|are (stressed 2sg)|tense=pres,per=2,num=sg|bs:tense:PRS
                jest|aux|biti|is (stressed)|tense=pres,per=3,num=sg|bs:tense:PRS
                jeste|aux|biti|are (stressed 2pl)|tense=pres,per=2,num=pl|bs:tense:PRS
                nisam|aux|biti|am not|tense=pres,per=1,num=sg,polarity=neg|bs:neg:core
                nisi|aux|biti|are not (2sg)|tense=pres,per=2,num=sg,polarity=neg|bs:neg:core
                nije|aux|biti|is not|tense=pres,per=3,num=sg,polarity=neg|bs:neg:core
                nismo|aux|biti|are not (1pl)|tense=pres,per=1,num=pl,polarity=neg|bs:neg:core
                niste|aux|biti|are not (2pl)|tense=pres,per=2,num=pl,polarity=neg|bs:neg:core
                nisu|aux|biti|are not (3pl)|tense=pres,per=3,num=pl,polarity=neg|bs:neg:core
                biti|aux|biti|to be|form=inf|bs:form:NFIN
                bio|aux|biti|was (m.)|tense=past,gen=m,num=sg|bs:tense:PST
                bila|aux|biti|was (f.)|tense=past,gen=f,num=sg|bs:tense:PST
                bilo|aux|biti|was (n.)|tense=past,gen=n,num=sg|bs:tense:PST
                bili|aux|biti|were (m.pl.)|tense=past,num=pl|bs:tense:PST
                budeš|aux|biti|be (2sg fut II)|tense=pres,per=2,num=sg|bs:tense:FUT
                bude|aux|biti|be (3sg fut II)|tense=pres,per=3,num=sg|bs:tense:FUT
                bih|aux|biti|would (1sg)|mood=cond,per=1,num=sg|bs:mood:COND,bs:clitic:cluster
                bi|aux|biti|would (2/3)|mood=cond|bs:mood:COND,bs:clitic:cluster
                bismo|aux|biti|would (1pl)|mood=cond,per=1,num=pl|bs:mood:COND,bs:clitic:cluster
                biste|aux|biti|would (2pl/Vi)|mood=cond,per=2,num=pl|bs:mood:COND,bs:clitic:cluster
                ću|aux|htjeti|will (1sg)|tense=fut,per=1,num=sg|bs:tense:FUT,bs:clitic:cluster
                ćeš|aux|htjeti|will (2sg)|tense=fut,per=2,num=sg|bs:tense:FUT,bs:clitic:cluster
                će|aux|htjeti|will (3sg/pl)|tense=fut,per=3|bs:tense:FUT,bs:clitic:cluster
                ćemo|aux|htjeti|will (1pl)|tense=fut,per=1,num=pl|bs:tense:FUT,bs:clitic:cluster
                ćete|aux|htjeti|will (2pl)|tense=fut,per=2,num=pl|bs:tense:FUT,bs:clitic:cluster
                neću|aux|htjeti|won’t / don’t want|tense=fut,per=1,num=sg,polarity=neg|bs:neg:core,bs:tense:FUT
                neće|aux|htjeti|won’t (3)|tense=fut,per=3,polarity=neg|bs:neg:core,bs:tense:FUT
                hoću|aux|htjeti|want / will (1sg)|tense=pres,per=1,num=sg|bs:tense:PRS
                hoćeš|aux|htjeti|want (2sg)|tense=pres,per=2,num=sg|bs:tense:PRS
                hoće|aux|htjeti|want (3sg)|tense=pres,per=3,num=sg|bs:tense:PRS
                se|pron|sebe|self / each other|case=acc,refl=yes|bs:clitic:cluster,bs:pron:core
                ja|pron|ja|I|case=nom,per=1,num=sg|bs:pron:core,bs:case:NOM
                ti|pron|ti|you (sg.) / to you|per=2,num=sg|bs:pron:core
                on|pron|on|he|case=nom,per=3,num=sg,gen=m|bs:pron:core,bs:case:NOM
                ona|pron|on|she|case=nom,per=3,num=sg,gen=f|bs:pron:core,bs:case:NOM
                ono|pron|on|it|case=nom,per=3,num=sg,gen=n|bs:pron:core,bs:case:NOM
                mi|pron|mi|we / to me|per=1|bs:clitic:cluster,bs:pron:core
                vi|pron|vi|you (pl./polite Vi)|case=nom,per=2,num=pl|bs:pron:core,bs:case:NOM
                oni|pron|on|they (m.)|case=nom,per=3,num=pl|bs:pron:core,bs:case:NOM
                me|pron|ja|me (acc.)|case=acc,per=1,num=sg|bs:clitic:cluster,bs:case:ACC
                mene|pron|ja|me (gen./acc.)|case=gen,per=1,num=sg|bs:pron:core,bs:case:GEN
                meni|pron|ja|to me (dat.)|case=dat,per=1,num=sg|bs:pron:core,bs:case:DAT
                te|pron|ti|you (acc.)|case=acc,per=2,num=sg|bs:clitic:cluster,bs:case:ACC
                tebe|pron|ti|you (gen./acc.)|case=gen,per=2,num=sg|bs:pron:core,bs:case:GEN
                tebi|pron|ti|to you (dat.)|case=dat,per=2,num=sg|bs:pron:core,bs:case:DAT
                ga|pron|on|him / it (acc.)|case=acc,per=3,num=sg|bs:clitic:cluster,bs:case:ACC
                mu|pron|on|to him / it (dat.)|case=dat,per=3,num=sg|bs:clitic:cluster,bs:case:DAT
                ju|pron|on|her (acc. before je)|case=acc,per=3,num=sg,gen=f|bs:clitic:cluster,bs:case:ACC
                joj|pron|on|to her (dat.)|case=dat,per=3,num=sg,gen=f|bs:clitic:cluster,bs:case:DAT
                nas|pron|mi|us (acc.)|case=acc,per=1,num=pl|bs:clitic:cluster,bs:case:ACC
                nam|pron|mi|to us (dat.)|case=dat,per=1,num=pl|bs:clitic:cluster,bs:case:DAT
                vas|pron|vi|you (pl./Vi acc.)|case=acc,per=2,num=pl|bs:clitic:cluster,bs:case:ACC
                vam|pron|vi|to you (pl./Vi dat.)|case=dat,per=2,num=pl|bs:clitic:cluster,bs:case:DAT
                ih|pron|on|them (acc.)|case=acc,per=3,num=pl|bs:clitic:cluster,bs:case:ACC
                im|pron|on|to them (dat.)|case=dat,per=3,num=pl|bs:clitic:cluster,bs:case:DAT
                šta|pron|šta|what (Bosnian!)||bs:pron:core,bs:lex:bosnian_h
                što|pron|što|what / that||bs:pron:core
                ko|pron|ko|who (Bosnian!)|case=nom|bs:pron:core
                čemu|pron|šta|what (loc./dat.)|case=loc|bs:case:LOC,bs:pron:core
                to|det|taj|this / that / it||bs:pron:core
                taj|det|taj|that (m.)|gen=m|bs:pron:core
                ta|det|taj|that (f.)|gen=f|bs:pron:core
                ovaj|det|ovaj|this (m.)|gen=m|bs:pron:core
                ova|det|ovaj|this (f.)|gen=f|bs:pron:core
                ovu|det|ovaj|this (f.acc)|case=acc,gen=f|bs:pron:core,bs:case:ACC
                ovo|det|ovaj|this (n.)|gen=n|bs:pron:core
                moj|det|moj|my|gen=m|bs:pron:core
                moja|det|moj|my (f.)|gen=f|bs:pron:core
                svaka|det|svaki|every (f.)|gen=f|bs:pron:core
                svaki|det|svaki|every (m.)|gen=m|bs:pron:core
                sve|pron|sav|all / everything||bs:pron:core
                svi|pron|sav|everyone / all|num=pl|bs:pron:core
                jednu|num|jedan|one (f.acc)|case=acc,gen=f|bs:case:ACC
                u|prep|u|in / into|gov_case=loc/acc|bs:prep:core
                na|prep|na|on / to / at|gov_case=loc/acc|bs:prep:core
                iz|prep|iz|from / out of|gov_case=gen|bs:prep:core
                od|prep|od|from / than|gov_case=gen|bs:prep:core
                do|prep|do|to / until|gov_case=gen|bs:prep:core
                bez|prep|bez|without|gov_case=gen|bs:prep:core
                kod|prep|kod|at (someone’s)|gov_case=gen|bs:prep:core
                zbog|prep|zbog|because of|gov_case=gen|bs:prep:core
                za|prep|za|for / behind|gov_case=acc/ins|bs:prep:core
                s|prep|s|with|gov_case=ins|bs:prep:core
                sa|prep|s|with|gov_case=ins|bs:prep:core
                o|prep|o|about|gov_case=loc|bs:prep:core
                po|prep|po|along / by|gov_case=loc/acc|bs:prep:core
                pri|prep|pri|at / near|gov_case=loc|bs:prep:core
                prije|prep|prije|before / ago|gov_case=gen|bs:prep:core
                poslije|prep|poslije|after|gov_case=gen|bs:prep:core
                i|conj|i|and||bs:conj:core
                a|conj|a|and / whereas||bs:conj:core
                ali|conj|ali|but||bs:conj:core
                ili|conj|ili|or||bs:conj:core
                da|conj_sub|da|that / to / yes||bs:conj:core,bs:syntax:da_inf
                jer|conj_sub|jer|because||bs:conj:core
                kad|conj_sub|kad|when||bs:conj:core
                kada|conj_sub|kada|when||bs:conj:core
                ako|conj_sub|ako|if||bs:conj:core
                dok|conj_sub|dok|while / until||bs:conj:core
                li|part|li|question particle|mood=int|bs:clitic:cluster
                ne|part|ne|not / no|polarity=neg|bs:neg:core
                nema|verb|nemati|there isn’t / lacks|tense=pres,per=3,num=sg,polarity=neg|bs:neg:core
                nemam|verb|nemati|I don’t have|tense=pres,per=1,num=sg,polarity=neg|bs:neg:core
                ima|verb|imati|has / there is|tense=pres,per=3,num=sg|bs:tense:PRS
                imam|verb|imati|I have|tense=pres,per=1,num=sg|bs:tense:PRS
                imaš|verb|imati|you have|tense=pres,per=2,num=sg|bs:tense:PRS
                kako|adv|kako|how / as||bs:pos:adv
                gdje|adv|gdje|where||bs:pos:adv
                ovdje|adv|ovdje|here||bs:pos:adv
                uvijek|adv|uvijek|always||bs:pos:adv
                danas|adv|danas|today||bs:pos:adv
                sutra|adv|sutra|tomorrow||bs:pos:adv
                jučer|adv|jučer|yesterday||bs:pos:adv
                sada|adv|sada|now||bs:pos:adv
                ujutro|adv|ujutro|in the morning||bs:pos:adv
                puno|adv|puno|a lot / much||bs:pos:adv
                dobro|adv|dobro|well / okay||bs:pos:adv
                lahko|adv|lahko|easily (Bosnian h!)||bs:lex:bosnian_h,bs:pos:adv
                tačno|adv|tačno|exactly||bs:pos:adv
                baš|adv|baš|really / totally!||bs:lex:bosnian_h,bs:pos:adv
                ba|part|ba|man / hey (Bosnian!)||bs:lex:bosnian_h,bs:pos:adv
                bolan|part|bolan|buddy / man (Bosnian!)||bs:lex:bosnian_h,bs:pos:adv
                bona|part|bona|girl / dear (Bosnian!)||bs:lex:bosnian_h,bs:pos:adv
                hajde|intj|hajde|come on! / let’s go!||bs:lex:bosnian_h,bs:pos:adv
                merhaba|intj|merhaba|hello! (Bosnian!)||bs:lex:bosnian_h,bs:pos:adv
                vozdra|intj|vozdra|hi / bye (Sarajevo!)||bs:lex:bosnian_h,bs:pos:adv
                hvala|intj|hvala|thank you||bs:pos:adv
                molim|verb|moliti|please / you’re welcome|tense=pres,per=1,num=sg|bs:tense:PRS
                super|adv|super|super / awesome!||bs:pos:adv
                kahva|noun|kahva|Bosnian coffee|case=nom,gen=f,num=sg|bs:lex:bosnian_h,bs:pos:noun
                kahvu|noun|kahva|Bosnian coffee (acc.)|case=acc,gen=f,num=sg|bs:lex:bosnian_h,bs:case:ACC
                ćejf|noun|ćejf|pure pleasure / mood|case=nom,gen=m,num=sg|bs:lex:bosnian_h,bs:pos:noun
                mahala|noun|mahala|neighborhood quarter|case=nom,gen=f,num=sg|bs:lex:bosnian_h,bs:pos:noun
                mahali|noun|mahala|neighborhood (loc.)|case=loc,gen=f,num=sg|bs:lex:bosnian_h,bs:case:LOC
                mahalu|noun|mahala|neighborhood (acc.)|case=acc,gen=f,num=sg|bs:lex:bosnian_h,bs:case:ACC
                komšija|noun|komšija|neighbor|case=nom,gen=m,num=sg|bs:lex:bosnian_h,bs:pos:noun
                komšije|noun|komšija|neighbors|num=pl|bs:lex:bosnian_h,bs:pos:noun
                jaran|noun|jaran|buddy / mate|case=nom,gen=m,num=sg|bs:lex:bosnian_h,bs:pos:noun
                čaršija|noun|čaršija|old bazaar / town center|case=nom,gen=f,num=sg|bs:lex:bosnian_h,bs:pos:noun
                """
            )
            .associate { p ->
                p[0] to
                    BsClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = if (p[5].isEmpty()) emptyList() else p[5].split(','),
                    )
            }

    val CASE_FALLBACK_BS: List<BsFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ima|case=dat,num=pl|dat/loc/ins.pl
                ama|case=dat,num=pl,gen=f|f.dat/loc/ins.pl
                oga|case=gen,num=sg|gen.sg
                og|case=gen,num=sg|gen.sg
                om|case=ins,num=sg|ins/loc.sg
                ih|case=gen,num=pl|gen.pl
                im|case=ins,num=sg|ins/dat
                oj|case=dat,gen=f,num=sg|f.dat/loc
                em|case=ins,num=sg|ins/loc
                u|case=loc,num=sg|loc/dat/acc
                a|case=gen,num=sg|gen/acc
                e|case=gen,num=sg|gen/voc/pl
                i|case=loc,num=sg|loc/nom.pl
                """
            )
            .map { p -> BsFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1]), p[2]) }

    fun foldBs(s: String): String =
        V2GrammarPackEngine.stripNonSpacingMarks(s.lowercase(Locale.ROOT).trim().replace("đ", "d"))

    fun isBosnianMarker(word: String): Boolean {
        val low = word.lowercase(Locale.ROOT)
        return low in BS_DISTINCT_WORDS || low in BS_IJE_WORDS || "ije" in low
    }

    fun humanBsFeats(feats: String, aspect: String = ""): BsFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NFIN" in parts) {
            f["form"] = "inf"
            cards += "bs:form:NFIN"
        }
        for (c in CASE_CODES) {
            if (c in parts) {
                val cc = if (c == "ESS") "LOC" else c
                f["case"] = cc.lowercase(Locale.ROOT)
                cards += "bs:case:$cc"
                break
            }
        }
        applyVerbAndAgrFeats(parts, aspect, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val verbTag =
            f["tense"].orEmpty().ifEmpty { f["mood"].orEmpty().ifEmpty { f["form"].orEmpty() } }
        val lbl =
            listOf(f["case"].orEmpty(), f["gen"].orEmpty(), perNum, verbTag, f["asp"].orEmpty())
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return BsFeatResult(f, cards, lbl)
    }

    private fun applyVerbAndAgrFeats(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "bs:mood:IMP"
        } else if ("COND" in parts) {
            f["mood"] = "cond"
            cards += "bs:mood:COND"
        }
        when {
            "PST" in parts || "V.PTCP" in parts -> {
                f["tense"] = "past"
                cards += "bs:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "bs:tense:FUT"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "bs:tense:PRS"
            }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cards += "bs:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cards += "bs:asp:IPFV"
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

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        detectEncliticClusters(tokens, wordIdxs, out)
        for ((k, wi) in wordIdxs.withIndex()) {
            detectTokenConstructions(tokens, wordIdxs, k, wi, out)
        }
        return out
    }

    private fun detectEncliticClusters(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        var i = 0
        while (i < wordIdxs.size) {
            if (tokens[wordIdxs[i]].raw.lowercase(Locale.ROOT) in BS_CLITIC_SLOTS) {
                var j = i
                val chain = mutableListOf<Int>()
                while (
                    j < wordIdxs.size &&
                        tokens[wordIdxs[j]].raw.lowercase(Locale.ROOT) in BS_CLITIC_SLOTS
                ) {
                    chain += wordIdxs[j]
                    j++
                }
                if (chain.size >= 2) {
                    val surf = chain.joinToString(" ") { tokens[it].raw }
                    val slots =
                        chain.joinToString(" → ") { idx ->
                            val r = tokens[idx].raw
                            val desc = BS_CLITIC_SLOTS[r.lowercase(Locale.ROOT)]?.second.orEmpty()
                            "$r ($desc)"
                        }
                    out +=
                        ClauseBracket(
                            type = "enclitic_cluster_bs",
                            shortLabel = "enclitic chain",
                            label = "Bosnian enclitic cluster ($surf)",
                            surface = surf,
                            explanation =
                                "Strict slot-2 enclitic order (li → aux → dat → acc → se → je): $slots.",
                            startIdx = chain.first(),
                            endIdx = chain.last(),
                        )
                }
                i = j
            } else {
                i++
            }
        }
    }

    private fun detectTokenConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val tok = tokens[wi]
        val low = tok.raw.lowercase(Locale.ROOT)
        val p = tok.primary
        if (p?.features?.get("case") == "voc") {
            out +=
                ClauseBracket(
                    type = "vocative_address_bs",
                    shortLabel = "vocative",
                    label = "Vocative direct address (${tok.raw})",
                    surface = tok.raw,
                    explanation =
                        "Bosnian actively inflects “${p.lemma}” in Vocative (“${tok.raw}”) for direct address.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (low in BS_FUT_CLITICS) {
            detectFutureI(tokens, wordIdxs, k, wi, out)
        }
        if (low in BS_MODALS && k + 1 < wordIdxs.size) {
            detectModalClause(tokens, wordIdxs, k, wi, out)
        }
        val prepInfo = BS_PREP_CASES[low]
        if (prepInfo != null && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            if (tokens[wj].primary?.pos in PREP_OBJ_POS) {
                val (gov, gl) = prepInfo
                val pair = "${tok.raw} ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "prep_case_bs",
                        shortLabel = "$low +${gov.substringBefore(' ')}",
                        label = "Preposition $low + $gov ($pair)",
                        surface = pair,
                        explanation = "Bosnian preposition “$low” ($gl) governs $gov.",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
    }

    private fun detectFutureI(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        if (k > 0 && tokens[wordIdxs[k - 1]].primary?.features?.get("form") == "inf") {
            val wp = wordIdxs[k - 1]
            val pair = "${tokens[wp].raw} ${tokens[wi].raw}"
            out +=
                ClauseBracket(
                    type = "future_i_bs",
                    shortLabel = "Future I",
                    label = "Bosnian Future I ($pair)",
                    surface = pair,
                    explanation =
                        "Truncated -ti infinitive + future enclitic written as two words (radit ću).",
                    startIdx = wp,
                    endIdx = wi,
                )
            return
        }
        val maxOff = minOf(4, wordIdxs.size - k)
        for (off in 1 until maxOff) {
            val wj = wordIdxs[k + off]
            if (tokens[wj].primary?.features?.get("form") == "inf") {
                out +=
                    ClauseBracket(
                        type = "future_i_bs",
                        shortLabel = "Future I",
                        label = "Bosnian Future I (${tokens[wi].raw} … ${tokens[wj].raw})",
                        surface = "${tokens[wi].raw} ${tokens[wj].raw}",
                        explanation = "Slot-2 future enclitic + full -ti/-ći infinitive.",
                        startIdx = wi,
                        endIdx = wj,
                    )
                break
            }
        }
    }

    private fun detectModalClause(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val wj = wordIdxs[k + 1]
        if (tokens[wj].raw.lowercase(Locale.ROOT) == "da" && k + 2 < wordIdxs.size) {
            val wk = wordIdxs[k + 2]
            val span = "${tokens[wi].raw} da ${tokens[wk].raw}"
            out +=
                ClauseBracket(
                    type = "da_present_bs",
                    shortLabel = "da + pres.",
                    label = "Bosnian da + present ($span)",
                    surface = span,
                    explanation =
                        "Subordinate da + conjugated present (one of Bosnian’s two standard complement patterns!).",
                    startIdx = wi,
                    endIdx = wk,
                )
            return
        }
        val maxOff = minOf(4, wordIdxs.size - k)
        for (off in 1 until maxOff) {
            val wk = wordIdxs[k + off]
            if (tokens[wk].primary?.features?.get("form") == "inf") {
                out +=
                    ClauseBracket(
                        type = "modal_infinitive_bs",
                        shortLabel = "modal+inf",
                        label =
                            "Bosnian modal + infinitive (${tokens[wi].raw} … ${tokens[wk].raw})",
                        surface = "${tokens[wi].raw} ${tokens[wk].raw}",
                        explanation =
                            "Bosnian fluidly supports both modal + infinitive and da + present.",
                        startIdx = wi,
                        endIdx = wk,
                    )
                break
            }
        }
    }
}
