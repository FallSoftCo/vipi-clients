import CryptoKit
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
            let msgKey = id.uuidString.lowercased()
            let peerData = Data(peer.uuidString.lowercased().utf8)
            try vault.put("incoming", msgKey, JSONEncoder().encode(stored))
            try vault.put("receipt", msgKey, Data([1]))
            try vault.put("sealed-delivery-receipt", msgKey, peerData)
            try ConversationHistory.record(
                vault, kind: "incoming", id: id, peer: peer, createdAt: createdAt, unread: true)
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
            let msgKey = id.uuidString.lowercased()
            try vault.put("outgoing", msgKey, JSONEncoder().encode(stored))
            try vault.put("pending", msgKey, Data([1]))
            try ConversationHistory.record(
                vault, kind: "outgoing", id: id, peer: peer, createdAt: createdAt)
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
        XCTAssertFalse(try MessageRequests.isTrusted(vault, peer: stranger))
        XCTAssertTrue(try MessageRequests.isTrusted(vault, peer: friend))

        let threads = try history.threads()
        let classified = try vault.transaction {
            try MessageRequests.classifyPeersInTransaction(vault, threads: threads, blocked: [])
        }
        let partitioned = MessageRequests.partitionThreads(
            threads, blockedPeers: [], acceptedPeers: classified.accepted,
            pendingRequestPeers: classified.pending)
        XCTAssertEqual(partitioned.accepted.map(\.peer), [friend])
        XCTAssertEqual(partitioned.requests.map(\.peer), [stranger])

        try MessageRequests.accept(vault, peer: stranger)
        XCTAssertFalse(try MessageRequests.isMessageRequest(vault, peer: stranger))
        XCTAssertTrue(try MessageRequests.isTrusted(vault, peer: stranger))
    }

    func testBlockedAcceptedAndUntrustedChatsAreBothHiddenFromInbox() throws {
        let account = UUID(), stranger = UUID(), friend = UUID(), activeFriend = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(account: account, root: root) }
        let history = try ConversationHistory(vault: vault)

        _ = try seedIncoming(vault: vault, peer: stranger, text: "Spam")
        _ = try seedIncoming(vault: vault, peer: friend, text: "Old friend")
        _ = try seedIncoming(vault: vault, peer: activeFriend, text: "Still talking")
        try MessageRequests.accept(vault, peer: friend)
        try MessageRequests.accept(vault, peer: activeFriend)
        try vault.transaction {
            try vault.put("blocked", stranger.uuidString.lowercased(), Data([1]))
            try vault.put("blocked", friend.uuidString.lowercased(), Data([1]))
        }

        let threads = try history.threads()
        let blocked: Set<UUID> = [stranger, friend]
        let classified = try vault.transaction {
            try MessageRequests.classifyPeersInTransaction(vault, threads: threads, blocked: blocked)
        }
        let partitioned = MessageRequests.partitionThreads(
            threads, blockedPeers: blocked, acceptedPeers: classified.accepted,
            pendingRequestPeers: classified.pending)
        XCTAssertEqual(partitioned.accepted.map(\.peer), [activeFriend])
        XCTAssertTrue(partitioned.requests.isEmpty)
        XCTAssertEqual(Set(partitioned.blocked.map(\.peer)), Set([stranger, friend]))
    }

    func testBlockingAcceptedPeerImmediatelyRemovesThreadFromAccepted() throws {
        let account = UUID(), friend = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(account: account, root: root) }
        let history = try ConversationHistory(vault: vault)

        _ = try seedIncoming(vault: vault, peer: friend, text: "Coffee tomorrow?")
        try MessageRequests.accept(vault, peer: friend)
        let threads = try history.threads()
        let classified = try vault.transaction {
            try MessageRequests.classifyPeersInTransaction(vault, threads: threads, blocked: [])
        }
        let beforeBlock = MessageRequests.partitionThreads(
            threads, blockedPeers: [], acceptedPeers: classified.accepted,
            pendingRequestPeers: classified.pending)
        XCTAssertEqual(beforeBlock.accepted.map(\.peer), [friend])
        XCTAssertTrue(beforeBlock.blocked.isEmpty)

        let afterBlock = MessageRequests.partitionThreads(
            threads, blockedPeers: [friend], acceptedPeers: classified.accepted,
            pendingRequestPeers: classified.pending)
        XCTAssertTrue(afterBlock.accepted.isEmpty)
        XCTAssertTrue(afterBlock.requests.isEmpty)
        XCTAssertEqual(afterBlock.blocked.map(\.peer), [friend])
    }

    func testOutgoingAndInvitedThreadsAreAutoTrustedAndMemoizedOnUpgrade() throws {
        let account = UUID(), twoWay = UUID(), invited = UUID(), zeroHistory = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(account: account, root: root) }
        let history = try ConversationHistory(vault: vault)

        _ = try seedIncoming(vault: vault, peer: twoWay, text: "Ping", createdAt: 1_700_000_000_000)
        _ = try seedOutgoing(vault: vault, peer: twoWay, text: "Pong", createdAt: 1_700_000_001_000)

        try vault.transaction {
            try vault.put("invited-thread", invited.uuidString.lowercased(), Data([1]))
        }
        _ = try seedIncoming(vault: vault, peer: invited, text: "Invited hello")

        XCTAssertFalse(try MessageRequests.isMessageRequest(vault, peer: twoWay))
        XCTAssertFalse(try MessageRequests.isMessageRequest(vault, peer: invited))
        // Untrusted zero-history stranger fails closed for isTrusted.
        XCTAssertFalse(try MessageRequests.isTrusted(vault, peer: zeroHistory))

        let threads = try history.threads()
        let classified = try vault.transaction {
            try MessageRequests.classifyPeersInTransaction(vault, threads: threads, blocked: [])
        }
        XCTAssertTrue(classified.accepted.contains(twoWay))
        XCTAssertTrue(classified.pending.isEmpty)
        try vault.transaction {
            XCTAssertNotNil(
                try vault.get(MessageRequests.acceptedRecord, twoWay.uuidString.lowercased()))
        }
    }

    func testDeleteConversationPurgesPlaintextCachesAndPreservesReceiptAndRatchet() throws {
        let account = UUID(), peer = UUID(), other = UUID()
        let (vault, root) = try makeVault(account: account)
        defer { cleanup(account: account, root: root) }
        let history = try ConversationHistory(vault: vault)
        let journal = MessageJournal(vault: vault)

        let inID = try seedIncoming(vault: vault, peer: peer, text: "Incoming")
        let outID = try seedOutgoing(vault: vault, peer: peer, text: "Outgoing")
        let otherID = try seedIncoming(vault: vault, peer: other, text: "Other")
        let peerKey = peer.uuidString.lowercased()
        let upperIn = inID.uuidString
        let upperOther = otherID.uuidString
        let planKeyTarget = vault.opaqueID(scope: "word-plan-message-v1", value: upperIn) + "/es"
        let planKeyOther = vault.opaqueID(scope: "word-plan-message-v1", value: upperOther) + "/es"
        let transPrefixTarget =
            SHA256.hash(data: Data(upperIn.utf8)).map { String(format: "%02x", $0) }.joined() + "/"
        let transPrefixOther =
            SHA256.hash(data: Data(upperOther.utf8)).map { String(format: "%02x", $0) }.joined()
            + "/"
        try vault.transaction {
            try vault.put("compose", peerKey, Data("draft text".utf8))
            try vault.put("notification-shown", peerKey, Data(inID.uuidString.lowercased().utf8))
            try vault.put("read-pending", "q." + inID.uuidString.lowercased(), Data(peer.uuidString.utf8))
            try vault.put("private-avatar", peerKey, Data([1, 2]))
            try vault.put("conversation-language", "direct:" + peerKey, Data("fr".utf8))
            try vault.put("message-word-plan", planKeyTarget, Data([1]))
            try vault.put("message-word-plan", planKeyOther, Data([1]))
            try vault.put("full-message-translation", transPrefixTarget + "k", Data("plain".utf8))
            try vault.put("full-message-translation", transPrefixOther + "k", Data("keep".utf8))
            try vault.put("full-message-translation-failure", transPrefixTarget + "k", Data([1]))
            try vault.put("message-input-language", transPrefixTarget + "k", Data("en".utf8))
            try vault.put("session", peerKey + "/1", Data([1, 2, 3]))
            try vault.put("identity", peerKey + "/1", Data([4, 5, 6]))
            try vault.put("blocked", peerKey, Data([1]))
        }

        let deleted = try MessageRequests.deleteConversation(vault, peer: peer)
        XCTAssertEqual(deleted.removedMessages, 2)
        XCTAssertEqual(deleted.removedMessageIDs, Set([inID, outID]))
        XCTAssertEqual(try history.threads().map(\.peer), [other])

        // Late status update for deleted outgoing message MUST no-op cleanly instead of throwing.
        XCTAssertNoThrow(try journal.applyStatus(outID, state: "delivered"))

        try vault.transaction {
            XCTAssertNil(try vault.get("thread", peerKey))
            XCTAssertNil(try vault.get("compose", peerKey))
            XCTAssertNil(try vault.get("private-avatar", peerKey))
            XCTAssertNil(try vault.get("conversation-language", "direct:" + peerKey))
            XCTAssertNil(try vault.get("incoming", inID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("outgoing", outID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("pending", outID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("sealed-delivery-receipt", inID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("read-pending", "q." + inID.uuidString.lowercased()))
            XCTAssertNil(try vault.get("message-word-plan", planKeyTarget))
            XCTAssertNil(try vault.get("full-message-translation", transPrefixTarget + "k"))
            XCTAssertNil(try vault.get("full-message-translation-failure", transPrefixTarget + "k"))
            XCTAssertNil(try vault.get("message-input-language", transPrefixTarget + "k"))
            // Server-dequeue receipt, Signal session/identity, block state, and other peer survive!
            XCTAssertNotNil(try vault.get("receipt", inID.uuidString.lowercased()))
            XCTAssertNotNil(try vault.get("session", peerKey + "/1"))
            XCTAssertNotNil(try vault.get("identity", peerKey + "/1"))
            XCTAssertNotNil(try vault.get("blocked", peerKey))
            XCTAssertNotNil(try vault.get("incoming", otherID.uuidString.lowercased()))
            XCTAssertNotNil(try vault.get("message-word-plan", planKeyOther))
            XCTAssertNotNil(try vault.get("full-message-translation", transPrefixOther + "k"))
        }
    }

    func testMessagingCoreDecryptsCleanlyAfterDeleteWithoutBreakingRatchet() throws {
        let alice = UUID(), bob = UUID(), now = Int64(Date().timeIntervalSince1970 * 1000)
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            try? FileManager.default.removeItem(at: root)
            for id in [alice, bob] {
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            }
        }
        let aliceVault = try MessageVault(account: alice, directory: root)
        let bobVault = try MessageVault(account: bob, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        _ = try ConversationHistory(vault: bobVault)

        let bobPub = try bobCore.keys.publication(now: now)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))

        let first = try aliceCore.queue(
            id: UUID(), peer: bob, text: "First message", createdAt: now, now: now)
        let receivedFirst = try bobCore.receive(first, now: now)
        XCTAssertEqual(receivedFirst.text, "First message")
        XCTAssertTrue(try MessageRequests.isMessageRequest(bobVault, peer: alice))

        // Delete Bob's thread cleanly, then Alice sends a follow-up on the existing Signal ratchet.
        try MessageRequests.deleteConversation(bobVault, peer: alice)
        let second = try aliceCore.queue(
            id: UUID(), peer: bob, text: "After delete", createdAt: now + 1000, now: now + 1000)
        let receivedSecond = try bobCore.receive(second, now: now + 1000)
        XCTAssertEqual(receivedSecond.text, "After delete")
        XCTAssertTrue(try MessageRequests.isMessageRequest(bobVault, peer: alice))
    }
}
