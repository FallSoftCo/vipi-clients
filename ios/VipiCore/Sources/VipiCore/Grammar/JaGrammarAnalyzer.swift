import Foundation

final class JaGrammarAnalyzer {
    private let store: GrammarV2PackStore

    private static let tokenRegex = try! NSRegularExpression(
        pattern: #"[。、！？「」『』（）【】《》：；・…,.!?;:()\[\]"'\-]+|\s+|[A-Za-z0-9]+"#
            + #"|[\u3040-\u30FF\u3400-\u9FFF\uF900-\uFAFF\U00020000-\U000323AF々〆〤]+"#
            + #"|[\uD800-\uDBFF][\uDC00-\uDFFF]|."#
    )
    private static let punctRegex = try! NSRegularExpression(
        pattern: #"^[。、！？「」『』（）【】《》：；・…,.!?;:()\[\]"'\-]+$"#
    )
    private static let asciiRegex = try! NSRegularExpression(pattern: #"^[A-Za-z0-9]+$"#)

    private static let caseAdp: Set<String> = ["の", "は", "に", "を", "が", "と", "で", "も", "へ", "から", "まで", "より", "や"]
    private static let politeAux: Set<String> = ["です", "ます", "た", "だ"]
    private static let politeCardIds: Set<String> = [
        "ja:s:masu", "ja:s:mashita", "ja:s:masen", "ja:s:masendeshita", "ja:s:desu"
    ]
    private static let godanI: [Character: String] = [
        "い": "う", "き": "く", "ぎ": "ぐ", "し": "す", "ち": "つ", "に": "ぬ", "び": "ぶ", "み": "む", "り": "る"
    ]
    private static let godanA: [Character: String] = [
        "わ": "う", "か": "く", "が": "ぐ", "さ": "す", "た": "つ", "な": "ぬ", "ば": "ぶ", "ま": "む", "ら": "る"
    ]

    private static let funcOverride: [String: [String]] = [
        "し": ["し", "aux", "する", "do (stem)", "ja:s:suru"],
        "さ": ["さ", "aux", "する", "do (pass./caus.)", "ja:s:suru"],
        "する": ["する", "aux", "する", "do", "ja:s:suru"],
        "れ": ["れ", "aux", "れる", "pass./pot.", "ja:s:passive"],
        "られ": ["られ", "aux", "られる", "pass./pot.", "ja:s:passive"],
        "れる": ["れる", "aux", "れる", "pass./pot.", "ja:s:passive"],
        "られる": ["られる", "aux", "られる", "pass./pot.", "ja:s:passive"],
        "た": ["た", "aux", "た", "past", "ja:s:ta"],
        "だ": ["だ", "aux", "だ", "is / copula", "ja:s:da"],
        "な": ["な", "aux", "だ", "na-adj / is", "ja:s:da"],
        "ます": ["ます", "aux", "ます", "polite", "ja:s:masu"],
        "まし": ["まし", "aux", "ます", "polite (past)", "ja:s:mashita"],
        "ません": ["ません", "aux", "ます", "not (polite)", "ja:s:masen"],
        "です": ["です", "aux", "です", "is (polite)", "ja:s:desu"],
        "ない": ["ない", "aux", "ない", "not", "ja:s:nai"],
        "あり": ["あり", "verb", "ある", "exist / have", "ja:s:aru"],
        "ある": ["ある", "verb", "ある", "exist / have", "ja:s:aru"],
        "おり": ["おり", "verb", "おる", "be (humble)", ""],
        "その": ["その", "det", "その", "that", ""],
        "この": ["この", "det", "この", "this", ""],
        "あの": ["あの", "det", "あの", "that (over there)", ""],
        "どの": ["どの", "det", "どの", "which", ""],
        "こと": ["こと", "noun", "こと", "thing / fact", ""],
        "人": ["じん", "noun", "人", "person / -ian", ""],
        "達": ["たち", "noun", "達", "plural (-tachi)", ""],
        "氏": ["し", "noun", "氏", "Mr. / Ms.", ""],
        "だろう": ["だろう", "aux", "だろう", "probably / will", "ja:s:da"],
        "また": ["また", "conj", "また", "also / again", ""],
        "的": ["てき", "part", "的", "-ic / -al", "ja:s:teki"]
    ]

    private static let deconjRules: [(suf: String, stype: String, gloss: String, cardId: String)] = [
        ("ませんでした", "i_stem", "didn’t (polite)", "ja:s:masendeshita"),
        ("させられなかった", "v1_a", "wasn’t made to", "ja:s:causative"),
        ("させられた", "v1_a", "was made to", "ja:s:causative"),
        ("ています", "te", "is ~ing (polite)", "ja:s:teiru"),
        ("てください", "te", "please ~", "ja:s:kudasai"),
        ("ている", "te", "is ~ing", "ja:s:teiru"),
        ("ました", "i_stem", "past (polite)", "ja:s:mashita"),
        ("ません", "i_stem", "not (polite)", "ja:s:masen"),
        ("ます", "i_stem", "polite", "ja:s:masu"),
        ("たい", "i_stem", "want to", "ja:s:tai"),
        ("なかった", "a_stem", "didn’t", "ja:s:nai"),
        ("ない", "a_stem", "not", "ja:s:nai"),
        ("させる", "v1_a", "make/let", "ja:s:causative"),
        ("られる", "v1_a", "passive/can", "ja:s:passive"),
        ("られた", "v1_a", "was ~ed", "ja:s:passive"),
        ("くない", "adj_i", "not", "ja:s:kunai"),
        ("かった", "adj_i", "was", "ja:s:katta"),
        ("て", "te", "and/linking", "ja:s:te"),
        ("た", "ta_stem", "past", "ja:s:ta")
    ]

    private static let digraphs: [String: String] = [
        "きゃ": "kya", "きゅ": "kyu", "きょ": "kyo", "しゃ": "sha", "しゅ": "shu", "しょ": "sho",
        "ちゃ": "cha", "ちゅ": "chu", "ちょ": "cho", "にゃ": "nya", "にゅ": "nyu", "にょ": "nyo",
        "りゃ": "rya", "りゅ": "ryu", "りょ": "ryo", "じゃ": "ja", "じゅ": "ju", "じょ": "jo",
        "ぎゃ": "gya", "ぎゅ": "gyu", "ぎょ": "gyo", "びゃ": "bya", "びゅ": "byu", "びょ": "byo",
        "ぴゃ": "pya", "ぴゅ": "pyu", "ぴょ": "pyo"
    ]
    private static let monographs: [Character: String] = [
        "あ": "a", "い": "i", "う": "u", "え": "e", "お": "o",
        "か": "ka", "き": "ki", "く": "ku", "け": "ke", "こ": "ko",
        "さ": "sa", "し": "shi", "す": "su", "せ": "se", "そ": "so",
        "た": "ta", "ち": "chi", "つ": "tsu", "て": "te", "と": "to",
        "な": "na", "に": "ni", "ぬ": "nu", "ね": "ne", "の": "no",
        "は": "ha", "ひ": "hi", "ふ": "fu", "へ": "he", "ほ": "ho",
        "ま": "ma", "み": "mi", "む": "mu", "め": "me", "も": "mo",
        "や": "ya", "ゆ": "yu", "よ": "yo", "ら": "ra", "り": "ri",
        "る": "ru", "れ": "re", "ろ": "ro", "わ": "wa", "を": "o", "ん": "n",
        "が": "ga", "ぎ": "gi", "ぐ": "gu", "げ": "ge", "ご": "go",
        "ざ": "za", "じ": "ji", "ず": "zu", "ぜ": "ze", "ぞ": "zo",
        "だ": "da", "ぢ": "ji", "づ": "zu", "で": "de", "ど": "do",
        "ば": "ba", "び": "bi", "ぶ": "bu", "べ": "be", "ぼ": "bo",
        "ぱ": "pa", "ぴ": "pi", "ぷ": "pu", "ぺ": "pe", "ぽ": "po", "ー": "-"
    ]

    init(store: GrammarV2PackStore) {
        self.store = store
    }

    func explain(_ text: String) -> UniversalMessage {
        var tokens: [UniversalToken] = []
        var flags: [UniversalRegisterFlag] = []

        for (isProt, seg, basePos) in GrammarTextHelpers.splitProtected(text) {
            if isProt {
                tokens.append(
                    UniversalToken(
                        kind: "protected", raw: seg,
                        startUtf16: basePos, endUtf16: basePos + (seg as NSString).length
                    ))
                continue
            }
            for (v, relStart) in GrammarTextHelpers.utf16Substrings(seg, regex: Self.tokenRegex) {
                if GrammarTextHelpers.isBlank(v) { continue }
                let pos = basePos + relStart
                let len = (v as NSString).length
                if GrammarTextHelpers.matchesEntire(v, regex: Self.punctRegex) {
                    tokens.append(UniversalToken(kind: "punct", raw: v, startUtf16: pos, endUtf16: pos + len))
                } else if GrammarTextHelpers.matchesEntire(v, regex: Self.asciiRegex)
                    || !v.unicodeScalars.contains(where: Self.isJapaneseScalar)
                {
                    tokens.append(UniversalToken(kind: "other", raw: v, startUtf16: pos, endUtf16: pos + len))
                } else {
                    segmentJapaneseChunk(v, baseUtf16: pos, into: &tokens, flags: &flags)
                }
            }
        }

        let hira = Self.kataToHira(text)
        let phrases = store.phrases
            .filter { hira.contains($0.patternNorm) || text.contains($0.displayForm) }
            .map {
                UniversalPhrase(
                    phraseId: $0.phraseId, displayForm: $0.displayForm, meaning: $0.meaning, explanation: $0.explanation
                )
            }
        let polite = tokens.contains { t in
            t.primary?.cards.contains(where: { Self.politeCardIds.contains($0.cardId) }) == true
        }
        let constrs: [ClauseBracket] =
            polite
            ? [
                ClauseBracket(
                    type: "polite_register", shortLabel: "polite", label: "Polite register (です・ます)", surface: "です・ます",
                    explanation: "Friendly polite speech level.")
            ]
            : []
        let status = !flags.isEmpty ? "chat_slang_detected" : (polite ? "polite" : "plain")
        return UniversalMessage(
            lang: "ja", isRtl: false, input: text, registerStatus: status,
            registerFlags: flags, phrases: phrases, constructions: constrs,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens),
            tokens: tokens
        )
    }

    private func segmentJapaneseChunk(
        _ chunk: String, baseUtf16: Int,
        into tokens: inout [UniversalToken], flags: inout [UniversalRegisterFlag]
    ) {
        let chars = Array(chunk)
        let n = chars.count
        var utf16Offsets = Array(repeating: 0, count: n + 1)
        for k in 0..<n {
            utf16Offsets[k + 1] = utf16Offsets[k] + chars[k].utf16.count
        }
        var dpScore = Array(repeating: -1e18, count: n + 1)
        var dpPrev = Array(repeating: -1, count: n + 1)
        var dpEntry = Array<UniversalEntry?>(repeating: nil, count: n + 1)
        dpScore[0] = 0.0

        for i in 0..<n where dpScore[i] > -1e17 {
            for length in stride(from: min(12, n - i), through: 1, by: -1) {
                let sub = String(chars[i..<(i + length)])
                if let (sc, entry) = scoreLexCandidate(sub: sub, length: length), dpScore[i] + sc > dpScore[i + length]
                {
                    dpScore[i + length] = dpScore[i] + sc
                    dpPrev[i + length] = i
                    dpEntry[i + length] = entry
                }
                if length >= 2, let (en, bonus, rank) = deconjugate(sub) {
                    let sc = Double(length * length) * 2.45 - log10(Double(max(rank, 1)) + 5.0) * 1.3 + bonus
                    if dpScore[i] + sc > dpScore[i + length] {
                        dpScore[i + length] = dpScore[i] + sc
                        dpPrev[i + length] = i
                        dpEntry[i + length] = en
                    }
                }
            }
            if dpScore[i] - 8.0 > dpScore[i + 1] {
                dpScore[i + 1] = dpScore[i] - 8.0
                dpPrev[i + 1] = i
                dpEntry[i + 1] = nil
            }
        }

        var segs: [(String, UniversalEntry?, Int)] = []
        var cur = n
        while cur > 0 {
            let p = dpPrev[cur] >= 0 ? dpPrev[cur] : (cur - 1)
            segs.append((String(chars[p..<cur]), dpEntry[cur], baseUtf16 + utf16Offsets[p]))
            cur = p
        }
        segs.reverse()

        for (s, e0, st) in mergeKatakanaRuns(segs) {
            emitMergedToken(s: s, entry0: e0, startUtf16: st, into: &tokens, flags: &flags)
        }
    }

    private func scoreLexCandidate(sub: String, length: Int) -> (Double, UniversalEntry)? {
        let rawRow = jaLex(sub).first
        let ov = Self.funcOverride[sub]
        let top: GrammarLexRow
        if let rawRow {
            top = rawRow
        } else if let ov {
            let extra = ov[4].isEmpty ? "" : "{\"card_id\":\"\(ov[4])\"}"
            top = GrammarLexRow(
                surf: sub, reading: ov[0], pos: ov[1], subpos: ov[1], lemma: ov[2], shortGloss: ov[3], senses: ov[3],
                etymo: "", example: "", register: "", extraJson: extra, freqRank: 20)
        } else {
            return nil
        }
        let rd = ov?[0] ?? top.reading
        let ps = ov?[1] ?? top.pos
        let lm = ov?[2] ?? top.lemma
        let sh = ov?[3] ?? top.shortGloss
        let isPart = (ps == "part" || Self.caseAdp.contains(sub)) && store.jaParticles.contains(sub)
        var sc = Double(length * length) * 2.2 - log10(Double(max(top.freqRank, 1)) + 5.0) * 1.4
        if isPart && length == 1 { sc += 2.6 }
        if ps == "aux" && Self.politeAux.contains(sub) { sc += sub == "です" ? 4.5 : 2.2 }
        let extra = GrammarTextHelpers.jsonDict(top.extraJson)
        var cid = GrammarTextHelpers.jsonString(extra, key: "card_id")
        if cid.isEmpty {
            if let ovCid = ov?[4], !ovCid.isEmpty {
                cid = ovCid
            } else if isPart {
                cid = "ja:p:\(Self.kanaToRomaji(sub, isParticle: true))"
            } else if sub == "です" {
                cid = "ja:s:desu"
            }
        }
        let cl = [store.cards[cid]].compactMap { $0 }
        let rom =
            GrammarTextHelpers.jsonString(extra, key: "rom").isEmpty
            ? Self.kanaToRomaji(rd, isParticle: isPart)
            : GrammarTextHelpers.jsonString(extra, key: "rom")
        var exc: [String] = []
        if sub.contains(where: Self.isKanji) { exc.append("ja:kanji_reading") }
        if isPart { exc.append("core:postposition") }
        let entry = UniversalEntry(
            surface: sub, reading: rd != sub ? "\(rd) (\(rom))" : rom, shortGloss: sh,
            senses: GrammarTextHelpers.splitPipe(top.senses), lemma: lm, pos: ps, subpos: top.subpos,
            morphemes: [MorphemePiece(form: sub, gloss: sh, role: ps)],
            features: [:], paradigm: [:], chars: jaChars(sub),
            extraNote: top.usageNotes.isEmpty ? String(top.etymo.prefix(120)) : top.usageNotes, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(pos: ps, cards: cl, concepts: store.concepts, extra: exc),
            wiktUsageNotes: top.usageNotes, wiktExample: top.example, wiktEtymology: top.etymo
        )
        return (sc, entry)
    }

    private func mergeKatakanaRuns(_ segs: [(String, UniversalEntry?, Int)]) -> [(String, UniversalEntry?, Int)] {
        var merged: [(String, UniversalEntry?, Int)] = []
        for item in segs {
            if item.1 == nil, item.0.count == 1, Self.isKatakanaOrLong(item.0),
                let last = merged.last, last.1 == nil, last.0.unicodeScalars.allSatisfy(Self.isKatakanaScalar)
            {
                merged.removeLast()
                merged.append((last.0 + item.0, nil, last.2))
            } else {
                merged.append(item)
            }
        }
        return merged
    }

    private func emitMergedToken(
        s: String, entry0: UniversalEntry?, startUtf16: Int,
        into tokens: inout [UniversalToken], flags: inout [UniversalRegisterFlag]
    ) {
        let len = (s as NSString).length
        var e = entry0
        if e == nil && s.count >= 2 && s.unicodeScalars.allSatisfy(Self.isKatakanaScalar) {
            let rom = Self.kanaToRomaji(s)
            e = UniversalEntry(
                surface: s, reading: "\(s) (\(rom))", shortGloss: rom,
                senses: ["katakana loanword / name (\(rom))"], lemma: s, pos: "propn", subpos: "katakana",
                morphemes: [MorphemePiece(form: s, gloss: rom, role: "propn")],
                features: ["script": "katakana"], paradigm: [:], chars: [],
                extraNote: "Unknown katakana loanword or name grouped intact.",
                cards: [], conceptIds: ["core:noun"]
            )
        }
        if e == nil && (s == "ー" || s == "・" || s == "々") {
            tokens.append(UniversalToken(kind: "punct", raw: s, startUtf16: startUtf16, endUtf16: startUtf16 + len))
            return
        }
        var notes: [String] = []
        if let rm = store.registerMarkers[s] {
            flags.append(
                UniversalRegisterFlag(
                    surface: s, variety: rm.variety, localForm: rm.localForm,
                    stdEquiv: rm.stdEquiv, note: rm.note
                ))
            notes.append(rm.note)
            if s == "りょ" || e == nil {
                e = UniversalEntry(
                    surface: s, reading: Self.kanaToRomaji(s), shortGloss: rm.stdEquiv, senses: [rm.note],
                    lemma: rm.stdEquiv, pos: "slang", subpos: "chat",
                    morphemes: [MorphemePiece(form: s, gloss: rm.stdEquiv, role: "slang")],
                    features: ["register": "chat"], paradigm: [:], chars: [], extraNote: rm.note,
                    cards: [], conceptIds: ["core:register"]
                )
            }
        }
        tokens.append(
            UniversalToken(
                kind: "word", raw: s, startUtf16: startUtf16, endUtf16: startUtf16 + len,
                resolved: e != nil, chatNotes: notes, primary: e
            ))
    }

    private func deconjugate(_ surface: String) -> (UniversalEntry, Double, Int)? {
        guard surface.count >= 2 else { return nil }
        for rule in Self.deconjRules where surface.hasSuffix(rule.suf) && surface.count > rule.suf.count {
            let stem = String(surface.dropLast(rule.suf.count))
            for (lem, cls) in deconjCandidates(stem: stem, stype: rule.stype) {
                guard let row = jaLex(lem).first(where: { matchesVerbClass($0.subpos, pos: $0.pos, cls: cls) }) else {
                    continue
                }
                let readConj = buildConjReading(row: row, stem: stem, suf: rule.suf, cls: cls)
                var cl = [store.cards[rule.cardId]].compactMap { $0 }
                let morphs: [MorphemePiece]
                if rule.suf == "させられなかった" {
                    cl.append(contentsOf: ["ja:s:passive", "ja:s:nai"].compactMap { store.cards[$0] })
                    morphs = [
                        MorphemePiece(form: stem, gloss: row.shortGloss, role: "stem"),
                        MorphemePiece(form: "させ", gloss: "caus.", role: "suffix"),
                        MorphemePiece(form: "られ", gloss: "pass.", role: "suffix"),
                        MorphemePiece(form: "なかった", gloss: "not (past)", role: "suffix")
                    ]
                } else {
                    morphs = [
                        MorphemePiece(form: stem, gloss: row.shortGloss, role: "stem"),
                        MorphemePiece(form: rule.suf, gloss: rule.gloss, role: "suffix")
                    ]
                }
                var ex = ["ja:conjugation_chain", "core:agglutination"]
                if row.subpos.hasPrefix("v") { ex.append("ja:godan_ichidan") }
                if rule.cardId.contains("mas") { ex.append("ja:masu_polite") }
                let entry = UniversalEntry(
                    surface: surface, reading: "\(readConj) (\(Self.kanaToRomaji(readConj)))",
                    shortGloss: row.shortGloss, senses: GrammarTextHelpers.splitPipe(row.senses),
                    lemma: row.lemma, pos: row.pos, subpos: row.subpos, morphemes: morphs,
                    features: ["conj": rule.gloss], paradigm: ["dict": row.lemma, "read": row.reading],
                    chars: jaChars(surface), extraNote: "\(row.lemma) (\(row.subpos)) + \(rule.suf) (\(rule.gloss))",
                    cards: cl,
                    conceptIds: GrammarTextHelpers.collectConcepts(
                        pos: row.pos, cards: cl, concepts: store.concepts, extra: ex)
                )
                return (entry, row.freqRank < 30_000 ? 2.5 : 0.5, row.freqRank)
            }
        }
        return nil
    }

    private func deconjCandidates(stem: String, stype: String) -> [(String, String)] {
        var cands: [(String, String)] = []
        switch stype {
        case "adj_i": cands.append(("\(stem)い", "adj-i"))
        case "v1_a": cands.append(("\(stem)る", "v1"))
        case "i_stem":
            cands.append(("\(stem)る", "v1"))
            if let last = stem.last, let rep = Self.godanI[last] { cands.append((String(stem.dropLast()) + rep, "v5")) }
            if stem.hasSuffix("し") { cands.append((String(stem.dropLast()) + "する", "vs")) }
        case "a_stem":
            cands.append(("\(stem)る", "v1"))
            if let last = stem.last, let rep = Self.godanA[last] { cands.append((String(stem.dropLast()) + rep, "v5")) }
        case "te", "ta_stem":
            if stem.hasSuffix("っ") {
                let b = String(stem.dropLast())
                for end in ["る", "う", "つ"] { cands.append(("\(b)\(end)", "v5")) }
                if b.hasSuffix("行") { cands.append(("\(b)く", "v5")) }
            } else if stem.hasSuffix("い") {
                cands.append((String(stem.dropLast()) + "く", "v5"))
            } else if stem.hasSuffix("し") {
                cands.append((String(stem.dropLast()) + "す", "v5"))
                cands.append((String(stem.dropLast()) + "する", "vs"))
            }
            cands.append(("\(stem)る", "v1"))
        default: break
        }
        return cands
    }

    private func matchesVerbClass(_ subpos: String, pos: String, cls: String) -> Bool {
        (cls == "adj-i" && subpos == "adj-i")
            || (cls == "v1" && subpos == "v1")
            || (cls == "v5" && subpos.hasPrefix("v5"))
            || (cls == "vs" && pos == "verb")
    }

    private func buildConjReading(row: GrammarLexRow, stem: String, suf: String, cls: String) -> String {
        if row.reading.hasSuffix("る") && cls == "v1" {
            return String(row.reading.dropLast()) + suf
        }
        if stem.contains(where: Self.isKanji), row.reading.count >= 2, let last = stem.last {
            let tail = Self.isHiragana(last) ? "" : String(last)
            return String(row.reading.dropLast()) + tail + suf
        }
        return stem + suf
    }

    private func jaLex(_ surf: String) -> [GrammarLexRow] {
        let lookup = surf.precomposedStringWithCanonicalMapping
        return store.queryLex(
            """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf = ? OR surf_norm = ?
            ORDER BY CASE WHEN surf = ? THEN 0 ELSE 1 END,
              CASE WHEN surf = 'ない' AND pos = 'aux' THEN 0 WHEN surf = 'ない' AND pos IN ('other','noun') THEN 2
                   WHEN surf = 'その' AND pos IN ('det','pron','other','adj') THEN 0 WHEN surf = 'その' AND short_gloss LIKE '%garden%' THEN 3
                   WHEN surf = 'し' AND pos IN ('verb','aux') THEN 0 WHEN surf = 'し' AND short_gloss LIKE '%death%' THEN 3
                   WHEN surf = 'こと' AND lemma = 'こと' THEN 0 WHEN surf = 'あり' AND pos = 'verb' THEN 0
                   WHEN surf = 'な' AND pos IN ('part','aux') THEN 0 WHEN surf = 'で' AND pos IN ('part','aux') THEN 0 ELSE 1 END,
              freq_rank ASC LIMIT 6
            """,
            bindings: [lookup, Self.kataToHira(lookup), lookup],
            cacheKey: "ja:\(lookup)"
        )
    }

    private func jaChars(_ word: String) -> [CharBreakdown] {
        var seen = Set<Character>()
        var out: [CharBreakdown] = []
        for ch in word where Self.isKanji(ch) && seen.insert(ch).inserted {
            if let info = store.queryChar(String(ch)) { out.append(info) }
        }
        return out
    }

    static func kataToHira(_ value: String) -> String {
        var out = String.UnicodeScalarView()
        out.reserveCapacity(value.unicodeScalars.count)
        for s in value.unicodeScalars {
            if (0x30A1...0x30F6).contains(s.value), let converted = Unicode.Scalar(s.value - 0x60) {
                out.append(converted)
            } else {
                out.append(s)
            }
        }
        return String(out)
    }

    static func kanaToRomaji(_ kana: String, isParticle: Bool = false) -> String {
        if isParticle {
            if kana == "は" { return "wa" }
            if kana == "へ" { return "e" }
            if kana == "を" { return "o" }
        }
        let chars = Array(kataToHira(kana))
        var out = ""
        var i = 0
        while i < chars.count {
            if chars[i] == "っ" && i + 1 < chars.count {
                let next = kanaToRomaji(String(chars[i + 1]))
                if let first = next.first { out.append(first) }
                i += 1
                continue
            }
            if i + 1 < chars.count, let di = digraphs[String(chars[i..<(i + 2)])] {
                out.append(di)
                i += 2
                continue
            }
            out.append(monographs[chars[i]] ?? String(chars[i]))
            i += 1
        }
        return out
    }

    private static func isKanji(_ c: Character) -> Bool {
        guard let v = c.unicodeScalars.first?.value, c.unicodeScalars.count == 1 else { return false }
        return (0x3400...0x4DBF).contains(v)
            || (0x4E00...0x9FFF).contains(v)
            || (0xF900...0xFAFF).contains(v)
            || (0x20000...0x323AF).contains(v)
    }

    private static func isHiragana(_ c: Character) -> Bool {
        guard let v = c.unicodeScalars.first?.value else { return false }
        return (0x3041...0x3096).contains(v)
    }

    private static func isKatakanaScalar(_ s: Unicode.Scalar) -> Bool {
        (0x30A0...0x30FF).contains(s.value) || s == "ー" || s.value == 0x3099 || s.value == 0x309A
    }

    private static func isKatakanaOrLong(_ s: String) -> Bool {
        guard let first = s.unicodeScalars.first else { return false }
        return (0x30A0...0x30FF).contains(first.value) || first == "ー"
    }

    private static func isJapaneseScalar(_ s: Unicode.Scalar) -> Bool {
        let v = s.value
        return (0x3040...0x30FF).contains(v)
            || (0x3400...0x9FFF).contains(v)
            || (0xF900...0xFAFF).contains(v)
            || (0x20000...0x323AF).contains(v)
            || s == "々" || s == "〆" || s == "〤"
    }
}
