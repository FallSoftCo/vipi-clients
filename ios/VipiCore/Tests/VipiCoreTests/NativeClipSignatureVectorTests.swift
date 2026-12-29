import Foundation
import XCTest
@testable import VipiCore

final class NativeClipSignatureVectorTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let candidates = [
            URL(fileURLWithPath: #filePath)
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .appendingPathComponent("qa/protocol/native-clip-signature-v1.json"),
            URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
                .appendingPathComponent("../../qa/protocol/native-clip-signature-v1.json")
        ]
        guard let url = candidates.first(where: { FileManager.default.fileExists(atPath: $0.path) }) else {
            XCTFail("Missing qa/protocol/native-clip-signature-v1.json")
            throw CancellationError()
        }
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testValidAndInvalidSignatureVectorsMatchCanonicalFixture() throws {
        let root = try loadVectors()
        let valid = try XCTUnwrap(root["valid_signatures"] as? [[String: Any]])
        XCTAssertEqual(valid.count, 3)
        for v in valid {
            let name = try XCTUnwrap(v["name"] as? String)
            let wire = try XCTUnwrap(v["wire_json"] as? String)
            let sig = try XCTUnwrap(NativeClipSignatureCore.decodeValidated(jsonData: Data(wire.utf8)), name)
            XCTAssertEqual(sig.language, try XCTUnwrap(v["expected_language"] as? String), name)
            XCTAssertEqual(sig.dialect, try XCTUnwrap(v["expected_dialect"] as? String), name)
            XCTAssertEqual(sig.ipaTokens.count, try XCTUnwrap(v["expected_phone_count"] as? Int), name)
            XCTAssertEqual(sig.hasCreakyPhonation, try XCTUnwrap(v["expected_has_creaky"] as? Bool), name)
            XCTAssertEqual(sig.hasBreathyPhonation, try XCTUnwrap(v["expected_has_breathy"] as? Bool), name)
            let reencoded = try JSONEncoder().encode(sig)
            XCTAssertEqual(NativeClipSignatureCore.decodeValidated(jsonData: reencoded), sig, name)
        }

        let invalid = try XCTUnwrap(root["invalid_signatures"] as? [[String: Any]])
        XCTAssertEqual(invalid.count, 5)
        for v in invalid {
            let name = try XCTUnwrap(v["name"] as? String)
            let wire = try XCTUnwrap(v["wire_json"] as? String)
            XCTAssertNil(NativeClipSignatureCore.decodeValidated(jsonData: Data(wire.utf8)), name)
        }
    }

    func testCalibrationLifecycleAndEvictionVectorsMatchCanonicalFixture() throws {
        let root = try loadVectors()
        XCTAssertFalse(NativeClipSignatureCore.consumesImmersionQuota)

        for v in try XCTUnwrap(root["calibration_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(v["name"] as? String)
            let learner = try XCTUnwrap(v["learner_lp"] as? Double)
            let native = try XCTUnwrap(v["native_lp"] as? Double)
            let tol = try XCTUnwrap(v["tolerance"] as? Double)
            let margin = NativeClipSignatureCore.calibratedMargin(
                learnerLogProb: learner,
                nativeBaselineLogProb: native,
                tolerance: tol
            )
            XCTAssertEqual(margin, try XCTUnwrap(v["expected_margin"] as? Double), accuracy: 1e-6, name)
            XCTAssertEqual(
                NativeClipSignatureCore.passesCalibratedPhone(
                    learnerLogProb: learner,
                    nativeBaselineLogProb: native,
                    tolerance: tol
                ),
                try XCTUnwrap(v["expected_passes"] as? Bool),
                name
            )
        }

        for v in try XCTUnwrap(root["lifecycle_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(v["name"] as? String)
            XCTAssertEqual(
                NativeClipSignatureCore.shouldAllowModelLoad(
                    isNotificationServiceExtension: try XCTUnwrap(v["is_nse"] as? Bool),
                    packInstalled: try XCTUnwrap(v["installed"] as? Bool),
                    sha256Verified: try XCTUnwrap(v["sha_verified"] as? Bool)
                ),
                try XCTUnwrap(v["expected_allow"] as? Bool),
                name
            )
        }

        for v in try XCTUnwrap(root["eviction_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(v["name"] as? String)
            XCTAssertEqual(
                NativeClipSignatureCore.shouldEvictIdleSession(
                    lastUsedAtMs: (try XCTUnwrap(v["last_used_ms"] as? NSNumber)).int64Value,
                    nowMs: (try XCTUnwrap(v["now_ms"] as? NSNumber)).int64Value,
                    idleTimeoutMs: (try XCTUnwrap(v["timeout_ms"] as? NSNumber)).int64Value
                ),
                try XCTUnwrap(v["expected_evict"] as? Bool),
                name
            )
        }
    }
}
