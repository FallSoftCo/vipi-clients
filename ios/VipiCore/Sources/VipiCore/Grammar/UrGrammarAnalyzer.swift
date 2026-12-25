import Foundation

/// Offline Urdu (`ur`, RTL Nastaliq + Roman Urdu) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class UrGrammarAnalyzer: V2GrammarAnalyzing {
    private struct UrWordCtx {
        let raw: String
        let norm: String
        let prevN: String
        let nextN: String
        let prevPos: String
        let romAuto: String
        let izafat: Bool
        let isSentStart: Bool
        let hasNeBefore: Bool
    }

    private struct UrNomTrial {
        let cand: String
        let suf: String
        let label: String
        let feats: [String: String]
        let cardId: String
    }

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: true)
    }

    private func urLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexRtlOrIndic(norm, includeDet: true)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = tokenizeUrdu(text)
        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        resolveUrduPieces(rawPieces: rawPieces, tokens: &tokens, regFlags: &regFlags)

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { UrGrammarRules.foldUr(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(
            tokJoined: tokJoined, rawJoined: UrGrammarRules.foldUr(text), rawSubstringMatch: true
        )
        var constructions = UrGrammarSyntax.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = finalizeUrduRegister(
            tokens: tokens, wordIdxs: wordIdxs, regFlags: regFlags, constructions: &constructions
        )
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func tokenizeUrdu(_ text: String) -> [V2RawPiece] {
        helper.scanStandardChunks(text, chunkRegex: UrGrammarRules.tokenRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: UrGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: UrGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: UrGrammarRules.urCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }
    }

    private func resolveUrduPieces(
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
                if piece.kind == "punct" && UrGrammarRules.clauseResetPunctsUr.contains(piece.raw) {
                    clauseHasNe = false
                }
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw,
                        startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                let ascii = FaGrammarRules.translatePersoArabicDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "ur:pos:propn_num", includeReading: true)
                )
            default:
                let ord = pieceToOrd[pi] ?? 0
                let prevW = ord > 0 ? rawPieces[wIdxs[ord - 1]].raw : ""
                let nextW = ord + 1 < wIdxs.count ? rawPieces[wIdxs[ord + 1]].raw : ""
                let norm = UrGrammarRules.foldUr(piece.raw)
                if norm == "نے" { clauseHasNe = true }
                let ctx = UrWordCtx(
                    raw: piece.raw, norm: norm,
                    prevN: UrGrammarRules.foldUr(prevW), nextN: UrGrammarRules.foldUr(nextW),
                    prevPos: helper.prevResolvedWordPos(tokens),
                    romAuto: piece.raw.utf16.count <= 128 ? UrGrammarRules.romanizeUr(piece.raw) : "",
                    izafat: UrGrammarRules.hasIzafatUr(piece.raw),
                    isSentStart: helper.isSentenceStart(tokens, endPuncts: UrGrammarRules.sentEndPunctsUr),
                    hasNeBefore: clauseHasNe
                )
                tokens.append(resolveUrWordToken(piece, ctx: ctx, regFlags: &regFlags))
            }
        }
    }

    private func finalizeUrduRegister(
        tokens: [UniversalToken], wordIdxs: [Int],
        regFlags: [UniversalRegisterFlag], constructions: inout [ClauseBracket]
    ) -> String {
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let adabWords: Set<String> = ["جی", "تشریف", "فرمائیے", "مہربانی"]
        let hasAdab = wordIdxs.contains(where: { adabWords.contains(UrGrammarRules.foldUr(tokens[$0].raw)) })
        if lemsSeen.contains("آپ") || hasAdab {
            constructions.append(
                ClauseBracket(
                    type: "politeness_adab", shortLabel: "آپ / آداب",
                    label: "Courteous آداب register (آپ / جی / تشریف)", surface: "آپ / جی",
                    explanation: "Uses Urdu’s respectful آپ courtesy tier and/or آداب honorific markers."
                )
            )
        }
        if regFlags.contains(where: { $0.variety == "COLL" || $0.variety == "SLANG" }) {
            return "chat_slang_detected"
        }
        if lemsSeen.contains("آپ") || hasAdab { return "polite_adab" }
        if lemsSeen.contains("تم") { return "familiar_tum" }
        return "standard"
    }

    private func resolveUrWordToken(
        _ piece: V2RawPiece, ctx: UrWordCtx, regFlags: inout [UniversalRegisterFlag]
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
                    cards: helper.cards("ur:pos:adv"), reading: ctx.romAuto,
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
        var cNotes: [String] = []
        if let rm { cNotes.append(rm.note) }
        if piece.raw.contains(where: { $0 == "ي" || $0 == "ك" || $0 == "ه" }) {
            cNotes.append("Arabic ي/ك/ه normalized to standard Urdu Nastaliq ی/ک/ہ.")
        }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: cNotes, primary: prim
        )
    }

    private func urParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = ["infinitive": lemma]
            if let st = V2GrammarPackHelper.scalarStripSuffix(lemma, "نا", minStemScalars: 1) {
                out["stem"] = st
                out["hab_m_sg"] = "\(st)تا"
                out["subj_1s"] = "\(st)وں"
                switch lemma {
                case "کرنا":
                    out["imp_tum"] = "کرو"
                    out["imp_aap"] = "کیجیے"
                case "لینا":
                    out["imp_tum"] = "لو"
                    out["imp_aap"] = "لیجیے"
                case "دینا":
                    out["imp_tum"] = "دو"
                    out["imp_aap"] = "دیجیے"
                default:
                    out["imp_tum"] = "\(st)و"
                    out["imp_aap"] = "\(st)یے"
                }
            }
            return out
        }
    }

    private func enrichCardsUr(
        _ initial: [UniversalCard], norm: String, lem: String, pos: String, izafat: Bool = false
    ) -> [UniversalCard] {
        var cards = initial
        if izafat, let izCard = helper.store.cards["ur:syntax:izafat"],
            !cards.contains(where: { $0.cardId == izCard.cardId })
        {
            cards.insert(izCard, at: 0)
        }
        if !cards.isEmpty { return cards }
        return helper.cards(defaultUrCardId(norm: norm, lem: lem, pos: pos))
    }

    private func defaultUrCardId(norm: String, lem: String, pos: String) -> String {
        if norm == "نے" { return "ur:postp:ne" }
        if norm == "کو" { return "ur:postp:ko" }
        if Set(["کا", "کے", "کی"]).contains(norm) { return "ur:postp:ka_ke_ki" }
        switch pos {
        case "prep": return "ur:postp:loc_abl"
        case "pron", "det": return "ur:pron:core"
        case "conj", "conj_sub": return "ur:conj:core"
        case "part": return "ur:part:focus_neg"
        case "adj": return "ur:pos:adj"
        case "adv", "intj": return "ur:pos:adv"
        case "propn", "num": return "ur:pos:propn_num"
        case "aux": return "ur:verb:copula"
        case "verb":
            let isInf =
                V2GrammarPackHelper.scalarHasSuffix(lem, "نا")
                && (V2GrammarPackHelper.scalarHasSuffix(norm, "نا") || V2GrammarPackHelper.scalarHasSuffix(norm, "نے"))
            return isInf ? "ur:form:NFIN_KAR" : "ur:aspect:pfv"
        default: return "ur:pos:noun"
        }
    }

    private func analyzeWord(_ ctx: UrWordCtx) -> UniversalEntry? {
        guard !ctx.norm.isEmpty else { return nil }
        if let e = analyzeMeinOrKiyaUr(ctx) { return e }
        if let e = analyzeKiOrKarUr(ctx) { return e }
        if let e = analyzeClosedOrIrregUr(ctx) { return e }
        if let e = analyzePreAuxStemUr(ctx) { return e }
        if let e = lookupLexOrInflUr(ctx) { return e }
        guard ctx.norm.unicodeScalars.count <= 64 else { return nil }
        return peelUrduVerbOrNominal(ctx)
    }

    private func analyzePreAuxStemUr(_ ctx: UrWordCtx) -> UniversalEntry? {
        let auxTriggers: Set<String> = [
            "رہا", "رہی", "رہے", "سکتا", "سکتی", "سکتے", "پایا", "چکا", "چکی", "چکے", "کر"
        ]
        guard ctx.norm.unicodeScalars.count <= 64 && auxTriggers.contains(ctx.nextN),
            let b = urLex("\(ctx.norm)نا").first(where: { $0.pos == "verb" })
        else { return nil }
        let cid =
            ctx.nextN == "کر"
            ? "ur:form:NFIN_KAR"
            : (ctx.nextN.hasPrefix("رہ") ? "ur:aspect:prog" : "ur:verb:vector_modal")
        let extraC = cid == "ur:aspect:prog" ? "ur:progressive_raha" : "ur:light_vector_verbs"
        let rom = b.reading.hasSuffix("nā") ? String(b.reading.dropLast(2)) : ctx.romAuto
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3),
                cards: helper.cards(cid), reading: rom, subpos: "bare stem",
                morphemes: [MorphemePiece(form: ctx.raw, gloss: b.shortGloss, role: "verb_stem")],
                features: ["form": "stem"], paradigm: urParadigm(b.lemma),
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes, extraNote: b.usageNotes, extraConcepts: [extraC]
                )
            )
        )
    }

    private func lookupLexOrInflUr(_ ctx: UrWordCtx) -> UniversalEntry? {
        let lexAll = urLex(ctx.norm)
        let inflAll = helper.queryInfl(ctx.norm, limit: 18)
        var bestLex = lexAll.first
        var bestInfl = inflAll.first

        if !inflAll.isEmpty
            && (UrGrammarRules.postpositionsUr.contains(ctx.nextN)
                || UrGrammarRules.compoundPostpTailsUr.contains(ctx.nextN)),
            let oblI = inflAll.first(where: { $0.features.contains("OBL") })
        {
            bestInfl = oblI
            if let bl = bestLex, bl.surf != oblI.lemma { bestLex = nil }
        }
        if let chosen = bestLex,
            bestInfl == nil || chosen.freqRank <= 25000
                || Set(["noun", "adj", "adv", "prep", "propn", "num"]).contains(chosen.pos)
        {
            return buildFromLexUr(ctx: ctx, lex: chosen)
        }
        return bestInfl.map { buildFromInflUr(ctx: ctx, infl: $0) }
    }

    private func buildFromLexUr(ctx: UrWordCtx, lex: GrammarLexRow) -> UniversalEntry {
        var fDict: [String: String] = [:]
        if lex.subpos == "m" || lex.subpos == "f" { fDict["gen"] = lex.subpos }
        if ctx.izafat { fDict["izafat"] = "yes" }
        let initC =
            (lex.pos == "verb" && V2GrammarPackHelper.scalarHasSuffix(lex.lemma, "نا"))
            ? helper.cards("ur:form:NFIN_KAR") : []
        let cards = enrichCardsUr(initC, norm: ctx.norm, lem: lex.lemma, pos: lex.pos, izafat: ctx.izafat)
        let romOut = (lex.reading.isEmpty ? ctx.romAuto : lex.reading) + (ctx.izafat ? "-e" : "")
        let morphs =
            [MorphemePiece(form: UrGrammarRules.normUr(ctx.raw), gloss: lex.shortGloss, role: lex.pos)]
            + (ctx.izafat ? [MorphemePiece(form: "ـِ", gloss: "izafat (-e)", role: "linker")] : [])
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: lex.lemma, pos: lex.pos, shortGloss: lex.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(lex.senses, limit: 3), cards: cards,
                reading: romOut, subpos: ctx.izafat ? "+izafat" : lex.subpos,
                morphemes: morphs, features: fDict,
                paradigm: lex.pos == "verb" ? urParadigm(lex.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: lex.usageNotes, extraNote: lex.preferredNote,
                    extraConcepts: ctx.izafat ? ["ur:perso_arabic_izafat"] : []
                )
            )
        )
    }

    private func buildFromInflUr(ctx: UrWordCtx, infl: GrammarInflRow) -> UniversalEntry {
        let lemRows = urLex(UrGrammarRules.foldUr(infl.lemma))
        let base = lemRows.first(where: { $0.pos == infl.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [infl.lemma]
        let unote = base?.usageNotes ?? ""
        let (fd0, fCards, fLbl) = UrGrammarRules.humanUrFeats(infl.features)
        var fDict = fd0
        if ctx.izafat { fDict["izafat"] = "yes" }
        let cards = enrichCardsUr(
            helper.cardsForIds(fCards), norm: ctx.norm, lem: infl.lemma, pos: infl.pos, izafat: ctx.izafat
        )
        let mGl = !fLbl.isEmpty ? "\(short) (\(fLbl))" : short
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: infl.lemma, pos: infl.pos, shortGloss: short,
                senses: senses, cards: cards, reading: ctx.romAuto, subpos: fLbl,
                morphemes: [MorphemePiece(form: UrGrammarRules.normUr(ctx.raw), gloss: mGl, role: infl.pos)],
                features: fDict, paradigm: infl.pos == "verb" ? urParadigm(infl.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: fDict["case"] == "obl" ? ["ur:postpositions_oblique"] : []
                )
            )
        )
    }

    private func analyzeMeinOrKiyaUr(_ ctx: UrWordCtx) -> UniversalEntry? {
        if ctx.norm == "میں" {
            let nonNomPrev = !Set(["noun", "propn", "adj", "det"]).contains(ctx.prevPos)
            let isPronI =
                (ctx.isSentStart || Set(["نے", "بھی", "تو"]).contains(ctx.nextN)
                    || (V2GrammarPackHelper.scalarHasSuffix(ctx.nextN, "وں") && ctx.nextN != "ہوں" && nonNomPrev)
                    || Set(["", "conj", "conj_sub", "punct", "part"]).contains(ctx.prevPos)
                    || Set(["کہ", "اگر", "لیکن", "اور"]).contains(ctx.prevN))
                && !Set(["بارے", "اس", "ان", "جس", "کس"]).contains(ctx.prevN)
            let unote = helper.firstUsageNote(urLex("میں"))
            if isPronI {
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: ctx.raw, lemma: "میں", pos: "pron", shortGloss: "I",
                        senses: ["1st-person singular subject pronoun (میں maiṉ)"],
                        cards: helper.cards("ur:pron:core"), reading: "maiṉ", subpos: "1sg",
                        morphemes: [MorphemePiece(form: "میں", gloss: "I", role: "pron")],
                        features: ["per": "1", "num": "sg"],
                        meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
                    )
                )
            }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "میں", pos: "prep", shortGloss: "in / inside",
                    senses: ["locative postposition ‘in / inside’ (میں meṉ, triggering oblique case before it)"],
                    cards: helper.cards("ur:postp:loc_abl"), reading: "meṉ", subpos: "loc",
                    morphemes: [MorphemePiece(form: "میں", gloss: "in", role: "postp")],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: ["ur:postpositions_oblique"]
                    )
                )
            )
        }
        if ctx.norm == "کیا" { return analyzeKiyaHomographUr(ctx) }
        return nil
    }

    private func analyzeKiyaHomographUr(_ ctx: UrWordCtx) -> UniversalEntry {
        let scalars = Set(ctx.raw.unicodeScalars)
        let hasSukunQ = scalars.contains("\u{0652}")
        let hasKasraV = scalars.contains("\u{0650}")
        let isVerbKiya =
            hasKasraV
            || (!hasSukunQ && !ctx.isSentStart
                && (ctx.hasNeBefore || Set(["گیا", "جا", "جاتا", "تھا"]).contains(ctx.nextN)
                    || (ctx.nextN.isEmpty && ctx.prevPos == "noun")))
        let u1 = helper.firstUsageNote(urLex("کیا"))
        let unote = u1.isEmpty ? helper.firstUsageNote(urLex("کرنا")) : u1
        if isVerbKiya {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "کرنا", pos: "verb", shortGloss: "did / made (m.sg)",
                    senses: ["masculine singular perfective participle of کرنا (‘did / made’)"],
                    cards: helper.cards("ur:aspect:pfv"), reading: "kiyā", subpos: "m.sg pfv.",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: "did (m.sg)", role: "verb")],
                    features: ["gen": "m", "num": "sg", "aspect": "pfv"],
                    paradigm: urParadigm("کرنا"),
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: ctx.hasNeBefore ? ["ur:ergative_ne_agreement"] : []
                    )
                )
            )
        }
        let kp = ctx.isSentStart ? "part" : "pron"
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "کیا", pos: kp,
                shortGloss: ctx.isSentStart ? "yes/no Q?" : "what?",
                senses: [
                    ctx.isSentStart ? "sentence-initial yes/no question particle" : "interrogative pronoun ‘what?’"
                ],
                cards: helper.cards("ur:part:focus_neg"), reading: "kyā",
                subpos: ctx.isSentStart ? "yes/no Q" : "interrog.",
                morphemes: [MorphemePiece(form: ctx.raw, gloss: ctx.isSentStart ? "Q?" : "what?", role: kp)],
                features: ["q": "yes"],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, extraConcepts: ["core:question"]
                )
            )
        )
    }

    private func analyzeKiOrKarUr(_ ctx: UrWordCtx) -> UniversalEntry? {
        let kiAfter: Set<String> = ["ہے", "تھی", "ہیں", "گئی", "جاتی", "اور", "لیکن", "کہ"]
        if ctx.norm == "کی" && (ctx.nextN.isEmpty || kiAfter.contains(ctx.nextN))
            && !Set(["", "کے"]).contains(ctx.prevN) && ctx.hasNeBefore
        {
            let unote = helper.firstUsageNote(urLex("کرنا"))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "کرنا", pos: "verb", shortGloss: "did / made (f.)",
                    senses: ["feminine perfective participle of کرنا (agreeing with feminine object under نے!)"],
                    cards: helper.cards("ur:aspect:pfv"), reading: "kī", subpos: "f. pfv.",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: "did (f.)", role: "verb")],
                    features: ["gen": "f", "aspect": "pfv"], paradigm: urParadigm("کرنا"),
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: ["ur:ergative_ne_agreement"]
                    )
                )
            )
        }
        if ctx.norm == "کر" {
            let isConv =
                ctx.prevPos == "verb"
                && !Set(["رہا", "رہی", "رہے", "سکتا", "سکتی", "سکتے"]).contains(ctx.nextN)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: isConv ? "کر" : "کرنا",
                    pos: isConv ? "part" : "verb",
                    shortGloss: isConv ? "having ~ed" : "do (stem)",
                    senses: [
                        isConv
                            ? "conjunctive participle marker (‘having done X, then…’)"
                            : "bare stem / intimate imperative of کرنا (‘do’)"
                    ],
                    cards: helper.cards("ur:form:NFIN_KAR"), reading: "kar",
                    subpos: isConv ? "conj. linker" : "bare stem",
                    morphemes: [
                        MorphemePiece(
                            form: ctx.raw, gloss: isConv ? "having ~ed" : "do",
                            role: isConv ? "suffix" : "verb_stem"
                        )
                    ],
                    features: ["form": isConv ? "conv" : "stem"],
                    paradigm: isConv ? [:] : urParadigm("کرنا"),
                    meta: V2NotesConcepts(conceptPos: "verb")
                )
            )
        }
        return nil
    }

    private func analyzeClosedOrIrregUr(_ ctx: UrWordCtx) -> UniversalEntry? {
        if let sp = UrGrammarRules.fusedPronUr[ctx.norm] {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.stemDisp) + \(sp.postpDisp))"],
                    cards: helper.cards(sp.card1, sp.card2), reading: sp.reading, subpos: sp.subpos,
                    morphemes: [
                        MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron"),
                        MorphemePiece(form: sp.postpDisp, gloss: sp.postpGloss, role: "postp")
                    ],
                    features: ["case": sp.postpDisp == "کو" ? "dat" : "obl"],
                    meta: V2NotesConcepts(
                        extraNote: "Fused oblique pronoun \(sp.lemma) + \(sp.postpDisp).",
                        extraConcepts: ["ur:postpositions_oblique"]
                    )
                )
            )
        }
        if !(ctx.norm == "لیے" && ctx.prevN == "کے"), let sp = UrGrammarRules.irregVerbsUr[ctx.norm] {
            let cl = enrichCardsUr(
                helper.cards(sp.cardId), norm: ctx.norm, lem: sp.lemma, pos: sp.pos, izafat: ctx.izafat
            )
            let unote = helper.firstUsageNote(urLex(UrGrammarRules.foldUr(sp.lemma)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: sp.reading,
                    subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: sp.gloss, role: sp.pos)],
                    features: sp.features,
                    paradigm: V2GrammarPackHelper.scalarHasSuffix(sp.lemma, "نا") ? urParadigm(sp.lemma) : [:],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        conceptPos: sp.pos == "aux" ? "verb" : sp.pos
                    )
                )
            )
        }
        return analyzeClosedExactUr(ctx)
    }

    private func analyzeClosedExactUr(_ ctx: UrWordCtx) -> UniversalEntry? {
        guard let sp = UrGrammarRules.closedUr[ctx.norm] else { return nil }
        var pos = sp.pos
        let nonDetNext: Set<String> = ["ہے", "تھا", "تھی", "ہیں", "بھی", "تو", "ہی", "نہیں"]
        if (ctx.norm == "یہ" || ctx.norm == "وہ") && !ctx.nextN.isEmpty
            && !UrGrammarRules.postpositionsUr.contains(ctx.nextN) && !nonDetNext.contains(ctx.nextN),
            let nxt = urLex(ctx.nextN).first,
            nxt.pos == "noun" || nxt.pos == "adj"
        {
            pos = "det"
        }
        let cl = enrichCardsUr(helper.cards(sp.cardId), norm: ctx.norm, lem: sp.lemma, pos: pos, izafat: ctx.izafat)
        let u1 = helper.firstUsageNote(urLex(UrGrammarRules.foldUr(sp.lemma)))
        let unote = u1.isEmpty ? helper.firstUsageNote(urLex(ctx.norm)) : u1
        var feats: [String: String] = sp.subpos.contains("obl") ? ["case": "obl"] : [:]
        if ctx.izafat { feats["izafat"] = "yes" }
        let rom = sp.reading + (ctx.izafat && !sp.reading.hasSuffix("-e") ? "-e" : "")
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: sp.lemma, pos: pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                morphemes: [MorphemePiece(form: UrGrammarRules.normUr(ctx.raw), gloss: sp.gloss, role: pos)],
                features: feats,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: ctx.norm == "نے" ? ["ur:ergative_ne_agreement"] : []
                )
            )
        )
    }

    private func peelUrduVerbOrNominal(_ ctx: UrWordCtx) -> UniversalEntry? {
        for rule in UrGrammarRules.verbEndingsUr {
            guard let st = V2GrammarPackHelper.scalarStripSuffix(ctx.norm, rule.suffix, minStemScalars: 1),
                let b = urLex("\(st)نا").first(where: { $0.pos == "verb" })
            else { continue }
            let isFutSubj = Set(["گا", "گی", "گے"]).contains(ctx.nextN)
            let useCid = isFutSubj ? "ur:tense:FUT" : rule.cardId
            let cl = enrichCardsUr(helper.cards(useCid), norm: ctx.norm, lem: b.lemma, pos: "verb", izafat: ctx.izafat)
            var feats = rule.features
            if isFutSubj { feats["tense"] = "fut" }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    reading: ctx.romAuto, subpos: isFutSubj ? "fut. base" : rule.label,
                    morphemes: [
                        MorphemePiece(form: st, gloss: b.shortGloss, role: "verb_stem"),
                        MorphemePiece(form: rule.suffix, gloss: rule.label, role: "ending")
                    ],
                    features: feats, paradigm: urParadigm(b.lemma),
                    meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.usageNotes)
                )
            )
        }
        let bareNext: Set<String> = [
            "رہا", "رہی", "رہے", "سکتا", "سکتی", "سکتے", "پایا", "چکا", "چکی", "چکے",
            "گیا", "گئی", "گئے", "لیا", "دیا", "لو", "دو", "جاؤ", "کر"
        ]
        if bareNext.contains(ctx.nextN), let b = urLex("\(ctx.norm)نا").first(where: { $0.pos == "verb" }) {
            let cid =
                ctx.nextN == "کر"
                ? "ur:form:NFIN_KAR"
                : (ctx.nextN.hasPrefix("رہ") ? "ur:aspect:prog" : "ur:verb:vector_modal")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: b.lemma, pos: "verb", shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3),
                    cards: helper.cards(cid), reading: ctx.romAuto, subpos: "bare stem",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: b.shortGloss, role: "verb_stem")],
                    features: ["form": "stem"], paradigm: urParadigm(b.lemma),
                    meta: V2NotesConcepts(usageNotes: b.usageNotes, extraNote: b.usageNotes)
                )
            )
        }
        return tryPeelNominalUr(ctx)
    }

    private func tryPeelNominalUr(_ ctx: UrWordCtx) -> UniversalEntry? {
        for tr in buildUrNomTrials(norm: ctx.norm, nextN: ctx.nextN) {
            guard let b = urLex(tr.cand).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
            let cl = enrichCardsUr(
                helper.cards(tr.cardId), norm: ctx.norm, lem: b.lemma, pos: b.pos, izafat: ctx.izafat
            )
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cl,
                    reading: ctx.romAuto, subpos: tr.label,
                    morphemes: [
                        MorphemePiece(form: tr.cand, gloss: b.shortGloss, role: b.pos),
                        MorphemePiece(form: tr.suf, gloss: tr.label, role: "suffix")
                    ],
                    features: tr.feats,
                    meta: V2NotesConcepts(
                        extraNote: "Inflected (\(tr.label)) form of \(b.lemma).",
                        extraConcepts: [tr.feats["case"] == "obl" ? "ur:postpositions_oblique" : "core:plural"]
                    )
                )
            )
        }
        return nil
    }

    private func buildUrNomTrials(norm: String, nextN: String) -> [UrNomTrial] {
        var trials: [UrNomTrial] = []
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "یوں", minStemScalars: 1) {
            trials.append(
                UrNomTrial(
                    cand: st + "ی", suf: "یوں", label: "f.pl obl.",
                    feats: ["gen": "f", "num": "pl", "case": "obl"], cardId: "ur:case:oblique"
                )
            )
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "یاں", minStemScalars: 1) {
            trials.append(
                UrNomTrial(
                    cand: st + "ی", suf: "یاں", label: "f.pl", feats: ["gen": "f", "num": "pl"], cardId: "ur:pos:noun")
            )
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "وں", minStemScalars: 1) {
            trials.append(
                UrNomTrial(
                    cand: st + "ا", suf: "وں", label: "pl obl.", feats: ["num": "pl", "case": "obl"],
                    cardId: "ur:case:oblique"))
            trials.append(
                UrNomTrial(
                    cand: st + "ہ", suf: "وں", label: "pl obl.", feats: ["num": "pl", "case": "obl"],
                    cardId: "ur:case:oblique"))
            trials.append(
                UrNomTrial(
                    cand: st, suf: "وں", label: "pl obl.", feats: ["num": "pl", "case": "obl"],
                    cardId: "ur:case:oblique"))
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "یں", minStemScalars: 1) {
            trials.append(
                UrNomTrial(cand: st, suf: "یں", label: "f.pl", feats: ["gen": "f", "num": "pl"], cardId: "ur:pos:noun"))
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "ات", minStemScalars: 2) {
            trials.append(
                UrNomTrial(cand: st, suf: "ات", label: "Ar. pl (-āt)", feats: ["num": "pl"], cardId: "ur:syntax:izafat")
            )
            trials.append(
                UrNomTrial(
                    cand: st + "ہ", suf: "ات", label: "Ar. pl (-āt)", feats: ["num": "pl"], cardId: "ur:syntax:izafat"))
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "ے", minStemScalars: 2) {
            let isObl =
                UrGrammarRules.postpositionsUr.contains(nextN)
                || UrGrammarRules.compoundPostpTailsUr.contains(nextN)
            let cidE = isObl ? "ur:case:oblique" : "ur:pos:noun"
            let fdE: [String: String] = isObl ? ["gen": "m", "case": "obl"] : ["gen": "m", "num": "pl"]
            let lblE = isObl ? "m.obl" : "m.pl/obl"
            trials.append(UrNomTrial(cand: st + "ا", suf: "ے", label: lblE, feats: fdE, cardId: cidE))
            trials.append(UrNomTrial(cand: st + "ہ", suf: "ے", label: lblE, feats: fdE, cardId: cidE))
        }
        if let st = V2GrammarPackHelper.scalarStripSuffix(norm, "ی", minStemScalars: 2) {
            trials.append(UrNomTrial(cand: st + "ا", suf: "ی", label: "f.", feats: ["gen": "f"], cardId: "ur:pos:adj"))
        }
        return trials
    }
}
