import Foundation

/// Static Uyghur (`ug`, RTL) Kona Yëziq normalization, deterministic ULY romanization, vowel
/// harmony, vowel raising (`a/e → i`), 6-case suffixes, and construction detectors.
enum UgGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct SlotRule: Sendable {
        let suffix: String
        let gloss: String
        let cardId: String
    }

    struct CaseSlotRule: Sendable {
        let suffix: String
        let gloss: String
        let code: String
        let cardId: String
    }

    struct PluralSlotRule: Sendable {
        let suffix: String
        let gloss: String
        let cardId: String
        let isRaised: Bool
    }

    struct VerbEndingRule: Sendable {
        let suffix: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    static let tokenRegexUg = try! NSRegularExpression(
        pattern:
            #"[.,!?;:()\[\]"“”«»—–\-…،؛؟٪]++"#
            + #"|[\u0621-\u065F\u0670-\u06D5\uFB50-\uFDFF\uFE70-\uFEFF]++(?:-[\u0621-\u065F\u0670-\u06D5\uFB50-\uFDFF\uFE70-\uFEFF]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–\-…،؛؟٪]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let ugCharRegex = try! NSRegularExpression(
        pattern: #"[\u0621-\u065F\u0670-\u06D5\uFB50-\uFDFF\uFE70-\uFEFF]"#
    )
    static let ugFallbackCharRegex = try! NSRegularExpression(pattern: #"[\u0620-\u06FF]"#)

    static let ugUlyMap: [Unicode.Scalar: String] = [
        "\u{0627}": "a", "\u{06D5}": "e", "\u{0628}": "b", "\u{067E}": "p", "\u{062A}": "t",
        "\u{062C}": "j", "\u{0686}": "ch", "\u{062E}": "x", "\u{062F}": "d", "\u{0631}": "r",
        "\u{0632}": "z", "\u{0698}": "zh", "\u{0633}": "s", "\u{0634}": "sh", "\u{063A}": "gh",
        "\u{0641}": "f", "\u{0642}": "q", "\u{0643}": "k", "\u{06AF}": "g", "\u{06AD}": "ng",
        "\u{0644}": "l", "\u{0645}": "m", "\u{0646}": "n", "\u{06BE}": "h", "\u{0648}": "o",
        "\u{06C7}": "u", "\u{06C6}": "ö", "\u{06C8}": "ü", "\u{06CB}": "w", "\u{06D0}": "ë",
        "\u{0649}": "i", "\u{064A}": "y"
    ]

    static let ugVowels: Set<Unicode.Scalar> = Set("اەېىوۇۆۈ".unicodeScalars)
    static let ugBackV: Set<Unicode.Scalar> = Set("اوۇ".unicodeScalars)
    static let ugFrontV: Set<Unicode.Scalar> = Set("ەۆۈ".unicodeScalars)

    static let closedExactUg: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map {
            (
                $0[0],
                ClosedSpec(
                    pos: $0[1],
                    lemma: $0[2],
                    gloss: $0[3],
                    features: V2GrammarPackHelper.parseFeatMap($0[4]),
                    cardIds: $0[5].split(separator: ",").map(String.init)
                )
            )
        }
    )

    static let ugSlotClitic: [SlotRule] = [
        SlotRule(suffix: "مۇ", gloss: "Q? / also", cardId: "ug:part:q_mu_chu"),
        SlotRule(suffix: "چۇ", gloss: "and what about?", cardId: "ug:part:q_mu_chu")
    ]

    static let ugSlotCase: [CaseSlotRule] = V2GrammarPackHelper.parseTableRows(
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
    ).map { CaseSlotRule(suffix: $0[0], gloss: $0[1], code: $0[2], cardId: $0[3]) }

    static let ugSlotPoss: [SlotRule] = V2GrammarPackHelper.parseTableRows(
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
    ).map { SlotRule(suffix: $0[0], gloss: $0[1], cardId: $0[2]) }

    static let ugSlotPl: [PluralSlotRule] = [
        PluralSlotRule(suffix: "لار", gloss: "plural (-lar)", cardId: "ug:suff:plural", isRaised: false),
        PluralSlotRule(suffix: "لەر", gloss: "plural (-ler)", cardId: "ug:suff:plural", isRaised: false),
        PluralSlotRule(suffix: "لىر", gloss: "plural (-lir-, raised!)", cardId: "ug:suff:plural", isRaised: true)
    ]

    static let ugVerbEndings: [VerbEndingRule] = V2GrammarPackHelper.parseTableRows(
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
    ).map {
        VerbEndingRule(
            suffix: $0[0],
            gloss: $0[1],
            features: V2GrammarPackHelper.parseFeatMap($0[2]),
            cardIds: $0[3].split(separator: ",").map(String.init)
        )
    }.sorted { $0.suffix.unicodeScalars.count > $1.suffix.unicodeScalars.count }

    /// Cross-keyboard normalization (Persian/Arabic/Urdu codepoints -> canonical Kona Yëziq).
    static func normUg(_ s: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(s.unicodeScalars.count)
        for sc in s.unicodeScalars {
            switch sc.value {
            case 0x06CC: out.append("\u{064A}")
            case 0x06A9: out.append("\u{0643}")
            case 0x0647: out.append("\u{06BE}")
            case 0x0629: out.append("\u{06D5}")
            case 0x06C1: out.append("\u{06BE}")
            case 0x06D2: out.append("\u{06D0}")
            case 0x0640, 0x200C: continue
            default: out.append(sc)
            }
        }
        return String(out).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func foldUg(_ s: String) -> String { normUg(s) }

    /// Deterministic Uyghur Kona Yëziq (Perso-Arabic) -> ULY (Uyghur Latin Yëziqi) romanizer.
    static func romanizeUg(_ s: String) -> String {
        let scalars = Array(normUg(s).unicodeScalars)
        var out: [String] = []
        out.reserveCapacity(scalars.count)
        for i in 0..<scalars.count {
            let sc = scalars[i]
            if sc.value == 0x0626 {
                if i > 0 && scalars[i - 1].value != 0x20 && scalars[i - 1].value != 0x2D {
                    out.append("'")
                }
                continue
            }
            if sc.value == 0x06AF && out.last == "n" {
                out.append("'g")
                continue
            }
            out.append(ugUlyMap[sc] ?? String(sc))
        }
        return out.joined()
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            let rd = p?.reading ?? ""
            let lem = p?.lemma ?? ""
            addUnaryConstructions(wi: wi, raw: raw, p: p, feats: feats, rd: rd, lem: lem, out: &out)
            if feats["form"] == "conv" && k + 1 < wordIdxs.count {
                let wj = wordIdxs[k + 1]
                if tokens[wj].primary?.pos == "verb" {
                    let r2 = tokens[wj].raw
                    out.append(
                        ClauseBracket(
                            type: "converb_light_verb_ug",
                            shortLabel: "-(i)p + aux",
                            label: "Converb + vector verb (\(raw) \(r2))",
                            surface: "\(raw) \(r2)",
                            explanation:
                                "-(ى)پ converb “\(raw)” pairs with auxiliary verb “\(r2)” for aspectual nuance.",
                            startIdx: wi,
                            endIdx: wj
                        )
                    )
                }
            }
            if feats["q"] == "yes" || feats["clitic"] == "mu" {
                out.append(
                    ClauseBracket(
                        type: "enclitic_mu_ug",
                        shortLabel: "enclitic -مۇ",
                        label: "Uyghur enclitic -مۇ (\(raw) · \(rd))",
                        surface: raw,
                        explanation:
                            "Invariant enclitic -مۇ (-mu) marks yes/no questions on predicates and ‘also/too’ on nominals.",
                        startIdx: wi,
                        endIdx: wi
                    )
                )
            }
        }
        return out
    }

    private static func addUnaryConstructions(
        wi: Int,
        raw: String,
        p: UniversalEntry?,
        feats: [String: String],
        rd: String,
        lem: String,
        out: inout [ClauseBracket]
    ) {
        if feats["raised"] == "yes" {
            let extra = p?.extraNote ?? ""
            let expl = extra.isEmpty ? "Open-syllable vowel raising on \(lem) → \(raw) (\(rd))." : extra
            out.append(
                ClauseBracket(
                    type: "vowel_raising_ug",
                    shortLabel: "a/e → i raising",
                    label: "Uyghur vowel raising / umlaut (\(raw) · \(rd))",
                    surface: raw,
                    explanation: expl,
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
        if feats["tense"] == "prog" {
            out.append(
                ClauseBracket(
                    type: "progressive_wat_ug",
                    shortLabel: "prog. -ۋات-",
                    label: "Live progressive -ۋات- (\(raw) · \(rd))",
                    surface: raw,
                    explanation: "Uyghur progressive -ۋات- (-wat-) on \(lem).",
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
        if feats["tense"] == "evid" {
            out.append(
                ClauseBracket(
                    type: "evidential_mirative_ug",
                    shortLabel: "evidential",
                    label: "Uyghur evidential / mirative (\(raw) · \(rd))",
                    surface: raw,
                    explanation:
                        "Indirect/mirative evidential on “\(raw)” (\(rd)) marks discovery, inference, or hearsay.",
                    startIdx: wi,
                    endIdx: wi
                )
            )
        }
    }
}
