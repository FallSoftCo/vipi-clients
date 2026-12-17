import Foundation
import XCTest
@testable import VipiCore

final class BergamotCatalogCoreTests: XCTestCase {
    func testCanonicalRepoCatalogHas64LanguagesIncludingSwahiliAndSixBonusLanguages() throws {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let catalogURL = repoRoot.appendingPathComponent("data/translation/bergamot-ios-catalog-v1.json")
        let data = try Data(contentsOf: catalogURL)
        let catalog = try BergamotCatalogParser.parse(data)
        XCTAssertEqual(catalog.schema, BergamotCatalogParser.schema)
        XCTAssertEqual(catalog.cdnBaseUrl, "https://voices.mambovipi.app")
        XCTAssertEqual(catalog.cdnPrefix, "models/bergamot/v1")
        XCTAssertEqual(catalog.packCount, 63)
        XCTAssertEqual(catalog.languageCount, 64)
        XCTAssertEqual(Set(catalog.languages.keys), BergamotCatalogParser.supportedPackCodes)

        let sw = try XCTUnwrap(catalog.language(for: "sw"))
        XCTAssertEqual(sw.license, "CC-BY-4.0")
        XCTAssertNotNil(sw.enToXx.modelFile)
        XCTAssertNotNil(sw.xxToEn.modelFile)
        XCTAssertNotNil(sw.xxToEn.lexFile)

        for opusCode in ["sw", "cy", "eo", "ga", "ht", "mk", "mt"] {
            XCTAssertEqual(catalog.language(for: opusCode)?.license, "CC-BY-4.0", opusCode)
        }
        for bonusCode in ["az", "bs", "eu", "ml", "sr", "ug"] {
            XCTAssertEqual(catalog.language(for: bonusCode)?.license, "MPL-2.0", bonusCode)
        }
        XCTAssertNil(catalog.language(for: "ka"), "Georgian en->ka mojibake must remain excluded")
        XCTAssertFalse(BergamotCatalogParser.supportsPair(source: "en", target: "ka"))
        XCTAssertTrue(BergamotCatalogParser.supportsPair(source: "en", target: "sw"))
        XCTAssertTrue(BergamotCatalogParser.supportsPair(source: "es", target: "sw"))
        XCTAssertEqual(BergamotCatalogParser.requiredPacks(source: "es", target: "sw"), ["es", "sw"])
        XCTAssertEqual(BergamotCatalogParser.requiredPacks(source: "en", target: "sw"), ["sw"])
    }

    func testCatalogParserRejectsInsecureURLTraversalBadShaAndOversize() throws {
        let validSha = String(repeating: "a", count: 64)
        func makeJSON(
            base: String = "https://voices.mambovipi.app",
            path: String = "models/bergamot/v1/sw/en_to_xx/model.ensw.intgemm.alphas.bin-aaaaaaaaaaaa.zst",
            compSha: String = validSha,
            rawBytes: Int64 = 1024
        ) -> Data {
            let text = """
                {
                  "schema": "vipi-bergamot-cdn-catalog-1",
                  "generated_at": "2026-12-17T00:00:00Z",
                  "cdn_base_url": "\(base)",
                  "cdn_prefix": "models/bergamot/v1",
                  "pivot_language": "en",
                  "languages": [
                    {
                      "vipi_code": "sw",
                      "name_en": "Swahili",
                      "pack_name": "bergamot_sw",
                      "license": "CC-BY-4.0",
                      "source_provider": "Helsinki-NLP OPUS-MT",
                      "directions": {
                        "en_to_xx": {
                          "source": "en", "target": "sw", "version": "1", "architecture": "tiny", "license": "CC-BY-4.0",
                          "files": [
                            {"file_type": "model", "name": "model.bin", "path": "\(path)", "compressed_bytes": 512, "compressed_sha256": "\(compSha)", "decompressed_bytes": \(rawBytes), "decompressed_sha256": "\(validSha)"},
                            {"file_type": "vocab", "name": "vocab.spm", "path": "models/bergamot/v1/sw/en_to_xx/vocab.spm-aaaaaaaaaaaa.zst", "compressed_bytes": 128, "compressed_sha256": "\(validSha)", "decompressed_bytes": 256, "decompressed_sha256": "\(validSha)"}
                          ]
                        },
                        "xx_to_en": {
                          "source": "sw", "target": "en", "version": "1", "architecture": "tiny", "license": "CC-BY-4.0",
                          "files": [
                            {"file_type": "model", "name": "model.bin", "path": "models/bergamot/v1/sw/xx_to_en/model.bin-aaaaaaaaaaaa.zst", "compressed_bytes": 512, "compressed_sha256": "\(validSha)", "decompressed_bytes": 1024, "decompressed_sha256": "\(validSha)"},
                            {"file_type": "vocab", "name": "vocab.spm", "path": "models/bergamot/v1/sw/xx_to_en/vocab.spm-aaaaaaaaaaaa.zst", "compressed_bytes": 128, "compressed_sha256": "\(validSha)", "decompressed_bytes": 256, "decompressed_sha256": "\(validSha)"}
                          ]
                        }
                      }
                    }
                  ]
                }
                """
            return Data(text.utf8)
        }

        XCTAssertNoThrow(try BergamotCatalogParser.parse(makeJSON()))
        XCTAssertThrowsError(try BergamotCatalogParser.parse(makeJSON(base: "http://voices.mambovipi.app")))
        XCTAssertThrowsError(try BergamotCatalogParser.parse(makeJSON(base: "http://127.0.0.1:8080")))
        XCTAssertNoThrow(
            try BergamotCatalogParser.parse(makeJSON(base: "http://127.0.0.1:8080"), allowLoopbackHTTP: true))
        XCTAssertThrowsError(
            try BergamotCatalogParser.parse(makeJSON(path: "models/bergamot/v1/../../etc/passwd.zst")))
        XCTAssertThrowsError(
            try BergamotCatalogParser.parse(makeJSON(path: "v1/es/core.vpack.zst")))
        XCTAssertThrowsError(try BergamotCatalogParser.parse(makeJSON(compSha: "deadbeef")))
        XCTAssertThrowsError(
            try BergamotCatalogParser.parse(makeJSON(rawBytes: BergamotCatalogParser.maxDecompressedFileBytes + 1)))
    }

    func testBergamotTextGuardPreservesCodeURLsHandlesAndBlankLines() throws {
        let input = "Check `git status` at https://vipi.app/docs (see @friend_1).\n\n```\nlet x = 1\n```\nDone!"
        let masked = BergamotTextGuard.maskLiterals(input)
        XCTAssertEqual(masked.placeholders.count, 4)
        XCTAssertFalse(masked.masked.contains("git status"))
        XCTAssertFalse(masked.masked.contains("https://vipi.app/docs"))
        XCTAssertFalse(masked.masked.contains("@friend_1"))

        let segments = BergamotTextGuard.splitPreservingLayout(masked.masked, placeholders: masked.placeholders)
        XCTAssertEqual(segments.count, 4)
        XCTAssertTrue(segments[0].needsTranslation)
        XCTAssertFalse(segments[1].needsTranslation)
        XCTAssertFalse(segments[2].needsTranslation)
        XCTAssertTrue(segments[3].needsTranslation)

        let simulated = BergamotTextGuard.reassemble(
            segments: segments,
            translatedCores: [
                "Angalia vcod 1 v kwenye VURL0V (tazama VUSR0V).",
                "",
                segments[2].core,
                "Imekamilika!"
            ])
        let restored = try XCTUnwrap(BergamotTextGuard.restoreLiterals(simulated, placeholders: masked.placeholders))
        XCTAssertEqual(
            restored,
            "Angalia `git status` kwenye https://vipi.app/docs (tazama @friend_1).\n\n```\nlet x = 1\n```\nImekamilika!"
        )
    }
}
