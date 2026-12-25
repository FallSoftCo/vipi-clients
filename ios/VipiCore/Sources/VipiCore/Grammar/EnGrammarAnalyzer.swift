import Foundation

/// Offline English (`en`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class EnGrammarAnalyzer: V2GrammarAnalyzing {
    struct EnWordCtx: Sendable {
        let raw: String
        let rawNfc: String
        let low: String
        let norm: String
        let prevRaw: String
        let nextRaw: String
        let next2Raw: String
        let prevN: String
        let nextN: String
        let next2N: String
        let prevPos: String
        let isSentStart: Bool
    }

    private struct EnScoreFlags {
        let afterModalOrInf: Bool
        let afterNominalMod: Bool
        let afterPrep: Bool
        let afterBe: Bool
        let afterHave: Bool
        let afterSubj: Bool
        let beforeObjOrDet: Bool
    }

    let helper: V2GrammarPackHelper
    private let phrasalMap: [String: [V2PhrasalRule]]

    init(store: GrammarV2PackStore) {
        let h = V2GrammarPackHelper(store: store, isRtl: false)
        self.helper = h
        self.phrasalMap = h.loadEnPhrasalRules()
    }

    func usageNoteFor(_ norm: String) -> String {
        helper.firstUsageNote(helper.queryLexEn(norm))
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = tokenizeEnglish(text)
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "en:pos:propn_num"))
            default:
                let ord = pieceToOrd[pi] ?? 0
                let prevW = ord > 0 ? rawPieces[wIdxs[ord - 1]].raw : ""
                let nextW = ord + 1 < wIdxs.count ? rawPieces[wIdxs[ord + 1]].raw : ""
                let next2W = ord + 2 < wIdxs.count ? rawPieces[wIdxs[ord + 2]].raw : ""
                tokens.append(
                    resolveWordToken(
                        piece, prevW: prevW, nextW: nextW, next2W: next2W, tokensSoFar: tokens, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawJoined = EnGrammarRules.foldEn(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { EnGrammarRules.foldEn(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined)
        let syntax = EnGrammarSyntax(host: self, phrasalMap: phrasalMap)
        let constructions = syntax.detectConstructions(tokens: &tokens, wordIdxs: wordIdxs)

        let hasPolite = wordIdxs.enumerated().contains { k, wi in
            let fn = EnGrammarRules.foldEn(tokens[wi].raw)
            return (fn == "could" || fn == "would") && k + 1 < wordIdxs.count
                && EnGrammarRules.foldEn(tokens[wordIdxs[k + 1]].raw) == "you"
        }
        let hasSpoken = wordIdxs.contains { tokens[$0].primary?.subpos == "spoken contr." }
        let regStatus = (!regFlags.isEmpty || hasSpoken) ? "chat_slang_detected" : (hasPolite ? "polite" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveWordToken(
        _ piece: V2RawPiece, prevW: String, nextW: String, next2W: String,
        tokensSoFar: [UniversalToken], regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = EnGrammarRules.foldEn(piece.raw)
        let rm = helper.store.registerMarkers[norm]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let ctx = makeCtx(
            raw: piece.raw, prevRaw: prevW, nextRaw: nextW, next2Raw: next2W,
            prevPos: helper.prevResolvedWordPos(tokensSoFar),
            isSentStart: helper.isSentenceStart(tokensSoFar, endPuncts: EnGrammarRules.sentEndPuncts)
        )
        var prim = analyzeWord(ctx, allowCompound: true)
        if prim == nil, let rm {
            let cid = rm.variety == "COLL" ? "en:contr:spoken" : "en:pos:adv"
            let pos = (rm.variety == "CHAT" || rm.variety == "SLANG") ? "adv" : "intj"
            prim = helper.buildEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.stdEquiv, pos: pos,
                    shortGloss: String(rm.stdEquiv.prefix(20)), senses: [rm.note],
                    cards: helper.cards(cid), subpos: rm.variety.lowercased(),
                    features: ["register": rm.variety.lowercased()],
                    meta: V2NotesConcepts(
                        extraNote: rm.note,
                        extraConcepts: ["core:register", "core:discourse_marker"]
                    )
                )
            )
        }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16,
            endUtf16: piece.endUtf16, resolved: prim != nil,
            chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func makeCtx(
        raw: String, prevRaw: String, nextRaw: String, next2Raw: String,
        prevPos: String, isSentStart: Bool
    ) -> EnWordCtx {
        let rawNfc = raw.precomposedStringWithCanonicalMapping
        return EnWordCtx(
            raw: raw, rawNfc: rawNfc,
            low: rawNfc.lowercased().replacingOccurrences(of: "’", with: "'"),
            norm: EnGrammarRules.foldEn(rawNfc),
            prevRaw: prevRaw, nextRaw: nextRaw, next2Raw: next2Raw,
            prevN: EnGrammarRules.foldEn(prevRaw),
            nextN: EnGrammarRules.foldEn(nextRaw),
            next2N: EnGrammarRules.foldEn(next2Raw),
            prevPos: prevPos, isSentStart: isSentStart
        )
    }

    private func tokenizeEnglish(_ text: String) -> [V2RawPiece] {
        helper.scanProtectedAndChunks(text) { seg, baseStart in
            let ns = seg as NSString
            guard ns.length > 0 else { return [] }
            var pieces: [V2RawPiece] = []
            var quoteOpen = false
            for m in EnGrammarRules.rawChunkRegex.matches(in: seg, range: NSRange(location: 0, length: ns.length)) {
                let v = ns.substring(with: m.range)
                let st = baseStart + m.range.location
                let en = st + m.range.length
                guard !GrammarTextHelpers.isBlank(v) else { continue }
                if GrammarTextHelpers.matchesEntire(v, regex: EnGrammarRules.punctRegex) {
                    pieces.append(V2RawPiece(kind: "punct", raw: v, startUtf16: st, endUtf16: en))
                } else if v == "'" || v == "’" {
                    pieces.append(V2RawPiece(kind: "punct", raw: v, startUtf16: st, endUtf16: en))
                    quoteOpen.toggle()
                } else if V2GrammarPackHelper.isAsciiDigits(v) {
                    pieces.append(V2RawPiece(kind: "num_tok", raw: v, startUtf16: st, endUtf16: en))
                } else if EnGrammarRules.asciiLetterRegex.firstMatch(
                    in: v, range: NSRange(location: 0, length: m.range.length)) != nil
                {
                    let (sub, nextQ) = splitEnglishToken(v, startU16: st, initialQuoteOpen: quoteOpen)
                    pieces.append(contentsOf: sub)
                    quoteOpen = nextQ
                } else {
                    pieces.append(V2RawPiece(kind: "other", raw: v, startUtf16: st, endUtf16: en))
                }
            }
            return pieces
        }
    }

    private func splitEnglishToken(
        _ chunk: String, startU16: Int, initialQuoteOpen: Bool
    ) -> ([V2RawPiece], Bool) {
        let nsChunk = chunk as NSString
        if nsChunk.length <= 24 && EnGrammarRules.keepWholeApos.contains(EnGrammarRules.foldEn(chunk)) {
            return (
                [V2RawPiece(kind: "word", raw: chunk, startUtf16: startU16, endUtf16: startU16 + nsChunk.length)],
                initialQuoteOpen
            )
        }
        var leading: [V2RawPiece] = []
        var trailingRev: [V2RawPiece] = []
        var rem = chunk
        var curStart = startU16
        var quoteOpen = initialQuoteOpen

        while (rem as NSString).length > 1 && (rem.hasPrefix("'") || rem.hasPrefix("’")) {
            let nsRem = rem as NSString
            if nsRem.length <= 6 && GrammarTextHelpers.matchesEntire(rem, regex: EnGrammarRules.decadeAposRegex) {
                return (
                    leading + [
                        V2RawPiece(kind: "word", raw: rem, startUtf16: curStart, endUtf16: curStart + nsRem.length)
                    ], quoteOpen
                )
            }
            if nsRem.length <= 24 && EnGrammarRules.keepWholeApos.contains(EnGrammarRules.foldEn(rem)) {
                return (
                    leading + [
                        V2RawPiece(kind: "word", raw: rem, startUtf16: curStart, endUtf16: curStart + nsRem.length)
                    ], quoteOpen
                )
            }
            let ap = nsRem.substring(to: 1)
            leading.append(V2RawPiece(kind: "punct", raw: ap, startUtf16: curStart, endUtf16: curStart + 1))
            curStart += 1
            rem = nsRem.substring(from: 1)
            quoteOpen = true
        }

        var curEnd = curStart + (rem as NSString).length
        while (rem as NSString).length > 1 && (rem.hasSuffix("'") || rem.hasSuffix("’")) {
            let nsRem = rem as NSString
            if nsRem.length <= 24 && EnGrammarRules.keepWholeApos.contains(EnGrammarRules.foldEn(rem)) { break }
            let stem = nsRem.substring(to: nsRem.length - 1)
            let ap = nsRem.substring(from: nsRem.length - 1)
            let isPlPoss =
                !quoteOpen && (stem as NSString).length >= 3
                && (stem.hasSuffix("s") || stem.hasSuffix("S"))
                && stem.allSatisfy(\.isLetter)
            if isPlPoss {
                let out =
                    leading
                    + [
                        V2RawPiece(kind: "word", raw: stem, startUtf16: curStart, endUtf16: curEnd - 1),
                        V2RawPiece(kind: "word", raw: ap, startUtf16: curEnd - 1, endUtf16: curEnd)
                    ]
                    + trailingRev.reversed()
                return (out, false)
            }
            trailingRev.append(V2RawPiece(kind: "punct", raw: ap, startUtf16: curEnd - 1, endUtf16: curEnd))
            curEnd -= 1
            rem = stem
            quoteOpen = false
        }

        let core = splitEnglishContractionCore(rem, startU16: curStart)
        return (leading + core + trailingRev.reversed(), quoteOpen)
    }

    private func splitEnglishContractionCore(_ rem: String, startU16: Int) -> [V2RawPiece] {
        let ns = rem as NSString
        let totalEnd = startU16 + ns.length
        if ns.length <= 24 && EnGrammarRules.keepWholeApos.contains(EnGrammarRules.foldEn(rem)) {
            return [V2RawPiece(kind: "word", raw: rem, startUtf16: startU16, endUtf16: totalEnd)]
        }
        if ns.length <= 48 {
            let fullRange = NSRange(location: 0, length: ns.length)
            if let m = EnGrammarRules.doubleContrRegex.firstMatch(in: rem, range: fullRange), m.range == fullRange {
                let r1 = m.range(at: 1).location != NSNotFound ? m.range(at: 1) : m.range(at: 4)
                let r2 = m.range(at: 2).location != NSNotFound ? m.range(at: 2) : m.range(at: 5)
                let r3 = m.range(at: 3).location != NSNotFound ? m.range(at: 3) : m.range(at: 6)
                let p1 = ns.substring(with: r1)
                let p2 = ns.substring(with: r2)
                let p3 = ns.substring(with: r3)
                let u1 = startU16 + r1.length
                let u2 = u1 + r2.length
                return [
                    V2RawPiece(kind: "word", raw: p1, startUtf16: startU16, endUtf16: u1),
                    V2RawPiece(kind: "word", raw: p2, startUtf16: u1, endUtf16: u2),
                    V2RawPiece(kind: "word", raw: p3, startUtf16: u2, endUtf16: totalEnd)
                ]
            }
            if let m = EnGrammarRules.negNtRegex.firstMatch(in: rem, range: fullRange), m.range == fullRange {
                let r1 = m.range(at: 1)
                if r1.length >= 2 {
                    let u1 = startU16 + r1.length
                    return [
                        V2RawPiece(kind: "word", raw: ns.substring(with: r1), startUtf16: startU16, endUtf16: u1),
                        V2RawPiece(
                            kind: "word", raw: ns.substring(with: m.range(at: 2)), startUtf16: u1, endUtf16: totalEnd)
                    ]
                }
            }
            if let m = EnGrammarRules.encliticEnRegex.firstMatch(in: rem, range: fullRange), m.range == fullRange {
                let r1 = m.range(at: 1)
                let u1 = startU16 + r1.length
                return [
                    V2RawPiece(kind: "word", raw: ns.substring(with: r1), startUtf16: startU16, endUtf16: u1),
                    V2RawPiece(
                        kind: "word", raw: ns.substring(with: m.range(at: 2)), startUtf16: u1, endUtf16: totalEnd)
                ]
            }
        }
        return [V2RawPiece(kind: "word", raw: rem, startUtf16: startU16, endUtf16: totalEnd)]
    }

    func enParadigm(_ lemma: String) -> [String: String] {
        let ll = lemma.lowercased()
        return helper.paradigmCache.getOrLoad(ll) {
            switch ll {
            case "be":
                return [
                    "base": "be", "1s_pres": "am", "3s_pres": "is", "past": "was / were", "participle": "been",
                    "ing": "being"
                ]
            case "have":
                return ["base": "have", "3s_pres": "has", "past": "had", "participle": "had", "ing": "having"]
            case "do":
                return ["base": "do", "3s_pres": "does", "past": "did", "participle": "done", "ing": "doing"]
            default:
                var out: [String: String] = ["base": ll]
                for (surf, feats) in helper.queryVerbInflections(ll, limit: 0) {
                    if out["3s_pres"] == nil && feats.contains("PRS;3;SG") {
                        out["3s_pres"] = surf
                    } else if out["past"] == nil && feats == "V;PST" {
                        out["past"] = surf
                    } else if out["participle"] == nil && feats.contains("V.PTCP;PST") {
                        out["participle"] = surf
                    } else if out["ing"] == nil && feats.contains("V.PTCP;PRS") {
                        out["ing"] = surf
                    }
                }
                return out
            }
        }
    }

    func canBeBaseVerb(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let wn = EnGrammarRules.foldEn(wordRaw)
        if EnGrammarRules.commonBaseVerbs.contains(wn) { return true }
        if wordRaw.first?.isUppercase == true || EnGrammarRules.detLike.contains(wn)
            || EnGrammarRules.neverBaseVerbs.contains(wn)
        {
            return false
        }
        let lex = helper.queryLexEn(wn)
        let vRows = lex.filter { $0.pos == "verb" }
        guard let v0 = vRows.first else { return false }
        let vSc = V2GrammarPackHelper.extractSenseCount(v0.extraJson)
        if let n0 = lex.first(where: { $0.pos == "noun" }),
            V2GrammarPackHelper.extractSenseCount(n0.extraJson) > vSc * 5 && vSc <= 3
        {
            return false
        }
        return true
    }

    func isPastParticiple(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let wn = EnGrammarRules.foldEn(wordRaw)
        if EnGrammarRules.irregPastParticiples.contains(wn) { return true }
        return (wn.hasSuffix("ed") && wn.utf16.count >= 4)
            || helper.queryInfl(wn).contains(where: { $0.features.contains("V.PTCP;PST") })
    }

    func looksNominalHead(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let wn = EnGrammarRules.foldEn(wordRaw)
        if EnGrammarRules.detLike.contains(wn) || EnGrammarRules.modals.contains(wn)
            || EnGrammarRules.nonNominalHeads.contains(wn)
        {
            return false
        }
        if wordRaw.first?.isUppercase == true { return true }
        return helper.queryLexEn(wn).contains(where: { $0.pos == "noun" || $0.pos == "adj" || $0.pos == "num" })
            || helper.queryInfl(wn).contains(where: { $0.pos == "noun" })
    }

    func enrichCardsEn(_ initial: [UniversalCard], low: String, lem: String, pos: String) -> [UniversalCard] {
        var cards = initial
        let ll = lem.lowercased()
        if let cid = contrastCardIdEn(low: low, ll: ll, pos: pos),
            let card = helper.store.cards[cid],
            !cards.contains(where: { $0.cardId == cid })
        {
            cards.insert(card, at: 0)
        }
        if !cards.isEmpty { return cards }
        return helper.cards(defaultEnCardId(low: low, ll: ll, pos: pos))
    }

    private func contrastCardIdEn(low: String, ll: String, pos: String) -> String? {
        if (ll == "make" || ll == "do") && pos == "verb" { return "en:contrast:make_do" }
        if (ll == "say" || ll == "tell") && pos == "verb" { return "en:contrast:say_tell" }
        if (low == "since" || low == "for") && (pos == "prep" || pos == "conj_sub") { return "en:contrast:since_for" }
        if EnGrammarRules.uncountableTraps.contains(low) { return "en:pos:noun" }
        return nil
    }

    private func defaultEnCardId(low: String, ll: String, pos: String) -> String {
        switch pos {
        case "det": return Set(["a", "an", "the"]).contains(low) ? "en:det:a_an_the" : "en:det:quant_dem"
        case "pron": return "en:pron:core"
        case "prep": return "en:prep:in_on_at"
        case "conj", "conj_sub": return "en:conj:core"
        case "part": return low == "to" ? "en:form:TO_INF" : "en:contr:neg_nt"
        case "aux": return EnGrammarRules.modals.contains(ll) ? "en:modal:core" : "en:aux:be_prog_pass"
        case "adj": return "en:pos:adj"
        case "adv", "intj": return "en:pos:adv"
        case "propn", "num": return "en:pos:propn_num"
        case "verb": return "en:tense:PRS"
        default: return "en:pos:noun"
        }
    }

    private func analyzeWord(_ ctx: EnWordCtx, allowCompound: Bool) -> UniversalEntry? {
        if let hit = EnGrammarDisambiguator(host: self).resolveClosedOrClitic(ctx) { return hit }
        if let hit = analyzeLexAndInfl(ctx) { return hit }
        return analyzeProductiveFallback(ctx, allowCompound: allowCompound)
    }

    private func analyzeLexAndInfl(_ ctx: EnWordCtx) -> UniversalEntry? {
        let lexAll = helper.queryLexEn(ctx.norm)
        let inflAll = helper.queryInfl(ctx.norm)
        let propLex = lexAll.filter { $0.pos == "propn" }
        let nonPropLex = lexAll.filter { $0.pos != "propn" }
        if ctx.rawNfc.first?.isUppercase == true && ctx.low != "i",
            let capHit = tryCapitalizedDemonymOrPropnEn(ctx, nonPropLex: nonPropLex, propLex: propLex, inflAll: inflAll)
        {
            return capHit
        }
        return resolveScoredLexOrInfl(ctx, nonPropLex: nonPropLex, propLex: propLex, inflAll: inflAll)
    }

    private func tryCapitalizedDemonymOrPropnEn(
        _ ctx: EnWordCtx, nonPropLex: [GrammarLexRow], propLex: [GrammarLexRow], inflAll: [GrammarInflRow]
    ) -> UniversalEntry? {
        let adjCap = nonPropLex.filter { r in
            let sl = r.senses.lowercased()
            return r.pos == "adj"
                && (sl.contains("nationality") || sl.contains("of or pertaining to")
                    || ["an", "ish", "ese", "ch", "ic"].contains(where: ctx.rawNfc.hasSuffix))
        }
        if let b = adjCap.first, ctx.nextRaw.first?.isLowercase == true && looksNominalHead(ctx.nextRaw) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.rawNfc.lowercased(), pos: "adj",
                    shortGloss: b.shortGloss, senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 2),
                    cards: helper.cards("en:pos:adj"), reading: b.reading, subpos: "demonym"
                )
            )
        }
        let letters = ctx.rawNfc.filter(\.isLetter)
        let isAllUpper = !letters.isEmpty && letters.allSatisfy(\.isUppercase)
        if (!ctx.isSentStart && !isAllUpper) || (!propLex.isEmpty && nonPropLex.isEmpty && inflAll.isEmpty) {
            let b = propLex.first
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: b?.lemma ?? ctx.raw, pos: "propn",
                    shortGloss: String((b?.shortGloss ?? ctx.rawNfc).prefix(20)),
                    senses: b.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 2) } ?? [
                        "proper noun (\(ctx.raw))"
                    ],
                    cards: helper.cards("en:pos:propn_num"), reading: b?.reading ?? "", subpos: "proper"
                )
            )
        }
        return nil
    }

    private func computeScoreFlags(_ ctx: EnWordCtx) -> EnScoreFlags {
        let afterModalOrInf =
            EnGrammarRules.modals.contains(ctx.prevN)
            || Set(["n't", "do", "does", "did", "gonna", "wanna", "gotta", "let"]).contains(ctx.prevN)
            || (ctx.prevN == "to" && ctx.prevPos == "part")
        let afterNominalMod =
            EnGrammarRules.detLike.contains(ctx.prevN) || Set(["det", "adj", "num"]).contains(ctx.prevPos)
        let afterPrep = ctx.prevPos == "prep"
        let afterBe = Set(["am", "is", "are", "was", "were", "be", "been", "being", "'m", "'re", "'s"]).contains(
            ctx.prevN)
        let afterHave = Set(["have", "has", "had", "'ve", "'d"]).contains(ctx.prevN)
        let impStart =
            ctx.isSentStart || Set(["please", "and", "or", "then"]).contains(ctx.prevN)
            || Set([",", ";", ":"]).contains(ctx.prevRaw)
        let beforeObjOrDet =
            !afterNominalMod && !afterPrep && !afterBe
            && (EnGrammarRules.objPron.contains(ctx.nextN)
                || (impStart
                    && (EnGrammarRules.detLike.contains(ctx.nextN)
                        || EnGrammarRules.phrasalParticles.contains(ctx.nextN))))
        return EnScoreFlags(
            afterModalOrInf: afterModalOrInf, afterNominalMod: afterNominalMod, afterPrep: afterPrep,
            afterBe: afterBe, afterHave: afterHave, afterSubj: EnGrammarRules.subjPron.contains(ctx.prevN),
            beforeObjOrDet: beforeObjOrDet
        )
    }

    private func resolveScoredLexOrInfl(
        _ ctx: EnWordCtx, nonPropLex: [GrammarLexRow], propLex: [GrammarLexRow], inflAll: [GrammarInflRow]
    ) -> UniversalEntry? {
        let fl = computeScoreFlags(ctx)
        let bestLex: GrammarLexRow? =
            nonPropLex.isEmpty
            ? propLex.first
            : nonPropLex.min { a, b in
                let pa = lexCtxPriority(a, ctx: ctx, fl: fl)
                let pb = lexCtxPriority(b, ctx: ctx, fl: fl)
                if pa != pb { return pa < pb }
                if a.freqRank != b.freqRank { return a.freqRank < b.freqRank }
                return V2GrammarPackHelper.extractSenseCount(a.extraJson)
                    > V2GrammarPackHelper.extractSenseCount(b.extraJson)
            }

        let bestInfl = inflAll.filter { $0.features != "V;NFIN" }.min { a, b in
            let pa = inflPosPriority(a, ctx: ctx, fl: fl)
            let pb = inflPosPriority(b, ctx: ctx, fl: fl)
            if pa != pb { return pa < pb }
            let ta = inflPtcpPriority(a, afterAux: fl.afterHave || fl.afterBe)
            let tb = inflPtcpPriority(b, afterAux: fl.afterHave || fl.afterBe)
            if ta != tb { return ta < tb }
            return inflLemmaSenseCount(a) > inflLemmaSenseCount(b)
        }

        if let bestInfl, shouldUseEnInfl(ctx, bestLex: bestLex, bestInfl: bestInfl, fl: fl) {
            return buildFromEnInfl(ctx, infl: bestInfl)
        }
        guard let bestLex else { return nil }
        let cards = enrichCardsEn([], low: ctx.low, lem: bestLex.lemma, pos: bestLex.pos)
        let fDict =
            (bestLex.subpos == "uncountable" || EnGrammarRules.uncountableTraps.contains(ctx.low))
            ? ["count": "uncountable"] : [:]
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: bestLex.lemma, pos: bestLex.pos,
                shortGloss: bestLex.shortGloss, senses: V2GrammarPackHelper.splitSenses(bestLex.senses, limit: 3),
                cards: cards, reading: bestLex.reading, subpos: bestLex.subpos,
                features: fDict, paradigm: bestLex.pos == "verb" ? enParadigm(bestLex.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: bestLex.usageNotes, extraNote: bestLex.preferredNote, registerTag: bestLex.register
                )
            )
        )
    }

    private func lexCtxPriority(_ r: GrammarLexRow, ctx: EnWordCtx, fl: EnScoreFlags) -> Int {
        let sc = V2GrammarPackHelper.extractSenseCount(r.extraJson)
        if fl.afterModalOrInf || fl.beforeObjOrDet { return r.pos == "verb" ? 0 : (r.pos == "adv" ? 1 : 3) }
        if fl.afterNominalMod || (fl.afterPrep && !ctx.norm.hasSuffix("ing")) {
            return lexNominalOrPrepPriority(r, ctx: ctx, fl: fl, sc: sc)
        }
        if fl.afterSubj { return (r.pos == "verb" || r.pos == "adv") ? 0 : 2 }
        if fl.afterBe {
            return Set(["adj", "adv", "prep"]).contains(r.pos)
                ? 0
                : ((r.pos == "verb" || r.pos == "noun") ? 1 : 2)
        }
        return (Set(["noun", "adj", "adv"]).contains(r.pos) && sc >= 8) ? 0 : 1
    }

    private func lexNominalOrPrepPriority(_ r: GrammarLexRow, ctx: EnWordCtx, fl: EnScoreFlags, sc: Int) -> Int {
        let nextLowerHead = ctx.nextRaw.first?.isLowercase == true && looksNominalHead(ctx.nextRaw)
        if fl.afterNominalMod {
            if (r.pos == "adj" && nextLowerHead && sc >= 4) || r.pos == "noun" || r.pos == "num" { return 0 }
            return r.pos == "adj" ? 1 : 3
        }
        return ((r.pos == "adj" && nextLowerHead) || Set(["noun", "pron", "num"]).contains(r.pos)) ? 0 : 2
    }

    private func inflPosPriority(_ r: GrammarInflRow, ctx: EnWordCtx, fl: EnScoreFlags) -> Int {
        let lemLex = helper.queryLexEn(EnGrammarRules.foldEn(r.lemma))
        let nSc =
            lemLex.filter { $0.pos == "noun" }.map { V2GrammarPackHelper.extractSenseCount($0.extraJson) }.max() ?? 0
        let vSc =
            lemLex.filter { $0.pos == "verb" }.map { V2GrammarPackHelper.extractSenseCount($0.extraJson) }.max() ?? 0
        if fl.afterModalOrInf { return r.pos == "verb" ? 0 : 2 }
        if fl.afterNominalMod || (fl.afterPrep && !ctx.norm.hasSuffix("ing")) {
            return (r.pos == "noun" || r.pos == "adj") ? 0 : 2
        }
        if fl.afterHave || fl.afterBe { return (r.pos == "verb" && r.features.contains("V.PTCP")) ? 0 : 1 }
        if EnGrammarRules.subj3SgPron.contains(ctx.prevN) && r.features.contains("PRS;3;SG") { return 0 }
        if fl.afterSubj { return r.pos == "verb" ? 0 : 1 }
        if r.features.contains("N;PL") && (!r.features.contains("PRS;3;SG") || (r.pos == "noun" && nSc >= vSc)) {
            return 0
        }
        return r.pos == "verb" ? 0 : 1
    }

    private func inflPtcpPriority(_ r: GrammarInflRow, afterAux: Bool) -> Int {
        ((afterAux && r.features.contains("V.PTCP;PST")) || (!afterAux && r.features == "V;PST")) ? 0 : 1
    }

    private func inflLemmaSenseCount(_ r: GrammarInflRow) -> Int {
        let want = r.pos == "noun" ? "noun" : "verb"
        return helper.queryLexEn(EnGrammarRules.foldEn(r.lemma))
            .filter { $0.pos == want }
            .map { V2GrammarPackHelper.extractSenseCount($0.extraJson) }
            .max() ?? 0
    }

    private func shouldUseEnInfl(
        _ ctx: EnWordCtx, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow, fl: EnScoreFlags
    ) -> Bool {
        guard let bestLex else { return true }
        if EnGrammarRules.foldEn(bestInfl.lemma) == ctx.norm || EnGrammarRules.homographBaseGuards.contains(ctx.norm) {
            return false
        }
        let lexSc = V2GrammarPackHelper.extractSenseCount(bestLex.extraJson)
        let lexRk = bestLex.freqRank
        let lemRk = helper.queryLexEn(EnGrammarRules.foldEn(bestInfl.lemma)).map(\.freqRank).min() ?? 999_999
        if (lexRk < 3500 && lexSc >= 6 && lemRk > lexRk)
            || (Set(["prep", "conj", "det", "pron", "adv"]).contains(bestLex.pos) && lexRk <= 3000)
        {
            return false
        }
        return !isPreferredParticipialLexEn(ctx, bestLex: bestLex, lexSc: lexSc, fl: fl)
    }

    private func isPreferredParticipialLexEn(
        _ ctx: EnWordCtx, bestLex: GrammarLexRow, lexSc: Int, fl: EnScoreFlags
    ) -> Bool {
        let nomIngCtx = fl.afterNominalMod || (fl.afterPrep && !looksNominalHead(ctx.nextRaw))
        if nomIngCtx && ctx.norm.hasSuffix("ing") && (bestLex.pos == "noun" || bestLex.pos == "adj") && lexSc >= 2 {
            return true
        }
        if fl.afterNominalMod && ctx.norm.hasSuffix("ed") && bestLex.pos == "adj" && lexSc >= 2 { return true }
        return fl.afterBe && (ctx.norm.hasSuffix("ed") || ctx.norm.hasSuffix("ing"))
            && bestLex.pos == "adj" && lexSc >= 6 && ctx.nextN != "by"
    }

    private func buildFromEnInfl(_ ctx: EnWordCtx, infl: GrammarInflRow) -> UniversalEntry {
        let allLem = helper.queryLexEn(EnGrammarRules.foldEn(infl.lemma))
        let base = allLem.first(where: { $0.pos == infl.pos }) ?? allLem.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [infl.lemma]
        let unote = base?.usageNotes ?? ""
        let (fDict, fCards, fLbl) = EnGrammarRules.humanEnFeats(infl.features)
        let cards = enrichCardsEn(helper.cardsForIds(fCards), low: ctx.low, lem: infl.lemma, pos: infl.pos)
        let reading = (base != nil && infl.surf.caseInsensitiveCompare(base!.surf) == .orderedSame) ? base!.reading : ""
        let mGloss = fLbl.isEmpty ? short : "\(short) (\(fLbl))"
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: infl.lemma, pos: infl.pos, shortGloss: short,
                senses: senses, cards: cards, reading: reading, subpos: fLbl,
                morphemes: [MorphemePiece(form: ctx.raw, gloss: mGloss, role: infl.pos)],
                features: fDict, paradigm: infl.pos == "verb" ? enParadigm(infl.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote)
            )
        )
    }

    private func analyzeProductiveFallback(_ ctx: EnWordCtx, allowCompound: Bool) -> UniversalEntry? {
        if allowCompound && ctx.raw.contains("-") && !ctx.raw.hasPrefix("-") {
            let parts = ctx.raw.split(separator: "-", omittingEmptySubsequences: true).map(String.init)
            if parts.count >= 2 {
                let headEntry: UniversalEntry? =
                    parts.count <= 8
                    ? analyzeWord(
                        makeCtx(
                            raw: parts.last!, prevRaw: parts[parts.count - 2], nextRaw: ctx.nextRaw, next2Raw: "",
                            prevPos: "", isSentStart: false),
                        allowCompound: false
                    ) : nil
                let isMod =
                    looksNominalHead(ctx.nextRaw) && !(ctx.rawNfc.first?.isUppercase == true && !ctx.isSentStart)
                let outPos =
                    isMod ? "adj" : (headEntry?.pos ?? (ctx.rawNfc.first?.isUppercase == true ? "propn" : "noun"))
                let shown = Array(parts.prefix(8))
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: ctx.raw, lemma: outPos == "propn" ? ctx.raw : ctx.low, pos: outPos,
                        shortGloss: String(ctx.rawNfc.replacingOccurrences(of: "-", with: " ").prefix(20)),
                        senses: ["hyphenated compound (\(shown.joined(separator: " + ")))"],
                        cards: enrichCardsEn([], low: ctx.low, lem: ctx.low, pos: outPos),
                        subpos: "compound",
                        morphemes: shown.map { MorphemePiece(form: $0, gloss: $0.lowercased(), role: "part") },
                        meta: V2NotesConcepts(
                            extraNote: isMod ? "Pre-noun hyphenated units stay singular (a five-year-old child!)." : "")
                    )
                )
            }
        }
        let nLen = ctx.norm.utf16.count
        if nLen >= 5 && nLen <= 64 && ctx.norm.hasSuffix("ly") {
            let base2 = String(ctx.norm.dropLast(2))
            let cands = [base2, ctx.norm.hasSuffix("ily") ? String(ctx.norm.dropLast(3)) + "y" : "", base2 + "e"]
            for adjSt in cands where adjSt.utf16.count >= 3 {
                if let b = helper.queryLexEn(adjSt).first(where: { $0.pos == "adj" }) {
                    return helper.buildEntry(
                        V2EntrySpec(
                            surface: ctx.raw, lemma: ctx.low, pos: "adv",
                            shortGloss: String("\(b.shortGloss) (-ly)".prefix(20)),
                            senses: ["manner adverb from \(b.lemma) + -ly"],
                            cards: enrichCardsEn([], low: ctx.low, lem: ctx.low, pos: "adv"),
                            subpos: "-ly",
                            morphemes: [
                                MorphemePiece(form: b.lemma, gloss: b.shortGloss, role: "adj"),
                                MorphemePiece(form: "ly", gloss: "manner", role: "suffix")
                            ],
                            meta: V2NotesConcepts(extraNote: "Adverb from \(b.lemma) + -ly.")
                        )
                    )
                }
            }
        }
        return trySuffixOrCapFallback(ctx)
    }

    private func trySuffixOrCapFallback(_ ctx: EnWordCtx) -> UniversalEntry? {
        let nLen = ctx.norm.utf16.count
        if nLen >= 5 && nLen <= 64 {
            for rule in EnGrammarRules.suffixFallbacks {
                let sLen = rule.suffix.utf16.count
                guard ctx.norm.hasSuffix(rule.suffix), nLen - sLen >= 3 else { continue }
                let stem = String(ctx.norm.dropLast(rule.suffix.count))
                var cands = rule.restores.map { stem + $0 }
                let chars = Array(stem)
                if chars.count >= 4 && chars[chars.count - 1] == chars[chars.count - 2] {
                    cands.append(String(stem.dropLast()))
                }
                for cSt in cands {
                    guard let b = helper.queryLexEn(cSt).first(where: { rule.posWant.contains($0.pos) }) else {
                        continue
                    }
                    let cl = enrichCardsEn(helper.cards(rule.cardId), low: ctx.low, lem: b.lemma, pos: b.pos)
                    return helper.buildEntry(
                        V2EntrySpec(
                            surface: ctx.raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                            senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3),
                            cards: cl, subpos: rule.label,
                            morphemes: [
                                MorphemePiece(form: b.lemma, gloss: b.shortGloss, role: b.pos),
                                MorphemePiece(form: rule.suffix, gloss: rule.label, role: "suffix")
                            ],
                            features: rule.features, paradigm: b.pos == "verb" ? enParadigm(b.lemma) : [:]
                        )
                    )
                }
            }
        }
        if ctx.raw.contains(where: \.isNumber) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.raw, pos: "num",
                    shortGloss: String(ctx.rawNfc.prefix(18)), senses: ["numeric expression (\(ctx.raw))"],
                    cards: helper.cards("en:pos:propn_num"), subpos: "numeric"
                )
            )
        }
        if ctx.rawNfc.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.raw, pos: "propn",
                    shortGloss: String(ctx.rawNfc.prefix(18)), senses: ["proper name (\(ctx.raw))"],
                    cards: helper.cards("en:pos:propn_num"), subpos: "name"
                )
            )
        }
        return nil
    }
}
