package co.fallsoft.vipi.immersion

internal data class UgClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class UgSlotRule(val suffix: String, val gloss: String, val cardId: String)

internal data class UgCaseSlotRule(
    val suffix: String,
    val gloss: String,
    val code: String,
    val cardId: String,
)

internal data class UgPluralSlotRule(
    val suffix: String,
    val gloss: String,
    val cardId: String,
    val isRaised: Boolean,
)

internal data class UgVerbEndingRule(
    val suffix: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

/**
 * Static Uyghur (`ug`, RTL) Kona Yëziq normalization, deterministic ULY romanization, vowel
 * harmony, vowel raising (`a/e → i`), 6-case suffixes, and construction detectors.
 */
internal object UgGrammarRules {
    const val UG_ATTRIBUTION = "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Uyghur-UDT (CC BY-SA 4.0)"

    val TOKEN_RE_UG =
        Regex(
            """[.,!?;:()\[\]"“”«»—–\-…،؛؟٪]++|[\u0621-\u065F\u0670-\u06D5\uFB50-\uFDFF\uFE70-\uFEFF]++(?:-[\u0621-\u065F\u0670-\u06D5\uFB50-\uFDFF\uFE70-\uFEFF]++)*+|[0-9]++(?:[.,][0-9]++)*+|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–\-…،؛؟٪]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val UG_CHAR_RE = Regex("""[\u0621-\u065F\u0670-\u06D5\uFB50-\uFDFF\uFE70-\uFEFF]""")
    val UG_FALLBACK_CHAR_RE = Regex("""[\u0620-\u06FF]""")

    val UG_ULY_MAP: Map<Char, String> =
        mapOf(
            'ا' to "a",
            'ە' to "e",
            'ب' to "b",
            'پ' to "p",
            'ت' to "t",
            'ج' to "j",
            'چ' to "ch",
            'خ' to "x",
            'د' to "d",
            'ر' to "r",
            'ز' to "z",
            'ژ' to "zh",
            'س' to "s",
            'ش' to "sh",
            'غ' to "gh",
            'ف' to "f",
            'ق' to "q",
            'ك' to "k",
            'گ' to "g",
            'ڭ' to "ng",
            'ل' to "l",
            'م' to "m",
            'ن' to "n",
            'ھ' to "h",
            'و' to "o",
            'ۇ' to "u",
            'ۆ' to "ö",
            'ۈ' to "ü",
            'ۋ' to "w",
            'ې' to "ë",
            'ى' to "i",
            'ي' to "y",
        )

    val UG_VOWELS: Set<Char> = setOf('ا', 'ە', 'ې', 'ى', 'و', 'ۇ', 'ۆ', 'ۈ')
    val UG_BACK_V: Set<Char> = setOf('ا', 'و', 'ۇ')
    val UG_FRONT_V: Set<Char> = setOf('ە', 'ۆ', 'ۈ')

    val CLOSED_EXACT_UG: Map<String, UgClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                مەن|pron|مەن|I|case=nom,per=1,num=sg|ug:pron:politeness,ug:case:NOM
                مېنىڭ|pron|مەن|my / of me (umlaut ë!)|case=gen,per=1,num=sg|ug:pron:politeness,ug:case:GEN,ug:phon:raising
                مېنى|pron|مەن|me (acc., umlaut ë!)|case=acc,per=1,num=sg|ug:pron:politeness,ug:case:ACC,ug:phon:raising
                ماڭا|pron|مەن|to me (dat.)|case=dat,per=1,num=sg|ug:pron:politeness,ug:case:DAT
                مەندە|pron|مەن|at/on me (loc.)|case=loc,per=1,num=sg|ug:pron:politeness,ug:case:LOC
                مەندىن|pron|مەن|from/than me (abl.)|case=abl,per=1,num=sg|ug:pron:politeness,ug:case:ABL
                مەنمۇ|pron|مەن|I too / me too (-مۇ)|per=1,num=sg,clitic=mu|ug:pron:politeness,ug:part:q_mu_chu
                سەن|pron|سەن|you (2sg casual)|case=nom,per=2,num=sg,pol=casual|ug:pron:politeness
                سېنىڭ|pron|سەن|your (2sg casual)|case=gen,per=2,num=sg|ug:pron:politeness,ug:case:GEN
                سېنى|pron|سەن|you (2sg acc.)|case=acc,per=2,num=sg|ug:pron:politeness,ug:case:ACC
                ساڭا|pron|سەن|to you (2sg dat.)|case=dat,per=2,num=sg|ug:pron:politeness,ug:case:DAT
                سىز|pron|سىز|you (2sg polite!)|case=nom,per=2,num=sg,pol=polite|ug:pron:politeness
                سىزنىڭ|pron|سىز|your (polite)|case=gen,per=2,num=sg,pol=polite|ug:pron:politeness,ug:case:GEN
                سىزنى|pron|سىز|you (polite acc.)|case=acc,per=2,num=sg,pol=polite|ug:pron:politeness,ug:case:ACC
                سىزگە|pron|سىز|to you (polite dat.)|case=dat,per=2,num=sg,pol=polite|ug:pron:politeness,ug:case:DAT
                سىزچۇ|pron|سىز|and you? (-چۇ!)|per=2,num=sg,pol=polite,q=topic|ug:pron:politeness,ug:part:q_mu_chu
                سىلى|pron|سىلى|you (2sg elder honorific!)|per=2,num=sg,pol=honorific|ug:pron:politeness
                ئۇ|pron|ئۇ|he / she / it / that|case=nom,per=3,num=sg|ug:pron:politeness
                ئۇنىڭ|pron|ئۇ|his / her / its|case=gen,per=3,num=sg|ug:pron:politeness,ug:case:GEN
                ئۇنى|pron|ئۇ|him / her / it (acc.)|case=acc,per=3,num=sg|ug:pron:politeness,ug:case:ACC
                ئۇنىڭغا|pron|ئۇ|to him/her/it|case=dat,per=3,num=sg|ug:pron:politeness,ug:case:DAT
                بىز|pron|بىز|we|case=nom,per=1,num=pl|ug:pron:politeness
                بىزنىڭ|pron|بىز|our / of us|case=gen,per=1,num=pl|ug:pron:politeness,ug:case:GEN
                بىزگە|pron|بىز|to us|case=dat,per=1,num=pl|ug:pron:politeness,ug:case:DAT
                سىلەر|pron|سىلەر|you all (2pl)|case=nom,per=2,num=pl|ug:pron:politeness
                ئۇلار|pron|ئۇلار|they|case=nom,per=3,num=pl|ug:pron:politeness
                ئۇلارنىڭ|pron|ئۇلار|their|case=gen,per=3,num=pl|ug:pron:politeness,ug:case:GEN
                بۇ|pron|بۇ|this|dem=prox|ug:pron:politeness
                شۇ|pron|شۇ|that|dem=dist|ug:pron:politeness
                ئۆز|pron|ئۆز|own / self|refl=yes|ug:pron:politeness
                قانداق|adv|قانداق|how? / what kind?|q=wh|ug:part:q_mu_chu
                نېمە|pron|نېمە|what?|q=wh|ug:part:q_mu_chu
                كىم|pron|كىم|who?|q=wh|ug:part:q_mu_chu
                قەيەردە|adv|قەيەر|where?|q=wh,case=loc|ug:case:LOC
                بار|adj|بار|there is / exists||ug:part:q_mu_chu
                بارمۇ|adj|بار|is there? (-مۇ Q)|q=yes|ug:part:q_mu_chu
                يوق|adj|يوق|there is no|polarity=neg|ug:neg:verb_emes_yoq
                ئەمەس|aux|ئەمەس|is not|polarity=neg|ug:neg:verb_emes_yoq
                ياق|intj|ياق|no!|polarity=neg|ug:neg:verb_emes_yoq
                ھەئە|intj|ھەئە|yes / yeah!||ug:script:kona_uly
                شۇنداق|adv|شۇنداق|yes, indeed / thus||ug:pos:noun_adj_adv
                ئىكەن|aux|ئىكەن|turns out to be! (evid.)|tense=evid|ug:tense:EVID
                بولسا|conj|بولماق|as for (topic) · if it be|mood=cond,topic=yes|ug:conj:core,ug:mood:IMP_OPT_COND
                بولىدۇ|verb|بولماق|becomes / okay, works!|tense=pres,per=3,num=sg|ug:tense:PRES_FUT
                بىلەن|prep|بىلەن|with · and||ug:postp:core
                ئۈچۈن|prep|ئۈچۈن|for / in order to||ug:postp:core
                ئارقىلىق|prep|ئارقىلىق|through / by means of||ug:postp:core
                كېيىن|prep|كېيىن|after (+Abl)|gov=abl|ug:postp:core
                بۇرۇن|prep|بۇرۇن|before (+Abl)|gov=abl|ug:postp:core
                توغرۇلۇق|prep|توغرۇلۇق|about / concerning||ug:postp:core
                ھەققىدە|prep|ھەققىدە|about / regarding||ug:postp:core
                ۋە|conj|ۋە|and||ug:conj:core
                لېكىن|conj|لېكىن|but / however||ug:conj:core
                بىراق|conj|بىراق|but / however||ug:conj:core
                ئەمما|conj|ئەمما|but||ug:conj:core
                ياكى|conj|ياكى|or||ug:conj:core
                چۈنكى|conj_sub|چۈنكى|because||ug:conj:core
                ئەگەر|conj_sub|ئەگەر|if||ug:conj:core
                بىر|num|بىر|one / a (1)||ug:pos:noun_adj_adv
                ھېلىقى|pron|ھېلىقى|that aforementioned|dem=rec|ug:pron:politeness
                دېدى|verb|دېمەك|said (3sg past)|tense=past,per=3,num=sg|ug:tense:PAST_DI
                كەپتۇ|verb|كەلمەك|turns out came! (كەل + پتۇ!)|tense=evid,per=3|ug:tense:EVID
                قاپتۇ|verb|قالماق|turns out stayed/left! (قال + پتۇ!)|tense=evid,per=3|ug:tense:EVID
                بوپتۇ|aux|بولماق|turns out became / alright! (بول + پتۇ!)|tense=evid,per=3|ug:tense:EVID
                ئىككى|num|ئىككى|two (2)||ug:pos:noun_adj_adv
                ئۈچ|num|ئۈچ|three (3)||ug:pos:noun_adj_adv
                ياخشى|adj|ياخشى|good / well / fine||ug:pos:noun_adj_adv
                ياخشىمۇسىز|intj|ياخشىمۇسىز|hello! / how are you? (pol.)|q=yes,pol=polite|ug:part:q_mu_chu,ug:pron:politeness
                رەھمەت|intj|رەھمەت|thank you!||ug:pos:noun_adj_adv
                بەك|adv|بەك|very / super||ug:pos:noun_adj_adv
                ناھايىتى|adv|ناھايىتى|very / extremely||ug:pos:noun_adj_adv
                ھازىر|adv|ھازىر|now||ug:pos:noun_adj_adv
                بۈگۈن|adv|بۈگۈن|today||ug:pos:noun_adj_adv
                ئەتە|adv|ئەتە|tomorrow||ug:pos:noun_adj_adv
                تۈنۈگۈن|adv|تۈنۈگۈن|yesterday||ug:pos:noun_adj_adv
                يەنە|adv|يەنە|again / furthermore||ug:pos:noun_adj_adv
                بىللە|adv|بىللە|together||ug:pos:noun_adj_adv
                چوقۇم|adv|چوقۇم|definitely / surely||ug:pos:noun_adj_adv
                ھېچقىسى|pron|ھېچقىسى|anything of it|polarity=neg|ug:neg:verb_emes_yoq
                ھېچقانداق|det|ھېچقانداق|no / not any|polarity=neg|ug:neg:verb_emes_yoq
                قېنى|intj|قېنى|please go ahead / come on!||ug:mood:IMP_OPT_COND
                مەرھەمەت|intj|مەرھەمەت|please / welcome!|pol=polite|ug:pron:politeness
                خەير|intj|خەير|farewell / blessing||ug:pos:noun_adj_adv
                خوش|intj|خوش|bye / well!||ug:pos:noun_adj_adv
                ماقۇل|intj|ماقۇل|okay! / agreed!||ug:pos:noun_adj_adv
                """
            )
            .associate {
                it[0] to
                    UgClosedSpec(
                        pos = it[1],
                        lemma = it[2],
                        gloss = it[3],
                        features = V2GrammarPackEngine.parseFeatMap(it[4]),
                        cardIds = it[5].split(',').filter(String::isNotEmpty),
                    )
            }

    val UG_SLOT_CLITIC: List<UgSlotRule> =
        listOf(
            UgSlotRule("مۇ", "Q? / also", "ug:part:q_mu_chu"),
            UgSlotRule("چۇ", "and what about?", "ug:part:q_mu_chu"),
        )

    val UG_SLOT_CASE: List<UgCaseSlotRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                دىكى|which is in (-diki)|loc_rel|ug:case:LOC
                تىكى|which is at (-tiki)|loc_rel|ug:case:LOC
                نىڭ|of (gen. -ning)|gen|ug:case:GEN
                نى|the (acc. -ni)|acc|ug:case:ACC
                دىن|from (abl. -din)|abl|ug:case:ABL
                تىن|from (abl. -tin)|abl|ug:case:ABL
                دا|in / at (-da)|loc|ug:case:LOC
                دە|in / at (-de)|loc|ug:case:LOC
                تا|in / at (-ta)|loc|ug:case:LOC
                تە|in / at (-te)|loc|ug:case:LOC
                غا|to / for (-gha)|dat|ug:case:DAT
                گە|to / for (-ge)|dat|ug:case:DAT
                قا|to / for (-qa)|dat|ug:case:DAT
                كە|to / for (-ke)|dat|ug:case:DAT
                """
            )
            .map { UgCaseSlotRule(it[0], it[1], it[2], it[3]) }

    val UG_SLOT_POSS: List<UgSlotRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ىمىز|our|ug:suff:poss
                ۇمىز|our|ug:suff:poss
                ۈمىز|our|ug:suff:poss
                مىز|our|ug:suff:poss
                ىڭىز|your (pol.)|ug:suff:poss
                ۇڭىز|your (pol.)|ug:suff:poss
                ۈڭىز|your (pol.)|ug:suff:poss
                ڭىز|your (pol.)|ug:suff:poss
                ىم|my|ug:suff:poss
                ۇم|my|ug:suff:poss
                ۈم|my|ug:suff:poss
                م|my|ug:suff:poss
                ىڭ|your|ug:suff:poss
                ۇڭ|your|ug:suff:poss
                ۈڭ|your|ug:suff:poss
                ڭ|your|ug:suff:poss
                سى|its/his/her|ug:suff:poss
                ى|its/his/her|ug:suff:poss
                """
            )
            .map { UgSlotRule(it[0], it[1], it[2]) }

    val UG_SLOT_PL: List<UgPluralSlotRule> =
        listOf(
            UgPluralSlotRule("لار", "plural (-lar)", "ug:suff:plural", false),
            UgPluralSlotRule("لەر", "plural (-ler)", "ug:suff:plural", false),
            UgPluralSlotRule("لىر", "plural (-lir-, raised!)", "ug:suff:plural", true),
        )

    val UG_VERB_ENDINGS: List<UgVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                الايمەن|can ~ (1sg)|mood=pot,per=1,num=sg|ug:verb:converb_abil
                الايمىز|can ~ (1pl)|mood=pot,per=1,num=pl|ug:verb:converb_abil
                ەلەيمەن|can ~ (1sg)|mood=pot,per=1,num=sg|ug:verb:converb_abil
                ەلەيمىز|can ~ (1pl)|mood=pot,per=1,num=pl|ug:verb:converb_abil
                الايدىغانلىقىمىز|that we can ~|mood=pot|ug:verb:converb_abil
                ىۋاتىمەن|~ing now (1sg)|tense=prog,per=1,num=sg|ug:tense:PROG_WAT
                ۇۋاتىمەن|~ing now (1sg)|tense=prog,per=1,num=sg|ug:tense:PROG_WAT
                ۈۋاتىمەن|~ing now (1sg)|tense=prog,per=1,num=sg|ug:tense:PROG_WAT
                ۋاتىمەن|~ing now (1sg)|tense=prog,per=1,num=sg|ug:tense:PROG_WAT
                ىۋاتىسىز|~ing now (2sg.pol)|tense=prog,per=2,num=sg|ug:tense:PROG_WAT
                ۋاتىسىز|~ing now (2sg.pol)|tense=prog,per=2,num=sg|ug:tense:PROG_WAT
                ىۋاتىدۇ|~ing now (3sg)|tense=prog,per=3,num=sg|ug:tense:PROG_WAT
                ۋاتىدۇ|~ing now (3sg)|tense=prog,per=3,num=sg|ug:tense:PROG_WAT
                مايمەن|don’t ~ (1sg)|tense=pres,per=1,num=sg,polarity=neg|ug:neg:verb_emes_yoq,ug:tense:PRES_FUT
                مەيمەن|don’t ~ (1sg)|tense=pres,per=1,num=sg,polarity=neg|ug:neg:verb_emes_yoq,ug:tense:PRES_FUT
                مىدىم|didn’t ~ (1sg, raised!)|tense=past,per=1,num=sg,polarity=neg,raised=yes|ug:neg:verb_emes_yoq,ug:tense:PAST_DI,ug:phon:raising
                مىدى|didn’t ~ (3sg, raised!)|tense=past,per=3,num=sg,polarity=neg,raised=yes|ug:neg:verb_emes_yoq,ug:tense:PAST_DI,ug:phon:raising
                غانلىقىنى|fact of having ~ed (acc.)|form=vnoun,case=acc|ug:tense:EVID,ug:case:ACC
                گەنلىكىنى|fact of having ~ed (acc.)|form=vnoun,case=acc|ug:tense:EVID,ug:case:ACC
                غانلىقى|fact of having ~ed|form=vnoun|ug:tense:EVID
                گەنلىكى|fact of having ~ed|form=vnoun|ug:tense:EVID
                ىپتۇ|turns out ~ed! (evid.)|tense=evid,per=3|ug:tense:EVID
                ۇپتۇ|turns out ~ed! (evid.)|tense=evid,per=3|ug:tense:EVID
                ۈپتۇ|turns out ~ed! (evid.)|tense=evid,per=3|ug:tense:EVID
                پتۇ|turns out ~ed! (evid.)|tense=evid,per=3|ug:tense:EVID
                اتتى|used to ~ (past hab.)|tense=past,aspect=hab|ug:tense:PAST_DI
                ەتتى|used to ~ (past hab.)|tense=past,aspect=hab|ug:tense:PAST_DI
                يتتى|used to ~ (past hab.)|tense=past,aspect=hab|ug:tense:PAST_DI
                غان|having ~ed (pfv. ptcp.)|form=ptcp,tense=past|ug:tense:EVID
                گەن|having ~ed (pfv. ptcp.)|form=ptcp,tense=past|ug:tense:EVID
                قان|having ~ed (pfv. ptcp.)|form=ptcp,tense=past|ug:tense:EVID
                كەن|having ~ed (pfv. ptcp.)|form=ptcp,tense=past|ug:tense:EVID
                ىمەن|pres./fut. (1sg)|tense=pres,per=1,num=sg|ug:tense:PRES_FUT
                يمەن|pres./fut. (1sg)|tense=pres,per=1,num=sg|ug:tense:PRES_FUT
                ىسىز|pres./fut. (2sg.pol)|tense=pres,per=2,num=sg|ug:tense:PRES_FUT
                يسىز|pres./fut. (2sg.pol)|tense=pres,per=2,num=sg|ug:tense:PRES_FUT
                ىمىز|pres./fut. (1pl)|tense=pres,per=1,num=pl|ug:tense:PRES_FUT
                يمىز|pres./fut. (1pl)|tense=pres,per=1,num=pl|ug:tense:PRES_FUT
                ىدۇ|pres./fut. (3sg/pl)|tense=pres,per=3|ug:tense:PRES_FUT
                يدۇ|pres./fut. (3sg/pl)|tense=pres,per=3|ug:tense:PRES_FUT
                دۇم|past (1sg)|tense=past,per=1,num=sg|ug:tense:PAST_DI
                دۈم|past (1sg)|tense=past,per=1,num=sg|ug:tense:PAST_DI
                تۇم|past (1sg)|tense=past,per=1,num=sg|ug:tense:PAST_DI
                تۈم|past (1sg)|tense=past,per=1,num=sg|ug:tense:PAST_DI
                دۇق|past (1pl)|tense=past,per=1,num=pl|ug:tense:PAST_DI
                دۈك|past (1pl)|tense=past,per=1,num=pl|ug:tense:PAST_DI
                دى|past (3sg)|tense=past,per=3,num=sg|ug:tense:PAST_DI
                تى|past (3sg)|tense=past,per=3,num=sg|ug:tense:PAST_DI
                ايلى|let’s ~! (1pl opt.)|mood=opt,per=1,num=pl|ug:mood:IMP_OPT_COND
                ەيلى|let’s ~! (1pl opt.)|mood=opt,per=1,num=pl|ug:mood:IMP_OPT_COND
                ىڭ|please ~! (pol. imp.)|mood=imp,pol=polite|ug:mood:IMP_OPT_COND
                ۇڭ|please ~! (pol. imp.)|mood=imp,pol=polite|ug:mood:IMP_OPT_COND
                ۈڭ|please ~! (pol. imp.)|mood=imp,pol=polite|ug:mood:IMP_OPT_COND
                سا|if (cond.)|mood=cond|ug:mood:IMP_OPT_COND
                سە|if (cond.)|mood=cond|ug:mood:IMP_OPT_COND
                ىپ|having ~ed (converb)|form=conv|ug:verb:converb_abil
                ۇپ|having ~ed (converb)|form=conv|ug:verb:converb_abil
                ۈپ|having ~ed (converb)|form=conv|ug:verb:converb_abil
                پ|having ~ed (converb)|form=conv|ug:verb:converb_abil
                ۇشقا|to ~ (gerund dat.)|form=vnoun,case=dat|ug:case:DAT
                ۈشكە|to ~ (gerund dat.)|form=vnoun,case=dat|ug:case:DAT
                ىشقا|to ~ (gerund dat.)|form=vnoun,case=dat|ug:case:DAT
                اشقا|to ~ (gerund dat.)|form=vnoun,case=dat|ug:case:DAT
                ەشكە|to ~ (gerund dat.)|form=vnoun,case=dat|ug:case:DAT
                ۇش|-ing (verbal noun)|form=vnoun|ug:pos:noun_adj_adv
                ۈش|-ing (verbal noun)|form=vnoun|ug:pos:noun_adj_adv
                ىش|-ing (verbal noun)|form=vnoun|ug:pos:noun_adj_adv
                ش|-ing (verbal noun)|form=vnoun|ug:pos:noun_adj_adv
                """
            )
            .map {
                UgVerbEndingRule(
                    suffix = it[0],
                    gloss = it[1],
                    features = V2GrammarPackEngine.parseFeatMap(it[2]),
                    cardIds = it[3].split(',').filter(String::isNotEmpty),
                )
            }
            .sortedByDescending { it.suffix.length }

    /** Cross-keyboard normalization (Persian/Arabic/Urdu codepoints -> canonical Kona Yëziq). */
    fun normUg(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                '\u06CC' -> sb.append('\u064A')
                '\u06A9' -> sb.append('\u0643')
                '\u0647' -> sb.append('\u06BE')
                '\u0629' -> sb.append('\u06D5')
                '\u06C1' -> sb.append('\u06BE')
                '\u06D2' -> sb.append('\u06D0')
                '\u0640',
                '\u200C' -> {}
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    fun foldUg(s: String): String = normUg(s)

    /** Deterministic Uyghur Kona Yëziq (Perso-Arabic) -> ULY (Uyghur Latin Yëziqi) romanizer. */
    fun romanizeUg(s: String): String {
        val w = normUg(s)
        val out = ArrayList<String>(w.length)
        for (i in w.indices) {
            val ch = w[i]
            if (ch == 'ئ') {
                if (i > 0 && w[i - 1] != ' ' && w[i - 1] != '-') {
                    out += "'"
                }
                continue
            }
            if (ch == 'گ' && out.isNotEmpty() && out.last() == "n") {
                out += "'g"
                continue
            }
            out += UG_ULY_MAP[ch] ?: ch.toString()
        }
        return out.joinToString("")
    }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val raw = tokens[wi].raw
            val p = tokens[wi].primary
            val feats = p?.features.orEmpty()
            val rd = p?.reading.orEmpty()
            val lem = p?.lemma.orEmpty()
            addUnaryConstructions(wi, raw, p, feats, rd, lem, out)
            if (feats["form"] == "conv" && k + 1 < wordIdxs.size) {
                val wj = wordIdxs[k + 1]
                if (tokens[wj].primary?.pos == "verb") {
                    val r2 = tokens[wj].raw
                    out +=
                        ClauseBracket(
                            type = "converb_light_verb_ug",
                            shortLabel = "-(i)p + aux",
                            label = "Converb + vector verb ($raw $r2)",
                            surface = "$raw $r2",
                            explanation =
                                "-(ى)پ converb “$raw” pairs with auxiliary verb “$r2” for aspectual nuance.",
                            startIdx = wi,
                            endIdx = wj,
                        )
                }
            }
            if (feats["q"] == "yes" || feats["clitic"] == "mu") {
                out +=
                    ClauseBracket(
                        type = "enclitic_mu_ug",
                        shortLabel = "enclitic -مۇ",
                        label = "Uyghur enclitic -مۇ ($raw · $rd)",
                        surface = raw,
                        explanation =
                            "Invariant enclitic -مۇ (-mu) marks yes/no questions on predicates and ‘also/too’ on nominals.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
        }
        return out
    }

    private fun addUnaryConstructions(
        wi: Int,
        raw: String,
        p: UniversalEntry?,
        feats: Map<String, String>,
        rd: String,
        lem: String,
        out: MutableList<ClauseBracket>,
    ) {
        if (feats["raised"] == "yes") {
            val expl =
                p?.extraNote.orEmpty().ifEmpty {
                    "Open-syllable vowel raising on $lem → $raw ($rd)."
                }
            out +=
                ClauseBracket(
                    type = "vowel_raising_ug",
                    shortLabel = "a/e → i raising",
                    label = "Uyghur vowel raising / umlaut ($raw · $rd)",
                    surface = raw,
                    explanation = expl,
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (feats["tense"] == "prog") {
            out +=
                ClauseBracket(
                    type = "progressive_wat_ug",
                    shortLabel = "prog. -ۋات-",
                    label = "Live progressive -ۋات- ($raw · $rd)",
                    surface = raw,
                    explanation = "Uyghur progressive -ۋات- (-wat-) on $lem.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (feats["tense"] == "evid") {
            out +=
                ClauseBracket(
                    type = "evidential_mirative_ug",
                    shortLabel = "evidential",
                    label = "Uyghur evidential / mirative ($raw · $rd)",
                    surface = raw,
                    explanation =
                        "Indirect/mirative evidential on “$raw” ($rd) marks discovery, inference, or hearsay.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
    }
}
