import Foundation

/// Dedicated offline Bahasa Melayu (`ms`) grammar & morphology analyzer backed by
/// `malay-grammar-v1.sqlite`.
final class MsGrammarAnalyzer: V2GrammarAnalyzing {
    private static let tengahNounNexts: Set<String> = ["hari", "malam", "jalan"]

    let helper: V2GrammarPackHelper
    private let knownRoots: Set<String>

    init(store: GrammarV2PackStore) {
        let h = V2GrammarPackHelper(store: store, isRtl: false)
        self.helper = h
        var roots = h.loadSingleWordKnownRoots(includeInflectionLemmas: false)
        roots.formUnion(MsGrammarRules.protectedRootsMs)
        roots.formUnion(MsGrammarRules.closedMs.keys)
        roots.formUnion(MsGrammarRules.penjodohBilanganMs.keys)
        self.knownRoots = roots
    }

    private func hasRoot(_ cand: String) -> Bool {
        cand.count >= 3 && knownRoots.contains(cand)
    }

    private func msLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexSea(norm)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawItems = helper.scanStandardChunks(text, chunkRegex: MsGrammarRules.tokenRegexMs) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: MsGrammarRules.punctRegexMs) {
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
            prevMap[wi] = k > 0 ? MsGrammarRules.foldMs(rawItems[wIdxs[k - 1]].raw) : ""
            nextMap[wi] = k + 1 < wIdxs.count ? MsGrammarRules.foldMs(rawItems[wIdxs[k + 1]].raw) : ""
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
            let sn = MsGrammarRules.foldMs(item.raw)
            let nxt = nextMap[idx] ?? ""
            var rm: UniversalRegisterFlag? = (sn == "ke" && !nxt.isEmpty) ? nil : helper.store.registerMarkers[sn]
            if sn == "tengah" && (nxt.isEmpty || Self.tengahNounNexts.contains(nxt)) { rm = nil }
            if let rm {
                regFlags.append(
                    UniversalRegisterFlag(
                        surface: item.raw, variety: rm.variety, localForm: rm.localForm,
                        stdEquiv: rm.stdEquiv, note: rm.note
                    )
                )
            }
            var (prim, cnotes) = analyzeWord(item.raw, prevN: prevMap[idx] ?? "", nextN: nxt)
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
                MsGrammarRules.foldMs(text), regex: MsGrammarRules.phrasePunctRegex, with: " "
            )
        )
        let phrases = helper.matchPhrases(tokJoined: normMsg)
        let wToks = tokens.filter { $0.kind == "word" }
        let regStatus = regFlags.isEmpty ? "standard" : "chat_slang_detected"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: MsGrammarRules.detectConstructionsMs(wToks), tokens: tokens
        )
    }

    private func cardsForMs(_ cidsIn: [String], sn: String, pos: String) -> [UniversalCard] {
        var cids = cidsIn
        if let cid = MsGrammarRules.closedMs[sn]?.cardId, !cids.contains(cid) {
            cids.insert(cid, at: 0)
        }
        if cids.isEmpty {
            cids.append(MsGrammarRules.posFallbackCardsMs[pos] ?? "ms:pos:noun")
        }
        return helper.cardsForIds(cids)
    }

    private func analyzeWord(_ raw: String, prevN: String, nextN: String) -> (UniversalEntry?, [String]) {
        let sn = MsGrammarRules.foldMs(raw)
        var cnotes: [String] = []

        if sn == "ke" && nextN.isEmpty && !prevN.isEmpty {
            let note = "Clause-final spoken Malay ‘… ke?’ = interrogative ‘-kah / adakah’."
            cnotes.append(note)
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "kah", pos: "part_interrog", shortGloss: "yes/no Q? (spoken -kah)",
                    senses: [note], cards: cardsForMs(["ms:q:adakah_macam_mana"], sn: sn, pos: "part_interrog"),
                    subpos: "colloq_q", morphemes: [MorphemePiece(form: raw, gloss: "Q? (-kah)", role: "part")],
                    features: ["q": "yes", "register": "colloq"],
                    meta: V2NotesConcepts(
                        extraNote: note, conceptPos: "part", extraConcepts: ["core:question", "core:register"]
                    )
                )
            )
            return (entry, cnotes)
        }

        if sn == "tengah" && !nextN.isEmpty && !Self.tengahNounNexts.contains(nextN),
            msLex(nextN).first?.pos == "verb"
        {
            let note = "Before a verb in spoken Malay, ‘tengah’ means ‘currently ~ing’ (= sedang)."
            cnotes.append(note)
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "sedang", pos: "aux", shortGloss: "currently ~ing (spoken)",
                    senses: [note], cards: cardsForMs(["ms:aux:aspect_modal"], sn: sn, pos: "aux"),
                    subpos: "prog_colloq", morphemes: [MorphemePiece(form: raw, gloss: "currently ~ing", role: "aux")],
                    features: ["aspect": "prog", "register": "colloq"],
                    meta: V2NotesConcepts(extraNote: note, extraConcepts: ["core:progressive"])
                )
            )
            return (entry, cnotes)
        }

        if let c = MsGrammarRules.chatColloqMs[sn] {
            cnotes.append(c.note)
            let unote = helper.firstUsageNote(msLex(c.stdLemma))
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: c.stdLemma, pos: c.pos, shortGloss: c.shortGloss,
                    senses: [c.note], cards: cardsForMs([c.cardId], sn: sn, pos: c.pos),
                    subpos: "colloq_ms",
                    morphemes: [MorphemePiece(form: raw, gloss: "= \(c.stdLemma) (\(c.shortGloss))", role: c.pos)],
                    features: ["register": "colloq_ms"],
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote.isEmpty ? c.note : unote,
                        extraConcepts: ["core:register"]
                    )
                )
            )
            return (entry, cnotes)
        }

        if let clDesc = MsGrammarRules.penjodohBilanganMs[sn],
            MsGrammarRules.numeralsMs.contains(prevN) || V2GrammarPackHelper.isAsciiDigits(prevN)
        {
            let head = clDesc.components(separatedBy: " (").first ?? clDesc
            let entry = helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sn, pos: "classifier", shortGloss: String(head.prefix(22)),
                    senses: [clDesc], cards: cardsForMs(["ms:cl:penjodoh"], sn: sn, pos: "classifier"),
                    subpos: "penjodoh_bilangan",
                    morphemes: [MorphemePiece(form: raw, gloss: "classifier", role: "classifier")],
                    meta: V2NotesConcepts(extraNote: clDesc, extraConcepts: ["ms:penjodoh_bilangan"])
                )
            )
            return (entry, cnotes)
        }

        if let cl = MsGrammarRules.closedMs[sn] {
            return (buildClosedEntry(raw, sn: sn, cl: cl), cnotes)
        }

        return (analyzeLexOrDeaffix(raw, sn: sn), cnotes)
    }

    private func buildClosedEntry(_ raw: String, sn: String, cl: MsGrammarRules.ClosedSpec) -> UniversalEntry {
        let u1 = helper.firstUsageNote(msLex(sn))
        let unote = u1.isEmpty ? helper.firstUsageNote(msLex(cl.lemma.lowercased())) : u1
        let feats: [String: String] =
            sn == "kita" ? ["clusivity": "incl"] : (sn == "kami" ? ["clusivity": "excl"] : [:])
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.shortGloss, senses: [cl.shortGloss],
                cards: cardsForMs([cl.cardId], sn: sn, pos: cl.pos), subpos: cl.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: cl.shortGloss, role: cl.pos)],
                features: feats, meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func analyzeLexOrDeaffix(_ raw: String, sn: String) -> UniversalEntry? {
        let lexRows = msLex(sn)
        if let deaff = IdGrammarRules.deaffixAustronesian(
            sn, hasRoot: hasRoot, protectedRoots: MsGrammarRules.protectedRootsMs, lang: "ms"
        ) {
            return buildDeaffixedEntry(raw, sn: sn, deaff: deaff, lexRows: lexRows)
        }

        if let top = lexRows.first {
            let lemOut =
                top.pos != "propn"
                ? MsGrammarRules.foldMs(top.lemma) : (raw.first?.isUppercase == true ? raw : top.lemma)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: lemOut, pos: top.pos, shortGloss: top.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(top.senses),
                    cards: cardsForMs([], sn: sn, pos: top.pos), subpos: top.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: top.shortGloss, role: top.pos)],
                    meta: V2NotesConcepts(usageNotes: top.usageNotes, extraNote: top.preferredNote)
                )
            )
        }

        if V2GrammarPackHelper.isAsciiDigits(raw) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "num", shortGloss: raw, senses: ["number \(raw)"],
                    cards: cardsForMs([], sn: sn, pos: "num"), subpos: "digit",
                    morphemes: [MorphemePiece(form: raw, gloss: raw, role: "num")]
                )
            )
        }

        if raw.first?.isUppercase == true && raw.contains(where: \.isLetter) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: raw, senses: ["proper noun \(raw)"],
                    cards: cardsForMs([], sn: sn, pos: "propn"), subpos: "name",
                    morphemes: [MorphemePiece(form: raw, gloss: raw, role: "propn")]
                )
            )
        }

        return nil
    }

    private func buildDeaffixedEntry(
        _ raw: String, sn: String, deaff: IdGrammarRules.DeaffixResult, lexRows: [GrammarLexRow]
    ) -> UniversalEntry {
        let root = deaff.root
        let rTop = msLex(root).first
        let dTop = lexRows.first
        let pos = resolveDeaffixedPos(deaff, dTop: dTop, rTop: rTop)
        let short = dTop?.shortGloss ?? rTop?.shortGloss ?? root
        let rGl = rTop?.shortGloss ?? root
        let senses: [String]
        if let dTop {
            senses = V2GrammarPackHelper.splitSenses(dTop.senses)
        } else if let rTop {
            senses = ["imbuhan form of kata dasar ‘\(root)’ (\(rTop.shortGloss))"]
        } else {
            senses = [root]
        }
        let morphs = deaff.lead + [MorphemePiece(form: root, gloss: rGl, role: "root")] + deaff.trail
        let unote = (dTop != nil && !dTop!.usageNotes.isEmpty) ? dTop!.usageNotes : (rTop?.usageNotes ?? "")
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: root, pos: pos, shortGloss: short, senses: senses,
                cards: cardsForMs(deaff.cards, sn: sn, pos: pos), subpos: deaff.kind,
                morphemes: morphs, features: deaff.features, paradigm: ["kata_dasar": root],
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote: unote.isEmpty ? "Kata dasar: \(root) (\(rGl))." : unote,
                    extraConcepts: extraConceptsForDeaffixed(deaff.kind, pos: pos)
                )
            )
        )
    }

    private func resolveDeaffixedPos(
        _ deaff: IdGrammarRules.DeaffixResult, dTop: GrammarLexRow?, rTop: GrammarLexRow?
    ) -> String {
        var pos = deaff.pos.isEmpty ? (dTop?.pos ?? rTop?.pos ?? "verb") : deaff.pos
        if deaff.kind == "ter_form" && rTop?.pos == "adj" && deaff.trail.isEmpty { pos = "adj" }
        if deaff.kind == "proclitic" && MsGrammarRules.penjodohBilanganMs[deaff.root] != nil { pos = "classifier" }
        return pos
    }

    private func extraConceptsForDeaffixed(_ kind: String, pos: String) -> [String] {
        var extraC = ["ms:imbuhan_men_pen"]
        if kind == "kata_ganda_separa" || kind == "reduplication" {
            extraC.append("ms:gandaan_reduplication")
        } else if kind == "di_passive" {
            extraC.append("ms:passive_di_kena")
        } else if pos == "classifier" {
            extraC.append("ms:penjodoh_bilangan")
        }
        return extraC
    }
}
