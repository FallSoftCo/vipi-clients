import Foundation

/// Offline Malayalam (`ml`, മലയാളം + ISO-15919) grammar & concept-graph analyzer backed by
/// `vipi-grammar-db-2`.
final class MlGrammarAnalyzer: V2GrammarAnalyzing {
    private struct PeelState {
        var work: String
        var trailMorphs: [MorphemePiece] = []
        var trailCards: [String] = []
        var feats: [String: String] = [:]
    }

    private struct StemMatch {
        let prio: Int
        let idx: Int
        let row: GrammarLexRow
        let geminated: Bool
    }

    private static let fallbackCards: [String: String] = [
        "prep": "ml:case:gen_loc", "pron": "ml:pron:clusivity", "det": "ml:pron:clusivity",
        "conj": "ml:conj:core", "conj_sub": "ml:conj:core", "part": "ml:part:clitics",
        "adj": "ml:pos:adj", "adv": "ml:pos:adv", "intj": "ml:pos:adv",
        "propn": "ml:pos:propn_num", "num": "ml:pos:propn_num",
        "aux": "ml:verb:copula_split", "verb": "ml:verb:zero_png"
    ]
    private static let chilluRev: [(String, String)] = [
        ("ന", "ൻ"), ("ള", "ൾ"), ("ര", "ർ"), ("ല", "ൽ"), ("ണ", "ൺ")
    ]
    private static let nominalPos: Set<String> = ["noun", "propn", "num", "pron", "adj"]
    private static let directLexPos: Set<String> = ["noun", "adj", "adv", "prep", "propn", "num"]
    private static let attrPos: Set<String> = ["noun", "propn", "adj"]
    private static let fusedCases = ["acc", "dat", "gen", "soc", "inst"]
    private static let plCaseStems = ["കൾ", "ക്കൾ", "മാർ", "കള", "ക്കള", "മാര"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func mlLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexIndic(norm, closedFreqCap: 1500)
    }

    private func mlInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = tokenizeMalayalam(text)
        let wIdxsInPieces = rawPieces.indices.filter {
            rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok"
        }
        var pieceToOrd: [Int: Int] = [:]
        for (ord, pi) in wIdxsInPieces.enumerated() { pieceToOrd[pi] = ord }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                let ascii = MlGrammarRules.translateMalayalamDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "ml:pos:propn_num", includeReading: true)
                )
            default:
                let wOrd = pieceToOrd[pi] ?? 0
                let prevW = wOrd > 0 ? rawPieces[wIdxsInPieces[wOrd - 1]].raw : ""
                tokens.append(resolveMlWordToken(piece, prevW: prevW, regFlags: &regFlags))
            }
        }
        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { MlGrammarRules.foldMl(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined)
        let constructions = MlGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let regStatus: String
        if !regFlags.isEmpty {
            regStatus = "chat_slang_detected"
        } else if lemsSeen.contains("താങ്കൾ") {
            regStatus = "formal_thankal"
        } else if lemsSeen.contains("നിങ്ങൾ") {
            regStatus = "polite_ningal"
        } else {
            regStatus = "standard"
        }
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func tokenizeMalayalam(_ text: String) -> [V2RawPiece] {
        helper.scanStandardChunks(text, chunkRegex: MlGrammarRules.tokenRegexMl) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: MlGrammarRules.punctRegexMl) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: MlGrammarRules.numRegexMl) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: MlGrammarRules.mlCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }
    }

    private func resolveMlWordToken(
        _ piece: V2RawPiece, prevW: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = MlGrammarRules.foldMl(piece.raw)
        let rm = helper.store.registerMarkers[norm]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let prim = analyzeWord(piece.raw, prevRaw: prevW) ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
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
                senses: [rm.note], cards: helper.cards("ml:polite:chat"),
                reading: MlGrammarRules.romanizeMl(raw), subpos: vLow,
                morphemes: [MorphemePiece(form: raw, gloss: short, role: "chat")],
                features: ["register": vLow],
                meta: V2NotesConcepts(
                    extraNote: rm.note, extraConcepts: ["core:register", "core:discourse_marker"]
                )
            )
        )
    }

    private func mlParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [
                "citation": lemma,
                "png_agreement": "ZERO (identical for all persons!)"
            ]
            if let st = V2GrammarPackHelper.scalarStripSuffix(lemma, "ുക", minStemScalars: 2) {
                out["present_all_persons"] = "\(st)ുന്നു"
                out["future_all_persons"] = "\(st)ും"
            }
            return out
        }
    }

    private func enrichCardsMl(_ initial: [UniversalCard], norm: String, pos: String) -> [UniversalCard] {
        var out = initial
        var seen = Set(out.map(\.cardId))
        if out.isEmpty {
            let cid = Self.fallbackCards[pos] ?? "ml:pos:noun"
            if let card = helper.store.cards[cid] {
                seen.insert(cid)
                out.append(card)
            }
        }
        let hasChillu = norm.unicodeScalars.contains(where: { MlGrammarRules.chilluSet.contains($0) })
        if hasChillu && !seen.contains("ml:ortho:chillu"), let card = helper.store.cards["ml:ortho:chillu"] {
            out.append(card)
        }
        return out
    }

    private func restoreMlNounStem(_ st: String, strippedTt: Bool = false) -> (GrammarLexRow, Bool)? {
        let scLen = st.unicodeScalars.count
        var cands: [(String, Bool)] = strippedTt ? [("\(st)ം", true)] : []
        let hasTt =
            V2GrammarPackHelper.scalarHasSuffix(st, "ട്ട")
            || V2GrammarPackHelper.scalarHasSuffix(st, "ട്ട്")
        if scLen >= 3 && hasTt {
            cands.append(("\(V2GrammarPackHelper.scalarDropLast(st, 3))ട്", true))
        }
        if scLen >= 3 && V2GrammarPackHelper.scalarHasSuffix(st, "റ്റ") {
            cands.append(("\(V2GrammarPackHelper.scalarDropLast(st, 3))റ്", true))
        }
        cands.append(("\(st)്", false))
        cands.append((st, false))
        if !strippedTt { cands.append(("\(st)ം", true)) }
        for (chB, chC) in Self.chilluRev where scLen >= 2 && V2GrammarPackHelper.scalarHasSuffix(st, chB) {
            cands.append((V2GrammarPackHelper.scalarDropLast(st, 1) + chC, false))
        }
        var matches: [StemMatch] = []
        for (idx, (cand, gem)) in cands.enumerated() {
            guard let hit = mlLex(MlGrammarRules.foldMl(cand)).first(where: { Self.nominalPos.contains($0.pos) })
            else { continue }
            let prio = (strippedTt && idx == 0) ? -1 : hit.freqRank
            matches.append(StemMatch(prio: prio, idx: idx, row: hit, geminated: gem))
        }
        guard let best = matches.min(by: { ($0.prio, $0.idx) < ($1.prio, $1.idx) }) else { return nil }
        return (best.row, best.geminated)
    }

    private func findMlVerbLemma(_ st: String) -> GrammarLexRow? {
        let scLen = st.unicodeScalars.count
        var cands = ["\(st)ുക", "\(st)ിക", "\(st)ക്കുക", st]
        if scLen >= 3 && V2GrammarPackHelper.scalarHasSuffix(st, "യ്") {
            cands.append("\(st)യുക")
            cands.append("\(V2GrammarPackHelper.scalarDropLast(st, 2))യുക")
        }
        if scLen >= 3 && V2GrammarPackHelper.scalarHasSuffix(st, "ക്ക") {
            cands.append("\(st)ുക")
            cands.append("\(V2GrammarPackHelper.scalarDropLast(st, 3))ക്കുക")
        }
        if scLen >= 3 && V2GrammarPackHelper.scalarHasSuffix(st, "ച്ച") {
            let base = V2GrammarPackHelper.scalarDropLast(st, 3)
            cands.append(contentsOf: ["\(base)ക്കുക", "\(base)യ്ക്കുക", "\(base)യുക"])
        }
        if scLen >= 3 && V2GrammarPackHelper.scalarHasSuffix(st, "ഞ്ഞ") {
            cands.append("\(V2GrammarPackHelper.scalarDropLast(st, 3))യുക")
        }
        if scLen >= 3 && V2GrammarPackHelper.scalarHasSuffix(st, "ത്ത") {
            cands.append("\(V2GrammarPackHelper.scalarDropLast(st, 3))ക്കുക")
            cands.append("\(st)ുക")
        }
        if scLen >= 3 && V2GrammarPackHelper.scalarHasSuffix(st, "ന്ന") {
            let base = V2GrammarPackHelper.scalarDropLast(st, 3)
            cands.append(contentsOf: ["\(base)ൽക്കുക", "\(base)ല്കുക", "\(base)യുക"])
        }
        if scLen >= 2 && V2GrammarPackHelper.scalarHasSuffix(st, "ത") { cands.append("\(st)ുക") }
        if scLen >= 2 && V2GrammarPackHelper.scalarHasSuffix(st, "യ") {
            cands.append(contentsOf: ["\(st)്യുക", "\(st)ുക"])
        }
        for c in cands {
            if let hit = mlLex(MlGrammarRules.foldMl(c)).first(where: { $0.pos == "verb" || $0.pos == "aux" }) {
                return hit
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String, prevRaw: String) -> UniversalEntry? {
        let norm = MlGrammarRules.foldMl(raw)
        let romAuto = MlGrammarRules.romanizeMl(raw)
        if norm == "എന്നാൽ" && prevRaw.isEmpty {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "എന്നാൽ", pos: "adv", shortGloss: "however / but",
                    senses: ["discourse connector ‘however / on the other hand’"],
                    cards: enrichCardsMl(helper.cards("ml:conj:core"), norm: norm, pos: "adv"),
                    reading: romAuto, subpos: "discourse",
                    morphemes: [MorphemePiece(form: raw, gloss: "however", role: "adv")]
                )
            )
        }
        if let sp = MlGrammarRules.fusedPronMl[norm] {
            return buildFusedPronEntry(raw, norm: norm, rom: romAuto, sp: sp)
        }
        if let sp = MlGrammarRules.irregVerbsMl[norm] {
            return buildIrregVerbEntry(raw, norm: norm, rom: romAuto, sp: sp)
        }
        if let sp = MlGrammarRules.closedMl[norm] {
            return buildClosedEntry(raw, norm: norm, rom: romAuto, sp: sp)
        }
        let lexAll = mlLex(norm)
        let inflAll = mlInfl(norm)
        let bestLex = lexAll.first
        let bestInfl = inflAll.first
        if let b = bestLex, bestInfl == nil || b.freqRank <= 30000 || Self.directLexPos.contains(b.pos) {
            return buildDirectLexEntry(raw, norm: norm, romAuto: romAuto, row: b)
        }
        if let peeled = peelMalayalamMorphology(raw, norm: norm, rom: romAuto) { return peeled }
        return bestInfl.map { buildInflEntry(raw, norm: norm, romAuto: romAuto, row: $0) }
    }

    private func buildFusedPronEntry(
        _ raw: String, norm: String, rom: String, sp: MlGrammarRules.FusedPronSpec
    ) -> UniversalEntry {
        let cl = enrichCardsMl(helper.cards(sp.card1, sp.card2), norm: norm, pos: sp.pos)
        var fd: [String: String] = [:]
        for kc in Self.fusedCases where sp.subpos.contains(kc) { fd["case"] = kc }
        if sp.subpos.contains("incl") {
            fd["clusivity"] = "incl"
        } else if sp.subpos.contains("excl") {
            fd["clusivity"] = "excl"
        }
        if sp.subpos.contains("formal") {
            fd["polite"] = "thankal"
        } else if sp.subpos.contains("hon") {
            fd["polite"] = "ningal"
        }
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
                    extraNote: "Inflected Malayalam pronoun of \(sp.lemma) (\(sp.subpos)).",
                    extraConcepts: fd["polite"] != nil ? ["ml:thankal_ningal_politeness"] : []
                )
            )
        )
    }

    private func buildIrregVerbEntry(
        _ raw: String, norm: String, rom: String, sp: MlGrammarRules.IrregVerbSpec
    ) -> UniversalEntry {
        let cl = enrichCardsMl(helper.cards(sp.cardId), norm: norm, pos: sp.pos)
        let u1 = helper.firstUsageNote(mlLex(sp.lemma))
        let unote = u1.isEmpty ? helper.firstUsageNote(mlLex(norm)) : u1
        let extra = sp.features["png_agreement"] == "none" ? ["ml:zero_verb_png_agreement"] : []
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)],
                features: sp.features,
                paradigm: (sp.pos == "verb" || sp.pos == "aux") ? mlParadigm(sp.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    conceptPos: sp.pos == "aux" ? "verb" : sp.pos, extraConcepts: extra
                )
            )
        )
    }

    private func buildClosedEntry(
        _ raw: String, norm: String, rom: String, sp: MlGrammarRules.ClosedSpec
    ) -> UniversalEntry {
        let cl = enrichCardsMl(helper.cards(sp.cardId), norm: norm, pos: sp.pos)
        let u1 = helper.firstUsageNote(mlLex(norm))
        let unote = u1.isEmpty ? helper.firstUsageNote(mlLex(sp.lemma)) : u1
        var fd: [String: String] = [:]
        if sp.lemma == "നമ്മൾ" || sp.lemma == "നാം" {
            fd["clusivity"] = "incl"
        } else if sp.lemma == "ഞങ്ങൾ" {
            fd["clusivity"] = "excl"
        }
        if sp.lemma == "താങ്കൾ" {
            fd["polite"] = "thankal"
        } else if sp.lemma == "നിങ്ങൾ" {
            fd["polite"] = "ningal"
        }
        var morphs = [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)]
        if norm == "സുഖമാണോ" {
            morphs = [
                MorphemePiece(form: "സുഖം", gloss: "well-being", role: "noun"),
                MorphemePiece(form: "ആണ്", gloss: "is", role: "copula"),
                MorphemePiece(form: "ഓ", gloss: "Q?", role: "q_clitic")
            ]
            fd["q"] = "yes"
        } else if norm == "കുഴപ്പമില്ല" {
            morphs = [
                MorphemePiece(form: "കുഴപ്പം", gloss: "trouble", role: "noun"),
                MorphemePiece(form: "ഇല്ല", gloss: "none", role: "neg")
            ]
            fd["neg"] = "yes"
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                morphemes: morphs, features: fd,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func buildDirectLexEntry(
        _ raw: String, norm: String, romAuto: String, row: GrammarLexRow
    ) -> UniversalEntry {
        helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses, limit: 3),
                cards: enrichCardsMl([], norm: norm, pos: row.pos),
                reading: row.reading.isEmpty ? romAuto : row.reading, subpos: row.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)],
                features: row.pos == "verb" ? ["png_agreement": "none"] : [:],
                paradigm: row.pos == "verb" ? mlParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func buildInflEntry(
        _ raw: String, norm: String, romAuto: String, row: GrammarInflRow
    ) -> UniversalEntry {
        let lemRows = mlLex(MlGrammarRules.foldMl(row.lemma))
        let base = lemRows.first(where: { $0.pos == row.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [row.lemma]
        let unote = base?.usageNotes ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: enrichCardsMl([], norm: norm, pos: row.pos), reading: romAuto,
                subpos: row.features.lowercased().replacingOccurrences(of: ";", with: " "),
                morphemes: [MorphemePiece(form: raw, gloss: short, role: row.pos)],
                features: row.pos == "verb" ? ["png_agreement": "none"] : [:],
                paradigm: row.pos == "verb" ? mlParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func peelMalayalamMorphology(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        var st = PeelState(work: norm)
        peelOuterEncliticMl(&st)
        if !st.trailMorphs.isEmpty, let e = resolveEncliticBaseMl(raw, norm: norm, rom: rom, st: st) {
            return e
        }
        if let e = peelDerivMl(raw, norm: norm, rom: rom, st: st) { return e }
        if let e = peelCasePluralMl(raw, norm: norm, rom: rom, st: &st) { return e }
        if let e = peelVerbEndingsMl(raw, norm: norm, rom: rom, st: st) { return e }
        return peelAttributiveStemMl(raw, norm: norm, rom: rom, st: st)
    }

    private func peelOuterEncliticMl(_ st: inout PeelState) {
        if let stripped = V2GrammarPackHelper.scalarStripSuffix(st.work, "യാണെന്ന്", minStemScalars: 1) {
            st.work = stripped
            st.trailMorphs.insert(
                contentsOf: [
                    MorphemePiece(form: "ആണ്", gloss: "is (copula)", role: "copula"),
                    MorphemePiece(form: "എന്ന്", gloss: "that (quot.)", role: "comp")
                ],
                at: 0
            )
            st.trailCards.append(contentsOf: ["ml:verb:copula_split", "ml:conj:core"])
            return
        }
        for enc in MlGrammarRules.encliticsMl {
            guard let stE = V2GrammarPackHelper.scalarStripSuffix(st.work, enc.suffix, minStemScalars: 2),
                let matched = matchEncliticStemMl(stE, encSuf: enc.suffix)
            else { continue }
            st.work = matched
            st.trailMorphs.insert(MorphemePiece(form: enc.display, gloss: enc.gloss, role: enc.role), at: 0)
            st.trailCards.append(enc.cardId)
            if enc.role.contains("q") { st.feats["q"] = "yes" }
            if enc.role.contains("neg") { st.feats["neg"] = "yes" }
            return
        }
    }

    private func matchEncliticStemMl(_ stE: String, encSuf: String) -> String? {
        var cands = [stE]
        if V2GrammarPackHelper.scalarHasPrefix(encSuf, "മ") || V2GrammarPackHelper.scalarHasPrefix(encSuf, "വ") {
            cands.insert("\(stE)ം", at: 0)
        }
        cands.append("\(stE)്")
        cands.append("\(stE)ു")
        if V2GrammarPackHelper.scalarHasSuffix(stE, "ന") {
            cands.append("\(V2GrammarPackHelper.scalarDropLast(stE, 1))ൻ")
        }
        if V2GrammarPackHelper.scalarHasSuffix(stE, "ള") {
            cands.append("\(V2GrammarPackHelper.scalarDropLast(stE, 1))ൾ")
        }
        if V2GrammarPackHelper.scalarHasSuffix(stE, "ര") {
            cands.append("\(V2GrammarPackHelper.scalarDropLast(stE, 1))ർ")
        }
        if V2GrammarPackHelper.scalarHasSuffix(stE, "ല") {
            cands.append("\(V2GrammarPackHelper.scalarDropLast(stE, 1))ൽ")
        }
        return cands.first { c in
            MlGrammarRules.closedMl[c] != nil
                || MlGrammarRules.irregVerbsMl[c] != nil
                || MlGrammarRules.fusedPronMl[c] != nil
                || !mlLex(c).isEmpty
                || V2GrammarPackHelper.scalarHasSuffix(c, "ുക")
        }
    }

    private func resolveEncliticBaseMl(
        _ raw: String, norm: String, rom: String, st: PeelState
    ) -> UniversalEntry? {
        if let sp = MlGrammarRules.closedMl[st.work] {
            let cl = enrichCardsMl(helper.cardsForIds([sp.cardId] + st.trailCards), norm: norm, pos: sp.pos)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: st.work, gloss: sp.gloss, role: sp.pos)] + st.trailMorphs,
                    features: st.feats, meta: V2NotesConcepts(extraConcepts: ["core:clitic"])
                )
            )
        }
        if let sp = MlGrammarRules.irregVerbsMl[st.work] {
            let cl = enrichCardsMl(helper.cardsForIds([sp.cardId] + st.trailCards), norm: norm, pos: sp.pos)
            var merged = sp.features
            for (k, v) in st.feats { merged[k] = v }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: st.work, gloss: sp.gloss, role: sp.pos)] + st.trailMorphs,
                    features: merged, paradigm: mlParadigm(sp.lemma),
                    meta: V2NotesConcepts(extraConcepts: ["ml:zero_verb_png_agreement"])
                )
            )
        }
        guard let b = mlLex(st.work).first else { return nil }
        var fd: [String: String] = b.pos == "verb" ? ["png_agreement": "none"] : [:]
        for (k, v) in st.feats { fd[k] = v }
        let cidD = (b.pos == "verb" && V2GrammarPackHelper.scalarHasSuffix(st.work, "ുക")) ? "ml:aspect:prog_perf" : ""
        let cl = enrichCardsMl(helper.cardsForIds([cidD] + st.trailCards), norm: norm, pos: b.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl, reading: rom,
                subpos: st.trailMorphs.map(\.form).joined(separator: " + "),
                morphemes: [MorphemePiece(form: b.surf, gloss: b.shortGloss, role: b.pos)] + st.trailMorphs,
                features: fd, paradigm: b.pos == "verb" ? mlParadigm(b.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes, extraNote: b.usageNotes,
                    extraConcepts: [b.pos == "verb" ? "ml:zero_verb_png_agreement" : "core:clitic"]
                )
            )
        )
    }

    private func peelDerivMl(_ raw: String, norm: String, rom: String, st: PeelState) -> UniversalEntry? {
        for dr in MlGrammarRules.derivSuffixesMl {
            guard let stripped = V2GrammarPackHelper.scalarStripSuffix(st.work, dr.suffix, minStemScalars: 2),
                let resD = restoreMlNounStem(stripped, strippedTt: V2GrammarPackHelper.scalarHasPrefix(dr.suffix, "മ"))
            else { continue }
            let bD = resD.0
            let cidD = dr.outPos == "adv" ? "ml:pos:adv" : "ml:pos:adj"
            let cl = enrichCardsMl(helper.cardsForIds([cidD] + st.trailCards), norm: norm, pos: dr.outPos)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: bD.lemma, pos: dr.outPos, shortGloss: bD.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(bD.senses, limit: 3), cards: cl,
                    reading: rom, subpos: dr.label,
                    morphemes: [
                        MorphemePiece(form: bD.surf, gloss: bD.shortGloss, role: bD.pos),
                        MorphemePiece(form: dr.display, gloss: dr.label, role: "deriv")
                    ] + st.trailMorphs,
                    features: st.feats,
                    meta: V2NotesConcepts(usageNotes: bD.usageNotes, extraNote: bD.usageNotes)
                )
            )
        }
        return nil
    }

    private func peelCasePluralMl(
        _ raw: String, norm: String, rom: String, st: inout PeelState
    ) -> UniversalEntry? {
        var cur = st.work
        var caseM: MorphemePiece?
        var plM: MorphemePiece?
        var isTtCase = false
        for cr in MlGrammarRules.caseSuffixesMl {
            guard let stC = V2GrammarPackHelper.scalarStripSuffix(cur, cr.suffix, minStemScalars: 2) else { continue }
            let ttFlag = V2GrammarPackHelper.scalarHasPrefix(cr.suffix, "ത്ത")
            let hasPlStem = Self.plCaseStems.contains { V2GrammarPackHelper.scalarHasSuffix(stC, $0) }
            if hasPlStem || restoreMlNounStem(stC, strippedTt: ttFlag) != nil {
                cur = stC
                isTtCase = ttFlag
                caseM = MorphemePiece(form: cr.suffix, gloss: cr.gloss, role: "case")
                st.feats["case"] = cr.tag
                st.trailCards.insert(cr.cardId, at: 0)
                break
            }
        }
        for pr in MlGrammarRules.pluralSuffixesMl {
            guard let stripped = V2GrammarPackHelper.scalarStripSuffix(cur, pr.suffix, minStemScalars: 2) else {
                continue
            }
            let candP = stripped + pr.repl
            if restoreMlNounStem(candP) != nil {
                cur = candP
                isTtCase = false
                plM = MorphemePiece(form: pr.display, gloss: "plural (-\(pr.display))", role: "plural")
                st.feats["num"] = "pl"
                st.trailCards.insert("ml:pos:noun", at: 0)
                break
            }
        }
        guard caseM != nil || plM != nil || !st.trailMorphs.isEmpty,
            let (baseN, gem) = restoreMlNounStem(cur, strippedTt: isTtCase)
        else { return nil }
        if gem {
            st.feats["sandhi"] = "gemination"
            st.trailCards.insert("ml:sandhi:gemination", at: 0)
        }
        var mList = [MorphemePiece(form: baseN.surf, gloss: baseN.shortGloss, role: baseN.pos)]
        if let plM { mList.append(plM) }
        if let caseM { mList.append(caseM) }
        mList.append(contentsOf: st.trailMorphs)
        let cl = enrichCardsMl(helper.cardsForIds(st.trailCards), norm: norm, pos: baseN.pos)
        let subJoin = [plM, caseM].compactMap { $0?.gloss }.joined(separator: " + ")
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: baseN.lemma, pos: baseN.pos, shortGloss: baseN.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(baseN.senses, limit: 3), cards: cl, reading: rom,
                subpos: subJoin.isEmpty ? baseN.subpos : subJoin, morphemes: mList, features: st.feats,
                meta: V2NotesConcepts(
                    usageNotes: baseN.usageNotes, extraNote: baseN.usageNotes,
                    extraConcepts: ["ml:seven_cases_sandhi"]
                )
            )
        )
    }

    private func peelVerbEndingsMl(
        _ raw: String, norm: String, rom: String, st: PeelState
    ) -> UniversalEntry? {
        for vr in MlGrammarRules.verbEndingsMl {
            guard let stem = V2GrammarPackHelper.scalarStripSuffix(st.work, vr.suffix, minStemScalars: 1),
                let vLem = findMlVerbLemma(stem)
            else { continue }
            let cl = enrichCardsMl(helper.cardsForIds([vr.cardId] + st.trailCards), norm: norm, pos: "verb")
            var merged = vr.features
            for (k, v) in st.feats { merged[k] = v }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: vLem.lemma, pos: "verb", shortGloss: vLem.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(vLem.senses, limit: 3), cards: cl,
                    reading: rom, subpos: vr.label,
                    morphemes: [
                        MorphemePiece(form: vLem.surf, gloss: vLem.shortGloss, role: "verb_stem"),
                        MorphemePiece(form: vr.suffix, gloss: vr.label, role: "ending")
                    ] + st.trailMorphs,
                    features: merged, paradigm: mlParadigm(vLem.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: vLem.usageNotes, extraNote: vLem.usageNotes,
                        extraConcepts: ["ml:zero_verb_png_agreement"]
                    )
                )
            )
        }
        return nil
    }

    private func peelAttributiveStemMl(
        _ raw: String, norm: String, rom: String, st: PeelState
    ) -> UniversalEntry? {
        let strippedA =
            V2GrammarPackHelper.scalarHasSuffix(st.work, "ാ")
            ? V2GrammarPackHelper.scalarDropLast(st.work, 1) : ""
        let cands = [
            ("\(st.work)ം", "attributive stem (-ം dropped)"),
            (strippedA, "attributive stem")
        ]
        for (attrCand, attrLbl) in cands where attrCand.unicodeScalars.count >= 3 {
            guard let bA = mlLex(MlGrammarRules.foldMl(attrCand)).first(where: { Self.attrPos.contains($0.pos) })
            else { continue }
            let cl = enrichCardsMl(helper.cardsForIds(st.trailCards), norm: norm, pos: bA.pos)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: bA.lemma, pos: bA.pos, shortGloss: bA.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(bA.senses, limit: 3), cards: cl,
                    reading: rom, subpos: attrLbl,
                    morphemes: [MorphemePiece(form: raw, gloss: bA.shortGloss, role: bA.pos)] + st.trailMorphs,
                    features: st.feats,
                    meta: V2NotesConcepts(usageNotes: bA.usageNotes, extraNote: bA.usageNotes)
                )
            )
        }
        return nil
    }
}
