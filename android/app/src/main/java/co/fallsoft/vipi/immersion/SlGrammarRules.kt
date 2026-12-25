package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class SlClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class SlCliticSlot(
    val slot: Int,
    val label: String,
)

internal data class SlPrepSpec(
    val gov: String,
    val gloss: String,
)

internal data class SlCaseFallbackRule(
    val suffix: String,
    val features: Map<String, String>,
    val label: String,
    val dualOverride: Boolean = false,
)

internal data class SlFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object SlGrammarRules {
    const val SL_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Slovenian-SSJ (CC BY-SA 4.0) · FrequencyWords (MIT)"

    val TOKEN_RE_SL =
        Regex(
            """[A-Za-zČŠŽčšž]++(?:-[A-Za-zČŠŽčšž]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zČŠŽčšž]""")

    val SL_CLITIC_SLOTS: Map<String, SlCliticSlot> =
        V2GrammarPackEngine.parseTableRows(
                """
                naj|1|optative
                bi|1|cond.
                sem|2|aux 1sg
                si|2|aux 2sg / refl.dat
                sva|2|aux 1du DUAL
                sta|2|aux 2/3du DUAL
                smo|2|aux 1pl
                ste|2|aux 2pl
                so|2|aux 3pl
                se|3|refl
                mi|4|dat 1sg
                ti|4|dat 2sg
                mu|4|dat 3m/n
                ji|4|dat 3f
                nama|4|dat 1du DUAL
                vama|4|dat 2du DUAL
                jima|4|dat 3du DUAL
                nam|4|dat 1pl
                vam|4|dat 2pl
                jim|4|dat 3pl
                me|5|acc 1sg
                te|5|acc 2sg
                ga|5|acc 3m/n
                jo|5|acc 3f
                naju|5|acc 1du DUAL
                vaju|5|acc 2du DUAL
                ju|5|acc 3du DUAL
                nas|5|acc 1pl
                vas|5|acc 2pl
                jih|5|acc 3pl
                je|6|aux 3sg
                bom|6|fut 1sg
                boš|6|fut 2sg
                bo|6|fut 3sg
                bova|6|fut 1du DUAL
                bosta|6|fut 2/3du DUAL
                bomo|6|fut 1pl
                boste|6|fut 2pl
                bodo|6|fut 3pl
                """
            )
            .associate { p -> p[0] to SlCliticSlot(p[1].toInt(), p[2]) }

    val SL_MOTION_VERBS: Set<String> =
        setOf(
            "iti",
            "grem",
            "greš",
            "gre",
            "greva",
            "gresta",
            "gremo",
            "greste",
            "gredo",
            "šel",
            "šla",
            "šli",
            "priti",
            "pridem",
            "prideš",
            "pride",
            "prideva",
            "prideta",
            "pridemo",
            "pridete",
            "pridejo",
            "prišel",
            "prišla",
            "prišli",
            "oditi",
            "odem",
            "teči",
            "tečem",
            "peljati",
            "peljem",
            "poslati",
            "pošljem",
            "hoditi",
            "hodim",
            "pojdiva",
            "pojdimo",
            "pojdi",
            "pridi",
            "pridita",
            "pridite",
        )

    val SL_DUAL_TRIGGERS: Set<String> =
        setOf(
            "midva",
            "medve",
            "vidva",
            "vedve",
            "onadva",
            "onedve",
            "naju",
            "nama",
            "vaju",
            "vama",
            "njiju",
            "njima",
            "dva",
            "dve",
            "dveh",
            "dvema",
            "oba",
            "obe",
            "obeh",
            "obema",
            "obadva",
            "obedve",
            "sva",
            "sta",
            "nisva",
            "nista",
            "bova",
            "bosta",
        )

    val SL_NEG_GEN_TRIGGERS: Set<String> =
        setOf(
            "nimam",
            "nimaš",
            "nima",
            "nimava",
            "nimata",
            "nimamo",
            "nimate",
            "nimajo",
            "ni",
            "nisem",
            "nisi",
            "nisva",
            "nista",
            "nismo",
            "niste",
            "niso",
            "ne",
        )

    val SL_PREP_CASES: Map<String, SlPrepSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                v|loc (place) / acc (motion)|in / into
                na|loc (place) / acc (motion)|on / to / at
                iz|gen|from / out of
                od|gen|from / since
                do|gen|to / until
                brez|gen|without
                zaradi|gen|because of
                blizu|gen|near
                k|dat|to / toward
                h|dat|to / toward
                proti|dat|toward / against
                za|acc (for) / ins (behind)|for / behind
                skozi|acc|through
                čez|acc|across / in
                o|loc|about
                pri|loc|at / near
                po|loc (around/after) / acc (for)|along / after
                s|ins (with, voiceless)|with
                z|ins (with, voiced)|with
                pod|ins (loc) / acc (mot)|under
                nad|ins (loc) / acc (mot)|above
                pred|ins (loc) / acc (mot)|before / in front
                med|ins (loc) / acc (mot)|between / among
                """
            )
            .associate { p -> p[0] to SlPrepSpec(p[1], p[2]) }

    val CLOSED_EXACT_SL: Map<String, SlClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                sem|aux|biti|am / past aux|tense=pres,per=1,num=sg|sl:clitic:order,sl:tense:PRS
                si|aux|biti|are (2sg)|tense=pres,per=2,num=sg|sl:clitic:order,sl:tense:PRS
                je|aux|biti|is / aux 3sg|tense=pres,per=3,num=sg|sl:clitic:order,sl:tense:PRS
                sva|aux|biti|we-two are (1du DUAL)|tense=pres,per=1,num=du|sl:num:DUAL,sl:clitic:order
                sta|aux|biti|you/they-two are (DUAL)|tense=pres,per=3,num=du|sl:num:DUAL,sl:clitic:order
                smo|aux|biti|are (1pl)|tense=pres,per=1,num=pl|sl:clitic:order,sl:tense:PRS
                ste|aux|biti|are (2pl/vi)|tense=pres,per=2,num=pl|sl:clitic:order,sl:tense:PRS
                so|aux|biti|are (3pl)|tense=pres,per=3,num=pl|sl:clitic:order,sl:tense:PRS
                nisem|aux|biti|am not|tense=pres,per=1,num=sg,polarity=neg|sl:neg:gen
                nisi|aux|biti|are not (2sg)|tense=pres,per=2,num=sg,polarity=neg|sl:neg:gen
                ni|aux|biti|is not / there isn’t|tense=pres,per=3,num=sg,polarity=neg|sl:neg:gen
                nisva|aux|biti|we-two aren’t (DUAL)|tense=pres,per=1,num=du,polarity=neg|sl:num:DUAL,sl:neg:gen
                nista|aux|biti|two aren’t (DUAL)|tense=pres,per=3,num=du,polarity=neg|sl:num:DUAL,sl:neg:gen
                nismo|aux|biti|aren’t (1pl)|tense=pres,per=1,num=pl,polarity=neg|sl:neg:gen
                niste|aux|biti|aren’t (2pl)|tense=pres,per=2,num=pl,polarity=neg|sl:neg:gen
                niso|aux|biti|aren’t (3pl)|tense=pres,per=3,num=pl,polarity=neg|sl:neg:gen
                bom|aux|biti|will (1sg)|tense=fut,per=1,num=sg|sl:tense:FUT,sl:clitic:order
                boš|aux|biti|will (2sg)|tense=fut,per=2,num=sg|sl:tense:FUT,sl:clitic:order
                bo|aux|biti|will (3sg)|tense=fut,per=3,num=sg|sl:tense:FUT,sl:clitic:order
                bova|aux|biti|we-two will (1du DUAL)|tense=fut,per=1,num=du|sl:num:DUAL,sl:tense:FUT
                bosta|aux|biti|two will (2/3du DUAL)|tense=fut,per=3,num=du|sl:num:DUAL,sl:tense:FUT
                bomo|aux|biti|will (1pl)|tense=fut,per=1,num=pl|sl:tense:FUT,sl:clitic:order
                boste|aux|biti|will (2pl)|tense=fut,per=2,num=pl|sl:tense:FUT,sl:clitic:order
                bodo|aux|biti|will (3pl)|tense=fut,per=3,num=pl|sl:tense:FUT,sl:clitic:order
                biti|aux|biti|to be|form=inf|sl:form:NFIN
                bil|aux|biti|was (m.)|tense=past,gen=m,num=sg|sl:tense:PST
                bila|aux|biti|was (f. / m.du)|tense=past,gen=f,num=sg|sl:tense:PST
                bilo|aux|biti|was (n.)|tense=past,gen=n,num=sg|sl:tense:PST
                bili|aux|biti|were (pl.)|tense=past,num=pl|sl:tense:PST
                bi|aux|biti|would (cond.)|mood=cond|sl:mood:COND,sl:clitic:order
                midva|pron|jaz|we two (m./mixed DUAL)|case=nom,per=1,num=du,gen=m|sl:num:DUAL,sl:pron:core
                medve|pron|jaz|we two (f. DUAL)|case=nom,per=1,num=du,gen=f|sl:num:DUAL,sl:pron:core
                vidva|pron|ti|you two (m./mixed DUAL)|case=nom,per=2,num=du,gen=m|sl:num:DUAL,sl:pron:core
                vedve|pron|ti|you two (f. DUAL)|case=nom,per=2,num=du,gen=f|sl:num:DUAL,sl:pron:core
                onadva|pron|on|they two (m. DUAL)|case=nom,per=3,num=du,gen=m|sl:num:DUAL,sl:pron:core
                onedve|pron|on|they two (f. DUAL)|case=nom,per=3,num=du,gen=f|sl:num:DUAL,sl:pron:core
                naju|pron|jaz|us two (gen/acc DUAL)|case=acc,per=1,num=du|sl:num:DUAL,sl:clitic:order
                nama|pron|jaz|to/with us two (DUAL)|case=dat,per=1,num=du|sl:num:DUAL,sl:case:DAT
                vaju|pron|ti|you two (gen/acc DUAL)|case=acc,per=2,num=du|sl:num:DUAL,sl:clitic:order
                vama|pron|ti|to/with you two (DUAL)|case=dat,per=2,num=du|sl:num:DUAL,sl:case:DAT
                njiju|pron|on|them two (gen/acc DUAL)|case=acc,per=3,num=du|sl:num:DUAL,sl:pron:core
                njima|pron|on|to/with them two (DUAL)|case=dat,per=3,num=du|sl:num:DUAL,sl:case:DAT
                jima|pron|on|to them two (dat DUAL)|case=dat,per=3,num=du|sl:num:DUAL,sl:clitic:order
                ju|pron|on|them two (acc DUAL)|case=acc,per=3,num=du|sl:num:DUAL,sl:clitic:order
                dva|num|dva|two (m. DUAL)|num=du,gen=m|sl:num:DUAL
                dve|num|dva|two (f./n. DUAL)|num=du,gen=f|sl:num:DUAL
                dveh|num|dva|of/in two (gen/loc DUAL)|num=du,case=gen|sl:num:DUAL,sl:case:GEN
                dvema|num|dva|to/with two (dat/ins DUAL)|num=du,case=dat|sl:num:DUAL,sl:case:DAT
                oba|det|oba|both (m. DUAL)|num=du,gen=m|sl:num:DUAL
                obe|det|oba|both (f./n. DUAL)|num=du,gen=f|sl:num:DUAL
                se|pron|se|self / each other|case=acc,refl=yes|sl:clitic:order,sl:pron:core
                jaz|pron|jaz|I|case=nom,per=1,num=sg|sl:pron:core,sl:case:NOM
                ti|pron|ti|you (sg.) / to you|per=2,num=sg|sl:pron:core
                on|pron|on|he|case=nom,per=3,num=sg,gen=m|sl:pron:core,sl:case:NOM
                ona|pron|on|she|case=nom,per=3,num=sg,gen=f|sl:pron:core,sl:case:NOM
                ono|pron|on|it|case=nom,per=3,num=sg,gen=n|sl:pron:core,sl:case:NOM
                mi|pron|jaz|we (3+) / to me|per=1|sl:clitic:order,sl:pron:core
                vi|pron|ti|you (3+ / polite vi)|case=nom,per=2,num=pl|sl:pron:core,sl:case:NOM
                oni|pron|on|they (3+)|case=nom,per=3,num=pl|sl:pron:core,sl:case:NOM
                me|pron|jaz|me (acc.)|case=acc,per=1,num=sg|sl:clitic:order,sl:case:ACC
                te|pron|ti|you (acc.)|case=acc,per=2,num=sg|sl:clitic:order,sl:case:ACC
                ga|pron|on|him / it (acc.)|case=acc,per=3,num=sg|sl:clitic:order,sl:case:ACC
                mu|pron|on|to him / it (dat.)|case=dat,per=3,num=sg|sl:clitic:order,sl:case:DAT
                jo|pron|on|her (acc.)|case=acc,per=3,num=sg,gen=f|sl:clitic:order,sl:case:ACC
                ji|pron|on|to her (dat.)|case=dat,per=3,num=sg,gen=f|sl:clitic:order,sl:case:DAT
                nas|pron|jaz|us (3+ gen/acc)|case=acc,per=1,num=pl|sl:clitic:order,sl:case:ACC
                nam|pron|jaz|to us (3+ dat)|case=dat,per=1,num=pl|sl:clitic:order,sl:case:DAT
                vas|pron|ti|you (3+/vi acc)|case=acc,per=2,num=pl|sl:clitic:order,sl:case:ACC
                vam|pron|ti|to you (3+/vi dat)|case=dat,per=2,num=pl|sl:clitic:order,sl:case:DAT
                jih|pron|on|them (3+ acc)|case=acc,per=3,num=pl|sl:clitic:order,sl:case:ACC
                jim|pron|on|to them (3+ dat)|case=dat,per=3,num=pl|sl:clitic:order,sl:case:DAT
                to|det|ta|this / that / it|gen=n,num=sg|sl:pron:core
                ta|det|ta|this (m./f.)||sl:pron:core
                kaj|pron|kaj|what||sl:pron:core
                kdo|pron|kdo|who|case=nom|sl:pron:core
                ki|conj_sub|ki|who / which (rel.)||sl:conj:core
                kateri|det|kateri|which||sl:pron:core
                svoj|det|svoj|one’s own||sl:pron:core
                svojo|det|svoj|one’s own (f.acc)|case=acc,gen=f|sl:pron:core,sl:case:ACC
                svoje|det|svoj|one’s own (n./pl.)||sl:pron:core
                vse|det|ves|all / everything||sl:pron:core
                vsi|det|ves|everyone / all (pl.)|num=pl|sl:pron:core
                v|prep|v|in / into|gov_case=loc/acc|sl:prep:core
                na|prep|na|on / to / at|gov_case=loc/acc|sl:prep:core
                iz|prep|iz|from / out of|gov_case=gen|sl:prep:core
                od|prep|od|from / since|gov_case=gen|sl:prep:core
                do|prep|do|to / until|gov_case=gen|sl:prep:core
                brez|prep|brez|without|gov_case=gen|sl:prep:core
                zaradi|prep|zaradi|because of|gov_case=gen|sl:prep:core
                za|prep|za|for / behind|gov_case=acc/ins|sl:prep:core
                s|prep|z|with (voiceless)|gov_case=ins|sl:prep:core,sl:case:INS
                z|prep|z|with (voiced)|gov_case=ins|sl:prep:core,sl:case:INS
                o|prep|o|about|gov_case=loc|sl:prep:core
                pri|prep|pri|at / near|gov_case=loc|sl:prep:core
                po|prep|po|after / along|gov_case=loc/acc|sl:prep:core
                k|prep|k|to / toward|gov_case=dat|sl:prep:core
                h|prep|k|to / toward (before k/g)|gov_case=dat|sl:prep:core
                proti|prep|proti|toward / against|gov_case=dat|sl:prep:core
                pod|prep|pod|under|gov_case=ins/acc|sl:prep:core
                nad|prep|nad|above|gov_case=ins/acc|sl:prep:core
                pred|prep|pred|before / in front|gov_case=ins/acc|sl:prep:core
                med|prep|med|between / among|gov_case=ins/acc|sl:prep:core
                čez|prep|čez|across / in|gov_case=acc|sl:prep:core
                skozi|prep|skozi|through|gov_case=acc|sl:prep:core
                in|conj|in|and||sl:conj:core
                pa|conj|pa|and / whereas (pivot)||sl:conj:core
                ampak|conj|ampak|but||sl:conj:core
                toda|conj|toda|however||sl:conj:core
                ali|conj|ali|or / yes-no Q||sl:conj:core
                a|part|ali|yes-no Q (spoken) / but||sl:conj:core
                da|conj_sub|da|that / yes||sl:conj:core
                ker|conj_sub|ker|because||sl:conj:core
                ko|conj_sub|ko|when||sl:conj:core
                če|conj_sub|če|if||sl:conj:core
                čeprav|conj_sub|čeprav|although||sl:conj:core
                naj|part|naj|let / should (opt.)||sl:clitic:order,sl:pos:adv
                lahko|adv|lahko|can / may / easily||sl:pos:adv
                ne|part|ne|not / no|polarity=neg|sl:neg:gen
                nimam|verb|imeti|I don’t have|tense=pres,per=1,num=sg,polarity=neg|sl:neg:gen
                nimaš|verb|imeti|you don’t have|tense=pres,per=2,num=sg,polarity=neg|sl:neg:gen
                nima|verb|imeti|doesn’t have|tense=pres,per=3,num=sg,polarity=neg|sl:neg:gen
                imam|verb|imeti|I have|tense=pres,per=1,num=sg|sl:tense:PRS
                imava|verb|imeti|we-two have (DUAL)|tense=pres,per=1,num=du|sl:num:DUAL,sl:tense:PRS
                grem|verb|iti|I go|tense=pres,per=1,num=sg|sl:tense:PRS
                greš|verb|iti|you go|tense=pres,per=2,num=sg|sl:tense:PRS
                gre|verb|iti|goes|tense=pres,per=3,num=sg|sl:tense:PRS
                greva|verb|iti|we-two go (DUAL)|tense=pres,per=1,num=du|sl:num:DUAL,sl:tense:PRS
                gresta|verb|iti|two go (DUAL)|tense=pres,per=3,num=du|sl:num:DUAL,sl:tense:PRS
                gremo|verb|iti|we (3+) go|tense=pres,per=1,num=pl|sl:tense:PRS
                kako|adv|kako|how||sl:pos:adv
                kje|adv|kje|where||sl:pos:adv
                kdaj|adv|kdaj|when?||sl:pos:adv
                zakaj|adv|zakaj|why||sl:pos:adv
                tukaj|adv|tukaj|here||sl:pos:adv
                tu|adv|tu|here||sl:pos:adv
                tam|adv|tam|there||sl:pos:adv
                zdaj|adv|zdaj|now||sl:pos:adv
                danes|adv|danes|today||sl:pos:adv
                jutri|adv|jutri|tomorrow||sl:pos:adv
                včeraj|adv|včeraj|yesterday||sl:pos:adv
                zelo|adv|zelo|very||sl:pos:adv
                veliko|adv|veliko|a lot / much||sl:pos:adv
                dobro|adv|dobro|well / okay||sl:pos:adv
                skupaj|adv|skupaj|together||sl:pos:adv
                zvečer|adv|zvečer|in the evening||sl:pos:adv
                zgodaj|adv|zgodaj|early||sl:pos:adv
                hvala|intj|hvala|thank you||sl:pos:adv
                prosim|verb|prositi|please / you’re welcome|tense=pres,per=1,num=sg|sl:tense:PRS
                živjo|intj|živjo|hi / bye!||sl:pos:adv
                """
            )
            .associate { p ->
                p[0] to
                    SlClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = p[5].split(',').filter(String::isNotEmpty),
                    )
            }

    val CASE_FALLBACKS_SL: List<SlCaseFallbackRule> =
        listOf(
            SlCaseFallbackRule("imi", mapOf("case" to "ins", "num" to "pl"), "ins.pl"),
            SlCaseFallbackRule("ih", mapOf("case" to "loc", "num" to "pl"), "gen/loc.pl"),
            SlCaseFallbackRule("ega", mapOf("case" to "gen", "num" to "sg"), "gen.sg"),
            SlCaseFallbackRule("emu", mapOf("case" to "dat", "num" to "sg"), "dat.sg"),
            SlCaseFallbackRule("em", mapOf("case" to "loc", "num" to "sg"), "loc/ins.sg"),
            SlCaseFallbackRule("om", mapOf("case" to "ins", "num" to "sg"), "ins/dat"),
            SlCaseFallbackRule("ov", mapOf("case" to "gen", "num" to "pl"), "gen.pl"),
            SlCaseFallbackRule("ev", mapOf("case" to "gen", "num" to "pl"), "gen.pl"),
            SlCaseFallbackRule(
                "o",
                mapOf("case" to "acc", "gen" to "f", "num" to "sg"),
                "f.acc/ins",
            ),
            SlCaseFallbackRule("u", mapOf("case" to "loc", "num" to "sg"), "loc/dat"),
            SlCaseFallbackRule(
                "a",
                mapOf("case" to "gen", "num" to "sg"),
                "gen/acc",
                dualOverride = true,
            ),
            SlCaseFallbackRule("e", mapOf("case" to "gen", "num" to "sg"), "gen/pl"),
            SlCaseFallbackRule("i", mapOf("case" to "loc", "num" to "sg"), "loc/du/pl"),
        )

    private val CASE_CODES = listOf("NOM", "GEN", "DAT", "ACC", "LOC", "INS")
    private val FUT_BOM_FORMS = setOf("bom", "boš", "bo", "bova", "bosta", "bomo", "boste", "bodo")

    fun foldSl(s: String): String =
        V2GrammarPackEngine.stripNonSpacingMarks(s.lowercase(Locale.ROOT).trim())

    fun humanSlFeats(feats: String, aspect: String = ""): SlFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        when {
            "DU" in parts -> {
                f["num"] = "du"
                cards += "sl:num:DUAL"
            }
            "SG" in parts -> f["num"] = "sg"
            "PL" in parts -> f["num"] = "pl"
        }
        when {
            "SUP" in parts -> {
                f["form"] = "supine"
                cards += "sl:form:SUP"
            }
            "NFIN" in parts -> {
                f["form"] = "inf"
                cards += "sl:form:NFIN"
            }
        }
        for (c in CASE_CODES) {
            if (c in parts) {
                f["case"] = c.lowercase(Locale.ROOT)
                cards += "sl:case:$c"
                break
            }
        }
        applyVerbAndAgrFeats(parts, aspect, f, cards)
        val perNum =
            if ("per" in f) {
                "${f["per"].orEmpty()}${f["num"].orEmpty()}"
            } else if (f["num"] == "du") {
                ""
            } else {
                f["num"].orEmpty()
            }
        val tmf =
            f["tense"].orEmpty().ifEmpty { f["mood"].orEmpty() }.ifEmpty { f["form"].orEmpty() }
        val lbl =
            listOf(
                    if (f["num"] == "du") "DUAL" else "",
                    f["case"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                    tmf,
                    f["asp"].orEmpty(),
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return SlFeatResult(f, cards, lbl)
    }

    private fun applyVerbAndAgrFeats(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "sl:mood:IMP"
        }
        when {
            "PST" in parts || "V.PTCP" in parts -> {
                f["tense"] = "past"
                cards += "sl:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "sl:tense:FUT"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "sl:tense:PRS"
            }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cards += "sl:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cards += "sl:asp:IPFV"
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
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
        val dualWis = wordIdxs.filter { tokens[it].primary?.features?.get("num") == "du" }
        if (dualWis.isNotEmpty()) {
            val surf = dualWis.take(5).joinToString(" · ") { tokens[it].raw }
            out +=
                ClauseBracket(
                    type = "dual_number_sl",
                    shortLabel = "DUAL (dvojina)",
                    label = "Grammatical DUAL number ($surf)",
                    surface = surf,
                    explanation =
                        "Slovenian requires grammatical dual (dvojina) across pronouns, numerals, nouns, adjectives, AND verbs whenever referring to exactly two people or items!",
                    startIdx = dualWis.first(),
                    endIdx = dualWis.last(),
                )
        }
        detectCliticClusters(tokens, wordIdxs, out)
        detectClausePatterns(tokens, wordIdxs, out)
        return out
    }

    private fun detectCliticClusters(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        var i = 0
        while (i < wordIdxs.size) {
            if (tokens[wordIdxs[i]].raw.lowercase(Locale.ROOT) in SL_CLITIC_SLOTS) {
                var j = i
                val chain = mutableListOf<Int>()
                while (
                    j < wordIdxs.size &&
                        tokens[wordIdxs[j]].raw.lowercase(Locale.ROOT) in SL_CLITIC_SLOTS
                ) {
                    chain += wordIdxs[j]
                    j++
                }
                if (chain.size >= 2) {
                    val surf = chain.joinToString(" ") { tokens[it].raw }
                    val slots =
                        chain.joinToString(" → ") { x ->
                            val raw = tokens[x].raw
                            val slotLbl =
                                SL_CLITIC_SLOTS[raw.lowercase(Locale.ROOT)]?.label.orEmpty()
                            "$raw ($slotLbl)"
                        }
                    out +=
                        ClauseBracket(
                            type = "clitic_cluster_sl",
                            shortLabel = "clitic chain",
                            label = "Slovenian clitic cluster ($surf)",
                            surface = surf,
                            explanation =
                                "Slot-2 clitic order (naj/bi → aux → se → dat → acc → je/bom): $slots.",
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

    private fun detectClausePatterns(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        for ((k, wi) in wordIdxs.withIndex()) {
            val raw = tokens[wi].raw
            val low = raw.lowercase(Locale.ROOT)
            val p = tokens[wi].primary
            if (p?.features?.get("form") == "supine") {
                val wp = if (k > 0) wordIdxs[k - 1] else wi
                val prevRaw = tokens[wp].raw
                out +=
                    ClauseBracket(
                        type = "supine_motion_sl",
                        shortLabel = "supine",
                        label = "Slovenian supine ($prevRaw $raw)",
                        surface = "$prevRaw $raw",
                        explanation =
                            "After motion verb “$prevRaw”, Slovenian uses the supine (“$raw”, infinitive minus -i)!",
                        startIdx = wp,
                        endIdx = wi,
                    )
            }
            if (low in FUT_BOM_FORMS) {
                val maxOff = minOf(4, wordIdxs.size - k)
                for (off in 1 until maxOff) {
                    val wj = wordIdxs[k + off]
                    if (tokens[wj].primary?.features?.get("tense") == "past") {
                        val rj = tokens[wj].raw
                        out +=
                            ClauseBracket(
                                type = "future_bom_l_sl",
                                shortLabel = "future",
                                label = "Slovenian future ($raw $rj)",
                                surface = "$raw $rj",
                                explanation =
                                    "Slovenian builds future with bom/bova/bomo + gender/number-agreeing -l participle (not infinitive!).",
                                startIdx = wi,
                                endIdx = wj,
                            )
                        break
                    }
                }
            }
            if (low in SL_NEG_GEN_TRIGGERS && k + 1 < wordIdxs.size) {
                val wj = wordIdxs[k + 1]
                val p2 = tokens[wj].primary
                if (p2?.features?.get("case") == "gen" && p2.pos == "noun") {
                    val rj = tokens[wj].raw
                    out +=
                        ClauseBracket(
                            type = "genitive_of_negation_sl",
                            shortLabel = "neg. genitive",
                            label = "Genitive of negation ($raw $rj)",
                            surface = "$raw $rj",
                            explanation =
                                "Negation shifts direct object “${p2.lemma}” into Genitive (“$rj”)!",
                            startIdx = wi,
                            endIdx = wj,
                        )
                }
            }
            val prepSpec = SL_PREP_CASES[low]
            if (prepSpec != null && k + 1 < wordIdxs.size) {
                val wj = wordIdxs[k + 1]
                val p2 = tokens[wj].primary
                if (p2?.pos in setOf("noun", "pron", "adj", "propn")) {
                    val rj = tokens[wj].raw
                    val shortGov = prepSpec.gov.substringBefore(' ')
                    out +=
                        ClauseBracket(
                            type = "prep_case_gov",
                            shortLabel = "$low +$shortGov",
                            label = "Preposition $low + ${prepSpec.gov} ($raw $rj)",
                            surface = "$raw $rj",
                            explanation =
                                "Slovenian preposition “$low” (${prepSpec.gloss}) governs ${prepSpec.gov}.",
                            startIdx = wi,
                            endIdx = wj,
                        )
                }
            }
        }
    }
}
