import Foundation

/// Offline Galician (`gl`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class GlGrammarAnalyzer: V2GrammarAnalyzing {
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let estarAPrevs: Set<String> = [
        "estou", "estás", "está", "estamos", "están", "estaba", "comezar", "empezar",
        "vou", "fun", "ir", "chegar", "axudar"
    ]
    private static let aPrepNexts: Set<String> = [
        "santiago", "vigo", "coruña", "galicia", "ninguén", "todos", "traballar",
        "falar", "comer", "ver", "facer", "dicir", "chegar"
    ]
    private static let seReflPrevs: Set<String> = [
        "non", "que", "xa", "tamén", "sempre", "nunca", "como", "onde", "aquí"
    ]
    private static let cheSolPrevs: Set<String> = ["non", "que", "chove", "vai", "hai", "é", "iso"]
    private static let cheSolNexts: Set<String> = ["sei", "vou", "é", "hai", "moito"]
    private static let pqpEndings = ["ra", "ras", "ramos", "rades", "ran"]
    private static let persInfEndings = ["rmos", "rdes", "ren"]
    private static let dimSuffixes = ["ciño", "ciña", "quiño", "quiña", "guiño", "guiña", "iño", "iña"]
    private static let dimAdds = ["", "o", "a", "e", "go", "co", "ca"]
    private static let genderPlSuffixes: [(String, [String: String])] = [
        ("as", ["gen": "f", "num": "pl"]),
        ("os", ["gen": "m", "num": "pl"]),
        ("a", ["gen": "f", "num": "sg"])
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func glLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func glInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 25)
    }

    private func getParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 50) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                if out["1s_pres"] == nil && !ps.contains("SBJV") && ps.isSuperset(of: ["PRS", "1", "SG"]) {
                    out["1s_pres"] = surf
                } else if out["1s_pret"] == nil && (ps.contains("PRET") || ps.contains("PST"))
                    && ps.contains("1") && ps.contains("SG") && !ps.contains("PQP") && !ps.contains("IPFV")
                {
                    out["1s_pret"] = surf
                } else if out["pqp_3s"] == nil && ps.isSuperset(of: ["PQP", "3", "SG"]) {
                    out["pqp_3s"] = surf
                } else if out["pers_inf_1p"] == nil && ps.isSuperset(of: ["PERS_INF", "1", "PL"]) {
                    out["pers_inf_1p"] = surf
                }
            }
            return out
        }
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: GlGrammarRules.tokenRegexGl) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: GlGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: GlGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: GlGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "gl:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevLow = wo > 0 ? rawPieces[wIdxs[wo - 1]].raw.lowercased() : ""
                let nextLow = wo + 1 < wIdxs.count ? rawPieces[wIdxs[wo + 1]].raw.lowercased() : ""
                let rm = helper.store.registerMarkers[GlGrammarRules.foldGl(piece.raw)]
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
        let rawJoined = GlGrammarRules.foldGl(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { GlGrammarRules.foldGl(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = GlGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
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
                senses: [rm.note], cards: helper.cards("gl:pos:adv"), subpos: vLow,
                features: ["register": vLow],
                meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
            )
        )
    }

    private func enrichCards(_ cards: [UniversalCard], pos: String) -> [UniversalCard] {
        if !cards.isEmpty { return cards }
        let cid: String
        switch pos {
        case "prep": cid = "gl:prep:core"
        case "contraction": cid = "gl:prep:contraction"
        case "conj", "conj_sub": cid = "gl:conj:core"
        case "pron": cid = "gl:pron:che_te"
        case "det": cid = "gl:det:article"
        case "adj": cid = "gl:pos:adj"
        case "adv", "part", "intj": cid = "gl:pos:adv"
        case "verb": cid = "gl:tense:PRS"
        case "aux": cid = "gl:verb:ser_estar"
        default: cid = "gl:pos:noun"
        }
        return helper.cards(cid)
    }

    private func analyzeWord(_ raw: String, prevLow: String, nextLow: String) -> UniversalEntry? {
        let low = raw.lowercased()
        let norm = GlGrammarRules.foldGl(raw)

        if let e = analyzeContraction(raw, low: low) { return e }
        if GlGrammarRules.encliticExact[low] != nil, let e = tryEnclitic(raw, low: low) { return e }
        if let e = analyzeClosed(raw, low: low, prevLow: prevLow, nextLow: nextLow) { return e }
        if let e = tryPersonalInfinitive(raw, low: low) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm) { return e }
        if let e = tryEnclitic(raw, low: low) { return e }
        if let e = tryProductiveVerb(raw, low: low) { return e }
        if let e = tryProductiveNominal(raw, low: low) { return e }
        if raw.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("gl:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func analyzeContraction(_ raw: String, low: String) -> UniversalEntry? {
        guard let c = GlGrammarRules.contractions[low] else { return nil }
        let lRows = glLex(GlGrammarRules.foldGl(low))
        let unote = (lRows.isEmpty ? glLex(c.basePrep) : lRows).first?.usageNotes ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: c.basePrep, pos: "contraction", shortGloss: c.gloss,
                senses: ["Galician contraction \(c.exp) (\(c.gloss))"],
                cards: helper.cards("gl:prep:contraction"), subpos: c.exp, morphemes: c.morphemes,
                features: ["contr": c.exp],
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote: unote.isEmpty ? "Obligatory Galician contraction: \(c.exp) → \(raw)." : unote,
                    extraConcepts: ["gl:preposition_contractions"]
                )
            )
        )
    }

    private func analyzeClosed(_ raw: String, low: String, prevLow: String, nextLow: String) -> UniversalEntry? {
        guard let spec = GlGrammarRules.closedExactGl[low] else { return nil }
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if low == "a" && Self.estarAPrevs.contains(prevLow) {
            rp = "prep"
            rlem = "a"
            rgl = "to / -ing (estar a)"
            cids = ["gl:prog:estar_a", "gl:prep:core"]
        } else if low == "a" && Self.aPrepNexts.contains(nextLow) {
            rp = "prep"
            rlem = "a"
            rgl = "to / [anim. obj.]"
            cids = ["gl:prep:core"]
        } else if low == "se" && Self.seReflPrevs.contains(prevLow) {
            rp = "pron"
            rlem = "se"
            rgl = "oneself / passive"
            feats = ["refl": "yes"]
            cids = ["gl:clitic:enclitic"]
        } else if low == "che" && (Self.cheSolPrevs.contains(prevLow) || Self.cheSolNexts.contains(nextLow)) {
            rgl = "solidarity dative (mate/you know!)"
            feats = ["case": "dat", "solidarity": "yes", "per": "2", "num": "sg"]
            cids = ["gl:clitic:solidarity", "gl:pron:che_te"]
        }
        let cards = enrichCards(helper.cardsForIds(cids), pos: rp)
        let lRows = glLex(GlGrammarRules.foldGl(low))
        let unote = (lRows.isEmpty ? glLex(GlGrammarRules.foldGl(rlem)) : lRows).first?.usageNotes ?? ""
        let exC: [String] =
            low == "che" ? ["gl:solidarity_dative"] : (feats["tense"] == "pqp" ? ["gl:synthetic_pluperfect"] : [])
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl, senses: ["\(rgl) (\(rlem))"],
                cards: cards, subpos: feats["tense"] ?? feats["case"] ?? "", features: feats,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exC)
            )
        )
    }

    private func tryPersonalInfinitive(_ raw: String, low: String) -> UniversalEntry? {
        guard low.count <= 64 else { return nil }
        for rule in GlGrammarRules.persInfRules {
            let slen = rule.suffix.count
            guard low.hasSuffix(rule.suffix), low.count >= slen + 2 else { continue }
            let candInf = String(low.dropLast(slen - 1))
            let candNorm = GlGrammarRules.foldGl(candInf)
            guard
                let b = glLex(candNorm).first(where: {
                    $0.pos == "verb" && GlGrammarRules.foldGl($0.surf) == candNorm
                })
            else { continue }
            let endPart = String(raw.suffix(slen - 1))
            let morphs = [
                MorphemePiece(form: String(raw.dropLast(slen - 1)), gloss: b.shortGloss, role: "verb"),
                MorphemePiece(form: endPart, gloss: rule.label, role: "suffix")
            ]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: ["personal infinitive (\(rule.label)) of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards("gl:verb:pers_inf"), subpos: rule.label, morphemes: morphs,
                    features: rule.features, paradigm: getParadigm(b.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes,
                        extraNote: "Galician personal infinitive: \(b.lemma) + -\(endPart) (\(rule.label)).",
                        extraConcepts: ["gl:personal_infinitive"]
                    )
                )
            )
        }
        return nil
    }

    private func tryEnclitic(_ raw: String, low: String) -> UniversalEntry? {
        if let spec = GlGrammarRules.encliticExact[low] {
            let unote = glLex(GlGrammarRules.foldGl(spec.lemma)).first?.usageNotes ?? ""
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: spec.lemma, pos: "verb", shortGloss: spec.gloss,
                    senses: ["\(spec.gloss) (\(spec.lemma) + enclitic)"],
                    cards: helper.cardsForIds(spec.cardIds), subpos: spec.label, morphemes: spec.morphemes,
                    features: spec.features, paradigm: getParadigm(spec.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: "Galician hyphen-free enclisis on \(spec.lemma).",
                        extraConcepts: ["gl:enclitic_pronouns"]
                    )
                )
            )
        }
        guard low.count >= 5, low.count <= 64 else { return nil }
        for (csuf, cgl) in GlGrammarRules.encliticSuffixes {
            let clen = csuf.count
            guard low.hasSuffix(csuf), low.count > clen + 2 else { continue }
            let stemRaw = String(raw.dropLast(clen))
            let stemNorm = GlGrammarRules.foldGl(stemRaw)
            let cands = (csuf == "lo" || csuf == "la") ? [stemNorm, stemNorm + "r", stemNorm + "s"] : [stemNorm]
            for c in cands {
                if let e = matchEncliticCandidate(raw, stemRaw: stemRaw, csuf: csuf, cgl: cgl, cand: c) {
                    return e
                }
            }
        }
        return nil
    }

    private func matchEncliticCandidate(
        _ raw: String, stemRaw: String, csuf: String, cgl: String, cand: String
    ) -> UniversalEntry? {
        let sufRaw = String(raw.suffix(csuf.count))
        if let b = glLex(cand).first(where: { $0.pos == "verb" }) {
            let morphs = [
                MorphemePiece(form: stemRaw, gloss: b.shortGloss, role: "verb"),
                MorphemePiece(form: sufRaw, gloss: cgl, role: "pron")
            ]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb",
                    shortGloss: String("\(b.shortGloss) \(cgl)".prefix(20)),
                    senses: ["\(b.lemma) (\(b.shortGloss)) + enclitic \(csuf) (\(cgl))"],
                    cards: helper.cards("gl:clitic:enclitic"), subpos: "enclitic +\(csuf)",
                    morphemes: morphs, features: ["enclitic": csuf], paradigm: getParadigm(b.lemma),
                    meta: V2NotesConcepts(extraConcepts: ["gl:enclitic_pronouns"])
                )
            )
        }
        guard let ir = glInfl(cand).first(where: { $0.pos == "verb" }) else { return nil }
        let base = glLex(GlGrammarRules.foldGl(ir.lemma)).first(where: { $0.pos == "verb" })
        let fr = GlGrammarRules.humanGlFeats(ir.features)
        var fDict = fr.features
        fDict["enclitic"] = csuf
        let short = base?.shortGloss ?? ir.lemma
        let cids = ["gl:clitic:enclitic"] + fr.cardIds.filter { $0 != "gl:clitic:enclitic" }
        let morphs = [
            MorphemePiece(form: stemRaw, gloss: short, role: "verb"),
            MorphemePiece(form: sufRaw, gloss: cgl, role: "pron")
        ]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: ir.lemma, pos: "verb", shortGloss: short,
                senses: ["\(ir.lemma) (\(short)) + enclitic \(csuf) (\(cgl))"],
                cards: helper.cardsForIds(cids), subpos: "\(fr.label) +\(csuf)",
                morphemes: morphs, features: fDict, paradigm: getParadigm(ir.lemma),
                meta: V2NotesConcepts(extraConcepts: ["gl:enclitic_pronouns"])
            )
        )
    }

    private func analyzeLexOrInfl(_ raw: String, low: String, norm: String) -> UniversalEntry? {
        guard norm.count <= 80 else { return nil }
        let lex = glLex(norm)
        let infl = glInfl(norm)
        let exactLex = lex.filter { $0.surf.lowercased() == low }
        let bestLex = exactLex.first ?? lex.first
        let exactInfl = infl.filter { $0.surf.lowercased() == low }
        let inflPool = exactInfl.isEmpty ? infl : exactInfl
        let isPqpShape = Self.pqpEndings.contains { low.hasSuffix($0) }
        let isPersInfShape = Self.persInfEndings.contains { low.hasSuffix($0) }
        let bestInfl = inflPool.min { a, b in
            let ka = (
                a.surf.lowercased() == low ? 0 : 1,
                (a.features.contains("PQP") && isPqpShape) ? 0 : 1,
                (a.features.contains("PERS_INF") && isPersInfShape) ? 0 : 1,
                a.pos == "verb" ? 0 : 1
            )
            let kb = (
                b.surf.lowercased() == low ? 0 : 1,
                (b.features.contains("PQP") && isPqpShape) ? 0 : 1,
                (b.features.contains("PERS_INF") && isPersInfShape) ? 0 : 1,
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
        let lexLow = bl.surf.lowercased()
        let infLow = bestInfl.surf.lowercased()
        if infLow == low && lexLow != low { return true }
        if infLow != bestInfl.lemma.lowercased() && !Self.closedPos.contains(bl.pos) {
            let keepCommonNom =
                (bl.pos == "noun" || bl.pos == "adj") && lexLow == low && bl.freqRank < 1200
                && bestInfl.pos != bl.pos
            return !keepCommonNom
        }
        return false
    }

    private func buildInflEntry(_ raw: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = glLex(GlGrammarRules.foldGl(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let fr = GlGrammarRules.humanGlFeats(row.features)
        let cards = enrichCards(helper.cardsForIds(fr.cardIds), pos: row.pos)
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        let unote = base?.usageNotes ?? ""
        let exC: [String] =
            fr.features["tense"] == "pqp"
            ? ["gl:synthetic_pluperfect"]
            : (fr.features["form"] == "pers_inf" ? ["gl:personal_infinitive"] : [])
        let mGloss = fr.label.isEmpty ? short : "\(short) (\(fr.label))"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: cards, subpos: fr.label,
                morphemes: [MorphemePiece(form: raw, gloss: mGloss, role: row.pos)],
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
        var fDict: [String: String] = [:]
        var fCardIds: [String] = []
        var fSubpos = row.subpos
        if let bi = bestInfl, bi.surf.lowercased() == low && bi.pos == row.pos {
            let fr = GlGrammarRules.humanGlFeats(bi.features)
            fDict = fr.features
            fCardIds = fr.cardIds
            fSubpos = fr.label
        }
        let cards = enrichCards(helper.cardsForIds(fCardIds), pos: row.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses), cards: cards,
                reading: row.reading, subpos: fSubpos, features: fDict,
                paradigm: row.pos == "verb" ? getParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func tryProductiveVerb(_ raw: String, low: String) -> UniversalEntry? {
        guard low.count <= 64 else { return nil }
        for rule in GlGrammarRules.verbSuffixRules {
            let slen = rule.suffix.count
            guard low.hasSuffix(rule.suffix), low.count > slen + 2 else { continue }
            let cand = GlGrammarRules.foldGl(String(low.dropLast(slen)) + rule.add)
            guard let b = glLex(cand).first(where: { $0.pos == "verb" }) else { continue }
            let exC = rule.features["tense"] == "pqp" ? ["gl:synthetic_pluperfect"] : []
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: ["\(rule.label) of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards(rule.cardId), subpos: rule.label, features: rule.features,
                    meta: V2NotesConcepts(extraConcepts: exC)
                )
            )
        }
        return nil
    }

    private func tryProductiveNominal(_ raw: String, low: String) -> UniversalEntry? {
        guard low.count <= 64 else { return nil }
        for dsuf in Self.dimSuffixes {
            let dlen = dsuf.count
            guard low.hasSuffix(dsuf), low.count > dlen + 2 else { continue }
            let st = GlGrammarRules.foldGl(String(low.dropLast(dlen)))
            for add in Self.dimAdds {
                guard let b = glLex(st + add).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos,
                        shortGloss: String("little \(b.shortGloss)".prefix(20)),
                        senses: ["affectionate Galician diminutive of \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards("gl:pos:noun"), subpos: "dim. (-iño)", features: ["dim": "yes"]
                    )
                )
            }
        }
        if low.hasSuffix("mente") && low.count >= 8 {
            let stM = GlGrammarRules.foldGl(String(low.dropLast(5)))
            let candsM = stM.hasSuffix("a") ? [stM, String(stM.dropLast(1)) + "o"] : [stM]
            for cm in candsM {
                guard let b = glLex(cm).first(where: { $0.pos == "adj" }) else { continue }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: low, pos: "adv",
                        shortGloss: String("\(b.shortGloss)ly".prefix(20)),
                        senses: ["adverb from \(b.lemma) (\(b.shortGloss)) + -mente"],
                        cards: helper.cards("gl:pos:adv"), subpos: "adv (-mente)",
                        morphemes: [
                            MorphemePiece(form: String(raw.dropLast(5)), gloss: b.shortGloss, role: "adj"),
                            MorphemePiece(form: "mente", gloss: "-ly", role: "suffix")
                        ]
                    )
                )
            }
        }
        return tryProductivePluralOrGender(raw, low: low)
    }

    private func tryProductivePluralOrGender(_ raw: String, low: String) -> UniversalEntry? {
        for (sufG, fg) in Self.genderPlSuffixes {
            let slen = sufG.count
            guard low.hasSuffix(sufG), low.count > slen + 2 else { continue }
            let stG = GlGrammarRules.foldGl(String(low.dropLast(slen)))
            guard let b = glLex(stG + "o").first(where: { $0.pos == "adj" || $0.pos == "noun" }) else { continue }
            let cid = b.pos == "adj" ? "gl:pos:adj" : "gl:pos:noun"
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: ["inflected form of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards(cid), subpos: "\(fg["gen"] ?? "") \(fg["num"] ?? "")", features: fg
                )
            )
        }
        if low.hasSuffix("is") && low.count >= 4,
            let b = glLex(GlGrammarRules.foldGl(String(low.dropLast(2)) + "l")).first(where: {
                $0.pos == "noun" || $0.pos == "adj"
            })
        {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: ["plural of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards("gl:pos:noun"), subpos: "pl (-l→-is)", features: ["num": "pl"]
                )
            )
        }
        if (low.hasSuffix("s") || low.hasSuffix("es")) && low.count >= 4 {
            for trim in [1, 2] {
                if trim == 2 && !low.hasSuffix("es") { continue }
                guard
                    let b = glLex(GlGrammarRules.foldGl(String(low.dropLast(trim)))).first(where: {
                        $0.pos == "noun" || $0.pos == "adj"
                    })
                else { continue }
                let cid = b.pos == "noun" ? "gl:pos:noun" : "gl:pos:adj"
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: ["plural of \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards(cid), subpos: "pl", features: ["num": "pl"]
                    )
                )
            }
        }
        return nil
    }
}
