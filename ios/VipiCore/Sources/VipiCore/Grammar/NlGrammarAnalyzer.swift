import Foundation

/// Offline Dutch (`nl`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class NlGrammarAnalyzer: V2GrammarAnalyzing {
    let helper: V2GrammarPackHelper
    private let sepPrefixes: [String]
    private let sepPrefixSet: Set<String>

    init(store: GrammarV2PackStore) {
        let h = V2GrammarPackHelper(store: store, isRtl: false)
        self.helper = h
        let prefs = h.loadOrderedSepPrefixes()
        self.sepPrefixes = prefs
        self.sepPrefixSet = Set(prefs)
    }

    private func nlLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 700)
    }

    private func nlInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInflByFreq(norm, limit: 16)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: NlGrammarRules.rawChunkRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: NlGrammarRules.punctRegex) {
                kind = "punct"
            } else if V2GrammarPackHelper.isAsciiDigits(v) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: NlGrammarRules.letterRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        let wPieceIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var pieceToOrd: [Int: Int] = [:]
        for (ord, pi) in wPieceIdxs.enumerated() { pieceToOrd[pi] = ord }

        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16))
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "nl:pos:propn_num"))
            default:
                let ord = pieceToOrd[pi] ?? 0
                let prevRaw = ord > 0 ? rawPieces[wPieceIdxs[ord - 1]].raw : ""
                let nextRaw = ord + 1 < wPieceIdxs.count ? rawPieces[wPieceIdxs[ord + 1]].raw : ""
                let prevTok = tokens.last
                let sentStart =
                    prevTok == nil
                    || (prevTok?.kind == "punct" && NlGrammarRules.endPuncts.contains(prevTok?.raw ?? ""))
                let norm = NlGrammarRules.foldNl(piece.raw)
                let rm = helper.store.registerMarkers[norm]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim = analyzeWord(piece.raw, prevRaw: prevRaw, nextRaw: nextRaw, isSentStart: sentStart)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let joined = wordIdxs.map { NlGrammarRules.foldNl(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let constructions = NlGrammarRules.detectConstructionsNl(
            tokens: &tokens,
            sepPrefixSet: sepPrefixSet,
            sepCard: helper.store.cards["nl:sep_verb"],
            getLex: nlLex
        )
        let hasSpokenContr = wordIdxs.contains { tokens[$0].primary?.features["contraction"] == "yes" }
        let lemsSeen = Set(wordIdxs.compactMap { tokens[$0].primary?.lemma })
        let regStatus: String
        if !regFlags.isEmpty || hasSpokenContr {
            regStatus = "chat_slang_detected"
        } else if lemsSeen.contains("u") || lemsSeen.contains("uw") {
            regStatus = "formal_u"
        } else {
            regStatus = "standard"
        }
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func enrichCards(
        _ base: [UniversalCard], norm: String, lem: String, pos: String, subpos: String = ""
    ) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        let ln = NlGrammarRules.foldNl(lem)
        if NlGrammarRules.modalParticlesNl.contains(norm) && (pos == "part" || pos == "adv") {
            push("nl:part:modal", front: true)
        } else if ["kunnen", "moeten", "willen", "mogen", "hoeven"].contains(ln) {
            push("nl:modal:verb", front: true)
        } else if ["zijn", "hebben", "worden", "zullen"].contains(ln) && (pos == "aux" || pos == "verb") {
            push("nl:aux:core", front: true)
        } else if ["niet", "nooit", "niets", "niemand"].contains(norm) || ln == "geen" {
            push("nl:neg:niet_geen", front: true)
        }
        if !out.isEmpty { return out }
        push(defaultNlCardId(norm: norm, pos: pos, subpos: subpos))
        return out
    }

    private func defaultNlCardId(norm: String, pos: String, subpos: String) -> String {
        if norm == "de" || norm == "het" || norm == "een" { return "nl:det:de_het" }
        switch pos {
        case "det": return "nl:det:dem_poss"
        case "pron": return "nl:pron:core"
        case "prep": return "nl:prep:core"
        case "conj_sub": return "nl:conj:sub"
        case "conj": return "nl:conj:coord"
        case "adj": return "nl:pos:adj"
        case "adv", "part", "intj": return norm == "te" ? "nl:form:NFIN" : "nl:pos:adv"
        case "propn", "num": return "nl:pos:propn_num"
        case "verb", "aux":
            if subpos.contains("ptcp") { return "nl:form:PTCP" }
            return norm.hasSuffix("en") ? "nl:form:NFIN" : "nl:tense:PRS"
        default: return "nl:pos:noun"
        }
    }

    private func analyzeWord(
        _ raw: String, prevRaw: String, nextRaw: String, isSentStart: Bool
    ) -> UniversalEntry? {
        let norm = NlGrammarRules.foldNl(raw)
        let prevN = NlGrammarRules.foldNl(prevRaw)
        let nextN = NlGrammarRules.foldNl(nextRaw)
        if let e = analyzeContractionOrPronAdv(raw, norm: norm, nextN: nextN) { return e }
        if let e = analyzeContextDisambig(
            raw, norm: norm, prevN: prevN, nextRaw: nextRaw, nextN: nextN, isSentStart: isSentStart)
        {
            return e
        }
        if let e = analyzeCoreClosed(raw, norm: norm) { return e }
        if let e = analyzeLexOrInfl(raw, norm: norm, prevN: prevN) { return e }
        if let e = tryDiminutive(raw, norm: norm) { return e }
        if let e = trySeparableParticiple(raw, norm: norm) { return e }
        if let e = tryCompound(raw, norm: norm) { return e }
        if let e = tryMorphFallback(raw, norm: norm) { return e }
        if raw.first?.isUppercase == true {
            let gl = String(raw.prefix(18))
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: raw, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(raw))"], cards: helper.cards("nl:pos:propn_num"),
                    subpos: "name", morphemes: [MorphemePiece(form: raw, gloss: gl, role: "propn")]
                )
            )
        }
        return nil
    }

    private func analyzeContractionOrPronAdv(_ raw: String, norm: String, nextN: String) -> UniversalEntry? {
        if let contr = NlGrammarRules.contrNl[norm] {
            var cpos = contr.pos
            var cgl = contr.gloss
            if norm == "'t" {
                let nextLex = nlLex(nextN)
                let nextInfl = nlInfl(nextN)
                let isArt =
                    (nextLex.first.map { $0.pos == "noun" || $0.pos == "adj" } ?? false)
                    || (nextInfl.first.map { $0.pos == "noun" || $0.pos == "adj" } ?? false)
                    || nextN.hasSuffix("je") || nextN.hasSuffix("jes")
                cpos = isArt ? "det" : "pron"
                cgl = isArt ? "the (n.)" : "it"
            }
            var feats: [String: String] = ["contraction": "yes"]
            if contr.lemma == "het" && cpos == "det" { feats["gen"] = "n" }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: contr.lemma, pos: cpos, shortGloss: cgl,
                    senses: ["spoken Dutch contraction of \(contr.std) (\(cgl))"],
                    cards: helper.cards("nl:contr:spoken"), subpos: "spoken contr.",
                    morphemes: [MorphemePiece(form: raw, gloss: cgl, role: cpos)],
                    features: feats,
                    meta: V2NotesConcepts(
                        extraNote: "Spoken & chat contraction of \(contr.std).",
                        extraConcepts: ["core:clitic", "nl:de_vs_het"]
                    )
                )
            )
        }
        guard let pa = NlGrammarRules.parsePronominalAdverbNl(norm) else { return nil }
        let unote = helper.firstUsageNote(nlLex("er"))
        let pHead = V2GrammarPackHelper.beforeFirst(" ", in: pa.prepGloss)
        let bHead = V2GrammarPackHelper.beforeFirst(" ", in: pa.baseGloss)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: norm, pos: "adv", shortGloss: "\(pHead) + \(bHead)",
                senses: ["pronominal adverb (\(pa.base) + \(pa.prepGloss)) replacing preposition + inanimate pronoun"],
                cards: helper.cards("nl:er:pron_adv"), subpos: "pron.adv",
                morphemes: [
                    MorphemePiece(form: pa.base, gloss: pa.baseGloss, role: "adv"),
                    MorphemePiece(form: pa.rest, gloss: pa.prepGloss, role: "prep")
                ],
                features: ["pron_adv": "yes"],
                meta: V2NotesConcepts(
                    usageNotes: unote,
                    extraNote: unote.isEmpty ? "Fused pronominal adverb: \(pa.base) + \(pa.prepGloss)." : unote,
                    extraConcepts: ["nl:er_pronominal"]
                )
            )
        )
    }

    private func analyzeContextDisambig(
        _ raw: String, norm: String, prevN: String, nextRaw: String, nextN: String, isSentStart: Bool
    ) -> UniversalEntry? {
        if norm == "het" { return analyzeHet(raw, prevN: prevN, nextRaw: nextRaw, nextN: nextN) }
        if norm == "dat" { return analyzeDat(raw, prevN: prevN, nextN: nextN) }
        if norm == "die" { return analyzeDie(raw, nextN: nextN) }
        if norm == "zijn" { return analyzeZijnPoss(raw, prevN: prevN, nextN: nextN) }
        if norm == "maar" && !isSentStart && !prevN.isEmpty && prevN != "," {
            return analyzeMaarModal(raw, prevN: prevN)
        }
        return nil
    }

    private func analyzeDie(_ raw: String, nextN: String) -> UniversalEntry {
        let isDet = nlLex(nextN).contains { $0.pos == "noun" || $0.pos == "adj" }
        let dp = isDet ? "det" : "pron"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "die", pos: dp, shortGloss: isDet ? "that / those" : "who / which / that",
                senses: [
                    isDet
                        ? "common-gender / plural demonstrative (‘that/those’)"
                        : "relative or demonstrative pronoun for de-words & plurals"
                ],
                cards: enrichCards([], norm: "die", lem: "die", pos: dp), subpos: "dem/rel c/pl",
                morphemes: [MorphemePiece(form: raw, gloss: "that/who", role: dp)],
                features: ["gen": "c"], meta: V2NotesConcepts(extraConcepts: ["nl:de_vs_het"])
            )
        )
    }

    private func analyzeZijnPoss(_ raw: String, prevN: String, nextN: String) -> UniversalEntry? {
        let subjSet: Set<String> = ["wij", "we", "zij", "ze", "jullie", "er", "dat", "dit"]
        guard nlLex(nextN).contains(where: { $0.pos == "noun" }), !subjSet.contains(prevN) else { return nil }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "zijn", pos: "det", shortGloss: "his / its",
                senses: ["3rd-person masculine/neuter possessive determiner (‘his / its’)"],
                cards: enrichCards([], norm: "zijn", lem: "zijn", pos: "det"), subpos: "poss",
                morphemes: [MorphemePiece(form: raw, gloss: "his/its", role: "det")],
                features: ["per": "3", "num": "sg"]
            )
        )
    }

    private func analyzeMaarModal(_ raw: String, prevN: String) -> UniversalEntry? {
        let impVerbs: Set<String> = ["laat", "zeg", "kom", "ga", "doe", "kijk"]
        let isAfterVerb =
            nlLex(prevN).first?.pos == "verb" || nlInfl(prevN).first?.pos == "verb" || impVerbs.contains(prevN)
        guard isAfterVerb else { return nil }
        let unote = helper.firstUsageNote(nlLex("maar"))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "maar", pos: "part", shortGloss: "just / feel free",
                senses: ["Dutch modal particle softening an imperative or granting warm permission"],
                cards: helper.cards("nl:part:modal"), subpos: "modal",
                morphemes: [MorphemePiece(form: raw, gloss: "just/go ahead", role: "part")],
                features: ["modal_particle": "yes"],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: ["nl:modal_particles"])
            )
        )
    }

    private func analyzeHet(_ raw: String, prevN: String, nextRaw: String, nextN: String) -> UniversalEntry {
        let isDet = isHetDeterminer(prevN: prevN, nextRaw: nextRaw, nextN: nextN)
        let hp = isDet ? "det" : "pron"
        let cid = isDet ? "nl:det:de_het" : "nl:pron:core"
        let cards = helper.store.cards["nl:det:de_het"] != nil ? helper.cards(cid) : []
        let unote = helper.firstUsageNote(nlLex("het"))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "het", pos: hp, shortGloss: isDet ? "the (n.)" : "it",
                senses: [isDet ? "neuter singular definite article" : "3rd-person singular neuter pronoun (‘it’)"],
                cards: cards, reading: "/ɦɛt/", subpos: isDet ? "n.sg" : "3sg n",
                morphemes: [MorphemePiece(form: raw, gloss: isDet ? "the (n.)" : "it", role: hp)],
                features: ["gen": "n", "num": "sg"],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: ["nl:de_vs_het"])
            )
        )
    }

    private func isHetDeterminer(prevN: String, nextRaw: String, nextN: String) -> Bool {
        guard !nextRaw.isEmpty, !NlGrammarRules.hetNonDetNext.contains(nextN) else { return false }
        let nextLex = nlLex(nextN)
        let nextInfl = nlInfl(nextN)
        let hasNomLex = nextLex.contains { $0.pos == "noun" || $0.pos == "adj" || $0.pos == "num" }
        let hasNomInfl = nextInfl.contains { $0.pos == "noun" || $0.pos == "adj" }
        let nextIsVerbOnly =
            NlGrammarRules.hetVerbOnlyNext.contains(nextN)
            || (!hasNomLex && !hasNomInfl && !nextInfl.isEmpty
                && nextInfl.allSatisfy { $0.pos == "verb" && !$0.features.contains("NFIN") })
        guard !nextIsVerbOnly else { return false }
        if prevN == "aan" || hasNomLex || hasNomInfl { return true }
        if nextInfl.contains(where: { $0.features.contains("NFIN") }) { return true }
        return nextRaw.count >= 5 && (nextRaw.first?.isUppercase == true || nextN.count >= 8)
    }

    private func analyzeDat(_ raw: String, prevN: String, nextN: String) -> UniversalEntry {
        let isConj = NlGrammarRules.datClSubjNext.contains(nextN) || NlGrammarRules.datConjPrev.contains(prevN)
        let isDet = !isConj && nlLex(nextN).contains { $0.pos == "noun" || $0.pos == "adj" }
        let dp = isConj ? "conj_sub" : (isDet ? "det" : "pron")
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "dat", pos: dp, shortGloss: "that",
                senses: [
                    isConj
                        ? "subordinating conjunction (‘that’, pushes verb to end)"
                        : "neuter demonstrative (‘that’)"
                ],
                cards: enrichCards([], norm: "dat", lem: "dat", pos: dp), subpos: isConj ? "bijzin" : "dem n",
                morphemes: [MorphemePiece(form: raw, gloss: "that", role: dp)],
                features: isConj ? [:] : ["gen": "n"],
                meta: V2NotesConcepts(extraConcepts: isConj ? [] : ["nl:de_vs_het"])
            )
        )
    }

    private func analyzeCoreClosed(_ raw: String, norm: String) -> UniversalEntry? {
        if let spec = NlGrammarRules.zijnFormsNl[norm] {
            let tCid =
                spec.features["tense"] == "past"
                ? "nl:tense:PST" : (spec.features["form"] == "ptcp" ? "nl:form:PTCP" : "nl:tense:PRS")
            let unote = helper.firstUsageNote(nlLex("zijn"))
            let short = norm == "geweest" ? "been" : (spec.subpos.contains("past") ? "was / were" : "am / is / are")
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "zijn", pos: "aux", shortGloss: short,
                    senses: ["zijn (‘to be’) — \(spec.subpos)"], cards: helper.cards("nl:aux:core", tCid),
                    subpos: spec.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: "be (\(spec.subpos))", role: "aux")],
                    features: spec.features,
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, conceptPos: "verb")
                )
            )
        }
        if let spec = NlGrammarRules.hebbenFormsNl[norm] {
            let tCid =
                spec.features["tense"] == "past"
                ? "nl:tense:PST" : (spec.features["form"] == "ptcp" ? "nl:form:PTCP" : "nl:tense:PRS")
            let unote = helper.firstUsageNote(nlLex("hebben"))
            let short = (spec.subpos.contains("past") || norm == "gehad") ? "had" : "have / has"
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "hebben", pos: "aux", shortGloss: short,
                    senses: ["hebben (‘to have’) — \(spec.subpos)"], cards: helper.cards("nl:aux:core", tCid),
                    subpos: spec.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: "have (\(spec.subpos))", role: "aux")],
                    features: spec.features,
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, conceptPos: "verb")
                )
            )
        }
        if let spec = NlGrammarRules.auxModalExactNl[norm] {
            let unote = helper.firstUsageNote(nlLex(spec.lemma))
            let feats: [String: String] =
                spec.subpos.contains("past")
                ? ["tense": "past"] : (spec.subpos == "ptcp" ? ["form": "ptcp"] : ["tense": "pres"])
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss,
                    senses: ["\(spec.gloss) (\(spec.lemma) — \(spec.subpos))"],
                    cards: enrichCards([], norm: norm, lem: spec.lemma, pos: spec.pos, subpos: spec.subpos),
                    subpos: spec.subpos, morphemes: [MorphemePiece(form: raw, gloss: spec.gloss, role: spec.pos)],
                    features: feats, meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, conceptPos: "verb")
                )
            )
        }
        if let spec = NlGrammarRules.closedExactNl[norm] {
            let unote = helper.firstUsageNote(nlLex(NlGrammarRules.foldNl(spec.lemma)))
            let extraC: [String]
            if spec.subpos == "modal" {
                extraC = ["nl:modal_particles"]
            } else if ["de", "deze", "dit", "ons", "onze"].contains(norm) {
                extraC = ["nl:de_vs_het"]
            } else if norm == "er" {
                extraC = ["nl:er_pronominal"]
            } else {
                extraC = []
            }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss,
                    senses: ["\(spec.gloss) (\(spec.lemma))"],
                    cards: enrichCards([], norm: norm, lem: spec.lemma, pos: spec.pos, subpos: spec.subpos),
                    subpos: spec.subpos, morphemes: [MorphemePiece(form: raw, gloss: spec.gloss, role: spec.pos)],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: extraC)
                )
            )
        }
        return nil
    }

    private func analyzeLexOrInfl(_ raw: String, norm: String, prevN: String) -> UniversalEntry? {
        let prevLexPos = prevN.isEmpty ? Set<String>() : Set(nlLex(prevN).map(\.pos))
        let afterDet =
            NlGrammarRules.afterDetNl.contains(prevN) || (prevLexPos.contains("adj") && !prevLexPos.contains("verb"))
        let bestLex = pickBestNlLex(norm: norm, afterDet: afterDet)
        let bestInfl = pickBestNlInfl(norm: norm, afterDet: afterDet)
        if let bi = bestInfl, shouldUseNlInfl(bestLex: bestLex, bestInfl: bi, afterDet: afterDet) {
            return buildInflEntry(raw, norm: norm, row: bi)
        }
        let dimExcl: Set<String> = ["meisje", "meisjes", "beetje"]
        if (norm.hasSuffix("je") || norm.hasSuffix("jes")) && !dimExcl.contains(norm) {
            if let d = tryDiminutive(raw, norm: norm) { return d }
        }
        if let bl = bestLex {
            return buildLexEntry(raw, norm: norm, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func pickBestNlLex(norm: String, afterDet: Bool) -> GrammarLexRow? {
        nlLex(norm).min { a, b in
            let ka = (afterDet && (a.pos == "noun" || a.pos == "adj")) ? 0 : 1
            let kb = (afterDet && (b.pos == "noun" || b.pos == "adj")) ? 0 : 1
            return ka != kb ? ka < kb : a.freqRank < b.freqRank
        }
    }

    private func pickBestNlInfl(norm: String, afterDet: Bool) -> GrammarInflRow? {
        func key(_ r: GrammarInflRow) -> (Int, Int, Int) {
            (
                (afterDet && (r.pos == "noun" || r.pos == "adj")) ? 0 : 1,
                r.features.contains("DIM") ? 0 : 1,
                (r.pos == "verb" && !afterDet) ? 0 : 1
            )
        }
        return nlInfl(norm).min { key($0) < key($1) }
    }

    private func shouldUseNlInfl(bestLex: GrammarLexRow?, bestInfl: GrammarInflRow, afterDet: Bool) -> Bool {
        if bestInfl.features.contains("DIM") { return true }
        guard let bl = bestLex else { return true }
        let closedSkip: Set<String> = ["prep", "conj", "det", "pron", "adv", "intj", "verb"]
        if bestInfl.pos == "verb" && !afterDet && !closedSkip.contains(bl.pos) { return true }
        return afterDet && (bestInfl.pos == "noun" || bestInfl.pos == "adj") && bl.pos == "verb"
    }

    private func buildInflEntry(_ raw: String, norm: String, row: GrammarInflRow) -> UniversalEntry {
        let lemLex = nlLex(NlGrammarRules.foldNl(row.lemma))
        let base = lemLex.first(where: { $0.pos == row.pos }) ?? lemLex.first
        let pos = base?.pos == "propn" ? "propn" : row.pos
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        let fr = NlGrammarRules.humanNlFeats(row.features)
        var fDict = fr.features
        if pos == "noun", let b = base, (b.subpos == "c" || b.subpos == "n"), fDict["gen"] == nil {
            fDict["gen"] = b.subpos
        }
        let cards = enrichCards(helper.cardsForIds(fr.cardIds), norm: norm, lem: row.lemma, pos: pos, subpos: fr.label)
        let extraC = fDict["dim"] != nil ? ["nl:diminutive_je"] : (pos == "noun" ? ["nl:de_vs_het"] : [])
        let reading = (base != nil && row.surf.lowercased() == base!.surf.lowercased()) ? base!.reading : ""
        let senses = base.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [row.lemma]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: pos, shortGloss: short, senses: senses,
                cards: cards, reading: reading, subpos: fr.label,
                morphemes: [
                    MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: pos)
                ],
                features: fDict,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote, extraConcepts: extraC
                )
            )
        )
    }

    private func buildLexEntry(
        _ raw: String, norm: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        let isCN = row.subpos == "c" || row.subpos == "n"
        var fDict: [String: String] = isCN ? ["gen": row.subpos, "article": row.subpos == "n" ? "het" : "de"] : [:]
        var cards: [UniversalCard] = []
        var fLbl = isCN ? "\(row.subpos == "n" ? "het" : "de")-word" : row.subpos
        if row.pos == "verb", let bi = bestInfl, bi.pos == "verb" {
            let fr = NlGrammarRules.humanNlFeats(bi.features)
            fDict = fr.features
            cards = helper.cardsForIds(fr.cardIds)
            fLbl = fr.label
        }
        if (norm == "meisje" || norm == "meisjes" || norm == "beetje"), let dc = helper.store.cards["nl:dim:je"] {
            cards.append(dc)
        }
        let enriched = enrichCards(cards, norm: norm, lem: row.lemma, pos: row.pos, subpos: fLbl)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses), cards: enriched,
                reading: row.reading, subpos: fLbl,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)],
                features: fDict,
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes, extraNote: row.preferredNote,
                    extraConcepts: row.pos == "noun" ? ["nl:de_vs_het"] : []
                )
            )
        )
    }

    private func tryDiminutive(_ raw: String, norm: String) -> UniversalEntry? {
        let (isPl, cands) = NlGrammarRules.diminutiveCandidatesNl(norm)
        for (st, suf) in cands {
            guard let b = nlLex(st).first(where: { $0.pos == "noun" || $0.pos == "adv" }) else { continue }
            let sufDisp = suf + (isPl ? "s" : "")
            let artHint = isPl ? "de (pl.)" : "het (neuter!)"
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: b.pos,
                    shortGloss: String("little \(b.shortGloss)".prefix(18)),
                    senses: ["diminutive of \(b.lemma) (\(b.shortGloss)) — always neuter het in singular"],
                    cards: helper.cards("nl:dim:je"), subpos: "dim. (\(artHint))",
                    morphemes: [
                        MorphemePiece(form: st, gloss: b.shortGloss, role: b.pos),
                        MorphemePiece(form: sufDisp, gloss: "diminutive", role: "suffix")
                    ],
                    features: ["gen": "n", "dim": "yes", "num": isPl ? "pl" : "sg"],
                    meta: V2NotesConcepts(
                        extraNote: "Diminutive of \(b.lemma) (-\(sufDisp)) → takes \(artHint).",
                        conceptPos: "noun",
                        extraConcepts: ["nl:diminutive_je", "nl:de_vs_het"]
                    )
                )
            )
        }
        return nil
    }

    private func trySeparableParticiple(_ raw: String, norm: String) -> UniversalEntry? {
        for pref in sepPrefixes {
            guard norm.hasPrefix(pref + "ge"), norm.count > pref.count + 4,
                norm.hasSuffix("d") || norm.hasSuffix("t") || norm.hasSuffix("en")
            else { continue }
            let restPtcp = String(norm.dropFirst(pref.count))
            let pInfl = nlInfl(restPtcp).first { $0.pos == "verb" }
            let baseV =
                pInfl?.lemma
                ?? (restPtcp.hasSuffix("en")
                    ? String(restPtcp.dropFirst(2)) : String(restPtcp.dropFirst(2).dropLast(1)) + "en")
            let fullLem = pref + NlGrammarRules.foldNl(baseV)
            guard
                let b = nlLex(fullLem).first(where: { $0.pos == "verb" })
                    ?? nlLex(NlGrammarRules.foldNl(baseV)).first(where: { $0.pos == "verb" })
            else { continue }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma == baseV ? pref + baseV : b.lemma, pos: "verb",
                    shortGloss: b.shortGloss, senses: V2GrammarPackHelper.splitSenses(b.senses),
                    cards: helper.cards("nl:sep_verb", "nl:form:PTCP"), subpos: "sep. ptcp",
                    morphemes: [
                        MorphemePiece(form: pref, gloss: pref, role: "prefix"),
                        MorphemePiece(form: "ge", gloss: "ptcp.", role: "prefix"),
                        MorphemePiece(form: String(restPtcp.dropFirst(2)), gloss: b.shortGloss, role: "verb")
                    ],
                    features: ["form": "ptcp", "separable": "yes"],
                    meta: V2NotesConcepts(
                        extraNote:
                            "Past participle of separable verb \(pref)\(baseV) (ge- tucks between prefix and stem!).",
                        extraConcepts: ["nl:separable_verbs"]
                    )
                )
            )
        }
        return nil
    }

    private func tryCompound(_ raw: String, norm: String) -> UniversalEntry? {
        guard let pieces = NlGrammarRules.splitCompoundDpNl(norm, getLex: nlLex),
            let firstPiece = pieces.first, let lastPiece = pieces.last
        else { return nil }
        let head = lastPiece.1
        let hGen = (head.subpos == "c" || head.subpos == "n") ? head.subpos : "c"
        let art = hGen == "n" ? "het" : "de"
        let morphs = pieces.map { MorphemePiece(form: $0.0, gloss: $0.1.shortGloss, role: $0.1.pos) }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: norm, pos: "noun",
                shortGloss: String("\(firstPiece.1.shortGloss) \(head.shortGloss)".prefix(18)),
                senses: pieces.map { "\($0.0): \($0.1.shortGloss)" },
                cards: helper.cards("nl:pos:compound"), subpos: "compound (\(art))",
                morphemes: morphs, features: ["compound": "yes", "gen": hGen, "article": art],
                meta: V2NotesConcepts(
                    extraNote:
                        "Dutch compound: \(pieces.map(\.0).joined(separator: " + ")) (takes \(art) from head \(head.lemma)).",
                    extraConcepts: ["nl:compound_nouns", "nl:de_vs_het"]
                )
            )
        )
    }

    private func tryMorphFallback(_ raw: String, norm: String) -> UniversalEntry? {
        guard norm.count >= 4 else { return nil }
        var cands: [(String, String, Set<String>)] = []
        if norm.hasSuffix("'s") { cands.append((String(norm.dropLast(2)), "pl (-’s)", ["noun"])) }
        if norm.hasSuffix("e") {
            addDutchStemCands(&cands, st: String(norm.dropLast(1)), label: "attr. -e", wantPos: ["adj"])
        }
        if norm.hasSuffix("en") && norm.count >= 5 {
            addDutchStemCands(&cands, st: String(norm.dropLast(2)), label: "pl (-en)", wantPos: ["noun", "verb"])
        }
        if norm.hasSuffix("s") && !norm.hasSuffix("'s") {
            cands.append((String(norm.dropLast(1)), "pl (-s)", ["noun"]))
        }
        for (st, slbl, wantPos) in cands {
            guard let b = nlLex(st).first(where: { wantPos.contains($0.pos) }) else { continue }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses),
                    cards: enrichCards([], norm: norm, lem: b.lemma, pos: b.pos, subpos: slbl),
                    subpos: slbl,
                    morphemes: [MorphemePiece(form: raw, gloss: "\(b.shortGloss) (\(slbl))", role: b.pos)],
                    features: slbl.hasPrefix("pl") ? ["num": "pl"] : [:],
                    meta: V2NotesConcepts(extraNote: "Inflected form (\(slbl)) of \(b.lemma).")
                )
            )
        }
        return nil
    }

    private func addDutchStemCands(
        _ out: inout [(String, String, Set<String>)], st: String, label: String, wantPos: Set<String>
    ) {
        out.append((st, label, wantPos))
        let chars = Array(st)
        if chars.count >= 3 && chars[chars.count - 1] == chars[chars.count - 2] {
            out.append((String(st.dropLast(1)), label, wantPos))
        }
        let nounOrAdj: Set<String> = wantPos.contains("noun") ? ["noun"] : wantPos
        if st.hasSuffix("v") { out.append((String(st.dropLast(1)) + "f", label, nounOrAdj)) }
        if st.hasSuffix("z") { out.append((String(st.dropLast(1)) + "s", label, nounOrAdj)) }
        let vowels: Set<Character> = ["a", "e", "i", "o", "u"]
        if chars.count >= 3 && vowels.contains(chars[chars.count - 2]) && !vowels.contains(chars[chars.count - 1]) {
            let doubled = String(st.dropLast(1)) + String(chars[chars.count - 2]) + String(chars[chars.count - 1])
            out.append((doubled, label, wantPos))
        }
    }
}
