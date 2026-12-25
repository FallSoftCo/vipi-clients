import Foundation

/// Offline Belarusian (`be`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class BeGrammarAnalyzer: V2GrammarAnalyzing {
    private static let infEndings = ["ць", "ці", "чы"]
    private static let pastEndings = ["ў", "ла", "ло", "лі"]
    private static let syabraVocPrevs: Set<String> = ["прывітанне", "добры", "дзякуй", "пакуль", ","]
    private static let prepTargetPos: Set<String> = ["noun", "adj", "pron"]
    private static let coreFeatTags = ["NOM", "ACC", "GEN", "LOC", "INS", "PRS"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let presInfEndings = ["аць", "яць", "іць", "ыць", "ваць", "ець", "ць"]
    private static let fallbackPos: Set<String> = ["noun", "adj", "propn"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func beLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func beInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 20)
    }

    private func beParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 40) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                if out["1s_pres"] == nil && (ps.contains("PRS") || ps.contains("FUT"))
                    && ps.contains("1") && ps.contains("SG")
                {
                    out["1s_pres"] = surf
                } else if out["3s_pres"] == nil && (ps.contains("PRS") || ps.contains("FUT"))
                    && ps.contains("3") && ps.contains("SG")
                {
                    out["3s_pres"] = surf
                } else if out["past_m"] == nil && ps.contains("PST") && ps.contains("MASC") && ps.contains("SG") {
                    out["past_m"] = surf
                } else if out["past_pl"] == nil && ps.contains("PST") && ps.contains("PL") {
                    out["past_pl"] = surf
                }
            }
            return out
        }
    }

    private func buildBeEntry(_ spec: V2EntrySpec) -> UniversalEntry {
        let metaOut = V2NotesConcepts(
            usageNotes: spec.meta.usageNotes, extraNote: spec.meta.extraNote,
            registerTag: spec.meta.registerTag,
            conceptPos: spec.meta.conceptPos ?? (spec.pos == "aux" ? "verb" : spec.pos),
            extraConcepts: spec.meta.extraConcepts
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: spec.surface, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.shortGloss,
                senses: spec.senses, cards: spec.cards,
                reading: spec.reading.isEmpty ? BeGrammarRules.romanizeBe(spec.surface) : spec.reading,
                subpos: spec.subpos, morphemes: spec.morphemes, features: spec.features,
                paradigm: spec.paradigm, meta: metaOut
            )
        )
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: BeGrammarRules.tokenRegexBe) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: BeGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: BeGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: BeGrammarRules.letterRegex) {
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
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "be:pos:noun", includeReading: true)
                )
            default:
                let wo = p2ord[pi] ?? 0
                let prevN = wo > 0 ? BeGrammarRules.foldBe(rawPieces[wIdxs[wo - 1]].raw) : ""
                let nextN = wo + 1 < wIdxs.count ? BeGrammarRules.foldBe(rawPieces[wIdxs[wo + 1]].raw) : ""
                tokens.append(processWordToken(piece, prevN: prevN, nextN: nextN, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawJoined = BeGrammarRules.foldBe(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { BeGrammarRules.foldBe(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = BeGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func processWordToken(
        _ piece: V2RawPiece, prevN: String, nextN: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let rm = helper.store.registerMarkers[BeGrammarRules.foldBe(piece.raw)]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        var prim = analyzeWord(piece.raw, prevNorm: prevN, nextNorm: nextN, depth: 0)
        if prim == nil, let rm {
            let varLow = rm.variety.lowercased()
            prim = buildBeEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.stdEquiv, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("be:pos:adv"), subpos: varLow,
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

    private func enrichCardsBe(_ base: [UniversalCard], norm: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            out.append(card)
        }
        if norm.contains("ў") { push("be:phon:short_u") }
        if BeGrammarRules.akannePairsBe[norm] != nil { push("be:phon:akanne") }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push("be:prep:core")
        case "conj", "conj_sub": push("be:conj:core")
        case "pron", "det": push("be:pron:core")
        case "adj": push("be:pos:adj")
        case "adv", "part", "intj": push("be:pos:adv")
        case "verb":
            push(Self.infEndings.contains(where: { norm.hasSuffix($0) }) ? "be:form:NFIN" : "be:tense:PRS")
        case "aux": push("be:tense:PRS")
        default: push("be:pos:noun")
        }
        return out
    }

    private func analyzeWord(_ raw: String, prevNorm: String, nextNorm: String, depth: Int) -> UniversalEntry? {
        let norm = BeGrammarRules.foldBe(raw)
        if let e = analyzeVocativeExact(raw, norm: norm, prevNorm: prevNorm) { return e }
        if let e = analyzeClosedExact(raw, norm: norm) { return e }
        if let e = analyzeLexOrInfl(raw, norm: norm, prevNorm: prevNorm) { return e }
        if let e = tryHyphenCompound(raw, norm: norm, depth: depth) { return e }
        if let e = tryProductiveFallbackBe(raw, norm: norm) { return e }
        if raw.first?.isUppercase == true {
            return buildBeEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"],
                    cards: enrichCardsBe(helper.cards("be:pos:noun"), norm: norm, pos: "propn"),
                    subpos: "name"
                )
            )
        }
        return nil
    }

    private func analyzeVocativeExact(_ raw: String, norm: String, prevNorm: String) -> UniversalEntry? {
        guard let voc = BeGrammarRules.vocativeExactBe[norm] else { return nil }
        if norm == "сябра" && !Self.syabraVocPrevs.contains(prevNorm) { return nil }
        return buildBeEntry(
            V2EntrySpec(
                surface: raw, lemma: voc.lemma, pos: "noun", shortGloss: voc.gloss,
                senses: ["vocative direct address of \(voc.lemma) (\(voc.gloss))"],
                cards: enrichCardsBe(helper.cards("be:case:VOC"), norm: norm, pos: "noun"),
                subpos: "voc", features: ["case": "voc", "num": "sg"],
                meta: V2NotesConcepts(extraConcepts: ["be:six_cases_voc"])
            )
        )
    }

    private func analyzeClosedExact(_ raw: String, norm: String) -> UniversalEntry? {
        guard let spec = BeGrammarRules.closedExactBe[norm] else { return nil }
        let unote = beLex(BeGrammarRules.foldBe(spec.lemma)).first?.usageNotes ?? ""
        var exC: [String] = []
        if norm.contains("ў") { exC.append("be:short_u_orthography") }
        if norm == "ці" { exC.append("be:ci_questions_chat") }
        return buildBeEntry(
            V2EntrySpec(
                surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss,
                senses: ["\(spec.gloss) (\(spec.lemma))"],
                cards: enrichCardsBe(helper.cardsForIds(spec.cardIds), norm: norm, pos: spec.pos),
                subpos: spec.features["case"] ?? spec.features["tense"] ?? "", features: spec.features,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exC)
            )
        )
    }

    private func analyzeLexOrInfl(_ raw: String, norm: String, prevNorm: String) -> UniversalEntry? {
        var lex = beLex(norm)
        var infl = beInfl(norm)
        if lex.isEmpty && infl.isEmpty && norm.hasPrefix("ў") && norm.count >= 3 {
            let altN = "у" + String(norm.dropFirst())
            lex = beLex(altN)
            infl = beInfl(altN)
        }
        let bestLex = lex.first
        let bestInfl = infl.min { a, b in
            inflRankKey(a, norm: norm, prevNorm: prevNorm) < inflRankKey(b, norm: norm, prevNorm: prevNorm)
        }
        if let bi = bestInfl, shouldUseInfl(norm: norm, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, norm: norm, row: bi)
        }
        if let bl = bestLex {
            return buildLexEntry(raw, norm: norm, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func inflRankKey(_ r: GrammarInflRow, norm: String, prevNorm: String) -> (Int, Int, Int) {
        let k0 =
            (BeGrammarRules.prepCasesBe[prevNorm] != nil && Self.prepTargetPos.contains(r.pos))
            ? 0 : (r.pos == "verb" ? 0 : 1)
        let k1 =
            (r.features.contains("PST") && Self.pastEndings.contains(where: { norm.hasSuffix($0) })) ? 0 : 1
        let k2 = Self.coreFeatTags.contains(where: { r.features.contains($0) }) ? 0 : 1
        return (k0, k1, k2)
    }

    private func shouldUseInfl(norm: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow) -> Bool {
        guard let bl = bestLex else { return true }
        if BeGrammarRules.foldBe(bestInfl.surf) != BeGrammarRules.foldBe(bestInfl.lemma)
            && !Self.closedPos.contains(bl.pos)
        {
            return
                !(bl.pos == "noun" && BeGrammarRules.foldBe(bl.surf) == norm
                && bl.freqRank < 1_200 && bestInfl.pos != "noun")
        }
        return false
    }

    private func buildInflEntry(_ raw: String, norm: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = beLex(BeGrammarRules.foldBe(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = BeGrammarRules.humanBeFeats(row.features, aspect: asp)
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        let akNote = BeGrammarRules.akannePairsBe[norm]?.note ?? ""
        var exC: [String] = []
        if norm.contains("ў") { exC.append("be:short_u_orthography") }
        if BeGrammarRules.akannePairsBe[norm] != nil { exC.append("be:akanne_yakanne") }
        return buildBeEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: enrichCardsBe(helper.cardsForIds(fr.cardIds), norm: norm, pos: row.pos),
                reading: BeGrammarRules.romanizeBe(raw), subpos: fr.label,
                morphemes: [
                    MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: row.pos)
                ],
                features: fr.features, paradigm: row.pos == "verb" ? beParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: base?.usageNotes ?? "",
                    extraNote: akNote.isEmpty ? (base?.preferredNote ?? "") : akNote,
                    extraConcepts: exC
                )
            )
        )
    }

    private func buildLexEntry(
        _ raw: String, norm: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        let gen = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "gen")
        let asp = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "asp")
        var fDict: [String: String] = [:]
        var fCards: [String] = []
        var fLbl = row.subpos
        if !gen.isEmpty { fDict["gen"] = gen }
        if !asp.isEmpty {
            fDict["asp"] = asp
            fCards.append(asp == "pfv" ? "be:asp:PFV" : "be:asp:IPFV")
        }
        if let bi = bestInfl, bi.pos == row.pos {
            let fr = BeGrammarRules.humanBeFeats(bi.features, aspect: asp)
            fDict = fr.features
            fCards.append(contentsOf: fr.cardIds)
            fLbl = fr.label
        }
        let akNote = BeGrammarRules.akannePairsBe[norm]?.note ?? ""
        var exC: [String] = []
        if norm.contains("ў") { exC.append("be:short_u_orthography") }
        if BeGrammarRules.akannePairsBe[norm] != nil { exC.append("be:akanne_yakanne") }
        return buildBeEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCardsBe(helper.cardsForIds(fCards), norm: norm, pos: row.pos),
                reading: row.reading.isEmpty ? BeGrammarRules.romanizeBe(raw) : row.reading,
                subpos: fLbl, features: fDict,
                paradigm: row.pos == "verb" ? beParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes,
                    extraNote: akNote.isEmpty ? row.preferredNote : akNote,
                    extraConcepts: exC
                )
            )
        )
    }

    private func tryHyphenCompound(_ raw: String, norm: String, depth: Int) -> UniversalEntry? {
        guard depth < 2, raw.contains("-"), !norm.hasPrefix("-") else { return nil }
        let partsH = raw.split(separator: "-", omittingEmptySubsequences: true).map(String.init)
        guard partsH.count >= 2 else { return nil }
        let firstPart = partsH[0]
        let lastPart = partsH[partsH.count - 1]
        guard let headP = analyzeWord(lastPart, prevNorm: "", nextNorm: "", depth: depth + 1) else { return nil }
        let leftP = analyzeWord(firstPart, prevNorm: "", nextNorm: "", depth: depth + 1)
        return buildBeEntry(
            V2EntrySpec(
                surface: raw, lemma: "\(leftP?.lemma ?? firstPart)-\(headP.lemma)",
                pos: headP.pos, shortGloss: headP.shortGloss,
                senses: ["hyphenated compound (\(firstPart) + \(lastPart))"],
                cards: headP.cards, subpos: headP.subpos,
                morphemes: [
                    MorphemePiece(
                        form: firstPart, gloss: leftP?.shortGloss ?? firstPart, role: leftP?.pos ?? "noun"
                    ),
                    MorphemePiece(form: "-\(lastPart)", gloss: headP.shortGloss, role: headP.pos)
                ],
                features: headP.features
            )
        )
    }

    private func tryProductiveFallbackBe(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4 else { return nil }
        if let e = tryReflexiveFallback(raw, norm: norm) { return e }
        if let e = tryVerbFallback(raw, norm: norm) { return e }
        return tryCaseFallback(raw, norm: norm)
    }

    private func tryReflexiveFallback(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 5, norm.hasSuffix("ся") || norm.hasSuffix("ца") else { return nil }
        if norm.hasSuffix("цца") {
            let stem = String(norm.dropLast(3))
            for end in ["ць", "ці"] {
                guard let b = beLex(stem + end).first(where: { $0.pos == "verb" }) else { continue }
                return buildBeEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["reflexive form of \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCardsBe(helper.cards("be:tense:PRS"), norm: norm, pos: "verb"),
                        subpos: "refl.", features: ["refl": "yes"]
                    )
                )
            }
        }
        let baseS = String(norm.dropLast(2))
        let inflRow = beInfl(baseS).first
        let lexRow = inflRow == nil ? beLex(baseS).first(where: { $0.pos == "verb" }) : nil
        guard let lem = inflRow?.lemma ?? lexRow?.lemma else { return nil }
        let feats = inflRow?.features ?? ""
        let base = beLex(BeGrammarRules.foldBe(lem)).first
        let fr = feats.isEmpty ? nil : BeGrammarRules.humanBeFeats(feats)
        var fDict = fr?.features ?? [:]
        fDict["refl"] = "yes"
        let fLbl = fr?.label ?? ""
        return buildBeEntry(
            V2EntrySpec(
                surface: raw, lemma: lem, pos: "verb", shortGloss: base?.shortGloss ?? lem,
                senses: ["reflexive form of \(lem)"],
                cards: enrichCardsBe(helper.cardsForIds(fr?.cardIds ?? []), norm: norm, pos: "verb"),
                subpos: "\(fLbl) refl.".trimmingCharacters(in: .whitespaces), features: fDict
            )
        )
    }

    private func tryVerbFallback(_ raw: String, norm: String) -> UniversalEntry? {
        for rule in BeGrammarRules.pastFallbackBe {
            guard norm.hasSuffix(rule.suffix), norm.count > rule.suffix.count + 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            for end in ["ць", "ці"] {
                guard let b = beLex(st + end).first(where: { $0.pos == "verb" }) else { continue }
                return buildBeEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["past tense of \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCardsBe(helper.cards("be:tense:PST"), norm: norm, pos: "verb"),
                        subpos: "past", features: rule.features
                    )
                )
            }
        }
        for rule in BeGrammarRules.presFallbackBe {
            guard norm.hasSuffix(rule.suffix), norm.count > rule.suffix.count + 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            for end in Self.presInfEndings {
                guard let b = beLex(st + end).first(where: { $0.pos == "verb" }) else { continue }
                return buildBeEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["conjugated form of \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCardsBe(helper.cards("be:tense:PRS"), norm: norm, pos: "verb"),
                        subpos: "pres/fut", features: rule.features
                    )
                )
            }
        }
        return nil
    }

    private func tryCaseFallback(_ raw: String, norm: String) -> UniversalEntry? {
        for rule in BeGrammarRules.caseFallbackBe {
            guard norm.hasSuffix(rule.suffix), norm.count > rule.suffix.count + 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            var cands = [st, "\(st)а", "\(st)я", "\(st)о", "\(st)е", "\(st)ы", "\(st)і"]
            if st.hasSuffix("дз") { cands.append("\(st.dropLast(2))д") }
            if st.hasSuffix("ц") { cands.append("\(st.dropLast(1))т") }
            for c in cands {
                guard let b = beLex(c).first(where: { Self.fallbackPos.contains($0.pos) }) else { continue }
                let cids = rule.features["case"].map { ["be:case:\($0.uppercased())"] } ?? []
                return buildBeEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                        cards: enrichCardsBe(helper.cardsForIds(cids), norm: norm, pos: b.pos),
                        subpos: rule.label, features: rule.features
                    )
                )
            }
        }
        return nil
    }
}
