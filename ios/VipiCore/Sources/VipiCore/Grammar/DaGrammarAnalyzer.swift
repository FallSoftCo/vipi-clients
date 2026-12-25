import Foundation

/// Offline Danish (`da`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class DaGrammarAnalyzer: V2GrammarAnalyzing {
    private static let commonInfDa: Set<String> = [
        "være", "have", "blive", "gøre", "gå", "komme", "se", "sige", "tage", "give", "få",
        "bo", "læse", "lære", "arbejde", "spise", "hjælpe", "købe", "rejse", "skrive", "lave"
    ]
    private static let atSubjBlockDa: Set<String> = [
        "jeg", "du", "han", "hun", "vi", "de", "det", "den", "der", "man", "ikke",
        "alle", "flere", "mange", "ingen", "en", "et"
    ]
    private static let derVerbsDa: Set<String> = [
        "ikke", "findes", "står", "ligger", "kommer", "går", "bor", "arbejder", "sker", "gives"
    ]
    private static let harPtcpHintsDa: Set<String> = [
        "været", "haft", "blevet", "fået", "gået", "set", "gjort", "sagt", "lagt", "kommet",
        "skrevet", "sendt", "taget", "givet", "ikke", "ofte", "altid", "aldrig", "allerede",
        "også", "lige", "jo", "vel", "nok"
    ]
    private static let detAdjHintsDa: Set<String> = [
        "store", "nye", "gamle", "første", "sidste", "fleste", "bedste", "mange", "andre",
        "samme", "hele", "danske", "egen", "egne", "anden", "andet", "flere"
    ]
    private static let afterDetDa: Set<String> = [
        "en", "et", "den", "det", "de", "denne", "dette", "disse", "min", "mit", "mine",
        "din", "dit", "dine", "sin", "sit", "sine", "hans", "hendes", "vores", "deres",
        "mange", "flere", "alle", "ingen", "hver", "hvert", "i", "på", "til", "fra", "med", "af", "om", "for"
    ]
    private static let afterAuxDa: Set<String> = [
        "har", "havde", "er", "var", "bliver", "blev", "kan", "kunne", "vil", "ville",
        "skal", "skulle", "må", "måtte", "at"
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func daLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 600, useColloquialOrder: true)
    }

    private func daInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: DaGrammarRules.tokenRegexDa) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: DaGrammarRules.punctRegex) {
                kind = "punct"
            } else if V2GrammarPackHelper.containsMatch(v, regex: DaGrammarRules.letterRegex) {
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "da:pos:propn_num"))
            default:
                let wi = p2w[pi] ?? 0
                let prevRaw = wi > 0 ? rawPieces[wordIdxs[wi - 1]].raw : ""
                let nextRaw = wi + 1 < wordIdxs.count ? rawPieces[wordIdxs[wi + 1]].raw : ""
                let pnorm = DaGrammarRules.foldDaPhrase(piece.raw)
                var rm = helper.store.registerMarkers[pnorm]
                if rm != nil && pnorm == "na" && piece.raw.lowercased() != "nå" { rm = nil }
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
        let joined = wToks.map { DaGrammarRules.foldDaPhrase($0.raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let constructions = DaGrammarRules.detectConstructions(tokens: tokens, wToks: wToks)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func looksLikeInfinitive(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let wn = DaGrammarRules.foldDa(wordRaw)
        if Self.commonInfDa.contains(wn) { return true }
        return daLex(wn).contains { $0.pos == "verb" }
            || daInfl(wn).contains { $0.pos == "verb" && $0.features.contains("NFIN") }
    }

    private func enrichCards(_ base: [UniversalCard], low: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        if DaGrammarRules.modalParticlesDa.contains(low) {
            push("da:part:modal", front: true)
        } else if ["ikke", "aldrig", "ingen", "intet"].contains(low) {
            push("da:neg:ikke", front: true)
        } else if (low == "en" || low == "et") && pos == "det" {
            push("da:art:indef", front: true)
        } else if pos == "aux" {
            push("da:aux:modal", front: true)
        }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push("da:prep:core")
        case "conj", "conj_sub": push("da:conj:core")
        case "pron": push("da:pron:core")
        case "det": push("da:det:core")
        case "adj": push("da:pos:adj")
        case "adv", "part", "intj": push("da:pos:adv")
        case "propn", "num": push("da:pos:propn_num")
        case "verb": push(low.hasSuffix("r") ? "da:tense:PRS" : "da:form:NFIN")
        default: push("da:pos:noun")
        }
        return out
    }

    private func splitCompound(_ norm: String) -> (pieces: [(String, GrammarLexRow)], defSuf: String)? {
        for ds in ["ene", "rne", "en", "et"] where norm.count >= 8 && norm.hasSuffix(ds) {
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
                guard let top = daLex(sub).first(where: { contentPos.contains($0.pos) && $0.freqRank < 85_000 }) else {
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

    private func tryDaMorphFallback(_ raw: String, norm: String) -> UniversalEntry? {
        if let e = tryDaGenOrSPassive(raw, norm: norm) { return e }
        for rule in DaGrammarRules.morphRulesDa {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 3 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            for rep in rule.reps {
                guard let b = daLex(st + rep).first(where: { rule.wantPos.contains($0.pos) }) else { continue }
                let useCid = (b.pos == "verb" && rule.suffix == "er") ? "da:tense:PRS" : rule.cardId
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos,
                        shortGloss: rule.features["def"] != nil
                            ? String("the \(b.shortGloss)".prefix(18)) : b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses), cards: helper.cards(useCid),
                        subpos: rule.subpos,
                        morphemes: [
                            MorphemePiece(
                                form: String(raw.dropLast(rule.suffix.count)), gloss: b.shortGloss, role: b.pos),
                            MorphemePiece(
                                form: String(raw.suffix(rule.suffix.count)), gloss: rule.subpos, role: "suffix")
                        ],
                        features: rule.features,
                        meta: V2NotesConcepts(
                            extraNote: "\(b.lemma) + -\(rule.suffix) (\(rule.subpos)).",
                            extraConcepts: rule.features["def"] != nil ? ["da:suffixed_definite"] : []
                        )
                    )
                )
            }
        }
        return nil
    }

    private func tryDaGenOrSPassive(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4, norm.hasSuffix("s"), !norm.hasSuffix("ss") else { return nil }
        let stem = String(norm.dropLast(1))
        if let stInfl = daInfl(stem).first(where: { $0.pos == "noun" }) {
            let b = daLex(DaGrammarRules.foldDa(stInfl.lemma)).first
            let shortBase = b?.shortGloss ?? stInfl.lemma
            var feats = ["case": "gen"]
            if stInfl.features.contains("DEF") { feats["def"] = "def" }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: stInfl.lemma, pos: "noun", shortGloss: String("\(shortBase)’s".prefix(18)),
                    senses: ["genitive/possessive -s of \(stInfl.lemma)"], cards: helper.cards("da:case:GEN_S"),
                    subpos: "def gen (-s)",
                    morphemes: [
                        MorphemePiece(form: String(raw.dropLast(1)), gloss: shortBase, role: "noun"),
                        MorphemePiece(form: "s", gloss: "’s (gen.)", role: "clitic")
                    ],
                    features: feats,
                    meta: V2NotesConcepts(
                        extraNote: "Danish possessive -s on \(stInfl.lemma) (no apostrophe!).",
                        extraConcepts: ["da:suffixed_definite"]
                    )
                )
            )
        }
        guard let b = daLex(stem).first(where: { ["noun", "propn", "verb"].contains($0.pos) }) else { return nil }
        if b.pos == "verb" {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: "verb", shortGloss: String("be \(b.shortGloss)".prefix(18)),
                    senses: ["synthetic -s passive of \(b.lemma) (\(b.shortGloss))"],
                    cards: helper.cards("da:voice:s_pass"),
                    subpos: "-s passive",
                    morphemes: [
                        MorphemePiece(form: String(raw.dropLast(1)), gloss: b.shortGloss, role: "verb"),
                        MorphemePiece(form: "s", gloss: "passive", role: "suffix")
                    ],
                    features: ["voice": "pass"],
                    meta: V2NotesConcepts(
                        extraNote: "Synthetic Danish -s passive of \(b.lemma).", extraConcepts: ["da:s_passive_bli"]
                    )
                )
            )
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: String("\(b.shortGloss)’s".prefix(18)),
                senses: ["genitive/possessive -s of \(b.lemma)"], cards: helper.cards("da:case:GEN_S"),
                subpos: "gen (-s)",
                morphemes: [
                    MorphemePiece(form: String(raw.dropLast(1)), gloss: b.shortGloss, role: b.pos),
                    MorphemePiece(form: "s", gloss: "’s (gen.)", role: "clitic")
                ],
                features: ["case": "gen"],
                meta: V2NotesConcepts(extraNote: "Danish possessive -s on \(b.lemma) (no apostrophe!).")
            )
        )
    }

    private func analyzeWord(_ raw: String, prevRaw: String, nextRaw: String) -> UniversalEntry? {
        let low = DaGrammarRules.foldDa(raw)
        let prevLow = DaGrammarRules.foldDa(prevRaw)
        let nextLow = DaGrammarRules.foldDa(nextRaw)

        if let e = analyzeContextFunc(
            raw, low: low, prevRaw: prevRaw, prevLow: prevLow, nextRaw: nextRaw, nextLow: nextLow)
        {
            return e
        }
        if let e = analyzeAuxOrClosed(raw, low: low, nextRaw: nextRaw, nextLow: nextLow) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, prevRaw: prevRaw, prevLow: prevLow) { return e }
        if let e = tryCompound(raw, low: low) { return e }
        if let e = tryDaMorphFallback(raw, norm: low) { return e }

        if raw.first?.isUppercase == true {
            let gl = String(raw.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw))"], cards: helper.cards("da:pos:propn_num"),
                    subpos: "name", morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
                )
            )
        }
        return nil
    }

    private func analyzeContextFunc(
        _ raw: String, low: String, prevRaw: String, prevLow: String, nextRaw: String, nextLow: String
    ) -> UniversalEntry? {
        if low == "at" { return analyzeDaAt(raw, nextRaw: nextRaw, nextLow: nextLow) }
        if low == "der" { return analyzeDaDer(raw, prevRaw: prevRaw, nextLow: nextLow) }
        if low == "som" { return analyzeDaSom(raw, nextLow: nextLow) }
        if raw == "I" && !prevRaw.isEmpty {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "I", pos: "pron", shortGloss: "you all (2pl)",
                    senses: ["2nd-person plural subject pronoun I (always capitalized in Danish!)"],
                    cards: helper.cards("da:pron:core"), subpos: "2pl",
                    morphemes: [MorphemePiece(form: raw, gloss: "you all", role: "pron")],
                    features: ["per": "2", "num": "pl"],
                    meta: V2NotesConcepts(
                        extraNote: "Capitalized I = plural ‘you all’ (distinct from lowercase preposition i ‘in’!)."
                    )
                )
            )
        }
        if low == "ved" && ["jeg", "du", "han", "hun", "vi", "de", "man", "det"].contains(prevLow) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "vide", pos: "verb", shortGloss: "know",
                    senses: ["present tense of vide (‘to know’)"], cards: helper.cards("da:tense:PRS"),
                    subpos: "pres", morphemes: [MorphemePiece(form: raw, gloss: "know", role: "verb")],
                    features: ["tense": "pres"]
                )
            )
        }
        return nil
    }

    private func analyzeDaAt(_ raw: String, nextRaw: String, nextLow: String) -> UniversalEntry {
        let isInf = looksLikeInfinitive(nextRaw) && !Self.atSubjBlockDa.contains(nextLow)
        let ap = isInf ? "part" : "conj_sub"
        let unote = helper.firstUsageNote(daLex("at"))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "at", pos: ap, shortGloss: isInf ? "to (inf.)" : "that",
                senses: [isInf ? "infinitive marker at before verb" : "subordinating conjunction ‘that’"],
                cards: helper.cards(isInf ? "da:form:NFIN" : "da:conj:core"),
                subpos: isInf ? "inf marker" : "sub conj",
                morphemes: [MorphemePiece(form: raw, gloss: isInf ? "to" : "that", role: ap)],
                features: isInf ? ["form": "inf"] : [:],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func analyzeDaDer(_ raw: String, prevRaw: String, nextLow: String) -> UniversalEntry {
        let nxtIsV =
            DaGrammarRules.auxFormsDa[nextLow] != nil || Self.derVerbsDa.contains(nextLow)
            || daInfl(nextLow).contains { $0.pos == "verb" && !$0.features.contains("IMP") }
        let dp = (nxtIsV || prevRaw.isEmpty) ? "pron" : "adv"
        let unote = helper.firstUsageNote(daLex("der"))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "der", pos: dp, shortGloss: dp == "pron" ? "there (is) / who" : "there",
                senses: [
                    dp == "pron" ? "expletive ‘there’ or subject relative pronoun ‘who/which’" : "place adverb ‘there’"
                ],
                cards: helper.cards(dp == "pron" ? "da:pron:core" : "da:pos:adv"),
                subpos: dp == "pron" ? "expl/rel" : "place",
                morphemes: [MorphemePiece(form: raw, gloss: dp == "pron" ? "there/who" : "there", role: dp)],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func analyzeDaSom(_ raw: String, nextLow: String) -> UniversalEntry {
        let somSubj: Set<String> = ["jeg", "du", "han", "hun", "vi", "de", "man", "ikke", "der"]
        let nxtIsV =
            DaGrammarRules.auxFormsDa[nextLow] != nil || somSubj.contains(nextLow)
            || daInfl(nextLow).contains { $0.pos == "verb" && !$0.features.contains("IMP") }
        let sp = nxtIsV ? "pron" : "prep"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "som", pos: sp, shortGloss: sp == "pron" ? "who / which" : "as / like",
                senses: [sp == "pron" ? "relative pronoun ‘who/which/that’" : "preposition ‘as / like’"],
                cards: helper.cards(sp == "pron" ? "da:pron:core" : "da:prep:core"), subpos: sp == "pron" ? "rel" : "",
                morphemes: [MorphemePiece(form: raw, gloss: sp == "pron" ? "who/which" : "as/like", role: sp)],
                meta: V2NotesConcepts(extraConcepts: sp == "pron" ? ["core:relative_clause"] : [])
            )
        )
    }

    private func analyzeAuxOrClosed(_ raw: String, low: String, nextRaw: String, nextLow: String) -> UniversalEntry? {
        if let a = DaGrammarRules.auxFormsDa[low] {
            var ap = a.pos
            if low == "har" || low == "havde" {
                let nxtPtcp =
                    Self.harPtcpHintsDa.contains(nextLow) || daInfl(nextLow).contains { $0.features.contains("V.PTCP") }
                if !nxtPtcp { ap = "verb" }
            }
            let cid: String
            if a.features["tense"] == "past" {
                cid = "da:tense:PST"
            } else if a.features["form"] == "ptcp" {
                cid = "da:form:PTCP"
            } else if a.features["form"] == "inf" {
                cid = "da:form:NFIN"
            } else {
                cid = "da:tense:PRS"
            }
            let unote = helper.firstUsageNote(daLex(a.lemma))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: a.lemma, pos: ap, shortGloss: a.gloss,
                    senses: ["\(a.lemma) — \(a.subpos)"], cards: enrichCards(helper.cards(cid), low: low, pos: ap),
                    subpos: a.subpos, morphemes: [MorphemePiece(form: raw, gloss: a.gloss, role: ap)],
                    features: a.features,
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, conceptPos: "verb",
                        extraConcepts: a.lemma == "blive" ? ["da:s_passive_bli"] : []
                    )
                )
            )
        }
        if let c = DaGrammarRules.closedExactDa[low] {
            var cp = c.pos
            var clem = c.lemma
            if low == "det" || low == "den" || low == "de" {
                if isDaDetContext(nextRaw: nextRaw, nextLow: nextLow) {
                    cp = "det"
                    clem = "den"
                } else {
                    cp = "pron"
                    clem = low
                }
            }
            let unote = helper.firstUsageNote(daLex(DaGrammarRules.foldDa(clem)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: clem, pos: cp, shortGloss: c.gloss,
                    senses: ["\(c.gloss) (\(clem))"], cards: enrichCards([], low: low, pos: cp),
                    subpos: c.subpos, morphemes: [MorphemePiece(form: raw, gloss: c.gloss, role: cp)],
                    features: c.subpos.isEmpty ? [:] : ["role": c.subpos],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: DaGrammarRules.modalParticlesDa.contains(low) ? ["da:modal_particles"] : []
                    )
                )
            )
        }
        return nil
    }

    private func isDaDetContext(nextRaw: String, nextLow: String) -> Bool {
        guard !nextRaw.isEmpty, DaGrammarRules.auxFormsDa[nextLow] == nil else { return false }
        if let cl = DaGrammarRules.closedExactDa[nextLow], cl.pos == "adj" || cl.pos == "num" { return true }
        if Self.detAdjHintsDa.contains(nextLow) { return true }
        if DaGrammarRules.closedExactDa[nextLow] != nil { return false }
        let nxtL = daLex(nextLow)
        if let first = nxtL.first, ["adj", "noun", "num"].contains(first.pos) { return true }
        let nxtI = daInfl(nextLow)
        return nxtI.contains { $0.pos == "adj" || $0.pos == "noun" } && !nxtI.contains { $0.pos == "verb" }
    }

    private func analyzeLexOrInfl(_ raw: String, low: String, prevRaw: String, prevLow: String) -> UniversalEntry? {
        let afterDet = Self.afterDetDa.contains(prevLow)
        let afterAux = Self.afterAuxDa.contains(prevLow)
        let bestLex = daLex(low).first
        let bestInfl = pickBestDaInfl(
            low: low, prevRaw: prevRaw, bestLex: bestLex, afterAux: afterAux, afterDet: afterDet)
        if let bi = bestInfl, shouldUseDaInfl(bestLex: bestLex, bestInfl: bi, afterAux: afterAux, afterDet: afterDet) {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if let bl = bestLex { return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl) }
        return nil
    }

    private func pickBestDaInfl(
        low: String, prevRaw: String, bestLex: GrammarLexRow?, afterAux: Bool, afterDet: Bool
    ) -> GrammarInflRow? {
        var inflAll = daInfl(low)
        if !inflAll.isEmpty, let bl = bestLex, ["noun", "adj", "adv", "propn"].contains(bl.pos), !prevRaw.isEmpty {
            inflAll = inflAll.filter { !($0.pos == "verb" && $0.features.contains("IMP")) }
        }
        func key(_ r: GrammarInflRow) -> (Int, Int, Int, Int) {
            (
                (afterAux && r.pos == "verb") ? 0 : ((afterDet && (r.pos == "noun" || r.pos == "adj")) ? 0 : 1),
                (r.features.contains("DEF") || r.features.contains("PASS")) ? 0 : 1,
                (r.pos == "verb" && r.features.contains("IMP")) ? 1 : 0,
                r.pos == "verb" ? 0 : 1
            )
        }
        return inflAll.min { key($0) < key($1) }
    }

    private func shouldUseDaInfl(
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
        let lemLex = daLex(DaGrammarRules.foldDa(row.lemma))
        let base = lemLex.first(where: { $0.pos == row.pos }) ?? lemLex.first
        let fr = DaGrammarRules.humanDaFeats(row.features, surf: raw)
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        let extraC =
            fr.features["def"] == "def"
            ? ["da:suffixed_definite"] : (fr.features["voice"] == "pass" ? ["da:s_passive_bli"] : [])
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
        var fDict: [String: String] = (row.subpos == "en" || row.subpos == "et") ? ["gen": row.subpos] : [:]
        var cards: [UniversalCard] = []
        var fLbl = row.subpos
        if row.pos == "verb", let bi = bestInfl {
            let fr = DaGrammarRules.humanDaFeats(bi.features, surf: raw)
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
                    extraConcepts: row.pos == "noun" ? ["da:suffixed_definite"] : []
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
        var cids = ["da:pos:compound"]
        if !defSuf.isEmpty && helper.store.cards["da:art:def_en"] != nil {
            cids.append(
                (defSuf == "ene" || defSuf == "rne")
                    ? "da:art:def_pl" : (defSuf == "et" ? "da:art:def_et" : "da:art:def_en"))
        }
        var fd: [String: String] = ["compound": "yes"]
        if !defSuf.isEmpty { fd["def"] = "def" }
        if head.subpos == "en" || head.subpos == "et" { fd["gen"] = head.subpos }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: defSuf.isEmpty ? low : String(low.dropLast(defSuf.count)), pos: "noun",
                shortGloss: String("\(firstPiece.1.shortGloss) \(head.shortGloss)".prefix(18)),
                senses: pieces.map { "\($0.0): \($0.1.shortGloss)" }, cards: helper.cardsForIds(cids),
                subpos: "compound\(defSuf.isEmpty ? "" : " +def")", morphemes: morphs, features: fd,
                meta: V2NotesConcepts(
                    extraNote:
                        "Compound: \(pieces.map(\.0).joined(separator: " + "))\(defSuf.isEmpty ? "" : " + -\(defSuf)")",
                    extraConcepts: ["da:compound_nouns"]
                )
            )
        )
    }
}
