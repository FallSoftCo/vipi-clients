import Foundation

/// Offline Catalan (`ca`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class CaGrammarAnalyzer: V2GrammarAnalyzing {
    private static let verbHintsCa: Set<String> = [
        "es", "son", "soc", "ets", "som", "sou", "era", "ha", "he", "has", "hem", "heu", "han",
        "va", "vaig", "vas", "vam", "vau", "van", "estic", "esta", "pots", "pot", "vull", "vol",
        "cal", "fa", "diu", "se", "ho", "hi", "en"
    ]
    private static let cliticPrevsCa: Set<String> = [
        "no", "ja", "que", "si", "quan", "jo", "tu", "ell", "ella", "nosaltres", "vosaltres",
        "ells", "elles", "em", "et", "es", "ens", "us", "li", "tambe", "ara", "avui", "ahir"
    ]
    private static let queSubPrevs: Set<String> = [
        "fet", "manera", "cas", "forma", "mentre", "ja", "mes", "menys", "abans", "despres",
        "fins", "per", "encara", "tot", "sense", "pero", "com", "i", "o", "tan", "tant", "aixi",
        "sino", "doncs", "perque"
    ]
    private static let queNomPrevs: Set<String> = [
        "el", "la", "els", "les", "allo", "aixo", "un", "una", "uns", "unes",
        "aquell", "aquella", "aquells", "aquelles"
    ]
    private static let afterDetCa: Set<String> = [
        "el", "la", "els", "les", "l'", "un", "una", "uns", "unes", "al", "als", "del", "dels",
        "pel", "pels", "aquest", "aquesta", "aquests", "aquestes", "meu", "meva", "seu", "seva",
        "cap", "molt", "molta", "molts", "moltes", "a", "de", "en", "amb", "per", "dos", "dues", "tres"
    ]
    private static let afterAuxCa: Set<String> = [
        "he", "has", "ha", "hem", "heu", "han", "havia", "havien", "vaig", "vas", "va", "vam", "vau", "van"
    ]
    private static let capFuncSkipCa: Set<String> = [
        "el", "la", "els", "les", "un", "una", "en", "de", "a", "per", "amb", "i", "o", "no", "si", "que"
    ]
    private static let capInstitutionCa: Set<String> = [
        "diputació", "departament", "banc", "generalitat", "ajuntament", "parlament", "govern", "universitat", "lluís"
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func caLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 600, useColloquialOrder: true)
    }

    private func caInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: CaGrammarRules.rawChunkRegexCa) { v, st, en in
            if GrammarTextHelpers.matchesEntire(v, regex: CaGrammarRules.punctRegex) {
                return [V2RawPiece(kind: "punct", raw: v, startUtf16: st, endUtf16: en)]
            }
            if V2GrammarPackHelper.containsMatch(v, regex: CaGrammarRules.letterRegex) {
                return self.splitCatalanToken(v, startU16: st)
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
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "ca:pos:propn_num"))
            default:
                let wi = p2w[pi] ?? 0
                let prevRaw = wi > 0 ? rawPieces[wordIdxs[wi - 1]].raw : ""
                let nextRaw = wi + 1 < wordIdxs.count ? rawPieces[wordIdxs[wi + 1]].raw : ""
                let rm = helper.store.registerMarkers[CaGrammarRules.foldCa(piece.raw)]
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
        let joined = wToks.map { CaGrammarRules.foldCa($0.raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let constructions = CaGrammarRules.detectConstructions(wToks)
        let hasFormal = wToks.contains { ["vostè", "vostès", "vós"].contains($0.raw.lowercased()) }
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : (hasFormal ? "formal_voste" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func looksLikeVerb(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        let trimmed = wordRaw.trimmingCharacters(in: CharacterSet(charactersIn: "'’"))
        let wn = CaGrammarRules.foldCa(trimmed)
        if Self.verbHintsCa.contains(wn) { return true }
        let lx = caLex(wn)
        if let first = lx.first, ["noun", "adj", "propn"].contains(first.pos) && first.freqRank < 25_000 {
            return false
        }
        let infl = caInfl(wn)
        return infl.contains { $0.pos == "verb" && !$0.features.contains("V.PTCP") }
            && !infl.contains { $0.pos == "noun" || $0.pos == "adj" }
    }

    private func looksLikeInfinitive(_ wordRaw: String) -> Bool {
        guard !wordRaw.isEmpty else { return false }
        var low = wordRaw.lowercased()
        low = V2GrammarPackHelper.beforeFirst("-", in: low)
        low = V2GrammarPackHelper.beforeFirst("'", in: low)
        low = V2GrammarPackHelper.beforeFirst("’", in: low)
        guard ["ar", "er", "re", "ir", "ur"].contains(where: { low.hasSuffix($0) }) else { return false }
        let wn = CaGrammarRules.foldCa(low)
        return caLex(wn).contains { $0.pos == "verb" }
            || caInfl(wn).contains { $0.pos == "verb" && $0.features.contains("NFIN") }
    }

    /// Iterative stack-safe splitter preserving exact UTF-16 spans.
    private func splitCatalanToken(_ chunk: String, startU16: Int) -> [V2RawPiece] {
        var out: [V2RawPiece] = []
        var cur = chunk
        var curStart = startU16
        while true {
            let ns = cur as NSString
            guard ns.length > 0,
                let mEl = CaGrammarRules.elisionPrefixCaRegex.firstMatch(
                    in: cur, range: NSRange(location: 0, length: ns.length))
            else { break }
            let end = mEl.range.location + mEl.range.length
            guard ns.length > end else { break }
            out.append(
                V2RawPiece(kind: "word", raw: ns.substring(to: end), startUtf16: curStart, endUtf16: curStart + end))
            curStart += end
            cur = ns.substring(from: end)
        }
        let ns = cur as NSString
        if ns.length > 0,
            let mPair = CaGrammarRules.procliticPairCaRegex.firstMatch(
                in: cur, range: NSRange(location: 0, length: ns.length)),
            mPair.range.location == 0 && mPair.range.length == ns.length
        {
            let r1 = mPair.range(at: 1)
            let r2 = mPair.range(at: 2)
            out.append(
                V2RawPiece(
                    kind: "word", raw: ns.substring(with: r1), startUtf16: curStart, endUtf16: curStart + r1.length))
            out.append(
                V2RawPiece(
                    kind: "word", raw: ns.substring(with: r2), startUtf16: curStart + r1.length,
                    endUtf16: curStart + ns.length))
            return out
        }
        out.append(V2RawPiece(kind: "word", raw: cur, startUtf16: curStart, endUtf16: curStart + ns.length))
        return out
    }

    private func enrichCards(_ base: [UniversalCard], raw: String, lem: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        let low = raw.lowercased()
        if low.contains("l·l") || low.contains("ŀl") { push("ca:ortho:geminated_l", front: true) }
        if ["ser", "esser", "estar"].contains(CaGrammarRules.foldCa(lem)) {
            push("ca:copula:ser_estar", front: true)
        } else if low == "ho" {
            push("ca:clitic:ho", front: true)
        } else if low == "hi" {
            push("ca:clitic:hi", front: true)
        } else if ["no", "pas", "res", "ningú", "mai"].contains(low) {
            push("ca:neg:no_pas")
        }
        if !out.isEmpty { return out }
        switch pos {
        case "pron":
            push(["em", "et", "es", "ens", "us", "li"].contains(low) ? "ca:clitic:pronoms_febles" : "ca:pron:core")
        case "det": push("ca:det:core")
        case "prep": push("ca:prep:core")
        case "conj", "conj_sub": push("ca:conj:core")
        case "adj": push("ca:pos:adj")
        case "adv", "part", "intj": push("ca:pos:adv")
        case "propn", "num": push("ca:pos:propn_num")
        case "verb", "aux":
            push(["ar", "er", "re", "ir"].contains(where: { low.hasSuffix($0) }) ? "ca:form:NFIN" : "ca:tense:PRS")
        default: push("ca:pos:noun")
        }
        return out
    }

    private func tryEncliticVerb(_ raw: String) -> UniversalEntry? {
        guard raw.count <= 64 else { return nil }
        let ns = raw as NSString
        guard
            let m = CaGrammarRules.encliticTailCaRegex.firstMatch(
                in: raw, range: NSRange(location: 0, length: ns.length)),
            m.range.location == 0 && m.range.length == ns.length
        else { return nil }
        let stem = ns.substring(with: m.range(at: 1))
        let tail = ns.substring(with: m.range(at: 2))
        let sn = CaGrammarRules.foldCa(stem)
        let clPieces = tail.split { $0 == "-" || $0 == "'" || $0 == "’" }.map(String.init).filter { !$0.isEmpty }
        guard !clPieces.isEmpty, clPieces.allSatisfy({ CaGrammarRules.cliticGlossCa[$0.lowercased()] != nil }) else {
            return nil
        }
        let vLex = caLex(sn).filter { $0.pos == "verb" }
        let vInfl = caInfl(sn).filter { $0.pos == "verb" }
        guard !vLex.isEmpty || !vInfl.isEmpty else { return nil }
        let lem: String
        var fDict: [String: String]
        let fCards: [String]
        let fLbl: String
        if let firstInfl = vInfl.first {
            lem = firstInfl.lemma
            let fr = CaGrammarRules.humanCaFeats(firstInfl.features)
            fDict = fr.features
            fCards = fr.cardIds
            fLbl = fr.label
        } else {
            lem = vLex[0].lemma
            let isInf = ["ar", "er", "re", "ir"].contains { sn.hasSuffix($0) }
            fDict = isInf ? ["form": "inf"] : [:]
            fCards = [isInf ? "ca:form:NFIN" : "ca:mood:IMP"]
            fLbl = isInf ? "infinitive" : "imperative"
        }
        let lemLex = caLex(CaGrammarRules.foldCa(lem))
        let base = lemLex.first(where: { $0.pos == "verb" }) ?? lemLex.first
        let short = base?.shortGloss ?? lem
        let cids =
            ["ca:clitic:enclitic"] + clPieces.compactMap { CaGrammarRules.cliticGlossCa[$0.lowercased()]?.cardId }
            + fCards
        let morphs =
            [MorphemePiece(form: stem, gloss: short, role: "verb")]
            + clPieces.compactMap { p -> MorphemePiece? in
                guard let spec = CaGrammarRules.cliticGlossCa[p.lowercased()] else { return nil }
                return MorphemePiece(form: p, gloss: spec.gloss, role: "clitic")
            }
        fDict["clitic"] = "enclitic"
        let joinedCl = clPieces.joined(separator: " + ")
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: lem, pos: "verb", shortGloss: short,
                senses: ["\(lem) (\(short)) + enclitic pronom(s) feble(s): \(joinedCl)"],
                cards: helper.cardsForIds(cids), subpos: "\(fLbl) + clitic".trimmingCharacters(in: .whitespaces),
                morphemes: morphs, features: fDict,
                meta: V2NotesConcepts(
                    extraNote: "Catalan enclitic pronoms febles attached to \(lem): \(stem) + \(joinedCl).",
                    extraConcepts: ["ca:pronoms_febles", "core:clitic"]
                )
            )
        )
    }

    private func analyzeWord(_ raw: String, prevRaw: String, nextRaw: String) -> UniversalEntry? {
        let low = raw.lowercased().replacingOccurrences(of: "’", with: "'")
        let norm = CaGrammarRules.foldCa(raw)
        let prevN = CaGrammarRules.foldCa(prevRaw)
        let nextN = CaGrammarRules.foldCa(nextRaw)
        let nextIsVerb = looksLikeVerb(nextRaw)

        if (raw.contains("-") || low.contains("'")) && raw.count >= 5 && !low.hasSuffix("'") && !low.hasPrefix("'") {
            if let e = tryEncliticVerb(raw) { return e }
        }
        if let e = analyzeElidedOrContrOrVaig(raw, low: low, nextRaw: nextRaw, nextN: nextN, nextIsVerb: nextIsVerb) {
            return e
        }
        if let e = analyzeAmbiguousFunc(
            raw, low: low, prevRaw: prevRaw, prevN: prevN, nextRaw: nextRaw, nextIsVerb: nextIsVerb)
        {
            return e
        }
        if let e = analyzeAuxOrClosed(raw, low: low) { return e }
        if let e = analyzeLexOrInfl(raw, low: low, norm: norm, prevRaw: prevRaw, prevN: prevN) { return e }
        if let e = tryMentOrInflFallback(raw, low: low, norm: norm) { return e }

        if raw.first?.isUppercase == true {
            let gl = String(raw.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw))"], cards: helper.cards("ca:pos:propn_num"),
                    subpos: "name", morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
                )
            )
        }
        return nil
    }

    private func analyzeElidedOrContrOrVaig(
        _ raw: String, low: String, nextRaw: String, nextN: String, nextIsVerb: Bool
    ) -> UniversalEntry? {
        if low.hasSuffix("'") && low.count == 2, let ch = low.first, "ldmtsn".contains(ch) {
            return buildElidedProclitic(raw, ch: ch, nextN: nextN, nextIsVerb: nextIsVerb)
        }
        if low.hasPrefix("'"), let cl = CaGrammarRules.cliticGlossCa[String(low.dropFirst(1))] {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: cl.lemma, pos: "pron", shortGloss: cl.gloss,
                    senses: ["reduced pronom feble \(raw) (\(cl.gloss))"], cards: helper.cards(cl.cardId),
                    subpos: "reduced clitic", morphemes: [MorphemePiece(form: raw, gloss: cl.gloss, role: "clitic")],
                    features: ["elided": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "Reduced Catalan pronom feble \(raw).", extraConcepts: ["ca:pronoms_febles"]
                    )
                )
            )
        }
        if let c = CaGrammarRules.contrCa[low], !(low == "cal" && (looksLikeInfinitive(nextRaw) || nextN == "que")) {
            let short = c.gloss.components(separatedBy: " (").first ?? c.gloss
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "\(c.p1) + \(c.p2)", pos: "contraction", shortGloss: short,
                    senses: ["mandatory contraction of \(c.p1) + \(c.p2) (\(c.gloss))"],
                    cards: helper.cards(c.cardId),
                    morphemes: [
                        MorphemePiece(form: c.p1, gloss: c.p1, role: "prep"),
                        MorphemePiece(form: c.p2, gloss: "the", role: "det")
                    ],
                    features: c.features,
                    meta: V2NotesConcepts(
                        extraNote:
                            "Mandatory Catalan contraction \(c.p1) + \(c.p2) → \(low) (blocks before vowel-initial nouns: de l’hotel!).",
                        extraConcepts: ["ca:contractions_elision"]
                    )
                )
            )
        }
        if let v = CaGrammarRules.vaigAuxCa[low] {
            let isPeriph = ["vam", "vàrem", "vau", "vàreu"].contains(low) || looksLikeInfinitive(nextRaw)
            let vp = isPeriph ? "aux" : "verb"
            let unote = helper.firstUsageNote(caLex("anar"))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "anar", pos: vp, shortGloss: isPeriph ? "did (past aux!)" : "go",
                    senses: [
                        isPeriph
                            ? "periphrastic PAST auxiliary anar + infinitive = completed preterite (NOT future!)"
                            : "anar (‘to go’) — present tense"
                    ],
                    cards: helper.cards(isPeriph ? "ca:tense:PERIPH_PST" : "ca:tense:PRS"),
                    subpos: isPeriph ? v.subpos : "pres",
                    morphemes: [MorphemePiece(form: raw, gloss: isPeriph ? "past aux" : "go", role: vp)],
                    features: isPeriph ? v.features : ["tense": "pres"],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, conceptPos: "verb", extraConcepts: ["ca:periphrastic_past"]
                    )
                )
            )
        }
        return nil
    }

    private func buildElidedProclitic(_ raw: String, ch: Character, nextN: String, nextIsVerb: Bool) -> UniversalEntry {
        if ch == "d" {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "de", pos: "prep", shortGloss: "of / from",
                    senses: ["elided preposition de before vowel or mute h"], cards: helper.cards("ca:elision:art_de"),
                    subpos: "elided", morphemes: [MorphemePiece(form: raw, gloss: "of/from", role: "prep")],
                    features: ["elided": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "de elides to d’ before a vowel or mute h.",
                        extraConcepts: ["ca:contractions_elision"]
                    )
                )
            )
        }
        if ch == "l" {
            if nextIsVerb || ["hi", "ho", "en"].contains(nextN) {
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: "ell", pos: "pron", shortGloss: "him / her / it",
                        senses: ["elided 3sg pronom feble el/la (or dative li in l’hi!)"],
                        cards: helper.cards("ca:clitic:pronoms_febles"), subpos: "elided clitic",
                        morphemes: [MorphemePiece(form: raw, gloss: "him/her/it", role: "clitic")],
                        features: ["per": "3", "num": "sg", "elided": "yes"],
                        meta: V2NotesConcepts(
                            extraNote: "Elided pronom feble (in l’hi, represents li + el/la/ho!).",
                            extraConcepts: ["ca:pronoms_febles"]
                        )
                    )
                )
            }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "el", pos: "det", shortGloss: "the",
                    senses: ["elided definite article el/la before vowel or mute h"],
                    cards: helper.cards("ca:elision:art_de"), subpos: "elided art.",
                    morphemes: [MorphemePiece(form: raw, gloss: "the", role: "det")],
                    features: ["num": "sg", "elided": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "el/la elides to l’ before vowels (except la before unstressed i-/u-!).",
                        extraConcepts: ["ca:contractions_elision"]
                    )
                )
            )
        }
        let cl = CaGrammarRules.cliticGlossCa[String(ch)]!
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: cl.lemma, pos: "pron", shortGloss: cl.gloss,
                senses: ["elided pronom feble (\(cl.gloss))"], cards: helper.cards(cl.cardId),
                subpos: "elided clitic", morphemes: [MorphemePiece(form: raw, gloss: cl.gloss, role: "clitic")],
                features: ["elided": "yes"],
                meta: V2NotesConcepts(
                    extraNote: "Elided Catalan pronom feble \(raw) before vowel or clitic.",
                    extraConcepts: ["ca:pronoms_febles"]
                )
            )
        )
    }

    private func analyzeAmbiguousFunc(
        _ raw: String, low: String, prevRaw: String, prevN: String, nextRaw: String, nextIsVerb: Bool
    ) -> UniversalEntry? {
        switch low {
        case "el", "la", "els", "les":
            return analyzeCaDefArtOrClitic(raw, low: low, prevN: prevN, nextIsVerb: nextIsVerb)
        case "en": return analyzeCaEn(raw, prevN: prevN, nextRaw: nextRaw, nextIsVerb: nextIsVerb)
        case "que": return analyzeCaQue(raw, prevRaw: prevRaw, prevN: prevN)
        default: return nil
        }
    }

    private func analyzeCaDefArtOrClitic(_ raw: String, low: String, prevN: String, nextIsVerb: Bool) -> UniversalEntry
    {
        let isFem = low == "la" || low == "les"
        let isPl = low.hasSuffix("s")
        if nextIsVerb && Self.cliticPrevsCa.contains(prevN) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "ell", pos: "pron",
                    shortGloss: isPl ? "them" : (low == "la" ? "her/it" : "him/it"),
                    senses: ["3rd-person direct-object pronom feble before verb"],
                    cards: helper.cards("ca:clitic:pronoms_febles"), subpos: "obj clitic",
                    morphemes: [MorphemePiece(form: raw, gloss: "it/them", role: "clitic")],
                    features: ["per": "3", "num": isPl ? "pl" : "sg", "gen": isFem ? "f" : "m"],
                    meta: V2NotesConcepts(extraConcepts: ["ca:pronoms_febles"])
                )
            )
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "el", pos: "det", shortGloss: "the",
                senses: ["definite article agreeing in gender and number"], cards: helper.cards("ca:det:core"),
                subpos: (isFem ? "f" : "m") + (isPl ? ".pl" : ""),
                morphemes: [MorphemePiece(form: raw, gloss: "the", role: "det")],
                features: ["gen": isFem ? "f" : "m", "num": isPl ? "pl" : "sg"],
                meta: V2NotesConcepts(extraConcepts: ["core:definite"])
            )
        )
    }

    private func analyzeCaEn(_ raw: String, prevN: String, nextRaw: String, nextIsVerb: Bool) -> UniversalEntry {
        let unote = helper.firstUsageNote(caLex("en"))
        if nextIsVerb {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "en", pos: "pron", shortGloss: "some / of it",
                    senses: ["partitive/ablative pronom feble en"], cards: helper.cards("ca:clitic:en"),
                    subpos: "clitic", morphemes: [MorphemePiece(form: raw, gloss: "some/of it", role: "clitic")],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: ["ca:pronoms_febles"])
                )
            )
        }
        let locVerbs: Set<String> = ["", "viure", "viuen", "estar", "treballar", "estudiar"]
        if nextRaw.first?.isUppercase == true && !locVerbs.contains(prevN) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "en", pos: "det", shortGloss: "[personal art.]",
                    senses: ["Catalan masculine personal article en before a given name (en Joan, en Marc)"],
                    cards: helper.cards("ca:det:core"), subpos: "personal art.",
                    morphemes: [MorphemePiece(form: raw, gloss: "pers.art.", role: "det")],
                    features: ["gen": "m"],
                    meta: V2NotesConcepts(
                        extraNote: "Catalan places personal article en/na/el/la before people’s first names!")
                )
            )
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "en", pos: "prep", shortGloss: "in / on",
                senses: ["preposition ‘in / on’ (before indefinite/demonstrative nouns)"],
                cards: helper.cards("ca:prep:core"),
                morphemes: [MorphemePiece(form: raw, gloss: "in/on", role: "prep")],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func analyzeCaQue(_ raw: String, prevRaw: String, prevN: String) -> UniversalEntry {
        let prevLx = prevN.isEmpty ? [] : caLex(prevN)
        let prevIn = prevN.isEmpty ? [] : caInfl(prevN)
        let prevIsVerb =
            looksLikeVerb(prevRaw) || prevIn.contains { $0.pos == "verb" && !$0.features.contains("V.PTCP") }
        let prevIsNom =
            Self.queNomPrevs.contains(prevN)
            || (!Self.queSubPrevs.contains(prevN) && !prevIsVerb
                && ((prevLx.first.map { ["noun", "propn", "adj", "num"].contains($0.pos) } ?? false)
                    || (prevIn.contains { $0.pos == "noun" || $0.pos == "adj" }
                        && !prevIn.contains { $0.pos == "verb" })
                    || prevRaw.first?.isUppercase == true))
        let qp = prevIsNom ? "pron" : "conj_sub"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "que", pos: qp, shortGloss: qp == "pron" ? "who / which" : "that / than",
                senses: [qp == "pron" ? "relative pronoun ‘who/which/that’" : "subordinating conjunction ‘that’"],
                cards: helper.cards("ca:conj:core"),
                morphemes: [MorphemePiece(form: raw, gloss: "that/which", role: qp)],
                meta: V2NotesConcepts(extraConcepts: qp == "pron" ? ["core:relative_clause"] : [])
            )
        )
    }

    private func analyzeAuxOrClosed(_ raw: String, low: String) -> UniversalEntry? {
        if let s = CaGrammarRules.serEstarHaverCa[low] {
            let cid: String
            if s.features["mood"] == "subj" {
                cid = "ca:mood:SBJV"
            } else if s.features["tense"] == "impf" {
                cid = "ca:tense:IPFV"
            } else if s.features["tense"] == "fut" {
                cid = "ca:tense:FUT"
            } else if s.features["form"] == "ptcp" {
                cid = "ca:form:PTCP"
            } else {
                cid = "ca:tense:PRS"
            }
            let unote = helper.firstUsageNote(caLex(CaGrammarRules.foldCa(s.lemma)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: s.lemma, pos: s.pos, shortGloss: s.gloss,
                    senses: ["\(s.lemma) — \(s.subpos)"],
                    cards: enrichCards(helper.cards(cid), raw: raw, lem: s.lemma, pos: s.pos),
                    subpos: s.subpos, morphemes: [MorphemePiece(form: raw, gloss: s.gloss, role: s.pos)],
                    features: s.features,
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, conceptPos: s.pos == "aux" ? "verb" : s.pos,
                        extraConcepts: ["ca:ser_estar_haver"]
                    )
                )
            )
        }
        if let c = CaGrammarRules.closedExactCa[low] {
            let unote = helper.firstUsageNote(caLex(CaGrammarRules.foldCa(c.lemma)))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: c.lemma, pos: c.pos, shortGloss: c.gloss,
                    senses: ["\(c.gloss) (\(c.lemma))"], cards: enrichCards([], raw: raw, lem: c.lemma, pos: c.pos),
                    subpos: c.subpos, morphemes: [MorphemePiece(form: raw, gloss: c.gloss, role: c.pos)],
                    features: c.subpos.isEmpty ? [:] : ["role": c.subpos],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
                )
            )
        }
        return nil
    }

    private func analyzeLexOrInfl(
        _ raw: String, low: String, norm: String, prevRaw: String, prevN: String
    ) -> UniversalEntry? {
        let afterDet = Self.afterDetCa.contains(prevN)
        let afterAux = Self.afterAuxCa.contains(prevN)
        let bestLex = caLex(norm).min { a, b in
            let ka = (a.surf.lowercased() == low ? 0 : 1, (afterDet && a.pos == "noun") ? 0 : 1, a.freqRank)
            let kb = (b.surf.lowercased() == low ? 0 : 1, (afterDet && b.pos == "noun") ? 0 : 1, b.freqRank)
            return ka < kb
        }
        if let propn = tryCaMidSentencePropn(raw, low: low, prevRaw: prevRaw, bestLex: bestLex) { return propn }
        let bestInfl = pickBestCaInfl(low: low, norm: norm, afterAux: afterAux, afterDet: afterDet)
        if let bi = bestInfl,
            shouldUseCaInfl(
                low: low, norm: norm, bestLex: bestLex, bestInfl: bi, afterAux: afterAux, afterDet: afterDet)
        {
            return buildInflEntry(raw, low: low, row: bi)
        }
        if let bl = bestLex { return buildLexEntry(raw, low: low, row: bl, bestInfl: bestInfl) }
        return nil
    }

    private func tryCaMidSentencePropn(
        _ raw: String, low: String, prevRaw: String, bestLex: GrammarLexRow?
    ) -> UniversalEntry? {
        guard raw.first?.isUppercase == true, !prevRaw.isEmpty, !Self.capFuncSkipCa.contains(low) else { return nil }
        if let bl = bestLex, bl.pos != "propn" && !Self.capInstitutionCa.contains(low) { return nil }
        let gl = String(raw.prefix(18))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: (low == "lluís" || bestLex == nil) ? raw : bestLex!.lemma, pos: "propn",
                shortGloss: bestLex?.shortGloss ?? gl, senses: ["proper name (\(raw))"],
                cards: helper.cards("ca:pos:propn_num"), subpos: "name",
                morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
            )
        )
    }

    private func pickBestCaInfl(low: String, norm: String, afterAux: Bool, afterDet: Bool) -> GrammarInflRow? {
        let inflAll = caInfl(norm)
        func key(_ r: GrammarInflRow) -> (Int, Int, Int, Int) {
            (
                r.surf.lowercased() == low ? 0 : 1,
                (afterAux && r.pos == "verb") ? 0 : ((afterDet && (r.pos == "noun" || r.pos == "adj")) ? 0 : 1),
                ((r.pos == "noun" || r.pos == "adj") && afterDet) ? 0 : (r.pos == "verb" ? 0 : 1),
                (r.features.contains("IND") || r.features.contains("NFIN") || r.features.contains("V.PTCP")) ? 0 : 1
            )
        }
        var best = inflAll.min { key($0) < key($1) }
        if afterDet, let b = best, b.pos == "verb", !afterAux {
            if let nomIn = inflAll.first(where: { $0.pos == "noun" || $0.pos == "adj" }) {
                best = nomIn
            } else if low.hasSuffix("es") || low.hasSuffix("os") || low.hasSuffix("s") {
                best = nil
            }
        }
        return best
    }

    private func shouldUseCaInfl(
        low: String, norm: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow, afterAux: Bool, afterDet: Bool
    ) -> Bool {
        if bestInfl.surf.lowercased() != low && norm != low { return false }
        guard let bl = bestLex else { return true }
        let lexSurfLow = bl.surf.lowercased()
        if afterDet && (bl.pos == "noun" || bl.pos == "adj") && lexSurfLow == low { return false }
        if norm != low && lexSurfLow != low { return true }
        if afterAux && bestInfl.pos == "verb" { return true }
        return !["prep", "conj", "det", "pron", "adv", "intj"].contains(bl.pos)
    }

    private func buildInflEntry(_ raw: String, low: String, row: GrammarInflRow) -> UniversalEntry {
        let lemLex = caLex(CaGrammarRules.foldCa(row.lemma))
        let base = lemLex.first(where: { $0.pos == row.pos }) ?? lemLex.first
        let fr = CaGrammarRules.humanCaFeats(row.features)
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        let reading = (base != nil && row.surf.lowercased() == base!.surf.lowercased()) ? base!.reading : ""
        let senses = base.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [row.lemma]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: short, senses: senses,
                cards: enrichCards(helper.cardsForIds(fr.cardIds), raw: raw, lem: row.lemma, pos: row.pos),
                reading: reading, subpos: fr.label,
                morphemes: [
                    MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: row.pos)
                ],
                features: fr.features,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote,
                    extraConcepts: low.contains("l·l") ? ["ca:geminated_l"] : []
                )
            )
        )
    }

    private func buildLexEntry(
        _ raw: String, low: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        var fDict: [String: String] = (row.subpos == "m" || row.subpos == "f") ? ["gen": row.subpos] : [:]
        var cards: [UniversalCard] = []
        var fLbl = row.subpos
        if row.pos == "verb", let bi = bestInfl, bi.surf.lowercased() == low {
            let fr = CaGrammarRules.humanCaFeats(bi.features)
            fDict = fr.features
            cards = helper.cardsForIds(fr.cardIds)
            fLbl = fr.label
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCards(cards, raw: raw, lem: row.lemma, pos: row.pos), reading: row.reading, subpos: fLbl,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)], features: fDict,
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes, extraNote: row.preferredNote,
                    extraConcepts: low.contains("l·l") ? ["ca:geminated_l"] : []
                )
            )
        )
    }

    private func tryMentOrInflFallback(_ raw: String, low: String, norm: String) -> UniversalEntry? {
        if norm.count >= 6 && norm.hasSuffix("ment") {
            let stems = [String(norm.dropLast(4)), norm.hasSuffix("ament") ? String(norm.dropLast(5)) : ""]
            for ac in stems where ac.count >= 3 {
                guard let b = caLex(ac).first(where: { $0.pos == "adj" }) else { continue }
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: low, pos: "adv", shortGloss: String("\(b.shortGloss) (-ly)".prefix(18)),
                        senses: ["adverb from \(b.lemma) + -ment"],
                        cards: enrichCards([], raw: raw, lem: low, pos: "adv"), subpos: "-ment",
                        morphemes: [
                            MorphemePiece(form: String(raw.dropLast(4)), gloss: b.shortGloss, role: "adj"),
                            MorphemePiece(form: "ment", gloss: "-ly", role: "suffix")
                        ]
                    )
                )
            }
        }
        guard norm.count >= 4 else { return nil }
        var cands: [(String, [String: String], String)] = []
        if norm.hasSuffix("gues") { cands.append((String(norm.dropLast(4)) + "ga", ["num": "pl", "gen": "f"], "f.pl")) }
        if norm.hasSuffix("ques") { cands.append((String(norm.dropLast(4)) + "ca", ["num": "pl", "gen": "f"], "f.pl")) }
        if norm.hasSuffix("es") {
            cands.append((String(norm.dropLast(2)) + "a", ["num": "pl", "gen": "f"], "f.pl"))
            cands.append((String(norm.dropLast(2)), ["num": "pl"], "pl"))
        }
        if norm.hasSuffix("os") { cands.append((String(norm.dropLast(2)), ["num": "pl", "gen": "m"], "m.pl")) }
        if norm.hasSuffix("s") { cands.append((String(norm.dropLast(1)), ["num": "pl"], "pl")) }
        if norm.hasSuffix("a") { cands.append((String(norm.dropLast(1)), ["gen": "f"], "f")) }
        for (st, fd, slbl) in cands where st.count >= 3 {
            guard let b = caLex(st).first(where: { $0.pos == "noun" || $0.pos == "adj" }) else { continue }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses),
                    cards: enrichCards([], raw: raw, lem: b.lemma, pos: b.pos), subpos: slbl,
                    morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (\(slbl))", role: b.pos)],
                    features: fd, meta: V2NotesConcepts(extraNote: "Inflected form (\(slbl)) of \(b.lemma).")
                )
            )
        }
        return nil
    }
}
