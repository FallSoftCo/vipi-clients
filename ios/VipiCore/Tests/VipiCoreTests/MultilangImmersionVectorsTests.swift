import Foundation
import XCTest
@testable import VipiCore

/// Verifies exact byte-for-byte cross-platform parity between Swift `VipiCore` and the shared
/// canonical fixture `qa/protocol/multilang-immersion-vectors-v1.json` (also asserted by Kotlin
/// `:core:test` and `:app:testDebugUnitTest`).
final class MultilangImmersionVectorsTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let url = repoRoot.appendingPathComponent("qa/protocol/multilang-immersion-vectors-v1.json")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testAllFourLexiconsLoadAndMatchPinnedProvenanceMetadata() throws {
        let root = try loadVectors()
        let lexicons = try XCTUnwrap(root["lexicons"] as? [String: [String: Any]])
        for lang in LexiconReadings.supportedLanguages {
            let meta = try XCTUnwrap(lexicons[lang])
            let reader = try XCTUnwrap(LexiconReadings.shared(for: lang))
            let minEntries = try XCTUnwrap(meta["min_entries"] as? Int)
            XCTAssertGreaterThanOrEqual(reader.entryCount, minEntries, "Entry count too low for \(lang)")
            XCTAssertEqual(
                LexiconReadings.policy(for: lang),
                "\(try XCTUnwrap(meta["policy"] as? String)):\(try XCTUnwrap(meta["sha256"] as? String))"
            )
        }
    }

    func testReadingVectorsMatchExactReadingsPiecesAndZeroArtifacts() throws {
        let root = try loadVectors()
        let forbidden = try XCTUnwrap(root["forbidden_artifacts"] as? [String])
        let vectors = try XCTUnwrap(root["reading_vectors"] as? [[String: Any]])
        for entry in vectors {
            let name = try XCTUnwrap(entry["name"] as? String)
            let lang = try XCTUnwrap(entry["language"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expected = try XCTUnwrap(entry["expected_reading"] as? String)
            if lang == "ug" {
                let res = UyghurReadings.resolve(input)
                XCTAssertEqual(res.reading, expected, "Mismatch for \(name)")
                XCTAssertEqual(res.pieces.map(\.rendered).joined(), res.reading, "Piece concat for \(name)")
                XCTAssertFalse(
                    UyghurReadings.containsRemainingArabicLetters(res.reading),
                    "Remaining Arabic in \(name)")
            } else {
                let reader = try XCTUnwrap(LexiconReadings.shared(for: lang))
                let res = reader.resolve(input)
                XCTAssertEqual(res.reading, expected, "Mismatch for \(name)")
                XCTAssertEqual(res.pieces.map(\.source).joined(), input, "Source concat for \(name)")
                XCTAssertEqual(
                    res.pieces.map(\.rendered).joined().replacingOccurrences(of: " ", with: ""),
                    res.reading.replacingOccurrences(of: " ", with: ""),
                    "Rendered concat for \(name)")
                for artifact in forbidden {
                    XCTAssertFalse(res.reading.contains(artifact), "Artifact \(artifact) in \(name): \(res.reading)")
                }
            }
        }
    }

    func testIndoAryanAndMacedonianScriptFixesMatchVectors() throws {
        let root = try loadVectors()
        for entry in try XCTUnwrap(root["indo_aryan_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let res = IndoAryanReadings.resolve(input, language: try XCTUnwrap(entry["language"] as? String))
            XCTAssertEqual(res.reading, try XCTUnwrap(entry["expected_reading"] as? String), name)
            XCTAssertEqual(res.pieces.map(\.source).joined(), input, name)
        }
        for entry in try XCTUnwrap(root["mk_ipa_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let ipa = PermissiveIpaNonLatinRules.phonemizeMacedonian(Array(input.unicodeScalars))
            XCTAssertTrue(ipa.contains("i") && ipa.contains("ɛ"), "\(name): \(ipa)")
        }
    }

    func testGate3DoubleArticleAndFunctionWordVectorsMatch() throws {
        let root = try loadVectors()
        for entry in try XCTUnwrap(root["gate3_multilang_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let actual = TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: try XCTUnwrap(entry["isolated"] as? String),
                fullSentenceTranslation: try XCTUnwrap(entry["sentence"] as? String),
                targetLanguage: try XCTUnwrap(entry["lang"] as? String)
            )
            XCTAssertEqual(actual, try XCTUnwrap(entry["expected"] as? Bool), "Gate 3 mismatch for \(name)")
        }
        for entry in try XCTUnwrap(root["double_article_vectors"] as? [[String: Any]]) {
            let actual = TranslationIntegrityGuard.stripRedundantLeadingArticle(
                sourcePrefix: try XCTUnwrap(entry["source_prefix"] as? String),
                translation: try XCTUnwrap(entry["translation"] as? String),
                targetLanguage: try XCTUnwrap(entry["target"] as? String)
            )
            XCTAssertEqual(actual, try XCTUnwrap(entry["expected"] as? String))
        }
        for entry in try XCTUnwrap(root["function_word_vectors"] as? [[String: Any]]) {
            let word = try XCTUnwrap(entry["word"] as? String)
            let actual = TranslationIntegrityGuard.isLowPriorityFunctionWord(
                word, language: try XCTUnwrap(entry["lang"] as? String))
            XCTAssertEqual(actual, try XCTUnwrap(entry["expected"] as? Bool), word)
        }
    }
}
