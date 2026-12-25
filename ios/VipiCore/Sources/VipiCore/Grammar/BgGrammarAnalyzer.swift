import Foundation

/// Offline Bulgarian (`bg`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class BgGrammarAnalyzer: V2GrammarAnalyzing {
    private static let fullDefEndings = ["ът", "ят", "ият"]
    private static let defSortEndings = ["ът", "ят", "та", "то", "те", "ият", "ия"]
    private static let lPtcpEndings = ["л", "ла", "ло", "ли"]
    private static let siAuxPrevs: Set<String> = ["ти", "как", "къде", "кой", "не", "да", "че", "дали"]
    private static let siReflPrevEndings = ["ът", "ят", "та", "то", "те", "а", "я", "х", "м", "ш", "ме", "те"]
    private static let teAccPrevs: Set<String> = ["тебе", "теб", "аз", "не", "ще", "да", "кой", "как"]
    private static let tiDatPrevs: Set<String> = [
        "тебе", "теб", "ще", "да", "не", "аз", "той", "тя", "ние", "дадох", "казах", "пратя", "изпратя"
    ]
    private static let vocPrevsBg: Set<String> = ["здрасти", "здравей", "чао", "ей", "скъпи", "мили", ","]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let pluralNounSuffixes = ["ове", "еве", "ища", "и", "а"]
    private static let verbStemEndings = ["м", "я", "а", "ва", "вам"]
    private static let lPtcpFallbacks: [(suffix: String, feats: [String: String])] = [
        ("ли", ["form": "l_ptcp", "num": "pl"]),
        ("ла", ["form": "l_ptcp", "gen": "f", "num": "sg"]),
        ("ло", ["form": "l_ptcp", "gen": "n", "num": "sg"]),
        ("л", ["form": "l_ptcp", "gen": "m", "num": "sg"])
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func bgLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func bgInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 20)
    }

    private func bgParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 0) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                if out["2s_pres"] == nil && ps.isSuperset(of: ["PRS", "2", "SG"]) {
                    out["2s_pres"] = surf
                } else if out["3s_pres"] == nil && ps.isSuperset(of: ["PRS", "3", "SG"]) {
                    out["3s_pres"] = surf
                } else if out["1p_pres"] == nil && ps.isSuperset(of: ["PRS", "1", "PL"]) {
                    out["1p_pres"] = surf
                } else if out["aor_1s"] == nil && (ps.contains("AOR") || (ps.contains("PST") && ps.contains("PFV")))
                    && ps.contains("1") && ps.contains("SG")
                {
                    out["aor_1s"] = surf
                } else if out["l_ptcp"] == nil && ps.contains("V.PTCP") && ps.contains("MASC") && ps.contains("SG") {
                    out["l_ptcp"] = surf
                }
            }
            return out
        }
    }

    private func buildBgEntry(_ spec: V2EntrySpec) -> UniversalEntry {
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
                reading: spec.reading.isEmpty ? BgGrammarRules.romanizeBg(spec.surface) : spec.reading,
                subpos: spec.subpos, morphemes: spec.morphemes, features: spec.features,
                paradigm: spec.paradigm, meta: metaOut
            )
        )
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: BgGrammarRules.tokenRegexBg) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: BgGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: BgGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: BgGrammarRules.letterRegex) {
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
                    helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "bg:pos:noun", includeReading: true)
                )
            default:
                let wo = p2ord[pi] ?? 0
                let prevN = wo > 0 ? BgGrammarRules.foldBg(rawPieces[wIdxs[wo - 1]].raw) : ""
                let nextN = wo + 1 < wIdxs.count ? BgGrammarRules.foldBg(rawPieces[wIdxs[wo + 1]].raw) : ""
                tokens.append(processWordToken(piece, prevN: prevN, nextN: nextN, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawJoined = BgGrammarRules.foldBg(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { BgGrammarRules.foldBg(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = BgGrammarRules.detectConstructions(
            tokens: &tokens, wordIdxs: wordIdxs, evidentialCard: helper.store.cards["bg:mood:evidential"]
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
        let rm = helper.store.registerMarkers[BgGrammarRules.foldBg(piece.raw)]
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
            prim = buildBgEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.stdEquiv, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("bg:pos:adv"), subpos: varLow,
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

    private func enrichCardsBg(
        _ base: [UniversalCard], norm: String, pos: String, isDef: Bool = false
    ) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        if isDef {
            if Self.fullDefEndings.contains(where: { norm.hasSuffix($0) }) {
                push("bg:def:full_vs_short", front: true)
            }
            push("bg:def:article")
        }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push(norm == "на" ? "bg:prep:na" : "bg:prep:core")
        case "conj", "conj_sub": push("bg:conj:core")
        case "pron", "det": push("bg:pron:core")
        case "adj": push("bg:pos:adj")
        case "adv", "part", "intj": push("bg:pos:adv")
        case "verb", "aux": push("bg:tense:PRS")
        default: push("bg:pos:noun")
        }
        return out
    }

    private func splitDefMorphemes(_ raw: String, norm: String, short: String, pos: String) -> [MorphemePiece]? {
        for rule in BgGrammarRules.defSuffixesBg {
            if norm.hasSuffix(rule.suffix) && norm.count > rule.suffix.count + 1 {
                return [
                    MorphemePiece(form: String(raw.dropLast(rule.suffix.count)), gloss: short, role: pos),
                    MorphemePiece(
                        form: String(raw.suffix(rule.suffix.count)),
                        gloss: "the (\(rule.kindLabel))", role: "det"
                    )
                ]
            }
        }
        return nil
    }

    private func trySplitPostposedArticle(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4 else { return nil }
        for rule in BgGrammarRules.defSuffixesBg {
            guard norm.hasSuffix(rule.suffix), norm.count > rule.suffix.count + 1 else { continue }
            let baseS = String(norm.dropLast(rule.suffix.count))
            for add in rule.stemAdds {
                guard let b = bgLex(baseS + add).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else {
                    continue
                }
                let sufR = String(raw.suffix(rule.suffix.count))
                return buildBgEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos,
                        shortGloss: String("the \(b.shortGloss)".prefix(18)),
                        senses: ["definite form (\(rule.kindLabel)) of \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCardsBg(helper.cards(rule.cardId), norm: norm, pos: b.pos, isDef: true),
                        subpos: rule.kindLabel,
                        morphemes: [
                            MorphemePiece(
                                form: String(raw.dropLast(rule.suffix.count)),
                                gloss: b.shortGloss, role: b.pos
                            ),
                            MorphemePiece(form: sufR, gloss: "the (\(rule.kindLabel))", role: "det")
                        ],
                        features: ["def": "def"],
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes,
                            extraNote:
                                "Bulgarian postposed definite article -\(sufR) (\(rule.kindLabel)) "
                                + "attached to \(b.lemma).",
                            extraConcepts: ["bg:postposed_articles", "core:definite"]
                        )
                    )
                )
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String, prevNorm: String, nextNorm: String, depth: Int) -> UniversalEntry? {
        let low = raw.lowercased()
        let norm = BgGrammarRules.foldBg(raw)
        if let e = analyzeClosedExact(raw, low: low, norm: norm, prevNorm: prevNorm, nextNorm: nextNorm) { return e }
        if let e = analyzeLexOrInfl(raw, norm: norm, prevNorm: prevNorm) { return e }
        if let e = trySplitPostposedArticle(raw, norm: norm) { return e }
        if let e = tryProductiveFallbackBg(raw, norm: norm, depth: depth) { return e }
        if raw.first?.isUppercase == true {
            return buildBgEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("bg:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func analyzeClosedExact(
        _ raw: String, low: String, norm: String, prevNorm: String, nextNorm: String
    ) -> UniversalEntry? {
        if low == "ѝ", let sp = BgGrammarRules.closedExactBg["ѝ"] {
            return buildBgEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (тя)"], cards: helper.cardsForIds(sp.cardIds),
                    subpos: "dat.f", features: sp.features,
                    meta: V2NotesConcepts(extraConcepts: ["bg:clitic_doubling"])
                )
            )
        }
        guard let spec = BgGrammarRules.closedExactBg[norm] else { return nil }
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if norm == "си" && !Self.siAuxPrevs.contains(prevNorm)
            && !Self.lPtcpEndings.contains(where: { nextNorm.hasSuffix($0) })
            && Self.siReflPrevEndings.contains(where: { prevNorm.hasSuffix($0) })
        {
            rp = "pron"
            rlem = "си"
            rgl = "one’s own / refl.dat"
            feats = ["case": "dat", "refl": "yes"]
            cids = ["bg:pron:core"]
        } else if norm == "те" && Self.teAccPrevs.contains(prevNorm) {
            rlem = "ти"
            rgl = "you (acc. clitic)"
            feats = ["case": "acc", "per": "2", "num": "sg"]
            cids = ["bg:clitic:doubling", "bg:pron:core"]
        } else if norm == "ти" && Self.tiDatPrevs.contains(prevNorm) {
            rlem = "ти"
            rgl = "to you / your (dat. clitic)"
            feats = ["case": "dat", "per": "2", "num": "sg"]
            cids = ["bg:clitic:doubling", "bg:pron:core"]
        }
        let unote = bgLex(BgGrammarRules.foldBg(rlem)).first?.usageNotes ?? ""
        let exC: [String] =
            norm == "на" ? ["bg:analytic_case_na"] : ((norm == "да" || norm == "ще") ? ["bg:da_subjunctive"] : [])
        return buildBgEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl,
                senses: ["\(rgl) (\(rlem))"], cards: enrichCardsBg(helper.cardsForIds(cids), norm: norm, pos: rp),
                subpos: feats["case"] ?? feats["tense"] ?? "", features: feats,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exC)
            )
        )
    }

    private func analyzeLexOrInfl(_ raw: String, norm: String, prevNorm: String) -> UniversalEntry? {
        let lex = bgLex(norm)
        let infl = bgInfl(norm)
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

    private func inflRankKey(_ r: GrammarInflRow, norm: String, prevNorm: String) -> (Int, Int, Int, Int) {
        let k0 = (r.features.contains("DEF") && Self.defSortEndings.contains(where: { norm.hasSuffix($0) })) ? 0 : 1
        let k1 = (r.features.contains("VOC") && Self.vocPrevsBg.contains(prevNorm)) ? 0 : 1
        let k2 = r.pos == "verb" ? 0 : 1
        let k3 = (r.features.contains("V.PTCP") && Self.lPtcpEndings.contains(where: { norm.hasSuffix($0) })) ? 0 : 1
        return (k0, k1, k2, k3)
    }

    private func shouldUseInfl(norm: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow) -> Bool {
        guard let bl = bestLex else { return true }
        if bestInfl.surf.lowercased() != bestInfl.lemma.lowercased() && !Self.closedPos.contains(bl.pos) {
            return
                !(bl.pos == "noun" && BgGrammarRules.foldBg(bl.surf) == norm
                && bl.freqRank < 1_000 && !bestInfl.features.contains("DEF"))
        }
        return false
    }

    private func buildInflEntry(_ raw: String, norm: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = bgLex(BgGrammarRules.foldBg(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = BgGrammarRules.humanBgFeats(row.features, aspect: asp)
        let isDef = fr.features["def"] == "def"
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        let morphs =
            (isDef && (row.pos == "noun" || row.pos == "adj"))
            ? splitDefMorphemes(raw, norm: norm, short: short, pos: row.pos) : nil
        let exC: [String] =
            isDef
            ? ["bg:postposed_articles"]
            : (fr.features["form"] == "l_ptcp" ? ["bg:evidential_renarrated"] : [])
        return buildBgEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: enrichCardsBg(helper.cardsForIds(fr.cardIds), norm: norm, pos: row.pos, isDef: isDef),
                reading: BgGrammarRules.romanizeBg(raw), subpos: fr.label, morphemes: morphs,
                features: fr.features, paradigm: row.pos == "verb" ? bgParadigm(row.lemma) : [:],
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
            fCards.append(asp == "pfv" ? "bg:asp:PFV" : "bg:asp:IPFV")
        }
        if let bi = bestInfl, bi.pos == row.pos {
            let fr = BgGrammarRules.humanBgFeats(bi.features, aspect: asp)
            fDict = fr.features
            fCards.append(contentsOf: fr.cardIds)
            fLbl = fr.label
        }
        return buildBgEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCardsBg(
                    helper.cardsForIds(fCards), norm: norm, pos: row.pos, isDef: fDict["def"] == "def"
                ),
                reading: row.reading.isEmpty ? BgGrammarRules.romanizeBg(raw) : row.reading,
                subpos: fLbl, features: fDict,
                paradigm: row.pos == "verb" ? bgParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func tryProductiveFallbackBg(_ raw: String, norm: String, depth: Int) -> UniversalEntry? {
        if norm.count >= 4, let e = tryAdjNounAndParticipleFallback(raw, norm: norm) { return e }
        if depth < 2, let idx = raw.firstIndex(of: "-"), norm.hasPrefix("по-") || norm.hasPrefix("най-") {
            let pref = String(raw[..<idx])
            let stem = String(raw[raw.index(after: idx)...])
            if let subP = analyzeWord(stem, prevNorm: "", nextNorm: "", depth: depth + 1) {
                let deg = pref.lowercased() == "по" ? "comp" : "sup"
                let glP = deg == "comp" ? "more" : "most"
                let degWord = deg == "comp" ? "comparative" : "superlative"
                var feats = subP.features
                feats["deg"] = deg
                return buildBgEntry(
                    V2EntrySpec(
                        surface: raw, lemma: subP.lemma, pos: subP.pos,
                        shortGloss: String("\(glP) \(subP.shortGloss)".prefix(18)),
                        senses: ["\(degWord) of \(subP.lemma)"], cards: subP.cards, subpos: deg,
                        morphemes: [
                            MorphemePiece(form: "\(pref)-", gloss: glP, role: "part"),
                            MorphemePiece(form: stem, gloss: subP.shortGloss, role: subP.pos)
                        ],
                        features: feats
                    )
                )
            }
        }
        return nil
    }

    private func tryAdjNounAndParticipleFallback(_ raw: String, norm: String) -> UniversalEntry? {
        if let lastCh = norm.last, lastCh == "а" || lastCh == "о" || lastCh == "и" || lastCh == "я" {
            let st = String(norm.dropLast())
            for cAdj in [st, "\(st)ен", "\(st)ък", "\(st)ър", "\(st)и"] {
                guard let b = bgLex(cAdj).first(where: { $0.pos == "adj" }) else { continue }
                let fd: [String: String] =
                    lastCh == "и"
                    ? ["num": "pl"]
                    : ((lastCh == "а" || lastCh == "я") ? ["gen": "f", "num": "sg"] : ["gen": "n", "num": "sg"])
                return buildBgEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "adj", shortGloss: b.shortGloss,
                        senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                        cards: enrichCardsBg(helper.cards("bg:pos:adj"), norm: norm, pos: "adj"),
                        subpos: fd["gen"] ?? fd["num"] ?? "", features: fd
                    )
                )
            }
        }
        for psuf in Self.pluralNounSuffixes {
            guard norm.hasSuffix(psuf), norm.count > psuf.count + 2 else { continue }
            let st = String(norm.dropLast(psuf.count))
            for cn in [st, "\(st)а", "\(st)о", "\(st)е"] {
                guard let b = bgLex(cn).first(where: { $0.pos == "noun" }) else { continue }
                return buildBgEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "noun", shortGloss: b.shortGloss,
                        senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                        cards: enrichCardsBg(helper.cards("bg:pos:noun"), norm: norm, pos: "noun"),
                        subpos: "pl", features: ["num": "pl"]
                    )
                )
            }
        }
        for (lsuf, lfd) in Self.lPtcpFallbacks {
            guard norm.hasSuffix(lsuf), norm.count > lsuf.count + 2 else { continue }
            let st = String(norm.dropLast(lsuf.count))
            for ve in Self.verbStemEndings {
                guard let b = bgLex(st + ve).first(where: { $0.pos == "verb" }) else { continue }
                return buildBgEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["active -л participle of \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCardsBg(helper.cards("bg:tense:PERF"), norm: norm, pos: "verb"),
                        subpos: "l-ptcp", features: lfd
                    )
                )
            }
        }
        return nil
    }
}
