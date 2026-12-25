import Foundation

final class RuGrammarAnalyzer {
    private let store: GrammarV2PackStore

    private static let tokenRegex = try! NSRegularExpression(
        pattern: #"[А-Яа-яЁё\u0301]+|[.,!?;:()\[\]"“”«»—–\-…]+|\s+|."#
    )
    private static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”«»—–\-…]+$"#)
    private static let wordRegex = try! NSRegularExpression(pattern: #"^[А-Яа-яЁё\u0301]+$"#)

    private static let glossFix: [String: String] = [
        "в": "in / into", "во": "in / into", "на": "on / to", "с": "with / from", "со": "with / from",
        "у": "by / at", "из": "from", "от": "from", "до": "until", "без": "without",
        "для": "for", "к": "to", "по": "by / along", "о": "about", "об": "about", "я": "I"
    ]
    private static let prepCases: [String: String] = [
        "у": "genitive", "из": "genitive", "от": "genitive", "до": "genitive", "без": "genitive",
        "для": "genitive", "к": "dative", "по": "dative", "с": "instrumental", "о": "prepositional",
        "об": "prepositional", "в": "prep (loc.) / acc (dir.)", "на": "prep (loc.) / acc (dir.)"
    ]
    private static let ruLat: [Character: String] = [
        "а": "a", "б": "b", "в": "v", "г": "g", "д": "d", "е": "e", "ё": "yo", "ж": "zh", "з": "z",
        "и": "i", "й": "y", "к": "k", "л": "l", "м": "m", "н": "n", "о": "o", "п": "p", "р": "r",
        "с": "s", "т": "t", "у": "u", "ф": "f", "х": "kh", "ц": "ts", "ч": "ch", "ш": "sh",
        "щ": "shch", "ъ": "", "ы": "y", "ь": "'", "э": "e", "ю": "yu", "я": "ya"
    ]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "part", "intj", "verb"]
    private static let funcOverride: [String: [String]] = [
        "сша": ["propn", "США", "United States", "abbr."], "его": ["det", "он", "his / him", "gen/acc"],
        "ее": ["det", "она", "her / hers", "gen/acc"], "их": ["det", "они", "their / them", "gen/acc"],
        "людей": ["noun", "человек", "people (gen/acc pl)", "gen/acc pl"],
        "людям": ["noun", "человек", "to people (dat pl)", "dat pl"],
        "людьми": ["noun", "человек", "by people (ins pl)", "ins pl"],
        "людях": ["noun", "человек", "people (prep pl)", "prep pl"],
        "больше": ["adv", "много", "more / bigger", "comp"], "меньше": ["adv", "мало", "less / smaller", "comp"],
        "это": ["pron", "этот", "this / it", "n"], "этой": ["det", "этот", "this (f.)", "f.gen/dat/ins/prep"],
        "этого": ["det", "этот", "this (m/n.)", "m/n.gen/acc"], "эту": ["det", "этот", "this (f.acc)", "f.acc"],
        "эти": ["det", "этот", "these", "pl"], "этих": ["det", "этот", "these (gen/prep)", "pl.gen/prep"],
        "этим": ["det", "этот", "this/these", "ins/dat"], "который": ["det", "который", "which / who", "m"],
        "которая": ["det", "который", "which / who (f.)", "f"], "которое": ["det", "который", "which (n.)", "n"],
        "которые": ["det", "который", "which / who (pl.)", "pl"],
        "которого": ["det", "который", "which (gen/acc)", "m/n.gen/acc"],
        "которой": ["det", "который", "which (f.)", "f.gen/dat/ins/prep"],
        "которую": ["det", "который", "which (f.acc)", "f.acc"],
        "которых": ["det", "который", "which (pl.gen/prep)", "pl.gen/prep"],
        "которым": ["det", "который", "which (ins/dat)", "ins/dat"],
        "был": ["aux", "быть", "was (m.)", "m past"], "была": ["aux", "быть", "was (f.)", "f past"],
        "было": ["aux", "быть", "was (n.)", "n past"], "были": ["aux", "быть", "were (pl.)", "pl past"],
        "быть": ["aux", "быть", "to be", "inf"], "будет": ["aux", "быть", "will be", "3s fut"],
        "будут": ["aux", "быть", "will be (pl.)", "3p fut"], "что": ["conj_sub", "что", "that / what", ""],
        "как": ["conj_sub", "как", "how / as / like", ""], "чтобы": ["conj_sub", "чтобы", "in order to", ""],
        "чем": ["conj_sub", "чем", "than / what", ""], "когда": ["conj_sub", "когда", "when", ""],
        "если": ["conj_sub", "если", "if", ""], "хотя": ["conj_sub", "хотя", "although", ""],
        "только": ["part", "только", "only", "part"], "однако": ["conj", "однако", "however", ""],
        "где": ["adv", "где", "where", ""], "уже": ["adv", "уже", "already", ""],
        "так": ["adv", "так", "so / thus", ""],
        "свои": ["det", "свой", "one’s own (pl.)", "pl"], "своих": ["det", "свой", "one’s own", "pl.gen/prep"],
        "свою": ["det", "свой", "one’s own (f.acc)", "f.acc"],
        "своей": ["det", "свой", "one’s own (f.)", "f.gen/dat/ins/prep"],
        "своего": ["det", "свой", "one’s own (m/n)", "m/n.gen/acc"], "г": ["noun", "год", "year (abbr.)", "abbr."],
        "гг": ["noun", "год", "years (abbr.)", "abbr."], "м": ["noun", "метр", "meter (abbr.)", "abbr."],
        "удалось": ["verb", "удаться", "succeeded (refl.)", "past n"],
        "совпадают": ["verb", "совпадать", "match / coincide", "3p pres"],
        "же": ["part", "же", "(emphasis)", "part"], "ни": ["part", "ни", "neither / not even", "part"],
        "ли": ["part", "ли", "whether / Q", "part"], "бы": ["aux", "бы", "would (cond.)", "aux"]
    ]
    private static let adjEndings: [(String, String)] = [
        ("ого", "gen/acc m/n"), ("его", "gen/acc m/n"), ("ому", "dat m/n"), ("ему", "dat m/n"),
        ("ыми", "ins pl"), ("ими", "ins pl"), ("ую", "acc f"), ("юю", "acc f"),
        ("ой", "gen/dat/ins/prep f"), ("ей", "gen/dat/ins/prep f"), ("ых", "gen/prep pl"), ("их", "gen/prep pl"),
        ("ым", "ins/dat"), ("им", "ins/dat"), ("ые", "pl"), ("ие", "pl"), ("ое", "n"), ("ее", "n"), ("ая", "f"),
        ("яя", "f")
    ]
    private static let nounEndReplacements: [Character: [String]] = [
        "е": ["а", "я", "ь", "й", ""], "и": ["ия", "ь", "а", "я", "й"],
        "у": ["", "о", "а"], "ю": ["ь", "я", "й"],
        "ы": ["а", ""], "а": ["", "о"], "я": ["ь", "й"]
    ]

    init(store: GrammarV2PackStore) {
        self.store = store
    }

    func explain(_ text: String) -> UniversalMessage {
        var tokens: [UniversalToken] = []
        var flags: [UniversalRegisterFlag] = []

        for (prot, seg, base) in GrammarTextHelpers.splitProtected(text) {
            if prot {
                tokens.append(
                    UniversalToken(
                        kind: "protected", raw: seg, startUtf16: base, endUtf16: base + (seg as NSString).length))
                continue
            }
            for (v, rel) in GrammarTextHelpers.utf16Substrings(seg, regex: Self.tokenRegex) {
                if GrammarTextHelpers.isBlank(v) { continue }
                let st = base + rel
                let en = st + (v as NSString).length
                if GrammarTextHelpers.matchesEntire(v, regex: Self.punctRegex) {
                    tokens.append(UniversalToken(kind: "punct", raw: v, startUtf16: st, endUtf16: en))
                } else if GrammarTextHelpers.matchesEntire(v, regex: Self.wordRegex) {
                    let norm = Self.foldRu(v)
                    var notes: [String] = []
                    if let rm = store.registerMarkers[norm] {
                        flags.append(
                            UniversalRegisterFlag(
                                surface: v, variety: rm.variety, localForm: rm.localForm, stdEquiv: rm.stdEquiv,
                                note: rm.note))
                        notes.append(rm.note)
                    }
                    let entry = analyzeWord(raw: v, norm: norm)
                    tokens.append(
                        UniversalToken(
                            kind: "word", raw: v, startUtf16: st, endUtf16: en, resolved: entry != nil,
                            chatNotes: notes, primary: entry))
                } else {
                    tokens.append(UniversalToken(kind: "other", raw: v, startUtf16: st, endUtf16: en))
                }
            }
        }

        let wtIdx = tokens.enumerated().compactMap { $0.element.kind == "word" ? $0.offset : nil }
        let joined = " " + wtIdx.map { Self.foldRu(tokens[$0].raw) }.joined(separator: " ") + " "
        let phrases = store.phrases
            .filter { joined.contains(" \($0.patternNorm) ") }
            .map {
                UniversalPhrase(
                    phraseId: $0.phraseId, displayForm: $0.displayForm, meaning: $0.meaning, explanation: $0.explanation
                )
            }
        var cs: [ClauseBracket] = []
        if wtIdx.count >= 2 {
            for i in 0..<(wtIdx.count - 1) {
                let w1 = Self.foldRu(tokens[wtIdx[i]].raw)
                if let cName = Self.prepCases[w1] {
                    cs.append(
                        ClauseBracket(
                            type: "prep_case", shortLabel: "+\(cName.prefix(4))",
                            label: "Preposition \(tokens[wtIdx[i]].raw) + \(cName)",
                            surface: "\(tokens[wtIdx[i]].raw) \(tokens[wtIdx[i + 1]].raw)",
                            explanation: "“\(tokens[wtIdx[i]].raw)” governs \(cName) case.",
                            startIdx: wtIdx[i], endIdx: wtIdx[i + 1]
                        ))
                    break
                }
            }
        }
        return UniversalMessage(
            lang: "ru", isRtl: false, input: text,
            registerStatus: flags.isEmpty ? "standard" : "chat_slang_detected",
            registerFlags: flags, phrases: phrases, constructions: cs,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens),
            tokens: tokens
        )
    }

    /// Strips combining acute stress accent (`U+0301`) at scalar level because Swift Foundation's
    /// `String.replacingOccurrences` evaluates grapheme clusters and fails to remove combining marks
    /// attached to Cyrillic vowels (e.g. `за́мок`, `замо́к`).
    private static func stripStressAccent(_ s: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(s.unicodeScalars.count)
        for sc in s.unicodeScalars where sc != "\u{0301}" {
            out.append(sc)
        }
        return String(out).precomposedStringWithCanonicalMapping
    }

    static func foldRu(_ s: String) -> String {
        stripStressAccent(s)
            .replacingOccurrences(of: "ё", with: "е")
            .replacingOccurrences(of: "Ё", with: "Е")
            .lowercased()
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func translitRu(_ s: String) -> String {
        var out = ""
        for ch in stripStressAccent(s) {
            let lower = Character(ch.lowercased())
            out.append(ruLat[lower] ?? String(ch))
        }
        return out
    }

    private func ruLex(_ norm: String) -> [GrammarLexRow] {
        store.queryLex(
            """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY CASE WHEN short_gloss LIKE 'The name of%' THEN 2 ELSE 0 END,
              CASE WHEN pos IN ('pron','prep','conj','part','det') AND freq_rank <= 500 THEN 0 ELSE 1 END,
              freq_rank ASC LIMIT 8
            """,
            bindings: [norm],
            cacheKey: "ru:\(norm)"
        )
    }

    private func ruFeats(_ feats: String, aspect: String) -> ([String: String], [String], String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cs: [String] = []
        if parts.contains("NFIN") {
            cs.append("ru:form:NFIN")
            if aspect == "pfv" { cs.append("ru:asp:PFV") } else if aspect == "impf" { cs.append("ru:asp:IPFV") }
            f["form"] = "inf"
            if !aspect.isEmpty { f["asp"] = aspect }
            return (f, cs, "inf. \(aspect)".trimmingCharacters(in: .whitespaces))
        }
        for c in ["NOM", "GEN", "DAT", "ACC", "INS", "ESS"] where parts.contains(c) {
            f["case"] = c == "ESS" ? "prep" : c.lowercased()
            cs.append("ru:case:\(c)")
            break
        }
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cs.append("ru:mood:IMP")
        }
        if parts.contains("PST") {
            f["tense"] = "past"
            cs.append("ru:tense:PST")
        } else if parts.contains("FUT") || (parts.contains("PRS") && aspect == "pfv") {
            f["tense"] = "fut"
            cs.append("ru:tense:FUT")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cs.append("ru:tense:PRS")
        }
        if aspect == "pfv" {
            f["asp"] = "pfv"
            cs.append("ru:asp:PFV")
        } else if aspect == "impf" {
            f["asp"] = "impf"
            cs.append("ru:asp:IPFV")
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
        let pNum = f["per"].map { "\($0)\(f["num"] ?? "")" } ?? f["num"]
        let lbl = [f["case"], f["gen"], pNum, f["tense"], f["asp"]].compactMap { $0 }.joined(separator: " ")
        return (f, cs, lbl)
    }

    private func analyzeWord(raw: String, norm: String) -> UniversalEntry? {
        if let ov = Self.funcOverride[norm] { return buildOverrideEntry(raw: raw, ov: ov) }
        let lex = ruLex(norm).first
        let infl = bestRuInfl(norm)
        if let infl, lex == nil || (infl.pos == "verb" && !Self.closedPos.contains(lex?.pos ?? "")) {
            return buildInflectedEntry(raw: raw, infl: infl)
        }
        if let lex { return buildLexEntry(raw: raw, norm: norm, lex: lex, infl: infl) }
        return tryFallback(raw: raw, norm: norm)
    }

    private func buildOverrideEntry(raw: String, ov: [String]) -> UniversalEntry {
        let rp = ov[0], rlem = ov[1], rgl = ov[2], rsub = ov[3]
        let cl: [UniversalCard] =
            rsub.contains("past")
            ? [store.cards["ru:tense:PST"]].compactMap { $0 }
            : (rsub.contains("fut") ? [store.cards["ru:tense:FUT"]].compactMap { $0 } : [])
        return UniversalEntry(
            surface: raw, reading: Self.translitRu(raw), shortGloss: rgl, senses: ["\(rgl) (\(rlem))"],
            lemma: rlem, pos: rp, subpos: rsub, morphemes: [MorphemePiece(form: raw, gloss: rgl, role: rp)],
            features: rsub.isEmpty ? [:] : ["role": rsub], paradigm: [:], chars: [], extraNote: "", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: rp == "aux" ? "verb" : rp, cards: cl, concepts: store.concepts)
        )
    }

    private func bestRuInfl(_ norm: String) -> GrammarInflRow? {
        store.queryInfl(norm).sorted { a, b in
            let rA = (a.pos == "verb" ? 0 : 1, (a.features.contains("NOM") || a.features.contains("ACC")) ? 0 : 1)
            let rB = (b.pos == "verb" ? 0 : 1, (b.features.contains("NOM") || b.features.contains("ACC")) ? 0 : 1)
            return rA < rB
        }.first
    }

    private func buildInflectedEntry(raw: String, infl: GrammarInflRow) -> UniversalEntry {
        let base = ruLex(Self.foldRu(infl.lemma)).first { $0.pos == infl.pos } ?? ruLex(Self.foldRu(infl.lemma)).first
        let ex = GrammarTextHelpers.jsonDict(base?.extraJson ?? "")
        let asp = GrammarTextHelpers.jsonString(ex, key: "asp")
        let (fd, fcs, flbl) = ruFeats(infl.features, aspect: asp)
        let cl = fcs.compactMap { store.cards[$0] }
        let g = base?.shortGloss ?? infl.lemma
        let stress = GrammarTextHelpers.jsonString(ex, key: "stress")
        let extra = fd["case"] != nil ? ["ru:six_cases"] : (asp.isEmpty ? [] : ["ru:aspect_pairs"])
        return UniversalEntry(
            surface: raw, reading: Self.translitRu(raw), shortGloss: g,
            senses: base.map { GrammarTextHelpers.splitPipe($0.senses) } ?? [infl.lemma],
            lemma: stress.isEmpty ? infl.lemma : stress, pos: infl.pos, subpos: flbl,
            morphemes: [MorphemePiece(form: raw, gloss: flbl.isEmpty ? g : "\(g) (\(flbl))", role: infl.pos)],
            features: fd, paradigm: [:], chars: [], extraNote: base?.preferredNote ?? "", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: infl.pos, cards: cl, concepts: store.concepts, extra: extra),
            wiktUsageNotes: base?.usageNotes ?? "", wiktEtymology: base?.etymo ?? ""
        )
    }

    private func buildLexEntry(raw: String, norm: String, lex: GrammarLexRow, infl: GrammarInflRow?) -> UniversalEntry {
        let ex = GrammarTextHelpers.jsonDict(lex.extraJson)
        let gen = GrammarTextHelpers.jsonString(ex, key: "gen")
        let asp = GrammarTextHelpers.jsonString(ex, key: "asp")
        var fd: [String: String] = [:]
        if !gen.isEmpty { fd["gen"] = gen }
        if !asp.isEmpty { fd["asp"] = asp }
        var cl = asp.isEmpty ? [] : [store.cards[asp == "pfv" ? "ru:asp:PFV" : "ru:asp:IPFV"]].compactMap { $0 }
        var lbl = lex.subpos
        if lex.pos == "verb", let infl {
            let (d, fcs, fl) = ruFeats(infl.features, aspect: asp)
            fd = d
            lbl = fl
            cl = fcs.compactMap { store.cards[$0] }
        } else if let pCase = Self.prepCases[norm] {
            lbl = "+\(pCase)"
        }
        let cleaned =
            lex.shortGloss.hasPrefix("[")
            ? String(lex.shortGloss.dropFirst().split(separator: "]").first.map(String.init)?.prefix(14) ?? "")
            : lex.shortGloss
        let cleanRu = Self.glossFix[norm] ?? cleaned
        let stress = GrammarTextHelpers.jsonString(ex, key: "stress")
        let extra = lex.pos == "noun" ? ["ru:six_cases"] : (asp.isEmpty ? [] : ["ru:aspect_pairs"])
        return UniversalEntry(
            surface: raw, reading: lex.reading.isEmpty ? Self.translitRu(raw) : lex.reading,
            shortGloss: cleanRu, senses: GrammarTextHelpers.splitPipe(lex.senses),
            lemma: stress.isEmpty ? lex.lemma : stress, pos: lex.pos, subpos: lbl,
            morphemes: [MorphemePiece(form: raw, gloss: cleanRu, role: lex.pos)],
            features: fd, paradigm: [:], chars: [], extraNote: lex.preferredNote, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: lex.pos, cards: cl, concepts: store.concepts, extra: extra),
            wiktUsageNotes: lex.usageNotes, wiktEtymology: lex.etymo
        )
    }

    private func tryFallback(raw: String, norm: String) -> UniversalEntry? {
        if norm.count >= 5 && (norm.hasSuffix("ся") || norm.hasSuffix("сь")) {
            let baseR = String(norm.dropLast(2))
            let tail = String(norm.suffix(2))
            if let rInfl = store.queryInfl(baseR).first(where: { $0.pos == "verb" }) {
                let b = ruLex(Self.foldRu(rInfl.lemma)).first
                let g = b?.shortGloss ?? rInfl.lemma
                return UniversalEntry(
                    surface: raw, reading: Self.translitRu(raw), shortGloss: g,
                    senses: b.map { GrammarTextHelpers.splitPipe($0.senses) } ?? [rInfl.lemma],
                    lemma: "\(rInfl.lemma)ся", pos: "verb", subpos: "refl.",
                    morphemes: [
                        MorphemePiece(form: baseR, gloss: g, role: "verb"),
                        MorphemePiece(form: tail, gloss: "self/pass.", role: "suffix")
                    ],
                    features: ["refl": "yes"], paradigm: [:], chars: [],
                    extraNote: "Reflexive/passive verb (-\(tail)).",
                    cards: [],
                    conceptIds: GrammarTextHelpers.collectConcepts(
                        pos: "verb", cards: [], concepts: store.concepts, extra: ["core:reflexive"])
                )
            }
            if let b = ruLex(baseR).first(where: { $0.pos == "verb" }) {
                return UniversalEntry(
                    surface: raw, reading: Self.translitRu(raw), shortGloss: b.shortGloss,
                    senses: GrammarTextHelpers.splitPipe(b.senses), lemma: "\(b.lemma)ся", pos: "verb", subpos: "refl.",
                    morphemes: [
                        MorphemePiece(form: baseR, gloss: b.shortGloss, role: "verb"),
                        MorphemePiece(form: tail, gloss: "self/pass.", role: "suffix")
                    ],
                    features: ["refl": "yes"], paradigm: [:], chars: [],
                    extraNote: "Reflexive/passive verb (-\(tail)).",
                    cards: [],
                    conceptIds: GrammarTextHelpers.collectConcepts(
                        pos: "verb", cards: [], concepts: store.concepts, extra: ["core:reflexive"])
                )
            }
        }
        if norm.count >= 5 {
            for (aend, lbl) in Self.adjEndings where norm.hasSuffix(aend) {
                let stem = String(norm.dropLast(aend.count))
                for nom in ["ый", "ий", "ой"] {
                    guard let b = ruLex(stem + nom).first(where: { $0.pos == "adj" }) else { continue }
                    return UniversalEntry(
                        surface: raw, reading: Self.translitRu(raw), shortGloss: b.shortGloss,
                        senses: GrammarTextHelpers.splitPipe(b.senses), lemma: b.lemma, pos: "adj", subpos: lbl,
                        morphemes: [
                            MorphemePiece(form: stem, gloss: b.shortGloss, role: "adj"),
                            MorphemePiece(form: aend, gloss: lbl, role: "suffix")
                        ],
                        features: ["case": lbl], paradigm: [:], chars: [],
                        extraNote: "Adjective form of \(b.lemma) (\(lbl)).",
                        cards: [],
                        conceptIds: GrammarTextHelpers.collectConcepts(
                            pos: "adj", cards: [], concepts: store.concepts, extra: ["ru:six_cases"])
                    )
                }
            }
        }
        guard norm.count >= 4, let end = norm.last, let reps = Self.nounEndReplacements[end] else { return nil }
        for rep in reps {
            let stem =
                (end == "и" && rep == "ия" && norm.hasSuffix("ии"))
                ? String(norm.dropLast()) + "я"
                : String(norm.dropLast()) + rep
            guard let b = ruLex(stem).first(where: { $0.pos == "noun" || $0.pos == "propn" }) else { continue }
            let cLbl =
                end == "е" ? "prep/dat" : (end == "и" ? "gen/prep" : ((end == "у" || end == "ю") ? "dat" : "gen/pl"))
            let cl = [store.cards[end == "е" ? "ru:case:ESS" : "ru:case:GEN"]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: Self.translitRu(raw), shortGloss: b.shortGloss,
                senses: GrammarTextHelpers.splitPipe(b.senses), lemma: b.lemma, pos: b.pos, subpos: cLbl,
                morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (\(cLbl))", role: b.pos)],
                features: ["case": cLbl], paradigm: [:], chars: [], extraNote: "Case form of \(b.lemma) (\(cLbl)).",
                cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: b.pos, cards: cl, concepts: store.concepts, extra: ["ru:six_cases"])
            )
        }
        return nil
    }
}
