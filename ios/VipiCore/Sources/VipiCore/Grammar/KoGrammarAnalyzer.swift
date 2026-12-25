import Foundation

final class KoGrammarAnalyzer {
    private let store: GrammarV2PackStore

    private static let tokenRegex = try! NSRegularExpression(
        pattern:
            #"[\uAC00-\uD7A3]+|[ㄱ-ㅎㅏ-ㅣ]+|[.,!?;:()\[\]"“”‘’—–\-…]+|\s+|[^\s\uAC00-\uD7A3ㄱ-ㅎㅏ-ㅣ.,!?;:()\[\]"“”‘’—–\-…]+"#
    )
    private static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]"“”‘’—–\-…]+$"#)
    private static let jamoRegex = try! NSRegularExpression(pattern: #"^[ㄱ-ㅎㅏ-ㅣ]{2,}$"#)
    private static let hangulRegex = try! NSRegularExpression(pattern: #"^[\uAC00-\uD7A3]+$"#)

    private static let cho = [
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"
    ]
    private static let jung = [
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu",
        "ui", "i"
    ]
    private static let jong = [
        "", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "l", "l", "l", "p", "l", "m", "p", "p", "t", "t", "ng",
        "t", "t", "k", "t", "p", "t"
    ]
    private static let liaison: [Int: String] = [
        1: "g", 2: "kk", 4: "n", 7: "d", 8: "r", 16: "m", 17: "b",
        19: "s", 20: "ss", 21: "ng", 22: "j", 23: "ch", 24: "k", 25: "t", 26: "p", 27: "h"
    ]

    private static let standaloneParts: [String: (gloss: String, note: String, cardId: String)] = [
        "라고": ("that (quote)", "Quotative particle after vowels", ""),
        "이라고": ("that it is (quote)", "Quotative particle after consonants", ""),
        "거라고": ("that (future/fact)", "Contraction of 것이라고 (quoted fact/plan)", "ko:e:fut"),
        "을": ("obj.", "Object particle after consonants", "ko:p:obj"),
        "를": ("obj.", "Object particle after vowels", "ko:p:obj"),
        "은": ("topic", "Topic particle after consonants", "ko:p:topic"),
        "는": ("topic", "Topic particle after vowels", "ko:p:topic"),
        "이": ("subj.", "Subject particle after consonants", "ko:p:subj"),
        "가": ("subj.", "Subject particle after vowels", "ko:p:subj"),
        "에": ("at / to", "Location/time/destination particle", "ko:p:e"),
        "에서": ("at / from", "Action-location or origin particle", "ko:p:eseo"),
        "의": ("of / 's", "Possessive particle", "ko:p:ui"),
        "로": ("by / to", "Direction/instrument particle", "ko:p:ro"),
        "으로": ("by / to", "Direction/instrument particle", "ko:p:ro"),
        "도": ("also / even", "Additive particle", ""),
        "만": ("only", "Limiter particle", "")
    ]

    private static let curatedPos: [String: (pos: String, gloss: String, lemma: String)] = [
        "가장": ("adv", "most", "가장"), "현재": ("adv", "currently / now", "현재"), "직접": ("adv", "directly", "직접"),
        "매우": ("adv", "very", "매우"), "아주": ("adv", "very", "아주"), "너무": ("adv", "too / very", "너무"),
        "항상": ("adv", "always", "항상"), "이미": ("adv", "already", "이미"), "아직": ("adv", "still / not yet", "아직"),
        "다시": ("adv", "again", "다시"), "함께": ("adv", "together", "함께"), "같이": ("adv", "together / like", "같이"),
        "바로": ("adv", "right / directly", "바로"), "거의": ("adv", "almost", "거의"), "특히": ("adv", "especially", "특히"),
        "계속": ("adv", "continuously", "계속"), "및": ("conj", "and / as well as", "및"),
        "그러나": ("conj", "however / but", "그러나"),
        "그리고": ("conj", "and", "그리고"), "또는": ("conj", "or", "또는"), "하지만": ("conj", "but", "하지만"),
        "이": ("det", "this", "이"), "그": ("det", "that / the", "그"), "한": ("det", "one / a", "한"),
        "두": ("det", "two", "두"),
        "다른": ("det", "other / different", "다르다"), "약": ("det", "approx. / about", "약"), "각": ("det", "each", "각"),
        "이런": ("det", "this kind of", "이렇다"), "이러한": ("det", "such / these", "이러하다"),
        "그런": ("det", "that kind of", "그렇다"),
        "모든": ("det", "all / every", "모든"), "어떤": ("det", "which / some", "어떤"), "일": ("noun", "work / day", "일"),
        "된다": ("verb", "becomes", "되다"), "된다고": ("verb", "said becomes", "되다"), "있으며": ("adj", "exists and", "있다"),
        "까지": ("part", "until / up to", "까지"), "년간": ("noun", "years (span)", "년간")
    ]

    private static let homographs: [String: [String]] = [
        "나는": ["나", "I (casual)", "pron", "는", "topic", "ko:p:topic"],
        "내가": ["나", "I (casual)", "pron", "가", "subj.", "ko:p:subj"],
        "나를": ["나", "I (casual)", "pron", "를", "obj.", "ko:p:obj"],
        "너는": ["너", "you", "pron", "는", "topic", "ko:p:topic"],
        "네가": ["너", "you", "pron", "가", "subj.", "ko:p:subj"],
        "그는": ["그", "he / that", "pron", "는", "topic", "ko:p:topic"],
        "그가": ["그", "he / that", "pron", "가", "subj.", "ko:p:subj"],
        "그들은": ["그들", "they", "pron", "은", "topic", "ko:p:topic"],
        "그들이": ["그들", "they", "pron", "이", "subj.", "ko:p:subj"],
        "그들의": ["그들", "they", "pron", "의", "of / ’s", "ko:p:ui"],
        "일을": ["일", "work / matter", "noun", "을", "obj.", "ko:p:obj"],
        "일이": ["일", "work / matter", "noun", "이", "subj.", "ko:p:subj"],
        "이것은": ["이것", "this thing", "pron", "은", "topic", "ko:p:topic"],
        "그것은": ["그것", "that thing", "pron", "은", "topic", "ko:p:topic"],
        "사람들이": ["사람들", "people", "noun", "이", "subj.", "ko:p:subj"],
        "사람들은": ["사람들", "people", "noun", "은", "topic", "ko:p:topic"]
    ]

    private static let endings: [(suf: String, gloss: String, cardIds: [String], speech: String)] = [
        ("고 있어요", "is ~ing (polite)", ["ko:e:prog", "ko:e:haeyo"], "polite"),
        ("하고있다", "is doing", ["ko:e:prog"], "plain"), ("고있다", "is ~ing", ["ko:e:prog"], "plain"),
        ("었다고", "said (past)", ["ko:e:past"], "plain"), ("았다고", "said (past)", ["ko:e:past"], "plain"),
        ("했다고", "said did", ["ko:e:past"], "plain"), ("하다고", "said that", [], "plain"),
        ("된다고", "said becomes", [], "plain"), ("한다고", "said does", [], "plain"),
        ("있다고", "said exists", [], "plain"), ("없다고", "said lacks", [], "plain"),
        ("다고", "that (quote)", [], "conn"), ("라고", "that (quote)", [], "conn"),
        ("이라고", "that it is", [], "conn"), ("다던", "heard that (mod.)", [], "mod"),
        ("도록", "so that", [], "conn"),
        ("었습니다", "past formal", ["ko:e:past", "ko:e:hapsyo"], "formal"),
        ("았습니다", "past formal", ["ko:e:past", "ko:e:hapsyo"], "formal"),
        ("했습니다", "did (formal)", ["ko:e:past", "ko:e:hapsyo"], "formal"),
        ("었어요", "past (polite)", ["ko:e:past", "ko:e:haeyo"], "polite"),
        ("았어요", "past (polite)", ["ko:e:past", "ko:e:haeyo"], "polite"),
        ("했어요", "did (polite)", ["ko:e:past", "ko:e:haeyo"], "polite"),
        ("습니다", "formal polite", ["ko:e:hapsyo"], "formal"),
        ("해요", "polite", ["ko:e:haeyo"], "polite"), ("어요", "polite", ["ko:e:haeyo"], "polite"),
        ("아요", "polite", ["ko:e:haeyo"], "polite"),
        ("었다", "past (plain)", ["ko:e:past"], "plain"), ("았다", "past (plain)", ["ko:e:past"], "plain"),
        ("했다", "did (plain)", ["ko:e:past"], "plain"), ("한다", "does (plain)", [], "plain"),
        ("된다", "becomes (plain)", [], "plain"), ("지만", "but", ["ko:e:but"], "conn"),
        ("어서", "because/then", ["ko:e:reason"], "conn"), ("아서", "because/then", ["ko:e:reason"], "conn"),
        ("해서", "because/then", ["ko:e:reason"], "conn"), ("으면", "if", ["ko:e:cond"], "conn"),
        ("면", "if", ["ko:e:cond"], "conn"), ("하는", "doing (mod.)", [], "mod"),
        ("되는", "becoming (mod.)", [], "mod"), ("한", "done (mod.)", [], "mod"),
        ("된", "become (mod.)", [], "mod"), ("할", "to do (fut. mod.)", ["ko:e:fut"], "mod"),
        ("될", "to become (fut.)", ["ko:e:fut"], "mod"), ("인", "that is (mod.)", [], "mod"),
        ("게", "-ly (adv.)", [], "adv"), ("는", "~ing (mod.)", [], "mod"),
        ("은", "mod.", [], "mod"), ("을", "fut. mod.", ["ko:e:fut"], "mod"),
        ("던", "used to (mod.)", [], "mod"), ("고", "and / quote", [], "conn"),
        ("며", "and / while", [], "conn"), ("거나", "or", [], "conn")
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
                        kind: "protected", raw: seg, startUtf16: basePos, endUtf16: basePos + (seg as NSString).length))
                continue
            }
            for (v, relStart) in GrammarTextHelpers.utf16Substrings(seg, regex: Self.tokenRegex) {
                if GrammarTextHelpers.isBlank(v) { continue }
                let st = basePos + relStart
                let en = st + (v as NSString).length
                if GrammarTextHelpers.matchesEntire(v, regex: Self.punctRegex) {
                    tokens.append(UniversalToken(kind: "punct", raw: v, startUtf16: st, endUtf16: en))
                } else if GrammarTextHelpers.matchesEntire(v, regex: Self.jamoRegex) {
                    tokens.append(emitJamoToken(v, start: st, end: en, flags: &flags))
                } else if GrammarTextHelpers.matchesEntire(v, regex: Self.hangulRegex) {
                    let entry = analyzeWord(v)
                    tokens.append(
                        UniversalToken(
                            kind: "word", raw: v, startUtf16: st, endUtf16: en, resolved: entry != nil, primary: entry))
                } else {
                    tokens.append(UniversalToken(kind: "other", raw: v, startUtf16: st, endUtf16: en))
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
        let levels = Set(
            tokens.compactMap { $0.primary?.features["speech"] }.filter { ["formal", "polite", "casual"].contains($0) })
        let constrs: [ClauseBracket]
        if levels.contains("formal") {
            constrs = [
                ClauseBracket(
                    type: "speech_level", shortLabel: "formal", label: "Formal polite (하십시오체)", surface: "습니다/ㅂ니다",
                    explanation: "Highest everyday Korean politeness level.")
            ]
        } else if levels.contains("polite") {
            constrs = [
                ClauseBracket(
                    type: "speech_level", shortLabel: "polite", label: "Friendly polite (해요체)", surface: "아요/어요/해요",
                    explanation: "Standard everyday polite register.")
            ]
        } else {
            constrs = []
        }
        let status = !flags.isEmpty ? "chat_slang_detected" : (levels.sorted().first ?? "neutral")
        return UniversalMessage(
            lang: "ko", isRtl: false, input: text, registerStatus: status,
            registerFlags: flags, phrases: phrases, constructions: constrs,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens),
            tokens: tokens
        )
    }

    private func emitJamoToken(_ v: String, start: Int, end: Int, flags: inout [UniversalRegisterFlag])
        -> UniversalToken
    {
        let chars = Array(v)
        let prefix = String(chars.prefix(2))
        let key = store.registerMarkers[prefix] != nil ? prefix : "\(chars[0])\(chars[0])"
        let rm = store.registerMarkers[key]
        if let rm {
            flags.append(
                UniversalRegisterFlag(
                    surface: v, variety: rm.variety, localForm: rm.localForm, stdEquiv: rm.stdEquiv, note: rm.note))
        }
        let entry = rm.map {
            UniversalEntry(
                surface: v, reading: "", shortGloss: $0.stdEquiv, senses: [$0.note],
                lemma: $0.stdEquiv, pos: "chat", subpos: "jamo",
                morphemes: [MorphemePiece(form: v, gloss: $0.stdEquiv, role: "slang")],
                features: ["register": "chat"], paradigm: [:], chars: [], extraNote: $0.note,
                cards: [], conceptIds: ["core:register"]
            )
        }
        return UniversalToken(
            kind: "word", raw: v, startUtf16: start, endUtf16: end,
            resolved: entry != nil, chatNotes: rm.map { [$0.note] } ?? [], primary: entry
        )
    }

    private func koLex(_ surf: String) -> [GrammarLexRow] {
        store.queryLex(
            """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf = ?
            ORDER BY CASE WHEN pos = 'pron' THEN 0 WHEN pos IN ('noun','verb','adj') THEN 1 ELSE 2 END, freq_rank ASC LIMIT 6
            """,
            bindings: [surf],
            cacheKey: "ko:\(surf)"
        )
    }

    private func koParadigm(_ lem: String) -> [String: String] {
        guard lem.hasSuffix("다") else { return [:] }
        var out: [String: String] = ["dict": lem]
        store.db.forEachRow(
            "SELECT surf, features FROM inflections WHERE lemma = ? AND pos IN ('verb','adj') LIMIT 180",
            bindings: [lem]
        ) { stmt in
            let sf = GrammarSQLiteConnection.columnText(stmt, 0)
            let ps = Set(GrammarSQLiteConnection.columnText(stmt, 1).split(separator: ";").map(String.init))
            if out["polite"] == nil && ps.contains("INFM") && ps.contains("POL") && ps.contains("PRS")
                && ps.contains("DECL")
            {
                out["polite"] = sf
            } else if out["formal"] == nil && ps.contains("FORM") && ps.contains("POL") && ps.contains("PRS")
                && ps.contains("DECL")
            {
                out["formal"] = sf
            } else if out["past"] == nil && ps.contains("INFM") && ps.contains("POL") && ps.contains("PST")
                && ps.contains("DECL")
            {
                out["past"] = sf
            } else if out["casual"] == nil && ps.contains("INFM") && !ps.contains("POL") && ps.contains("PRS")
                && ps.contains("DECL")
            {
                out["casual"] = sf
            }
        }
        return out
    }

    private func analyzeWord(_ raw: String) -> UniversalEntry? {
        if let sp = Self.standaloneParts[raw] {
            let stPos = raw == "이" ? "det" : "part"
            let sh = raw == "이" ? "this" : sp.gloss
            let cl = stPos == "part" ? [store.cards[sp.cardId]].compactMap { $0 } : []
            return UniversalEntry(
                surface: raw, reading: Self.romHangul(raw), shortGloss: sh, senses: [sp.note],
                lemma: raw, pos: stPos, subpos: stPos == "det" ? "det" : "particle",
                morphemes: [MorphemePiece(form: raw, gloss: sh, role: stPos)],
                features: stPos == "part" ? ["particle": raw] : [:], paradigm: [:], chars: [],
                extraNote: sp.note, cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: stPos, cards: cl, concepts: store.concepts,
                    extra: stPos == "part" ? ["core:postposition", "ko:batchim_allomorph"] : [])
            )
        }
        if let h = Self.homographs[raw] {
            let cl = [store.cards[h[5]]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: Self.romHangul(raw), shortGloss: h[1], senses: ["\(h[1]) + -\(h[3]) (\(h[4]))"],
                lemma: h[0], pos: h[2], subpos: "+\(h[3]) (\(h[4]))",
                morphemes: [
                    MorphemePiece(form: h[0], gloss: h[1], role: h[2]),
                    MorphemePiece(form: h[3], gloss: h[4], role: "particle")
                ],
                features: ["particle": h[3]], paradigm: [:], chars: [], extraNote: "\(h[0]) + -\(h[3]) (\(h[4])).",
                cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: h[2], cards: cl, concepts: store.concepts, extra: ["core:postposition", "ko:batchim_allomorph"]
                )
            )
        }
        if let cp = Self.curatedPos[raw] {
            return UniversalEntry(
                surface: raw, reading: Self.romHangul(raw), shortGloss: cp.gloss, senses: [cp.gloss],
                lemma: cp.lemma, pos: cp.pos, subpos: "",
                morphemes: [MorphemePiece(form: raw, gloss: cp.gloss, role: cp.pos)],
                features: [:], paradigm: [:], chars: [], extraNote: Self.soundNote(raw),
                cards: [],
                conceptIds: GrammarTextHelpers.collectConcepts(pos: cp.pos, cards: [], concepts: store.concepts)
            )
        }
        if let inflEntry = tryInflection(raw) { return inflEntry }
        if let lex = koLex(raw).first, !lex.shortGloss.lowercased().contains("-marked form") {
            return UniversalEntry(
                surface: raw, reading: lex.reading.isEmpty ? Self.romHangul(raw) : lex.reading,
                shortGloss: lex.shortGloss, senses: GrammarTextHelpers.splitPipe(lex.senses),
                lemma: lex.lemma, pos: lex.pos, subpos: "",
                morphemes: [MorphemePiece(form: raw, gloss: lex.shortGloss, role: lex.pos)],
                features: [:], paradigm: [:], chars: koHanja(lex.extraJson), extraNote: lex.preferredNote,
                cards: [],
                conceptIds: GrammarTextHelpers.collectConcepts(pos: lex.pos, cards: [], concepts: store.concepts),
                wiktUsageNotes: lex.usageNotes, wiktEtymology: lex.etymo
            )
        }
        return tryEndingOrParticleOrCompound(raw)
    }

    private func tryInflection(_ raw: String) -> UniversalEntry? {
        guard let infl = bestKoInfl(raw) else { return nil }
        let posOut = normalizedKoPos(infl)
        let base = koLex(infl.lemma).first
        let (fd, cl) = koInflFeatures(infl.features)
        let lbl = [fd["speech"], fd["tense"]].compactMap { $0 }.joined(separator: " · ")
        let g = base?.shortGloss ?? infl.lemma
        let note = [Self.soundNote(raw), base?.preferredNote ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")
        let paradigm = (posOut == "verb" || posOut == "adj") ? koParadigm(infl.lemma) : ["dict": infl.lemma]
        return UniversalEntry(
            surface: raw, reading: Self.romHangul(raw), shortGloss: g,
            senses: base.map { GrammarTextHelpers.splitPipe($0.senses) } ?? [infl.lemma],
            lemma: infl.lemma, pos: posOut, subpos: lbl,
            morphemes: [MorphemePiece(form: raw, gloss: lbl.isEmpty ? g : "\(g) (\(lbl))", role: posOut)],
            features: fd, paradigm: paradigm, chars: koHanja(base?.extraJson), extraNote: note, cards: cl,
            conceptIds: GrammarTextHelpers.collectConcepts(
                pos: posOut, cards: cl, concepts: store.concepts, extra: ["ko:eomi_ending", "ko:speech_levels"]),
            wiktUsageNotes: base?.usageNotes ?? "", wiktEtymology: base?.etymo ?? ""
        )
    }

    private func bestKoInfl(_ raw: String) -> GrammarInflRow? {
        store.queryInfl(raw).sorted { a, b in
            let rA = (a.features.contains("POL") ? 0 : 1, (a.pos == "verb" || a.pos == "adj") ? 0 : 1)
            let rB = (b.features.contains("POL") ? 0 : 1, (b.pos == "verb" || b.pos == "adj") ? 0 : 1)
            return rA < rB
        }.first
    }

    private func normalizedKoPos(_ infl: GrammarInflRow) -> String {
        if infl.features.hasPrefix("V.") || infl.features.hasPrefix("V;") { return "verb" }
        if infl.features.hasPrefix("ADJ.") || infl.features.hasPrefix("ADJ;") { return "adj" }
        return infl.pos
    }

    private func koInflFeatures(_ features: String) -> ([String: String], [UniversalCard]) {
        let parts = Set(features.split(separator: ";").map(String.init))
        var fd: [String: String] = [:]
        var cl: [UniversalCard] = []
        if parts.contains("FORM") && parts.contains("POL") {
            fd["speech"] = "formal"
            if let c = store.cards["ko:e:hapsyo"] { cl.append(c) }
        } else if parts.contains("INFM") && parts.contains("POL") {
            fd["speech"] = "polite"
            if let c = store.cards["ko:e:haeyo"] { cl.append(c) }
        } else if parts.contains("INFM") {
            fd["speech"] = "casual"
            if let c = store.cards["ko:e:banmal"] { cl.append(c) }
        }
        if parts.contains("PST") {
            fd["tense"] = "past"
            if let c = store.cards["ko:e:past"] { cl.append(c) }
        } else if parts.contains("FUT") {
            fd["tense"] = "future"
            if let c = store.cards["ko:e:fut"] { cl.append(c) }
        } else if parts.contains("PRS") {
            fd["tense"] = "present"
        }
        return (fd, cl)
    }

    private func tryEndingOrParticleOrCompound(_ raw: String) -> UniversalEntry? {
        for rule in Self.endings where raw.hasSuffix(rule.suf) && raw.count > rule.suf.count {
            let stem = String(raw.dropLast(rule.suf.count))
            for lem in endingLemmaCandidates(stem: stem, suf: rule.suf) {
                guard let base = koLex(lem).first else { continue }
                let cl = rule.cardIds.compactMap { store.cards[$0] }
                var exc = ["ko:eomi_ending"]
                if rule.speech == "polite" || rule.speech == "formal" { exc.append("ko:speech_levels") }
                return UniversalEntry(
                    surface: raw, reading: Self.romHangul(raw), shortGloss: base.shortGloss,
                    senses: GrammarTextHelpers.splitPipe(base.senses), lemma: lem, pos: base.pos, subpos: rule.gloss,
                    morphemes: [
                        MorphemePiece(form: stem, gloss: base.shortGloss, role: "stem"),
                        MorphemePiece(form: rule.suf, gloss: rule.gloss, role: "ending")
                    ],
                    features: ["ending": rule.gloss, "speech": rule.speech], paradigm: ["dict": lem],
                    chars: koHanja(base.extraJson), extraNote: "\(lem) + -\(rule.suf)", cards: cl,
                    conceptIds: GrammarTextHelpers.collectConcepts(
                        pos: base.pos, cards: cl, concepts: store.concepts, extra: exc)
                )
            }
        }
        if let mod = tryBatchimModifier(raw) { return mod }
        if let part = tryAttachedParticle(raw) { return part }
        return tryCompound(raw)
    }

    private static let hadaPrefixes = ["했", "해요", "해서", "하는", "한다"]
    private static let doedaPrefixes = ["되었", "된다", "되는"]

    private func endingLemmaCandidates(stem: String, suf: String) -> [String] {
        if suf == "한" || suf == "할" || Self.hadaPrefixes.contains(where: { suf.hasPrefix($0) }) {
            return ["\(stem)하다", stem]
        }
        if suf == "된" || suf == "될" || Self.doedaPrefixes.contains(where: { suf.hasPrefix($0) }) {
            return ["\(stem)되다", "\(stem)하다", stem]
        }
        if suf == "이다" || suf == "인" || suf == "이라고" { return [stem] }
        if suf == "라고" || suf == "다고" { return [stem, "\(stem)다"] }
        var out = ["\(stem)다"]
        if let lastChar = stem.last, let s = Self.decompSyl(lastChar) {
            let prefix = String(stem.dropLast())
            if s.2 == 8 { out.append(prefix + Self.compSyl(s.0, s.1, 7) + "다") }
            if s.2 == 17 { out.append(prefix + Self.compSyl(s.0, s.1, 0) + "다") }
            if (s.1 == 0 || s.1 == 4) && s.2 == 0 { out.append(prefix + Self.compSyl(s.0, 18, 0) + "다") }
        }
        if stem.hasSuffix("해") || stem.hasSuffix("하") || stem.hasSuffix("했") {
            out.append(String(stem.dropLast()) + "하다")
        }
        return out
    }

    private func tryBatchimModifier(_ raw: String) -> UniversalEntry? {
        guard let last = raw.last, let ls = Self.decompSyl(last), ls.2 == 4 || ls.2 == 8 else { return nil }
        let baseStem = String(raw.dropLast()) + Self.compSyl(ls.0, ls.1, 0)
        let isFut = ls.2 == 8
        for lem in ["\(baseStem)다", "\(baseStem)르다"] {
            guard let base = koLex(lem).first, base.pos == "verb" || base.pos == "adj" else { continue }
            let modSuf = isFut ? "ㄹ" : "ㄴ"
            let modGloss = isFut ? "fut. mod. (-ㄹ)" : "mod. (-ㄴ)"
            let cl = isFut ? [store.cards["ko:e:fut"]].compactMap { $0 } : []
            return UniversalEntry(
                surface: raw, reading: Self.romHangul(raw), shortGloss: base.shortGloss,
                senses: GrammarTextHelpers.splitPipe(base.senses), lemma: lem, pos: base.pos, subpos: modGloss,
                morphemes: [
                    MorphemePiece(form: baseStem, gloss: base.shortGloss, role: "stem"),
                    MorphemePiece(form: modSuf, gloss: modGloss, role: "ending")
                ],
                features: ["ending": modGloss, "speech": "mod"], paradigm: ["dict": lem],
                chars: koHanja(base.extraJson), extraNote: "\(lem) + -\(modSuf) (\(modGloss))", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: base.pos, cards: cl, concepts: store.concepts,
                    extra: ["ko:eomi_ending", "ko:batchim_allomorph"])
            )
        }
        return nil
    }

    private func tryAttachedParticle(_ raw: String) -> UniversalEntry? {
        let chars = Array(raw)
        if chars.count == 2 && chars[0] == "저" && "는를도만의랑".contains(chars[1]) {
            let ps = String(chars[1])
            let pi = store.koParticles.first { $0.surface == ps }
            let cl = [pi.flatMap { store.cards[$0.cardId] }].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: Self.romHangul(raw), shortGloss: "I (humble)",
                senses: ["I, me (humble/polite 1st-person pronoun)"], lemma: "저", pos: "pron",
                subpos: "+\(ps) (\(pi?.gloss ?? ps))",
                morphemes: [
                    MorphemePiece(form: "저", gloss: "I (humble)", role: "pron"),
                    MorphemePiece(form: ps, gloss: pi?.gloss ?? ps, role: "particle")
                ],
                features: ["particle": ps], paradigm: [:], chars: [],
                extraNote: "Humble 1st-person pronoun used in polite/formal Korean.", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "pron", cards: cl, concepts: store.concepts,
                    extra: ["core:postposition", "ko:batchim_allomorph"])
            )
        }
        for (pSurf, pGloss, cid) in store.koParticles where raw.hasSuffix(pSurf) && raw.count > pSurf.count {
            let stem = String(raw.dropLast(pSurf.count))
            guard let base = koLex(stem).first else { continue }
            let cl = [store.cards[cid]].compactMap { $0 }
            return UniversalEntry(
                surface: raw, reading: Self.romHangul(raw), shortGloss: base.shortGloss,
                senses: GrammarTextHelpers.splitPipe(base.senses), lemma: stem, pos: base.pos,
                subpos: "+\(pSurf) (\(pGloss))",
                morphemes: [
                    MorphemePiece(form: stem, gloss: base.shortGloss, role: base.pos),
                    MorphemePiece(form: pSurf, gloss: pGloss, role: "particle")
                ],
                features: ["particle": pSurf], paradigm: [:], chars: koHanja(base.extraJson),
                extraNote: base.preferredNote,
                cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: base.pos, cards: cl, concepts: store.concepts,
                    extra: ["core:postposition", "ko:batchim_allomorph"]),
                wiktUsageNotes: base.usageNotes, wiktEtymology: base.etymo
            )
        }
        return nil
    }

    private func tryCompound(_ raw: String) -> UniversalEntry? {
        var cands: [(body: String, pSurf: String, pGloss: String, cid: String)] = [(raw, "", "", "")]
        for (pSurf, pGloss, cid) in store.koParticles where raw.hasSuffix(pSurf) && raw.count - pSurf.count >= 4 {
            cands.append((String(raw.dropLast(pSurf.count)), pSurf, pGloss, cid))
        }
        for cand in cands {
            guard let pieces = splitCompound(cand.body) else { continue }
            var morphs = pieces.map { MorphemePiece(form: $0.0, gloss: $0.1.shortGloss, role: $0.1.pos) }
            if !cand.pSurf.isEmpty {
                morphs.append(MorphemePiece(form: cand.pSurf, gloss: cand.pGloss, role: "particle"))
            }
            let cl = cand.cid.isEmpty ? [] : [store.cards[cand.cid]].compactMap { $0 }
            let short =
                pieces.count == 2
                ? "\(pieces[0].1.shortGloss) + \(pieces[1].1.shortGloss)" : pieces[pieces.count - 1].1.shortGloss
            var feats = ["compound": "yes"]
            if !cand.pSurf.isEmpty { feats["particle"] = cand.pSurf }
            return UniversalEntry(
                surface: raw, reading: Self.romHangul(raw), shortGloss: String(short.prefix(18)),
                senses: pieces.map { "\($0.0): \($0.1.shortGloss)" }, lemma: cand.body, pos: "noun",
                subpos: cand.pSurf.isEmpty ? "compound" : "compound +\(cand.pSurf)", morphemes: morphs,
                features: feats, paradigm: [:],
                chars: Array(pieces.flatMap { koHanja($0.1.extraJson) }.prefix(6)),
                extraNote: "Compound: \(pieces.map(\.0).joined(separator: " + "))", cards: cl,
                conceptIds: GrammarTextHelpers.collectConcepts(
                    pos: "noun", cards: cl, concepts: store.concepts,
                    extra: cand.pSurf.isEmpty ? [] : ["core:postposition"])
            )
        }
        return nil
    }

    private func splitCompound(_ body: String) -> [(String, GrammarLexRow)]? {
        let chars = Array(body)
        let n = chars.count
        guard (4...14).contains(n) else { return nil }
        var dpScore = Array(repeating: -1e9, count: n + 1)
        var dpPrev = Array(repeating: -1, count: n + 1)
        var dpSub = Array<String?>(repeating: nil, count: n + 1)
        var dpRow = Array<GrammarLexRow?>(repeating: nil, count: n + 1)
        dpScore[0] = 0.0
        for i in 0..<n where dpScore[i] > -1e8 {
            guard n - i >= 2 else { continue }
            for length in stride(from: min(6, n - i), through: 2, by: -1) {
                let sub = String(chars[i..<(i + length)])
                guard
                    let top = koLex(sub).first(where: {
                        ["noun", "propn", "adj", "counter"].contains($0.pos)
                            && !$0.shortGloss.lowercased().contains("marked form")
                    })
                else { continue }
                let sc = Double(length * length) * 2.0 - (top.freqRank < 30_000 ? 0.5 : 2.0)
                if dpScore[i] + sc > dpScore[i + length] {
                    dpScore[i + length] = dpScore[i] + sc
                    dpPrev[i + length] = i
                    dpSub[i + length] = sub
                    dpRow[i + length] = top
                }
            }
        }
        guard dpScore[n] > -1e8 else { return nil }
        var out: [(String, GrammarLexRow)] = []
        var cur = n
        while cur > 0 {
            let p = dpPrev[cur]
            guard p >= 0, let s = dpSub[cur], let r = dpRow[cur] else { return nil }
            out.append((s, r))
            cur = p
        }
        out.reverse()
        return (2...4).contains(out.count) ? out : nil
    }

    private func koHanja(_ extraJson: String?) -> [CharBreakdown] {
        guard let extraJson, !extraJson.isEmpty, extraJson != "{}" else { return [] }
        let h = GrammarTextHelpers.jsonString(GrammarTextHelpers.jsonDict(extraJson), key: "hanja")
        return h.unicodeScalars.filter { (0x4E00...0x9FFF).contains($0.value) }.compactMap {
            store.queryChar(String($0))
        }
    }

    static func romHangul(_ text: String) -> String {
        let chars = Array(text)
        var syls: [(Int, Int, Int)?] = chars.map(decompSyl)
        var out = ""
        for i in chars.indices {
            guard let s = syls[i] else {
                out.append(chars[i])
                continue
            }
            let onset = s.0 <= -100 ? (liaison[-s.0 - 100] ?? "") : cho[s.0]
            if s.2 != 0, i + 1 < syls.count, let nx = syls[i + 1], nx.0 == 11, liaison[s.2] != nil {
                out.append(onset + jung[s.1])
                syls[i + 1] = (-100 - s.2, nx.1, nx.2)
            } else {
                out.append(onset + jung[s.1] + jong[s.2])
            }
        }
        return out
    }

    private static func decompSyl(_ c: Character) -> (Int, Int, Int)? {
        guard c.unicodeScalars.count == 1, let v = c.unicodeScalars.first?.value else { return nil }
        let cd = Int(v) - 0xAC00
        guard (0...11_171).contains(cd) else { return nil }
        return (cd / 588, (cd % 588) / 28, cd % 28)
    }

    private static func compSyl(_ cho: Int, _ jung: Int, _ jong: Int) -> String {
        guard let scalar = Unicode.Scalar(0xAC00 + (cho * 21 + jung) * 28 + jong) else { return "" }
        return String(scalar)
    }

    private static func soundNote(_ word: String) -> String {
        let syls = word.map(decompSyl)
        guard syls.count >= 2 else { return "" }
        for i in 0..<(syls.count - 1) {
            guard let a = syls[i], let b = syls[i + 1] else { continue }
            let ja = a.2, cb = b.0, vb = b.1
            if [1, 2, 24, 7, 19, 20, 22, 23, 25, 27, 17, 26].contains(ja) && (cb == 2 || cb == 6) {
                return "Nasal assimilation before ㄴ/ㅁ (-ㅂ니-→[mn], -ㅆ는-→[nn])."
            }
            if ([6, 15, 27].contains(ja) && [0, 3, 12].contains(cb)) || ([1, 7, 17, 22].contains(ja) && cb == 18) {
                return "ㅎ-aspiration merges consonant + ㅎ into ㅋ/ㅌ/ㅊ/ㅍ."
            }
            if (ja == 7 || ja == 25) && cb == 11 && vb == 20 {
                return "Palatalization: final ㄷ/ㅌ before 이 softens to [ji]/[chi]."
            }
            if (ja == 4 && cb == 5) || (ja == 8 && cb == 2) {
                return "Lateralization: ㄴ and ㄹ assimilate to [l-l]."
            }
        }
        return ""
    }
}
