import Foundation

/// Dedicated offline Tagalog / Filipino (`tl`) Philippine voice/focus, `-um-/-in-` infix,
/// CV-reduplication & enclitic grammar analyzer backed by `tagalog-grammar-v1.sqlite`.
final class TlGrammarAnalyzer: V2GrammarAnalyzing {
    private static let casualVarieties: Set<String> = ["CHAT", "SLANG", "COLL"]
    private static let politeMarkers: Set<String> = ["po", "ho", "opo"]
    private static let kitaRecipNexts: Set<String> = ["tayo", "kami", "sila"]
    private static let caseMarkerSet: Set<String> = ["ang", "si", "sina", "ng", "ni", "nina", "sa", "kay", "kina"]
    private static let naLinkerBlockEnds: Set<Character> = Set("aeioun")
    private static let naLinkerPrevPos: Set<String> = ["adj", "num", "det"]
    private static let naLinkerBlockPrevs: Set<String> = [
        "ang", "ng", "sa", "si", "ni", "kay", "mga", "hindi", "huwag"
    ]
    private static let naLinkerBlockVerbs: Set<String> = [
        "kumain", "dumating", "tapos", "tara", "pasensiya", "sandali"
    ]

    let helper: V2GrammarPackHelper
    private let knownRoots: Set<String>

    init(store: GrammarV2PackStore) {
        let h = V2GrammarPackHelper(store: store, isRtl: false)
        self.helper = h
        var roots = h.loadSingleWordKnownRoots(includeInflectionLemmas: true)
        roots.formUnion(TlGrammarRules.coreRootsTl)
        self.knownRoots = roots
    }

    private func hasRoot(_ cand: String) -> Bool {
        cand.count >= 3 && knownRoots.contains(cand)
    }

    private func tlLex(_ norm: String) -> [GrammarLexRow] { helper.queryLexSea(norm) }

    private func tlInfl(_ norm: String) -> [GrammarInflRow] { helper.queryInfl(norm, limit: 8) }

    func explain(_ text: String) -> UniversalMessage {
        let rawItems = helper.scanStandardChunks(text, chunkRegex: TlGrammarRules.tokenRegexTl) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: TlGrammarRules.punctRegexTl) {
                kind = "punct"
            } else if v.first.map({ $0.isLetter || $0.isNumber }) == true {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        let wIdxs = rawItems.indices.filter { rawItems[$0].kind == "word" }
        var prevMap: [Int: String] = [:]
        var nextMap: [Int: String] = [:]
        for (k, wi) in wIdxs.enumerated() {
            prevMap[wi] = k > 0 ? TlGrammarRules.foldTl(rawItems[wIdxs[k - 1]].raw) : ""
            nextMap[wi] = k + 1 < wIdxs.count ? TlGrammarRules.foldTl(rawItems[wIdxs[k + 1]].raw) : ""
        }

        var tokens: [UniversalToken] = []
        tokens.reserveCapacity(rawItems.count)
        var regFlags: [UniversalRegisterFlag] = []
        for (idx, item) in rawItems.enumerated() {
            if item.kind != "word" {
                tokens.append(
                    UniversalToken(kind: item.kind, raw: item.raw, startUtf16: item.startUtf16, endUtf16: item.endUtf16)
                )
                continue
            }
            let sn = TlGrammarRules.foldTl(item.raw)
            let rm = helper.store.registerMarkers[sn]
            if let rm {
                regFlags.append(
                    UniversalRegisterFlag(
                        surface: item.raw, variety: rm.variety, localForm: rm.localForm,
                        stdEquiv: rm.stdEquiv, note: rm.note
                    )
                )
            }
            var (prim, cnotes) = analyzeWord(item.raw, prevN: prevMap[idx] ?? "", nextN: nextMap[idx] ?? "")
            if let rm, !cnotes.contains(rm.note) { cnotes.append(rm.note) }
            tokens.append(
                UniversalToken(
                    kind: "word", raw: item.raw, startUtf16: item.startUtf16, endUtf16: item.endUtf16,
                    resolved: prim != nil, chatNotes: cnotes, primary: prim
                )
            )
        }

        let normMsg = V2GrammarPackHelper.collapseWhitespace(
            V2GrammarPackHelper.replaceAll(
                TlGrammarRules.foldTl(text), regex: TlGrammarRules.phrasePunctRegex, with: " "
            )
        )
        let phrases = helper.matchPhrases(tokJoined: normMsg)
        let wToks = tokens.filter { $0.kind == "word" }
        let norms = wToks.map { TlGrammarRules.foldTl($0.raw) }
        let hasCasualSlang = regFlags.contains { Self.casualVarieties.contains($0.variety) && $0.localForm != "oo" }
        let hasPolite = norms.contains { Self.politeMarkers.contains($0) }
        let regStatus = hasCasualSlang ? "chat_slang_detected" : (hasPolite ? "polite" : "standard")
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: TlGrammarRules.detectConstructionsTl(wToks), tokens: tokens
        )
    }

    private func cardsForTl(_ cidsIn: [String], sn: String, pos: String) -> [UniversalCard] {
        var cids = cidsIn
        if let cid = TlGrammarRules.closedTl[sn]?.cardId, !cids.contains(cid) {
            cids.insert(cid, at: 0)
        }
        if cids.isEmpty { cids.append(TlGrammarRules.posFallbackCardsTl[pos] ?? "tl:pos:noun") }
        return helper.cardsForIds(cids)
    }

    private func analyzeWord(_ raw: String, prevN: String, nextN: String) -> (UniversalEntry?, [String]) {
        let sn = TlGrammarRules.foldTl(raw)
        var cnotes: [String] = []

        if sn == "na" { return (analyzeNaToken(raw, prevN: prevN, nextN: nextN), cnotes) }

        if sn == "kita" && Self.kitaRecipNexts.contains(nextN) {
            let unote = helper.firstUsageNote(tlLex("kita"))
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "kita", pos: "verb", shortGloss: "see / meet up",
                    senses: ["colloquial short imperative of magkita (‘meet up / see each other’)"],
                    cards: cardsForTl(["tl:voice:mag_nag"], sn: sn, pos: "verb"), subpos: "reciprocal",
                    morphemes: [MorphemePiece(form: raw, gloss: "meet", role: "verb")],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
                )
            )
            return (entry, cnotes)
        }

        if let c = TlGrammarRules.chatColloqTl[sn] {
            cnotes.append(c.note)
            let u1 = helper.firstUsageNote(tlLex(sn))
            let unote = u1.isEmpty ? helper.firstUsageNote(tlLex(c.stdLemma)) : u1
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: c.stdLemma, pos: c.pos, shortGloss: c.shortGloss, senses: [c.note],
                    cards: cardsForTl([c.cardId], sn: sn, pos: c.pos), subpos: "colloq_tl",
                    morphemes: [MorphemePiece(form: raw, gloss: c.shortGloss, role: c.pos)],
                    features: ["register": "colloq"],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote.isEmpty ? c.note : unote,
                        extraConcepts: ["core:register"]
                    )
                )
            )
            return (entry, cnotes)
        }

        if let cl = TlGrammarRules.closedTl[sn] {
            return (buildClosedEntry(raw, sn: sn, cl: cl), cnotes)
        }

        return (analyzeMorphLexAndFallback(raw, sn: sn), cnotes)
    }

    private func analyzeNaToken(_ raw: String, prevN: String, nextN: String) -> UniversalEntry {
        let prevRows = prevN.isEmpty ? [] : tlLex(prevN)
        let nextRows = nextN.isEmpty ? [] : tlLex(nextN)
        let endsVowelOrN = prevN.last.map { Self.naLinkerBlockEnds.contains($0) } ?? false
        let prevIsMod = prevRows.first.map { Self.naLinkerPrevPos.contains($0.pos) } ?? false
        let nextIsNoun = nextRows.first?.pos == "noun" && !Self.naLinkerBlockVerbs.contains(prevN)
        let isLinker =
            !prevN.isEmpty && !nextN.isEmpty && !endsVowelOrN
            && !Self.naLinkerBlockPrevs.contains(prevN) && (prevIsMod || nextIsNoun)
        let unote = helper.firstUsageNote(tlLex("na"))
        if isLinker {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "na", pos: "part", shortGloss: "linker (pang-angkop)",
                    senses: ["modifier linker ‘na’ bridging consonant-final modifier and noun"],
                    cards: cardsForTl(["tl:syntax:linker"], sn: "na", pos: "part"), subpos: "linker",
                    morphemes: [MorphemePiece(form: raw, gloss: "linker", role: "part")],
                    features: ["linker": "na"],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, extraConcepts: ["tl:na_ng_linker"]
                    )
                )
            )
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "na", pos: "adv", shortGloss: "already / now",
                senses: ["second-position aspect enclitic ‘already / now’"],
                cards: cardsForTl(["tl:clitic:aspect_attitude"], sn: "na", pos: "adv"), subpos: "enclitic",
                morphemes: [MorphemePiece(form: raw, gloss: "already / now", role: "adv")],
                features: ["enclitic": "aspect"],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, extraConcepts: ["tl:second_position_enclitics"]
                )
            )
        )
    }

    private func buildClosedEntry(_ raw: String, sn: String, cl: TlGrammarRules.ClosedSpec) -> UniversalEntry {
        let u1 = helper.firstUsageNote(tlLex(sn))
        let unote = u1.isEmpty ? helper.firstUsageNote(tlLex(cl.lemma)) : u1
        var extraC: [String] = []
        if Self.caseMarkerSet.contains(sn) { extraC.append("tl:ang_ng_sa_markers") }
        if TlGrammarRules.encliticsSetTl.contains(sn) { extraC.append("tl:second_position_enclitics") }
        let feats: [String: String]
        switch sn {
        case "tayo", "natin", "atin": feats = ["clusivity": "incl"]
        case "kami", "namin", "amin": feats = ["clusivity": "excl"]
        default: feats = [:]
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.shortGloss, senses: [cl.shortGloss],
                cards: cardsForTl([cl.cardId], sn: sn, pos: cl.pos), subpos: cl.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: cl.shortGloss, role: cl.pos)],
                features: feats,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: extraC)
            )
        )
    }

    private func analyzeMorphLexAndFallback(_ raw: String, sn: String) -> UniversalEntry? {
        let lexRows = tlLex(sn)
        let inflRows = tlInfl(sn)

        if let morph = TlGrammarRules.analyzeTagalogMorphology(sn, hasRoot: hasRoot) {
            return buildMorphEntry(raw, sn: sn, morph: morph, lexRows: lexRows)
        }

        if let top = lexRows.first {
            let lemOut =
                top.pos != "propn"
                ? TlGrammarRules.foldTl(top.lemma) : (raw.first?.isUppercase == true ? raw : top.lemma)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: lemOut, pos: top.pos, shortGloss: top.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(top.senses),
                    cards: cardsForTl([], sn: sn, pos: top.pos), subpos: top.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: top.shortGloss, role: top.pos)],
                    meta: V2NotesConcepts(usageNotes: top.usageNotes, extraNote: top.preferredNote)
                )
            )
        }

        if let inf = inflRows.first {
            return buildInflEntry(raw, sn: sn, inf: inf)
        }
        return buildTaglishOrFallback(raw, sn: sn)
    }

    private func buildInflEntry(_ raw: String, sn: String, inf: GrammarInflRow) -> UniversalEntry {
        let rRows = tlLex(TlGrammarRules.foldTl(inf.lemma))
        let short = rRows.first?.shortGloss ?? inf.lemma
        let vcid =
            sn.hasSuffix("an")
            ? "tl:voice:an_lf" : (inf.features.contains("PFOC") ? "tl:voice:in_pf" : "tl:voice:um")
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: TlGrammarRules.foldTl(inf.lemma), pos: inf.pos, shortGloss: short,
                senses: ["\(inf.features) form of \(inf.lemma) (\(short))"],
                cards: cardsForTl([vcid], sn: sn, pos: inf.pos), subpos: inf.features,
                morphemes: [MorphemePiece(form: raw, gloss: short, role: inf.pos)],
                features: ["unimorph": inf.features], paradigm: ["ugat": inf.lemma],
                meta: V2NotesConcepts(
                    usageNotes: rRows.first?.usageNotes ?? "",
                    extraConcepts: ["tl:austronesian_focus_voice"]
                )
            )
        )
    }

    private func buildTaglishOrFallback(_ raw: String, sn: String) -> UniversalEntry? {
        if let hyph = sn.firstIndex(of: "-"), hyph > sn.startIndex {
            let lp = String(sn[..<hyph])
            let rp = String(sn[sn.index(after: hyph)...])
            if (lp == "nag" || lp == "mag" || lp == "pag") && rp.count >= 3 {
                let cid = lp == "pag" ? "tl:adj:ma_pag" : "tl:voice:mag_nag"
                let posH = lp == "pag" ? "noun" : "verb"
                let rGl = tlLex(rp).first?.shortGloss ?? rp
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: rp, pos: posH, shortGloss: rGl, senses: ["\(lp)- + \(rp) (\(rGl))"],
                        cards: cardsForTl([cid], sn: sn, pos: posH), subpos: "\(lp)_hyphen",
                        morphemes: [
                            MorphemePiece(form: "\(lp)-", gloss: "actor focus", role: "prefix"),
                            MorphemePiece(form: rp, gloss: rGl, role: "root")
                        ],
                        features: ["prefix": lp], paradigm: ["ugat": rp],
                        meta: V2NotesConcepts(extraConcepts: ["tl:austronesian_focus_voice"])
                    )
                )
            }
        }
        if V2GrammarPackHelper.isAsciiDigits(raw) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "num", shortGloss: raw, senses: ["number \(raw)"],
                    cards: cardsForTl([], sn: sn, pos: "num"), subpos: "digit",
                    morphemes: [MorphemePiece(form: raw, gloss: raw, role: "num")]
                )
            )
        }
        if raw.first?.isUppercase == true && raw.contains(where: \.isLetter) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: raw, senses: ["proper name \(raw)"],
                    cards: cardsForTl([], sn: sn, pos: "propn"), subpos: "name",
                    morphemes: [MorphemePiece(form: raw, gloss: raw, role: "propn")]
                )
            )
        }
        return nil
    }

    private func buildMorphEntry(
        _ raw: String, sn: String, morph: TlGrammarRules.MorphResult, lexRows: [GrammarLexRow]
    ) -> UniversalEntry {
        let root = morph.root
        let rTop = tlLex(root).first
        let dTop = lexRows.first
        let pos = morph.pos.isEmpty ? (dTop?.pos ?? rTop?.pos ?? "verb") : morph.pos
        let short = dTop?.shortGloss ?? rTop?.shortGloss ?? root
        let rGl = rTop?.shortGloss ?? root
        let morphsOut = morph.morphemes.map { m in
            (m.role == "root" && m.gloss == root) ? MorphemePiece(form: m.form, gloss: rGl, role: m.role) : m
        }
        let senses =
            dTop.map { V2GrammarPackHelper.splitSenses($0.senses) }
            ?? ["\(morph.subpos) form of root ‘\(root)’ (\(rGl))"]
        let unote = (dTop != nil && !dTop!.usageNotes.isEmpty) ? dTop!.usageNotes : (rTop?.usageNotes ?? "")
        var extraC = ["tl:austronesian_focus_voice"]
        if morph.features["infix"] != nil { extraC.append("tl:infixes_um_in") }
        if morph.features["redup"] == "CV" { extraC.append("tl:cv_reduplication_aspect") }
        if morph.features["linker"] != nil { extraC.append("tl:na_ng_linker") }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: root, pos: pos, shortGloss: short, senses: senses,
                cards: cardsForTl(morph.cards, sn: sn, pos: pos), subpos: morph.subpos,
                morphemes: morphsOut, features: morph.features, paradigm: ["ugat": root],
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote: unote.isEmpty ? "Salitang-ugat (root): \(root) (\(rGl))." : unote,
                    extraConcepts: extraC
                )
            )
        )
    }
}
