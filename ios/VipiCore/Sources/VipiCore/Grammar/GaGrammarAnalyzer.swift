import Foundation

/// Offline Irish (`ga`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class GaGrammarAnalyzer: V2GrammarAnalyzing {
    private static let mutablePos: Set<String> = ["noun", "adj", "verb", "propn"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let pastLenSkipPrevs: Set<String> = ["ní", "ar", "níor", "má", "ba", "a"]
    private static let ctxMutPrefs = ["d'", "m'", "b'", "n-", "t-", "bhf", "mb", "gc", "nd", "bp", "dt"]
    private static let lenDigraphs: Set<String> = ["bh", "ch", "dh", "fh", "gh", "mh", "ph", "sh", "th"]
    private static let anQNexts: Set<String> = [
        "bhfuil", "raibh", "dtuigeann", "bhfeiceann", "gcloiseann", "mbeidh", "ndéanann", "gcaitheann", "bhfaigheann"
    ]
    private static let doPossPrevs: Set<String> = ["le", "faoi", "ar", "i", "de", "ó"]
    private static let inflMarkers = ["LEN", "ECL", "PST", "FUT", "COND", "SBJV", "GEN", "VOC", "PL"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func gaLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func gaInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 20)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: GaGrammarRules.tokenRegexGa) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: GaGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: GaGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: GaGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "ga:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevLow =
                    wo > 0 ? rawPieces[wIdxs[wo - 1]].raw.replacingOccurrences(of: "’", with: "'").lowercased() : ""
                let nextLow =
                    wo + 1 < wIdxs.count
                    ? rawPieces[wIdxs[wo + 1]].raw.replacingOccurrences(of: "’", with: "'").lowercased() : ""
                let rm = helper.store.registerMarkers[GaGrammarRules.foldGa(piece.raw)]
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
        let rawJoined = GaGrammarRules.foldGa(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { GaGrammarRules.foldGa(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = GaGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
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
                senses: [rm.note], cards: helper.cards("ga:pos:adv"), subpos: vLow,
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
        if mut == "lenition" {
            push("ga:mut:lenition", front: true)
        } else if mut == "eclipsis" {
            push("ga:mut:eclipsis", front: true)
        }
        if !out.isEmpty { return out }
        let fb: String
        switch pos {
        case "prep": fb = "ga:prep:core"
        case "conj", "conj_sub": fb = "ga:conj:core"
        case "pron": fb = "ga:pron:core"
        case "det": fb = "ga:det:article"
        case "adj": fb = "ga:pos:adj"
        case "adv", "part", "intj": fb = "ga:pos:adv"
        case "verb": fb = "ga:tense:PRS"
        case "aux": fb = "ga:verb:copula_is"
        default: fb = "ga:pos:noun"
        }
        push(fb)
        return out
    }

    private func isMutationStubGloss(_ gloss: String) -> Bool {
        let gl = gloss.lowercased()
        return gl.hasPrefix("lenited ") || gl.hasPrefix("eclipsed ") || gl.hasPrefix("mutated ")
    }

    private func mutationTitle(_ mtype: String) -> String {
        switch mtype {
        case "lenition": return "Lenition (séimhiú)"
        case "eclipsis": return "Eclipsis (urú)"
        default: return "Prothesis"
        }
    }

    private func mutationConcepts(_ mtype: String) -> [String] {
        switch mtype {
        case "lenition": return ["ga:lenition_seimhiu"]
        case "eclipsis": return ["ga:eclipsis_uru"]
        default: return []
        }
    }

    private func tryReverseMutation(_ raw: String, prevLow: String) -> UniversalEntry? {
        guard raw.count <= 64 else { return nil }
        let cands = GaGrammarRules.unmutateCandidatesGa(raw, prevLow: prevLow)
        let hasMixedEcl = GaGrammarRules.isMixedCaseEclipsis(raw)
        for c in cands {
            let radNorm = GaGrammarRules.foldGa(c.radicalLow)
            let lex = gaLex(radNorm).filter {
                Self.mutablePos.contains($0.pos) && !isMutationStubGloss($0.shortGloss)
            }
            if lex.isEmpty {
                if let e = tryReverseMutationInflOrPropn(
                    raw, prevLow: prevLow, hasMixedEcl: hasMixedEcl, radNorm: radNorm, cand: c
                ) {
                    return e
                }
                continue
            }
            return buildReverseMutationLexEntry(
                raw, prevLow: prevLow, hasMixedEcl: hasMixedEcl, row: lex[0], cand: c
            )
        }
        return nil
    }

    private func tryReverseMutationInflOrPropn(
        _ raw: String, prevLow: String, hasMixedEcl: Bool, radNorm: String, cand: GaGrammarRules.MutationCand
    ) -> UniversalEntry? {
        let infl = gaInfl(radNorm).filter { Self.mutablePos.contains($0.pos) }
        if let row = infl.first {
            let lemAll = gaLex(GaGrammarRules.foldGa(row.lemma))
            let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
            let fr = GaGrammarRules.humanGaFeats(row.features)
            var fDict = fr.features
            var fCards = fr.cardIds
            fDict["mutation"] = cand.mutType
            fDict["mut_rule"] = cand.rule
            if prevLow == "a" && cand.mutType == "lenition" && (row.pos == "noun" || row.pos == "propn") {
                fDict["case"] = "voc"
                fCards.append("ga:case:VOC")
            }
            let cards = enrichCards(helper.cardsForIds(fCards), pos: row.pos, mut: cand.mutType)
            let short = base?.shortGloss ?? row.lemma
            let mTitle = mutationTitle(cand.mutType)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short,
                    senses: ["\(mTitle) (\(cand.rule)) of \(row.lemma) (\(short))"], cards: cards,
                    subpos: "\(cand.mutType) (\(cand.rule))",
                    morphemes: [
                        MorphemePiece(form: raw, gloss: "\(short) ← \(row.lemma) (\(cand.rule))", role: row.pos)
                    ],
                    features: fDict,
                    meta: V2NotesConcepts(
                        usageNotes: base?.usageNotes ?? "",
                        extraNote: "Irish \(mTitle): radical “\(row.lemma)” mutates (\(cand.rule)) → “\(raw)”.",
                        extraConcepts: mutationConcepts(cand.mutType)
                    )
                )
            )
        }
        if hasMixedEcl && cand.mutType == "eclipsis" {
            let propLem = raw.lowercased().hasPrefix("bhf") ? "F" + String(raw.dropFirst(3)) : String(raw.dropFirst(1))
            let prefLen = raw.count - propLem.count
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: propLem, pos: "propn", shortGloss: String(propLem.prefix(18)),
                    senses: ["Eclipsis (urú, \(cand.rule)) of proper name \(propLem)"],
                    cards: enrichCards(helper.cards("ga:mut:eclipsis"), pos: "propn", mut: "eclipsis"),
                    subpos: "eclipsis (\(cand.rule))",
                    morphemes: [
                        MorphemePiece(form: String(raw.prefix(prefLen)), gloss: "urú", role: "prefix"),
                        MorphemePiece(form: propLem, gloss: propLem, role: "propn")
                    ],
                    features: ["mutation": "eclipsis", "mut_rule": cand.rule],
                    meta: V2NotesConcepts(
                        extraNote:
                            "Irish Eclipsis (urú): “\(propLem)” takes lowercase prefix (\(cand.rule)) → “\(raw)”.",
                        extraConcepts: ["ga:eclipsis_uru"]
                    )
                )
            )
        }
        return nil
    }

    private func buildReverseMutationLexEntry(
        _ raw: String, prevLow: String, hasMixedEcl: Bool, row: GrammarLexRow, cand: GaGrammarRules.MutationCand
    ) -> UniversalEntry {
        let pos = row.pos
        var lem = row.lemma
        let tail = String(raw.dropFirst(1))
        if hasMixedEcl && cand.mutType == "eclipsis" && tail.first?.isUppercase == true {
            lem = raw.count > 2 ? tail : V2GrammarPackHelper.capitalizeFirst(row.lemma)
            if row.pos == "noun" && tail.lowercased() == "baile" { lem = "Baile" }
        }
        var fDict: [String: String] = ["mutation": cand.mutType, "mut_rule": cand.rule]
        var fCards: [String] = []
        if pos == "verb" && cand.mutType == "lenition" && !Self.pastLenSkipPrevs.contains(prevLow) {
            fDict["tense"] = "past"
            fCards.append("ga:tense:PST")
        }
        if prevLow == "a" && cand.mutType == "lenition" && (pos == "noun" || pos == "propn") {
            fDict["case"] = "voc"
            fCards.append("ga:case:VOC")
        }
        let cards = enrichCards(helper.cardsForIds(fCards), pos: pos, mut: cand.mutType)
        let mTitle = mutationTitle(cand.mutType)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: lem, pos: pos, shortGloss: row.shortGloss,
                senses: ["\(mTitle) (\(cand.rule)) of \(lem) (\(row.shortGloss))"], cards: cards,
                subpos: "\(cand.mutType) (\(cand.rule))",
                morphemes: [MorphemePiece(form: raw, gloss: "\(row.shortGloss) ← \(lem) (\(cand.rule))", role: pos)],
                features: fDict,
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes,
                    extraNote: "Irish \(mTitle): radical “\(lem)” mutates (\(cand.rule)) → “\(raw)”.",
                    extraConcepts: mutationConcepts(cand.mutType)
                )
            )
        )
    }

    private func analyzeWord(_ raw: String, prevLow: String, nextLow: String) -> UniversalEntry? {
        let low = raw.replacingOccurrences(of: "’", with: "'").lowercased()
        let norm = GaGrammarRules.foldGa(raw)

        if let e = analyzePrepPron(raw, low: low) { return e }
        if let e = analyzeClosed(raw, low: low, norm: norm, prevLow: prevLow, nextLow: nextLow) { return e }
        let trigMut =
            GaGrammarRules.isMixedCaseEclipsis(raw)
            || Self.ctxMutPrefs.contains { low.hasPrefix($0) }
            || (GaGrammarRules.lenTriggers.contains(prevLow) && Self.lenDigraphs.contains(String(low.prefix(2))))
        if trigMut, let e = tryReverseMutation(raw, prevLow: prevLow) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm, prevLow: prevLow) { return e }
        if let e = tryReverseMutation(raw, prevLow: prevLow) { return e }
        if let e = tryProductiveVerb(raw, norm: norm) { return e }
        if raw.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("ga:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func analyzePrepPron(_ raw: String, low: String) -> UniversalEntry? {
        guard let spec = GaGrammarRules.prepProns[low] else { return nil }
        let cards = enrichCards(helper.cards("ga:prep:pron"), pos: "prep")
        let lRows = gaLex(GaGrammarRules.foldGa(low))
        let unote = (lRows.isEmpty ? gaLex(GaGrammarRules.foldGa(spec.basePrep)) : lRows).first?.usageNotes ?? ""
        var feats = spec.features
        feats["prep_pron"] = "yes"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: spec.basePrep, pos: "prep", shortGloss: spec.gloss,
                senses: ["fused prepositional pronoun \(spec.basePrep) (\(spec.gloss))"], cards: cards,
                subpos: "prep. pron.",
                morphemes: [MorphemePiece(form: raw, gloss: "\(spec.basePrep) + \(spec.gloss)", role: "prep")],
                features: feats,
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote: "Irish fused prepositional pronoun from “\(spec.basePrep)” (\(spec.gloss)).",
                    extraConcepts: ["ga:prepositional_pronouns"]
                )
            )
        )
    }

    private func analyzeClosed(
        _ raw: String, low: String, norm: String, prevLow: String, nextLow: String
    ) -> UniversalEntry? {
        let key: String
        if GaGrammarRules.closedExactGa[low] != nil {
            key = low
        } else if GaGrammarRules.closedExactGa[norm] != nil {
            key = norm
        } else {
            return nil
        }
        let spec = GaGrammarRules.closedExactGa[key]!
        var rp = spec.pos
        let rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if key == "an" && Self.anQNexts.contains(nextLow) {
            rp = "part"
            rgl = "question particle (+urú)"
            feats = ["mood": "int"]
            cids = ["ga:part:q_neg", "ga:mut:eclipsis"]
        } else if key == "do" && Self.doPossPrevs.contains(prevLow) && !nextLow.isEmpty {
            rp = "det"
            rgl = "your (+ séimhiú)"
            cids = ["ga:mut:lenition", "ga:pron:core"]
        } else if key == "a" && Self.lenDigraphs.contains(String(nextLow.prefix(2))) {
            rgl = "vocative / possessive (+len.)"
            cids = ["ga:case:VOC", "ga:mut:lenition"]
        }
        let cards = enrichCards(helper.cardsForIds(cids), pos: rp, mut: feats["mutation"] ?? "")
        let lRows = gaLex(GaGrammarRules.foldGa(key))
        let unote = (lRows.isEmpty ? gaLex(GaGrammarRules.foldGa(rlem)) : lRows).first?.usageNotes ?? ""
        let exC: [String] =
            (rlem == "is" || rlem == "bí")
            ? ["ga:copula_is_vs_ta"]
            : (key == "bhfuil" ? ["ga:eclipsis_uru"] : [])
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl, senses: ["\(rgl) (\(rlem))"],
                cards: cards, subpos: feats["tense"] ?? feats["mutation"] ?? "", features: feats,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exC)
            )
        )
    }

    private func analyzeLexOrInfl(
        _ raw: String, low: String, norm: String, prevLow: String
    ) -> UniversalEntry? {
        guard norm.count <= 80 else { return nil }
        let lex = gaLex(norm)
        let infl = gaInfl(norm)
        let cleanLex = lex.filter { !isMutationStubGloss($0.shortGloss) }
        let exactLex = cleanLex.filter { $0.surf.lowercased() == low }
        let bestLex = exactLex.first ?? cleanLex.first
        let exactInfl = infl.filter { $0.surf.lowercased() == low }
        let inflPool = exactInfl.isEmpty ? infl : exactInfl
        let bestInfl = inflPool.min { a, b in
            let ka = (
                a.surf.lowercased() == low ? 0 : 1,
                (a.features.contains("ECL") && GaGrammarRules.eclTriggers.contains(prevLow))
                    ? 0
                    : ((a.features.contains("LEN") && GaGrammarRules.lenTriggers.contains(prevLow)) ? 0 : 1),
                a.pos == "verb" ? 0 : 1
            )
            let kb = (
                b.surf.lowercased() == low ? 0 : 1,
                (b.features.contains("ECL") && GaGrammarRules.eclTriggers.contains(prevLow))
                    ? 0
                    : ((b.features.contains("LEN") && GaGrammarRules.lenTriggers.contains(prevLow)) ? 0 : 1),
                b.pos == "verb" ? 0 : 1
            )
            return ka < kb
        }

        if let bi = bestInfl, shouldUseInfl(low: low, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, row: bi)
        }
        if let bl = bestLex { return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl) }
        return nil
    }

    private func shouldUseInfl(low: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow) -> Bool {
        guard let bl = bestLex else { return true }
        let infLow = bestInfl.surf.lowercased()
        let lexLow = bl.surf.lowercased()
        if infLow == low && lexLow != low { return true }
        if infLow != bestInfl.lemma.lowercased() && !Self.closedPos.contains(bl.pos) {
            return Self.inflMarkers.contains { bestInfl.features.contains($0) }
        }
        return false
    }

    private func buildInflEntry(_ raw: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = gaLex(GaGrammarRules.foldGa(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let fr = GaGrammarRules.humanGaFeats(row.features)
        let mut = fr.features["mutation"] ?? ""
        let cards = enrichCards(helper.cardsForIds(fr.cardIds), pos: row.pos, mut: mut)
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        let unote = base?.usageNotes ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: cards, subpos: fr.label, features: fr.features,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: mutationConcepts(mut))
            )
        )
    }

    private func buildLexEntry(
        _ raw: String, low: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        var fDict: [String: String] = [:]
        var fCardIds: [String] = []
        var fSubpos = row.subpos
        if let bi = bestInfl, bi.surf.lowercased() == low && bi.pos == row.pos {
            let fr = GaGrammarRules.humanGaFeats(bi.features)
            fDict = fr.features
            fCardIds = fr.cardIds
            fSubpos = fr.label
        }
        let cards = enrichCards(helper.cardsForIds(fCardIds), pos: row.pos, mut: fDict["mutation"] ?? "")
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses), cards: cards,
                reading: row.reading, subpos: fSubpos, features: fDict,
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func tryProductiveVerb(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count <= 64 else { return nil }
        for rule in GaGrammarRules.verbSuffixRules {
            let slen = rule.suffix.count
            guard norm.hasSuffix(rule.suffix), norm.count > slen + 2 else { continue }
            let st = String(norm.dropLast(slen))
            for c in [st, st + "igh", st + "aigh"] {
                guard let b = gaLex(c).first(where: { $0.pos == "verb" }) else { continue }
                let tense = rule.features["tense"] ?? ""
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["\(tense) of \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards(rule.cardId, "ga:phon:broad_slender"),
                        subpos: tense, features: rule.features
                    )
                )
            }
        }
        return nil
    }
}
