package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class HrClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class HrFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal data class HrFallbackRule(
    val suffix: String,
    val features: Map<String, String>,
    val label: String,
)

/**
 * Static Croatian (`hr`) 7-case rules, 6-slot enclitic chain, ijekavian reflex, Future I
 * truncation, construction detectors, and UniMorph feature decoders.
 */
internal object HrGrammarRules {
    val TOKEN_RE_HR =
        Regex(
            """[A-Za-zČĆĐŠŽčćđšž]++(?:-[A-Za-zČĆĐŠŽčćđšž]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zČĆĐŠŽčćđšž]""")

    val HR_FUT_CLITICS: Set<String> = setOf("ću", "ćeš", "će", "ćemo", "ćete")

    val HR_MODALS_HR: Set<String> =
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

    val HR_IJE_WORDS: Set<String> =
        setOf(
            "mlijeko",
            "mlijeka",
            "mlijekom",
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
            "lijepim",
            "uvijek",
            "bijel",
            "bijela",
            "bijelo",
            "bijeli",
            "rijeka",
            "rijeci",
            "rijeku",
            "svijet",
            "svijeta",
            "svijetu",
            "riječ",
            "riječi",
            "cvijet",
            "snijeg",
            "snijega",
            "brijeg",
            "tijelo",
            "smijeh",
            "cijena",
            "cijene",
            "gdje",
            "čovjek",
            "čovjeka",
            "čovječe",
            "pjesma",
            "pjesmu",
            "pjesme",
            "mjesto",
            "mjestu",
            "mjesta",
            "htjeti",
            "vidjeti",
            "željeti",
            "voljeti",
            "razumjeti",
            "živjeti",
            "sjediti",
            "sjesti",
            "vjerovati",
            "djevojka",
            "dječak",
            "tjedan",
            "tjedna",
            "nedjelja",
            "ponedjeljak",
            "srijeda",
            "ljeto",
            "vjetar",
            "ovdje",
            "negdje",
            "nigdje",
            "svugdje",
            "poslije",
            "prije",
            "vijest",
            "vijesti",
            "mjera",
        )

    private val PREP_OBJ_POS = setOf("noun", "pron", "adj", "propn")
    private val CASE_CODES = listOf("NOM", "GEN", "DAT", "ACC", "VOC", "LOC", "ESS", "INS")

    val HR_CLITIC_SLOTS: Map<String, Pair<Int, String>> =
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

    val HR_PREP_CASES: Map<String, Pair<String, String>> =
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
                pokraj|gen|next to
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
                pred|ins (loc) / acc (mot)|before / in front of
                među|ins (loc) / acc (mot)|among
                """
            )
            .associate { p -> p[0] to (p[1] to p[2]) }

    val CLOSED_EXACT_HR: Map<String, HrClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                sam|aux|biti|am / past aux|tense=pres,per=1,num=sg|hr:clitic:cluster,hr:tense:PRS
                si|aux|biti|are (2sg)|tense=pres,per=2,num=sg|hr:clitic:cluster,hr:tense:PRS
                je|aux|biti|is / aux 3sg|tense=pres,per=3,num=sg|hr:clitic:cluster,hr:tense:PRS
                smo|aux|biti|are (1pl)|tense=pres,per=1,num=pl|hr:clitic:cluster,hr:tense:PRS
                ste|aux|biti|are (2pl/Vi)|tense=pres,per=2,num=pl|hr:clitic:cluster,hr:tense:PRS
                su|aux|biti|are (3pl)|tense=pres,per=3,num=pl|hr:clitic:cluster,hr:tense:PRS
                jesam|aux|biti|am (stressed)|tense=pres,per=1,num=sg|hr:tense:PRS
                jesi|aux|biti|are (stressed 2sg)|tense=pres,per=2,num=sg|hr:tense:PRS
                jest|aux|biti|is (stressed)|tense=pres,per=3,num=sg|hr:tense:PRS
                jesmo|aux|biti|are (stressed 1pl)|tense=pres,per=1,num=pl|hr:tense:PRS
                jeste|aux|biti|are (stressed 2pl)|tense=pres,per=2,num=pl|hr:tense:PRS
                jesu|aux|biti|are (stressed 3pl)|tense=pres,per=3,num=pl|hr:tense:PRS
                nisam|aux|biti|am not|tense=pres,per=1,num=sg,polarity=neg|hr:neg:core
                nisi|aux|biti|are not (2sg)|tense=pres,per=2,num=sg,polarity=neg|hr:neg:core
                nije|aux|biti|is not|tense=pres,per=3,num=sg,polarity=neg|hr:neg:core
                nismo|aux|biti|are not (1pl)|tense=pres,per=1,num=pl,polarity=neg|hr:neg:core
                niste|aux|biti|are not (2pl)|tense=pres,per=2,num=pl,polarity=neg|hr:neg:core
                nisu|aux|biti|are not (3pl)|tense=pres,per=3,num=pl,polarity=neg|hr:neg:core
                biti|aux|biti|to be|form=inf|hr:form:NFIN
                bio|aux|biti|was (m.)|tense=past,gen=m,num=sg|hr:tense:PST
                bila|aux|biti|was (f.)|tense=past,gen=f,num=sg|hr:tense:PST
                bilo|aux|biti|was (n.)|tense=past,gen=n,num=sg|hr:tense:PST
                bili|aux|biti|were (m.pl.)|tense=past,num=pl|hr:tense:PST
                bile|aux|biti|were (f.pl.)|tense=past,gen=f,num=pl|hr:tense:PST
                budem|aux|biti|be (fut II 1sg)|tense=pres,per=1,num=sg|hr:tense:FUT
                budeš|aux|biti|be (fut II 2sg)|tense=pres,per=2,num=sg|hr:tense:FUT
                bude|aux|biti|be (fut II 3sg)|tense=pres,per=3,num=sg|hr:tense:FUT
                budemo|aux|biti|be (fut II 1pl)|tense=pres,per=1,num=pl|hr:tense:FUT
                budete|aux|biti|be (fut II 2pl)|tense=pres,per=2,num=pl|hr:tense:FUT
                budu|aux|biti|be (fut II 3pl)|tense=pres,per=3,num=pl|hr:tense:FUT
                bih|aux|biti|would (1sg)|mood=cond,per=1,num=sg|hr:mood:COND,hr:clitic:cluster
                bi|aux|biti|would (2/3)|mood=cond|hr:mood:COND,hr:clitic:cluster
                bismo|aux|biti|would (1pl)|mood=cond,per=1,num=pl|hr:mood:COND,hr:clitic:cluster
                biste|aux|biti|would (2pl/Vi)|mood=cond,per=2,num=pl|hr:mood:COND,hr:clitic:cluster
                ću|aux|htjeti|will (1sg)|tense=fut,per=1,num=sg|hr:tense:FUT,hr:clitic:cluster
                ćeš|aux|htjeti|will (2sg)|tense=fut,per=2,num=sg|hr:tense:FUT,hr:clitic:cluster
                će|aux|htjeti|will (3sg/pl)|tense=fut,per=3|hr:tense:FUT,hr:clitic:cluster
                ćemo|aux|htjeti|will (1pl)|tense=fut,per=1,num=pl|hr:tense:FUT,hr:clitic:cluster
                ćete|aux|htjeti|will (2pl)|tense=fut,per=2,num=pl|hr:tense:FUT,hr:clitic:cluster
                neću|aux|htjeti|won’t / don’t want|tense=fut,per=1,num=sg,polarity=neg|hr:neg:core,hr:tense:FUT
                nećeš|aux|htjeti|won’t (2sg)|tense=fut,per=2,num=sg,polarity=neg|hr:neg:core,hr:tense:FUT
                neće|aux|htjeti|won’t (3sg/pl)|tense=fut,per=3,polarity=neg|hr:neg:core,hr:tense:FUT
                nećemo|aux|htjeti|won’t (1pl)|tense=fut,per=1,num=pl,polarity=neg|hr:neg:core,hr:tense:FUT
                nećete|aux|htjeti|won’t (2pl)|tense=fut,per=2,num=pl,polarity=neg|hr:neg:core,hr:tense:FUT
                hoću|aux|htjeti|want / will (1sg)|tense=pres,per=1,num=sg|hr:tense:PRS
                hoćeš|aux|htjeti|want / will (2sg)|tense=pres,per=2,num=sg|hr:tense:PRS
                hoće|aux|htjeti|want / will (3sg)|tense=pres,per=3,num=sg|hr:tense:PRS
                hoćemo|aux|htjeti|want (1pl)|tense=pres,per=1,num=pl|hr:tense:PRS
                hoćete|aux|htjeti|want (2pl)|tense=pres,per=2,num=pl|hr:tense:PRS
                se|pron|sebe|self / each other|case=acc,refl=yes|hr:clitic:cluster,hr:pron:core
                ja|pron|ja|I|case=nom,per=1,num=sg|hr:pron:core,hr:case:NOM
                ti|pron|ti|you (sg.) / to you|per=2,num=sg|hr:pron:core
                on|pron|on|he|case=nom,per=3,num=sg,gen=m|hr:pron:core,hr:case:NOM
                ona|pron|on|she|case=nom,per=3,num=sg,gen=f|hr:pron:core,hr:case:NOM
                ono|pron|on|it|case=nom,per=3,num=sg,gen=n|hr:pron:core,hr:case:NOM
                mi|pron|mi|we / to me|per=1|hr:clitic:cluster,hr:pron:core
                vi|pron|vi|you (pl./polite Vi)|case=nom,per=2,num=pl|hr:pron:core,hr:case:NOM
                oni|pron|on|they (m.)|case=nom,per=3,num=pl|hr:pron:core,hr:case:NOM
                one|pron|on|they (f.)|case=nom,per=3,num=pl,gen=f|hr:pron:core,hr:case:NOM
                me|pron|ja|me (acc.)|case=acc,per=1,num=sg|hr:clitic:cluster,hr:case:ACC
                mene|pron|ja|me (gen./acc.)|case=gen,per=1,num=sg|hr:pron:core,hr:case:GEN
                meni|pron|ja|to me (dat./loc.)|case=dat,per=1,num=sg|hr:pron:core,hr:case:DAT
                mnom|pron|ja|with me (ins.)|case=ins,per=1,num=sg|hr:pron:core,hr:case:INS
                te|pron|ti|you (acc.)|case=acc,per=2,num=sg|hr:clitic:cluster,hr:case:ACC
                tebe|pron|ti|you (gen./acc.)|case=gen,per=2,num=sg|hr:pron:core,hr:case:GEN
                tebi|pron|ti|to you (dat./loc.)|case=dat,per=2,num=sg|hr:pron:core,hr:case:DAT
                tobom|pron|ti|with you (ins.)|case=ins,per=2,num=sg|hr:pron:core,hr:case:INS
                ga|pron|on|him / it (acc.)|case=acc,per=3,num=sg|hr:clitic:cluster,hr:case:ACC
                mu|pron|on|to him / it (dat.)|case=dat,per=3,num=sg|hr:clitic:cluster,hr:case:DAT
                ju|pron|on|her (acc. before je)|case=acc,per=3,num=sg,gen=f|hr:clitic:cluster,hr:case:ACC
                joj|pron|on|to her (dat.)|case=dat,per=3,num=sg,gen=f|hr:clitic:cluster,hr:case:DAT
                njega|pron|on|him (gen./acc.)|case=gen,per=3,num=sg|hr:pron:core,hr:case:GEN
                njemu|pron|on|to him (dat./loc.)|case=dat,per=3,num=sg|hr:pron:core,hr:case:DAT
                njim|pron|on|with him (ins.)|case=ins,per=3,num=sg|hr:pron:core,hr:case:INS
                njom|pron|on|with her (ins.)|case=ins,per=3,num=sg,gen=f|hr:pron:core,hr:case:INS
                nas|pron|mi|us (gen./acc.)|case=acc,per=1,num=pl|hr:clitic:cluster,hr:case:ACC
                nam|pron|mi|to us (dat.)|case=dat,per=1,num=pl|hr:clitic:cluster,hr:case:DAT
                nama|pron|mi|to/with us|case=dat,per=1,num=pl|hr:pron:core,hr:case:DAT
                vas|pron|vi|you (pl./Vi acc.)|case=acc,per=2,num=pl|hr:clitic:cluster,hr:case:ACC
                vam|pron|vi|to you (pl./Vi dat.)|case=dat,per=2,num=pl|hr:clitic:cluster,hr:case:DAT
                vama|pron|vi|to/with you (pl.)|case=dat,per=2,num=pl|hr:pron:core,hr:case:DAT
                ih|pron|on|them (acc.)|case=acc,per=3,num=pl|hr:clitic:cluster,hr:case:ACC
                im|pron|on|to them (dat.)|case=dat,per=3,num=pl|hr:clitic:cluster,hr:case:DAT
                njima|pron|on|to/with them|case=dat,per=3,num=pl|hr:pron:core,hr:case:DAT
                to|det|taj|this / that / it|case=nom,gen=n,num=sg|hr:pron:core
                taj|det|taj|that (m.)|case=nom,gen=m,num=sg|hr:pron:core
                ta|det|taj|that (f.)|case=nom,gen=f,num=sg|hr:pron:core
                ovaj|det|ovaj|this (m.)|case=nom,gen=m,num=sg|hr:pron:core
                ova|det|ovaj|this (f.)|case=nom,gen=f,num=sg|hr:pron:core
                ovo|det|ovaj|this (n.)|case=nom,gen=n,num=sg|hr:pron:core
                što|pron|što|what / that||hr:pron:core
                tko|pron|tko|who|case=nom|hr:pron:core
                čemu|pron|što|what (dat./loc.)|case=loc|hr:case:LOC,hr:pron:core
                čega|pron|što|what (gen.)|case=gen|hr:case:GEN,hr:pron:core
                koji|det|koji|which / who|case=nom,gen=m|hr:pron:core
                koja|det|koji|which / who (f.)|case=nom,gen=f|hr:pron:core
                koje|det|koji|which (n./pl.)||hr:pron:core
                svoj|det|svoj|one’s own|case=nom,gen=m|hr:pron:core
                svoju|det|svoj|one’s own (f.acc)|case=acc,gen=f|hr:pron:core,hr:case:ACC
                svoje|det|svoj|one’s own (n./pl.)||hr:pron:core
                moj|det|moj|my|case=nom,gen=m|hr:pron:core
                moja|det|moj|my (f.)|case=nom,gen=f|hr:pron:core
                moje|det|moj|my (n./pl.)||hr:pron:core
                sve|det|sav|all / everything||hr:pron:core
                svi|det|sav|everyone / all (m.pl)|num=pl|hr:pron:core
                u|prep|u|in / into|gov_case=loc/acc|hr:prep:core
                na|prep|na|on / to / at|gov_case=loc/acc|hr:prep:core
                iz|prep|iz|from / out of|gov_case=gen|hr:prep:core
                od|prep|od|from / than|gov_case=gen|hr:prep:core
                do|prep|do|to / until|gov_case=gen|hr:prep:core
                bez|prep|bez|without|gov_case=gen|hr:prep:core
                kod|prep|kod|at (someone’s)|gov_case=gen|hr:prep:core
                zbog|prep|zbog|because of|gov_case=gen|hr:prep:core
                za|prep|za|for / behind|gov_case=acc/ins|hr:prep:core
                s|prep|s|with|gov_case=ins|hr:prep:core
                sa|prep|s|with|gov_case=ins|hr:prep:core
                o|prep|o|about|gov_case=loc|hr:prep:core
                po|prep|po|along / by / per|gov_case=loc/acc|hr:prep:core
                pri|prep|pri|at / near|gov_case=loc|hr:prep:core
                k|prep|k|toward|gov_case=dat|hr:prep:core
                ka|prep|k|toward|gov_case=dat|hr:prep:core
                prema|prep|prema|toward / according to|gov_case=dat|hr:prep:core
                kroz|prep|kroz|through|gov_case=acc|hr:prep:core
                uz|prep|uz|along / beside|gov_case=acc|hr:prep:core
                pred|prep|pred|before / in front|gov_case=ins/acc|hr:prep:core
                pod|prep|pod|under|gov_case=ins/acc|hr:prep:core
                nad|prep|nad|above|gov_case=ins/acc|hr:prep:core
                među|prep|među|among|gov_case=ins/acc|hr:prep:core
                između|prep|između|between|gov_case=gen|hr:prep:core
                prije|prep|prije|before / ago|gov_case=gen|hr:prep:core,hr:phon:ije_je
                poslije|prep|poslije|after|gov_case=gen|hr:prep:core,hr:phon:ije_je
                i|conj|i|and||hr:conj:core
                a|conj|a|and / whereas||hr:conj:core
                ali|conj|ali|but||hr:conj:core
                ili|conj|ili|or||hr:conj:core
                ni|conj|ni|neither / nor||hr:neg:core
                da|conj_sub|da|that / to / yes||hr:conj:core
                jer|conj_sub|jer|because||hr:conj:core
                kad|conj_sub|kad|when||hr:conj:core
                kada|conj_sub|kada|when||hr:conj:core
                ako|conj_sub|ako|if||hr:conj:core
                iako|conj_sub|iako|although||hr:conj:core
                dok|conj_sub|dok|while / until||hr:conj:core
                kako|adv|kako|how / as||hr:pos:adv
                li|part|li|question particle|mood=int|hr:clitic:cluster
                ne|part|ne|not / no|polarity=neg|hr:neg:core
                nema|verb|nemati|there isn’t / lacks|tense=pres,per=3,num=sg,polarity=neg|hr:neg:core
                nemam|verb|nemati|I don’t have|tense=pres,per=1,num=sg,polarity=neg|hr:neg:core
                ima|verb|imati|has / there is|tense=pres,per=3,num=sg|hr:tense:PRS
                imam|verb|imati|I have|tense=pres,per=1,num=sg|hr:tense:PRS
                gdje|adv|gdje|where||hr:phon:ije_je,hr:pos:adv
                ovdje|adv|ovdje|here||hr:phon:ije_je,hr:pos:adv
                uvijek|adv|uvijek|always||hr:phon:ije_je,hr:pos:adv
                danas|adv|danas|today||hr:pos:adv
                sutra|adv|sutra|tomorrow||hr:pos:adv
                jučer|adv|jučer|yesterday||hr:pos:adv
                sada|adv|sada|now||hr:pos:adv
                sad|adv|sad|now||hr:pos:adv
                već|adv|već|already||hr:pos:adv
                još|adv|još|still / more||hr:pos:adv
                samo|adv|samo|only / just||hr:pos:adv
                jako|adv|jako|very / strongly||hr:pos:adv
                puno|adv|puno|a lot / much||hr:pos:adv
                dobro|adv|dobro|well / okay||hr:pos:adv
                hvala|intj|hvala|thank you||hr:pos:adv
                molim|verb|moliti|please / you’re welcome|tense=pres,per=1,num=sg|hr:tense:PRS
                bok|intj|bok|hi / bye||hr:pos:adv
                frka|noun|frka|fuss / trouble (colloq.)|case=nom,gen=f,num=sg|hr:pos:noun
                frke|noun|frka|fuss / trouble (gen.)|case=gen,gen=f,num=sg|hr:case:GEN,hr:pos:noun
                """
            )
            .associate { p ->
                p[0] to
                    HrClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = if (p[5].isEmpty()) emptyList() else p[5].split(','),
                    )
            }

    val CASE_FALLBACK_HR: List<HrFallbackRule> =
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
            .map { p -> HrFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1]), p[2]) }

    fun foldHr(s: String): String =
        V2GrammarPackEngine.stripNonSpacingMarks(s.lowercase(Locale.ROOT).trim().replace("đ", "d"))

    fun isIjekavianHr(word: String): Boolean {
        val low = word.lowercase(Locale.ROOT)
        return low in HR_IJE_WORDS || "ije" in low
    }

    fun humanHrFeats(feats: String, aspect: String = ""): HrFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NFIN" in parts) {
            f["form"] = "inf"
            cards += "hr:form:NFIN"
        }
        for (c in CASE_CODES) {
            if (c in parts) {
                val cc = if (c == "ESS") "LOC" else c
                f["case"] = cc.lowercase(Locale.ROOT)
                cards += "hr:case:$cc"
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
        return HrFeatResult(f, cards, lbl)
    }

    private fun applyVerbAndAgrFeats(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "hr:mood:IMP"
        } else if ("COND" in parts) {
            f["mood"] = "cond"
            cards += "hr:mood:COND"
        }
        when {
            "PST" in parts || "V.PTCP" in parts -> {
                f["tense"] = "past"
                cards += "hr:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "hr:tense:FUT"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "hr:tense:PRS"
            }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cards += "hr:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cards += "hr:asp:IPFV"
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
            if (tokens[wordIdxs[i]].raw.lowercase(Locale.ROOT) in HR_CLITIC_SLOTS) {
                var j = i
                val chain = mutableListOf<Int>()
                while (
                    j < wordIdxs.size &&
                        tokens[wordIdxs[j]].raw.lowercase(Locale.ROOT) in HR_CLITIC_SLOTS
                ) {
                    chain += wordIdxs[j]
                    j++
                }
                if (chain.size >= 2) {
                    val surf = chain.joinToString(" ") { tokens[it].raw }
                    val slots =
                        chain.joinToString(" → ") { idx ->
                            val r = tokens[idx].raw
                            val desc = HR_CLITIC_SLOTS[r.lowercase(Locale.ROOT)]?.second.orEmpty()
                            "$r ($desc)"
                        }
                    out +=
                        ClauseBracket(
                            type = "enclitic_cluster",
                            shortLabel = "enclitic chain",
                            label = "Croatian enclitic cluster ($surf)",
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
                    type = "vocative_address",
                    shortLabel = "vocative",
                    label = "Vocative direct address (${tok.raw})",
                    surface = tok.raw,
                    explanation =
                        "Croatian actively inflects “${p.lemma}” into Vocative (“${tok.raw}”) when calling someone directly.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (low in HR_FUT_CLITICS) {
            detectFutureI(tokens, wordIdxs, k, wi, out)
        }
        if (low in HR_MODALS_HR && k + 1 < wordIdxs.size) {
            detectModalClause(tokens, wordIdxs, k, wi, out)
        }
        val prepInfo = HR_PREP_CASES[low]
        if (prepInfo != null && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            if (tokens[wj].primary?.pos in PREP_OBJ_POS) {
                val (gov, gl) = prepInfo
                val pair = "${tok.raw} ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "prep_case_gov",
                        shortLabel = "$low +${gov.substringBefore(' ')}",
                        label = "Preposition $low + $gov ($pair)",
                        surface = pair,
                        explanation = "Croatian preposition “$low” ($gl) governs $gov.",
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
                    type = "future_i_hr",
                    shortLabel = "Future I",
                    label = "Croatian Future I ($pair)",
                    surface = pair,
                    explanation =
                        "Infinitive + future enclitic written as two words (dropping -i from -ti: radit ću).",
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
                        type = "future_i_hr",
                        shortLabel = "Future I",
                        label = "Croatian Future I (${tokens[wi].raw} … ${tokens[wj].raw})",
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
        val p2 = tokens[wj].primary
        if (p2?.features?.get("form") == "inf") {
            val pair = "${tokens[wi].raw} ${tokens[wj].raw}"
            out +=
                ClauseBracket(
                    type = "modal_infinitive_hr",
                    shortLabel = "modal+inf",
                    label = "Croatian modal + infinitive ($pair)",
                    surface = pair,
                    explanation =
                        "Standard Croatian pairs modals directly with an infinitive (preferring infinitive over Balkan da + present).",
                    startIdx = wi,
                    endIdx = wj,
                )
        } else if (tokens[wj].raw.lowercase(Locale.ROOT) == "da" && k + 2 < wordIdxs.size) {
            val wk = wordIdxs[k + 2]
            val span = "${tokens[wi].raw} da ${tokens[wk].raw}"
            out +=
                ClauseBracket(
                    type = "da_present_clause",
                    shortLabel = "da + pres.",
                    label = "da-clause ($span)",
                    surface = span,
                    explanation =
                        "Subordinate da + finite verb construction (used in Croatian especially when subjects switch or in Balkan-influenced speech).",
                    startIdx = wi,
                    endIdx = wk,
                )
        }
    }
}
