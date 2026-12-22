import Foundation
import SwiftUI
import UIKit
import VipiCore
import XCTest
@testable import Vipi

@MainActor
private final class BulkTriageMockTransport: ChatTransport {
    struct RecordedRequest: Sendable {
        let method: String
        let path: String
        let body: Data?
    }

    var requests: [RecordedRequest] = []
    var handler: ((String, String, Data?) throws -> Data)?

    func request<T: Decodable>(
        _ method: String,
        _ path: String,
        body: Data?,
        device: DeviceCredential?,
        query: [String: String],
        as type: T.Type
    ) async throws -> T {
        requests.append(RecordedRequest(method: method, path: path, body: body))
        let data: Data
        if let handler {
            data = try handler(method, path, body)
        } else {
            data = Data("{}".utf8)
        }
        return try JSONDecoder().decode(T.self, from: data)
    }
}

final class V113BulkTriageTests: XCTestCase {
    private struct Harness {
        let account: UUID
        let root: URL
        let vault: MessageVault
        let core: MessagingCore
        let history: ConversationHistory

        func cleanup() {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
    }

    private func makeHarness() throws -> Harness {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("v113-bulk-\(UUID())")
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let history = try ConversationHistory(vault: vault)
        return Harness(account: account, root: root, vault: vault, core: core, history: history)
    }

    @MainActor
    private func makeChatSession(
        harness: Harness,
        transport: BulkTriageMockTransport,
        withGroups: Bool = false
    ) throws -> ChatSession {
        let chat = try ChatSession(api: transport, userID: harness.account.uuidString.lowercased())
        chat.vault = harness.vault
        chat.core = harness.core
        chat.history = harness.history
        chat.profile = ChatProfile(id: harness.account, username: "self_user", display_name: "Self User")
        chat.ready = true
        if withGroups {
            try chat.openGroups(harness.vault, core: harness.core)
        }
        return chat
    }

    private func seedIncomingRequest(
        vault: MessageVault,
        account: UUID,
        peer: UUID,
        text: String,
        createdAt: Int64,
        withReceiptAndSignalState: Bool = false,
        markBlocked: Bool = false,
        isGuestPeer: Bool? = nil
    ) throws -> (messageID: UUID, receiptID: UUID) {
        let msgID = UUID()
        let receiptID = UUID()
        let peerKey = peer.uuidString.lowercased()
        let msgKey = msgID.uuidString.lowercased()
        let encoder = JSONEncoder()
        let env = ChatEnvelope(
            id: msgID, sender: peer, recipient: account, createdAt: createdAt,
            type: 2, ciphertext: Data([1, 2, 3]))
        let stored = StoredChat(envelope: env, text: text, state: "received")
        let ref = ConversationHistory.Reference(kind: "incoming", id: msgID)
        let cursor = "\(peerKey)/" + String(format: "%019lld", createdAt) + "/" + msgKey
        let summary = ConversationHistory.Summary(peer: peer, latest: cursor, unread: 1)
        let contact = ChatProfile(
            id: peer, username: "peer_\(peerKey.prefix(6))", display_name: "Peer \(peerKey.prefix(4))",
            is_guest: isGuestPeer)

        try vault.transaction {
            try vault.put("incoming", msgKey, encoder.encode(stored))
            try vault.put("history", cursor, encoder.encode(ref))
            try vault.put("thread", peerKey, encoder.encode(summary))
            try vault.put(MessageRequests.unacceptedRecord, peerKey, Data([1]))
            try vault.put("contact", peerKey, encoder.encode(contact))
            try vault.put("sealed-delivery-receipt", msgKey, Data(peerKey.utf8))
            try vault.put("read-pending", "q.\(msgKey)", Data(peerKey.utf8))
            if withReceiptAndSignalState {
                try vault.put("receipt", receiptID.uuidString.lowercased(), Data([1]))
                try vault.put("session", "\(peerKey)/1", Data([0xAA, 0xBB, 0xCC]))
                try vault.put("identity", "\(peerKey)/1", Data([0x11, 0x22, 0x33]))
                try vault.put("peer-device", peerKey, Data([0x44, 0x55]))
                try vault.put("identity-verification", peerKey, Data([0x01]))
            }
            if markBlocked {
                try vault.put("blocked", peerKey, Data([1]))
            }
        }
        return (msgID, receiptID)
    }

    private func wcagContrast(_ fg: UIColor, _ bg: UIColor) -> Double {
        func luminance(_ color: UIColor) -> Double {
            var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
            color.getRed(&r, green: &g, blue: &b, alpha: &a)
            func linear(_ v: CGFloat) -> Double {
                let d = Double(max(0, min(1, v)))
                return d <= 0.03928 ? d / 12.92 : pow((d + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
        }
        let l1 = luminance(fg)
        let l2 = luminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    // MARK: - 1. Contract Parity (`POST /v1/blocks/batch`, `is_guest` default false, no expiry/origin leak)

    func testChatProfileIsGuestDefaultsFalseAndIgnoresExpiryOrigin() throws {
        let id = UUID()
        let omitted = try JSONDecoder().decode(
            ChatProfile.self,
            from: Data(#"{"id":"\#(id.uuidString)","username":"maya","display_name":"Maya"}"#.utf8)
        )
        XCTAssertNil(omitted.is_guest)
        XCTAssertFalse(omitted.isGuestPeer)

        let explicitNull = try JSONDecoder().decode(
            ChatProfile.self,
            from: Data(#"{"id":"\#(id.uuidString)","username":"maya","display_name":"Maya","is_guest":null}"#.utf8)
        )
        XCTAssertFalse(explicitNull.isGuestPeer)

        let explicitFalse = try JSONDecoder().decode(
            ChatProfile.self,
            from: Data(#"{"id":"\#(id.uuidString)","username":"maya","display_name":"Maya","is_guest":false}"#.utf8)
        )
        XCTAssertFalse(explicitFalse.isGuestPeer)

        let guestWithExtraFields = try JSONDecoder().decode(
            ChatProfile.self,
            from: Data(
                #"{"id":"\#(id.uuidString)","username":"temp_user","display_name":"Alex","is_guest":true,"guest_expires_at":"2026-12-30T00:00:00Z","guest_origin":"invite"}"#
                    .utf8
            )
        )
        XCTAssertEqual(guestWithExtraFields.is_guest, true)
        XCTAssertTrue(guestWithExtraFields.isGuestPeer)

        let omittedEncoded = try JSONEncoder().encode(omitted)
        let omittedJSON = try XCTUnwrap(JSONSerialization.jsonObject(with: omittedEncoded) as? [String: Any])
        XCTAssertNil(omittedJSON["is_guest"], "nil is_guest must be omitted from encoded JSON")

        let falseEncoded = try JSONEncoder().encode(explicitFalse)
        let falseJSON = try XCTUnwrap(JSONSerialization.jsonObject(with: falseEncoded) as? [String: Any])
        XCTAssertNil(falseJSON["is_guest"], "false is_guest must be omitted from encoded JSON")

        let encoded = try JSONEncoder().encode(guestWithExtraFields)
        let jsonObject = try XCTUnwrap(JSONSerialization.jsonObject(with: encoded) as? [String: Any])
        XCTAssertEqual(jsonObject["is_guest"] as? Bool, true)
        XCTAssertNil(jsonObject["guest_expires_at"])
        XCTAssertNil(jsonObject["guest_origin"])
        XCTAssertNil(jsonObject["guest_outbound_count"])
    }

    @MainActor
    func testBatchBlockContractAndRateLimitScope() throws {
        let id1 = UUID(), id2 = UUID(), id3 = UUID()
        XCTAssertEqual(ChatSession.maxBatchBlockUserIDs, 100)
        XCTAssertEqual(
            ServiceClient.normalizedRateLimitScope(method: "POST", path: "/v1/blocks/batch"),
            "POST /v1/blocks/batch"
        )
        XCTAssertNotEqual(
            ServiceClient.normalizedRateLimitScope(method: "POST", path: "/v1/blocks/batch"),
            ServiceClient.normalizedRateLimitScope(method: "PUT", path: "/v1/blocks/\(id1.uuidString.lowercased())")
        )

        let decoded = try JSONDecoder().decode(
            ChatSession.BatchBlockResult.self,
            from: Data(
                #"{"blocked":["\#(id1.uuidString)"],"unavailable":["\#(id2.uuidString)"],"skipped_self":["\#(id3.uuidString)"]}"#
                    .utf8
            )
        )
        XCTAssertEqual(decoded.blocked, [id1])
        XCTAssertEqual(decoded.unavailable, [id2])
        XCTAssertEqual(decoded.skipped_self, [id3])

        let empty = try JSONDecoder().decode(ChatSession.BatchBlockResult.self, from: Data("{}".utf8))
        XCTAssertEqual(empty, ChatSession.BatchBlockResult(blocked: [], unavailable: [], skipped_self: []))
    }

    // MARK: - 2. 100-Request Stress Test (O(M) single-pass + preserves receipts/Signal/blocks + background abort)

    func testHundredRequestBatchDeleteSinglePassPreservesCryptoReceiptsAndBlocks() throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }

        var peers: [UUID] = []
        var receiptIDs: [UUID] = []
        let blockedPeer = UUID()
        for i in 0..<100 {
            let peer = i == 0 ? blockedPeer : UUID()
            peers.append(peer)
            let seeded = try seedIncomingRequest(
                vault: harness.vault,
                account: harness.account,
                peer: peer,
                text: "Request \(i)",
                createdAt: 1_700_000_000_000 + Int64(i),
                withReceiptAndSignalState: true,
                markBlocked: peer == blockedPeer,
                isGuestPeer: i % 10 == 0 ? true : nil
            )
            receiptIDs.append(seeded.receiptID)
        }

        #if DEBUG
        harness.vault.debugResetTransactionCounts()
        harness.vault.resetDebugQueryCounts()
        #endif

        let deleted = try MessageRequests.deleteConversationsBatch(harness.vault, peers: Set(peers))
        XCTAssertEqual(deleted.count, 100)

        #if DEBUG
        XCTAssertEqual(harness.vault.debugWriteTransactionCount, 1, "Must execute in one write transaction")
        XCTAssertEqual(harness.vault.debugIDsQueryCount(for: "incoming"), 1, "Must scan incoming once (O(M+N))")
        XCTAssertEqual(harness.vault.debugIDsQueryCount(for: "outgoing"), 1, "Must scan outgoing once (O(M+N))")
        XCTAssertEqual(harness.vault.debugIDsQueryCount(for: "draft"), 1, "Must scan draft once (O(M+N))")
        XCTAssertEqual(harness.vault.debugIDsQueryCount(for: "imported"), 1, "Must scan imported once (O(M+N))")
        XCTAssertEqual(
            harness.vault.debugIDsQueryCount(for: "sealed-delivery-receipt"), 1,
            "Must scan sealed-delivery-receipt once (O(M+N))"
        )
        #endif

        try harness.vault.readTransaction {
            XCTAssertTrue(try harness.vault.ids("incoming").isEmpty)
            XCTAssertTrue(try harness.vault.ids("history").isEmpty)
            XCTAssertTrue(try harness.vault.ids("thread").isEmpty)
            XCTAssertTrue(try harness.vault.ids(MessageRequests.unacceptedRecord).isEmpty)
            XCTAssertTrue(try harness.vault.ids("sealed-delivery-receipt").isEmpty)
            XCTAssertTrue(try harness.vault.ids("read-pending").isEmpty)

            XCTAssertEqual(try harness.vault.ids("receipt").count, 100)
            for receiptID in receiptIDs {
                XCTAssertEqual(try harness.vault.get("receipt", receiptID.uuidString.lowercased()), Data([1]))
            }
            for peer in peers {
                let peerKey = peer.uuidString.lowercased()
                XCTAssertEqual(try harness.vault.get("session", "\(peerKey)/1"), Data([0xAA, 0xBB, 0xCC]))
                XCTAssertEqual(try harness.vault.get("identity", "\(peerKey)/1"), Data([0x11, 0x22, 0x33]))
                XCTAssertEqual(try harness.vault.get("peer-device", peerKey), Data([0x44, 0x55]))
                XCTAssertEqual(try harness.vault.get("identity-verification", peerKey), Data([0x01]))
            }
            XCTAssertEqual(try harness.vault.get("blocked", blockedPeer.uuidString.lowercased()), Data([1]))
        }
    }

    @MainActor
    func testBackgroundAbortRollsBackAndPreventsVaultWrites() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport)

        var peers: [UUID] = []
        for i in 0..<10 {
            let peer = UUID()
            peers.append(peer)
            _ = try seedIncomingRequest(
                vault: harness.vault, account: harness.account, peer: peer,
                text: "Req \(i)", createdAt: 1_700_000_100_000 + Int64(i))
        }
        try chat.reload()

        // Mid-batch shouldAbort rolls back cleanly without partial deletes.
        var checks = 0
        XCTAssertThrowsError(
            try MessageRequests.deleteConversationsBatch(
                harness.vault,
                peers: Set(peers),
                shouldAbort: {
                    checks += 1
                    return checks >= 5
                }
            )
        ) { error in
            XCTAssertTrue(error is CancellationError)
        }
        let remainingAfterRollback = try harness.vault.readTransaction {
            try harness.vault.ids("thread").count
        }
        XCTAssertEqual(remainingAfterRollback, 10, "Rollback must leave all 10 requests intact")

        // Background gate rejects async bulk mutations immediately before opening SQLite.
        chat.backgroundGate.isInBackground = true
        do {
            try await chat.deleteConversationsBatchAsync(peers)
            XCTFail("Expected CancellationError when backgrounded")
        } catch is CancellationError {}
        do {
            try await chat.acceptMessageRequestsBatch(peers)
            XCTFail("Expected CancellationError when backgrounded")
        } catch is CancellationError {}
        do {
            try await chat.bulkUpdateConversationsAsync(
                directPeers: peers, groupIDs: [], action: .archive(true))
            XCTFail("Expected CancellationError when backgrounded")
        } catch is CancellationError {}
    }

    // MARK: - 3. Bulk Accept, Bulk Mark Read (watermark preserved), Bulk Unpin, Select All, Filtering

    @MainActor
    func testBulkAcceptMarkReadWatermarkUnpinAndSelectAll() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport, withGroups: true)
        let groups = try XCTUnwrap(chat.groups)

        // Seed 5 requests (2 no-account) + 1 accepted direct + 1 group with existing newer watermark.
        var requestPeers: [UUID] = []
        for i in 0..<5 {
            let peer = UUID()
            requestPeers.append(peer)
            _ = try seedIncomingRequest(
                vault: harness.vault, account: harness.account, peer: peer,
                text: i == 3 ? "UniqueBanana" : "Greeting", createdAt: 1_700_000_200_000 + Int64(i),
                isGuestPeer: i < 2 ? true : nil)
        }
        try chat.reload()
        chat.contacts = try harness.vault.readTransaction {
            var map: [UUID: ChatProfile] = [:]
            for k in try harness.vault.ids("contact") {
                if let d = try harness.vault.get("contact", k) {
                    let p = try JSONDecoder().decode(ChatProfile.self, from: d)
                    map[p.id] = p
                }
            }
            return map
        }
        XCTAssertTrue(MessageRequestTriage.hasNoAccountRequests(chat.messageRequestThreads, chat: chat))
        XCTAssertEqual(
            MessageRequestTriage.filter(
                requests: chat.messageRequestThreads, query: "", mode: .noAccount, chat: chat
            ).count,
            2
        )
        XCTAssertEqual(
            MessageRequestTriage.filter(
                requests: chat.messageRequestThreads, query: "UniqueBanana", mode: .all, chat: chat
            ).count,
            1
        )
        XCTAssertFalse(chat.isGuestPeer(harness.account))

        // Select all / Deselect all scoped to visible IDs without clobbering hidden selections.
        let hiddenID = UUID()
        let visibleIDs = Array(requestPeers.prefix(2))
        var sel: Set<UUID> = [hiddenID]
        XCTAssertFalse(BulkSelectionHelper.allSelected(visible: visibleIDs, selected: sel))
        sel = BulkSelectionHelper.toggledSelection(visible: visibleIDs, selected: sel)
        XCTAssertEqual(sel, Set(visibleIDs + [hiddenID]))
        XCTAssertTrue(BulkSelectionHelper.allSelected(visible: visibleIDs, selected: sel))
        sel = BulkSelectionHelper.toggledSelection(visible: visibleIDs, selected: sel)
        XCTAssertEqual(sel, Set([hiddenID]))

        // Bulk Accept in 1 write transaction + 1 revision bump.
        #if DEBUG
        harness.vault.debugResetTransactionCounts()
        #endif
        let revBeforeAccept = chat.revision
        try await chat.acceptMessageRequestsBatch(requestPeers)
        #if DEBUG
        XCTAssertEqual(harness.vault.debugWriteTransactionCount, 1)
        #endif
        XCTAssertEqual(chat.revision, revBeforeAccept + 1)
        XCTAssertTrue(chat.messageRequestThreads.isEmpty)
        XCTAssertEqual(chat.acceptedThreads.count, 5)

        // Bulk Unpin frees MAX_PINNED = 5 cap so a 6th pin succeeds.
        for (idx, peer) in requestPeers.enumerated() {
            XCTAssertEqual(chat.togglePin(direct: peer, nowMs: 1000 + Int64(idx)), .ok)
        }
        let sixthPeer = UUID()
        _ = try seedIncomingRequest(
            vault: harness.vault, account: harness.account, peer: sixthPeer,
            text: "Sixth", createdAt: 1_700_000_300_000)
        try await chat.acceptMessageRequestsBatch([sixthPeer])
        XCTAssertEqual(chat.togglePin(direct: sixthPeer, nowMs: 2000), .pinLimitReached)

        #if DEBUG
        harness.vault.debugResetTransactionCounts()
        #endif
        try await chat.bulkUpdateConversationsAsync(
            directPeers: requestPeers, groupIDs: [], action: .unpin)
        #if DEBUG
        XCTAssertEqual(harness.vault.debugWriteTransactionCount, 1)
        #endif
        XCTAssertEqual(chat.totalPinnedChatCount, 0)
        XCTAssertEqual(chat.togglePin(direct: sixthPeer, nowMs: 3000), .ok)

        // Bulk Mark Read preserves newer group watermark (R4-P0-5) and clears direct + group unread.
        let groupID = UUID()
        let senderID = UUID()
        let olderMsgID = UUID()
        let newerWatermarkID = UUID()
        let olderMsg = GroupMessage(
            id: olderMsgID, groupID: groupID, epoch: 1, membershipRevision: 1,
            sender: senderID, text: "Old message", createdAt: 1000, delivery: .received)
        var initialPrefs = GroupLocalPreferences()
        initialPrefs.manual_unread = true
        initialPrefs.explicitUnreadIDs = [olderMsgID]
        initialPrefs.lastReadTimestamp = 9999
        initialPrefs.lastReadMessageID = newerWatermarkID
        try groups.store.saveMessage(olderMsg)
        try harness.vault.transaction {
            try harness.vault.put(
                "group-preferences", groupID.uuidString.lowercased(), JSONEncoder().encode(initialPrefs))
        }
        #if DEBUG
        harness.vault.debugResetTransactionCounts()
        #endif
        try await chat.bulkUpdateConversationsAsync(
            directPeers: requestPeers, groupIDs: [groupID], action: .markReadOrUnread(markUnread: false))
        #if DEBUG
        XCTAssertEqual(harness.vault.debugWriteTransactionCount, 1)
        #endif
        XCTAssertTrue(chat.threads.filter { requestPeers.contains($0.peer) }.allSatisfy { $0.unread == 0 })
        let updatedGroupPrefs = try groups.store.preferences(groupID)
        XCTAssertFalse(updatedGroupPrefs.manual_unread)
        XCTAssertTrue(updatedGroupPrefs.explicitUnreadIDs.isEmpty)
        XCTAssertEqual(updatedGroupPrefs.lastReadTimestamp, 9999, "Watermark must never regress")
        XCTAssertEqual(updatedGroupPrefs.lastReadMessageID, newerWatermarkID)
    }

    // MARK: - 4. Batch Block Chunking (>100 -> 2 calls), unavailable guest, single groups refresh, error surfacing

    @MainActor
    func testBatchBlockChunksAt100HandlesUnavailableAndRefreshesGroupsOnce() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport, withGroups: true)

        var peers: [UUID] = []
        for i in 0..<105 {
            let peer = UUID()
            peers.append(peer)
            _ = try seedIncomingRequest(
                vault: harness.vault, account: harness.account, peer: peer,
                text: "Spam \(i)", createdAt: 1_700_000_400_000 + Int64(i),
                withReceiptAndSignalState: true, isGuestPeer: i == 0 ? true : nil)
        }
        try chat.reload()
        let expiredGuest = peers.sorted { $0.uuidString.lowercased() < $1.uuidString.lowercased() }[0]

        var batchChunkSizes: [Int] = []
        var groupRefreshCount = 0
        transport.handler = { method, path, body in
            if method == "POST", path == "/v1/blocks/batch", let body {
                let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: body) as? [String: Any])
                let ids = try XCTUnwrap(obj["user_ids"] as? [String])
                batchChunkSizes.append(ids.count)
                var blocked: [String] = []
                var unavailable: [String] = []
                for raw in ids {
                    if raw == expiredGuest.uuidString.lowercased() {
                        unavailable.append(raw)
                    } else {
                        blocked.append(raw)
                    }
                }
                return try JSONSerialization.data(
                    withJSONObject: ["blocked": blocked, "unavailable": unavailable, "skipped_self": []])
            }
            if method == "GET", path == "/v1/groups" {
                groupRefreshCount += 1
                return Data(#"{"groups":[],"invitations":[]}"#.utf8)
            }
            return Data("{}".utf8)
        }

        let result = try await chat.blockPeersBatch(peers, deleteLocalChats: true)
        XCTAssertEqual(batchChunkSizes, [100, 5], "105 peers must split into chunks of 100 and 5")
        XCTAssertEqual(result.blocked.count, 104)
        XCTAssertEqual(result.unavailable, [expiredGuest])
        XCTAssertEqual(groupRefreshCount, 1, "Must refresh groups exactly once at the end")
        XCTAssertTrue(chat.threads.isEmpty, "Expired unavailable guest chat must also be deleted cleanly")
        XCTAssertTrue(
            chat.blockedPeers.contains(expiredGuest),
            "Unavailable expired guest must also be blocked locally"
        )
        XCTAssertEqual(chat.blockedPeers.count, 105)
        let blockedMarker = try harness.vault.readTransaction {
            try harness.vault.get("blocked", expiredGuest.uuidString.lowercased())
        }
        XCTAssertEqual(blockedMarker, Data([1]))
    }

    @MainActor
    func testBatchBlockDeleteFalseAlsoBlocksUnavailableLocally() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport)
        let livePeer = UUID()
        let expiredPeer = UUID()
        _ = try seedIncomingRequest(
            vault: harness.vault, account: harness.account, peer: livePeer,
            text: "Live", createdAt: 1_700_000_410_000)
        _ = try seedIncomingRequest(
            vault: harness.vault, account: harness.account, peer: expiredPeer,
            text: "Expired", createdAt: 1_700_000_411_000, isGuestPeer: true)
        try chat.reload()
        transport.handler = { method, path, _ in
            if method == "POST", path == "/v1/blocks/batch" {
                return try JSONSerialization.data(
                    withJSONObject: [
                        "blocked": [livePeer.uuidString.lowercased()],
                        "unavailable": [expiredPeer.uuidString.lowercased()],
                        "skipped_self": []
                    ]
                )
            }
            return Data("{}".utf8)
        }
        _ = try await chat.blockPeersBatch([livePeer, expiredPeer], deleteLocalChats: false)
        XCTAssertEqual(chat.blockedPeers, Set([livePeer, expiredPeer]))
        XCTAssertEqual(chat.threads.count, 2, "deleteLocalChats: false must keep local threads")
    }

    @MainActor
    func testBatchBlockFallsBackToSinglePUTOn404AndHandlesExpiredPeer() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport)
        let p1 = UUID(), p2 = UUID(), expired = UUID()
        for (idx, p) in [p1, p2, expired].enumerated() {
            _ = try seedIncomingRequest(
                vault: harness.vault, account: harness.account, peer: p,
                text: "Msg \(idx)", createdAt: 1_700_000_420_000 + Int64(idx))
        }
        try chat.reload()
        var batchCalls = 0
        var singleCalls = 0
        transport.handler = { method, path, _ in
            if method == "POST", path == "/v1/blocks/batch" {
                batchCalls += 1
                throw ServiceFailure(status: 404, code: "not_found")
            }
            if method == "PUT", path.hasPrefix("/v1/blocks/") {
                singleCalls += 1
                if path.hasSuffix(expired.uuidString.lowercased()) {
                    throw ServiceFailure(status: 404, code: "recipient_unavailable")
                }
                return Data(#"{"blocked":true}"#.utf8)
            }
            return Data("{}".utf8)
        }
        let result = try await chat.blockPeersBatch([p1, p2, expired], deleteLocalChats: true)
        XCTAssertEqual(batchCalls, 1)
        XCTAssertEqual(singleCalls, 3)
        XCTAssertEqual(Set(result.blocked), Set([p1, p2]))
        XCTAssertEqual(result.unavailable, [expired])
        XCTAssertEqual(chat.blockedPeers, Set([p1, p2, expired]))
        XCTAssertTrue(chat.threads.isEmpty)
    }

    func testBlockOnlyBatchWipesPeerLearningInSinglePass() throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let groupID = UUID()
        let groupKey = groupID.uuidString.lowercased()
        let keptPeer = UUID()
        let keptKey = keptPeer.uuidString.lowercased()
        var blockedPeers: Set<UUID> = []
        try harness.vault.transaction {
            try harness.vault.put("peer-learning-context", "group:\(groupKey):\(keptKey)", Data([1]))
            try harness.vault.put("sent-learning-context", "group:\(groupKey)/\(keptKey)/dev1", Data([1]))
            for _ in 0..<50 {
                let peer = UUID()
                blockedPeers.insert(peer)
                let pk = peer.uuidString.lowercased()
                try harness.vault.put("peer-learning-context", "group:\(groupKey):\(pk)", Data([1]))
                try harness.vault.put("sent-learning-context", "group:\(groupKey)/\(pk)/dev1", Data([1]))
            }
        }
        #if DEBUG
        harness.vault.resetDebugQueryCounts()
        #endif
        try MessageRequests.blockAndDeleteBatch(harness.vault, blockedPeers: blockedPeers, deletePeers: [])
        #if DEBUG
        XCTAssertEqual(harness.vault.debugIDsQueryCount(for: "peer-learning-context"), 1)
        XCTAssertEqual(harness.vault.debugIDsQueryCount(for: "sent-learning-context"), 1)
        #endif
        try harness.vault.readTransaction {
            XCTAssertEqual(
                try harness.vault.ids("peer-learning-context"), ["group:\(groupKey):\(keptKey)"])
            XCTAssertEqual(
                try harness.vault.ids("sent-learning-context"), ["group:\(groupKey)/\(keptKey)/dev1"])
        }
    }

    func testShouldAbortBeforeCommitRollsBackTransaction() throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        var checks = 0
        XCTAssertThrowsError(
            try harness.vault.transaction(shouldAbort: {
                checks += 1
                return checks >= 2
            }) {
                try harness.vault.put("local", "abort-before-commit", Data([1]))
            }
        ) { error in
            XCTAssertTrue(error is CancellationError)
        }
        let persisted = try harness.vault.readTransaction {
            try harness.vault.get("local", "abort-before-commit")
        }
        XCTAssertNil(persisted, "shouldAbort right before COMMIT must roll back write")

        XCTAssertThrowsError(
            try harness.vault.transaction {
                try SpacedExposureStore.wipeInTransaction(
                    harness.vault, attachmentIDs: ["att1"], messageIDs: ["m1"], shouldAbort: { true })
            }
        ) { error in
            XCTAssertTrue(error is CancellationError)
        }
        XCTAssertThrowsError(
            try harness.vault.transaction {
                try GroupsStore.markAllReadInTransaction(
                    vault: harness.vault, group: UUID(), shouldAbort: { true })
            }
        ) { error in
            XCTAssertTrue(error is CancellationError)
        }
    }

    @MainActor
    func testBulkMarkReadPreservesMidHopIncomingUnread() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport)
        let peerA = UUID(), peerB = UUID()
        _ = try seedIncomingRequest(
            vault: harness.vault, account: harness.account, peer: peerA,
            text: "A1", createdAt: 1_700_000_430_000)
        _ = try seedIncomingRequest(
            vault: harness.vault, account: harness.account, peer: peerB,
            text: "B1", createdAt: 1_700_000_431_000)
        try chat.reload()

        // Simulate a new incoming message arriving on peerB after UI snapshot, before vault tx runs.
        let racingMsgID = UUID()
        let peerBKey = peerB.uuidString.lowercased()
        let racingKey = racingMsgID.uuidString.lowercased()
        let racingCursor = "\(peerBKey)/" + String(format: "%019lld", 1_700_000_432_000) + "/" + racingKey
        let racingEnv = ChatEnvelope(
            id: racingMsgID, sender: peerB, recipient: harness.account,
            createdAt: 1_700_000_432_000, type: 2, ciphertext: Data([4, 5, 6]))
        let racingStored = StoredChat(envelope: racingEnv, text: "B2 racing", state: "received")
        let racingRef = ConversationHistory.Reference(kind: "incoming", id: racingMsgID)
        try harness.vault.transaction {
            let encoder = JSONEncoder()
            try harness.vault.put("incoming", racingKey, encoder.encode(racingStored))
            try harness.vault.put("history", racingCursor, encoder.encode(racingRef))
            let summary = ConversationHistory.Summary(peer: peerB, latest: racingCursor, unread: 2)
            try harness.vault.put("thread", peerBKey, encoder.encode(summary))
        }

        try await chat.bulkUpdateConversationsAsync(
            directPeers: [peerA, peerB], groupIDs: [], action: .markReadOrUnread(markUnread: false))

        let (unreadA, unreadB) = try harness.vault.readTransaction {
            let aData = try XCTUnwrap(harness.vault.get("thread", peerA.uuidString.lowercased()))
            let a = try JSONDecoder().decode(ConversationHistory.Summary.self, from: aData)
            let b = try JSONDecoder().decode(
                ConversationHistory.Summary.self, from: try XCTUnwrap(harness.vault.get("thread", peerBKey)))
            return (a.unread, b.unread)
        }
        XCTAssertEqual(unreadA, 0, "Peer without racing arrival must be marked read")
        XCTAssertEqual(unreadB, 2, "Peer with mid-hop arrival must keep its unread count")
    }

    @MainActor
    func testBulkMarkReadUsesLatestDisplayForRaceCheck() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport)
        let peerMatch = UUID(), peerRaced = UUID()
        let encoder = JSONEncoder()
        let decoder = JSONDecoder()

        func seedOutOfOrder(peer: UUID, latestTs: Int64, displayTs: Int64) throws -> (String, String) {
            let pk = peer.uuidString.lowercased()
            let olderID = UUID(), displayID = UUID()
            let olderKey = olderID.uuidString.lowercased()
            let displayKey = displayID.uuidString.lowercased()
            let latestCursor = "\(pk)/" + String(format: "%019lld", latestTs) + "/" + olderKey
            let displayCursor = "\(pk)/" + String(format: "%019lld", displayTs) + "/" + displayKey
            let env1 = ChatEnvelope(
                id: olderID, sender: peer, recipient: harness.account,
                createdAt: latestTs, type: 2, ciphertext: Data([1]))
            let env2 = ChatEnvelope(
                id: displayID, sender: peer, recipient: harness.account,
                createdAt: displayTs, type: 2, ciphertext: Data([2]))
            try harness.vault.transaction {
                try harness.vault.put(
                    "incoming", olderKey, encoder.encode(StoredChat(envelope: env1, text: "older", state: "received")))
                try harness.vault.put(
                    "history", latestCursor,
                    encoder.encode(ConversationHistory.Reference(kind: "incoming", id: olderID)))
                try harness.vault.put(
                    "incoming", displayKey,
                    encoder.encode(StoredChat(envelope: env2, text: "display", state: "received")))
                try harness.vault.put(
                    "history", displayCursor,
                    encoder.encode(ConversationHistory.Reference(kind: "incoming", id: displayID)))
                let summary = ConversationHistory.Summary(
                    peer: peer, latest: latestCursor, latestDisplay: displayCursor, unread: 1)
                try harness.vault.put("thread", pk, encoder.encode(summary))
                try ChatListPreferencesStore.saveDirectInTransaction(
                    harness.vault, peer: peer, ChatListPrefs(manual_unread: true))
            }
            return (latestCursor, displayCursor)
        }

        _ = try seedOutOfOrder(peer: peerMatch, latestTs: 1_700_000_600_000, displayTs: 1_700_000_599_000)
        let (racedLatestCursor, _) = try seedOutOfOrder(
            peer: peerRaced, latestTs: 1_700_000_610_000, displayTs: 1_700_000_609_000)
        try chat.reload()

        // Race a newer latestDisplay on peerRaced while keeping summary.latest and unread identical.
        let newerDisplayID = UUID()
        let racedKey = peerRaced.uuidString.lowercased()
        let newerKey = newerDisplayID.uuidString.lowercased()
        let newerCursor = "\(racedKey)/" + String(format: "%019lld", 1_700_000_611_000) + "/" + newerKey
        let newerEnv = ChatEnvelope(
            id: newerDisplayID, sender: peerRaced, recipient: harness.account,
            createdAt: 1_700_000_611_000, type: 2, ciphertext: Data([3]))
        try harness.vault.transaction {
            try harness.vault.put(
                "incoming", newerKey, encoder.encode(StoredChat(envelope: newerEnv, text: "newer", state: "received")))
            try harness.vault.put(
                "history", newerCursor,
                encoder.encode(ConversationHistory.Reference(kind: "incoming", id: newerDisplayID)))
            let racedSummary = ConversationHistory.Summary(
                peer: peerRaced, latest: racedLatestCursor, latestDisplay: newerCursor, unread: 1)
            try harness.vault.put("thread", racedKey, encoder.encode(racedSummary))
        }

        try await chat.bulkUpdateConversationsAsync(
            directPeers: [peerMatch, peerRaced], groupIDs: [], action: .markReadOrUnread(markUnread: false))

        let results = try harness.vault.readTransaction {
            let matchSummary = try decoder.decode(
                ConversationHistory.Summary.self,
                from: try XCTUnwrap(harness.vault.get("thread", peerMatch.uuidString.lowercased())))
            let matchPrefs = try ChatListPreferencesStore.loadDirectInTransaction(harness.vault, peer: peerMatch)
            let racedSummary = try decoder.decode(
                ConversationHistory.Summary.self, from: try XCTUnwrap(harness.vault.get("thread", racedKey)))
            let racedPrefs = try ChatListPreferencesStore.loadDirectInTransaction(harness.vault, peer: peerRaced)
            return (matchSummary.unread, matchPrefs.manual_unread, racedSummary.unread, racedPrefs.manual_unread)
        }
        XCTAssertEqual(results.0, 0, "Matching latestDisplay != latest must still mark read")
        XCTAssertFalse(results.1, "Matching latestDisplay must clear manual_unread")
        XCTAssertEqual(results.2, 1, "Newer mid-hop latestDisplay must preserve unread")
        XCTAssertTrue(results.3, "Newer mid-hop latestDisplay must preserve manual_unread")
    }

    @MainActor
    func testBatchBlockPartialFailureCommitsFirstChunkAndSurfacesError() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport)

        var peers: [UUID] = []
        for i in 0..<102 {
            let peer = UUID()
            peers.append(peer)
            _ = try seedIncomingRequest(
                vault: harness.vault, account: harness.account, peer: peer,
                text: "Msg \(i)", createdAt: 1_700_000_500_000 + Int64(i))
        }
        var call = 0
        transport.handler = { method, path, body in
            if method == "POST", path == "/v1/blocks/batch", let body {
                call += 1
                if call == 2 {
                    throw ServiceFailure(status: 500, code: "server_error")
                }
                let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: body) as? [String: Any])
                let ids = try XCTUnwrap(obj["user_ids"] as? [String])
                return try JSONSerialization.data(
                    withJSONObject: ["blocked": ids, "unavailable": [], "skipped_self": []])
            }
            return Data("{}".utf8)
        }

        do {
            _ = try await chat.blockPeersBatch(peers, deleteLocalChats: true)
            XCTFail("Expected chunk 2 error to surface")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 500)
        }
        XCTAssertEqual(chat.blockedPeers.count, 100, "First succeeded chunk must remain committed locally")
    }

    @MainActor
    func testDestructiveSurfacesBackupBusyAndSkipsSoleOwnerGroup() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport, withGroups: true)
        let peer = UUID()
        _ = try seedIncomingRequest(
            vault: harness.vault, account: harness.account, peer: peer,
            text: "Keep me during backup", createdAt: 1_700_000_600_000)
        try chat.reload()
        chat.historyBusy = true

        let otherID = UUID()
        let soleOwnerGroup = GroupSnapshot(
            id: UUID(), title: "Core Team", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: harness.account, display_name: "Self", username: "self_user",
                    role: .owner, joined_epoch: 1, device_id: harness.core.device.id),
                GroupMember(
                    user_id: otherID, display_name: "Other", username: "other_user",
                    role: .member, joined_epoch: 1, device_id: UUID())
            ],
            invitations: []
        )
        let targets: [InboxConversation] = [
            .friend(try XCTUnwrap(chat.threads.first)),
            .group(soleOwnerGroup, nil)
        ]

        let outcome = await InboxBulkActions.executeDestructive(targets, chat: chat, groups: chat.groups)
        XCTAssertEqual(outcome.deletedDirectCount, 0)
        XCTAssertEqual(outcome.leftGroupCount, 0)
        XCTAssertNotNil(outcome.errorMessage, "Backup-in-progress error must never be swallowed")
        XCTAssertFalse(outcome.shouldClearSelection, "Error must preserve selection so user can retry")
        XCTAssertTrue(
            InboxBulkActions.DestructiveOutcome(
                deletedDirectCount: 1, leftGroupCount: 0, skippedSoleOwnerTitles: [], errorMessage: nil
            ).shouldClearSelection
        )
        XCTAssertEqual(outcome.skippedSoleOwnerTitles, ["Core Team"])
        XCTAssertNotNil(outcome.skippedNotice)
    }

    // MARK: - 5. Polishes: Unread Swipe Contrast, Group Preview Refresh, Compact SE Onboarding

    @MainActor
    func testUnreadSwipeTileContrastAcrossAllAppearances() {
        let traits: [UITraitCollection] = [
            UITraitCollection {
                $0.userInterfaceStyle = .light
                $0.accessibilityContrast = .normal
            },
            UITraitCollection {
                $0.userInterfaceStyle = .dark
                $0.accessibilityContrast = .normal
            },
            UITraitCollection {
                $0.userInterfaceStyle = .light
                $0.accessibilityContrast = .high
            },
            UITraitCollection {
                $0.userInterfaceStyle = .dark
                $0.accessibilityContrast = .high
            }
        ]
        for trait in traits {
            let fg = HomeInboxSwipeRow<EmptyView>.readUnreadTileForegroundUI.resolvedColor(with: trait)
            let bg = HomeInboxSwipeRow<EmptyView>.readUnreadTileBackgroundUI.resolvedColor(with: trait)
            let ratio = wcagContrast(fg, bg)
            XCTAssertGreaterThanOrEqual(
                ratio, 4.5,
                "Unread swipe tile must meet WCAG AA >= 4.5:1 (got \(ratio) for \(trait))"
            )
        }
    }

    @MainActor
    func testGroupInboxSummaryRefreshAbortsInBackgroundAndUpdatesOnNewMessage() async throws {
        let harness = try makeHarness()
        defer { harness.cleanup() }
        let transport = BulkTriageMockTransport()
        let chat = try makeChatSession(harness: harness, transport: transport, withGroups: true)
        let groups = try XCTUnwrap(chat.groups)

        let groupID = UUID()
        let peerID = UUID()
        let snap = GroupSnapshot(
            id: groupID, title: "QR Group", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: harness.account, display_name: "Self", username: "self_user",
                    role: .owner, joined_epoch: 1, device_id: harness.core.device.id),
                GroupMember(
                    user_id: peerID, display_name: "Friend", username: "friend_user",
                    role: .member, joined_epoch: 1, device_id: UUID())
            ],
            invitations: []
        )
        try groups.put(snap)
        let msg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1,
            sender: peerID, text: "First QR group message", createdAt: 1_700_000_700_000, delivery: .received)
        try groups.store.saveMessage(msg)

        // Background gate blocks reading MessageVault during refreshInboxSummaries (KB-IOS-I15/I16).
        chat.backgroundGate.isInBackground = true
        await groups.refreshInboxSummaries()
        XCTAssertNil(groups.inboxSummaries[groupID])

        // Returning to foreground picks up the latest preview promptly before opening the group.
        chat.backgroundGate.isInBackground = false
        let revBefore = groups.revision
        groups.notifyInboxSummaryChanged(for: groupID)
        XCTAssertEqual(groups.revision, revBefore + 1)
        await groups.refreshInboxSummaries()
        XCTAssertEqual(groups.inboxSummaries[groupID]?.latest?.line, "First QR group message")
        XCTAssertEqual(groups.inboxSummaries[groupID]?.unread, 1)

        // Second message bumps preview cleanly.
        let msg2 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1,
            sender: peerID, text: "Second QR group message", createdAt: 1_700_000_701_000, delivery: .received)
        try groups.store.saveMessage(msg2)
        await groups.refreshInboxSummaries()
        XCTAssertEqual(groups.inboxSummaries[groupID]?.latest?.line, "Second QR group message")
        XCTAssertEqual(groups.inboxSummaries[groupID]?.unread, 2)
    }

    @MainActor
    func testCompactSEHeightThreshold() {
        XCTAssertTrue(OnboardingView.isCompactHeight(595))
        XCTAssertTrue(OnboardingView.isCompactHeight(639))
        XCTAssertFalse(OnboardingView.isCompactHeight(640))
        XCTAssertFalse(OnboardingView.isCompactHeight(760))
        XCTAssertFalse(OnboardingView.isCompactHeight(0))
    }
}
