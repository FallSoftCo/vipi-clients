import Foundation

/// Offline Haitian Creole (`ht`) TMA-chain, postposed determiner allomorphy, and predicate-cleft
/// grammar analyzer backed by `vipi-grammar-db-2`.
final class HtGrammarAnalyzer: V2GrammarAnalyzing {
    private static let detAllomorphs: Set<String> = ["la", "a", "an", "lan"]
    private static let pronBeforeFutA: Set<String> = [
        "m", "w", "l", "n", "y", "mwen", "ou", "li", "nou", "yo"
    ]
    private static let prevBeforeAdvLa: Set<String> = ["te", "se", "t", "ap", "pa"]
    private static let allomorphNotes: [String: String] = [
        "la": "after oral consonant (liv la, kay la)",
        "a": "after oral vowel (kafe a, peyi a, sa a)",
        "an": "after nasal vowel (tan an, maten an, chen an)",
        "lan": "after nasal syllable (chanm lan)"
    ]
    private static let nominalPrevExact: Set<String> = [
        "sa", "isit", "kounye", "jodi", "lòt", "mwen", "m", "ou", "w", "li", "l", "nou", "n"
    ]
    private static let nonNominalPrev: Set<String> = [
        "pa", "p", "epi", "men", "ki", "èske", "se", "pou", "ak", "avèk", "sou", "anba"
    ]
    private static let nominalPrevPos: Set<String> = ["noun", "adj", "propn", "verb"]
    private static let notNasalDetPrev: Set<String> = [
        "anvan", "san", "men", "konbyen", "kouman", "kijan", "non", "yon"
    ]
    private static let nextNpStarters: Set<String> = [
        "yon", "tout", "chak", "lòt", "bèl", "bon", "gwo", "ti", "nouvo"
    ]
    private static let nextNotNp: Set<String> = [
        "la", "a", "an", "lan", "nan", "yo", "epi", "men", "ak", "avèk", "ki", "kote",
        "lè", "paske", "pou", "sou", "devan", "te", "ap", "pral", "ta", "pa"
    ]
    private static let yoDetPrevPron: Set<String> = ["mwen", "m", "ou", "w", "li", "l", "nou", "n", "sa"]
    private static let yoNotDetPrev: Set<String> = [
        "epi", "e", "men", "paske", "lè", "si", "ke", "pou", "ak", "avèk", "sou", "nan"
    ]
    private static let yoNotDetNext: Set<String> = ["ale", "vini", "t", "te", "ap", "pral", "ta", "pa"]
    private static let fbCardMap: [String: String] = [
        "verb": "ht:verb:bare_serial", "noun": "ht:pos:noun", "propn": "ht:pos:noun",
        "adj": "ht:pos:adj", "adv": "ht:pos:adv", "prep": "ht:prep:core",
        "conj": "ht:conj:core", "conj_sub": "ht:conj:core", "pron": "ht:pron:five",
        "det": "ht:det:yon_dem", "num": "ht:pos:noun", "intj": "ht:pos:adv"
    ]
    private static let productiveSufs = ["asyon", "isyon", "syon", "man"]
    private static let manNouns: Set<String> = ["presantiman", "santiman", "mouvman", "gouvènman"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func htLex(_ norm: String) -> [GrammarLexRow] {
        let rows = helper.queryLexWave7(norm, limit: 8, matchTheLetter: false)
        if !rows.isEmpty { return rows }
        let asc = HtGrammarRules.asciiFoldHt(norm)
        return asc != norm ? helper.queryLexSimple(asc, limit: 6) : []
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: HtGrammarRules.tokenRegexHt) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: HtGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: HtGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: HtGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "ht:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevNorm = wo > 0 ? HtGrammarRules.foldHt(rawPieces[wIdxs[wo - 1]].raw) : ""
                let nextNorm = wo + 1 < wIdxs.count ? HtGrammarRules.foldHt(rawPieces[wIdxs[wo + 1]].raw) : ""
                tokens.append(
                    resolveHtWordToken(piece, prevNorm: prevNorm, nextNorm: nextNorm, regFlags: &regFlags)
                )
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let ascJoined = wordIdxs.map { HtGrammarRules.asciiFoldHt(tokens[$0].raw) }.joined(separator: " ")
        let normChat = " \(ascJoined) "
            .replacingOccurrences(of: " sa k pase ", with: " sak pase ")
            .replacingOccurrences(of: " nap ", with: " n ap ")
            .replacingOccurrences(of: " mwen byen ", with: " mwen byen ")
            .trimmingCharacters(in: .whitespaces)
        let phrases = helper.matchPhrases(tokJoined: ascJoined, rawJoined: normChat)
        let constructions = HtGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveHtWordToken(
        _ piece: V2RawPiece, prevNorm: String, nextNorm: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = HtGrammarRules.foldHt(piece.raw)
        let asc = HtGrammarRules.asciiFoldHt(piece.raw)
        let rm = helper.store.registerMarkers[norm] ?? helper.store.registerMarkers[asc]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let prim =
            analyzeWord(piece.raw, prevNorm: prevNorm, nextNorm: nextNorm)
            ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func buildHtEntry(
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
        let mappedPos: String
        if pos == "aux" {
            mappedPos = "verb"
        } else if pos == "part_neg" {
            mappedPos = "part"
        } else {
            mappedPos = pos
        }
        let effMeta = V2NotesConcepts(
            usageNotes: meta.usageNotes, extraNote: meta.extraNote, registerTag: meta.registerTag,
            conceptPos: meta.conceptPos ?? mappedPos, extraConcepts: meta.extraConcepts
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss,
                senses: senses, cards: cards, reading: "", subpos: subpos,
                morphemes: morphemes, features: features, paradigm: [:], meta: effMeta
            )
        )
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let stdFirst = rm.stdEquiv.components(separatedBy: " / ").first ?? rm.stdEquiv
        return buildHtEntry(
            surface: raw, lemma: stdFirst, pos: "intj", shortGloss: String(rm.stdEquiv.prefix(18)),
            senses: [rm.note], cards: helper.cards("ht:pos:adv"), subpos: vLow,
            features: ["register": vLow], meta: V2NotesConcepts(extraNote: rm.note)
        )
    }

    private func looksNominalPrev(_ prevNorm: String) -> Bool {
        guard !prevNorm.isEmpty else { return false }
        if Self.nominalPrevExact.contains(prevNorm) { return true }
        if HtGrammarRules.htTmaMarkers[prevNorm] != nil || Self.nonNominalPrev.contains(prevNorm) {
            return false
        }
        guard let first = htLex(prevNorm).first else { return false }
        return Self.nominalPrevPos.contains(first.pos)
    }

    private func analyzeWord(_ raw: String, prevNorm: String, nextNorm: String) -> UniversalEntry? {
        let norm = HtGrammarRules.foldHt(raw)
        let asc = HtGrammarRules.asciiFoldHt(raw)
        if let spec = HtGrammarRules.htFusedChat[norm] { return buildFusedEntry(raw, spec: spec) }
        if Self.detAllomorphs.contains(norm) {
            return analyzePostposedDetHt(raw, norm: norm, prevNorm: prevNorm, nextNorm: nextNorm)
        }
        if norm == "nan" { return analyzeNanHt(raw, prevNorm: prevNorm, nextNorm: nextNorm) }
        if norm == "yo" { return analyzeYoHt(raw, prevNorm: prevNorm, nextNorm: nextNorm) }
        if let spec = HtGrammarRules.htTmaMarkers[norm] { return buildTmaEntry(raw, spec: spec) }
        if let spec = HtGrammarRules.htPronouns[norm] { return buildPronEntry(raw, spec: spec) }
        if let spec = HtGrammarRules.closedExactHt[norm] ?? HtGrammarRules.closedExactHt[asc] {
            return buildClosedEntry(raw, spec: spec)
        }
        if let b = htLex(norm).first {
            let cid = Self.fbCardMap[b.pos] ?? "ht:pos:noun"
            return buildHtEntry(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses), cards: helper.cards(cid),
                subpos: b.subpos,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.preferredNote)
            )
        }
        return analyzeFallbackHt(raw, norm: norm)
    }

    private func buildFusedEntry(_ raw: String, spec: HtGrammarRules.FusedSpec) -> UniversalEntry {
        let partsStr = spec.morphemes.map(\.form).joined(separator: " + ")
        return buildHtEntry(
            surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: String(spec.gloss.prefix(18)),
            senses: [spec.gloss], cards: helper.cardsForIds(spec.cardIds), subpos: "contracted TMA",
            morphemes: spec.morphemes, features: spec.features,
            meta: V2NotesConcepts(
                extraNote: "Contracted Haitian Creole spoken/chat form (\(partsStr)).",
                extraConcepts: ["ht:tma_preverbal_chains"]
            )
        )
    }

    private func analyzePostposedDetHt(
        _ raw: String, norm: String, prevNorm: String, nextNorm: String
    ) -> UniversalEntry {
        if norm == "a" && Self.pronBeforeFutA.contains(prevNorm) && !nextNorm.isEmpty {
            if htLex(nextNorm).first?.pos == "verb" {
                return buildHtEntry(
                    surface: raw, lemma: "va", pos: "aux", shortGloss: "will (fut. a/va)",
                    senses: ["future TMA particle a (from va)"], cards: helper.cards("ht:tma:ap"),
                    subpos: "FUT", features: ["tma": "va", "tense": "fut"],
                    meta: V2NotesConcepts(extraConcepts: ["ht:tma_preverbal_chains"])
                )
            }
        }
        if norm == "la" && Self.prevBeforeAdvLa.contains(prevNorm) {
            return buildHtEntry(
                surface: raw, lemma: "la", pos: "adv", shortGloss: "there / here",
                senses: ["locative adverb la"], cards: helper.cards("ht:pos:adv"), subpos: "loc."
            )
        }
        let note = Self.allomorphNotes[norm] ?? ""
        let unote = htLex("la").first?.usageNotes ?? ""
        return buildHtEntry(
            surface: raw, lemma: "la", pos: "det", shortGloss: "the (\(norm))",
            senses: ["postposed definite determiner \(norm) — \(note)"],
            cards: helper.cards("ht:det:postposed_sg"), subpos: "def.sg (\(norm))",
            features: ["def": "def", "num": "sg", "allomorph": norm],
            meta: V2NotesConcepts(
                usageNotes: unote,
                extraNote: "Haitian postposed definite article allomorph “\(norm)” (\(note)).",
                extraConcepts: ["ht:postposed_det_allomorphy", "core:definite"]
            )
        )
    }

    private func analyzeNanHt(_ raw: String, prevNorm: String, nextNorm: String) -> UniversalEntry {
        let nasalEnd =
            V2GrammarPackHelper.scalarHasSuffix(prevNorm, "m")
            || V2GrammarPackHelper.scalarHasSuffix(prevNorm, "n")
            || V2GrammarPackHelper.scalarHasSuffix(prevNorm, "ng")
        let prevIsNasalNom =
            nasalEnd && !Self.notNasalDetPrev.contains(prevNorm) && looksNominalPrev(prevNorm)
        let nextStartsNp =
            Self.nextNpStarters.contains(nextNorm)
            || (!nextNorm.isEmpty && !Self.nextNotNp.contains(nextNorm)
                && htLex(nextNorm).contains(where: { $0.pos == "noun" || $0.pos == "propn" }))
        let unote = htLex("nan").first?.usageNotes ?? ""
        if prevIsNasalNom && !nextStartsNp {
            return buildHtEntry(
                surface: raw, lemma: "la", pos: "det", shortGloss: "the (nasal nan!)",
                senses: ["postposed definite determiner nan (after nasal consonant m/n/ng!)"],
                cards: helper.cards("ht:det:postposed_sg"), subpos: "def.sg (nan)",
                features: ["def": "def", "num": "sg", "allomorph": "nan"],
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote:
                        "Postposed definite article allomorph “nan” assimilated to nasal consonant at end of “\(prevNorm)”!",
                    extraConcepts: ["ht:postposed_det_allomorphy", "core:definite"]
                )
            )
        }
        return buildHtEntry(
            surface: raw, lemma: "nan", pos: "prep", shortGloss: "in / at / to / from",
            senses: ["versatile preposition nan (in, into, at, from)"], cards: helper.cards("ht:prep:core"),
            subpos: "prep.", meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
        )
    }

    private func analyzeYoHt(_ raw: String, prevNorm: String, nextNorm: String) -> UniversalEntry {
        let unote = htLex("yo").first?.usageNotes ?? ""
        let isDet =
            Self.yoDetPrevPron.contains(prevNorm)
            || (!prevNorm.isEmpty && !Self.yoNotDetPrev.contains(prevNorm)
                && htLex(prevNorm).contains(where: { $0.pos == "noun" || $0.pos == "adj" })
                && !Self.yoNotDetNext.contains(nextNorm))
        if isDet {
            return buildHtEntry(
                surface: raw, lemma: "yo", pos: "det", shortGloss: "the (plural yo!)",
                senses: ["postposed definite plural determiner yo"], cards: helper.cards("ht:det:plural_yo"),
                subpos: "def.pl (yo)", features: ["def": "def", "num": "pl"],
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote: "Postposed plural definite determiner “yo” marks both ‘the’ and plural!",
                    extraConcepts: ["ht:postposed_det_allomorphy", "core:plural", "core:definite"]
                )
            )
        }
        return buildHtEntry(
            surface: raw, lemma: "yo", pos: "pron", shortGloss: "they / them / their",
            senses: ["3rd-person plural pronoun yo"], cards: helper.cards("ht:pron:five"),
            subpos: "3pl", features: ["per": "3", "num": "pl"],
            meta: V2NotesConcepts(usageNotes: unote, extraConcepts: ["ht:pronoun_clitics_poss"])
        )
    }

    private func buildTmaEntry(_ raw: String, spec: HtGrammarRules.TmaSpec) -> UniversalEntry {
        let unote = htLex(spec.lemma).first?.usageNotes ?? ""
        return buildHtEntry(
            surface: raw, lemma: spec.lemma, pos: "aux", shortGloss: String(spec.label.prefix(18)),
            senses: ["Haitian Creole preverbal TMA particle (\(spec.label))"],
            cards: helper.cards(spec.cardId), subpos: spec.label, features: spec.features,
            meta: V2NotesConcepts(usageNotes: unote, extraConcepts: ["ht:tma_preverbal_chains"])
        )
    }

    private func buildPronEntry(_ raw: String, spec: HtGrammarRules.PronSpec) -> UniversalEntry {
        let unote = htLex(spec.lemma).first?.usageNotes ?? ""
        return buildHtEntry(
            surface: raw, lemma: spec.lemma, pos: "pron", shortGloss: String(spec.gloss.prefix(18)),
            senses: [spec.gloss], cards: helper.cards("ht:pron:five"),
            subpos: !(spec.features["clitic"] ?? "").isEmpty ? "clitic" : "pron.",
            features: spec.features,
            meta: V2NotesConcepts(usageNotes: unote, extraConcepts: ["ht:pronoun_clitics_poss"])
        )
    }

    private func buildClosedEntry(_ raw: String, spec: HtGrammarRules.ClosedSpec) -> UniversalEntry {
        let unote = htLex(HtGrammarRules.foldHt(spec.lemma)).first?.usageNotes ?? ""
        return buildHtEntry(
            surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss, senses: [spec.gloss],
            cards: helper.cardsForIds(spec.cardIds), subpos: spec.features["copula"] ?? "",
            features: spec.features, meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
        )
    }

    private func analyzeFallbackHt(_ raw: String, norm: String) -> UniversalEntry? {
        if norm.unicodeScalars.count >= 6
            && Self.productiveSufs.contains(where: { V2GrammarPackHelper.scalarHasSuffix(norm, $0) })
        {
            let isNoun = V2GrammarPackHelper.scalarHasSuffix(norm, "syon") || Self.manNouns.contains(norm)
            let pOut = isNoun ? "noun" : "adv"
            let cid = isNoun ? "ht:pos:noun" : "ht:pos:adv"
            return buildHtEntry(
                surface: raw, lemma: norm, pos: pOut, shortGloss: String(norm.prefix(18)),
                senses: ["Haitian Creole \(pOut) (\(norm))"], cards: helper.cards(cid)
            )
        }
        if raw.first?.isUppercase == true {
            return buildHtEntry(
                surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                senses: ["proper noun (\(raw))"], cards: helper.cards("ht:pos:noun"), subpos: "name"
            )
        }
        return nil
    }
}
