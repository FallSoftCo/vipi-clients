import Foundation

/// Offline Azerbaijani (`az`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class AzGrammarAnalyzer: V2GrammarAnalyzing {
    private struct PeeledSlot: Sendable {
        let suf: String
        let gloss: String
        let code: String
        let cardId: String
    }

    private struct BestNominal: Sendable {
        let score: Int
        let row: GrammarLexRow
        let isSoft: Bool
        let peeledRev: [PeeledSlot]
    }

    private static let fallbackCards: [String: String] = [
        "prep": "az:postp:core", "conj": "az:conj:core", "conj_sub": "az:conj:core",
        "pron": "az:pron:core", "det": "az:pron:core", "adj": "az:pos:adj",
        "adv": "az:pos:adv", "part": "az:pos:adv", "intj": "az:pos:adv",
        "verb": "az:tense:PROG", "aux": "az:cop:pred",
        "noun": "az:pos:noun", "propn": "az:pos:noun", "num": "az:pos:noun"
    ]
    private static let causativeSufs = ["durt", "dürt", "dırt", "dirt", "dır", "dir", "dur", "dür", "t"]
    private static let infSufs = ["mək", "maq"]
    private static let nominalPos: Set<String> = ["noun", "adj", "pron", "num", "adv", "propn"]
    private static let caseCodes: Set<String> = ["loc", "abl", "dat", "acc", "gen", "ins"]
    private static let funcLexPos: Set<String> = [
        "prep", "conj", "conj_sub", "pron", "det", "part", "adv", "intj"
    ]
    private static let skipBaseLex: Set<String> = ["verdi", "yatmış"]
    private static let oNotDetNext: Set<String> = ["da", "də", "ki", "isə"]
    private static let dialMap: [String: String] = [
        "yaxçı": "yaxşı", "əlkol": "alkol", "düktür": "doktor", "siqar": "siqaret", "abisi": "qardaşı"
    ]
    private static let ascMap: [String: String] = [
        "necesen": "necəsən", "necesiniz": "necəsiniz", "yaxsi": "yaxşı", "cox": "çox", "sag": "sağ"
    ]
    private static let propnCaseSufs: Set<String> = [
        "nın", "nin", "nun", "nün", "ın", "in", "un", "ün",
        "dan", "dən", "da", "də", "ya", "yə", "a", "ə", "nı", "ni", "nu", "nü"
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func azLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave6(norm, closedFreqCap: 900)
    }

    private func azInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: AzGrammarRules.tokenRegexAz) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: AzGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: AzGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: AzGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "az:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let nextNorm = wo + 1 < wIdxs.count ? AzGrammarRules.foldAz(rawPieces[wIdxs[wo + 1]].raw) : ""
                let norm = AzGrammarRules.foldAz(piece.raw)
                let asc = AzGrammarRules.asciiFoldAz(piece.raw)
                var rm = helper.store.registerMarkers[norm] ?? helper.store.registerMarkers[asc]
                if let cur = rm, cur.variety == "CHAT", norm != asc { rm = nil }
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim = analyzeWord(piece.raw, nextNorm: nextNorm) ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let ascJoined = wordIdxs.map { AzGrammarRules.asciiFoldAz(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: ascJoined)
        let constructions = AzGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCardsAz(_ base: [UniversalCard], norm: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String) {
            if let card = helper.store.cards[cid], seen.insert(cid).inserted {
                out.append(card)
            }
        }
        if norm.contains("ə") && out.isEmpty { push("az:phon:schwa_harmony") }
        if !out.isEmpty { return out }
        push(Self.fallbackCards[pos] ?? "az:pos:noun")
        return out
    }

    private func buildAzEntry(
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
        let effMeta = V2NotesConcepts(
            usageNotes: meta.usageNotes,
            extraNote: meta.extraNote,
            registerTag: meta.registerTag,
            conceptPos: meta.conceptPos ?? (pos == "aux" ? "verb" : pos),
            extraConcepts: meta.extraConcepts
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss,
                senses: senses, cards: cards, subpos: subpos, morphemes: morphemes,
                features: features, paradigm: pos == "verb" ? ["dict": lemma] : [:],
                meta: effMeta
            )
        )
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let stdFirst = rm.stdEquiv.components(separatedBy: " / ").first ?? rm.stdEquiv
        return buildAzEntry(
            surface: raw, lemma: stdFirst, pos: "intj", shortGloss: String(rm.stdEquiv.prefix(18)),
            senses: [rm.note], cards: helper.cards("az:pos:adv"), subpos: vLow,
            features: ["register": vLow], meta: V2NotesConcepts(extraNote: rm.note)
        )
    }

    private func stemCandidates(_ stem: String, forVerb: Bool = false) -> [(String, Bool)] {
        var out: [(String, Bool)] = [(stem, false)]
        if let last = stem.last, let rev = AzGrammarRules.azSoftRev[last], last != "d" || forVerb {
            out.append((String(stem.dropLast()) + String(rev), true))
        }
        let chars = Array(stem)
        if chars.count >= 3
            && !AzGrammarRules.azVowels.contains(chars[chars.count - 1])
            && !AzGrammarRules.azVowels.contains(chars[chars.count - 2])
        {
            let pv = chars.dropLast(2).last(where: { AzGrammarRules.azVowels.contains($0) })
            let ins: String
            switch pv {
            case "ə": ins = "ə"
            case "a", "ı": ins = "ı"
            case "o", "u": ins = "u"
            case "ö", "ü": ins = "ü"
            default: ins = "i"
            }
            out.append((String(chars.dropLast()) + ins + String(chars[chars.count - 1]), false))
        }
        if forVerb && !stem.isEmpty {
            let lv = stem.last(where: { AzGrammarRules.azVowels.contains($0) })
            let back = lv.map { AzGrammarRules.azBackV.contains($0) } ?? false
            out.append((stem + (back ? "a" : "ə"), false))
            if stem == "ox" { out.append(("oxu", false)) }
            for csuf in Self.causativeSufs where stem.hasSuffix(csuf) && stem.count - csuf.count >= 2 {
                out.append((String(stem.dropLast(csuf.count)), false))
            }
        }
        return out
    }

    private func peelVerbAz(_ raw: String, norm: String) -> UniversalEntry? {
        var qSuf = ""
        var work = norm
        for qr in AzGrammarRules.azSlotQ where work.hasSuffix(qr.suffix) && work.count >= qr.suffix.count + 4 {
            qSuf = qr.suffix
            work = String(work.dropLast(qr.suffix.count))
            break
        }
        for rule in AzGrammarRules.azVerbEndings {
            guard work.hasSuffix(rule.suffix), work.count > rule.suffix.count + 1 else { continue }
            let stem = String(work.dropLast(rule.suffix.count))
            if let hit = matchVerbStemAz(raw, norm: norm, stem: stem, rule: rule, qSuf: qSuf) {
                return hit
            }
        }
        return nil
    }

    private func matchVerbStemAz(
        _ raw: String,
        norm: String,
        stem: String,
        rule: AzGrammarRules.VerbEndingRule,
        qSuf: String
    ) -> UniversalEntry? {
        for (sCand, isSoft) in stemCandidates(stem, forVerb: true) where sCand.count >= 2 {
            for infSuf in Self.infSufs where AzGrammarRules.azVowelOk(sCand, suf: infSuf) {
                guard let b = azLex(sCand + infSuf).first(where: { $0.pos == "verb" }) else { continue }
                var allCids = rule.cardIds
                if !qSuf.isEmpty { allCids.append("az:part:q_mi") }
                if isSoft { allCids.append("az:phon:softening") }
                let cards = enrichCardsAz(helper.cardsForIds(allCids), norm: norm, pos: "verb")
                var feats = rule.features
                feats["harmony"] = AzGrammarRules.harmonyTagAz(sCand)
                if !qSuf.isEmpty { feats["q"] = "yes" }
                let stemRaw = String(raw.prefix(min(stem.count, raw.count)))
                var morphs = [
                    MorphemePiece(form: stemRaw, gloss: b.shortGloss, role: "verb"),
                    MorphemePiece(form: rule.suffix, gloss: rule.gloss, role: "suffix")
                ]
                if !qSuf.isEmpty { morphs.append(MorphemePiece(form: qSuf, gloss: "Q?", role: "particle")) }
                var exc = ["az:vowel_harmony_2_4", "core:agglutination"]
                if rule.features["tense"] == "evid" { exc.append("az:evidential_mis_vs_di") }
                if rule.features["tense"] == "prog" || !qSuf.isEmpty { exc.append("az:prog_ir_q_mi") }
                let qNote = qSuf.isEmpty ? "" : " + -\(qSuf)"
                let softNote = isSoft ? " (softened)" : ""
                return buildAzEntry(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses), cards: cards,
                    subpos: rule.gloss + (qSuf.isEmpty ? "" : " + Q"),
                    morphemes: morphs, features: feats,
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes,
                        extraNote: "\(b.lemma) + -\(rule.suffix)\(qNote)\(softNote)",
                        extraConcepts: exc
                    )
                )
            }
        }
        return nil
    }

    private func lookupNominalStem(_ st: String) -> (GrammarLexRow, Bool)? {
        for (sc, isSoft) in stemCandidates(st, forVerb: false) where sc.count >= 2 {
            if let hit = azLex(sc).first(where: { Self.nominalPos.contains($0.pos) }) {
                return (hit, isSoft)
            }
        }
        return nil
    }

    private func peelNominalAz(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 3 else { return nil }
        var best: BestNominal?
        let rawUpper = raw.first?.isUppercase == true
        dfsNominal(rem: norm, slotMin: 0, peeled: [], rawUpper: rawUpper, best: &best)
        guard let best else { return nil }
        let b = best.row
        let peeled = Array(best.peeledRev.reversed())
        let sufLen = peeled.reduce(0) { $0 + $1.suf.count }
        let stemRaw = String(raw.prefix(max(1, raw.count - sufLen)))
        let morphs =
            [MorphemePiece(form: stemRaw, gloss: b.shortGloss, role: b.pos)]
            + peeled.map { MorphemePiece(form: $0.suf, gloss: $0.gloss, role: "suffix") }
        var cids = peeled.map(\.cardId)
        if best.isSoft { cids.append("az:phon:softening") }
        let cards = enrichCardsAz(helper.cardsForIds(cids), norm: norm, pos: b.pos)
        let harm = AzGrammarRules.harmonyTagAz(b.lemma)
        var feats: [String: String] = ["harmony": harm]
        for slot in peeled {
            if Self.caseCodes.contains(slot.code) {
                feats["case"] = slot.code
            } else if slot.code == "pl" {
                feats["num"] = "pl"
            } else if slot.code == "q" {
                feats["q"] = "yes"
            } else if slot.code == "poss" {
                feats["poss"] = "yes"
            }
        }
        var exc = ["az:vowel_harmony_2_4", "az:six_cases_poss", "core:agglutination"]
        if norm.contains("ə") { exc.append("az:schwa_orthography") }
        let chain = peeled.map { "-\($0.suf)" }.joined(separator: " + ")
        let softNote = best.isSoft ? " · softened" : ""
        return buildAzEntry(
            surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
            senses: V2GrammarPackHelper.splitSenses(b.senses), cards: cards,
            subpos: "-" + peeled.map(\.suf).joined(separator: "-"),
            morphemes: morphs, features: feats,
            meta: V2NotesConcepts(
                usageNotes: b.usageNotes,
                extraNote: "\(b.lemma) + \(chain) (\(harm))\(softNote)",
                extraConcepts: exc
            )
        )
    }

    private func dfsNominal(
        rem: String,
        slotMin: Int,
        peeled: [PeeledSlot],
        rawUpper: Bool,
        best: inout BestNominal?
    ) {
        if !peeled.isEmpty, let (row, isSoft) = lookupNominalStem(rem) {
            let pen = (row.pos == "propn" && !rawUpper) ? 18 : 0
            let sc = row.lemma.count * 10 - peeled.count - (isSoft ? 2 : 0) - pen
            if best == nil || sc > best!.score {
                best = BestNominal(score: sc, row: row, isSoft: isSoft, peeledRev: peeled)
            }
        }
        guard peeled.count < 5, rem.count >= 2 else { return }
        if slotMin <= 0 {
            dfsSimpleSlot(
                rem: rem, rules: AzGrammarRules.azSlotQ, code: "q", nextSlot: 1,
                peeled: peeled, rawUpper: rawUpper, best: &best
            )
        }
        if slotMin <= 1 {
            dfsSimpleSlot(
                rem: rem, rules: AzGrammarRules.azSlotCop, code: "cop", nextSlot: 2,
                peeled: peeled, rawUpper: rawUpper, best: &best
            )
        }
        if slotMin <= 2 {
            for kr in AzGrammarRules.azSlotCase where rem.hasSuffix(kr.suffix) && rem.count - kr.suffix.count >= 2 {
                let pre = String(rem.dropLast(kr.suffix.count))
                if AzGrammarRules.azVowelOk(pre, suf: kr.suffix) {
                    let next = peeled + [PeeledSlot(suf: kr.suffix, gloss: kr.gloss, code: kr.code, cardId: kr.cardId)]
                    dfsNominal(rem: pre, slotMin: 3, peeled: next, rawUpper: rawUpper, best: &best)
                }
            }
        }
        if slotMin <= 3 {
            dfsSimpleSlot(
                rem: rem, rules: AzGrammarRules.azSlotPoss, code: "poss", nextSlot: 4,
                peeled: peeled, rawUpper: rawUpper, best: &best
            )
        }
        if slotMin <= 4 {
            dfsSimpleSlot(
                rem: rem, rules: AzGrammarRules.azSlotPl, code: "pl", nextSlot: 5,
                peeled: peeled, rawUpper: rawUpper, best: &best
            )
        }
    }

    private func dfsSimpleSlot(
        rem: String,
        rules: [AzGrammarRules.SlotRule],
        code: String,
        nextSlot: Int,
        peeled: [PeeledSlot],
        rawUpper: Bool,
        best: inout BestNominal?
    ) {
        for r in rules where rem.hasSuffix(r.suffix) && rem.count - r.suffix.count >= 2 {
            let pre = String(rem.dropLast(r.suffix.count))
            if AzGrammarRules.azVowelOk(pre, suf: r.suffix) {
                let next = peeled + [PeeledSlot(suf: r.suffix, gloss: r.gloss, code: code, cardId: r.cardId)]
                dfsNominal(rem: pre, slotMin: nextSlot, peeled: next, rawUpper: rawUpper, best: &best)
            }
        }
    }

    private func analyzeWord(_ raw: String, nextNorm: String) -> UniversalEntry? {
        let norm = AzGrammarRules.foldAz(raw)
        if let spec = AzGrammarRules.closedExactAz[norm] {
            return buildClosedEntry(raw, norm: norm, nextNorm: nextNorm, spec: spec)
        }
        let infl = azInfl(norm)
        let lex = azLex(norm)
        if let b = lex.first, Self.funcLexPos.contains(b.pos), b.freqRank <= 2000 {
            return buildDirectLexEntry(raw, norm: norm, row: b, extraConcepts: [])
        }
        if let b = lex.first, AzGrammarRules.foldAz(b.lemma) == norm, !Self.skipBaseLex.contains(norm) {
            return buildDirectLexEntry(
                raw, norm: norm, row: b, extraConcepts: norm.contains("ə") ? ["az:schwa_orthography"] : []
            )
        }
        if let vHit = peelVerbAz(raw, norm: norm) { return vHit }
        if let firstInfl = infl.first { return buildInflEntry(raw, norm: norm, row: firstInfl) }
        if let nHit = peelNominalAz(raw, norm: norm) { return nHit }
        if let b = lex.first { return buildDirectLexEntry(raw, norm: norm, row: b, extraConcepts: []) }
        return analyzeFallbackAz(raw, norm: norm, nextNorm: nextNorm)
    }

    private func buildClosedEntry(
        _ raw: String,
        norm: String,
        nextNorm: String,
        spec: AzGrammarRules.ClosedSpec
    ) -> UniversalEntry {
        var pos = spec.pos
        var gl = spec.gloss
        if norm == "o" && !nextNorm.isEmpty && !Self.oNotDetNext.contains(nextNorm) {
            if let nxt = azLex(nextNorm).first, nxt.pos == "noun" || nxt.pos == "adj" {
                pos = "det"
                gl = "that"
            }
        }
        let cards = enrichCardsAz(helper.cardsForIds(spec.cardIds), norm: norm, pos: pos)
        let unote = azLex(AzGrammarRules.foldAz(spec.lemma)).first?.usageNotes ?? ""
        return buildAzEntry(
            surface: raw, lemma: spec.lemma, pos: pos, shortGloss: gl, senses: [gl],
            cards: cards, subpos: spec.features["case"] ?? "", features: spec.features,
            meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
        )
    }

    private func buildDirectLexEntry(
        _ raw: String, norm: String, row: GrammarLexRow, extraConcepts: [String]
    ) -> UniversalEntry {
        buildAzEntry(
            surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
            senses: V2GrammarPackHelper.splitSenses(row.senses),
            cards: enrichCardsAz([], norm: norm, pos: row.pos), subpos: row.subpos,
            meta: V2NotesConcepts(
                usageNotes: row.usageNotes, extraNote: row.preferredNote, extraConcepts: extraConcepts
            )
        )
    }

    private func buildInflEntry(_ raw: String, norm: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = azLex(AzGrammarRules.foldAz(row.lemma))
        let b = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let fr = AzGrammarRules.humanAzFeats(row.features)
        let cards = enrichCardsAz(helper.cardsForIds(fr.cardIds), norm: norm, pos: row.pos)
        let short = b?.shortGloss ?? row.lemma
        let unote = b?.usageNotes ?? ""
        return buildAzEntry(
            surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short,
            senses: b.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma],
            cards: cards, subpos: fr.label, features: fr.features,
            meta: V2NotesConcepts(
                usageNotes: unote, extraNote: unote, extraConcepts: ["az:vowel_harmony_2_4"]
            )
        )
    }

    private func analyzeFallbackAz(_ raw: String, norm: String, nextNorm: String) -> UniversalEntry? {
        if let mapped = Self.dialMap[norm] { return analyzeWord(mapped, nextNorm: nextNorm) }
        let dNorm = normalizeDialectAz(norm)
        if dNorm != norm, let hit = peelVerbAz(raw, norm: dNorm) ?? peelNominalAz(raw, norm: dNorm) {
            return hit
        }
        if let mapped = Self.ascMap[norm] { return analyzeWord(mapped, nextNorm: nextNorm) }
        if raw.first?.isUppercase == true || raw.first == "İ" {
            return buildPropnFallback(raw, norm: norm)
        }
        if GrammarTextHelpers.matchesEntire(norm, regex: AzGrammarRules.azWordRegex) && norm.count >= 3 {
            return buildAzEntry(
                surface: raw, lemma: norm, pos: "noun", shortGloss: String(norm.prefix(18)),
                senses: ["Azerbaijani term (\(norm))"], cards: enrichCardsAz([], norm: norm, pos: "noun")
            )
        }
        return nil
    }

    private func normalizeDialectAz(_ norm: String) -> String {
        let hasDial =
            norm.contains("x") || norm.hasPrefix("çek")
            || norm.hasSuffix("ıran") || norm.hasSuffix("irən")
            || norm.hasSuffix("iriz") || norm.hasSuffix("mürü")
        guard hasDial else { return norm }
        var d = norm.replacingOccurrences(of: "xlarını", with: "qlarını")
            .replacingOccurrences(of: "xlərini", with: "klərini")
        if d.hasSuffix("acax") { d = String(d.dropLast()) + "q" }
        if d.hasPrefix("çek") { d = "çək" + String(d.dropFirst(3)) }
        if d.hasSuffix("ıran") {
            d = String(d.dropLast(2)) + "am"
        } else if d.hasSuffix("iriz") {
            d = String(d.dropLast(2)) + "ik"
        } else if d.hasSuffix("mürü") {
            d = String(d.dropLast())
        }
        return d
    }

    private func buildPropnFallback(_ raw: String, norm: String) -> UniversalEntry {
        let p0 = V2GrammarPackHelper.beforeFirst("'", in: raw)
        let baseP = V2GrammarPackHelper.beforeFirst("’", in: p0)
        for kr in AzGrammarRules.azSlotCase {
            if norm.count >= kr.suffix.count + 3 && norm.hasSuffix(kr.suffix)
                && Self.propnCaseSufs.contains(kr.suffix) && baseP.count > kr.suffix.count
            {
                let pStem = String(baseP.dropLast(kr.suffix.count))
                if AzGrammarRules.azVowelOk(AzGrammarRules.foldAz(pStem), suf: kr.suffix) {
                    return buildAzEntry(
                        surface: raw, lemma: pStem, pos: "propn", shortGloss: String(pStem.prefix(18)),
                        senses: ["\(kr.gloss) of \(pStem)"], cards: helper.cards(kr.cardId),
                        subpos: kr.code,
                        morphemes: [
                            MorphemePiece(form: pStem, gloss: pStem, role: "propn"),
                            MorphemePiece(form: "-\(kr.suffix)", gloss: kr.gloss, role: "case")
                        ],
                        features: ["case": kr.code]
                    )
                }
            }
        }
        return buildAzEntry(
            surface: raw, lemma: baseP, pos: "propn", shortGloss: String(baseP.prefix(18)),
            senses: ["proper noun (\(baseP))"], cards: enrichCardsAz([], norm: norm, pos: "propn"),
            subpos: "name"
        )
    }
}
