import Foundation

/// Offline Swahili (`sw`) Bantu noun-class (ngeli 1–18), agglutinative verb prefix/extension peeler,
/// and East African chat grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class SwGrammarAnalyzer: V2GrammarAnalyzing {
    private struct StemMatch: Sendable {
        let row: GrammarLexRow
        let morphemes: [MorphemePiece]
        let extraCardIds: [String]
    }

    private struct ObjStemMatch: Sendable {
        let row: GrammarLexRow
        let objMorphs: [MorphemePiece]
        let rootMorphs: [MorphemePiece]
        let extraCardIds: [String]
    }

    private static let validFinalVowels: Set<Character> = Set("aeiu")
    private static let negPresFvs: Set<Character> = Set("iue")

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func swLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave5(norm)
    }

    private func swInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 14)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: SwGrammarRules.tokenRegexSw) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: SwGrammarRules.punctRegex) {
                kind = "punct"
            } else if v.first?.isNumber == true && !v.contains(where: \.isLetter) {
                kind = "num_tok"
            } else if v.contains(where: \.isLetter) {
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
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "sw:pos:adj_num_dem"))
            default:
                let rm = helper.store.registerMarkers[SwGrammarRules.foldSw(piece.raw)]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prevWTok = tokens.last(where: { $0.kind == "word" && $0.primary != nil })
                let prevWn = prevWTok.map { SwGrammarRules.foldSw($0.raw) } ?? ""
                let prevHasPass =
                    prevWTok?.primary?.morphemes.contains(where: { $0.gloss.contains("passive") }) == true
                let prevPass = prevHasPass || prevWn.hasSuffix("wa")
                let prim = analyzeWord(piece.raw, prevNorm: prevWn, prevIsPassive: prevPass)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let folded = SwGrammarRules.foldSw(text)
        let phrases = helper.store.phrases.compactMap { rule -> UniversalPhrase? in
            guard !rule.patternNorm.isEmpty && folded.contains(rule.patternNorm) else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId, displayForm: rule.displayForm,
                meaning: rule.meaning, explanation: rule.explanation
            )
        }
        let wToks = tokens.filter { $0.kind == "word" && $0.primary != nil }
        let regStatus = regFlags.isEmpty ? "standard" : "chat_slang_detected"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: SwGrammarRules.detectConstructions(wToks), tokens: tokens
        )
    }

    private func enrichCards(_ cards: [UniversalCard], norm: String, pos: String) -> [UniversalCard] {
        if !cards.isEmpty { return cards }
        if pos == "noun" {
            let (_, ncid) = SwGrammarRules.inferSwNounClass(norm)
            if let card = helper.store.cards[ncid] { return [card] }
        }
        let cid = SwGrammarRules.posFallbackCards[pos] ?? "sw:nc:9_10"
        if let card = helper.store.cards[cid] { return [card] }
        if let first = helper.store.cards.values.first { return [first] }
        return []
    }

    private func prim(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: [String],
        cardIds: [String],
        subpos: String = "",
        morphemes: [MorphemePiece]? = nil,
        features: [String: String] = [:],
        meta: V2NotesConcepts = V2NotesConcepts()
    ) -> UniversalEntry {
        let filtered = Array(senses.filter { !$0.isEmpty }.prefix(3))
        let cleanSenses = filtered.isEmpty ? [shortGloss] : filtered
        let cards = enrichCards(helper.cardsForIds(cardIds), norm: SwGrammarRules.foldSw(surface), pos: pos)
        let paradigm = pos == "verb" ? ["stem": lemma, "inf": "ku\(lemma)"] : [:]
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss, senses: cleanSenses,
                cards: cards, reading: "", subpos: subpos, morphemes: morphemes,
                features: features, paradigm: paradigm,
                meta: V2NotesConcepts(
                    usageNotes: meta.usageNotes,
                    extraNote: meta.extraNote.isEmpty ? meta.usageNotes : meta.extraNote,
                    registerTag: meta.registerTag, conceptPos: meta.conceptPos,
                    extraConcepts: meta.extraConcepts
                )
            )
        )
    }

    private func verbPrim(
        _ raw: String, row: GrammarLexRow, cardIds: [String], subpos: String,
        morphs: [MorphemePiece], features: [String: String], lemma: String? = nil,
        meta: V2NotesConcepts = V2NotesConcepts(extraConcepts: ["sw:verb_prefix_template"])
    ) -> UniversalEntry {
        prim(
            surface: raw, lemma: lemma ?? row.lemma, pos: "verb", shortGloss: row.shortGloss,
            senses: V2GrammarPackHelper.splitSenses(row.senses), cardIds: cardIds,
            subpos: subpos, morphemes: morphs, features: features, meta: meta
        )
    }

    private func finalVowelGloss(fv: Character, isNegPres: Bool, isSubj: Bool, hasASuffix: Bool) -> String {
        if isNegPres && fv == "i" && hasASuffix { return "neg pres. (-i)" }
        if isSubj && fv == "e" { return "subjunctive (-e)" }
        return "final vowel"
    }

    private func matchVerbStemSw(
        _ tail: String, isNegPres: Bool = false, isSubj: Bool = false
    ) -> StemMatch? {
        guard !tail.isEmpty else { return nil }
        if let mono = matchMonosyllabicStemSw(tail, isNegPres: isNegPres, isSubj: isSubj) { return mono }
        guard tail.count >= 2, let fv = tail.last, Self.validFinalVowels.contains(fv) else { return nil }
        let fvStr = String(fv)
        let citeCands: [String]
        if fv == "e" || fv == "i" {
            let withA = String(tail.dropLast()) + "a"
            citeCands = (isNegPres || isSubj) ? [withA, tail] : [tail, withA]
        } else {
            citeCands = [tail]
        }
        let subjCards = (isSubj && fv == "e") ? ["sw:v:subj_imp"] : []

        for cc in citeCands {
            guard let b = swLex(cc).first(where: { $0.pos == "verb" }) else { continue }
            let fvGl = finalVowelGloss(fv: fv, isNegPres: isNegPres, isSubj: isSubj, hasASuffix: cc.hasSuffix("a"))
            if let ext = splitExtensionsSw(cc, fv: fvStr, fvGl: fvGl) {
                let chosen = b.freqRank <= 8_000 ? b : ext.row
                return StemMatch(row: chosen, morphemes: ext.morphemes, extraCardIds: ext.extraCardIds + subjCards)
            }
            let rootPart = tail.count > 2 ? String(tail.dropLast()) : tail
            let morphs =
                cc.hasSuffix("a")
                ? [
                    MorphemePiece(form: rootPart, gloss: b.shortGloss, role: "root"),
                    MorphemePiece(form: fvStr, gloss: fvGl, role: "fv")
                ] : [MorphemePiece(form: tail, gloss: b.shortGloss, role: "root")]
            return StemMatch(row: b, morphemes: morphs, extraCardIds: subjCards)
        }
        for cc in citeCands where cc.hasSuffix("a") {
            let fvGl = finalVowelGloss(fv: fv, isNegPres: isNegPres, isSubj: isSubj, hasASuffix: true)
            if let ext = splitExtensionsSw(cc, fv: fvStr, fvGl: fvGl) {
                return StemMatch(row: ext.row, morphemes: ext.morphemes, extraCardIds: ext.extraCardIds + subjCards)
            }
        }
        return nil
    }

    private func matchMonosyllabicStemSw(_ tail: String, isNegPres: Bool, isSubj: Bool) -> StemMatch? {
        guard let fv = tail.last else { return nil }
        let altRoot = tail.count >= 2 ? (String(tail.dropLast()) + "a") : ""
        let isMono =
            SwGrammarRules.monosyllabicRoots[tail] != nil
            || (tail.count >= 2 && SwGrammarRules.monosyllabicRoots[altRoot] != nil && (fv == "e" || fv == "i"))
        guard isMono else { return nil }
        let mroot = SwGrammarRules.monosyllabicRoots[tail] != nil ? tail : altRoot
        let directLr = swLex(mroot).filter { $0.pos == "verb" }
        let lr = directLr.isEmpty ? swLex("ku" + mroot).filter { $0.pos == "verb" } : directLr
        let gl = SwGrammarRules.monosyllabicRoots[mroot] ?? ""
        let row =
            lr.first
            ?? GrammarLexRow(
                surf: mroot, reading: "", pos: "verb", subpos: "", lemma: mroot, shortGloss: gl,
                senses: gl, etymo: "", example: "", register: "", extraJson: "", freqRank: 100
            )
        let rStem = mroot.count > 1 ? String(mroot.dropLast()) : mroot
        let fvGl =
            (isNegPres && fv == "i")
            ? "neg pres. (-i)" : ((isSubj || fv == "e") ? "subjunctive (-e)" : "final vowel")
        let morphs = [
            MorphemePiece(form: rStem, gloss: row.shortGloss, role: "root"),
            MorphemePiece(form: String(fv), gloss: fvGl, role: "fv")
        ]
        return StemMatch(row: row, morphemes: morphs, extraCardIds: fv == "e" ? ["sw:v:subj_imp"] : [])
    }

    private func splitExtensionsSw(_ citeA: String, fv: String, fvGl: String) -> StemMatch? {
        for rule in SwGrammarRules.extRules {
            guard citeA.hasSuffix(rule.suffix), citeA.count - rule.suffix.count >= 2 else { continue }
            let rootC = String(citeA.dropLast(rule.suffix.count))
            guard let b = swLex(rootC + rule.restoreA).first(where: { $0.pos == "verb" }) else { continue }
            let morphs = [
                MorphemePiece(form: rootC, gloss: b.shortGloss, role: "root"),
                MorphemePiece(form: String(rule.suffix.dropLast()), gloss: rule.gloss, role: "ext"),
                MorphemePiece(form: fv, gloss: fvGl, role: "fv")
            ]
            return StemMatch(row: b, morphemes: morphs, extraCardIds: ["sw:v:ext"])
        }
        return nil
    }

    private func tryObjAndStemSw(_ rem: String, isNegPres: Bool, isSubj: Bool) -> ObjStemMatch? {
        if let m0 = matchVerbStemSw(rem, isNegPres: isNegPres, isSubj: isSubj) {
            return ObjStemMatch(row: m0.row, objMorphs: [], rootMorphs: m0.morphemes, extraCardIds: m0.extraCardIds)
        }
        for (opfx, ogl) in SwGrammarRules.objPrefix {
            guard rem.hasPrefix(opfx), rem.count > opfx.count + 1 else { continue }
            if let m1 = matchVerbStemSw(String(rem.dropFirst(opfx.count)), isNegPres: isNegPres, isSubj: isSubj) {
                return ObjStemMatch(
                    row: m1.row, objMorphs: [MorphemePiece(form: opfx, gloss: ogl, role: "obj")],
                    rootMorphs: m1.morphemes, extraCardIds: m1.extraCardIds
                )
            }
        }
        return nil
    }

    private func peelBantuVerbSw(_ raw: String, norm: String) -> UniversalEntry? {
        var work = norm
        var tailMorphs: [MorphemePiece] = []
        if work.hasSuffix("je") && work.count >= 6 {
            work = String(work.dropLast(2))
            tailMorphs.append(MorphemePiece(form: "je", gloss: "how?", role: "clitic"))
        }
        return peelKuAndHuSw(raw, work: work, tailMorphs: tailMorphs)
            ?? peelNegVerbSw(raw, work: work, tailMorphs: tailMorphs)
            ?? peelSpokenNaSw(raw, work: work, tailMorphs: tailMorphs)
            ?? peelAffVerbSw(raw, work: work, tailMorphs: tailMorphs)
            ?? peelObjImperativeSw(raw, work: work, tailMorphs: tailMorphs)
    }

    private func peelKuAndHuSw(
        _ raw: String, work: String, tailMorphs: [MorphemePiece]
    ) -> UniversalEntry? {
        if work.hasPrefix("ku") && work.count >= 4 {
            let afterKu = String(work.dropFirst(2))
            if let m = matchVerbStemSw(afterKu) {
                let morphs =
                    [MorphemePiece(form: "ku", gloss: "inf. (cl.15)", role: "prefix")] + m.morphemes + tailMorphs
                return verbPrim(
                    raw, row: m.row, cardIds: ["sw:nc:15_18_loc"] + m.extraCardIds,
                    subpos: "infinitive (ku-)", morphs: morphs, features: ["form": "inf"],
                    meta: V2NotesConcepts(
                        usageNotes: m.row.usageNotes, extraNote: "ku- + \(m.row.lemma)",
                        extraConcepts: ["sw:verb_prefix_template"]
                    )
                )
            }
            for (opfx, ogl) in SwGrammarRules.objPrefix {
                guard afterKu.hasPrefix(opfx), afterKu.count - opfx.count >= 2 else { continue }
                guard let m = matchVerbStemSw(String(afterKu.dropFirst(opfx.count))) else { continue }
                let morphs =
                    [
                        MorphemePiece(form: "ku", gloss: "inf.", role: "prefix"),
                        MorphemePiece(form: opfx, gloss: ogl, role: "obj")
                    ] + m.morphemes + tailMorphs
                return verbPrim(
                    raw, row: m.row, cardIds: ["sw:nc:15_18_loc", "sw:v:obj_rel"] + m.extraCardIds,
                    subpos: "inf. + obj.", morphs: morphs, features: ["form": "inf"]
                )
            }
        }
        if work.hasPrefix("hu") && work.count >= 5 {
            let rest = String(work.dropFirst(2))
            if rest.hasSuffix("a"), let m = matchVerbStemSw(rest) {
                let morphs = [MorphemePiece(form: "hu", gloss: "habitual", role: "tense")] + m.morphemes + tailMorphs
                return verbPrim(
                    raw, row: m.row, cardIds: ["sw:v:tense_aff"] + m.extraCardIds,
                    subpos: "habitual (hu-)", morphs: morphs, features: ["aspect": "hab"]
                )
            }
        }
        return nil
    }

    private func peelNegVerbSw(
        _ raw: String, work: String, tailMorphs: [MorphemePiece]
    ) -> UniversalEntry? {
        for sn in SwGrammarRules.subjNeg {
            guard work.hasPrefix(sn.prefix), work.count > sn.prefix.count + 1 else { continue }
            let rem1 = String(work.dropFirst(sn.prefix.count))
            for tn in SwGrammarRules.tenseNeg {
                guard rem1.hasPrefix(tn.prefix), rem1.count > tn.prefix.count else { continue }
                var rem2 = String(rem1.dropFirst(tn.prefix.count))
                if (tn.code == "not_yet" || tn.code == "fut_neg"), rem2.hasPrefix("ku"),
                    SwGrammarRules.monosyllabicRoots[String(rem2.dropFirst(2))] != nil
                {
                    rem2 = String(rem2.dropFirst(2))
                }
                guard let hit = tryObjAndStemSw(rem2, isNegPres: false, isSubj: false) else { continue }
                let morphs =
                    [
                        MorphemePiece(form: sn.prefix, gloss: sn.gloss, role: "subj_neg"),
                        MorphemePiece(form: tn.prefix, gloss: tn.gloss, role: "tense")
                    ] + hit.objMorphs + hit.rootMorphs + tailMorphs
                let cids = [tn.cardId] + (hit.objMorphs.isEmpty ? [] : ["sw:v:obj_rel"]) + hit.extraCardIds
                return verbPrim(
                    raw, row: hit.row, cardIds: cids, subpos: "\(sn.code) \(tn.code)", morphs: morphs,
                    features: ["subj": sn.code, "tense": tn.code, "neg": "yes"],
                    meta: V2NotesConcepts(
                        usageNotes: hit.row.usageNotes,
                        extraNote: morphs.map(\.form).joined(separator: " - "),
                        extraConcepts: ["sw:negation_tenses", "sw:verb_prefix_template"]
                    )
                )
            }
            if let lastCh = rem1.last, Self.negPresFvs.contains(lastCh),
                let hit = tryObjAndStemSw(rem1, isNegPres: true, isSubj: false)
            {
                let morphs =
                    [MorphemePiece(form: sn.prefix, gloss: sn.gloss, role: "subj_neg")]
                    + hit.objMorphs + hit.rootMorphs + tailMorphs
                let cids = ["sw:v:neg"] + (hit.objMorphs.isEmpty ? [] : ["sw:v:obj_rel"]) + hit.extraCardIds
                return verbPrim(
                    raw, row: hit.row, cardIds: cids, subpos: "\(sn.code) neg pres.", morphs: morphs,
                    features: ["subj": sn.code, "tense": "pres", "neg": "yes"],
                    meta: V2NotesConcepts(
                        usageNotes: hit.row.usageNotes,
                        extraNote: morphs.map(\.form).joined(separator: " - "),
                        extraConcepts: ["sw:negation_tenses", "sw:verb_prefix_template"]
                    )
                )
            }
        }
        return nil
    }

    private func peelSpokenNaSw(
        _ raw: String, work: String, tailMorphs: [MorphemePiece]
    ) -> UniversalEntry? {
        guard work.hasPrefix("na"), work.count >= 5, work.hasSuffix("a") else { return nil }
        var remNa = String(work.dropFirst(2))
        if remNa.hasPrefix("ku"), SwGrammarRules.monosyllabicRoots[String(remNa.dropFirst(2))] != nil {
            remNa = String(remNa.dropFirst(2))
        }
        guard let hit = tryObjAndStemSw(remNa, isNegPres: false, isSubj: false) else { return nil }
        let morphs =
            [MorphemePiece(form: "na", gloss: "I + pres. (= nina-)", role: "subj+tense")]
            + hit.objMorphs + hit.rootMorphs + tailMorphs
        let cids = ["sw:v:tense_aff"] + (hit.objMorphs.isEmpty ? [] : ["sw:v:obj_rel"]) + hit.extraCardIds
        return verbPrim(
            raw, row: hit.row, cardIds: cids, subpos: "1sg pres. (spoken na-)",
            morphs: morphs, features: ["subj": "1sg", "tense": "pres"]
        )
    }

    private func peelAffVerbSw(
        _ raw: String, work: String, tailMorphs: [MorphemePiece]
    ) -> UniversalEntry? {
        for sa in SwGrammarRules.subjAff {
            guard work.hasPrefix(sa.prefix), work.count > sa.prefix.count + 1 else { continue }
            let rem1 = String(work.dropFirst(sa.prefix.count))
            if let hit = peelAffTenseSw(raw, sa: sa, rem1: rem1, tailMorphs: tailMorphs) { return hit }
            if let hit = peelSubjunctiveSw(raw, sa: sa, rem1: rem1, tailMorphs: tailMorphs) { return hit }
        }
        return nil
    }

    private func peelAffTenseSw(
        _ raw: String, sa: SwGrammarRules.SubjRule, rem1: String, tailMorphs: [MorphemePiece]
    ) -> UniversalEntry? {
        for ta in SwGrammarRules.tenseAff {
            guard rem1.hasPrefix(ta.prefix), rem1.count > ta.prefix.count else { continue }
            var rem2 = String(rem1.dropFirst(ta.prefix.count))
            var relM: [MorphemePiece] = []
            for (rpfx, rgl) in SwGrammarRules.relInfix {
                guard rem2.hasPrefix(rpfx), rem2.count > rpfx.count + 1 else { continue }
                var cand = String(rem2.dropFirst(rpfx.count))
                if cand.hasPrefix("ku"), SwGrammarRules.monosyllabicRoots[String(cand.dropFirst(2))] != nil {
                    cand = String(cand.dropFirst(2))
                }
                if tryObjAndStemSw(cand, isNegPres: false, isSubj: false) != nil {
                    relM = [MorphemePiece(form: rpfx, gloss: rgl, role: "rel")]
                    rem2 = String(rem2.dropFirst(rpfx.count))
                    break
                }
            }
            var monoKuM: [MorphemePiece] = []
            if SwGrammarRules.monoKuTenses.contains(ta.code), rem2.hasPrefix("ku"),
                SwGrammarRules.monosyllabicRoots[String(rem2.dropFirst(2))] != nil
            {
                monoKuM = [MorphemePiece(form: "ku", gloss: "stem support", role: "inf_link")]
                rem2 = String(rem2.dropFirst(2))
            }
            guard let hit = tryObjAndStemSw(rem2, isNegPres: false, isSubj: false) else { continue }
            let lemOut = (hit.row.lemma == "wa" && !monoKuM.isEmpty) ? "kuwa" : hit.row.lemma
            let morphs =
                [
                    MorphemePiece(form: sa.prefix, gloss: sa.gloss, role: "subj"),
                    MorphemePiece(form: ta.prefix, gloss: ta.gloss, role: "tense")
                ] + relM + monoKuM + hit.objMorphs + hit.rootMorphs + tailMorphs
            let cids =
                [ta.cardId] + (!relM.isEmpty || !hit.objMorphs.isEmpty ? ["sw:v:obj_rel"] : []) + hit.extraCardIds
            var feats = ["subj": sa.code, "tense": ta.code]
            if !relM.isEmpty { feats["rel"] = "yes" }
            let extraC =
                hit.extraCardIds.contains("sw:v:ext")
                ? ["sw:verb_prefix_template", "sw:verb_extensions"] : ["sw:verb_prefix_template"]
            return verbPrim(
                raw, row: hit.row, cardIds: cids, subpos: "\(sa.code) \(ta.code)",
                morphs: morphs, features: feats, lemma: lemOut,
                meta: V2NotesConcepts(
                    usageNotes: hit.row.usageNotes,
                    extraNote: morphs.map(\.form).joined(separator: " - "),
                    extraConcepts: extraC
                )
            )
        }
        return nil
    }

    private func peelSubjunctiveSw(
        _ raw: String, sa: SwGrammarRules.SubjRule, rem1: String, tailMorphs: [MorphemePiece]
    ) -> UniversalEntry? {
        if rem1.hasPrefix("si") && rem1.count >= 4 {
            var remSi = String(rem1.dropFirst(2))
            var relSi: [MorphemePiece] = []
            if remSi.hasPrefix("po") && remSi.count >= 4 {
                relSi = [MorphemePiece(form: "po", gloss: "when/where", role: "rel")]
                remSi = String(remSi.dropFirst(2))
                if remSi.hasPrefix("ku"), SwGrammarRules.monosyllabicRoots[String(remSi.dropFirst(2))] != nil {
                    remSi = String(remSi.dropFirst(2))
                }
            }
            if let hit = tryObjAndStemSw(remSi, isNegPres: false, isSubj: true) {
                let morphs =
                    [
                        MorphemePiece(form: sa.prefix, gloss: sa.gloss, role: "subj"),
                        MorphemePiece(form: "si", gloss: "neg subjunctive", role: "neg")
                    ] + relSi + hit.objMorphs + hit.rootMorphs + tailMorphs
                let cids =
                    ["sw:v:subj_imp", "sw:v:neg"] + (hit.objMorphs.isEmpty ? [] : ["sw:v:obj_rel"]) + hit.extraCardIds
                return verbPrim(
                    raw, row: hit.row, cardIds: cids, subpos: "\(sa.code) neg subj.", morphs: morphs,
                    features: ["subj": sa.code, "mood": "subj", "neg": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: morphs.map(\.form).joined(separator: " - "),
                        extraConcepts: ["sw:negation_tenses", "sw:verb_prefix_template"]
                    )
                )
            }
        }
        if let lastCh = rem1.last, Self.negPresFvs.contains(lastCh),
            let hit = tryObjAndStemSw(rem1, isNegPres: false, isSubj: true),
            rem1.hasSuffix("e") || SwGrammarRules.coreSubjPrefixes.contains(sa.prefix),
            rem1.hasSuffix("e") || !hit.objMorphs.isEmpty
        {
            let morphs =
                [MorphemePiece(form: sa.prefix, gloss: sa.gloss, role: "subj")]
                + hit.objMorphs + hit.rootMorphs + tailMorphs
            let cids = ["sw:v:subj_imp"] + (hit.objMorphs.isEmpty ? [] : ["sw:v:obj_rel"]) + hit.extraCardIds
            return verbPrim(
                raw, row: hit.row, cardIds: cids, subpos: "\(sa.code) subjunctive", morphs: morphs,
                features: ["subj": sa.code, "mood": "subj"],
                meta: V2NotesConcepts(
                    extraNote: morphs.map(\.form).joined(separator: " - "),
                    extraConcepts: ["sw:verb_prefix_template"]
                )
            )
        }
        return nil
    }

    private func peelObjImperativeSw(
        _ raw: String, work: String, tailMorphs: [MorphemePiece]
    ) -> UniversalEntry? {
        guard work.hasSuffix("e") else { return nil }
        for (opfx, ogl) in SwGrammarRules.objPrefix {
            guard work.hasPrefix(opfx), work.count > opfx.count + 1 else { continue }
            guard let m = matchVerbStemSw(String(work.dropFirst(opfx.count)), isSubj: true) else { continue }
            let morphs = [MorphemePiece(form: opfx, gloss: ogl, role: "obj")] + m.morphemes + tailMorphs
            return verbPrim(
                raw, row: m.row, cardIds: ["sw:v:subj_imp", "sw:v:obj_rel"] + m.extraCardIds,
                subpos: "polite imp. (-e)", morphs: morphs, features: ["mood": "subj_imp"],
                meta: V2NotesConcepts(
                    extraNote: morphs.map(\.form).joined(separator: " - "),
                    extraConcepts: ["sw:verb_prefix_template"]
                )
            )
        }
        return nil
    }

    private func analyzeWord(
        _ raw: String, prevNorm: String = "", prevIsPassive: Bool = false
    ) -> UniversalEntry? {
        let norm = SwGrammarRules.foldSw(raw)
        if let st = SwGrammarRules.matchStaticWord(norm, prevNorm: prevNorm, prevIsPassive: prevIsPassive) {
            var un = ""
            for key in st.usageLookupKeys {
                let candidate = helper.firstUsageNote(swLex(key))
                if !candidate.isEmpty {
                    un = candidate
                    break
                }
            }
            return prim(
                surface: raw, lemma: st.lemma, pos: st.pos, shortGloss: st.shortGloss,
                senses: st.senses, cardIds: st.cardIds, subpos: st.subpos, morphemes: st.morphemes,
                features: st.features,
                meta: V2NotesConcepts(usageNotes: un, extraConcepts: st.extraConcepts)
            )
        }
        let vhit = peelBantuVerbSw(raw, norm: norm)
        if let b = swLex(norm).first, vhit == nil || SwGrammarRules.lexPreferredPos.contains(b.pos) {
            if !(norm.hasPrefix("ku") && vhit != nil && b.pos == "verb" && norm != b.lemma) {
                return prim(
                    surface: raw, lemma: SwGrammarRules.stripLeadingHyphens(b.lemma), pos: b.pos,
                    shortGloss: b.shortGloss, senses: V2GrammarPackHelper.splitSenses(b.senses),
                    cardIds: [], subpos: b.subpos,
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes, extraNote: b.preferredNote,
                        extraConcepts: b.pos == "noun" ? ["sw:noun_classes"] : []
                    )
                )
            }
        }
        return vhit ?? peelLocativeConcordAndFallbackSw(raw, norm: norm)
    }

    private func peelLocativeConcordAndFallbackSw(_ raw: String, norm: String) -> UniversalEntry? {
        if norm.hasSuffix("ni") && norm.count >= 5 {
            let nBase = String(norm.dropLast(2))
            if let b = swLex(nBase).first(where: { $0.pos == "noun" }) {
                return prim(
                    surface: raw, lemma: b.lemma, pos: "noun",
                    shortGloss: String("at/in \(b.shortGloss)".prefix(22)),
                    senses: ["locative (-ni) of \(b.lemma) (\(b.shortGloss))"],
                    cardIds: ["sw:nc:15_18_loc"], subpos: "locative (-ni)",
                    morphemes: [
                        MorphemePiece(form: nBase, gloss: b.shortGloss, role: "noun"),
                        MorphemePiece(form: "ni", gloss: "in/at/to (loc.)", role: "loc")
                    ],
                    features: ["case": "loc", "cl": "16/17/18"],
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes,
                        extraNote: "\(b.lemma) + locative -ni (shifts agreement to Classes 16–18 pa-/ku-/mu-!).",
                        extraConcepts: ["sw:locative_ni_associative", "sw:noun_classes"]
                    )
                )
            }
        }
        for rule in SwGrammarRules.adjPrefixes {
            guard norm.hasPrefix(rule.prefix), norm.count > rule.prefix.count + 1 else { continue }
            let astem = String(norm.dropFirst(rule.prefix.count))
            guard let b = swLex(astem).first(where: { $0.pos == "adj" || $0.pos == "num" }) else { continue }
            return prim(
                surface: raw, lemma: SwGrammarRules.stripLeadingHyphens(b.lemma),
                pos: norm == "vizuri" ? "adv" : b.pos,
                shortGloss: norm == "vizuri" ? "well / nicely" : b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses),
                cardIds: ["sw:pos:adj_num_dem", rule.cardId], subpos: "concord \(rule.prefix)-",
                morphemes: [
                    MorphemePiece(form: rule.prefix, gloss: rule.gloss, role: "concord"),
                    MorphemePiece(form: astem, gloss: b.shortGloss, role: b.pos)
                ],
                meta: V2NotesConcepts(extraConcepts: ["sw:noun_classes"])
            )
        }
        for rule in SwGrammarRules.pluralNounRules {
            guard norm.hasPrefix(rule.plPrefix), norm.count > rule.plPrefix.count + 1 else { continue }
            let rootN = String(norm.dropFirst(rule.plPrefix.count))
            for sp in rule.sgPrefixes {
                guard let b = swLex(sp + rootN).first(where: { $0.pos == "noun" }) else { continue }
                return prim(
                    surface: raw, lemma: b.lemma, pos: "noun",
                    shortGloss: String("\(b.shortGloss) (pl.)".prefix(22)),
                    senses: V2GrammarPackHelper.splitSenses(b.senses), cardIds: [rule.cardId],
                    subpos: rule.classLabel,
                    morphemes: [
                        MorphemePiece(form: rule.plPrefix, gloss: rule.classLabel, role: "class"),
                        MorphemePiece(form: rootN, gloss: b.shortGloss, role: "noun")
                    ],
                    features: ["num": "pl"], meta: V2NotesConcepts(extraConcepts: ["sw:noun_classes"])
                )
            }
        }
        if let inf = swInfl(norm).first {
            let cleanL = SwGrammarRules.stripLeadingHyphens(inf.lemma)
            let base = swLex(SwGrammarRules.foldSw(cleanL)).first
            return prim(
                surface: raw, lemma: cleanL, pos: inf.pos,
                shortGloss: base?.shortGloss ?? cleanL,
                senses: base.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? [cleanL],
                cardIds: inf.pos == "verb" ? ["sw:v:tense_aff"] : []
            )
        }
        if raw.contains(where: \.isNumber) {
            return prim(
                surface: raw, lemma: raw, pos: "num", shortGloss: raw,
                senses: ["number \(raw)"], cardIds: ["sw:pos:adj_num_dem"], subpos: "digits"
            )
        }
        if raw.first?.isUppercase == true {
            return prim(
                surface: raw, lemma: raw, pos: "propn", shortGloss: raw,
                senses: ["proper noun (\(raw))"], cardIds: ["sw:nc:1_2"], subpos: "name"
            )
        }
        return nil
    }
}
