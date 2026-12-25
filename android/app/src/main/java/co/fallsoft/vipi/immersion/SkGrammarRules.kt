package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class SkClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class SkFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal data class SkFallbackRule(
    val suffix: String,
    val features: Map<String, String>,
    val label: String,
    val infEnds: List<String> = emptyList(),
)

/**
 * Static Slovak (`sk`) phonology (rhythmic shortening law), Wackernagel clitic chains, closed-class
 * lexicon, construction detectors, and UniMorph feature decoders.
 */
internal object SkGrammarRules {
    val TOKEN_RE_SK =
        Regex(
            """[A-Za-zÁÄČĎÉÍĹĽŇÓÔŔŠŤÚÝŽáäčďéíĺľňóôŕšťúýž]++(?:-[A-Za-zÁÄČĎÉÍĹĽŇÓÔŔŠŤÚÝŽáäčďéíĺľňóôŕšťúýž]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zÁÄČĎÉÍĹĽŇÓÔŔŠŤÚÝŽáäčďéíĺľňóôŕšťúýž]""")

    private val SK_LONG_VOWEL_RE = Regex("""(?:ia|ie|iu|[áéíóúýŕĺô])""", RegexOption.IGNORE_CASE)
    private val SK_RHYTHMIC_SHORT_RE =
        Regex(
            """(?:ia|ie|iu|[áéíóúýŕĺô])[bcčdďfghjklľmnňpqrŕsštťvwxzž]{1,4}(?:y|a|e|u|am|as|ame|ate|em|es|i)$""",
            RegexOption.IGNORE_CASE,
        )
    private val LONG_ENDINGS = listOf("ý", "á", "é", "í", "ú")
    private val FUT_BUDEM_FORMS = setOf("budem", "budeš", "bude", "budeme", "budete", "budú")
    private val COND_TRIGGERS = setOf("by", "aby", "keby")
    private val PREP_OBJ_POS = setOf("noun", "pron", "adj", "propn")
    private val CASE_CODES = listOf("NOM", "GEN", "DAT", "ACC", "LOC", "INS")

    val SK_CLITIC_SLOTS: Map<String, Pair<Int, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                som|1|aux 1sg
                si|1|aux 2sg / refl.dat
                sme|1|aux 1pl
                ste|1|aux 2pl
                by|1|cond.
                sa|2|refl.acc
                mi|3|dat 1sg
                ti|3|dat 2sg
                mu|3|dat 3m/n
                jej|3|dat 3f
                nám|3|dat 1pl
                vám|3|dat 2pl
                im|3|dat 3pl
                ma|4|acc 1sg
                ťa|4|acc 2sg
                ho|4|acc 3m/n
                ju|4|acc 3f
                nás|4|acc 1pl
                vás|4|acc 2pl
                ich|4|acc 3pl
                """
            )
            .associate { p -> p[0] to (p[1].toInt() to p[2]) }

    val SK_PREP_CASES: Map<String, Pair<String, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                v|loc (place) / acc (day)|in / on
                vo|loc (place) / acc (day)|in / on
                na|loc (place) / acc (motion)|on / to / at
                z|gen|from / out of
                zo|gen|from / out of
                do|gen|into / to / until
                od|gen|from / since
                bez|gen|without
                u|gen|at (someone’s)
                okolo|gen|around
                počas|gen|during
                blízko|gen|near
                vedľa|gen|next to
                namiesto|gen|instead of
                k|dat|to / toward
                ku|dat|to / toward
                kvôli|dat|because of
                proti|dat|against
                napriek|dat|despite
                pre|acc|for / because of
                cez|acc|through / across
                o|loc (about) / acc (by)|about / at
                pri|loc|near / at
                po|loc (after) / acc (up to)|after / along
                s|ins|with
                so|ins|with
                medzi|ins (loc) / acc (mot)|between
                pod|ins (loc) / acc (mot)|under
                nad|ins (loc) / acc (mot)|above
                pred|ins (loc) / acc (mot)|before / in front of
                za|ins (loc) / acc (for/behind)|behind / for
                """
            )
            .associate { p -> p[0] to (p[1] to p[2]) }

    val CLOSED_EXACT_SK: Map<String, SkClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                som|aux|byť|am / past aux|tense=pres,per=1,num=sg|sk:clitic:wackernagel,sk:tense:PRS
                si|aux|byť|are / refl.dat|tense=pres,per=2,num=sg|sk:clitic:wackernagel,sk:tense:PRS
                je|aux|byť|is|tense=pres,per=3,num=sg|sk:tense:PRS
                sme|aux|byť|are (1pl)|tense=pres,per=1,num=pl|sk:clitic:wackernagel,sk:tense:PRS
                ste|aux|byť|are (2pl/Vy)|tense=pres,per=2,num=pl|sk:clitic:wackernagel,sk:politeness:vykanie
                sú|aux|byť|are (3pl)|tense=pres,per=3,num=pl|sk:tense:PRS
                byť|aux|byť|to be|form=inf|sk:form:NFIN
                bol|aux|byť|was (m.)|tense=past,gen=m,num=sg|sk:tense:PST
                bola|aux|byť|was (f.)|tense=past,gen=f,num=sg|sk:tense:PST
                bolo|aux|byť|was (n.)|tense=past,gen=n,num=sg|sk:tense:PST
                boli|aux|byť|were (pl.)|tense=past,num=pl|sk:tense:PST
                budem|aux|byť|will (1sg)|tense=fut,per=1,num=sg|sk:tense:FUT
                budeš|aux|byť|will (2sg)|tense=fut,per=2,num=sg|sk:tense:FUT
                bude|aux|byť|will (3sg)|tense=fut,per=3,num=sg|sk:tense:FUT
                budeme|aux|byť|will (1pl)|tense=fut,per=1,num=pl|sk:tense:FUT
                budete|aux|byť|will (2pl)|tense=fut,per=2,num=pl|sk:tense:FUT
                budú|aux|byť|will (3pl)|tense=fut,per=3,num=pl|sk:tense:FUT
                by|aux|by|would (cond.)|mood=cond|sk:mood:COND,sk:clitic:wackernagel
                sa|pron|sa|self / each other|case=acc,refl=yes|sk:clitic:wackernagel,sk:pron:core
                ja|pron|ja|I|case=nom,per=1,num=sg|sk:pron:core,sk:case:NOM
                ty|pron|ty|you (sg.)|case=nom,per=2,num=sg|sk:pron:core,sk:case:NOM
                on|pron|on|he|case=nom,per=3,num=sg,gen=m|sk:pron:core,sk:case:NOM
                ona|pron|ona|she|case=nom,per=3,num=sg,gen=f|sk:pron:core,sk:case:NOM
                ono|pron|ono|it|case=nom,per=3,num=sg,gen=n|sk:pron:core,sk:case:NOM
                my|pron|my|we|case=nom,per=1,num=pl|sk:pron:core,sk:case:NOM
                vy|pron|vy|you (pl./formal)|case=nom,per=2,num=pl|sk:politeness:vykanie,sk:pron:core
                oni|pron|oni|they (m.anim.)|case=nom,per=3,num=pl|sk:pron:core,sk:case:NOM
                ony|pron|ony|they (f./n./inan.)|case=nom,per=3,num=pl|sk:pron:core,sk:case:NOM
                ma|pron|ja|me (acc.)|case=acc,per=1,num=sg|sk:clitic:wackernagel,sk:case:ACC
                mňa|pron|ja|me (gen./acc.)|case=gen,per=1,num=sg|sk:pron:core,sk:case:GEN
                mi|pron|ja|to me (dat.)|case=dat,per=1,num=sg|sk:clitic:wackernagel,sk:case:DAT
                mne|pron|ja|to me (dat./loc.)|case=dat,per=1,num=sg|sk:pron:core,sk:case:DAT
                mnou|pron|ja|with me (ins.)|case=ins,per=1,num=sg|sk:pron:core,sk:case:INS
                ťa|pron|ty|you (acc.)|case=acc,per=2,num=sg|sk:clitic:wackernagel,sk:case:ACC
                teba|pron|ty|you (gen./acc.)|case=gen,per=2,num=sg|sk:pron:core,sk:case:GEN
                ti|pron|ty|to you (dat.)|case=dat,per=2,num=sg|sk:clitic:wackernagel,sk:case:DAT
                tebe|pron|ty|to you (dat./loc.)|case=dat,per=2,num=sg|sk:pron:core,sk:case:DAT
                tebou|pron|ty|with you (ins.)|case=ins,per=2,num=sg|sk:pron:core,sk:case:INS
                ho|pron|on|him / it (acc.)|case=acc,per=3,num=sg|sk:clitic:wackernagel,sk:case:ACC
                mu|pron|on|to him / it (dat.)|case=dat,per=3,num=sg|sk:clitic:wackernagel,sk:case:DAT
                jeho|det|jeho|his / its|per=3,num=sg|sk:pron:core
                ju|pron|ona|her (acc.)|case=acc,per=3,num=sg,gen=f|sk:clitic:wackernagel,sk:case:ACC
                jej|pron|ona|her / to her|case=dat,per=3,num=sg,gen=f|sk:pron:core,sk:case:DAT
                ním|pron|on|with him (ins.)|case=ins,per=3,num=sg|sk:pron:core,sk:case:INS
                ňou|pron|ona|with her (ins.)|case=ins,per=3,num=sg|sk:pron:core,sk:case:INS
                nás|pron|my|us (gen./acc.)|case=acc,per=1,num=pl|sk:pron:core,sk:case:ACC
                nám|pron|my|to us (dat.)|case=dat,per=1,num=pl|sk:clitic:wackernagel,sk:case:DAT
                vás|pron|vy|you (pl./Vy acc.)|case=acc,per=2,num=pl|sk:politeness:vykanie,sk:case:ACC
                vám|pron|vy|to you (pl./Vy dat.)|case=dat,per=2,num=pl|sk:politeness:vykanie,sk:case:DAT
                ich|pron|oni|them / their|case=acc,per=3,num=pl|sk:pron:core,sk:case:ACC
                im|pron|oni|to them (dat.)|case=dat,per=3,num=pl|sk:clitic:wackernagel,sk:case:DAT
                to|pron|ten|this / that / it|case=nom,gen=n,num=sg|sk:pron:core
                ten|det|ten|this / that (m.)|case=nom,gen=m,num=sg|sk:pron:core
                tá|det|ten|this / that (f.)|case=nom,gen=f,num=sg|sk:pron:core
                tí|det|ten|those (m.anim.)|case=nom,num=pl|sk:pron:core
                tie|det|ten|those (pl.)|case=nom,num=pl|sk:pron:core
                tento|det|tento|this (m.)|case=nom,gen=m,num=sg|sk:pron:core
                táto|det|tento|this (f.)|case=nom,gen=f,num=sg|sk:pron:core
                toto|det|tento|this (n.)|case=nom,gen=n,num=sg|sk:pron:core
                čo|pron|čo|what / that||sk:pron:core
                kto|pron|kto|who|case=nom|sk:pron:core
                ktorý|det|ktorý|which / who|case=nom,gen=m,num=sg|sk:pron:core
                ktorá|det|ktorý|which / who (f.)|case=nom,gen=f,num=sg|sk:pron:core
                ktoré|det|ktorý|which (n./pl.)|case=nom|sk:pron:core
                svoj|det|svoj|one’s own|case=nom,gen=m|sk:pron:core
                svoju|det|svoj|one’s own (f.acc)|case=acc,gen=f|sk:pron:core,sk:case:ACC
                svoje|det|svoj|one’s own (n./pl.)||sk:pron:core
                môj|det|môj|my|case=nom,gen=m|sk:pron:core
                moja|det|môj|my (f.)|case=nom,gen=f|sk:pron:core
                moje|det|môj|my (n./pl.)||sk:pron:core
                tvoj|det|tvoj|your|case=nom,gen=m|sk:pron:core
                náš|det|náš|our|case=nom,gen=m|sk:pron:core
                váš|det|váš|your (pl./Vy)|case=nom,gen=m|sk:politeness:vykanie,sk:pron:core
                nič|pron|nič|nothing||sk:neg:prefix,sk:pron:core
                nikto|pron|nikto|nobody|case=nom|sk:neg:prefix,sk:pron:core
                nikoho|pron|nikto|nobody (gen/acc)|case=acc|sk:neg:prefix,sk:case:ACC
                všetko|det|všetok|everything|gen=n,num=sg|sk:pron:core
                všetci|det|všetok|everyone (pl.)|num=pl|sk:pron:core
                v|prep|v|in / at|gov_case=loc/acc|sk:prep:core
                vo|prep|v|in / at|gov_case=loc/acc|sk:prep:core
                na|prep|na|on / to / at|gov_case=loc/acc|sk:prep:core
                z|prep|z|from / out of|gov_case=gen|sk:prep:core
                zo|prep|z|from / out of|gov_case=gen|sk:prep:core
                do|prep|do|into / to|gov_case=gen|sk:prep:core
                od|prep|od|from / since|gov_case=gen|sk:prep:core
                bez|prep|bez|without|gov_case=gen|sk:prep:core
                u|prep|u|at / by|gov_case=gen|sk:prep:core
                k|prep|k|to / toward|gov_case=dat|sk:prep:core
                ku|prep|k|to / toward|gov_case=dat|sk:prep:core
                kvôli|prep|kvôli|because of|gov_case=dat|sk:prep:core
                pre|prep|pre|for|gov_case=acc|sk:prep:core
                cez|prep|cez|through / across|gov_case=acc|sk:prep:core
                o|prep|o|about / at|gov_case=loc/acc|sk:prep:core
                pri|prep|pri|near / at|gov_case=loc|sk:prep:core
                po|prep|po|after / along|gov_case=loc/acc|sk:prep:core
                s|prep|s|with|gov_case=ins|sk:prep:core
                so|prep|s|with|gov_case=ins|sk:prep:core
                za|prep|za|behind / for|gov_case=ins/acc|sk:prep:core
                pred|prep|pred|before / in front|gov_case=ins/acc|sk:prep:core
                pod|prep|pod|under|gov_case=ins/acc|sk:prep:core
                nad|prep|nad|above|gov_case=ins/acc|sk:prep:core
                medzi|prep|medzi|between / among|gov_case=ins/acc|sk:prep:core
                proti|prep|proti|against|gov_case=dat|sk:prep:core
                a|conj|a|and||sk:conj:core
                i|conj|i|and / also||sk:conj:core
                ale|conj|ale|but||sk:conj:core
                alebo|conj|alebo|or||sk:conj:core
                ani|part|ani|neither / not even||sk:neg:prefix
                že|conj_sub|že|that||sk:conj:core
                aby|conj_sub|aby|so that / in order to|mood=cond|sk:conj:core,sk:mood:COND
                keď|conj_sub|keď|when / if||sk:conj:core
                ak|conj_sub|ak|if||sk:conj:core
                lebo|conj_sub|lebo|because||sk:conj:core
                pretože|conj_sub|pretože|because||sk:conj:core
                hoci|conj_sub|hoci|although||sk:conj:core
                keby|conj_sub|keby|if (hypothetical)|mood=cond|sk:conj:core,sk:mood:COND
                ako|conj_sub|ako|how / as / like||sk:conj:core
                nie|part|nie|no / not|polarity=neg|sk:neg:prefix
                áno|part|áno|yes||sk:pos:adv
                aj|part|aj|also / too||sk:pos:adv
                už|adv|už|already||sk:pos:adv
                ešte|adv|ešte|still / yet / more||sk:pos:adv
                len|part|len|only / just||sk:pos:adv
                iba|part|iba|only||sk:pos:adv
                veľmi|adv|veľmi|very||sk:pos:adv
                tu|adv|tu|here||sk:pos:adv
                tam|adv|tam|there||sk:pos:adv
                teraz|adv|teraz|now||sk:pos:adv
                dnes|adv|dnes|today||sk:pos:adv
                zajtra|adv|zajtra|tomorrow||sk:pos:adv
                včera|adv|včera|yesterday||sk:pos:adv
                kde|adv|kde|where||sk:pos:adv
                kedy|adv|kedy|when?||sk:pos:adv
                prečo|adv|prečo|why||sk:pos:adv
                tak|adv|tak|so / thus||sk:pos:adv
                dobre|adv|dobre|well / okay||sk:pos:adv
                prosím|verb|prosiť|please / I ask|tense=pres,per=1,num=sg|sk:politeness:vykanie,sk:tense:PRS
                ďakujem|verb|ďakovať|thank you|tense=pres,per=1,num=sg|sk:politeness:vykanie,sk:tense:PRS
                prepáčte|verb|prepáčiť|excuse me (Vy)|mood=imp,per=2,num=pl|sk:politeness:vykanie,sk:mood:IMP
                ahoj|intj|ahoj|hi / bye||sk:pos:adv
                """
            )
            .associate { p ->
                p[0] to
                    SkClosedSpec(
                        pos = p[1],
                        lemma = p[2],
                        gloss = p[3],
                        features = V2GrammarPackEngine.parseFeatMap(p[4]),
                        cardIds = if (p[5].isEmpty()) emptyList() else p[5].split(','),
                    )
            }

    val ADJ_FALLBACK_SK: List<SkFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ého|case=gen,num=sg|gen.sg
                ému|case=dat,num=sg|dat.sg
                ých|case=gen,num=pl|gen/loc.pl
                ými|case=ins,num=pl|ins.pl
                ou|case=ins,gen=f,num=sg|f.ins
                ej|case=gen,gen=f,num=sg|f.gen/dat/loc
                ú|case=acc,gen=f,num=sg|f.acc
                á|case=nom,gen=f,num=sg|f.nom
                é|case=nom,gen=n,num=sg|n.nom
                ím|case=ins,num=sg|ins.sg
                """
            )
            .map { p -> SkFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1]), p[2]) }

    val NOUN_FALLBACK_SK: List<SkFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ami|case=ins,num=pl|ins.pl
                och|case=loc,num=pl|loc.pl
                om|case=ins,num=sg|ins/dat
                ovi|case=dat,num=sg,gen=m|m.dat/loc
                ov|case=gen,num=pl|gen.pl
                mi|case=ins,num=pl|ins.pl
                ach|case=loc,num=pl|loc.pl
                ám|case=dat,num=pl|dat.pl
                ou|case=ins,gen=f,num=sg|f.ins
                y|case=gen,num=sg|gen/pl
                u|case=acc,num=sg|acc/dat
                e|case=loc,num=sg|loc/dat
                a|case=gen,num=sg|gen/acc
                i|case=loc,num=sg|loc/nom.pl
                """
            )
            .map { p -> SkFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1]), p[2]) }

    val PAST_FALLBACK_SK: List<SkFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                li|tense=past,num=pl|past pl
                la|tense=past,gen=f,num=sg|past f
                lo|tense=past,gen=n,num=sg|past n
                l|tense=past,gen=m,num=sg|past m
                """
            )
            .map { p -> SkFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1]), p[2]) }

    val VERB_FALLBACK_SK: List<SkFallbackRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ame|tense=pres,per=1,num=pl|1pl pres|at
                ate|tense=pres,per=2,num=pl|2pl pres|at
                aju|tense=pres,per=3,num=pl|3pl pres|at
                ajte|mood=imp,per=2,num=pl|2pl imp|at
                aj|mood=imp,per=2,num=sg|2sg imp|at
                am|tense=pres,per=1,num=sg|1sg pres|at
                as|tense=pres,per=2,num=sg|2sg pres|at
                ime|tense=pres,per=1,num=pl|1pl pres|it,iet
                ite|tense=pres,per=2,num=pl|2pl pres|it,iet
                im|tense=pres,per=1,num=sg|1sg pres|it,iet
                is|tense=pres,per=2,num=sg|2sg pres|it,iet
                ujeme|tense=pres,per=1,num=pl|1pl pres|ovat
                ujem|tense=pres,per=1,num=sg|1sg pres|ovat
                uju|tense=pres,per=3,num=pl|3pl pres|ovat
                eme|tense=pres,per=1,num=pl|1pl pres|at,et,it
                em|tense=pres,per=1,num=sg|1sg pres|at,et,it
                """
            )
            .map { p ->
                SkFallbackRule(p[0], V2GrammarPackEngine.parseFeatMap(p[1]), p[2], p[3].split(','))
            }

    fun foldSk(s: String): String =
        V2GrammarPackEngine.stripNonSpacingMarks(s.lowercase(Locale.ROOT).trim())

    fun hasRhythmicShorteningSk(word: String, pos: String): Boolean {
        val low = word.lowercase(Locale.ROOT)
        if (low.length < 4 || pos !in setOf("adj", "verb", "noun")) return false
        if (!SK_LONG_VOWEL_RE.containsMatchIn(low.dropLast(1))) return false
        if (LONG_ENDINGS.any { low.endsWith(it) }) return false
        return SK_RHYTHMIC_SHORT_RE.containsMatchIn(low)
    }

    fun humanSkFeats(feats: String, aspect: String = ""): SkFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NFIN" in parts) {
            f["form"] = "inf"
            cards += "sk:form:NFIN"
        }
        for (c in CASE_CODES) {
            if (c in parts) {
                f["case"] = c.lowercase(Locale.ROOT)
                cards += "sk:case:$c"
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
        return SkFeatResult(f, cards, lbl)
    }

    private fun applyVerbAndAgrFeats(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "sk:mood:IMP"
        } else if ("COND" in parts) {
            f["mood"] = "cond"
            cards += "sk:mood:COND"
        }
        when {
            "PST" in parts || "V.PTCP" in parts -> {
                f["tense"] = "past"
                cards += "sk:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "sk:tense:FUT"
            }
            "PRS" in parts ->
                if (aspect == "pfv") {
                    f["tense"] = "fut"
                    cards += "sk:tense:FUT"
                } else {
                    f["tense"] = "pres"
                    cards += "sk:tense:PRS"
                }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cards += "sk:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cards += "sk:asp:IPFV"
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
    ): MutableList<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        detectCliticChains(tokens, wordIdxs, out)
        for ((k, wi) in wordIdxs.withIndex()) {
            detectTokenConstructions(tokens, wordIdxs, k, wi, out)
        }
        return out
    }

    private fun detectCliticChains(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        var i = 0
        while (i < wordIdxs.size) {
            if (tokens[wordIdxs[i]].raw.lowercase(Locale.ROOT) in SK_CLITIC_SLOTS) {
                var j = i
                val chain = mutableListOf<Int>()
                while (
                    j < wordIdxs.size &&
                        tokens[wordIdxs[j]].raw.lowercase(Locale.ROOT) in SK_CLITIC_SLOTS
                ) {
                    chain += wordIdxs[j]
                    j++
                }
                if (chain.size >= 2) {
                    val surf = chain.joinToString(" ") { tokens[it].raw }
                    val slots =
                        chain.joinToString(" → ") { idx ->
                            val r = tokens[idx].raw
                            val slotDesc =
                                SK_CLITIC_SLOTS[r.lowercase(Locale.ROOT)]?.second.orEmpty()
                            "$r ($slotDesc)"
                        }
                    out +=
                        ClauseBracket(
                            type = "wackernagel_clitic_chain",
                            shortLabel = "clitic chain",
                            label = "Wackernagel 2nd-position clitics ($surf)",
                            surface = surf,
                            explanation = "Slovak orders slot-2 clitics rigidly: $slots.",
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
        val p = tok.primary
        val low = tok.raw.lowercase(Locale.ROOT)
        if (hasRhythmicShorteningSk(low, p?.pos.orEmpty())) {
            out +=
                ClauseBracket(
                    type = "rhythmic_shortening",
                    shortLabel = "rytmický zákon",
                    label = "Rhythmic shortening (${tok.raw})",
                    surface = tok.raw,
                    explanation =
                        "Long stem syllable in “${tok.raw}” shortens the following inflectional vowel by Slovak’s rhythmic law.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (low in FUT_BUDEM_FORMS && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            if (tokens[wj].primary?.features?.get("form") == "inf") {
                val pair = "${tok.raw} ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "analytic_future_budem",
                        shortLabel = "future",
                        label = "Imperfective future ($pair)",
                        surface = pair,
                        explanation = "Imperfective verbs form future with budem + infinitive.",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
        if (low in COND_TRIGGERS) {
            detectConditional(tokens, wordIdxs, k, wi, low, out)
        }
        val prepInfo = SK_PREP_CASES[low]
        if (prepInfo != null && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            if (tokens[wj].primary?.pos in PREP_OBJ_POS) {
                val (gov, gl) = prepInfo
                val govFirst = gov.substringBefore(' ')
                val pair = "${tok.raw} ${tokens[wj].raw}"
                out +=
                    ClauseBracket(
                        type = "prep_case_gov",
                        shortLabel = "$low +$govFirst",
                        label = "Preposition $low + $gov ($pair)",
                        surface = pair,
                        explanation = "Slovak preposition “$low” ($gl) governs $gov.",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
    }

    private fun detectConditional(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        low: String,
        out: MutableList<ClauseBracket>,
    ) {
        var hitWj = -1
        if (
            low == "by" &&
                k > 0 &&
                tokens[wordIdxs[k - 1]].primary?.features?.get("tense") == "past"
        ) {
            hitWj = wordIdxs[k - 1]
        } else {
            val maxOff = minOf(5, wordIdxs.size - k)
            for (off in 1 until maxOff) {
                val wj = wordIdxs[k + off]
                if (tokens[wj].primary?.features?.get("tense") == "past") {
                    hitWj = wj
                    break
                }
            }
        }
        if (hitWj >= 0) {
            val sIdx = minOf(wi, hitWj)
            val eIdx = maxOf(wi, hitWj)
            val surf =
                if (hitWj < wi) "${tokens[hitWj].raw} ${tokens[wi].raw}"
                else "${tokens[wi].raw} … ${tokens[hitWj].raw}"
            out +=
                ClauseBracket(
                    type = "conditional_by_clause",
                    shortLabel = "conditional",
                    label = "Conditional / wish ($surf)",
                    surface = surf,
                    explanation =
                        "“${tokens[wi].raw}” pairs with the past -l participle (“${tokens[hitWj].raw}”) for conditional/purpose mood.",
                    startIdx = sIdx,
                    endIdx = eIdx,
                )
        }
    }
}
