import Foundation

/// Offline Modern Greek (`el`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class ElGrammarAnalyzer: V2GrammarAnalyzing {
    private static let accentedGreek: Set<Character> = Set("άέήίόύώΐΰ")
    private static let shortVerbHints: Set<String> = [
        "δω", "δεις", "δει", "πούμε", "πω", "πεις", "πει", "φάω", "πάω", "πάμε"
    ]
    private static let verbParticles: Set<String> = ["θα", "να", "ας", "δεν", "δε", "μην", "μη", "θ'", "ν'"]
    private static let artLikePrevs: Set<String> = [
        "ένας", "έναν", "μία", "μια", "ένα", "στο", "στη", "στην", "στον", "στους", "στις", "στα"
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func elLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 700)
    }

    private func elInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: ElGrammarRules.rawChunkRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: ElGrammarRules.punctRegex) {
                kind = "punct"
            } else if V2GrammarPackHelper.isAsciiDigits(v) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: ElGrammarRules.greekLetterRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        let wordIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var p2w: [Int: Int] = [:]
        for (ord, pi) in wordIdxs.enumerated() { p2w[pi] = ord }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16))
            case "num_tok":
                tokens.append(
                    helper.buildNumberToken(
                        piece, asciiVal: piece.raw, cardId: "el:pos:propn_num", includeReading: true))
            default:
                let wo = p2w[pi] ?? 0
                let prevRaw = wo > 0 ? rawPieces[wordIdxs[wo - 1]].raw : ""
                let nextRaw = wo + 1 < wordIdxs.count ? rawPieces[wordIdxs[wo + 1]].raw : ""
                let rm = helper.store.registerMarkers[ElGrammarRules.foldEl(piece.raw)]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim = analyzeWord(piece.raw, prevRaw: prevRaw, nextRaw: nextRaw, depth: 0)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let wToks = tokens.filter { $0.kind == "word" }
        let joined = wToks.map { ElGrammarRules.foldEl($0.raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let constructions = ElGrammarRules.detectConstructions(tokens: tokens, wToks: wToks)
        let lemsSeen = Set(wToks.compactMap { $0.primary?.lemma })
        let regStatus =
            !regFlags.isEmpty ? "chat_slang_detected" : (lemsSeen.contains("εσείς") ? "formal_eseis" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func looksLikeVerb(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let low = wordRaw.lowercased().replacingOccurrences(of: "’", with: "'")
        if ElGrammarRules.eimaiEchoFormsEl[low] != nil || Self.shortVerbHints.contains(low) { return true }
        let wn = ElGrammarRules.foldEl(low)
        if elInfl(wn).contains(where: { $0.pos == "verb" }) {
            let allLex = elLex(wn)
            let exact = allLex.filter { $0.surf.lowercased() == low }
            let lex = exact.isEmpty ? allLex : exact
            if lex.isEmpty || lex.prefix(2).contains(where: { $0.pos == "verb" }) { return true }
        }
        return false
    }

    private func enrichCards(_ base: [UniversalCard], pos: String) -> [UniversalCard] {
        if !base.isEmpty { return base }
        let cid: String
        switch pos {
        case "det": cid = "el:art:def"
        case "pron": cid = "el:pron:strong"
        case "prep": cid = "el:prep:core"
        case "conj", "conj_sub": cid = "el:conj:core"
        case "adj": cid = "el:pos:adj"
        case "adv", "part", "intj": cid = "el:pos:adv"
        case "propn", "num": cid = "el:pos:propn_num"
        case "aux": cid = "el:aux:core"
        case "verb": cid = "el:asp:IPFV"
        default: cid = ""
        }
        return cid.isEmpty ? helper.cards("el:pos:noun", "el:case:NOM") : helper.cards(cid)
    }

    private func analyzeWord(_ raw: String, prevRaw: String, nextRaw: String, depth: Int) -> UniversalEntry? {
        let low = raw.lowercased()
            .replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "ʼ", with: "'")
            .replacingOccurrences(of: "᾿", with: "'")
        let norm = ElGrammarRules.foldEl(raw)
        let prevLow = prevRaw.lowercased().replacingOccurrences(of: "’", with: "'")
        let nextLow = nextRaw.lowercased().replacingOccurrences(of: "’", with: "'")
        let nextIsVerb = looksLikeVerb(nextRaw)
        let afterVPart = Self.verbParticles.contains(prevLow)

        if let e = analyzeContrOrElided(raw, low: low, norm: norm, nextIsVerb: nextIsVerb) { return e }
        if let e = analyzeCliticOrArticle(
            raw, low: low, prevRaw: prevRaw, prevLow: prevLow, nextRaw: nextRaw,
            nextIsVerb: nextIsVerb, afterVPart: afterVPart)
        {
            return e
        }
        if let e = analyzeAuxOrClosed(raw, low: low, nextLow: nextLow) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm, prevLow: prevLow, afterVPart: afterVPart) { return e }
        if let e = tryEncliticDoubleAccent(raw, prevRaw: prevRaw, nextRaw: nextRaw, depth: depth) { return e }

        if raw.first?.isUppercase == true {
            let tr = ElGrammarRules.translitEl(raw)
            let gl = String(tr.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw))"], cards: helper.cards("el:pos:propn_num"),
                    reading: tr, subpos: "name", morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
                )
            )
        }
        return nil
    }

    private func analyzeContrOrElided(
        _ raw: String, low: String, norm: String, nextIsVerb: Bool
    ) -> UniversalEntry? {
        if let c = ElGrammarRules.contrSeEl[norm] {
            let short = c.gloss.components(separatedBy: " (").first ?? c.gloss
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "σε + \(c.art)", pos: "contraction", shortGloss: short,
                    senses: ["mandatory contraction of σε + \(c.art) (\(c.gloss))"],
                    cards: helper.cards("el:contr:se"), reading: ElGrammarRules.translitEl(raw),
                    subpos: "acc.\(c.features["gen"] ?? "").\(c.features["num"] ?? "")",
                    morphemes: [
                        MorphemePiece(form: "σε", gloss: "in/at/to", role: "prep"),
                        MorphemePiece(form: c.art, gloss: "the", role: "det")
                    ],
                    features: c.features,
                    meta: V2NotesConcepts(
                        extraNote: "Fused Modern Greek preposition σε + definite article \(c.art).",
                        conceptPos: "prep", extraConcepts: ["el:four_cases_articles", "core:clitic"]
                    )
                )
            )
        }
        if let orig = ElGrammarRules.elidedEl[low] {
            let e: ElGrammarRules.ElidedSpec
            if low == "σ'" && !nextIsVerb {
                e = ElGrammarRules.ElidedSpec(
                    pos: "prep", lemma: "σε", gloss: "in / to (elided σε)", cardId: "el:prep:core")
            } else if low == "μ'" && !nextIsVerb {
                e = ElGrammarRules.ElidedSpec(
                    pos: "prep", lemma: "με", gloss: "with (elided με)", cardId: "el:prep:core")
            } else {
                e = orig
            }
            let short = e.gloss.components(separatedBy: " (").first ?? e.gloss
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: e.lemma, pos: e.pos, shortGloss: short,
                    senses: [e.gloss], cards: helper.cards(e.cardId), reading: ElGrammarRules.translitEl(raw),
                    subpos: "elided", morphemes: [MorphemePiece(form: raw, gloss: short, role: e.pos)],
                    features: ["elided": "yes"],
                    meta: V2NotesConcepts(extraNote: e.gloss, extraConcepts: e.pos == "pron" ? ["el:weak_clitics"] : [])
                )
            )
        }
        return nil
    }

    private func analyzeCliticOrArticle(
        _ raw: String, low: String, prevRaw: String, prevLow: String, nextRaw: String,
        nextIsVerb: Bool, afterVPart: Bool
    ) -> UniversalEntry? {
        if low == "με" || low == "σε" {
            let isPron = afterVPart || (nextIsVerb && !["από", "για", "χωρίς", "μέχρι"].contains(prevLow))
            let unote = helper.firstUsageNote(elLex(low))
            if isPron, let wc = ElGrammarRules.weakCliticObjEl[low] {
                let short = low == "με" ? "me" : "you"
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: wc.lemma, pos: "pron", shortGloss: short,
                        senses: ["weak pre-verbal direct-object clitic pronoun (\(wc.gloss))"],
                        cards: helper.cards("el:clitic:weak"), reading: ElGrammarRules.translitEl(raw),
                        subpos: "obj.clitic", morphemes: [MorphemePiece(form: raw, gloss: short, role: "clitic")],
                        features: wc.features,
                        meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: ["el:weak_clitics"])
                    )
                )
            }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: low, pos: "prep", shortGloss: low == "με" ? "with" : "in / at / to",
                    senses: ["preposition governing Accusative"], cards: helper.cards("el:prep:core"),
                    reading: ElGrammarRules.translitEl(raw), subpos: "+acc",
                    morphemes: [MorphemePiece(form: raw, gloss: low == "με" ? "with" : "in/at/to", role: "prep")],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, extraConcepts: ["el:four_cases_articles"])
                )
            )
        }
        if ["μου", "σου", "μας", "σας"].contains(low), let wc = ElGrammarRules.weakCliticObjEl[low] {
            let isPreverb = afterVPart || nextIsVerb
            let roleLbl = isPreverb ? "ind.obj clitic" : "poss. enclitic"
            let short: String
            switch low {
            case "μου": short = isPreverb ? "to me" : "my"
            case "σου": short = isPreverb ? "to you" : "your"
            case "μας": short = isPreverb ? "to us / us" : "our"
            default: short = isPreverb ? "to you / you" : "your (pl.)"
            }
            let unote = helper.firstUsageNote(elLex(low))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: wc.lemma, pos: "pron", shortGloss: short,
                    senses: ["weak Greek clitic pronoun (\(roleLbl): \(wc.gloss))"],
                    cards: helper.cards("el:clitic:weak"), reading: ElGrammarRules.translitEl(raw),
                    subpos: roleLbl, morphemes: [MorphemePiece(form: raw, gloss: short, role: "clitic")],
                    features: wc.features,
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: ["el:weak_clitics"])
                )
            )
        }
        return analyzeDefArtOr3pClitic(
            raw, low: low, prevRaw: prevRaw, prevLow: prevLow, nextRaw: nextRaw,
            nextIsVerb: nextIsVerb, afterVPart: afterVPart)
    }

    private func analyzeDefArtOr3pClitic(
        _ raw: String, low: String, prevRaw: String, prevLow: String, nextRaw: String,
        nextIsVerb: Bool, afterVPart: Bool
    ) -> UniversalEntry? {
        guard let art = ElGrammarRules.artDefEl[low] else { return nil }
        var isObjClitic =
            ElGrammarRules.weakCliticObjEl[low] != nil
            && !["ο", "η", "οι", "των"].contains(low)
            && (afterVPart || ["μου", "σου", "μας", "σας"].contains(prevLow)
                || (nextIsVerb && !["από", "για", "με", "σε", "χωρίς", "μέχρι"].contains(prevLow)))
        if !isObjClitic && ["του", "της", "τους"].contains(low) && !prevRaw.isEmpty {
            let prevLex = elLex(ElGrammarRules.foldEl(prevRaw))
            let nextInfl = nextRaw.isEmpty ? [] : elInfl(ElGrammarRules.foldEl(nextRaw))
            let nextIsGenNom = nextInfl.contains {
                ($0.pos == "noun" || $0.pos == "adj" || $0.pos == "propn") && $0.features.contains("GEN")
            }
            if prevLex.first?.pos == "noun" && !nextIsGenNom { isObjClitic = true }
        }
        if isObjClitic, let wc = ElGrammarRules.weakCliticObjEl[low] {
            let short = wc.gloss.components(separatedBy: " (").first ?? wc.gloss
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: wc.lemma, pos: "pron", shortGloss: short,
                    senses: ["3rd-person weak clitic pronoun (\(wc.gloss))"],
                    cards: helper.cards("el:clitic:weak"), reading: ElGrammarRules.translitEl(raw),
                    subpos: "3p clitic", morphemes: [MorphemePiece(form: raw, gloss: short, role: "clitic")],
                    features: wc.features, meta: V2NotesConcepts(extraConcepts: ["el:weak_clitics"])
                )
            )
        }
        var cids = ["el:art:def"]
        if let caseVal = art.features["case"], ["nom", "gen", "acc"].contains(caseVal) {
            cids.append("el:case:\(caseVal.uppercased())")
        }
        let sub = "\(art.features["gen"] ?? "").\(art.features["case"] ?? "").\(art.features["num"] ?? "")"
            .trimmingCharacters(in: CharacterSet(charactersIn: "."))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "ο", pos: "det", shortGloss: art.gloss.contains("of") ? "of the" : "the",
                senses: ["definite article — \(art.gloss)"], cards: helper.cardsForIds(cids),
                reading: ElGrammarRules.translitEl(raw), subpos: sub,
                morphemes: [MorphemePiece(form: raw, gloss: "the", role: "det")],
                features: art.features, meta: V2NotesConcepts(extraConcepts: ["el:four_cases_articles"])
            )
        )
    }

    private func analyzeAuxOrClosed(_ raw: String, low: String, nextLow: String) -> UniversalEntry? {
        if let aux = ElGrammarRules.eimaiEchoFormsEl[low] {
            let unote = helper.firstUsageNote(elLex(ElGrammarRules.foldEl(aux.lemma)))
            let sub = "\(aux.features["per"] ?? "")\(aux.features["num"] ?? "") \(aux.features["tense"] ?? "")"
                .trimmingCharacters(in: .whitespaces)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: aux.lemma, pos: aux.pos, shortGloss: aux.gloss,
                    senses: ["\(aux.lemma) — \(aux.gloss)"], cards: helper.cards("el:aux:core"),
                    reading: ElGrammarRules.translitEl(raw), subpos: sub,
                    morphemes: [MorphemePiece(form: raw, gloss: aux.gloss, role: aux.pos)],
                    features: aux.features,
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, conceptPos: "verb")
                )
            )
        }
        if let cl = ElGrammarRules.closedAccentEl[low] {
            let pos = (cl.lemma == "αυτός" && ElGrammarRules.artDefEl[nextLow] != nil) ? "det" : cl.pos
            let rawCards = helper.cards(cl.cardId)
            let cards = rawCards.isEmpty ? enrichCards([], pos: pos) : rawCards
            let lemRows = elLex(ElGrammarRules.foldEl(cl.lemma))
            let unote =
                lemRows.first(where: { $0.surf.lowercased() == cl.lemma && !$0.usageNotes.isEmpty })?.usageNotes
                ?? helper.firstUsageNote(lemRows)
            var extraC: [String] = []
            if ["να", "θα", "ας"].contains(low) { extraC.append("el:na_subjunctive_tha_future") }
            if ["ή", "πού", "πώς", "πότε", "ποτέ"].contains(low) { extraC.append("el:monotonic_and_sigma") }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: cl.lemma, pos: pos, shortGloss: cl.gloss,
                    senses: ["\(cl.gloss) (\(cl.lemma))"], cards: cards,
                    reading: ElGrammarRules.translitEl(raw), subpos: cl.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: cl.gloss, role: pos)],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: extraC)
                )
            )
        }
        return nil
    }

    private func analyzeLexOrInfl(
        _ raw: String, low: String, norm: String, prevLow: String, afterVPart: Bool
    ) -> UniversalEntry? {
        let afterArt = ElGrammarRules.artDefEl[prevLow] != nil || Self.artLikePrevs.contains(prevLow)
        let bestLex = elLex(norm).min { a, b in
            let ka = a.surf.lowercased() == low ? 0 : 1
            let kb = b.surf.lowercased() == low ? 0 : 1
            return ka != kb ? ka < kb : a.freqRank < b.freqRank
        }
        let bestInfl = pickBestElInfl(low: low, norm: norm, afterVPart: afterVPart, afterArt: afterArt)
        if let bi = bestInfl,
            shouldUseElInfl(low: low, bestLex: bestLex, bestInfl: bi, afterVPart: afterVPart, afterArt: afterArt)
        {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if let bl = bestLex { return buildLexEntry(raw, low: low, row: bl) }
        return nil
    }

    private func pickBestElInfl(low: String, norm: String, afterVPart: Bool, afterArt: Bool) -> GrammarInflRow? {
        func key(_ r: GrammarInflRow) -> (Int, Int, Int, Int) {
            (
                r.surf.lowercased() == low ? 0 : 1,
                (afterVPart && r.pos == "verb") ? 0 : ((afterArt && (r.pos == "noun" || r.pos == "adj")) ? 0 : 1),
                (r.pos == "verb" && !afterArt) ? 0 : 1,
                (r.features.contains("PFV") && afterVPart) ? 0 : 1
            )
        }
        return elInfl(norm).min { key($0) < key($1) }
    }

    private func shouldUseElInfl(
        low: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow, afterVPart: Bool, afterArt: Bool
    ) -> Bool {
        let lexExact = bestLex != nil && bestLex!.surf.lowercased() == low
        let inflExact = bestInfl.surf.lowercased() == low
        if !inflExact && lexExact { return false }
        if let bl = bestLex, lexExact {
            let canonPos: Set<String> = ["noun", "adj", "adv", "prep", "conj", "part"]
            if bl.lemma.lowercased() == low && canonPos.contains(bl.pos) && !(afterVPart && bestInfl.pos == "verb") {
                return false
            }
            if ["adv", "prep", "conj", "part"].contains(bl.pos) && !afterVPart { return false }
            if afterArt && (bl.pos == "noun" || bl.pos == "adj") && bestInfl.pos == "verb" { return false }
        }
        return true
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let allLem = elLex(ElGrammarRules.foldEl(row.lemma))
        let filtered = allLem.filter { $0.pos == row.pos || $0.pos == "propn" }
        let lemRows = filtered.isEmpty ? allLem : filtered
        let lemLow = row.lemma.lowercased()
        let base = lemRows.min { a, b in
            let ka = a.surf.lowercased() == lemLow ? 0 : 1
            let kb = b.surf.lowercased() == lemLow ? 0 : 1
            return ka != kb ? ka < kb : a.freqRank < b.freqRank
        }
        let pos = (base?.pos == "propn" || row.lemma.first?.isUppercase == true) ? "propn" : row.pos
        let fr = ElGrammarRules.humanElFeats(row.features, surfLow: low)
        var fDict = fr.features
        if pos == "noun", let b = base, ["m", "f", "n"].contains(b.subpos), fDict["gen"] == nil {
            fDict["gen"] = b.subpos
        }
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        let rom =
            (base != nil && !base!.reading.isEmpty && row.surf.lowercased() == base!.surf.lowercased())
            ? base!.reading : ElGrammarRules.translitEl(raw)
        var extraC: [String] = []
        if fDict["asp"] != nil {
            extraC.append("el:aspect_stems")
        } else if fDict["case"] != nil {
            extraC.append("el:four_cases_articles")
        }
        if fDict["voice"] == "mpass" { extraC.append("el:mediopassive_voice") }
        let senses = base.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [row.lemma]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: pos, shortGloss: short, senses: senses,
                cards: enrichCards(helper.cardsForIds(fr.cardIds), pos: pos),
                reading: rom, subpos: fr.label,
                morphemes: [
                    MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: pos)
                ],
                features: fDict,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote, extraConcepts: extraC
                )
            )
        )
    }

    private func buildLexEntry(_ raw: String, low: String, row: GrammarLexRow) -> UniversalEntry {
        var fDict: [String: String] = [:]
        if ["m", "f", "n"].contains(row.subpos) { fDict["gen"] = row.subpos }
        var cids: [String] = []
        if row.pos == "verb" {
            if low.hasSuffix("ομαι") || low.hasSuffix("άμαι") || low.hasSuffix("ούμαι") {
                fDict["voice"] = "mpass"
                cids.append("el:voice:MPASS")
            }
            fDict["asp"] = "impf"
            cids.append("el:asp:IPFV")
        }
        let rom = (!row.reading.isEmpty && row.surf.lowercased() == low) ? row.reading : ElGrammarRules.translitEl(raw)
        let extraC: [String] =
            row.pos == "noun" ? ["el:four_cases_articles"] : (row.pos == "verb" ? ["el:aspect_stems"] : [])
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCards(helper.cardsForIds(cids), pos: row.pos), reading: rom, subpos: row.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)], features: fDict,
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote, extraConcepts: extraC)
            )
        )
    }

    private func tryEncliticDoubleAccent(_ raw: String, prevRaw: String, nextRaw: String, depth: Int) -> UniversalEntry?
    {
        guard depth < 2 else { return nil }
        let nfc = raw.precomposedStringWithCanonicalMapping
        let chars = Array(nfc)
        let lowChars = chars.map { String($0).lowercased().first ?? $0 }
        let accentIdxs = lowChars.indices.filter { Self.accentedGreek.contains(lowChars[$0]) }
        guard accentIdxs.count >= 2, let lastI = accentIdxs.last else { return nil }
        let unacc = ElGrammarRules.foldEl(String(chars[lastI]))
        let rebuilt = String(chars[0..<lastI]) + unacc + String(chars[(lastI + 1)...])
        guard let retry = analyzeWord(rebuilt, prevRaw: prevRaw, nextRaw: nextRaw, depth: depth + 1) else { return nil }
        return retry.replacing(
            surface: raw,
            reading: ElGrammarRules.translitEl(raw),
            extraNote:
                "Carries a second acute accent triggered by the following weak enclitic pronoun (3-syllable stress law!)."
        )
    }
}
