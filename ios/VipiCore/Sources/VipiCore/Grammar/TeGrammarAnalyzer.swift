import Foundation

/// Offline Telugu (`te`, తెలుగు + ISO-15919) grammar & concept-graph analyzer backed by
/// `vipi-grammar-db-2`.
final class TeGrammarAnalyzer: V2GrammarAnalyzing {
    private static let directLexPos: Set<String> = ["noun", "adj", "adv", "prep", "propn", "num"]
    private static let nounStemPos: Set<String> = ["noun", "propn", "num", "pron"]
    private static let caseKeys = ["acc", "dat", "gen", "com"]
    private static let andiSufs = ["ండీ", "ండి"]

    let helper: V2GrammarPackHelper
    private let scalarSortedPhrases: [GrammarPhraseRule]

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
        self.scalarSortedPhrases = store.phrases.sorted {
            $0.patternNorm.unicodeScalars.count > $1.patternNorm.unicodeScalars.count
        }
    }

    private func matchPhrasesScalarOrder(_ tokJoined: String) -> [UniversalPhrase] {
        let padded = " \(tokJoined) "
        return scalarSortedPhrases.compactMap { rule in
            guard padded.contains(" \(rule.patternNorm) ") else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId,
                displayForm: rule.displayForm,
                meaning: rule.meaning,
                explanation: rule.explanation
            )
        }
    }

    private func teLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexIndic(norm, closedFreqCap: 1500)
    }

    private func teParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = ["citation": lemma]
            if let st = V2GrammarPackHelper.scalarStripSuffix(lemma, "ు", minStemScalars: 2) {
                out["prog_1s"] = "\(st)ుతున్నాను"
                out["fut_1s"] = "\(st)ుతాను"
                out["polite_imp"] = "\(st)ండి"
            }
            return out
        }
    }

    private func enrichCardsTe(_ initial: [UniversalCard], pos: String) -> [UniversalCard] {
        if !initial.isEmpty { return initial }
        return helper.cards(TeGrammarRules.fallbackCardsTe[pos] ?? "te:pos:noun")
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: TeGrammarRules.tokenRegexTe) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: TeGrammarRules.punctRegexTe) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: TeGrammarRules.numRegexTe) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: TeGrammarRules.teCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        for piece in rawPieces {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                let ascii = TeGrammarRules.translateTeluguDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "te:pos:propn_num", includeReading: true)
                )
            default:
                tokens.append(resolveTeWordToken(piece, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { TeGrammarRules.foldTe(tokens[$0].raw) }.joined(separator: " ")
        let phrases = matchPhrasesScalarOrder(tokJoined)
        let constructions = TeGrammarRules.detectConstructionsTe(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = computeTeRegisterStatus(tokens: tokens, wordIdxs: wordIdxs, regFlags: regFlags)
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveTeWordToken(
        _ piece: V2RawPiece,
        regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let norm = TeGrammarRules.foldTe(piece.raw)
        let rm = helper.store.registerMarkers[norm]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let prim = analyzeWord(piece.raw) ?? rm.map { buildRegFallbackTe(piece.raw, rm: $0) }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func buildRegFallbackTe(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let gl = V2GrammarPackHelper.scalarPrefix(rm.stdEquiv, 18)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.localForm, pos: "intj", shortGloss: gl,
                senses: [rm.note], cards: helper.cards("te:polite:chat"),
                reading: TeGrammarRules.romanizeTe(raw), subpos: vLow,
                morphemes: [MorphemePiece(form: raw, gloss: gl, role: "chat")],
                features: ["register": vLow],
                meta: V2NotesConcepts(
                    extraNote: rm.note,
                    extraConcepts: ["core:register", "core:discourse_marker"]
                )
            )
        )
    }

    private func computeTeRegisterStatus(
        tokens: [UniversalToken],
        wordIdxs: [Int],
        regFlags: [UniversalRegisterFlag]
    ) -> String {
        if !regFlags.isEmpty { return "chat_slang_detected" }
        let isPolite = wordIdxs.contains { wi in
            guard let p = tokens[wi].primary else { return false }
            return p.lemma == "మీరు" || p.features["polite"] == "miru" || p.features["polite"] == "garu"
        }
        return isPolite ? "polite_miru_garu" : "standard"
    }

    private func analyzeWord(_ raw: String) -> UniversalEntry? {
        let norm = TeGrammarRules.foldTe(raw)
        let romAuto = TeGrammarRules.romanizeTe(raw)
        if let sp = TeGrammarRules.fusedPronTe[norm] { return buildFusedPronTe(raw, rom: romAuto, sp: sp) }
        if let sp = TeGrammarRules.irregVerbsTe[norm] {
            return buildIrregVerbTe(raw, norm: norm, rom: romAuto, sp: sp)
        }
        if let sp = TeGrammarRules.closedTe[norm] {
            return buildClosedTe(raw, norm: norm, rom: romAuto, sp: sp)
        }
        let lexAll = teLex(norm)
        let inflAll = helper.queryInfl(norm, limit: 18)
        let bestLex = lexAll.first
        let bestInfl = inflAll.first
        if let chosen = bestLex,
            bestInfl == nil || chosen.freqRank <= 30000 || Self.directLexPos.contains(chosen.pos)
        {
            return buildDirectLexTe(raw, romAuto: romAuto, row: chosen)
        }
        if let peeled = peelTeluguMorphology(raw, norm: norm, rom: romAuto) { return peeled }
        return bestInfl.map { buildInflTe(raw, romAuto: romAuto, infl: $0) }
    }

    private func buildFusedPronTe(
        _ raw: String,
        rom: String,
        sp: TeGrammarRules.FusedPronSpec
    ) -> UniversalEntry {
        let cl = helper.cards(sp.card1, sp.card2)
        var fd: [String: String] = [:]
        for kc in Self.caseKeys where sp.subpos.contains(kc) { fd["case"] = kc }
        if sp.subpos.contains("incl") {
            fd["clusivity"] = "incl"
        } else if sp.subpos.contains("excl") {
            fd["clusivity"] = "excl"
        }
        if sp.postpGloss.contains("harm.") {
            fd["harmony"] = (sp.postpDisp == "కి" || sp.postpDisp == "ని") ? "front_i" : "back_u"
        }
        var morphs = [MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron")]
        if sp.postpDisp != "∅" {
            morphs.append(MorphemePiece(form: sp.postpDisp, gloss: sp.postpGloss, role: "case"))
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom,
                subpos: sp.subpos, morphemes: morphs, features: fd,
                meta: V2NotesConcepts(
                    extraNote: "Inflected Telugu pronoun of \(sp.lemma) (\(sp.subpos)).",
                    extraConcepts: fd["clusivity"] != nil ? ["te:inclusive_manam_exclusive_memu"] : []
                )
            )
        )
    }

    private func buildIrregVerbTe(
        _ raw: String,
        norm: String,
        rom: String,
        sp: TeGrammarRules.IrregVerbSpec
    ) -> UniversalEntry {
        let cl = enrichCardsTe(helper.cards(sp.cardId), pos: sp.pos)
        let u1 = helper.firstUsageNote(teLex(TeGrammarRules.foldTe(sp.lemma)))
        let unote = u1.isEmpty ? helper.firstUsageNote(teLex(norm)) : u1
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom,
                subpos: sp.subpos, morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)],
                features: sp.features, paradigm: sp.pos == "verb" ? teParadigm(sp.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    conceptPos: sp.pos == "aux" ? "verb" : sp.pos
                )
            )
        )
    }

    private func buildClosedTe(
        _ raw: String,
        norm: String,
        rom: String,
        sp: TeGrammarRules.ClosedSpec
    ) -> UniversalEntry {
        let cl = enrichCardsTe(helper.cards(sp.cardId), pos: sp.pos)
        let u1 = helper.firstUsageNote(teLex(norm))
        let unote = u1.isEmpty ? helper.firstUsageNote(teLex(TeGrammarRules.foldTe(sp.lemma))) : u1
        var fd: [String: String] = [:]
        if sp.lemma == "మనం" {
            fd["clusivity"] = "incl"
        } else if sp.lemma == "మేము" {
            fd["clusivity"] = "excl"
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom,
                subpos: sp.subpos, morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)],
                features: fd,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func buildDirectLexTe(_ raw: String, romAuto: String, row: GrammarLexRow) -> UniversalEntry {
        let cards = enrichCardsTe([], pos: row.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses, limit: 3), cards: cards,
                reading: row.reading.isEmpty ? romAuto : row.reading, subpos: row.subpos,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)],
                paradigm: row.pos == "verb" ? teParadigm(row.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: row.usageNotes, extraNote: row.preferredNote)
            )
        )
    }

    private func buildInflTe(_ raw: String, romAuto: String, infl: GrammarInflRow) -> UniversalEntry {
        let lemRows = teLex(TeGrammarRules.foldTe(infl.lemma))
        let base = lemRows.first(where: { $0.pos == infl.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [infl.lemma]
        let unote = base?.usageNotes ?? ""
        let cards = enrichCardsTe([], pos: infl.pos)
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: infl.lemma, pos: infl.pos, shortGloss: short,
                senses: senses, cards: cards, reading: romAuto,
                subpos: infl.features.lowercased().replacingOccurrences(of: ";", with: " "),
                morphemes: [MorphemePiece(form: raw, gloss: short, role: infl.pos)],
                paradigm: infl.pos == "verb" ? teParadigm(infl.lemma) : [:],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func restoreTeNounStem(_ st: String) -> (GrammarLexRow, Bool)? {
        if let irr = TeGrammarRules.irregObliqueTe[st] {
            let lx = teLex(TeGrammarRules.foldTe(irr.lemma))
            let harm =
                V2GrammarPackHelper.scalarHasPrefix(st, "మనుషు")
                || V2GrammarPackHelper.scalarHasSuffix(st, "ి")
            let row =
                lx.first
                ?? GrammarLexRow(
                    surf: irr.lemma, reading: TeGrammarRules.romanizeTe(irr.lemma), pos: irr.pos,
                    subpos: "", lemma: irr.lemma, shortGloss: irr.gloss, senses: irr.gloss,
                    etymo: "", example: "", register: "", extraJson: "{}", freqRank: 400, usageNotes: ""
                )
            return (row, harm)
        }
        for (cand, harm) in buildTeNounCandidates(st) {
            if let hit = teLex(TeGrammarRules.foldTe(cand)).first(where: { Self.nounStemPos.contains($0.pos) }) {
                return (hit, harm)
            }
        }
        return nil
    }

    private func buildTeNounCandidates(_ st: String) -> [(String, Bool)] {
        var cands: [(String, Bool)] = [(st, false)]
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "ం", minStemScalars: 1) {
            cands.append((b + "ము", false))
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "ాని", minStemScalars: 1) {
            cands.append((b + "ం", true))
            cands.append((b + "ము", true))
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "ాన్", minStemScalars: 1) {
            cands.append((b + "ం", true))
            cands.append((b + "ము", true))
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "ా", minStemScalars: 2) {
            cands.append((b + "ం", false))
            cands.append((b + "ము", false))
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "డి", minStemScalars: 1) {
            cands.append((b + "డు", true))
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "ని", minStemScalars: 1) {
            cands.append((b + "ను", true))
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "య", minStemScalars: 2) {
            cands.append((b + "యి", false))
        }
        if let baseU = V2GrammarPackHelper.scalarStripSuffix(st, "ు", minStemScalars: 2) {
            cands.append((st + "డు", false))
            cands.append((baseU + "ి", true))
            if baseU.unicodeScalars.contains("\u{0C41}") {
                cands.append((V2GrammarPackHelper.scalarReplace(baseU, of: "ు", with: "ి") + "ి", true))
            }
        }
        cands.append((st + "ు", false))
        cands.append((st + "ము", false))
        cands.append((st + "డు", false))
        return cands
    }

    private func findTeVerbLemma(_ st: String) -> GrammarLexRow? {
        var cands = [st, "\(st)ు", "\(st)చు", "\(st)యు"]
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "స్", minStemScalars: 1) {
            cands.append(contentsOf: ["\(b)యు", "\(b)చు", "\(b)ు"])
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "శ", minStemScalars: 1) {
            cands.append(contentsOf: ["\(b)యు", "\(b)చు"])
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "చ", minStemScalars: 1) {
            cands.append(contentsOf: ["\(b)చు", "\(b)యు"])
        }
        if let b = V2GrammarPackHelper.scalarStripSuffix(st, "్", minStemScalars: 1) {
            cands.append(contentsOf: ["\(b)ు", "\(b)చు"])
        }
        for c in cands {
            if let hit = teLex(TeGrammarRules.foldTe(c)).first(where: { $0.pos == "verb" || $0.pos == "aux" }) {
                return hit
            }
        }
        return nil
    }

    private func isKnownCliticHost(_ restore: String) -> Bool {
        TeGrammarRules.closedTe[restore] != nil
            || TeGrammarRules.irregVerbsTe[restore] != nil
            || TeGrammarRules.fusedPronTe[restore] != nil
            || !teLex(restore).isEmpty
            || TeGrammarRules.inflectedTailsTe.contains { V2GrammarPackHelper.scalarHasSuffix(restore, $0) }
    }

    private func peelTeluguMorphology(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        var trailMorphs: [MorphemePiece] = []
        var trailCards: [String] = []
        var feats: [String: String] = [:]

        var work = stripAndiClitic(norm, trailMorphs: &trailMorphs, trailCards: &trailCards, feats: &feats)
        if let hit = peelGaruHonorific(
            raw, work: work, rom: rom, trailMorphs: trailMorphs, trailCards: trailCards, feats: feats
        ) {
            return hit
        }
        work = stripOuterVowelClitic(work, trailMorphs: &trailMorphs, trailCards: &trailCards, feats: &feats)
        if !trailMorphs.isEmpty,
            let hit = resolveCliticStemTe(
                raw, work: work, rom: rom, trailMorphs: trailMorphs, trailCards: trailCards, feats: feats
            )
        {
            return hit
        }
        if let hit = peelNominalChainTe(
            raw, work: work, rom: rom, trailMorphs: trailMorphs, trailCards: &trailCards, feats: &feats
        ) {
            return hit
        }
        return peelVerbChainTe(
            raw, work: work, rom: rom, trailMorphs: trailMorphs, trailCards: trailCards, feats: feats
        )
    }

    private func stripAndiClitic(
        _ norm: String,
        trailMorphs: inout [MorphemePiece],
        trailCards: inout [String],
        feats: inout [String: String]
    ) -> String {
        for andiSuf in Self.andiSufs {
            guard let stemA = V2GrammarPackHelper.scalarStripSuffix(norm, andiSuf, minStemScalars: 1) else {
                continue
            }
            for restore in ["\(stemA)ు", "\(stemA)ి", stemA] where isKnownCliticHost(restore) {
                trailMorphs.insert(
                    MorphemePiece(form: "అండీ", gloss: "polite addressee clitic", role: "polite_clitic"),
                    at: 0
                )
                trailCards.append("te:polite:garu_andi")
                feats["polite"] = "miru"
                return restore
            }
        }
        return norm
    }

    private func peelGaruHonorific(
        _ raw: String,
        work: String,
        rom: String,
        trailMorphs: [MorphemePiece],
        trailCards: [String],
        feats: [String: String]
    ) -> UniversalEntry? {
        for gr in TeGrammarRules.garuRulesTe {
            guard let nm = V2GrammarPackHelper.scalarStripSuffix(work, gr.suffix, minStemScalars: 2) else {
                continue
            }
            let lxN = teLex(nm).first
            let bPos = lxN?.pos ?? "propn"
            let bGl = lxN?.shortGloss ?? V2GrammarPackHelper.capitalizeFirst(TeGrammarRules.romanizeTe(nm))
            let bLem = lxN?.lemma ?? nm
            let cl = helper.cardsForIds(["te:polite:garu_andi"] + trailCards)
            var mList = [
                MorphemePiece(form: nm, gloss: bGl, role: bPos),
                MorphemePiece(form: "గారు", gloss: "honorific title", role: "honorific")
            ]
            if gr.caseTag != "nom" {
                let caseForm = V2GrammarPackHelper.scalarDropFirst(gr.suffix, 3)
                mList.append(MorphemePiece(form: caseForm, gloss: gr.caseTag, role: "case"))
            }
            mList.append(contentsOf: trailMorphs)
            var mergedFeats: [String: String] = ["polite": "garu", "case": gr.caseTag]
            for (k, v) in feats { mergedFeats[k] = v }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: bLem, pos: bPos,
                    shortGloss: V2GrammarPackHelper.scalarPrefix("\(bGl) (hon.)", 18),
                    senses: ["\(bLem) + Telugu honorific suffix -గారు (\(gr.label))"],
                    cards: cl, reading: rom, subpos: gr.label, morphemes: mList,
                    features: mergedFeats,
                    meta: V2NotesConcepts(
                        extraNote: "-గారు triggers respectful plural verb agreement (-ఆరు/-ఉన్నారు)!",
                        extraConcepts: ["te:garu_andi_politeness"]
                    )
                )
            )
        }
        return nil
    }

    private func stripOuterVowelClitic(
        _ work: String,
        trailMorphs: inout [MorphemePiece],
        trailCards: inout [String],
        feats: inout [String: String]
    ) -> String {
        for rule in TeGrammarRules.outerCliticsTe {
            guard let stV = V2GrammarPackHelper.scalarStripSuffix(work, rule.suffix, minStemScalars: 3) else {
                continue
            }
            let candidates = rule.suffix == "నా" ? [stV] : ["\(stV)ు", "\(stV)ి", stV]
            for restore in candidates where isKnownCliticHost(restore) {
                trailMorphs.insert(MorphemePiece(form: rule.display, gloss: rule.gloss, role: rule.role), at: 0)
                trailCards.append(rule.cardId)
                if rule.role == "q_clitic" { feats["q"] = "yes" }
                return restore
            }
        }
        return work
    }

    private func resolveCliticStemTe(
        _ raw: String,
        work: String,
        rom: String,
        trailMorphs: [MorphemePiece],
        trailCards: [String],
        feats: [String: String]
    ) -> UniversalEntry? {
        if let sp = TeGrammarRules.closedTe[work] {
            let cl = helper.cardsForIds([sp.cardId] + trailCards)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: work, gloss: sp.gloss, role: sp.pos)] + trailMorphs,
                    features: feats, meta: V2NotesConcepts(extraConcepts: ["core:clitic"])
                )
            )
        }
        if let sp = TeGrammarRules.irregVerbsTe[work] {
            let cl = helper.cardsForIds([sp.cardId] + trailCards)
            var mergedFeats = sp.features
            for (k, v) in feats { mergedFeats[k] = v }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cl, reading: rom, subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: work, gloss: sp.gloss, role: sp.pos)] + trailMorphs,
                    features: mergedFeats, paradigm: teParadigm(sp.lemma),
                    meta: V2NotesConcepts(extraConcepts: ["core:clitic"])
                )
            )
        }
        return nil
    }

    private struct NominalSplit: Sendable {
        let stem: String
        let caseM: MorphemePiece?
        let plM: MorphemePiece?
        let hasHarm: Bool
    }

    private func stripTeCaseAndPlural(
        _ work: String,
        trailCards: inout [String],
        feats: inout [String: String]
    ) -> NominalSplit {
        var cur = work
        var caseM: MorphemePiece?
        var hasHarm = false

        for cs in TeGrammarRules.caseSuffixesTe {
            guard let stC = V2GrammarPackHelper.scalarStripSuffix(cur, cs.suffix, minStemScalars: 2) else {
                continue
            }
            if V2GrammarPackHelper.scalarHasSuffix(stC, "ల") || restoreTeNounStem(stC) != nil {
                cur = stC
                caseM = MorphemePiece(form: cs.suffix, gloss: cs.gloss, role: "case")
                feats["case"] = cs.caseTag
                if cs.suffix == "కి" || cs.suffix == "ని" {
                    hasHarm = true
                    feats["harmony"] = "front_i"
                } else if cs.suffix == "కు" || cs.suffix == "ను" {
                    feats["harmony"] = "back_u"
                }
                trailCards.insert(cs.cardId, at: 0)
                break
            }
        }
        return stripTePlural(cur, caseM: caseM, hasHarmIn: hasHarm, trailCards: &trailCards, feats: &feats)
    }

    private func stripTePlural(
        _ curIn: String,
        caseM: MorphemePiece?,
        hasHarmIn: Bool,
        trailCards: inout [String],
        feats: inout [String: String]
    ) -> NominalSplit {
        var cur = curIn
        var plM: MorphemePiece?
        var hasHarm = hasHarmIn

        if cur == "ఇళ్ళు" {
            plM = MorphemePiece(form: "లు", gloss: "plural (-లు → -ళ్ళు)", role: "plural")
            feats["num"] = "pl"
            cur = "ఇంటి"
        } else if caseM == nil, let stP = V2GrammarPackHelper.scalarStripSuffix(cur, "లు", minStemScalars: 1),
            let resP = restoreTeNounStem(stP)
        {
            cur = stP
            plM = MorphemePiece(form: "లు", gloss: "plural (-లు)", role: "plural")
            feats["num"] = "pl"
            if resP.1 {
                hasHarm = true
                feats["harmony"] = "u_plural"
                trailCards.insert("te:harmony:vowels", at: 0)
            } else {
                trailCards.insert("te:pos:noun", at: 0)
            }
        } else if caseM != nil, let stP = V2GrammarPackHelper.scalarStripSuffix(cur, "ల", minStemScalars: 2),
            restoreTeNounStem(stP) != nil
        {
            cur = stP
            plM = MorphemePiece(form: "ల", gloss: "plural oblique (-ల-)", role: "plural")
            feats["num"] = "pl"
        }
        return NominalSplit(stem: cur, caseM: caseM, plM: plM, hasHarm: hasHarm)
    }

    private func peelNominalChainTe(
        _ raw: String,
        work: String,
        rom: String,
        trailMorphs: [MorphemePiece],
        trailCards: inout [String],
        feats: inout [String: String]
    ) -> UniversalEntry? {
        let split = stripTeCaseAndPlural(work, trailCards: &trailCards, feats: &feats)
        guard split.caseM != nil || split.plM != nil || !trailMorphs.isEmpty,
            let (baseN, stemHarm) = restoreTeNounStem(split.stem)
        else { return nil }
        var hasHarm = split.hasHarm
        if stemHarm {
            hasHarm = true
            if feats["harmony"] == nil { feats["harmony"] = "vowel_harmony" }
            trailCards.insert("te:harmony:vowels", at: 0)
        }
        var mList = [MorphemePiece(form: baseN.surf, gloss: baseN.shortGloss, role: baseN.pos)]
        if let plM = split.plM { mList.append(plM) }
        if let caseM = split.caseM { mList.append(caseM) }
        mList.append(contentsOf: trailMorphs)
        let cl = enrichCardsTe(helper.cardsForIds(trailCards), pos: baseN.pos)
        let subS = [split.plM?.gloss, split.caseM?.gloss].compactMap { $0 }.joined(separator: " + ")
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: baseN.lemma, pos: baseN.pos, shortGloss: baseN.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(baseN.senses, limit: 3), cards: cl,
                reading: rom, subpos: subS, morphemes: mList, features: feats,
                meta: V2NotesConcepts(
                    usageNotes: baseN.usageNotes, extraNote: baseN.usageNotes,
                    extraConcepts: [hasHarm ? "te:vowel_harmony" : "te:case_postpositions_oblique"]
                )
            )
        )
    }

    private func peelVerbChainTe(
        _ raw: String,
        work: String,
        rom: String,
        trailMorphs: [MorphemePiece],
        trailCards: [String],
        feats: [String: String]
    ) -> UniversalEntry? {
        for rule in TeGrammarRules.verbEndingsTe {
            guard let stem = V2GrammarPackHelper.scalarStripSuffix(work, rule.suffix, minStemScalars: 1),
                let vLem = findTeVerbLemma(stem)
            else { continue }
            let cl = enrichCardsTe(helper.cardsForIds([rule.cardId] + trailCards), pos: "verb")
            var mergedFeats = rule.features
            for (k, v) in feats { mergedFeats[k] = v }
            let morphs =
                [
                    MorphemePiece(form: vLem.surf, gloss: vLem.shortGloss, role: "verb_stem"),
                    MorphemePiece(form: rule.suffix, gloss: rule.label, role: "ending")
                ] + trailMorphs
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: vLem.lemma, pos: "verb", shortGloss: vLem.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(vLem.senses, limit: 3), cards: cl,
                    reading: rom, subpos: rule.label, morphemes: morphs, features: mergedFeats,
                    paradigm: teParadigm(vLem.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: vLem.usageNotes, extraNote: vLem.usageNotes,
                        extraConcepts: ["te:tense_aspect_png"]
                    )
                )
            )
        }
        return nil
    }
}
