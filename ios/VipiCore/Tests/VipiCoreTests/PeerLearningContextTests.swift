import Foundation
import XCTest
@testable import VipiCore

final class PeerLearningContextTests: XCTestCase {
    private struct ProbePayload: Codable {
        let text: String
        let learning_context: EncodedLearningContext?
    }

    func testWireRoundTripMatchesAndroidContractAndIncludesExplicitNullsOnClear() throws {
        let active = try PeerLearningContext(
            revision: 1_734_029_390_000,
            practice: "ES",
            known: "en",
            mode: .deep
        )
        let data = try JSONEncoder().encode(active)
        let decoded = try JSONDecoder().decode(PeerLearningContext.self, from: data)
        XCTAssertEqual(decoded, active)
        XCTAssertEqual(decoded.version, 1)
        XCTAssertEqual(decoded.revision, 1_734_029_390_000)
        XCTAssertEqual(decoded.practice, "es")
        XCTAssertEqual(decoded.known, "en")
        XCTAssertEqual(decoded.mode, .deep)

        let raw = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        XCTAssertEqual(raw["version"] as? Int, 1)
        XCTAssertEqual((raw["revision"] as? NSNumber)?.int64Value, 1_734_029_390_000)
        XCTAssertEqual(raw["practice"] as? String, "es")
        XCTAssertEqual(raw["known"] as? String, "en")
        XCTAssertEqual(raw["mode"] as? String, "deep")

        let cleared = try PeerLearningContext.cleared(revision: 1_734_029_399_000)
        XCTAssertFalse(cleared.isShared)
        let clearedData = try JSONEncoder().encode(cleared)
        let clearedRaw = try XCTUnwrap(JSONSerialization.jsonObject(with: clearedData) as? [String: Any])
        XCTAssertEqual(clearedRaw["version"] as? Int, 1)
        XCTAssertEqual((clearedRaw["revision"] as? NSNumber)?.int64Value, 1_734_029_399_000)
        XCTAssertTrue(clearedRaw["practice"] is NSNull)
        XCTAssertTrue(clearedRaw["known"] is NSNull)
        XCTAssertTrue(clearedRaw["mode"] is NSNull)
        XCTAssertEqual(try JSONDecoder().decode(PeerLearningContext.self, from: clearedData), cleared)
    }

    func testLenientDecodingNeverDropsChatMessageOnMalformedOrUnknownContext() throws {
        let malformedCases = [
            #"{"text":"Hola","learning_context":"not-an-object"}"#,
            #"{"text":"Hola","learning_context":{"version":2,"revision":100,"practice":"es"}}"#,
            #"{"text":"Hola","learning_context":{"version":1,"revision":-5,"practice":"es"}}"#,
            #"{"text":"Hola","learning_context":{"version":1,"revision":100,"practice":123}}"#,
            #"{"text":"Hola","learning_context":{"version":1,"revision":100,"practice":""}}"#,
            #"{"text":"Hola","learning_context":null}"#,
            #"{"text":"Hola"}"#
        ]
        for json in malformedCases {
            let payload = try JSONDecoder().decode(ProbePayload.self, from: Data(json.utf8))
            XCTAssertEqual(payload.text, "Hola")
            XCTAssertNil(payload.learning_context?.value)
        }

        let futureFields = Data(
            #"{"text":"Hola","learning_context":{"version":1,"revision":42,"practice":"fr","known":"en","mode":"future_mode","extra":{"x":1}}}"#
                .utf8)
        let decodedFuture = try JSONDecoder().decode(ProbePayload.self, from: futureFields)
        XCTAssertEqual(decodedFuture.text, "Hola")
        XCTAssertEqual(decodedFuture.learning_context?.value?.practice, "fr")
        XCTAssertEqual(decodedFuture.learning_context?.value?.known, "en")
        XCTAssertNil(decodedFuture.learning_context?.value?.mode)
    }

    func testBridgeRelationAndSuggestedMatchTarget() throws {
        let tandemPeer = try PeerLearningContext(revision: 10, practice: "en", known: "es", mode: .deep)
        XCTAssertEqual(LanguageBridgePolicy.relation(myKnown: "en", myPractice: "es", peer: tandemPeer), .tandem)
        XCTAssertNil(LanguageBridgePolicy.suggestedMatchTarget(myKnown: "en", myPractice: "es", peer: tandemPeer))

        let sharedPeer = try PeerLearningContext(revision: 10, practice: "es", known: "fr", mode: .shallow)
        XCTAssertEqual(LanguageBridgePolicy.relation(myKnown: "en", myPractice: "es", peer: sharedPeer), .sharedTarget)
        XCTAssertNil(LanguageBridgePolicy.suggestedMatchTarget(myKnown: "en", myPractice: "es", peer: sharedPeer))

        let oneWayPeer = try PeerLearningContext(revision: 10, practice: "ja", known: "fr", mode: .deep)
        XCTAssertEqual(LanguageBridgePolicy.relation(myKnown: "en", myPractice: "es", peer: oneWayPeer), .oneWay)
        XCTAssertEqual(
            LanguageBridgePolicy.suggestedMatchTarget(
                myKnown: "en", myPractice: "es", peer: oneWayPeer, allowedLanguageCodes: ["en", "es", "ja"]),
            "ja")
        XCTAssertNil(
            LanguageBridgePolicy.suggestedMatchTarget(
                myKnown: "en", myPractice: "es", peer: oneWayPeer, allowedLanguageCodes: ["en", "es"]))

        let cleared = try PeerLearningContext.cleared(revision: 20)
        XCTAssertEqual(LanguageBridgePolicy.relation(myKnown: "en", myPractice: "es", peer: cleared), .unshared)
        XCTAssertNil(LanguageBridgePolicy.suggestedMatchTarget(myKnown: "en", myPractice: "es", peer: cleared))
    }

    func testReactionCornerHintRetiresAtThreeOpens() {
        XCTAssertFalse(ReactionCornerHintPolicy.isRetired(openCount: 0))
        XCTAssertFalse(ReactionCornerHintPolicy.isRetired(openCount: 2))
        XCTAssertTrue(ReactionCornerHintPolicy.isRetired(openCount: 3))
        XCTAssertTrue(ReactionCornerHintPolicy.isRetired(openCount: 10))
        XCTAssertTrue(
            ReactionCornerHintPolicy.shouldShowRestingCue(openCount: 2, isLatestReactionCapableWithoutReactions: true))
        XCTAssertFalse(
            ReactionCornerHintPolicy.shouldShowRestingCue(openCount: 3, isLatestReactionCapableWithoutReactions: true))
        XCTAssertFalse(
            ReactionCornerHintPolicy.shouldShowRestingCue(openCount: 0, isLatestReactionCapableWithoutReactions: false))
    }
}
