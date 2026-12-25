import Foundation

/// Offline Esperanto (`eo`) 100% deterministic morphological, correlative (`tabelvortoj`),
/// 6-participle, and affix-decomposition analyzer backed by `vipi-grammar-db-2`.
final class EoGrammarAnalyzer: V2GrammarAnalyzing {
    private struct VerbEndSpec: Sendable {
        let suffix: String
        let label: String
        let features: [String: String]
        let cardId: String
    }

    private struct PtcpEndSpec: Sendable {
        let end: String
        let pos: String
        let features: [String: String]
    }

    private struct NominalEndSpec: Sendable {
        let suffix: String
        let pos: String
        let lemEnd: String
        let features: [String: String]
        let baseCardId: String
    }

    private static let rootEnds = ["i", "o", "a", "e"]
    private static let corrAccEnds: Set<String> = ["u", "o", "a", "e"]
    private static let corrPlEnds: Set<String> = ["u", "a"]
    private static let standalonePronPrefs: Set<String> = ["ki", "i", "neni"]
    private static let corrNominalNextEnds = ["o", "oj", "on", "ojn", "a", "aj", "an", "ajn"]
    private static let knownEoPropns: Set<String> = ["esperanto", "prago", "eŭropo", "berlino", "parizo"]

    private static let possEndings: [(suf: String, feats: [String: String], label: String)] = [
        ("ajn", ["num": "pl", "case": "acc"], "poss. acc.pl"),
        ("an", ["num": "sg", "case": "acc"], "poss. acc.sg"),
        ("aj", ["num": "pl", "case": "nom"], "poss. pl"),
        ("a", ["num": "sg", "case": "nom"], "poss. sg")
    ]

    private static let verbEndings: [VerbEndSpec] = [
        VerbEndSpec(
            suffix: "as", label: "present", features: ["tense": "pres", "mood": "ind"], cardId: "eo:tense:PRES_AS"),
        VerbEndSpec(
            suffix: "is", label: "past", features: ["tense": "past", "mood": "ind"], cardId: "eo:tense:PAST_IS"),
        VerbEndSpec(
            suffix: "os", label: "future", features: ["tense": "fut", "mood": "ind"], cardId: "eo:tense:FUT_OS"),
        VerbEndSpec(suffix: "us", label: "conditional", features: ["mood": "cond"], cardId: "eo:mood:COND_US"),
        VerbEndSpec(suffix: "i", label: "infinitive", features: ["form": "inf"], cardId: "eo:verb:INF_I"),
        VerbEndSpec(suffix: "u", label: "volitive / imp.", features: ["mood": "vol"], cardId: "eo:mood:VOL_U")
    ]

    private static let ptcpEndings: [PtcpEndSpec] = [
        PtcpEndSpec(end: "ajn", pos: "verb", features: ["num": "pl", "case": "acc", "form": "ptcp"]),
        PtcpEndSpec(end: "an", pos: "verb", features: ["num": "sg", "case": "acc", "form": "ptcp"]),
        PtcpEndSpec(end: "aj", pos: "verb", features: ["num": "pl", "case": "nom", "form": "ptcp"]),
        PtcpEndSpec(end: "a", pos: "verb", features: ["num": "sg", "case": "nom", "form": "ptcp"]),
        PtcpEndSpec(end: "e", pos: "adv", features: ["form": "ptcp_adv"]),
        PtcpEndSpec(end: "ojn", pos: "noun", features: ["num": "pl", "case": "acc"]),
        PtcpEndSpec(end: "on", pos: "noun", features: ["num": "sg", "case": "acc"]),
        PtcpEndSpec(end: "oj", pos: "noun", features: ["num": "pl", "case": "nom"]),
        PtcpEndSpec(end: "o", pos: "noun", features: ["num": "sg", "case": "nom"])
    ]

    private static let nominalEndings: [NominalEndSpec] = [
        NominalEndSpec(
            suffix: "ojn", pos: "noun", lemEnd: "o", features: ["num": "pl", "case": "acc"], baseCardId: "eo:pos:noun_o"
        ),
        NominalEndSpec(
            suffix: "on", pos: "noun", lemEnd: "o", features: ["num": "sg", "case": "acc"], baseCardId: "eo:pos:noun_o"),
        NominalEndSpec(
            suffix: "oj", pos: "noun", lemEnd: "o", features: ["num": "pl", "case": "nom"], baseCardId: "eo:pos:noun_o"),
        NominalEndSpec(
            suffix: "o", pos: "noun", lemEnd: "o", features: ["num": "sg", "case": "nom"], baseCardId: "eo:pos:noun_o"),
        NominalEndSpec(
            suffix: "ajn", pos: "adj", lemEnd: "a", features: ["num": "pl", "case": "acc"], baseCardId: "eo:pos:adj_a"),
        NominalEndSpec(
            suffix: "an", pos: "adj", lemEnd: "a", features: ["num": "sg", "case": "acc"], baseCardId: "eo:pos:adj_a"),
        NominalEndSpec(
            suffix: "aj", pos: "adj", lemEnd: "a", features: ["num": "pl", "case": "nom"], baseCardId: "eo:pos:adj_a"),
        NominalEndSpec(
            suffix: "a", pos: "adj", lemEnd: "a", features: ["num": "sg", "case": "nom"], baseCardId: "eo:pos:adj_a"),
        NominalEndSpec(
            suffix: "en", pos: "adv", lemEnd: "e", features: ["case": "acc", "dir": "motion"],
            baseCardId: "eo:pos:adv_e"),
        NominalEndSpec(suffix: "e", pos: "adv", lemEnd: "e", features: [:], baseCardId: "eo:pos:adv_e")
    ]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func eoLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave7(norm, limit: 8, matchTheLetter: true)
    }

    private func lookupRootGloss(_ root: String) -> (gloss: String, senses: [String], usageNotes: String) {
        for end in Self.rootEnds {
            if let b = eoLex(root + end).first {
                return (b.shortGloss, V2GrammarPackHelper.splitSenses(b.senses), b.usageNotes)
            }
        }
        return ("", [], "")
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: EoGrammarRules.tokenRegexEo) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: EoGrammarRules.punctRegex) {
                kind = "punct"
            } else if GrammarTextHelpers.matchesEntire(v, regex: EoGrammarRules.numRegex) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: EoGrammarRules.letterRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        let wIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var p2ord: [Int: Int] = [:]
        for (ord, pi) in wIdxs.enumerated() { p2ord[pi] = ord }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16
                    )
                )
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "eo:pos:noun_o"))
            default:
                let wo = p2ord[pi] ?? 0
                let nextNorm = wo + 1 < wIdxs.count ? EoGrammarRules.foldEo(rawPieces[wIdxs[wo + 1]].raw) : ""
                tokens.append(resolveEoWordToken(piece, nextNorm: nextNorm, regFlags: &regFlags))
            }
        }

        let wordIdxs = tokens.indices.filter { tokens[$0].kind == "word" }
        let tokJoined = wordIdxs.map { EoGrammarRules.foldEo(tokens[$0].raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: tokJoined)
        let constructions = EoGrammarRules.detectConstructions(tokens: tokens, wordIdxs: wordIdxs)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func resolveEoWordToken(
        _ piece: V2RawPiece, nextNorm: String, regFlags: inout [UniversalRegisterFlag]
    ) -> UniversalToken {
        let lowRaw = piece.raw.lowercased()
        let norm = EoGrammarRules.foldEo(piece.raw)
        var rm = helper.store.registerMarkers[lowRaw] ?? helper.store.registerMarkers[norm]
        if let cur = rm, cur.variety == "XSYS", lowRaw == norm { rm = nil }
        if rm == nil && lowRaw != norm { rm = helper.store.registerMarkers["cxu"] }
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let prim = analyzeWord(piece.raw, nextNorm: nextNorm) ?? rm.map { buildRegFallback(piece.raw, rm: $0) }
        return UniversalToken(
            kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
            resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
        )
    }

    private func buildEoEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: [String],
        cards: [UniversalCard],
        subpos: String = "",
        morphemes: [MorphemePiece]? = nil,
        features: [String: String] = [:],
        meta: V2NotesConcepts = V2NotesConcepts()
    ) -> UniversalEntry {
        let par: [String: String]
        if pos == "verb" && V2GrammarPackHelper.scalarHasSuffix(lemma, "i") {
            let base = V2GrammarPackHelper.scalarDropLast(lemma, 1)
            par = [
                "inf": lemma, "pres": "\(base)as", "past": "\(base)is",
                "fut": "\(base)os", "cond": "\(base)us", "vol": "\(base)u"
            ]
        } else {
            par = [:]
        }
        let effMeta = V2NotesConcepts(
            usageNotes: meta.usageNotes, extraNote: meta.extraNote, registerTag: meta.registerTag,
            conceptPos: meta.conceptPos ?? pos, extraConcepts: meta.extraConcepts
        )
        return helper.buildEntry(
            V2EntrySpec(
                surface: surface, lemma: lemma, pos: pos, shortGloss: shortGloss,
                senses: senses, cards: cards, reading: "", subpos: subpos,
                morphemes: morphemes, features: features, paradigm: par, meta: effMeta
            )
        )
    }

    private func buildRegFallback(_ raw: String, rm: UniversalRegisterFlag) -> UniversalEntry {
        let vLow = rm.variety.lowercased()
        let stdFirst = rm.stdEquiv.components(separatedBy: " / ").first ?? rm.stdEquiv
        return buildEoEntry(
            surface: raw, lemma: stdFirst, pos: "intj", shortGloss: String(rm.stdEquiv.prefix(18)),
            senses: [rm.note], cards: helper.cards("eo:pos:adv_e"), subpos: vLow,
            features: ["register": vLow], meta: V2NotesConcepts(extraNote: rm.note)
        )
    }

    private func decomposeAffixes(_ stem: String) -> (morphs: [MorphemePiece], cids: [String], rootGloss: String) {
        var prefs: [EoGrammarRules.AffixRule] = []
        var sufs: [EoGrammarRules.AffixRule] = []
        var cur = stem
        for _ in 0..<2 {
            guard let hit = findMatchingPrefix(cur) else { break }
            prefs.append(hit)
            cur = V2GrammarPackHelper.scalarDropFirst(cur, hit.form.unicodeScalars.count)
        }
        for _ in 0..<2 {
            var matched = false
            for sf in EoGrammarRules.eoSuffixes {
                if let rem = V2GrammarPackHelper.scalarStripSuffix(cur, sf.form, minStemScalars: 2),
                    !lookupRootGloss(rem).gloss.isEmpty
                {
                    sufs.append(sf)
                    cur = rem
                    matched = true
                    break
                }
            }
            if !matched { break }
        }
        sufs.reverse()
        let rGl = lookupRootGloss(cur).gloss
        var morphs: [MorphemePiece] = []
        var cids: [String] = []
        for pf in prefs {
            morphs.append(MorphemePiece(form: "\(pf.form)-", gloss: pf.gloss, role: "prefix"))
            cids.append(pf.cardId)
        }
        morphs.append(MorphemePiece(form: cur, gloss: rGl.isEmpty ? cur : rGl, role: "root"))
        for sf in sufs {
            morphs.append(MorphemePiece(form: "-\(sf.form)-", gloss: sf.gloss, role: "suffix"))
            cids.append(sf.cardId)
        }
        return (morphs, cids, rGl)
    }

    private func findMatchingPrefix(_ cur: String) -> EoGrammarRules.AffixRule? {
        for pf in EoGrammarRules.eoPrefixes {
            guard let rem = V2GrammarPackHelper.scalarStripPrefix(cur, pf.form, minStemScalars: 2) else {
                continue
            }
            if !lookupRootGloss(rem).gloss.isEmpty { return pf }
            for sf in EoGrammarRules.eoSuffixes {
                if let sub = V2GrammarPackHelper.scalarStripSuffix(rem, sf.form, minStemScalars: 2),
                    !lookupRootGloss(sub).gloss.isEmpty
                {
                    return pf
                }
            }
        }
        return nil
    }

    private func analyzeWord(_ raw: String, nextNorm: String) -> UniversalEntry? {
        let norm = EoGrammarRules.foldEo(raw)
        if let spec = EoGrammarRules.closedExactEo[norm] { return buildClosedEntry(raw, spec: spec) }
        if let e = analyzePronounEo(raw, norm: norm) { return e }
        if let e = analyzeCorrelativeEo(raw, norm: norm, nextNorm: nextNorm) { return e }
        if let e = analyzeVerbEo(raw, norm: norm) { return e }
        if let e = analyzeParticipleEo(raw, norm: norm) { return e }
        if let e = analyzeNominalEo(raw, norm: norm) { return e }
        if let b = eoLex(norm).first {
            return buildEoEntry(
                surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(b.senses), cards: helper.cards("eo:pos:noun_o"),
                subpos: b.subpos, meta: V2NotesConcepts(usageNotes: b.usageNotes)
            )
        }
        if raw.first?.isUppercase == true {
            return buildEoEntry(
                surface: raw, lemma: raw, pos: "propn", shortGloss: String(raw.prefix(18)),
                senses: ["proper noun (\(raw))"], cards: helper.cards("eo:pos:noun_o"), subpos: "name"
            )
        }
        return nil
    }

    private func buildClosedEntry(_ raw: String, spec: EoGrammarRules.ClosedSpec) -> UniversalEntry {
        let unote = eoLex(spec.lemma).first?.usageNotes ?? ""
        return buildEoEntry(
            surface: raw, lemma: spec.lemma, pos: spec.pos, shortGloss: spec.gloss, senses: [spec.gloss],
            cards: helper.cardsForIds(spec.cardIds), subpos: spec.features["mood"] ?? "",
            features: spec.features, meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
        )
    }

    private func analyzePronounEo(_ raw: String, norm: String) -> UniversalEntry? {
        let strippedN = V2GrammarPackHelper.scalarStripSuffix(norm, "n", minStemScalars: 1)
        let isAcc = strippedN.map { EoGrammarRules.eoPronouns[$0] != nil } ?? false
        let pbaseDirect = isAcc ? (strippedN ?? norm) : norm
        if let (pgl, ptag) = EoGrammarRules.eoPronouns[pbaseDirect] {
            let cids = isAcc ? ["eo:pron:core", "eo:case:ACC_N"] : ["eo:pron:core"]
            let unote = eoLex(pbaseDirect).first?.usageNotes ?? ""
            var morphs = [MorphemePiece(form: pbaseDirect, gloss: pgl, role: "pron")]
            if isAcc { morphs.append(MorphemePiece(form: "-n", gloss: "acc.", role: "suffix")) }
            let per = (ptag.first?.isNumber == true) ? String(ptag.first!) : "3"
            let accNote = isAcc ? ", acc." : ""
            return buildEoEntry(
                surface: raw, lemma: pbaseDirect, pos: "pron", shortGloss: pgl,
                senses: ["\(pgl) (\(ptag)\(accNote))"], cards: helper.cardsForIds(cids),
                subpos: "\(ptag) \(isAcc ? "acc" : "nom")".trimmingCharacters(in: .whitespaces),
                morphemes: morphs, features: ["per": per, "case": isAcc ? "acc" : "nom"],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        }
        for (asuf, afd, albl) in Self.possEndings {
            guard let pbase = V2GrammarPackHelper.scalarStripSuffix(norm, asuf, minStemScalars: 1),
                let (pgl, _) = EoGrammarRules.eoPronouns[pbase]
            else { continue }
            var cids = ["eo:pron:core", "eo:pos:adj_a"]
            var morphs = [
                MorphemePiece(form: pbase, gloss: pgl, role: "pron"),
                MorphemePiece(form: "-a", gloss: "poss. adj.", role: "suffix")
            ]
            if asuf.contains("j") {
                cids.append("eo:num:plural_j")
                morphs.append(MorphemePiece(form: "-j", gloss: "plural", role: "suffix"))
            }
            if asuf.contains("n") {
                cids.append("eo:case:ACC_N")
                morphs.append(MorphemePiece(form: "-n", gloss: "acc.", role: "suffix"))
            }
            var feats: [String: String] = ["poss": "yes"]
            for (k, v) in afd { feats[k] = v }
            var exc = ["eo:pos_endings"]
            if asuf.unicodeScalars.count > 1 { exc.append("eo:plural_j_accusative_n") }
            return buildEoEntry(
                surface: raw, lemma: "\(pbase)a", pos: "pron", shortGloss: "\(pgl) (poss.)",
                senses: ["possessive of \(pbase) (\(albl))"], cards: helper.cardsForIds(cids),
                subpos: albl, morphemes: morphs, features: feats,
                meta: V2NotesConcepts(extraConcepts: exc)
            )
        }
        return nil
    }

    private func analyzeCorrelativeEo(_ raw: String, norm: String, nextNorm: String) -> UniversalEntry? {
        var cBase = norm
        var hasJ = false
        var hasN = false
        if let pre = V2GrammarPackHelper.scalarStripSuffix(cBase, "jn", minStemScalars: 2) {
            cBase = pre
            hasJ = true
            hasN = true
        } else if let pre = V2GrammarPackHelper.scalarStripSuffix(cBase, "n", minStemScalars: 1),
            let sp = EoGrammarRules.eoCorrelatives[pre], Self.corrAccEnds.contains(sp.endingPart)
        {
            cBase = pre
            hasN = true
        } else if let pre = V2GrammarPackHelper.scalarStripSuffix(cBase, "j", minStemScalars: 1),
            let sp = EoGrammarRules.eoCorrelatives[pre], Self.corrPlEnds.contains(sp.endingPart)
        {
            cBase = pre
            hasJ = true
        }
        guard let spec = EoGrammarRules.eoCorrelatives[cBase] else { return nil }
        var cpos = spec.pos
        let nextIsNom =
            !nextNorm.isEmpty
            && Self.corrNominalNextEnds.contains(where: { V2GrammarPackHelper.scalarHasSuffix(nextNorm, $0) })
        if spec.endingPart == "u" && !nextIsNom && Self.standalonePronPrefs.contains(spec.prefixPart) {
            cpos = "pron"
        }
        let pInfo = EoGrammarRules.eoCorrPrefixes[spec.prefixPart] ?? ("", "")
        let eRole = EoGrammarRules.eoCorrEndings[spec.endingPart]?.role ?? ""
        var morphs = [
            MorphemePiece(form: "\(spec.prefixPart)-", gloss: "\(pInfo.meaning) (\(pInfo.role))", role: "corr_prefix"),
            MorphemePiece(form: "-\(spec.endingPart)", gloss: eRole, role: "corr_ending")
        ]
        var cids = ["eo:corr:tabelvortoj"]
        var feats: [String: String] = ["correlative": "\(spec.prefixPart)+\(spec.endingPart)"]
        if hasJ {
            morphs.append(MorphemePiece(form: "-j", gloss: "plural", role: "suffix"))
            cids.append("eo:num:plural_j")
            feats["num"] = "pl"
        }
        if hasN {
            let nGl = spec.endingPart == "e" ? "direction (-ward)" : "acc."
            morphs.append(MorphemePiece(form: "-n", gloss: nGl, role: "suffix"))
            cids.append("eo:case:ACC_N")
            feats["case"] = "acc"
        }
        let shortRaw = (spec.endingPart == "e" && hasN) ? "to \(spec.gloss)" : spec.gloss
        return buildEoEntry(
            surface: raw, lemma: cBase, pos: cpos, shortGloss: String(shortRaw.prefix(18)),
            senses: ["Esperanto correlative (\(spec.prefixPart)- [\(pInfo.role)] + -\(spec.endingPart) [\(eRole)])"],
            cards: helper.cardsForIds(cids), subpos: "tabelvorto (\(spec.prefixPart)-\(spec.endingPart))",
            morphemes: morphs, features: feats,
            meta: V2NotesConcepts(
                extraNote:
                    "45-cell tabelvortoj matrix: \(spec.prefixPart)- (\(pInfo.meaning)) + -\(spec.endingPart) (\(eRole)).",
                extraConcepts: ["eo:correlatives_table"]
            )
        )
    }

    private func analyzeVerbEo(_ raw: String, norm: String) -> UniversalEntry? {
        for v in Self.verbEndings {
            guard let vstem = V2GrammarPackHelper.scalarStripSuffix(norm, v.suffix, minStemScalars: 2) else {
                continue
            }
            let vlem = "\(vstem)i"
            let lr = eoLex(vlem)
            var (morphs, afxCids, rGl) = decomposeAffixes(vstem)
            morphs.append(MorphemePiece(form: "-\(v.suffix)", gloss: v.label, role: "verb_ending"))
            let b = lr.first
            let short = b?.shortGloss ?? (rGl.isEmpty ? vlem : rGl)
            let senses = b.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? ["\(v.label) of \(vlem)"]
            let unote = b?.usageNotes ?? ""
            var exc = ["eo:pos_endings", "eo:tense_mood_participles"]
            if !afxCids.isEmpty { exc.append("eo:derivational_affixes") }
            return buildEoEntry(
                surface: raw, lemma: vlem, pos: "verb", shortGloss: short, senses: senses,
                cards: helper.cardsForIds([v.cardId] + afxCids), subpos: v.label,
                morphemes: morphs, features: v.features,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exc)
            )
        }
        return nil
    }

    private func analyzeParticipleEo(_ raw: String, norm: String) -> UniversalEntry? {
        for pr in EoGrammarRules.eoParticiples {
            for pe in Self.ptcpEndings {
                let fullSuf = pr.tag + pe.end
                guard let vstem = V2GrammarPackHelper.scalarStripSuffix(norm, fullSuf, minStemScalars: 2) else {
                    continue
                }
                let vLex = eoLex("\(vstem)i").filter { $0.pos == "verb" }
                guard let firstV = vLex.first else { continue }
                let stemNoEnd = V2GrammarPackHelper.scalarDropLast(norm, pe.end.unicodeScalars.count)
                let nLex = eoLex(stemNoEnd + (pe.pos == "noun" ? "o" : "a"))
                if pe.pos == "noun" && vstem.unicodeScalars.count <= 2 && !nLex.isEmpty { continue }
                let lem = pe.pos == "noun" ? "\(stemNoEnd)o" : "\(vstem)i"
                let baseRow = (pe.pos == "noun" ? nLex.first : nil) ?? firstV
                var (morphs, afxCids, _) = decomposeAffixes(vstem)
                morphs.append(MorphemePiece(form: "-\(pr.tag)-", gloss: pr.label, role: "participle"))
                morphs.append(MorphemePiece(form: "-\(pe.end)", gloss: pe.pos, role: "ending"))
                var cids = ["eo:ptcp:six"] + afxCids
                if pe.end.contains("j") { cids.append("eo:num:plural_j") }
                if pe.end.contains("n") { cids.append("eo:case:ACC_N") }
                var feats = pe.features
                feats["tense"] = pr.tense
                feats["voice"] = pr.voice
                return buildEoEntry(
                    surface: raw, lemma: lem, pos: pe.pos, shortGloss: baseRow.shortGloss,
                    senses: V2GrammarPackHelper.splitSenses(baseRow.senses),
                    cards: helper.cardsForIds(cids), subpos: pr.label, morphemes: morphs,
                    features: feats, meta: V2NotesConcepts(extraConcepts: ["eo:tense_mood_participles"])
                )
            }
        }
        return nil
    }

    private func analyzeNominalEo(_ raw: String, norm: String) -> UniversalEntry? {
        for ne in Self.nominalEndings {
            guard let stem = V2GrammarPackHelper.scalarStripSuffix(norm, ne.suffix, minStemScalars: 2) else {
                continue
            }
            var lem = stem + ne.lemEnd
            var epos = ne.pos
            let isPropn =
                epos == "noun" && raw.first?.isUppercase == true
                && (Self.knownEoPropns.contains(lem) || eoLex(lem).contains(where: { $0.pos == "propn" }))
            if isPropn {
                epos = "propn"
                let dropN = min(ne.suffix.unicodeScalars.count, raw.unicodeScalars.count)
                lem = V2GrammarPackHelper.scalarDropLast(raw, dropN) + "o"
            }
            let lr = eoLex(EoGrammarRules.foldEo(lem))
            var (morphs, afxCids, rGl) = decomposeAffixes(stem)
            morphs.append(MorphemePiece(form: "-\(ne.lemEnd)", gloss: epos, role: "pos_ending"))
            var cids = [ne.baseCardId] + afxCids
            if ne.suffix.contains("j") {
                morphs.append(MorphemePiece(form: "-j", gloss: "plural", role: "suffix"))
                cids.append("eo:num:plural_j")
            }
            if ne.suffix.contains("n") {
                let nGl = ne.lemEnd == "e" ? "direction (-ward)" : "acc."
                morphs.append(MorphemePiece(form: "-n", gloss: nGl, role: "suffix"))
                cids.append("eo:case:ACC_N")
            }
            let b = lr.first
            let short = b?.shortGloss ?? (rGl.isEmpty ? lem : rGl)
            let senses = b.map { V2GrammarPackHelper.splitSenses($0.senses) } ?? ["Esperanto \(epos) (\(lem))"]
            let unote = b?.usageNotes ?? ""
            var exc = ["eo:pos_endings"]
            if ne.suffix.unicodeScalars.count > 1 { exc.append("eo:plural_j_accusative_n") }
            if !afxCids.isEmpty { exc.append("eo:derivational_affixes") }
            let sub = [ne.features["case"] ?? "", ne.features["num"] ?? ""]
                .filter { !$0.isEmpty }
                .joined(separator: " ")
            return buildEoEntry(
                surface: raw, lemma: lem, pos: epos, shortGloss: short, senses: senses,
                cards: helper.cardsForIds(cids), subpos: sub, morphemes: morphs,
                features: ne.features,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: exc)
            )
        }
        return nil
    }
}
