import Foundation
import XCTest
@testable import VipiCore

/// Verifies exact byte-for-byte cross-platform parity between Swift `VipiCore` (`ArabicReadings`
/// and `TranslationIntegrityGuard`) and the shared canonical fixture
/// `qa/protocol/arabic-immersion-vectors-v1.json` (also asserted by Kotlin `:core:test` and
/// `:app:testDebugUnitTest`).
final class ArabicImmersionVectorsTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let url = repoRoot.appendingPathComponent("qa/protocol/arabic-immersion-vectors-v1.json")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testBundledArabicLexiconLoadsAllEntriesAndMatchesPolicyMetadata() throws {
        let root = try loadVectors()
        XCTAssertEqual(root["lexicon_policy"] as? String, ArabicReadings.policy)
        XCTAssertEqual(root["lexicon_sha256"] as? String, ArabicReadings.dataSHA256)
        XCTAssertGreaterThanOrEqual(ArabicReadings.shared.entryCount, 20_000)
    }

    func testAllGate3ArabicAttestationVectorsMatchExactExpectation() throws {
        let root = try loadVectors()
        let cases = try XCTUnwrap(root["gate3_arabic_attestation_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 30)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let isolated = try XCTUnwrap(entry["isolated"] as? String)
            let sentence = try XCTUnwrap(entry["sentence"] as? String)
            let expected = try XCTUnwrap(entry["expected"] as? Bool)
            let actual = TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: isolated,
                fullSentenceTranslation: sentence,
                targetLanguage: "ar"
            )
            XCTAssertEqual(actual, expected, "Gate 3 mismatch for '\(name)' (\(isolated) in \(sentence))")
        }
    }

    func testAllArabicReadingVectorsMatchExactLatinPiecesAndZeroArtifacts() throws {
        let root = try loadVectors()
        let forbidden = try XCTUnwrap(root["forbidden_artifacts"] as? [String])
        let cases = try XCTUnwrap(root["arabic_reading_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 15)
        let reader = ArabicReadings.shared
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expectedReading = try XCTUnwrap(entry["expected_reading"] as? String)
            let rawPieces = try XCTUnwrap(entry["expected_pieces"] as? [[String: Any]])
            let expectedPieces: [ArabicReadings.Piece] = try rawPieces.map { p in
                ArabicReadings.Piece(
                    startUTF16: try XCTUnwrap(p["start"] as? Int),
                    endUTF16: try XCTUnwrap(p["end"] as? Int),
                    source: try XCTUnwrap(p["source"] as? String),
                    rendered: try XCTUnwrap(p["rendered"] as? String)
                )
            }

            let result = reader.resolve(input)
            XCTAssertEqual(result.reading, expectedReading, "Reading mismatch for '\(name)' (\(input))")
            XCTAssertEqual(result.pieces, expectedPieces, "Pieces mismatch for '\(name)' (\(input))")
            XCTAssertEqual(result.pieces.map(\.source).joined(), input, "Source concat mismatch for '\(name)'")
            XCTAssertEqual(
                result.pieces.map(\.rendered).joined(), result.reading, "Rendered concat mismatch for '\(name)'")
            for artifact in forbidden {
                XCTAssertFalse(
                    result.reading.contains(artifact),
                    "Forbidden ISO-233 artifact '\(artifact)' in '\(name)': \(result.reading)")
            }
            XCTAssertFalse(
                FullReadingRequirement.needsReading(result.reading),
                "Remaining non-Latin script in '\(name)': \(result.reading)")
        }
    }

    @MainActor func testFullReadingCacheAcceptsMalayalamSerbianUyghurAndArabic() async {
        let cache = FullReadingCache(policy: "test-non-latin-languages") { text, lang in
            FullReading(text: "reading-\(lang)-\(text.count)", provenance: .localTransliteration)
        }
        for (lang, sample) in [
            ("ar", "مرحبا"),
            ("ml", "നമസ്കാരം"),
            ("sr", "Здраво"),
            ("ug", "ياخشىمۇسىز")
        ] {
            let resolved = await cache.resolve(text: sample, language: lang)
            XCTAssertNotNil(resolved, "FullReadingCache must support '\(lang)'")
        }
    }
}
