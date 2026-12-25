import Foundation

/// Offline Swedish (`sv`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
final class SvGrammarAnalyzer: V2GrammarAnalyzing {
    private static let commonInfVerbs: Set<String> = [
        "vara", "ha", "bli", "kunna", "gå", "komma", "se", "få", "göra", "ta",
        "säga", "bo", "må", "ses", "höras", "hinna", "förstå"
    ]
    private static let attInfPrevs: Set<String> = [
        "för", "utan", "genom", "kommer", "håller", "kul", "bra", "svårt", "lätt"
    ]
    private static let omSubjProns: Set<String> = [
        "jag", "du", "han", "hon", "hen", "den", "det", "vi", "ni", "de", "dom", "man"
    ]
    private static let infTrigs: Set<String> = [
        "ska", "skall", "skulle", "kan", "kunde", "vill", "ville", "måste", "bör", "borde", "att"
    ]
    private static let detPrevs: Set<String> = [
        "en", "ett", "den", "det", "de", "min", "mitt", "mina", "din", "ditt", "dina",
        "sin", "sitt", "sina", "vår", "vårt", "våra", "ingen", "inget", "inga",
        "varje", "denna", "detta", "dessa"
    ]
    private static let nonVerbOverridePos: Set<String> = ["prep", "conj", "det", "pron", "adv", "intj", "noun"]

    let helper: V2GrammarPackHelper

    init(store: GrammarV2PackStore) {
        self.helper = V2GrammarPackHelper(store: store, isRtl: false)
    }

    private func svLex(_ norm: String) -> [GrammarLexRow] {
        helper.queryLexWave4(norm, closedFreqCap: 700)
    }

    private func svInfl(_ norm: String) -> [GrammarInflRow] {
        helper.queryInflByFreq(norm, limit: 18)
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawPieces = helper.scanStandardChunks(text, chunkRegex: SvGrammarRules.rawChunkRegex) { v, st, en in
            let kind: String
            if GrammarTextHelpers.matchesEntire(v, regex: SvGrammarRules.punctRegex) {
                kind = "punct"
            } else if V2GrammarPackHelper.isAsciiDigits(v) {
                kind = "num_tok"
            } else if V2GrammarPackHelper.containsMatch(v, regex: SvGrammarRules.letterRegex) {
                kind = "word"
            } else {
                kind = "other"
            }
            return [V2RawPiece(kind: kind, raw: v, startUtf16: st, endUtf16: en)]
        }

        let wordIdxs = rawPieces.indices.filter { rawPieces[$0].kind == "word" || rawPieces[$0].kind == "num_tok" }
        var pieceToWordOrd: [Int: Int] = [:]
        for (ord, pi) in wordIdxs.enumerated() { pieceToWordOrd[pi] = ord }

        var tokens: [UniversalToken] = []
        var regFlags: [UniversalRegisterFlag] = []
        for (pi, piece) in rawPieces.enumerated() {
            switch piece.kind {
            case "protected", "punct", "other":
                tokens.append(
                    UniversalToken(
                        kind: piece.kind, raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16))
            case "num_tok":
                tokens.append(helper.buildNumberToken(piece, asciiVal: piece.raw, cardId: "sv:pos:propn_num"))
            default:
                let wo = pieceToWordOrd[pi] ?? 0
                let prevRaw = wo > 0 ? rawPieces[wordIdxs[wo - 1]].raw : ""
                let nextRaw = wo + 1 < wordIdxs.count ? rawPieces[wordIdxs[wo + 1]].raw : ""
                let rm = helper.store.registerMarkers[SvGrammarRules.foldSvAscii(piece.raw)]
                if let rm {
                    regFlags.append(
                        UniversalRegisterFlag(
                            surface: piece.raw, variety: rm.variety, localForm: rm.localForm,
                            stdEquiv: rm.stdEquiv, note: rm.note
                        )
                    )
                }
                let prim = analyzeWord(piece.raw, prevRaw: prevRaw, nextRaw: nextRaw, depth: 0)
                tokens.append(
                    UniversalToken(
                        kind: "word", raw: piece.raw, startUtf16: piece.startUtf16, endUtf16: piece.endUtf16,
                        resolved: prim != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
                    )
                )
            }
        }

        let wToks = tokens.filter { $0.kind == "word" }
        let joined = wToks.map { SvGrammarRules.foldSvAscii($0.raw) }.joined(separator: " ")
        let phrases = helper.matchPhrases(tokJoined: joined)
        let constructions = SvGrammarRules.detectConstructions(wToks)
        let regStatus = !regFlags.isEmpty ? "chat_slang_detected" : "standard"
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func looksLikeInfVerb(_ nextRaw: String) -> Bool {
        let nn = SvGrammarRules.foldSv(nextRaw)
        guard !nn.isEmpty else { return false }
        if Self.commonInfVerbs.contains(nn) { return true }
        return svInfl(nn).contains { $0.pos == "verb" && $0.features.contains("NFIN") }
    }

    private func enrichCards(_ base: [UniversalCard], norm: String, pos: String) -> [UniversalCard] {
        var out = base
        var seen = Set(out.map(\.cardId))
        func push(_ cid: String, front: Bool = false) {
            guard let card = helper.store.cards[cid], seen.insert(cid).inserted else { return }
            if front { out.insert(card, at: 0) } else { out.append(card) }
        }
        if SvGrammarRules.modalParticlesSv.contains(norm) && (pos == "part" || pos == "adv") {
            push("sv:part:modal", front: true)
        } else if norm == "inte" || pos == "part_neg" {
            push("sv:neg:biff", front: true)
        } else if SvGrammarRules.deponentVerbsSv.contains(norm) {
            push("sv:voice:PASS", front: true)
        }
        if !out.isEmpty { return out }
        switch pos {
        case "det": push("sv:det:double_def")
        case "pron": push("sv:pron:core")
        case "prep": push("sv:prep:core")
        case "conj_sub": push("sv:conj:sub")
        case "conj": push("sv:conj:coord")
        case "adj": push("sv:pos:adj")
        case "adv", "part", "intj": push((norm == "att" && pos == "part") ? "sv:form:NFIN" : "sv:pos:adv")
        case "propn", "num": push("sv:pos:propn_num")
        case "aux": push("sv:aux:core")
        case "verb": push(norm.hasSuffix("a") ? "sv:form:NFIN" : "sv:tense:PRS")
        default: push("sv:noun:indef")
        }
        return out
    }

    private func decomposeDefMorphemes(
        _ raw: String, lem: String, short: String, fDict: [String: String]
    ) -> [MorphemePiece] {
        let low = SvGrammarRules.foldSv(raw)
        let ln = SvGrammarRules.foldSv(lem)
        let hasGen = fDict["case"] == "gen" && low.hasSuffix("s")
        let work = hasGen ? String(raw.dropLast(1)) : raw
        let wlow = hasGen ? String(low.dropLast(1)) : low
        var morphs: [MorphemePiece] = []
        if fDict["def"] == "def" && wlow.count > ln.count && wlow.hasPrefix(ln) {
            let cut = min(ln.count, work.count)
            morphs.append(MorphemePiece(form: String(work.prefix(cut)), gloss: short, role: "noun"))
            morphs.append(
                MorphemePiece(
                    form: String(work.dropFirst(cut)), gloss: fDict["num"] == "pl" ? "the (pl.)" : "the", role: "suffix"
                ))
        } else if fDict["def"] == "def" {
            for ds in ["erna", "orna", "arna", "na", "en", "et"] where wlow.hasSuffix(ds) && wlow.count - ds.count >= 2
            {
                morphs.append(MorphemePiece(form: String(work.dropLast(ds.count)), gloss: short, role: "noun"))
                morphs.append(MorphemePiece(form: String(work.suffix(ds.count)), gloss: "the", role: "suffix"))
                break
            }
        }
        if morphs.isEmpty { morphs.append(MorphemePiece(form: work, gloss: short, role: "noun")) }
        if hasGen { morphs.append(MorphemePiece(form: "s", gloss: "’s (gen.)", role: "suffix")) }
        return morphs
    }

    private func splitCompound(_ norm: String) -> (pieces: [(String, GrammarLexRow)], tailSuf: String)? {
        guard (7...34).contains(norm.count) else { return nil }
        var candidates = [(norm, "")]
        for ds in ["ens", "ets", "arnas", "ernas", "ornas", "en", "et", "na", "s"]
        where norm.hasSuffix(ds) && norm.count - ds.count >= 6 {
            candidates.append((String(norm.dropLast(ds.count)), ds))
        }
        for (core, tailSuf) in candidates {
            if let pieces = runCompoundDp(core) { return (pieces, tailSuf) }
        }
        return nil
    }

    private func runCompoundDp(_ core: String) -> [(String, GrammarLexRow)]? {
        let chars = Array(core)
        let m = chars.count
        var scores = [Double](repeating: -1e9, count: m + 1)
        var prevIdx = [Int](repeating: -1, count: m + 1)
        var pieceSub = [String?](repeating: nil, count: m + 1)
        var pieceRow = [GrammarLexRow?](repeating: nil, count: m + 1)
        scores[0] = 0.0
        let contentPos: Set<String> = ["noun", "adj", "verb"]
        let linkChars: Set<Character> = ["s", "e", "u"]
        for i in 0..<m {
            if scores[i] <= -1e8 { continue }
            for len in stride(from: min(16, m - i), through: 3, by: -1) {
                let sub = String(chars[i..<(i + len)])
                guard let top = svLex(sub).first(where: { contentPos.contains($0.pos) && $0.freqRank < 85_000 }) else {
                    continue
                }
                if i + len == m && top.pos != "noun" { continue }
                let sc = Double(len * len) * 1.4 + (top.pos == "noun" ? 1.8 : 0.0)
                if scores[i] + sc > scores[i + len] {
                    scores[i + len] = scores[i] + sc
                    prevIdx[i + len] = i
                    pieceSub[i + len] = sub
                    pieceRow[i + len] = top
                }
                let end = i + len + 1
                if end < m - 2 && linkChars.contains(chars[i + len]) && scores[i] + sc - 0.5 > scores[end] {
                    scores[end] = scores[i] + sc - 0.5
                    prevIdx[end] = i
                    pieceSub[end] = sub
                    pieceRow[end] = top
                }
            }
        }
        if scores[m] <= -1e8 { return nil }
        var out: [(String, GrammarLexRow)] = []
        var cur = m
        while cur > 0 {
            let prev = prevIdx[cur]
            guard prev >= 0, let sub = pieceSub[cur], let row = pieceRow[cur] else { return nil }
            out.append((sub, row))
            cur = prev
        }
        guard (2...4).contains(out.count) else { return nil }
        out.reverse()
        return out
    }

    private func analyzeWord(_ raw: String, prevRaw: String, nextRaw: String, depth: Int) -> UniversalEntry? {
        let norm = SvGrammarRules.foldSv(raw)
        let prevN = SvGrammarRules.foldSv(prevRaw)
        let nextN = SvGrammarRules.foldSv(nextRaw)
        if let e = analyzeContextFunc(raw, norm: norm, prevN: prevN, nextRaw: nextRaw, nextN: nextN) { return e }
        if let e = analyzeAuxOrClosed(raw, norm: norm) { return e }
        if norm == "går" && prevN != "i" {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: "gå", pos: "verb", shortGloss: "go / goes / works",
                    senses: ["present tense of gå (‘go / walk / work out’)"], cards: helper.cards("sv:tense:PRS"),
                    subpos: "pres", morphemes: [MorphemePiece(form: raw, gloss: "goes", role: "verb")],
                    features: ["tense": "pres"]
                )
            )
        }
        if let e = analyzeLexOrInfl(raw, norm: norm, prevN: prevN, nextN: nextN) { return e }
        if let e = tryCompound(raw, norm: norm) { return e }
        if let e = trySuffixOrProper(raw, norm: norm, depth: depth) { return e }
        return nil
    }

    private func analyzeContextFunc(
        _ raw: String, norm: String, prevN: String, nextRaw: String, nextN: String
    ) -> UniversalEntry? {
        switch norm {
        case "att": return analyzeAtt(raw, prevN: prevN, nextRaw: nextRaw)
        case "om": return analyzeOm(raw, nextN: nextN)
        case "den", "det", "de": return analyzeDenDetDe(raw, norm: norm, nextN: nextN)
        default: return nil
        }
    }

    private func analyzeAtt(_ raw: String, prevN: String, nextRaw: String) -> UniversalEntry {
        let isInf = looksLikeInfVerb(nextRaw) || Self.attInfPrevs.contains(prevN)
        let ap = isInf ? "part" : "conj_sub"
        let unote = helper.firstUsageNote(svLex("att"))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "att", pos: ap, shortGloss: isInf ? "to (inf.)" : "that",
                senses: [
                    isInf
                        ? "infinitive marker (‘to’ before base verb)"
                        : "subordinating conjunction (‘that’, triggers BIFF word order)"
                ],
                cards: helper.cards(isInf ? "sv:form:NFIN" : "sv:conj:sub"),
                reading: isInf ? "/ɔ/" : "/atː/", subpos: isInf ? "inf_marker" : "bisats",
                morphemes: [MorphemePiece(form: raw, gloss: isInf ? "to" : "that", role: ap)],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, extraConcepts: isInf ? [] : ["sv:v2_and_biff_inte"]
                )
            )
        )
    }

    private func analyzeOm(_ raw: String, nextN: String) -> UniversalEntry {
        let nextIsSubj = Self.omSubjProns.contains(nextN)
        let op = nextIsSubj ? "conj_sub" : "prep"
        let unote = helper.firstUsageNote(svLex("om"))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: "om", pos: op, shortGloss: nextIsSubj ? "if / whether" : "about / in [time]",
                senses: [
                    nextIsSubj
                        ? "conditional/interrogative subordinator (‘if / whether’)"
                        : "preposition (‘about / around / in [future delay]’)"
                ],
                cards: enrichCards([], norm: "om", pos: op), subpos: nextIsSubj ? "bisats" : "",
                morphemes: [MorphemePiece(form: raw, gloss: nextIsSubj ? "if" : "about/in", role: op)],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, extraConcepts: nextIsSubj ? ["sv:v2_and_biff_inte"] : []
                )
            )
        )
    }

    private func analyzeDenDetDe(_ raw: String, norm: String, nextN: String) -> UniversalEntry {
        let nextIsNom =
            svLex(nextN).contains { $0.pos == "adj" || $0.pos == "noun" }
            || svInfl(nextN).contains { $0.pos == "adj" || $0.pos == "noun" }
        let dp = nextIsNom ? "det" : "pron"
        let gTag = norm == "det" ? "n" : (norm == "de" ? "pl" : "c")
        let gl = nextIsNom ? "the" : (norm == "det" ? "it (ett)" : (norm == "de" ? "they" : "it (en)"))
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: norm, pos: dp, shortGloss: gl,
                senses: [
                    nextIsNom
                        ? "front definite article (triggers double definiteness with adjective + suffixed noun!)"
                        : "3rd-person pronoun (\(gl))"
                ],
                cards: helper.cards(nextIsNom ? "sv:det:double_def" : "sv:pron:core"),
                reading: (norm == "de" && !nextIsNom) ? "/dɔm/" : "", subpos: gTag,
                morphemes: [MorphemePiece(form: raw, gloss: gl, role: dp)],
                features: (gTag == "c" || gTag == "n") ? ["gen": gTag] : ["num": "pl"],
                meta: V2NotesConcepts(
                    extraConcepts: nextIsNom ? ["sv:suffixed_definite", "sv:en_vs_ett"] : ["sv:en_vs_ett"]
                )
            )
        )
    }

    private func analyzeAuxOrClosed(_ raw: String, norm: String) -> UniversalEntry? {
        if let aux = SvGrammarRules.varaHaAuxSv[norm] {
            let tCid: String
            if aux.features["form"] == "sup" {
                tCid = "sv:form:SUP"
            } else if aux.features["form"] == "inf" {
                tCid = "sv:form:NFIN"
            } else if aux.features["tense"] == "past" {
                tCid = "sv:tense:PST"
            } else {
                tCid = "sv:tense:PRS"
            }
            let unote = helper.firstUsageNote(svLex(aux.lemma))
            let subVal = aux.features["tense"] ?? aux.features["form"] ?? aux.features["mood"] ?? ""
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: aux.lemma, pos: aux.pos, shortGloss: aux.gloss,
                    senses: ["\(aux.lemma) — \(aux.gloss)"], cards: helper.cards("sv:aux:core", tCid),
                    subpos: subVal, morphemes: [MorphemePiece(form: raw, gloss: aux.gloss, role: aux.pos)],
                    features: aux.features,
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote, conceptPos: "verb",
                        extraConcepts: aux.features["form"] == "sup" ? ["sv:supine_vs_participle"] : []
                    )
                )
            )
        }
        if let cl = SvGrammarRules.closedExactSv[norm] {
            let lemNote = helper.firstUsageNote(svLex(cl.lemma))
            let unote = lemNote.isEmpty ? helper.firstUsageNote(svLex(norm)) : lemNote
            let extraC: [String]
            if cl.subpos == "modal" {
                extraC = ["sv:modal_particles"]
            } else if norm == "inte" {
                extraC = ["sv:v2_and_biff_inte"]
            } else if ["c", "n", "refl c", "refl n"].contains(cl.subpos) {
                extraC = ["sv:en_vs_ett"]
            } else {
                extraC = []
            }
            let subTokens = cl.subpos.split(separator: " ")
            let feats: [String: String] =
                subTokens.contains("c") ? ["gen": "c"] : (subTokens.contains("n") ? ["gen": "n"] : [:])
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: cl.lemma, pos: cl.pos, shortGloss: cl.gloss,
                    senses: ["\(cl.gloss) (\(cl.lemma))"], cards: enrichCards([], norm: norm, pos: cl.pos),
                    subpos: cl.subpos, morphemes: [MorphemePiece(form: raw, gloss: cl.gloss, role: cl.pos)],
                    features: feats, meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: extraC)
                )
            )
        }
        return nil
    }

    private func analyzeLexOrInfl(_ raw: String, norm: String, prevN: String, nextN: String) -> UniversalEntry? {
        let afterHar = prevN == "har" || prevN == "hade" || prevN == "ha"
        let afterInfTrig = Self.infTrigs.contains(prevN)
        let afterDet = Self.detPrevs.contains(prevN)
        let beforeNeutNoun =
            prevN == "ett" || (!nextN.isEmpty && svLex(nextN).contains { $0.pos == "noun" && $0.subpos == "n" })
        let bestLex = pickBestSvLex(norm: norm, afterInfTrig: afterInfTrig, afterDet: afterDet)
        let bestInfl = pickBestSvInfl(
            norm: norm, afterHar: afterHar, afterInfTrig: afterInfTrig, afterDet: afterDet,
            beforeNeutNoun: beforeNeutNoun)
        if let bi = bestInfl,
            shouldUseSvInfl(
                norm: norm, bestLex: bestLex, bestInfl: bi, afterHar: afterHar,
                afterInfTrig: afterInfTrig, afterDet: afterDet, beforeNeutNoun: beforeNeutNoun)
        {
            return buildInflEntry(raw, norm: norm, row: bi)
        }
        if let bl = bestLex {
            return buildLexEntry(raw, norm: norm, row: bl, bestInfl: bestInfl)
        }
        return nil
    }

    private func pickBestSvLex(norm: String, afterInfTrig: Bool, afterDet: Bool) -> GrammarLexRow? {
        svLex(norm).min { a, b in
            let ka = (afterInfTrig && a.pos == "verb") ? 0 : ((afterDet && (a.pos == "noun" || a.pos == "adj")) ? 0 : 1)
            let kb = (afterInfTrig && b.pos == "verb") ? 0 : ((afterDet && (b.pos == "noun" || b.pos == "adj")) ? 0 : 1)
            return ka != kb ? ka < kb : a.freqRank < b.freqRank
        }
    }

    private func pickBestSvInfl(
        norm: String, afterHar: Bool, afterInfTrig: Bool, afterDet: Bool, beforeNeutNoun: Bool
    ) -> GrammarInflRow? {
        func key(_ r: GrammarInflRow) -> [Int] {
            [
                (afterHar && r.features.contains("V.CVB")) ? 0 : 1,
                (afterInfTrig && r.pos == "verb" && r.features.contains("NFIN")) ? 0 : 1,
                (beforeNeutNoun && r.pos == "adj" && r.features.contains("NEUT")) ? 0 : 1,
                (afterDet && (r.pos == "noun" || r.pos == "adj")) ? 0 : 1,
                (r.features.contains("DEF") && r.pos == "noun") ? 0 : 1,
                (r.pos == "verb" && !afterDet) ? 0 : 1,
                !r.features.contains("IMP") ? 0 : 1
            ]
        }
        return svInfl(norm).min { key($0).lexicographicallyPrecedes(key($1)) }
    }

    private func shouldUseSvInfl(
        norm: String, bestLex: GrammarLexRow?, bestInfl: GrammarInflRow,
        afterHar: Bool, afterInfTrig: Bool, afterDet: Bool, beforeNeutNoun: Bool
    ) -> Bool {
        let diffLemma = SvGrammarRules.foldSv(bestInfl.lemma) != norm
        if bestInfl.pos == "noun" && diffLemma
            && (bestInfl.features.contains("DEF") || bestInfl.features.contains("PL")
                || bestInfl.features.contains("GEN"))
        {
            return true
        }
        if beforeNeutNoun && bestInfl.pos == "adj" && diffLemma { return true }
        if (afterHar && bestInfl.features.contains("V.CVB")) || (afterInfTrig && bestInfl.pos == "verb") { return true }
        guard let bl = bestLex else { return true }
        if bestInfl.pos == "verb" && !afterDet && !Self.nonVerbOverridePos.contains(bl.pos) { return true }
        return bestInfl.pos == "adj" && diffLemma && !["adv", "prep", "conj"].contains(bl.pos)
    }

    private func buildInflEntry(_ raw: String, norm: String, row: GrammarInflRow) -> UniversalEntry {
        let lemLex = svLex(SvGrammarRules.foldSv(row.lemma))
        let base = lemLex.first(where: { $0.pos == row.pos || $0.pos == "propn" }) ?? lemLex.first
        let pos = (base?.pos == "propn" || row.lemma.first?.isUppercase == true) ? "propn" : row.pos
        let short = base?.shortGloss ?? row.lemma
        let unote = base?.usageNotes ?? ""
        let fr = SvGrammarRules.humanSvFeats(row.features, norm: norm)
        var fDict = fr.features
        if pos == "noun", let b = base, (b.subpos == "c" || b.subpos == "n"), fDict["gen"] == nil {
            fDict["gen"] = b.subpos
        }
        let morphs =
            (pos == "noun" && (fDict["def"] == "def" || fDict["case"] == "gen"))
            ? decomposeDefMorphemes(raw, lem: row.lemma, short: short, fDict: fDict)
            : [MorphemePiece(form: raw, gloss: fr.label.isEmpty ? short : "\(short) (\(fr.label))", role: pos)]
        let reading = (base != nil && row.surf.lowercased() == base!.surf.lowercased()) ? base!.reading : ""
        let senses = base.map { Array($0.senses.components(separatedBy: " | ").prefix(3)) } ?? [row.lemma]
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: pos, shortGloss: short, senses: senses,
                cards: enrichCards(helper.cardsForIds(fr.cardIds), norm: norm, pos: pos),
                reading: reading, subpos: fr.label, morphemes: morphs, features: fDict,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote.isEmpty ? (base?.etymo ?? "") : unote,
                    extraConcepts: svInflExtraConcepts(fDict)
                )
            )
        )
    }

    private func svInflExtraConcepts(_ fDict: [String: String]) -> [String] {
        var extraC: [String] = []
        if fDict["def"] == "def" {
            extraC.append("sv:suffixed_definite")
        } else if fDict["form"] == "sup" || fDict["form"] == "ptcp" {
            extraC.append("sv:supine_vs_participle")
        } else if fDict["voice"] != nil {
            extraC.append("sv:s_passive_and_deponents")
        }
        if fDict["gen"] == "c" || fDict["gen"] == "n" { extraC.append("sv:en_vs_ett") }
        return extraC
    }

    private func buildLexEntry(
        _ raw: String, norm: String, row: GrammarLexRow, bestInfl: GrammarInflRow?
    ) -> UniversalEntry {
        let isGendered = row.subpos == "c" || row.subpos == "n"
        var fDict: [String: String] =
            isGendered ? ["gen": row.subpos, "article": row.subpos == "n" ? "ett" : "en"] : [:]
        var cards: [UniversalCard] = []
        var fLbl = isGendered ? "\(row.subpos == "n" ? "ett" : "en")-ord" : row.subpos
        if row.pos == "verb", let bi = bestInfl, bi.pos == "verb" {
            let fr = SvGrammarRules.humanSvFeats(bi.features, norm: norm)
            fDict = fr.features
            cards = helper.cardsForIds(fr.cardIds)
            fLbl = fr.label
        }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: row.lemma, pos: row.pos, shortGloss: row.shortGloss,
                senses: V2GrammarPackHelper.splitSenses(row.senses),
                cards: enrichCards(cards, norm: norm, pos: row.pos), reading: row.reading, subpos: fLbl,
                morphemes: [MorphemePiece(form: raw, gloss: row.shortGloss, role: row.pos)], features: fDict,
                meta: V2NotesConcepts(
                    usageNotes: row.usageNotes, extraNote: row.preferredNote,
                    extraConcepts: (row.pos == "noun" && isGendered) ? ["sv:en_vs_ett"] : []
                )
            )
        )
    }

    private func tryCompound(_ raw: String, norm: String) -> UniversalEntry? {
        guard let (pieces, tailSuf) = splitCompound(norm), let firstPiece = pieces.first, let lastPiece = pieces.last
        else { return nil }
        let head = lastPiece.1
        let hGen = (head.subpos == "c" || head.subpos == "n") ? head.subpos : "c"
        let art = hGen == "n" ? "ett" : "en"
        var morphs = pieces.map { MorphemePiece(form: $0.0, gloss: $0.1.shortGloss, role: $0.1.pos) }
        var cids = ["sv:pos:compound"]
        var fd: [String: String] = ["compound": "yes", "gen": hGen]
        let defTails: Set<String> = ["en", "et", "na", "ens", "ets", "arnas", "ernas", "ornas"]
        if defTails.contains(tailSuf) {
            fd["def"] = "def"
            cids.insert("sv:noun:def", at: 0)
            let defForm = (tailSuf.hasSuffix("s") && tailSuf.count > 1) ? String(tailSuf.dropLast(1)) : tailSuf
            morphs.append(MorphemePiece(form: defForm, gloss: "the", role: "suffix"))
        }
        if tailSuf.hasSuffix("s") {
            fd["case"] = "gen"
            cids.append("sv:noun:gen")
            morphs.append(MorphemePiece(form: "s", gloss: "’s (gen.)", role: "suffix"))
        }
        let lemC = tailSuf.isEmpty ? norm : String(norm.dropLast(tailSuf.count))
        var extraC = ["sv:compound_nouns", "sv:en_vs_ett"]
        if fd["def"] == "def" { extraC.append("sv:suffixed_definite") }
        return helper.buildEntry(
            V2EntrySpec(
                surface: raw, lemma: lemC, pos: "noun",
                shortGloss: String("\(firstPiece.1.shortGloss) \(head.shortGloss)".prefix(18)),
                senses: pieces.map { "\($0.0): \($0.1.shortGloss)" },
                cards: helper.cardsForIds(cids),
                subpos: "compound (\(art))\(tailSuf.isEmpty ? "" : " + -\(tailSuf)")",
                morphemes: morphs, features: fd,
                meta: V2NotesConcepts(
                    extraNote:
                        "Swedish compound: \(pieces.map(\.0).joined(separator: " + ")) (\(art)-word from head \(head.lemma)).",
                    extraConcepts: extraC
                )
            )
        )
    }

    private func trySuffixOrProper(_ raw: String, norm: String, depth: Int) -> UniversalEntry? {
        if depth < 2, let dashIdx = norm.firstIndex(of: "-") {
            let headNum = String(norm[..<dashIdx])
            if V2GrammarPackHelper.isAsciiDigits(headNum), let rawDash = raw.firstIndex(of: "-") {
                let rhsRaw = String(raw[raw.index(after: rawDash)...])
                if let rhsHit = analyzeWord(rhsRaw, prevRaw: "", nextRaw: "", depth: depth + 1) {
                    return rhsHit.replacing(surface: raw, lemma: "\(String(raw[..<rawDash]))-\(rhsHit.lemma)")
                }
            }
        }
        for rule in SvGrammarRules.suffixFallbacksSv {
            guard norm.hasSuffix(rule.suffix), norm.count - rule.suffix.count >= 3 else { continue }
            let st = String(norm.dropLast(rule.suffix.count))
            let adds = rule.suffix == "orna" ? ["", "a"] : [""]
            for add in adds {
                guard let b = svLex(st + add).first(where: { rule.wantPos.contains($0.pos) }) else { continue }
                let sufGloss = rule.features["def"] != nil ? "the" : (rule.features["case"] != nil ? "’s" : "agr.")
                return helper.buildEntry(
                    V2EntrySpec(
                        surface: raw, lemma: b.lemma, pos: b.pos, shortGloss: b.shortGloss,
                        senses: V2GrammarPackHelper.splitSenses(b.senses), cards: helper.cards(rule.cardId),
                        subpos: "-\(rule.suffix)",
                        morphemes: [
                            MorphemePiece(
                                form: String(raw.dropLast(rule.suffix.count)), gloss: b.shortGloss, role: b.pos),
                            MorphemePiece(form: rule.suffix, gloss: sufGloss, role: "suffix")
                        ],
                        features: rule.features,
                        meta: V2NotesConcepts(
                            extraNote: "Inflected Swedish form (-\(rule.suffix)) of \(b.lemma).",
                            extraConcepts: rule.features["def"] != nil ? ["sv:suffixed_definite"] : []
                        )
                    )
                )
            }
        }
        if raw.first?.isUppercase == true {
            let isGen = raw.hasSuffix("s") && raw.count >= 4 && !raw.hasSuffix("ss")
            let baseName = isGen ? String(raw.dropLast(1)) : raw
            let cids = isGen ? ["sv:pos:propn_num", "sv:noun:gen"] : ["sv:pos:propn_num"]
            let gl = String(raw.prefix(18))
            let morphs =
                isGen
                ? [
                    MorphemePiece(form: baseName, gloss: baseName, role: "propn"),
                    MorphemePiece(form: "s", gloss: "’s", role: "suffix")
                ]
                : [MorphemePiece(form: raw, gloss: gl, role: "propn")]
            return helper.buildEntry(
                V2EntrySpec(
                    surface: raw, lemma: baseName, pos: "propn", shortGloss: gl,
                    senses: ["proper name (\(baseName))\(isGen ? " + possessive -s" : "")"],
                    cards: helper.cardsForIds(cids), subpos: isGen ? "gen" : "name", morphemes: morphs,
                    features: isGen ? ["case": "gen"] : [:]
                )
            )
        }
        return nil
    }
}
