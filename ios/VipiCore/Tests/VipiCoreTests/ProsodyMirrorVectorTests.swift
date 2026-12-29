import Foundation
import VipiCore
import XCTest

/// Verifies every canonical Wave 1 language-production vector in
/// `qa/protocol/prosody-mirror-v1.json` (shared with Android `:core:test`) against pure Swift
/// `VipiCore` (`ProsodyMirrorCore`, `SpacedExposureScorer`, `LiveComposerLensPolicy`).
final class ProsodyMirrorVectorTests: XCTestCase {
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
            .appendingPathComponent("prosody-mirror-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private static func decodePcm16Base64(_ b64: String) throws -> [Double] {
        let data = try XCTUnwrap(Data(base64Encoded: b64))
        let count = data.count / 2
        var pcm = [Double](repeating: 0, count: count)
        data.withUnsafeBytes { raw in
            let ptr = raw.bindMemory(to: Int16.self)
            for i in 0..<count {
                pcm[i] = Double(Int16(littleEndian: ptr[i])) / 32_767.0
            }
        }
        return pcm
    }

    func testPitchAndGlottalCreakVectorsMatchCanonical() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["pitch_and_phonation_vectors"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 6)

        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let sr = try XCTUnwrap((entry["sample_rate"] as? NSNumber)?.intValue)
            let b64 = try XCTUnwrap(entry["pcm16_le_base64"] as? String)
            let expected = try XCTUnwrap(entry["expected"] as? [String: Any])
            let pcm = try Self.decodePcm16Base64(b64)

            let actual = ProsodyMirrorCore.analyzePitchAndPhonation(pcm16k: pcm, sampleRate: sr)

            XCTAssertEqual(
                actual.voicedFrames,
                try XCTUnwrap((expected["voiced_frames"] as? NSNumber)?.intValue),
                "voicedFrames case=\(name)"
            )
            XCTAssertEqual(
                actual.activeFrames,
                try XCTUnwrap((expected["active_frames"] as? NSNumber)?.intValue),
                "activeFrames case=\(name)"
            )
            XCTAssertEqual(
                actual.contourKind.rawValue,
                try XCTUnwrap(expected["contour_kind"] as? String),
                "contourKind case=\(name)"
            )
            XCTAssertEqual(
                actual.medianF0Hz,
                try XCTUnwrap((expected["median_f0_hz"] as? NSNumber)?.doubleValue),
                accuracy: 0.05,
                "medianF0Hz case=\(name)"
            )
            XCTAssertEqual(
                actual.slopeSemitones,
                try XCTUnwrap((expected["slope_semitones"] as? NSNumber)?.doubleValue),
                accuracy: 0.01,
                "slopeSemitones case=\(name)"
            )
            XCTAssertEqual(
                actual.rangeSemitones,
                try XCTUnwrap((expected["range_semitones"] as? NSNumber)?.doubleValue),
                accuracy: 0.01,
                "rangeSemitones case=\(name)"
            )
            if let expCreak = (expected["has_glottal_creak"] as? NSNumber)?.boolValue {
                XCTAssertEqual(actual.hasGlottalCreak, expCreak, "hasGlottalCreak case=\(name)")
            }
            if let expCreakRatio = (expected["creaky_frame_ratio"] as? NSNumber)?.doubleValue {
                XCTAssertEqual(
                    actual.creakyFrameRatio,
                    expCreakRatio,
                    accuracy: 0.005,
                    "creakyFrameRatio case=\(name)"
                )
            }
        }
    }

    func testDurationRatioAndChorusingVectorsMatchCanonical() throws {
        let root = try Self.loadVectors()
        let durCases = try XCTUnwrap(root["duration_ratio_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(durCases.count, 4)

        for entry in durCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let expected = try XCTUnwrap(entry["expected"] as? [String: Any])
            let cmp = ProsodyMirrorCore.compareRelativeDuration(
                learnerSegmentMs: try XCTUnwrap((entry["learner_seg_ms"] as? NSNumber)?.doubleValue),
                learnerWordMs: try XCTUnwrap((entry["learner_word_ms"] as? NSNumber)?.doubleValue),
                nativeSegmentMs: try XCTUnwrap((entry["native_seg_ms"] as? NSNumber)?.doubleValue),
                nativeWordMs: try XCTUnwrap((entry["native_word_ms"] as? NSNumber)?.doubleValue)
            )
            XCTAssertEqual(
                cmp.ratio,
                try XCTUnwrap((expected["ratio"] as? NSNumber)?.doubleValue),
                accuracy: 0.001,
                "ratio case=\(name)"
            )
            XCTAssertEqual(
                cmp.verdict.rawValue,
                try XCTUnwrap(expected["verdict"] as? String),
                "verdict case=\(name)"
            )
        }

        let chorusCases = try XCTUnwrap(root["chorusing_cadence_vectors"] as? [[String: Any]])
        for entry in chorusCases {
            let passIndex = try XCTUnwrap((entry["pass_index"] as? NSNumber)?.intValue)
            let step = ProsodyMirrorCore.chorusingStep(passIndex: passIndex)
            XCTAssertEqual(
                step.playbackRate,
                try XCTUnwrap((entry["expected_rate"] as? NSNumber)?.doubleValue),
                accuracy: 1e-6
            )
            XCTAssertEqual(
                step.preservePitch,
                try XCTUnwrap((entry["preserve_pitch"] as? NSNumber)?.boolValue)
            )
            XCTAssertEqual(
                step.consumesImmersionQuota,
                try XCTUnwrap((entry["consumes_immersion_quota"] as? NSNumber)?.boolValue)
            )
        }
    }

    func testProductionGraduationAndComposerMirrorVectorsMatchCanonical() throws {
        let root = try Self.loadVectors()
        let gradCases = try XCTUnwrap(root["production_graduation_vectors"] as? [[String: Any]])
        for entry in gradCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let rec = try XCTUnwrap((entry["receptive_count"] as? NSNumber)?.intValue)
            let prod = try XCTUnwrap((entry["produced_count"] as? NSNumber)?.intValue)
            XCTAssertEqual(
                SpacedExposureScorer.productionStage(receptiveCount: rec, producedCount: prod).rawValue,
                try XCTUnwrap(entry["expected_stage"] as? String),
                "stage case=\(name)"
            )
            XCTAssertEqual(
                SpacedExposureScorer.needsProductionNudge(receptiveCount: rec, producedCount: prod),
                try XCTUnwrap((entry["needs_nudge"] as? NSNumber)?.boolValue),
                "nudge case=\(name)"
            )
        }

        // Verify backwards-compatible Codable decode of legacy EncounterRecord without producedCount.
        let legacyJSON = #"{"language":"es","lemma":"mañana","count":6,"firstSeenAt":100,"lastSeenAt":200}"#
        let decoded = try JSONDecoder().decode(
            SpacedExposureScorer.EncounterRecord.self,
            from: Data(legacyJSON.utf8)
        )
        XCTAssertEqual(decoded.producedCount, 0)
        XCTAssertNil(decoded.lastProducedAt)

        let compCases = try XCTUnwrap(root["composer_production_vectors"] as? [[String: Any]])
        for entry in compCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let dir = LiveComposerLensPolicy.resolveLensDirection(
                draftLanguage: entry["draft_lang"] as? String,
                knownLanguage: try XCTUnwrap(entry["known_lang"] as? String),
                targetLanguage: try XCTUnwrap(entry["target_lang"] as? String)
            )
            XCTAssertEqual(
                dir.rawValue,
                try XCTUnwrap(entry["expected_direction"] as? String),
                "direction case=\(name)"
            )
            let pin = LiveComposerLensPolicy.shouldPinVoiceTeleprompter(
                lensVisible: try XCTUnwrap((entry["lens_visible"] as? NSNumber)?.boolValue),
                holdingVoiceCapture: try XCTUnwrap((entry["holding_voice"] as? NSNumber)?.boolValue),
                direction: dir
            )
            XCTAssertEqual(
                pin,
                try XCTUnwrap((entry["pin_teleprompter"] as? NSNumber)?.boolValue),
                "teleprompter case=\(name)"
            )
        }
    }
}
