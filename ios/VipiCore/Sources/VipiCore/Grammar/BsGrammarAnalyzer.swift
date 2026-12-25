import Foundation

/// Offline Bosnian (`bs`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class BsGrammarAnalyzer: V2GrammarAnalyzing {
    private static let miDatPrevs: Set<String> = [
        "dao", "dala", "daj", "javi", "reci", "recite", "pomoći", "drago", "sviđa",
        "sam", "si", "su", "ću", "bih", "bi", "se", "da", "ne", "li", "ona", "on"
    ]
    private static let tiDatPrevs: Set<String> = [
        "ko", "dao", "dala", "poslao", "poslati", "javim", "kažem", "sam", "ću", "bih", "da", "ne", "li", "on", "ona"
    ]
    private static let jeAccNexts: Set<String> = ["sam", "si", "smo", "ste", "su", "ću", "ćeš", "bih", "bi"]
    private static let komsijaVocPrevs: Set<String> = ["merhaba", "zdravo", "ej", "dragi", ","]
    private static let vocPrevsBs: Set<String> = [
        "merhaba", "zdravo", "pozdrav", "ej", "dragi", "draga", "moj", "moja", ","
    ]
    private static let prepTargetPos: Set<String> = ["noun", "adj", "pron"]
    private static let coreFeatTags = ["NOM", "ACC", "PRS", "PST"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let fallbackPos: Set<String> = ["noun", "adj", "propn"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func bsLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func bsInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 20)
    }

    private func bsParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 40) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                if out["1s_pres"] == nil && ps.isSuperset(of: ["PRS", "1", "SG"]) {
                    out["1s_pres"] = surf
                } else if out["3s_pres"] == nil && ps.isSuperset(of: ["PRS", "3", "SG"]) {
                    out["3s_pres"] = surf
                } else if out["1p_pres"] == nil && ps.isSuperset(of: ["PRS", "1", "PL"]) {
                    out["1p_pres"] = surf
                } else if out["past_m"] == nil && (ps.contains("PST") || ps.contains("V.PTCP"))
                    && ps.contains("MASC") && ps.contains("SG")
                {
                    out["past_m"] = surf
                }
            }
            return out
        }
    }

    private func buildBsEntry(_ spec: V2EntrySpec) -> UniversalEntry {
        let metaOut = V2NotesConcepts(
            usageNotes: spec.meta.usageNotes, extraNote: spec.meta.extraNote,
            registerTag: spec.meta.registerTag,
            conceptPos: spec.meta.conceptPos ?? (spec.pos == "aux" ? "verb" : spec.pos),
            extraConcepts: spec.meta.extraConcepts
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: spec.surface, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.shortGloss,
                senses: spec.senses, cards: spec.cards, reading: spec.reading,
                subpos: spec.subpos, morphemes: spec.morphemes, features: spec.features,
                paradigm: spec.paradigm, meta: metaOut
            )
        )
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: BsGrammarRules.tokenRegexBs) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: BsGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: BsGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: BsGrammarRules.letterRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "bs:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevLow = wo > 0 ? rawPieces[wIdxs[wo - 1]].raw.lowercased() : ""
                let nextLow = wo + 1 < wIdxs.count ? rawPieces[wIdxs[wo + 1]].raw.lowercased() : ""
                tokens.append(processWordToken(piece, prevLow: prevLow, nextLow: nextLow, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawJoined = BsGrammarRules.foldBs(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { BsGrammarRules.foldBs(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = BsGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func processWordToken(
        _ piece: V2RawPiece, prevLow: String, nextLow: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let rm = helper.store.registerMarkers[BsGrammarRules.foldBs(piece.raw)]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        var prim = analyzeWord(piece.raw, prevLow: prevLow, nextLow: nextLow)
        if prim == nil, let rm {
            let varLow = rm.variety.lowercased()
            prim = buildBsEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.stdEquiv, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("bs:pos:adv"), subpos: varLow,
                    features: ["register": varLow],
                    meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
                )
            )
        }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func enrichCardsBs(_ base: [UniversalCard], low: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            out.append(card)
        }
        if BsGrammarRules.isBosnianMarker(low) { push("bs:lex:bosnian_h") }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push("bs:prep:core")
        case "conj", "conj_sub": push("bs:conj:core")
        case "pron", "det": push("bs:pron:core")
        case "adj": push("bs:pos:adj")
        case "adv", "part", "intj": push("bs:pos:adv")
        case "verb": push((low.hasSuffix("ti") || low.hasSuffix("ći")) ? "bs:form:NFIN" : "bs:tense:PRS")
        case "aux": push("bs:tense:PRS")
        default: push("bs:pos:noun")
        }
        return out
    }

    private func analyzeWord(_ raw: String, prevLow: String, nextLow: String) -> UniversalEntry? {
        let low = raw.lowercased()
        let norm = BsGrammarRules.foldBs(raw)
        if let e = tryTruncatedFuture(raw, low: low, nextLow: nextLow) { return e }
        if let e = analyzeClosedExact(raw, low: low, prevLow: prevLow, nextLow: nextLow) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm, prevLow: prevLow) { return e }
        if let e = productiveFallbackBs(raw, low: low) { return e }
        if raw.first?.isUppercase == true {
            return buildBsEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("bs:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func tryTruncatedFuture(_ raw: String, low: String, nextLow: String) -> UniversalEntry? {
        guard BsGrammarRules.futCliticsBs.contains(nextLow), low.hasSuffix("t"), low.count >= 4 else { return nil }
        let candInf = "\(low)i"
        guard
            let b = bsLex(BsGrammarRules.foldBs(candInf)).first(where: {
                $0.pos == "verb" && $0.surf.lowercased() == candInf
            })
        else { return nil }
        return buildBsEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cards: enrichCardsBs(helper.cards("bs:tense:FUT", "bs:form:NFIN"), low: low, pos: "verb"),
                subpos: "fut trunc. inf",
                morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (truncated -ti)", role: "verb")],
                features: ["form": "inf", "tense": "fut"], paradigm: bsParadigm(b.lemma),
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes,
                    extraNote:
                        "Bosnian Future I drops final -i from \(b.lemma) before enclitic "
                        + "“\(nextLow)” (\(raw) \(nextLow)).",
                    extraConcepts: ["bs:future_i_truncated"]
                )
            )
        )
    }

    private func analyzeClosedExact(
        _ raw: String, low: String, prevLow: String, nextLow: String
    ) -> UniversalEntry? {
        guard let spec = BsGrammarRules.closedExactBs[low] else { return nil }
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if low == "mi" && Self.miDatPrevs.contains(prevLow) {
            rlem = "ja"
            rgl = "to me (dat. clitic)"
            feats = ["case": "dat", "per": "1", "num": "sg"]
            cids = ["bs:clitic:cluster", "bs:case:DAT"]
        } else if low == "ti" && Self.tiDatPrevs.contains(prevLow) {
            rlem = "ti"
            rgl = "to you (dat. clitic)"
            feats = ["case": "dat", "per": "2", "num": "sg"]
            cids = ["bs:clitic:cluster", "bs:case:DAT"]
        } else if low == "je" && Self.jeAccNexts.contains(nextLow) {
            rp = "pron"
            rlem = "on"
            rgl = "her (acc. clitic)"
            feats = ["case": "acc", "per": "3", "num": "sg", "gen": "f"]
            cids = ["bs:clitic:cluster", "bs:case:ACC"]
        } else if low == "komšija" && Self.komsijaVocPrevs.contains(prevLow) {
            feats = ["case": "voc", "gen": "m", "num": "sg"]
            cids = ["bs:case:VOC", "bs:lex:bosnian_h"]
        }
        let unote = bsLex(BsGrammarRules.foldBs(rlem)).first?.usageNotes ?? ""
        var exC: [String] = []
        if BsGrammarRules.cliticSlotsBs[low] != nil { exC.append("bs:enclitic_cluster") }
        if BsGrammarRules.distinctWordsBs.contains(low) { exC.append("bs:ijekavian_bosnian_lexis") }
        return buildBsEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl,
                senses: ["\(rgl) (\(rlem))"], cards: enrichCardsBs(helper.cardsForIds(cids), low: low, pos: rp),
                subpos: feats["case"] ?? feats["tense"] ?? "", features: feats,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exC)
            )
        )
    }

    private func analyzeLexOrInfl(_ raw: String, low: String, norm: String, prevLow: String) -> UniversalEntry? {
        let lex = bsLex(norm)
        let infl = bsInfl(norm)
        let bestLex = lex.first(where: { $0.surf.lowercased() == low }) ?? lex.first
        let exactInfl = infl.filter { $0.surf.lowercased() == low }
        let inflPool = exactInfl.isEmpty ? infl : exactInfl
        let bestInfl = inflPool.min { a, b in
            inflRankKey(a, low: low, prevLow: prevLow) < inflRankKey(b, low: low, prevLow: prevLow)
        }
        if let bi = bestInfl, shouldUseInfl(low: low, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if let bl = bestLex {
            return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func inflRankKey(_ r: GrammarInflRow, low: String, prevLow: String) -> (Int, Int, Int, Int) {
        let k0 = r.surf.lowercased() == low ? 0 : 1
        let k1 = (r.features.contains("VOC") && Self.vocPrevsBs.contains(prevLow)) ? 0 : 1
        let k2 =
            (BsGrammarRules.prepCasesBs[prevLow] != nil && Self.prepTargetPos.contains(r.pos))
            ? 0 : (r.pos == "verb" ? 0 : 1)
        let k3 = Self.coreFeatTags.contains(where: { r.features.contains($0) }) ? 0 : 1
        return (k0, k1, k2, k3)
    }

    private func shouldUseInfl(low: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow) -> Bool {
        guard let bl = bestLex else { return true }
        let inflLow = bestInfl.surf.lowercased()
        let lexLow = bl.surf.lowercased()
        if inflLow == low && lexLow != low { return true }
        if inflLow != bestInfl.lemma.lowercased() && !Self.closedPos.contains(bl.pos) {
            return !(bl.pos == "noun" && lexLow == low && bl.freqRank < 1_200 && bestInfl.pos != "noun")
        }
        return false
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = bsLex(BsGrammarRules.foldBs(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = BsGrammarRules.humanBsFeats(row.features, aspect: asp)
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        var exC: [String] = []
        if fr.features["case"] != nil { exC.append("bs:seven_cases_voc") }
        if BsGrammarRules.isBosnianMarker(low) { exC.append("bs:ijekavian_bosnian_lexis") }
        return buildBsEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: enrichCardsBs(helper.cardsForIds(fr.cardIds), low: low, pos: row.pos),
                subpos: fr.label,
                morphemes: [
                    MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: row.pos)
                ],
                features: fr.features, paradigm: row.pos == "verb" ? bsParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: base?.usageNotes ?? "", extraNote: base?.preferredNote ?? "", extraConcepts: exC
                )
            )
        )
    }

    private func buildLexEntry(
        _ raw: String, low: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        let gen = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "gen")
        let asp = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "asp")
        var fDict: [String: String] = [:]
        var fCards: [String] = []
        var fLbl = row.subpos
        if !gen.isEmpty { fDict["gen"] = gen }
        if !asp.isEmpty {
            fDict["asp"] = asp
            fCards.append(asp == "pfv" ? "bs:asp:PFV" : "bs:asp:IPFV")
        }
        if let bi = bestInfl, bi.surf.lowercased() == low && bi.pos == row.pos {
            let fr = BsGrammarRules.humanBsFeats(bi.features, aspect: asp)
            fDict = fr.features
            fCards.append(contentsOf: fr.cardIds)
            fLbl = fr.label
        }
        if row.pos == "verb" && fDict["form"] == nil && low == row.lemma.lowercased()
            && (low.hasSuffix("ti") || low.hasSuffix("ći"))
        {
            fDict["form"] = "inf"
            fCards.append("bs:form:NFIN")
        }
        let exC = BsGrammarRules.isBosnianMarker(low) ? ["bs:ijekavian_bosnian_lexis"] : []
        return buildBsEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCardsBs(helper.cardsForIds(fCards), low: low, pos: row.pos),
                reading: row.reading, subpos: fLbl, features: fDict,
                paradigm: row.pos == "verb" ? bsParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes, extraNote: row.preferredNote, extraConcepts: exC
                )
            )
        )
    }

    private func productiveFallbackBs(_ raw: String, low: String) -> UniversalEntry? {
        guard low.count >= 4 else { return nil }
        for rule in BsGrammarRules.caseFallbackBs {
            guard low.hasSuffix(rule.suffix), low.count > rule.suffix.count + 2 else { continue }
            let st = BsGrammarRules.foldBs(String(low.dropLast(rule.suffix.count)))
            for cand in [st, "\(st)a", "\(st)o", "\(st)e", "\(st)i"] {
                guard let b = bsLex(cand).first(where: { Self.fallbackPos.contains($0.pos) }) else { continue }
                let cids = rule.features["case"].map { ["bs:case:\($0.uppercased())"] } ?? []
                return buildBsEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                        cards: enrichCardsBs(helper.cardsForIds(cids), low: low, pos: b.pos),
                        subpos: rule.label, features: rule.features,
                        meta: V2NotesConcepts(extraConcepts: ["bs:seven_cases_voc"])
                    )
                )
            }
        }
        return nil
    }
}
