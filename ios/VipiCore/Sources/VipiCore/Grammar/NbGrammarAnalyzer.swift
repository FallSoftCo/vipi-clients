import Foundation

/// Offline Norwegian Bokmål (`nb` / `no`) grammar & concept-graph analyzer backed by
/// `vipi-grammar-db-2`.
final class NbGrammarAnalyzer: V2GrammarAnalyzing {
    private static let somClauseHintsNb: Set<String> = [
        "jeg", "du", "han", "hun", "vi", "dere", "de", "det", "man", "ikke", "ofte", "alltid", "aldri"
    ]
    private static let omSubjHintsNb: Set<String> = [
        "jeg", "du", "han", "hun", "vi", "dere", "de", "det", "den", "man", "ikke"
    ]
    private static let harPtcpHintsNb: Set<String> = [
        "vært", "hatt", "blitt", "fått", "gått", "sett", "gjort", "sagt", "lagt", "kommet",
        "skrevet", "sendt", "tatt", "gitt", "lest", "ikke", "ofte", "alltid", "aldri",
        "allerede", "også", "bare", "jo", "vel", "nok"
    ]
    private static let detAdjHintsNb: Set<String> = [
        "store", "nye", "gamle", "første", "siste", "fleste", "beste", "mange", "andre",
        "samme", "hele", "norske", "egen", "egne", "annen", "annet", "flere"
    ]
    private static let afterDetNb: Set<String> = [
        "en", "ei", "et", "den", "det", "de", "denne", "dette", "disse", "min", "mi", "mitt", "mine",
        "din", "di", "ditt", "dine", "sin", "si", "sitt", "sine", "hans", "hennes", "vår", "vårt", "våre",
        "deres", "mange", "flere", "alle", "ingen", "hver", "i", "på", "til", "fra", "med", "av", "om", "for"
    ]
    private static let afterAuxNb: Set<String> = [
        "har", "hadde", "er", "var", "blir", "ble", "kan", "kunne", "vil", "ville",
        "skal", "skulle", "må", "måtte", "å"
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func nbLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 600, useColloquialOrder: true)
    }

    private func nbInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: NbGrammarRules.tokenRegexNb) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: NbGrammarRules.punctRegex) {
                kind = "punct"
            } else if V2GrammarPackHelper.containsMatch(v, regex: NbGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "nb:pos:propn_num"))
            default:
                let wi = p2w[pi] ?? 0
                let prevRaw = wi > 0 ? rawPieces[wordIdxs[wi - 1]].raw : ""
                let nextRaw = wi + 1 < wordIdxs.count ? rawPieces[wordIdxs[wi + 1]].raw : ""
                let rm = helper.store.registerMarkers[NbGrammarRules.foldNbPhrase(piece.raw)]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim = analyzeWord(piece.raw, prevRaw: prevRaw, nextRaw: nextRaw)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let wToks = tokens.filter { $0.kind == "word" }
        let joined = wToks.map { NbGrammarRules.foldNbPhrase($0.raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let constructions = NbGrammarRules.detectConstructions(tokens: tokens, wToks: wToks)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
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
        if NbGrammarRules.modalParticlesNb.contains(low) {
            push("nb:part:modal", front: true)
        } else if ["ikke", "aldri", "ingen", "ingenting"].contains(low) {
            push("nb:neg:ikke", front: true)
        } else if ["en", "ei", "et"].contains(low) && pos == "det" {
            push("nb:art:indef", front: true)
        } else if low == "å" && pos == "part" {
            push("nb:form:NFIN", front: true)
        } else if pos == "aux" {
            push("nb:aux:modal", front: true)
        }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push("nb:prep:core")
        case "conj", "conj_sub": push("nb:conj:core")
        case "pron": push("nb:pron:core")
        case "det": push("nb:det:core")
        case "adj": push("nb:pos:adj")
        case "adv", "part", "intj": push("nb:pos:adv")
        case "propn", "num": push("nb:pos:propn_num")
        case "verb": push(low.hasSuffix("r") ? "nb:tense:PRS" : "nb:form:NFIN")
        default: push("nb:pos:noun")
        }
        return out
    }

    private func splitCompound(_ norm: String) -> (pieces: [(String, GrammarLexRow)], defSuf: String)? {
        for ds in ["ene", "en", "et", "a"] where norm.count >= 8 && norm.hasSuffix(ds) {
            let cand = String(norm.dropLast(ds.count))
            if cand.count >= 6, let res = dpSplit(cand) { return (res, ds) }
        }
        guard let res = dpSplit(norm) else { return nil }
        return (res, "")
    }

    private func dpSplit(_ norm: String) -> [(String, GrammarLexRow)]? {
        let chars = Array(norm)
        let n = chars.count
        guard (6...34).contains(n) else { return nil }
        var scores = [Double](repeating: -1e9, count: n + 1)
        var prevIdx = [Int](repeating: -1, count: n + 1)
        var pSub = [String?](repeating: nil, count: n + 1)
        var pRow = [GrammarLexRow?](repeating: nil, count: n + 1)
        scores[0] = 0.0
        let contentPos: Set<String> = ["noun", "adj", "verb"]
        for i in 0..<n {
            if scores[i] <= -1e8 { continue }
            for len in stride(from: min(16, n - i), through: 3, by: -1) {
                let sub = String(chars[i..<(i + len)])
                guard let top = nbLex(sub).first(where: { contentPos.contains($0.pos) && $0.freqRank < 85_000 }) else {
                    continue
                }
                let sc = Double(len * len) * 1.4 + (top.pos == "noun" ? 1.6 : 0.0)
                if scores[i] + sc > scores[i + len] {
                    scores[i + len] = scores[i] + sc
                    prevIdx[i + len] = i
                    pSub[i + len] = sub
                    pRow[i + len] = top
                }
                let end = i + len + 1
                if end < n && (chars[i + len] == "s" || chars[i + len] == "e") && scores[i] + sc - 0.5 > scores[end] {
                    scores[end] = scores[i] + sc - 0.5
                    prevIdx[end] = i
                    pSub[end] = sub
                    pRow[end] = top
                }
            }
        }
        if scores[n] <= -1e8 { return nil }
        var out: [(String, GrammarLexRow)] = []
        var cur = n
        while cur > 0 {
            let prev = prevIdx[cur]
            guard prev >= 0, let sub = pSub[cur], let row = pRow[cur] else { return nil }
            out.append((sub, row))
            cur = prev
        }
        out.reverse()
        return (2...5).contains(out.count) ? out : nil
    }

    private func tryNbMorphFallback(_ raw: String, norm: String) -> UniversalEntry? {
        if norm.hasPrefix("kjempe") && norm.count >= 9 {
            let tail = String(norm.dropFirst(6))
            let direct = nbLex(tail)
            let tRows =
                !direct.isEmpty
                ? direct : ((tail.hasSuffix("t") || tail.hasSuffix("e")) ? nbLex(String(tail.dropLast(1))) : [])
            if let b = tRows.first {
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: norm, pos: b.pos, shortGloss: String("super \(b.shortGloss)".prefix(18)),
                        senses: ["kjempe- (‘giant / super’) + \(b.lemma) (\(b.shortGloss))"],
                        cards: helper.cards("nb:pos:compound"), subpos: "kjempe- intensifier",
                        morphemes: [
                            MorphemePiece(form: "kjempe", gloss: "super / giant", role: "prefix"),
                            MorphemePiece(form: String(raw.dropFirst(6)), gloss: b.shortGloss, role: b.pos)
                        ],
                        features: ["compound": "yes", "register": "colloquial"],
                        meta: V2NotesConcepts(
                            extraNote: "Productive Norwegian intensifier prefix kjempe- + \(b.lemma).",
                            extraConcepts: ["nb:compound_nouns"]
                        )
                    )
                )
            }
        }
        if let e = tryNbGenOrSPassive(raw, norm: norm) { return e }
        for rule in NbGrammarRules.morphRulesNb {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 3 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            for rep in rule.reps {
                guard let b = nbLex(st + rep).first(where: { rule.wantPos.contains($0.pos) }) else { continue }
                let isVPast = b.pos == "verb" && rule.suffix == "et"
                let useCid =
                    isVPast ? "nb:tense:PST" : ((b.pos == "verb" && rule.suffix == "er") ? "nb:tense:PRS" : rule.cardId)
                let useFd = isVPast ? ["tense": "past"] : rule.features
                let lbl = isVPast ? "past" : rule.subpos
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos,
                        shortGloss: useFd["def"] != nil ? String("the \(b.shortGloss)".prefix(18)) : b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses), cards: helper.cards(useCid), subpos: lbl,
                        morphemes: [
                            MorphemePiece(
                                form: String(raw.dropLast(rule.suffix.count)), gloss: b.shortGloss, role: b.pos),
                            MorphemePiece(form: String(raw.suffix(rule.suffix.count)), gloss: lbl, role: "suffix")
                        ],
                        features: useFd,
                        meta: V2NotesConcepts(
                            extraNote: "\(b.lemma) + -\(rule.suffix) (\(lbl)).",
                            extraConcepts: useFd["def"] != nil ? ["nb:double_definiteness"] : []
                        )
                    )
                )
            }
        }
        return nil
    }

    private func tryNbGenOrSPassive(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4, norm.hasSuffix("s"), !norm.hasSuffix("ss") else { return nil }
        let stem = String(norm.dropLast(1))
        if let stInfl = nbInfl(stem).first(where: { $0.pos == "noun" }) {
            let b = nbLex(NbGrammarRules.foldNb(stInfl.lemma)).first
            let shortBase = b?.shortGloss ?? stInfl.lemma
            var feats = ["case": "gen"]
            if stInfl.features.contains("DEF") { feats["def"] = "def" }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: stInfl.lemma, pos: "noun", shortGloss: String("\(shortBase)’s".prefix(18)),
                    senses: ["genitive/possessive -s of \(stInfl.lemma)"], cards: helper.cards("nb:case:GEN_S"),
                    subpos: "def gen (-s)",
                    morphemes: [
                        MorphemePiece(form: String(raw.dropLast(1)), gloss: shortBase, role: "noun"),
                        MorphemePiece(form: "s", gloss: "’s (gen.)", role: "clitic")
                    ],
                    features: feats,
                    meta: V2NotesConcepts(
                        extraNote: "Norwegian possessive -s on \(stInfl.lemma) (no apostrophe!).",
                        extraConcepts: ["nb:double_definiteness"]
                    )
                )
            )
        }
        guard let b = nbLex(stem).first(where: { ["noun", "propn", "verb"].contains($0.pos) }) else { return nil }
        if b.pos == "verb" {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: String("be \(b.shortGloss)".prefix(18)),
                    senses: ["synthetic -s passive of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards("nb:voice:s_pass"),
                    subpos: "-s passive",
                    morphemes: [
                        MorphemePiece(form: String(raw.dropLast(1)), gloss: b.shortGloss, role: "verb"),
                        MorphemePiece(form: "s", gloss: "passive", role: "suffix")
                    ],
                    features: ["voice": "pass"],
                    meta: V2NotesConcepts(
                        extraNote: "Synthetic Norwegian -s passive of \(b.lemma).", extraConcepts: ["nb:s_passive_bli"]
                    )
                )
            )
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: String("\(b.shortGloss)’s".prefix(18)),
                senses: ["genitive/possessive -s of \(b.lemma)"], cards: helper.cards("nb:case:GEN_S"),
                subpos: "gen (-s)",
                morphemes: [
                    MorphemePiece(form: String(raw.dropLast(1)), gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: "s", gloss: "’s (gen.)", role: "clitic")
                ],
                features: ["case": "gen"],
                meta: V2NotesConcepts(extraNote: "Norwegian possessive -s on \(b.lemma) (no apostrophe!).")
            )
        )
    }

    private func analyzeWord(_ raw: String, prevRaw: String, nextRaw: String) -> UniversalEntry? {
        let low = NbGrammarRules.foldNb(raw)
        let prevLow = NbGrammarRules.foldNb(prevRaw)
        let nextLow = NbGrammarRules.foldNb(nextRaw)

        if let e = analyzeContextFunc(raw, low: low, prevLow: prevLow, nextLow: nextLow) { return e }
        if let e = analyzeAuxOrClosed(raw, low: low, nextRaw: nextRaw, nextLow: nextLow) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, prevRaw: prevRaw, prevLow: prevLow) { return e }
        if low.hasPrefix("kjempe") && low.count >= 9 {
            if let e = tryNbMorphFallback(raw, norm: low) { return e }
        }
        if let e = tryCompound(raw, low: low) { return e }
        if let e = tryNbMorphFallback(raw, norm: low) { return e }

        if raw.first?.isUppercase == true {
            let gl = String(raw.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw))"], cards: helper.cards("nb:pos:propn_num"),
                    subpos: "name", morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
                )
            )
        }
        return nil
    }

    private func analyzeContextFunc(_ raw: String, low: String, prevLow: String, nextLow: String) -> UniversalEntry? {
        if low == "går" && prevLow != "i" {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "gå", pos: "verb", shortGloss: "goes / walks",
                    senses: ["present tense of gå (‘to go / walk’)"], cards: helper.cards("nb:tense:PRS"),
                    subpos: "pres", morphemes: [MorphemePiece(form: raw, gloss: "goes", role: "verb")],
                    features: ["tense": "pres"]
                )
            )
        }
        if low == "si" && (["å", "kan", "vil", "skal", "må", "bare"].contains(prevLow) || nextLow == "ifra") {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "si", pos: "verb", shortGloss: "say / tell",
                    senses: ["infinitive/imperative of si (‘to say / tell’)"], cards: helper.cards("nb:form:NFIN"),
                    subpos: "inf/imp", morphemes: [MorphemePiece(form: raw, gloss: "say", role: "verb")],
                    features: ["form": "inf"]
                )
            )
        }
        if low == "som" {
            let nxtIsClause =
                NbGrammarRules.auxFormsNb[nextLow] != nil || Self.somClauseHintsNb.contains(nextLow)
                || nbInfl(nextLow).contains { $0.pos == "verb" && !$0.features.contains("IMP") }
            let sp = nxtIsClause ? "conj_sub" : "prep"
            let unote = helper.firstUsageNote(nbLex("som"))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "som", pos: sp, shortGloss: sp == "conj_sub" ? "who / which" : "as / like",
                    senses: [sp == "conj_sub" ? "relative pronoun ‘who/which/that’" : "preposition ‘as / like’"],
                    cards: helper.cards(sp == "conj_sub" ? "nb:pron:core" : "nb:prep:core"),
                    subpos: sp == "conj_sub" ? "rel" : "",
                    morphemes: [MorphemePiece(form: raw, gloss: sp == "conj_sub" ? "who/which" : "as/like", role: sp)],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: sp == "conj_sub" ? ["core:relative_clause"] : []
                    )
                )
            )
        }
        if low == "om" && Self.omSubjHintsNb.contains(nextLow) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "om", pos: "conj_sub", shortGloss: "whether / if",
                    senses: ["subordinating conjunction ‘whether / if’"], cards: helper.cards("nb:conj:core"),
                    subpos: "if/whether", morphemes: [MorphemePiece(form: raw, gloss: "if/whether", role: "conj_sub")]
                )
            )
        }
        return nil
    }

    private func analyzeAuxOrClosed(_ raw: String, low: String, nextRaw: String, nextLow: String) -> UniversalEntry? {
        if let a = NbGrammarRules.auxFormsNb[low] {
            var ap = a.pos
            if low == "har" || low == "hadde" {
                let nxtPtcp =
                    Self.harPtcpHintsNb.contains(nextLow) || nbInfl(nextLow).contains { $0.features.contains("V.PTCP") }
                if !nxtPtcp { ap = "verb" }
            }
            let cid: String
            if a.features["tense"] == "past" {
                cid = "nb:tense:PST"
            } else if a.features["form"] == "ptcp" {
                cid = "nb:form:PTCP"
            } else if a.features["form"] == "inf" {
                cid = "nb:form:NFIN"
            } else {
                cid = "nb:tense:PRS"
            }
            let unote = helper.firstUsageNote(nbLex(a.lemma))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: a.lemma, pos: ap, shortGloss: a.gloss,
                    senses: ["\(a.lemma) — \(a.subpos)"], cards: enrichCards(helper.cards(cid), low: low, pos: ap),
                    subpos: a.subpos, morphemes: [MorphemePiece(form: raw, gloss: a.gloss, role: ap)],
                    features: a.features,
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, conceptPos: "verb",
                        extraConcepts: a.lemma == "bli" ? ["nb:s_passive_bli"] : []
                    )
                )
            )
        }
        if let c = NbGrammarRules.closedExactNb[low] {
            var cp = c.pos
            var clem = c.lemma
            if ["det", "den", "de", "dette", "disse"].contains(low) {
                if isNbDetContext(nextRaw: nextRaw, nextLow: nextLow) {
                    cp = "det"
                    clem = (low == "dette" || low == "disse") ? "denne" : "den"
                } else {
                    cp = "pron"
                    clem = ["de", "dette", "disse"].contains(low) ? low : "den"
                }
            }
            let unote = helper.firstUsageNote(nbLex(NbGrammarRules.foldNb(clem)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: clem, pos: cp, shortGloss: c.gloss,
                    senses: ["\(c.gloss) (\(clem))"], cards: enrichCards([], low: low, pos: cp),
                    subpos: c.subpos, morphemes: [MorphemePiece(form: raw, gloss: c.gloss, role: cp)],
                    features: c.subpos.isEmpty ? [:] : ["role": c.subpos],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: NbGrammarRules.modalParticlesNb.contains(low) ? ["nb:modal_particles"] : []
                    )
                )
            )
        }
        return nil
    }

    private func isNbDetContext(nextRaw: String, nextLow: String) -> Bool {
        guard !nextRaw.isEmpty, NbGrammarRules.auxFormsNb[nextLow] == nil else { return false }
        if let cl = NbGrammarRules.closedExactNb[nextLow], cl.pos == "adj" || cl.pos == "num" { return true }
        if Self.detAdjHintsNb.contains(nextLow) { return true }
        if NbGrammarRules.closedExactNb[nextLow] != nil { return false }
        let nxtL = nbLex(nextLow)
        if let first = nxtL.first, ["adj", "noun", "num"].contains(first.pos) { return true }
        let nxtI = nbInfl(nextLow)
        return nxtI.contains { $0.pos == "adj" || $0.pos == "noun" } && !nxtI.contains { $0.pos == "verb" }
    }

    private func analyzeLexOrInfl(_ raw: String, low: String, prevRaw: String, prevLow: String) -> UniversalEntry? {
        let afterDet = Self.afterDetNb.contains(prevLow)
        let afterAux = Self.afterAuxNb.contains(prevLow)
        let lexAll = nbLex(low)
        let bestLex = lexAll.first
        if raw.first?.isUppercase == true, !prevRaw.isEmpty, let pr = lexAll.first(where: { $0.pos == "propn" }) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: pr.lemma, pos: "propn", shortGloss: pr.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(pr.senses), cards: helper.cards("nb:pos:propn_num"),
                    reading: pr.reading, subpos: "name",
                    morphemes: [MorphemePiece(form: raw, gloss: pr.shortGloss, role: "propn")]
                )
            )
        }
        let bestInfl = pickBestNbInfl(
            low: low, prevRaw: prevRaw, bestLex: bestLex, afterAux: afterAux, afterDet: afterDet)
        if let bi = bestInfl, shouldUseNbInfl(bestLex: bestLex, bestInfl: bi, afterAux: afterAux, afterDet: afterDet) {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if let bl = bestLex { return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl) }
        return nil
    }

    private func pickBestNbInfl(
        low: String, prevRaw: String, bestLex: GrammarLexRow?, afterAux: Bool, afterDet: Bool
    ) -> GrammarInflRow? {
        var inflAll = nbInfl(low)
        if !inflAll.isEmpty, let bl = bestLex, ["noun", "adj", "adv", "propn"].contains(bl.pos), !prevRaw.isEmpty {
            inflAll = inflAll.filter { !($0.pos == "verb" && $0.features.contains("IMP")) }
        }
        func key(_ r: GrammarInflRow) -> (Int, Int, Int, Int, Int) {
            (
                (afterAux && r.pos == "verb") ? 0 : ((afterDet && (r.pos == "noun" || r.pos == "adj")) ? 0 : 1),
                (r.features.contains("DEF") || r.features.contains("PASS")) ? 0 : 1,
                (r.pos == "verb" && r.features.contains("IMP")) ? 1 : 0,
                nbLex(NbGrammarRules.foldNb(r.lemma)).first?.freqRank ?? 999_999,
                r.pos == "verb" ? 0 : 1
            )
        }
        return inflAll.min { key($0) < key($1) }
    }

    private func shouldUseNbInfl(
        bestLex: GrammarLexRow?, bestInfl: GrammarInflRow, afterAux: Bool, afterDet: Bool
    ) -> Bool {
        if afterDet, let bl = bestLex, bl.pos == "noun" || bl.pos == "adj" { return false }
        guard let bl = bestLex else { return true }
        if afterAux && bestInfl.pos == "verb" { return true }
        if bestInfl.surf.lowercased() == bestInfl.lemma.lowercased() { return false }
        if bestInfl.features.contains("DEF") || bestInfl.features.contains("PASS") { return true }
        return !["prep", "conj", "det", "pron", "adv", "intj"].contains(bl.pos)
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let lemLex = nbLex(NbGrammarRules.foldNb(row.lemma))
        let base = lemLex.first(where: { $0.pos == row.pos }) ?? lemLex.first
        let fr = NbGrammarRules.humanNbFeats(row.features, surf: raw)
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        let extraC =
            fr.features["def"] == "def"
            ? ["nb:double_definiteness"] : (fr.features["voice"] == "pass" ? ["nb:s_passive_bli"] : [])
        let reading = (base != nil && row.surf.lowercased() == base!.surf.lowercased()) ? base!.reading : ""
        let senses = base.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [row.lemma]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos,
                shortGloss: (fr.features["def"] == "def" && row.pos == "noun")
                    ? String("the \(short)".prefix(18)) : short,
                senses: senses, cards: enrichCards(helper.cardsForIds(fr.cardIds), low: low, pos: row.pos),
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
        var fDict: [String: String] = ["en", "ei", "et", "ei/en"].contains(row.subpos) ? ["gen": row.subpos] : [:]
        var cards: [UniversalCard] = []
        var fLbl = row.subpos
        if row.pos == "verb", let bi = bestInfl {
            let fr = NbGrammarRules.humanNbFeats(bi.features, surf: raw)
            fDict = fr.features
            cards = helper.cardsForIds(fr.cardIds)
            fLbl = fr.label
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCards(cards, low: low, pos: row.pos), reading: row.reading, subpos: fLbl,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)], features: fDict,
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes, extraNote: row.preferredNote,
                    extraConcepts: row.pos == "noun" ? ["nb:double_definiteness"] : []
                )
            )
        )
    }

    private func tryCompound(_ raw: String, low: String) -> UniversalEntry? {
        guard let (pieces, defSuf) = splitCompound(low), let firstPiece = pieces.first, let lastPiece = pieces.last
        else { return nil }
        let head = lastPiece.1
        var morphs = pieces.map { MorphemePiece(form: $0.0, gloss: $0.1.shortGloss, role: $0.1.pos) }
        if !defSuf.isEmpty { morphs.append(MorphemePiece(form: defSuf, gloss: "the (def.)", role: "suffix")) }
        var cids = ["nb:pos:compound"]
        if !defSuf.isEmpty {
            let defCid: String
            switch defSuf {
            case "ene": defCid = "nb:art:def_pl"
            case "et": defCid = "nb:art:def_et"
            case "a": defCid = "nb:art:def_a"
            default: defCid = "nb:art:def_en"
            }
            cids.append(defCid)
        }
        var fd: [String: String] = ["compound": "yes"]
        if !defSuf.isEmpty { fd["def"] = "def" }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: defSuf.isEmpty ? low : String(low.dropLast(defSuf.count)), pos: "noun",
                shortGloss: String("\(firstPiece.1.shortGloss) \(head.shortGloss)".prefix(18)),
                senses: pieces.map { "\($0.0): \($0.1.shortGloss)" }, cards: helper.cardsForIds(cids),
                subpos: "compound\(defSuf.isEmpty ? "" : " +def")", morphemes: morphs, features: fd,
                meta: V2NotesConcepts(
                    extraNote:
                        "Compound: \(pieces.map(\.0).joined(separator: " + "))\(defSuf.isEmpty ? "" : " + -\(defSuf)")",
                    extraConcepts: ["nb:compound_nouns"]
                )
            )
        )
    }
}
