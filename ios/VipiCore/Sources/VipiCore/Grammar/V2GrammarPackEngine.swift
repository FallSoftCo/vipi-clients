import Foundation
import SQLite3

protocol V2GrammarAnalyzing {
    func explain(_ text: String) -> UniversalMessage
}

struct V2RawPiece: Sendable {
    let kind: String
    let raw: String
    let startUtf16: Int
    let endUtf16: Int
}

struct V2PhrasalRule: Sendable {
    let partWords: [String]
    let isSeparable: Bool
    let gloss: String
    let cardId: String
}

struct V2NotesConcepts: Sendable {
    let usageNotes: String
    let extraNote: String
    let registerTag: String
    let conceptPos: String?
    let extraConcepts: [String]

    init(
        usageNotes: String = "",
        extraNote: String = "",
        registerTag: String = "",
        conceptPos: String? = nil,
        extraConcepts: [String] = []
    ) {
        self.usageNotes = usageNotes
        self.extraNote = extraNote
        self.registerTag = registerTag
        self.conceptPos = conceptPos
        self.extraConcepts = extraConcepts
    }
}

struct V2EntrySpec: Sendable {
    let surface: String
    let lemma: String
    let pos: String
    let shortGloss: String
    let senses: [String]
    let cards: [UniversalCard]
    let reading: String
    let subpos: String
    let morphemes: [MorphemePiece]?
    let features: [String: String]
    let paradigm: [String: String]
    let meta: V2NotesConcepts

    init(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: [String],
        cards: [UniversalCard],
        reading: String = "",
        subpos: String = "",
        morphemes: [MorphemePiece]? = nil,
        features: [String: String] = [:],
        paradigm: [String: String] = [:],
        meta: V2NotesConcepts = V2NotesConcepts()
    ) {
        self.surface = surface
        self.lemma = lemma
        self.pos = pos
        self.shortGloss = shortGloss
        self.senses = senses
        self.cards = cards
        self.reading = reading
        self.subpos = subpos
        self.morphemes = morphemes
        self.features = features
        self.paradigm = paradigm
        self.meta = meta
    }
}

/// Shared reusable `vipi-grammar-db-2` SQLite query helper, UTF-16 protected-span tokenizer,
/// phrase matcher, and concept-graph entry builder for Wave 3+ Swift 6 grammar analyzers.
final class V2GrammarPackHelper {
    let store: GrammarV2PackStore
    let isRtl: Bool
    let paradigmCache = GrammarLRUCache<String, [String: String]>(capacity: 1024)
    private let inflFreqCache = GrammarLRUCache<String, [GrammarInflRow]>(capacity: 1024)
    private let hasIsColloquialColumn: Bool
    private let hasUsageNotesColumn: Bool
    private let hasReadingNormColumn: Bool
    private let hasWordFreqTable: Bool

    init(store: GrammarV2PackStore, isRtl: Bool) {
        self.store = store
        self.isRtl = isRtl
        self.hasIsColloquialColumn = Self.detectColumn(db: store.db, table: "lexicon", column: "is_colloquial")
        self.hasUsageNotesColumn = Self.detectColumn(db: store.db, table: "lexicon", column: "usage_notes")
        self.hasReadingNormColumn = Self.detectColumn(db: store.db, table: "lexicon", column: "reading_norm")
        self.hasWordFreqTable = store.db.hasTable("word_freq")
    }

    var lang: String { store.lang }

    func buildEntry(_ spec: V2EntrySpec) -> UniversalEntry {
        let morphs = spec.morphemes ?? [MorphemePiece(form: spec.surface, gloss: spec.shortGloss, role: spec.pos)]
        let cids = GrammarTextHelpers.collectConcepts(
            pos: spec.meta.conceptPos ?? spec.pos,
            cards: spec.cards,
            concepts: store.concepts,
            extra: spec.meta.extraConcepts
        )
        return UniversalEntry(
            surface: spec.surface,
            reading: spec.reading,
            shortGloss: spec.shortGloss,
            senses: spec.senses,
            lemma: spec.lemma,
            pos: spec.pos,
            subpos: spec.subpos,
            morphemes: morphs,
            features: spec.features,
            paradigm: spec.paradigm,
            chars: [],
            extraNote: spec.meta.extraNote,
            cards: spec.cards,
            conceptIds: cids,
            wiktUsageNotes: spec.meta.usageNotes,
            registerTag: spec.meta.registerTag
        )
    }

    func cardsForIds(_ ids: [String]) -> [UniversalCard] {
        var out: [UniversalCard] = []
        var seen = Set<String>()
        for id in ids where !id.isEmpty && seen.insert(id).inserted {
            if let c = store.cards[id] { out.append(c) }
        }
        return out
    }

    func cards(_ ids: String...) -> [UniversalCard] {
        cardsForIds(ids)
    }

    func queryLexEn(_ norm: String) -> [GrammarLexRow] {
        let collOrder = hasIsColloquialColumn ? "is_colloquial ASC, " : ""
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY
              CASE WHEN short_gloss LIKE 'The name of%' OR short_gloss LIKE 'letter %' THEN 2 ELSE 0 END,
              \(collOrder)freq_rank ASC, rowid ASC
            LIMIT 12
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "en:\(norm)")
    }

    func queryLexIt(_ norm: String) -> [GrammarLexRow] {
        let collOrder = hasIsColloquialColumn ? "is_colloquial ASC, " : ""
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY
              CASE WHEN short_gloss LIKE 'The name of%' OR short_gloss LIKE 'letter %' THEN 2 ELSE 0 END,
              CASE WHEN pos IN ('prep','det','pron','conj','part') AND freq_rank <= 600 THEN 0 ELSE 1 END,
              \(collOrder)freq_rank ASC
            LIMIT 10
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "it:\(norm)")
    }

    func queryLexRtlOrIndic(_ norm: String, includeDet: Bool) -> [GrammarLexRow] {
        let closedSet = includeDet ? "('prep','pron','conj','part','adv','det')" : "('prep','pron','conj','part','adv')"
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY
              CASE WHEN short_gloss LIKE 'letter %' OR short_gloss LIKE '% letter%' THEN 2 ELSE 0 END,
              CASE WHEN pos IN \(closedSet) AND freq_rank <= 900 THEN 0 ELSE 1 END,
              freq_rank ASC
            LIMIT 10
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "\(lang):\(norm)")
    }

    func queryLexWave4(_ norm: String, closedFreqCap: Int = 700, useColloquialOrder: Bool = false) -> [GrammarLexRow] {
        let collOrder = (useColloquialOrder && hasIsColloquialColumn) ? "is_colloquial ASC, " : ""
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY
              CASE WHEN short_gloss LIKE 'The name of%' OR short_gloss LIKE 'letter %' THEN 2 ELSE 0 END,
              CASE WHEN pos IN ('prep','det','pron','conj','part') AND freq_rank <= \(closedFreqCap) THEN 0 ELSE 1 END,
              \(collOrder)freq_rank ASC
            LIMIT 10
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "\(lang):\(closedFreqCap):\(useColloquialOrder):\(norm)")
    }

    func queryLexWave5(_ norm: String) -> [GrammarLexRow] {
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY freq_rank ASC, rowid ASC
            LIMIT 10
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "w5:\(lang):\(norm)")
    }

    func queryLexSea(_ norm: String) -> [GrammarLexRow] {
        let usageOrder = hasUsageNotesColumn ? "CASE WHEN usage_notes != '' THEN 0 ELSE 1 END, " : ""
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY
              \(usageOrder)CASE WHEN pos IN ('noun','verb','adj') THEN 0 ELSE 1 END,
              freq_rank ASC
            LIMIT 8
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "sea:\(lang):\(norm)")
    }

    func queryLexByReadingNorm(_ norm: String) -> [GrammarLexRow] {
        guard hasReadingNormColumn else { return [] }
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE reading_norm = ?
            ORDER BY freq_rank ASC
            LIMIT 5
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "rn:\(lang):\(norm)")
    }

    func queryLexWave6(_ norm: String, closedFreqCap: Int = 0) -> [GrammarLexRow] {
        let closedOrder =
            closedFreqCap > 0
            ? "CASE WHEN pos IN ('prep','conj','pron','det','part') AND freq_rank <= \(closedFreqCap) THEN 0 ELSE 1 END, "
            : ""
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY
              CASE WHEN short_gloss LIKE 'letter %' OR short_gloss LIKE 'The % letter%' THEN 2 ELSE 0 END,
              \(closedOrder)freq_rank ASC
            LIMIT 10
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "w6:\(lang):\(closedFreqCap):\(norm)")
    }

    func queryLexThai(_ surf: String) -> [GrammarLexRow] {
        let usageOrder = hasUsageNotesColumn ? "CASE WHEN usage_notes != '' THEN 0 ELSE 1 END, " : ""
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf = ?
            ORDER BY
              \(usageOrder)CASE WHEN pos IN ('part','aux','prep','conj','conj_sub','pron','det','classifier') AND freq_rank <= 2000 THEN 0 ELSE 1 END,
              freq_rank ASC
            LIMIT 6
            """
        return store.queryLex(sql, bindings: [surf], cacheKey: "th:\(surf)")
    }

    func queryLexIndic(_ norm: String, closedFreqCap: Int = 1200) -> [GrammarLexRow] {
        let cap = closedFreqCap >= 1500 ? 1500 : 1200
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY
              CASE WHEN short_gloss LIKE 'letter %' OR short_gloss LIKE '% letter%' THEN 2 ELSE 0 END,
              CASE WHEN pos IN ('prep','pron','conj','part','adv','det') AND freq_rank <= \(cap) THEN 0 ELSE 1 END,
              freq_rank ASC
            LIMIT 10
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "ind:\(lang):\(cap):\(norm)")
    }

    func queryLexWave7(_ norm: String, limit: Int = 8, matchTheLetter: Bool = true) -> [GrammarLexRow] {
        let effLimit = limit >= 10 ? 10 : 8
        let letterCond =
            matchTheLetter
            ? "short_gloss LIKE 'letter %' OR short_gloss LIKE 'The % letter%'"
            : "short_gloss LIKE 'letter %'"
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY
              CASE WHEN \(letterCond) THEN 2 ELSE 0 END,
              freq_rank ASC
            LIMIT \(effLimit)
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "w7:\(lang):\(effLimit):\(matchTheLetter):\(norm)")
    }

    func queryLexSimple(_ norm: String, limit: Int = 6) -> [GrammarLexRow] {
        let effLimit = limit >= 8 ? 8 : 6
        let sql = """
            SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
            FROM lexicon WHERE surf_norm = ?
            ORDER BY freq_rank ASC
            LIMIT \(effLimit)
            """
        return store.queryLex(sql, bindings: [norm], cacheKey: "smp:\(lang):\(effLimit):\(norm)")
    }

    func loadSurfMinFreqRanks() -> [String: Int] {
        var out: [String: Int] = [:]
        out.reserveCapacity(4096)
        store.db.forEachRow("SELECT surf, MIN(freq_rank) FROM lexicon GROUP BY surf") { stmt in
            let s = GrammarSQLiteConnection.columnText(stmt, 0)
            if !s.isEmpty {
                out[s] = GrammarSQLiteConnection.columnInt(stmt, 1)
            }
        }
        return out
    }

    func loadSingleWordKnownRoots(includeInflectionLemmas: Bool = false) -> Set<String> {
        var out = Set<String>()
        out.reserveCapacity(4096)
        store.db.forEachRow("SELECT DISTINCT surf_norm FROM lexicon WHERE surf_norm NOT LIKE '% %'") { stmt in
            let v = GrammarSQLiteConnection.columnText(stmt, 0)
            if !v.isEmpty { out.insert(v) }
        }
        if includeInflectionLemmas {
            store.db.forEachRow("SELECT DISTINCT lemma FROM inflections") { stmt in
                let v = GrammarSQLiteConnection.columnText(stmt, 0).lowercased()
                if !v.isEmpty { out.insert(v) }
            }
        }
        return out
    }

    func loadMultiWordLexiconNorms() -> Set<String> {
        var out = Set<String>()
        out.reserveCapacity(2048)
        store.db.forEachRow("SELECT DISTINCT surf_norm FROM lexicon WHERE surf_norm LIKE '% %'") { stmt in
            let v = GrammarSQLiteConnection.columnText(stmt, 0)
            if !v.isEmpty { out.insert(v) }
        }
        return out
    }

    func queryInflByFreq(_ norm: String, limit: Int = 18) -> [GrammarInflRow] {
        guard hasWordFreqTable else { return queryInfl(norm, limit: limit) }
        let effLimit = limit >= 18 ? 18 : 16
        return inflFreqCache.getOrLoad("\(effLimit):\(norm)") {
            let sql = """
                SELECT i.surf, i.lemma, i.pos, i.features
                FROM inflections i
                LEFT JOIN word_freq w ON w.word_norm = lower(i.lemma)
                WHERE i.surf_norm = ?
                ORDER BY COALESCE(w.rank, 999999) ASC
                LIMIT \(effLimit)
                """
            var out: [GrammarInflRow] = []
            store.db.forEachRow(sql, bindings: [norm]) { stmt in
                out.append(
                    GrammarInflRow(
                        surf: GrammarSQLiteConnection.columnText(stmt, 0),
                        lemma: GrammarSQLiteConnection.columnText(stmt, 1),
                        pos: GrammarSQLiteConnection.columnText(stmt, 2),
                        features: GrammarSQLiteConnection.columnText(stmt, 3)
                    )
                )
            }
            return out
        }
    }

    func loadOrderedSepPrefixes() -> [String] {
        store.db.queryStrings("SELECT surface FROM morph_rules WHERE kind='sep_prefix' ORDER BY priority ASC")
            .filter { !$0.isEmpty }
    }

    func queryInfl(_ norm: String, limit: Int = 16) -> [GrammarInflRow] {
        store.queryInfl(norm, byNorm: true, limit: limit)
    }

    func queryInflIt(_ norm: String) -> [GrammarInflRow] {
        let sql = """
            SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ?
            ORDER BY CASE WHEN pos = 'verb' AND (lemma LIKE '%are' OR lemma LIKE '%ere' OR lemma LIKE '%ire' OR lemma LIKE '%rre') THEN 0 ELSE 1 END
            LIMIT 20
            """
        var out: [GrammarInflRow] = []
        store.db.forEachRow(sql, bindings: [norm]) { stmt in
            out.append(
                GrammarInflRow(
                    surf: GrammarSQLiteConnection.columnText(stmt, 0),
                    lemma: GrammarSQLiteConnection.columnText(stmt, 1),
                    pos: GrammarSQLiteConnection.columnText(stmt, 2),
                    features: GrammarSQLiteConnection.columnText(stmt, 3)
                )
            )
        }
        return out
    }

    func queryVerbInflections(_ lemma: String, limit: Int = 40) -> [(surf: String, features: String)] {
        let sql =
            limit > 0
            ? "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb' LIMIT \(limit)"
            : "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb'"
        var out: [(String, String)] = []
        store.db.forEachRow(sql, bindings: [lemma]) { stmt in
            out.append((GrammarSQLiteConnection.columnText(stmt, 0), GrammarSQLiteConnection.columnText(stmt, 1)))
        }
        return out
    }

    func firstUsageNote(_ rows: [GrammarLexRow]) -> String {
        rows.first(where: { !$0.usageNotes.isEmpty })?.usageNotes ?? ""
    }

    func loadEnPhrasalRules() -> [String: [V2PhrasalRule]] {
        guard Self.detectColumn(db: store.db, table: "morph_rules", column: "attaches_to") else { return [:] }
        var out: [String: [V2PhrasalRule]] = [:]
        store.db.forEachRow(
            "SELECT kind, surface, attaches_to, gloss, card_id FROM morph_rules WHERE kind IN ('phrasal_sep','phrasal_insep') ORDER BY priority ASC"
        ) { stmt in
            let kind = GrammarSQLiteConnection.columnText(stmt, 0)
            let partWords = GrammarSQLiteConnection.columnText(stmt, 1)
                .split(whereSeparator: \.isWhitespace)
                .map(String.init)
            let verbLem = GrammarSQLiteConnection.columnText(stmt, 2)
            if !partWords.isEmpty && !verbLem.isEmpty {
                let rule = V2PhrasalRule(
                    partWords: partWords,
                    isSeparable: kind == "phrasal_sep",
                    gloss: GrammarSQLiteConnection.columnText(stmt, 3),
                    cardId: GrammarSQLiteConnection.columnText(stmt, 4)
                )
                out[verbLem, default: []].append(rule)
            }
        }
        return out
    }

    func loadFaStemRules(foldFn: (String) -> String) -> (pres: [String: String], past: [String: String]) {
        guard Self.detectColumn(db: store.db, table: "morph_rules", column: "adds") else { return ([:], [:]) }
        var pres: [String: String] = [:]
        var past: [String: String] = [:]
        store.db.forEachRow("SELECT kind, surface, adds FROM morph_rules WHERE kind IN ('pres_stem', 'past_stem')") {
            stmt in
            let kind = GrammarSQLiteConnection.columnText(stmt, 0)
            let sn = foldFn(GrammarSQLiteConnection.columnText(stmt, 1))
            let lem = GrammarSQLiteConnection.columnText(stmt, 2)
            guard !sn.isEmpty && !lem.isEmpty else { return }
            if kind == "pres_stem" && pres[sn] == nil {
                pres[sn] = lem
            } else if kind == "past_stem" && past[sn] == nil {
                past[sn] = lem
            }
        }
        return (pres, past)
    }

    func scanProtectedAndChunks(
        _ text: String,
        classifySegment: (String, Int) -> [V2RawPiece]
    ) -> [V2RawPiece] {
        var out: [V2RawPiece] = []
        for (isProt, seg, baseStart) in GrammarTextHelpers.splitProtected(text) {
            if isProt {
                out.append(
                    V2RawPiece(
                        kind: "protected", raw: seg, startUtf16: baseStart, endUtf16: baseStart + seg.utf16.count))
            } else {
                out.append(contentsOf: classifySegment(seg, baseStart))
            }
        }
        return out
    }

    func scanStandardChunks(
        _ text: String,
        chunkRegex: NSRegularExpression,
        classifyChunk: (String, Int, Int) -> [V2RawPiece]
    ) -> [V2RawPiece] {
        scanProtectedAndChunks(text) { seg, baseStart in
            let ns = seg as NSString
            guard ns.length > 0 else { return [] }
            var pieces: [V2RawPiece] = []
            for m in chunkRegex.matches(in: seg, range: NSRange(location: 0, length: ns.length)) {
                let v = ns.substring(with: m.range)
                let st = baseStart + m.range.location
                let en = st + m.range.length
                if !GrammarTextHelpers.isBlank(v) {
                    pieces.append(contentsOf: classifyChunk(v, st, en))
                }
            }
            return pieces
        }
    }

    func buildNumberToken(
        _ piece: V2RawPiece,
        asciiVal: String,
        cardId: String,
        includeReading: Bool = false
    ) -> UniversalToken {
        let entry = buildEntry(
            V2EntrySpec(
                surface: piece.raw,
                lemma: piece.raw,
                pos: "num",
                shortGloss: asciiVal,
                senses: ["number \(asciiVal)"],
                cards: cardsForIds([cardId]),
                reading: includeReading ? asciiVal : "",
                subpos: "digits",
                morphemes: [MorphemePiece(form: piece.raw, gloss: asciiVal, role: "num")]
            )
        )
        return UniversalToken(
            kind: "word",
            raw: piece.raw,
            startUtf16: piece.startUtf16,
            endUtf16: piece.endUtf16,
            resolved: true,
            primary: entry
        )
    }

    func isSentenceStart(_ tokens: [UniversalToken], endPuncts: Set<String>) -> Bool {
        guard let prev = tokens.last(where: { $0.kind != "other" }) else { return true }
        return prev.kind == "punct" && endPuncts.contains(prev.raw)
    }

    func prevResolvedWordPos(_ tokens: [UniversalToken]) -> String {
        tokens.last(where: { $0.kind == "word" })?.primary?.pos ?? ""
    }

    func matchPhrases(
        tokJoined: String,
        rawJoined: String = "",
        rawSubstringMatch: Bool = false
    ) -> [UniversalPhrase] {
        let paddedTok = " \(tokJoined) "
        let paddedRaw = rawJoined.isEmpty ? "" : " \(rawJoined) "
        return store.phrases.compactMap { rule in
            let pat = rule.patternNorm
            let matched =
                paddedTok.contains(" \(pat) ")
                || (!paddedRaw.isEmpty && paddedRaw.contains(" \(pat) "))
                || (rawSubstringMatch && !rawJoined.isEmpty && rawJoined.contains(pat))
            guard matched else { return nil }
            return UniversalPhrase(
                phraseId: rule.phraseId,
                displayForm: rule.displayForm,
                meaning: rule.meaning,
                explanation: rule.explanation
            )
        }
    }

    func assembleMessage(
        input: String,
        registerStatus: String,
        registerFlags: [UniversalRegisterFlag],
        phrases: [UniversalPhrase],
        constructions: [ClauseBracket],
        tokens: [UniversalToken]
    ) -> UniversalMessage {
        UniversalMessage(
            lang: lang,
            isRtl: isRtl,
            input: input,
            registerStatus: registerStatus,
            registerFlags: registerFlags,
            phrases: phrases,
            constructions: constructions,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens),
            tokens: tokens
        )
    }

    private static let archaicGlossRegex = try! NSRegularExpression(
        pattern:
            #"^(?:obsolete|archaic|dated|rare)\b|\b(?:obsolete spelling|obsolete form|archaic form|archaic spelling)\b|^the name of\b"#,
        options: [.caseInsensitive]
    )

    static func isArchaicOrObsoleteGloss(_ gloss: String) -> Bool {
        let clean = gloss.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return true }
        return containsMatch(clean, regex: archaicGlossRegex)
    }

    static func cleanPrimaryGloss(_ rawGloss: String, senses: String = "", maxLen: Int = 24) -> String {
        let trimmed = collapseWhitespace(rawGloss)
        let firstSense =
            senses.components(separatedBy: " | ")
            .map { collapseWhitespace($0) }
            .first { !$0.isEmpty && !isArchaicOrObsoleteGloss($0) } ?? ""
        let candidate: String
        if trimmed.isEmpty {
            candidate = firstSense
        } else if !firstSense.isEmpty,
            (15...20).contains(trimmed.count),
            firstSense.lowercased().hasPrefix(trimmed.lowercased()),
            firstSense.count > trimmed.count
        {
            candidate = firstSense
        } else {
            candidate = trimmed
        }
        guard !candidate.isEmpty else { return "" }
        let trimSet = CharacterSet(charactersIn: ",:- ")
        let clauseRaw =
            candidate.components(separatedBy: ";").first
            .flatMap { $0.components(separatedBy: " — ").first }
            .flatMap { $0.components(separatedBy: " (").first } ?? candidate
        let clause = clauseRaw.trimmingCharacters(in: trimSet)
        let resolved = clause.isEmpty ? candidate : clause
        if resolved.count <= maxLen { return resolved }
        let head = (resolved.components(separatedBy: ",").first ?? resolved).trimmingCharacters(in: .whitespaces)
        if head.count >= 2 && head.count <= maxLen { return head }
        let prefix = String(resolved.prefix(maxLen))
        if let spaceIdx = prefix.lastIndex(of: " ") {
            let cut = String(prefix[..<spaceIdx]).trimmingCharacters(in: trimSet)
            if !cut.isEmpty { return cut }
        }
        return resolved.split(separator: " ").first.map(String.init) ?? resolved
    }

    static func splitSenses(_ raw: String, limit: Int = 3) -> [String] {
        Array(raw.components(separatedBy: " | ").filter { !$0.isEmpty }.prefix(limit))
    }

    static func extractJsonField(_ extraJson: String, key: String) -> String {
        guard extraJson.hasPrefix("{") else { return "" }
        return GrammarTextHelpers.jsonString(GrammarTextHelpers.jsonDict(extraJson), key: key)
    }

    static func capitalizeFirst(_ text: String) -> String {
        guard let first = text.first else { return "" }
        return String(first).uppercased() + text.dropFirst()
    }

    static func extractSenseCount(_ extraJson: String) -> Int {
        guard extraJson.hasPrefix("{") else { return 1 }
        let dict = GrammarTextHelpers.jsonDict(extraJson)
        if let n = dict["sc"] as? Int { return n }
        if let n = dict["sc"] as? NSNumber { return n.intValue }
        return 1
    }

    static func stripNonSpacingMarks(_ text: String) -> String {
        let nfd = text.decomposedStringWithCanonicalMapping
        var scalars = String.UnicodeScalarView()
        for sc in nfd.unicodeScalars where sc.properties.generalCategory != .nonspacingMark {
            scalars.append(sc)
        }
        return String(scalars)
    }

    static func collapseWhitespace(_ text: String) -> String {
        text.split(whereSeparator: \.isWhitespace).joined(separator: " ")
    }

    static func isAsciiDigits(_ text: String) -> Bool {
        !text.isEmpty && text.utf8.allSatisfy { $0 >= 0x30 && $0 <= 0x39 }
    }

    static func scalarHasSuffix(_ text: String, _ suffix: String) -> Bool {
        let ts = text.unicodeScalars
        let ss = suffix.unicodeScalars
        guard ts.count >= ss.count else { return false }
        return ts.suffix(ss.count).elementsEqual(ss)
    }

    static func scalarStripSuffix(_ text: String, _ suffix: String, minStemScalars: Int = 1) -> String? {
        let ts = text.unicodeScalars
        let ss = suffix.unicodeScalars
        guard ts.count >= ss.count + minStemScalars, ts.suffix(ss.count).elementsEqual(ss) else {
            return nil
        }
        return String(ts.dropLast(ss.count))
    }

    static func scalarDropLast(_ text: String, _ k: Int) -> String {
        String(text.unicodeScalars.dropLast(k))
    }

    static func scalarDropFirst(_ text: String, _ k: Int) -> String {
        String(text.unicodeScalars.dropFirst(k))
    }

    static func scalarHasPrefix(_ text: String, _ prefix: String) -> Bool {
        let ts = text.unicodeScalars
        let ps = prefix.unicodeScalars
        guard ts.count >= ps.count else { return false }
        return ts.prefix(ps.count).elementsEqual(ps)
    }

    static func scalarStripPrefix(_ text: String, _ prefix: String, minStemScalars: Int = 1) -> String? {
        let ts = text.unicodeScalars
        let ps = prefix.unicodeScalars
        guard ts.count >= ps.count + minStemScalars, ts.prefix(ps.count).elementsEqual(ps) else {
            return nil
        }
        return String(ts.dropFirst(ps.count))
    }

    static func scalarPrefix(_ text: String, _ k: Int) -> String {
        String(text.unicodeScalars.prefix(k))
    }

    static func scalarSuffix(_ text: String, _ k: Int) -> String {
        String(text.unicodeScalars.suffix(k))
    }

    static func scalarReplace(_ text: String, of target: String, with replacement: String) -> String {
        let ts = Array(text.unicodeScalars)
        let pat = Array(target.unicodeScalars)
        guard !pat.isEmpty, ts.count >= pat.count else { return text }
        let rep = Array(replacement.unicodeScalars)
        var out: [Unicode.Scalar] = []
        out.reserveCapacity(ts.count)
        var i = 0
        while i < ts.count {
            if i + pat.count <= ts.count && ts[i..<(i + pat.count)].elementsEqual(pat) {
                out.append(contentsOf: rep)
                i += pat.count
            } else {
                out.append(ts[i])
                i += 1
            }
        }
        return String(String.UnicodeScalarView(out))
    }

    static func containsMatch(_ text: String, regex: NSRegularExpression) -> Bool {
        let len = (text as NSString).length
        guard len > 0 else { return false }
        return regex.firstMatch(in: text, range: NSRange(location: 0, length: len)) != nil
    }

    static func replaceAll(_ text: String, regex: NSRegularExpression, with template: String) -> String {
        let len = (text as NSString).length
        guard len > 0 else { return text }
        return regex.stringByReplacingMatches(
            in: text,
            range: NSRange(location: 0, length: len),
            withTemplate: template
        )
    }

    static func parseTableRows(_ raw: String) -> [[String]] {
        raw.split(separator: "\n", omittingEmptySubsequences: true).compactMap { lineSub in
            let line = lineSub.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !line.isEmpty else { return nil }
            return line.components(separatedBy: "|")
        }
    }

    static func parseFeatMap(_ raw: String) -> [String: String] {
        guard !raw.isEmpty else { return [:] }
        var out: [String: String] = [:]
        for pair in raw.split(separator: ",") {
            let kv = pair.split(separator: "=", maxSplits: 1)
            if kv.count == 2 {
                out[String(kv[0])] = String(kv[1])
            }
        }
        return out
    }

    private static func detectColumn(db: GrammarSQLiteConnection, table: String, column: String) -> Bool {
        var cols = Set<String>()
        db.forEachRow("PRAGMA table_info(\(table))") { stmt in
            if sqlite3_column_count(stmt) > 1 {
                cols.insert(GrammarSQLiteConnection.columnText(stmt, 1))
            }
        }
        return cols.contains(column)
    }

    static func beforeFirst(_ sep: Character, in text: String) -> String {
        guard let idx = text.firstIndex(of: sep) else { return text }
        return String(text[..<idx])
    }

    static func afterLast(_ sep: Character, in text: String) -> String {
        guard let idx = text.lastIndex(of: sep) else { return text }
        return String(text[text.index(after: idx)...])
    }
}

extension UniversalEntry {
    func replacing(
        surface: String? = nil,
        reading: String? = nil,
        shortGloss: String? = nil,
        senses: [String]? = nil,
        lemma: String? = nil,
        pos: String? = nil,
        subpos: String? = nil,
        morphemes: [MorphemePiece]? = nil,
        features: [String: String]? = nil,
        extraNote: String? = nil,
        cards: [UniversalCard]? = nil,
        conceptIds: [String]? = nil
    ) -> UniversalEntry {
        UniversalEntry(
            surface: surface ?? self.surface,
            reading: reading ?? self.reading,
            shortGloss: shortGloss ?? self.shortGloss,
            senses: senses ?? self.senses,
            lemma: lemma ?? self.lemma,
            pos: pos ?? self.pos,
            subpos: subpos ?? self.subpos,
            morphemes: morphemes ?? self.morphemes,
            features: features ?? self.features,
            paradigm: self.paradigm,
            chars: self.chars,
            extraNote: extraNote ?? self.extraNote,
            cards: cards ?? self.cards,
            conceptIds: conceptIds ?? self.conceptIds,
            root: self.root,
            rootSiblings: self.rootSiblings,
            altReadings: self.altReadings,
            sunMoonNote: self.sunMoonNote,
            dialectTag: self.dialectTag,
            wiktVerbInfo: self.wiktVerbInfo,
            wiktUsageNotes: self.wiktUsageNotes,
            wiktExample: self.wiktExample,
            wiktEtymology: self.wiktEtymology,
            plurals: self.plurals,
            registerTag: self.registerTag
        )
    }
}

extension UniversalToken {
    func replacing(primary: UniversalEntry?) -> UniversalToken {
        UniversalToken(
            kind: kind,
            raw: raw,
            startUtf16: startUtf16,
            endUtf16: endUtf16,
            resolved: primary != nil,
            chatNotes: chatNotes,
            primary: primary
        )
    }
}
