import Foundation

/// Offline Tamil (`ta`, தமிழ் + ISO-15919) grammar & concept-graph analyzer backed by
/// `vipi-grammar-db-2`.
final class TaGrammarAnalyzer: V2GrammarAnalyzing {
    private struct EncliticRule: Sendable {
        let mat: String
        let disp: String
        let gloss: String
        let role: String
        let cardId: String
    }

    private struct AdvDerivRule: Sendable {
        let suf: String
        let disp: String
        let label: String
        let pos: String
    }

    private struct StemTransform: Sendable {
        let suf: String
        let minLen: Int
        let drop: Int
        let add: String
    }

    private struct PeelState {
        let raw: String
        let norm: String
        let rom: String
        var work: String
        var trailMorphs: [MorphemePiece] = []
        var trailCards: [String] = []
        var feats: [String: String] = [:]
    }

    private static let nounStemTransforms: [StemTransform] = [
        StemTransform(suf: "த்து", minLen: 4, drop: 3, add: "ம்"),
        StemTransform(suf: "த்த", minLen: 4, drop: 3, add: "ம்"),
        StemTransform(suf: "த்", minLen: 4, drop: 2, add: "ம்"),
        StemTransform(suf: "ட்டு", minLen: 4, drop: 3, add: "டு"),
        StemTransform(suf: "ட்ட", minLen: 4, drop: 3, add: "டு"),
        StemTransform(suf: "ட்", minLen: 3, drop: 1, add: "ு"),
        StemTransform(suf: "ற்று", minLen: 4, drop: 3, add: "று"),
        StemTransform(suf: "ற்ற", minLen: 4, drop: 3, add: "று"),
        StemTransform(suf: "ய்", minLen: 3, drop: 2, add: ""),
        StemTransform(suf: "வ்", minLen: 3, drop: 2, add: ""),
        StemTransform(suf: "ய", minLen: 3, drop: 1, add: ""),
        StemTransform(suf: "வ", minLen: 3, drop: 1, add: ""),
        StemTransform(suf: "்", minLen: 3, drop: 1, add: "ு")
    ]
    private static let verbGeminateTails = ["ய்ய", "ல்ல", "ண்ண", "ள்ள"]
    private static let plStemTails = ["கள்", "க்கள்", "ங்கள்", "கள", "க்கள", "ங்கள"]
    private static let pluralRulesTa: [(suf: String, repl: String)] = [
        ("ங்கள்", "ம்"), ("ங்கள", "ம்"), ("க்கள்", ""), ("க்கள", ""), ("கள்", ""), ("கள", "")
    ]
    private static let encliticsTa: [EncliticRule] = [
        EncliticRule(mat: "தான்", disp: "தான்", gloss: "indeed / only", role: "focus_clitic", cardId: "ta:part:clitics"),
        EncliticRule(
            mat: "ங்க", disp: "ங்க", gloss: "polite softener (spoken)", role: "polite_clitic",
            cardId: "ta:register:pecchu"
        ),
        EncliticRule(mat: "ும்", disp: "உம்", gloss: "also / and", role: "clitic", cardId: "ta:part:clitics"),
        EncliticRule(mat: "ா", disp: "ஆ", gloss: "yes/no question?", role: "q_clitic", cardId: "ta:part:question"),
        EncliticRule(mat: "ே", disp: "ஏ", gloss: "emphatic ‘only’", role: "focus_clitic", cardId: "ta:part:clitics")
    ]
    private static let advDerivTa: [AdvDerivRule] = [
        AdvDerivRule(suf: "ாக", disp: "ஆக", label: "adverbial / ‘as’ (-ஆக)", pos: "adv"),
        AdvDerivRule(suf: "ாய்", disp: "ஆய்", label: "adverbial (-ஆய்)", pos: "adv"),
        AdvDerivRule(suf: "ாவது", disp: "ஆவது", label: "ordinal (-ஆவது)", pos: "adj")
    ]
    private static let caseKeysInSub = ["acc", "dat", "gen", "inst", "loc", "soc"]
    private static let nominalPos: Set<String> = ["noun", "propn", "num", "pron", "adj"]
    private static let preferLexPos: Set<String> = ["noun", "adj", "adv", "prep", "propn", "num"]
    private static let fallbackCards: [String: String] = [
        "prep": "ta:case:gen_loc", "pron": "ta:pron:clusivity", "det": "ta:pron:clusivity",
        "conj": "ta:conj:core", "conj_sub": "ta:conj:core", "part": "ta:part:clitics",
        "adj": "ta:pos:adj", "adv": "ta:pos:adv", "intj": "ta:pos:adv",
        "propn": "ta:pos:propn_num", "num": "ta:pos:propn_num", "aux": "ta:verb:modal", "verb": "ta:tense:pres"
    ]

    let helper: V2GrammarPackHelper
    private let sortedPhrases: [GrammarPhraseRule]

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
        self.sortedPhrases = store.phrases.sorted {
            $0.patternNorm.unicodeScalars.count > $1.patternNorm.unicodeScalars.count
        }
    }

    private func taLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexIndic(norm, closedFreqCap: 1500)
    }

    private func taInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = tokenizeTamil(text)
        var tokens: [UniversalToken] = []
        tokens.reserveCapacity(rawPieces.count)
        var regFlags: [UniversalRegisterFlag] = []
        resolveTamilPieces(rawPieces: rawPieces, tokens: &tokens, regFlags: &regFlags)

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { TaGrammarRules.foldTa(tokens[$0].raw) }.joined(separator: " ")
        let paddedTok = " \(tokJoined) "
        let phrases: [UniversalPhrase] = sortedPhrases.compactMap { rule in
            guard paddedTok.contains(" \(rule.patternNorm) ") else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId, displayForm: rule.displayForm,
                meaning: rule.meaning, explanation: rule.explanation
            )
        }

        var (constructions, hasSpoken) = detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = finalizeTamilRegister(
            tokens: tokens, wordIdxs: wordIdxs, hasSpoken: hasSpoken,
            regFlags: regFlags, constructions: &constructions
        )
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func tokenizeTamil(_ text: String) -> [V2RawPiece] {
        helper.scanStandardChunks(text, chunkRegex: TaGrammarRules.tokenRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: TaGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: TaGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: TaGrammarRules.taCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }
    }

    private func resolveTamilPieces(
        rawPieces: [V2RawPiece], tokens: inout [UniversalToken], regFlags: inout [UniversalRegisterFlag]
    ) {
        for piece in rawPieces {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                let ascii = TaGrammarRules.translateTamilDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "ta:pos:propn_num", includeReading: true)
                )
            default:
                let norm = TaGrammarRules.foldTa(piece.raw)
                let rm = helper.store.registerMarkers[norm]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim = analyzeWord(piece.raw) ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let short = V2GrammarPackHelper.scalarPrefix(rm.stdEquiv, 18)
        let rom = raw.unicodeScalars.count <= 128 ? TaGrammarRules.romanizeTa(raw) : ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.localForm, pos: "intj", shortGloss: short,
                senses: [rm.note], cards: helper.cards("ta:register:pecchu"), reading: rom,
                subpos: vLow, morphemes: [MorphemePiece(form: raw, gloss: short, role: "chat")],
                features: ["register": "spoken"],
                meta: V2NotesConcepts(
                    extraNote: rm.note, extraConcepts: ["core:register", "ta:pecchu_vs_centamil"]
                )
            )
        )
    }

    private func taParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            [
                "root": lemma,
                "polite_imp": V2GrammarPackHelper.scalarHasSuffix(lemma, "உ") ? "\(lemma)ங்கள்" : "\(lemma)ுங்கள்"
            ]
        }
    }

    private func enrichCardsTa(_ initial: [UniversalCard], pos: String) -> [UniversalCard] {
        if !initial.isEmpty { return initial }
        return helper.cards(Self.fallbackCards[pos] ?? "ta:pos:noun")
    }

    private func restoreTaNounStem(_ st: String) -> GrammarLexRow? {
        let scLen = st.unicodeScalars.count
        var cands = [st]
        for tr in Self.nounStemTransforms where scLen >= tr.minLen && V2GrammarPackHelper.scalarHasSuffix(st, tr.suf) {
            cands.append(V2GrammarPackHelper.scalarDropLast(st, tr.drop) + tr.add)
        }
        if scLen >= 4 && V2GrammarPackHelper.scalarHasSuffix(st, "ின") {
            let d2 = V2GrammarPackHelper.scalarDropLast(st, 2)
            cands.append("\(d2)ு")
            cands.append(d2)
        }
        cands.append("\(st)ு")
        cands.append("\(st)்")
        for c in cands {
            if let hit = taLex(TaGrammarRules.foldTa(c)).first(where: { Self.nominalPos.contains($0.pos) }) {
                return hit
            }
        }
        return nil
    }

    private func findTaVerbRoot(_ st: String) -> GrammarLexRow? {
        let scLen = st.unicodeScalars.count
        var cands = [st, "\(st)ு", "\(st)்"]
        if scLen >= 3 && V2GrammarPackHelper.scalarHasSuffix(st, "்") {
            let d1 = V2GrammarPackHelper.scalarDropLast(st, 1)
            cands.append("\(d1)ு")
            cands.append(d1)
        }
        if scLen >= 4 && Self.verbGeminateTails.contains(where: { V2GrammarPackHelper.scalarHasSuffix(st, $0) }) {
            cands.append(V2GrammarPackHelper.scalarDropLast(st, 3) + "்")
        }
        if scLen >= 3
            && (V2GrammarPackHelper.scalarHasSuffix(st, "ய்")
                || V2GrammarPackHelper.scalarHasSuffix(st, "வ்"))
        {
            cands.append(V2GrammarPackHelper.scalarDropLast(st, 2))
        }
        if scLen >= 4 && V2GrammarPackHelper.scalarHasSuffix(st, "க்க") {
            cands.append(V2GrammarPackHelper.scalarDropLast(st, 3))
        }
        if scLen >= 3 && V2GrammarPackHelper.scalarHasSuffix(st, "க") {
            let d1 = V2GrammarPackHelper.scalarDropLast(st, 1)
            cands.append(d1)
            cands.append("\(d1)ு")
            cands.append("\(d1)்")
        }
        for c in cands {
            if let hit = taLex(TaGrammarRules.foldTa(c)).first(where: { $0.pos == "verb" || $0.pos == "aux" }) {
                return hit
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String) -> UniversalEntry? {
        let norm = TaGrammarRules.foldTa(raw)
        guard !norm.isEmpty else { return nil }
        let romAuto = raw.unicodeScalars.count <= 128 ? TaGrammarRules.romanizeTa(raw) : ""

        if let e = analyzeFusedIrregOrClosedTa(raw, norm: norm, romAuto: romAuto) { return e }
        let lexAll = taLex(norm)
        let inflAll = taInfl(norm)
        let bestLex = lexAll.first
        let bestInfl = inflAll.first
        if let chosen = bestLex,
            bestInfl == nil || chosen.freqRank <= 30000 || Self.preferLexPos.contains(chosen.pos)
        {
            return buildDirectLexTa(raw, romAuto: romAuto, row: chosen)
        }
        if norm.unicodeScalars.count <= 64, let peeled = peelTamilMorphology(raw, norm: norm, rom: romAuto) {
            return peeled
        }
        return bestInfl.map { buildFromInflTa(raw, romAuto: romAuto, infl: $0) }
    }

    private func analyzeFusedIrregOrClosedTa(_ raw: String, norm: String, romAuto: String) -> UniversalEntry? {
        if let sp = TaGrammarRules.fusedPronTa[norm] {
            var fd: [String: String] = [:]
            for kc in Self.caseKeysInSub where sp.subpos.contains(kc) { fd["case"] = kc }
            if sp.subpos.contains("incl") {
                fd["clusivity"] = "incl"
            } else if sp.subpos.contains("excl") {
                fd["clusivity"] = "excl"
            }
            if sp.subpos.contains("spoken") { fd["register"] = "spoken" }
            var morphs = [MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron")]
            if sp.caseDisp != "∅" {
                morphs.append(MorphemePiece(form: sp.caseDisp, gloss: sp.caseGloss, role: "case"))
            }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: helper.cards(sp.card1, sp.card2),
                    reading: romAuto, subpos: sp.subpos, morphemes: morphs, features: fd,
                    meta: V2NotesConcepts(
                        extraNote: "Inflected Tamil pronoun of \(sp.lemma) (\(sp.subpos)).",
                        extraConcepts: fd["clusivity"] != nil ? ["ta:inclusive_vs_exclusive_we"] : []
                    )
                )
            )
        }
        if let sp = TaGrammarRules.irregVerbsTa[norm] {
            let cards = enrichCardsTa(helper.cards(sp.cardId), pos: sp.pos)
            let u1 = helper.firstUsageNote(taLex(sp.lemma))
            let unote = u1.isEmpty ? helper.firstUsageNote(taLex(norm)) : u1
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cards, reading: romAuto, subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)],
                    features: sp.features, paradigm: sp.pos == "verb" ? taParadigm(sp.lemma) : [:],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        conceptPos: sp.pos == "aux" ? "verb" : sp.pos,
                        extraConcepts: sp.features["register"] == "spoken" ? ["ta:pecchu_vs_centamil"] : []
                    )
                )
            )
        }
        return analyzeClosedTa(raw, norm: norm, romAuto: romAuto)
    }

    private func analyzeClosedTa(_ raw: String, norm: String, romAuto: String) -> UniversalEntry? {
        guard let sp = TaGrammarRules.closedTa[norm] else { return nil }
        let cards = enrichCardsTa(helper.cards(sp.cardId), pos: sp.pos)
        let u1 = helper.firstUsageNote(taLex(norm))
        let unote = u1.isEmpty ? helper.firstUsageNote(taLex(sp.lemma)) : u1
        var fd: [String: String] = [:]
        if sp.lemma == "நாம்" { fd["clusivity"] = "incl" } else if sp.lemma == "நாங்கள்" { fd["clusivity"] = "excl" }
        if sp.subpos.contains("spoken") { fd["register"] = "spoken" }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cards, reading: romAuto, subpos: sp.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)], features: fd,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func buildDirectLexTa(_ raw: String, romAuto: String, row: GrammarLexRow) -> UniversalEntry {
        helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses, limit: 3),
                cards: enrichCardsTa([], pos: row.pos),
                reading: row.reading.isEmpty ? romAuto : row.reading, subpos: row.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)],
                paradigm: row.pos == "verb" ? taParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func buildFromInflTa(_ raw: String, romAuto: String, infl: GrammarInflRow) -> UniversalEntry {
        let lemRows = taLex(TaGrammarRules.foldTa(infl.lemma))
        let base = lemRows.first(where: { $0.pos == infl.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [infl.lemma]
        let unote = base?.usageNotes ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: infl.lemma, pos: infl.pos, shortGloss: short,
                senses: senses, cards: enrichCardsTa([], pos: infl.pos), reading: romAuto,
                subpos: infl.features.lowercased().replacingOccurrences(of: ";", with: " "),
                morphemes: [MorphemePiece(form: raw, gloss: short, role: infl.pos)],
                paradigm: infl.pos == "verb" ? taParadigm(infl.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func peelTamilMorphology(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        var st = PeelState(raw: raw, norm: norm, rom: rom, work: norm)
        if let e = peelVallinamSandhiTa(&st) { return e }
        if let e = peelOuterEncliticTa(&st) { return e }
        if let e = peelAdverbialDerivTa(&st) { return e }
        if let e = peelCaseAndPluralTa(&st) { return e }
        if let e = peelTensePngTa(&st) { return e }
        return peelNonfinTa(&st)
    }

    private func peelVallinamSandhiTa(_ st: inout PeelState) -> UniversalEntry? {
        for vd in TaGrammarRules.vallinamDoubles {
            if st.work.unicodeScalars.count >= 4 && V2GrammarPackHelper.scalarHasSuffix(st.work, vd) {
                let withoutV = V2GrammarPackHelper.scalarDropLast(st.work, 2)
                if withoutV.unicodeScalars.last != TaGrammarRules.pulli {
                    st.work = withoutV
                    st.trailMorphs.append(MorphemePiece(form: vd, gloss: "vallinam sandhi doubling", role: "sandhi"))
                    st.trailCards.append("ta:sandhi:vallinam")
                    st.feats["sandhi"] = vd
                    break
                }
            }
        }
        guard !st.trailMorphs.isEmpty else { return nil }
        if let sp = TaGrammarRules.closedTa[st.work] {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: st.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) + vallinam sandhi \(st.trailMorphs[0].form)"],
                    cards: helper.cards("ta:sandhi:vallinam", sp.cardId), reading: st.rom,
                    subpos: "\(sp.subpos) + sandhi",
                    morphemes: [MorphemePiece(form: st.work, gloss: sp.gloss, role: sp.pos)] + st.trailMorphs,
                    features: st.feats,
                    meta: V2NotesConcepts(
                        extraNote: "Written Tamil doubles क्/च्/त्/प् across tight word boundaries.",
                        extraConcepts: ["ta:vallinam_sandhi_doubling"]
                    )
                )
            )
        }
        if let sp = TaGrammarRules.fusedPronTa[st.work] {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: st.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) + vallinam sandhi"],
                    cards: helper.cards("ta:sandhi:vallinam", sp.card1, sp.card2),
                    reading: st.rom, subpos: sp.subpos,
                    morphemes: [
                        MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron"),
                        MorphemePiece(form: sp.caseDisp, gloss: sp.caseGloss, role: "case")
                    ] + st.trailMorphs,
                    features: st.feats,
                    meta: V2NotesConcepts(extraConcepts: ["ta:vallinam_sandhi_doubling"])
                )
            )
        }
        if let sp = TaGrammarRules.irregVerbsTa[st.work] {
            let merged = sp.features.merging(st.feats) { _, rhs in rhs }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: st.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) + vallinam sandhi"],
                    cards: helper.cards("ta:sandhi:vallinam", sp.cardId), reading: st.rom, subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: st.work, gloss: sp.gloss, role: sp.pos)] + st.trailMorphs,
                    features: merged, paradigm: taParadigm(sp.lemma),
                    meta: V2NotesConcepts(extraConcepts: ["ta:vallinam_sandhi_doubling"])
                )
            )
        }
        return nil
    }

    private func peelOuterEncliticTa(_ st: inout PeelState) -> UniversalEntry? {
        for enc in Self.encliticsTa {
            guard let candE = V2GrammarPackHelper.scalarStripSuffix(st.work, enc.mat, minStemScalars: 2) else {
                continue
            }
            var matched = false
            for restore in [candE, "\(candE)ு", "\(candE)்"] {
                if TaGrammarRules.closedTa[restore] != nil || TaGrammarRules.fusedPronTa[restore] != nil
                    || TaGrammarRules.irregVerbsTa[restore] != nil || !taLex(restore).isEmpty
                {
                    st.work = restore
                    st.trailMorphs.insert(MorphemePiece(form: enc.disp, gloss: enc.gloss, role: enc.role), at: 0)
                    st.trailCards.append(enc.cardId)
                    if enc.role == "q_clitic" {
                        st.feats["q"] = "yes"
                    } else if enc.role == "polite_clitic" {
                        st.feats["polite"] = "ningal"
                        st.feats["register"] = "spoken"
                    }
                    matched = true
                    break
                }
            }
            if matched { break }
        }
        guard !st.trailMorphs.isEmpty, let sp = TaGrammarRules.closedTa[st.work] else { return nil }
        return helper.buildEntry(
            V2EntrySpec(
                surface: st.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: helper.cardsForIds([sp.cardId] + st.trailCards),
                reading: st.rom, subpos: sp.subpos,
                morphemes: [MorphemePiece(form: st.work, gloss: sp.gloss, role: sp.pos)] + st.trailMorphs,
                features: st.feats, meta: V2NotesConcepts(extraConcepts: ["core:clitic"])
            )
        )
    }

    private func peelAdverbialDerivTa(_ st: inout PeelState) -> UniversalEntry? {
        for rule in Self.advDerivTa {
            guard let stem = V2GrammarPackHelper.scalarStripSuffix(st.work, rule.suf, minStemScalars: 2),
                let bAdv = restoreTaNounStem(stem)
            else { continue }
            let cards = enrichCardsTa(helper.cardsForIds(["ta:pos:adv"] + st.trailCards), pos: rule.pos)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: st.raw, lemma: bAdv.lemma, pos: rule.pos, shortGloss: bAdv.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(bAdv.senses, limit: 3), cards: cards,
                    reading: st.rom, subpos: rule.label,
                    morphemes: [
                        MorphemePiece(form: bAdv.surf, gloss: bAdv.shortGloss, role: bAdv.pos),
                        MorphemePiece(form: rule.disp, gloss: rule.label, role: "deriv")
                    ] + st.trailMorphs,
                    features: st.feats,
                    meta: V2NotesConcepts(usageNotes: bAdv.usageNotes, extraNote: bAdv.usageNotes)
                )
            )
        }
        return nil
    }

    private func peelCaseAndPluralTa(_ st: inout PeelState) -> UniversalEntry? {
        var cur = st.work
        var caseM: MorphemePiece?
        var plM: MorphemePiece?

        for cs in TaGrammarRules.caseSuffixesTa {
            guard let stC = V2GrammarPackHelper.scalarStripSuffix(cur, cs.mat, minStemScalars: 2) else { continue }
            if Self.plStemTails.contains(where: { V2GrammarPackHelper.scalarHasSuffix(stC, $0) })
                || restoreTaNounStem(stC) != nil
            {
                cur = stC
                caseM = MorphemePiece(form: cs.disp, gloss: cs.gloss, role: "case")
                st.feats["case"] = cs.tag
                if cs.mat == "ல" { st.feats["register"] = "spoken" }
                st.trailCards.insert(cs.cardId, at: 0)
                break
            }
        }
        for plRule in Self.pluralRulesTa {
            guard let pre = V2GrammarPackHelper.scalarStripSuffix(cur, plRule.suf, minStemScalars: 2) else { continue }
            let candP = pre + plRule.repl
            if restoreTaNounStem(candP) != nil {
                cur = candP
                plM = MorphemePiece(form: "கள்", gloss: "plural (-கள்)", role: "plural")
                st.feats["num"] = "pl"
                st.trailCards.insert("ta:pos:noun", at: 0)
                break
            }
        }
        guard caseM != nil || plM != nil || !st.trailMorphs.isEmpty, let baseN = restoreTaNounStem(cur) else {
            return nil
        }
        var morphs = [MorphemePiece(form: baseN.surf, gloss: baseN.shortGloss, role: baseN.pos)]
        if let plM { morphs.append(plM) }
        if let caseM { morphs.append(caseM) }
        morphs.append(contentsOf: st.trailMorphs)
        let cards = enrichCardsTa(helper.cardsForIds(st.trailCards), pos: baseN.pos)
        let subS = [plM?.gloss, caseM?.gloss].compactMap { $0 }.joined(separator: " + ")
        return helper.buildEntry(
            V2EntrySpec(
                surface: st.raw, lemma: baseN.lemma, pos: baseN.pos, shortGloss: baseN.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(baseN.senses, limit: 3), cards: cards,
                reading: st.rom, subpos: subS, morphemes: morphs, features: st.feats,
                meta: V2NotesConcepts(
                    usageNotes: baseN.usageNotes, extraNote: baseN.usageNotes,
                    extraConcepts: ["ta:eight_cases_oblique"]
                )
            )
        )
    }

    private func peelTensePngTa(_ st: inout PeelState) -> UniversalEntry? {
        for png in TaGrammarRules.pngTableTa {
            guard let rem = V2GrammarPackHelper.scalarStripSuffix(st.work, png.suffix, minStemScalars: 2) else {
                continue
            }
            for ti in TaGrammarRules.tenseInfixesTa {
                guard let rootCand = V2GrammarPackHelper.scalarStripSuffix(rem, ti.infix, minStemScalars: 1),
                    let vRoot = findTaVerbRoot(rootCand)
                else { continue }
                var mergedF = ti.features
                for (k, v) in png.features { mergedF[k] = v }
                for (k, v) in st.feats { mergedF[k] = v }
                let cidUse = mergedF["register"] == "spoken" ? "ta:register:pecchu" : ti.cardId
                let cards = enrichCardsTa(helper.cardsForIds([cidUse] + st.trailCards), pos: "verb")
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: st.raw, lemma: vRoot.lemma, pos: "verb", shortGloss: vRoot.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(vRoot.senses, limit: 3), cards: cards,
                        reading: st.rom, subpos: "\(ti.label) + \(png.label)",
                        morphemes: [
                            MorphemePiece(form: vRoot.surf, gloss: vRoot.shortGloss, role: "verb_root"),
                            MorphemePiece(form: ti.disp, gloss: ti.label, role: "tense_infix"),
                            MorphemePiece(form: png.suffix, gloss: png.label, role: "png_suffix")
                        ] + st.trailMorphs,
                        features: mergedF, paradigm: taParadigm(vRoot.lemma),
                        meta: V2NotesConcepts(
                            usageNotes: vRoot.usageNotes, extraNote: vRoot.usageNotes,
                            extraConcepts: ["ta:tense_png_chains"]
                        )
                    )
                )
            }
        }
        return nil
    }

    private func peelNonfinTa(_ st: inout PeelState) -> UniversalEntry? {
        for rule in TaGrammarRules.nonfinEndingsTa {
            guard let rootCand = V2GrammarPackHelper.scalarStripSuffix(st.work, rule.suffix, minStemScalars: 2),
                let vRoot = findTaVerbRoot(rootCand)
            else { continue }
            let cards = enrichCardsTa(helper.cardsForIds([rule.cardId] + st.trailCards), pos: "verb")
            let mergedF = rule.features.merging(st.feats) { _, rhs in rhs }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: st.raw, lemma: vRoot.lemma, pos: "verb", shortGloss: vRoot.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(vRoot.senses, limit: 3), cards: cards,
                    reading: st.rom, subpos: rule.label,
                    morphemes: [
                        MorphemePiece(form: vRoot.surf, gloss: vRoot.shortGloss, role: "verb_root"),
                        MorphemePiece(form: rule.suffix, gloss: rule.label, role: "ending")
                    ] + st.trailMorphs,
                    features: mergedF, paradigm: taParadigm(vRoot.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: vRoot.usageNotes, extraNote: vRoot.usageNotes,
                        extraConcepts: ["ta:tense_png_chains"]
                    )
                )
            )
        }
        return nil
    }

    private func detectConstructions(
        tokens: [UniversalToken], wordIdxs: [Int]
    ) -> ([ClauseBracket], Bool) {
        var out: [ClauseBracket] = []
        var hasSpoken = false
        for (k, wi) in wordIdxs.enumerated() {
            let p1 = tokens[wi].primary
            let f1 = p1?.features ?? [:]
            let m1 = p1?.morphemes ?? []
            if f1["register"] == "spoken" { hasSpoken = true }

            if f1["sandhi"] != nil || m1.contains(where: { $0.role == "sandhi" }) {
                let nextHasVallinam =
                    k + 1 < wordIdxs.count
                    && tokens[wordIdxs[k + 1]].raw.unicodeScalars.first.map {
                        TaGrammarRules.vallinamInitials.contains($0)
                    } == true
                let endWi = nextHasVallinam ? wordIdxs[k + 1] : wi
                let surfS = tokens[wi...endWi].filter { $0.kind == "word" }.map(\.raw).joined(separator: " ")
                out.append(
                    ClauseBracket(
                        type: "vallinam_sandhi_doubling", shortLabel: "க்/ச்/த்/ப் sandhi",
                        label: "Vallinam stop doubling (\(surfS))", surface: surfS,
                        explanation:
                            "Hard stop \(f1["sandhi"] ?? "") doubles at the end of “\(tokens[wi].raw)” before the following क्/च्/त्/प्-initial word.",
                        startIdx: wi, endIdx: endWi
                    )
                )
            }
            if m1.contains(where: { $0.role == "case" }) {
                out.append(
                    ClauseBracket(
                        type: "agglutinative_case_chain", shortLabel: "வேற்றுமை case",
                        label: "Tamil case suffix chain (\(tokens[wi].raw))", surface: tokens[wi].raw,
                        explanation: "Agglutinative Tamil case ending attached to “\(p1?.lemma ?? "")”.",
                        startIdx: wi, endIdx: wi
                    )
                )
            }
            if m1.contains(where: { $0.role == "tense_infix" }) {
                out.append(
                    ClauseBracket(
                        type: "tense_png_verb_chain", shortLabel: "root+tense+PNG",
                        label: "Tamil tense-infix + PNG chain (\(tokens[wi].raw))", surface: tokens[wi].raw,
                        explanation:
                            "Verb root “\(p1?.lemma ?? "")” + tense infix + person-number-gender suffix.",
                        startIdx: wi, endIdx: wi
                    )
                )
            }
        }
        return (out, hasSpoken)
    }

    private func finalizeTamilRegister(
        tokens: [UniversalToken], wordIdxs: [Int], hasSpoken: Bool,
        regFlags: [UniversalRegisterFlag], constructions: inout [ClauseBracket]
    ) -> String {
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        if lemsSeen.contains("நாம்") || lemsSeen.contains("நாங்கள்") {
            let isIncl = lemsSeen.contains("நாம்")
            let which = isIncl ? "நாம் (inclusive ‘you & I’)" : "நாங்கள் (exclusive ‘we, not you’)"
            constructions.append(
                ClauseBracket(
                    type: "inclusive_exclusive_we", shortLabel: "நாம் vs. நாங்கள்",
                    label: "Clusivity distinction: \(which)", surface: isIncl ? "நாம்" : "நாங்கள்",
                    explanation: "Tamil distinguishes inclusive நாம் from exclusive நாங்கள் — here using \(which)."
                )
            )
        }
        if hasSpoken {
            constructions.append(
                ClauseBracket(
                    type: "spoken_pecchu_tamil", shortLabel: "பேச்சுத் தமிழ்",
                    label: "Spoken Tamil (பேச்சுத் தமிழ்) diglossia", surface: "பேச்சுத் தமிழ்",
                    explanation:
                        "Uses conversational Spoken Tamil contractions (-றேன், -ங்க, -ல, இல்ல) rather than formal Literary Centamil."
                )
            )
        }
        if !regFlags.isEmpty { return "chat_slang_detected" }
        if hasSpoken { return "spoken_pecchu_tamil" }
        if lemsSeen.contains("நீங்கள்") { return "polite_ningal" }
        return "standard"
    }
}
