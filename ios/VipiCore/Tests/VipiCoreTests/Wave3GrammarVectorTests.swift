import CryptoKit
import Foundation
import SQLite3
import XCTest

@testable import VipiCore

final class Wave3GrammarVectorTests: XCTestCase {
    private static let repoRoot: URL = {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
    }()

    private static let wave3Specs: [(lang: String, vectorFile: String, packFile: String, isRtl: Bool)] = [
        ("en", "english-grammar-vectors-v1.json", "english-grammar-v1.sqlite", false),
        ("it", "italian-grammar-vectors-v1.json", "italian-grammar-v1.sqlite", false),
        ("he", "hebrew-grammar-vectors-v1.json", "hebrew-grammar-v1.sqlite", true),
        ("fa", "persian-grammar-vectors-v1.json", "persian-grammar-v1.sqlite", true),
        ("hi", "hindi-grammar-vectors-v1.json", "hindi-grammar-v1.sqlite", false),
        ("ur", "urdu-grammar-vectors-v1.json", "urdu-grammar-v1.sqlite", true)
    ]

    private static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private static func verifySubsetMatchesBundledPin(remote: GrammarCatalog, bundled: GrammarCatalog) -> Bool {
        guard !remote.packs.isEmpty, remote.packs.count <= bundled.packs.count else { return false }
        var seen = Set<String>()
        for candidate in remote.packs {
            guard seen.insert(candidate.language).inserted,
                let pinned = bundled.pack(for: candidate.language),
                candidate.path == pinned.path,
                candidate.bytes == pinned.bytes,
                candidate.sha256 == pinned.sha256,
                candidate.gzipBytes == pinned.gzipBytes,
                candidate.gzipSha256 == pinned.gzipSha256
            else {
                return false
            }
        }
        return true
    }

    func testWave3BundledCatalogPinsAndLiveCdnSubsetCompatibility() throws {
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        XCTAssertEqual(bundled.packCount, 16)
        XCTAssertEqual(bundled.packs.count, 16)

        for spec in Self.wave3Specs {
            let entry = try XCTUnwrap(bundled.pack(for: spec.lang), "Missing Wave 3 catalog pin for \(spec.lang)")
            XCTAssertTrue(entry.zeroGplLgplNc)
            XCTAssertEqual(entry.sha256.count, 64)
            XCTAssertEqual(entry.gzipSha256.count, 64)
            XCTAssertGreaterThan(entry.bytes, entry.gzipBytes)
            let stem = spec.packFile.replacingOccurrences(of: ".sqlite", with: "")
            XCTAssertTrue(
                entry.path.hasPrefix("grammar-v1/\(spec.lang)/\(stem)-") && entry.path.hasSuffix(".sqlite.gz"),
                "Unexpected CDN path for \(spec.lang): \(entry.path)"
            )
        }

        // Live 8-pack BunnyCDN subset must validate cleanly against the 16-pack bundled catalog pin.
        let liveCdnLangs: Set<String> = ["ar", "de", "es", "ja", "ko", "ru", "tr", "zh"]
        let livePacks = bundled.packs.filter { liveCdnLangs.contains($0.language) }
        XCTAssertEqual(livePacks.count, 8)
        let simulatedLiveCatalog = GrammarCatalog(
            schema: bundled.schema,
            generatedAt: bundled.generatedAt,
            packCount: livePacks.count,
            totalGzipBytes: livePacks.reduce(0) { $0 + $1.gzipBytes },
            totalRawBytes: livePacks.reduce(0) { $0 + $1.bytes },
            packs: livePacks
        )
        XCTAssertTrue(Self.verifySubsetMatchesBundledPin(remote: simulatedLiveCatalog, bundled: bundled))

        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        var totalVectors = 0
        for spec in Self.wave3Specs {
            let vecURL = grammarDir.appendingPathComponent(spec.vectorFile)
            let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: try Data(contentsOf: vecURL)) as? [String: Any])
            let vectors = try XCTUnwrap(obj["vectors"] as? [[String: Any]])
            XCTAssertGreaterThanOrEqual(vectors.count, 6)
            totalVectors += vectors.count
        }
        XCTAssertEqual(totalVectors, 38)
    }

    func testAll38Wave3GoldenVectorsAnd650CrossLanguageMatrix() async throws {
        let packsDir = try resolveWave3PacksDir()
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        let engine = GrammarEngine()
        var verifiedVectors = 0

        for spec in Self.wave3Specs {
            let packURL = packsDir.appendingPathComponent(spec.packFile)
            XCTAssertTrue(
                FileManager.default.fileExists(atPath: packURL.path),
                "Expected compiled Wave 3 SQLite pack at \(packURL.path)"
            )
            let pinned = try XCTUnwrap(bundled.pack(for: spec.lang))
            let rawData = try Data(contentsOf: packURL)
            XCTAssertEqual(Int64(rawData.count), pinned.bytes, "\(spec.lang) raw bytes mismatch")
            XCTAssertEqual(Self.sha256Hex(rawData), pinned.sha256, "\(spec.lang) raw sha256 mismatch")

            try await engine.openPack(language: spec.lang, databaseURL: packURL)
            let crossTotal = await engine.allCrossLanguageCount(language: spec.lang)
            XCTAssertEqual(crossTotal, 650, "\(spec.lang): expected 650 cross_lang rows (65 langs x 10 concepts)")
            let negRows = await engine.crossLanguageRows(conceptId: "core:negation", language: spec.lang)
            XCTAssertEqual(negRows.count, 65, "\(spec.lang): expected 65 languages for core:negation")

            let vecURL = grammarDir.appendingPathComponent(spec.vectorFile)
            let vecObj = try XCTUnwrap(
                JSONSerialization.jsonObject(with: try Data(contentsOf: vecURL)) as? [String: Any])
            let vectors = try XCTUnwrap(vecObj["vectors"] as? [[String: Any]])

            for vector in vectors {
                try await verifySingleVector(engine: engine, spec: spec, vector: vector)
                verifiedVectors += 1
            }
        }

        await engine.closeAll()
        XCTAssertEqual(verifiedVectors, 38)
    }

    private func verifySingleVector(
        engine: GrammarEngine,
        spec: (lang: String, vectorFile: String, packFile: String, isRtl: Bool),
        vector: [String: Any]
    ) async throws {
        let name = vector["name"] as? String ?? "unnamed"
        let input = try XCTUnwrap(vector["input"] as? String, "\(spec.lang)/\(name)")
        let nsInput = input as NSString
        let msg = try await engine.explain(text: input, language: spec.lang)

        XCTAssertEqual(msg.lang, spec.lang, "\(spec.lang)/\(name) lang")
        XCTAssertEqual(msg.isRtl, spec.isRtl, "\(spec.lang)/\(name) isRtl")
        XCTAssertEqual(msg.registerStatus, vector["register_status"] as? String, "\(spec.lang)/\(name) register")
        XCTAssertEqual(msg.phrases.map(\.phraseId), vector["phrases"] as? [String], "\(spec.lang)/\(name) phrases")
        XCTAssertEqual(
            msg.constructions.map(\.type), vector["constructions"] as? [String], "\(spec.lang)/\(name) constructions"
        )

        let expTokens = try XCTUnwrap(vector["tokens"] as? [[String: Any]], "\(spec.lang)/\(name) tokens")
        XCTAssertEqual(msg.tokens.count, expTokens.count, "\(spec.lang)/\(name) token count")

        var prevEnd = 0
        for (idx, exp) in expTokens.enumerated() where idx < msg.tokens.count {
            let tok = msg.tokens[idx]
            let tag = "\(spec.lang)/\(name)[\(idx) '\(tok.raw)']"
            XCTAssertEqual(tok.kind, exp["kind"] as? String, "\(tag) kind")
            XCTAssertEqual(tok.raw, exp["raw"] as? String, "\(tag) raw")
            XCTAssertEqual(tok.startUtf16, exp["start_utf16"] as? Int, "\(tag) start_utf16")
            XCTAssertEqual(tok.endUtf16, exp["end_utf16"] as? Int, "\(tag) end_utf16")
            XCTAssertGreaterThanOrEqual(tok.startUtf16, prevEnd, "\(tag) monotonic start_utf16")
            XCTAssertLessThan(tok.startUtf16, tok.endUtf16, "\(tag) non-empty span")
            XCTAssertLessThanOrEqual(tok.endUtf16, nsInput.length, "\(tag) within input UTF-16 length")
            let sliced = nsInput.substring(
                with: NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16)
            )
            XCTAssertEqual(sliced, tok.raw, "\(tag) NSString UTF-16 slice exactness")
            prevEnd = tok.endUtf16

            if let expRes = exp["resolved"] as? Bool {
                XCTAssertEqual(tok.resolved, expRes, "\(tag) resolved")
            }
            if let prim = tok.primary {
                if let expLem = exp["lemma"] as? String {
                    XCTAssertEqual(prim.lemma, expLem, "\(tag) lemma")
                }
                if let expPos = exp["pos"] as? String {
                    XCTAssertEqual(prim.pos, expPos, "\(tag) pos")
                }
                if let expGloss = exp["short_gloss"] as? String {
                    XCTAssertEqual(prim.shortGloss, expGloss, "\(tag) short_gloss")
                }
                if let expRead = exp["reading"] as? String, !expRead.isEmpty {
                    XCTAssertEqual(prim.reading, expRead, "\(tag) reading")
                }
            }
        }
    }

    func testWave3TenThousandCharAdversarialStressAndUtf16Offsets() async throws {
        let packsDir = try resolveWave3PacksDir()
        let engine = GrammarEngine()
        for spec in Self.wave3Specs {
            try await engine.openPack(
                language: spec.lang,
                databaseURL: packsDir.appendingPathComponent(spec.packFile)
            )
        }

        let adversarialInputs: [(lang: String, text: String)] = [
            ("en", String(repeating: "wouldn't've-", count: 850) + " people's"),
            ("it", String(repeating: "l'", count: 5_000) + "amica " + String(repeating: "a-", count: 5_000) + "casa"),
            ("he", String(repeating: "וּכְשֶׁהַ", count: 1_200) + "בַּיִת"),
            ("fa", String(repeating: "می\u{200C}", count: 3_400) + "خونه"),
            ("hi", String(repeating: "क\u{093C}\u{094D}ष\u{093F}", count: 2_200) + " किताबें"),
            ("ur", String(repeating: "می\u{200C}ں\u{0650}", count: 2_100) + " کتابیں")
        ]

        for (lang, advText) in adversarialInputs {
            XCTAssertGreaterThanOrEqual((advText as NSString).length, 10_000, "\(lang) stress input >= 10k UTF-16")
            let t0 = Date()
            let msg = try await engine.explain(text: advText, language: lang)
            let elapsed = Date().timeIntervalSince(t0)
            XCTAssertLessThan(elapsed, 4.0, "\(lang) 10k adversarial input took \(elapsed)s")
            XCTAssertFalse(msg.tokens.isEmpty, "\(lang) produced tokens")
            assertExactUtf16Spans(input: advText, tokens: msg.tokens, label: "\(lang)-10k")
        }

        let mixedUtf16Inputs: [(lang: String, text: String)] = [
            ("en", "😀👨‍👩‍👧‍👦 @vipi_user https://vipi.app/q?a=1 shouldn't've turned it down!"),
            ("it", "🚀 @marco https://vipi.app/it Gliel'ho già detto anch'io!"),
            ("he", "😀 @dana https://vipi.app/he וּכְשֶׁהַבַּיִת שֶׁלִּי גָּדוֹל!"),
            ("fa", "🌟 @sara https://vipi.app/fa دارم می‌رم خونهٔ دوستم!"),
            ("hi", "🙏🏽 @arjun https://vipi.app/hi मैंने क़िताबें पढ़ ली हैं।"),
            ("ur", "🌙 @aisha https://vipi.app/ur براہِ کرم کتابیں میز پر رکھیے۔")
        ]

        for (lang, text) in mixedUtf16Inputs {
            let msg = try await engine.explain(text: text, language: lang)
            XCTAssertEqual(msg.tokens.filter { $0.kind == "protected" }.count, 2, "\(lang) protected @handle + URL")
            assertExactUtf16Spans(input: text, tokens: msg.tokens, label: "\(lang)-utf16")
        }

        await engine.closeAll()
    }

    func testWave3LegacyV6SchemaWithoutUsageNotesOrExtendedMorphColumns() async throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w3-legacy-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let legacyDB = dir.appendingPathComponent("legacy-v6.sqlite")
        try Self.createLegacyV6Database(at: legacyDB)

        let engine = GrammarEngine()
        let probes: [(String, String)] = [
            ("en", "I shouldn't've gone."),
            ("it", "Gliel'ho dato."),
            ("he", "יש לי ספר."),
            ("fa", "می‌روم خانه."),
            ("hi", "मैं घर में हूँ।"),
            ("ur", "میں گھر میں ہوں۔")
        ]
        for (lang, sample) in probes {
            let msg = try await engine.explain(text: sample, language: lang, databaseURL: legacyDB)
            XCTAssertTrue(msg.tokens.contains(where: \.resolved), "\(lang) legacy v6 fallback resolved tokens")
            assertExactUtf16Spans(input: sample, tokens: msg.tokens, label: "\(lang)-legacy-v6")
        }
        await engine.closeAll()
    }

    private func assertExactUtf16Spans(input: String, tokens: [UniversalToken], label: String) {
        let ns = input as NSString
        var prevEnd = 0
        for (i, tok) in tokens.enumerated() {
            XCTAssertGreaterThanOrEqual(tok.startUtf16, prevEnd, "\(label)[\(i)] monotonic startUtf16")
            XCTAssertLessThan(tok.startUtf16, tok.endUtf16, "\(label)[\(i)] positive length")
            XCTAssertLessThanOrEqual(tok.endUtf16, ns.length, "\(label)[\(i)] endUtf16 <= length")
            let slice = ns.substring(with: NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16))
            XCTAssertEqual(slice, tok.raw, "\(label)[\(i)] UTF-16 slice exactness")
            prevEnd = tok.endUtf16
        }
    }

    private func resolveWave3PacksDir() throws -> URL {
        let rawEnv = ProcessInfo.processInfo.environment["VIPI_GRAMMAR_PACKS_DIR"]?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        if let rawEnv, !rawEnv.isEmpty {
            let url = URL(fileURLWithPath: rawEnv, isDirectory: true)
            XCTAssertTrue(
                FileManager.default.fileExists(atPath: url.path),
                "VIPI_GRAMMAR_PACKS_DIR was set to \(url.path) but directory does not exist"
            )
            return url
        }
        let fallback = Self.repoRoot.appendingPathComponent("vendor/grammar-packs", isDirectory: true)
        guard FileManager.default.fileExists(atPath: fallback.path) else {
            throw XCTSkip("Set VIPI_GRAMMAR_PACKS_DIR to run Wave 3 live SQLite verification")
        }
        return fallback
    }

    private static func createLegacyV6Database(at dbURL: URL) throws {
        var db: OpaquePointer?
        guard sqlite3_open(dbURL.path, &db) == SQLITE_OK, let handle = db else {
            if let db { sqlite3_close(db) }
            throw GrammarError.databaseOpenFailed(path: dbURL.path, code: -1)
        }
        defer { sqlite3_close(handle) }
        let schemaSQL = """
            CREATE TABLE concepts (
                concept_id TEXT PRIMARY KEY, lang TEXT, title TEXT, local_term TEXT,
                level INTEGER, plain_def TEXT, example TEXT, extra_note TEXT
            );
            CREATE TABLE concept_edges (from_id TEXT, rel TEXT, to_id TEXT);
            CREATE TABLE concept_cross_lang (concept_id TEXT, lang TEXT, form TEXT, gloss TEXT, note TEXT);
            CREATE TABLE grammar_cards (
                card_id TEXT PRIMARY KEY, category TEXT, code TEXT, local_form TEXT,
                title TEXT, explanation TEXT, example TEXT
            );
            CREATE TABLE chat_phrases (
                phrase_id TEXT, pattern_norm TEXT, display_form TEXT, meaning TEXT, explanation TEXT
            );
            CREATE TABLE register_markers (
                marker_norm TEXT, variety TEXT, local_form TEXT, std_equiv TEXT, note TEXT
            );
            CREATE TABLE morph_rules (kind TEXT, surface TEXT, gloss TEXT, card_id TEXT, priority INTEGER);
            CREATE TABLE lexicon (
                surf TEXT, surf_norm TEXT, reading TEXT, pos TEXT, subpos TEXT,
                lemma TEXT, short_gloss TEXT, senses TEXT, etymology TEXT,
                example_text TEXT, register TEXT, extra_json TEXT, freq_rank INTEGER
            );
            CREATE TABLE inflections (surf TEXT, surf_norm TEXT, lemma TEXT, pos TEXT, features TEXT);
            CREATE TABLE char_info (
                ch TEXT PRIMARY KEY, reading TEXT, meaning TEXT,
                radical TEXT, strokes INTEGER, grade TEXT, reading_alt TEXT
            );
            INSERT INTO lexicon VALUES ('gone','gone','','verb','','go','gone','gone','','','','{}',10);
            INSERT INTO lexicon VALUES ('dato','dato','','verb','','dare','given','given','','','','{}',10);
            INSERT INTO lexicon VALUES ('ספר','ספר','sefer','noun','m','ספר','book','book','','','','{}',10);
            INSERT INTO lexicon VALUES ('خانه','خانه','khâne','noun','','خانه','house','house','','','','{}',10);
            INSERT INTO lexicon VALUES ('घर','घर','ghar','noun','m','घर','home','home','','','','{}',10);
            INSERT INTO lexicon VALUES ('گھر','گھر','ghar','noun','m','گھر','home','home','','','','{}',10);
            INSERT INTO inflections VALUES ('gone','gone','go','verb','V.PTCP;PST');
            INSERT INTO inflections VALUES ('dato','dato','dare','verb','V.PTCP;PST;MASC;SG');
            """
        guard sqlite3_exec(handle, schemaSQL, nil, nil, nil) == SQLITE_OK else {
            throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
        }
    }
}
