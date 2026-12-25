import Foundation

/// Offline Bengali / Bangla (`bn`, বাংলা + IAST) grammar & concept-graph analyzer backed by
/// `vipi-grammar-db-2`.
final class BnGrammarAnalyzer: V2GrammarAnalyzing {
    private struct PeelState {
        let raw: String
        let norm: String
        let rom: String
        var work: String
        var trailMorphs: [MorphemePiece] = []
        var trailCards: [String] = []
        var feats: [String: String] = [:]
    }

    private static let normOya = BnGrammarRules.normBn("ওয়া")
    private static let normO = BnGrammarRules.normBn("ও")
    private static let normApni = BnGrammarRules.normBn("আপনি")
    private static let normTini = BnGrammarRules.normBn("তিনি")
    private static let normTumi = BnGrammarRules.normBn("তুমি")
    private static let normTui = BnGrammarRules.normBn("তুই")
    private static let normLaga = BnGrammarRules.normBn("লাগা")
    private static let normDorkar = BnGrammarRules.normBn("দরকার")
    private static let negParticles: Set<String> = Set(["না", "নি", "নাই"].map(BnGrammarRules.normBn))
    private static let oSkipNext: Set<String> = Set(["কি", "কী", "কেমন", "কোথায়"].map(BnGrammarRules.normBn))
    private static let oCoordPos: Set<String> = ["noun", "propn", "adj"]
    private static let nominalPos: Set<String> = ["noun", "propn", "num", "adj", "pron"]
    private static let preferLexPos: Set<String> = ["noun", "adj", "adv", "prep", "propn", "num"]
    private static let numClf2Tails = ["টা", "টি", "টো", "টে", "জন"]
    private static let tuiInflTails = ["িস", "ছিস", "লি", "বি"].map(BnGrammarRules.normBn)
    private static let apniInflTails = ["েন", "ুন", "ছেন", "লেন", "বেন"].map(BnGrammarRules.normBn)
    private static let tumiInflTails = ["ো", "ছো", "েছো"].map(BnGrammarRules.normBn)
    private static let focusCliticsBn: [(suf: String, gloss: String)] = [("ই", "only (emph.)"), ("ও", "also / even")]
    private static let matraCasesBn: [BnGrammarRules.CaseRule] = [
        BnGrammarRules.CaseRule(
            rawSuf: "এর", normSuf: BnGrammarRules.normBn("ের"), gloss: "genitive", tag: "gen", cardId: "bn:case:gen"
        ),
        BnGrammarRules.CaseRule(
            rawSuf: "এতে", normSuf: BnGrammarRules.normBn("েতে"), gloss: "locative", tag: "loc", cardId: "bn:case:loc"
        ),
        BnGrammarRules.CaseRule(
            rawSuf: "এ", normSuf: BnGrammarRules.normBn("ে"), gloss: "loc / inst", tag: "loc", cardId: "bn:case:loc"
        )
    ]
    private static let fallbackCards: [String: String] = [
        "prep": "bn:postp:core", "pron": "bn:pron:core", "det": "bn:pron:core",
        "conj": "bn:conj:core", "conj_sub": "bn:conj:core", "adj": "bn:pos:adj",
        "adv": "bn:pos:adv", "intj": "bn:pos:adv", "propn": "bn:pos:propn_num",
        "num": "bn:pos:propn_num", "aux": "bn:verb:modal", "verb": "bn:tense:pres"
    ]

    let helper: V2GrammarPackHelper
    private let sortedPhrases: [GrammarPhraseRule]

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
        self.sortedPhrases = store.phrases.sorted {
            $0.patternNorm.unicodeScalars.count > $1.patternNorm.unicodeScalars.count
        }
    }

    private func bnLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexIndic(norm, closedFreqCap: 1200)
    }

    private func bnInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInfl(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = tokenizeBengali(text)
        var tokens: [UniversalToken] = []
        tokens.reserveCapacity(rawPieces.count)
        var regFlags: [UniversalRegisterFlag] = []
        resolveBengaliPieces(rawPieces: rawPieces, tokens: &tokens, regFlags: &regFlags)

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { BnGrammarRules.foldBn(tokens[$0].raw) }.joined(separator: " ")
        let paddedTok = " \(tokJoined) "
        let phrases: [UniversalPhrase] = sortedPhrases.compactMap { rule in
            guard paddedTok.contains(" \(rule.patternNorm) ") else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId, displayForm: rule.displayForm,
                meaning: rule.meaning, explanation: rule.explanation
            )
        }

        var constructions = detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let pols = Set(wordIdxs.compactMap { tokens[$0].primary?.features["polite"] })
        let regStatus = finalizeBengaliRegister(pols: pols, regFlags: regFlags, constructions: &constructions)
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func tokenizeBengali(_ text: String) -> [V2RawPiece] {
        helper.scanStandardChunks(text, chunkRegex: BnGrammarRules.tokenRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: BnGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: BnGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: BnGrammarRules.bnCharRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }
    }

    private func resolveBengaliPieces(
        rawPieces: [V2RawPiece], tokens: inout [UniversalToken], regFlags: inout [UniversalRegisterFlag]
    ) {
        let wIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var pieceToOrd: [Int: Int] = [:]
        for (ord, pi) in wIdxs.enumerated() { pieceToOrd[pi] = ord }

        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                let ascii = BnGrammarRules.translateBengaliDigits(piece.raw)
                tokens.append(
                    helper.buildNumberToken(piece, asciiVal: ascii, cardId: "bn:pos:propn_num", includeReading: true)
                )
            default:
                let ord = pieceToOrd[pi] ?? 0
                let prevW = ord > 0 ? rawPieces[wIdxs[ord - 1]].raw : ""
                let nextW = ord + 1 < wIdxs.count ? rawPieces[wIdxs[ord + 1]].raw : ""
                let norm = BnGrammarRules.foldBn(piece.raw)
                let rm = helper.store.registerMarkers[norm]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim =
                    analyzeWord(piece.raw, prevRaw: prevW, nextRaw: nextW)
                    ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let short = V2GrammarPackHelper.scalarPrefix(rm.stdEquiv, 18)
        let rom = raw.unicodeScalars.count <= 128 ? BnGrammarRules.romanizeBn(raw) : ""
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: rm.localForm, pos: "intj", shortGloss: short,
                senses: [rm.note], cards: helper.cards("bn:polite:kinship"), reading: rom,
                subpos: vLow, morphemes: [MorphemePiece(form: raw, gloss: short, role: "chat")],
                features: ["register": vLow],
                meta: V2NotesConcepts(
                    extraNote: rm.note, extraConcepts: ["core:register", "core:discourse_marker"]
                )
            )
        )
    }

    private func bnParadigm(_ lemma: String) -> [String: String] {
        helper.paradigmCache.getOrLoad(lemma) {
            var out: [String: String] = ["verbal_noun": lemma]
            let scCount = lemma.unicodeScalars.count
            if V2GrammarPackHelper.scalarHasSuffix(lemma, Self.normOya) && scCount >= 4 {
                let st = V2GrammarPackHelper.scalarDropLast(lemma, 3)
                out["pres_1"] = "\(st)ই"
                out["pres_apni"] = "\(st)ন"
            } else if V2GrammarPackHelper.scalarHasSuffix(lemma, "া") && scCount >= 3 {
                let st = V2GrammarPackHelper.scalarDropLast(lemma, 1)
                out["stem"] = st
                out["pres_1"] = "\(st)ি"
                out["pres_tumi"] = "\(st)ো"
                out["pres_tui"] = "\(st)িস"
                out["pres_apni"] = "\(st)েন"
                out["fut_1"] = "\(st)ব"
            }
            return out
        }
    }

    private func enrichCardsBn(_ initial: [UniversalCard], norm: String, pos: String) -> [UniversalCard] {
        if !initial.isEmpty { return initial }
        let cid: String
        if pos == "part" {
            cid = Self.negParticles.contains(norm) ? "bn:part:neg" : "bn:part:focus"
        } else {
            cid = Self.fallbackCards[pos] ?? "bn:pos:noun"
        }
        return helper.cards(cid)
    }

    private func findVerbLemma(_ stem: String) -> GrammarLexRow? {
        var cands: [String] = []
        if let mapped = BnGrammarRules.highToMidStemBn[stem] { cands.append(mapped) }
        cands.append("\(stem)া")
        cands.append("\(stem)\(Self.normOya)")
        cands.append("\(stem)নো")
        if let r1 = BnGrammarRules.scalarReplaceFirst(stem, "ি", "ে") { cands.append("\(r1)া") }
        if let r2 = BnGrammarRules.scalarReplaceFirst(stem, "ু", "ো") { cands.append("\(r2)া") }
        if let r3 = BnGrammarRules.scalarReplaceFirst(stem, "ে", "া") { cands.append("\(r3)া") }
        for c in cands {
            if let hit = bnLex(BnGrammarRules.foldBn(c)).first(where: { $0.pos == "verb" || $0.pos == "aux" }) {
                return hit
            }
        }
        return nil
    }

    private func restoreBnNominal(_ st: String) -> [GrammarLexRow] {
        let direct = bnLex(st).filter { Self.nominalPos.contains($0.pos) }
        if !direct.isEmpty { return direct }
        let alts = [
            V2GrammarPackHelper.scalarReplace(st, of: "ন", with: "ণ"),
            V2GrammarPackHelper.scalarReplace(st, of: "স", with: "ষ"),
            V2GrammarPackHelper.scalarReplace(st, of: "শ", with: "ষ")
        ]
        for alt in alts where alt != st {
            let hit = bnLex(alt).filter { Self.nominalPos.contains($0.pos) }
            if !hit.isEmpty { return hit }
        }
        return []
    }

    private func analyzeWord(_ raw: String, prevRaw: String, nextRaw: String) -> UniversalEntry? {
        let norm = BnGrammarRules.foldBn(raw)
        guard !norm.isEmpty else { return nil }
        let romAuto = raw.unicodeScalars.count <= 128 ? BnGrammarRules.romanizeBn(raw) : ""

        if let e = analyzeContextO(raw, norm: norm, prevRaw: prevRaw, nextRaw: nextRaw) { return e }
        if let e = analyzeFusedIrregOrClosedBn(raw, norm: norm, romAuto: romAuto) { return e }
        let scLen = norm.unicodeScalars.count
        if scLen >= 4 && scLen <= 64
            && BnGrammarRules.clfTailsBn.contains(where: { V2GrammarPackHelper.scalarHasSuffix(norm, $0) })
        {
            if let peeledClf = peelBengaliMorphology(raw, norm: norm, rom: romAuto),
                peeledClf.morphemes.contains(where: { $0.role == "classifier" })
            {
                return peeledClf
            }
        }
        if let e = analyzeLexOrInflBn(raw, norm: norm, romAuto: romAuto) { return e }
        guard scLen <= 64 else { return nil }
        return peelBengaliMorphology(raw, norm: norm, rom: romAuto)
    }

    private func analyzeContextO(_ raw: String, norm: String, prevRaw: String, nextRaw: String) -> UniversalEntry? {
        guard norm == Self.normO, !prevRaw.isEmpty, !nextRaw.isEmpty else { return nil }
        let nextN = BnGrammarRules.foldBn(nextRaw)
        guard !Self.oSkipNext.contains(nextN),
            let prevTop = bnLex(BnGrammarRules.foldBn(prevRaw)).first,
            let nextTop = bnLex(nextN).first,
            Self.oCoordPos.contains(prevTop.pos), Self.oCoordPos.contains(nextTop.pos)
        else { return nil }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: norm, pos: "conj", shortGloss: "and",
                senses: ["coordinating conjunction ‘and’"], cards: helper.cards("bn:conj:core"),
                reading: "o", subpos: "coord", morphemes: [MorphemePiece(form: raw, gloss: "and", role: "conj")]
            )
        )
    }

    private func analyzeFusedIrregOrClosedBn(_ raw: String, norm: String, romAuto: String) -> UniversalEntry? {
        if let sp = BnGrammarRules.fusedPronBn[norm] {
            var fd: [String: String] = [:]
            if sp.subpos.contains("gen") { fd["case"] = "gen" } else if sp.subpos.contains("obj") { fd["case"] = "acc" }
            if sp.subpos.contains("hon") {
                fd["polite"] = "apni"
            } else if sp.subpos.contains("fam") {
                fd["polite"] = "tumi"
            } else if sp.subpos.contains("int") {
                fd["polite"] = "tui"
            }
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: helper.cards(sp.card1, sp.card2),
                    reading: romAuto, subpos: sp.subpos,
                    morphemes: [
                        MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron"),
                        MorphemePiece(form: sp.sufDisp, gloss: sp.sufGloss, role: "case")
                    ],
                    features: fd,
                    meta: V2NotesConcepts(
                        extraNote: "Inflected pronoun of \(sp.lemma) (\(sp.subpos)).",
                        extraConcepts: fd["polite"] != nil ? ["bn:four_tier_politeness"] : []
                    )
                )
            )
        }
        if let sp = BnGrammarRules.irregVerbsBn[norm] {
            let cards = enrichCardsBn(helper.cards(sp.cardId), norm: norm, pos: sp.pos)
            let u1 = helper.firstUsageNote(bnLex(sp.lemma))
            let unote = u1.isEmpty ? helper.firstUsageNote(bnLex(norm)) : u1
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cards, reading: romAuto, subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)],
                    features: sp.features, paradigm: sp.pos == "verb" ? bnParadigm(sp.lemma) : [:],
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
                )
            )
        }
        return analyzeClosedBn(raw, norm: norm, romAuto: romAuto)
    }

    private func analyzeClosedBn(_ raw: String, norm: String, romAuto: String) -> UniversalEntry? {
        guard let sp = BnGrammarRules.closedBn[norm] else { return nil }
        let cards = enrichCardsBn(helper.cards(sp.cardId), norm: norm, pos: sp.pos)
        let u1 = helper.firstUsageNote(bnLex(norm))
        let unote = u1.isEmpty ? helper.firstUsageNote(bnLex(sp.lemma)) : u1
        var fd: [String: String] = [:]
        if norm == Self.normApni || norm == Self.normTini {
            fd["polite"] = "apni"
        } else if norm == Self.normTumi {
            fd["polite"] = "tumi"
        } else if norm == Self.normTui {
            fd["polite"] = "tui"
        }
        let morphs: [MorphemePiece]
        if sp.subpos.hasPrefix("num+") {
            let has2 = Self.numClf2Tails.contains { V2GrammarPackHelper.scalarHasSuffix(raw, $0) }
            let clfPart = V2GrammarPackHelper.scalarSuffix(raw, has2 ? 2 : 1)
            morphs = [
                MorphemePiece(form: sp.lemma, gloss: sp.lemma, role: "num"),
                MorphemePiece(form: clfPart, gloss: "classifier", role: "classifier")
            ]
        } else {
            morphs = [MorphemePiece(form: raw, gloss: sp.gloss, role: sp.pos)]
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["\(sp.gloss) (\(sp.lemma))"], cards: cards, reading: romAuto,
                subpos: sp.subpos, morphemes: morphs, features: fd,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }

    private func analyzeLexOrInflBn(_ raw: String, norm: String, romAuto: String) -> UniversalEntry? {
        let lexAll = bnLex(norm)
        let inflAll = bnInfl(norm)
        let bestLex = lexAll.first
        let bestInfl = inflAll.first
        if let chosen = bestLex,
            bestInfl == nil || chosen.freqRank <= 30000 || Self.preferLexPos.contains(chosen.pos)
        {
            let cards = enrichCardsBn([], norm: norm, pos: chosen.pos)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: chosen.lemma, pos: chosen.pos, shortGloss: chosen.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(chosen.senses, limit: 3), cards: cards,
                    reading: chosen.reading.isEmpty ? romAuto : chosen.reading, subpos: chosen.subpos,
                    morphemes: [MorphemePiece(form: raw, gloss: chosen.shortGloss, role: chosen.pos)],
                    paradigm: chosen.pos == "verb" ? bnParadigm(chosen.lemma) : [:],
                    meta: V2NotesConcepts(usageNotes: chosen.usageNotes, extraNote: chosen.preferredNote)
                )
            )
        }
        guard let chosenInfl = inflAll.first(where: { $0.features.contains(";") }) ?? bestInfl else { return nil }
        return buildFromInflBn(raw, norm: norm, romAuto: romAuto, infl: chosenInfl)
    }

    private func buildFromInflBn(
        _ raw: String, norm: String, romAuto: String, infl: GrammarInflRow
    ) -> UniversalEntry {
        let lemRows = bnLex(BnGrammarRules.foldBn(infl.lemma))
        let base = lemRows.first(where: { $0.pos == infl.pos }) ?? lemRows.first
        let short = base?.shortGloss ?? infl.lemma
        let senses = base.map { V2GrammarPackHelper.splitSenses($0.senses, limit: 3) } ?? [infl.lemma]
        let unote = base?.usageNotes ?? ""
        var (fDict, fCards, fLbl) = BnGrammarRules.humanBnFeats(infl.features)
        if infl.pos == "verb" && fDict["polite"] == nil {
            if Self.tuiInflTails.contains(where: { V2GrammarPackHelper.scalarHasSuffix(norm, $0) }) {
                fDict["polite"] = "tui"
                fCards.append("bn:polite:verbs")
            } else if Self.apniInflTails.contains(where: { V2GrammarPackHelper.scalarHasSuffix(norm, $0) }) {
                fDict["polite"] = "apni"
                fCards.append("bn:polite:verbs")
            } else if Self.tumiInflTails.contains(where: { V2GrammarPackHelper.scalarHasSuffix(norm, $0) }) {
                fDict["polite"] = "tumi"
                fCards.append("bn:polite:verbs")
            }
        }
        let cards = enrichCardsBn(helper.cardsForIds(fCards), norm: norm, pos: infl.pos)
        let mGloss = fLbl.isEmpty ? short : "\(short) (\(fLbl))"
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: infl.lemma, pos: infl.pos, shortGloss: short,
                senses: senses, cards: cards, reading: romAuto, subpos: fLbl,
                morphemes: [MorphemePiece(form: raw, gloss: mGloss, role: infl.pos)],
                features: fDict, paradigm: infl.pos == "verb" ? bnParadigm(infl.lemma) : [:],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: fDict["polite"] != nil ? ["bn:four_tier_politeness"] : []
                )
            )
        )
    }

    private func peelBengaliMorphology(_ raw: String, norm: String, rom: String) -> UniversalEntry? {
        var st = PeelState(raw: raw, norm: norm, rom: rom, work: norm)
        if let e = peelFocusCliticBn(&st) { return e }
        if let e = peelNominalChainBn(&st) { return e }
        return peelVerbEndingsBn(&st)
    }

    private func peelFocusCliticBn(_ st: inout PeelState) -> UniversalEntry? {
        for item in Self.focusCliticsBn {
            if st.work.unicodeScalars.count >= 4,
                let baseTry = V2GrammarPackHelper.scalarStripSuffix(st.work, item.suf, minStemScalars: 1)
            {
                let validBase =
                    !bnLex(baseTry).isEmpty || !bnInfl(baseTry).isEmpty
                    || BnGrammarRules.fusedPronBn[baseTry] != nil
                    || BnGrammarRules.closedBn[baseTry] != nil
                    || BnGrammarRules.caseSuffixesBn.contains {
                        V2GrammarPackHelper.scalarHasSuffix(baseTry, $0.normSuf)
                    }
                    || BnGrammarRules.classifiersBn.contains {
                        V2GrammarPackHelper.scalarHasSuffix(baseTry, $0.normSuf)
                    }
                if validBase {
                    st.work = baseTry
                    st.trailMorphs.insert(MorphemePiece(form: item.suf, gloss: item.gloss, role: "focus_clitic"), at: 0)
                    st.trailCards.append("bn:part:focus")
                    break
                }
            }
        }
        guard !st.trailMorphs.isEmpty else { return nil }
        if let sp = BnGrammarRules.fusedPronBn[st.work] {
            let cards = helper.cardsForIds([sp.card1, sp.card2] + st.trailCards)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: st.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) + focus clitic"], cards: cards, reading: st.rom, subpos: sp.subpos,
                    morphemes: [
                        MorphemePiece(form: sp.stemDisp, gloss: sp.lemma, role: "pron"),
                        MorphemePiece(form: sp.sufDisp, gloss: sp.sufGloss, role: "case")
                    ] + st.trailMorphs,
                    meta: V2NotesConcepts(extraConcepts: ["core:clitic"])
                )
            )
        }
        if let sp = BnGrammarRules.closedBn[st.work] {
            let cards = helper.cardsForIds([sp.cardId] + st.trailCards)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: st.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                    senses: ["\(sp.gloss) + focus clitic"], cards: cards, reading: st.rom, subpos: sp.subpos,
                    morphemes: [MorphemePiece(form: st.work, gloss: sp.gloss, role: sp.pos)] + st.trailMorphs,
                    meta: V2NotesConcepts(extraConcepts: ["core:clitic"])
                )
            )
        }
        return nil
    }

    private func peelNominalChainBn(_ st: inout PeelState) -> UniversalEntry? {
        var cur = st.work
        var caseM: MorphemePiece?
        var clfM: MorphemePiece?

        for cs in BnGrammarRules.caseSuffixesBn {
            guard let cand = V2GrammarPackHelper.scalarStripSuffix(cur, cs.normSuf, minStemScalars: 2) else { continue }
            if !restoreBnNominal(cand).isEmpty
                || BnGrammarRules.classifiersBn.contains(where: {
                    V2GrammarPackHelper.scalarHasSuffix(cand, $0.normSuf)
                })
            {
                cur = cand
                caseM = MorphemePiece(form: cs.rawSuf, gloss: cs.gloss, role: "case")
                st.feats["case"] = cs.tag
                st.trailCards.insert(cs.cardId, at: 0)
                break
            }
        }
        if caseM == nil {
            let (matraPair, vnEntry) = peelMatraCaseOrVerbalNounGenBn(&st, cur: cur)
            if let vnEntry { return vnEntry }
            if let mp = matraPair {
                cur = mp.cand
                caseM = mp.piece
            }
        }
        for cl in BnGrammarRules.classifiersBn {
            guard let cand = V2GrammarPackHelper.scalarStripSuffix(cur, cl.normSuf, minStemScalars: 1) else { continue }
            if !restoreBnNominal(cand).isEmpty || BnGrammarRules.closedBn[cand] != nil {
                cur = cand
                clfM = MorphemePiece(form: cl.rawSuf, gloss: cl.gloss, role: "classifier")
                st.feats["def"] = "def"
                if cl.gloss.contains("pl.") { st.feats["num"] = "pl" }
                st.trailCards.insert(cl.cardId, at: 0)
                break
            }
        }
        guard clfM != nil || caseM != nil || !st.trailMorphs.isEmpty else { return nil }
        let restored = restoreBnNominal(cur)
        let lx = (!restored.isEmpty) ? restored : ((clfM == nil && caseM == nil) ? bnLex(cur) : [])
        guard let b = lx.first else { return nil }
        var morphs = [MorphemePiece(form: b.surf, gloss: b.shortGloss, role: b.pos)]
        if let clfM { morphs.append(clfM) }
        if let caseM { morphs.append(caseM) }
        morphs.append(contentsOf: st.trailMorphs)
        let cards = enrichCardsBn(helper.cardsForIds(st.trailCards), norm: st.norm, pos: b.pos)
        let subParts = [clfM?.gloss, caseM?.gloss].compactMap { $0 }.joined(separator: " + ")
        return helper.buildEntry(
            V2EntrySpec(
                surface: st.raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cards,
                reading: st.rom, subpos: subParts, morphemes: morphs, features: st.feats,
                meta: V2NotesConcepts(
                    usageNotes: b.usageNotes, extraNote: b.usageNotes,
                    extraConcepts: [clfM != nil ? "bn:classifier_enclitics" : "bn:zero_gender_case_suffixes"]
                )
            )
        )
    }

    private func peelMatraCaseOrVerbalNounGenBn(
        _ st: inout PeelState, cur: String
    ) -> ((cand: String, piece: MorphemePiece)?, UniversalEntry?) {
        for mc in Self.matraCasesBn {
            guard let cand = V2GrammarPackHelper.scalarStripSuffix(cur, mc.normSuf, minStemScalars: 2) else { continue }
            if !restoreBnNominal(cand).isEmpty {
                st.feats["case"] = mc.tag
                st.trailCards.insert(mc.cardId, at: 0)
                return ((cand, MorphemePiece(form: mc.rawSuf, gloss: mc.gloss, role: "case")), nil)
            }
        }
        if V2GrammarPackHelper.scalarHasSuffix(cur, "ার") && cur.unicodeScalars.count >= 4 {
            let vnCand = V2GrammarPackHelper.scalarDropLast(cur, 1)
            if let b = bnLex(vnCand).first(where: { $0.pos == "verb" || $0.pos == "noun" }) {
                let cards = enrichCardsBn(
                    helper.cardsForIds(["bn:case:gen", "bn:form:nonfin"] + st.trailCards), norm: st.norm, pos: b.pos
                )
                let entry = helper.buildEntry(
                    V2EntrySpec(
                        surface: st.raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cards,
                        reading: st.rom, subpos: "verbal noun + gen. -র",
                        morphemes: [
                            MorphemePiece(form: b.surf, gloss: b.shortGloss, role: b.pos),
                            MorphemePiece(form: "র", gloss: "genitive", role: "case")
                        ] + st.trailMorphs,
                        features: ["case": "gen", "form": "ger"],
                        paradigm: b.pos == "verb" ? bnParadigm(b.lemma) : [:],
                        meta: V2NotesConcepts(
                            usageNotes: b.usageNotes, extraNote: b.usageNotes,
                            extraConcepts: ["bn:zero_gender_case_suffixes"]
                        )
                    )
                )
                return (nil, entry)
            }
        }
        return (nil, nil)
    }

    private func peelVerbEndingsBn(_ st: inout PeelState) -> UniversalEntry? {
        for rule in BnGrammarRules.verbEndingsBn {
            guard let stem = V2GrammarPackHelper.scalarStripSuffix(st.work, rule.normSuf, minStemScalars: 1),
                let b = findVerbLemma(stem)
            else { continue }
            let cards = enrichCardsBn(helper.cardsForIds([rule.cardId] + st.trailCards), norm: st.norm, pos: b.pos)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: st.raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(b.senses, limit: 3), cards: cards,
                    reading: st.rom, subpos: rule.label,
                    morphemes: [
                        MorphemePiece(form: stem, gloss: b.shortGloss, role: "verb_stem"),
                        MorphemePiece(form: rule.dispSuf, gloss: rule.label, role: "ending")
                    ] + st.trailMorphs,
                    features: rule.features, paradigm: bnParadigm(b.lemma),
                    meta: V2NotesConcepts(
                        usageNotes: b.usageNotes, extraNote: b.usageNotes, conceptPos: "verb",
                        extraConcepts: rule.features["polite"] != nil ? ["bn:four_tier_politeness"] : []
                    )
                )
            )
        }
        return nil
    }

    private func detectConstructions(tokens: [UniversalToken], wordIdxs: [Int]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        var genSubjWi = -1
        for (k, wi) in wordIdxs.enumerated() {
            let p1 = tokens[wi].primary
            let w1n = BnGrammarRules.foldBn(tokens[wi].raw)
            let f1 = p1?.features ?? [:]
            let m1 = p1?.morphemes ?? []

            if m1.contains(where: { $0.role == "classifier" }) {
                out.append(
                    ClauseBracket(
                        type: "classifier_enclitic", shortLabel: "-টা/-গুলো clf",
                        label: "Bengali classifier enclitic (\(tokens[wi].raw))", surface: tokens[wi].raw,
                        explanation:
                            "Classifier enclitic attached to “\(p1?.lemma ?? "")” marking definiteness or counted quantity.",
                        startIdx: wi, endIdx: wi
                    )
                )
            }
            if f1["case"] == "gen" && p1?.pos == "pron" { genSubjWi = wi }
            if genSubjWi >= 0 && genSubjWi < wi && (p1?.lemma == Self.normLaga || w1n == Self.normDorkar) {
                out.append(
                    ClauseBracket(
                        type: "genitive_experiencer", shortLabel: "আমার + লাগা",
                        label: "Genitive experiencer subject (\(tokens[genSubjWi].raw) … \(tokens[wi].raw))",
                        surface: "\(tokens[genSubjWi].raw) … \(tokens[wi].raw)",
                        explanation:
                            "Bengali marks the experiencer of feelings/needs in the genitive (“\(tokens[genSubjWi].raw)”) with 3rd-person “\(tokens[wi].raw)”.",
                        startIdx: genSubjWi, endIdx: wi
                    )
                )
                genSubjWi = -1
            }
            if k + 1 < wordIdxs.count {
                appendPairConstructions(
                    tokens: tokens, wi: wi, wj: wordIdxs[k + 1], w1n: w1n, p1: p1, f1: f1, out: &out
                )
            }
        }
        return out
    }

    private func appendPairConstructions(
        tokens: [UniversalToken], wi: Int, wj: Int, w1n: String,
        p1: UniversalEntry?, f1: [String: String], out: inout [ClauseBracket]
    ) {
        let p2 = tokens[wj].primary
        let w2n = BnGrammarRules.foldBn(tokens[wj].raw)
        if BnGrammarRules.lightVerbHeadsBn.contains(w1n), let lem2 = p2?.lemma,
            BnGrammarRules.lightVerbsBn.contains(lem2)
        {
            out.append(
                ClauseBracket(
                    type: "conjunct_light_verb", shortLabel: "light verb",
                    label: "Conjunct light verb (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Nominal/adjectival head “\(tokens[wi].raw)” + light verb “\(lem2)” (“\(tokens[wj].raw)”).",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if p1?.pos == "verb" && Self.negParticles.contains(w2n) {
            out.append(
                ClauseBracket(
                    type: "post_verbal_negation", shortLabel: "verb + না",
                    label: "Post-verbal negation (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Unlike Hindi/Spanish, Bengali places negation “\(tokens[wj].raw)” AFTER the conjugated verb “\(tokens[wi].raw)”.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
        if f1["case"] == "gen" && BnGrammarRules.postpositionsBn.contains(w2n) {
            out.append(
                ClauseBracket(
                    type: "genitive_postposition", shortLabel: "-র + postp",
                    label: "Genitive-governed postposition (\(tokens[wi].raw) \(tokens[wj].raw))",
                    surface: "\(tokens[wi].raw) \(tokens[wj].raw)",
                    explanation:
                        "Bengali postposition “\(tokens[wj].raw)” governs genitive -র/-এর on “\(tokens[wi].raw)”.",
                    startIdx: wi, endIdx: wj
                )
            )
        }
    }

    private func finalizeBengaliRegister(
        pols: Set<String>, regFlags: [UniversalRegisterFlag], constructions: inout [ClauseBracket]
    ) -> String {
        if pols.contains("apni") {
            constructions.append(
                ClauseBracket(
                    type: "politeness_apni", shortLabel: "আপনি hon.",
                    label: "Honorific আপনি register (-এন / -উন)", surface: "আপনি",
                    explanation:
                        "Uses respectful আপনি/তিনি pronoun tier and/or honorific -এন/-উন verb conjugation."
                )
            )
        } else if pols.contains("tui") {
            constructions.append(
                ClauseBracket(
                    type: "politeness_tui", shortLabel: "তুই int.",
                    label: "Intimate তুই register (-ইস)", surface: "তুই",
                    explanation: "Uses intimate তুই pronoun tier and/or -ইস/-ছিস/-বি verb conjugation."
                )
            )
        }
        if !regFlags.isEmpty { return "chat_slang_detected" }
        if pols.contains("apni") { return "honorific_apni" }
        if pols.contains("tui") { return "intimate_tui" }
        if pols.contains("tumi") { return "familiar_tumi" }
        return "standard"
    }
}
