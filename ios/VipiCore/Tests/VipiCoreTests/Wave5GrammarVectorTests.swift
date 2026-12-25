import CryptoKit
import Foundation
import SQLite3
import XCTest

@testable import VipiCore

final class Wave5GrammarVectorTests: XCTestCase {
    private static let repoRoot: URL = {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
    }()

    private static let wave5Specs: [(lang: String, vectorFile: String, packFile: String, expectedCount: Int)] = [
        ("sk", "sk-grammar-vectors-v1.json", "slovak-grammar-v1.sqlite", 5),
        ("hr", "hr-grammar-vectors-v1.json", "croatian-grammar-v1.sqlite", 5),
        ("sr", "sr-grammar-vectors-v1.json", "serbian-grammar-v1.sqlite", 5),
        ("bg", "bg-grammar-vectors-v1.json", "bulgarian-grammar-v1.sqlite", 5),
        ("sl", "sl-grammar-vectors-v1.json", "slovenian-grammar-v1.sqlite", 5),
        ("is", "is-grammar-vectors-v1.json", "icelandic-grammar-v1.sqlite", 5),
        ("sq", "sq-grammar-vectors-v1.json", "albanian-grammar-v1.sqlite", 5),
        ("fi", "finnish-grammar-vectors-v1.json", "finnish-grammar-v1.sqlite", 6),
        ("hu", "hungarian-grammar-vectors-v1.json", "hungarian-grammar-v1.sqlite", 6),
        ("et", "estonian-grammar-vectors-v1.json", "estonian-grammar-v1.sqlite", 6),
        ("lt", "lithuanian-grammar-vectors-v1.json", "lithuanian-grammar-v1.sqlite", 6),
        ("lv", "latvian-grammar-vectors-v1.json", "latvian-grammar-v1.sqlite", 6),
        ("sw", "swahili-grammar-vectors-v1.json", "swahili-grammar-v1.sqlite", 6)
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

    func testWave5BundledCatalogPinsAnd71VectorManifest() throws {
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        XCTAssertEqual(bundled.packCount, 65)
        XCTAssertEqual(bundled.packs.count, 65)
        XCTAssertEqual(bundled.totalGzipBytes, 477_068_653)
        XCTAssertEqual(bundled.totalRawBytes, 1_617_375_232)

        for spec in Self.wave5Specs {
            let entry = try XCTUnwrap(bundled.pack(for: spec.lang), "Missing Wave 4C/5 catalog pin for \(spec.lang)")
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

        // Existing non-Wave-5 subset (52 packs) must validate cleanly against the 65-pack bundled catalog pin.
        let wave5Langs = Set(Self.wave5Specs.map(\.lang))
        let prevPacks = bundled.packs.filter { !wave5Langs.contains($0.language) }
        XCTAssertEqual(prevPacks.count, 52)
        let simulatedPrevCatalog = GrammarCatalog(
            schema: bundled.schema,
            generatedAt: bundled.generatedAt,
            packCount: prevPacks.count,
            totalGzipBytes: prevPacks.reduce(0) { $0 + $1.gzipBytes },
            totalRawBytes: prevPacks.reduce(0) { $0 + $1.bytes },
            packs: prevPacks
        )
        XCTAssertTrue(Self.verifySubsetMatchesBundledPin(remote: simulatedPrevCatalog, bundled: bundled))

        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        var totalVectors = 0
        for spec in Self.wave5Specs {
            let vecURL = grammarDir.appendingPathComponent(spec.vectorFile)
            let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: try Data(contentsOf: vecURL)) as? [String: Any])
            let vectors = try XCTUnwrap(obj["vectors"] as? [[String: Any]])
            XCTAssertEqual(vectors.count, spec.expectedCount, "\(spec.lang) vector count")
            totalVectors += vectors.count
        }
        XCTAssertEqual(totalVectors, 71)
    }

    func testAll71Wave4CAnd5GoldenVectorsGzipPinsAnd650CrossLanguageMatrix() async throws {
        let packsDir = try resolveWave5PacksDir()
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w5-decomp-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let engine = GrammarEngine()
        var verifiedVectors = 0

        for spec in Self.wave5Specs {
            let pinned = try XCTUnwrap(bundled.pack(for: spec.lang))
            let packURL = try materializePackURL(
                packsDir: packsDir,
                packFile: spec.packFile,
                pinned: pinned,
                tempDir: tempDir
            )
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
            try await verifyLanguageSpecificInvariants(engine: engine, lang: spec.lang)
        }

        await engine.closeAll()
        XCTAssertEqual(verifiedVectors, 71)
    }

    private static func entriesByRaw(_ msg: UniversalMessage) -> [String: UniversalEntry] {
        Dictionary(
            msg.tokens.filter { $0.kind == "word" }.compactMap { t in
                t.primary.map { (t.raw, $0) }
            },
            uniquingKeysWith: { first, _ in first }
        )
    }

    private func verifyLanguageSpecificInvariants(engine: GrammarEngine, lang: String) async throws {
        switch lang {
        case "sr":
            let cyr = try await engine.explain(text: "Хоћу да идем кући и радићу сутра; љубав.", language: "sr")
            let lat = try await engine.explain(text: "Hoću da idem kući i radiću sutra; ljubav.", language: "sr")
            let wc = cyr.tokens.filter { $0.kind == "word" }
            let wl = lat.tokens.filter { $0.kind == "word" }
            XCTAssertEqual(wc.count, wl.count)
            for idx in wc.indices {
                XCTAssertEqual(wc[idx].primary?.pos, wl[idx].primary?.pos)
                XCTAssertEqual(wc[idx].primary?.reading, wl[idx].raw)
                XCTAssertEqual(wl[idx].primary?.reading, wc[idx].raw)
            }
            let radicu = try XCTUnwrap(wc.first { $0.raw == "радићу" }?.primary)
            XCTAssertEqual(radicu.lemma, "радити")
            XCTAssertEqual(radicu.morphemes.map(\.form), ["ради", "ћу"])
        case "sw":
            let msg = try await engine.explain(
                text: "Ninakupenda, hawakuja jana, tulionana nyumbani kizuri!",
                language: "sw"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["Ninakupenda"]?.lemma, "penda")
            XCTAssertEqual(byRaw["Ninakupenda"]?.morphemes.map(\.form), ["ni", "na", "ku", "pend", "a"])
            XCTAssertEqual(byRaw["hawakuja"]?.lemma, "ja")
            XCTAssertEqual(byRaw["hawakuja"]?.morphemes.map(\.form), ["hawa", "ku", "j", "a"])
            XCTAssertEqual(byRaw["nyumbani"]?.lemma, "nyumba")
            XCTAssertEqual(byRaw["nyumbani"]?.features["case"], "loc")
            XCTAssertEqual(byRaw["kizuri"]?.lemma, "zuri")
        case "fi":
            let msg = try await engine.explain(
                text: "Asun Helsingissä kaupassa; tuletko talossanikin?",
                language: "fi"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["Helsingissä"]?.lemma.lowercased(), "helsinki")
            XCTAssertEqual(byRaw["kaupassa"]?.lemma, "kauppa")
            XCTAssertEqual(byRaw["talossanikin"]?.lemma, "talo")
        case "hu":
            let msg = try await engine.explain(text: "Busszal megyek a barátommal a házamban.", language: "hu")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["Busszal"]?.lemma, "busz")
            XCTAssertEqual(byRaw["barátommal"]?.lemma, "barát")
            XCTAssertEqual(byRaw["házamban"]?.lemma, "ház")
        case "is":
            let msg = try await engine.explain(
                text: "Börnin fara, hesturinn stendur og mér finnst þetta.",
                language: "is"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["Börnin"]?.lemma, "barn")
            XCTAssertEqual(byRaw["hesturinn"]?.lemma, "hestur")
            XCTAssertEqual(byRaw["finnst"]?.features["voice"], "mid")
        case "bg":
            let msg = try await engine.explain(text: "Градът е красив и книгата е на масата.", language: "bg")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["Градът"]?.lemma, "град")
            XCTAssertEqual(byRaw["Градът"]?.features["def"], "def")
            XCTAssertEqual(byRaw["книгата"]?.lemma, "книга")
            let evid = try await engine.explain(text: "Той дошъл вчера.", language: "bg")
            XCTAssertTrue(evid.constructions.contains { $0.type == "renarrated_evidential_bg" })
        default:
            break
        }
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
                if tok.kind == "word" && tok.resolved {
                    XCTAssertFalse(prim.cards.isEmpty, "\(tag) non-empty cards")
                }
            }
        }
    }

    func testWave5TenThousandCharAdversarialStressAndUtf16Offsets() async throws {
        let packsDir = try resolveWave5PacksDir()
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w5-stress-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let engine = GrammarEngine()
        for spec in Self.wave5Specs {
            let pinned = try XCTUnwrap(bundled.pack(for: spec.lang))
            let packURL = try materializePackURL(
                packsDir: packsDir,
                packFile: spec.packFile,
                pinned: pinned,
                tempDir: tempDir
            )
            try await engine.openPack(language: spec.lang, databaseURL: packURL)
        }

        let adversarialInputs: [(lang: String, text: String)] = [
            ("sk", String(repeating: "krásny-", count: 1_500) + "neviem"),
            ("hr", String(repeating: "prijatelju-", count: 950) + "mlijeko"),
            ("sr", String(repeating: "љубав-džep ", count: 950) + "радићу"),
            ("bg", String(repeating: "градът-", count: 1_500) + "книгата"),
            ("sl", String(repeating: "midva-", count: 1_700) + "imava"),
            ("is", String(repeating: "hesturinn-", count: 1_050) + "börnin"),
            ("sq", String(repeating: "shtëpinë-", count: 1_150) + "qenka"),
            ("fi", String(repeating: "talossanikin ", count: 800) + "Helsingissä"),
            ("hu", String(repeating: "barátommal ", count: 950) + "házamban"),
            ("et", String(repeating: "raudteejaamas ", count: 750) + "sõbraga"),
            ("lt", String(repeating: "nesijaudink ", count: 860) + "džiaugiuosi"),
            ("lv", String(repeating: "neuztraucies ", count: 800) + "jāiet"),
            ("sw", String(repeating: "ninakupenda ", count: 860) + "tulionana")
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
            ("sk", "🏔️ @jana https://vipi.app/sk Včera som sa mu to pokúsil vysvetliť!"),
            ("hr", "🌊 @ivan https://vipi.app/hr Radit ću sutra ujutro u Zagrebu!"),
            ("sr", "🎵 @marko https://vipi.app/sr Хоћу да идем кући и radiću sutra!"),
            ("bg", "🌹 @elena https://vipi.app/bg Градът е красив и ще дойда утре!"),
            ("sl", "⛰️ @luka https://vipi.app/sl Midva sva dobra prijatelja!"),
            ("is", "🌋 @bjorn https://vipi.app/is Mér finnst þetta flott og börnin fara!"),
            ("sq", "🦅 @arben https://vipi.app/sq Libri i mikut qenka këtu!"),
            ("fi", "❄️ @mikko https://vipi.app/fi Asun Helsingissä; tuletko talossanikin?"),
            ("hu", "🎻 @zsolt https://vipi.app/hu Busszal megyek a házamban!"),
            ("et", "🌲 @kati https://vipi.app/et Elan Tallinnas ja ta olevat kohal!"),
            ("lt", "🏰 @jonas https://vipi.app/lt Labai džiaugiuosi ir nesijaudink!"),
            ("lv", "🌊 @anna https://vipi.app/lv Man tagad jāiet uz staciju Rīgā!"),
            ("sw", "🌍 @amina https://vipi.app/sw Ninakupenda sana, tulionana sokoni!")
        ]

        for (lang, text) in mixedUtf16Inputs {
            let msg = try await engine.explain(text: text, language: lang)
            XCTAssertEqual(msg.tokens.filter { $0.kind == "protected" }.count, 2, "\(lang) protected @handle + URL")
            assertExactUtf16Spans(input: text, tokens: msg.tokens, label: "\(lang)-utf16")
        }

        await engine.closeAll()
    }

    func testWave5LegacyV6SchemaWithoutUsageNotesIdWordFreqOrIsColloquial() async throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w5-legacy-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let legacyDB = dir.appendingPathComponent("legacy-v6.sqlite")
        try Self.createLegacyV6Database(at: legacyDB)

        let engine = GrammarEngine()
        let probes: [(String, String)] = [
            ("sk", "káva"),
            ("hr", "kava"),
            ("sr", "кафа"),
            ("bg", "кафе"),
            ("sl", "kava"),
            ("is", "kaffi"),
            ("sq", "kafe"),
            ("fi", "kahvi"),
            ("hu", "kávé"),
            ("et", "kohv"),
            ("lt", "kava"),
            ("lv", "kafija"),
            ("sw", "kahawa")
        ]
        for (lang, sample) in probes {
            let msg = try await engine.explain(text: sample, language: lang, databaseURL: legacyDB)
            XCTAssertTrue(msg.tokens.contains(where: \.resolved), "\(lang) legacy v6 fallback resolved tokens")
            XCTAssertEqual(msg.tokens.first?.primary?.shortGloss, "coffee", "\(lang) legacy gloss")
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

    private func materializePackURL(
        packsDir: URL,
        packFile: String,
        pinned: GrammarPackSpec,
        tempDir: URL
    ) throws -> URL {
        let rawURL = packsDir.appendingPathComponent(packFile)
        if FileManager.default.fileExists(atPath: rawURL.path) {
            return rawURL
        }
        let gzURL = packsDir.appendingPathComponent("\(packFile).gz")
        XCTAssertTrue(
            FileManager.default.fileExists(atPath: gzURL.path),
            "Expected compiled Wave 4C/5 pack (.sqlite or .sqlite.gz) at \(gzURL.path)"
        )
        let outURL = tempDir.appendingPathComponent(packFile)
        _ = try GrammarGzip.decompressFile(
            from: gzURL,
            to: outURL,
            maxOutputBytes: max(pinned.bytes, 128 * 1024 * 1024)
        )
        return outURL
    }

    private func resolveWave5PacksDir() throws -> URL {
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
            throw XCTSkip("Set VIPI_GRAMMAR_PACKS_DIR to run Wave 5 live SQLite verification")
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
            INSERT INTO lexicon VALUES ('káva','kava','','noun','f','káva','coffee','coffee','From Turkish kahve.','','','{}',10);
            INSERT INTO lexicon VALUES ('kava','kava','','noun','f','kava','coffee','coffee','From Turkish kahve.','','','{}',10);
            INSERT INTO lexicon VALUES ('кафа','kafa','','noun','f','кафа','coffee','coffee','From Turkish kahve.','','','{}',10);
            INSERT INTO lexicon VALUES ('кафе','кафе','kafe','noun','n','кафе','coffee','coffee','From Turkish kahve.','','','{}',10);
            INSERT INTO lexicon VALUES ('kaffi','kaffi','','noun','n','kaffi','coffee','coffee','From Danish kaffe.','','','{}',10);
            INSERT INTO lexicon VALUES ('kafe','kafe','','noun','f','kafe','coffee','coffee','From Turkish kahve.','','','{}',10);
            INSERT INTO lexicon VALUES ('kahvi','kahvi','','noun','','kahvi','coffee','coffee','From Swedish kaffe.','','','{}',10);
            INSERT INTO lexicon VALUES ('kávé','kávé','','noun','','kávé','coffee','coffee','From Turkish kahve.','','','{}',10);
            INSERT INTO lexicon VALUES ('kohv','kohv','','noun','','kohv','coffee','coffee','From German Kaffee.','','','{}',10);
            INSERT INTO lexicon VALUES ('kafija','kafija','','noun','f','kafija','coffee','coffee','From German Kaffee.','','','{}',10);
            INSERT INTO lexicon VALUES ('kahawa','kahawa','','noun','9/10','kahawa','coffee','coffee','From Arabic qahwa.','','','{}',10);
            """
        guard sqlite3_exec(handle, schemaSQL, nil, nil, nil) == SQLITE_OK else {
            throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
        }
    }
}
