import Foundation

/// Offline Hungarian (`hu`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class HuGrammarAnalyzer: V2GrammarAnalyzing {
    private struct CaseStep: Sendable {
        let rem: String
        let csuf: String
        let ccode: String
        let cgl: String
        let ccid: String
    }

    private static let fallbackCards: [String: String] = [
        "noun": "hu:pos:noun", "propn": "hu:pos:noun", "adj": "hu:pos:adj_num", "num": "hu:pos:adj_num",
        "verb": "hu:v:indef_vs_def", "aux": "hu:v:inf_van", "pron": "hu:pos:det_pron", "det": "hu:pos:det_pron",
        "prep": "hu:pos:postp", "conj": "hu:pos:conj_adv", "conj_sub": "hu:pos:conj_adv",
        "adv": "hu:pos:conj_adv", "part": "hu:pos:conj_adv", "intj": "hu:pos:conj_adv"
    ]
    private static let possNominalPos: Set<String> = ["noun", "propn", "adj", "num"]
    private static let directNominalPos: Set<String> = ["noun", "propn", "adj", "pron", "num"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func huLex(_ norm: String) -> [GrammarLexRow] { helper.queryLexWave5(norm) }

    private func huInfl(_ norm: String) -> [GrammarInflRow] { helper.queryInfl(norm, limit: 14) }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: HuGrammarRules.tokenRegexHu) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: HuGrammarRules.punctRegex) {
                kind = "punct"
            } else if let first = v.unicodeScalars.first,
                CharacterSet.decimalDigits.contains(first),
                !v.contains(where: \.isLetter)
            {
                kind = "num_tok"
            } else if v.contains(where: \.isLetter) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        for piece in rawPieces {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16))
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "hu:pos:adj_num"))
            default:
                let norm = HuGrammarRules.foldHu(piece.raw)
                let rm = helper.store.registerMarkers[norm]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim = analyzeWord(piece.raw)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let folded = HuGrammarRules.foldHu(text)
        let phrases = helper.matchPhrases(tokJoined: "", rawJoined: folded, rawSubstringMatch: true)
        let wToks = tokens.filter { $0.kind == "word" && $0.primary != nil }
        let constructions = HuGrammarRules.detectConstructions(wToks)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCards(_ cards: [UniversalCard], pos: String) -> [UniversalCard] {
        if !cards.isEmpty { return cards }
        let cid = Self.fallbackCards[pos] ?? "hu:pos:noun"
        if let card = helper.store.cards[cid] { return [card] }
        return helper.store.cards.values.first.map { [$0] } ?? []
    }

    private func prim(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: [String],
        cardIds: [String],
        reading: String = "",
        subpos: String = "",
        morphemes: [MorphemePiece]? = nil,
        features: [String: String] = [:],
        meta: V2NotesConcepts = V2NotesConcepts()
    ) -> UniversalEntry {
        let resolvedCards = enrichCards(helper.cardsForIds(cardIds), pos: pos)
        let effMeta =
            (meta.extraNote.isEmpty && !meta.usageNotes.isEmpty)
            ? V2NotesConcepts(
                usageNotes: meta.usageNotes, extraNote: meta.usageNotes,
                registerTag: meta.registerTag, conceptPos: meta.conceptPos, extraConcepts: meta.extraConcepts
            ) : meta
        let clipped = Array(senses.prefix(3))
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface,
                lemma: lemma,
                pos: pos,
                shortGloss: shortGloss,
                senses: clipped.isEmpty ? [shortGloss] : clipped,
                cards: resolvedCards,
                reading: reading,
                subpos: subpos,
                morphemes: morphemes,
                features: features,
                paradigm: (pos == "verb" || pos == "aux") ? ["dict": lemma] : [:],
                meta: effMeta
            )
        )
    }

    private func lookupCoreHu(_ raw: String, norm: String) -> UniversalEntry? {
        if let cl = HuGrammarRules.closedHu[norm] {
            let un1 = helper.firstUsageNote(huLex(cl.lemma))
            let un = un1.isEmpty ? helper.firstUsageNote(huLex(norm)) : un1
            return prim(
                surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.shortGloss,
                senses: [cl.shortGloss], cardIds: [cl.cardId], meta: V2NotesConcepts(usageNotes: un)
            )
        }
        let lex = huLex(norm)
        let infl = huInfl(norm)
        if !lex.isEmpty && shouldPreferLexHu(norm: norm, lex: lex, infl: infl) {
            let b = lex[0]
            let hasCv =
                b.pos == "verb"
                && HuGrammarRules.huCoverbs.contains(where: { norm.hasPrefix($0) && norm.count > $0.count + 1 })
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cardIds: hasCv ? ["hu:v:coverb"] : [], reading: b.reading, subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        if !infl.isEmpty { return buildInflEntryHu(raw, norm: norm, infl: infl) }
        if let b = lex.first {
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [],
                reading: b.reading, subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        return nil
    }

    private func shouldPreferLexHu(norm: String, lex: [GrammarLexRow], infl: [GrammarInflRow]) -> Bool {
        if infl.isEmpty { return true }
        if lex[0].shortGloss.lowercased().hasPrefix("synonym of ") { return false }
        var minLemRk = 999_999
        for ir in infl {
            let rk = huLex(HuGrammarRules.foldHu(ir.lemma)).map(\.freqRank).min() ?? 999_999
            if rk < minLemRk { minLemRk = rk }
        }
        return lex[0].freqRank <= minLemRk && !norm.hasSuffix("lak") && !norm.hasSuffix("lek")
    }

    private func buildInflEntryHu(_ raw: String, norm: String, infl: [GrammarInflRow]) -> UniversalEntry {
        let best =
            infl.min(by: {
                ($0.pos == "verb" ? 0 : 1, $0.lemma.count) < ($1.pos == "verb" ? 0 : 1, $1.lemma.count)
            }) ?? infl[0]
        let lemAll = huLex(HuGrammarRules.foldHu(best.lemma))
        let base = lemAll.first(where: { $0.pos == best.pos }) ?? lemAll.first
        let fr = HuGrammarRules.humanHuFeats(best.features)
        var fd = fr.features
        var fcids = fr.cardIds
        if best.pos == "verb" && (norm.hasSuffix("lak") || norm.hasSuffix("lek")) && best.features.contains("1") {
            fd["conj"] = "2obj"
            if !fcids.contains("hu:v:indef_vs_def") { fcids.append("hu:v:indef_vs_def") }
        }
        let foldedLem = HuGrammarRules.foldHu(best.lemma)
        if best.pos == "verb"
            && HuGrammarRules.huCoverbs.contains(where: {
                foldedLem.hasPrefix($0) && best.lemma.count > $0.count + 1
            })
        {
            fcids.append("hu:v:coverb")
        }
        let short = base?.shortGloss ?? best.lemma
        let morphLabel = fr.label.isEmpty ? short : "\(short) (\(fr.label))"
        let reading = (base != nil && HuGrammarRules.foldHu(base!.surf) == norm) ? base!.reading : ""
        return prim(
            surface: raw, lemma: best.lemma, pos: best.pos, shortGloss: short,
            senses: base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [best.lemma],
            cardIds: fcids, reading: reading, subpos: fr.label,
            morphemes: [MorphemePiece(form: raw, gloss: morphLabel, role: best.pos)],
            features: fd,
            meta: V2NotesConcepts(
                usageNotes: base?.usageNotes ?? "",
                extraConcepts: fd["case"] != nil ? ["hu:cases_18"] : []
            )
        )
    }

    private func buildCaseStepsHu(_ norm: String) -> [CaseStep] {
        var steps: [CaseStep] = []
        if let assim = HuGrammarRules.peelAssimilatedValVaHu(norm) {
            let code = assim.surfSuf.hasSuffix("l") ? "ins" : "tra"
            steps.append(
                CaseStep(rem: assim.stem, csuf: assim.surfSuf, ccode: code, cgl: assim.gloss, ccid: assim.cardId)
            )
        }
        for rule in HuGrammarRules.huCaseSufs {
            if norm.hasSuffix(rule.suffix) && norm.count - rule.suffix.count >= 2 {
                let rem = String(norm.dropLast(rule.suffix.count))
                if HuGrammarRules.vowelHarmonyOkHu(rem, suf: rule.suffix) {
                    steps.append(
                        CaseStep(rem: rem, csuf: rule.suffix, ccode: rule.code, cgl: rule.gloss, ccid: rule.cardId)
                    )
                }
            }
        }
        steps.append(CaseStep(rem: norm, csuf: "", ccode: "", cgl: "", ccid: ""))
        return steps
    }

    private func peelNominalHu(_ raw: String, norm: String) -> UniversalEntry? {
        for step in buildCaseStepsHu(norm) {
            if let hit = matchPossPlStackHu(raw, step: step) { return hit }
            if !step.csuf.isEmpty, let hit = matchDirectCaseStemHu(raw, step: step) { return hit }
        }
        return nil
    }

    private func matchPossPlStackHu(_ raw: String, step: CaseStep) -> UniversalEntry? {
        for pr in HuGrammarRules.huPossPlSufs {
            guard step.rem.hasSuffix(pr.suffix), step.rem.count - pr.suffix.count >= 2 else { continue }
            let stRaw = String(step.rem.dropLast(pr.suffix.count))
            guard HuGrammarRules.vowelHarmonyOkHu(stRaw, suf: pr.suffix) else { continue }
            for stCand in HuGrammarRules.stemVariantsHu(stRaw) {
                guard let b = huLex(stCand).first(where: { Self.possNominalPos.contains($0.pos) }) else { continue }
                var morphs = [
                    MorphemePiece(form: stRaw, gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: pr.suffix, gloss: pr.gloss, role: "poss/pl")
                ]
                var cids = [pr.cardId]
                var feats: [String: String] = ["harmony": HuGrammarRules.harmonyHu(stCand)]
                if pr.gloss.contains("plural") || pr.gloss.contains("~s") {
                    feats["num"] = "pl"
                } else {
                    feats["poss"] = "yes"
                }
                if !step.csuf.isEmpty {
                    morphs.append(MorphemePiece(form: step.csuf, gloss: step.cgl, role: "case"))
                    cids.append(step.ccid)
                    feats["case"] = step.ccode
                }
                var exc = ["hu:possessive_stack", "hu:vowel_harmony_3way"]
                if !step.csuf.isEmpty { exc.append("hu:cases_18") }
                let caseNote = step.csuf.isEmpty ? "" : " + -\(step.csuf)"
                return prim(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: cids, reading: b.reading,
                    subpos: "\(pr.gloss) \(step.ccode)".trimmingCharacters(in: .whitespaces),
                    morphemes: morphs, features: feats,
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes, extraNote: "\(b.lemma) + -\(pr.suffix)\(caseNote)",
                        extraConcepts: exc
                    )
                )
            }
        }
        return nil
    }

    private func matchDirectCaseStemHu(_ raw: String, step: CaseStep) -> UniversalEntry? {
        for stCand in HuGrammarRules.stemVariantsHu(step.rem) {
            guard let b = huLex(stCand).first(where: { Self.directNominalPos.contains($0.pos) }) else { continue }
            let harm = HuGrammarRules.harmonyHu(stCand)
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [step.ccid], reading: b.reading,
                subpos: step.ccode,
                morphemes: [
                    MorphemePiece(form: step.rem, gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: step.csuf, gloss: step.cgl, role: "case")
                ],
                features: ["case": step.ccode, "harmony": harm],
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes,
                    extraNote: "\(b.lemma) + -\(step.csuf) (\(step.cgl), \(harm) harmony)",
                    extraConcepts: ["hu:cases_18", "hu:vowel_harmony_3way"]
                )
            )
        }
        return nil
    }

    private func peelCoverbAndVerbHu(_ raw: String, norm: String) -> UniversalEntry? {
        var prefixes = [""]
        for cv in HuGrammarRules.huCoverbs where norm.hasPrefix(cv) && norm.count - cv.count >= 3 {
            prefixes.insert(cv, at: 0)
        }
        for cv in prefixes {
            let body = String(norm.dropFirst(cv.count))
            if !cv.isEmpty, let hit = matchCoverbCoreHu(raw, cv: cv, body: body) { return hit }
            if let hit = matchVerbEndingsHu(raw, cv: cv, body: body) { return hit }
        }
        return nil
    }

    private func matchCoverbCoreHu(_ raw: String, cv: String, body: String) -> UniversalEntry? {
        guard let bhit = lookupCoreHu(body, norm: body), bhit.pos == "verb" || bhit.pos == "aux" else { return nil }
        let fullLem = cv + bhit.lemma
        let fullLex = huLex(HuGrammarRules.foldHu(fullLem)).first(where: { $0.pos == "verb" })
        let short = fullLex?.shortGloss ?? String("\(cv)-\(bhit.shortGloss)".prefix(22))
        let senses =
            fullLex.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? ["\(cv)- (\(bhit.shortGloss))"]
        let cids = ["hu:v:coverb"] + bhit.cards.map(\.cardId)
        let morphs = [MorphemePiece(form: cv, gloss: "coverb", role: "prefix")] + bhit.morphemes
        return prim(
            surface: raw, lemma: fullLem, pos: "verb", shortGloss: short, senses: senses,
            cardIds: cids, subpos: bhit.subpos, morphemes: morphs, features: bhit.features,
            meta: V2NotesConcepts(extraNote: "Coverb \(cv)- + \(bhit.lemma)", extraConcepts: ["hu:coverbs_igekotok"])
        )
    }

    private func matchVerbEndingsHu(_ raw: String, cv: String, body: String) -> UniversalEntry? {
        for rule in HuGrammarRules.huVerbEndings {
            guard body.hasSuffix(rule.suffix), body.count - rule.suffix.count >= 2 else { continue }
            let vstem = String(body.dropLast(rule.suffix.count))
            guard HuGrammarRules.vowelHarmonyOkHu(vstem, suf: rule.suffix) else { continue }
            for candV in [vstem, vstem + "ik"] {
                let b =
                    huLex(cv + candV).first(where: { $0.pos == "verb" })
                    ?? (!cv.isEmpty ? huLex(candV).first(where: { $0.pos == "verb" }) : nil)
                guard let b else { continue }
                let lemOut = (!cv.isEmpty && !b.lemma.hasPrefix(cv)) ? (cv + b.lemma) : b.lemma
                var morphs: [MorphemePiece] = []
                if !cv.isEmpty { morphs.append(MorphemePiece(form: cv, gloss: "coverb", role: "prefix")) }
                morphs.append(MorphemePiece(form: vstem, gloss: b.shortGloss, role: "stem"))
                morphs.append(MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "suffix"))
                let cids = cv.isEmpty ? [rule.cardId] : ["hu:v:coverb", rule.cardId]
                var exc = ["hu:def_vs_indef_conj", "hu:vowel_harmony_3way"]
                if !cv.isEmpty { exc.append("hu:coverbs_igekotok") }
                return prim(
                    surface: raw, lemma: lemOut, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: cids, subpos: rule.gloss,
                    morphemes: morphs, features: rule.features,
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes, extraNote: "\(lemOut) (\(rule.gloss))", extraConcepts: exc
                    )
                )
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String) -> UniversalEntry? {
        let norm = HuGrammarRules.foldHu(raw)
        if norm.hasSuffix("-e") && norm.count >= 4 {
            let baseR = String(raw.dropLast(2))
            if let bhit = analyzeWord(baseR) {
                var feats = bhit.features
                feats["q"] = "yes"
                return bhit.replacing(
                    surface: raw,
                    morphemes: bhit.morphemes + [MorphemePiece(form: "-e", gloss: "whether / Q?", role: "clitic")],
                    features: feats
                )
            }
        }
        if let hit = lookupCoreHu(raw, norm: norm) { return hit }
        if norm.hasPrefix("leg") && norm.count >= 6 && norm.contains("bb") {
            let inner = String(norm.dropFirst(3))
            if let ihit = lookupCoreHu(inner, norm: inner), ihit.pos == "adj" {
                return ihit.replacing(
                    surface: raw,
                    subpos: "superlative (leg-…-bb)",
                    morphemes: [
                        MorphemePiece(form: "leg", gloss: "most", role: "prefix"),
                        MorphemePiece(form: inner, gloss: ihit.shortGloss, role: "adj")
                    ]
                )
            }
        }
        if let vhit = peelCoverbAndVerbHu(raw, norm: norm) { return vhit }
        if let nhit = peelNominalHu(raw, norm: norm) { return nhit }
        if raw.unicodeScalars.contains(where: { CharacterSet.decimalDigits.contains($0) }) {
            return prim(
                surface: raw, lemma: raw, pos: "num", shortGloss: raw,
                senses: ["number \(raw)"], cardIds: ["hu:pos:adj_num"], subpos: "digits"
            )
        }
        if raw.first?.isUppercase == true {
            return prim(
                surface: raw, lemma: raw, pos: "propn", shortGloss: raw,
                senses: ["proper noun (\(raw))"], cardIds: ["hu:pos:noun"], subpos: "name"
            )
        }
        return nil
    }
}
