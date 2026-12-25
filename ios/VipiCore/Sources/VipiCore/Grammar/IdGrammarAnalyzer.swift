import Foundation

/// Dedicated offline Indonesian (`id`) Austronesian affixation, circumfix, reduplication & Bahasa
/// Gaul grammar analyzer backed by `indonesian-grammar-v1.sqlite`.
final class IdGrammarAnalyzer: V2GrammarAnalyzing {
    private static let lagiParticleNexts: Set<String> = ["ya", "dong", "sih", "kok", "deh"]
    private static let lagiProgPrevs: Set<String> = [
        "saya", "aku", "gue", "gw", "kamu", "lu", "dia", "kita", "kami", "mereka", "sedang", "masih"
    ]

    let helper: V2GrammarPackHelper
    private let knownRoots: Set<String>

    init(store: GrammarV2PackStore) {
        let h = V2GrammarPackHelper(store: store, isRtl: false)
        self.helper = h
        var roots = h.loadSingleWordKnownRoots(includeInflectionLemmas: true)
        roots.formUnion(IdGrammarRules.protectedRootsId)
        roots.formUnion(IdGrammarRules.closedId.keys)
        self.knownRoots = roots
    }

    private func hasRoot(_ cand: String) -> Bool {
        cand.count >= 3 && knownRoots.contains(cand)
    }

    private func idLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexSea(norm)
    }

    private func idInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 8)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawItems = helper.scanStandardChunks(text, chunkRegex: IdGrammarRules.tokenRegexId) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: IdGrammarRules.punctRegexId) {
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
            prevMap[wi] = k > 0 ? IdGrammarRules.foldId(rawItems[wIdxs[k - 1]].raw) : ""
            nextMap[wi] = k + 1 < wIdxs.count ? IdGrammarRules.foldId(rawItems[wIdxs[k + 1]].raw) : ""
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
            let sn = IdGrammarRules.foldId(item.raw)
            let rm: UniversalRegisterFlag? =
                helper.store.registerMarkers[sn]
                ?? ((sn.contains("wkwk") && sn.allSatisfy { $0 == "w" || $0 == "k" })
                    ? helper.store.registerMarkers["wkwk"] : nil)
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
            if prim == nil, let rm { prim = buildRegFallbackEntry(item.raw, sn: sn, rm: rm) }
            tokens.append(
                UniversalToken(
                    kind: "word", raw: item.raw, startUtf16: item.startUtf16, endUtf16: item.endUtf16,
                    resolved: prim != nil, chatNotes: cnotes, primary: prim
                )
            )
        }

        let normMsg = V2GrammarPackHelper.collapseWhitespace(
            V2GrammarPackHelper.replaceAll(
                IdGrammarRules.foldId(text), regex: IdGrammarRules.phrasePunctRegex, with: " "
            )
        )
        let phrases = helper.matchPhrases(tokJoined: normMsg)
        let wToks = tokens.filter { $0.kind == "word" }
        let regStatus = regFlags.isEmpty ? "standard" : "chat_slang_detected"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: IdGrammarRules.detectConstructionsId(wToks), tokens: tokens
        )
    }

    private func cardsForId(_ cidsIn: [String], sn: String, pos: String) -> [UniversalCard] {
        var cids = cidsIn
        if let cid = IdGrammarRules.closedId[sn]?.cardId, !cids.contains(cid) {
            cids.insert(cid, at: 0)
        }
        if cids.isEmpty {
            cids.append(IdGrammarRules.posFallbackCardsId[pos] ?? "id:pos:noun")
        }
        return helper.cardsForIds(cids)
    }

    private func buildRegFallbackEntry(_ raw: String, sn: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.stdEquiv, pos: "intj", shortGloss: rm.stdEquiv,
                senses: [rm.note], cards: cardsForId([], sn: sn, pos: "intj"),
                subpos: rm.variety.lowercased(),
                morphemes: [MorphemePiece(form: raw, gloss: rm.stdEquiv, role: "intj")],
                features: ["register": rm.variety],
                meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
            )
        )
    }

    private func analyzeWord(_ raw: String, prevN: String, nextN: String) -> (UniversalEntry?, [String]) {
        let sn = IdGrammarRules.foldId(raw)
        var cnotes: [String] = []

        if let g = IdGrammarRules.chatGaulId[sn] {
            cnotes.append(g.note)
            let unote = helper.firstUsageNote(idLex(g.stdLemma))
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: g.stdLemma, pos: g.pos, shortGloss: g.shortGloss,
                    senses: [g.note], cards: cardsForId([g.cardId], sn: sn, pos: g.pos),
                    subpos: "gaul",
                    morphemes: [MorphemePiece(form: raw, gloss: "= \(g.stdLemma) (\(g.shortGloss))", role: g.pos)],
                    features: ["register": "gaul"],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote.isEmpty ? g.note : unote,
                        extraConcepts: ["core:register"]
                    )
                )
            )
            return (entry, cnotes)
        }

        if let cl = IdGrammarRules.closedId[sn] {
            return (buildClosedEntry(raw, sn: sn, cl: cl, prevN: prevN, nextN: nextN), cnotes)
        }

        let lexRows = idLex(sn)
        let inflRows = idInfl(sn)
        if let deaff = IdGrammarRules.deaffixAustronesian(
            sn, hasRoot: hasRoot, protectedRoots: IdGrammarRules.protectedRootsId, lang: "id"
        ) {
            return (buildDeaffixedEntry(raw, sn: sn, deaff: deaff, lexRows: lexRows), cnotes)
        }

        if let inf = inflRows.first, lexRows.isEmpty {
            return (buildInflFallbackEntry(raw, sn: sn, inf: inf), cnotes)
        }

        if let top = lexRows.first {
            return (buildSimplexLexEntry(raw, sn: sn, top: top, inflRows: inflRows), cnotes)
        }

        if V2GrammarPackHelper.isAsciiDigits(raw) {
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "num", shortGloss: raw, senses: ["number \(raw)"],
                    cards: cardsForId([], sn: sn, pos: "num"), subpos: "digit",
                    morphemes: [MorphemePiece(form: raw, gloss: raw, role: "num")]
                )
            )
            return (entry, cnotes)
        }

        if raw.first?.isUppercase == true && raw.contains(where: \.isLetter) {
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: raw, senses: ["proper noun \(raw)"],
                    cards: cardsForId([], sn: sn, pos: "propn"), subpos: "name",
                    morphemes: [MorphemePiece(form: raw, gloss: raw, role: "propn")]
                )
            )
            return (entry, cnotes)
        }

        return (nil, cnotes)
    }

    private func buildClosedEntry(
        _ raw: String, sn: String, cl: IdGrammarRules.ClosedSpec, prevN: String, nextN: String
    ) -> UniversalEntry {
        var cpos = cl.pos
        var cgl = cl.shortGloss
        var cid = cl.cardId
        if sn == "lagi" && !nextN.isEmpty && !Self.lagiParticleNexts.contains(nextN) {
            if prevN.isEmpty || Self.lagiProgPrevs.contains(prevN) {
                cpos = "aux"
                cgl = "currently ~ing (spoken sedang)"
                cid = "id:aux:aspect_modal"
            }
        }
        let unote = helper.firstUsageNote(idLex(sn))
        let feats: [String: String] =
            sn == "kita" ? ["clusivity": "incl"] : (sn == "kami" ? ["clusivity": "excl"] : [:])
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: cl.lemma, pos: cpos, shortGloss: cgl, senses: [cgl],
                cards: cardsForId([cid], sn: sn, pos: cpos), subpos: cl.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: cgl, role: cpos)],
                features: feats, meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func buildDeaffixedEntry(
        _ raw: String, sn: String, deaff: IdGrammarRules.DeaffixResult, lexRows: [GrammarLexRow]
    ) -> UniversalEntry {
        let root = deaff.root
        let rTop = idLex(root).first
        let dTop = lexRows.first
        let pos = resolveDeaffixedPos(sn, deaff: deaff, dTop: dTop, rTop: rTop)
        let short = dTop?.shortGloss ?? rTop?.shortGloss ?? root
        let rGl = rTop?.shortGloss ?? root
        let senses: [String]
        if let dTop {
            senses = V2GrammarPackHelper.splitSenses(dTop.senses)
        } else if let rTop {
            senses = ["derived from root ‘\(root)’ (\(rTop.shortGloss))"]
        } else {
            senses = [root]
        }
        let morphs = deaff.lead + [MorphemePiece(form: root, gloss: rGl, role: "root")] + deaff.trail
        let unote = (dTop != nil && !dTop!.usageNotes.isEmpty) ? dTop!.usageNotes : (rTop?.usageNotes ?? "")
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: root, pos: pos, shortGloss: short, senses: senses,
                cards: cardsForId(deaff.cards, sn: sn, pos: pos), subpos: deaff.kind,
                morphemes: morphs, features: deaff.features, paradigm: ["root": root],
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote: unote.isEmpty ? "Kata dasar (root): \(root) (\(rGl))." : unote,
                    extraConcepts: extraConceptsForDeaffixed(deaff.kind)
                )
            )
        )
    }

    private func resolveDeaffixedPos(
        _ sn: String, deaff: IdGrammarRules.DeaffixResult, dTop: GrammarLexRow?, rTop: GrammarLexRow?
    ) -> String {
        var pos = deaff.pos.isEmpty ? (dTop?.pos ?? rTop?.pos ?? "verb") : deaff.pos
        if deaff.kind == "ter_form" && rTop?.pos == "adj" && deaff.trail.isEmpty { pos = "adj" }
        switch sn {
        case "sebuah", "seorang": return "det"
        case "sebagai": return "prep"
        case "sebelumnya", "sesungguhnya": return "adv"
        default: return pos
        }
    }

    private func extraConceptsForDeaffixed(_ kind: String) -> [String] {
        switch kind {
        case "meN_verb": return ["id:men_nasal_assimilation"]
        case "di_passive", "ter_form": return ["id:passive_di_ter"]
        case "reduplication": return ["id:reduplication_types"]
        case "circumfix": return ["id:circumfixes_kan_i"]
        default: return []
        }
    }

    private func buildInflFallbackEntry(_ raw: String, sn: String, inf: GrammarInflRow) -> UniversalEntry {
        let rRows = idLex(IdGrammarRules.foldId(inf.lemma))
        let short = rRows.first?.shortGloss ?? inf.lemma
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: IdGrammarRules.foldId(inf.lemma), pos: inf.pos, shortGloss: short,
                senses: ["\(inf.features) form of \(inf.lemma) (\(short))"],
                cards: cardsForId([], sn: sn, pos: inf.pos), subpos: inf.features,
                morphemes: [MorphemePiece(form: raw, gloss: short, role: inf.pos)],
                features: ["unimorph": inf.features], paradigm: ["root": inf.lemma],
                meta: V2NotesConcepts(usageNotes: rRows.first?.usageNotes ?? "")
            )
        )
    }

    private func buildSimplexLexEntry(
        _ raw: String, sn: String, top: GrammarLexRow, inflRows: [GrammarInflRow]
    ) -> UniversalEntry {
        var lemOut = top.pos != "propn" ? IdGrammarRules.foldId(top.lemma) : top.lemma
        if let firstInfl = inflRows.first,
            IdGrammarRules.foldId(firstInfl.lemma) != sn,
            top.pos == "verb" || top.pos == "noun"
        {
            lemOut = IdGrammarRules.foldId(firstInfl.lemma)
        }
        if raw.first?.isUppercase == true && top.pos == "propn" { lemOut = raw }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: lemOut, pos: top.pos, shortGloss: top.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(top.senses),
                cards: cardsForId([], sn: sn, pos: top.pos), subpos: top.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: top.shortGloss, role: top.pos)],
                meta: V2NotesConcepts(usageNotes: top.usageNotes, extraNote: top.preferredNote)
            )
        )
    }
}
