import Foundation
import LibSignalClient
import VipiCore
import XCTest
import os
@testable import Vipi

@MainActor final class I5aMainThreadUnblockTests: XCTestCase {
    private actor AsyncGate {
        private var opened = false
        private var waiters: [CheckedContinuation<Void, Never>] = []
        private var arrivedCount = 0
        private var arrivalWaiters: [CheckedContinuation<Void, Never>] = []

        func arriveAndWait() async {
            arrivedCount += 1
            let watchers = arrivalWaiters
            arrivalWaiters.removeAll()
            for watcher in watchers { watcher.resume() }
            guard !opened else { return }
            await withCheckedContinuation { continuation in
                waiters.append(continuation)
            }
        }

        func waitUntilArrived() async {
            if arrivedCount > 0 { return }
            await withCheckedContinuation { continuation in
                arrivalWaiters.append(continuation)
            }
        }

        func open() {
            opened = true
            arrivedCount += 1
            let watchers = arrivalWaiters
            arrivalWaiters.removeAll()
            for watcher in watchers { watcher.resume() }
            let pending = waiters
            waiters.removeAll()
            for waiter in pending { waiter.resume() }
        }
    }

    private final class StubTransport: ChatTransport, @unchecked Sendable {
        typealias Handler =
            @Sendable (String, String, Data?, DeviceCredential?, [String: String]) async throws -> Data
        private let handler: Handler

        init(handler: @escaping Handler) {
            self.handler = handler
        }

        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            let raw = try await handler(method, path, body, device, query)
            return try JSONDecoder().decode(type, from: raw)
        }
    }

    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "vipi-i5a-\(label)-\(UUID().uuidString.lowercased())")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func makeVaultAndCore(label: String, root: URL) throws -> (UUID, MessageVault, MessagingCore) {
        let account = UUID()
        let dir = root.appendingPathComponent("\(label)-\(account.uuidString.lowercased())")
        let vault = try MessageVault(account: account, directory: dir)
        addTeardownBlock {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let core = try MessagingCore(vault: vault)
        return (account, vault, core)
    }

    private func holdVaultLock(_ vault: MessageVault, durationMs: Int, started: AsyncGate) -> Task<Void, Never> {
        Task.detached(priority: .userInitiated) {
            try? vault.transaction {
                Task { await started.open() }
                Thread.sleep(forTimeInterval: Double(durationMs) / 1000.0)
            }
        }
    }

    private func seedApprovedTwoMemberGroup(
        vault: MessageVault, membership: GroupsMembership, group: GroupSnapshot, ownerID: UUID, memberID: UUID
    ) throws {
        let v2Roster = GroupsV2Roster(
            groupID: group.id.uuidString.lowercased(), epoch: group.epoch, revision: 2,
            members: [
                GroupsV2Member(userID: ownerID.uuidString.lowercased(), role: .owner),
                GroupsV2Member(userID: memberID.uuidString.lowercased(), role: .member)
            ])
        let hash = GroupsV2RosterHash.compute(roster: v2Roster)
        let seedPacket = BootstrapRosterPacket(
            groupID: group.id.uuidString.lowercased(), epoch: group.epoch, revision: 2, keyGeneration: 1,
            maxMembers: group.max_members ?? 250, rosterHash: hash, members: v2Roster.members)
        try vault.transaction {
            _ = try membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: ownerID, serverGroup: group)
        }
    }

    private func runMainActorProbe(while running: @escaping () async -> Void) async -> (ticks: Int, elapsedMs: Int) {
        var ticks = 0
        let stop = OSAllocatedUnfairLock(initialState: false)
        let started = ContinuousClock.now
        let probeTask = Task { @MainActor in
            while !stop.withLock({ $0 }) {
                ticks += 1
                try? await Task.sleep(for: .milliseconds(15))
            }
        }
        await Task.yield()
        await running()
        let elapsed = started.duration(to: .now)
        stop.withLock { $0 = true }
        await probeTask.value
        let elapsedMs = Int(elapsed.components.seconds * 1_000 + elapsed.components.attoseconds / 1_000_000_000_000_000)
        return (ticks, elapsedMs)
    }

    nonisolated private static func isMainThreadNow() -> Bool {
        Thread.isMainThread
    }

    nonisolated private static func makeISO8601(_ ms: Int64) -> String {
        let fmt = ISO8601DateFormatter()
        fmt.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return fmt.string(from: Date(timeIntervalSince1970: Double(ms) / 1000.0))
    }

    // MARK: - 1. SignalKeys.publication(count: 50) + ChatSession.synchronize() + routedOutgoing()

    func testSynchronizeAndKeyPublication50RunOffMainActorWhileVaultLocked() async throws {
        let root = try makeTempDir("sync-keys50")
        let (account, vault, core) = try makeVaultAndCore(label: "alice", root: root)
        let (peerID, _, peerCore) = try makeVaultAndCore(label: "bob", root: root)

        let uploadedOneTimeCount = OSAllocatedUnfairLock(initialState: 0)
        let api = StubTransport { method, path, body, _, _ in
            if method == "GET", path == "/v1/messages/pending" {
                return Data(#"{"messages":[],"next_cursor":null}"#.utf8)
            }
            if method == "GET", path == "/v1/keys" {
                return Data(#"{"revision":0,"remaining":0,"has_last_resort_kem":false}"#.utf8)
            }
            if method == "PUT", path == "/v1/keys", let body {
                let pub = try JSONDecoder().decode(KeyPublication.self, from: body)
                uploadedOneTimeCount.withLock { $0 = pub.one_time.count }
                return Data(#"{"revision":1,"remaining":\#(pub.one_time.count)}"#.utf8)
            }
            if method == "PUT", path == "/v1/devices/chat-features" {
                return Data(#"{"version":1,"device_id":null}"#.utf8)
            }
            return Data("{}".utf8)
        }
        let session = ChatSession(
            qualificationAPI: api,
            userID: account.uuidString.lowercased(),
            ready: true,
            profile: ChatProfile(id: account, username: "alice_i5a", display_name: "Alice"),
            vault: vault
        )
        session.core = core
        session.history = try ConversationHistory(vault: vault)
        defer { try? session.close() }

        let lockStarted = AsyncGate()
        let lockTask = holdVaultLock(vault, durationMs: 450, started: lockStarted)
        await lockStarted.waitUntilArrived()

        let probe = await runMainActorProbe {
            await session.synchronize()
        }
        await lockTask.value

        XCTAssertGreaterThanOrEqual(
            probe.ticks, 10,
            "MainActor must tick freely while synchronize() waits on vault lock (ticks=\(probe.ticks), elapsedMs=\(probe.elapsedMs))"
        )
        XCTAssertEqual(uploadedOneTimeCount.withLock { $0 }, SignalKeys.defaultReplenishmentBatch)

        // Verify routedOutgoing() returns the exact encrypted envelope & route via read-only tx
        let now = ServerClock.shared.effectiveServerNowMs()
        let bobPub = try peerCore.keys.publication(now: now, count: 2)
        let reqID = UUID()
        _ = try core.keys.establish(
            peer: peerID, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: peerID, device_id: peerCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))
        let msgID = UUID()
        let queued = try core.queue(
            id: msgID, peer: peerID, text: "Retry without saveDraft", createdAt: now, now: now)
        let retried = try XCTUnwrap(try core.routedOutgoing(id: msgID))
        XCTAssertEqual(retried.envelope.id, queued.envelope.id)
        XCTAssertEqual(retried.envelope.ciphertext, queued.envelope.ciphertext)
        XCTAssertEqual(retried.recipientDevice, queued.recipientDevice)
        XCTAssertNil(try core.journal.draft(msgID), "Draft must stay removed after routedOutgoing retry read")
    }

    // MARK: - 2. GroupsV2 receiveIncomingSKDMAsync + replayQuarantinedAsync off @MainActor

    func testGroupsV2ReceiveIncomingSKDMAndReplayQuarantinedRunOffMainActor() async throws {
        let root = try makeTempDir("gv2-offmain")
        let (aliceID, aliceVault, aliceCore) = try makeVaultAndCore(label: "alice", root: root)
        let (bobID, bobVault, bobCore) = try makeVaultAndCore(label: "bob", root: root)
        let now = ServerClock.shared.effectiveServerNowMs()

        let aliceStore = GroupsStore(vault: aliceVault)
        let aliceMembership = GroupsMembership(vault: aliceVault)
        let bobStore = GroupsStore(vault: bobVault)
        let bobMembership = GroupsMembership(vault: bobVault)
        let bobSenderKeys = GroupsV2SenderKeys(vault: bobVault, core: bobCore)

        // Establish pairwise Signal session Alice -> Bob
        let bobPub = try bobCore.keys.publication(now: now, count: 2)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bobID, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bobID, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))

        let groupID = UUID()
        let group = GroupSnapshot(
            id: groupID, title: "I5a Room", epoch: 2, state: "active",
            members: [
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "alice_v2", role: .owner,
                    joined_epoch: 1, device_id: aliceCore.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: bobID, display_name: "Bob", username: "bob_v2", role: .member,
                    joined_epoch: 1, device_id: bobCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        try seedApprovedTwoMemberGroup(
            vault: aliceVault, membership: aliceMembership, group: group, ownerID: aliceID, memberID: bobID)
        try seedApprovedTwoMemberGroup(
            vault: bobVault, membership: bobMembership, group: group, ownerID: aliceID, memberID: bobID)

        let aliceDeviceID = aliceCore.device.id
        let bobDeviceID = bobCore.device.id
        let capturedSKDMs = OSAllocatedUnfairLock(initialState: [GroupV2SealedSKDMEnvelope]())
        let capturedBroadcastBodies = OSAllocatedUnfairLock(initialState: [Data]())
        let relay = StubTransport { method, path, body, _, _ in
            if method == "POST", path.hasSuffix("/skdm"), let body {
                struct BatchReq: Decodable { let envelopes: [GroupV2SealedSKDMEnvelope] }
                let req = try JSONDecoder().decode(BatchReq.self, from: body)
                capturedSKDMs.withLock { $0.append(contentsOf: req.envelopes) }
                let delivered = req.envelopes.map { $0.recipient_id.uuidString.lowercased() }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "epoch": 2,
                    "delivered": delivered, "skipped_blocked": [], "skipped_stale_device": []
                ])
            }
            if method == "POST", path.hasSuffix("/broadcast"), let body {
                let dict = (try JSONSerialization.jsonObject(with: body) as? [String: Any]) ?? [:]
                let seq = capturedBroadcastBodies.withLock { list -> Int in
                    list.append(body)
                    return list.count
                }
                let mid = (dict["message_id"] as? String) ?? UUID().uuidString.lowercased()
                let createdISO = (dict["created_at"] as? String) ?? Self.makeISO8601(now)
                let expiresISO = Self.makeISO8601(now + 86_400_000)
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "seq": seq,
                    "message_id": mid, "epoch": 2, "kind": "message",
                    "created_at": createdISO, "expires_at": expiresISO, "admitted": true
                ])
            }
            if method == "GET", path.hasSuffix("/broadcast") {
                let rawBodies = capturedBroadcastBodies.withLock { $0 }
                let items: [[String: Any]] = rawBodies.enumerated().map { idx, rawBody in
                    let dict = (try? JSONSerialization.jsonObject(with: rawBody) as? [String: Any]) ?? [:]
                    return [
                        "seq": idx + 1,
                        "message_id": (dict["message_id"] as? String) ?? UUID().uuidString.lowercased(),
                        "sender_id": aliceID.uuidString.lowercased(),
                        "sender_device_id": aliceDeviceID.uuidString.lowercased(),
                        "epoch": 2,
                        "kind": (dict["kind"] as? String) ?? "message",
                        "cipher_type": (dict["cipher_type"] as? Int) ?? GroupsV2SenderKeys.senderKeyCipherType,
                        "ciphertext": (dict["ciphertext"] as? String) ?? "",
                        "attachment_ids": [],
                        "silent": (dict["silent"] as? Bool) ?? false,
                        "created_at": (dict["created_at"] as? String) ?? Self.makeISO8601(now),
                        "expires_at": Self.makeISO8601(now + 86_400_000)
                    ] as [String: Any]
                }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(),
                    "latest_seq": items.count,
                    "joined_seq": 0,
                    "last_acked_seq": 0,
                    "has_more": false,
                    "messages": items
                ])
            }
            if method == "POST", path.hasSuffix("/broadcast/ack") {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "last_acked_seq": 1, "latest_seq": 1
                ])
            }
            if method == "POST", path.hasSuffix("/skdm-request") {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(),
                    "requester_id": bobID.uuidString.lowercased(),
                    "requester_device_id": bobDeviceID.uuidString.lowercased(),
                    "notified": [aliceID.uuidString.lowercased()],
                    "skipped": []
                ])
            }
            return Data("{}".utf8)
        }

        let aliceCoord = GroupsV2Coordinator(
            account: aliceID, api: GroupsAPI(transport: relay, device: aliceCore.device),
            store: aliceStore, membership: aliceMembership, core: aliceCore)
        let committedOnMain = OSAllocatedUnfairLock(initialState: [Bool]())
        let bobCoord = GroupsV2Coordinator(
            account: bobID, api: GroupsAPI(transport: relay, device: bobCore.device),
            store: bobStore, membership: bobMembership, core: bobCore,
            onCommitted: { _ in committedOnMain.withLock { $0.append(Self.isMainThreadNow()) } })
        defer {
            aliceCoord.close()
            bobCoord.close()
        }

        let msgID = UUID()
        let msg = GroupMessage(
            id: msgID, groupID: groupID, epoch: 2, membershipRevision: 2,
            sender: aliceID, text: "Quarantined hello", createdAt: now, delivery: .queued)
        _ = try await aliceCoord.sendBroadcastMessage(msg, roster: group)
        let env = try XCTUnwrap(capturedSKDMs.withLock { $0.first })

        // Quarantine broadcast before Bob processes Alice's SKDM.
        let syncResult = try await bobCoord.syncBroadcasts(for: group)
        XCTAssertEqual(syncResult.quarantinedCount, 1)

        let skdm = GroupIncoming(
            id: env.id, sender_id: aliceID, sender_device_id: aliceCore.device.id,
            recipient_device_id: bobCore.device.id, created_at: Self.makeISO8601(now),
            cipher_type: env.cipher_type, ciphertext: env.ciphertext,
            group_id: groupID, group_epoch: 2, group_message_id: env.id, group_kind: "skdm")

        let lockStarted = AsyncGate()
        let lockTask = holdVaultLock(bobVault, durationMs: 450, started: lockStarted)
        await lockStarted.waitUntilArrived()
        var skdmRecovered: [GroupMessage] = []
        var skdmError: Error?
        let skdmProbe = await runMainActorProbe {
            do {
                skdmRecovered = try await bobCoord.receiveIncomingSKDMAsync(skdm, group: group)
            } catch {
                skdmError = error
            }
        }
        await lockTask.value
        XCTAssertNil(skdmError)
        XCTAssertGreaterThanOrEqual(
            skdmProbe.ticks, 10,
            "MainActor must tick freely during SKDM (ticks=\(skdmProbe.ticks), elapsedMs=\(skdmProbe.elapsedMs))")
        XCTAssertEqual(skdmRecovered.first?.id, msgID)
        XCTAssertEqual(committedOnMain.withLock { $0 }, [true], "onCommitted must run back on MainActor")

        // Send a second real broadcast, quarantine it directly on Bob, and prove replayQuarantinedAsync
        // runs off @MainActor and decrypts the real ciphertext once the vault lock releases.
        let msg2ID = UUID()
        let msg2 = GroupMessage(
            id: msg2ID, groupID: groupID, epoch: 2, membershipRevision: 2,
            sender: aliceID, text: "Replay hello", createdAt: now + 100, delivery: .queued)
        _ = try await aliceCoord.sendBroadcastMessage(msg2, roster: group)
        let secondBody = try XCTUnwrap(capturedBroadcastBodies.withLock { $0.last })
        let secondDict = (try JSONSerialization.jsonObject(with: secondBody) as? [String: Any]) ?? [:]
        let ct2 = try XCTUnwrap(Data(base64Encoded: (secondDict["ciphertext"] as? String) ?? ""))
        let quarantined = GroupV2QuarantinedBroadcast(
            group_id: groupID, seq: 2, message_id: msg2ID, sender_id: aliceID,
            sender_device_id: aliceCore.device.id, epoch: 2, kind: "message",
            cipher_type: (secondDict["cipher_type"] as? Int) ?? GroupsV2SenderKeys.senderKeyCipherType,
            ciphertext: ct2, attachment_ids: [], silent: false,
            created_at: Self.makeISO8601(now + 100), expires_at: Self.makeISO8601(now + 86_400_000),
            quarantined_at_ms: now + 100)
        try bobSenderKeys.quarantineBroadcast(quarantined)
        let replayStarted = AsyncGate()
        let replayLock = holdVaultLock(bobVault, durationMs: 450, started: replayStarted)
        await replayStarted.waitUntilArrived()
        var replayed: [GroupMessage] = []
        let replayProbe = await runMainActorProbe {
            replayed = (try? await bobCoord.replayQuarantinedAsync(group: group, senderID: aliceID)) ?? []
        }
        await replayLock.value
        XCTAssertGreaterThanOrEqual(
            replayProbe.ticks, 10,
            "MainActor must tick freely during replay (ticks=\(replayProbe.ticks), elapsedMs=\(replayProbe.elapsedMs))")
        XCTAssertEqual(replayed.first?.id, msg2ID)
        XCTAssertEqual(replayed.first?.text, "Replay hello")
    }

    // MARK: - 3. DraftPersistenceDebouncer

    func testDraftPersistenceDebouncerCollapsesFlushesAndPreventsResurrection() async throws {
        let writes = OSAllocatedUnfairLock(initialState: [(text: String, onMain: Bool)]())
        let debouncer = DraftPersistenceDebouncer(
            delay: .milliseconds(80),
            writeOffMain: { value in
                writes.withLock { $0.append((value, Self.isMainThreadNow())) }
            })

        for i in 1...20 {
            debouncer.schedule("k\(i)")
        }
        try await Task.sleep(for: .milliseconds(220))
        let burst = writes.withLock { $0 }
        XCTAssertEqual(burst.count, 1, "20 rapid keystrokes must collapse into 1 write")
        XCTAssertEqual(burst.first?.text, "k20")
        XCTAssertEqual(burst.first?.onMain, false, "Draft write must run off MainActor")

        debouncer.schedule("pending-flush")
        await debouncer.flush()
        let afterFlush = writes.withLock { $0 }
        XCTAssertEqual(afterFlush.count, 2)
        XCTAssertEqual(afterFlush.last?.text, "pending-flush")
        XCTAssertEqual(afterFlush.last?.onMain, false)

        // Cancel after send prevents stale draft resurrection.
        debouncer.schedule("stale-after-send")
        debouncer.cancelAndClear()
        try await Task.sleep(for: .milliseconds(180))
        XCTAssertEqual(writes.withLock { $0.count }, 2, "cancelAndClear must prevent stale draft write")

        // persistCleared writes empty string off MainActor to erase any earlier saved prefix.
        debouncer.schedule("old-prefix")
        debouncer.persistCleared()
        await debouncer.flush()
        let afterClear = writes.withLock { $0 }
        XCTAssertEqual(afterClear.count, 3)
        XCTAssertEqual(afterClear.last?.text, "")
        XCTAssertEqual(afterClear.last?.onMain, false)
    }

    // MARK: - 4. groups.send instant return & composerDisabled ignores global groups.busy

    func testGroupSendReturnsImmediatelyWhileTransportBlockedAndComposerIgnoresGlobalBusy() async throws {
        let root = try makeTempDir("group-send-gate")
        let (aliceID, aliceVault, aliceCore) = try makeVaultAndCore(label: "alice", root: root)
        let (bobID, _, bobCore) = try makeVaultAndCore(label: "bob", root: root)
        let now = ServerClock.shared.effectiveServerNowMs()
        let groupID = UUID()
        let roster = GroupSnapshot(
            id: groupID, title: "Instant Send Room", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "alice_g", role: .owner,
                    joined_epoch: 1, device_id: aliceCore.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: bobID, display_name: "Bob", username: "bob_g", role: .member,
                    joined_epoch: 1, device_id: bobCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)

        let sendGate = AsyncGate()
        let listGate = AsyncGate()
        let relay = StubTransport { method, path, body, _, _ in
            if method == "GET", path == "/v1/groups" {
                await listGate.arriveAndWait()
                let encodedRoster = try JSONEncoder().encode(roster)
                let rosterObj = try JSONSerialization.jsonObject(with: encodedRoster)
                return try JSONSerialization.data(withJSONObject: [
                    "groups": [rosterObj], "invitations": []
                ])
            }
            if method == "POST", path.hasSuffix("/broadcast"), let body {
                await sendGate.arriveAndWait()
                let dict = (try JSONSerialization.jsonObject(with: body) as? [String: Any]) ?? [:]
                let mid = (dict["message_id"] as? String) ?? UUID().uuidString.lowercased()
                let createdISO = (dict["created_at"] as? String) ?? Self.makeISO8601(now)
                let expiresISO = Self.makeISO8601(now + 86_400_000)
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "seq": 1,
                    "message_id": mid, "epoch": 1, "kind": "message",
                    "created_at": createdISO, "expires_at": expiresISO, "admitted": true
                ])
            }
            if method == "POST", path.hasSuffix("/skdm") {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "epoch": 1,
                    "delivered": [], "skipped_blocked": [], "skipped_stale_device": []
                ])
            }
            if method == "POST", path.hasSuffix("/keys/claim") {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "bundles": [], "skipped": []
                ])
            }
            return Data("{}".utf8)
        }
        let store = GroupsStore(vault: aliceVault)
        let session = try GroupsSession(
            account: aliceID, api: GroupsAPI(transport: relay, device: aliceCore.device),
            store: store, crypto: GroupsCrypto(vault: aliceVault, core: aliceCore, store: store),
            preparePeer: { _ in }, identityReview: { _ in false })
        defer { session.close() }
        try seedApprovedTwoMemberGroup(
            vault: aliceVault, membership: session.membership, group: roster, ownerID: aliceID, memberID: bobID)
        try session.put(roster)
        try store.updatePreferences(groupID) { $0.draft = "Hello gate" }

        // Start a blocked refresh so groups.busy == true globally.
        let refreshTask = Task { @MainActor in await session.refresh() }
        await listGate.waitUntilArrived()
        XCTAssertTrue(session.busy)
        XCTAssertFalse(
            GroupConversationView.isComposerDisabled(isGroupUnbootstrapped: session.isUnbootstrapped(groupID)),
            "Global groups.busy must NOT disable composer on a bootstrapped group")
        XCTAssertTrue(GroupConversationView.isComposerDisabled(isGroupUnbootstrapped: true))

        let msgID = UUID()
        let start = ContinuousClock.now
        let queued = await session.send(roster, text: "Hello gate", messageID: msgID)
        let elapsed = ContinuousClock.now - start
        XCTAssertTrue(queued)
        XCTAssertLessThan(elapsed, .milliseconds(800), "groups.send must return immediately while POST is blocked")
        XCTAssertEqual(try store.message(groupID, id: msgID)?.delivery, .queued)
        XCTAssertEqual(try store.preferences(groupID).draft, "")

        await sendGate.open()
        await listGate.open()
        await refreshTask.value
        await session.waitForPendingSends()
        XCTAssertEqual(try store.message(groupID, id: msgID)?.delivery, .accepted)
        _ = now
    }

    // MARK: - 5. isUnbootstrapped cache zero DB reads + lifecycle updates

    func testIsUnbootstrappedCacheReadsZeroVaultTransactionsAndUpdatesAcrossLifecycle() async throws {
        let root = try makeTempDir("unboot-cache")
        let (aliceID, aliceVault, aliceCore) = try makeVaultAndCore(label: "alice", root: root)
        let groupID = UUID()
        let group = GroupSnapshot(
            id: groupID, title: "Bootstrap Cache Room", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "alice_b", role: .owner,
                    joined_epoch: 1, device_id: aliceCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 1, max_members: 250)
        let store = GroupsStore(vault: aliceVault)
        try store.save(group)
        try store.saveActiveIDs([groupID])
        let relay = StubTransport { method, path, _, _, _ in
            if method == "POST", path.hasSuffix("/recover-leave") {
                return Data("{}".utf8)
            }
            return Data(#"{"groups":[],"invitations":[]}"#.utf8)
        }
        let session = try GroupsSession(
            account: aliceID, api: GroupsAPI(transport: relay, device: aliceCore.device),
            store: store, crypto: GroupsCrypto(vault: aliceVault, core: aliceCore, store: store),
            preparePeer: { _ in }, identityReview: { _ in false })
        defer { session.close() }

        let lockStarted = AsyncGate()
        let lockTask = holdVaultLock(aliceVault, durationMs: 450, started: lockStarted)
        await lockStarted.waitUntilArrived()
        let start = ContinuousClock.now
        let unboot = session.isUnbootstrapped(groupID)
        let elapsed = ContinuousClock.now - start
        await lockTask.value
        XCTAssertTrue(unboot)
        XCTAssertLessThan(elapsed, .milliseconds(50), "isUnbootstrapped must hit cache without touching SQLite")

        // Bootstrap flips cache to false.
        try session.membership.createdLocally(group, expectedID: groupID)
        try session.reloadSavedGroups()
        XCTAssertFalse(session.isUnbootstrapped(groupID))

        // Reset authorization (kick/rejoin) flips cache back to true.
        try aliceVault.transaction {
            try GroupsMembership.resetAuthorizationForRejoinInTransaction(
                vault: aliceVault, core: aliceCore, groupID: groupID)
        }
        try session.reloadSavedGroups()
        XCTAssertTrue(session.isUnbootstrapped(groupID))

        // Leave removes active group -> isUnbootstrapped returns false.
        let left = await session.recoverLeave(group)
        XCTAssertTrue(left)
        XCTAssertFalse(session.isUnbootstrapped(groupID))
    }

    // MARK: - 6. Bounded SQLITE_BUSY retry cap

    func testFriendConversationScrollingBusyRetryStopsAtBoundedCap() {
        var delays: [Int] = []
        for attempt in 0..<20 {
            if let delay = DirectTimelineGeometryBox.nextBusyRetryDelayMs(attempt: attempt) {
                delays.append(delay)
            } else {
                break
            }
        }
        XCTAssertEqual(delays.count, DirectTimelineGeometryBox.maxBusyRetries)
        XCTAssertEqual(DirectTimelineGeometryBox.maxBusyRetries, 5)
        XCTAssertNil(DirectTimelineGeometryBox.nextBusyRetryDelayMs(attempt: 5))
        XCTAssertNil(DirectTimelineGeometryBox.nextBusyRetryDelayMs(attempt: 100))
        XCTAssertLessThan(delays.reduce(0, +), 2_000)
    }

    // MARK: - 7. MessageLanguage & ConversationImmersion cache writes off @MainActor

    func testMessageLanguageAndImmersionCacheWriteRunOffMainActor() async throws {
        let root = try makeTempDir("immersion-offmain")
        let (_, vault, _) = try makeVaultAndCore(label: "imm", root: root)
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            nativeTranslation: { text, _ in "ES:\(text)" })
        immersion.attachCache(vault)
        defer { immersion.close() }
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)

        let detector = MessageLanguage()
        let detected = try await detector.identify("Hola amigo, como estas hoy por la tarde?")
        XCTAssertNotNil(detected)
        let groups = await immersion.classifiedGroups(
            in: "Good morning friend. Hola amigo como estas!", forcedInput: nil)
        XCTAssertFalse(groups.isEmpty)

        let lockStarted = AsyncGate()
        let lockTask = holdVaultLock(vault, durationMs: 450, started: lockStarted)
        await lockStarted.waitUntilArrived()

        let identity = immersion.identity(messageID: "m-cache-1", text: "Hello world")
        let value = FullMessageTranslation(
            original: "Hello world", practiceText: "Hola mundo", meaningText: "Hello world",
            inputLanguage: "en", practiceLanguage: "es", meaningLanguage: "en")
        let saveStart = ContinuousClock.now
        immersion.saveTranslation(value, identity: identity)
        let saveElapsed = ContinuousClock.now - saveStart
        XCTAssertLessThan(saveElapsed, .milliseconds(50), "saveTranslation must dispatch off MainActor")

        let preview = LiveComposerPreview(
            originalText: "Coffee", displayText: "Café",
            spokenSpans: [.init(text: "Café", language: "es")], spokenLanguage: "es",
            pauseBetweenSpans: false, isReverseMeaningCheck: false,
            translation: FullMessageTranslation(
                original: "Coffee", practiceText: "Café", meaningText: "Coffee",
                inputLanguage: "en", practiceLanguage: "es", meaningLanguage: "en"),
            shallowSeed: nil, pair: .init(source: "en", target: "es"), mode: .fullMessages)
        let seedStart = ContinuousClock.now
        immersion.seedOutgoingTranslation(preview, messageID: "seed-offmain-1")
        let seedElapsed = ContinuousClock.now - seedStart
        XCTAssertLessThan(seedElapsed, .milliseconds(50), "seedOutgoingTranslation must not block MainActor")

        await lockTask.value
        // Allow off-MainActor cacheWriter task to drain and verify durable persistence.
        for _ in 0..<20 {
            if immersion.savedTranslation(identity) != nil { break }
            try await Task.sleep(for: .milliseconds(25))
        }
        XCTAssertEqual(immersion.savedTranslation(identity)?.practiceText, "Hola mundo")
    }

    // MARK: - 8. close() cancels late off-MainActor vault work safely

    func testClosePreventsLateOffMainActorVaultWorkFromCrashingOrWriting() async throws {
        let root = try makeTempDir("close-safety")
        let (account, vault, core) = try makeVaultAndCore(label: "close", root: root)
        let peer = UUID()
        let api = StubTransport { _, _, _, _, _ in Data("{}".utf8) }
        let session = ChatSession(
            qualificationAPI: api,
            userID: account.uuidString.lowercased(),
            ready: true,
            profile: ChatProfile(id: account, username: "close_u", display_name: "Close"),
            vault: vault)
        session.core = core
        session.history = try ConversationHistory(vault: vault)

        let lockStarted = AsyncGate()
        let lockTask = holdVaultLock(vault, durationMs: 250, started: lockStarted)
        await lockStarted.waitUntilArrived()

        let pendingWrite = Task { @MainActor in
            try await session.saveComposeOffMainActor("late-write-must-drop", peer: peer)
        }
        try? await Task.sleep(for: .milliseconds(30))
        try session.close()

        var didCancel = false
        do {
            try await pendingWrite.value
        } catch is CancellationError {
            didCancel = true
        }
        await lockTask.value
        XCTAssertTrue(didCancel, "Queued saveComposeOffMainActor must throw CancellationError after close()")

        let reopen = try MessageVault(
            account: account,
            directory: root.appendingPathComponent("close-\(account.uuidString.lowercased())"))
        defer { try? reopen.close() }
        let draft = try ConversationHistory(vault: reopen).composeDraft(peer)
        XCTAssertEqual(draft, "", "Closed vault must never receive late compose write")
    }
}
