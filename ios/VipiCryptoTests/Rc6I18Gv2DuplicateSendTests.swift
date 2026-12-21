import Foundation
import VipiCore
import XCTest

@testable import Vipi

private final class Rc6I18ClosureTransport: ChatTransport {
    var handler: (String, String, Data?, DeviceCredential?, [String: String]) async throws -> Data

    init(handler: @escaping (String, String, Data?, DeviceCredential?, [String: String]) async throws -> Data) {
        self.handler = handler
    }

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        let data = try await handler(method, path, body, device, query)
        return try JSONDecoder().decode(type, from: data)
    }
}

private actor Rc6I18AsyncGate {
    private var entered = false
    private var released = false
    private var enterWaiters: [CheckedContinuation<Void, Never>] = []
    private var releaseWaiters: [CheckedContinuation<Void, Never>] = []

    func signalEnteredAndWaitForRelease() async {
        if !entered {
            entered = true
            let waiters = enterWaiters
            enterWaiters.removeAll()
            for waiter in waiters { waiter.resume() }
        }
        guard !released else { return }
        await withCheckedContinuation { continuation in
            releaseWaiters.append(continuation)
        }
    }

    func waitUntilEntered() async {
        guard !entered else { return }
        await withCheckedContinuation { continuation in
            enterWaiters.append(continuation)
        }
    }

    func release() {
        released = true
        let waiters = releaseWaiters
        releaseWaiters.removeAll()
        for waiter in waiters { waiter.resume() }
    }
}

private actor Rc6I18Counter {
    private var posts = 0
    private var ciphertexts: [String] = []
    private var mode = "ok"

    func setMode(_ next: String) { mode = next }
    func currentMode() -> String { mode }

    func recordPost(ciphertext: String?) -> Int {
        posts += 1
        if let ciphertext { ciphertexts.append(ciphertext) }
        return posts
    }

    func postCount() -> Int { posts }
    func recordedCiphertexts() -> [String] { ciphertexts }
}

private struct Rc6I18Harness {
    let root: URL
    let aliceID: UUID
    let bobID: UUID
    let groupID: UUID
    let nowMs: Int64
    let aliceVault: MessageVault
    let bobVault: MessageVault
    let aliceCore: MessagingCore
    let bobCore: MessagingCore
    let aliceStore: GroupsStore
    let aliceMembership: GroupsMembership
    let snapshot: GroupSnapshot
}

@MainActor final class Rc6I18Gv2DuplicateSendTests: XCTestCase {
    private func makeISO8601(_ ms: Int64) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
    }

    private func makeHarness(tag: String) throws -> Rc6I18Harness {
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("rc6-i18-\(tag)-\(UUID().uuidString.lowercased())")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        let aliceID = UUID()
        let bobID = UUID()
        let groupID = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)

        let aliceVault = try MessageVault(account: aliceID, directory: root)
        let bobVault = try MessageVault(account: bobID, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let aliceStore = GroupsStore(vault: aliceVault)
        let aliceMembership = GroupsMembership(vault: aliceVault)

        let snapshot = GroupSnapshot(
            id: groupID, title: "Launch Crew", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "alice", role: .owner, joined_epoch: 1,
                    device_id: aliceCore.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: bobID, display_name: "Bob", username: "bob", role: .member, joined_epoch: 1,
                    device_id: bobCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        try aliceStore.save(snapshot)
        try aliceStore.saveActiveIDs([groupID])
        try aliceVault.transaction {
            let members = [
                GroupsV2Member(userID: aliceID.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: bobID.uuidString.lowercased(), role: .member)
            ]
            let pkt = BootstrapRosterPacket(
                groupID: groupID.uuidString.lowercased(), epoch: 1, revision: 1, keyGeneration: 1, maxMembers: 250,
                rosterHash: GroupsV2RosterHash.compute(
                    groupID: groupID.uuidString.lowercased(), revision: 1, members: members),
                members: members)
            _ = try aliceMembership.bootstrapFromPacketInTransaction(
                pkt, authenticatedSender: aliceID, serverGroup: snapshot)
            let tracked = "\(groupID.uuidString.lowercased())/\(bobID.uuidString.lowercased())"
            try aliceVault.put("group-sk-dist", tracked, Data(bobCore.device.id.uuidString.lowercased().utf8))
        }

        return Rc6I18Harness(
            root: root, aliceID: aliceID, bobID: bobID, groupID: groupID, nowMs: nowMs,
            aliceVault: aliceVault, bobVault: bobVault, aliceCore: aliceCore, bobCore: bobCore,
            aliceStore: aliceStore, aliceMembership: aliceMembership, snapshot: snapshot)
    }

    private func teardown(_ h: Rc6I18Harness) {
        try? h.aliceVault.close()
        try? h.bobVault.close()
        for id in [h.aliceID, h.bobID] {
            KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
        }
        try? FileManager.default.removeItem(at: h.root)
    }

    private func makeTransport(
        harness h: Rc6I18Harness,
        counter: Rc6I18Counter,
        firstPostGate: Rc6I18AsyncGate? = nil
    ) throws -> Rc6I18ClosureTransport {
        let groupID = h.groupID
        let createdISO = makeISO8601(h.nowMs)
        let expiresISO = makeISO8601(h.nowMs + 86_400_000)
        let listData = try JSONEncoder().encode([h.snapshot])
        return Rc6I18ClosureTransport { method, path, body, _, _ in
            if method == "GET", path == "/v1/groups" {
                let groupsJSON = String(decoding: listData, as: UTF8.self)
                return Data("{\"groups\":\(groupsJSON),\"invitations\":[]}".utf8)
            }
            if method == "GET", path.hasSuffix("/skdm-requests") {
                return Data(#"{"requests":[]}"#.utf8)
            }
            if method == "GET", path.hasSuffix("/broadcasts") {
                let page: [String: Any] = [
                    "group_id": groupID.uuidString.lowercased(),
                    "latest_seq": 0,
                    "joined_seq": 0,
                    "last_acked_seq": 0,
                    "has_more": false,
                    "messages": []
                ]
                return try JSONSerialization.data(withJSONObject: page)
            }
            if method == "POST", path.hasSuffix("/broadcast") {
                var msgIDStr = ""
                var ciphertext: String?
                if let body, let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any] {
                    msgIDStr = (obj["message_id"] as? String) ?? ""
                    ciphertext = obj["ciphertext"] as? String
                }
                let seq = await counter.recordPost(ciphertext: ciphertext)
                if seq == 1, let firstPostGate {
                    await firstPostGate.signalEnteredAndWaitForRelease()
                }
                let mode = await counter.currentMode()
                if mode == "fail503" {
                    throw ServiceFailure(status: 503, code: "service_unavailable")
                }
                if mode == "conflict409" || (mode == "conflictAfterFirst" && seq > 1) {
                    throw ServiceFailure(status: 409, code: "group_request_conflict")
                }
                let receipt: [String: Any] = [
                    "group_id": groupID.uuidString.lowercased(),
                    "seq": seq,
                    "message_id": msgIDStr,
                    "epoch": 1,
                    "kind": "message",
                    "created_at": createdISO,
                    "expires_at": expiresISO,
                    "admitted": true
                ]
                return try JSONSerialization.data(withJSONObject: receipt)
            }
            return Data("{}".utf8)
        }
    }

    func testConcurrentSendAndSynchronizePostsBroadcastOnceAndCommitsAccepted() async throws {
        let h = try makeHarness(tag: "concurrent-sync")
        defer { teardown(h) }
        let counter = Rc6I18Counter()
        await counter.setMode("conflictAfterFirst")
        let gate = Rc6I18AsyncGate()
        let transport = try makeTransport(harness: h, counter: counter, firstPostGate: gate)
        let session = try GroupsSession(
            account: h.aliceID,
            api: GroupsAPI(transport: transport, device: h.aliceCore.device),
            store: h.aliceStore,
            crypto: GroupsCrypto(vault: h.aliceVault, core: h.aliceCore, store: h.aliceStore),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { session.close() }
        try session.put(h.snapshot)

        let msgID = UUID()
        let enqueued = await session.send(h.snapshot, text: "Hello GV2", messageID: msgID)
        XCTAssertTrue(enqueued)
        await gate.waitUntilEntered()
        XCTAssertNotNil(session.inFlightSendTasks[msgID], "send task must remain tracked while POST is in flight")

        let syncTask = Task { @MainActor in
            await session.synchronize()
        }
        await Task.yield()
        await gate.release()
        await syncTask.value
        await session.waitForPendingSends()

        // Run a second synchronize after commit to prove settled messages never re-POST.
        await session.synchronize()

        let postCount = await counter.postCount()
        XCTAssertEqual(postCount, 1, "Concurrent send() + synchronize() must issue exactly 1 POST /broadcast")
        let persisted = try h.aliceStore.message(h.groupID, id: msgID)
        XCTAssertEqual(persisted?.delivery, .accepted)
        XCTAssertNotEqual(persisted?.delivery, .failed)
        XCTAssertNil(session.notice)
        let sentCount = try h.aliceVault.readTransaction {
            try h.aliceVault.get(GroupsV2SenderKeys.messageCountKind, h.groupID.uuidString.lowercased())
                .flatMap { Int(String(decoding: $0, as: UTF8.self)) }
        }
        XCTAssertEqual(sentCount, 1)
    }

    func testSynchronizeSkipsQueuedMessageWhileInFlightSendTaskExists() async throws {
        let h = try makeHarness(tag: "sync-skip-inflight")
        defer { teardown(h) }
        let counter = Rc6I18Counter()
        let transport = try makeTransport(harness: h, counter: counter)
        let session = try GroupsSession(
            account: h.aliceID,
            api: GroupsAPI(transport: transport, device: h.aliceCore.device),
            store: h.aliceStore,
            crypto: GroupsCrypto(vault: h.aliceVault, core: h.aliceCore, store: h.aliceStore),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { session.close() }
        try session.put(h.snapshot)

        let msg = GroupMessage(
            id: UUID(), groupID: h.groupID, epoch: 1, membershipRevision: 1, sender: h.aliceID,
            text: "Still sending", createdAt: h.nowMs, delivery: .queued)
        try h.aliceStore.saveMessage(msg)

        let holdGate = Rc6I18AsyncGate()
        let holder = Task<Void, Never> {
            await holdGate.signalEnteredAndWaitForRelease()
        }
        await holdGate.waitUntilEntered()
        session.inFlightSendTasks[msg.id] = holder
        defer {
            session.inFlightSendTasks.removeValue(forKey: msg.id)
            holder.cancel()
        }

        await session.synchronize()
        await holdGate.release()
        await holder.value

        let postCount = await counter.postCount()
        XCTAssertEqual(postCount, 0, "synchronize() must skip queued messages with inFlightSendTasks != nil")
        XCTAssertEqual(try h.aliceStore.message(h.groupID, id: msg.id)?.delivery, .queued)
    }

    func testRetryStaleQueuedSnapshotAfterAcceptedIsStrictNoOp() async throws {
        let h = try makeHarness(tag: "stale-retry")
        defer { teardown(h) }
        let counter = Rc6I18Counter()
        await counter.setMode("fail503")
        let transport = try makeTransport(harness: h, counter: counter)
        let session = try GroupsSession(
            account: h.aliceID,
            api: GroupsAPI(transport: transport, device: h.aliceCore.device),
            store: h.aliceStore,
            crypto: GroupsCrypto(vault: h.aliceVault, core: h.aliceCore, store: h.aliceStore),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { session.close() }
        try session.put(h.snapshot)

        let staleQueued = GroupMessage(
            id: UUID(), groupID: h.groupID, epoch: 1, membershipRevision: 1, sender: h.aliceID,
            text: "Genuine retry then no-op", createdAt: h.nowMs, delivery: .queued)
        try h.aliceStore.saveMessage(staleQueued)

        // First attempt hits 503 leaving persisted delivery == .queued with pending broadcast stored.
        await session.retry(staleQueued)
        let pendingKey = "\(h.groupID.uuidString.lowercased())/\(staleQueued.id.uuidString.lowercased())"
        let hasPending = try h.aliceVault.readTransaction {
            try h.aliceVault.get(GroupsV2SenderKeys.pendingBroadcastKind, pendingKey) != nil
        }
        XCTAssertTrue(hasPending)

        // Genuine .queued retry with stored pendingBroadcastKind MUST still execute and replay identical ciphertext.
        await counter.setMode("ok")
        await session.retry(staleQueued)
        let ciphertextsAfterCommit = await counter.recordedCiphertexts()
        XCTAssertEqual(ciphertextsAfterCommit.count, 2)
        XCTAssertEqual(ciphertextsAfterCommit[0], ciphertextsAfterCommit[1])
        XCTAssertEqual(try h.aliceStore.message(h.groupID, id: staleQueued.id)?.delivery, .accepted)

        let senderKeyBefore = try h.aliceVault.readTransaction {
            let ids = try h.aliceVault.ids("sender-key").sorted()
            return try ids.map { ($0, try h.aliceVault.get("sender-key", $0)) }
        }
        let metaBefore = try h.aliceVault.readTransaction {
            try h.aliceVault.get(GroupsV2SenderKeys.messageCountKind, h.groupID.uuidString.lowercased())
        }
        let postsBefore = await counter.postCount()

        // Calling retry with a stale .queued snapshot after .accepted is committed must be a strict no-op.
        await counter.setMode("conflict409")
        await session.retry(staleQueued)

        let postsAfter = await counter.postCount()
        let senderKeyAfter = try h.aliceVault.readTransaction {
            let ids = try h.aliceVault.ids("sender-key").sorted()
            return try ids.map { ($0, try h.aliceVault.get("sender-key", $0)) }
        }
        let metaAfter = try h.aliceVault.readTransaction {
            try h.aliceVault.get(GroupsV2SenderKeys.messageCountKind, h.groupID.uuidString.lowercased())
        }

        XCTAssertEqual(postsAfter, postsBefore, "Stale retry after .accepted must perform 0 HTTP POSTs")
        XCTAssertEqual(metaAfter, metaBefore, "Stale retry after .accepted must consume 0 Sender Key ratchet steps")
        XCTAssertEqual(senderKeyAfter.count, senderKeyBefore.count)
        for (before, after) in zip(senderKeyBefore, senderKeyAfter) {
            XCTAssertEqual(before.0, after.0)
            XCTAssertEqual(before.1, after.1, "Sender Key record bytes must stay untouched on stale retry")
        }
        XCTAssertEqual(try h.aliceStore.message(h.groupID, id: staleQueued.id)?.delivery, .accepted)
    }

    func testHandleV2SendFailure409NeverDowngradesAcceptedToFailed() async throws {
        let h = try makeHarness(tag: "failure-guard")
        defer { teardown(h) }
        let counter = Rc6I18Counter()
        let transport = try makeTransport(harness: h, counter: counter)
        let session = try GroupsSession(
            account: h.aliceID,
            api: GroupsAPI(transport: transport, device: h.aliceCore.device),
            store: h.aliceStore,
            crypto: GroupsCrypto(vault: h.aliceVault, core: h.aliceCore, store: h.aliceStore),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { session.close() }
        try session.put(h.snapshot)

        let msgID = UUID()
        let accepted = GroupMessage(
            id: msgID, groupID: h.groupID, epoch: 1, membershipRevision: 1, sender: h.aliceID,
            text: "Already accepted", createdAt: h.nowMs, delivery: .accepted, broadcastSeq: 4)
        let staleQueued = GroupMessage(
            id: msgID, groupID: h.groupID, epoch: 1, membershipRevision: 1, sender: h.aliceID,
            text: "Already accepted", createdAt: h.nowMs, delivery: .queued)
        try h.aliceStore.saveMessage(accepted)

        let handled409 = try await session.handleV2SendFailure(
            ServiceFailure(status: 409, code: "group_request_conflict"), value: staleQueued, roster: h.snapshot)
        XCTAssertTrue(handled409)
        XCTAssertEqual(try h.aliceStore.message(h.groupID, id: msgID)?.delivery, .accepted)

        let handledOther = try await session.handleV2SendFailure(
            ServiceFailure(status: 400, code: "chat_features_unavailable"), value: staleQueued, roster: h.snapshot)
        XCTAssertFalse(handledOther)
        XCTAssertEqual(try h.aliceStore.message(h.groupID, id: msgID)?.delivery, .accepted)

        let receivedID = UUID()
        let received = GroupMessage(
            id: receivedID, groupID: h.groupID, epoch: 1, membershipRevision: 1, sender: h.bobID,
            text: "Incoming message", createdAt: h.nowMs + 1, delivery: .received, broadcastSeq: 5)
        let staleIncoming = GroupMessage(
            id: receivedID, groupID: h.groupID, epoch: 1, membershipRevision: 1, sender: h.bobID,
            text: "Incoming message", createdAt: h.nowMs + 1, delivery: .queued)
        try h.aliceStore.saveMessage(received)
        _ = try await session.handleV2SendFailure(
            ServiceFailure(status: 409, code: "group_epoch_changed"), value: staleIncoming, roster: h.snapshot)
        XCTAssertEqual(try h.aliceStore.message(h.groupID, id: receivedID)?.delivery, .received)
    }

    func testGroupsStoreSaveInTransactionMergesCompactOverFullOnlyAtSameEpoch() throws {
        let h = try makeHarness(tag: "compact-merge")
        defer { teardown(h) }
        let inviteeID = UUID()
        let requesterID = UUID()
        let expires = makeISO8601(h.nowMs + 86_400_000)

        let invitations = [
            GroupPendingInvitation(
                id: UUID(), user_id: inviteeID, invited_by: h.aliceID, expires_at: expires, state: "pending")
        ]
        let joinRequests = [
            GroupJoinRequest(
                id: UUID(), user_id: requesterID, created_at_ms: h.nowMs, expires_at: expires,
                state: "pending", display_name: "Charlie", username: "charlie")
        ]
        let full = GroupSnapshot(
            id: h.groupID, title: "Launch Crew", epoch: 2, state: "active",
            members: h.snapshot.members, invitations: invitations, protocol_version: 2,
            member_count: 2, max_members: 250, my_role: .owner, join_requests: joinRequests)
        _ = try h.aliceVault.transaction {
            try h.aliceStore.saveInTransaction(full)
        }

        let compactSameEpoch = GroupSnapshot(
            id: h.groupID, title: "Launch Crew", epoch: 2, state: "active",
            members: [], invitations: [], protocol_version: 2,
            member_count: 2, max_members: 250, my_role: .owner, join_requests: nil)
        XCTAssertTrue(compactSameEpoch.isCompactSummary)

        let merged = try h.aliceVault.transaction {
            try h.aliceStore.saveInTransaction(compactSameEpoch)
        }
        XCTAssertFalse(merged.isCompactSummary)
        XCTAssertEqual(merged.members, full.members)
        XCTAssertEqual(merged.invitations, invitations)
        XCTAssertEqual(merged.join_requests, joinRequests)

        let reloadedSame = try XCTUnwrap(try h.aliceStore.snapshots().first { $0.id == h.groupID })
        XCTAssertFalse(reloadedSame.isCompactSummary)
        XCTAssertEqual(reloadedSame.members, full.members)
        XCTAssertEqual(reloadedSame.invitations, invitations)
        XCTAssertEqual(reloadedSame.join_requests, joinRequests)

        let transport = try makeTransport(harness: h, counter: Rc6I18Counter())
        let session = try GroupsSession(
            account: h.aliceID,
            api: GroupsAPI(transport: transport, device: h.aliceCore.device),
            store: h.aliceStore,
            crypto: GroupsCrypto(vault: h.aliceVault, core: h.aliceCore, store: h.aliceStore),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { session.close() }
        try session.put(compactSameEpoch)
        let inMemory = try XCTUnwrap(session.snapshot(h.groupID))
        XCTAssertFalse(inMemory.isCompactSummary)
        XCTAssertEqual(inMemory.members, full.members)
        XCTAssertEqual(inMemory.invitations, invitations)
        XCTAssertEqual(inMemory.join_requests, joinRequests)

        // Mismatched epoch (epoch 3 > 2) must NOT merge stale epoch 2 roster/invitations/join requests.
        let compactNextEpoch = GroupSnapshot(
            id: h.groupID, title: "Launch Crew", epoch: 3, state: "active",
            members: [], invitations: [], protocol_version: 2,
            member_count: 3, max_members: 250, my_role: .owner, join_requests: nil)
        let savedNext = try h.aliceVault.transaction {
            try h.aliceStore.saveInTransaction(compactNextEpoch)
        }
        XCTAssertTrue(savedNext.isCompactSummary)
        XCTAssertTrue(savedNext.members.isEmpty)
        XCTAssertTrue(savedNext.invitations.isEmpty)
        XCTAssertNil(savedNext.join_requests)
    }
}
