import Foundation
import SQLite3
import zlib

// MARK: - Bounded LRU Cache (strictly owned inside an actor / single thread)

final class GrammarLRUCache<Key: Hashable, Value> {
    private final class Node {
        let key: Key
        var value: Value
        var prev: Node?
        var next: Node?

        init(key: Key, value: Value) {
            self.key = key
            self.value = value
        }
    }

    let capacity: Int
    private var map: [Key: Node] = [:]
    private var head: Node?
    private var tail: Node?

    init(capacity: Int = 1024) {
        self.capacity = max(1, min(capacity, 1024))
    }

    var count: Int { map.count }

    func get(_ key: Key) -> Value? {
        guard let node = map[key] else { return nil }
        moveToHead(node)
        return node.value
    }

    func set(_ key: Key, value: Value) {
        if let existing = map[key] {
            existing.value = value
            moveToHead(existing)
            return
        }
        let node = Node(key: key, value: value)
        map[key] = node
        insertAtHead(node)
        if map.count > capacity, let evicted = tail {
            remove(evicted)
            map.removeValue(forKey: evicted.key)
        }
    }

    func getOrLoad(_ key: Key, load: () -> Value) -> Value {
        if let cached = get(key) { return cached }
        let loaded = load()
        set(key, value: loaded)
        return loaded
    }

    func removeAll() {
        map.removeAll()
        head = nil
        tail = nil
    }

    private func insertAtHead(_ node: Node) {
        node.prev = nil
        node.next = head
        head?.prev = node
        head = node
        if tail == nil { tail = node }
    }

    private func remove(_ node: Node) {
        let prev = node.prev
        let next = node.next
        if let prev { prev.next = next } else { head = next }
        if let next { next.prev = prev } else { tail = prev }
        node.prev = nil
        node.next = nil
    }

    private func moveToHead(_ node: Node) {
        guard head !== node else { return }
        remove(node)
        insertAtHead(node)
    }
}

// MARK: - Read-Only SQLite3 C-API Wrapper (owned strictly inside Swift actors)

final class GrammarSQLiteConnection {
    private static let sqliteTransient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)
    private var handle: OpaquePointer?
    let path: String

    init(path: String) throws {
        self.path = path
        var db: OpaquePointer?
        let flags = SQLITE_OPEN_READONLY | SQLITE_OPEN_NOMUTEX
        let code = sqlite3_open_v2(path, &db, flags, nil)
        guard code == SQLITE_OK, let opened = db else {
            if let db { sqlite3_close_v2(db) }
            throw GrammarError.databaseOpenFailed(path: path, code: code)
        }
        self.handle = opened
    }

    deinit {
        if let handle {
            sqlite3_close_v2(handle)
        }
    }

    func close() {
        if let current = handle {
            sqlite3_close_v2(current)
            handle = nil
        }
    }

    func hasTable(_ tableName: String) -> Bool {
        let rows = queryStrings(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            bindings: [tableName]
        )
        return !rows.isEmpty
    }

    func forEachRow(
        _ sql: String,
        bindings: [String] = [],
        _ body: (OpaquePointer) -> Void
    ) {
        guard let db = handle else { return }
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK, let prepared = stmt else {
            if let stmt { sqlite3_finalize(stmt) }
            return
        }
        defer { sqlite3_finalize(prepared) }
        for (idx, value) in bindings.enumerated() {
            sqlite3_bind_text(prepared, Int32(idx + 1), value, -1, Self.sqliteTransient)
        }
        while sqlite3_step(prepared) == SQLITE_ROW {
            body(prepared)
        }
    }

    func queryStrings(_ sql: String, bindings: [String] = []) -> [String] {
        var out: [String] = []
        forEachRow(sql, bindings: bindings) { stmt in
            out.append(Self.columnText(stmt, 0))
        }
        return out
    }

    func queryInt(_ sql: String, bindings: [String] = [], default defaultValue: Int = 0) -> Int {
        var result = defaultValue
        forEachRow(sql, bindings: bindings) { stmt in
            result = Int(sqlite3_column_int64(stmt, 0))
        }
        return result
    }

    static func columnText(_ stmt: OpaquePointer, _ index: Int32) -> String {
        guard let ptr = sqlite3_column_text(stmt, index) else { return "" }
        return String(cString: ptr)
    }

    static func columnInt(_ stmt: OpaquePointer, _ index: Int32) -> Int {
        Int(sqlite3_column_int64(stmt, index))
    }

    static func columnDouble(_ stmt: OpaquePointer, _ index: Int32) -> Double {
        sqlite3_column_double(stmt, index)
    }
}

// MARK: - Shared Schema v2 Pack Tables & Queries

struct GrammarLexRow: Sendable {
    let surf: String
    let reading: String
    let pos: String
    let subpos: String
    let lemma: String
    let shortGloss: String
    let senses: String
    let etymo: String
    let example: String
    let register: String
    let extraJson: String
    let freqRank: Int
    let usageNotes: String

    init(
        surf: String,
        reading: String,
        pos: String,
        subpos: String,
        lemma: String,
        shortGloss: String,
        senses: String,
        etymo: String,
        example: String,
        register: String,
        extraJson: String,
        freqRank: Int,
        usageNotes: String = ""
    ) {
        self.surf = surf
        self.reading = reading
        self.pos = pos
        self.subpos = subpos
        self.lemma = lemma
        self.shortGloss = shortGloss
        self.senses = senses
        self.etymo = etymo
        self.example = example
        self.register = register
        self.extraJson = extraJson
        self.freqRank = freqRank
        self.usageNotes = usageNotes
    }

    var preferredNote: String { usageNotes.isEmpty ? etymo : usageNotes }
}

struct GrammarInflRow: Sendable {
    let surf: String
    let lemma: String
    let pos: String
    let features: String
}

struct GrammarPhraseRule: Sendable {
    let patternNorm: String
    let phraseId: String
    let displayForm: String
    let meaning: String
    let explanation: String
}

final class GrammarV2PackStore {
    let lang: String
    let db: GrammarSQLiteConnection
    let concepts: [String: ConceptNode]
    let crossLang: [String: [CrossLangRow]]
    let cards: [String: UniversalCard]
    let phrases: [GrammarPhraseRule]
    let registerMarkers: [String: UniversalRegisterFlag]
    let subjTriggers: [String]
    let futSubjTriggers: Set<String>
    let koParticles: [(surface: String, gloss: String, cardId: String)]
    let jaParticles: Set<String>
    let sepPrefixes: Set<String>
    private let hasUsageNotesColumn: Bool
    private let hasIsColloquialColumn: Bool

    private let lexCache = GrammarLRUCache<String, [GrammarLexRow]>(capacity: 1024)
    private let inflCache = GrammarLRUCache<String, [GrammarInflRow]>(capacity: 1024)
    private let charCache = GrammarLRUCache<String, CharBreakdown?>(capacity: 1024)

    init(lang: String, db: GrammarSQLiteConnection) {
        self.lang = lang
        self.db = db

        var edgesByFrom: [String: [ConceptEdge]] = [:]
        db.forEachRow("SELECT from_id, rel, to_id FROM concept_edges") { stmt in
            let from = GrammarSQLiteConnection.columnText(stmt, 0)
            let edge = ConceptEdge(
                rel: GrammarSQLiteConnection.columnText(stmt, 1),
                to: GrammarSQLiteConnection.columnText(stmt, 2)
            )
            edgesByFrom[from, default: []].append(edge)
        }

        var loadedConcepts: [String: ConceptNode] = [:]
        db.forEachRow(
            "SELECT concept_id, lang, title, local_term, level, plain_def, example, extra_note FROM concepts"
        ) { stmt in
            let cid = GrammarSQLiteConnection.columnText(stmt, 0)
            loadedConcepts[cid] = ConceptNode(
                conceptId: cid,
                lang: GrammarSQLiteConnection.columnText(stmt, 1),
                title: GrammarSQLiteConnection.columnText(stmt, 2),
                localTerm: GrammarSQLiteConnection.columnText(stmt, 3),
                level: GrammarSQLiteConnection.columnInt(stmt, 4),
                plainDef: GrammarSQLiteConnection.columnText(stmt, 5),
                example: GrammarSQLiteConnection.columnText(stmt, 6),
                extraNote: GrammarSQLiteConnection.columnText(stmt, 7),
                edges: edgesByFrom[cid] ?? []
            )
        }
        self.concepts = loadedConcepts

        var loadedCrossLang: [String: [CrossLangRow]] = [:]
        db.forEachRow("SELECT concept_id, lang, form, gloss, note FROM concept_cross_lang") { stmt in
            let cid = GrammarSQLiteConnection.columnText(stmt, 0)
            let row = CrossLangRow(
                lang: GrammarSQLiteConnection.columnText(stmt, 1),
                form: GrammarSQLiteConnection.columnText(stmt, 2),
                gloss: GrammarSQLiteConnection.columnText(stmt, 3),
                note: GrammarSQLiteConnection.columnText(stmt, 4)
            )
            loadedCrossLang[cid, default: []].append(row)
        }
        self.crossLang = loadedCrossLang

        var loadedCards: [String: UniversalCard] = [:]
        var loadedJaParts = Set<String>()
        db.forEachRow("SELECT card_id, category, code, local_form, title, explanation, example FROM grammar_cards") {
            stmt in
            let cid = GrammarSQLiteConnection.columnText(stmt, 0)
            let cat = GrammarSQLiteConnection.columnText(stmt, 1)
            let code = GrammarSQLiteConnection.columnText(stmt, 2)
            loadedCards[cid] = UniversalCard(
                cardId: cid,
                category: cat,
                code: code,
                localForm: GrammarSQLiteConnection.columnText(stmt, 3),
                title: GrammarSQLiteConnection.columnText(stmt, 4),
                explanation: GrammarSQLiteConnection.columnText(stmt, 5),
                example: GrammarSQLiteConnection.columnText(stmt, 6)
            )
            if lang == "ja" && cat == "particle" {
                loadedJaParts.insert(code)
            }
        }
        self.cards = loadedCards
        self.jaParticles = loadedJaParts

        var loadedPhrases: [GrammarPhraseRule] = []
        db.forEachRow("SELECT phrase_id, pattern_norm, display_form, meaning, explanation FROM chat_phrases") { stmt in
            loadedPhrases.append(
                GrammarPhraseRule(
                    patternNorm: GrammarSQLiteConnection.columnText(stmt, 1),
                    phraseId: GrammarSQLiteConnection.columnText(stmt, 0),
                    displayForm: GrammarSQLiteConnection.columnText(stmt, 2),
                    meaning: GrammarSQLiteConnection.columnText(stmt, 3),
                    explanation: GrammarSQLiteConnection.columnText(stmt, 4)
                )
            )
        }
        self.phrases = loadedPhrases.sorted {
            $0.patternNorm.unicodeScalars.count > $1.patternNorm.unicodeScalars.count
        }

        var loadedReg: [String: UniversalRegisterFlag] = [:]
        db.forEachRow("SELECT marker_norm, variety, local_form, std_equiv, note FROM register_markers") { stmt in
            let norm = GrammarSQLiteConnection.columnText(stmt, 0)
            loadedReg[norm] = UniversalRegisterFlag(
                surface: norm,
                variety: GrammarSQLiteConnection.columnText(stmt, 1),
                localForm: GrammarSQLiteConnection.columnText(stmt, 2),
                stdEquiv: GrammarSQLiteConnection.columnText(stmt, 3),
                note: GrammarSQLiteConnection.columnText(stmt, 4)
            )
        }
        self.registerMarkers = loadedReg

        var loadedSubj: [String] = []
        var loadedFutSubj = Set<String>()
        var loadedKoParts: [(String, String, String)] = []
        var loadedSepPrefixes = Set<String>()
        if lang == "es" || lang == "fr" || lang == "it" {
            loadedSubj = db.queryStrings(
                "SELECT surface FROM morph_rules WHERE kind='subj_trigger' ORDER BY priority ASC"
            )
        } else if lang == "pt" {
            loadedSubj = db.queryStrings(
                "SELECT surface FROM morph_rules WHERE kind='subj_trigger' ORDER BY priority ASC"
            )
            loadedFutSubj = Set(db.queryStrings("SELECT surface FROM morph_rules WHERE kind='fut_subj_trigger'"))
        } else if lang == "ko" {
            db.forEachRow(
                "SELECT surface, gloss, card_id FROM morph_rules WHERE kind='particle' ORDER BY priority ASC, LENGTH(surface) DESC"
            ) { stmt in
                loadedKoParts.append(
                    (
                        GrammarSQLiteConnection.columnText(stmt, 0),
                        GrammarSQLiteConnection.columnText(stmt, 1),
                        GrammarSQLiteConnection.columnText(stmt, 2)
                    )
                )
            }
        } else if lang == "de" {
            loadedSepPrefixes = Set(db.queryStrings("SELECT surface FROM morph_rules WHERE kind='sep_prefix'"))
        }
        self.subjTriggers = loadedSubj
        self.futSubjTriggers = loadedFutSubj
        self.koParticles = loadedKoParts
        self.sepPrefixes = loadedSepPrefixes
        var lexCols = Set<String>()
        db.forEachRow("PRAGMA table_info(lexicon)") { stmt in
            if sqlite3_column_count(stmt) > 1 {
                lexCols.insert(GrammarSQLiteConnection.columnText(stmt, 1))
            }
        }
        self.hasUsageNotesColumn = lexCols.isEmpty || lexCols.contains("usage_notes")
        self.hasIsColloquialColumn = lexCols.isEmpty || lexCols.contains("is_colloquial")
    }

    func queryLex(_ sql: String, bindings: [String], cacheKey: String) -> [GrammarLexRow] {
        lexCache.getOrLoad(cacheKey) {
            var effectiveSQL =
                hasUsageNotesColumn
                ? sql : sql.replacingOccurrences(of: ", usage_notes", with: ", '' AS usage_notes")
            if !hasIsColloquialColumn {
                effectiveSQL = effectiveSQL.replacingOccurrences(of: "is_colloquial ASC,", with: "")
            }
            var out: [GrammarLexRow] = []
            db.forEachRow(effectiveSQL, bindings: bindings) { stmt in
                out.append(
                    GrammarLexRow(
                        surf: GrammarSQLiteConnection.columnText(stmt, 0),
                        reading: GrammarSQLiteConnection.columnText(stmt, 1),
                        pos: GrammarSQLiteConnection.columnText(stmt, 2),
                        subpos: GrammarSQLiteConnection.columnText(stmt, 3),
                        lemma: GrammarSQLiteConnection.columnText(stmt, 4),
                        shortGloss: GrammarSQLiteConnection.columnText(stmt, 5),
                        senses: GrammarSQLiteConnection.columnText(stmt, 6),
                        etymo: GrammarSQLiteConnection.columnText(stmt, 7),
                        example: GrammarSQLiteConnection.columnText(stmt, 8),
                        register: GrammarSQLiteConnection.columnText(stmt, 9),
                        extraJson: GrammarSQLiteConnection.columnText(stmt, 10),
                        freqRank: GrammarSQLiteConnection.columnInt(stmt, 11),
                        usageNotes: sqlite3_column_count(stmt) > 12
                            ? GrammarSQLiteConnection.columnText(stmt, 12) : ""
                    )
                )
            }
            return out
        }
    }

    func queryInfl(_ surf: String, byNorm: Bool = true, limit: Int = 12) -> [GrammarInflRow] {
        let key = "\(byNorm ? "1" : "0"):\(limit):\(surf)"
        return inflCache.getOrLoad(key) {
            let sql: String
            if byNorm {
                if limit >= 25 {
                    sql = "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 25"
                } else if limit >= 20 {
                    sql = "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 20"
                } else if limit >= 18 {
                    sql = "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 18"
                } else if limit >= 16 {
                    sql = "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 16"
                } else if limit == 15 {
                    sql = "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 15"
                } else if limit >= 14 {
                    sql = "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 14"
                } else if limit <= 8 {
                    sql = "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 8"
                } else {
                    sql = "SELECT surf, lemma, pos, features FROM inflections WHERE surf_norm = ? LIMIT 12"
                }
            } else {
                sql = "SELECT surf, lemma, pos, features FROM inflections WHERE surf = ? LIMIT 12"
            }
            var out: [GrammarInflRow] = []
            db.forEachRow(sql, bindings: [surf]) { stmt in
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

    func queryChar(_ ch: String) -> CharBreakdown? {
        charCache.getOrLoad(ch) {
            var found: CharBreakdown?
            db.forEachRow(
                "SELECT reading, meaning, radical, strokes, grade, reading_alt FROM char_info WHERE ch = ?",
                bindings: [ch]
            ) { stmt in
                found = CharBreakdown(
                    ch: ch,
                    reading: GrammarSQLiteConnection.columnText(stmt, 0),
                    meaning: GrammarSQLiteConnection.columnText(stmt, 1),
                    radical: GrammarSQLiteConnection.columnText(stmt, 2),
                    strokes: GrammarSQLiteConnection.columnInt(stmt, 3),
                    grade: GrammarSQLiteConnection.columnText(stmt, 4),
                    readingAlt: GrammarSQLiteConnection.columnText(stmt, 5)
                )
            }
            return found
        }
    }

    func clearCachesAndClose() {
        lexCache.removeAll()
        inflCache.removeAll()
        charCache.removeAll()
        db.close()
    }
}

// MARK: - Bounded Streaming Gzip File Decompressor (zlib)

public enum GrammarGzip {
    @discardableResult
    public static func decompressFile(
        from sourceURL: URL,
        to destinationURL: URL,
        maxOutputBytes: Int64
    ) throws -> Int64 {
        let reader = try FileHandle(forReadingFrom: sourceURL)
        defer { try? reader.close() }

        let parent = destinationURL.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: parent, withIntermediateDirectories: true)
        guard FileManager.default.createFile(atPath: destinationURL.path, contents: nil) else {
            throw GrammarError.invalidGzipStream
        }
        let writer = try FileHandle(forWritingTo: destinationURL)
        var completed = false
        defer {
            try? writer.close()
            if !completed {
                try? FileManager.default.removeItem(at: destinationURL)
            }
        }

        var stream = z_stream()
        var status = inflateInit2_(&stream, 16 + MAX_WBITS, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size))
        guard status == Z_OK else {
            throw GrammarError.invalidGzipStream
        }
        defer { inflateEnd(&stream) }

        let chunkSize = 65_536
        var outBuffer = [UInt8](repeating: 0, count: chunkSize)
        var totalWritten: Int64 = 0
        var sawCompletedMember = false
        var atMemberBoundary = false

        while let input = try reader.read(upToCount: chunkSize), !input.isEmpty {
            try Task.checkCancellation()
            try input.withUnsafeBytes { rawIn in
                guard let base = rawIn.bindMemory(to: Bytef.self).baseAddress else { return }
                stream.next_in = UnsafeMutablePointer(mutating: base)
                stream.avail_in = uInt(input.count)
                while stream.avail_in > 0 {
                    if atMemberBoundary {
                        guard inflateReset(&stream) == Z_OK else {
                            throw GrammarError.invalidGzipStream
                        }
                        status = Z_OK
                        atMemberBoundary = false
                    }
                    var keepDraining = true
                    while keepDraining {
                        let produced: Int = outBuffer.withUnsafeMutableBytes { rawOut in
                            stream.next_out = rawOut.bindMemory(to: Bytef.self).baseAddress
                            stream.avail_out = uInt(chunkSize)
                            status = inflate(&stream, Z_NO_FLUSH)
                            return chunkSize - Int(stream.avail_out)
                        }
                        guard status == Z_OK || status == Z_STREAM_END else {
                            throw GrammarError.invalidGzipStream
                        }
                        if produced > 0 {
                            let next = Int64(produced)
                            guard next <= maxOutputBytes - totalWritten else {
                                throw GrammarError.sizeExceeded(
                                    actual: totalWritten + next,
                                    maxBytes: maxOutputBytes
                                )
                            }
                            try writer.write(contentsOf: outBuffer[0..<produced])
                            totalWritten += next
                        }
                        if status == Z_STREAM_END {
                            sawCompletedMember = true
                            atMemberBoundary = true
                            keepDraining = false
                        } else {
                            keepDraining = produced == chunkSize
                        }
                    }
                }
            }
        }
        guard sawCompletedMember && atMemberBoundary else {
            throw GrammarError.invalidGzipStream
        }
        try writer.synchronize()
        completed = true
        return totalWritten
    }
}
