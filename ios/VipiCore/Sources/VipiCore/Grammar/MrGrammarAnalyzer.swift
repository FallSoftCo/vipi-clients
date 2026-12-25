import Foundation

/// Offline Marathi (`mr`, मराठी Devanagari + IAST) grammar & concept-graph analyzer backed by
/// `vipi-grammar-db-2`.
final class MrGrammarAnalyzer: V2GrammarAnalyzing {
    private static let chaForms: Set<String> = ["चा", "ची", "चे", "च्या"]
    private static let detPronsMr: Set<String> = ["तो", "ती", "ते"]
    private static let genderTags: Set<String> = ["m", "f", "n"]
    private static let directLexPos: Set<String> = ["noun", "adj", "adv", "prep", "propn", "num"]
    private static let samanyarupPos: Set<String> = ["noun", "propn", "adj", "pron", "num"]
    private static let locTaStemEnds = ["ा", "ी", "ू", "े"]
    private static let plOblEnds = ["ां", "ीं", "ूं", "यां"]

    let helper: V2GrammarPackHelper
    private let scalarSortedPhrases: [GrammarPhraseRule]

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
        self.scalarSortedPhrases = store.phrases.sorted {
            $0.patternNorm.unicodeScalars.count > $1.patternNorm.unicodeScalars.count
        }
    }

    private func matchPhrasesScalarOrder(_ tokJoined: String) -> [UniversalPhrase] {
        let padded = " \(tokJoined) "
        return scalarSortedPhrases.compactMap { rule in
            guard padded.contains(" \(rule.patternNorm) ") else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId,
                displayForm: rule.displayForm,
                meaning: rule.meaning,
                explanation: rule.explanation
            )
        }
    }

    private func mrLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexIndic(norm, closedFreqCap: 1200)
    }

    private func mrParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = ["infinitive": lemma]
            if let st = V2GrammarPackHelper.scalarStripSuffix(lemma, "णे", minStemScalars: 1) {
                out["stem"] = st
                out["pres_m"] = "\(st)तो"
                out["pres_f"] = "\(st)ते"
                out["fut_1s"] = "\(st)ईन"
                out["hort_1pl"] = "\(st)ऊया"
            }
            return out
        }
    }

    private func enrichCardsMr(
        _ initial: [UniversalCard],
        norm: String,
        lem: String,
        pos: String
    ) -> [UniversalCard] {
        if !initial.isEmpty { return initial }
        let cid: String
        if pos == "prep" {
            cid = Self.chaForms.contains(norm) ? "mr:postp:cha" : "mr:postp:attached"
        } else if pos == "verb" {
            let isInf =
                V2GrammarPackHelper.scalarHasSuffix(lem, "णे")
                && V2GrammarPackHelper.scalarHasSuffix(norm, "णे")
            cid = isInf ? "mr:form:nonfin" : "mr:aspect:pfv"
        } else {
            cid = MrGrammarRules.fallbackCardsMr[pos] ?? "mr:pos:noun"
        }
        return helper.cards(cid)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: MrGrammarRules.tokenRegexMr) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: MrGrammarRules.punctRegexMr) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: MrGrammarRules.numRegexMr) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: MrGrammarRules.mrCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        resolveMrPieces(rawPieces: rawPieces, tokens: &tokens, regFlags: &regFlags)

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { MrGrammarRules.foldMr(tokens[$0].raw) }.joined(separator: " ")
        let phrases = matchPhrasesScalarOrder(tokJoined)
        let constructions = MrGrammarRules.detectConstructionsMr(tokens: tokens, wordIdxs: wordIdxs)
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let regStatus: String
        if !regFlags.isEmpty {
            regStatus = "chat_slang_detected"
        } else if lemsSeen.contains("तुम्ही") || lemsSeen.contains("आपण") {
            regStatus = "polite_tumhi"
        } else {
            regStatus = "standard"
        }
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveMrPieces(
        rawPieces: [V2RawPiece],
        tokens: inout [UniversalToken],
        regFlags: inout [UniversalRegisterFlag]
    ) {
        let wIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var pieceToOrd: [Int: Int] = [:]
        for (ord, pi) in wIdxs.enumerated() { pieceToOrd[pi] = ord }

        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                let ascii = MrGrammarRules.translateDevanagariDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "mr:pos:propn_num", includeReading: true)
                )
            default:
                let ord = pieceToOrd[pi] ?? 0
                let nextW = ord + 1 < wIdxs.count ? rawPieces[wIdxs[ord + 1]].raw : ""
                let nxtPiece = pi + 1 < rawPieces.count ? rawPieces[pi + 1] : nil
                let clauseEnd =
                    nxtPiece == nil
                    || (nxtPiece!.kind == "punct" && nxtPiece!.raw.contains("?"))
                    || nxtPiece!.kind == "protected"
                    || nxtPiece!.kind == "other"
                tokens.append(resolveMrWordToken(piece, nextW: nextW, clauseEnd: clauseEnd, regFlags: &regFlags))
            }
        }
    }

    private func resolveMrWordToken(
        _ piece: V2RawPiece,
        nextW: String,
        clauseEnd: Bool,
        regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = MrGrammarRules.foldMr(piece.raw)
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
            analyzeWord(piece.raw, nextRaw: nextW, isClauseEnd: clauseEnd)
            ?? rm.map { buildRegFallbackMr(piece.raw, rm: $0) }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func buildRegFallbackMr(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let gl = V2GrammarPackHelper.scalarPrefix(rm.stdEquiv, 18)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.localForm, pos: "intj", shortGloss: gl,
                senses: [rm.note], cards: helper.cards("mr:polite:chat"),
                reading: MrGrammarRules.romanizeMr(raw), subpos: vLow,
                morphemes: [MorphemePiece(form: raw, gloss: gl, role: "chat")],
                features: ["register": vLow],
                meta: V2NotesConcepts(
                    extraNote: rm.note,
                    extraConcepts: ["core:register", "core:discourse_marker"]
                )
            )
        )
    }

    private func analyzeWord(_ raw: String, nextRaw: String, isClauseEnd: Bool) -> UniversalEntry? {
        let norm = MrGrammarRules.foldMr(raw)
        let nextN = MrGrammarRules.foldMr(nextRaw)
        let romAuto = MrGrammarRules.romanizeMr(raw)

        if norm == "का" { return buildKaEntryMr(raw, isClauseEnd: isClauseEnd) }
        if let sp = MrGrammarRules.fusedPronMr[norm] { return buildFusedPronMr(raw, rom: romAuto, sp: sp) }
        if let sp = MrGrammarRules.irregVerbsMr[norm] {
            return buildIrregVerbMr(raw, norm: norm, rom: romAuto, sp: sp)
        }
        if let sp = MrGrammarRules.closedMr[norm] {
            return buildClosedMr(raw, norm: norm, nextN: nextN, rom: romAuto, sp: sp)
        }

        let lexAll = mrLex(norm)
        let inflAll = helper.queryInfl(norm, limit: 18)
        let bestLex = lexAll.first
        let bestInfl = inflAll.first
        if let chosen = bestLex,
            bestInfl == nil || chosen.freqRank <= 30000 || Self.directLexPos.contains(chosen.pos)
        {
            return buildDirectLexMr(raw, norm: norm, romAuto: romAuto, row: chosen)
        }
        if let peeled = peelMarathiMorphology(raw, norm: norm, rom: romAuto) { return peeled }
        return bestInfl.map { buildInflMr(raw, norm: norm, romAuto: romAuto, infl: $0) }
    }

    private func buildKaEntryMr(_ raw: String, isClauseEnd: Bool) -> UniversalEntry {
        let kp = isClauseEnd ? "part" : "adv"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "का", pos: kp,
                shortGloss: isClauseEnd ? "yes/no Q?" : "why?",
                senses: [isClauseEnd ? "clause-final yes/no question marker" : "interrogative adverb ‘why?’"],
                cards: helper.cards("mr:part:question"), reading: "kā",
                subpos: isClauseEnd ? "final Q" : "why",
                morphemes: [MorphemePiece(form: raw, gloss: isClauseEnd ? "Q?" : "why?", role: kp)],
                features: ["q": "yes"],
                meta: V2NotesConcepts(extraConcepts: ["core:question"])
            )
        )
    }

    private func buildFusedPronMr(
        _ raw: String,
        rom: String,
        sp: MrGrammarRules.FusedPronSpec
    ) -> UniversalEntry {
        var fd: [String: String] = [:]
        if !sp.gen.isEmpty { fd["gen"] = sp.gen }
        if sp.subpos.contains("erg") {
            fd["case"] = "erg"
        } else if sp.subpos.contains("dat") {
            fd["case"] = "dat"
        } else if sp.subpos.contains("obl") {
            fd["case"] = "obl"
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: helper.cards(sp.card1, sp.card2),
                reading: rom, subpos: sp.subpos,
                morphemes: [
                    MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron"),
                    MorphemePiece(form: sp.postpDisp, gloss: sp.postpGloss, role: "postp")
                ],
                features: fd,
                meta: V2NotesConcepts(
                    extraNote: "Inflected Marathi pronoun (\(sp.lemma) + -\(sp.postpDisp)).",
                    extraConcepts: sp.gen.isEmpty ? [] : ["mr:three_grammatical_genders"]
                )
            )
        )
    }

    private func buildIrregVerbMr(
        _ raw: String,
        norm: String,
        rom: String,
        sp: MrGrammarRules.IrregVerbSpec
    ) -> UniversalEntry {
        let cl = enrichCardsMr(helper.cards(sp.cardId), norm: norm, lem: sp.lemma, pos: sp.pos)
        let u1 = helper.firstUsageNote(mrLex(MrGrammarRules.foldMr(sp.lemma)))
        let unote = u1.isEmpty ? helper.firstUsageNote(mrLex(norm)) : u1
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom,
                subpos: sp.subpos, morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)],
                features: sp.features,
                paradigm: V2GrammarPackHelper.scalarHasSuffix(sp.lemma, "णे") ? mrParadigm(sp.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    conceptPos: sp.pos == "aux" ? "verb" : sp.pos
                )
            )
        )
    }

    private func buildClosedMr(
        _ raw: String,
        norm: String,
        nextN: String,
        rom: String,
        sp: MrGrammarRules.ClosedSpec
    ) -> UniversalEntry {
        var pos = sp.pos
        if Self.detPronsMr.contains(norm) && !nextN.isEmpty,
            let nxt = mrLex(nextN).first, nxt.pos == "noun" || nxt.pos == "adj"
        {
            pos = "det"
        }
        let cl = enrichCardsMr(helper.cards(sp.cardId), norm: norm, lem: sp.lemma, pos: pos)
        let u1 = helper.firstUsageNote(mrLex(norm))
        let unote = u1.isEmpty ? helper.firstUsageNote(mrLex(MrGrammarRules.foldMr(sp.lemma))) : u1
        let subParts = sp.subpos.split(whereSeparator: \.isWhitespace).map(String.init)
        var fd: [String: String] = [:]
        if subParts.contains("m") {
            fd["gen"] = "m"
        } else if subParts.contains("f") {
            fd["gen"] = "f"
        } else if subParts.contains("n") || sp.subpos.contains("n.sg") {
            fd["gen"] = "n"
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom,
                subpos: sp.subpos, morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: pos)],
                features: fd, meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func buildDirectLexMr(
        _ raw: String,
        norm: String,
        romAuto: String,
        row: GrammarLexRow
    ) -> UniversalEntry {
        let hasGen = Self.genderTags.contains(row.subpos)
        let fDict: [String: String] = hasGen ? ["gen": row.subpos] : [:]
        let cInit = hasGen ? helper.cards("mr:gender:three") : []
        let cards = enrichCardsMr(cInit, norm: norm, lem: row.lemma, pos: row.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses, limit: 3), cards: cards,
                reading: row.reading.isEmpty ? romAuto : row.reading, subpos: row.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)],
                features: fDict, paradigm: row.pos == "verb" ? mrParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func buildInflMr(
        _ raw: String,
        norm: String,
        romAuto: String,
        infl: GrammarInflRow
    ) -> UniversalEntry {
        let lemRows = mrLex(MrGrammarRules.foldMr(infl.lemma))
        let base = lemRows.first(where: { $0.pos == infl.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [infl.lemma]
        let unote = base?.usageNotes ?? ""
        let cards = enrichCardsMr([], norm: norm, lem: infl.lemma, pos: infl.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: infl.lemma, pos: infl.pos, shortGloss: short,
                senses: senses, cards: cards, reading: romAuto,
                subpos: infl.features.lowercased().replacingOccurrences(of: ";", with: " "),
                morphemes: [MorphemePiece(form: raw, gloss: short, role: infl.pos)],
                paradigm: infl.pos == "verb" ? mrParadigm(infl.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func restoreSamanyarupStem(_ obl: String) -> GrammarLexRow? {
        if let irr = MrGrammarRules.irregObliqueMr[obl] {
            return mrLex(MrGrammarRules.foldMr(irr.lemma)).first
                ?? GrammarLexRow(
                    surf: irr.lemma, reading: MrGrammarRules.romanizeMr(irr.lemma), pos: irr.pos,
                    subpos: "", lemma: irr.lemma, shortGloss: irr.gloss, senses: irr.gloss,
                    etymo: "", example: "", register: "", extraJson: "{}", freqRank: 500, usageNotes: ""
                )
        }
        for c in buildSamanyarupCandidates(obl) {
            if let hit = mrLex(MrGrammarRules.foldMr(c)).first(where: { Self.samanyarupPos.contains($0.pos) }) {
                return hit
            }
        }
        return nil
    }

    private func buildSamanyarupCandidates(_ obl: String) -> [String] {
        var cands = [obl]
        if let b = V2GrammarPackHelper.scalarStripSuffix(obl, "यां", minStemScalars: 1) {
            cands.append(contentsOf: ["\(b)ा", "\(b)ी", "\(b)े"])
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(obl, "ां", minStemScalars: 1) {
            cands.append(contentsOf: [b, "\(b)ा", "\(b)े"])
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(obl, "ीं", minStemScalars: 1) {
            cands.append(contentsOf: ["\(b)ी", b])
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(obl, "ूं", minStemScalars: 1) {
            cands.append(contentsOf: ["\(b)ू", b])
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(obl, "्या", minStemScalars: 1) {
            cands.append(contentsOf: ["\(b)ा", "\(b)े", "\(b)ी", b])
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(obl, "ा", minStemScalars: 2) {
            cands.append(contentsOf: [b, "\(b)े"])
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(obl, "शा", minStemScalars: 1) {
            cands.append("\(b)सा")
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(obl, "े", minStemScalars: 2) {
            cands.append(contentsOf: [b, "\(b)ा"])
        }
        if let bi = V2GrammarPackHelper.scalarStripSuffix(obl, "ी", minStemScalars: 2) {
            cands.append(bi)
            var scs = Array(bi.unicodeScalars)
            if let li = scs.lastIndex(of: "\u{093F}") {
                scs[li] = "\u{0940}"
                cands.append(String(String.UnicodeScalarView(scs)))
            }
        }
        if let bA = V2GrammarPackHelper.scalarStripSuffix(obl, "ा", minStemScalars: 1) {
            let rep = V2GrammarPackHelper.scalarReplace(bA, of: "णस", with: "णूस")
            if rep != bA { cands.append(rep) }
        }
        return cands
    }

    private func peelMarathiMorphology(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        var trailMorphs: [MorphemePiece] = []
        var trailCards: [String] = []
        let work = stripFocusCliticMr(norm, trailMorphs: &trailMorphs, trailCards: &trailCards)

        if !trailMorphs.isEmpty,
            let hit = resolveCliticStemMr(
                raw, work: work, rom: rom, trailMorphs: trailMorphs, trailCards: trailCards
            )
        {
            return hit
        }
        if work == "घरी" {
            return buildOldLocativeGhari(raw, rom: rom, trailMorphs: trailMorphs, trailCards: trailCards)
        }
        if let hit = peelAttachedPostpMr(
            raw, norm: norm, work: work, rom: rom, trailMorphs: trailMorphs, trailCards: trailCards
        ) {
            return hit
        }
        if let hit = peelVerbMr(
            raw, norm: norm, work: work, rom: rom, trailMorphs: trailMorphs, trailCards: trailCards
        ) {
            return hit
        }
        return peelNominalPluralMr(
            raw, norm: norm, work: work, rom: rom, trailMorphs: trailMorphs, trailCards: trailCards
        )
    }

    private func stripFocusCliticMr(
        _ norm: String,
        trailMorphs: inout [MorphemePiece],
        trailCards: inout [String]
    ) -> String {
        for (fSuf, fGl) in MrGrammarRules.focusCliticsMr {
            guard let candF = V2GrammarPackHelper.scalarStripSuffix(norm, fSuf, minStemScalars: 2) else {
                continue
            }
            let validHost =
                MrGrammarRules.fusedPronMr[candF] != nil
                || MrGrammarRules.closedMr[candF] != nil
                || !mrLex(candF).isEmpty
                || MrGrammarRules.attachedPostpMr.contains { V2GrammarPackHelper.scalarHasSuffix(candF, $0.suffix) }
            if validHost {
                trailMorphs.insert(MorphemePiece(form: fSuf, gloss: fGl, role: "focus_clitic"), at: 0)
                trailCards.append("mr:part:focus")
                return candF
            }
        }
        return norm
    }

    private func resolveCliticStemMr(
        _ raw: String,
        work: String,
        rom: String,
        trailMorphs: [MorphemePiece],
        trailCards: [String]
    ) -> UniversalEntry? {
        if let sp = MrGrammarRules.closedMr[work] {
            let cl = helper.cardsForIds([sp.cardId] + trailCards)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) + focus clitic"], cards: cl, reading: rom, subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: work, gloss: sp.gloss, role: sp.pos)] + trailMorphs,
                    meta: V2NotesConcepts(extraConcepts: ["core:clitic"])
                )
            )
        }
        if let sp = MrGrammarRules.fusedPronMr[work] {
            let cl = helper.cardsForIds([sp.card1, sp.card2] + trailCards)
            let morphs =
                [
                    MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron"),
                    MorphemePiece(form: sp.postpDisp, gloss: sp.postpGloss, role: "postp")
                ] + trailMorphs
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) + focus clitic"], cards: cl, reading: rom, subpos: sp.subpos,
                    morphemes: morphs, features: sp.gen.isEmpty ? [:] : ["gen": sp.gen],
                    meta: V2NotesConcepts(extraConcepts: ["core:clitic"])
                )
            )
        }
        return nil
    }

    private func buildOldLocativeGhari(
        _ raw: String,
        rom: String,
        trailMorphs: [MorphemePiece],
        trailCards: [String]
    ) -> UniversalEntry {
        let cl = helper.cardsForIds(["mr:case:samanyarup", "mr:postp:attached"] + trailCards)
        let morphs =
            [
                MorphemePiece(form: "घर", gloss: "house/home", role: "noun"),
                MorphemePiece(form: "ई", gloss: "at (loc.)", role: "case")
            ] + trailMorphs
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "घर", pos: "noun", shortGloss: "at home",
                senses: ["locative of घर (‘at home / to home’)"], cards: cl, reading: rom,
                subpos: "loc. (-ई)", morphemes: morphs, features: ["case": "loc", "gen": "n"],
                meta: V2NotesConcepts(extraConcepts: ["mr:samanyarup_oblique"])
            )
        )
    }

    private func peelAttachedPostpMr(
        _ raw: String,
        norm: String,
        work: String,
        rom: String,
        trailMorphs: [MorphemePiece],
        trailCards: [String]
    ) -> UniversalEntry? {
        for pp in MrGrammarRules.attachedPostpMr {
            guard let obl = V2GrammarPackHelper.scalarStripSuffix(work, pp.suffix, minStemScalars: 2) else {
                continue
            }
            if pp.suffix == "त"
                && !Self.locTaStemEnds.contains(where: { V2GrammarPackHelper.scalarHasSuffix(obl, $0) })
            {
                continue
            }
            guard let base = restoreSamanyarupStem(obl) else { continue }
            let isPl =
                Self.plOblEnds.contains(where: { V2GrammarPackHelper.scalarHasSuffix(obl, $0) })
                || pp.suffix == "नी" || pp.suffix == "ना"
            var fd: [String: String] = ["case": pp.caseTag, "obl": "samanyarup"]
            if isPl { fd["num"] = "pl" }
            if Self.genderTags.contains(base.subpos) { fd["gen"] = base.subpos }
            if pp.suffix == "चा" {
                fd["poss_gen"] = "m"
            } else if pp.suffix == "ची" {
                fd["poss_gen"] = "f"
            } else if pp.suffix == "चे" {
                fd["poss_gen"] = "n"
            }
            let cInit = helper.cardsForIds([pp.cardId, "mr:case:samanyarup"] + trailCards)
            let cl = enrichCardsMr(cInit, norm: norm, lem: base.lemma, pos: base.pos)
            let morphs =
                [
                    MorphemePiece(form: obl, gloss: "\(base.shortGloss) (सामान्यरूप)", role: "oblique_stem"),
                    MorphemePiece(form: pp.suffix, gloss: pp.gloss, role: "postp")
                ] + trailMorphs
            let extraC =
                pp.caseTag == "erg"
                ? ["mr:samanyarup_oblique", "mr:split_ergative_ne_ni"]
                : ["mr:samanyarup_oblique"]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: base.lemma, pos: base.pos, shortGloss: base.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(base.senses, limit: 3), cards: cl,
                    reading: rom, subpos: "obl + -\(pp.suffix) (\(pp.gloss))",
                    morphemes: morphs, features: fd,
                    meta: V2NotesConcepts(
                        usageNotes: base.usageNotes,
                        extraNote: "सामान्यरूप oblique stem \(obl)- (from \(base.lemma)) + attached -\(pp.suffix).",
                        extraConcepts: extraC
                    )
                )
            )
        }
        return nil
    }

    private func peelVerbMr(
        _ raw: String,
        norm: String,
        work: String,
        rom: String,
        trailMorphs: [MorphemePiece],
        trailCards: [String]
    ) -> UniversalEntry? {
        for rule in MrGrammarRules.verbEndingsMr {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(work, rule.suffix, minStemScalars: 1) else {
                continue
            }
            var stemTrials = [st]
            if let strippedIt = V2GrammarPackHelper.scalarStripSuffix(st, "ित", minStemScalars: 0) {
                stemTrials.append(strippedIt)
            }
            for stC in stemTrials {
                guard let b = mrLex(MrGrammarRules.foldMr("\(stC)णे")).first(where: { $0.pos == "verb" }) else {
                    continue
                }
                let cl = enrichCardsMr(
                    helper.cardsForIds([rule.cardId] + trailCards), norm: norm, lem: b.lemma, pos: "verb"
                )
                let morphs =
                    [
                        MorphemePiece(form: stC, gloss: b.shortGloss, role: "verb_stem"),
                        MorphemePiece(form: rule.suffix, gloss: rule.label, role: "ending")
                    ] + trailMorphs
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                        reading: rom, subpos: rule.label, morphemes: morphs, features: rule.features,
                        paradigm: mrParadigm(b.lemma),
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes, extraNote: b.usageNotes,
                            extraConcepts: rule.features["gen"] != nil ? ["mr:three_grammatical_genders"] : []
                        )
                    )
                )
            }
        }
        return nil
    }

    private func peelNominalPluralMr(
        _ raw: String,
        norm: String,
        work: String,
        rom: String,
        trailMorphs: [MorphemePiece],
        trailCards: [String]
    ) -> UniversalEntry? {
        for rule in MrGrammarRules.pluralRulesMr {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(work, rule.suffix, minStemScalars: 2) else {
                continue
            }
            let candN = st + rule.replacement
            guard let b = mrLex(MrGrammarRules.foldMr(candN)).first(where: { $0.pos == "noun" || $0.pos == "adj" })
            else { continue }
            let cl = enrichCardsMr(
                helper.cardsForIds(["mr:gender:three"] + trailCards), norm: norm, lem: b.lemma, pos: b.pos
            )
            let morphs =
                [
                    MorphemePiece(form: candN, gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: rule.suffix, gloss: rule.label, role: "suffix")
                ] + trailMorphs
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    reading: rom, subpos: rule.label, morphemes: morphs, features: rule.features,
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes, extraNote: b.usageNotes,
                        extraConcepts: ["mr:three_grammatical_genders"]
                    )
                )
            )
        }
        return nil
    }
}
