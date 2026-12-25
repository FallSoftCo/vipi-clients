import Foundation

/// Offline Persian / Farsi (`fa`, RTL) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class FaGrammarAnalyzer: V2GrammarAnalyzing {
    struct FaVerbGloss: Sendable {
        let short: String
        let senses: [String]
        let rom: String
        let unote: String
    }

    let helper: V2GrammarPackHelper
    let presStems: [String: (lemma: String, isColloq: Bool)]
    let pastStems: [String: (lemma: String, isColloq: Bool)]

    init(store: GrammarV2PackStore) {
        let h = V2GrammarPackHelper(store: store, isRtl: true)
        self.helper = h
        var pres: [String: (String, Bool)] = [:]
        var past: [String: (String, Bool)] = [:]
        for spec in FaGrammarRules.coreVerbsList where !spec.lemma.contains(" ") {
            let isColInf = spec.lemma == "اومدن"
            past[FaGrammarRules.foldFa(spec.pastStem)] = (isColInf ? "آمدن" : spec.lemma, isColInf)
            for s in spec.litPresStems { pres[FaGrammarRules.foldFa(s)] = (spec.lemma, false) }
            for s in spec.colPresStems {
                let fn = FaGrammarRules.foldFa(s)
                if pres[fn] == nil { pres[fn] = (spec.lemma, true) }
            }
        }
        let (dbPres, dbPast) = h.loadFaStemRules(foldFn: FaGrammarRules.foldFa)
        for (sn, lem) in dbPres where pres[sn] == nil { pres[sn] = (lem, false) }
        for (sn, lem) in dbPast where past[sn] == nil { past[sn] = (lem, false) }
        self.presStems = pres
        self.pastStems = past
    }

    func faLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexRtlOrIndic(norm, includeDet: false)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: FaGrammarRules.tokenRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: FaGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: FaGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: FaGrammarRules.faCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        let wIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var pieceToOrd: [Int: Int] = [:]
        for (ord, pi) in wIdxs.enumerated() { pieceToOrd[pi] = ord }

        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16))
            case "num_tok":
                let ascii = FaGrammarRules.translatePersoArabicDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "fa:pos:propn_num", includeReading: true))
            default:
                let ord = pieceToOrd[pi] ?? 0
                let nextW = ord + 1 < wIdxs.count ? rawPieces[wIdxs[ord + 1]].raw : ""
                tokens.append(resolveFaWordToken(piece, nextW: nextW, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { FaGrammarRules.foldFa(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(
            tokJoined: tokJoined, rawJoined: FaGrammarRules.foldFa(text), rawSubstringMatch: true
        )
        let constructions = FaGrammarSyntax(host: self).detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let hasCol = wordIdxs.contains(where: { tokens[$0].primary?.features["register"] == "colloquial" })
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let regStatus =
            (!regFlags.isEmpty || hasCol)
            ? "chat_slang_detected"
            : (lemsSeen.contains("شما") ? "polite_shoma" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveFaWordToken(
        _ piece: V2RawPiece, nextW: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = FaGrammarRules.foldFa(piece.raw)
        var rm = helper.store.registerMarkers[norm]
        if rm != nil && norm == "رو" && FaGrammarRules.hasExplicitEzafe(piece.raw) { rm = nil }
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        var prim = analyzeWord(raw: piece.raw, nextRaw: nextW)
        if prim == nil, let rm {
            let lem = rm.stdEquiv.components(separatedBy: " / ").first ?? rm.stdEquiv
            prim = helper.buildEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: lem, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("fa:reg:tehrani"), subpos: rm.variety.lowercased(),
                    morphemes: [MorphemePiece(form: piece.raw, gloss: String(rm.stdEquiv.prefix(18)), role: "slang")],
                    features: ["register": rm.variety.lowercased()],
                    meta: V2NotesConcepts(
                        extraNote: rm.note,
                        extraConcepts: ["core:register", "fa:tehrani_spoken_shifts"]
                    )
                )
            )
        }
        var cNotes: [String] = []
        if let rm { cNotes.append(rm.note) }
        if piece.raw.contains("ي") || piece.raw.contains("ك") {
            cNotes.append("Arabic ي/ك normalized to standard Persian ی/ک.")
        }
        if piece.raw.contains(FaGrammarRules.zwnj) {
            cNotes.append("Contains Persian ZWNJ (نیم‌فاصله) keeping affix boundaries crisp.")
        }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: cNotes, primary: prim
        )
    }

    func faParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = ["infinitive": lemma]
            if let core = FaGrammarRules.coreVerbs[lemma] {
                out["past_3s"] = core.pastStem
                out["pres_1s"] = "می‌\(core.litPresStems[0])م"
                out["subj_1s"] =
                    (lemma == "بودن" || lemma == "داشتن")
                    ? core.litPresStems[0] : "ب\(core.litPresStems[0])م"
            } else {
                for (sf, ft) in helper.queryVerbInflections(lemma, limit: 30) {
                    let ps = Set(ft.split(separator: ";").map(String.init))
                    if out["pres_1s"] == nil && ps.isSuperset(of: ["V", "1", "SG", "PRS"])
                        && !ps.contains("SBJV") && !ps.contains("COL")
                    {
                        out["pres_1s"] = sf
                    } else if out["past_3s"] == nil && ps.isSuperset(of: ["V", "3", "SG", "PST"])
                        && !ps.contains("IPFV")
                    {
                        out["past_3s"] = sf
                    } else if out["subj_1s"] == nil && ps.isSuperset(of: ["V", "1", "SG", "SBJV", "PRS"])
                        && !ps.contains("COL")
                    {
                        out["subj_1s"] = sf
                    }
                }
            }
            return out
        }
    }

    func enrichCardsFa(
        _ initial: [UniversalCard], norm: String, lem: String, pos: String, ezafe: Bool = false
    ) -> [UniversalCard] {
        var cards = initial
        var seen = Set(cards.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { cards.insert(card, at: 0) } else { cards.append(card) }
        }
        if ezafe { push("fa:syntax:ezafe", front: true) }
        if pos == "verb", let lv = FaGrammarRules.lightVerbsFa[lem] { push(lv) }
        if !cards.isEmpty { return cards }
        push(defaultFaCardId(norm: norm, pos: pos))
        return cards
    }

    private func defaultFaCardId(norm: String, pos: String) -> String {
        if norm == "را" || norm == "رو" { return "fa:postp:ra" }
        switch pos {
        case "pron", "det": return "fa:pron:core"
        case "prep": return "fa:prep:core"
        case "conj", "conj_sub": return "fa:conj:core"
        case "adj": return "fa:pos:adj"
        case "adv", "intj", "part": return "fa:pos:adv"
        case "propn", "num": return "fa:pos:propn_num"
        case "verb", "aux": return norm.hasSuffix("ن") ? "fa:form:NFIN" : "fa:tense:PRS"
        default: return "fa:pos:noun"
        }
    }

    func verbGlossAndNote(_ inf: String) -> FaVerbGloss {
        let all = faLex(FaGrammarRules.foldFa(inf))
        let base = all.first(where: { $0.pos == "verb" }) ?? all.first
        let short = FaGrammarRules.coreVerbs[inf]?.gloss ?? base?.shortGloss ?? inf
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [short]
        return FaVerbGloss(short: short, senses: senses, rom: base?.reading ?? "", unote: base?.usageNotes ?? "")
    }

    private func analyzeWord(raw: String, nextRaw: String) -> UniversalEntry? {
        let ezafe = FaGrammarRules.hasExplicitEzafe(raw)
        let norm = FaGrammarRules.foldFa(raw)
        guard !norm.isEmpty else { return nil }
        let nextN = FaGrammarRules.foldFa(nextRaw)
        let syntax = FaGrammarSyntax(host: self)

        if let e = analyzeSpokenRoOrCliticFa(raw: raw, norm: norm, nextN: nextN, ezafe: ezafe) { return e }
        if let e = analyzeClosedOrTehraniFa(raw: raw, norm: norm, nextN: nextN, ezafe: ezafe) { return e }
        if norm.count <= 64 && (norm.hasPrefix("می") || norm.hasPrefix("نمی")),
            let e = syntax.peelPersianVerb(raw: raw, norm: norm)
        {
            return e
        }
        if let e = analyzeBeZwnjAdverbFa(raw: raw, norm: norm) { return e }
        if let e = lookupInflOrLexFa(raw: raw, norm: norm, ezafe: ezafe) { return e }
        guard norm.count <= 64 else { return nil }
        return syntax.peelNominalFa(raw: raw, norm: norm, ezafe: ezafe)
            ?? syntax.peelPersianVerb(raw: raw, norm: norm)
    }

    private func analyzeBeZwnjAdverbFa(raw: String, norm: String) -> UniversalEntry? {
        guard
            raw.contains(FaGrammarRules.zwnj) && raw.hasPrefix("به\(FaGrammarRules.zwnj)")
                && norm.count >= 4 && norm.count <= 64
        else { return nil }
        let remBe = String(norm.dropFirst(2))
        guard
            let b = faLex(remBe).first
                ?? (remBe.hasSuffix("ی") ? faLex(String(remBe.dropLast())).first : nil)
        else { return nil }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: FaGrammarRules.normFa(raw), pos: "adv",
                shortGloss: String("in/with \(b.shortGloss)".prefix(18)),
                senses: ["به + \(b.lemma) (\(b.shortGloss))"], cards: helper.cards("fa:pos:adv"),
                reading: !b.reading.isEmpty ? "be-\(b.reading)" : "", subpos: "به+ZWNJ",
                morphemes: [
                    MorphemePiece(form: "به", gloss: "in/to", role: "prep"),
                    MorphemePiece(form: remBe, gloss: b.shortGloss, role: b.pos)
                ],
                meta: V2NotesConcepts(extraNote: "ZWNJ adverbial phrase with به.")
            )
        )
    }

    private func lookupInflOrLexFa(raw: String, norm: String, ezafe: Bool) -> UniversalEntry? {
        let inflAll = helper.queryInfl(norm, limit: 16)
        let bestLex = faLex(norm).first
        let preferInfl =
            !inflAll.isEmpty
            && (bestLex == nil || bestLex?.pos == "verb" || norm.hasPrefix("می") || norm.hasPrefix("نمی"))
        if preferInfl {
            let infl = inflAll[0]
            let vg = verbGlossAndNote(infl.lemma)
            let (fDict, fCards, fLbl) = FaGrammarRules.humanFaFeats(infl.features)
            let cards = enrichCardsFa(
                helper.cardsForIds(fCards), norm: norm, lem: infl.lemma, pos: infl.pos, ezafe: ezafe
            )
            let mGl = !fLbl.isEmpty ? "\(vg.short) (\(fLbl))" : vg.short
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: infl.lemma, pos: infl.pos, shortGloss: vg.short,
                    senses: vg.senses, cards: cards,
                    reading: FaGrammarRules.foldFa(infl.lemma) == norm ? vg.rom : "",
                    subpos: fLbl,
                    morphemes: [MorphemePiece(form: FaGrammarRules.normFa(raw), gloss: mGl, role: infl.pos)],
                    features: fDict, paradigm: faParadigm(infl.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: vg.unote, extraNote: vg.unote,
                        extraConcepts: ["fa:mi_be_verb_prefixes"]
                    )
                )
            )
        }
        guard let bestLex else { return nil }
        let initC = (bestLex.pos == "verb" && bestLex.lemma.hasSuffix("ن")) ? helper.cards("fa:form:NFIN") : []
        let cards = enrichCardsFa(initC, norm: norm, lem: bestLex.lemma, pos: bestLex.pos, ezafe: ezafe)
        let morphs =
            [MorphemePiece(form: FaGrammarRules.normFa(raw), gloss: bestLex.shortGloss, role: bestLex.pos)]
            + (ezafe ? [MorphemePiece(form: "ـِ", gloss: "ezafe (-e/-ye)", role: "linker")] : [])
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: bestLex.lemma, pos: bestLex.pos, shortGloss: bestLex.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(bestLex.senses, limit: 3), cards: cards,
                reading: bestLex.reading + (ezafe && !bestLex.reading.isEmpty ? "-e" : ""),
                subpos: ezafe ? "+ezafe" : bestLex.subpos, morphemes: morphs,
                features: ezafe ? ["ezafe": "yes"] : [:],
                paradigm: bestLex.pos == "verb" ? faParadigm(bestLex.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: bestLex.usageNotes, extraNote: bestLex.preferredNote,
                    extraConcepts: ezafe ? ["fa:ezafe_linker"] : []
                )
            )
        )
    }

    private func analyzeSpokenRoOrCliticFa(raw: String, norm: String, nextN: String, ezafe: Bool) -> UniversalEntry? {
        let roNextVerbs: Set<String> = [
            "میخوام", "میدونم", "دیدم", "گرفتم", "خریدم", "خوردم", "بده", "بگیر", "ببین"
        ]
        let isSpokenRo =
            norm == "رو" && !ezafe
            && (nextN.isEmpty || roNextVerbs.contains(nextN)
                || ["می", "نمی", "ب", "ن"].contains(where: nextN.hasPrefix))
        if isSpokenRo {
            let unote = helper.firstUsageNote(faLex("را"))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "را", pos: "part", shortGloss: "DO (spoken را)",
                    senses: ["spoken Tehrani form of را (specific direct-object postposition)"],
                    cards: helper.cards("fa:postp:ra", "fa:reg:tehrani"), reading: "ro",
                    subpos: "spoken را", morphemes: [MorphemePiece(form: raw, gloss: "DO (را)", role: "postp")],
                    features: ["register": "colloquial", "obj_ra": "yes"],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: ["fa:ra_object_marker", "fa:tehrani_spoken_shifts"]
                    )
                )
            )
        }
        guard let sp = FaGrammarRules.spokenPrepCliticsFa[norm] else { return nil }
        let isMano = norm == "منو"
        let cids = isMano ? ["fa:postp:ra", "fa:reg:tehrani"] : ["fa:clitic:pron", "fa:reg:tehrani"]
        let parenTail =
            sp.sufGloss.components(separatedBy: "(").last?.replacingOccurrences(of: ")", with: "") ?? sp.sufGloss
        let shortGl = isMano ? "me (DO)" : "\(sp.prepGloss) \(parenTail)"
        let pos = isMano ? "pron" : "prep"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.prepLem, pos: pos, shortGloss: shortGl,
                senses: [
                    isMano ? "spoken Tehrani من + را (‘me’)" : "spoken contraction of \(sp.prepLem) + \(sp.sufGloss)"
                ],
                cards: helper.cardsForIds(cids), reading: sp.reading, subpos: sp.sufGloss,
                morphemes: [
                    MorphemePiece(form: sp.prepLem, gloss: sp.prepGloss, role: pos),
                    MorphemePiece(form: isMano ? "و" : String(norm.suffix(1)), gloss: sp.sufGloss, role: "clitic")
                ],
                features: ["per": sp.per, "num": sp.num, "register": "colloquial"],
                meta: V2NotesConcepts(
                    extraNote: "Spoken Tehrani contraction of \(sp.prepLem) + \(isMano ? "را" : sp.sufGloss).",
                    conceptPos: "prep",
                    extraConcepts: ["fa:enclitic_pronouns", "fa:tehrani_spoken_shifts"]
                )
            )
        )
    }

    private func analyzeClosedOrTehraniFa(raw: String, norm: String, nextN: String, ezafe: Bool) -> UniversalEntry? {
        if let sp = FaGrammarRules.closedFa[norm] {
            var pos = sp.pos
            if (norm == "این" || norm == "آن")
                && (nextN.isEmpty || Set(["را", "رو", "است", "بود", "نیست", "که", "هم"]).contains(nextN))
            {
                pos = "pron"
            }
            let cl = enrichCardsFa(helper.cards(sp.cardId), norm: norm, lem: sp.lemma, pos: pos, ezafe: ezafe)
            let u1 = helper.firstUsageNote(faLex(FaGrammarRules.foldFa(sp.lemma)))
            let unote = u1.isEmpty ? helper.firstUsageNote(faLex(norm)) : u1
            let par = ((pos == "verb" || pos == "aux") && sp.lemma.hasSuffix("ن")) ? faParadigm(sp.lemma) : [:]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: sp.reading,
                    subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: FaGrammarRules.normFa(raw), gloss: sp.gloss, role: pos)],
                    features: ezafe ? ["ezafe": "yes"] : [:], paradigm: par,
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: norm == "را" ? ["fa:ra_object_marker"] : []
                    )
                )
            )
        }
        guard let (stdLem, noteT) = FaGrammarRules.tehraniLexMap[norm] else { return nil }
        let b = faLex(FaGrammarRules.foldFa(stdLem)).first
        let cl = enrichCardsFa(helper.cards("fa:reg:tehrani"), norm: norm, lem: stdLem, pos: "noun", ezafe: ezafe)
        let rom = norm == "خونه" ? "khune" : (norm == "نون" ? "nun" : "")
        var feats: [String: String] = ["register": "colloquial"]
        if ezafe { feats["ezafe"] = "yes" }
        let fallbackShort = noteT.components(separatedBy: " (").first ?? noteT
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: stdLem, pos: "noun", shortGloss: b?.shortGloss ?? fallbackShort,
                senses: [noteT], cards: cl, reading: rom, subpos: "spoken Tehrani",
                morphemes: [
                    MorphemePiece(form: FaGrammarRules.normFa(raw), gloss: b?.shortGloss ?? stdLem, role: "noun")
                ],
                features: feats,
                meta: V2NotesConcepts(
                    extraNote: "Spoken Tehrani ân → un shift of \(stdLem).",
                    extraConcepts: ["fa:tehrani_spoken_shifts"]
                )
            )
        )
    }
}
