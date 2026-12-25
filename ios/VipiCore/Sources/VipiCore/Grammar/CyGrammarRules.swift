import Foundation

/// Static Welsh (`cy`) Celtic initial consonant mutations (Soft / Nasal / Aspirate), VSO `bod+yn/wedi`,
/// and conjugated preposition rules.
enum CyGrammarRules {
    struct CliticSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct ConjPrepSpec: Sendable {
        let basePrep: String
        let gloss: String
        let features: [String: String]
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct MutationCand: Sendable {
        let radicalLow: String
        let mutType: String
        let rule: String
    }

    struct VerbSuffixRule: Sendable {
        let suffix: String
        let features: [String: String]
        let cardId: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexCy = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀ-ÖØ-öø-ÿŴŵŶŷ]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿŴŵŶŷ]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÀ-ÖØ-öø-ÿŴŵŶŷ]"#)

    static let cliticSplitOrder = ["'th", "'ch", "'r", "'n", "'i", "'u", "'w", "'m"]

    static let cliticSuffixes: [String: CliticSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            'r|det|y|the (post-vowel)|def=def|cy:det:article
            'n|part|yn|in / aspect / pred.||cy:asp:yn,cy:pred:yn
            'i|pron|ei|his / her / him / her|per=3,num=sg|cy:pron:core
            'u|pron|eu|their / them|per=3,num=pl|cy:pron:core
            'w|pron|ei|his / her / its (after i)|per=3|cy:pron:core
            'm|pron|fy|my / me|per=1,num=sg|cy:pron:core
            'th|pron|dy|your / you|per=2,num=sg|cy:pron:core
            'ch|pron|eich|your / you (pl./pol.)|per=2,num=pl|cy:pron:core
            """
        ).map { p in
            (
                p[0],
                CliticSpec(
                    pos: p[1], lemma: p[2], gloss: p[3],
                    features: V2GrammarPackHelper.parseFeatMap(p[4]),
                    cardIds: p[5].split(separator: ",").map(String.init)
                )
            )
        }
    )

    static let softRev: [(String, [String])] = [
        ("dd", ["d"]), ("g", ["c"]), ("b", ["p"]), ("d", ["t"]),
        ("f", ["b", "m"]), ("l", ["ll"]), ("r", ["rh"])
    ]
    static let nasalRev: [(String, [String])] = [
        ("ngh", ["c"]), ("mh", ["p"]), ("nh", ["t"]), ("ng", ["g"]), ("m", ["b"]), ("n", ["d"])
    ]
    static let aspRev: [(String, [String])] = [("ch", ["c"]), ("ph", ["p"]), ("th", ["t"])]

    static let smTriggers: Set<String> = [
        "i", "o", "am", "ar", "at", "dan", "dros", "drwy", "gan", "heb", "hyd", "tan", "trwy", "wrth",
        "dy", "dau", "dwy", "neu", "pan", "mor", "rhy", "yn", "'n", "y", "'r", "yr", "ei", "un",
        "gath", "cath", "dinas", "tref", "hwyl", "noswaith", "afon", "ffordd", "gwlad", "merch", "mam", "prysur"
    ]
    static let nmTriggers: Set<String> = ["fy", "yn", "ym", "yng"]
    static let amTriggers: Set<String> = ["a", "â", "gyda", "tri", "chwe", "tua", "ei", "oni"]

    static let bodForms: Set<String> = [
        "bod", "fod", "dw", "ydw", "rydw", "wyf", "wyt", "ydwyt", "rwyt", "mae", "ydy", "yw", "sy", "sydd",
        "dyn", "ydyn", "rydyn", "ydym", "dych", "dach", "ydych", "rydych", "maen", "maent",
        "roeddwn", "roeddet", "roedd", "oedd", "roedden", "roeddech", "bu", "bum",
        "bydda", "byddi", "bydd", "byddwn", "byddwch", "byddan", "baswn", "baset", "basai", "basen",
        "dydw", "dwyt", "dydy", "does", "oes", "nid", "nag", "nac"
    ]

    static let conjPreps: [String: ConjPrepSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            arnaf|ar|on me (1sg)|per=1,num=sg
            arna|ar|on me (1sg colloq.)|per=1,num=sg
            arnat|ar|on you (2sg)|per=2,num=sg
            arno|ar|on him/it (3m)|per=3,num=sg,gen=m
            arni|ar|on her/it (3f)|per=3,num=sg,gen=f
            arnom|ar|on us (1pl)|per=1,num=pl
            arnon|ar|on us (1pl)|per=1,num=pl
            arnoch|ar|on you (2pl/chi)|per=2,num=pl
            arnynt|ar|on them (3pl)|per=3,num=pl
            arnyn|ar|on them (3pl)|per=3,num=pl
            gen|gan|with me (have, 1sg)|per=1,num=sg
            gennyf|gan|with me (1sg)|per=1,num=sg
            gennyt|gan|with you (2sg)|per=2,num=sg
            ganddo|gan|with him (3m)|per=3,num=sg,gen=m
            ganddi|gan|with her (3f)|per=3,num=sg,gen=f
            gennym|gan|with us (1pl)|per=1,num=pl
            gennych|gan|with you (2pl/chi)|per=2,num=pl
            ganddynt|gan|with them (3pl)|per=3,num=pl
            imi|i|to/for me (1sg)|per=1,num=sg
            iti|i|to/for you (2sg)|per=2,num=sg
            iddo|i|to/for him (3m)|per=3,num=sg,gen=m
            iddi|i|to/for her (3f)|per=3,num=sg,gen=f
            inni|i|to/for us (1pl)|per=1,num=pl
            ichwi|i|to/for you (2pl)|per=2,num=pl
            iddynt|i|to/for them (3pl)|per=3,num=pl
            iddyn|i|to/for them (3pl)|per=3,num=pl
            wrtha|wrth|to/by me (1sg)|per=1,num=sg
            wrthaf|wrth|to/by me (1sg)|per=1,num=sg
            wrthot|wrth|to/by you (2sg)|per=2,num=sg
            wrtho|wrth|to/by him (3m)|per=3,num=sg,gen=m
            wrthi|wrth|to/by her (3f)|per=3,num=sg,gen=f
            wrthon|wrth|to/by us (1pl)|per=1,num=pl
            wrthoch|wrth|to/by you (2pl)|per=2,num=pl
            wrthyn|wrth|to/by them (3pl)|per=3,num=pl
            amdana|am|about me (1sg)|per=1,num=sg
            amdano|am|about him (3m)|per=3,num=sg,gen=m
            amdani|am|about her (3f)|per=3,num=sg,gen=f
            amdanon|am|about us (1pl)|per=1,num=pl
            ohono|o|of him/it (3m)|per=3,num=sg,gen=m
            ohoni|o|of her/it (3f)|per=3,num=sg,gen=f
            ohonyn|o|of them (3pl)|per=3,num=pl
            ataf|at|toward me (1sg)|per=1,num=sg
            ato|at|toward him (3m)|per=3,num=sg,gen=m
            ati|at|toward her (3f)|per=3,num=sg,gen=f
            """
        ).map {
            ($0[0], ConjPrepSpec(basePrep: $0[1], gloss: $0[2], features: V2GrammarPackHelper.parseFeatMap($0[3])))
        }
    )

    static let closedExactCy: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            y|det|y|the (before cons.)|def=def|cy:det:article
            yr|det|y|the (before vowel/h)|def=def|cy:det:article
            'r|det|y|the (after vowel)|def=def|cy:det:article
            yn|part|yn|in / aspect / pred.||cy:asp:yn,cy:pred:yn
            'n|part|yn|aspect / pred. (’n)||cy:asp:yn,cy:pred:yn
            ym|prep|yn|in (+ Nasal Mut. m-)|mut_trig=nasal|cy:mut:nasal,cy:prep:core
            yng|prep|yn|in (+ Nasal Mut. ng-)|mut_trig=nasal|cy:mut:nasal,cy:prep:core
            wedi|aux|wedi|after / have (perf.)|asp=perf|cy:asp:wedi
            dim|part|dim|no / nothing|polarity=neg|cy:neg:ddim
            ddim|part|dim|not (soft-mut. dim!)|polarity=neg,mutation=soft|cy:neg:ddim,cy:mut:soft
            nid|part|ni|not (literary)|polarity=neg|cy:neg:ddim
            nad|part|na|that not (neg. sub.)|polarity=neg|cy:neg:ddim
            hyn|pron|hyn|this / these||cy:pron:core
            hynny|pron|hynny|that / those||cy:pron:core
            er|prep|er|for / since / despite||cy:prep:core
            â|prep|â|with (+AM)|mut_trig=aspirate|cy:prep:core
            ni|pron|ni|we / us|per=1,num=pl|cy:pron:core
            nac|part|na|no / nor|polarity=neg|cy:neg:ddim
            nag|part|na|no / than|polarity=neg|cy:neg:ddim
            bod|verb|bod|to be (verb-noun)|form=vn|cy:verb:bod,cy:verb:vn
            dw|aux|bod|am (1sg colloq.)|tense=pres,per=1,num=sg|cy:verb:bod
            ydw|aux|bod|am (1sg)|tense=pres,per=1,num=sg|cy:verb:bod
            rydw|aux|bod|am (1sg)|tense=pres,per=1,num=sg|cy:verb:bod
            wyt|aux|bod|are (2sg ti)|tense=pres,per=2,num=sg|cy:verb:bod
            rwyt|aux|bod|are (2sg)|tense=pres,per=2,num=sg|cy:verb:bod
            mae|aux|bod|is / are (3sg)|tense=pres,per=3,num=sg|cy:verb:bod
            ydy|aux|bod|is (3sg Q/ans)|tense=pres,per=3,num=sg|cy:verb:bod
            yw|aux|bod|is (3sg ident.)|tense=pres,per=3,num=sg|cy:verb:bod
            sy|aux|bod|who/which is (rel.)|tense=pres,rel=yes|cy:verb:bod
            sydd|aux|bod|who/which is (rel.)|tense=pres,rel=yes|cy:verb:bod
            dyn|aux|bod|are (1pl)|tense=pres,per=1,num=pl|cy:verb:bod
            dych|aux|bod|are (2pl/chi)|tense=pres,per=2,num=pl|cy:verb:bod
            dach|aux|bod|are (2pl North)|tense=pres,per=2,num=pl|cy:verb:bod
            ydych|aux|bod|are (2pl/chi)|tense=pres,per=2,num=pl|cy:verb:bod
            maen|aux|bod|are (3pl)|tense=pres,per=3,num=pl|cy:verb:bod
            dydw|aux|bod|am not (1sg neg)|tense=pres,per=1,num=sg,polarity=neg|cy:neg:ddim,cy:verb:bod
            dydy|aux|bod|is not (3sg neg)|tense=pres,per=3,num=sg,polarity=neg|cy:neg:ddim,cy:verb:bod
            oes|aux|bod|is there (Q/exist)|tense=pres,per=3,num=sg|cy:verb:bod
            does|aux|bod|there isn’t (neg)|tense=pres,per=3,num=sg,polarity=neg|cy:neg:ddim,cy:verb:bod
            roedd|aux|bod|was (3sg impf)|tense=past,per=3,num=sg|cy:verb:bod
            oedd|aux|bod|was (3sg impf)|tense=past,per=3,num=sg|cy:verb:bod
            roeddwn|aux|bod|was (1sg impf)|tense=past,per=1,num=sg|cy:verb:bod
            bydda|aux|bod|will be (1sg)|tense=fut,per=1,num=sg|cy:tense:FUT,cy:verb:bod
            byddi|aux|bod|will be (2sg)|tense=fut,per=2,num=sg|cy:tense:FUT,cy:verb:bod
            bydd|aux|bod|will be (3sg)|tense=fut,per=3,num=sg|cy:tense:FUT,cy:verb:bod
            byddwn|aux|bod|will/would be (1pl/1sg)|mood=cond,per=1|cy:mood:COND,cy:verb:bod
            baswn|aux|bod|would be (1sg)|mood=cond,per=1,num=sg|cy:mood:COND,cy:verb:bod
            baset|aux|bod|would be (2sg)|mood=cond,per=2,num=sg|cy:mood:COND,cy:verb:bod
            basai|aux|bod|would be (3sg)|mood=cond,per=3,num=sg|cy:mood:COND,cy:verb:bod
            es|verb|mynd|went (1sg)|tense=past,per=1,num=sg|cy:tense:PST
            aeth|verb|mynd|went (3sg)|tense=past,per=3,num=sg|cy:tense:PST
            des|verb|dod|came (1sg)|tense=past,per=1,num=sg|cy:tense:PST
            daeth|verb|dod|came (3sg)|tense=past,per=3,num=sg|cy:tense:PST
            gwnes|verb|gwneud|did (1sg)|tense=past,per=1,num=sg|cy:tense:PST
            gwnaeth|verb|gwneud|did (3sg)|tense=past,per=3,num=sg|cy:tense:PST
            dewch|verb|dod|come! (imp. pl/chi)|mood=imp,per=2,num=pl|cy:mood:IMP
            gwela|verb|gweld|will see (1sg)|tense=fut,per=1,num=sg|cy:tense:FUT
            gwelwch|verb|gweld|you see (2pl/chi)|tense=pres,per=2,num=pl|cy:tense:FUT
            i|prep|i|to (+SM) / I (pron.)||cy:prep:core,cy:pron:core
            fi|pron|fi|I / me|per=1,num=sg|cy:pron:core
            ti|pron|ti|you (informal sg.)|per=2,num=sg|cy:pron:core
            di|pron|ti|you (echo/obj. 2sg)|per=2,num=sg|cy:pron:core
            e|pron|ef|he / him (South)|per=3,num=sg,gen=m|cy:pron:core
            fe|pron|ef|he / him (South)|per=3,num=sg,gen=m|cy:pron:core
            fo|pron|ef|he / him (North)|per=3,num=sg,gen=m|cy:pron:core
            hi|pron|hi|she / her|per=3,num=sg,gen=f|cy:pron:core
            chi|pron|chi|you (pl. / polite)|per=2,num=pl|cy:pron:core
            nhw|pron|hwy|they / them|per=3,num=pl|cy:pron:core
            fy|det|fy|my (+ Nasal Mut.!)|per=1,num=sg,mut_trig=nasal|cy:mut:nasal,cy:pron:core
            dy|det|dy|your (+ Soft Mut.!)|per=2,num=sg,mut_trig=soft|cy:mut:soft,cy:pron:core
            ei|det|ei|his (+SM) / her (+AM)|per=3,num=sg|cy:mut:soft,cy:pron:core
            ein|det|ein|our|per=1,num=pl|cy:pron:core
            eich|det|eich|your (pl./polite)|per=2,num=pl|cy:pron:core
            eu|det|eu|their|per=3,num=pl|cy:pron:core
            popeth|pron|popeth|everything||cy:pron:core
            beth|pron|beth|what||cy:pron:core
            pwy|pron|pwy|who||cy:pron:core
            o|prep|o|from / of (+SM)|mut_trig=soft|cy:prep:core
            am|prep|am|for / about / at (+SM)|mut_trig=soft|cy:prep:core
            ar|prep|ar|on (+SM)|mut_trig=soft|cy:prep:core
            gan|prep|gan|by / with (+SM)|mut_trig=soft|cy:prep:core
            gyda|prep|gyda|with (+AM)|mut_trig=aspirate|cy:prep:core
            wrth|prep|wrth|by / next to (+SM)|mut_trig=soft|cy:prep:core
            mewn|prep|mewn|in (indefinite)||cy:prep:core
            dros|prep|dros|over / for (+SM)|mut_trig=soft|cy:prep:core
            trwy|prep|trwy|through (+SM)|mut_trig=soft|cy:prep:core
            heb|prep|heb|without (+SM)|mut_trig=soft|cy:prep:core
            a|conj|a|and (+Aspirate Mut.)|mut_trig=aspirate|cy:conj:core,cy:mut:aspirate
            ac|conj|a|and (before vowel)||cy:conj:core
            ond|conj|ond|but||cy:conj:core
            neu|conj|neu|or (+SM)|mut_trig=soft|cy:conj:core
            os|conj_sub|os|if||cy:conj:core
            pan|conj_sub|pan|when (+SM)|mut_trig=soft|cy:conj:core
            oherwydd|conj_sub|oherwydd|because||cy:conj:core
            fel|prep|fel|like / as||cy:prep:core
            sut|adv|sut|how||cy:pos:adv
            shwmae|intj|shwmae|hey! / how’s it going?||cy:pos:adv
            helo|intj|helo|hello!||cy:pos:adv
            diolch|intj|diolch|thank you / thanks!||cy:pos:adv
            croeso|intj|croeso|welcome / you’re welcome||cy:pos:adv
            hwyl|noun|hwyl|fun / cheer / bye!|gen=f|cy:pos:noun
            iawn|adv|iawn|very / fine / okay!||cy:pos:adv
            heddiw|adv|heddiw|today||cy:pos:adv
            yfory|adv|yfory|tomorrow||cy:pos:adv
            ddoe|adv|ddoe|yesterday||cy:pos:adv
            nawr|adv|nawr|now (South)||cy:pos:adv
            rwan|adv|rŵan|now (North)||cy:pos:adv
            yma|adv|yma|here||cy:pos:adv
            yna|adv|yna|there / then||cy:pos:adv
            eisiau|noun|eisiau|want / need||cy:verb:vn
            gwbl|noun|cwbl|all (soft-mut.: o gwbl)|mutation=soft|cy:mut:soft,cy:pos:noun
            ots|noun|ots|matter / odds (dim ots)||cy:pos:noun
            mewn_adv|adv|mewn|in / inside||cy:pos:adv
            """
        ).map { p in
            (
                p[0],
                ClosedSpec(
                    pos: p[1], lemma: p[2], gloss: p[3],
                    features: V2GrammarPackHelper.parseFeatMap(p[4]),
                    cardIds: p[5].split(separator: ",").map(String.init)
                )
            )
        }
    )

    static let verbSuffixRules: [VerbSuffixRule] = [
        VerbSuffixRule(suffix: "ais", features: ["tense": "past", "per": "1", "num": "sg"], cardId: "cy:tense:PST"),
        VerbSuffixRule(suffix: "aist", features: ["tense": "past", "per": "2", "num": "sg"], cardId: "cy:tense:PST"),
        VerbSuffixRule(suffix: "odd", features: ["tense": "past", "per": "3", "num": "sg"], cardId: "cy:tense:PST"),
        VerbSuffixRule(suffix: "wch", features: ["mood": "imp", "per": "2", "num": "pl"], cardId: "cy:mood:IMP")
    ]

    private static let gDelInitials = "aeiouwyrlâêîôûŵŷ"
    private static let nmPriorityPrevs: Set<String> = ["fy", "ym", "yng"]
    private static let amPriorityPrevs: Set<String> = ["a", "â", "gyda", "tri", "chwe", "tua"]
    private static let aspectMarkers: Set<String> = ["yn", "'n", "wedi"]

    static func foldCy(_ s: String) -> String {
        let t =
            s.replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "‘", with: "'")
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return V2GrammarPackHelper.stripNonSpacingMarks(t)
    }

    static func unmutateCandidatesCy(_ low: String, prevLow: String = "") -> [MutationCand] {
        var out: [MutationCand] = []
        var seen = Set<String>()

        func add(_ cand: String, _ mtype: String, _ rule: String) {
            if cand.count >= 2 && seen.insert("\(cand)|\(mtype)").inserted {
                out.append(MutationCand(radicalLow: cand, mutType: mtype, rule: rule))
            }
        }

        func emitTable(_ table: [(String, [String])], _ mtype: String, skipDd: Bool) {
            for (pref, rads) in table where low.hasPrefix(pref) && low.count > pref.count {
                if skipDd && pref == "d" && low.hasPrefix("dd") { continue }
                let tail = String(low.dropFirst(pref.count))
                for rad in rads { add(rad + tail, mtype, "\(rad) → \(pref)") }
            }
        }

        func emitNm() { emitTable(nasalRev, "nasal", skipDd: false) }
        func emitAm() { emitTable(aspRev, "aspirate", skipDd: false) }
        func emitSm() {
            emitTable(softRev, "soft", skipDd: true)
            if let ch = low.first, gDelInitials.contains(ch) { add("g" + low, "soft", "g → ∅") }
        }

        if nmPriorityPrevs.contains(prevLow) || prevLow == "yn" {
            emitNm()
            emitSm()
            emitAm()
        } else if amPriorityPrevs.contains(prevLow) {
            emitAm()
            emitSm()
            emitNm()
        } else {
            emitSm()
            emitNm()
            emitAm()
        }
        return out
    }

    static func humanCyFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        applyMutFormMoodTense(parts: parts, f: &f, cards: &cards)
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("MASC") { f["gen"] = "m" } else if parts.contains("FEM") { f["gen"] = "f" }
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let tmf = f["tense"] ?? f["mood"] ?? f["form"] ?? ""
        let lbl = [f["mutation"] ?? "", f["gen"] ?? "", perNum, tmf].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyMutFormMoodTense(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("MUT_SM") {
            f["mutation"] = "soft"
            cards.append("cy:mut:soft")
        } else if parts.contains("MUT_NM") {
            f["mutation"] = "nasal"
            cards.append("cy:mut:nasal")
        } else if parts.contains("MUT_AM") {
            f["mutation"] = "aspirate"
            cards.append("cy:mut:aspirate")
        }
        if parts.contains("VN") || parts.contains("NFIN") {
            f["form"] = "vn"
            cards.append("cy:verb:vn")
        }
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("cy:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cards.append("cy:mood:COND")
        }
        if parts.contains("PST") || parts.contains("IPFV") {
            f["tense"] = "past"
            cards.append("cy:tense:PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("cy:tense:FUT")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("cy:asp:yn")
        }
    }

    static func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            let raw = tokens[wi].raw
            let low = raw.replacingOccurrences(of: "’", with: "'").lowercased()
            let p = tokens[wi].primary
            let feats = p?.features ?? [:]
            let lem = p?.lemma ?? ""
            detectMutAndConjPrep(
                tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, lem: lem, feats: feats, out: &out
            )
            if bodForms.contains(low) {
                detectBodAspect(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, raw: raw, out: &out)
            }
        }
        return out
    }

    private static func detectMutAndConjPrep(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, raw: String,
        lem: String, feats: [String: String], out: inout [ClauseBracket]
    ) {
        if let mut = feats["mutation"], mut == "soft" || mut == "nasal" || mut == "aspirate" {
            let mLbl = mut == "soft" ? "Soft Mutation" : (mut == "nasal" ? "Nasal Mutation" : "Aspirate Mutation")
            let stI = k > 0 ? wordIdxs[k - 1] : wi
            let surf = stI != wi ? "\(tokens[stI].raw) \(raw)" : raw
            let rule = feats["mut_rule"] ?? mut
            let expl = "Initial consonant mutation: radical “\(lem)” mutates into “\(raw)” (\(rule))."
            out.append(
                ClauseBracket(
                    type: "\(mut)_mutation_cy", shortLabel: mLbl, label: "Welsh \(mLbl) (\(raw) ← \(lem))",
                    surface: surf, explanation: expl, startIdx: stI, endIdx: wi
                )
            )
        }
        if feats["conj_prep"] == "yes" {
            out.append(
                ClauseBracket(
                    type: "conjugated_prep_cy", shortLabel: "conj. prep",
                    label: "Conjugated preposition (\(raw) ← \(lem))", surface: raw,
                    explanation: "Welsh fuses person endings directly onto preposition “\(lem)” → “\(raw)”.",
                    startIdx: wi, endIdx: wi
                )
            )
        }
    }

    private static func detectBodAspect(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, raw: String, out: inout [ClauseBracket]
    ) {
        let endM = min(wordIdxs.count, k + 5)
        guard k + 1 < endM else { return }
        for m in (k + 1)..<endM {
            let wj = wordIdxs[m]
            let nj = tokens[wj].raw.replacingOccurrences(of: "’", with: "'").lowercased()
            if aspectMarkers.contains(nj) && m + 1 < wordIdxs.count {
                let wk = wordIdxs[m + 1]
                let rj = tokens[wj].raw
                let rk = tokens[wk].raw
                let asp = nj == "wedi" ? "perfect (wedi)" : "ongoing (yn)"
                out.append(
                    ClauseBracket(
                        type: "bod_aspect_vso_cy", shortLabel: "VSO bod+\(nj)",
                        label: "VSO bod + \(asp) (\(raw) … \(rj) \(rk))", surface: "\(raw) … \(rj) \(rk)",
                        explanation: "Welsh VSO periphrastic aspect: conjugated bod + \(nj) + “\(rk)”.",
                        startIdx: wi, endIdx: wk
                    )
                )
                break
            }
        }
    }
}
