import Foundation

/// Offline Uyghur (`ug`, RTL) Perso-Arabic + ULY romanization, vowel raising (`a/e → i`), & 6-case
/// Turkic grammar analyzer backed by `vipi-grammar-db-2`.
final class UgGrammarAnalyzer: V2GrammarAnalyzing {
    private struct PeeledSlot: Sendable {
        let suf: String
        let gloss: String
        let code: String
        let cardId: String
    }

    private struct BestNominal: Sendable {
        let score: Int
        let row: GrammarLexRow
        let isRaised: Bool
        let peeledRev: [PeeledSlot]
    }

    private static let fallbackCards: [String: String] = [
        "noun": "ug:pos:noun_adj_adv", "propn": "ug:pos:noun_adj_adv", "adj": "ug:pos:noun_adj_adv",
        "adv": "ug:pos:noun_adj_adv", "verb": "ug:tense:PRES_FUT", "aux": "ug:tense:EVID",
        "pron": "ug:pron:politeness", "det": "ug:pos:noun_adj_adv", "prep": "ug:postp:core",
        "conj": "ug:conj:core", "conj_sub": "ug:conj:core", "part": "ug:part:q_mu_chu",
        "num": "ug:pos:noun_adj_adv", "intj": "ug:script:kona_uly"
    ]
    private static let backInfs = ["ماق", "مەك"]
    private static let frontInfs = ["مەك", "ماق"]
    private static let nominalPos: Set<String> = ["noun", "adj", "propn", "pron", "num", "adv"]
    private static let caseCodes: Set<String> = ["gen", "acc", "dat", "loc", "abl", "loc_rel"]
    private static let verbFirstSufs = [
        "ۋاتىمەن", "ۋاتىسىز", "ۋاتىدۇ", "پتۇ", "ايلى", "ەيلى",
        "الايمەن", "الايمىز", "ەلەيمەن", "ەلەيمىز",
        "ىپ", "ۇپ", "ۈپ", "دۇم", "دۈم", "دۇق", "دۈك", "مىدى"
    ]
    private static let inflCaseTags: [(String, String, String)] = [
        ("ACC", "acc", "ug:case:ACC"), ("GEN", "gen", "ug:case:GEN"), ("DAT", "dat", "ug:case:DAT"),
        ("LOC", "loc", "ug:case:LOC"), ("ABL", "abl", "ug:case:ABL")
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: true)
    }

    private func ugLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave6(norm, closedFreqCap: 0)
    }

    private func ugInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: UgGrammarRules.tokenRegexUg) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: UgGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: UgGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: UgGrammarRules.ugCharRegex) {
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
                tokens.append(buildUgNumberToken(piece))
            default:
                tokens.append(resolveUgWordToken(piece, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { UgGrammarRules.foldUg(tokens[$0].raw) }.joined(separator: " ")
        let rawJoined = UgGrammarRules.foldUg(V2GrammarPackHelper.collapseWhitespace(text))
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = UgGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func buildUgNumberToken(_ piece: V2RawPiece) -> UniversalToken {
        let entry = buildUgEntry(
            surface: piece.raw, lemma: piece.raw, pos: "num", shortGloss: piece.raw,
            senses: ["number \(piece.raw)"], cards: helper.cards("ug:pos:noun_adj_adv"),
            reading: piece.raw, subpos: "digits"
        )
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: true, primary: entry
        )
    }

    private func resolveUgWordToken(
        _ piece: V2RawPiece, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = UgGrammarRules.foldUg(piece.raw)
        let rm = helper.store.registerMarkers[norm]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let prim = analyzeWord(piece.raw) ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func buildUgEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: [String],
        cards: [UniversalCard],
        reading: String = "",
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
            extraConcepts: meta.extraConcepts + ["ug:perso_arabic_uly"]
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss,
                senses: senses, cards: cards,
                reading: reading.isEmpty ? UgGrammarRules.romanizeUg(surface) : reading,
                subpos: subpos, morphemes: morphemes, features: features, paradigm: [:],
                meta: effMeta
            )
        )
    }

    private func enrichCardsUg(_ base: [UniversalCard], pos: String) -> [UniversalCard] {
        if !base.isEmpty { return base }
        return helper.cards(Self.fallbackCards[pos] ?? "ug:pos:noun_adj_adv")
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let stdFirst = rm.stdEquiv.components(separatedBy: " / ").first ?? rm.stdEquiv
        return buildUgEntry(
            surface: raw, lemma: stdFirst, pos: "intj", shortGloss: String(rm.stdEquiv.prefix(18)),
            senses: [rm.note], cards: helper.cards("ug:script:kona_uly"),
            reading: UgGrammarRules.romanizeUg(raw), subpos: vLow,
            features: ["register": vLow], meta: V2NotesConcepts(extraNote: rm.note)
        )
    }

    private func restoreUgStemCandidates(_ st: String) -> [(String, Bool)] {
        var out: [(String, Bool)] = [(st, false)]
        let sc = Array(st.unicodeScalars)
        let n = sc.count
        guard n > 0 else { return out }
        if sc[n - 1].value == 0x0649 && n >= 2 {
            let base = String(String.UnicodeScalarView(sc.dropLast()))
            out.append((base + "ا", true))
            out.append((base + "ە", true))
        }
        if sc[n - 1].value == 0x064A && n >= 3 && UgGrammarRules.ugVowels.contains(sc[n - 2]) {
            out.append((String(String.UnicodeScalarView(sc.dropLast())), false))
        }
        if n >= 3 && sc[n - 2].value == 0x0649 && !UgGrammarRules.ugVowels.contains(sc[n - 1]) {
            let head = String(String.UnicodeScalarView(sc.dropLast(2)))
            let tail = String(sc[n - 1])
            out.append((head + "ە" + tail, true))
            out.append((head + "ا" + tail, true))
        }
        if let eIdx = sc.lastIndex(where: { $0.value == 0x06D0 }) {
            let pre = String(String.UnicodeScalarView(sc[..<eIdx]))
            let post = String(String.UnicodeScalarView(sc[(eIdx + 1)...]))
            out.append((pre + "ا" + post, true))
            out.append((pre + "ە" + post, true))
        }
        if sc[n - 1].value == 0x0628 && n >= 3 {
            let pSt = String(String.UnicodeScalarView(sc.dropLast())) + "پ"
            out.append((pSt, false))
            if sc[n - 2].value == 0x0649 {
                let head = String(String.UnicodeScalarView(sc.dropLast(2)))
                out.append((head + "ەپ", true))
                out.append((head + "اپ", true))
            }
        }
        return out
    }

    private func lookupUgVerb(_ st: String) -> (GrammarLexRow, Bool)? {
        for (cand, raised) in restoreUgStemCandidates(st) where !cand.isEmpty {
            let lastV = cand.unicodeScalars.last(where: { UgGrammarRules.ugVowels.contains($0) })
            let infs = (lastV.map { UgGrammarRules.ugBackV.contains($0) } ?? false) ? Self.backInfs : Self.frontInfs
            for inf in infs {
                var probes = [cand + inf, cand]
                if V2GrammarPackHelper.scalarHasSuffix(cand, "ا") || V2GrammarPackHelper.scalarHasSuffix(cand, "ە") {
                    probes.insert(V2GrammarPackHelper.scalarDropLast(cand, 1) + "ى" + inf, at: 1)
                }
                for pr in probes {
                    if let hit = ugLex(pr).first(where: { $0.pos == "verb" }) {
                        return (hit, raised)
                    }
                }
            }
        }
        return nil
    }

    private func peelVerbUg(_ raw: String, norm: String) -> UniversalEntry? {
        var qMu = false
        var work = norm
        if V2GrammarPackHelper.scalarHasSuffix(work, "مۇ") && work.unicodeScalars.count >= 5 {
            qMu = true
            work = V2GrammarPackHelper.scalarDropLast(work, 2)
        }
        for rule in UgGrammarRules.ugVerbEndings {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(work, rule.suffix, minStemScalars: 1) else {
                continue
            }
            guard let (b, raised) = lookupUgVerb(st) else { continue }
            let isRaised = raised || rule.features["raised"] == "yes"
            var allCids = rule.cardIds
            if isRaised { allCids.append("ug:phon:raising") }
            if qMu { allCids.append("ug:part:q_mu_chu") }
            let cards = enrichCardsUg(helper.cardsForIds(allCids), pos: "verb")
            var feats = rule.features
            if isRaised { feats["raised"] = "yes" }
            if qMu { feats["q"] = "yes" }
            var morphs = [
                MorphemePiece(form: st, gloss: b.shortGloss, role: "verb"),
                MorphemePiece(form: "-\(rule.suffix)", gloss: rule.gloss, role: "suffix")
            ]
            if qMu { morphs.append(MorphemePiece(form: "-مۇ", gloss: "Q?", role: "particle")) }
            var exc = ["core:agglutination"]
            if isRaised { exc.append("ug:vowel_raising_umlaut") }
            if rule.features["tense"] == "prog" || rule.features["tense"] == "evid"
                || rule.features["form"] == "conv"
            {
                exc.append("ug:aspect_converbs_evidential")
            }
            return buildUgEntry(
                surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses), cards: cards,
                reading: UgGrammarRules.romanizeUg(raw), subpos: rule.gloss,
                morphemes: morphs, features: feats,
                meta: V2NotesConcepts(usageNotes: b.usageNotes, extraConcepts: exc)
            )
        }
        return nil
    }

    private func lookupNominalStem(_ st: String) -> (GrammarLexRow, Bool)? {
        for (cand, raised) in restoreUgStemCandidates(st) where cand.unicodeScalars.count >= 2 {
            if let hit = ugLex(cand).first(where: { Self.nominalPos.contains($0.pos) }) {
                return (hit, raised)
            }
        }
        return nil
    }

    private func peelNominalUg(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.unicodeScalars.count >= 3 else { return nil }
        var best: BestNominal?
        dfsNominal(rem: norm, slotMin: 0, peeled: [], plRaised: false, best: &best)
        guard let best else { return nil }
        let b = best.row
        let isRaised = best.isRaised
        let peeled = Array(best.peeledRev.reversed())
        let sufLen = peeled.reduce(0) { $0 + $1.suf.unicodeScalars.count }
        let stemSurf = V2GrammarPackHelper.scalarPrefix(norm, max(1, norm.unicodeScalars.count - sufLen))
        let morphs =
            [MorphemePiece(form: stemSurf, gloss: b.shortGloss, role: b.pos)]
            + peeled.map { MorphemePiece(form: "-\($0.suf)", gloss: $0.gloss, role: "suffix") }
        var cids = peeled.map(\.cardId)
        if isRaised { cids.append("ug:phon:raising") }
        let cards = enrichCardsUg(helper.cardsForIds(cids), pos: b.pos)
        var feats: [String: String] = [:]
        var featOrder: [String] = []
        func setFeat(_ key: String, _ val: String) {
            if feats[key] == nil { featOrder.append(key) }
            feats[key] = val
        }
        for slot in peeled {
            if Self.caseCodes.contains(slot.code) {
                setFeat("case", slot.code)
            } else if slot.code == "pl" {
                setFeat("num", "pl")
            } else if slot.code == "poss" {
                setFeat("poss", "yes")
            } else if slot.code == "clitic" {
                setFeat("clitic", "mu")
            }
        }
        if isRaised { setFeat("raised", "yes") }
        var exc = ["ug:vowel_harmony_6_cases", "core:agglutination"]
        if isRaised { exc.append("ug:vowel_raising_umlaut") }
        let chain = peeled.map { "-\(UgGrammarRules.romanizeUg($0.suf))" }.joined(separator: " + ")
        let rNote = isRaised ? " [vowel raised a/e → i!]" : ""
        let subpos = featOrder.compactMap { feats[$0] }.joined(separator: " ")
        return buildUgEntry(
            surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
            senses: V2GrammarPackHelper.splitSenses(b.senses), cards: cards,
            reading: UgGrammarRules.romanizeUg(raw), subpos: subpos,
            morphemes: morphs, features: feats,
            meta: V2NotesConcepts(
                usageNotes: b.usageNotes,
                extraNote: "\(b.lemma) (\(UgGrammarRules.romanizeUg(b.lemma))) + \(chain)\(rNote)",
                extraConcepts: exc
            )
        )
    }

    private func dfsNominal(
        rem: String,
        slotMin: Int,
        peeled: [PeeledSlot],
        plRaised: Bool,
        best: inout BestNominal?
    ) {
        if !peeled.isEmpty, let (row, stRaised) = lookupNominalStem(rem) {
            let isR = stRaised || plRaised
            let sc = row.lemma.unicodeScalars.count * 10 - peeled.count - (isR ? 1 : 0)
            if best == nil || sc > best!.score {
                best = BestNominal(score: sc, row: row, isRaised: isR, peeledRev: peeled)
            }
        }
        guard peeled.count < 5, rem.unicodeScalars.count >= 2 else { return }
        if slotMin <= 0 {
            dfsSimpleSlot(
                rem: rem, rules: UgGrammarRules.ugSlotClitic, code: "clitic", nextSlot: 1,
                peeled: peeled, plRaised: plRaised, best: &best
            )
        }
        if slotMin <= 1 {
            for kr in UgGrammarRules.ugSlotCase {
                if let pre = V2GrammarPackHelper.scalarStripSuffix(rem, kr.suffix, minStemScalars: 2) {
                    let next = peeled + [PeeledSlot(suf: kr.suffix, gloss: kr.gloss, code: kr.code, cardId: kr.cardId)]
                    dfsNominal(rem: pre, slotMin: 2, peeled: next, plRaised: plRaised, best: &best)
                }
            }
        }
        if slotMin <= 2 {
            dfsSimpleSlot(
                rem: rem, rules: UgGrammarRules.ugSlotPoss, code: "poss", nextSlot: 3,
                peeled: peeled, plRaised: plRaised, best: &best
            )
        }
        if slotMin <= 3 {
            for pr in UgGrammarRules.ugSlotPl {
                if let pre = V2GrammarPackHelper.scalarStripSuffix(rem, pr.suffix, minStemScalars: 2) {
                    let next = peeled + [PeeledSlot(suf: pr.suffix, gloss: pr.gloss, code: "pl", cardId: pr.cardId)]
                    dfsNominal(
                        rem: pre, slotMin: 4, peeled: next, plRaised: plRaised || pr.isRaised, best: &best
                    )
                }
            }
        }
    }

    private func dfsSimpleSlot(
        rem: String,
        rules: [UgGrammarRules.SlotRule],
        code: String,
        nextSlot: Int,
        peeled: [PeeledSlot],
        plRaised: Bool,
        best: inout BestNominal?
    ) {
        for r in rules {
            if let pre = V2GrammarPackHelper.scalarStripSuffix(rem, r.suffix, minStemScalars: 2) {
                let next = peeled + [PeeledSlot(suf: r.suffix, gloss: r.gloss, code: code, cardId: r.cardId)]
                dfsNominal(rem: pre, slotMin: nextSlot, peeled: next, plRaised: plRaised, best: &best)
            }
        }
    }

    private func analyzeWord(_ raw: String) -> UniversalEntry? {
        let norm = UgGrammarRules.foldUg(raw)
        if let spec = UgGrammarRules.closedExactUg[norm] {
            return buildClosedEntry(raw, spec: spec)
        }
        let lex = ugLex(norm)
        if let b = lex.first,
            UgGrammarRules.foldUg(b.lemma) == norm,
            !(b.pos == "verb" && !V2GrammarPackHelper.scalarHasSuffix(norm, "ماق")
                && !V2GrammarPackHelper.scalarHasSuffix(norm, "مەك"))
        {
            return buildDirectLexEntry(raw, row: b, includeNote: true)
        }
        if Self.verbFirstSufs.contains(where: { V2GrammarPackHelper.scalarHasSuffix(norm, $0) }) {
            if let vHit = peelVerbUg(raw, norm: norm) { return vHit }
        }
        if let nHit = peelNominalUg(raw, norm: norm) { return nHit }
        if let vHit = peelVerbUg(raw, norm: norm) { return vHit }
        if let firstInfl = ugInfl(norm).first { return buildInflEntry(raw, row: firstInfl) }
        if let b = lex.first { return buildDirectLexEntry(raw, row: b, includeNote: false) }
        return analyzeFallbackUg(raw, norm: norm)
    }

    private func buildClosedEntry(_ raw: String, spec: UgGrammarRules.ClosedSpec) -> UniversalEntry {
        let cards = enrichCardsUg(helper.cardsForIds(spec.cardIds), pos: spec.pos)
        let unote = ugLex(spec.lemma).first?.usageNotes ?? ""
        let sub = spec.features["case"] ?? spec.features["pol"] ?? ""
        return buildUgEntry(
            surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss, senses: [spec.gloss],
            cards: cards, reading: UgGrammarRules.romanizeUg(raw), subpos: sub,
            features: spec.features, meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
        )
    }

    private func buildDirectLexEntry(_ raw: String, row: GrammarLexRow, includeNote: Bool) -> UniversalEntry {
        buildUgEntry(
            surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
            senses: V2GrammarPackHelper.splitSenses(row.senses),
            cards: enrichCardsUg([], pos: row.pos), reading: UgGrammarRules.romanizeUg(raw),
            subpos: row.subpos,
            meta: V2NotesConcepts(
                usageNotes: row.usageNotes, extraNote: includeNote ? row.preferredNote : ""
            )
        )
    }

    private func buildInflEntry(_ raw: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = ugLex(UgGrammarRules.foldUg(row.lemma))
        let b = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let ps = Set(row.features.split(separator: ";").map(String.init))
        var fdict: [String: String] = [:]
        var subParts: [String] = []
        var cids: [String] = []
        for (ctag, cc, cid) in Self.inflCaseTags where ps.contains(ctag) {
            fdict["case"] = cc
            subParts.append(cc)
            cids.append(cid)
            break
        }
        if ps.contains("PL") && (row.pos == "noun" || row.pos == "pron") {
            fdict["num"] = "pl"
            subParts.append("pl")
            cids.append("ug:suff:plural")
        }
        let cards = enrichCardsUg(helper.cardsForIds(cids), pos: row.pos)
        let short = b?.shortGloss ?? UgGrammarRules.romanizeUg(row.lemma)
        let senses = b.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        return buildUgEntry(
            surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
            cards: cards, reading: UgGrammarRules.romanizeUg(raw),
            subpos: subParts.joined(separator: " "), features: fdict,
            meta: V2NotesConcepts(usageNotes: b?.usageNotes ?? "")
        )
    }

    private func analyzeFallbackUg(_ raw: String, norm: String) -> UniversalEntry? {
        guard V2GrammarPackHelper.containsMatch(norm, regex: UgGrammarRules.ugFallbackCharRegex) else {
            return nil
        }
        for kr in UgGrammarRules.ugSlotCase {
            if let st = V2GrammarPackHelper.scalarStripSuffix(norm, kr.suffix, minStemScalars: 2) {
                let stRom = UgGrammarRules.romanizeUg(st)
                return buildUgEntry(
                    surface: raw, lemma: st, pos: "noun", shortGloss: String(stRom.prefix(18)),
                    senses: ["\(kr.gloss) of \(st) (\(stRom))"], cards: helper.cards(kr.cardId),
                    reading: UgGrammarRules.romanizeUg(raw), subpos: kr.code,
                    morphemes: [
                        MorphemePiece(form: st, gloss: stRom, role: "noun"),
                        MorphemePiece(form: "-\(kr.suffix)", gloss: kr.gloss, role: "case")
                    ],
                    features: ["case": kr.code]
                )
            }
        }
        let normRom = UgGrammarRules.romanizeUg(norm)
        return buildUgEntry(
            surface: raw, lemma: norm, pos: "noun", shortGloss: String(normRom.prefix(18)),
            senses: ["Uyghur term (\(normRom))"], cards: helper.cards("ug:pos:noun_adj_adv"),
            reading: UgGrammarRules.romanizeUg(raw)
        )
    }
}
