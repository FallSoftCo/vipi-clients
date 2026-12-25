import Foundation

/// Offline Finnish (`fi`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class FiGrammarAnalyzer: V2GrammarAnalyzing {
    private static let fallbackCards: [String: String] = [
        "noun": "fi:pos:noun", "propn": "fi:pos:noun", "adj": "fi:pos:adj_num", "num": "fi:pos:adj_num",
        "verb": "fi:v:pres_past", "aux": "fi:v:pres_past", "pron": "fi:pos:pron_puhe", "det": "fi:pos:pron_puhe",
        "prep": "fi:pos:postp", "conj": "fi:pos:conj_adv", "conj_sub": "fi:pos:conj_adv",
        "adv": "fi:pos:conj_adv", "part": "fi:pos:conj_adv", "intj": "fi:pos:conj_adv"
    ]
    private static let possVnCaseEnds = [
        "ssa", "ssä", "sta", "stä", "lla", "llä", "lta", "ltä", "lle", "na", "nä", "kse"
    ]
    private static let possVnVowels: Set<Character> = Set("aäe")
    private static let nominalPos: Set<String> = ["noun", "propn", "adj", "pron", "num"]
    private static let compLeftPos: Set<String> = ["noun", "adj", "num", "propn"]
    private static let compRightPos: Set<String> = ["noun", "adj", "propn"]
    private static let infEnds = ["a", "ä", "da", "dä", "ta", "tä", "la", "lä", "na", "nä"]
    private static let homographSkipLex: Set<String> = [
        "vuonna", "aikana", "aikaan", "monet", "joiden", "olevan", "liittyen"
    ]
    private static let qEnclitics: Set<String> = ["ko", "kö", "kaanko", "käänkö"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func fiLex(_ norm: String) -> [GrammarLexRow] { helper.queryLexWave5(norm) }

    private func fiInfl(_ norm: String) -> [GrammarInflRow] { helper.queryInfl(norm, limit: 14) }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: FiGrammarRules.tokenRegexFi) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: FiGrammarRules.punctRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "fi:pos:adj_num"))
            default:
                let norm = FiGrammarRules.foldFi(piece.raw)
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

        let folded = FiGrammarRules.foldFi(text)
        let phrases = helper.matchPhrases(tokJoined: "", rawJoined: folded, rawSubstringMatch: true)
        let wToks = tokens.filter { $0.kind == "word" && $0.primary != nil }
        let constructions = FiGrammarRules.detectConstructions(wToks)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCards(_ cards: [UniversalCard], pos: String) -> [UniversalCard] {
        if !cards.isEmpty { return cards }
        let cid = Self.fallbackCards[pos] ?? "fi:pos:noun"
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

    private func peelPossessiveLayer(_ norm: String) -> (rem: String, morphs: [MorphemePiece], cids: [String]) {
        for rule in FiGrammarRules.fiPossSufs {
            if norm.hasSuffix(rule.suffix) && norm.count - rule.suffix.count >= 3 {
                let pre = String(norm.dropLast(rule.suffix.count))
                if FiGrammarRules.vowelHarmonyOkFi(pre, suf: rule.suffix) {
                    return (pre, [MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "poss")], [rule.cardId])
                }
            }
        }
        let chars = Array(norm)
        if chars.count >= 6 && chars.last == "n"
            && chars[chars.count - 2] == chars[chars.count - 3]
            && Self.possVnVowels.contains(chars[chars.count - 2])
        {
            let candPre = String(chars.dropLast(2))
            if Self.possVnCaseEnds.contains(where: { candPre.hasSuffix($0) }) {
                let rem = candPre.hasSuffix("kse") ? String(candPre.dropLast(3)) + "ksi" : candPre
                return (
                    rem,
                    [MorphemePiece(form: String(chars.suffix(2)), gloss: "his/her/their", role: "poss")],
                    ["fi:s:poss_clitic"]
                )
            }
        }
        return (norm, [], [])
    }

    private func peelNominalFi(
        _ raw: String,
        norm: String,
        outerMorphs: [MorphemePiece],
        outerCids: [String],
        outerFeats: [String: String]
    ) -> UniversalEntry? {
        let (rem, possM, possCids) = peelPossessiveLayer(norm)
        if !possM.isEmpty,
            let hit = tryPossInflMatch(
                raw, rem: rem, possM: possM, possCids: possCids,
                outerMorphs: outerMorphs, outerCids: outerCids, outerFeats: outerFeats
            )
        {
            return hit
        }
        if let hit = tryIllativeVnMatch(
            raw, rem: rem, possM: possM, possCids: possCids,
            outerMorphs: outerMorphs, outerCids: outerCids, outerFeats: outerFeats
        ) {
            return hit
        }
        for rule in FiGrammarRules.fiCaseSufs {
            guard rem.hasSuffix(rule.suffix), rem.count - rule.suffix.count >= 2 else { continue }
            let stRaw = String(rem.dropLast(rule.suffix.count))
            guard FiGrammarRules.vowelHarmonyOkFi(stRaw, suf: rule.suffix) else { continue }
            if let hit = matchCaseStemFi(
                raw, stRaw: stRaw, rule: rule, possM: possM, possCids: possCids,
                outerMorphs: outerMorphs, outerCids: outerCids, outerFeats: outerFeats
            ) {
                return hit
            }
        }
        return nil
    }

    private func tryPossInflMatch(
        _ raw: String,
        rem: String,
        possM: [MorphemePiece],
        possCids: [String],
        outerMorphs: [MorphemePiece],
        outerCids: [String],
        outerFeats: [String: String]
    ) -> UniversalEntry? {
        let inflPre = fiInfl(rem)
        guard
            let best = inflPre.min(by: {
                ($0.pos == "noun" ? 0 : 1, $0.lemma.count) < ($1.pos == "noun" ? 0 : 1, $1.lemma.count)
            })
        else { return nil }
        let lexAll = fiLex(FiGrammarRules.foldFi(best.lemma))
        let base = lexAll.first(where: { $0.pos == best.pos }) ?? lexAll.first
        let fr = FiGrammarRules.humanFiFeats(best.features)
        let short = base?.shortGloss ?? best.lemma
        let morphLabel = fr.label.isEmpty ? short : "\(short) (\(fr.label))"
        let morphs = [MorphemePiece(form: rem, gloss: morphLabel, role: best.pos)] + possM + outerMorphs
        var feats = fr.features
        feats["poss"] = "yes"
        for (k, v) in outerFeats { feats[k] = v }
        return prim(
            surface: raw, lemma: best.lemma, pos: best.pos, shortGloss: short,
            senses: base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [best.lemma],
            cardIds: fr.cardIds + possCids + outerCids, subpos: fr.label,
            morphemes: morphs, features: feats,
            meta: V2NotesConcepts(
                usageNotes: base?.usageNotes ?? "",
                extraConcepts: ["fi:enclitics_possessive", "fi:cases_15", "fi:vowel_harmony"]
            )
        )
    }

    private func tryIllativeVnMatch(
        _ raw: String,
        rem: String,
        possM: [MorphemePiece],
        possCids: [String],
        outerMorphs: [MorphemePiece],
        outerCids: [String],
        outerFeats: [String: String]
    ) -> UniversalEntry? {
        let chars = Array(rem)
        guard chars.count >= 5, chars.last == "n",
            chars[chars.count - 2] == chars[chars.count - 3],
            FiGrammarRules.fiVowels.contains(chars[chars.count - 2])
        else { return nil }
        let illStem = String(chars.dropLast(2))
        let tail = String(chars.suffix(2))
        for (candSt, isGrad) in FiGrammarRules.restoreGradationFi(illStem) {
            guard let b = fiLex(candSt).first(where: { Self.nominalPos.contains($0.pos) }) else { continue }
            let harm = FiGrammarRules.harmonyFi(candSt)
            let morphs =
                [
                    MorphemePiece(form: illStem, gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: tail, gloss: "into (ill.)", role: "case")
                ] + possM + outerMorphs
            var feats: [String: String] = ["case": "ill", "harmony": harm]
            for (k, v) in outerFeats { feats[k] = v }
            var exc = ["fi:cases_15", "fi:vowel_harmony"]
            if isGrad { exc.append("fi:consonant_gradation") }
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cardIds: ["fi:c:ill"] + possCids + outerCids, reading: b.reading, subpos: "ill",
                morphemes: morphs, features: feats,
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes,
                    extraNote: "\(b.lemma) + illative -\(tail) (\(harm) harmony)",
                    extraConcepts: exc
                )
            )
        }
        return nil
    }

    private func matchCaseStemFi(
        _ raw: String,
        stRaw: String,
        rule: FiGrammarRules.CaseRule,
        possM: [MorphemePiece],
        possCids: [String],
        outerMorphs: [MorphemePiece],
        outerCids: [String],
        outerFeats: [String: String]
    ) -> UniversalEntry? {
        for (candSt, isGrad) in FiGrammarRules.restoreGradationFi(stRaw) {
            guard let b = fiLex(candSt).first(where: { Self.nominalPos.contains($0.pos) }) else { continue }
            let morphs =
                [
                    MorphemePiece(form: stRaw, gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "case")
                ] + possM + outerMorphs
            var feats: [String: String] = [
                "case": V2GrammarPackHelper.beforeFirst("_", in: rule.code),
                "harmony": FiGrammarRules.harmonyFi(candSt)
            ]
            for (k, v) in outerFeats { feats[k] = v }
            var exc = ["fi:cases_15", "fi:vowel_harmony"]
            if isGrad { exc.append("fi:consonant_gradation") }
            if rule.code == "par" { exc.append("fi:partitive_vs_total") }
            let gradNote = isGrad ? " · k-p-t gradated" : ""
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cardIds: [rule.cardId] + possCids + outerCids, reading: b.reading, subpos: rule.code,
                morphemes: morphs, features: feats,
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes,
                    extraNote: "\(b.lemma) + -\(rule.suffix) (\(rule.gloss))\(gradNote)",
                    extraConcepts: exc
                )
            )
        }
        return nil
    }

    private func peelVerbFi(
        _ raw: String,
        norm: String,
        outerMorphs: [MorphemePiece],
        outerCids: [String],
        outerFeats: [String: String]
    ) -> UniversalEntry? {
        for rule in FiGrammarRules.fiVerbSufs {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            guard FiGrammarRules.vowelHarmonyOkFi(st, suf: rule.suffix) else { continue }
            if let hit = matchVerbStemFi(
                raw, st: st, rule: rule, outerMorphs: outerMorphs, outerCids: outerCids, outerFeats: outerFeats
            ) {
                return hit
            }
        }
        return nil
    }

    private func matchVerbStemFi(
        _ raw: String,
        st: String,
        rule: FiGrammarRules.VerbSufRule,
        outerMorphs: [MorphemePiece],
        outerCids: [String],
        outerFeats: [String: String]
    ) -> UniversalEntry? {
        for (candSt, isGrad) in FiGrammarRules.restoreGradationFi(st) {
            guard let found = probeVerbInfinitives(candSt) else { continue }
            let morphs =
                [
                    MorphemePiece(form: st, gloss: found.shortGloss, role: "stem"),
                    MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "suffix")
                ] + outerMorphs
            var exc = ["fi:vowel_harmony"]
            if isGrad { exc.append("fi:consonant_gradation") }
            var feats = rule.features
            for (k, v) in outerFeats { feats[k] = v }
            return prim(
                surface: raw, lemma: found.lemma, pos: found.pos, shortGloss: found.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(found.senses),
                cardIds: [rule.cardId] + outerCids, reading: found.reading, subpos: rule.gloss,
                morphemes: morphs, features: feats,
                meta: V2NotesConcepts(
                    usageNotes: found.usageNotes,
                    extraNote: "\(found.lemma) + -\(rule.suffix) (\(rule.gloss))",
                    extraConcepts: exc
                )
            )
        }
        return nil
    }

    private func probeVerbInfinitives(_ candSt: String) -> GrammarLexRow? {
        let trimLong = candSt.hasSuffix("aa") || candSt.hasSuffix("ää")
        for ie in Self.infEnds {
            if let hit = fiLex(candSt + ie).first(where: { $0.pos == "verb" || $0.pos == "aux" }) {
                return hit
            }
            if trimLong,
                let hit = fiLex(String(candSt.dropLast()) + ie).first(where: { $0.pos == "verb" || $0.pos == "aux" })
            {
                return hit
            }
        }
        return nil
    }

    private func lookupCoreFi(_ raw: String, norm: String, preferNom: Bool = false) -> UniversalEntry? {
        if let neg = FiGrammarRules.fiNegAux[norm] {
            return prim(
                surface: raw, lemma: neg.lemma, pos: "aux", shortGloss: neg.gloss,
                senses: ["Finnish conjugated negative verb (\(neg.gloss))"],
                cardIds: ["fi:v:neg"], subpos: "neg aux", features: neg.features,
                meta: V2NotesConcepts(
                    usageNotes: helper.firstUsageNote(fiLex("ei")),
                    extraConcepts: ["fi:neg_verb_ei", "core:negation"]
                )
            )
        }
        if let puhe = FiGrammarRules.puhekieliExactFi[norm] {
            let rmNote = helper.store.registerMarkers[norm]?.note ?? ""
            let un = helper.firstUsageNote(fiLex(puhe.lemma))
            return prim(
                surface: raw, lemma: puhe.lemma, pos: puhe.pos, shortGloss: puhe.shortGloss,
                senses: [rmNote.isEmpty ? puhe.shortGloss : rmNote],
                cardIds: [puhe.cardId], subpos: puhe.subpos, features: puhe.features,
                meta: V2NotesConcepts(
                    usageNotes: un,
                    extraNote: rmNote.isEmpty ? un : rmNote,
                    extraConcepts: ["fi:puhekieli", "core:register"]
                )
            )
        }
        if let cl = FiGrammarRules.closedFi[norm] {
            let un1 = helper.firstUsageNote(fiLex(cl.lemma))
            let un = un1.isEmpty ? helper.firstUsageNote(fiLex(norm)) : un1
            return prim(
                surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.shortGloss,
                senses: [cl.shortGloss], cardIds: [cl.cardId],
                meta: V2NotesConcepts(
                    usageNotes: un,
                    extraConcepts: (norm == "se" || norm == "ne") ? ["fi:puhekieli"] : []
                )
            )
        }
        return lookupLexOrInflFi(raw, norm: norm, preferNom: preferNom)
    }

    private func lookupLexOrInflFi(_ raw: String, norm: String, preferNom: Bool) -> UniversalEntry? {
        let lex = Self.homographSkipLex.contains(norm) ? [] : fiLex(norm)
        let infl = fiInfl(norm)
        if !lex.isEmpty && (infl.isEmpty || lex[0].freqRank <= 12_000 || preferNom) {
            var b = lex[0]
            if raw.first?.isUppercase == true && !preferNom && b.pos == "noun",
                let prop = lex.first(where: { $0.pos == "propn" })
            {
                b = prop
            }
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [],
                reading: b.reading, subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        if !infl.isEmpty { return buildInflEntryFi(raw, norm: norm, infl: infl) }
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

    private func buildInflEntryFi(_ raw: String, norm: String, infl: [GrammarInflRow]) -> UniversalEntry {
        let best =
            infl.min(by: {
                ($0.pos == "verb" ? 0 : 1, $0.lemma.count) < ($1.pos == "verb" ? 0 : 1, $1.lemma.count)
            }) ?? infl[0]
        var lem = best.lemma
        var feats = best.features
        let pos = best.pos
        var baseRows = fiLex(FiGrammarRules.foldFi(lem)).filter { $0.pos == pos }
        if baseRows.isEmpty { baseRows = fiLex(FiGrammarRules.foldFi(lem)) }
        if baseRows.isEmpty {
            let hop = fiInfl(FiGrammarRules.foldFi(lem))
            if let firstHop = hop.first {
                lem = firstHop.lemma
                feats = "\(feats);\(firstHop.features)"
                let hopLex = fiLex(FiGrammarRules.foldFi(lem))
                baseRows = hopLex.filter { $0.pos == pos }
                if baseRows.isEmpty { baseRows = hopLex }
            }
        }
        let base = baseRows.first
        let fr = FiGrammarRules.humanFiFeats(feats)
        let short = base?.shortGloss ?? lem
        let morphLabel = fr.label.isEmpty ? short : "\(short) (\(fr.label))"
        let reading = (base != nil && FiGrammarRules.foldFi(base!.surf) == norm) ? base!.reading : ""
        return prim(
            surface: raw, lemma: lem, pos: pos, shortGloss: short,
            senses: base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [lem],
            cardIds: fr.cardIds, reading: reading, subpos: fr.label,
            morphemes: [MorphemePiece(form: raw, gloss: morphLabel, role: pos)],
            features: fr.features,
            meta: V2NotesConcepts(
                usageNotes: base?.usageNotes ?? "",
                extraConcepts: fr.features["case"] != nil ? ["fi:cases_15"] : []
            )
        )
    }

    private func splitCompoundFi(
        _ raw: String,
        norm: String,
        outerMorphs: [MorphemePiece],
        outerCids: [String],
        outerFeats: [String: String]
    ) -> UniversalEntry? {
        let chars = Array(norm)
        guard chars.count >= 7 else { return nil }
        for idx in stride(from: chars.count - 4, through: 3, by: -1) {
            let left = String(chars[0..<idx])
            let right = String(chars[idx...])
            guard let lb = fiLex(left).first(where: { Self.compLeftPos.contains($0.pos) }) else { continue }
            let rHit =
                lookupCoreFi(right, norm: right)
                ?? peelNominalFi(
                    right, norm: right, outerMorphs: outerMorphs, outerCids: outerCids, outerFeats: outerFeats
                )
            if let rHit, Self.compRightPos.contains(rHit.pos) {
                let compLem = left + rHit.lemma
                var morphs = [MorphemePiece(form: left, gloss: lb.shortGloss, role: lb.pos)] + rHit.morphemes
                if !outerMorphs.contains(where: { rHit.morphemes.contains($0) }) {
                    morphs.append(contentsOf: outerMorphs)
                }
                let rCids = rHit.cards.map(\.cardId)
                return prim(
                    surface: raw, lemma: compLem, pos: rHit.pos,
                    shortGloss: String("\(lb.shortGloss) + \(rHit.shortGloss)".prefix(24)),
                    senses: ["compound: \(lb.lemma) (\(lb.shortGloss)) + \(rHit.lemma) (\(rHit.shortGloss))"],
                    cardIds: rCids.isEmpty ? ["fi:pos:noun"] : rCids,
                    subpos: rHit.subpos.isEmpty ? "compound" : rHit.subpos,
                    morphemes: morphs,
                    features: rHit.features.isEmpty ? outerFeats : rHit.features,
                    meta: V2NotesConcepts(
                        extraNote: "Compound yhdyssana: \(lb.lemma) + \(rHit.lemma)",
                        extraConcepts: ["fi:vowel_harmony"]
                    )
                )
            }
        }
        return nil
    }

    private func analyzeColonAcronym(_ raw: String) -> UniversalEntry? {
        guard let splitIdx = raw.firstIndex(where: { $0 == ":" || $0 == "'" }),
            splitIdx > raw.startIndex, raw.index(after: splitIdx) < raw.endIndex
        else { return nil }
        let stem = String(raw[..<splitIdx])
        let suf = FiGrammarRules.foldFi(String(raw[raw.index(after: splitIdx)...]))
        let cs = FiGrammarRules.fiCaseSufs.first(where: { $0.suffix == suf })
        let cid = cs?.cardId ?? "fi:pos:noun"
        let cgl = cs?.gloss ?? "-\(suf)"
        return prim(
            surface: raw, lemma: stem, pos: "propn", shortGloss: stem,
            senses: ["\(stem) + -\(suf) (\(cgl))"], cardIds: [cid],
            subpos: cs?.code ?? "-\(suf)",
            morphemes: [
                MorphemePiece(form: stem, gloss: stem, role: "propn"),
                MorphemePiece(form: suf, gloss: cgl, role: "case")
            ],
            features: ["case": cs?.code ?? ""],
            meta: V2NotesConcepts(
                extraNote: "Colon-inflected acronym/name (\(stem) + -\(suf)).",
                extraConcepts: ["fi:cases_15", "fi:vowel_harmony"]
            )
        )
    }

    private func peelEncliticFi(_ raw: String, norm: String) -> UniversalEntry? {
        for rule in FiGrammarRules.fiEnclitics {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let baseN = String(norm.dropLast(rule.suffix.count))
            guard FiGrammarRules.vowelHarmonyOkFi(baseN, suf: rule.suffix) else { continue }
            let emorph = [MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "clitic")]
            let efeat = Self.qEnclitics.contains(rule.suffix) ? ["q": "yes"] : ["clitic": rule.suffix]
            guard
                let bhit = lookupCoreFi(baseN, norm: baseN)
                    ?? peelNominalFi(raw, norm: baseN, outerMorphs: emorph, outerCids: [rule.cardId], outerFeats: efeat)
                    ?? peelVerbFi(raw, norm: baseN, outerMorphs: emorph, outerCids: [rule.cardId], outerFeats: efeat)
            else { continue }
            let newMorphs = (bhit.morphemes.last?.form != rule.suffix) ? (bhit.morphemes + emorph) : bhit.morphemes
            var newCards = bhit.cards
            if let ecCard = helper.store.cards[rule.cardId], !newCards.contains(where: { $0.cardId == rule.cardId }) {
                newCards.append(ecCard)
            }
            var newFeats = bhit.features
            for (k, v) in efeat { newFeats[k] = v }
            let newConcepts = GrammarTextHelpers.collectConcepts(
                pos: bhit.pos, cards: newCards, concepts: helper.store.concepts,
                extra: ["fi:enclitics_possessive", "fi:vowel_harmony"]
            )
            return bhit.replacing(
                surface: raw, morphemes: newMorphs, features: newFeats, cards: newCards, conceptIds: newConcepts
            )
        }
        return nil
    }

    private func analyzeWord(_ raw: String) -> UniversalEntry? {
        let norm = FiGrammarRules.foldFi(raw)
        if let e = analyzeColonAcronym(raw) { return e }
        if let e = lookupCoreFi(raw, norm: norm) { return e }
        if let e = peelEncliticFi(raw, norm: norm) { return e }
        if let e = peelNominalFi(raw, norm: norm, outerMorphs: [], outerCids: [], outerFeats: [:]) { return e }
        if let e = peelVerbFi(raw, norm: norm, outerMorphs: [], outerCids: [], outerFeats: [:]) { return e }
        if norm.hasSuffix("sti") && norm.count >= 6 {
            let stem = String(norm.dropLast(3))
            for (candAdj, _) in FiGrammarRules.restoreGradationFi(stem) {
                guard let b = fiLex(candAdj).first(where: { $0.pos == "adj" }) else { continue }
                return prim(
                    surface: raw, lemma: norm, pos: "adv",
                    shortGloss: String("\(b.shortGloss) (-ly)".prefix(22)),
                    senses: ["manner adverb from \(b.lemma) + -sti"],
                    cardIds: ["fi:pos:conj_adv"], subpos: "-sti",
                    morphemes: [
                        MorphemePiece(form: stem, gloss: b.shortGloss, role: "adj"),
                        MorphemePiece(form: "sti", gloss: "-ly", role: "suffix")
                    ]
                )
            }
        }
        if let e = splitCompoundFi(raw, norm: norm, outerMorphs: [], outerCids: [], outerFeats: [:]) { return e }
        if raw.unicodeScalars.contains(where: { CharacterSet.decimalDigits.contains($0) }) {
            return prim(
                surface: raw, lemma: raw, pos: "num", shortGloss: raw,
                senses: ["number \(raw)"], cardIds: ["fi:pos:adj_num"], subpos: "digits"
            )
        }
        if raw.first?.isUppercase == true {
            return prim(
                surface: raw, lemma: raw, pos: "propn", shortGloss: raw,
                senses: ["proper noun (\(raw))"], cardIds: ["fi:pos:noun"], subpos: "name"
            )
        }
        return nil
    }
}
