import Foundation

/// Static Azerbaijani (`az`) phonology, 2-way & 4-way vowel harmony, schwa `ə`, consonant softening,
/// suffix tables, and construction detectors.
enum AzGrammarRules {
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

    struct VerbEndingRule: Sendable {
        let suffix: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexAz = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÇƏĞİÖŞÜçəğıöşü]++(?:['’\-][A-Za-zÇƏĞİÖŞÜçəğıöşü]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÇƏĞİÖŞÜçəğıöşü]"#)
    static let azWordRegex = try! NSRegularExpression(pattern: #"^[a-zçəğıöşü]++$"#)

    static let azVowels: Set<Character> = Set("aeəıioöuü")
    static let azBackV: Set<Character> = Set("aıou")
    static let azSoftRev: [Character: Character] = ["ğ": "q", "y": "k", "d": "t"]

    static let closedExactAz: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            mən|pron|mən|I|case=nom,per=1,num=sg|az:pron:core,az:case:NOM
            mənim|pron|mən|my / of me|case=gen,per=1,num=sg|az:pron:core,az:case:GEN
            mənə|pron|mən|to me|case=dat,per=1,num=sg|az:pron:core,az:case:DAT
            məni|pron|mən|me (acc.)|case=acc,per=1,num=sg|az:pron:core,az:case:ACC
            məndə|pron|mən|at/on me|case=loc,per=1,num=sg|az:pron:core,az:case:LOC
            məndən|pron|mən|from/than me|case=abl,per=1,num=sg|az:pron:core,az:case:ABL
            sən|pron|sən|you (sg.)|case=nom,per=2,num=sg|az:pron:core,az:case:NOM
            sənin|pron|sən|your / of you|case=gen,per=2,num=sg|az:pron:core,az:case:GEN
            sənə|pron|sən|to you|case=dat,per=2,num=sg|az:pron:core,az:case:DAT
            səni|pron|sən|you (acc.)|case=acc,per=2,num=sg|az:pron:core,az:case:ACC
            səndə|pron|sən|at/on you|case=loc,per=2,num=sg|az:pron:core,az:case:LOC
            səndən|pron|sən|from/than you|case=abl,per=2,num=sg|az:pron:core,az:case:ABL
            o|pron|o|he / she / it / that|case=nom,per=3,num=sg|az:pron:core
            onun|pron|o|his / her / its|case=gen,per=3,num=sg|az:pron:core,az:case:GEN
            ona|pron|o|to him/her/it|case=dat,per=3,num=sg|az:pron:core,az:case:DAT
            onu|pron|o|him/her/it (acc.)|case=acc,per=3,num=sg|az:pron:core,az:case:ACC
            onda|pron|o|at him/her · then|case=loc,per=3,num=sg|az:pron:core,az:case:LOC
            ondan|pron|o|from/than him/her|case=abl,per=3,num=sg|az:pron:core,az:case:ABL
            biz|pron|biz|we|case=nom,per=1,num=pl|az:pron:core,az:case:NOM
            bizim|pron|biz|our / of us|case=gen,per=1,num=pl|az:pron:core,az:case:GEN
            bizə|pron|biz|to us|case=dat,per=1,num=pl|az:pron:core,az:case:DAT
            bizi|pron|biz|us (acc.)|case=acc,per=1,num=pl|az:pron:core,az:case:ACC
            bizimlə|pron|biz|with us|case=ins,per=1,num=pl|az:pron:core,az:postp:core
            siz|pron|siz|you (pl. / polite Siz)|case=nom,per=2,num=pl|az:pron:core
            sizin|pron|siz|your (pl./polite)|case=gen,per=2,num=pl|az:pron:core,az:case:GEN
            sizə|pron|siz|to you (pl./polite)|case=dat,per=2,num=pl|az:pron:core,az:case:DAT
            sizi|pron|siz|you (pl./polite acc.)|case=acc,per=2,num=pl|az:pron:core,az:case:ACC
            onlar|pron|onlar|they|case=nom,per=3,num=pl|az:pron:core
            onların|pron|onlar|their|case=gen,per=3,num=pl|az:pron:core,az:case:GEN
            onlara|pron|onlar|to them|case=dat,per=3,num=pl|az:pron:core,az:case:DAT
            onları|pron|onlar|them (acc.)|case=acc,per=3,num=pl|az:pron:core,az:case:ACC
            öz|pron|öz|own / self|refl=yes|az:pron:core
            kim|pron|kim|who?|q=wh|az:pron:core
            kimin|pron|kim|whose? (gen.)|q=wh,case=gen|az:pron:core,az:case:GEN
            kimə|pron|kim|to whom? (dat.)|q=wh,case=dat|az:pron:core,az:case:DAT
            kimi|prep|kimi|like / as / until|gov=nom/dat|az:postp:core
            nə|pron|nə|what?|q=wh|az:pron:core
            hara|pron|hara|where (to)?|q=wh|az:pron:core
            harada|adv|harada|where?|q=wh,case=loc|az:pos:adv,az:case:LOC
            necə|adv|necə|how?|q=wh|az:pos:adv
            necəsən|adv|necə|how are you? (2sg)|q=wh,per=2,num=sg|az:cop:pred
            necəsiniz|adv|necə|how are you? (2pl/Siz)|q=wh,per=2,num=pl|az:cop:pred
            niyə|adv|niyə|why?|q=wh|az:pos:adv
            bir|det|bir|a / one|def=indef|az:pos:noun
            bu|det|bu|this||az:pron:core
            bunun|pron|bu|of this (gen.)|case=gen|az:pron:core,az:case:GEN
            bunu|pron|bu|this (acc.)|case=acc|az:pron:core,az:case:ACC
            buna|pron|bu|to this|case=dat|az:pron:core,az:case:DAT
            burada|adv|burada|here|case=loc|az:pos:adv,az:case:LOC
            hər|det|hər|every / each||az:pron:core
            həmin|det|həmin|that very / the same||az:pron:core
            bütün|det|bütün|all / whole||az:pron:core
            bəzi|det|bəzi|some||az:pron:core
            var|adj|var|there is / exists||az:cop:pred
            varmı|adj|var|is there?|q=yes|az:cop:pred,az:part:q_mi
            yox|adj|yox|there is no · no!|polarity=neg|az:neg:verb_deyil
            yoxdur|adj|yox|there is not|polarity=neg|az:neg:verb_deyil,az:cop:pred
            deyil|aux|deyil|is not|polarity=neg|az:neg:verb_deyil
            dəyil|aux|deyil|is not (colloq.)|polarity=neg|az:neg:verb_deyil
            deyildi|aux|deyil|was not|polarity=neg,tense=past|az:neg:verb_deyil,az:tense:PAST_DI
            dəyildi|aux|deyil|was not (colloq.)|polarity=neg,tense=past|az:neg:verb_deyil,az:tense:PAST_DI
            deyiləm|aux|deyil|I am not|polarity=neg,per=1,num=sg|az:neg:verb_deyil,az:cop:pred
            idi|aux|idi|was (past copula)|tense=past|az:tense:PAST_DI,az:cop:pred
            iydi|aux|idi|was (spoken past copula)|tense=past|az:tense:PAST_DI,az:cop:pred
            imiş|aux|imiş|apparently was (evid.)|tense=evid|az:tense:EVID,az:cop:pred
            isə|part|isə|whereas / as for||az:conj:core
            neçə|num|neçə|how many / several|q=wh|az:pos:noun
            fəqət|adv|fəqət|only / however||az:conj:core
            elə|adv|elə|so / just like that||az:pos:adv
            belə|adv|belə|thus / like this / even||az:pos:adv
            gec|adv|gec|late||az:pos:adv
            tez|adv|tez|quickly / early / soon||az:pos:adv
            için|prep|üçün|for (dialectal için)|gov=nom/gen|az:postp:core
            xeyr|intj|xeyr|no (polite)|polarity=neg|az:neg:verb_deyil
            bəli|intj|bəli|yes (polite)||az:pos:adv
            hə|intj|hə|yes / yeah (casual)||az:pos:adv
            üçün|prep|üçün|for / in order to|gov=nom/gen|az:postp:core
            ilə|prep|ilə|with / by|gov=nom/gen|az:postp:core
            qədər|prep|qədər|until / as much as|gov=dat|az:postp:core
            görə|prep|görə|according to / because of|gov=dat|az:postp:core
            qarşı|prep|qarşı|against / toward|gov=dat|az:postp:core
            sonra|prep|sonra|after|gov=abl|az:postp:core
            əvvəl|prep|əvvəl|before|gov=abl|az:postp:core
            haqqında|prep|haqqında|about / concerning||az:postp:core
            birlikdə|adv|birlikdə|together||az:pos:adv
            və|conj|və|and||az:conj:core
            amma|conj|amma|but||az:conj:core
            ancaq|conj|ancaq|but / only||az:conj:core
            lakin|conj|lakin|however||az:conj:core
            vəya|conj|vəya|or||az:conj:core
            yaxud|conj|yaxud|or||az:conj:core
            çünki|conj_sub|çünki|because||az:conj:core
            əgər|conj_sub|əgər|if||az:conj:core
            ki|conj_sub|ki|that (clause linker)||az:conj:core
            kı|conj_sub|ki|that (dialectal spelling)||az:conj:core
            da|part|da|also / too|harmony=back|az:conj:core
            də|part|də|also / too|harmony=front|az:conj:core
            çox|adv|çox|very / much||az:pos:adv
            daha|adv|daha|more (-er)|deg=comp|az:pos:adj
            ən|adv|ən|most (-est)|deg=sup|az:pos:adj
            indi|adv|indi|now||az:pos:adv
            sabah|adv|sabah|tomorrow / morning||az:pos:adv
            dünən|adv|dünən|yesterday||az:pos:adv
            artıq|adv|artıq|already / anymore||az:pos:adv
            həmişə|adv|həmişə|always||az:pos:adv
            salam|intj|salam|hello! / peace!||az:pos:adv
            gələ|verb|gəlmək|may come (3sg opt.)|mood=opt,per=3,num=sg|az:mood:OPT_IMP
            buyurun|intj|buyurmaq|please / go ahead!|mood=imp|az:mood:OPT_IMP
            dəyməz|intj|dəymək|you’re welcome!|polarity=neg|az:neg:verb_deyil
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

    static let azSlotQ: [SlotRule] = ["mı", "mi", "mu", "mü"].map {
        SlotRule(suffix: $0, gloss: "Q?", cardId: "az:part:q_mi")
    }

    static let azSlotCop: [SlotRule] = V2GrammarPackHelper.parseTableRows(
        """
        dırlar|they are|az:cop:pred
        dirlər|they are|az:cop:pred
        durlar|they are|az:cop:pred
        dürlər|they are|az:cop:pred
        sınız|you (pl.) are|az:cop:pred
        siniz|you (pl.) are|az:cop:pred
        sunuz|you (pl.) are|az:cop:pred
        sünüz|you (pl.) are|az:cop:pred
        dır|is|az:cop:pred
        dir|is|az:cop:pred
        dur|is|az:cop:pred
        dür|is|az:cop:pred
        yam|I am|az:cop:pred
        yəm|I am|az:cop:pred
        am|I am|az:cop:pred
        əm|I am|az:cop:pred
        san|you are|az:cop:pred
        sən|you are|az:cop:pred
        yıq|we are|az:cop:pred
        yik|we are|az:cop:pred
        yuq|we are|az:cop:pred
        yük|we are|az:cop:pred
        ıq|we are|az:cop:pred
        ik|we are|az:cop:pred
        uq|we are|az:cop:pred
        ük|we are|az:cop:pred
        """
    ).map { SlotRule(suffix: $0[0], gloss: $0[1], cardId: $0[2]) }

    static let azSlotCase: [CaseSlotRule] = V2GrammarPackHelper.parseTableRows(
        """
        ndan|from (its)|abl|az:case:ABL
        ndən|from (its)|abl|az:case:ABL
        dan|from / than|abl|az:case:ABL
        dən|from / than|abl|az:case:ABL
        nda|in (its)|loc|az:case:LOC
        ndə|in (its)|loc|az:case:LOC
        da|in / at / on|loc|az:case:LOC
        də|in / at / on|loc|az:case:LOC
        nın|of (gen.)|gen|az:case:GEN
        nin|of (gen.)|gen|az:case:GEN
        nun|of (gen.)|gen|az:case:GEN
        nün|of (gen.)|gen|az:case:GEN
        ın|of (gen.)|gen|az:case:GEN
        in|of (gen.)|gen|az:case:GEN
        un|of (gen.)|gen|az:case:GEN
        ün|of (gen.)|gen|az:case:GEN
        yla|with|ins|az:postp:core
        ylə|with|ins|az:postp:core
        la|with|ins|az:postp:core
        lə|with|ins|az:postp:core
        ya|to / for|dat|az:case:DAT
        yə|to / for|dat|az:case:DAT
        na|to (its)|dat|az:case:DAT
        nə|to (its)|dat|az:case:DAT
        a|to / for|dat|az:case:DAT
        ə|to / for|dat|az:case:DAT
        nı|the (acc.)|acc|az:case:ACC
        ni|the (acc.)|acc|az:case:ACC
        nu|the (acc.)|acc|az:case:ACC
        nü|the (acc.)|acc|az:case:ACC
        ı|the / its|acc|az:case:ACC
        i|the / its|acc|az:case:ACC
        u|the / its|acc|az:case:ACC
        ü|the / its|acc|az:case:ACC
        """
    ).map { CaseSlotRule(suffix: $0[0], gloss: $0[1], code: $0[2], cardId: $0[3]) }

    static let azSlotPoss: [SlotRule] = V2GrammarPackHelper.parseTableRows(
        """
        ımız|our|az:suff:poss
        imiz|our|az:suff:poss
        umuz|our|az:suff:poss
        ümüz|our|az:suff:poss
        mız|our|az:suff:poss
        miz|our|az:suff:poss
        muz|our|az:suff:poss
        müz|our|az:suff:poss
        ınız|your (pl.)|az:suff:poss
        iniz|your (pl.)|az:suff:poss
        unuz|your (pl.)|az:suff:poss
        ünüz|your (pl.)|az:suff:poss
        nız|your (pl.)|az:suff:poss
        niz|your (pl.)|az:suff:poss
        nuz|your (pl.)|az:suff:poss
        nüz|your (pl.)|az:suff:poss
        sı|its/his/her|az:suff:poss
        si|its/his/her|az:suff:poss
        su|its/his/her|az:suff:poss
        sü|its/his/her|az:suff:poss
        ım|my|az:suff:poss
        im|my|az:suff:poss
        um|my|az:suff:poss
        üm|my|az:suff:poss
        m|my|az:suff:poss
        ın|your|az:suff:poss
        in|your|az:suff:poss
        un|your|az:suff:poss
        ün|your|az:suff:poss
        ı|its/his/her|az:suff:poss
        i|its/his/her|az:suff:poss
        u|its/his/her|az:suff:poss
        ü|its/his/her|az:suff:poss
        """
    ).map { SlotRule(suffix: $0[0], gloss: $0[1], cardId: $0[2]) }

    static let azSlotPl: [SlotRule] = [
        SlotRule(suffix: "lar", gloss: "plural", cardId: "az:suff:plural"),
        SlotRule(suffix: "lər", gloss: "plural", cardId: "az:suff:plural")
    ]

    static let azVerbEndings: [VerbEndingRule] = buildVerbEndings()

    private static let caseFeatMap: [(String, String)] = [
        ("LOC", "az:case:LOC"), ("ABL", "az:case:ABL"), ("DAT", "az:case:DAT"),
        ("ACC", "az:case:ACC"), ("GEN", "az:case:GEN")
    ]

    private static func buildVerbEndings() -> [VerbEndingRule] {
        var out: [VerbEndingRule] = []
        for (v4, v2) in [("ı", "a"), ("i", "ə"), ("u", "a"), ("ü", "ə")] {
            let p1p: String
            switch v4 {
            case "ı": p1p = "ıq"
            case "i": p1p = "ik"
            case "u": p1p = "uq"
            default: p1p = "ük"
            }
            let d1p = v2 == "a" ? "q" : "k"
            addProgAndPastEndings(&out, v4: v4, v2: v2, p1p: p1p, d1p: d1p)
            addEvidAndImpEndings(&out, v4: v4, v2: v2, p1p: p1p)
        }
        out.append(contentsOf: staticVerbEndings())
        return out.sorted { $0.suffix.count > $1.suffix.count }
    }

    private static func verbRule(
        _ suffix: String, _ gloss: String, _ feats: String, _ cids: [String]
    ) -> VerbEndingRule {
        VerbEndingRule(
            suffix: suffix, gloss: gloss, features: V2GrammarPackHelper.parseFeatMap(feats), cardIds: cids
        )
    }

    private static func addProgAndPastEndings(
        _ out: inout [VerbEndingRule], v4: String, v2: String, p1p: String, d1p: String
    ) {
        let np = ["az:neg:verb_deyil", "az:tense:PROG"]
        let pr = ["az:tense:PROG"]
        let nd = ["az:neg:verb_deyil", "az:tense:PAST_DI"]
        let pd = ["az:tense:PAST_DI"]
        out.append(contentsOf: [
            verbRule("m\(v4)r\(v2)m", "not ~ing (1sg)", "tense=prog,per=1,num=sg,polarity=neg", np),
            verbRule("m\(v4)rs\(v2)n", "not ~ing (2sg)", "tense=prog,per=2,num=sg,polarity=neg", np),
            verbRule("m\(v4)r\(p1p)", "not ~ing (1pl)", "tense=prog,per=1,num=pl,polarity=neg", np),
            verbRule("m\(v4)rs\(v4)n\(v4)z", "not ~ing (2pl)", "tense=prog,per=2,num=pl,polarity=neg", np),
            verbRule("m\(v4)rl\(v2)r", "not ~ing (3pl)", "tense=prog,per=3,num=pl,polarity=neg", np),
            verbRule("m\(v4)r", "not ~ing (3sg)", "tense=prog,per=3,num=sg,polarity=neg", np)
        ])
        for y in ["y", ""] {
            out.append(contentsOf: [
                verbRule("\(y)\(v4)r\(v2)m", "~ing (1sg)", "tense=prog,per=1,num=sg", pr),
                verbRule("\(y)\(v4)rs\(v2)n", "~ing (2sg)", "tense=prog,per=2,num=sg", pr),
                verbRule("\(y)\(v4)r\(p1p)", "~ing (1pl)", "tense=prog,per=1,num=pl", pr),
                verbRule("\(y)\(v4)rs\(v4)n\(v4)z", "~ing (2pl)", "tense=prog,per=2,num=pl", pr),
                verbRule("\(y)\(v4)rl\(v2)r", "~ing (3pl)", "tense=prog,per=3,num=pl", pr),
                verbRule("\(y)\(v4)r", "~ing (3sg)", "tense=prog,per=3,num=sg", pr)
            ])
        }
        out.append(contentsOf: [
            verbRule("m\(v2)d\(v4)m", "didn’t (1sg)", "tense=past,per=1,num=sg,polarity=neg", nd),
            verbRule("m\(v2)d\(v4)n", "didn’t (2sg)", "tense=past,per=2,num=sg,polarity=neg", nd),
            verbRule("m\(v2)d\(v4)", "didn’t (3sg)", "tense=past,per=3,num=sg,polarity=neg", nd),
            verbRule("d\(v4)l\(v2)r", "past (3pl, seen)", "tense=past,per=3,num=pl", pd),
            verbRule("d\(v4)n\(v4)z", "past (2pl, seen)", "tense=past,per=2,num=pl", pd),
            verbRule("d\(v4)\(d1p)", "past (1pl, seen)", "tense=past,per=1,num=pl", pd),
            verbRule("d\(v4)m", "past (1sg, seen)", "tense=past,per=1,num=sg", pd),
            verbRule("d\(v4)n", "past (2sg, seen)", "tense=past,per=2,num=sg", pd),
            verbRule("d\(v4)", "past (3sg, seen)", "tense=past,per=3,num=sg", pd)
        ])
    }

    private static func addEvidAndImpEndings(
        _ out: inout [VerbEndingRule], v4: String, v2: String, p1p: String
    ) {
        let ev = ["az:tense:EVID"]
        let im = ["az:mood:OPT_IMP"]
        out.append(contentsOf: [
            verbRule("m\(v4)ş\(v2)m", "have ~ed (1sg evid.)", "tense=evid,per=1,num=sg", ev),
            verbRule("m\(v4)şs\(v2)n", "have ~ed (2sg evid.)", "tense=evid,per=2,num=sg", ev),
            verbRule("m\(v4)ş\(p1p)", "have ~ed (1pl evid.)", "tense=evid,per=1,num=pl", ev),
            verbRule("m\(v4)şd\(v4)r", "has ~ed (evid.)", "tense=evid,per=3,num=sg", ev),
            verbRule("m\(v4)şl\(v2)r", "have ~ed (3pl evid.)", "tense=evid,per=3,num=pl", ev),
            verbRule("m\(v4)ş", "apparently ~ed (evid.)", "tense=evid", ev),
            verbRule("y\(v4)bl\(v2)r", "have ~ed (3pl evid.)", "tense=evid,per=3,num=pl", ev),
            verbRule("\(v4)bl\(v2)r", "have ~ed (3pl evid.)", "tense=evid,per=3,num=pl", ev),
            verbRule("y\(v4)bs\(v2)n", "have ~ed (2sg evid.)", "tense=evid,per=2,num=sg", ev),
            verbRule("\(v4)bs\(v2)n", "have ~ed (2sg evid.)", "tense=evid,per=2,num=sg", ev),
            verbRule("y\(v4)b", "has ~ed / conv. (evid.)", "tense=evid,per=3,num=sg", ev),
            verbRule("\(v4)b", "has ~ed / conv. (evid.)", "tense=evid,per=3,num=sg", ev),
            verbRule("y\(v4)n", "polite imp. (2pl)", "mood=imp,per=2,num=pl", im),
            verbRule("\(v4)n", "polite imp. (2pl)", "mood=imp,per=2,num=pl", im)
        ])
    }

    private static func staticVerbEndings() -> [VerbEndingRule] {
        V2GrammarPackHelper.parseTableRows(
            """
            yacağam|will (1sg)|tense=fut,per=1,num=sg|az:tense:FUT,az:phon:softening
            acağam|will (1sg)|tense=fut,per=1,num=sg|az:tense:FUT,az:phon:softening
            yəcəyəm|will (1sg)|tense=fut,per=1,num=sg|az:tense:FUT,az:phon:softening
            əcəyəm|will (1sg)|tense=fut,per=1,num=sg|az:tense:FUT,az:phon:softening
            yacağıq|will (1pl)|tense=fut,per=1,num=pl|az:tense:FUT,az:phon:softening
            acağıq|will (1pl)|tense=fut,per=1,num=pl|az:tense:FUT,az:phon:softening
            yəcəyik|will (1pl)|tense=fut,per=1,num=pl|az:tense:FUT,az:phon:softening
            əcəyik|will (1pl)|tense=fut,per=1,num=pl|az:tense:FUT,az:phon:softening
            yacaqsan|will (2sg)|tense=fut,per=2,num=sg|az:tense:FUT
            acaqsan|will (2sg)|tense=fut,per=2,num=sg|az:tense:FUT
            yəcəksən|will (2sg)|tense=fut,per=2,num=sg|az:tense:FUT
            əcəksən|will (2sg)|tense=fut,per=2,num=sg|az:tense:FUT
            yacaq|will (3sg)|tense=fut,per=3,num=sg|az:tense:FUT
            acaq|will (3sg)|tense=fut,per=3,num=sg|az:tense:FUT
            yəcək|will (3sg)|tense=fut,per=3,num=sg|az:tense:FUT
            əcək|will (3sg)|tense=fut,per=3,num=sg|az:tense:FUT
            masa|if not (cond.)|mood=cond,polarity=neg|az:neg:verb_deyil,az:mood:OPT_IMP
            məsə|if not (cond.)|mood=cond,polarity=neg|az:neg:verb_deyil,az:mood:OPT_IMP
            sa|if (cond.)|mood=cond|az:mood:OPT_IMP
            sə|if (cond.)|mood=cond|az:mood:OPT_IMP
            yaq|let’s! (1pl opt.)|mood=opt,per=1,num=pl|az:mood:OPT_IMP
            aq|let’s! (1pl opt.)|mood=opt,per=1,num=pl|az:mood:OPT_IMP
            yək|let’s! (1pl opt.)|mood=opt,per=1,num=pl|az:mood:OPT_IMP
            ək|let’s! (1pl opt.)|mood=opt,per=1,num=pl|az:mood:OPT_IMP
            ərsən|aorist (2sg)|tense=aor,per=2,num=sg|az:tense:FUT
            arsan|aorist (2sg)|tense=aor,per=2,num=sg|az:tense:FUT
            ərəm|aorist (1sg)|tense=aor,per=1,num=sg|az:tense:FUT
            aram|aorist (1sg)|tense=aor,per=1,num=sg|az:tense:FUT
            ıp|has ~ed / conv.|tense=evid,per=3,num=sg|az:tense:EVID
            ip|has ~ed / conv.|tense=evid,per=3,num=sg|az:tense:EVID
            up|has ~ed / conv.|tense=evid,per=3,num=sg|az:tense:EVID
            üp|has ~ed / conv.|tense=evid,per=3,num=sg|az:tense:EVID
            ar|aorist|tense=aor|az:tense:FUT
            ər|aorist|tense=aor|az:tense:FUT
            maz|neg. aorist|tense=aor,polarity=neg|az:neg:verb_deyil,az:tense:FUT
            məz|neg. aorist|tense=aor,polarity=neg|az:neg:verb_deyil,az:tense:FUT
            manı|verbal noun (acc.)|form=vnoun,case=acc|az:case:ACC
            məni|verbal noun (acc.)|form=vnoun,case=acc|az:case:ACC
            mağı|infinitive (acc.)|form=vnoun,case=acc|az:case:ACC,az:phon:softening
            məyi|infinitive (acc.)|form=vnoun,case=acc|az:case:ACC,az:phon:softening
            mağa|in order to (dat.)|form=vnoun,case=dat|az:case:DAT,az:phon:softening
            məyə|in order to (dat.)|form=vnoun,case=dat|az:case:DAT,az:phon:softening
            dığını|that ~ed (ptcp. acc.)|form=ptcp,case=acc|az:case:ACC,az:phon:softening
            diyini|that ~ed (ptcp. acc.)|form=ptcp,case=acc|az:case:ACC,az:phon:softening
            duğunu|that ~ed (ptcp. acc.)|form=ptcp,case=acc|az:case:ACC,az:phon:softening
            düyünü|that ~ed (ptcp. acc.)|form=ptcp,case=acc|az:case:ACC,az:phon:softening
            dıqlarını|what they ~ed (acc.)|form=ptcp,case=acc,num=pl|az:case:ACC
            diklərini|what they ~ed (acc.)|form=ptcp,case=acc,num=pl|az:case:ACC
            duqlarını|what they ~ed (acc.)|form=ptcp,case=acc,num=pl|az:case:ACC
            düklərini|what they ~ed (acc.)|form=ptcp,case=acc,num=pl|az:case:ACC
            malıydı|had to ~ (nec. past)|mood=nec,tense=past|az:tense:PAST_DI
            məliydi|had to ~ (nec. past)|mood=nec,tense=past|az:tense:PAST_DI
            malı|must / should (-malı)|mood=nec|az:mood:OPT_IMP
            məli|must / should (-məli)|mood=nec|az:mood:OPT_IMP
            ərsiz|can/aorist (2pl colloq.)|tense=aor,per=2,num=pl|az:tense:FUT
            arsız|can/aorist (2pl colloq.)|tense=aor,per=2,num=pl|az:tense:FUT
            ərsiniz|can/aorist (2pl)|tense=aor,per=2,num=pl|az:tense:FUT
            arsınız|can/aorist (2pl)|tense=aor,per=2,num=pl|az:tense:FUT
            irdi|was ~ing (impf.)|tense=past,aspect=prog|az:tense:PROG,az:tense:PAST_DI
            ırdı|was ~ing (impf.)|tense=past,aspect=prog|az:tense:PROG,az:tense:PAST_DI
            urdu|was ~ing (impf.)|tense=past,aspect=prog|az:tense:PROG,az:tense:PAST_DI
            ürdü|was ~ing (impf.)|tense=past,aspect=prog|az:tense:PROG,az:tense:PAST_DI
            ma|verbal noun / neg. imp.|form=vnoun|az:mood:OPT_IMP
            mə|verbal noun / neg. imp.|form=vnoun|az:mood:OPT_IMP
            """
        ).map {
            VerbEndingRule(
                suffix: $0[0],
                gloss: $0[1],
                features: V2GrammarPackHelper.parseFeatMap($0[2]),
                cardIds: $0[3].split(separator: ",").map(String.init)
            )
        }
    }

    /// Proper Azerbaijani lowercase preserving `ə, ğ, ı, ö, ş, ü, ç` (`İ -> i`, `I -> ı`).
    static func foldAz(_ s: String) -> String {
        s.precomposedStringWithCanonicalMapping
            .replacingOccurrences(of: "İ", with: "i")
            .replacingOccurrences(of: "I", with: "ı")
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
    }

    /// Chat-tolerant ASCII fold for phrase & register matching.
    static func asciiFoldAz(_ s: String) -> String {
        foldAz(s)
            .replacingOccurrences(of: "ə", with: "e")
            .replacingOccurrences(of: "ı", with: "i")
            .replacingOccurrences(of: "ş", with: "s")
            .replacingOccurrences(of: "ç", with: "c")
            .replacingOccurrences(of: "ğ", with: "g")
            .replacingOccurrences(of: "ö", with: "o")
            .replacingOccurrences(of: "ü", with: "u")
    }

    static func harmonyTagAz(_ stem: String) -> String {
        guard let lastV = stem.last(where: { azVowels.contains($0) }) else { return "" }
        return azBackV.contains(lastV) ? "back vowels" : "front vowels"
    }

    static func azVowelOk(_ stem: String, suf: String) -> Bool {
        guard let sv = stem.last(where: { azVowels.contains($0) }),
            let fv = suf.first(where: { azVowels.contains($0) })
        else { return true }
        return azBackV.contains(sv) == azBackV.contains(fv)
    }

    static func humanAzFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NEG") {
            f["polarity"] = "neg"
            cards.append("az:neg:verb_deyil")
        }
        if parts.contains("FH") || parts.contains("RPRT") || parts.contains("INFR") || parts.contains("EVID") {
            f["tense"] = "evid"
            cards.append("az:tense:EVID")
        } else if parts.contains("PROG") || parts.contains("PRS") {
            f["tense"] = "prog"
            cards.append("az:tense:PROG")
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("az:tense:PAST_DI")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("az:tense:FUT")
        }
        for (c, cid) in caseFeatMap where parts.contains(c) {
            f["case"] = c.lowercased()
            cards.append(cid)
            break
        }
        if parts.contains("PL") && !parts.contains("1") && !parts.contains("2") && !parts.contains("3") {
            f["num"] = "pl"
            cards.append("az:suff:plural")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [f["case"] ?? "", f["tense"] ?? "", perNum, f["polarity"] == "neg" ? "neg" : ""]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            let lem = p?.lemma ?? ""
            if feats["tense"] == "evid" {
                out.append(
                    ClauseBracket(
                        type: "evidential_perfect_az",
                        shortLabel: "evidential",
                        label: "Azerbaijani evidential / narrative perfect (\(raw))",
                        surface: raw,
                        explanation:
                            "Narrative/evidential past “\(raw)” (\(lem)) marks completed present relevance,"
                            + " discovery, or reported action.",
                        startIdx: wi,
                        endIdx: wi
                    )
                )
            }
            if feats["tense"] == "prog" {
                out.append(
                    ClauseBracket(
                        type: "progressive_ir_az",
                        shortLabel: "pres.-prog. -ır",
                        label: "Present-progressive -ır/-ir/-ur/-ür (\(raw))",
                        surface: raw,
                        explanation: "4-way harmonized Azerbaijani present-progressive on \(lem).",
                        startIdx: wi,
                        endIdx: wi
                    )
                )
            }
            if feats["q"] == "yes" {
                out.append(
                    ClauseBracket(
                        type: "suffixed_question_mi_az",
                        shortLabel: "question -mı",
                        label: "4-way suffixed question particle (\(raw))",
                        surface: raw,
                        explanation:
                            "Azerbaijani attaches harmonized -mı/-mi/-mu/-mü directly onto the predicate word.",
                        startIdx: wi,
                        endIdx: wi
                    )
                )
            }
            detectPairBrackets(
                tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, p: p, feats: feats, out: &out
            )
        }
        return out
    }

    private static func detectPairBrackets(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        k: Int,
        wi: Int,
        raw: String,
        p: UniversalEntry?,
        feats: [String: String],
        out: inout [ClauseBracket]
    ) {
        if feats["case"] == "gen" && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let p2 = tokens[wj].primary
            if p2?.features["poss"] == "yes" || (p2?.morphemes.count ?? 0) >= 2 {
                let r2 = tokens[wj].raw
                out.append(
                    ClauseBracket(
                        type: "genitive_possessive_az",
                        shortLabel: "gen. + poss.",
                        label: "Genitive-possessive construction (\(raw) \(r2))",
                        surface: "\(raw) \(r2)",
                        explanation: "Genitive possessor “\(raw)” pairs with possessive suffix on “\(r2)”.",
                        startIdx: wi,
                        endIdx: wj
                    )
                )
            }
        }
        if p?.pos == "prep" && k > 0 {
            let wp = wordIdxs[k - 1]
            let rp = tokens[wp].raw
            out.append(
                ClauseBracket(
                    type: "postposition_az",
                    shortLabel: "postp. \(raw)",
                    label: "Azerbaijani postposition (\(rp) \(raw))",
                    surface: "\(rp) \(raw)",
                    explanation: "Postposition “\(raw)” stands after its complement “\(rp)”.",
                    startIdx: wp,
                    endIdx: wi
                )
            )
        }
    }
}
