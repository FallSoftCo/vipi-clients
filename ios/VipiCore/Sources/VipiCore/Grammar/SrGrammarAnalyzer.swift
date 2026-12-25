import Foundation

/// Offline Serbian (`sr`) dual-script (Cyrillic + Latin) grammar & concept-graph analyzer backed
/// by `vipi-grammar-db-2`.
final class SrGrammarAnalyzer: V2GrammarAnalyzing {
    private static let digraphsSr = ["lj", "nj", "dž"]
    private static let knownFusedInfs: Set<String> = [
        "biti", "raditi", "videti", "znati", "imati", "poslati",
        "kupiti", "uzeti", "čuti", "pričati", "zvati"
    ]
    private static let miDatPrevs: Set<String> = [
        "dao", "dala", "daj", "javi", "reci", "pomoći", "sviđa", "hladno", "žao", "drago",
        "sam", "si", "su", "ću", "ćeš", "će", "bih", "bi", "se", "da", "ne", "li", "ona", "on"
    ]
    private static let tiDatPrevs: Set<String> = [
        "dao", "dala", "poslati", "javim", "kažem", "sam", "ću", "bih", "da", "ne", "li", "on", "ona"
    ]
    private static let vocPrevsSr: Set<String> = [
        "ćao", "ej", "dragi", "draga", "moj", "moja", "hej", "poštovani", "gospodine", "oj", ","
    ]
    private static let prepTargetPos: Set<String> = ["noun", "adj", "pron"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let fallbackPos: Set<String> = ["noun", "adj", "propn"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func srLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func srInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 20)
    }

    private func twinScript(_ raw: String, isCyr: Bool) -> String {
        isCyr ? SrGrammarRules.cyrToLatSr(raw) : SrGrammarRules.latToCyrSr(raw)
    }

    private func matchScript(_ latWord: String, isCyr: Bool) -> String {
        isCyr ? SrGrammarRules.latToCyrSr(latWord) : latWord
    }

    private func srParadigm(_ lemmaLat: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemmaLat) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemmaLat, limit: 40) {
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

    private func buildSrEntry(_ spec: V2EntrySpec, isCyr: Bool) -> UniversalEntry {
        let lemOut = matchScript(spec.lemma, isCyr: isCyr)
        let parOut = isCyr ? spec.paradigm.mapValues { SrGrammarRules.latToCyrSr($0) } : spec.paradigm
        var featsOut = spec.features
        featsOut["script"] = isCyr ? "cyrillic" : "latin"
        let metaOut = V2NotesConcepts(
            usageNotes: spec.meta.usageNotes, extraNote: spec.meta.extraNote,
            registerTag: spec.meta.registerTag,
            conceptPos: spec.meta.conceptPos ?? (spec.pos == "aux" ? "verb" : spec.pos),
            extraConcepts: spec.meta.extraConcepts
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: spec.surface, lemma: lemOut, pos: spec.pos, shortGloss: spec.shortGloss,
                senses: spec.senses, cards: spec.cards, reading: twinScript(spec.surface, isCyr: isCyr),
                subpos: spec.subpos, morphemes: spec.morphemes, features: featsOut,
                paradigm: parOut, meta: metaOut
            )
        )
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: SrGrammarRules.tokenRegexSr) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: SrGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: SrGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: SrGrammarRules.letterRegex) {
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
                let entry = buildSrEntry(
                    V2EntrySpec(
                        surface: piece.raw, lemma: piece.raw, pos: "num", shortGloss: piece.raw,
                        senses: ["number \(piece.raw)"], cards: helper.cards("sr:pos:noun"), subpos: "digits"
                    ),
                    isCyr: false
                )
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16,
                        endUtf16: piece.endUtf16, resolved: true, primary: entry
                    )
                )
            default:
                let wo = p2ord[pi] ?? 0
                let prevLat = wo > 0 ? SrGrammarRules.toLatLowSr(rawPieces[wIdxs[wo - 1]].raw) : ""
                tokens.append(processWordToken(piece, prevLat: prevLat, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawJoined = SrGrammarRules.foldSr(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { SrGrammarRules.foldSr(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = SrGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func processWordToken(
        _ piece: V2RawPiece, prevLat: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let rm = helper.store.registerMarkers[SrGrammarRules.foldSr(piece.raw)]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        var prim = analyzeWord(piece.raw, prevLat: prevLat)
        if prim == nil, let rm {
            let varLow = rm.variety.lowercased()
            prim = buildSrEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.stdEquiv, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("sr:pos:adv"), subpos: varLow,
                    features: ["register": varLow],
                    meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
                ),
                isCyr: SrGrammarRules.isCyrillicSr(piece.raw)
            )
        }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func enrichCardsSr(
        _ base: [UniversalCard], latLow: String, pos: String, hasDigraph: Bool = false
    ) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            out.append(card)
        }
        if hasDigraph { push("sr:script:dual") }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push("sr:prep:core")
        case "conj", "conj_sub": push("sr:conj:core")
        case "pron", "det": push("sr:pron:core")
        case "adj": push("sr:pos:adj")
        case "adv", "part", "intj": push("sr:pos:adv")
        case "verb": push((latLow.hasSuffix("ti") || latLow.hasSuffix("ći")) ? "sr:form:NFIN" : "sr:tense:PRS")
        case "aux": push("sr:tense:PRS")
        default: push("sr:pos:noun")
        }
        return out
    }

    private func trySplitFusedFutureSr(_ raw: String, latLow: String, isCyr: Bool) -> UniversalEntry? {
        for rule in SrGrammarRules.fusedFutEndingsSr {
            guard latLow.hasSuffix(rule.suffix), latLow.count > rule.suffix.count + 1 else { continue }
            let stem = String(latLow.dropLast(rule.suffix.count))
            var cands: [String]
            if stem == "bi" {
                cands = ["biti"]
            } else {
                cands = ["\(stem)ti"]
                if stem.hasSuffix("s") || stem.hasSuffix("z") {
                    cands.append("\(String(stem.dropLast()))sti")
                }
            }
            for infLat in cands {
                let b = srLex(SrGrammarRules.foldSr(infLat)).first(where: {
                    ($0.pos == "verb" || $0.pos == "aux") && $0.surf.lowercased() == infLat
                })
                if b != nil || Self.knownFusedInfs.contains(infLat) {
                    let lemLat = b?.lemma ?? infLat
                    let short = b?.shortGloss ?? (infLat == "biti" ? "be" : infLat)
                    let baseSenses = b.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [short]
                    let stemDisp = matchScript(stem, isCyr: isCyr)
                    let clDisp = matchScript(rule.suffix, isCyr: isCyr)
                    let lemDisp = matchScript(lemLat, isCyr: isCyr)
                    let cards = enrichCardsSr(
                        helper.cards("sr:fut:fused", "sr:tense:FUT"), latLow: latLow, pos: "verb"
                    )
                    return buildSrEntry(
                        V2EntrySpec(
                            surface: raw, lemma: lemLat, pos: lemLat == "biti" ? "aux" : "verb",
                            shortGloss: String("will \(short)".prefix(18)),
                            senses: ["fused Future I of \(lemDisp) (\(short)) + \(clDisp)"]
                                + Array(baseSenses.prefix(2)),
                            cards: cards, subpos: "fut \(rule.per)\(rule.num) fused",
                            morphemes: [
                                MorphemePiece(
                                    form: stemDisp, gloss: "\(short) (stem of \(lemDisp))", role: "verb"
                                ),
                                MorphemePiece(
                                    form: clDisp, gloss: "will (\(rule.per)\(rule.num) enclitic)", role: "clitic"
                                )
                            ],
                            features: [
                                "tense": "fut", "per": rule.per, "num": rule.num, "clitic": "fused_future"
                            ],
                            paradigm: srParadigm(lemLat),
                            meta: V2NotesConcepts(
                                usageNotes: b?.usageNotes ?? "",
                                extraNote:
                                    "Serbian fuses -ti infinitive stem (\(lemDisp)) directly onto "
                                    + "future enclitic -\(clDisp) as one word!",
                                extraConcepts: ["sr:ekavian_fused_future", "core:clitic"]
                            )
                        ),
                        isCyr: isCyr
                    )
                }
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String, prevLat: String) -> UniversalEntry? {
        let isCyr = SrGrammarRules.isCyrillicSr(raw)
        let latLow = SrGrammarRules.toLatLowSr(raw)
        let norm = SrGrammarRules.foldSr(raw)
        let hasDigraph = Self.digraphsSr.contains(where: { latLow.contains($0) })
        if let e = analyzeClosedExact(raw, latLow: latLow, prevLat: prevLat, isCyr: isCyr, hasDigraph: hasDigraph) {
            return e
        }
        if SrGrammarRules.fusedFutEndingsSr.contains(where: { latLow.hasSuffix($0.suffix) }) {
            if let ff = trySplitFusedFutureSr(raw, latLow: latLow, isCyr: isCyr) { return ff }
        }
        if let e = analyzeLexOrInfl(
            raw, latLow: latLow, norm: norm, prevLat: prevLat, isCyr: isCyr, hasDigraph: hasDigraph
        ) {
            return e
        }
        if let e = productiveFallbackSr(raw, latLow: latLow, isCyr: isCyr, hasDigraph: hasDigraph) { return e }
        if raw.first?.isUppercase == true {
            let latProp = isCyr ? SrGrammarRules.cyrToLatSr(raw) : raw
            return buildSrEntry(
                V2EntrySpec(
                    surface: raw, lemma: latProp, pos: "propn", shortGloss: String(latProp.prefix(18)),
                    senses: ["proper name (\(raw))"],
                    cards: enrichCardsSr(
                        helper.cards("sr:pos:noun"), latLow: latLow, pos: "propn", hasDigraph: hasDigraph
                    ),
                    subpos: "name"
                ),
                isCyr: isCyr
            )
        }
        return nil
    }

    private func analyzeClosedExact(
        _ raw: String, latLow: String, prevLat: String, isCyr: Bool, hasDigraph: Bool
    ) -> UniversalEntry? {
        guard let spec = SrGrammarRules.closedExactSr[latLow] else { return nil }
        let rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if latLow == "mi" && Self.miDatPrevs.contains(prevLat) {
            rlem = "ja"
            rgl = "to me (dat. clitic)"
            feats = ["case": "dat", "per": "1", "num": "sg"]
            cids = ["sr:clitic:cluster", "sr:case:DAT"]
        } else if latLow == "ti" && Self.tiDatPrevs.contains(prevLat) {
            rlem = "ti"
            rgl = "to you (dat. clitic)"
            feats = ["case": "dat", "per": "2", "num": "sg"]
            cids = ["sr:clitic:cluster", "sr:case:DAT"]
        }
        let unote = srLex(SrGrammarRules.foldSr(rlem)).first?.usageNotes ?? ""
        var exC: [String] = []
        if SrGrammarRules.cliticSlotsSr[latLow] != nil { exC.append("sr:enclitic_cluster") }
        if hasDigraph { exC.append("sr:dual_script_digraphs") }
        return buildSrEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl,
                senses: ["\(rgl) (\(matchScript(rlem, isCyr: isCyr)))"],
                cards: enrichCardsSr(helper.cardsForIds(cids), latLow: latLow, pos: rp, hasDigraph: hasDigraph),
                subpos: feats["case"] ?? feats["tense"] ?? "", features: feats,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exC)
            ),
            isCyr: isCyr
        )
    }

    private func analyzeLexOrInfl(
        _ raw: String, latLow: String, norm: String, prevLat: String, isCyr: Bool, hasDigraph: Bool
    ) -> UniversalEntry? {
        let lex = srLex(norm)
        let infl = srInfl(norm)
        let bestLex = lex.first(where: { $0.surf.lowercased() == latLow }) ?? lex.first
        let exactInfl = infl.filter { $0.surf.lowercased() == latLow }
        let inflPool = exactInfl.isEmpty ? infl : exactInfl
        let bestInfl = inflPool.min { a, b in
            inflRankKey(a, latLow: latLow, prevLat: prevLat) < inflRankKey(b, latLow: latLow, prevLat: prevLat)
        }
        if let bi = bestInfl, shouldUseInfl(latLow: latLow, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, latLow: latLow, row: bi, isCyr: isCyr, hasDigraph: hasDigraph)
        }
        if let bl = bestLex {
            return buildLexEntry(
                raw, latLow: latLow, row: bl, bestInfl: bestInfl, isCyr: isCyr, hasDigraph: hasDigraph
            )
        }
        return nil
    }

    private func inflRankKey(_ r: GrammarInflRow, latLow: String, prevLat: String) -> (Int, Int, Int, Int) {
        let k0 = r.surf.lowercased() == latLow ? 0 : 1
        let k1 = (r.features.contains("VOC") && Self.vocPrevsSr.contains(prevLat)) ? 0 : 1
        let k2 =
            (SrGrammarRules.prepCasesSr[prevLat] != nil && Self.prepTargetPos.contains(r.pos))
            ? 0 : (r.pos == "verb" ? 0 : 1)
        let core =
            r.features.contains("NOM") || r.features.contains("ACC")
            || r.features.contains("PRS") || r.features.contains("PST")
        return (k0, k1, k2, core ? 0 : 1)
    }

    private func shouldUseInfl(latLow: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow) -> Bool {
        guard let bl = bestLex else { return true }
        let inflLow = bestInfl.surf.lowercased()
        let lexLow = bl.surf.lowercased()
        if inflLow == latLow && lexLow != latLow { return true }
        if inflLow != bestInfl.lemma.lowercased() && !Self.closedPos.contains(bl.pos) {
            return !(bl.pos == "noun" && lexLow == latLow && bl.freqRank < 1_200 && bestInfl.pos != "noun")
        }
        return false
    }

    private func buildInflEntry(
        _ raw: String, latLow: String, row: GrammarInflRow, isCyr: Bool, hasDigraph: Bool
    ) -> UniversalEntry {
        let lemAll = srLex(SrGrammarRules.foldSr(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = SrGrammarRules.humanSrFeats(row.features, aspect: asp)
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        var exC: [String] = []
        if fr.features["case"] != nil { exC.append("sr:seven_cases_voc") }
        if hasDigraph { exC.append("sr:dual_script_digraphs") }
        return buildSrEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: enrichCardsSr(
                    helper.cardsForIds(fr.cardIds), latLow: latLow, pos: row.pos, hasDigraph: hasDigraph
                ),
                subpos: fr.label,
                morphemes: [
                    MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: row.pos)
                ],
                features: fr.features, paradigm: row.pos == "verb" ? srParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: base?.usageNotes ?? "", extraNote: base?.preferredNote ?? "", extraConcepts: exC
                )
            ),
            isCyr: isCyr
        )
    }

    private func buildLexEntry(
        _ raw: String, latLow: String, row: GrammarLexRow, bestInfl: GrammarInflRow?,
        isCyr: Bool, hasDigraph: Bool
    ) -> UniversalEntry {
        let gen = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "gen")
        let asp = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "asp")
        var fDict: [String: String] = [:]
        var fCards: [String] = []
        var fLbl = row.subpos
        if !gen.isEmpty { fDict["gen"] = gen }
        if !asp.isEmpty {
            fDict["asp"] = asp
            fCards.append(asp == "pfv" ? "sr:asp:PFV" : "sr:asp:IPFV")
        }
        if let bi = bestInfl, bi.surf.lowercased() == latLow && bi.pos == row.pos {
            let fr = SrGrammarRules.humanSrFeats(bi.features, aspect: asp)
            fDict = fr.features
            fCards.append(contentsOf: fr.cardIds)
            fLbl = fr.label
        }
        let exC = hasDigraph ? ["sr:dual_script_digraphs"] : []
        return buildSrEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCardsSr(
                    helper.cardsForIds(fCards), latLow: latLow, pos: row.pos, hasDigraph: hasDigraph
                ),
                subpos: fLbl, features: fDict,
                paradigm: row.pos == "verb" ? srParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes, extraNote: row.preferredNote, extraConcepts: exC
                )
            ),
            isCyr: isCyr
        )
    }

    private func productiveFallbackSr(
        _ raw: String, latLow: String, isCyr: Bool, hasDigraph: Bool
    ) -> UniversalEntry? {
        guard latLow.count >= 4 else { return nil }
        for rule in SrGrammarRules.caseFallbackSr {
            guard latLow.hasSuffix(rule.suffix), latLow.count > rule.suffix.count + 2 else { continue }
            let st = SrGrammarRules.foldSr(String(latLow.dropLast(rule.suffix.count)))
            for cand in [st, "\(st)a", "\(st)o", "\(st)e", "\(st)i"] {
                guard let b = srLex(cand).first(where: { Self.fallbackPos.contains($0.pos) }) else { continue }
                let cids = rule.features["case"].map { ["sr:case:\($0.uppercased())"] } ?? []
                return buildSrEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: [b.senses.components(separatedBy: " | ").first ?? ""],
                        cards: enrichCardsSr(
                            helper.cardsForIds(cids), latLow: latLow, pos: b.pos, hasDigraph: hasDigraph
                        ),
                        subpos: rule.label, features: rule.features,
                        meta: V2NotesConcepts(extraConcepts: ["sr:seven_cases_voc"])
                    ),
                    isCyr: isCyr
                )
            }
        }
        return nil
    }
}
