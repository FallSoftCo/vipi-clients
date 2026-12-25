import CryptoKit
import Foundation
import SQLite3
import XCTest

@testable import VipiCore

final class Wave4GrammarVectorTests: XCTestCase {
    private static let repoRoot: URL = {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
    }()

    private static let wave4Specs: [(lang: String, vectorFile: String, packFile: String)] = [
        ("nl", "dutch-grammar-vectors-v1.json", "dutch-grammar-v1.sqlite"),
        ("pl", "polish-grammar-vectors-v1.json", "polish-grammar-v1.sqlite"),
        ("uk", "ukrainian-grammar-vectors-v1.json", "ukrainian-grammar-v1.sqlite"),
        ("sv", "swedish-grammar-vectors-v1.json", "swedish-grammar-v1.sqlite"),
        ("el", "greek-grammar-vectors-v1.json", "greek-grammar-v1.sqlite"),
        ("cs", "czech-grammar-vectors-v1.json", "czech-grammar-v1.sqlite"),
        ("ro", "romanian-grammar-vectors-v1.json", "romanian-grammar-v1.sqlite"),
        ("ca", "catalan-grammar-vectors-v1.json", "catalan-grammar-v1.sqlite"),
        ("da", "danish-grammar-vectors-v1.json", "danish-grammar-v1.sqlite"),
        ("nb", "norwegian-grammar-vectors-v1.json", "norwegian-grammar-v1.sqlite")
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

    func testWave4BundledCatalogPinsAndAliasCompatibility() throws {
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        XCTAssertEqual(bundled.packCount, 39)
        XCTAssertEqual(bundled.packs.count, 39)
        XCTAssertEqual(bundled.totalGzipBytes, 378_883_699)
        XCTAssertEqual(bundled.totalRawBytes, 1_277_923_328)
        XCTAssertEqual(GrammarLanguage.resolve("no"), .nb)
        XCTAssertEqual(GrammarLanguage.resolve("nb-NO"), .nb)
        XCTAssertEqual(bundled.pack(for: "no")?.language, "nb")

        for spec in Self.wave4Specs {
            let entry = try XCTUnwrap(bundled.pack(for: spec.lang), "Missing Wave 4 catalog pin for \(spec.lang)")
            XCTAssertTrue(entry.zeroGplLgplNc, "\(spec.lang) must satisfy zero_gpl_lgpl_nc")
            XCTAssertEqual(entry.sha256.count, 64)
            XCTAssertEqual(entry.gzipSha256.count, 64)
            XCTAssertGreaterThan(entry.bytes, entry.gzipBytes)
            let stem = spec.packFile.replacingOccurrences(of: ".sqlite", with: "")
            XCTAssertTrue(
                entry.path.hasPrefix("grammar-v1/\(spec.lang)/\(stem)-") && entry.path.hasSuffix(".sqlite.gz"),
                "Unexpected CDN path for \(spec.lang): \(entry.path)"
            )
        }

        // Existing 8-pack live CDN subset & 16-pack Wave 3 subset must validate against the 26-pack pin.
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
        for spec in Self.wave4Specs {
            let vecURL = grammarDir.appendingPathComponent(spec.vectorFile)
            let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: try Data(contentsOf: vecURL)) as? [String: Any])
            let vectors = try XCTUnwrap(obj["vectors"] as? [[String: Any]])
            XCTAssertGreaterThanOrEqual(vectors.count, 6)
            totalVectors += vectors.count
        }
        XCTAssertEqual(totalVectors, 65)
    }

    func testAll65Wave4GoldenVectorsGzipPinsAnd650CrossLanguageMatrix() async throws {
        let packsDir = try resolveWave4PacksDir()
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        let engine = GrammarEngine()
        var verifiedVectors = 0

        for spec in Self.wave4Specs {
            let packURL = packsDir.appendingPathComponent(spec.packFile)
            XCTAssertTrue(
                FileManager.default.fileExists(atPath: packURL.path),
                "Expected compiled Wave 4 SQLite pack at \(packURL.path)"
            )
            let pinned = try XCTUnwrap(bundled.pack(for: spec.lang))
            let rawData = try Data(contentsOf: packURL)
            XCTAssertEqual(Int64(rawData.count), pinned.bytes, "\(spec.lang) raw bytes mismatch")
            XCTAssertEqual(Self.sha256Hex(rawData), pinned.sha256, "\(spec.lang) raw sha256 mismatch")

            let gzURL = packsDir.appendingPathComponent("\(spec.packFile).gz")
            if FileManager.default.fileExists(atPath: gzURL.path) {
                let gzData = try Data(contentsOf: gzURL)
                XCTAssertEqual(Int64(gzData.count), pinned.gzipBytes, "\(spec.lang) gzip bytes mismatch")
                XCTAssertEqual(Self.sha256Hex(gzData), pinned.gzipSha256, "\(spec.lang) gzip sha256 mismatch")
            }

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
                try await verifySingleVector(engine: engine, lang: spec.lang, vector: vector)
                verifiedVectors += 1
            }
        }

        // Verify "no" BCP-47 alias routes identically through the loaded "nb" pack.
        let aliasMsg = try await engine.explain(text: "Det store huset er fint.", language: "no")
        XCTAssertEqual(aliasMsg.lang, "nb")
        XCTAssertTrue(aliasMsg.constructions.contains { $0.type == "double_definiteness" })

        await engine.closeAll()
        XCTAssertEqual(verifiedVectors, 65)
    }

    private func verifySingleVector(
        engine: GrammarEngine,
        lang: String,
        vector: [String: Any]
    ) async throws {
        let name = vector["name"] as? String ?? "unnamed"
        let input = try XCTUnwrap(vector["input"] as? String, "\(lang)/\(name)")
        let nsInput = input as NSString
        let msg = try await engine.explain(text: input, language: lang)

        XCTAssertEqual(msg.lang, lang, "\(lang)/\(name) lang")
        XCTAssertFalse(msg.isRtl, "\(lang)/\(name) isRtl")
        XCTAssertEqual(msg.registerStatus, vector["register_status"] as? String, "\(lang)/\(name) register")
        XCTAssertEqual(msg.phrases.map(\.phraseId), vector["phrases"] as? [String], "\(lang)/\(name) phrases")
        XCTAssertEqual(
            msg.constructions.map(\.type), vector["constructions"] as? [String], "\(lang)/\(name) constructions"
        )

        let expTokens = try XCTUnwrap(vector["tokens"] as? [[String: Any]], "\(lang)/\(name) tokens")
        XCTAssertEqual(msg.tokens.count, expTokens.count, "\(lang)/\(name) token count")

        var prevEnd = 0
        for (idx, exp) in expTokens.enumerated() where idx < msg.tokens.count {
            let tok = msg.tokens[idx]
            let tag = "\(lang)/\(name)[\(idx) '\(tok.raw)']"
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

    func testWave4TenThousandCharAdversarialStressAndUtf16Offsets() async throws {
        let packsDir = try resolveWave4PacksDir()
        let engine = GrammarEngine()
        for spec in Self.wave4Specs {
            try await engine.openPack(
                language: spec.lang,
                databaseURL: packsDir.appendingPathComponent(spec.packFile)
            )
        }

        let adversarialInputs: [(lang: String, text: String)] = [
            ("nl", String(repeating: "'t ", count: 3_400) + "huisje "),
            ("pl", String(repeating: "gdybyśmy-", count: 1_150) + " poszli"),
            ("uk", String(repeating: "п'я\u{0301}тниця ", count: 1_150) + "читатиму"),
            ("sv", String(repeating: "1970-talet ", count: 950) + "sjukhusets"),
            ("el", String(repeating: "το\u{0301} δα\u{0301}σκαλο\u{0301}ς ", count: 700) + "μου;"),
            ("cs", String(repeating: "nej-dobrej ", count: 950) + "nemám"),
            ("ro", String(repeating: "m-am-", count: 2_050) + "văzut-o"),
            ("ca", String(repeating: "d'l'", count: 2_550) + "col·legi dona-me'l"),
            ("da", String(repeating: "københavns-", count: 950) + "huset"),
            ("nb", String(repeating: "kjempe-", count: 1_450) + "huset")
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
            ("nl", "😀 @jan https://vipi.app/nl Ik bel 'm straks op!"),
            ("pl", "🚀 @ania https://vipi.app/pl Gdybym miał czas, nie kupiłbym domu."),
            ("uk", "🌻 @taras https://vipi.app/uk Друже, я читатиму книжку сьогодні!"),
            ("sv", "❄️ @erik https://vipi.app/sv Den stora boken har jag inte läst."),
            ("el", "🌊 @nikos https://vipi.app/el Θα πάω στον δάσκαλό μου αύριο;"),
            ("cs", "🏰 @petr https://vipi.app/cs Nemám čas, ale koupil jsem si to."),
            ("ro", "🏔️ @ana https://vipi.app/ro Am văzut-o pe Maria ieri și o să vorbim."),
            ("ca", "🌞 @marc https://vipi.app/ca Ahir vaig anar al col·legi i dona-me'l!"),
            ("da", "🚲 @mads https://vipi.app/da I morgen tager jeg toget, fordi jeg ikke har tid."),
            ("nb", "⛷️ @ingrid https://vipi.app/nb Det store huset er kjempefint!")
        ]

        for (lang, text) in mixedUtf16Inputs {
            let msg = try await engine.explain(text: text, language: lang)
            XCTAssertEqual(msg.tokens.filter { $0.kind == "protected" }.count, 2, "\(lang) protected @handle + URL")
            assertExactUtf16Spans(input: text, tokens: msg.tokens, label: "\(lang)-utf16")
        }

        await engine.closeAll()
    }

    func testWave4LegacyV6SchemaWithoutWordFreqOrUsageNotes() async throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w4-legacy-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let legacyDB = dir.appendingPathComponent("legacy-v6.sqlite")
        try Self.createLegacyV6Database(at: legacyDB)

        let engine = GrammarEngine()
        let probes: [(String, String)] = [
            ("nl", "Ik heb 't huis gezien."),
            ("pl", "Nie mam czasu."),
            ("uk", "У мене є книга."),
            ("sv", "Jag har inte läst boken."),
            ("el", "Θα πάω στο σπίτι;"),
            ("cs", "Jsem tady a nemám čas."),
            ("ro", "O să mergem acasă."),
            ("ca", "Ahir vaig anar al parc."),
            ("da", "Jeg har ikke tid."),
            ("nb", "Jeg har ikke tid.")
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

    private func resolveWave4PacksDir() throws -> URL {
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
            throw XCTSkip("Set VIPI_GRAMMAR_PACKS_DIR to run Wave 4 live SQLite verification")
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
            INSERT INTO lexicon VALUES ('huis','huis','','noun','n','huis','house','house','','','','{}',10);
            INSERT INTO lexicon VALUES ('czasu','czasu','','noun','m','czas','time','time','','','','{}',10);
            INSERT INTO lexicon VALUES ('книга','книга','knyha','noun','f','книга','book','book','','','','{}',10);
            INSERT INTO lexicon VALUES ('boken','boken','','noun','c','bok','book','book','','','','{}',10);
            INSERT INTO lexicon VALUES ('σπίτι','σπιτι','spíti','noun','n','σπίτι','house','house','','','','{}',10);
            INSERT INTO lexicon VALUES ('čas','cas','','noun','m','čas','time','time','','','','{}',10);
            INSERT INTO lexicon VALUES ('acasă','acasa','','adv','','acasă','home','home','','','','{}',10);
            INSERT INTO lexicon VALUES ('parc','parc','','noun','m','parc','park','park','','','','{}',10);
            INSERT INTO lexicon VALUES ('tid','tid','','noun','en','tid','time','time','','','','{}',10);
            """
        guard sqlite3_exec(handle, schemaSQL, nil, nil, nil) == SQLITE_OK else {
            throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
        }
    }
}
