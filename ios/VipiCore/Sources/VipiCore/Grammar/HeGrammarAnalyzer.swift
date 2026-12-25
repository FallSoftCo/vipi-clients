import Foundation

/// Offline Modern Hebrew (`he`, RTL Abjad) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class HeGrammarAnalyzer: V2GrammarAnalyzing {
    private static let binyanJsonRegex = try! NSRegularExpression(pattern: #""binyan"\s*:\s*"([^"]+)""#)

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: true)
    }

    func heLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexRtlOrIndic(norm, includeDet: false)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: HeGrammarRules.tokenRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: HeGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: HeGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: HeGrammarRules.heCharRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "he:pos:propn_num"))
            default:
                let ord = pieceToOrd[pi] ?? 0
                let prevW = ord > 0 ? rawPieces[wIdxs[ord - 1]].raw : ""
                let nextW = ord + 1 < wIdxs.count ? rawPieces[wIdxs[ord + 1]].raw : ""
                tokens.append(resolveHeWordToken(piece, prevW: prevW, nextW: nextW, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { HeGrammarRules.foldHe(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined)
        let constructions = HeGrammarSyntax.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveHeWordToken(
        _ piece: V2RawPiece, prevW: String, nextW: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = HeGrammarRules.foldHe(piece.raw)
        let rm = helper.store.registerMarkers[norm]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        var prim = analyzeWord(raw: piece.raw, prevRaw: prevW, nextRaw: nextW)
        if prim == nil, let rm {
            prim = helper.buildEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.localForm, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("he:pos:adv"), subpos: rm.variety.lowercased(),
                    morphemes: [MorphemePiece(form: piece.raw, gloss: String(rm.stdEquiv.prefix(18)), role: "slang")],
                    features: ["register": rm.variety.lowercased()],
                    meta: V2NotesConcepts(
                        extraNote: rm.note,
                        extraConcepts: ["core:register", "core:discourse_marker"]
                    )
                )
            )
        }
        var cNotes: [String] = []
        if let rm { cNotes.append(rm.note) }
        if V2GrammarPackHelper.containsMatch(piece.raw, regex: HeGrammarRules.niqqudRegex) {
            cNotes.append("Niqqud vowel marks stripped for normalized lookup while informing prefix vocalization.")
        }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: cNotes, primary: prim
        )
    }

    private func heParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 40) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                if out["1s_past"] == nil && ps.isSuperset(of: ["V", "1", "SG", "PST"]) {
                    out["1s_past"] = surf
                } else if out["m_sg_pres"] == nil && (ps.contains("PRS") || ps.contains("V.PTCP"))
                    && ps.contains("MASC") && ps.contains("SG")
                {
                    out["m_sg_pres"] = surf
                } else if out["3ms_fut"] == nil && ps.isSuperset(of: ["V", "3", "SG", "FUT", "MASC"]) {
                    out["3ms_fut"] = surf
                } else if out["infinitive"] == nil && (ps.contains("NFIN") || ps.contains("V.MSDR")) {
                    out["infinitive"] = surf.hasPrefix("ל") ? surf : "ל\(surf)"
                }
            }
            return out
        }
    }

    private func binyanCardForLemma(_ lem: String, subpos: String = "", extraJson: String = "") -> (String, String) {
        if let jb = extractBinyanFromJson(extraJson), let hit = HeGrammarRules.binyanCards[jb] { return hit }
        if let hit = HeGrammarRules.binyanCards[subpos.lowercased()] { return hit }
        for r in heLex(HeGrammarRules.foldHe(lem)) where r.pos == "verb" {
            if let hit = HeGrammarRules.binyanCards[r.subpos.lowercased()] { return hit }
            if let jb = extractBinyanFromJson(r.extraJson), let hit = HeGrammarRules.binyanCards[jb] { return hit }
        }
        let ln = HeGrammarRules.foldHe(lem)
        let cs = Array(ln)
        if ["הת", "הסת", "השת", "הצט", "הזד"].contains(where: ln.hasPrefix) {
            return ("he:binyan:hitpael", "Hitpa'el")
        }
        if cs.count >= 4 && ln.hasPrefix("הו") && !String(cs.dropFirst(2)).contains("י") {
            return ("he:binyan:hufal", "Huf'al")
        }
        if cs.count >= 4 && ln.hasPrefix("ה") && String(cs.dropFirst(2)).contains("י") {
            return ("he:binyan:hifil", "Hif'il")
        }
        if cs.count >= 4 && ln.hasPrefix("נ") { return ("he:binyan:nifal", "Nif'al") }
        if cs.count == 4 && cs[1] == "ו" { return ("he:binyan:pual", "Pu'al") }
        if cs.count == 4 && cs[1] == "י" { return ("he:binyan:piel", "Pi'el") }
        return ("he:binyan:paal", "Pa'al")
    }

    private func extractBinyanFromJson(_ extraJson: String) -> String? {
        guard extraJson.hasPrefix("{") else { return nil }
        let ns = extraJson as NSString
        guard let m = Self.binyanJsonRegex.firstMatch(in: extraJson, range: NSRange(location: 0, length: ns.length)),
            m.numberOfRanges >= 2, m.range(at: 1).location != NSNotFound
        else { return nil }
        return ns.substring(with: m.range(at: 1)).lowercased()
    }

    func enrichCardsHe(_ initial: [UniversalCard], norm: String, pos: String, binyanCid: String = "") -> [UniversalCard]
    {
        var cards = initial
        if pos == "verb" && !binyanCid.isEmpty,
            let bc = helper.store.cards[binyanCid],
            !cards.contains(where: { $0.cardId == bc.cardId })
        {
            cards.append(bc)
        }
        if !cards.isEmpty { return cards }
        if pos == "verb" || pos == "aux" {
            return helper.cards(binyanCid.isEmpty ? "he:binyan:paal" : binyanCid, "he:tense:PRS")
        }
        return helper.cards(defaultHeCardId(norm: norm, pos: pos))
    }

    private func defaultHeCardId(norm: String, pos: String) -> String {
        if norm == "יש" || norm == "אין" { return "he:pred:yesh_ein" }
        if norm == "לא" || norm == "אל" { return "he:neg:lo_al" }
        if norm == "את" && (pos == "prep" || pos == "part") { return "he:part:et" }
        switch pos {
        case "pron": return "he:pron:core"
        case "prep": return "he:prep:core"
        case "conj", "conj_sub": return "he:conj:core"
        case "adj": return "he:pos:adj"
        case "adv", "intj", "part": return "he:pos:adv"
        case "propn", "num": return "he:pos:propn_num"
        default: return "he:pos:noun"
        }
    }

    private func analyzeWord(raw: String, prevRaw: String, nextRaw: String) -> UniversalEntry? {
        let clean = HeGrammarRules.stripNiqqud(raw)
        let norm = HeGrammarRules.foldHe(raw)
        guard !norm.isEmpty else { return nil }
        let nextNorm = HeGrammarRules.foldHe(nextRaw)

        if norm == "את" { return analyzeEtOrAt(raw: raw, nextNorm: nextNorm) }
        if norm == "אל" && nextNorm.hasPrefix("ת") {
            let nxtInfl = helper.queryInfl(nextNorm)
            if raw.unicodeScalars.contains("\u{05B7}")
                || nxtInfl.contains(where: { $0.features.contains("FUT") && $0.features.contains("2") })
            {
                let unote = helper.firstUsageNote(heLex("אל"))
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: "אל", pos: "adv", shortGloss: "don’t! (neg. imp.)",
                        senses: ["negative command particle אַל (+ 2nd-person future verb)"],
                        cards: helper.cards("he:neg:lo_al"), reading: "al", subpos: "neg. command",
                        morphemes: [MorphemePiece(form: "אל", gloss: "don’t!", role: "particle")],
                        features: ["neg": "yes", "mood": "prohibitive"],
                        meta: V2NotesConcepts(
                            usageNotes: unote, extraNote: unote, conceptPos: "part",
                            extraConcepts: ["core:negation", "core:imperative"]
                        )
                    )
                )
            }
        }
        if let sp = HeGrammarRules.prefAtom[norm] {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: norm, pos: sp.role, shortGloss: sp.gloss,
                    senses: ["Hebrew prefix/particle \(norm) (\(sp.gloss))"],
                    cards: helper.cards(sp.cardId), reading: sp.rom, subpos: "proclitic",
                    morphemes: [MorphemePiece(form: norm, gloss: sp.gloss, role: sp.role)],
                    meta: V2NotesConcepts(extraConcepts: ["he:proclitic_prefixes"])
                )
            )
        }
        if clean.contains("\"") && norm.count >= 2 {
            return analyzeHebrewAcronym(raw: raw, clean: clean, norm: norm)
        }
        var direct = lookupBareStem(stemNorm: norm, rawDisplay: raw, afterHa: false)
        if let d = direct, shouldPreferHaArticleOverVerbHe(norm: norm, prevRaw: prevRaw, direct: d) {
            direct = nil
        }
        if let direct { return direct }
        guard norm.count <= 64 else { return nil }
        return peelProcliticChain(raw: raw, norm: norm)
    }

    private func shouldPreferHaArticleOverVerbHe(norm: String, prevRaw: String, direct: UniversalEntry) -> Bool {
        guard norm.hasPrefix("ה") && norm.count >= 3 && direct.pos == "verb" && heLex(norm).isEmpty else {
            return false
        }
        let remH = HeGrammarRules.fixFinalHe(String(norm.dropFirst()))
        let remNom = heLex(remH).filter { Set(["noun", "adj", "propn"]).contains($0.pos) }
        guard let firstNom = remNom.first else { return false }
        let prevNorm = HeGrammarRules.foldHe(prevRaw)
        let vRank = heLex(HeGrammarRules.foldHe(direct.lemma)).first(where: { $0.pos == "verb" })?.freqRank ?? 999_999
        let nomPreps: Set<String> = [
            "את", "של", "על", "אל", "עם", "מול", "לפני", "אחרי", "תחת", "בין", "ליד", "בתוך", "מתוך", "כל"
        ]
        let afterNomCtx =
            nomPreps.contains(prevNorm)
            || (!prevNorm.isEmpty && helper.queryInfl(prevNorm).contains(where: { $0.features.contains("CONST") }))
        return afterNomCtx || firstNom.freqRank < vRank
    }

    private func analyzeEtOrAt(raw: String, nextNorm: String) -> UniversalEntry {
        let scalars = Set(raw.unicodeScalars)
        let hasTsereSegol = scalars.contains("\u{05B5}") || scalars.contains("\u{05B6}")
        let hasPatach = scalars.contains("\u{05B7}")
        let nextLooksNominal =
            nextNorm.hasPrefix("ה")
            || Set(["זה", "זאת", "מי", "מה", "כל", "אותו", "אותה"]).contains(nextNorm)
            || (!nextNorm.isEmpty && heLex(nextNorm).contains(where: { $0.pos == "noun" || $0.pos == "propn" }))
        let unote = helper.firstUsageNote(heLex("את"))
        if hasPatach || (!hasTsereSegol && !nextLooksNominal && !nextNorm.isEmpty) {
            let nxtInfl = helper.queryInfl(nextNorm)
            if hasPatach
                || nxtInfl.contains(where: {
                    $0.features.contains("FEM") && ($0.features.contains("PRS") || $0.features.contains("PST"))
                })
            {
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: "את", pos: "pron", shortGloss: "you (f.sg)",
                        senses: ["2nd-person feminine singular subject pronoun (אַתְּ)"],
                        cards: helper.cards("he:pron:core"), reading: "at", subpos: "2f.sg",
                        morphemes: [MorphemePiece(form: "את", gloss: "you (f.sg)", role: "pron")],
                        features: ["per": "2", "num": "sg", "gen": "f"],
                        meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
                    )
                )
            }
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "את", pos: "prep", shortGloss: "DO (definite)",
                senses: [
                    "untranslatable definite direct-object marker (אֶת) before definite nouns, names & possessives"
                ],
                cards: helper.cards("he:part:et"), reading: "et", subpos: "def. DO marker",
                morphemes: [MorphemePiece(form: "את", gloss: "def. object", role: "particle")],
                features: ["def_obj": "yes"],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, conceptPos: "part",
                    extraConcepts: ["he:et_definite_object", "core:object", "core:definite"]
                )
            )
        )
    }

    private func analyzeHebrewAcronym(raw: String, clean: String, norm: String) -> UniversalEntry {
        if let rm = helper.store.registerMarkers[norm] {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: clean, pos: "adv",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("he:pos:adv"), subpos: "acronym slang",
                    morphemes: [MorphemePiece(form: raw, gloss: String(rm.stdEquiv.prefix(18)), role: "acronym")],
                    features: ["acronym": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: rm.note,
                        extraConcepts: ["core:register", "core:discourse_marker"]
                    )
                )
            )
        }
        let b = heLex(norm).first
        let posAc = b?.pos ?? "propn"
        let shortAc = b?.shortGloss ?? clean
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: clean, pos: posAc, shortGloss: shortAc,
                senses: b.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 2) }
                    ?? ["Hebrew acronym (ראשי תיבות): \(clean)"],
                cards: helper.cards("he:pos:propn_num"), reading: b?.reading ?? "",
                subpos: "acronym (ראשי תיבות)",
                morphemes: [MorphemePiece(form: raw, gloss: shortAc, role: posAc)],
                features: ["acronym": "yes"],
                meta: V2NotesConcepts(
                    extraNote: "Gershayim (״) before the final letter marks a Hebrew multi-word acronym."
                )
            )
        )
    }

    private func lookupBareStem(stemNorm: String, rawDisplay: String, afterHa: Bool) -> UniversalEntry? {
        if let sp = HeGrammarRules.inflectedPrepsHe[stemNorm] {
            let cid = sp.lemma == "את" ? "he:part:et" : (sp.lemma == "אין" ? "he:pred:yesh_ein" : "he:pron:prep_suf")
            let cids = cid != "he:pron:prep_suf" ? [cid, "he:pron:prep_suf"] : [cid]
            let unote = helper.firstUsageNote(heLex(HeGrammarRules.foldHe(sp.lemma)))
            let sufForm =
                (stemNorm.count > sp.prepForm.count && stemNorm.hasPrefix(sp.prepForm))
                ? String(stemNorm.dropFirst(sp.prepForm.count)) : String(stemNorm.suffix(1))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: rawDisplay, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.prepForm) + \(sp.sufGloss))"],
                    cards: helper.cardsForIds(cids), reading: sp.reading, subpos: sp.sufGloss,
                    morphemes: [
                        MorphemePiece(form: sp.prepForm, gloss: sp.prepGloss, role: sp.pos),
                        MorphemePiece(form: sufForm, gloss: sp.sufGloss, role: "pron")
                    ],
                    features: sp.features,
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: ["he:pronominal_preps", "core:clitic"]
                    )
                )
            )
        }
        if let sp = HeGrammarRules.closedHe[stemNorm] {
            return buildClosedHeEntry(stemNorm: stemNorm, rawDisplay: rawDisplay, sp: sp)
        }
        if let e = lookupLexOrInflHe(stemNorm: stemNorm, rawDisplay: rawDisplay, afterHa: afterHa) {
            return e
        }
        guard stemNorm.count <= 64 else { return nil }
        return HeGrammarSyntax.lookupProductive(host: self, stemNorm: stemNorm, rawDisplay: rawDisplay)
    }

    private func buildClosedHeEntry(
        stemNorm: String, rawDisplay: String, sp: HeGrammarRules.ClosedHeSpec
    ) -> UniversalEntry {
        let bCid: String
        if sp.pos != "verb" {
            bCid = ""
        } else if sp.subpos.contains("Pi'el") {
            bCid = "he:binyan:piel"
        } else if sp.subpos.contains("Hif'il") {
            bCid = "he:binyan:hifil"
        } else if sp.subpos.contains("Pa'al") {
            bCid = "he:binyan:paal"
        } else {
            bCid = ""
        }
        let cl = enrichCardsHe(helper.cards(sp.cardId), norm: stemNorm, pos: sp.pos, binyanCid: bCid)
        let u1 = helper.firstUsageNote(heLex(HeGrammarRules.foldHe(sp.lemma)))
        let unote = u1.isEmpty ? helper.firstUsageNote(heLex(stemNorm)) : u1
        let morphs: [MorphemePiece]
        if sp.subpos.hasPrefix("inf") && stemNorm.hasPrefix("ל") {
            let trimmedGloss = sp.gloss.hasPrefix("to ") ? String(sp.gloss.dropFirst(3)) : sp.gloss
            morphs = [
                MorphemePiece(form: "ל", gloss: "to (inf.)", role: "prefix"),
                MorphemePiece(form: String(stemNorm.dropFirst()), gloss: trimmedGloss, role: "verb")
            ]
        } else {
            morphs = [MorphemePiece(form: stemNorm, gloss: sp.gloss, role: sp.pos)]
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: rawDisplay, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: sp.reading,
                subpos: sp.subpos, morphemes: morphs,
                features: sp.subpos.hasPrefix("inf") ? ["form": "inf"] : [:],
                paradigm: sp.pos == "verb" ? heParadigm(sp.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: (sp.lemma == "יש" || sp.lemma == "אין") ? ["he:yesh_ein_possession"] : []
                )
            )
        )
    }

    private func lookupLexOrInflHe(stemNorm: String, rawDisplay: String, afterHa: Bool) -> UniversalEntry? {
        let foldedDbl = stemNorm.replacingOccurrences(of: "יי", with: "י").replacingOccurrences(of: "וו", with: "ו")
        var lexRows = heLex(stemNorm)
        if lexRows.isEmpty && foldedDbl != stemNorm { lexRows = heLex(foldedDbl) }
        var inflRows = helper.queryInfl(stemNorm)
        if inflRows.isEmpty && foldedDbl != stemNorm { inflRows = helper.queryInfl(foldedDbl) }
        let bestLex = lexRows.first
        let coreFeats = ["PST", "PRS", "FUT", "NFIN", "PL", "CONST"]
        let bestInfl = inflRows.min { a, b in
            let aKey = (coreFeats.contains(where: a.features.contains) ? 0 : 1, a.pos == "verb" ? 0 : 1)
            let bKey = (coreFeats.contains(where: b.features.contains) ? 0 : 1, b.pos == "verb" ? 0 : 1)
            return aKey < bKey
        }
        if let bestLex, shouldPreferHeLexOverInfl(bestLex: bestLex, bestInfl: bestInfl, afterHa: afterHa) {
            return buildHeFromLex(lex: bestLex, bestInfl: bestInfl, stemNorm: stemNorm, rawDisplay: rawDisplay)
        }
        return bestInfl.map { buildHeFromInfl(infl: $0, stemNorm: stemNorm, rawDisplay: rawDisplay) }
    }

    private func shouldPreferHeLexOverInfl(bestLex: GrammarLexRow, bestInfl: GrammarInflRow?, afterHa: Bool) -> Bool {
        guard let bestInfl else { return true }
        let vRank = heLex(HeGrammarRules.foldHe(bestInfl.lemma)).first(where: { $0.pos == "verb" })?.freqRank ?? 999_999
        let isStrongVerb =
            !afterHa && bestInfl.pos == "verb"
            && (bestInfl.features.contains("PRS") || bestInfl.features.contains("V.PTCP"))
            && vRank < bestLex.freqRank
        if isStrongVerb { return false }
        if Set(["prep", "adv", "conj", "pron", "intj", "num", "propn", "verb"]).contains(bestLex.pos) {
            return true
        }
        let inflIsObscureVerb =
            bestInfl.pos == "verb"
            && !["PRS", "V.PTCP", "PST", "NFIN"].contains(where: bestInfl.features.contains)
        return (bestLex.pos == "noun" || bestLex.pos == "adj") && (inflIsObscureVerb || bestLex.freqRank <= 3500)
    }

    private func buildHeFromLex(
        lex: GrammarLexRow, bestInfl: GrammarInflRow?, stemNorm: String, rawDisplay: String
    ) -> UniversalEntry {
        var (bCid, bLbl) =
            lex.pos == "verb"
            ? binyanCardForLemma(lex.lemma, subpos: lex.subpos, extraJson: lex.extraJson) : ("", "")
        let cs = Array(stemNorm)
        if lex.pos == "adj" && bCid.isEmpty && cs.count >= 4 && stemNorm.hasPrefix("מ") {
            if stemNorm.hasPrefix("מו") {
                bCid = "he:binyan:hufal"
            } else if cs.count >= 5 && cs[2] == "ו" {
                bCid = "he:binyan:pual"
            }
        }
        var fDict: [String: String] = [:]
        if !bLbl.isEmpty {
            fDict["binyan"] = bLbl
        } else if lex.subpos == "m" || lex.subpos == "f" {
            fDict["gen"] = lex.subpos
        }
        var fCards: [String] = (lex.pos == "adj" && !bCid.isEmpty) ? [bCid] : []
        var fLbl = bLbl.isEmpty ? lex.subpos : bLbl
        if let bestInfl, bestInfl.lemma == lex.lemma {
            let (fd2, fc2, fl2) = HeGrammarRules.humanHeFeats(bestInfl.features)
            for (k, v) in fd2 { fDict[k] = v }
            fCards.append(contentsOf: fc2)
            if !fl2.isEmpty { fLbl = "\(bLbl) \(fl2)".trimmingCharacters(in: .whitespaces) }
        }
        let cards = enrichCardsHe(helper.cardsForIds(fCards), norm: stemNorm, pos: lex.pos, binyanCid: bCid)
        return helper.buildEntry(
            V2EntrySpec(
                surface: rawDisplay, lemma: lex.lemma, pos: lex.pos, shortGloss: lex.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(lex.senses, limit: 3), cards: cards,
                reading: lex.reading, subpos: fLbl,
                morphemes: [MorphemePiece(form: stemNorm, gloss: lex.shortGloss, role: lex.pos)],
                features: fDict, paradigm: lex.pos == "verb" ? heParadigm(lex.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: lex.usageNotes, extraNote: lex.preferredNote, registerTag: lex.register,
                    extraConcepts: lex.pos == "verb" ? ["he:binyanim"] : []
                )
            )
        )
    }

    private func buildHeFromInfl(infl: GrammarInflRow, stemNorm: String, rawDisplay: String) -> UniversalEntry {
        let lemRows = heLex(HeGrammarRules.foldHe(infl.lemma))
        let base = lemRows.first(where: { $0.pos == infl.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [infl.lemma]
        let rom = (base != nil && HeGrammarRules.foldHe(base!.surf) == stemNorm) ? base!.reading : ""
        let unote = base?.usageNotes ?? ""
        let (bCid, bLbl) =
            infl.pos == "verb"
            ? binyanCardForLemma(infl.lemma, subpos: base?.subpos ?? "", extraJson: base?.extraJson ?? "") : ("", "")
        let (fd0, fCards, fl0) = HeGrammarRules.humanHeFeats(infl.features)
        var fDict = fd0
        var fLbl = fl0
        if !bLbl.isEmpty {
            fDict["binyan"] = bLbl
            fLbl = "\(bLbl) \(fLbl)".trimmingCharacters(in: .whitespaces)
        }
        let cards = enrichCardsHe(helper.cardsForIds(fCards), norm: stemNorm, pos: infl.pos, binyanCid: bCid)
        let isInfL = fDict["form"] == "inf" && stemNorm.hasPrefix("ל") && stemNorm.count >= 3
        let morphs: [MorphemePiece]
        if isInfL {
            morphs = [
                MorphemePiece(form: "ל", gloss: "to (inf.)", role: "prefix"),
                MorphemePiece(form: String(stemNorm.dropFirst()), gloss: short, role: "verb")
            ]
        } else {
            let gl = !fLbl.isEmpty ? "\(short) (\(fLbl))" : short
            morphs = [MorphemePiece(form: stemNorm, gloss: gl, role: infl.pos)]
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: rawDisplay, lemma: infl.lemma, pos: infl.pos, shortGloss: short,
                senses: senses, cards: cards, reading: rom, subpos: fLbl,
                morphemes: morphs, features: fDict,
                paradigm: infl.pos == "verb" ? heParadigm(infl.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: infl.pos == "verb" ? ["he:binyanim"] : []
                )
            )
        )
    }

    private func peelProcliticChain(raw: String, norm: String) -> UniversalEntry? {
        let hasAbsorbedHa = V2GrammarPackHelper.containsMatch(raw, regex: HeGrammarRules.defPrepNiqqudRegex)
        let haAllowedPron: Set<String> = ["זה", "זאת", "אלה", "אלו", "הוא", "היא", "הם", "הן"]
        for (pStr, atoms) in HeGrammarRules.prefixChainsHe {
            guard norm.hasPrefix(pStr) && norm.count - pStr.count >= 2 else { continue }
            let rem = HeGrammarRules.fixFinalHe(String(norm.dropFirst(pStr.count)))
            var stemCands = [rem]
            if (rem.hasPrefix("וו") || rem.hasPrefix("יי")) && rem.count >= 3 {
                stemCands.append(String(rem.dropFirst()))
            }
            if atoms.last == "ל" { stemCands.insert("ל\(rem)", at: 0) }
            for cand in stemCands {
                guard
                    let hit = lookupBareStem(
                        stemNorm: cand, rawDisplay: raw, afterHa: atoms.last == "ה" || hasAbsorbedHa
                    )
                else { continue }
                guard
                    isValidPrefixedHitHe(
                        lastAtom: atoms.last ?? "", cand: cand, hit: hit, haAllowedPron: haAllowedPron
                    )
                else { continue }
                return mergePrefixedHeEntry(
                    raw: raw, hit: hit, atoms: atoms, cand: cand, rem: rem, hasAbsorbedHa: hasAbsorbedHa
                )
            }
        }
        return nil
    }

    private func isValidPrefixedHitHe(
        lastAtom: String, cand: String, hit: UniversalEntry, haAllowedPron: Set<String>
    ) -> Bool {
        let hTense = hit.features["tense"]
        if lastAtom == "ה" {
            if hit.pos == "verb" && (hTense == "past" || hTense == "fut") { return false }
            if Set(["prep", "conj", "conj_sub"]).contains(hit.pos)
                || (hit.pos == "pron" && !haAllowedPron.contains(cand))
            {
                return false
            }
        }
        if Set(["ב", "כ", "מ"]).contains(lastAtom) && hit.pos == "verb"
            && (hTense == "past" || hTense == "fut")
        {
            return false
        }
        return true
    }

    private func mergePrefixedHeEntry(
        raw: String, hit: UniversalEntry, atoms: [String],
        cand: String, rem: String, hasAbsorbedHa: Bool
    ) -> UniversalEntry {
        let usedAtoms =
            (cand.hasPrefix("ל") && atoms.last == "ל" && cand != rem)
            ? Array(atoms.dropLast()) : atoms
        var pMorphs: [MorphemePiece] = []
        var pCardIds: [String] = []
        var romParts: [String] = []
        let absRom: [String: String] = ["ב": "ba", "ל": "la", "כ": "ka"]
        for a in usedAtoms {
            guard let sp = HeGrammarRules.prefAtom[a] else { continue }
            var agl = sp.gloss
            var arom = sp.rom
            if let ar = absRom[a], hasAbsorbedHa {
                arom = ar
            } else if absRom[a] != nil && (hit.pos == "noun" || hit.pos == "adj") {
                agl = "\(agl) (or +the)"
            }
            pMorphs.append(MorphemePiece(form: a, gloss: agl, role: sp.role))
            romParts.append(arom)
            pCardIds.append(sp.cardId)
            if absRom[a] != nil && hasAbsorbedHa {
                pMorphs.append(MorphemePiece(form: "ה", gloss: "the (absorbed)", role: "det"))
                pCardIds.append("he:pre:ha")
            }
        }
        let pCards = helper.cardsForIds(pCardIds)
        let pSeen = Set(pCards.map(\.cardId))
        let mergedCards = pCards + hit.cards.filter { !pSeen.contains($0.cardId) }
        let fullRom = !hit.reading.isEmpty ? "\(romParts.joined())-\(hit.reading)" : ""
        var feats = hit.features
        feats["prefixes"] = usedAtoms.joined(separator: "+") + (hasAbsorbedHa ? "+ה" : "")
        if usedAtoms.contains("ה") || hasAbsorbedHa { feats["def"] = "yes" }
        var chainNote =
            "Prefix chain \(pMorphs.map { "\($0.form)־" }.joined(separator: " + ")) attached to \(hit.lemma)."
        if usedAtoms.contains(where: { absRom[$0] != nil }) && !hasAbsorbedHa && (hit.pos == "noun" || hit.pos == "adj")
        {
            chainNote += " Note: unvocalized ב/ל/כ can also include absorbed definite article ה־ (ba-/la-/ka-)."
        }
        let cids = GrammarTextHelpers.collectConcepts(
            pos: hit.pos, cards: mergedCards, concepts: helper.store.concepts,
            extra: ["he:proclitic_prefixes", "core:clitic"]
        )
        return UniversalEntry(
            surface: raw, reading: fullRom.isEmpty ? hit.reading : fullRom,
            shortGloss: hit.shortGloss, senses: hit.senses, lemma: hit.lemma,
            pos: hit.pos, subpos: hit.subpos, morphemes: pMorphs + hit.morphemes,
            features: feats, paradigm: hit.paradigm, chars: hit.chars,
            extraNote: "\(chainNote) \(hit.extraNote)".trimmingCharacters(in: .whitespaces),
            cards: mergedCards, conceptIds: cids,
            wiktUsageNotes: hit.wiktUsageNotes, registerTag: hit.registerTag
        )
    }
}
