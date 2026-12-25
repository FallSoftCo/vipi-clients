import Foundation

/// Offline Thai (`th`, unspaced abugida Viterbi segmenter + RTGS romanizer) grammar & concept-graph
/// analyzer backed by `vipi-grammar-db-2`.
final class ThGrammarAnalyzer: V2GrammarAnalyzing {
    private static let wordOrAscii: Set<String> = ["word", "ascii"]
    private static let clFollowWords: Set<String> = ["นี้", "นั้น", "โน้น", "หนึ่ง", "ไหน"]
    private static let demWords: Set<String> = ["นี้", "นั้น", "โน้น"]
    private static let alwaysClassifiers: Set<String> = ["เล่ม", "อัน", "คัน", "แห่ง"]
    private static let derivSkipWords: Set<String> = ["การบ้าน", "การเมือง", "ความจริง"]
    private static let politeParticles: Set<String> = ["ครับ", "ค่ะ", "คะ", "นะครับ", "นะคะ"]
    private static let politeStatusWords: Set<String> = ["ครับ", "ค่ะ", "คะ", "นะครับ", "นะคะ", "กรุณา"]
    private static let preAspectMarkers: Set<String> = ["กำลัง", "จะ", "เคย", "เพิ่ง"]
    private static let mainVerbDirPrev: Set<String> = [
        "ฉัน", "ผม", "คุณ", "เรา", "เขา", "จะ", "อยาก", "ต้อง", "เคย", "ไม่ได้", "ไม่", "กำลัง", "ก็"
    ]
    private static let nominalizerPrefixes: [(pref: String, rtgs: String, gloss: String)] = [
        ("การ", "kan", "nominalizer (-ing/-tion)"),
        ("ความ", "khwam", "abstract (-ness)")
    ]
    private static let fallbackCards: [String: String] = [
        "part": "th:sfp:na_cha_loei",
        "aux": "th:modal:dai_tong",
        "classifier": "th:cl:core",
        "pron": "th:pron:register",
        "det": "th:syntax:thi_khong",
        "prep": "th:prep:core",
        "conj": "th:conj:ko_lae",
        "conj_sub": "th:conj:ko_lae",
        "adj": "th:pos:adj",
        "adv": "th:pos:adv_num",
        "num": "th:pos:adv_num",
        "intj": "th:sfp:na_cha_loei",
        "verb": "th:pos:verb",
        "propn": "th:pos:noun",
        "noun": "th:pos:noun"
    ]

    let helper: V2GrammarPackHelper
    private let wordRanks: [String: Int]
    private let maxWordLen: Int
    private let sortedPhrases: [GrammarPhraseRule]

    init(store: GrammarV2PackStore) {
        let packHelper = V2GrammarPackHelper(store: store, isRtl: false)
        self.helper = packHelper
        var ranks = packHelper.loadSurfMinFreqRanks()
        for w in ThGrammarRules.closedTh.keys where ranks[w] == nil { ranks[w] = 40 }
        for w in ThGrammarRules.classifiersTh.keys where ranks[w] == nil { ranks[w] = 120 }
        self.wordRanks = ranks
        let longest = ranks.keys.map { $0.unicodeScalars.count }.max() ?? 16
        self.maxWordLen = min(longest, 24)
        self.sortedPhrases = store.phrases.sorted {
            $0.patternNorm.unicodeScalars.count > $1.patternNorm.unicodeScalars.count
        }
    }

    func explain(_ text: String) -> UniversalMessage {
        let rawItems = tokenizeThai(text)
        let wordIdxs = rawItems.indices.filter { Self.wordOrAscii.contains(rawItems[$0].kind) }
        var prevMap: [Int: String] = [:]
        var nextMap: [Int: String] = [:]
        for (k, wi) in wordIdxs.enumerated() {
            if k > 0 { prevMap[wi] = rawItems[wordIdxs[k - 1]].raw }
            if k + 1 < wordIdxs.count { nextMap[wi] = rawItems[wordIdxs[k + 1]].raw }
        }

        var tokens: [UniversalToken] = []
        tokens.reserveCapacity(rawItems.count)
        var regFlags: [UniversalRegisterFlag] = []
        var lastReading = ""
        for (idx, item) in rawItems.enumerated() {
            lastReading = processRawItem(
                item, prevW: prevMap[idx] ?? "", nextW: nextMap[idx] ?? "",
                lastReading: lastReading, tokens: &tokens, regFlags: &regFlags
            )
        }

        let compactScalars = Array(ThGrammarRules.foldTh(text).unicodeScalars)
        let phrases: [UniversalPhrase] = sortedPhrases.compactMap { rule in
            let patScalars = Array(rule.patternNorm.unicodeScalars)
            guard ThGrammarRules.scalarContains(compactScalars, patScalars) else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId, displayForm: rule.displayForm,
                meaning: rule.meaning, explanation: rule.explanation
            )
        }

        let wToks = tokens.filter { $0.kind == "word" }
        let surfs = wToks.map(\.raw)
        let poses = wToks.map { $0.primary?.pos ?? "" }
        let constructions = detectConstructions(surfs: surfs, poses: poses)
        let hasPolite = surfs.contains { Self.politeStatusWords.contains($0) }
        let regStatus: String
        if !regFlags.isEmpty {
            regStatus = "chat_slang_detected"
        } else if hasPolite {
            regStatus = "polite"
        } else {
            regStatus = "standard"
        }
        return helper.assembleMessage(
            input: text, registerStatus: regStatus, registerFlags: regFlags,
            phrases: phrases, constructions: constructions, tokens: tokens
        )
    }

    private func tokenizeThai(_ text: String) -> [V2RawPiece] {
        helper.scanStandardChunks(text, chunkRegex: ThGrammarRules.chunkRegex) { v, st, en in
            if GrammarTextHelpers.matchesEntire(v, regex: ThGrammarRules.punctRegex) {
                return [V2RawPiece(kind: "punct", raw: v, startUtf16: st, endUtf16: en)]
            }
            if v == "ๆ" || v == "ฯลฯ" {
                return [V2RawPiece(kind: "word", raw: v, startUtf16: st, endUtf16: en)]
            }
            if let first = v.unicodeScalars.first {
                if first.value >= 0x0E01 && first.value <= 0x0E4E {
                    let segs = segmentThaiChunk(v)
                    var out: [V2RawPiece] = []
                    out.reserveCapacity(segs.count)
                    var cur = st
                    for seg in segs {
                        let endCur = cur + seg.utf16.count
                        out.append(V2RawPiece(kind: "word", raw: seg, startUtf16: cur, endUtf16: endCur))
                        cur = endCur
                    }
                    return out
                }
                if first.properties.isAlphabetic || first.properties.numericType != nil {
                    return [V2RawPiece(kind: "ascii", raw: v, startUtf16: st, endUtf16: en)]
                }
            }
            return [V2RawPiece(kind: "other", raw: v, startUtf16: st, endUtf16: en)]
        }
    }

    private func wordScore(_ sub: String, scalarLen: Int, rank: Int) -> Double {
        var score = (Double(scalarLen) * 3.15) - log10(Double(max(rank, 1) + 8)) * 1.45 - 2.35
        if ThGrammarRules.closedTh[sub] != nil || ThGrammarRules.classifiersTh[sub] != nil {
            score += 1.45
        }
        if scalarLen == 1 && rank > 3000 { score -= 3.5 }
        return score
    }

    private func segmentThaiChunk(_ chunk: String) -> [String] {
        let scalars = Array(chunk.unicodeScalars)
        let n = scalars.count
        guard n > 0 else { return [] }
        if n <= 4 && ThGrammarRules.closedTh[chunk] != nil && wordRanks[chunk] != nil {
            return [chunk]
        }

        let valid = ThGrammarRules.tccBoundaries(scalars)
        var dpScore = [Double](repeating: -1e18, count: n + 1)
        var dpPrev = [Int](repeating: -1, count: n + 1)
        var dpKnown = [Bool](repeating: false, count: n + 1)
        dpScore[0] = 0.0

        for i in 0..<n {
            if !valid[i] || dpScore[i] <= -1e17 { continue }
            let baseS = dpScore[i]
            let lim = min(n, i + maxWordLen)
            for j in (i + 1)...lim {
                if !valid[j] { continue }
                let sub = String(String.UnicodeScalarView(scalars[i..<j]))
                guard let rk = wordRanks[sub] else { continue }
                let sc = baseS + wordScore(sub, scalarLen: j - i, rank: rk)
                if sc > dpScore[j] {
                    dpScore[j] = sc
                    dpPrev[j] = i
                    dpKnown[j] = true
                }
            }
            var nxt = i + 1
            while nxt < n && !valid[nxt] { nxt += 1 }
            let unkSc = baseS - 6.5 - (0.3 * Double(nxt - i))
            if unkSc > dpScore[nxt] {
                dpScore[nxt] = unkSc
                dpPrev[nxt] = i
                dpKnown[nxt] = false
            }
        }
        return backtrackSegments(scalars, dpPrev: dpPrev, dpKnown: dpKnown)
    }

    private func backtrackSegments(_ scalars: [UnicodeScalar], dpPrev: [Int], dpKnown: [Bool]) -> [String] {
        var rawSegs: [(seg: String, known: Bool)] = []
        var cur = scalars.count
        while cur > 0 {
            let prv = max(dpPrev[cur], 0)
            rawSegs.append((String(String.UnicodeScalarView(scalars[prv..<cur])), dpKnown[cur]))
            cur = prv
        }
        rawSegs.reverse()
        var merged: [String] = []
        var buf = ""
        for item in rawSegs {
            if item.known {
                if !buf.isEmpty {
                    merged.append(buf)
                    buf = ""
                }
                merged.append(item.seg)
            } else {
                buf += item.seg
            }
        }
        if !buf.isEmpty { merged.append(buf) }
        return merged
    }

    private func processRawItem(
        _ item: V2RawPiece, prevW: String, nextW: String, lastReading: String,
        tokens: inout [UniversalToken], regFlags: inout [UniversalRegisterFlag]
    ) -> String {
        if item.kind == "ascii" {
            return processAsciiItem(item, lastReading: lastReading, tokens: &tokens, regFlags: &regFlags)
        }
        if item.kind != "word" {
            tokens.append(
                UniversalToken(kind: item.kind, raw: item.raw, startUtf16: item.startUtf16, endUtf16: item.endUtf16)
            )
            return lastReading
        }
        let rm = helper.store.registerMarkers[item.raw]
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: item.raw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
        }
        let prim = analyzeThaiWord(item.raw, prevW: prevW, nextW: nextW, prevReading: lastReading)
        tokens.append(
            UniversalToken(
                kind: "word", raw: item.raw, startUtf16: item.startUtf16, endUtf16: item.endUtf16,
                resolved: true, chatNotes: rm.map { [$0.note] } ?? [], primary: prim
            )
        )
        return prim.reading.isEmpty ? lastReading : prim.reading
    }

    private func processAsciiItem(
        _ item: V2RawPiece, lastReading: String,
        tokens: inout [UniversalToken], regFlags: inout [UniversalRegisterFlag]
    ) -> String {
        let valRaw = item.raw
        var lowScalars = Array(valRaw.lowercased().unicodeScalars)
        while lowScalars.last == "+" { lowScalars.removeLast() }
        let low = String(String.UnicodeScalarView(lowScalars))
        let isLaugh = low.contains("555") && lowScalars.allSatisfy { $0 == "5" }
        let rm = helper.store.registerMarkers[low] ?? (isLaugh ? helper.store.registerMarkers["555"] : nil)
        if let rm {
            regFlags.append(
                UniversalRegisterFlag(
                    surface: valRaw, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                )
            )
            let cards = cardsForTh(valRaw, pos: "intj", prevW: "", nextW: "")
            let rtgs = low.contains("555") ? String(repeating: "ha", count: min(lowScalars.count, 5)) : low
            let gloss = low.contains("555") ? "hahaha (Thai 5=ห้า)" : rm.stdEquiv
            let prim = helper.buildEntry(
                V2EntrySpec(
                    surface: valRaw, lemma: rm.stdEquiv, pos: "intj", shortGloss: gloss,
                    senses: [rm.note], cards: cards, reading: rtgs, subpos: "chat",
                    morphemes: [MorphemePiece(form: valRaw, gloss: rm.stdEquiv, role: "intj")],
                    features: ["register": "chat"],
                    meta: V2NotesConcepts(extraNote: rm.note, extraConcepts: ["core:register"])
                )
            )
            tokens.append(
                UniversalToken(
                    kind: "word", raw: valRaw, startUtf16: item.startUtf16, endUtf16: item.endUtf16,
                    resolved: true, chatNotes: [rm.note], primary: prim
                )
            )
            return rtgs
        }
        if ThGrammarRules.isThaiOrAsciiDigits(valRaw) {
            let cards = cardsForTh(valRaw, pos: "num", prevW: "", nextW: "")
            let prim = helper.buildEntry(
                V2EntrySpec(
                    surface: valRaw, lemma: valRaw, pos: "num", shortGloss: valRaw,
                    senses: ["number \(valRaw)"], cards: cards, reading: valRaw, subpos: "digit",
                    morphemes: [MorphemePiece(form: valRaw, gloss: valRaw, role: "num")]
                )
            )
            tokens.append(
                UniversalToken(
                    kind: "word", raw: valRaw, startUtf16: item.startUtf16, endUtf16: item.endUtf16,
                    resolved: true, primary: prim
                )
            )
            return valRaw
        }
        tokens.append(UniversalToken(kind: "other", raw: valRaw, startUtf16: item.startUtf16, endUtf16: item.endUtf16))
        return lastReading
    }

    private func cardsForTh(_ surf: String, pos: String, prevW: String, nextW: String) -> [UniversalCard] {
        var cids: [String] = []
        if let spec = ThGrammarRules.closedTh[surf] { cids.append(spec.cardId) }
        let isClCtx =
            ThGrammarRules.numeralsTh.contains(prevW)
            || Self.clFollowWords.contains(nextW)
            || ThGrammarRules.isThaiOrAsciiDigits(prevW)
        if ThGrammarRules.classifiersTh[surf] != nil && isClCtx { cids.insert("th:cl:core", at: 0) }
        let isDerivPref =
            V2GrammarPackHelper.scalarHasPrefix(surf, "การ")
            || V2GrammarPackHelper.scalarHasPrefix(surf, "ความ")
        if isDerivPref && surf.unicodeScalars.count >= 5 && !Self.derivSkipWords.contains(surf)
            && !cids.contains("th:deriv:kan_khwam")
        {
            cids.append("th:deriv:kan_khwam")
        }
        if cids.isEmpty { cids.append(Self.fallbackCards[pos] ?? "th:pos:noun") }
        return helper.cardsForIds(cids)
    }

    private func analyzeThaiWord(
        _ surf: String, prevW: String, nextW: String, prevReading: String
    ) -> UniversalEntry {
        if surf == "ๆ" { return buildYamokEntry(surf, prevW: prevW, prevReading: prevReading) }
        if let e = analyzeClassifierTh(surf, prevW: prevW, nextW: nextW) { return e }
        if let e = analyzeClosedTh(surf, prevW: prevW, nextW: nextW) { return e }
        if let e = analyzeLexiconTh(surf, prevW: prevW, nextW: nextW) { return e }
        if let e = analyzeNominalizedTh(surf, prevW: prevW, nextW: nextW) { return e }
        return analyzeDigitsOrOovTh(surf, prevW: prevW, nextW: nextW)
    }

    private func buildYamokEntry(_ surf: String, prevW: String, prevReading: String) -> UniversalEntry {
        let rd = prevReading.isEmpty ? "mai yamok" : prevReading
        let gl = prevW.isEmpty ? "repeat word (2×)" : "×2 (\(prevW))"
        return helper.buildEntry(
            V2EntrySpec(
                surface: surf, lemma: "ๆ", pos: "part",
                shortGloss: V2GrammarPackHelper.scalarPrefix(gl, 20),
                senses: ["ไม้ยมก (mai yamok): repeats preceding word ‘\(prevW)’ (\(prevW)\(prevW))"],
                cards: helper.cards("th:part:yamok"), reading: rd, subpos: "redup",
                morphemes: [MorphemePiece(form: "ๆ", gloss: "repeat ×2", role: "redup")],
                features: ["redup": "mai_yamok"],
                meta: V2NotesConcepts(
                    extraNote: "Pronounce ‘\(prevW)’ twice (\(rd) \(rd)).",
                    extraConcepts: ["th:passive_thuk_don_yamok"]
                )
            )
        )
    }

    private func analyzeClassifierTh(_ surf: String, prevW: String, nextW: String) -> UniversalEntry? {
        guard let spec = ThGrammarRules.classifiersTh[surf] else { return nil }
        let isClCtx =
            ThGrammarRules.numeralsTh.contains(prevW)
            || ThGrammarRules.isThaiOrAsciiDigits(prevW)
            || Self.clFollowWords.contains(nextW)
        guard isClCtx || Self.alwaysClassifiers.contains(surf) else { return nil }
        let unote = helper.firstUsageNote(helper.queryLexThai(surf))
        let cards = cardsForTh(surf, pos: "classifier", prevW: prevW, nextW: nextW)
        let firstPart = spec.desc.components(separatedBy: " / ").first ?? spec.desc
        let firstWord = spec.desc.split(separator: " ").first.map(String.init) ?? spec.desc
        return helper.buildEntry(
            V2EntrySpec(
                surface: surf, lemma: surf, pos: "classifier",
                shortGloss: V2GrammarPackHelper.scalarPrefix(firstPart, 20),
                senses: [spec.desc], cards: cards, reading: spec.rtgs, subpos: "ลักษณนาม",
                morphemes: [MorphemePiece(form: surf, gloss: firstWord, role: "classifier")],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: ["th:classifiers_postnominal", "th:unspaced_abugida_tones"]
                )
            )
        )
    }

    private func analyzeClosedTh(_ surf: String, prevW: String, nextW: String) -> UniversalEntry? {
        guard let spec = ThGrammarRules.closedTh[surf] else { return nil }
        var cpos = spec.pos
        var cgl = spec.gloss
        if (surf == "ไป" || surf == "มา") && (prevW.isEmpty || Self.mainVerbDirPrev.contains(prevW)) {
            cpos = "verb"
            cgl = surf == "ไป" ? "go" : "come"
        }
        let unote = helper.firstUsageNote(helper.queryLexThai(surf))
        let cards = cardsForTh(surf, pos: cpos, prevW: prevW, nextW: nextW)
        return helper.buildEntry(
            V2EntrySpec(
                surface: surf, lemma: surf, pos: cpos, shortGloss: cgl,
                senses: [cgl], cards: cards, reading: spec.rtgs, subpos: spec.subpos,
                morphemes: [MorphemePiece(form: surf, gloss: cgl, role: cpos)],
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: ["th:unspaced_abugida_tones"]
                )
            )
        )
    }

    private func analyzeLexiconTh(_ surf: String, prevW: String, nextW: String) -> UniversalEntry? {
        guard let top = helper.queryLexThai(surf).first else { return nil }
        let rtgs = top.reading.isEmpty ? ThGrammarRules.romanizeThRtgs(surf) : top.reading
        let short = top.shortGloss.isEmpty ? rtgs : top.shortGloss
        let pos = top.pos.isEmpty ? "noun" : top.pos
        var morphs = [MorphemePiece(form: surf, gloss: top.shortGloss, role: top.pos)]
        if surf.unicodeScalars.count >= 5 {
            let pref: String? =
                V2GrammarPackHelper.scalarHasPrefix(surf, "การ")
                ? "การ"
                : (V2GrammarPackHelper.scalarHasPrefix(surf, "ความ") ? "ความ" : nil)
            if let pref, let base = V2GrammarPackHelper.scalarStripPrefix(surf, pref, minStemScalars: 1),
                let bTop = helper.queryLexThai(base).first
            {
                morphs = [
                    MorphemePiece(
                        form: pref, gloss: pref == "การ" ? "action noun" : "abstract -ness", role: "prefix"
                    ),
                    MorphemePiece(form: base, gloss: bTop.shortGloss, role: bTop.pos)
                ]
            }
        }
        let cards = cardsForTh(surf, pos: top.pos, prevW: prevW, nextW: nextW)
        let sensesRaw = V2GrammarPackHelper.splitSenses(top.senses, limit: 3)
        let senses = sensesRaw.isEmpty ? [short] : sensesRaw
        return helper.buildEntry(
            V2EntrySpec(
                surface: surf, lemma: top.lemma.isEmpty ? surf : top.lemma, pos: pos,
                shortGloss: short, senses: senses, cards: cards, reading: rtgs, subpos: top.subpos,
                morphemes: morphs,
                meta: V2NotesConcepts(
                    usageNotes: top.usageNotes, extraNote: top.preferredNote,
                    conceptPos: top.pos, extraConcepts: ["th:unspaced_abugida_tones"]
                )
            )
        )
    }

    private func analyzeNominalizedTh(_ surf: String, prevW: String, nextW: String) -> UniversalEntry? {
        for item in Self.nominalizerPrefixes {
            guard let base = V2GrammarPackHelper.scalarStripPrefix(surf, item.pref, minStemScalars: 2),
                let b = helper.queryLexThai(base).first
            else { continue }
            let brtgs = b.reading.isEmpty ? ThGrammarRules.romanizeThRtgs(base) : b.reading
            let cards = cardsForTh(surf, pos: "noun", prevW: prevW, nextW: nextW)
            return helper.buildEntry(
                V2EntrySpec(
                    surface: surf, lemma: surf, pos: item.pref == "การ" ? "verb" : "noun",
                    shortGloss: V2GrammarPackHelper.scalarPrefix("\(b.shortGloss) (noun)", 20),
                    senses: ["nominalized form of \(base) (\(b.shortGloss))"],
                    cards: cards, reading: item.rtgs + brtgs, subpos: "nominalized",
                    morphemes: [
                        MorphemePiece(form: item.pref, gloss: item.gloss, role: "prefix"),
                        MorphemePiece(form: base, gloss: b.shortGloss, role: b.pos)
                    ],
                    features: ["deriv": item.pref],
                    meta: V2NotesConcepts(
                        extraNote: "\(item.pref) + \(base) (\(b.shortGloss)).",
                        conceptPos: "noun", extraConcepts: ["th:unspaced_abugida_tones"]
                    )
                )
            )
        }
        return nil
    }

    private func analyzeDigitsOrOovTh(_ surf: String, prevW: String, nextW: String) -> UniversalEntry {
        let asciiNum = ThGrammarRules.translateThaiDigits(surf)
        if V2GrammarPackHelper.isAsciiDigits(asciiNum) {
            return helper.buildEntry(
                V2EntrySpec(
                    surface: surf, lemma: surf, pos: "num", shortGloss: asciiNum,
                    senses: ["Thai numeral \(asciiNum)"],
                    cards: cardsForTh(surf, pos: "num", prevW: prevW, nextW: nextW),
                    reading: asciiNum, subpos: "digit",
                    morphemes: [MorphemePiece(form: surf, gloss: asciiNum, role: "num")]
                )
            )
        }
        let rtgsOov = ThGrammarRules.romanizeThRtgs(surf)
        return helper.buildEntry(
            V2EntrySpec(
                surface: surf, lemma: surf, pos: "propn", shortGloss: rtgsOov,
                senses: ["Thai name / loanword (\(rtgsOov))"],
                cards: cardsForTh(surf, pos: "propn", prevW: prevW, nextW: nextW),
                reading: rtgsOov, subpos: "oov",
                morphemes: [MorphemePiece(form: surf, gloss: rtgsOov, role: "propn")],
                meta: V2NotesConcepts(extraConcepts: ["th:unspaced_abugida_tones"])
            )
        )
    }

    private func detectConstructions(surfs: [String], poses: [String]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        let n = surfs.count
        for i in 0..<n {
            appendSingleTokenConstructions(surfs: surfs, i: i, n: n, out: &out)
            appendPhraseConstructions(surfs: surfs, poses: poses, i: i, n: n, out: &out)
        }
        return out
    }

    private func appendSingleTokenConstructions(
        surfs: [String], i: Int, n: Int, out: inout [ClauseBracket]
    ) {
        let s = surfs[i]
        if Self.politeParticles.contains(s) {
            let gender: String
            if V2GrammarPackHelper.scalarHasSuffix(s, "ครับ") {
                gender = "male"
            } else if s == "ค่ะ" {
                gender = "female statement"
            } else {
                gender = "female question/softener"
            }
            out.append(
                ClauseBracket(
                    type: "politeness_particle", shortLabel: s,
                    label: "Gendered politeness particle \(s) (\(gender))", surface: s,
                    explanation: "‘\(s)’ marks speaker politeness (\(gender))."
                )
            )
        }
        if Self.preAspectMarkers.contains(s) && i + 1 < n {
            let nxt = surfs[i + 1]
            out.append(
                ClauseBracket(
                    type: "aspect_marker", shortLabel: s,
                    label: "Pre-verbal aspect/irrealis marker ‘\(s)’", surface: "\(s)\(nxt)",
                    explanation: "Frames invariant verb ‘\(nxt)’ for aspect/time."
                )
            )
        }
        if s == "แล้ว" && i > 0 {
            out.append(
                ClauseBracket(
                    type: "completion_laeo", shortLabel: "แล้ว",
                    label: "Post-verbal completion / new-state ‘แล้ว’", surface: "\(surfs[i - 1])แล้ว",
                    explanation: "Signals completed action or a new current situation (‘already / now’)."
                )
            )
        }
        if (s == "ถูก" || s == "โดน") && i + 1 < n {
            let nxt = surfs[i + 1]
            out.append(
                ClauseBracket(
                    type: "passive_thuk_don", shortLabel: "\(s) pass.",
                    label: "Adversative passive construction (\(s))", surface: "\(s)\(nxt)",
                    explanation: "‘\(s)’ marks passive voice (typically an unwanted or impactful experience)."
                )
            )
        }
        if s == "ๆ" && i > 0 {
            let prv = surfs[i - 1]
            out.append(
                ClauseBracket(
                    type: "mai_yamok_reduplication", shortLabel: "ๆ (2×)",
                    label: "ไม้ยมก (mai yamok) reduplication (\(prv) ๆ)", surface: "\(prv)ๆ",
                    explanation: "Symbol ‘ๆ’ doubles ‘\(prv)’ to modify manner or intensity."
                )
            )
        }
    }

    private func appendPhraseConstructions(
        surfs: [String], poses: [String], i: Int, n: Int, out: inout [ClauseBracket]
    ) {
        let s = surfs[i]
        let prevIsNum =
            i > 0
            && (ThGrammarRules.numeralsTh.contains(surfs[i - 1])
                || ThGrammarRules.isThaiOrAsciiDigits(surfs[i - 1]))
        let nextIsDem = i + 1 < n && Self.demWords.contains(surfs[i + 1])
        if ThGrammarRules.classifiersTh[s] != nil && (prevIsNum || nextIsDem) {
            let spanS = prevIsNum ? "\(surfs[i - 1])\(s)" : "\(s)\(surfs[i + 1])"
            out.append(
                ClauseBracket(
                    type: "classifier_phrase", shortLabel: "CL \(s)",
                    label: "Post-nominal Thai classifier phrase (\(s))", surface: spanS,
                    explanation:
                        "Thai puts the head noun first, followed by numeral/demonstrative + classifier ‘\(s)’."
                )
            )
        }
        if i + 2 < n && poses[i] == "verb" && (surfs[i + 1] == "ไป" || surfs[i + 1] == "มา")
            && (poses[i + 2] == "verb" || surfs[i + 2] == "ให้")
        {
            let span = "\(surfs[i])\(surfs[i + 1])\(surfs[i + 2])"
            out.append(
                ClauseBracket(
                    type: "serial_verb_construction", shortLabel: "SVC",
                    label: "Serial verb construction (\(span))", surface: span,
                    explanation:
                        "Chains action ‘\(surfs[i])’ + directional ‘\(surfs[i + 1])’ + purpose/action ‘\(surfs[i + 2])’ in one seamless event."
                )
            )
        }
    }
}
