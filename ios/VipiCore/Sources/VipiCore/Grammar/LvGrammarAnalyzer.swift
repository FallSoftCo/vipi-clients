import Foundation

/// Offline Latvian (`lv`) 7-case, macron/palatalization, `jā-` debitive, `-ties` reflexive, and
/// `ne-/nav` grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class LvGrammarAnalyzer: V2GrammarAnalyzing {
    private static let posFallbackCards: [String: String] = [
        "noun": "lv:c:nom_voc", "propn": "lv:c:nom_voc", "adj": "lv:pos:adj_def",
        "num": "lv:pos:adj_def", "verb": "lv:v:pres_past_fut", "aux": "lv:v:pres_past_fut",
        "pron": "lv:pos:pron_det", "det": "lv:pos:pron_det", "prep": "lv:pos:prep",
        "conj": "lv:pos:conj_q_adv", "conj_sub": "lv:pos:conj_q_adv", "adv": "lv:pos:conj_q_adv",
        "part": "lv:pos:conj_q_adv", "intj": "lv:pos:conj_q_adv"
    ]
    private static let bareInfEndings: [String] = ["t", "ēt", "īt", "āt", "ot"]
    private static let negablePos: Set<String> = ["verb", "aux", "adj", "adv"]
    private static let quotCondMoods: Set<String> = ["quot", "cond"]
    private static let superlativeAdjEnds: [String] = ["s", "š", "a"]
    private static let nominalPos: Set<String> = ["noun", "propn", "adj", "pron", "num"]
    private static let advAdjEnds: [String] = ["s", "š"]
    private static let macrons: Set<Character> = Set("āēīū")

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func lvLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave5(norm)
    }

    private func lvInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 14)
    }

    private func replaceFirst(_ text: String, of target: String, with replacement: String) -> String {
        guard let range = text.range(of: target) else { return text }
        return text.replacingCharacters(in: range, with: replacement)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: LvGrammarRules.tokenRegexLv) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: LvGrammarRules.punctRegex) {
                kind = "punct"
            } else if v.first?.isNumber == true && !v.contains(where: \.isLetter) {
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
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "lv:pos:adj_def"))
            default:
                let norm = LvGrammarRules.foldLv(piece.raw)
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

        let folded = LvGrammarRules.foldLv(text)
        let phrases = helper.store.phrases.compactMap { rule -> UniversalPhrase? in
            guard !rule.patternNorm.isEmpty && folded.contains(rule.patternNorm) else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId, displayForm: rule.displayForm,
                meaning: rule.meaning, explanation: rule.explanation
            )
        }
        let wToks = tokens.filter { $0.kind == "word" && $0.primary != nil }
        let constructions = LvGrammarRules.detectConstructions(wToks)
        let regStatus = regFlags.isEmpty ? "standard" : "chat_slang_detected"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCards(_ cards: [UniversalCard], pos: String) -> [UniversalCard] {
        if !cards.isEmpty { return cards }
        let cid = Self.posFallbackCards[pos] ?? "lv:c:nom_voc"
        if let card = helper.store.cards[cid] { return [card] }
        if let first = helper.store.cards.values.first { return [first] }
        return []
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
        let filtered = Array(senses.filter { !$0.isEmpty }.prefix(3))
        let cleanSenses = filtered.isEmpty ? [shortGloss] : filtered
        let cards = enrichCards(helper.cardsForIds(cardIds), pos: pos)
        let paradigm = (pos == "verb" || pos == "aux") ? ["dict": lemma] : [:]
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss, senses: cleanSenses,
                cards: cards, reading: reading, subpos: subpos, morphemes: morphemes,
                features: features, paradigm: paradigm,
                meta: V2NotesConcepts(
                    usageNotes: meta.usageNotes,
                    extraNote: meta.extraNote.isEmpty ? meta.usageNotes : meta.extraNote,
                    registerTag: meta.registerTag,
                    conceptPos: meta.conceptPos,
                    extraConcepts: meta.extraConcepts
                )
            )
        )
    }

    private func lookupCoreLv(_ raw: String, norm: String) -> UniversalEntry? {
        if let cl = LvGrammarRules.closedLv[norm] {
            let unLemma = helper.firstUsageNote(lvLex(cl.lemma))
            let un = unLemma.isEmpty ? helper.firstUsageNote(lvLex(norm)) : unLemma
            var fd: [String: String] = [:]
            if LvGrammarRules.negClosed.contains(norm) { fd["neg"] = "yes" }
            if norm == "jābūt" { fd["mood"] = "deb" }
            if LvGrammarRules.quotClosed.contains(norm) { fd["mood"] = "quot" }
            return prim(
                surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.gloss,
                senses: [cl.gloss], cardIds: [cl.cardId], features: fd,
                meta: V2NotesConcepts(usageNotes: un)
            )
        }
        let lex = lvLex(norm)
        let infl = lvInfl(norm)
        if let b = lex.first, infl.isEmpty || b.freqRank <= 12_000 {
            let cids = (b.pos == "verb" && norm.hasSuffix("ties")) ? ["lv:v:refl_neg"] : []
            return prim(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: cids,
                reading: b.reading, subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        if !infl.isEmpty { return buildInflEntry(raw, norm: norm, infl: infl) }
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

    private func buildInflEntry(_ raw: String, norm: String, infl: [GrammarInflRow]) -> UniversalEntry {
        let best =
            infl.min { a, b in
                (a.pos == "verb" ? 0 : 1, a.lemma.count) < (b.pos == "verb" ? 0 : 1, b.lemma.count)
            } ?? infl[0]
        let lemRows = lvLex(LvGrammarRules.foldLv(best.lemma))
        let base = lemRows.first(where: { $0.pos == best.pos }) ?? lemRows.first
        let fr = LvGrammarRules.humanLvFeats(best.features)
        var fd = fr.features
        var fcids = fr.cardIds
        if best.pos == "verb" && best.lemma.hasSuffix("ties") {
            fd["refl"] = "yes"
            fcids.append("lv:v:refl_neg")
        }
        let short = base?.shortGloss ?? best.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [best.lemma]
        let reading = (base != nil && LvGrammarRules.foldLv(base!.surf) == norm) ? base!.reading : ""
        let morphGloss = fr.label.isEmpty ? short : "\(short) (\(fr.label))"
        return prim(
            surface: raw, lemma: best.lemma, pos: best.pos, shortGloss: short, senses: senses,
            cardIds: fcids, reading: reading, subpos: fr.label,
            morphemes: [MorphemePiece(form: raw, gloss: morphGloss, role: best.pos)],
            features: fd,
            meta: V2NotesConcepts(
                usageNotes: base?.usageNotes ?? "",
                extraConcepts: fd["case"] != nil ? ["lv:cases_7"] : []
            )
        )
    }

    private func tryBare3rdVerbLv(_ st: String) -> UniversalEntry? {
        var cands = [st]
        if st.contains("ē") { cands.append(replaceFirst(st, of: "ē", with: "i")) }
        if st.contains("ie") { cands.append(replaceFirst(st, of: "ie", with: "i")) }
        for sc in cands {
            for infE in Self.bareInfEndings {
                let probe = (sc.hasSuffix("a") && infE != "āt") ? (String(sc.dropLast()) + infE) : (sc + infE)
                guard let b = lvLex(probe).first(where: { $0.pos == "verb" || $0.pos == "aux" }) else { continue }
                return prim(
                    surface: st, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: ["lv:v:pres_past_fut"],
                    meta: V2NotesConcepts(usageNotes: b.usageNotes)
                )
            }
        }
        return nil
    }

    private func matchBare3rdOrPrefixedVerbLv(_ vform: String) -> UniversalEntry? {
        if let direct = tryBare3rdVerbLv(vform) { return direct }
        for pfx in LvGrammarRules.verbalPrefixes {
            guard vform.hasPrefix(pfx), vform.count - pfx.count >= 3 else { continue }
            let rest = String(vform.dropFirst(pfx.count))
            guard
                let bhit = lookupCoreLv(rest, norm: rest)
                    ?? peelVerbLv(rest, norm: rest)
                    ?? tryBare3rdVerbLv(rest),
                bhit.pos == "verb" || bhit.pos == "aux", !bhit.lemma.hasPrefix(pfx)
            else { continue }
            let fullLem = pfx + bhit.lemma
            let flRows = lvLex(LvGrammarRules.foldLv(fullLem))
            let short = flRows.first?.shortGloss ?? bhit.shortGloss
            let senses = flRows.first.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? bhit.senses
            return prim(
                surface: vform, lemma: fullLem, pos: "verb", shortGloss: short, senses: senses,
                cardIds: bhit.cards.map(\.cardId), subpos: bhit.subpos,
                morphemes: [MorphemePiece(form: pfx, gloss: "pfv. prefix", role: "prefix")] + bhit.morphemes,
                features: bhit.features,
                meta: V2NotesConcepts(extraNote: "Prefixed verb \(pfx)- + \(bhit.lemma) → \(fullLem).")
            )
        }
        return nil
    }

    private func peelDebitiveAndNegLv(_ raw: String, norm: String) -> UniversalEntry? {
        if norm.hasPrefix("jā") && norm.count >= 5 && norm != "jā" {
            let v3 = String(norm.dropFirst(2))
            if let bhit = lookupCoreLv(v3, norm: v3)
                ?? peelVerbLv(v3, norm: v3)
                ?? matchBare3rdOrPrefixedVerbLv(v3),
                bhit.pos == "verb" || bhit.pos == "aux"
            {
                return prim(
                    surface: raw, lemma: bhit.lemma, pos: bhit.pos,
                    shortGloss: String("must \(bhit.shortGloss)".prefix(22)),
                    senses: bhit.senses, cardIds: ["lv:v:debitive"], subpos: "debitive (jā-)",
                    morphemes: [
                        MorphemePiece(form: "jā", gloss: "must (debitive)", role: "prefix"),
                        MorphemePiece(form: v3, gloss: bhit.shortGloss, role: "verb")
                    ],
                    features: ["mood": "deb"],
                    meta: V2NotesConcepts(
                        extraNote:
                            "Latvian debitive mood: jā- + 3rd-person (\(bhit.lemma))"
                            + " — experiencer takes DATIVE, object takes NOMINATIVE!",
                        extraConcepts: ["lv:debitive_ja"]
                    )
                )
            }
        }
        if norm.hasPrefix("ne") && norm.count >= 5 {
            let rest = String(norm.dropFirst(2))
            if let bhit = lookupCoreLv(rest, norm: rest)
                ?? peelVerbLv(rest, norm: rest)
                ?? peelNominalLv(rest, norm: rest),
                Self.negablePos.contains(bhit.pos)
            {
                let cids = ["lv:v:refl_neg"] + bhit.cards.map(\.cardId)
                var feats = bhit.features
                feats["neg"] = "yes"
                return prim(
                    surface: raw, lemma: bhit.lemma, pos: bhit.pos,
                    shortGloss: String("not \(bhit.shortGloss)".prefix(22)),
                    senses: bhit.senses, cardIds: cids,
                    subpos: "neg \(bhit.subpos)".trimmingCharacters(in: .whitespaces),
                    morphemes: [MorphemePiece(form: "ne", gloss: "not", role: "prefix")] + bhit.morphemes,
                    features: feats,
                    meta: V2NotesConcepts(
                        extraNote: "Attached ne- negation on \(bhit.lemma).",
                        extraConcepts: ["lv:reflexive_ies", "core:negation"]
                    )
                )
            }
        }
        return nil
    }

    private func peelVerbLv(_ raw: String, norm: String) -> UniversalEntry? {
        for rule in LvGrammarRules.verbEndings {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            let stCands = buildVerbStemCandidates(st)
            for sc in stCands {
                for rEnd in rule.restores {
                    guard let (b, lemFinal) = resolveVerbStem(sc, rEnd: rEnd) else { continue }
                    let extraC: [String]
                    if let mood = rule.features["mood"], Self.quotCondMoods.contains(mood) {
                        extraC = ["lv:relative_mood_participles"]
                    } else if rule.features["refl"] != nil {
                        extraC = ["lv:reflexive_ies"]
                    } else {
                        extraC = []
                    }
                    return prim(
                        surface: raw, lemma: lemFinal, pos: b.pos, shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [rule.cardId],
                        reading: b.reading, subpos: rule.gloss,
                        morphemes: [
                            MorphemePiece(form: st, gloss: b.shortGloss, role: "stem"),
                            MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "suffix")
                        ],
                        features: rule.features,
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes, extraNote: "\(lemFinal) (\(rule.gloss))",
                            extraConcepts: extraC
                        )
                    )
                }
            }
        }
        return nil
    }

    private func buildVerbStemCandidates(_ st: String) -> [String] {
        var out = [st]
        for (pal, baseC) in LvGrammarRules.unpalatalize where st.hasSuffix(pal) {
            out.append(String(st.dropLast(pal.count)) + baseC)
        }
        if st.contains("ie") { out.append(replaceFirst(st, of: "ie", with: "i")) }
        if st.contains("ē") { out.append(replaceFirst(st, of: "ē", with: "i")) }
        return out
    }

    private func resolveVerbStem(_ sc: String, rEnd: String) -> (GrammarLexRow, String)? {
        if let direct = lvLex(sc + rEnd).first(where: { $0.pos == "verb" || $0.pos == "aux" }) {
            return (direct, direct.lemma)
        }
        if rEnd.hasSuffix("ties") {
            let baseT = sc + String(rEnd.dropLast(3))
            if let b = lvLex(baseT).first(where: { $0.pos == "verb" || $0.pos == "aux" }) {
                let lemFinal = b.lemma.hasSuffix("t") ? (b.lemma + "ies") : b.lemma
                return (b, lemFinal)
            }
        }
        return nil
    }

    private func peelNominalLv(_ raw: String, norm: String) -> UniversalEntry? {
        if norm.hasPrefix("vis"), norm.count >= 7, let akRange = norm.range(of: "āk") {
            let afterVis = norm.index(norm.startIndex, offsetBy: 3)
            if afterVis <= akRange.lowerBound {
                let adjSt = String(norm[afterVis..<akRange.lowerBound])
                for ae in Self.superlativeAdjEnds {
                    guard let b = lvLex(adjSt + ae).first(where: { $0.pos == "adj" }) else { continue }
                    return prim(
                        surface: raw, lemma: b.lemma, pos: "adj",
                        shortGloss: String("most \(b.shortGloss)".prefix(22)),
                        senses: V2GrammarPackHelper.splitSenses(b.senses),
                        cardIds: ["lv:pos:adj_def"], subpos: "superlative", features: ["def": "yes"]
                    )
                }
            }
        }
        for rule in LvGrammarRules.nounEndings {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            var stCands = [st]
            for (pal, baseC) in LvGrammarRules.unpalatalize where st.hasSuffix(pal) {
                stCands.append(String(st.dropLast(pal.count)) + baseC)
            }
            for sc in stCands {
                let isPal = sc != st
                for rEnd in rule.restores {
                    guard let b = lvLex(sc + rEnd).first(where: { Self.nominalPos.contains($0.pos) }) else {
                        continue
                    }
                    let hasMacron = rule.suffix.contains(where: { Self.macrons.contains($0) })
                    let exc =
                        (isPal || hasMacron)
                        ? ["lv:cases_7", "lv:macrons_palatalization"] : ["lv:cases_7"]
                    var feats: [String: String] = [
                        "case": V2GrammarPackHelper.beforeFirst("_", in: rule.caseCode)
                    ]
                    if rule.caseCode.contains("def") { feats["def"] = "yes" }
                    let palNote = isPal ? " · palatalized" : ""
                    return prim(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [rule.cardId],
                        reading: b.reading, subpos: rule.caseCode,
                        morphemes: [
                            MorphemePiece(form: st, gloss: b.shortGloss, role: b.pos),
                            MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "case")
                        ],
                        features: feats,
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes,
                            extraNote: "\(b.lemma) + -\(rule.suffix) (\(rule.gloss))\(palNote)",
                            extraConcepts: exc
                        )
                    )
                }
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String) -> UniversalEntry? {
        let norm = LvGrammarRules.foldLv(raw)
        if let hit = lookupCoreLv(raw, norm: norm) { return hit }
        if let dhit = peelDebitiveAndNegLv(raw, norm: norm) { return dhit }
        if let nhit = peelNominalLv(raw, norm: norm) { return nhit }
        if let vhit = peelVerbLv(raw, norm: norm) ?? matchBare3rdOrPrefixedVerbLv(norm) {
            return vhit.replacing(surface: raw)
        }
        if norm.hasSuffix("i") && norm.count >= 5 {
            let base = String(norm.dropLast())
            for ae in Self.advAdjEnds {
                guard let b = lvLex(base + ae).first(where: { $0.pos == "adj" }) else { continue }
                return prim(
                    surface: raw, lemma: norm, pos: "adv",
                    shortGloss: String("\(b.shortGloss) (-ly)".prefix(22)),
                    senses: ["adverb from \(b.lemma)"], cardIds: ["lv:pos:conj_q_adv"], subpos: "-i"
                )
            }
        }
        if raw.contains(where: \.isNumber) {
            return prim(
                surface: raw, lemma: raw, pos: "num", shortGloss: raw,
                senses: ["number \(raw)"], cardIds: ["lv:pos:adj_def"], subpos: "digits"
            )
        }
        if raw.first?.isUppercase == true {
            return prim(
                surface: raw, lemma: raw, pos: "propn", shortGloss: raw,
                senses: ["proper noun (\(raw))"], cardIds: ["lv:c:nom_voc"], subpos: "name"
            )
        }
        return nil
    }
}
