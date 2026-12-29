import Foundation
import VipiCore
import XCTest

@testable import Vipi

final class GentleRecastStoreTests: XCTestCase {
    private func makeTempVault() throws -> (MessageVault, UUID, URL) {
        let account = UUID()
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "gentle-recast-vault-\(account.uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let vault = try MessageVault(account: account, directory: dir)
        return (vault, account, dir)
    }

    private func cleanupVault(_ vault: MessageVault, account: UUID, dir: URL) {
        try? vault.close()
        try? FileManager.default.removeItem(at: dir)
        try? KeychainStore.deleteChecked(account: "messages-\(account.uuidString.lowercased())")
    }

    func testChatPayloadDecodesValidAndToleratesMalformedGentleRecast() throws {
        let targetID = UUID().uuidString.lowercased()
        let validJSON = """
            {
              "version": 1,
              "id": "\(UUID().uuidString.lowercased())",
              "sender": "\(UUID().uuidString.lowercased())",
              "recipient": "\(UUID().uuidString.lowercased())",
              "createdAt": 1700000000000,
              "text": "Good try!",
              "gentle_recast": {
                "version": 1,
                "target_message_id": "\(targetID)",
                "suggested_text": "Fui al mercado ayer",
                "note": "Past tense of ir is fui",
                "language": "es"
              }
            }
            """
        let decoded = try JSONDecoder().decode(ChatPayload.self, from: Data(validJSON.utf8))
        XCTAssertEqual(decoded.text, "Good try!")
        XCTAssertEqual(decoded.gentle_recast?.value?.targetMessageID, targetID)
        XCTAssertEqual(decoded.gentle_recast?.value?.suggestedText, "Fui al mercado ayer")

        // Malformed auxiliary field MUST NOT fail parent ChatPayload decode
        let badJSON = """
            {
              "version": 1,
              "id": "\(UUID().uuidString.lowercased())",
              "sender": "\(UUID().uuidString.lowercased())",
              "recipient": "\(UUID().uuidString.lowercased())",
              "createdAt": 1700000000000,
              "text": "Still delivered safely",
              "gentle_recast": {
                "version": 99,
                "target_message_id": "not-a-uuid",
                "suggested_text": ""
              }
            }
            """
        let resilient = try JSONDecoder().decode(ChatPayload.self, from: Data(badJSON.utf8))
        XCTAssertEqual(resilient.text, "Still delivered safely")
        XCTAssertNil(resilient.gentle_recast?.value)
    }

    func testEncryptedVaultEnforcesDefaultOffTrustGateAndAtomicWipe() throws {
        let (vault, account, dir) = try makeTempVault()
        defer { cleanupVault(vault, account: account, dir: dir) }

        let peer = UUID()
        let targetID = UUID().uuidString.lowercased()
        let payload = try XCTUnwrap(
            GentleRecastCore.Payload(
                targetMessageID: targetID,
                suggestedText: "Fui al mercado ayer",
                note: "Past tense of ir is fui",
                language: "es"
            )
        )

        // 1. Default OFF drops incoming recast even if peer is trusted
        let storedOff = try vault.transaction {
            try GentleRecastStore.receiveInTransaction(
                vault, sender: peer, payload: payload, trustMessaging: true, now: 1_700_000_000_000)
        }
        XCTAssertFalse(storedOff)
        XCTAssertNil(GentleRecastStore.readForMessage(in: vault, peer: peer, targetMessageID: targetID))

        // 2. Enable opt-in -> untrusted peer still blocked
        try PeerLearningStore.setGentleRecastsAllowed(in: vault, ref: .direct(peer), enabled: true)
        let storedUntrusted = try vault.transaction {
            try GentleRecastStore.receiveInTransaction(
                vault, sender: peer, payload: payload, trustMessaging: false, now: 1_700_000_001_000)
        }
        XCTAssertFalse(storedUntrusted)

        // 3. Trusted + opted-in -> persisted encrypted in SQLCipher vault
        let storedOk = try vault.transaction {
            try GentleRecastStore.receiveInTransaction(
                vault, sender: peer, payload: payload, trustMessaging: true, now: 1_700_000_002_000)
        }
        XCTAssertTrue(storedOk)
        let loaded = try XCTUnwrap(
            GentleRecastStore.readForMessage(in: vault, peer: peer, targetMessageID: targetID))
        XCTAssertEqual(loaded.suggestedText, "Fui al mercado ayer")
        XCTAssertEqual(loaded.note, "Past tense of ir is fui")
        XCTAssertEqual(loaded.language, "es")

        // 4. Clear peer leaves zero residue
        try vault.transaction {
            try GentleRecastStore.clearPeerInTransaction(vault, peer: peer)
        }
        XCTAssertNil(GentleRecastStore.readForMessage(in: vault, peer: peer, targetMessageID: targetID))
    }
}
