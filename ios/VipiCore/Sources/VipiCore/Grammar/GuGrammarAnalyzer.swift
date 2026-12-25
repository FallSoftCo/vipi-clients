import Foundation

/// Offline Gujarati (`gu`, ગુજરાતી + IAST) grammar & concept-graph analyzer backed by
/// `vipi-grammar-db-2`.
final class GuGrammarAnalyzer: V2GrammarAnalyzing {
    private static let noNiNuForms: Set<String> = ["નો", "ની", "નું", "ના", "નાં"]
    private static let negPartsGu: Set<String> = ["ના", "નહીં", "નહિ"]
    private static let genderTags: Set<String> = ["m", "f", "n"]
    private static let directLexPos: Set<String> = ["noun", "adj", "adv", "prep", "propn", "num"]
    private static let nominalStemPos: Set<String> = ["noun", "propn", "adj", "num"]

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

    private func guLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexIndic(norm, closedFreqCap: 1200)
    }

    private func guParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = ["infinitive": lemma]
            if let st = V2GrammarPackHelper.scalarStripSuffix(lemma, "વું", minStemScalars: 1) {
                out["stem"] = st
                out["pres_1s"] = "\(st)ું છું"
                out["fut_1s"] = "\(st)ીશ"
                out["fut_3"] = "\(st)શે"
            }
            return out
        }
    }

    private func enrichCardsGu(
        _ initial: [UniversalCard],
        norm: String,
        lem: String,
        pos: String
    ) -> [UniversalCard] {
        if !initial.isEmpty { return initial }
        let cid: String
        switch pos {
        case "prep":
            cid = Self.noNiNuForms.contains(norm) ? "gu:postp:no_ni_nu" : "gu:postp:relational"
        case "pron", "det":
            cid = "gu:pron:inclusive"
        case "conj", "conj_sub":
            cid = "gu:conj:core"
        case "part":
            cid = Self.negPartsGu.contains(norm) ? "gu:part:neg" : "gu:part:focus"
        case "adj":
            cid = "gu:pos:adj"
        case "adv", "intj":
            cid = "gu:pos:adv"
        case "propn", "num":
            cid = "gu:pos:propn_num"
        case "aux":
            cid = "gu:verb:aux_chu_hatu"
        case "verb":
            let isInf =
                V2GrammarPackHelper.scalarHasSuffix(lem, "વું")
                && V2GrammarPackHelper.scalarHasSuffix(norm, "વું")
            cid = isInf ? "gu:form:nonfin" : "gu:aspect:pfv"
        default:
            cid = "gu:pos:noun"
        }
        return helper.cards(cid)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: GuGrammarRules.tokenRegexGu) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: GuGrammarRules.punctRegexGu) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: GuGrammarRules.numRegexGu) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: GuGrammarRules.guCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        resolveGuPieces(rawPieces: rawPieces, tokens: &tokens, regFlags: &regFlags)

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { GuGrammarRules.foldGu(tokens[$0].raw) }.joined(separator: " ")
        let phrases = matchPhrasesScalarOrder(tokJoined)
        let constructions = GuGrammarRules.detectConstructionsGu(tokens: tokens, wordIdxs: wordIdxs)
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let regStatus: String
        if !regFlags.isEmpty {
            regStatus = "chat_slang_detected"
        } else if lemsSeen.contains("તમે") || lemsSeen.contains("આપ") {
            regStatus = "polite_tame"
        } else {
            regStatus = "standard"
        }
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveGuPieces(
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
                let ascii = GuGrammarRules.translateGujaratiDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "gu:pos:propn_num", includeReading: true)
                )
            default:
                let ord = pieceToOrd[pi] ?? 0
                let prevW = ord > 0 ? rawPieces[wIdxs[ord - 1]].raw : ""
                let nextW = ord + 1 < wIdxs.count ? rawPieces[wIdxs[ord + 1]].raw : ""
                tokens.append(resolveGuWordToken(piece, prevW: prevW, nextW: nextW, regFlags: &regFlags))
            }
        }
    }

    private func resolveGuWordToken(
        _ piece: V2RawPiece,
        prevW: String,
        nextW: String,
        regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = GuGrammarRules.foldGu(piece.raw)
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
            analyzeWord(piece.raw, prevRaw: prevW, nextRaw: nextW)
            ?? rm.map { buildRegFallbackGu(piece.raw, rm: $0) }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func buildRegFallbackGu(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let gl = V2GrammarPackHelper.scalarPrefix(rm.stdEquiv, 18)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.localForm, pos: "intj", shortGloss: gl,
                senses: [rm.note], cards: helper.cards("gu:polite:chat"),
                reading: GuGrammarRules.romanizeGu(raw), subpos: vLow,
                morphemes: [MorphemePiece(form: raw, gloss: gl, role: "chat")],
                features: ["register": vLow],
                meta: V2NotesConcepts(
                    extraNote: rm.note,
                    extraConcepts: ["core:register", "core:discourse_marker"]
                )
            )
        )
    }

    private func analyzeWord(_ raw: String, prevRaw: String, nextRaw: String) -> UniversalEntry? {
        let norm = GuGrammarRules.foldGu(raw)
        let nextN = GuGrammarRules.foldGu(nextRaw)
        let romAuto = GuGrammarRules.romanizeGu(raw)

        if norm == "પણ" && prevRaw.isEmpty {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "પણ", pos: "conj", shortGloss: "but / however",
                    senses: ["adversative conjunction ‘but / however’"], cards: helper.cards("gu:conj:core"),
                    reading: "paṇ", subpos: "advers",
                    morphemes: [MorphemePiece(form: raw, gloss: "but", role: "conj")]
                )
            )
        }
        if let sp = GuGrammarRules.fusedPronGu[norm] { return buildFusedPronGu(raw, rom: romAuto, sp: sp) }
        if let sp = GuGrammarRules.irregVerbsGu[norm] {
            return buildIrregVerbGu(raw, norm: norm, rom: romAuto, sp: sp)
        }
        if let sp = GuGrammarRules.closedGu[norm] {
            return buildClosedGu(raw, norm: norm, nextN: nextN, rom: romAuto, sp: sp)
        }
        return analyzeOpenClassGu(raw, norm: norm, romAuto: romAuto)
    }

    private func analyzeOpenClassGu(_ raw: String, norm: String, romAuto: String) -> UniversalEntry? {
        let lexAll = guLex(norm)
        let inflAll = helper.queryInfl(norm, limit: 18)
        let bestLex = lexAll.first
        let bestInfl = inflAll.first
        if let chosen = bestLex,
            bestInfl == nil || chosen.freqRank <= 30000 || Self.directLexPos.contains(chosen.pos)
        {
            return buildDirectLexGu(raw, norm: norm, romAuto: romAuto, row: chosen)
        }
        let hasCaseTail = GuGrammarRules.attachedCaseNonPlGu.contains {
            V2GrammarPackHelper.scalarStripSuffix(norm, $0.suffix, minStemScalars: 2) != nil
        }
        if hasCaseTail,
            let peeledCs = peelGujaratiMorphology(raw, norm: norm, rom: romAuto),
            peeledCs.morphemes.contains(where: { $0.role == "case" })
        {
            return peeledCs
        }
        if let infl = bestInfl {
            return buildInflGu(raw, norm: norm, romAuto: romAuto, infl: infl)
        }
        return peelGujaratiMorphology(raw, norm: norm, rom: romAuto)
    }

    private func buildFusedPronGu(
        _ raw: String,
        rom: String,
        sp: GuGrammarRules.FusedPronSpec
    ) -> UniversalEntry {
        var fd: [String: String] = [:]
        if !sp.gen.isEmpty { fd["gen"] = sp.gen }
        if sp.subpos.contains("erg") {
            fd["case"] = "erg"
        } else if sp.subpos.contains("dat") || sp.subpos.contains("compul") {
            fd["case"] = "dat"
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: helper.cards(sp.card1, sp.card2),
                reading: rom, subpos: sp.subpos,
                morphemes: [
                    MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron"),
                    MorphemePiece(form: sp.postpDisp, gloss: sp.postpGloss, role: "case")
                ],
                features: fd,
                meta: V2NotesConcepts(
                    extraNote: "Inflected Gujarati pronoun (\(sp.lemma) + -\(sp.postpDisp)).",
                    extraConcepts: fd["case"] == "erg" ? ["gu:ergative_e_object_agreement"] : []
                )
            )
        )
    }

    private func buildIrregVerbGu(
        _ raw: String,
        norm: String,
        rom: String,
        sp: GuGrammarRules.IrregVerbSpec
    ) -> UniversalEntry {
        let cl = enrichCardsGu(helper.cards(sp.cardId), norm: norm, lem: sp.lemma, pos: sp.pos)
        let u1 = helper.firstUsageNote(guLex(GuGrammarRules.foldGu(sp.lemma)))
        let unote = u1.isEmpty ? helper.firstUsageNote(guLex(norm)) : u1
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom,
                subpos: sp.subpos, morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)],
                features: sp.features,
                paradigm: V2GrammarPackHelper.scalarHasSuffix(sp.lemma, "વું") ? guParadigm(sp.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    conceptPos: sp.pos == "aux" ? "verb" : sp.pos
                )
            )
        )
    }

    private func buildClosedGu(
        _ raw: String,
        norm: String,
        nextN: String,
        rom: String,
        sp: GuGrammarRules.ClosedSpec
    ) -> UniversalEntry {
        var pos = sp.pos
        if (norm == "તે" || norm == "એ") && !nextN.isEmpty,
            let nxt = guLex(nextN).first, nxt.pos == "noun" || nxt.pos == "adj"
        {
            pos = "det"
        }
        let cl = enrichCardsGu(helper.cards(sp.cardId), norm: norm, lem: sp.lemma, pos: pos)
        let u1 = helper.firstUsageNote(guLex(norm))
        let unote = u1.isEmpty ? helper.firstUsageNote(guLex(GuGrammarRules.foldGu(sp.lemma))) : u1
        var fd: [String: String] = [:]
        if sp.subpos.contains("m.sg") || sp.subpos.contains("m.pl") {
            fd["gen"] = "m"
        } else if sp.subpos.contains("f.") {
            fd["gen"] = "f"
        } else if sp.subpos.contains("n.sg") || sp.subpos.contains("n.pl") {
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

    private func buildDirectLexGu(
        _ raw: String,
        norm: String,
        romAuto: String,
        row: GrammarLexRow
    ) -> UniversalEntry {
        let hasGen = Self.genderTags.contains(row.subpos)
        let fDict: [String: String] = hasGen ? ["gen": row.subpos] : [:]
        let cInit = hasGen ? helper.cards("gu:gender:three") : []
        let cards = enrichCardsGu(cInit, norm: norm, lem: row.lemma, pos: row.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses, limit: 3), cards: cards,
                reading: row.reading.isEmpty ? romAuto : row.reading, subpos: row.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)],
                features: fDict, paradigm: row.pos == "verb" ? guParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func buildInflGu(
        _ raw: String,
        norm: String,
        romAuto: String,
        infl: GrammarInflRow
    ) -> UniversalEntry {
        let lemRows = guLex(GuGrammarRules.foldGu(infl.lemma))
        let base = lemRows.first(where: { $0.pos == infl.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [infl.lemma]
        let unote = base?.usageNotes ?? ""
        let fr = GuGrammarRules.humanGuFeats(infl.features)
        let cards = enrichCardsGu(helper.cardsForIds(fr.cardIds), norm: norm, lem: infl.lemma, pos: infl.pos)
        let mGloss = fr.label.isEmpty ? short : "\(short) (\(fr.label))"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: infl.lemma, pos: infl.pos, shortGloss: short,
                senses: senses, cards: cards, reading: romAuto, subpos: fr.label,
                morphemes: [MorphemePiece(form: raw, gloss: mGloss, role: infl.pos)],
                features: fr.features, paradigm: infl.pos == "verb" ? guParadigm(infl.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func restoreGuNominalStem(_ st: String) -> GrammarLexRow? {
        var cands = [st]
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "ા", minStemScalars: 2) {
            cands.append(contentsOf: ["\(b)ો", "\(b)ું", b])
        }
        if V2GrammarPackHelper.scalarStripSuffix(st, "ી", minStemScalars: 2) != nil {
            cands.append(st)
        }
        for c in cands {
            if let hit = guLex(GuGrammarRules.foldGu(c)).first(where: { Self.nominalStemPos.contains($0.pos) }) {
                return hit
            }
        }
        return nil
    }

    private func peelGujaratiMorphology(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        if let hit = peelHonorificGu(raw, norm: norm, rom: rom) { return hit }
        if let hit = peelMatraEGu(raw, norm: norm, rom: rom) { return hit }
        if let hit = peelAttachedCaseGu(raw, norm: norm, rom: rom) { return hit }
        if let hit = peelVerbGu(raw, norm: norm, rom: rom) { return hit }
        return peelAdjGu(raw, norm: norm, rom: rom)
    }

    private func peelHonorificGu(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        for (honSuf, honGl) in GuGrammarRules.honorificSufsGu {
            guard let nm = V2GrammarPackHelper.scalarStripSuffix(norm, honSuf, minStemScalars: 2) else {
                continue
            }
            let lxN = guLex(nm).first
            let baseGl = lxN?.shortGloss ?? V2GrammarPackHelper.capitalizeFirst(GuGrammarRules.romanizeGu(nm))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: nm, pos: "propn",
                    shortGloss: V2GrammarPackHelper.scalarPrefix("\(baseGl) (-\(honSuf))", 18),
                    senses: ["Proper name/kinship \(nm) + Gujarati respectful suffix -\(honSuf)"],
                    cards: helper.cards("gu:polite:tame_tu"), reading: rom, subpos: "+-\(honSuf) hon.",
                    morphemes: [
                        MorphemePiece(form: nm, gloss: baseGl, role: "propn"),
                        MorphemePiece(form: honSuf, gloss: honGl, role: "honorific")
                    ],
                    features: ["polite": "tame"],
                    meta: V2NotesConcepts(extraConcepts: ["core:politeness"])
                )
            )
        }
        return nil
    }

    private func peelMatraEGu(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        guard let cBase = V2GrammarPackHelper.scalarStripSuffix(norm, "ે", minStemScalars: 2),
            let b = guLex(cBase).first(where: { $0.pos == "noun" || $0.pos == "propn" })
        else { return nil }
        let isLocNoun = GuGrammarRules.locNounsGu.contains(cBase)
        let cid = isLocNoun ? "gu:postp:attached" : "gu:case:ergative_e"
        let roleLbl = isLocNoun ? "loc. (‘at/to’)" : "ergative (-એ)"
        let cl = enrichCardsGu(helper.cards(cid), norm: norm, lem: b.lemma, pos: b.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                reading: rom, subpos: roleLbl,
                morphemes: [
                    MorphemePiece(form: b.surf, gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: "એ", gloss: roleLbl, role: "case")
                ],
                features: ["case": isLocNoun ? "loc" : "erg"],
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes, extraNote: b.usageNotes,
                    extraConcepts: isLocNoun ? [] : ["gu:ergative_e_object_agreement"]
                )
            )
        )
    }

    private func peelAttachedCaseGu(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        for cs in GuGrammarRules.attachedCaseGu {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(norm, cs.suffix, minStemScalars: 2),
                let base = restoreGuNominalStem(st)
            else { continue }
            var fd: [String: String] = ["case": cs.caseTag]
            if V2GrammarPackHelper.scalarHasPrefix(cs.suffix, "ઓ") { fd["num"] = "pl" }
            if Self.genderTags.contains(base.subpos) { fd["gen"] = base.subpos }
            if cs.suffix == "નો" {
                fd["poss_gen"] = "m"
            } else if cs.suffix == "ની" {
                fd["poss_gen"] = "f"
            } else if cs.suffix == "નું" || cs.suffix == "નાં" {
                fd["poss_gen"] = "n"
            }
            let cl = enrichCardsGu(helper.cards(cs.cardId), norm: norm, lem: base.lemma, pos: base.pos)
            let extraC = [
                cs.caseTag == "erg" ? "gu:ergative_e_object_agreement" : "gu:attached_case_postpositions"
            ]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: base.lemma, pos: base.pos, shortGloss: base.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(base.senses, limit: 3), cards: cl,
                    reading: rom, subpos: "+-\(cs.suffix) (\(cs.gloss))",
                    morphemes: [
                        MorphemePiece(form: st, gloss: base.shortGloss, role: base.pos),
                        MorphemePiece(form: cs.suffix, gloss: cs.gloss, role: "case")
                    ],
                    features: fd,
                    meta: V2NotesConcepts(
                        usageNotes: base.usageNotes, extraNote: base.usageNotes, extraConcepts: extraC
                    )
                )
            )
        }
        return nil
    }

    private func peelVerbGu(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        for rule in GuGrammarRules.verbEndingsGu {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(norm, rule.suffix, minStemScalars: 1),
                let b = guLex(GuGrammarRules.foldGu("\(st)વું")).first(where: { $0.pos == "verb" })
            else { continue }
            let cl = enrichCardsGu(helper.cards(rule.cardId), norm: norm, lem: b.lemma, pos: "verb")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    reading: rom, subpos: rule.label,
                    morphemes: [
                        MorphemePiece(form: st, gloss: b.shortGloss, role: "verb_stem"),
                        MorphemePiece(form: rule.suffix, gloss: rule.label, role: "ending")
                    ],
                    features: rule.features, paradigm: guParadigm(b.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes, extraNote: b.usageNotes,
                        extraConcepts: rule.features["gen"] != nil ? ["gu:three_genders_o_i_u"] : []
                    )
                )
            )
        }
        return nil
    }

    private func peelAdjGu(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        for rule in GuGrammarRules.adjEndingsGu {
            guard
                let stem = V2GrammarPackHelper.scalarStripSuffix(
                    norm, rule.suffix, minStemScalars: rule.minStemScalars
                ),
                let b = guLex(GuGrammarRules.foldGu("\(stem)ું")).first(where: { $0.pos == "adj" })
            else { continue }
            let cl = enrichCardsGu(helper.cards("gu:gender:three"), norm: norm, lem: b.lemma, pos: "adj")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "adj", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    reading: rom, subpos: rule.label,
                    morphemes: [
                        MorphemePiece(form: stem, gloss: b.shortGloss, role: "adj"),
                        MorphemePiece(form: rule.suffix, gloss: rule.label, role: "gender")
                    ],
                    features: rule.features,
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes, extraNote: b.usageNotes,
                        extraConcepts: ["gu:three_genders_o_i_u"]
                    )
                )
            )
        }
        return nil
    }
}
