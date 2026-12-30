import Foundation
import XCTest

@testable import VipiCore

/// Verifies Swift `VipiCore` parity against the shared canonical fixture
/// `qa/protocol/my-phone-ai-vectors-v1.json`.
final class MyPhoneAiCoreTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let url = repoRoot.appendingPathComponent("qa/protocol/my-phone-ai-vectors-v1.json")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private func parseMessage(_ obj: [String: Any]) throws -> MyPhoneAiMessage {
        let id = try XCTUnwrap(obj["id"] as? String)
        let roleRaw = try XCTUnwrap(obj["role"] as? String)
        let role = try XCTUnwrap(MyPhoneAiRole(rawValue: roleRaw))
        let text = try XCTUnwrap(obj["text"] as? String)
        let timestampMs = try XCTUnwrap((obj["timestampMs"] as? NSNumber)?.int64Value)
        return MyPhoneAiMessage(id: id, role: role, text: text, timestampMs: timestampMs)
    }

    func testDefaultsMatchSharedVectors() throws {
        let root = try loadVectors()
        let defaults = try XCTUnwrap(root["defaults"] as? [String: Any])
        XCTAssertEqual(defaults["displayName"] as? String, MyPhoneAiPromptPolicy.defaultDisplayName)
        XCTAssertEqual(defaults["maxContextTurns"] as? Int, MyPhoneAiPromptPolicy.maxContextTurns)
        XCTAssertEqual(defaults["maxContextChars"] as? Int, MyPhoneAiPromptPolicy.maxContextChars)
        XCTAssertEqual(defaults["maxOutputTokens"] as? Int, MyPhoneAiPromptPolicy.maxOutputTokens)
        XCTAssertEqual(
            defaults["maxPersistedMessages"] as? Int,
            MyPhoneAiPromptPolicy.maxPersistedMessages
        )
        XCTAssertEqual(defaults["schemaVersion"] as? Int, MyPhoneAiPromptPolicy.schemaVersion)
    }

    func testAvailabilityMatrixMatchesSharedVectors() throws {
        let root = try loadVectors()
        let cases = try XCTUnwrap(root["availabilityCases"] as? [[String: Any]])
        for obj in cases {
            let wire = try XCTUnwrap(obj["wire"] as? String)
            let status = MyPhoneAiAvailability.fromWire(wire)
            XCTAssertEqual(status.rawValue, wire)
            XCTAssertEqual(status.showsInInbox, obj["showsInInbox"] as? Bool, "showsInInbox: \(wire)")
            XCTAssertEqual(
                status.canSendMessage,
                obj["canSendMessage"] as? Bool,
                "canSendMessage: \(wire)"
            )
            XCTAssertEqual(
                status.canStartDownload,
                obj["canStartDownload"] as? Bool,
                "canStartDownload: \(wire)"
            )
        }
        XCTAssertEqual(MyPhoneAiAvailability.fromWire("unknown"), .unavailable)
    }

    func testContextSelectionAndTrimRetryMatchSharedVectors() throws {
        let root = try loadVectors()
        let selectionCases = try XCTUnwrap(root["contextSelectionCases"] as? [[String: Any]])
        for obj in selectionCases {
            let name = try XCTUnwrap(obj["name"] as? String)
            let maxTurns = try XCTUnwrap(obj["maxTurns"] as? Int)
            let maxChars = try XCTUnwrap(obj["maxChars"] as? Int)
            let historyRaw = try XCTUnwrap(obj["history"] as? [[String: Any]])
            let history = try historyRaw.map(parseMessage)
            let expectedIds = try XCTUnwrap(obj["expectedIds"] as? [String])
            let actualIds = MyPhoneAiPromptPolicy.selectContextTurns(
                history: history,
                maxTurns: maxTurns,
                maxChars: maxChars
            ).map(\.id)
            XCTAssertEqual(actualIds, expectedIds, name)
        }

        let trimCases = try XCTUnwrap(root["trimRetryCases"] as? [[String: Any]])
        for obj in trimCases {
            let name = try XCTUnwrap(obj["name"] as? String)
            let dropCount = try XCTUnwrap(obj["dropCount"] as? Int)
            let inputIds = try XCTUnwrap(obj["inputIds"] as? [String])
            let input = inputIds.enumerated().map { idx, id in
                MyPhoneAiMessage(
                    id: id,
                    role: idx.isMultiple(of: 2) ? .user : .assistant,
                    text: "msg-\(idx)",
                    timestampMs: Int64(idx)
                )
            }
            let expectedIds = try XCTUnwrap(obj["expectedIds"] as? [String])
            let actualIds = MyPhoneAiPromptPolicy.trimOldestTurns(turns: input, dropCount: dropCount).map(\.id)
            XCTAssertEqual(actualIds, expectedIds, name)
        }
    }

    func testTranscriptSearchAndSystemInstructionsMatchSharedVectors() throws {
        let root = try loadVectors()
        let transcriptCases = try XCTUnwrap(root["transcriptCases"] as? [[String: Any]])
        for obj in transcriptCases {
            let name = try XCTUnwrap(obj["name"] as? String)
            let priorRaw = try XCTUnwrap(obj["priorTurns"] as? [[String: Any]])
            let prior = try priorRaw.map(parseMessage)
            let latest = try XCTUnwrap(obj["latestUserText"] as? String)
            let expected = try XCTUnwrap(obj["expected"] as? String)
            XCTAssertEqual(
                MyPhoneAiPromptPolicy.formatConversationTranscript(priorTurns: prior, latestUserText: latest),
                expected,
                name
            )
        }

        let searchCases = try XCTUnwrap(root["searchCases"] as? [[String: Any]])
        for obj in searchCases {
            let query = try XCTUnwrap(obj["query"] as? String)
            let msgs = try XCTUnwrap(obj["messages"] as? [String]).enumerated().map { idx, text in
                MyPhoneAiMessage(id: "m\(idx)", role: .assistant, text: text, timestampMs: Int64(idx))
            }
            XCTAssertEqual(
                MyPhoneAiPromptPolicy.matchesSearchQuery(query: query, messages: msgs),
                obj["expected"] as? Bool,
                "search: \(query)"
            )
        }

        let sysCases = try XCTUnwrap(root["systemInstructionCases"] as? [[String: Any]])
        for obj in sysCases {
            let instructions = MyPhoneAiPromptPolicy.buildSystemInstructions(
                knownLanguage: try XCTUnwrap(obj["knownLanguage"] as? String),
                targetLanguage: try XCTUnwrap(obj["targetLanguage"] as? String),
                immersionEnabled: try XCTUnwrap(obj["immersionEnabled"] as? Bool)
            )
            for token in try XCTUnwrap(obj["mustContain"] as? [String]) {
                XCTAssertTrue(instructions.contains(token), "Expected \(token) in \(instructions)")
            }
        }
    }

    func testCodecRoundTripCapsAndRejections() throws {
        let root = try loadVectors()
        let recordObj = try XCTUnwrap(root["codecRoundTripRecord"] as? [String: Any])
        let messages = try XCTUnwrap(recordObj["messages"] as? [[String: Any]]).map(parseMessage)
        let record = MyPhoneAiThreadRecord(
            version: try XCTUnwrap(recordObj["version"] as? Int),
            messages: messages,
            practiceLanguageOverride: recordObj["practiceLanguageOverride"] as? String
        )
        let encoded = try MyPhoneAiCodec.encode(record)
        let decoded = MyPhoneAiCodec.decode(encoded)
        XCTAssertEqual(decoded, record)

        XCTAssertNil(MyPhoneAiCodec.decode(Data("{bad json".utf8)))
        XCTAssertNil(MyPhoneAiCodec.decode(Data(#"{"version":99,"messages":[]}"#.utf8)))
        XCTAssertNil(
            MyPhoneAiCodec.decode(
                Data(#"{"version":1,"messages":[{"id":"","role":"user","text":"hi","timestampMs":1}]}"#.utf8)
            )
        )

        let many = (1...260).map { i in
            MyPhoneAiMessage(
                id: "m\(i)",
                role: i.isMultiple(of: 2) ? .assistant : .user,
                text: "t\(i)",
                timestampMs: Int64(i)
            )
        }
        let capped = try XCTUnwrap(MyPhoneAiCodec.decode(try MyPhoneAiCodec.encode(.init(messages: many))))
        XCTAssertEqual(capped.messages.count, MyPhoneAiPromptPolicy.maxPersistedMessages)
        XCTAssertEqual(capped.messages.first?.id, "m61")
        XCTAssertEqual(capped.messages.last?.id, "m260")
    }

    func testPlatformCharactersMatchSharedVectorsAndCompileCleanly() throws {
        let root = try loadVectors()
        let chars = try XCTUnwrap(root["platformCharacters"] as? [String: Any])
        let androidVec = try XCTUnwrap(chars["android"] as? [String: Any])
        let iosVec = try XCTUnwrap(chars["ios"] as? [String: Any])

        let androidExpectedSpecies = try XCTUnwrap(androidVec["speciesId"] as? String)
        let androidExpectedParts = try XCTUnwrap(androidVec["parts"] as? [String: String])
        let iosExpectedSpecies = try XCTUnwrap(iosVec["speciesId"] as? String)
        let iosExpectedParts = try XCTUnwrap(iosVec["parts"] as? [String: String])

        XCTAssertEqual(MyPhoneAiPlatformCharacter.android.speciesId, androidExpectedSpecies)
        XCTAssertEqual(MyPhoneAiPlatformCharacter.android.parts, androidExpectedParts)
        XCTAssertEqual(MyPhoneAiPlatformCharacter.ios.speciesId, iosExpectedSpecies)
        XCTAssertEqual(MyPhoneAiPlatformCharacter.ios.parts, iosExpectedParts)
        XCTAssertNotEqual(
            MyPhoneAiPlatformCharacter.android.speciesId,
            MyPhoneAiPlatformCharacter.ios.speciesId
        )
        XCTAssertEqual(MyPhoneAiPlatformCharacter.forPlatform("android"), .android)
        XCTAssertEqual(MyPhoneAiPlatformCharacter.forPlatform("iOS"), .ios)
        XCTAssertNil(MyPhoneAiPlatformCharacter.forPlatform("web"))

        let catalog = MirrorV3CatalogCodec.corePackV3
        for character in [MyPhoneAiPlatformCharacter.android, .ios] {
            let descriptor = character.toMirrorIdentityDescriptor()
            XCTAssertEqual(descriptor.speciesId, character.speciesId)
            XCTAssertEqual(descriptor.parts, character.parts)
            XCTAssertEqual(descriptor.mode, .avatar)
            XCTAssertEqual(descriptor.revision, 1)

            let scene = MirrorLayerGraph.compileScene(
                identity: descriptor,
                catalog: catalog,
                appearance: .light,
                framing: .portrait
            )
            XCTAssertTrue(scene.valid, "Expected valid scene for \(character.speciesId): \(scene.errorReason ?? "")")
            XCTAssertNil(scene.errorReason)
            XCTAssertTrue(
                scene.degradedSlots.isEmpty,
                "Degraded slots for \(character.speciesId): \(scene.degradedSlots)"
            )
            XCTAssertTrue(
                scene.usedFallbackSlots.isEmpty,
                "Fallback slots for \(character.speciesId): \(scene.usedFallbackSlots)"
            )
            let renderedPartIds = Set(scene.layers.map(\.partId))
            for (slot, partId) in character.parts {
                let isHiddenBySpeciesFit =
                    catalog.parts[partId]?.speciesFits[character.speciesId]?.hidden == true
                if isHiddenBySpeciesFit {
                    XCTAssertEqual(
                        scene.appliedSpeciesFitSlots[slot],
                        character.speciesId,
                        "Expected species fit hiding \(partId) on \(character.speciesId)"
                    )
                } else {
                    XCTAssertTrue(
                        renderedPartIds.contains(partId),
                        "Missing part \(partId) for slot \(slot) on \(character.speciesId)"
                    )
                }
            }
            if character.speciesId == "snow_leopard" {
                XCTAssertEqual(
                    Set(character.parts.values).intersection(renderedPartIds).count,
                    character.parts.count,
                    "Expected all \(character.parts.count) bespoke parts to render for snow_leopard"
                )
            }
        }
    }
}
