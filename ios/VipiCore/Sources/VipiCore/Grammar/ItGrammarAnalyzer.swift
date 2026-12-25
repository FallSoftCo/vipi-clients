import Foundation

/// Offline Italian (`it`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class ItGrammarAnalyzer: V2GrammarAnalyzing {
    struct ItWordCtx: Sendable {
        let raw: String
        let rawNfc: String
        let low: String
        let norm: String
        let prevRaw: String
        let nextRaw: String
        let prevLow: String
        let nextLow: String
        let prevN: String
        let nextN: String
        let prevPos: String
        let isSentStart: Bool
        let inSubjCtx: Bool
        let nextIsVerb: Bool
    }

    let helper: V2GrammarPackHelper
    private let inflItCache = GrammarLRUCache<String, [GrammarInflRow]>(capacity: 1024)

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    func getInflIt(_ norm: String) -> [GrammarInflRow] {
        inflItCache.getOrLoad(norm) { helper.queryInflIt(norm) }
    }

    func usageNoteFor(_ norm: String) -> String {
        helper.firstUsageNote(helper.queryLexIt(norm))
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: ItGrammarRules.rawChunkRegex) { v, st, en in
            if GrammarTextHelpers.matchesEntire(v, regex: ItGrammarRules.punctRegex) || v == "'" || v == "’" {
                return [V2RawPiece(kind: "punct", raw: v, startUtf16: st, endUtf16: en)]
            } else if V2GrammarPackHelper.isAsciiDigits(v) {
                return [V2RawPiece(kind: "num_tok", raw: v, startUtf16: st, endUtf16: en)]
            } else if V2GrammarPackHelper.containsMatch(v, regex: ItGrammarRules.itLetterRegex) {
                return splitItalianToken(v, startU16: st)
            } else {
                return [V2RawPiece(kind: "other", raw: v, startUtf16: st, endUtf16: en)]
            }
        }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        let wIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var pieceToOrd: [Int: Int] = [:]
        for (ord, pi) in wIdxs.enumerated() { pieceToOrd[pi] = ord }
        let wNorms = wIdxs.map { ItGrammarRules.foldIt(rawPieces[$0].raw) }

        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16))
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "it:pos:propn_num"))
            default:
                let ord = pieceToOrd[pi] ?? 0
                let prevW = ord > 0 ? rawPieces[wIdxs[ord - 1]].raw : ""
                let nextW = ord + 1 < wIdxs.count ? rawPieces[wIdxs[ord + 1]].raw : ""
                let backStr = wNorms[max(0, ord - 4)..<ord].joined(separator: " ")
                let inSubj = helper.store.subjTriggers.contains(where: { backStr.contains($0) })
                tokens.append(
                    resolveItWordToken(
                        piece, prevW: prevW, nextW: nextW, inSubj: inSubj,
                        tokensSoFar: tokens, regFlags: &regFlags
                    )
                )
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let rawJoined = ItGrammarRules.foldIt(V2GrammarPackHelper.collapseWhitespace(text))
        let tokJoined = wordIdxs.map { ItGrammarRules.foldIt(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined, rawJoined: rawJoined, rawSubstringMatch: true)
        let syntax = ItGrammarSyntax(host: self)
        var constructions = syntax.detectConstructions(
            tokens: tokens, wordIdxs: wordIdxs, rawJoined: rawJoined,
            tokJoined: tokJoined, subjTriggers: helper.store.subjTriggers
        )
        let regStatus = syntax.appendRegisterIt(
            tokens: tokens, wordIdxs: wordIdxs, regFlags: regFlags, constructions: &constructions
        )
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveItWordToken(
        _ piece: V2RawPiece, prevW: String, nextW: String, inSubj: Bool,
        tokensSoFar: [UniversalToken], regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let sentStart = helper.isSentenceStart(tokensSoFar, endPuncts: ItGrammarRules.sentEndPuncts)
        let prevPos = helper.prevResolvedWordPos(tokensSoFar)
        let norm = ItGrammarRules.foldIt(piece.raw)
        var rm = helper.store.registerMarkers[norm]
        if rm != nil && norm == "dai"
            && !(sentStart || Set([",", "!", "?", "."]).contains(nextW) || looksLikeVerb(nextW))
        {
            rm = nil
        }
        let detPrev: Set<String> = ["il", "un", "questo", "quel", "ogni", "che", "del"]
        if rm != nil && (norm == "tipo" || norm == "cavolo") && detPrev.contains(prevW.lowercased()) {
            rm = nil
        }
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let ctx = makeItCtx(
            raw: piece.raw, prevRaw: prevW, nextRaw: nextW, prevPos: prevPos,
            isSentStart: sentStart, inSubjCtx: inSubj
        )
        var prim = analyzeWord(ctx, allowCompound: true)
        if prim == nil, let rm {
            prim = helper.buildEntry(
                V2EntrySpec(
                    surface: piece.raw, lemma: rm.stdEquiv, pos: "intj",
                    shortGloss: String(rm.stdEquiv.prefix(18)), senses: [rm.note],
                    cards: helper.cards("it:pos:adv"), subpos: rm.variety.lowercased(),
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

    private func makeItCtx(
        raw: String, prevRaw: String, nextRaw: String,
        prevPos: String, isSentStart: Bool, inSubjCtx: Bool
    ) -> ItWordCtx {
        let rawNfc = raw.precomposedStringWithCanonicalMapping
        let prevNfc = prevRaw.precomposedStringWithCanonicalMapping
        let nextNfc = nextRaw.precomposedStringWithCanonicalMapping
        return ItWordCtx(
            raw: raw, rawNfc: rawNfc,
            low: rawNfc.lowercased().replacingOccurrences(of: "’", with: "'"),
            norm: ItGrammarRules.foldIt(rawNfc),
            prevRaw: prevRaw, nextRaw: nextRaw,
            prevLow: prevNfc.lowercased().replacingOccurrences(of: "’", with: "'"),
            nextLow: nextNfc.lowercased().replacingOccurrences(of: "’", with: "'"),
            prevN: ItGrammarRules.foldIt(prevNfc),
            nextN: ItGrammarRules.foldIt(nextNfc),
            prevPos: prevPos, isSentStart: isSentStart,
            inSubjCtx: inSubjCtx, nextIsVerb: looksLikeVerb(nextRaw)
        )
    }

    private func splitItalianToken(_ chunk: String, startU16: Int) -> [V2RawPiece] {
        let nsChunk = chunk as NSString
        if nsChunk.length <= 8 {
            let low0 = chunk.lowercased().replacingOccurrences(of: "’", with: "'")
            if ItGrammarRules.keepWholeApos.contains(low0)
                || GrammarTextHelpers.matchesEntire(chunk, regex: ItGrammarRules.decadeAposRegex)
            {
                return [V2RawPiece(kind: "word", raw: chunk, startUtf16: startU16, endUtf16: startU16 + nsChunk.length)]
            }
        }
        var leading: [V2RawPiece] = []
        var trailingRev: [V2RawPiece] = []
        var rem = chunk
        var curStart = startU16

        while (rem as NSString).length > 1 && (rem.hasPrefix("'") || rem.hasPrefix("’")) {
            let nsRem = rem as NSString
            if nsRem.length <= 4 && GrammarTextHelpers.matchesEntire(rem, regex: ItGrammarRules.decadeAposRegex) {
                return leading + [
                    V2RawPiece(kind: "word", raw: rem, startUtf16: curStart, endUtf16: curStart + nsRem.length)
                ]
            }
            leading.append(
                V2RawPiece(kind: "punct", raw: nsRem.substring(to: 1), startUtf16: curStart, endUtf16: curStart + 1))
            curStart += 1
            rem = nsRem.substring(from: 1)
        }

        var curEnd = curStart + (rem as NSString).length
        while (rem as NSString).length > 1 && (rem.hasSuffix("'") || rem.hasSuffix("’")) {
            let nsRem = rem as NSString
            if nsRem.length <= 12 {
                let lowRem = rem.lowercased().replacingOccurrences(of: "’", with: "'")
                if ItGrammarRules.keepWholeApos.contains(lowRem) || ItGrammarRules.contrIt[lowRem] != nil
                    || lowRem == "gliel'"
                {
                    break
                }
            }
            trailingRev.append(
                V2RawPiece(
                    kind: "punct", raw: nsRem.substring(from: nsRem.length - 1), startUtf16: curEnd - 1,
                    endUtf16: curEnd)
            )
            curEnd -= 1
            rem = nsRem.substring(to: nsRem.length - 1)
        }
        return leading + splitItalianElisionChain(rem, initialStart: curStart) + trailingRev.reversed()
    }

    private func splitItalianElisionChain(_ initialRem: String, initialStart: Int) -> [V2RawPiece] {
        var middle: [V2RawPiece] = []
        var rem = initialRem
        var curStart = initialStart
        while !rem.isEmpty {
            let nsRem = rem as NSString
            if nsRem.length <= 8 {
                let lowRem = rem.lowercased().replacingOccurrences(of: "’", with: "'")
                if ItGrammarRules.keepWholeApos.contains(lowRem)
                    || GrammarTextHelpers.matchesEntire(rem, regex: ItGrammarRules.decadeAposRegex)
                {
                    middle.append(
                        V2RawPiece(kind: "word", raw: rem, startUtf16: curStart, endUtf16: curStart + nsRem.length))
                    break
                }
            }
            let probeLen = min(16, nsRem.length)
            let probe = nsRem.substring(to: probeLen)
            if let mEl = ItGrammarRules.elisionPrefixRegex.firstMatch(
                in: probe, range: NSRange(location: 0, length: probeLen)
            ), mEl.range.location == 0 && nsRem.length > mEl.range.length {
                let splitAt = mEl.range.length
                let pref = nsRem.substring(to: splitAt)
                middle.append(V2RawPiece(kind: "word", raw: pref, startUtf16: curStart, endUtf16: curStart + splitAt))
                curStart += splitAt
                rem = nsRem.substring(from: splitAt)
                if V2GrammarPackHelper.isAsciiDigits(rem) {
                    middle.append(
                        V2RawPiece(
                            kind: "num_tok", raw: rem, startUtf16: curStart,
                            endUtf16: curStart + (rem as NSString).length)
                    )
                    break
                }
                continue
            }
            middle.append(V2RawPiece(kind: "word", raw: rem, startUtf16: curStart, endUtf16: curStart + nsRem.length))
            break
        }
        return middle
    }

    func itParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = [:]
            for (surf, feats) in helper.queryVerbInflections(lemma, limit: 0) {
                let ps = Set(feats.split(separator: ";").map(String.init))
                if out["1s_pres"] == nil && ps.isSuperset(of: ["V", "IND", "PRS", "1", "SG"]) {
                    out["1s_pres"] = surf
                } else if out["3s_pres"] == nil && ps.isSuperset(of: ["V", "IND", "PRS", "3", "SG"]) {
                    out["3s_pres"] = surf
                } else if out["1p_pres"] == nil && ps.isSuperset(of: ["V", "IND", "PRS", "1", "PL"]) {
                    out["1p_pres"] = surf
                } else if out["1s_impf"] == nil && ps.isSuperset(of: ["V", "IND", "PST", "IPFV", "1", "SG"]) {
                    out["1s_impf"] = surf
                } else if out["1s_fut"] == nil && ps.isSuperset(of: ["V", "IND", "FUT", "1", "SG"]) {
                    out["1s_fut"] = surf
                } else if out["3s_sbjv"] == nil && ps.isSuperset(of: ["V", "SBJV", "PRS", "3", "SG"]) {
                    out["3s_sbjv"] = surf
                } else if out["participle"] == nil && ps.contains("V.PTCP") && ps.contains("PST")
                    && !ps.contains("FEM") && !ps.contains("PL")
                {
                    out["participle"] = surf
                }
            }
            return out
        }
    }

    func looksLikeVerb(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let nfc = wordRaw.precomposedStringWithCanonicalMapping
        let low = nfc.lowercased().replacingOccurrences(of: "’", with: "'")
        if ItGrammarRules.essereForms[low] != nil || ItGrammarRules.avereForms[low] != nil { return true }
        let trimmed = low.hasSuffix("'") ? String(low.dropLast()) : low
        let wn = ItGrammarRules.foldIt(trimmed)
        if ItGrammarRules.verbLookalikesIt.contains(wn) { return true }
        if ItGrammarRules.nonVerbLookalikesIt.contains(low) { return false }
        let infl = getInflIt(wn)
        if infl.contains(where: { $0.pos == "verb" && !$0.features.contains("V.PTCP") }) {
            let lex = helper.queryLexIt(wn)
            if lex.isEmpty || lex[0].pos == "verb" { return true }
        }
        return false
    }

    func isParticipleSurface(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let nfc = wordRaw.precomposedStringWithCanonicalMapping
        let low = nfc.lowercased()
        let wn = ItGrammarRules.foldIt(nfc)
        if ItGrammarRules.knownParticiplesIt.contains(low) { return true }
        if getInflIt(wn).contains(where: { $0.features.contains("V.PTCP") && $0.features.contains("PST") }) {
            return true
        }
        guard wn.count >= 4, let lastC = wn.last, Set<Character>(["a", "i", "e"]).contains(lastC) else { return false }
        return getInflIt(String(wn.dropLast()) + "o").contains(where: {
            $0.features.contains("V.PTCP") && $0.features.contains("PST")
        })
    }

    func enrichCardsIt(_ initial: [UniversalCard], low: String, lem: String, pos: String) -> [UniversalCard] {
        var cards = initial
        let ln = ItGrammarRules.foldIt(lem)
        if (ln == "essere" || ln == "avere") && (pos == "aux" || pos == "verb"),
            let c = helper.store.cards["it:aux:essere_avere"],
            !cards.contains(where: { $0.cardId == c.cardId })
        {
            cards.insert(c, at: 0)
        }
        if !cards.isEmpty { return cards }
        return helper.cards(defaultItCardId(low: low, pos: pos))
    }

    private func defaultItCardId(low: String, pos: String) -> String {
        let dirClitics: Set<String> = [
            "mi", "m'", "ti", "t'", "si", "s'", "vi", "v'", "lo", "la", "li", "le", "gli", "l'"
        ]
        if Set(["non", "mai", "niente", "nulla", "nessuno", "mica"]).contains(low) { return "it:neg:non_mica" }
        if pos == "pron" {
            if low == "ci" || low == "c'" { return "it:clitic:ci" }
            if low == "ne" || low == "n'" { return "it:clitic:ne" }
            return dirClitics.contains(low) ? "it:clitic:direct_indirect" : "it:pron:tu_lei"
        }
        return defaultNonPronItCardId(low: low, pos: pos)
    }

    private func defaultNonPronItCardId(low: String, pos: String) -> String {
        switch pos {
        case "det": return Set(["un", "uno", "una", "un'", "l'"]).contains(low) ? "it:elision:art" : "it:det:core"
        case "prep": return "it:prep:core"
        case "conj", "conj_sub": return "it:conj:core"
        case "adj": return "it:pos:adj"
        case "adv", "part", "intj": return "it:pos:adv"
        case "propn", "num": return "it:pos:propn_num"
        case "verb":
            return ["are", "ere", "ire", "rre"].contains(where: low.hasSuffix) ? "it:form:NFIN" : "it:tense:PRS"
        case "aux": return "it:tense:PRS"
        default: return "it:pos:noun"
        }
    }

    private func analyzeWord(_ ctx: ItWordCtx, allowCompound: Bool) -> UniversalEntry? {
        if let e = ItGrammarDisambiguator(host: self).resolveClosedOrClitic(ctx) { return e }
        if let e = analyzeLexOrInflIt(ctx) { return e }
        return analyzeProductiveIt(ctx, allowCompound: allowCompound)
    }

    private func analyzeLexOrInflIt(_ ctx: ItWordCtx) -> UniversalEntry? {
        let letters = ctx.rawNfc.filter(\.isLetter)
        let isAllUpper = !letters.isEmpty && letters.allSatisfy(\.isUppercase)
        if !ctx.isSentStart && ctx.rawNfc.count >= 2 && ctx.rawNfc.first?.isUppercase == true
            && !isAllUpper && ctx.low != "lei"
        {
            return buildCapitalizedEntryIt(ctx)
        }
        if ctx.norm.count >= 3 && ctx.norm.count <= 64
            && ["ar", "er", "ir"].contains(where: ctx.norm.hasSuffix)
            && helper.queryLexIt(ctx.norm).isEmpty,
            let b = helper.queryLexIt(ctx.norm + "e").first(where: { $0.pos == "verb" })
        {
            let outPos = (Set(["potere", "dovere", "volere"]).contains(b.lemma) && ctx.nextIsVerb) ? "aux" : "verb"
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: b.lemma, pos: outPos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3),
                    cards: helper.cards("it:form:NFIN"), subpos: "apoc. infinitive",
                    features: ["form": "inf", "apocope": "yes"],
                    paradigm: itParadigm(b.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes, extraNote: "Apocopated infinitive of \(b.lemma).",
                        extraConcepts: ["it:elision_apocope"]
                    )
                )
            )
        }
        return resolveScoredItLexInfl(ctx)
    }

    private func buildCapitalizedEntryIt(_ ctx: ItWordCtx) -> UniversalEntry {
        if ctx.low == "stato"
            && Set(["lo", "uno", "questo", "dello", "nello", "allo", "dallo", "sullo"]).contains(ctx.prevLow)
        {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "stato", pos: "noun", shortGloss: "state / nation",
                    senses: ["sovereign state / government"], cards: helper.cards("it:pos:noun"),
                    features: ["gen": "m"]
                )
            )
        }
        let b = helper.queryLexIt(ctx.norm).first(where: {
            $0.pos == "propn" || $0.surf.first?.isUppercase == true
        })
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: b?.lemma ?? ctx.raw, pos: "propn",
                shortGloss: String((b?.shortGloss ?? ctx.rawNfc).prefix(18)),
                senses: b.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 2) }
                    ?? ["proper name (\(ctx.raw))"],
                cards: helper.cards("it:pos:propn_num"), reading: b?.reading ?? "", subpos: "name"
            )
        )
    }

    private func resolveScoredItLexInfl(_ ctx: ItWordCtx) -> UniversalEntry? {
        let afterNom = isAfterNominalCtxIt(ctx)
        let afterAux = isAfterAuxIt(ctx)
        let bestLex = helper.queryLexIt(ctx.norm).min { a, b in
            let aKey = (
                a.surf.lowercased() == ctx.low ? 0 : 1,
                (afterNom && (a.pos == "noun" || a.pos == "adj")) ? 0 : 1,
                (ctx.prevPos == "noun" && a.pos == "adj") ? 0 : 1,
                a.freqRank
            )
            let bKey = (
                b.surf.lowercased() == ctx.low ? 0 : 1,
                (afterNom && (b.pos == "noun" || b.pos == "adj")) ? 0 : 1,
                (ctx.prevPos == "noun" && b.pos == "adj") ? 0 : 1,
                b.freqRank
            )
            return aKey < bKey
        }
        var bestInfl = getInflIt(ctx.norm).min { a, b in
            let aKey = (
                a.surf.lowercased() == ctx.low ? 0 : 1,
                itInflPosPri(a, prevPos: ctx.prevPos, afterNom: afterNom, afterAux: afterAux),
                itInflMoodPri(a, inSubjCtx: ctx.inSubjCtx)
            )
            let bKey = (
                b.surf.lowercased() == ctx.low ? 0 : 1,
                itInflPosPri(b, prevPos: ctx.prevPos, afterNom: afterNom, afterAux: afterAux),
                itInflMoodPri(b, inSubjCtx: ctx.inSubjCtx)
            )
            return aKey < bKey
        }
        if shouldProbeAgreedParticipleIt(bestLex: bestLex, bestInfl: bestInfl, afterNom: afterNom, afterAux: afterAux),
            let ag = tryAgreedParticipleIt(raw: ctx.raw, norm: ctx.norm)
        {
            bestInfl = ag
        }
        if (bestLex == nil && bestInfl == nil) || ItGrammarRules.encliticFastTails.contains(where: ctx.norm.hasSuffix),
            let enc = ItGrammarSyntax(host: self).trySplitEnclitics(raw: ctx.raw, norm: ctx.norm)
        {
            return enc
        }
        return chooseBetweenItInflAndLex(
            ctx: ctx, bestLex: bestLex, bestInfl: bestInfl, afterNom: afterNom, afterAux: afterAux
        )
    }

    private func isAfterNominalCtxIt(_ ctx: ItWordCtx) -> Bool {
        ItGrammarRules.contrIt[ctx.prevLow] != nil
            || Set(["det", "contraction", "num"]).contains(ctx.prevPos)
            || (ctx.prevPos == "prep" && !["are", "ere", "ire", "rre"].contains(where: ctx.low.hasSuffix))
            || (ctx.prevPos == "adj" && ItGrammarRules.apocopeAdjDet[ctx.prevLow] != nil)
    }

    private func isAfterAuxIt(_ ctx: ItWordCtx) -> Bool {
        ItGrammarRules.essereForms[ctx.prevLow] != nil || ItGrammarRules.avereForms[ctx.prevLow] != nil
            || Set(["venne", "vennero", "viene", "vengono", "gia", "mai", "appena"]).contains(ctx.prevN)
    }

    private func shouldProbeAgreedParticipleIt(
        bestLex: GrammarLexRow?, bestInfl: GrammarInflRow?, afterNom: Bool, afterAux: Bool
    ) -> Bool {
        if !afterAux && afterNom { return false }
        let badInfl =
            bestInfl == nil
            || (afterAux && !(bestInfl?.features.contains("V.PTCP") ?? false))
            || (bestInfl?.pos == "verb"
                && !["are", "ere", "ire", "rre"].contains(where: (bestInfl?.lemma ?? "").hasSuffix))
        return badInfl && (afterAux || bestLex == nil || bestInfl?.pos == "verb")
    }

    private func itInflPosPri(_ r: GrammarInflRow, prevPos: String, afterNom: Bool, afterAux: Bool) -> Int {
        if afterNom && !afterAux { return (r.pos == "noun" || r.pos == "adj") ? 0 : 2 }
        if prevPos == "noun" && !afterAux && r.pos == "adj" { return 0 }
        if afterAux { return (r.pos == "verb" && r.features.contains("V.PTCP")) ? 0 : 1 }
        return r.pos == "verb" ? 0 : 1
    }

    private func itInflMoodPri(_ r: GrammarInflRow, inSubjCtx: Bool) -> Int {
        if inSubjCtx && r.features.contains("SBJV") { return 0 }
        if ["IND", "NFIN", "V.CVB", "V.PTCP"].contains(where: r.features.contains) || r.pos == "noun" || r.pos == "adj"
        {
            return 0
        }
        return 1
    }

    private func chooseBetweenItInflAndLex(
        ctx: ItWordCtx, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow?,
        afterNom: Bool, afterAux: Bool
    ) -> UniversalEntry? {
        if let bestInfl,
            shouldPreferItInfl(ctx: ctx, bestLex: bestLex, bestInfl: bestInfl, afterNom: afterNom, afterAux: afterAux)
        {
            return buildFromItInfl(ctx: ctx, infl: bestInfl)
        }
        guard let bestLex else { return nil }
        var fDict: [String: String] = Set(["m", "f"]).contains(bestLex.subpos) ? ["gen": bestLex.subpos] : [:]
        var initCards: [UniversalCard] = []
        var fLbl = bestLex.subpos
        if bestLex.pos == "verb", let bestInfl, bestInfl.surf.lowercased() == ctx.low {
            let (fd2, fc2, fl2) = ItGrammarRules.humanItFeats(bestInfl.features)
            fDict = fd2
            fLbl = fl2
            initCards = helper.cardsForIds(fc2)
        }
        let cards = enrichCardsIt(initCards, low: ctx.low, lem: bestLex.lemma, pos: bestLex.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: bestLex.lemma, pos: bestLex.pos, shortGloss: bestLex.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(bestLex.senses, limit: 3), cards: cards,
                reading: bestLex.reading, subpos: fLbl, features: fDict,
                paradigm: bestLex.pos == "verb" ? itParadigm(bestLex.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: bestLex.usageNotes, extraNote: bestLex.preferredNote, registerTag: bestLex.register
                )
            )
        )
    }

    private func shouldPreferItInfl(
        ctx: ItWordCtx, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow,
        afterNom: Bool, afterAux: Bool
    ) -> Bool {
        guard bestInfl.surf.lowercased() == ctx.low || ctx.norm == ctx.low else { return false }
        guard let bestLex else { return true }
        let exactLex = bestLex.surf.lowercased() == ctx.low
        if isPreferredNominalLexIt(
            bestLex: bestLex, exactLex: exactLex, prevPos: ctx.prevPos, afterNom: afterNom, afterAux: afterAux)
        {
            return false
        }
        if ctx.norm != ctx.low && !exactLex { return true }
        if afterAux && bestInfl.features.contains("V.PTCP") { return true }
        let closedPos: Set<String> = ["prep", "conj", "det", "pron", "adv", "intj", "num"]
        let commonExactNoun = bestLex.pos == "noun" && exactLex && bestLex.freqRank < 1500 && !afterAux
        return bestInfl.surf.caseInsensitiveCompare(bestInfl.lemma) != .orderedSame
            && !closedPos.contains(bestLex.pos) && !commonExactNoun
    }

    private func isPreferredNominalLexIt(
        bestLex: GrammarLexRow, exactLex: Bool, prevPos: String, afterNom: Bool, afterAux: Bool
    ) -> Bool {
        guard exactLex && Set(["noun", "adj", "num"]).contains(bestLex.pos) else { return false }
        if afterNom { return true }
        if prevPos == "adj" && bestLex.pos == "noun" && bestLex.freqRank < 6000 { return true }
        return bestLex.pos == "noun" && bestLex.freqRank < 800 && !afterAux && !Set(["pron", "adv"]).contains(prevPos)
    }

    private func buildFromItInfl(ctx: ItWordCtx, infl: GrammarInflRow) -> UniversalEntry {
        let lem = infl.lemma == "metterci" ? "mettere" : infl.lemma
        let lemRows = helper.queryLexIt(ItGrammarRules.foldIt(lem))
        let base = lemRows.first(where: { $0.pos == infl.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? lem
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [lem]
        let unote = base?.usageNotes ?? ""
        let (fDict, fCards, rawLbl) = ItGrammarRules.humanItFeats(infl.features)
        let fLbl: String
        if (infl.pos == "noun" || infl.pos == "adj") && rawLbl.isEmpty {
            fLbl = infl.features.contains("PL") ? "pl" : (infl.features.contains("FEM") ? "f" : "")
        } else {
            fLbl = rawLbl
        }
        let cards = enrichCardsIt(helper.cardsForIds(fCards), low: ctx.low, lem: lem, pos: infl.pos)
        let isModalAux =
            infl.pos == "verb"
            && Set(["potere", "dovere", "volere", "stare", "venire"]).contains(lem)
            && (ctx.nextIsVerb || isParticipleSurface(ctx.nextRaw))
        let extraC: [String] =
            fDict["form"] == "ptcp"
            ? ["it:passato_prossimo_aux"]
            : (fDict["mood"] == "subj" ? ["it:congiuntivo_triggers"] : [])
        let reading =
            (base != nil && infl.surf.caseInsensitiveCompare(base!.surf) == .orderedSame)
            ? base!.reading : ""
        let mGloss = !fLbl.isEmpty ? "\(short) (\(fLbl))" : short
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: lem, pos: isModalAux ? "aux" : infl.pos, shortGloss: short,
                senses: senses, cards: cards, reading: reading, subpos: fLbl,
                morphemes: [MorphemePiece(form: ctx.raw, gloss: mGloss, role: infl.pos)],
                features: fDict, paradigm: infl.pos == "verb" ? itParadigm(lem) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote,
                    conceptPos: infl.pos, extraConcepts: extraC
                )
            )
        )
    }

    private func tryAgreedParticipleIt(raw: String, norm: String) -> GrammarInflRow? {
        guard norm.count >= 4 && norm.count <= 64, let lastC = norm.last,
            Set<Character>(["a", "i", "e"]).contains(lastC)
        else { return nil }
        let syn =
            lastC == "a"
            ? "V.PTCP;PST;FEM;SG"
            : (lastC == "i" ? "V.PTCP;PST;MASC;PL" : "V.PTCP;PST;FEM;PL")
        guard
            let hit = getInflIt(String(norm.dropLast()) + "o").first(where: {
                $0.pos == "verb" && $0.features.contains("V.PTCP") && $0.features.contains("PST")
                    && ["are", "ere", "ire", "rre"].contains(where: $0.lemma.hasSuffix)
            })
        else { return nil }
        return GrammarInflRow(surf: raw, lemma: hit.lemma, pos: "verb", features: syn)
    }

    private func analyzeProductiveIt(_ ctx: ItWordCtx, allowCompound: Bool) -> UniversalEntry? {
        if allowCompound && ctx.raw.contains("-") && !ctx.raw.hasPrefix("-") {
            let parts = ctx.raw.split(separator: "-", omittingEmptySubsequences: true).map(String.init)
            if parts.count >= 2 {
                let hp: UniversalEntry? =
                    parts.count <= 8
                    ? analyzeWord(
                        makeItCtx(
                            raw: parts.last!, prevRaw: parts[parts.count - 2], nextRaw: ctx.nextRaw,
                            prevPos: "", isSentStart: false, inSubjCtx: false
                        ),
                        allowCompound: false
                    ) : nil
                let outPos = hp?.pos ?? (ctx.rawNfc.first?.isUppercase == true ? "propn" : "adj")
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: ctx.raw, lemma: outPos == "propn" ? ctx.raw : ctx.low, pos: outPos,
                        shortGloss: String(ctx.rawNfc.replacingOccurrences(of: "-", with: " ").prefix(18)),
                        senses: ["compound (\(parts.prefix(8).joined(separator: " + ")))"],
                        cards: enrichCardsIt([], low: ctx.low, lem: ctx.low, pos: outPos), subpos: "compound"
                    )
                )
            }
        }
        if ctx.norm.count >= 7 && ctx.norm.count <= 64 && ctx.norm.hasSuffix("mente") && ctx.rawNfc.count > 5 {
            let stM = String(ctx.norm.dropLast(5))
            let cands = [stM.hasSuffix("a") ? String(stM.dropLast()) + "o" : "", stM + "e", stM]
            for adjC in cands where adjC.count >= 3 {
                if let b = helper.queryLexIt(adjC).first(where: { $0.pos == "adj" }) {
                    return helper.buildEntry(
                        V2EntrySpec(
                            surface: ctx.raw, lemma: ctx.low, pos: "adv",
                            shortGloss: String("\(b.shortGloss) (-ly)".prefix(18)),
                            senses: ["adverb from \(b.lemma) + -mente"],
                            cards: enrichCardsIt([], low: ctx.low, lem: ctx.low, pos: "adv"),
                            subpos: "-mente",
                            morphemes: [
                                MorphemePiece(form: String(ctx.rawNfc.dropLast(5)), gloss: b.shortGloss, role: "adj"),
                                MorphemePiece(form: "mente", gloss: "-ly", role: "suffix")
                            ]
                        )
                    )
                }
            }
        }
        if ctx.norm.count >= 7 && ctx.norm.count <= 64
            && ["issimo", "issima", "issimi", "issime"].contains(where: ctx.norm.hasSuffix)
        {
            let stS = String(ctx.norm.dropLast(6))
            for addV in ["o", "e", "a"] {
                if let b = helper.queryLexIt(stS + addV).first(where: { $0.pos == "adj" || $0.pos == "adv" }) {
                    return helper.buildEntry(
                        V2EntrySpec(
                            surface: ctx.raw, lemma: b.lemma, pos: b.pos,
                            shortGloss: String("very \(b.shortGloss)".prefix(18)),
                            senses: ["absolute superlative of \(b.lemma)"],
                            cards: enrichCardsIt([], low: ctx.low, lem: b.lemma, pos: b.pos),
                            subpos: "superlative", features: ["deg": "abs_sup"]
                        )
                    )
                }
            }
        }
        return analyzeAgreementOrLoanIt(ctx)
    }

    private func analyzeAgreementOrLoanIt(_ ctx: ItWordCtx) -> UniversalEntry? {
        if ctx.norm.count >= 4 && ctx.norm.count <= 64, let lastC = ctx.norm.last,
            Set<Character>(["i", "e", "a", "o"]).contains(lastC)
        {
            for (stC, fdC, slblC) in buildItAgreementCandidates(ctx.norm) {
                if let b = helper.queryLexIt(stC).first(where: { $0.pos == "noun" || $0.pos == "adj" }) {
                    return helper.buildEntry(
                        V2EntrySpec(
                            surface: ctx.raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                            senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3),
                            cards: enrichCardsIt([], low: ctx.low, lem: b.lemma, pos: b.pos),
                            subpos: slblC, features: fdC,
                            meta: V2NotesConcepts(
                                extraNote: "Inflected form (\(slblC)) of \(b.lemma).",
                                extraConcepts: [fdC["num"] == "pl" ? "core:plural" : "core:gender"]
                            )
                        )
                    )
                }
            }
            if Set<Character>(["a", "i", "e"]).contains(lastC),
                let ag = tryAgreedParticipleIt(raw: ctx.raw, norm: ctx.norm)
            {
                let (fD, fC, fL) = ItGrammarRules.humanItFeats(ag.features)
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: ctx.raw, lemma: ag.lemma, pos: "verb", shortGloss: ag.lemma,
                        senses: ["participle of \(ag.lemma)"],
                        cards: enrichCardsIt(helper.cardsForIds(fC), low: ctx.low, lem: ag.lemma, pos: "verb"),
                        subpos: fL, features: fD
                    )
                )
            }
        }
        if ctx.rawNfc.first?.isUppercase == true {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.raw, pos: "propn",
                    shortGloss: String(ctx.rawNfc.prefix(18)),
                    senses: ["proper name (\(ctx.raw))"], cards: helper.cards("it:pos:propn_num"), subpos: "name"
                )
            )
        }
        let loans: Set<String> = [
            "ex", "habitat", "show", "leader", "team", "club", "web", "media", "record", "partner", "test"
        ]
        guard loans.contains(ctx.low) else { return nil }
        let lp = ctx.low == "ex" ? "adj" : "noun"
        return helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: ctx.low, pos: lp, shortGloss: ctx.low,
                senses: ["invariant loanword (\(ctx.low))"],
                cards: helper.cards(lp == "adj" ? "it:pos:adj" : "it:pos:noun"), subpos: "invariant"
            )
        )
    }

    private func buildItAgreementCandidates(_ norm: String) -> [(String, [String: String], String)] {
        var out: [(String, [String: String], String)] = []
        if norm.hasSuffix("chi") {
            out.append((String(norm.dropLast(3)) + "co", ["num": "pl", "gen": "m"], "m.pl"))
        } else if norm.hasSuffix("che") {
            out.append((String(norm.dropLast(3)) + "ca", ["num": "pl", "gen": "f"], "f.pl"))
        } else if norm.hasSuffix("ghi") {
            out.append((String(norm.dropLast(3)) + "go", ["num": "pl", "gen": "m"], "m.pl"))
        } else if norm.hasSuffix("ghe") {
            out.append((String(norm.dropLast(3)) + "ga", ["num": "pl", "gen": "f"], "f.pl"))
        }
        let base = String(norm.dropLast())
        switch norm.last {
        case "i":
            out.append((base + "o", ["num": "pl", "gen": "m"], "m.pl"))
            out.append((base + "e", ["num": "pl"], "pl"))
            out.append((base + "io", ["num": "pl", "gen": "m"], "m.pl"))
            out.append((base + "a", ["num": "pl", "gen": "m"], "m.pl"))
        case "e":
            out.append((base + "a", ["num": "pl", "gen": "f"], "f.pl"))
            out.append((base + "o", ["num": "pl", "gen": "f"], "f.pl"))
        case "a":
            out.append((base + "o", ["num": "sg", "gen": "f"], "f.sg"))
        default:
            break
        }
        return out
    }
}
