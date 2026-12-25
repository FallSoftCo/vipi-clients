import Foundation

/// Static Bulgarian (`bg`) postposed definite article rules, romanizer, evidential/renarrated mood,
/// `да`-clauses, clitic doubling, construction detectors, and UniMorph feature decoders.
enum BgGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
        let cardIds: [String]
    }

    struct DefSuffixRule: Sendable {
        let suffix: String
        let kindLabel: String
        let cardId: String
        let stemAdds: [String]
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let tokenRegexBg = try! NSRegularExpression(
        pattern:
            #"[А-Яа-яЍѝ\u0301\u0300]++(?:-[А-Яа-яЍѝ\u0301\u0300]++)*+"#
            + #"|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”„«»—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„«»—–\-…]++$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9]++(?:[.,][0-9]++)*+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[А-Яа-яЍѝ]"#)

    private static let bgLat: [String: String] = [
        "а": "a", "б": "b", "в": "v", "г": "g", "д": "d", "е": "e", "ж": "zh", "з": "z",
        "и": "i", "ѝ": "i", "й": "y", "к": "k", "л": "l", "м": "m", "н": "n", "о": "o",
        "п": "p", "р": "r", "с": "s", "т": "t", "у": "u", "ф": "f", "х": "h", "ц": "ts",
        "ч": "ch", "ш": "sh", "щ": "sht", "ъ": "a", "ь": "y", "ю": "yu", "я": "ya"
    ]

    static let fullObjPronsBg: Set<String> = [
        "мене", "мен", "тебе", "теб", "него", "нея", "нас", "вас", "тях"
    ]
    static let shortAccCliticsBg: Set<String> = ["ме", "те", "го", "я", "ни", "ви", "ги"]
    static let shortDatCliticsBg: Set<String> = ["ми", "ти", "му", "ѝ", "и", "ни", "ви", "им"]
    static let allObjCliticsBg: Set<String> = shortAccCliticsBg.union(shortDatCliticsBg)
    static let auxPresentAllBg: Set<String> = ["съм", "си", "е", "сме", "сте", "са"]
    static let dubitativeBilBg: Set<String> = ["бил", "била", "било", "били"]
    static let condAuxBg: Set<String> = ["бих", "би", "бихме", "бихте", "биха"]
    static let daTriggersBg: Set<String> = [
        "искам", "искаш", "иска", "искаме", "искате", "искат",
        "мога", "можеш", "може", "можем", "можете", "могат",
        "трябва", "обичам", "обичаш", "обича", "желая", "започвам", "отивам",
        "няма", "исках", "можех", "трябваше", "ще"
    ]

    private static let fullDefEndings = ["ът", "ят", "ият"]
    private static let naObjPos: Set<String> = ["noun", "pron", "propn", "adj"]

    static let defSuffixesBg: [DefSuffixRule] = [
        DefSuffixRule(
            suffix: "ият", kindLabel: "m.sg def. full (subj.)",
            cardId: "bg:def:full_vs_short", stemAdds: ["", "и", "ий"]
        ),
        DefSuffixRule(
            suffix: "ия", kindLabel: "m.sg def. short (obj.)",
            cardId: "bg:def:full_vs_short", stemAdds: ["", "и", "ий"]
        ),
        DefSuffixRule(
            suffix: "ът", kindLabel: "m.sg def. full (subj.)",
            cardId: "bg:def:full_vs_short", stemAdds: [""]
        ),
        DefSuffixRule(
            suffix: "ят", kindLabel: "m.sg def. full (subj.)",
            cardId: "bg:def:full_vs_short", stemAdds: ["", "й", "тел"]
        ),
        DefSuffixRule(suffix: "та", kindLabel: "f.sg / pl def.", cardId: "bg:def:article", stemAdds: [""]),
        DefSuffixRule(suffix: "то", kindLabel: "n.sg def.", cardId: "bg:def:article", stemAdds: [""]),
        DefSuffixRule(suffix: "те", kindLabel: "pl def.", cardId: "bg:def:article", stemAdds: [""]),
        DefSuffixRule(suffix: "а", kindLabel: "m.sg def. short (obj.)", cardId: "bg:def:full_vs_short", stemAdds: [""]),
        DefSuffixRule(
            suffix: "я", kindLabel: "m.sg def. short (obj.)",
            cardId: "bg:def:full_vs_short", stemAdds: ["", "й"]
        )
    ]

    static let closedExactBg: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            съм|aux|съм|am / perf. aux|tense=pres,per=1,num=sg|bg:tense:PRS,bg:tense:PERF
            си|aux|съм|are / refl.dat|tense=pres,per=2,num=sg|bg:tense:PRS,bg:pron:core
            е|aux|съм|is / aux 3sg|tense=pres,per=3,num=sg|bg:tense:PRS
            сме|aux|съм|are (1pl)|tense=pres,per=1,num=pl|bg:tense:PRS
            сте|aux|съм|are (2pl/Вие)|tense=pres,per=2,num=pl|bg:tense:PRS
            са|aux|съм|are (3pl)|tense=pres,per=3,num=pl|bg:tense:PRS
            бях|aux|съм|was (1sg)|tense=past,per=1,num=sg|bg:tense:AOR
            беше|aux|съм|was (2/3sg)|tense=past,per=3,num=sg|bg:tense:IMPF
            бяхме|aux|съм|were (1pl)|tense=past,per=1,num=pl|bg:tense:AOR
            бяхте|aux|съм|were (2pl)|tense=past,per=2,num=pl|bg:tense:AOR
            бяха|aux|съм|were (3pl)|tense=past,per=3,num=pl|bg:tense:AOR
            бил|aux|съм|been / evidential (m.)|form=l_ptcp,gen=m,num=sg|bg:mood:evidential,bg:tense:PERF
            била|aux|съм|been / evidential (f.)|form=l_ptcp,gen=f,num=sg|bg:mood:evidential,bg:tense:PERF
            било|aux|съм|been / evidential (n.)|form=l_ptcp,gen=n,num=sg|bg:mood:evidential,bg:tense:PERF
            били|aux|съм|been / evidential (pl.)|form=l_ptcp,num=pl|bg:mood:evidential,bg:tense:PERF
            бъда|aux|съм|be (da-clause 1sg)|tense=pres,per=1,num=sg|bg:syntax:da
            бъде|aux|съм|be (3sg fut/da)|tense=pres,per=3,num=sg|bg:syntax:da
            бъдат|aux|съм|be (3pl fut/da)|tense=pres,per=3,num=pl|bg:syntax:da
            бих|aux|бих|would (1sg)|mood=cond,per=1,num=sg|bg:mood:COND
            би|aux|бих|would (2/3sg)|mood=cond|bg:mood:COND
            бихме|aux|бих|would (1pl)|mood=cond,per=1,num=pl|bg:mood:COND
            бихте|aux|бих|would (2pl/Вие)|mood=cond,per=2,num=pl|bg:mood:COND
            биха|aux|бих|would (3pl)|mood=cond,per=3,num=pl|bg:mood:COND
            ще|aux|ще|will (future)|tense=fut|bg:tense:FUT
            да|aux|да|to (subjunctive) / yes|mood=subj|bg:syntax:da
            ли|part|ли|question particle|mood=int|bg:part:li
            не|part|не|not / no|polarity=neg|bg:neg:core
            няма|verb|нямам|there isn’t / won’t|tense=pres,per=3,num=sg,polarity=neg|bg:neg:core,bg:tense:FUT
            нямам|verb|нямам|I don’t have|tense=pres,per=1,num=sg,polarity=neg|bg:neg:core
            има|verb|имам|has / there is|tense=pres,per=3,num=sg|bg:tense:PRS
            имам|verb|имам|I have|tense=pres,per=1,num=sg|bg:tense:PRS
            трябва|verb|трябва|must / need to|tense=pres,per=3,num=sg|bg:syntax:da
            се|pron|се|self / each other|case=acc,refl=yes|bg:pron:core
            аз|pron|аз|I|case=nom,per=1,num=sg|bg:pron:core
            ти|pron|ти|you (sg.) / to you|per=2,num=sg|bg:pron:core
            той|pron|той|he|case=nom,per=3,num=sg,gen=m|bg:pron:core
            тя|pron|тя|she|case=nom,per=3,num=sg,gen=f|bg:pron:core
            то|pron|то|it|case=nom,per=3,num=sg,gen=n|bg:pron:core
            ние|pron|ние|we|case=nom,per=1,num=pl|bg:pron:core
            вие|pron|вие|you (pl./polite Вие)|case=nom,per=2,num=pl|bg:pron:core
            те|pron|те|they / you (acc.)|per=3,num=pl|bg:pron:core
            мене|pron|аз|me (full obj.)|case=acc,per=1,num=sg|bg:pron:core,bg:clitic:doubling
            мен|pron|аз|me (full obj.)|case=acc,per=1,num=sg|bg:pron:core,bg:clitic:doubling
            ме|pron|аз|me (acc. clitic)|case=acc,per=1,num=sg|bg:clitic:doubling,bg:pron:core
            ми|pron|аз|to me / my (dat. clitic)|case=dat,per=1,num=sg|bg:clitic:doubling,bg:pron:core
            тебе|pron|ти|you (full obj.)|case=acc,per=2,num=sg|bg:pron:core,bg:clitic:doubling
            теб|pron|ти|you (full obj.)|case=acc,per=2,num=sg|bg:pron:core,bg:clitic:doubling
            него|pron|той|him (full obj.)|case=acc,per=3,num=sg,gen=m|bg:pron:core,bg:clitic:doubling
            го|pron|той|him / it (acc. clitic)|case=acc,per=3,num=sg|bg:clitic:doubling,bg:pron:core
            му|pron|той|to him / his (dat. clitic)|case=dat,per=3,num=sg|bg:clitic:doubling,bg:pron:core
            нея|pron|тя|her (full obj.)|case=acc,per=3,num=sg,gen=f|bg:pron:core,bg:clitic:doubling
            я|pron|тя|her (acc. clitic)|case=acc,per=3,num=sg,gen=f|bg:clitic:doubling,bg:pron:core
            ѝ|pron|тя|to her / her (dat. clitic)|case=dat,per=3,num=sg,gen=f|bg:clitic:doubling,bg:pron:core
            нас|pron|ние|us (full obj.)|case=acc,per=1,num=pl|bg:pron:core
            ни|pron|ние|us / to us / our (clitic)|per=1,num=pl|bg:clitic:doubling,bg:pron:core
            вас|pron|вие|you (pl. full obj.)|case=acc,per=2,num=pl|bg:pron:core
            ви|pron|вие|you / your (pl. clitic)|per=2,num=pl|bg:clitic:doubling,bg:pron:core
            тях|pron|те|them (full obj.)|case=acc,per=3,num=pl|bg:pron:core,bg:clitic:doubling
            ги|pron|те|them (acc. clitic)|case=acc,per=3,num=pl|bg:clitic:doubling,bg:pron:core
            им|pron|те|to them / their (dat. clitic)|case=dat,per=3,num=pl|bg:clitic:doubling,bg:pron:core
            това|pron|този|this / that (n.)|gen=n,num=sg|bg:pron:core
            този|det|този|this (m.)|gen=m,num=sg|bg:pron:core
            тази|det|този|this (f.)|gen=f,num=sg|bg:pron:core
            тези|det|този|these (pl.)|num=pl|bg:pron:core
            какво|pron|какво|what||bg:pron:core
            кой|pron|кой|who / which||bg:pron:core
            който|pron|който|who / which (rel.)||bg:pron:core
            която|pron|който|which / who (f.)|gen=f|bg:pron:core
            което|pron|който|which (n.)|gen=n|bg:pron:core
            които|pron|който|which / who (pl.)|num=pl|bg:pron:core
            всичко|pron|всичко|everything||bg:pron:core
            всички|det|всички|everyone / all|num=pl|bg:pron:core
            никой|pron|никой|nobody|polarity=neg|bg:neg:core
            никого|pron|никой|nobody (acc.)|case=acc,polarity=neg|bg:neg:core
            нищо|pron|нищо|nothing|polarity=neg|bg:neg:core
            на|prep|на|of / to / on / at|role=poss/dat/loc|bg:prep:na
            в|prep|в|in / into||bg:prep:core
            във|prep|в|in / into||bg:prep:core
            с|prep|с|with||bg:prep:core
            със|prep|с|with||bg:prep:core
            от|prep|от|from / than||bg:prep:core
            до|prep|до|to / until / next to||bg:prep:core
            за|prep|за|for / about||bg:prep:core
            без|prep|без|without||bg:prep:core
            при|prep|при|at / near / with||bg:prep:core
            по|prep|по|along / by / on||bg:prep:core
            под|prep|под|under||bg:prep:core
            над|prep|над|above||bg:prep:core
            пред|prep|пред|in front of / before||bg:prep:core
            зад|prep|зад|behind||bg:prep:core
            между|prep|между|between||bg:prep:core
            след|prep|след|after||bg:prep:core
            преди|prep|преди|before / ago||bg:prep:core
            през|prep|през|through / during||bg:prep:core
            към|prep|към|toward||bg:prep:core
            около|prep|около|around / about||bg:prep:core
            о|prep|о|against / upon||bg:prep:core
            и|conj|и|and||bg:conj:core
            но|conj|но|but||bg:conj:core
            а|conj|а|and / whereas||bg:conj:core
            ама|conj|ама|but (colloq.)||bg:conj:core
            или|conj|или|or||bg:conj:core
            че|conj_sub|че|that (factual)||bg:conj:core
            защото|conj_sub|защото|because||bg:conj:core
            когато|conj_sub|когато|when||bg:conj:core
            ако|conj_sub|ако|if||bg:conj:core
            докато|conj_sub|докато|while / until||bg:conj:core
            макар|conj_sub|макар|although||bg:conj:core
            как|adv|как|how||bg:pos:adv
            къде|adv|къде|where||bg:pos:adv
            кога|adv|кога|when?||bg:pos:adv
            защо|adv|защо|why||bg:pos:adv
            тук|adv|тук|here||bg:pos:adv
            там|adv|там|there||bg:pos:adv
            сега|adv|сега|now||bg:pos:adv
            днес|adv|днес|today||bg:pos:adv
            утре|adv|утре|tomorrow||bg:pos:adv
            вчера|adv|вчера|yesterday||bg:pos:adv
            вече|adv|вече|already||bg:pos:adv
            още|adv|още|still / more||bg:pos:adv
            само|adv|само|only / just||bg:pos:adv
            много|adv|много|very / much||bg:pos:adv
            добре|adv|добре|well / okay||bg:pos:adv
            бързо|adv|бързо|quickly||bg:pos:adv
            наред|adv|наред|in order / fine||bg:pos:adv
            навреме|adv|навреме|on time||bg:pos:adv
            никакъв|det|никакъв|no / none at all (m.)|polarity=neg|bg:neg:core
            никаква|det|никакъв|no / none at all (f.)|gen=f,polarity=neg|bg:neg:core
            никакво|det|никакъв|no / none at all (n.)|gen=n,polarity=neg|bg:neg:core
            никакви|det|никакъв|no / none at all (pl.)|num=pl,polarity=neg|bg:neg:core
            моля|verb|моля|please / you’re welcome|tense=pres,per=1,num=sg|bg:tense:PRS
            благодаря|verb|благодаря|thank you|tense=pres,per=1,num=sg|bg:tense:PRS
            закъснея|verb|закъснея|be late (pfv. 1sg)|tense=pres,per=1,num=sg,asp=pfv|bg:asp:PFV,bg:tense:PRS
            закъснееш|verb|закъснея|be late (pfv. 2sg)|tense=pres,per=2,num=sg,asp=pfv|bg:asp:PFV,bg:tense:PRS
            закъснее|verb|закъснея|be late (pfv. 3sg)|tense=pres,per=3,num=sg,asp=pfv|bg:asp:PFV,bg:tense:PRS
            закъснявам|verb|закъснявам|be late (impf. 1sg)|tense=pres,per=1,num=sg,asp=impf|bg:asp:IPFV,bg:tense:PRS
            здрасти|intj|здрасти|hi / hey!||bg:pos:adv
            мерси|intj|мерси|thanks!||bg:pos:adv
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

    static func foldBg(_ s: String) -> String {
        var scalars = String.UnicodeScalarView()
        for sc in s.unicodeScalars {
            if sc.value == 0x0301 || sc.value == 0x0300 { continue }
            if sc.value == 0x040D || sc.value == 0x045D {
                scalars.append(Unicode.Scalar(0x0438)!)
            } else {
                scalars.append(sc)
            }
        }
        return String(scalars).lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func romanizeBg(_ s: String) -> String {
        var out = ""
        out.reserveCapacity(s.count + 4)
        for sc in s.unicodeScalars {
            if sc.value == 0x0301 || sc.value == 0x0300 { continue }
            let ch = String(sc)
            out.append(bgLat[ch.lowercased()] ?? ch)
        }
        return out
    }

    static func humanBgFeats(_ feats: String, aspect: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("DEF") {
            f["def"] = "def"
            if parts.contains("NOM") || parts.contains("SUBJ") || parts.contains("OBJ") {
                cards.append("bg:def:full_vs_short")
            }
            cards.append("bg:def:article")
        } else if parts.contains("INDF") {
            f["def"] = "indef"
        }
        if parts.contains("VOC") {
            f["case"] = "voc"
            cards.append("bg:case:VOC")
        }
        if parts.contains("COUNT") {
            f["num"] = "count"
            cards.append("bg:count:form")
        }
        applyVerbFeats(parts: parts, aspect: aspect, f: &f, cards: &cards)
        applyAgrFeats(parts: parts, f: &f)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let verbTag =
            !(f["tense"] ?? "").isEmpty
            ? (f["tense"] ?? "") : (!(f["mood"] ?? "").isEmpty ? (f["mood"] ?? "") : (f["form"] ?? ""))
        let lbl = [f["def"] ?? "", f["case"] ?? "", f["gen"] ?? "", perNum, verbTag, f["asp"] ?? ""]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyVerbFeats(
        parts: Set<String>, aspect: String, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("bg:mood:IMP")
        }
        if parts.contains("V.PTCP")
            && (parts.contains("PST") || parts.contains("AOR") || parts.contains("IPFV") || parts.contains("ACT"))
        {
            f["form"] = "l_ptcp"
            cards.append("bg:tense:PERF")
        } else if parts.contains("PFV") && parts.contains("PST") {
            f["tense"] = "aor"
            cards.append("bg:tense:AOR")
        } else if parts.contains("IPFV") && parts.contains("PST") {
            f["tense"] = "impf"
            cards.append("bg:tense:IMPF")
        } else if parts.contains("PST") {
            f["tense"] = "aor"
            cards.append("bg:tense:AOR")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("bg:tense:PRS")
        }
        if aspect == "pfv" {
            f["asp"] = "pfv"
            cards.append("bg:asp:PFV")
        } else if aspect == "impf" {
            f["asp"] = "impf"
            cards.append("bg:asp:IPFV")
        }
    }

    private static func applyAgrFeats(parts: Set<String>, f: inout [String: String]) {
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") && f["num"] == nil {
            f["num"] = "sg"
        } else if parts.contains("PL") && f["num"] == nil {
            f["num"] = "pl"
        }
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
            detectDefAndEvidential(
                tokens: &tokens, wordIdxs: wordIdxs, k: k, wi: wi, evidentialCard: evidentialCard, out: &out
            )
            detectNaCliticAndClause(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, out: &out)
        }
        return out
    }

    private static func detectDefAndEvidential(
        tokens: inout [UniversalToken], wordIdxs: [Int], k: Int, wi: Int,
        evidentialCard: UniversalCard?, out: inout [ClauseBracket]
    ) {
        let tok = tokens[wi]
        let norm = foldBg(tok.raw)
        guard let p = tok.primary else { return }
        let feats = p.features
        if feats["def"] == "def" {
            let isFull = fullDefEndings.contains(where: { norm.hasSuffix($0) })
            let lbl =
                isFull
                ? "Full definite article (\(tok.raw))"
                : "Postposed definite article (\(tok.raw))"
            let extra = isFull ? " Full -ът/-ят marks grammatical subject." : ""
            out.append(
                ClauseBracket(
                    type: "postposed_definite_bg", shortLabel: "def. article", label: lbl, surface: tok.raw,
                    explanation:
                        "Bulgarian glues the definite article onto the end of the first word of a noun phrase.\(extra)",
                    startIdx: wi, endIdx: wi
                )
            )
        }
        if feats["form"] == "l_ptcp" && !dubitativeBilBg.contains(norm) {
            var winNorms = Set<String>()
            let lo = max(0, k - 3)
            let hi = min(wordIdxs.count, k + 3)
            for m in lo..<hi where m != k {
                winNorms.insert(foldBg(tokens[wordIdxs[m]].raw))
            }
            let hasCond = !winNorms.isDisjoint(with: condAuxBg)
            let hasPresAux = !winNorms.isDisjoint(with: auxPresentAllBg)
            let hasDub = !winNorms.isDisjoint(with: dubitativeBilBg)
            if (!hasPresAux && !hasCond) || hasDub {
                var newCards = p.cards
                if let evCard = evidentialCard, !newCards.contains(where: { $0.cardId == "bg:mood:evidential" }) {
                    newCards.insert(evCard, at: 0)
                }
                var newFeats = p.features
                newFeats["mood"] = "evidential"
                tokens[wi] = tok.replacing(primary: p.replacing(features: newFeats, cards: newCards))
                out.append(
                    ClauseBracket(
                        type: "renarrated_evidential_bg", shortLabel: "evidential",
                        label: "Renarrated / evidential mood (\(tok.raw))", surface: tok.raw,
                        explanation:
                            "Active -л participle “\(tok.raw)” drops 3rd-person auxiliary е/са to signal "
                            + "second-hand / unwitnessed information (“apparently / they say…”)!",
                        startIdx: wi, endIdx: wi
                    )
                )
            }
        }
    }

    private static func detectNaCliticAndClause(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, out: inout [ClauseBracket]
    ) {
        let tok = tokens[wi]
        let norm = foldBg(tok.raw)
        let p = tok.primary
        let feats = p?.features ?? [:]
        if norm == "на" && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            if let pos2 = tokens[wj].primary?.pos, naObjPos.contains(pos2) {
                let pair = "\(tok.raw) \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "analytic_na_bg", shortLabel: "на (of/to/on)",
                        label: "Analytic preposition на (\(pair))", surface: pair,
                        explanation:
                            "Bulgarian replaced nominal genitive/dative cases with analytic preposition на "
                            + "(“of / to / on”).",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
        }
        if fullObjPronsBg.contains(norm) && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let nxtRaw = tokens[wj].raw
            if allObjCliticsBg.contains(foldBg(nxtRaw)) || nxtRaw.lowercased() == "ѝ" {
                let pair = "\(tok.raw) \(nxtRaw)"
                out.append(
                    ClauseBracket(
                        type: "clitic_doubling_bg", shortLabel: "clitic doubling",
                        label: "Clitic doubling (\(pair))", surface: pair,
                        explanation:
                            "Bulgarian doubles full object pronoun “\(tok.raw)” with matching short clitic "
                            + "“\(nxtRaw)” before the verb!",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
        } else if feats["def"] == "def" && p?.pos == "noun" && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            if shortAccCliticsBg.contains(foldBg(tokens[wj].raw)) {
                let pair = "\(tok.raw) \(tokens[wj].raw)"
                out.append(
                    ClauseBracket(
                        type: "clitic_doubling_bg", shortLabel: "clitic doubling",
                        label: "Topic clitic doubling (\(pair))", surface: pair,
                        explanation:
                            "Fronted definite topic “\(tok.raw)” is resumed by short object clitic "
                            + "“\(tokens[wj].raw)”!",
                        startIdx: wi, endIdx: wj
                    )
                )
            }
        }
        detectFutureAndDa(tokens: tokens, wordIdxs: wordIdxs, k: k, wi: wi, norm: norm, out: &out)
    }

    private static func detectFutureAndDa(
        tokens: [UniversalToken], wordIdxs: [Int], k: Int, wi: Int, norm: String, out: inout [ClauseBracket]
    ) {
        let tok = tokens[wi]
        if norm == "няма" && k + 1 < wordIdxs.count && foldBg(tokens[wordIdxs[k + 1]].raw) == "да" {
            let endI = k + 2 < wordIdxs.count ? wordIdxs[k + 2] : wordIdxs[k + 1]
            let endRaw = tokens[endI].raw
            out.append(
                ClauseBracket(
                    type: "neg_future_nyama_da", shortLabel: "няма да (won’t)",
                    label: "Negated future (няма да \(endRaw))", surface: "\(tok.raw) да \(endRaw)",
                    explanation: "Bulgarian negates future ще using invariant няма да + present verb.",
                    startIdx: wi, endIdx: endI
                )
            )
        } else if norm == "ще" && k + 1 < wordIdxs.count {
            let wj = wordIdxs[k + 1]
            let pair = "\(tok.raw) \(tokens[wj].raw)"
            out.append(
                ClauseBracket(
                    type: "future_shte_bg", shortLabel: "ще (future)",
                    label: "Bulgarian future (ще \(tokens[wj].raw))", surface: pair,
                    explanation: "Invariant future particle ще + conjugated present verb.",
                    startIdx: wi, endIdx: wj
                )
            )
        } else if daTriggersBg.contains(norm) && norm != "няма" && norm != "ще"
            && k + 2 < wordIdxs.count && foldBg(tokens[wordIdxs[k + 1]].raw) == "да"
        {
            let wk = wordIdxs[k + 2]
            let span = "\(tok.raw) да \(tokens[wk].raw)"
            out.append(
                ClauseBracket(
                    type: "da_construction_bg", shortLabel: "да-clause",
                    label: "Bulgarian да-construction (\(span))", surface: span,
                    explanation:
                        "Bulgarian has no infinitive — modal verbs pair with да + conjugated finite verb.",
                    startIdx: wi, endIdx: wk
                )
            )
        }
    }
}
