import Foundation

/// Offline Ukrainian (`uk`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class UkGrammarAnalyzer: V2GrammarAnalyzing {
    private static let euphonyWords: Set<String> = ["у", "в", "і", "й", "та", "з", "із", "зі"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func ukLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 700)
    }

    private func ukInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: UkGrammarRules.rawChunkRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: UkGrammarRules.punctRegex) {
                kind = "punct"
            } else if V2GrammarPackHelper.isAsciiDigits(v) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: UkGrammarRules.letterRegex) {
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
                tokens.append(
                    helper.buildNumberToken(
                        piece, asciiVal: piece.raw, cardId: "uk:pos:propn_num", includeReading: true))
            default:
                let norm = UkGrammarRules.foldUk(piece.raw)
                let rm = helper.store.registerMarkers[norm]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let sentStart = helper.isSentenceStart(tokens, endPuncts: UkGrammarRules.endPuncts)
                let prim = analyzeWord(piece.raw, isSentStart: sentStart, depth: 0)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let wToks = tokens.filter { $0.kind == "word" }
        let joined = wToks.map { UkGrammarRules.foldUk($0.raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let constructions = UkGrammarRules.detectConstructions(wToks)
        let hasPoliteVy = wToks.contains { $0.primary?.features["politeness"] == "polite_vy" }
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : (hasPoliteVy ? "formal_vy" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCards(_ base: [UniversalCard], norm: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            out.append(card)
        }
        if norm.contains("'") && norm.count >= 3 { push("uk:orth:apostrophe") }
        if norm.count >= 5 && (norm.hasSuffix("ся") || norm.hasSuffix("сь")) && pos == "verb" { push("uk:refl:sya") }
        if norm == "є" || norm == "немає" || norm == "нема" { push("uk:exist:ye_nemaye") }
        if !out.isEmpty && !(out.count == 1 && out[0].cardId == "uk:orth:apostrophe") { return out }
        switch pos {
        case "prep": push("uk:prep:euphony")
        case "conj", "conj_sub": push("uk:conj:core")
        case "part": push("uk:part:core")
        case "pron", "det": push("uk:pron:core")
        case "adj": push("uk:pos:adj")
        case "adv", "intj": push("uk:pos:adv")
        case "propn", "num": push("uk:pos:propn_num")
        case "verb", "aux":
            if norm == "би" || norm == "б" {
                push("uk:part:core")
            } else {
                push(norm.hasSuffix("ти") ? "uk:form:NFIN" : "uk:tense:PRS")
            }
        default:
            push("uk:pos:noun")
            push("uk:case:NOM")
        }
        return out
    }

    private func analyzeWord(_ raw: String, isSentStart: Bool, depth: Int) -> UniversalEntry? {
        let norm = UkGrammarRules.foldUk(raw)
        if let e = analyzeClosedExact(raw, norm: norm, isSentStart: isSentStart) { return e }
        if let e = trySyntheticFuture(raw, norm: norm) { return e }
        let lex = ukLex(norm)
        if let e = tryImpersonalNoTo(raw, norm: norm, lex: lex) { return e }
        if let e = analyzeLexOrInfl(raw, norm: norm, lex: lex) { return e }
        if let e = tryMorphFallbacks(raw, norm: norm, depth: depth) { return e }
        if raw.first?.isUppercase == true {
            let tr = UkGrammarRules.translitUk(raw)
            let gl = String(tr.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw))"], cards: helper.cards("uk:pos:propn_num"),
                    reading: tr, subpos: "name", morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
                )
            )
        }
        return nil
    }

    private func analyzeClosedExact(_ raw: String, norm: String, isSentStart: Bool) -> UniversalEntry? {
        guard let spec = UkGrammarRules.closedExactUk[norm] else { return nil }
        let cids: [String]
        if spec.subpos.contains("past") {
            cids = ["uk:tense:PST"]
        } else if spec.subpos.contains("fut") {
            cids = ["uk:tense:FUT"]
        } else {
            cids = []
        }
        let lemNote = helper.firstUsageNote(ukLex(UkGrammarRules.foldUk(spec.lemma)))
        let unote = lemNote.isEmpty ? helper.firstUsageNote(ukLex(norm)) : lemNote
        var extraC: [String] = []
        if norm == "є" || norm == "немає" || norm == "нема" { extraC.append("uk:ye_vs_nemaye") }
        if Self.euphonyWords.contains(norm) || norm.contains("'") { extraC.append("uk:alphabet_apostrophe") }
        let isPoliteVy = ["ви", "вас", "вам", "вами"].contains(norm) && raw.first?.isUppercase == true && !isSentStart
        let prepGov = UkGrammarRules.prepCasesUk[norm]
        let subpos: String
        if isPoliteVy {
            subpos = "polite 2sg"
        } else if let prepGov {
            subpos = "+\(V2GrammarPackHelper.beforeFirst(" ", in: prepGov))"
        } else {
            subpos = spec.subpos
        }
        let govTail = prepGov.map { " — governs \($0)" } ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss,
                senses: ["\(spec.gloss) (\(spec.lemma))\(govTail)"],
                cards: enrichCards(helper.cardsForIds(cids), norm: norm, pos: spec.pos),
                reading: UkGrammarRules.translitUk(raw), subpos: subpos,
                morphemes: [MorphemePiece(form: raw, gloss: spec.gloss, role: spec.pos)],
                features: isPoliteVy ? ["politeness": "polite_vy"] : [:],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: extraC)
            )
        )
    }

    private func trySyntheticFuture(_ raw: String, norm: String) -> UniversalEntry? {
        for rule in UkGrammarRules.synthFutEndingsUk {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 2 else { continue }
            let isRefl = rule.features["refl"] != nil
            let stem = String(norm.dropLast(rule.suffix.count))
            let infBase = stem + "ти" + (isRefl ? "ся" : "")
            var lr = ukLex(infBase).filter { $0.pos == "verb" }
            if lr.isEmpty && isRefl { lr = ukLex(stem + "ти").filter { $0.pos == "verb" } }
            guard let b = lr.first else { continue }
            let cids = isRefl ? ["uk:tense:FUT", "uk:asp:IPFV", "uk:refl:sya"] : ["uk:tense:FUT", "uk:asp:IPFV"]
            let mSuf = String(rule.suffix.dropFirst(2))
            let perNum = "\(rule.features["per"] ?? "")\(rule.features["num"] ?? "")"
            var feats = rule.features
            feats["synthetic_future"] = "yes"
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses),
                    cards: enrichCards(helper.cardsForIds(cids), norm: norm, pos: "verb"),
                    reading: UkGrammarRules.translitUk(raw), subpos: "\(perNum) synth.fut",
                    morphemes: [
                        MorphemePiece(form: stem + "ти", gloss: b.shortGloss, role: "verb"),
                        MorphemePiece(form: mSuf, gloss: "will (\(perNum))", role: "suffix")
                    ],
                    features: feats,
                    meta: V2NotesConcepts(
                        extraNote:
                            "Ukrainian synthetic imperfective future (\(b.lemma) + -\(mSuf), equivalent to буду \(b.lemma)).",
                        extraConcepts: ["uk:aspect_and_synthetic_future"]
                    )
                )
            )
        }
        return nil
    }

    private func tryImpersonalNoTo(_ raw: String, norm: String, lex: [GrammarLexRow]) -> UniversalEntry? {
        let advPos: Set<String> = ["adv", "part", "intj"]
        let hasAdvLex = lex.contains { advPos.contains($0.pos) && $0.freqRank < 60_000 }
        guard norm.count >= 5, norm.hasSuffix("но") || norm.hasSuffix("то"), !hasAdvLex else { return nil }
        let inflNt = ukInfl(norm).first {
            $0.pos == "verb" && ($0.features.contains("IMPERS") || $0.features.contains("V.PTCP"))
        }
        var lemNt = inflNt?.lemma ?? ""
        if lemNt.isEmpty {
            let stNt = String(norm.dropLast(2))
            for addInf in ["ти", "ити", "ати"] {
                let candInf =
                    (addInf == "ити" && stNt.hasSuffix("е")) ? String(stNt.dropLast(1)) + "ити" : stNt + addInf
                if let hit = ukLex(candInf).first(where: { $0.pos == "verb" }) {
                    lemNt = hit.lemma
                    break
                }
            }
        }
        guard !lemNt.isEmpty else { return nil }
        let lemLex = ukLex(UkGrammarRules.foldUk(lemNt))
        let b = lemLex.first(where: { $0.pos == "verb" }) ?? lemLex.first
        let short = b?.shortGloss ?? lemNt
        let end2 = String(norm.suffix(2))
        let senses = b.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [lemNt]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: lemNt, pos: "verb", shortGloss: short, senses: senses,
                cards: enrichCards(helper.cards("uk:form:NO_TO"), norm: norm, pos: "verb"),
                reading: UkGrammarRules.translitUk(raw), subpos: "impers. -но/-то",
                morphemes: [
                    MorphemePiece(form: String(raw.dropLast(2)), gloss: short, role: "verb"),
                    MorphemePiece(form: end2, gloss: "done (pass.)", role: "suffix")
                ],
                features: ["form": "no_to", "voice": "pass"],
                meta: V2NotesConcepts(
                    extraNote:
                        "Ukrainian impersonal passive result predicate (-\(end2)) of \(lemNt) (keeps direct Accusative object!).",
                    extraConcepts: ["uk:impersonal_no_to"]
                )
            )
        )
    }

    private func analyzeLexOrInfl(_ raw: String, norm: String, lex: [GrammarLexRow]) -> UniversalEntry? {
        let infl = ukInfl(norm)
        let bestLex = lex.first
        let anyCoreCase = infl.contains {
            $0.features.contains("NOM") || $0.features.contains("ACC") || $0.features.contains("GEN")
        }
        let bestInfl = infl.min { a, b in
            let ka = (
                (a.features.contains("VOC") && bestLex == nil && !anyCoreCase) ? 0 : 1,
                a.pos == "verb" ? 0 : 1,
                casePriority(a.features)
            )
            let kb = (
                (b.features.contains("VOC") && bestLex == nil && !anyCoreCase) ? 0 : 1,
                b.pos == "verb" ? 0 : 1,
                casePriority(b.features)
            )
            return ka < kb
        }
        let closedSkip: Set<String> = ["prep", "conj", "pron", "part", "intj", "verb"]
        if let bi = bestInfl, bestLex == nil || (bi.pos == "verb" && !closedSkip.contains(bestLex!.pos)) {
            return buildInflEntry(raw, norm: norm, row: bi)
        }
        if let bl = bestLex {
            return buildLexEntry(raw, norm: norm, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func casePriority(_ feats: String) -> Int {
        if feats.contains("NOM") { return 0 }
        if feats.contains("ACC") { return 1 }
        if feats.contains("GEN") || feats.contains("DAT") || feats.contains("INS") || feats.contains("ESS") { return 2 }
        if feats.contains("VOC") { return 3 }
        return 1
    }

    private func buildInflEntry(_ raw: String, norm: String, row: GrammarInflRow) -> UniversalEntry {
        let lemLex = ukLex(UkGrammarRules.foldUk(row.lemma))
        let base = lemLex.first(where: { $0.pos == row.pos || $0.pos == "propn" }) ?? lemLex.first
        let pos = (base?.pos == "propn" || row.lemma.first?.isUppercase == true) ? "propn" : row.pos
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = UkGrammarRules.humanUkFeats(row.features, aspect: asp)
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        var extraC: [String] = []
        if fr.features["case"] != nil {
            extraC.append("uk:seven_cases_vocative")
        } else if !asp.isEmpty {
            extraC.append("uk:aspect_and_synthetic_future")
        }
        if norm.contains("'") { extraC.append("uk:alphabet_apostrophe") }
        let senses = base.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [row.lemma]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: pos, shortGloss: short, senses: senses,
                cards: enrichCards(helper.cardsForIds(fr.cardIds), norm: norm, pos: pos),
                reading: UkGrammarRules.translitUk(raw), subpos: fr.label,
                morphemes: [
                    MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: pos)
                ],
                features: fr.features,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote, extraConcepts: extraC
                )
            )
        )
    }

    private func buildLexEntry(
        _ raw: String, norm: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        let gen = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "gen")
        let asp = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "asp")
        var fDict: [String: String] = [:]
        var cards: [UniversalCard] = []
        var fLbl = row.subpos
        if !gen.isEmpty { fDict["gen"] = gen }
        if !asp.isEmpty {
            fDict["asp"] = asp
            if let ac = helper.store.cards[asp == "pfv" ? "uk:asp:PFV" : "uk:asp:IPFV"] { cards.append(ac) }
        }
        if row.pos == "verb", let bi = bestInfl {
            let fr = UkGrammarRules.humanUkFeats(bi.features, aspect: asp)
            fDict = fr.features
            cards = helper.cardsForIds(fr.cardIds)
            fLbl = fr.label
        }
        var extraC: [String] = []
        if row.pos == "noun" {
            extraC.append("uk:seven_cases_vocative")
        } else if !asp.isEmpty {
            extraC.append("uk:aspect_and_synthetic_future")
        }
        if norm.contains("'") { extraC.append("uk:alphabet_apostrophe") }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCards(cards, norm: norm, pos: row.pos),
                reading: row.reading.isEmpty ? UkGrammarRules.translitUk(raw) : row.reading,
                subpos: fLbl, morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)],
                features: fDict,
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote, extraConcepts: extraC)
            )
        )
    }

    private func tryMorphFallbacks(_ raw: String, norm: String, depth: Int) -> UniversalEntry? {
        if depth < 2 && norm.contains("-") && norm.count >= 6 {
            let parts = raw.components(separatedBy: "-")
            if let last = parts.last, let rhsHit = analyzeWord(last, isSentStart: false, depth: depth + 1),
                rhsHit.pos == "adj" || rhsHit.pos == "noun"
            {
                let prefixPart = parts.dropLast().joined(separator: "-")
                return rhsHit.replacing(
                    surface: raw,
                    reading: UkGrammarRules.translitUk(raw),
                    lemma: "\(prefixPart.lowercased())-\(rhsHit.lemma)"
                )
            }
        }
        if let e = tryReflOrAdvOrSup(raw, norm: norm, depth: depth) { return e }
        if norm.count >= 5 { return trySuffixFallbacks(raw, norm: norm) }
        return nil
    }

    private func tryReflOrAdvOrSup(_ raw: String, norm: String, depth: Int) -> UniversalEntry? {
        if norm.count >= 5 && (norm.hasSuffix("ся") || norm.hasSuffix("сь")) {
            var baseCands = [String(norm.dropLast(2))]
            if norm.hasSuffix("ться") && norm.count >= 6 {
                baseCands.append(String(norm.dropLast(4)))
                baseCands.append(String(norm.dropLast(4)) + "ти")
            }
            var bLem = ""
            for bc in baseCands {
                bLem =
                    ukInfl(bc).first(where: { $0.pos == "verb" })?.lemma
                    ?? ukLex(bc).first(where: { $0.pos == "verb" })?.lemma
                    ?? ""
                if !bLem.isEmpty { break }
            }
            if !bLem.isEmpty {
                let b = ukLex(UkGrammarRules.foldUk(bLem)).first
                let short = b?.shortGloss ?? bLem
                let lemOut = (bLem.hasSuffix("ся") || bLem.hasSuffix("сь")) ? bLem : bLem + "ся"
                let end2 = String(norm.suffix(2))
                let senses = b.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [bLem]
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: lemOut, pos: "verb", shortGloss: short, senses: senses,
                        cards: enrichCards(helper.cards("uk:refl:sya"), norm: norm, pos: "verb"),
                        reading: UkGrammarRules.translitUk(raw), subpos: "refl.",
                        morphemes: [
                            MorphemePiece(form: String(raw.dropLast(2)), gloss: short, role: "verb"),
                            MorphemePiece(form: end2, gloss: "self/recip.", role: "suffix")
                        ],
                        features: ["refl": "yes"],
                        meta: V2NotesConcepts(
                            extraNote: "Reflexive/reciprocal Ukrainian verb (-\(end2)).",
                            extraConcepts: ["uk:reflexive_sya_s"]
                        )
                    )
                )
            }
        }
        if norm.count >= 5 && norm.hasSuffix("о") {
            for adjEnd in ["ий", "ій"] {
                guard let b = ukLex(String(norm.dropLast(1)) + adjEnd).first(where: { $0.pos == "adj" }) else {
                    continue
                }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: norm, pos: "adv", shortGloss: b.shortGloss,
                        senses: ["manner/state adverb from \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCards(helper.cards("uk:pos:adv"), norm: norm, pos: "adv"),
                        reading: UkGrammarRules.translitUk(raw), subpos: "-о adv",
                        morphemes: [
                            MorphemePiece(form: String(raw.dropLast(1)), gloss: b.shortGloss, role: "adj"),
                            MorphemePiece(form: "о", gloss: "adv.", role: "suffix")
                        ],
                        meta: V2NotesConcepts(extraNote: "Derived Ukrainian adverb (-о) from adjective \(b.lemma).")
                    )
                )
            }
        }
        if depth < 2 && norm.hasPrefix("най") && norm.count >= 6 {
            if let subHit = analyzeWord(String(raw.dropFirst(3)), isSentStart: false, depth: depth + 1),
                subHit.pos == "adj" || subHit.pos == "adv"
            {
                return subHit.replacing(
                    surface: raw,
                    shortGloss: String(("most " + subHit.shortGloss).prefix(18)),
                    morphemes: [MorphemePiece(form: "най", gloss: "most (sup.)", role: "prefix")] + subHit.morphemes
                )
            }
        }
        return nil
    }

    private func trySuffixFallbacks(_ raw: String, norm: String) -> UniversalEntry? {
        let nomPos: Set<String> = ["adj", "noun", "propn"]
        for (aend, cidA, lbl) in UkGrammarRules.caseSuffixesUk {
            guard norm.hasSuffix(aend), norm.count - aend.count >= 2 else { continue }
            let st = String(norm.dropLast(aend.count))
            for nomEnd in ["ий", "ій", "а", "я", "о", ""] {
                if let b = ukLex(st + nomEnd).first(where: { nomPos.contains($0.pos) }) {
                    return buildCaseFallback(
                        raw, norm: norm, b: b, cid: cidA, lbl: lbl, note: "Declined form (\(lbl)) of \(b.lemma).")
                }
            }
        }
        for row in UkGrammarRules.verbFallbackUk {
            let vend = row[0]
            guard norm.hasSuffix(vend), norm.count - vend.count >= 2 else { continue }
            guard let b = ukLex(String(norm.dropLast(vend.count)) + row[1]).first(where: { $0.pos == "verb" }) else {
                continue
            }
            let vlbl = row[3]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses),
                    cards: enrichCards(helper.cards(row[2]), norm: norm, pos: "verb"),
                    reading: UkGrammarRules.translitUk(raw), subpos: vlbl,
                    morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (\(vlbl))", role: "verb")],
                    features: ["tense": vlbl.contains("past") ? "past" : "pres"],
                    meta: V2NotesConcepts(extraNote: "Conjugated form (\(vlbl)) of \(b.lemma).")
                )
            )
        }
        for (nend, nreps, cid, lbl) in UkGrammarRules.nounFallbackUk where norm.hasSuffix(nend) {
            for rep in nreps {
                if let b = ukLex(String(norm.dropLast(1)) + rep).first(where: { $0.pos == "noun" || $0.pos == "propn" })
                {
                    return buildCaseFallback(
                        raw, norm: norm, b: b, cid: cid, lbl: lbl, note: "Case form (\(lbl)) of \(b.lemma).")
                }
            }
        }
        return nil
    }

    private func buildCaseFallback(
        _ raw: String, norm: String, b: GrammarLexRow, cid: String, lbl: String, note: String
    ) -> UniversalEntry {
        helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cards: enrichCards(helper.cards(cid), norm: norm, pos: b.pos),
                reading: UkGrammarRules.translitUk(raw), subpos: lbl,
                morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (\(lbl))", role: b.pos)],
                features: ["case": V2GrammarPackHelper.afterLast(":", in: cid).lowercased()],
                meta: V2NotesConcepts(extraNote: note, extraConcepts: ["uk:seven_cases_vocative"])
            )
        )
    }
}
