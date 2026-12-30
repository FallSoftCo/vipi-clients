import Foundation

final class EsGrammarAnalyzer {
    private let store: GrammarV2PackStore

    private static let tokenRegex = try! NSRegularExpression(
        pattern: #"[A-Za-zÁÉÍÓÚÜÑáéíóúüñ'’]+|[¿¡.,!?;:()\[\]"“”«»—–\-…]+|\s+|."#
    )
    private static let punctRegex = try! NSRegularExpression(
        pattern: #"^[¿¡.,!?;:()\[\]"“”«»—–\-…]+$"#
    )
    private static let wordRegex = try! NSRegularExpression(
        pattern: #"^[A-Za-zÁÉÍÓÚÜÑáéíóúüñ'’]+$"#
    )

    private static let cliticGloss: [String: String] = [
        "me": "me/to me", "te": "you/to you", "se": "self/to him",
        "lo": "it/him", "la": "it/her", "le": "to him/her",
        "nos": "us/to us", "os": "you all", "los": "them (m.)",
        "las": "them (f.)", "les": "to them"
    ]
    private static let participleAux: Set<String> = [
        "he", "has", "ha", "hemos", "han", "habia", "habian",
        "fue", "fueron", "es", "son", "esta", "estan", "ser", "sido"
    ]
    private static let determiners: Set<String> = [
        "el", "la", "los", "las", "un", "una", "unos", "unas",
        "al", "del", "mi", "tu", "su", "este", "esta", "ese", "esa"
    ]
    private static let closedPos: Set<String> = [
        "prep", "conj", "det", "pron", "adv", "verb", "intj", "part"
    ]
    private static let substanceNounDefaults: Set<String> = [
        "cafe", "plata", "naranja", "violeta"
    ]
    private static let sentenceBoundaryChars: Set<Character> = [
        ".", "?", "!", "¿", "¡", ";", ":"
    ]
    private static let subConjWords: Set<String> = [
        "que", "como", "si", "mientras", "aunque", "porque"
    ]

    init(store: GrammarV2PackStore) {
        self.store = store
    }

    func explain(_ text: String) -> UniversalMessage {
        var tokens: [UniversalToken] = []
        var flags: [UniversalRegisterFlag] = []
        var prevWord = ""
        var prevPos = ""

        for (isProt, seg, basePos) in GrammarTextHelpers.splitProtected(text) {
            if isProt {
                tokens.append(
                    UniversalToken(
                        kind: "protected", raw: seg,
                        startUtf16: basePos, endUtf16: basePos + (seg as NSString).length
                    ))
                continue
            }
            for (v, relStart) in GrammarTextHelpers.utf16Substrings(seg, regex: Self.tokenRegex) {
                if GrammarTextHelpers.isBlank(v) { continue }
                let st = basePos + relStart
                let en = st + (v as NSString).length
                if GrammarTextHelpers.matchesEntire(v, regex: Self.punctRegex) {
                    tokens.append(UniversalToken(kind: "punct", raw: v, startUtf16: st, endUtf16: en))
                    if v.contains(where: { Self.sentenceBoundaryChars.contains($0) }) {
                        prevWord = ""
                        prevPos = ""
                    }
                } else if GrammarTextHelpers.matchesEntire(v, regex: Self.wordRegex) {
                    let norm = Self.foldEs(v)
                    var notes: [String] = []
                    if let rm = store.registerMarkers[norm] {
                        flags.append(
                            UniversalRegisterFlag(
                                surface: v, variety: rm.variety, localForm: rm.localForm,
                                stdEquiv: rm.stdEquiv, note: rm.note
                            ))
                        notes.append(rm.note)
                    }
                    let entry = analyzeWord(raw: v, norm: norm, prevNorm: prevWord, prevPos: prevPos)
                    tokens.append(
                        UniversalToken(
                            kind: "word", raw: v, startUtf16: st, endUtf16: en,
                            resolved: entry != nil, chatNotes: notes, primary: entry
                        ))
                    prevWord = norm
                    prevPos = entry?.pos ?? ""
                } else {
                    tokens.append(UniversalToken(kind: "other", raw: v, startUtf16: st, endUtf16: en))
                }
            }
        }

        let wordIndices = tokens.enumerated().compactMap { $0.element.kind == "word" ? $0.offset : nil }
        let joined = " " + wordIndices.map { Self.foldEs(tokens[$0].raw) }.joined(separator: " ") + " "
        let phrases = store.phrases
            .filter { joined.contains(" \($0.patternNorm) ") }
            .map {
                UniversalPhrase(
                    phraseId: $0.phraseId, displayForm: $0.displayForm, meaning: $0.meaning, explanation: $0.explanation
                )
            }
        let constrs = detectConstructions(tokens: tokens, wordIndices: wordIndices, joined: joined)
        return UniversalMessage(
            lang: "es", isRtl: false, input: text,
            registerStatus: flags.isEmpty ? "standard" : "chat_slang_detected",
            registerFlags: flags, phrases: phrases, constructions: constrs,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens),
            tokens: tokens
        )
    }

    static func foldEs(_ value: String) -> String {
        var out = ""
        for ch in value.lowercased().trimmingCharacters(in: .whitespacesAndNewlines) {
            if ch == "ñ" {
                out.append("ñ")
                continue
            }
            let decomposed = String(ch).decomposedStringWithCanonicalMapping
            for scalar in decomposed.unicodeScalars where scalar.properties.generalCategory != .nonspacingMark {
                out.unicodeScalars.append(scalar)
            }
        }
        return out
    }

    private func detectConstructions(
        tokens: [UniversalToken], wordIndices: [Int], joined: String
    ) -> [ClauseBracket] {
        var constrs: [ClauseBracket] = []
        if let trig = store.subjTriggers.first(where: { joined.contains(" \($0) ") }) {
            let tFirst = trig.split(separator: " ").first.map(String.init) ?? trig
            let sIdx = wordIndices.first { Self.foldEs(tokens[$0].raw) == tFirst } ?? -1
            let subjIdx = wordIndices.first { $0 > sIdx && tokens[$0].primary?.features["mood"] == "subj" } ?? -1
            let surf = subjIdx >= 0 ? "\(trig) … \(tokens[subjIdx].raw)" : trig
            constrs.append(
                ClauseBracket(
                    type: "subjunctive_trigger", shortLabel: "subj",
                    label: "Subjunctive trigger (\(trig))", surface: surf,
                    explanation: "“\(trig)” pushes the following verb into the subjunctive mood.",
                    startIdx: sIdx, endIdx: subjIdx
                ))
        }
        guard wordIndices.count >= 2 else { return constrs }
        for i in 0..<(wordIndices.count - 1) {
            let ti1 = wordIndices[i], ti2 = wordIndices[i + 1]
            guard let p1 = tokens[ti1].primary, let p2 = tokens[ti2].primary else { continue }
            if p1.lemma == "estar" && p2.subpos == "gerund" {
                constrs.append(
                    ClauseBracket(
                        type: "progressive", shortLabel: "prog", label: "Ongoing action",
                        surface: "\(tokens[ti1].raw) \(tokens[ti2].raw)",
                        explanation: "estar + gerund marks an ongoing action right now.",
                        startIdx: ti1, endIdx: ti2
                    ))
            } else if Self.foldEs(tokens[ti1].raw) == "a" && p2.pos == "propn" {
                constrs.append(
                    ClauseBracket(
                        type: "personal_a", shortLabel: "pers. a", label: "Personal a",
                        surface: "\(tokens[ti1].raw) \(tokens[ti2].raw)",
                        explanation: "Required before a specific person who is the direct object.",
                        startIdx: ti1, endIdx: ti2
                    ))
            }
        }
        return constrs
    }

    private func esLex(_ norm: String) -> [GrammarLexRow] {
        store.queryLex(
            """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY CASE WHEN short_gloss LIKE 'The name of%' THEN 2 ELSE 0 END,
              CASE WHEN pos IN ('prep','det','pron','conj','part') AND freq_rank <= 500 THEN 0 ELSE 1 END,
              is_colloquial ASC, freq_rank ASC LIMIT 6
            """,
            bindings: [norm],
            cacheKey: "es:\(norm)"
        )
    }

    private func esParadigm(_ lemma: String) -> [String: String] {
        var out: [String: String] = [:]
        let targets: [(String, String)] = [
            ("1s pres", "V;IND;PRS;1;SG"), ("2s pres", "V;IND;PRS;2;SG"),
            ("1s pret", "V;IND;PST;PFV;1;SG"), ("1s impf", "V;IND;PST;IPFV;1;SG"),
            ("1s sbjv", "V;SBJV;PRS;1;SG"), ("gerund", "V;V.CVB;PRS"),
            ("part.", "V;V.PTCP;PST;MASC;SG")
        ]
        store.db.forEachRow(
            "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb'",
            bindings: [lemma]
        ) { stmt in
            let s = GrammarSQLiteConnection.columnText(stmt, 0)
            let f = GrammarSQLiteConnection.columnText(stmt, 1)
            for (k, want) in targets where out[k] == nil && f == want { out[k] = s }
        }
        return out
    }

    private func humanFeats(_ feats: String) -> ([String: String], [String], String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        if parts.contains("NFIN") { return (["form": "inf"], ["es:form:NFIN"], "infinitive") }
        if parts.contains("V.CVB") { return (["form": "gerund"], ["es:form:CVB"], "gerund") }
        if parts.contains("V.PTCP") { return ([:], ["es:form:PTCP"], "participle") }
        var f: [String: String] = [:]
        var cs: [String] = []
        if parts.contains("SBJV") {
            f["mood"] = "subj"
            cs.append("es:mood:SBJV")
        } else if parts.contains("IMP") {
            f["mood"] = "imp"
            cs.append("es:mood:IMP")
        } else if parts.contains("COND") {
            f["mood"] = "cond"
            cs.append("es:mood:COND")
        } else if parts.contains("IND") {
            f["mood"] = "ind"
            cs.append("es:mood:IND")
        }
        if parts.contains("PST") && parts.contains("PFV") {
            f["tense"] = "pret"
            cs.append("es:tense:PST_PFV")
        } else if parts.contains("PST") && parts.contains("IPFV") {
            f["tense"] = "impf"
            cs.append("es:tense:PST_IPFV")
        } else if parts.contains("PRS") {
            f["tense"] = "pres"
            cs.append("es:tense:PRS")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cs.append("es:tense:FUT")
        }
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if parts.contains("FEM") { f["gen"] = "f" } else if parts.contains("MASC") { f["gen"] = "m" }
        let lbl = [f["per"].map { "\($0)\(f["num"] ?? "")" }, f["tense"], f["mood"]].compactMap { $0 }.joined(
            separator: " ")
        return (f, cs, lbl)
    }

    private struct EsFunctionWord {
        let lemma: String
        let pos: String
        let shortGloss: String
        let sense: String
    }

    private static func functionWordOverride(for rawLower: String) -> EsFunctionWord? {
        pronounOrArticleOverride(for: rawLower) ?? connectorOrParticleOverride(for: rawLower)
    }

    private static func pronounOrArticleOverride(for rawLower: String) -> EsFunctionWord? {
        switch rawLower {
        case "te":
            EsFunctionWord(
                lemma: "te", pos: "pron", shortGloss: "you (object)",
                sense: "to you, for you, you (object or reflexive pronoun of tú)")
        case "me":
            EsFunctionWord(
                lemma: "yo", pos: "pron", shortGloss: "me (object)",
                sense: "me, to me, myself (object or reflexive pronoun of yo)")
        case "se":
            EsFunctionWord(
                lemma: "se", pos: "pron", shortGloss: "self / oneself",
                sense: "reflexive, reciprocal, passive, or indirect-object pronoun")
        case "le":
            EsFunctionWord(
                lemma: "él", pos: "pron", shortGloss: "to him / her",
                sense: "to him, to her, to you (formal indirect-object pronoun)")
        case "lo":
            EsFunctionWord(
                lemma: "él", pos: "pron", shortGloss: "it / him",
                sense: "it, him, you (formal m. direct-object pronoun)")
        case "nos":
            EsFunctionWord(
                lemma: "nosotros", pos: "pron", shortGloss: "us (object)",
                sense: "us, to us, ourselves (object or reflexive pronoun of nosotros)")
        case "os":
            EsFunctionWord(
                lemma: "vosotros", pos: "pron", shortGloss: "you all (obj.)",
                sense: "you all, to you all (object pronoun of vosotros)")
        case "él":
            EsFunctionWord(
                lemma: "él", pos: "pron", shortGloss: "he / him",
                sense: "he, him (third-person singular masculine pronoun)")
        case "el":
            EsFunctionWord(
                lemma: "el", pos: "det", shortGloss: "the (m.)",
                sense: "the (masculine singular definite article)")
        case "la":
            EsFunctionWord(
                lemma: "el", pos: "det", shortGloss: "the (f.)",
                sense: "the (feminine singular definite article; also her/it object pronoun)")
        case "las":
            EsFunctionWord(
                lemma: "el", pos: "det", shortGloss: "the (f. pl.)",
                sense: "the (feminine plural definite article)")
        case "los":
            EsFunctionWord(
                lemma: "el", pos: "det", shortGloss: "the (m. pl.)",
                sense: "the (masculine plural definite article)")
        case "un":
            EsFunctionWord(
                lemma: "uno", pos: "det", shortGloss: "a / an (m.)",
                sense: "a, an, one (masculine singular indefinite article)")
        case "una":
            EsFunctionWord(
                lemma: "uno", pos: "det", shortGloss: "a / an (f.)",
                sense: "a, an, one (feminine singular indefinite article)")
        default:
            nil
        }
    }

    private static func connectorOrParticleOverride(for rawLower: String) -> EsFunctionWord? {
        switch rawLower {
        case "a":
            EsFunctionWord(
                lemma: "a", pos: "prep", shortGloss: "to / at",
                sense: "to, at, toward (direction, recipient, or personal a)")
        case "de":
            EsFunctionWord(
                lemma: "de", pos: "prep", shortGloss: "of / from",
                sense: "of, from, about (possession, origin, material)")
        case "en":
            EsFunctionWord(
                lemma: "en", pos: "prep", shortGloss: "in / on / at",
                sense: "in, on, at (location or time)")
        case "con":
            EsFunctionWord(
                lemma: "con", pos: "prep", shortGloss: "with",
                sense: "with (accompaniment or instrument)")
        case "por":
            EsFunctionWord(
                lemma: "por", pos: "prep", shortGloss: "for / by",
                sense: "by, through, for (cause, exchange, or route)")
        case "para":
            EsFunctionWord(
                lemma: "para", pos: "prep", shortGloss: "for / to",
                sense: "for, in order to (purpose, recipient, or deadline)")
        case "que":
            EsFunctionWord(
                lemma: "que", pos: "conj_sub", shortGloss: "that / which",
                sense: "that, who, which, than (conjunction or relative pronoun)")
        case "y":
            EsFunctionWord(lemma: "y", pos: "conj", shortGloss: "and", sense: "and (coordinating conjunction)")
        case "o":
            EsFunctionWord(lemma: "o", pos: "conj", shortGloss: "or", sense: "or (coordinating conjunction)")
        case "si":
            EsFunctionWord(
                lemma: "si", pos: "conj_sub", shortGloss: "if",
                sense: "if, whether (conditional conjunction)")
        case "sí":
            EsFunctionWord(lemma: "sí", pos: "adv", shortGloss: "yes", sense: "yes, indeed (affirmation)")
        case "ya":
            EsFunctionWord(
                lemma: "ya", pos: "adv", shortGloss: "already / now",
                sense: "already, now, right now; yet (in questions)")
        case "no":
            EsFunctionWord(lemma: "no", pos: "adv", shortGloss: "no / not", sense: "no, not (negation)")
        default:
            nil
        }
    }

    private func analyzeWord(raw: String, norm: String, prevNorm: String, prevPos: String) -> UniversalEntry? {
        if norm == "al" || norm == "del" {
            return buildContraction(raw: raw, norm: norm)
        }
        if let override = buildFunctionWordOverride(raw: raw, norm: norm) {
            return override
        }
        let lex = pickContextualLex(esLex(norm), norm: norm, prevPos: prevPos)
        let infl = resolveInfl(sortedInfl(norm: norm, raw: raw), prevNorm: prevNorm)
        let hasPro = infl?.features.contains(";PRO;") == true
        if (lex == nil && infl == nil) || hasPro, let split = splitClitics(norm) {
            return buildCliticEntry(raw: raw, stem: split.stem, clitics: split.clitics, infl: split.infl)
        }
        if let infl,
            shouldPreferEsInflection(raw: raw, lex: lex, infl: infl, prevNorm: prevNorm, prevPos: prevPos)
        {
            return buildInflectedEntry(raw: raw, infl: infl)
        }
        return lex.map { buildLexicalEntry(raw: raw, norm: norm, lex: $0, infl: infl) }
    }

    private func buildFunctionWordOverride(raw: String, norm: String) -> UniversalEntry? {
        let rawLower = raw.lowercased()
        guard let spec = Self.functionWordOverride(for: rawLower) else { return nil }
        var cl: [UniversalCard] = []
        if (rawLower == "por" || rawLower == "para"), let card = store.cards["es:\(rawLower)"] {
            cl.insert(card, at: 0)
        }
        if Self.cliticGloss[rawLower] != nil, let card = store.cards["es:clitic:\(rawLower)"] {
            cl.insert(card, at: 0)
        }
        let ex: [String] = (rawLower == "por" || rawLower == "para") ? ["es:por_vs_para"] : []
        let rows = esLex(norm)
        let extraRow = rows.first { $0.pos == spec.pos || $0.lemma == spec.lemma } ?? rows.first
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: spec.shortGloss, senses: [spec.sense],
            lemma: spec.lemma, pos: spec.pos, subpos: "",
            morphemes: [MorphemePiece(form: raw, gloss: spec.shortGloss, role: spec.pos)],
            features: [:], paradigm: [:], chars: [], extraNote: extraRow?.preferredNote ?? "",
            cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: spec.pos, cards: cl, concepts: store.concepts, extra: ex),
            wiktUsageNotes: extraRow?.usageNotes ?? "", wiktEtymology: extraRow?.etymo ?? ""
        )
    }

    private func pickContextualLex(
        _ rows: [GrammarLexRow], norm: String, prevPos: String
    ) -> GrammarLexRow? {
        let modernRows = rows.filter { !V2GrammarPackHelper.isArchaicOrObsoleteGloss($0.shortGloss) }
        let pool = modernRows.isEmpty ? rows : modernRows
        guard let first = pool.first else { return nil }
        // Post-nominal modifier: e.g. "camisa café" -> "brown" (adj), "camisa rosa" -> "pink".
        if prevPos == "noun" {
            return pool.first { $0.pos == "adj" && $0.freqRank == first.freqRank } ?? first
        }
        // Noun-default substance/color words (e.g. "¿Café mañana?" -> "coffee", "un café",
        // "quiero café") without coercing ordinary adjectives like "parece malo",
        // "un fuerte abrazo", "queda claro", or "de seguro" into homograph nouns.
        if first.pos == "adj" && Self.substanceNounDefaults.contains(norm) {
            return pool.first { $0.pos == "noun" && $0.freqRank == first.freqRank } ?? first
        }
        return first
    }

    private func buildContraction(raw: String, norm: String) -> UniversalEntry {
        let prep = norm == "al" ? "a" : "de"
        let cs = [store.cards["es:contraction:\(norm)"]].compactMap { $0 }
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: norm == "al" ? "to the" : "of the",
            senses: ["contraction of \(prep) + el"], lemma: "\(prep) + el", pos: "contraction", subpos: "",
            morphemes: [
                MorphemePiece(form: prep, gloss: norm == "al" ? "to" : "of", role: "prep"),
                MorphemePiece(form: "el", gloss: "the (m.)", role: "det")
            ],
            features: ["gen": "m", "num": "sg"], paradigm: [:], chars: [], extraNote: "", cards: cs,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "prep", cards: cs, concepts: store.concepts, extra: ["core:clitic"])
        )
    }

    private func sortedInfl(norm: String, raw: String) -> [GrammarInflRow] {
        store.queryInfl(norm).sorted { a, b in
            let rA = (
                a.surf.lowercased() == raw.lowercased() ? 0 : 1, a.pos == "verb" ? 0 : 1,
                isPreferredMood(a.features) ? 0 : 1
            )
            let rB = (
                b.surf.lowercased() == raw.lowercased() ? 0 : 1, b.pos == "verb" ? 0 : 1,
                isPreferredMood(b.features) ? 0 : 1
            )
            return rA < rB
        }
    }

    private func shouldPreferEsInflection(
        raw: String, lex: GrammarLexRow?, infl: GrammarInflRow, prevNorm: String, prevPos: String
    ) -> Bool {
        let inflIsNonFinite = infl.features.contains("NFIN") || infl.features.contains("V.CVB")
        let preferNoun =
            lex != nil
            && ((Self.determiners.contains(prevNorm) && (lex?.pos == "noun" || lex?.pos == "adj"))
                || (prevPos == "verb" && lex?.pos == "noun" && !inflIsNonFinite)
                || (prevPos == "noun" && lex?.pos == "adj" && !inflIsNonFinite))
        guard !preferNoun else { return false }
        guard let lex else { return true }
        let lexAccentMiss = Self.foldEs(raw) != raw.lowercased() && lex.surf.lowercased() != raw.lowercased()
        let accentMiss = infl.surf.lowercased() != raw.lowercased()
        return lexAccentMiss || (!Self.closedPos.contains(lex.pos) && !accentMiss && infl.pos == "verb")
    }

    private func isPreferredMood(_ features: String) -> Bool {
        features.contains("IND") || features.contains("NFIN") || features.contains("V.CVB")
    }

    private func resolveInfl(_ rawInfl: [GrammarInflRow], prevNorm: String) -> GrammarInflRow? {
        guard let first = rawInfl.first else { return nil }
        if first.features.contains("V.PTCP") && !Self.participleAux.contains(prevNorm) {
            return rawInfl.first { !$0.features.contains("V.PTCP") && ($0.pos == "noun" || $0.pos == "adj") } ?? first
        }
        return first
    }

    private func buildCliticEntry(raw: String, stem: String, clitics: [String], infl: GrammarInflRow) -> UniversalEntry
    {
        let base = esLex(Self.foldEs(infl.lemma)).first
        let (fd, fcs, flbl) = humanFeats(infl.features)
        var cl: [UniversalCard] = []
        if infl.lemma == "ser" || infl.lemma == "estar", let card = store.cards["es:\(infl.lemma)"] { cl.append(card) }
        cl.append(contentsOf: fcs.compactMap { store.cards[$0] })
        cl.append(contentsOf: clitics.compactMap { store.cards["es:clitic:\($0)"] })
        let g = V2GrammarPackHelper.cleanPrimaryGloss(base?.shortGloss ?? infl.lemma, senses: base?.senses ?? "")
        let morphs =
            [MorphemePiece(form: stem, gloss: g, role: "verb")]
            + clitics.map { MorphemePiece(form: $0, gloss: Self.cliticGloss[$0] ?? $0, role: "clitic") }
        let senses = base.map { GrammarTextHelpers.splitPipe($0.senses) } ?? [infl.lemma]
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: g, senses: senses, lemma: infl.lemma, pos: "verb", subpos: flbl,
            morphemes: morphs, features: fd, paradigm: esParadigm(infl.lemma), chars: [],
            extraNote: "Clitic split: \(stem) + \(clitics.joined(separator: " + "))", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: "verb", cards: cl, concepts: store.concepts, extra: ["es:clitic_enclitic", "core:clitic"])
        )
    }

    private func buildInflectedEntry(raw: String, infl: GrammarInflRow) -> UniversalEntry {
        let folded = Self.foldEs(infl.lemma)
        let base = esLex(folded).first { $0.pos == infl.pos } ?? esLex(folded).first
        let (fd, fcs, flbl) = humanFeats(infl.features)
        var cl: [UniversalCard] = []
        if infl.lemma == "ser" || infl.lemma == "estar", let card = store.cards["es:\(infl.lemma)"] { cl.append(card) }
        cl.append(contentsOf: fcs.compactMap { store.cards[$0] })
        let ex: [String] =
            (infl.lemma == "ser" || infl.lemma == "estar")
            ? ["es:ser_vs_estar"]
            : (infl.pos == "verb" ? ["core:verb_conjugation"] : [])
        let isAux = infl.pos == "verb" && (infl.lemma == "ser" || infl.lemma == "estar" || infl.lemma == "haber")
        let outPos = isAux ? "aux" : infl.pos
        let g = V2GrammarPackHelper.cleanPrimaryGloss(base?.shortGloss ?? infl.lemma, senses: base?.senses ?? "")
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: g,
            senses: base.map { GrammarTextHelpers.splitPipe($0.senses) } ?? [infl.lemma],
            lemma: infl.lemma, pos: outPos, subpos: flbl,
            morphemes: [MorphemePiece(form: raw, gloss: flbl.isEmpty ? g : "\(g) (\(flbl))", role: outPos)],
            features: fd, paradigm: infl.pos == "verb" ? esParadigm(infl.lemma) : [:], chars: [],
            extraNote: base?.preferredNote ?? "", cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: infl.pos, cards: cl, concepts: store.concepts, extra: ex),
            wiktUsageNotes: base?.usageNotes ?? "", wiktEtymology: base?.etymo ?? ""
        )
    }

    private func buildLexicalEntry(raw: String, norm: String, lex: GrammarLexRow, infl: GrammarInflRow?)
        -> UniversalEntry
    {
        var cl: [UniversalCard] = []
        var fd: [String: String] = (lex.subpos == "m" || lex.subpos == "f") ? ["gen": lex.subpos] : [:]
        var lbl = lex.subpos
        if lex.pos == "verb", let infl {
            let (d, fcs, fl) = humanFeats(infl.features)
            fd = d
            lbl = fl
            cl.append(contentsOf: fcs.compactMap { store.cards[$0] })
        }
        if ["ser", "estar", "por", "para"].contains(norm), let card = store.cards["es:\(norm)"] {
            cl.insert(card, at: 0)
        }
        if Self.cliticGloss[norm] != nil, let card = store.cards["es:clitic:\(norm)"] { cl.insert(card, at: 0) }
        let lemOut: String =
            ["la", "las", "los", "lo", "el"].contains(norm)
            ? "el"
            : ((norm == "una" || norm == "un") ? "uno" : lex.lemma)
        let shortOut =
            norm == "lo"
            ? "it / him"
            : V2GrammarPackHelper.cleanPrimaryGloss(lex.shortGloss, senses: lex.senses)
        let posOut: String
        if ["ser", "estar", "haber"].contains(lemOut) && lex.pos == "verb" {
            posOut = "aux"
        } else if Self.subConjWords.contains(norm) && lex.pos == "conj" {
            posOut = "conj_sub"
        } else {
            posOut = lex.pos
        }
        let ex: [String] =
            (norm == "ser" || norm == "estar")
            ? ["es:ser_vs_estar"]
            : ((norm == "por" || norm == "para") ? ["es:por_vs_para"] : [])
        return UniversalEntry(
            surface: raw, reading: "", shortGloss: shortOut,
            senses: GrammarTextHelpers.splitPipe(lex.senses).filter { !$0.isEmpty },
            lemma: lemOut, pos: posOut, subpos: lbl,
            morphemes: [MorphemePiece(form: raw, gloss: shortOut, role: posOut)],
            features: fd, paradigm: lex.pos == "verb" ? esParadigm(lemOut) : [:], chars: [],
            extraNote: lex.preferredNote, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: lex.pos, cards: cl, concepts: store.concepts, extra: ex),
            wiktUsageNotes: lex.usageNotes, wiktExample: lex.example,
            wiktEtymology: lex.etymo, registerTag: lex.register
        )
    }

    private func splitClitics(_ norm: String) -> (stem: String, clitics: [String], infl: GrammarInflRow)? {
        let singles = ["nos", "los", "las", "les", "me", "te", "se", "lo", "la", "le", "os"]
        let pairs = ["me", "te", "se", "nos", "os"].flatMap { a in ["lo", "la", "los", "las"].map { b in [a, b] } }
        for cl in pairs + singles.map({ [$0] }) {
            let tail = cl.joined()
            guard norm.hasSuffix(tail), norm.count - tail.count >= 2 else { continue }
            let stem = String(norm.dropLast(tail.count))
            let cands = (cl.first == "nos" && stem.hasSuffix("mo")) ? [stem, "\(stem)s"] : [stem]
            for st in cands {
                if let row = store.queryInfl(st).first(where: {
                    $0.pos == "verb"
                        && ($0.features.contains("NFIN") || $0.features.contains("V.CVB")
                            || $0.features.contains("IMP"))
                }) {
                    return (st, cl, row)
                }
                if cl.first == "nos" && st == "vamos" {
                    return (st, cl, GrammarInflRow(surf: "vamos", lemma: "ir", pos: "verb", features: "V;IMP;1;PL"))
                }
            }
        }
        return nil
    }
}
