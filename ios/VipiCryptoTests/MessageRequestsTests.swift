import Foundation
import XCTest
@testable import Vipi

final class MessageRequestsTests: XCTestCase {
    private func makeVault(account: UUID = UUID()) throws -> (vault: MessageVault, root: URL) {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let vault = try MessageVault(account: account, directory: root)
        return (vault, root)
    }

    private func cleanup(account: UUID, root: URL) {
        try? FileManager.default.removeItem(at: root)
        KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
    }

    private func seedIncoming(
        vault: MessageVault, peer: UUID, text: String, createdAt: Int64 = 1_700_000_000_000
    ) throws -> UUID {
        let id = UUID()
        let envelope = ChatEnvelope(
            id: id, sender: peer, recipient: vault.account, createdAt: createdAt, type: 3,
            ciphertext: Data(repeating: 7, count: 48))
        let stored = StoredChat(envelope: envelope, text: text, state: "delivered", seen: false)
        try vault.transaction {
            try vault.put("incoming", id.uuidString.lowercased(), JSONEncoder().encode(stored))
            try vault.put("receipt", id.uuidString.lowercased(), Data([1]))
            try vault.put("sealed-delivery-receipt", id.uuidString.lowercased(), Data(peer.uuidString.lowercased().utf8))
            try ConversationHistory.record(vault, kind: "incoming", id: id, peer: peer, createdAt: createdAt, unread: true)
        }
        return id
    }

    private func seedOutgoing(
        vault: MessageVault, peer: UUID, text: String, createdAt: Int64 = 1_700_000_001_000
    ) throws -> UUID {
        let id = UUID()
        let envelope = ChatEnvelope(
            id: id, sender: vault.account, recipient: peer, createdAt: createdAt, type: 3,
            ciphertext: Data(repeating: 9, count: 48))
        let stored = StoredChat(envelope: envelope, text: text, state: "delivered")
        try vault.transaction {
            try vault.put("outgoing", id.uuidString.lowercased(), JSONEncoder().encode(stored))
            try vault.put("pending", id.uuidString.lowercased(), Data([1]))
            try ConversationHistory.record(vault, kind: "outgoing", id: id, peer: peer, createdAt: createdAt)
        }
        return id
    }

    func testUnknownIncomingSenderIsMessageRequestUntilAccepted() throws {
        let account = UUID(), stranger = UUID(), friend = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(account: account, root: root) }
        let history = try ConversationHistory(vault: vault)

        _ = try seedIncoming(vault: vault, peer: stranger, text: "Hello stranger")
        _ = try seedIncoming(vault: vault, peer: friend, text: "Hey friend")
        try MessageRequests.accept(vault, peer: friend)

        XCTAssertTrue(try MessageRequests.isMessageRequest(vault, peer: stranger))
        XCTAssertFalse(try MessageRequests.isMessageRequest(vault, peer: friend))

        let threads = try history.threads()
        let classified = try vault.transaction {
            try MessageRequests.classifyPeersInTransaction(vault, threads: threads, blocked: [])
        }
        let partitioned = MessageRequests.partitionThreads(
            threads, blockedPeers: [], pendingRequestPeers: classified.pending)
        XCTAssertEqual(partitioned.accepted.map(\.peer), [friend])
        XCTAssertEqual(partitioned.requests.map(\.peer), [stranger])

        try MessageRequests.accept(vault, peer: stranger)
        XCTAssertFalse(try MessageRequests.isMessageRequest(vault, peer: stranger))
    }

    func testOutgoingAndInvitedThreadsAreAutoTrustedOnUpgrade() throws {
        let account = UUID(), twoWay = UUID(), invited = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(account: account, root: root) }
        _ = try ConversationHistory(vault: vault)

        _ = try seedIncoming(vault: vault, peer: twoWay, text: "Ping", createdAt: 1_700_000_000_000)
        _ = try seedOutgoing(vault: vault, peer: twoWay, text: "Pong", createdAt: 1_700_000_001_000)

        try vault.transaction { try vault.put("invited-thread", invited.uuidString.lowercased(), Data([1])) }
        _ = try seedIncoming(vault: vault, peer: invited, text: "Invited hello")

        XCTAssertFalse(try MessageRequests.isMessageRequest(vault, peer: twoWay))
        XCTAssertFalse(try MessageRequests.isMessageRequest(vault, peer: invited))
    }

    func testDeleteConversationRemovesMessagesWhilePreservingSignalSessionAndBlockState() throws {
        let account = UUID(), peer = UUID(), other = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(account: account, root: root) }
        let history = try ConversationHistory(vault: vault)

        let inID = try seedIncoming(vault: vault, peer: peer, text: "Incoming")
        let outID = try seedOutgoing(vault: vault, peer: peer, text: "Outgoing")
        let otherID = try seedIncoming(vault: vault, peer: other, text: "Other")
        let peerKey = peer.uuidString.lowercased()
        try vault.transaction {
            try vault.put("compose", peerKey, Data("draft text".utf8))
            try vault.put("notification-shown", peerKey, Data(inID.uuidString.lowercased().utf8))
            try vault.put("read-pending", "q." + inID.uuidString.lowercased(), Data(peer.uuidString.utf8))
            try vault.put("session", peerKey + "/1", Data([1, 2, 3]))
            try vault.put("identity", peerKey + "/1", Data([4, 5, 6]))
            try vault.put("blocked", peerKey, Data([1]))
        }

        let deleted = try MessageRequests.deleteConversation(vault, peer: peer)
        XCTAssertEqual(deleted.removedMessages, 2)
        XCTAssertEqual(try history.threads().map(\.peer), [other])

        try vault.transaction {
            XCTAssertNil(try vault.get("thread", peerKey))
            XCTAssertNil(try vault.get("compose", peerKey))
            XCTAssertNil(try vault.get("incoming", inID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("outgoing", outID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("pending", outID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("receipt", inID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("sealed-delivery-receipt", inID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("read-pending", "q." + inID.uuidString.lowercased()))
            XCTAssertNotNil(try vault.get("session", peerKey + "/1"))
            XCTAssertNotNil(try vault.get("identity", peerKey + "/1"))
            XCTAssertNotNil(try vault.get("blocked", peerKey))
            XCTAssertNotNil(try vault.get("incoming", otherID.uuidString.lowercased()))
        }
    }
}
