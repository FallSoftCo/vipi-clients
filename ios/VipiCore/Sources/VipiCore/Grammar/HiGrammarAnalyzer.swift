import Foundation

/// Offline Hindi (`hi`, Devanagari + IAST) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class HiGrammarAnalyzer: V2GrammarAnalyzing {
    private struct HiWordCtx {
        let raw: String
        let norm: String
        let prevN: String
        let nextN: String
        let romAuto: String
        let isSentStart: Bool
        let hasNeBefore: Bool
    }

    private struct HiNomTrial {
        let cand: String
        let suf: String
        let label: String
        let feats: [String: String]
        let cardId: String
    }

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func hiLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexRtlOrIndic(norm, includeDet: true)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = tokenizeHindi(text)
        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        resolveHindiPieces(rawPieces: rawPieces, tokens: &tokens, regFlags: &regFlags)

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { HiGrammarRules.foldHi(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined)
        var constructions = HiGrammarSyntax.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = finalizeHindiRegister(
            tokens: tokens, wordIdxs: wordIdxs, regFlags: regFlags, constructions: &constructions
        )
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func tokenizeHindi(_ text: String) -> [V2RawPiece] {
        helper.scanStandardChunks(text, chunkRegex: HiGrammarRules.tokenRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: HiGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: HiGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: HiGrammarRules.hiCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }
    }

    private func resolveHindiPieces(
        rawPieces: [V2RawPiece],
        tokens: inout [UniversalToken],
        regFlags: inout [UniversalRegisterFlag]
    ) {
        let wIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var pieceToOrd: [Int: Int] = [:]
        for (ord, pi) in wIdxs.enumerated() { pieceToOrd[pi] = ord }
        var clauseHasNe = false

        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                if piece.kind == "punct" && HiGrammarRules.clauseResetPunctsHi.contains(piece.raw) {
                    clauseHasNe = false
                }
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw,
                        startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                let ascii = HiGrammarRules.translateDevanagariDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "hi:pos:propn_num", includeReading: true)
                )
            default:
                let ord = pieceToOrd[pi] ?? 0
                let prevW = ord > 0 ? rawPieces[wIdxs[ord - 1]].raw : ""
                let nextW = ord + 1 < wIdxs.count ? rawPieces[wIdxs[ord + 1]].raw : ""
                let sentStart = helper.isSentenceStart(tokens, endPuncts: HiGrammarRules.sentEndPunctsHi)
                let norm = HiGrammarRules.foldHi(piece.raw)
                if norm == "ने" || HiGrammarRules.fusedPronHi[norm]?.postpDisp == "ने" {
                    clauseHasNe = true
                }
                let ctx = HiWordCtx(
                    raw: piece.raw, norm: norm,
                    prevN: HiGrammarRules.foldHi(prevW), nextN: HiGrammarRules.foldHi(nextW),
                    romAuto: piece.raw.utf16.count <= 128 ? HiGrammarRules.romanizeHi(piece.raw) : "",
                    isSentStart: sentStart, hasNeBefore: clauseHasNe
                )
                tokens.append(resolveHiWordToken(piece, ctx: ctx, regFlags: &regFlags))
            }
        }
    }

    private func finalizeHindiRegister(
        tokens: [UniversalToken], wordIdxs: [Int],
        regFlags: [UniversalRegisterFlag], constructions: inout [ClauseBracket]
    ) -> String {
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let hasJi = wordIdxs.contains(where: { HiGrammarRules.foldHi(tokens[$0].raw) == "जी" })
        if lemsSeen.contains("आप") || hasJi {
            constructions.append(
                ClauseBracket(
                    type: "politeness_aap", shortLabel: "आप / जी",
                    label: "Respectful register (आप / जी)", surface: "आप / जी",
                    explanation: "Uses respectful आप tier and/or honorific particle जी."
                )
            )
        }
        if !regFlags.isEmpty { return "chat_slang_detected" }
        if lemsSeen.contains("आप") || hasJi { return "respectful_aap" }
        if lemsSeen.contains("तुम") { return "familiar_tum" }
        return "standard"
    }

    private func resolveHiWordToken(
        _ piece: V2RawPiece, ctx: HiWordCtx, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let rm = helper.store.registerMarkers[ctx.norm]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        var prim = analyzeWord(ctx)
        if prim == nil, let rm {
            prim = helper.buildEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.localForm, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("hi:pos:adv"), reading: ctx.romAuto,
                    subpos: rm.variety.lowercased(),
                    morphemes: [MorphemePiece(form: piece.raw, gloss: String(rm.stdEquiv.prefix(18)), role: "slang")],
                    features: ["register": rm.variety.lowercased()],
                    meta: V2NotesConcepts(
                        extraNote: rm.note,
                        extraConcepts: ["core:register", "core:discourse_marker"]
                    )
                )
            )
        }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func hiParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = ["infinitive": lemma]
            if let st = V2GrammarPackHelper.scalarStripSuffix(lemma, "ना", minStemScalars: 1) {
                out["stem"] = st
                out["hab_m_sg"] = "\(st)ता"
                out["fut_1s_m"] = "\(st)ऊँगा"
                switch lemma {
                case "करना":
                    out["imp_tum"] = "करो"
                    out["imp_aap"] = "कीजिए"
                case "लेना":
                    out["imp_tum"] = "लो"
                    out["imp_aap"] = "लीजिए"
                case "देना":
                    out["imp_tum"] = "दो"
                    out["imp_aap"] = "दीजिए"
                default:
                    out["imp_tum"] = "\(st)ो"
                    out["imp_aap"] = "\(st)इए"
                }
            }
            return out
        }
    }

    private func enrichCardsHi(_ initial: [UniversalCard], norm: String, lem: String, pos: String) -> [UniversalCard] {
        if !initial.isEmpty { return initial }
        let cid: String
        if norm == "ने" {
            cid = "hi:postp:ne"
        } else if norm == "को" {
            cid = "hi:postp:ko"
        } else if Set(["का", "के", "की"]).contains(norm) {
            cid = "hi:postp:ka_ke_ki"
        } else if pos == "prep" {
            cid = "hi:postp:loc_abl"
        } else if pos == "pron" || pos == "det" {
            cid = "hi:pron:core"
        } else if pos == "conj" || pos == "conj_sub" {
            cid = "hi:conj:core"
        } else if pos == "part" {
            cid = "hi:part:focus_neg"
        } else if pos == "adj" {
            cid = "hi:pos:adj"
        } else if pos == "adv" || pos == "intj" {
            cid = "hi:pos:adv"
        } else if pos == "propn" || pos == "num" {
            cid = "hi:pos:propn_num"
        } else if pos == "aux" {
            cid = "hi:verb:copula"
        } else if pos == "verb" {
            let isInf =
                V2GrammarPackHelper.scalarHasSuffix(lem, "ना")
                && (V2GrammarPackHelper.scalarHasSuffix(norm, "ना") || V2GrammarPackHelper.scalarHasSuffix(norm, "ने"))
            cid = isInf ? "hi:form:NFIN_KAR" : "hi:aspect:pfv"
        } else {
            cid = "hi:pos:noun"
        }
        return helper.cards(cid)
    }

    private func analyzeWord(_ ctx: HiWordCtx) -> UniversalEntry? {
        guard !ctx.norm.isEmpty else { return nil }
        if let e = analyzeHomographsHi(ctx) { return e }
        if let e = analyzeFusedIrregOrClosedHi(ctx) { return e }
        if let e = analyzePreAuxStemHi(ctx) { return e }
        if let e = lookupLexOrInflHi(ctx) { return e }
        guard ctx.norm.unicodeScalars.count <= 64 else { return nil }
        return peelHindiVerbOrNominal(raw: ctx.raw, norm: ctx.norm, nextN: ctx.nextN, rom: ctx.romAuto)
    }

    private func analyzePreAuxStemHi(_ ctx: HiWordCtx) -> UniversalEntry? {
        let auxTriggers: Set<String> = [
            "रहा", "रही", "रहे", "सकता", "सकती", "सकते", "सकूं", "सके", "पाया", "चुका", "चुकी", "चुके"
        ]
        guard ctx.norm.unicodeScalars.count <= 64 && auxTriggers.contains(ctx.nextN),
            let b = hiLex("\(ctx.norm)ना").first(where: { $0.pos == "verb" })
        else { return nil }
        let cid = ctx.nextN.hasPrefix("रह") ? "hi:aspect:prog" : "hi:verb:modal"
        let extraC = cid == "hi:aspect:prog" ? "hi:progressive_raha" : "hi:vector_compound_verbs"
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3),
                cards: helper.cards(cid), reading: ctx.romAuto, subpos: "bare stem",
                morphemes: [MorphemePiece(form: ctx.raw, gloss: b.shortGloss, role: "verb_stem")],
                features: ["form": "stem"], paradigm: hiParadigm(b.lemma),
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes, extraNote: b.usageNotes, extraConcepts: [extraC]
                )
            )
        )
    }

    private func lookupLexOrInflHi(_ ctx: HiWordCtx) -> UniversalEntry? {
        let lexAll = hiLex(ctx.norm)
        let inflAll = helper.queryInfl(ctx.norm, limit: 18)
        var bestLex = lexAll.first
        var bestInfl = inflAll.first

        if !inflAll.isEmpty
            && (HiGrammarRules.postpositionsHi.contains(ctx.nextN)
                || HiGrammarRules.compoundPostpTailsHi.contains(ctx.nextN)),
            let oblI = inflAll.first(where: { $0.features.contains("OBL") })
        {
            bestInfl = oblI
            if let bl = bestLex, bl.surf != oblI.lemma { bestLex = nil }
        }
        if let chosen = bestLex,
            bestInfl == nil || chosen.freqRank <= 25000
                || Set(["noun", "adj", "adv", "prep", "propn", "num"]).contains(chosen.pos)
        {
            let initC =
                (chosen.pos == "verb" && V2GrammarPackHelper.scalarHasSuffix(chosen.lemma, "ना"))
                ? helper.cards("hi:form:NFIN_KAR") : []
            let cards = enrichCardsHi(initC, norm: ctx.norm, lem: chosen.lemma, pos: chosen.pos)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: chosen.lemma, pos: chosen.pos, shortGloss: chosen.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(chosen.senses, limit: 3), cards: cards,
                    reading: chosen.reading.isEmpty ? ctx.romAuto : chosen.reading,
                    subpos: chosen.subpos,
                    morphemes: [
                        MorphemePiece(form: HiGrammarRules.normHi(ctx.raw), gloss: chosen.shortGloss, role: chosen.pos)
                    ],
                    features: (chosen.subpos == "m" || chosen.subpos == "f") ? ["gen": chosen.subpos] : [:],
                    paradigm: chosen.pos == "verb" ? hiParadigm(chosen.lemma) : [:],
                    meta: V2NotesConcepts(usageNotes: chosen.usageNotes, extraNote: chosen.preferredNote)
                )
            )
        }
        return bestInfl.map { buildFromInflHi(ctx: ctx, infl: $0) }
    }

    private func buildFromInflHi(ctx: HiWordCtx, infl: GrammarInflRow) -> UniversalEntry {
        let lemRows = hiLex(HiGrammarRules.foldHi(infl.lemma))
        let base = lemRows.first(where: { $0.pos == infl.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [infl.lemma]
        let unote = base?.usageNotes ?? ""
        let (fDict, fCards, fLbl) = HiGrammarRules.humanHiFeats(infl.features)
        let cards = enrichCardsHi(helper.cardsForIds(fCards), norm: ctx.norm, lem: infl.lemma, pos: infl.pos)
        let mGl = !fLbl.isEmpty ? "\(short) (\(fLbl))" : short
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: infl.lemma, pos: infl.pos, shortGloss: short,
                senses: senses, cards: cards, reading: ctx.romAuto, subpos: fLbl,
                morphemes: [MorphemePiece(form: HiGrammarRules.normHi(ctx.raw), gloss: mGl, role: infl.pos)],
                features: fDict, paradigm: infl.pos == "verb" ? hiParadigm(infl.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: fDict["case"] == "obl" ? ["hi:postpositions_oblique"] : []
                )
            )
        )
    }

    private func analyzeHomographsHi(_ ctx: HiWordCtx) -> UniversalEntry? {
        let kiAfterSet: Set<String> = ["है", "थी", "हैं", "थीं", "गई", "गयी", "जाती", "और", "लेकिन", "कि"]
        if ctx.norm == "की" && (ctx.nextN.isEmpty || kiAfterSet.contains(ctx.nextN))
            && !Set(["", "के"]).contains(ctx.prevN) && ctx.hasNeBefore
        {
            let unote = helper.firstUsageNote(hiLex("करना"))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "करना", pos: "verb", shortGloss: "did / made (f.)",
                    senses: ["feminine perfective participle of करना (agreeing with a feminine direct object under ने!)"],
                    cards: helper.cards("hi:aspect:pfv"), reading: "kī", subpos: "f. pfv.",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: "did (f.)", role: "verb")],
                    features: ["gen": "f", "aspect": "pfv"], paradigm: hiParadigm("करना"),
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: ["hi:ergative_ne_agreement"]
                    )
                )
            )
        }
        if ctx.norm == "क्या" {
            let kp = ctx.isSentStart ? "part" : "pron"
            let unote = helper.firstUsageNote(hiLex("क्या"))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "क्या", pos: kp,
                    shortGloss: ctx.isSentStart ? "yes/no Q?" : "what?",
                    senses: [
                        ctx.isSentStart ? "sentence-initial yes/no question marker" : "interrogative pronoun ‘what?’"
                    ],
                    cards: helper.cards("hi:part:focus_neg"), reading: "kyā",
                    subpos: ctx.isSentStart ? "yes/no Q" : "interrog.",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: ctx.isSentStart ? "Q?" : "what?", role: kp)],
                    features: ["q": "yes"],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, extraConcepts: ["core:question"]
                    )
                )
            )
        }
        if ctx.norm == "दो" && !ctx.prevN.isEmpty
            && !hiLex("\(ctx.prevN)ना").contains(where: { $0.pos == "verb" })
            && !ctx.nextN.isEmpty && !Set(["है", "था", "तो", "ना"]).contains(ctx.nextN)
        {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "दो", pos: "num", shortGloss: "two",
                    senses: ["cardinal number two (2)"], cards: helper.cards("hi:pos:propn_num"),
                    reading: "do", morphemes: [MorphemePiece(form: ctx.raw, gloss: "two", role: "num")]
                )
            )
        }
        return nil
    }

    private func analyzeFusedIrregOrClosedHi(_ ctx: HiWordCtx) -> UniversalEntry? {
        if let sp = HiGrammarRules.fusedPronHi[ctx.norm] {
            let caseVal = sp.postpDisp == "ने" ? "erg" : (sp.postpDisp == "को" ? "dat" : "obl")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.stemDisp) + \(sp.postpDisp))"],
                    cards: helper.cards(sp.card1, sp.card2), reading: ctx.romAuto, subpos: sp.subpos,
                    morphemes: [
                        MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron"),
                        MorphemePiece(form: sp.postpDisp, gloss: sp.postpGloss, role: "postp")
                    ],
                    features: ["case": caseVal],
                    meta: V2NotesConcepts(
                        extraNote: "Fused oblique pronoun \(sp.lemma) + \(sp.postpDisp).",
                        extraConcepts: [sp.postpDisp == "ने" ? "hi:ergative_ne_agreement" : "hi:postpositions_oblique"]
                    )
                )
            )
        }
        if !(ctx.norm == "लिए" && ctx.prevN == "के"), let sp = HiGrammarRules.irregVerbsHi[ctx.norm] {
            let cl = enrichCardsHi(helper.cards(sp.cardId), norm: ctx.norm, lem: sp.lemma, pos: sp.pos)
            let unote = helper.firstUsageNote(hiLex(HiGrammarRules.foldHi(sp.lemma)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: ctx.romAuto,
                    subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: sp.gloss, role: sp.pos)],
                    features: sp.features,
                    paradigm: V2GrammarPackHelper.scalarHasSuffix(sp.lemma, "ना") ? hiParadigm(sp.lemma) : [:],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        conceptPos: sp.pos == "aux" ? "verb" : sp.pos
                    )
                )
            )
        }
        return analyzeClosedExactHi(ctx)
    }

    private func analyzeClosedExactHi(_ ctx: HiWordCtx) -> UniversalEntry? {
        guard let sp = HiGrammarRules.closedHi[ctx.norm] else { return nil }
        var pos = sp.pos
        let nonDetNext: Set<String> = ["है", "था", "थी", "हैं", "भी", "तो", "ही", "नहीं"]
        if (ctx.norm == "यह" || ctx.norm == "वह") && !ctx.nextN.isEmpty
            && !HiGrammarRules.postpositionsHi.contains(ctx.nextN) && !nonDetNext.contains(ctx.nextN),
            let nxt = hiLex(ctx.nextN).first,
            nxt.pos == "noun" || nxt.pos == "adj"
        {
            pos = "det"
        }
        let cl = enrichCardsHi(helper.cards(sp.cardId), norm: ctx.norm, lem: sp.lemma, pos: pos)
        let u1 = helper.firstUsageNote(hiLex(HiGrammarRules.foldHi(sp.lemma)))
        let unote = u1.isEmpty ? helper.firstUsageNote(hiLex(ctx.norm)) : u1
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: sp.lemma, pos: pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: ctx.romAuto,
                subpos: sp.subpos,
                morphemes: [MorphemePiece(form: HiGrammarRules.normHi(ctx.raw), gloss: sp.gloss, role: pos)],
                features: sp.subpos.contains("obl") ? ["case": "obl"] : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: ctx.norm == "ने" ? ["hi:ergative_ne_agreement"] : []
                )
            )
        )
    }

    private func peelHindiVerbOrNominal(raw: String, norm: String, nextN: String, rom: String) -> UniversalEntry? {
        if let e = peelConvOrSuffixVerbHi(raw: raw, norm: norm, rom: rom) { return e }
        let bareNext: Set<String> = [
            "रहा", "रही", "रहे", "सकता", "सकती", "सकते", "सकूं", "सके", "पाया",
            "चुका", "चुकी", "चुके", "गया", "गई", "गए", "लिया", "दिया", "लो", "दो", "जाओ", "कर"
        ]
        if bareNext.contains(nextN), let b = hiLex("\(norm)ना").first(where: { $0.pos == "verb" }) {
            let cid =
                nextN.hasPrefix("रह")
                ? "hi:aspect:prog"
                : (["सक", "पा", "चुक"].contains(where: nextN.hasPrefix) ? "hi:verb:modal" : "hi:verb:vector")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3),
                    cards: helper.cards(cid), reading: rom, subpos: "bare stem",
                    morphemes: [MorphemePiece(form: raw, gloss: b.shortGloss, role: "verb_stem")],
                    features: ["form": "stem"], paradigm: hiParadigm(b.lemma),
                    meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.usageNotes)
                )
            )
        }
        return tryPeelNominalHi(raw: raw, norm: norm, nextN: nextN, rom: rom)
    }

    private func peelConvOrSuffixVerbHi(raw: String, norm: String, rom: String) -> UniversalEntry? {
        if norm == "करके" {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "करना", pos: "verb", shortGloss: "having done",
                    senses: ["conjunctive participle of करना (‘having done / by doing’)"],
                    cards: helper.cards("hi:form:NFIN_KAR"), reading: "karke", subpos: "conj. ptcp.",
                    morphemes: [
                        MorphemePiece(form: "कर", gloss: "do", role: "verb_stem"),
                        MorphemePiece(form: "के", gloss: "having ~ed", role: "suffix")
                    ],
                    features: ["form": "conv"], paradigm: hiParadigm("करना"),
                    meta: V2NotesConcepts(
                        extraNote: "करना takes -के instead of -कर to avoid repeating कर-कर!"
                    )
                )
            )
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "कर", minStemScalars: 2),
            let b = hiLex("\(st)ना").first(where: { $0.pos == "verb" })
        {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb",
                    shortGloss: String("having \(b.shortGloss)".prefix(18)),
                    senses: ["conjunctive participle of \(b.lemma) (‘having ~ed / and then’)"],
                    cards: helper.cards("hi:form:NFIN_KAR"), reading: rom, subpos: "+कर (having ~ed)",
                    morphemes: [
                        MorphemePiece(form: st, gloss: b.shortGloss, role: "verb_stem"),
                        MorphemePiece(form: "कर", gloss: "having ~ed", role: "suffix")
                    ],
                    features: ["form": "conv"], paradigm: hiParadigm(b.lemma),
                    meta: V2NotesConcepts(
                        extraNote: "\(b.lemma) stem + -कर chains two actions by the same subject."
                    )
                )
            )
        }
        for rule in HiGrammarRules.verbEndingsHi {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(norm, rule.suffix, minStemScalars: 1),
                let b = hiLex("\(st)ना").first(where: { $0.pos == "verb" })
            else { continue }
            let cl = enrichCardsHi(helper.cards(rule.cardId), norm: norm, lem: b.lemma, pos: "verb")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    reading: rom, subpos: rule.label,
                    morphemes: [
                        MorphemePiece(form: st, gloss: b.shortGloss, role: "verb_stem"),
                        MorphemePiece(form: rule.suffix, gloss: rule.label, role: "ending")
                    ],
                    features: rule.features, paradigm: hiParadigm(b.lemma),
                    meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.usageNotes)
                )
            )
        }
        return nil
    }

    private func tryPeelNominalHi(raw: String, norm: String, nextN: String, rom: String) -> UniversalEntry? {
        var trials: [HiNomTrial] = []
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "ियों", minStemScalars: 1) {
            trials.append(
                HiNomTrial(
                    cand: st + "ी", suf: "ियों", label: "f.pl obl.",
                    feats: ["gen": "f", "num": "pl", "case": "obl"], cardId: "hi:case:oblique"
                )
            )
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "ियां", minStemScalars: 1) {
            trials.append(
                HiNomTrial(
                    cand: st + "ी", suf: "ियां", label: "f.pl", feats: ["gen": "f", "num": "pl"], cardId: "hi:pos:noun")
            )
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "ों", minStemScalars: 1) {
            trials.append(
                HiNomTrial(
                    cand: st + "ा", suf: "ों", label: "pl obl.", feats: ["num": "pl", "case": "obl"],
                    cardId: "hi:case:oblique"))
            trials.append(
                HiNomTrial(
                    cand: st, suf: "ों", label: "pl obl.", feats: ["num": "pl", "case": "obl"], cardId: "hi:case:oblique"
                ))
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "ें", minStemScalars: 1) {
            trials.append(
                HiNomTrial(cand: st, suf: "ें", label: "f.pl", feats: ["gen": "f", "num": "pl"], cardId: "hi:pos:noun"))
            trials.append(
                HiNomTrial(
                    cand: st + "ा", suf: "ें", label: "f.pl", feats: ["gen": "f", "num": "pl"], cardId: "hi:pos:noun"))
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "े", minStemScalars: 2) {
            let isObl =
                HiGrammarRules.postpositionsHi.contains(nextN)
                || HiGrammarRules.compoundPostpTailsHi.contains(nextN)
            let feats: [String: String] = isObl ? ["gen": "m", "case": "obl"] : ["gen": "m", "num": "pl"]
            trials.append(
                HiNomTrial(
                    cand: st + "ा", suf: "े", label: isObl ? "m.obl" : "m.pl/obl",
                    feats: feats, cardId: isObl ? "hi:case:oblique" : "hi:pos:noun"
                )
            )
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "ी", minStemScalars: 2) {
            trials.append(HiNomTrial(cand: st + "ा", suf: "ी", label: "f.", feats: ["gen": "f"], cardId: "hi:pos:adj"))
        }
        for tr in trials {
            guard let b = hiLex(tr.cand).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
            let cl = enrichCardsHi(helper.cards(tr.cardId), norm: norm, lem: b.lemma, pos: b.pos)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    reading: rom, subpos: tr.label,
                    morphemes: [
                        MorphemePiece(form: tr.cand, gloss: b.shortGloss, role: b.pos),
                        MorphemePiece(form: tr.suf, gloss: tr.label, role: "suffix")
                    ],
                    features: tr.feats,
                    meta: V2NotesConcepts(
                        extraNote: "Inflected (\(tr.label)) form of \(b.lemma).",
                        extraConcepts: [tr.feats["case"] == "obl" ? "hi:postpositions_oblique" : "core:plural"]
                    )
                )
            )
        }
        return nil
    }
}
