import Foundation

/// Offline Polish (`pl`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class PlGrammarAnalyzer: V2GrammarAnalyzing {
    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func plLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 700)
    }

    private func plInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: PlGrammarRules.rawChunkRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: PlGrammarRules.punctRegex) {
                kind = "punct"
            } else if V2GrammarPackHelper.isAsciiDigits(v) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: PlGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "pl:pos:propn_num"))
            default:
                let norm = PlGrammarRules.foldPl(piece.raw)
                var rm = helper.store.registerMarkers[norm]
                if rm != nil && norm == "dobra" && piece.raw.lowercased() == "dobrą" { rm = nil }
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let sentStart = helper.isSentenceStart(tokens, endPuncts: PlGrammarRules.endPuncts)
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
        let joined = wToks.map { PlGrammarRules.foldPl($0.raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let (constructions, hasPanPani) = PlGrammarRules.detectConstructions(wToks)
        let lemsSeen = Set(wToks.compactMap { $0.primary?.lemma })
        let regStatus: String
        if !regFlags.isEmpty {
            regStatus = "chat_slang_detected"
        } else if hasPanPani {
            regStatus = "formal_pan_pani"
        } else if lemsSeen.contains("ty") || lemsSeen.contains("twój") {
            regStatus = "informal_ty"
        } else {
            regStatus = "standard"
        }
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCards(_ base: [UniversalCard], low: String, norm: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            out.append(card)
        }
        if low == "się" || norm == "sie" { push("pl:refl:sie") }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push("pl:prep:core")
        case "conj", "conj_sub": push("pl:conj:core")
        case "part": push("pl:part:core")
        case "pron": push("pl:pron:core")
        case "adj", "det": push("pl:pos:adj")
        case "adv", "intj": push("pl:pos:adv")
        case "propn", "num": push("pl:pos:propn_num")
        case "verb", "aux": push((low.hasSuffix("ć") || low.hasSuffix("c")) ? "pl:form:NFIN" : "pl:tense:PRS")
        default:
            push("pl:pos:noun")
            push("pl:case:NOM")
        }
        return out
    }

    private func analyzeWord(_ raw: String, isSentStart: Bool, depth: Int) -> UniversalEntry? {
        let low = raw.lowercased()
        let norm = PlGrammarRules.foldPl(raw)
        if let e = analyzeHostOrPoliteOrByc(raw, low: low, isSentStart: isSentStart) { return e }
        if let e = tryMobileCliticVerb(raw, low: low) { return e }
        if let e = analyzeClosedExact(raw, low: low, norm: norm) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm) { return e }
        if let e = tryPrefixOrFallback(raw, low: low, norm: norm, depth: depth) { return e }
        if raw.first?.isUppercase == true {
            let gl = String(raw.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw))"], cards: helper.cards("pl:pos:propn_num"),
                    subpos: "name", morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
                )
            )
        }
        return nil
    }

    private func analyzeHostOrPoliteOrByc(_ raw: String, low: String, isSentStart: Bool) -> UniversalEntry? {
        if let spec = PlGrammarRules.mobileHostCliticsPl[low] {
            let secondCid = spec.features["mood"] == "cond" ? "pl:mood:COND" : "pl:conj:core"
            let basePart = String(raw.dropLast(spec.cliticSuffix.count))
            let perNum = "\(spec.features["per"] ?? "")\(spec.features["num"] ?? "")"
            var feats = spec.features
            feats["mobile_clitic"] = "yes"
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss,
                    senses: ["\(spec.lemma) + mobile person/conditional clitic -\(spec.cliticSuffix) (\(spec.gloss))"],
                    cards: helper.cards("pl:clitic:mobile", secondCid), subpos: "+-\(spec.cliticSuffix) clitic",
                    morphemes: [
                        MorphemePiece(form: basePart, gloss: spec.lemma, role: spec.pos),
                        MorphemePiece(form: spec.cliticSuffix, gloss: perNum, role: "clitic")
                    ],
                    features: feats,
                    meta: V2NotesConcepts(
                        extraNote:
                            "Mobile clitic -\(spec.cliticSuffix) hopped forward onto “\(basePart)”, leaving the following -ł verb stem bare.",
                        extraConcepts: ["pl:mobile_clitics"]
                    )
                )
            )
        }
        let sentStartPan: Set<String> = ["pani", "panią", "państwo", "pana", "panu", "panie"]
        if let pan = PlGrammarRules.panPaniForms[low], raw.first?.isUppercase == true,
            !isSentStart || sentStartPan.contains(low)
        {
            let cids = low == "panie" ? ["pl:reg:pan_pani", "pl:case:VOC"] : ["pl:reg:pan_pani"]
            let unote = helper.firstUsageNote(plLex(PlGrammarRules.foldPl(pan.lemma)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: pan.lemma.lowercased(), pos: "pron", shortGloss: pan.gloss,
                    senses: ["polite 3rd-person Polish address \(pan.lemma) (\(pan.caseTag))"],
                    cards: helper.cardsForIds(cids), subpos: "polite (\(pan.caseTag))",
                    morphemes: [MorphemePiece(form: raw, gloss: pan.gloss, role: "pron")],
                    features: [
                        "case": V2GrammarPackHelper.beforeFirst("/", in: pan.caseTag), "politeness": "pan_pani"
                    ],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: ["pl:pan_pani_register", "pl:seven_cases"]
                    )
                )
            )
        }
        if let spec = PlGrammarRules.bycFormsPl[low] {
            let tCid: String
            if spec.features["tense"] == "past" {
                tCid = "pl:tense:PST"
            } else if spec.features["tense"] == "fut" {
                tCid = "pl:tense:FUT"
            } else if spec.features["mood"] == "imp" {
                tCid = "pl:mood:IMP"
            } else {
                tCid = "pl:tense:PRS"
            }
            let isMobPast =
                spec.subpos.contains("past")
                && ["em", "am", "eś", "aś", "śmy", "ście"].contains { low.hasSuffix($0) }
            let cids = isMobPast ? [tCid, "pl:clitic:mobile"] : [tCid]
            let unote = helper.firstUsageNote(plLex("byc"))
            let short =
                spec.subpos.contains("fut")
                ? "will be" : (spec.subpos.contains("past") ? "was / were" : "am / is / are")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "być", pos: "aux", shortGloss: short,
                    senses: ["być (‘to be’) — \(spec.subpos)"], cards: helper.cardsForIds(cids),
                    subpos: spec.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: "be (\(spec.subpos))", role: "aux")],
                    features: spec.features,
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, conceptPos: "verb",
                        extraConcepts: isMobPast ? ["pl:mobile_clitics"] : []
                    )
                )
            )
        }
        return nil
    }

    private func tryMobileCliticVerb(_ raw: String, low: String) -> UniversalEntry? {
        let lStems = ["ł", "ła", "ło", "li", "ły"]
        for rule in PlGrammarRules.verbMobileEndingsPl {
            guard low.hasSuffix(rule.suffix), low.count - rule.suffix.count >= 3 else { continue }
            let stemL = String(low.dropLast(rule.suffix.count))
            guard lStems.contains(where: { stemL.hasSuffix($0) }) else { continue }
            let infl = plInfl(PlGrammarRules.foldPl(stemL)).filter { $0.pos == "verb" }
            guard let exact = infl.first(where: { $0.surf.lowercased() == stemL }) ?? infl.first else { continue }
            let lem = exact.lemma
            let lemRows = plLex(PlGrammarRules.foldPl(lem))
            let base = lemRows.first(where: { $0.pos == "verb" }) ?? lemRows.first
            let short = base?.shortGloss ?? lem
            let unote = base?.usageNotes ?? ""
            let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
            var cids = [rule.features["mood"] == "cond" ? "pl:mood:COND" : "pl:tense:PST", "pl:clitic:mobile"]
            if asp == "pfv" { cids.append("pl:asp:PFV") } else if asp == "impf" { cids.append("pl:asp:IPFV") }
            var fOut = rule.features
            if stemL.hasSuffix("li") {
                fOut["gen"] = "m.pers"
            } else if stemL.hasSuffix("ła") {
                fOut["gen"] = "f"
            } else if stemL.hasSuffix("ł") {
                fOut["gen"] = "m"
            } else if stemL.hasSuffix("ło") {
                fOut["gen"] = "n"
            }
            if !asp.isEmpty { fOut["asp"] = asp }
            let lbl = [
                "\(fOut["per"] ?? "")\(fOut["num"] ?? "")", fOut["gen"] ?? "", fOut["tense"] ?? "",
                fOut["mood"] ?? "", asp
            ].filter { !$0.isEmpty }.joined(separator: " ")
            let senses = base.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [lem]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: lem, pos: "verb", shortGloss: short, senses: senses,
                    cards: helper.cardsForIds(cids), subpos: lbl,
                    morphemes: [
                        MorphemePiece(
                            form: String(raw.dropLast(rule.suffix.count)), gloss: "\(short) (-ł stem)", role: "verb")
                    ] + rule.morphemes,
                    features: fOut,
                    meta: V2NotesConcepts(
                        usageNotes: unote,
                        extraNote: unote.isEmpty ? "Gendered -ł stem + Polish mobile clitic (-\(rule.suffix))." : unote,
                        extraConcepts: [
                            "pl:mobile_clitics", fOut["gen"] == "m.pers" ? "pl:virile_gender" : "pl:aspect_pairs"
                        ]
                    )
                )
            )
        }
        return nil
    }

    private func analyzeClosedExact(_ raw: String, low: String, norm: String) -> UniversalEntry? {
        guard let spec = PlGrammarRules.closedExactPl[low] else { return nil }
        let prepGov = PlGrammarRules.prepCasesPl[low]
        let unote = helper.firstUsageNote(plLex(PlGrammarRules.foldPl(spec.lemma)))
        let extraC: [String]
        if low == "się" {
            extraC = ["pl:reflexive_sie"]
        } else if spec.pos == "prep" || spec.pos == "pron" || spec.pos == "det" {
            extraC = ["pl:seven_cases"]
        } else {
            extraC = []
        }
        let govTail = prepGov.map { " — governs \($0)" } ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss,
                senses: ["\(spec.gloss) (\(spec.lemma))\(govTail)"],
                cards: enrichCards([], low: low, norm: norm, pos: spec.pos),
                subpos: prepGov.map { "+\(V2GrammarPackHelper.beforeFirst(" ", in: $0))" } ?? spec.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: spec.gloss, role: spec.pos)],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: extraC)
            )
        )
    }

    private func analyzeLexOrInfl(_ raw: String, low: String, norm: String) -> UniversalEntry? {
        let bestLex = plLex(norm).min { a, b in
            let ka = a.surf.lowercased() == low ? 0 : 1
            let kb = b.surf.lowercased() == low ? 0 : 1
            return ka != kb ? ka < kb : a.freqRank < b.freqRank
        }
        let bestInfl = pickBestPlInfl(low: low, norm: norm)
        if let bi = bestInfl, shouldUsePlInfl(low: low, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, low: low, norm: norm, row: bi)
        }
        if let bl = bestLex {
            return buildLexEntry(raw, low: low, norm: norm, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func pickBestPlInfl(low: String, norm: String) -> GrammarInflRow? {
        plInfl(norm).min { a, b in
            let ka = (
                a.surf.lowercased() == low ? 0 : 1,
                a.pos == "verb" ? 0 : 1,
                (a.features.contains("NOM") || a.features.contains("ACC") || a.features.contains("PRS")
                    || a.features.contains("PST")) ? 0 : 1
            )
            let kb = (
                b.surf.lowercased() == low ? 0 : 1,
                b.pos == "verb" ? 0 : 1,
                (b.features.contains("NOM") || b.features.contains("ACC") || b.features.contains("PRS")
                    || b.features.contains("PST")) ? 0 : 1
            )
            return ka < kb
        }
    }

    private func shouldUsePlInfl(low: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow) -> Bool {
        let lexExact =
            bestLex != nil && bestLex!.surf.lowercased() == low && !(bestLex!.pos == "intj" && bestLex!.freqRank > 5000)
        let inflExact = bestInfl.surf.lowercased() == low
        if !inflExact && lexExact { return false }
        if let bl = bestLex, lexExact {
            if bestInfl.pos != "verb" && ["prep", "conj", "part", "adv", "intj"].contains(bl.pos) { return false }
            if bestInfl.pos != "verb" && ["noun", "adj", "adv", "part"].contains(bl.pos) && bl.lemma.lowercased() == low
            {
                return false
            }
        }
        return true
    }

    private func buildInflEntry(_ raw: String, low: String, norm: String, row: GrammarInflRow) -> UniversalEntry {
        let allLem = plLex(PlGrammarRules.foldPl(row.lemma))
        let filtered = allLem.filter { $0.pos == row.pos || $0.pos == "propn" }
        let lemRows = filtered.isEmpty ? allLem : filtered
        let lemLow = row.lemma.lowercased()
        let base = lemRows.min { a, b in
            let ka = a.surf.lowercased() == lemLow ? 0 : 1
            let kb = b.surf.lowercased() == lemLow ? 0 : 1
            return ka != kb ? ka < kb : a.freqRank < b.freqRank
        }
        let pos = (base?.pos == "propn" || row.lemma.first?.isUppercase == true) ? "propn" : row.pos
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = PlGrammarRules.humanPlFeats(row.features, aspect: asp)
        let cards = enrichCards(helper.cardsForIds(fr.cardIds), low: low, norm: norm, pos: pos)
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        var extraC: [String] = []
        if fr.features["case"] != nil {
            extraC.append("pl:seven_cases")
        } else if !asp.isEmpty {
            extraC.append("pl:aspect_pairs")
        }
        if fr.features["gen"] == "m.pers" { extraC.append("pl:virile_gender") }
        let reading = (base != nil && row.surf.lowercased() == base!.surf.lowercased()) ? base!.reading : ""
        let senses = base.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [row.lemma]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: pos, shortGloss: short, senses: senses,
                cards: cards, reading: reading, subpos: fr.label,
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
        _ raw: String, low: String, norm: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        let gen = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "gen")
        let asp = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "asp")
        var fDict: [String: String] = [:]
        var cards: [UniversalCard] = []
        var fLbl = row.subpos
        if !gen.isEmpty { fDict["gen"] = gen }
        if !asp.isEmpty {
            fDict["asp"] = asp
            if let ac = helper.store.cards[asp == "pfv" ? "pl:asp:PFV" : "pl:asp:IPFV"] { cards.append(ac) }
        }
        if row.pos == "verb", let bi = bestInfl, bi.surf.lowercased() == low {
            let fr = PlGrammarRules.humanPlFeats(bi.features, aspect: asp)
            fDict = fr.features
            cards = helper.cardsForIds(fr.cardIds)
            fLbl = fr.label
        }
        let enriched = enrichCards(cards, low: low, norm: norm, pos: row.pos)
        let extraC = row.pos == "noun" ? ["pl:seven_cases"] : (!asp.isEmpty ? ["pl:aspect_pairs"] : [])
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses), cards: enriched,
                reading: row.reading, subpos: fLbl,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)],
                features: fDict,
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote, extraConcepts: extraC)
            )
        )
    }

    private func tryPrefixOrFallback(_ raw: String, low: String, norm: String, depth: Int) -> UniversalEntry? {
        if depth < 2 && low.hasPrefix("naj") && low.count >= 6 {
            if let inner = analyzeWord(String(raw.dropFirst(3)), isSentStart: false, depth: depth + 1),
                inner.pos == "adj" || inner.pos == "adv"
            {
                return inner.replacing(
                    surface: raw,
                    shortGloss: String(("most " + inner.shortGloss).prefix(18)),
                    subpos: "sup",
                    morphemes: [MorphemePiece(form: "naj", gloss: "most (sup.)", role: "prefix")] + inner.morphemes
                )
            }
        }
        if depth < 2 && low.hasPrefix("nie") && low.count >= 6 {
            if let inner = analyzeWord(String(raw.dropFirst(3)), isSentStart: false, depth: depth + 1),
                ["adj", "adv", "noun", "verb"].contains(inner.pos)
            {
                return inner.replacing(
                    surface: raw,
                    shortGloss: String(("un-" + inner.shortGloss).prefix(18)),
                    lemma: "nie" + inner.lemma,
                    morphemes: [MorphemePiece(form: "nie", gloss: "not/un-", role: "prefix")] + inner.morphemes
                )
            }
        }
        if low.count >= 5 && (low.hasSuffix("no") || low.hasSuffix("to")) {
            let tail2 = String(low.suffix(2))
            for infEnd in ["ć", "ać", "ić", "yć"] {
                guard
                    let b = plLex(PlGrammarRules.foldPl(String(low.dropLast(2)) + infEnd)).first(where: {
                        $0.pos == "verb"
                    })
                else { continue }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["impersonal past (-\(tail2)) of \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards("pl:form:PTCP"), subpos: "impers. past",
                        morphemes: [
                            MorphemePiece(form: String(raw.dropLast(2)), gloss: b.shortGloss, role: "verb"),
                            MorphemePiece(form: tail2, gloss: "was ~ed", role: "suffix")
                        ],
                        features: ["form": "impers", "tense": "past"],
                        meta: V2NotesConcepts(
                            extraNote: "Impersonal Polish past (-\(tail2)) of \(b.lemma).",
                            extraConcepts: ["core:passive"]
                        )
                    )
                )
            }
        }
        return tryDeclensionFallback(raw, low: low, norm: norm)
    }

    private func tryDeclensionFallback(_ raw: String, low: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 5 else { return nil }
        let nomPos: Set<String> = ["noun", "adj", "propn"]
        var extraDecl: [(String, String, String)] = []
        if low.hasSuffix("ości") && low.count >= 6 {
            extraDecl.append((String(norm.dropLast(4)) + "osc", "pl:case:GEN", "gen/dat/loc f (-ość)"))
        }
        if (norm.hasSuffix("ii") || norm.hasSuffix("ji")) && norm.count >= 5 {
            extraDecl.append((String(norm.dropLast(1)) + "a", "pl:case:GEN", "gen/dat/loc f (-ia/-ja)"))
        }
        if norm.hasSuffix("ej") && norm.count >= 5 {
            extraDecl.append((String(norm.dropLast(2)) + "y", "pl:case:GEN", "gen/dat/loc f"))
            extraDecl.append((String(norm.dropLast(2)) + "i", "pl:case:GEN", "gen/dat/loc f"))
        }
        for (candN, caseCid, lbl) in extraDecl {
            if let b = plLex(candN).first(where: { nomPos.contains($0.pos) }) {
                return buildDeclEntry(raw, low: low, norm: norm, b: b, caseCid: caseCid, lbl: lbl, caseVal: "gen")
            }
        }
        for (suf, caseCid, lbl) in PlGrammarRules.caseSuffixesPl {
            let check = (suf == "ą" || suf == "ę") ? low : norm
            guard check.hasSuffix(suf), check.count - suf.count >= 3 else { continue }
            let st = String(norm.dropLast(suf.count))
            for add in ["", "y", "i", "a", "o", "ek"] {
                if let b = plLex(st + add).first(where: { nomPos.contains($0.pos) }) {
                    let cVal = V2GrammarPackHelper.afterLast(":", in: caseCid).lowercased()
                    return buildDeclEntry(raw, low: low, norm: norm, b: b, caseCid: caseCid, lbl: lbl, caseVal: cVal)
                }
            }
        }
        return nil
    }

    private func buildDeclEntry(
        _ raw: String, low: String, norm: String, b: GrammarLexRow, caseCid: String, lbl: String, caseVal: String
    ) -> UniversalEntry {
        helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cards: enrichCards(helper.cards(caseCid), low: low, norm: norm, pos: b.pos),
                subpos: lbl, morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (\(lbl))", role: b.pos)],
                features: ["case": caseVal],
                meta: V2NotesConcepts(
                    extraNote: "Declined form (\(lbl)) of \(b.lemma).", extraConcepts: ["pl:seven_cases"]
                )
            )
        )
    }
}
