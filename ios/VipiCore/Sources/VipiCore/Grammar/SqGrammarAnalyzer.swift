import Foundation

/// Offline Albanian (`sq`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class SqGrammarAnalyzer: V2GrammarAnalyzing {
    private static let commonVerbsSq: Set<String> = [
        "shkoj", "shkosh", "shkon", "vij", "vish", "vjen", "flas", "flasësh", "punoj", "lexoj",
        "bëj", "bën", "pashë", "thashë", "dhashë", "jap", "jep", "pëlqen", "shihemi", "lutem",
        "fal", "falni", "dua", "do", "di", "harrosh", "jetë", "ketë", "jem", "jesh", "kem", "kesh"
    ]
    private static let teSubjPrevs: Set<String> = ["do", "dua", "duhet", "mund", "për", "që", "pa", "më", "se", "nuk"]
    private static let teSubjNexts: Set<String> = [
        "mos", "u", "më", "i", "e", "na", "ju", "shihemi", "jetë", "ketë", "shkoj", "vij", "flas", "punoj", "bëj",
        "lexoj"
    ]
    private static let teCliticNexts: Set<String> = [
        "lutem", "dua", "fal", "pashë", "thashë", "dhashë", "pres", "njoh", "shoh"
    ]
    private static let iCliticNexts: Set<String> = [
        "thashë", "dhashë", "jap", "jep", "pashë", "fola", "shkruaj", "dërgoj", "pëlqen", "duhet", "kam", "ke", "ka"
    ]
    private static let eCliticNexts: Set<String> = [
        "di", "pashë", "lexoj", "lexova", "njoh", "shoh", "dua", "kam", "ke", "ka", "bëra", "mora", "gjeta", "dëgjova"
    ]
    private static let meCompNexts: Set<String> = [
        "i", "e", "të", "së", "mirë", "shumë", "shpejt", "bukur", "pak", "vonë", "herët"
    ]
    private static let posFallback: [String: String] = [
        "prep": "sq:prep:core", "conj": "sq:conj:core", "conj_sub": "sq:conj:core", "pron": "sq:pron:core",
        "det": "sq:art:linker", "adj": "sq:pos:adj", "adv": "sq:pos:adv", "part": "sq:pos:adv",
        "intj": "sq:pos:adv", "verb": "sq:tense:PRS", "aux": "sq:tense:PRS"
    ]
    private static let doWantPrevs: Set<String> = ["ti", "ai", "ajo", "çfarë", "kush", "nuk", "s'"]
    private static let linkerWords: Set<String> = ["i", "e", "të", "së"]
    private static let nounAdjPron: Set<String> = ["noun", "adj", "pron"]
    private static let closedPos: Set<String> = ["prep", "conj", "pron", "det", "part", "adv", "intj"]
    private static let syncopeCons: Set<Character> = ["r", "l", "m", "n"]
    private static let sqVowels: Set<Character> = ["a", "e", "i", "o", "u", "y", "ë"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func sqLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 800, useColloquialOrder: true)
    }

    private func sqInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 25)
    }

    private func getParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 40) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                let plainInd = !ps.contains("ADM") && !ps.contains("SBJV")
                if out["2s_pres"] == nil && plainInd && ps.isSuperset(of: ["PRS", "2", "SG"]) {
                    out["2s_pres"] = surf
                } else if out["3s_pres"] == nil && plainInd && ps.isSuperset(of: ["PRS", "3", "SG"]) {
                    out["3s_pres"] = surf
                } else if out["1s_aor"] == nil
                    && (ps.contains("AOR") || (ps.contains("PST") && !ps.contains("IPFV")))
                    && ps.isSuperset(of: ["1", "SG"])
                {
                    out["1s_aor"] = surf
                } else if out["3s_admir"] == nil && ps.isSuperset(of: ["ADM", "3", "SG"]) {
                    out["3s_admir"] = surf
                }
            }
            return out
        }
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: SqGrammarRules.tokenRegexSq) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: SqGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: SqGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: SqGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "sq:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevLow = wo > 0 ? normApos(rawPieces[wIdxs[wo - 1]].raw) : ""
                let nextLow = wo + 1 < wIdxs.count ? normApos(rawPieces[wIdxs[wo + 1]].raw) : ""
                let norm = SqGrammarRules.foldSq(piece.raw)
                var rm = helper.store.registerMarkers[norm]
                if rm != nil && norm == "mire" && piece.raw.lowercased() == "mirë" { rm = nil }
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim =
                    analyzeWord(piece.raw, prevLow: prevLow, nextLow: nextLow, depth: 0)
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
        let rawJoined = SqGrammarRules.foldSqPhrase(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { SqGrammarRules.foldSqPhrase(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let constructions = SqGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func normApos(_ s: String) -> String { s.lowercased().replacingOccurrences(of: "’", with: "'") }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let cid = rm.variety == "GHEG" ? "sq:register:gheg" : "sq:pos:adv"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.stdEquiv, pos: "intj", shortGloss: String(rm.stdEquiv.prefix(18)),
                senses: [rm.note], cards: helper.cards(cid), subpos: vLow,
                features: ["register": vLow],
                meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["sq:tosk_gheg_register"])
            )
        )
    }

    private func looksVerbSq(_ w: String) -> Bool {
        guard !w.isEmpty else { return false }
        let low = w.lowercased()
        if Self.commonVerbsSq.contains(low) { return true }
        if SqGrammarRules.articulatedAdjs.contains(low) || SqGrammarRules.closedExactSq[low] != nil { return false }
        let folded = SqGrammarRules.foldSq(low)
        if sqInfl(folded).contains(where: { $0.pos == "verb" }) {
            let lx = sqLex(folded)
            if lx.isEmpty || lx[0].pos == "verb" { return true }
        }
        return false
    }

    private func enrichCards(
        _ base: [UniversalCard], pos: String, isDef: Bool = false, isAdm: Bool = false
    ) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        if isAdm { push("sq:mood:admirative", front: true) }
        if isDef { push("sq:def:article", front: true) }
        if out.isEmpty { push(Self.posFallback[pos] ?? "sq:pos:noun") }
        return out
    }

    private func splitDefMorphemes(_ raw: String, low: String, short: String) -> [MorphemePiece]? {
        for rule in SqGrammarRules.defSuffixes {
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

    private func tryPeelDefinite(_ raw: String, low: String) -> UniversalEntry? {
        guard low.count >= 4 else { return nil }
        for rule in SqGrammarRules.defSuffixes {
            let slen = rule.suffix.count
            guard low.hasSuffix(rule.suffix), low.count > slen + 1 else { continue }
            let st = String(low.dropLast(slen))
            var cands = rule.adds.map { st + $0 }
            let chars = Array(st)
            if chars.count >= 3 && Self.syncopeCons.contains(chars[chars.count - 1])
                && !Self.sqVowels.contains(chars[chars.count - 2])
            {
                cands.append(String(st.dropLast(1)) + "ë" + String(chars[chars.count - 1]))
            }
            for c in cands {
                let fc = SqGrammarRules.foldSq(c)
                guard
                    let b = sqLex(fc).first(where: {
                        $0.pos == "noun" && ($0.surf.lowercased() == c || SqGrammarRules.foldSq($0.surf) == fc)
                    })
                else { continue }
                let cs = rule.features["case"]
                let cidCase = cs == "nom" ? "sq:case:NOM" : (cs == "acc" ? "sq:case:ACC" : "sq:case:GEN_DAT")
                let cards = enrichCards(helper.cards("sq:def:article", cidCase), pos: "noun", isDef: true)
                let sufRaw = String(raw.suffix(slen))
                let morphs = [
                    MorphemePiece(form: String(raw.dropLast(slen)), gloss: b.shortGloss, role: "noun"),
                    MorphemePiece(form: sufRaw, gloss: "the (\(rule.label))", role: "det")
                ]
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "noun",
                        shortGloss: String("the \(b.shortGloss)".prefix(18)),
                        senses: ["definite \(rule.label) of \(b.lemma) (\(b.shortGloss))"],
                        cards: cards, subpos: rule.label, morphemes: morphs, features: rule.features,
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes,
                            extraNote: "Albanian postposed definite article -\(sufRaw) (\(rule.label)) on \(b.lemma).",
                            extraConcepts: ["sq:postposed_articles", "core:definite"]
                        )
                    )
                )
            }
        }
        return nil
    }

    private func analyzeWord(
        _ raw: String, prevLow: String, nextLow: String, depth: Int
    ) -> UniversalEntry? {
        let low = raw.lowercased().replacingOccurrences(of: "’", with: "'")
        let norm = SqGrammarRules.foldSq(raw)

        if let e = analyzeLinkerOrClitic(raw, low: low, prevLow: prevLow, nextLow: nextLow) { return e }
        if depth < 3 && (low.hasPrefix("s'") || low.hasPrefix("ç'")) && low.count >= 4 {
            if let e = analyzeContraction(raw, low: low, nextLow: nextLow, depth: depth) { return e }
        }
        if let e = analyzeFusedAdmirGheg(raw, low: low, prevLow: prevLow) { return e }
        if let e = analyzeClosed(raw, low: low, prevLow: prevLow, nextLow: nextLow) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm, prevLow: prevLow) { return e }
        if let e = tryProductiveFallbacks(raw, low: low) { return e }
        if raw.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                    senses: ["proper name (\(raw))"], cards: helper.cards("sq:pos:noun"), subpos: "name"
                )
            )
        }
        return nil
    }

    private func linkerEntry(
        _ raw: String, lemma: String, pos: String, gloss: String, sense: String,
        cardId: String, subpos: String, features: [String: String], concept: String, unote: String = ""
    ) -> UniversalEntry {
        helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: lemma, pos: pos, shortGloss: gloss, senses: [sense],
                cards: helper.cards(cardId), subpos: subpos, features: features,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: [concept])
            )
        )
    }

    private func analyzeLinkerOrClitic(
        _ raw: String, low: String, prevLow: String, nextLow: String
    ) -> UniversalEntry? {
        switch low {
        case "të":
            let isSubjCtx = Self.teSubjPrevs.contains(prevLow) || Self.teSubjNexts.contains(nextLow)
            if !isSubjCtx && Self.teCliticNexts.contains(nextLow) {
                return linkerEntry(
                    raw, lemma: "ti", pos: "pron", gloss: "you / to you (clitic)", sense: "2sg object clitic të",
                    cardId: "sq:clitic:obj", subpos: "2sg clitic", features: ["per": "2", "num": "sg"],
                    concept: "sq:subjunctive_te_clitics"
                )
            }
            if !isSubjCtx
                && (SqGrammarRules.articulatedAdjs.contains(nextLow) || (!prevLow.isEmpty && !looksVerbSq(nextLow)))
            {
                return linkerEntry(
                    raw, lemma: "i", pos: "det", gloss: "linking art. (pl/obl.)",
                    sense: "preposed linking article të (adjectives & genitives)", cardId: "sq:art:linker",
                    subpos: "linker (pl/obl)", features: ["role": "linking_article"], concept: "sq:linking_articles"
                )
            }
            let unote = isSubjCtx ? (sqLex("te").first?.usageNotes ?? "") : ""
            return linkerEntry(
                raw, lemma: "të", pos: "part", gloss: "to (subjunctive)", sense: "subjunctive particle të",
                cardId: "sq:mood:subj", subpos: "subj. part.", features: ["mood": "subj"],
                concept: "sq:subjunctive_te_clitics", unote: unote
            )
        case "i":
            if Self.iCliticNexts.contains(nextLow) || looksVerbSq(nextLow) {
                return linkerEntry(
                    raw, lemma: "ai", pos: "pron", gloss: "to him/her / them (clitic)",
                    sense: "3sg dat / 3pl acc clitic i", cardId: "sq:clitic:obj", subpos: "3sg.dat/3pl.acc",
                    features: ["per": "3"], concept: "sq:subjunctive_te_clitics"
                )
            }
            return linkerEntry(
                raw, lemma: "i", pos: "det", gloss: "linking art. (m.sg)",
                sense: "preposed linking article i (m. nom. sg. adj/gen)", cardId: "sq:art:linker",
                subpos: "linker (m.sg)", features: ["gen": "m", "num": "sg", "role": "linking_article"],
                concept: "sq:linking_articles"
            )
        case "e":
            if Self.eCliticNexts.contains(nextLow) || looksVerbSq(nextLow) {
                return linkerEntry(
                    raw, lemma: "ai", pos: "pron", gloss: "him/her/it (acc clitic)",
                    sense: "3sg direct object clitic e", cardId: "sq:clitic:obj", subpos: "3sg.acc",
                    features: ["case": "acc", "per": "3", "num": "sg"], concept: "sq:subjunctive_te_clitics"
                )
            }
            return linkerEntry(
                raw, lemma: "i", pos: "det", gloss: "linking art. (f./acc)",
                sense: "preposed linking article e (f. nom. sg. / def. acc. / gen)", cardId: "sq:art:linker",
                subpos: "linker (f/acc)", features: ["gen": "f", "role": "linking_article"],
                concept: "sq:linking_articles"
            )
        default:
            return nil
        }
    }

    private func analyzeContraction(
        _ raw: String, low: String, nextLow: String, depth: Int
    ) -> UniversalEntry? {
        let stemR = String(raw.dropFirst(2))
        let isS = low.hasPrefix("s'")
        guard let subP = analyzeWord(stemR, prevLow: String(low.prefix(2)), nextLow: nextLow, depth: depth + 1)
        else { return nil }
        let headCid = isS ? "sq:neg:nuk_mos" : "sq:pron:core"
        let cards = enrichCards(helper.cards(headCid) + Array(subP.cards.prefix(2)), pos: subP.pos)
        let pref = String(raw.prefix(2))
        let gl = String((isS ? "not \(subP.shortGloss)" : "what \(subP.shortGloss)").prefix(18))
        let senseLead = isS ? "negated contraction s’ (= nuk)" : "question clitic ç’ (= çfarë)"
        var feats = subP.features
        if isS { feats["polarity"] = "neg" } else { feats["mood"] = "int" }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: subP.lemma, pos: subP.pos, shortGloss: gl,
                senses: ["\(senseLead) + \(stemR) (\(subP.lemma))"], cards: cards,
                subpos: "\(isS ? "neg" : "Q") \(subP.subpos)".trimmingCharacters(in: .whitespaces),
                morphemes: [
                    MorphemePiece(
                        form: pref, gloss: isS ? "not (nuk)" : "what (çfarë)", role: isS ? "part" : "pron"
                    ),
                    MorphemePiece(form: stemR, gloss: subP.shortGloss, role: subP.pos)
                ],
                features: feats,
                meta: V2NotesConcepts(
                    extraNote: "Spoken/texted clitic \(pref) attached directly to \(stemR).",
                    extraConcepts: [isS ? "core:negation" : "core:question", "sq:tosk_gheg_register"]
                )
            )
        )
    }

    private func analyzeFusedAdmirGheg(_ raw: String, low: String, prevLow: String) -> UniversalEntry? {
        if let fc = SqGrammarRules.fusedClitics[low] {
            let joined = fc.pairs.map(\.form).joined(separator: " + ")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: fc.lemma, pos: "pron", shortGloss: String(fc.gloss.prefix(18)),
                    senses: ["fused clitic cluster (\(fc.sublabel))"], cards: helper.cards("sq:clitic:obj"),
                    subpos: fc.sublabel,
                    morphemes: fc.pairs.map { MorphemePiece(form: $0.form, gloss: $0.gloss, role: "clitic") },
                    features: ["clitic": "fused_pair"],
                    meta: V2NotesConcepts(
                        extraNote:
                            "Albanian fuses indirect + direct clitics into one word (\(joined) → \(raw)).",
                        extraConcepts: ["sq:subjunctive_te_clitics", "core:clitic"]
                    )
                )
            )
        }
        if low != "pasur", let adm = SqGrammarRules.admirativeForms[low] {
            let unote = sqLex(SqGrammarRules.foldSq(adm.lemma)).first?.usageNotes ?? ""
            let morphs: [MorphemePiece]?
            if raw.count >= 5 {
                let stemForm = raw.count > 4 ? String(raw.dropLast(adm.perNum.count)) : raw
                morphs = [
                    MorphemePiece(form: stemForm, gloss: "\(adm.lemma) (participle stem)", role: adm.pos),
                    MorphemePiece(form: String(raw.suffix(2)), gloss: "admirative (-ka-)", role: "suffix")
                ]
            } else {
                morphs = nil
            }
            let note =
                "Albanian admirative mood (mënyra habitore) on \(adm.lemma) expresses surprise, wonder, "
                + "or sudden realization!"
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: adm.lemma, pos: adm.pos, shortGloss: String(adm.gloss.prefix(18)),
                    senses: [adm.gloss, "admirative (habitore) of \(adm.lemma)"],
                    cards: helper.cards("sq:mood:admirative"), subpos: "ADMIR \(adm.perNum)",
                    morphemes: morphs,
                    features: [
                        "mood": "adm", "per": String(adm.perNum.prefix(1)),
                        "num": adm.perNum.contains("sg") ? "sg" : "pl"
                    ],
                    paradigm: getParadigm(adm.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: note, extraConcepts: ["sq:admirative_mood"]
                    )
                )
            )
        }
        if prevLow == "me" && SqGrammarRules.ghegParticiples.contains(low) {
            let mapped = SqGrammarRules.ghegMap[low] ?? (lemma: low, gloss: low)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: mapped.lemma, pos: "verb",
                    shortGloss: String("to \(mapped.gloss) (Gheg)".prefix(18)),
                    senses: ["Gheg short participle of \(mapped.lemma) in ‘me \(raw)’ infinitive"],
                    cards: helper.cards("sq:register:gheg"), subpos: "Gheg inf.",
                    features: ["register": "gheg", "form": "inf"],
                    meta: V2NotesConcepts(
                        extraNote:
                            "Northern Albanian / Kosovo Gheg infinitive: me \(raw) (= Tosk të \(mapped.lemma)).",
                        extraConcepts: ["sq:tosk_gheg_register"]
                    )
                )
            )
        }
        return nil
    }

    private func analyzeClosed(
        _ raw: String, low: String, prevLow: String, nextLow: String
    ) -> UniversalEntry? {
        guard let spec = SqGrammarRules.closedExactSq[low] else { return nil }
        var rp = spec.pos
        var rlem = spec.lemma
        var rgl = spec.gloss
        var feats = spec.features
        var cids = spec.cardIds
        if low == "më" && Self.meCompNexts.contains(nextLow) {
            rp = "part"
            rlem = "më"
            rgl = "more (comparative)"
            feats = ["deg": "comp"]
            cids = ["sq:pos:adv"]
        } else if low == "po" && looksVerbSq(nextLow) {
            rp = "part"
            rlem = "po"
            rgl = "progressive (-ing now)"
            feats = ["aspect": "prog"]
            cids = ["sq:tense:PRS"]
        } else if low == "do" && nextLow != "të" && Self.doWantPrevs.contains(prevLow) {
            rp = "verb"
            rlem = "dua"
            rgl = "want(s) (2/3sg)"
            feats = ["tense": "pres", "num": "sg"]
            cids = ["sq:tense:PRS"]
        }
        let cards = enrichCards(helper.cardsForIds(cids), pos: rp)
        let unote = sqLex(SqGrammarRules.foldSq(rlem)).first?.usageNotes ?? ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rlem, pos: rp, shortGloss: rgl, senses: ["\(rgl) (\(rlem))"],
                cards: cards, subpos: feats["case"] ?? feats["tense"] ?? "", features: feats,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func analyzeLexOrInfl(
        _ raw: String, low: String, norm: String, prevLow: String
    ) -> UniversalEntry? {
        let lex = sqLex(norm)
        let infl = sqInfl(norm)
        let bestLex = lex.first(where: { $0.surf.lowercased() == low }) ?? lex.first
        let exactInfl = infl.filter { $0.surf.lowercased() == low }
        let inflPool = exactInfl.isEmpty ? infl : exactInfl
        let bestInfl = pickBestInfl(pool: inflPool, low: low, prevLow: prevLow)
        if let bi = bestInfl, shouldUseInfl(low: low, bestLex: bestLex, bestInfl: bi) {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if let bl = bestLex {
            return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func pickBestInfl(pool: [GrammarInflRow], low: String, prevLow: String) -> GrammarInflRow? {
        let isLinkerPrev = Self.linkerWords.contains(prevLow)
        let isPrepPrev = SqGrammarRules.prepCases.contains(prevLow)
        func key(_ r: GrammarInflRow) -> (Int, Int, Int, Int) {
            let k2 =
                (isLinkerPrev && (r.pos == "adj" || r.pos == "noun"))
                    || (isPrepPrev && Self.nounAdjPron.contains(r.pos))
                    || r.pos == "verb" ? 0 : 1
            let k3 =
                (r.features.contains("DEF") || r.features.contains("NOM") || r.features.contains("ACC")
                    || r.features.contains("PRS") || r.features.contains("AOR")) ? 0 : 1
            return (r.surf.lowercased() == low ? 0 : 1, r.features.contains("ADM") ? 0 : 1, k2, k3)
        }
        return pool.min { key($0) < key($1) }
    }

    private func shouldUseInfl(
        low: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow
    ) -> Bool {
        guard let bl = bestLex else { return true }
        let infSurfLow = bestInfl.surf.lowercased()
        let lexSurfLow = bl.surf.lowercased()
        if infSurfLow == low && lexSurfLow != low { return true }
        if bestInfl.features.contains("ADM") { return true }
        if infSurfLow != bestInfl.lemma.lowercased() && !Self.closedPos.contains(bl.pos) {
            let keepCommonNoun =
                bl.pos == "noun" && lexSurfLow == low && bl.freqRank < 1200 && bestInfl.pos != "noun"
            return !keepCommonNoun
        }
        return false
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let lemAll = sqLex(SqGrammarRules.foldSq(row.lemma))
        let base = lemAll.first(where: { $0.pos == row.pos }) ?? lemAll.first
        let fr = SqGrammarRules.humanSqFeats(row.features)
        let isDef = fr.features["def"] == "def"
        let isAdm = fr.features["mood"] == "adm"
        let cards = enrichCards(helper.cardsForIds(fr.cardIds), pos: row.pos, isDef: isDef, isAdm: isAdm)
        let short = base?.shortGloss ?? row.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma]
        let unote = base?.usageNotes ?? ""
        let morphs = (isDef && row.pos == "noun") ? splitDefMorphemes(raw, low: low, short: short) : nil
        var exC: [String] = []
        if isDef { exC.append("sq:postposed_articles") }
        if isAdm { exC.append("sq:admirative_mood") }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: cards, subpos: fr.label, morphemes: morphs, features: fr.features,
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
            let fr = SqGrammarRules.humanSqFeats(bi.features)
            fDict = fr.features
            fCardIds.append(contentsOf: fr.cardIds)
            fLbl = fr.label
        }
        let cards = enrichCards(
            helper.cardsForIds(fCardIds), pos: row.pos,
            isDef: fDict["def"] == "def", isAdm: fDict["mood"] == "adm"
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses), cards: cards,
                reading: row.reading, subpos: fLbl, features: fDict,
                paradigm: row.pos == "verb" ? getParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func tryProductiveFallbacks(_ raw: String, low: String) -> UniversalEntry? {
        if let e = tryPeelDefinite(raw, low: low) { return e }
        if low.count >= 4 {
            if let e = tryAdjFallback(raw, low: low) { return e }
            if let e = tryVerbFallback(raw, low: low) { return e }
        }
        if let e = tryAdmirFallback(raw, low: low) { return e }
        if low.count >= 5 {
            for rule in SqGrammarRules.derivFallbacks {
                if low.hasSuffix(rule.suffix) && low.count >= rule.suffix.count + 3 {
                    let base = rule.dropChars > 0 ? String(low.dropLast(rule.dropChars)) : low
                    let dLem = base + rule.addStr
                    let cards = enrichCards(
                        helper.cards(rule.cardId), pos: rule.pos, isDef: rule.features["def"] == "def"
                    )
                    return helper.buildEntry(
                        V2EntrySpec(
                            surface: raw, lemma: dLem, pos: rule.pos, shortGloss: String(dLem.prefix(18)),
                            senses: ["Albanian \(rule.pos) (\(rule.label))"], cards: cards,
                            subpos: rule.label, features: rule.features
                        )
                    )
                }
            }
        }
        return nil
    }

    private func tryAdjFallback(_ raw: String, low: String) -> UniversalEntry? {
        var cands: [(String, [String: String], String)] = []
        if low.hasSuffix("shme") { cands.append((String(low.dropLast(4)) + "shëm", ["gen": "f"], "f./pl adj")) }
        if low.hasSuffix("ore") { cands.append((String(low.dropLast(1)), ["gen": "f"], "f./pl adj")) }
        if low.hasSuffix("e") || low.hasSuffix("a") || low.hasSuffix("ë") {
            cands.append((String(low.dropLast(1)), ["gen": low.hasSuffix("e") ? "f" : "pl"], "f./pl adj"))
        }
        if low.hasSuffix("ësh") { cands.append((String(low.dropLast(3)), ["case": "abl", "num": "pl"], "abl.pl")) }
        for (ac, afd, albl) in cands {
            guard let b = sqLex(SqGrammarRules.foldSq(ac)).first(where: { $0.pos == "adj" }) else { continue }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "adj", shortGloss: b.shortGloss,
                    senses: ["agreed adjective (\(albl)) of \(b.lemma) (\(b.shortGloss))"],
                    cards: enrichCards(helper.cards("sq:pos:adj"), pos: "adj"), subpos: albl, features: afd
                )
            )
        }
        return nil
    }

    private func tryVerbFallback(_ raw: String, low: String) -> UniversalEntry? {
        for rule in SqGrammarRules.verbFallbacks {
            let slen = rule.suffix.count
            guard low.hasSuffix(rule.suffix), low.count > slen + 1 else { continue }
            let st = String(low.dropLast(slen))
            for ve in rule.vends {
                guard let b = sqLex(SqGrammarRules.foldSq(st + ve)).first(where: { $0.pos == "verb" }) else {
                    continue
                }
                let cidV =
                    rule.features["voice"] == "mpass"
                    ? "sq:voice:mid"
                    : (rule.features["mood"] == "imp"
                        ? "sq:mood:IMP" : (rule.features["tense"] == "aor" ? "sq:tense:AOR" : "sq:tense:PRS"))
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                        senses: ["\(rule.label) of \(b.lemma) (\(b.shortGloss))"],
                        cards: enrichCards(helper.cards(cidV), pos: "verb"),
                        subpos: rule.label, features: rule.features
                    )
                )
            }
        }
        return nil
    }

    private func tryAdmirFallback(_ raw: String, low: String) -> UniversalEntry? {
        for asuf in SqGrammarRules.admirEndings {
            let slen = asuf.count
            guard low.hasSuffix(asuf), low.count >= slen + 3 else { continue }
            var st = String(low.dropLast(slen))
            while st.hasSuffix("u") { st.removeLast() }
            for vEnd in ["j", "oj", "ej", ""] {
                guard let b = sqLex(SqGrammarRules.foldSq(st + vEnd)).first(where: { $0.pos == "verb" }) else {
                    continue
                }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: "verb",
                        shortGloss: String("\(b.shortGloss) (admir.)".prefix(18)),
                        senses: ["admirative (habitore) of \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards("sq:mood:admirative"), subpos: "ADMIR",
                        features: ["mood": "adm"],
                        meta: V2NotesConcepts(extraConcepts: ["sq:admirative_mood"])
                    )
                )
            }
        }
        return nil
    }
}
