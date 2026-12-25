import Foundation

/// Static Dutch (`nl`) linguistic tables, spoken contractions, pronominal adverbs, DP compound
/// splitter, feature decoders, and clause-level syntax detectors.
enum NlGrammarRules {
    struct ContrNlSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let std: String
    }

    struct AuxClosedNlSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let subpos: String
    }

    struct FormFeatsSpec: Sendable {
        let subpos: String
        let features: [String: String]
    }

    struct PronAdvHit: Sendable {
        let base: String
        let rest: String
        let baseGloss: String
        let prepGloss: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let rawChunkRegex = try! NSRegularExpression(
        pattern:
            #"(?:['’][A-Za-zÀ-ÖØ-öø-ÿ]++)|[A-Za-zÀ-ÖØ-öø-ÿ0-9]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿ0-9]++)*+|[.,!?;:()\[\]"“”«»—–…]+|\s+|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–…\-]+$"#)
    static let letterRegex = try! NSRegularExpression(pattern: #"[A-Za-zÀ-ÖØ-öø-ÿ]"#)

    static let endPuncts: Set<String> = [".", "!", "?", ";"]

    static let contrNl: [String: ContrNlSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            't|det|het|the (n.) / it|het
            'n|det|een|a / an|een
            z'n|det|zijn|his / its|zijn
            d'r|det|haar|her / there|haar / er
            'm|pron|hem|him / it|hem
            's|det|des|in the (time gen.)|des (archaic gen.)
            zo'n|det|zo'n|such a|zo + een
            'k|pron|ik|I (spoken)|ik
            """
        ).map { ($0[0], ContrNlSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], std: $0[4])) }
    )

    static let pronAdvBases: [String] = ["er", "daar", "waar", "hier", "ergens", "nergens", "overal"]

    private static let pronAdvBaseGloss: [String: String] = [
        "er": "it / there",
        "daar": "that / there",
        "waar": "what / where",
        "hier": "this / here",
        "ergens": "something",
        "nergens": "nothing",
        "overal": "everything"
    ]

    static let pronAdvPreps: [String: String] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            mee|met (with)
            toe|tot (to)
            van|van (of/from)
            op|op (on)
            in|in (in)
            uit|uit (out of)
            aan|aan (at/on)
            over|over (about)
            naar|naar (to/at)
            voor|voor (for)
            bij|bij (by/with)
            tegen|tegen (against)
            door|door (through)
            achter|achter (behind)
            onder|onder (under)
            tussen|tussen (between)
            naast|naast (next to)
            om|om (around/for)
            zonder|zonder (without)
            naartoe|naar…toe (toward)
            vandaan|vandaan (from)
            """
        ).map { ($0[0], $0[1]) }
    )

    static let modalParticlesNl: Set<String> = [
        "even", "effe", "ff", "toch", "maar", "wel", "hoor", "gewoon", "eens", "nou", "eigenlijk"
    ]

    static let zijnFormsNl: [String: FormFeatsSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            ben|1s pres|per=1,num=sg,tense=pres
            bent|2s pres|per=2,num=sg,tense=pres
            is|3s pres|per=3,num=sg,tense=pres
            zijn|inf / pl pres|tense=pres
            was|sg past|num=sg,tense=past
            waren|pl past|num=pl,tense=past
            geweest|participle|form=ptcp
            """
        ).map { ($0[0], FormFeatsSpec(subpos: $0[1], features: V2GrammarPackHelper.parseFeatMap($0[2]))) }
    )

    static let hebbenFormsNl: [String: FormFeatsSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            heb|1s/2s.inv pres|num=sg,tense=pres
            hebt|2s pres|per=2,num=sg,tense=pres
            heeft|3s pres|per=3,num=sg,tense=pres
            hebben|inf / pl pres|tense=pres
            had|sg past|num=sg,tense=past
            hadden|pl past|num=pl,tense=past
            gehad|participle|form=ptcp
            """
        ).map { ($0[0], FormFeatsSpec(subpos: $0[1], features: V2GrammarPackHelper.parseFeatMap($0[2]))) }
    )

    static let auxModalExactNl: [String: AuxClosedNlSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            word|aux|worden|become / am (pass.)|1s pres
            wordt|aux|worden|becomes / is (pass.)|2/3s pres
            worden|aux|worden|become / be (pass.)|inf/pl
            werd|aux|worden|became / was (pass.)|sg past
            werden|aux|worden|became / were (pass.)|pl past
            geworden|aux|worden|become|ptcp
            zal|aux|zullen|will / shall|sg pres
            zult|aux|zullen|will|2s pres
            zullen|aux|zullen|will / shall|inf/pl
            zou|aux|zullen|would / should|sg past
            zouden|aux|zullen|would / should|pl past
            kan|aux|kunnen|can|sg pres
            kunt|aux|kunnen|can|2s pres
            kun|aux|kunnen|can (inv.)|2s inv
            kunnen|aux|kunnen|can / be able|inf/pl
            kon|aux|kunnen|could|sg past
            konden|aux|kunnen|could|pl past
            moet|aux|moeten|must / have to|sg pres
            moeten|aux|moeten|must / have to|inf/pl
            moest|aux|moeten|had to|sg past
            moesten|aux|moeten|had to|pl past
            wil|aux|willen|want(s)|sg pres
            wilt|aux|willen|want|2s pres
            willen|aux|willen|want|inf/pl
            wilde|aux|willen|wanted|sg past
            wilden|aux|willen|wanted|pl past
            wou|aux|willen|wanted (spoken)|sg past
            mag|aux|mogen|may / is allowed|sg pres
            mogen|aux|mogen|may / be allowed|inf/pl
            mocht|aux|mogen|was allowed / might|sg past
            mochten|aux|mogen|were allowed|pl past
            hoef|aux|hoeven|need to|1s pres
            hoeft|aux|hoeven|need(s) to|2/3s pres
            hoeven|aux|hoeven|need to|inf/pl
            hoefde|aux|hoeven|needed to|sg past
            """
        ).map { ($0[0], AuxClosedNlSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0[4])) }
    )

    static let closedExactNl: [String: AuxClosedNlSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            de|det|de|the (c./pl.)|c/pl
            een|det|een|a / an / one|indef
            geen|det|geen|no / not any|neg
            deze|det|deze|this / these (de)|dem c/pl
            dit|det|dit|this (het)|dem n
            mijn|det|mijn|my|poss
            jouw|det|jouw|your (stressed)|poss
            uw|det|uw|your (formal)|poss
            haar|det|haar|her / their|poss/pron
            ons|det|ons|our (het) / us|poss n
            onze|det|ons|our (de/pl.)|poss c/pl
            hun|det|hun|their / to them|poss
            elke|det|elk|every (de)|c/pl
            elk|det|elk|every (het)|n
            iedere|det|ieder|every|c
            alle|det|al|all|pl
            ik|pron|ik|I|1sg
            mij|pron|ik|me (stressed)|1sg obj
            me|pron|me|me / myself|1sg clitic
            jij|pron|jij|you (stressed)|2sg
            jou|pron|jij|you (obj. stressed)|2sg obj
            je|pron|je|you / your|2sg clitic
            u|pron|u|you (formal)|2sg formal
            hij|pron|hij|he|3sg m
            hem|pron|hij|him|3sg m obj
            zij|pron|zij|she / they (stressed)|3
            ze|pron|ze|she / they / them|3 clitic
            wij|pron|wij|we (stressed)|1pl
            we|pron|we|we|1pl clitic
            jullie|pron|jullie|you all / your|2pl
            hen|pron|zij|them (obj.)|3pl obj
            zich|pron|zich|oneself / himself|refl
            wie|pron|wie|who|interrog
            wat|pron|wat|what / some|interrog
            alles|pron|alles|everything|indef
            iets|pron|iets|something|indef
            niets|pron|niets|nothing|neg
            iemand|pron|iemand|someone|indef
            niemand|pron|niemand|no one|neg
            iedereen|pron|iedereen|everyone|indef
            in|prep|in|in / into|
            op|prep|op|on / at|
            aan|prep|aan|at / on / to|
            met|prep|met|met / with|
            voor|prep|voor|for / before / in front|
            naar|prep|naar|to / toward|
            bij|prep|bij|at / near / with|
            van|prep|van|of / from|
            uit|prep|uit|out of / from|
            over|prep|over|about / over|
            tot|prep|tot|until / up to|
            door|prep|door|through / by|
            tegen|prep|tegen|against / to|
            zonder|prep|zonder|without|
            tussen|prep|tussen|between|
            onder|prep|onder|under / among|
            achter|prep|achter|behind|
            naast|prep|naast|next to|
            vlak|adv|vlak|right / just|
            om|prep|om|at [time] / in order (to)|
            te|part|te|to (inf.) / too|inf_marker
            en|conj|en|and|
            maar|conj|maar|but / just|
            want|conj|want|because / for (V2)|
            dus|conj|dus|so / therefore|
            of|conj|of|or / whether|
            omdat|conj_sub|omdat|because (verb-final)|
            als|conj_sub|als|if / when|
            toen|conj_sub|toen|when (past) / then|
            hoewel|conj_sub|hoewel|although|
            zodat|conj_sub|zodat|so that|
            voordat|conj_sub|voordat|before|
            nadat|conj_sub|nadat|after|
            terwijl|conj_sub|terwijl|while|
            niet|adv|niet|not|neg
            nooit|adv|nooit|never|neg
            er|adv|er|there / of it|pron.adv
            hier|adv|hier|here|
            daar|adv|daar|there|
            waar|adv|waar|where / true|
            nu|adv|nu|now|
            dan|adv|dan|then / than|
            ook|adv|ook|also / too|
            nog|adv|nog|still / yet|
            al|adv|al|already|
            heel|adv|heel|very / whole|
            erg|adv|erg|very / badly|
            even|part|even|just / quickly|modal
            toch|part|toch|after all / right?|modal
            wel|part|wel|indeed / fine (opp. niet)|modal
            hoor|part|hoor|(reassuring tag)|modal
            gewoon|part|gewoon|simply / just|modal
            """
        ).map { ($0[0], AuxClosedNlSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0.count > 4 ? $0[4] : "")) }
    )

    static let hetVerbOnlyNext: Set<String> = [
        "is", "was", "wordt", "werd", "heeft", "had", "kan", "zal", "zou", "moet", "gaat", "komt", "lukt"
    ]
    static let hetNonDetNext: Set<String> = [
        "niet", "wel", "ook", "nog", "al", "er", "hier", "daar", "eens", "even", "toch", "maar", "gewoon"
    ]
    static let datClSubjNext: Set<String> = [
        "ik", "je", "jij", "u", "hij", "zij", "ze", "het", "'t", "we", "wij", "jullie",
        "er", "de", "een", "dit", "deze", "die", "men", "niemand", "iedereen", "alles"
    ]
    static let datConjPrev: Set<String> = [
        "weet", "wist", "zeg", "zei", "zegt", "denk", "dacht", "vind", "hoop", "zie",
        "zag", "gelooft", "blij", "zeker", "om", "feit", "blijkt", "zodat", "omdat"
    ]
    static let afterDetNl: Set<String> = [
        "de", "het", "'t", "een", "'n", "geen", "deze", "die", "dit", "dat", "mijn", "jouw",
        "je", "zijn", "z'n", "haar", "d'r", "ons", "onze", "hun", "elke", "elk", "alle", "zo'n"
    ]

    static func foldNl(_ s: String) -> String {
        let t = s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "ʼ", with: "'")
            .replacingOccurrences(of: "‘", with: "'")
        return V2GrammarPackHelper.stripNonSpacingMarks(t)
    }

    static func humanNlFeats(_ feats: String) -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        if parts.contains("DIM") {
            let f = ["dim": "yes", "gen": "n", "num": parts.contains("PL") ? "pl" : "sg"]
            return FeatsResult(features: f, cardIds: ["nl:dim:je"], label: "diminutive (het)")
        }
        if parts.contains("NFIN") {
            return FeatsResult(features: ["form": "inf"], cardIds: ["nl:form:NFIN"], label: "infinitive")
        }
        if parts.contains("V.PTCP") {
            return FeatsResult(features: ["form": "ptcp"], cardIds: ["nl:form:PTCP"], label: "past participle")
        }
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("IMP") { f["mood"] = "imp" }
        if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("nl:tense:PST")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cards.append("nl:tense:PRS")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("CMPR") { f["deg"] = "cmp" } else if parts.contains("SPRL") { f["deg"] = "sup" }
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [perNum, f["tense"] ?? "", f["deg"] ?? ""].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    static func parsePronominalAdverbNl(_ norm: String) -> PronAdvHit? {
        for base in pronAdvBases {
            if norm.hasPrefix(base) && norm.count > base.count + 1 {
                let rest = String(norm.dropFirst(base.count))
                guard let pGl = pronAdvPreps[rest] else { continue }
                return PronAdvHit(base: base, rest: rest, baseGloss: pronAdvBaseGloss[base] ?? "", prepGloss: pGl)
            }
        }
        return nil
    }

    static func diminutiveCandidatesNl(_ norm: String) -> (isPl: Bool, cands: [(String, String)]) {
        guard norm.count >= 5, norm.hasSuffix("je") || norm.hasSuffix("jes") else { return (false, []) }
        let isPl = norm.hasSuffix("jes")
        let core = isPl ? String(norm.dropLast(1)) : norm
        var cands: [(String, String)] = []
        if core.hasSuffix("etje") && core.count >= 6 {
            let st = String(core.dropLast(4))
            cands.append((st, "etje"))
            let stChars = Array(st)
            if stChars.count >= 3 && stChars[stChars.count - 1] == stChars[stChars.count - 2] {
                cands.append((String(st.dropLast(1)), "etje"))
            }
        }
        if core.hasSuffix("nkje") && core.count >= 6 {
            cands.append((String(core.dropLast(4)) + "ng", "kje"))
        }
        let longVowels: Set<String> = ["aa", "ee", "oo", "uu"]
        for suf in ["pje", "tje", "je"] where core.hasSuffix(suf) && core.count - suf.count >= 3 {
            let st = String(core.dropLast(suf.count))
            cands.append((st, suf))
            if st.count >= 3 && longVowels.contains(String(st.suffix(2))) {
                cands.append((String(st.dropLast(1)), suf))
            }
        }
        return (isPl, cands)
    }

    static func splitCompoundDpNl(
        _ norm: String,
        getLex: (String) -> [GrammarLexRow]
    ) -> [(String, GrammarLexRow)]? {
        let chars = Array(norm)
        let n = chars.count
        guard n >= 7 && n <= 34 else { return nil }
        var score = [Double](repeating: -1e9, count: n + 1)
        var prev = [Int](repeating: -1, count: n + 1)
        var subs = [String?](repeating: nil, count: n + 1)
        var rows = [GrammarLexRow?](repeating: nil, count: n + 1)
        score[0] = 0.0
        for i in 0..<n {
            if score[i] <= -1e8 { continue }
            for len in stride(from: min(16, n - i), through: 3, by: -1) {
                let sub = String(chars[i..<(i + len)])
                guard let top = matchCompoundPieceNl(sub, atEnd: i + len == n, getLex: getLex) else { continue }
                let sc = Double(len * len) * 1.4 + (top.pos == "noun" ? 1.6 : 0.0)
                if score[i] + sc > score[i + len] {
                    score[i + len] = score[i] + sc
                    prev[i + len] = i
                    subs[i + len] = sub
                    rows[i + len] = top
                }
                for link in ["en", "s", "e"] {
                    let linkChars = Array(link)
                    let end = i + len + linkChars.count
                    if end < n - 2 && Array(chars[(i + len)..<end]) == linkChars {
                        if score[i] + sc - 0.5 > score[end] {
                            score[end] = score[i] + sc - 0.5
                            prev[end] = i
                            subs[end] = sub
                            rows[end] = top
                        }
                    }
                }
            }
        }
        if score[n] <= -1e8 { return nil }
        var out: [(String, GrammarLexRow)] = []
        var cur = n
        while cur > 0 {
            let p = prev[cur]
            guard p >= 0, let sub = subs[cur], let row = rows[cur] else { return nil }
            out.append((sub, row))
            cur = p
        }
        out.reverse()
        return (2...4).contains(out.count) ? out : nil
    }

    private static func matchCompoundPieceNl(
        _ sub: String,
        atEnd: Bool,
        getLex: (String) -> [GrammarLexRow]
    ) -> GrammarLexRow? {
        let contentPos: Set<String> = ["noun", "adj", "verb"]
        if let direct = getLex(sub).first(where: { contentPos.contains($0.pos) && $0.freqRank < 85_000 }) {
            return direct
        }
        if atEnd && sub.hasSuffix("en") && sub.count >= 5 {
            for cand in [String(sub.dropLast(2)), String(sub.dropLast(1))] {
                if let hit = getLex(cand).first(where: { $0.pos == "noun" && $0.freqRank < 85_000 }) {
                    return hit
                }
            }
        }
        return nil
    }

    static func detectConstructionsNl(
        tokens: inout [UniversalToken],
        sepPrefixSet: Set<String>,
        sepCard: UniversalCard?,
        getLex: (String) -> [GrammarLexRow]
    ) -> [ClauseBracket] {
        var clauses: [[Int]] = [[]]
        for idx in tokens.indices {
            let t = tokens[idx]
            if t.kind == "punct" && endPuncts.contains(t.raw) {
                if !clauses[clauses.count - 1].isEmpty { clauses.append([]) }
            } else if t.kind == "word" {
                clauses[clauses.count - 1].append(idx)
            }
        }
        var out: [ClauseBracket] = []
        for cl in clauses where cl.count >= 2 {
            if let b = detectSeparableVerb(
                tokens: &tokens, cl: cl, sepPrefixSet: sepPrefixSet, sepCard: sepCard, getLex: getLex)
            {
                out.append(b)
            }
            if let b = detectAanHet(tokens: tokens, cl: cl) { out.append(b) }
            if let b = detectPerfectBracket(tokens: tokens, cl: cl) { out.append(b) }
            if let b = detectSplitPronAdv(tokens: tokens, cl: cl) { out.append(b) }
        }
        return out
    }

    private static func detectSeparableVerb(
        tokens: inout [UniversalToken],
        cl: [Int],
        sepPrefixSet: Set<String>,
        sepCard: UniversalCard?,
        getLex: (String) -> [GrammarLexRow]
    ) -> ClauseBracket? {
        let nomPos: Set<String> = ["det", "noun", "propn", "pron", "adj"]
        for posP in stride(from: cl.count - 1, through: 1, by: -1) {
            let idxP = cl[posP]
            let candPref = foldNl(tokens[idxP].raw)
            guard sepPrefixSet.contains(candPref) else { continue }
            if posP + 1 < cl.count {
                let nxt = tokens[cl[posP + 1]]
                let nxtPos = nxt.primary?.pos ?? ""
                if nomPos.contains(nxtPos) && foldNl(nxt.raw) != "te" { continue }
            }
            if posP + 2 < cl.count && foldNl(tokens[cl[posP + 1]].raw) == "te" {
                let infT = tokens[cl[posP + 2]]
                let comb = candPref + foldNl(infT.primary?.lemma ?? infT.raw)
                if !getLex(comb).isEmpty {
                    applySepCard(tokens: &tokens, tokIdx: idxP, sepCard: sepCard, replaceCards: true, setSubpos: false)
                    return ClauseBracket(
                        type: "separable_verb",
                        shortLabel: "\(candPref)+te",
                        label: "Separable te-infinitive (\(comb))",
                        surface: "\(tokens[idxP].raw) te \(infT.raw)",
                        explanation: "Infinitive marker “te” tucks inside separable verb “\(comb)”."
                    )
                }
            }
            for posV in 0..<posP {
                let idxV = cl[posV]
                guard let vp = tokens[idxV].primary, vp.pos == "verb" else { continue }
                let comb = candPref + foldNl(vp.lemma)
                guard let combRow = getLex(comb).first(where: { $0.pos == "verb" }) else { continue }
                applySepCard(tokens: &tokens, tokIdx: idxP, sepCard: sepCard, replaceCards: true, setSubpos: true)
                applySepCard(tokens: &tokens, tokIdx: idxV, sepCard: sepCard, replaceCards: false, setSubpos: false)
                return ClauseBracket(
                    type: "separable_verb",
                    shortLabel: "\(candPref)…",
                    label: "Separable verb (\(combRow.lemma))",
                    surface: "\(tokens[idxV].raw) … \(tokens[idxP].raw)",
                    explanation:
                        "Stressed prefix “\(candPref)” detached from “\(combRow.lemma)” (\(combRow.shortGloss)) and moved to the end of the clause."
                )
            }
        }
        return nil
    }

    private static func applySepCard(
        tokens: inout [UniversalToken],
        tokIdx: Int,
        sepCard: UniversalCard?,
        replaceCards: Bool,
        setSubpos: Bool
    ) {
        guard let sepCard, let prim = tokens[tokIdx].primary else { return }
        let newCards = replaceCards ? [sepCard] : [sepCard] + prim.cards.filter { $0.cardId != "nl:sep_verb" }
        let updated = prim.replacing(
            pos: replaceCards ? "part" : prim.pos,
            subpos: setSubpos ? "sep. prefix" : prim.subpos,
            cards: newCards
        )
        tokens[tokIdx] = tokens[tokIdx].replacing(primary: updated)
    }

    private static func detectAanHet(tokens: [UniversalToken], cl: [Int]) -> ClauseBracket? {
        guard cl.count >= 3 else { return nil }
        for i in 0..<(cl.count - 2) {
            if foldNl(tokens[cl[i]].raw) == "aan" && foldNl(tokens[cl[i + 1]].raw) == "het" {
                let vTail = tokens[cl[i + 2]]
                if foldNl(vTail.raw).hasSuffix("en") {
                    return ClauseBracket(
                        type: "aan_het_progressive",
                        shortLabel: "aan het",
                        label: "Dutch progressive (aan het \(vTail.raw))",
                        surface: "aan het \(vTail.raw)",
                        explanation: "“zijn + aan het + \(vTail.raw)” expresses an action actively underway right now."
                    )
                }
            }
        }
        return nil
    }

    private static func detectPerfectBracket(tokens: [UniversalToken], cl: [Int]) -> ClauseBracket? {
        let auxSet: Set<String> = ["hebben", "zijn"]
        guard let auxIdx = cl.dropLast().first(where: { auxSet.contains(tokens[$0].primary?.lemma ?? "") }),
            let ptcpIdx = cl.dropFirst().last(where: { tokens[$0].primary?.features["form"] == "ptcp" }),
            auxIdx != ptcpIdx
        else { return nil }
        let auxT = tokens[auxIdx]
        let ptcpT = tokens[ptcpIdx]
        return ClauseBracket(
            type: "perfect_bracket",
            shortLabel: "perfectum",
            label: "Perfect bracket (\(auxT.raw) … \(ptcpT.raw))",
            surface: "\(auxT.raw) … \(ptcpT.raw)",
            explanation:
                "Dutch spoken past pairs \(auxT.primary?.lemma ?? "") in slot 2 with clause-final participle “\(ptcpT.raw)”."
        )
    }

    private static func detectSplitPronAdv(tokens: [UniversalToken], cl: [Int]) -> ClauseBracket? {
        let splitBases: Set<String> = ["er", "waar", "daar", "hier"]
        guard let erPos = cl.firstIndex(where: { splitBases.contains(foldNl(tokens[$0].raw)) }) else { return nil }
        let erRaw = tokens[cl[erPos]].raw
        let erNorm = foldNl(erRaw)
        for j in stride(from: cl.count - 1, through: erPos + 1, by: -1) {
            let pRaw = tokens[cl[j]].raw
            let pStr = foldNl(pRaw)
            if pStr == "mee" || pStr == "toe" || (pronAdvPreps[pStr] != nil && j == cl.count - 1) {
                return ClauseBracket(
                    type: "split_pronominal_adverb",
                    shortLabel: "\(erNorm)…\(pStr)",
                    label: "Split pronominal adverb (\(erNorm)\(pStr))",
                    surface: "\(erRaw) … \(pRaw)",
                    explanation:
                        "Pronominal adverb “\(erNorm)\(pStr)” split across the clause around intervening modifiers."
                )
            }
        }
        return nil
    }
}
