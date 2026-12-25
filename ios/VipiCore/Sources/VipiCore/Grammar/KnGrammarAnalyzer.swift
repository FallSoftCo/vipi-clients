import Foundation

/// Offline Kannada (`kn`, ಕನ್ನಡ + ISO-15919) grammar & concept-graph analyzer backed by
/// `vipi-grammar-db-2`.
final class KnGrammarAnalyzer: V2GrammarAnalyzing {
    private struct PeelState {
        var work: String
        var trailMorphs: [MorphemePiece] = []
        var trailCards: [String] = []
        var feats: [String: String] = [:]
    }

    private static let fallbackCards: [String: String] = [
        "prep": "kn:case:gen_loc", "pron": "kn:pron:core", "det": "kn:pron:core",
        "conj": "kn:conj:core", "conj_sub": "kn:conj:core", "part": "kn:part:clitics",
        "adj": "kn:pos:adj", "adv": "kn:pos:adv", "intj": "kn:pos:adv",
        "propn": "kn:pos:propn_num", "num": "kn:pos:propn_num",
        "aux": "kn:verb:modal", "verb": "kn:tense:nonpast"
    ]
    private static let nominalPos: Set<String> = ["noun", "propn", "num", "pron", "adj"]
    private static let directLexPos: Set<String> = ["noun", "adj", "adv", "prep", "propn", "num"]
    private static let fusedCases = ["acc", "dat", "gen", "inst"]
    private static let politeLemmas: Set<String> = ["ನೀವು", "ಅವರು", "ಇವರು"]
    private static let plCaseStems = ["ಗಳ", "ಗಳು", "ರ", "ರು"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func knLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexIndic(norm, closedFreqCap: 1500)
    }

    private func knInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = tokenizeKannada(text)
        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        for piece in rawPieces {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                let ascii = KnGrammarRules.translateKannadaDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "kn:pos:propn_num", includeReading: true)
                )
            default:
                tokens.append(resolveKnWordToken(piece, regFlags: &regFlags))
            }
        }
        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { KnGrammarRules.foldKn(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined)
        let (constructions, hasSpoken) = KnGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let regStatus: String
        if !regFlags.isEmpty {
            regStatus = "chat_slang_detected"
        } else if hasSpoken {
            regStatus = "spoken_bengaluru"
        } else if lemsSeen.contains("ನೀವು") {
            regStatus = "polite_nivu"
        } else {
            regStatus = "standard"
        }
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func tokenizeKannada(_ text: String) -> [V2RawPiece] {
        helper.scanStandardChunks(text, chunkRegex: KnGrammarRules.tokenRegexKn) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: KnGrammarRules.punctRegexKn) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: KnGrammarRules.numRegexKn) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: KnGrammarRules.knCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }
    }

    private func resolveKnWordToken(
        _ piece: V2RawPiece, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = KnGrammarRules.foldKn(piece.raw)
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
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let short = V2GrammarPackHelper.scalarPrefix(rm.stdEquiv, 18)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.localForm, pos: "intj", shortGloss: short,
                senses: [rm.note], cards: helper.cards("kn:polite:chat"),
                reading: KnGrammarRules.romanizeKn(raw), subpos: vLow,
                morphemes: [MorphemePiece(form: raw, gloss: short, role: "chat")],
                features: ["register": vLow],
                meta: V2NotesConcepts(
                    extraNote: rm.note, extraConcepts: ["core:register", "core:discourse_marker"]
                )
            )
        )
    }

    private func knParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = ["citation": lemma]
            if let st = V2GrammarPackHelper.scalarStripSuffix(lemma, "ು", minStemScalars: 2) {
                out["pres_1s"] = "\(st)ುತ್ತೇನೆ"
                out["past_1s"] = "\(st)ಿದೆ"
                out["fut_lit_1s"] = "\(st)ುವೆ"
                out["polite_imp"] = "\(st)ಿ"
            }
            return out
        }
    }

    private func enrichCardsKn(_ initial: [UniversalCard], pos: String) -> [UniversalCard] {
        if !initial.isEmpty { return initial }
        return helper.cards(Self.fallbackCards[pos] ?? "kn:pos:noun")
    }

    private func restoreKnNounStem(_ st: String) -> GrammarLexRow? {
        var cands = [st, "\(st)ು", "\(st)ೆ", "\(st)ಿ"]
        if let stripped = V2GrammarPackHelper.scalarStripSuffix(st, "್", minStemScalars: 2) {
            cands.append("\(stripped)ು")
            cands.append(stripped)
        }
        for c in cands {
            if let hit = knLex(KnGrammarRules.foldKn(c)).first(where: { Self.nominalPos.contains($0.pos) }) {
                return hit
            }
        }
        return nil
    }

    private func findKnVerbLemma(_ st: String) -> GrammarLexRow? {
        var cands = [st, "\(st)ು", "\(st)ಯು"]
        if let stripped = V2GrammarPackHelper.scalarStripSuffix(st, "್", minStemScalars: 1) {
            cands.append("\(stripped)ು")
            cands.append(stripped)
        }
        for c in cands {
            if let hit = knLex(KnGrammarRules.foldKn(c)).first(where: { $0.pos == "verb" || $0.pos == "aux" }) {
                return hit
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String) -> UniversalEntry? {
        let norm = KnGrammarRules.foldKn(raw)
        let romAuto = KnGrammarRules.romanizeKn(raw)
        if let sp = KnGrammarRules.fusedPronKn[norm] { return buildFusedPronEntry(raw, rom: romAuto, sp: sp) }
        if let sp = KnGrammarRules.irregVerbsKn[norm] {
            return buildIrregVerbEntry(raw, norm: norm, rom: romAuto, sp: sp)
        }
        if let sp = KnGrammarRules.closedKn[norm] { return buildClosedEntry(raw, norm: norm, rom: romAuto, sp: sp) }
        let lexAll = knLex(norm)
        let inflAll = knInfl(norm)
        let bestLex = lexAll.first
        let bestInfl = inflAll.first
        if let b = bestLex, bestInfl == nil || b.freqRank <= 30000 || Self.directLexPos.contains(b.pos) {
            return buildDirectLexEntry(raw, romAuto: romAuto, row: b)
        }
        if let peeled = peelKannadaMorphology(raw, norm: norm, rom: romAuto) { return peeled }
        return bestInfl.map { buildInflEntry(raw, romAuto: romAuto, row: $0) }
    }

    private func buildFusedPronEntry(
        _ raw: String, rom: String, sp: KnGrammarRules.FusedPronSpec
    ) -> UniversalEntry {
        let cl = helper.cards(sp.card1, sp.card2)
        var fd: [String: String] = [:]
        for kc in Self.fusedCases where sp.subpos.contains(kc) { fd["case"] = kc }
        if sp.subpos.contains("hon") { fd["polite"] = "nivu" }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                morphemes: [
                    MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron"),
                    MorphemePiece(form: sp.postpDisp, gloss: sp.postpGloss, role: "case")
                ],
                features: fd,
                meta: V2NotesConcepts(
                    extraNote: "Inflected Kannada pronoun of \(sp.lemma) (\(sp.subpos)).",
                    extraConcepts: fd["polite"] != nil ? ["kn:nivu_ninu_avaru_politeness"] : []
                )
            )
        )
    }

    private func buildIrregVerbEntry(
        _ raw: String, norm: String, rom: String, sp: KnGrammarRules.IrregVerbSpec
    ) -> UniversalEntry {
        let cl = enrichCardsKn(helper.cards(sp.cardId), pos: sp.pos)
        let u1 = helper.firstUsageNote(knLex(sp.lemma))
        let unote = u1.isEmpty ? helper.firstUsageNote(knLex(norm)) : u1
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)],
                features: sp.features, paradigm: sp.pos == "verb" ? knParadigm(sp.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, conceptPos: sp.pos == "aux" ? "verb" : sp.pos
                )
            )
        )
    }

    private func buildClosedEntry(
        _ raw: String, norm: String, rom: String, sp: KnGrammarRules.ClosedSpec
    ) -> UniversalEntry {
        let cl = enrichCardsKn(helper.cards(sp.cardId), pos: sp.pos)
        let u1 = helper.firstUsageNote(knLex(norm))
        let unote = u1.isEmpty ? helper.firstUsageNote(knLex(sp.lemma)) : u1
        let fd: [String: String] = Self.politeLemmas.contains(sp.lemma) ? ["polite": "nivu"] : [:]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)],
                features: fd, meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func buildDirectLexEntry(_ raw: String, romAuto: String, row: GrammarLexRow) -> UniversalEntry {
        helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses, limit: 3),
                cards: enrichCardsKn([], pos: row.pos),
                reading: row.reading.isEmpty ? romAuto : row.reading, subpos: row.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)],
                paradigm: row.pos == "verb" ? knParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func buildInflEntry(_ raw: String, romAuto: String, row: GrammarInflRow) -> UniversalEntry {
        let lemRows = knLex(KnGrammarRules.foldKn(row.lemma))
        let base = lemRows.first(where: { $0.pos == row.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [row.lemma]
        let unote = base?.usageNotes ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: enrichCardsKn([], pos: row.pos), reading: romAuto,
                subpos: row.features.lowercased().replacingOccurrences(of: ";", with: " "),
                morphemes: [MorphemePiece(form: raw, gloss: short, role: row.pos)],
                paradigm: row.pos == "verb" ? knParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func peelKannadaMorphology(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        var st = PeelState(work: norm)
        peelOuterCliticKn(&st)
        if !st.trailMorphs.isEmpty, let sp = KnGrammarRules.closedKn[st.work] {
            return buildCliticClosedEntry(raw, rom: rom, st: st, sp: sp)
        }
        if let e = peelCopulaAdvKn(raw, rom: rom, st: st) { return e }
        if let e = peelCasePluralKn(raw, rom: rom, st: &st) { return e }
        return peelVerbEndingsKn(raw, rom: rom, st: st)
    }

    private func peelOuterCliticKn(_ st: inout PeelState) {
        for cl in KnGrammarRules.cliticsKn {
            guard let stV = V2GrammarPackHelper.scalarStripSuffix(st.work, cl.matra, minStemScalars: 3) else {
                continue
            }
            for restore in ["\(stV)ು", "\(stV)ೆ", stV] {
                let known =
                    KnGrammarRules.closedKn[restore] != nil
                    || KnGrammarRules.irregVerbsKn[restore] != nil
                    || KnGrammarRules.fusedPronKn[restore] != nil
                    || !knLex(restore).isEmpty
                if known {
                    st.work = restore
                    st.trailMorphs.insert(MorphemePiece(form: cl.display, gloss: cl.gloss, role: cl.role), at: 0)
                    st.trailCards.append(cl.cardId)
                    if cl.role == "q_clitic" { st.feats["q"] = "yes" }
                    return
                }
            }
        }
    }

    private func buildCliticClosedEntry(
        _ raw: String, rom: String, st: PeelState, sp: KnGrammarRules.ClosedSpec
    ) -> UniversalEntry {
        let cl = helper.cardsForIds([sp.cardId] + st.trailCards)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                morphemes: [MorphemePiece(form: st.work, gloss: sp.gloss, role: sp.pos)] + st.trailMorphs,
                features: st.feats, meta: V2NotesConcepts(extraConcepts: ["core:clitic"])
            )
        )
    }

    private func peelCopulaAdvKn(_ raw: String, rom: String, st: PeelState) -> UniversalEntry? {
        for rule in KnGrammarRules.copSuffixesKn {
            guard let stripped = V2GrammarPackHelper.scalarStripSuffix(st.work, rule.suffix, minStemScalars: 2)
            else { continue }
            let baseStem = stripped + (rule.suffix == "ದಲ್ಲ" ? "ದ" : "")
            guard let bCp = restoreKnNounStem(baseStem) else { continue }
            let outP = rule.outPos == "adv" ? "adv" : bCp.pos
            let cidCp: String
            if outP == "adv" {
                cidCp = "kn:pos:adv"
            } else if rule.label.contains("NOT") {
                cidCp = "kn:verb:neg"
            } else {
                cidCp = "kn:tense:nonpast"
            }
            let cl = enrichCardsKn(helper.cardsForIds([cidCp] + st.trailCards), pos: outP)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: bCp.lemma, pos: outP, shortGloss: bCp.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(bCp.senses, limit: 3), cards: cl,
                    reading: rom, subpos: rule.label,
                    morphemes: [
                        MorphemePiece(form: bCp.surf, gloss: bCp.shortGloss, role: bCp.pos),
                        MorphemePiece(form: rule.display, gloss: rule.label, role: "copula")
                    ] + st.trailMorphs,
                    features: st.feats,
                    meta: V2NotesConcepts(usageNotes: bCp.usageNotes, extraNote: bCp.usageNotes)
                )
            )
        }
        return nil
    }

    private func peelCasePluralKn(_ raw: String, rom: String, st: inout PeelState) -> UniversalEntry? {
        var cur = st.work
        var caseM: MorphemePiece?
        for cr in KnGrammarRules.caseSuffixesKn {
            guard let stC = V2GrammarPackHelper.scalarStripSuffix(cur, cr.suffix, minStemScalars: 2) else { continue }
            if cr.suffix == "ೇಲಿ" && restoreKnNounStem("\(stC)ೆ") != nil {
                cur = "\(stC)ೆ"
                caseM = MorphemePiece(form: "ಏಲಿ", gloss: cr.gloss, role: "case")
                st.feats["case"] = "loc"
                st.feats["register"] = "spoken"
                st.trailCards.insert(cr.cardId, at: 0)
                break
            }
            let hasPlStem = Self.plCaseStems.contains { V2GrammarPackHelper.scalarHasSuffix(stC, $0) }
            if hasPlStem || restoreKnNounStem(stC) != nil {
                cur = stC
                caseM = MorphemePiece(form: cr.suffix, gloss: cr.gloss, role: "case")
                st.feats["case"] = cr.tag
                st.trailCards.insert(cr.cardId, at: 0)
                break
            }
        }
        let (nextCur, nextCase, plM) = peelPluralKn(cur: cur, caseM: caseM, st: &st)
        cur = nextCur
        caseM = nextCase
        guard caseM != nil || plM != nil || !st.trailMorphs.isEmpty,
            let baseN = restoreKnNounStem(cur)
        else { return nil }
        var mList = [MorphemePiece(form: baseN.surf, gloss: baseN.shortGloss, role: baseN.pos)]
        if let plM { mList.append(plM) }
        if let caseM { mList.append(caseM) }
        mList.append(contentsOf: st.trailMorphs)
        let cl = enrichCardsKn(helper.cardsForIds(st.trailCards), pos: baseN.pos)
        let subS = [plM, caseM].compactMap { $0?.gloss }.joined(separator: " + ")
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: baseN.lemma, pos: baseN.pos, shortGloss: baseN.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(baseN.senses, limit: 3), cards: cl,
                reading: rom, subpos: subS, morphemes: mList, features: st.feats,
                meta: V2NotesConcepts(
                    usageNotes: baseN.usageNotes, extraNote: baseN.usageNotes,
                    extraConcepts: ["kn:seven_cases_vibhakti"]
                )
            )
        )
    }

    private func peelPluralKn(
        cur: String, caseM: MorphemePiece?, st: inout PeelState
    ) -> (String, MorphemePiece?, MorphemePiece?) {
        for pr in KnGrammarRules.pluralSuffixesKn {
            guard let nextCur = V2GrammarPackHelper.scalarStripSuffix(cur, pr.suffix, minStemScalars: 2) else {
                continue
            }
            if pr.suffix == "ರ" && caseM == nil && restoreKnNounStem(nextCur) != nil {
                st.feats["case"] = "gen"
                st.trailCards.insert("kn:case:gen_loc", at: 0)
                return (nextCur, MorphemePiece(form: "ರ", gloss: "human gen./pl. (-ರ)", role: "case"), nil)
            }
            if restoreKnNounStem(nextCur) != nil {
                st.feats["num"] = "pl"
                st.trailCards.insert("kn:plural:galu_aru", at: 0)
                return (nextCur, caseM, MorphemePiece(form: pr.display, gloss: pr.gloss, role: "plural"))
            }
        }
        return (cur, caseM, nil)
    }

    private func peelVerbEndingsKn(_ raw: String, rom: String, st: PeelState) -> UniversalEntry? {
        for vr in KnGrammarRules.verbEndingsKn {
            guard let stem = V2GrammarPackHelper.scalarStripSuffix(st.work, vr.suffix, minStemScalars: 1),
                let vLem = findKnVerbLemma(stem)
            else { continue }
            let cl = enrichCardsKn(helper.cardsForIds([vr.cardId] + st.trailCards), pos: "verb")
            var mergedFeats = vr.features
            for (k, v) in st.feats { mergedFeats[k] = v }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: vLem.lemma, pos: "verb", shortGloss: vLem.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(vLem.senses, limit: 3), cards: cl,
                    reading: rom, subpos: vr.label,
                    morphemes: [
                        MorphemePiece(form: vLem.surf, gloss: vLem.shortGloss, role: "verb_root"),
                        MorphemePiece(form: vr.suffix, gloss: vr.label, role: "ending")
                    ] + st.trailMorphs,
                    features: mergedFeats, paradigm: knParadigm(vLem.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: vLem.usageNotes, extraNote: vLem.usageNotes,
                        extraConcepts: ["kn:tense_png_chains"]
                    )
                )
            )
        }
        return nil
    }
}
