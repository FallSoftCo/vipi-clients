import Foundation

/// Offline Welsh (`cy`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class CyGrammarAnalyzer: V2GrammarAnalyzing {
    private static let mutablePos: Set<String> = ["noun", "adj", "verb", "propn"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let artPrevs: Set<String> = ["y", "yr", "'r"]
    private static let nmCtxPrevs: Set<String> = ["fy", "ym", "yng"]
    private static let amCtxPrevs: Set<String> = ["a", "â", "gyda", "tri", "chwe"]
    private static let knownSmOverrides: Set<String> = [
        "gi", "gath", "fawr", "fach", "dref", "dda", "ddrwg", "ardd", "gar", "goffi", "funud", "fwrdd",
        "fod", "fynd", "falch", "brydferth", "barod", "gwaith", "gaerdydd", "nghaerdydd", "nhy", "nhŷ", "mrawd"
    ]
    private static let iSubjPrevs: Set<String> = [
        "es", "des", "gwnes", "gwela", "gwelais", "prynais", "gen", "arna", "wrtha", "dywedais"
    ]
    private static let iSubjNexts: Set<String> = ["'n", "yn", "wedi", "ddim", "eisiau", "di", "yma"]
    private static let ynPrepNexts: Set<String> = [
        "y", "yr", "'r", "nhŷ", "nhy", "nghaerdydd", "mangor", "fy", "dy", "ei", "ein", "eich", "eu", "hyn", "hynny"
    ]
    private static let verbStemAdds = ["", "u", "i", "io", "o", "a", "ed", "d"]

    private struct MutLexHit {
        let freqRank: Int
        let idx: Int
        let row: GrammarLexRow
        let cand: CyGrammarRules.MutationCand
    }

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func cyLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func cyInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 20)
    }

    private func tokenizeCy(_ text: String) -> [V2RawPiece] {
        helper.scanStandardChunks(text, chunkRegex: CyGrammarRules.tokenRegexCy) { v, st, en in
            if GrammarTextHelpers.matchesEntire(v, regex: CyGrammarRules.punctRegex) {
                return [V2RawPiece(kind: "punct", raw: v, startUtf16: st, endUtf16: en)]
            }
            if GrammarTextHelpers.matchesEntire(v, regex: CyGrammarRules.numRegex) {
                return [V2RawPiece(kind: "num_tok", raw: v, startUtf16: st, endUtf16: en)]
            }
            if V2GrammarPackHelper.containsMatch(v, regex: CyGrammarRules.letterRegex) {
                return self.splitWelshClitic(v, st: st, en: en)
            }
            return [V2RawPiece(kind: "other", raw: v, startUtf16: st, endUtf16: en)]
        }
    }

    private func splitWelshClitic(_ v: String, st: Int, en: Int) -> [V2RawPiece] {
        let lowV = v.replacingOccurrences(of: "’", with: "'").lowercased()
        if lowV != "su'mae" {
            for csuf in CyGrammarRules.cliticSplitOrder where lowV.hasSuffix(csuf) && v.count > csuf.count {
                let basePart = String(v.dropLast(csuf.count))
                let cliticPart = String(v.suffix(csuf.count))
                let bl = basePart.utf16.count
                let cl = cliticPart.utf16.count
                return [
                    V2RawPiece(kind: "word", raw: basePart, startUtf16: st, endUtf16: st + bl),
                    V2RawPiece(kind: "word", raw: cliticPart, startUtf16: st + bl, endUtf16: st + bl + cl)
                ]
            }
        }
        return [V2RawPiece(kind: "word", raw: v, startUtf16: st, endUtf16: en)]
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = tokenizeCy(text)
        let wIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var p2ord: [Int: Int] = [:]
        for (ord, pi) in wIdxs.enumerated() { p2ord[pi] = ord }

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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "cy:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevLow =
                    wo > 0 ? rawPieces[wIdxs[wo - 1]].raw.replacingOccurrences(of: "’", with: "'").lowercased() : ""
                let nextLow =
                    wo + 1 < wIdxs.count
                    ? rawPieces[wIdxs[wo + 1]].raw.replacingOccurrences(of: "’", with: "'").lowercased() : ""
                let rm = helper.store.registerMarkers[CyGrammarRules.foldCy(piece.raw)]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim =
                    analyzeWord(piece.raw, prevLow: prevLow, nextLow: nextLow)
                    ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawJoined = CyGrammarRules.foldCy(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { CyGrammarRules.foldCy(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = CyGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.stdEquiv, pos: "intj", shortGloss: String(rm.stdEquiv.prefix(18)),
                senses: [rm.note], cards: helper.cards("cy:pos:adv"), subpos: vLow,
                features: ["register": vLow],
                meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
            )
        )
    }

    private func enrichCards(_ base: [UniversalCard], pos: String, mut: String = "") -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        if mut == "soft" {
            push("cy:mut:soft", front: true)
        } else if mut == "nasal" {
            push("cy:mut:nasal", front: true)
        } else if mut == "aspirate" {
            push("cy:mut:aspirate", front: true)
        }
        if !out.isEmpty { return out }
        let fb: String
        switch pos {
        case "prep": fb = "cy:prep:core"
        case "conj", "conj_sub": fb = "cy:conj:core"
        case "pron": fb = "cy:pron:core"
        case "det": fb = "cy:det:article"
        case "adj": fb = "cy:pos:adj"
        case "adv", "part", "intj": fb = "cy:pos:adv"
        case "verb": fb = "cy:verb:vn"
        case "aux": fb = "cy:verb:bod"
        default: fb = "cy:pos:noun"
        }
        push(fb)
        return out
    }

    private func isMutationStubGloss(_ gloss: String) -> Bool {
        let gl = gloss.lowercased()
        return gl.hasPrefix("soft mutation") || gl.hasPrefix("nasal mutation")
            || gl.hasPrefix("aspirate mutation") || gl.hasPrefix("mutated")
    }

    private func mutCardId(_ mtype: String) -> String {
        switch mtype {
        case "soft": return "cy:mut:soft"
        case "nasal": return "cy:mut:nasal"
        default: return "cy:mut:aspirate"
        }
    }

    private func mutTitle(_ mtype: String) -> String {
        switch mtype {
        case "soft": return "Soft Mutation (Treiglad Meddal)"
        case "nasal": return "Nasal Mutation (Treiglad Trwynol)"
        default: return "Aspirate Mutation (Treiglad Llaes)"
        }
    }

    private func mutConcepts(_ mtype: String) -> [String] {
        switch mtype {
        case "soft": return ["cy:soft_mutation"]
        case "nasal", "aspirate": return ["cy:nasal_aspirate_mutation"]
        default: return []
        }
    }

    private func shouldSkipMutationCand(_ cand: CyGrammarRules.MutationCand, prevLow: String) -> Bool {
        if cand.rule == "g → ∅" && !CyGrammarRules.smTriggers.contains(prevLow) && !Self.artPrevs.contains(prevLow) {
            return true
        }
        if cand.mutType == "nasal" && (cand.rule == "b → m" || cand.rule == "d → n")
            && !CyGrammarRules.nmTriggers.contains(prevLow)
        {
            return true
        }
        return false
    }

    private func tryReverseMutation(_ raw: String, low: String, prevLow: String) -> UniversalEntry? {
        guard low.count <= 64 else { return nil }
        let cands = CyGrammarRules.unmutateCandidatesCy(low, prevLow: prevLow)
        var lexHits: [MutLexHit] = []
        for (idx, c) in cands.enumerated() {
            if shouldSkipMutationCand(c, prevLow: prevLow) { continue }
            if let b = cyLex(CyGrammarRules.foldCy(c.radicalLow)).first(where: {
                Self.mutablePos.contains($0.pos) && !isMutationStubGloss($0.shortGloss)
            }) {
                lexHits.append(MutLexHit(freqRank: b.freqRank, idx: idx, row: b, cand: c))
            }
        }
        if let best = lexHits.min(by: { a, b in
            (a.freqRank < 999_999 ? 0 : 1, a.freqRank, a.idx) < (b.freqRank < 999_999 ? 0 : 1, b.freqRank, b.idx)
        }) {
            let b = best.row
            let c = best.cand
            let cards = enrichCards(helper.cards(mutCardId(c.mutType)), pos: b.pos, mut: c.mutType)
            let mTitle = mutTitle(c.mutType)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: ["\(mTitle) (\(c.rule)) of \(b.lemma) (\(b.shortGloss))"], cards: cards,
                    subpos: "\(c.mutType) mut. (\(c.rule))",
                    morphemes: [
                        MorphemePiece(form: raw, gloss: "\(b.shortGloss) ← \(b.lemma) (\(c.rule))", role: b.pos)
                    ],
                    features: ["mutation": c.mutType, "mut_rule": c.rule],
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes,
                        extraNote: "Welsh \(mTitle): radical “\(b.lemma)” mutates (\(c.rule)) → “\(raw)”.",
                        extraConcepts: mutConcepts(c.mutType)
                    )
                )
            )
        }
        return tryReverseMutationInfl(raw, prevLow: prevLow, cands: cands)
    }

    private func tryReverseMutationInfl(
        _ raw: String, prevLow: String, cands: [CyGrammarRules.MutationCand]
    ) -> UniversalEntry? {
        for c in cands {
            if shouldSkipMutationCand(c, prevLow: prevLow) { continue }
            guard
                let row = cyInfl(CyGrammarRules.foldCy(c.radicalLow)).first(where: {
                    Self.mutablePos.contains($0.pos)
                })
            else { continue }
            let lemAll = cyLex(CyGrammarRules.foldCy(row.lemma))
            let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
            let fr = CyGrammarRules.humanCyFeats(row.features)
            var fDict = fr.features
            fDict["mutation"] = c.mutType
            fDict["mut_rule"] = c.rule
            let cids = [mutCardId(c.mutType)] + fr.cardIds
            let cards = enrichCards(helper.cardsForIds(cids), pos: row.pos, mut: c.mutType)
            let short = base?.shortGloss ?? row.lemma
            let mTitle = mutTitle(c.mutType)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short,
                    senses: ["\(mTitle) (\(c.rule)) of \(row.lemma) (\(short))"], cards: cards,
                    subpos: "\(c.mutType) mut. (\(c.rule))",
                    morphemes: [MorphemePiece(form: raw, gloss: "\(short) ← \(row.lemma) (\(c.rule))", role: row.pos)],
                    features: fDict,
                    meta: V2NotesConcepts(
                        usageNotes: base?.usageNotes ?? "",
                        extraNote: "Welsh \(mTitle): radical “\(row.lemma)” mutates (\(c.rule)) → “\(raw)”.",
                        extraConcepts: mutConcepts(c.mutType)
                    )
                )
            )
        }
        return nil
    }

    private func analyzeWord(_ raw: String, prevLow: String, nextLow: String) -> UniversalEntry? {
        let low = raw.replacingOccurrences(of: "’", with: "'").lowercased()
        let norm = CyGrammarRules.foldCy(raw)

        if let e = analyzeConjPrep(raw, norm: norm) { return e }
        if let e = analyzeCliticSuffix(raw, low: low, nextLow: nextLow) { return e }
        if let e = tryContextTriggeredMutation(raw, low: low, norm: norm, prevLow: prevLow) { return e }
        if let e = analyzeClosed(raw, norm: norm, prevLow: prevLow, nextLow: nextLow) { return e }
        if let e = analyzeLexOrInfl(raw, norm: norm, prevLow: prevLow) { return e }
        if let e = tryReverseMutation(raw, low: low, prevLow: prevLow) { return e }
        if let e = tryProductiveVerb(raw, norm: norm) { return e }
        if raw.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("cy:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func analyzeConjPrep(_ raw: String, norm: String) -> UniversalEntry? {
        guard let spec = CyGrammarRules.conjPreps[norm] else { return nil }
        let cards = enrichCards(helper.cards("cy:prep:conj"), pos: "prep")
        let unote = cyLex(CyGrammarRules.foldCy(spec.basePrep)).first?.usageNotes ?? ""
        var feats = spec.features
        feats["conj_prep"] = "yes"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: spec.basePrep, pos: "prep", shortGloss: spec.gloss,
                senses: ["conjugated preposition \(spec.basePrep) (\(spec.gloss))"], cards: cards,
                subpos: "conj. prep.",
                morphemes: [MorphemePiece(form: raw, gloss: "\(spec.basePrep) + \(spec.gloss)", role: "prep")],
                features: feats,
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote: "Welsh conjugated form of preposition “\(spec.basePrep)” (\(spec.gloss)).",
                    extraConcepts: ["cy:conjugated_prepositions"]
                )
            )
        )
    }

    private func analyzeCliticSuffix(_ raw: String, low: String, nextLow: String) -> UniversalEntry? {
        guard let spec = CyGrammarRules.cliticSuffixes[low] else { return nil }
        var rp = spec.pos
        if low == "'n" && !nextLow.isEmpty {
            let nxtLex = cyLex(CyGrammarRules.foldCy(nextLow))
            if nxtLex.first?.pos == "verb" { rp = "aux" }
        }
        let cards = enrichCards(helper.cardsForIds(spec.cardIds), pos: rp)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: spec.lemma, pos: rp, shortGloss: spec.gloss,
                senses: ["\(spec.gloss) (\(spec.lemma))"], cards: cards,
                subpos: "clitic", features: spec.features
            )
        )
    }

    private func tryContextTriggeredMutation(
        _ raw: String, low: String, norm: String, prevLow: String
    ) -> UniversalEntry? {
        if Self.nmCtxPrevs.contains(prevLow) && CyGrammarRules.closedExactCy[low] == nil {
            if let hit = tryReverseMutation(raw, low: low, prevLow: prevLow),
                hit.features["mutation"] == "nasal"
            {
                return hit
            }
        }
        if Self.amCtxPrevs.contains(prevLow)
            && (low.hasPrefix("ch") || low.hasPrefix("ph") || low.hasPrefix("th"))
            && low != "chi"
        {
            if let hit = tryReverseMutation(raw, low: low, prevLow: prevLow),
                hit.features["mutation"] == "aspirate"
            {
                return hit
            }
        }
        if CyGrammarRules.smTriggers.contains(prevLow) && CyGrammarRules.closedExactCy[low] == nil {
            let ownLex = cyLex(norm).filter { !isMutationStubGloss($0.shortGloss) }
            if ownLex.isEmpty || Self.knownSmOverrides.contains(low) {
                if let hit = tryReverseMutation(raw, low: low, prevLow: prevLow) { return hit }
            }
        }
        return nil
    }

    private func analyzeClosed(_ raw: String, norm: String, prevLow: String, nextLow: String) -> UniversalEntry? {
        guard let spec = CyGrammarRules.closedExactCy[norm] else { return nil }
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if norm == "i"
            && (CyGrammarRules.bodForms.contains(prevLow) || Self.iSubjPrevs.contains(prevLow)
                || Self.iSubjNexts.contains(nextLow))
        {
            rp = "pron"
            rlem = "fi"
            rgl = "I (subject)"
            feats = ["per": "1", "num": "sg"]
            cids = ["cy:pron:core"]
        } else if norm == "yn" {
            if Self.ynPrepNexts.contains(nextLow) {
                rp = "prep"
                rgl = "in (+ Nasal Mut.)"
                cids = ["cy:mut:nasal", "cy:prep:core"]
            } else if !nextLow.isEmpty {
                let nxtPos = cyLex(CyGrammarRules.foldCy(nextLow)).first?.pos
                if nxtPos == "verb" {
                    rp = "aux"
                    rgl = "progressive aspect"
                    cids = ["cy:asp:yn"]
                } else if nxtPos == "noun" || nxtPos == "propn" {
                    rp = "prep"
                    rgl = "in"
                    cids = ["cy:prep:core"]
                }
            }
        }
        let cards = enrichCards(helper.cardsForIds(cids), pos: rp, mut: feats["mutation"] ?? "")
        let unote = cyLex(CyGrammarRules.foldCy(rlem)).first?.usageNotes ?? ""
        let exC = (rlem == "bod" || rlem == "yn" || rlem == "wedi") ? ["cy:bod_yn_wedi_aspect"] : []
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl, senses: ["\(rgl) (\(rlem))"],
                cards: cards, subpos: feats["tense"] ?? feats["mutation"] ?? "", features: feats,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exC)
            )
        )
    }

    private func analyzeLexOrInfl(_ raw: String, norm: String, prevLow: String) -> UniversalEntry? {
        guard norm.count <= 80 else { return nil }
        let lex = cyLex(norm)
        let infl = cyInfl(norm)
        let cleanLex = lex.filter { !isMutationStubGloss($0.shortGloss) }
        let bestLex = cleanLex.first
        func inflKey(_ r: GrammarInflRow) -> (Int, Int) {
            let k0: Int
            if r.features.contains("MUT_NM") && CyGrammarRules.nmTriggers.contains(prevLow) {
                k0 = 0
            } else if r.features.contains("MUT_AM") && CyGrammarRules.amTriggers.contains(prevLow) {
                k0 = 0
            } else if r.features.contains("MUT_SM") && CyGrammarRules.smTriggers.contains(prevLow) {
                k0 = 0
            } else {
                k0 = 1
            }
            return (k0, r.pos == "verb" ? 0 : 1)
        }
        let bestInfl = infl.min { inflKey($0) < inflKey($1) }
        let useInfl =
            bestInfl.map { bi in
                guard let bl = bestLex else { return true }
                return CyGrammarRules.foldCy(bi.surf) != CyGrammarRules.foldCy(bi.lemma)
                    && !Self.closedPos.contains(bl.pos)
                    && (bi.features.contains("MUT_") || bi.features.contains("PST")
                        || bi.features.contains("FUT") || bi.features.contains("PL"))
            } ?? false

        if useInfl, let bi = bestInfl { return buildInflEntry(raw, row: bi) }
        if let bl = bestLex {
            let fDict: [String: String] = bl.pos == "verb" ? ["form": "vn"] : [:]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: bl.lemma, pos: bl.pos, shortGloss: bl.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(bl.senses),
                    cards: enrichCards([], pos: bl.pos), reading: bl.reading, subpos: bl.subpos,
                    features: fDict,
                    meta: V2NotesConcepts(usageNotes: bl.usageNotes, extraNote: bl.preferredNote)
                )
            )
        }
        return nil
    }

    private func buildInflEntry(_ raw: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = cyLex(CyGrammarRules.foldCy(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let fr = CyGrammarRules.humanCyFeats(row.features)
        let mut = fr.features["mutation"] ?? ""
        let cards = enrichCards(helper.cardsForIds(fr.cardIds), pos: row.pos, mut: mut)
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        let unote = base?.usageNotes ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: cards, subpos: fr.label, features: fr.features,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: mutConcepts(mut))
            )
        )
    }

    private func tryProductiveVerb(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count <= 64 else { return nil }
        for rule in CyGrammarRules.verbSuffixRules {
            let slen = rule.suffix.count
            guard norm.hasSuffix(rule.suffix), norm.count > slen + 2 else { continue }
            let st = String(norm.dropLast(slen))
            for add in Self.verbStemAdds {
                guard let b = cyLex(st + add).first(where: { $0.pos == "verb" }) else { continue }
                let lbl = rule.features["tense"] ?? rule.features["mood"] ?? ""
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["\(lbl) of \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards(rule.cardId), subpos: lbl, features: rule.features
                    )
                )
            }
        }
        return nil
    }
}
