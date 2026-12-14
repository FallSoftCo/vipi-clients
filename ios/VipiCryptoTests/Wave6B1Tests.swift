import Foundation
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class Wave6B1Tests: XCTestCase {
    private final class MockNotificationCenter: LocalReminderNotificationCenter, @unchecked Sendable {
        private let lock = NSLock()
        var status: UNAuthorizationStatus = .authorized
        var addedRequests: [UNNotificationRequest] = []
        var removedPendingIDs: [String] = []
        var removedDeliveredIDs: [String] = []

        func authorizationStatus() async -> UNAuthorizationStatus {
            lock.withLock { status }
        }

        func requestAlertAndSoundAuthorization() async throws -> Bool {
            lock.withLock {
                status = .authorized
                return true
            }
        }

        func add(_ request: UNNotificationRequest) async throws {
            lock.withLock { addedRequests.append(request) }
        }

        func removePendingRequests(withIdentifiers identifiers: [String]) {
            lock.withLock {
                removedPendingIDs.append(contentsOf: identifiers)
                addedRequests.removeAll { identifiers.contains($0.identifier) }
            }
        }

        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {
            lock.withLock { removedDeliveredIDs.append(contentsOf: identifiers) }
        }

        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] {
            lock.withLock {
                addedRequests.map(\.identifier).filter { $0.hasPrefix(prefix) }
            }
        }
    }

    private func cleanup(accounts: [UUID], root: URL, vaults: [MessageVault]) {
        for vault in vaults { try? vault.close() }
        try? FileManager.default.removeItem(at: root)
        for id in accounts {
            KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
        }
    }

    private func makePair() throws -> (
        alice: UUID, bob: UUID, root: URL,
        aliceVault: MessageVault, bobVault: MessageVault,
        aliceCore: MessagingCore, bobCore: MessagingCore
    ) {
        let alice = UUID()
        let bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("w6b1-\(UUID())")
        let aliceVault = try MessageVault(account: alice, directory: root.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: root.appendingPathComponent("b"))
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobKeys = try bobCore.keys.publication(now: now, count: 1)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob,
            requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID,
                user_id: bob,
                device_id: bobCore.device.id,
                signal_device_id: 1,
                registration_id: bobKeys.registration_id,
                identity_key: bobKeys.identity_key,
                signed: bobKeys.signed,
                one_time: try XCTUnwrap(bobKeys.one_time.first)
            )
        )
        // Mark Alice trusted on Bob's side (accepted conversation) for trusted-peer tests.
        try MessageRequests.accept(bobVault, peer: alice)
        try MessageRequests.accept(aliceVault, peer: bob)
        return (alice, bob, root, aliceVault, bobVault, aliceCore, bobCore)
    }

    // MARK: - VipiCollabStore: CRDT Persistence, Trust Gate & Atomic Purge

    func testVipiCollabStoreRoundTripConvergenceTrustGateAndAtomicPurge() throws {
        let env = try makePair()
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let bobHistory = try ConversationHistory(vault: env.bobVault)

        // 1. Alice creates a Tab Split collab_obj and sends to Bob (never requires chat_features v1).
        let splitID = UUID()
        let createPayload = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            title: "Dinner at Osteria",
            currency: "USD",
            totalMinor: 8400,
            creditorID: env.alice,
            mode: .equal,
            sharesMinor: [
                env.alice.uuidString.lowercased(): 4200,
                env.bob.uuidString.lowercased(): 4200
            ],
            creditorRails: [PaymentRail(kind: .venmo, handle: "maya-chen", currency: "USD", priority: 1)],
            nowMs: now
        )
        let m1 = try env.aliceCore.queue(
            id: UUID(),
            peer: env.bob,
            text: "Tab split: Dinner at Osteria · $84.00 · 0 of 1 settled",
            createdAt: now,
            now: now,
            collabObj: createPayload
        )
        XCTAssertFalse(m1.requiresChatFeatures)
        _ = try env.bobCore.receive(m1, now: now)

        let aliceObj1 = try XCTUnwrap(
            VipiCollabStore.load(env.aliceVault, ref: .direct(env.bob), objectID: splitID.uuidString))
        let bobObj1 = try XCTUnwrap(
            VipiCollabStore.load(env.bobVault, ref: .direct(env.alice), objectID: splitID.uuidString))
        XCTAssertEqual(aliceObj1.digest, bobObj1.digest)
        XCTAssertEqual(try bobHistory.messages(peer: env.alice).count, 1)

        // 2. Bob sends a silent `patch` marking payment sent -> does not spam history, merges cleanly.
        let bobPatch = TabSplitCollabCodec.makeDebtorMarkSentPatch(
            splitID: splitID.uuidString,
            debtorID: env.bob,
            railKind: "venmo",
            lastHlc: bobObj1.hlc,
            nowMs: now + 1000
        )
        let m2 = try env.bobCore.queue(
            id: UUID(),
            peer: env.alice,
            text: "Marked payment sent",
            createdAt: now + 1000,
            now: now + 1000,
            silent: true,
            collabObj: bobPatch
        )
        XCTAssertTrue(m2.silent)
        _ = try env.aliceCore.receive(m2, now: now + 1000)

        // 3. Alice confirms paid -> both sides converge to identical 8-hex digest & "1 of 1 settled".
        let aliceObj2 = try XCTUnwrap(
            VipiCollabStore.load(env.aliceVault, ref: .direct(env.bob), objectID: splitID.uuidString))
        let confirmPatch = TabSplitCollabCodec.makeCreditorConfirmPaidPatch(
            splitID: splitID.uuidString,
            creditorID: env.alice,
            debtorID: env.bob.uuidString,
            lastHlc: aliceObj2.hlc,
            nowMs: now + 2000
        )
        let m3 = try env.aliceCore.queue(
            id: UUID(),
            peer: env.bob,
            text: "Confirmed payment received",
            createdAt: now + 2000,
            now: now + 2000,
            silent: true,
            collabObj: confirmPatch
        )
        _ = try env.bobCore.receive(m3, now: now + 2000)

        let finalAlice = try XCTUnwrap(
            VipiCollabStore.load(env.aliceVault, ref: .direct(env.bob), objectID: splitID.uuidString))
        let finalBob = try XCTUnwrap(
            VipiCollabStore.load(env.bobVault, ref: .direct(env.alice), objectID: splitID.uuidString))
        XCTAssertEqual(finalAlice.digest, finalBob.digest)
        XCTAssertEqual(TabSplitCollabCodec.parseState(from: finalBob)?.progressSummary, "1 of 1 settled")
        // Silent patches did not create duplicate timeline bubbles on Bob's history.
        XCTAssertEqual(try bobHistory.messages(peer: env.alice).count, 1)

        // 4. Fail-closed on unaccepted Message Requests (`!isTrusted`).
        let stranger = UUID()
        try env.bobVault.transaction {
            let envStranger = ChatEnvelope(
                id: UUID(), sender: stranger, recipient: env.bob, createdAt: now, type: 3,
                ciphertext: Data(repeating: 7, count: 48))
            try env.bobVault.put(
                "incoming", envStranger.id.uuidString.lowercased(),
                JSONEncoder().encode(StoredChat(envelope: envStranger, text: "Hi", state: "delivered")))
            try ConversationHistory.record(
                env.bobVault, kind: "incoming", id: envStranger.id, peer: stranger, createdAt: now, unread: true)
            XCTAssertFalse(try MessageRequests.isTrustedInTransaction(env.bobVault, peer: stranger))
            let rejected = try VipiCollabStore.applyIncomingInTransaction(
                env.bobVault, ref: .direct(stranger), payload: createPayload, sender: stranger, now: now)
            XCTAssertNil(rejected)
        }
        XCTAssertTrue(VipiCollabStore.list(env.bobVault, ref: .direct(stranger)).isEmpty)

        // 5. Atomic purge in MessageRequests.deleteConversationInTransaction & GroupsStore.purgeDerivedIndexesInTransaction.
        let groupID = UUID()
        try env.aliceVault.transaction {
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                env.aliceVault, ref: .group(groupID), payload: createPayload, now: now)
        }
        XCTAssertNotNil(VipiCollabStore.load(env.aliceVault, ref: .group(groupID), objectID: splitID.uuidString))

        _ = try MessageRequests.deleteConversation(env.aliceVault, peer: env.bob)
        XCTAssertTrue(VipiCollabStore.list(env.aliceVault, ref: .direct(env.bob)).isEmpty)
        // Group collab object untouched by direct delete, then purged by GroupsStore.purgeDerivedIndexesInTransaction.
        XCTAssertNotNil(VipiCollabStore.load(env.aliceVault, ref: .group(groupID), objectID: splitID.uuidString))
        try env.aliceVault.transaction {
            _ = try GroupsStore.purgeDerivedIndexesInTransaction(env.aliceVault, group: groupID)
        }
        XCTAssertTrue(VipiCollabStore.list(env.aliceVault, ref: .group(groupID)).isEmpty)
    }

    // MARK: - CallMeStore: Auto-Clearing, Snooze, Urgent Cooldown, Trust Gate & Purge

    func testCallMeStoreRoundTripAutoClearingSnoozeResolveOnCallAndTrustGate() async throws {
        let env = try makePair()
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // 1. Casual Call Me sends silently (`silent: true`).
        let casualReq = CallMePayload.makeRequest(
            urgency: .casual, preset: .whenFree, topic: "Dinner plans", nowMs: now)
        let mCasual = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: casualReq.fallbackText(), createdAt: now, now: now,
            silent: casualReq.shouldSendSilently, callMe: casualReq)
        XCTAssertTrue(mCasual.silent)
        _ = try env.bobCore.receive(mCasual, now: now)

        let bobActive1 = try XCTUnwrap(CallMeStore.activePing(in: env.bobVault, peer: env.alice, now: now + 1000))
        XCTAssertEqual(bobActive1.payload.id, casualReq.id)
        XCTAssertEqual(bobActive1.inboxBadgeText, "Wants a call · Casual")

        // 2. Snooze 30m hides active banner until snooze window elapses and schedules privacy-safe local notification.
        let mockCenter = MockNotificationCenter()
        let snoozeOutcome = try await CallMeSnoozeScheduler.scheduleSnooze(
            account: env.bob, peer: env.alice, pingID: casualReq.id, minutes: 30, center: mockCenter)
        if case .scheduled(let notifID) = snoozeOutcome {
            XCTAssertTrue(notifID.hasPrefix(CallMeActiveRecord.snoozeAccountPrefix(account: env.bob)))
        } else {
            XCTFail("Expected scheduled snooze")
        }
        XCTAssertEqual(mockCenter.addedRequests.count, 1)
        // Lock-screen privacy: topic must never leak into local notification body.
        XCTAssertFalse(mockCenter.addedRequests[0].content.body.contains("Dinner plans"))

        _ = try CallMeStore.snooze(
            in: env.bobVault, peer: env.alice, pingID: casualReq.id, minutes: 30, now: now + 1000)
        XCTAssertNil(
            CallMeStore.activePing(in: env.bobVault, peer: env.alice, now: now + 10_000, includeSnoozed: false))
        XCTAssertNotNil(
            CallMeStore.activePing(in: env.bobVault, peer: env.alice, now: now + 31 * 60 * 1000, includeSnoozed: false))

        // 3. Sender cancel (`Never mind, sorted`) clears recipient's active ping automatically.
        let cancelPayload = casualReq.makeFollowUp(action: .cancel)
        let mCancel = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: cancelPayload.fallbackText(), createdAt: now + 2000, now: now + 2000,
            silent: true, callMe: cancelPayload)
        _ = try env.bobCore.receive(mCancel, now: now + 2000)
        XCTAssertNil(CallMeStore.activePing(in: env.bobVault, peer: env.alice, now: now + 2000, includeSnoozed: true))
        XCTAssertNil(CallMeStore.activePing(in: env.aliceVault, peer: env.bob, now: now + 2000, includeSnoozed: true))

        // 4. Urgent ping enforces 30-min per-peer cooldown, auto-expires at expires_at_ms, and clears on resolveOnCallConnected.
        XCTAssertTrue(CallMeStore.canSendUrgent(in: env.aliceVault, peer: env.bob, now: now + 3000))
        let urgentReq = CallMePayload.makeRequest(
            urgency: .urgent, preset: .freeFor30m, topic: "Flight gate", nowMs: now + 3000)
        let mUrgent = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: urgentReq.fallbackText(), createdAt: now + 3000, now: now + 3000,
            silent: urgentReq.shouldSendSilently, callMe: urgentReq)
        XCTAssertFalse(mUrgent.silent)
        XCTAssertFalse(CallMeStore.canSendUrgent(in: env.aliceVault, peer: env.bob, now: now + 4000))
        XCTAssertTrue(
            CallMeStore.canSendUrgent(
                in: env.aliceVault, peer: env.bob, now: now + 3000 + CallMePayload.urgentCooldownMs))
        _ = try env.bobCore.receive(mUrgent, now: now + 3000)

        // Phase 6C hook: resolveOnCallConnected clears active ping by peerKey.
        let clearedIDs = try CallMeStore.resolveOnCallConnected(
            vault: env.bobVault, peerKey: env.alice.uuidString.lowercased())
        XCTAssertEqual(clearedIDs.count, 1)
        XCTAssertNil(CallMeStore.activePing(in: env.bobVault, peer: env.alice, now: now + 4000, includeSnoozed: true))

        // Auto-expiry check on Alice's outgoing copy once now >= expires_at_ms.
        XCTAssertNotNil(CallMeStore.activePing(in: env.aliceVault, peer: env.bob, now: now + 4000))
        XCTAssertNil(CallMeStore.activePing(in: env.aliceVault, peer: env.bob, now: urgentReq.expiresAtMs + 1))

        // 5. Strictly blocked on unaccepted Message Requests (`!isTrusted`).
        let stranger = UUID()
        try env.bobVault.transaction {
            let envStranger = ChatEnvelope(
                id: UUID(), sender: stranger, recipient: env.bob, createdAt: now, type: 3,
                ciphertext: Data(repeating: 9, count: 48))
            try env.bobVault.put(
                "incoming", envStranger.id.uuidString.lowercased(),
                JSONEncoder().encode(StoredChat(envelope: envStranger, text: "Stranger", state: "delivered")))
            try ConversationHistory.record(
                env.bobVault, kind: "incoming", id: envStranger.id, peer: stranger, createdAt: now, unread: true)
            let rejected = try CallMeStore.receiveInTransaction(
                env.bobVault, peer: stranger, payload: urgentReq, createdAt: now, now: now)
            XCTAssertNil(rejected)
        }
        XCTAssertNil(CallMeStore.activePing(in: env.bobVault, peer: stranger, now: now))

        // 6. Atomic delete & account-wide snooze cancel.
        let deleteTestReq = CallMePayload.makeRequest(
            urgency: .soon, preset: .in20Min, topic: "Sync", nowMs: now + 5000)
        try env.bobVault.transaction {
            _ = try CallMeStore.receiveInTransaction(
                env.bobVault, peer: env.alice, payload: deleteTestReq, createdAt: now + 5000, now: now + 5000)
        }
        let deleted = try MessageRequests.deleteConversation(env.bobVault, peer: env.alice)
        XCTAssertTrue(deleted.cancelledReminderIDs.contains { $0.contains(deleteTestReq.id) })
        await CallMeSnoozeScheduler.cancelAll(forAccount: env.bob, center: mockCenter)
        XCTAssertTrue(mockCenter.addedRequests.isEmpty)
    }

    // MARK: - PeerPaymentProfileStore: 3-Tier Scope, Tombstone, Identity-Change Lock & DM Payment Request

    func testPeerPaymentProfileStoreThreeTierScopeIdentityLockAndCleanup() throws {
        let env = try makePair()
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // 1. Default visibility scope is `.off`.
        XCTAssertEqual(PeerPaymentProfileStore.loadOwn(in: env.aliceVault).scope, .off)
        XCTAssertTrue(PeerPaymentProfileStore.creditorRailsForSplit(in: env.aliceVault).isEmpty)

        // 2. `.onSplitOnly`: available for splits, NEVER piggybacked passively on normal 1:1 messages.
        let venmoRail = PaymentRail(kind: .venmo, handle: "maya-chen", currency: "USD", priority: 1)
        _ = try PeerPaymentProfileStore.saveOwn(
            in: env.aliceVault, scope: .onSplitOnly, defaultCurrency: "USD", rails: [venmoRail], now: now)
        XCTAssertEqual(PeerPaymentProfileStore.creditorRailsForSplit(in: env.aliceVault).count, 1)

        let m1ID = UUID()
        let m1 = try env.aliceCore.queue(id: m1ID, peer: env.bob, text: "Hello", createdAt: now, now: now)
        XCTAssertNil(try env.aliceCore.journal.outgoing(m1ID)?.includedPaymentProfileRevision)
        _ = try env.bobCore.receive(m1, now: now)
        XCTAssertNil(PeerPaymentProfileStore.activePeerProfile(in: env.bobVault, peer: env.alice))

        // 3. `.trustedContacts`: piggybacks on first message, omitted on 2nd after receipt.
        _ = try PeerPaymentProfileStore.saveOwn(
            in: env.aliceVault, scope: .trustedContacts, defaultCurrency: "USD", rails: [venmoRail], now: now + 1000)
        let m2ID = UUID()
        let m2 = try env.aliceCore.queue(
            id: m2ID, peer: env.bob, text: "Second", createdAt: now + 1000, now: now + 1000)
        XCTAssertNotNil(try env.aliceCore.journal.outgoing(m2ID)?.includedPaymentProfileRevision)
        _ = try env.bobCore.receive(m2, now: now + 1000)

        let bobPeerProfile = try XCTUnwrap(PeerPaymentProfileStore.activePeerProfile(in: env.bobVault, peer: env.alice))
        XCTAssertEqual(bobPeerProfile.rails.first?.handle, "maya-chen")

        try env.aliceCore.journal.applyStatus(m2ID, state: "accepted")
        let m3ID = UUID()
        let m3 = try env.aliceCore.queue(
            id: m3ID, peer: env.bob, text: "Third", createdAt: now + 2000, now: now + 2000)
        XCTAssertNil(try env.aliceCore.journal.outgoing(m3ID)?.includedPaymentProfileRevision)
        _ = try env.bobCore.receive(m3, now: now + 2000)

        // 4. Identity-Change Safety Lock: unverified `identity-change` record hard-locks Pay button!
        XCTAssertFalse(PeerPaymentProfileStore.isIdentityChangeLocked(in: env.bobVault, peer: env.alice))
        try env.bobVault.transaction {
            try env.bobVault.put("identity-change", env.alice.uuidString.lowercased(), Data([1]))
        }
        XCTAssertTrue(PeerPaymentProfileStore.isIdentityChangeLocked(in: env.bobVault, peer: env.alice))
        XCTAssertNil(PeerPaymentProfileStore.activePeerProfile(in: env.bobVault, peer: env.alice))
        try env.bobVault.transaction {
            try env.bobVault.remove("identity-change", env.alice.uuidString.lowercased())
        }
        XCTAssertFalse(PeerPaymentProfileStore.isIdentityChangeLocked(in: env.bobVault, peer: env.alice))
        XCTAssertNotNil(PeerPaymentProfileStore.activePeerProfile(in: env.bobVault, peer: env.alice))

        // 5. Switching to `.off` emits a revision-bumped tombstone (`rails: []`) clearing Bob's cache.
        _ = try PeerPaymentProfileStore.saveOwn(
            in: env.aliceVault, scope: .off, defaultCurrency: "USD", rails: [], now: now + 3000)
        let m4ID = UUID()
        let m4 = try env.aliceCore.queue(
            id: m4ID, peer: env.bob, text: "Cleared", createdAt: now + 3000, now: now + 3000)
        XCTAssertNotNil(try env.aliceCore.journal.outgoing(m4ID)?.includedPaymentProfileRevision)
        _ = try env.bobCore.receive(m4, now: now + 3000)
        XCTAssertNil(PeerPaymentProfileStore.activePeerProfile(in: env.bobVault, peer: env.alice))
        let storedTombstone = try XCTUnwrap(
            PeerPaymentProfileStore.storedPeerProfile(in: env.bobVault, peer: env.alice))
        XCTAssertTrue(storedTombstone.isEmpty)

        // 6. Auto-dispatched 1:1 E2EE Payment Request DM card round-trip.
        let dmReq = PaymentRequestPayload(
            splitID: UUID().uuidString.lowercased(),
            title: "Tapas",
            amountMinor: 2450,
            currency: "EUR",
            memo: "Tapas",
            creditorID: env.alice.uuidString.lowercased(),
            creditorRails: [PaymentRail(kind: .revolut, handle: "mayac", currency: "EUR", priority: 1)]
        )
        let m5ID = UUID()
        let m5 = try env.aliceCore.queue(
            id: m5ID, peer: env.bob, text: dmReq.fallbackText(), createdAt: now + 4000, now: now + 4000,
            paymentRequest: dmReq)
        _ = try env.bobCore.receive(m5, now: now + 4000)
        let bobHistory = try ConversationHistory(vault: env.bobVault)
        let receivedDM = try XCTUnwrap(bobHistory.messages(peer: env.alice).first { $0.id == m5ID })
        XCTAssertEqual(receivedDM.paymentRequest?.splitID, dmReq.splitID)
        XCTAssertEqual(receivedDM.paymentRequest?.amountMinor, 2450)
        XCTAssertEqual(receivedDM.paymentRequest?.creditorRails.first?.handle, "mayac")

        // 7. Atomic wipe on deleteConversation.
        _ = try MessageRequests.deleteConversation(env.aliceVault, peer: env.bob)
        _ = try MessageRequests.deleteConversation(env.bobVault, peer: env.alice)
        XCTAssertNil(try PeerPaymentProfileStore.storedPeerProfile(in: env.bobVault, peer: env.alice))
        let remainingReceipts = try env.aliceVault.transaction {
            try env.aliceVault.ids(PeerPaymentProfileStore.sentReceiptKind)
        }
        XCTAssertTrue(remainingReceipts.isEmpty)
    }

    // MARK: - Group Collab Tab Split + Payment Profile Piggyback + Atomic Purge

    func testGroupCollabTabSplitAndPaymentProfilePiggybackAndPurge() throws {
        let env = try makePair()
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // Establish symmetric pairwise sessions so GroupCrypto can fan out cleanly.
        let hello = try env.aliceCore.queue(id: UUID(), peer: env.bob, text: "Init", createdAt: now, now: now)
        _ = try env.bobCore.receive(hello, now: now)
        let reply = try env.bobCore.queue(id: UUID(), peer: env.alice, text: "Ack", createdAt: now, now: now)
        _ = try env.aliceCore.receive(reply, now: now)

        let groupID = UUID()
        let aliceMember = GroupMember(
            user_id: env.alice, display_name: "Alice", username: "alice", role: .owner, joined_epoch: 1,
            device_id: env.aliceCore.device.id)
        let bobMember = GroupMember(
            user_id: env.bob, display_name: "Bob", username: "bob", role: .member, joined_epoch: 1,
            device_id: env.bobCore.device.id)
        let ownerSnapshot = GroupSnapshot(
            id: groupID, title: "Lisbon Trip", epoch: 1, state: "active", members: [aliceMember], invitations: [])
        let fullRoster = GroupSnapshot(
            id: groupID, title: "Lisbon Trip", epoch: 3, state: "active", members: [aliceMember, bobMember],
            invitations: [])

        let aliceMembership = GroupsMembership(vault: env.aliceVault)
        try aliceMembership.createdLocally(ownerSnapshot, expectedID: groupID)
        let aliceControl = GroupsControlCrypto(vault: env.aliceVault, core: env.aliceCore)
        let bobControl = GroupsControlCrypto(vault: env.bobVault, core: env.bobCore)
        let addBob = GroupRosterTransition(
            actor_id: env.alice, action: .add, target_id: env.bob, from_revision: 1, to_revision: 2, server_epoch: 3,
            previous_members: [GroupApprovedPerson(user_id: env.alice, role: .owner)],
            members: [
                GroupApprovedPerson(user_id: env.alice, role: .owner),
                GroupApprovedPerson(user_id: env.bob, role: .member)
            ])
        let ctrlFanout = try aliceControl.prepare(id: UUID(), roster: fullRoster, change: addBob, now: now)

        func makeIncoming(_ fanout: GroupFanout, sender: UUID, senderDevice: UUID, kind: String) throws -> GroupIncoming
        {
            let body = try XCTUnwrap(JSONSerialization.jsonObject(with: fanout.body) as? [String: Any])
            let envelopes = try XCTUnwrap(body["envelopes"] as? [[String: Any]])
            var wire = try XCTUnwrap(envelopes.first)
            wire["sender_id"] = sender.uuidString.lowercased()
            wire["sender_device_id"] = senderDevice.uuidString.lowercased()
            wire["created_at"] = body["created_at"]
            wire["group_id"] = fanout.groupID.uuidString.lowercased()
            wire["group_epoch"] = fanout.epoch
            wire["group_message_id"] = fanout.messageID.uuidString.lowercased()
            wire["group_kind"] = kind
            return try JSONDecoder().decode(GroupIncoming.self, from: JSONSerialization.data(withJSONObject: wire))
        }

        func makeAccepted(_ fanout: GroupFanout) throws -> GroupFanout.Acceptance {
            let body = try XCTUnwrap(JSONSerialization.jsonObject(with: fanout.body) as? [String: Any])
            let envelopes = try XCTUnwrap(body["envelopes"] as? [[String: Any]])
            let deliveries = envelopes.map {
                ["id": $0["id"]!, "state": "accepted", "expires_at": "2026-12-30T00:00:00Z"]
            }
            return try JSONDecoder().decode(
                GroupFanout.Acceptance.self,
                from: JSONSerialization.data(withJSONObject: [
                    "id": fanout.messageID.uuidString.lowercased(),
                    "group_id": fanout.groupID.uuidString.lowercased(),
                    "epoch": fanout.epoch,
                    "admitted": true,
                    "deliveries": deliveries
                ])
            )
        }

        try bobControl.receive(
            try makeIncoming(ctrlFanout, sender: env.alice, senderDevice: env.aliceCore.device.id, kind: "control"),
            now: now)
        let pendingBootstrap = try XCTUnwrap(bobControl.pending().first)
        try bobControl.confirmBootstrap(pendingBootstrap)
        try aliceControl.accepted(try makeAccepted(ctrlFanout), fanout: ctrlFanout)
        try aliceControl.reconciled(ctrlFanout)

        // Enable trustedContacts payment profile on Alice so GroupCleartext piggybacks it.
        _ = try PeerPaymentProfileStore.saveOwn(
            in: env.aliceVault, scope: .trustedContacts, defaultCurrency: "EUR",
            rails: [PaymentRail(kind: .wise, handle: "mayachen", currency: "EUR", priority: 1)],
            now: now + 1000)

        let aliceGroups = GroupsCrypto(
            vault: env.aliceVault, core: env.aliceCore, store: GroupsStore(vault: env.aliceVault))
        let bobGroups = GroupsCrypto(
            vault: env.bobVault, core: env.bobCore, store: GroupsStore(vault: env.bobVault))

        let splitID = UUID()
        let splitPayload = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            groupID: groupID,
            title: "Lisbon Tapas",
            currency: "EUR",
            totalMinor: 6400,
            creditorID: env.alice,
            mode: .equal,
            sharesMinor: [
                env.alice.uuidString.lowercased(): 3200,
                env.bob.uuidString.lowercased(): 3200
            ],
            creditorRails: [PaymentRail(kind: .wise, handle: "mayachen", currency: "EUR", priority: 1)],
            nowMs: now + 1000
        )
        let msg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 3, membershipRevision: 2, sender: env.alice,
            text: "Tab split: Lisbon Tapas · €64.00 · 0 of 1 settled", createdAt: now + 1000, delivery: .queued,
            collabObj: splitPayload)
        let fanout = try aliceGroups.prepare(msg, roster: fullRoster, now: now + 1000)
        // Verify required_chat_features_version is NOT set (prevents 409 lockouts on older clients).
        let bodyJSON = try XCTUnwrap(JSONSerialization.jsonObject(with: fanout.body) as? [String: Any])
        XCTAssertNil(bodyJSON["required_chat_features_version"])

        try aliceGroups.accepted(try makeAccepted(fanout), fanout: fanout)
        let received = try XCTUnwrap(
            bobGroups.receive(
                try makeIncoming(fanout, sender: env.alice, senderDevice: env.aliceCore.device.id, kind: "message"),
                now: now + 1000))
        XCTAssertEqual(received.collabObj?.id, splitID.uuidString.lowercased())

        // Both group vaults hold identical CRDT digest and Bob cached Alice's Wise rail.
        let aliceGroupObj = try XCTUnwrap(
            VipiCollabStore.load(env.aliceVault, ref: .group(groupID), objectID: splitID.uuidString))
        let bobGroupObj = try XCTUnwrap(
            VipiCollabStore.load(env.bobVault, ref: .group(groupID), objectID: splitID.uuidString))
        XCTAssertEqual(aliceGroupObj.digest, bobGroupObj.digest)
        XCTAssertEqual(
            PeerPaymentProfileStore.activePeerProfile(in: env.bobVault, peer: env.alice)?.rails.first?.handle,
            "mayachen")

        // Atomic purge via GroupsStore.purgeDerivedIndexesInTransaction clears group collab objects.
        try env.bobVault.transaction {
            _ = try GroupsStore.purgeDerivedIndexesInTransaction(env.bobVault, group: groupID)
        }
        XCTAssertTrue(VipiCollabStore.list(env.bobVault, ref: .group(groupID)).isEmpty)
    }
}
