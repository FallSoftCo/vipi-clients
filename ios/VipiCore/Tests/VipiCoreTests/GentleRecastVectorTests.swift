import Foundation
import XCTest
@testable import VipiCore

final class GentleRecastVectorTests: XCTestCase {
    private struct VectorFile: Decodable {
        struct GateCase: Decodable {
            let id: String
            let is_peer_trusted_live: Bool
            let peer_blocked: Bool
            let peer_identity_changed: Bool
            let is_message_request: Bool
            let peer_allow_gentle_recasts: Bool
            let target_message_outgoing: Bool
            let original_text: String
            let suggested_text: String
            let expected_allowed: Bool
        }
        struct WireCase: Decodable {
            let id: String
            let json: String
            let expected_valid: Bool
            let expected_target_id: String?
            let expected_suggested: String?
            let expected_note: String?
            let expected_language: String?
        }
        struct ExpectedSpan: Decodable {
            let kind: String
            let text: String
        }
        struct DiffCase: Decodable {
            let id: String
            let original: String
            let suggested: String
            let expected_spans: [ExpectedSpan]
        }
        let schema_version: Int
        let gate_cases: [GateCase]
        let wire_cases: [WireCase]
        let diff_cases: [DiffCase]
    }

    private func loadVectors() throws -> VectorFile {
        var dir = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        for _ in 0..<8 {
            let candidate = dir.appendingPathComponent("qa/protocol/gentle-recast-v1.json")
            if FileManager.default.fileExists(atPath: candidate.path) {
                let data = try Data(contentsOf: candidate)
                return try JSONDecoder().decode(VectorFile.self, from: data)
            }
            dir.deleteLastPathComponent()
        }
        XCTFail("Could not locate qa/protocol/gentle-recast-v1.json")
        throw NSError(domain: "GentleRecastVectorTests", code: 1)
    }

    func testGentleRecastGateAndWireVectors() throws {
        let vectors = try loadVectors()
        XCTAssertEqual(vectors.schema_version, 1)
        XCTAssertFalse(GentleRecastCore.consumesImmersionQuota)

        for tc in vectors.gate_cases {
            let actual = GentleRecastCore.canOfferGentleRecast(
                isPeerTrustedLive: tc.is_peer_trusted_live,
                peerBlocked: tc.peer_blocked,
                peerIdentityChanged: tc.peer_identity_changed,
                isMessageRequest: tc.is_message_request,
                peerAllowGentleRecasts: tc.peer_allow_gentle_recasts,
                targetMessageOutgoing: tc.target_message_outgoing,
                originalText: tc.original_text,
                suggestedText: tc.suggested_text
            )
            XCTAssertEqual(actual, tc.expected_allowed, "Gate mismatch on \(tc.id)")
        }

        let decoder = JSONDecoder()
        for wc in vectors.wire_cases {
            let decoded = try? decoder.decode(GentleRecastCore.Payload.self, from: Data(wc.json.utf8))
            if wc.expected_valid {
                let payload = try XCTUnwrap(decoded, "Expected valid payload for \(wc.id)")
                XCTAssertEqual(payload.targetMessageID, wc.expected_target_id, wc.id)
                XCTAssertEqual(payload.suggestedText, wc.expected_suggested, wc.id)
                XCTAssertEqual(payload.note, wc.expected_note, wc.id)
                XCTAssertEqual(payload.language, wc.expected_language, wc.id)
            } else {
                XCTAssertNil(decoded, "Expected rejection for \(wc.id)")
            }
        }
    }

    func testGentleRecastDiffVectors() throws {
        let vectors = try loadVectors()
        for dc in vectors.diff_cases {
            let actual = GentleRecastCore.computeDiffSpans(
                original: dc.original,
                suggested: dc.suggested
            )
            XCTAssertEqual(actual.count, dc.expected_spans.count, "Span count mismatch on \(dc.id)")
            for (got, exp) in zip(actual, dc.expected_spans) {
                XCTAssertEqual(got.kind.rawValue, exp.kind, "Kind mismatch on \(dc.id)")
                XCTAssertEqual(got.text, exp.text, "Text mismatch on \(dc.id)")
            }
        }
    }
}
