import Foundation

/// Offline Maltese (`mt`) sun-letter `il-` assimilation, `ma … -x` circumfix negation, dual `-ejn`,
/// enclitic pronoun, and Semitic root analyzer backed by `vipi-grammar-db-2`.
final class MtGrammarAnalyzer: V2GrammarAnalyzing {
    private static let fallbackCards: [String: String] = [
        "noun": "mt:pos:noun", "propn": "mt:pos:noun", "adj": "mt:pos:adj",
        "adv": "mt:pos:adv", "verb": "mt:tense:PFV", "aux": "mt:tense:kien_aux",
        "pron": "mt:pron:core", "det": "mt:art:sun_il", "prep": "mt:prep:proclitic",
        "conj": "mt:conj:core", "conj_sub": "mt:conj:core", "part_neg": "mt:neg:ma_x",
        "num": "mt:pos:noun", "intj": "mt:pos:adv"
    ]
    private static let inalienablePoss: Set<String> = ["dari", "ommi", "missieri", "oħti"]
    private static let inalienableIStems: Set<String> = ["dar", "omm", "missier", "ħu", "oħt", "iben"]
    private static let impfStarts: Set<Unicode.Scalar> = Set("ntj".unicodeScalars)
    private static let asciiVowels: Set<Unicode.Scalar> = Set("aeiou".unicodeScalars)
    private static let encliticHostPos: Set<String> = ["verb", "noun", "prep"]
    private static let allEnclitics: [MtGrammarRules.EncliticPron] =
        MtGrammarRules.mtEncliticPronouns + [
            MtGrammarRules.EncliticPron(suffix: "i", gloss: "my", tag: "1sg.poss"),
            MtGrammarRules.EncliticPron(suffix: "h", gloss: "his / him", tag: "3sg.m")
        ]
    private static let romanceNounSufs = ["azzjoni", "azzjonijiet", "à", "ment"]
    private static let romanceAdjSufs = ["enti", "ali", "iku", "ika", "iċi"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func mtLex(_ norm: String) -> [GrammarLexRow] {
        let exact = helper.queryLexWave6(norm, closedFreqCap: 0)
        if !exact.isEmpty { return exact }
        let asc = MtGrammarRules.asciiFoldMt(norm)
        return asc != norm ? helper.queryLexWave6(asc, closedFreqCap: 0) : []
    }

    private func mtInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: MtGrammarRules.tokenRegexMt) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: MtGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: MtGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: MtGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "mt:pos:noun"))
            default:
                let wo = p2ord[pi] ?? 0
                let prevNorm = wo > 0 ? MtGrammarRules.foldMt(rawPieces[wIdxs[wo - 1]].raw) : ""
                tokens.append(resolveMtWordToken(piece, prevNorm: prevNorm, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawAsc = MtGrammarRules.asciiFoldMt(V2GrammarPackHelper.collapseWhitespace(text))
            .replacingOccurrences(of: "'", with: "")
        let tokAsc = wordIdxs.map {
            MtGrammarRules.asciiFoldMt(tokens[$0].raw).replacingOccurrences(of: "'", with: "")
        }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokAsc, rawJoined: rawAsc, rawSubstringMatch: true)
        let constructions = MtGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveMtWordToken(
        _ piece: V2RawPiece, prevNorm: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = MtGrammarRules.foldMt(piece.raw)
        let asc = MtGrammarRules.asciiFoldMt(piece.raw)
        let rm = helper.store.registerMarkers[norm] ?? helper.store.registerMarkers[asc]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let prim = analyzeWord(piece.raw, prevNorm: prevNorm) ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func buildMtEntry(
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
        let mappedPos: String
        if pos == "aux" {
            mappedPos = "verb"
        } else if pos == "part_neg" {
            mappedPos = "part"
        } else {
            mappedPos = pos
        }
        let effMeta = V2NotesConcepts(
            usageNotes: meta.usageNotes, extraNote: meta.extraNote, registerTag: meta.registerTag,
            conceptPos: meta.conceptPos ?? mappedPos, extraConcepts: meta.extraConcepts
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss,
                senses: senses, cards: cards, reading: "", subpos: subpos,
                morphemes: morphemes, features: features, paradigm: [:], meta: effMeta
            )
        )
    }

    private func enrichCardsMt(_ base: [UniversalCard], pos: String, root: String = "") -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        if !root.isEmpty && seen.insert("mt:morph:root_pattern").inserted,
            let card = helper.store.cards["mt:morph:root_pattern"]
        {
            out.append(card)
        }
        if !out.isEmpty { return out }
        let cid = Self.fallbackCards[pos] ?? "mt:pos:noun"
        if seen.insert(cid).inserted, let card = helper.store.cards[cid] {
            out.append(card)
        }
        return out
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let stdFirst = rm.stdEquiv.components(separatedBy: " / ").first ?? rm.stdEquiv
        return buildMtEntry(
            surface: raw, lemma: stdFirst, pos: "intj", shortGloss: String(rm.stdEquiv.prefix(18)),
            senses: [rm.note], cards: helper.cards("mt:pos:adv"), subpos: vLow,
            features: ["register": vLow], meta: V2NotesConcepts(extraNote: rm.note)
        )
    }

    private func analyzeWord(_ raw: String, prevNorm: String) -> UniversalEntry? {
        let norm = MtGrammarRules.foldMt(raw)
        if let e = analyzeProcliticOrSpecialMt(raw, norm: norm) { return e }
        if let e = analyzeMorphPrefixedMt(raw, norm: norm, prevNorm: prevNorm) { return e }
        if let e = analyzeLexOrInflMt(raw, norm: norm) { return e }
        if let e = peelEncliticMt(raw, norm: norm) { return e }
        let sc = Array(norm.unicodeScalars)
        if sc.count >= 4 && sc[0].value == 0x69
            && !Self.asciiVowels.contains(sc[1]) && !Self.asciiVowels.contains(sc[2])
        {
            if let sub = analyzeWord(V2GrammarPackHelper.scalarDropFirst(norm, 1), prevNorm: "") {
                return sub
            }
        }
        return analyzeFallbackMt(raw, norm: norm)
    }

    private func analyzeProcliticOrSpecialMt(_ raw: String, norm: String) -> UniversalEntry? {
        if let note = MtGrammarRules.mtDefArticles[norm] {
            let trimmed = norm.trimmingCharacters(in: CharacterSet(charactersIn: "-"))
            let cons = trimmed.unicodeScalars.last!
            let isSun = MtGrammarRules.mtSunLetters.contains(cons)
            var feats: [String: String] = ["def": "def"]
            if isSun { feats["sun_letter"] = String(cons) }
            return buildMtEntry(
                surface: raw, lemma: "il-", pos: "det", shortGloss: "the (\(norm))",
                senses: [note], cards: helper.cards("mt:art:sun_il"),
                subpos: isSun ? "sun art." : "def. art.", features: feats,
                meta: V2NotesConcepts(
                    extraNote: note, extraConcepts: ["mt:sun_letter_article_il", "core:definite"]
                )
            )
        }
        if V2GrammarPackHelper.scalarHasSuffix(norm, "-") && norm.unicodeScalars.count >= 3 {
            if let hit = analyzeFusedPrepArtMt(raw, norm: norm) { return hit }
        }
        if let sp = MtGrammarRules.mtAposProclitics[norm] {
            let exc = sp.pos == "part_neg" ? ["mt:circumfix_negation_ma_x"] : []
            return buildMtEntry(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss, senses: [sp.gloss],
                cards: helper.cards(sp.cardId), subpos: "proclitic", features: sp.features,
                meta: V2NotesConcepts(extraConcepts: exc)
            )
        }
        if let (lem, gl) = MtGrammarRules.mtDualNouns[norm] {
            let suf = V2GrammarPackHelper.scalarHasSuffix(norm, "ajn") ? "ajn" : "ejn"
            return buildMtEntry(
                surface: raw, lemma: lem, pos: "noun", shortGloss: String(gl.prefix(18)),
                senses: ["Semitic dual (-\(suf)) of \(lem): \(gl)"], cards: helper.cards("mt:num:DUAL"),
                subpos: "DUAL -\(suf)",
                morphemes: [
                    MorphemePiece(form: V2GrammarPackHelper.scalarDropLast(raw, 3), gloss: lem, role: "noun"),
                    MorphemePiece(form: "-\(suf)", gloss: "dual (two)", role: "suffix")
                ],
                features: ["num": "du"],
                meta: V2NotesConcepts(
                    extraNote: "Live Maltese grammatical dual (-\(suf)) on \(lem).",
                    extraConcepts: ["mt:dual_and_broken_plurals"]
                )
            )
        }
        if let sp = MtGrammarRules.mtNegPredicates[norm] {
            let unote = mtLex(sp.lemma).first?.usageNotes ?? ""
            return buildMtEntry(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: String(sp.gloss.prefix(18)),
                senses: ["circumfix-negated form of \(sp.lemma) (\(sp.gloss))"],
                cards: helper.cards("mt:neg:ma_x"), subpos: "neg. -x",
                morphemes: [
                    MorphemePiece(form: V2GrammarPackHelper.scalarDropLast(raw, 1), gloss: sp.lemma, role: sp.pos),
                    MorphemePiece(form: "-x", gloss: "neg. circumfix", role: "suffix")
                ],
                features: sp.features,
                meta: V2NotesConcepts(usageNotes: unote, extraConcepts: ["mt:circumfix_negation_ma_x"])
            )
        }
        if let sp = MtGrammarRules.closedExactMt[norm] {
            let cards = enrichCardsMt(helper.cardsForIds(sp.cardIds), pos: sp.pos, root: sp.features["root"] ?? "")
            let unote = mtLex(MtGrammarRules.foldMt(sp.lemma)).first?.usageNotes ?? ""
            return buildMtEntry(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss, senses: [sp.gloss],
                cards: cards, subpos: sp.features["tense"] ?? "", features: sp.features,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        }
        return nil
    }

    private func analyzeFusedPrepArtMt(_ raw: String, norm: String) -> UniversalEntry? {
        let sc = Array(norm.unicodeScalars)
        let cons = sc[sc.count - 2]
        let isSun =
            MtGrammarRules.mtSunLetters.contains(cons)
            && !V2GrammarPackHelper.scalarHasPrefix(norm, "fl-")
            && !V2GrammarPackHelper.scalarHasPrefix(norm, "bl-")
        var feats: [String: String] = ["def": "def"]
        if isSun { feats["sun_letter"] = String(cons) }
        if V2GrammarPackHelper.scalarHasPrefix(norm, "da") {
            return buildMtEntry(
                surface: raw, lemma: "dan", pos: "det", shortGloss: "this the (dal-)",
                senses: ["contracted demonstrative dan/din + \(cons)-"],
                cards: helper.cards("mt:pron:core", "mt:art:sun_il"), subpos: "dem.+art.",
                morphemes: [
                    MorphemePiece(form: "da-", gloss: "this", role: "det"),
                    MorphemePiece(form: "-\(cons)-", gloss: "the", role: "det")
                ],
                features: feats, meta: V2NotesConcepts(extraConcepts: ["mt:sun_letter_article_il"])
            )
        }
        guard
            let base = MtGrammarRules.mtFusedPrepBases.first(where: {
                V2GrammarPackHelper.scalarHasPrefix(norm, $0.prefix)
            })
        else { return nil }
        let noteTail = isSun ? " (assimilated to sun letter \(cons)!)" : "."
        return buildMtEntry(
            surface: raw, lemma: base.basePrep, pos: "prep", shortGloss: base.gloss,
            senses: ["fused preposition \(base.basePrep) + assimilated definite article (\(norm))"],
            cards: helper.cards("mt:prep:fused_art", "mt:art:sun_il"), subpos: "prep.+art.",
            morphemes: [
                MorphemePiece(
                    form: base.basePrep, gloss: V2GrammarPackHelper.beforeFirst(" ", in: base.gloss), role: "prep"),
                MorphemePiece(form: "-\(cons)-", gloss: "the", role: "det")
            ],
            features: feats,
            meta: V2NotesConcepts(
                extraNote: "Maltese fuses \(base.basePrep) + il- into \(raw)\(noteTail)",
                extraConcepts: ["mt:sun_letter_article_il"]
            )
        )
    }

    private func analyzeMorphPrefixedMt(_ raw: String, norm: String, prevNorm: String) -> UniversalEntry? {
        if Self.inalienablePoss.contains(norm) {
            let baseN = V2GrammarPackHelper.scalarDropLast(norm, 1)
            let bGl = mtLex(baseN).first?.shortGloss ?? baseN
            return buildMtEntry(
                surface: raw, lemma: baseN, pos: "noun", shortGloss: String("my \(bGl)".prefix(18)),
                senses: ["inalienable possessive: \(baseN) + -i (my \(bGl))"],
                cards: helper.cards("mt:clitic:enclitic_pron", "mt:pos:noun"), subpos: "+ -i (1sg.poss)",
                morphemes: [
                    MorphemePiece(form: V2GrammarPackHelper.scalarDropLast(raw, 1), gloss: bGl, role: "noun"),
                    MorphemePiece(form: "-i", gloss: "my", role: "pron")
                ],
                features: ["obj": "1sg.poss"],
                meta: V2NotesConcepts(extraConcepts: ["mt:suffixed_pronouns_lil"])
            )
        }
        if V2GrammarPackHelper.scalarHasSuffix(norm, "tu") && norm.unicodeScalars.count >= 5 && prevNorm != "intom" {
            if let hit = analyzeVerbTuEncliticMt(raw, norm: norm) { return hit }
        }
        let firstSc = norm.unicodeScalars.first
        if V2GrammarPackHelper.scalarHasSuffix(norm, "x") && norm.unicodeScalars.count >= 4
            && (prevNorm == "ma" || prevNorm == "m'" || firstSc.map { Self.impfStarts.contains($0) } == true)
        {
            if let hit = analyzeCircumfixNegMt(raw, norm: norm, prevNorm: prevNorm) { return hit }
        }
        return nil
    }

    private func analyzeVerbTuEncliticMt(_ raw: String, norm: String) -> UniversalEntry? {
        let v1s = V2GrammarPackHelper.scalarDropLast(norm, 1)
        let closedHit = MtGrammarRules.closedExactMt[v1s]
        let infl1s = mtInfl(v1s).filter { $0.pos == "verb" }
        guard closedHit != nil || !infl1s.isEmpty else { return nil }
        let lemV = closedHit?.lemma ?? infl1s[0].lemma
        let lr = mtLex(MtGrammarRules.foldMt(lemV)).first
        let bGl = lr?.shortGloss ?? lemV
        let rt = lr.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "root") } ?? ""
        var cids = ["mt:clitic:enclitic_pron", "mt:tense:PFV"]
        if !rt.isEmpty { cids.append("mt:morph:root_pattern") }
        var feats: [String: String] = ["tense": "pfv", "obj": "3sg.m"]
        if !rt.isEmpty { feats["root"] = rt }
        return buildMtEntry(
            surface: raw, lemma: lemV, pos: "verb", shortGloss: String("\(bGl) it (-u)".prefix(18)),
            senses: ["1sg/2sg perfective \(v1s) + -u (‘him/it’, or 2pl ‘you wrote’) of \(lemV)"],
            cards: helper.cardsForIds(cids), subpos: "pfv + -u (3sg.m obj)",
            morphemes: [
                MorphemePiece(form: V2GrammarPackHelper.scalarDropLast(raw, 1), gloss: "I/you \(bGl)", role: "verb"),
                MorphemePiece(form: "-u", gloss: "him / it", role: "pron")
            ],
            features: feats, meta: V2NotesConcepts(extraConcepts: ["mt:suffixed_pronouns_lil"])
        )
    }

    private func analyzeCircumfixNegMt(_ raw: String, norm: String, prevNorm: String) -> UniversalEntry? {
        let vbase = V2GrammarPackHelper.scalarDropLast(norm, 1)
        var cands = [vbase]
        if V2GrammarPackHelper.scalarHasSuffix(vbase, "orr") {
            cands.append(V2GrammarPackHelper.scalarDropLast(vbase, 3) + "ur")
        }
        if V2GrammarPackHelper.scalarHasSuffix(vbase, "ie") {
            cands.append(V2GrammarPackHelper.scalarDropLast(vbase, 2) + "a")
        }
        for vc in cands {
            guard MtGrammarRules.closedExactMt[vc] != nil || !mtLex(vc).isEmpty || !mtInfl(vc).isEmpty else {
                continue
            }
            guard let sub = analyzeWord(vc, prevNorm: ""), sub.pos == "verb" || sub.pos == "aux" else { continue }
            let isProhib = prevNorm != "ma" && prevNorm != "m'" && V2GrammarPackHelper.scalarHasPrefix(norm, "t")
            let negCids = isProhib ? ["mt:neg:ma_x", "mt:mood:IMP_PROHIB"] : ["mt:neg:ma_x"]
            let cards = helper.cardsForIds(negCids) + Array(sub.cards.prefix(1))
            var feats = sub.features
            feats["polarity"] = "neg"
            let label = isProhib ? "prohibitive -x" : "ma … -x circumfix negation"
            return buildMtEntry(
                surface: raw, lemma: sub.lemma, pos: sub.pos,
                shortGloss: String("not \(sub.shortGloss)".prefix(18)),
                senses: ["\(label) on \(vc) (\(sub.lemma))"], cards: cards,
                subpos: isProhib ? "prohib. -x" : "neg. -x",
                morphemes: [
                    MorphemePiece(
                        form: V2GrammarPackHelper.scalarDropLast(raw, 1), gloss: sub.shortGloss, role: sub.pos),
                    MorphemePiece(form: "-x", gloss: "neg. circumfix", role: "suffix")
                ],
                features: feats,
                meta: V2NotesConcepts(
                    extraNote: "Maltese circumfix negation closes the verb with -x!",
                    extraConcepts: ["mt:circumfix_negation_ma_x"]
                )
            )
        }
        return nil
    }

    private func analyzeLexOrInflMt(_ raw: String, norm: String) -> UniversalEntry? {
        let lex = mtLex(norm)
        let infl = mtInfl(norm)
        if let b = lex.first, MtGrammarRules.foldMt(b.lemma) == norm || infl.isEmpty {
            return buildDirectLexMt(raw, row: b)
        }
        guard let row = infl.first else { return nil }
        return buildInflMt(raw, norm: norm, row: row)
    }

    private func buildDirectLexMt(_ raw: String, row b: GrammarLexRow) -> UniversalEntry {
        let exD = GrammarTextHelpers.jsonDict(b.extraJson)
        let root = GrammarTextHelpers.jsonString(exD, key: "root")
        var fdict: [String: String] = root.isEmpty ? [:] : ["root": root]
        if GrammarTextHelpers.jsonString(exD, key: "num") == "pl" { fdict["num"] = "pl" }
        let brokenPl = (exD["broken_pl"] as? Bool) == true
        let baseCids = brokenPl ? ["mt:num:broken_pl"] : []
        let cards = enrichCardsMt(helper.cardsForIds(baseCids), pos: b.pos, root: root)
        let exc = root.isEmpty ? [] : ["mt:semitic_roots_romance_hybrid"]
        let extra = !b.usageNotes.isEmpty ? b.usageNotes : (root.isEmpty ? b.etymo : "Semitic root: \(root)")
        return buildMtEntry(
            surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
            senses: V2GrammarPackHelper.splitSenses(b.senses), cards: cards,
            subpos: root.isEmpty ? b.subpos : "root \(root)", features: fdict,
            meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: extra, extraConcepts: exc)
        )
    }

    private func buildInflMt(_ raw: String, norm: String, row: GrammarInflRow) -> UniversalEntry {
        let lr = mtLex(MtGrammarRules.foldMt(row.lemma))
        let b = lr.first(where: { $0.pos == row.pos }) ?? lr.first
        let root = b.map { V2GrammarPackHelper.extractJsonField($0.extraJson, key: "root") } ?? ""
        let ps = Set(row.features.split(separator: ";").map(String.init))
        var fdict: [String: String] = root.isEmpty ? [:] : ["root": root]
        var cids: [String] = []
        if row.pos == "verb" {
            let firstSc = norm.unicodeScalars.first
            if ps.contains("IPFV") || ps.contains("PRS") || firstSc.map({ Self.impfStarts.contains($0) }) == true {
                fdict["tense"] = "impf"
                cids.append("mt:tense:IMPF")
            } else if ps.contains("IMP") {
                fdict["mood"] = "imp"
                cids.append("mt:mood:IMP_PROHIB")
            } else {
                fdict["tense"] = "pfv"
                cids.append("mt:tense:PFV")
            }
        } else if ps.contains("PL") {
            fdict["num"] = "pl"
            cids.append("mt:num:broken_pl")
        }
        let cards = enrichCardsMt(helper.cardsForIds(cids), pos: row.pos, root: root)
        let short = b?.shortGloss ?? row.lemma
        let unote = b?.usageNotes ?? ""
        return buildMtEntry(
            surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short,
            senses: b.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [row.lemma],
            cards: cards, subpos: fdict["tense"] ?? fdict["num"] ?? "", features: fdict,
            meta: V2NotesConcepts(
                usageNotes: unote, extraNote: root.isEmpty ? unote : "Semitic root: \(root)"
            )
        )
    }

    private func peelEncliticMt(_ raw: String, norm: String) -> UniversalEntry? {
        for enc in Self.allEnclitics {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(norm, enc.suffix, minStemScalars: 2) else {
                continue
            }
            var cands = [st]
            if st == "tagħ" { cands.append("ta") }
            if st == "idej" { cands.append("id") }
            for sc in cands {
                if enc.suffix == "i" && !Self.inalienableIStems.contains(sc)
                    && !V2GrammarPackHelper.scalarHasSuffix(sc, "t")
                {
                    continue
                }
                guard MtGrammarRules.closedExactMt[sc] != nil || !mtLex(sc).isEmpty || !mtInfl(sc).isEmpty else {
                    continue
                }
                guard let sub = analyzeWord(sc, prevNorm: ""), Self.encliticHostPos.contains(sub.pos) else {
                    continue
                }
                let cards = helper.cards("mt:clitic:enclitic_pron") + Array(sub.cards.prefix(1))
                var feats = sub.features
                feats["obj"] = enc.tag
                return buildMtEntry(
                    surface: raw, lemma: sub.lemma, pos: sub.pos,
                    shortGloss: String("\(sub.shortGloss) (\(enc.gloss))".prefix(18)),
                    senses: ["\(sub.lemma) + enclitic pronoun -\(enc.suffix) (\(enc.gloss))"],
                    cards: cards, subpos: "+ -\(enc.suffix) (\(enc.tag))",
                    morphemes: [
                        MorphemePiece(
                            form: V2GrammarPackHelper.scalarDropLast(raw, enc.suffix.unicodeScalars.count),
                            gloss: sub.shortGloss, role: sub.pos
                        ),
                        MorphemePiece(form: "-\(enc.suffix)", gloss: enc.gloss, role: "pron")
                    ],
                    features: feats,
                    meta: V2NotesConcepts(extraConcepts: ["mt:suffixed_pronouns_lil", "core:clitic"])
                )
            }
        }
        return nil
    }

    private func analyzeFallbackMt(_ raw: String, norm: String) -> UniversalEntry? {
        if raw.first?.isUppercase == true {
            return buildMtEntry(
                surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                senses: ["proper noun (\(raw))"], cards: helper.cards("mt:pos:noun"), subpos: "name"
            )
        }
        if Self.romanceNounSufs.contains(where: { V2GrammarPackHelper.scalarHasSuffix(norm, $0) }) {
            return buildMtEntry(
                surface: raw, lemma: norm, pos: "noun", shortGloss: String(norm.prefix(18)),
                senses: ["Maltese Romance-origin noun (\(norm))"], cards: helper.cards("mt:pos:noun")
            )
        }
        if Self.romanceAdjSufs.contains(where: { V2GrammarPackHelper.scalarHasSuffix(norm, $0) }) {
            return buildMtEntry(
                surface: raw, lemma: norm, pos: "adj", shortGloss: String(norm.prefix(18)),
                senses: ["Maltese Romance-origin adjective (\(norm))"], cards: helper.cards("mt:pos:adj")
            )
        }
        if V2GrammarPackHelper.containsMatch(norm, regex: MtGrammarRules.lowerLetterRegex)
            && norm.unicodeScalars.count >= 2
        {
            return buildMtEntry(
                surface: raw, lemma: norm, pos: "noun", shortGloss: String(norm.prefix(18)),
                senses: ["Maltese term (\(norm))"], cards: helper.cards("mt:pos:noun")
            )
        }
        return nil
    }
}
