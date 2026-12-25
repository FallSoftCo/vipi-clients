import Foundation

/// Offline Romanian (`ro`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class RoGrammarAnalyzer: V2GrammarAnalyzing {
    private static let possArtWords: Set<String> = [
        "al", "a", "ai", "ale", "cel", "cea", "cei", "cele", "celui", "celei", "celor"
    ]
    private static let peDomNexts: Set<String> = [
        "mine", "tine", "el", "ea", "noi", "voi", "ei", "ele", "cine", "cineva", "nimeni", "care", "dumneavoastră"
    ]
    private static let peDomPrevs: Set<String> = [
        "văd", "aștept", "caut", "cunosc", "iubesc", "ajut", "întreb", "sun", "chem", "îl", "o", "îi", "le", "mă", "te"
    ]
    private static let commonPtcps: Set<String> = [
        "fost", "avut", "facut", "mers", "venit", "spus", "zis", "dat", "luat", "vazut", "scris",
        "citit", "vorbit", "putut", "vrut", "stiut", "gasit", "uitat", "intors", "intamplat",
        "cumparat", "terminat", "inceput"
    ]
    private static let commonInfs: Set<String> = [
        "fi", "avea", "vrea", "putea", "face", "merge", "veni", "spune", "vorbi", "sti", "da",
        "lua", "vedea", "scrie", "citi"
    ]
    private static let aInfPrevs: Set<String> = ["de", "pentru", "fără", "în", "spre", "până", "după", "înainte"]
    private static let oPrepPrevs: Set<String> = [
        "în", "la", "cu", "de", "din", "pe", "pentru", "prin", "spre", "fără", "după", "ca"
    ]
    private static let roAuxPrevs: Set<String> = [
        "am", "ai", "a", "ați", "au", "fost", "aș", "ar", "voi", "vei", "va", "vom", "veți", "vor"
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func roLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 600, useColloquialOrder: true)
    }

    private func roInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: RoGrammarRules.rawChunkRegexRo) { v, st, en in
            if GrammarTextHelpers.matchesEntire(v, regex: RoGrammarRules.punctRegex) {
                return [V2RawPiece(kind: "punct", raw: v, startUtf16: st, endUtf16: en)]
            }
            if V2GrammarPackHelper.containsMatch(v, regex: RoGrammarRules.letterRegex) {
                return self.splitRomanianToken(v, startU16: st)
            }
            if V2GrammarPackHelper.isAsciiDigits(v) {
                return [V2RawPiece(kind: "num_tok", raw: v, startUtf16: st, endUtf16: en)]
            }
            return [V2RawPiece(kind: "other", raw: v, startUtf16: st, endUtf16: en)]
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "ro:pos:propn_num"))
            default:
                let wi = p2w[pi] ?? 0
                let prevRaw = wi > 0 ? rawPieces[wordIdxs[wi - 1]].raw : ""
                let nextRaw = wi + 1 < wordIdxs.count ? rawPieces[wordIdxs[wi + 1]].raw : ""
                let norm = RoGrammarRules.foldRo(piece.raw)
                var rm = helper.store.registerMarkers[norm]
                if rm != nil && norm == "mai" && RoGrammarRules.normRoCedilla(piece.raw).lowercased() == "mai" {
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
        let joined = wToks.map { RoGrammarRules.foldRo($0.raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let constructions = RoGrammarRules.detectConstructions(wToks)
        let hasFormal = wToks.contains {
            let f = RoGrammarRules.foldRo($0.raw)
            return f == "dumneavoastra" || f == "dvs"
        }
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : (hasFormal ? "formal_dvs" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    /// Iterative stack-safe splitter preserving exact UTF-16 spans.
    private func splitRomanianToken(_ chunk: String, startU16: Int) -> [V2RawPiece] {
        var left: [V2RawPiece] = []
        var right: [V2RawPiece] = []
        var cur = chunk
        var curStart = startU16
        while let ridx = cur.lastIndex(of: "-"), let firstCh = cur.first, !(firstCh.isASCII && firstCh.isNumber) {
            let rightRaw = String(cur[ridx...])
            let rightH = RoGrammarRules.normRoCedilla(rightRaw).lowercased()
            let stem = String(cur[..<ridx])
            if RoGrammarRules.encliticHyphRo[rightH] != nil, stem.count >= 2,
                RoGrammarRules.wholeBeforeEncliticRo.contains(RoGrammarRules.normRoCedilla(stem).lowercased())
                    || stem.count >= 3
            {
                let stemU16 = stem.utf16.count
                right.append(
                    V2RawPiece(
                        kind: "word", raw: rightRaw, startUtf16: curStart + stemU16,
                        endUtf16: curStart + cur.utf16.count))
                cur = stem
                continue
            }
            if let idx = cur.firstIndex(of: "-") {
                let leftRaw = String(cur[...idx])
                let leftH = RoGrammarRules.normRoCedilla(leftRaw).lowercased()
                let rest = String(cur[cur.index(after: idx)...])
                if RoGrammarRules.procliticHyphRo[leftH] != nil && !rest.isEmpty {
                    let pLenU16 = leftRaw.utf16.count
                    left.append(
                        V2RawPiece(kind: "word", raw: leftRaw, startUtf16: curStart, endUtf16: curStart + pLenU16))
                    curStart += pLenU16
                    cur = rest
                    continue
                }
            }
            break
        }
        var out = left
        out.append(V2RawPiece(kind: "word", raw: cur, startUtf16: curStart, endUtf16: curStart + cur.utf16.count))
        out.append(contentsOf: right.reversed())
        return out
    }

    private func enrichCards(_ base: [UniversalCard], low: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        if low == "să" || low == "să-" {
            push("ro:mood:SBJV", front: true)
        } else if low == "nu" || low == "n-" || low == "nu-" {
            push("ro:neg:nu", front: true)
        } else if low == "dumneavoastră" || low == "dvs" {
            push("ro:reg:tu_dvs", front: true)
        } else if ["un", "o", "unui", "unei", "unor", "niște"].contains(low) && pos == "det" {
            push("ro:art:indef")
        } else if Self.possArtWords.contains(low) && pos == "det" {
            push("ro:art:pos")
        }
        if !out.isEmpty { return out }
        switch pos {
        case "prep": push("ro:prep:core")
        case "conj", "conj_sub": push("ro:conj:core")
        case "pron": push("ro:pron:core")
        case "det": push("ro:det:core")
        case "adj": push("ro:pos:adj")
        case "adv", "part", "intj": push("ro:pos:adv")
        case "propn", "num": push("ro:pos:propn_num")
        case "verb", "aux": push("ro:tense:PRS")
        default:
            push("ro:pos:noun")
            push("ro:case:NOM_ACC")
        }
        return out
    }

    private func trySuffixedDefinite(_ raw: String, low: String) -> UniversalEntry? {
        guard low.count >= 4 else { return nil }
        for rule in RoGrammarRules.suffixedDefRulesRo {
            guard low.hasSuffix(rule.suffix), low.count - rule.suffix.count >= 2 else { continue }
            let st = String(low.dropLast(rule.suffix.count))
            for rep in rule.reps {
                let candSurf = st + rep
                let candNorm = RoGrammarRules.foldRo(candSurf)
                var lr = roLex(candNorm).filter { $0.pos == "noun" || $0.pos == "adj" }
                if rule.suffix == "a" && rep == "ă" {
                    lr = lr.filter { RoGrammarRules.normRoCedilla($0.surf).lowercased() == candSurf }
                }
                if lr.isEmpty && (rule.suffix == "le" || rule.suffix == "ii"),
                    let infPl = roInfl(candNorm).first(where: { $0.pos == "noun" && $0.features.contains("PL") }),
                    let b = roLex(RoGrammarRules.foldRo(infPl.lemma)).first(where: { $0.pos == "noun" })
                {
                    return helper.buildEntry(
                        V2EntrySpec(
                            surface: raw, lemma: b.lemma, pos: "noun",
                            shortGloss: String("the \(b.shortGloss)".prefix(18)),
                            senses: V2GrammarPackHelper.splitSenses(b.senses),
                            cards: helper.cards("ro:art:def_pl"), subpos: "def pl",
                            morphemes: [
                                MorphemePiece(
                                    form: String(raw.dropLast(rule.suffix.count)), gloss: "\(b.shortGloss) (pl.)",
                                    role: "noun"),
                                MorphemePiece(
                                    form: String(raw.suffix(rule.suffix.count)), gloss: "the (pl.)", role: "suffix")
                            ],
                            features: ["def": "def", "num": "pl"],
                            meta: V2NotesConcepts(
                                extraNote: "Plural of \(b.lemma) + suffixed definite article -\(rule.suffix).",
                                extraConcepts: ["ro:suffixed_definite"]
                            )
                        )
                    )
                }
                guard let b = lr.first else { continue }
                let useCid =
                    (rule.suffix == "le" && !b.shortGloss.isEmpty
                        && RoGrammarRules.normRoCedilla(b.surf).lowercased().hasSuffix("e") && b.subpos == "m")
                    ? "ro:art:def_m" : rule.cardId
                let cids = useCid == "ro:case:GEN_DAT" ? [useCid, "ro:art:def_m"] : [useCid]
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos,
                        shortGloss: rule.features["def"] != nil
                            ? String("the \(b.shortGloss)".prefix(18)) : b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses), cards: helper.cardsForIds(cids),
                        subpos: rule.subpos,
                        morphemes: [
                            MorphemePiece(
                                form: String(raw.dropLast(rule.suffix.count)), gloss: b.shortGloss, role: b.pos),
                            MorphemePiece(
                                form: String(raw.suffix(rule.suffix.count)), gloss: rule.morphGloss, role: "suffix")
                        ],
                        features: rule.features,
                        meta: V2NotesConcepts(
                            extraNote: "\(b.lemma) + suffixed article/case -\(rule.suffix) (\(rule.subpos)).",
                            extraConcepts: ["ro:suffixed_definite"]
                        )
                    )
                )
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String, prevRaw: String, nextRaw: String) -> UniversalEntry? {
        let clean = RoGrammarRules.normRoCedilla(raw)
        let low = clean.lowercased()
        let norm = RoGrammarRules.foldRo(clean)
        let prevLow = RoGrammarRules.normRoCedilla(prevRaw).lowercased()
        let nextLow = RoGrammarRules.normRoCedilla(nextRaw).lowercased()

        if let e = analyzeHyphenClitics(raw, low: low, nextRaw: nextRaw) { return e }
        if let e = analyzeContextFunc(raw, low: low, prevLow: prevLow, nextRaw: nextRaw, nextLow: nextLow) { return e }
        if let e = analyzeAuxOrClosed(raw, low: low) { return e }

        if raw.first?.isUppercase == true && prevLow == "pe" {
            let gl = String(raw.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw)) — animate direct object after pe"],
                    cards: helper.cards("ro:pos:propn_num"), subpos: "name (DOM)",
                    morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")],
                    meta: V2NotesConcepts(extraConcepts: ["ro:pe_animate_dom"])
                )
            )
        }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm, prevLow: prevLow) { return e }
        if let e = trySuffixedDefinite(raw, low: low) { return e }

        if raw.first?.isUppercase == true {
            let gl = String(raw.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw))"], cards: helper.cards("ro:pos:propn_num"),
                    subpos: "name", morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
                )
            )
        }
        return nil
    }

    private func analyzeHyphenClitics(_ raw: String, low: String, nextRaw: String) -> UniversalEntry? {
        if let p = RoGrammarRules.procliticHyphRo[low] {
            let cid: String
            if low == "n-" || low == "nu-" {
                cid = "ro:neg:nu"
            } else if low == "să-" {
                cid = "ro:mood:SBJV"
            } else if p.pos == "prep" {
                cid = "ro:prep:core"
            } else {
                cid = "ro:clitic:hyphen"
            }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: p.lemma, pos: p.pos, shortGloss: p.gloss,
                    senses: ["hyphenated Romanian proclitic (\(p.lemma) — \(p.gloss))"],
                    cards: helper.cards(cid), subpos: p.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: p.gloss, role: p.pos == "pron" ? "clitic" : p.pos)],
                    features: ["hyphen_clitic": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "Fused via cratimă (hyphen) with the following word (\(raw)\(nextRaw)).",
                        extraConcepts: ["ro:clitic_hyphens"]
                    )
                )
            )
        }
        if let e = RoGrammarRules.encliticHyphRo[low] {
            let cid = low == "-o" ? "ro:clitic:enclitic_o" : "ro:clitic:hyphen"
            let note =
                low == "-o"
                ? "Feminine -o jumps AFTER the past participle (am văzut-o)!"
                : "Hyphenated post-verbal enclitic (\(e.lemma))."
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: e.lemma, pos: e.pos, shortGloss: e.gloss,
                    senses: ["post-verbal hyphenated enclitic (\(e.lemma) — \(e.gloss))"],
                    cards: helper.cards(cid), subpos: e.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: e.gloss, role: "clitic")],
                    features: ["enclitic": "yes"],
                    meta: V2NotesConcepts(extraNote: note, extraConcepts: ["ro:clitic_hyphens"])
                )
            )
        }
        return nil
    }

    private func analyzeContextFunc(
        _ raw: String, low: String, prevLow: String, nextRaw: String, nextLow: String
    ) -> UniversalEntry? {
        if low == "pe" {
            let isDom =
                !nextRaw.isEmpty
                && (nextRaw.first?.isUppercase == true || Self.peDomNexts.contains(nextLow)
                    || Self.peDomPrevs.contains(prevLow))
            let unote = helper.firstUsageNote(roLex("pe"))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "pe", pos: "prep", shortGloss: isDom ? "[obj. marker]" : "on / through",
                    senses: [
                        isDom
                            ? "animate direct-object marker pe (before specific people/pronouns)"
                            : "preposition ‘on / upon / via’ (or animate direct-object marker)"
                    ],
                    cards: helper.cards("ro:dom:pe"), subpos: isDom ? "DOM" : "",
                    morphemes: [MorphemePiece(form: raw, gloss: isDom ? "obj." : "on", role: "prep")],
                    features: isDom ? ["dom": "yes"] : [:],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: ["ro:pe_animate_dom"])
                )
            )
        }
        if ["am", "ai", "a", "ați", "au"].contains(low) {
            return analyzeAveaOrA(raw, low: low, prevLow: prevLow, nextRaw: nextRaw, nextLow: nextLow)
        }
        if low == "o" { return analyzeO(raw, prevLow: prevLow, nextRaw: nextRaw, nextLow: nextLow) }
        return nil
    }

    private func analyzeAveaOrA(
        _ raw: String, low: String, prevLow: String, nextRaw: String, nextLow: String
    ) -> UniversalEntry {
        let nextFold = nextRaw.isEmpty ? "" : RoGrammarRules.foldRo(nextRaw)
        let nextIsPtcp =
            !nextRaw.isEmpty
            && (Self.commonPtcps.contains(nextFold)
                || roInfl(nextFold).contains { $0.pos == "verb" && $0.features.contains("V.PTCP") })
        let nextIsInf =
            !nextRaw.isEmpty
            && (Self.commonInfs.contains(nextFold)
                || roLex(nextFold).contains {
                    $0.pos == "verb" && RoGrammarRules.normRoCedilla($0.surf).lowercased() == nextLow
                })
        if low == "a" {
            return analyzeRoA(
                raw, prevLow: prevLow, nextRaw: nextRaw, nextLow: nextLow, nextIsPtcp: nextIsPtcp, nextIsInf: nextIsInf)
        }
        let isPcAux = nextIsPtcp || prevLow.hasSuffix("-")
        let ap = isPcAux ? "aux" : "verb"
        let subM = low == "am" ? "1sg/1pl" : (low == "ai" ? "2sg" : (low == "ați" ? "2pl" : "3pl"))
        let unote = helper.firstUsageNote(roLex("avea"))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "avea", pos: ap, shortGloss: isPcAux ? "have (past aux)" : "have",
                senses: ["avea (‘to have’ / perfect compus auxiliary) — \(subM)"],
                cards: helper.cards(isPcAux ? "ro:tense:PC" : "ro:tense:PRS"),
                subpos: "\(subM) \(isPcAux ? "past aux" : "pres")",
                morphemes: [MorphemePiece(form: raw, gloss: isPcAux ? "aux" : "have", role: ap)],
                features: ["tense": isPcAux ? "past" : "pres"],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, conceptPos: "verb")
            )
        )
    }

    private func analyzeRoA(
        _ raw: String, prevLow: String, nextRaw: String, nextLow: String, nextIsPtcp: Bool, nextIsInf: Bool
    ) -> UniversalEntry {
        let nextCap = nextRaw.first?.isUppercase == true
        if Self.aInfPrevs.contains(prevLow) && !nextCap { return buildRoInfA(raw) }
        if nextIsPtcp || prevLow.hasSuffix("-")
            || (["mai", "tot", "și", "nu"].contains(nextLow) && !["de", "pentru", "fără", "în"].contains(prevLow))
        {
            let unote = helper.firstUsageNote(roLex("avea"))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "avea", pos: "aux", shortGloss: "has (past aux)",
                    senses: ["3sg perfect compus auxiliary a (from avea + participle)"],
                    cards: helper.cards("ro:tense:PC"), subpos: "3sg past aux",
                    morphemes: [MorphemePiece(form: raw, gloss: "past aux", role: "aux")],
                    features: ["per": "3", "num": "sg", "tense": "past"],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, conceptPos: "verb")
                )
            )
        }
        if nextIsInf && !nextCap { return buildRoInfA(raw) }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "al", pos: "det", shortGloss: "of (poss. art. f.)",
                senses: ["feminine singular possessive/genitive article al/a/ai/ale"],
                cards: helper.cards("ro:art:pos"), subpos: "f poss. art.",
                morphemes: [MorphemePiece(form: raw, gloss: "of (f.)", role: "det")],
                features: ["gen": "f", "num": "sg"]
            )
        )
    }

    private func buildRoInfA(_ raw: String) -> UniversalEntry {
        helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "a", pos: "part", shortGloss: "to (inf.)",
                senses: ["infinitive marker particle a (a fi, a merge, pentru a vorbi)"],
                cards: helper.cards("ro:form:NFIN"), subpos: "inf marker",
                morphemes: [MorphemePiece(form: raw, gloss: "to (inf.)", role: "part")],
                features: ["form": "inf"]
            )
        )
    }

    private func analyzeO(_ raw: String, prevLow: String, nextRaw: String, nextLow: String) -> UniversalEntry {
        if nextLow == "să" || nextLow == "să-" {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "vrea", pos: "aux", shortGloss: "will (o să)",
                    senses: ["spoken future auxiliary particle o (in o să + subjunctive)"],
                    cards: helper.cards("ro:tense:FUT"), subpos: "spoken fut",
                    morphemes: [MorphemePiece(form: raw, gloss: "will", role: "aux")],
                    features: ["tense": "fut"],
                    meta: V2NotesConcepts(
                        extraNote: "Spoken Romanian future marker o să + subjunctive.",
                        conceptPos: "verb", extraConcepts: ["ro:sa_subjunctive"]
                    )
                )
            )
        }
        let nextFold = nextRaw.isEmpty ? "" : RoGrammarRules.foldRo(nextRaw)
        let nxtLx = nextFold.isEmpty ? [] : roLex(nextFold)
        let nxtIsFiniteVerb =
            !nextRaw.isEmpty && (nxtLx.isEmpty || nxtLx[0].pos == "verb")
            && roInfl(nextFold).contains { $0.pos == "verb" && !$0.features.contains("V.PTCP") }
        if nxtIsFiniteVerb && !Self.oPrepPrevs.contains(prevLow) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "el", pos: "pron", shortGloss: "her / it (f.)",
                    senses: ["feminine 3sg direct-object clitic pronoun o"],
                    cards: helper.cards("ro:pron:core"), subpos: "3sg f.acc",
                    morphemes: [MorphemePiece(form: raw, gloss: "her/it", role: "clitic")],
                    features: ["per": "3", "gen": "f", "num": "sg"],
                    meta: V2NotesConcepts(extraConcepts: ["ro:clitic_hyphens"])
                )
            )
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "un", pos: "det", shortGloss: "a / one (f.)",
                senses: ["feminine singular indefinite article o"], cards: helper.cards("ro:art:indef"),
                subpos: "f indef", morphemes: [MorphemePiece(form: raw, gloss: "a (f.)", role: "det")],
                features: ["gen": "f", "num": "sg"], meta: V2NotesConcepts(extraConcepts: ["core:indefinite"])
            )
        )
    }

    private func analyzeAuxOrClosed(_ raw: String, low: String) -> UniversalEntry? {
        if let a = RoGrammarRules.auxFormsRo[low] {
            let cid: String
            if a.features["mood"] == "cond" {
                cid = "ro:mood:COND"
            } else if a.features["mood"] == "subj" {
                cid = "ro:mood:SBJV"
            } else if a.features["tense"] == "fut" {
                cid = "ro:tense:FUT"
            } else if a.features["tense"] == "impf" {
                cid = "ro:tense:IPFV"
            } else if a.features["form"] == "ptcp" {
                cid = "ro:form:PTCP"
            } else if a.features["form"] == "inf" {
                cid = "ro:form:NFIN"
            } else {
                cid = "ro:tense:PRS"
            }
            let unote = helper.firstUsageNote(roLex(RoGrammarRules.foldRo(a.lemma)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: a.lemma, pos: a.pos, shortGloss: a.gloss,
                    senses: ["\(a.lemma) — \(a.subpos)"], cards: helper.cards(cid), subpos: a.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: a.gloss, role: a.pos)], features: a.features,
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, conceptPos: "verb")
                )
            )
        }
        if let c = RoGrammarRules.closedExactRo[low] {
            let unote = helper.firstUsageNote(roLex(RoGrammarRules.foldRo(c.lemma)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: c.lemma, pos: c.pos, shortGloss: c.gloss,
                    senses: ["\(c.gloss) (\(c.lemma))"], cards: enrichCards([], low: low, pos: c.pos),
                    subpos: c.subpos, morphemes: [MorphemePiece(form: raw, gloss: c.gloss, role: c.pos)],
                    features: c.subpos.isEmpty ? [:] : ["role": c.subpos],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
                )
            )
        }
        return nil
    }

    private func analyzeLexOrInfl(_ raw: String, low: String, norm: String, prevLow: String) -> UniversalEntry? {
        let afterAux = Self.roAuxPrevs.contains(prevLow)
        let bestLex = roLex(norm).min { a, b in
            let ka = RoGrammarRules.normRoCedilla(a.surf).lowercased() == low ? 0 : 1
            let kb = RoGrammarRules.normRoCedilla(b.surf).lowercased() == low ? 0 : 1
            return ka != kb ? ka < kb : a.freqRank < b.freqRank
        }
        let bestInfl = pickBestRoInfl(low: low, norm: norm, afterAux: afterAux)
        let lexAccMiss =
            bestLex != nil && norm != low && RoGrammarRules.normRoCedilla(bestLex!.surf).lowercased() != low
        if let bi = bestInfl,
            shouldUseRoInfl(
                low: low, norm: norm, bestLex: bestLex, bestInfl: bi, afterAux: afterAux, lexAccMiss: lexAccMiss)
        {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if bestLex == nil || lexAccMiss {
            if let s = trySuffixedDefinite(raw, low: low) { return s }
        }
        if let bl = bestLex { return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl) }
        return nil
    }

    private func pickBestRoInfl(low: String, norm: String, afterAux: Bool) -> GrammarInflRow? {
        func key(_ r: GrammarInflRow) -> (Int, Int, Int, Int) {
            (
                RoGrammarRules.normRoCedilla(r.surf).lowercased() == low ? 0 : 1,
                (afterAux && r.pos == "verb" && (r.features.contains("V.PTCP") || r.features.contains("NFIN"))) ? 0 : 1,
                r.features.contains("DEF") ? 0 : 1,
                r.pos == "verb" ? 0 : 1
            )
        }
        return roInfl(norm).min { key($0) < key($1) }
    }

    private func shouldUseRoInfl(
        low: String, norm: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow,
        afterAux: Bool, lexAccMiss: Bool
    ) -> Bool {
        if RoGrammarRules.normRoCedilla(bestInfl.surf).lowercased() != low && norm != low { return false }
        if bestLex == nil || lexAccMiss || (afterAux && bestInfl.pos == "verb") { return true }
        let diffLem = bestInfl.surf.lowercased() != bestInfl.lemma.lowercased()
        if bestInfl.features.contains("DEF") && diffLem { return true }
        return diffLem && !["prep", "conj", "det", "pron", "adv", "part", "intj"].contains(bestLex!.pos)
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let lemLex = roLex(RoGrammarRules.foldRo(row.lemma))
        let base = lemLex.first(where: { $0.pos == row.pos }) ?? lemLex.first
        let fr = RoGrammarRules.humanRoFeats(row.features)
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        let extraC =
            fr.features["def"] == "def"
            ? ["ro:suffixed_definite"] : (fr.features["mood"] == "subj" ? ["ro:sa_subjunctive"] : [])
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
        var fDict: [String: String] = ["m", "f", "n"].contains(row.subpos) ? ["gen": row.subpos] : [:]
        var cards: [UniversalCard] = []
        var fLbl = row.subpos
        if row.pos == "verb", let bi = bestInfl, RoGrammarRules.normRoCedilla(bi.surf).lowercased() == low {
            let fr = RoGrammarRules.humanRoFeats(bi.features)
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
                    extraConcepts: row.subpos == "n" ? ["ro:three_genders_diacritics"] : []
                )
            )
        )
    }
}
