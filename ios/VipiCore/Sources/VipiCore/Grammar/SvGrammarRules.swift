import Foundation

/// Static Swedish (`sv`) linguistic tables, BIFF/V2/double-definiteness syntax detectors, and
/// UniMorph feature decoders.
enum SvGrammarRules {
    struct AuxSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let features: [String: String]
    }

    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    struct SuffixRule: Sendable {
        let suffix: String
        let features: [String: String]
        let cardId: String
        let wantPos: Set<String>
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let rawChunkRegex = try! NSRegularExpression(
        pattern: #"[A-Za-zÅÄÖåäöÉé0-9]++(?:[:\-][A-Za-zÅÄÖåäöÉé0-9]++)*+|[.,!?;:()\[\]"“”«»—–…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–…\-]+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÅÄÖåäöÉé]"#)

    static let subclauseTriggersSv: Set<String> = [
        "att", "eftersom", "om", "när", "fastän", "fast", "medan", "innan", "tills", "trots",
        "som", "därför", "hur", "varför", "var", "vem", "vad", "vilken", "vilket", "vilka"
    ]

    static let biffAdverbsSv: Set<String> = [
        "inte", "aldrig", "alltid", "ofta", "sällan", "redan", "bara", "ju", "väl", "nog", "kanske", "tyvärr"
    ]

    static let modalParticlesSv: Set<String> = [
        "ju", "väl", "nog", "liksom", "typ", "ba", "visst", "alltså", "asså"
    ]

    static let deponentVerbsSv: Set<String> = [
        "finnas", "finns", "fanns", "funnits", "hoppas", "hoppades", "hoppats",
        "trivas", "trivdes", "trivts", "minnas", "mindes", "mints",
        "synas", "syntes", "synts", "tyckas", "tycktes", "tyckts",
        "lyckas", "lyckades", "lyckats", "låtsas", "låtsades", "låtsats",
        "andas", "andades", "andats", "ses", "sågs", "setts",
        "höras", "hörs", "hördes", "hörts", "möts", "mötas", "möttes"
    ]

    static let varaHaAuxSv: [String: AuxSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            är|aux|vara|am / is / are|tense=pres
            var|aux|vara|was / were|tense=past
            vara|aux|vara|be (inf.)|form=inf
            varit|aux|vara|been (supine)|form=sup
            vore|aux|vara|were / would be|mood=subj
            har|aux|ha|have / has|tense=pres
            hade|aux|ha|had|tense=past
            ha|aux|ha|have (inf.)|form=inf
            haft|aux|ha|had (supine)|form=sup
            ska|aux|ska|shall / going to|tense=pres
            skall|aux|ska|shall|tense=pres
            skulle|aux|ska|would / should|tense=past
            kan|aux|kunna|can|tense=pres
            kunde|aux|kunna|could|tense=past
            kunna|aux|kunna|be able to|form=inf
            kunnat|aux|kunna|been able (sup.)|form=sup
            måste|aux|måste|must / had to|tense=pres
            vill|aux|vilja|want(s)|tense=pres
            ville|aux|vilja|wanted|tense=past
            bör|aux|böra|ought to / should|tense=pres
            borde|aux|böra|should / ought to|tense=past
            blir|verb|bli|becomes / gets|tense=pres
            blev|verb|bli|became / got|tense=past
            bli|verb|bli|become (inf.)|form=inf
            blivit|verb|bli|become (supine)|form=sup
            finns|verb|finnas|exists / there is|tense=pres,voice=deponent
            fanns|verb|finnas|existed / there was|tense=past,voice=deponent
            funnits|verb|finnas|existed (supine)|form=sup,voice=deponent
            """
        ).map {
            ($0[0], AuxSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], features: V2GrammarPackHelper.parseFeatMap($0[4])))
        }
    )

    static let closedExactSv: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            en|det|en|a / one (utrum)|c
            ett|det|en|a / one (neutrum)|n
            min|det|min|my (en)|c
            mitt|det|min|my (ett)|n
            mina|det|min|my (pl.)|pl
            din|det|din|your (en)|c
            ditt|det|din|your (ett)|n
            dina|det|din|your (pl.)|pl
            sin|det|sin|his/her/their own (en)|refl c
            sitt|det|sin|his/her/their own (ett)|refl n
            sina|det|sin|his/her/their own (pl.)|refl pl
            vår|det|vår|our (en)|c
            vårt|det|vår|our (ett)|n
            våra|det|vår|our (pl.)|pl
            er|det|er|your (pl.) / you|c/obj
            ert|det|er|your (pl. ett)|n
            era|det|er|your (pl.)|pl
            hans|det|han|his|gen
            hennes|det|hon|her|gen
            deras|det|de|their|gen
            ingen|det|ingen|no / nobody (en)|c
            inget|det|ingen|no / nothing (ett)|n
            inga|det|ingen|no (pl.)|pl
            någon|det|någon|some / someone (en)|c
            något|det|någon|some / something (ett)|n
            några|det|någon|some / a few (pl.)|pl
            nån|pron|någon|someone / any (spoken)|spoken c
            nåt|pron|någon|something / any (spoken)|spoken n
            denna|det|denna|this (en)|c
            detta|det|denna|this (ett)|n
            dessa|det|denna|these|pl
            alla|det|all|all / everyone|pl
            allt|pron|all|everything|n
            varje|det|varje|every / each|
            jag|pron|jag|I|1sg subj
            mig|pron|jag|me / myself|1sg obj
            du|pron|du|you|2sg subj
            dig|pron|du|you / yourself|2sg obj
            han|pron|han|he|3sg m
            honom|pron|han|him|3sg m obj
            hon|pron|hon|she|3sg f
            henne|pron|hon|her|3sg f obj
            hen|pron|hen|they (singular neutral)|3sg
            vi|pron|vi|we|1pl subj
            oss|pron|vi|us / ourselves|1pl obj
            ni|pron|ni|you all|2pl subj
            dem|pron|de|them|3pl obj
            dom|pron|de|they / them (spoken)|spoken 3pl
            sig|pron|sig|oneself / himself / herself|3 refl
            man|pron|man|one / people|indef
            vem|pron|vem|who|interrog
            vad|pron|vad|what|interrog
            som|pron|som|who / which / that / as|rel
            själv|pron|själv|myself / yourself|
            i|prep|i|in / for [time]|
            på|prep|på|on / at / in|
            till|prep|till|to / until|
            från|prep|från|from|
            med|prep|med|with / too|
            för|prep|för|for / too|
            av|prep|av|of / by / off|
            hos|prep|hos|at [someone’s] place|
            mot|prep|mot|toward / against|
            utan|prep|utan|without / but rather|
            genom|prep|genom|through / by|
            under|prep|under|under / during|
            över|prep|över|over / across|
            efter|prep|efter|after|
            före|prep|före|before|
            mellan|prep|mellan|between|
            nära|prep|nära|near / close to|
            bredvid|prep|bredvid|next to / beside|
            och|conj|och|and|
            men|conj|men|but|
            eller|conj|eller|or|
            så|conj|så|so / thus|
            eftersom|conj_sub|eftersom|because / since|
            när|conj_sub|när|when|
            fastän|conj_sub|fastän|although|
            medan|conj_sub|medan|while|
            innan|conj_sub|innan|before|
            inte|part_neg|inte|not|neg
            mer|adv|mer|more|cmp
            mera|adv|mer|more|cmp
            mest|adv|mest|most|sup
            högsta|adj|hög|highest (sup.)|sup
            största|adj|stor|largest / greatest|sup
            bästa|adj|bra|best (sup.)|sup
            flera|det|flera|several / multiple|pl
            flesta|adj|flesta|most (pl.)|sup
            aldrig|adv|aldrig|never|neg
            alltid|adv|alltid|always|
            redan|adv|redan|already|
            snart|adv|snart|soon|
            nu|adv|nu|now|
            idag|adv|idag|today|
            imorgon|adv|imorgon|tomorrow|
            igår|adv|igår|yesterday|
            ikväll|adv|ikväll|tonight|
            här|adv|här|here (location)|loc
            hit|adv|hit|here (motion to)|dir
            där|adv|där|there (location)|loc
            dit|adv|dit|there (motion to)|dir
            hemma|adv|hemma|at home (location)|loc
            hem|adv|hem|home (motion to)|dir
            väldigt|adv|väldigt|very|
            mycket|adv|mycket|very / much / a lot|
            gärna|adv|gärna|gladly / would love to|
            precis|adv|precis|exactly / right / just|
            faktiskt|adv|faktiskt|actually / in fact|
            kul|adj|kul|fun / nice (invariant!)|inv
            ju|part|ju|as you know / after all|modal
            väl|part|väl|surely / right? / well|modal
            nog|part|nog|probably / enough|modal
            liksom|part|liksom|kinda / like|modal
            typ|part|typ|like / roughly|modal
            ba|part|bara|was like / just (slang)|modal
            asså|part|alltså|honestly / I mean|modal
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0.count > 4 ? $0[4] : "")) }
    )

    static let suffixFallbacksSv: [SuffixRule] = [
        SuffixRule(
            suffix: "ens", features: ["def": "def", "case": "gen", "gen": "c"], cardId: "sv:noun:def", wantPos: ["noun"]
        ),
        SuffixRule(
            suffix: "ets", features: ["def": "def", "case": "gen", "gen": "n"], cardId: "sv:noun:def", wantPos: ["noun"]
        ),
        SuffixRule(suffix: "erna", features: ["def": "def", "num": "pl"], cardId: "sv:noun:def", wantPos: ["noun"]),
        SuffixRule(suffix: "arna", features: ["def": "def", "num": "pl"], cardId: "sv:noun:def", wantPos: ["noun"]),
        SuffixRule(suffix: "orna", features: ["def": "def", "num": "pl"], cardId: "sv:noun:def", wantPos: ["noun"]),
        SuffixRule(suffix: "ar", features: ["num": "pl"], cardId: "sv:noun:indef", wantPos: ["noun"]),
        SuffixRule(suffix: "er", features: ["num": "pl"], cardId: "sv:noun:indef", wantPos: ["noun"]),
        SuffixRule(suffix: "en", features: ["def": "def", "gen": "c"], cardId: "sv:noun:def", wantPos: ["noun"]),
        SuffixRule(suffix: "et", features: ["def": "def", "gen": "n"], cardId: "sv:noun:def", wantPos: ["noun"]),
        SuffixRule(suffix: "na", features: ["def": "def", "num": "pl"], cardId: "sv:noun:def", wantPos: ["noun"]),
        SuffixRule(suffix: "s", features: ["case": "gen"], cardId: "sv:noun:gen", wantPos: ["noun", "propn"]),
        SuffixRule(suffix: "t", features: ["gen": "n"], cardId: "sv:pos:adj", wantPos: ["adj"]),
        SuffixRule(suffix: "a", features: ["num": "pl"], cardId: "sv:pos:adj", wantPos: ["adj"])
    ]

    static func foldSv(_ s: String) -> String {
        s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "ʼ", with: "'")
    }

    static func foldSvAscii(_ s: String) -> String {
        V2GrammarPackHelper.stripNonSpacingMarks(foldSv(s))
    }

    static func humanSvFeats(_ feats: String, norm: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NFIN") {
            cards.append("sv:form:NFIN")
            f["form"] = "inf"
            if parts.contains("PASS") {
                f["voice"] = "pass"
                cards.append("sv:voice:PASS")
            }
            return FeatsResult(features: f, cardIds: cards, label: parts.contains("PASS") ? "inf. pass." : "infinitive")
        }
        if parts.contains("V.CVB") {
            cards.append("sv:form:SUP")
            f["form"] = "sup"
            if parts.contains("PASS") {
                f["voice"] = "pass"
                cards.append("sv:voice:PASS")
            }
            return FeatsResult(features: f, cardIds: cards, label: "supine")
        }
        if parts.contains("V.PTCP") {
            return FeatsResult(features: ["form": "ptcp"], cardIds: ["sv:form:PTCP"], label: "participle")
        }
        applyNominalAndVerbFeats(parts: parts, norm: norm, f: &f, cards: &cards)
        let lbl = [
            f["def"] ?? "", f["case"] ?? "", f["gen"] ?? "", f["num"] ?? "",
            f["tense"] ?? "", f["mood"] ?? "", f["voice"] ?? "", f["deg"] ?? ""
        ].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyNominalAndVerbFeats(
        parts: Set<String>, norm: String, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("N") {
            if parts.contains("DEF") {
                f["def"] = "def"
                cards.append("sv:noun:def")
            } else {
                f["def"] = "indef"
                cards.append("sv:noun:indef")
            }
            if parts.contains("GEN") {
                f["case"] = "gen"
                cards.append("sv:noun:gen")
            }
        }
        if parts.contains("PASS") || deponentVerbsSv.contains(norm) {
            f["voice"] = deponentVerbsSv.contains(norm) ? "deponent" : "pass"
            cards.append("sv:voice:PASS")
        }
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("sv:mood:IMP")
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("sv:tense:PST")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("sv:tense:PRS")
        }
        if parts.contains("SG") && !parts.contains("V") {
            f["num"] = "sg"
        } else if parts.contains("PL") {
            f["num"] = "pl"
        }
        if parts.contains("NEUT") { f["gen"] = "n" } else if parts.contains("MASC+FEM") { f["gen"] = "c" }
        if parts.contains("CMPR") { f["deg"] = "cmp" } else if parts.contains("SPRL") { f["deg"] = "sup" }
    }

    static func detectConstructions(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        if let b = detectBiff(wToks) { out.append(b) }
        if let b = detectV2(wToks) { out.append(b) }
        if let b = detectDoubleDef(wToks) { out.append(b) }
        if let b = detectHarSupine(wToks) { out.append(b) }
        return out
    }

    private static func detectBiff(_ wToks: [UniversalToken]) -> ClauseBracket? {
        guard wToks.count >= 4 else { return nil }
        for i in 0..<(wToks.count - 3) {
            let trigN = foldSv(wToks[i].raw)
            guard subclauseTriggersSv.contains(trigN), wToks[i].primary?.pos != "part" else { continue }
            for advI in [i + 2, i + 3] where advI + 1 < wToks.count && biffAdverbsSv.contains(foldSv(wToks[advI].raw)) {
                let vpPos = wToks[advI + 1].primary?.pos
                if vpPos == "verb" || vpPos == "aux" {
                    return ClauseBracket(
                        type: "biff_subclause", shortLabel: "BIFF",
                        label: "BIFF subclause order (\(wToks[i].raw) … \(wToks[advI].raw) \(wToks[advI + 1].raw))",
                        surface: "\(wToks[i].raw) \(wToks[i + 1].raw) \(wToks[advI].raw) \(wToks[advI + 1].raw)",
                        explanation:
                            "Inside the “\(wToks[i].raw)” subclause, BIFF word order places “\(wToks[advI].raw)” BEFORE the finite verb “\(wToks[advI + 1].raw)”."
                    )
                }
            }
        }
        return nil
    }

    private static func detectV2(_ wToks: [UniversalToken]) -> ClauseBracket? {
        guard wToks.count >= 3 else { return nil }
        let p0 = wToks[0].primary
        let p1 = wToks[1].primary
        let p2 = wToks[2].primary
        let w0 = foldSv(wToks[0].raw)
        let w2 = foldSv(wToks[2].raw)
        let whSkip: Set<String> = ["hur", "var", "när", "varför"]
        let subjProns: Set<String> = ["jag", "du", "han", "hon", "hen", "vi", "ni", "de", "dom", "man"]
        if p0?.pos == "adv" && !whSkip.contains(w0)
            && (p1?.pos == "verb" || p1?.pos == "aux")
            && p2?.pos == "pron" && subjProns.contains(w2)
        {
            return ClauseBracket(
                type: "v2_inversion", shortLabel: "V2",
                label: "V2 subject-verb inversion (\(wToks[0].raw) \(wToks[1].raw) \(wToks[2].raw))",
                surface: "\(wToks[0].raw) \(wToks[1].raw) \(wToks[2].raw)",
                explanation:
                    "Fronting “\(wToks[0].raw)” into slot 1 keeps the verb “\(wToks[1].raw)” in V2 slot 2 and inverts subject “\(wToks[2].raw)”."
            )
        }
        return nil
    }

    private static func detectDoubleDef(_ wToks: [UniversalToken]) -> ClauseBracket? {
        guard wToks.count >= 3 else { return nil }
        let frontArts: Set<String> = ["den", "det", "de"]
        for i in 0..<(wToks.count - 2) {
            guard frontArts.contains(foldSv(wToks[i].raw)), wToks[i + 1].primary?.pos == "adj" else { continue }
            if let np = wToks[i + 2].primary, np.pos == "noun", np.features["def"] == "def" {
                return ClauseBracket(
                    type: "double_definiteness", shortLabel: "den…-en",
                    label: "Double definiteness (\(wToks[i].raw) \(wToks[i + 1].raw) \(wToks[i + 2].raw))",
                    surface: "\(wToks[i].raw) \(wToks[i + 1].raw) \(wToks[i + 2].raw)",
                    explanation:
                        "Swedish marks definiteness TWICE when an adjective modifies a definite noun: front “\(wToks[i].raw)” + suffixed “\(wToks[i + 2].raw)”."
                )
            }
        }
        return nil
    }

    private static func detectHarSupine(_ wToks: [UniversalToken]) -> ClauseBracket? {
        guard wToks.count >= 2 else { return nil }
        for i in 0..<(wToks.count - 1) where wToks[i].primary?.lemma == "ha" {
            let lo = min(i + 1, wToks.count)
            let hi = min(i + 4, wToks.count)
            if let supT = wToks[lo..<hi].first(where: { $0.primary?.features["form"] == "sup" }) {
                return ClauseBracket(
                    type: "har_supine", shortLabel: "supinum",
                    label: "Perfect with supine (\(wToks[i].raw) … \(supT.raw))",
                    surface: "\(wToks[i].raw) \(supT.raw)",
                    explanation: "Pairs auxiliary “\(wToks[i].raw)” with invariant Swedish supine “\(supT.raw)”."
                )
            }
        }
        return nil
    }
}
