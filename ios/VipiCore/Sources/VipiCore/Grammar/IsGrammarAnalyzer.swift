import Foundation

/// Offline Icelandic (`is`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class IsGrammarAnalyzer: V2GrammarAnalyzing {
    private static let vid1PlVerbs: Set<String> = [
        "erum", "vorum", "höfum", "förum", "komum", "getum", "viljum", "skulum", "munum", "eigum", "þurfum"
    ]
    private static let adPrepNexts: Set<String> = [
        "því", "mér", "þér", "honum", "henni", "góðu", "húsinu", "borðinu", "þessu", "öllu", "lokum", "minnsta"
    ]
    private static let adConjNexts: Set<String> = [
        "ég", "þú", "hann", "hún", "það", "við", "þið", "þeir", "þær", "þau", "þetta",
        "ekki", "þar", "hér", "allir", "enginn", "maður", "fólk"
    ]
    private static let adInfSuffixes = ["a", "ast", "á", "ó", "ú"]
    private static let adShortInfs: Set<String> = ["fá", "sjá", "ná", "slá", "þvo", "búa", "snúa", "flýja"]
    private static let nounAdjPron: Set<String> = ["noun", "adj", "pron"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let coreOpenPos: Set<String> = ["noun", "verb", "adj"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func iceLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func iceInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 25)
    }

    private func getParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 40) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                let notSbjv = !ps.contains("SBJV")
                if out["1s_pres"] == nil && notSbjv && ps.isSuperset(of: ["PRS", "1", "SG"]) {
                    out["1s_pres"] = surf
                } else if out["3s_pres"] == nil && notSbjv && ps.isSuperset(of: ["PRS", "3", "SG"]) {
                    out["3s_pres"] = surf
                } else if out["1p_pres"] == nil && notSbjv && ps.isSuperset(of: ["PRS", "1", "PL"]) {
                    out["1p_pres"] = surf
                } else if out["1s_past"] == nil && notSbjv && ps.isSuperset(of: ["PST", "1", "SG"]) {
                    out["1s_past"] = surf
                } else if out["supine"] == nil && (ps.contains("SUP") || ps.contains("V.PTCP")) {
                    out["supine"] = surf
                }
            }
            return out
        }
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: IsGrammarRules.tokenRegexIs) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: IsGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: IsGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: IsGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "is:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevLow = wo > 0 ? rawPieces[wIdxs[wo - 1]].raw.lowercased() : ""
                let nextLow = wo + 1 < wIdxs.count ? rawPieces[wIdxs[wo + 1]].raw.lowercased() : ""
                let rm = helper.store.registerMarkers[IsGrammarRules.foldIs(piece.raw)]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim =
                    analyzeWord(piece.raw, prevLow: prevLow, nextLow: nextLow)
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
        let rawJoined = IsGrammarRules.foldIsPhrase(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { IsGrammarRules.foldIsPhrase(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = IsGrammarRules.detectConstructions(
            tokens: &tokens, wordIdxs: wordIdxs, cardsMap: helper.store.cards
        )
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.stdEquiv, pos: "intj", shortGloss: String(rm.stdEquiv.prefix(18)),
                senses: [rm.note], cards: helper.cards("is:pos:adv"), subpos: vLow,
                features: ["register": vLow],
                meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
            )
        )
    }

    private func fallbackCardId(pos: String, low: String) -> String {
        switch pos {
        case "prep": return "is:prep:core"
        case "conj", "conj_sub": return "is:conj:core"
        case "pron", "det": return "is:pron:core"
        case "adj": return "is:pos:adj"
        case "adv", "part", "intj": return "is:pos:adv"
        case "verb": return (low.hasSuffix("a") || low.hasSuffix("ast")) ? "is:form:NFIN" : "is:tense:PRS"
        case "aux": return "is:tense:PRS"
        default: return "is:pos:noun"
        }
    }

    private func enrichCards(
        _ base: [UniversalCard], low: String, lem: String, pos: String,
        isDef: Bool = false, isMid: Bool = false, isUUml: Bool = false, isIUml: Bool = false
    ) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        let lemLow = lem.lowercased()
        let autoMid = pos == "verb" && low.hasSuffix("st") && lem.hasSuffix("st")
        if isMid || autoMid { push("is:voice:middle", front: true) }
        if isDef { push("is:def:suffix", front: true) }
        let autoU = low.contains("ö") && lemLow.contains("a") && !lemLow.contains("ö")
        if isUUml || IsGrammarRules.uUmlautMap[low] != nil || autoU { push("is:phon:u_umlaut") }
        if isIUml || IsGrammarRules.iUmlautMap[low] != nil { push("is:phon:i_umlaut") }
        if out.isEmpty { push(fallbackCardId(pos: pos, low: low)) }
        return out
    }

    private func splitDefMorphemes(_ raw: String, low: String, short: String) -> [MorphemePiece]? {
        for rule in IsGrammarRules.defSuffixes {
            let slen = rule.suffix.count
            if low.hasSuffix(rule.suffix) && low.count > slen + 1 {
                return [
                    MorphemePiece(form: String(raw.dropLast(slen)), gloss: short, role: "noun"),
                    MorphemePiece(form: String(raw.suffix(slen)), gloss: "the (\(rule.label))", role: "det")
                ]
            }
        }
        return nil
    }

    private func replaceFirst(_ text: String, _ target: String, with rep: String) -> String {
        guard let r = text.range(of: target) else { return text }
        var copy = text
        copy.replaceSubrange(r, with: rep)
        return copy
    }

    private func tryPeelDefinite(_ raw: String, low: String) -> UniversalEntry? {
        guard low.count >= 4 else { return nil }
        for rule in IsGrammarRules.defSuffixes {
            let slen = rule.suffix.count
            guard low.hasSuffix(rule.suffix), low.count > slen + 1 else { continue }
            let st = String(low.dropLast(slen))
            var cands = [st, st + "ur", st + "a", st + "i", st + "r"]
            if st.contains("ö") {
                let stA = replaceFirst(st, "ö", with: "a")
                cands.append(contentsOf: [stA, stA + "ur", stA + "a"])
            }
            for c in cands {
                guard
                    let b = iceLex(IsGrammarRules.foldIs(c)).first(where: {
                        $0.pos == "noun" && $0.surf.lowercased() == c
                    })
                else { continue }
                let lemLow = b.lemma.lowercased()
                let isU = st.contains("ö") && lemLow.contains("a") && !lemLow.contains("ö")
                var cids = ["is:def:suffix"]
                if let cs = rule.features["case"] { cids.append("is:case:\(cs.uppercased())") }
                let cards = enrichCards(
                    helper.cardsForIds(cids), low: low, lem: b.lemma, pos: "noun", isDef: true, isUUml: isU
                )
                let sufRaw = String(raw.suffix(slen))
                let morphs = [
                    MorphemePiece(form: String(raw.dropLast(slen)), gloss: b.shortGloss, role: "noun"),
                    MorphemePiece(form: sufRaw, gloss: "the (\(rule.label))", role: "det")
                ]
                let uSuffix = isU ? " Shows u-umlaut (a→ö)!" : ""
                let exC = ["is:four_cases_def_suffix"] + (isU ? ["is:u_and_i_umlaut"] : [])
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "noun",
                        shortGloss: String("the \(b.shortGloss)".prefix(18)),
                        senses: ["definite \(rule.label) of \(b.lemma) (\(b.shortGloss))"],
                        cards: cards, subpos: rule.label, morphemes: morphs, features: rule.features,
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes,
                            extraNote:
                                "Suffixed Icelandic definite article -\(sufRaw) (\(rule.label)) on \(b.lemma)."
                                + uSuffix,
                            extraConcepts: exC
                        )
                    )
                )
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String, prevLow: String, nextLow: String) -> UniversalEntry? {
        let low = raw.lowercased()
        let norm = IsGrammarRules.foldIs(raw)

        if let e = analyzeFusedThu(raw, low: low) { return e }
        if let e = analyzeClosed(raw, low: low, nextLow: nextLow) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm, prevLow: prevLow) { return e }
        if let e = tryPeelDefinite(raw, low: low) { return e }
        if let e = tryMiddleOrCompound(raw, low: low) { return e }
        if raw.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("is:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func analyzeFusedThu(_ raw: String, low: String) -> UniversalEntry? {
        guard let f = IsGrammarRules.fusedThu[low] else { return nil }
        let cids = ["is:clitic:thu", f.features["mood"] == "imp" ? "is:mood:IMP" : "is:tense:PRS"]
        let cards = enrichCards(helper.cardsForIds(cids), low: low, lem: f.lemma, pos: f.pos)
        let parts = f.brk.components(separatedBy: " + ")
        let stemP = parts[0]
        let sufP = parts.count > 1 ? parts[1] : "þú"
        let unote = iceLex(IsGrammarRules.foldIs(f.lemma)).first?.usageNotes ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: f.lemma, pos: f.pos, shortGloss: f.gloss,
                senses: ["\(f.gloss) (\(f.brk))"], cards: cards, subpos: "fused \(f.brk)",
                morphemes: [
                    MorphemePiece(form: String(raw.dropLast(2)), gloss: "\(stemP) (\(f.lemma))", role: f.pos),
                    MorphemePiece(form: String(raw.suffix(2)), gloss: "\(sufP) (you sg.)", role: "pron")
                ],
                features: f.features, paradigm: getParadigm(f.lemma),
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote: "Spoken/chat Icelandic fuses pronoun þú onto \(f.lemma) (\(f.brk) → \(raw)).",
                    extraConcepts: ["is:v2_word_order", "core:clitic"]
                )
            )
        )
    }

    private func analyzeClosed(_ raw: String, low: String, nextLow: String) -> UniversalEntry? {
        guard let spec = IsGrammarRules.closedExactIs[low] else { return nil }
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if low == "við" {
            let isFirstPlVerb =
                nextLow.hasSuffix("um") || nextLow.hasSuffix("umst") || Self.vid1PlVerbs.contains(nextLow)
            if !isFirstPlVerb {
                rp = "prep"
                rlem = "við"
                rgl = "by / with / at"
                feats = ["gov_case": "acc/dat"]
                cids = ["is:prep:core"]
            }
        } else if low == "að" {
            if Self.adPrepNexts.contains(nextLow) {
                rp = "prep"
                rlem = "að"
                rgl = "to / at (+Dat)"
                feats = ["gov_case": "dat"]
                cids = ["is:prep:core", "is:case:DAT"]
            } else if Self.adConjNexts.contains(nextLow)
                || (!nextLow.isEmpty && !Self.adInfSuffixes.contains { nextLow.hasSuffix($0) }
                    && !Self.adShortInfs.contains(nextLow))
            {
                rp = "conj_sub"
                rlem = "að"
                rgl = "that (conj.)"
                feats = [:]
                cids = ["is:conj:core"]
            }
        }
        let cards = enrichCards(helper.cardsForIds(cids), low: low, lem: rlem, pos: rp)
        let unote = iceLex(IsGrammarRules.foldIs(rlem)).first?.usageNotes ?? ""
        let isQuirky =
            (IsGrammarRules.datSubjProns.contains(low) && IsGrammarRules.datQuirkyVerbs.contains(nextLow))
            || (IsGrammarRules.accSubjProns.contains(low) && IsGrammarRules.accQuirkyVerbs.contains(nextLow))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl, senses: ["\(rgl) (\(rlem))"],
                cards: cards, subpos: feats["case"] ?? feats["tense"] ?? "", features: feats,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: isQuirky ? ["is:quirky_subjects"] : []
                )
            )
        )
    }

    private func analyzeLexOrInfl(
        _ raw: String, low: String, norm: String, prevLow: String
    ) -> UniversalEntry? {
        let lex = iceLex(norm)
        let infl = iceInfl(norm)
        var exactLex = lex.filter { $0.surf.lowercased() == low }
        var exactInfl = infl.filter { $0.surf.lowercased() == low }
        if prevLow == "að" {
            let vLexAd = exactLex.filter { $0.pos == "verb" || $0.pos == "aux" }
            if !vLexAd.isEmpty {
                exactLex = vLexAd + exactLex.filter { $0.pos != "verb" && $0.pos != "aux" }
            }
            let vInflAd = exactInfl.filter { $0.pos == "verb" || $0.pos == "aux" }
            if !vInflAd.isEmpty {
                exactInfl = vInflAd + exactInfl.filter { $0.pos != "verb" && $0.pos != "aux" }
            }
        }
        let bestLex = exactLex.first ?? lex.first
        let inflPool = exactInfl.isEmpty ? infl : exactInfl
        let bestInfl = pickBestInfl(pool: inflPool, low: low, prevLow: prevLow)

        if let u = tryUmlautOverride(raw, low: low, bestInfl: bestInfl) { return u }
        if let bi = bestInfl, shouldUseInfl(low: low, prevLow: prevLow, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if let bl = bestLex {
            return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func pickBestInfl(
        pool: [GrammarInflRow], low: String, prevLow: String
    ) -> GrammarInflRow? {
        let isAd = prevLow == "að"
        let isNonAdPrep = IsGrammarRules.prepCases[prevLow] != nil && !isAd
        let endsSt = low.hasSuffix("st")
        func key(_ r: GrammarInflRow) -> (Int, Int, Int, Int, Int) {
            let k3 = (isNonAdPrep && Self.nounAdjPron.contains(r.pos)) ? 0 : (r.pos == "verb" ? 0 : 1)
            let k4 =
                (r.features.contains("DEF") || r.features.contains("NOM") || r.features.contains("ACC")
                    || r.features.contains("DAT") || r.features.contains("PRS") || r.features.contains("PST"))
                ? 0 : 1
            return (
                r.surf.lowercased() == low ? 0 : 1,
                (isAd && (r.pos == "verb" || r.pos == "aux")) ? 0 : 1,
                (r.features.contains("MID") && endsSt) ? 0 : 1,
                k3,
                k4
            )
        }
        return pool.min { key($0) < key($1) }
    }

    private func tryUmlautOverride(
        _ raw: String, low: String, bestInfl: GrammarInflRow?
    ) -> UniversalEntry? {
        if let uSpec = IsGrammarRules.uUmlautMap[low],
            bestInfl == nil || bestInfl!.lemma.lowercased() != uSpec.lemma
        {
            let lr = iceLex(IsGrammarRules.foldIs(uSpec.lemma))
            let b = lr.first(where: { $0.pos == uSpec.pos }) ?? lr.first
            let short = b?.shortGloss ?? uSpec.lemma
            let isDef = uSpec.label.contains("def.")
            var fd: [String: String] = ["num": uSpec.label.contains("pl") ? "pl" : "sg"]
            if isDef { fd["def"] = "def" }
            if uSpec.label.contains("dat") {
                fd["case"] = "dat"
            } else if uSpec.label.contains("nom") {
                fd["case"] = "nom"
            }
            let cards = enrichCards(
                helper.cards("is:phon:u_umlaut"), low: low, lem: uSpec.lemma, pos: uSpec.pos,
                isDef: isDef, isUUml: true
            )
            let morphs = isDef ? splitDefMorphemes(raw, low: low, short: short) : nil
            let exC = ["is:u_and_i_umlaut"] + (isDef ? ["is:four_cases_def_suffix"] : [])
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: uSpec.lemma, pos: uSpec.pos, shortGloss: short,
                    senses: ["\(uSpec.label) of \(uSpec.lemma) (\(short))"], cards: cards,
                    subpos: uSpec.label, morphemes: morphs, features: fd,
                    meta: V2NotesConcepts(
                        usageNotes: b?.usageNotes ?? "",
                        extraNote: "Icelandic u-umlaut shifts stem ‘a’ in \(uSpec.lemma) → ‘ö’ in \(raw)!",
                        extraConcepts: exC
                    )
                )
            )
        }
        if let iSpec = IsGrammarRules.iUmlautMap[low],
            bestInfl == nil || bestInfl!.lemma.lowercased() != iSpec.lemma
        {
            let lr = iceLex(IsGrammarRules.foldIs(iSpec.lemma))
            let b = lr.first(where: { $0.pos == iSpec.pos }) ?? lr.first
            let short = b?.shortGloss ?? iSpec.lemma
            let isDef = iSpec.label.contains("def.")
            let fd: [String: String]
            if iSpec.label.contains("pres") {
                fd = ["tense": "pres"]
            } else if iSpec.label.contains("sbjv") {
                fd = ["mood": "subj", "tense": "past"]
            } else {
                fd = ["num": "pl"]
            }
            let cards = enrichCards(
                helper.cards("is:phon:i_umlaut"), low: low, lem: iSpec.lemma, pos: iSpec.pos,
                isDef: isDef, isIUml: true
            )
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: iSpec.lemma, pos: iSpec.pos, shortGloss: short,
                    senses: ["\(iSpec.label) of \(iSpec.lemma) (\(short))"], cards: cards,
                    subpos: iSpec.label, features: fd,
                    meta: V2NotesConcepts(
                        usageNotes: b?.usageNotes ?? "",
                        extraNote: "Icelandic i-umlaut fronts the stem vowel of \(iSpec.lemma) → \(raw)!",
                        extraConcepts: ["is:u_and_i_umlaut"]
                    )
                )
            )
        }
        return nil
    }

    private func shouldUseInfl(
        low: String, prevLow: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow
    ) -> Bool {
        guard let bl = bestLex else { return true }
        let lexSurfLow = bl.surf.lowercased()
        if prevLow == "að" && (bl.pos == "verb" || bl.pos == "aux") && lexSurfLow == low { return false }
        let infSurfLow = bestInfl.surf.lowercased()
        if infSurfLow == low && lexSurfLow != low { return true }
        if infSurfLow != bestInfl.lemma.lowercased() && !Self.closedPos.contains(bl.pos) {
            let keepCommonLex = Self.coreOpenPos.contains(bl.pos) && lexSurfLow == low && bl.freqRank < 5000
            return !keepCommonLex
        }
        return false
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = iceLex(IsGrammarRules.foldIs(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let fr = IsGrammarRules.humanIsFeats(row.features)
        var fDict = fr.features
        let isDef = fDict["def"] == "def"
        let isMid =
            fDict["voice"] == "mid"
            || (row.pos == "verb" && low.hasSuffix("st") && row.lemma.hasSuffix("st"))
        if isMid { fDict["voice"] = "mid" }
        let lemLow = row.lemma.lowercased()
        let isU =
            (low.contains("ö") && lemLow.contains("a") && !lemLow.contains("ö"))
            || IsGrammarRules.uUmlautMap[low] != nil
        let isI = IsGrammarRules.iUmlautMap[low] != nil
        let cards = enrichCards(
            helper.cardsForIds(fr.cardIds), low: low, lem: row.lemma, pos: row.pos,
            isDef: isDef, isMid: isMid, isUUml: isU, isIUml: isI
        )
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        let unote = base?.usageNotes ?? ""
        let morphs = (isDef && row.pos == "noun") ? splitDefMorphemes(raw, low: low, short: short) : nil
        var exC: [String] = []
        if isDef { exC.append("is:four_cases_def_suffix") }
        if isMid { exC.append("is:middle_voice_st") }
        if isU || isI { exC.append("is:u_and_i_umlaut") }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: cards, subpos: fr.label, morphemes: morphs, features: fDict,
                paradigm: row.pos == "verb" ? getParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote, extraConcepts: exC
                )
            )
        )
    }

    private func buildLexEntry(
        _ raw: String, low: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        let gen = V2GrammarPackHelper.extractJsonField(row.extraJson, key: "gen")
        var fDict: [String: String] = [:]
        var fCardIds: [String] = []
        var fLbl = row.subpos
        if !gen.isEmpty { fDict["gen"] = gen }
        if let bi = bestInfl, bi.surf.lowercased() == low && bi.pos == row.pos {
            let fr = IsGrammarRules.humanIsFeats(bi.features)
            fDict = fr.features
            fCardIds.append(contentsOf: fr.cardIds)
            fLbl = fr.label
        }
        let isMid = row.pos == "verb" && (low.hasSuffix("st") || row.lemma.hasSuffix("st"))
        if isMid { fDict["voice"] = "mid" }
        let cards = enrichCards(
            helper.cardsForIds(fCardIds), low: low, lem: row.lemma, pos: row.pos,
            isDef: fDict["def"] == "def", isMid: isMid
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses), cards: cards,
                reading: row.reading, subpos: fLbl, features: fDict,
                paradigm: row.pos == "verb" ? getParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes, extraNote: row.preferredNote,
                    extraConcepts: isMid ? ["is:middle_voice_st"] : []
                )
            )
        )
    }

    private func tryMiddleOrCompound(_ raw: String, low: String) -> UniversalEntry? {
        if low.hasSuffix("st") && low.count >= 5 {
            let st = String(low.dropLast(2))
            for add in ["a", "ast", "ja"] {
                guard let b = iceLex(IsGrammarRules.foldIs(st + add)).first(where: { $0.pos == "verb" }) else {
                    continue
                }
                let cards = enrichCards(
                    helper.cards("is:voice:middle"), low: low, lem: b.lemma, pos: "verb", isMid: true
                )
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["middle voice (-st) of \(b.lemma) (\(b.shortGloss))"], cards: cards,
                        subpos: "mid(-st)",
                        morphemes: [
                            MorphemePiece(form: String(raw.dropLast(2)), gloss: b.shortGloss, role: "verb"),
                            MorphemePiece(form: "st", gloss: "middle voice", role: "suffix")
                        ],
                        features: ["voice": "mid"],
                        meta: V2NotesConcepts(extraConcepts: ["is:middle_voice_st"])
                    )
                )
            }
        }
        let n = low.count
        if n >= 7 && n <= 24 {
            let minCut = max(3, n - 11)
            for cut in minCut..<(n - 2) {
                let left = String(low.prefix(cut))
                let right = String(low.dropFirst(cut))
                let rl = iceLex(IsGrammarRules.foldIs(right)).filter { $0.pos == "noun" || $0.pos == "adj" }
                let ri = (rl.isEmpty && right.count >= 4) ? iceInfl(IsGrammarRules.foldIs(right)) : []
                if rl.isEmpty && ri.isEmpty { continue }
                var trimLeft = left
                while trimLeft.hasSuffix("s") { trimLeft.removeLast() }
                guard
                    let lHit = iceLex(IsGrammarRules.foldIs(trimLeft)).first(where: {
                        Self.coreOpenPos.contains($0.pos)
                    })
                else { continue }
                let rb = rl.first
                let rPos = rb?.pos ?? ri[0].pos
                let rLem = raw.first?.isUppercase == true ? raw : left + (rb?.lemma ?? ri[0].lemma)
                let rGl = rb?.shortGloss ?? ri[0].lemma
                let isDefC = !ri.isEmpty && ri[0].features.contains("DEF")
                let cards = enrichCards([], low: low, lem: rLem, pos: rPos, isDef: isDefC)
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: rLem, pos: rPos,
                        shortGloss: String("\(lHit.shortGloss) \(rGl)".prefix(18)),
                        senses: ["compound: \(left) + \(right)"], cards: cards, subpos: "compound",
                        morphemes: [
                            MorphemePiece(form: String(raw.prefix(cut)), gloss: lHit.shortGloss, role: lHit.pos),
                            MorphemePiece(form: String(raw.dropFirst(cut)), gloss: rGl, role: rPos)
                        ],
                        features: isDefC ? ["def": "def"] : [:]
                    )
                )
            }
        }
        return nil
    }
}
