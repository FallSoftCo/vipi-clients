import Foundation

/// Offline Czech (`cs`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class CsGrammarAnalyzer: V2GrammarAnalyzing {
    private static let vnEndings = ["ání", "ení", "ění", "áním", "ením", "áních", "eních"]
    private static let vnStripRegex = try! NSRegularExpression(pattern: #"(áních|eních|áním|ením|ání|ení|ění)$"#)
    private static let vnCaseTailRegex = try! NSRegularExpression(pattern: #"(m|ch)$"#)
    private static let wackFrontClitics: Set<String> = [
        "jsem", "jsi", "jsme", "jste", "bych", "bys", "by", "bychom", "byste"
    ]
    private static let negFrontForms: Set<String> = [
        "ne", "není", "nejsem", "nejsi", "nejsme", "nejste", "nejsou",
        "nebyl", "nebyla", "nebylo", "nebyli", "nebudu", "nebude"
    ]
    private static let jitNegStems: Set<String> = [
        "jdu", "jdeš", "jde", "jdeme", "jdete", "jdou", "půjdu", "půjde", "půjdeš", "půjdeme"
    ]
    private static let neNonVerbExceptions: Set<String> = [
        "nebo", "než", "něco", "někdo", "nejlépe", "nejvíc", "nejvíce", "největší",
        "největším", "nejlepší", "nejlepších", "neděle", "nemoc", "nemocnice", "německý", "německo"
    ]
    private static let nemitForms: Set<String> = [
        "nemám", "nemáš", "nemá", "nemáme", "nemáte", "nemají", "neměl", "neměla", "nemělo", "neměli"
    ]
    private static let nonVerbPos: Set<String> = ["noun", "adj", "adv", "prep", "conj", "pron", "det"]
    private static let formalVyForms: Set<String> = ["vy", "vás", "vám", "vámi", "jste", "máte", "byste"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func csLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 600, useColloquialOrder: true)
    }

    private func csInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: CsGrammarRules.tokenRegexCs) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: CsGrammarRules.punctRegex) {
                kind = "punct"
            } else if V2GrammarPackHelper.containsMatch(v, regex: CsGrammarRules.letterRegex) {
                kind = "word"
            } else if V2GrammarPackHelper.isAsciiDigits(v) {
                kind = "num_tok"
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "cs:pos:propn_num"))
            default:
                let wi = p2w[pi] ?? 0
                let nextRaw = wi + 1 < wordIdxs.count ? rawPieces[wordIdxs[wi + 1]].raw : ""
                let rm = helper.store.registerMarkers[CsGrammarRules.foldCs(piece.raw)]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim = analyzeWord(piece.raw, nextRaw: nextRaw, depth: 0)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let wToks = tokens.filter { $0.kind == "word" }
        let joined = wToks.map { CsGrammarRules.foldCs($0.raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let constructions = CsGrammarRules.detectConstructions(wToks)
        let hasFormalVy = wToks.contains { Self.formalVyForms.contains($0.raw.lowercased()) }
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : (hasFormalVy ? "formal_vy" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCards(_ base: [UniversalCard], low: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        if Self.wackFrontClitics.contains(low) {
            push("cs:clitic:wackernagel", front: true)
        } else if (low == "se" || low == "si") && pos == "pron" {
            push("cs:clitic:se_si", front: true)
        } else if ["ty", "vy", "vás", "vám", "vámi"].contains(low) {
            push("cs:reg:ty_vy")
        } else if Self.negFrontForms.contains(low) {
            push("cs:neg:ne_prefix", front: true)
        }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push("cs:prep:case")
        case "conj", "conj_sub": push("cs:conj:core")
        case "pron": push("cs:pron:core")
        case "det": push("cs:det:core")
        case "adj": push("cs:pos:adj")
        case "adv", "part", "intj": push("cs:pos:adv")
        case "propn", "num": push("cs:pos:propn_num")
        case "verb", "aux": push((low.hasSuffix("t") || low.hasSuffix("ct")) ? "cs:form:NFIN" : "cs:tense:PRS")
        default:
            push("cs:pos:noun")
            push("cs:case:NOM")
        }
        return out
    }

    private func tryNeNegation(_ raw: String, low: String, norm: String) -> UniversalEntry? {
        guard low.hasPrefix("ne"), low.count >= 5 else { return nil }
        let stemLow = String(low.dropFirst(2))
        let stemNorm = String(norm.dropFirst(2))
        if Self.jitNegStems.contains(stemLow) {
            let fut = stemLow.hasPrefix("p")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "jít", pos: "verb", shortGloss: "not go",
                    senses: ["negated form of jít (‘to go’) — ne- + \(stemLow)"],
                    cards: helper.cards("cs:neg:ne_prefix", fut ? "cs:tense:FUT" : "cs:tense:PRS"),
                    subpos: fut ? "fut neg" : "pres neg",
                    morphemes: [
                        MorphemePiece(form: "ne", gloss: "not", role: "prefix"),
                        MorphemePiece(form: String(raw.dropFirst(2)), gloss: "go", role: "verb")
                    ],
                    features: ["neg": "yes", "tense": fut ? "fut" : "pres"],
                    meta: V2NotesConcepts(
                        extraNote: "Prefixed verb negation ne- + \(stemLow) (from jít).",
                        extraConcepts: ["cs:ne_negation"]
                    )
                )
            )
        }
        let infl = csInfl(stemNorm).filter { $0.pos == "verb" }
        if let exactInfl = infl.first(where: { $0.surf.lowercased() == stemLow }) ?? infl.first {
            let lemLex = csLex(CsGrammarRules.foldCs(exactInfl.lemma))
            let base = lemLex.first(where: { $0.pos == "verb" }) ?? lemLex.first
            let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
            let fr = CsGrammarRules.humanCsFeats(exactInfl.features, aspect: asp)
            var fDict = fr.features
            fDict["neg"] = "yes"
            let cids = ["cs:neg:ne_prefix"] + fr.cardIds.filter { $0 != "cs:neg:ne_prefix" }
            let glossBase = base?.shortGloss ?? exactInfl.lemma
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: exactInfl.lemma, pos: "verb",
                    shortGloss: String("not \(glossBase)".prefix(18)),
                    senses: ["negated \(exactInfl.lemma) (\(glossBase)) — prefix ne- + \(exactInfl.surf)"],
                    cards: helper.cardsForIds(cids),
                    subpos: "\(fr.label) neg".trimmingCharacters(in: .whitespaces),
                    morphemes: [
                        MorphemePiece(form: String(raw.prefix(2)), gloss: "not", role: "prefix"),
                        MorphemePiece(form: String(raw.dropFirst(2)), gloss: glossBase, role: "verb")
                    ],
                    features: fDict,
                    meta: V2NotesConcepts(
                        usageNotes: base?.usageNotes ?? "",
                        extraNote: "Czech verb negation prefix ne- attached to \(exactInfl.lemma).",
                        extraConcepts: ["cs:ne_negation"]
                    )
                )
            )
        }
        guard let b = csLex(stemNorm).first(where: { $0.pos == "verb" }) else { return nil }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: "verb", shortGloss: String("not \(b.shortGloss)".prefix(18)),
                senses: ["negated \(b.lemma) (\(b.shortGloss)) — prefix ne-"],
                cards: helper.cards("cs:neg:ne_prefix"), subpos: "neg",
                morphemes: [
                    MorphemePiece(form: String(raw.prefix(2)), gloss: "not", role: "prefix"),
                    MorphemePiece(form: String(raw.dropFirst(2)), gloss: b.shortGloss, role: "verb")
                ],
                features: ["neg": "yes"],
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes,
                    extraNote: "Czech verb negation prefix ne- attached to \(b.lemma).",
                    extraConcepts: ["cs:ne_negation"]
                )
            )
        )
    }

    private func analyzeWord(_ raw: String, nextRaw: String, depth: Int) -> UniversalEntry? {
        let low = raw.lowercased()
        let norm = CsGrammarRules.foldCs(raw)
        let nextLow = nextRaw.lowercased()

        if let e = analyzeClosedAndSpecial(raw, low: low, nextLow: nextLow) { return e }
        if low.hasPrefix("ne") && low.count >= 5 && !Self.neNonVerbExceptions.contains(low) {
            if Self.nemitForms.contains(low) {
                if let e = tryNeNegation(raw, low: low, norm: norm) { return e }
            } else if !csLex(norm).contains(where: {
                Self.nonVerbPos.contains($0.pos) && $0.surf.lowercased() == low && $0.freqRank < 15_000
            }) {
                if let e = tryNeNegation(raw, low: low, norm: norm) { return e }
            }
        }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm) { return e }
        if let e = tryNeNegation(raw, low: low, norm: norm) { return e }
        if let e = tryPrefixAndFallback(raw, low: low, norm: norm, depth: depth) { return e }

        if raw.first?.isUppercase == true {
            let gl = String(raw.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw))"], cards: helper.cards("cs:pos:propn_num"),
                    subpos: "name", morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
                )
            )
        }
        return nil
    }

    private func analyzeClosedAndSpecial(_ raw: String, low: String, nextLow: String) -> UniversalEntry? {
        if low == "se" { return analyzeSe(raw, nextLow: nextLow) }
        if let b = CsGrammarRules.bytFormsCs[low] {
            var cids: [String] = []
            if b.features["neg"] != nil { cids.append("cs:neg:ne_prefix") }
            if b.features["mood"] == "cond" {
                cids.append("cs:mood:COND")
            } else if b.features["tense"] == "past" {
                cids.append("cs:tense:PST")
            } else if b.features["tense"] == "fut" {
                cids.append("cs:tense:FUT")
            } else if b.features["form"] == "inf" {
                cids.append("cs:form:NFIN")
            } else {
                cids.append("cs:tense:PRS")
            }
            let unote = helper.firstUsageNote(csLex("byt"))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "být", pos: b.pos, shortGloss: b.gloss,
                    senses: ["být (‘to be’) — \(b.subpos)"],
                    cards: enrichCards(helper.cardsForIds(cids), low: low, pos: b.pos),
                    subpos: b.subpos, morphemes: [MorphemePiece(form: raw, gloss: b.gloss, role: b.pos)],
                    features: b.features,
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, conceptPos: "verb",
                        extraConcepts: CsGrammarRules.wackernagelSlot.contains(low) ? ["cs:wackernagel_clitics"] : []
                    )
                )
            )
        }
        if let (stdLem, onote) = CsGrammarRules.obecnaMapCs[low] {
            let base = csLex(CsGrammarRules.foldCs(stdLem)).first
            let posO = base?.pos ?? "adj"
            let short = base?.shortGloss ?? stdLem
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: stdLem, pos: posO, shortGloss: short,
                    senses: ["colloquial obecná čeština form of \(stdLem) (\(base?.shortGloss ?? ""))"],
                    cards: enrichCards(helper.cards("cs:reg:obecna"), low: low, pos: posO),
                    subpos: "obecná čeština", morphemes: [MorphemePiece(form: raw, gloss: short, role: posO)],
                    features: ["register": "colloquial"],
                    meta: V2NotesConcepts(extraNote: onote, extraConcepts: ["cs:obecna_cestina_ty_vy"])
                )
            )
        }
        if let (vlem, vgl) = CsGrammarRules.vocativeHintsCs[low] {
            let vpos = vlem.first?.isUppercase == true ? "propn" : "noun"
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: vlem, pos: vpos, shortGloss: "\(vgl) (voc.)",
                    senses: ["vocative (5th case — direct address) of \(vlem) (\(vgl))"],
                    cards: helper.cards("cs:case:VOC"), subpos: "voc sg",
                    morphemes: [MorphemePiece(form: raw, gloss: "\(vgl) (voc.)", role: vpos)],
                    features: ["case": "voc", "num": "sg"],
                    meta: V2NotesConcepts(
                        extraNote: "Vocative direct-address form of \(vlem).",
                        extraConcepts: ["cs:seven_cases_vocative", "core:vocative"]
                    )
                )
            )
        }
        if let cl = CsGrammarRules.closedExactCs[low] {
            let unote = helper.firstUsageNote(csLex(CsGrammarRules.foldCs(cl.lemma)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.gloss,
                    senses: ["\(cl.gloss) (\(cl.lemma))"], cards: enrichCards([], low: low, pos: cl.pos),
                    subpos: cl.subpos, morphemes: [MorphemePiece(form: raw, gloss: cl.gloss, role: cl.pos)],
                    features: cl.subpos.isEmpty ? [:] : ["role": cl.subpos],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
                )
            )
        }
        return nil
    }

    private func analyzeSe(_ raw: String, nextLow: String) -> UniversalEntry {
        let sibilants: Set<Character> = Set("szšž")
        let insPrevs: Set<String> = ["mnou", "sebou", "všemi", "svým", "svou", "svými"]
        let isPrep =
            insPrevs.contains(nextLow)
            || (nextLow.first.map { sibilants.contains($0) } == true
                && ["em", "ou", "mi", "ím", "ým"].contains { nextLow.hasSuffix($0) })
        if isPrep {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "s", pos: "prep", shortGloss: "with (+ins)",
                    senses: ["vocalized form of preposition s (‘with’) before s/z/š/ž or consonant clusters"],
                    cards: helper.cards("cs:prep:case"), subpos: "+ins",
                    morphemes: [MorphemePiece(form: raw, gloss: "with", role: "prep")],
                    features: ["case": "ins"], meta: V2NotesConcepts(extraConcepts: ["cs:seven_cases_vocative"])
                )
            )
        }
        let unote = helper.firstUsageNote(csLex("se"))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "se", pos: "pron", shortGloss: "self (refl.)",
                senses: ["accusative reflexive / impersonal clitic locked in Wackernagel slot 2"],
                cards: helper.cards("cs:clitic:se_si"), subpos: "refl clitic",
                morphemes: [MorphemePiece(form: raw, gloss: "self", role: "clitic")],
                features: ["refl": "yes"],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: ["cs:wackernagel_clitics"])
            )
        )
    }

    private func analyzeLexOrInfl(_ raw: String, low: String, norm: String) -> UniversalEntry? {
        let isVn = low.hasSuffix("ní") || low.hasSuffix("tí")
        let bestLex = csLex(norm).min { a, b in
            let ka = (a.surf.lowercased() == low ? 0 : 1, (isVn && a.pos == "noun") ? 0 : 1, a.freqRank)
            let kb = (b.surf.lowercased() == low ? 0 : 1, (isVn && b.pos == "noun") ? 0 : 1, b.freqRank)
            return ka < kb
        }
        let bestInfl = pickBestCsInfl(low: low, norm: norm, isVn: isVn)
        if let bi = bestInfl, shouldUseCsInfl(low: low, norm: norm, isVn: isVn, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if let bl = bestLex, bl.surf.lowercased() == low || !low.hasPrefix("ne") {
            return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func pickBestCsInfl(low: String, norm: String, isVn: Bool) -> GrammarInflRow? {
        func key(_ r: GrammarInflRow) -> (Int, Int, Int, Int) {
            let core =
                r.features.contains("NOM") || r.features.contains("ACC") || r.features.contains("PRS")
                || r.features.contains("PST") || r.features.contains("NFIN")
            return (
                r.surf.lowercased() == low ? 0 : 1,
                (isVn && r.pos == "noun") ? 0 : 1,
                r.pos == "verb" ? 0 : 1,
                core ? 0 : 1
            )
        }
        return csInfl(norm).min { key($0) < key($1) }
    }

    private func shouldUseCsInfl(
        low: String, norm: String, isVn: Bool, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow
    ) -> Bool {
        if bestInfl.surf.lowercased() != low && norm != low { return false }
        guard let bl = bestLex else { return true }
        let lexSurfLow = bl.surf.lowercased()
        if bl.pos == "noun" && isVn && lexSurfLow == low { return false }
        if norm != low && lexSurfLow != low { return true }
        if bestInfl.pos == "verb" && !["prep", "conj", "det", "pron", "adv", "part", "intj"].contains(bl.pos) {
            return true
        }
        return bestInfl.surf.lowercased() != bestInfl.lemma.lowercased()
            && !["prep", "conj", "det", "pron", "adv", "part"].contains(bl.pos)
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let lemLex = csLex(CsGrammarRules.foldCs(row.lemma))
        let base = lemLex.first(where: { $0.pos == row.pos }) ?? lemLex.first
        let asp = base.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "asp") } ?? ""
        let fr = CsGrammarRules.humanCsFeats(row.features, aspect: asp)
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        let extraC =
            fr.features["case"] != nil ? ["cs:seven_cases_vocative"] : (!asp.isEmpty ? ["cs:aspect_pairs"] : [])
        let reading = (base != nil && row.surf.lowercased() == base!.surf.lowercased()) ? base!.reading : ""
        let senses = base.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [row.lemma]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: enrichCards(helper.cardsForIds(fr.cardIds), low: low, pos: row.pos),
                reading: reading, subpos: fr.label,
                morphemes: [
                    MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: row.pos)
                ],
                features: fr.features,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote, extraConcepts: extraC
                )
            )
        )
    }

    private func buildLexEntry(
        _ raw: String, low: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        let gen = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "gen")
        let asp = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "asp")
        var fDict: [String: String] = [:]
        var cards: [UniversalCard] = []
        var fLbl = row.subpos
        if !gen.isEmpty { fDict["gen"] = gen }
        if !asp.isEmpty {
            fDict["asp"] = asp
            if let ac = helper.store.cards[asp == "pfv" ? "cs:asp:PFV" : "cs:asp:IPFV"] { cards.append(ac) }
        }
        if row.pos == "verb", let bi = bestInfl, bi.surf.lowercased() == low {
            let fr = CsGrammarRules.humanCsFeats(bi.features, aspect: asp)
            fDict = fr.features
            cards = helper.cardsForIds(fr.cardIds)
            fLbl = fr.label
        }
        let extraC = row.pos == "noun" ? ["cs:seven_cases_vocative"] : (!asp.isEmpty ? ["cs:aspect_pairs"] : [])
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCards(cards, low: low, pos: row.pos), reading: row.reading, subpos: fLbl,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)], features: fDict,
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote, extraConcepts: extraC)
            )
        )
    }

    private func tryPrefixAndFallback(_ raw: String, low: String, norm: String, depth: Int) -> UniversalEntry? {
        if depth < 2 && low.hasPrefix("nej") && low.count >= 6 {
            if let sub = analyzeWord(String(raw.dropFirst(3)), nextRaw: "", depth: depth + 1),
                sub.pos == "adj" || sub.pos == "adv"
            {
                var feats = sub.features
                feats["deg"] = "sprl"
                return sub.replacing(
                    surface: raw,
                    subpos: "superlative (\(sub.subpos))".trimmingCharacters(in: .whitespaces),
                    morphemes: [MorphemePiece(form: String(raw.prefix(3)), gloss: "most (sprl.)", role: "prefix")]
                        + sub.morphemes,
                    features: feats,
                    extraNote: "Czech superlative prefix nej- on \(sub.lemma)."
                )
            }
        }
        if low.count >= 6 && Self.vnEndings.contains(where: { low.hasSuffix($0) }) {
            let stVn = CsGrammarRules.foldCs(V2GrammarPackHelper.replaceAll(low, regex: Self.vnStripRegex, with: ""))
            for vend in ["at", "ovat", "it", "et"] {
                guard let b = csLex(stVn + vend).first(where: { $0.pos == "verb" }) else { continue }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw,
                        lemma: V2GrammarPackHelper.replaceAll(low, regex: Self.vnCaseTailRegex, with: ""),
                        pos: "noun", shortGloss: String("\(b.shortGloss) (-ing)".prefix(18)),
                        senses: ["verbal noun from \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards("cs:pos:noun"), subpos: "verbal noun (n.)",
                        morphemes: [
                            MorphemePiece(form: String(raw.dropLast(3)), gloss: b.shortGloss, role: "verb"),
                            MorphemePiece(form: String(raw.suffix(3)), gloss: "-ing (n.)", role: "suffix")
                        ],
                        features: ["gen": "n"],
                        meta: V2NotesConcepts(
                            extraNote: "Neuter verbal noun derived from \(b.lemma).",
                            extraConcepts: ["cs:seven_cases_vocative"]
                        )
                    )
                )
            }
        }
        if norm.count >= 4 { return tryProductiveSuffixes(raw, low: low) }
        return nil
    }

    private func tryProductiveSuffixes(_ raw: String, low: String) -> UniversalEntry? {
        for (aend, lbl, caseC) in CsGrammarRules.adjSuffixesCs {
            guard low.hasSuffix(aend), low.count - aend.count >= 3 else { continue }
            let ast = CsGrammarRules.foldCs(String(low.dropLast(aend.count)))
            for nomE in ["y", "i"] {
                guard let b = csLex(ast + nomE).first(where: { $0.pos == "adj" }) else { continue }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "adj", shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses),
                        cards: enrichCards(helper.cards(caseC), low: low, pos: "adj"), subpos: lbl,
                        morphemes: [
                            MorphemePiece(form: String(raw.dropLast(aend.count)), gloss: b.shortGloss, role: "adj"),
                            MorphemePiece(form: String(raw.suffix(aend.count)), gloss: lbl, role: "suffix")
                        ],
                        features: ["role": lbl],
                        meta: V2NotesConcepts(
                            extraNote: "Inflected adjective form of \(b.lemma) (\(lbl)).",
                            extraConcepts: ["cs:seven_cases_vocative"]
                        )
                    )
                )
            }
        }
        for oend in ["ujou", "ujeme", "ujete", "uješ", "uju", "uje"] {
            guard low.hasSuffix(oend), low.count - oend.count >= 2 else { continue }
            guard
                let b = csLex(CsGrammarRules.foldCs(String(low.dropLast(oend.count))) + "ovat").first(where: {
                    $0.pos == "verb"
                })
            else { continue }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses), cards: helper.cards("cs:tense:PRS"),
                    subpos: "pres",
                    morphemes: [
                        MorphemePiece(form: String(raw.dropLast(oend.count)), gloss: b.shortGloss, role: "verb"),
                        MorphemePiece(form: String(raw.suffix(oend.count)), gloss: "pres.", role: "suffix")
                    ],
                    features: ["tense": "pres"],
                    meta: V2NotesConcepts(
                        extraNote: "Present tense of \(b.lemma) (-ovat class).", extraConcepts: ["cs:aspect_pairs"]
                    )
                )
            )
        }
        for rule in CsGrammarRules.nounCaseFallbacksCs {
            guard low.hasSuffix(rule.suffix), low.count - rule.suffix.count >= 2 else { continue }
            let st = CsGrammarRules.foldCs(String(low.dropLast(rule.suffix.count)))
            for rep in rule.reps {
                guard let b = csLex(st + rep).first(where: { $0.pos == "noun" || $0.pos == "propn" }) else { continue }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses), cards: helper.cards(rule.cardId),
                        subpos: rule.label,
                        morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (\(rule.label))", role: b.pos)],
                        features: ["case": rule.label],
                        meta: V2NotesConcepts(
                            extraNote: "Case form of \(b.lemma) (\(rule.label)).",
                            extraConcepts: ["cs:seven_cases_vocative"]
                        )
                    )
                )
            }
        }
        return nil
    }
}
