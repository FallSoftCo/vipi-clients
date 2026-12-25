import Foundation

/// Offline Afrikaans (`af`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class AfGrammarAnalyzer: V2GrammarAnalyzing {
    private static let fallbackCards: [String: String] = [
        "prep": "af:prep:core", "conj": "af:conj:core", "conj_sub": "af:conj:core",
        "pron": "af:pron:core", "det": "af:det:articles", "adj": "af:pos:adj",
        "adv": "af:pos:adv", "part": "af:pos:adv", "intj": "af:pos:adv",
        "verb": "af:tense:PRS", "aux": "af:tense:PRS",
        "noun": "af:pos:noun", "propn": "af:pos:noun", "num": "af:pos:noun"
    ]
    private static let sySheNext: Set<String> = [
        "is", "het", "was", "sal", "kan", "wil", "moet",
        "kom", "gaan", "praat", "werk", "bel", "verstaan"
    ]
    private static let syHisPrev: Set<String> = ["in", "op", "met", "vir", "by", "van", "na"]
    private static let zeroConjWords: Set<String> = ["sal", "is", "het"]
    private static let closedSkipPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let inflPrefTags: [String] = ["PST", "V.PTCP", "PL", "DIM"]
    private static let dimSuffixes: [(String, [String])] = [
        ("tjie", ["", "e"]), ("pie", [""]), ("kie", ["", "ng"]),
        ("jie", ["", "d", "t"]), ("ie", ["", "e"])
    ]
    private static let asciiVowels: Set<Character> = Set("aeiou")
    private static let compoundLinks: [String] = ["", "s", "e"]
    private static let compoundLeftPos: Set<String> = ["noun", "verb", "adj"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func afLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func afInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 15)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: AfGrammarRules.tokenRegexAf) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: AfGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: AfGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: AfGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "af:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevN = wo > 0 ? AfGrammarRules.foldAf(rawPieces[wIdxs[wo - 1]].raw) : ""
                let nextN = wo + 1 < wIdxs.count ? AfGrammarRules.foldAf(rawPieces[wIdxs[wo + 1]].raw) : ""
                let norm = AfGrammarRules.foldAf(piece.raw)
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
                    analyzeWord(piece.raw, prevNorm: prevN, nextNorm: nextN)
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
        let rawJoined = AfGrammarRules.foldAf(V2GrammarPackHelper.collapseWhitespace(text))
            .replacingOccurrences(of: "'", with: "")
        let tokJoined = wordIdxs.map {
            AfGrammarRules.foldAf(tokens[$0].raw).replacingOccurrences(of: "'", with: "")
        }.joined(separator: " ")
        let paddedTok = " \(tokJoined) "
        let phrases = helper.store.phrases.compactMap { rule -> UniversalPhrase? in
            let pat = rule.patternNorm.replacingOccurrences(of: "'", with: "")
            guard rawJoined.contains(pat) || paddedTok.contains(" \(pat) ") else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId, displayForm: rule.displayForm,
                meaning: rule.meaning, explanation: rule.explanation
            )
        }
        let constructions = AfGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCardsAf(_ cards: [UniversalCard], pos: String) -> [UniversalCard] {
        if !cards.isEmpty { return cards }
        let cid = Self.fallbackCards[pos] ?? "af:pos:noun"
        return helper.store.cards[cid].map { [$0] } ?? []
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw,
                lemma: rm.stdEquiv,
                pos: "intj",
                shortGloss: String(rm.stdEquiv.prefix(18)),
                senses: [rm.note],
                cards: helper.cards("af:pos:adv"),
                subpos: vLow,
                features: ["register": vLow],
                meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
            )
        )
    }

    private func analyzeWord(_ raw: String, prevNorm: String, nextNorm: String) -> UniversalEntry? {
        let low = raw.precomposedStringWithCanonicalMapping.replacingOccurrences(of: "’", with: "'").lowercased()
        let norm = AfGrammarRules.foldAf(raw)

        if let spec = AfGrammarRules.afContrSplit[low] {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: spec.lemma, pos: "pron", shortGloss: spec.gloss,
                    senses: ["contraction of \(spec.expansion) (\(spec.gloss))"],
                    cards: helper.cards("af:pron:core", "af:tense:PRS"), subpos: "contr.",
                    morphemes: spec.morphemes, features: ["contr": "yes"],
                    meta: V2NotesConcepts(extraConcepts: ["af:v2_sa_register"])
                )
            )
        }

        if let spec = AfGrammarRules.closedExactAf[norm] {
            return buildClosedEntry(raw, norm: norm, prevNorm: prevNorm, nextNorm: nextNorm, spec: spec)
        }

        if AfGrammarRules.afIrregPastLemmas[low] != nil
            || (norm.hasPrefix("ge") && norm.count >= 5 && afLex(norm).isEmpty)
        {
            if let gp = tryGePastPtcp(raw, low: low, norm: norm) { return gp }
        }

        if let hit = lookupLexOrInfl(raw, norm: norm, prevNorm: prevNorm) { return hit }
        if let hit = tryGePastPtcp(raw, low: raw.precomposedStringWithCanonicalMapping.lowercased(), norm: norm) {
            return hit
        }
        if let hit = tryDiminutiveAf(raw, norm: norm) { return hit }
        if let hit = tryPluralOrAdjAf(raw, norm: norm) { return hit }
        if let hit = tryCompoundAf(raw, norm: norm) { return hit }

        if raw.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("af:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func buildClosedEntry(
        _ raw: String,
        norm: String,
        prevNorm: String,
        nextNorm: String,
        spec: AfGrammarRules.ClosedSpec
    ) -> UniversalEntry {
        var rp = spec.pos
        var rgl = spec.gloss
        if norm == "sy" && Self.sySheNext.contains(nextNorm) {
            rgl = "she"
        } else if norm == "sy" && Self.syHisPrev.contains(prevNorm) {
            rp = "det"
            rgl = "his"
        }
        let cards = enrichCardsAf(helper.cardsForIds(spec.cardIds), pos: rp)
        let unote = afLex(AfGrammarRules.foldAf(spec.lemma)).first?.usageNotes ?? ""
        let exC: [String] =
            AfGrammarRules.afNegOpeners.contains(norm)
            ? ["af:double_negation"]
            : (Self.zeroConjWords.contains(norm) ? ["af:zero_conjugation"] : [])
        let sub = spec.features["tense"] ?? spec.features["def"] ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: spec.lemma, pos: rp, shortGloss: rgl,
                senses: ["\(rgl) (\(spec.lemma))"], cards: cards, subpos: sub,
                features: spec.features,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    conceptPos: rp == "aux" ? "verb" : rp, extraConcepts: exC
                )
            )
        )
    }

    private func lookupLexOrInfl(_ raw: String, norm: String, prevNorm: String) -> UniversalEntry? {
        let lex = afLex(norm)
        let infl = afInfl(norm)
        let bestLex = lex.first
        let bestInfl = infl.first

        var useInfl = false
        if let bi = bestInfl {
            if bestLex == nil {
                useInfl = true
            } else if let bl = bestLex,
                AfGrammarRules.foldAf(bi.surf) != AfGrammarRules.foldAf(bi.lemma),
                !Self.closedSkipPos.contains(bl.pos),
                Self.inflPrefTags.contains(where: { bi.features.contains($0) })
            {
                useInfl = true
            }
        }

        if useInfl, let bi = bestInfl {
            let lemLex = afLex(AfGrammarRules.foldAf(bi.lemma))
            let base = lemLex.first(where: { $0.pos == bi.pos }) ?? lemLex.first
            let fr = AfGrammarRules.humanAfFeats(bi.features)
            let cards = enrichCardsAf(helper.cardsForIds(fr.cardIds), pos: bi.pos)
            let short = base?.shortGloss ?? bi.lemma
            let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [bi.lemma]
            let unote = base?.usageNotes ?? ""
            let morphs: [MorphemePiece]? =
                (bi.pos == "verb" && norm.hasPrefix("ge") && !AfGrammarRules.foldAf(bi.lemma).hasPrefix("ge"))
                ? [
                    MorphemePiece(form: String(raw.prefix(2)), gloss: "past ptcp.", role: "prefix"),
                    MorphemePiece(form: String(raw.dropFirst(2)), gloss: short, role: "verb")
                ] : nil
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: bi.lemma, pos: bi.pos, shortGloss: short,
                    senses: senses, cards: cards, subpos: fr.label,
                    morphemes: morphs, features: fr.features,
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
                )
            )
        }
        if let bl = bestLex {
            return buildLexEntry(raw, norm: norm, prevNorm: prevNorm, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func buildLexEntry(
        _ raw: String,
        norm: String,
        prevNorm: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        var fDict: [String: String] = [:]
        var fCards: [String] = []
        var subpos = row.subpos
        if let bi = bestInfl, bi.pos == row.pos {
            let fr = AfGrammarRules.humanAfFeats(bi.features)
            fDict = fr.features
            fCards = fr.cardIds
            subpos = fr.label
        }
        if row.pos == "verb" && AfGrammarRules.afInsepPrefixes.contains(where: { norm.hasPrefix($0) })
            && prevNorm == "het"
        {
            fDict["tense"] = "past"
            fCards.append("af:tense:PST")
        }
        let cards = enrichCardsAf(helper.cardsForIds(fCards), pos: row.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses), cards: cards,
                reading: row.reading, subpos: subpos, features: fDict,
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func tryGePastPtcp(_ raw: String, low: String, norm: String) -> UniversalEntry? {
        if let ir = AfGrammarRules.afIrregPastLemmas[low] {
            return buildIrregPastEntry(raw, low: low, lem: ir.lemma, gl: ir.gloss)
        }
        for pref in AfGrammarRules.afSepPrefixes {
            guard norm.hasPrefix(pref + "ge"), norm.count >= pref.count + 5 else { continue }
            let stem = String(norm.dropFirst(pref.count + 2))
            guard
                let b = afLex(pref + stem).first(where: { $0.pos == "verb" })
                    ?? afLex(stem).first(where: { $0.pos == "verb" })
            else { continue }
            let lem = b.lemma == stem ? (pref + stem) : b.lemma
            let chars = Array(raw)
            let pLen = min(pref.count, chars.count)
            let gEnd = min(pref.count + 2, chars.count)
            let morphs = [
                MorphemePiece(form: String(chars[0..<pLen]), gloss: pref, role: "prefix"),
                MorphemePiece(form: String(chars[pLen..<gEnd]), gloss: "past ptcp.", role: "prefix"),
                MorphemePiece(form: String(chars[gEnd...]), gloss: b.shortGloss, role: "verb")
            ]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: lem, pos: "verb", shortGloss: b.shortGloss,
                    senses: ["separable past participle of \(lem) (\(b.shortGloss))"],
                    cards: helper.cards("af:verb:sep", "af:tense:PST"), subpos: "sep. ptcp.",
                    morphemes: morphs, features: ["tense": "past", "form": "ptcp"],
                    meta: V2NotesConcepts(extraConcepts: ["af:het_ge_past"])
                )
            )
        }
        if norm.hasPrefix("ge") && norm.count >= 5,
            let b = afLex(String(norm.dropFirst(2))).first(where: { $0.pos == "verb" })
        {
            let morphs = [
                MorphemePiece(form: String(raw.prefix(2)), gloss: "past ptcp.", role: "prefix"),
                MorphemePiece(form: String(raw.dropFirst(2)), gloss: b.shortGloss, role: "verb")
            ]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: ["past participle of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards("af:tense:PST"), subpos: "past ptcp.",
                    morphemes: morphs, features: ["tense": "past", "form": "ptcp"],
                    meta: V2NotesConcepts(extraConcepts: ["af:het_ge_past"])
                )
            )
        }
        return nil
    }

    private func buildIrregPastEntry(_ raw: String, low: String, lem: String, gl: String) -> UniversalEntry {
        let morphs: [MorphemePiece]
        let cids: [String]
        if let pref = AfGrammarRules.afSepPrefixes.first(where: { low.hasPrefix($0 + "ge") }) {
            let chars = Array(raw)
            let pLen = min(pref.count, chars.count)
            let sStart = min(pref.count + 2, chars.count)
            morphs = [
                MorphemePiece(form: String(chars[0..<pLen]), gloss: pref, role: "prefix"),
                MorphemePiece(form: "ge-", gloss: "past ptcp.", role: "prefix"),
                MorphemePiece(form: String(chars[sStart...]), gloss: gl, role: "verb")
            ]
            cids = ["af:verb:sep", "af:tense:PST"]
        } else if low.hasPrefix("ge") {
            morphs = [
                MorphemePiece(form: String(raw.prefix(2)), gloss: "past ptcp.", role: "prefix"),
                MorphemePiece(form: String(raw.dropFirst(2)), gloss: gl, role: "verb")
            ]
            cids = ["af:tense:PST"]
        } else {
            morphs = [MorphemePiece(form: raw, gloss: gl, role: "verb")]
            cids = ["af:tense:PST_IRREG"]
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: lem, pos: "verb", shortGloss: String(gl.prefix(20)),
                senses: ["past participle of \(lem) (\(gl))"], cards: helper.cardsForIds(cids),
                subpos: "past ptcp.", morphemes: morphs,
                features: ["tense": "past", "form": "ptcp"],
                meta: V2NotesConcepts(extraConcepts: ["af:het_ge_past"])
            )
        )
    }

    private func tryDiminutiveAf(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 5 else { return nil }
        for (suf, adds) in Self.dimSuffixes {
            guard norm.hasSuffix(suf), norm.count > suf.count + 2 else { continue }
            let st = String(norm.dropLast(suf.count))
            var cands = adds.map { st + $0 }
            let stChars = Array(st)
            if stChars.count >= 3 && stChars[stChars.count - 1] == stChars[stChars.count - 2] {
                cands.append(String(stChars.dropLast()))
            }
            for c in cands {
                guard let b = afLex(c).first(where: { $0.pos == "noun" }) else { continue }
                let rawChars = Array(raw)
                let cut = max(0, rawChars.count - suf.count)
                let morphs = [
                    MorphemePiece(form: String(rawChars[0..<cut]), gloss: b.shortGloss, role: "noun"),
                    MorphemePiece(form: String(rawChars[cut...]), gloss: "dim.", role: "suffix")
                ]
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "noun",
                        shortGloss: String("little \(b.shortGloss)".prefix(20)),
                        senses: ["diminutive of \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards("af:morph:dim", "af:pos:noun"), subpos: "dim.",
                        morphemes: morphs, features: ["dim": "yes", "num": "sg"],
                        meta: V2NotesConcepts(extraConcepts: ["af:diminutives_compounds"])
                    )
                )
            }
        }
        return nil
    }

    private func tryPluralOrAdjAf(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4 else { return nil }
        if norm.hasSuffix("s"), let b = afLex(String(norm.dropLast())).first(where: { $0.pos == "noun" }) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "noun", shortGloss: b.shortGloss,
                    senses: ["plural of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards("af:noun:pl", "af:pos:noun"), subpos: "pl",
                    features: ["num": "pl"]
                )
            )
        }
        if norm.hasSuffix("e") {
            let st = String(norm.dropLast())
            var cands = [st]
            let sc = Array(st)
            if sc.count >= 3 && sc[sc.count - 1] == sc[sc.count - 2] { cands.append(String(sc.dropLast())) }
            if sc.count >= 3 && Self.asciiVowels.contains(sc[sc.count - 2]) {
                cands.append(String(sc.dropLast()) + String(sc[sc.count - 2]) + String(sc[sc.count - 1]))
            }
            for c in cands {
                guard let b = afLex(c).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
                if b.pos == "noun" {
                    return helper.buildEntry(
                        V2EntrySpec(
                            surface: raw, lemma: b.lemma, pos: "noun", shortGloss: b.shortGloss,
                            senses: ["plural of \(b.lemma) (\(b.shortGloss))"],
                            cards: helper.cards("af:noun:pl", "af:pos:noun"), subpos: "pl",
                            features: ["num": "pl"]
                        )
                    )
                }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "adj", shortGloss: b.shortGloss,
                        senses: ["attributive form of \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards("af:pos:adj"), subpos: "attr.", features: ["attr": "yes"]
                    )
                )
            }
        }
        return nil
    }

    private func tryCompoundAf(_ raw: String, norm: String) -> UniversalEntry? {
        let chars = Array(norm)
        guard chars.count >= 8, chars.count <= 48, !norm.contains("-") else { return nil }
        let rawChars = Array(raw)
        for split in 3..<(chars.count - 3) {
            let left = String(chars[0..<split])
            let right = String(chars[split...])
            for link in Self.compoundLinks {
                if !link.isEmpty && !right.hasPrefix(link) { continue }
                let rPart = String(right.dropFirst(link.count))
                if rPart.count < 3 { continue }
                guard let b1 = afLex(left).first(where: { Self.compoundLeftPos.contains($0.pos) }),
                    let b2 = afLex(rPart).first(where: { $0.pos == "noun" })
                else { continue }
                let s1 = min(split, rawChars.count)
                let s2 = min(split + link.count, rawChars.count)
                var morphs = [MorphemePiece(form: String(rawChars[0..<s1]), gloss: b1.shortGloss, role: b1.pos)]
                if !link.isEmpty { morphs.append(MorphemePiece(form: link, gloss: "linker", role: "part")) }
                morphs.append(MorphemePiece(form: String(rawChars[s2...]), gloss: b2.shortGloss, role: "noun"))
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: raw.lowercased(), pos: "noun",
                        shortGloss: String("\(b1.shortGloss) \(b2.shortGloss)".prefix(20)),
                        senses: ["compound: \(b1.lemma) (\(b1.shortGloss)) + \(b2.lemma) (\(b2.shortGloss))"],
                        cards: helper.cards("af:morph:compound", "af:pos:noun"), subpos: "compound",
                        morphemes: morphs, features: ["comp": "yes"],
                        meta: V2NotesConcepts(extraConcepts: ["af:diminutives_compounds"])
                    )
                )
            }
        }
        return nil
    }
}
