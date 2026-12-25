import Foundation

/// Offline Macedonian (`mk`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class MkGrammarAnalyzer: V2GrammarAnalyzing {
    private static let graveClitics: Set<String> = ["ѝ", "нѐ", "сѐ"]
    private static let deixEn: [String: String] = ["neutral": "the", "proximal": "this", "distal": "that"]
    private static let seReflPrevs: Set<String> = ["ќе", "да", "не", "си", "ми", "ти", "му", "јави", "гледаме"]
    private static let seReflNexts: Set<String> = ["гледаме", "зборува", "наоѓа", "случува", "видиме", "враќам"]
    private static let tiDatPrevs: Set<String> = [
        "ќе", "да", "не", "јас", "тој", "таа", "ние", "дадов", "кажав", "пратам", "помогнам"
    ]
    private static let siAuxPrevs: Set<String> = ["ти", "како", "каде", "кој", "не", "да", "дека", "дали"]
    private static let siReflPrevEndings = ["от", "ов", "он", "та", "ва", "на", "то", "во", "но", "в", "м", "ш"]
    private static let vocPrevsMk: Set<String> = ["здраво", "еј", "чао", "драги", "мили", ","]
    private static let defFeatTags = ["PROX", "DIST", "REMT", "DEF"]
    private static let lPtcpEndings = ["л", "ла", "ло", "ле"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let nPtcpStemEnds = ["а", "и", "е", "ува", "ва"]
    private static let lPtcpStemEnds = ["а", "и", "е", "ува"]
    private static let pluralSuffixes = ["ови", "еви", "иња", "и", "а"]
    private static let lPtcpFallbacks: [(suffix: String, feats: [String: String])] = [
        ("ле", ["form": "l_ptcp", "num": "pl"]),
        ("ла", ["form": "l_ptcp", "gen": "f", "num": "sg"]),
        ("ло", ["form": "l_ptcp", "gen": "n", "num": "sg"]),
        ("л", ["form": "l_ptcp", "gen": "m", "num": "sg"])
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func mkLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func mkInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 25)
    }

    private func mkParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 45) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                if out["1s_pres"] == nil && ps.isSuperset(of: ["PRS", "1", "SG"]) {
                    out["1s_pres"] = surf
                } else if out["2s_pres"] == nil && ps.isSuperset(of: ["PRS", "2", "SG"]) {
                    out["2s_pres"] = surf
                } else if out["1p_pres"] == nil && ps.isSuperset(of: ["PRS", "1", "PL"]) {
                    out["1p_pres"] = surf
                } else if out["aor_1s"] == nil && (ps.contains("AOR") || ps.contains("PST"))
                    && ps.contains("1") && ps.contains("SG")
                {
                    out["aor_1s"] = surf
                } else if out["l_ptcp"] == nil && (ps.contains("L_PTCP") || ps.contains("V.PTCP"))
                    && ps.contains("MASC") && ps.contains("SG")
                {
                    out["l_ptcp"] = surf
                }
            }
            return out
        }
    }

    private func buildMkEntry(_ spec: V2EntrySpec) -> UniversalEntry {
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
                reading: spec.reading.isEmpty ? MkGrammarRules.romanizeMk(spec.surface) : spec.reading,
                subpos: spec.subpos, morphemes: spec.morphemes, features: spec.features,
                paradigm: spec.paradigm, meta: metaOut
            )
        )
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: MkGrammarRules.tokenRegexMk) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: MkGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: MkGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: MkGrammarRules.letterRegex) {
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
                    helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "mk:pos:noun", includeReading: true)
                )
            default:
                let wo = p2ord[pi] ?? 0
                let prevN = wo > 0 ? MkGrammarRules.foldMk(rawPieces[wIdxs[wo - 1]].raw) : ""
                let nextN = wo + 1 < wIdxs.count ? MkGrammarRules.foldMk(rawPieces[wIdxs[wo + 1]].raw) : ""
                tokens.append(processWordToken(piece, prevN: prevN, nextN: nextN, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawJoined = MkGrammarRules.foldMk(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { MkGrammarRules.foldMk(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = MkGrammarRules.detectConstructions(
            tokens: &tokens, wordIdxs: wordIdxs, evidentialCard: helper.store.cards["mk:mood:evidential"]
        )
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func processWordToken(
        _ piece: V2RawPiece, prevN: String, nextN: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let rm = helper.store.registerMarkers[MkGrammarRules.foldMk(piece.raw)]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        var prim = analyzeWord(piece.raw, prevNorm: prevN, nextNorm: nextN)
        if prim == nil, let rm {
            let varLow = rm.variety.lowercased()
            prim = buildMkEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.stdEquiv, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("mk:pos:adv"), subpos: varLow,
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

    private func enrichCardsMk(
        _ base: [UniversalCard], norm: String, pos: String, defKind: String = ""
    ) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        switch defKind {
        case "def_proximal": push("mk:def:proximal", front: true)
        case "def_distal": push("mk:def:distal", front: true)
        case "def_neutral": push("mk:def:neutral", front: true)
        default: break
        }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push(norm == "на" ? "mk:prep:na" : "mk:prep:core")
        case "conj", "conj_sub": push("mk:conj:core")
        case "pron", "det": push("mk:pron:core")
        case "adj": push("mk:pos:adj")
        case "adv", "part", "intj": push("mk:pos:adv")
        case "verb", "aux": push("mk:tense:PRS")
        default: push("mk:pos:noun")
        }
        return out
    }

    private func splitDefMorphemes(
        _ raw: String, norm: String, short: String, pos: String, defKind: String
    ) -> [MorphemePiece]? {
        let wantDeix = defKind.replacingOccurrences(of: "def_", with: "")
        for rule in MkGrammarRules.defSuffixesMk {
            if rule.deixis == wantDeix && norm.hasSuffix(rule.suffix) && norm.count > rule.suffix.count + 1 {
                return [
                    MorphemePiece(form: String(raw.dropLast(rule.suffix.count)), gloss: short, role: pos),
                    MorphemePiece(form: String(raw.suffix(rule.suffix.count)), gloss: rule.kindLabel, role: "det")
                ]
            }
        }
        return nil
    }

    private func trySplit3WayArticle(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4 else { return nil }
        for rule in MkGrammarRules.defSuffixesMk {
            guard norm.hasSuffix(rule.suffix), norm.count > rule.suffix.count + 1 else { continue }
            let baseS = String(norm.dropLast(rule.suffix.count))
            var cands = rule.stemAdds.map { baseS + $0 }
            if baseS.hasSuffix("и") && baseS.count >= 4 {
                let s1 = String(baseS.dropLast())
                cands.append(contentsOf: [s1, "\(s1)а", "\(s1)о"])
            }
            if baseS.hasSuffix("ови") && baseS.count >= 5 {
                cands.append(String(baseS.dropLast(3)))
            }
            for cand in cands {
                guard let b = mkLex(cand).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
                let defKind = "def_\(rule.deixis)"
                let sufR = String(raw.suffix(rule.suffix.count))
                let deixEn = Self.deixEn[rule.deixis] ?? ""
                return buildMkEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos,
                        shortGloss: String("\(deixEn) \(b.shortGloss)".prefix(20)),
                        senses: ["\(rule.deixis) definite (\(rule.kindLabel)) of \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCardsMk(helper.cards(rule.cardId), norm: norm, pos: b.pos, defKind: defKind),
                        subpos: rule.kindLabel,
                        morphemes: [
                            MorphemePiece(
                                form: String(raw.dropLast(rule.suffix.count)), gloss: b.shortGloss, role: b.pos
                            ),
                            MorphemePiece(form: sufR, gloss: rule.kindLabel, role: "det")
                        ],
                        features: ["def": defKind],
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes,
                            extraNote:
                                "Macedonian 3-way deictic article -\(sufR) (\(rule.kindLabel)) on \(b.lemma).",
                            extraConcepts: ["mk:three_way_articles", "core:definite"]
                        )
                    )
                )
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String, prevNorm: String, nextNorm: String) -> UniversalEntry? {
        let low = raw.lowercased()
        let norm = MkGrammarRules.foldMk(raw)
        if let e = analyzeClosedExact(raw, low: low, norm: norm, prevNorm: prevNorm, nextNorm: nextNorm) { return e }
        if let e = analyzeLexOrInfl(raw, norm: norm, prevNorm: prevNorm) { return e }
        if let e = trySplit3WayArticle(raw, norm: norm) { return e }
        if let e = tryProductiveFallbackMk(raw, norm: norm, prevNorm: prevNorm) { return e }
        if raw.first?.isUppercase == true {
            return buildMkEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("mk:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func analyzeGraveClitic(_ raw: String, low: String) -> UniversalEntry? {
        var gScalars = String.UnicodeScalarView()
        for sc in low.unicodeScalars {
            gScalars.append(sc.value == 0x00E8 ? Unicode.Scalar(0x0450)! : sc)
        }
        let normG = String(gScalars)
        guard Self.graveClitics.contains(normG), let sp = MkGrammarRules.closedExactMk[normG] else { return nil }
        let exC = normG != "сѐ" ? ["mk:clitic_doubling"] : []
        return buildMkEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: helper.cardsForIds(sp.cardIds),
                subpos: "accented", features: sp.features, meta: V2NotesConcepts(extraConcepts: exC)
            )
        )
    }

    private func analyzeClosedExact(
        _ raw: String, low: String, norm: String, prevNorm: String, nextNorm: String
    ) -> UniversalEntry? {
        if let e = analyzeGraveClitic(raw, low: low) { return e }
        guard let spec = MkGrammarRules.closedExactMk[norm] else { return nil }
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if norm == "се" && (Self.seReflPrevs.contains(prevNorm) || Self.seReflNexts.contains(nextNorm)) {
            rp = "pron"
            rlem = "се"
            rgl = "self / each other (refl.)"
            feats = ["case": "acc", "refl": "yes"]
            cids = ["mk:pron:core"]
        } else if norm == "ти" && Self.tiDatPrevs.contains(prevNorm) {
            rlem = "ти"
            rgl = "to you (dat. clitic)"
            feats = ["case": "dat", "per": "2", "num": "sg"]
            cids = ["mk:clitic:doubling", "mk:pron:core"]
        } else if norm == "си" && !prevNorm.isEmpty && !Self.siAuxPrevs.contains(prevNorm)
            && Self.siReflPrevEndings.contains(where: { prevNorm.hasSuffix($0) })
        {
            rp = "pron"
            rlem = "си"
            rgl = "refl. dative clitic"
            feats = ["case": "dat", "refl": "yes"]
            cids = ["mk:pron:core"]
        }
        let unote = mkLex(MkGrammarRules.foldMk(rlem)).first?.usageNotes ?? ""
        return buildMkEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl,
                senses: ["\(rgl) (\(rlem))"], cards: enrichCardsMk(helper.cardsForIds(cids), norm: norm, pos: rp),
                subpos: feats["case"] ?? feats["tense"] ?? "", features: feats,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, extraConcepts: Self.closedExtraConcepts(norm)
                )
            )
        )
    }

    private static func closedExtraConcepts(_ norm: String) -> [String] {
        switch norm {
        case "на", "во", "со": return ["mk:analytic_cases_chat"]
        case "да", "ќе": return ["mk:da_ke_clauses"]
        default: return []
        }
    }

    private func analyzeLexOrInfl(_ raw: String, norm: String, prevNorm: String) -> UniversalEntry? {
        let lex = mkLex(norm)
        let infl = mkInfl(norm)
        let bestLex = lex.first
        let hasDeixSuf = MkGrammarRules.detectMkDeixisSuffix(norm) != nil
        let bestInfl = infl.min { a, b in
            inflRankKey(a, norm: norm, prevNorm: prevNorm, hasDeixSuf: hasDeixSuf)
                < inflRankKey(b, norm: norm, prevNorm: prevNorm, hasDeixSuf: hasDeixSuf)
        }
        if let bi = bestInfl, shouldUseInfl(norm: norm, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, norm: norm, row: bi)
        }
        if let bl = bestLex {
            return buildLexEntry(raw, norm: norm, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func inflRankKey(
        _ r: GrammarInflRow, norm: String, prevNorm: String, hasDeixSuf: Bool
    ) -> (Int, Int, Int, Int, Int) {
        let k0 = (hasDeixSuf && Self.defFeatTags.contains(where: { r.features.contains($0) })) ? 0 : 1
        let k1 = (r.features.contains("VOC") && Self.vocPrevsMk.contains(prevNorm)) ? 0 : 1
        let k2 = (r.features.contains("PASS") && MkGrammarRules.imaFormsMk.contains(prevNorm)) ? 0 : 1
        let k3 = r.pos == "verb" ? 0 : 1
        let k4 =
            ((r.features.contains("L_PTCP") || r.features.contains("V.PTCP"))
                && Self.lPtcpEndings.contains(where: { norm.hasSuffix($0) })) ? 0 : 1
        return (k0, k1, k2, k3, k4)
    }

    private func shouldUseInfl(norm: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow) -> Bool {
        guard let bl = bestLex else { return true }
        if MkGrammarRules.foldMk(bestInfl.surf) != MkGrammarRules.foldMk(bestInfl.lemma)
            && !Self.closedPos.contains(bl.pos)
        {
            return
                !(bl.pos == "noun" && MkGrammarRules.foldMk(bl.surf) == norm
                && bl.freqRank < 1_000 && !Self.defFeatTags.contains(where: { bestInfl.features.contains($0) }))
        }
        return false
    }

    private func buildInflEntry(_ raw: String, norm: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = mkLex(MkGrammarRules.foldMk(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = MkGrammarRules.humanMkFeats(row.features, aspect: asp)
        var fDict = fr.features
        var fCards = fr.cardIds
        if (fDict["def"] ?? "").hasPrefix("def"), let ds = MkGrammarRules.detectMkDeixisSuffix(norm) {
            fDict["def"] = "def_\(ds.deixis)"
            fCards = [ds.cardId] + fCards.filter { !$0.hasPrefix("mk:def:") }
        }
        let defKind = fDict["def"] ?? ""
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        let morphs =
            (defKind.hasPrefix("def_") && (row.pos == "noun" || row.pos == "adj"))
            ? splitDefMorphemes(raw, norm: norm, short: short, pos: row.pos, defKind: defKind) : nil
        let exC: [String] =
            defKind.hasPrefix("def_")
            ? ["mk:three_way_articles"]
            : (fDict["form"] == "l_ptcp" ? ["mk:evidential_l_mood"] : [])
        return buildMkEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: enrichCardsMk(helper.cardsForIds(fCards), norm: norm, pos: row.pos, defKind: defKind),
                reading: MkGrammarRules.romanizeMk(raw), subpos: fr.label, morphemes: morphs,
                features: fDict, paradigm: row.pos == "verb" ? mkParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: base?.usageNotes ?? "", extraNote: base?.preferredNote ?? "", extraConcepts: exC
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
            fCards.append(asp == "pfv" ? "mk:asp:PFV" : "mk:asp:IPFV")
        }
        if let bi = bestInfl, bi.pos == row.pos {
            let fr = MkGrammarRules.humanMkFeats(bi.features, aspect: asp)
            fDict = fr.features
            fCards.append(contentsOf: fr.cardIds)
            fLbl = fr.label
        }
        return buildMkEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCardsMk(
                    helper.cardsForIds(fCards), norm: norm, pos: row.pos, defKind: fDict["def"] ?? ""
                ),
                reading: row.reading.isEmpty ? MkGrammarRules.romanizeMk(raw) : row.reading,
                subpos: fLbl, features: fDict,
                paradigm: row.pos == "verb" ? mkParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func tryProductiveFallbackMk(_ raw: String, norm: String, prevNorm: String) -> UniversalEntry? {
        guard norm.count >= 4 else { return nil }
        if norm.count >= 5 && (norm.hasSuffix("е") || norm.hasSuffix("у")),
            let b = mkLex(String(norm.dropLast())).first(where: { $0.pos == "noun" })
        {
            return buildMkEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "noun", shortGloss: b.shortGloss,
                    senses: ["vocative direct address of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards("mk:case:VOC", "mk:pos:noun"), subpos: "voc",
                    features: ["case": "voc", "num": "sg"]
                )
            )
        }
        if (norm.hasSuffix("но") || norm.hasSuffix("то")) && MkGrammarRules.imaFormsMk.contains(prevNorm) {
            let st = String(norm.dropLast(2))
            for add in Self.nPtcpStemEnds {
                guard let b = mkLex(st + add).first(where: { $0.pos == "verb" }) else { continue }
                return buildMkEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["neuter participle (\(b.lemma)) for има-perfect"],
                        cards: helper.cards("mk:tense:IMA_PERF"), subpos: "n-ptcp",
                        features: ["form": "n_ptcp"]
                    )
                )
            }
        }
        return tryParticipleAndPluralFallback(raw, norm: norm)
    }

    private func tryParticipleAndPluralFallback(_ raw: String, norm: String) -> UniversalEntry? {
        for (lsuf, lfd) in Self.lPtcpFallbacks {
            guard norm.hasSuffix(lsuf), norm.count > lsuf.count + 2 else { continue }
            let st = String(norm.dropLast(lsuf.count))
            for ve in Self.lPtcpStemEnds {
                guard let b = mkLex(st + ve).first(where: { $0.pos == "verb" }) else { continue }
                return buildMkEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["active -л participle of \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards("mk:mood:evidential"), subpos: "l-ptcp", features: lfd
                    )
                )
            }
        }
        for psuf in Self.pluralSuffixes {
            guard norm.hasSuffix(psuf), norm.count > psuf.count + 2 else { continue }
            let st = String(norm.dropLast(psuf.count))
            for cn in [st, "\(st)а", "\(st)о", "\(st)е"] {
                guard let b = mkLex(cn).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
                return buildMkEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                        cards: enrichCardsMk([], norm: norm, pos: b.pos),
                        subpos: "pl", features: ["num": "pl"]
                    )
                )
            }
        }
        return nil
    }
}
