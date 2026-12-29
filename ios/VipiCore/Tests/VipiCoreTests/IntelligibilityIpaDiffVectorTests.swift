import Foundation
import XCTest
@testable import VipiCore

final class IntelligibilityIpaDiffVectorTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let candidates = [
            URL(fileURLWithPath: #filePath)
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .appendingPathComponent("qa/protocol/intelligibility-ipa-diff-v1.json"),
            URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
                .appendingPathComponent("../../qa/protocol/intelligibility-ipa-diff-v1.json")
        ]
        guard let url = candidates.first(where: { FileManager.default.fileExists(atPath: $0.path) }) else {
            XCTFail("Missing qa/protocol/intelligibility-ipa-diff-v1.json")
            throw CancellationError()
        }
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testIpaDiffVectorsMatchCanonicalFixture() throws {
        let root = try loadVectors()
        let vectors = try XCTUnwrap(root["ipa_diff_vectors"] as? [[String: Any]])
        XCTAssertEqual(vectors.count, 5)
        for v in vectors {
            let name = try XCTUnwrap(v["name"] as? String)
            let res = IntelligibilityIpaDiffCore.compareAsrIntelligibility(
                intendedText: try XCTUnwrap(v["intended_text"] as? String),
                heardText: try XCTUnwrap(v["heard_text"] as? String),
                intendedIpa: try XCTUnwrap(v["intended_ipa"] as? String),
                heardIpa: try XCTUnwrap(v["heard_ipa"] as? String)
            )
            XCTAssertEqual(res.isExactMatch, try XCTUnwrap(v["expected_exact"] as? Bool), name)
            XCTAssertEqual(
                res.intelligibilityScore,
                try XCTUnwrap(v["expected_score"] as? Double),
                accuracy: 1e-4,
                name
            )
            XCTAssertEqual(res.firstContrast?.kind.rawValue, v["expected_contrast_kind"] as? String, name)
            XCTAssertEqual(res.firstContrast?.intendedPhone, v["expected_intended_phone"] as? String, name)
            XCTAssertEqual(res.firstContrast?.heardPhone, v["expected_heard_phone"] as? String, name)
        }
    }

    func testKaraokeCursorVectorsMatchCanonicalFixture() throws {
        let root = try loadVectors()
        let vectors = try XCTUnwrap(root["karaoke_cursor_vectors"] as? [[String: Any]])
        XCTAssertEqual(vectors.count, 4)
        for v in vectors {
            let name = try XCTUnwrap(v["name"] as? String)
            let res = IntelligibilityIpaDiffCore.advanceKaraokeCursor(
                expectedWords: try XCTUnwrap(v["expected_words"] as? [String]),
                spokenTranscript: try XCTUnwrap(v["spoken_transcript"] as? String),
                currentCursor: try XCTUnwrap(v["current_cursor"] as? Int),
                lookahead: try XCTUnwrap(v["lookahead"] as? Int)
            )
            XCTAssertEqual(res.nextCursor, try XCTUnwrap(v["expected_next_cursor"] as? Int), name)
            XCTAssertEqual(res.newlyClearedIndices, try XCTUnwrap(v["expected_newly_cleared"] as? [Int]), name)
            XCTAssertEqual(
                res.completedFraction,
                try XCTUnwrap(v["expected_completed_fraction"] as? Double),
                accuracy: 1e-6,
                name
            )
        }
    }

    func testBlurRecallVectorsMatchCanonicalFixture() throws {
        let root = try loadVectors()
        let vectors = try XCTUnwrap(root["blur_recall_vectors"] as? [[String: Any]])
        XCTAssertEqual(vectors.count, 4)
        for v in vectors {
            let name = try XCTUnwrap(v["name"] as? String)
            let outcome = IntelligibilityIpaDiffCore.evaluateRecallAttempt(
                target: try XCTUnwrap(v["target"] as? String),
                attempt: try XCTUnwrap(v["attempt"] as? String)
            )
            XCTAssertEqual(outcome.rawValue, try XCTUnwrap(v["expected_outcome"] as? String), name)
        }
    }
}
