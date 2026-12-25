import Foundation
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

final class EtiquetteHardwareTests: XCTestCase {
    private final class RecordingDeferredAlertCenter: DeferredAlertNotificationCenter, @unchecked Sendable {
        private let lock = NSLock()
        private var pending: [String: UNNotificationRequest] = [:]
        private var removedPendingIDs: [String] = []
        private var removedDeliveredIDs: [String] = []

        func add(_ request: UNNotificationRequest) async throws {
            lock.withLock {
                pending[request.identifier] = request
            }
        }

        func removePendingRequests(withIdentifiers identifiers: [String]) {
            lock.withLock {
                for id in identifiers {
                    pending.removeValue(forKey: id)
                }
                removedPendingIDs.append(contentsOf: identifiers)
            }
        }

        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {
            lock.withLock {
                removedDeliveredIDs.append(contentsOf: identifiers)
            }
        }

        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] {
            lock.withLock {
                pending.keys.filter { $0.hasPrefix(prefix) }.sorted()
            }
        }

        func allPending() -> [UNNotificationRequest] {
            lock.lock()
            defer { lock.unlock() }
            return Array(pending.values)
        }

        func removedPendingSnapshot() -> [String] {
            lock.lock()
            defer { lock.unlock() }
            return removedPendingIDs
        }
    }

    private final class StubReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
        func requestAuthorization() async throws -> Bool { true }
        func requestAlertAndSoundAuthorization() async throws -> Bool { true }
        func authorizationStatus() async -> UNAuthorizationStatus { .authorized }
        func add(_ request: UNNotificationRequest) async throws {}
        func removePendingRequests(withIdentifiers identifiers: [String]) {}
        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
    }

    private final class StubPronunciationStore: PronunciationStorage {
        func resetForAccountDeletion() {}
        func clearTransientCache() {}
    }

    private func makeVault() throws -> (vault: MessageVault, account: UUID, root: URL) {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(
            "etiquette-hw-" + UUID().uuidString)
        let vault = try MessageVault(account: account, directory: root)
        addTeardownBlock {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        return (vault, account, root)
    }

    private func makeStoredChat(
        id: UUID = UUID(),
        sender: UUID,
        recipient: UUID,
        text: String,
        createdAt: Int64,
        etiquette: EtiquettePayload? = nil,
        heldUntilMs: Int64? = nil
    ) -> StoredChat {
        let env = ChatEnvelope(
            id: id, sender: sender, recipient: recipient,
            createdAt: createdAt, type: 2, ciphertext: Data([1, 2, 3, 4]))
        return StoredChat(
            envelope: env, text: text, state: "delivered",
            etiquette: etiquette, heldUntilMs: heldUntilMs)
    }

    private func persistIncomingInTransaction(
        _ vault: MessageVault,
        _ saved: StoredChat,
        heldReleaseAtMs: Int64? = nil,
        nowMs: Int64? = nil
    ) throws {
        try vault.put("incoming", saved.envelope.id.uuidString.lowercased(), JSONEncoder().encode(saved))
        try ConversationHistory.record(
            vault, kind: "incoming", id: saved.envelope.id, peer: saved.envelope.sender,
            createdAt: saved.envelope.createdAt, unread: true, silent: saved.silent == true,
            heldReleaseAtMs: heldReleaseAtMs, nowMs: nowMs)
    }

    // MARK: - 1. Held -> Released Unread / Archive State + Drain Race + Early Open + Block/Identity Cancel

    func testHeldMessageStaysHiddenAndArchivedUntilReleaseWhilePeerWakesNormally() throws {
        let (vault, account, _) = try makeVault()
        let alice = UUID()
        let charlie = UUID()
        let history = try ConversationHistory(vault: vault)
        let t0: Int64 = 1_800_000_000_000
        let releaseAt: Int64 = t0 + 3_600_000

        // Seed archived conversations for both Alice and Charlie.
        let seedAlice = makeStoredChat(sender: alice, recipient: account, text: "Earlier Alice", createdAt: t0 - 10_000)
        let seedCharlie = makeStoredChat(
            sender: charlie, recipient: account, text: "Earlier Charlie", createdAt: t0 - 10_000)
        try vault.transaction {
            try persistIncomingInTransaction(vault, seedAlice)
            try persistIncomingInTransaction(vault, seedCharlie)
        }
        try history.markRead(alice)
        try history.markRead(charlie)
        try vault.transaction {
            var alicePrefs = ChatListPrefs(archived: true)
            ChatListRules.applyArchive(to: &alicePrefs, archived: true)
            try ChatListPreferencesStore.saveDirectInTransaction(vault, peer: alice, alicePrefs)
            var charliePrefs = ChatListPrefs(archived: true)
            ChatListRules.applyArchive(to: &charliePrefs, archived: true)
            try ChatListPreferencesStore.saveDirectInTransaction(vault, peer: charlie, charliePrefs)
        }

        // Alice sends a HELD message; Charlie sends an immediate normal message in the same drain.
        let heldMsg = makeStoredChat(
            sender: alice, recipient: account, text: "Hold for morning", createdAt: t0,
            etiquette: EtiquettePayload(
                mode: .defer, bucket: .nextOpen, deliverAlertAtMs: releaseAt, targetTz: "UTC"),
            heldUntilMs: releaseAt)
        let normalMsg = makeStoredChat(
            sender: charlie, recipient: account, text: "Hey right now", createdAt: t0 + 1_000)

        try vault.transaction {
            try persistIncomingInTransaction(vault, heldMsg, heldReleaseAtMs: releaseAt, nowMs: t0)
            try persistIncomingInTransaction(vault, normalMsg, heldReleaseAtMs: nil, nowMs: t0 + 1_000)
        }

        // Before release: Alice stays unread==0 and archived; Charlie is unread==1 and unarchived.
        let threadsBefore = try history.threads()
        let aliceBefore = try XCTUnwrap(threadsBefore.first { $0.peer == alice })
        let charlieBefore = try XCTUnwrap(threadsBefore.first { $0.peer == charlie })
        XCTAssertEqual(aliceBefore.unread, 0)
        XCTAssertEqual(charlieBefore.unread, 1)

        let (aliceArchivedBefore, charlieArchivedBefore) = try vault.readTransaction {
            (
                try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: alice).archived,
                try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: charlie).archived
            )
        }
        XCTAssertTrue(aliceArchivedBefore)
        XCTAssertFalse(charlieArchivedBefore)

        // Advance clock to releaseAt: Alice promotes HELD -> RELEASED, reveals unread==1, unarchives!
        let batches = try vault.transaction {
            try EtiquetteHoldStore.reconcileDueReleasesInTransaction(vault, nowMs: releaseAt)
        }
        XCTAssertEqual(batches.count, 1)
        XCTAssertEqual(batches[0].targetID, alice)
        XCTAssertEqual(batches[0].releasedCount, 1)
        XCTAssertTrue(batches[0].shouldNotify)

        let aliceAfter = try XCTUnwrap(try history.threads().first { $0.peer == alice })
        XCTAssertEqual(aliceAfter.unread, 1)
        let aliceArchivedAfter = try vault.readTransaction {
            try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: alice).archived
        }
        XCTAssertFalse(aliceArchivedAfter)
    }

    func testEarlyOpenCancelsHeldReleaseSoClockAdvanceAddsZeroPhantomUnread() throws {
        let (vault, account, _) = try makeVault()
        let alice = UUID()
        let history = try ConversationHistory(vault: vault)
        let t0: Int64 = 1_800_000_000_000
        let releaseAt: Int64 = t0 + 3_600_000

        let heldMsg = makeStoredChat(
            sender: alice, recipient: account, text: "See you tomorrow", createdAt: t0,
            etiquette: EtiquettePayload(
                mode: .defer, bucket: .tomorrowMorning, deliverAlertAtMs: releaseAt, targetTz: "UTC"),
            heldUntilMs: releaseAt)
        try vault.transaction {
            try persistIncomingInTransaction(vault, heldMsg, heldReleaseAtMs: releaseAt, nowMs: t0)
        }

        // User opens Alice's thread early -> markRead clears held alerts atomically.
        try history.markRead(alice)

        let hasHeld = try vault.readTransaction {
            try EtiquetteHoldStore.hasHeldMessagesInTransaction(
                vault, conversationKey: EtiquetteHoldStore.directConversationKey(alice))
        }
        XCTAssertFalse(hasHeld)

        // Advancing clock past releaseAt emits zero batches and leaves unread == 0.
        let batches = try vault.transaction {
            try EtiquetteHoldStore.reconcileDueReleasesInTransaction(vault, nowMs: releaseAt + 60_000)
        }
        XCTAssertTrue(batches.isEmpty)
        let aliceThread = try XCTUnwrap(try history.threads().first { $0.peer == alice })
        XCTAssertEqual(aliceThread.unread, 0)
    }

    func testBlockAndIdentityChangePurgeHeldAlertsFailClosed() throws {
        let (vault, account, _) = try makeVault()
        let blockedPeer = UUID()
        let changedPeer = UUID()
        let history = try ConversationHistory(vault: vault)
        let t0: Int64 = 1_800_000_000_000
        let releaseAt: Int64 = t0 + 3_600_000

        try vault.transaction {
            try persistIncomingInTransaction(
                vault, makeStoredChat(sender: blockedPeer, recipient: account, text: "Held 1", createdAt: t0),
                heldReleaseAtMs: releaseAt, nowMs: t0)
            try persistIncomingInTransaction(
                vault, makeStoredChat(sender: changedPeer, recipient: account, text: "Held 2", createdAt: t0),
                heldReleaseAtMs: releaseAt, nowMs: t0)
            try vault.put("blocked", blockedPeer.uuidString.lowercased(), Data([1]))
            try vault.put("identity-change", changedPeer.uuidString.lowercased(), Data([1]))
        }

        let batches = try vault.transaction {
            try EtiquetteHoldStore.reconcileDueReleasesInTransaction(vault, nowMs: releaseAt + 1_000)
        }
        XCTAssertTrue(batches.isEmpty)
        let (hasBlocked, hasChanged) = try vault.readTransaction {
            (
                try EtiquetteHoldStore.hasHeldMessagesInTransaction(
                    vault, conversationKey: EtiquetteHoldStore.directConversationKey(blockedPeer)),
                try EtiquetteHoldStore.hasHeldMessagesInTransaction(
                    vault, conversationKey: EtiquetteHoldStore.directConversationKey(changedPeer))
            )
        }
        XCTAssertFalse(hasBlocked)
        XCTAssertFalse(hasChanged)
    }

    // MARK: - 2. 12-Message Burst Collapse Into 1 UNNotificationRequest

    func testTwelveMessageBurstCollapsesIntoSingleCollapsedNotificationRequest() async throws {
        let (vault, account, _) = try makeVault()
        let peer = UUID()
        let history = try ConversationHistory(vault: vault)
        let center = RecordingDeferredAlertCenter()
        let t0: Int64 = 1_800_000_000_000
        let earliestRelease = t0 + 1_800_000

        var latestOutcome: EtiquetteHoldStore.HoldOutcome?
        for idx in 0..<12 {
            let releaseAt = earliestRelease + Int64(idx) * 60_000
            let msg = makeStoredChat(
                sender: peer, recipient: account, text: "Secret plaintext #\(idx)",
                createdAt: t0 + Int64(idx) * 1_000, heldUntilMs: releaseAt)
            try vault.transaction {
                try persistIncomingInTransaction(vault, msg, heldReleaseAtMs: releaseAt, nowMs: t0 + Int64(idx) * 1_000)
                let meta = try EtiquetteHoldStore.metaInTransaction(
                    vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
                latestOutcome = meta.map {
                    EtiquetteHoldStore.HoldOutcome(
                        isHeld: true, earliestReleaseAtMs: $0.earliestReleaseAtMs,
                        heldCount: $0.heldCount, isMuted: false)
                }
            }
            let outcome = try XCTUnwrap(latestOutcome)
            let convID = DeferredAlertScheduler.conversationIdentifier(scope: "direct", targetID: peer)
            _ = await DeferredAlertScheduler.scheduleRelease(
                account: account, conversationID: convID, scope: "direct", targetID: peer,
                releaseAtMs: outcome.earliestReleaseAtMs ?? releaseAt,
                heldCount: outcome.heldCount,
                now: Date(timeIntervalSince1970: TimeInterval(t0) / 1000.0),
                center: center)
        }

        let finalOutcome = try XCTUnwrap(latestOutcome)
        XCTAssertEqual(finalOutcome.heldCount, 12)
        XCTAssertEqual(finalOutcome.earliestReleaseAtMs, earliestRelease)

        let pending = center.allPending()
        XCTAssertEqual(pending.count, 1)
        let req = try XCTUnwrap(pending.first)
        XCTAssertEqual(req.identifier, DeferredAlertScheduler.directNotificationIdentifier(peer: peer))
        XCTAssertTrue(req.trigger is UNCalendarNotificationTrigger)
        XCTAssertFalse(req.content.body.contains("Secret plaintext"))
        let navTarget = DeferredAlertScheduler.parseNavigationTarget(from: req.content.userInfo)
        XCTAssertEqual(navTarget?.account, account)
        XCTAssertEqual(navTarget?.scope, .direct)
        XCTAssertEqual(navTarget?.targetID, peer)
        XCTAssertEqual(navTarget?.heldCount, 12)
    }

    // MARK: - 3. Real UNUserNotificationCenter Schedule + Cancel (Safe Teardown)

    func testRealUNUserNotificationCenterScheduleAndCancelWithSafeCleanup() async throws {
        let account = UUID()
        let peer = UUID()
        let convID = DeferredAlertScheduler.conversationIdentifier(scope: "direct", targetID: peer)
        let expectedIdentifier = DeferredAlertScheduler.notificationIdentifier(conversationID: convID)
        addTeardownBlock {
            DeferredAlertScheduler.cancelForConversation(convID)
        }

        let nowDate = Date()
        let releaseAtMs = Int64((nowDate.addingTimeInterval(3_600).timeIntervalSince1970 * 1000).rounded())
        let scheduledID = await DeferredAlertScheduler.scheduleRelease(
            account: account, conversationID: convID, scope: "direct", targetID: peer,
            releaseAtMs: releaseAtMs, heldCount: 3, now: nowDate)

        if let scheduledID {
            XCTAssertEqual(scheduledID, expectedIdentifier)
            let pendingBefore = await SystemDeferredAlertNotificationCenter().pendingRequestIdentifiers(
                withPrefix: DeferredAlertScheduler.identifierPrefix)
            XCTAssertTrue(pendingBefore.contains(expectedIdentifier))

            DeferredAlertScheduler.cancelForDirect(peer: peer)
            let pendingAfter = await SystemDeferredAlertNotificationCenter().pendingRequestIdentifiers(
                withPrefix: DeferredAlertScheduler.identifierPrefix)
            XCTAssertFalse(pendingAfter.contains(expectedIdentifier))
        }
    }

    // MARK: - 4. LocalRoutineStore Trust Gating + 30-Min Rounding + Timezone Travel Revision Bump

    func testLocalRoutineStoreTrustGatingAndTimezoneTravelRevisionBump() throws {
        let (vault, _, _) = try makeVault()
        let trustedPeer = UUID()
        let requestPeer = UUID()
        let blockedPeer = UUID()
        let changedPeer = UUID()
        let guestPeer = UUID()
        let peerDevice = UUID()
        let nowMs: Int64 = 1_800_000_000_000

        // Save schedule with non-30-min-aligned local blocks + default share ON + server quiet OFF.
        let schedule = LocalRoutineSchedule(
            tz: "America/New_York",
            blocks: [
                LocalRoutineBlock(
                    id: "downtime", kind: .downtime, zone: .sleeping, vibe: .quiet,
                    days: WeekdayMask.allDays, startMin: 22 * 60 + 13, endMin: 7 * 60 + 11),
                LocalRoutineBlock(
                    id: "focus", kind: .focus, zone: .work, vibe: .focus,
                    days: WeekdayMask.weekdays, startMin: 9 * 60 + 7, endMin: 11 * 60 + 52)
            ],
            shareRoutineHint: true,
            serverQuietWindowEnabled: false
        )
        try LocalRoutineStore.saveSchedule(in: vault, schedule: schedule, now: nowMs)

        // Default server quiet window MUST be OFF (disabled with zero UTC blocks).
        let defaultWindow = LocalRoutineEngine.deriveServerQuietWindow(schedule: schedule, nowMs: nowMs)
        XCTAssertFalse(defaultWindow.enabled)
        XCTAssertTrue(defaultWindow.blocksUtc.isEmpty)
        let optInSchedule = LocalRoutineSchedule(
            tz: schedule.tz, blocks: schedule.blocks, shareRoutineHint: true, serverQuietWindowEnabled: true)
        let serverWindow = LocalRoutineEngine.deriveServerQuietWindow(schedule: optInSchedule, nowMs: nowMs)
        XCTAssertTrue(serverWindow.enabled)
        XCTAssertFalse(serverWindow.blocksUtc.isEmpty)
        for block in serverWindow.blocksUtc {
            XCTAssertEqual(block.startUtcMin % 60, 0)
            XCTAssertEqual(block.endUtcMin % 60, 0)
        }

        try vault.transaction {
            try MessageRequests.markAcceptedInTransaction(vault, peer: trustedPeer)
            try MessageRequests.markAcceptedInTransaction(vault, peer: blockedPeer)
            try vault.put("blocked", blockedPeer.uuidString.lowercased(), Data([1]))
            try MessageRequests.markAcceptedInTransaction(vault, peer: changedPeer)
            try vault.put("identity-change", changedPeer.uuidString.lowercased(), Data([1]))
            try MessageRequests.markAcceptedInTransaction(vault, peer: guestPeer)
            let guestContact = ChatProfile(
                id: guestPeer, username: "guest_u", display_name: "Guest", is_guest: true)
            try vault.put("contact", guestPeer.uuidString.lowercased(), JSONEncoder().encode(guestContact))
        }

        // Trusted peer gets 30-min rounded hint; all gated peers get nil.
        let trustedHint = try vault.transaction {
            try LocalRoutineStore.outboundRoutineHintIfNeededInTransaction(
                vault, peer: trustedPeer, peerDevice: peerDevice, isGuestAccount: false, now: nowMs)
        }
        let hint = try XCTUnwrap(trustedHint)
        XCTAssertTrue(hint.enabled)
        XCTAssertEqual(hint.tz, "America/New_York")
        XCTAssertTrue(hint.windows.allSatisfy(\.isValidWire))

        for gatedPeer in [requestPeer, blockedPeer, changedPeer, guestPeer] {
            let gated = try vault.transaction {
                try LocalRoutineStore.outboundRoutineHintIfNeededInTransaction(
                    vault, peer: gatedPeer, peerDevice: peerDevice, isGuestAccount: false, now: nowMs)
            }
            XCTAssertNil(gated, "Peer \(gatedPeer) must not receive routine_hint")
        }

        // Guest own account must NEVER emit routine_hint even for trusted peers.
        let guestSelfHint = try vault.transaction {
            try LocalRoutineStore.outboundRoutineHintIfNeededInTransaction(
                vault, peer: trustedPeer, peerDevice: peerDevice, isGuestAccount: true, now: nowMs)
        }
        XCTAssertNil(guestSelfHint)

        // Timezone travel bumps revision monotonically.
        let travel = try LocalRoutineStore.applyTimezoneTravelIfNeeded(
            in: vault, newTz: "Asia/Tokyo", now: nowMs + 60_000)
        XCTAssertTrue(travel.tzChanged)
        XCTAssertEqual(travel.updatedSchedule.tz, "Asia/Tokyo")
        XCTAssertGreaterThan(travel.revision, hint.revision)
    }

    // MARK: - 5. .vipihistory Export Zero Held-Alarm Leakage + AccountDeletion Atomic Wipe

    func testHistoryBackupExportExcludesHeldAlarmAndRoutineState() throws {
        let (vault, account, _) = try makeVault()
        let peer = UUID()
        let history = try ConversationHistory(vault: vault)
        let t0: Int64 = 1_800_000_000_000
        let releaseAt: Int64 = t0 + 7_200_000

        try LocalRoutineStore.saveSchedule(
            in: vault,
            schedule: LocalRoutineSchedule(
                tz: "America/New_York",
                blocks: [
                    LocalRoutineBlock(
                        id: "downtime", kind: .downtime, zone: .sleeping, vibe: .quiet,
                        days: WeekdayMask.allDays, startMin: 1320, endMin: 420)
                ]),
            now: t0)
        try vault.transaction {
            try persistIncomingInTransaction(
                vault, makeStoredChat(sender: peer, recipient: account, text: "Held export check", createdAt: t0),
                heldReleaseAtMs: releaseAt, nowMs: t0)
        }

        let exportDir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "etiquette-export-" + UUID().uuidString)
        try FileManager.default.createDirectory(at: exportDir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: exportDir) }
        let archiveURL = exportDir.appendingPathComponent("test.vipihistory")
        let password = "correct horse etiquette 2026"

        try HistoryBackupStore.export(vault: vault, password: password, to: archiveURL)

        var exportedRecords: [HistoryBackupRecord] = []
        let summary = try HistoryBackupCodec.inspect(url: archiveURL, password: password, account: account) {
            exportedRecords.append($0)
        }
        XCTAssertEqual(summary.messages, 1)
        XCTAssertEqual(summary.peers, 1)

        // Import into fresh vault and assert zero deferred-alert / routine vault kinds were imported.
        let freshRoot = FileManager.default.temporaryDirectory.appendingPathComponent(
            "etiquette-import-" + UUID().uuidString)
        let freshVault = try MessageVault(account: account, directory: freshRoot)
        addTeardownBlock {
            try? freshVault.close()
            try? FileManager.default.removeItem(at: freshRoot)
        }
        _ = try HistoryBackupStore.merge(
            vault: freshVault, staged: archiveURL, password: password, verified: summary,
            onKeyDerivationStart: nil, beforeImportTransaction: nil)
        try freshVault.readTransaction {
            for strippedKind in DeferredThreadStateMachine.historyBackupStrippedVaultKinds {
                XCTAssertTrue(try freshVault.ids(strippedKind).isEmpty, "Backup leaked \(strippedKind)")
            }
            XCTAssertTrue(try freshVault.ids(LocalRoutineStore.localScheduleKind).isEmpty)
            XCTAssertTrue(try freshVault.ids(LocalRoutineStore.peerHintKind).isEmpty)
        }
    }

    @MainActor
    func testAccountDeletionCancelsAllPendingDeferredAlertsAtomically() async throws {
        let account = UUID()
        let peerA = UUID()
        let peerB = UUID()
        let center = RecordingDeferredAlertCenter()
        let nowDate = Date()
        let releaseMs = Int64((nowDate.addingTimeInterval(3_600).timeIntervalSince1970 * 1000).rounded())

        _ = await DeferredAlertScheduler.scheduleRelease(
            account: account,
            conversationID: DeferredAlertScheduler.conversationIdentifier(scope: "direct", targetID: peerA),
            scope: "direct", targetID: peerA, releaseAtMs: releaseMs, heldCount: 2, now: nowDate, center: center)
        _ = await DeferredAlertScheduler.scheduleRelease(
            account: account,
            conversationID: DeferredAlertScheduler.conversationIdentifier(scope: "group", targetID: peerB),
            scope: "group", targetID: peerB, releaseAtMs: releaseMs, heldCount: 4, now: nowDate, center: center)
        XCTAssertEqual(center.allPending().count, 2)

        let record = DeletionRecord(
            account: account, userID: "user_test_\(account.uuidString.lowercased())",
            secret: "test-secret", createdAt: nowDate)
        try await AccountDeletion.eraseLocal(
            record,
            reminderCenter: StubReminderCenter(),
            deferredAlertCenter: center,
            pronunciationStore: StubPronunciationStore())

        XCTAssertTrue(center.allPending().isEmpty)
        XCTAssertEqual(Set(center.removedPendingSnapshot()).count, 2)
    }

    // MARK: - 6. Wire Contract (`wake_bucket_at`, `required_chat_features_version == 0`, Groups v2, NSE `wake-v1`)

    func testWireContractWakeBucketAndZeroChatFeaturesVersionAndGroupsV2RoundTrip() throws {
        let createdAt: Int64 = 1_800_000_000_000
        let deliverAt: Int64 = createdAt + 5_400_000
        let quantized = PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs: deliverAt, createdAtMs: createdAt)
        let env = ChatEnvelope(
            id: UUID(), sender: UUID(), recipient: UUID(),
            createdAt: createdAt, type: 2, ciphertext: Data([9, 8, 7, 6]))
        let routed = RoutedMessage(
            envelope: env, senderDevice: UUID(), recipientDevice: UUID(),
            requiresChatFeatures: false, silent: false, wakeBucketAtMs: quantized)
        let wireData = try routed.sendData()
        let wireJSON = try XCTUnwrap(try JSONSerialization.jsonObject(with: wireData) as? [String: Any])
        XCTAssertNotNil(wireJSON["wake_bucket_at"] as? String)
        XCTAssertNil(wireJSON["required_chat_features_version"])

        // Groups v2 broadcast payload round-trips `etiquette` JSON identically.
        let groupEtiquette = EtiquettePayload(
            mode: .defer, bucket: .tomorrowMorning, deliverAlertAtMs: nil, targetTz: nil)
        let broadcast = GroupV2BroadcastPayload(
            messageID: UUID().uuidString.lowercased(),
            groupID: UUID().uuidString.lowercased(),
            senderID: UUID().uuidString.lowercased(),
            senderDeviceID: UUID().uuidString.lowercased(),
            epoch: 2,
            membershipRevision: 1,
            createdAtMs: createdAt,
            text: "Good morning team",
            etiquetteJSON: groupEtiquette.canonicalJSONString)
        let encoded = try broadcast.encode()
        let decoded = try GroupV2BroadcastPayload.decode(encoded)
        let rawEtiquette = try XCTUnwrap(decoded.etiquetteJSON)
        let parsed = EtiquettePayload.decodeWire(json: rawEtiquette, createdAtMs: createdAt, transportSilent: false)
        XCTAssertEqual(parsed.effectiveMode, .defer)
        XCTAssertEqual(parsed.payload?.bucket, .tomorrowMorning)
    }

    func testNSEWakeV1DeliversPrivacySafeFallbackWithoutTouchingVault() {
        let vaultTouched = expectation(description: "wake-v1 must not open vault")
        vaultTouched.isInverted = true
        let delivered = expectation(description: "wake-v1 delivers privacy-safe notification")

        let processor = NotificationServiceProcessor(
            grantProvider: {
                vaultTouched.fulfill()
                return nil
            },
            onFinish: { outcome, reason, decrypted, _ in
                XCTAssertEqual(outcome, .wakeFallback)
                XCTAssertEqual(reason, "wake_v1_no_vault")
                XCTAssertFalse(decrypted)
            }
        )

        let content = UNMutableNotificationContent()
        content.userInfo = ["kind": "wake_v1", "wake": "wake-v1"]
        let request = UNNotificationRequest(identifier: "wake-test", content: content, trigger: nil)
        processor.didReceive(request) { result in
            XCTAssertEqual(result.title, String(localized: "Vipi"))
            XCTAssertEqual(result.body, String(localized: "You have a new message."))
            XCTAssertEqual(result.categoryIdentifier, "")
            delivered.fulfill()
        }

        wait(for: [delivered, vaultTouched], timeout: 1.0)
    }
}
