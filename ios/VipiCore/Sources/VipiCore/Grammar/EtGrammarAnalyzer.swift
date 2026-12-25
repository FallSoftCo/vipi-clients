import Foundation

/// Offline Estonian (`et`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class EtGrammarAnalyzer: V2GrammarAnalyzing {
    private static let sentEndPuncts: Set<String> = [".", "!", "?"]
    private static let closedNegWords: Set<String> = ["ei", "pole", "polnud", "poleks", "ära", "ärge"]
    private static let fallbackCards: [String: String] = [
        "noun": "et:pos:noun", "propn": "et:pos:noun", "adj": "et:pos:adj_adv_num", "num": "et:pos:adj_adv_num",
        "verb": "et:v:pres_past", "aux": "et:v:pres_past", "pron": "et:pos:pron", "det": "et:pos:pron",
        "prep": "et:pos:postp_part", "conj": "et:pos:conj_q", "conj_sub": "et:pos:conj_q",
        "adv": "et:pos:adj_adv_num", "part": "et:pos:postp_part", "intj": "et:pos:conj_q"
    ]
    private static let bareNominalPos: Set<String> = ["noun", "propn", "adj", "num"]
    private static let caseNominalPos: Set<String> = ["noun", "propn", "adj", "pron", "num"]
    private static let compRightPos: Set<String> = ["noun", "adj", "propn"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func etLex(_ norm: String) -> [GrammarLexRow] { helper.queryLexWave5(norm) }

    private func etInfl(_ norm: String) -> [GrammarInflRow] { helper.queryInfl(norm, limit: 14) }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: EtGrammarRules.tokenRegexEt) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: EtGrammarRules.punctRegex) {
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
        var prevWordNorm = ""
        for piece in rawPieces {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16))
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "et:pos:adj_adv_num"))
                prevWordNorm = piece.raw
            default:
                let norm = EtGrammarRules.foldEt(piece.raw)
                let rm = helper.store.registerMarkers[norm]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let sentStart = helper.isSentenceStart(tokens, endPuncts: Self.sentEndPuncts)
                let prim = analyzeWord(piece.raw, prevNorm: prevWordNorm, isSentStart: sentStart)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
                prevWordNorm = norm
            }
        }

        let folded = EtGrammarRules.foldEt(text)
        let phrases = helper.matchPhrases(tokJoined: "", rawJoined: folded, rawSubstringMatch: true)
        let wToks = tokens.filter { $0.kind == "word" && $0.primary != nil }
        let constructions = EtGrammarRules.detectConstructions(wToks)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCards(_ cards: [UniversalCard], pos: String) -> [UniversalCard] {
        if !cards.isEmpty { return cards }
        let cid = Self.fallbackCards[pos] ?? "et:pos:noun"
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

    private func lookupCoreEt(_ raw: String, norm: String) -> UniversalEntry? {
        if let cl = EtGrammarRules.closedEt[norm] {
            let un1 = helper.firstUsageNote(etLex(cl.lemma))
            let un = un1.isEmpty ? helper.firstUsageNote(etLex(norm)) : un1
            var fd: [String: String] = [:]
            if Self.closedNegWords.contains(norm) { fd["neg"] = "yes" }
            if norm == "olevat" { fd["mood"] = "quot" }
            let exc: [String] =
                fd["neg"] != nil
                ? ["et:negation_ei"] : (fd["mood"] == "quot" ? ["et:compounds_quotative"] : [])
            return prim(
                surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.shortGloss,
                senses: [cl.shortGloss], cardIds: [cl.cardId], features: fd,
                meta: V2NotesConcepts(usageNotes: un, extraConcepts: exc)
            )
        }
        let lex = etLex(norm)
        let infl = etInfl(norm)
        if !lex.isEmpty && (infl.isEmpty || lex[0].freqRank <= 10_000) {
            let b = lex[0]
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [],
                reading: b.reading, subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        if !infl.isEmpty { return buildInflEntryEt(raw, norm: norm, infl: infl) }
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

    private func buildInflEntryEt(_ raw: String, norm: String, infl: [GrammarInflRow]) -> UniversalEntry {
        let best =
            infl.min(by: {
                let k0 = (($0.pos == "verb" && $0.lemma.hasSuffix("ma")) ? 0 : 1, $0.lemma.count)
                let k1 = (($1.pos == "verb" && $1.lemma.hasSuffix("ma")) ? 0 : 1, $1.lemma.count)
                return k0 < k1
            }) ?? infl[0]
        let lemAll = etLex(EtGrammarRules.foldEt(best.lemma))
        let base = lemAll.first(where: { $0.pos == best.pos }) ?? lemAll.first
        let fr = EtGrammarRules.humanEtFeats(best.features)
        let short = base?.shortGloss ?? best.lemma
        let morphLabel = fr.label.isEmpty ? short : "\(short) (\(fr.label))"
        let reading = (base != nil && EtGrammarRules.foldEt(base!.surf) == norm) ? base!.reading : ""
        return prim(
            surface: raw, lemma: best.lemma, pos: best.pos, shortGloss: short,
            senses: base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [best.lemma],
            cardIds: fr.cardIds, reading: reading, subpos: fr.label,
            morphemes: [MorphemePiece(form: raw, gloss: morphLabel, role: best.pos)],
            features: fr.features,
            meta: V2NotesConcepts(
                usageNotes: base?.usageNotes ?? "",
                extraConcepts: fr.features["case"] != nil ? ["et:cases_14"] : []
            )
        )
    }

    private func peelNominalEt(
        _ raw: String, norm: String, outerM: [MorphemePiece], outerCids: [String]
    ) -> UniversalEntry? {
        for (candSt, isGrad) in EtGrammarRules.restoreGenStemEt(norm) where candSt != norm {
            guard let b = etLex(candSt).first(where: { Self.bareNominalPos.contains($0.pos) }) else { continue }
            let gradNote = isGrad ? " · gradated" : ""
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cardIds: ["et:c:nom_gen"] + outerCids, reading: b.reading, subpos: "gen / short ill.",
                morphemes: [MorphemePiece(form: norm, gloss: "\(b.shortGloss) (gen./ill.)", role: b.pos)] + outerM,
                features: ["case": "gen"],
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes,
                    extraNote: "\(b.lemma) (genitive / short Q3 illative stem)\(gradNote)",
                    extraConcepts: ["et:cases_14", "et:gradation_3lengths"]
                )
            )
        }
        for rule in EtGrammarRules.etCaseSufs {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let stRaw = String(norm.dropLast(rule.suffix.count))
            if let hit = matchCaseStemEt(raw, stRaw: stRaw, rule: rule, outerM: outerM, outerCids: outerCids) {
                return hit
            }
        }
        return nil
    }

    private func matchCaseStemEt(
        _ raw: String, stRaw: String, rule: EtGrammarRules.CaseRule, outerM: [MorphemePiece], outerCids: [String]
    ) -> UniversalEntry? {
        for (candSt, isGrad) in EtGrammarRules.restoreGenStemEt(stRaw) {
            guard let b = etLex(candSt).first(where: { Self.caseNominalPos.contains($0.pos) }) else { continue }
            let morphs =
                [
                    MorphemePiece(form: stRaw, gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "case")
                ] + outerM
            let gradNote = isGrad ? " · gradated" : ""
            let exc = isGrad ? ["et:cases_14", "et:gradation_3lengths"] : ["et:cases_14"]
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cardIds: [rule.cardId] + outerCids, reading: b.reading, subpos: rule.code,
                morphemes: morphs, features: ["case": V2GrammarPackHelper.beforeFirst("_", in: rule.code)],
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes,
                    extraNote: "\(b.lemma) + -\(rule.suffix) (\(rule.gloss))\(gradNote)",
                    extraConcepts: exc
                )
            )
        }
        return nil
    }

    private func peelVerbEt(
        _ raw: String, norm: String, outerM: [MorphemePiece], outerCids: [String]
    ) -> UniversalEntry? {
        for rule in EtGrammarRules.etVerbSufs {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            if let hit = matchVerbStemEt(raw, st: st, rule: rule, outerM: outerM, outerCids: outerCids) {
                return hit
            }
        }
        return nil
    }

    private func matchVerbStemEt(
        _ raw: String, st: String, rule: EtGrammarRules.VerbSufRule, outerM: [MorphemePiece], outerCids: [String]
    ) -> UniversalEntry? {
        for (candSt, isGrad) in EtGrammarRules.restoreGenStemEt(st) {
            let probes = [candSt + "ma", st + "ma", candSt + "ama", candSt + "ima", candSt + "ema"]
            var matched: GrammarLexRow?
            for probe in probes {
                if let hit = etLex(probe).first(where: { $0.pos == "verb" || $0.pos == "aux" }) {
                    matched = hit
                    break
                }
            }
            guard let b = matched else { continue }
            let morphs =
                [
                    MorphemePiece(form: st, gloss: b.shortGloss, role: "stem"),
                    MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "suffix")
                ] + outerM
            let exc =
                isGrad ? ["et:ma_vs_da_infinitive", "et:gradation_3lengths"] : ["et:ma_vs_da_infinitive"]
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cardIds: [rule.cardId] + outerCids, reading: b.reading, subpos: rule.gloss,
                morphemes: morphs, features: rule.features,
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes,
                    extraNote: "\(b.lemma) + -\(rule.suffix) (\(rule.gloss))",
                    extraConcepts: exc
                )
            )
        }
        return nil
    }

    private func splitCompoundEt(_ raw: String, norm: String) -> UniversalEntry? {
        let chars = Array(norm)
        guard chars.count >= 7 else { return nil }
        for idx in stride(from: chars.count - 3, through: 3, by: -1) {
            let left = String(chars[0..<idx])
            let right = String(chars[idx...])
            let lCands = [left] + EtGrammarRules.restoreGenStemEt(left).map { $0.stem }
            var lHit: GrammarLexRow?
            for lc in lCands {
                if let found = etLex(lc).first(where: { Self.bareNominalPos.contains($0.pos) }) {
                    lHit = found
                    break
                }
            }
            guard let lHit else { continue }
            let rHit =
                lookupCoreEt(right, norm: right)
                ?? peelNominalEt(right, norm: right, outerM: [], outerCids: [])
            if let rHit, Self.compRightPos.contains(rHit.pos) {
                let compLem = left + rHit.lemma
                let morphs = [MorphemePiece(form: left, gloss: lHit.shortGloss, role: lHit.pos)] + rHit.morphemes
                let rCids = rHit.cards.map(\.cardId)
                return prim(
                    surface: raw, lemma: compLem, pos: rHit.pos,
                    shortGloss: String("\(lHit.shortGloss) + \(rHit.shortGloss)".prefix(24)),
                    senses: [
                        "compound liitsõna: \(lHit.lemma) (\(lHit.shortGloss)) + \(rHit.lemma) (\(rHit.shortGloss))"
                    ],
                    cardIds: rCids.isEmpty ? ["et:pos:noun"] : rCids,
                    subpos: rHit.subpos.isEmpty ? "compound" : rHit.subpos,
                    morphemes: morphs, features: rHit.features,
                    meta: V2NotesConcepts(
                        extraNote: "Compound liitsõna: \(lHit.lemma) + \(rHit.lemma)",
                        extraConcepts: ["et:compounds_quotative"]
                    )
                )
            }
        }
        return nil
    }

    private func peelGiKiClitic(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4, norm.hasSuffix("gi") || norm.hasSuffix("ki") else { return nil }
        let esuf = String(norm.suffix(2))
        let baseN = String(norm.dropLast(2))
        let em = [MorphemePiece(form: esuf, gloss: "also / even", role: "clitic")]
        guard
            let bhit = lookupCoreEt(baseN, norm: baseN)
                ?? peelNominalEt(raw, norm: baseN, outerM: em, outerCids: ["et:s:clitic_gi_ki"])
                ?? peelVerbEt(raw, norm: baseN, outerM: em, outerCids: ["et:s:clitic_gi_ki"])
        else { return nil }
        let newMorphs = (bhit.morphemes.last?.form != esuf) ? (bhit.morphemes + em) : bhit.morphemes
        var newCards = bhit.cards
        if let clCard = helper.store.cards["et:s:clitic_gi_ki"],
            !newCards.contains(where: { $0.cardId == "et:s:clitic_gi_ki" })
        {
            newCards.append(clCard)
        }
        var newFeats = bhit.features
        newFeats["clitic"] = esuf
        return bhit.replacing(surface: raw, morphemes: newMorphs, features: newFeats, cards: newCards)
    }

    private func analyzeWord(_ raw: String, prevNorm: String, isSentStart: Bool) -> UniversalEntry? {
        let norm = EtGrammarRules.foldEt(raw)
        if norm == "ära" && !isSentStart {
            return prim(
                surface: raw, lemma: "ära", pos: "adv", shortGloss: "away / completely done",
                senses: ["telic completion adverb ('done / away')"],
                cardIds: ["et:pos:postp_part"],
                meta: V2NotesConcepts(usageNotes: helper.firstUsageNote(etLex("ära")))
            )
        }
        if let hit = lookupCoreEt(raw, norm: norm) { return hit }
        if let chit = peelGiKiClitic(raw, norm: norm) { return chit }
        if prevNorm == "ei" || prevNorm == "ära" {
            for probe in [norm + "ma", norm + "da"] {
                guard let b = etLex(probe).first(where: { $0.pos == "verb" }) else { continue }
                return prim(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses),
                    cardIds: ["et:v:neg_pole"], subpos: "connegative", features: ["neg": "conneg"],
                    meta: V2NotesConcepts(usageNotes: b.usageNotes, extraConcepts: ["et:negation_ei"])
                )
            }
        }
        if let nhit = peelNominalEt(raw, norm: norm, outerM: [], outerCids: []) { return nhit }
        if let vhit = peelVerbEt(raw, norm: norm, outerM: [], outerCids: []) { return vhit }
        if let chit = splitCompoundEt(raw, norm: norm) { return chit }
        if raw.unicodeScalars.contains(where: { CharacterSet.decimalDigits.contains($0) }) {
            return prim(
                surface: raw, lemma: raw, pos: "num", shortGloss: raw,
                senses: ["number \(raw)"], cardIds: ["et:pos:adj_adv_num"], subpos: "digits"
            )
        }
        if raw.first?.isUppercase == true {
            return prim(
                surface: raw, lemma: raw, pos: "propn", shortGloss: raw,
                senses: ["proper noun (\(raw))"], cardIds: ["et:pos:noun"], subpos: "name"
            )
        }
        return nil
    }
}
