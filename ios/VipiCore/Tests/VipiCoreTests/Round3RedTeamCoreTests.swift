import Foundation
import XCTest
@testable import VipiCore

final class Round3RedTeamCoreTests: XCTestCase {
    func testResumeLiveCallSignalWireRoundTripAndValidation() throws {
        let callID = UUID()
        let now: Int64 = 1_760_000_000_000
        let payload = CallSignalPayload.makeResumeLive(callID: callID, sentAtMs: now)
        XCTAssertEqual(payload.type, .resumeLive)
        XCTAssertEqual(payload.type.rawValue, "resume_live")
        XCTAssertTrue(payload.shouldSendSilently)
        XCTAssertNil(payload.transportUrgency)
        XCTAssertFalse(payload.fallbackText().isEmpty)

        let data = try JSONEncoder().encode(payload)
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        XCTAssertEqual(json["type"] as? String, "resume_live")
        XCTAssertEqual(json["call_id"] as? String, callID.uuidString.lowercased())

        let decoded = try JSONDecoder().decode(CallSignalPayload.self, from: data)
        let validated = try XCTUnwrap(decoded.validated())
        XCTAssertEqual(validated.type, .resumeLive)
        XCTAssertEqual(validated.callUUID, callID)
    }

    func testPerfectNegotiationPolitePeerTiebreakerIsDeterministicAndAntisymmetric() {
        let low = UUID(uuidString: "00000000-0000-4000-8000-000000000001")!
        let high = UUID(uuidString: "ffffffff-ffff-4fff-8fff-ffffffffffff")!
        XCTAssertTrue(CallSessionStateMachine.isPolitePeer(localUserID: low, peerUserID: high))
        XCTAssertFalse(CallSessionStateMachine.isPolitePeer(localUserID: high, peerUserID: low))
        XCTAssertFalse(CallSessionStateMachine.isPolitePeer(localUserID: low, peerUserID: low))
    }
}
