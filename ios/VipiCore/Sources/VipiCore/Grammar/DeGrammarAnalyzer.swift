import Foundation

final class DeGrammarAnalyzer {
    private let store: GrammarV2PackStore

    private static let tokenRegex = try! NSRegularExpression(
        pattern: #"[A-Za-zÄÖÜäöüß'’]+|[.,!?;:()\[\]"“”„‚—–\-…]+|\s+|."#
    )
    private static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”„‚—–\-…]+$"#)
    private static let wordRegex = try! NSRegularExpression(pattern: #"^[A-Za-zÄÖÜäöüß'’]+$"#)
    private static let pronSuffixRegex = try! NSRegularExpression(pattern: #"\s+pronoun\)$"#)

    private static let glossFix: [String: String] = [
        "ich": "I", "du": "you", "dich": "you (acc.)", "dir": "to you", "mich": "me (acc.)", "mir": "to me"
    ]
    private static let coreProns: Set<String> = [
        "ich", "du", "er", "sie", "es", "wir", "ihr", "man", "mir", "mich", "dir", "dich", "ihm", "ihn", "uns", "euch",
        "ihnen"
    ]
    private static let closedPos: Set<String> = ["prep", "conj", "det", "pron", "adv", "intj", "verb"]
    private static let contr: [String: (prep: String, art: String, gloss: String, cardId: String)] = [
        "im": ("in", "dem", "in the (dat.)", "de:contr:im"),
        "am": ("an", "dem", "at/on the (dat.)", "de:contr:am"),
        "zum": ("zu", "dem", "to the (dat. m/n)", "de:contr:zum"),
        "zur": ("zu", "der", "to the (dat. f)", "de:contr:zur"),
        "ins": ("in", "das", "into the (acc. n)", "de:contr:ins"),
        "vom": ("von", "dem", "from the (dat.)", "de:contr:vom"),
        "beim": ("bei", "dem", "at/while (dat.)", "de:contr:beim"),
        "ans": ("an", "das", "to the (acc. n)", ""),
        "aufs": ("auf", "das", "onto the (acc. n)", ""),
        "fürs": ("für", "das", "for the (acc. n)", "")
    ]
    private static let articles: [String: (gloss: String, role: String)] = [
        "der": ("the", "m.nom / f.dat / f.gen"), "die": ("the", "f.nom/acc / pl"), "das": ("the", "n.nom/acc"),
        "den": ("the", "m.acc / pl.dat"), "dem": ("the", "m/n.dat"), "des": ("of the", "m/n.gen"),
        "ein": ("a/an", "m/n.nom"), "eine": ("a/an", "f.nom/acc"), "einen": ("a/an", "m.acc"),
        "einem": ("a/an", "m/n.dat"), "einer": ("a/an", "f.dat/gen"), "eines": ("of a", "m/n.gen")
    ]
    private static let funcOverride: [String: [String]] = [
        "ich": ["pron", "ich", "I", ""], "mich": ["pron", "ich", "me (acc.)", "acc"],
        "mir": ["pron", "ich", "to me", "dat"],
        "du": ["pron", "du", "you", ""], "dich": ["pron", "du", "you (acc.)", "acc"],
        "dir": ["pron", "du", "to you", "dat"],
        "er": ["pron", "er", "he", "m"], "ihn": ["pron", "er", "him (acc.)", "m.acc"],
        "ihm": ["pron", "er", "to him", "m/n.dat"],
        "sie": ["pron", "sie", "she / they", ""], "es": ["pron", "es", "it", "n"],
        "wir": ["pron", "wir", "we", ""], "uns": ["pron", "wir", "us", "acc/dat"],
        "ihr": ["pron", "ihr", "you all / her", ""], "euch": ["pron", "ihr", "you all", "acc/dat"],
        "ihnen": ["pron", "sie", "to them", "dat"],
        "mein": ["det", "mein", "my", ""], "meine": ["det", "mein", "my", "f/pl"],
        "meinen": ["det", "mein", "my", "m.acc/pl.dat"],
        "meiner": ["det", "mein", "my", "f.dat/gen"], "meinem": ["det", "mein", "my", "m/n.dat"],
        "dein": ["det", "dein", "your", ""], "deine": ["det", "dein", "your", "f/pl"],
        "deinen": ["det", "dein", "your", "m.acc/pl.dat"],
        "sein": ["det", "sein", "his / be", ""], "seine": ["det", "sein", "his", "f/pl"],
        "seinen": ["det", "sein", "his", "m.acc/pl.dat"],
        "seiner": ["det", "sein", "his", "f.dat/gen"], "seinem": ["det", "sein", "his", "m/n.dat"],
        "seines": ["det", "sein", "his", "m/n.gen"],
        "ihre": ["det", "ihr", "her / their", "f/pl"], "ihren": ["det", "ihr", "her / their", "m.acc/pl.dat"],
        "ihrer": ["det", "ihr", "her / their", "f.dat/gen"], "ihrem": ["det", "ihr", "her / their", "m/n.dat"],
        "ihres": ["det", "ihr", "her / their", "m/n.gen"],
        "unser": ["det", "unser", "our", ""], "unsere": ["det", "unser", "our", "f/pl"],
        "unseren": ["det", "unser", "our", "m.acc/pl.dat"], "unserer": ["det", "unser", "our", "f.dat/gen"],
        "kein": ["det", "kein", "no / none", ""], "keine": ["det", "kein", "no / none", "f/pl"],
        "keinen": ["det", "kein", "no / none", "m.acc/pl.dat"],
        "keiner": ["det", "kein", "no / none", "f.dat/gen"], "keinem": ["det", "kein", "no / none", "m/n.dat"],
        "dieser": ["det", "dieser", "this", "m.nom"], "diese": ["det", "dieser", "this / these", "f/pl"],
        "dieses": ["det", "dieser", "this", "n/gen"],
        "diesen": ["det", "dieser", "this / these", "m.acc/pl.dat"], "diesem": ["det", "dieser", "this", "m/n.dat"],
        "jeder": ["det", "jeder", "every", "m.nom"], "jede": ["det", "jeder", "every", "f/pl"],
        "jedes": ["det", "jeder", "every", "n"],
        "jeden": ["det", "jeder", "every", "m.acc"], "jedem": ["det", "jeder", "every", "m/n.dat"],
        "alle": ["det", "all", "all", "pl"], "allen": ["det", "all", "all", "pl.dat"],
        "aller": ["det", "all", "of all", "gen"], "alles": ["pron", "all", "everything", "n"],
        "viel": ["det", "viel", "much / a lot", ""], "viele": ["det", "viel", "many", "pl"],
        "vielen": ["det", "viel", "many", "pl.dat"], "vieler": ["det", "viel", "many", "gen"],
        "andere": ["adj", "ander", "other", "f/pl"], "anderen": ["adj", "ander", "other", "dat/pl"],
        "anderer": ["adj", "ander", "other", "m/gen"],
        "einige": ["det", "einig", "some", "pl"], "einigen": ["det", "einig", "some", "pl.dat"],
        "letzte": ["adj", "letzt", "last / final", "f/pl"], "letzten": ["adj", "letzt", "last / final", "m.acc/dat/pl"],
        "letzter": ["adj", "letzt", "last", "m.nom"], "letztes": ["adj", "letzt", "last", "n"],
        "letztem": ["adj", "letzt", "last", "dat"],
        "ist": ["aux", "sein", "is", "3s pres"], "bin": ["aux", "sein", "am", "1s pres"],
        "bist": ["aux", "sein", "are", "2s pres"],
        "sind": ["aux", "sein", "are", "pl pres"], "seid": ["aux", "sein", "are", "2p pres"],
        "war": ["aux", "sein", "was", "1/3s past"],
        "waren": ["aux", "sein", "were", "pl past"], "warst": ["aux", "sein", "were", "2s past"],
        "gewesen": ["aux", "sein", "been", "ptcp"],
        "hat": ["aux", "haben", "has", "3s pres"], "habe": ["aux", "haben", "have", "1s pres"],
        "hast": ["aux", "haben", "have", "2s pres"],
        "haben": ["aux", "haben", "have", "inf/pl"], "hatte": ["aux", "haben", "had", "1/3s past"],
        "hatten": ["aux", "haben", "had", "pl past"], "gehabt": ["aux", "haben", "had", "ptcp"],
        "wird": ["aux", "werden", "will / becomes", "3s pres"], "werden": ["aux", "werden", "will / become", "inf/pl"],
        "wurde": ["aux", "werden", "became / was", "1/3s past"], "wurden": ["aux", "werden", "were", "pl past"],
        "worden": ["aux", "werden", "been (pass.)", "ptcp"], "geworden": ["aux", "werden", "become", "ptcp"],
        "kann": ["aux", "können", "can", "1/3s pres"], "können": ["aux", "können", "can", "inf/pl"],
        "konnte": ["aux", "können", "could", "1/3s past"], "konnten": ["aux", "können", "could", "pl past"],
        "muss": ["aux", "müssen", "must", "1/3s pres"], "müssen": ["aux", "müssen", "must", "inf/pl"],
        "musste": ["aux", "müssen", "had to", "1/3s past"],
        "will": ["aux", "wollen", "wants", "1/3s pres"], "wollen": ["aux", "wollen", "want", "inf/pl"],
        "wollte": ["aux", "wollen", "wanted", "1/3s past"],
        "soll": ["aux", "sollen", "should", "1/3s pres"], "sollen": ["aux", "sollen", "should", "inf/pl"],
        "sollte": ["aux", "sollen", "should", "1/3s subj"],
        "oder": ["conj", "oder", "or", ""], "und": ["conj", "und", "and", ""], "aber": ["conj", "aber", "but", ""],
        "nicht": ["part", "nicht", "not", ""], "zu": ["prep", "zu", "to / at", ""],
        "wie": ["conj_sub", "wie", "how / as / like", ""],
        "dass": ["conj_sub", "dass", "that", ""], "als": ["conj_sub", "als", "when / as / than", ""],
        "indem": ["conj_sub", "indem", "by ~ing", ""],
        "nachdem": ["conj_sub", "nachdem", "after", ""], "wenn": ["conj_sub", "wenn", "if / when", ""],
        "weil": ["conj_sub", "weil", "because", ""],
        "obwohl": ["conj_sub", "obwohl", "although", ""], "bevor": ["conj_sub", "bevor", "before", ""],
        "ob": ["conj_sub", "ob", "whether", ""],
        "gesehen": ["verb", "sehen", "seen", "ptcp"], "usa": ["propn", "USA", "USA", "abbr."],
        "ungefähr": ["adv", "ungefähr", "approximately", ""],
        "wahrscheinlich": ["adv", "wahrscheinlich", "probably", ""],
        "natürlich": ["adv", "natürlich", "of course", ""], "angeblich": ["adv", "angeblich", "allegedly", ""]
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
                    let norm = v.lowercased()
                    var notes: [String] = []
                    if let rm = store.registerMarkers[norm.replacingOccurrences(of: "’", with: "")] {
                        flags.append(
                            UniversalRegisterFlag(
                                surface: v, variety: rm.variety, localForm: rm.localForm, stdEquiv: rm.stdEquiv,
                                note: rm.note))
                        notes.append(rm.note)
                    }
                    let prevNS = tokens.last { $0.kind != "other" }
                    let sentStart =
                        prevNS == nil
                        || (prevNS?.kind == "punct" && [".", "!", "?", "„", "\""].contains(prevNS?.raw ?? ""))
                    let entry = analyzeWord(raw: v, norm: norm, isSentStart: sentStart)
                    tokens.append(
                        UniversalToken(
                            kind: "word", raw: v, startUtf16: st, endUtf16: en, resolved: entry != nil,
                            chatNotes: notes, primary: entry))
                } else {
                    tokens.append(UniversalToken(kind: "other", raw: v, startUtf16: st, endUtf16: en))
                }
            }
        }

        let joined =
            " "
            + tokens.filter { $0.kind == "word" }.map {
                $0.raw.lowercased()
                    .replacingOccurrences(of: "ü", with: "u")
                    .replacingOccurrences(of: "ä", with: "a")
                    .replacingOccurrences(of: "ö", with: "o")
                    .replacingOccurrences(of: "’", with: "'")
            }.joined(separator: " ") + " "
        let phrases = store.phrases
            .filter { joined.contains(" \($0.patternNorm) ") }
            .map {
                UniversalPhrase(
                    phraseId: $0.phraseId, displayForm: $0.displayForm, meaning: $0.meaning, explanation: $0.explanation
                )
            }
        let constrs = detectConstructions(tokens)
        return UniversalMessage(
            lang: "de", isRtl: false, input: text,
            registerStatus: flags.isEmpty ? "standard" : "chat_slang_detected",
            registerFlags: flags, phrases: phrases, constructions: constrs,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens),
            tokens: tokens
        )
    }

    private func detectConstructions(_ tokens: [UniversalToken]) -> [ClauseBracket] {
        var clauses: [[Int]] = [[]]
        for (idx, t) in tokens.enumerated() {
            if t.kind == "punct" && [".", "!", "?", ";"].contains(t.raw) {
                if !clauses[clauses.count - 1].isEmpty { clauses.append([]) }
            } else if t.kind == "word" {
                clauses[clauses.count - 1].append(idx)
            }
        }
        var cs: [ClauseBracket] = []
        for cl in clauses where cl.count >= 2 {
            let lastIdx = cl[cl.count - 1]
            let tail = tokens[lastIdx].raw.lowercased()
            let initSlice = cl.dropLast()
            if store.sepPrefixes.contains(tail),
                let verbIdx = initSlice.first(where: { idx in
                    guard let p = tokens[idx].primary, p.pos == "verb" else { return false }
                    return !deLex(tail + p.lemma.lowercased()).isEmpty
                })
            {
                let base = tokens[verbIdx].primary?.lemma ?? ""
                cs.append(
                    ClauseBracket(
                        type: "separable_verb", shortLabel: "\(tail)…",
                        label: "Separable verb (\(tail)\(base))",
                        surface: "\(tokens[verbIdx].raw) … \(tokens[lastIdx].raw)",
                        explanation: "“\(tail)” jumped to the end from \(tail)\(base).",
                        startIdx: verbIdx, endIdx: lastIdx
                    ))
            }
            if let auxIdx = initSlice.first(where: {
                tokens[$0].primary?.lemma == "haben" || tokens[$0].primary?.lemma == "sein"
            }) {
                let lastLow = tokens[lastIdx].raw.lowercased()
                let isPtcp =
                    tokens[lastIdx].primary?.features["form"] == "ptcp"
                    || (lastLow.count >= 5 && lastLow.hasPrefix("ge")
                        && (lastLow.hasSuffix("en") || lastLow.hasSuffix("t")))
                if isPtcp {
                    cs.append(
                        ClauseBracket(
                            type: "perfekt", shortLabel: "Perfekt", label: "Spoken past (Perfekt)",
                            surface: "\(tokens[auxIdx].raw) … \(tokens[lastIdx].raw)",
                            explanation: "haben/sein in slot 2 + participle at clause end.",
                            startIdx: auxIdx, endIdx: lastIdx
                        ))
                }
            }
        }
        return cs
    }

    private func deLex(_ norm: String) -> [GrammarLexRow] {
        store.queryLex(
            "SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes FROM lexicon WHERE surf_norm = ? ORDER BY freq_rank ASC LIMIT 8",
            bindings: [norm],
            cacheKey: "de:\(norm)"
        )
    }

    private func deFeats(_ feats: String) -> ([String: String], [String], String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        if parts.contains("NFIN") { return (["form": "inf"], ["de:form:NFIN"], "infinitive") }
        if parts.contains("V.PTCP") { return (["form": "ptcp"], ["de:form:PTCP"], "participle") }
        var f: [String: String] = [:]
        var cs: [String] = []
        for c in ["NOM", "ACC", "DAT", "GEN"] where parts.contains(c) {
            f["case"] = c.lowercased()
            cs.append("de:case:\(c)")
            break
        }
        if parts.contains("SBJV") {
            f["mood"] = "subj"
            cs.append("de:mood:SBJV")
        }
        if parts.contains("PST") {
            f["tense"] = "past"
            cs.append("de:tense:PST")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cs.append("de:tense:PRS")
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
        let lbl = [f["case"], f["gen"], pNum, f["tense"], f["mood"]].compactMap { $0 }.joined(separator: " ")
        return (f, cs, lbl)
    }

    private func analyzeWord(raw: String, norm: String, isSentStart: Bool) -> UniversalEntry? {
        let capNoun = raw.count > 1 && (raw.first?.isUppercase ?? false) && !isSentStart
        if let ov = Self.funcOverride[norm], !(norm == "sein" && capNoun) {
            let op = ov[0], olem = ov[1], ogl = ov[2], osub = ov[3]
            let exc = (op == "det" || op == "pron") ? ["de:four_cases"] : []
            let fd: [String: String] = osub == "ptcp" ? ["form": "ptcp"] : (osub.isEmpty ? [:] : ["role": osub])
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: ogl, senses: ["\(ogl) (\(olem))"],
                lemma: olem, pos: op, subpos: osub, morphemes: [MorphemePiece(form: raw, gloss: ogl, role: op)],
                features: fd, paradigm: [:], chars: [], extraNote: "", cards: [],
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: op == "aux" ? "verb" : op, cards: [], concepts: store.concepts, extra: exc)
            )
        }
        if let c = Self.contr[norm] {
            let cl = c.cardId.isEmpty ? [] : [store.cards[c.cardId]].compactMap { $0 }
            let short = c.gloss.components(separatedBy: " (").first ?? c.gloss
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: short,
                senses: ["contraction of \(c.prep) + \(c.art) (\(c.gloss))"],
                lemma: "\(c.prep) + \(c.art)", pos: "contraction", subpos: "",
                morphemes: [
                    MorphemePiece(form: c.prep, gloss: c.prep, role: "prep"),
                    MorphemePiece(form: c.art, gloss: "the", role: "det")
                ],
                features: ["case": (c.art == "dem" || c.art == "der") ? "dat" : "acc"], paradigm: [:], chars: [],
                extraNote: "\(c.prep) + \(c.art)", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "prep", cards: cl, concepts: store.concepts, extra: ["core:clitic", "de:four_cases"])
            )
        }
        if let art = Self.articles[norm] {
            let cid: String
            switch norm {
            case "der", "die", "das": cid = "de:case:NOM"
            case "den", "einen": cid = "de:case:ACC"
            case "dem", "einem": cid = "de:case:DAT"
            case "des", "eines": cid = "de:case:GEN"
            default: cid = ""
            }
            let cl = cid.isEmpty ? [] : [store.cards[cid]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: art.gloss, senses: ["\(art.gloss) — \(art.role)"],
                lemma: norm.hasPrefix("d") ? "der" : "ein", pos: "det", subpos: art.role,
                morphemes: [MorphemePiece(form: raw, gloss: "\(art.gloss) (\(art.role))", role: "det")],
                features: ["role": art.role], paradigm: [:], chars: [],
                extraNote: "German article shifts by gender, number, and case.", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "det", cards: cl, concepts: store.concepts, extra: ["de:four_cases"])
            )
        }
        return resolveLexOrInflOrCompound(raw: raw, norm: norm, capNoun: capNoun, isSentStart: isSentStart)
    }

    private func resolveLexOrInflOrCompound(raw: String, norm: String, capNoun: Bool, isSentStart: Bool)
        -> UniversalEntry?
    {
        let lex = bestDeLex(norm: norm, capNoun: capNoun)
        let infl = bestDeInfl(norm: norm, capNoun: capNoun)
        if let infl, lex == nil || (infl.pos == "verb" && !Self.closedPos.contains(lex?.pos ?? "")) {
            return makeDeInflectedEntry(raw: raw, infl: infl)
        }
        if let lex {
            return makeDeLexicalEntry(raw: raw, norm: norm, lex: lex, infl: infl)
        }
        return tryCompoundOrSuffix(raw: raw, norm: norm, capNoun: capNoun, isSentStart: isSentStart)
    }

    private func bestDeLex(norm: String, capNoun: Bool) -> GrammarLexRow? {
        deLex(norm).sorted { a, b in
            let rA = (
                (a.pos == "pron" && Self.coreProns.contains(norm)) ? 0 : 1,
                ((capNoun && a.pos == "noun") || (!capNoun && a.pos != "noun")) ? 0 : 1, a.freqRank
            )
            let rB = (
                (b.pos == "pron" && Self.coreProns.contains(norm)) ? 0 : 1,
                ((capNoun && b.pos == "noun") || (!capNoun && b.pos != "noun")) ? 0 : 1, b.freqRank
            )
            return rA < rB
        }.first
    }

    private func bestDeInfl(norm: String, capNoun: Bool) -> GrammarInflRow? {
        store.queryInfl(norm).sorted { a, b in
            let rA = (
                ((a.pos == "noun") == capNoun) ? 0 : 1, a.pos == "verb" ? 0 : 1,
                (a.features.contains("IND") || a.features.contains("NFIN")) ? 0 : 1
            )
            let rB = (
                ((b.pos == "noun") == capNoun) ? 0 : 1, b.pos == "verb" ? 0 : 1,
                (b.features.contains("IND") || b.features.contains("NFIN")) ? 0 : 1
            )
            return rA < rB
        }.first
    }

    private func makeDeInflectedEntry(raw: String, infl: GrammarInflRow) -> UniversalEntry {
        let base = deLex(infl.lemma.lowercased()).first { $0.pos == infl.pos } ?? deLex(infl.lemma.lowercased()).first
        let (fd, fcs, flbl) = deFeats(infl.features)
        let cl = fcs.compactMap { store.cards[$0] }
        let g = base?.shortGloss ?? infl.lemma
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: g,
            senses: base.map { GrammarTextHelpers.splitPipe($0.senses) } ?? [infl.lemma],
            lemma: infl.lemma, pos: infl.pos, subpos: flbl,
            morphemes: [MorphemePiece(form: raw, gloss: flbl.isEmpty ? g : "\(g) (\(flbl))", role: infl.pos)],
            features: fd, paradigm: [:], chars: [], extraNote: base?.preferredNote ?? "", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: infl.pos, cards: cl, concepts: store.concepts, extra: fd["case"] != nil ? ["de:four_cases"] : []),
            wiktUsageNotes: base?.usageNotes ?? "", wiktEtymology: base?.etymo ?? ""
        )
    }

    private func makeDeLexicalEntry(raw: String, norm: String, lex: GrammarLexRow, infl: GrammarInflRow?)
        -> UniversalEntry
    {
        var fOut: [String: String] = ["m", "f", "n"].contains(lex.subpos) ? ["gen": lex.subpos] : [:]
        var lbl = lex.subpos
        var cl: [UniversalCard] = []
        if lex.pos == "verb", let infl, infl.pos == "verb" {
            let (d, fcs, fl) = deFeats(infl.features)
            fOut = d
            lbl = fl
            cl = fcs.compactMap { store.cards[$0] }
        }
        let pl = GrammarTextHelpers.jsonString(GrammarTextHelpers.jsonDict(lex.extraJson), key: "pl")
        let stripped = Self.pronSuffixRegex.stringByReplacingMatches(
            in: lex.shortGloss, range: NSRange(location: 0, length: (lex.shortGloss as NSString).length),
            withTemplate: ""
        ).trimmingCharacters(in: .whitespaces)
        let cleanShort = Self.glossFix[norm] ?? stripped
        let subpos = [lbl.isEmpty ? nil : lbl, pl.isEmpty ? nil : "pl. \(pl)"].compactMap { $0 }.joined(separator: " ")
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: cleanShort, senses: GrammarTextHelpers.splitPipe(lex.senses),
            lemma: lex.lemma, pos: lex.pos, subpos: subpos,
            morphemes: [MorphemePiece(form: raw, gloss: cleanShort, role: lex.pos)],
            features: fOut, paradigm: [:], chars: [], extraNote: lex.preferredNote, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: lex.pos, cards: cl, concepts: store.concepts,
                extra: (lex.pos == "noun" && !lex.subpos.isEmpty) ? ["de:four_cases"] : []),
            wiktUsageNotes: lex.usageNotes, wiktEtymology: lex.etymo
        )
    }

    private func tryCompoundOrSuffix(raw: String, norm: String, capNoun: Bool, isSentStart: Bool) -> UniversalEntry? {
        if let pieces = splitCompound(norm), let head = pieces.last?.1 {
            let morphs = pieces.enumerated().map { i, item -> MorphemePiece in
                let form = (i == 0 && capNoun) ? item.0.prefix(1).uppercased() + item.0.dropFirst() : item.0
                return MorphemePiece(form: form, gloss: item.1.shortGloss, role: item.1.pos)
            }
            var feats = ["compound": "yes"]
            if ["m", "f", "n"].contains(head.subpos) { feats["gen"] = head.subpos }
            let short = String("\(pieces[0].1.shortGloss) \(head.shortGloss)".prefix(18))
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: short, senses: pieces.map { "\($0.0): \($0.1.shortGloss)" },
                lemma: raw, pos: "noun", subpos: head.subpos.isEmpty ? "compound" : "compound (\(head.subpos))",
                morphemes: morphs, features: feats, paradigm: [:], chars: [],
                extraNote: "Compound: \(pieces.map(\.0).joined(separator: " + "))", cards: [],
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "noun", cards: [], concepts: store.concepts, extra: ["de:compound_noun"])
            )
        }
        guard norm.count >= 5 else { return nil }
        let fbs: [(String, Set<String>)] = [
            ("en", ["noun", "adj", "verb"]), ("er", ["adj", "noun"]), ("es", ["adj", "noun"]),
            ("em", ["adj"]), ("e", ["noun", "adj"]), ("n", ["noun"]), ("s", ["noun"])
        ]
        for (suf, want) in fbs where norm.hasSuffix(suf) && norm.count - suf.count >= 3 {
            let st = String(norm.dropLast(suf.count))
            guard let b = deLex(st).first(where: { want.contains($0.pos) && $0.freqRank < 90_000 }) else { continue }
            if b.pos == "noun" && (raw.first?.isLowercase ?? false) && !isSentStart { continue }
            return UniversalEntry(
                surface: raw, reading: "", shortGloss: b.shortGloss, senses: GrammarTextHelpers.splitPipe(b.senses),
                lemma: b.lemma, pos: b.pos, subpos: "-\(suf)",
                morphemes: [
                    MorphemePiece(form: st, gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: suf, gloss: "infl.", role: "suffix")
                ],
                features: ["m", "f", "n"].contains(b.subpos) ? ["gen": b.subpos] : [:], paradigm: [:], chars: [],
                extraNote: "Inflected form of \(b.lemma) (-\(suf)).", cards: [],
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: b.pos, cards: [], concepts: store.concepts, extra: ["de:four_cases"])
            )
        }
        return nil
    }

    private func splitCompound(_ norm: String) -> [(String, GrammarLexRow)]? {
        let chars = Array(norm)
        let n = chars.count
        guard (7...34).contains(n) else { return nil }
        var dpScore = Array(repeating: -1e9, count: n + 1)
        var dpPrev = Array(repeating: -1, count: n + 1)
        var dpSub = Array<String?>(repeating: nil, count: n + 1)
        var dpRow = Array<GrammarLexRow?>(repeating: nil, count: n + 1)
        dpScore[0] = 0.0
        for i in 0..<n where dpScore[i] > -1e8 && n - i >= 3 {
            for length in stride(from: min(16, n - i), through: 3, by: -1) {
                let sub = String(chars[i..<(i + length)])
                guard
                    let top = deLex(sub).first(where: {
                        ["noun", "adj", "verb"].contains($0.pos) && $0.freqRank < 90_000
                    })
                else { continue }
                let sc = Double(length * length) * 1.4 + (top.pos == "noun" ? 1.5 : 0.0)
                if dpScore[i] + sc > dpScore[i + length] {
                    dpScore[i + length] = dpScore[i] + sc
                    dpPrev[i + length] = i
                    dpSub[i + length] = sub
                    dpRow[i + length] = top
                }
                for lk in ["en", "es", "s", "n"] {
                    let end = i + length + lk.count
                    if end < n && String(chars[(i + length)..<end]) == lk && dpScore[i] + sc - 0.5 > dpScore[end] {
                        dpScore[end] = dpScore[i] + sc - 0.5
                        dpPrev[end] = i
                        dpSub[end] = sub
                        dpRow[end] = top
                    }
                }
            }
        }
        guard dpScore[n] > -1e8 else { return nil }
        var out: [(String, GrammarLexRow)] = []
        var cur = n
        while cur > 0 {
            let p = dpPrev[cur]
            guard p >= 0, let s = dpSub[cur], let r = dpRow[cur] else { return nil }
            out.append((s, r))
            cur = p
        }
        out.reverse()
        return (2...5).contains(out.count) ? out : nil
    }
}
