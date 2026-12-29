import Foundation
import XCTest
@testable import VipiCore

final class PronunciationGopVectorTests: XCTestCase {
    private struct VectorFile: Decodable {
        struct ExpectedPhone: Decodable {
            let target_id: Int
            let start_frame: Int
            let end_frame: Int
            let duration_ms: Double
            let gop_log_prob: Double
            let heard_id: Int
        }
        struct AlignCase: Decodable {
            let id: String
            let blank_id: Int
            let frame_ms: Double
            let target_ids: [Int]
            let log_probs: [[Double]]
            let expected: [ExpectedPhone]
        }
        struct FusionCase: Decodable {
            let id: String
            let raw_gop: Double
            let native_ref_gop: Double
            let pitch_mae_semi: Double
            let expected_creaky: Bool
            let learner_creaky_prob: Double
            let expected_breathy: Bool
            let learner_breathy_prob: Double
            let relative_duration_ratio: Double
            let tone_sensitive: Bool
            let length_sensitive: Bool
            let expected_verdict: String
        }
        let schema_version: Int
        let alignment_cases: [AlignCase]
        let fusion_cases: [FusionCase]
    }

    private func loadVectors() throws -> VectorFile {
        var dir = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        for _ in 0..<8 {
            let candidate = dir.appendingPathComponent("qa/protocol/pronunciation-gop-vectors-v1.json")
            if FileManager.default.fileExists(atPath: candidate.path) {
                return try JSONDecoder().decode(VectorFile.self, from: Data(contentsOf: candidate))
            }
            dir.deleteLastPathComponent()
        }
        XCTFail("Missing qa/protocol/pronunciation-gop-vectors-v1.json")
        throw NSError(domain: "PronunciationGopVectorTests", code: 1)
    }

    func testCtcViterbiGopVectorsMatchCanonical() throws {
        let vectors = try loadVectors()
        XCTAssertEqual(vectors.schema_version, 1)
        XCTAssertFalse(PronunciationGopCore.consumesImmersionQuota)

        for ac in vectors.alignment_cases {
            let actual = PronunciationGopCore.alignAndScoreGop(
                logProbs: ac.log_probs,
                targetIDs: ac.target_ids,
                blankID: ac.blank_id,
                frameMs: ac.frame_ms
            )
            XCTAssertEqual(actual.count, ac.expected.count, ac.id)
            for (got, exp) in zip(actual, ac.expected) {
                XCTAssertEqual(got.targetID, exp.target_id, ac.id)
                XCTAssertEqual(got.startFrame, exp.start_frame, ac.id)
                XCTAssertEqual(got.endFrame, exp.end_frame, ac.id)
                XCTAssertEqual(got.durationMs, exp.duration_ms, accuracy: 1e-3, ac.id)
                XCTAssertEqual(got.gopLogProb, exp.gop_log_prob, accuracy: 1e-4, ac.id)
                XCTAssertEqual(got.heardID, exp.heard_id, ac.id)
            }
        }
    }

    func testDualHeadBossLanguageFusionVectorsMatchCanonical() throws {
        let vectors = try loadVectors()
        for fc in vectors.fusion_cases {
            let input = PronunciationGopCore.DualHeadFusionInput(
                rawGop: fc.raw_gop,
                nativeRefGop: fc.native_ref_gop,
                pitchMaeSemi: fc.pitch_mae_semi,
                expectedCreaky: fc.expected_creaky,
                learnerCreakyProb: fc.learner_creaky_prob,
                expectedBreathy: fc.expected_breathy,
                learnerBreathyProb: fc.learner_breathy_prob,
                relativeDurationRatio: fc.relative_duration_ratio,
                toneSensitive: fc.tone_sensitive,
                lengthSensitive: fc.length_sensitive
            )
            let actual = PronunciationGopCore.fuseDualHeadPhoneFeedback(input)
            XCTAssertEqual(actual.rawValue, fc.expected_verdict, "Fusion mismatch on \(fc.id)")
        }
    }
}
