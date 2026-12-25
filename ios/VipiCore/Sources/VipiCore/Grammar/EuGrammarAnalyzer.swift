import Foundation

/// Offline Basque / Euskara (`eu`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class EuGrammarAnalyzer: V2GrammarAnalyzing {
    private static let fallbackCards: [String: String] = [
        "verb": "eu:asp:periphrastic", "aux": "eu:aux:NOR_izan", "noun": "eu:pos:noun",
        "propn": "eu:pos:noun", "adj": "eu:pos:adj_adv", "adv": "eu:pos:adj_adv",
        "pron": "eu:pron:core", "det": "eu:det:postposed_a", "conj": "eu:conj:subord",
        "part": "eu:part:modal_q", "intj": "eu:pos:adj_adv", "num": "eu:pos:noun"
    ]
    private static let futureSufs = ["ko", "go"]
    private static let impfSufs: [(String, [String])] = [
        ("tzen", ["tu", "du", "i", ""]), ("ten", ["i", "n", "tu", ""])
    ]
    private static let declPos: Set<String> = ["noun", "adj", "propn", "pron"]
    private static let degreeSufs: [(String, String)] = [
        ("egiak", "too ~ (pl.)"), ("egia", "too ~ (sg.)"), ("egi", "too ~"),
        ("agoak", "more ~ (pl.)"), ("agoa", "more ~ (sg.)"), ("ago", "more ~")
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func euLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave6(norm, closedFreqCap: 0)
    }

    private func euInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 15)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: EuGrammarRules.tokenRegexEu) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: EuGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: EuGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: EuGrammarRules.letterRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        let hasTransAux = detectTransitiveAux(rawPieces)
        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        for piece in rawPieces {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "eu:pos:noun"))
            default:
                let norm = EuGrammarRules.foldEu(piece.raw)
                let rm = helper.store.registerMarkers[norm]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim =
                    analyzeWord(piece.raw, hasTransAux: hasTransAux)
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
        let tokJoined = wordIdxs.map { EuGrammarRules.foldEu(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined)
        let constructions = EuGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func detectTransitiveAux(_ rawPieces: [V2RawPiece]) -> Bool {
        for piece in rawPieces where piece.kind == "word" {
            let w = EuGrammarRules.foldEu(piece.raw)
            if let aux = EuGrammarRules.euPolypersonalAux[w], aux.systemTag.contains("Nork") { return true }
            if let syn = EuGrammarRules.euSyntheticVerbs[w], syn.features["nork"] != nil { return true }
            if w.hasPrefix("ba") && w.count >= 4,
                let baSyn = EuGrammarRules.euSyntheticVerbs[String(w.dropFirst(2))],
                baSyn.features["nork"] != nil
            {
                return true
            }
        }
        return false
    }

    private func enrichCardsEu(_ cards: [UniversalCard], pos: String) -> [UniversalCard] {
        if !cards.isEmpty { return cards }
        let cid = Self.fallbackCards[pos] ?? "eu:pos:noun"
        return helper.store.cards[cid].map { [$0] } ?? []
    }

    private func buildEuEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: [String],
        cards: [UniversalCard],
        subpos: String = "",
        morphemes: [MorphemePiece]? = nil,
        features: [String: String] = [:],
        meta: V2NotesConcepts = V2NotesConcepts()
    ) -> UniversalEntry {
        let effMeta = V2NotesConcepts(
            usageNotes: meta.usageNotes,
            extraNote: meta.extraNote,
            registerTag: meta.registerTag,
            conceptPos: meta.conceptPos ?? (pos == "aux" ? "verb" : pos),
            extraConcepts: meta.extraConcepts
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss,
                senses: senses, cards: cards, subpos: subpos, morphemes: morphemes,
                features: features, meta: effMeta
            )
        )
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let stdFirst = rm.stdEquiv.components(separatedBy: " / ").first ?? rm.stdEquiv
        return buildEuEntry(
            surface: raw, lemma: stdFirst, pos: "intj", shortGloss: String(rm.stdEquiv.prefix(18)),
            senses: [rm.note], cards: helper.cards("eu:pos:adj_adv"), subpos: vLow,
            features: ["register": vLow], meta: V2NotesConcepts(extraNote: rm.note)
        )
    }

    private func peelAspectVerbEu(_ raw: String, norm: String) -> UniversalEntry? {
        for fsuf in Self.futureSufs {
            guard norm.hasSuffix(fsuf), norm.count >= 5 else { continue }
            guard let b = euLex(String(norm.dropLast(2))).first(where: { $0.pos == "verb" }) else { continue }
            let stemRaw = String(raw.dropLast(min(2, raw.count)))
            return buildEuEntry(
                surface: raw, lemma: b.lemma, pos: "verb",
                shortGloss: String("will \(b.shortGloss)".prefix(18)),
                senses: ["future participle (-\(fsuf)) of \(b.lemma) (\(b.shortGloss))"],
                cards: helper.cards("eu:asp:periphrastic"), subpos: "fut. -\(fsuf)",
                morphemes: [
                    MorphemePiece(form: stemRaw, gloss: b.shortGloss, role: "verb"),
                    MorphemePiece(form: "-\(fsuf)", gloss: "future", role: "suffix")
                ],
                features: ["aspect": "fut"],
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraConcepts: ["eu:periphrastic_aspect"])
            )
        }
        for (isuf, restores) in Self.impfSufs {
            guard norm.hasSuffix(isuf), norm.count >= isuf.count + 2 else { continue }
            let st = String(norm.dropLast(isuf.count))
            for rEnd in restores {
                guard let b = euLex(st + rEnd).first(where: { $0.pos == "verb" }) else { continue }
                let stemRaw = String(raw.dropLast(min(isuf.count, raw.count)))
                return buildEuEntry(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: ["imperfective/habitual (-\(isuf)) of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards("eu:asp:periphrastic"), subpos: "impf. -\(isuf)",
                    morphemes: [
                        MorphemePiece(form: stemRaw, gloss: b.shortGloss, role: "verb"),
                        MorphemePiece(form: "-\(isuf)", gloss: "imperfective", role: "suffix")
                    ],
                    features: ["aspect": "impf"],
                    meta: V2NotesConcepts(usageNotes: b.usageNotes, extraConcepts: ["eu:periphrastic_aspect"])
                )
            }
        }
        return nil
    }

    private func peelDeclensionEu(_ raw: String, norm: String, hasTransAux: Bool) -> UniversalEntry? {
        guard norm.count >= 3 else { return nil }
        for rule in EuGrammarRules.euCaseSuffixes {
            guard norm.hasSuffix(rule.suffix), norm.count > rule.suffix.count + 1 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            var cands = [st, st + "a"]
            if st.hasSuffix("r") && st.count >= 4 { cands.append(String(st.dropLast())) }
            for cand in cands {
                let lr = euLex(cand).filter { Self.declPos.contains($0.pos) }
                if lr.isEmpty && raw.first?.isUppercase == true && cand.count >= 3 {
                    if let hit = buildPropnDeclEntry(raw, st: st, rule: rule, hasTransAux: hasTransAux) {
                        return hit
                    }
                    continue
                }
                if let b = lr.first {
                    return buildLexDeclEntry(raw, rule: rule, row: b, hasTransAux: hasTransAux)
                }
            }
        }
        return nil
    }

    private func buildPropnDeclEntry(
        _ raw: String,
        st: String,
        rule: EuGrammarRules.CaseSuffixRule,
        hasTransAux: Bool
    ) -> UniversalEntry? {
        let rawPre = String(raw.prefix(min(st.count, raw.count)))
        let pLem = rawPre + (rawPre.lowercased() == "bilb" ? "o" : "")
        guard !pLem.isEmpty else { return nil }
        let lrP = euLex(pLem.lowercased())
        let bLem = lrP.first?.lemma ?? rawPre
        let bGl = lrP.first?.shortGloss ?? bLem
        var feats = rule.features
        if feats["case"] == "erg_or_pl" { feats["case"] = hasTransAux ? "erg" : "abs" }
        let stemRaw = String(raw.dropLast(min(rule.suffix.count, raw.count)))
        return buildEuEntry(
            surface: raw, lemma: bLem, pos: "propn", shortGloss: String(bGl.prefix(18)),
            senses: ["\(rule.label) of \(bLem)"], cards: helper.cards(rule.cardId), subpos: rule.label,
            morphemes: [
                MorphemePiece(form: stemRaw, gloss: bGl, role: "propn"),
                MorphemePiece(form: "-\(rule.suffix)", gloss: rule.label, role: "case")
            ],
            features: feats, meta: V2NotesConcepts(extraConcepts: ["eu:agglutinative_cases"])
        )
    }

    private func buildLexDeclEntry(
        _ raw: String,
        rule: EuGrammarRules.CaseSuffixRule,
        row b: GrammarLexRow,
        hasTransAux: Bool
    ) -> UniversalEntry {
        var feats = rule.features
        var cardUse = rule.cardId
        var lblUse = rule.label
        if feats["case"] == "erg_or_pl" {
            if hasTransAux {
                feats["case"] = "erg"
                feats["num"] = "sg"
                cardUse = "eu:case:ERG"
                lblUse = "the (erg.sg. -ak)"
            } else {
                feats["case"] = "abs"
                feats["num"] = "pl"
                cardUse = "eu:det:postposed_a"
                lblUse = "the ~s (abs.pl. -ak)"
            }
        }
        var cids = [cardUse]
        if feats["def"] == "def" && cardUse != "eu:det:postposed_a" { cids.append("eu:det:postposed_a") }
        var exc = ["eu:agglutinative_cases"]
        if feats["case"] == "erg" || feats["case"] == "abs" { exc.append("eu:ergative_absolutive") }
        if feats["def"] == "def" { exc.append("eu:postposed_article_a_ak") }
        let stemRaw = String(raw.dropLast(min(rule.suffix.count, raw.count)))
        return buildEuEntry(
            surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
            senses: ["\(lblUse) of \(b.lemma) (\(b.shortGloss))"], cards: helper.cardsForIds(cids),
            subpos: lblUse,
            morphemes: [
                MorphemePiece(form: stemRaw, gloss: b.shortGloss, role: b.pos),
                MorphemePiece(form: "-\(rule.suffix)", gloss: lblUse, role: "suffix")
            ],
            features: feats, meta: V2NotesConcepts(usageNotes: b.usageNotes, extraConcepts: exc)
        )
    }

    private func analyzeWord(_ raw: String, hasTransAux: Bool) -> UniversalEntry? {
        let norm = EuGrammarRules.foldEu(raw)
        if let hit = analyzeCoreClosedEu(raw, norm: norm) { return hit }
        let lex = euLex(norm)
        if let b = lex.first, EuGrammarRules.foldEu(b.lemma) == norm {
            return buildEuEntry(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cards: enrichCardsEu([], pos: b.pos), subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        if let vAsp = peelAspectVerbEu(raw, norm: norm) { return vAsp }
        if let decHit = peelDeclensionEu(raw, norm: norm, hasTransAux: hasTransAux) { return decHit }
        return analyzeFallbackEu(raw, norm: norm, lex: lex)
    }

    private func analyzeCoreClosedEu(_ raw: String, norm: String) -> UniversalEntry? {
        if let aux = EuGrammarRules.euPolypersonalAux[norm] {
            let unote = euLex(aux.lemma).first?.usageNotes ?? ""
            return buildEuEntry(
                surface: raw, lemma: aux.lemma, pos: "aux", shortGloss: String(aux.gloss.prefix(18)),
                senses: ["\(aux.systemTag) polypersonal auxiliary (\(aux.gloss))"],
                cards: helper.cards(aux.cardId), subpos: aux.systemTag, features: aux.features,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: "Basque \(aux.systemTag) auxiliary: \(aux.gloss).",
                    extraConcepts: ["eu:polypersonal_aux_nor_nori_nork", "eu:ergative_absolutive"]
                )
            )
        }
        if norm.hasPrefix("ba") && norm.count >= 4, let ba = analyzeBaPrefix(raw, sub: String(norm.dropFirst(2))) {
            return ba
        }
        if let syn = EuGrammarRules.euSyntheticVerbs[norm] {
            let unote = euLex(syn.lemma).first?.usageNotes ?? ""
            return buildEuEntry(
                surface: raw, lemma: syn.lemma, pos: "verb", shortGloss: String(syn.gloss.prefix(18)),
                senses: ["synthetic form of \(syn.lemma) (\(syn.gloss))"],
                cards: helper.cards("eu:verb:synthetic"), subpos: "synthetic", features: syn.features,
                meta: V2NotesConcepts(usageNotes: unote, extraConcepts: ["eu:polypersonal_aux_nor_nori_nork"])
            )
        }
        if let cl = EuGrammarRules.closedExactEu[norm] {
            let unote = euLex(cl.lemma).first?.usageNotes ?? ""
            let c = cl.features["case"]
            let exc = (c == "erg" || c == "abs") ? ["eu:ergative_absolutive"] : []
            return buildEuEntry(
                surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.gloss, senses: [cl.gloss],
                cards: helper.cardsForIds(cl.cardIds), subpos: c ?? "", features: cl.features,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exc)
            )
        }
        return nil
    }

    private func analyzeBaPrefix(_ raw: String, sub: String) -> UniversalEntry? {
        if let syn = EuGrammarRules.euSyntheticVerbs[sub] {
            let unote = euLex(syn.lemma).first?.usageNotes ?? ""
            var feats = syn.features
            feats["prefix"] = "ba"
            return buildEuEntry(
                surface: raw, lemma: syn.lemma, pos: "verb",
                shortGloss: String("\(syn.gloss) (indeed/if)".prefix(18)),
                senses: ["ba- + synthetic \(sub) (\(syn.lemma): \(syn.gloss))"],
                cards: helper.cards("eu:verb:synthetic", "eu:neg:ez_ba"), subpos: "ba- + synth.",
                morphemes: [
                    MorphemePiece(form: "ba-", gloss: "affirmative / if", role: "prefix"),
                    MorphemePiece(form: String(raw.dropFirst(2)), gloss: syn.gloss, role: "verb")
                ],
                features: feats,
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraConcepts: ["eu:polypersonal_aux_nor_nori_nork", "eu:periphrastic_aspect"]
                )
            )
        }
        if let aux = EuGrammarRules.euPolypersonalAux[sub] {
            var feats = aux.features
            feats["prefix"] = "ba"
            return buildEuEntry(
                surface: raw, lemma: aux.lemma, pos: "aux",
                shortGloss: String("have / if (\(aux.gloss))".prefix(18)),
                senses: ["ba- + \(aux.systemTag) \(sub) (\(aux.gloss))"],
                cards: helper.cards(aux.cardId, "eu:neg:ez_ba"), subpos: "ba- \(aux.systemTag)",
                morphemes: [
                    MorphemePiece(form: "ba-", gloss: "have / if", role: "prefix"),
                    MorphemePiece(form: String(raw.dropFirst(2)), gloss: aux.gloss, role: "aux")
                ],
                features: feats,
                meta: V2NotesConcepts(extraConcepts: ["eu:polypersonal_aux_nor_nori_nork"])
            )
        }
        return nil
    }

    private func analyzeFallbackEu(_ raw: String, norm: String, lex: [GrammarLexRow]) -> UniversalEntry? {
        if let row = euInfl(norm).first {
            let b = euLex(EuGrammarRules.foldEu(row.lemma)).first
            let cid: String
            if row.features.contains("ERG") {
                cid = "eu:case:ERG"
            } else if row.features.contains("DAT") {
                cid = "eu:case:DAT"
            } else if row.pos == "verb" {
                cid = "eu:asp:periphrastic"
            } else {
                cid = "eu:det:postposed_a"
            }
            return buildEuEntry(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: b?.shortGloss ?? row.lemma,
                senses: ["inflected form of \(row.lemma)"], cards: helper.cards(cid),
                subpos: row.features.lowercased(),
                features: row.features.contains("ERG") ? ["case": "erg"] : [:]
            )
        }
        if let b = lex.first {
            return buildEuEntry(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cards: enrichCardsEu([], pos: b.pos), subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes)
            )
        }
        if raw.first?.isUppercase == true {
            return buildEuEntry(
                surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                senses: ["proper noun (\(raw))"], cards: helper.cards("eu:pos:noun"), subpos: "name"
            )
        }
        for (degS, degL) in Self.degreeSufs where norm.hasSuffix(degS) && norm.count > degS.count + 1 {
            let st = String(norm.dropLast(degS.count))
            let b = euLex(st).first
            let bLem = b?.lemma ?? st
            let bGl = b?.shortGloss ?? st
            return buildEuEntry(
                surface: raw, lemma: bLem, pos: "adj",
                shortGloss: String(degL.replacingOccurrences(of: "~", with: bGl).prefix(18)),
                senses: ["\(degL) of \(bLem)"], cards: helper.cards("eu:pos:adj_adv"), subpos: degL
            )
        }
        if GrammarTextHelpers.matchesEntire(norm, regex: EuGrammarRules.euWordRegex) && norm.count >= 2 {
            if norm.hasSuffix("tu") || norm.hasSuffix("du") {
                return buildEuEntry(
                    surface: raw, lemma: norm, pos: "verb", shortGloss: String(norm.prefix(18)),
                    senses: ["Basque participle (\(norm))"], cards: helper.cards("eu:asp:periphrastic")
                )
            }
            return buildEuEntry(
                surface: raw, lemma: norm, pos: "noun", shortGloss: String(norm.prefix(18)),
                senses: ["Basque stem (\(norm))"], cards: helper.cards("eu:pos:noun")
            )
        }
        return nil
    }
}
