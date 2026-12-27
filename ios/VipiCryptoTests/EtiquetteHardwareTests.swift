import Foundation
import LibSignalClient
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
        XCTAssertEqual(
            req.identifier,
            DeferredAlertScheduler.directNotificationIdentifier(account: account, peer: peer)
        )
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
        let expectedIdentifier = DeferredAlertScheduler.notificationIdentifier(
            account: account,
            conversationID: convID
        )
        addTeardownBlock {
            DeferredAlertScheduler.cancelForConversation(convID, account: account)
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

            DeferredAlertScheduler.cancelForDirect(account: account, peer: peer)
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
            XCTAssertEqual(result.body, NotificationTaxonomy.fallbackBody(for: .dmMessage))
            XCTAssertEqual(result.categoryIdentifier, VipiPushKind.dmMessage.rawValue)
            delivered.fulfill()
        }

        wait(for: [delivered, vaultTouched], timeout: 1.0)
    }

    // MARK: - 7. Audit Regression Hardware Suite (P0-2, P0-3, P0-4, P0-5, P1-1, P1-2, P1-4, P2-1, P2-3, P2-4)

    private struct SignalPairFixture {
        let alice: UUID
        let bob: UUID
        let root: URL
        let bobDir: URL
        let aliceVault: MessageVault
        let bobVault: MessageVault
        let aliceCore: MessagingCore
        let bobCore: MessagingCore
        let grant: NotificationGrant
    }

    private func makeSignalPair(
        nowMs: Int64,
        acceptOnBob: Bool = true
    ) throws -> SignalPairFixture {
        let alice = UUID()
        let bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(
            "etiquette-pair-" + UUID().uuidString)
        let aliceDir = root.appendingPathComponent("alice")
        let bobDir = root.appendingPathComponent("bob")
        let aliceVault = try MessageVault(account: alice, directory: aliceDir)
        let bobVault = try MessageVault(account: bob, directory: bobDir)
        addTeardownBlock {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)

        let bobPub = try bobCore.keys.publication(now: nowMs, count: 2)
        let req1 = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob,
            requestID: req1,
            response: ClaimedKeys(
                request_id: req1,
                user_id: bob,
                device_id: bobCore.device.id,
                signal_device_id: 1,
                registration_id: bobPub.registration_id,
                identity_key: bobPub.identity_key,
                signed: bobPub.signed,
                one_time: try XCTUnwrap(bobPub.one_time.first)
            )
        )

        let alicePub = try aliceCore.keys.publication(now: nowMs, count: 2)
        let req2 = UUID()
        _ = try bobCore.keys.establish(
            peer: alice,
            requestID: req2,
            response: ClaimedKeys(
                request_id: req2,
                user_id: alice,
                device_id: aliceCore.device.id,
                signal_device_id: 1,
                registration_id: alicePub.registration_id,
                identity_key: alicePub.identity_key,
                signed: alicePub.signed,
                one_time: try XCTUnwrap(alicePub.one_time.first)
            )
        )

        let consentDate = Date(timeIntervalSince1970: TimeInterval(nowMs - 60_000) / 1000.0)
        let consent = NotificationConsent(now: consentDate)
        try aliceVault.transaction {
            try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob)
        }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            if acceptOnBob {
                try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
            }
        }
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let grant = NotificationGrant(account: bob, epoch: consent.epoch, key: bobKey)
        return SignalPairFixture(
            alice: alice,
            bob: bob,
            root: root,
            bobDir: bobDir,
            aliceVault: aliceVault,
            bobVault: bobVault,
            aliceCore: aliceCore,
            bobCore: bobCore,
            grant: grant
        )
    }

    private func encryptRawDirectWire(
        from sender: UUID,
        senderVault: MessageVault,
        senderCore: MessagingCore,
        to recipient: UUID,
        recipientCore: MessagingCore,
        messageID: UUID,
        createdAtMs: Int64,
        rawPayloadObject: [String: Any],
        transportSilent: Bool
    ) throws -> RoutedMessage.Received {
        let clear = try JSONSerialization.data(withJSONObject: rawPayloadObject, options: [.sortedKeys])
        let remoteAddr = try ProtocolAddress(name: recipient.uuidString.lowercased(), deviceId: 1)
        let localAddr = try ProtocolAddress(name: sender.uuidString.lowercased(), deviceId: 1)
        let encrypted = try senderVault.transaction {
            try signalEncrypt(
                message: clear,
                for: remoteAddr,
                localAddress: localAddr,
                sessionStore: senderCore.store,
                identityStore: senderCore.store,
                context: NullContext()
            )
        }
        return RoutedMessage.Received(
            id: messageID,
            sender_id: sender,
            sender_device_id: senderCore.device.id,
            recipient_device_id: recipientCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: createdAtMs),
            cipher_type: Int(encrypted.messageType.rawValue),
            ciphertext: encrypted.serialize(),
            group_id: nil,
            group_epoch: nil,
            group_message_id: nil,
            group_kind: nil,
            accepted_at_ms: createdAtMs,
            silent: transportSilent
        )
    }

    private final class RecordingGroupsTransport: ChatTransport {
        struct CapturedCall {
            let method: String
            let path: String
            let body: Data?
        }

        private let lock = NSLock()
        private var calls: [CapturedCall] = []
        private let responder: (String, String, Data?) throws -> Data

        init(responder: @escaping (String, String, Data?) throws -> Data) {
            self.responder = responder
        }

        func request<T: Decodable>(
            _ method: String,
            _ path: String,
            body: Data?,
            device: DeviceCredential?,
            query: [String: String],
            as type: T.Type
        ) async throws -> T {
            _ = (device, query)
            lock.withLock {
                calls.append(CapturedCall(method: method, path: path, body: body))
            }
            let raw = try responder(method, path, body)
            return try JSONDecoder().decode(type, from: raw)
        }

        func allCalls() -> [CapturedCall] {
            lock.withLock { calls }
        }
    }

    func testGroupsV2WakeTimeDeferredBroadcastNotifiesAndUnarchivesEvenWithOuterSilentTrue() throws {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000) - 3_600_000
        let wakeNowMs = nowMs + 1_800_000
        let pair = try makeSignalPair(nowMs: nowMs, acceptOnBob: true)
        let aliceStore = GroupsStore(vault: pair.aliceVault)
        let bobStore = GroupsStore(vault: pair.bobVault)
        let aliceSK = GroupsV2SenderKeys(vault: pair.aliceVault, core: pair.aliceCore)
        let bobSK = GroupsV2SenderKeys(vault: pair.bobVault, core: pair.bobCore)
        _ = aliceStore

        let groupID = UUID()
        let aliceMember = GroupMember(
            user_id: pair.alice, display_name: "Alice", username: "alice_gv2",
            role: .owner, joined_epoch: 1, device_id: pair.aliceCore.device.id, chat_features_version: 1)
        let bobMember = GroupMember(
            user_id: pair.bob, display_name: "Bob", username: "bob_gv2",
            role: .member, joined_epoch: 1, device_id: pair.bobCore.device.id, chat_features_version: 1)
        let roster = GroupSnapshot(
            id: groupID, title: "Morning Team", epoch: 2, state: "active",
            members: [aliceMember, bobMember], invitations: [],
            protocol_version: 2, member_count: 2, max_members: 250)
        let approved = GroupApprovedRoster(
            group_id: groupID, revision: 1,
            members: [
                .init(user_id: pair.alice, role: .owner),
                .init(user_id: pair.bob, role: .member)
            ],
            epoch: 2)

        try LocalRoutineStore.saveSchedule(
            in: pair.bobVault,
            schedule: LocalRoutineSchedule(tz: "UTC", blocks: []),
            now: nowMs
        )
        try pair.bobVault.transaction {
            _ = try bobStore.saveInTransaction(roster)
            try bobStore.saveActiveIDsInTransaction([groupID])
            try pair.bobVault.put(
                "group-approved",
                groupID.uuidString.lowercased(),
                JSONEncoder().encode(approved)
            )
            try pair.bobVault.put(
                "group-preferences",
                groupID.uuidString.lowercased(),
                JSONEncoder().encode(GroupLocalPreferences(archived: true))
            )
        }

        // Distribute Alice's real LibSignal SenderKey to Bob.
        let ensured = try aliceSK.ensureLocalDistributionMessage(groupID: groupID, nowMs: nowMs)
        let sealed = try aliceSK.sealSKDMEnvelopes(
            groupID: groupID, epoch: 2, skdm: ensured.skdm,
            keyGeneration: ensured.meta.key_generation, recipients: [bobMember])
        let skdmItem = GroupIncoming(
            id: sealed.envelopes[0].id, sender_id: pair.alice, sender_device_id: pair.aliceCore.device.id,
            recipient_device_id: pair.bobCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs),
            cipher_type: sealed.envelopes[0].cipher_type, ciphertext: sealed.envelopes[0].ciphertext,
            group_id: groupID, group_epoch: 2, group_message_id: sealed.envelopes[0].id, group_kind: "skdm")
        _ = try bobSK.receivePairwiseSKDMEnvelope(skdmItem, nowMs: nowMs)

        // 1) Main-app GroupsV2BroadcastCodec wake-time ingest when outer item.silent == true.
        let msg1ID = UUID()
        let deferEtiquette = EtiquettePayload(
            mode: .defer, bucket: .custom, deliverAlertAtMs: wakeNowMs, targetTz: "UTC")
        let payload1 = GroupV2BroadcastPayload(
            messageID: msg1ID.uuidString.lowercased(),
            groupID: groupID.uuidString.lowercased(),
            senderID: pair.alice.uuidString.lowercased(),
            senderDeviceID: pair.aliceCore.device.id.uuidString.lowercased(),
            epoch: 2,
            membershipRevision: 1,
            createdAtMs: nowMs,
            text: "Standup notes ready",
            etiquetteJSON: deferEtiquette.canonicalJSONString)
        let clear1 = try payload1.encode()
        let enc1 = try aliceSK.encryptBroadcast(clear1, groupID: groupID, nowMs: nowMs)
        let broadcastItem1 = GroupBroadcastItem(
            seq: 1,
            message_id: msg1ID,
            sender_id: pair.alice,
            sender_device_id: pair.aliceCore.device.id,
            epoch: 2,
            kind: "message",
            cipher_type: enc1.cipherType,
            ciphertext: enc1.ciphertext,
            silent: true,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs),
            expires_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs + 86_400_000)
        )
        let decrypted1 = try bobSK.decryptBroadcast(enc1.ciphertext, from: pair.alice, groupID: groupID)
        let applied = try pair.bobVault.transaction {
            try GroupsV2BroadcastCodec.applyMessagePlaintextInTransaction(
                decrypted1, item: broadcastItem1, group: roster, store: bobStore, nowMs: wakeNowMs)
        }
        XCTAssertTrue(applied.inserted)
        XCTAssertNil(applied.0.silent, "Valid decoded v1 DEFER must not inherit permanent item.silent == true")
        XCTAssertNil(applied.0.heldUntilMs)
        XCTAssertFalse(try bobStore.preferences(groupID).archived)
        XCTAssertEqual(try bobStore.unread(groupID, account: pair.bob), 1)

        // 2) NSE NotificationGroupV2Envelope wake-time decryption when outer item.silent == true.
        try bobStore.updatePreferences(groupID) { $0.archived = true }
        let msg2ID = UUID()
        let payload2 = GroupV2BroadcastPayload(
            messageID: msg2ID.uuidString.lowercased(),
            groupID: groupID.uuidString.lowercased(),
            senderID: pair.alice.uuidString.lowercased(),
            senderDeviceID: pair.aliceCore.device.id.uuidString.lowercased(),
            epoch: 2,
            membershipRevision: 1,
            createdAtMs: nowMs + 1_000,
            text: "Good morning from NSE",
            etiquetteJSON: deferEtiquette.canonicalJSONString)
        let enc2 = try aliceSK.encryptBroadcast(try payload2.encode(), groupID: groupID, nowMs: nowMs + 1_000)
        let nseJSON = try JSONSerialization.data(withJSONObject: [
            "kind": "group_v2",
            "group_id": groupID.uuidString.lowercased(),
            "broadcast_id": msg2ID.uuidString.lowercased(),
            "seq": 2,
            "already_delivered": false,
            "accepted_at": Double(wakeNowMs) / 1000.0,
            "accepted_at_ms": wakeNowMs,
            "messages": [
                [
                    "id": UUID().uuidString.lowercased(),
                    "message_id": msg2ID.uuidString.lowercased(),
                    "seq": 2,
                    "epoch": 2,
                    "kind": "message",
                    "sender_id": pair.alice.uuidString.lowercased(),
                    "sender_device_id": pair.aliceCore.device.id.uuidString.lowercased(),
                    "sender_display_name": "Alice",
                    "cipher_type": NotificationGroupV2Envelope.senderKeyCipherType,
                    "ciphertext": enc2.ciphertext.base64EncodedString(),
                    "attachment_ids": [] as [String],
                    "created_at": RoutedMessage.formatISO8601UTC(epochMs: nowMs + 1_000),
                    "created_at_ms": nowMs + 1_000,
                    "expires_at": RoutedMessage.formatISO8601UTC(epochMs: wakeNowMs + 86_400_000),
                    "silent": true
                ]
            ]
        ])
        let nseEnvelope = try JSONDecoder().decode(NotificationGroupV2Envelope.self, from: nseJSON)
        let preview = try nseEnvelope.previewWithDropReason(
            grant: pair.grant,
            vault: pair.bobVault,
            device: pair.bobCore.device,
            nowMs: wakeNowMs,
            checkGrant: { pair.grant }
        )
        let card = try XCTUnwrap(preview.card, "dropReason=\(preview.dropReason ?? "nil")")
        XCTAssertEqual(card.title, "Morning Team")
        XCTAssertTrue(card.body.contains("Good morning from NSE"))
        XCTAssertFalse(try bobStore.preferences(groupID).archived)
    }

    func testDirectNamedBucketDeferHoldsAndUnknownFutureQuietVersionFailsClosedToSilent() throws {
        // 1_800_010_800_000 == 2027-01-15T03:00:00.000Z (3:00 AM UTC).
        let threeAmUtcMs: Int64 = 1_800_010_800_000
        let pair = try makeSignalPair(nowMs: threeAmUtcMs, acceptOnBob: true)
        let bobHistory = try ConversationHistory(vault: pair.bobVault)
        try LocalRoutineStore.saveSchedule(
            in: pair.bobVault,
            schedule: LocalRoutineSchedule(tz: "UTC", blocks: []),
            now: threeAmUtcMs
        )

        // 1) Named-bucket-only 1:1 DEFER (`deliver_alert_at_ms` omitted) MUST hold until tomorrow morning!
        let bucketMsgID = UUID()
        let bucketWire = try encryptRawDirectWire(
            from: pair.alice,
            senderVault: pair.aliceVault,
            senderCore: pair.aliceCore,
            to: pair.bob,
            recipientCore: pair.bobCore,
            messageID: bucketMsgID,
            createdAtMs: threeAmUtcMs,
            rawPayloadObject: [
                "version": 1,
                "id": bucketMsgID.uuidString.lowercased(),
                "sender": pair.alice.uuidString.lowercased(),
                "recipient": pair.bob.uuidString.lowercased(),
                "createdAt": threeAmUtcMs,
                "text": "Read tomorrow morning",
                "sender_device_id": pair.aliceCore.device.id.uuidString.lowercased(),
                "etiquette": [
                    "version": 1,
                    "mode": "defer",
                    "bucket": "tomorrow_morning"
                ]
            ],
            transportSilent: false
        )
        let bucketOutcome = try pair.bobCore.receiveIncoming(
            bucketWire, account: pair.bob, now: threeAmUtcMs, certNow: threeAmUtcMs)
        let savedBucket = try XCTUnwrap(bucketOutcome.chat)
        XCTAssertEqual(savedBucket.etiquette?.mode, .defer)
        XCTAssertEqual(savedBucket.etiquette?.bucket, .tomorrowMorning)
        XCTAssertNil(savedBucket.silent)
        let heldRelease = try XCTUnwrap(savedBucket.heldUntilMs)
        let resolvedSlot = EtiquetteSlotResolver.resolveBucket(
            bucket: .tomorrowMorning, nowMs: threeAmUtcMs, senderTz: "UTC",
            peerRoutineHint: nil, peerTimezoneId: "UTC"
        )
        XCTAssertEqual(heldRelease, resolvedSlot.deliverAlertAtMs)
        XCTAssertGreaterThan(heldRelease, threeAmUtcMs)
        let isHeld = try pair.bobVault.readTransaction {
            try EtiquetteHoldStore.isMessageHeldInTransaction(
                pair.bobVault,
                conversationKey: EtiquetteHoldStore.directConversationKey(pair.alice),
                messageID: bucketMsgID
            )
        }
        XCTAssertTrue(isHeld)
        XCTAssertEqual(try bobHistory.threads().first(where: { $0.peer == pair.alice })?.unread, 0)

        // Clear held state so subsequent message assertions isolate unread == 0 cleanly.
        try bobHistory.markRead(pair.alice)

        // 2) Unknown future version `{"version": 99, "mode": "future_quiet"}` with outer `silent == true`
        // MUST reject via decodeWire (`etiquette == nil`) and fail closed to `.silent`!
        let futureMsgID = UUID()
        let futureWire = try encryptRawDirectWire(
            from: pair.alice,
            senderVault: pair.aliceVault,
            senderCore: pair.aliceCore,
            to: pair.bob,
            recipientCore: pair.bobCore,
            messageID: futureMsgID,
            createdAtMs: threeAmUtcMs + 2_000,
            rawPayloadObject: [
                "version": 1,
                "id": futureMsgID.uuidString.lowercased(),
                "sender": pair.alice.uuidString.lowercased(),
                "recipient": pair.bob.uuidString.lowercased(),
                "createdAt": threeAmUtcMs + 2_000,
                "text": "Future v99 quiet note",
                "sender_device_id": pair.aliceCore.device.id.uuidString.lowercased(),
                "etiquette": [
                    "version": 99,
                    "mode": "future_quiet"
                ]
            ],
            transportSilent: true
        )
        let futureOutcome = try pair.bobCore.receiveIncoming(
            futureWire, account: pair.bob, now: threeAmUtcMs + 2_000, certNow: threeAmUtcMs + 2_000)
        let savedFuture = try XCTUnwrap(futureOutcome.chat)
        XCTAssertNil(savedFuture.etiquette)
        XCTAssertEqual(savedFuture.silent, true)
        XCTAssertNil(savedFuture.heldUntilMs)
        XCTAssertEqual(try bobHistory.threads().first(where: { $0.peer == pair.alice })?.unread, 0)

        // 3) Malformed empty defer (`bucket == nil && deliver_alert_at_ms == nil`) with outer `silent == true`
        // MUST also reject via decodeWire and fail closed to `.silent`.
        let emptyDeferID = UUID()
        let emptyDeferWire = try encryptRawDirectWire(
            from: pair.alice,
            senderVault: pair.aliceVault,
            senderCore: pair.aliceCore,
            to: pair.bob,
            recipientCore: pair.bobCore,
            messageID: emptyDeferID,
            createdAtMs: threeAmUtcMs + 4_000,
            rawPayloadObject: [
                "version": 1,
                "id": emptyDeferID.uuidString.lowercased(),
                "sender": pair.alice.uuidString.lowercased(),
                "recipient": pair.bob.uuidString.lowercased(),
                "createdAt": threeAmUtcMs + 4_000,
                "text": "Malformed empty defer",
                "sender_device_id": pair.aliceCore.device.id.uuidString.lowercased(),
                "etiquette": [
                    "version": 1,
                    "mode": "defer"
                ]
            ],
            transportSilent: true
        )
        let emptyOutcome = try pair.bobCore.receiveIncoming(
            emptyDeferWire, account: pair.bob, now: threeAmUtcMs + 4_000, certNow: threeAmUtcMs + 4_000)
        let savedEmpty = try XCTUnwrap(emptyOutcome.chat)
        XCTAssertNil(savedEmpty.etiquette)
        XCTAssertEqual(savedEmpty.silent, true)
        XCTAssertEqual(try bobHistory.threads().first(where: { $0.peer == pair.alice })?.unread, 0)
    }

    func testConversationDeleteAndGroupLeaveCancelPendingDeferredAlertsAndPurgeDepartedGroup() async throws {
        let (vaultA, accountA, _) = try makeVault()
        let accountB = UUID()
        let peer = UUID()
        let activeGroupID = UUID()
        let departedGroupID = UUID()
        let center = RecordingDeferredAlertCenter()
        let t0: Int64 = 1_800_000_000_000
        let releaseAt: Int64 = t0 + 3_600_000
        let nowDate = Date(timeIntervalSince1970: TimeInterval(t0) / 1000.0)

        // 1) Multi-account identifier isolation (P2-4): accountA and accountB never collide on same peer.
        let convID = DeferredAlertScheduler.conversationIdentifier(scope: "direct", targetID: peer)
        let idA = await DeferredAlertScheduler.scheduleRelease(
            account: accountA, conversationID: convID, scope: "direct", targetID: peer,
            releaseAtMs: releaseAt, heldCount: 1, now: nowDate, center: center)
        let idB = await DeferredAlertScheduler.scheduleRelease(
            account: accountB, conversationID: convID, scope: "direct", targetID: peer,
            releaseAtMs: releaseAt, heldCount: 2, now: nowDate, center: center)
        XCTAssertNotEqual(idA, idB)
        XCTAssertEqual(center.allPending().count, 2)

        DeferredAlertScheduler.cancelForDirect(account: accountA, peer: peer, center: center)
        XCTAssertEqual(center.allPending().map(\.identifier), [try XCTUnwrap(idB)])

        // 2) Real 1:1 conversation deletion wipes held records and cancels local notification (P0-4).
        _ = try ConversationHistory(vault: vaultA)
        let heldDM = makeStoredChat(
            sender: peer, recipient: accountA, text: "Delete me before release",
            createdAt: t0, heldUntilMs: releaseAt)
        try vaultA.transaction {
            try persistIncomingInTransaction(vaultA, heldDM, heldReleaseAtMs: releaseAt, nowMs: t0)
        }
        addTeardownBlock {
            DeferredAlertScheduler.cancelForDirect(account: accountA, peer: peer)
            DeferredAlertScheduler.cancelForGroup(account: accountA, groupID: departedGroupID)
        }
        _ = await DeferredAlertScheduler.scheduleRelease(
            account: accountA, conversationID: convID, scope: "direct", targetID: peer,
            releaseAtMs: releaseAt, heldCount: 1, now: Date())
        _ = try MessageRequests.deleteConversation(vaultA, peer: peer)
        let hasDirectHeldAfterDelete = try vaultA.readTransaction {
            try EtiquetteHoldStore.hasHeldMessagesInTransaction(
                vaultA, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
        }
        XCTAssertFalse(hasDirectHeldAfterDelete)
        let sysPendingDirect = await SystemDeferredAlertNotificationCenter().pendingRequestIdentifiers(
            withPrefix: DeferredAlertScheduler.accountIdentifierPrefix(for: accountA))
        XCTAssertFalse(
            sysPendingDirect.contains(
                DeferredAlertScheduler.directNotificationIdentifier(account: accountA, peer: peer)
            )
        )

        // 3) Single-message delete updates EtiquetteHoldStore (P2-1) & departed group purges fail-closed (P0-4).
        let store = GroupsStore(vault: vaultA)
        let selfMember = GroupMember(
            user_id: accountA, display_name: "Self", username: "self_u",
            role: .member, joined_epoch: 1, device_id: UUID())
        let otherMember = GroupMember(
            user_id: peer, display_name: "Other", username: "other_u",
            role: .owner, joined_epoch: 1, device_id: UUID())
        let departedSnapshot = GroupSnapshot(
            id: departedGroupID, title: "Departed Group", epoch: 2, state: "active",
            members: [otherMember, selfMember], invitations: [], protocol_version: 2)
        let m1 = UUID()
        let m2 = UUID()
        try vaultA.transaction {
            _ = try store.saveInTransaction(departedSnapshot)
            try store.saveActiveIDsInTransaction([activeGroupID, departedGroupID])
            _ = try EtiquetteHoldStore.recordHeldInTransaction(
                vaultA, scope: .group, targetID: departedGroupID,
                messageID: m1, releaseAtMs: t0 + 1_800_000, nowMs: t0)
            _ = try EtiquetteHoldStore.recordHeldInTransaction(
                vaultA, scope: .group, targetID: departedGroupID,
                messageID: m2, releaseAtMs: releaseAt, nowMs: t0)
        }
        let afterSingleDelete = try vaultA.transaction {
            try store.deleteMessageInTransaction(departedGroupID, id: m1)
        }
        XCTAssertEqual(afterSingleDelete?.heldCount, 1)
        XCTAssertEqual(afterSingleDelete?.earliestReleaseAtMs, releaseAt)

        // User leaves departedGroupID (`group-active` no longer includes departedGroupID) + cancelForGroup.
        let groupConvID = DeferredAlertScheduler.conversationIdentifier(scope: "group", targetID: departedGroupID)
        _ = await DeferredAlertScheduler.scheduleRelease(
            account: accountA, conversationID: groupConvID, scope: "group", targetID: departedGroupID,
            releaseAtMs: releaseAt, heldCount: 1, now: nowDate, center: center)
        try store.saveActiveIDs([activeGroupID])
        DeferredAlertScheduler.cancelForGroup(account: accountA, groupID: departedGroupID, center: center)
        XCTAssertFalse(
            center.allPending().map(\.identifier).contains(
                DeferredAlertScheduler.groupNotificationIdentifier(account: accountA, groupID: departedGroupID)
            )
        )

        // Advancing clock past releaseAt MUST fail-closed purge held alerts for departedGroupID with 0 batches!
        let batches = try vaultA.transaction {
            try EtiquetteHoldStore.reconcileDueReleasesInTransaction(vaultA, nowMs: releaseAt + 5_000)
        }
        XCTAssertTrue(batches.isEmpty)
        let stillHasDepartedHeld = try vaultA.readTransaction {
            try EtiquetteHoldStore.hasHeldMessagesInTransaction(
                vaultA, conversationKey: EtiquetteHoldStore.groupConversationKey(departedGroupID))
        }
        XCTAssertFalse(stillHasDepartedHeld)
    }

    @MainActor
    func testWakeV1PushDetectionAcceptsHyphenUnderscoreAndWakeVersionKeys() async throws {
        let validPayloads: [[AnyHashable: Any]] = [
            ["kind": "wake-v1"],
            ["kind": "wake_v1"],
            ["kind": "deferred_wake"],
            ["kind": "wake"],
            ["wake_version": "wake-v1"],
            ["wake": "wake-v1"],
            ["urgency": "wake-v1"],
            ["urgency": "deferred_wake"]
        ]
        for payload in validPayloads {
            XCTAssertTrue(PushNotifications.isWakeV1Push(payload), "Expected wake-v1 match for \(payload)")
            XCTAssertTrue(DeferredAlertScheduler.isWakeV1Push(payload))
        }
        for nonWake: [AnyHashable: Any] in [[:], ["kind": "inbox_changed"], ["kind": "other", "urgency": "normal"]] {
            XCTAssertFalse(PushNotifications.isWakeV1Push(nonWake))
        }

        // 1) NSE delivers privacy-safe generic fallback without opening vault for hyphenated & wake_version keys.
        final class WakeTestCapture: @unchecked Sendable {
            private let lock = NSLock()
            private var _outcome: NotificationServiceProcessor.FinishOutcome?
            private var _touchedVault = false
            func markVaultTouched() { lock.withLock { _touchedVault = true } }
            func setOutcome(_ outcome: NotificationServiceProcessor.FinishOutcome) {
                lock.withLock { _outcome = outcome }
            }
            var touchedVault: Bool { lock.withLock { _touchedVault } }
            var outcome: NotificationServiceProcessor.FinishOutcome? { lock.withLock { _outcome } }
        }
        for nsePayload in [["kind": "wake-v1"], ["wake_version": "wake-v1"], ["urgency": "deferred_wake"]] {
            let capture = WakeTestCapture()
            let processor = NotificationServiceProcessor(
                grantProvider: {
                    capture.markVaultTouched()
                    return nil
                },
                onFinish: { outcome, _, _, _ in capture.setOutcome(outcome) }
            )
            let content = UNMutableNotificationContent()
            content.userInfo = nsePayload
            let req = UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
            let delivered: (title: String, body: String) = await withCheckedContinuation { cont in
                processor.didReceive(req) { cont.resume(returning: ($0.title, $0.body)) }
            }
            XCTAssertFalse(capture.touchedVault)
            XCTAssertEqual(capture.outcome, .wakeFallback)
            XCTAssertEqual(delivered.title, String(localized: "Vipi"))
            XCTAssertEqual(delivered.body, NotificationTaxonomy.fallbackBody(for: .dmMessage))
        }

        // 2) Background push (`didReceiveRemoteNotification`) triggers `backgroundInboxSync` for all wake-v1 keys.
        var syncCalls = 0
        let delegate = VipiAppDelegate(
            backgroundInboxSync: {
                syncCalls += 1
                return .newData
            },
            applicationStateProvider: { .background }
        )
        for bgPayload in [["kind": "wake-v1"], ["wake_version": "wake-v1"], ["urgency": "deferred_wake"]] {
            let fetchResult = await delegate.application(UIApplication.shared, didReceiveRemoteNotification: bgPayload)
            XCTAssertEqual(fetchResult, .newData)
        }
        XCTAssertEqual(syncCalls, 3)

        // 3) Banner tap extracts wake-v1 across drift keys and opens Inbox presentation.
        PushNotifications.shared.clearInboxPresentation(clearDeliveredAndBadge: false)
        defer { PushNotifications.shared.clearInboxPresentation(clearDeliveredAndBadge: false) }
        for tapPayload in [["kind": "wake-v1"], ["wake_version": "wake-v1"]] {
            PushNotifications.shared.clearInboxPresentation(clearDeliveredAndBadge: false)
            let extracted = VipiAppDelegate.NotificationResponsePayload.extract(
                userInfo: tapPayload,
                actionIdentifier: UNNotificationDefaultActionIdentifier,
                originalTitle: "Vipi",
                replyText: nil
            )
            await delegate.handleNotificationResponsePayload(extracted)
            XCTAssertNotNil(
                PushNotifications.shared.inboxPresentation,
                "Banner tap must open Inbox for \(tapPayload)"
            )
        }
    }

    func testMutedChatDeferHoldsUnreadAndUnmuteRearmsDeferredAlert() async throws {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let releaseAtMs = nowMs + 3_600_000
        let pair = try makeSignalPair(nowMs: nowMs, acceptOnBob: true)
        let bobHistory = try ConversationHistory(vault: pair.bobVault)
        let center = RecordingDeferredAlertCenter()
        let nowDate = Date(timeIntervalSince1970: TimeInterval(nowMs) / 1000.0)

        try LocalRoutineStore.saveSchedule(
            in: pair.bobVault,
            schedule: LocalRoutineSchedule(tz: "UTC", blocks: []),
            now: nowMs
        )
        try ChatListPreferencesStore.updateDirect(pair.bobVault, peer: pair.alice) {
            $0.muted = true
            $0.archived = true
        }

        // 1) Deferred DM arriving while muted MUST still enter EtiquetteHoldStore (unread == 0, OS alarm unarmed).
        let deferMsgID = UUID()
        let routed = try pair.aliceCore.queue(
            id: deferMsgID,
            peer: pair.bob,
            text: "Hold while muted",
            createdAt: nowMs,
            now: nowMs,
            etiquette: EtiquettePayload(mode: .defer, bucket: .custom, deliverAlertAtMs: releaseAtMs, targetTz: "UTC")
        )
        let wire = RoutedMessage.Received(
            id: deferMsgID,
            sender_id: pair.alice,
            sender_device_id: pair.aliceCore.device.id,
            recipient_device_id: pair.bobCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs),
            cipher_type: routed.envelope.type,
            ciphertext: routed.envelope.ciphertext,
            group_id: nil,
            group_epoch: nil,
            group_message_id: nil,
            group_kind: nil,
            accepted_at_ms: nowMs,
            silent: routed.silent
        )
        _ = try pair.bobCore.receiveIncoming(wire, account: pair.bob, now: nowMs, certNow: nowMs)

        let convKey = EtiquetteHoldStore.directConversationKey(pair.alice)
        let heldWhileMuted = try pair.bobVault.readTransaction {
            try EtiquetteHoldStore.metaInTransaction(pair.bobVault, conversationKey: convKey)
        }
        XCTAssertEqual(heldWhileMuted?.heldCount, 1)
        XCTAssertEqual(heldWhileMuted?.earliestReleaseAtMs, releaseAtMs)
        XCTAssertEqual(try bobHistory.threads().first(where: { $0.peer == pair.alice })?.unread, 0)

        let armedWhileMuted = await EtiquetteHoldStore.rearmIfUnmutedWithHeldMessages(
            pair.bobVault, scope: .direct, targetID: pair.alice, now: nowDate, center: center)
        XCTAssertNil(armedWhileMuted)
        XCTAssertTrue(center.allPending().isEmpty)

        // 2) Unmuting before releaseAtMs MUST re-arm DeferredAlertScheduler (P1-4)!
        try ChatListPreferencesStore.updateDirect(pair.bobVault, peer: pair.alice) { $0.muted = false }
        let rearmedID = await EtiquetteHoldStore.rearmIfUnmutedWithHeldMessages(
            pair.bobVault, scope: .direct, targetID: pair.alice, now: nowDate, center: center)
        XCTAssertEqual(
            rearmedID,
            DeferredAlertScheduler.directNotificationIdentifier(account: pair.bob, peer: pair.alice)
        )
        XCTAssertEqual(center.allPending().count, 1)

        // 3) At releaseAtMs, unread reveals (== 1), archived thread unarchives, and shouldNotify == true.
        let released = try pair.bobVault.transaction {
            try EtiquetteHoldStore.reconcileDueReleasesInTransaction(pair.bobVault, nowMs: releaseAtMs)
        }
        XCTAssertEqual(released.count, 1)
        XCTAssertEqual(released[0].releasedCount, 1)
        XCTAssertTrue(released[0].shouldNotify)
        XCTAssertEqual(try bobHistory.threads().first(where: { $0.peer == pair.alice })?.unread, 1)
        let unarchived = try pair.bobVault.readTransaction {
            try ChatListPreferencesStore.loadDirectInTransaction(pair.bobVault, peer: pair.alice).archived
        }
        XCTAssertFalse(unarchived)

        // 4) Untrusted request peer SILENT & DEFER + Inbound Guest Self-Account Gate (P1-1 & P1-2).
        let unacceptedPair = try makeSignalPair(nowMs: nowMs, acceptOnBob: false)
        let unacceptedHistory = try ConversationHistory(vault: unacceptedPair.bobVault)

        let reqSilentID = UUID()
        let reqSilentRouted = try unacceptedPair.aliceCore.queue(
            id: reqSilentID, peer: unacceptedPair.bob, text: "Quiet request",
            createdAt: nowMs + 1_000, now: nowMs + 1_000,
            silent: true, etiquette: EtiquettePayload(mode: .silent))
        let reqSilentWire = RoutedMessage.Received(
            id: reqSilentID, sender_id: unacceptedPair.alice,
            sender_device_id: unacceptedPair.aliceCore.device.id,
            recipient_device_id: unacceptedPair.bobCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs + 1_000),
            cipher_type: reqSilentRouted.envelope.type, ciphertext: reqSilentRouted.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil,
            accepted_at_ms: nowMs + 1_000, silent: true)
        let reqSilentOut = try unacceptedPair.bobCore.receiveIncoming(
            reqSilentWire, account: unacceptedPair.bob, now: nowMs + 1_000, certNow: nowMs + 1_000)
        XCTAssertEqual(reqSilentOut.chat?.silent, true)
        XCTAssertEqual(
            try unacceptedHistory.threads().first(where: { $0.peer == unacceptedPair.alice })?.unread,
            0
        )

        let reqDeferID = UUID()
        let reqDeferRouted = try unacceptedPair.aliceCore.queue(
            id: reqDeferID, peer: unacceptedPair.bob, text: "Deferred request",
            createdAt: nowMs + 2_000, now: nowMs + 2_000,
            etiquette: EtiquettePayload(mode: .defer, bucket: .custom, deliverAlertAtMs: releaseAtMs, targetTz: "UTC"))
        let reqDeferWire = RoutedMessage.Received(
            id: reqDeferID, sender_id: unacceptedPair.alice,
            sender_device_id: unacceptedPair.aliceCore.device.id,
            recipient_device_id: unacceptedPair.bobCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs + 2_000),
            cipher_type: reqDeferRouted.envelope.type, ciphertext: reqDeferRouted.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil,
            accepted_at_ms: nowMs + 2_000, silent: false)
        _ = try unacceptedPair.bobCore.receiveIncoming(
            reqDeferWire, account: unacceptedPair.bob, now: nowMs + 2_000, certNow: nowMs + 2_000)
        let reqIsHeld = try unacceptedPair.bobVault.readTransaction {
            try EtiquetteHoldStore.isMessageHeldInTransaction(
                unacceptedPair.bobVault,
                conversationKey: EtiquetteHoldStore.directConversationKey(unacceptedPair.alice),
                messageID: reqDeferID
            )
        }
        XCTAssertTrue(reqIsHeld)

        // Inbound Guest Self-Account Gate (P1-1): guest receiver must reject piggybacked peer `routine_hint`.
        let guestPair = try makeSignalPair(nowMs: nowMs + 5_000, acceptOnBob: true)
        try LocalRoutineStore.saveSchedule(
            in: guestPair.aliceVault,
            schedule: LocalRoutineSchedule(
                tz: "America/New_York",
                blocks: [
                    LocalRoutineBlock(
                        id: "downtime", kind: .downtime, zone: .sleeping, vibe: .quiet,
                        days: WeekdayMask.allDays, startMin: 1320, endMin: 420)
                ],
                shareRoutineHint: true
            ),
            now: nowMs + 5_000
        )
        try guestPair.aliceVault.transaction {
            try guestPair.aliceVault.put(
                "peer-device",
                guestPair.bob.uuidString.lowercased(),
                Data(guestPair.bobCore.device.id.uuidString.lowercased().utf8)
            )
        }
        let guestBoundID = UUID()
        let guestBoundRouted = try guestPair.aliceCore.queue(
            id: guestBoundID, peer: guestPair.bob, text: "Routine hint to guest receiver",
            createdAt: nowMs + 6_000, now: nowMs + 6_000)
        let guestBoundWire = RoutedMessage.Received(
            id: guestBoundID, sender_id: guestPair.alice,
            sender_device_id: guestPair.aliceCore.device.id,
            recipient_device_id: guestPair.bobCore.device.id,
            created_at: RoutedMessage.formatISO8601UTC(epochMs: nowMs + 6_000),
            cipher_type: guestBoundRouted.envelope.type, ciphertext: guestBoundRouted.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil,
            accepted_at_ms: nowMs + 6_000, silent: false)
        _ = try guestPair.bobCore.receiveIncoming(
            guestBoundWire,
            account: guestPair.bob,
            now: nowMs + 6_000,
            certNow: nowMs + 6_000,
            isGuestAccount: true
        )
        let leakedHintOnGuest = try guestPair.bobVault.readTransaction {
            try LocalRoutineStore.storedPeerHintInTransaction(guestPair.bobVault, peer: guestPair.alice)
        }
        XCTAssertNil(leakedHintOnGuest, "Guest own account must never accept inbound routine_hint")
    }

    @MainActor
    func testGroupsV2ApiWakeBucketUsesExactIntegerMillisecondISO8601UTC() async throws {
        let groupID = UUID()
        let device = try DeviceCredential.generate()
        let transport = RecordingGroupsTransport { _, _, body in
            let reqJSON = try XCTUnwrap(
                body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }
            )
            let msgID = try XCTUnwrap(reqJSON["message_id"] as? String)
            let createdAt = (reqJSON["created_at"] as? String) ?? "2027-01-15T00:00:00.000Z"
            return try JSONSerialization.data(withJSONObject: [
                "group_id": groupID.uuidString.lowercased(),
                "seq": 1,
                "message_id": msgID,
                "epoch": 2,
                "kind": "message",
                "created_at": createdAt,
                "expires_at": "2027-01-22T00:00:00.000Z",
                "admitted": true
            ])
        }
        let api = GroupsAPI(transport: transport, device: device)

        // Verify all 000...999 sub-second ms values against exact integer formatter (zero IEEE-754 drift).
        let baseEpochSecMs: Int64 = 1_800_000_000_000
        for ms in Int64(0)...Int64(999) {
            let ts = baseEpochSecMs + ms
            let formatted = GroupsAPI.iso8601String(ms: ts)
            let expectedSuffix = String(format: ".%03lldZ", ms)
            XCTAssertTrue(formatted.hasSuffix(expectedSuffix), "Drift at ms=\(ms): \(formatted)")
            XCTAssertEqual(formatted, RoutedMessage.formatISO8601UTC(epochMs: ts))
        }

        // Verify `GroupsAPI.sendBroadcast` JSON wire body carries exact integer-ms `wake_bucket_at` & `created_at`.
        let createdAtMs: Int64 = 1_800_000_123_789
        let wakeBucketAtMs: Int64 = 1_800_001_800_999
        let msgID = UUID()
        let receipt = try await api.sendBroadcast(
            groupID: groupID,
            GroupBroadcastRequest(
                messageID: msgID,
                expectedEpoch: 2,
                ciphertext: Data(repeating: 0x42, count: 48),
                silent: false,
                wakeBucketAtMs: wakeBucketAtMs,
                createdAtMs: createdAtMs
            )
        )
        XCTAssertTrue(receipt.admitted)
        let captured = try XCTUnwrap(transport.allCalls().last?.body)
        let wireJSON = try XCTUnwrap(try JSONSerialization.jsonObject(with: captured) as? [String: Any])
        XCTAssertEqual(
            wireJSON["wake_bucket_at"] as? String,
            RoutedMessage.formatISO8601UTC(epochMs: wakeBucketAtMs)
        )
        XCTAssertEqual(
            wireJSON["created_at"] as? String,
            RoutedMessage.formatISO8601UTC(epochMs: createdAtMs)
        )
    }
}
