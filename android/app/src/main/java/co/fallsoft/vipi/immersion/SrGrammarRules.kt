package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class SrClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class SrFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal data class SrFusedFutRule(
    val suffix: String,
    val baseClitic: String,
    val per: String,
    val num: String,
)

internal data class SrFallbackRule(
    val suffix: String,
    val features: Map<String, String>,
    val label: String,
)

/**
 * Static Serbian (`sr`) dual-script (Cyrillic ↔ Latin digraphs љ↔lj, њ↔nj, џ↔dž), 7-case, fused
 * Future I, Balkan `da` + present, construction detectors, and UniMorph feature decoders.
 */
internal object SrGrammarRules {
    val TOKEN_RE_SR =
        Regex(
            """[A-Za-zČĆĐŠŽčćđšžА-Яа-яЂђЈјЉљЊњЋћЏџ]++(?:-[A-Za-zČĆĐŠŽčćđšžА-Яа-яЂђЈјЉљЊњЋћЏџ]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zČĆĐŠŽčćđšžА-Яа-яЂђЈјЉљЊњЋћЏџ]""")
    private val CYR_RE = Regex("""[А-Яа-яЂђЈјЉљЊњЋћЏџ]""")

    private val CYR_TO_LAT_LOWER: Map<String, String> =
        mapOf(
            "а" to "a",
            "б" to "b",
            "в" to "v",
            "г" to "g",
            "д" to "d",
            "ђ" to "đ",
            "е" to "e",
            "ж" to "ž",
            "з" to "z",
            "и" to "i",
            "ј" to "j",
            "к" to "k",
            "л" to "l",
            "љ" to "lj",
            "м" to "m",
            "н" to "n",
            "њ" to "nj",
            "о" to "o",
            "п" to "p",
            "р" to "r",
            "с" to "s",
            "т" to "t",
            "ћ" to "ć",
            "у" to "u",
            "ф" to "f",
            "х" to "h",
            "ц" to "c",
            "ч" to "č",
            "џ" to "dž",
            "ш" to "š",
        )

    private val CYR_TO_LAT_UPPER: Map<Char, Pair<String, String>> =
        mapOf('Љ' to ("Lj" to "LJ"), 'Њ' to ("Nj" to "NJ"), 'Џ' to ("Dž" to "DŽ"))

    private val LAT_TO_CYR_LOWER: Map<String, String> =
        CYR_TO_LAT_LOWER.entries.filter { it.value.length == 1 }.associate { it.value to it.key }

    private val LAT_DIGRAPH_TO_CYR: Map<String, String> =
        mapOf(
            "LJ" to "Љ",
            "Lj" to "Љ",
            "lj" to "љ",
            "NJ" to "Њ",
            "Nj" to "Њ",
            "nj" to "њ",
            "DŽ" to "Џ",
            "Dž" to "Џ",
            "dž" to "џ",
        )

    private val NO_DIGRAPH_SR: Set<String> =
        setOf("injekcija", "injekcije", "konjugacija", "nadživeti", "podžanr", "odžak")

    val SR_FUSED_FUT_ENDINGS: List<SrFusedFutRule> =
        listOf(
            SrFusedFutRule("ćemo", "ću", "1", "pl"),
            SrFusedFutRule("ćete", "ću", "2", "pl"),
            SrFusedFutRule("ćeš", "ću", "2", "sg"),
            SrFusedFutRule("ću", "ću", "1", "sg"),
            SrFusedFutRule("će", "ću", "3", "sg"),
        )

    val SR_DA_TRIGGERS: Set<String> =
        setOf(
            "hoću",
            "hoćeš",
            "hoće",
            "hoćemo",
            "hoćete",
            "neću",
            "nećeš",
            "neće",
            "nećemo",
            "nećete",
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
            "volim",
            "voliš",
            "voli",
            "volimo",
            "volite",
            "vole",
            "treba",
            "trebam",
            "trebaš",
            "idem",
            "ideš",
            "ide",
            "idemo",
            "idete",
            "idu",
            "hteo",
            "htela",
            "hteli",
            "mogao",
            "mogla",
            "mogli",
            "morao",
            "morala",
            "želeo",
            "želela",
            "ću",
            "ćeš",
            "će",
            "ćemo",
            "ćete",
            "bih",
            "bi",
            "bismo",
            "biste",
            "počinjem",
            "pokušavam",
        )

    private val PREP_OBJ_POS = setOf("noun", "pron", "adj", "propn")
    private val CASE_CODES = listOf("NOM", "GEN", "DAT", "ACC", "VOC", "LOC", "ESS", "INS")

    val SR_CLITIC_SLOTS: Map<String, Pair<Int, String>> =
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

    val SR_PREP_CASES: Map<String, Pair<String, String>> =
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
                posle|gen|after
                pre|gen|before
                oko|gen|around
                pored|gen|next to
                blizu|gen|near
                k|dat|toward
                ka|dat|toward
                prema|dat|toward / according to
                za|acc (for) / ins (behind)|for / behind
                kroz|acc|through
                uz|acc|along / next to
                o|loc|about
                po|loc (around) / acc (for)|along / by
                pri|loc|at / near
                s|ins (with) / gen (off)|with
                sa|ins (with) / gen (off)|with
                pod|ins (loc) / acc (mot)|under
                nad|ins (loc) / acc (mot)|above
                pred|ins (loc) / acc (mot)|before / in front
                među|ins (loc) / acc (mot)|among
                """
            )
            .associate { p -> p[0] to (p[1] to p[2]) }

    val CLOSED_EXACT_SR: Map<String, SrClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                sam|aux|biti|am / past aux|tense=pres,per=1,num=sg|sr:clitic:cluster,sr:tense:PRS
                si|aux|biti|are (2sg)|tense=pres,per=2,num=sg|sr:clitic:cluster,sr:tense:PRS
                je|aux|biti|is / aux 3sg|tense=pres,per=3,num=sg|sr:clitic:cluster,sr:tense:PRS
                smo|aux|biti|are (1pl)|tense=pres,per=1,num=pl|sr:clitic:cluster,sr:tense:PRS
                ste|aux|biti|are (2pl/Vi)|tense=pres,per=2,num=pl|sr:clitic:cluster,sr:tense:PRS
                su|aux|biti|are (3pl)|tense=pres,per=3,num=pl|sr:clitic:cluster,sr:tense:PRS
                jesam|aux|biti|am (stressed)|tense=pres,per=1,num=sg|sr:tense:PRS
                jesi|aux|biti|are (stressed 2sg)|tense=pres,per=2,num=sg|sr:tense:PRS
                jeste|aux|biti|is / yes indeed|tense=pres,per=3,num=sg|sr:tense:PRS
                jesmo|aux|biti|are (stressed 1pl)|tense=pres,per=1,num=pl|sr:tense:PRS
                jesu|aux|biti|are (stressed 3pl)|tense=pres,per=3,num=pl|sr:tense:PRS
                nisam|aux|biti|am not|tense=pres,per=1,num=sg,polarity=neg|sr:neg:core
                nisi|aux|biti|are not (2sg)|tense=pres,per=2,num=sg,polarity=neg|sr:neg:core
                nije|aux|biti|is not|tense=pres,per=3,num=sg,polarity=neg|sr:neg:core
                nismo|aux|biti|are not (1pl)|tense=pres,per=1,num=pl,polarity=neg|sr:neg:core
                niste|aux|biti|are not (2pl)|tense=pres,per=2,num=pl,polarity=neg|sr:neg:core
                nisu|aux|biti|are not (3pl)|tense=pres,per=3,num=pl,polarity=neg|sr:neg:core
                biti|aux|biti|to be|form=inf|sr:form:NFIN
                bio|aux|biti|was (m.)|tense=past,gen=m,num=sg|sr:tense:PST
                bila|aux|biti|was (f.)|tense=past,gen=f,num=sg|sr:tense:PST
                bilo|aux|biti|was (n.)|tense=past,gen=n,num=sg|sr:tense:PST
                bili|aux|biti|were (m.pl.)|tense=past,num=pl|sr:tense:PST
                bile|aux|biti|were (f.pl.)|tense=past,gen=f,num=pl|sr:tense:PST
                budem|aux|biti|be (fut II 1sg)|tense=pres,per=1,num=sg|sr:tense:FUT
                budeš|aux|biti|be (fut II 2sg)|tense=pres,per=2,num=sg|sr:tense:FUT
                bude|aux|biti|be (fut II 3sg)|tense=pres,per=3,num=sg|sr:tense:FUT
                budemo|aux|biti|be (fut II 1pl)|tense=pres,per=1,num=pl|sr:tense:FUT
                budete|aux|biti|be (fut II 2pl)|tense=pres,per=2,num=pl|sr:tense:FUT
                budu|aux|biti|be (fut II 3pl)|tense=pres,per=3,num=pl|sr:tense:FUT
                bih|aux|biti|would (1sg)|mood=cond,per=1,num=sg|sr:mood:COND,sr:clitic:cluster
                bi|aux|biti|would (2/3)|mood=cond|sr:mood:COND,sr:clitic:cluster
                bismo|aux|biti|would (1pl)|mood=cond,per=1,num=pl|sr:mood:COND,sr:clitic:cluster
                biste|aux|biti|would (2pl/Vi)|mood=cond,per=2,num=pl|sr:mood:COND,sr:clitic:cluster
                ću|aux|hteti|will (1sg)|tense=fut,per=1,num=sg|sr:tense:FUT,sr:clitic:cluster
                ćeš|aux|hteti|will (2sg)|tense=fut,per=2,num=sg|sr:tense:FUT,sr:clitic:cluster
                će|aux|hteti|will (3sg/pl)|tense=fut,per=3|sr:tense:FUT,sr:clitic:cluster
                ćemo|aux|hteti|will (1pl)|tense=fut,per=1,num=pl|sr:tense:FUT,sr:clitic:cluster
                ćete|aux|hteti|will (2pl)|tense=fut,per=2,num=pl|sr:tense:FUT,sr:clitic:cluster
                neću|aux|hteti|won’t / don’t want|tense=fut,per=1,num=sg,polarity=neg|sr:neg:core,sr:tense:FUT
                nećeš|aux|hteti|won’t (2sg)|tense=fut,per=2,num=sg,polarity=neg|sr:neg:core,sr:tense:FUT
                neće|aux|hteti|won’t (3sg/pl)|tense=fut,per=3,polarity=neg|sr:neg:core,sr:tense:FUT
                nećemo|aux|hteti|won’t (1pl)|tense=fut,per=1,num=pl,polarity=neg|sr:neg:core,sr:tense:FUT
                nećete|aux|hteti|won’t (2pl)|tense=fut,per=2,num=pl,polarity=neg|sr:neg:core,sr:tense:FUT
                hoću|aux|hteti|want / will (1sg)|tense=pres,per=1,num=sg|sr:tense:PRS
                hoćeš|aux|hteti|want / will (2sg)|tense=pres,per=2,num=sg|sr:tense:PRS
                hoće|aux|hteti|want / will (3sg)|tense=pres,per=3,num=sg|sr:tense:PRS
                hoćemo|aux|hteti|want (1pl)|tense=pres,per=1,num=pl|sr:tense:PRS
                hoćete|aux|hteti|want (2pl)|tense=pres,per=2,num=pl|sr:tense:PRS
                se|pron|sebe|self / each other|case=acc,refl=yes|sr:clitic:cluster,sr:pron:core
                ja|pron|ja|I|case=nom,per=1,num=sg|sr:pron:core,sr:case:NOM
                ti|pron|ti|you (sg.) / to you|per=2,num=sg|sr:pron:core
                on|pron|on|he|case=nom,per=3,num=sg,gen=m|sr:pron:core,sr:case:NOM
                ona|pron|on|she|case=nom,per=3,num=sg,gen=f|sr:pron:core,sr:case:NOM
                ono|pron|on|it|case=nom,per=3,num=sg,gen=n|sr:pron:core,sr:case:NOM
                mi|pron|mi|we / to me|per=1|sr:clitic:cluster,sr:pron:core
                vi|pron|vi|you (pl./polite Vi)|case=nom,per=2,num=pl|sr:pron:core,sr:case:NOM
                oni|pron|on|they (m.)|case=nom,per=3,num=pl|sr:pron:core,sr:case:NOM
                one|pron|on|they (f.)|case=nom,per=3,num=pl,gen=f|sr:pron:core,sr:case:NOM
                me|pron|ja|me (acc.)|case=acc,per=1,num=sg|sr:clitic:cluster,sr:case:ACC
                mene|pron|ja|me (gen./acc.)|case=gen,per=1,num=sg|sr:pron:core,sr:case:GEN
                meni|pron|ja|to me (dat./loc.)|case=dat,per=1,num=sg|sr:pron:core,sr:case:DAT
                mnom|pron|ja|with me (ins.)|case=ins,per=1,num=sg|sr:pron:core,sr:case:INS
                te|pron|ti|you (acc.)|case=acc,per=2,num=sg|sr:clitic:cluster,sr:case:ACC
                tebe|pron|ti|you (gen./acc.)|case=gen,per=2,num=sg|sr:pron:core,sr:case:GEN
                tebi|pron|ti|to you (dat./loc.)|case=dat,per=2,num=sg|sr:pron:core,sr:case:DAT
                tobom|pron|ti|with you (ins.)|case=ins,per=2,num=sg|sr:pron:core,sr:case:INS
                ga|pron|on|him / it (acc.)|case=acc,per=3,num=sg|sr:clitic:cluster,sr:case:ACC
                mu|pron|on|to him / it (dat.)|case=dat,per=3,num=sg|sr:clitic:cluster,sr:case:DAT
                ju|pron|on|her (acc. before je)|case=acc,per=3,num=sg,gen=f|sr:clitic:cluster,sr:case:ACC
                joj|pron|on|to her (dat.)|case=dat,per=3,num=sg,gen=f|sr:clitic:cluster,sr:case:DAT
                njega|pron|on|him (gen./acc.)|case=gen,per=3,num=sg|sr:pron:core,sr:case:GEN
                njemu|pron|on|to him (dat./loc.)|case=dat,per=3,num=sg|sr:pron:core,sr:case:DAT
                njim|pron|on|with him (ins.)|case=ins,per=3,num=sg|sr:pron:core,sr:case:INS
                njom|pron|on|with her (ins.)|case=ins,per=3,num=sg,gen=f|sr:pron:core,sr:case:INS
                nas|pron|mi|us (gen./acc.)|case=acc,per=1,num=pl|sr:clitic:cluster,sr:case:ACC
                nam|pron|mi|to us (dat.)|case=dat,per=1,num=pl|sr:clitic:cluster,sr:case:DAT
                nama|pron|mi|to/with us|case=dat,per=1,num=pl|sr:pron:core,sr:case:DAT
                vas|pron|vi|you (pl./Vi acc.)|case=acc,per=2,num=pl|sr:clitic:cluster,sr:case:ACC
                vam|pron|vi|to you (pl./Vi dat.)|case=dat,per=2,num=pl|sr:clitic:cluster,sr:case:DAT
                vama|pron|vi|to/with you (pl.)|case=dat,per=2,num=pl|sr:pron:core,sr:case:DAT
                ih|pron|on|them (acc.)|case=acc,per=3,num=pl|sr:clitic:cluster,sr:case:ACC
                im|pron|on|to them (dat.)|case=dat,per=3,num=pl|sr:clitic:cluster,sr:case:DAT
                njima|pron|on|to/with them|case=dat,per=3,num=pl|sr:pron:core,sr:case:DAT
                to|det|taj|this / that / it|case=nom,gen=n,num=sg|sr:pron:core
                taj|det|taj|that (m.)|case=nom,gen=m,num=sg|sr:pron:core
                ta|det|taj|that (f.)|case=nom,gen=f,num=sg|sr:pron:core
                ovaj|det|ovaj|this (m.)|case=nom,gen=m,num=sg|sr:pron:core
                ova|det|ovaj|this (f.)|case=nom,gen=f,num=sg|sr:pron:core
                ovo|det|ovaj|this (n.)|case=nom,gen=n,num=sg|sr:pron:core
                šta|pron|šta|what||sr:pron:core
                što|pron|što|that / what||sr:pron:core
                ko|pron|ko|who|case=nom|sr:pron:core
                čemu|pron|šta|what (dat./loc.)|case=loc|sr:case:LOC,sr:pron:core
                koji|det|koji|which / who|case=nom,gen=m|sr:pron:core
                koja|det|koji|which / who (f.)|case=nom,gen=f|sr:pron:core
                koje|det|koji|which (n./pl.)||sr:pron:core
                svoj|det|svoj|one’s own|case=nom,gen=m|sr:pron:core
                svoju|det|svoj|one’s own (f.acc)|case=acc,gen=f|sr:pron:core,sr:case:ACC
                svoje|det|svoj|one’s own (n./pl.)||sr:pron:core
                moj|det|moj|my|case=nom,gen=m|sr:pron:core
                moja|det|moj|my (f.)|case=nom,gen=f|sr:pron:core
                moje|det|moj|my (n./pl.)||sr:pron:core
                sve|det|sav|all / everything||sr:pron:core
                svi|det|sav|everyone / all (m.pl)|num=pl|sr:pron:core
                u|prep|u|in / into|gov_case=loc/acc|sr:prep:core
                na|prep|na|on / to / at|gov_case=loc/acc|sr:prep:core
                iz|prep|iz|from / out of|gov_case=gen|sr:prep:core
                od|prep|od|from / than|gov_case=gen|sr:prep:core
                do|prep|do|to / until|gov_case=gen|sr:prep:core
                bez|prep|bez|without|gov_case=gen|sr:prep:core
                kod|prep|kod|at (someone’s)|gov_case=gen|sr:prep:core
                zbog|prep|zbog|because of|gov_case=gen|sr:prep:core
                za|prep|za|for / behind|gov_case=acc/ins|sr:prep:core
                s|prep|s|with|gov_case=ins|sr:prep:core
                sa|prep|sa|with|gov_case=ins|sr:prep:core
                o|prep|o|about|gov_case=loc|sr:prep:core
                po|prep|po|along / by / per|gov_case=loc/acc|sr:prep:core
                pri|prep|pri|at / near|gov_case=loc|sr:prep:core
                k|prep|k|toward|gov_case=dat|sr:prep:core
                ka|prep|ka|toward|gov_case=dat|sr:prep:core
                prema|prep|prema|toward / according to|gov_case=dat|sr:prep:core
                kroz|prep|kroz|through|gov_case=acc|sr:prep:core
                uz|prep|uz|along / beside|gov_case=acc|sr:prep:core
                pred|prep|pred|before / in front|gov_case=ins/acc|sr:prep:core
                pod|prep|pod|under|gov_case=ins/acc|sr:prep:core
                nad|prep|nad|above|gov_case=ins/acc|sr:prep:core
                među|prep|među|among|gov_case=ins/acc|sr:prep:core
                između|prep|između|between|gov_case=gen|sr:prep:core
                pre|prep|pre|before / ago|gov_case=gen|sr:prep:core
                posle|prep|posle|after|gov_case=gen|sr:prep:core
                i|conj|i|and||sr:conj:core
                a|conj|a|and / whereas||sr:conj:core
                ali|conj|ali|but||sr:conj:core
                ili|conj|ili|or||sr:conj:core
                ni|conj|ni|neither / nor||sr:neg:core
                da|conj_sub|da|that / to / yes||sr:conj:core,sr:syntax:da_pres
                jer|conj_sub|jer|because||sr:conj:core
                kad|conj_sub|kad|when||sr:conj:core
                kada|conj_sub|kada|when||sr:conj:core
                ako|conj_sub|ako|if||sr:conj:core
                iako|conj_sub|iako|although||sr:conj:core
                dok|conj_sub|dok|while / until||sr:conj:core
                kako|adv|kako|how / as||sr:pos:adv
                li|part|li|question particle|mood=int|sr:clitic:cluster
                ne|part|ne|not / no|polarity=neg|sr:neg:core
                nema|verb|nemati|there isn’t / lacks|tense=pres,per=3,num=sg,polarity=neg|sr:neg:core
                nemam|verb|nemati|I don’t have|tense=pres,per=1,num=sg,polarity=neg|sr:neg:core
                ima|verb|imati|has / there is|tense=pres,per=3,num=sg|sr:tense:PRS
                imam|verb|imati|I have|tense=pres,per=1,num=sg|sr:tense:PRS
                gde|adv|gde|where||sr:pos:adv
                ovde|adv|ovde|here||sr:pos:adv
                uvek|adv|uvek|always||sr:pos:adv
                danas|adv|danas|today||sr:pos:adv
                sutra|adv|sutra|tomorrow||sr:pos:adv
                juče|adv|juče|yesterday||sr:pos:adv
                sada|adv|sada|now||sr:pos:adv
                sad|adv|sad|now||sr:pos:adv
                već|adv|već|already||sr:pos:adv
                još|adv|još|still / more||sr:pos:adv
                samo|adv|samo|only / just||sr:pos:adv
                jako|adv|jako|very / strongly||sr:pos:adv
                mnogo|adv|mnogo|much / very||sr:pos:adv
                puno|adv|puno|a lot||sr:pos:adv
                dobro|adv|dobro|well / okay||sr:pos:adv
                hvala|intj|hvala|thank you||sr:pos:adv
                molim|verb|moliti|please / you’re welcome|tense=pres,per=1,num=sg|sr:tense:PRS
                ćao|intj|ćao|hi / bye||sr:pos:adv
                važi|verb|važiti|sounds good / deal!|tense=pres,per=3,num=sg|sr:tense:PRS
                bre|part|bre|(emphatic!)||sr:pos:adv
                """
            )
            .associate { p ->
                p[0] to
                    SrClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = if (p[5].isEmpty()) emptyList() else p[5].split(','),
                    )
            }

    val CASE_FALLBACK_SR: List<SrFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ima|case=dat,num=pl|dat/loc/ins.pl
                ama|case=dat,num=pl,gen=f|f.dat/loc/ins.pl
                oga|case=gen,num=sg|gen.sg
                ome|case=dat,num=sg|dat/loc.sg
                og|case=gen,num=sg|gen.sg
                om|case=ins,num=sg|ins/loc.sg
                ih|case=gen,num=pl|gen.pl
                im|case=ins,num=sg|ins/dat
                oj|case=dat,gen=f,num=sg|f.dat/loc
                em|case=ins,num=sg|ins/loc
                u|case=loc,num=sg|loc/dat/voc
                a|case=gen,num=sg|gen/acc
                e|case=gen,num=sg|gen/voc/pl
                i|case=loc,num=sg|loc/nom.pl
                """
            )
            .map { p -> SrFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1]), p[2]) }

    fun isCyrillicSr(s: String): Boolean = CYR_RE.containsMatchIn(s)

    fun cyrToLatSr(s: String): String {
        if (s.isEmpty()) return ""
        val n = s.length
        return buildString(n + 4) {
            for (i in 0 until n) {
                val ch = s[i]
                val dig = CYR_TO_LAT_UPPER[ch]
                if (dig != null) {
                    val nxtUp =
                        (i + 1 < n && s[i + 1].isUpperCase()) || (i > 0 && s[i - 1].isUpperCase())
                    append(if (nxtUp) dig.second else dig.first)
                } else {
                    val lat = CYR_TO_LAT_LOWER[ch.lowercase(Locale.ROOT)]
                    if (lat != null) {
                        append(if (ch.isUpperCase()) lat.uppercase(Locale.ROOT) else lat)
                    } else {
                        append(ch)
                    }
                }
            }
        }
    }

    fun latToCyrSr(s: String): String {
        if (s.isEmpty()) return ""
        if (s.lowercase(Locale.ROOT) in NO_DIGRAPH_SR) {
            return buildString(s.length) {
                for (ch in s) {
                    val cyr = LAT_TO_CYR_LOWER[ch.lowercase(Locale.ROOT)]
                    if (cyr != null) {
                        append(if (ch.isUpperCase()) cyr.uppercase(Locale.ROOT) else cyr)
                    } else {
                        append(ch)
                    }
                }
            }
        }
        val n = s.length
        return buildString(n) {
            var i = 0
            while (i < n) {
                if (i + 2 <= n) {
                    val dig = LAT_DIGRAPH_TO_CYR[s.substring(i, i + 2)]
                    if (dig != null) {
                        append(dig)
                        i += 2
                        continue
                    }
                }
                val ch = s[i]
                val cyr = LAT_TO_CYR_LOWER[ch.lowercase(Locale.ROOT)]
                if (cyr != null) {
                    append(if (ch.isUpperCase()) cyr.uppercase(Locale.ROOT) else cyr)
                } else {
                    append(ch)
                }
                i++
            }
        }
    }

    fun foldSr(s: String): String {
        val lat =
            (if (isCyrillicSr(s)) cyrToLatSr(s) else s)
                .lowercase(Locale.ROOT)
                .trim()
                .replace("đ", "d")
        return V2GrammarPackEngine.stripNonSpacingMarks(lat)
    }

    fun toLatLowSr(s: String): String {
        val t = s.trim()
        return (if (isCyrillicSr(t)) cyrToLatSr(t) else t).lowercase(Locale.ROOT)
    }

    fun humanSrFeats(feats: String, aspect: String = ""): SrFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NFIN" in parts) {
            f["form"] = "inf"
            cards += "sr:form:NFIN"
        }
        for (c in CASE_CODES) {
            if (c in parts) {
                val cc = if (c == "ESS") "LOC" else c
                f["case"] = cc.lowercase(Locale.ROOT)
                cards += "sr:case:$cc"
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
        return SrFeatResult(f, cards, lbl)
    }

    private fun applyVerbAndAgrFeats(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "sr:mood:IMP"
        } else if ("COND" in parts) {
            f["mood"] = "cond"
            cards += "sr:mood:COND"
        }
        when {
            "PST" in parts || "V.PTCP" in parts -> {
                f["tense"] = "past"
                cards += "sr:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "sr:tense:FUT"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "sr:tense:PRS"
            }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cards += "sr:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cards += "sr:asp:IPFV"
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
            if (toLatLowSr(tokens[wordIdxs[i]].raw) in SR_CLITIC_SLOTS) {
                var j = i
                val chain = mutableListOf<Int>()
                while (
                    j < wordIdxs.size && toLatLowSr(tokens[wordIdxs[j]].raw) in SR_CLITIC_SLOTS
                ) {
                    chain += wordIdxs[j]
                    j++
                }
                if (chain.size >= 2) {
                    val surf = chain.joinToString(" ") { tokens[it].raw }
                    val slots =
                        chain.joinToString(" → ") { idx ->
                            val r = tokens[idx].raw
                            val desc = SR_CLITIC_SLOTS[toLatLowSr(r)]?.second.orEmpty()
                            "$r ($desc)"
                        }
                    out +=
                        ClauseBracket(
                            type = "enclitic_cluster",
                            shortLabel = "enclitic chain",
                            label = "Serbian enclitic cluster ($surf)",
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
        val lat = toLatLowSr(tok.raw)
        val p = tok.primary
        if (p?.features?.get("clitic") == "fused_future") {
            out +=
                ClauseBracket(
                    type = "fused_future_sr",
                    shortLabel = "fused Future I",
                    label = "Serbian fused Future I (${tok.raw})",
                    surface = tok.raw,
                    explanation =
                        p.extraNote.ifEmpty {
                            "Infinitive stem + future enclitic fused into one word."
                        },
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (p?.features?.get("case") == "voc") {
            out +=
                ClauseBracket(
                    type = "vocative_address",
                    shortLabel = "vocative",
                    label = "Vocative direct address (${tok.raw})",
                    surface = tok.raw,
                    explanation =
                        "Serbian inflects “${p.lemma}” into Vocative (“${tok.raw}”) for direct address.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (
            lat == "da" && k + 1 < wordIdxs.size && toLatLowSr(tokens[wordIdxs[k + 1]].raw) == "li"
        ) {
            val wj = wordIdxs[k + 1]
            val pair = "${tok.raw} ${tokens[wj].raw}"
            out +=
                ClauseBracket(
                    type = "da_li_question",
                    shortLabel = "Da li?",
                    label = "Serbian yes/no question ($pair)",
                    surface = pair,
                    explanation = "Signature Serbian yes/no question opener Da li / Да ли.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        if (
            lat in SR_DA_TRIGGERS &&
                k + 2 < wordIdxs.size &&
                toLatLowSr(tokens[wordIdxs[k + 1]].raw) == "da"
        ) {
            detectDaPresent(tokens, wordIdxs, k, wi, out)
        }
        val prepInfo = SR_PREP_CASES[lat]
        if (prepInfo != null && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            if (tokens[wj].primary?.pos in PREP_OBJ_POS) {
                val (gov, gl) = prepInfo
                val pair = "${tok.raw} ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "prep_case_gov",
                        shortLabel = "${tok.raw} +${gov.substringBefore(' ')}",
                        label = "Preposition ${tok.raw} + $gov ($pair)",
                        surface = pair,
                        explanation = "Serbian preposition “${tok.raw}” ($gl) governs $gov.",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
    }

    private fun detectDaPresent(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val maxOff = minOf(6, wordIdxs.size - k)
        for (off in 2 until maxOff) {
            val wk = wordIdxs[k + off]
            val pk = tokens[wk].primary
            if (
                (pk?.pos == "verb" || pk?.pos == "aux") &&
                    toLatLowSr(tokens[wk].raw) !in SR_CLITIC_SLOTS
            ) {
                val surf = (k..k + off).joinToString(" ") { tokens[wordIdxs[it]].raw }
                out +=
                    ClauseBracket(
                        type = "da_present_balkan",
                        shortLabel = "da + pres.",
                        label = "Balkan da + present ($surf)",
                        surface = surf,
                        explanation =
                            "Serbian replaces the infinitive after “${tokens[wi].raw}” with da + conjugated present (“${tokens[wk].raw}”).",
                        startIdx = wi,
                        endIdx = wk,
                    )
                break
            }
        }
    }
}
