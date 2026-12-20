import Foundation
import LibSignalClient
import SQLite3
import VipiCore
import XCTest
import os
@testable import Vipi

@MainActor final class I5aRound2RegressionTests: XCTestCase {
    private actor AsyncGate {
        private var opened = false
        private var waiters: [(id: UUID, continuation: CheckedContinuation<Void, Never>)] = []
        private var arrivedCount = 0
        private var arrivalWaiters: [CheckedContinuation<Void, Never>] = []

        func arriveAndWait() async {
            arrivedCount += 1
            let watchers = arrivalWaiters
            arrivalWaiters.removeAll()
            for watcher in watchers { watcher.resume() }
            guard !opened, !Task.isCancelled else { return }
            let waiterID = UUID()
            await withTaskCancellationHandler {
                await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
                    if opened || Task.isCancelled {
                        continuation.resume()
                        return
                    }
                    waiters.append((id: waiterID, continuation: continuation))
                }
            } onCancel: {
                Task { await self.cancelWaiter(id: waiterID) }
            }
        }

        private func cancelWaiter(id: UUID) {
            if let idx = waiters.firstIndex(where: { $0.id == id }) {
                let removed = waiters.remove(at: idx)
                removed.continuation.resume()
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
            for waiter in pending { waiter.continuation.resume() }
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
            "vipi-i5a-r2-\(label)-\(UUID().uuidString.lowercased())")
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

    nonisolated private static func makeISO8601(_ ms: Int64) -> String {
        let fmt = ISO8601DateFormatter()
        fmt.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return fmt.string(from: Date(timeIntervalSince1970: Double(ms) / 1000.0))
    }

    // MARK: - 1. Double-tap send dedup & FIFO per-group retry order

    func testGroupSendDeduplicatesMessageIDAndPreservesFIFORetryOrder() async throws {
        let root = try makeTempDir("fifo-dedup")
        let (aliceID, aliceVault, aliceCore) = try makeVaultAndCore(label: "alice", root: root)
        let (bobID, _, bobCore) = try makeVaultAndCore(label: "bob", root: root)
        let now = ServerClock.shared.effectiveServerNowMs()
        let groupID = UUID()
        let roster = GroupSnapshot(
            id: groupID, title: "FIFO Group", epoch: 2, state: "active",
            members: [
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "a_fifo", role: .owner,
                    joined_epoch: 1, device_id: aliceCore.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: bobID, display_name: "Bob", username: "b_fifo", role: .member,
                    joined_epoch: 1, device_id: bobCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)

        let firstGate = AsyncGate()
        let postedIDs = OSAllocatedUnfairLock(initialState: [UUID]())
        let relay = StubTransport { method, path, body, _, _ in
            if method == "POST", path.hasSuffix("/broadcast"), let body {
                let dict = (try JSONSerialization.jsonObject(with: body) as? [String: Any]) ?? [:]
                let mid = (dict["message_id"] as? String).flatMap(UUID.init(uuidString:)) ?? UUID()
                let seq = postedIDs.withLock { list -> Int in
                    list.append(mid)
                    return list.count
                }
                if seq == 1 {
                    await firstGate.arriveAndWait()
                }
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "seq": seq,
                    "message_id": mid.uuidString.lowercased(), "epoch": 2, "kind": "message",
                    "created_at": Self.makeISO8601(now), "expires_at": Self.makeISO8601(now + 86_400_000),
                    "admitted": true
                ])
            }
            if method == "POST", path.hasSuffix("/skdm") {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "epoch": 2,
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

        let msg1ID = UUID()
        let msg2ID = UUID()
        // Duplicate send of msg1ID must never transmit twice.
        let ok1 = await session.send(roster, text: "create", messageID: msg1ID)
        let ok1Dup = await session.send(roster, text: "create", messageID: msg1ID)
        let ok2 = await session.send(roster, text: "patch", messageID: msg2ID)
        XCTAssertTrue(ok1)
        XCTAssertTrue(ok1Dup)
        XCTAssertTrue(ok2)

        await firstGate.waitUntilArrived()
        XCTAssertEqual(
            postedIDs.withLock { $0 }, [msg1ID],
            "msg2 must wait in FIFO chain behind msg1 before hitting /broadcast")
        await firstGate.open()
        await session.waitForPendingSends()

        XCTAssertEqual(
            postedIDs.withLock { $0 }, [msg1ID, msg2ID],
            "FIFO retry order must deliver msg1 before msg2 and transmit duplicate msg1ID only once")
    }

    // MARK: - 2. Immediate closeGroups() & recoverLeave() cancel pending sends and drop late writes

    func testGroupSendImmediateCloseGroupsAndRecoverLeavePreventLateWrites() async throws {
        let root = try makeTempDir("close-recover")
        let (aliceID, aliceVault, aliceCore) = try makeVaultAndCore(label: "alice", root: root)
        let (bobID, _, bobCore) = try makeVaultAndCore(label: "bob", root: root)
        let now = ServerClock.shared.effectiveServerNowMs()
        let groupID = UUID()
        let roster = GroupSnapshot(
            id: groupID, title: "Teardown Group", epoch: 2, state: "active",
            members: [
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "a_td", role: .owner,
                    joined_epoch: 1, device_id: aliceCore.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: bobID, display_name: "Bob", username: "b_td", role: .member,
                    joined_epoch: 1, device_id: bobCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)

        let postGate = AsyncGate()
        let relay = StubTransport { method, path, body, _, _ in
            if method == "POST", path.hasSuffix("/broadcast"), let body {
                await postGate.arriveAndWait()
                try Task.checkCancellation()
                let dict = (try JSONSerialization.jsonObject(with: body) as? [String: Any]) ?? [:]
                let mid = (dict["message_id"] as? String) ?? UUID().uuidString.lowercased()
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "seq": 1,
                    "message_id": mid, "epoch": 2, "kind": "message",
                    "created_at": Self.makeISO8601(now), "expires_at": Self.makeISO8601(now + 86_400_000),
                    "admitted": true
                ])
            }
            if method == "POST", path.hasSuffix("/skdm") {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "epoch": 2,
                    "delivered": [], "skipped_blocked": [], "skipped_stale_device": []
                ])
            }
            if method == "POST", path.hasSuffix("/keys/claim") {
                return try JSONSerialization.data(withJSONObject: [
                    "group_id": groupID.uuidString.lowercased(), "bundles": [], "skipped": []
                ])
            }
            if method == "POST", path.hasSuffix("/leave") || path.hasSuffix("/recover-leave") {
                return Data(#"{"ok":true}"#.utf8)
            }
            return Data("{}".utf8)
        }

        // Part A: closeGroups() semantics with ownsVaultWork: false
        let sharedRunner = VaultWorkRunner()
        let storeA = GroupsStore(vault: aliceVault)
        let sessionA = try GroupsSession(
            account: aliceID, api: GroupsAPI(transport: relay, device: aliceCore.device),
            store: storeA, crypto: GroupsCrypto(vault: aliceVault, core: aliceCore, store: storeA),
            preparePeer: { _ in }, identityReview: { _ in false },
            vaultWork: sharedRunner, ownsVaultWork: false)
        try seedApprovedTwoMemberGroup(
            vault: aliceVault, membership: sessionA.membership, group: roster, ownerID: aliceID, memberID: bobID)
        try sessionA.put(roster)

        let lockStarted = AsyncGate()
        let lockTask = holdVaultLock(aliceVault, durationMs: 250, started: lockStarted)
        await lockStarted.waitUntilArrived()

        let pendingDraft = Task { @MainActor in
            try await sessionA.saveDraftOffMainActor(groupID, "must-never-land-after-closeGroups")
        }
        try? await Task.sleep(for: .milliseconds(30))
        sessionA.close()
        XCTAssertTrue(sessionA.isClosedAtomic)
        XCTAssertFalse(sharedRunner.isClosed, "closeGroups() must not invalidate shared ChatSession.vaultWork")
        XCTAssertTrue(sessionA.inFlightSendTasks.isEmpty)
        XCTAssertTrue(sessionA.pendingRetryChain.isEmpty)
        var draftCancelled = false
        do { try await pendingDraft.value } catch is CancellationError { draftCancelled = true }
        await lockTask.value
        XCTAssertTrue(draftCancelled)
        XCTAssertEqual(try storeA.preferences(groupID).draft, "")

        // Part B: send -> immediate recoverLeave cancels pending sends & departs group
        let storeB = GroupsStore(vault: aliceVault)
        let sessionB = try GroupsSession(
            account: aliceID, api: GroupsAPI(transport: relay, device: aliceCore.device),
            store: storeB, crypto: GroupsCrypto(vault: aliceVault, core: aliceCore, store: storeB),
            preparePeer: { _ in }, identityReview: { _ in false },
            vaultWork: sharedRunner, ownsVaultWork: false)
        defer { sessionB.close() }
        try sessionB.put(roster)
        let sent = await sessionB.send(roster, text: "bye", messageID: UUID())
        XCTAssertTrue(sent)
        await postGate.waitUntilArrived()
        let mismatched = GroupSnapshot(
            id: groupID, title: "Teardown Group", epoch: 3, state: "active",
            members: [roster.members[0]], invitations: [],
            protocol_version: 2, member_count: 1, max_members: 250)
        let left = await sessionB.recoverLeave(mismatched)
        XCTAssertTrue(left)
        await postGate.open()
        await sessionB.waitForPendingSends()
        XCTAssertTrue(sessionB.inFlightSendTasks.isEmpty)
        XCTAssertTrue(sessionB.pendingRetryChain.isEmpty)
        XCTAssertFalse(sessionB.isActive(groupID))
        XCTAssertTrue(sessionB.departedGroups.contains { $0.id == groupID })
    }

    // MARK: - 3. Invite-link rejoin when already active flips isUnbootstrapped back to true

    func testInviteLinkRejoinWhenAlreadyActiveFlipsIsUnbootstrappedTrue() async throws {
        let root = try makeTempDir("invite-rejoin")
        let (aliceID, aliceVault, aliceCore) = try makeVaultAndCore(label: "alice", root: root)
        let (bobID, _, bobCore) = try makeVaultAndCore(label: "bob", root: root)
        let groupID = UUID()
        let initialRoster = GroupSnapshot(
            id: groupID, title: "Rejoin Club", epoch: 2, state: "active",
            members: [
                GroupMember(
                    user_id: bobID, display_name: "Bob", username: "bob_r", role: .owner,
                    joined_epoch: 1, device_id: bobCore.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "alice_r", role: .member,
                    joined_epoch: 1, device_id: aliceCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let rejoinedRoster = GroupSnapshot(
            id: groupID, title: "Rejoin Club", epoch: 3, state: "active",
            members: [
                GroupMember(
                    user_id: bobID, display_name: "Bob", username: "bob_r", role: .owner,
                    joined_epoch: 1, device_id: bobCore.device.id, chat_features_version: 1),
                GroupMember(
                    user_id: aliceID, display_name: "Alice", username: "alice_r", role: .member,
                    joined_epoch: 3, device_id: aliceCore.device.id, chat_features_version: 1)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let relay = StubTransport { method, path, _, _, _ in
            if method == "POST", path == "/v1/groups/invite-links/join" {
                return try JSONEncoder().encode(rejoinedRoster)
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
            vault: aliceVault, membership: session.membership, group: initialRoster, ownerID: bobID, memberID: aliceID)
        try session.put(initialRoster)
        XCTAssertTrue(session.isActive(groupID))
        XCTAssertFalse(session.isUnbootstrapped(groupID))

        let result = try await session.joinGroupInviteLinkOutcome(linkToken: "tok-rejoin-1", preview: nil)
        guard case .joined = result else {
            return XCTFail("Expected .joined outcome for invite-link rejoin")
        }
        XCTAssertTrue(
            session.isUnbootstrapped(groupID),
            "Rejoining an already-active group with a higher joined_epoch must reset isUnbootstrapped to true")
        XCTAssertNil(try session.membership.current(groupID))
    }

    // MARK: - 4. DraftPersistenceDebouncer blocked in-flight write never resurrects sent draft

    func testDraftDebouncerBlockedInFlightCancelClearPersistClearedNeverResurrects() async throws {
        let root = try makeTempDir("draft-inflight")
        let (_, vault, _) = try makeVaultAndCore(label: "draft", root: root)
        let history = try ConversationHistory(vault: vault)
        let runner = VaultWorkRunner()
        let peer = UUID()

        let debouncer = DraftPersistenceDebouncer(
            delay: .milliseconds(20),
            writeOffMain: { value, isCurrent in
                let gen = runner.currentGeneration
                try await runner.run(expectedGeneration: gen) {
                    try history.saveComposeDraft(value, peer: peer) {
                        !runner.isClosed && runner.currentGeneration == gen && isCurrent()
                    }
                }
            })

        let lockStarted = AsyncGate()
        let lockTask = holdVaultLock(vault, durationMs: 250, started: lockStarted)
        await lockStarted.waitUntilArrived()

        debouncer.schedule("stale-draft")
        debouncer.flushDetached()
        try? await Task.sleep(for: .milliseconds(30))
        debouncer.cancelAndClear()
        debouncer.persistCleared()
        debouncer.flushDetached()

        await lockTask.value
        await debouncer.flush()
        XCTAssertEqual(
            try history.composeDraft(peer), "",
            "Blocked stale draft write must never resurrect after cancelAndClear + persistCleared + flushDetached")
    }

    // MARK: - 5. MessageActionDraft suppression race & persistFeatures ordering/close safety

    func testMessageActionDraftSuppressionRaceAndPersistOrdering() async throws {
        let root = try makeTempDir("action-draft")
        let (_, vault, _) = try makeVaultAndCore(label: "action", root: root)
        let runner = VaultWorkRunner()
        let fetchCount = OSAllocatedUnfairLock(initialState: 0)
        let draft = MessageActionDraft { url in
            fetchCount.withLock { $0 += 1 }
            return ChatFeatures.Preview(url: url.absoluteString, title: "Title", thumbnail_jpeg: nil)
        }

        // URL A -> URL B race: late suppression load for A must not clobber B.
        draft.update("check https://b.example", automatic: false, debounce: .zero)
        try await Task.sleep(for: .milliseconds(50))
        let urlA = try XCTUnwrap(URL(string: "https://a.example"))
        let urlB = try XCTUnwrap(URL(string: "https://b.example"))
        draft.applyLoadedSuppression(urlA, originalText: "check https://a.example", loadedDetectedURL: urlA)
        XCTAssertEqual(draft.detectedURL, urlB)

        // Matching suppression on unchanged text blocks automatic preview fetch.
        draft.update("check https://a.example", automatic: false, debounce: .zero)
        try await Task.sleep(for: .milliseconds(50))
        draft.applyLoadedSuppression(urlA, originalText: "check https://a.example", loadedDetectedURL: urlA)
        draft.update("check https://a.example", automatic: true, debounce: .zero)
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(fetchCount.withLock { $0 }, 0)

        // persistFeatures ordering under held vault lock + close safety.
        let conv = "direct:\(UUID().uuidString.lowercased())"
        let reply1 = ChatFeatures.Reply(message_id: UUID(), sender_id: UUID(), kind: "text", excerpt: "old")
        let reply2 = ChatFeatures.Reply(message_id: UUID(), sender_id: UUID(), kind: "text", excerpt: "new")
        let lockStarted = AsyncGate()
        let lockTask = holdVaultLock(vault, durationMs: 220, started: lockStarted)
        await lockStarted.waitUntilArrived()

        draft.reply = reply1
        draft.persistFeatures(vault: vault, conversation: conv, vaultWork: runner)
        draft.reply = reply2
        draft.persistFeatures(vault: vault, conversation: conv, vaultWork: runner)
        await lockTask.value
        try? await Task.sleep(for: .milliseconds(120))
        XCTAssertEqual(MessageComposerContext.saved(vault, conversation: conv)?.reply?.excerpt, "new")

        let lock2 = AsyncGate()
        let lockTask2 = holdVaultLock(vault, durationMs: 220, started: lock2)
        await lock2.waitUntilArrived()
        draft.reply = nil
        draft.persistFeatures(vault: vault, conversation: conv, vaultWork: runner)
        runner.invalidate()
        await lockTask2.value
        try? await Task.sleep(for: .milliseconds(80))
        XCTAssertEqual(
            MessageComposerContext.saved(vault, conversation: conv)?.reply?.excerpt, "new",
            "persistFeatures must abort after vaultWork.invalidate()")
    }

    // MARK: - 6. Real SQLITE_BUSY exhaustion across 5 retries + manual Retry recovery

    func testDirectRefreshRealSQLiteBusyExhaustionAndRetryRecovery() async throws {
        let root = try makeTempDir("sqlite-busy")
        let (account, vault, core) = try makeVaultAndCore(label: "busy", root: root)
        let peer = UUID()
        let history = try ConversationHistory(vault: vault)
        try core.journal.saveDraft(id: UUID(), recipient: peer, text: "hi", createdAt: 1_000, now: 1_000)
        try vault.transaction {
            let key = peer.uuidString.lowercased()
            if let data = try vault.get("thread", key),
                var obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
            {
                obj["unread"] = 1
                let updated = try JSONSerialization.data(withJSONObject: obj)
                try vault.put("thread", key, updated)
            }
        }
        vault.setBusyTimeoutForTesting(5)

        // Open a second real SQLite connection holding BEGIN IMMEDIATE on the same DB file.
        var locker: OpaquePointer?
        XCTAssertEqual(
            sqlite3_open_v2(vault.url.path, &locker, SQLITE_OPEN_READWRITE, nil), SQLITE_OK)
        defer {
            if let locker {
                sqlite3_exec(locker, "ROLLBACK;", nil, nil, nil)
                sqlite3_close(locker)
            }
        }
        XCTAssertEqual(sqlite3_exec(locker, "BEGIN IMMEDIATE;", nil, nil, nil), SQLITE_OK)

        let box = DirectTimelineGeometryBox()
        var attempts = 0
        var finalError: String?
        let ref = ConversationRef.direct(peer)
        let finished = AsyncGate()

        func runAttempt() async {
            attempts += 1
            box.refreshGeneration &+= 1
            let gen = box.refreshGeneration
            do {
                _ = try FriendConversationView.loadDirectRefreshPayload(
                    history: history, vault: vault, account: account, targetPeer: peer,
                    existingMessages: [], wasLoaded: false, shouldMarkRead: true, hasUnread: true,
                    allowCallMe: false, nowMs: 1_000, storageKey: ref.storageKey, ref: ref)
                finalError = nil
                await finished.open()
            } catch {
                if let msg = box.handleRefreshError(
                    error, generation: gen, isActive: { true }, retry: { await runAttempt() })
                {
                    finalError = msg
                    await finished.open()
                }
            }
        }

        await runAttempt()
        await finished.waitUntilArrived()
        XCTAssertEqual(attempts, DirectTimelineGeometryBox.maxBusyRetries + 1)
        XCTAssertEqual(box.busyRetryCount, DirectTimelineGeometryBox.maxBusyRetries)
        XCTAssertEqual(finalError, String(localized: "Your messages are temporarily busy. Please try again."))

        // Release real SQLite writer lock and verify manual Retry recovers cleanly.
        sqlite3_exec(locker, "COMMIT;", nil, nil, nil)
        box.resetForManualRetry()
        XCTAssertEqual(box.busyRetryCount, 0)
        let recovered = try FriendConversationView.loadDirectRefreshPayload(
            history: history, vault: vault, account: account, targetPeer: peer,
            existingMessages: [], wasLoaded: false, shouldMarkRead: true, hasUnread: true,
            allowCallMe: false, nowMs: 1_000, storageKey: ref.storageKey, ref: ref)
        XCTAssertTrue(recovered.didMarkRead)
    }

    // MARK: - 7. Incremental seedOutgoingTranslation fresh commit, conflict guard, and close()

    func testImmersionIncrementalSeedFreshConflictAndClose() async throws {
        let root = try makeTempDir("imm-seed")
        let (_, vault, _) = try makeVaultAndCore(label: "seed", root: root)
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            nativeTranslation: { text, _ in text })
        immersion.attachCache(vault)
        defer { immersion.close() }
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .incremental)

        let freshWord = IntroducedWord(source: "en", target: "es", key: "hello", translation: "hola", reading: nil)
        let freshPreview = LiveComposerPreview(
            originalText: "hello", displayText: "hola",
            spokenSpans: [.init(text: "hola", language: "es")], spokenLanguage: "es",
            pauseBetweenSpans: false, isReverseMeaningCheck: false,
            translation: FullMessageTranslation(
                original: "hello", practiceText: "hola", meaningText: "hello",
                inputLanguage: "en", practiceLanguage: "es", meaningLanguage: "en",
                words: [WordReplacement(start: 0, length: 5, source: "hello", target: "hola", reading: nil)]),
            shallowSeed: .init(
                inputLanguage: "en", spans: [.init(start: 0, length: 5, key: "hello")], introduced: freshWord),
            pair: .init(source: "en", target: "es"), mode: .incremental)
        let revBeforeFresh = immersion.readingRevision
        immersion.seedOutgoingTranslation(freshPreview, messageID: "inc-fresh-1")
        let freshID = immersion.identity(messageID: "inc-fresh-1", text: "hello")
        for _ in 0..<25 {
            if immersion.savedTranslation(freshID) != nil && immersion.readingRevision > revBeforeFresh { break }
            try await Task.sleep(for: .milliseconds(20))
        }
        XCTAssertEqual(immersion.savedTranslation(freshID)?.practiceText, "hola")
        XCTAssertGreaterThan(immersion.readingRevision, revBeforeFresh)
        XCTAssertEqual(
            try vault.readTransaction {
                try IntroducedWords.storedWord(vault: vault, source: "en", target: "es", key: "hello")?.translation
            },
            "hola")

        // Conflict: existing "casa" -> "house" vs candidate "casa" -> "home" must NOT remember or bump revision.
        try vault.transaction {
            let existing = IntroducedWord(source: "en", target: "es", key: "casa", translation: "home", reading: nil)
            let id = vault.opaqueID(scope: "introduced-word-v1", value: "en\u{0}es\u{0}casa")
            try vault.put("introduced-word", id, JSONEncoder().encode(existing))
        }
        let conflictPreview = LiveComposerPreview(
            originalText: "casa", displayText: "vivienda",
            spokenSpans: [.init(text: "vivienda", language: "es")], spokenLanguage: "es",
            pauseBetweenSpans: false, isReverseMeaningCheck: false,
            translation: FullMessageTranslation(
                original: "casa", practiceText: "vivienda", meaningText: "casa",
                inputLanguage: "en", practiceLanguage: "es", meaningLanguage: "en"),
            shallowSeed: .init(
                inputLanguage: "en", spans: [.init(start: 0, length: 4, key: "casa")],
                introduced: IntroducedWord(
                    source: "en", target: "es", key: "casa", translation: "vivienda", reading: nil)),
            pair: .init(source: "en", target: "es"), mode: .incremental)
        let revBeforeConflict = immersion.readingRevision
        immersion.seedOutgoingTranslation(conflictPreview, messageID: "inc-conflict-1")
        try await Task.sleep(for: .milliseconds(120))
        let conflictID = immersion.identity(messageID: "inc-conflict-1", text: "casa")
        XCTAssertNil(immersion.savedTranslation(conflictID))
        XCTAssertEqual(immersion.readingRevision, revBeforeConflict)
        XCTAssertEqual(
            try vault.readTransaction {
                try IntroducedWords.storedWord(vault: vault, source: "en", target: "es", key: "casa")?.translation
            },
            "home")

        // Close safety: seed queued behind held vault lock must drop when immersion.close() fires.
        let lockStarted = AsyncGate()
        let lockTask = holdVaultLock(vault, durationMs: 220, started: lockStarted)
        await lockStarted.waitUntilArrived()
        let latePreview = LiveComposerPreview(
            originalText: "sun", displayText: "sol",
            spokenSpans: [.init(text: "sol", language: "es")], spokenLanguage: "es",
            pauseBetweenSpans: false, isReverseMeaningCheck: false,
            translation: FullMessageTranslation(
                original: "sun", practiceText: "sol", meaningText: "sun",
                inputLanguage: "en", practiceLanguage: "es", meaningLanguage: "en"),
            shallowSeed: .init(
                inputLanguage: "en", spans: [.init(start: 0, length: 3, key: "sun")],
                introduced: IntroducedWord(source: "en", target: "es", key: "sun", translation: "sol", reading: nil)),
            pair: .init(source: "en", target: "es"), mode: .incremental)
        immersion.seedOutgoingTranslation(latePreview, messageID: "inc-late-1")
        immersion.close()
        await lockTask.value
        try await Task.sleep(for: .milliseconds(80))
        XCTAssertNil(
            try vault.readTransaction {
                try IntroducedWords.storedWord(vault: vault, source: "en", target: "es", key: "sun")
            })
    }

    // MARK: - 8. ChatSession.close() mid-synchronize produces zero false .decryptFailed notice

    func testCloseMidSynchronizeProducesNoFalseDecryptFailedNotice() async throws {
        let root = try makeTempDir("close-mid-sync")
        let (account, vault, core) = try makeVaultAndCore(label: "alice", root: root)
        let bobID = UUID()
        let bobDev = UUID()
        let bogusIncoming = try JSONSerialization.data(withJSONObject: [
            "messages": [
                [
                    "id": UUID().uuidString.lowercased(),
                    "sender_id": bobID.uuidString.lowercased(),
                    "sender_device_id": bobDev.uuidString.lowercased(),
                    "recipient_device_id": core.device.id.uuidString.lowercased(),
                    "created_at": Self.makeISO8601(ServerClock.shared.effectiveServerNowMs()),
                    "cipher_type": 3,
                    "ciphertext": Data("not-valid-signal".utf8).base64EncodedString()
                ]
            ]
        ])
        let gate = AsyncGate()
        let api = StubTransport { method, path, _, _, _ in
            if method == "GET", path == "/v1/messages/pending" {
                await gate.arriveAndWait()
                return bogusIncoming
            }
            if method == "GET", path == "/v1/keys" {
                return Data(#"{"revision":1,"remaining":50,"has_last_resort_kem":true}"#.utf8)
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
            profile: ChatProfile(id: account, username: "alice_close", display_name: "Alice"),
            vault: vault)
        session.core = core
        session.history = try ConversationHistory(vault: vault)

        let syncTask = Task { @MainActor in await session.synchronize() }
        await gate.waitUntilArrived()
        try session.close()
        await gate.open()
        await syncTask.value

        XCTAssertNil(session.notice, "close() mid-synchronize must never surface a false decryptFailed notice")
        XCTAssertTrue(session.peerNotices.isEmpty)
    }

    // MARK: - 9. checkpointAndSuspend(passive: true, shouldAbort:) abort & repeat

    func testCheckpointAndSuspendPassiveAbortAndRepeat() throws {
        let root = try makeTempDir("checkpoint-passive")
        let (_, vault, _) = try makeVaultAndCore(label: "cp", root: root)
        try vault.transaction { try vault.put("local", "k1", Data("v1".utf8)) }

        try vault.checkpointAndSuspend(passive: true, shouldAbort: { true })
        XCTAssertTrue(vault.isHandleOpen, "Returning to foreground before checkpoint must leave handle open")

        try vault.checkpointAndSuspend(passive: true, shouldAbort: { false })
        XCTAssertFalse(vault.isHandleOpen, "Background passive checkpoint must close handle cleanly")

        // Transparent reopen on write -> abort -> suspend again
        try vault.transaction { try vault.put("local", "k2", Data("v2".utf8)) }
        XCTAssertTrue(vault.isHandleOpen)
        try vault.checkpointAndSuspend(passive: true, shouldAbort: { true })
        XCTAssertTrue(vault.isHandleOpen)
        try vault.checkpointAndSuspend(passive: true, shouldAbort: { false })
        XCTAssertFalse(vault.isHandleOpen)

        XCTAssertEqual(try vault.readTransaction { try vault.get("local", "k1") }, Data("v1".utf8))
        XCTAssertEqual(try vault.readTransaction { try vault.get("local", "k2") }, Data("v2".utf8))
    }

    // MARK: - 10. routedOutgoing skips terminal states & handles legacy missing route

    func testRoutedOutgoingSkipsTerminalStatesAndHandlesLegacyMissingRoute() async throws {
        let root = try makeTempDir("routed-states")
        let (account, vault, core) = try makeVaultAndCore(label: "alice", root: root)
        let (bobID, _, bobCore) = try makeVaultAndCore(label: "bob", root: root)
        let now = ServerClock.shared.effectiveServerNowMs()
        let bobPub = try bobCore.keys.publication(now: now, count: 2)
        let reqID = UUID()
        _ = try core.keys.establish(
            peer: bobID, requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID, user_id: bobID, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))

        let msg1 = UUID()
        _ = try core.queue(id: msg1, peer: bobID, text: "queued-ok", createdAt: now, now: now)
        if case .ready = try core.routedOutgoingLookup(id: msg1) {
        } else {
            XCTFail("Expected .ready for queued row")
        }
        try core.journal.applyStatus(msg1, state: "accepted")
        if case .ready = try core.routedOutgoingLookup(id: msg1) {
        } else {
            XCTFail("Expected .ready for accepted row")
        }
        try core.journal.applyStatus(msg1, state: "delivered")
        if case .notDeliverable = try core.routedOutgoingLookup(id: msg1) {
        } else {
            XCTFail("Expected .notDeliverable for delivered row")
        }
        XCTAssertNil(try core.routedOutgoing(id: msg1))

        let msgFailed = UUID()
        _ = try core.queue(id: msgFailed, peer: bobID, text: "fail-me", createdAt: now, now: now)
        try core.journal.applyStatus(msgFailed, state: "failed")
        if case .notDeliverable = try core.routedOutgoingLookup(id: msgFailed) {
        } else {
            XCTFail("Expected .notDeliverable for failed row")
        }

        let msgExpired = UUID()
        _ = try core.queue(id: msgExpired, peer: bobID, text: "expire-me", createdAt: now, now: now)
        try core.journal.applyStatus(msgExpired, state: "expired")
        if case .notDeliverable = try core.routedOutgoingLookup(id: msgExpired) {
        } else {
            XCTFail("Expected .notDeliverable for expired row")
        }

        // Legacy queued row missing outgoing-route entry
        let legacyID = UUID()
        let queued = try core.queue(id: legacyID, peer: bobID, text: "legacy", createdAt: now, now: now)
        try vault.transaction { try vault.remove("outgoing-route", legacyID.uuidString.lowercased()) }
        if case .missingRoute = try core.routedOutgoingLookup(id: legacyID) {
        } else {
            XCTFail("Expected .missingRoute when outgoing-route is missing")
        }
        let session = ChatSession(
            qualificationAPI: StubTransport { _, _, _, _, _ in Data("{}".utf8) },
            userID: account.uuidString.lowercased(), ready: true,
            profile: ChatProfile(id: account, username: "alice_l", display_name: "Alice"),
            vault: vault)
        session.core = core
        session.history = try ConversationHistory(vault: vault)
        defer { try? session.close() }
        let snap = SyncOutboxEnvelopeSnapshot(
            id: legacyID, recipient: bobID, createdAt: queued.envelope.createdAt, state: "queued",
            attachments: [], hasReaction: false, callUUID: nil)
        let recovered = try await session.encodedOutgoingRetryAsync(
            snap, core: core, senderName: "Alice", nowMs: now, certNowMs: now)
        XCTAssertNil(recovered, "Legacy missing-route row must fail closed without reassigning device")
        XCTAssertEqual(try core.journal.outgoing(legacyID)?.state, "failed")
        XCTAssertFalse(try core.journal.pending(now: now).contains { $0.id == legacyID })
    }
}
