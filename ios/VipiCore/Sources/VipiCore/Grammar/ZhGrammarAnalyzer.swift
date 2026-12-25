import Foundation

final class ZhGrammarAnalyzer {
    private let store: GrammarV2PackStore

    private static let tokenRegex = try! NSRegularExpression(
        pattern: #"[\u3400-\u4DBF\u4E00-\u9FFF\uF900-\uFAFF\U00020000-\U000323AF]+"#
            + #"|[。，！？；：、“”‘’（）《》【】—…,.!?;:()\[\]"'\-]+|\s+|[A-Za-z0-9]+|."#
    )
    private static let punctRegex = try! NSRegularExpression(
        pattern: #"^[。，！？；：、“”‘’（）《》【】—…,.!?;:()\[\]"'\-]+$"#
    )
    private static let asciiRegex = try! NSRegularExpression(pattern: #"^[A-Za-z0-9]+$"#)
    private static let adminSuffixRegex = try! NSRegularExpression(
        pattern: #"\s+(municipali\w*|province|autonomous\w*)$"#,
        options: [.caseInsensitive]
    )
    private static let classifierNums = Set("一二两三四五六七八九十零百千万半几这那哪每")
    private static let aspectParticles: Set<String> = ["了", "过", "過", "着", "著"]
    private static let threeDes: Set<String> = ["的", "地", "得"]
    private static let modalParticles: Set<String> = ["吗", "嗎", "呢", "吧", "啊"]

    private static let singlePos: [String: String] = {
        var map: [String: String] = [:]
        let groups: [(String, String)] = [
            ("一二两兩三四五六七八九十零百千万萬亿億半几幾", "num"),
            ("我你您他她它谁誰", "pron"),
            ("这這那哪每该該某各本", "det"),
            ("不没沒也都很就才又再还還最更只并並而却卻已正曾常总總太真挺别別", "adv"),
            ("和与與及或但而若因", "conj"),
            ("在把对對从從于於为為向给給比自至往由按据據", "prep"),
            ("是会會能要应應须須被将將了过過着著", "aux"),
            ("的地得吗嗎呢吧啊呀哦嗯啦", "part"),
            ("有说說去来來做看想要买買卖賣吃喝走跑写寫读讀听聽见見用知叫开開关關让讓使受成到起出进進回拿放找带帶问問答打站坐住学學爱愛", "verb"),
            ("好大新小多少高长長老重低远遠近快慢早晚冷热熱美真假错錯忙累贵貴", "adj"),
            ("人年日天月时時分秒点點家国國市省校车車书書话話事水火风風路门門钱錢手头頭心名声聲字网網", "noun")
        ]
        for (chars, pos) in groups {
            for ch in chars { map[String(ch)] = pos }
        }
        return map
    }()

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
                        kind: "protected", raw: seg, startUtf16: basePos, endUtf16: basePos + (seg as NSString).length))
                continue
            }
            for (v, relStart) in GrammarTextHelpers.utf16Substrings(seg, regex: Self.tokenRegex) {
                if GrammarTextHelpers.isBlank(v) { continue }
                let pos = basePos + relStart
                let len = (v as NSString).length
                if GrammarTextHelpers.matchesEntire(v, regex: Self.punctRegex) {
                    tokens.append(UniversalToken(kind: "punct", raw: v, startUtf16: pos, endUtf16: pos + len))
                } else if GrammarTextHelpers.matchesEntire(v, regex: Self.asciiRegex) {
                    tokens.append(emitAsciiToken(v, pos: pos, len: len, flags: &flags))
                } else if v.unicodeScalars.contains(where: Self.isHanScalar) {
                    segmentHanChunk(v, baseUtf16: pos, into: &tokens, flags: &flags)
                } else {
                    tokens.append(UniversalToken(kind: "other", raw: v, startUtf16: pos, endUtf16: pos + len))
                }
            }
        }

        let phrases = store.phrases
            .filter { text.contains($0.patternNorm) }
            .map {
                UniversalPhrase(
                    phraseId: $0.phraseId, displayForm: $0.displayForm, meaning: $0.meaning, explanation: $0.explanation
                )
            }
        let constrs = detectConstructions(tokens)
        return UniversalMessage(
            lang: "zh", isRtl: false, input: text,
            registerStatus: flags.isEmpty ? "standard" : "chat_slang_detected",
            registerFlags: flags, phrases: phrases, constructions: constrs,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens),
            tokens: tokens
        )
    }

    private func emitAsciiToken(_ v: String, pos: Int, len: Int, flags: inout [UniversalRegisterFlag]) -> UniversalToken
    {
        let rm = store.registerMarkers[v.lowercased()] ?? store.registerMarkers[v]
        if let rm {
            flags.append(
                UniversalRegisterFlag(
                    surface: v, variety: rm.variety, localForm: rm.localForm, stdEquiv: rm.stdEquiv, note: rm.note))
        }
        let entry = rm.map {
            UniversalEntry(
                surface: v, reading: "", shortGloss: $0.stdEquiv, senses: [$0.note],
                lemma: $0.stdEquiv, pos: "slang", subpos: "net",
                morphemes: [MorphemePiece(form: v, gloss: $0.stdEquiv, role: "slang")],
                features: [:], paradigm: [:], chars: [], extraNote: $0.note,
                cards: [], conceptIds: ["core:register"]
            )
        }
        return UniversalToken(
            kind: rm != nil ? "word" : "other", raw: v, startUtf16: pos, endUtf16: pos + len,
            resolved: rm != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: entry
        )
    }

    private func segmentHanChunk(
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
            for length in stride(from: min(5, n - i), through: 1, by: -1) {
                let sub = String(chars[i..<(i + length)])
                guard let top = zhLex(sub).first else { continue }
                var sc = Double(length * length) * 2.3 - log10(Double(max(top.freqRank, 1)) + 5.0) * 1.65
                if length == 1 && (top.pos == "part" || top.pos == "classifier" || Self.aspectParticles.contains(sub)) {
                    sc += 2.6
                } else if length == 1 && (sub == "把" || sub == "被") {
                    sc += 6.2
                } else if top.freqRank >= 900_000 && length >= 2 {
                    sc -= 2.5
                }
                if dpScore[i] + sc > dpScore[i + length] {
                    dpScore[i + length] = dpScore[i] + sc
                    dpPrev[i + length] = i
                    dpEntry[i + length] = buildEntry(sub: sub, length: length, top: top)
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

        for (s, e, st) in segs {
            var notes: [String] = []
            if let rm = store.registerMarkers[s] {
                flags.append(
                    UniversalRegisterFlag(
                        surface: s, variety: rm.variety, localForm: rm.localForm, stdEquiv: rm.stdEquiv, note: rm.note))
                notes.append(rm.note)
            }
            tokens.append(
                UniversalToken(
                    kind: "word", raw: s, startUtf16: st, endUtf16: st + (s as NSString).length,
                    resolved: e != nil, chatNotes: notes, primary: e
                ))
        }
    }

    private func buildEntry(sub: String, length: Int, top: GrammarLexRow) -> UniversalEntry {
        let posEff = top.pos.isEmpty ? (length == 1 ? (Self.singlePos[sub] ?? "") : "") : top.pos
        let extra = GrammarTextHelpers.jsonDict(top.extraJson)
        let cardId = GrammarTextHelpers.jsonString(extra, key: "card_id")
        let cl = cardId.isEmpty ? [] : [store.cards[cardId]].compactMap { $0 }
        var exc = ["zh:tone_system", "core:logogram"]
        if posEff == "classifier" { exc.append("zh:measure_word") }
        if Self.threeDes.contains(sub) {
            exc.append("zh:three_des")
        } else if Self.aspectParticles.contains(sub) {
            exc.append("zh:aspect_le_guo_zhe")
        } else if Self.modalParticles.contains(sub) {
            exc.append("zh:modal_particle")
        } else if sub == "把" {
            exc.append("zh:ba_construction")
        } else if sub == "被" {
            exc.append("zh:bei_passive")
        }
        let clsNote = (extra["cl"] as? [String])?.joined(separator: ", ") ?? ""
        let cleanShort = Self.adminSuffixRegex.stringByReplacingMatches(
            in: top.shortGloss,
            range: NSRange(location: 0, length: (top.shortGloss as NSString).length),
            withTemplate: ""
        ).trimmingCharacters(in: .whitespaces)
        let finalGloss = cleanShort.isEmpty ? top.shortGloss : cleanShort
        let finalPos = posEff.isEmpty ? "word" : posEff
        let chars = sub.unicodeScalars.filter(Self.isHanScalar).compactMap {
            store.queryChar(String($0))
        }
        return UniversalEntry(
            surface: sub, reading: top.reading, shortGloss: finalGloss,
            senses: GrammarTextHelpers.splitPipe(top.senses), lemma: top.lemma, pos: finalPos, subpos: top.subpos,
            morphemes: [MorphemePiece(form: sub, gloss: finalGloss, role: finalPos)],
            features: [:], paradigm: [:], chars: chars,
            extraNote: !top.usageNotes.isEmpty
                ? top.usageNotes
                : (clsNote.isEmpty ? String(top.etymo.prefix(120)) : "Common classifier: \(clsNote)"),
            cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: posEff, cards: cl, concepts: store.concepts, extra: exc),
            wiktUsageNotes: top.usageNotes, wiktExample: top.example, wiktEtymology: top.etymo
        )
    }

    private func detectConstructions(_ tokens: [UniversalToken]) -> [ClauseBracket] {
        var constrs: [ClauseBracket] = []
        let wtIdx = tokens.enumerated().compactMap { $0.element.kind == "word" ? $0.offset : nil }
        if wtIdx.count >= 3 {
            for i in 0..<(wtIdx.count - 2) {
                let w0 = tokens[wtIdx[i]], w1 = tokens[wtIdx[i + 1]], w2 = tokens[wtIdx[i + 2]]
                if w0.raw.count == 1, let ch = w0.raw.first, Self.classifierNums.contains(ch),
                    w1.primary?.pos == "classifier"
                {
                    constrs.append(
                        ClauseBracket(
                            type: "classifier_phrase", shortLabel: "CL", label: "Number/this + classifier",
                            surface: "\(w0.raw)\(w1.raw)\(w2.raw)",
                            explanation: "“\(w1.raw)” is the required measure word.",
                            startIdx: wtIdx[i], endIdx: wtIdx[i + 2]
                        ))
                }
                if w0.raw == w2.raw && (w1.raw == "不" || w1.raw == "没") {
                    constrs.append(
                        ClauseBracket(
                            type: "a_not_a_q", shortLabel: "A不A", label: "A-not-A question",
                            surface: "\(w0.raw)\(w1.raw)\(w2.raw)",
                            explanation: "Yes/no question formed by repeating the word with 不/没.",
                            startIdx: wtIdx[i], endIdx: wtIdx[i + 2]
                        ))
                }
            }
        }
        if let bi = wtIdx.first(where: { tokens[$0].raw == "把" }) {
            let vIdx = wtIdx.first(where: { $0 > bi && (tokens[$0].primary?.pos == "verb" || $0 == wtIdx.last) }) ?? -1
            constrs.append(
                ClauseBracket(
                    type: "ba_disposal", shortLabel: "把", label: "把 disposal pattern",
                    surface: vIdx > bi ? "把 … \(tokens[vIdx].raw)" : "把",
                    explanation: "Moves object before verb to focus on result.",
                    startIdx: bi, endIdx: vIdx
                ))
        }
        if let bi = wtIdx.first(where: { tokens[$0].raw == "被" }) {
            let vIdx = wtIdx.first(where: { $0 > bi && tokens[$0].primary?.pos == "verb" }) ?? -1
            constrs.append(
                ClauseBracket(
                    type: "bei_passive", shortLabel: "被", label: "被 passive",
                    surface: vIdx > bi ? "被 … \(tokens[vIdx].raw)" : "被",
                    explanation: "Marks passive voice (receiver + 被 + doer + verb).",
                    startIdx: bi, endIdx: vIdx
                ))
        }
        return constrs
    }

    private func zhLex(_ surf: String) -> [GrammarLexRow] {
        store.queryLex(
            """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf = ?
            ORDER BY CASE WHEN extra_json LIKE '%"card_id"%' THEN 0 WHEN pos IN ('part','classifier') THEN 0 ELSE 1 END,
              CASE WHEN short_gloss = '' OR short_gloss LIKE 'abbr.%' OR short_gloss LIKE 'surname %' OR short_gloss LIKE 'used in %' OR short_gloss LIKE 'unofficial %' OR (reading GLOB '[A-Z]*' AND pos != 'propn') THEN 1 ELSE 0 END,
              freq_rank ASC LIMIT 6
            """,
            bindings: [surf],
            cacheKey: "zh:\(surf)"
        )
    }

    private static func isHanScalar(_ scalar: Unicode.Scalar) -> Bool {
        let v = scalar.value
        return (0x3400...0x4DBF).contains(v)
            || (0x4E00...0x9FFF).contains(v)
            || (0xF900...0xFAFF).contains(v)
            || (0x20000...0x323AF).contains(v)
    }
}
