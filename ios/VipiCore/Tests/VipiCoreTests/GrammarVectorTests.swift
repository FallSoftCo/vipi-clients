import Foundation
import XCTest

@testable import VipiCore

final class GrammarVectorTests: XCTestCase {
    private static let repoRoot: URL = {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
    }()

    private static let defaultPacksDir = "/home/ai/.gemini/antigravity-cli/scratch/vipi-grammar-lab/dist"

    private static let packFiles: [(lang: String, vectorFile: String, packFile: String)] = [
        ("ar", "arabic-grammar-vectors-v1.json", "arabic-grammar-msa-v1.sqlite"),
        ("de", "de-grammar-vectors-v1.json", "german-grammar-v1.sqlite"),
        ("es", "es-grammar-vectors-v1.json", "spanish-grammar-v1.sqlite"),
        ("ja", "ja-grammar-vectors-v1.json", "japanese-grammar-v1.sqlite"),
        ("ko", "ko-grammar-vectors-v1.json", "korean-grammar-v1.sqlite"),
        ("ru", "ru-grammar-vectors-v1.json", "russian-grammar-v1.sqlite"),
        ("tr", "tr-grammar-vectors-v1.json", "turkish-grammar-v1.sqlite"),
        ("zh", "zh-grammar-vectors-v1.json", "chinese-grammar-v1.sqlite")
    ]

    func testBundledCatalogParsesAndEnforcesSecurityGates() throws {
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let data = try Data(contentsOf: catalogURL)
        let catalog = try GrammarCatalogParser.parse(data)
        XCTAssertEqual(catalog.schema, "vipi-grammar-cdn-catalog-1")
        XCTAssertEqual(catalog.packCount, 8)
        XCTAssertEqual(catalog.packs.count, 8)
        for lang in GrammarLanguage.allCases {
            let pack = try XCTUnwrap(catalog.pack(for: lang.rawValue), "Missing pack for \(lang.rawValue)")
            XCTAssertTrue(pack.zeroGplLgplNc)
            XCTAssertEqual(pack.sha256.count, 64)
            XCTAssertEqual(pack.gzipSha256.count, 64)
            XCTAssertGreaterThan(pack.bytes, pack.gzipBytes)
            XCTAssertTrue(pack.path.hasSuffix(".sqlite.gz"))
            XCTAssertFalse(pack.path.contains(".."))
        }

        // Reject tampered schema & path traversal.
        let badSchema = String(decoding: data, as: UTF8.self)
            .replacingOccurrences(of: "vipi-grammar-cdn-catalog-1", with: "vipi-grammar-bad-0")
        XCTAssertThrowsError(try GrammarCatalogParser.parse(Data(badSchema.utf8)))

        let traversal = String(decoding: data, as: UTF8.self)
            .replacingOccurrences(of: "grammar-v1/ar/", with: "../escape/")
        XCTAssertThrowsError(try GrammarCatalogParser.parse(Data(traversal.utf8)))
    }

    func testNormalizersAndLanguageHelpers() {
        XCTAssertEqual(GrammarLanguage.resolve("ar-EG"), .ar)
        XCTAssertEqual(GrammarLanguage.resolve("zh_Hans"), .zh)
        XCTAssertEqual(GrammarLanguage.resolve("JA-jp"), .ja)
        XCTAssertNil(GrammarLanguage.resolve("xx"))
        XCTAssertTrue(GrammarLanguage.ar.isRTL)
        XCTAssertFalse(GrammarLanguage.es.isRTL)

        XCTAssertEqual(ArabicGrammarNormalizer.normAr("أَرِيدُ"), "اريد")
        XCTAssertEqual(ArabicGrammarNormalizer.normAr("إِلَى"), "الي")
        XCTAssertEqual(ArabicGrammarNormalizer.normAr("مَحَطَّة"), "محطه")
        XCTAssertEqual(ArabicGrammarNormalizer.skelAr("عَلَّمَ"), "علّم")
        XCTAssertEqual(ArabicGrammarNormalizer.extractTrailingTanween("غدًا"), "\u{064B}")

        XCTAssertEqual(EsGrammarAnalyzer.foldEs("Español"), "español")
        XCTAssertEqual(EsGrammarAnalyzer.foldEs("está"), "esta")
        XCTAssertEqual(RuGrammarAnalyzer.foldRu("Ёлка\u{0301}"), "елка")
        XCTAssertEqual(TrGrammarAnalyzer.foldTr("İSTANBUL"), "istanbul")
        XCTAssertEqual(TrGrammarAnalyzer.foldTr("IŞIK"), "ışık")
        XCTAssertEqual(JaGrammarAnalyzer.kataToHira("トウキョウ"), "とうきょう")
        XCTAssertEqual(JaGrammarAnalyzer.kanaToRomaji("は", isParticle: true), "wa")
        XCTAssertEqual(KoGrammarAnalyzer.romHangul("한국어"), "hangugeo")

        let prose = parseGrammarProse("Takes [[ar:genitive|genitive case]] after [[core:preposition|preposition]].")
        XCTAssertEqual(prose.count, 5)
        XCTAssertEqual(prose[1], .link(conceptId: "ar:genitive", label: "genitive case"))
    }

    func testCanonicalGoldenVectorsManifestContainsAll54Sentences() throws {
        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        var total = 0
        for item in Self.packFiles {
            let url = grammarDir.appendingPathComponent(item.vectorFile)
            let data = try Data(contentsOf: url)
            let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
            let vectors = try XCTUnwrap(obj["vectors"] as? [[String: Any]])
            total += vectors.count
        }
        XCTAssertEqual(total, 54)
    }

    func testAll54CanonicalVectorsAndCrossLanguageBridgesWhenPacksPresent() async throws {
        let envDir = ProcessInfo.processInfo.environment["VIPI_GRAMMAR_PACKS_DIR"]
        let packsDir = URL(fileURLWithPath: envDir ?? Self.defaultPacksDir, isDirectory: true)
        guard FileManager.default.fileExists(atPath: packsDir.path) else {
            throw XCTSkip("Grammar SQLite packs not present at \(packsDir.path)")
        }

        let engine = GrammarEngine()
        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        var verifiedCount = 0

        for item in Self.packFiles {
            let packURL = packsDir.appendingPathComponent(item.packFile)
            guard FileManager.default.fileExists(atPath: packURL.path) else {
                throw XCTSkip("Missing pack \(packURL.lastPathComponent)")
            }
            try await engine.openPack(language: item.lang, databaseURL: packURL)

            let crossLangTotal = await engine.allCrossLanguageCount(language: item.lang)
            XCTAssertEqual(crossLangTotal, 80, "\(item.lang): expected 10 topics x 8 languages = 80 cross_lang rows")

            let bridgeRows = await engine.crossLanguageRows(conceptId: "core:negation", language: item.lang)
            XCTAssertEqual(bridgeRows.count, 8, "\(item.lang): expected 8 languages for core:negation")

            let vecData = try Data(contentsOf: grammarDir.appendingPathComponent(item.vectorFile))
            let vecObj = try XCTUnwrap(JSONSerialization.jsonObject(with: vecData) as? [String: Any])
            let vectors = try XCTUnwrap(vecObj["vectors"] as? [[String: Any]])

            for vector in vectors {
                let name = vector["name"] as? String ?? "unnamed"
                let input = try XCTUnwrap(vector["input"] as? String, name)
                let result = try await engine.explain(text: input, language: item.lang)
                let expectedTokens = try XCTUnwrap(vector["tokens"] as? [[String: Any]], name)
                XCTAssertEqual(result.tokens.count, expectedTokens.count, "\(item.lang)/\(name) token count")

                for (idx, exp) in expectedTokens.enumerated() where idx < result.tokens.count {
                    let tok = result.tokens[idx]
                    XCTAssertEqual(tok.raw, exp["raw"] as? String, "\(item.lang)/\(name)[\(idx)] raw")
                    XCTAssertEqual(
                        tok.startUtf16, exp["start_utf16"] as? Int, "\(item.lang)/\(name)[\(idx)] startUtf16")
                    XCTAssertEqual(tok.endUtf16, exp["end_utf16"] as? Int, "\(item.lang)/\(name)[\(idx)] endUtf16")
                    if let expResolved = exp["resolved"] as? Bool {
                        let egyDialectResolved =
                            item.lang == "ar" && !expResolved && tok.resolved
                            && !(tok.primary?.dialectTag ?? "").isEmpty
                        XCTAssertTrue(
                            tok.resolved == expResolved || egyDialectResolved,
                            "\(item.lang)/\(name)[\(idx)] resolved got=\(tok.resolved) want=\(expResolved) dialect=\(tok.primary?.dialectTag ?? "")"
                        )
                    }
                    if let primary = tok.primary {
                        if let expLemma = exp["lemma"] as? String {
                            XCTAssertEqual(primary.lemma, expLemma, "\(item.lang)/\(name)[\(idx)] lemma")
                        }
                        if let expLemmaNorm = exp["lemma_norm"] as? String {
                            XCTAssertEqual(
                                ArabicGrammarNormalizer.normAr(primary.lemma),
                                expLemmaNorm,
                                "\(item.lang)/\(name)[\(idx)] lemma_norm"
                            )
                        }
                        if let expPos = exp["pos"] as? String {
                            XCTAssertEqual(primary.pos, expPos, "\(item.lang)/\(name)[\(idx)] pos")
                        }
                    }
                }
                verifiedCount += 1
            }
        }

        // Verify Arabic EGY Camel Morph fallback, sun-letter note, and dialect markers (matching MultiLangDeviceTest).
        let egyMsg = try await engine.explain(text: "ليه ما رديتش عليه؟", language: "ar")
        let egyTok = try XCTUnwrap(egyMsg.tokens.first(where: { $0.raw == "رديتش" }))
        XCTAssertTrue(egyTok.resolved)
        XCTAssertEqual(egyTok.primary?.dialectTag, "EGY")

        let sunMsg = try await engine.explain(text: "كُتِبَتِ الرِّسَالَةُ بِسُرْعَةٍ", language: "ar")
        XCTAssertEqual(sunMsg.tokens[0].primary?.features["per"], "3")
        XCTAssertTrue(sunMsg.tokens[1].primary?.sunMoonNote.hasPrefix("Sun letter") == true)

        let dialMsg = try await engine.explain(text: "أنا مش عايز أروح دلوقتي، شلونك؟", language: "ar")
        for dw in ["دلوقتي", "شلونك"] {
            let dt = try XCTUnwrap(dialMsg.tokens.first(where: { $0.raw == dw }))
            XCTAssertTrue(dt.resolved, "Expected Arabic dialect fallback to resolve \(dw)")
            XCTAssertFalse((dt.primary?.dialectTag ?? "").isEmpty, "Expected non-empty dialectTag for \(dw)")
        }

        await engine.closeAll()
        XCTAssertEqual(verifiedCount, 54)
    }

    func testLRUCacheEvictionBounded() {
        let cache = GrammarLRUCache<Int, String>(capacity: 4)
        for i in 0..<10 {
            cache.set(i, value: "v\(i)")
        }
        XCTAssertEqual(cache.count, 4)
        XCTAssertNil(cache.get(0))
        XCTAssertEqual(cache.get(9), "v9")
    }
}
