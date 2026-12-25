import Foundation

/// Offline Slovak (`sk`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class SkGrammarAnalyzer: V2GrammarAnalyzing {
    private static let siNextEndings = ["ť", "m", "š", "me", "te", "ú", "ia"]
    private static let siPrevRefl: Set<String> = [
        "chcem", "chcel", "chcela", "sadni", "kúpim", "kúpil", "pamätám", "myslím", "som", "by"
    ]
    private static let vyConceptWords: Set<String> = ["vy", "ste", "vám", "vás", "váš"]
    private static let vyCaps: Set<String> = ["Vy", "Vám", "Vás", "Váš"]
    private static let vyLower: Set<String> = ["ste", "máte", "môžete", "prepáčte", "počkajte"]
    private static let neExceptionsSk: Set<String> = [
        "nebo", "nedeľa", "nemocnica", "neskoro", "neskôr", "než",
        "nejaký", "nejaká", "nejaké", "nech", "nerv", "nebezpečný", "nešťastie"
    ]
    private static let prepTargetPos: Set<String> = ["noun", "adj", "pron"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let coreOpenPos: Set<String> = ["noun", "adj", "verb"]
    private static let aspectPrefixes = ["roz", "pre", "pri", "vy", "za", "na", "po", "do", "od", "ob"]
    private static let advEndings = ["sky", "cky", "ne", "no", "lo", "ko", "vo"]
    private static let vnEndings = ["nie", "nia", "niu", "nim", "ni", "tie", "tia", "tiu", "tim"]
    private static let vnStripRegex = try! NSRegularExpression(
        pattern: #"(?:nie|nia|niu|nim|ni|tie|tia|tiu|tim)$"#
    )

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func skLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func skInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 20)
    }

    private func skParadigm(_ lemma: String) -> [String: String] {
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

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: SkGrammarRules.tokenRegexSk) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: SkGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: SkGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: SkGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "sk:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevLow = wo > 0 ? rawPieces[wIdxs[wo - 1]].raw.lowercased() : ""
                let nextLow = wo + 1 < wIdxs.count ? rawPieces[wIdxs[wo + 1]].raw.lowercased() : ""
                tokens.append(processWordToken(piece, prevLow: prevLow, nextLow: nextLow, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawJoined = SkGrammarRules.foldSk(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { SkGrammarRules.foldSk(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        var constructions = SkGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let hasVy = wordIdxs.contains { wi in
            let r = tokens[wi].raw
            return Self.vyCaps.contains(r) || Self.vyLower.contains(r.lowercased())
        }
        if hasVy {
            constructions.append(
                ClauseBracket(
                    type: "vykanie_politeness", shortLabel: "vykanie",
                    label: "Formal polite address (vykanie — Vy + 2pl)", surface: "Vy",
                    explanation: "Uses 2nd-person plural Vy verbs for respectful polite address."
                )
            )
        }
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : (hasVy ? "formal_vykanie" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func processWordToken(
        _ piece: V2RawPiece, prevLow: String, nextLow: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let rm = helper.store.registerMarkers[SkGrammarRules.foldSk(piece.raw)]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        var prim = analyzeWord(piece.raw, prevLow: prevLow, nextLow: nextLow, depth: 0)
        if prim == nil, let rm {
            let varLow = rm.variety.lowercased()
            prim = helper.buildEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.stdEquiv, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("sk:pos:adv"), subpos: varLow,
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

    private func enrichCardsSk(
        _ base: [UniversalCard], low: String, pos: String, isNegV: Bool = false
    ) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        if isNegV { push("sk:neg:prefix", front: true) }
        if SkGrammarRules.hasRhythmicShorteningSk(low, pos: pos) { push("sk:rhythmic:law") }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push("sk:prep:core")
        case "conj", "conj_sub": push("sk:conj:core")
        case "pron", "det": push("sk:pron:core")
        case "adj": push("sk:pos:adj")
        case "adv", "part", "intj": push("sk:pos:adv")
        case "verb": push(low.hasSuffix("ť") ? "sk:form:NFIN" : "sk:tense:PRS")
        case "aux": push("sk:tense:PRS")
        default: push("sk:pos:noun")
        }
        return out
    }

    private func analyzeWord(_ raw: String, prevLow: String, nextLow: String, depth: Int) -> UniversalEntry? {
        let low = raw.lowercased()
        let norm = SkGrammarRules.foldSk(raw)
        if let e = analyzeClosedExact(raw, low: low, prevLow: prevLow, nextLow: nextLow) { return e }
        if let e = tryNeNegation(raw, low: low) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm, prevLow: prevLow) { return e }
        if let e = productiveFallbackSk(raw, low: low, norm: norm, depth: depth) { return e }
        if raw.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("sk:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func analyzeClosedExact(
        _ raw: String, low: String, prevLow: String, nextLow: String
    ) -> UniversalEntry? {
        guard let spec = SkGrammarRules.closedExactSk[low] else { return nil }
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if low == "si"
            && (Self.siNextEndings.contains(where: { nextLow.hasSuffix($0) }) || Self.siPrevRefl.contains(prevLow))
        {
            rp = "pron"
            rlem = "si"
            rgl = "for oneself (refl.dat)"
            feats = ["case": "dat", "refl": "yes"]
            cids = ["sk:clitic:wackernagel", "sk:case:DAT"]
        }
        let cards = enrichCardsSk(helper.cardsForIds(cids), low: low, pos: rp)
        let unote = skLex(SkGrammarRules.foldSk(rlem)).first?.usageNotes ?? ""
        let exC: [String] =
            SkGrammarRules.cliticSlotsSk[low] != nil
            ? ["sk:clitic_wackernagel"]
            : (Self.vyConceptWords.contains(low) ? ["sk:vykanie_politeness"] : [])
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl,
                senses: ["\(rgl) (\(rlem))"], cards: cards,
                subpos: feats["case"] ?? feats["tense"] ?? "", features: feats,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, conceptPos: rp == "aux" ? "verb" : rp,
                    extraConcepts: exC
                )
            )
        )
    }

    private func tryNeNegation(_ raw: String, low: String) -> UniversalEntry? {
        guard low.hasPrefix("ne"), low.count >= 5, !Self.neExceptionsSk.contains(low) else { return nil }
        let stemRaw = String(raw.dropFirst(2))
        let stemLow = String(low.dropFirst(2))
        let stemNorm = SkGrammarRules.foldSk(stemRaw)
        let vInfl = skInfl(stemNorm).filter {
            $0.pos == "verb" && ($0.surf.lowercased() == stemLow || SkGrammarRules.foldSk($0.surf) == stemNorm)
        }
        if let best = vInfl.min(by: { a, b in
            let ka = (
                a.surf.lowercased() == stemLow ? 0 : 1,
                (a.features.contains("PRS") || a.features.contains("PST")) ? 0 : 1
            )
            let kb = (
                b.surf.lowercased() == stemLow ? 0 : 1,
                (b.features.contains("PRS") || b.features.contains("PST")) ? 0 : 1
            )
            return ka < kb
        }) {
            let base = skLex(SkGrammarRules.foldSk(best.lemma)).first(where: { $0.pos == "verb" })
            let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
            let fr = SkGrammarRules.humanSkFeats(best.features, aspect: asp)
            var fDict = fr.features
            fDict["polarity"] = "neg"
            let baseGloss = base?.shortGloss ?? best.lemma
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: best.lemma, pos: "verb",
                    shortGloss: String("not \(baseGloss)".prefix(18)),
                    senses: ["negated form of \(best.lemma) (\(baseGloss))"],
                    cards: enrichCardsSk(helper.cardsForIds(fr.cardIds), low: low, pos: "verb", isNegV: true),
                    subpos: "neg \(fr.label)".trimmingCharacters(in: .whitespaces),
                    morphemes: [
                        MorphemePiece(form: String(raw.prefix(2)), gloss: "not", role: "part"),
                        MorphemePiece(form: stemRaw, gloss: baseGloss, role: "verb")
                    ],
                    features: fDict, paradigm: skParadigm(best.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: base?.usageNotes ?? "",
                        extraNote: "Slovak glues verbal negation ne- directly onto \(best.lemma).",
                        extraConcepts: ["core:negation", "sk:aspect_pairs"]
                    )
                )
            )
        }
        guard let b = skLex(stemNorm).first(where: { $0.pos == "verb" && $0.surf.lowercased() == stemLow }) else {
            return nil
        }
        let baseCards = low.hasSuffix("ť") ? helper.cards("sk:form:NFIN") : []
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: "verb",
                shortGloss: String("not \(b.shortGloss)".prefix(18)),
                senses: ["negated infinitive of \(b.lemma)"],
                cards: enrichCardsSk(baseCards, low: low, pos: "verb", isNegV: true),
                subpos: "neg inf",
                morphemes: [
                    MorphemePiece(form: String(raw.prefix(2)), gloss: "not", role: "part"),
                    MorphemePiece(form: stemRaw, gloss: b.shortGloss, role: "verb")
                ],
                features: ["polarity": "neg", "form": "inf"],
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraConcepts: ["core:negation"])
            )
        )
    }

    private func analyzeLexOrInfl(_ raw: String, low: String, norm: String, prevLow: String) -> UniversalEntry? {
        let lex = skLex(norm)
        let infl = skInfl(norm)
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

    private func inflRankKey(_ r: GrammarInflRow, low: String, prevLow: String) -> (Int, Int, Int) {
        let k0 = r.surf.lowercased() == low ? 0 : 1
        let k1 =
            (SkGrammarRules.prepCasesSk[prevLow] != nil && Self.prepTargetPos.contains(r.pos))
            ? 0 : (r.pos == "verb" ? 0 : 1)
        let core =
            r.features.contains("NOM") || r.features.contains("ACC")
            || r.features.contains("PRS") || r.features.contains("PST")
        return (k0, k1, core ? 0 : 1)
    }

    private func shouldUseInfl(low: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow) -> Bool {
        guard let bl = bestLex else { return true }
        let inflLow = bestInfl.surf.lowercased()
        let lexLow = bl.surf.lowercased()
        if inflLow == low && lexLow != low { return true }
        if inflLow != bestInfl.lemma.lowercased() && !Self.closedPos.contains(bl.pos) {
            return !(Self.coreOpenPos.contains(bl.pos) && lexLow == low && bl.freqRank < 8_000)
        }
        return false
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = skLex(SkGrammarRules.foldSk(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = SkGrammarRules.humanSkFeats(row.features, aspect: asp)
        let cards = enrichCardsSk(helper.cardsForIds(fr.cardIds), low: low, pos: row.pos)
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        var exC: [String] = []
        if fr.features["case"] != nil { exC.append("sk:six_cases") }
        if SkGrammarRules.hasRhythmicShorteningSk(low, pos: row.pos) { exC.append("sk:rhythmic_law") }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: cards, subpos: fr.label,
                morphemes: [
                    MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: row.pos)
                ],
                features: fr.features, paradigm: row.pos == "verb" ? skParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: base?.usageNotes ?? "", extraNote: base?.preferredNote ?? "",
                    conceptPos: row.pos == "aux" ? "verb" : row.pos, extraConcepts: exC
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
            fCards.append(asp == "pfv" ? "sk:asp:PFV" : "sk:asp:IPFV")
        }
        if let bi = bestInfl, bi.surf.lowercased() == low && bi.pos == row.pos {
            let fr = SkGrammarRules.humanSkFeats(bi.features, aspect: asp)
            fDict = fr.features
            fCards.append(contentsOf: fr.cardIds)
            fLbl = fr.label
        }
        let cards = enrichCardsSk(helper.cardsForIds(fCards), low: low, pos: row.pos)
        let exC = SkGrammarRules.hasRhythmicShorteningSk(low, pos: row.pos) ? ["sk:rhythmic_law"] : []
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses), cards: cards,
                reading: row.reading, subpos: fLbl, features: fDict,
                paradigm: row.pos == "verb" ? skParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes, extraNote: row.preferredNote,
                    conceptPos: row.pos == "aux" ? "verb" : row.pos, extraConcepts: exC
                )
            )
        )
    }

    private func productiveFallbackSk(_ raw: String, low: String, norm: String, depth: Int) -> UniversalEntry? {
        guard low.count >= 4 else { return nil }
        if let e = tryAdjNounFallback(raw, low: low) { return e }
        if let e = tryVerbFallback(raw, low: low, norm: norm) { return e }
        return tryMiscFallback(raw, low: low, norm: norm, depth: depth)
    }

    private func tryAdjNounFallback(_ raw: String, low: String) -> UniversalEntry? {
        for rule in SkGrammarRules.adjFallbackSk {
            guard low.hasSuffix(rule.suffix), low.count > rule.suffix.count + 2 else { continue }
            let st = SkGrammarRules.foldSk(String(low.dropLast(rule.suffix.count)))
            for end in ["y", "i"] {
                guard let b = skLex(st + end).first(where: { $0.pos == "adj" }) else { continue }
                let cids = rule.features["case"].map { ["sk:case:\($0.uppercased())"] } ?? []
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "adj", shortGloss: b.shortGloss,
                        senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                        cards: enrichCardsSk(helper.cardsForIds(cids), low: low, pos: "adj"),
                        subpos: rule.label, features: rule.features,
                        meta: V2NotesConcepts(extraConcepts: ["sk:six_cases"])
                    )
                )
            }
        }
        for rule in SkGrammarRules.nounFallbackSk {
            guard low.hasSuffix(rule.suffix), low.count > rule.suffix.count + 2 else { continue }
            let st = SkGrammarRules.foldSk(String(low.dropLast(rule.suffix.count)))
            for cand in [st, "\(st)a", "\(st)o", "\(st)e"] {
                guard let b = skLex(cand).first(where: { $0.pos == "noun" || $0.pos == "propn" }) else { continue }
                let cids = rule.features["case"].map { ["sk:case:\($0.uppercased())"] } ?? []
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                        cards: enrichCardsSk(helper.cardsForIds(cids), low: low, pos: b.pos),
                        subpos: rule.label, features: rule.features,
                        meta: V2NotesConcepts(extraConcepts: ["sk:six_cases"])
                    )
                )
            }
        }
        return nil
    }

    private func tryVerbFallback(_ raw: String, low: String, norm: String) -> UniversalEntry? {
        for rule in SkGrammarRules.pastFallbackSk {
            guard low.hasSuffix(rule.suffix), low.count > rule.suffix.count + 2 else { continue }
            let st = SkGrammarRules.foldSk(String(low.dropLast(rule.suffix.count)))
            guard let b = skLex("\(st)t").first(where: { $0.pos == "verb" }) else { continue }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                    cards: enrichCardsSk(helper.cards("sk:tense:PST"), low: low, pos: "verb"),
                    subpos: rule.label, features: rule.features
                )
            )
        }
        for rule in SkGrammarRules.verbFallbackSk {
            guard norm.hasSuffix(rule.suffix), norm.count > rule.suffix.count + 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            for ie in rule.infEnds {
                guard let b = skLex(st + ie).first(where: { $0.pos == "verb" }) else { continue }
                let cidV = rule.features["mood"] == "imp" ? "sk:mood:IMP" : "sk:tense:PRS"
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                        cards: enrichCardsSk(helper.cards(cidV), low: low, pos: "verb"),
                        subpos: rule.label, features: rule.features
                    )
                )
            }
        }
        for pref in Self.aspectPrefixes {
            guard norm.hasPrefix(pref), norm.count >= pref.count + 4 else { continue }
            let subRaw = String(raw.dropFirst(pref.count))
            if let subInfl = skInfl(String(norm.dropFirst(pref.count))).first(where: { $0.pos == "verb" }) {
                let fr = SkGrammarRules.humanSkFeats(subInfl.features, aspect: "pfv")
                let prefLem = pref + subInfl.lemma
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: prefLem, pos: "verb", shortGloss: String(prefLem.prefix(18)),
                        senses: ["prefixed perfective verb (\(pref)- + \(subInfl.lemma))"],
                        cards: enrichCardsSk(helper.cardsForIds(fr.cardIds), low: low, pos: "verb"),
                        subpos: fr.label,
                        morphemes: [
                            MorphemePiece(form: String(raw.prefix(pref.count)), gloss: "pfv. prefix", role: "prefix"),
                            MorphemePiece(form: subRaw, gloss: subInfl.lemma, role: "verb")
                        ],
                        features: fr.features, meta: V2NotesConcepts(extraConcepts: ["sk:aspect_pairs"])
                    )
                )
            }
        }
        return nil
    }

    private func tryMiscFallback(_ raw: String, low: String, norm: String, depth: Int) -> UniversalEntry? {
        if norm.count >= 5 && Self.advEndings.contains(where: { norm.hasSuffix($0) }) {
            if let b = skLex(String(norm.dropLast()) + "y").first(where: { $0.pos == "adj" }) {
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: low, pos: "adv", shortGloss: String("\(b.shortGloss) (-ly)".prefix(18)),
                        senses: ["adverb from \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCardsSk(helper.cards("sk:pos:adv"), low: low, pos: "adv"), subpos: "adv"
                    )
                )
            }
        }
        if norm.count >= 6 && Self.vnEndings.contains(where: { norm.hasSuffix($0) }) {
            let st = V2GrammarPackHelper.replaceAll(norm, regex: Self.vnStripRegex, with: "")
            if let b = skLex("\(st)t").first(where: { $0.pos == "verb" }) {
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: "\(st)nie", pos: "noun",
                        shortGloss: String("\(b.shortGloss) (noun)".prefix(18)),
                        senses: ["verbal noun from \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCardsSk(helper.cards("sk:pos:noun"), low: low, pos: "noun"),
                        subpos: "verbal noun", features: ["gen": "n"]
                    )
                )
            }
        }
        if depth < 1 && raw.contains("-") && !raw.hasPrefix("-") {
            let parts = raw.split(separator: "-").map(String.init).filter { !$0.isEmpty }
            if parts.count >= 2, let last = parts.last,
                let hp = analyzeWord(last, prevLow: "", nextLow: "", depth: depth + 1)
            {
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: raw.first?.isUppercase == true ? raw : low,
                        pos: hp.pos, shortGloss: hp.shortGloss,
                        senses: ["compound (\(parts.joined(separator: " + ")))"],
                        cards: hp.cards, subpos: "compound"
                    )
                )
            }
        }
        return nil
    }
}
