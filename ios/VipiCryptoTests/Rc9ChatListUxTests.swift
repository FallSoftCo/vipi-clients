import Foundation
import LibSignalClient
import UserNotifications
import VipiCore
import XCTest
import os
@testable import Vipi

private final class Rc9MockURLProtocol: URLProtocol {
    struct MockResponse: Sendable {
        let statusCode: Int
        let body: Data
    }

    final class State: @unchecked Sendable {
        private let lock = NSLock()
        private var handler: (@Sendable (URLRequest) -> MockResponse)?

        func set(_ handler: (@Sendable (URLRequest) -> MockResponse)?) {
            lock.withLock { self.handler = handler }
        }

        func handle(_ request: URLRequest) -> MockResponse {
            let current = lock.withLock { handler }
            return current?(request) ?? MockResponse(statusCode: 500, body: Data())
        }
    }

    static let state = State()
    private let cancelLock = NSLock()
    private var cancelled = false

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let spec = Self.state.handle(request)
        let url = request.url ?? NotificationServiceProcessor.defaultEndpoint
        let response = HTTPURLResponse(
            url: url, statusCode: spec.statusCode, httpVersion: "HTTP/1.1",
            headerFields: ["Content-Type": "application/json"])!
        let isCancelled = cancelLock.withLock { cancelled }
        guard !isCancelled else { return }
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        if !spec.body.isEmpty {
            client?.urlProtocol(self, didLoad: spec.body)
        }
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {
        cancelLock.withLock { cancelled = true }
    }
}

final class Rc9ChatListUxTests: XCTestCase {
    private struct PairFixture {
        let alice: UUID
        let bob: UUID
        let root: URL
        let bobDir: URL
        let aliceVault: MessageVault
        let bobVault: MessageVault
        let aliceCore: MessagingCore
        let bobCore: MessagingCore
        let grant: NotificationGrant

        func cleanup() {
            try? aliceVault.close()
            try? bobVault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + alice.uuidString.lowercased())
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }
    }

    private func makeFixture(acceptOnBob: Bool = true) throws -> PairFixture {
        let alice = UUID(), bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc9-chatlist-\(UUID())")
        let aliceDir = root.appendingPathComponent("alice")
        let bobDir = root.appendingPathComponent("bob")
        let aliceVault = try MessageVault(account: alice, directory: aliceDir)
        let bobVault = try MessageVault(account: bob, directory: bobDir)
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobPub = try bobCore.keys.publication(now: now, count: 1)
        let req1 = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: req1,
            response: ClaimedKeys(
                request_id: req1, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: try XCTUnwrap(bobPub.one_time.first)))

        let alicePub = try aliceCore.keys.publication(now: now, count: 1)
        let req2 = UUID()
        _ = try bobCore.keys.establish(
            peer: alice, requestID: req2,
            response: ClaimedKeys(
                request_id: req2, user_id: alice, device_id: aliceCore.device.id, signal_device_id: 1,
                registration_id: alicePub.registration_id, identity_key: alicePub.identity_key,
                signed: alicePub.signed, one_time: try XCTUnwrap(alicePub.one_time.first)))

        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -5))
        try aliceVault.transaction { try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob) }
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            if acceptOnBob {
                try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice)
            }
        }
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let grant = NotificationGrant(account: bob, epoch: consent.epoch, key: bobKey)
        return PairFixture(
            alice: alice, bob: bob, root: root, bobDir: bobDir,
            aliceVault: aliceVault, bobVault: bobVault, aliceCore: aliceCore, bobCore: bobCore,
            grant: grant)
    }

    private func makeSessionFactory() -> @Sendable () -> URLSession {
        {
            let config = URLSessionConfiguration.ephemeral
            config.httpShouldSetCookies = false
            config.urlCache = nil
            config.protocolClasses = [Rc9MockURLProtocol.self]
            return URLSession(
                configuration: config,
                delegate: NotificationServiceRefuseRedirects(),
                delegateQueue: nil
            )
        }
    }

    private func makeRequest(ticket: String = String(repeating: "c", count: 96)) -> UNNotificationRequest {
        let content = UNMutableNotificationContent()
        content.title = "Vipi"
        content.body = "You have a new message."
        content.sound = .default
        content.userInfo = ["kind": "inbox_changed", "preview": ticket]
        return UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
    }

    private struct DeliveredPayload: Sendable {
        let title: String
        let body: String
        let hasSound: Bool
        let interruptionLevel: UNNotificationInterruptionLevel
        let badge: Int?
        let categoryIdentifier: String
    }

    private func deliver(
        _ processor: NotificationServiceProcessor,
        request: UNNotificationRequest
    ) async -> DeliveredPayload {
        await withCheckedContinuation { continuation in
            let once = OSAllocatedUnfairLock(initialState: false)
            processor.didReceive(request) { content in
                let shouldResume = once.withLock { done -> Bool in
                    guard !done else { return false }
                    done = true
                    return true
                }
                if shouldResume {
                    continuation.resume(
                        returning: DeliveredPayload(
                            title: content.title,
                            body: content.body,
                            hasSound: content.sound != nil,
                            interruptionLevel: content.interruptionLevel,
                            badge: content.badge?.intValue,
                            categoryIdentifier: content.categoryIdentifier
                        )
                    )
                }
            }
        }
    }

    private func makeDirectEnvelopeJSON(
        routed: RoutedMessage, peer: UUID, displayName: String, acceptedAt: Double
    ) throws -> Data {
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let createdAt = iso.string(from: Date(timeIntervalSince1970: Double(routed.envelope.createdAt) / 1000.0))
        let payload: [String: Any] = [
            "id": routed.envelope.id.uuidString.lowercased(),
            "peer": peer.uuidString.lowercased(),
            "display_name": displayName,
            "accepted_at": acceptedAt,
            "messages": [
                [
                    "id": routed.envelope.id.uuidString.lowercased(),
                    "sender_id": peer.uuidString.lowercased(),
                    "sender_device_id": routed.senderDevice.uuidString.lowercased(),
                    "recipient_device_id": routed.recipientDevice.uuidString.lowercased(),
                    "created_at": createdAt,
                    "cipher_type": routed.envelope.type,
                    "ciphertext": routed.envelope.ciphertext.base64EncodedString()
                ]
            ]
        ]
        return try JSONSerialization.data(withJSONObject: payload)
    }

    private func loadCanonicalVectors() throws -> [String: Any] {
        let bundle = Bundle(for: Self.self)
        let url = try XCTUnwrap(
            bundle.url(forResource: "chat-list-prefs-v1", withExtension: "json"),
            "chat-list-prefs-v1.json must be bundled in VipiCryptoTests resources"
        )
        return try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
    }

    // MARK: - 1. Canonical Shared Contract (`qa/protocol/chat-list-prefs-v1.json`)

    func testCanonicalChatListVectorsAllPass() throws {
        let root = try loadCanonicalVectors()
        XCTAssertEqual(root["max_pinned"] as? Int, ChatListRules.maxPinned)
        XCTAssertEqual(root["unpin_on_archive"] as? Bool, ChatListRules.unpinOnArchive)
        XCTAssertEqual(root["dm_vault_kind"] as? String, ChatListRules.dmVaultKind)

        let filterModes = try XCTUnwrap(root["filter_modes"] as? [String])
        XCTAssertEqual(filterModes, ChatListFilterMode.allCases.map(\.rawValue))

        // Pin cases
        let pinCases = try XCTUnwrap(root["pin_cases"] as? [[String: Any]])
        XCTAssertFalse(pinCases.isEmpty)
        for tc in pinCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let existing = try XCTUnwrap(tc["existing_pinned"] as? Int)
            let alreadyPinned = try XCTUnwrap(tc["already_pinned"] as? Bool)
            let archived = try XCTUnwrap(tc["archived"] as? Bool)
            let expectedAllowed = try XCTUnwrap(tc["allowed"] as? Bool)
            let expectedReason = try XCTUnwrap(tc["reason"] as? String)
            let decision = ChatListRules.pinDecision(
                existingPinned: existing, alreadyPinned: alreadyPinned, archived: archived)
            XCTAssertEqual(decision != .pinLimitReached, expectedAllowed, name)
            XCTAssertEqual(decision.rawValue, expectedReason, name)

            if archived && expectedAllowed {
                var prefs = ChatListPrefs(archived: true)
                let applied = ChatListRules.applyPinToggle(to: &prefs, existingPinned: existing, nowMs: 1_234)
                XCTAssertEqual(applied, .unarchiveAndPin, name)
                XCTAssertFalse(prefs.archived, name)
                XCTAssertEqual(prefs.pinned_at_ms, 1_234, name)
            }
        }

        // Unpin on archive
        var pinnedPrefs = ChatListPrefs(pinned_at_ms: 999)
        ChatListRules.applyArchive(to: &pinnedPrefs, archived: true)
        XCTAssertTrue(pinnedPrefs.archived)
        XCTAssertNil(pinnedPrefs.pinned_at_ms)

        // Sort cases
        let sortCases = try XCTUnwrap(root["sort_cases"] as? [[String: Any]])
        XCTAssertFalse(sortCases.isEmpty)
        for tc in sortCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let rawItems = try XCTUnwrap(tc["items"] as? [[String: Any]])
            let items = try rawItems.map { raw -> ChatListRules.SortableItem in
                ChatListRules.SortableItem(
                    key: try XCTUnwrap(raw["key"] as? String),
                    timestampMs: (raw["timestamp_ms"] as? NSNumber)?.int64Value ?? 0,
                    pinnedAtMs: (raw["pinned_at_ms"] as? NSNumber)?.int64Value,
                    archived: try XCTUnwrap(raw["archived"] as? Bool)
                )
            }
            let result = ChatListRules.partitionAndSort(items)
            XCTAssertEqual(result.main.map(\.key), tc["expected_main_keys"] as? [String], name)
            XCTAssertEqual(result.archived.map(\.key), tc["expected_archived_keys"] as? [String], name)
        }

        // Auto-unarchive cases
        let autoCases = try XCTUnwrap(root["auto_unarchive_cases"] as? [[String: Any]])
        XCTAssertFalse(autoCases.isEmpty)
        for tc in autoCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let archived = try XCTUnwrap(tc["archived"] as? Bool)
            let unarchive = ChatListRules.shouldAutoUnarchive(
                archived: archived,
                isIncoming: try XCTUnwrap(tc["is_incoming"] as? Bool),
                isNewMessage: try XCTUnwrap(tc["is_new_message"] as? Bool),
                isSilent: try XCTUnwrap(tc["is_silent"] as? Bool),
                isMuted: try XCTUnwrap(tc["is_muted"] as? Bool)
            )
            let resultingArchived = unarchive ? false : archived
            XCTAssertEqual(resultingArchived, tc["expected_archived"] as? Bool, name)
        }

        // Unread & badge cases
        let badgeCases = try XCTUnwrap(root["unread_badge_cases"] as? [[String: Any]])
        XCTAssertFalse(badgeCases.isEmpty)
        for tc in badgeCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let realUnread = try XCTUnwrap(tc["real_unread"] as? Int)
            let manualUnread = try XCTUnwrap(tc["manual_unread"] as? Bool)
            let muted = try XCTUnwrap(tc["muted"] as? Bool)
            let archived = try XCTUnwrap(tc["archived"] as? Bool)
            XCTAssertEqual(
                ChatListRules.showsUnread(realUnread: realUnread, manualUnread: manualUnread),
                tc["expected_shows_unread"] as? Bool,
                name
            )
            XCTAssertEqual(
                ChatListRules.badgeContribution(
                    realUnread: realUnread, manualUnread: manualUnread, muted: muted, archived: archived),
                tc["expected_badge_contribution"] as? Int,
                name
            )
        }

        // Filter cases
        let filterCases = try XCTUnwrap(root["filter_cases"] as? [[String: Any]])
        XCTAssertFalse(filterCases.isEmpty)
        for tc in filterCases {
            let name = try XCTUnwrap(tc["name"] as? String)
            let rawFilter = try XCTUnwrap(tc["filter"] as? String)
            let mode = try XCTUnwrap(ChatListFilterMode(rawValue: rawFilter))
            let rawItems = try XCTUnwrap(tc["items"] as? [[String: Any]])
            let items = try rawItems.map { raw -> ChatListRules.FilterableItem in
                ChatListRules.FilterableItem(
                    key: try XCTUnwrap(raw["key"] as? String),
                    isGroup: try XCTUnwrap(raw["is_group"] as? Bool),
                    realUnread: try XCTUnwrap(raw["real_unread"] as? Int),
                    manualUnread: try XCTUnwrap(raw["manual_unread"] as? Bool),
                    archived: try XCTUnwrap(raw["archived"] as? Bool)
                )
            }
            XCTAssertEqual(
                ChatListRules.filter(items, mode: mode).map(\.key),
                tc["expected_keys"] as? [String],
                name
            )
        }
    }

    // MARK: - 2. Backwards-Compatible Legacy Vault Row Decoding (Main App + NSE Mirror)

    func testLegacyGroupLocalPreferencesAndNSEStoredPreferencesDecodeWithoutNewFields() throws {
        let legacyJSON = Data(#"{"muted":true,"lastReadTimestamp":1700000000000,"draft":"hello"}"#.utf8)

        let groupPrefs = try JSONDecoder().decode(GroupLocalPreferences.self, from: legacyJSON)
        XCTAssertTrue(groupPrefs.muted)
        XCTAssertNil(groupPrefs.pinned_at_ms)
        XCTAssertFalse(groupPrefs.archived)
        XCTAssertFalse(groupPrefs.manual_unread)
        XCTAssertEqual(groupPrefs.draft, "hello")

        let nsePrefs = try JSONDecoder().decode(
            NotificationGroupV2Envelope.StoredPreferences.self, from: legacyJSON)
        XCTAssertTrue(nsePrefs.muted)
        XCTAssertNil(nsePrefs.pinned_at_ms)
        XCTAssertFalse(nsePrefs.archived)
        XCTAssertFalse(nsePrefs.manual_unread)
        XCTAssertEqual(nsePrefs.draft, "hello")

        // Round-trip populated fields across both structs byte-for-byte in JSON schema.
        let full = GroupLocalPreferences(
            muted: false, pinned_at_ms: 1_750_000_000_000, archived: true, manual_unread: true, draft: "saved")
        let encoded = try JSONEncoder().encode(full)
        let decodedNSE = try JSONDecoder().decode(
            NotificationGroupV2Envelope.StoredPreferences.self, from: encoded)
        XCTAssertEqual(decodedNSE.pinned_at_ms, 1_750_000_000_000)
        XCTAssertTrue(decodedNSE.archived)
        XCTAssertTrue(decodedNSE.manual_unread)
        let reencoded = try JSONEncoder().encode(decodedNSE)
        let roundTripped = try JSONDecoder().decode(GroupLocalPreferences.self, from: reencoded)
        XCTAssertEqual(roundTripped.pinned_at_ms, 1_750_000_000_000)
        XCTAssertTrue(roundTripped.archived)
        XCTAssertTrue(roundTripped.manual_unread)
    }

    // MARK: - 3. DM Vault Persistence, Auto-Unarchive, Badge Count, MarkRead & Delete Cleanup

    func testDirectVaultRoundTripAutoUnarchiveMarkReadAndDeleteCleanup() throws {
        let account = UUID(), peer1 = UUID(), peer2 = UUID(), peer3 = UUID()
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("rc9-dm-\(UUID())")
        let vault = try MessageVault(account: account, directory: dir)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: dir)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let history = try ConversationHistory(vault: vault)

        // Seed archived unmuted peer1, archived muted peer2, and manual-unread peer3 (0 real unread).
        try ChatListPreferencesStore.updateDirect(vault, peer: peer1) { $0.archived = true }
        try ChatListPreferencesStore.updateDirect(vault, peer: peer2) {
            $0.archived = true
            $0.muted = true
        }
        try ChatListPreferencesStore.updateDirect(vault, peer: peer3) {
            $0.manual_unread = true
            $0.pinned_at_ms = 123_456
        }
        try vault.transaction {
            try ConversationHistory.ensureThread(vault, peer: peer1)
            try ConversationHistory.ensureThread(vault, peer: peer2)
            try ConversationHistory.ensureThread(vault, peer: peer3)
        }

        // Badge includes peer3's manual unread (1), excludes archived peer1 & peer2.
        let initialBadge = try vault.readTransaction {
            try ConversationHistory.totalUnreadCountInTransaction(vault)
        }
        XCTAssertEqual(initialBadge, 1)

        // Duplicate / outgoing / muted / silent stay archived; incoming unmuted new unarchives.
        let m1 = UUID(), m2 = UUID(), m3 = UUID(), m4 = UUID()
        try vault.transaction {
            try ConversationHistory.record(
                vault, kind: "outgoing", id: m1, peer: peer1, createdAt: 100, unread: true)
            try ConversationHistory.record(
                vault, kind: "incoming", id: m2, peer: peer1, createdAt: 101, unread: true, silent: true)
            try ConversationHistory.record(
                vault, kind: "incoming", id: m3, peer: peer2, createdAt: 102, unread: true)
        }
        try vault.readTransaction {
            XCTAssertTrue(try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer1).archived)
            XCTAssertTrue(try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer2).archived)
        }

        // Incoming unmuted new message unarchives peer1 and increments badge.
        try vault.transaction {
            try ConversationHistory.record(
                vault, kind: "incoming", id: m4, peer: peer1, createdAt: 103, unread: true)
        }
        try vault.readTransaction {
            XCTAssertFalse(try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer1).archived)
            // peer1 has 1 real unread + peer3 has 1 manual unread = 2 (peer2 archived+muted = 0).
            XCTAssertEqual(try ConversationHistory.totalUnreadCountInTransaction(vault), 2)
        }

        // Re-archiving and replaying duplicate m4 stays archived.
        try ChatListPreferencesStore.updateDirect(vault, peer: peer1) { $0.archived = true }
        try vault.transaction {
            try ConversationHistory.record(
                vault, kind: "incoming", id: m4, peer: peer1, createdAt: 103, unread: true)
        }
        try vault.readTransaction {
            XCTAssertTrue(try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer1).archived)
        }

        // markRead clears manual_unread even when realUnread == 0.
        try history.markRead(peer3)
        try vault.readTransaction {
            XCTAssertFalse(try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer3).manual_unread)
            XCTAssertTrue(try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer3).isPinned)
            XCTAssertEqual(try ConversationHistory.totalUnreadCountInTransaction(vault), 0)
        }

        // deleteConversationInTransaction wipes conversation-list-prefs for peer3.
        try MessageRequests.deleteConversation(vault, peer: peer3)
        try vault.readTransaction {
            XCTAssertNil(
                try vault.get(ChatListRules.dmVaultKind, ChatListPreferencesStore.directStorageKey(peer3)))
        }
    }

    // MARK: - 4. GroupsStore & NSE GV2 Auto-Unarchive, Badge & markRead

    func testGroupsStoreAndNSEPersistAutoUnarchiveAndBadge() throws {
        let account = UUID(), sender = UUID(), groupA = UUID(), groupB = UUID()
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("rc9-grp-\(UUID())")
        let vault = try MessageVault(account: account, directory: dir)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: dir)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let store = GroupsStore(vault: vault)
        try store.saveActiveIDs([groupA, groupB])
        try store.updatePreferences(groupA) {
            $0.archived = true
            $0.muted = false
        }
        try store.updatePreferences(groupB) {
            $0.archived = true
            $0.muted = true
        }

        // Main-app GroupsStore: unmuted non-silent incoming unarchives groupA; muted groupB stays archived.
        let msgA = GroupMessage(
            id: UUID(), groupID: groupA, epoch: 1, membershipRevision: 1,
            sender: sender, text: "Hello", createdAt: 1_000, delivery: .received)
        let msgB = GroupMessage(
            id: UUID(), groupID: groupB, epoch: 1, membershipRevision: 1,
            sender: sender, text: "Muted", createdAt: 1_001, delivery: .received)
        try store.saveMessage(msgA)
        try store.saveMessage(msgB)
        XCTAssertFalse(try store.preferences(groupA).archived)
        XCTAssertTrue(try store.preferences(groupB).archived)

        // Manual unread counts as 1 when realUnread == 0 and clears on markRead even with visible: [].
        try store.markAllRead(groupA)
        XCTAssertEqual(try store.unread(groupA, account: account), 0)
        try store.updatePreferences(groupA) { $0.manual_unread = true }
        let badgeWithManual = try vault.readTransaction {
            try NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: account)
        }
        XCTAssertEqual(badgeWithManual, 1)
        try store.markRead(groupA, visible: [])
        XCTAssertFalse(try store.preferences(groupA).manual_unread)
        let badgeAfterRead = try vault.readTransaction {
            try NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: account)
        }
        XCTAssertEqual(badgeAfterRead, 0)

        // NSE persistGroupMessageInTransaction auto-unarchive path.
        try store.updatePreferences(groupA) {
            $0.archived = true
            $0.muted = false
        }
        let rosterA = NotificationGroupV2Envelope.StoredRoster(
            id: groupA, title: "A", epoch: 1, state: "active", members: nil,
            encrypted_title: nil, protocol_version: 2, push_level: "all", member_count: 2)
        let rosterB = NotificationGroupV2Envelope.StoredRoster(
            id: groupB, title: "B", epoch: 1, state: "active", members: nil,
            encrypted_title: nil, protocol_version: 2, push_level: "all", member_count: 2)
        let nseMsgSilent = NotificationGroupV2Envelope.StoredGroupMessage(
            id: UUID(), groupID: groupA, epoch: 1, membershipRevision: 1,
            sender: sender, text: "Silent", createdAt: 2_000, delivery: "received", silent: true)
        let nseMsgUnmuted = NotificationGroupV2Envelope.StoredGroupMessage(
            id: UUID(), groupID: groupA, epoch: 1, membershipRevision: 1,
            sender: sender, text: "Wake", createdAt: 2_001, delivery: "received", silent: false)
        let nseMsgMuted = NotificationGroupV2Envelope.StoredGroupMessage(
            id: UUID(), groupID: groupB, epoch: 1, membershipRevision: 1,
            sender: sender, text: "Still muted", createdAt: 2_002, delivery: "received", silent: false)

        func makeItem(_ msg: NotificationGroupV2Envelope.StoredGroupMessage, silent: Bool)
            -> NotificationGroupV2Envelope.Item
        {
            NotificationGroupV2Envelope.Item(
                id: UUID(), message_id: msg.id, seq: 1, epoch: 1, kind: "message",
                sender_id: sender, sender_device_id: UUID(), sender_display_name: "Alice",
                cipher_type: NotificationGroupV2Envelope.senderKeyCipherType, ciphertext: Data(repeating: 1, count: 32),
                attachment_ids: [], created_at: "2026-12-22T00:00:00.000Z", created_at_ms: msg.createdAt,
                expires_at: "2026-12-29T00:00:00.000Z", silent: silent)
        }

        let encoder = JSONEncoder()
        try vault.transaction {
            try NotificationGroupV2Envelope.persistGroupMessageInTransaction(
                nseMsgSilent, item: makeItem(nseMsgSilent, silent: true), roster: rosterA,
                paymentProfile: nil, vault: vault, encoder: encoder, nowMs: 2_100)
        }
        XCTAssertTrue(try store.preferences(groupA).archived)

        try vault.transaction {
            try NotificationGroupV2Envelope.persistGroupMessageInTransaction(
                nseMsgUnmuted, item: makeItem(nseMsgUnmuted, silent: false), roster: rosterA,
                paymentProfile: nil, vault: vault, encoder: encoder, nowMs: 2_100)
            try NotificationGroupV2Envelope.persistGroupMessageInTransaction(
                nseMsgMuted, item: makeItem(nseMsgMuted, silent: false), roster: rosterB,
                paymentProfile: nil, vault: vault, encoder: encoder, nowMs: 2_100)
        }
        XCTAssertFalse(try store.preferences(groupA).archived)
        XCTAssertTrue(try store.preferences(groupB).archived)

        // Duplicate replay of nseMsgUnmuted after re-archiving must leave groupA archived.
        try store.updatePreferences(groupA) { $0.archived = true }
        try vault.transaction {
            try NotificationGroupV2Envelope.persistGroupMessageInTransaction(
                nseMsgUnmuted, item: makeItem(nseMsgUnmuted, silent: false), roster: rosterA,
                paymentProfile: nil, vault: vault, encoder: encoder, nowMs: 2_200)
        }
        XCTAssertTrue(try store.preferences(groupA).archived)
    }

    // MARK: - 5. NSE Muted DM & Muted GV2 Suppression (`sound == nil`, `.passive`, `badge`)

    func testNSEMutedDMAndMutedGV2SuppressSoundAndUpdateBadge() async throws {
        defer { Rc9MockURLProtocol.state.set(nil) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let fixture = try makeFixture(acceptOnBob: true)
        defer { fixture.cleanup() }

        let otherPeer = UUID()
        try ChatListPreferencesStore.updateDirect(fixture.bobVault, peer: fixture.alice) { $0.muted = true }
        try ChatListPreferencesStore.updateDirect(fixture.bobVault, peer: otherPeer) { $0.manual_unread = true }
        try fixture.bobVault.transaction {
            try ConversationHistory.ensureThread(fixture.bobVault, peer: otherPeer)
        }

        let dmRouted = try fixture.aliceCore.queue(
            id: UUID(), peer: fixture.bob, text: "Muted DM secret", createdAt: now, now: now)
        let dmJSON = try makeDirectEnvelopeJSON(
            routed: dmRouted, peer: fixture.alice, displayName: "Alice", acceptedAt: Double(now) / 1000.0)
        Rc9MockURLProtocol.state.set { _ in .init(statusCode: 200, body: dmJSON) }

        let grant = fixture.grant
        let bobDir = fixture.bobDir
        let dmOutcomes = OSAllocatedUnfairLock<[NotificationServiceProcessor.FinishOutcome]>(initialState: [])
        let processor = NotificationServiceProcessor(
            sessionFactory: makeSessionFactory(),
            grantProvider: { grant },
            rootProvider: { bobDir },
            nowMs: { now },
            onFinish: { outcome, _, _, _ in
                dmOutcomes.withLock { $0.append(outcome) }
            }
        )

        let dmDelivered = await deliver(processor, request: makeRequest())
        XCTAssertEqual(dmOutcomes.withLock { $0.last }, .suppressedMuted)
        XCTAssertFalse(dmDelivered.hasSound)
        XCTAssertEqual(dmDelivered.interruptionLevel, .passive)
        XCTAssertEqual(dmDelivered.title, "")
        XCTAssertFalse(dmDelivered.body.contains("Muted DM secret"))
        // Muted alice DM contributes 0; otherPeer manual_unread contributes 1.
        XCTAssertEqual(dmDelivered.badge, 1)

        // GV2 muted group must also return suppressedMuted with sound == nil, .passive, and badge == 1.
        let groupID = UUID()
        let msgID = UUID()
        let snap = GroupSnapshot(
            id: groupID, title: "Muted Group", epoch: 2, state: "active",
            members: [
                .init(
                    user_id: fixture.alice, display_name: "Alice", username: "alice1", role: .owner,
                    joined_epoch: 1, device_id: fixture.aliceCore.device.id),
                .init(
                    user_id: fixture.bob, display_name: "Bob", username: "bob1", role: .member,
                    joined_epoch: 1, device_id: fixture.bobCore.device.id)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let approved = GroupApprovedRoster(
            group_id: groupID, revision: 1,
            members: [.init(user_id: fixture.alice, role: .owner), .init(user_id: fixture.bob, role: .member)],
            epoch: 2)
        try fixture.bobVault.transaction {
            try fixture.bobVault.put("group-roster", groupID.uuidString.lowercased(), JSONEncoder().encode(snap))
            try fixture.bobVault.put("group-approved", groupID.uuidString.lowercased(), JSONEncoder().encode(approved))
            try fixture.bobVault.put(
                "group-preferences", groupID.uuidString.lowercased(),
                JSONEncoder().encode(GroupLocalPreferences(muted: true)))
        }
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let gv2JSON = try JSONSerialization.data(withJSONObject: [
            "kind": "group_v2",
            "group_id": groupID.uuidString.lowercased(),
            "broadcast_id": msgID.uuidString.lowercased(),
            "seq": 1,
            "already_delivered": false,
            "accepted_at": Double(now) / 1000.0,
            "accepted_at_ms": now,
            "messages": [
                [
                    "id": UUID().uuidString.lowercased(),
                    "message_id": msgID.uuidString.lowercased(),
                    "seq": 1,
                    "epoch": 2,
                    "kind": "message",
                    "sender_id": fixture.alice.uuidString.lowercased(),
                    "sender_device_id": fixture.aliceCore.device.id.uuidString.lowercased(),
                    "sender_display_name": "Alice",
                    "cipher_type": NotificationGroupV2Envelope.senderKeyCipherType,
                    "ciphertext": Data(repeating: 7, count: 40).base64EncodedString(),
                    "attachment_ids": [] as [String],
                    "created_at": iso.string(from: Date(timeIntervalSince1970: Double(now) / 1000.0)),
                    "created_at_ms": now,
                    "expires_at": iso.string(from: Date(timeIntervalSince1970: Double(now + 86_400_000) / 1000.0)),
                    "silent": false
                ]
            ]
        ])
        Rc9MockURLProtocol.state.set { _ in .init(statusCode: 200, body: gv2JSON) }
        let gv2Delivered = await deliver(processor, request: makeRequest())
        XCTAssertEqual(dmOutcomes.withLock { $0.last }, .suppressedMuted)
        XCTAssertFalse(gv2Delivered.hasSound)
        XCTAssertEqual(gv2Delivered.interruptionLevel, .passive)
        XCTAssertEqual(gv2Delivered.title, "")
        XCTAssertEqual(gv2Delivered.badge, 1)
    }

    // MARK: - 6. Round 1 Review Regressions (GV2 push_level mute, Memory Warning, Search, Edge Pop, No-Op Write Skip)

    @MainActor
    func testGV2PushLevelMutedCountsAsMutedSuppressesAutoUnarchiveAndContributesZeroBadge() throws {
        let env = try makeFixture(acceptOnBob: true)
        defer { env.cleanup() }
        let store = GroupsStore(vault: env.bobVault)
        let groupID = UUID()
        let snap = GroupSnapshot(
            id: groupID, title: "Push Muted Group", epoch: 2, state: "active",
            members: [
                .init(
                    user_id: env.alice, display_name: "Alice", username: "alice1", role: .owner,
                    joined_epoch: 1, device_id: env.aliceCore.device.id),
                .init(
                    user_id: env.bob, display_name: "Bob", username: "bob1", role: .member,
                    joined_epoch: 1, device_id: env.bobCore.device.id)
            ],
            invitations: [], protocol_version: 2, push_level: GroupPushLevel.muted.rawValue,
            member_count: 2, max_members: 250)
        _ = try store.save(snap)
        try store.saveActiveIDs([groupID])
        // prefs.muted is intentionally FALSE; only push_level is "muted".
        try store.updatePreferences(groupID) {
            $0.muted = false
            $0.archived = true
            $0.manual_unread = true
        }

        // Main-app GroupsStore.saveMessageInTransaction must NOT auto-unarchive.
        let msg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 1,
            sender: env.alice, text: "Ping while push-muted", createdAt: 5_000, delivery: .received)
        try store.saveMessage(msg)
        XCTAssertTrue(try store.preferences(groupID).archived)

        // NSE unread badge must contribute 0 when push_level == "muted" even if prefs.muted == false.
        let badge = try env.bobVault.readTransaction {
            try NotificationGroupV2Envelope.totalUnreadCountInTransaction(env.bobVault, account: env.bob)
        }
        XCTAssertEqual(badge, 0)

        // NSE persistGroupMessageInTransaction must NOT auto-unarchive when roster.resolvedPushLevel == .muted.
        let roster = NotificationGroupV2Envelope.StoredRoster(
            id: groupID, title: "Push Muted Group", epoch: 2, state: "active", members: nil,
            encrypted_title: nil, protocol_version: 2, push_level: GroupPushLevel.muted.rawValue, member_count: 2)
        let nseMsg = NotificationGroupV2Envelope.StoredGroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 1,
            sender: env.alice, text: "NSE ping", createdAt: 5_010, delivery: "received", silent: false)
        let item = NotificationGroupV2Envelope.Item(
            id: UUID(), message_id: nseMsg.id, seq: 1, epoch: 2, kind: "message",
            sender_id: env.alice, sender_device_id: env.aliceCore.device.id, sender_display_name: "Alice",
            cipher_type: NotificationGroupV2Envelope.senderKeyCipherType, ciphertext: Data(repeating: 3, count: 32),
            attachment_ids: [], created_at: "2026-12-22T00:00:00.000Z", created_at_ms: nseMsg.createdAt,
            expires_at: "2026-12-29T00:00:00.000Z", silent: false)
        try env.bobVault.transaction {
            try NotificationGroupV2Envelope.persistGroupMessageInTransaction(
                nseMsg, item: item, roster: roster, paymentProfile: nil,
                vault: env.bobVault, encoder: JSONEncoder(), nowMs: 5_100)
        }
        XCTAssertTrue(try store.preferences(groupID).archived)

        // ChatSession.groupListPrefs must report muted == true.
        let api = GroupsAPI(transport: Rc9OfflineTransport(), device: env.bobCore.device)
        let session = ChatSession(
            qualificationAPI: Rc9OfflineTransport(), userID: "rc9_\(UUID().uuidString)",
            ready: true, profile: ChatProfile(id: env.bob, username: "bob", display_name: "Bob"),
            vault: env.bobVault)
        session.core = env.bobCore
        session.groups = try GroupsSession(
            account: env.bob, api: api, store: store,
            crypto: GroupsCrypto(vault: env.bobVault, core: env.bobCore, store: store),
            preparePeer: { _ in }, identityReview: { _ in false })
        XCTAssertTrue(session.groupListPrefs(for: groupID).muted)

        // Unmuting locally flips both prefs.muted AND snapshot.push_level immediately (0ms offline UX).
        session.setMuted(false, group: groupID)
        XCTAssertFalse(session.groupListPrefs(for: groupID).muted)
        XCTAssertEqual(session.groups?.snapshot(groupID)?.resolvedPushLevel, .all)
    }

    @MainActor
    func testGroupsSessionHandleMemoryWarningPreservesPreferencesCacheAndPrunesRemovedGroups() throws {
        let env = try makeFixture(acceptOnBob: true)
        defer { env.cleanup() }
        let store = GroupsStore(vault: env.bobVault)
        let keptGroup = UUID()
        let removedGroup = UUID()
        let snap = GroupSnapshot(
            id: keptGroup, title: "Kept", epoch: 1, state: "active",
            members: [
                .init(
                    user_id: env.bob, display_name: "Bob", username: "bob1", role: .owner,
                    joined_epoch: 1, device_id: env.bobCore.device.id),
                .init(
                    user_id: env.alice, display_name: "Alice", username: "alice1", role: .member,
                    joined_epoch: 1, device_id: env.aliceCore.device.id)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        _ = try store.save(snap)
        try store.saveActiveIDs([keptGroup])
        try store.updatePreferences(keptGroup) {
            $0.archived = true
            $0.pinned_at_ms = 777
            $0.muted = true
            $0.manual_unread = true
        }
        let groups = try GroupsSession(
            account: env.bob,
            api: GroupsAPI(transport: Rc9OfflineTransport(), device: env.bobCore.device),
            store: store,
            crypto: GroupsCrypto(vault: env.bobVault, core: env.bobCore, store: store),
            preparePeer: { _ in }, identityReview: { _ in false })
        groups.preferencesCache[removedGroup] = GroupLocalPreferences(muted: true)

        groups.handleMemoryWarning(activeGroupID: nil)
        let cached = try XCTUnwrap(groups.preferencesCache[keptGroup])
        XCTAssertTrue(cached.archived)
        XCTAssertEqual(cached.pinned_at_ms, 777)
        XCTAssertTrue(cached.muted)
        XCTAssertTrue(cached.manual_unread)
        XCTAssertNil(groups.preferencesCache[removedGroup])
    }

    @MainActor
    func testSearchIncludesArchivedChatsWhenMainInboxIsEmpty() throws {
        let env = try makeFixture(acceptOnBob: true)
        defer { env.cleanup() }
        let archivedPeer = UUID()
        let session = ChatSession(
            qualificationAPI: Rc9OfflineTransport(), userID: "rc9_search_\(UUID().uuidString)",
            ready: true, profile: ChatProfile(id: env.bob, username: "bob", display_name: "Bob"),
            vault: env.bobVault)
        session.contacts[archivedPeer] = ChatProfile(id: archivedPeer, username: "zuri", display_name: "Zuri Mwangi")
        session.directListPrefs[archivedPeer] = ChatListPrefs(archived: true)

        let thread = ChatThread(peer: archivedPeer, latest: nil, unread: 0)
        let allInbox: [InboxConversation] = [.friend(thread)]
        let split = InboxListLayout.splitAndSort(all: allInbox, chat: session)
        XCTAssertTrue(split.main.isEmpty)
        XCTAssertEqual(split.archivedCount, 1)

        let matches = HomeInboxSearch.quickMatchingDestinations(
            query: "zuri", conversations: allInbox, chat: session, groups: nil)
        XCTAssertEqual(matches, [.friend(archivedPeer)])
    }

    func testSwipeGesturePolicyIgnoresLeadingEdgePopZoneInLTRAndRTL() {
        // LTR: leading edge is x in [0, 20).
        XCTAssertTrue(
            InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                startX: 0, rowWidth: 335, settledOffset: 0, isRightToLeft: false))
        XCTAssertTrue(
            InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                startX: 19.9, rowWidth: 335, settledOffset: 0, isRightToLeft: false))
        XCTAssertFalse(
            InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                startX: 20, rowWidth: 335, settledOffset: 0, isRightToLeft: false))
        // Once row is already open (settledOffset != 0), edge drags may close it.
        XCTAssertFalse(
            InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                startX: 4, rowWidth: 335, settledOffset: 144, isRightToLeft: false))

        // RTL: leading edge is x in (rowWidth - 20, rowWidth].
        XCTAssertTrue(
            InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                startX: 335, rowWidth: 335, settledOffset: 0, isRightToLeft: true))
        XCTAssertTrue(
            InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                startX: 315.1, rowWidth: 335, settledOffset: 0, isRightToLeft: true))
        XCTAssertFalse(
            InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                startX: 315, rowWidth: 335, settledOffset: 0, isRightToLeft: true))
        XCTAssertFalse(
            InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                startX: 332, rowWidth: 335, settledOffset: -148, isRightToLeft: true))
    }

    @MainActor
    func testPinLimitReachedSkipsVaultPutForBothDirectAndGroup() throws {
        let env = try makeFixture(acceptOnBob: true)
        defer { env.cleanup() }
        let peer = UUID()
        let sentinel = Data(#"{"muted":false,"archived":false,"manual_unread":false,"keep_me":"sentinel"}"#.utf8)
        let dmKey = ChatListPreferencesStore.directStorageKey(peer)
        try env.bobVault.transaction {
            try env.bobVault.put(ChatListRules.dmVaultKind, dmKey, sentinel)
        }
        var dmDecision: ChatListPinDecision = .ok
        _ = try ChatListPreferencesStore.updateDirect(env.bobVault, peer: peer) { prefs in
            dmDecision = ChatListRules.applyPinToggle(to: &prefs, existingPinned: 5, nowMs: 12_345)
        }
        XCTAssertEqual(dmDecision, .pinLimitReached)
        let rawDM = try env.bobVault.readTransaction { try env.bobVault.get(ChatListRules.dmVaultKind, dmKey) }
        XCTAssertEqual(rawDM, sentinel, "pin_limit_reached must skip vault.put on DM prefs")

        let store = GroupsStore(vault: env.bobVault)
        let groupID = UUID()
        let groupKey = groupID.uuidString.lowercased()
        try env.bobVault.transaction {
            try env.bobVault.put("group-preferences", groupKey, sentinel)
        }
        let groups = try GroupsSession(
            account: env.bob,
            api: GroupsAPI(transport: Rc9OfflineTransport(), device: env.bobCore.device),
            store: store,
            crypto: GroupsCrypto(vault: env.bobVault, core: env.bobCore, store: store),
            preparePeer: { _ in }, identityReview: { _ in false })
        let grpDecision = groups.togglePin(groupID, existingPinnedCount: 5, nowMs: 12_345)
        XCTAssertEqual(grpDecision, .pinLimitReached)
        let rawGrp = try env.bobVault.readTransaction { try env.bobVault.get("group-preferences", groupKey) }
        XCTAssertEqual(rawGrp, sentinel, "pin_limit_reached must skip vault.put on group prefs")
    }

    @MainActor
    func testLargeGroupUnmuteRestoresMentionsAndLeavePurgeResetsChatListPrefs() throws {
        let env = try makeFixture(acceptOnBob: true)
        defer { env.cleanup() }
        let store = GroupsStore(vault: env.bobVault)
        let largeGroupID = UUID()
        let largeSnap = GroupSnapshot(
            id: largeGroupID, title: "Large Community", epoch: 2, state: "active",
            members: [], invitations: [], protocol_version: 2, push_level: GroupPushLevel.muted.rawValue,
            member_count: 40, max_members: 250, my_role: .member)
        _ = try store.save(largeSnap)
        try store.saveActiveIDs([largeGroupID])
        try store.updatePreferences(largeGroupID) {
            $0.muted = true
            $0.pinned_at_ms = 5_555
            $0.archived = true
            $0.manual_unread = true
            $0.lastReadTimestamp = 9_999
            $0.draft = "keep draft"
        }

        let session = ChatSession(
            qualificationAPI: Rc9OfflineTransport(), userID: "rc9_large_\(UUID().uuidString)",
            ready: true, profile: ChatProfile(id: env.bob, username: "bob", display_name: "Bob"),
            vault: env.bobVault)
        session.core = env.bobCore
        session.groups = try GroupsSession(
            account: env.bob,
            api: GroupsAPI(transport: Rc9OfflineTransport(), device: env.bobCore.device),
            store: store,
            crypto: GroupsCrypto(vault: env.bobVault, core: env.bobCore, store: store),
            preparePeer: { _ in }, identityReview: { _ in false })

        // Unmuting a >25-member v2 group must restore `.mentions` (not `.all`).
        session.setMuted(false, group: largeGroupID)
        XCTAssertEqual(session.groups?.snapshot(largeGroupID)?.resolvedPushLevel, .mentions)
        XCTAssertFalse(session.groupListPrefs(for: largeGroupID).muted)

        // Leave -> purgeDerivedIndexesInTransaction resets pin/archive/manual_unread while keeping draft & watermark.
        try env.bobVault.transaction {
            _ = try GroupsStore.purgeDerivedIndexesInTransaction(env.bobVault, group: largeGroupID)
        }
        let afterLeave = try store.preferences(largeGroupID)
        XCTAssertNil(afterLeave.pinned_at_ms)
        XCTAssertFalse(afterLeave.archived)
        XCTAssertFalse(afterLeave.manual_unread)
        XCTAssertEqual(afterLeave.lastReadTimestamp, 9_999)
        XCTAssertEqual(afterLeave.draft, "keep draft")
    }
}

private final class Rc9OfflineTransport: ChatTransport {
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        throw URLError(.notConnectedToInternet)
    }
}
