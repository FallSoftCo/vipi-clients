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

    private func parseAttachment(_ obj: [String: Any]) throws -> MyPhoneAiAttachment {
        let kindRaw = try XCTUnwrap(obj["kind"] as? String)
        let kind = try XCTUnwrap(MyPhoneAiAttachmentKind(rawValue: kindRaw))
        let relativePath = try XCTUnwrap(obj["relativePath"] as? String)
        let mimeType = try XCTUnwrap(obj["mimeType"] as? String)
        let durationMs = (obj["durationMs"] as? NSNumber)?.int64Value
        let extractedContext = obj["extractedContext"] as? String
        return MyPhoneAiAttachment(
            kind: kind,
            relativePath: relativePath,
            mimeType: mimeType,
            durationMs: durationMs,
            extractedContext: extractedContext
        )
    }

    private func parseMessage(_ obj: [String: Any]) throws -> MyPhoneAiMessage {
        let id = try XCTUnwrap(obj["id"] as? String)
        let roleRaw = try XCTUnwrap(obj["role"] as? String)
        let role = try XCTUnwrap(MyPhoneAiRole(rawValue: roleRaw))
        let text = try XCTUnwrap(obj["text"] as? String)
        let timestampMs = try XCTUnwrap((obj["timestampMs"] as? NSNumber)?.int64Value)
        let attachment: MyPhoneAiAttachment?
        if let rawAttachment = obj["attachment"] as? [String: Any] {
            attachment = try parseAttachment(rawAttachment)
        } else {
            attachment = nil
        }
        return MyPhoneAiMessage(
            id: id,
            role: role,
            text: text,
            timestampMs: timestampMs,
            attachment: attachment
        )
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

    func testAttachmentValidationMultimodalPromptsAndCodecMatchSharedVectors() throws {
        let root = try loadVectors()
        let validationCases = try XCTUnwrap(root["attachmentValidationCases"] as? [[String: Any]])
        for obj in validationCases {
            let path = try XCTUnwrap(obj["relativePath"] as? String)
            let expected = try XCTUnwrap(obj["valid"] as? Bool)
            XCTAssertEqual(
                MyPhoneAiPromptPolicy.isSafeAttachmentRelativePath(path),
                expected,
                "path validation mismatch for \(path)"
            )
        }
        for unsafe in ["bad\\file.jpg", "nul\0.jpg", ".hidden.jpg", "dir/../escape.mp4", "has space.jpg"] {
            XCTAssertFalse(
                MyPhoneAiPromptPolicy.isSafeAttachmentRelativePath(unsafe),
                "expected unsafe path rejection for \(unsafe)"
            )
        }

        let promptCases = try XCTUnwrap(root["multimodalPromptCases"] as? [[String: Any]])
        for obj in promptCases {
            let name = try XCTUnwrap(obj["name"] as? String)
            let userText = try XCTUnwrap(obj["userText"] as? String)
            let attachment = try parseAttachment(try XCTUnwrap(obj["attachment"] as? [String: Any]))
            let mustContainAll = try XCTUnwrap(obj["mustContainAll"] as? [String])
            let formatted = MyPhoneAiPromptPolicy.formatMultimodalTurn(
                userText: userText,
                attachment: attachment
            )
            for token in mustContainAll {
                XCTAssertTrue(formatted.contains(token), "\(name): expected '\(token)' in '\(formatted)'")
            }
        }

        let roundTripRaw = try XCTUnwrap(root["attachmentCodecRoundTripMessage"] as? [String: Any])
        let roundTripMsg = try parseMessage(roundTripRaw)
        XCTAssertNotNil(roundTripMsg.attachment)
        let record = MyPhoneAiThreadRecord(messages: [roundTripMsg])
        let encoded = try MyPhoneAiCodec.encode(record)
        let decoded = try XCTUnwrap(MyPhoneAiCodec.decode(encoded))
        XCTAssertEqual(decoded.messages, [roundTripMsg])

        // Multi-turn transcript retains attachment context from prior turns & empty-caption voice notes.
        let voiceTurn = MyPhoneAiMessage(
            id: "v1",
            role: .user,
            text: "",
            timestampMs: 10,
            attachment: MyPhoneAiAttachment(
                kind: .voiceNote,
                relativePath: "voice_01.m4a",
                mimeType: "audio/mp4",
                durationMs: 4_200,
                extractedContext: "Necesito un café"
            )
        )
        let selected = MyPhoneAiPromptPolicy.selectContextTurns(history: [voiceTurn])
        XCTAssertEqual(selected.map(\.id), ["v1"])
        XCTAssertTrue(MyPhoneAiPromptPolicy.matchesSearchQuery(query: "café", messages: [voiceTurn]))
        let transcript = MyPhoneAiPromptPolicy.formatConversationTranscript(
            priorTurns: [voiceTurn],
            latestUserText: "How do I say it politely?",
            latestAttachment: nil
        )
        XCTAssertTrue(transcript.contains("[Voice note"))
        XCTAssertTrue(transcript.contains("Necesito un café"))
        XCTAssertTrue(transcript.contains("How do I say it politely?"))

        // Backward compatibility: legacy JSON without attachment field decodes cleanly as nil.
        let legacyJSON = Data(
            #"{"version":1,"messages":[{"id":"legacy","role":"user","text":"Hola","timestampMs":5}]}"#.utf8
        )
        let legacyDecoded = try XCTUnwrap(MyPhoneAiCodec.decode(legacyJSON))
        XCTAssertNil(legacyDecoded.messages.first?.attachment)

        // Tampered attachment path traversal inside persisted JSON must be rejected.
        let traversalJSON = Data(
            """
            {"version":1,"messages":[{"id":"bad","role":"user","text":"hi","timestampMs":5,\
            "attachment":{"kind":"photo","relativePath":"../secret.jpg","mimeType":"image/jpeg"}}]}
            """.utf8
        )
        XCTAssertNil(MyPhoneAiCodec.decode(traversalJSON))
    }
}
