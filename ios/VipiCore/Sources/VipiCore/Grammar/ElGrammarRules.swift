import Foundation

/// Static Modern Greek (`el`) linguistic tables, digraph-aware transliteration, feature decoders,
/// and clause-level syntax detector (`να` subjunctive, `θα` future/conditional, `;` question mark).
enum ElGrammarRules {
    struct ContrSpec: Sendable {
        let art: String
        let gloss: String
        let features: [String: String]
    }

    struct ElidedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let cardId: String
    }

    struct ArtSpec: Sendable {
        let gloss: String
        let features: [String: String]
    }

    struct CliticSpec: Sendable {
        let lemma: String
        let gloss: String
        let features: [String: String]
    }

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
        let cardId: String
    }

    struct FeatsResult: Sendable {
        let features: [String: String]
        let cardIds: [String]
        let label: String
    }

    static let greekLetterRegex = try! NSRegularExpression(pattern: #"[Α-Ωα-ωΆΈΉΊΌΎΏΪΫάέήίόύώϊϋΐΰ]"#)
    static let rawChunkRegex = try! NSRegularExpression(
        pattern: #"ό,τι|Ό,τι|[Α-Ωα-ωΆΈΉΊΌΎΏΪΫάέήίόύώϊϋΐΰ]++['’ʼ᾿]?|[0-9]++|[.,!?;;·:()\[\]"“”«»—–…\-]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;;·:()\[\]"“”«»—–…\-]+$"#)

    static let contrSeEl: [String: ContrSpec] = [
        "στον": ContrSpec(
            art: "τον", gloss: "in/at/to the (m.acc.sg)", features: ["case": "acc", "gen": "m", "num": "sg"]),
        "στην": ContrSpec(
            art: "την", gloss: "in/at/to the (f.acc.sg)", features: ["case": "acc", "gen": "f", "num": "sg"]),
        "στη": ContrSpec(
            art: "τη", gloss: "in/at/to the (f.acc.sg)", features: ["case": "acc", "gen": "f", "num": "sg"]),
        "στο": ContrSpec(
            art: "το", gloss: "in/at/to the (n.acc.sg)", features: ["case": "acc", "gen": "n", "num": "sg"]),
        "στους": ContrSpec(
            art: "τους", gloss: "in/at/to the (m.acc.pl)", features: ["case": "acc", "gen": "m", "num": "pl"]),
        "στις": ContrSpec(
            art: "τις", gloss: "in/at/to the (f.acc.pl)", features: ["case": "acc", "gen": "f", "num": "pl"]),
        "στα": ContrSpec(
            art: "τα", gloss: "in/at/to the (n.acc.pl)", features: ["case": "acc", "gen": "n", "num": "pl"])
    ]

    static let elidedEl: [String: ElidedSpec] = [
        "σ'": ElidedSpec(pos: "pron", lemma: "εσύ", gloss: "you (elided σε)", cardId: "el:clitic:weak"),
        "μ'": ElidedSpec(pos: "pron", lemma: "εγώ", gloss: "me (elided με)", cardId: "el:clitic:weak"),
        "τ'": ElidedSpec(pos: "det", lemma: "ο", gloss: "the / it (elided το/τα)", cardId: "el:art:def"),
        "θ'": ElidedSpec(pos: "part", lemma: "θα", gloss: "will (elided θα)", cardId: "el:part:tha"),
        "ν'": ElidedSpec(pos: "part", lemma: "να", gloss: "to (elided να)", cardId: "el:part:na"),
        "κ'": ElidedSpec(pos: "conj", lemma: "και", gloss: "and (elided και)", cardId: "el:conj:core"),
        "κι": ElidedSpec(pos: "conj", lemma: "και", gloss: "and (before vowel)", cardId: "el:conj:core"),
        "απ'": ElidedSpec(pos: "prep", lemma: "από", gloss: "from (elided από)", cardId: "el:prep:core"),
        "γι'": ElidedSpec(pos: "prep", lemma: "για", gloss: "for (elided για)", cardId: "el:prep:core")
    ]

    static let artDefEl: [String: ArtSpec] = [
        "ο": ArtSpec(gloss: "the (m.nom.sg)", features: ["case": "nom", "gen": "m", "num": "sg"]),
        "η": ArtSpec(gloss: "the (f.nom.sg)", features: ["case": "nom", "gen": "f", "num": "sg"]),
        "το": ArtSpec(gloss: "the (n.sg)", features: ["case": "nom/acc", "gen": "n", "num": "sg"]),
        "του": ArtSpec(gloss: "of the (m/n.gen.sg)", features: ["case": "gen", "num": "sg"]),
        "της": ArtSpec(gloss: "of the (f.gen.sg)", features: ["case": "gen", "gen": "f", "num": "sg"]),
        "τον": ArtSpec(gloss: "the (m.acc.sg)", features: ["case": "acc", "gen": "m", "num": "sg"]),
        "την": ArtSpec(gloss: "the (f.acc.sg)", features: ["case": "acc", "gen": "f", "num": "sg"]),
        "τη": ArtSpec(gloss: "the (f.acc.sg)", features: ["case": "acc", "gen": "f", "num": "sg"]),
        "οι": ArtSpec(gloss: "the (m/f.nom.pl)", features: ["case": "nom", "num": "pl"]),
        "τα": ArtSpec(gloss: "the (n.pl)", features: ["case": "nom/acc", "gen": "n", "num": "pl"]),
        "των": ArtSpec(gloss: "of the (gen.pl)", features: ["case": "gen", "num": "pl"]),
        "τους": ArtSpec(gloss: "the (m.acc.pl)", features: ["case": "acc", "gen": "m", "num": "pl"]),
        "τις": ArtSpec(gloss: "the (f.acc.pl)", features: ["case": "acc", "gen": "f", "num": "pl"])
    ]

    static let weakCliticObjEl: [String: CliticSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            μου|εγώ|my / to me (1sg.gen)|per=1,num=sg,case=gen
            σου|εσύ|your / to you (2sg.gen)|per=2,num=sg,case=gen
            μας|εμείς|our / us / to us (1pl)|per=1,num=pl
            σας|εσείς|your / you / to you (2pl)|per=2,num=pl
            με|εγώ|me (1sg.acc)|per=1,num=sg,case=acc
            σε|εσύ|you (2sg.acc)|per=2,num=sg,case=acc
            το|αυτός|it (3sg.n.acc)|per=3,num=sg,gen=n,case=acc
            τον|αυτός|him / it (3sg.m.acc)|per=3,num=sg,gen=m,case=acc
            την|αυτός|her / it (3sg.f.acc)|per=3,num=sg,gen=f,case=acc
            τη|αυτός|her / it (3sg.f.acc)|per=3,num=sg,gen=f,case=acc
            τα|αυτός|them (3pl.n.acc)|per=3,num=pl,gen=n,case=acc
            τους|αυτός|them / their / to them|per=3,num=pl
            τις|αυτός|them (3pl.f.acc)|per=3,num=pl,gen=f,case=acc
            του|αυτός|his / its / to him|per=3,num=sg,case=gen
            της|αυτός|her / to her|per=3,num=sg,gen=f,case=gen
            """
        ).map { ($0[0], CliticSpec(lemma: $0[1], gloss: $0[2], features: V2GrammarPackHelper.parseFeatMap($0[3]))) }
    )

    static let eimaiEchoFormsEl: [String: AuxSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            είμαι|aux|είμαι|I am|per=1,num=sg,tense=pres
            είσαι|aux|είμαι|you are|per=2,num=sg,tense=pres
            είναι|aux|είμαι|is / are (3sg/3pl)|per=3,tense=pres
            είμαστε|aux|είμαι|we are|per=1,num=pl,tense=pres
            είστε|aux|είμαι|you are (pl./polite)|per=2,num=pl,tense=pres
            ήμουν|aux|είμαι|I was|per=1,num=sg,tense=past
            ήσουν|aux|είμαι|you were|per=2,num=sg,tense=past
            ήταν|aux|είμαι|was / were|per=3,tense=past
            έχω|verb|έχω|I have|per=1,num=sg,tense=pres
            έχεις|verb|έχω|you have|per=2,num=sg,tense=pres
            έχει|verb|έχω|has / there is|per=3,num=sg,tense=pres
            έχουμε|verb|έχω|we have|per=1,num=pl,tense=pres
            έχετε|verb|έχω|you have (pl./polite)|per=2,num=pl,tense=pres
            έχουν|verb|έχω|they have|per=3,num=pl,tense=pres
            είχα|verb|έχω|I had|per=1,num=sg,tense=past
            είχε|verb|έχω|had / there was|per=3,num=sg,tense=past
            πρέπει|aux|πρέπει|must / have to|tense=pres,impers=yes
            έπρεπε|aux|πρέπει|had to / should have|tense=past,impers=yes
            """
        ).map {
            ($0[0], AuxSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], features: V2GrammarPackHelper.parseFeatMap($0[4])))
        }
    )

    static let closedAccentEl: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
            """
            να|part|να|to (subjunctive)|subj|el:part:na
            θα|part_fut|θα|will / would|fut|el:part:tha
            ας|part|ας|let’s / may|subj|el:part:na
            δεν|part|δεν|not (indicative)|neg|el:part:neg
            δε|part|δεν|not (indicative)|neg|el:part:neg
            μην|part|μην|not / don’t (subj.)|neg|el:part:neg
            μη|part|μην|not / don’t (subj.)|neg|el:part:neg
            όχι|part|όχι|no / not|neg|el:part:neg
            ναι|part|ναι|yes||el:pos:adv
            ή|conj|ή|or|coord|el:conj:core
            και|conj|και|and / also|coord|el:conj:core
            αλλά|conj|αλλά|but|coord|el:conj:core
            όμως|conj|όμως|however / though|coord|el:conj:core
            ότι|conj_sub|ότι|that (factual)|comp|el:conj:core
            ό,τι|pron|ό,τι|whatever / anything|rel|el:pron:strong
            πως|conj_sub|πως|that|comp|el:conj:core
            πώς|adv|πώς|how?|interrog|el:pos:adv
            που|pron|που|who / which / that|rel|el:pron:strong
            πού|adv|πού|where?|interrog|el:pos:adv
            πότε|adv|πότε|when?|interrog|el:pos:adv
            ποτέ|adv|ποτέ|never / ever|time|el:pos:adv
            όταν|conj_sub|όταν|when|temp|el:conj:core
            αν|conj_sub|αν|if / whether|cond|el:conj:core
            επειδή|conj_sub|επειδή|because / since|caus|el:conj:core
            γιατί|conj_sub|γιατί|why? / because|caus/q|el:conj:core
            ώστε|conj_sub|ώστε|so that|res|el:conj:core
            πριν|conj_sub|πριν|before|temp|el:conj:core
            ένας|det|ένας|a / one (m.nom)|m|el:art:indef
            έναν|det|ένας|a / one (m.acc)|m.acc|el:art:indef
            μία|det|ένας|a / one (f.)|f|el:art:indef
            μια|det|ένας|a / one (f.)|f|el:art:indef
            μιας|det|ένας|of a (f.gen)|f.gen|el:art:indef
            ένα|det|ένας|a / one (n.)|n|el:art:indef
            από|prep|από|from / by / than|+acc|el:prep:core
            για|prep|για|for / about|+acc|el:prep:core
            χωρίς|prep|χωρίς|without|+acc|el:prep:core
            μέχρι|prep|μέχρι|until / up to|+acc|el:prep:core
            μετά|adv|μετά|after / afterward||el:prep:core
            μαζί|adv|μαζί|together / with||el:prep:core
            κοντά|adv|κοντά|near / close||el:pos:adv
            εγώ|pron|εγώ|I (emphatic)|1sg|el:pron:strong
            εμένα|pron|εγώ|me (emphatic)|1sg.obl|el:pron:strong
            εσύ|pron|εσύ|you (emphatic)|2sg|el:pron:strong
            εσένα|pron|εσύ|you (emphatic)|2sg.obl|el:pron:strong
            εμείς|pron|εμείς|we|1pl|el:pron:strong
            εσείς|pron|εσείς|you (pl./polite)|2pl|el:pron:strong
            αυτός|pron|αυτός|this / he|m|el:pron:strong
            αυτή|pron|αυτός|this / she|f|el:pron:strong
            αυτό|pron|αυτός|this / it|n|el:pron:strong
            αυτοί|pron|αυτός|these / they (m.)|m.pl|el:pron:strong
            αυτές|pron|αυτός|these / they (f.)|f.pl|el:pron:strong
            αυτά|pron|αυτός|these / they (n.)|n.pl|el:pron:strong
            τι|pron|τι|what?|interrog|el:pron:strong
            ποιος|pron|ποιος|who? / which?|m|el:pron:strong
            τίποτα|pron|τίποτα|nothing / you’re welcome|indef|el:pron:strong
            όλα|pron|όλος|all / everything|n.pl|el:pron:strong
            κάθε|det|κάθε|every / each|inv|el:art:indef
            κανένα|det|κανένας|no / any (n.)|n|el:art:indef
            πολύ|adv|πολύ|very / much||el:pos:adv
            πιο|adv|πιο|more (comp.)|cmp|el:pos:adj
            τώρα|adv|τώρα|now||el:pos:adv
            σήμερα|adv|σήμερα|today||el:pos:adv
            αύριο|adv|αύριο|tomorrow||el:pos:adv
            χθες|adv|χθες|yesterday||el:pos:adv
            εδώ|adv|εδώ|here||el:pos:adv
            εκεί|adv|εκεί|there||el:pos:adv
            ήδη|adv|ήδη|already||el:pos:adv
            ακόμα|adv|ακόμα|still / yet||el:pos:adv
            ρε|part|ρε|hey / dude (colloq.)|voc|el:case:VOC
            """
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], gloss: $0[3], subpos: $0[4], cardId: $0[5])) }
    )

    private static let elSingleLat: [Character: String] = [
        "α": "a", "ά": "á", "β": "v", "γ": "g", "δ": "d", "ε": "e", "έ": "é",
        "ζ": "z", "η": "i", "ή": "í", "θ": "th", "ι": "i", "ί": "í", "ϊ": "ï",
        "ΐ": "ḯ", "κ": "k", "λ": "l", "μ": "m", "ν": "n", "ξ": "ks", "ο": "o",
        "ό": "ó", "π": "p", "ρ": "r", "σ": "s", "ς": "s", "τ": "t", "υ": "y",
        "ύ": "ý", "ϋ": "ÿ", "ΰ": "ÿ́", "φ": "f", "χ": "ch", "ψ": "ps", "ω": "o", "ώ": "ó"
    ]
    private static let voicelessEl: Set<Character> = Set("κπτχφθσςξψ")
    private static let mpassEndings: [String] = [
        "ομαι", "εσαι", "εται", "όμαστε", "εστε", "ονται",
        "άμαι", "άσαι", "άται", "θηκα", "τηκα", "θηκε", "τηκε", "θώ", "τώ"
    ]
    private static let fixedDigraphs: [String: String] = [
        "ου": "ou", "ού": "oú", "αι": "ai", "αί": "aí", "ει": "ei", "εί": "eí",
        "οι": "oi", "οί": "oí", "γγ": "ng", "τσ": "ts", "τζ": "tz"
    ]

    static func foldEl(_ s: String) -> String {
        let t = s.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "ʼ", with: "'")
            .replacingOccurrences(of: "᾿", with: "'")
        let out = V2GrammarPackHelper.stripNonSpacingMarks(t)
        return (out.count >= 2 && out.hasSuffix("σ")) ? String(out.dropLast(1)) + "ς" : out
    }

    static func translitEl(_ s: String) -> String {
        let src = s.precomposedStringWithCanonicalMapping
            .replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "᾿", with: "'")
        let srcChars = Array(src)
        let lowChars = srcChars.map { String($0).lowercased().first ?? $0 }
        let n = srcChars.count
        var out = ""
        out.reserveCapacity(n + 8)
        var i = 0
        while i < n {
            let isCap = srcChars[i].isUppercase
            let pair = i + 1 < n ? String([lowChars[i], lowChars[i + 1]]) : ""
            if pair.count == 2, let piece = matchDigraph(pair, idx: i, n: n, lowChars: lowChars) {
                out.append(isCap ? V2GrammarPackHelper.capitalizeFirst(piece) : piece)
                i += 2
            } else {
                let ch = elSingleLat[lowChars[i]] ?? String(srcChars[i])
                out.append(isCap ? V2GrammarPackHelper.capitalizeFirst(ch) : ch)
                i += 1
            }
        }
        return out
    }

    private static func matchDigraph(_ pair: String, idx: Int, n: Int, lowChars: [Character]) -> String? {
        if let fixed = fixedDigraphs[pair] { return fixed }
        switch pair {
        case "αυ", "αύ", "ευ", "εύ": return decodeAvEvDigraph(pair, idx: idx, n: n, lowChars: lowChars)
        case "μπ": return idx == 0 ? "b" : "mp"
        case "ντ": return idx == 0 ? "d" : "nt"
        case "γκ": return idx == 0 ? "g" : "gk"
        default: return nil
        }
    }

    private static func decodeAvEvDigraph(_ pair: String, idx: Int, n: Int, lowChars: [Character]) -> String {
        let isAlpha = pair.first == "α" || pair.first == "ά"
        let accented = pair.contains("ά") || pair.contains("έ") || pair.contains("ύ")
        let v = isAlpha ? (accented ? "á" : "a") : (accented ? "é" : "e")
        let nxt = idx + 2 < n ? foldEl(String(lowChars[idx + 2])) : ""
        let cons = (idx + 2 == n || (nxt.first.map { voicelessEl.contains($0) } ?? false)) ? "f" : "v"
        return v + cons
    }

    static func humanElFeats(_ feats: String, surfLow: String = "") -> FeatsResult {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        for c in ["NOM", "GEN", "ACC", "VOC"] where parts.contains(c) {
            f["case"] = c.lowercased()
            cards.append("el:case:\(c)")
            break
        }
        if parts.contains("PASS") || (parts.contains("V") && mpassEndings.contains { surfLow.hasSuffix($0) }) {
            f["voice"] = "mpass"
            cards.append("el:voice:MPASS")
        }
        if parts.contains("PFV") {
            f["asp"] = "pfv"
            cards.append("el:asp:PFV")
        } else if parts.contains("IPFV") {
            f["asp"] = "impf"
            cards.append("el:asp:IPFV")
        }
        applyMoodTensePerson(parts: parts, f: &f, cards: &cards)
        let perNum = f["per"] != nil ? "\(f["per"] ?? "")\(f["num"] ?? "")" : (f["num"] ?? "")
        let lbl = [
            f["case"] ?? "", f["gen"] ?? "", perNum, f["tense"] ?? "",
            f["asp"] ?? "", f["voice"] ?? "", f["mood"] ?? ""
        ].filter { !$0.isEmpty }.joined(separator: " ")
        return FeatsResult(features: f, cardIds: cards, label: lbl)
    }

    private static func applyMoodTensePerson(
        parts: Set<String>, f: inout [String: String], cards: inout [String]
    ) {
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("el:mood:IMP")
        } else if parts.contains("SBJV") {
            f["mood"] = "subj"
        }
        if parts.contains("PST") {
            f["tense"] = "past"
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
        } else if parts.contains("PRS") {
            f["tense"] = parts.contains("PFV") ? "dep.nonpast" : "pres"
        }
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

    static func detectConstructions(tokens: [UniversalToken], wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        if let b = detectNaSubjunctive(wToks) { out.append(b) }
        if let b = detectThaFuture(wToks) { out.append(b) }
        if tokens.contains(where: { $0.kind == "punct" && ($0.raw == ";" || $0.raw == ";") }) {
            out.append(
                ClauseBracket(
                    type: "greek_question_mark", shortLabel: "; = ?",
                    label: "Greek question mark (;)", surface: ";",
                    explanation:
                        "In Modern Greek typography, “;” (ερωτηματικό) is the standard question mark (while raised dot “·” acts as semicolon)."
                )
            )
        }
        if wToks.count >= 2 {
            for i in 0..<(wToks.count - 1)
            where wToks[i].primary?.pos == "noun" && wToks[i + 1].primary?.subpos == "poss. enclitic" {
                out.append(
                    ClauseBracket(
                        type: "postnominal_possessive", shortLabel: "N+μου",
                        label: "Post-nominal possessive (\(wToks[i].raw) \(wToks[i + 1].raw))",
                        surface: "\(wToks[i].raw) \(wToks[i + 1].raw)",
                        explanation:
                            "Unstressed genitive clitic “\(wToks[i + 1].raw)” stands AFTER the definite noun “\(wToks[i].raw)” to express possession."
                    )
                )
                break
            }
        }
        return out
    }

    private static func detectNaSubjunctive(_ wToks: [UniversalToken]) -> ClauseBracket? {
        for i in wToks.indices {
            let nf = foldEl(wToks[i].raw)
            guard nf == "να" || nf == "ν'" else { continue }
            let endIdx = min(i + 5, wToks.count)
            guard i + 1 < endIdx,
                let vIdx = ((i + 1)..<endIdx).first(where: {
                    let p = wToks[$0].primary?.pos
                    return p == "verb" || p == "aux"
                })
            else { continue }
            let vT = wToks[vIdx]
            let asp = vT.primary?.features["asp"] ?? ""
            let aspNote =
                asp == "pfv"
                ? "perfective stem (single bounded action)"
                : "imperfective stem (ongoing/habitual action)"
            let surf = vIdx != i + 1 ? "\(wToks[i].raw) … \(vT.raw)" : "\(wToks[i].raw) \(vT.raw)"
            return ClauseBracket(
                type: "na_subjunctive",
                shortLabel: "να+\(asp.isEmpty ? "subj" : asp)",
                label: "Subjunctive να + \(vT.raw) (\(V2GrammarPackHelper.beforeFirst(" ", in: aspNote)))",
                surface: surf,
                explanation:
                    "Replaces English infinitive (“to…”): pairs “να” with inflected “\(vT.raw)” using the \(aspNote)."
            )
        }
        return nil
    }

    private static func detectThaFuture(_ wToks: [UniversalToken]) -> ClauseBracket? {
        for i in wToks.indices {
            let nf = foldEl(wToks[i].raw)
            guard nf == "θα" || nf == "θ'" else { continue }
            let endIdx = min(i + 5, wToks.count)
            guard i + 1 < endIdx,
                let vIdx = ((i + 1)..<endIdx).first(where: {
                    let p = wToks[$0].primary?.pos
                    return p == "verb" || p == "aux"
                })
            else { continue }
            let vT = wToks[vIdx]
            let vf = vT.primary?.features ?? [:]
            let isCond = vf["tense"] == "past"
            let isPfv = vf["asp"] == "pfv"
            let kindLbl =
                isCond
                ? "Conditional (“would”)" : (isPfv ? "Bounded future (θα + PFV)" : "Continuous future (θα + IPFV)")
            let surf = vIdx != i + 1 ? "\(wToks[i].raw) … \(vT.raw)" : "\(wToks[i].raw) \(vT.raw)"
            let meaning =
                isCond
                ? "hypothetical/polite “would”"
                : (isPfv ? "a single completed future event" : "an ongoing or repeated future action")
            return ClauseBracket(
                type: isCond ? "tha_conditional" : "tha_future",
                shortLabel: isCond ? "θα+cond" : (isPfv ? "θα+pfv" : "θα+impf"),
                label: "\(kindLbl): \(wToks[i].raw) \(vT.raw)",
                surface: surf,
                explanation: "Particle “θα” + “\(vT.raw)” expresses \(meaning)."
            )
        }
        return nil
    }
}
