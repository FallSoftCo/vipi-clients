import Foundation

/// Offline Slovenian (`sl`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class SlGrammarAnalyzer: V2GrammarAnalyzing {
    private static let miDatPrevs: Set<String> = [
        "dal", "dala", "daj", "povej", "pomagaj", "všeč", "hladno", "žao", "sem", "si",
        "je", "sva", "sta", "so", "bom", "bo", "bi", "se", "da", "ne", "ona", "on"
    ]
    private static let genPreps: Set<String> = ["iz", "od", "do", "brez", "zaradi"]
    private static let dualUnambigEnds = ["va", "ma", "ema", "ama", "oma"]
    private static let nounAdjPron: Set<String> = ["noun", "adj", "pron"]
    private static let nounAdjPropn: Set<String> = ["noun", "adj", "propn"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let dualDatInsRules: [(String, [String])] = [
        ("ema", ["", "e"]), ("ama", ["a", ""]), ("oma", ["o", ""])
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func slLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func slInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 25)
    }

    private func getParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 40) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                if out["1s_pres"] == nil && ps.contains("PRS") && ps.contains("1") && ps.contains("SG") {
                    out["1s_pres"] = surf
                } else if out["1d_dual"] == nil && ps.contains("PRS") && ps.contains("1") && ps.contains("DU") {
                    out["1d_dual"] = surf
                } else if out["1p_pres"] == nil && ps.contains("PRS") && ps.contains("1") && ps.contains("PL") {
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

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: SlGrammarRules.tokenRegexSl) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: SlGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: SlGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: SlGrammarRules.letterRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        let wIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var p2ord: [Int: Int] = [:]
        for (ord, pi) in wIdxs.enumerated() { p2ord[pi] = ord }
        let wLows = wIdxs.map { rawPieces[$0].raw.lowercased() }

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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "sl:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevLow = wo > 0 ? wLows[wo - 1] : ""
                let nextLow = wo + 1 < wLows.count ? wLows[wo + 1] : ""
                let winStart = max(0, wo - 3)
                let winEnd = min(wLows.count, wo + 2)
                let inDualCtx = wLows[winStart..<winEnd].contains { SlGrammarRules.dualTriggers.contains($0) }
                let rm = helper.store.registerMarkers[SlGrammarRules.foldSl(piece.raw)]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim =
                    analyzeWord(piece.raw, prevLow: prevLow, nextLow: nextLow, inDualCtx: inDualCtx)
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
        let rawJoined = SlGrammarRules.foldSl(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { SlGrammarRules.foldSl(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = SlGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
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
                senses: [rm.note], cards: helper.cards("sl:pos:adv"), subpos: vLow,
                features: ["register": vLow],
                meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
            )
        )
    }

    private func enrichCards(
        _ base: [UniversalCard], low: String, pos: String, isDual: Bool = false
    ) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        if isDual { push("sl:num:DUAL", front: true) }
        if !out.isEmpty { return out }
        let fb: String
        switch pos {
        case "prep": fb = "sl:prep:core"
        case "conj", "conj_sub": fb = "sl:conj:core"
        case "pron", "det": fb = "sl:pron:core"
        case "adj": fb = "sl:pos:adj"
        case "adv", "part", "intj": fb = "sl:pos:adv"
        case "verb": fb = (low.hasSuffix("ti") || low.hasSuffix("či")) ? "sl:form:NFIN" : "sl:tense:PRS"
        case "aux": fb = "sl:tense:PRS"
        default: fb = "sl:pos:noun"
        }
        push(fb)
        return out
    }

    private func analyzeWord(
        _ raw: String, prevLow: String, nextLow: String, inDualCtx: Bool
    ) -> UniversalEntry? {
        let low = raw.lowercased()
        let norm = SlGrammarRules.foldSl(raw)

        if let e = trySupine(raw, low: low, prevLow: prevLow) { return e }
        if let e = analyzeClosed(raw, low: low, prevLow: prevLow, inDualCtx: inDualCtx) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm, prevLow: prevLow, inDualCtx: inDualCtx) { return e }
        if let e = tryProductiveFallback(raw, low: low, inDualCtx: inDualCtx) { return e }
        if raw.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("sl:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func trySupine(_ raw: String, low: String, prevLow: String) -> UniversalEntry? {
        guard SlGrammarRules.motionVerbs.contains(prevLow), low.count >= 4,
            low.hasSuffix("t") || low.hasSuffix("č")
        else { return nil }
        let candInf = low + "i"
        guard
            let b = slLex(SlGrammarRules.foldSl(candInf)).first(where: {
                $0.pos == "verb" && $0.surf.lowercased() == candInf
            })
        else { return nil }
        let cards = enrichCards(helper.cards("sl:form:SUP"), low: low, pos: "verb")
        let note =
            "Slovenian drops final -i from \(b.lemma) → \(raw) (supine / namenilnik) after motion verb "
            + "“\(prevLow)”!"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: "verb",
                shortGloss: String("to \(b.shortGloss) (supine)".prefix(18)),
                senses: ["supine (namenilnik) of \(b.lemma) (\(b.shortGloss)) after motion verb “\(prevLow)”"],
                cards: cards, subpos: "supine",
                morphemes: [
                    MorphemePiece(form: raw, gloss: "\(b.shortGloss) (supine: \(b.lemma) minus -i)", role: "verb")
                ],
                features: ["form": "supine"], paradigm: getParadigm(b.lemma),
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes, extraNote: note, extraConcepts: ["sl:supine_motion"]
                )
            )
        )
    }

    private func analyzeClosed(
        _ raw: String, low: String, prevLow: String, inDualCtx: Bool
    ) -> UniversalEntry? {
        guard let spec = SlGrammarRules.closedExactSl[low] else { return nil }
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if low == "mi" && Self.miDatPrevs.contains(prevLow) {
            rlem = "jaz"
            rgl = "to me (dat. clitic)"
            feats = ["case": "dat", "per": "1", "num": "sg"]
            cids = ["sl:clitic:order", "sl:case:DAT"]
        } else if low == "bila" && inDualCtx {
            feats["num"] = "du"
            feats["gen"] = "m"
            cids = ["sl:num:DUAL", "sl:tense:PST"]
        }
        let isDu = feats["num"] == "du"
        let cards = enrichCards(helper.cardsForIds(cids), low: low, pos: spec.pos, isDual: isDu)
        let unote = slLex(SlGrammarRules.foldSl(rlem)).first?.usageNotes ?? ""
        var exC: [String] = []
        if isDu { exC.append("sl:dual_number") }
        if SlGrammarRules.cliticSlots[low] != nil { exC.append("sl:clitic_order") }
        let ct = feats["case"] ?? feats["tense"] ?? ""
        let sub = isDu ? "DUAL \(ct)".trimmingCharacters(in: .whitespaces) : ct
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: spec.pos, shortGloss: rgl,
                senses: ["\(rgl) (\(rlem))"], cards: cards, subpos: sub, features: feats,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exC)
            )
        )
    }

    private func analyzeLexOrInfl(
        _ raw: String, low: String, norm: String, prevLow: String, inDualCtx: Bool
    ) -> UniversalEntry? {
        let lex = slLex(norm)
        let infl = slInfl(norm)
        let bestLex = lex.first(where: { $0.surf.lowercased() == low }) ?? lex.first
        let exactInfl = infl.filter { $0.surf.lowercased() == low }
        let inflPool = exactInfl.isEmpty ? infl : exactInfl
        let bestInfl = pickBestInfl(pool: inflPool, low: low, prevLow: prevLow, inDualCtx: inDualCtx)
        if let bi = bestInfl, shouldUseInfl(low: low, inDualCtx: inDualCtx, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if let bl = bestLex {
            return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func pickBestInfl(
        pool: [GrammarInflRow], low: String, prevLow: String, inDualCtx: Bool
    ) -> GrammarInflRow? {
        let genCtx = SlGrammarRules.negGenTriggers.contains(prevLow) || Self.genPreps.contains(prevLow)
        let duEnds = Self.dualUnambigEnds.contains { low.hasSuffix($0) }
        let prepCtx = SlGrammarRules.prepCases[prevLow] != nil
        let motionCtx = SlGrammarRules.motionVerbs.contains(prevLow)
        func key(_ r: GrammarInflRow) -> (Int, Int, Int, Int, Int, Int) {
            let k2 =
                (r.features.contains("DU") && (inDualCtx || duEnds))
                    || (r.features.contains("DU") && r.pos == "verb" && low.hasSuffix("ta")) ? 0 : 1
            let k4 =
                (prepCtx && Self.nounAdjPron.contains(r.pos)) ? 0 : (r.pos == "verb" ? 0 : 1)
            let k5 =
                (r.features.contains("NOM") || r.features.contains("ACC")
                    || r.features.contains("PRS") || r.features.contains("PST")) ? 0 : 1
            return (
                r.surf.lowercased() == low ? 0 : 1,
                (r.features.contains("GEN") && genCtx) ? 0 : 1,
                k2,
                (r.features.contains("SUP") && motionCtx) ? 0 : 1,
                k4,
                k5
            )
        }
        return pool.min { key($0) < key($1) }
    }

    private func shouldUseInfl(
        low: String, inDualCtx: Bool, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow
    ) -> Bool {
        guard let bl = bestLex else { return true }
        let infSurfLow = bestInfl.surf.lowercased()
        let lexSurfLow = bl.surf.lowercased()
        if infSurfLow == low && lexSurfLow != low { return true }
        if bestInfl.features.contains("DU") && (inDualCtx || low.hasSuffix("va") || low.hasSuffix("ma")) {
            return true
        }
        if infSurfLow != bestInfl.lemma.lowercased() && !Self.closedPos.contains(bl.pos) {
            let keepCommonNoun =
                bl.pos == "noun" && lexSurfLow == low && bl.freqRank < 1200 && bestInfl.pos != "noun"
            return !keepCommonNoun
        }
        return false
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = slLex(SlGrammarRules.foldSl(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = SlGrammarRules.humanSlFeats(row.features, aspect: asp)
        let isDu = fr.features["num"] == "du"
        let cards = enrichCards(helper.cardsForIds(fr.cardIds), low: low, pos: row.pos, isDual: isDu)
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        let unote = base?.usageNotes ?? ""
        var exC: [String] = []
        if isDu { exC.append("sl:dual_number") }
        if fr.features["case"] != nil { exC.append("sl:six_cases") }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: cards, subpos: fr.label,
                morphemes: [
                    MorphemePiece(
                        form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: row.pos
                    )
                ],
                features: fr.features, paradigm: row.pos == "verb" ? getParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote, extraConcepts: exC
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
        var fCardIds: [String] = []
        var fLbl = row.subpos
        if !gen.isEmpty { fDict["gen"] = gen }
        if !asp.isEmpty {
            fDict["asp"] = asp
            fCardIds.append(asp == "pfv" ? "sl:asp:PFV" : "sl:asp:IPFV")
        }
        if let bi = bestInfl, bi.surf.lowercased() == low && bi.pos == row.pos {
            let fr = SlGrammarRules.humanSlFeats(bi.features, aspect: asp)
            fDict = fr.features
            fCardIds.append(contentsOf: fr.cardIds)
            fLbl = fr.label
        }
        let isDu = fDict["num"] == "du"
        let cards = enrichCards(helper.cardsForIds(fCardIds), low: low, pos: row.pos, isDual: isDu)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses), cards: cards,
                reading: row.reading, subpos: fLbl, features: fDict,
                paradigm: row.pos == "verb" ? getParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes, extraNote: row.preferredNote,
                    extraConcepts: isDu ? ["sl:dual_number"] : []
                )
            )
        )
    }

    private func tryProductiveFallback(_ raw: String, low: String, inDualCtx: Bool) -> UniversalEntry? {
        guard low.count >= 4 else { return nil }
        if let e = tryDualVerbFallback(raw, low: low) { return e }
        if let e = tryDualDatInsFallback(raw, low: low) { return e }
        for rule in SlGrammarRules.caseFallbacksSl {
            guard low.hasSuffix(rule.suffix), low.count > rule.suffix.count + 2 else { continue }
            let st = SlGrammarRules.foldSl(String(low.dropLast(rule.suffix.count)))
            for cand in [st, st + "a", st + "o", st + "e", st + "i"] {
                guard let b = slLex(cand).first(where: { Self.nounAdjPropn.contains($0.pos) }) else { continue }
                let fd = (rule.dualOverride && inDualCtx) ? ["case": "nom", "num": "du"] : rule.features
                let lbl = (rule.dualOverride && inDualCtx) ? "DUAL" : rule.label
                let isDu = fd["num"] == "du"
                let cids = fd["case"].map { ["sl:case:\($0.uppercased())"] } ?? []
                let cards = enrichCards(helper.cardsForIds(cids), low: low, pos: b.pos, isDual: isDu)
                let firstSense = b.senses.components(separatedBy: " | ").first ?? ""
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: [firstSense], cards: cards, subpos: lbl, features: fd,
                        meta: V2NotesConcepts(extraConcepts: isDu ? ["sl:dual_number"] : ["sl:six_cases"])
                    )
                )
            }
        }
        return nil
    }

    private func tryDualVerbFallback(_ raw: String, low: String) -> UniversalEntry? {
        guard low.count > 4 else { return nil }
        for (dsuf, per) in [("va", "1"), ("ta", "3")] where low.hasSuffix(dsuf) {
            let st = SlGrammarRules.foldSl(String(low.dropLast(2)))
            let ends =
                (st.hasSuffix("a") || st.hasSuffix("e") || st.hasSuffix("i"))
                ? ["ti"] : ["ti", "ati", "eti", "iti"]
            for end in ends {
                guard let b = slLex(st + end).first(where: { $0.pos == "verb" }) else { continue }
                let cards = enrichCards(
                    helper.cards("sl:num:DUAL", "sl:tense:PRS"), low: low, pos: "verb", isDual: true
                )
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["\(per)du DUAL present of \(b.lemma) (\(b.shortGloss))"], cards: cards,
                        subpos: "DUAL \(per)du pres", features: ["num": "du", "per": per, "tense": "pres"],
                        meta: V2NotesConcepts(extraConcepts: ["sl:dual_number"])
                    )
                )
            }
        }
        return nil
    }

    private func tryDualDatInsFallback(_ raw: String, low: String) -> UniversalEntry? {
        guard low.count > 5 else { return nil }
        for (suf, adds) in Self.dualDatInsRules where low.hasSuffix(suf) {
            let st = SlGrammarRules.foldSl(String(low.dropLast(suf.count)))
            for a in adds {
                guard let b = slLex(st + a).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
                let cards = enrichCards(
                    helper.cards("sl:num:DUAL", "sl:case:DAT"), low: low, pos: b.pos, isDual: true
                )
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: ["DUAL dat/ins of \(b.lemma) (\(b.shortGloss))"], cards: cards,
                        subpos: "DUAL dat/ins", features: ["num": "du", "case": "dat"],
                        meta: V2NotesConcepts(extraConcepts: ["sl:dual_number", "sl:six_cases"])
                    )
                )
            }
        }
        return nil
    }
}
