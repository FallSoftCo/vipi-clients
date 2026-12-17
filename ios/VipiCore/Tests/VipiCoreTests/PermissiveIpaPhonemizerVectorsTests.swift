import Foundation
import VipiCore
import XCTest

/// Verifies exact byte-for-byte parity between Swift `VipiCore` `PermissiveIpaPhonemizer` and the
/// shared canonical fixture `qa/protocol/phonemizer-vectors-v1.json` (also asserted by Android
/// `:core:test`).
final class PermissiveIpaPhonemizerVectorsTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        let fileURL = URL(fileURLWithPath: #filePath)
        let repoRoot =
            fileURL
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let fixtureURL =
            repoRoot
            .appendingPathComponent("qa")
            .appendingPathComponent("protocol")
            .appendingPathComponent("phonemizer-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testSupportedLanguageSetMatchesCanonicalFixture() throws {
        let root = try Self.loadVectors()
        let expected = Set(try XCTUnwrap(root["supported_languages"] as? [String]))
        XCTAssertEqual(PermissiveIpaPhonemizer.supportedLanguages, expected)
        for lang in expected {
            XCTAssertTrue(PermissiveIpaPhonemizer.supports(lang), "Expected support for \(lang)")
            XCTAssertTrue(
                PermissiveIpaPhonemizer.supports("\(lang.uppercased())_XX"),
                "Expected regional BCP-47 support for \(lang)")
        }
        XCTAssertFalse(PermissiveIpaPhonemizer.supports("en"))
        XCTAssertFalse(PermissiveIpaPhonemizer.supports("zz"))
    }

    func testAllGoldenPhonemizeVectorsMatchExactIpaSequences() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["phonemize_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 40)
        var coveredLanguages: Set<String> = []
        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let language = try XCTUnwrap(entry["language"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expected = try XCTUnwrap(entry["expected_clauses"] as? [String])
            let actual = PermissiveIpaPhonemizer.phonemize(input, language: language)
            XCTAssertEqual(actual, expected, "Phonemizer mismatch for vector '\(id)' (\(language))")
            let canonical = PermissiveIpaPhonemizer.canonicalLanguage(language)
            if PermissiveIpaPhonemizer.supportedLanguages.contains(canonical) && !expected.isEmpty {
                coveredLanguages.insert(canonical)
            }
        }
        XCTAssertEqual(
            coveredLanguages,
            PermissiveIpaPhonemizer.supportedLanguages,
            "Every supported rule_ipa language must be exercised by non-empty golden vectors")
    }

    func testAllPiperEncodingVectorsMatchExactTokenIds() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["piper_encoding_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 5)
        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let sentence = try XCTUnwrap(entry["sentence"] as? String)
            let useNFC = try XCTUnwrap(entry["use_nfc"] as? Bool)
            let matchMultiChar = try XCTUnwrap(entry["match_multi_char"] as? Bool)
            let rawMap = try XCTUnwrap(entry["phoneme_id_map"] as? [String: [Int]])
            let expected = try XCTUnwrap(entry["expected_ids"] as? [Int]).map(Int64.init)
            let actual = PiperPhonemeEncoder.encode(
                sentence,
                phonemeIdMap: rawMap,
                useNFC: useNFC,
                matchMultiChar: matchMultiChar)
            XCTAssertEqual(actual, expected, "Piper ID encoding mismatch for vector '\(id)'")
        }
    }
}
