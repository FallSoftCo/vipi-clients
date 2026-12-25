import Foundation

/// Static Macedonian (`mk`) 3-way deictic postposed definite articles (`-от/-ов/-он`), clitic
/// doubling, evidential `-л`, `има`-perfect, `да`/`ќе`, romanizer, and UniMorph feature decoders.
enum MkGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct DefSuffixRule: Sendable {
        let suffix: String
        let deixis: String
        let kindLabel: String
        let cardId: String
        let stemAdds: [String]
    }

    struct DeixisMatch: Sendable {
        let deixis: String
        let label: String
        let cardId: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexMk = try! NSRegularExpression(
        pattern:
            #"[А-Яа-яЃѓЅѕЈјЉљЊњЌќЏџЍѝЀѐèÈ\u0301\u0300]++(?:-[А-Яа-яЃѓЅѕЈјЉљЊњЌќЏџЍѝЀѐèÈ\u0301\u0300]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[А-Яа-яЃѓЅѕЈјЉљЊњЌќЏџЍѝЀѐ]"#)

    private static let mkLat: [String: String] = [
        "а": "a", "б": "b", "в": "v", "г": "g", "д": "d", "ѓ": "gj", "е": "e", "ѐ": "e",
        "ж": "zh", "з": "z", "ѕ": "dz", "и": "i", "ѝ": "i", "ј": "j", "к": "k", "л": "l",
        "љ": "lj", "м": "m", "н": "n", "њ": "nj", "о": "o", "п": "p", "р": "r", "с": "s",
        "т": "t", "ќ": "kj", "у": "u", "ф": "f", "х": "h", "ц": "c", "ч": "ch", "џ": "dzh",
        "ш": "sh"
    ]

    static let shortAccCliticsMk: Set<String> = ["ме", "те", "го", "ја", "не", "нè", "ве", "ги"]
    static let shortDatCliticsMk: Set<String> = ["ми", "ти", "му", "ѝ", "ни", "ви", "им"]
    static let allObjCliticsMk: Set<String> = shortAccCliticsMk.union(shortDatCliticsMk)
    static let auxPresent12Mk: Set<String> = ["сум", "си", "сме", "сте"]
    static let imaFormsMk: Set<String> = [
        "имам", "имаш", "има", "имаме", "имате", "имаат", "немам", "немаш", "нема", "имав", "имаше"
    ]
    static let daTriggersMk: Set<String> = [
        "сакам", "сакаш", "сака", "сакаме", "сакате", "сакаат",
        "можам", "можеш", "може", "можеме", "можете", "можат",
        "мора", "треба", "почнувам", "одам", "нема", "ќе", "можеле", "сакал"
    ]

    private static let cliticNormSet: Set<String> = ["го", "ја", "ги", "му", "им", "ми", "ти", "ни", "ви"]
    private static let lPtcpFeats: Set<String> = ["ACT", "AOR", "IPFV", "PST"]
    private static let deixLabels: [String: String] = [
        "neutral": "Neutral article (-от/-та/-то/-те)",
        "proximal": "Proximal article (-ов/-ва/-во/-ве ‘this’!)",
        "distal": "Distal article (-он/-на/-но/-не ‘that’!)"
    ]

    static let defSuffixesMk: [DefSuffixRule] = [
        DefSuffixRule(
            suffix: "иот", deixis: "neutral", kindLabel: "m.sg neutral ‘the’ (adj.)",
            cardId: "mk:def:neutral", stemAdds: ["", "и"]
        ),
        DefSuffixRule(
            suffix: "иов", deixis: "proximal", kindLabel: "m.sg proximal ‘this’ (adj.)",
            cardId: "mk:def:proximal", stemAdds: ["", "и"]
        ),
        DefSuffixRule(
            suffix: "ион", deixis: "distal", kindLabel: "m.sg distal ‘that’ (adj.)",
            cardId: "mk:def:distal", stemAdds: ["", "и"]
        ),
        DefSuffixRule(
            suffix: "ов", deixis: "proximal", kindLabel: "m.sg proximal ‘this’",
            cardId: "mk:def:proximal", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "ва", deixis: "proximal", kindLabel: "f.sg / pl proximal ‘this’",
            cardId: "mk:def:proximal", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "во", deixis: "proximal", kindLabel: "n.sg proximal ‘this’",
            cardId: "mk:def:proximal", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "ве", deixis: "proximal", kindLabel: "pl proximal ‘these’",
            cardId: "mk:def:proximal", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "он", deixis: "distal", kindLabel: "m.sg distal ‘that’",
            cardId: "mk:def:distal", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "на", deixis: "distal", kindLabel: "f.sg / pl distal ‘that’",
            cardId: "mk:def:distal", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "но", deixis: "distal", kindLabel: "n.sg distal ‘that’",
            cardId: "mk:def:distal", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "не", deixis: "distal", kindLabel: "pl distal ‘those’",
            cardId: "mk:def:distal", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "от", deixis: "neutral", kindLabel: "m.sg neutral ‘the’",
            cardId: "mk:def:neutral", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "та", deixis: "neutral", kindLabel: "f.sg / pl neutral ‘the’",
            cardId: "mk:def:neutral", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "то", deixis: "neutral", kindLabel: "n.sg neutral ‘the’",
            cardId: "mk:def:neutral", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "те", deixis: "neutral", kindLabel: "pl neutral ‘the’",
            cardId: "mk:def:neutral", stemAdds: [""]
        )
    ]

    static let closedExactMk: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            сум|aux|сум|am / perf. aux (1sg)|tense=pres,per=1,num=sg|mk:tense:PRS
            си|aux|сум|are (2sg) / refl.dat|tense=pres,per=2,num=sg|mk:tense:PRS,mk:pron:core
            е|aux|сум|is (3sg)|tense=pres,per=3,num=sg|mk:tense:PRS
            сме|aux|сум|are (1pl)|tense=pres,per=1,num=pl|mk:tense:PRS
            сте|aux|сум|are (2pl/Вие)|tense=pres,per=2,num=pl|mk:tense:PRS
            се|aux|сум|are (3pl) / refl. clitic|tense=pres,per=3,num=pl|mk:tense:PRS,mk:pron:core
            бев|aux|сум|was (1sg)|tense=impf,per=1,num=sg|mk:tense:IMPF
            беше|aux|сум|was (2/3sg)|tense=impf,per=3,num=sg|mk:tense:IMPF
            бевме|aux|сум|were (1pl)|tense=impf,per=1,num=pl|mk:tense:IMPF
            беа|aux|сум|were (3pl)|tense=impf,per=3,num=pl|mk:tense:IMPF
            бил|aux|сум|been / evidential (m.)|form=l_ptcp,gen=m,num=sg|mk:mood:evidential
            била|aux|сум|been / evidential (f.)|form=l_ptcp,gen=f,num=sg|mk:mood:evidential
            било|aux|сум|been / evidential (n.)|form=l_ptcp,gen=n,num=sg|mk:mood:evidential
            биле|aux|сум|been / evidential (pl.)|form=l_ptcp,num=pl|mk:mood:evidential
            биде|aux|биде|be (3sg da/ќе)|tense=pres,per=3,num=sg|mk:syntax:da
            ќе|aux|ќе|will (invariant future!)|tense=fut|mk:tense:FUT
            би|aux|би|would (invariant cond.!)|mood=cond|mk:mood:COND
            да|aux|да|to (subjunctive) / yes|mood=subj|mk:syntax:da
            дали|part|дали|question particle (Q)|mood=int|mk:part:q
            ли|part|ли|question enclitic|mood=int|mk:part:q
            не|part|не|not / no|polarity=neg|mk:neg:core
            нема|verb|нема|there isn’t / won’t|tense=pres,per=3,num=sg,polarity=neg|mk:neg:core,mk:tense:FUT
            немам|verb|нема|I don’t have|tense=pres,per=1,num=sg,polarity=neg|mk:neg:core
            има|verb|има|has / there is|tense=pres,per=3,num=sg|mk:tense:PRS,mk:tense:IMA_PERF
            имам|verb|има|I have (also има-perf.)|tense=pres,per=1,num=sg|mk:tense:IMA_PERF,mk:tense:PRS
            имаш|verb|има|you have|tense=pres,per=2,num=sg|mk:tense:PRS
            имале|verb|има|had (l-ptcp pl.)|form=l_ptcp,num=pl|mk:mood:evidential
            мора|verb|мора|must / have to|tense=pres,per=3,num=sg|mk:syntax:da
            треба|verb|треба|need to / should|tense=pres,per=3,num=sg|mk:syntax:da
            јас|pron|јас|I|case=nom,per=1,num=sg|mk:pron:core
            ти|pron|ти|you (sg.) / to you|per=2,num=sg|mk:pron:core
            тој|pron|тој|he|case=nom,per=3,num=sg,gen=m|mk:pron:core
            таа|pron|таа|she / that (f.)|case=nom,per=3,num=sg,gen=f|mk:pron:core
            тоа|pron|тоа|it / that (n.)|case=nom,per=3,num=sg,gen=n|mk:pron:core
            ние|pron|ние|we|case=nom,per=1,num=pl|mk:pron:core
            вие|pron|вие|you (pl./polite Вие)|case=nom,per=2,num=pl|mk:pron:core
            тие|pron|тие|they|case=nom,per=3,num=pl|mk:pron:core
            мене|pron|јас|me (full obj.)|case=acc,per=1,num=sg|mk:pron:core,mk:clitic:doubling
            ме|pron|јас|me (acc. clitic)|case=acc,per=1,num=sg|mk:clitic:doubling,mk:pron:core
            ми|pron|јас|to me (dat. clitic)|case=dat,per=1,num=sg|mk:clitic:doubling,mk:pron:core
            тебе|pron|ти|you (full obj.)|case=acc,per=2,num=sg|mk:pron:core,mk:clitic:doubling
            те|pron|ти|you (acc. clitic)|case=acc,per=2,num=sg|mk:clitic:doubling,mk:pron:core
            него|pron|тој|him (full obj.)|case=acc,per=3,num=sg,gen=m|mk:pron:core,mk:clitic:doubling
            го|pron|тој|him / it (acc. clitic!)|case=acc,per=3,num=sg|mk:clitic:doubling,mk:pron:core
            му|pron|тој|to him (dat. clitic!)|case=dat,per=3,num=sg|mk:clitic:doubling,mk:pron:core
            неа|pron|таа|her (full obj.)|case=acc,per=3,num=sg,gen=f|mk:pron:core,mk:clitic:doubling
            ја|pron|таа|her / it (f. acc. clitic!)|case=acc,per=3,num=sg,gen=f|mk:clitic:doubling,mk:pron:core
            ѝ|pron|таа|to her (dat. clitic!)|case=dat,per=3,num=sg,gen=f|mk:clitic:doubling,mk:pron:core
            нас|pron|ние|us (full obj.)|case=acc,per=1,num=pl|mk:pron:core
            нѐ|pron|ние|us (acc. clitic!)|case=acc,per=1,num=pl|mk:clitic:doubling,mk:pron:core
            ни|pron|ние|to us (dat. clitic)|case=dat,per=1,num=pl|mk:clitic:doubling,mk:pron:core
            вас|pron|вие|you pl. (full obj.)|case=acc,per=2,num=pl|mk:pron:core
            ве|pron|вие|you pl./pol. (acc. clitic)|case=acc,per=2,num=pl|mk:clitic:doubling,mk:pron:core
            ви|pron|вие|to you pl./pol. (dat. clitic)|case=dat,per=2,num=pl|mk:clitic:doubling,mk:pron:core
            нив|pron|тие|them (full obj.)|case=acc,per=3,num=pl|mk:pron:core,mk:clitic:doubling
            ги|pron|тие|them (acc. clitic!)|case=acc,per=3,num=pl|mk:clitic:doubling,mk:pron:core
            им|pron|тие|to them (dat. clitic!)|case=dat,per=3,num=pl|mk:clitic:doubling,mk:pron:core
            сѐ|pron|сѐ|everything / all||mk:pron:core
            што|pron|што|what / that / which||mk:pron:core
            кој|pron|кој|who / which||mk:pron:core
            која|pron|кој|which / who (f.)|gen=f|mk:pron:core
            кое|pron|кој|which (n.)|gen=n|mk:pron:core
            кои|pron|кој|which / who (pl.)|num=pl|mk:pron:core
            никој|pron|никој|nobody|polarity=neg|mk:neg:core
            никого|pron|никој|nobody (acc.)|case=acc,polarity=neg|mk:neg:core
            ништо|pron|ништо|nothing|polarity=neg|mk:neg:core
            никакво|det|никаков|no / none at all (n.)|gen=n,polarity=neg|mk:neg:core
            едно|num|еден|one / a (n.)|gen=n|mk:pos:noun
            два|num|два|two (m.)|gen=m|mk:pos:noun
            две|num|два|two (f./n.)||mk:pos:noun
            на|prep|на|of / to / on / at|role=poss/dat/loc|mk:prep:na
            во|prep|во|in / into (Macedonian!)||mk:prep:core
            со|prep|со|with (Macedonian!)||mk:prep:core
            од|prep|од|from / of / than||mk:prep:core
            до|prep|до|to / until / next to||mk:prep:core
            за|prep|за|for / about||mk:prep:core
            без|prep|без|without||mk:prep:core
            кај|prep|кај|at (someone’s) / near||mk:prep:core
            по|prep|по|along / by / after||mk:prep:core
            под|prep|под|under||mk:prep:core
            над|prep|над|above||mk:prep:core
            пред|prep|пред|before / in front of||mk:prep:core
            зад|prep|зад|behind||mk:prep:core
            меѓу|prep|меѓу|between / among||mk:prep:core
            низ|prep|низ|through||mk:prep:core
            кон|prep|кон|toward||mk:prep:core
            околу|prep|околу|around / about||mk:prep:core
            и|conj|и|and||mk:conj:core
            но|conj|но|but||mk:conj:core
            а|conj|а|and / whereas||mk:conj:core
            ама|conj|ама|but (colloq.)||mk:conj:core
            или|conj|или|or||mk:conj:core
            дека|conj_sub|дека|that (factual, MK!)||mk:conj:core
            затоа|adv|затоа|therefore (затоа што)||mk:conj:core
            кога|conj_sub|кога|when||mk:conj:core
            ако|conj_sub|ако|if||mk:conj:core
            додека|conj_sub|додека|while / until||mk:conj:core
            како|adv|како|how / as||mk:pos:adv
            каде|adv|каде|where||mk:pos:adv
            зошто|adv|зошто|why||mk:pos:adv
            тука|adv|тука|here||mk:pos:adv
            таму|adv|таму|there||mk:pos:adv
            дома|adv|дома|at home||mk:pos:adv
            сега|adv|сега|now||mk:pos:adv
            денес|adv|денес|today||mk:pos:adv
            утре|adv|утре|tomorrow||mk:pos:adv
            вчера|adv|вчера|yesterday||mk:pos:adv
            веќе|adv|веќе|already||mk:pos:adv
            уште|adv|уште|still / more||mk:pos:adv
            само|adv|само|only / just||mk:pos:adv
            многу|adv|многу|very / much / many||mk:pos:adv
            малку|adv|малку|a little||mk:pos:adv
            добро|adv|добро|well / okay / good||mk:pos:adv
            брзо|adv|брзо|quickly||mk:pos:adv
            навреме|adv|навреме|on time||mk:pos:adv
            надвор|adv|надвор|outside||mk:pos:adv
            здраво|intj|здраво|hi / hello!||mk:pos:adv
            фала|intj|фала|thanks! (colloq.)||mk:pos:adv
            супер|adv|супер|super / awesome!||mk:pos:adv
            ајде|intj|ајде|come on! / let’s go!||mk:pos:adv
            чао|intj|чао|bye!||mk:pos:adv
            баш|adv|баш|really / totally!||mk:pos:adv
            важи|intj|важи|deal! / okay!||mk:pos:adv
            молам|verb|моли|please / I ask (1sg)|tense=pres,per=1,num=sg|mk:tense:PRS
            благодарам|verb|благодари|thank you (1sg)|tense=pres,per=1,num=sg|mk:tense:PRS
            задоцнам|verb|задоцни|be late (1sg pfv.)|tense=pres,per=1,num=sg,asp=pfv|mk:asp:PFV,mk:tense:PRS
            """
        ).map { p in
            let cids = p[5].isEmpty ? [] : p[5].split(separator: ",").map(String.init)
            return (
                p[0],
                ClosedSpec(
                    pos: p[1], lemma: p[2], gloss: p[3],
                    features: V2GrammarPackHelper.parseFeatMap(p[4]), cardIds: cids
                )
            )
        }
    )

    static func foldMk(_ s: String) -> String {
        var scalars = String.UnicodeScalarView()
        for sc in s.unicodeScalars {
            if sc.value == 0x0301 || sc.value == 0x0300 { continue }
            switch sc.value {
            case 0x040D, 0x045D:
                scalars.append(Unicode.Scalar(0x0438)!)
            case 0x0400, 0x0450, 0x00C8, 0x00E8:
                scalars.append(Unicode.Scalar(0x0435)!)
            default:
                scalars.append(sc)
            }
        }
        return String(scalars).lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func romanizeMk(_ s: String) -> String {
        var out = ""
        out.reserveCapacity(s.count + 4)
        for sc in s.unicodeScalars {
            if sc.value == 0x0301 || sc.value == 0x0300 { continue }
            let mappedSc: Unicode.Scalar
            if sc.value == 0x00E8 {
                mappedSc = Unicode.Scalar(0x0450)!
            } else if sc.value == 0x00C8 {
                mappedSc = Unicode.Scalar(0x0400)!
            } else {
                mappedSc = sc
            }
            let ch = String(mappedSc)
            out.append(mkLat[ch.lowercased()] ?? ch)
        }
        return out
    }

    static func detectMkDeixisSuffix(_ norm: String) -> DeixisMatch? {
        for rule in defSuffixesMk {
            if norm.hasSuffix(rule.suffix) && norm.count > rule.suffix.count + 1 {
                return DeixisMatch(deixis: rule.deixis, label: rule.kindLabel, cardId: rule.cardId)
            }
        }
        return nil
    }

    static func humanMkFeats(_ feats: String, aspect: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        applyDefAndCaseFeats(parts: parts, f: &f, cards: &cards)
        applyVerbFeats(parts: parts, aspect: aspect, f: &f, cards: &cards)
        applyAgrFeats(parts: parts, f: &f)
        let lbl = formatFeatLabel(f)
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyDefAndCaseFeats(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("PROX") {
            f["def"] = "def_proximal"
            cards.append("mk:def:proximal")
        } else if parts.contains("DIST") || parts.contains("REMT") {
            f["def"] = "def_distal"
            cards.append("mk:def:distal")
        } else if parts.contains("DEF") {
            f["def"] = "def_neutral"
            cards.append("mk:def:neutral")
        } else if parts.contains("INDF") {
            f["def"] = "indef"
        }
        if parts.contains("VOC") {
            f["case"] = "voc"
            cards.append("mk:case:VOC")
        }
    }

    private static func formatFeatLabel(_ f: [String: String]) -> String {
        let defShort = (f["def"] ?? "").replacingOccurrences(of: "def_", with: "")
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let verbTag = [f["tense"], f["mood"], f["form"]].compactMap { $0 }.first { !$0.isEmpty } ?? ""
        return [defShort, f["case"] ?? "", f["gen"] ?? "", perNum, verbTag, f["asp"] ?? ""]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
    }

    private static func applyVerbFeats(
        parts: Set<String>, aspect: String, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("mk:mood:IMP")
        }
        applyTenseOrParticiple(parts: parts, f: &f, cards: &cards)
        if aspect == "pfv" {
            f["asp"] = "pfv"
            cards.append("mk:asp:PFV")
        } else if aspect == "impf" {
            f["asp"] = "impf"
            cards.append("mk:asp:IPFV")
        }
    }

    private static func applyTenseOrParticiple(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        let isPtcp = parts.contains("V.PTCP")
        if isPtcp && (parts.contains("PASS") || parts.contains("NEUT"))
            && !parts.contains("ACT") && !parts.contains("L_PTCP")
        {
            f["form"] = "n_ptcp"
            cards.append("mk:tense:IMA_PERF")
        } else if parts.contains("L_PTCP") || (isPtcp && !parts.isDisjoint(with: lPtcpFeats)) {
            f["form"] = "l_ptcp"
            cards.append("mk:mood:evidential")
        } else if parts.contains("AOR") || (parts.contains("PFV") && parts.contains("PST")) {
            f["tense"] = "aor"
            cards.append("mk:tense:AOR")
        } else if parts.contains("IPFV") && parts.contains("PST") {
            f["tense"] = "impf"
            cards.append("mk:tense:IMPF")
        } else if parts.contains("PST") {
            f["tense"] = "aor"
            cards.append("mk:tense:AOR")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("mk:tense:PRS")
        }
    }

    private static func applyAgrFeats(parts: Set<String>, f: inout [String: String]) {
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("MASC") {
            f["gen"] = "m"
        } else if parts.contains("FEM") {
            f["gen"] = "f"
        } else if parts.contains("NEUT") {
            f["gen"] = "n"
        }
    }

    static func detectConstructions(
        tokens: inout [UniversalToken], wordIdxs: [Int], evidentialCard: UniversalCard?
    ) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (k, wi) in wordIdxs.enumerated() {
            detectArticleAndClitic(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
            detectEvidentialAndIma(
                tokens: &tokens, wordIdxs: wordIdxs, k: k, wi: wi, evidentialCard: evidentialCard, out: &out
            )
            detectFutureAndDa(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
        }
        return out
    }

    private static func detectArticleAndClitic(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, out: inout [ClauseBracket]
    ) {
        let tok = tokens[wi]
        let low = tok.raw.lowercased()
        let norm = foldMk(tok.raw)
        guard let p = tok.primary else { return }
        let dk = p.features["def"] ?? ""
        if dk == "def_neutral" || dk == "def_proximal" || dk == "def_distal" {
            let deix = dk.replacingOccurrences(of: "def_", with: "")
            out.append(
                ClauseBracket(
                    type: "postposed_article_\(deix)_mk", shortLabel: "\(deix) def.",
                    label: "\(deixLabels[deix] ?? ""): \(tok.raw)", surface: tok.raw,
                    explanation:
                        "Macedonian 3-way deictic postposed definite article (\(deix)) attached onto “\(p.lemma)”!",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if (allObjCliticsMk.contains(low) || cliticNormSet.contains(norm)) && p.pos == "pron" {
            detectCliticDoubling(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, low: low, out: &out)
        }
    }

    private static func detectCliticDoubling(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, low: String, out: inout [ClauseBracket]
    ) {
        guard k + 1 < wordIdxs.count else { return }
        let tok = tokens[wi]
        let wj = wordIdxs[k + 1]
        let lj = tokens[wj].raw.lowercased()
        if shortDatCliticsMk.contains(low) && shortAccCliticsMk.contains(lj) {
            let endI = k + 2 < wordIdxs.count ? wordIdxs[k + 2] : wj
            let surf = "\(tok.raw) \(tokens[wj].raw) \(tokens[endI].raw)"
            out.append(
                ClauseBracket(
                    type: "clitic_doubling_mk", shortLabel: "clitic doubling",
                    label: "Macedonian clitic doubling (\(surf))", surface: surf,
                    explanation:
                        "Standard Macedonian obligatorily doubles definite direct & indirect objects with "
                        + "pre-verbal dat + acc clitics!",
                    startIdx: wi, endIdx: endI
                )
            )
        } else if tokens[wj].primary?.pos == "verb" {
            let hi = min(wordIdxs.count, k + 6)
            if k + 2 < hi {
                for m in (k + 2)..<hi {
                    let wm = wordIdxs[m]
                    let isDefObj = (tokens[wm].primary?.features["def"] ?? "").hasPrefix("def_")
                    if isDefObj || foldMk(tokens[wm].raw) == "на" {
                        let surf = "\(tok.raw) \(tokens[wj].raw) … \(tokens[wm].raw)"
                        out.append(
                            ClauseBracket(
                                type: "clitic_doubling_mk", shortLabel: "clitic doubling",
                                label: "Macedonian clitic doubling (\(surf))", surface: surf,
                                explanation:
                                    "Short clitic “\(tok.raw)” obligatorily doubles the definite/indirect object "
                                    + "in Macedonian!",
                                startIdx: wi, endIdx: wm
                            )
                        )
                        break
                    }
                }
            }
        }
    }

    private static func detectEvidentialAndIma(
        tokens: inout [UniversalToken], wordIdxs: [Int], k: Int, wi: Int,
        evidentialCard: UniversalCard?, out: inout [ClauseBracket]
    ) {
        let tok = tokens[wi]
        let norm = foldMk(tok.raw)
        if let p = tok.primary, p.features["form"] == "l_ptcp" {
            var winNorms = Set<String>()
            let lo = max(0, k - 3)
            let hi = min(wordIdxs.count, k + 3)
            for m in lo..<hi where m != k {
                winNorms.insert(foldMk(tokens[wordIdxs[m]].raw))
            }
            if !winNorms.contains("би") && winNorms.isDisjoint(with: auxPresent12Mk) {
                var newCards = p.cards
                if let evCard = evidentialCard, !newCards.contains(where: { $0.cardId == "mk:mood:evidential" }) {
                    newCards.insert(evCard, at: 0)
                }
                var newFeats = p.features
                newFeats["mood"] = "evidential"
                tokens[wi] = tok.replacing(primary: p.replacing(features: newFeats, cards: newCards))
                out.append(
                    ClauseBracket(
                        type: "renarrated_evidential_mk", shortLabel: "evidential",
                        label: "Renarrated / evidential mood (\(tok.raw))", surface: tok.raw,
                        explanation:
                            "Active -л participle “\(tok.raw)” drops 3rd-person е/се to mark unwitnessed / "
                            + "renarrated past (“apparently / they say…”)!",
                        startIdx: wi, endIdx: wi
                    )
                )
            }
        }
        if imaFormsMk.contains(norm) && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let nxtNorm = foldMk(tokens[wj].raw)
            if tokens[wj].primary?.features["form"] == "n_ptcp"
                || nxtNorm.hasSuffix("но") || nxtNorm.hasSuffix("то")
            {
                let pair = "\(tok.raw) \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "ima_perfect_mk", shortLabel: "има-perfect",
                        label: "Macedonian има-perfect (\(pair))", surface: pair,
                        explanation:
                            "Macedonian experiential perfect: има + invariant neuter -но/-то participle!",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
        }
    }

    private static func detectFutureAndDa(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, out: inout [ClauseBracket]
    ) {
        let tok = tokens[wi]
        let norm = foldMk(tok.raw)
        if norm == "нема" && k + 1 < wordIdxs.count && foldMk(tokens[wordIdxs[k + 1]].raw) == "да" {
            let endI = k + 2 < wordIdxs.count ? wordIdxs[k + 2] : wordIdxs[k + 1]
            let endRaw = tokens[endI].raw
            out.append(
                ClauseBracket(
                    type: "neg_future_nema_da_mk", shortLabel: "нема да",
                    label: "Negated future (нема да \(endRaw))", surface: "\(tok.raw) да \(endRaw)",
                    explanation: "Macedonian negates future ќе with invariant нема да + present verb.",
                    startIdx: wi, endIdx: endI
                )
            )
        } else if norm == "ќе" && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let pair = "\(tok.raw) \(tokens[wj].raw)"
            out.append(
                ClauseBracket(
                    type: "future_ke_mk", shortLabel: "ќе future",
                    label: "Macedonian future (ќе \(tokens[wj].raw))", surface: pair,
                    explanation: "Invariant future particle ќе + present verb.",
                    startIdx: wi, endIdx: wj
                )
            )
        } else if daTriggersMk.contains(norm) && norm != "нема" && norm != "ќе"
            && k + 2 < wordIdxs.count && foldMk(tokens[wordIdxs[k + 1]].raw) == "да"
        {
            let wk = wordIdxs[k + 2]
            let span = "\(tok.raw) да \(tokens[wk].raw)"
            out.append(
                ClauseBracket(
                    type: "da_subjunctive_mk", shortLabel: "да-clause",
                    label: "Macedonian да-subjunctive (\(span))", surface: span,
                    explanation:
                        "Macedonian replaces the lost Slavic infinitive with да + conjugated finite verb.",
                    startIdx: wi, endIdx: wk
                )
            )
        }
    }
}
